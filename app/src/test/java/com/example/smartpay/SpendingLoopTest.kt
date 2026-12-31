package com.example.smartpay

import com.example.smartpay.data.*
import com.example.smartpay.notifications.ImportHealth
import org.junit.Assert.*
import org.junit.Test
import java.time.LocalDate
import java.time.YearMonth

class SpendingLoopTest {
    private val today = LocalDate.of(2026, 11, 18)
    private val month = YearMonth.from(today)
    private val plan = mapOf(SpendingCategory.FOOD to 1_000_000L)
    private fun payment(amount: Long = 50_000, review: Boolean = false, date: LocalDate = today) =
        Transaction(1, "Bữa trưa", amount, date, SpendingCategory.FOOD, needsReview = review)

    @Test fun reviewBannerAlwaysOpensExactlyThePendingSubsetOfTheVisibleRows() {
        val expense = payment(review = true)
        val refund = Transaction(2, "Hoàn", 20_000, today, isIncome = true, type = MovementType.REFUND)
        val rows = listOf(expense, refund, refund.copy(id = 3, category = SpendingCategory.FOOD),
            refund.copy(id = 4, date = today.minusMonths(1)), expense.copy(id = 5, date = today.minusDays(1)),
            expense.copy(id = 6, category = SpendingCategory.SHOPPING), payment().copy(id = 7))
        for (tab in TransactionFilter.entries) {
            val selection = TransactionSelection(tab)
            val review = selection.openReview()
            assertEquals(review, review.openReview())
            val expected = filteredTransactions(rows, tab, month, null).filter { it.requiresReview }
            assertEquals(tab.name, expected, review.rows(rows, month, null, null))
        }
        assertEquals(listOf(refund), TransactionSelection(TransactionFilter.REFUND).openReview().rows(rows, month, null, null))
        assertEquals(listOf(expense), TransactionSelection(TransactionFilter.EXPENSE).openReview()
            .rows(rows, month, SpendingCategory.FOOD, today))
    }

    @Test fun refundReviewTracksChangesWithoutSwitchingToOtherPendingTypes() {
        val expense = payment(review = true)
        val refund = Transaction(2, "Hoàn", 20_000, today, isIncome = true, type = MovementType.REFUND)
        val scoped = TransactionSelection(TransactionFilter.REFUND).openReview()
        val updated = listOf(expense, refund.copy(category = SpendingCategory.FOOD))
        assertTrue(scoped.rows(updated, null, null, null).isEmpty())
        assertEquals(listOf(expense), TransactionSelection(TransactionFilter.REVIEW).rows(updated, null, null, null))
        val nextRefund = refund.copy(id = 3)
        assertEquals(listOf(nextRefund), scoped.rows(updated + nextRefund, null, null, null))
    }
    private fun step(rows: List<Transaction> = emptyList(), budgets: Map<SpendingCategory, Long> = emptyMap(),
        history: Map<String, Map<SpendingCategory, Long>> = emptyMap(), health: ImportHealth = ImportHealth(),
        settings: ImportSettings = ImportSettings(), access: Boolean = true, connected: Boolean = true, day: LocalDate = today) =
        nextSpendingStep(rows, budgets, history, health, settings, access, connected, day)

    @Test fun fullCycleChangesNextActionAsSavedDataChanges() {
        assertEquals(LoopAction.PLAN_MONTH, step().action)
        assertEquals(LoopAction.ADD_TRANSACTION, step(budgets = plan).action)
        assertEquals(LoopAction.REVIEW_CATEGORIES, step(listOf(payment(review = true)), plan).action)
        assertEquals(LoopAction.REVIEW_MONTH, step(listOf(payment()), plan).action)
        val december = today.withDayOfMonth(1).plusMonths(1)
        val next = step(listOf(payment()), history = mapOf(month.toString() to plan), day = december)
        assertEquals(LoopAction.REVIEW_MONTH, next.action)
        assertEquals(month, next.month)
        assertEquals(LoopAction.ADD_TRANSACTION, step(listOf(payment()), plan, day = december).action)
    }
    @Test fun monthEndAndRolloverExposePendingRowsEvenWithNoPlan() {
        val end = LocalDate.of(2026, 12, 31)
        val old = payment(review = true, date = end.withDayOfMonth(2))
        val refund = Transaction(2, "Hoàn", 5000, end, isIncome = true, type = MovementType.REFUND)
        val rows = listOf(old, refund, payment(date = end), payment(review = true, date = end.minusMonths(1)))
        for (day in listOf(end, end.plusDays(1))) {
            val step = step(rows, day = day)
            assertEquals(LoopAction.REVIEW_CATEGORIES, step.action)
            assertEquals(YearMonth.from(end), step.month)
            assertTrue(step.title.contains("2 giao dịch"))
        }
        assertEquals(YearMonth.from(end.minusMonths(1)), step(rows.takeLast(1), plan, day = end).month)
        assertNotEquals(LoopAction.REVIEW_CATEGORIES, step(listOf(payment(date = end)), day = end.plusDays(1)).action)
    }
    @Test fun namedBudgetFollowsExpensesThroughSummaryAlertAndNextMonthPlan() {
        val trip = requireNotNull(SpendingCategory.custom("  Du  lịch / Đà Nẵng  "))
        assertEquals("Du lịch / Đà Nẵng", trip.label)
        assertEquals(trip, SpendingCategory.valueOf(trip.name))
        assertNull(SpendingCategory.custom("ĂN UỐNG"))
        assertNull(SpendingCategory.custom(" "))
        assertNull(SpendingCategory.custom("a".repeat(41)))
        val limits = mapOf(trip to 100_000L)
        val rows = listOf(payment(90_000).copy(category = trip), payment(7_000),
            payment(1_000_000, date = today.minusMonths(1)).copy(category = trip))
        val summary = summarizeMonth(rows, month, limits)
        assertEquals(90_000L, summary.categories.single { it.category == trip }.spent)
        assertEquals(97_000L, summary.expense)
        assertTrue(step(rows, limits).detail.contains(trip.label))
        assertEquals(100_000L, budgetPlanDefaults(limits, emptyMap())[trip])
    }
    @Test fun missingNotificationDataTakesPriorityOverBudgetAdvice() {
        val rows = listOf(payment(950_000, review = true))
        assertEquals(LoopAction.CHECK_IMPORTS, step(rows, plan, health = ImportHealth(pending = 3)).action)
        assertEquals(LoopAction.CHECK_IMPORTS, step(rows, plan, health = ImportHealth(review = 2)).action)
        assertEquals(LoopAction.CHECK_IMPORTS, step(rows, plan, settings = ImportSettings(captureFailure = true)).action)
        val reconnected = ImportSettings(enabled = true, lastDisconnectedAt = 1)
        assertEquals(LoopAction.REVIEW_CATEGORIES, step(rows, plan, settings = reconnected).action)
        assertEquals(LoopAction.CHECK_IMPORTS, step(rows, plan, settings = reconnected, connected = false).action)
        assertEquals(LoopAction.PLAN_MONTH, step(settings = reconnected.copy(enabled = false)).action)
    }
    @Test fun planningComesBeforeReviewWhenNoBudgetCategoriesCanBeChosen() {
        val row = payment(review = true)
        assertEquals(LoopAction.PLAN_MONTH, step(listOf(row)).action)
        assertEquals(LoopAction.PLAN_MONTH, step(listOf(row), mapOf(SpendingCategory.FOOD to 0L)).action)
        assertEquals(LoopAction.REVIEW_CATEGORIES, step(listOf(row), plan).action)
    }
    @Test fun manualUsersCanCompleteTheCycleWithoutNotificationPermission() {
        assertEquals(LoopAction.PLAN_MONTH, step(access = false, connected = false).action)
        assertEquals(LoopAction.ADD_TRANSACTION, step(budgets = plan, access = false, connected = false).action)
        assertEquals(LoopAction.REVIEW_MONTH, step(listOf(payment()), plan, access = false, connected = false).action)
        assertEquals(LoopAction.CHECK_IMPORTS, step(settings = ImportSettings(enabled = true), access = false).action)
    }
    @Test fun nearLimitActionOnlyUsesCurrentMonthExpenses() {
        val rows = listOf(payment(900_000), Transaction(2, "Lương", 20_000_000, today, isIncome = true), payment(10_000_000, date = today.minusMonths(1)))
        assertTrue(step(rows, plan).title.contains("hạn mức"))
        assertEquals(LoopAction.ADD_TRANSACTION, step(listOf(payment(date = today.minusMonths(1))), plan).action)
    }
    @Test fun summariesRespectMonthIncomeAndUnclassifiedExpenses() {
        val rows = listOf(payment(90_000, review = true), payment(900_000, date = today.minusMonths(1)),
            Transaction(2, "Thu", 500_000, today, isIncome = true), Transaction(3, "Chưa rõ", 10_000, today, needsReview = true),
            Transaction(4, "Bút", 5_000, today, SpendingCategory.OTHER))
        val summary = summarizeMonth(rows, month, plan)
        assertEquals(4, summary.count)
        assertEquals(500_000L, summary.income)
        assertEquals(105_000L, summary.expense)
        assertEquals(5_000L, summary.otherExpense)
        assertFalse(summary.categories.any { it.category == SpendingCategory.OTHER })
        assertEquals(10_000L, summary.uncategorized)
        assertEquals(2, summary.review)
        assertEquals(90_000L, summary.categories.first { it.category == SpendingCategory.FOOD }.spent)
        assertEquals(1_000_000L, summary.categories.first { it.category == SpendingCategory.FOOD }.limit)
    }
    @Test fun nextPlanPreservesExistingTargetIncludingExplicitZero() {
        val source = mapOf(SpendingCategory.FOOD to 1_000_000L, SpendingCategory.HOUSING to 2_000_000L, SpendingCategory.OTHER to 100_000L)
        val target = mapOf(SpendingCategory.FOOD to 800_000L, SpendingCategory.HOUSING to 0L)
        val result = budgetPlanDefaults(source, target)
        assertEquals(800_000L, result[SpendingCategory.FOOD])
        assertEquals(0L, result[SpendingCategory.HOUSING])
        assertFalse(result.containsKey(SpendingCategory.OTHER))
        assertEquals(setOf(SpendingCategory.FOOD, SpendingCategory.SHOPPING, SpendingCategory.TRANSPORT, SpendingCategory.HOUSING), result.keys)
        assertEquals(2_000_000L, source[SpendingCategory.HOUSING])
    }
    @Test fun decemberLoopReviewsLastYearWithoutDroppingData() {
        val january = LocalDate.of(2027, 1, 1)
        assertEquals(YearMonth.of(2026, 12), step(listOf(payment(date = LocalDate.of(2026, 12, 31))), day = january).month)
    }
    @Test fun typedDatesRejectInvalidCalendarDaysAndSupportLeapYears() {
        assertNull(parseEntryDate("31/02/2026"))
        assertNull(parseEntryDate("29/02/2025"))
        assertEquals(LocalDate.of(2024, 2, 29), parseEntryDate("29/02/2024"))
        assertEquals(today, parseEntryDate(entryDate(today)))
    }
    @Test fun manualDraftValidationRejectsFutureZeroAndMissingCategory() {
        val draft = TransactionDraft("test-id", "Bữa trưa", 50_000, today, SpendingCategory.FOOD, false)
        assertTrue(draft.valid(today))
        assertTrue(draft.copy(income = true, category = null).valid(today))
        assertFalse(draft.copy(amount = 0).valid(today))
        assertFalse(draft.copy(date = today.plusDays(1)).valid(today))
        assertFalse(draft.copy(category = null).valid(today))
        assertFalse(draft.copy(title = " ").valid(today))
        assertFalse(draft.copy(requestId = "bad/key").valid(today))
    }
    @Test fun filtersLetTheReviewQueueShrinkWithoutMixingIncomeOrOtherMonths() {
        val pending = payment(review = true)
        val old = payment(review = true, date = today.minusMonths(1)).copy(id = 2)
        val income = Transaction(3, "Thu", 100_000, today, isIncome = true)
        val rows = listOf(pending, old, income)
        assertEquals(listOf(pending), filteredTransactions(rows, TransactionFilter.REVIEW, month, null))
        assertEquals(listOf(income), filteredTransactions(rows, TransactionFilter.INCOME, month, null))
        assertEquals(listOf(pending), filteredTransactions(rows, TransactionFilter.EXPENSE, month, SpendingCategory.FOOD))
        assertTrue(filteredTransactions(listOf(pending.copy(needsReview = false)), TransactionFilter.REVIEW, month, null).isEmpty())
    }
}
