package com.example.smartpay

import com.example.smartpay.data.*
import org.junit.Assert.*
import org.junit.Test
import java.time.LocalDate
import java.time.YearMonth

class BudgetAdviceTest {
    private val food = SpendingCategory.FOOD
    private val shop = SpendingCategory.SHOPPING
    private val date = LocalDate.of(2026, 12, 25)
    private fun advice(limits: Map<SpendingCategory, Long>, vararg expenses: Pair<SpendingCategory?, Long>): BudgetAdvice {
        val transactions = expenses.map { (category, amount) -> Transaction(0, "Chi", amount, date, category) }
        return BudgetAdvice(date, summarizeMonth(transactions, YearMonth.from(date), limits))
    }

    @Test fun sevenDaysRemainingAndDailyGoalRequireOnlyTheDifference() {
        val a = advice(mapOf(food to 1_400_000L, shop to 500_000L), food to 1_260_000L)
        assertEquals(7, a.days)
        assertEquals(20_000L, a.daily(a.categories.first().remaining))
        val p = a.proposal(food, shop, 30_000)!!
        assertEquals(70_000L, p.amount)
        assertEquals(30_000L, a.daily(p.to.remaining + p.amount))
        assertNull(a.proposal(food, shop, 20_000))
        assertNull(a.proposal(food, food, 30_000))
        assertNull(a.proposal(food, shop, Long.MAX_VALUE))
    }

    @Test fun partialTransferAccountsForOverspendAndNeverSpendsCommittedMoney() {
        val custom = SpendingCategory.custom("Quà tặng")!!
        val a = advice(mapOf(food to 100_000L, custom to 120_000L), food to 130_000L, custom to 20_000L)
        val p = a.proposal(food, custom, 30_000)!!
        assertEquals(100_000L, p.amount)
        assertEquals(10_000L, a.daily(p.to.remaining + p.amount))
        assertEquals(0L, p.from.remaining - p.amount)
    }

    @Test fun unallocatedExpenseCapsGlobalAllowanceAndEmptyOrAtRiskSourcesAreExcluded() {
        val a = advice(mapOf(food to 100L, shop to 100L), food to 100L, null to 75L)
        assertEquals(25L, a.proposal(food, shop, 99)!!.amount)
        val depleted = advice(mapOf(food to 100L, shop to 100L), food to 100L, null to 100L)
        assertNull(depleted.proposal(food, shop, 10))
        val near = advice(mapOf(food to 100L, shop to 100L), food to 100L, shop to 90L)
        assertTrue(near.donorsFor(food).isEmpty())
        assertNull(near.proposal(food, shop, 100))
        assertTrue(advice(emptyMap()).categories.isEmpty())
    }

    @Test fun lastDayOfLeapMonthIncludesProvisionalSpendingAndIgnoresIncomeAndOtherMonths() {
        val last = LocalDate.of(2028, 2, 29)
        val saved = listOf(Transaction(1, "Chi", 20L, last, food),
            Transaction(2, "Thu", 100L, last, isIncome = true), Transaction(3, "Cũ", 40L, last.minusMonths(1), food))
        val pending = listOf(ProvisionalTransaction("a", 30, last, food, false), ProvisionalTransaction("b", 10, last, null, false))
        val a = BudgetAdvice(last, summarizeMonth(transactionsForTotals(saved, pending), YearMonth.from(last), mapOf(food to 100L)))
        assertEquals(1, a.days)
        assertEquals(40L, a.daily(a.remaining))
        assertEquals(50L, a.daily(a.categories.single().remaining))
        assertEquals(29, BudgetAdvice(last.withDayOfMonth(1), summarizeMonth(emptyList(), YearMonth.from(last), emptyMap())).days)
    }

    @Test fun sharedDailyAllowanceCapsTheSuggestedGoalAndOnlyShowsSafeSources() {
        val a = advice(mapOf(food to 700000L, shop to 500000L, SpendingCategory.HOUSING to 900000L),
            food to 720000L, null to 1310000L)
        assertEquals(10000L, a.dailyTotal)
        val target = requireNotNull(a.priority)
        assertEquals(0L, a.dailyFor(target))
        assertEquals(10000L, a.initialGoal(target))
        val source = requireNotNull(a.suggestedDonor(target, a.initialGoal(target)))
        assertEquals(shop, source.category)
        assertEquals(90000L, a.proposal(food, source.category, a.initialGoal(target))?.amount)
        val housingOnly = advice(mapOf(food to 100000L, SpendingCategory.HOUSING to 200000L), food to 100000L)
        assertNull(housingOnly.suggestedDonor(requireNotNull(housingOnly.priority), 1000L))
        assertTrue(housingOnly.canRedistribute)
    }

    @Test fun initialSuggestionUsesRoundNumbersButAPreciseGoalIsRespected() {
        val a = advice(mapOf(food to 1000000L, shop to 600000L), food to 920000L)
        val target = requireNotNull(a.priority)
        assertEquals(30000L, a.initialGoal(target))
        assertEquals(7 * 32258L - 80000L, a.proposal(food, shop, 32258L)?.amount)
    }

    @Test fun noTransferWhenNoFundsOrNoSource() {
        assertFalse(advice(emptyMap()).canRedistribute)
        assertFalse(advice(mapOf(food to 200000L)).canRedistribute)
        assertFalse(advice(mapOf(food to 500000L, shop to 300000L), food to 810000L).canRedistribute)
        val near = advice(mapOf(food to 500000L, shop to 300000L), food to 465000L, shop to 295000L)
        assertFalse(near.canRedistribute)
        assertEquals(shop, near.priority?.category)
    }
}
