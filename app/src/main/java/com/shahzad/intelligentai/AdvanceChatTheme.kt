package com.shahzad.intelligentai

import androidx.compose.ui.graphics.Color
import androidx.compose.foundation.BorderStroke
import androidx.compose.ui.unit.dp

/**
 * Single source of truth for the Chat & Community luxury emerald / metallic gold UI.
 * Keep all shared visual values here to prevent inconsistent screens.
 */
internal object AdvanceChatTheme {
    val BackgroundTop = Color(0xFF061525)
    val BackgroundBottom = Color(0xFF0A2A3C)
    val ChatBackground = Color(0xFF071827)
    val Card = Color(0xFF102C40)
    val SearchBackground = Color(0xFF0B2335)
    val Gold = Color(0xFFFFC857)
    val GoldHighlight = Color(0xFFFFDA7A)
    val White = Color(0xFFFFFFFF)
    val SecondaryText = Color(0xFFB8D8E8)

    val OutgoingBubble = Color(0xFF164A65)
    val OutgoingBorder = Color(0xFF2D8DB0)
    val IncomingBubble = Color(0xFF132F48)
    val IncomingBorder = Color(0xFF28607C)

    val AiBadge = Gold
    val TranslationBadge = Color(0xFF2E8B57)
    val SafeBadge = Color(0xFF2563EB)
    val PillBackground = Color(0xFF12334A)
    val VoicePlay = Color(0xFF2563EB)
    val DocumentBlue = Color(0xFF2563EB)

    val GoldBorder = BorderStroke(1.dp, Gold)
}
