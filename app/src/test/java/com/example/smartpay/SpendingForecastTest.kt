package com.example.smartpay

import com.example.smartpay.data.*
import org.junit.Assert.*
import org.junit.Test
import java.time.LocalDate

class SpendingForecastTest {
    private val date = LocalDate.of(2026, 12, 15)
    private fun expense(day: LocalDate, amount: Long = 100_000L) = Transaction(day.toEpochDay(),
        "Khoản chi", amount, day, null, needsReview = true)
    private val budgets = mapOf(SpendingCategory.FOOD to 1_500_000L, SpendingCategory.HOUSING to 500_000L)
    private fun days(end: LocalDate, count: Int) = List(count) { expense(end.minusDays(it.toLong())) }

    @Test fun sparseWalletNeverProjectsOneLargePaymentOrCountsIncome() {
        val rows = days(date, 2) + expense(date, 10_000_000) + expense(date.minusDays(2)).copy(isIncome = true)
        val result = forecastSpending(date, rows, budgets)
        assertEquals(2, result.spendingDays)
        assertNull(result.projected)
        assertEquals(10_200_000L, result.spent)
        assertEquals(ForecastMethod.INSUFFICIENT, forecastSpending(date, emptyList(), emptyMap()).method)
    }

    @Test fun includesProvisionalAndUnclassifiedOnceExcludingFutureAndIncome() {
        val saved = days(date.minusDays(1), 14) + expense(date.plusDays(1), 500_000) + expense(date).copy(isIncome = true)
        val pending = ProvisionalTransaction("test", 100_000, date, null, false)
        val result = forecastSpending(date, transactionsForTotals(saved, listOf(pending)), budgets)
        assertEquals(1_500_000L, result.spent)
        assertEquals(3_100_000L, result.projected)
        assertEquals(1_100_000L, result.overBy)
        assertEquals(date.withDayOfMonth(21), result.overDate)
        assertEquals(result, forecastSpending(date, saved + expense(date), budgets))
    }

    @Test fun priorMonthHelpsEarlyForecastButDoesNotIncreaseCurrentSpending() {
        val first = LocalDate.of(2028, 2, 1)
        val result = forecastSpending(first, days(first, 65), emptyMap())
        assertEquals(56, result.observedDays)
        assertEquals(28, result.remainingDays)
        assertEquals(100_000L, result.spent)
        assertEquals(2_900_000L, result.projected)
        assertNull(result.overBy)
        assertNull(result.overDate)
        val end = first.withDayOfMonth(29)
        val last = forecastSpending(end, listOf(expense(end)), budgets)
        assertEquals(ForecastMethod.MONTH_END, last.method)
        assertEquals(last.spent, last.projected)
        assertEquals(0L, last.expectedExtra)
    }

    @Test fun regularWeekendPeaksWinValidationButUniformSpendingUsesBaseline() {
        val uniform = days(date, 56)
        val weekend = uniform.map { if (it.date.dayOfWeek.value > 5) it.copy(amount = 500_000L) else it }
        val forecast = forecastSpending(date, weekend, budgets)
        assertEquals(ForecastMethod.WEEKDAY, forecast.method)
        assertTrue(forecast.projected!! > forecast.spent)
        assertTrue(forecast.overBy!! > 0)
        assertNull(forecast.overDate)
        assertEquals(ForecastMethod.RECENT, forecastSpending(date, uniform, budgets).method)
    }

    @Test fun countsZeroDaysAndGivesMoreWeightToRecentChanges() {
        val rows = days(date, 10)
        val recent = rows.mapIndexed { index, r -> if (index < 5) r.copy(amount = 200_000) else r }
        val old = rows.mapIndexed { index, r -> if (index >= 5) r.copy(amount = 200_000) else r }
        assertTrue(forecastSpending(date, recent, budgets).projected!! > forecastSpending(date, old, budgets).projected!!)
        val sparse = rows.filterIndexed { i, _ -> i % 3 == 0 }
        val prediction = forecastSpending(date, sparse, budgets)
        assertEquals(10, prediction.observedDays)
        assertEquals(4, prediction.spendingDays)
        assertTrue(prediction.expectedExtra!! in 500_000L..800_000L)
        assertNull(prediction.overDate)
        assertNull(forecastSpending(date, rows.map { it.copy(date = it.date.minusDays(65)) }, budgets).projected)
    }
}
