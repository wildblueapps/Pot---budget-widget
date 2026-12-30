package com.budgetwidget.app.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import com.budgetwidget.app.data.AccentPreset
import com.budgetwidget.app.data.AppThemeMode

@Composable
fun BudgetWidgetTheme(
    themeMode: AppThemeMode,
    accentPreset: AccentPreset,
    content: @Composable () -> Unit
) {
    val isDark = when (themeMode) {
        AppThemeMode.DARK -> true
        AppThemeMode.LIGHT -> false
        AppThemeMode.SYSTEM -> isSystemInDarkTheme()
    }

    val accentColor = Color(accentPreset.hex)

    val colors = if (isDark) {
        darkColorScheme(
            primary = accentColor,
            onPrimary = Color(0xFF090A0E),
            secondary = accentColor.copy(alpha = 0.8f),
            background = Color(0xFF0D0E12),
            onBackground = Color(0xFFF3F4F6),
            surface = Color(0xFF15161D),
            onSurface = Color(0xFFF3F4F6),
            surfaceVariant = Color(0xFF1E202A),
            onSurfaceVariant = Color(0xFFA1A6B8),
            outline = Color(0xFF2B2E3B),
            error = Color(0xFFEF4444)
        )
    } else {
        lightColorScheme(
            primary = accentColor,
            onPrimary = Color.White,
            secondary = accentColor.copy(alpha = 0.85f),
            background = Color(0xFFF8FAFC),
            onBackground = Color(0xFF0F172A),
            surface = Color.White,
            onSurface = Color(0xFF0F172A),
            surfaceVariant = Color(0xFFF1F5F9),
            onSurfaceVariant = Color(0xFF475569),
            outline = Color(0xFFE2E8F0),
            error = Color(0xFFDC2626)
        )
    }

    MaterialTheme(
        colorScheme = colors,
        content = content
    )
}
