package com.example.smartpay

import android.content.Intent
import android.net.Uri
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.test.platform.app.InstrumentationRegistry
import com.example.smartpay.cloud.*
import com.example.smartpay.ui.*
import com.example.smartpay.ui.theme.SmartPayTheme
import org.junit.After
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import java.util.UUID
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

class RecoveryDeviceTest {
    @get:Rule val compose = createComposeRule()
    private val context get() = InstrumentationRegistry.getInstrumentation().targetContext
    private val prefs = "recovery-test-" + UUID.randomUUID()
    private val vault by lazy { SessionVault(context, prefs) }
    private val address = "qa@example.test"
    private val link = "smartpay-qa://auth/reset-password?code=sample-code"
    private val api = TestApi()
    private val model by lazy { RecoveryViewModel(vault, "smartpay-qa", api) }

    @After fun cleanUp() { context.deleteSharedPreferences(prefs) }

    private inner class TestApi : RecoveryApi {
        var calls = 0
        var challengeSent = ""
        var passwordSaved: String? = null
        var active = true
        var exchangeFailure = false
        var exchangeCount = 0
        val revoked = CountDownLatch(1)

        override fun requestRecovery(email: String, redirect: String, challenge: String) {
            assertEquals(address, email)
            assertEquals("smartpay-qa://auth/reset-password", redirect)
            calls++
            challengeSent = challenge
        }

        override fun exchangeRecovery(code: String, verifier: String): AccountSession {
            exchangeCount++
            if (exchangeFailure) throw ApiFailure(400, "flow_state_expired")
            assertEquals("sample-code", code)
            assertEquals(challengeSent, RecoveryRequest(address, verifier, 0).challenge())
            return AccountSession(UUID.randomUUID().toString(), address, "grant", "unused", System.currentTimeMillis() + 600_000L)
        }

        override fun isActive(session: AccountSession) = active
        override fun resetPassword(session: AccountSession, password: String) {
            assertEquals("grant", session.access)
            passwordSaved = password
        }
        override fun logout(access: String) { revoked.countDown() }
    }

    private fun awaitStep(step: RecoveryStep) {
        compose.waitUntil(8_000) { !model.state.value.busy && model.state.value.step == step }
    }

    @Test fun loginShowsForgotPasswordAndPassesEmail() {
        var supplied: String? = null
        compose.setContent { SmartPayTheme {
            AccountScreen(AccountFormState(), { _, _, _, _ -> fail("Unexpected sign-in") }, {}, {}, { supplied = it })
        } }
        compose.onNodeWithText("Email").performTextInput(address)
        compose.onNodeWithText("Quên mật khẩu?").performScrollTo().performClick()
        compose.runOnIdle { assertEquals(address, supplied) }
        compose.onNodeWithText("Chưa có tài khoản? Đăng ký").performScrollTo().performClick()
        compose.onNodeWithText("Quên mật khẩu?").assertDoesNotExist()
    }

    @Test fun validateEmailUseLinkAndSetPasswordWithoutOpeningWallet() {
        var returned = false
        compose.setContent { SmartPayTheme {
            val form by model.state.collectAsState()
            RecoveryScreen(form, model::editEmail, model::send, model::save) { returned = true }
        } }
        compose.onNodeWithText("Gửi liên kết").performClick()
        compose.onNodeWithText("Vui lòng nhập email hợp lệ.").assertExists()
        assertEquals(0, api.calls)
        compose.onNodeWithText("Email").performTextInput(address)
        compose.onNodeWithText("Gửi liên kết").performScrollTo().performClick()
        awaitStep(RecoveryStep.SENT)
        compose.onNodeWithText("Kiểm tra email").assertExists()
        compose.runOnIdle { model.send() }
        assertEquals(1, api.calls)
        assertNotNull(SessionVault(context, prefs).loadRecovery())
        compose.runOnIdle { model.verify(link) }
        awaitStep(RecoveryStep.PASSWORD)
        assertNull(vault.loadRecovery())
        assertNull(vault.load())
        compose.onNodeWithText("Mật khẩu mới").performTextInput("abc")
        compose.onNodeWithText("Lưu mật khẩu mới").performScrollTo().performClick()
        compose.onNodeWithText("Mật khẩu mới cần ít nhất 8 ký tự.").assertExists()
        compose.onNodeWithText("Mật khẩu mới").performTextReplacement("Test-only+123")
        compose.onNodeWithText("Lưu mật khẩu mới").performScrollTo().performClick()
        compose.onNodeWithText("Hai mật khẩu mới chưa trùng khớp.").assertExists()
        assertNull(api.passwordSaved)
        compose.onNodeWithText("Nhập lại mật khẩu mới").performScrollTo().performTextInput("Test-only+123")
        compose.onNodeWithText("Lưu mật khẩu mới").performScrollTo().performClick()
        awaitStep(RecoveryStep.COMPLETE)
        compose.onNodeWithText("Đã đặt lại mật khẩu").assertExists()
        assertEquals("Test-only+123", api.passwordSaved)
        assertTrue(api.revoked.await(3, TimeUnit.SECONDS))
        assertNull(vault.load())
        compose.onNodeWithText("Về đăng nhập").performScrollTo().performClick()
        compose.runOnIdle { assertTrue(returned) }
        val next = RecoveryViewModel(SessionVault(context, prefs), "smartpay-qa", api)
        compose.runOnIdle { next.verify(link) }
        compose.waitUntil(5_000) { !next.state.value.busy }
        assertEquals(RecoveryStep.EMAIL, next.state.value.step)
        assertEquals(1, api.exchangeCount)
    }

    @Test fun expiredLinkAndDisabledUserCannotReset() {
        compose.runOnIdle { model.editEmail(address); model.send() }
        awaitStep(RecoveryStep.SENT)
        api.exchangeFailure = true
        compose.runOnIdle { model.verify(link) }
        awaitStep(RecoveryStep.EMAIL)
        assertTrue(model.state.value.error.orEmpty().contains("hết hạn"))
        api.exchangeFailure = false
        api.active = false
        compose.runOnIdle { model.verify(link) }
        awaitStep(RecoveryStep.EMAIL)
        assertEquals(ACCOUNT_LOCKED, model.state.value.error)
        assertTrue(api.revoked.await(3, TimeUnit.SECONDS))
        assertNull(vault.load())
        assertNull(api.passwordSaved)
    }

    @Test fun qaLinkResolvesOnlyToTheTestApp() {
        val intent = Intent(Intent.ACTION_VIEW, Uri.parse(link)).setPackage(context.packageName)
        assertEquals(PasswordRecoveryActivity::class.java.name, intent.resolveActivity(context.packageManager)?.className)
        intent.data = Uri.parse("smartpay://auth/reset-password?code=test")
        assertNull(intent.resolveActivity(context.packageManager))
    }
}
