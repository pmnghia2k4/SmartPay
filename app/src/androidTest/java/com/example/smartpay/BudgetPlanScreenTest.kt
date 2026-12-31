package com.example.smartpay

import androidx.compose.runtime.*
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.test.platform.app.InstrumentationRegistry
import com.example.smartpay.data.*
import com.example.smartpay.ui.BudgetPlanDialog
import com.example.smartpay.ui.SmartPayApp
import com.example.smartpay.ui.WalletSaveState
import com.example.smartpay.ui.theme.SmartPayTheme
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import java.time.LocalDate
import java.time.YearMonth
import java.util.UUID

class BudgetPlanScreenTest {
    @get:Rule val ui = createComposeRule()
    private val context get() = InstrumentationRegistry.getInstrumentation().targetContext
    private val today = LocalDate.of(2026, 12, 16)
    private val month = YearMonth.from(today)
    private val food = SpendingCategory.FOOD
    private val trip = requireNotNull(SpendingCategory.custom("Du lịch"))

    private fun inDialog(text: String) = ui.onNode(hasAnyAncestor(isDialog()) and hasText(text))

    @Test fun oldMonthWithoutLimitsCanBePlannedAndReviewedWithoutTouchingThisMonth() {
        val key = "past-review-${UUID.randomUUID()}"
        val now = LocalDate.now()
        val current = YearMonth.from(now)
        val prior = current.minusMonths(1)
        val label = "${prior.monthValue}/${prior.year}"
        try {
            WalletDatabase(context, "$key.db").use { db ->
                db.setBudget(current.toString(), food, 900_000)
                db.insert(Transaction(0, "Chi kỳ trước", 45_000, prior.atDay(2), needsReview = true))
            }
            WalletRepository(context, "$key.db", key).use { repo ->
                repo.awaitIdle()
                val original = repo.wallet.value
                var snapshot by mutableStateOf(original)
                var state by mutableStateOf(WalletSaveState())
                ui.setContent { SmartPayTheme {
                    SmartPayApp(snapshot.transactions, {}, { id, category ->
                        repo.confirmCategory(id, category)
                        repo.awaitIdle()
                        snapshot = repo.wallet.value
                    }, budgets = snapshot.budgets, today = now, budgetHistory = snapshot.budgetHistory,
                        saveState = state, onClearSaveState = { state = WalletSaveState() },
                        onSaveBudgetPlan = { period, values ->
                            assertEquals(prior, period)
                            repo.saveBudgetPlanBlocking(period, values)
                            snapshot = repo.wallet.value
                            state = WalletSaveState(completed = true, message = "Đã lưu", savedMonth = period.toString())
                        })
                } }
                ui.onNodeWithText("Tháng $label còn 1 giao dịch chưa phân loại").performScrollTo().assertIsDisplayed()
                ui.onNodeWithText("Kiểm tra danh mục").performScrollTo().performClick()
                ui.onNodeWithText("Tháng $label chưa có danh mục nào được đặt hạn mức.").performScrollTo().assertIsDisplayed()
                ui.onNodeWithText("Mở ngân sách").performScrollTo().performClick()
                inDialog("Ngân sách tháng $label").assertIsDisplayed()
                inDialog("Lưu kế hoạch").assertIsNotEnabled()
                add("Du lịch", "200000")
                inDialog("Lưu kế hoạch").performClick()
                ui.onNodeWithText("Chi kỳ trước").performScrollTo().assertIsDisplayed()
                ui.onNodeWithText("Chọn danh mục").performScrollTo().performClick()
                ui.onNodeWithText("Ăn uống").assertDoesNotExist()
                ui.onNodeWithText("Du lịch").performClick()
                ui.onNodeWithText("Xác nhận danh mục").performScrollTo().performClick()
                ui.onNodeWithText("Không còn khoản cần kiểm tra trong phạm vi này.").performScrollTo().assertIsDisplayed()
                ui.onNodeWithText("Xem tổng kết tháng").performScrollTo().performClick()
                ui.onNodeWithText("Tháng $label").assertExists()
                ui.onNodeWithText("Chi tiêu: 45.000 đ").assertExists()
                assertEquals(original.balance.amount, snapshot.balance.amount)
                assertEquals(original.budgets, snapshot.budgets)
                assertEquals(200_000L, snapshot.budgetHistory.getValue(prior.toString())[trip])
                val row = snapshot.transactions.single()
                assertEquals(prior.atDay(2), row.date)
                assertEquals(trip, row.category)
                assertFalse(row.requiresReview)
            }
        } finally {
            context.deleteDatabase("$key.db")
            context.deleteSharedPreferences(key)
        }
    }

    private fun add(name: String, amount: String) {
        inDialog("Thêm ngân sách").performScrollTo().performClick()
        inDialog("Tên ngân sách").performTextInput(name)
        inDialog("Hạn mức (VND)").performTextInput(amount)
        inDialog("Thêm vào kế hoạch").performClick()
    }

    private fun preview(name: String, dialog: Boolean) {
        if (InstrumentationRegistry.getArguments().getString("planPreview") != "yes") return
        val target = if (dialog) ui.onNode(isDialog()) else ui.onRoot()
        val image = target.captureToImage().asAndroidBitmap()
        java.io.File(context.cacheDir, "plan-$name.png").outputStream().use {
            check(image.compress(android.graphics.Bitmap.CompressFormat.PNG, 100, it))
        }
    }

    @Test fun addingAndEditingTogetherUpdatesTheBudgetTabAndPersistsOnlyOnSave() {
        val name = "budget-plan-${UUID.randomUUID()}.db"
        try {
            WalletDatabase(context, name).use { db ->
                db.setBudget(month.toString(), food, 500_000)
                db.insert(Transaction(0, "Bữa trưa", 100_000L, today, food))
                val initial = db.snapshot(month.toString())
                var wallet by mutableStateOf(initial)
                var state by mutableStateOf(WalletSaveState())
                var saves = 0
                ui.setContent { SmartPayTheme {
                    SmartPayApp(wallet.transactions, {}, { _, _ -> }, budgets = wallet.budgets,
                        budgetHistory = wallet.budgetHistory, today = today, saveState = state,
                        onClearSaveState = { state = WalletSaveState() },
                        onCreateBudget = { _, _, _ -> fail("A draft should not be committed separately") },
                        onSaveBudgetPlan = { target, values ->
                            saves++
                            db.setBudgetPlan(target.toString(), values)
                            wallet = db.snapshot(month.toString())
                            state = WalletSaveState(completed = true, savedMonth = target.toString(), message = "Đã lưu")
                        })
                } }
                ui.onNodeWithText("Ngân sách", useUnmergedTree = true).performClick()
                ui.onNodeWithText("Lập / sửa kế hoạch").performScrollTo().performClick()
                inDialog("Ăn uống (VND)").performTextReplacement("1500000")
                add("Du lịch", "2000000")
                inDialog("Du lịch (VND)").assertIsDisplayed()
                inDialog("Tổng hạn mức: 3.500.000 đ").assertIsDisplayed()
                ui.runOnIdle {
                    assertEquals(0, saves)
                    assertEquals(initial, db.snapshot(month.toString()))
                }
                preview("draft", true)
                inDialog("Lưu kế hoạch").performClick()
                ui.onNode(hasText("Đã chi tháng này") and hasText("100.000 đ")).assertIsDisplayed()
                ui.onNode(hasText("Ngân sách còn lại") and hasText("3.400.000 đ")).assertIsDisplayed()
                ui.onNode(hasText("Tổng hạn mức") and hasText("3.500.000 đ")).assertIsDisplayed()
                ui.onNodeWithText("Du lịch").assertIsDisplayed()
                preview("saved", false)
                ui.onNode(hasScrollAction()).performScrollToNode(hasText("Hạn mức 2.000.000 đ"))
                ui.onNodeWithText("Hạn mức 2.000.000 đ").assertIsDisplayed()
                ui.runOnIdle { assertEquals(1, saves) }
            }
            WalletDatabase(context, name).use { db ->
                val after = db.snapshot(month.toString())
                assertEquals(1_500_000L, after.budgets[food])
                assertEquals(2_000_000L, after.budgets[trip])
                assertTrue(trip in after.budgets.activeBudgetCategories())
                assertEquals(-100_000L, after.balance.amount)
            }
        } finally {
            context.deleteDatabase(name)
        }
    }

    @Test fun duplicateRejectedAndCancellingDraftLeavesExistingPlanAlone() {
        ui.setContent { SmartPayTheme {
            SmartPayApp(emptyList(), {}, { _, _ -> }, budgets = mapOf(food to 300_000L), today = today,
                onCreateBudget = { _, _, _ -> fail("Unexpected create") },
                onSaveBudgetPlan = { _, _ -> fail("Unexpected save") })
        } }
        ui.onNodeWithText("Ngân sách", useUnmergedTree = true).performClick()
        ui.onNodeWithText("Lập / sửa kế hoạch").performScrollTo().performClick()
        add("Du lịch", "120000")
        inDialog("Thêm ngân sách").performClick()
        inDialog("Tên ngân sách").performTextInput(" DU   LỊCH ")
        inDialog("Hạn mức (VND)").performTextInput("45000")
        inDialog("Thêm vào kế hoạch").assertIsNotEnabled()
        inDialog("Tên này đã có trong tháng. Hãy chọn tên khác.").assertExists()
        inDialog("Hủy").performClick()
        inDialog("Tổng hạn mức: 420.000 đ").assertIsDisplayed()
        inDialog("Hủy").performClick()
        ui.onNode(hasText("Tổng hạn mức") and hasText("300.000 đ")).assertIsDisplayed()
        ui.onNodeWithText("Lập / sửa kế hoạch").performClick()
        inDialog("Du lịch (VND)").assertDoesNotExist()
    }

    @Test fun nextMonthCanIncludeSeveralNewCategoriesAndRetryWithoutLosingEdits() {
        val next = month.plusMonths(1)
        val defaults = budgetPlanDefaults(mapOf(food to 800_000L), emptyMap())
        var state by mutableStateOf(WalletSaveState())
        var attempts = 0
        ui.setContent { SmartPayTheme {
            BudgetPlanDialog(next, defaults, state, {}, { values ->
                attempts++
                assertEquals(800_000L, values[food])
                assertEquals(125_000L, values[trip])
                assertEquals(70_000L, values[SpendingCategory.custom("Sách")!!])
                state = WalletSaveState(error = "Thử lại")
            })
        } }
        inDialog("Ngân sách tháng 1/2027").assertIsDisplayed()
        add("Du lịch", "100000")
        inDialog("Du lịch (VND)").performTextReplacement("125000")
        add("Sách", "70000")
        inDialog("Tổng hạn mức: 995.000 đ").assertIsDisplayed()
        inDialog("Lưu kế hoạch").performClick()
        inDialog("Thử lại").assertIsDisplayed()
        inDialog("Lưu kế hoạch").performClick()
        ui.runOnIdle { assertEquals(2, attempts) }
    }
}
