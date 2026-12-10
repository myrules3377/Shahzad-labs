package com.shahzad.intelligentai.auth.admin

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.shahzad.intelligentai.auth.design.AuthColors
import com.shahzad.intelligentai.auth.design.AuthShapes

/**
 * Deliberately presentation-only until an identity provider and server verifier
 * are selected. Disabled controls cannot be mistaken for working authentication.
 */
@Composable
fun AdminSsoContent(modifier: Modifier = Modifier) {
    Column(
        modifier = modifier,
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Text(
            text = "SECURE ADMIN SIGN-IN",
            color = AuthColors.Gold,
            style = MaterialTheme.typography.labelLarge
        )
        Text(
            text = "Admin access is restricted to provisioned identities. Public sign-up is unavailable.",
            color = AuthColors.SecondaryInk,
            style = MaterialTheme.typography.bodyMedium
        )
        Button(
            onClick = {},
            enabled = false,
            modifier = Modifier.fillMaxWidth().semantics {
                contentDescription = "Single sign-on unavailable; provider integration is not configured"
            },
            shape = AuthShapes.Button
        ) {
            Text("SSO — NOT INTEGRATED")
        }
        OutlinedButton(
            onClick = {},
            enabled = false,
            modifier = Modifier.fillMaxWidth().semantics {
                contentDescription = "Hardware security key verification unavailable; not integrated"
            },
            shape = AuthShapes.Button
        ) {
            Text("HARDWARE KEY — NOT INTEGRATED")
        }
        Text(
            text = "Provider selection is deferred. No sign-in request is sent from these controls.",
            color = AuthColors.SecondaryInk,
            style = MaterialTheme.typography.bodySmall
        )
    }
}
