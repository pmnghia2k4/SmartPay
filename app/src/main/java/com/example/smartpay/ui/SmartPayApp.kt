package com.example.smartpay.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.example.smartpay.data.ImportSettings
import com.example.smartpay.data.WalletSnapshot
import com.example.smartpay.data.WalletBalance
import com.example.smartpay.data.summarizeMonth
import com.example.smartpay.reminders.ReminderState
import com.example.smartpay.reminders.ReviewSchedule
import com.example.smartpay.reminders.ReviewPeriod
import com.example.smartpay.cloud.AvatarColor
import com.example.smartpay.cloud.UserProfile
import com.example.smartpay.data.BudgetAdvice
import com.example.smartpay.data.BudgetTransfer
import com.example.smartpay.data.inMonth
import com.example.smartpay.data.monthLabel
import com.example.smartpay.data.SpendingCategory
import com.example.smartpay.data.activeBudgetCategories
import com.example.smartpay.data.Transaction
import com.example.smartpay.data.ProvisionalTransaction
import com.example.smartpay.data.transactionsForTotals
import com.example.smartpay.data.forecastSpending
import com.example.smartpay.data.SpendingForecast
import com.example.smartpay.data.UnusualExpense
import com.example.smartpay.data.unusualExpenses
import androidx.compose.runtime.key
import androidx.compose.runtime.produceState
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import com.example.smartpay.data.TransactionDraft
import com.example.smartpay.data.TransactionChange
import com.example.smartpay.data.MovementType
import com.example.smartpay.data.entryDate
import com.example.smartpay.data.TransactionFilter
import com.example.smartpay.data.TransactionSelection
import com.example.smartpay.data.LoopAction
import com.example.smartpay.data.nextSpendingStep
import com.example.smartpay.data.budgetPlanDefaults
import com.example.smartpay.data.formatMoney
import com.example.smartpay.data.newestFirst
import com.example.smartpay.data.spentIn
import com.example.smartpay.ui.components.BudgetCard
import com.example.smartpay.ui.components.EmptyTransactions
import com.example.smartpay.ui.components.SmartPayIcons
import com.example.smartpay.ui.components.TransactionRow
import com.example.smartpay.ui.home.HomeScreen
import com.example.smartpay.ui.theme.SmartPayCream
import com.example.smartpay.ui.theme.SmartPayExpense
import com.example.smartpay.ui.theme.SmartPayIncome
import com.example.smartpay.ui.theme.SmartPayMuted
import com.example.smartpay.ui.theme.SmartPayOutline
import com.example.smartpay.ui.theme.SmartPayPurple
import com.example.smartpay.ui.theme.SmartPayPurpleInk
import com.example.smartpay.ui.theme.SmartPayPurpleSoft
import com.example.smartpay.ui.theme.SmartPaySurface
import com.example.smartpay.ui.theme.SmartPayTheme
import com.example.smartpay.ui.theme.SmartPayWarningSurface
import java.time.format.DateTimeFormatter
import java.time.LocalDate
import java.time.YearMonth
import kotlinx.coroutines.launch
import com.example.smartpay.notifications.ImportHealth

private enum class Destination(val label: String, val icon: ImageVector) {
    HOME("Trang chủ", SmartPayIcons.Home),
    TRANSACTIONS("Giao dịch", SmartPayIcons.Transactions),
    BUDGET("Ngân sách", SmartPayIcons.Budget),
    PROFILE("Cá nhân", SmartPayIcons.Profile)
}

@Composable
internal fun SmartPayApp(
    transactions: List<Transaction>,
    onAddTransaction: (TransactionDraft) -> Unit,
    onConfirmCategory: (Long, SpendingCategory) -> Unit,
    budgets: Map<SpendingCategory, Long> = emptyMap(),
    onSetBudget: (SpendingCategory, Long) -> Unit = { _, _ -> },
    onDeleteTransaction: (Long) -> Unit = {},
    importSettings: ImportSettings = ImportSettings(),
    sources: List<NotificationSource> = emptyList(),
    accessGranted: Boolean = false,
    listenerConnected: Boolean = false,
    onSelectSource: (String, Boolean) -> Unit = { _, _ -> },
    onSetImportEnabled: (Boolean) -> Unit = {},
    onOpenNotificationSettings: () -> Unit = {},
    today: LocalDate = LocalDate.now(),
    error: String? = null,
    importHealth: ImportHealth = ImportHealth(),
    recoveryRunning: Boolean = false,
    onRecoverNotifications: () -> Unit = {},
    onRetryImports: () -> Unit = {},
    onResolveImport: (String, Long, Boolean, SpendingCategory?, LocalDate) -> Unit = { _, _, _, _, _ -> },
    onDismissImport: (String) -> Unit = {},
    onAcknowledgeGap: () -> Unit = {},
    onAddMissingTransaction: (Long, Boolean, SpendingCategory?, LocalDate) -> Unit = { _, _, _, _ -> },
    backupState: BackupUiState = BackupUiState(),
    onExportBackup: () -> Unit = {},
    onImportBackup: () -> Unit = {},
    onRestoreBackup: () -> Unit = {},
    onCancelBackupPreview: () -> Unit = {},
    budgetHistory: Map<String, Map<SpendingCategory, Long>> = emptyMap(),
    saveState: WalletSaveState = WalletSaveState(),
    onClearSaveState: () -> Unit = {},
    onSaveBudgetPlan: (YearMonth, Map<SpendingCategory, Long>) -> Unit = { _, _ -> },
    provisionalTransactions: List<ProvisionalTransaction> = emptyList(),
    accountEmail: String? = null,
    syncStatus: String = "",
    onSync: () -> Unit = {},
    onLogout: () -> Unit = {},
    profile: UserProfile = UserProfile(),
    profileEdit: ProfileEditState = ProfileEditState(),
    onRefreshProfile: () -> Unit = {},
    onSaveProfile: (String, AvatarColor) -> Unit = { _, _ -> },
    onChangePassword: (String, String) -> Unit = { _, _ -> },
    onResetProfileEdit: () -> Unit = {},
    onCreateBudget: (YearMonth, SpendingCategory, Long) -> Unit = { _, _, _ -> },
    onApplyBudgetTransfer: (BudgetTransfer) -> Unit = {},
    reminders: ReminderState = ReminderState(),
    onReminderChange: (ReviewSchedule) -> Unit = {},
    onWalletAlertsChange: (Boolean) -> Unit = {},
    walletNotice: Boolean = false,
    onWalletNoticeOpened: () -> Unit = {},
    reminderDay: LocalDate? = null,
    onReminderOpened: () -> Unit = {},
    onChangeTransaction: (TransactionChange) -> Unit = {},
    walletSnapshot: WalletSnapshot? = null,
    initialSyncFinished: Boolean = true,
    onReloadWallet: () -> Unit = {},
    onSetBalance: (WalletBalance, Long, Boolean) -> Unit = { _, _, _ -> }
) {
    // An empty StateFlow at startup is not proof of a new account. Wait for the first local
    // snapshot and, on an empty device, the account's synced ledger before onboarding.
    if (walletSnapshot != null) {
        val awaitFirstDownload = if (walletSnapshot.loaded) remember { walletSnapshot.needsOpeningBalance } else true
        if (!walletSnapshot.loaded || (!initialSyncFinished && awaitFirstDownload)) {
            BalanceLoading(walletSnapshot.loaded, error, onRetry = { onReloadWallet(); onSync() }, onLogout = onLogout)
            return
        }
        if (walletSnapshot.needsOpeningBalance) {
            OpeningBalanceScreen(saveState, { onSetBalance(walletSnapshot.balance, it, true) }, onLogout)
            return
        }
    }
    val balance = walletSnapshot?.balance ?: remember(transactions, provisionalTransactions) {
        WalletSnapshot(transactions, provisionalTransactions = provisionalTransactions).balance
    }
    var adjusting by rememberSaveable { mutableStateOf(false) }
    var balanceHidden by rememberSaveable { mutableStateOf(false) }
    var destination by rememberSaveable { mutableStateOf(Destination.HOME) }
    val budgetListState = rememberLazyListState()
    var showInsight by rememberSaveable { mutableStateOf(false) }
    var showAdd by rememberSaveable { mutableStateOf(false) }
    var showNotificationInfo by rememberSaveable { mutableStateOf(false) }
    var showBackup by rememberSaveable { mutableStateOf(false) }
    var showMonthReview by rememberSaveable { mutableStateOf(false) }
    var reviewMonth by rememberSaveable { mutableStateOf(YearMonth.from(today).toString()) }
    var planMonth by rememberSaveable { mutableStateOf<String?>(null) }
    var planForReview by rememberSaveable { mutableStateOf(false) }
    var planSource by rememberSaveable { mutableStateOf(YearMonth.from(today).toString()) }
    var transactionSelection by rememberSaveable { mutableStateOf(TransactionSelection()) }
    var transactionMonth by rememberSaveable { mutableStateOf<String?>(null) }
    var reviewDate by rememberSaveable { mutableStateOf<String?>(null) }
    var transactionCategory by rememberSaveable { mutableStateOf<SpendingCategory?>(null) }
    val snackbar = remember { SnackbarHostState() }
    val messageScope = rememberCoroutineScope()
    var selectedId by rememberSaveable { mutableStateOf<Long?>(null) }
    var refundPickerId by rememberSaveable { mutableStateOf<Long?>(null) }
    val linkRefund: (Transaction) -> Unit = {
        onClearSaveState()
        selectedId = null
        refundPickerId = it.id
    }
    var editingBudget by rememberSaveable { mutableStateOf<SpendingCategory?>(null) }
    val budgetBeingEdited = editingBudget?.takeUnless { it == SpendingCategory.OTHER }
    var createBudgetMonth by rememberSaveable { mutableStateOf<String?>(null) }
    val totals = remember(transactions, provisionalTransactions) { transactionsForTotals(transactions, provisionalTransactions) }
    val monthly = remember(totals, today) { totals.inMonth(today) }
    // A changed wallet must never display a forecast from the previous snapshot.
    val analysis = key(totals, today, budgets) {
        produceState<Pair<SpendingForecast, List<UnusualExpense>>?>(null) {
            value = withContext(Dispatchers.Default) {
                forecastSpending(today, totals, budgets) to unusualExpenses(today, transactions)
            }
        }.value
    }
    val forecast = analysis?.first
    val unusual = analysis?.second.orEmpty()
    val currentMonth = YearMonth.from(today)
    val estimated = balance.latest == null || provisionalTransactions.isNotEmpty()
    val provisionalExpenseCount = provisionalTransactions.count { !it.isIncome && YearMonth.from(it.date) == currentMonth }
    val allBudgets = budgetHistory + (currentMonth.toString() to budgets)
    val available = remember(allBudgets) { allBudgets.mapValues { it.value.activeBudgetCategories() } }
    val categoriesOn: (LocalDate) -> List<SpendingCategory> = { date -> available[YearMonth.from(date).toString()].orEmpty() }
    val openReviewPlan: (LocalDate) -> Unit = { date ->
        onClearSaveState()
        val month = YearMonth.from(date).toString()
        planSource = month
        planMonth = month
        planForReview = true
    }
    val nextStep = nextSpendingStep(transactions, budgets, allBudgets, importHealth, importSettings, accessGranted, listenerConnected, today)
    val openEntry = { onClearSaveState(); showAdd = true }
    val openAdvice = { onClearSaveState(); showInsight = true }
    val openSummary = { reviewMonth = currentMonth.toString(); showMonthReview = true }
    val showAll = { transactionSelection = TransactionSelection(); transactionMonth = null; reviewDate = null; transactionCategory = null; destination = Destination.TRANSACTIONS }
    fun openReview(month: YearMonth?, day: LocalDate? = null) {
        showAll()
        transactionMonth = month?.toString()
        reviewDate = day?.toString()
        transactionSelection = TransactionSelection(TransactionFilter.REVIEW)
    }

    val checkWallet = {
        onClearSaveState()
        destination = Destination.HOME
        adjusting = balance.amount < 0
    }
    if (adjusting) AdjustBalanceDialog(balance, saveState,
        onDismiss = { adjusting = false; onClearSaveState() },
        onSave = { onSetBalance(balance, it, false) },
        onTransactions = { adjusting = false; onClearSaveState(); showAll() })

    LaunchedEffect(walletNotice) {
        if (!walletNotice) return@LaunchedEffect
        // Avoid throwing away an unsaved entry when the user taps a notification mid-edit.
        if (!saveState.saving && !showAdd && selectedId == null && refundPickerId == null && planMonth == null && createBudgetMonth == null &&
            editingBudget == null && !adjusting && !showInsight && !showMonthReview && !showNotificationInfo && !showBackup) {
            checkWallet()
        } else snackbar.showSnackbar("Số dư vừa thay đổi. Xem cảnh báo tại Cá nhân → Thông báo.")
        onWalletNoticeOpened()
    }

    LaunchedEffect(reminderDay) {
        if (reminderDay == null) return@LaunchedEffect
        adjusting = false
        showInsight = false; showAdd = false; showMonthReview = false; showNotificationInfo = false; showBackup = false
        planMonth = null; createBudgetMonth = null; editingBudget = null; selectedId = null; refundPickerId = null
        planForReview = false
        val period = ReviewPeriod(reminderDay)
        openReview(period.month, reminderDay.takeIf { period.month == null })
        onReminderOpened()
    }

    LaunchedEffect(saveState.completed) {
        if (saveState.completed) {
            adjusting = false
            val message = saveState.message
            if (planForReview) {
                // The selected row, list position and all filters belong to the original review.
                planMonth = null
                planForReview = false
                onClearSaveState()
                messageScope.launch { snackbar.showSnackbar(message) }
                return@LaunchedEffect
            }
            if (selectedId != null || refundPickerId != null) {
                refundPickerId = null
                selectedId = null
                onClearSaveState()
                messageScope.launch { snackbar.showSnackbar(message) }
                return@LaunchedEffect
            }
            if (showInsight) {
                showInsight = false
                destination = Destination.BUDGET
                onClearSaveState()
                messageScope.launch { snackbar.showSnackbar(message) }
                return@LaunchedEffect
            }
            if (createBudgetMonth != null) {
                createBudgetMonth = null
                budgetListState.requestScrollToItem(0)
                onClearSaveState()
                messageScope.launch { snackbar.showSnackbar(message) }
                return@LaunchedEffect
            }
            val savedMonth = saveState.savedMonth?.let(YearMonth::parse)
            val returnToBudget = planMonth != null && destination == Destination.BUDGET
            showAdd = false; planMonth = null; showMonthReview = false
            if (returnToBudget) budgetListState.requestScrollToItem(0) else destination = Destination.HOME
            onClearSaveState()
            messageScope.launch {
                val result = snackbar.showSnackbar(message, actionLabel = savedMonth?.let { if (it > currentMonth) "Xem kế hoạch" else "Xem tổng kết" })
                if (result == SnackbarResult.ActionPerformed && savedMonth != null) {
                    if (savedMonth > YearMonth.from(today)) {
                        planSource = savedMonth.toString(); planMonth = savedMonth.toString()
                    } else { reviewMonth = savedMonth.toString(); showMonthReview = true }
                }
            }
        }
    }

    planMonth?.let { value ->
        BudgetPlanDialog(YearMonth.parse(value), budgetPlanDefaults(allBudgets[planSource].orEmpty(), allBudgets[value].orEmpty()), saveState,
            onDismiss = { planMonth = null; planForReview = false; onClearSaveState() },
            onSave = { onSaveBudgetPlan(YearMonth.parse(value), it) }, forReview = planForReview)
    }
    val advice = remember(monthly, today, budgets) { BudgetAdvice(today, summarizeMonth(monthly, currentMonth, budgets)) }
    val insight = advice.homeMessage(forecast) +
        if (unusual.isEmpty()) "" else " Có khoản chi cao hơn thường lệ. Bạn có thể kiểm tra trong phần gợi ý."
    val importStatus = when {
        !importSettings.enabled -> "Đang tắt"
        !accessGranted -> "Cần cấp quyền truy cập thông báo"
        !listenerConnected -> "Đang chờ Android kết nối"
        else -> "Đang nghe · ${importSettings.packages.size} nguồn đã chọn"
    }

    if (showInsight) {
        BudgetAdviceScreen(advice, provisionalExpenseCount, saveState, forecast, transactions,
            unusual = unusual,
            onOpenTransaction = { id -> showInsight = false; showAll(); selectedId = id },
            onBack = { showInsight = false; onClearSaveState() },
            onPlan = { showInsight = false; destination = Destination.BUDGET; onClearSaveState()
                planSource = currentMonth.toString(); planMonth = currentMonth.toString() },
            onReview = {
                showInsight = false
                openReview(currentMonth)
            },
            onApply = onApplyBudgetTransfer)
        return
    }

    if (showMonthReview) {
        val month = YearMonth.parse(reviewMonth)
        MonthReviewScreen(month, today, transactions, allBudgets[reviewMonth].orEmpty(),
            hasImportGaps = nextStep.action == LoopAction.CHECK_IMPORTS,
            onMonthChange = { reviewMonth = it.toString() },
            onViewMovements = {
                showMonthReview = false
                showAll()
                transactionMonth = reviewMonth
                transactionSelection = TransactionSelection(it)
            },
            onCheckImports = { showMonthReview = false; showNotificationInfo = true },
            onReviewCategories = {
                showMonthReview = false
                openReview(month)
            },
            onViewCategory = {
                reviewDate = null
                showMonthReview = false; transactionSelection = TransactionSelection(TransactionFilter.EXPENSE); transactionMonth = reviewMonth
                transactionCategory = it; destination = Destination.TRANSACTIONS
            },
            onPlan = { onClearSaveState(); planSource = reviewMonth; planMonth = it.toString() },
            onRecord = { showMonthReview = false; openEntry() },
            onBack = { showMonthReview = false }, provisionalTransactions = provisionalTransactions)
        return
    }

    if (showBackup) {
        BackupScreen(backupState, onExportBackup, onImportBackup, onRestoreBackup, onCancelBackupPreview,
            onBack = { onCancelBackupPreview(); showBackup = false })
        return
    }

    if (showNotificationInfo) {
        NotificationSettingsScreen(importSettings, sources, accessGranted, listenerConnected,
            onSelectSource, onSetImportEnabled, onOpenNotificationSettings, onBack = { showNotificationInfo = false },
            health = importHealth, recovering = recoveryRunning, onRecover = onRecoverNotifications, onRetry = onRetryImports,
            onResolve = onResolveImport, onIgnore = onDismissImport, onAcknowledgeGap = onAcknowledgeGap,
            onViewTransactions = { showNotificationInfo = false; showAll() }, error = error,
            onAddMissing = onAddMissingTransaction, categoriesOn = categoriesOn,
            onOpenSaved = { id -> showNotificationInfo = false; showAll(); selectedId = id })
        return
    }

    BackHandler(enabled = destination != Destination.HOME && !showAdd && !showInsight && selectedId == null && budgetBeingEdited == null && planMonth == null && createBudgetMonth == null) {
        destination = Destination.HOME
    }

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        snackbarHost = { if (destination != Destination.PROFILE) SnackbarHost(snackbar) },
        topBar = {
            AppHeader(destination, accountEmail, profile, { destination = Destination.PROFILE }, openAdvice)
        },
        bottomBar = {
            AppNavigation(destination, onTab = {
                if (it == Destination.TRANSACTIONS) showAll() else destination = it
            }, onAdd = openEntry, snackbar = snackbar)
        }
    ) { padding ->
        Column(Modifier.fillMaxSize().padding(padding)) {
        if (error != null) Text(error, Modifier.fillMaxWidth().background(SmartPayWarningSurface).padding(16.dp), color = SmartPayExpense)
        val importMessage = when {
            importSettings.captureFailure -> "Có thông báo chưa lưu được · Kiểm tra ghi nhận"
            importSettings.enabled && !accessGranted -> "Cần cấp lại quyền thông báo · Kiểm tra ghi nhận"
            importSettings.enabled && !listenerConnected -> "Đang chờ kết nối thông báo · Kiểm tra ghi nhận"
            importHealth.review > 0 || importHealth.pending > 0 -> "Kiểm tra ghi nhận · ${importHealth.pending} chờ lưu · ${importHealth.review} cần kiểm tra"
            else -> null
        }
        val importBanner: @Composable () -> Unit = {
          if (importMessage != null) {
            Surface(onClick = { showNotificationInfo = true }, color = SmartPayPurpleSoft) {
                Text(importMessage,
                    Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 12.dp), color = SmartPayPurpleInk,
                    style = MaterialTheme.typography.bodySmall)
            }
          }
        }
        if (destination != Destination.HOME) importBanner()
        val contentModifier = Modifier.fillMaxSize()
        when (destination) {
            Destination.HOME -> HomeScreen(transactions,
                estimatedBalance = estimated,
                balance = balance.amount, balanceHidden = balanceHidden, onToggleBalance = { balanceHidden = !balanceHidden },
                onAdjustBalance = { onClearSaveState(); adjusting = true },
                onShowAll = showAll, onShowInsight = openAdvice,
                onSelectTransaction = { selectedId = it.id }, modifier = contentModifier, today = today, insight = insight,
                provisionalTransactions = provisionalTransactions, onCheckImports = { showNotificationInfo = true },
                loopContent = {
                    if (importMessage != null) {
                        importBanner()
                        Spacer(Modifier.height(12.dp))
                    }
                    SpendingLoopCard(nextStep, currentMonth, onNext = {
                        when (nextStep.action) {
                            LoopAction.CHECK_IMPORTS -> showNotificationInfo = true
                            LoopAction.REVIEW_CATEGORIES -> openReview(nextStep.month)
                            LoopAction.PLAN_MONTH -> { onClearSaveState(); planSource = currentMonth.toString(); planMonth = currentMonth.toString() }
                            LoopAction.ADD_TRANSACTION -> openEntry()
                            LoopAction.REVIEW_MONTH -> { reviewMonth = nextStep.month.toString(); showMonthReview = true }
                        }
                    }, onAdd = openEntry, onBank = { showNotificationInfo = true }, onSummary = {
                        reviewMonth = if (nextStep.action == LoopAction.REVIEW_CATEGORIES) nextStep.month.toString()
                            else currentMonth.toString()
                        showMonthReview = true
                    },
                        modifier = Modifier.padding(horizontal = 20.dp))
                })
            Destination.TRANSACTIONS -> TransactionsScreen(transactions, { selectedId = it.id }, contentModifier, today,
                transactionSelection, transactionMonth?.let(YearMonth::parse), transactionCategory,
                onReviewFiltered = { transactionSelection = transactionSelection.openReview() },
                onFilter = { transactionSelection = TransactionSelection(it); if (it != TransactionFilter.REVIEW) reviewDate = null
                    if (it == TransactionFilter.INCOME || it == TransactionFilter.INTERNAL || it == TransactionFilter.FEE ||
                        it == TransactionFilter.REFUND) transactionCategory = null }, onClear = showAll,
                reviewDate = reviewDate?.let(LocalDate::parse), onClearDate = { reviewDate = null },
                onSummary = { reviewMonth = transactionMonth ?: currentMonth.toString(); showMonthReview = true },
                onConfirmCategory = onConfirmCategory, categoriesOn = categoriesOn, onOpenBudgets = openReviewPlan,
                onLinkRefund = linkRefund)
            Destination.BUDGET -> BudgetsScreen(monthly, budgets, { editingBudget = it }, contentModifier, today, onSummary = openSummary,
                listState = budgetListState,
                onCreate = { onClearSaveState(); createBudgetMonth = currentMonth.toString() },
                onPlan = { onClearSaveState(); planSource = currentMonth.toString(); planMonth = currentMonth.toString() },
                provisionalCount = provisionalExpenseCount, onCheckImports = { showNotificationInfo = true }, onAdvice = openAdvice)
            Destination.PROFILE -> ProfileScreen(email = accountEmail, profile = profile, edit = profileEdit,
                walletAmount = balance.amount, hideBalance = balanceHidden, onWalletAlertsChange = onWalletAlertsChange,
                onCheckWallet = checkWallet,
                reminders = reminders, onReminderChange = onReminderChange,
                syncStatus = syncStatus, importStatus = importStatus, onRefresh = onRefreshProfile,
                onSave = onSaveProfile, onPassword = onChangePassword, onReset = onResetProfileEdit,
                onFeedback = { text -> messageScope.launch { snackbar.showSnackbar(text) } },
                onSync = onSync, onNotifications = { showNotificationInfo = true }, onInsight = openAdvice,
                onSummary = openSummary, onLogout = onLogout, modifier = contentModifier)
        }
        }
    }

    transactions.find { it.id == refundPickerId }?.let { refund ->
        RefundLinkDialog(refund, transactions, categoriesOn(refund.date), saveState, onChangeTransaction) {
            refundPickerId = null
            onClearSaveState()
        }
    }
    if (!planForReview) transactions.find { it.id == selectedId }?.let { transaction ->
        TransactionDialog(transaction, categoriesOn(transaction.date), transactions, today, saveState,
            onChangeTransaction, categoriesOn, onClearSaveState,
            onLinkRefund = linkRefund,
            onOpenBudgets = when {
                transaction.requiresReview -> { { openReviewPlan(transaction.date) } }
                YearMonth.from(transaction.date) == currentMonth -> { { selectedId = null; destination = Destination.BUDGET } }
                else -> null
            },
            onDismiss = { selectedId = null; onClearSaveState() }, onDelete = {
            onDeleteTransaction(transaction.id); selectedId = null
        }, onConfirm = { category ->
            onConfirmCategory(transaction.id, category)
            selectedId = null
        })
    }

    if (showAdd) TransactionEntryDialog(today, saveState, onDismiss = { showAdd = false; onClearSaveState() },
        onSave = onAddTransaction, history = transactions, categoriesOn = categoriesOn)

    createBudgetMonth?.let { month ->
        CreateBudgetDialog(YearMonth.parse(month), allBudgets[month].orEmpty().keys, saveState,
            onDismiss = { createBudgetMonth = null; onClearSaveState() },
            onSave = { category, amount -> onCreateBudget(YearMonth.parse(month), category, amount) })
    }

    budgetBeingEdited?.let { category ->
        EditBudgetDialog(category, budgets[category] ?: 0,
            onDismiss = { editingBudget = null }, onSave = {
            onSetBudget(category, it); editingBudget = null
        })
    }
}

@Composable
private fun AppHeader(destination: Destination, accountEmail: String?, profile: UserProfile?,
    onProfile: () -> Unit, onAdvice: () -> Unit) {
    if (destination == Destination.PROFILE) {
        Text(destination.label, style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Bold,
            modifier = Modifier.fillMaxWidth().statusBarsPadding().padding(start = 20.dp, end = 20.dp, top = 14.dp, bottom = 4.dp))
        return
    }
    Row(Modifier.fillMaxWidth().background(SmartPayCream).statusBarsPadding()
        .padding(horizontal = 20.dp, vertical = 10.dp).heightIn(min = 48.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
        IconButton(onClick = onProfile, modifier = Modifier.semantics { contentDescription = "Mở hồ sơ cá nhân" }) {
            if (accountEmail != null && profile != null) ProfileAvatar(profile, accountEmail, 36.dp)
            else Box(Modifier.size(36.dp).background(SmartPayPurpleSoft, CircleShape), contentAlignment = Alignment.Center) {
                Icon(SmartPayIcons.Profile, null, Modifier.size(21.dp), tint = SmartPayPurpleInk)
            }
        }
        Text(if (destination == Destination.HOME) "SmartPay" else destination.label,
            style = MaterialTheme.typography.titleLarge, textAlign = TextAlign.Center,
            modifier = Modifier.weight(1f).padding(horizontal = 8.dp))
        IconButton(onClick = onAdvice) {
            Icon(SmartPayIcons.Sparkles, "Xem gợi ý chi tiêu", tint = SmartPayPurple)
        }
    }
}

@Composable
private fun AppNavigation(destination: Destination, onTab: (Destination) -> Unit,
    onAdd: () -> Unit, snackbar: SnackbarHostState? = null) {
    Column(Modifier.background(MaterialTheme.colorScheme.surface).navigationBarsPadding()) {
        // Keep success messages clear of the last profile setting.
        if (destination == Destination.PROFILE && snackbar != null) SnackbarHost(snackbar)
        HorizontalDivider(color = SmartPayOutline)
        Row(Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 6.dp).selectableGroup(),
            verticalAlignment = Alignment.CenterVertically) {
            NavItem(Destination.HOME, destination, onTab)
            NavItem(Destination.TRANSACTIONS, destination, onTab)
            FilledIconButton(onClick = onAdd, modifier = Modifier.padding(horizontal = 4.dp).size(52.dp)) {
                Icon(SmartPayIcons.Plus, "Ghi thu hoặc chi", Modifier.size(28.dp))
            }
            NavItem(Destination.BUDGET, destination, onTab)
            NavItem(Destination.PROFILE, destination, onTab)
        }
    }
}

/** This entry point accepts only authentication callbacks, never an account or a wallet. */
@Composable
internal fun GuestHome(onLogin: () -> Unit, onRegister: () -> Unit) {
    val today = LocalDate.now()
    val step = remember(today) {
        nextSpendingStep(emptyList(), emptyMap(), emptyMap(), ImportHealth(), ImportSettings(), false, false, today)
    }
    Scaffold(
        topBar = { AppHeader(Destination.HOME, null, null, onLogin, onLogin) },
        bottomBar = { AppNavigation(Destination.HOME, onTab = { onLogin() }, onAdd = onLogin) }
    ) { padding ->
        HomeScreen(emptyList(), onShowAll = onLogin, onShowInsight = onLogin, onSelectTransaction = { onLogin() },
            modifier = Modifier.fillMaxSize().padding(padding), today = today, onGuestAction = onLogin,
            onAdjustBalance = onLogin, onToggleBalance = onLogin, onCheckImports = onLogin,
            loopContent = {
                Column(Modifier.padding(horizontal = 20.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        Button(onClick = onLogin, modifier = Modifier.weight(1f).heightIn(min = 48.dp),
                            shape = RoundedCornerShape(16.dp)) { Text("Đăng nhập") }
                        OutlinedButton(onClick = onRegister, modifier = Modifier.weight(1f).heightIn(min = 48.dp),
                            shape = RoundedCornerShape(16.dp), border = BorderStroke(1.dp, SmartPayPurple)) {
                            Text("Đăng ký", color = SmartPayPurpleInk)
                        }
                    }
                    SpendingLoopCard(step, YearMonth.from(today), onNext = onLogin, onAdd = onLogin,
                        onBank = onLogin, onSummary = onLogin)
                }
            })
    }
}

@Composable
private fun RowScope.NavItem(item: Destination, selected: Destination, onSelect: (Destination) -> Unit) {
    val active = item == selected
    val color = if (active) SmartPayPurple else SmartPayMuted
    Column(Modifier.weight(1f).heightIn(min = 60.dp).selectable(selected = active, role = Role.Tab,
        onClick = { onSelect(item) }).padding(vertical = 6.dp),
        horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(4.dp, Alignment.CenterVertically)) {
        Icon(item.icon, null, tint = color, modifier = Modifier.size(23.dp))
        Text(item.label, style = MaterialTheme.typography.labelSmall, color = color, textAlign = TextAlign.Center)
    }
}

private val TransactionFilter.label get() = when (this) {
    TransactionFilter.ALL -> "Tất cả"
    TransactionFilter.REVIEW -> "Cần kiểm tra"
    TransactionFilter.INCOME -> "Thu nhập"
    TransactionFilter.EXPENSE -> "Chi tiêu"
    TransactionFilter.INTERNAL -> "Nội bộ"
    TransactionFilter.REFUND -> "Hoàn tiền"
    TransactionFilter.FEE -> "Phí"
}

@Composable
private fun TransactionsScreen(transactions: List<Transaction>, onSelect: (Transaction) -> Unit, modifier: Modifier, today: LocalDate,
    selection: TransactionSelection, month: YearMonth?, category: SpendingCategory?, onFilter: (TransactionFilter) -> Unit,
    onReviewFiltered: () -> Unit,
    onClear: () -> Unit, onSummary: () -> Unit, onConfirmCategory: (Long, SpendingCategory) -> Unit,
    categoriesOn: (LocalDate) -> List<SpendingCategory>, onOpenBudgets: (LocalDate) -> Unit, reviewDate: LocalDate?, onClearDate: () -> Unit,
    onLinkRefund: (Transaction) -> Unit) {
    val filter = selection.tab
    val reviewScope = selection.reviewScope.takeUnless { it == TransactionFilter.ALL }
    val filtered = selection.rows(transactions, month, category, reviewDate)
    val reviewComplete = filter == TransactionFilter.REVIEW && filtered.isEmpty()
    val listState = rememberLazyListState()
    LaunchedEffect(selection, month, category, reviewDate) { listState.scrollToItem(0) }
    LazyColumn(modifier.testTag("transaction_list"), state = listState, contentPadding = PaddingValues(20.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        item {
            Text("Lịch sử giao dịch", style = MaterialTheme.typography.titleLarge)
            Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                TransactionFilter.entries.forEach { value ->
                    FilterChip(selected = filter == value, onClick = { onFilter(value) }, label = { Text(value.label) })
                }
            }
            if (reviewDate != null) {
                Text(if (reviewDate == today) "Khoản chi cần phân loại hôm nay"
                    else "Khoản chi ngày ${reviewDate.format(DateTimeFormatter.ofPattern("dd/MM/yyyy"))}", color = SmartPayMuted)
                TextButton(onClick = onClearDate) { Text("Bỏ lọc theo ngày") }
            }
            if (month != null || category != null || reviewScope != null) {
                Text(listOfNotNull(month?.let { "Tháng ${it.monthValue}/${it.year}" }, category?.label,
                    reviewScope?.let { "Chỉ xem giao dịch ${it.label.lowercase()}" }).joinToString(" · "), color = SmartPayMuted)
                TextButton(onClick = onClear) { Text("Xóa bộ lọc") }
            }
            if (!reviewComplete) TextButton(onClick = onSummary) { Text("Xem tổng kết tháng") }
        }
        val pending = filtered.count { it.requiresReview }
        if (pending > 0) item {
            Surface(onClick = onReviewFiltered, shape = RoundedCornerShape(16.dp), color = SmartPayPurpleSoft) {
                Row(Modifier.fillMaxWidth().padding(16.dp), verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("$pending giao dịch cần kiểm tra danh mục", Modifier.weight(1f), color = SmartPayPurpleInk)
                    Icon(SmartPayIcons.Chevron, null, Modifier.size(20.dp), tint = SmartPayPurple)
                }
            }
        }
        filtered.groupBy { it.date }.forEach { (date, rows) ->
            item(key = "date_$date") {
                Text(if (date == today) "Hôm nay · ${date.format(DateTimeFormatter.ofPattern("dd/MM"))}" else date.format(DateTimeFormatter.ofPattern("dd/MM/yyyy")),
                    modifier = Modifier.padding(top = 8.dp), style = MaterialTheme.typography.bodySmall, color = SmartPayMuted)
            }
            items(rows, key = { it.id }) { transaction ->
                if (filter == TransactionFilter.REVIEW) {
                    ReviewTransactionCard(transaction, categoriesOn(transaction.date), onDetails = { onSelect(transaction) },
                        onLinkRefund = { onLinkRefund(transaction) },
                        onOpenBudgets = { onOpenBudgets(date) },
                        onConfirm = { onConfirmCategory(transaction.id, it) })
                } else TransactionRow(transaction, { onSelect(transaction) }, feesOnly = filter == TransactionFilter.FEE)
            }
        }
        if (reviewComplete) item {
            Text("Không còn khoản cần kiểm tra trong phạm vi này.", color = SmartPayMuted)
            Button(onClick = onSummary, modifier = Modifier.fillMaxWidth().padding(top = 12.dp)) { Text("Xem tổng kết tháng") }
        }
        else if (transactions.isEmpty()) item { EmptyTransactions() }
        else if (filtered.isEmpty()) item {
            Text("Không có giao dịch phù hợp.", color = SmartPayMuted)
            Button(onClick = onSummary) { Text("Tiếp tục xem tổng kết") }
        }
    }
}

@Composable
private fun ReviewTransactionCard(transaction: Transaction, categories: List<SpendingCategory>, onDetails: () -> Unit,
    onOpenBudgets: (() -> Unit)?, onLinkRefund: () -> Unit, onConfirm: (SpendingCategory) -> Unit) {
    var choice by rememberSaveable(transaction.id, transaction.category, categories) { mutableStateOf(transaction.category) }
    val selectedCategory = choice?.takeIf { it in categories }
    Surface(Modifier.fillMaxWidth().testTag("review_transaction_${transaction.id}"),
        shape = RoundedCornerShape(18.dp), color = SmartPaySurface) {
        Column {
            TransactionRow(transaction, onDetails)
            Column(Modifier.padding(start = 16.dp, end = 16.dp, bottom = 16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                if (transaction.type == MovementType.NORMAL && selectedCategory != null && selectedCategory == transaction.category) {
                    if (transaction.personalMatches > 0) {
                        Text("Gợi ý từ ${transaction.personalMatches} khoản chi bạn đã xác nhận.",
                            style = MaterialTheme.typography.bodySmall, color = SmartPayPurpleInk)
                    } else if (transaction.source != "Nhập tay") {
                        Text("Gợi ý dựa trên nội dung thông báo ngân hàng và danh mục có ngân sách trong tháng giao dịch.",
                            style = MaterialTheme.typography.bodySmall, color = SmartPayPurpleInk)
                    }
                }
                if (transaction.type == MovementType.REFUND) {
                    Text("Tiền đã về ví. Chọn khoản chi gốc hoặc danh mục để giảm chi trong tháng nhận hoàn.",
                        style = MaterialTheme.typography.bodySmall, color = SmartPayMuted)
                    if (categories.isNotEmpty()) OutlinedButton(onClick = onLinkRefund, modifier = Modifier.fillMaxWidth()) {
                        Text("Chọn khoản chi gốc")
                    }
                }
                CategoryPicker(selectedCategory, categories, transaction.date, onOpenBudgets) { choice = it }
                if (categories.isNotEmpty()) Button(onClick = { selectedCategory?.let(onConfirm) }, enabled = selectedCategory != null,
                    modifier = Modifier.fillMaxWidth()) { Text("Xác nhận danh mục") }
            }
        }
    }
}

@Composable
private fun BudgetsScreen(transactions: List<Transaction>, budgets: Map<SpendingCategory, Long>, onEdit: (SpendingCategory) -> Unit, modifier: Modifier, today: LocalDate,
    listState: LazyListState,
    onSummary: () -> Unit, onPlan: () -> Unit, onCreate: () -> Unit, provisionalCount: Int, onCheckImports: () -> Unit,
    onAdvice: () -> Unit) {
    val summary = remember(transactions, budgets, today) {
        summarizeMonth(transactions, YearMonth.from(today), budgets)
    }
    LazyColumn(modifier, state = listState, contentPadding = PaddingValues(20.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
        item {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(monthLabel(today), Modifier.weight(1f), style = MaterialTheme.typography.titleLarge)
                Button(onClick = onCreate) { Text("Thêm ngân sách") }
            }
            Spacer(Modifier.height(8.dp))
            MonthlyBudgetSummary(summary, onAdvice)
            if (provisionalCount > 0) TextButton(onClick = onCheckImports) { Text("Đã gồm $provisionalCount khoản tạm tính") }
        }
        item {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                BudgetActionCard("Lập / sửa kế hoạch", "Tháng này", SmartPayIcons.Plus, onPlan)
                BudgetActionCard("Tổng kết", "Lập kế hoạch tháng sau", SmartPayIcons.Budget, onSummary)
            }
        }
        if (transactions.any { it.type == MovementType.REFUND && it.requiresReview }) item {
            Text("Có tiền hoàn đã giảm tổng chi nhưng chưa giảm chi theo danh mục. Mở Giao dịch để liên kết khoản chi gốc.",
                style = MaterialTheme.typography.bodySmall, color = SmartPayMuted)
        }
        if (transactions.any { it.requiresReview && it.type == MovementType.NORMAL }) item {
            Text("Một số khoản chi đang chờ kiểm tra. Khoản có danh mục gợi ý đã được tính vào danh mục đó; khoản chưa phân loại chỉ tính vào tổng chi.", style = MaterialTheme.typography.bodySmall, color = SmartPayMuted)
        }
        items(SpendingCategory.budgetCategories(budgets.keys).sortedBy { it in SpendingCategory.entries }, key = { it.name }) { category ->
            BudgetCard(category, transactions.spentIn(category), budgets[category] ?: 0) { onEdit(category) }
        }
    }
}

@Composable
private fun BudgetActionCard(title: String, subtitle: String, icon: ImageVector, onClick: () -> Unit) {
    Surface(onClick = onClick, modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(18.dp),
        color = SmartPayPurpleSoft, contentColor = SmartPayPurpleInk,
        border = BorderStroke(1.dp, SmartPayPurple.copy(alpha = 0.12f))) {
        Row(Modifier.heightIn(min = 76.dp).padding(16.dp), verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Box(Modifier.size(40.dp).background(MaterialTheme.colorScheme.surface, RoundedCornerShape(12.dp)), contentAlignment = Alignment.Center) {
                Icon(icon, null, Modifier.size(22.dp), tint = SmartPayPurple)
            }
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                Text(title, style = MaterialTheme.typography.titleMedium)
                Text(subtitle, style = MaterialTheme.typography.bodyMedium)
            }
            Icon(SmartPayIcons.Chevron, null, Modifier.size(20.dp), tint = SmartPayPurple)
        }
    }
}


@Composable
internal fun EmptyBudgetCategories(date: LocalDate, canRecord: Boolean = false, onOpenBudgets: (() -> Unit)? = null) {
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text("Tháng ${date.monthValue}/${date.year} chưa có danh mục nào được đặt hạn mức.",
            style = MaterialTheme.typography.bodyMedium, color = SmartPayMuted)
        if (canRecord) Text("Khoản chi vẫn được tính vào tổng chi. Bạn có thể phân loại sau khi đặt ngân sách.",
            style = MaterialTheme.typography.bodySmall, color = SmartPayMuted)
        if (onOpenBudgets != null) OutlinedButton(onClick = onOpenBudgets, modifier = Modifier.fillMaxWidth()) {
            Text("Mở ngân sách")
        }
    }
}

@Composable
private fun CategoryPicker(selected: SpendingCategory?, categories: List<SpendingCategory>, date: LocalDate,
    onOpenBudgets: (() -> Unit)?, onSelect: (SpendingCategory) -> Unit) {
    if (categories.isEmpty()) {
        EmptyBudgetCategories(date, onOpenBudgets = onOpenBudgets)
        return
    }
    var expanded by remember(categories) { mutableStateOf(false) }
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text("Danh mục", style = MaterialTheme.typography.bodySmall, color = SmartPayMuted)
        Box {
            OutlinedButton(onClick = { expanded = true }, modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(12.dp)) {
                Text(selected?.label ?: "Chọn danh mục", Modifier.weight(1f), textAlign = TextAlign.Start)
                Icon(SmartPayIcons.Chevron, null, Modifier.size(16.dp))
            }
            DropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
                categories.forEach { category ->
                    DropdownMenuItem(text = { Text(category.label) }, onClick = { onSelect(category); expanded = false })
                }
            }
        }
    }
}

@Composable
private fun TransactionDialog(transaction: Transaction, categories: List<SpendingCategory>, history: List<Transaction>,
    today: LocalDate, state: WalletSaveState, onChange: (TransactionChange) -> Unit,
    categoriesOn: (LocalDate) -> List<SpendingCategory>, reset: () -> Unit, onOpenBudgets: (() -> Unit)?,
    onLinkRefund: (Transaction) -> Unit, onDismiss: () -> Unit, onDelete: () -> Unit, onConfirm: (SpendingCategory) -> Unit) {
    var editing by rememberSaveable(transaction.id) { mutableStateOf(false) }
    var pairing by rememberSaveable(transaction.id) { mutableStateOf(false) }
    val paired = transaction.transferId != null
    val ordinaryExpense = !transaction.isIncome && transaction.type == MovementType.NORMAL
    val refund = transaction.type == MovementType.REFUND
    val purchase = history.find { it.id == transaction.refundForId }
    val returns = history.filter { it.refundForId == transaction.id }
    val canPick = (ordinaryExpense || refund) && purchase == null && returns.isEmpty()
    if (editing || pairing) {
        val original = remember(transaction.id) { transaction }
        val back = { editing = false; pairing = false; reset() }
        if (editing) TransactionEntryDialog(today, state, onDismiss = back,
            onSave = { onChange(TransactionChange.Edit(original, it)) },
            history = history, original = original, categoriesOn = categoriesOn)
        else TransferPairDialog(original, history, state, onChange, back)
        return
    }
    var choice by rememberSaveable(transaction.id, transaction.category, categories) { mutableStateOf(transaction.category) }
    val category = choice?.takeIf { it in categories }
    var confirmDelete by rememberSaveable(transaction.id) { mutableStateOf(false) }
    if (confirmDelete) {
        AlertDialog(onDismissRequest = { confirmDelete = false }, title = { Text("Xóa giao dịch này?") },
            text = { Text("Khoản tiền này sẽ được loại khỏi tổng thu/chi và ngân sách.") },
            confirmButton = { TextButton(onClick = onDelete) { Text("Xóa", color = SmartPayExpense) } },
            dismissButton = { TextButton(onClick = { confirmDelete = false }) { Text("Giữ lại") } })
        return
    }
    AlertDialog(onDismissRequest = onDismiss, title = { Text(transaction.title) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text((if (transaction.isIncome) "+" else "−") + formatMoney(transaction.amount),
                    style = MaterialTheme.typography.headlineSmall, color = if (transaction.type == MovementType.INTERNAL)
                        SmartPayPurpleInk else if (transaction.isIncome) SmartPayIncome else SmartPayExpense)
                Text(transaction.date.format(DateTimeFormatter.ofPattern("dd/MM/yyyy")) + " · " + transaction.source,
                    style = MaterialTheme.typography.bodySmall, color = SmartPayMuted)
                transaction.notifiedAt?.let {
                    Text("Nhận thông báo lúc " + importTime(it), style = MaterialTheme.typography.bodySmall, color = SmartPayMuted)
                }
                if (ordinaryExpense && transaction.requiresReview && categories.isNotEmpty()) {
                    Surface(shape = RoundedCornerShape(14.dp), color = SmartPayPurpleSoft) {
                        Text(if (category != null && category != transaction.category) "Bạn đã chọn danh mục ${category.label}."
                            else if (category != null && transaction.personalMatches > 0) "Gợi ý từ ${transaction.personalMatches} khoản chi tương tự trong ví này. Bạn có thể đổi danh mục."
                            else if (category != null) "SmartPay gợi ý danh mục từ nội dung giao dịch. Bạn có thể xác nhận hoặc chọn danh mục khác."
                            else "Chưa xác định được danh mục. Hãy chọn danh mục cho khoản chi này.",
                            Modifier.padding(14.dp), color = SmartPayPurpleInk)
                    }
                }
                if (refund && purchase == null && categories.isNotEmpty()) {
                    OutlinedButton(onClick = { onLinkRefund(transaction) }, modifier = Modifier.fillMaxWidth()) {
                        Text("Chọn khoản chi gốc")
                    }
                }
                if (canPick) CategoryPicker(category, categories, transaction.date, onOpenBudgets) { choice = it }
                if (transaction.type != MovementType.NORMAL) {
                    Text(listOfNotNull(transaction.displayType, transaction.budgetCategory?.label?.takeUnless { refund }).joinToString(" · "),
                        color = SmartPayPurpleInk)
                }
                if (purchase != null) {
                    Text("Khoản chi gốc · ${purchase.title} · ${formatMoney(purchase.amount)} · ${purchase.datedLabel}")
                    OutlinedButton(onClick = { onLinkRefund(transaction) }) { Text("Bỏ liên kết") }
                } else if (returns.isNotEmpty()) {
                    Text("Đã hoàn ${formatMoney(returns.sumOf { it.amount })} · Còn ${formatMoney(transaction.amount - returns.sumOf { it.amount })}")
                    Text("Bỏ liên kết trước khi sửa hoặc xóa khoản chi.", style = MaterialTheme.typography.bodySmall)
                    returns.forEach { row ->
                        OutlinedButton(onClick = { onLinkRefund(row) }) { Text("Bỏ liên kết · ${formatMoney(row.amount)} · ${row.datedLabel}") }
                    }
                } else if (paired) {
                    val peer = history.firstOrNull { it.transferId == transaction.transferId && it.id != transaction.id }
                    Text(if (peer != null) "Đã ghép với ${peer.title} · ${formatMoney(peer.amount)} · ${entryDate(peer.date)}"
                        else "Chưa thấy giao dịch đối ứng trên máy này.", color = SmartPayMuted)
                    if (peer != null && peer.transferFee > 0) Text("Phí đã tính vào chi tiêu: ${formatMoney(peer.transferFee)}")
                    OutlinedButton(onClick = { reset(); pairing = true }) { Text("Hủy ghép chuyển nội bộ") }
                    Text("Hủy ghép trước khi sửa hoặc xóa một giao dịch.", style = MaterialTheme.typography.bodySmall)
                } else {
                    OutlinedButton(onClick = { reset(); editing = true }, modifier = Modifier.fillMaxWidth()) { Text("Sửa giao dịch") }
                    if (transaction.type == MovementType.NORMAL) OutlinedButton(onClick = { reset(); pairing = true },
                        modifier = Modifier.fillMaxWidth()) { Text("Ghép chuyển nội bộ") }
                    TextButton(onClick = { confirmDelete = true }) { Text("Xóa giao dịch", color = SmartPayExpense) }
                }
            }
        },
        confirmButton = {
            if (!canPick || categories.isEmpty()) TextButton(onClick = onDismiss) { Text("Đóng") }
            else TextButton(enabled = category != null, onClick = { category?.let(onConfirm) }) {
                Text(if (transaction.requiresReview) "Xác nhận danh mục" else "Lưu thay đổi")
            }
        }, dismissButton = { if (canPick && categories.isNotEmpty()) TextButton(onClick = onDismiss) { Text("Hủy") } }
    )
}

@Preview(showBackground = true, widthDp = 390, heightDp = 844)
@Composable
private fun SmartPayAppPreview() {
    SmartPayTheme { SmartPayApp(emptyList(), {}, { _, _ -> }) }
}

@Composable
private fun EditBudgetDialog(category: SpendingCategory, current: Long, onDismiss: () -> Unit, onSave: (Long) -> Unit) {
    var raw by rememberSaveable(category) { mutableStateOf(if (current > 0) current.toString() else "") }
    val amount = raw.toLongOrNull()
    AlertDialog(onDismissRequest = onDismiss, title = { Text("Ngân sách ${category.label}") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                AmountField(raw, { raw = it }, "Hạn mức tháng này (VND)")
                Text("Đặt 0 để bỏ hạn mức. Ngân sách chuyển đỏ khi chi tiêu đạt 90%.", style = MaterialTheme.typography.bodySmall)
            }
        },
        confirmButton = { Button(enabled = amount != null && amount >= 0, onClick = { amount?.let(onSave) }) { Text("Lưu") } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Hủy") } })
}
