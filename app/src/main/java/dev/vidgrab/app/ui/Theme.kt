package dev.vidgrab.app.ui

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp

val Accent = Color(0xFFFF7A1A)

@Composable
fun VidgrabTheme(content: @Composable () -> Unit) {
    val dark = when (dev.vidgrab.app.data.Prefs.theme.v) { 1 -> false; 2 -> true; else -> isSystemInDarkTheme() }
    val scheme = if (dark) darkColorScheme(
        primary = Accent, onPrimary = Color(0xFF1A0E00), primaryContainer = Color(0xFF4A2600), onPrimaryContainer = Color(0xFFFFDCC2),
        background = Color(0xFF0E0F12), onBackground = Color(0xFFE8E8EA),
        surface = Color(0xFF0E0F12), onSurface = Color(0xFFE8E8EA), onSurfaceVariant = Color(0xFFA9ABB3),
        surfaceContainerLow = Color(0xFF14161A), surfaceContainer = Color(0xFF1A1C21), surfaceContainerHigh = Color(0xFF23262C),
        surfaceContainerHighest = Color(0xFF2B2E35), outlineVariant = Color(0xFF2E3138),
    ) else lightColorScheme(
        primary = Color(0xFFD95F00), onPrimary = Color.White, primaryContainer = Color(0xFFFFDCC2), onPrimaryContainer = Color(0xFF3A1A00),
        background = Color(0xFFF3F3F4), surface = Color(0xFFF3F3F4), surfaceContainerLow = Color(0xFFFFFFFF),
        surfaceContainer = Color(0xFFFFFFFF), surfaceContainerHigh = Color(0xFFEAEAEC), surfaceContainerHighest = Color(0xFFE0E0E3),
    )
    MaterialTheme(
        colorScheme = scheme,
        shapes = Shapes(
            extraSmall = RoundedCornerShape(6.dp), small = RoundedCornerShape(10.dp), medium = RoundedCornerShape(14.dp),
            large = RoundedCornerShape(18.dp), extraLarge = RoundedCornerShape(24.dp),
        ),
        content = content,
    )
}
