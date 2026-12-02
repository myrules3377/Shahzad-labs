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
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.lerp
import kotlin.math.PI
import kotlin.math.floor
import kotlin.math.sin

@Composable
fun MarineWaterBackground(modifier: Modifier = Modifier) {
    val transition = rememberInfiniteTransition(label = "marine-water")
    val waveShift by transition.animateFloat(
        initialValue = 0f, targetValue = 1f,
        animationSpec = infiniteRepeatable(tween(8500, easing = LinearEasing), RepeatMode.Restart),
        label = "wave-shift"
    )
    // Each fish moves left-to-right. Staggered phases make a new fish enter as the previous one exits.
    val fishTravel by transition.animateFloat(
        initialValue = 0f, targetValue = 1f,
        animationSpec = infiniteRepeatable(tween(17000, easing = LinearEasing), RepeatMode.Restart),
        label = "fish-travel"
    )
    val fishColorCycle by transition.animateFloat(
        initialValue = 0f, targetValue = 4f,
        animationSpec = infiniteRepeatable(tween(18000, easing = LinearEasing), RepeatMode.Restart),
        label = "fish-color-cycle"
    )
    val dolphinTravel by transition.animateFloat(
        initialValue = 0f, targetValue = 1f,
        animationSpec = infiniteRepeatable(tween(22500, easing = LinearEasing), RepeatMode.Restart),
        label = "dolphin-travel"
    )
    val currentShift by transition.animateFloat(
        initialValue = -1f, targetValue = 1f,
        animationSpec = infiniteRepeatable(tween(11500, easing = LinearEasing), RepeatMode.Reverse),
        label = "current-shift"
    )
    Box(modifier.fillMaxSize()) {
        Canvas(Modifier.fillMaxSize()) {
            val w = size.width
            val h = size.height
            drawRect(Brush.verticalGradient(listOf(Color(0xFF021522), Color(0xFF075B6D), Color(0xFF063545), Color(0xFF031A2B))))

            // Continuous layered water currents.
            repeat(7) { band ->
                val y = h * (0.11f + band * 0.125f)
                val path = Path().apply {
                    moveTo(0f, y)
                    for (x in 0..32) {
                        val px = w * x / 32f
                        val phase = (x / 32f + waveShift + band * 0.13f) * (2f * PI.toFloat())
                        val py = y + sin(phase) * (5f + band * 1.8f) + currentShift * (band + 1) * 1.5f
                        lineTo(px, py)
                    }
                }
                drawPath(path, Color(0xFF74F5E4).copy(alpha = 0.16f + band * 0.012f),
                    style = Stroke(width = 2.2f + (band % 2)))
            }

            // Soft bright caustic rays and bubbles add movement without covering content.
            repeat(18) { i ->
                val x = ((i * 0.173f + waveShift * (if (i % 2 == 0) 0.08f else -0.06f)) % 1f) * w
                val y = h * (0.16f + ((i * 37) % 100) / 120f)
                drawCircle(Color(0xFFB9FFF0).copy(alpha = 0.24f), radius = 2.2f + (i % 3), center = Offset(x, y))
            }
            repeat(5) { i ->
                val x = w * (0.12f + i * 0.19f) + currentShift * 24f
                val ray = Path().apply {
                    moveTo(x, 0f)
                    lineTo(x + w * 0.08f, h * 0.50f)
                    lineTo(x + w * 0.15f, h)
                    lineTo(x + w * 0.05f, h)
                    close()
                }
                drawPath(ray, Color(0xFF9AF8EF).copy(alpha = 0.025f))
            }

            val palette = listOf(
                Color(0xFFFFC857),
                Color(0xFF42F5D7),
                Color(0xFFFF6FB5),
                Color(0xFF73A7FF),
                Color(0xFFB7FF57)
            )
            val stage = floor(fishColorCycle).toInt().coerceIn(0, 3)
            val colorFraction = (fishColorCycle - stage).coerceIn(0f, 1f)

            // Four separate swimmers, staggered so fresh fish continuously enter from the left edge.
            val lanes = listOf(0.28f, 0.45f, 0.64f, 0.79f)
            val scales = listOf(0.78f, 0.60f, 0.46f, 0.36f)
            lanes.indices.forEach { i ->
                val phase = (fishTravel + i * 0.25f) % 1f
                val x = -120f + (w + 240f) * phase
                val y = h * lanes[i] + sin((phase * 2f * PI).toFloat()) * 10f
                val from = palette[(stage + i) % palette.size]
                val to = palette[(stage + i + 1) % palette.size]
                drawFish(x, y, scales[i], lerp(from, to, colorFraction))
            }

            // Dolphins travel across the scene on a separate, slower current.
            val dolphinX = -190f + (w + 380f) * dolphinTravel
            drawDolphin(dolphinX, h * 0.53f + sin(dolphinTravel * 2f * PI).toFloat() * 16f, 0.95f)
        }
    }
}

private fun androidx.compose.ui.graphics.drawscope.DrawScope.drawFish(x: Float, y: Float, scale: Float, color: Color) {
    val bodyW = 48f * scale
    val bodyH = 23f * scale
    val body = Path().apply {
        moveTo(x, y)
        cubicTo(x + bodyW * 0.22f, y - bodyH, x + bodyW * 0.73f, y - bodyH, x + bodyW, y)
        cubicTo(x + bodyW * 0.76f, y + bodyH, x + bodyW * 0.24f, y + bodyH, x, y)
        close()
    }
    drawPath(body, color.copy(alpha = 0.94f))
    val highlight = Path().apply {
        moveTo(x + bodyW * 0.24f, y - bodyH * 0.38f)
        cubicTo(x + bodyW * 0.43f, y - bodyH * 0.78f, x + bodyW * 0.71f, y - bodyH * 0.55f, x + bodyW * 0.82f, y - bodyH * 0.16f)
    }
    drawPath(highlight, Color.White.copy(alpha = 0.72f), style = Stroke(width = 2.4f * scale))
    val tail = Path().apply {
        moveTo(x + 2f, y)
        lineTo(x - bodyW * 0.42f, y - bodyH * 0.75f)
        lineTo(x - bodyW * 0.42f, y + bodyH * 0.75f)
        close()
    }
    drawPath(tail, color.copy(alpha = 0.90f))
    val fin = Path().apply {
        moveTo(x + bodyW * 0.42f, y - bodyH * 0.25f)
        lineTo(x + bodyW * 0.55f, y - bodyH * 0.85f)
        lineTo(x + bodyW * 0.69f, y - bodyH * 0.18f)
        close()
    }
    drawPath(fin, color.copy(alpha = 0.9f))
    drawCircle(Color(0xFF062331), radius = 2.5f * scale, center = Offset(x + bodyW * 0.78f, y - bodyH * 0.08f))
    drawCircle(Color.White.copy(alpha = 0.95f), radius = 0.9f * scale, center = Offset(x + bodyW * 0.80f, y - bodyH * 0.13f))
}

private fun androidx.compose.ui.graphics.drawscope.DrawScope.drawDolphin(x: Float, y: Float, scale: Float) {
    val dolphin = Path().apply {
        moveTo(x, y)
        cubicTo(x + 24f * scale, y - 39f * scale, x + 76f * scale, y - 36f * scale, x + 111f * scale, y - 9f * scale)
        cubicTo(x + 128f * scale, y + 1f * scale, x + 148f * scale, y + 7f * scale, x + 171f * scale, y)
        cubicTo(x + 147f * scale, y + 23f * scale, x + 111f * scale, y + 27f * scale, x + 78f * scale, y + 14f * scale)
        cubicTo(x + 55f * scale, y + 8f * scale, x + 38f * scale, y + 23f * scale, x + 28f * scale, y + 40f * scale)
        cubicTo(x + 30f * scale, y + 12f * scale, x + 14f * scale, y + 6f * scale, x, y)
        close()
    }
    drawPath(dolphin, Color(0xFF9CFFF1).copy(alpha = 0.72f))
    val belly = Path().apply {
        moveTo(x + 38f * scale, y + 9f * scale)
        cubicTo(x + 74f * scale, y + 28f * scale, x + 121f * scale, y + 20f * scale, x + 151f * scale, y + 4f * scale)
    }
    drawPath(belly, Color.White.copy(alpha = 0.68f), style = Stroke(width = 2.6f * scale))
    val fin = Path().apply {
        moveTo(x + 79f * scale, y + 11f * scale)
        lineTo(x + 58f * scale, y + 40f * scale)
        lineTo(x + 102f * scale, y + 22f * scale)
        close()
    }
    drawPath(fin, Color(0xFF6CE5DB).copy(alpha = 0.92f))
    drawCircle(Color(0xFF052735), radius = 2.1f * scale, center = Offset(x + 32f * scale, y + 3f * scale))
}
