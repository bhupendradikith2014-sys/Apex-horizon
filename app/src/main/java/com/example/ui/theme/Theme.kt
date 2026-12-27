package com.example.ui.theme

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.unit.dp

private val ApexColorScheme = darkColorScheme(
    primary = ApexCrimson,
    onPrimary = PureWhite,
    primaryContainer = CarbonElevated,
    onPrimaryContainer = PureWhite,
    secondary = NitroCyan,
    onSecondary = ObsidianBg,
    tertiary = SolarAmber,
    onTertiary = ObsidianBg,
    background = ObsidianBg,
    onBackground = PureWhite,
    surface = CarbonSurface,
    onSurface = PureWhite,
    surfaceVariant = CarbonElevated,
    onSurfaceVariant = MutedText,
    outline = SlateBorder
)

private val ApexShapes = Shapes(
    small = RoundedCornerShape(8.dp),
    medium = RoundedCornerShape(14.dp),
    large = RoundedCornerShape(20.dp)
)

@Composable
fun ApexHorizonTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = ApexColorScheme,
        typography = Typography,
        shapes = ApexShapes,
        content = content
    )
}
