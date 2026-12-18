package com.scp.messenger

import androidx.compose.material3.Typography
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp

internal fun scpTypography(): Typography {
    val base=Typography()
    val font=FontFamily.SansSerif
    return base.copy(
        headlineLarge=base.headlineLarge.copy(fontFamily=font,fontWeight=FontWeight.Black,letterSpacing=.2.sp),
        headlineMedium=base.headlineMedium.copy(fontFamily=font,fontWeight=FontWeight.Bold),
        titleLarge=base.titleLarge.copy(fontFamily=font,fontWeight=FontWeight.Bold,letterSpacing=.1.sp),
        titleMedium=base.titleMedium.copy(fontFamily=font,fontWeight=FontWeight.SemiBold),
        bodyLarge=base.bodyLarge.copy(fontFamily=font,lineHeight=24.sp),
        bodyMedium=base.bodyMedium.copy(fontFamily=font,lineHeight=20.sp),
        labelLarge=base.labelLarge.copy(fontFamily=font,fontWeight=FontWeight.SemiBold,letterSpacing=.3.sp)
    )
}
