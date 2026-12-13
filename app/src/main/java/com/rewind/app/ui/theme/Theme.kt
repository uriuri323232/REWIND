package com.rewind.app.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import com.rewind.app.domain.models.ThemeMode

private val Dark = darkColorScheme(
    primary = Color(0xFF22D3EE), onPrimary = Color(0xFF00363D),
    background = Color(0xFF050B18), onBackground = Color(0xFFE6EEF8),
    surface = Color(0xFF0A1424), onSurface = Color(0xFFE6EEF8),
    surfaceVariant = Color(0xFF0E1A2F), onSurfaceVariant = Color(0xFF9FB3CC),
    secondaryContainer = Color(0xFF123047), onSecondaryContainer = Color(0xFFBFEFFF),
    outline = Color(0xFF2A3B57), error = Color(0xFFFF6B6B)
)
private val Light = lightColorScheme(
    primary = Color(0xFF0891B2), onPrimary = Color.White,
    background = Color(0xFFF1F6FB), onBackground = Color(0xFF0B1626),
    surface = Color.White, onSurface = Color(0xFF0B1626),
    surfaceVariant = Color(0xFFE3EDF7), onSurfaceVariant = Color(0xFF47607D),
    secondaryContainer = Color(0xFFCDEFF8), onSecondaryContainer = Color(0xFF053743),
    outline = Color(0xFFB4C6DA), error = Color(0xFFB3261E)
)

@Composable
fun RewindTheme(mode: ThemeMode, content: @Composable () -> Unit) {
    val dark = when (mode) { ThemeMode.SYSTEM -> isSystemInDarkTheme(); ThemeMode.LIGHT -> false; ThemeMode.DARK -> true }
    MaterialTheme(
        colorScheme = if (dark) Dark else Light,
        shapes = Shapes(
            small = RoundedCornerShape(12.dp), medium = RoundedCornerShape(16.dp), large = RoundedCornerShape(24.dp)
        ),
        content = content
    )
}
