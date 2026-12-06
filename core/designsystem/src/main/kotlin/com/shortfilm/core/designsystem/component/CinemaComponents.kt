package com.shortfilm.core.designsystem.component

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.shortfilm.core.designsystem.theme.CinemaGold
import com.shortfilm.core.designsystem.theme.CinemaOutline
import com.shortfilm.core.designsystem.theme.CinemaSurfaceVariant
import com.shortfilm.core.designsystem.theme.CinemaTeal
import com.shortfilm.domain.model.DifficultyLevel
import com.shortfilm.domain.model.RenderProfile

@Composable
fun CinemaBadge(
    text: String,
    modifier: Modifier = Modifier,
    containerColor: Color = CinemaSurfaceVariant,
    contentColor: Color = MaterialTheme.colorScheme.onSurface
) {
    Box(
        modifier = modifier
            .clip(RoundedCornerShape(8.dp))
            .background(containerColor)
            .padding(horizontal = 10.dp, vertical = 4.dp)
    ) {
        Text(
            text = text,
            style = MaterialTheme.typography.labelMedium,
            color = contentColor,
            maxLines = 1,
            softWrap = false
        )
    }
}

@Composable
fun DifficultyBadge(
    difficulty: DifficultyLevel,
    modifier: Modifier = Modifier
) {
    val (bg, fg) = when (difficulty) {
        DifficultyLevel.BEGINNER -> Color(0xFF173A2B) to Color(0xFF7CE8B0)
        DifficultyLevel.INTERMEDIATE -> Color(0xFF3E3012) to Color(0xFFFFD37A)
        DifficultyLevel.PRO -> Color(0xFF3F1B24) to Color(0xFFFF96AA)
    }
    CinemaBadge(
        text = difficulty.labelFr,
        containerColor = bg,
        contentColor = fg,
        modifier = modifier
    )
}

@Composable
fun RenderProfileSelector(
    selectedProfile: RenderProfile,
    onProfileSelected: (RenderProfile) -> Unit,
    modifier: Modifier = Modifier
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .background(CinemaSurfaceVariant)
            .border(1.dp, CinemaOutline, RoundedCornerShape(12.dp))
            .padding(4.dp),
        horizontalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        RenderProfile.entries.forEach { profile ->
            val selected = profile == selectedProfile
            val activeColor = if (profile == RenderProfile.CINEMATIC) CinemaGold else CinemaTeal
            Box(
                modifier = Modifier
                    .weight(1f)
                    .clip(RoundedCornerShape(9.dp))
                    .background(if (selected) activeColor.copy(alpha = 0.20f) else Color.Transparent)
                    .border(
                        width = if (selected) 1.dp else 0.dp,
                        color = if (selected) activeColor else Color.Transparent,
                        shape = RoundedCornerShape(9.dp)
                    )
                    .clickable { onProfileSelected(profile) }
                    .padding(vertical = 10.dp, horizontal = 8.dp),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = profile.labelFr,
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                    color = if (selected) activeColor else MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }
}
