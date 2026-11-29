package com.example.ui.theme

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp

@Immutable
data class GlassTokens(
    val isDark: Boolean,
    val backdropBase: Color,
    val backdropSecondary: Color,
    val glassSurface: Color,
    val glassElevated: Color,
    val glassBorder: Color,
    val glassActiveBorder: Color,
    val accentCyan: Color,
    val accentIce: Color,
    val metallicAccent: Color,
    val codeBackground: Color
)

val DarkGlassTokens = GlassTokens(
    isDark = true,
    backdropBase = MEndColors.VoidObsidian,
    backdropSecondary = MEndColors.DeepCharcoal,
    glassSurface = MEndColors.GlassDarkSurface,
    glassElevated = MEndColors.GlassDarkElevated,
    glassBorder = MEndColors.GlassDarkBorder,
    glassActiveBorder = MEndColors.GlassDarkActiveBorder,
    accentCyan = MEndColors.SubtleCyan,
    accentIce = MEndColors.IceBlue,
    metallicAccent = MEndColors.MetallicSilver,
    codeBackground = Color(0xFF0A0E14)
)

val LightGlassTokens = GlassTokens(
    isDark = false,
    backdropBase = MEndColors.FrostedMist,
    backdropSecondary = Color(0xFFE2E8F0),
    glassSurface = MEndColors.GlassLightSurface,
    glassElevated = MEndColors.GlassLightElevated,
    glassBorder = MEndColors.GlassLightBorder,
    glassActiveBorder = MEndColors.GlassLightActiveBorder,
    accentCyan = MEndColors.DeepCyan,
    accentIce = Color(0xFF0369A1),
    metallicAccent = Color(0xFF475569),
    codeBackground = Color(0xFF0F172A)
)

val LocalGlassTokens = staticCompositionLocalOf { DarkGlassTokens }

private val MEndDarkColorScheme = darkColorScheme(
    primary = MEndColors.SubtleCyan,
    onPrimary = MEndColors.VoidObsidian,
    primaryContainer = Color(0xFF0C2D38),
    onPrimaryContainer = MEndColors.IceBlue,
    secondary = MEndColors.IceBlue,
    onSecondary = MEndColors.VoidObsidian,
    secondaryContainer = MEndColors.MetallicSlate,
    onSecondaryContainer = MEndColors.CrispWhite,
    tertiary = MEndColors.MetallicSilver,
    onTertiary = MEndColors.VoidObsidian,
    background = MEndColors.VoidObsidian,
    onBackground = MEndColors.CrispWhite,
    surface = MEndColors.DeepCharcoal,
    onSurface = MEndColors.CrispWhite,
    surfaceVariant = MEndColors.FrostedDarkGrey,
    onSurfaceVariant = MEndColors.SteelGrey,
    outline = MEndColors.GlassDarkBorder,
    error = MEndColors.CoralError,
    onError = Color.White
)

private val MEndLightColorScheme = lightColorScheme(
    primary = MEndColors.DeepCyan,
    onPrimary = Color.White,
    primaryContainer = Color(0xFFE0F2FE),
    onPrimaryContainer = Color(0xFF0C4A6E),
    secondary = Color(0xFF0369A1),
    onSecondary = Color.White,
    secondaryContainer = Color(0xFFE2E8F0),
    onSecondaryContainer = MEndColors.InkBlack,
    tertiary = Color(0xFF475569),
    onTertiary = Color.White,
    background = MEndColors.FrostedMist,
    onBackground = MEndColors.InkBlack,
    surface = MEndColors.IceSurface,
    onSurface = MEndColors.InkBlack,
    surfaceVariant = Color(0xFFE2E8F0),
    onSurfaceVariant = Color(0xFF475569),
    outline = MEndColors.GlassLightBorder,
    error = MEndColors.CoralError,
    onError = Color.White
)

val MEndShapes = Shapes(
    extraSmall = RoundedCornerShape(6.dp),
    small = RoundedCornerShape(10.dp),
    medium = RoundedCornerShape(14.dp),
    large = RoundedCornerShape(18.dp),
    extraLarge = RoundedCornerShape(24.dp)
)

@Composable
fun MEndTheme(
    darkTheme: Boolean = true,
    content: @Composable () -> Unit
) {
    val colorScheme = if (darkTheme) MEndDarkColorScheme else MEndLightColorScheme
    val glassTokens = if (darkTheme) DarkGlassTokens else LightGlassTokens

    CompositionLocalProvider(
        LocalGlassTokens provides glassTokens,
        LocalContentColor provides colorScheme.onSurface
    ) {
        MaterialTheme(
            colorScheme = colorScheme,
            typography = MEndTypography,
            shapes = MEndShapes,
            content = content
        )
    }
}
