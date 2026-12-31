package com.example.smartpay.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.ui.graphics.Color

internal val LightColors = lightColorScheme(
    primary = Color(0xFF7F3DFF), onPrimary = Color.White,
    primaryContainer = Color(0xFFEEE5FF), onPrimaryContainer = Color(0xFF5520B2),
    secondary = Color(0xFF00845C), onSecondary = Color.White,
    secondaryContainer = Color(0xFFEEE5FF), onSecondaryContainer = Color(0xFF5520B2),
    tertiary = Color(0xFF946000), tertiaryContainer = Color(0xFFFFECD3),
    background = Color.White, onBackground = Color(0xFF212325),
    surface = Color.White, onSurface = Color(0xFF212325),
    surfaceContainer = Color(0xFFF7F7FA), surfaceVariant = Color(0xFFF7F7FA),
    onSurfaceVariant = Color(0xFF626674), outline = Color(0xFF827B93),
    outlineVariant = Color(0xFFE8E6EF),
    error = Color(0xFFD52848), onError = Color.White
)

internal val DarkColors = darkColorScheme(
    primary = Color(0xFFC5A6FF), onPrimary = Color(0xFF2B0D53),
    primaryContainer = Color(0xFF39265B), onPrimaryContainer = Color(0xFFE0CCFF),
    secondary = Color(0xFF5CE5B0), onSecondary = Color(0xFF003826),
    secondaryContainer = Color(0xFF39265B), onSecondaryContainer = Color(0xFFE0CCFF),
    tertiary = Color(0xFFFFC472), tertiaryContainer = Color(0xFF48301C),
    background = Color(0xFF121119), onBackground = Color(0xFFF5F2FA),
    surface = Color(0xFF121119), onSurface = Color(0xFFF5F2FA),
    surfaceDim = Color(0xFF121119), surfaceBright = Color(0xFF393645),
    surfaceContainerLowest = Color(0xFF0F0E14), surfaceContainerLow = Color(0xFF1C1A26),
    surfaceContainer = Color(0xFF22202F), surfaceContainerHigh = Color(0xFF2A2737),
    surfaceContainerHighest = Color(0xFF343143), surfaceVariant = Color(0xFF343143),
    onSurfaceVariant = Color(0xFFC2BDD2), outline = Color(0xFFABA4BE),
    outlineVariant = Color(0xFF575267),
    error = Color(0xFFFF8B9E), onError = Color(0xFF510A1D),
    errorContainer = Color(0xFF562130), onErrorContainer = Color(0xFFFFBDCA)
)

// Each screen reads the same semantic colors, including dialogs and charts.
val SmartPayPurple @Composable @ReadOnlyComposable get() = MaterialTheme.colorScheme.primary
val SmartPayPurpleSoft @Composable @ReadOnlyComposable get() = MaterialTheme.colorScheme.primaryContainer
val SmartPayPurpleInk @Composable @ReadOnlyComposable get() = MaterialTheme.colorScheme.onPrimaryContainer
val SmartPayInk @Composable @ReadOnlyComposable get() = MaterialTheme.colorScheme.onSurface
val SmartPayMuted @Composable @ReadOnlyComposable get() = MaterialTheme.colorScheme.onSurfaceVariant
val SmartPaySurface @Composable @ReadOnlyComposable get() = MaterialTheme.colorScheme.surfaceContainer
val SmartPayOutline @Composable @ReadOnlyComposable get() = MaterialTheme.colorScheme.outlineVariant
val SmartPayIncome @Composable @ReadOnlyComposable get() = MaterialTheme.colorScheme.secondary
val SmartPayExpense @Composable @ReadOnlyComposable get() = MaterialTheme.colorScheme.error
val SmartPayAmber @Composable @ReadOnlyComposable get() = MaterialTheme.colorScheme.tertiary
val SmartPayCream @Composable @ReadOnlyComposable get() =
    if (LocalAppearance.current.dark) Color(0xFF241C35) else Color(0xFFFFF6E5)
val SmartPayWarningSurface @Composable @ReadOnlyComposable get() =
    if (LocalAppearance.current.dark) Color(0xFF381E2A) else Color(0xFFFFF0F2)
val SmartPayWarningTrack @Composable @ReadOnlyComposable get() =
    if (LocalAppearance.current.dark) Color(0xFF693041) else Color(0xFFFFD8DF)
