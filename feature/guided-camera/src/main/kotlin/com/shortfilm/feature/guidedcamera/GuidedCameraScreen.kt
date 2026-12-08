package com.shortfilm.feature.guidedcamera

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.BitmapFactory
import android.net.Uri
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.camera.view.PreviewView
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.horizontalScroll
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
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.NavigateBefore
import androidx.compose.material.icons.automirrored.filled.NavigateNext
import androidx.compose.material.icons.filled.Cameraswitch
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.PlayCircleOutline
import androidx.compose.material.icons.filled.VideoLibrary
import androidx.compose.material.icons.filled.Videocam
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.shortfilm.core.camera.GuidedCameraSessionController
import com.shortfilm.core.camera.RecordingSessionState
import com.shortfilm.core.common.DurationFormatters
import com.shortfilm.core.designsystem.component.CinemaBadge
import com.shortfilm.core.designsystem.theme.CinemaCrimson
import com.shortfilm.core.designsystem.theme.CinemaGold
import com.shortfilm.core.designsystem.theme.CinemaOutline
import com.shortfilm.core.designsystem.theme.CinemaSuccess
import com.shortfilm.core.designsystem.theme.CinemaSurface
import com.shortfilm.core.designsystem.theme.CinemaSurfaceElevated
import com.shortfilm.core.designsystem.theme.CinemaTeal
import com.shortfilm.core.designsystem.theme.parseHexColorOrDefault
import com.shortfilm.domain.model.AspectRatio
import com.shortfilm.domain.model.FramingGuide
import com.shortfilm.domain.model.HardwareProfileTier
import com.shortfilm.domain.model.LensZoomPreset
import com.shortfilm.domain.model.LiveAssistanceTelemetry
import com.shortfilm.domain.model.NormalizedBoundingBox
import com.shortfilm.domain.model.ProjectShot
import com.shortfilm.domain.model.ShotRecommendation
import com.shortfilm.domain.model.SubjectPresenceState
import com.shortfilm.domain.model.TemplateShot
import com.shortfilm.domain.model.VideoTake
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlin.math.abs

@Composable
fun GuidedCameraRoute(
    onBackToPreparation: () -> Unit,
    viewModel: GuidedCameraViewModel = hiltViewModel()
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current

    var hasCameraPermission by remember {
        mutableStateOf(
            ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) ==
                PackageManager.PERMISSION_GRANTED
        )
    }
    var hasAudioPermission by remember {
        mutableStateOf(
            ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) ==
                PackageManager.PERMISSION_GRANTED
        )
    }
    var hasRequestedPermissions by remember { mutableStateOf(false) }

    val permissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestMultiplePermissions()
    ) { grants ->
        hasRequestedPermissions = true
        hasCameraPermission = grants[Manifest.permission.CAMERA] == true ||
            ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED
        hasAudioPermission = grants[Manifest.permission.RECORD_AUDIO] == true ||
            ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED
    }

    DisposableEffect(lifecycleOwner, context) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                hasCameraPermission = ContextCompat.checkSelfPermission(
                    context,
                    Manifest.permission.CAMERA
                ) == PackageManager.PERMISSION_GRANTED
                hasAudioPermission = ContextCompat.checkSelfPermission(
                    context,
                    Manifest.permission.RECORD_AUDIO
                ) == PackageManager.PERMISSION_GRANTED
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    val galleryPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia()
    ) { uri ->
        if (uri != null) {
            viewModel.importVideoForCurrentShot(uri.toString())
        }
    }

    LaunchedEffect(Unit) {
        if (!hasCameraPermission || !hasAudioPermission) {
            permissionLauncher.launch(
                arrayOf(Manifest.permission.CAMERA, Manifest.permission.RECORD_AUDIO)
            )
        }
    }

    state.previewingTake?.let { take ->
        val selectedId = state.activeProjectShot?.selectedTake?.id
        TakeVideoPlayerDialog(
            take = take,
            isCurrentlySelected = take.id == selectedId,
            onDismiss = viewModel::closeTakePreview,
            onSelectPreferred = { viewModel.markTakeAsPreferred(take) },
            onDelete = { viewModel.deleteTake(take) }
        )
    }

    if (!hasCameraPermission) {
        CameraPermissionGate(
            showOpenSettingsShortcut = hasRequestedPermissions,
            onBack = onBackToPreparation,
            onRequestPermissions = {
                permissionLauncher.launch(
                    arrayOf(Manifest.permission.CAMERA, Manifest.permission.RECORD_AUDIO)
                )
            },
            onOpenAppSettings = {
                val intent = Intent(
                    Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                    Uri.fromParts("package", context.packageName, null)
                ).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                runCatching { context.startActivity(intent) }
            }
        )
    } else {
        GuidedCameraScreen(
            state = state,
            hasAudioPermission = hasAudioPermission,
            onBack = onBackToPreparation,
            onPreviousShot = viewModel::goToPreviousShot,
            onNextShot = viewModel::goToNextShot,
            onPrepareNextFile = viewModel::prepareOutputFileForCurrentShot,
            onRecordingCompleted = viewModel::onRecordingFinished,
            onRecordingError = viewModel::onRecordingError,
            onOpenTakePreview = viewModel::openTakePreview,
            onConsumeStatusMessage = viewModel::clearStatusMessage,
            onDismissRecommendation = viewModel::dismissRecommendation,
            onImportFromGallery = {
                galleryPickerLauncher.launch(
                    PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.VideoOnly)
                )
            }
        )
    }
}

@Composable
private fun CameraPermissionGate(
    showOpenSettingsShortcut: Boolean = false,
    onBack: () -> Unit,
    onRequestPermissions: () -> Unit,
    onOpenAppSettings: () -> Unit = {}
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .statusBarsPadding()
            .navigationBarsPadding()
            .padding(24.dp),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Icon(
            imageVector = Icons.Default.Videocam,
            contentDescription = null,
            tint = CinemaGold,
            modifier = Modifier.size(56.dp)
        )
        Spacer(Modifier.height(16.dp))
        Text(
            text = stringResource(R.string.camera_permission_title),
            style = MaterialTheme.typography.headlineMedium,
            textAlign = TextAlign.Center
        )
        Spacer(Modifier.height(8.dp))
        Text(
            text = stringResource(R.string.camera_permission_rationale),
            style = MaterialTheme.typography.bodyLarge,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center
        )
        if (showOpenSettingsShortcut) {
            Spacer(Modifier.height(12.dp))
            Text(
                text = stringResource(R.string.camera_permission_settings_hint),
                style = MaterialTheme.typography.bodyMedium,
                color = CinemaGold,
                textAlign = TextAlign.Center
            )
        }
        Spacer(Modifier.height(24.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Button(onClick = onBack, colors = ButtonDefaults.buttonColors(containerColor = CinemaSurfaceElevated)) {
                Text(stringResource(R.string.camera_action_back), color = Color.White)
            }
            Button(onClick = onRequestPermissions, colors = ButtonDefaults.buttonColors(containerColor = CinemaGold)) {
                Text(stringResource(R.string.camera_action_allow), fontWeight = FontWeight.Bold)
            }
        }
        if (showOpenSettingsShortcut) {
            Spacer(Modifier.height(12.dp))
            OutlinedButton(onClick = onOpenAppSettings) {
                Text(stringResource(R.string.camera_action_open_settings))
            }
        }
    }
}

@Composable
private fun GuidedCameraScreen(
    state: GuidedCameraUiState,
    hasAudioPermission: Boolean,
    onBack: () -> Unit,
    onPreviousShot: () -> Unit,
    onNextShot: () -> Unit,
    onPrepareNextFile: () -> java.io.File?,
    onRecordingCompleted: (java.io.File, Float, ShotRecommendation) -> Unit,
    onRecordingError: (String) -> Unit,
    onOpenTakePreview: (VideoTake) -> Unit,
    onConsumeStatusMessage: () -> Unit,
    onDismissRecommendation: () -> Unit,
    onImportFromGallery: () -> Unit = {}
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val snackbarHostState = remember { SnackbarHostState() }

    val controller = remember(context) { GuidedCameraSessionController(context.applicationContext) }
    val lifecycleCoroutineScope = rememberCoroutineScope()
    val previewView = remember(context) {
        PreviewView(context).apply {
            implementationMode = PreviewView.ImplementationMode.COMPATIBLE
            scaleType = PreviewView.ScaleType.FILL_CENTER
        }
    }

    DisposableEffect(lifecycleOwner, controller) {
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_PAUSE -> controller.onLifecyclePause()
                Lifecycle.Event.ON_STOP -> controller.onLifecycleStop()
                Lifecycle.Event.ON_RESUME -> {
                    lifecycleCoroutineScope.launch {
                        controller.onLifecycleResume(lifecycleOwner)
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

    DisposableEffect(controller) {
        onDispose { controller.release() }
    }

    val recordingState by controller.recordingState.collectAsStateWithLifecycle()
    val currentZoom by controller.currentZoomRatio.collectAsStateWithLifecycle()
    val isFrontCamera by controller.isUsingFrontCamera.collectAsStateWithLifecycle()
    val telemetry by controller.telemetry.collectAsStateWithLifecycle()

    var showReferenceCard by remember { mutableStateOf(true) }
    var showExpandedMovementGuide by remember { mutableStateOf(false) }
    var lastTapFocusOffset by remember { mutableStateOf<Offset?>(null) }

    LaunchedEffect(lastTapFocusOffset) {
        if (lastTapFocusOffset != null) {
            delay(1100L)
            lastTapFocusOffset = null
        }
    }

    LaunchedEffect(state.statusMessage) {
        val msg = state.statusMessage
        if (msg != null) {
            val resolved = when (msg) {
                is CameraStatusMessage.Recorded -> context.getString(
                    R.string.camera_status_recorded,
                    msg.takeNumber,
                    msg.scorePct,
                    msg.recommendationLabel
                )
                is CameraStatusMessage.Imported -> context.getString(
                    R.string.camera_status_imported,
                    msg.takeNumber,
                    msg.scorePct
                )
                is CameraStatusMessage.PreferredSelected -> context.getString(
                    R.string.camera_status_preferred,
                    msg.takeNumber
                )
                is CameraStatusMessage.Deleted -> context.getString(
                    R.string.camera_status_deleted,
                    msg.takeNumber
                )
                is CameraStatusMessage.RawError -> msg.message
            }
            if (resolved.isNotBlank()) {
                snackbarHostState.showSnackbar(resolved)
            }
            onConsumeStatusMessage()
        }
    }

    val project = state.project
    val activeProjectShot = state.activeProjectShot
    val activeTemplateShot = activeProjectShot?.templateShot

    LaunchedEffect(
        activeTemplateShot?.id,
        activeTemplateShot?.cameraMovement,
        activeTemplateShot?.framingGuide,
        activeTemplateShot?.shotType
    ) {
        val shot = activeTemplateShot ?: return@LaunchedEffect
        controller.setShotGuidance(
            movement = shot.cameraMovement,
            framingGuide = shot.framingGuide,
            shotType = shot.shotType
        )
    }

    val caps = state.capabilities
    val prefer4K = caps?.tier == HardwareProfileTier.PREMIUM &&
        caps.isThermalNominal
    val prefer60Fps = !isFrontCamera &&
        caps?.isThermalNominal == true &&
        if (prefer4K) caps.supports4K60Fps else caps.supports1080p60Fps
    val enableStab = (activeTemplateShot?.stabilizationRequired ?: true) &&
        (caps?.supportsVideoStabilization ?: false)

    LaunchedEffect(lifecycleOwner, isFrontCamera, prefer4K, prefer60Fps, enableStab) {
        runCatching {
            controller.bindToLifecycle(
                lifecycleOwner = lifecycleOwner,
                previewView = previewView,
                prefer4K = prefer4K,
                prefer60Fps = prefer60Fps,
                enableVideoStabilization = enableStab,
                useFrontCamera = isFrontCamera
            )
        }.onFailure { e ->
            onRecordingError(context.getString(R.string.camera_init_error, e.message.orEmpty()))
        }
    }

    if (project == null || activeProjectShot == null || activeTemplateShot == null) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(Color.Black),
            contentAlignment = Alignment.Center
        ) {
            Text(stringResource(R.string.camera_preparing_viewfinder), color = Color.White)
        }
        return
    }

    val accent = parseHexColorOrDefault(project.template.accentHex)

    if (showExpandedMovementGuide) {
        MovementVideoPreviewDialog(
            shotTitle = stringResource(
                R.string.camera_shot_heading_short,
                state.activeShotIndex + 1,
                activeTemplateShot.title,
                activeTemplateShot.shotType.labelFr
            ),
            movement = activeTemplateShot.cameraMovement,
            framingGuide = activeTemplateShot.framingGuide,
            instructionText = activeTemplateShot.instruction,
            accentColor = accent,
            onDismiss = { showExpandedMovementGuide = false }
        )
    }
    val isRecording = recordingState is RecordingSessionState.RecordingActive
    val elapsedMs = (recordingState as? RecordingSessionState.RecordingActive)?.elapsedMs ?: 0L
    val minDurationMs = activeTemplateShot.minSourceDurationMs
    val usableDurationMs = activeTemplateShot.effectiveDurationMs(project.activeProfileSpec)
    val reachedMinDuration = elapsedMs >= minDurationMs

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black)
    ) {
        // 1. Retour CameraX en direct avec mise au point tactile
        AndroidView(
            factory = { previewView },
            modifier = Modifier
                .fillMaxSize()
                .pointerInput(Unit) {
                    detectTapGestures { offset ->
                        lastTapFocusOffset = offset
                        controller.tapToFocus(previewView, offset.x, offset.y)
                    }
                }
        )

        // 2. Masque de ratio & Grille de cadrage cinéma + Boîte ML Kit sujet + Anneau focus
        ViewfinderFramingOverlay(
            aspectRatio = project.aspectRatio,
            framingGuide = activeTemplateShot.framingGuide,
            focusTapPoint = lastTapFocusOffset,
            subjectBox = telemetry.subjectNormalizedBox,
            subjectPresence = telemetry.subjectPresenceState,
            accentColor = accent,
            modifier = Modifier.fillMaxSize()
        )

        // 3. Interface HUD haute + basse (télémétrie fixe placée au-dessus des commandes de zoom)
        GuidedCameraHudLayout(
            projectTitle = project.title,
            shotIndex = state.activeShotIndex,
            totalShots = project.totalShotsCount,
            activeTemplateShot = activeTemplateShot,
            activeProjectShot = activeProjectShot,
            accentColor = accent,
            telemetry = telemetry,
            isRecording = isRecording,
            isSaving = recordingState is RecordingSessionState.Saving,
            elapsedMs = elapsedMs,
            reachedMinDuration = reachedMinDuration,
            canSwitchLens = state.capabilities?.hasFrontCamera == true && controller.canSwitchLens(),
            isReferenceVisible = showReferenceCard,
            isExpandedGuideOpen = showExpandedMovementGuide,
            isFrontCamera = isFrontCamera,
            zoomPresets = state.capabilities?.zoomPresets.orEmpty(),
            currentZoomRatio = currentZoom,
            hardwareTierLabel = state.capabilities?.tier?.labelFr,
            lastTakeRecommendation = state.lastTakeRecommendation,
            snackbarHostState = snackbarHostState,
            usableDurationMs = usableDurationMs,
            onBack = {
                if (isRecording) controller.stopRecording()
                onBack()
            },
            onPreviousShot = onPreviousShot,
            onNextShot = onNextShot,
            onToggleReference = { showReferenceCard = !showReferenceCard },
            onSwitchLens = { controller.requestLensSwitch() },
            onSelectZoom = { ratio -> controller.setZoomRatio(ratio) },
            onShutterClick = {
                if (isRecording) {
                    controller.stopRecording()
                } else {
                    val file = onPrepareNextFile()
                    if (file != null) {
                        controller.startRecording(
                            outputFile = file,
                            withAudio = hasAudioPermission,
                            onCompleted = onRecordingCompleted,
                            onError = onRecordingError
                        )
                    }
                }
            },
            onDismissRecommendation = onDismissRecommendation,
            onOpenTakePreview = onOpenTakePreview,
            onExpandMovementGuide = { showExpandedMovementGuide = true },
            isImportingTake = state.isImportingTake,
            onImportFromGallery = onImportFromGallery,
            modifier = Modifier
                .fillMaxSize()
                .statusBarsPadding()
                .navigationBarsPadding()
        )
    }
}

@Composable
fun GuidedCameraHudLayout(
    projectTitle: String,
    shotIndex: Int,
    totalShots: Int,
    activeTemplateShot: TemplateShot,
    activeProjectShot: ProjectShot,
    accentColor: Color,
    telemetry: LiveAssistanceTelemetry,
    isRecording: Boolean,
    isSaving: Boolean,
    elapsedMs: Long,
    reachedMinDuration: Boolean,
    canSwitchLens: Boolean,
    isReferenceVisible: Boolean,
    isFrontCamera: Boolean,
    zoomPresets: List<LensZoomPreset>,
    currentZoomRatio: Float,
    hardwareTierLabel: String?,
    lastTakeRecommendation: ShotRecommendation?,
    snackbarHostState: SnackbarHostState,
    usableDurationMs: Long,
    onBack: () -> Unit,
    onPreviousShot: () -> Unit,
    onNextShot: () -> Unit,
    onToggleReference: () -> Unit,
    onSwitchLens: () -> Unit,
    onSelectZoom: (Float) -> Unit,
    onShutterClick: () -> Unit,
    onDismissRecommendation: () -> Unit,
    onOpenTakePreview: (VideoTake) -> Unit,
    modifier: Modifier = Modifier,
    isExpandedGuideOpen: Boolean = false,
    onExpandMovementGuide: () -> Unit = {},
    isImportingTake: Boolean = false,
    onImportFromGallery: () -> Unit = {}
) {
    val minDurationMs = activeTemplateShot.minSourceDurationMs
    Column(
        modifier = modifier.padding(horizontal = 12.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.SpaceBetween
    ) {
        // === Zone Haute : Barre plateau + Carte d'instruction stable ===
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            TopDirectorBar(
                projectTitle = projectTitle,
                shotIndex = shotIndex,
                totalShots = totalShots,
                isRecording = isRecording,
                canSwitchLens = canSwitchLens,
                onBack = onBack,
                onPreviousShot = onPreviousShot,
                onNextShot = onNextShot,
                onToggleReference = onToggleReference,
                isReferenceVisible = isReferenceVisible,
                onSwitchLens = onSwitchLens
            )

            AnimatedVisibility(visible = isReferenceVisible) {
                ReferenceInstructionPipCard(
                    shotOrderIndex = shotIndex,
                    title = activeTemplateShot.title,
                    shotTypeLabel = activeTemplateShot.shotType.labelFr,
                    instruction = activeTemplateShot.instruction,
                    movement = activeTemplateShot.cameraMovement,
                    framingGuide = activeTemplateShot.framingGuide,
                    accentColor = accentColor,
                    isPausedExternally = isExpandedGuideOpen,
                    onClickExpandGuide = onExpandMovementGuide
                )
            }
        }

        // === Zone Basse : Télémétrie fixe + Optiques Zoom + Panneau de capture ===
        Column(
            verticalArrangement = Arrangement.spacedBy(8.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            SnackbarHost(hostState = snackbarHostState)

            if (lastTakeRecommendation != null &&
                lastTakeRecommendation != ShotRecommendation.GOOD_TAKE &&
                !isRecording
            ) {
                SmartShotRecommendationBanner(
                    recommendation = lastTakeRecommendation,
                    onDismiss = onDismissRecommendation
                )
            }

            Level2TelemetryStrip(telemetry = telemetry)

            // Sélecteur d'optiques / zoom (ex. 0.6x, 1x, 2x, 3.2x, 5x)
            if (!isFrontCamera && zoomPresets.size > 1) {
                Row(
                    modifier = Modifier
                        .testTag("zoom_presets_row")
                        .clip(RoundedCornerShape(20.dp))
                        .background(Color(0xB80A0C10))
                        .border(1.dp, CinemaOutline, RoundedCornerShape(20.dp))
                        .padding(horizontal = 8.dp, vertical = 4.dp),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    zoomPresets.forEach { preset ->
                        val isSelected = abs(currentZoomRatio - preset.zoomRatio) < 0.18f
                        Box(
                            modifier = Modifier
                                .clip(CircleShape)
                                .background(if (isSelected) CinemaGold else Color.Transparent)
                                .clickable { onSelectZoom(preset.zoomRatio) }
                                .padding(horizontal = 10.dp, vertical = 5.dp)
                        ) {
                            Text(
                                text = preset.label,
                                style = MaterialTheme.typography.labelMedium,
                                fontWeight = FontWeight.Bold,
                                color = if (isSelected) Color.Black else Color.White,
                                maxLines = 1,
                                softWrap = false
                            )
                        }
                    }
                }
            }

            // Panneau de contrôle bas translucide
            Column(
                modifier = Modifier
                    .testTag("camera_bottom_controls")
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(22.dp))
                    .background(Color(0xD90E121B))
                    .border(1.dp, CinemaOutline, RoundedCornerShape(22.dp))
                    .padding(14.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                RecordingDurationGuidanceBar(
                    isRecording = isRecording,
                    elapsedMs = elapsedMs,
                    minSourceDurationMs = minDurationMs,
                    usableDurationMs = usableDurationMs,
                    reachedMinDuration = reachedMinDuration
                )

                if (activeProjectShot.takes.isNotEmpty() && !isRecording) {
                    TakesHorizontalStrip(
                        takes = activeProjectShot.takes,
                        selectedTakeId = activeProjectShot.selectedTake?.id,
                        onTapTake = onOpenTakePreview
                    )
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(
                        modifier = Modifier.weight(1f),
                        verticalArrangement = Arrangement.spacedBy(3.dp)
                    ) {
                        Text(
                            text = stringResource(R.string.camera_takes_count, activeProjectShot.takes.size),
                            style = MaterialTheme.typography.labelMedium,
                            color = Color.White.copy(alpha = 0.8f),
                            maxLines = 1,
                            softWrap = false
                        )
                        hardwareTierLabel?.let { label ->
                            Text(
                                text = label,
                                style = MaterialTheme.typography.bodyMedium,
                                color = CinemaGold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        if (!isRecording) {
                            Row(
                                modifier = Modifier
                                    .testTag("camera_import_gallery_button")
                                    .clip(RoundedCornerShape(10.dp))
                                    .background(CinemaSurfaceElevated)
                                    .border(1.dp, CinemaOutline, RoundedCornerShape(10.dp))
                                    .clickable(enabled = !isSaving && !isImportingTake) { onImportFromGallery() }
                                    .padding(horizontal = 8.dp, vertical = 3.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Default.VideoLibrary,
                                    contentDescription = null,
                                    tint = CinemaTeal,
                                    modifier = Modifier.size(13.dp)
                                )
                                Text(
                                    text = stringResource(
                                        if (isImportingTake) R.string.camera_importing_short else R.string.camera_import_gallery_chip
                                    ),
                                    style = MaterialTheme.typography.labelSmall,
                                    color = Color.White,
                                    maxLines = 1,
                                    softWrap = false
                                )
                            }
                        }
                    }

                    RecordShutterButton(
                        isRecording = isRecording,
                        isSaving = isSaving,
                        reachedMinDuration = reachedMinDuration,
                        onClick = onShutterClick
                    )

                    Box(
                        modifier = Modifier.weight(1f),
                        contentAlignment = Alignment.CenterEnd
                    ) {
                        if (!isRecording && shotIndex < totalShots - 1) {
                            Button(
                                onClick = onNextShot,
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = if (activeProjectShot.isCaptured) CinemaTeal else CinemaSurfaceElevated
                                ),
                                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp)
                            ) {
                                Text(
                                    text = stringResource(R.string.camera_action_next),
                                    color = if (activeProjectShot.isCaptured) Color.Black else Color.White,
                                    maxLines = 1,
                                    softWrap = false
                                )
                                Icon(
                                    imageVector = Icons.AutoMirrored.Filled.NavigateNext,
                                    contentDescription = null,
                                    tint = if (activeProjectShot.isCaptured) Color.Black else Color.White,
                                    modifier = Modifier.size(18.dp)
                                )
                            }
                        } else if (!isRecording && activeProjectShot.isCaptured) {
                            Button(
                                onClick = onBack,
                                colors = ButtonDefaults.buttonColors(containerColor = CinemaGold),
                                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp)
                            ) {
                                Text(stringResource(R.string.camera_action_finish), fontWeight = FontWeight.Bold, maxLines = 1, softWrap = false)
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun TopDirectorBar(
    projectTitle: String,
    shotIndex: Int,
    totalShots: Int,
    isRecording: Boolean,
    canSwitchLens: Boolean,
    onBack: () -> Unit,
    onPreviousShot: () -> Unit,
    onNextShot: () -> Unit,
    onToggleReference: () -> Unit,
    isReferenceVisible: Boolean,
    onSwitchLens: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .background(Color(0xCC0A0C10))
            .border(1.dp, CinemaOutline, RoundedCornerShape(16.dp))
            .padding(horizontal = 6.dp, vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        IconButton(onClick = onBack) {
            Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = stringResource(R.string.camera_cd_back_to_studio), tint = Color.White)
        }

        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(2.dp),
            modifier = Modifier.weight(1f)
        ) {
            IconButton(
                onClick = onPreviousShot,
                enabled = !isRecording && shotIndex > 0
            ) {
                Icon(
                    imageVector = Icons.AutoMirrored.Filled.NavigateBefore,
                    contentDescription = stringResource(R.string.camera_cd_previous_shot),
                    tint = if (!isRecording && shotIndex > 0) Color.White else Color.White.copy(alpha = 0.3f)
                )
            }
            Column(
                modifier = Modifier.weight(1f),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Text(
                    text = stringResource(R.string.camera_shot_counter, shotIndex + 1, totalShots),
                    style = MaterialTheme.typography.labelMedium,
                    color = CinemaGold,
                    fontWeight = FontWeight.Bold
                )
                Text(
                    text = projectTitle,
                    style = MaterialTheme.typography.bodyMedium,
                    color = Color.White,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            IconButton(
                onClick = onNextShot,
                enabled = !isRecording && shotIndex < totalShots - 1
            ) {
                Icon(
                    imageVector = Icons.AutoMirrored.Filled.NavigateNext,
                    contentDescription = stringResource(R.string.camera_cd_next_shot),
                    tint = if (!isRecording && shotIndex < totalShots - 1) Color.White else Color.White.copy(alpha = 0.3f)
                )
            }
        }

        Row(verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = onToggleReference) {
                Icon(
                    imageVector = if (isReferenceVisible) Icons.Default.Visibility else Icons.Default.VisibilityOff,
                    contentDescription = stringResource(R.string.camera_cd_toggle_guide),
                    tint = CinemaTeal
                )
            }
            if (canSwitchLens) {
                IconButton(
                    enabled = !isRecording,
                    onClick = onSwitchLens
                ) {
                    Icon(
                        imageVector = Icons.Default.Cameraswitch,
                        contentDescription = stringResource(R.string.camera_cd_switch_lens),
                        tint = Color.White
                    )
                }
            }
        }
    }
}

@Composable
private fun Level2TelemetryStrip(telemetry: LiveAssistanceTelemetry) {
    val bannerColor = if (telemetry.isWarning) Color(0xCC5A1E1E) else Color(0xBF102825)
    val accent = if (telemetry.isWarning) Color(0xFFFF8A80) else CinemaTeal
    val coachingText = telemetry.coachingMessageFr.ifBlank {
        stringResource(R.string.camera_coaching_ready)
    }

    Column(
        modifier = Modifier
            .testTag("level2_telemetry_strip")
            .fillMaxWidth()
            .height(68.dp)
            .clip(RoundedCornerShape(14.dp))
            .background(bannerColor)
            .border(1.dp, accent.copy(alpha = 0.5f), RoundedCornerShape(14.dp))
            .padding(horizontal = 12.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.SpaceBetween
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Row(
                modifier = Modifier
                    .weight(1f)
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                CinemaBadge(
                    text = telemetry.stabilityState.labelFr,
                    containerColor = Color(0x66000000),
                    contentColor = Color.White
                )
                CinemaBadge(
                    text = telemetry.exposureState.labelFr,
                    containerColor = Color(0x66000000),
                    contentColor = Color.White
                )
                CinemaBadge(
                    text = telemetry.sharpnessState.labelFr,
                    containerColor = Color(0x66000000),
                    contentColor = Color.White
                )
                if (telemetry.subjectDetected) {
                    val subjectColor = if (telemetry.subjectPresenceState == SubjectPresenceState.OFF_FRAME) {
                        CinemaGold
                    } else {
                        CinemaTeal
                    }
                    CinemaBadge(
                        text = telemetry.subjectKindFr ?: stringResource(R.string.camera_subject_default),
                        containerColor = subjectColor.copy(alpha = 0.25f),
                        contentColor = subjectColor
                    )
                }
            }
            Spacer(Modifier.width(8.dp))
            Text(
                text = stringResource(R.string.camera_score_percent, telemetry.liveQualityScore.toInt().coerceIn(0, 100)),
                style = MaterialTheme.typography.labelMedium,
                color = accent,
                fontWeight = FontWeight.Bold,
                textAlign = TextAlign.End,
                maxLines = 1,
                softWrap = false,
                modifier = Modifier.width(38.dp)
            )
        }
        Text(
            text = coachingText,
            style = MaterialTheme.typography.bodyMedium,
            color = Color.White,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.fillMaxWidth()
        )
    }
}

@Composable
private fun ReferenceInstructionPipCard(
    shotOrderIndex: Int,
    title: String,
    shotTypeLabel: String,
    instruction: String,
    movement: com.shortfilm.domain.model.CameraMovement,
    framingGuide: FramingGuide,
    accentColor: Color,
    isPausedExternally: Boolean = false,
    onClickExpandGuide: (() -> Unit)? = null
) {
    Row(
        modifier = Modifier
            .testTag("reference_instruction_card")
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .background(Color(0xCC0D111A))
            .border(1.dp, CinemaOutline, RoundedCornerShape(16.dp))
            .padding(10.dp),
        horizontalArrangement = Arrangement.spacedBy(10.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        MovementVideoGuidePlayer(
            movement = movement,
            framingGuide = framingGuide,
            accentColor = accentColor,
            isPausedExternally = isPausedExternally,
            showFramingOverlay = true,
            onClickExpand = onClickExpandGuide,
            modifier = Modifier.size(width = 76.dp, height = 76.dp)
        )
        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(3.dp)
        ) {
            Text(
                text = stringResource(
                    R.string.camera_shot_heading_short,
                    shotOrderIndex + 1,
                    title,
                    shotTypeLabel
                ),
                style = MaterialTheme.typography.titleMedium,
                color = Color.White,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                text = movement.labelFr,
                style = MaterialTheme.typography.labelMedium,
                color = accentColor
            )
            Text(
                text = instruction,
                style = MaterialTheme.typography.bodyMedium,
                color = Color.White.copy(alpha = 0.85f),
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
private fun RecordingDurationGuidanceBar(
    isRecording: Boolean,
    elapsedMs: Long,
    minSourceDurationMs: Long,
    usableDurationMs: Long,
    reachedMinDuration: Boolean
) {
    val progress = if (minSourceDurationMs > 0L) {
        (elapsedMs.toFloat() / minSourceDurationMs.toFloat()).coerceIn(0f, 1f)
    } else 0f

    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = if (isRecording) {
                    if (reachedMinDuration) {
                        stringResource(R.string.camera_rec_valid_take, DurationFormatters.formatMillisAsSeconds(elapsedMs))
                    } else {
                        stringResource(
                            R.string.camera_rec_timer,
                            DurationFormatters.formatMillisAsSeconds(elapsedMs),
                            DurationFormatters.formatMillisAsSeconds(minSourceDurationMs)
                        )
                    }
                } else {
                    stringResource(
                        R.string.camera_rec_target_hint,
                        DurationFormatters.formatMillisAsSeconds(minSourceDurationMs),
                        DurationFormatters.formatMillisAsSeconds(usableDurationMs)
                    )
                },
                style = MaterialTheme.typography.labelMedium,
                color = when {
                    isRecording && reachedMinDuration -> CinemaSuccess
                    isRecording -> CinemaGold
                    else -> Color.White.copy(alpha = 0.85f)
                },
                fontWeight = FontWeight.SemiBold
            )
        }
        if (isRecording) {
            LinearProgressIndicator(
                progress = { progress },
                modifier = Modifier
                    .fillMaxWidth()
                    .height(7.dp)
                    .clip(RoundedCornerShape(4.dp)),
                color = if (reachedMinDuration) CinemaSuccess else CinemaGold,
                trackColor = Color.White.copy(alpha = 0.18f)
            )
        }
    }
}

@Composable
private fun TakesHorizontalStrip(
    takes: List<VideoTake>,
    selectedTakeId: String?,
    onTapTake: (VideoTake) -> Unit
) {
    LazyRow(
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        modifier = Modifier.fillMaxWidth()
    ) {
        items(takes, key = { it.id }) { take ->
            val selected = take.id == selectedTakeId
            val bitmap by produceState<ImageBitmap?>(initialValue = null, take.thumbnailUri) {
                value = withContext(Dispatchers.IO) {
                    take.thumbnailUri?.let { path ->
                        runCatching { BitmapFactory.decodeFile(path)?.asImageBitmap() }.getOrNull()
                    }
                }
            }
            Box(
                modifier = Modifier
                    .size(width = 88.dp, height = 62.dp)
                    .clip(RoundedCornerShape(10.dp))
                    .background(CinemaSurface)
                    .border(
                        width = if (selected) 2.dp else 1.dp,
                        color = if (selected) CinemaGold else CinemaOutline,
                        shape = RoundedCornerShape(10.dp)
                    )
                    .clickable { onTapTake(take) }
            ) {
                bitmap?.let { bmp ->
                    Image(
                        bitmap = bmp,
                        contentDescription = stringResource(R.string.camera_take_badge_cd, take.takeNumber),
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxSize()
                    )
                }
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(Color(0x66000000))
                )
                Icon(
                    imageVector = Icons.Default.PlayCircleOutline,
                    contentDescription = null,
                    tint = Color.White.copy(alpha = 0.9f),
                    modifier = Modifier
                        .size(22.dp)
                        .align(Alignment.Center)
                )
                Text(
                    text = stringResource(
                        R.string.camera_take_pill_label,
                        take.takeNumber,
                        DurationFormatters.formatMillisAsSeconds(take.durationMs)
                    ),
                    style = MaterialTheme.typography.labelMedium,
                    color = Color.White,
                    modifier = Modifier
                        .align(Alignment.BottomStart)
                        .padding(4.dp)
                )
                if (selected) {
                    Icon(
                        imageVector = Icons.Default.CheckCircle,
                        contentDescription = stringResource(R.string.camera_take_selected_cd),
                        tint = CinemaGold,
                        modifier = Modifier
                            .size(16.dp)
                            .align(Alignment.TopEnd)
                            .padding(2.dp)
                    )
                }
            }
        }
    }
}

@Composable
private fun RecordShutterButton(
    isRecording: Boolean,
    isSaving: Boolean,
    reachedMinDuration: Boolean,
    onClick: () -> Unit
) {
    val ringColor = if (isRecording && reachedMinDuration) CinemaSuccess else Color.White
    Box(
        modifier = Modifier
            .size(74.dp)
            .clip(CircleShape)
            .border(4.dp, ringColor, CircleShape)
            .clickable(enabled = !isSaving, onClick = onClick),
        contentAlignment = Alignment.Center
    ) {
        Box(
            modifier = Modifier
                .size(if (isRecording) 30.dp else 56.dp)
                .clip(if (isRecording) RoundedCornerShape(8.dp) else CircleShape)
                .background(CinemaCrimson)
        )
    }
}

@Composable
private fun SmartShotRecommendationBanner(
    recommendation: ShotRecommendation,
    onDismiss: () -> Unit
) {
    val isNeutralInfo = recommendation == ShotRecommendation.INSUFFICIENT_DATA
    val accentColor = if (isNeutralInfo) CinemaTeal else CinemaGold
    val bgColor = if (isNeutralInfo) Color(0xE6102A2E) else Color(0xE63D2508)
    val prefix = if (isNeutralInfo) {
        stringResource(R.string.camera_recommendation_limited)
    } else {
        stringResource(R.string.camera_recommendation_assistant, recommendation.labelFr)
    }

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .background(bgColor)
            .border(1.dp, accentColor, RoundedCornerShape(14.dp))
            .padding(horizontal = 12.dp, vertical = 10.dp),
        horizontalArrangement = Arrangement.spacedBy(10.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(
                text = prefix,
                style = MaterialTheme.typography.labelLarge,
                color = accentColor,
                fontWeight = FontWeight.Bold
            )
            Text(
                text = recommendation.adviceFr,
                style = MaterialTheme.typography.bodySmall,
                color = Color.White
            )
        }
        Button(
            onClick = onDismiss,
            colors = ButtonDefaults.buttonColors(containerColor = accentColor),
            contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp)
        ) {
            Text(stringResource(R.string.camera_recommendation_ok), color = Color.Black, style = MaterialTheme.typography.labelMedium)
        }
    }
}

@Composable
private fun ViewfinderFramingOverlay(
    aspectRatio: AspectRatio,
    framingGuide: FramingGuide,
    focusTapPoint: Offset?,
    subjectBox: NormalizedBoundingBox?,
    subjectPresence: SubjectPresenceState,
    accentColor: Color,
    modifier: Modifier = Modifier
) {
    Canvas(modifier = modifier) {
        val screenW = size.width
        val screenH = size.height
        val targetRatio = aspectRatio.ratioValue
        val screenRatio = screenW / screenH.coerceAtLeast(1f)

        val frameLeft: Float
        val frameTop: Float
        val frameW: Float
        val frameH: Float

        if (targetRatio > screenRatio) {
            // Plus large que l'écran (ex. 16:9 ou 1:1 en portrait) -> barres letterbox haut/bas
            frameW = screenW
            frameH = screenW / targetRatio
            frameLeft = 0f
            frameTop = (screenH - frameH) / 2f
            val matteColor = Color(0xA6000000)
            drawRect(matteColor, Offset(0f, 0f), Size(screenW, frameTop))
            drawRect(matteColor, Offset(0f, frameTop + frameH), Size(screenW, screenH - frameTop - frameH))
        } else {
            frameH = screenH
            frameW = screenH * targetRatio
            frameTop = 0f
            frameLeft = (screenW - frameW) / 2f
            if (frameLeft > 2f) {
                val matteColor = Color(0xA6000000)
                drawRect(matteColor, Offset(0f, 0f), Size(frameLeft, screenH))
                drawRect(matteColor, Offset(frameLeft + frameW, 0f), Size(frameLeft, screenH))
            }
        }

        // Contour discret de la zone utile
        drawRect(
            color = Color.White.copy(alpha = 0.28f),
            topLeft = Offset(frameLeft, frameTop),
            size = Size(frameW, frameH),
            style = Stroke(width = 1.5f)
        )

        val guideColor = Color.White.copy(alpha = 0.25f)
        val dashed = PathEffect.dashPathEffect(floatArrayOf(14f, 14f), 0f)

        when (framingGuide) {
            FramingGuide.RULE_OF_THIRDS -> {
                val w3 = frameW / 3f
                val h3 = frameH / 3f
                drawLine(guideColor, Offset(frameLeft + w3, frameTop), Offset(frameLeft + w3, frameTop + frameH), 1.4f)
                drawLine(guideColor, Offset(frameLeft + 2 * w3, frameTop), Offset(frameLeft + 2 * w3, frameTop + frameH), 1.4f)
                drawLine(guideColor, Offset(frameLeft, frameTop + h3), Offset(frameLeft + frameW, frameTop + h3), 1.4f)
                drawLine(guideColor, Offset(frameLeft, frameTop + 2 * h3), Offset(frameLeft + frameW, frameTop + 2 * h3), 1.4f)
            }
            FramingGuide.CENTER_SUBJECT -> {
                drawCircle(
                    color = accentColor.copy(alpha = 0.45f),
                    radius = minOf(frameW, frameH) * 0.24f,
                    center = Offset(frameLeft + frameW / 2f, frameTop + frameH / 2f),
                    style = Stroke(width = 2f, pathEffect = dashed)
                )
            }
            FramingGuide.HORIZON_LEVEL -> {
                val y = frameTop + frameH * 0.45f
                drawLine(
                    color = CinemaTeal.copy(alpha = 0.55f),
                    start = Offset(frameLeft + frameW * 0.06f, y),
                    end = Offset(frameLeft + frameW * 0.94f, y),
                    strokeWidth = 2.4f,
                    pathEffect = dashed
                )
            }
            FramingGuide.CLOSE_DETAIL -> {
                val mx = frameW * 0.20f
                val my = frameH * 0.22f
                drawRoundRect(
                    color = accentColor.copy(alpha = 0.5f),
                    topLeft = Offset(frameLeft + mx, frameTop + my),
                    size = Size(frameW - 2 * mx, frameH - 2 * my),
                    cornerRadius = CornerRadius(24f, 24f),
                    style = Stroke(width = 2.2f, pathEffect = dashed)
                )
            }
            FramingGuide.LEADING_LINES -> {
                val vanish = Offset(frameLeft + frameW * 0.5f, frameTop + frameH * 0.40f)
                drawLine(guideColor, Offset(frameLeft, frameTop + frameH), vanish, 1.8f, pathEffect = dashed)
                drawLine(guideColor, Offset(frameLeft + frameW, frameTop + frameH), vanish, 1.8f, pathEffect = dashed)
            }
        }

        subjectBox?.let { box ->
            val boxColor = if (subjectPresence == SubjectPresenceState.OFF_FRAME) {
                CinemaGold
            } else {
                CinemaTeal
            }
            val bLeft = box.left * screenW
            val bTop = box.top * screenH
            val bW = (box.right - box.left) * screenW
            val bH = (box.bottom - box.top) * screenH
            drawRoundRect(
                color = boxColor.copy(alpha = 0.8f),
                topLeft = Offset(bLeft, bTop),
                size = Size(bW, bH),
                cornerRadius = CornerRadius(14f, 14f),
                style = Stroke(width = 3f)
            )
        }

        focusTapPoint?.let { pt ->
            drawCircle(
                color = CinemaGold,
                radius = 44f,
                center = pt,
                style = Stroke(width = 3f)
            )
        }
    }
}
