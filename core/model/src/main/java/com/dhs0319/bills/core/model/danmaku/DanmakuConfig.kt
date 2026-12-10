package com.dhs0319.bills.core.model

import androidx.compose.runtime.Immutable

@Immutable
data class DanmakuConfig(
    val enabled: Boolean = true,
    val areaPercent: Int = 100,
    val opacity: Float = 1f,
    val textScale: Float = 1f,
    val fontWeight: Int = 400,
    val speed: Float = 1f,
    val densityLevel: Int = 1,
    val weightFilterLevel: Int = 2,
    val mergeDuplicates: Boolean = true,
    val showTop: Boolean = true,
    val showBottom: Boolean = true,
    val showScrollRl: Boolean = true
)
