package com.example.smartpay.data

import android.content.Context
import android.os.Handler
import android.os.Looper
import com.example.smartpay.notifications.ImportHealth
import com.example.smartpay.notifications.ImportWorker
import com.example.smartpay.notifications.NotificationEnvelope
import com.example.smartpay.notifications.NotificationIntake
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.time.LocalDate
import java.time.YearMonth
import java.util.concurrent.Executors
import java.util.concurrent.ConcurrentLinkedQueue
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.Callable

data class ImportSettings(
    val enabled: Boolean = false,
    val packages: Set<String> = emptySet(),
    val enabledAt: Long = 0,
    val lastResult: String = "Chưa nhận thông báo từ nguồn đã chọn.",
    val lastReceivedAt: Long = 0,
    val sourceStartedAt: Map<String, Long> = emptyMap(),
    val lastDisconnectedAt: Long = 0,
    val lastRecoveryAt: Long = 0,
    val captureFailure: Boolean = false
) {
    fun accepts(packageName: String, postTime: Long): Boolean = enabled && packageName in packages &&
        postTime >= maxOf(enabledAt, sourceStartedAt[packageName] ?: enabledAt)
}

class WalletRepository(
    private val context: Context,
    databaseName: String = "smartpay.db",
    preferencesName: String = "notification_import",
    private val ownerId: String? = null,
    private val onDirty: (() -> Unit)? = null,
    private val onWalletUpdated: ((WalletSnapshot) -> Unit)? = null,
    private val scheduleForTest: (() -> Unit)? = null
) : AutoCloseable {
    private val database = WalletDatabase(context, databaseName)
    private val inbox = NotificationInbox(database)
    private val preferences = context.getSharedPreferences(preferencesName, Context.MODE_PRIVATE)
    private val queue = Executors.newSingleThreadExecutor()
    private val main = Handler(Looper.getMainLooper())
    private val publishScheduled = AtomicBoolean(false)
    private val captureScheduled = AtomicBoolean(false)
    private val incoming = ConcurrentLinkedQueue<Pair<NotificationEnvelope, Boolean>>()
    private val sourceNames = mutableMapOf<String, String>()
    @Volatile private var closed = false
    // Accessed only on queue. Coalesces a burst into one worker, then at most one successor per batch.
    private var workerScheduled = false
    private val _wallet = MutableStateFlow(WalletSnapshot())
    val wallet = _wallet.asStateFlow()
    val initialSyncFinished = MutableStateFlow(false)
    private val _health = MutableStateFlow(ImportHealth())
    val importHealth = _health.asStateFlow()
    private val _settings = MutableStateFlow(readSettings())
    val settings = _settings.asStateFlow()
    val listenerConnected = MutableStateFlow(false)
    val recoveryRequests = MutableStateFlow(0L)
    val recoveryRunning = MutableStateFlow(false)
    val error = MutableStateFlow<String?>(null)

    init { refresh() }

    private fun readSettings(): ImportSettings {
        val packages = preferences.getStringSet("packages", emptySet())!!.toSet()
        val enabledAt = preferences.getLong("enabled_at", 0)
        return ImportSettings(preferences.getBoolean("enabled", false), packages, enabledAt,
            preferences.getString("last_result", "Chưa nhận thông báo từ nguồn đã chọn.")!!,
            preferences.getLong("last_received", 0), packages.associateWith { preferences.getLong("source_since:$it", enabledAt) },
            preferences.getLong("last_disconnected", 0), preferences.getLong("last_recovery", 0), preferences.getBoolean("capture_failure", false))
    }

    private fun runSafely(action: () -> Unit) {
        if (closed) return
        queue.execute {
            try { action() }
            catch (_: Exception) { error.value = "Chưa lưu được dữ liệu. Kiểm tra dung lượng trống rồi bấm Thử lưu lại; các mục đã nhận vào hàng đợi vẫn được giữ." }
        }
    }

    fun refresh() = runSafely { reload(); schedulePending() }
    internal fun afterSync() = runSafely {
        reload()
        initialSyncFinished.value = true
        schedulePending()
    }
    internal fun pendingReviewCount(day: LocalDate, through: LocalDate = day): Int {
        if (closed) return 0
        // Do not rely on the initial empty StateFlow when an alarm starts a cold process.
        return runCatching { queue.submit(Callable { database.pendingReviewCount(day, through) }).get(5, TimeUnit.SECONDS) }
            .getOrDefault(0)
    }
    private fun reload() {
        _wallet.value = database.snapshot(YearMonth.now().toString())
        onWalletUpdated?.invoke(_wallet.value)
        _health.value = inbox.health()
        if (onDirty != null && WalletSyncStore(database).dirty()) onDirty.invoke()
    }

    private fun publishSoon() {
        if (publishScheduled.compareAndSet(false, true)) main.postDelayed({
            publishScheduled.set(false)
            runSafely { reload() }
        }, 250)
    }

    private fun schedulePending() {
        val current = settings.value
        if (!current.enabled || workerScheduled || !inbox.hasPending(current.packages)) return
        workerScheduled = true
        try {
            if (scheduleForTest != null) scheduleForTest.invoke() else {
                val result = ImportWorker.schedule(context, ownerId).result
                result.addListener({
                    runCatching { result.get() }.onFailure {
                        workerScheduled = false
                        error.value = "Giao dịch đã vào hàng đợi nhưng chưa lên lịch lưu được. Bấm Thử lưu lại."
                    }
                }, queue)
            }
        } catch (failure: Exception) { workerScheduled = false; throw failure }
    }

    /** Worker thread waits for one bounded batch on the same serial queue as intake and user edits. */
    fun processPendingBlocking() {
        queue.submit {
            try {
                val current = settings.value
                if (current.enabled) inbox.processBatch(current.packages)
                workerScheduled = false
                reload()
                error.value = null
                schedulePending()
            } catch (failure: Exception) {
                error.value = "Có giao dịch đang chờ lưu. SmartPay sẽ thử lại; bạn cũng có thể bấm Thử lưu lại."
                throw failure
            }
        }.get(60, TimeUnit.SECONDS)
    }

    fun retryPending() = runSafely {
        val current = settings.value
        if (current.enabled) inbox.processBatch(current.packages)
        workerScheduled = false
        reload()
        error.value = null
        schedulePending()
    }

    fun setBalanceBlocking(expected: WalletBalance, target: Long, opening: Boolean) {
        queue.submit {
            try {
                database.setBalance(expected, target, opening)
            } catch (stale: StaleBalance) {
                reload()
                throw stale
            }
            refreshAfterCommit()
        }.get()
    }

    fun saveTransactionBlocking(draft: TransactionDraft) {
        queue.submit {
            database.saveDraft(draft)
            refreshAfterCommit()
        }.get()
    }

    fun changeTransactionBlocking(change: TransactionChange) {
        queue.submit {
            try {
                database.applyChange(change)
            } catch (stale: StaleTransaction) {
                reload()
                throw stale
            }
            refreshAfterCommit()
        }.get()
    }

    fun saveBudgetPlanBlocking(month: YearMonth, amounts: Map<SpendingCategory, Long>) {
        queue.submit {
            val current = YearMonth.now()
            require(month.year >= 1900 && month <= current.plusMonths(1))
            database.setBudgetPlan(month.toString(), amounts, forPastReview = month < current)
            refreshAfterCommit()
        }.get()
    }

    fun createBudgetBlocking(month: YearMonth, category: SpendingCategory, amount: Long) {
        queue.submit {
            require(month == YearMonth.now())
            database.createBudget(month.toString(), category, amount)
            refreshAfterCommit()
        }.get()
    }

    fun transferBudgetBlocking(transfer: BudgetTransfer) {
        queue.submit {
            try {
                database.applyBudgetTransfer(transfer)
            } catch (stale: StaleBudgetAdvice) {
                reload()
                throw stale
            }
            refreshAfterCommit()
        }.get()
    }

    private fun refreshAfterCommit() {
        runCatching { reload() }.onFailure {
            error.value = "Dữ liệu đã lưu nhưng chưa tải lại được giao diện. Hãy đóng và mở lại SmartPay."
        }
    }
    fun confirmCategory(id: Long, category: SpendingCategory) = runSafely {
        val message = "Danh mục không còn trong ngân sách tháng này. Hãy chọn lại."
        if (!database.confirmCategory(id, category)) error.value = message
        else if (error.value == message) error.value = null
        reload()
    }
    fun deleteTransaction(id: Long) = runSafely { database.deleteTransaction(id); reload() }
    fun setBudget(category: SpendingCategory, amount: Long) {
        if (category == SpendingCategory.OTHER || amount !in 0..999_999_999_999L) return
        runSafely { database.setBudget(YearMonth.now().toString(), category, amount); reload() }
    }
    fun resolveImport(id: String, amount: Long, income: Boolean, category: SpendingCategory?, date: LocalDate) =
        runSafely { inbox.resolve(id, amount, income, category, date); reload() }
    fun dismissImport(id: String) = runSafely { inbox.dismiss(id); reload() }
    fun addMissingTransaction(amount: Long, income: Boolean, category: SpendingCategory?, date: LocalDate) {
        if (amount !in 1..999_999_999_999L) return
        runSafely {
            val selected = if (income) null else database.fundedCategory(date, category)
            database.insert(Transaction(0, if (income) "Khoản thu bổ sung" else "Khoản chi bổ sung",
                amount, date, selected, income, needsReview = !income && selected == null))
            reload()
        }
    }

    fun createBackupBlocking(): WalletBackup {
        awaitIdle()
        return queue.submit(Callable { WalletBackupStore(database).snapshot() }).get()
    }

    fun restoreBackupBlocking(backup: WalletBackup) {
        queue.submit {
            if (settings.value.enabled) throw BackupException("Tắt ghi tự động từ ngân hàng trước khi khôi phục.")
            WalletBackupStore(database).restoreToEmpty(backup)
            // The commit already succeeded; a later refresh failure must not be reported as a rollback.
            runCatching { reload() }.onFailure {
                error.value = "Dữ liệu đã khôi phục nhưng chưa tải lại được giao diện. Hãy đóng và mở lại SmartPay."
            }
        }.get()
    }

    @Synchronized fun selectPackage(packageName: String, selected: Boolean) {
        val packages = _settings.value.packages.toMutableSet()
        val editor = preferences.edit()
        if (selected && packages.add(packageName)) editor.putLong("source_since:$packageName", System.currentTimeMillis())
        if (!selected) packages.remove(packageName)
        editor.putStringSet("packages", packages)
        if (packages.isEmpty()) editor.putBoolean("enabled", false)
        editor.apply()
        _settings.value = readSettings()
        refresh()
    }

    @Synchronized fun setImportEnabled(enabled: Boolean) {
        if (enabled == _settings.value.enabled || (enabled && _settings.value.packages.isEmpty())) return
        preferences.edit().putBoolean("enabled", enabled)
            .putLong("enabled_at", if (enabled) System.currentTimeMillis() else 0).apply()
        _settings.value = readSettings()
        refresh()
    }

    fun accepts(packageName: String, postTime: Long) = settings.value.accepts(packageName, postTime)

    @Synchronized fun markConnection(connected: Boolean) {
        listenerConnected.value = connected
        if (!connected && settings.value.enabled) preferences.edit().putLong("last_disconnected", System.currentTimeMillis()).apply()
        _settings.value = readSettings()
    }

    fun requestRecovery() {
        recoveryRequests.value += 1
        retryPending()
    }

    @Synchronized fun finishRecovery(success: Boolean) {
        if (success) preferences.edit().putLong("last_recovery", System.currentTimeMillis()).apply()
        else error.value = "Chưa đọc lại được thông báo còn trên máy. Kiểm tra quyền và thử lại."
        recoveryRunning.value = false
        _settings.value = readSettings()
    }

    @Synchronized fun acknowledgeGap() {
        preferences.edit().putBoolean("capture_failure", false).putLong("last_disconnected", 0).apply()
        _settings.value = readSettings()
    }

    @Synchronized private fun receivedAt(time: Long) {
        preferences.edit().putLong("last_received", maxOf(time, settings.value.lastReceivedAt))
            .putString("last_result", "Đã tiếp nhận thông báo. Xem kết quả trong mục Theo dõi ghi nhận.").apply()
        _settings.value = readSettings()
    }

    fun capture(envelope: NotificationEnvelope, recovered: Boolean = false) {
        if (!accepts(envelope.packageName, envelope.postTime)) return
        incoming.add(envelope to recovered)
        scheduleCapture()
    }

    private fun scheduleCapture() {
        if (closed || !captureScheduled.compareAndSet(false, true)) return
        runSafely {
            try {
                val batch = buildList {
                    repeat(50) {
                        val candidate = incoming.poll() ?: return@repeat
                        if (accepts(candidate.first.packageName, candidate.first.postTime)) add(candidate)
                    }
                }
                if (batch.isNotEmpty()) {
                    try {
                        // First durable boundary, one small commit per burst. No bank text is persisted.
                        val history = wallet.value
                        val accepted = batch.flatMap { (event, recovered) ->
                            val source = sourceNames.getOrPut(event.packageName) {
                                runCatching { context.packageManager.getApplicationLabel(context.packageManager.getApplicationInfo(event.packageName, 0)).toString() }
                                    .getOrDefault(event.packageName)
                            }
                            NotificationIntake.prepare(event, source, recovered, history.categoriesAt(event.postTime))
                        }
                        if (accepted.isEmpty()) return@runSafely
                        inbox.stage(accepted.map { history.personalize(it) })
                        receivedAt(accepted.maxOf { it.postTime })
                    } catch (_: Exception) {
                        synchronized(this) {
                            preferences.edit().putBoolean("capture_failure", true).apply()
                            _settings.value = readSettings()
                        }
                        error.value = "Không ghi được thông báo vào bộ nhớ. Giữ thông báo trên máy, giải phóng dung lượng rồi bấm Kiểm tra & khôi phục."
                        return@runSafely
                    }
                    publishSoon()
                    schedulePending()
                }
            } finally {
                captureScheduled.set(false)
                if (incoming.isNotEmpty()) scheduleCapture()
            }
        }
    }

    internal fun awaitIdle() {
        do { queue.submit {}.get(60, TimeUnit.SECONDS) }
        while (captureScheduled.get() || incoming.isNotEmpty())
    }
    override fun close() {
        awaitIdle()
        closed = true
        queue.submit { database.close() }.get(60, TimeUnit.SECONDS)
        queue.shutdown()
    }
}
