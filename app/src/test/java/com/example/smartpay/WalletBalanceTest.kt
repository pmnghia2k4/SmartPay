package com.example.smartpay

import com.example.smartpay.data.*
import org.junit.Assert.*
import org.junit.Test
import java.time.LocalDate

class WalletBalanceTest {
    private val day = LocalDate.of(2026, 12, 1)
    private val opening = WalletBalance(0).checkpoint(1_000_000, true, 1000)
    private val pay = Transaction(1, "Lương", 200_000, day.minusDays(1), isIncome = true)
    private val coffee = Transaction(2, "Cà phê", 40_000, day, needsReview = true)
    private fun balance(vararg tx: Transaction) = WalletSnapshot(transactions = tx.toList(), balanceHistory = listOf(opening)).balance.amount

    @Test fun emptyWalletRequiresAnExplicitAmountEvenForZero() {
        assertTrue(WalletSnapshot().needsOpeningBalance)
        val zero = WalletBalance(0).checkpoint(0, true)
        assertFalse(WalletSnapshot(balanceHistory = listOf(zero)).needsOpeningBalance)
        assertNull(zero.previousBalance)
        assertThrows(IllegalArgumentException::class.java) { WalletBalance(0).checkpoint(-1, true) }
        assertThrows(IllegalArgumentException::class.java) { WalletBalance(0).checkpoint(1_000_000_000_000, true) }
    }

    @Test fun allMonthsAndUnreviewedExpensesCountWithoutChangingReports() {
        assertEquals(1_160_000L, balance(pay, coffee))
        assertEquals(1_120_000L, balance(pay, coffee.copy(amount = 80_000)))
        assertEquals(1_200_000L, balance(pay))
        assertEquals(-40_000L, balance(coffee.copy(amount = 1_040_000)))
        val old = WalletSnapshot(listOf(pay, coffee))
        assertFalse(old.needsOpeningBalance)
        val change = old.balance.checkpoint(3_000_000, false)
        val updated = old.copy(balanceHistory = listOf(change))
        assertEquals(3_000_000L, updated.balance.amount)
        assertEquals(160_000L, change.previousBalance)
        assertEquals(40_000L, updated.transactions.inMonth(day).expenseTotal())
        assertEquals(0L, updated.transactions.inMonth(day).incomeTotal())
    }

    @Test fun transfersOnlyDeductBundledFeeRefundsCreditAndSeparateFeesDebit() {
        val incoming = pay.copy(type = MovementType.INTERNAL)
        val outgoing = coffee.copy(amount = 202_000, type = MovementType.INTERNAL, transferFee = 2_000)
        assertEquals(998_000L, balance(incoming, outgoing))
        assertEquals(1_000_000L, balance(incoming))
        assertEquals(1_160_000L, balance(pay.copy(type = MovementType.REFUND), coffee.copy(type = MovementType.FEE)))
    }

    @Test fun provisionalAmountsAreCountedExactlyOnceThroughConfirmation() {
        val pending = ProvisionalTransaction("p", coffee.amount, day, null, false)
        val snapshot = WalletSnapshot(provisionalTransactions = listOf(pending), balanceHistory = listOf(opening))
        assertEquals(960_000L, snapshot.balance.amount)
        val change = snapshot.balance.checkpoint(900_000, false)
        assertEquals(900_000L, WalletSnapshot(listOf(coffee), balanceHistory = listOf(change, opening)).balance.amount)
    }

    @Test fun latestAdjustmentReplacesOldOffsetAndConcurrentAdjustmentsAreNotAdded() {
        val initial = WalletBalance(0, listOf(opening))
        val a = initial.checkpoint(30_000, false, 1200)
        val b = initial.checkpoint(20_000, false, 1300)
        val balance = WalletBalance(-5_000, listOf(a, opening, b))
        assertEquals(15_000L, balance.amount)
        assertEquals(1301L, balance.checkpoint(0, false, 1100).timestamp)
        assertThrows(IllegalArgumentException::class.java) { balance.checkpoint(15_000, false) }
        assertThrows(IllegalArgumentException::class.java) { balance.checkpoint(0, true) }
    }
}
