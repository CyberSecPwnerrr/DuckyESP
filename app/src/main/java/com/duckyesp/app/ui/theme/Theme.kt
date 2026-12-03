package com.duckyesp.app.ui.theme

import android.os.Build
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.duckyesp.app.data.prefs.AppPalette
import com.duckyesp.app.data.prefs.ThemeMode

private val DarkColors = darkColorScheme(
    primary = Color(0xFFFFC53D),
    onPrimary = Color(0xFF3B2A00),
    primaryContainer = Color(0xFF584000),
    onPrimaryContainer = Color(0xFFFFDF9B),
    secondary = Color(0xFFDDC48C),
    onSecondary = Color(0xFF3D2E04),
    secondaryContainer = Color(0xFF554519),
    onSecondaryContainer = Color(0xFFFADFA5),
    tertiary = Color(0xFF9BD49A),
    onTertiary = Color(0xFF003A0F),
    tertiaryContainer = Color(0xFF1B5222),
    onTertiaryContainer = Color(0xFFB6F1B4),
    background = Color(0xFF121212),
    onBackground = Color(0xFFE8E2D8),
    surface = Color(0xFF16140F),
    onSurface = Color(0xFFE8E2D8),
    surfaceVariant = Color(0xFF4C4639),
    onSurfaceVariant = Color(0xFFCFC6B4),
    outline = Color(0xFF989080),
    error = Color(0xFFFFB4AB),
    onError = Color(0xFF690005),
    errorContainer = Color(0xFF93000A),
    onErrorContainer = Color(0xFFFFDAD6)
)

private val LightColors = lightColorScheme(
    primary = Color(0xFF7A5900),
    onPrimary = Color(0xFFFFFFFF),
    primaryContainer = Color(0xFFFFDF9B),
    onPrimaryContainer = Color(0xFF261A00),
    secondary = Color(0xFF6D5C3F),
    onSecondary = Color(0xFFFFFFFF),
    secondaryContainer = Color(0xFFF7E0BA),
    onSecondaryContainer = Color(0xFF251A04),
    tertiary = Color(0xFF3B6939),
    onTertiary = Color(0xFFFFFFFF),
    tertiaryContainer = Color(0xFFBCF0B4),
    onTertiaryContainer = Color(0xFF002204),
    background = Color(0xFFFFFBFF),
    onBackground = Color(0xFF1E1B16),
    surface = Color(0xFFFFFBFF),
    onSurface = Color(0xFF1E1B16),
    surfaceVariant = Color(0xFFEDE1CF),
    onSurfaceVariant = Color(0xFF4D4639),
    outline = Color(0xFF7F7667),
    error = Color(0xFFBA1A1A),
    onError = Color(0xFFFFFFFF),
    errorContainer = Color(0xFFFFDAD6),
    onErrorContainer = Color(0xFF410002)
)

private class PaletteColors(
    val primary: Long,
    val onPrimary: Long,
    val primaryContainer: Long,
    val onPrimaryContainer: Long,
    val secondary: Long,
    val secondaryContainer: Long,
    val onSecondaryContainer: Long,
    val tertiary: Long,
    val tertiaryContainer: Long,
    val onTertiaryContainer: Long,
    val background: Long,
    val surfaceVariant: Long,
    val onSurfaceVariant: Long,
    val outline: Long
)

private fun ColorScheme.withPalette(c: PaletteColors): ColorScheme = copy(
    primary = Color(c.primary),
    onPrimary = Color(c.onPrimary),
    primaryContainer = Color(c.primaryContainer),
    onPrimaryContainer = Color(c.onPrimaryContainer),
    secondary = Color(c.secondary),
    secondaryContainer = Color(c.secondaryContainer),
    onSecondaryContainer = Color(c.onSecondaryContainer),
    tertiary = Color(c.tertiary),
    tertiaryContainer = Color(c.tertiaryContainer),
    onTertiaryContainer = Color(c.onTertiaryContainer),
    background = Color(c.background),
    surface = Color(c.background),
    surfaceVariant = Color(c.surfaceVariant),
    onSurfaceVariant = Color(c.onSurfaceVariant),
    outline = Color(c.outline)
)

private val OceanDark = PaletteColors(
    0xFF7CC4FF, 0xFF00344F, 0xFF004B71, 0xFFC9E6FF, 0xFFB7C9D9, 0xFF384956, 0xFFD3E5F5,
    0xFFC9BEE8, 0xFF494265, 0xFFE6DEFF, 0xFF0F1418, 0xFF3F4850, 0xFFBFC8D1, 0xFF89929B
)
private val OceanLight = PaletteColors(
    0xFF00658F, 0xFFFFFFFF, 0xFFC9E6FF, 0xFF001E2F, 0xFF506070, 0xFFD3E5F5, 0xFF0C1D29,
    0xFF665A83, 0xFFE6DEFF, 0xFF211640, 0xFFFCFCFF, 0xFFDDE3EA, 0xFF40484E, 0xFF70787F
)
private val ForestDark = PaletteColors(
    0xFF7FD991, 0xFF00391A, 0xFF00522A, 0xFF9CF6AB, 0xFFB7CCB8, 0xFF384B3C, 0xFFD3E8D4,
    0xFFA1CED8, 0xFF1F4D56, 0xFFBDEAF4, 0xFF101411, 0xFF404943, 0xFFC0C9C0, 0xFF8A938B
)
private val ForestLight = PaletteColors(
    0xFF146C38, 0xFFFFFFFF, 0xFF9CF6AB, 0xFF00210D, 0xFF506352, 0xFFD3E8D4, 0xFF0E1F13,
    0xFF3A656F, 0xFFBDEAF4, 0xFF001F25, 0xFFFBFDF8, 0xFFDCE5DB, 0xFF404943, 0xFF707972
)
private val RoseDark = PaletteColors(
    0xFFFFB1C3, 0xFF650033, 0xFF8E0E4D, 0xFFFFD9E1, 0xFFE3BDC6, 0xFF5B3F47, 0xFFFFD9E1,
    0xFFEFBD94, 0xFF5E411F, 0xFFFFDCBE, 0xFF191113, 0xFF514347, 0xFFD6C2C7, 0xFF9E8C91
)
private val RoseLight = PaletteColors(
    0xFFA82761, 0xFFFFFFFF, 0xFFFFD9E1, 0xFF3F001E, 0xFF74565E, 0xFFFFD9E1, 0xFF2B151B,
    0xFF7A5831, 0xFFFFDCBE, 0xFF2C1600, 0xFFFFFBFF, 0xFFF3DDE2, 0xFF514347, 0xFF847377
)
private val VioletDark = PaletteColors(
    0xFFCFBDFF, 0xFF361A78, 0xFF4E3190, 0xFFE9DDFF, 0xFFCBC2DB, 0xFF4A4458, 0xFFE8DEF8,
    0xFFF0B7C5, 0xFF5E2B3B, 0xFFFFD9E1, 0xFF141218, 0xFF49454F, 0xFFCAC4D0, 0xFF948F99
)
private val VioletLight = PaletteColors(
    0xFF6750A4, 0xFFFFFFFF, 0xFFE9DDFF, 0xFF22005D, 0xFF625B71, 0xFFE8DEF8, 0xFF1D192B,
    0xFF7D5260, 0xFFFFD9E1, 0xFF31101D, 0xFFFFFBFF, 0xFFE7E0EC, 0xFF49454F, 0xFF7A757F
)
private val GraphiteDark = PaletteColors(
    0xFFC4CAD2, 0xFF2D3238, 0xFF434850, 0xFFE0E6EE, 0xFFB9C0C9, 0xFF3F454C, 0xFFD6DCE4,
    0xFFB4C9D8, 0xFF364956, 0xFFD0E5F5, 0xFF111315, 0xFF42474D, 0xFFC2C7CE, 0xFF8C9198
)
private val GraphiteLight = PaletteColors(
    0xFF4A5057, 0xFFFFFFFF, 0xFFDDE3EB, 0xFF171C22, 0xFF565D65, 0xFFDAE0E8, 0xFF141A20,
    0xFF4F6070, 0xFFD2E5F5, 0xFF0A1D2A, 0xFFFAFAFC, 0xFFDFE3E8, 0xFF42474D, 0xFF72777E
)

private fun schemeFor(palette: AppPalette, dark: Boolean, amoled: Boolean): ColorScheme {
    val base = when (palette) {
        AppPalette.DUCK -> if (dark) DarkColors else LightColors
        AppPalette.OCEAN -> if (dark) DarkColors.withPalette(OceanDark) else LightColors.withPalette(OceanLight)
        AppPalette.FOREST -> if (dark) DarkColors.withPalette(ForestDark) else LightColors.withPalette(ForestLight)
        AppPalette.ROSE -> if (dark) DarkColors.withPalette(RoseDark) else LightColors.withPalette(RoseLight)
        AppPalette.VIOLET -> if (dark) DarkColors.withPalette(VioletDark) else LightColors.withPalette(VioletLight)
        AppPalette.GRAPHITE -> if (dark) DarkColors.withPalette(GraphiteDark) else LightColors.withPalette(GraphiteLight)
    }
    return if (dark && amoled) base.copy(background = Color.Black, surface = Color.Black) else base
}

private val AppTypography = Typography(
    headlineMedium = TextStyle(fontSize = 28.sp, lineHeight = 36.sp, fontWeight = FontWeight.SemiBold),
    titleLarge = TextStyle(fontSize = 22.sp, lineHeight = 28.sp, fontWeight = FontWeight.SemiBold),
    titleMedium = TextStyle(fontSize = 16.sp, lineHeight = 24.sp, fontWeight = FontWeight.Medium, letterSpacing = 0.15.sp),
    bodyLarge = TextStyle(fontSize = 16.sp, lineHeight = 24.sp, letterSpacing = 0.4.sp),
    bodyMedium = TextStyle(fontSize = 14.sp, lineHeight = 20.sp, letterSpacing = 0.2.sp),
    labelLarge = TextStyle(fontSize = 14.sp, lineHeight = 20.sp, fontWeight = FontWeight.Medium),
    labelSmall = TextStyle(fontSize = 11.sp, lineHeight = 16.sp, fontWeight = FontWeight.Medium, letterSpacing = 0.5.sp)
)

private val AppShapes = Shapes(
    extraSmall = androidx.compose.foundation.shape.RoundedCornerShape(8.dp),
    small = androidx.compose.foundation.shape.RoundedCornerShape(12.dp),
    medium = androidx.compose.foundation.shape.RoundedCornerShape(16.dp),
    large = androidx.compose.foundation.shape.RoundedCornerShape(24.dp),
    extraLarge = androidx.compose.foundation.shape.RoundedCornerShape(32.dp)
)

val MonoFamily: FontFamily = FontFamily.Monospace

@Composable
fun DuckyTheme(
    themeMode: ThemeMode,
    dynamicColor: Boolean,
    palette: AppPalette = AppPalette.DUCK,
    amoled: Boolean = false,
    content: @Composable () -> Unit
) {
    val dark = when (themeMode) {
        ThemeMode.SYSTEM -> isSystemInDarkTheme()
        ThemeMode.LIGHT -> false
        ThemeMode.DARK -> true
    }
    val context = LocalContext.current
    val scheme = if (dynamicColor && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
        val dynamic = if (dark) dynamicDarkColorScheme(context) else dynamicLightColorScheme(context)
        if (dark && amoled) dynamic.copy(background = Color.Black, surface = Color.Black) else dynamic
    } else {
        schemeFor(palette, dark, amoled)
    }
    MaterialTheme(colorScheme = scheme, typography = AppTypography, shapes = AppShapes, content = content)
}
