package com.example.smartpay.cloud

import android.content.Context
import com.example.smartpay.data.WalletDatabase
import com.example.smartpay.data.WalletRepository
import com.example.smartpay.reminders.ReviewReminders
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.io.IOException
import java.util.concurrent.Executors

internal class OpenWallet(val id: String, val email: String, val databaseName: String, val repository: WalletRepository,
    val profile: MutableStateFlow<UserProfile>, val monitor: AccountMonitor, val reminders: ReviewReminders)

internal class AccountController(private val context: Context,
    private val newMonitor: () -> AccountMonitor = { AccountMonitor() },
    private val vault: SessionVault = SessionVault(context),
    private val remoteLogout: (String) -> Unit = SupabaseApi::logout,
    private val newReminders: (Context, String) -> ReviewReminders = { app, id -> ReviewReminders(app, id) },
    private val scheduleSync: (Context, String) -> Unit = { app, id ->
        WalletSyncWorker.enqueue(app, id)
        WalletSyncWorker.periodic(app, id)
    }) {
    private val cleanup = Executors.newSingleThreadExecutor()
    private val refreshLock = Any()
    @Volatile private var session = runCatching { vault.load() }.getOrNull()
    val syncStatus = MutableStateFlow("Đang chờ đồng bộ")
    private val _wallet = MutableStateFlow(session?.let { open(it, false) })
    val wallet = _wallet.asStateFlow()
    val notice = MutableStateFlow(if (vault.wasLocked()) ACCOUNT_LOCKED else null)

    init { _wallet.value?.let(::watch) }

    private fun watch(opened: OpenWallet) {
        opened.monitor.start(context, token = { expired ->
            requireOpen(opened)
            token(opened.id, expired)
        }, onLocked = { locked(opened) })
    }

    private fun open(account: AccountSession, login: Boolean): OpenWallet {
        val legacy = vault.legacyOwner() == account.id
        val dbName = if (legacy) "smartpay.db" else "wallet-${account.id}.db"
        val prefs = if (legacy) "notification_import" else "import-${account.id}"
        if (login) {
            val settings = context.getSharedPreferences(prefs, Context.MODE_PRIVATE)
            if (settings.getBoolean("enabled", false))
                check(settings.edit().putLong("enabled_at", System.currentTimeMillis()).commit())
        }
        val reminders = newReminders(context, account.id)
        val repository = WalletRepository(context, dbName, prefs, ownerId = account.id,
            onWalletUpdated = reminders::onWalletUpdated, onDirty = {
            if (session?.id == account.id) {
                syncStatus.value = "Đã lưu trên máy · Đang chờ đồng bộ"
                WalletSyncWorker.enqueue(context, account.id)
            }
        })
        return OpenWallet(account.id, account.email, dbName, repository, MutableStateFlow(account.profile), newMonitor(), reminders)
    }

    fun needsLegacyChoice(id: String): Boolean {
        if (vault.hasChosen(id) || vault.legacyOwner() != null || !context.getDatabasePath("smartpay.db").exists()) return false
        return WalletDatabase(context).use { helper ->
            helper.readableDatabase.rawQuery("""SELECT EXISTS(SELECT 1 FROM transactions) OR EXISTS(SELECT 1 FROM budgets)
                OR EXISTS(SELECT 1 FROM notification_inbox) OR EXISTS(SELECT 1 FROM dismissed_events)""", null).use { it.moveToFirst(); it.getInt(0) == 1 }
        }
    }

    @Synchronized fun enter(account: AccountSession, claimLegacy: Boolean) {
        require(session == null)
        require(!claimLegacy || vault.legacyOwner() == null)
        vault.save(account, claimLegacy)
        session = account
        syncStatus.value = "Đang chờ đồng bộ"
        val opened = open(account, true)
        _wallet.value = opened
        notice.value = null
        opened.reminders.ensureScheduled()
        watch(opened)
        schedule()
    }

    fun schedule() {
        val id = session?.id ?: return
        scheduleSync(context, id)
    }

    fun syncNow() {
        val id = session?.id ?: return
        syncStatus.value = "Đang chờ kết nối để đồng bộ"
        WalletSyncWorker.enqueue(context, id, retryNow = true)
    }

    fun token(id: String, expiredToken: String? = null): AccountSession = synchronized(refreshLock) {
        val old = session?.takeIf { it.id == id } ?: throw AccountClosed()
        if (old.expires > System.currentTimeMillis() + 60_000 && old.access != expiredToken) return@synchronized old
        val fresh = try { SupabaseApi.renew(old.refresh) } catch (error: ApiFailure) {
            if (error.status in listOf(400,401,403)) expire(old, "Phiên đăng nhập đã hết hạn. Hãy đăng nhập lại.")
            throw error
        }
        synchronized(this) {
            if (session != old || fresh.id != id) throw AccountClosed()
            vault.save(fresh)
            session = fresh
            _wallet.value?.profile?.value = fresh.profile
        }
        fresh
    }

    private fun requireOpen(opened: OpenWallet) {
        if (_wallet.value !== opened) throw AccountClosed()
    }

    @Synchronized private fun storeSession(opened: OpenWallet, fresh: AccountSession) {
        requireOpen(opened)
        require(fresh.id == opened.id)
        if (session != fresh) {
            vault.save(fresh)
            session = fresh
        }
        opened.profile.value = fresh.profile
    }

    fun loadProfile(opened: OpenWallet) = withProfileSession(opened, SupabaseApi::fetchProfile)

    fun saveProfile(opened: OpenWallet, name: String, color: AvatarColor) =
        withProfileSession(opened) { SupabaseApi.saveProfile(it, name, color) }

    private fun withProfileSession(opened: OpenWallet, action: (AccountSession) -> UserProfile) = synchronized(refreshLock) {
        requireOpen(opened)
        var account = token(opened.id)
        val profile = try { action(account) } catch (failure: ApiFailure) {
            if (failure.status != 401) throw failure
            requireOpen(opened)
            account = token(opened.id, account.access)
            action(account)
        }
        storeSession(opened, account.copy(profile = profile))
    }

    fun changePassword(opened: OpenWallet, current: String, replacement: String) = synchronized(refreshLock) {
        requireOpen(opened)
        require(current.isNotEmpty() && replacement.length >= 8 && replacement != current)
        // A fresh password sign-in proves the old password even on projects with optional reauthentication.
        val verified = checkNotNull(SupabaseApi.authenticate(opened.email, current, false))
        storeSession(opened, verified)
        val profile = SupabaseApi.changePassword(verified, current, replacement)
        storeSession(opened, verified.copy(profile = profile))
    }

    @Synchronized fun expire(old: AccountSession, reason: String) {
        if (session?.access == old.access) closeSession(reason)
    }

    // Refreshing the JWT must not defeat a lock, and a delayed event must not close a new login.
    @Synchronized fun locked(opened: OpenWallet) {
        if (_wallet.value === opened) closeSession(ACCOUNT_LOCKED)
    }

    @Synchronized fun leave() = closeSession(null)

    private fun closeSession(reason: String?) {
        val old = session ?: return
        val opened = _wallet.value
        session = null
        notice.value = reason
        _wallet.value = null
        opened?.reminders?.close()
        opened?.monitor?.stop()
        vault.clear(locked = reason == ACCOUNT_LOCKED)
        WalletSyncWorker.cancel(context, old.id)
        cleanup.execute {
            runCatching { opened?.repository?.close() }
            runCatching { remoteLogout(old.access) }
        }
    }
}

internal class AccountClosed : IOException()
