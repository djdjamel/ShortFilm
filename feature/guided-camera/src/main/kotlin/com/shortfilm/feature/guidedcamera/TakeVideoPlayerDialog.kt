package com.shortfilm.feature.guidedcamera

import android.net.Uri
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.ui.PlayerView
import com.shortfilm.core.common.DurationFormatters
import com.shortfilm.core.designsystem.component.CinemaBadge
import com.shortfilm.core.designsystem.theme.CinemaCrimson
import com.shortfilm.core.designsystem.theme.CinemaGold
import com.shortfilm.core.designsystem.theme.CinemaOutline
import com.shortfilm.core.designsystem.theme.CinemaSurface
import com.shortfilm.core.designsystem.theme.CinemaTeal
import com.shortfilm.domain.model.VideoTake
import java.io.File

@Composable
fun TakeVideoPlayerDialog(
    take: VideoTake,
    isCurrentlySelected: Boolean,
    onDismiss: () -> Unit,
    onSelectPreferred: () -> Unit,
    onDelete: () -> Unit
) {
    val context = LocalContext.current
    val exoPlayer = remember(take.localUri) {
        ExoPlayer.Builder(context).build().apply {
            val item = MediaItem.fromUri(Uri.fromFile(File(take.localUri)))
            setMediaItem(item)
            repeatMode = Player.REPEAT_MODE_ONE
            prepare()
            playWhenReady = true
        }
    }

    DisposableEffect(exoPlayer) {
        onDispose {
            exoPlayer.release()
        }
    }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp)
                .clip(RoundedCornerShape(22.dp))
                .background(CinemaSurface)
                .border(1.dp, CinemaOutline, RoundedCornerShape(22.dp))
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = stringResource(R.string.camera_take_dialog_title, take.takeNumber),
                        style = MaterialTheme.typography.titleLarge
                    )
                    CinemaBadge(DurationFormatters.formatMillisAsSeconds(take.durationMs))
                    take.qualityScore?.let { score ->
                        CinemaBadge(
                            text = stringResource(R.string.camera_take_dialog_quality, score.toInt()),
                            containerColor = CinemaTeal.copy(alpha = 0.2f),
                            contentColor = CinemaTeal
                        )
                    }
                }
                IconButton(onClick = onDismiss) {
                    Icon(Icons.Default.Close, contentDescription = stringResource(R.string.camera_take_dialog_close_cd))
                }
            }

            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(420.dp)
                    .clip(RoundedCornerShape(16.dp))
                    .background(androidx.compose.ui.graphics.Color.Black)
            ) {
                AndroidView(
                    factory = { ctx ->
                        PlayerView(ctx).apply {
                            player = exoPlayer
                            useController = true
                        }
                    },
                    update = { view ->
                        if (view.player !== exoPlayer) {
                            view.player = exoPlayer
                        }
                    },
                    modifier = Modifier.matchParentSize()
                )
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp, Alignment.End),
                verticalAlignment = Alignment.CenterVertically
            ) {
                OutlinedButton(
                    onClick = onDelete,
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 10.dp)
                ) {
                    Icon(
                        imageVector = Icons.Default.DeleteOutline,
                        contentDescription = null,
                        tint = CinemaCrimson,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(Modifier.width(4.dp))
                    Text(stringResource(R.string.camera_take_dialog_delete), color = CinemaCrimson)
                }

                Button(
                    onClick = {
                        onSelectPreferred()
                        onDismiss()
                    },
                    enabled = !isCurrentlySelected,
                    colors = ButtonDefaults.buttonColors(containerColor = CinemaGold),
                    contentPadding = PaddingValues(horizontal = 16.dp, vertical = 10.dp)
                ) {
                    Icon(Icons.Default.CheckCircle, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text(
                        text = stringResource(
                            if (isCurrentlySelected) R.string.camera_take_dialog_selected else R.string.camera_take_dialog_select
                        ),
                        fontWeight = FontWeight.Bold
                    )
                }
            }
        }
    }
}
