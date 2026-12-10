package com.shahzad.intelligentai

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.draw.clip
import coil.compose.AsyncImage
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

private val PremiumGold = Color(0xFFD9BD82)
private val PremiumGreen = Color(0xFF43B889)
private val PremiumPanel = Color(0xFF10252A)

@Composable
internal fun PremiumHomeDashboard(
    onAsk: () -> Unit,
    onTools: () -> Unit,
    onExplore: () -> Unit,
    onLibrary: () -> Unit,
    onHistory: () -> Unit,
    onSettings: () -> Unit,
    onNewChat: () -> Unit,
    userName: String,
    userId: String,
    userPhotoUri: String?,
    userGender: String = ""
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
                    color = PremiumPanel,
                    border = BorderStroke(1.5.dp, PremiumGold)
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Text("SP", color = PremiumGold, fontSize = 20.sp, fontWeight = FontWeight.Black)
                    }
                }
                Spacer(Modifier.width(12.dp))
                Column(Modifier.weight(1f)) {
                    Text("Your workspace", color = PremiumGold, fontSize = 21.sp, fontWeight = FontWeight.Bold)
                    Text("Private AI and productivity", color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 11.sp)
                }
                IconButton(onClick = onSettings) {
                    Icon(Icons.Default.Settings, contentDescription = "Settings", tint = PremiumGold)
                }
            }
        }
        item {
            Surface(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(22.dp),
                color = PremiumPanel,
                border = BorderStroke(1.dp, PremiumGold.copy(alpha = 0.65f))
            ) {
                Row(
                    modifier = Modifier.padding(16.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(14.dp)
                ) {
                    if (!userPhotoUri.isNullOrBlank()) {
                        AsyncImage(
                            model = userPhotoUri,
                            contentDescription = "Profile photo",
                            modifier = Modifier.size(76.dp).clip(CircleShape),
                            contentScale = androidx.compose.ui.layout.ContentScale.Crop
                        )
                    } else {
                        Surface(shape = CircleShape, color = Color(0xFF193D35), border = BorderStroke(1.dp, PremiumGold), modifier = Modifier.size(76.dp)) {
                            Box(contentAlignment = Alignment.Center) { Text("👤", fontSize = 37.sp) }
                        }
                    }
                    Column(Modifier.weight(1f)) {
                        Text("Welcome to $userName", color = PremiumGold, fontSize = 18.sp, fontWeight = FontWeight.Bold)
                        Text("Your VIP ID: $userId", color = MaterialTheme.colorScheme.onSurface, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                        if (userGender.isNotBlank()) Text("Gender: $userGender", color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 10.sp)
                        Text("Your private workspace", color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 11.sp)
                    }
                }
            }
        }
        item {
            Surface(
                modifier = Modifier.fillMaxWidth().clickable(onClick = onAsk),
                shape = RoundedCornerShape(18.dp),
                color = Color(0xFF091A19),
                border = BorderStroke(1.dp, PremiumGold)
            ) {
                Row(Modifier.padding(horizontal = 16.dp, vertical = 18.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text("⌕", color = PremiumGold, fontSize = 26.sp)
                    Spacer(Modifier.width(10.dp))
                    Text("Ask Anything...", color = Color(0xFFE7E2D8), modifier = Modifier.weight(1f), fontSize = 15.sp)
                    Text("➤", color = PremiumGreen, fontSize = 22.sp)
                }
            }
        }
        item { DashboardSectionTitle("Workspace") }
        item {
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                DashboardTile("🔐", "API Vault", Modifier.weight(1f), onSettings)
                DashboardTile("＋", "New Chat", Modifier.weight(1f), onNewChat)
            }
        }
        item {
            Surface(
                modifier = Modifier.fillMaxWidth().clickable { onExplore() },
                shape = RoundedCornerShape(16.dp),
                color = PremiumPanel,
                border = BorderStroke(1.dp, PremiumGreen.copy(alpha = 0.7f))
            ) {
                Row(Modifier.padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text("◎", color = PremiumGreen, fontSize = 22.sp)
                    Spacer(Modifier.width(10.dp))
                    Column(Modifier.weight(1f)) {
                        Text("Advance Chat", color = MaterialTheme.colorScheme.onSurface, fontWeight = FontWeight.Bold)
                        Text("Open your private contact conversations", color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 11.sp)
                    }
                    Text("→", color = PremiumGreen, fontSize = 20.sp)
                }
            }
        }
        item {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("Recent Activity", color = PremiumGold, fontSize = 16.sp, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
                Text("See all  →", color = PremiumGreen, fontSize = 12.sp, modifier = Modifier.clickable(onClick = onHistory))
            }
        }
        item {
            Surface(
                modifier = Modifier.fillMaxWidth().clickable(onClick = onHistory),
                color = PremiumPanel,
                shape = RoundedCornerShape(16.dp),
                border = BorderStroke(1.dp, PremiumGold.copy(alpha = 0.3f))
            ) {
                Row(Modifier.padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text("💬", fontSize = 22.sp)
                    Spacer(Modifier.width(12.dp))
                    Column(Modifier.weight(1f)) {
                        Text("Your conversations", color = MaterialTheme.colorScheme.onSurface, fontWeight = FontWeight.SemiBold)
                        Text("Open saved chat history", color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 11.sp)
                    }
                    Text("›", color = PremiumGold, fontSize = 24.sp)
                }
            }
        }
        item {
            Surface(
                modifier = Modifier.fillMaxWidth().clickable(onClick = onNewChat),
                shape = RoundedCornerShape(18.dp),
                color = Color(0xFF12372C),
                border = BorderStroke(1.dp, PremiumGreen)
            ) {
                Row(Modifier.padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text("＋", color = PremiumGreen, fontSize = 24.sp)
                    Spacer(Modifier.width(10.dp))
                    Column(Modifier.weight(1f)) {
                        Text("Start a New Chat", color = Color.White, fontWeight = FontWeight.Bold)
                        Text("Begin a separate conversation", color = Color(0xFFC4D8CE), fontSize = 11.sp)
                    }
                    Text("→", color = PremiumGreen, fontSize = 20.sp)
                }
            }
        }
    }
}

@Composable
private fun DashboardSectionTitle(title: String) {
    Text(title, color = PremiumGold, fontSize = 16.sp, fontWeight = FontWeight.Bold)
}

@Composable
private fun DashboardTile(symbol: String, title: String, modifier: Modifier, onClick: () -> Unit) {
    Surface(
        modifier = modifier.height(104.dp).clickable(onClick = onClick),
        shape = RoundedCornerShape(18.dp),
        color = PremiumPanel,
        border = BorderStroke(1.dp, PremiumGold.copy(alpha = 0.75f))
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
        color = PremiumPanel,
        border = BorderStroke(1.dp, PremiumGold.copy(alpha = 0.7f))
    ) {
        Column(Modifier.padding(5.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
            Text(symbol, color = PremiumGreen, fontSize = 22.sp, fontWeight = FontWeight.Bold)
            Text(title, color = MaterialTheme.colorScheme.onSurface, fontSize = 9.sp, fontWeight = FontWeight.Medium)
        }
    }
}

@Composable
internal fun PremiumBottomNavigation(selectedPage: String, onSelect: (String) -> Unit, isAdmin: Boolean = false) {
    val items = buildList {
        add(Triple("Home", "⌂", "Home"))
        add(Triple("Archive", "◷", "History"))
        add(Triple("Hub", "☏", "Advance Chat"))
        if (isAdmin) add(Triple("Admin", "⚙", "Admin"))
    }
    val compact = selectedPage == "Chat"
    Surface(color = Color(0xFF071511), shadowElevation = 10.dp) {
        Row(
            modifier = Modifier.fillMaxWidth().navigationBarsPadding().padding(horizontal = 4.dp, vertical = if (compact) 2.dp else 7.dp),
            horizontalArrangement = Arrangement.SpaceAround,
            verticalAlignment = Alignment.CenterVertically
        ) {
            items.forEach { (page, symbol, label) ->
                val selected = selectedPage == page
                Column(
                    modifier = Modifier.weight(1f).clickable { onSelect(page) }.padding(vertical = if (compact) 0.dp else 3.dp),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Text(symbol, color = if (selected) PremiumGreen else PremiumGold, fontSize = if (compact) 17.sp else 22.sp, fontWeight = FontWeight.Bold)
                    Text(label, color = if (selected) PremiumGreen else PremiumGold, fontSize = if (compact) 8.sp else 10.sp, fontWeight = if (selected) FontWeight.Bold else FontWeight.Normal)
                }
            }
        }
    }
}
