package com.shahzad.intelligentai.auth.admin

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.shahzad.intelligentai.auth.design.AuthColors
import com.shahzad.intelligentai.auth.design.AuthShapes

/**
 * OTP presentation skeleton only. There is intentionally no local OTP comparison,
 * timer-based acceptance, or client-side authentication success path.
 */
@Composable
fun AdminMfaContent(modifier: Modifier = Modifier) {
    var otp by remember { mutableStateOf("") }

    Column(
        modifier = modifier,
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Text(
            text = "SECOND FACTOR",
            color = AuthColors.Gold,
            style = MaterialTheme.typography.labelLarge
        )
        OutlinedTextField(
            value = otp,
            onValueChange = { value -> otp = value.filter(Char::isDigit).take(6) },
            modifier = Modifier.fillMaxWidth().semantics {
                contentDescription = "Six-digit administrator one-time passcode"
            },
            label = { Text("6-digit authenticator code") },
            singleLine = true,
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
            shape = AuthShapes.Input
        )
        Button(
            onClick = {},
            enabled = false,
            modifier = Modifier.fillMaxWidth().semantics {
                contentDescription = "OTP verification unavailable; server verification is not integrated"
            },
            shape = AuthShapes.Button
        ) {
            Text("VERIFY OTP — NOT INTEGRATED")
        }
        Text(
            text = "OTP entry is a visual stub. No code is sent, checked, or accepted.",
            color = AuthColors.SecondaryInk,
            style = MaterialTheme.typography.bodySmall
        )
    }
}
