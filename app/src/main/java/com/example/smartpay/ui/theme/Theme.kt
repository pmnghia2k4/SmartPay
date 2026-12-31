package com.example.smartpay.ui.theme

import android.content.Context
import android.content.SharedPreferences
import androidx.activity.compose.LocalActivity
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.core.content.edit
import androidx.core.view.WindowCompat

internal enum class ThemeMode(val label: String) {
    LIGHT("Sáng"), DARK("Tối"), SYSTEM("Theo hệ thống");

    fun isDark(systemDark: Boolean) = when (this) {
        LIGHT -> false
        DARK -> true
        SYSTEM -> systemDark
    }
}

internal data class Appearance(val mode: ThemeMode, val dark: Boolean, val choose: (ThemeMode) -> Unit)
internal val LocalAppearance = compositionLocalOf { Appearance(ThemeMode.SYSTEM, false) {} }

// A device preference shared by all entry points, including login and password recovery.
internal const val THEME_PREFERENCES = "smartpay_appearance"
internal const val THEME_KEY = "theme_mode"
internal fun SharedPreferences.themeMode(): ThemeMode {
    val saved = getString(THEME_KEY, null)
    return ThemeMode.entries.firstOrNull { it.name == saved } ?: ThemeMode.SYSTEM
}

@Composable
private fun rememberAppearance(): Appearance {
    val context = LocalContext.current
    val prefs = remember(context) { context.getSharedPreferences(THEME_PREFERENCES, Context.MODE_PRIVATE) }
    var mode by remember(prefs) { mutableStateOf(prefs.themeMode()) }
    DisposableEffect(prefs) {
        val listener = SharedPreferences.OnSharedPreferenceChangeListener { store, key ->
            if (key == null || key == THEME_KEY) mode = store.themeMode()
        }
        prefs.registerOnSharedPreferenceChangeListener(listener)
        mode = prefs.themeMode()
        onDispose { prefs.unregisterOnSharedPreferenceChangeListener(listener) }
    }
    val dark = mode.isDark(isSystemInDarkTheme())
    return remember(prefs, mode, dark) {
        Appearance(mode, dark) { selected ->
            if (selected != mode) {
                mode = selected
                prefs.edit { putString(THEME_KEY, selected.name) }
            }
        }
    }
}

@Composable
fun SmartPayTheme(content: @Composable () -> Unit) {
    val appearance = rememberAppearance()
    val window = LocalActivity.current?.window
    val view = LocalView.current
    if (window != null && !view.isInEditMode) {
        SideEffect {
            val bars = WindowCompat.getInsetsController(window, view)
            bars.isAppearanceLightStatusBars = !appearance.dark
            bars.isAppearanceLightNavigationBars = !appearance.dark
        }
    }
    CompositionLocalProvider(LocalAppearance provides appearance) {
        MaterialTheme(colorScheme = if (appearance.dark) DarkColors else LightColors, typography = Typography) {
            Surface(modifier = Modifier.fillMaxSize(), content = content)
        }
    }
}
