package com.example.smartpay

import android.content.Context
import android.content.res.Configuration
import androidx.activity.ComponentActivity
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.*
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.core.content.edit
import androidx.core.view.WindowCompat
import androidx.test.platform.app.InstrumentationRegistry
import com.example.smartpay.cloud.UserProfile
import com.example.smartpay.data.*
import com.example.smartpay.ui.AccountFormState
import com.example.smartpay.ui.AccountScreen
import com.example.smartpay.ui.SmartPayApp
import com.example.smartpay.ui.theme.*
import org.junit.*
import org.junit.Assert.*
import java.time.LocalDate

class AppearanceScreenTest {
    @get:Rule val ui = createAndroidComposeRule<ComponentActivity>()
    private val context get() = InstrumentationRegistry.getInstrumentation().targetContext
    private val prefs get() = context.getSharedPreferences(THEME_PREFERENCES, Context.MODE_PRIVATE)
    private var previous: String? = null
    private val systemDark = mutableStateOf(false)
    private val generation = mutableIntStateOf(0)
    private val login = mutableStateOf(false)
    private var renderedDark = false
    private var switchContrast = 0f
    private val date = LocalDate.of(2026, 12, 16)
    private val food = SpendingCategory.FOOD

    @Before fun prepare() {
        check(context.packageName.endsWith(".qa"))
        previous = prefs.getString(THEME_KEY, null)
        prefs.edit { remove(THEME_KEY) }
    }

    @After fun restore() {
        prefs.edit { putString(THEME_KEY, previous) }
    }

    private fun open() {
        val rows = listOf(
            Transaction(1, "Thu nhập tháng 12", 12_000_000, date.minusDays(5), isIncome = true),
            Transaction(2, "Ăn trưa", 95_000, date, food),
            Transaction(3, "Đi siêu thị", 350_000, date.minusDays(2), SpendingCategory.SHOPPING),
            Transaction(4, "Cà phê", 50_000, date.minusDays(4), food)
        )
        ui.setContent {
            val config = Configuration(LocalConfiguration.current).apply {
                uiMode = (uiMode and Configuration.UI_MODE_NIGHT_MASK.inv()) or
                    if (systemDark.value) Configuration.UI_MODE_NIGHT_YES else Configuration.UI_MODE_NIGHT_NO
            }
            CompositionLocalProvider(LocalConfiguration provides config) {
                key(generation.intValue) {
                    SmartPayTheme {
                        val scheme = MaterialTheme.colorScheme
                        val dark = scheme.background.luminance() < .5f
                        val track = scheme.surfaceContainerHighest.luminance()
                        val thumb = scheme.outline.luminance()
                        SideEffect {
                            renderedDark = dark
                            switchContrast = (maxOf(track, thumb) + .05f) / (minOf(track, thumb) + .05f)
                        }
                        if (login.value) AccountScreen(AccountFormState(), { _, _, _, _ -> }, {}, {})
                        else SmartPayApp(rows, {}, { _, _ -> }, today = date, profile = UserProfile("Minh An"),
                            accountEmail = "minhan@example.test", syncStatus = "Đã đồng bộ",
                            budgets = mapOf(food to 150_000L, SpendingCategory.SHOPPING to 2_000_000L),
                            walletSnapshot = WalletSnapshot(transactions = rows, loaded = true,
                                balanceHistory = listOf(WalletBalance(0).checkpoint(1_000_000, true))))
                    }
                }
            }
        }
    }

    private fun profile() = ui.onNodeWithContentDescription("Mở hồ sơ cá nhân").performClick()
    private fun choose(option: ThemeMode) {
        ui.onNodeWithText(option.label).performScrollTo().performClick().assertIsSelected()
        ui.runOnIdle { assertEquals(option, prefs.themeMode()) }
    }
    private fun assertAppearance(dark: Boolean) = ui.runOnIdle {
        assertEquals(dark, renderedDark)
        assertTrue("Switch thumb must remain distinct on its track", switchContrast >= 3f)
        val window = ui.activity.window
        val bars = WindowCompat.getInsetsController(window, window.decorView)
        assertEquals(!dark, bars.isAppearanceLightStatusBars)
        assertEquals(!dark, bars.isAppearanceLightNavigationBars)
    }
    private fun capture(name: String) {
        if (InstrumentationRegistry.getArguments().getString("themePreview") != "yes") return
        val image = ui.onRoot().captureToImage().asAndroidBitmap()
        java.io.File(context.cacheDir, "theme-$name.png").outputStream().use {
            check(image.compress(android.graphics.Bitmap.CompressFormat.PNG, 100, it))
        }
    }

    @Test fun profileChangesEveryTabAndNewCompositionReadsSavedMode() {
        open()
        profile()
        ui.onNodeWithText("Theo hệ thống").assertIsSelected()
        choose(ThemeMode.LIGHT)
        assertAppearance(false)
        capture("light")
        choose(ThemeMode.DARK)
        assertAppearance(true)
        capture("dark")
        ui.onNodeWithText("Trang chủ", useUnmergedTree = true).performClick()
        ui.onNodeWithContentDescription("Số dư trong ví 12.505.000 đ").assertIsDisplayed()
        capture("home")
        ui.onNodeWithText("Giao dịch", useUnmergedTree = true).performClick()
        ui.onNodeWithText("Ăn trưa").assertExists()
        assertAppearance(true)
        ui.onNodeWithText("Ngân sách", useUnmergedTree = true).performClick()
        ui.onNode(hasText("Tổng hạn mức") and hasText("2.150.000 đ")).assertIsDisplayed()
        ui.onNode(hasText("Đã chi tháng này") and hasText("495.000 đ")).assertIsDisplayed()
        capture("budget")
        ui.runOnIdle { login.value = true; generation.intValue++ }
        ui.onNodeWithText("SmartPay").assertIsDisplayed()
        assertAppearance(true)
        ui.runOnIdle { login.value = false; generation.intValue++ }
        profile()
        ui.onNodeWithText("Tối").assertIsSelected()
        choose(ThemeMode.LIGHT)
        assertAppearance(false)
        ui.onNodeWithText("Ngân sách", useUnmergedTree = true).performClick()
        ui.onNode(hasText("Ngân sách còn lại") and hasText("1.655.000 đ")).assertIsDisplayed()
        capture("budget-light")
    }

    @Test fun systemChangesOnlyAffectAutomaticModeAndUnknownValueHasDefault() {
        prefs.edit { putString(THEME_KEY, "unknown") }
        open()
        profile()
        ui.onNodeWithText("Theo hệ thống").assertIsSelected()
        assertAppearance(false)
        ui.runOnIdle { systemDark.value = true }
        assertAppearance(true)
        choose(ThemeMode.LIGHT)
        assertAppearance(false)
        choose(ThemeMode.SYSTEM)
        assertAppearance(true)
        ui.runOnIdle { systemDark.value = false }
        assertAppearance(false)
        choose(ThemeMode.DARK)
        assertAppearance(true)
    }
}
