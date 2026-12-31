package com.example.smartpay

import com.example.smartpay.data.*
import com.example.smartpay.notifications.NotificationEnvelope
import com.example.smartpay.notifications.NotificationIntake
import org.junit.Assert.*
import org.junit.Test
import java.time.LocalDate
import java.time.YearMonth

class TransactionAccuracyTest {
    private val day = LocalDate.of(2026, 11, 16)
    private val food = SpendingCategory.FOOD
    private val debit = Transaction(1, "Quán cà phê", 102_000, day, food, needsReview = true)
    private val credit = Transaction(2, "Nhận", 100_000, day, isIncome = true)

    @Test fun onlyOffersOppositeMovementsWithTheFeeExplicitlyIncluded() {
        assertFalse(debit.canPairWith(credit, 0))
        assertTrue(debit.canPairWith(credit, 2000))
        assertTrue(credit.canPairWith(debit.copy(date = day.minusDays(1)), 2000))
        assertFalse(credit.canPairWith(debit.copy(date = day.minusDays(2)), 2000))
        assertFalse(credit.canPairWith(debit.copy(isIncome = true), 2000))
        assertFalse(credit.copy(type = MovementType.REFUND).canPairWith(debit, 2000))
        assertFalse(credit.canPairWith(debit.copy(type = MovementType.INTERNAL), 2000))
        assertFalse(credit.canPairWith(debit.copy(amount = 99000), -1000))
    }

    @Test fun realSpendingIsNetOfRefundPlusFeesAndExcludesInternalPrincipal() {
        val rows = listOf(
            debit.copy(type = MovementType.INTERNAL, transferFee = 2000),
            credit.copy(type = MovementType.INTERNAL),
            debit.copy(id = 3, amount = 60000, needsReview = false),
            credit.copy(id = 4, amount = 15000, type = MovementType.REFUND, category = food),
            debit.copy(id = 5, amount = 3000, type = MovementType.FEE, category = null),
            credit.copy(id = 6, amount = 1000000))
        val summary = summarizeMonth(rows, YearMonth.from(day), mapOf(food to 200000L))
        assertEquals(1000000L, summary.income)
        assertEquals(50000L, summary.expense)
        assertEquals(45000L, summary.categories.first { it.category == food }.spent)
        assertEquals(0L, summary.uncategorized)
        assertEquals(5000L, summary.fees)
        assertEquals(15000L, summary.refunds)
        assertEquals(0L, summary.unassignedRefunds)
        assertEquals(0, summary.review)
        assertEquals(50000L, forecastSpending(day, rows, emptyMap()).spent)
        assertEquals(1, PersonalCategories(rows).exampleCount)
        assertEquals(6, filteredTransactions(rows, TransactionFilter.ALL, null, null).size)
        assertEquals(1, filteredTransactions(rows, TransactionFilter.INCOME, null, null).size)
        assertTrue(filteredTransactions(rows, TransactionFilter.REVIEW, null, null).isEmpty())
        assertEquals(45000L, filteredTransactions(rows, TransactionFilter.EXPENSE, null, food).expenseTotal())
        assertEquals(2, filteredTransactions(rows, TransactionFilter.FEE, null, null).size)
        assertEquals(2, filteredTransactions(rows, TransactionFilter.INTERNAL, null, null).size)
        assertEquals(1, filteredTransactions(rows, TransactionFilter.REFUND, null, null).size)
    }

    @Test fun aTransferMemoOrSecondaryFeeCannotReclassifyThePayment() {
        fun parse(body: String) = NotificationIntake.prepare(NotificationEnvelope("qa","k",100,100,text = body),"qa")
        assertEquals(MovementType.NORMAL, parse("TK 012 +85.000 VND. ND: hoàn tiền vé").single().type)
        assertEquals(MovementType.NORMAL, parse("TK 012 -65.000 VND. Phí: 1.000 VND").single().type)
        assertEquals(MovementType.FEE, parse("TK 012 thu phí duy trì -5.000 VND").single().type)
        assertEquals(MovementType.REFUND, parse("TK 012 hoàn tiền giao dịch +40.000 VND").single().type)
        assertTrue(parse("TK 012 đã hoàn tiền +50.000 VND. Trạng thái: thất bại").isEmpty())
        assertTrue(parse("Ưu đãi hoàn tiền đến +70.000 VND vào tài khoản").isEmpty())
    }

    @Test fun netRefundInNewMonthCannotOverflowForecastOrTransferMoreThanLimit() {
        val refund = credit.copy(type = MovementType.REFUND, category = food)
        val purchases = (1..3).map { debit.copy(id = it + 9L, date = day.minusDays(it.toLong()), amount = 1000) }
        val rows = purchases + refund
        val result = forecastSpending(day, rows, emptyMap())
        assertEquals(-97000L, result.spent)
        assertTrue(requireNotNull(result.projected) in -97000L..100000L)
        val advice = BudgetAdvice(day, summarizeMonth(rows, YearMonth.from(day),
            mapOf(food to 5000L, SpendingCategory.HOUSING to 10000L)))
        assertEquals(5000L, advice.proposal(SpendingCategory.HOUSING, food, 10000L)?.amount)
    }

    @Test fun directionMustAgreeWithRefundAndFee() {
        val base = TransactionDraft("qa", "Hoàn tiền", 3000, day, null, true, MovementType.REFUND)
        assertTrue(base.valid(day))
        assertFalse(base.copy(income = false).valid(day))
        assertFalse(base.copy(type = MovementType.FEE).valid(day))
        assertTrue(base.copy(type = MovementType.FEE, income = false).valid(day))
        assertTrue(base.copy(type = MovementType.INTERNAL, income = false).valid(day))
    }
}
