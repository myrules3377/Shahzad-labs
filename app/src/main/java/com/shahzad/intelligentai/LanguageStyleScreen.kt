package com.shahzad.intelligentai

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import org.json.JSONArray

private val languageStyles = listOf(
    "Professional", "Casual", "Roman Urdu", "Formal", "Creative", "Friendly",
    "Academic", "Simple", "Classic", "Developer", "Technical", "Handwritten",
    "Minimal", "Elegant"
)

private fun fontForLanguageStyle(style: String): FontFamily = when (style) {
    "Creative", "Handwritten" -> FontFamily.Cursive
    "Classic", "Formal", "Elegant", "Academic" -> FontFamily.Serif
    "Developer", "Technical" -> FontFamily.Monospace
    else -> FontFamily.SansSerif
}


internal fun responseStyleInstruction(style: String): String = when (style) {
    "Professional" -> "Write in a professional, clear, structured tone."
    "Casual" -> "Use a relaxed, natural conversational tone."
    "Roman Urdu" -> "Write in Roman Urdu using simple Latin letters."
    "Formal" -> "Use formal and respectful wording."
    "Creative" -> "Use engaging examples and creative explanations without inventing facts."
    "Friendly" -> "Use a friendly, encouraging and easy-to-understand tone."
    "Academic" -> "Use precise academic language, definitions and evidence."
    "Simple" -> "Explain with short sentences and everyday examples."
    "Classic" -> "Use polished, traditional wording and clear structure."
    "Developer" -> "Use developer-focused language, code examples and practical steps when relevant."
    "Technical" -> "Use accurate technical terms and explain them clearly."
    "Handwritten" -> "Use a natural, personal-sounding but respectful writing style."
    "Minimal" -> "Be concise and include only essential details."
    "Elegant" -> "Use polished, refined wording with clear headings."
    else -> "Use a clear, helpful and structured writing style."
}

internal fun typographyForStyle(style: String): Typography {
    val family = fontForLanguageStyle(style)
    val base = Typography()
    return base.copy(
        displayLarge = base.displayLarge.copy(fontFamily = family),
        displayMedium = base.displayMedium.copy(fontFamily = family),
        displaySmall = base.displaySmall.copy(fontFamily = family),
        headlineLarge = base.headlineLarge.copy(fontFamily = family),
        headlineMedium = base.headlineMedium.copy(fontFamily = family),
        headlineSmall = base.headlineSmall.copy(fontFamily = family),
        titleLarge = base.titleLarge.copy(fontFamily = family),
        titleMedium = base.titleMedium.copy(fontFamily = family),
        titleSmall = base.titleSmall.copy(fontFamily = family),
        bodyLarge = base.bodyLarge.copy(fontFamily = family),
        bodyMedium = base.bodyMedium.copy(fontFamily = family),
        bodySmall = base.bodySmall.copy(fontFamily = family),
        labelLarge = base.labelLarge.copy(fontFamily = family),
        labelMedium = base.labelMedium.copy(fontFamily = family),
        labelSmall = base.labelSmall.copy(fontFamily = family)
    )
}

@Composable
internal fun LanguageStyleScreen(vault: SecureVault, onApply: (String) -> Unit) {
    var selected by remember { mutableStateOf(vault.get("language_style") ?: "Professional") }
    var saved by remember { mutableStateOf(false) }
    Column(Modifier.fillMaxSize().padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Text("LANGUAGE STYLE", color = MaterialTheme.colorScheme.primary, fontSize = 21.sp, fontWeight = FontWeight.Bold)
        Text("Style select karein. Preview dekhein, phir Apply dabayein. Yeh app ke text font ko update karega.",
            color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 12.sp)
        LazyColumn(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(7.dp)) {
            items(languageStyles) { style ->
                Surface(
                    modifier = Modifier.fillMaxWidth().clickable { selected = style; saved = false },
                    shape = RoundedCornerShape(13.dp),
                    color = if (selected == style) MaterialTheme.colorScheme.secondaryContainer else MaterialTheme.colorScheme.surface,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
                ) {
                    Row(Modifier.padding(11.dp), verticalAlignment = Alignment.CenterVertically) {
                        RadioButton(selected == style, onClick = { selected = style; saved = false })
                        Column(Modifier.weight(1f)) {
                            Text(style, fontWeight = FontWeight.SemiBold)
                            Text("Welcome • Shahzad premium", fontFamily = fontForLanguageStyle(style), fontSize = 13.sp)
                        }
                        Text("Aa", fontFamily = fontForLanguageStyle(style), fontSize = 22.sp,
                            color = MaterialTheme.colorScheme.primary)
                    }
                }
            }
        }
        Surface(color = MaterialTheme.colorScheme.surface, shape = RoundedCornerShape(15.dp),
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = .45f))) {
            Column(Modifier.fillMaxWidth().padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text("Preview • $selected", fontWeight = FontWeight.Bold)
                Text("Welcome to Shahzad premium", fontFamily = fontForLanguageStyle(selected), fontSize = 20.sp)
                Text("Your VIP ID: 1234567", fontFamily = fontForLanguageStyle(selected), fontSize = 14.sp)
            }
        }
        Button(onClick = {
            vault.put("language_style", selected)
            onApply(selected)
            saved = true
        }, modifier = Modifier.fillMaxWidth()) { Text(if (saved) "Applied" else "Apply style") }
    }
}

@Composable
internal fun AdminIconsCard(vault: SecureVault) {
    val defaults = listOf("✦", "♛", "◆", "◈", "⚡", "✧")
    var refresh by remember { mutableIntStateOf(0) }
    var newIcon by remember { mutableStateOf("") }
    val icons = remember(refresh) {
        val saved = runCatching { JSONArray(vault.get("admin_custom_icons") ?: "[]") }.getOrElse { JSONArray() }
        (defaults + (0 until saved.length()).map { saved.optString(it) })
            .filter { it.isNotBlank() }.distinct().take(200)
    }
    Card(shape = RoundedCornerShape(18.dp)) {
        Column(Modifier.fillMaxWidth().padding(14.dp), verticalArrangement = Arrangement.spacedBy(9.dp)) {
            Text("ADMIN ICONS", fontWeight = FontWeight.Bold, fontSize = 16.sp)
            Text("Yeh section sirf Administrator ke liye hai. Regular users ko icons manager nahi dikhaya jata.",
                fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                icons.forEach { symbol ->
                    Surface(shape = RoundedCornerShape(10.dp), color = MaterialTheme.colorScheme.surfaceVariant) {
                        Text(symbol, Modifier.padding(9.dp), fontSize = 22.sp)
                    }
                }
            }
            OutlinedTextField(newIcon, { newIcon = it.take(8) }, modifier = Modifier.fillMaxWidth(),
                label = { Text("New icon / symbol") }, singleLine = true)
            Button(onClick = {
                if (newIcon.isNotBlank() && icons.size < 200) {
                    val json = JSONArray()
                    (icons + newIcon.trim()).distinct().drop(defaults.size).forEach { json.put(it) }
                    vault.put("admin_custom_icons", json.toString())
                    newIcon = ""
                    refresh++
                }
            }, enabled = newIcon.isNotBlank() && icons.size < 200, modifier = Modifier.fillMaxWidth()) {
                Text("Add More")
            }
        }
    }
}
