package com.example.smartpay.data

import java.text.NumberFormat
import java.text.Normalizer
import java.time.LocalDate
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.YearMonth
import java.util.Locale

class SpendingCategory private constructor(val name: String, val label: String) : java.io.Serializable {
    override fun equals(other: Any?) = other is SpendingCategory && other.name == name
    override fun hashCode() = name.hashCode()

    companion object {
        val FOOD = SpendingCategory("FOOD", "Ăn uống")
        val SHOPPING = SpendingCategory("SHOPPING", "Mua sắm")
        val TRANSPORT = SpendingCategory("TRANSPORT", "Di chuyển")
        val HOUSING = SpendingCategory("HOUSING", "Nhà ở")
        val OTHER = SpendingCategory("OTHER", "Khác")
        val entries = listOf(FOOD, SHOPPING, TRANSPORT, HOUSING, OTHER)
        private const val PREFIX = "CUSTOM_"

        fun custom(input: String): SpendingCategory? {
            if (input.any { it.isISOControl() }) return null
            val label = Normalizer.normalize(input, Normalizer.Form.NFC).trim().replace(Regex("[\\p{Zs}]+"), " ")
            if (label.codePointCount(0, label.length) !in 1..40 || entries.any { it.label.equals(label, true) }) return null
            return SpendingCategory(PREFIX + label, label)
        }

        fun valueOf(name: String): SpendingCategory = entries.find { it.name == name }
            ?: name.takeIf { it.startsWith(PREFIX) }?.removePrefix(PREFIX)?.let(::custom)?.takeIf { it.name == name }
            ?: throw IllegalArgumentException("Danh mục không hợp lệ")

        fun including(additional: Collection<SpendingCategory>): List<SpendingCategory> =
            entries + (additional.toSet() - entries.toSet()).sortedBy { it.label.lowercase(Locale.ROOT) }

        fun budgetCategories(additional: Collection<SpendingCategory> = emptyList()): List<SpendingCategory> =
            including(additional) - OTHER
    }
}

/** Transaction choices come from funded budgets only. Zero removes a limit. */
fun Map<SpendingCategory, Long>.activeBudgetCategories(): List<SpendingCategory> =
    filter { (category, limit) -> category != SpendingCategory.OTHER && limit > 0L }
        .keys.sortedBy { it.label.lowercase(Locale.ROOT) }

enum class MovementType { NORMAL, INTERNAL, REFUND, FEE }

data class Transaction(
    val id: Long,
    val title: String,
    val amount: Long,
    val date: LocalDate,
    val category: SpendingCategory? = null,
    val isIncome: Boolean = false,
    val needsReview: Boolean = false,
    val source: String = "Nhập tay",
    internal val learningKey: String? = null,
    val personalMatches: Int = 0,
    val type: MovementType = MovementType.NORMAL,
    val transferId: String? = null,
    val transferFee: Long = 0,
    val notifiedAt: Long? = null,
    val refundForId: Long? = null
) {
    // isIncome describes cash direction. Only these contributions affect budgets and reports.
    val isRevenue get() = isIncome && type == MovementType.NORMAL
    val spending: Long get() = when (type) {
        MovementType.INTERNAL -> transferFee
        MovementType.REFUND -> -amount
        MovementType.FEE -> amount
        MovementType.NORMAL -> if (isIncome) 0 else amount
    }
    val budgetCategory get() = category.takeUnless { type == MovementType.INTERNAL }
    val requiresReview get() = (needsReview && !isIncome && type == MovementType.NORMAL) ||
        (type == MovementType.REFUND && category == null && id > 0)
    val receiptTime get() = notifiedAt?.let { receiptClock.format(Instant.ofEpochMilli(it).atZone(ZoneId.systemDefault())) }
    val datedLabel get() = listOfNotNull(entryDate(date), receiptTime).joinToString(" · ")
    val displayType: String get() = when (type) {
        MovementType.INTERNAL -> if (transferFee > 0) "Nội bộ · Phí " + formatMoney(transferFee) else "Chuyển nội bộ"
        MovementType.REFUND -> category?.let { "Hoàn tiền · ${it.label}" } ?: "Hoàn tiền · Chờ phân loại"
        MovementType.FEE -> "Phí ngân hàng"
        MovementType.NORMAL -> if (requiresReview) "Cần kiểm tra danh mục" else category?.label ?: if (isIncome) "Thu nhập" else "Chưa phân loại"
    }
}

private val receiptClock = DateTimeFormatter.ofPattern("HH:mm", Locale.ROOT)

data class WalletSnapshot(
    val transactions: List<Transaction> = emptyList(),
    val budgets: Map<SpendingCategory, Long> = emptyMap(),
    val budgetHistory: Map<String, Map<SpendingCategory, Long>> = emptyMap(),
    val provisionalTransactions: List<ProvisionalTransaction> = emptyList(),
    val balanceHistory: List<BalanceChange> = emptyList(),
    val hasPreviousRecords: Boolean = false,
    val loaded: Boolean = false
) {
    internal val personal by lazy { PersonalCategories(transactions) }
    val needsOpeningBalance get() = balanceHistory.isEmpty() && transactions.isEmpty() &&
        budgetHistory.isEmpty() && !hasPreviousRecords
    val balance by lazy {
        val totals = transactionsForTotals(transactions, provisionalTransactions)
        WalletBalance(totals.incomeTotal() - totals.expenseTotal(), balanceHistory)
    }
}

enum class BudgetStatus { UNSET, NORMAL, NEAR_LIMIT, EXHAUSTED, EXCEEDED }

fun budgetStatus(spent: Long, limit: Long): BudgetStatus = when {
    limit <= 0 -> BudgetStatus.UNSET
    spent > limit -> BudgetStatus.EXCEEDED
    spent == limit -> BudgetStatus.EXHAUSTED
    spent >= limit - limit / 10 -> BudgetStatus.NEAR_LIMIT
    else -> BudgetStatus.NORMAL
}

fun formatMoney(amount: Long): String = NumberFormat.getIntegerInstance(Locale.forLanguageTag("vi-VN")).format(amount) + " đ"
fun monthLabel(today: LocalDate): String = "Tháng ${today.monthValue} / ${today.year}"
fun List<Transaction>.inMonth(today: LocalDate): List<Transaction> = filter { YearMonth.from(it.date) == YearMonth.from(today) }
fun List<Transaction>.expenseTotal(): Long = sumOf { it.spending }
fun List<Transaction>.incomeTotal(): Long = filter { it.isRevenue }.sumOf { it.amount }
fun List<Transaction>.spentIn(category: SpendingCategory): Long = filter { it.budgetCategory == category }.expenseTotal()
fun List<Transaction>.newestFirst(): List<Transaction> = sortedWith(compareByDescending<Transaction> { it.date }.thenByDescending { it.id })
