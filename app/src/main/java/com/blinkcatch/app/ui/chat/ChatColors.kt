package com.blinkcatch.app.ui.chat

import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color

object ChatColors {
    val Background = Color(0xFF0B0B0C)
    val Surface = Color(0xFF141416)
    val SurfaceElevated = Color(0xFF1B1B1E)
    val Border = Color(0xFF2A2A2E)
    val TextPrimary = Color(0xFFF4F4F5)
    val TextSecondary = Color(0xFFA1A1A8)
    val TextMuted = Color(0xFF77777F)
    val Gold = Color(0xFFF0C56B)
    val GoldLight = Color(0xFFFBE3A6)
    val GoldDeep = Color(0xFFC9963D)
    val Error = Color(0xFFFF7B7B)
    val ErrorBackground = Color(0xFF261517)
    val Success = Color(0xFF7BDDA0)

    val GoldGradient = Brush.linearGradient(
        colors = listOf(GoldLight, Gold, GoldDeep)
    )
}
