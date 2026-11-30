package com.next.papertrade.ui.theme

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp

private val PaperTradeColors = darkColorScheme(
    primary = Mint,
    onPrimary = MintInk,
    primaryContainer = Color(0xFF193B31),
    onPrimaryContainer = Mint,
    secondary = Muted,
    onSecondary = Ink,
    secondaryContainer = Raised,
    onSecondaryContainer = Frost,
    tertiary = Amber,
    onTertiary = Ink,
    background = Ink,
    onBackground = Frost,
    surface = Panel,
    onSurface = Frost,
    surfaceVariant = Raised,
    onSurfaceVariant = Muted,
    surfaceTint = Mint,
    surfaceContainerLowest = Ink,
    surfaceContainerLow = Panel,
    surfaceContainer = Panel,
    surfaceContainerHigh = Raised,
    surfaceContainerHighest = Raised,
    outline = Border,
    outlineVariant = Color(0xFF243443),
    error = Loss,
    onError = Color(0xFF390E18),
    errorContainer = Color(0xFF39212A),
    onErrorContainer = Loss
)

private val PaperTradeShapes = Shapes(
    extraSmall = RoundedCornerShape(6.dp),
    small = RoundedCornerShape(10.dp),
    medium = RoundedCornerShape(14.dp),
    large = RoundedCornerShape(18.dp),
    extraLarge = RoundedCornerShape(24.dp)
)

@Composable
fun PaperTradeTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = PaperTradeColors,
        typography = Typography,
        shapes = PaperTradeShapes,
        content = content
    )
}
