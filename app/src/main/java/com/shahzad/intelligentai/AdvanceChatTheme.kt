package com.shahzad.intelligentai

import androidx.compose.ui.graphics.Color
import androidx.compose.foundation.BorderStroke
import androidx.compose.ui.unit.dp

/**
 * Single source of truth for the Chat & Community luxury emerald / metallic gold UI.
 * Keep all shared visual values here to prevent inconsistent screens.
 */
internal object AdvanceChatTheme {
    val BackgroundTop = Color(0xFF071A11)
    val BackgroundBottom = Color(0xFF0C261A)
    val ChatBackground = Color(0xFF081B12)
    val Card = Color(0xFF0F2E1E)
    val SearchBackground = Color(0xFF0A2216)
    val Gold = Color(0xFFD4AF37)
    val GoldHighlight = Color(0xFFE8C55A)
    val White = Color(0xFFFFFFFF)
    val SecondaryText = Color(0xFFA8C2B3)

    val OutgoingBubble = Color(0xFF264D24)
    val OutgoingBorder = Color(0xFF4E7A42)
    val IncomingBubble = Color(0xFF163325)
    val IncomingBorder = Color(0xFF244D39)

    val AiBadge = Gold
    val TranslationBadge = Color(0xFF2E8B57)
    val SafeBadge = Color(0xFF2563EB)
    val PillBackground = Color(0xFF0D2B1D)
    val VoicePlay = Color(0xFF2563EB)
    val DocumentBlue = Color(0xFF2563EB)

    val GoldBorder = BorderStroke(1.dp, Gold)
}
