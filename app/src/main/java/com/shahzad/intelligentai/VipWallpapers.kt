package com.shahzad.intelligentai

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import coil.compose.AsyncImage
import android.net.Uri
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import java.io.ByteArrayOutputStream
import android.widget.Toast
import kotlinx.coroutines.launch
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject

data class VipWallpaper(val id: String, val title: String, val colors: List<Color>, val symbol: String)

private suspend fun compressWallpaperImage(context: android.content.Context, uri: Uri): ByteArray = withContext(Dispatchers.IO) {
    val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
    val boundsStream = context.contentResolver.openInputStream(uri)
        ?: error("Wallpaper file open nahi hui.")
    boundsStream.use { BitmapFactory.decodeStream(it, null, bounds) }
    require(bounds.outWidth > 0 && bounds.outHeight > 0) { "Selected file valid image nahi hai." }
    var sample = 1
    while (maxOf(bounds.outWidth, bounds.outHeight) / sample > 1800) sample *= 2
    val options = BitmapFactory.Options().apply { inSampleSize = sample; inPreferredConfig = Bitmap.Config.RGB_565 }
    var bitmap = context.contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, options) }
        ?: error("Wallpaper image decode nahi hui.")
    var current = bitmap
    try {
        while (true) {
            for (quality in listOf(84, 78, 72, 66, 60, 54)) {
                val output = ByteArrayOutputStream()
                current.compress(Bitmap.CompressFormat.JPEG, quality, output)
                val bytes = output.toByteArray()
                if (bytes.size in 100..1_200_000) return@withContext bytes
            }
            val nextWidth = (current.width * 0.78f).toInt().coerceAtLeast(1)
            val nextHeight = (current.height * 0.78f).toInt().coerceAtLeast(1)
            require(nextWidth >= 480 && nextHeight >= 480) { "Image ko 1.2 MB se neeche compress nahi kiya ja saka." }
            val scaled = Bitmap.createScaledBitmap(current, nextWidth, nextHeight, true)
            if (current !== bitmap) current.recycle()
            current = scaled
        }
        @Suppress("UNREACHABLE_CODE")
        ByteArray(0)
    } finally {
        if (current !== bitmap) current.recycle()
        bitmap.recycle()
    }
}


val vipWallpapers = listOf(
    VipWallpaper("forest", "Emerald Forest", listOf(Color(0xFF071D18), Color(0xFF146B45), Color(0xFFB7A45B)), "🌲"),
    VipWallpaper("aurora", "Aurora Crown", listOf(Color(0xFF081A44), Color(0xFF3C2D82), Color(0xFF19AFA5)), "✦"),
    VipWallpaper("sunset", "Royal Sunset", listOf(Color(0xFF35104D), Color(0xFFB43E65), Color(0xFFFFB45E)), "☀"),
    VipWallpaper("nebula", "Cosmic Nebula", listOf(Color(0xFF090D2B), Color(0xFF4C287D), Color(0xFF1B6B92)), "✧"),
    VipWallpaper("crystal", "Crystal Lagoon", listOf(Color(0xFF062C43), Color(0xFF087E8B), Color(0xFF62D7C7)), "◇"),
    VipWallpaper("royal", "Royal Gold", listOf(Color(0xFF171328), Color(0xFF594021), Color(0xFFD6AD55)), "♛"),
    VipWallpaper("boys_favorite", "Boys Favorite", listOf(Color(0xFF050914), Color(0xFF15385A), Color(0xFF6C2C85)), "★"),
    VipWallpaper("girls_favorite", "Girls Favorite", listOf(Color(0xFF32142F), Color(0xFF9A477F), Color(0xFFE9B6D4)), "✿")
)

object GlobalWallpaperRotation {
    fun chooseCandidate(
        candidates: List<String>,
        recent: List<String>,
        seed: Long,
        preferredId: String? = null,
        preferredPercent: Int = 70
    ): String? {
        val unique = candidates.filter { it.isNotBlank() }.distinct()
        if (unique.isEmpty()) return null
        val random = kotlin.random.Random(seed)
        if (preferredId != null && preferredId in unique &&
            random.nextInt(100) < preferredPercent.coerceIn(0, 100)) return preferredId
        val fresh = unique.filterNot { it in recent.takeLast(3) && it != preferredId }
        val alternatives = fresh.filterNot { it == preferredId }
        val pool = alternatives.ifEmpty { unique.filterNot { it == preferredId }.ifEmpty { unique } }
        return pool[random.nextInt(pool.size)]
    }
}

@Composable
fun VipWallpaperBackground(modifier: Modifier = Modifier, wallpaperId: String = "ocean", vault: SecureVault? = null) {
    if (wallpaperId.startsWith("shared_") && vault != null) {
        val baseUrl = vault.backendBaseUrl().trimEnd('/')
        AsyncImage(model = "$baseUrl/v1/wallpapers/$wallpaperId", contentDescription = "Shared VIP wallpaper",
            modifier = modifier.fillMaxSize(), contentScale = ContentScale.Crop)
        return
    }
    if (wallpaperId.startsWith("custom_") && vault != null) {
        val rows = runCatching { JSONArray(vault.get("vip_custom_wallpapers") ?: "[]") }.getOrElse { JSONArray() }
        val row = (0 until rows.length()).mapNotNull { rows.optJSONObject(it) }.firstOrNull { it.optString("id") == wallpaperId }
        val uri = row?.optString("uri").orEmpty()
        if (uri.isNotBlank()) {
            AsyncImage(model = Uri.parse(uri), contentDescription = row?.optString("title") ?: "VIP wallpaper",
                modifier = modifier.fillMaxSize(), contentScale = ContentScale.Crop)
            return
        }
    }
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
fun VipWallpaperPickerScreen(
    selectedId: String,
    enabled: Boolean,
    isAdmin: Boolean,
    vault: SecureVault,
    token: String,
    personalOverride: Boolean = false,
    onUseAdminDefault: () -> Unit = {},
    onSelect: (String) -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var refresh by remember { mutableIntStateOf(0) }
    var wallpaperTitle by remember { mutableStateOf("") }
    var pendingWallpaperUri by remember { mutableStateOf<Uri?>(null) }
    var globalEnabled by remember(enabled) { mutableStateOf(enabled) }
    var sharedWallpapers by remember { mutableStateOf(JSONArray()) }
    var globalDefaultWallpaperId by remember { mutableStateOf("") }
    var uploading by remember { mutableStateOf(false) }
    val baseUrl = vault.backendBaseUrl()
    LaunchedEffect(baseUrl, token, refresh, personalOverride) {
        runCatching { HubApi.wallpaperCatalog(baseUrl, token) }
            .onSuccess {
                sharedWallpapers = it.optJSONArray("wallpapers") ?: JSONArray()
                globalDefaultWallpaperId = it.optString("defaultWallpaperId")
                if (globalDefaultWallpaperId.startsWith("shared_") && !personalOverride) {
                    onSelect(globalDefaultWallpaperId)
                    onUseAdminDefault()
                }
            }
            .onFailure { Toast.makeText(context, "Shared wallpapers load nahi huay: ${it.message}", Toast.LENGTH_LONG).show() }
    }
    val custom = remember(refresh) {
        val rows = runCatching { JSONArray(vault.get("vip_custom_wallpapers") ?: "[]") }.getOrElse { JSONArray() }
        (0 until rows.length()).mapNotNull { rows.optJSONObject(it) }
    }
    val imagePicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri: Uri? ->
        if (uri != null) {
            runCatching { context.contentResolver.takePersistableUriPermission(uri, android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION) }
            pendingWallpaperUri = uri
        }
    }
    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        item {
            Text("VIP WALLPAPERS", fontSize = 20.sp, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.primary)
            Text(if (globalEnabled) "Wallpaper select karein; change poore app mein foran apply hoga." else "Administrator ne wallpapers feature OFF kiya hua hai.",
                fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
            if (globalDefaultWallpaperId.startsWith("shared_")) {
                Text("Admin global default is available to all users.", fontSize = 11.sp,
                    color = MaterialTheme.colorScheme.secondary, fontWeight = FontWeight.SemiBold)
                OutlinedButton(enabled = globalEnabled, onClick = {
                    onSelect(globalDefaultWallpaperId)
                    onUseAdminDefault()
                }, modifier = Modifier.fillMaxWidth()) { Text("Use Admin global wallpaper") }
            }
            if (isAdmin) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("Wallpapers enabled", Modifier.weight(1f), fontWeight = FontWeight.SemiBold)
                    Switch(checked = globalEnabled, onCheckedChange = { next ->
                        scope.launch {
                            runCatching {
                                HubApi.updateAdminConfig(
                                    vault.backendBaseUrl(),
                                    token,
                                    JSONObject().put("features", JSONObject().put("wallpapers", next))
                                )
                            }.onSuccess {
                                globalEnabled = next
                                vault.put("vip_wallpapers_enabled", next.toString())
                            }.onFailure {
                                Toast.makeText(context, "Server setting update nahi hui: ${it.message}", Toast.LENGTH_LONG).show()
                            }
                        }
                    })
                }
                Text("Add New wallpaper (Admin only • total limit 100)", fontWeight = FontWeight.Bold)
                Text("Voice wallpaper fallback ke liye title exactly: Boys Favorite", fontSize = 11.sp, color = MaterialTheme.colorScheme.secondary)
                OutlinedTextField(wallpaperTitle, { wallpaperTitle = it.take(80) },
                    modifier = Modifier.fillMaxWidth(), label = { Text("Wallpaper name") }, singleLine = true)
                OutlinedButton(onClick = { imagePicker.launch(arrayOf("image/*")) }, modifier = Modifier.fillMaxWidth()) {
                    Text("Choose downloaded wallpaper")
                }
                if (pendingWallpaperUri != null) {
                    AsyncImage(model = pendingWallpaperUri, contentDescription = "Wallpaper preview",
                        modifier = Modifier.fillMaxWidth().height(150.dp), contentScale = ContentScale.Crop)
                    Button(enabled = !uploading && !token.isBlank(), onClick = {
                        val uri = pendingWallpaperUri
                        if (wallpaperTitle.isBlank()) {
                            Toast.makeText(context, "Pehle wallpaper ka naam likhein.", Toast.LENGTH_SHORT).show()
                        } else if (uri == null) {
                            Toast.makeText(context, "Pehle image select karein.", Toast.LENGTH_SHORT).show()
                        } else {
                            scope.launch {
                                uploading = true
                                runCatching {
                                    val bytes = compressWallpaperImage(context, uri)
                                    HubApi.uploadAdminWallpaper(baseUrl, token, wallpaperTitle.trim(), "image/jpeg", bytes)
                                }.onSuccess {
                                    wallpaperTitle = ""
                                    pendingWallpaperUri = null
                                    refresh++
                                    Toast.makeText(context, "Wallpaper server par publish ho gaya. Ab tamam users ki shared gallery mein available hai.", Toast.LENGTH_LONG).show()
                                }.onFailure {
                                    Toast.makeText(context, "Wallpaper upload failed: ${it.message}", Toast.LENGTH_LONG).show()
                                }
                                uploading = false
                            }
                        }
                    }, modifier = Modifier.fillMaxWidth()) { Text(if (uploading) "Uploading…" else "Publish for all users") }
                }
                Text("Image server par publish hogi aur sab users ko milegi. JPEG compression ke baad maximum size 1.2 MB hai; total limit 100 shared wallpapers.",
                    fontSize = 10.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
        items((0 until sharedWallpapers.length()).mapNotNull { sharedWallpapers.optJSONObject(it) }) { wallpaper ->
            val id = wallpaper.optString("id")
            Card(Modifier.fillMaxWidth().clickable(enabled = globalEnabled) { onSelect(id) }, shape = RoundedCornerShape(18.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(10.dp)) {
                    AsyncImage(model = "$baseUrl/v1/wallpapers/$id", contentDescription = wallpaper.optString("title"),
                        modifier = Modifier.size(112.dp, 72.dp), contentScale = ContentScale.Crop)
                    Column(Modifier.weight(1f).padding(start = 12.dp)) {
                        Text(wallpaper.optString("title"), fontWeight = FontWeight.Bold)
                        Text(
                            when {
                                selectedId == id && globalDefaultWallpaperId == id -> "Selected • Admin global default"
                                selectedId == id -> "Currently selected • Shared"
                                globalDefaultWallpaperId == id -> "Admin global default • Shared with all users"
                                else -> "Shared with all users"
                            },
                            fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    if (selectedId == id) Text("✓", color = MaterialTheme.colorScheme.primary, fontSize = 20.sp, fontWeight = FontWeight.Bold)
                    if (isAdmin) TextButton(onClick = {
                        scope.launch {
                            runCatching { HubApi.deleteAdminWallpaper(baseUrl, token, id) }
                                .onSuccess { refresh++ }
                                .onFailure { Toast.makeText(context, "Delete failed: ${it.message}", Toast.LENGTH_LONG).show() }
                        }
                    }) { Text("Delete") }
                }
            }
        }
        items(vipWallpapers) { wallpaper ->
            Card(Modifier.fillMaxWidth().clickable(enabled = globalEnabled) { onSelect(wallpaper.id) }, shape = RoundedCornerShape(18.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(10.dp)) {
                    Box(Modifier.size(112.dp, 72.dp)) {
                        VipWallpaperBackground(Modifier.fillMaxSize(), wallpaper.id, vault)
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
        items(custom) { wallpaper ->
            val id = wallpaper.optString("id")
            Card(Modifier.fillMaxWidth().clickable(enabled = globalEnabled) { onSelect(id) }, shape = RoundedCornerShape(18.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(10.dp)) {
                    AsyncImage(model = Uri.parse(wallpaper.optString("uri")), contentDescription = wallpaper.optString("title"),
                        modifier = Modifier.size(112.dp, 72.dp), contentScale = ContentScale.Crop)
                    Column(Modifier.weight(1f).padding(start = 12.dp)) {
                        Text(wallpaper.optString("title"), fontWeight = FontWeight.Bold)
                        Text(if (selectedId == id) "Selected • This device only" else "This device only", fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    if (selectedId == id) Text("✓", color = MaterialTheme.colorScheme.primary, fontSize = 20.sp, fontWeight = FontWeight.Bold)
                }
            }
        }
        item {
            Card(Modifier.fillMaxWidth().clickable(enabled = globalEnabled) { onSelect("ocean") }) {
                Row(Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text("Ocean Motion", Modifier.weight(1f), fontWeight = FontWeight.Bold)
                    if (selectedId == "ocean") Text("✓", color = MaterialTheme.colorScheme.primary)
                }
            }
        }
    }
}
