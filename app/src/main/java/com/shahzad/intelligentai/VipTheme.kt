package com.shahzad.intelligentai

import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import kotlin.math.floor

/** Seven restrained black/red-led palettes; the entire app shares one smooth cycle. */
internal data class VipPalette(
    val background: Color,
    val panel: Color,
    val accent: Color,
    val secondary: Color,
    val glow: Color
)

private val vipPalettes = listOf(
    VipPalette(Color(0xFF08090D), Color(0xFF17131A), Color(0xFFFF3B4F), Color(0xFFFF806A), Color(0xFF8E1028)),
    VipPalette(Color(0xFF09080C), Color(0xFF1B1118), Color(0xFFE53955), Color(0xFFFFB36B), Color(0xFF7B1635)),
    VipPalette(Color(0xFF090A0D), Color(0xFF17151B), Color(0xFFFF5147), Color(0xFFD9A0A8), Color(0xFF8C2929)),
    VipPalette(Color(0xFF08090C), Color(0xFF19121A), Color(0xFFFF2F6D), Color(0xFFFF9A76), Color(0xFF741C4A)),
    VipPalette(Color(0xFF0A090B), Color(0xFF1B1513), Color(0xFFE94B35), Color(0xFFE7B46A), Color(0xFF8B321C)),
    VipPalette(Color(0xFF08090D), Color(0xFF17121C), Color(0xFFDA3C63), Color(0xFFB89BFF), Color(0xFF63245A)),
    VipPalette(Color(0xFF09090B), Color(0xFF191416), Color(0xFFFF604D), Color(0xFFE6C18A), Color(0xFF922A25))
)

@Composable
internal fun rememberVipPalette(): VipPalette {
    val transition = rememberInfiniteTransition(label = "vip-wallpaper-cycle")
    val progress by transition.animateFloat(
        initialValue = 0f,
        targetValue = vipPalettes.size.toFloat(),
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 84000),
            repeatMode = RepeatMode.Restart
        ),
        label = "vip-palette-progress"
    )
    val index = floor(progress).toInt().coerceIn(0, vipPalettes.lastIndex)
    val next = (index + 1) % vipPalettes.size
    val fraction = progress - floor(progress)
    val from = vipPalettes[index]
    val to = vipPalettes[next]
    return VipPalette(
        lerp(from.background, to.background, fraction),
        lerp(from.panel, to.panel, fraction),
        lerp(from.accent, to.accent, fraction),
        lerp(from.secondary, to.secondary, fraction),
        lerp(from.glow, to.glow, fraction)
    )
}

/** Animated radial wallpaper, applied behind every destination and navigation surface. */
internal fun Modifier.vipWallpaper(palette: VipPalette): Modifier = drawBehind {
    drawRect(palette.background)
    drawRect(
        brush = Brush.radialGradient(
            colors = listOf(palette.glow.copy(alpha = 0.23f), Color.Transparent),
            center = Offset(size.width * 0.82f, size.height * 0.18f),
            radius = size.maxDimension * 0.82f
        )
    )
    drawRect(
        brush = Brush.radialGradient(
            colors = listOf(palette.accent.copy(alpha = 0.10f), Color.Transparent),
            center = Offset(size.width * 0.12f, size.height * 0.82f),
            radius = size.maxDimension * 0.72f
        )
    )
}
