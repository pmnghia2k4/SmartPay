package com.example.smartpay

import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.example.smartpay.data.*
import com.example.smartpay.notifications.*
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import java.time.LocalDate
import java.util.UUID

@RunWith(AndroidJUnit4::class)
class NotificationInboxTest {
    private val context get() = InstrumentationRegistry.getInstrumentation().targetContext
    private val day = LocalDate.of(2026, 11, 2)
    private fun entries(index: Int, amount: Long = 50_000, reference: Boolean = true, key: String = "event-$index", time: Long = 1000L + index) =
        NotificationIntake.prepare(NotificationEnvelope("bank", key, time, time,
            text = "TK123 -$amount VND" + if (reference) ". Ma GD: FT${index.toString().padStart(10, '0')}" else ""), "Bank")

    private fun withDatabase(test: (WalletDatabase, NotificationInbox) -> Unit) {
        val name = "inbox-test-${UUID.randomUUID()}.db"
        val database = WalletDatabase(context, name)
        try { test(database, NotificationInbox(database)) }
        finally { database.close(); context.deleteDatabase(name) }
    }

    @Test fun maskedDebitWaitsForReadableReceiptInsteadOfBookingTheBalance() = withDatabase { db, inbox ->
        val masked = NotificationEnvelope("bank", "event", 1_000, 1_000,
            text = "TK **1234 ghi nợ *** VND. Số dư tài khoản hiện tại: 1.900.000 VND. Mã GD: FT9123456")
        val readable = masked.copy(text = masked.text.replace("*** VND", "100.000 VND"))
        db.setBalance(db.snapshot("2026-11").balance, 2_000_000L, opening = true)
        inbox.stage(NotificationIntake.prepare(masked, "Bank"))
        assertEquals(0, inbox.processBatch(setOf("bank")))
        val before = db.snapshot("2026-11")
        assertTrue(before.transactions.isEmpty())
        assertTrue(before.provisionalTransactions.isEmpty())
        assertEquals(2_000_000L, before.balance.amount)

        inbox.stage(NotificationIntake.prepare(readable, "Bank"))
        assertEquals(1, inbox.processBatch(setOf("bank")))
        for (event in listOf(masked, readable)) {
            inbox.stage(NotificationIntake.prepare(event, "Bank", recovered = true))
        }
        assertEquals(0, inbox.processBatch(setOf("bank")))
        val after = db.snapshot("2026-11")
        assertEquals(100_000L, after.transactions.single().amount)
        assertEquals(1_900_000L, after.balance.amount)
    }

    @Test fun crossBankReferencesAndReplaysPreserveWalletTotals() = withDatabase { db, inbox ->
        val sources = setOf("test.ps", "test.spaces", "test.fields", "test.vcb")
        fun receive(source: String, key: String, text: String, lines: List<String> = emptyList()) =
            NotificationIntake.prepare(NotificationEnvelope(source, key, 3000L, 3000L, text = text, lines = lines), source)
        val one = receive("test.ps", "a", "PS: -75.000VND | SD khả dụng: 4.000.000VND | Ref: TX000001")
        val another = receive("test.spaces", "b", "TK ***02 -75 000 VND. Ref: TX000001")
        val fields = receive("test.fields", "c", "", listOf("TK: **003", "PS Có: 320.000 VNĐ",
            "Số dư sau GD: 500.000 VNĐ", "Mã GD: TX000001"))
        val separate = listOf("110000", "110001").flatMap { clock ->
            receive("test.vcb", clock, "Số dư TK VCB xxxx004 +25,000 VND lúc 11:00. Ref 654321.051226.$clock.")
        }
        val all = one + another + fields + separate
        assertEquals(5, all.size)
        inbox.stage(all)
        assertEquals(5, inbox.processBatch(sources))
        inbox.stage(all.reversed())
        inbox.stage(receive("test.ps", "new-id", "TK ***01 GD: -75,000 VND. Ref: TX000001"))
        inbox.stage(receive("test.ps", "failure", "GD: -45 000 VND. Giao dịch không thành công"))
        inbox.stage(receive("test.fields", "overdraft", "TK ***003│SD khả dụng: -9 000 000 VND"))
        assertEquals(1, inbox.processBatch(sources))
        val snapshot = db.snapshot("2026-11")
        assertEquals(1, inbox.health().duplicate)
        assertEquals(5, snapshot.transactions.size)
        assertTrue(snapshot.provisionalTransactions.isEmpty())
        assertEquals(150_000L, snapshot.transactions.expenseTotal())
        assertEquals(370_000L, snapshot.transactions.filter { it.isIncome }.sumOf { it.amount })
    }

    @Test fun burstOfOneThousandDistinctPaymentsAndReplayLosesNone() = withDatabase { db, inbox ->
        val burst = (1..1000).flatMap { entries(it) }
        inbox.stage(burst)
        assertEquals(1000, inbox.health().pending)
        assertEquals(1000, db.snapshot("2026-11").provisionalTransactions.size)
        repeat(10) {
            val before = db.snapshot("2026-11")
            assertEquals(50_000_000L, transactionsForTotals(before.transactions, before.provisionalTransactions).expenseTotal())
            assertEquals(100, inbox.processBatch(setOf("bank")))
        }
        assertEquals(1000, db.snapshot("2026-11").transactions.size)
        assertTrue(db.snapshot("2026-11").provisionalTransactions.isEmpty())
        assertEquals(50_000_000L, db.snapshot("2026-11").transactions.expenseTotal())
        inbox.stage(burst.reversed())
        assertEquals(0, inbox.processBatch(setOf("bank")))
        assertEquals(1000, inbox.health().saved)
        assertEquals(1000, inbox.health().received)
    }

    @Test fun interruptedConsumptionRollsBackWalletAndJournalTogetherThenRetries() = withDatabase { db, inbox ->
        inbox.stage(entries(1, 50_000) + entries(2, 70_000))
        db.writableDatabase.execSQL("CREATE TRIGGER fail_import BEFORE INSERT ON transactions WHEN NEW.amount=70000 BEGIN SELECT RAISE(ABORT,'test storage failure'); END")
        assertTrue(runCatching { inbox.processBatch(setOf("bank")) }.isFailure)
        assertTrue(db.snapshot("2026-11").transactions.isEmpty())
        assertEquals(120_000L, db.snapshot("2026-11").provisionalTransactions.sumOf { it.amount })
        assertEquals(2, inbox.health().pending)
        db.writableDatabase.execSQL("DROP TRIGGER fail_import")
        assertEquals(2, inbox.processBatch(setOf("bank")))
        assertEquals(2, inbox.health().saved)
        assertEquals(120_000L, db.snapshot("2026-11").transactions.expenseTotal())
    }

    @Test fun restartBetweenCaptureAndConsumptionKeepsEveryPendingRow() {
        val name = "restart-test-${UUID.randomUUID()}.db"
        var db = WalletDatabase(context, name)
        try {
            NotificationInbox(db).stage((1..50).flatMap { entries(it) })
            db.close()
            db = WalletDatabase(context, name)
            val restored = NotificationInbox(db)
            assertEquals(50, restored.health().pending)
            assertEquals(50, db.snapshot("2026-11").provisionalTransactions.size)
            restored.processBatch(setOf("bank"))
            assertEquals(50, db.snapshot("2026-11").transactions.size)
            assertEquals(0, restored.health().pending)
        } finally { db.close(); context.deleteDatabase(name) }
    }

    @Test fun groupAndChildWithSameReferenceCountMoneyOnlyOnce() = withDatabase { db, inbox ->
        val child = entries(1)
        val group = NotificationIntake.prepare(NotificationEnvelope("bank", "group", 2000, 2000,
            lines = listOf("TK123 -50000 VND. Ma GD: FT0000000001"), isGroupSummary = true), "Bank", recovered = true)
        inbox.stage(child + group)
        assertEquals(50_000L, db.snapshot("2026-11").provisionalTransactions.sumOf { it.amount })
        inbox.processBatch(setOf("bank"))
        assertTrue(db.snapshot("2026-11").provisionalTransactions.isEmpty())
        assertEquals(1, db.snapshot("2026-11").transactions.size)
        assertEquals(1, inbox.health().duplicate)
    }

    @Test fun sameAmountWithReusedIdIsReviewableAndManualResolutionIsIdempotent() = withDatabase { db, inbox ->
        val first = entries(1, reference = false, key = "reused")
        val second = entries(2, reference = false, key = "reused")
        inbox.stage(first + second)
        inbox.processBatch(setOf("bank"))
        assertEquals(1, inbox.health().saved)
        assertEquals(1, inbox.health().review)
        val before = db.snapshot("2026-11")
        assertEquals(100_000L, transactionsForTotals(before.transactions, before.provisionalTransactions).expenseTotal())
        inbox.resolve(second.single().id, 50_000, false, SpendingCategory.FOOD, day)
        inbox.resolve(second.single().id, 50_000, false, SpendingCategory.FOOD, day)
        assertEquals(2, db.snapshot("2026-11").transactions.size)
        assertEquals(0, inbox.health().review)
        val after = db.snapshot("2026-11")
        assertTrue(after.provisionalTransactions.isEmpty())
        assertEquals(100_000L, transactionsForTotals(after.transactions, after.provisionalTransactions).expenseTotal())
        inbox.stage(first + second)
        assertEquals(2, inbox.health().saved)
    }

    @Test fun deselectedSourcesWaitAndDismissedTransactionsDoNotReturn() = withDatabase { db, inbox ->
        inbox.stage(entries(1))
        assertEquals(0, inbox.processBatch(setOf("another.bank")))
        assertEquals(1, inbox.health().pending)
        inbox.processBatch(setOf("bank"))
        db.deleteTransaction(db.snapshot("2026-11").transactions.single().id)
        inbox.stage(entries(1, key = "reposted", time = 2000))
        assertTrue(db.snapshot("2026-11").provisionalTransactions.isEmpty())
        inbox.processBatch(setOf("bank"))
        assertTrue(db.snapshot("2026-11").transactions.isEmpty())
        assertEquals(1, inbox.health().ignored)
    }

    @Test fun ignoredReviewRemainsIgnoredAfterRecovery() = withDatabase { _, inbox ->
        val entry = NotificationIntake.prepare(NotificationEnvelope("bank", "group", 1000, 1000,
            lines = listOf("TK123 -50.000 VND"), isGroupSummary = true), "Bank").single()
        inbox.stage(listOf(entry))
        inbox.dismiss(entry.id)
        inbox.stage(listOf(entry.copy(recovered = true)))
        assertEquals(0, inbox.health().review)
        assertEquals(1, inbox.health().ignored)
    }

    @Test fun changingAmountOnSameBankReferenceRequiresReview() = withDatabase { db, inbox ->
        inbox.stage(entries(1, 50_000) + entries(1, 70_000, key = "updated", time = 2000))
        inbox.processBatch(setOf("bank"))
        assertEquals(1, inbox.health().saved)
        assertEquals(1, inbox.health().review)
        assertEquals(50_000L, db.snapshot("2026-11").transactions.expenseTotal())
        assertTrue(db.snapshot("2026-11").provisionalTransactions.isEmpty())
    }

    @Test fun cardAndAccountReceiptAreCountedOnceUntilUserConfirmsTwoPurchases() = withDatabase { db, inbox ->
        val card = NotificationIntake.prepare(NotificationEnvelope("bank", "card", 1_000, 1_000,
            title = "Giao dịch thẻ Visa", text = "Đã thanh toán 125.000 VND. RRN: 123456789012"), "Bank").single()
        val debit = entries(3, amount = 125_000, time = 30_000).single()
        inbox.stage(listOf(debit, card))
        fun total() = db.snapshot("2026-11").let { transactionsForTotals(it.transactions, it.provisionalTransactions).expenseTotal() }
        assertEquals(125_000L, total())
        inbox.processBatch(setOf("bank"))
        assertEquals(125_000L, total())
        val suspect = inbox.health().attention.single()
        assertEquals(125_000L, suspect.bookedAmount)
        assertEquals(125_000L, inbox.health().recentSaved.single().bookedAmount)
        inbox.stage(listOf(card, debit))
        inbox.resolve(suspect.id, 125_000, false, SpendingCategory.FOOD, day)
        inbox.resolve(suspect.id, 125_000, false, SpendingCategory.FOOD, day)
        assertEquals(250_000L, total())
    }

    @Test fun foreignReceiptUsesTheActualBookedVndWithMatchingReference() = withDatabase { db, inbox ->
        fun notice(key: String, text: String) = NotificationIntake.prepare(
            NotificationEnvelope("bank", key, 2_000, 2_000, text = text), "Bank").single()
        val foreign = notice("fx", "Visa card purchase -5 USD. RRN: 123456789012")
        val debit = notice("balance", "TK123 -127.500 VND. Mã tham chiếu: 123456789012")
        inbox.stage(listOf(foreign))
        assertEquals(0, inbox.health().review)
        assertTrue(inbox.health().attention.isEmpty())
        inbox.resolve(foreign.id, 5, false, SpendingCategory.FOOD, day)
        assertTrue(db.snapshot("2026-11").transactions.isEmpty())
        inbox.stage(listOf(debit))
        inbox.processBatch(setOf("bank"))
        val review = inbox.health().attention.single()
        assertNull(review.amount)
        assertEquals(127_500L, review.bookedAmount)
        inbox.resolve(review.id, 127_500, false, SpendingCategory.FOOD, day)
        assertEquals(127_500L, db.snapshot("2026-11").transactions.expenseTotal())
        assertEquals(1, inbox.health().duplicate)
    }

    @Test fun savedHistoryReadsCorrectedAmountFromOlderWallets() = withDatabase { db, inbox ->
        val original = entries(1, reference = false).single().copy(state = ImportState.REVIEW)
        inbox.stage(listOf(original))
        inbox.resolve(original.id, 37_500, true, null, day)
        db.writableDatabase.execSQL("UPDATE notification_inbox SET amount=NULL,income=0 WHERE id=?", arrayOf(original.id))
        val saved = inbox.health().recentSaved.single()
        assertEquals(37_500L, saved.bookedAmount)
        assertTrue(saved.bookedIncome)
    }

    @Test fun sameCardRrnAcrossSeparateDebitReferencesSurvivesARescan() = withDatabase { db, inbox ->
        fun payment(key: String, time: Long, message: String) = NotificationIntake.prepare(
            NotificationEnvelope("bank", key, time, time, text = message), "Bank").single()
        val first = payment("card", 1_000, "Visa -85.000 VND. Mã GD: CARD1234. RRN: 123456789012")
        val posted = payment("account", 90_000_000, "TK123 -85.000 VND. Mã GD: BANK1234. RRN: 123456789012")
        inbox.stage(listOf(first, posted))
        assertEquals(85_000L, db.snapshot("2026-11").provisionalTransactions.sumOf { it.amount })
        inbox.processBatch(setOf("bank"))
        inbox.stage(listOf(first, posted))
        assertEquals(1, inbox.health().duplicate)
        assertEquals(85_000L, db.snapshot("2026-11").transactions.expenseTotal())
    }

    @Test fun reviewCorrectionReplacesProvisionalAmountAndIgnoringRemovesIt() = withDatabase { db, inbox ->
        val time = day.atStartOfDay(java.time.ZoneId.systemDefault()).toInstant().toEpochMilli()
        val group = NotificationIntake.prepare(NotificationEnvelope("bank", "group", time, time,
            lines = listOf("TK123 -50000 VND", "TK123 -70000 VND"), isGroupSummary = true), "Bank")
        val unreadable = NotificationIntake.prepare(NotificationEnvelope("bank", "masked", time, time), "Bank")
        inbox.stage(group + unreadable)
        fun totals(): List<Transaction> = db.snapshot("2026-11").let { transactionsForTotals(it.transactions, it.provisionalTransactions).inMonth(day) }
        assertEquals(120_000L, totals().expenseTotal())
        assertEquals(2, db.snapshot("2026-11").provisionalTransactions.size)
        inbox.resolve(group.first().id, 200_000, true, null, day)
        inbox.resolve(group.first().id, 200_000, true, null, day)
        assertEquals(70_000L, totals().expenseTotal())
        assertEquals(200_000L, totals().incomeTotal())
        inbox.dismiss(group.last().id)
        inbox.stage(group)
        assertEquals(0L, totals().expenseTotal())
        assertEquals(200_000L, totals().incomeTotal())
        assertTrue(db.snapshot("2026-11").provisionalTransactions.isEmpty())
        assertEquals(0, inbox.health().review)
        assertTrue(inbox.health().attention.isEmpty())
    }

    @Test fun versionFourCleanupKeepsWalletAndFiltersBeforeTheReviewPageLimit() {
        val name = "amount-review-${UUID.randomUUID()}.db"
        val valid = entries(1, reference = false).single().copy(state = ImportState.REVIEW)
        val oldEmpty = valid.copy(id = "old-empty", amount = null, dedupeKey = null)
        try {
            WalletDatabase(context, name).use { wallet ->
                val inbox = NotificationInbox(wallet)
                inbox.stage(listOf(oldEmpty, valid))
                inbox.stage((1..110).map { oldEmpty.copy(id = "waiting-$it", referenceKey = "ref-$it", postTime = 20_000L + it) })
                wallet.insert(Transaction(0, "Đã ghi", 80_000, day, SpendingCategory.FOOD))
                wallet.setBudget("2026-11", SpendingCategory.FOOD, 200_000)
                // Version four used the same tables without a filtered history view.
                wallet.writableDatabase.execSQL("DROP VIEW notification_history")
                wallet.writableDatabase.version = 4
            }
            WalletDatabase(context, name).use { wallet ->
                val inbox = NotificationInbox(wallet)
                assertNull(inbox.entry(oldEmpty.id))
                val health = inbox.health()
                assertEquals(1, health.review)
                assertEquals(valid.id, health.attention.single().id)
                val snapshot = wallet.snapshot("2026-11")
                assertEquals(80_000L, snapshot.transactions.single().amount)
                assertEquals(200_000L, snapshot.budgets[SpendingCategory.FOOD])
            }
        } finally { context.deleteDatabase(name) }
    }

    @Test fun upgradingVersionOnePreservesTransactionsBudgetsAndDismissedKeys() {
        val name = "migration-test-${UUID.randomUUID()}.db"
        val old = object : SQLiteOpenHelper(context, name, null, 1) {
            override fun onCreate(db: SQLiteDatabase) {
                db.execSQL("CREATE TABLE transactions (id INTEGER PRIMARY KEY AUTOINCREMENT,title TEXT NOT NULL,amount INTEGER NOT NULL,date TEXT NOT NULL,category TEXT,income INTEGER NOT NULL,review INTEGER NOT NULL,source TEXT NOT NULL,dedupe_key TEXT UNIQUE)")
                db.execSQL("CREATE TABLE budgets (month TEXT NOT NULL,category TEXT NOT NULL,amount INTEGER NOT NULL,PRIMARY KEY(month,category))")
                db.execSQL("CREATE TABLE dismissed_events (dedupe_key TEXT PRIMARY KEY)")
            }
            override fun onUpgrade(db: SQLiteDatabase, oldVersion: Int, newVersion: Int) = Unit
        }
        try {
            old.writableDatabase.execSQL("INSERT INTO transactions(title,amount,date,category,income,review,source) VALUES('Existing',100000,'2026-11-02','FOOD',0,0,'Manual')")
            old.writableDatabase.execSQL("INSERT INTO budgets VALUES('2026-11','FOOD',1000000)")
            old.writableDatabase.execSQL("INSERT INTO dismissed_events VALUES('already-deleted')")
            old.close()
            WalletDatabase(context, name).use { db ->
                assertEquals(1, db.snapshot("2026-11").transactions.size)
                assertEquals(1_000_000L, db.snapshot("2026-11").budgets[SpendingCategory.FOOD])
                assertTrue(db.wasDismissed("already-deleted"))
                assertEquals(0, NotificationInbox(db).health().received)
            }
        } finally { old.close(); context.deleteDatabase(name) }
    }
}
