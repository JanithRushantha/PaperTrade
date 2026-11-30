package com.next.papertrade.ui.theme

import androidx.compose.material3.Typography
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp

private fun type(size: Int, line: Int, weight: FontWeight, tracking: Double = 0.0) = TextStyle(
    fontFamily = FontFamily.SansSerif,
    fontWeight = weight,
    fontSize = size.sp,
    lineHeight = line.sp,
    letterSpacing = tracking.sp,
    fontFeatureSettings = "'tnum'"
)

val Typography = Typography(
    displaySmall = type(36, 43, FontWeight.SemiBold, -1.2),
    headlineLarge = type(30, 37, FontWeight.SemiBold, -0.8),
    headlineMedium = type(26, 33, FontWeight.SemiBold, -0.5),
    headlineSmall = type(22, 28, FontWeight.SemiBold, -0.3),
    titleLarge = type(21, 28, FontWeight.SemiBold, -0.3),
    titleMedium = type(16, 22, FontWeight.SemiBold),
    titleSmall = type(14, 20, FontWeight.Medium),
    bodyLarge = type(16, 24, FontWeight.Normal),
    bodyMedium = type(14, 20, FontWeight.Normal),
    bodySmall = type(12, 18, FontWeight.Normal),
    labelLarge = type(14, 20, FontWeight.Medium),
    labelMedium = type(12, 17, FontWeight.Medium, 0.15),
    labelSmall = type(11, 16, FontWeight.Medium, 0.2)
)
