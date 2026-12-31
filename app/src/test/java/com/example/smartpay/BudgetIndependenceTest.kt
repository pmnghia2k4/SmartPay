package com.example.smartpay

import com.example.smartpay.data.*
import org.junit.Assert.assertEquals
import org.junit.Test
import java.time.LocalDate
import java.time.YearMonth

class BudgetIndependenceTest {
    private val date = LocalDate.of(2026, 12, 22)
    private val food = SpendingCategory.FOOD
    private val shop = SpendingCategory.SHOPPING
    private val limits = mapOf(food to 200_000L, shop to 100_000L)
    private val opening = WalletBalance(0).checkpoint(400_000L, true)
    private fun wallet(vararg tx: Transaction) = WalletSnapshot(tx.toList(), limits, balanceHistory = listOf(opening))
    private fun WalletSnapshot.summary() =
        summarizeMonth(transactionsForTotals(transactions, provisionalTransactions), YearMonth.from(date), budgets)

    @Test fun addingChangingAndRemovingLimitsNeverMovesMoney() {
        val before = wallet().copy(budgets = emptyMap())
        val planned = before.copy(budgets = limits)
        val raised = planned.copy(budgets = limits + (shop to 900_000L))
        val removed = raised.copy(budgets = emptyMap())
        for (snapshot in listOf(before, planned, raised, removed)) assertEquals(400_000L, snapshot.balance.amount)
        assertEquals(1_100_000L, raised.summary().budgetRemaining)
        assertEquals(0L, removed.summary().budgetLimit)
    }

    @Test fun aPurchaseCountsOnceInCashAndOnceInThePlan() {
        val after = wallet(Transaction(1, "Chi", 80_000, date, food))
        assertEquals(320_000L, after.balance.amount)
        assertEquals(220_000L, after.summary().budgetRemaining)
    }

    @Test fun overrunAndUncategorizedSpendingCountInTotalWithoutChangingOtherCategories() {
        val after = wallet(Transaction(1, "Chi", 260_000, date, food),
            Transaction(2, "Chờ", 70_000, date, needsReview = true))
        assertEquals(70_000L, after.balance.amount)
        assertEquals(-30_000L, after.summary().budgetRemaining)
        assertEquals(100_000L, after.summary().categories.single { it.category == shop }.remaining)
    }

    @Test fun monthExcludesPreviousSpendingAndTransferPrincipalButIncludesFeesAndRefunds() {
        val after = wallet(Transaction(1, "Trước", 120_000, date.minusMonths(1), shop),
            Transaction(2, "Ăn", 30_000, date, food),
            Transaction(3, "Hoàn", 10_000, date, food, true, type = MovementType.REFUND),
            Transaction(4, "Đi", 52_000, date, type = MovementType.INTERNAL, transferFee = 2_000),
            Transaction(5, "Đến", 50_000, date, isIncome = true, type = MovementType.INTERNAL))
        assertEquals(258_000L, after.balance.amount)
        assertEquals(278_000L, after.summary().budgetRemaining)
    }

    @Test fun incomeAndReconciliationRestoreWalletWithoutRestoringPlan() {
        val debit = Transaction(1, "Chi", 600_000, date, food)
        val after = wallet(debit)
        assertEquals(-200_000L, after.balance.amount)
        val income = wallet(debit, Transaction(2, "Thu", 300_000, date, isIncome = true))
        val restore = after.balance.checkpoint(100_000, false)
        val corrected = after.copy(balanceHistory = listOf(restore, opening))
        for (updated in listOf(income, corrected)) {
            assertEquals(100_000L, updated.balance.amount)
            assertEquals(-300_000L, updated.summary().budgetRemaining)
        }
    }

    @Test fun pendingAndBookedNotificationsHaveTheSameImpact() {
        val pending = wallet().copy(provisionalTransactions = listOf(ProvisionalTransaction("a", 450_000, date, null, false)))
        val posted = wallet(Transaction(1, "Chi", 450_000, date))
        for (updated in listOf(pending, posted)) {
            assertEquals(-50_000L, updated.balance.amount)
            assertEquals(-150_000L, updated.summary().budgetRemaining)
        }
    }

    @Test fun dailyPlanIgnoresOpeningBalance() {
        for (cash in listOf(0L, 100_000L, 800_000L)) {
            val snapshot = wallet().copy(balanceHistory = listOf(WalletBalance(0).checkpoint(cash, true)))
            val advice = BudgetAdvice(date, snapshot.summary())
            assertEquals(30_000L, advice.daily(advice.remaining))
        }
    }

    @Test fun negativeWalletCanHavePositiveRemainingPlan() {
        val after = wallet(Transaction(1, "Chi", 1_200_000, date, food))
            .copy(budgets = mapOf(food to 1_000_000L, shop to 1_000_000L))
        assertEquals(-800_000L, after.balance.amount)
        val advice = BudgetAdvice(date, after.summary())
        assertEquals(800_000L, advice.remaining)
        assertEquals(80_000L, advice.daily(advice.remaining))
    }
}
