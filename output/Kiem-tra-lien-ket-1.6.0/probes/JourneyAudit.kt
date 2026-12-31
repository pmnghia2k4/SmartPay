package com.example.smartpay

import androidx.activity.ComponentActivity
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.runtime.*
import com.example.smartpay.data.*
import com.example.smartpay.ui.SmartPayApp
import com.example.smartpay.ui.WalletSaveState
import com.example.smartpay.ui.theme.SmartPayTheme
import java.time.LocalDate
import org.junit.Rule
import org.junit.Test

class JourneyAudit {
    @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()
    private val today = LocalDate.of(2026, 12, 6)

    // Replays the older journey with the explicit confirmation introduced in 1.6.0.
    @Test fun planRecordAndReviewFormAConnectedJourney() {
        var budgets by mutableStateOf<Map<SpendingCategory, Long>>(emptyMap())
        var rows by mutableStateOf<List<Transaction>>(emptyList())
        var state by mutableStateOf(WalletSaveState())
        val day = LocalDate.of(2026, 11, 18)
        compose.setContent { SmartPayTheme {
            SmartPayApp(rows, onAddTransaction = { draft ->
                rows = listOf(Transaction(1, draft.title, draft.amount, draft.date, draft.category, draft.income,
                    needsReview = draft.requiresReview(draft.category, null)))
                state = WalletSaveState(completed = true, message = "Đã lưu")
            }, onConfirmCategory = { _, _ -> }, budgets = budgets, today = day, saveState = state,
                onClearSaveState = { state = WalletSaveState() }, onSaveBudgetPlan = { _, values ->
                    budgets = values; state = WalletSaveState(completed = true, message = "Đã lưu")
                })
        } }
        compose.onNodeWithText("Lập ngân sách tháng này").performScrollTo().performClick()
        compose.onNodeWithText("Ăn uống (VND)").performTextInput("1000000")
        compose.onNodeWithText("1,000,000").assertExists()
        compose.onNodeWithText("Lưu kế hoạch").performClick()
        compose.onNodeWithText("Vẫn tiếp tục").assertDoesNotExist()
        compose.onNodeWithText("Ghi thu / chi").performScrollTo().performClick()
        compose.onNodeWithText("Số tiền (VND)").performTextInput("50000")
        compose.onNodeWithText("Nội dung").performTextInput("Bữa trưa")
        compose.waitUntil(10_000) { compose.onAllNodes(hasText("Gợi ý: Ăn uống")).fetchSemanticsNodes().isNotEmpty() }
        compose.onNodeWithText("Dùng gợi ý này").performScrollTo().performClick()
        compose.onNodeWithText("Lưu giao dịch").performClick()
        compose.onNodeWithText("Xem tổng kết tháng").performScrollTo().performClick()
        compose.onNodeWithText("Chi tiêu: 50.000 đ").assertIsDisplayed()
        compose.onNode(hasScrollToIndexAction()).performScrollToNode(hasText("Lập ngân sách tháng 12/2026"))
        compose.onNodeWithText("Lập ngân sách tháng 12/2026").performClick()
        compose.onNodeWithText("Ngân sách tháng 12/2026").assertIsDisplayed()
    }


    private fun transactions(rows: List<Transaction>) {
        compose.setContent { SmartPayTheme {
            SmartPayApp(rows, {}, { _, _ -> }, today = today, budgets = mapOf(SpendingCategory.FOOD to 400_000L))
        } }
        compose.onNodeWithText("Giao dịch", useUnmergedTree = true).performClick()
    }

    @Test fun observePriorMonthWithoutPlan() {
        transactions(listOf(Transaction(1, "Cơm văn phòng", 45_000, today.minusMonths(1), needsReview=true)))
        compose.onNodeWithText("1 giao dịch cần kiểm tra danh mục").performScrollTo().performClick()
        compose.onNodeWithText("Tháng 11/2026 chưa có danh mục nào được đặt hạn mức.").performScrollTo().assertIsDisplayed()
        compose.onNodeWithText("Mở ngân sách").assertDoesNotExist()
        compose.onNodeWithText("Xác nhận danh mục").assertDoesNotExist()
    }

    @Test fun observeFilteredBannerAndItsDestination() {
        transactions(listOf(
            Transaction(1, "Chi chờ", 120_000, today, SpendingCategory.FOOD, needsReview=true),
            Transaction(2, "Hoàn chờ", 20_000, today, isIncome=true, type=MovementType.REFUND)
        ))
        compose.onNodeWithText("Hoàn tiền").performScrollTo().performClick()
        compose.onNodeWithText("1 giao dịch cần kiểm tra danh mục").performScrollTo().performClick()
        compose.onNodeWithText("2 giao dịch cần kiểm tra danh mục").performScrollTo().assertIsDisplayed()
        compose.onNodeWithText("Chi chờ").performScrollTo().assertIsDisplayed()
        compose.onNode(hasTestTag("transaction_list")).performScrollToNode(hasText("Hoàn chờ"))
    }
}
