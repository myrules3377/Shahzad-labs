package com.shahzad.intelligentai

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp

@Composable
internal fun AdvancedWebResearchSettingsCard(vault: SecureVault) {
    var enabled by remember { mutableStateOf(vault.get("agent_internet_enabled") != "false") }
    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(18.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant)
    ) {
        Column(Modifier.fillMaxWidth().padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text("Advanced Web Research", fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.primary)
            Text(
                if (enabled) "ON • API-free public search + verified page retrieval. Selected mode 12, 24, 50, 100 ya custom 200 unique websites ka target rakhta hai."
                else "OFF • Agent public web research use nahi karega jab tak aap Internet ON na karein.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Text(if (enabled) "Active • App-wide" else "Normal • App-wide", Modifier.weight(1f), fontWeight = FontWeight.SemiBold)
                Switch(checked = enabled, onCheckedChange = { next ->
                    enabled = next
                    vault.put("advanced_web_research_enabled", next.toString())
                    vault.put("agent_internet_enabled", next.toString())
                })
            }
            Text(
                "Koi search API key ya managed research endpoint required nahi. Public HTML search results se relevant pages discover hote hain; phir app original website pages ko independently open aur verify karti hai. Sirf readable, relevant aur robots.txt-allowed pages count honge. Targets guarantee nahi; website access, network aur 22-second budget par depend karte hain.",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}
