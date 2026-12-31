package com.example.smartpay

import android.content.Context
import android.content.res.Configuration
import androidx.compose.runtime.*
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.core.content.edit
import androidx.test.platform.app.InstrumentationRegistry
import com.example.smartpay.ui.GuestHome
import com.example.smartpay.ui.StartupSplash
import com.example.smartpay.ui.theme.*
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import java.io.File

class GuestHomeTest {
    @get:Rule val ui = createComposeRule()
    private val app get() = InstrumentationRegistry.getInstrumentation().targetContext

    private fun preview(name: String) {
        if (InstrumentationRegistry.getArguments().getString("guestPreview") != "yes") return
        val image = ui.onRoot().captureToImage().asAndroidBitmap()
        File(app.cacheDir, "guest-$name.png").outputStream().use {
            check(image.compress(android.graphics.Bitmap.CompressFormat.PNG, 100, it))
        }
    }

    @Test fun splashFinishesOnceAndPreviewFollowsSystem() {
        check(app.packageName.endsWith(".qa"))
        val prefs = app.getSharedPreferences(THEME_PREFERENCES, Context.MODE_PRIVATE)
        val previous = prefs.getString(THEME_KEY, null)
        val dark = mutableStateOf(false)
        var completed = 0
        try {
            prefs.edit { remove(THEME_KEY) }
            ui.mainClock.autoAdvance = false
            ui.setContent {
                var showing by remember { mutableStateOf(true) }
                if (showing) StartupSplash { completed++; showing = false }
                else {
                    val config = Configuration(LocalConfiguration.current).apply {
                        uiMode = (uiMode and Configuration.UI_MODE_NIGHT_MASK.inv()) or
                            if (dark.value) Configuration.UI_MODE_NIGHT_YES else Configuration.UI_MODE_NIGHT_NO
                    }
                    CompositionLocalProvider(LocalConfiguration provides config) {
                        SmartPayTheme { GuestHome({}, {}) }
                    }
                }
            }
            ui.mainClock.advanceTimeBy(400)
            ui.onNodeWithText("Quản lý chi tiêu cá nhân").assertIsDisplayed()
            ui.onNodeWithText("Đăng nhập").assertDoesNotExist()
            preview("splash")
            ui.mainClock.advanceTimeBy(1000)
            ui.mainClock.autoAdvance = true
            ui.onNodeWithText("Đăng nhập").assertIsDisplayed()
            ui.onNodeWithText("Đăng ký").assertIsDisplayed()
            ui.onNodeWithText("Ví đã hết tiền").assertDoesNotExist()
            ui.onNodeWithText("Xem trước").assertIsDisplayed()
            preview("light")
            ui.runOnIdle { dark.value = true }
            ui.onNodeWithText("Xem trước").assertIsDisplayed()
            preview("dark")
            ui.runOnIdle { assertEquals(1, completed) }
        } finally {
            ui.mainClock.autoAdvance = true
            prefs.edit { putString(THEME_KEY, previous) }
        }
    }

    @Test fun everyFeatureRequestsAuthenticationAndScrollingIsFree() {
        var logins = 0
        var registrations = 0
        ui.setContent { SmartPayTheme { GuestHome({ logins++ }, { registrations++ }) } }
        fun loginVia(matcher: SemanticsMatcher, scroll: Boolean = false) {
            val before = logins
            if (scroll) ui.onNode(hasScrollAction()).performScrollToNode(matcher)
            ui.onNode(matcher).assertIsDisplayed().performClick()
            ui.runOnIdle { assertEquals(before + 1, logins) }
        }
        for (label in listOf("Mở hồ sơ cá nhân", "Xem gợi ý chi tiêu", "Ẩn số dư", "Ghi thu hoặc chi")) {
            loginVia(hasContentDescription(label))
        }
        for (label in listOf("Trang chủ", "Giao dịch", "Ngân sách", "Cá nhân",
            "Điều chỉnh", "Thu nhập", "Chi tiêu", "Đăng nhập")) loginVia(hasText(label))
        ui.onNodeWithText("Đăng ký").performClick()
        ui.runOnIdle { assertEquals(1, registrations) }
        for (label in listOf("Lập ngân sách tháng này", "Ghi thu / chi", "Tổng kết",
            "Ghi từ thông báo ngân hàng (tùy chọn)", "Chi tiêu 7 ngày",
            "Xem gợi ý chi tiêu", "Xem tất cả", "Chưa có giao dịch")) {
            loginVia(hasText(label), scroll = true)
        }
        ui.runOnIdle { assertEquals(20, logins); assertEquals(1, registrations) }
        ui.onNodeWithText("Số tiền (VND)").assertDoesNotExist()
        ui.onNodeWithText("Nhập số dư ban đầu").assertDoesNotExist()
    }
}
