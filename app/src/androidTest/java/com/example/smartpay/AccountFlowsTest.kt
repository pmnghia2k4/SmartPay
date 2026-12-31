package com.example.smartpay

import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.test.platform.app.InstrumentationRegistry
import com.example.smartpay.cloud.REGISTRATION_TERMS_VERSION
import com.example.smartpay.data.*
import com.example.smartpay.ui.AccountFormState
import com.example.smartpay.ui.AccountScreen
import com.example.smartpay.ui.theme.SmartPayTheme
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import java.time.LocalDate
import java.util.UUID

class AccountFlowsTest {
    @get:Rule val compose = createComposeRule()

    private val agreement get() = compose.onNodeWithText("Tôi đã đọc và đồng ý với Điều khoản sử dụng SmartPay.")

    private fun scrollToEndOfTerms() {
        compose.onNodeWithText("Quản trị viên có thể tạm khóa tài khoản vi phạm.", substring = true)
            .performScrollTo().assertIsDisplayed()
        compose.onNodeWithText("Bạn đã xem hết điều khoản.").assertIsDisplayed()
    }

    @Test fun consentRequiresTheEndOfTermsAndResetsForAnotherEmail() {
        compose.setContent { SmartPayTheme { AccountScreen(AccountFormState(),
            { _, _, _, _ -> fail("Unexpected registration") }, {}, {}) } }
        compose.onNodeWithText("Chưa có tài khoản? Đăng ký").performClick()
        compose.onNodeWithText("Email").performTextInput("reader@example.test")
        agreement.performScrollTo().assertIsOff().assertIsNotEnabled()
        compose.onNodeWithText("Xem điều khoản sử dụng").performScrollTo().performClick()
        compose.onNodeWithText("Cuộn đến cuối để mở ô đồng ý.").assertIsDisplayed()
        compose.onNodeWithText("Thông báo ngân hàng").performScrollTo()
        compose.onNodeWithText("Đóng").performClick()
        agreement.performScrollTo().assertIsOff().assertIsNotEnabled()
        compose.onNodeWithText("Đăng ký").performScrollTo().assertIsNotEnabled()

        compose.onNodeWithText("Xem điều khoản sử dụng").performScrollTo().performClick()
        scrollToEndOfTerms()
        compose.onNodeWithText("Sử dụng tài khoản").performScrollTo()
        compose.onNodeWithText("Đóng").performClick()
        agreement.performScrollTo().assertIsEnabled().assertIsOff()
        compose.onNodeWithText("Đăng ký").performScrollTo().assertIsNotEnabled()
        agreement.performScrollTo().performClick()
        compose.onNodeWithText("Đăng ký").performScrollTo().assertIsEnabled()
        compose.onNodeWithText("Email").performScrollTo().performTextReplacement("other@example.test")
        agreement.performScrollTo().assertIsOff().assertIsNotEnabled()
        compose.onNodeWithText("Đăng ký").performScrollTo().assertIsNotEnabled()
    }

    @Test fun loginAndRegisterValidateAndRouteToTheRightAction() {
        val submitted = mutableListOf<Pair<Boolean, String?>>()
        compose.setContent { SmartPayTheme { AccountScreen(AccountFormState(),
            { _, _, register, version -> submitted.add(register to version) }, {}, {}) } }
        agreement.assertDoesNotExist()
        compose.onNode(hasClickAction() and hasText("Đăng nhập")).performClick()
        compose.onNodeWithText("Vui lòng nhập email hợp lệ.").assertExists()
        compose.onNodeWithText("Email").performTextInput("qa@example.test")
        compose.onNodeWithText("Mật khẩu").performTextInput("Test12345")
        compose.onNode(hasClickAction() and hasText("Đăng nhập")).performClick()
        compose.onNodeWithText("Chưa có tài khoản? Đăng ký").performClick()
        compose.onNodeWithText("Mật khẩu").performTextInput("Test12345")
        compose.onNodeWithText("Đăng ký").performScrollTo().assertIsNotEnabled()
        compose.onNodeWithText("Xem điều khoản sử dụng").performScrollTo().performClick()
        compose.onNodeWithText("Điều khoản sử dụng SmartPay").assertIsDisplayed()
        scrollToEndOfTerms()
        compose.onNodeWithText("Đóng").performClick()
        agreement.performScrollTo().assertIsEnabled().assertIsOff().performClick()
        compose.onNodeWithText("Đăng ký").performScrollTo().performClick()
        compose.onNodeWithText("Hai mật khẩu chưa trùng khớp.").assertExists()
        compose.onNodeWithText("Nhập lại mật khẩu").performScrollTo().performTextInput("Test12345")
        agreement.performScrollTo().performClick()
        compose.onNodeWithText("Đăng ký").performScrollTo().assertIsNotEnabled()
        agreement.performScrollTo().performClick()
        compose.onNodeWithText("Đăng ký").performScrollTo().performClick()
        compose.runOnIdle { assertEquals(listOf(false to null, true to REGISTRATION_TERMS_VERSION), submitted) }
        compose.onNodeWithText("Đã có tài khoản? Đăng nhập").performScrollTo().performClick()
        compose.onNodeWithText("Chưa có tài khoản? Đăng ký").performScrollTo().performClick()
        agreement.performScrollTo().assertIsOff().assertIsNotEnabled()
    }

    @Test fun syncSurvivesRetriesReclassificationAndDeletesAcrossTwoWallets() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val names = List(2) { "cloud-test-${UUID.randomUUID()}.db" }
        val a = WalletDatabase(context, names[0])
        val b = WalletDatabase(context, names[1])
        val owner = UUID.randomUUID().toString()
        val tx = WalletSyncStore.TRANSACTIONS
        val bg = WalletSyncStore.BUDGETS
        val left = WalletSyncStore(a)
        val right = WalletSyncStore(b)
        try {
            val date = LocalDate.of(2026, 11, 22)
            a.insert(Transaction(0, "Giao dịch", 50_000, date, needsReview = true), "bank-event-1")
            a.insert(Transaction(0, "Giao dịch", 50_000, date, needsReview = true), "bank-event-2")
            val first = left.pending(tx, owner)
            assertEquals(2, first.length())
            right.receive(tx, first, owner); right.receive(tx, first, owner)
            assertEquals(100_000L, b.snapshot("2026-11").transactions.expenseTotal())
            assertFalse(right.dirty())

            val id = a.snapshot("2026-11").transactions.last().id
            a.setBudget("2026-11", SpendingCategory.FOOD, 600_000)
            a.confirmCategory(id, SpendingCategory.FOOD)
            left.acknowledge(tx, first)
            val changed = left.pending(tx, owner)
            assertEquals(1, changed.length())
            right.receive(tx, changed, owner); right.receive(tx, first, owner)
            assertEquals(50_000L, b.snapshot("2026-11").transactions.spentIn(SpendingCategory.FOOD))

            right.receive(bg, left.pending(bg, owner), owner)
            assertEquals(600_000L, b.snapshot("2026-11").budgets[SpendingCategory.FOOD])
            val trip = requireNotNull(SpendingCategory.custom("Du lịch / Đà Nẵng"))
            a.createBudget("2026-11", trip, 400_000)
            assertThrows(IllegalArgumentException::class.java) {
                a.createBudget("2026-11", requireNotNull(SpendingCategory.custom("du lịch / đà nẵng")), 9)
            }
            a.createBudget("2026-12", trip, 300_000)
            a.confirmCategory(id, trip)
            right.receive(bg, left.pending(bg, owner), owner)
            right.receive(tx, left.pending(tx, owner), owner)
            assertEquals(400_000L, b.snapshot("2026-11").budgets[trip])
            assertEquals(300_000L, b.snapshot("2026-12").budgets[trip])
            assertEquals(50_000L, b.snapshot("2026-11").transactions.spentIn(trip))
            assertEquals(3, WalletBackupStore(b).snapshot().preview.budgets)
            assertThrows(IllegalArgumentException::class.java) { right.receive(tx, changed, UUID.randomUUID().toString()) }
            a.deleteTransaction(id)
            right.receive(tx, left.pending(tx, owner), owner)
            right.receive(tx, first, owner)
            assertEquals(50_000L, b.snapshot("2026-11").transactions.expenseTotal())
            assertTrue(b.wasDismissed("bank-event-1"))
            assertFalse(right.dirty())
        } finally { a.close(); b.close(); names.forEach(context::deleteDatabase) }
    }

    @Test fun upgradePreservesLegacyManualTransactionsBudgetsAndDeletedBankKeys() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val name = "legacy-sync-${UUID.randomUUID()}.db"
        val owner = UUID.randomUUID().toString()
        try {
            context.openOrCreateDatabase(name, 0, null).use { db ->
                db.execSQL("""CREATE TABLE transactions (id INTEGER PRIMARY KEY AUTOINCREMENT, title TEXT, amount INTEGER,
                    date TEXT, category TEXT, income INTEGER, review INTEGER, source TEXT, dedupe_key TEXT UNIQUE)""")
                db.execSQL("CREATE TABLE budgets (month TEXT, category TEXT, amount INTEGER, PRIMARY KEY(month,category))")
                db.execSQL("CREATE TABLE dismissed_events (dedupe_key TEXT PRIMARY KEY)")
                db.execSQL("""CREATE TABLE notification_inbox (id TEXT PRIMARY KEY, receipt_id TEXT, package_name TEXT,
                    source TEXT, posted_at INTEGER, notification_key TEXT, fingerprint TEXT, dedupe_key TEXT, has_reference INTEGER,
                    amount INTEGER, income INTEGER, category TEXT, state TEXT, reason TEXT, recovered INTEGER, reference_key TEXT)""")
                db.execSQL("INSERT INTO transactions VALUES(23,'Cà phê',25000,'2026-11-01','FOOD',0,0,'Nhập tay',NULL)")
                db.execSQL("INSERT INTO budgets VALUES('2026-11','FOOD',750000)")
                db.execSQL("INSERT INTO dismissed_events VALUES('old-bank-event')")
                db.version = 2
            }
            WalletDatabase(context, name).use { wallet ->
                val store = WalletSyncStore(wallet)
                val rows = store.pending(WalletSyncStore.TRANSACTIONS, owner)
                assertEquals(2, rows.length())
                val live = (0 until rows.length()).map(rows::getJSONObject).single { !it.getBoolean("deleted") }
                assertEquals(25000L, live.getLong("amount"))
                assertTrue(live.getString("record_key").startsWith("local:"))
                assertEquals(750000L, store.pending(WalletSyncStore.BUDGETS, owner).getJSONObject(0).getLong("amount"))
                store.acknowledge(WalletSyncStore.TRANSACTIONS, rows)
            }
            WalletDatabase(context, name).use { reopened ->
                assertEquals(0, WalletSyncStore(reopened).pending(WalletSyncStore.TRANSACTIONS, owner).length())
                assertTrue(reopened.wasDismissed("old-bank-event"))
            }
        } finally { context.deleteDatabase(name) }
    }
}
