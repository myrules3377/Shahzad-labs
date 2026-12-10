package com.shahzad.intelligentai.auth.user

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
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
import androidx.compose.material3.Tab
import androidx.compose.material3.TabRow
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.shahzad.intelligentai.auth.core.VipIdReservationStatus
import com.shahzad.intelligentai.auth.design.AuthColors
import com.shahzad.intelligentai.auth.design.AuthElevation
import com.shahzad.intelligentai.auth.design.AuthShapes

@Composable
fun UserAuthScreen(
    reservationStatus: VipIdReservationStatus,
    onSignIn: (String, String) -> Unit,
    onPasskeyRequested: () -> Unit,
    onBiometricRequested: () -> Unit,
    onRecoveryRequested: () -> Unit,
    onCheckVipId: (String) -> Unit,
    onCreateAccount: (String, String, String) -> Unit,
    modifier: Modifier = Modifier
) {
    var selectedTab by remember { mutableIntStateOf(0) }
    Surface(modifier = modifier.fillMaxSize(), color = AuthColors.Obsidian) {
        Column(
            modifier = Modifier.fillMaxSize()
                .background(AuthColors.Obsidian)
                .systemBarsPadding()
                .imePadding()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 22.dp, vertical = 24.dp),
            verticalArrangement = Arrangement.spacedBy(18.dp)
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text("SHAHZAD PREMIUM", color = AuthColors.PrimaryInk,
                    style = MaterialTheme.typography.headlineSmall)
                Text("Your private AI conversations", color = AuthColors.SecondaryInk,
                    style = MaterialTheme.typography.bodyMedium)
            }
            Card(
                modifier = Modifier.fillMaxWidth(),
                shape = AuthShapes.Card,
                colors = CardDefaults.cardColors(containerColor = AuthColors.Surface),
                elevation = AuthElevation.card()
            ) {
                Column(modifier = Modifier.padding(20.dp),
                    verticalArrangement = Arrangement.spacedBy(16.dp)) {
                    Row(modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween) {
                        Text("VIP IDENTITY", color = AuthColors.Jade,
                            style = MaterialTheme.typography.labelLarge)
                        Text("AI STATUS: NOT VERIFIED", color = AuthColors.SecondaryInk,
                            style = MaterialTheme.typography.labelSmall)
                    }
                    Text("Welcome", color = AuthColors.PrimaryInk,
                        style = MaterialTheme.typography.headlineMedium)
                    TabRow(selectedTabIndex = selectedTab, containerColor = AuthColors.Surface) {
                        listOf("Sign In", "Sign Up").forEachIndexed { index, title ->
                            Tab(
                                selected = selectedTab == index,
                                onClick = { selectedTab = index },
                                text = { Text(title) },
                                selectedContentColor = AuthColors.Jade,
                                unselectedContentColor = AuthColors.SecondaryInk
                            )
                        }
                    }
                    if (selectedTab == 0) {
                        UserSignInContent(
                            onSignIn, onPasskeyRequested, onBiometricRequested, onRecoveryRequested
                        )
                    } else {
                        UserSignUpContent(
                            reservationStatus, onCheckVipId, onCreateAccount
                        )
                    }
                }
            }
        }
    }
}
