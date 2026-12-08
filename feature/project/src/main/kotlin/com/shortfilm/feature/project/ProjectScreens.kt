package com.shortfilm.feature.project

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.CameraAlt
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.Lightbulb
import androidx.compose.material.icons.filled.MovieFilter
import androidx.compose.material.icons.filled.MusicNote
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material.icons.filled.VideoLibrary
import androidx.compose.material.icons.filled.WarningAmber
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.shortfilm.core.common.DurationFormatters
import com.shortfilm.core.designsystem.audio.rememberAssetAudioController
import com.shortfilm.core.designsystem.component.CameraMovementGuideCanvas
import com.shortfilm.core.designsystem.component.CinemaBadge
import com.shortfilm.core.designsystem.component.RenderProfileSelector
import com.shortfilm.core.designsystem.theme.CinemaCrimson
import com.shortfilm.core.designsystem.theme.CinemaGold
import com.shortfilm.core.designsystem.theme.CinemaOutline
import com.shortfilm.core.designsystem.theme.CinemaSuccess
import com.shortfilm.core.designsystem.theme.CinemaSurface
import com.shortfilm.core.designsystem.theme.CinemaSurfaceElevated
import com.shortfilm.core.designsystem.theme.CinemaSurfaceVariant
import com.shortfilm.core.designsystem.theme.CinemaTeal
import com.shortfilm.core.designsystem.theme.parseHexColorOrDefault
import com.shortfilm.domain.model.FilmProject
import com.shortfilm.domain.model.RenderJob
import kotlinx.coroutines.launch

@Composable
fun MyFilmsRoute(
    onOpenProject: (String) -> Unit,
    onExploreTemplates: () -> Unit,
    viewModel: MyFilmsViewModel = hiltViewModel()
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    MyFilmsScreen(
        state = state,
        onOpenProject = onOpenProject,
        onDeleteProject = viewModel::deleteProject,
        onExploreTemplates = onExploreTemplates
    )
}

@Composable
fun MyFilmsScreen(
    state: MyFilmsUiState,
    onOpenProject: (String) -> Unit,
    onDeleteProject: (String) -> Unit,
    onExploreTemplates: () -> Unit
) {
    var projectPendingDelete by remember { mutableStateOf<FilmProject?>(null) }

    projectPendingDelete?.let { target ->
        AlertDialog(
            onDismissRequest = { projectPendingDelete = null },
            title = { Text("Supprimer ce projet ?") },
            text = {
                Text("Le brouillon « ${target.title} » et ses prises associées seront supprimés du stockage local.")
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        onDeleteProject(target.id)
                        projectPendingDelete = null
                    }
                ) {
                    Text("Supprimer", color = CinemaCrimson)
                }
            },
            dismissButton = {
                TextButton(onClick = { projectPendingDelete = null }) {
                    Text("Annuler")
                }
            }
        )
    }

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        item {
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text("Mes Films", style = MaterialTheme.typography.headlineMedium)
                Text(
                    text = "Vos tournages sont sauvegardés automatiquement hors-ligne et peuvent être repris à tout instant.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }

        if (!state.isLoading && state.projects.isEmpty()) {
            item {
                Card(
                    colors = CardDefaults.cardColors(containerColor = CinemaSurface),
                    shape = RoundedCornerShape(18.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .border(1.dp, CinemaOutline, RoundedCornerShape(18.dp))
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(24.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Default.MovieFilter,
                            contentDescription = null,
                            tint = CinemaGold,
                            modifier = Modifier.size(40.dp)
                        )
                        Text("Aucun tournage en cours", style = MaterialTheme.typography.titleLarge)
                        Text(
                            text = "Sélectionnez un template dans la bibliothèque pour préparer votre premier film guidé.",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Button(
                            onClick = onExploreTemplates,
                            colors = ButtonDefaults.buttonColors(containerColor = CinemaGold)
                        ) {
                            Text("Parcourir les templates", fontWeight = FontWeight.Bold)
                        }
                    }
                }
            }
        } else {
            items(state.projects, key = { it.id }) { project ->
                ProjectItemCard(
                    project = project,
                    onOpen = { onOpenProject(project.id) },
                    onRequestDelete = { projectPendingDelete = project }
                )
            }
        }
    }
}

@Composable
private fun ProjectItemCard(
    project: FilmProject,
    onOpen: () -> Unit,
    onRequestDelete: () -> Unit
) {
    val accent = parseHexColorOrDefault(project.template.accentHex)
    Card(
        modifier = Modifier
            .fillMaxWidth()
            .border(1.dp, CinemaOutline, RoundedCornerShape(18.dp))
            .clickable(onClick = onOpen),
        colors = CardDefaults.cardColors(containerColor = CinemaSurface),
        shape = RoundedCornerShape(18.dp)
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    CinemaBadge(
                        text = project.status.labelFr,
                        containerColor = accent.copy(alpha = 0.2f),
                        contentColor = accent
                    )
                    CinemaBadge(project.renderProfile.labelFr)
                    CinemaBadge(project.aspectRatio.code)
                }
                IconButton(onClick = onRequestDelete) {
                    Icon(
                        imageVector = Icons.Default.DeleteOutline,
                        contentDescription = "Supprimer",
                        tint = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
            Text(project.title, style = MaterialTheme.typography.titleLarge)
            Text(
                text = "${project.experienceMode.labelFr} · Plan actif ${project.currentShotIndex + 1} / ${project.totalShotsCount}",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            LinearProgressIndicator(
                progress = { project.progressFraction.coerceIn(0f, 1f) },
                modifier = Modifier
                    .fillMaxWidth()
                    .height(6.dp)
                    .clip(RoundedCornerShape(3.dp)),
                color = accent,
                trackColor = CinemaSurfaceVariant
            )
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "${project.completedShotsCount} / ${project.totalShotsCount} plans capturés",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                OutlinedButton(onClick = onOpen) {
                    Text("Ouvrir le plateau")
                }
            }
        }
    }
}

@Composable
fun ProjectPreparationRoute(
    onBack: () -> Unit,
    onLaunchGuidedCamera: (projectId: String, shotIndex: Int) -> Unit,
    onOpenFilmEditor: (projectId: String) -> Unit,
    onResumeInterruptedExport: (projectId: String, job: RenderJob) -> Unit = { _, _ -> },
    viewModel: ProjectPreparationViewModel = hiltViewModel()
) {
    val project by viewModel.projectState.collectAsStateWithLifecycle()
    val interruptedJob by viewModel.latestInterruptedJob.collectAsStateWithLifecycle()
    val isImportingTake by viewModel.isImportingTake.collectAsStateWithLifecycle()
    val importStatusMessage by viewModel.importStatusMessage.collectAsStateWithLifecycle()
    var pendingImportShotId by remember { mutableStateOf<String?>(null) }

    val videoPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia()
    ) { uri ->
        val targetShotId = pendingImportShotId
        pendingImportShotId = null
        if (uri != null && targetShotId != null) {
            viewModel.importVideoForShot(targetShotId, uri.toString())
        }
    }

    ProjectPreparationScreen(
        project = project,
        interruptedJob = interruptedJob,
        isImportingTake = isImportingTake,
        importStatusMessage = importStatusMessage,
        onClearImportStatusMessage = viewModel::clearImportStatusMessage,
        onImportVideoForShot = { shotId ->
            pendingImportShotId = shotId
            videoPickerLauncher.launch(
                PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.VideoOnly)
            )
        },
        onBack = onBack,
        onDeleteProject = { viewModel.deleteCurrentProject(onDeleted = onBack) },
        onSelectShotIndex = viewModel::selectShotIndex,
        onSwitchProfile = viewModel::switchRenderProfile,
        onLaunchGuidedCamera = onLaunchGuidedCamera,
        onOpenFilmEditor = onOpenFilmEditor,
        onResumeInterruptedExport = onResumeInterruptedExport
    )
}

@Composable
fun ProjectPreparationScreen(
    project: FilmProject?,
    interruptedJob: RenderJob? = null,
    isImportingTake: Boolean = false,
    importStatusMessage: String? = null,
    onClearImportStatusMessage: () -> Unit = {},
    onImportVideoForShot: (projectShotId: String) -> Unit = {},
    onBack: () -> Unit,
    onDeleteProject: () -> Unit,
    onSelectShotIndex: (Int) -> Unit,
    onSwitchProfile: (com.shortfilm.domain.model.RenderProfile) -> Unit,
    onLaunchGuidedCamera: (projectId: String, shotIndex: Int) -> Unit,
    onOpenFilmEditor: (projectId: String) -> Unit,
    onResumeInterruptedExport: (projectId: String, job: RenderJob) -> Unit = { _, _ -> }
) {
    val snackbarHostState = remember { SnackbarHostState() }
    val audioController = rememberAssetAudioController()
    var confirmDelete by remember { mutableStateOf(false) }

    LaunchedEffect(importStatusMessage) {
        if (importStatusMessage != null) {
            snackbarHostState.showSnackbar(importStatusMessage)
            onClearImportStatusMessage()
        }
    }

    if (confirmDelete && project != null) {
        AlertDialog(
            onDismissRequest = { confirmDelete = false },
            title = { Text("Supprimer ce projet ?") },
            text = {
                Text("Le projet « ${project.title} » et ses prises associées seront supprimés du stockage local.")
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        confirmDelete = false
                        audioController.stop()
                        onDeleteProject()
                    }
                ) {
                    Text("Supprimer", color = CinemaCrimson)
                }
            },
            dismissButton = {
                TextButton(onClick = { confirmDelete = false }) {
                    Text("Annuler")
                }
            }
        )
    }

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        snackbarHost = { SnackbarHost(snackbarHostState) },
        bottomBar = {
            if (project != null && project.shots.isNotEmpty()) {
                val activeIdx = project.currentShotIndex.coerceIn(0, project.shots.lastIndex)
                val activeShot = project.shots[activeIdx]
                val allCaptured = project.completedShotsCount >= project.totalShotsCount && project.totalShotsCount > 0
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(CinemaSurface)
                        .border(1.dp, CinemaOutline)
                        .navigationBarsPadding()
                        .padding(horizontal = 16.dp, vertical = 10.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Button(
                            onClick = {
                                audioController.stop()
                                onLaunchGuidedCamera(project.id, activeIdx)
                            },
                            colors = ButtonDefaults.buttonColors(
                                containerColor = if (allCaptured) CinemaSurfaceElevated else CinemaCrimson
                            ),
                            modifier = Modifier
                                .weight(1f)
                                .height(50.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Default.CameraAlt,
                                contentDescription = null,
                                tint = Color.White,
                                modifier = Modifier.size(18.dp)
                            )
                            Spacer(Modifier.width(6.dp))
                            Text(
                                text = if (activeShot.isCaptured) {
                                    "Refilmer %02d".format(activeIdx + 1)
                                } else {
                                    "Filmer %02d/%02d".format(activeIdx + 1, project.totalShotsCount)
                                },
                                color = Color.White,
                                fontWeight = FontWeight.Bold,
                                maxLines = 1,
                                softWrap = false
                            )
                        }

                        if (project.completedShotsCount > 0) {
                            Button(
                                onClick = {
                                    audioController.stop()
                                    onOpenFilmEditor(project.id)
                                },
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = if (allCaptured) CinemaGold else CinemaTeal
                                ),
                                modifier = Modifier
                                    .weight(1f)
                                    .height(50.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Default.MovieFilter,
                                    contentDescription = null,
                                    modifier = Modifier.size(18.dp)
                                )
                                Spacer(Modifier.width(6.dp))
                                Text(
                                    text = if (allCaptured) "Générer le film" else "Montage (${project.completedShotsCount}/${project.totalShotsCount})",
                                    fontWeight = FontWeight.Bold,
                                    maxLines = 1,
                                    softWrap = false
                                )
                            }
                        }
                    }
                }
            }
        }
    ) { innerPadding ->
        if (project == null || project.shots.isEmpty()) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding),
                contentAlignment = Alignment.Center
            ) {
                Text("Chargement de la feuille de tournage...")
            }
            return@Scaffold
        }

        val accent = parseHexColorOrDefault(project.template.accentHex)
        val activeIndex = project.currentShotIndex.coerceIn(0, project.shots.lastIndex)
        val activeProjectShot = project.shots[activeIndex]
        val activeTemplateShot = activeProjectShot.templateShot
        val spec = project.activeProfileSpec
        val isPlayingAudio = audioController.playingAssetPath == spec.musicAssetPath

        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            item {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Retour")
                    }
                    Column(modifier = Modifier.weight(1f)) {
                        Text(project.title, style = MaterialTheme.typography.headlineMedium)
                        Text(
                            text = "${project.experienceMode.labelFr} · Format ${project.aspectRatio.code} · Sauvegarde locale active",
                            style = MaterialTheme.typography.bodyMedium,
                            color = CinemaTeal
                        )
                    }
                    IconButton(onClick = { confirmDelete = true }) {
                        Icon(
                            imageVector = Icons.Default.DeleteOutline,
                            contentDescription = "Supprimer ce projet",
                            tint = CinemaCrimson
                        )
                    }
                }
            }

            item {
                RenderProfileSelector(
                    selectedProfile = project.renderProfile,
                    onProfileSelected = onSwitchProfile
                )
            }

            item {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(14.dp))
                        .background(CinemaSurfaceElevated)
                        .padding(12.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.weight(1f)
                    ) {
                        Icon(Icons.Default.MusicNote, contentDescription = null, tint = CinemaGold)
                        Column {
                            Text(
                                text = "${spec.musicTitle} · ${spec.targetDurationSec}s",
                                style = MaterialTheme.typography.titleMedium
                            )
                            Text(
                                text = "${spec.colorGrading.labelFr} · ${spec.defaultTransition.labelFr}",
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                    OutlinedButton(onClick = { audioController.toggle(spec.musicAssetPath) }) {
                        Icon(
                            imageVector = if (isPlayingAudio) Icons.Default.Stop else Icons.Default.PlayArrow,
                            contentDescription = null,
                            modifier = Modifier.size(16.dp)
                        )
                        Spacer(Modifier.width(4.dp))
                        Text(if (isPlayingAudio) "Stop" else "Bande-son")
                    }
                }
            }

            if (interruptedJob != null && project.completedShotsCount > 0) {
                item {
                    Card(
                        colors = CardDefaults.cardColors(containerColor = CinemaGold.copy(alpha = 0.14f)),
                        shape = RoundedCornerShape(16.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .border(1.dp, CinemaGold, RoundedCornerShape(16.dp))
                    ) {
                        Column(
                            modifier = Modifier.padding(14.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Default.WarningAmber,
                                    contentDescription = null,
                                    tint = CinemaGold
                                )
                                Text(
                                    text = "Export précédent interrompu (${interruptedJob.progressPercent}%)",
                                    style = MaterialTheme.typography.titleMedium,
                                    color = CinemaGold
                                )
                            }
                            Text(
                                text = interruptedJob.errorMessage
                                    ?: "Le rendu a été interrompu avant sa fin. Relancez l'export en un clic sans perte de prises.",
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                            Button(
                                onClick = {
                                    audioController.stop()
                                    onResumeInterruptedExport(project.id, interruptedJob)
                                },
                                colors = ButtonDefaults.buttonColors(containerColor = CinemaGold)
                            ) {
                                Icon(
                                    imageVector = Icons.Default.Refresh,
                                    contentDescription = null,
                                    modifier = Modifier.size(18.dp)
                                )
                                Spacer(Modifier.width(6.dp))
                                Text("Relancer l'export", fontWeight = FontWeight.Bold)
                            }
                        }
                    }
                }
            }

            if (project.completedShotsCount >= project.totalShotsCount && project.totalShotsCount > 0) {
                item {
                    Card(
                        colors = CardDefaults.cardColors(containerColor = CinemaSuccess.copy(alpha = 0.16f)),
                        shape = RoundedCornerShape(16.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .border(1.dp, CinemaSuccess, RoundedCornerShape(16.dp))
                    ) {
                        Column(
                            modifier = Modifier.padding(14.dp),
                            verticalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Text(
                                text = "✓ Tournage complet (${project.completedShotsCount}/${project.totalShotsCount} plans)",
                                style = MaterialTheme.typography.titleMedium,
                                color = CinemaSuccess
                            )
                            Text(
                                text = "Toutes les séquences sont prêtes ! Appuyez sur « Générer le film » pour prévisualiser et exporter en MP4 1080p.",
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                        }
                    }
                }
            }

            item {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        text = "Sélecteur de plan (${project.completedShotsCount}/${project.totalShotsCount} capturés)",
                        style = MaterialTheme.typography.titleMedium
                    )
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        itemsIndexed(project.shots) { idx, pShot ->
                            val selected = idx == activeIndex
                            val chipBorder = when {
                                selected -> accent
                                pShot.isCaptured -> CinemaSuccess.copy(alpha = 0.7f)
                                else -> CinemaOutline
                            }
                            Box(
                                modifier = Modifier
                                    .clip(RoundedCornerShape(12.dp))
                                    .background(if (selected) accent.copy(alpha = 0.22f) else CinemaSurface)
                                    .border(
                                        width = 1.dp,
                                        color = chipBorder,
                                        shape = RoundedCornerShape(12.dp)
                                    )
                                    .clickable { onSelectShotIndex(idx) }
                                    .padding(horizontal = 14.dp, vertical = 10.dp)
                            ) {
                                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                    Text(
                                        text = if (pShot.isCaptured) {
                                            "✓ PLAN %02d".format(idx + 1)
                                        } else {
                                            "PLAN %02d".format(idx + 1)
                                        },
                                        style = MaterialTheme.typography.labelMedium,
                                        color = when {
                                            selected -> accent
                                            pShot.isCaptured -> CinemaSuccess
                                            else -> MaterialTheme.colorScheme.onSurfaceVariant
                                        }
                                    )
                                    Text(
                                        text = if (pShot.takes.isNotEmpty()) {
                                            "${pShot.takes.size} prise(s)"
                                        } else {
                                            pShot.templateShot.shotType.labelFr
                                        },
                                        style = MaterialTheme.typography.bodyMedium
                                    )
                                }
                            }
                        }
                    }
                }
            }

            item {
                Card(
                    colors = CardDefaults.cardColors(containerColor = CinemaSurface),
                    shape = RoundedCornerShape(20.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .border(1.dp, CinemaOutline, RoundedCornerShape(20.dp))
                ) {
                    Column(
                        modifier = Modifier.padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(14.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            CinemaBadge(
                                text = activeTemplateShot.sceneTitle,
                                containerColor = accent.copy(alpha = 0.18f),
                                contentColor = accent
                            )
                            CinemaBadge(activeTemplateShot.framingGuide.labelFr)
                        }

                        CameraMovementGuideCanvas(
                            movement = activeTemplateShot.cameraMovement,
                            framingGuide = activeTemplateShot.framingGuide,
                            accentColor = accent,
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(210.dp)
                        )

                        Text(
                            text = "Plan %02d — %s".format(activeIndex + 1, activeTemplateShot.title),
                            style = MaterialTheme.typography.headlineMedium
                        )

                        Text(
                            text = activeTemplateShot.instruction,
                            style = MaterialTheme.typography.bodyLarge
                        )

                        if (activeTemplateShot.lightingOrSetupTip.isNotBlank()) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(12.dp))
                                    .background(CinemaSurfaceVariant)
                                    .padding(12.dp),
                                horizontalArrangement = Arrangement.spacedBy(10.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Icon(Icons.Default.Lightbulb, contentDescription = null, tint = CinemaGold)
                                Text(
                                    text = activeTemplateShot.lightingOrSetupTip,
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }

                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            CinemaBadge(
                                text = "Durée conseillée : ${DurationFormatters.formatMillisAsSeconds(activeTemplateShot.minSourceDurationMs)}",
                                containerColor = CinemaGold.copy(alpha = 0.18f),
                                contentColor = CinemaGold
                            )
                            CinemaBadge(
                                text = "Objectif montage : ${DurationFormatters.formatMillisAsSeconds(activeTemplateShot.effectiveDurationMs(spec))}",
                                containerColor = CinemaTeal.copy(alpha = 0.18f),
                                contentColor = CinemaTeal
                            )
                        }

                        OutlinedButton(
                            onClick = { onImportVideoForShot(activeProjectShot.id) },
                            enabled = !isImportingTake,
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("import_gallery_video_button")
                        ) {
                            if (isImportingTake) {
                                CircularProgressIndicator(
                                    modifier = Modifier.size(16.dp),
                                    strokeWidth = 2.dp
                                )
                            } else {
                                Icon(
                                    imageVector = Icons.Default.VideoLibrary,
                                    contentDescription = null,
                                    modifier = Modifier.size(18.dp)
                                )
                            }
                            Spacer(Modifier.width(8.dp))
                            Text(
                                text = if (isImportingTake) {
                                    "Importation et analyse en cours..."
                                } else {
                                    "Importer une vidéo depuis la galerie"
                                },
                                maxLines = 1
                            )
                        }

                        activeProjectShot.selectedTake?.let { chosenTake ->
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(12.dp))
                                    .background(CinemaSuccess.copy(alpha = 0.14f))
                                    .padding(12.dp),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = "Prise retenue : Take ${chosenTake.takeNumber} (${DurationFormatters.formatMillisAsSeconds(chosenTake.durationMs)})",
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = CinemaSuccess,
                                    fontWeight = FontWeight.SemiBold
                                )
                                chosenTake.qualityScore?.let { qs ->
                                    CinemaBadge(
                                        text = "Qualité ${qs.toInt()}%",
                                        containerColor = CinemaSuccess.copy(alpha = 0.22f),
                                        contentColor = CinemaSuccess
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}
