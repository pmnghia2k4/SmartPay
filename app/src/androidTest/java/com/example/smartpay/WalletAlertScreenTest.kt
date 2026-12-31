package com.example.smartpay

import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.test.platform.app.InstrumentationRegistry
import com.example.smartpay.data.*
import com.example.smartpay.reminders.ReminderState
import com.example.smartpay.ui.SmartPayApp
import com.example.smartpay.ui.theme.SmartPayTheme
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import java.time.LocalDate

class WalletAlertScreenTest {
    @get:Rule val ui = createComposeRule()
    private val date = LocalDate.of(2026, 12, 22)
    private val food = SpendingCategory.FOOD
    private val state = mutableStateOf(ReminderState())
    private val limits = mutableStateOf(mapOf(food to 100_000L))
    private var saves = 0

    private fun preview(name: String, dialog: Boolean = false) {
        if (InstrumentationRegistry.getArguments().getString("alertPreview") != "yes") return
        val file = java.io.File(InstrumentationRegistry.getInstrumentation().targetContext.cacheDir, "wallet-$name.png")
        val view = if (dialog) ui.onNode(isDialog()) else ui.onRoot()
        val image = view.captureToImage().asAndroidBitmap()
        file.outputStream().use { check(image.compress(android.graphics.Bitmap.CompressFormat.PNG, 100, it)) }
    }

    private fun open(initial: Long, spent: Long) {
        val history = listOf(WalletBalance(0).checkpoint(initial, true))
        val rows = listOf(Transaction(1, "Bữa trưa", spent, date, food))
        ui.setContent { SmartPayTheme {
            SmartPayApp(rows, {}, { _, _ -> }, today = date, accountEmail = "wallet@example.test",
                walletSnapshot = WalletSnapshot(rows, limits.value, balanceHistory = history, loaded = true),
                budgets = limits.value, reminders = state.value,
                onWalletAlertsChange = { state.value = state.value.copy(walletEnabled = it) },
                onSetBudget = { category, amount -> saves++; limits.value = limits.value + (category to amount) })
        } }
    }

    @Test fun notificationSettingsShowNegativeAmountAndIndependentToggle() {
        open(50_000, 89_000)
        preview("negative")
        ui.onNodeWithContentDescription("Mở hồ sơ cá nhân").performClick()
        ui.onNodeWithText("Thông báo").performScrollTo().performClick()
        ui.onNodeWithText("Số dư trong ví đang âm").assertIsDisplayed()
        ui.onNodeWithText("Ví đang âm 39.000 đ", substring = true).assertIsDisplayed()
        preview("notice", dialog = true)
        ui.onNodeWithText("Cảnh báo số dư âm").assertIsOn().performClick().assertIsOff()
        ui.runOnIdle { assertFalse(state.value.schedule.enabled) }
        ui.onNodeWithText("Kiểm tra số dư").performScrollTo().performClick()
        ui.onNodeWithText("Điều chỉnh số dư").assertIsDisplayed()
    }

    @Test fun dailyPlanUsesMonthlyLimitEvenWhenWalletIsSmaller() {
        open(60_000, 10_000)
        ui.onNodeWithText("Thiếu 40.000 đ · Xem ngân sách").assertDoesNotExist()
        ui.onNodeWithText("Ngân sách", useUnmergedTree = true).performClick()
        val spent = ui.onNode(hasText("Đã chi tháng này") and hasText("10.000 đ")).assertIsDisplayed()
        val remaining = ui.onNode(hasText("Ngân sách còn lại") and hasText("90.000 đ")).assertIsDisplayed()
        val limit = ui.onNode(hasText("Tổng hạn mức") and hasText("100.000 đ")).assertIsDisplayed()
        assertTrue(spent.fetchSemanticsNode().boundsInRoot.bottom < remaining.fetchSemanticsNode().boundsInRoot.top)
        assertTrue(remaining.fetchSemanticsNode().boundsInRoot.bottom < limit.fetchSemanticsNode().boundsInRoot.top)
        val amount = ui.onNode(hasText("10.000 đ") and hasParent(hasAnyDescendant(hasText("Đã chi tháng này"))),
            useUnmergedTree = true)
        assertTrue(amount.fetchSemanticsNode().boundsInRoot.height > limit.fetchSemanticsNode().boundsInRoot.height)
        ui.onNodeWithText("Số dư trong ví").assertDoesNotExist()
        preview("budget")
        ui.onNodeWithText("Gợi ý chi tiêu").performClick()
        ui.onNodeWithText("9.000 đ/ngày").assertIsDisplayed()
    }

    @Test fun overrunKeepsActualSpendingAsHeadlineAndLimitLast() {
        open(350_000, 135_000)
        ui.onNodeWithText("Ngân sách", useUnmergedTree = true).performClick()
        ui.onNode(hasText("Đã chi tháng này") and hasText("135.000 đ")).assertIsDisplayed()
        ui.onNode(hasText("Vượt ngân sách tháng") and hasText("35.000 đ")).assertIsDisplayed()
        ui.onNode(hasText("Tổng hạn mức") and hasText("100.000 đ")).assertIsDisplayed()
        preview("overrun")
    }

    @Test fun editLimitDoesNotCheckOrDebitTheWallet() {
        open(150_000, 40_000)
        ui.onNodeWithText("Ngân sách", useUnmergedTree = true).performClick()
        ui.onNodeWithText("60.000 đ").assertIsDisplayed()
        ui.onNode(hasScrollAction()).performScrollToNode(hasText("Sửa hạn mức"))
        ui.onNodeWithText("Sửa hạn mức").performScrollTo().performClick()
        ui.onNodeWithText("Hạn mức tháng này (VND)").performTextReplacement("180000")
        ui.onNodeWithText("Lưu").performClick()
        ui.onNodeWithText("Vẫn tiếp tục").assertDoesNotExist()
        ui.runOnIdle { assertEquals(1, saves) }
        ui.onNode(hasScrollAction()).performScrollToNode(hasText("140.000 đ"))
        ui.onNodeWithText("140.000 đ").assertIsDisplayed()
        ui.onNodeWithText("110.000 đ").assertDoesNotExist()
        ui.onNodeWithText("Trang chủ", useUnmergedTree = true).performClick()
        ui.onNodeWithContentDescription("Số dư trong ví 110.000 đ").assertIsDisplayed()
    }

    @Test fun negativeWalletStillKeepsIndependentCategoryAndMonthlyAmounts() {
        limits.value = mapOf(food to 1_000_000L, SpendingCategory.SHOPPING to 1_000_000L)
        open(200_000L, 1_200_000L)
        ui.onNodeWithText("Ngân sách", useUnmergedTree = true).performClick()
        ui.onNodeWithText("800.000 đ").assertIsDisplayed()
        ui.onNodeWithText("Gợi ý chi tiêu").performClick()
        ui.onNodeWithText("80.000 đ/ngày").assertIsDisplayed()
        ui.onNodeWithText("Chia đều 800.000 đ còn lại cho 10 ngày, tính cả hôm nay.").assertIsDisplayed()
    }
}
