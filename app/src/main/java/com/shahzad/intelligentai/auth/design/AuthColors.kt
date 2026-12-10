package com.shahzad.intelligentai.auth.design

import androidx.compose.ui.graphics.Color

/** Shared high-contrast palette for independent User and Admin auth surfaces. */
object AuthColors {
    val Obsidian = Color(0xFF07090F)
    val Graphite = Color(0xFF111624)
    val Surface = Color(0xFF121A27)
    val Raised = Color(0xFF1A2636)
    val InputWell = Color(0xFF0B111B)
    val PrimaryInk = Color(0xFFF4F7FB)
    val SecondaryInk = Color(0xFFAAB6C7)
    val Jade = Color(0xFF35D39A)
    val Gold = Color(0xFFE7BC68)
    val Crimson = Color(0xFFF06B73)
    val Border = Color(0xFF344154)
    val Muted = Color(0xFF738196)

    object User {
        val Accent = Jade
        val AccentSurface = Color(0xFF102B25)
    }

    object Admin {
        val Accent = Gold
        val AccentSurface = Color(0xFF302719)
    }
}
