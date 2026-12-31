package com.example.smartpay

import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.example.smartpay.data.*
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import java.time.LocalDate
import java.util.UUID

@RunWith(AndroidJUnit4::class)
class WalletDatabaseTest {
    @Test fun expenseStaysInTotalsUntilItCanBeAssignedToAFundedBudget() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val name = "budget-source-${UUID.randomUUID()}"
        val date = LocalDate.now()
        val month = java.time.YearMonth.from(date)
        val trip = requireNotNull(SpendingCategory.custom("Đi biển"))
        try {
            WalletRepository(context, "$name.db", name) {}.use { repo ->
                repo.saveTransactionBlocking(TransactionDraft("manual-test", "Tiền vé", 60_000, date, null, false))
                repo.addMissingTransaction(30_000, false, null, date)
                repo.awaitIdle()
                assertEquals(2, repo.wallet.value.transactions.size)
                assertTrue(repo.wallet.value.transactions.all { it.needsReview && it.category == null })
            }
            WalletDatabase(context, "$name.db").use { db ->
                val id = db.snapshot(month.toString()).transactions.first().id
                db.setBudget(month.minusMonths(1).toString(), trip, 300_000L)
                assertFalse(db.confirmCategory(id, trip))
                db.setBudget(month.toString(), trip, 0L)
                assertFalse(db.confirmCategory(id, trip))
                db.setBudget(month.toString(), SpendingCategory.OTHER, 300_000L)
                assertFalse(db.confirmCategory(id, SpendingCategory.OTHER))
                assertTrue(db.snapshot(month.toString()).transactions.all { it.needsReview })
                db.setBudget(month.toString(), trip, 300_000L)
                assertTrue(db.confirmCategory(id, trip))
                val rows = db.snapshot(month.toString()).transactions
                assertEquals(90_000L, rows.expenseTotal())
                assertEquals(1, rows.count { it.needsReview })
                assertEquals(trip, rows.single { it.id == id }.category)
            }
        } finally {
            context.deleteDatabase("$name.db")
            context.deleteSharedPreferences(name)
        }
    }

    @Test fun storageSurvivesReopenAndRejectsDuplicateEvents() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val name = "wallet-test-${UUID.randomUUID()}.db"
        var database = WalletDatabase(context, name)
        try {
            assertTrue(database.snapshot("2026-10").transactions.isEmpty())
            val transaction = Transaction(0, "Chi tiền", 90_000, LocalDate.of(2026, 10, 28), needsReview = true)
            assertTrue(database.insert(transaction, "event-key"))
            assertFalse(database.insert(transaction, "event-key"))
            database.setBudget("2026-10", SpendingCategory.FOOD, 100_000)
            database.close()
            database = WalletDatabase(context, name)
            val snapshot = database.snapshot("2026-10")
            assertEquals(1, snapshot.transactions.size)
            assertEquals(100_000L, snapshot.budgets[SpendingCategory.FOOD])
            assertTrue(database.snapshot("2026-11").budgets.isEmpty())
            val id = snapshot.transactions.single().id
            database.confirmCategory(id, SpendingCategory.FOOD)
            assertFalse(database.snapshot("2026-10").transactions.single().needsReview)
            database.deleteTransaction(id)
            assertTrue(database.wasDismissed("event-key"))
            assertTrue(database.snapshot("2026-10").transactions.isEmpty())
        } finally {
            database.close()
            context.deleteDatabase(name)
        }
    }
}
