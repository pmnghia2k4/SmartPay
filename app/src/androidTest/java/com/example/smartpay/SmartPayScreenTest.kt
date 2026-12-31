package com.example.smartpay

import androidx.compose.ui.test.assertIsDisplayed
import androidx.activity.ComponentActivity
import android.view.WindowManager
import android.os.Build
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.isToggleable
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTextInputSelection
import androidx.compose.ui.test.performTextClearance
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.pressKey
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.test.performTextReplacement
import androidx.compose.ui.test.hasScrollAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.isDialog
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import com.example.smartpay.data.SpendingCategory
import com.example.smartpay.data.Transaction
import com.example.smartpay.data.ProvisionalTransaction
import com.example.smartpay.data.WalletDatabase
import com.example.smartpay.data.WalletBalance
import com.example.smartpay.data.WalletSnapshot
import com.example.smartpay.data.expenseTotal
import com.example.smartpay.data.incomeTotal
import com.example.smartpay.data.spentIn
import com.example.smartpay.ui.SmartPayApp
import com.example.smartpay.ui.NotificationSettingsScreen
import com.example.smartpay.ui.NotificationSource
import com.example.smartpay.ui.BackupScreen
import com.example.smartpay.ui.BackupUiState
import com.example.smartpay.ui.WalletSaveState
import com.example.smartpay.ui.TransactionEntryDialog
import com.example.smartpay.data.BackupPreview
import com.example.smartpay.data.ImportSettings
import com.example.smartpay.notifications.ImportHealth
import com.example.smartpay.notifications.NotificationIntake
import com.example.smartpay.notifications.NotificationEnvelope
import com.example.smartpay.ui.theme.SmartPayTheme
import java.time.LocalDate
import java.time.YearMonth
import java.util.UUID
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Rule
import org.junit.Test
import org.junit.Before
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue

class SmartPayScreenTest {
    @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()

    @Test fun manualSuggestionNeedsAnExplicitChoiceToTrain() {
        val category = requireNotNull(SpendingCategory.custom("Học tập"))
        val day = LocalDate.now()
        val drafts = mutableListOf<com.example.smartpay.data.TransactionDraft>()
        compose.setContent { SmartPayTheme {
            TransactionEntryDialog(day, WalletSaveState(), {}, { drafts.add(it) }) {
                listOf(category, SpendingCategory.FOOD)
            }
        } }
        compose.onNodeWithText("Số tiền (VND)").performTextInput("85000")
        compose.onNodeWithText("Nội dung").performTextInput("Khoa hoc pha ca phe")
        compose.waitUntil(10_000) { compose.onAllNodes(hasText("Gợi ý: Học tập")).fetchSemanticsNodes().isNotEmpty() }
        compose.onNodeWithText("Mục đích chi khớp với ngân sách", substring = true).performScrollTo().assertIsDisplayed()
        compose.onNodeWithText("Lưu để kiểm tra").performClick()
        compose.runOnIdle { assertTrue(drafts.single().requiresReview(category, null)) }
        compose.onNodeWithText("Dùng gợi ý này").performScrollTo().performClick()
        compose.onNodeWithText("Lưu giao dịch").performClick()
        compose.runOnIdle {
            assertEquals(2, drafts.size)
            assertEquals(category, drafts.last().category)
            assertFalse(drafts.last().requiresReview(category, null))
        }
        compose.onNodeWithText("Nội dung").performScrollTo().performTextReplacement("GrabFood")
        compose.waitUntil(10_000) { compose.onAllNodes(hasText("Gợi ý: Ăn uống")).fetchSemanticsNodes().isNotEmpty() }
        compose.onNodeWithText("Lưu để kiểm tra").assertExists()
    }

    @OptIn(androidx.compose.ui.test.ExperimentalTestApi::class)
    @Test fun amountInputGroupsWhileEditingAndSavesDigitsOnly() {
        val day = LocalDate.of(2026, 12, 15)
        var saved: com.example.smartpay.data.TransactionDraft? = null
        compose.setContent { SmartPayTheme {
            TransactionEntryDialog(day, WalletSaveState(), {}, { saved = it })
        } }
        compose.onNodeWithText("Khoản thu").performClick()
        val field = compose.onNodeWithText("Số tiền (VND)")
        field.performTextInput("123")
        field.performTextInput("4")
        compose.onNodeWithText("1,234").assertIsDisplayed()
        field.performTextInput("567")
        compose.onNodeWithText("1,234,567").assertIsDisplayed()
        field.performTextInputSelection(TextRange(1))
        field.performTextInput("9")
        compose.onNodeWithText("19,234,567").assertIsDisplayed()
        field.performKeyInput { pressKey(Key.Backspace) }
        compose.onNodeWithText("1,234,567").assertIsDisplayed()
        field.performTextClearance()
        field.performTextInput("2,750,000")
        compose.onNodeWithText("2,750,000").assertIsDisplayed()
        compose.onNodeWithText("Nội dung").performTextInput("Thu nhập")
        compose.onNodeWithText("Lưu giao dịch").performClick()
        compose.runOnIdle { assertEquals(2_750_000L, saved?.amount) }
    }

    @Test fun expenseSuggestionRunsOfflineAndRespectsManualChoice() {
        val today = LocalDate.of(2026, 11, 28)
        val custom = requireNotNull(SpendingCategory.custom("Đi chơi"))
        var saved: com.example.smartpay.data.TransactionDraft? = null
        compose.setContent {
            SmartPayTheme {
                TransactionEntryDialog(today, WalletSaveState(), {}, { saved = it }) { SpendingCategory.entries + custom }
            }
        }
        compose.onNodeWithText("Số tiền (VND)").performTextInput("55000")
        compose.onNodeWithText("Nội dung").performTextInput("bun bo buoi trua")
        compose.waitUntil(10_000) { compose.onAllNodes(hasText("Gợi ý: Ăn uống")).fetchSemanticsNodes().isNotEmpty() }
        compose.onNodeWithText("Gợi ý: Ăn uống").performScrollTo().performClick()
        compose.onNodeWithText("Đi chơi").performClick()
        compose.onNodeWithText("Nội dung").performTextReplacement("ve xe buyt")
        compose.onNodeWithText("Danh mục: Đi chơi").assertExists()
        compose.onNodeWithText("Lưu giao dịch").performClick()
        compose.runOnIdle {
            assertEquals(custom, saved?.category)
            assertEquals(55_000L, saved?.amount)
        }
    }

    @Test fun personalSuggestionExplainsItselfAndCanBeOverridden() {
        val today = LocalDate.of(2026, 12, 15)
        val history = listOf(Transaction(1, "Cà phê Ven Hồ", 50_000L, today, SpendingCategory.TRANSPORT))
        compose.setContent { SmartPayTheme {
            TransactionEntryDialog(today, WalletSaveState(), {}, {}, history = history) {
                listOf(SpendingCategory.TRANSPORT, SpendingCategory.FOOD)
            }
        } }
        compose.onNodeWithText("Nội dung").performTextInput("ca phe ven ho")
        compose.waitUntil(10_000) { compose.onAllNodes(hasText("Gợi ý: Di chuyển")).fetchSemanticsNodes().isNotEmpty() }
        compose.onNodeWithText("Dựa trên 1 khoản chi tương tự bạn đã xác nhận.").performScrollTo().assertIsDisplayed()
        compose.onNodeWithText("Gợi ý: Di chuyển").performScrollTo().performClick()
        compose.onNodeWithText("Ăn uống").performClick()
        compose.onNodeWithText("Danh mục: Ăn uống").assertExists()
        compose.onNodeWithText("Dựa trên 1 khoản chi tương tự bạn đã xác nhận.").assertDoesNotExist()
    }

    @Test fun monthEndForecastExplainsProjectedOverspending() {
        val today = LocalDate.of(2026, 12, 15)
        val history = List(15) { Transaction(it.toLong() + 1, "Cơm trưa", 100_000L,
            today.minusDays(it.toLong()), SpendingCategory.FOOD) }
        compose.setContent { SmartPayTheme {
            SmartPayApp(history, {}, { _, _ -> }, today = today, budgets = mapOf(SpendingCategory.FOOD to 2_000_000L))
        } }
        compose.onNodeWithText("Ngân sách", useUnmergedTree = true).performClick()
        compose.onNodeWithText("Gợi ý chi tiêu").performClick()
        compose.onNodeWithText("Dự báo cuối tháng").assertIsDisplayed()
        compose.onNodeWithText("3.100.000 đ").assertIsDisplayed()
        compose.onNodeWithText("Có thể vượt hạn mức từ ngày 21, cuối tháng vượt khoảng 1.100.000 đ.")
            .performScrollTo().assertIsDisplayed()
        compose.onNodeWithText("Cách tính dự báo").performScrollTo().performClick()
        compose.onNodeWithText("Có chi tiêu trong 15/15 ngày", substring = true).performScrollTo().assertIsDisplayed()
    }

    @Before fun keepTestActivityVisible() {
        compose.runOnUiThread {
            compose.activity.window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
            // Test fixture activity only: avoid OEM screen sleep interrupting Compose assertions.
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O_MR1) {
                compose.activity.setTurnScreenOn(true)
                compose.activity.setShowWhenLocked(true)
            }
        }
    }

    @Test fun emptyWalletShowsNoDemoTransactions() {
        compose.setContent { SmartPayTheme { SmartPayApp(emptyList(), {}, { _, _ -> }) } }
        compose.onNodeWithText("Giao dịch", useUnmergedTree = true).performClick()
        compose.onNodeWithText("Chưa có giao dịch").assertIsDisplayed()
    }

    @Test fun budgetAdvicePreviewsDailyGoalAndOnlyTransfersAfterApply() {
        val day = LocalDate.of(2026, 12, 25)
        var saved = 0
        val food = SpendingCategory.FOOD
        val shop = SpendingCategory.SHOPPING
        var budgets by mutableStateOf(mapOf(food to 1_400_000L, shop to 500_000L))
        var state by mutableStateOf(WalletSaveState())
        compose.setContent { SmartPayTheme {
            val rows = listOf(Transaction(1, "Chi", 1_260_000L, day, food))
            SmartPayApp(rows, {}, { _, _ -> },
                walletSnapshot = WalletSnapshot(rows, budgets, balanceHistory = listOf(WalletBalance(0).checkpoint(2_000_000L, true)), loaded = true),
                budgets = budgets, today = day, saveState = state, onClearSaveState = { state = WalletSaveState() },
                onApplyBudgetTransfer = {
                    assertEquals(70_000L, it.amount)
                    saved++
                    budgets = mapOf(food to it.to.limit + it.amount, shop to it.from.limit - it.amount)
                    state = WalletSaveState(completed = true, message = "Đã áp dụng")
                })
        } }
        compose.onNodeWithText("Ngân sách", useUnmergedTree = true).performClick()
        fun openGoal() {
            compose.onNodeWithText("Gợi ý chi tiêu").performClick()
            compose.onNodeWithText("91.428 đ/ngày").assertIsDisplayed()
            compose.onNodeWithText("Mức muốn chi mỗi ngày (đ)").assertDoesNotExist()
            compose.onNodeWithText("Chia lại ngân sách").performClick()
            compose.onNodeWithText("Hiện còn 20.000 đ/ngày cho mục này.").assertExists()
            compose.onNodeWithText("Mức muốn chi mỗi ngày (đ)").performTextReplacement("30000")
            compose.onNodeWithText("30,000").assertExists()
            compose.onNodeWithText("+70.000 đ").assertExists()
            compose.onNodeWithText("−70.000 đ").assertExists()
            compose.onNodeWithText("500.000 đ → 430.000 đ").assertExists()
            compose.onNodeWithText("1.400.000 đ → 1.470.000 đ").assertExists()
        }
        openGoal()
        compose.onNodeWithContentDescription("Quay lại").performClick()
        compose.onNodeWithContentDescription("Quay lại").performClick()
        compose.runOnIdle { assertEquals(0, saved) }
        openGoal()
        compose.onNodeWithText("Áp dụng").performScrollTo().performClick()
        compose.onNode(hasText("Tổng hạn mức") and hasText("1.900.000 đ")).assertExists()
        compose.runOnIdle { assertEquals(1, saved); assertEquals(1_470_000L, budgets[food]) }
    }

    @Test fun budgetAtNinetyPercentShowsWarning() {
        // Fixtures stay inside this test activity and are never written to the app database.
        compose.setContent {
            SmartPayTheme {
                SmartPayApp(listOf(Transaction(1, "Test expense", 100_000, LocalDate.now(), SpendingCategory.FOOD)),
                    {}, { _, _ -> }, budgets = mapOf(SpendingCategory.FOOD to 1_000_000L),
                    provisionalTransactions = listOf(ProvisionalTransaction("pending", 800_000, LocalDate.now(), SpendingCategory.FOOD, false)))
            }
        }
        compose.onNodeWithText("Ngân sách", useUnmergedTree = true).performClick()
        compose.onNode(hasText("Đã chi tháng này") and hasText("900.000 đ")).assertIsDisplayed()
        compose.onNode(hasScrollAction()).performScrollToNode(hasText("Sắp hết · Còn 100.000 đ"))
        compose.onNodeWithText("Sắp hết · Còn 100.000 đ").assertIsDisplayed()
        compose.onNodeWithText("Sửa hạn mức").performScrollTo().performClick()
        compose.onNodeWithText("1,000,000").assertIsDisplayed()
        compose.onNodeWithText("Hạn mức tháng này (VND)").performTextReplacement("1.500.000 đ")
        compose.onNodeWithText("1,500,000").assertIsDisplayed()
    }

    @Test fun createNamedBudgetAndAssignExistingPayment() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val dbName = "budget-ui-${UUID.randomUUID()}.db"
        val day = LocalDate.now()
        val month = YearMonth.from(day).toString()
        try {
            WalletDatabase(context, dbName).use { db ->
                db.setBudget(month, SpendingCategory.OTHER, 50_000) // Limit saved by an older app version.
                db.insert(Transaction(0, "Tiền vé", 90_000, day, SpendingCategory.OTHER))
                var wallet by mutableStateOf(db.snapshot(month))
                var saveState by mutableStateOf(WalletSaveState())
                compose.setContent { SmartPayTheme {
                    SmartPayApp(wallet.transactions, {}, { id, category ->
                        db.confirmCategory(id, category)
                        wallet = db.snapshot(month)
                    }, budgets = wallet.budgets, today = day, saveState = saveState, onClearSaveState = { saveState = WalletSaveState() },
                        onCreateBudget = { selectedMonth, category, amount ->
                            db.createBudget(selectedMonth.toString(), category, amount)
                            wallet = db.snapshot(month)
                            saveState = WalletSaveState(completed = true, message = "Đã lưu")
                        })
                } }
                fun openBudget() = compose.onNodeWithText("Ngân sách", useUnmergedTree = true).performClick()
                openBudget()
                compose.onNode(hasText("Tổng hạn mức") and hasText("0 đ")).assertIsDisplayed()
                compose.onNode(hasText("Đã chi tháng này") and hasText("90.000 đ")).assertIsDisplayed()
                compose.onNodeWithText("Lập / sửa kế hoạch").performClick()
                compose.onNodeWithText("Khác (VND)").assertDoesNotExist()
                compose.onNodeWithText("Hủy").performClick()
                compose.onNodeWithText("Thêm ngân sách").performClick()
                compose.onNodeWithText("Tạo ngân sách").assertIsNotEnabled()
                compose.onNodeWithText("Tên ngân sách").performTextInput("ăn uống")
                compose.onNodeWithText("Hạn mức (VND)").performTextInput("100000")
                compose.onNodeWithText("100,000").assertExists()
                compose.onNodeWithText("Tạo ngân sách").assertIsNotEnabled()
                compose.onNodeWithText("Tên ngân sách").performTextReplacement("Du lịch")
                compose.onNodeWithText("Tạo ngân sách").performClick()
                compose.onNodeWithText("Ngân sách vượt số dư ví").assertDoesNotExist()
                compose.onNode(hasText("Tổng hạn mức") and hasText("100.000 đ")).assertIsDisplayed()
                compose.onNodeWithText("Thêm ngân sách").performClick()
                compose.onNodeWithText("Tên ngân sách").performTextInput("DU LỊCH")
                compose.onNodeWithText("Tên này đã có trong tháng. Hãy chọn tên khác.").assertExists()
                compose.onNodeWithText("Hủy").performClick()
                compose.onNodeWithText("Giao dịch", useUnmergedTree = true).performClick()
                compose.onNodeWithText("Tiền vé").performClick()
                compose.onNode(hasText("Chọn danh mục") and hasAnyAncestor(isDialog())).performClick()
                compose.onNode(hasText("Khác") and hasAnyAncestor(isDialog())).assertDoesNotExist()
                compose.onNodeWithText("Du lịch").performClick()
                compose.onNodeWithText("Lưu thay đổi").performClick()
                openBudget()
                compose.onNode(hasScrollAction()).performScrollToNode(hasText("Sắp hết · Còn 10.000 đ"))
                compose.onNodeWithText("Sắp hết · Còn 10.000 đ").assertIsDisplayed()
            }
            WalletDatabase(context, dbName).use { reopened ->
                val wallet = reopened.snapshot(month)
                val trip = requireNotNull(SpendingCategory.custom("Du lịch"))
                assertEquals(100_000L, wallet.budgets[trip])
                assertEquals(90_000L, wallet.transactions.spentIn(trip))
                assertEquals(0L, wallet.transactions.spentIn(SpendingCategory.OTHER))
                assertEquals(90_000L, wallet.transactions.expenseTotal())
            }
        } finally { context.deleteDatabase(dbName) }
    }

    @Test fun homeSummaryIsJustAButtonEvenWhenNearLimit() {
        val day = LocalDate.of(2026, 12, 15)
        val row = Transaction(1, "Bữa trưa", 95_000, day, SpendingCategory.FOOD)
        compose.setContent { SmartPayTheme {
            SmartPayApp(listOf(row), {}, { _, _ -> }, today = day, budgets = mapOf(SpendingCategory.FOOD to 100_000L))
        } }
        compose.onNodeWithText("Xem tổng kết tháng").assertIsDisplayed()
        compose.onNodeWithText("Xem lại khoản chi gần hạn mức").assertDoesNotExist()
        compose.onNodeWithText("Xem các khoản đã chi trước khi quyết định điều chỉnh", substring = true).assertDoesNotExist()
        compose.onNodeWithText("Xem tổng kết tháng").performClick()
        compose.onNodeWithText("Chi tiêu: 95.000 đ").assertIsDisplayed()
    }

    @Test fun homeCategoryReviewOffersOnlyReviewAndMonthlySummary() {
        val day = LocalDate.of(2026, 12, 15)
        val row = Transaction(1, "Bữa trưa", 40_000, day, needsReview = true)
        compose.setContent { SmartPayTheme {
            SmartPayApp(listOf(row), {}, { _, _ -> }, today = day, budgets = mapOf(SpendingCategory.FOOD to 500_000L))
        } }
        compose.onNodeWithText("Xác nhận danh mục chi tiêu").performScrollTo().assertIsDisplayed()
        compose.onNodeWithText("Ghi thu / chi").assertDoesNotExist()
        compose.onNodeWithText("Ghi từ thông báo ngân hàng (tùy chọn)").assertDoesNotExist()
        compose.onNodeWithText("Tổng kết").performScrollTo().performClick()
        compose.onNodeWithText("Tổng kết tháng").assertIsDisplayed()
        compose.onNodeWithText("Chi tiêu: 40.000 đ").assertIsDisplayed()
        compose.onNodeWithText("Quay lại").performClick()
        compose.onNodeWithText("Kiểm tra danh mục").performScrollTo().performClick()
        compose.onNodeWithText("Cần kiểm tra").assertIsSelected()
        compose.onNodeWithText("Bữa trưa").performScrollTo().assertIsDisplayed()
    }

    @Test fun reviewBannerFiltersAndInlineClassificationPersistsWithoutChangingMoney() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val name = "category-ui-${UUID.randomUUID()}.db"
        val database = WalletDatabase(context, name)
        val day = LocalDate.of(2026, 11, 18)
        val month = YearMonth.from(day).toString()
        try {
            database.setBudget(month, SpendingCategory.FOOD, 100_000)
            database.setBudget(month, SpendingCategory.TRANSPORT, 100_000)
            database.insert(Transaction(0, "Lương đã ghi", 200_000, day, isIncome = true))
            database.insert(Transaction(0, "Tiền nhà đã phân loại", 70_000, day, SpendingCategory.HOUSING))
            database.insert(Transaction(0, "Khoản gợi ý ăn uống", 30_000, day, SpendingCategory.FOOD, needsReview = true))
            database.insert(Transaction(0, "Khoản chưa phân loại", 50_000, day, needsReview = true))
            var snapshot by mutableStateOf(database.snapshot(month))
            val unknownId = snapshot.transactions.first { it.category == null && !it.isIncome }.id
            val suggestedId = snapshot.transactions.first { it.category == SpendingCategory.FOOD }.id
            val original = snapshot.transactions
            compose.setContent { SmartPayTheme {
                SmartPayApp(snapshot.transactions, {}, { id, category ->
                    database.confirmCategory(id, category)
                    snapshot = database.snapshot(month)
                }, today = day, budgets = snapshot.budgets)
            } }
            compose.onNodeWithText("Giao dịch", useUnmergedTree = true).performClick()
            compose.onNodeWithText("2 giao dịch cần kiểm tra danh mục").performScrollTo().performClick()
            compose.onNodeWithText("Cần kiểm tra").assertIsSelected()
            compose.onNodeWithText("Lương đã ghi").assertDoesNotExist()
            compose.onNodeWithText("Tiền nhà đã phân loại").assertDoesNotExist()
            fun confirm(id: Long) = compose.onNode(hasText("Xác nhận danh mục") and hasAnyAncestor(hasTestTag("review_transaction_$id")))
            confirm(unknownId).performScrollTo().assertIsNotEnabled()
            compose.onNodeWithText("Chọn danh mục").performScrollTo().performClick()
            compose.onNodeWithText("Di chuyển").performClick()
            compose.runOnIdle { assertTrue(database.snapshot(month).transactions.first { it.id == unknownId }.needsReview) }
            confirm(unknownId).performScrollTo().performClick()
            compose.onNodeWithText("1 giao dịch cần kiểm tra danh mục").performScrollTo().assertIsDisplayed()
            compose.onNodeWithText("Khoản chưa phân loại").assertDoesNotExist()
            compose.onNode(hasTestTag("transaction_list")).performScrollToNode(hasTestTag("review_transaction_$suggestedId"))
            confirm(suggestedId).performScrollTo().performClick()
            compose.onNodeWithText("Không còn khoản cần kiểm tra trong phạm vi này.").performScrollTo().assertIsDisplayed()
            compose.runOnIdle {
                val saved = database.snapshot(month).transactions
                assertEquals(original.size, saved.size)
                assertEquals(original.incomeTotal(), saved.incomeTotal())
                assertEquals(original.expenseTotal(), saved.expenseTotal())
                assertEquals(50_000L, saved.spentIn(SpendingCategory.TRANSPORT))
                assertEquals(30_000L, saved.spentIn(SpendingCategory.FOOD))
                assertTrue(saved.none { it.needsReview })
                assertEquals(original.associate { it.id to it.date }, saved.associate { it.id to it.date })
            }
            compose.onNodeWithText("Xem tất cả giao dịch").assertDoesNotExist()
            compose.onNodeWithText("Tiếp tục xem tổng kết").assertDoesNotExist()
            compose.onNodeWithText("Xem tổng kết tháng").performScrollTo().performClick()
            compose.onNodeWithText("Tổng kết tháng").assertIsDisplayed()
            compose.onNodeWithText("Quay lại").performClick()
            compose.onNodeWithText("Tất cả").performClick()
            compose.onNodeWithText("Tất cả").assertIsSelected()
            compose.onNodeWithText("Khoản chưa phân loại").performScrollTo().assertIsDisplayed()
            compose.onNodeWithText("Trang chủ", useUnmergedTree = true).performClick()
            compose.onNodeWithText("Xem tổng kết tháng").performScrollTo().assertIsDisplayed()
            compose.onNodeWithText("Xem kết quả để lên kế hoạch tiếp").assertDoesNotExist()
            compose.onNodeWithText("Kiểm tra thu chi, danh mục và hạn mức tháng này", substring = true).assertDoesNotExist()
            compose.onNodeWithText("Kiểm tra danh mục").assertDoesNotExist()
            compose.onNodeWithText("Ghi thu / chi").assertDoesNotExist()
            compose.onNodeWithText("Tổng kết").assertDoesNotExist()
            compose.onNodeWithText("Ghi từ thông báo ngân hàng (tùy chọn)").assertDoesNotExist()
            compose.onNodeWithText("Xem tổng kết tháng").performClick()
            compose.onNodeWithText("Chi tiêu: 150.000 đ").assertIsDisplayed()
            database.close()
            WalletDatabase(context, name).use { reopened ->
                val saved = reopened.snapshot(month).transactions.first { it.id == unknownId }
                assertEquals(SpendingCategory.TRANSPORT, saved.category)
                assertFalse(saved.needsReview)
            }
        } finally { database.close(); context.deleteDatabase(name) }
    }

    @Test fun categoryReviewFollowsBudgetEditsAndDropsStaleSuggestions() {
        val day = LocalDate.of(2026, 12, 15)
        val trip = requireNotNull(SpendingCategory.custom("Đi biển"))
        val row = Transaction(8, "Khoản thẻ", 34_000, day, SpendingCategory.FOOD, needsReview = true, personalMatches = 1)
        var budgets by mutableStateOf(mapOf(SpendingCategory.FOOD to 0L))
        compose.setContent { SmartPayTheme {
            SmartPayApp(listOf(row), {}, { _, _ -> error("A removed category cannot be confirmed") },
                budgets = budgets, today = day, budgetHistory = mapOf("2026-11" to mapOf(SpendingCategory.FOOD to 100_000L)))
        } }
        compose.onNodeWithText("Giao dịch", useUnmergedTree = true).performClick()
        compose.onNodeWithText("1 giao dịch cần kiểm tra danh mục").performClick()
        compose.onNodeWithText("Tháng 12/2026 chưa có danh mục nào được đặt hạn mức.").performScrollTo().assertIsDisplayed()
        compose.onNodeWithText("Chọn danh mục").assertDoesNotExist()
        compose.onNodeWithText("Xác nhận danh mục").assertDoesNotExist()
        compose.onNodeWithText("Khoản thẻ").performScrollTo().performClick()
        compose.onNodeWithText("Ăn uống").assertDoesNotExist()
        compose.onNodeWithText("Xác nhận danh mục").assertDoesNotExist()
        compose.onNodeWithText("Đóng").performClick()
        compose.runOnIdle { budgets = budgets + (trip to 200_000L) }
        compose.onNodeWithText("Xác nhận danh mục").assertIsNotEnabled()
        compose.onNodeWithText("Chọn danh mục").performScrollTo().performClick()
        listOf("Ăn uống", "Nhà ở", "Mua sắm", "Di chuyển", "Khác").forEach { compose.onNodeWithText(it).assertDoesNotExist() }
        compose.onNodeWithText("Đi biển").performClick()
        compose.runOnIdle { budgets = mapOf(trip to 0L) }
        compose.onNodeWithText("Đi biển").assertDoesNotExist()
        compose.onNodeWithText("Xác nhận danh mục").assertDoesNotExist()
        compose.onNodeWithText("Mở ngân sách").performScrollTo().performClick()
        compose.onNodeWithText("Thêm ngân sách").assertIsDisplayed()
    }

    @Test fun manualExpenseWithoutBudgetHasNoTemplateAndCanBeRecorded() {
        val day = LocalDate.of(2026, 12, 15)
        var saved: com.example.smartpay.data.TransactionDraft? = null
        compose.setContent { SmartPayTheme {
            TransactionEntryDialog(day, WalletSaveState(), {}, { saved = it })
        } }
        compose.onNodeWithText("Số tiền (VND)").performTextInput("55000")
        compose.onNodeWithText("Nội dung").performTextInput("bun bo buoi trua")
        compose.onNodeWithText("Tháng 12/2026 chưa có danh mục nào được đặt hạn mức.").performScrollTo().assertIsDisplayed()
        compose.onNodeWithText("Gợi ý: Ăn uống").assertDoesNotExist()
        compose.onNodeWithText("Chọn danh mục").assertDoesNotExist()
        compose.onNodeWithText("Lưu giao dịch").performClick()
        compose.runOnIdle {
            assertEquals(55_000L, saved?.amount)
            assertTrue(saved?.category == null)
        }
    }

    @Test fun inlineCategorySelectionWaitsForPersistedDataBeforeRemovingTheRow() {
        val row = Transaction(7, "Khoản cần xác nhận", 50_000, LocalDate.now(), needsReview = true)
        var saved by mutableStateOf(listOf(row))
        var calls = 0
        compose.setContent { SmartPayTheme {
            SmartPayApp(saved, {}, { id, category ->
                assertEquals(row.id, id)
                assertEquals(SpendingCategory.SHOPPING, category)
                calls++ // Simulate an asynchronous write; no committed snapshot yet.
            }, budgets = mapOf(SpendingCategory.SHOPPING to 100_000L))
        } }
        compose.onNodeWithText("Giao dịch", useUnmergedTree = true).performClick()
        compose.onNodeWithText("1 giao dịch cần kiểm tra danh mục").performScrollTo().performClick()
        compose.onNodeWithText("Chọn danh mục").performScrollTo().performClick()
        compose.onNodeWithText("Mua sắm").performClick()
        compose.onNodeWithText("Xác nhận danh mục").performScrollTo().performClick()
        compose.onNodeWithText("Khoản cần xác nhận").performScrollTo().assertIsDisplayed()
        compose.runOnIdle {
            assertEquals(1, calls)
            saved = listOf(row.copy(category = SpendingCategory.SHOPPING, needsReview = false))
        }
        compose.onNodeWithText("Không còn khoản cần kiểm tra trong phạm vi này.").performScrollTo().assertIsDisplayed()
    }

    @Test fun homeAndMonthlySummaryIncludeUnclassifiedAndProvisionalAmountsWithoutDoubleCounting() {
        val day = LocalDate.of(2026, 11, 18)
        var saved by mutableStateOf(listOf(Transaction(1, "Chưa phân loại", 50_000, day, needsReview = true)))
        val old = ProvisionalTransaction("old", 1_000_000, day.minusMonths(1), null, false)
        var provisional by mutableStateOf(listOf(ProvisionalTransaction("expense", 25_000, day, null, false),
            ProvisionalTransaction("income", 100_000, day, null, true), old))
        compose.setContent { SmartPayTheme {
            SmartPayApp(saved, {}, { _, _ -> }, today = day, provisionalTransactions = provisional)
        } }
        compose.onNodeWithText("75.000 đ").assertIsDisplayed()
        compose.onNodeWithText("100.000 đ").assertIsDisplayed()
        compose.onNodeWithText("25.000 đ").assertIsDisplayed()
        compose.onNodeWithText("Đã gồm 2 khoản tạm tính").assertIsDisplayed()
        compose.runOnIdle {
            saved = saved + listOf(Transaction(2, "Confirmed expense", 25_000, day, SpendingCategory.FOOD),
                Transaction(3, "Confirmed income", 100_000, day, isIncome = true))
            provisional = listOf(old)
        }
        compose.onNodeWithText("Đã gồm 2 khoản tạm tính").assertDoesNotExist()
        compose.onNodeWithText("75.000 đ").assertIsDisplayed()
        compose.onNodeWithText("100.000 đ").assertIsDisplayed()
        compose.onNodeWithText("Tổng kết").performScrollTo().performClick()
        compose.onNodeWithText("Chi tiêu: 75.000 đ").assertIsDisplayed()
        compose.onNodeWithText("Thu nhập: 100.000 đ").assertIsDisplayed()
        compose.onNodeWithText("‹ Tháng trước").performClick()
        compose.onNodeWithText("Chi tiêu: 1.000.000 đ").assertIsDisplayed()
        compose.onNodeWithText("Đã gồm 1 khoản tạm tính").assertIsDisplayed()
    }

    @Test fun provisionalTotalLinkOpensNotificationReview() {
        compose.setContent { SmartPayTheme {
            SmartPayApp(emptyList(), {}, { _, _ -> },
                provisionalTransactions = listOf(ProvisionalTransaction("review", 50_000, LocalDate.now(), null, false)))
        } }
        compose.onNodeWithText("Đã gồm 1 khoản tạm tính").performClick()
        compose.onNodeWithText("Chi tiết ghi nhận").assertIsDisplayed().performClick()
        compose.onNodeWithText("Kiểm tra & khôi phục").performScrollTo().assertIsDisplayed()
    }

    @Test fun pastDisconnectDoesNotShowWarningButCurrentIssuesRemainVisible() {
        var connected by mutableStateOf(false)
        var settings by mutableStateOf(ImportSettings(enabled = true, lastDisconnectedAt = 1L))
        var health by mutableStateOf(ImportHealth())
        compose.setContent { SmartPayTheme {
            SmartPayApp(emptyList(), {}, { _, _ -> }, importSettings = settings,
                accessGranted = true, listenerConnected = connected, importHealth = health)
        } }
        val waiting = "Đang chờ kết nối thông báo · Kiểm tra ghi nhận"
        compose.onNodeWithText(waiting).assertIsDisplayed()
        compose.runOnIdle { connected = true }
        compose.onNodeWithText(waiting).assertDoesNotExist()
        compose.onNodeWithText("Kết nối từng bị ngắt", substring = true).assertDoesNotExist()
        compose.onNodeWithText("Kiểm tra ghi nhận trước").assertDoesNotExist()
        compose.runOnIdle { health = ImportHealth(pending = 1, review = 2) }
        compose.onNodeWithText("Kiểm tra ghi nhận · 1 chờ lưu · 2 cần kiểm tra").assertIsDisplayed()
        compose.runOnIdle { settings = settings.copy(captureFailure = true) }
        compose.onNodeWithText("Có thông báo chưa lưu được · Kiểm tra ghi nhận").assertIsDisplayed()
    }

    @Test fun healthScreenOffersRecoveryAndReviewNeedsExplicitConfirmation() {
        var recoveries = 0
        var saved = 0
        val entry = NotificationIntake.prepare(NotificationEnvelope("test.bank", "group", System.currentTimeMillis(), System.currentTimeMillis(),
            lines = listOf("TK123 -50000 VND"), isGroupSummary = true), "Test Bank").single()
        compose.setContent {
            SmartPayTheme {
                NotificationSettingsScreen(ImportSettings(enabled = true, packages = setOf("test.bank"), lastDisconnectedAt = 1L), emptyList(), true, true,
                    { _, _ -> }, {}, {}, {}, health = ImportHealth(received = 1, review = 1, attention = listOf(entry)),
                    onRecover = { recoveries++ }, onResolve = { _, amount, _, _, _ -> if (amount == 50_000L) saved++ })
            }
        }
        compose.onNodeWithText("Xem 1 mục cần kiểm tra").assertIsDisplayed()
        compose.onNodeWithText("Kết nối từng bị ngắt", substring = true).assertDoesNotExist()
        compose.onNodeWithText("Tôi đã đối chiếu lịch sử ngân hàng").assertDoesNotExist()
        compose.onNodeWithText("Kiểm tra & khôi phục").assertDoesNotExist()
        compose.onNodeWithText("Chi tiết ghi nhận").performClick()
        compose.onNodeWithText("Ngắt kết nối lúc", substring = true).performScrollTo().assertIsDisplayed()
        compose.onNodeWithText("Kiểm tra & khôi phục").performScrollTo().performClick()
        compose.runOnIdle { assertEquals(1, recoveries) }
        compose.onNodeWithText("Chi tiết ghi nhận").performScrollTo().performClick()
        compose.onNodeWithText("Lần xử lý gần nhất").assertDoesNotExist()
        compose.onNodeWithText("Xem 1 mục cần kiểm tra").performScrollTo().performClick()
        compose.onNodeWithText("Kiểm tra mục này").performScrollTo().performClick()
        compose.onNodeWithText("50,000").assertExists()
        compose.onNodeWithText("Ghi khoản này").assertIsNotEnabled()
        compose.onNode(isToggleable() and hasAnyAncestor(isDialog())).performScrollTo().performClick()
        compose.onNodeWithText("Ghi khoản này").performClick()
        compose.runOnIdle { assertEquals(1, saved) }
    }

    @Test fun compactBankSetupRequiresASelectedSourceAndConsent() {
        var settings by mutableStateOf(ImportSettings())
        var permissionRequests = 0
        compose.setContent { SmartPayTheme {
            NotificationSettingsScreen(settings, listOf(NotificationSource("qa.bank", "Bank QA")), false, false,
                onSelectSource = { name, selected ->
                    settings = settings.copy(packages = if (selected) settings.packages + name else settings.packages - name)
                }, onSetEnabled = { settings = settings.copy(enabled = it) }, onOpenSettings = { permissionRequests++ }, onBack = {})
        } }
        compose.onNodeWithText("Tìm tên ứng dụng").assertDoesNotExist()
        compose.onNodeWithText("Ghi tự động").performClick()
        compose.onNodeWithText("Tiếp tục").assertIsNotEnabled()
        compose.onNodeWithText("Tìm tên ứng dụng").performTextInput("QA")
        compose.onNodeWithText("Bank QA").performClick()
        compose.onNodeWithText("Tiếp tục").performClick()
        compose.onNodeWithText("Hủy").performClick()
        compose.runOnIdle { assertFalse(settings.enabled); assertEquals(0, permissionRequests) }
        compose.onNodeWithText("Ghi tự động").performClick()
        compose.onNodeWithText("Đồng ý và cấp quyền").performClick()
        compose.runOnIdle { assertTrue(settings.enabled); assertEquals(1, permissionRequests) }
        compose.onNodeWithText("Cấp quyền trong Android").assertIsDisplayed()
        compose.onNodeWithText("Ghi tự động").performClick()
        compose.runOnIdle { assertFalse(settings.enabled) }
    }

    @Test fun bankReviewShowsTheLinkedWalletAmountAndSavedHistory() {
        val foreign = NotificationIntake.prepare(NotificationEnvelope("test.bank", "foreign", 1000, 1000,
            text = "Visa card purchase -5 USD. RRN: 123456789012"), "Test Bank").single()
        val linked = foreign.copy(bookedAmount = 127_500L)
        compose.setContent { SmartPayTheme {
            NotificationSettingsScreen(ImportSettings(), emptyList(), false, false, { _, _ -> }, {}, {}, {},
                health = ImportHealth(saved = 1, review = 1, attention = listOf(linked), recentSaved = listOf(linked)))
        } }
        compose.onNodeWithText("Đã ghi").performClick()
        compose.onNodeWithText("−127.500 đ").performScrollTo().assertIsDisplayed()
        compose.onNodeWithText("Xem 1 mục cần kiểm tra").performScrollTo().performClick()
        compose.onNodeWithText("Kiểm tra mục này").performScrollTo().performClick()
        compose.onNode(hasText("Đã ghi trong ví: −127.500 đ") and hasAnyAncestor(isDialog())).performScrollTo().assertIsDisplayed()
        compose.onNodeWithText("127500").performScrollTo().assertIsDisplayed()
        compose.onNodeWithText("Ghi khoản này").assertIsNotEnabled()
    }

    @Test fun backupRestoreNeedsPreviewConfirmation() {
        var restored = 0
        compose.setContent { SmartPayTheme {
            BackupScreen(BackupUiState(preview = BackupPreview(1_795_000_000_000L, 12, 3, 15, 2)),
                {}, {}, { restored++ }, {}, {})
        } }
        compose.onNodeWithText("Khôi phục bản sao này").performScrollTo().assertIsNotEnabled()
        compose.onNode(isToggleable()).performScrollTo().performClick()
        compose.onNodeWithText("Khôi phục bản sao này").performScrollTo().performClick()
        compose.runOnIdle { assertEquals(1, restored) }
    }

    @Test fun planRecordAndReviewFormAConnectedJourney() {
        var budgets by mutableStateOf<Map<SpendingCategory, Long>>(emptyMap())
        var rows by mutableStateOf<List<Transaction>>(emptyList())
        var state by mutableStateOf(WalletSaveState())
        val day = LocalDate.of(2026, 11, 18)
        compose.setContent { SmartPayTheme {
            SmartPayApp(rows, onAddTransaction = { draft ->
                rows = listOf(Transaction(1, draft.title, draft.amount, draft.date, draft.category, draft.income))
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
        compose.onNodeWithText("Lưu giao dịch").performClick()
        compose.onNodeWithText("Xem tổng kết tháng").performScrollTo().performClick()
        compose.onNodeWithText("Chi tiêu: 50.000 đ").assertIsDisplayed()
        compose.onNode(hasScrollAction()).performScrollToNode(hasText("Lập ngân sách tháng 12/2026"))
        compose.onNodeWithText("Lập ngân sách tháng 12/2026").performClick()
        compose.onNodeWithText("Ngân sách tháng 12/2026").assertIsDisplayed()
    }

    @Test fun failedSaveKeepsManualEntryVisibleForRetry() {
        var state by mutableStateOf(WalletSaveState())
        var calls = 0
        compose.setContent { SmartPayTheme {
            TransactionEntryDialog(LocalDate.now(), state, {}, {
                calls++; state = WalletSaveState(error = "Chưa lưu được, hãy thử lại.")
            })
        } }
        compose.onNodeWithText("Khoản thu").performClick()
        compose.onNodeWithText("Số tiền (VND)").performTextInput("5000000")
        compose.onNodeWithText("Nội dung").performTextInput("Tiền lương")
        compose.onNodeWithText("Lưu giao dịch").performClick()
        compose.onNodeWithText("Chưa lưu được, hãy thử lại.").performScrollTo().assertIsDisplayed()
        compose.onNodeWithText("Tiền lương").performScrollTo().assertIsDisplayed()
        compose.runOnIdle { assertEquals(1, calls); state = WalletSaveState(saving = true) }
        compose.onNodeWithText("Đang lưu…").assertIsNotEnabled()
    }
}
