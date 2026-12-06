package app.nexora.ecosystem.ui.theme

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
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.nexora.ecosystem.core.data.ThemeMode
import app.nexora.ecosystem.core.data.VisualQualityTier

object NexoraColors {
    // Dark signature foundation
    val MidnightCanvas = Color(0xFF090B12)
    val MidnightElevated = Color(0xFF111524)
    val CleanSurfaceDark = Color(0xFF151A2B)
    val GlassTopDark = Color(0xCC1B2238)
    val GlassBottomDark = Color(0xCC0D111E)
    val PrimaryViolet = Color(0xFF7C5CFF)
    val SecondaryCyan = Color(0xFF38BDF8)
    val TextPrimaryDark = Color(0xFFF3F6FC)
    val TextSecondaryDark = Color(0xFF9AA4BD)
    val HairlineDark = Color(0x2EFFFFFF)

    // Light professional counterpart
    val LightCanvas = Color(0xFFF3F5FA)
    val LightElevated = Color(0xFFFFFFFF)
    val CleanSurfaceLight = Color(0xFFFFFFFF)
    val GlassTopLight = Color(0xD9FFFFFF)
    val GlassBottomLight = Color(0xCCE8EEF9)
    val PrimaryVioletLight = Color(0xFF5B3DF5)
    val SecondaryCyanLight = Color(0xFF0284C7)
    val TextPrimaryLight = Color(0xFF0F172A)
    val TextSecondaryLight = Color(0xFF475569)
    val HairlineLight = Color(0x240F172A)

    // Semantic feedback tokens
    val Success = Color(0xFF34D399)
    val Warning = Color(0xFFFBBF24)
    val Error = Color(0xFFF87171)
}

object NexoraSpacing {
    val xs = 4.dp
    val sm = 8.dp
    val md = 12.dp
    val lg = 16.dp
    val xl = 20.dp
    val xxl = 24.dp
}

object NexoraRadius {
    val control = 14.dp
    val card = 22.dp
    val sheet = 26.dp
    val pill = 28.dp
}

val NexoraShapes = Shapes(
    small = RoundedCornerShape(12.dp),
    medium = RoundedCornerShape(16.dp),
    large = RoundedCornerShape(22.dp),
    extraLarge = RoundedCornerShape(28.dp)
)

val NexoraTypography = Typography(
    headlineLarge = TextStyle(
        fontSize = 28.sp,
        lineHeight = 34.sp,
        fontWeight = FontWeight.Bold,
        letterSpacing = (-0.5).sp
    ),
    headlineSmall = TextStyle(
        fontSize = 20.sp,
        lineHeight = 26.sp,
        fontWeight = FontWeight.SemiBold
    ),
    titleMedium = TextStyle(
        fontSize = 16.sp,
        lineHeight = 22.sp,
        fontWeight = FontWeight.SemiBold
    ),
    bodyMedium = TextStyle(
        fontSize = 14.sp,
        lineHeight = 20.sp,
        fontWeight = FontWeight.Normal
    ),
    bodySmall = TextStyle(
        fontSize = 12.sp,
        lineHeight = 17.sp,
        fontWeight = FontWeight.Normal
    ),
    labelMedium = TextStyle(
        fontSize = 12.sp,
        lineHeight = 16.sp,
        fontWeight = FontWeight.SemiBold
    )
)

@Immutable
data class NexoraAppearance(
    val isDark: Boolean = true,
    val qualityTier: VisualQualityTier = VisualQualityTier.BALANCED,
    val reducedMotion: Boolean = false
)

val LocalNexoraAppearance = compositionLocalOf { NexoraAppearance() }

private val NexoraDarkScheme = darkColorScheme(
    primary = NexoraColors.PrimaryViolet,
    secondary = NexoraColors.SecondaryCyan,
    background = NexoraColors.MidnightCanvas,
    surface = NexoraColors.CleanSurfaceDark,
    surfaceVariant = NexoraColors.MidnightElevated,
    onPrimary = Color.White,
    onSecondary = Color(0xFF04131D),
    onBackground = NexoraColors.TextPrimaryDark,
    onSurface = NexoraColors.TextPrimaryDark,
    onSurfaceVariant = NexoraColors.TextSecondaryDark,
    outline = NexoraColors.HairlineDark,
    error = NexoraColors.Error
)

private val NexoraLightScheme = lightColorScheme(
    primary = NexoraColors.PrimaryVioletLight,
    secondary = NexoraColors.SecondaryCyanLight,
    background = NexoraColors.LightCanvas,
    surface = NexoraColors.CleanSurfaceLight,
    surfaceVariant = NexoraColors.LightElevated,
    onPrimary = Color.White,
    onSecondary = Color.White,
    onBackground = NexoraColors.TextPrimaryLight,
    onSurface = NexoraColors.TextPrimaryLight,
    onSurfaceVariant = NexoraColors.TextSecondaryLight,
    outline = NexoraColors.HairlineLight,
    error = Color(0xFFDC2626)
)

@Composable
fun NexoraTheme(
    themeMode: ThemeMode,
    qualityTier: VisualQualityTier,
    reducedMotion: Boolean,
    content: @Composable () -> Unit
) {
    val systemDark = isSystemInDarkTheme()
    val useDark = when (themeMode) {
        ThemeMode.DARK -> true
        ThemeMode.LIGHT -> false
        ThemeMode.SYSTEM -> systemDark
    }
    val appearance = NexoraAppearance(
        isDark = useDark,
        qualityTier = qualityTier,
        reducedMotion = reducedMotion
    )

    CompositionLocalProvider(LocalNexoraAppearance provides appearance) {
        MaterialTheme(
            colorScheme = if (useDark) NexoraDarkScheme else NexoraLightScheme,
            typography = NexoraTypography,
            shapes = NexoraShapes,
            content = content
        )
    }
}
