package com.example.smartpay

import android.view.View
import android.widget.TimePicker
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.test.espresso.Espresso.onView
import androidx.test.espresso.UiController
import androidx.test.espresso.ViewAction
import androidx.test.espresso.action.ViewActions.click
import androidx.test.espresso.matcher.RootMatchers.isDialog
import androidx.test.espresso.matcher.ViewMatchers.isAssignableFrom
import androidx.test.espresso.matcher.ViewMatchers.withId
import com.example.smartpay.reminders.ReminderState
import com.example.smartpay.reminders.ReviewSchedule
import com.example.smartpay.ui.SmartPayApp
import com.example.smartpay.ui.theme.SmartPayTheme
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test

class ReminderScreenTest {
    @get:Rule val ui = createComposeRule()

    @Test fun profileSwitchChangesOnlyEnabledAndSharesStateWithDialog() {
        val schedule = ReviewSchedule(false, 19 * 60 + 30)
        val state = mutableStateOf(ReminderState(schedule))
        ui.setContent { SmartPayTheme {
            SmartPayApp(emptyList(), {}, { _, _ -> }, accountEmail = "qa@example.test",
                reminders = state.value, onReminderChange = { state.value = state.value.copy(schedule = it) })
        } }
        ui.onNodeWithContentDescription("Mở hồ sơ cá nhân").performClick()
        val toggle = ui.onNodeWithContentDescription("Nhắc phân loại giao dịch hằng ngày")
        toggle.performScrollTo().assertIsOff().performClick()
        toggle.assertIsOn()
        ui.onNodeWithText("Giờ nhắc").assertDoesNotExist()
        ui.onNodeWithText("Nhắc phân loại lúc 19:30").assertIsDisplayed()
        toggle.performClick().assertIsOff()
        ui.runOnIdle { assertEquals(schedule, state.value.schedule) }
        ui.onNodeWithText("Thông báo").performClick()
        ui.onNodeWithText("19:30").assertExists()
        ui.onNodeWithText("Nhắc phân loại giao dịch").assertIsOff().performClick()
        ui.onNodeWithText("Xong").performClick()
        toggle.assertIsOn()
        ui.runOnIdle { state.value = state.value.copy(allowed = false) }
        ui.onNodeWithText("Android đang chặn thông báo").assertExists()
        toggle.performClick().assertIsOff()
        ui.runOnIdle { assertEquals(schedule, state.value.schedule) }
    }

    @Test fun toggleSetTimeAndHandleBlockedNotifications() {
        val state = mutableStateOf(ReminderState(allowed = false))
        ui.setContent { SmartPayTheme {
            SmartPayApp(emptyList(), {}, { _, _ -> }, accountEmail = "qa@example.test",
                reminders = state.value, onReminderChange = { state.value = state.value.copy(schedule = it) })
        } }
        ui.onNodeWithContentDescription("Mở hồ sơ cá nhân").performClick()
        ui.onNodeWithText("Thông báo").performScrollTo().performClick()
        ui.onNodeWithText("Nhắc phân loại giao dịch").assertIsOff().performClick()
        ui.onNodeWithText("Mở cài đặt thông báo").assertExists()
        ui.runOnIdle { state.value = state.value.copy(allowed = true) }
        ui.onNodeWithText("Mở cài đặt thông báo").assertDoesNotExist()
        ui.onNodeWithText("20:00").performClick()
        ui.waitForIdle()
        onView(isAssignableFrom(TimePicker::class.java)).inRoot(isDialog()).perform(object : ViewAction {
            override fun getConstraints() = isAssignableFrom(TimePicker::class.java)
            override fun getDescription() = "Set the Android time picker"
            override fun perform(controller: UiController, view: View) {
                (view as TimePicker).hour = 21
                view.minute = 5
                controller.loopMainThreadUntilIdle()
            }
        })
        onView(withId(android.R.id.button1)).inRoot(isDialog()).perform(click())
        ui.onNodeWithText("21:05").assertExists()
        ui.onNodeWithText("Xong").performClick()
        ui.onNodeWithText("Nhắc phân loại lúc 21:05").performScrollTo().performClick()
        ui.onNodeWithText("Nhắc phân loại giao dịch").assertIsOn().performClick()
        ui.onNodeWithText("Xong").performClick()
        ui.onNodeWithText("Tắt nhắc phân loại").assertExists()
        ui.runOnIdle { assertEquals(ReviewSchedule(false, 21 * 60 + 5), state.value.schedule) }
    }
}
