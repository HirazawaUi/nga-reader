package com.ngareader.ui.theme

import androidx.compose.material3.Typography
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp

private val MaterialTypography = Typography()

internal val Typography = MaterialTypography.copy(
    headlineLarge = MaterialTypography.headlineLarge.copy(fontWeight = FontWeight.SemiBold),
    titleLarge = MaterialTypography.titleLarge.copy(fontWeight = FontWeight.SemiBold),
    bodyLarge = MaterialTypography.bodyLarge.copy(lineHeight = 26.sp, letterSpacing = 0.sp),
)
