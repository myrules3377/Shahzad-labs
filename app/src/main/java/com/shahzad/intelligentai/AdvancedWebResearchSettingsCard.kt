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
    var enabled by remember { mutableStateOf(vault.get("advanced_web_research_enabled") == "true") }
    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(18.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant)
    ) {
        Column(Modifier.fillMaxWidth().padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text("Advanced Web Research", fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.primary)
            Text(
                if (enabled) "ON • Selected research mode ke mutabiq 12, 24, 50, 100 ya custom 200 websites tak koshish hogi."
                else "OFF • Advanced web research preference disabled hai; normal chat available rahegi.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Text(if (enabled) "Active • App-wide" else "Normal • App-wide", Modifier.weight(1f), fontWeight = FontWeight.SemiBold)
                Switch(checked = enabled, onCheckedChange = { next ->
                    enabled = next
                    vault.put("advanced_web_research_enabled", next.toString())
                })
            }
            Text(
                "Sirf unique websites ke publicly accessible, robots.txt-allowed aur relevant readable pages count honge. Source targets guarantee nahi hain; actual count provider availability aur 22-second retrieval budget par depend karta hai.",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}
