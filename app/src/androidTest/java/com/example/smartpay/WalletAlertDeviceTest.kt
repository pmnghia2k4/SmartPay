package com.example.smartpay

import android.app.Notification
import android.app.NotificationManager
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.test.core.app.ActivityScenario
import androidx.test.platform.app.InstrumentationRegistry
import com.example.smartpay.cloud.*
import com.example.smartpay.data.*
import com.example.smartpay.notifications.NotificationEnvelope
import com.example.smartpay.notifications.NotificationIntake
import com.example.smartpay.reminders.ReviewReminders
import kotlinx.coroutines.awaitCancellation
import org.junit.Assert.*
import org.junit.Assume.assumeTrue
import org.junit.Rule
import org.junit.Test
import java.time.LocalDate
import java.time.YearMonth
import java.util.UUID
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

class WalletAlertDeviceTest {
    @get:Rule val ui = createEmptyComposeRule()
    private val app get() = InstrumentationRegistry.getInstrumentation().targetContext.applicationContext as SmartPayTestApplication
    private val owner = UUID.randomUUID().toString()
    private val manager get() = app.getSystemService(NotificationManager::class.java)!!
    private fun active() = manager.activeNotifications.singleOrNull { it.tag == "wallet-$owner" }
    private fun title() = active()?.notification?.extras?.getCharSequence(Notification.EXTRA_TITLE)?.toString()
    private val today = LocalDate.now()

    @Test fun repeatedRefreshAndRestartDoNotResendWhileRiskPersistsAndIncomeClearsNotice() {
        val alerts = ReviewReminders(app, owner)
        val opening = WalletBalance(0).checkpoint(100_000, true)
        val plan = WalletSnapshot(budgets = mapOf(SpendingCategory.FOOD to 150_000L),
            balanceHistory = listOf(opening), loaded = true)
        val negative = plan.copy(transactions = listOf(Transaction(1, "Chi", 160_000, today)))
        try {
            assumeTrue(alerts.state().walletAllowed)
            assertFalse(alerts.state().schedule.enabled)
            alerts.onWalletUpdated(plan)
            alerts.onWalletUpdated(plan.copy(budgets = mapOf(SpendingCategory.FOOD to 1_500_000L)))
            Thread.sleep(350)
            assertNull("A plan above the wallet balance must not trigger a notification", active())
            alerts.onWalletUpdated(negative)
            ui.waitUntil(5000) { title() == "Số dư trong ví đang âm" }
            val posted = requireNotNull(active())
            assertEquals(Notification.VISIBILITY_PRIVATE, posted.notification.visibility)
            assertFalse(posted.notification.extras.getCharSequence(Notification.EXTRA_TEXT).toString().contains("60.000"))
            manager.cancel(posted.tag, posted.id)
            ui.waitUntil(5000) { active() == null }
            repeat(5) { alerts.onWalletUpdated(negative) }
            ReviewReminders(app, owner).onWalletUpdated(negative)
            Thread.sleep(350)
            assertNull(active())
            // Reaching zero is sufficient to clear the alert, regardless of future plans.
            val restored = negative.copy(transactions = negative.transactions + Transaction(2,"Thu",60_000,today,isIncome = true),
                budgets = mapOf(SpendingCategory.SHOPPING to 500_000L))
            alerts.onWalletUpdated(restored)
            alerts.onWalletUpdated(negative)
            ui.waitUntil(5000) { title() == "Số dư trong ví đang âm" }
            alerts.onWalletUpdated(restored)
            ui.waitUntil(5000) { active() == null }
            alerts.setWalletAlerts(false)
            alerts.onWalletUpdated(negative)
            assertFalse(ReviewReminders(app, owner).state().walletEnabled)
            assertNull(active())
            alerts.setWalletAlerts(true)
            alerts.onWalletUpdated(negative)
            ui.waitUntil(5000) { active() != null }
            alerts.close()
            ui.waitUntil(5000) { active() == null }
        } finally {
            alerts.close()
            app.deleteSharedPreferences("review-reminder-$owner")
        }
    }

    @Test fun bankExpenseOverBalancePostsAndTappingOpensTheCorrectWallet() {
        val closed = CountDownLatch(1)
        val controller = AccountController(app, vault = SessionVault(app, "session-$owner"), newMonitor = {
            AccountMonitor(check = { true }, listen = { _, ready -> ready(); awaitCancellation() })
        }, remoteLogout = { closed.countDown() }, scheduleSync = { _, _ -> })
        val name = "wallet-$owner.db"
        val month = YearMonth.now().toString()
        app.fixture = controller
        try {
            WalletDatabase(app, name).use { db ->
                db.setBalance(db.snapshot(month).balance, 50_000, true)
                db.writableDatabase.execSQL("UPDATE sync_records SET dirty=0")
            }
            controller.enter(AccountSession(owner, "fixture@example.test", "test", "test",
                System.currentTimeMillis() + 600000), false)
            val opened = checkNotNull(controller.wallet.value)
            assumeTrue(opened.reminders.state().walletAllowed)
            ActivityScenario.launch(MainActivity::class.java).use {
                ui.waitUntil(10000) { ui.onAllNodesWithContentDescription("Số dư trong ví 50.000 đ").fetchSemanticsNodes().isNotEmpty() }
                assertNull(active())
                WalletDatabase(app, name).use { db ->
                    val inbox = NotificationInbox(db)
                    val now = System.currentTimeMillis()
                    inbox.stage(NotificationIntake.prepare(NotificationEnvelope("test.bank","payment",now,now,
                        text="TK ***123 -89.000 VND. Ref: ABC123456"), "Bank"))
                    inbox.processBatch(setOf("test.bank"))
                    db.writableDatabase.execSQL("UPDATE sync_records SET dirty=0")
                    assertEquals(-39_000L, db.snapshot(month).balance.amount)
                }
                opened.repository.refresh()
                ui.waitUntil(7000) { title() == "Số dư trong ví đang âm" }
                ui.onNodeWithContentDescription("Số dư trong ví -39.000 đ").assertIsDisplayed()
                requireNotNull(active()).notification.contentIntent.send()
                ui.waitUntil(7000) { ui.onAllNodesWithText("Điều chỉnh số dư").fetchSemanticsNodes().isNotEmpty() }
                ui.onNodeWithText("Xem giao dịch").performScrollTo().performClick()
                ui.onNodeWithText("Lịch sử giao dịch").assertIsDisplayed()
            }
        } finally {
            controller.leave()
            closed.await(5, TimeUnit.SECONDS)
            app.fixture = null
            app.deleteDatabase(name)
            listOf("session-$owner", "review-reminder-$owner", "import-$owner").forEach { app.deleteSharedPreferences(it) }
        }
    }
}
