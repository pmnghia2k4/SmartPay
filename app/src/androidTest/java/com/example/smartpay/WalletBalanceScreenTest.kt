package com.example.smartpay

import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.test.platform.app.InstrumentationRegistry
import com.example.smartpay.data.*
import com.example.smartpay.ui.*
import com.example.smartpay.ui.theme.SmartPayTheme
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import java.time.LocalDate

class WalletBalanceScreenTest {
    @get:Rule val ui = createComposeRule()
    private val snapshot = mutableStateOf(WalletSnapshot(loaded = true))
    private val sync = mutableStateOf(true)
    private val opening = WalletBalance(0).checkpoint(500_000L, true)
    private val save = mutableStateOf(WalletSaveState())

    @Test fun walletAboveMonthShowsOpeningPlusNetAndKeepsSummarySeparate() {
        val today = LocalDate.of(2026, 12, 16)
        val history = listOf(WalletBalance(0).checkpoint(9_200_000, true))
        val rows = listOf(Transaction(1, "Thu", 8_500_000, today.withDayOfMonth(1), isIncome = true),
            Transaction(2, "Chi", 3_945_000, today.withDayOfMonth(2), SpendingCategory.FOOD)) +
            listOf(120,250,85,180,310,140,220).mapIndexed { index, amount ->
                Transaction(3L + index, "Chi", amount * 1000L, today.minusDays(6L - index), SpendingCategory.FOOD)
            }
        val limits = mapOf(SpendingCategory.FOOD to 7_000_000L)
        ui.setContent { SmartPayTheme {
            SmartPayApp(rows, {}, { _, _ -> }, today = today, budgets = limits, accountEmail = "nghia@example.test",
                walletSnapshot = WalletSnapshot(rows, limits, balanceHistory = history, loaded = true))
        } }
        val card = ui.onNodeWithContentDescription("Số dư trong ví 12.450.000 đ").assertIsDisplayed()
        val month = ui.onNodeWithText("Tháng 12 / 2026").assertIsDisplayed()
        assertTrue(card.fetchSemanticsNode().boundsInRoot.bottom < month.fetchSemanticsNode().boundsInRoot.top)
        ui.onNodeWithText("3.250.000 đ").assertIsDisplayed()
        ui.onNodeWithText("8.500.000 đ").assertIsDisplayed()
        ui.onNodeWithText("5.250.000 đ").assertIsDisplayed()
        // Optional QA-only rendering of this synthetic example. Never access the signed-in app.
        if (InstrumentationRegistry.getArguments().getString("balancePreview") == "yes") {
            val file = java.io.File(InstrumentationRegistry.getInstrumentation().targetContext.cacheDir, "balance-example.png")
            val bitmap = ui.onRoot().captureToImage().asAndroidBitmap()
            file.outputStream().use { check(bitmap.compress(android.graphics.Bitmap.CompressFormat.PNG, 100, it)) }
        }
    }
    private fun open() {
        ui.setContent { SmartPayTheme {
            SmartPayApp(snapshot.value.transactions, {}, { _, _ -> }, walletSnapshot = snapshot.value,
                initialSyncFinished = sync.value, onSetBalance = { expected, amount, first ->
                    assertEquals(snapshot.value.needsOpeningBalance, first)
                    snapshot.value = snapshot.value.copy(balanceHistory = listOf(expected.checkpoint(amount, first)) + expected.history)
                    save.value = WalletSaveState(completed = true, message = "Đã lưu")
                }, saveState = save.value, onClearSaveState = { save.value = WalletSaveState() })
        } }
    }

    @Test fun newWalletRequiresInputThenAllowsZero() {
        open()
        ui.onNodeWithText("Nhập số dư ban đầu").assertIsDisplayed()
        ui.onNodeWithText("Giao dịch").assertDoesNotExist()
        ui.onNodeWithText("Lưu số dư ban đầu").assertIsNotEnabled()
        ui.onNodeWithText("Số dư ban đầu (VND)").performTextInput("0")
        ui.onNodeWithText("Lưu số dư ban đầu").performScrollTo().performClick()
        ui.onNodeWithContentDescription("Số dư trong ví 0 đ").assertIsDisplayed()
        ui.onNodeWithText("Nhập số dư ban đầu").assertDoesNotExist()
    }

    @Test fun loginOnSecondDeviceDoesNotFlashAnEmptyOpeningForm() {
        sync.value = false
        open()
        ui.onNodeWithText("Đang kiểm tra số dư ví…").assertIsDisplayed()
        ui.onNodeWithText("Nhập số dư ban đầu").assertDoesNotExist()
        ui.runOnIdle {
            snapshot.value = snapshot.value.copy(balanceHistory = listOf(opening))
            sync.value = true
        }
        ui.onNodeWithContentDescription("Số dư trong ví 500.000 đ").assertIsDisplayed()
    }

    @Test fun hideCancelConfirmHistoryAndNetMovement() {
        snapshot.value = snapshot.value.copy(balanceHistory = listOf(opening))
        open()
        ui.onNodeWithContentDescription("Ẩn số dư").performClick()
        ui.onNodeWithContentDescription("Số dư đã ẩn").assertIsDisplayed()
        ui.onNodeWithContentDescription("Số dư trong ví 500.000 đ").assertDoesNotExist()
        ui.onNodeWithContentDescription("Hiện số dư").performClick()
        ui.onNodeWithText("Điều chỉnh").performClick()
        ui.onNodeWithText("Số dư thực tế (VND)").performTextReplacement("1000000")
        ui.onNodeWithText("Chênh lệch +500.000 đ").performScrollTo().assertIsDisplayed()
        ui.onNodeWithText("Hủy").performClick()
        ui.onNodeWithContentDescription("Số dư trong ví 500.000 đ").assertIsDisplayed()
        ui.onNodeWithText("Điều chỉnh").performClick()
        ui.onNodeWithText("Số dư thực tế (VND)").performTextReplacement("450000")
        ui.onNodeWithText("Xác nhận").performClick()
        ui.onNodeWithContentDescription("Số dư trong ví 450.000 đ").assertIsDisplayed()
        ui.runOnIdle {
            snapshot.value = snapshot.value.copy(transactions = listOf(
                Transaction(1, "Thu", 50_000, LocalDate.now(), isIncome = true),
                Transaction(2, "Chi", 15_000, LocalDate.now(), needsReview = true)))
        }
        ui.onNodeWithContentDescription("Số dư trong ví 485.000 đ").assertIsDisplayed()
        ui.onNodeWithText("Điều chỉnh").performClick()
        ui.onNodeWithText("Lịch sử điều chỉnh").performScrollTo().performClick()
        ui.onNodeWithText("Từ 500.000 đ").assertIsDisplayed()
        ui.onNodeWithText("Số dư ban đầu").assertExists()
        ui.onNodeWithText("Quay lại").performClick()
        ui.onNodeWithText("Hủy").performClick()
    }

    @Test fun changingLedgerRequiresReviewOfNewDifferenceAndSaveFailureKeepsInput() {
        snapshot.value = snapshot.value.copy(balanceHistory = listOf(opening))
        open()
        ui.onNodeWithText("Điều chỉnh").performClick()
        ui.onNodeWithText("Xác nhận").assertIsNotEnabled()
        ui.onNodeWithText("Số dư thực tế (VND)").performTextReplacement("500000")
        ui.onNodeWithText("Xác nhận").assertIsNotEnabled()
        ui.onNodeWithText("Số dư thực tế (VND)").performTextReplacement("600000")
        ui.runOnIdle { snapshot.value = snapshot.value.copy(transactions = listOf(Transaction(1, "Chi", 5000, LocalDate.now()))) }
        ui.onNodeWithText("Xác nhận").assertIsNotEnabled()
        ui.onNodeWithText("Đã xem lại").performScrollTo().performClick()
        ui.onNodeWithText("Xác nhận").assertIsEnabled()
        ui.runOnIdle { save.value = WalletSaveState(error = "Chưa lưu được") }
        ui.onNodeWithText("Chưa lưu được").performScrollTo().assertIsDisplayed()
        ui.onNodeWithText("600,000").performScrollTo().assertIsDisplayed()
    }
}
