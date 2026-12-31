package com.example.smartpay

import com.example.smartpay.data.*
import java.time.LocalDate
import org.junit.Assert.*
import org.junit.Test

class BudgetTest {
    @Test fun turnsRedAtNinetyPercent() {
        assertEquals(BudgetStatus.NORMAL, budgetStatus(899_999, 1_000_000))
        assertEquals(BudgetStatus.NEAR_LIMIT, budgetStatus(900_000, 1_000_000))
        assertEquals(BudgetStatus.NEAR_LIMIT, budgetStatus(999_999, 1_000_000))
        assertEquals(BudgetStatus.EXHAUSTED, budgetStatus(1_000_000, 1_000_000))
        assertEquals(BudgetStatus.EXCEEDED, budgetStatus(1_000_001, 1_000_000))
    }

    @Test fun unsetBudgetNeverWarnsOrDividesByZero() {
        assertEquals(BudgetStatus.UNSET, budgetStatus(100_000, 0))
        assertEquals(BudgetStatus.NORMAL, budgetStatus(0, 100))
    }

    @Test fun thresholdRoundsUpForWholeDong() {
        assertEquals(BudgetStatus.NORMAL, budgetStatus(90, 101))
        assertEquals(BudgetStatus.NEAR_LIMIT, budgetStatus(91, 101))
    }

    @Test fun monthlyBudgetExcludesPreviousMonthAndIncome() {
        val today = LocalDate.of(2026, 11, 1)
        val entries = listOf(
            Transaction(1, "Previous", 500_000, today.minusDays(1), SpendingCategory.FOOD),
            Transaction(2, "Current", 90_000, today, SpendingCategory.FOOD),
            Transaction(3, "Income", 100_000, today, SpendingCategory.FOOD, isIncome = true),
            Transaction(4, "Unknown", 20_000, today, needsReview = true))
        val month = entries.inMonth(today)
        assertEquals(90_000, month.spentIn(SpendingCategory.FOOD))
        assertEquals(110_000, month.expenseTotal())
        assertEquals(100_000, month.incomeTotal())
    }

    @Test fun newWalletHasNoSeededTransactionsOrBudgets() {
        assertTrue(WalletSnapshot().transactions.isEmpty())
        assertTrue(WalletSnapshot().budgets.isEmpty())
    }
}
