package pl.jldgroup.ember.ui

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import pl.jldgroup.ember.settings.ThemeMode

/** Warm reds and oranges: over cream by day, over charcoal by night. */
@Immutable
class EmberPalette(
    val isDark: Boolean,
    val bgTop: Color,
    val bgBottom: Color,
    val surface: Color,
    val surfaceBorder: Color,
    val ink: Color,
    val inkSoft: Color,
    /** Accent for fills and icons. */
    val accent: Color,
    /** Accent dark or light enough to read as text. */
    val accentText: Color,
    val glow: Color,
    val success: Color,
    val toast: Color,
    val onToast: Color,
    gradientStart: Color,
    gradientEnd: Color,
) {
    val onAccent = Color.White
    val accentGradient = Brush.linearGradient(listOf(gradientStart, gradientEnd))
    val bgGradient = Brush.verticalGradient(listOf(bgTop, bgBottom))
}

private val LightPalette = EmberPalette(
    isDark = false,
    bgTop = Color(0xFFFFFBF7),
    bgBottom = Color(0xFFFCF0E6),
    surface = Color(0xFFFFFFFF),
    surfaceBorder = Color(0xFFF3E3D7),
    ink = Color(0xFF43302A),
    inkSoft = Color(0xFF7F6459),
    accent = Color(0xFFF2602F),
    accentText = Color(0xFFC9302F),
    glow = Color(0xFFE8383F),
    success = Color(0xFF1E8E4A),
    toast = Color(0xE643302A),
    onToast = Color(0xFFFFFFFF),
    gradientStart = Color(0xFFE5532B),
    gradientEnd = Color(0xFFCF2A38),
)

private val DarkPalette = EmberPalette(
    isDark = true,
    bgTop = Color(0xFF1C1411),
    bgBottom = Color(0xFF120C0A),
    surface = Color(0xFF2A1F1A),
    surfaceBorder = Color(0xFF3E2E26),
    ink = Color(0xFFF7E9DF),
    inkSoft = Color(0xFFBBA296),
    accent = Color(0xFFFF7A4D),
    accentText = Color(0xFFFF8A66),
    glow = Color(0xFFFF6A3D),
    success = Color(0xFF62CF87),
    toast = Color(0xF03E2E26),
    onToast = Color(0xFFF7E9DF),
    gradientStart = Color(0xFFDE4F27),
    gradientEnd = Color(0xFFC42635),
)

private val LocalPalette = staticCompositionLocalOf { LightPalette }

val EmberColors: EmberPalette
    @Composable @ReadOnlyComposable get() = LocalPalette.current

@Composable
@ReadOnlyComposable
fun ThemeMode.isDark(): Boolean = when (this) {
    ThemeMode.SYSTEM -> isSystemInDarkTheme()
    ThemeMode.LIGHT -> false
    ThemeMode.DARK -> true
}

@Composable
fun EmberTheme(mode: ThemeMode, content: @Composable () -> Unit) {
    val palette = if (mode.isDark()) DarkPalette else LightPalette
    val scheme = if (palette.isDark) darkColorScheme() else lightColorScheme()
    CompositionLocalProvider(LocalPalette provides palette) {
        MaterialTheme(
            colorScheme = scheme.copy(
                primary = palette.accent,
                onPrimary = palette.onAccent,
                surface = palette.surface,
                surfaceContainerLow = palette.bgTop,
                background = palette.bgTop,
                onSurface = palette.ink,
                onSurfaceVariant = palette.inkSoft,
                onBackground = palette.ink,
                outline = palette.surfaceBorder,
            ),
            content = content,
        )
    }
}
