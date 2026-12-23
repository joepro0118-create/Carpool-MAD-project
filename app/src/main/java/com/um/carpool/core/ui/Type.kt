package com.um.carpool.core.ui

import androidx.compose.material3.Typography
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp

private val MaterialType = Typography()

internal val UmRideTypography = MaterialType.copy(
    headlineMedium = MaterialType.headlineMedium.copy(
        fontSize = 30.sp,
        lineHeight = 35.sp,
        letterSpacing = (-0.65).sp,
        fontWeight = FontWeight.ExtraBold
    ),
    headlineSmall = MaterialType.headlineSmall.copy(
        letterSpacing = (-0.4).sp,
        fontWeight = FontWeight.Bold
    ),
    titleLarge = MaterialType.titleLarge.copy(
        letterSpacing = (-0.25).sp,
        fontWeight = FontWeight.Bold
    ),
    titleMedium = MaterialType.titleMedium.copy(fontWeight = FontWeight.SemiBold),
    bodyLarge = MaterialType.bodyLarge.copy(lineHeight = 23.sp, letterSpacing = 0.sp),
    bodyMedium = MaterialType.bodyMedium.copy(lineHeight = 20.sp, letterSpacing = 0.sp),
    labelLarge = MaterialType.labelLarge.copy(fontWeight = FontWeight.Bold),
    labelMedium = MaterialType.labelMedium.copy(fontWeight = FontWeight.SemiBold)
)
