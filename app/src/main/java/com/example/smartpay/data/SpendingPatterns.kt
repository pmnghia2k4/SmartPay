package com.example.smartpay.data

import java.time.LocalDate
import java.time.YearMonth
import kotlin.math.abs

/** In-memory observations only. No new movements, notifications or bank text are stored. */
internal data class MonthlyBill(
    val category: SpendingCategory,
    val label: String,
    val date: LocalDate,
    val amount: Long,
    val paid: Boolean
)

internal data class MonthlyPatterns(
    val bills: List<MonthlyBill>,
    val excluded: Set<Transaction>
)

private fun List<Long>.median(): Long {
    val ordered = sorted()
    val low = ordered[(size - 1) / 2]
    return low + (ordered[size / 2] - low) / 2
}

private fun Transaction.isPurchase() =
    type == MovementType.NORMAL && !isIncome && amount > 0

private fun Transaction.isSample() = id > 0 && isPurchase() && !needsReview &&
    category != null && category != SpendingCategory.OTHER

// Do not present last month's number as part of this month's upcoming bill.
private val monthSuffix = Regex("""(?i)\s+(?:tháng|thang|t)\s*\d{1,2}(?:[/.-]\d{2,4})?\s*$""")
private fun Transaction.billTitle() = title.replace(monthSuffix, "").trim()

// A bank name alone cannot distinguish a subscription from other purchases at that bank.
private fun Transaction.patternKey(): String? {
    if (learningKey != null) return learningKey
    if (source != "Nhập tay") return null
    val name = billTitle()
    // The personal classifier intentionally ignores very short tokens such as "nhà".
    return PersonalCategories.keyFor(name) ?: when (val text = ExpenseClassifier.normalize(name)) {
        "tien nha", "tien tro", "gym" -> "monthly:$text"
        else -> null
    }
}

/** Require one confirmed, comparable payment per month for three consecutive months.
 * A payment with the same key this month always takes precedence over a prediction. */
internal fun monthlyPatterns(today: LocalDate, totals: List<Transaction>): MonthlyPatterns {
    val month = YearMonth.from(today)
    val first = month.minusMonths(3).atDay(1)
    val rows = totals.filter { it.date in first..today && it.isPurchase() }
    val bills = mutableListOf<MonthlyBill>()
    val excluded = mutableSetOf<Transaction>()
    val previousMonthStart = month.minusMonths(1).atDay(1)
    if (rows.none { it.isSample() && it.date < previousMonthStart })
        return MonthlyPatterns(bills, excluded)

    val current = month.atDay(1)
    val unresolved = rows.filter { it.date >= current && !it.isSample() }
    val groups = rows.filter { it.id > 0 }.groupBy { it.patternKey() }
    for ((key, group) in groups) {
        if (key == null || group.size < 3) continue
        val months = group.groupBy { YearMonth.from(it.date) }
        val thisMonth = months[month].orEmpty()
        if (thisMonth.size > 1) continue
        val payment = thisMonth.singleOrNull()
        // Prefer three completed months; this also recognises an early payment this month.
        val prior = (1L..3L).map { months[month.minusMonths(it)]?.singleOrNull() }
        val samples = if (prior.last() == null && payment != null)
            listOfNotNull(payment, prior[0], prior[1]) else prior.filterNotNull()
        if (samples.size != 3 || !samples.all { it.isSample() }) continue
        val recent = samples.first()
        if (samples.any { it.category != recent.category }) continue
        val category = requireNotNull(recent.category)
        val usual = samples.map { it.amount }.median()
        if (samples.any { abs(it.amount - usual) > usual * 0.15 }) continue

        val atEnd = samples.all { it.date.dayOfMonth == it.date.lengthOfMonth() }
        val day = if (atEnd) month.lengthOfMonth() else samples.map { it.date.dayOfMonth }.sorted()[1]
        if (!atEnd && samples.any { abs(it.date.dayOfMonth - minOf(day, it.date.lengthOfMonth())) > 3 }) continue
        val expected = month.atDay(minOf(day, month.lengthOfMonth()))
        if (payment != null && (abs(payment.amount - usual) > usual * 0.15 ||
                payment.isSample() && payment.category != category)) continue
        excluded.addAll(samples)
        if (payment != null) {
            excluded.add(payment)
            if (!payment.isSample()) continue
        } else {
            // Never add a second estimate on top of a possible unconfirmed payment.
            val possible = unresolved.filter {
                (it.category == null || it.category == category) && abs(it.amount - usual) <= usual * 0.15
            }
            if (possible.isNotEmpty()) {
                // A provisional entry has ID zero. Exclude just the matching row, not every ID zero.
                possible.singleOrNull()?.let(excluded::add)
                continue
            }
            if (expected <= today) continue
        }
        val label = if (recent.source == "Nhập tay") recent.billTitle() else category.label
        bills += MonthlyBill(category, label, payment?.date ?: expected, payment?.amount ?: usual, payment != null)
    }
    return MonthlyPatterns(bills.sortedWith(compareBy<MonthlyBill> { it.paid }.thenBy { it.date }.thenBy { it.label }), excluded)
}

internal data class UnusualExpense(
    val row: Transaction,
    val usual: Long,
    val samples: Int
)

/** Median and median absolute deviation (MAD) limit the influence of past outliers.
 * Compare with previous days only, never with the candidate itself or later spending. */
internal fun unusualExpenses(today: LocalDate, history: List<Transaction>): List<UnusualExpense> {
    val first = maxOf(today.withDayOfMonth(1), today.minusDays(6))
    val earliest = first.minusDays(90)
    val samples = history.filter { it.date in earliest..today && it.isSample() }
    val byCategory = samples.groupBy { it.category }
    val results = mutableListOf<UnusualExpense>()
    data class Baseline(val median: Long, val mad: Long, val count: Int)
    val baselines = mutableMapOf<Pair<SpendingCategory?, LocalDate>, Baseline>()
    for (row in samples.filter { it.date >= first }.newestFirst()) {
        val (center, mad, count) = baselines.getOrPut(row.category to row.date) {
            val from = row.date.minusDays(90)
            val prior = byCategory.getValue(row.category).filter { it.date >= from && it.date < row.date }
            if (prior.size < 5 || prior.map { it.date }.distinct().size < 3) return@getOrPut Baseline(0, 0, 0)
            val m = prior.map { it.amount }.median()
            Baseline(m, prior.map { abs(it.amount - m) }.median(), prior.size)
        }
        if (count == 0) continue
        val difference = row.amount - center
        if (difference >= 50_000L && row.amount >= 2.5 * center && difference > 4.5 * mad) {
            results.add(UnusualExpense(row, center, count))
            if (results.size == 3) break
        }
    }
    return results
}
