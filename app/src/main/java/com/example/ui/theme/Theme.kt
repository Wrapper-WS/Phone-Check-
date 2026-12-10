package com.example.ui.theme

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.unit.dp

private val PhoneCheckColorScheme = darkColorScheme(
    primary = TealPrimary,
    onPrimary = TealOnPrimary,
    primaryContainer = TrackNavy,
    onPrimaryContainer = TextPrimary,
    secondary = TealGlow,
    onSecondary = TealOnPrimary,
    background = BgMidnight,
    onBackground = TextPrimary,
    surface = CardSurface,
    onSurface = TextPrimary,
    surfaceVariant = TrackNavy,
    onSurfaceVariant = TextMuted,
    outline = BorderSlate,
    outlineVariant = BorderSlate,
    error = GaugeRed,
    onError = TealOnPrimary,
)

val PhoneCheckShapes = Shapes(
    small = RoundedCornerShape(12.dp),
    medium = RoundedCornerShape(16.dp),
    large = RoundedCornerShape(20.dp),
    extraLarge = RoundedCornerShape(28.dp),
)

@Composable
fun PhoneCheckTheme(
    content: @Composable () -> Unit,
) {
    MaterialTheme(
        colorScheme = PhoneCheckColorScheme,
        typography = PhoneCheckTypography,
        shapes = PhoneCheckShapes,
        content = content,
    )
}
