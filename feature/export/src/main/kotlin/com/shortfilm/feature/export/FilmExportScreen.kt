package com.shortfilm.feature.export

import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.ErrorOutline
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.WarningAmber
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.ui.PlayerView
import com.shortfilm.core.common.DurationFormatters
import com.shortfilm.core.designsystem.component.CinemaBadge
import com.shortfilm.core.designsystem.theme.CinemaCrimson
import com.shortfilm.core.designsystem.theme.CinemaGold
import com.shortfilm.core.designsystem.theme.CinemaOutline
import com.shortfilm.core.designsystem.theme.CinemaSuccess
import com.shortfilm.core.designsystem.theme.CinemaSurface
import com.shortfilm.core.designsystem.theme.CinemaTeal
import com.shortfilm.engine.renderer.ActiveRenderState
import java.io.File

@Composable
fun FilmExportRoute(
    onBackToEditor: () -> Unit,
    onDoneGoHome: () -> Unit,
    viewModel: FilmExportViewModel = hiltViewModel()
) {
    val renderState by viewModel.renderState.collectAsStateWithLifecycle()

    LaunchedEffect(Unit) {
        viewModel.startExportIfNeeded()
    }

    FilmExportScreen(
        renderState = renderState,
        onCancelExport = {
            viewModel.cancelExport()
            onBackToEditor()
        },
        onRetryExport = viewModel::retryExport,
        onBackToEditor = onBackToEditor,
        onDoneGoHome = onDoneGoHome
    )
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun FilmExportScreen(
    renderState: ActiveRenderState,
    onCancelExport: () -> Unit,
    onRetryExport: () -> Unit,
    onBackToEditor: () -> Unit,
    onDoneGoHome: () -> Unit
) {
    val context = LocalContext.current

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .statusBarsPadding()
            .navigationBarsPadding()
            .padding(20.dp),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        when (renderState) {
            ActiveRenderState.Idle,
            is ActiveRenderState.PreparingTimeline -> {
                CircularProgressIndicator(color = CinemaGold, modifier = Modifier.size(56.dp))
                Spacer(Modifier.height(20.dp))
                Text("Analyse des meilleures séquences...", style = MaterialTheme.typography.headlineMedium)
                Spacer(Modifier.height(8.dp))
                Text(
                    text = "Sélection temporelle déterministe, courbes de vitesse et alignement musical en cours.",
                    style = MaterialTheme.typography.bodyLarge,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center
                )
            }

            is ActiveRenderState.Rendering -> {
                Card(
                    colors = CardDefaults.cardColors(containerColor = CinemaSurface),
                    shape = RoundedCornerShape(22.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .border(1.dp, CinemaOutline, RoundedCornerShape(22.dp))
                ) {
                    Column(
                        modifier = Modifier.padding(24.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(14.dp)
                    ) {
                        if (renderState.totalVersions > 1) {
                            CinemaBadge(
                                text = "Version ${renderState.versionIndex}/${renderState.totalVersions} · ${renderState.versionLabel}",
                                containerColor = CinemaTeal.copy(alpha = 0.2f),
                                contentColor = CinemaTeal
                            )
                        }
                        Text(
                            text = "${renderState.progressPercent}%",
                            style = MaterialTheme.typography.headlineLarge,
                            color = CinemaGold
                        )
                        Text(
                            text = "Rendu de « ${renderState.timeline.title} »",
                            style = MaterialTheme.typography.titleLarge,
                            textAlign = TextAlign.Center
                        )
                        LinearProgressIndicator(
                            progress = { (renderState.progressPercent / 100f).coerceIn(0.02f, 1f) },
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(8.dp)
                                .clip(RoundedCornerShape(4.dp)),
                            color = CinemaGold
                        )
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            CinemaBadge("${renderState.timeline.outputWidth}x${renderState.timeline.outputHeight}")
                            CinemaBadge("H.264 + AAC")
                            CinemaBadge("LUT 3D ${renderState.timeline.colorGrading.labelFr}")
                        }
                        when {
                            renderState.thermalDowngradedTo1080p && renderState.heavyEffectsFilteredForThermal -> {
                                CinemaBadge(
                                    text = "Température élevée : export 1080p et grain/halo GPU désactivés avant la passe",
                                    containerColor = CinemaGold.copy(alpha = 0.2f),
                                    contentColor = CinemaGold
                                )
                            }
                            renderState.thermalDowngradedTo1080p -> {
                                CinemaBadge(
                                    text = "Température élevée : export ajusté en 1080p pour protéger l'appareil",
                                    containerColor = CinemaGold.copy(alpha = 0.2f),
                                    contentColor = CinemaGold
                                )
                            }
                            renderState.heavyEffectsFilteredForThermal -> {
                                CinemaBadge(
                                    text = "Température élevée : grain/halo GPU désactivés (LUT 3D et vignette conservés)",
                                    containerColor = CinemaGold.copy(alpha = 0.2f),
                                    contentColor = CinemaGold
                                )
                            }
                            renderState.thermalWarning -> {
                                CinemaBadge(
                                    text = "Température élevée : passe en cours maintenue sans modification",
                                    containerColor = CinemaCrimson.copy(alpha = 0.2f),
                                    contentColor = CinemaCrimson
                                )
                            }
                        }
                        Text(
                            text = "Encodage matériel local via Media3 Transformer. Votre projet est préservé en cas d'annulation.",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            textAlign = TextAlign.Center
                        )
                        OutlinedButton(onClick = onCancelExport) {
                            Text("Annuler le rendu", color = CinemaCrimson)
                        }
                    }
                }
            }

            is ActiveRenderState.PublishingToGallery -> {
                CircularProgressIndicator(color = CinemaGold, modifier = Modifier.size(56.dp))
                Spacer(Modifier.height(20.dp))
                if (renderState.totalVersions > 1) {
                    CinemaBadge(
                        text = "Version ${renderState.versionIndex}/${renderState.totalVersions} · ${renderState.versionLabel}",
                        containerColor = CinemaTeal.copy(alpha = 0.2f),
                        contentColor = CinemaTeal
                    )
                    Spacer(Modifier.height(10.dp))
                }
                Text("Publication dans la Galerie...", style = MaterialTheme.typography.headlineMedium)
                Spacer(Modifier.height(8.dp))
                Text(
                    text = "Validation du conteneur MP4 et copie vérifiée vers Movies/ShortFilmMaker.",
                    style = MaterialTheme.typography.bodyLarge,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center
                )
            }

            is ActiveRenderState.Interrupted -> {
                Icon(
                    imageVector = Icons.Default.WarningAmber,
                    contentDescription = null,
                    tint = CinemaGold,
                    modifier = Modifier.size(56.dp)
                )
                Spacer(Modifier.height(14.dp))
                Text("Export interrompu", style = MaterialTheme.typography.headlineMedium)
                Spacer(Modifier.height(8.dp))
                Text(
                    text = renderState.reason,
                    style = MaterialTheme.typography.bodyLarge,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center
                )
                Spacer(Modifier.height(8.dp))
                Text(
                    text = "Aucune prise n'a été perdue.",
                    style = MaterialTheme.typography.labelMedium,
                    color = CinemaTeal
                )
                Spacer(Modifier.height(20.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    OutlinedButton(onClick = onBackToEditor) {
                        Text("Retour à l'éditeur")
                    }
                    Button(
                        onClick = onRetryExport,
                        colors = ButtonDefaults.buttonColors(containerColor = CinemaGold)
                    ) {
                        Icon(Icons.Default.Refresh, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Relancer l'export", fontWeight = FontWeight.Bold)
                    }
                }
            }

            is ActiveRenderState.Completed -> {
                CompletedFilmView(
                    completed = renderState,
                    onShare = { galleryUriString ->
                        val shareUri = galleryUriString?.let(Uri::parse)
                        if (shareUri != null) {
                            val shareIntent = Intent(Intent.ACTION_SEND).apply {
                                type = "video/mp4"
                                putExtra(Intent.EXTRA_STREAM, shareUri)
                                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                            }
                            context.startActivity(
                                Intent.createChooser(shareIntent, "Partager votre film")
                            )
                        }
                    },
                    onGoHome = onDoneGoHome
                )
            }

            is ActiveRenderState.Failed -> {
                Icon(
                    imageVector = Icons.Default.ErrorOutline,
                    contentDescription = null,
                    tint = CinemaCrimson,
                    modifier = Modifier.size(56.dp)
                )
                Spacer(Modifier.height(14.dp))
                Text("Échec de l'export", style = MaterialTheme.typography.headlineMedium)
                Spacer(Modifier.height(8.dp))
                Text(
                    text = renderState.errorMessage,
                    style = MaterialTheme.typography.bodyLarge,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center
                )
                Spacer(Modifier.height(8.dp))
                Text(
                    text = "Aucune prise n'a été perdue.",
                    style = MaterialTheme.typography.labelMedium,
                    color = CinemaTeal
                )
                Spacer(Modifier.height(20.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    OutlinedButton(onClick = onBackToEditor) {
                        Text("Retour à l'éditeur")
                    }
                    Button(
                        onClick = onRetryExport,
                        colors = ButtonDefaults.buttonColors(containerColor = CinemaGold)
                    ) {
                        Icon(Icons.Default.Refresh, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Réessayer", fontWeight = FontWeight.Bold)
                    }
                }
            }

            is ActiveRenderState.Cancelled -> {
                Text("Export annulé", style = MaterialTheme.typography.headlineMedium)
                Spacer(Modifier.height(12.dp))
                Button(onClick = onBackToEditor) {
                    Text("Retourner à l'éditeur")
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun CompletedFilmView(
    completed: ActiveRenderState.Completed,
    onShare: (String?) -> Unit,
    onGoHome: () -> Unit
) {
    val context = LocalContext.current
    var selectedIdx by remember(completed.outputs) { mutableIntStateOf(0) }
    val activeArtifact = completed.outputs.getOrNull(selectedIdx) ?: return

    val exoPlayer = remember(context) {
        ExoPlayer.Builder(context).build().apply {
            repeatMode = Player.REPEAT_MODE_ONE
            playWhenReady = true
        }
    }

    LaunchedEffect(activeArtifact.localMp4Path) {
        exoPlayer.setMediaItem(MediaItem.fromUri(Uri.fromFile(File(activeArtifact.localMp4Path))))
        exoPlayer.prepare()
    }

    DisposableEffect(exoPlayer) {
        onDispose { exoPlayer.release() }
    }

    Column(
        modifier = Modifier.fillMaxWidth(),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Icon(Icons.Default.CheckCircle, contentDescription = null, tint = CinemaSuccess)
            Text(
                text = if (completed.outputs.size > 1) {
                    "Vos ${completed.outputs.size} éditions sont prêtes !"
                } else {
                    "Votre film est prêt !"
                },
                style = MaterialTheme.typography.headlineMedium
            )
        }

        if (completed.outputs.size > 1) {
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                completed.outputs.forEachIndexed { idx, artifact ->
                    FilterChip(
                        selected = idx == selectedIdx,
                        onClick = { selectedIdx = idx },
                        label = { Text(artifact.versionLabel) }
                    )
                }
            }
        }

        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(330.dp)
                .clip(RoundedCornerShape(20.dp))
                .background(Color.Black)
                .border(1.dp, CinemaOutline, RoundedCornerShape(20.dp))
        ) {
            AndroidView(
                factory = { ctx ->
                    PlayerView(ctx).apply {
                        player = exoPlayer
                        useController = true
                    }
                },
                update = { view ->
                    if (view.player !== exoPlayer) view.player = exoPlayer
                },
                modifier = Modifier.fillMaxSize()
            )
        }

        val sizeMb = "%.1f Mo".format(activeArtifact.fileSizeBytes / (1024.0 * 1024.0))
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            CinemaBadge(activeArtifact.resolutionLabel)
            CinemaBadge(DurationFormatters.formatMillisAsSeconds(activeArtifact.durationMs))
            CinemaBadge(sizeMb)
        }

        when {
            completed.thermalDowngradedTo1080p && completed.heavyEffectsFilteredForThermal -> {
                Text(
                    text = "Résolution adaptée en 1080p et effets GPU lourds (grain/halo) désactivés suite à une montée thermique.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = CinemaGold,
                    textAlign = TextAlign.Center
                )
            }
            completed.thermalDowngradedTo1080p -> {
                Text(
                    text = "Résolution adaptée en 1080p suite à une montée thermique de l'appareil.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = CinemaGold,
                    textAlign = TextAlign.Center
                )
            }
            completed.heavyEffectsFilteredForThermal -> {
                Text(
                    text = "Grain/halo GPU désactivés avant l'encodage suite à une température élevée (LUT 3D et vignette conservés).",
                    style = MaterialTheme.typography.bodyMedium,
                    color = CinemaGold,
                    textAlign = TextAlign.Center
                )
            }
        }

        Text(
            text = if (activeArtifact.galleryContentUri != null) {
                "Enregistré dans la Galerie : Movies/ShortFilmMaker"
            } else {
                "Enregistré localement dans l'espace sécurisé du projet"
            },
            style = MaterialTheme.typography.bodyMedium,
            color = CinemaTeal
        )

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            OutlinedButton(
                onClick = onGoHome,
                modifier = Modifier.weight(1f),
                contentPadding = PaddingValues(vertical = 14.dp)
            ) {
                Icon(Icons.Default.Home, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(6.dp))
                Text("Accueil")
            }
            if (activeArtifact.galleryContentUri != null) {
                Button(
                    onClick = { onShare(activeArtifact.galleryContentUri) },
                    colors = ButtonDefaults.buttonColors(containerColor = CinemaGold),
                    modifier = Modifier.weight(1f),
                    contentPadding = PaddingValues(vertical = 14.dp)
                ) {
                    Icon(Icons.Default.Share, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Partager", fontWeight = FontWeight.Bold)
                }
            }
        }
    }
}
