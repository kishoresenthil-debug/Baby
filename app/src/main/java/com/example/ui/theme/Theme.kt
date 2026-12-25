package com.example.ui.theme

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.unit.dp

private val BabyDarkColorScheme = darkColorScheme(
    primary = ElectricBlue,
    onPrimary = DeepNavyBg,
    primaryContainer = DeepBlueContainer,
    onPrimaryContainer = CyanGlow,
    secondary = NeonViolet,
    onSecondary = TextPrimary,
    secondaryContainer = VioletContainer,
    onSecondaryContainer = SoftViolet,
    tertiary = CyanGlow,
    onTertiary = DeepNavyBg,
    background = DeepNavyBg,
    onBackground = TextPrimary,
    surface = GlassSurface,
    onSurface = TextPrimary,
    surfaceVariant = GlassSurfaceVariant,
    onSurfaceVariant = TextSecondary,
    outline = GlassBorder,
    outlineVariant = GlassBorder.copy(alpha = 0.45f),
    error = StatusError,
    onError = DeepNavyBg
)

val BabyShapes = Shapes(
    small = RoundedCornerShape(12.dp),
    medium = RoundedCornerShape(18.dp),
    large = RoundedCornerShape(24.dp),
    extraLarge = RoundedCornerShape(32.dp)
)

@Composable
fun BABYTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = BabyDarkColorScheme,
        typography = BabyTypography,
        shapes = BabyShapes,
        content = content
    )
}
