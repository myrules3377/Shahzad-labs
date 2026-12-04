package com.shahzad.intelligentai

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

data class VipWallpaper(val id: String, val title: String, val colors: List<Color>, val symbol: String)

val vipWallpapers = listOf(
    VipWallpaper("forest", "Emerald Forest", listOf(Color(0xFF071D18), Color(0xFF146B45), Color(0xFFB7A45B)), "🌲"),
    VipWallpaper("aurora", "Aurora Crown", listOf(Color(0xFF081A44), Color(0xFF3C2D82), Color(0xFF19AFA5)), "✦"),
    VipWallpaper("sunset", "Royal Sunset", listOf(Color(0xFF35104D), Color(0xFFB43E65), Color(0xFFFFB45E)), "☀"),
    VipWallpaper("nebula", "Cosmic Nebula", listOf(Color(0xFF090D2B), Color(0xFF4C287D), Color(0xFF1B6B92)), "✧"),
    VipWallpaper("crystal", "Crystal Lagoon", listOf(Color(0xFF062C43), Color(0xFF087E8B), Color(0xFF62D7C7)), "◇"),
    VipWallpaper("royal", "Royal Gold", listOf(Color(0xFF171328), Color(0xFF594021), Color(0xFFD6AD55)), "♛")
)

@Composable
fun VipWallpaperBackground(modifier: Modifier = Modifier, wallpaperId: String = "ocean") {
    if (wallpaperId == "ocean") {
        MarineWaterBackground(modifier)
        return
    }
    val item = vipWallpapers.firstOrNull { it.id == wallpaperId } ?: vipWallpapers.first()
    Canvas(modifier.fillMaxSize()) {
        drawRect(Brush.linearGradient(item.colors, start = Offset.Zero, end = Offset(size.width, size.height)))
        if (item.id == "forest") {
            val w = size.width
            val h = size.height
            repeat(9) { i ->
                val x = w * (i + 0.5f) / 9f
                drawRect(Color(0xFF35271C).copy(alpha = 0.8f), Offset(x - 10f, h * 0.24f), androidx.compose.ui.geometry.Size(20f, h * 0.78f))
                drawCircle(Color(0xFF0B3F2B).copy(alpha = 0.82f), w * 0.12f, Offset(x, h * (0.20f + (i % 3) * 0.035f)))
            }
            // A tiny park ranger tending a new sapling, a calm nature scene.
            drawCircle(Color(0xFFFFD58A), 11f, Offset(w * 0.52f, h * 0.72f))
            drawLine(Color(0xFF193B2B), Offset(w * 0.52f, h * 0.73f), Offset(w * 0.52f, h * 0.82f), 7f)
            drawLine(Color(0xFF193B2B), Offset(w * 0.52f, h * 0.77f), Offset(w * 0.48f, h * 0.80f), 4f)
            drawLine(Color(0xFF193B2B), Offset(w * 0.52f, h * 0.77f), Offset(w * 0.56f, h * 0.80f), 4f)
            drawLine(Color(0xFFB7FF8A), Offset(w * 0.65f, h * 0.85f), Offset(w * 0.65f, h * 0.75f), 3f)
            drawCircle(Color(0xFF72E58C), 12f, Offset(w * 0.62f, h * 0.75f))
            drawCircle(Color(0xFF9BFF9D), 12f, Offset(w * 0.68f, h * 0.75f))
        } else {
            repeat(34) { i ->
                val x = size.width * ((i * 37 % 97) / 100f)
                val y = size.height * ((i * 61 % 93) / 100f)
                drawCircle(Color.White.copy(alpha = 0.16f), 2f + (i % 3), Offset(x, y))
            }
        }
    }
}

@Composable
fun VipWallpaperPickerScreen(selectedId: String, enabled: Boolean, onSelect: (String) -> Unit) {
    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        item {
            Text("VIP WALLPAPERS", fontSize = 20.sp, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.primary)
            Text(if (enabled) "Wallpaper select karein; change poore app mein foran apply hoga." else "Administrator ne wallpapers feature OFF kiya hua hai.", fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        items(vipWallpapers) { wallpaper ->
            Card(Modifier.fillMaxWidth().clickable(enabled = enabled) { onSelect(wallpaper.id) }, shape = RoundedCornerShape(18.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(10.dp)) {
                    Box(Modifier.size(112.dp, 72.dp)) {
                        VipWallpaperBackground(Modifier.fillMaxSize(), wallpaper.id)
                        Text(wallpaper.symbol, Modifier.align(Alignment.Center), color = Color.White, fontSize = 28.sp)
                    }
                    Column(Modifier.weight(1f).padding(start = 12.dp)) {
                        Text(wallpaper.title, fontWeight = FontWeight.Bold)
                        Text(if (selectedId == wallpaper.id) "Currently selected" else "Tap to apply", fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    if (selectedId == wallpaper.id) Text("✓", color = MaterialTheme.colorScheme.primary, fontSize = 20.sp, fontWeight = FontWeight.Bold)
                }
            }
        }
        item {
            Card(Modifier.fillMaxWidth().clickable(enabled = enabled) { onSelect("ocean") }) {
                Row(Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text("Ocean Motion", Modifier.weight(1f), fontWeight = FontWeight.Bold)
                    if (selectedId == "ocean") Text("✓", color = MaterialTheme.colorScheme.primary)
                }
            }
        }
    }
}
