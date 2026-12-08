package com.shortfilm.feature.templates

import android.content.Context
import android.graphics.BitmapFactory
import android.net.Uri
import android.view.ViewGroup
import androidx.core.net.toUri
import androidx.annotation.OptIn
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.VolumeOff
import androidx.compose.material.icons.automirrored.filled.VolumeUp
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.ui.AspectRatioFrameLayout
import androidx.media3.ui.PlayerView
import com.shortfilm.core.designsystem.component.CinemaBadge
import com.shortfilm.core.designsystem.theme.CinemaOutline
import com.shortfilm.core.designsystem.theme.CinemaSurfaceVariant
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File

internal fun resolvePreviewAndroidUri(uriOrPath: String?): Uri? {
    if (uriOrPath.isNullOrBlank()) return null
    return when {
        uriOrPath.startsWith("asset:///") -> uriOrPath.toUri()
        uriOrPath.startsWith("file://") -> uriOrPath.toUri()
        uriOrPath.startsWith("/") -> Uri.fromFile(File(uriOrPath))
        else -> "asset:///${uriOrPath.trimStart('/')}".toUri()
    }
}

@Composable
internal fun rememberTemplateThumbnail(uriOrPath: String?): ImageBitmap? {
    val context = LocalContext.current
    val state by produceState<ImageBitmap?>(initialValue = null, key1 = uriOrPath) {
        value = withContext(Dispatchers.IO) {
            decodeThumbnailBitmap(context, uriOrPath)
        }
    }
    return state
}

private fun decodeThumbnailBitmap(context: Context, uriOrPath: String?): ImageBitmap? {
    if (uriOrPath.isNullOrBlank()) return null
    return runCatching {
        val bytes = when {
            uriOrPath.startsWith("file://") -> {
                val path = uriOrPath.toUri().path ?: return@runCatching null
                File(path).takeIf { it.isFile }?.readBytes() ?: return@runCatching null
            }
            uriOrPath.startsWith("/") -> {
                File(uriOrPath).takeIf { it.isFile }?.readBytes() ?: return@runCatching null
            }
            else -> {
                val assetPath = uriOrPath.removePrefix("asset:///").trimStart('/')
                context.assets.open(assetPath).use { it.readBytes() }
            }
        }
        val opts = BitmapFactory.Options().apply { inSampleSize = 1 }
        BitmapFactory.decodeByteArray(bytes, 0, bytes.size, opts)?.asImageBitmap()
    }.getOrNull()
}

@OptIn(UnstableApi::class)
@Composable
internal fun TemplateVideoPreviewPlayer(
    previewVideoUri: String?,
    thumbnailUri: String?,
    accentColor: Color,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val resolvedMediaUri = remember(previewVideoUri) { resolvePreviewAndroidUri(previewVideoUri) }
    val thumbnail = rememberTemplateThumbnail(thumbnailUri)

    var isMuted by remember { mutableStateOf(true) }
    var isPausedByUser by remember { mutableStateOf(false) }
    var hasFirstFrame by remember(resolvedMediaUri) { mutableStateOf(false) }
    var playbackFailed by remember(resolvedMediaUri) { mutableStateOf(false) }

    val exoPlayer = remember(context, resolvedMediaUri) {
        if (resolvedMediaUri == null) null
        else ExoPlayer.Builder(context).build().apply {
            repeatMode = Player.REPEAT_MODE_ALL
            volume = 0f
            setMediaItem(MediaItem.fromUri(resolvedMediaUri))
            prepare()
            playWhenReady = true
        }
    }

    DisposableEffect(exoPlayer) {
        if (exoPlayer == null) {
            onDispose { }
        } else {
            val listener = object : Player.Listener {
                override fun onRenderedFirstFrame() {
                    hasFirstFrame = true
                }

                override fun onPlayerError(error: PlaybackException) {
                    playbackFailed = true
                }
            }
            exoPlayer.addListener(listener)
            onDispose {
                exoPlayer.removeListener(listener)
                exoPlayer.release()
            }
        }
    }

    DisposableEffect(lifecycleOwner, exoPlayer, resolvedMediaUri) {
        if (exoPlayer == null || resolvedMediaUri == null) {
            onDispose { }
        } else {
            val observer = LifecycleEventObserver { _, event ->
                when (event) {
                    Lifecycle.Event.ON_STOP -> {
                        hasFirstFrame = false
                        exoPlayer.stop()
                        exoPlayer.clearMediaItems()
                    }
                    Lifecycle.Event.ON_START -> {
                        if (!playbackFailed && exoPlayer.mediaItemCount == 0) {
                            exoPlayer.setMediaItem(MediaItem.fromUri(resolvedMediaUri))
                            exoPlayer.prepare()
                            exoPlayer.playWhenReady = !isPausedByUser
                        }
                    }
                    else -> Unit
                }
            }
            lifecycleOwner.lifecycle.addObserver(observer)
            onDispose {
                lifecycleOwner.lifecycle.removeObserver(observer)
            }
        }
    }

    Box(
        modifier = modifier
            .fillMaxWidth()
            .aspectRatio(16f / 9f)
            .clip(RoundedCornerShape(16.dp))
            .background(CinemaSurfaceVariant)
            .border(1.dp, CinemaOutline, RoundedCornerShape(16.dp))
    ) {
        if (thumbnail != null) {
            Image(
                bitmap = thumbnail,
                contentDescription = stringResource(R.string.templates_preview_cd),
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize()
            )
        } else {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(accentColor.copy(alpha = 0.16f)),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = stringResource(R.string.templates_preview_offline_placeholder),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }

        if (exoPlayer != null && !playbackFailed) {
            AndroidView(
                factory = { ctx ->
                    PlayerView(ctx).apply {
                        useController = false
                        resizeMode = AspectRatioFrameLayout.RESIZE_MODE_ZOOM
                        layoutParams = ViewGroup.LayoutParams(
                            ViewGroup.LayoutParams.MATCH_PARENT,
                            ViewGroup.LayoutParams.MATCH_PARENT
                        )
                        player = exoPlayer
                    }
                },
                update = { view ->
                    if (view.player !== exoPlayer) {
                        view.player = exoPlayer
                    }
                },
                modifier = Modifier.fillMaxSize()
            )

            // Re-cover briefly with thumbnail while hardware decoder initializes
            if (!hasFirstFrame && thumbnail != null) {
                Image(
                    bitmap = thumbnail,
                    contentDescription = null,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize()
                )
            }

            CinemaBadge(
                text = stringResource(R.string.templates_preview_offline_badge),
                containerColor = Color.Black.copy(alpha = 0.65f),
                contentColor = accentColor,
                modifier = Modifier
                    .align(Alignment.TopStart)
                    .padding(10.dp)
            )

            Row(
                modifier = Modifier
                    .align(Alignment.BottomEnd)
                    .padding(8.dp),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                IconButton(
                    onClick = {
                        val nextPaused = !isPausedByUser
                        isPausedByUser = nextPaused
                        exoPlayer.playWhenReady = !nextPaused
                        if (nextPaused) exoPlayer.pause() else exoPlayer.play()
                    },
                    modifier = Modifier
                        .size(34.dp)
                        .clip(CircleShape)
                        .background(Color.Black.copy(alpha = 0.6f))
                ) {
                    Icon(
                        imageVector = if (isPausedByUser) Icons.Default.PlayArrow else Icons.Default.Pause,
                        contentDescription = stringResource(
                            if (isPausedByUser) R.string.templates_preview_play else R.string.templates_preview_pause
                        ),
                        tint = Color.White,
                        modifier = Modifier.size(18.dp)
                    )
                }
                IconButton(
                    onClick = {
                        isMuted = !isMuted
                        exoPlayer.volume = if (isMuted) 0f else 1f
                    },
                    modifier = Modifier
                        .size(34.dp)
                        .clip(CircleShape)
                        .background(Color.Black.copy(alpha = 0.6f))
                ) {
                    Icon(
                        imageVector = if (isMuted) Icons.AutoMirrored.Filled.VolumeOff else Icons.AutoMirrored.Filled.VolumeUp,
                        contentDescription = stringResource(
                            if (isMuted) R.string.templates_preview_unmute else R.string.templates_preview_mute
                        ),
                        tint = Color.White,
                        modifier = Modifier.size(18.dp)
                    )
                }
            }
        }
    }
}
