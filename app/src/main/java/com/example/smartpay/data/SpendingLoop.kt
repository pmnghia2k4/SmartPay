package com.example.smartpay.data

import com.example.smartpay.notifications.ImportHealth
import java.time.LocalDate
import java.time.YearMonth
import java.time.format.DateTimeFormatter
import java.time.format.ResolverStyle

enum class LoopAction { CHECK_IMPORTS, REVIEW_CATEGORIES, PLAN_MONTH, ADD_TRANSACTION, REVIEW_MONTH }
data class LoopStep(val action: LoopAction, val title: String, val detail: String, val button: String, val month: YearMonth)
internal class StaleReviewPlan : IllegalStateException()

/** Each recommendation is derived from actual saved data, never a stored onboarding flag. */
fun nextSpendingStep(transactions: List<Transaction>, budgets: Map<SpendingCategory, Long>,
    history: Map<String, Map<SpendingCategory, Long>>, health: ImportHealth, settings: ImportSettings,
    access: Boolean, connected: Boolean, today: LocalDate): LoopStep {
    val month = YearMonth.from(today)
    if (health.review > 0 || health.pending > 0 || settings.captureFailure ||
        (settings.enabled && (!access || !connected))) return LoopStep(LoopAction.CHECK_IMPORTS,
        "Kiểm tra ghi nhận trước", "${health.pending} mục chờ lưu · ${health.review} mục cần kiểm tra. Đối chiếu các khoản thiếu trước khi xem kết quả chi tiêu.",
        "Kiểm tra thông báo", month)
    val pending = transactions.asSequence().filter { it.requiresReview && it.date <= today }
        .groupingBy { YearMonth.from(it.date) }.eachCount()
    // Keep an actionable reminder after rollover, including months with no budget.
    val closingMonth = when {
        today == month.atEndOfMonth() && month in pending -> month
        else -> pending.keys.filter { it < month }.maxOrNull()
    }
    if (closingMonth != null) {
        val label = "${closingMonth.monthValue}/${closingMonth.year}"
        return LoopStep(LoopAction.REVIEW_CATEGORIES, "Tháng $label còn ${pending.getValue(closingMonth)} giao dịch chưa phân loại",
            "Kiểm tra các khoản còn lại để hoàn tất tổng kết tháng.", "Kiểm tra danh mục", closingMonth)
    }
    if (month in pending && budgets.activeBudgetCategories().isNotEmpty())
        return LoopStep(LoopAction.REVIEW_CATEGORIES, "Xác nhận danh mục chi tiêu",
            "${pending.getValue(month)} khoản cần phân loại. Chọn danh mục từ ngân sách của tháng phát sinh giao dịch.", "Kiểm tra danh mục", month)
    val previous = month.minusMonths(1)
    if (budgets.values.none { it > 0 }) {
        val previousHasData = transactions.any { YearMonth.from(it.date) == previous } || history[previous.toString()].orEmpty().values.any { it > 0 }
        if (previousHasData) return LoopStep(LoopAction.REVIEW_MONTH, "Bắt đầu chu kỳ tháng mới",
            "Xem lại tháng ${previous.monthValue}/${previous.year}, rồi lập ngân sách cho tháng này. Các khoản cũ vẫn được giữ.", "Xem tháng trước & lập kế hoạch", previous)
        return LoopStep(LoopAction.PLAN_MONTH, "Đặt ngân sách cho tháng này",
            "Chọn hạn mức cho những danh mục bạn muốn theo dõi. Bạn vẫn có thể ghi thu chi trước khi đặt ngân sách.", "Lập ngân sách tháng này", month)
    }
    val monthly = transactions.inMonth(today)
    val alerts = budgets.keys.filter { budgetStatus(monthly.spentIn(it), budgets[it] ?: 0) in
        setOf(BudgetStatus.NEAR_LIMIT, BudgetStatus.EXHAUSTED, BudgetStatus.EXCEEDED) }
    if (alerts.isNotEmpty()) return LoopStep(LoopAction.REVIEW_MONTH, "Xem lại khoản chi gần hạn mức",
        "${alerts.joinToString { it.label }} đã dùng từ 90% ngân sách. Xem các khoản đã chi trước khi quyết định điều chỉnh.", "Xem tổng kết tháng", month)
    if (monthly.isEmpty()) return LoopStep(LoopAction.ADD_TRANSACTION, "Ghi nhận thu chi đầu tiên",
        "Ngân sách đã sẵn sàng. Nhập khoản thu hoặc chi; bạn cũng có thể bật ghi thông báo ngân hàng.", "Ghi thu / chi", month)
    return LoopStep(LoopAction.REVIEW_MONTH, "Xem kết quả để lên kế hoạch tiếp",
        "Kiểm tra thu chi, danh mục và hạn mức tháng này. Bạn có thể chuẩn bị ngân sách tháng sau từ bản tổng kết.", "Xem tổng kết tháng", month)
}

data class CategorySummary(val category: SpendingCategory, val spent: Long, val limit: Long, val review: Int)
data class MonthSummary(val month: YearMonth, val count: Int, val income: Long, val expense: Long,
    val review: Int, val uncategorized: Long, val otherExpense: Long, val categories: List<CategorySummary>,
    val fees: Long = 0, val refunds: Long = 0, val unassignedRefunds: Long = 0) {
    // A monthly plan is independent of opening cash, income and balance corrections.
    // Uncategorized expenses and overruns count toward the month without changing other limits.
    val budgetLimit get() = categories.sumOf { it.limit.coerceAtLeast(0L) }
    val budgetRemaining get() = budgetLimit - expense
}
fun summarizeMonth(transactions: List<Transaction>, month: YearMonth, budgets: Map<SpendingCategory, Long>): MonthSummary {
    val rows = transactions.filter { YearMonth.from(it.date) == month }
    return MonthSummary(month, rows.size, rows.incomeTotal(), rows.expenseTotal(), rows.count { it.requiresReview },
        rows.filter { it.type == MovementType.NORMAL && it.category == null }.expenseTotal(),
        rows.spentIn(SpendingCategory.OTHER),
        SpendingCategory.budgetCategories(budgets.keys + rows.mapNotNull { it.budgetCategory }).map { CategorySummary(it, rows.spentIn(it), budgets[it] ?: 0,
            rows.count { row -> row.category == it && row.requiresReview }) },
        fees = rows.filter { it.type == MovementType.FEE || it.type == MovementType.INTERNAL }.expenseTotal(),
        refunds = rows.filter { it.type == MovementType.REFUND }.sumOf { it.amount },
        unassignedRefunds = rows.filter { it.type == MovementType.REFUND && it.category == null }.sumOf { it.amount })
}

fun budgetPlanDefaults(source: Map<SpendingCategory, Long>, target: Map<SpendingCategory, Long>) =
    SpendingCategory.budgetCategories(source.keys + target.keys).associateWith { target[it] ?: source[it] ?: 0L }

enum class CategoryChoice { USER, SUGGESTION, RETAINED }

data class TransactionDraft(val requestId: String, val title: String, val amount: Long, val date: LocalDate,
    val category: SpendingCategory?, val income: Boolean, val type: MovementType = MovementType.NORMAL,
    val categoryChoice: CategoryChoice = CategoryChoice.USER) {
    // The existing review bit travels with the transaction through backups and sync.
    internal fun requiresReview(funded: SpendingCategory?, original: Transaction?): Boolean {
        if (income || type != MovementType.NORMAL) return false
        if (funded == null) return true
        return when (categoryChoice) {
            CategoryChoice.USER -> false
            CategoryChoice.SUGGESTION -> true
            CategoryChoice.RETAINED -> original == null || original.needsReview || original.isIncome ||
                original.type != MovementType.NORMAL || original.category != funded || original.title != title.trim()
        }
    }
    fun valid(today: LocalDate, allowUncategorized: Boolean = false): Boolean =
        requestId.matches(Regex("[a-zA-Z0-9-]{1,64}")) && title.trim().length in 1..60 &&
            amount in 1..999_999_999_999L && date.year in 1900..9999 && !date.isAfter(today) &&
            (type != MovementType.FEE || !income) && (type != MovementType.REFUND || income) &&
            (type != MovementType.NORMAL || income || category != null || allowUncategorized)
}

private val entryDateFormat = DateTimeFormatter.ofPattern("dd/MM/uuuu").withResolverStyle(ResolverStyle.STRICT)
fun parseEntryDate(value: String): LocalDate? = runCatching { LocalDate.parse(value, entryDateFormat) }.getOrNull()
fun entryDate(date: LocalDate): String = date.format(entryDateFormat)

enum class TransactionFilter { ALL, REVIEW, INCOME, EXPENSE, INTERNAL, REFUND, FEE }

/** A tab opens a new list. The count banner opens only the pending rows of the current list. */
internal data class TransactionSelection(
    val tab: TransactionFilter = TransactionFilter.ALL,
    val reviewScope: TransactionFilter = TransactionFilter.ALL
) : java.io.Serializable {
    fun openReview() = if (tab == TransactionFilter.REVIEW) this else TransactionSelection(TransactionFilter.REVIEW, tab)

    fun rows(transactions: List<Transaction>, month: YearMonth?, category: SpendingCategory?, date: LocalDate?): List<Transaction> {
        val scope = if (tab == TransactionFilter.REVIEW) reviewScope else tab
        val scoped = filteredTransactions(transactions, scope, month, category)
        if (date == null && tab != TransactionFilter.REVIEW) return scoped
        return scoped.filter { (date == null || it.date == date) && (tab != TransactionFilter.REVIEW || it.requiresReview) }
    }
}

fun filteredTransactions(transactions: List<Transaction>, filter: TransactionFilter, month: YearMonth?, category: SpendingCategory?) =
    transactions.filter { row ->
        (month == null || YearMonth.from(row.date) == month) &&
        (category == null || (row.spending != 0L && row.budgetCategory == category)) && when (filter) {
            TransactionFilter.ALL -> true
            TransactionFilter.REVIEW -> row.requiresReview
            TransactionFilter.INCOME -> row.isRevenue
            TransactionFilter.EXPENSE -> row.spending != 0L
            TransactionFilter.INTERNAL -> row.type == MovementType.INTERNAL
            TransactionFilter.REFUND -> row.type == MovementType.REFUND
            TransactionFilter.FEE -> row.type == MovementType.FEE || row.transferFee > 0
        }
    }.newestFirst()
