package com.next.papertrade.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

private val PaperTradeColors = darkColorScheme(
    primary = Color(0xFF55D6A5),
    onPrimary = Color(0xFF06291E),
    secondary = Color(0xFFA9B7C8),
    background = Color(0xFF0C1119),
    onBackground = Color(0xFFF0F4F8),
    surface = Color(0xFF141D29),
    onSurface = Color(0xFFF0F4F8),
    surfaceVariant = Color(0xFF202D3B),
    onSurfaceVariant = Color(0xFFA9B7C8),
    outline = Color(0xFF39495B),
    error = Color(0xFFFF8795)
)

@Composable
fun PaperTradeTheme(content: @Composable () -> Unit) {
    MaterialTheme(colorScheme = PaperTradeColors, typography = Typography, content = content)
}
