package com.example.smartpay

import android.content.ComponentName
import android.content.Intent
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.lifecycle.Lifecycle
import androidx.test.core.app.ActivityScenario
import androidx.test.espresso.Espresso
import androidx.test.platform.app.InstrumentationRegistry
import com.example.smartpay.cloud.*
import kotlinx.coroutines.awaitCancellation
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import java.util.UUID
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

class GuestEntryDeviceTest {
    @get:Rule val ui = createEmptyComposeRule()
    private val app get() = InstrumentationRegistry.getInstrumentation()
        .targetContext.applicationContext as SmartPayTestApplication

    private fun waitFor(label: String) {
        ui.waitUntil(10_000) { ui.onAllNodesWithText(label).fetchSemanticsNodes().isNotEmpty() }
        ui.onNodeWithText(label).assertIsDisplayed()
    }

    @Test fun guestCanGoBackAndOnlyAnAuthenticatedSessionOpensTheRealWallet() {
        val id = UUID.randomUUID().toString()
        val vault = SessionVault(app, "guest-$id")
        val closed = CountDownLatch(1)
        val controller = AccountController(app, vault = vault, newMonitor = {
            AccountMonitor(check = { true }, listen = { _, ready -> ready(); awaitCancellation() })
        }, remoteLogout = { closed.countDown() }, scheduleSync = { _, _ -> })
        app.fixture = controller
        val db = "wallet-$id.db"
        try {
            val intent = Intent.makeMainActivity(ComponentName(app, MainActivity::class.java))
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK)
            ActivityScenario.launch<MainActivity>(intent).use { preview ->
                waitFor("Xem trước")
                ui.onNodeWithText("Ví đã hết tiền").assertDoesNotExist()
                ui.onNodeWithText("Ngân sách").performClick()
                waitFor("Chưa có tài khoản? Đăng ký")
                ui.onNodeWithText("Thêm ngân sách").assertDoesNotExist()
                Espresso.pressBack()
                waitFor("Xem trước")
                ui.onNodeWithText("Đăng ký").performClick()
                waitFor("Tạo tài khoản")
                ui.onNodeWithText("Đăng ký").assertIsNotEnabled()
                ui.onNodeWithText("Đã có tài khoản? Đăng nhập").performScrollTo().performClick()
                waitFor("Quên mật khẩu?")
                assertNull(controller.wallet.value)
                assertNull(vault.load())
                assertFalse(app.getDatabasePath(db).exists())
                // Simulate a successful sign-in without creating or changing a real account.
                controller.enter(AccountSession(id, "guest@example.test", "test", "test",
                    System.currentTimeMillis() + 600_000), false)
                val wallet = checkNotNull(controller.wallet.value)
                wallet.repository.afterSync()
                waitFor("Nhập số dư ban đầu")
                ui.onNodeWithText("Xem trước").assertDoesNotExist()
                ui.waitUntil(5_000) { preview.state == Lifecycle.State.DESTROYED }
                controller.leave()
                waitFor("Chưa có tài khoản? Đăng ký")
                ui.onNodeWithText("Nhập số dư ban đầu").assertDoesNotExist()
            }
        } finally {
            controller.leave()
            if (app.getDatabasePath(db).exists()) closed.await(5, TimeUnit.SECONDS)
            app.fixture = null
            app.deleteDatabase(db)
            listOf("guest-$id", "review-reminder-$id", "import-$id").forEach { app.deleteSharedPreferences(it) }
        }
    }
}
