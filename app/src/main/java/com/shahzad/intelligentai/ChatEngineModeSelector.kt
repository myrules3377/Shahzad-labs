package com.shahzad.intelligentai

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

@Composable
internal fun ChatEngineModeSelector(
    selectedMode: String,
    onModeSelected: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        Text(
            "Choose response engine",
            fontSize = 11.sp,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Column(
            modifier = Modifier.fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(7.dp)
        ) {
            FilterChip(
                selected = selectedMode == "AUTO",
                onClick = { onModeSelected("AUTO") },
                modifier = Modifier.fillMaxWidth(),
                label = { Text("Online AI • Auto fallback") }
            )
            FilterChip(
                selected = selectedMode == "ALGORITHM",
                onClick = { onModeSelected("ALGORITHM") },
                modifier = Modifier.fillMaxWidth(),
                label = { Text("No API Key • Algorithm + Internet", maxLines = 2) }
            )
        }
        Text(
            if (selectedMode == "ALGORITHM") {
                "API key ke baghair bhi chat chalegi • built-in algorithms + internet research"
            } else {
                "API key/provider na ho to AUTO mode khud built-in algorithms aur internet research par switch karega."
            },
            fontSize = 10.sp,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}
