package com.example.smartpay.data

import java.time.LocalDate
import java.time.YearMonth
import java.time.temporal.ChronoUnit
import kotlin.math.abs
import kotlin.math.pow
import kotlin.math.roundToLong

internal enum class ForecastMethod { INSUFFICIENT, RECENT, WEEKDAY, MONTH_END }

internal data class SpendingForecast(
    val spent: Long,
    val limit: Long,
    val remainingDays: Int,
    val observedDays: Int,
    val spendingDays: Int,
    val method: ForecastMethod,
    val projected: Long?,
    val overDate: LocalDate?,
    val bills: List<MonthlyBill> = emptyList()
) {
    val upcoming get() = bills.filterNot { it.paid }.sumOf { it.amount }
    val expectedExtra: Long? get() = projected?.minus(spent)
    val overBy: Long? get() = projected?.takeIf { limit > 0 }?.minus(limit)
    val cautious: Boolean get() = observedDays < 14 || spendingDays < 7
}

private const val WINDOW = 56
private const val HOLDOUT = 14

/** Calendar-day series. Observations include today, so only tomorrow onward is projected. */
internal fun forecastSpending(today: LocalDate, totals: List<Transaction>,
    budgets: Map<SpendingCategory, Long>,
    patterns: MonthlyPatterns = monthlyPatterns(today, totals)): SpendingForecast {
    val month = YearMonth.from(today)
    val remaining = month.lengthOfMonth() - today.dayOfMonth
    val limit = budgets.filterKeys { it != SpendingCategory.OTHER }.values.filter { it > 0 }.sum()
    val firstDay = today.minusDays(WINDOW - 1L)
    val monthStart = month.atDay(1)
    val due = LongArray(month.lengthOfMonth() + 1)
    for (bill in patterns.bills) if (!bill.paid) due[bill.date.dayOfMonth] += bill.amount
    val amounts = LongArray(WINDOW)
    val daily = LongArray(WINDOW)
    var spent = 0L
    var start = WINDOW
    for (row in totals) {
        if (row.spending == 0L || row.amount <= 0 || row.date > today) continue
        if (row.date < firstDay) {
            start = 0
            continue
        }
        val index = ChronoUnit.DAYS.between(firstDay, row.date).toInt()
        if (row.date >= monthStart) spent += row.spending
        amounts[index] += row.spending
        if (row !in patterns.excluded) daily[index] += row.spending
        start = minOf(start, index)
    }
    // Refunds can reduce actual spending below zero but should not predict negative purchases.
    for (i in daily.indices) daily[i] = daily[i].coerceAtLeast(0L)
    val active = amounts.count { it > 0 }
    val days = WINDOW - start
    fun result(method: ForecastMethod, projected: Long?, crosses: LocalDate? = null) =
        SpendingForecast(spent, limit, remaining, days, active, method, projected, crosses, patterns.bills)
    if (remaining == 0) return result(ForecastMethod.MONTH_END, spent)
    if (active < 3) return result(ForecastMethod.INSUFFICIENT, null)

    // Rolling-origin validation. Each held-out day is predicted only from preceding days.
    // Keep the simpler model unless the weekday effect reduces absolute error by at least 10%.
    var recentError = 0.0
    var weekdayError = 0.0
    if (days >= 28 && active >= 7) {
        for (cut in WINDOW - HOLDOUT until WINDOW) {
            val trial = DailyRates(daily, start, cut)
            recentError += abs(trial.mean - daily[cut])
            weekdayError += abs(trial.weekday(cut) - daily[cut])
        }
    }
    // Ignore sub-dong rounding noise when the baseline is already exact.
    val weekly = recentError >= 1.0 && weekdayError <= recentError * 0.90
    val model = DailyRates(daily, start, WINDOW)
    var additional = 0.0
    var crosses: LocalDate? = null
    for (offset in 1..remaining) {
        additional += due[today.dayOfMonth + offset]
        additional += if (weekly) model.weekday(WINDOW - 1 + offset) else model.mean
        if (limit > 0 && spent <= limit && crosses == null && additional.roundToLong() > limit - spent)
            crosses = today.plusDays(offset.toLong())
    }
    val total = spent + additional.roundToLong().coerceAtMost(Long.MAX_VALUE - spent.coerceAtLeast(0L))
    return result(if (weekly) ForecastMethod.WEEKDAY else ForecastMethod.RECENT, total, crosses)
}

/** Exponential weighting with a two-week half-life. Two average days regularize
 * each weekday so a single exceptional receipt cannot determine every future Monday. */
private class DailyRates(data: LongArray, start: Int, end: Int) {
    private val byDay = DoubleArray(7)
    private val weights = DoubleArray(7)
    val mean: Double

    init {
        for (i in start until end) {
            val weight = 0.5.pow((end - 1 - i) / 14.0)
            weights[i % 7] += weight
            byDay[i % 7] += data[i] * weight
        }
        mean = byDay.sum() / weights.sum()
    }

    fun weekday(index: Int) = (byDay[index % 7] + 2 * mean) / (weights[index % 7] + 2)
}
