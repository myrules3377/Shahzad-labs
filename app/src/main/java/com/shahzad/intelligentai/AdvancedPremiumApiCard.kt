package com.shahzad.intelligentai

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp

private data class PremiumApiSlot(
    val title: String,
    val id: String,
    val providerHint: String,
    val modelHint: String
)

/**
 * Admin-only configuration surface. Keys are stored through SecureVault (AES-GCM / Android Keystore).
 * A saved key is never represented as provider-connected until a real provider adapter verifies it.
 */
@Composable
fun AdvancedPremiumApiCard(vault: SecureVault) {
    val slots = listOf(
        PremiumApiSlot("Image generation", "premium_image", "Provider name (e.g. OpenAI)", "Image model ID"),
        PremiumApiSlot("Audio transcription / speech", "premium_audio", "Provider name (e.g. AssemblyAI)", "Speech model ID"),
        PremiumApiSlot("Voice generation", "premium_voice", "Provider name (e.g. ElevenLabs)", "Voice model ID"),
        PremiumApiSlot("Video generation / translation", "premium_video", "Provider name", "Video model ID"),
        PremiumApiSlot("Document extraction / OCR", "premium_document", "Provider name", "OCR / document model ID"),
        PremiumApiSlot("Translation", "premium_translation", "Provider name", "Translation model ID")
    )

    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Text("ADVANCED PREMIUM APIs", fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.primary)
        Text(
            "Har premium service ki API yahan configure karein. Keys encrypted device vault mein save hoti hain. " +
                "Saved ka matlab connected nahi: provider adapter aur live connection test pass hone par hi Active status dikhna chahiye.",
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            style = MaterialTheme.typography.bodySmall
        )
        slots.forEach { slot ->
            var provider by remember(slot.id) { mutableStateOf(vault.get("${slot.id}_provider").orEmpty()) }
            var model by remember(slot.id) { mutableStateOf(vault.get("${slot.id}_model").orEmpty()) }
            var apiKey by remember(slot.id) { mutableStateOf(vault.get("${slot.id}_key").orEmpty()) }
            var message by remember(slot.id) { mutableStateOf("") }
            Card(shape = RoundedCornerShape(18.dp), modifier = Modifier.fillMaxWidth()) {
                Column(
                    modifier = Modifier.padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text(slot.title, fontWeight = FontWeight.SemiBold)
                    OutlinedTextField(
                        value = provider,
                        onValueChange = { provider = it },
                        label = { Text(slot.providerHint) },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    OutlinedTextField(
                        value = model,
                        onValueChange = { model = it },
                        label = { Text(slot.modelHint) },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    OutlinedTextField(
                        value = apiKey,
                        onValueChange = { apiKey = it },
                        label = { Text("API key") },
                        visualTransformation = PasswordVisualTransformation(),
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    Text(
                        when {
                            apiKey.isBlank() -> "Status: Not Set"
                            provider.isBlank() || model.isBlank() -> "Status: Incomplete configuration"
                            else -> "Status: Saved • Not connection-tested"
                        },
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        style = MaterialTheme.typography.labelSmall
                    )
                    Button(
                        onClick = {
                            vault.put("${slot.id}_provider", provider.trim())
                            vault.put("${slot.id}_model", model.trim())
                            vault.put("${slot.id}_key", apiKey.trim())
                            message = "Configuration saved securely. Provider connection is not yet verified."
                        },
                        modifier = Modifier.fillMaxWidth()
                    ) { Text("Save API configuration") }
                    if (message.isNotBlank()) {
                        Text(message, color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodySmall)
                    }
                }
            }
        }
    }
}
