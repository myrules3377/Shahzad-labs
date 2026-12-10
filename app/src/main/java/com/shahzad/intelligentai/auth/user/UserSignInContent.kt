package com.shahzad.intelligentai.auth.user

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import com.shahzad.intelligentai.auth.design.AuthColors
import com.shahzad.intelligentai.auth.design.AuthShapes

@Composable
fun UserSignInContent(
    onSignIn: (identity: String, password: String) -> Unit,
    onPasskeyRequested: () -> Unit,
    onBiometricRequested: () -> Unit,
    onRecoveryRequested: () -> Unit,
    modifier: Modifier = Modifier
) {
    var identity by remember { mutableStateOf("") }
    var password by remember { mutableStateOf("") }

    Column(modifier = modifier, verticalArrangement = Arrangement.spacedBy(12.dp)) {
        OutlinedTextField(
            value = identity,
            onValueChange = { identity = it },
            modifier = Modifier.fillMaxWidth(),
            label = { Text("Phone number or VIP ID") },
            singleLine = true,
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Text),
            shape = AuthShapes.Input
        )
        OutlinedTextField(
            value = password,
            onValueChange = { password = it },
            modifier = Modifier.fillMaxWidth(),
            label = { Text("Password") },
            singleLine = true,
            visualTransformation = PasswordVisualTransformation(),
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
            shape = AuthShapes.Input
        )
        Button(
            onClick = { onSignIn(identity.trim(), password) },
            enabled = identity.isNotBlank() && password.isNotEmpty(),
            modifier = Modifier.fillMaxWidth(),
            shape = AuthShapes.Button,
            colors = ButtonDefaults.buttonColors(
                containerColor = AuthColors.Jade,
                contentColor = AuthColors.Obsidian
            )
        ) { Text("Sign in") }
        OutlinedButton(
            onClick = onPasskeyRequested,
            modifier = Modifier.fillMaxWidth(),
            shape = AuthShapes.Button
        ) { Text("Continue with a passkey") }
        OutlinedButton(
            onClick = onBiometricRequested,
            modifier = Modifier.fillMaxWidth(),
            shape = AuthShapes.Button
        ) { Text("Use device biometrics") }
        TextButton(onClick = onRecoveryRequested, modifier = Modifier.fillMaxWidth()) {
            Text("Forgot password?")
        }
    }
}
