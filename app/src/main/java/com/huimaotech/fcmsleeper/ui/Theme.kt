package com.huimaotech.fcmsleeper.ui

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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp

private val FallbackLight = lightColorScheme(
    primary = Color(0xFF2E5D48),
    onPrimary = Color(0xFFFFFFFF),
    primaryContainer = Color(0xFFB4F0D2),
    onPrimaryContainer = Color(0xFF002114),
    secondaryContainer = Color(0xFFD3E8DC),
    onSecondaryContainer = Color(0xFF0B1F16),
    surface = Color(0xFFF7FBF7),
    surfaceContainerLowest = Color(0xFFFFFFFF),
    surfaceContainerLow = Color(0xFFF1F5F1),
    surfaceContainer = Color(0xFFEBEFEA),
    surfaceContainerHigh = Color(0xFFE5E9E4),
    surfaceContainerHighest = Color(0xFFDFE4DE),
    onSurface = Color(0xFF171D19),
    onSurfaceVariant = Color(0xFF404943),
)

private val FallbackDark = darkColorScheme(
    primary = Color(0xFF98D4B6),
    onPrimary = Color(0xFF003825),
    primaryContainer = Color(0xFF14503A),
    onPrimaryContainer = Color(0xFFB4F0D2),
    secondaryContainer = Color(0xFF354B40),
    onSecondaryContainer = Color(0xFFD3E8DC),
    surface = Color(0xFF0F1512),
    surfaceContainerLowest = Color(0xFF0A0F0C),
    surfaceContainerLow = Color(0xFF171D19),
    surfaceContainer = Color(0xFF1B211D),
    surfaceContainerHigh = Color(0xFF252B27),
    surfaceContainerHighest = Color(0xFF303632),
    onSurface = Color(0xFFDFE4DE),
    onSurfaceVariant = Color(0xFFBFC9C2),
)

private val AppTypography = Typography().let { base ->
    base.copy(
        headlineMedium = base.headlineMedium.copy(fontWeight = FontWeight.SemiBold, letterSpacing = (-0.4).sp),
        headlineSmall = base.headlineSmall.copy(fontWeight = FontWeight.SemiBold),
        titleLarge = base.titleLarge.copy(fontWeight = FontWeight.SemiBold),
        titleMedium = base.titleMedium.copy(fontWeight = FontWeight.Medium),
        labelLarge = base.labelLarge.copy(fontWeight = FontWeight.Medium),
    )
}

@Composable
fun FcmTheme(content: @Composable () -> Unit) {
    val context = LocalContext.current
    val dark = isSystemInDarkTheme()
    val scheme = when {
        Build.VERSION.SDK_INT >= Build.VERSION_CODES.S ->
            if (dark) dynamicDarkColorScheme(context) else dynamicLightColorScheme(context)
        dark -> FallbackDark
        else -> FallbackLight
    }
    MaterialTheme(colorScheme = scheme, typography = AppTypography, content = content)
}
