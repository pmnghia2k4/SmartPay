package com.example.smartpay

import android.app.Notification
import android.app.NotificationManager
import android.app.PendingIntent
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.test.core.app.ActivityScenario
import androidx.test.platform.app.InstrumentationRegistry
import com.example.smartpay.cloud.*
import com.example.smartpay.data.*
import com.example.smartpay.reminders.ReviewReminders
import com.example.smartpay.reminders.ReviewSchedule
import kotlinx.coroutines.awaitCancellation
import org.junit.Assert.*
import org.junit.Assume.assumeTrue
import org.junit.Rule
import org.junit.Test
import java.time.LocalDate
import java.time.LocalTime
import java.time.YearMonth
import java.time.ZoneId
import java.util.concurrent.atomic.AtomicReference
import java.util.UUID
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

class ReminderDeviceTest {
    @get:Rule val ui = createEmptyComposeRule()
    private val app get() = InstrumentationRegistry.getInstrumentation()
        .targetContext.applicationContext as SmartPayTestApplication
    private val user = UUID.randomUUID().toString()
    private val today = LocalDate.now()
    private val lastDay = today.dayOfMonth == today.lengthOfMonth()
    private val outsideReminder = if (lastDay) today.withDayOfMonth(1).minusDays(1) else today.minusDays(1)
    // Optional device smoke run using the real clock instead of delivering the alarm intent ourselves.
    private val waitForClock = InstrumentationRegistry.getArguments().getString("waitForClock") == "true"
    private val minute = LocalTime.now().plusSeconds(if (waitForClock) 70L else 0L).toSecondOfDay() / 60
    private val config = ReviewSchedule(true, minute)
    private val database = "wallet-$user.db"

    private fun active() = app.getSystemService(NotificationManager::class.java)!!
        .activeNotifications.singleOrNull { it.tag == "review-$user" }?.notification

    @Test fun closingReminderIncludesOlderExpensesAndRefundsAndOpensThatMonthAfterMidnight() {
        val month = YearMonth.now()
        val end = month.atEndOfMonth()
        val clock = AtomicReference(end.atTime(20, 0).atZone(ZoneId.systemDefault()))
        val closed = CountDownLatch(1)
        val controller = AccountController(app, vault = SessionVault(app, "session-$user"),
            newMonitor = { AccountMonitor(check = { true }, listen = { _, ready -> ready(); awaitCancellation() }) },
            newReminders = { context, id -> ReviewReminders(context, id, clock::get) },
            remoteLogout = { closed.countDown() }, scheduleSync = { _, _ -> })
        app.fixture = controller
        try {
            WalletDatabase(app, database).use { db ->
                db.setBudget(month.toString(), SpendingCategory.FOOD, 100_000)
                db.insert(Transaction(0, "Chi đầu tháng", 35_000, month.atDay(1), needsReview = true))
                db.insert(Transaction(0, "Hoàn chờ", 5_000, month.atDay(2), isIncome = true, type = MovementType.REFUND))
                db.insert(Transaction(0, "Ngoài tháng", 15_000, month.atDay(1).minusDays(1), needsReview = true))
                db.insert(Transaction(0, "Đã xác nhận", 20_000, end, SpendingCategory.FOOD))
                db.writableDatabase.execSQL("UPDATE sync_records SET dirty=0")
            }
            controller.enter(AccountSession(user, "fixture@example.test", "fixture", "fixture",
                System.currentTimeMillis() + 600000), false)
            val wallet = checkNotNull(controller.wallet.value)
            val reminders = wallet.reminders
            reminders.update(ReviewSchedule(true))
            assertTrue("Requires notifications on the QA app", reminders.state().allowed)
            val alarm = reminders.alarmIntent(end, 20 * 60)
            ActivityScenario.launch(MainActivity::class.java).use {
                ui.waitUntil(10_000) { ui.onAllNodesWithText("Thu nhập").fetchSemanticsNodes().isNotEmpty() }
                assertEquals(0, wallet.repository.pendingReviewCount(end))
                app.sendBroadcast(alarm)
                ui.waitUntil(10_000) { active()?.number == 2 }
                val first = checkNotNull(active())
                assertEquals("Phân loại giao dịch tháng ${month.monthValue}/${month.year}",
                    first.extras.getCharSequence(Notification.EXTRA_TITLE).toString())
                assertFalse(reminders.onAlarm(alarm) { error("duplicate") })
                fun confirm(name: String) {
                    WalletDatabase(app, database).use { db ->
                        val id = db.snapshot(month.toString()).transactions.single { it.title == name }.id
                        assertTrue(db.confirmCategory(id, SpendingCategory.FOOD))
                        db.writableDatabase.execSQL("UPDATE sync_records SET dirty=0")
                    }
                    wallet.repository.refresh()
                }
                confirm("Hoàn chờ")
                ui.waitUntil(7000) { active()?.number == 1 }
                clock.set(clock.get().plusHours(12))
                checkNotNull(active()).contentIntent.send()
                ui.waitUntil(10_000) { ui.onAllNodesWithText("1 giao dịch cần kiểm tra danh mục").fetchSemanticsNodes().isNotEmpty() }
                ui.onNodeWithText("Tháng ${month.monthValue}/${month.year}").assertExists()
                ui.onNodeWithText("Chi đầu tháng").assertExists()
                ui.onNodeWithText("Ngoài tháng").assertDoesNotExist()
                ui.onNodeWithText("Hoàn chờ").assertDoesNotExist()
                confirm("Chi đầu tháng")
                ui.waitUntil(7000) { active() == null }
                ui.onNodeWithText("Không còn khoản cần kiểm tra trong phạm vi này.").performScrollTo().assertIsDisplayed()
            }
        } finally {
            controller.leave()
            closed.await(5, TimeUnit.SECONDS)
            app.fixture = null
            app.deleteDatabase(database)
            listOf("session-$user", "review-reminder-$user", "import-$user").forEach { app.deleteSharedPreferences(it) }
        }
    }

    @Test fun emptyTodayIgnoresPastPendingIncomeAndReviewedExpensesAndKeepsSchedule() {
        val reminders = ReviewReminders(app, user)
        val alarm = reminders.alarmIntent(today, minute)
        fun scheduled() = PendingIntent.getBroadcast(app, 0, alarm, PendingIntent.FLAG_NO_CREATE or
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_ONE_SHOT) != null
        try {
            WalletDatabase(app, database).use { db ->
                db.insert(Transaction(0, "Ngoài kỳ", 1000, outsideReminder, needsReview = true))
                db.insert(Transaction(0, "Khoản thu", 2000, today, isIncome = true, needsReview = true))
                db.insert(Transaction(0, "Đã duyệt", 3000, today, SpendingCategory.FOOD))
                assertEquals(0, db.pendingReviewCount(today))
                assertEquals(1, db.pendingReviewCount(outsideReminder))
                assertFalse(reminders.state().schedule.enabled)
                reminders.update(config)
                assertTrue(scheduled())
                assertFalse(reminders.onAlarm(alarm) { db.pendingReviewCount(it.start, it.day) })
                assertNull(active())
                assertTrue(scheduled())
                assertTrue(reminders.state().schedule.enabled)
                assertFalse(reminders.onAlarm(reminders.alarmIntent(today.minusDays(1), minute)) { error("stale") })
                assertFalse(reminders.onAlarm(ReviewReminders(app, "other-$user").alarmIntent(today, minute)) { error("owner") })
                reminders.update(config.copy(enabled = false))
                assertFalse(scheduled())
                assertFalse(reminders.onAlarm(alarm) { error("disabled") })
            }
        } finally {
            reminders.close()
            app.deleteDatabase(database)
            app.deleteSharedPreferences("review-reminder-$user")
        }
    }

    @Test fun postsOnceOpensOnlyTodayAndWithdrawsAfterReview() {
        val closed = CountDownLatch(1)
        val controller = AccountController(app, vault = SessionVault(app, "session-$user"), newMonitor = {
            AccountMonitor(check = { true }, listen = { _, ready -> ready(); awaitCancellation() })
        }, remoteLogout = { closed.countDown() }, scheduleSync = { _, _ -> })
        app.fixture = controller
        try {
            WalletDatabase(app, database).use { db ->
                db.setBudget(YearMonth.now().toString(), SpendingCategory.FOOD, 100000)
                db.insert(Transaction(0, "Quán hôm qua", 5000, outsideReminder, needsReview = true))
                db.insert(Transaction(0, "Quán hôm nay", 10000, today, SpendingCategory.FOOD, needsReview = true))
                db.insert(Transaction(0, "Đã duyệt", 2000, today, SpendingCategory.FOOD))
                // Keep the isolated fixture offline, including refreshes inside MainActivity.
                db.writableDatabase.execSQL("UPDATE sync_records SET dirty=0")
            }
            controller.enter(AccountSession(user, "fixture@example.test", "fixture", "fixture",
                System.currentTimeMillis() + 600000), false)
            val wallet = checkNotNull(controller.wallet.value)
            val reminders = wallet.reminders
            reminders.update(config)
            assumeTrue("Requires permission to post in the test app", reminders.state().allowed)
            val alarm = reminders.alarmIntent(today, minute)
            ActivityScenario.launch(MainActivity::class.java).use {
                ui.waitUntil(10000) { ui.onAllNodesWithText("Thu nhập").fetchSemanticsNodes().isNotEmpty() }
                assertEquals(1, wallet.repository.pendingReviewCount(today))
                // Deliver the same explicit broadcast as AlarmManager without changing the device clock.
                if (!waitForClock) app.sendBroadcast(alarm)
                ui.waitUntil(if (waitForClock) 130000 else 7000) { active() != null }
                val notification = checkNotNull(active())
                assertTrue(notification.extras.getCharSequence(Notification.EXTRA_TEXT).toString().contains("1 giao dịch"))
                assertFalse(reminders.onAlarm(alarm) { error("duplicate") })
                notification.contentIntent.send()
                val clearFilter = if (lastDay) "Xóa bộ lọc" else "Bỏ lọc theo ngày"
                ui.waitUntil(7000) { ui.onAllNodesWithText(clearFilter).fetchSemanticsNodes().isNotEmpty() }
                ui.onNodeWithText("1 giao dịch cần kiểm tra danh mục").assertExists()
                ui.onNodeWithText("Quán hôm nay").assertExists()
                ui.onNodeWithText("Quán hôm qua").assertDoesNotExist()
                ui.onNodeWithText(clearFilter).performClick()
                ui.onNodeWithText("2 giao dịch cần kiểm tra danh mục").assertExists()
                WalletDatabase(app, database).use { db ->
                    val id = db.snapshot(YearMonth.now().toString()).transactions.single { it.date == today && it.needsReview }.id
                    assertTrue(db.confirmCategory(id, SpendingCategory.FOOD))
                    db.writableDatabase.execSQL("UPDATE sync_records SET dirty=0")
                }
                wallet.repository.refresh()
                assertEquals(0, wallet.repository.pendingReviewCount(today))
                ui.waitUntil(5000) { active() == null }
                reminders.update(config.copy(enabled = false))
                val changed = config.copy(minute = (minute - 1).coerceAtLeast(0))
                reminders.update(changed)
                assertFalse(reminders.onAlarm(reminders.alarmIntent(today, changed.minute)) { error("repeat") })
            }
            controller.leave()
            val reopened = ReviewReminders(app, user)
            try {
                assertTrue(reopened.state().schedule.enabled)
                reopened.update(config)
                assertFalse(reopened.onAlarm(alarm) { error("repeat after restart") })
            } finally { reopened.close() }
        } finally {
            controller.leave()
            closed.await(5, TimeUnit.SECONDS)
            app.fixture = null
            app.deleteDatabase(database)
            listOf("session-$user", "review-reminder-$user", "import-$user").forEach { app.deleteSharedPreferences(it) }
        }
    }
}
