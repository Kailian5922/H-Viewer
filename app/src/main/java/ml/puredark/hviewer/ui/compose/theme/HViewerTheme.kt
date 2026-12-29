package ml.puredark.hviewer.ui.compose.theme

import android.app.Activity
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import ml.puredark.hviewer.R
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.view.WindowCompat

/**
 * Extended Material 3 Expressive / open-ui color tokens migrated from
 * res/values/colors.xml and res/values-night/colors.xml.
 */
@Immutable
data class HViewerExtendedColors(
    val picaBg: Color,
    val oiSurface: Color,
    val oiFill: Color,
    val oiStroke: Color,
    val oiDangerBg: Color,
    val oiDangerText: Color,
    val oiSelectedText: Color,
    val valuePillBg: Color,
    val valuePillText: Color,
    val frostedBar: Color,
    val cardStroke: Color,
    val warpBadgeOnBg: Color,
    val warpBadgeOnText: Color,
    val warpBadgeOffBg: Color,
    val warpBadgeOffText: Color,
)

private val LightExtendedColors = HViewerExtendedColors(
    picaBg = Color(0xFFF3FAF7),
    oiSurface = Color(0xFFFFFFFF),
    oiFill = Color(0xFFF3F6F5),
    oiStroke = Color(0xFFDFE5E3),
    oiDangerBg = Color(0xFFFDECEC),
    oiDangerText = Color(0xFFDC2626),
    oiSelectedText = Color(0xFF085C4B),
    valuePillBg = Color(0xFFEEF3F1),
    valuePillText = Color(0xFF2A4039),
    frostedBar = Color(0xE6F6FAF8),
    cardStroke = Color(0xFFDCEEE6),
    warpBadgeOnBg = Color(0xFFD3F2E7),
    warpBadgeOnText = Color(0xFF084C3E),
    warpBadgeOffBg = Color(0xFFE6ECE9),
    warpBadgeOffText = Color(0xFF5A6661),
)

private val DarkExtendedColors = HViewerExtendedColors(
    picaBg = Color(0xFF0E1512),
    oiSurface = Color(0xFF16201B),
    oiFill = Color(0xFF1C2A25),
    oiStroke = Color(0xFF33413A),
    oiDangerBg = Color(0xFF3A1D1D),
    oiDangerText = Color(0xFFF87171),
    oiSelectedText = Color(0xFFB5EAD9),
    valuePillBg = Color(0xFF24352E),
    valuePillText = Color(0xFFB5EAD9),
    frostedBar = Color(0xE6141E19),
    cardStroke = Color(0xFF26362F),
    warpBadgeOnBg = Color(0xFF0B4A3C),
    warpBadgeOnText = Color(0xFFB5EAD9),
    warpBadgeOffBg = Color(0xFF24352E),
    warpBadgeOffText = Color(0xFF9DB4AA),
)

val LocalHViewerColors = staticCompositionLocalOf { LightExtendedColors }

private val LightColorScheme = lightColorScheme(
    primary = Color(0xFF0F9D82),
    onPrimary = Color(0xFFFFFFFF),
    primaryContainer = Color(0xFFD3F2E7),
    onPrimaryContainer = Color(0xFF084C3E),
    secondary = Color(0xFF1ABC9C),
    onSecondary = Color(0xFFFFFFFF),
    secondaryContainer = Color(0xFFB5EAD9),
    onSecondaryContainer = Color(0xFF0B5C4B),
    tertiary = Color(0xFF16A085),
    onTertiary = Color(0xFFFFFFFF),
    background = Color(0xFFF3F5F4),
    onBackground = Color(0xFF141C19),
    surface = Color(0xFFF3F5F4),
    onSurface = Color(0xFF141C19),
    surfaceVariant = Color(0xFFE6ECE9),
    onSurfaceVariant = Color(0xFF5A6661),
    surfaceContainerLowest = Color(0xFFFFFFFF),
    surfaceContainerLow = Color(0xFFEDF2F0),
    surfaceContainer = Color(0xFFE6ECE9),
    surfaceContainerHigh = Color(0xFFDCEAE4),
    surfaceContainerHighest = Color(0xFFD1E2DB),
    outline = Color(0xFF84928C),
    outlineVariant = Color(0xFFDCEEE6),
    error = Color(0xFFDC2626),
    onError = Color(0xFFFFFFFF),
    errorContainer = Color(0xFFFDECEC),
    onErrorContainer = Color(0xFF7F1D1D),
)

private val DarkColorScheme = darkColorScheme(
    primary = Color(0xFF20E1BB),
    onPrimary = Color(0xFF04261F),
    primaryContainer = Color(0xFF0B4A3C),
    onPrimaryContainer = Color(0xFFB5EAD9),
    secondary = Color(0xFF1ABC9C),
    onSecondary = Color(0xFF04261F),
    secondaryContainer = Color(0xFF125C4A),
    onSecondaryContainer = Color(0xFFB5EAD9),
    tertiary = Color(0xFF4CF5D4),
    onTertiary = Color(0xFF04261F),
    background = Color(0xFF0E1512),
    onBackground = Color(0xFFE2EDE8),
    surface = Color(0xFF0E1512),
    onSurface = Color(0xFFE2EDE8),
    surfaceVariant = Color(0xFF1C2A25),
    onSurfaceVariant = Color(0xFF9DB4AA),
    surfaceContainerLowest = Color(0xFF16201B),
    surfaceContainerLow = Color(0xFF141E19),
    surfaceContainer = Color(0xFF1C2A25),
    surfaceContainerHigh = Color(0xFF24352E),
    surfaceContainerHighest = Color(0xFF2C4036),
    outline = Color(0xFF5F7A6E),
    outlineVariant = Color(0xFF26362F),
    error = Color(0xFFF87171),
    onError = Color(0xFF450A0A),
    errorContainer = Color(0xFF3A1D1D),
    onErrorContainer = Color(0xFFFECACA),
)

// Google Sans for Latin/digits; CJK glyphs fall back to the system font.
private val GoogleSans = FontFamily(
    Font(R.font.google_sans_regular, FontWeight.Normal),
    Font(R.font.google_sans_medium, FontWeight.Medium),
    Font(R.font.google_sans_medium, FontWeight.SemiBold),
    Font(R.font.google_sans_bold, FontWeight.Bold),
)

private val HViewerTypography = Typography(
    displaySmall = TextStyle(
        fontFamily = GoogleSans,
        fontWeight = FontWeight.Medium,
        fontSize = 28.sp,
        lineHeight = 34.sp,
        letterSpacing = (-0.5).sp,
    ),
    headlineMedium = TextStyle(
        fontFamily = GoogleSans,
        fontWeight = FontWeight.Bold,
        fontSize = 24.sp,
        lineHeight = 30.sp,
    ),
    titleLarge = TextStyle(
        fontFamily = GoogleSans,
        fontWeight = FontWeight.Medium,
        fontSize = 20.sp,
        lineHeight = 26.sp,
    ),
    titleMedium = TextStyle(
        fontFamily = GoogleSans,
        fontWeight = FontWeight.Medium,
        fontSize = 15.5.sp,
        lineHeight = 21.sp,
    ),
    titleSmall = TextStyle(
        fontFamily = GoogleSans,
        fontWeight = FontWeight.Medium,
        fontSize = 13.5.sp,
        lineHeight = 18.sp,
    ),
    bodyLarge = TextStyle(
        fontFamily = GoogleSans,
        fontWeight = FontWeight.Normal,
        fontSize = 15.sp,
        lineHeight = 22.sp,
    ),
    bodyMedium = TextStyle(
        fontFamily = GoogleSans,
        fontWeight = FontWeight.Normal,
        fontSize = 13.5.sp,
        lineHeight = 19.sp,
    ),
    bodySmall = TextStyle(
        fontFamily = GoogleSans,
        fontWeight = FontWeight.Normal,
        fontSize = 12.5.sp,
        lineHeight = 17.sp,
    ),
    labelMedium = TextStyle(
        fontFamily = GoogleSans,
        fontWeight = FontWeight.Medium,
        fontSize = 12.5.sp,
        lineHeight = 16.sp,
        letterSpacing = 0.25.sp,
    ),
    labelSmall = TextStyle(
        fontFamily = GoogleSans,
        fontWeight = FontWeight.Medium,
        fontSize = 11.5.sp,
        lineHeight = 15.sp,
    ),
)

private val HViewerShapes = Shapes(
    extraSmall = RoundedCornerShape(6.dp),
    small = RoundedCornerShape(10.dp),
    medium = RoundedCornerShape(16.dp),
    large = RoundedCornerShape(22.dp),
    extraLarge = RoundedCornerShape(28.dp),
)

object HViewerTheme {
    val extendedColors: HViewerExtendedColors
        @Composable get() = LocalHViewerColors.current
}

@Composable
fun HViewerTheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    syncSystemBars: Boolean = true,
    content: @Composable () -> Unit,
) {
    val colorScheme = if (darkTheme) DarkColorScheme else LightColorScheme
    val extendedColors = if (darkTheme) DarkExtendedColors else LightExtendedColors

    val view = LocalView.current
    if (syncSystemBars && !view.isInEditMode) {
        LaunchedEffect(view, darkTheme, colorScheme.surface) {
            val window = (view.context as? Activity)?.window ?: return@LaunchedEffect
            @Suppress("DEPRECATION")
            window.statusBarColor = colorScheme.surface.toArgb()
            @Suppress("DEPRECATION")
            window.navigationBarColor = colorScheme.surface.toArgb()
            val controller = WindowCompat.getInsetsController(window, view)
            controller.isAppearanceLightStatusBars = !darkTheme
            controller.isAppearanceLightNavigationBars = !darkTheme
        }
    }

    CompositionLocalProvider(LocalHViewerColors provides extendedColors) {
        MaterialTheme(
            colorScheme = colorScheme,
            typography = HViewerTypography,
            shapes = HViewerShapes,
            content = content,
        )
    }
}
