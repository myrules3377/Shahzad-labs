package com.shahzad.intelligentai.auth.user

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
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
import androidx.compose.ui.unit.dp
import com.shahzad.intelligentai.auth.core.VipIdReservationStatus
import com.shahzad.intelligentai.auth.design.AuthColors
import com.shahzad.intelligentai.auth.design.AuthShapes

@Composable
fun UserSignUpContent(
    reservationStatus: VipIdReservationStatus,
    onCheckVipId: (String) -> Unit,
    onCreateAccount: (phoneNumber: String, displayName: String, vipId: String) -> Unit,
    modifier: Modifier = Modifier
) {
    var phone by remember { mutableStateOf("") }
    var displayName by remember { mutableStateOf("") }
    var vipId by remember { mutableStateOf("") }

    Column(modifier = modifier, verticalArrangement = Arrangement.spacedBy(12.dp)) {
        OutlinedTextField(
            value = phone,
            onValueChange = { phone = it },
            modifier = Modifier.fillMaxWidth(),
            label = { Text("Phone number") },
            singleLine = true,
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Phone),
            shape = AuthShapes.Input
        )
        OutlinedTextField(
            value = displayName,
            onValueChange = { displayName = it },
            modifier = Modifier.fillMaxWidth(),
            label = { Text("Display name") },
            singleLine = true,
            shape = AuthShapes.Input
        )
        OutlinedTextField(
            value = vipId,
            onValueChange = { vipId = it.filter(Char::isDigit).take(7) },
            modifier = Modifier.fillMaxWidth(),
            label = { Text("Choose a 7-digit VIP ID") },
            singleLine = true,
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
            shape = AuthShapes.Input
        )
        VipIdReservation(vipId, reservationStatus)
        TextButton(onClick = { onCheckVipId(vipId) }, enabled = vipId.length == 7) {
            Text("Check VIP ID availability")
        }
        Text(
            "Phone verification and account creation require a verified server integration.",
            color = AuthColors.SecondaryInk
        )
        Button(
            onClick = { onCreateAccount(phone.trim(), displayName.trim(), vipId) },
            enabled = phone.isNotBlank() && displayName.isNotBlank() &&
                vipId.length == 7 && reservationStatus == VipIdReservationStatus.RESERVED,
            modifier = Modifier.fillMaxWidth(),
            shape = AuthShapes.Button,
            colors = ButtonDefaults.buttonColors(
                containerColor = AuthColors.Jade,
                contentColor = AuthColors.Obsidian
            )
        ) { Text("Create account") }
    }
}
