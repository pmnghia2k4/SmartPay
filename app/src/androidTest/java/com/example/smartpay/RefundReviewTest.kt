package com.example.smartpay

import androidx.compose.runtime.*
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.test.platform.app.InstrumentationRegistry
import com.example.smartpay.data.*
import com.example.smartpay.notifications.*
import com.example.smartpay.ui.SmartPayApp
import com.example.smartpay.ui.WalletSaveState
import com.example.smartpay.ui.theme.SmartPayTheme
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import java.time.LocalDate
import java.time.YearMonth
import java.time.ZoneId
import java.util.UUID

class RefundReviewTest {
    @get:Rule val ui = createComposeRule()
    private val day = LocalDate.of(2026, 11, 16)
    private val month = YearMonth.from(day)
    private val shop = SpendingCategory.SHOPPING
    private val context get() = InstrumentationRegistry.getInstrumentation().targetContext
    private fun withDatabase(block: (WalletDatabase) -> Unit) {
        val name = "refund-test-${UUID.randomUUID()}.db"
        try { WalletDatabase(context, name).use(block) } finally { context.deleteDatabase(name) }
    }
    private fun clock(hour: Int) = day.atTime(hour, 15).atZone(ZoneId.systemDefault()).toInstant().toEpochMilli()
    private fun bank(db: WalletDatabase, hour: Int, body: String) {
        val at = clock(hour)
        val inbox = NotificationInbox(db)
        val entry = NotificationEnvelope("qa.bank", "key$hour", at, at, text = "$body. Ref: BANK1234$hour")
        inbox.stage(NotificationIntake.prepare(entry, "Ngân hàng A"))
        assertEquals(1, inbox.processBatch(setOf("qa.bank")))
    }
    private fun seed(db: WalletDatabase) {
        db.setBudget(month.toString(), shop, 350000)
        db.insert(Transaction(0, "Đơn hàng A", 220000, day.minusDays(1), shop), "order-a")
        db.insert(Transaction(0, "Đơn hàng B", 125000, day, shop), "order-b")
        bank(db, 11, "Hoàn tiền TK ***123 +80000 VND")
        bank(db, 13, "Phí ngân hàng TK ***123 -11000 VND")
        db.insert(Transaction(0, "Chuyển", 501100, day, type = MovementType.INTERNAL, transferId = UUID.randomUUID().toString(),
            transferFee = 1100), "transfer")
    }
    private fun WalletDatabase.read() = snapshot(month.toString()).transactions

    @Test fun refundBannerOnlyReviewsRefundsAndLeavesThePendingExpenseAlone() = withDatabase { db ->
        db.setBudget(month.toString(), shop, 350_000)
        db.insert(Transaction(0, "Chi chờ", 120_000, day, needsReview = true), "pending-expense")
        db.insert(Transaction(0, "Hoàn chờ", 20_000, day, isIncome = true, type = MovementType.REFUND), "pending-refund")
        var rows by mutableStateOf(db.read())
        ui.setContent { SmartPayTheme {
            SmartPayApp(rows, {}, { id, category ->
                assertTrue(db.confirmCategory(id, category))
                rows = db.read()
            }, today = day, budgets = mapOf(shop to 350_000L))
        } }
        ui.onNodeWithText("Giao dịch", useUnmergedTree = true).performClick()
        ui.onNodeWithText("Hoàn tiền").performScrollTo().performClick()
        ui.onNodeWithText("1 giao dịch cần kiểm tra danh mục").performScrollTo().performClick()
        ui.onNodeWithText("Cần kiểm tra").assertIsSelected()
        ui.onNodeWithText("1 giao dịch cần kiểm tra danh mục").performScrollTo().assertIsDisplayed()
        ui.onNodeWithText("Hoàn chờ").performScrollTo().assertIsDisplayed()
        ui.onNodeWithText("Chi chờ").assertDoesNotExist()
        ui.onNodeWithText("Chọn danh mục").performScrollTo().performClick()
        ui.onNodeWithText("Mua sắm").performClick()
        ui.onNodeWithText("Xác nhận danh mục").performScrollTo().performClick()
        ui.onNodeWithText("Không còn khoản cần kiểm tra trong phạm vi này.").performScrollTo().assertIsDisplayed()
        ui.onNodeWithText("Cần kiểm tra").performScrollTo().performClick()
        ui.onNodeWithText("Chi chờ").performScrollTo().assertIsDisplayed()
        ui.onNodeWithText("Hoàn chờ").assertDoesNotExist()
        ui.runOnIdle {
            assertEquals("Chi chờ", rows.single { it.requiresReview }.title)
            assertEquals(shop, rows.single { it.type == MovementType.REFUND }.category)
            assertEquals(100_000L, rows.expenseTotal())
        }
    }

    @Test fun twoBankPaymentsKeepTheirTimesThroughUpgradeAndReview() = withDatabase { db ->
        bank(db, 9, "TK ***123 -35000 VND")
        bank(db, 11, "TK ***123 -35000 VND")
        db.writableDatabase.execSQL("UPDATE transactions SET notified_at=NULL")
        db.writableDatabase.execSQL("UPDATE sync_records SET dirty=0")
        db.writableDatabase.version = 8
        db.close()
        val rows = db.read()
        assertFalse(WalletSyncStore(db).dirty())
        assertEquals(listOf("11:15", "09:15"), rows.map { it.receiptTime })
        assertEquals(70000L, rows.expenseTotal())
        ui.setContent { SmartPayTheme {
            SmartPayApp(rows, {}, { _, _ -> }, today = day, budgets = mapOf(shop to 350000L))
        } }
        ui.onNodeWithText("Kiểm tra danh mục").performScrollTo().performClick()
        for (row in rows) {
            ui.onNode(hasTestTag("transaction_list")).performScrollToNode(hasTestTag("review_transaction_${row.id}"))
            ui.onNodeWithText("${row.receiptTime} · 16/11").performScrollTo().assertIsDisplayed()
        }
        ui.onNodeWithText("09:15 · 16/11").performClick()
        ui.onNodeWithText("Nhận thông báo lúc 09:15 · 16/11/2026").performScrollTo().assertIsDisplayed()
    }

    @Test fun linkUpdatesTheBudgetAndSurvivesRestoreAndSyncWithoutChangingCash() = withDatabase { db ->
        seed(db)
        val before = db.read()
        val refund = before.single { it.type == MovementType.REFUND }
        val original = before.single { it.title == "Đơn hàng A" }
        val summary = summarizeMonth(before, month, mapOf(shop to 350000L))
        assertEquals(1, db.pendingReviewCount(day))
        assertEquals(0L, summary.uncategorized)
        assertEquals(12100L, summary.fees)
        assertEquals(80000L, summary.unassignedRefunds)
        assertEquals(277100L, summary.expense)
        assertEquals(345000L, before.spentIn(shop))
        db.applyChange(TransactionChange.LinkRefund(refund, original))
        fun verify(other: WalletDatabase) {
            val rows = other.read()
            val linked = rows.single { it.type == MovementType.REFUND }
            assertEquals(rows.single { it.title == "Đơn hàng A" }.id, linked.refundForId)
            assertEquals("11:15", linked.receiptTime)
            assertEquals(265000L, rows.spentIn(shop))
            assertEquals(277100L, rows.expenseTotal())
            assertEquals(0L, rows.incomeTotal())
            assertEquals(0, other.pendingReviewCount(day))
        }
        db.close()
        verify(db)
        withDatabase { remote ->
            remote.insert(Transaction(0,"Note",1,day,isIncome=true),"temp")
            remote.deleteTransaction(remote.read().single().id)
            val kind = WalletSyncStore.TRANSACTIONS
            WalletSyncStore(remote).receive(kind, WalletSyncStore(db).pending(kind, "owner"), "owner")
            verify(remote)
        }
        withDatabase { mirror ->
            val snapshot = WalletBackupStore(db).snapshot()
            WalletBackupStore(mirror).restoreToEmpty(WalletBackupCodec.decode(WalletBackupCodec.encode(snapshot)))
            verify(mirror)
        }
        assertThrows(StaleTransaction::class.java) { db.deleteTransaction(original.id) }
        bank(db, 14, "Hoàn tiền TK ***123 +150000 VND")
        val over = db.read().single { it.amount == 150000L }
        assertThrows(StaleTransaction::class.java) { db.applyChange(TransactionChange.LinkRefund(over, original)) }
        assertTrue(db.read().refundCandidates(over, listOf(shop)).isEmpty())
        val linked = db.read().single { it.amount == 80000L }
        assertFalse(db.confirmCategory(linked.id, shop))
        db.applyChange(TransactionChange.LinkRefund(linked, null))
        assertEquals(2, db.pendingReviewCount(day))
        assertTrue(db.confirmCategory(linked.id, shop))
        assertEquals(1, db.pendingReviewCount(day))
        assertEquals(265000L, db.read().spentIn(shop))
    }

    @Test fun serverUpgradeFillsReceiptDetailsWithoutReuploadingLegacyDataPrematurely() = withDatabase { db ->
        bank(db, 9, "TK ***123 -35000 VND")
        val store = WalletSyncStore(db)
        val kind = WalletSyncStore.TRANSACTIONS
        val rows = store.pending(kind, "owner")
        store.acknowledge(kind, rows)
        val row = rows.getJSONObject(0)
        row.remove("notified_at")
        row.remove("refund_for")
        store.receive(kind, rows, "owner")
        assertFalse(store.dirty())
        row.put("notified_at", org.json.JSONObject.NULL).put("refund_for", org.json.JSONObject.NULL)
        store.receive(kind, rows, "owner")
        val updated = store.pending(kind, "owner")
        assertEquals(clock(9), updated.getJSONObject(0).getLong("notified_at"))
        store.acknowledge(kind, updated)
        store.receive(kind, updated, "owner")
        assertFalse(store.dirty())
    }

    @Test fun reviewOffersPurchaseAndMonthlyFeesOpenScopedList() = withDatabase { db ->
        seed(db)
        var rows by mutableStateOf(db.read())
        var state by mutableStateOf(WalletSaveState())
        ui.setContent { SmartPayTheme {
            SmartPayApp(rows, {}, { _, _ -> }, today = day, budgets = mapOf(shop to 350000L),
                saveState = state, onClearSaveState = { state = WalletSaveState() },
                onChangeTransaction = {
                    db.applyChange(it)
                    rows = db.read()
                    state = WalletSaveState(completed = true, message = "Đã liên kết")
                })
        } }
        ui.onNodeWithText("Kiểm tra danh mục").performScrollTo().performClick()
        ui.onNodeWithText("Chọn khoản chi gốc").performScrollTo().performClick()
        ui.onNodeWithText("Liên kết").assertIsNotEnabled()
        ui.onNodeWithText("Đơn hàng A").performScrollTo().performClick()
        ui.onNodeWithText("Liên kết").performClick()
        ui.onNodeWithText("Không còn khoản cần kiểm tra trong phạm vi này.").performScrollTo().assertIsDisplayed()
        ui.onNodeWithText("Xem tổng kết tháng").performScrollTo().performClick()
        ui.onNodeWithText("Chi tiêu: 277.100 đ").assertIsDisplayed()
        ui.onNodeWithText("Chưa phân loại:", substring = true).assertDoesNotExist()
        ui.onNodeWithText("−80.000 đ").performScrollTo().assertIsDisplayed()
        ui.onNodeWithText("12.100 đ").performScrollTo().performClick()
        ui.onNodeWithText("Tháng 11/2026").assertExists()
        ui.onNodeWithText("Phí").assertIsSelected()
        ui.onNodeWithText("Chuyển").performScrollTo().assertIsDisplayed()
        ui.onNodeWithText("−1.100 đ").assertIsDisplayed()
        ui.onNodeWithText("−501.100 đ").assertDoesNotExist()
        ui.onNodeWithText("Đơn hàng A").assertDoesNotExist()
        ui.onNodeWithText("Xem tổng kết tháng").performScrollTo().performClick()
        ui.onNodeWithText("−80.000 đ").performScrollTo().performClick()
        ui.onNodeWithText("Hoàn tiền").assertIsSelected()
        ui.onNodeWithText("+80.000 đ").performScrollTo().performClick()
        ui.onNodeWithText("Bỏ liên kết").performScrollTo().performClick()
        ui.onNodeWithText("Xác nhận bỏ liên kết").performClick()
        ui.onNodeWithText("1 giao dịch cần kiểm tra danh mục").performScrollTo().assertIsDisplayed()
        assertEquals(277100L, db.read().expenseTotal())
    }
}
