package com.example.smartpay

import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.test.platform.app.InstrumentationRegistry
import com.example.smartpay.data.*
import com.example.smartpay.ui.SmartPayApp
import com.example.smartpay.ui.theme.*
import org.junit.Rule
import org.junit.Test
import java.io.File
import java.time.LocalDate

class AdviceScreenTest {
    @get:Rule val ui = createComposeRule()
    private val today = LocalDate.of(2026, 12, 20)
    private val food = SpendingCategory.FOOD
    private val shop = SpendingCategory.SHOPPING

    private fun open(rows: List<Transaction>, limits: Map<SpendingCategory, Long>, date: LocalDate = today,
                     dark: Boolean = false, viaHome: Boolean = false) {
        ui.setContent {
            val mode = if (dark) ThemeMode.DARK else ThemeMode.LIGHT
            CompositionLocalProvider(LocalAppearance provides Appearance(mode, dark) {}) {
                MaterialTheme(colorScheme = if (dark) DarkColors else LightColors, typography = Typography) {
                    SmartPayApp(rows, {}, { _, _ -> }, budgets = limits, today = date,
                        onApplyBudgetTransfer = { error("Nothing should be applied during a preview") })
                }
            }
        }
        if (viaHome) ui.onNodeWithContentDescription("Xem gợi ý chi tiêu").performClick()
        else {
            ui.onNodeWithText("Ngân sách", useUnmergedTree = true).performClick()
            ui.onNodeWithText("Gợi ý chi tiêu").performClick()
        }
    }

    private fun preview(name: String) {
        if (InstrumentationRegistry.getArguments().getString("advicePreview") != "yes") return
        val ctx = InstrumentationRegistry.getInstrumentation().targetContext
        check(ctx.packageName.endsWith(".qa"))
        val bitmap = ui.onRoot().captureToImage().asAndroidBitmap()
        File(ctx.cacheDir, "advice-$name.png").outputStream().use {
            check(bitmap.compress(android.graphics.Bitmap.CompressFormat.PNG, 100, it))
        }
    }

    private fun showExample(dark: Boolean) {
        val travel = SpendingCategory.TRANSPORT
        val rows = List(10) { Transaction(it + 1L, "Ăn uống", 92000L, today.minusDays(it.toLong()), food) } +
            Transaction(11, "Đi lại", 350000L, today, travel) + Transaction(12, "Mua sắm", 130000L, today, shop)
        open(rows, mapOf(food to 1000000L, travel to 500000L, shop to 600000L), dark = dark, viaHome = !dark)
        ui.onNodeWithText("58.333 đ/ngày").assertIsDisplayed()
        ui.onNodeWithText("Ăn uống chỉ còn 80.000 đ.").assertIsDisplayed()
        ui.onNodeWithText("Dự báo cuối tháng").assertIsDisplayed()
        ui.onNodeWithText("Áp dụng").assertDoesNotExist()
        preview(if (dark) "dark" else "light")
        ui.onNodeWithText("Chia lại ngân sách").performClick()
        ui.onNodeWithText("Hạn mức sau khi áp dụng").assertExists()
        ui.onNodeWithText("+280.000 đ").assertExists()
        ui.onNodeWithText("−280.000 đ").assertExists()
        ui.onNodeWithText("Ăn uống còn 30.000 đ/ngày.").assertExists()
        if (!dark) preview("editor")
        ui.onNodeWithText("Mức muốn chi mỗi ngày (đ)").performTextReplacement("100000")
        ui.onNodeWithText("Áp dụng").assertDoesNotExist()
        ui.onNodeWithText("Mức này vượt ngân sách chung.", substring = true).performScrollTo().assertIsDisplayed()
    }
    @Test fun unusualPaymentOpensTheRightTransaction() {
        val rows = (1L..6L).map { Transaction(it, "Ăn trưa", 40000, today.minusDays(it), food) } +
            Transaction(100, "Liên hoan", 300000, today, food)
        open(rows, mapOf(food to 2000000L), viaHome = true)
        ui.waitUntil(5000) { ui.onAllNodesWithText("Kiểm tra giao dịch").fetchSemanticsNodes().isNotEmpty() }
        preview("unusual")
        ui.onNodeWithText("Kiểm tra giao dịch").performScrollTo().performClick()
        ui.onNodeWithText("Sửa giao dịch").performScrollTo().assertIsDisplayed()
    }

    @Test fun recurringSuggestionKeepsTheBudgetAndChangesOnlyTheDailyEstimate() {
        val rent = SpendingCategory.HOUSING
        val rows = (1L..3L).map { Transaction(it, "Tiền thuê nhà", 3000000,
            today.minusMonths(it).withDayOfMonth(25), rent) }
        open(rows, mapOf(rent to 3000000L, food to 1200000L), dark = true)
        ui.waitUntil(5000) { ui.onAllNodesWithText("100.000 đ/ngày").fetchSemanticsNodes().isNotEmpty() }
        ui.onNodeWithText("100.000 đ/ngày").assertIsDisplayed()
        ui.onNode(hasScrollToNodeAction()).performScrollToNode(hasText("Dự kiến ngày 25 · 3.000.000 đ"))
        ui.onNodeWithText("Dự kiến ngày 25 · 3.000.000 đ").assertIsDisplayed()
        preview("recurring")
    }

    @Test fun verifyPendingCategoryBeforeOfferingBudgetTransfer() {
        val rows = listOf(Transaction(123, "Đặt món", 95000, today, food, needsReview = true))
        open(rows, mapOf(food to 100000L, shop to 600000L))
        ui.onNodeWithText("Chia lại ngân sách").assertDoesNotExist()
        ui.onNodeWithText("Kiểm tra danh mục").performScrollTo().performClick()
        ui.onNodeWithText("Cần kiểm tra").assertIsSelected()
        ui.onNodeWithText("Đặt món").performScrollTo().assertIsDisplayed()
    }
    @Test fun daylightAndHomeShortcut() = showExample(false)
    @Test fun darkAndBudgetShortcut() = showExample(true)

    @Test fun firstPlanDoesNotShowZeroAllowance() {
        open(emptyList(), emptyMap(), viaHome = true)
        ui.onNodeWithText("0 đ/ngày").assertDoesNotExist()
        ui.onNodeWithText("Lập kế hoạch tháng này").assertIsDisplayed().performClick()
        ui.onNodeWithText("Lưu kế hoạch").assertExists()
    }
    @Test fun noTransferWhenMonthlyLimitIsExceeded() {
        open(listOf(Transaction(1, "Chi", 160000L, today, food)), mapOf(food to 100000L, shop to 50000L))
        ui.onNodeWithText("Đã vượt 10.000 đ").assertIsDisplayed()
        ui.onNodeWithText("Chia lại ngân sách").assertDoesNotExist()
        ui.onNodeWithText("0 đ/ngày").assertDoesNotExist()
        ui.onNodeWithText("Sửa kế hoạch").assertIsDisplayed()
    }
    @Test fun lastDayShowsOnlyTodaysRemainingAmount() {
        open(emptyList(), mapOf(food to 350000L), today.withDayOfMonth(31))
        ui.onNodeWithText("Còn lại cho hôm nay").assertIsDisplayed()
        ui.onNodeWithText("Hôm nay là ngày cuối cùng của tháng.").assertIsDisplayed()
        ui.onNodeWithText("Dự báo cuối tháng").assertDoesNotExist()
    }
    @Test fun unclassifiedTransactionLinksToCurrentMonth() {
        open(listOf(Transaction(1, "Bữa trưa", 40000L, today, needsReview = true)),
            mapOf(food to 160000L))
        ui.onNodeWithText("10.000 đ/ngày").assertIsDisplayed()
        ui.onNodeWithText("Phân loại 1 giao dịch").performScrollTo().performClick()
        ui.onNodeWithText("Cần kiểm tra").assertIsSelected()
        ui.onNodeWithText("Tháng 12/2026").assertExists()
        ui.onNodeWithText("Bữa trưa").performScrollTo().assertIsDisplayed()
    }
}
