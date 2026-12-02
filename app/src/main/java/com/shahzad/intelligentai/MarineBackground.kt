package com.shahzad.intelligentai

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import kotlin.math.PI
import kotlin.math.sin

@Composable
fun MarineWaterBackground(modifier: Modifier = Modifier) {
    val transition = rememberInfiniteTransition(label = "marine-water")
    val waveShift by transition.animateFloat(
        initialValue = 0f, targetValue = 1f,
        animationSpec = infiniteRepeatable(tween(9000, easing = LinearEasing), RepeatMode.Restart),
        label = "wave-shift"
    )
    val fishShift by transition.animateFloat(
        initialValue = -0.2f, targetValue = 1.2f,
        animationSpec = infiniteRepeatable(tween(18000, easing = LinearEasing), RepeatMode.Restart),
        label = "fish-shift"
    )
    val dolphinShift by transition.animateFloat(
        initialValue = 1.15f, targetValue = -0.25f,
        animationSpec = infiniteRepeatable(tween(23000, easing = LinearEasing), RepeatMode.Restart),
        label = "dolphin-shift"
    )
    Box(modifier.fillMaxSize()) {
        Canvas(Modifier.fillMaxSize()) {
            val w = size.width
            val h = size.height
            drawRect(Brush.verticalGradient(listOf(Color(0xFF03131F), Color(0xFF075565), Color(0xFF032B3A))))
            repeat(5) { band ->
                val y = h * (0.18f + band * 0.18f)
                val path = Path().apply {
                    moveTo(0f, y)
                    for (x in 0..24) {
                        val px = w * x / 24f
                        val phase = (x / 24f + waveShift + band * 0.17f) * (2f * PI.toFloat())
                        val py = y + sin(phase) * (7f + band * 2f)
                        lineTo(px, py)
                    }
                }
                drawPath(path, Color(0xFF62E4D8).copy(alpha = 0.10f + band * 0.018f),
                    style = Stroke(width = 2.dpToPx()))
            }
            repeat(18) { i ->
                val x = ((i * 0.173f + waveShift * (if (i % 2 == 0) 0.06f else -0.04f)) % 1f) * w
                val y = h * (0.22f + ((i * 37) % 100) / 125f)
                drawCircle(Color(0xFFB2F8E9).copy(alpha = 0.14f), radius = 2f + (i % 3), center = Offset(x, y))
            }
            drawFish(w * fishShift, h * 0.32f, 0.72f, Color(0xFFFFD38E))
            drawFish(w * (1.1f - fishShift), h * 0.60f, 0.45f, Color(0xFF8DE9E1))
            drawFish(w * ((fishShift + 0.42f) % 1.3f), h * 0.77f, 0.32f, Color(0xFFB3D9F5))
            drawDolphin(w * dolphinShift, h * 0.47f, 1.05f)
        }
    }
}

private fun androidx.compose.ui.graphics.drawscope.DrawScope.drawFish(x: Float, y: Float, scale: Float, color: Color) {
    val bodyW = 44f * scale
    val bodyH = 22f * scale
    val body = Path().apply {
        moveTo(x, y)
        cubicTo(x + bodyW * 0.25f, y - bodyH, x + bodyW * 0.75f, y - bodyH, x + bodyW, y)
        cubicTo(x + bodyW * 0.75f, y + bodyH, x + bodyW * 0.25f, y + bodyH, x, y)
        close()
    }
    drawPath(body, color.copy(alpha = 0.70f))
    val tail = Path().apply {
        moveTo(x, y)
        lineTo(x - bodyW * 0.42f, y - bodyH * 0.70f)
        lineTo(x - bodyW * 0.42f, y + bodyH * 0.70f)
        close()
    }
    drawPath(tail, color.copy(alpha = 0.58f))
    drawCircle(Color(0xFF082532), radius = 1.9f * scale, center = Offset(x + bodyW * 0.76f, y - bodyH * 0.1f))
}

private fun androidx.compose.ui.graphics.drawscope.DrawScope.drawDolphin(x: Float, y: Float, scale: Float) {
    val p = Path().apply {
        moveTo(x, y)
        cubicTo(x + 24f * scale, y - 38f * scale, x + 74f * scale, y - 31f * scale, x + 104f * scale, y - 8f * scale)
        cubicTo(x + 120f * scale, y + 4f * scale, x + 135f * scale, y + 8f * scale, x + 153f * scale, y + 1f * scale)
        cubicTo(x + 132f * scale, y + 22f * scale, x + 101f * scale, y + 25f * scale, x + 75f * scale, y + 14f * scale)
        cubicTo(x + 56f * scale, y + 8f * scale, x + 39f * scale, y + 20f * scale, x + 30f * scale, y + 34f * scale)
        cubicTo(x + 31f * scale, y + 8f * scale, x + 17f * scale, y + 4f * scale, x, y)
        close()
    }
    drawPath(p, Color(0xFFB0F1EB).copy(alpha = 0.30f))
    val fin = Path().apply {
        moveTo(x + 72f * scale, y + 10f * scale)
        lineTo(x + 57f * scale, y + 38f * scale)
        lineTo(x + 91f * scale, y + 19f * scale)
        close()
    }
    drawPath(fin, Color(0xFFB0F1EB).copy(alpha = 0.28f))
}

private fun Int.dpToPx(): Float = this.toFloat()
