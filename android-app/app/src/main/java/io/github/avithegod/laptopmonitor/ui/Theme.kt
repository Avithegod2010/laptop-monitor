package io.github.avithegod.laptopmonitor.ui

import android.app.Activity
import android.os.Build
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import androidx.core.view.WindowCompat

data class ThemePalette(
    val id: String,
    val label: String,
    val tagline: String,
    val light: ColorScheme,
    val dark: ColorScheme,
    val swatches: List<Color>,
)

private data class ThemeSpec(
    val id: String,
    val label: String,
    val tagline: String,
    val lightPrimary: Color,
    val darkPrimary: Color,
    val lightSecondary: Color,
    val darkSecondary: Color,
    val lightBackground: Color,
    val darkBackground: Color,
    val lightSurface: Color,
    val darkSurface: Color,
    val lightVariant: Color,
    val darkVariant: Color,
)

private fun ThemeSpec.lightScheme(): ColorScheme {
    val onBg = Color(0xFF17201D)
    return lightColorScheme(
        primary = lightPrimary,
        onPrimary = Color.White,
        primaryContainer = lightPrimary.copy(alpha = 0.14f),
        onPrimaryContainer = lightPrimary,
        secondary = lightSecondary,
        onSecondary = Color.White,
        secondaryContainer = lightSecondary.copy(alpha = 0.14f),
        onSecondaryContainer = lightSecondary,
        tertiary = Color(0xFFB45309),
        onTertiary = Color.White,
        tertiaryContainer = Color(0xFFFFE0B2),
        onTertiaryContainer = Color(0xFF3B1D00),
        background = lightBackground,
        onBackground = onBg,
        surface = lightSurface,
        onSurface = onBg,
        surfaceVariant = lightVariant,
        onSurfaceVariant = onBg.copy(alpha = 0.68f),
        outline = onBg.copy(alpha = 0.42f),
        outlineVariant = lightVariant,
        error = Color(0xFFB3261E),
        onError = Color.White,
        errorContainer = Color(0xFFF9DEDC),
        onErrorContainer = Color(0xFF410E0B),
    )
}

private fun ThemeSpec.darkScheme(): ColorScheme {
    val onBg = Color(0xFFE7EEE9)
    return darkColorScheme(
        primary = darkPrimary,
        onPrimary = Color(0xFF07110E),
        primaryContainer = darkPrimary.copy(alpha = 0.16f),
        onPrimaryContainer = darkPrimary,
        secondary = darkSecondary,
        onSecondary = Color(0xFF1A1206),
        secondaryContainer = darkSecondary.copy(alpha = 0.18f),
        onSecondaryContainer = darkSecondary,
        tertiary = Color(0xFFFBBF24),
        onTertiary = Color(0xFF3B2A00),
        tertiaryContainer = Color(0xFF4A3000),
        onTertiaryContainer = Color(0xFFFFE0B2),
        background = darkBackground,
        onBackground = onBg,
        surface = darkSurface,
        onSurface = onBg,
        surfaceVariant = darkVariant,
        onSurfaceVariant = onBg.copy(alpha = 0.70f),
        outline = onBg.copy(alpha = 0.42f),
        outlineVariant = darkVariant,
        error = Color(0xFFF2B8B5),
        onError = Color(0xFF601410),
        errorContainer = Color(0xFF8C1D18),
        onErrorContainer = Color(0xFFF9DEDC),
    )
}

private val themeSpecs = listOf(
    ThemeSpec(
        id = "neon_mint",
        label = "Neon Mint",
        tagline = "Calm teal on ink",
        lightPrimary = Color(0xFF0E6E62),
        darkPrimary = Color(0xFF5EEAD4),
        lightSecondary = Color(0xFFB45309),
        darkSecondary = Color(0xFFFBBF24),
        lightBackground = Color(0xFFF3F6F2),
        darkBackground = Color(0xFF0A0F0E),
        lightSurface = Color(0xFFFFFFFF),
        darkSurface = Color(0xFF121A17),
        lightVariant = Color(0xFFE2EAE5),
        darkVariant = Color(0xFF1E2A26),
    ),
    ThemeSpec(
        id = "midnight",
        label = "Midnight",
        tagline = "Navy with electric blue",
        lightPrimary = Color(0xFF1D4ED8),
        darkPrimary = Color(0xFF60A5FA),
        lightSecondary = Color(0xFF0F766E),
        darkSecondary = Color(0xFF2DD4BF),
        lightBackground = Color(0xFFF2F5FC),
        darkBackground = Color(0xFF060A14),
        lightSurface = Color(0xFFFFFFFF),
        darkSurface = Color(0xFF0D1526),
        lightVariant = Color(0xFFE0E7F3),
        darkVariant = Color(0xFF1B2740),
    ),
    ThemeSpec(
        id = "ember",
        label = "Ember",
        tagline = "Warm amber and coral",
        lightPrimary = Color(0xFFB45309),
        darkPrimary = Color(0xFFFDBA74),
        lightSecondary = Color(0xFFBE123C),
        darkSecondary = Color(0xFFFB7185),
        lightBackground = Color(0xFFFBF5EF),
        darkBackground = Color(0xFF120C08),
        lightSurface = Color(0xFFFFFFFF),
        darkSurface = Color(0xFF1B130E),
        lightVariant = Color(0xFFF1E3D6),
        darkVariant = Color(0xFF2C1F17),
    ),
    ThemeSpec(
        id = "violet",
        label = "Violet",
        tagline = "Plum and lavender light",
        lightPrimary = Color(0xFF6D28D9),
        darkPrimary = Color(0xFFC4B5FD),
        lightSecondary = Color(0xFF0E7490),
        darkSecondary = Color(0xFF67E8F9),
        lightBackground = Color(0xFFF6F2FB),
        darkBackground = Color(0xFF0B0712),
        lightSurface = Color(0xFFFFFFFF),
        darkSurface = Color(0xFF150F1E),
        lightVariant = Color(0xFFE9E1F4),
        darkVariant = Color(0xFF281D38),
    ),
    ThemeSpec(
        id = "paper",
        label = "Paper",
        tagline = "Warm paper, forest ink",
        lightPrimary = Color(0xFF1F5D50),
        darkPrimary = Color(0xFF86EFAC),
        lightSecondary = Color(0xFF8A5A00),
        darkSecondary = Color(0xFFFDE68A),
        lightBackground = Color(0xFFF6F1E6),
        darkBackground = Color(0xFF100F0B),
        lightSurface = Color(0xFFFFFCF5),
        darkSurface = Color(0xFF191812),
        lightVariant = Color(0xFFE7DFD0),
        darkVariant = Color(0xFF2A281E),
    ),
)

val AppThemes: List<ThemePalette> = themeSpecs.map { spec ->
    ThemePalette(
        id = spec.id,
        label = spec.label,
        tagline = spec.tagline,
        light = spec.lightScheme(),
        dark = spec.darkScheme(),
        swatches = listOf(spec.darkPrimary, spec.darkSecondary, spec.darkBackground),
    )
} + ThemePalette(
    id = "device",
    label = "Device",
    tagline = "Android Material You",
    light = themeSpecs.first().lightScheme(),
    dark = themeSpecs.first().darkScheme(),
    swatches = listOf(Color(0xFF5EEAD4), Color(0xFFFBBF24), Color(0xFFC4B5FD)),
)

fun themeById(id: String): ThemePalette =
    AppThemes.firstOrNull { it.id == id } ?: AppThemes.first()

private val AppTypography = Typography(
    displaySmall = TextStyle(
        fontWeight = FontWeight.Bold,
        fontSize = 36.sp,
        lineHeight = 40.sp,
        letterSpacing = (-1).sp,
    ),
    headlineMedium = TextStyle(
        fontWeight = FontWeight.Bold,
        fontSize = 28.sp,
        lineHeight = 34.sp,
        letterSpacing = (-0.6).sp,
    ),
    headlineSmall = TextStyle(
        fontWeight = FontWeight.Bold,
        fontSize = 24.sp,
        lineHeight = 30.sp,
        letterSpacing = (-0.4).sp,
    ),
    titleLarge = TextStyle(fontWeight = FontWeight.SemiBold, fontSize = 20.sp, lineHeight = 26.sp),
    titleMedium = TextStyle(fontWeight = FontWeight.SemiBold, fontSize = 16.sp, lineHeight = 22.sp),
    titleSmall = TextStyle(fontWeight = FontWeight.SemiBold, fontSize = 14.sp, lineHeight = 20.sp),
    bodyLarge = TextStyle(fontSize = 16.sp, lineHeight = 24.sp),
    bodyMedium = TextStyle(fontSize = 14.sp, lineHeight = 20.sp),
    bodySmall = TextStyle(fontSize = 12.sp, lineHeight = 17.sp),
    labelLarge = TextStyle(fontWeight = FontWeight.SemiBold, fontSize = 13.sp, lineHeight = 18.sp),
    labelMedium = TextStyle(fontWeight = FontWeight.Medium, fontSize = 12.sp, lineHeight = 16.sp),
    labelSmall = TextStyle(
        fontWeight = FontWeight.Medium,
        fontSize = 11.sp,
        lineHeight = 14.sp,
        letterSpacing = 0.8.sp,
    ),
)

@Composable
fun LaptopMonitorTheme(
    themeId: String = "neon_mint",
    mode: String = "system",
    content: @Composable () -> Unit,
) {
    val systemDark = isSystemInDarkTheme()
    val dark = when (mode) {
        "light" -> false
        "dark" -> true
        else -> systemDark
    }
    val context = LocalContext.current
    val palette = themeById(themeId)
    val scheme = when {
        themeId == "device" && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S -> {
            val dynamic = if (dark) dynamicDarkColorScheme(context) else dynamicLightColorScheme(context)
            dynamic.copy(
                tertiary = if (dark) Color(0xFFFBBF24) else Color(0xFFB45309),
                onTertiary = if (dark) Color(0xFF3B2A00) else Color.White,
                tertiaryContainer = if (dark) Color(0xFF4A3000) else Color(0xFFFFE0B2),
                onTertiaryContainer = if (dark) Color(0xFFFFE0B2) else Color(0xFF3B1D00),
            )
        }
        dark -> palette.dark
        else -> palette.light
    }
    val view = LocalView.current
    if (!view.isInEditMode) {
        SideEffect {
            val window = (view.context as Activity).window
            val controller = WindowCompat.getInsetsController(window, view)
            controller.isAppearanceLightStatusBars = !dark
            controller.isAppearanceLightNavigationBars = !dark
        }
    }
    MaterialTheme(colorScheme = scheme, typography = AppTypography, content = content)
}
