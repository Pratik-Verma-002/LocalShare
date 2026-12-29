package app.cwp.localshare.core.ui.theme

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
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import app.cwp.localshare.core.common.model.ThemeMode

object LocalShareColors {
    val ElectricBlue = Color(0xFF2962FF)
    val ElectricBlueBright = Color(0xFF4D8BFF)
    val Cyan = Color(0xFF00E5FF)
    val CyanDeep = Color(0xFF0099B8)
    val Violet = Color(0xFF7C4DFF)
    val VioletSoft = Color(0xFFB388FF)
    val PremiumWhite = Color(0xFFF6F9FF)
    val DarkNavy = Color(0xFF060A17)
    val DarkNavySurface = Color(0xFF0E162B)
    val DarkNavySurfaceVariant = Color(0xFF17223F)
    val LightSurface = Color(0xFFFFFFFF)
    val LightSurfaceVariant = Color(0xFFEAF0FA)
    val SuccessGreen = Color(0xFF00C853)
    val WarningAmber = Color(0xFFFFAB00)
    val ErrorRed = Color(0xFFFF5252)
}

private val LightColors = lightColorScheme(
    primary = LocalShareColors.ElectricBlue,
    onPrimary = Color.White,
    primaryContainer = Color(0xFFDCE5FF),
    onPrimaryContainer = Color(0xFF001947),
    secondary = LocalShareColors.CyanDeep,
    onSecondary = Color.White,
    secondaryContainer = Color(0xFFCFF7FF),
    onSecondaryContainer = Color(0xFF002026),
    tertiary = LocalShareColors.Violet,
    onTertiary = Color.White,
    tertiaryContainer = Color(0xFFE8DDFF),
    onTertiaryContainer = Color(0xFF24005A),
    background = LocalShareColors.PremiumWhite,
    onBackground = Color(0xFF0B1221),
    surface = LocalShareColors.LightSurface,
    onSurface = Color(0xFF0B1221),
    surfaceVariant = LocalShareColors.LightSurfaceVariant,
    onSurfaceVariant = Color(0xFF44516A),
    outline = Color(0xFFC4CFE3),
    error = LocalShareColors.ErrorRed,
    onError = Color.White
)

private val DarkColors = darkColorScheme(
    primary = LocalShareColors.ElectricBlueBright,
    onPrimary = Color(0xFF001A4B),
    primaryContainer = Color(0xFF143173),
    onPrimaryContainer = Color(0xFFDCE5FF),
    secondary = LocalShareColors.Cyan,
    onSecondary = Color(0xFF002026),
    secondaryContainer = Color(0xFF004754),
    onSecondaryContainer = Color(0xFFCFF7FF),
    tertiary = LocalShareColors.VioletSoft,
    onTertiary = Color(0xFF24005A),
    tertiaryContainer = Color(0xFF3E1F8A),
    onTertiaryContainer = Color(0xFFE8DDFF),
    background = LocalShareColors.DarkNavy,
    onBackground = Color(0xFFEEF4FF),
    surface = LocalShareColors.DarkNavySurface,
    onSurface = Color(0xFFEEF4FF),
    surfaceVariant = LocalShareColors.DarkNavySurfaceVariant,
    onSurfaceVariant = Color(0xFF9FB0CE),
    outline = Color(0xFF263559),
    error = LocalShareColors.ErrorRed,
    onError = Color(0xFF2D0004)
)

private val LocalShareTypography = Typography(
    displaySmall = TextStyle(fontSize = 32.sp, lineHeight = 38.sp, fontWeight = FontWeight.Bold, letterSpacing = (-0.5).sp),
    headlineMedium = TextStyle(fontSize = 26.sp, lineHeight = 32.sp, fontWeight = FontWeight.Bold, letterSpacing = (-0.3).sp),
    headlineSmall = TextStyle(fontSize = 21.sp, lineHeight = 28.sp, fontWeight = FontWeight.SemiBold),
    titleLarge = TextStyle(fontSize = 19.sp, lineHeight = 25.sp, fontWeight = FontWeight.SemiBold),
    titleMedium = TextStyle(fontSize = 16.sp, lineHeight = 22.sp, fontWeight = FontWeight.SemiBold),
    bodyLarge = TextStyle(fontSize = 15.sp, lineHeight = 22.sp, fontWeight = FontWeight.Normal),
    bodyMedium = TextStyle(fontSize = 13.5.sp, lineHeight = 19.sp, fontWeight = FontWeight.Normal),
    labelLarge = TextStyle(fontSize = 14.sp, lineHeight = 20.sp, fontWeight = FontWeight.SemiBold),
    labelSmall = TextStyle(fontSize = 11.5.sp, lineHeight = 16.sp, fontWeight = FontWeight.Medium)
)

@Composable
fun LocalShareTheme(
    themeMode: ThemeMode = ThemeMode.SYSTEM,
    dynamicColor: Boolean = true,
    content: @Composable () -> Unit
) {
    val isDark = when (themeMode) {
        ThemeMode.LIGHT -> false
        ThemeMode.DARK -> true
        ThemeMode.SYSTEM -> isSystemInDarkTheme()
    }
    val context = LocalContext.current
    val colorScheme = when {
        dynamicColor && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S -> {
            if (isDark) dynamicDarkColorScheme(context) else dynamicLightColorScheme(context)
        }
        isDark -> DarkColors
        else -> LightColors
    }

    MaterialTheme(
        colorScheme = colorScheme,
        typography = LocalShareTypography,
        content = content
    )
}
