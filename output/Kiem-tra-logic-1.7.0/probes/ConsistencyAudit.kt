package com.example.smartpay

import android.os.Bundle
import androidx.test.platform.app.InstrumentationRegistry
import com.example.smartpay.data.*
import java.time.LocalDate
import java.time.YearMonth
import java.util.UUID
import org.junit.Test
import org.junit.Assert.*

// Measurements, not acceptance tests. Compare their emitted values to the business rules.
class ConsistencyAudit {
    private val runner get() = InstrumentationRegistry.getInstrumentation()
    private val day = LocalDate.now()
    private val month = YearMonth.from(day).toString()
    private val kind = WalletSyncStore.TRANSACTIONS
    private fun record(value: String) = runner.sendStatus(2, Bundle().apply { putString("stream", "AUDIT $value\n") })
    private fun db(test: (WalletDatabase) -> Unit) {
        val ctx = runner.targetContext
        check(ctx.packageName == "com.example.smartpay.qa")
        val name = "consistency-test-${UUID.randomUUID()}.db"
        try { WalletDatabase(ctx, name).use(test) } finally { ctx.deleteDatabase(name) }
    }
    private fun transfer(source: WalletDatabase, dest: WalletDatabase, table: String) {
        val a = WalletSyncStore(source)
        val rows = a.pending(table, "fixture")
        WalletSyncStore(dest).receive(table, rows, "fixture")
        a.acknowledge(table, rows)
    }
    private fun WalletDatabase.read() = snapshot(month)

    @Test fun editWhileAnotherCopyPairsTheSameCredit() = db { a -> db { b ->
        a.setBalance(a.read().balance, 1_000_000, true)
        a.insert(Transaction(0, "Debit", 500_000, day), "manual:debit")
        a.insert(Transaction(0, "Credit", 500_000, day, isIncome = true), "manual:credit")
        transfer(a, b, kind)
        transfer(a, b, WalletSyncStore.BALANCES)
        val debit = a.read().transactions.single { !it.isIncome }
        val credit = a.read().transactions.single { it.isIncome }
        a.applyChange(TransactionChange.PairTransfer(debit, credit, 0))
        assertEquals(1_000_000L, a.read().balance.amount)
        Thread.sleep(50)
        val other = b.read().transactions.single { it.isIncome }
        b.saveDraft(TransactionDraft("edit", "Credit revised", other.amount, day, null, true), other)
        assertEquals(1_000_000L, b.read().balance.amount)
        val sa = WalletSyncStore(a)
        val sb = WalletSyncStore(b)
        val left = sa.pending(kind, "fixture")
        val right = sb.pending(kind, "fixture")
        sa.receive(kind, right, "fixture")
        sb.receive(kind, left, "fixture")
        val merged = a.read()
        assertEquals(merged.balance.amount, b.read().balance.amount)
        record("pair expected=1000000 A=${merged.balance.amount} B=${b.read().balance.amount} pairedRows=${merged.transactions.count { it.transferId != null }} income=${merged.transactions.incomeTotal()}")
    } }

    @Test fun reserveBeforeProposingBudgetTransfers() {
        val date = LocalDate.of(2026,12,15)
        val food = SpendingCategory.FOOD
        val gym = requireNotNull(SpendingCategory.custom("Thể thao"))
        val plan = mapOf(food to 300_000L, gym to 300_000L)
        val rows = (1L..3L).map { Transaction(it, "Gym", 300_000, date.minusMonths(it).withDayOfMonth(20), gym) } +
            listOf(100_000L,100_000L,90_000L).mapIndexed { i, n -> Transaction(i + 4L, "Cơm", n, date.minusDays(i.toLong()), food) }
        val forecast = forecastSpending(date, rows, plan)
        val advice = BudgetAdvice(date, summarizeMonth(rows, YearMonth.from(date), plan))
        assertEquals(300_000L, forecast.upcoming)
        assertEquals(310_000L, advice.remaining)
        val target = requireNotNull(advice.priority)
        val goal = advice.initialGoal(target)
        val donor = advice.suggestedDonor(target, goal)
        val suggested = advice.proposal(food, donor?.category, goal)
        record("bill reserved=${forecast.upcoming} dailyAfterReserve=${advice.daily(advice.remaining-forecast.upcoming)} editorMax=${advice.dailyTotal} defaultGoal=$goal fromGym=${donor?.category == gym} move=${suggested?.amount}")
    }

    @Test fun bankLearningBeforeAndAfterMovingToNewDevice() = db { a -> db { b ->
        val food = SpendingCategory.FOOD
        val key = requireNotNull(PersonalCategories.keyFor("Cafe Studio"))
        a.setBudget(month, food, 600_000)
        a.insert(Transaction(0, "Test Bank", 50_000, day, food, source="Test Bank", learningKey=key), "manual:testbank")
        transfer(a, b, kind)
        transfer(a, b, WalletSyncStore.BUDGETS)
        assertEquals(a.read().balance.amount, b.read().balance.amount)
        val local = a.read().personal
        val remote = b.read().personal
        assertEquals(1, local.exampleCount)
        record("bank localSamples=${local.exampleCount} otherSamples=${remote.exampleCount} sameTransactions=${a.read().transactions.size==b.read().transactions.size}")
    } }
}
