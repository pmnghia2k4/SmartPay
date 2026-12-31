package com.example.smartpay

import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.example.smartpay.data.*
import com.example.smartpay.notifications.NotificationEnvelope
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import java.util.UUID

@RunWith(AndroidJUnit4::class)
class PersonalizationDeviceTest {
    @Test fun reviewSurvivesEditsAndSyncAndOnlyTheConfirmedCorrectionIsLearned() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val day = java.time.LocalDate.now()
        val month = java.time.YearMonth.from(day).toString()
        val first = "learning-first-${UUID.randomUUID()}.db"
        val second = "learning-second-${UUID.randomUUID()}.db"
        val study = requireNotNull(SpendingCategory.custom("Học tập"))
        val personal = requireNotNull(SpendingCategory.custom("Học nghề"))
        val budgets = listOf(study, personal, SpendingCategory.FOOD)
        val title = "Khóa học pha cà phê"
        val guess = ExpenseClassifier.suggest(title, budgets = budgets)
        assertEquals(study, guess)
        try {
            WalletDatabase(context, first).use { sender ->
                WalletDatabase(context, second).use { receiver ->
                    val source = WalletSyncStore(sender)
                    val target = WalletSyncStore(receiver)
                    fun sync() {
                        val kind = WalletSyncStore.TRANSACTIONS
                        val rows = source.pending(kind, "qa")
                        target.receive(kind, rows, "qa")
                        source.acknowledge(kind, rows)
                    }
                    budgets.forEach { sender.setBudget(month, it, 100000L) }
                    val draft = TransactionDraft("initial", title, 27000, day, guess, false,
                        categoryChoice = CategoryChoice.SUGGESTION)
                    sender.saveDraft(draft)
                    val row = sender.snapshot(month).transactions.single()
                    assertTrue(row.needsReview)
                    sender.saveDraft(draft.copy(amount = 35000, categoryChoice = CategoryChoice.RETAINED), row)
                    sync()
                    for (db in listOf(sender, receiver)) {
                        val wallet = db.snapshot(month)
                        assertTrue(wallet.transactions.single().needsReview)
                        assertEquals(35000L, wallet.transactions.expenseTotal())
                        assertEquals(0, wallet.personal.exampleCount)
                    }
                    assertTrue(sender.confirmCategory(row.id, personal))
                    sync()
                    for (db in listOf(sender, receiver)) {
                        val wallet = db.snapshot(month)
                        assertEquals(35000L, wallet.transactions.expenseTotal())
                        assertEquals(PersonalMatch(personal, 1), wallet.personal.suggest(title, budgets))
                    }
                    sender.deleteTransaction(row.id)
                    sync()
                    assertEquals(0, receiver.snapshot(month).personal.exampleCount)
                }
            }
        } finally {
            context.deleteDatabase(first)
            context.deleteDatabase(second)
        }
    }

    @Test fun customBudgetFromBankNotificationWaitsForConfirmation() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val name = "custom-ai-${UUID.randomUUID()}"
        val category = requireNotNull(SpendingCategory.custom("Sức khỏe"))
        val repo = WalletRepository(context, "$name.db", name) { }
        try {
            repo.selectPackage("test.bank", true)
            repo.setImportEnabled(true)
            repo.setBudget(category, 200_000L)
            repo.awaitIdle()
            val time = System.currentTimeMillis() + 100
            repo.capture(NotificationEnvelope("test.bank", "custom1", time, time,
                text = "TK123 -45000 VND. ND: Kham rang nha khoa; Ma GD: FT111222"))
            repo.awaitIdle()
            repo.processPendingBlocking()
            repo.refresh()
            repo.awaitIdle()
            val saved = repo.wallet.value.transactions.single()
            assertEquals(category, saved.category)
            assertTrue(saved.requiresReview)
            assertEquals(0, repo.wallet.value.personal.exampleCount)
            repo.confirmCategory(saved.id, category)
            repo.awaitIdle()
            assertEquals(1, repo.wallet.value.personal.exampleCount)
        } finally {
            repo.close()
            context.deleteDatabase("$name.db")
            context.deleteSharedPreferences(name)
        }
    }

    @Test fun packagedModelSuggestsEachBudgetOnDeviceWithoutUsingMerchantRules() {
        val examples = listOf(
            "Bún riêu cua" to SpendingCategory.FOOD,
            "phí giữ xe máy" to SpendingCategory.TRANSPORT,
            "áo thun thể thao" to SpendingCategory.SHOPPING,
            "cước internet cáp quang" to SpendingCategory.HOUSING,
            "Chuyển khoản" to null,
            "Tiền điện thoại" to null
        )
        val now = System.currentTimeMillis()
        val month = java.time.YearMonth.now().toString()
        val wallet = WalletSnapshot(budgetHistory = mapOf(month to SpendingCategory.entries.associateWith { 200_000L }))
        examples.forEachIndexed { index, (memo, expected) ->
            assertNull(memo, ExpenseClassifier.suggest(memo, useModel = false))
            val notice = NotificationEnvelope("test.bank", "model-$index", now, now,
                text = "TK **413 -42.000 VND. ND: VIETQR CK $memo; Ma GD: FT881122$index; SD: 580.000 VND")
            val entry = com.example.smartpay.notifications.NotificationIntake.prepare(notice, "Bank").single()
            assertEquals(42_000L, entry.amount)
            assertEquals(memo, expected, wallet.personalize(entry).category)
            assertNull(WalletSnapshot().personalize(entry).category)
        }
    }

    @Test fun versionFivePreservesOldWalletAndDoesNotTrainOnGenericBankTitles() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val name = "learning-v5-${UUID.randomUUID()}.db"
        try {
            context.openOrCreateDatabase(name, 0, null).use { db ->
                db.execSQL("""CREATE TABLE transactions (id INTEGER PRIMARY KEY, title TEXT, amount INTEGER,
                    date TEXT, category TEXT, income INTEGER, review INTEGER, source TEXT, dedupe_key TEXT UNIQUE)""")
                db.execSQL("CREATE TABLE budgets (month TEXT, category TEXT, amount INTEGER, PRIMARY KEY(month,category))")
                db.execSQL("CREATE TABLE dismissed_events (dedupe_key TEXT PRIMARY KEY)")
                db.execSQL("""CREATE TABLE notification_inbox (id TEXT PRIMARY KEY, receipt_id TEXT, package_name TEXT,
                    source TEXT, posted_at INTEGER, notification_key TEXT, fingerprint TEXT, dedupe_key TEXT, has_reference INTEGER,
                    amount INTEGER, income INTEGER, category TEXT, state TEXT, reason TEXT, recovered INTEGER, reference_key TEXT,
                    card_notice INTEGER, related_entry TEXT)""")
                db.execSQL("""CREATE VIEW notification_history AS SELECT n.*, t.id AS booked_id,
                    t.amount AS booked_amount,t.income AS booked_income FROM notification_inbox n
                    LEFT JOIN transactions t ON n.dedupe_key=t.dedupe_key WHERE n.amount IS NOT NULL""")
                db.execSQL("""INSERT INTO transactions VALUES
                    (1,'Chi tiền · Bank',50000,'2026-12-01','FOOD',0,0,'Bank','abc'),
                    (2,'Ăn trưa ở trường',30000,'2026-12-02','FOOD',0,0,'Nhập tay','local:def')""")
                db.execSQL("INSERT INTO budgets VALUES('2026-12','FOOD',500000)")
                db.execSQL("""INSERT INTO notification_inbox VALUES('1','receipt','test.bank','Bank',1,
                    'key','fp','abc',1,50000,0,'FOOD','SAVED','ok',0,NULL,0,NULL)""")
                WalletSyncStore.install(db)
                db.execSQL("UPDATE sync_records SET dirty=0")
                db.version = 5
            }
            WalletDatabase(context, name).use { wallet ->
                val snapshot = wallet.snapshot("2026-12")
                assertEquals(80_000L, snapshot.transactions.expenseTotal())
                assertEquals(500_000L, snapshot.budgets[SpendingCategory.FOOD])
                assertEquals(1, snapshot.personal.exampleCount)
                assertNull(snapshot.personal.suggest("Chi tiền Bank", SpendingCategory.entries))
                assertEquals(SpendingCategory.FOOD, snapshot.personal.suggest("An trua o truong", SpendingCategory.entries)?.category)
                assertNull(NotificationInbox(wallet).health().recentSaved.single().learningKey)
                assertFalse(WalletSyncStore(wallet).dirty())
            }
        } finally {
            context.deleteDatabase(name)
        }
    }

    @Test fun bankLearnsOnlyConfirmedChoicesLocallyAndForgetsDeletedExamples() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val name = "learning-${UUID.randomUUID()}"
        val start = System.currentTimeMillis() + 1000
        fun open() = WalletRepository(context, "$name.db", name) { }
        var repo = open()
        fun capture(n: Int) {
            val time = start + n
            repo.capture(NotificationEnvelope("test.bank", "event-$n", time, time,
                text = "TK123 -${50000 + n} VND. ND: Ca phe Ven Ho $n; SD: 200,000 VND. Ma GD: FT77788$n"))
            repo.awaitIdle()
        }
        fun saved(n: Int): Transaction {
            repo.processPendingBlocking()
            repo.refresh()
            repo.awaitIdle()
            return repo.wallet.value.transactions.single { it.amount == 50000L + n }
        }
        try {
            repo.selectPackage("test.bank", true)
            repo.setImportEnabled(true)
            repo.setBudget(SpendingCategory.TRANSPORT, 200_000L)
            capture(1)
            val first = saved(1)
            assertNull(first.category)
            val hash = requireNotNull(first.learningKey)
            assertTrue(first.needsReview)
            assertEquals(0, first.personalMatches)
            assertEquals(0, repo.wallet.value.personal.exampleCount)
            repo.confirmCategory(first.id, SpendingCategory.TRANSPORT)
            repo.awaitIdle()
            assertEquals(1, repo.wallet.value.personal.exampleCount)
            repo.close()
            repo = open()
            repo.awaitIdle()
            capture(2)
            // Recreate the repository while the personalized entry is still in the queue.
            repo.close()
            repo = open()
            repo.awaitIdle()
            val second = saved(2)
            assertEquals(hash, second.learningKey)
            assertEquals(SpendingCategory.TRANSPORT, second.category)
            assertEquals(1, second.personalMatches)
            assertTrue(second.needsReview)
            assertFalse(second.title.contains("Ven Ho"))
            WalletDatabase(context, "$name.db").use { database ->
                val rows = WalletSyncStore(database).pending(WalletSyncStore.TRANSACTIONS, "test")
                assertEquals(2, rows.length())
                assertFalse(rows.toString().contains(hash))
                assertFalse(rows.toString().contains("Ven Ho"))
                assertFalse(rows.toString().contains("personal_matches"))
            }
            repo.deleteTransaction(first.id)
            repo.awaitIdle()
            assertEquals(0, repo.wallet.value.personal.exampleCount)
            capture(3)
            assertEquals(0, saved(3).personalMatches)
        } finally {
            repo.close()
            context.deleteDatabase("$name.db")
            context.deleteSharedPreferences(name)
        }
    }
}
