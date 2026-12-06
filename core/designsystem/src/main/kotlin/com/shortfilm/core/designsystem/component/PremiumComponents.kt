package com.shortfilm.core.designsystem.component

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.WorkspacePremium
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.shortfilm.core.designsystem.theme.CinemaGold
import com.shortfilm.core.designsystem.theme.CinemaSurface
import com.shortfilm.domain.model.PremiumFeature

@Composable
fun CinemaProBadge(
    modifier: Modifier = Modifier,
    label: String = "PRO"
) {
    CinemaBadge(
        text = label,
        containerColor = CinemaGold.copy(alpha = 0.24f),
        contentColor = CinemaGold,
        modifier = modifier
    )
}

@Composable
fun PremiumUpgradeDialog(
    feature: PremiumFeature?,
    onDismiss: () -> Unit,
    onUnlockPro: () -> Unit
) {
    if (feature == null) return
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = CinemaSurface,
        icon = {
            Icon(
                imageVector = Icons.Default.WorkspacePremium,
                contentDescription = null,
                tint = CinemaGold
            )
        },
        title = {
            Text(
                text = "Short Film Pro",
                fontWeight = FontWeight.Bold
            )
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    text = feature.titleFr,
                    style = MaterialTheme.typography.titleMedium,
                    color = CinemaGold
                )
                Text(
                    text = feature.subtitleFr,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    ProBullet("Bibliothèque complète + packs Pro")
                    ProBullet("Export 4K Ultra HD (2160p) + régulation thermique")
                    ProBullet("Toutes les LUTs 3D (Teal & Orange, Vintage, Moody Dark)")
                    ProBullet("Multi-Version Film simultané (16:9 + 9:16)")
                    ProBullet("Projets actifs illimités")
                }
            }
        },
        confirmButton = {
            Button(
                onClick = onUnlockPro,
                colors = ButtonDefaults.buttonColors(containerColor = CinemaGold)
            ) {
                Icon(Icons.Default.Lock, contentDescription = null)
                Spacer(Modifier.width(6.dp))
                Text("Débloquer Pro (Aperçu)", fontWeight = FontWeight.Bold)
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Rester en Gratuit")
            }
        }
    )
}

@Composable
private fun ProBullet(text: String) {
    Row(
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text("•", color = CinemaGold, fontWeight = FontWeight.Bold)
        Text(
            text = text,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurface
        )
    }
}
