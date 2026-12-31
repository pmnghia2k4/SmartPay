package com.example.smartpay

import com.example.smartpay.data.*
import org.junit.Assert.*
import org.junit.Test
import java.time.LocalDate
import java.time.YearMonth
import kotlin.math.abs

class SpendingPatternsTest {
    private val today = LocalDate.of(2026, 12, 15)
    private val food = SpendingCategory.FOOD
    private val rent = SpendingCategory.HOUSING
    private val budget = mapOf(rent to 4_000_000L, food to 500_000L)
    private fun bill(date: LocalDate, amount: Long = 3_000_000L) =
        Transaction(date.toEpochDay() * 2, "Tiền nhà tháng ${date.monthValue}", amount, date, rent)
    private fun meal(date: LocalDate, amount: Long = 80_000L) =
        Transaction(date.toEpochDay() * 2 + 1, "Ăn trưa", amount, date, food)
    private val previous = (1L..3L).map { bill(today.minusMonths(it).withDayOfMonth(20)) }
    private val daily = (0L..55L).map { meal(today.minusDays(it)) }

    @Test fun rentIsCountedOnceAtDueDateWithoutChangingActualTotals() {
        val rows = previous + daily
        val result = forecastSpending(today, rows, budget)
        assertEquals(1_200_000L, result.spent)
        assertEquals(5_480_000L, result.projected)
        assertEquals(3_000_000L, result.upcoming)
        assertEquals(today.withDayOfMonth(20), result.overDate)
        assertEquals(result, forecastSpending(today, rows.reversed() + bill(today.plusDays(5)), budget))
        assertEquals(1_200_000L, rows.inMonth(today).expenseTotal())
    }

    @Test fun payingEarlyDoesNotCreateASecondCharge() {
        val result = forecastSpending(today, previous + daily + bill(today.minusDays(6)), budget)
        assertEquals(4_200_000L, result.spent)
        assertEquals(5_480_000L, result.projected)
        assertEquals(0L, result.upcoming)
        assertTrue(result.bills.single().paid)
        assertEquals(today.minusDays(6), result.bills.single().date)
    }

    @Test fun monthSuffixAndShortRentTitleDoNotSplitTheSeries() {
        val history = previous.mapIndexed { i, row ->
            if (i == 1) row.copy(title = "Tien nha") else row
        }
        val upcoming = monthlyPatterns(today, history).bills.single()
        assertEquals("Tiền nhà", upcoming.label)
        assertEquals(3_000_000L, upcoming.amount)
        val paid = history + bill(today).copy(title = "Tiền nhà")
        assertEquals(0L, forecastSpending(today, paid, budget).upcoming)
    }

    @Test fun provisionalOrUnconfirmedAmountsRemainInActualsWithoutAnExtraBill() {
        val saved = previous + daily
        val pending = ProvisionalTransaction("notice", 3_000_000L, today, null, false)
        val provisional = forecastSpending(today, transactionsForTotals(saved, listOf(pending)), budget)
        val waiting = forecastSpending(today, saved + bill(today).copy(needsReview = true), budget)
        for (r in listOf(provisional, waiting)) {
            assertEquals(4_200_000L, r.spent)
            assertEquals(0L, r.upcoming)
            assertTrue(r.bills.isEmpty())
        }
        assertEquals(5_480_000L, waiting.projected)
        assertEquals(waiting.projected, provisional.projected)
    }

    @Test fun monthEndLeapYearAndMedianAmountAreRespected() {
        val leap = LocalDate.of(2028, 2, 3)
        val rows = (1L..3L).map {
            bill(YearMonth.from(leap.minusMonths(it)).atEndOfMonth(), 450_000L + 25_000L * it)
        }
        val due = monthlyPatterns(leap, rows).bills.single()
        assertEquals(leap.withDayOfMonth(29), due.date)
        assertEquals(500_000L, due.amount)
        val end = forecastSpending(due.date, rows + bill(due.date, due.amount), budget)
        assertEquals(500_000L, end.projected)
        assertEquals(0L, end.upcoming)
    }

    @Test fun incompleteAmbiguousAndUnstableSeriesAreNotBills() {
        val bad = previous.first()
        val series = listOf(previous.take(2), previous + bad.copy(id = 900),
            previous.drop(1) + bad.copy(amount = 300_000),
            previous.drop(1) + bad.copy(date = bad.date.minusDays(9)),
            previous.drop(1) + bad.copy(category = food),
            previous.drop(1) + bad.copy(needsReview = true),
            previous.drop(1) + bad.copy(type = MovementType.INTERNAL),
            previous.drop(1) + bad.copy(type = MovementType.FEE),
            previous.drop(1) + bad.copy(isIncome = true),
            previous.drop(1) + bad.copy(type = MovementType.REFUND, isIncome = true),
            previous.map { it.copy(source = "Bank", title = "Chi tiền · Bank") })
        for (rows in series) assertTrue(monthlyPatterns(today, rows).bills.isEmpty())
    }

    @Test fun severalBillsCanCoexistButDeletedOrMissingMonthsAreNotInferred() {
        val internet = previous.map { it.copy(id = it.id + 1850, title = "Internet cáp quang",
            amount = 180_000, date = it.date.withDayOfMonth(25)) }
        val both = forecastSpending(today, daily + previous + internet, budget)
        assertEquals(3_180_000L, both.upcoming)
        assertEquals(listOf(20, 25), both.bills.map { it.date.dayOfMonth })
        val one = forecastSpending(today, daily + previous.drop(1) + internet, budget)
        assertEquals(180_000L, one.upcoming)
        assertTrue(monthlyPatterns(today.plusDays(7), previous).bills.isEmpty())
    }

    @Test fun matureDailyBaselineIgnoresDetailsOfTheUnconfirmedSource() {
        val pendingBill = ProvisionalTransaction("abc", 3_000_000L, today, null, false)
        val extra = ProvisionalTransaction("xyz", 75_000L, today, food, false)
        val result = forecastSpending(today, transactionsForTotals(previous + daily, listOf(pendingBill, extra)), budget)
        assertEquals(4_275_000L, result.spent)
        assertEquals(0L, result.upcoming)
        assertTrue(requireNotNull(result.projected) in 5_555_001L..5_700_000L)
    }

    @Test fun historyOutsideNinetyDaysAndOlderAlertsAreIgnored() {
        val old = (91L..97L).map { meal(today.minusDays(it)) }
        assertTrue(unusualExpenses(today, old + meal(today, 300_000)).isEmpty())
        val earlier = (9L..16L).map { meal(today.minusDays(it)) }
        assertTrue(unusualExpenses(today, earlier + meal(today.minusDays(8), 300_000)).isEmpty())
        val recent = (0L..4L).map { meal(today.minusDays(it), 300_000) }
        assertEquals(3, unusualExpenses(today, earlier + recent).size)
    }

    @Test fun bankPaymentsUseOpaqueKeyAndDoNotRevealMemo() {
        val rows = previous.map { it.copy(source = "Bank", learningKey = "opaque-key", title = "Nội dung riêng") }
        val result = monthlyPatterns(today, rows).bills.single()
        assertEquals(rent.label, result.label)
        assertTrue(monthlyPatterns(today, rows.drop(1) + rows.first().copy(learningKey = "other")).bills.isEmpty())
    }

    @Test fun unusualUsesConfirmedMedianExcludesCurrentDayAndOtherCategories() {
        val history = (1L..5).map { meal(today.minusDays(it), if (it == 3L) 2_000_000 else 40_000) }
        val large = meal(today, 300_000L)
        val noise = listOf(meal(today, 900_000L).copy(id = 12, needsReview = true),
            meal(today.plusDays(1), 2_000_000), bill(today.minusDays(2)), bill(today),
            meal(today.minusDays(3)).copy(id = 0), meal(today.minusDays(1)).copy(type = MovementType.FEE))
        val result = unusualExpenses(today, history + noise + large).single()
        assertEquals(40_000L, result.usual)
        assertEquals(5, result.samples)
        assertEquals(large, result.row)
        assertTrue(unusualExpenses(today, history + large.copy(amount = 85_000)).isEmpty())
        assertTrue(unusualExpenses(today, history.drop(1) + large).isEmpty())
        assertTrue(unusualExpenses(today, history.map { it.copy(date = today.minusDays(1)) } + large).isEmpty())
    }

    @Test fun noNotificationFromIncomeRefundTransferFeeOrRemovedTransaction() {
        val candidate = meal(today, 560_000)
        val base = daily.drop(1)
        for (row in listOf(candidate.copy(isIncome = true), candidate.copy(needsReview = true),
            candidate.copy(type = MovementType.REFUND), candidate.copy(type = MovementType.FEE),
            candidate.copy(type = MovementType.INTERNAL), candidate.copy(id = 0), candidate.copy(category = null))) {
            assertTrue(unusualExpenses(today, base + row).isEmpty())
        }
        assertTrue(unusualExpenses(today, base).isEmpty())
    }

    @Test fun replaySeparateDailyAndMonthlyPaymentsAcrossTwelveMonths() {
        // A separate ledger row for each rent payment; the existing aggregated replay remains unchanged.
        val start = LocalDate.of(2024, 10, 1)
        val full = generateSequence(start) { it.plusDays(1) }.takeWhile { it.year <= 2025 }
            .flatMap { if (it.dayOfMonth == 2) sequenceOf(meal(it), bill(it)) else sequenceOf(meal(it)) }.toList()
        for (cut in listOf(1, 7, 15, 23)) {
            var before = 0L
            var after = 0L
            for (m in 1..12) {
                val date = LocalDate.of(2025, m, cut)
                val actual = full.inMonth(date).expenseTotal()
                val ordinary = forecastSpending(date, full, budget, MonthlyPatterns(emptyList(), emptySet()))
                val updated = forecastSpending(date, full, budget)
                assertEquals(updated, forecastSpending(date, full.filter { it.date <= date }, budget))
                before += abs(requireNotNull(ordinary.projected) - actual)
                after += abs(requireNotNull(updated.projected) - actual)
            }
            assertTrue(after < before)
            assertEquals(0L, after)
            println("MONTHLY_REPLAY,$cut,12,$before,$after")
        }
    }

    @Test fun replayVariablePurchasesAndMonthlyRentWithOneDayJitter() {
        val start = LocalDate.of(2024, 10, 1)
        val rows = generateSequence(start) { it.plusDays(1) }.takeWhile { it.year <= 2025 }
            .flatMap { day ->
                val weekend = if (day.dayOfWeek.value >= 6) 50_000 else 0
                val variable = 45_000 + weekend + 1000 * (day.toEpochDay() * 17 % 61)
                val cost = 2_900_000L + (day.monthValue * 7 % 5) * 50_000L
                val expense = meal(day, variable)
                if (day.dayOfMonth == 19 + day.monthValue % 3) sequenceOf(expense, bill(day, cost))
                else sequenceOf(expense)
            }.toList()
        for (cut in listOf(1, 7, 15, 23)) {
            var before = 0L
            var after = 0L
            for (m in 1..12) {
                val date = LocalDate.of(2025, m, cut)
                val actual = rows.inMonth(date).expenseTotal()
                val known = rows.filter { it.date <= date }
                val ordinary = forecastSpending(date, known, budget, MonthlyPatterns(emptyList(), emptySet()))
                val updated = forecastSpending(date, known, budget)
                assertEquals(ordinary.spent, updated.spent)
                before += abs(requireNotNull(ordinary.projected) - actual)
                after += abs(requireNotNull(updated.projected) - actual)
            }
            assertTrue(after > 0L)
            assertTrue(after < before)
            println("VARIABLE_REPLAY,$cut,12,$before,$after")
        }
    }
}
