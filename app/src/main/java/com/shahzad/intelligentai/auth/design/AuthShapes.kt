package com.shahzad.intelligentai.auth.design

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/** Physical geometry shared by authentication components. */
object AuthShapes {
    val Card: Shape = RoundedCornerShape(30.dp)
    val Input: Shape = RoundedCornerShape(15.dp)
    val Button: Shape = RoundedCornerShape(16.dp)
    val Badge: Shape = RoundedCornerShape(999.dp)

    /** One-dp metallic edge; render its highlight along a 45-degree bevel. */
    val BevelWidth: Dp = 1.dp
    const val BevelAngleDegrees: Float = 45f

    val CardRadius: Dp = 30.dp
    val InputRadius: Dp = 15.dp
    val ButtonRadius: Dp = 16.dp
}
