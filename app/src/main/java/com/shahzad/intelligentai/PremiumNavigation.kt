package com.shahzad.intelligentai

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

@Composable
internal fun PremiumHomeDashboard(
    onAsk: () -> Unit,
    onTools: () -> Unit,
    onExplore: () -> Unit,
    onLibrary: () -> Unit,
    onHistory: () -> Unit,
    onSettings: () -> Unit,
    onNewChat: () -> Unit
) {
    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 22.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        item {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Surface(
                    modifier = Modifier.size(52.dp),
                    shape = CircleShape,
                    color = MaterialTheme.colorScheme.surface,
                    border = BorderStroke(1.5.dp, MaterialTheme.colorScheme.primary)
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Text("SP", color = MaterialTheme.colorScheme.primary, fontSize = 20.sp, fontWeight = FontWeight.Black)
                    }
                }
                Spacer(Modifier.width(12.dp))
                Column(Modifier.weight(1f)) {
                    Text("Shahzad premium", color = MaterialTheme.colorScheme.primary, fontSize = 21.sp, fontWeight = FontWeight.Bold)
                    Text("Your intelligent workspace", color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 11.sp)
                }
                IconButton(onClick = onSettings) {
                    Icon(Icons.Default.Settings, contentDescription = "Settings", tint = MaterialTheme.colorScheme.primary)
                }
            }
        }
        item {
            Surface(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(22.dp),
                color = MaterialTheme.colorScheme.surface,
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.65f))
            ) {
                Row(
                    modifier = Modifier.padding(16.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(14.dp)
                ) {
                    Surface(shape = CircleShape, color = Color(0xFF193D35), border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary), modifier = Modifier.size(76.dp)) {
                        Box(contentAlignment = Alignment.Center) {
                            Text("👤", fontSize = 37.sp)
                        }
                    }
                    Column(Modifier.weight(1f)) {
                        Text("Welcome to", color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 12.sp)
                        Text("Shahzad premium", color = MaterialTheme.colorScheme.primary, fontSize = 18.sp, fontWeight = FontWeight.Bold)
                        Text("AI • Research • Productivity", color = MaterialTheme.colorScheme.onSurface, fontSize = 11.sp)
                    }
                }
            }
        }
        item {
            Surface(
                modifier = Modifier.fillMaxWidth().clickable(onClick = onAsk),
                shape = RoundedCornerShape(18.dp),
                color = Color(0xFF091A19),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary)
            ) {
                Row(Modifier.padding(horizontal = 16.dp, vertical = 18.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text("⌕", color = MaterialTheme.colorScheme.primary, fontSize = 26.sp)
                    Spacer(Modifier.width(10.dp))
                    Text("Ask Anything...", color = Color(0xFFE7E2D8), modifier = Modifier.weight(1f), fontSize = 15.sp)
                    Text("➤", color = MaterialTheme.colorScheme.secondary, fontSize = 22.sp)
                }
            }
        }
        item { DashboardSectionTitle("Main Features") }
        item {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    DashboardTile("🌐", "Internet & Research", Modifier.weight(1f), onExplore)
                    DashboardTile("🛠", "Tools Hub", Modifier.weight(1f), onTools)
                }
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    DashboardTile("📁", "Files & Folders", Modifier.weight(1f), onLibrary)
                    DashboardTile("☁", "Google Drive", Modifier.weight(1f), onLibrary)
                }
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    DashboardTile("🔐", "API Vault", Modifier.weight(1f), onSettings)
                    DashboardTile("🎨", "Generate Image / Video", Modifier.weight(1f), onTools)
                }
            }
        }
        item { DashboardSectionTitle("Quick Features") }
        item {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                DashboardMiniTile("∑", "Math Solver", Modifier.weight(1f), onTools)
                DashboardMiniTile("✓", "Grammar", Modifier.weight(1f), onTools)
                DashboardMiniTile("☷", "MCQ Test", Modifier.weight(1f), onTools)
                DashboardMiniTile("◎", "Related MCQ", Modifier.weight(1f), onTools)
            }
        }
        item {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("Recent Activity", color = MaterialTheme.colorScheme.primary, fontSize = 16.sp, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
                Text("See all  →", color = MaterialTheme.colorScheme.secondary, fontSize = 12.sp, modifier = Modifier.clickable(onClick = onHistory))
            }
        }
        item {
            Surface(
                modifier = Modifier.fillMaxWidth().clickable(onClick = onHistory),
                color = MaterialTheme.colorScheme.surface,
                shape = RoundedCornerShape(16.dp),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.3f))
            ) {
                Row(Modifier.padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text("💬", fontSize = 22.sp)
                    Spacer(Modifier.width(12.dp))
                    Column(Modifier.weight(1f)) {
                        Text("Your conversations", color = MaterialTheme.colorScheme.onSurface, fontWeight = FontWeight.SemiBold)
                        Text("Open saved chat history", color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 11.sp)
                    }
                    Text("›", color = MaterialTheme.colorScheme.primary, fontSize = 24.sp)
                }
            }
        }
        item {
            Surface(
                modifier = Modifier.fillMaxWidth().clickable(onClick = onNewChat),
                shape = RoundedCornerShape(18.dp),
                color = Color(0xFF12372C),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.secondary)
            ) {
                Row(Modifier.padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text("＋", color = MaterialTheme.colorScheme.secondary, fontSize = 24.sp)
                    Spacer(Modifier.width(10.dp))
                    Column(Modifier.weight(1f)) {
                        Text("Start a New Chat", color = Color.White, fontWeight = FontWeight.Bold)
                        Text("Begin a separate conversation", color = Color(0xFFC4D8CE), fontSize = 11.sp)
                    }
                    Text("→", color = MaterialTheme.colorScheme.secondary, fontSize = 20.sp)
                }
            }
        }
    }
}

@Composable
private fun DashboardSectionTitle(title: String) {
    Text(title, color = MaterialTheme.colorScheme.primary, fontSize = 16.sp, fontWeight = FontWeight.Bold)
}

@Composable
private fun DashboardTile(symbol: String, title: String, modifier: Modifier, onClick: () -> Unit) {
    Surface(
        modifier = modifier.height(104.dp).clickable(onClick = onClick),
        shape = RoundedCornerShape(18.dp),
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.75f))
    ) {
        Column(Modifier.padding(12.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
            Text(symbol, fontSize = 25.sp)
            Spacer(Modifier.height(7.dp))
            Text(title, color = MaterialTheme.colorScheme.onSurface, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
        }
    }
}

@Composable
private fun DashboardMiniTile(symbol: String, title: String, modifier: Modifier, onClick: () -> Unit) {
    Surface(
        modifier = modifier.height(82.dp).clickable(onClick = onClick),
        shape = RoundedCornerShape(14.dp),
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.7f))
    ) {
        Column(Modifier.padding(5.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
            Text(symbol, color = MaterialTheme.colorScheme.secondary, fontSize = 22.sp, fontWeight = FontWeight.Bold)
            Text(title, color = MaterialTheme.colorScheme.onSurface, fontSize = 9.sp, fontWeight = FontWeight.Medium)
        }
    }
}

@Composable
internal fun PremiumBottomNavigation(selectedPage: String, onSelect: (String) -> Unit) {
    val items = listOf(
        Triple("Home", "⌂", "Home"),
        Triple("Explore", "◎", "Explore"),
        Triple("Archive", "◷", "History"),
        Triple("Library", "▤", "Library"),
        Triple("More", "⋮", "More")
    )
    Surface(color = MaterialTheme.colorScheme.background.copy(alpha = 0.96f), shadowElevation = 10.dp) {
        Row(
            modifier = Modifier.fillMaxWidth().navigationBarsPadding().padding(horizontal = 4.dp, vertical = 7.dp),
            horizontalArrangement = Arrangement.SpaceAround,
            verticalAlignment = Alignment.CenterVertically
        ) {
            items.forEach { (page, symbol, label) ->
                val selected = selectedPage == page || (page == "More" && selectedPage == "Tools")
                Column(
                    modifier = Modifier.weight(1f).clickable { onSelect(page) }.padding(vertical = 3.dp),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Text(symbol, color = if (selected) MaterialTheme.colorScheme.secondary else MaterialTheme.colorScheme.primary, fontSize = 22.sp, fontWeight = FontWeight.Bold)
                    Text(label, color = if (selected) MaterialTheme.colorScheme.secondary else MaterialTheme.colorScheme.primary, fontSize = 10.sp, fontWeight = if (selected) FontWeight.Bold else FontWeight.Normal)
                }
            }
        }
    }
}
