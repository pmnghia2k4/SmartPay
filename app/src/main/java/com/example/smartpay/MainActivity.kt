package com.example.smartpay

import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import android.content.Intent
import android.provider.Settings
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import com.example.smartpay.ui.SmartPayApp
import com.example.smartpay.ui.GuestHome
import com.example.smartpay.ui.StartupSplash
import com.example.smartpay.ui.WalletViewModel
import com.example.smartpay.ui.BackupViewModel
import com.example.smartpay.ui.ProfileViewModel
import androidx.activity.result.contract.ActivityResultContracts
import java.time.LocalDateTime
import java.time.YearMonth
import java.time.format.DateTimeFormatter
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import com.example.smartpay.reminders.ReminderState
import com.example.smartpay.reminders.ReviewSchedule
import java.time.LocalDate
import androidx.compose.runtime.getValue
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Surface
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.lifecycle.ViewModelProvider
import com.example.smartpay.cloud.OpenWallet
import com.example.smartpay.ui.theme.SmartPayTheme

class MainActivity : ComponentActivity() {
    private lateinit var opened: OpenWallet
    private lateinit var wallet: WalletViewModel
    private lateinit var backup: BackupViewModel
    private var reminders by mutableStateOf(ReminderState())
    private var reminderDay by mutableStateOf<LocalDate?>(null)
    private var walletNotice by mutableStateOf(false)
    private val requestNotifications = registerForActivityResult(ActivityResultContracts.RequestPermission()) {
        if (::opened.isInitialized) {
            reminders = opened.reminders.state()
            if (it) opened.repository.refresh()
        }
    }

    private fun changeWalletAlerts(enabled: Boolean) {
        opened.reminders.setWalletAlerts(enabled)
        reminders = opened.reminders.state()
        if (enabled && Build.VERSION.SDK_INT >= 33 &&
            checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) {
            requestNotifications.launch(Manifest.permission.POST_NOTIFICATIONS)
        } else if (enabled) opened.repository.refresh()
    }

    private fun changeReminder(value: ReviewSchedule) {
        val enabling = value.enabled && !reminders.schedule.enabled
        opened.reminders.update(value)
        reminders = opened.reminders.state()
        if (enabling && Build.VERSION.SDK_INT >= 33 &&
            checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) {
            requestNotifications.launch(Manifest.permission.POST_NOTIFICATIONS)
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        if (::opened.isInitialized) handleNotice(intent)
    }

    private fun handleNotice(intent: Intent) {
        reminderDay = opened.reminders.reviewDate(intent)
        walletNotice = opened.reminders.isWalletAlert(intent)
    }
    private val createBackup = registerForActivityResult(ActivityResultContracts.CreateDocument("application/json")) { uri ->
        uri?.let { backup.export(it) }
    }
    private val openBackup = registerForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        uri?.let { backup.preview(it) }
    }
    override fun onCreate(savedInstanceState: Bundle?) {
        setTheme(R.style.Theme_SmartPay)
        super.onCreate(savedInstanceState)
        val launchedFromIcon = savedInstanceState == null && intent.action == Intent.ACTION_MAIN
        val accounts = (application as SmartPayApplication).accounts
        // The monitor can close a restored session while this activity is being created.
        val profileModel = synchronized(accounts) {
            accounts.wallet.value?.let { current ->
                opened = current
                wallet = ViewModelProvider(this)[WalletViewModel::class.java]
                backup = ViewModelProvider(this)[BackupViewModel::class.java]
                ViewModelProvider(this)[ProfileViewModel::class.java]
            }
        }
        if (savedInstanceState == null && profileModel != null) handleNotice(intent)
        enableEdgeToEdge()
        setContent {
            val active by accounts.wallet.collectAsState()
            if (profileModel != null && active !== opened) {
                LaunchedEffect(Unit) { openLogin() }
                return@setContent
            }
            var splash by remember { mutableStateOf(launchedFromIcon) }
            if (splash) {
                StartupSplash { splash = false }
                return@setContent
            }
            if (profileModel == null) {
                // The public preview never creates a wallet, observes transactions or requests permissions.
                SmartPayTheme {
                    GuestHome(onLogin = { requestAccount(false) }, onRegister = { requestAccount(true) })
                }
                return@setContent
            }
            val syncStatus by accounts.syncStatus.collectAsState()
            val checking by opened.monitor.checking.collectAsState()
            val profile by opened.profile.collectAsState()
            val profileEdit by profileModel.edit.collectAsState()
            val snapshot by wallet.wallet.collectAsState()
            val initialSyncFinished by wallet.initialSyncFinished.collectAsState()
            val importSettings by wallet.settings.collectAsState()
            val access by wallet.accessGranted.collectAsState()
            val connected by wallet.listenerConnected.collectAsState()
            val sources by wallet.sources.collectAsState()
            val today by wallet.today.collectAsState()
            val error by wallet.error.collectAsState()
            val importHealth by wallet.importHealth.collectAsState()
            val recoveryRunning by wallet.recoveryRunning.collectAsState()
            val backupState by backup.state.collectAsState()
            val saveState by wallet.saveState.collectAsState()
            SmartPayTheme {
                SmartPayApp(
                    walletSnapshot = snapshot,
                    initialSyncFinished = initialSyncFinished,
                    onSetBalance = wallet::setBalance,
                    onReloadWallet = wallet::refresh,
                    reminders = reminders,
                    onReminderChange = ::changeReminder,
                    onWalletAlertsChange = ::changeWalletAlerts,
                    walletNotice = walletNotice,
                    onWalletNoticeOpened = { walletNotice = false },
                    reminderDay = reminderDay,
                    onReminderOpened = { reminderDay = null },
                    accountEmail = opened.email,
                    syncStatus = syncStatus,
                    onSync = accounts::syncNow,
                    onLogout = accounts::leave,
                    profile = profile,
                    profileEdit = profileEdit,
                    onRefreshProfile = profileModel::refresh,
                    onSaveProfile = profileModel::save,
                    onChangePassword = profileModel::password,
                    onResetProfileEdit = profileModel::reset,
                    transactions = snapshot.transactions,
                    provisionalTransactions = snapshot.provisionalTransactions,
                    onAddTransaction = wallet::saveTransaction,
                    onChangeTransaction = wallet::changeTransaction,
                    onConfirmCategory = wallet::confirmCategory,
                    budgets = snapshot.budgetHistory[YearMonth.from(today).toString()].orEmpty(),
                    budgetHistory = snapshot.budgetHistory,
                    saveState = saveState,
                    onClearSaveState = wallet::clearSaveState,
                    onSaveBudgetPlan = wallet::saveBudgetPlan,
                    onSetBudget = wallet::setBudget,
                    onCreateBudget = wallet::createBudget,
                    onApplyBudgetTransfer = wallet::applyBudgetTransfer,
                    onDeleteTransaction = wallet::deleteTransaction,
                    importSettings = importSettings,
                    sources = sources,
                    accessGranted = access,
                    listenerConnected = connected,
                    onSelectSource = wallet::selectPackage,
                    onSetImportEnabled = wallet::setImportEnabled,
                    onOpenNotificationSettings = {
                        runCatching { startActivity(Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS)) }
                            .onFailure { Toast.makeText(this, "Mở Cài đặt Android → Quyền truy cập thông báo → SmartPay.", Toast.LENGTH_LONG).show() }
                    },
                    today = today,
                    error = error,
                    importHealth = importHealth,
                    recoveryRunning = recoveryRunning,
                    onRecoverNotifications = wallet::recoverNotifications,
                    onRetryImports = wallet::retryImports,
                    onResolveImport = wallet::resolveImport,
                    onDismissImport = wallet::dismissImport,
                    onAcknowledgeGap = wallet::acknowledgeGap,
                    onAddMissingTransaction = wallet::addMissingTransaction,
                    backupState = backupState,
                    onExportBackup = {
                        backup.cancelPreview()
                        val timestamp = LocalDateTime.now().format(DateTimeFormatter.ofPattern("yyyyMMdd-HHmmss"))
                        runCatching { createBackup.launch("SmartPay-$timestamp.json") }
                            .onFailure { Toast.makeText(this, "Không mở được trình chọn tệp trên thiết bị này.", Toast.LENGTH_LONG).show() }
                    },
                    onImportBackup = {
                        backup.cancelPreview()
                        runCatching { openBackup.launch(arrayOf("application/json", "application/octet-stream", "text/plain")) }
                            .onFailure { Toast.makeText(this, "Không mở được trình chọn tệp trên thiết bị này.", Toast.LENGTH_LONG).show() }
                    },
                    onRestoreBackup = backup::restore,
                    onCancelBackupPreview = backup::cancelPreview
                )
                // Cover the wallet and any open editor until the resume check finishes.
                if (checking) Dialog(
                    onDismissRequest = {},
                    properties = DialogProperties(dismissOnBackPress = false, dismissOnClickOutside = false,
                        usePlatformDefaultWidth = false)
                ) {
                    Surface(Modifier.fillMaxSize()) {
                        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { CircularProgressIndicator() }
                    }
                }
            }
        }
    }
    override fun onStart() {
        super.onStart()
        if (::opened.isInitialized) opened.monitor.visible(true)
    }

    override fun onStop() {
        if (::opened.isInitialized) opened.monitor.visible(false)
        super.onStop()
    }

    override fun onResume() {
        super.onResume()
        if (::opened.isInitialized) {
            if ((application as SmartPayApplication).accounts.wallet.value !== opened) return openLogin()
            reminders = opened.reminders.state()
            opened.reminders.ensureScheduled()
            wallet.refresh()
            (application as SmartPayApplication).accounts.schedule()
        } else if ((application as SmartPayApplication).accounts.wallet.value != null) {
            recreate()
        }
    }

    private fun requestAccount(register: Boolean) {
        if (isFinishing) return
        startActivity(Intent(this, AccountActivity::class.java)
            .putExtra(AccountActivity.REGISTER, register)
            .addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP))
    }

    private fun openLogin() {
        if (isFinishing) return
        startActivity(Intent(this, AccountActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK
        })
        finish()
    }
}

