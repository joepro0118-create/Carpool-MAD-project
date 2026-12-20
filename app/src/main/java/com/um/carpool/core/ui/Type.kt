package com.um.carpool.core.ui

import androidx.compose.material3.Typography
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp

private val MaterialType = Typography()

internal val UmRideTypography = MaterialType.copy(
    headlineSmall = MaterialType.headlineSmall.copy(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.Bold
    ),
    titleLarge = MaterialType.titleLarge.copy(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.SemiBold
    ),
    titleMedium = MaterialType.titleMedium.copy(fontWeight = FontWeight.SemiBold),
    bodyLarge = MaterialType.bodyLarge.copy(lineHeight = 25.sp),
    bodyMedium = MaterialType.bodyMedium.copy(lineHeight = 21.sp),
    labelLarge = MaterialType.labelLarge.copy(fontWeight = FontWeight.SemiBold)
)
