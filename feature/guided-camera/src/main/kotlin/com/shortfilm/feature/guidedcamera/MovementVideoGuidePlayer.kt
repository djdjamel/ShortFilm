package com.shortfilm.feature.guidedcamera

import android.content.Context
import android.net.Uri
import android.view.ViewGroup
import androidx.annotation.OptIn
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.OpenInFull
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.window.Dialog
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
import com.shortfilm.core.designsystem.component.CameraMovementGuideCanvas
import com.shortfilm.core.designsystem.component.FramingGuideOverlayCanvas
import com.shortfilm.core.designsystem.theme.CinemaGold
import com.shortfilm.core.designsystem.theme.CinemaOutline
import com.shortfilm.core.designsystem.theme.CinemaSurface
import com.shortfilm.core.designsystem.theme.CinemaTeal
import com.shortfilm.domain.model.CameraMovement
import com.shortfilm.domain.model.FramingGuide

/**
 * Catalogue canonique des démonstrations vidéo de mouvements caméra (`1:1`, 3-4s, H.264 sans audio).
 */
object MovementGuideAssetCatalog {
    fun assetPathFor(movement: CameraMovement): String =
        "guides/movements/${movement.id}.mp4"

    fun assetUriFor(movement: CameraMovement): Uri =
        Uri.parse("asset:///${assetPathFor(movement)}")

    fun allAssetPaths(): Map<CameraMovement, String> =
        CameraMovement.entries.associateWith(::assetPathFor)

    fun hasAsset(context: Context, movement: CameraMovement): Boolean {
        val path = assetPathFor(movement)
        val hasOpenFd = runCatching {
            context.assets.openFd(path).use { true }
        }.getOrDefault(false)
        if (hasOpenFd) return true
        return runCatching {
            context.assets.open(path).use { stream ->
                stream.read() >= 0
            }
        }.getOrDefault(false)
    }
}

/**
 * Lecteur dédié aux démonstrations de mouvements caméra.
 * - Lit uniquement la ressource vidéo du plan actif (un seul `ExoPlayer` recyclé).
 * - Gère le cycle de vie Android (`ON_PAUSE` / `ON_STOP` / `ON_RESUME` / libération complète).
 * - Bascule automatiquement vers [CameraMovementGuideCanvas] uniquement si le `.mp4` est absent
 *   ou illisible.
 */
@OptIn(UnstableApi::class)
@Composable
fun MovementVideoGuidePlayer(
    movement: CameraMovement,
    framingGuide: FramingGuide,
    modifier: Modifier = Modifier,
    accentColor: Color = CinemaGold,
    isPausedExternally: Boolean = false,
    showFramingOverlay: Boolean = true,
    overrideVideoUri: Uri? = null,
    onClickExpand: (() -> Unit)? = null
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current

    val resolvedUri = remember(context, movement, overrideVideoUri) {
        when {
            overrideVideoUri != null -> overrideVideoUri
            MovementGuideAssetCatalog.hasAsset(context, movement) ->
                MovementGuideAssetCatalog.assetUriFor(movement)
            else -> null
        }
    }

    var playbackFailed by remember(resolvedUri) { mutableStateOf(false) }
    var hasRenderedFirstFrame by remember(resolvedUri) { mutableStateOf(false) }

    val clickModifier = if (onClickExpand != null) {
        Modifier.clickable(onClick = onClickExpand)
    } else {
        Modifier
    }

    if (resolvedUri == null || playbackFailed) {
        Box(
            modifier = modifier
                .clip(RoundedCornerShape(14.dp))
                .then(clickModifier)
                .testTag("movement_guide_vector_fallback")
        ) {
            CameraMovementGuideCanvas(
                movement = movement,
                framingGuide = framingGuide,
                accentColor = accentColor,
                showLabelOverlay = false,
                showFramingOverlay = showFramingOverlay,
                modifier = Modifier.fillMaxSize()
            )
            if (onClickExpand != null) {
                ExpandGuideCornerBadge(
                    modifier = Modifier
                        .align(Alignment.BottomEnd)
                        .padding(4.dp)
                )
            }
        }
        return
    }

    val exoPlayer = remember(context) {
        ExoPlayer.Builder(context.applicationContext).build().apply {
            repeatMode = Player.REPEAT_MODE_ONE
            volume = 0f
        }
    }

    LaunchedEffect(exoPlayer, resolvedUri, isPausedExternally) {
        hasRenderedFirstFrame = false
        playbackFailed = false
        exoPlayer.setMediaItem(MediaItem.fromUri(resolvedUri))
        exoPlayer.prepare()
        exoPlayer.playWhenReady = !isPausedExternally
    }

    LaunchedEffect(exoPlayer, isPausedExternally) {
        exoPlayer.playWhenReady = !isPausedExternally
        if (isPausedExternally) {
            exoPlayer.pause()
        } else if (exoPlayer.playbackState == Player.STATE_READY) {
            exoPlayer.play()
        }
    }

    DisposableEffect(exoPlayer) {
        val listener = object : Player.Listener {
            override fun onRenderedFirstFrame() {
                hasRenderedFirstFrame = true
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

    DisposableEffect(lifecycleOwner, exoPlayer, isPausedExternally) {
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_PAUSE, Lifecycle.Event.ON_STOP -> exoPlayer.pause()
                Lifecycle.Event.ON_RESUME -> if (!isPausedExternally) exoPlayer.play()
                else -> Unit
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
        }
    }

    val shape = RoundedCornerShape(14.dp)
    Box(
        modifier = modifier
            .clip(shape)
            .background(Color(0xFF0E131C))
            .border(1.dp, CinemaOutline, shape)
            .then(clickModifier)
            .testTag("movement_guide_video_player")
    ) {
        AndroidView(
            factory = { ctx ->
                PlayerView(ctx).apply {
                    player = exoPlayer
                    useController = false
                    resizeMode = AspectRatioFrameLayout.RESIZE_MODE_ZOOM
                    layoutParams = ViewGroup.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT,
                        ViewGroup.LayoutParams.MATCH_PARENT
                    )
                }
            },
            update = { view ->
                if (view.player !== exoPlayer) {
                    view.player = exoPlayer
                }
            },
            modifier = Modifier.fillMaxSize()
        )

        if (!hasRenderedFirstFrame) {
            CameraMovementGuideCanvas(
                movement = movement,
                framingGuide = framingGuide,
                accentColor = accentColor,
                showLabelOverlay = false,
                showFramingOverlay = false,
                modifier = Modifier.fillMaxSize()
            )
        }

        if (showFramingOverlay) {
            FramingGuideOverlayCanvas(
                framingGuide = framingGuide,
                modifier = Modifier.fillMaxSize()
            )
        }

        if (onClickExpand != null) {
            ExpandGuideCornerBadge(
                modifier = Modifier
                    .align(Alignment.BottomEnd)
                    .padding(4.dp)
            )
        }
    }
}

@Composable
private fun ExpandGuideCornerBadge(modifier: Modifier = Modifier) {
    Box(
        modifier = modifier
            .size(20.dp)
            .clip(CircleShape)
            .background(Color(0xAA0A0C10))
            .padding(3.dp),
        contentAlignment = Alignment.Center
    ) {
        Icon(
            imageVector = Icons.Default.OpenInFull,
            contentDescription = "Agrandir la démonstration",
            tint = Color.White,
            modifier = Modifier.size(12.dp)
        )
    }
}

@Composable
fun MovementVideoPreviewDialog(
    shotTitle: String,
    movement: CameraMovement,
    framingGuide: FramingGuide,
    instructionText: String,
    accentColor: Color,
    overrideVideoUri: Uri? = null,
    onDismiss: () -> Unit
) {
    var showFramingOverlay by remember { mutableStateOf(true) }

    Dialog(onDismissRequest = onDismiss) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(20.dp))
                .background(CinemaSurface)
                .border(1.dp, CinemaOutline, RoundedCornerShape(20.dp))
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = shotTitle,
                        style = MaterialTheme.typography.titleMedium,
                        color = Color.White
                    )
                    Text(
                        text = "${movement.labelFr} · ${framingGuide.labelFr}",
                        style = MaterialTheme.typography.labelMedium,
                        color = accentColor
                    )
                }
                IconButton(onClick = onDismiss) {
                    Icon(
                        imageVector = Icons.Default.Close,
                        contentDescription = "Fermer l'aperçu",
                        tint = Color.White
                    )
                }
            }

            MovementVideoGuidePlayer(
                movement = movement,
                framingGuide = framingGuide,
                accentColor = accentColor,
                showFramingOverlay = showFramingOverlay,
                overrideVideoUri = overrideVideoUri,
                modifier = Modifier
                    .fillMaxWidth()
                    .aspectRatio(1f)
            )

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                FilterChip(
                    selected = showFramingOverlay,
                    onClick = { showFramingOverlay = !showFramingOverlay },
                    label = { Text("Grille de cadrage") }
                )
                Text(
                    text = "Format 1:1 · Boucle continue",
                    style = MaterialTheme.typography.labelSmall,
                    color = CinemaTeal
                )
            }

            Text(
                text = instructionText,
                style = MaterialTheme.typography.bodyMedium,
                color = Color.White.copy(alpha = 0.88f)
            )
            Spacer(Modifier.height(2.dp))
        }
    }
}
