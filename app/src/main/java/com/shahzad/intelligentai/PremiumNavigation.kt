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

@Composable
internal fun PremiumHomeDashboard(
    onTools: () -> Unit,
    onExplore: () -> Unit,
    onLibrary: () -> Unit,
    onHistory: () -> Unit,
    onSettings: () -> Unit,
    userName: String,
    userId: String,
    userPhotoUri: String?,
    userGender: String = ""
) {
    val premiumGold = MaterialTheme.colorScheme.primary
    val premiumGreen = MaterialTheme.colorScheme.secondary
    val premiumPanel = MaterialTheme.colorScheme.surfaceVariant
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
                    color = premiumPanel,
                    border = BorderStroke(1.5.dp, premiumGold)
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Text("SP", color = premiumGold, fontSize = 20.sp, fontWeight = FontWeight.Black)
                    }
                }
                Spacer(Modifier.width(12.dp))
                Column(Modifier.weight(1f)) {
                    Text("Your workspace", color = premiumGold, fontSize = 21.sp, fontWeight = FontWeight.Bold)
                    Text("Private AI and productivity", color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 11.sp)
                }
                IconButton(onClick = onSettings) {
                    Icon(Icons.Default.Settings, contentDescription = "Settings", tint = premiumGold)
                }
            }
        }
        item {
            Surface(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(22.dp),
                color = premiumPanel,
                border = BorderStroke(1.dp, premiumGold.copy(alpha = 0.65f))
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
                        Surface(shape = CircleShape, color = Color(0xFF193D35), border = BorderStroke(1.dp, premiumGold), modifier = Modifier.size(76.dp)) {
                            Box(contentAlignment = Alignment.Center) { Text("👤", fontSize = 37.sp) }
                        }
                    }
                    Column(Modifier.weight(1f)) {
                        Text("Welcome to $userName", color = premiumGold, fontSize = 18.sp, fontWeight = FontWeight.Bold)
                        Text("Your VIP ID: $userId", color = MaterialTheme.colorScheme.onSurface, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                        if (userGender.isNotBlank()) Text("Gender: $userGender", color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 10.sp)
                        Text("Your private workspace", color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 11.sp)
                    }
                }
            }
        }
        item { DashboardSectionTitle("Workspace") }
        item {
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                DashboardTile("▤", "Library & Settings", Modifier.fillMaxWidth(), onLibrary)
            }
        }
        item {
            Surface(
                modifier = Modifier.fillMaxWidth().clickable { onExplore() },
                shape = RoundedCornerShape(16.dp),
                color = premiumPanel,
                border = BorderStroke(1.dp, premiumGreen.copy(alpha = 0.7f))
            ) {
                Row(Modifier.padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text("◎", color = premiumGreen, fontSize = 22.sp)
                    Spacer(Modifier.width(10.dp))
                    Column(Modifier.weight(1f)) {
                        Text("Chat & Community", color = MaterialTheme.colorScheme.onSurface, fontWeight = FontWeight.Bold)
                        Text("Open your private contact conversations", color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 11.sp)
                    }
                    Text("→", color = premiumGreen, fontSize = 20.sp)
                }
            }
        }
        item {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("Recent Activity", color = premiumGold, fontSize = 16.sp, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
                Text("See all  →", color = premiumGreen, fontSize = 12.sp, modifier = Modifier.clickable(onClick = onHistory))
            }
        }
        item {
            Surface(
                modifier = Modifier.fillMaxWidth().clickable(onClick = onHistory),
                color = premiumPanel,
                shape = RoundedCornerShape(16.dp),
                border = BorderStroke(1.dp, premiumGold.copy(alpha = 0.3f))
            ) {
                Row(Modifier.padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text("💬", fontSize = 22.sp)
                    Spacer(Modifier.width(12.dp))
                    Column(Modifier.weight(1f)) {
                        Text("Your conversations", color = MaterialTheme.colorScheme.onSurface, fontWeight = FontWeight.SemiBold)
                        Text("Open saved chat history", color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 11.sp)
                    }
                    Text("›", color = premiumGold, fontSize = 24.sp)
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
    val premiumGold = MaterialTheme.colorScheme.primary
    val premiumPanel = MaterialTheme.colorScheme.surfaceVariant
    Surface(
        modifier = modifier.height(104.dp).clickable(onClick = onClick),
        shape = RoundedCornerShape(18.dp),
        color = premiumPanel,
        border = BorderStroke(1.dp, premiumGold.copy(alpha = 0.75f))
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
    val premiumGold = MaterialTheme.colorScheme.primary
    val premiumGreen = MaterialTheme.colorScheme.secondary
    val premiumPanel = MaterialTheme.colorScheme.surfaceVariant
    Surface(
        modifier = modifier.height(82.dp).clickable(onClick = onClick),
        shape = RoundedCornerShape(14.dp),
        color = premiumPanel,
        border = BorderStroke(1.dp, premiumGold.copy(alpha = 0.7f))
    ) {
        Column(Modifier.padding(5.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
            Text(symbol, color = premiumGreen, fontSize = 22.sp, fontWeight = FontWeight.Bold)
            Text(title, color = MaterialTheme.colorScheme.onSurface, fontSize = 9.sp, fontWeight = FontWeight.Medium)
        }
    }
}

@Composable
internal fun PremiumBottomNavigation(selectedPage: String, onSelect: (String) -> Unit, isAdmin: Boolean = false) {
    val premiumGold = MaterialTheme.colorScheme.primary
    val premiumGreen = MaterialTheme.colorScheme.secondary
    val items = buildList {
        add(Triple("Home", "⌂", "Home"))
        add(Triple("Chat", "✉", "AI Agent"))
        add(Triple("Library", "▤", "Library"))
        add(Triple("Hub", "☏", "Chat & Community"))
        if (isAdmin) add(Triple("Admin", "⚙", "Admin"))
    }
    Surface(color = MaterialTheme.colorScheme.surface, shadowElevation = 10.dp) {
        Row(
            modifier = Modifier.fillMaxWidth().navigationBarsPadding().padding(horizontal = 4.dp, vertical = 7.dp),
            horizontalArrangement = Arrangement.SpaceAround,
            verticalAlignment = Alignment.CenterVertically
        ) {
            items.forEach { (page, symbol, label) ->
                val selected = selectedPage == page
                Column(
                    modifier = Modifier.weight(1f).clickable { onSelect(page) }.padding(vertical = 3.dp),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Text(symbol, color = if (selected) premiumGreen else premiumGold, fontSize = 22.sp, fontWeight = FontWeight.Bold)
                    Text(label, color = if (selected) premiumGreen else premiumGold, fontSize = 10.sp, fontWeight = if (selected) FontWeight.Bold else FontWeight.Normal)
                }
            }
        }
    }
}
