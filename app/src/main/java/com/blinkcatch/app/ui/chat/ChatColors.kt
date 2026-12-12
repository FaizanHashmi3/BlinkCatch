package com.blinkcatch.app.ui.chat

import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color

object ChatColors {
    val Background = Color(0xFF0A0A0C)
    val Surface = Color(0xFF121214)
    val SurfaceElevated = Color(0xFF1A1A1E)
    val Border = Color(0xFF2A2A2E)
    val TextPrimary = Color(0xFFFFFFFF)
    val TextSecondary = Color(0xFFA1A1A8)
    val TextMuted = Color(0xFF77777F)
    val Primary = Color(0xFF00A3FF)
    val Secondary = Color(0xFF00D2FF)
    val Error = Color(0xFFFF7B7B)
    val ErrorBackground = Color(0xFF261517)
    val Success = Color(0xFF7BDDA0)

    val PrimaryGradient = Brush.linearGradient(
        colors = listOf(Secondary, Primary, Color(0xFF007ACC))
    )
}
