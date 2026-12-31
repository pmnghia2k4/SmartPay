package com.example.smartpay

import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import com.example.smartpay.data.*
import com.example.smartpay.ui.*
import com.example.smartpay.ui.theme.SmartPayTheme
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import java.time.LocalDate

class TransactionChangesScreenTest {
    @get:Rule val ui = createComposeRule()
    private val today = LocalDate.now()
    private val debit = Transaction(1, "Chuyển từ A", 101000, today)
    private val credit = Transaction(2, "Nhận tại B", 100000, today, isIncome = true)
    private val rows = mutableStateOf(listOf(debit, credit))
    private var saved: TransactionChange? = null

    private fun open() {
        ui.setContent { SmartPayTheme {
            SmartPayApp(rows.value, {}, { _, _ -> }, today = today, onChangeTransaction = { saved = it })
        } }
        ui.onNodeWithText("Giao dịch", useUnmergedTree = true).performClick()
        ui.onNodeWithText(debit.title).performClick()
    }

    @Test fun explicitFeeAndSelectedCounterpartRequired() {
        open()
        ui.onNodeWithText("Ghép chuyển nội bộ").performScrollTo().performClick()
        ui.onNodeWithText("Xác nhận ghép").assertIsNotEnabled()
        ui.onNodeWithText("Phí gộp trong tiền chuyển (VND)").performTextInput("1000")
        ui.onNodeWithText("Xác nhận ghép").assertIsNotEnabled()
        ui.onNode(hasAnyAncestor(isDialog()) and hasScrollAction()).performScrollToNode(hasText(credit.title))
        ui.onNode(hasText(credit.title) and hasAnyAncestor(isDialog())).performClick()
        ui.onNodeWithText("Xác nhận ghép").assertIsEnabled().performClick()
        ui.runOnIdle {
            val pair = saved as TransactionChange.PairTransfer
            assertEquals(1000L, pair.fee)
            assertEquals(credit, pair.other)
        }
    }

    @Test fun changingAmountDateTitleAndTypePreservesEditedIdentity() {
        open()
        ui.onNodeWithText("Sửa giao dịch").performScrollTo().performClick()
        ui.onNodeWithText("Số tiền (VND)").performTextReplacement("45000")
        ui.onNodeWithText("Nội dung").performTextReplacement("Hoàn đơn hàng")
        ui.onNodeWithText("Ngày (dd/MM/yyyy)").performTextReplacement(entryDate(today.minusDays(1)))
        ui.onNodeWithText("Khác").performScrollTo().performClick()
        ui.onNode(hasText("Hoàn tiền") and hasAnyAncestor(isPopup())).performClick()
        ui.onNodeWithText("Lưu thay đổi").performClick()
        ui.runOnIdle {
            val edit = saved as TransactionChange.Edit
            assertEquals(debit.id, edit.original.id)
            assertEquals("Hoàn đơn hàng", edit.draft.title)
            assertEquals(45000L, edit.draft.amount)
            assertEquals(today.minusDays(1), edit.draft.date)
            assertEquals(MovementType.REFUND, edit.draft.type)
            assertTrue(edit.draft.income)
        }
    }

    @Test fun unpairingRequiresConfirmationAndBlocksDeletion() {
        rows.value = listOf(debit.copy(type = MovementType.INTERNAL, transferId = "pair", transferFee = 1000),
            credit.copy(type = MovementType.INTERNAL, transferId = "pair"))
        open()
        ui.onNodeWithText("Xóa giao dịch").assertDoesNotExist()
        ui.onNodeWithText("Hủy ghép chuyển nội bộ").performScrollTo().performClick()
        ui.runOnIdle { assertNull(saved) }
        ui.onNodeWithText("Xác nhận hủy ghép").performClick()
        ui.runOnIdle { assertTrue(saved is TransactionChange.Unpair) }
    }
}
