package com.shahzad.intelligentai.auth.user

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.shahzad.intelligentai.auth.core.VipIdReservationStatus
import com.shahzad.intelligentai.auth.design.AuthColors

@Composable
fun VipIdReservation(
    vipId: String,
    status: VipIdReservationStatus,
    modifier: Modifier = Modifier
) {
    val (label, accent, detail) = when (status) {
        VipIdReservationStatus.UNCHECKED -> Triple(
            "NOT CHECKED", AuthColors.SecondaryInk,
            "Availability has not been verified by the server."
        )
        VipIdReservationStatus.AVAILABLE -> Triple(
            "AVAILABLE", AuthColors.Jade,
            "The server reports this ID is available; it is not reserved yet."
        )
        VipIdReservationStatus.RESERVED -> Triple(
            "RESERVED", AuthColors.Jade,
            "The server has confirmed this reservation."
        )
        VipIdReservationStatus.UNAVAILABLE -> Triple(
            "UNAVAILABLE", AuthColors.Crimson, "Choose another VIP ID."
        )
    }
    Surface(
        modifier = modifier.fillMaxWidth(),
        color = AuthColors.Raised,
        shape = RoundedCornerShape(16.dp),
        border = BorderStroke(1.dp, accent.copy(alpha = 0.65f))
    ) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text("VIP ID  " + vipId.ifBlank { "—" }, color = AuthColors.PrimaryInk,
                    style = MaterialTheme.typography.titleSmall)
                Text(label, color = accent, style = MaterialTheme.typography.labelMedium)
            }
            Text(detail, color = AuthColors.SecondaryInk, style = MaterialTheme.typography.bodySmall)
        }
    }
}
