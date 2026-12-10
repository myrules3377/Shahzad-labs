package com.shahzad.intelligentai.auth.design

import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CardElevation
import androidx.compose.runtime.Composable
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/** Restrained layered depth; avoid broad, muddy shadows and text-area blur. */
object AuthElevation {
    /** Material 3 elevation factories are composable in the current dependency. */
    @Composable
    fun card(): CardElevation = CardDefaults.cardElevation(
        defaultElevation = 16.dp,
        pressedElevation = 12.dp,
        focusedElevation = 18.dp,
        hoveredElevation = 18.dp
    )

    @Composable
    fun raisedCard(): CardElevation = CardDefaults.cardElevation(
        defaultElevation = 20.dp,
        pressedElevation = 14.dp
    )

    /** Physical depth tokens for custom layered surfaces. */
    val Input: Dp = 4.dp
    val Button: Dp = 6.dp
    val Bevel: Dp = 1.dp
    val SpecularEdge: Dp = 1.dp
    val CardAmbientDepth: Dp = 12.dp
    val CardSpotDepth: Dp = 20.dp
}
