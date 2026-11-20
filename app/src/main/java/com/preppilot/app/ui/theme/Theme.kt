package com.preppilot.app.ui.theme

import android.os.Build
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp

/** PrepPilot identity: a refined navy base with a restrained blue accent. */
val PrepNavy = Color(0xFF0F2A56)
val PrepBlue = Color(0xFF2F6FED)
val PrepBlueSoft = Color(0xFF7FB2FF)
val PrepGreen = Color(0xFF15803D)
val PrepAmber = Color(0xFFB45309)
val PrepRed = Color(0xFFB91C1C)
val PrepSlate = Color(0xFF64748B)

private val LightColors = lightColorScheme(
    primary = PrepNavy,
    onPrimary = Color.White,
    primaryContainer = Color(0xFFDCE8FF),
    onPrimaryContainer = Color(0xFF0B1E3F),
    secondary = PrepBlue,
    onSecondary = Color.White,
    secondaryContainer = Color(0xFFE3EDFF),
    onSecondaryContainer = Color(0xFF102A56),
    tertiary = Color(0xFF0F766E),
    onTertiary = Color.White,
    background = Color(0xFFF6F7FB),
    onBackground = Color(0xFF0F172A),
    surface = Color.White,
    onSurface = Color(0xFF0F172A),
    surfaceVariant = Color(0xFFEEF2F7),
    onSurfaceVariant = Color(0xFF475569),
    outline = Color(0xFFCBD5E1),
    outlineVariant = Color(0xFFE2E8F0),
    error = PrepRed,
    onError = Color.White,
    errorContainer = Color(0xFFFEE2E2),
    onErrorContainer = Color(0xFF7F1D1D),
)

private val DarkColors = darkColorScheme(
    primary = PrepBlueSoft,
    onPrimary = Color(0xFF081A38),
    primaryContainer = Color(0xFF1B3A6B),
    onPrimaryContainer = Color(0xFFDCE8FF),
    secondary = Color(0xFF9CC0FF),
    onSecondary = Color(0xFF0B1E3F),
    secondaryContainer = Color(0xFF1E3A6B),
    onSecondaryContainer = Color(0xFFE3EDFF),
    tertiary = Color(0xFF5EEAD4),
    onTertiary = Color(0xFF042F2E),
    background = Color(0xFF0B1120),
    onBackground = Color(0xFFE2E8F0),
    surface = Color(0xFF111827),
    onSurface = Color(0xFFE2E8F0),
    surfaceVariant = Color(0xFF1E293B),
    onSurfaceVariant = Color(0xFF94A3B8),
    outline = Color(0xFF334155),
    outlineVariant = Color(0xFF1E293B),
    error = Color(0xFFF87171),
    onError = Color(0xFF450A0A),
    errorContainer = Color(0xFF7F1D1D),
    onErrorContainer = Color(0xFFFEE2E2),
)

/** Semantic colours used consistently by charts and status chips. */
object Semantic {
    val planned: Color @Composable get() = MaterialTheme.colorScheme.secondary
    val actual: Color @Composable get() = MaterialTheme.colorScheme.primary
    val remaining: Color @Composable get() = MaterialTheme.colorScheme.outline
    val done: Color @Composable
        get() = if (MaterialTheme.colorScheme.background.luminance() < 0.5f) Color(0xFF4ADE80) else PrepGreen
    val warning: Color @Composable
        get() = if (MaterialTheme.colorScheme.background.luminance() < 0.5f) Color(0xFFFBBF24) else PrepAmber
    val overdue: Color @Composable get() = MaterialTheme.colorScheme.error
}

private val PrepTypography = Typography().run {
    copy(
        headlineSmall = headlineSmall.copy(fontWeight = FontWeight.ExtraBold, letterSpacing = (-0.4).sp),
        titleLarge = titleLarge.copy(fontWeight = FontWeight.ExtraBold, letterSpacing = (-0.3).sp),
        titleMedium = titleMedium.copy(fontWeight = FontWeight.Bold),
        titleSmall = titleSmall.copy(fontWeight = FontWeight.SemiBold),
        labelLarge = labelLarge.copy(fontWeight = FontWeight.SemiBold),
        bodySmall = bodySmall.copy(fontSize = 12.sp),
        labelSmall = labelSmall.copy(letterSpacing = 0.3.sp, fontWeight = FontWeight.SemiBold),
    )
}

@Composable
fun PrepPilotTheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    dynamicColor: Boolean = false,
    content: @Composable () -> Unit,
) {
    val context = LocalContext.current
    val colors = when {
        dynamicColor && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S ->
            if (darkTheme) dynamicDarkColorScheme(context) else dynamicLightColorScheme(context)
        darkTheme -> DarkColors
        else -> LightColors
    }
    MaterialTheme(colorScheme = colors, typography = PrepTypography, content = content)
}
