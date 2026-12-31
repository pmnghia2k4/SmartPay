package com.example.smartpay.ui

import android.app.Application
import android.content.Intent
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.smartpay.SmartPayApplication
import com.example.smartpay.data.SpendingCategory
import com.example.smartpay.data.TransactionDraft
import com.example.smartpay.data.TransactionChange
import com.example.smartpay.data.MovementType
import com.example.smartpay.data.StaleTransaction
import com.example.smartpay.data.StaleBalance
import com.example.smartpay.data.WalletBalance
import com.example.smartpay.data.BudgetTransfer
import com.example.smartpay.data.StaleBudgetAdvice
import com.example.smartpay.data.StaleReviewPlan
import com.example.smartpay.notifications.BankNotificationListener
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.CancellationException
import java.time.LocalDate
import java.time.YearMonth

data class NotificationSource(val packageName: String, val label: String)
data class WalletSaveState(val saving: Boolean = false, val completed: Boolean = false, val error: String? = null,
    val message: String = "", val savedMonth: String? = null)

class WalletViewModel(application: Application) : AndroidViewModel(application) {
    private val repository = (application as SmartPayApplication).repository
    val wallet = repository.wallet
    val initialSyncFinished = repository.initialSyncFinished
    val settings = repository.settings
    val listenerConnected = repository.listenerConnected
    val error = repository.error
    val importHealth = repository.importHealth
    val recoveryRunning = repository.recoveryRunning
    val accessGranted = MutableStateFlow(false)
    val sources = MutableStateFlow<List<NotificationSource>>(emptyList())
    val today = MutableStateFlow(LocalDate.now())
    val saveState = MutableStateFlow(WalletSaveState())

    init {
        viewModelScope.launch {
            while (isActive) {
                delay(60_000)
                if (LocalDate.now() != today.value) refresh()
            }
        }
    }

    fun refresh() {
        val app = getApplication<Application>()
        today.value = LocalDate.now()
        accessGranted.value = BankNotificationListener.accessGranted(app)
        BankNotificationListener.requestConnection(app)
        repository.refresh()
        viewModelScope.launch {
            sources.value = withContext(Dispatchers.IO) {
                val pm = app.packageManager
                runCatching { pm.queryIntentActivities(Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER), 0)
                    .filter { it.activityInfo.packageName != app.packageName }
                    .map { NotificationSource(it.activityInfo.packageName, it.loadLabel(pm).toString()) }
                    .distinctBy { it.packageName }.sortedBy { it.label.lowercase() } }.getOrDefault(emptyList())
            }
        }
    }

    fun clearSaveState() { if (!saveState.value.saving) saveState.value = WalletSaveState() }
    fun createBudget(month: YearMonth, category: SpendingCategory, amount: Long) = save("Đã thêm ngân sách “${category.label}”.", month) {
        repository.createBudgetBlocking(month, category, amount)
    }
    fun saveTransaction(draft: TransactionDraft) {
        val label = when (draft.type) {
            MovementType.NORMAL -> if (draft.income) "khoản thu" else "khoản chi"
            MovementType.INTERNAL -> "chuyển nội bộ"
            MovementType.REFUND -> "khoản hoàn tiền"
            MovementType.FEE -> "phí ngân hàng"
        }
        save("Đã lưu $label.", YearMonth.from(draft.date)) { repository.saveTransactionBlocking(draft) }
    }
    fun changeTransaction(change: TransactionChange) {
        val message = when (change) {
            is TransactionChange.Edit -> "Đã cập nhật giao dịch."
            is TransactionChange.PairTransfer -> "Đã ghép chuyển nội bộ."
            is TransactionChange.Unpair -> "Đã hủy ghép và khôi phục thu chi."
            is TransactionChange.LinkRefund -> if (change.purchase == null) "Đã bỏ liên kết khoản hoàn." else "Đã liên kết và cập nhật ngân sách."
        }
        save(message, YearMonth.from(change.original.date)) { repository.changeTransactionBlocking(change) }
    }
    fun saveBudgetPlan(month: YearMonth, amounts: Map<SpendingCategory, Long>) = save("Đã lưu ngân sách tháng ${month.monthValue}/${month.year}.", month) {
        repository.saveBudgetPlanBlocking(month, amounts)
    }
    fun applyBudgetTransfer(transfer: BudgetTransfer) = save("Đã chuyển hạn mức sang ${transfer.to.category.label}.", YearMonth.from(transfer.date)) {
        repository.transferBudgetBlocking(transfer)
    }
    fun setBalance(expected: WalletBalance, target: Long, opening: Boolean) =
        save(if (opening) "Đã lưu số dư ban đầu." else "Đã điều chỉnh số dư ví.", null) {
            repository.setBalanceBlocking(expected, target, opening)
        }
    private fun save(message: String, month: YearMonth?, action: () -> Unit) {
        if (saveState.value.saving) return
        saveState.value = WalletSaveState(saving = true)
        viewModelScope.launch {
            try {
                withContext(Dispatchers.IO) { action() }
                saveState.value = WalletSaveState(completed = true, message = message, savedMonth = month?.toString())
            } catch (cancelled: CancellationException) { throw cancelled }
            catch (failure: Exception) {
                val message = if (failure.cause is StaleBalance) {
                    "Số dư đã thay đổi. Hãy kiểm tra lại trước khi lưu."
                } else if (failure.cause is StaleTransaction) {
                    "Giao dịch hoặc ngân sách đã thay đổi. Hãy đóng và mở lại để kiểm tra."
                } else if (failure.cause is StaleReviewPlan) {
                    refresh()
                    "Danh sách chờ hoặc ngân sách tháng này đã thay đổi. Hãy đóng kế hoạch và kiểm tra lại."
                } else if (failure.cause is StaleBudgetAdvice) {
                    today.value = LocalDate.now()
                    "Số liệu đã thay đổi. Hãy xem lại gợi ý mới trước khi áp dụng."
                } else "Chưa lưu được. Kiểm tra số tiền, ngày/tháng và dung lượng trống rồi thử lại. Nội dung đang nhập vẫn được giữ."
                saveState.value = WalletSaveState(error = message)
            }
        }
    }
    fun confirmCategory(id: Long, category: SpendingCategory) = repository.confirmCategory(id, category)
    fun deleteTransaction(id: Long) = repository.deleteTransaction(id)
    fun setBudget(category: SpendingCategory, amount: Long) = repository.setBudget(category, amount)
    fun selectPackage(name: String, selected: Boolean) = repository.selectPackage(name, selected)
    fun setImportEnabled(enabled: Boolean) { repository.setImportEnabled(enabled); refresh() }
    fun recoverNotifications() { repository.requestRecovery(); BankNotificationListener.requestConnection(getApplication()) }
    fun retryImports() = repository.retryPending()
    fun resolveImport(id: String, amount: Long, income: Boolean, category: SpendingCategory?, date: LocalDate) = repository.resolveImport(id, amount, income, category, date)
    fun dismissImport(id: String) = repository.dismissImport(id)
    fun acknowledgeGap() = repository.acknowledgeGap()
    fun addMissingTransaction(amount: Long, income: Boolean, category: SpendingCategory?, date: LocalDate) = repository.addMissingTransaction(amount, income, category, date)
}
