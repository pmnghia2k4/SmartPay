package com.example.smartpay

import androidx.test.platform.app.InstrumentationRegistry
import com.example.smartpay.data.*
import org.junit.Assert.*
import org.junit.Test
import java.time.LocalDate
import java.time.YearMonth
import java.util.UUID

class SpendingLoopStorageTest {
    @Test fun historicalPlanRequiresPendingRowsAndCannotOverwriteAnotherPlan() {
        val app = InstrumentationRegistry.getInstrumentation().targetContext
        val key = "history-plan-${UUID.randomUUID()}"
        val past = YearMonth.now().minusMonths(2)
        val plan = SpendingCategory.budgetCategories().associateWith { if (it == SpendingCategory.FOOD) 300_000L else 0L }
        try {
            WalletRepository(app, "$key.db", key).use { repo ->
                assertTrue(runCatching { repo.saveBudgetPlanBlocking(past, plan) }.isFailure)
                repo.saveTransactionBlocking(TransactionDraft("late", "Bữa sáng", 30_000, past.atDay(5), null, false))
                assertTrue(runCatching { repo.saveBudgetPlanBlocking(past, plan.mapValues { 0L }) }.isFailure)
                repo.saveBudgetPlanBlocking(past, plan)
                assertTrue(runCatching { repo.saveBudgetPlanBlocking(past, plan.mapValues { 50_000L }) }.isFailure)
                assertTrue(runCatching { repo.saveBudgetPlanBlocking(YearMonth.now().plusMonths(2), plan) }.isFailure)
                assertEquals(plan, repo.wallet.value.budgetHistory[past.toString()])
                assertEquals(30_000L, repo.wallet.value.transactions.expenseTotal())
            }
        } finally {
            app.deleteDatabase("$key.db")
            app.deleteSharedPreferences(key)
        }
    }

    private val context get() = InstrumentationRegistry.getInstrumentation().targetContext

    @Test fun budgetTransferIsAtomicAndRejectsExpiredChangedOrRepeatedPreviews() {
        val name = "transfer-${UUID.randomUUID()}.db"
        val day = LocalDate.now()
        val month = YearMonth.from(day)
        val food = SpendingCategory.FOOD
        val custom = SpendingCategory.custom("Đi chơi")!!
        try {
            WalletDatabase(context, name).use { db ->
                db.setBudget(month.toString(), food, 100_000)
                db.setBudget(month.toString(), custom, 500_000)
                db.insert(Transaction(0, "Ăn trưa", 100_000, day, food))
                fun preview(): BudgetTransfer {
                    val wallet = db.snapshot(month.toString())
                    return BudgetAdvice(day, summarizeMonth(wallet.transactions, month, wallet.budgets)).proposal(food, custom, 10_000)!!
                }
                val first = preview()
                assertTrue(runCatching { db.applyBudgetTransfer(first.copy(date = day.minusDays(1))) }.exceptionOrNull() is StaleBudgetAdvice)
                db.insert(Transaction(0, "Vé", 25_000, day, custom))
                assertTrue(runCatching { db.applyBudgetTransfer(first) }.exceptionOrNull() is StaleBudgetAdvice)
                val accepted = preview()
                val before = db.snapshot(month.toString())
                val sync = WalletSyncStore(db)
                val kind = WalletSyncStore.BUDGETS
                sync.acknowledge(kind, sync.pending(kind, "test"))
                db.writableDatabase.execSQL("CREATE TRIGGER reject_target BEFORE UPDATE ON budgets WHEN NEW.category='FOOD' BEGIN SELECT RAISE(ABORT, 'test failure'); END")
                assertTrue(runCatching { db.applyBudgetTransfer(accepted) }.isFailure)
                assertEquals(before, db.snapshot(month.toString()))
                assertEquals(0, sync.pending(kind, "test").length())
                db.writableDatabase.execSQL("DROP TRIGGER reject_target")
                db.applyBudgetTransfer(accepted)
                assertTrue(runCatching { db.applyBudgetTransfer(accepted) }.exceptionOrNull() is StaleBudgetAdvice)
                val after = db.snapshot(month.toString())
                assertEquals(100_000L + accepted.amount, after.budgets[food])
                assertEquals(500_000L - accepted.amount, after.budgets[custom])
                assertEquals(before.transactions, after.transactions)
                val pending = sync.pending(kind, "test")
                assertEquals(2, pending.length())
                val toUpload = (0 until pending.length()).associate {
                    val row = pending.getJSONObject(it)
                    row.getString("record_key").substringAfter('/') to row.getLong("amount")
                }
                assertEquals(after.budgets.mapKeys { it.key.name }, toUpload)
            }
            WalletDatabase(context, name).use { assertEquals(600_000L, it.snapshot(month.toString()).budgets.values.sum()) }
        } finally { context.deleteDatabase(name) }
    }

    @Test fun manualIncomeIsIdempotentAndVisibleInItsOwnMonthAfterReopen() {
        val name = "loop-${UUID.randomUUID()}"
        var repo = WalletRepository(context, "$name.db", name) {}
        try {
            val date = LocalDate.now().minusMonths(1)
            val draft = TransactionDraft(UUID.randomUUID().toString(), "Thu nhập", 4_000_000, date, null, true)
            repo.saveTransactionBlocking(draft)
            repo.saveTransactionBlocking(draft)
            assertEquals(1, repo.wallet.value.transactions.size)
            assertEquals(4_000_000L, summarizeMonth(repo.wallet.value.transactions, YearMonth.from(date), emptyMap()).income)
            repo.close()
            repo = WalletRepository(context, "$name.db", name) {}
            repo.awaitIdle()
            assertEquals(1, repo.wallet.value.transactions.size)
            assertEquals(date, repo.wallet.value.transactions.single().date)
        } finally { repo.close(); context.deleteDatabase("$name.db"); context.deleteSharedPreferences(name) }
    }

    @Test fun nextMonthPlanDoesNotOverwriteCurrentMonthAndSurvivesReopen() {
        val name = "plan-${UUID.randomUUID()}.db"
        var db = WalletDatabase(context, name)
        val current = YearMonth.now()
        try {
            db.setBudget(current.toString(), SpendingCategory.FOOD, 1_000_000)
            val next = budgetPlanDefaults(emptyMap(), mapOf(SpendingCategory.FOOD to 800_000L))
            db.setBudgetPlan(current.plusMonths(1).toString(), next)
            db.close(); db = WalletDatabase(context, name)
            assertEquals(1_000_000L, db.snapshot(current.toString()).budgets[SpendingCategory.FOOD])
            assertEquals(800_000L, db.snapshot(current.plusMonths(1).toString()).budgets[SpendingCategory.FOOD])
            assertEquals(next, db.snapshot(current.toString()).budgetHistory[current.plusMonths(1).toString()])
        } finally { db.close(); context.deleteDatabase(name) }
    }

    @Test fun failedBudgetPlanRollsBackAllCategories() {
        val name = "plan-rollback-${UUID.randomUUID()}.db"
        val db = WalletDatabase(context, name)
        try {
            val month = YearMonth.now().toString()
            db.setBudget(month, SpendingCategory.FOOD, 1_000_000)
            val before = db.snapshot(month)
            db.writableDatabase.execSQL("CREATE TRIGGER fail_plan BEFORE INSERT ON budgets WHEN NEW.category='TRANSPORT' BEGIN SELECT RAISE(ABORT,'test failure'); END")
            assertTrue(runCatching { db.setBudgetPlan(month, SpendingCategory.budgetCategories().associateWith { 800_000L }) }.isFailure)
            assertEquals(before, db.snapshot(month))
        } finally { db.close(); context.deleteDatabase(name) }
    }
}
