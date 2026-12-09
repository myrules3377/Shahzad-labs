package com.shahzad.intelligentai

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import org.json.JSONArray
import org.json.JSONObject

@Composable
internal fun IdeasScreen(vault: SecureVault, userId: String) {
    var topic by remember { mutableStateOf("") }
    var category by remember { mutableStateOf(IdeaGenerationEngine.categories.first()) }
    var ideas by remember { mutableStateOf<List<GeneratedIdea>>(emptyList()) }
    var notice by remember { mutableStateOf("") }
    val storageKey = "saved_ideas_$userId"
    var savedIdeas by remember { mutableStateOf(decodeSavedIdeas(vault.get(storageKey))) }

    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Text("IDEAS LAB", color = MaterialTheme.colorScheme.primary, fontSize = 21.sp, fontWeight = FontWeight.Bold)
        Text(
            "API key ki zaroorat nahi. Built-in algorithm se project, study, business aur creative ideas banayein.",
            color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 11.sp
        )
        OutlinedTextField(
            value = topic, onValueChange = { topic = it.take(120) },
            modifier = Modifier.fillMaxWidth(), label = { Text("Topic ya problem") },
            placeholder = { Text("Example: students ke liye study planning") }, minLines = 2, maxLines = 3
        )
        Text("Category", fontWeight = FontWeight.SemiBold, fontSize = 12.sp)
        Column(verticalArrangement = Arrangement.spacedBy(5.dp)) {
            IdeaGenerationEngine.categories.forEach { item ->
                FilterChip(
                    selected = category == item, onClick = { category = item },
                    modifier = Modifier.fillMaxWidth(), label = { Text(item) }
                )
            }
        }
        Button(
            onClick = {
                runCatching { IdeaGenerationEngine.generate(topic, category) }
                    .onSuccess { ideas = it; notice = "5 ideas tayar hain. Har idea ko apne resources aur users ke saath validate karein." }
                    .onFailure { notice = it.message ?: "Ideas generate nahi ho sake." }
            },
            modifier = Modifier.fillMaxWidth()
        ) { Text("Generate Ideas") }
        if (notice.isNotBlank()) Text(notice, color = MaterialTheme.colorScheme.secondary, fontSize = 11.sp)
        ideas.forEach { idea ->
            Card(
                modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(16.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant)
            ) {
                Column(Modifier.fillMaxWidth().padding(13.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        Text(idea.title, modifier = Modifier.weight(1f), fontWeight = FontWeight.Bold)
                        Text(idea.difficulty, fontSize = 10.sp, color = MaterialTheme.colorScheme.secondary)
                    }
                    Text("Problem: ${idea.problem}", fontSize = 11.sp)
                    Text("Solution: ${idea.solution}", fontSize = 11.sp)
                    Text("First step: ${idea.firstStep}", fontSize = 11.sp)
                    TextButton(onClick = {
                        if (savedIdeas.none { it.title == idea.title && it.problem == idea.problem }) {
                            savedIdeas = (savedIdeas + idea).takeLast(30)
                            vault.put(storageKey, encodeSavedIdeas(savedIdeas))
                            notice = "Idea device par securely save ho gaya."
                        } else notice = "Yeh idea pehle se saved hai."
                    }) { Text("Save idea") }
                }
            }
        }
        if (savedIdeas.isNotEmpty()) {
            Spacer(Modifier.height(4.dp))
            Text("SAVED IDEAS • ${savedIdeas.size}", fontWeight = FontWeight.Bold, fontSize = 13.sp)
            savedIdeas.forEach { idea ->
                Card(Modifier.fillMaxWidth(), shape = RoundedCornerShape(12.dp)) {
                    Column(Modifier.padding(11.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text(idea.title, fontWeight = FontWeight.SemiBold, fontSize = 12.sp)
                        Text(idea.problem, color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 10.sp)
                    }
                }
            }
        }
    }
}

private fun encodeSavedIdeas(ideas: List<GeneratedIdea>): String {
    val rows = JSONArray()
    ideas.forEach { idea ->
        rows.put(JSONObject()
            .put("title", idea.title).put("problem", idea.problem)
            .put("solution", idea.solution).put("firstStep", idea.firstStep)
            .put("difficulty", idea.difficulty))
    }
    return rows.toString()
}

private fun decodeSavedIdeas(raw: String?): List<GeneratedIdea> = runCatching {
    val rows = JSONArray(raw ?: "[]")
    (0 until rows.length()).mapNotNull { index ->
        val row = rows.optJSONObject(index) ?: return@mapNotNull null
        GeneratedIdea(
            row.optString("title"), row.optString("problem"), row.optString("solution"),
            row.optString("firstStep"), row.optString("difficulty")
        ).takeIf { it.title.isNotBlank() }
    }.takeLast(30)
}.getOrDefault(emptyList())
