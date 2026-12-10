package com.shahzad.intelligentai.auth.admin

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.shahzad.intelligentai.auth.core.AuthState
import com.shahzad.intelligentai.auth.design.AuthColors
import com.shahzad.intelligentai.auth.design.AuthElevation
import com.shahzad.intelligentai.auth.design.AuthShapes

/** Independent restricted Admin entry point. There is no public registration route. */
@Composable
fun AdminAuthScreen(
    authState: AuthState = AuthState.Idle,
    modifier: Modifier = Modifier
) {
    Surface(
        modifier = modifier.fillMaxSize(),
        color = AuthColors.Obsidian
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .background(AuthColors.Obsidian)
                .systemBarsPadding()
                .imePadding()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 22.dp, vertical = 24.dp),
            verticalArrangement = Arrangement.spacedBy(18.dp)
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(
                    text = "SHAHZAD PREMIUM",
                    color = AuthColors.PrimaryInk,
                    style = MaterialTheme.typography.headlineSmall
                )
                Text(
                    text = "RESTRICTED ADMIN ACCESS",
                    color = AuthColors.Gold,
                    style = MaterialTheme.typography.labelLarge
                )
            }

            Card(
                modifier = Modifier.fillMaxWidth(),
                shape = AuthShapes.Card,
                colors = CardDefaults.cardColors(containerColor = AuthColors.Surface),
                elevation = AuthElevation.card()
            ) {
                Column(
                    modifier = Modifier.padding(20.dp),
                    verticalArrangement = Arrangement.spacedBy(20.dp)
                ) {
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text(
                            text = "SECURE ADMIN IDENTITY",
                            color = AuthColors.Gold,
                            style = MaterialTheme.typography.labelLarge
                        )
                        Text(
                            text = "Authorized administrators only",
                            color = AuthColors.PrimaryInk,
                            style = MaterialTheme.typography.headlineSmall
                        )
                        Text(
                            text = "Provisioning is invitation-only and is not available on this screen.",
                            color = AuthColors.SecondaryInk,
                            style = MaterialTheme.typography.bodyMedium
                        )
                    }

                    AdminSsoContent(modifier = Modifier.fillMaxWidth())

                    Text(
                        text = "MULTI-FACTOR AUTHENTICATION",
                        color = AuthColors.Gold,
                        style = MaterialTheme.typography.labelLarge
                    )
                    AdminMfaContent(modifier = Modifier.fillMaxWidth())

                    AdminAuthStateMessage(
                        state = authState,
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            }
        }
    }
}

@Composable
private fun AdminAuthStateMessage(
    state: AuthState,
    modifier: Modifier = Modifier
) {
    val message = when (state) {
        AuthState.Idle -> "Authentication provider: NOT CONFIGURED"
        is AuthState.Editing -> "Identity details are being entered."
        is AuthState.Pending -> "Verification pending: ${state.step.name}"
        is AuthState.Failed -> state.error.userMessage
        is AuthState.Locked -> "Access is locked. Follow the approved recovery process."
        AuthState.Offline -> "Network unavailable. Secure verification cannot continue offline."
        is AuthState.Complete -> "Authenticated session supplied by the repository."
    }
    Text(
        text = message,
        modifier = modifier.semantics {
            contentDescription = "Admin authentication status: $message"
        },
        color = if (state is AuthState.Failed || state is AuthState.Locked) {
            AuthColors.Crimson
        } else {
            AuthColors.SecondaryInk
        },
        style = MaterialTheme.typography.bodySmall
    )
}
