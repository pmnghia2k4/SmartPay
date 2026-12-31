package com.example.smartpay

import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import android.os.Bundle
import androidx.test.platform.app.InstrumentationRegistry
import com.example.smartpay.ui.AccountFormState
import com.example.smartpay.ui.AccountScreen
import com.example.smartpay.ui.theme.SmartPayTheme
import org.junit.Rule
import org.junit.Test

class TermsAudit {
    @get:Rule val compose = createComposeRule()

    @Test fun withoutKeyboard() = exercise(false)
    @Test fun withEmailFirst() = exercise(true)
    private fun exercise(typeFirst: Boolean) {
        compose.setContent { SmartPayTheme { AccountScreen(AccountFormState(),
            { _, _, _, _ -> error("Unexpected submission") }, {}, {}, startRegistration = true) } }
        if (typeFirst) compose.onNodeWithText("Email").performTextInput("terms@example.test")
        val label = "Tôi đã đọc và đồng ý với Điều khoản sử dụng SmartPay."
        fun agree() = compose.onNodeWithText(label).performScrollTo()
        val end = "Quản trị viên có thể tạm khóa tài khoản vi phạm."
        fun dialog(): Boolean {
            // Test the gating rule independently of touch coordinates while the keyboard moves.
            compose.onNodeWithText("Xem điều khoản sử dụng").performScrollTo().performSemanticsAction(SemanticsActions.OnClick)
            compose.waitForIdle()
            val tags = listOf("Tạo tài khoản","Đăng nhập","Đóng","Bạn đã xem hết điều khoản.","Cuộn đến cuối để mở ô đồng ý.")
            val observed = tags.map { compose.onAllNodesWithText(it).fetchSemanticsNodes().size }
            val area = compose.onNode(hasScrollAction() and hasAnyDescendant(hasText(end, substring=true)))
                .fetchSemanticsNode().config[SemanticsProperties.VerticalScrollAxisRange]
            InstrumentationRegistry.getInstrumentation().sendStatus(2,Bundle().apply {
                putString("stream","AUDIT emailFirst=$typeFirst signup/login/close/read/prompt=$observed scroll=${area.value()} max=${area.maxValue()}\n")
            })
            if (area.maxValue() == 0f) {
                compose.onNodeWithText(end, substring=true).assertIsDisplayed()
                compose.onNodeWithText("Bạn đã xem hết điều khoản.").assertIsDisplayed()
                return false
            }
            compose.onNodeWithText("Cuộn đến cuối để mở ô đồng ý.").assertIsDisplayed()
            return true
        }
        agree().assertIsOff().assertIsNotEnabled()
        if (dialog()) {
            compose.onNodeWithText("Đóng").performClick()
            agree().assertIsOff().assertIsNotEnabled()
            dialog()
            compose.onNodeWithText(end, substring = true).performScrollTo().assertIsDisplayed()
        }
        compose.onNodeWithText("Bạn đã xem hết điều khoản.").assertIsDisplayed()
        compose.onNodeWithText("Đóng").performClick()
        agree().assertIsEnabled().assertIsOff()
        compose.onNodeWithText("Đăng ký").performScrollTo().assertIsNotEnabled()
        agree().performClick()
        compose.onNodeWithText("Đăng ký").performScrollTo().assertIsEnabled()
        compose.onNodeWithText("Email").performScrollTo().performTextReplacement("different@example.test")
        agree().assertIsNotEnabled().assertIsOff()
        compose.onNodeWithText("Đăng ký").performScrollTo().assertIsNotEnabled()
    }
}
