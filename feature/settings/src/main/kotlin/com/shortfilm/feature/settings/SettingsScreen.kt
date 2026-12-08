package com.shortfilm.feature.settings

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.shortfilm.core.designsystem.component.CinemaBadge
import com.shortfilm.core.designsystem.component.RenderProfileSelector
import com.shortfilm.core.designsystem.theme.CinemaGold
import com.shortfilm.core.designsystem.theme.CinemaOutline
import com.shortfilm.core.designsystem.theme.CinemaSurface
import com.shortfilm.core.designsystem.theme.CinemaTeal
import com.shortfilm.domain.model.AspectRatio
import com.shortfilm.domain.model.DeviceCapabilities
import com.shortfilm.domain.model.ExperienceMode
import com.shortfilm.domain.model.TemplatePackInfo
import com.shortfilm.domain.model.UserSettings

@Composable
fun SettingsRoute(
    onReplayOnboarding: () -> Unit = {},
    viewModel: SettingsViewModel = hiltViewModel()
) {
    val settings by viewModel.settings.collectAsStateWithLifecycle()
    val capabilities by viewModel.capabilities.collectAsStateWithLifecycle()
    val packs by viewModel.packs.collectAsStateWithLifecycle()
    val cacheMessage by viewModel.cacheCleanupMessage.collectAsStateWithLifecycle()
    SettingsScreen(
        settings = settings,
        capabilities = capabilities,
        packs = packs,
        cacheCleanupMessage = cacheMessage,
        onSelectMode = viewModel::setExperienceMode,
        onSelectProfile = viewModel::setRenderProfile,
        onSelectRatio = viewModel::setAspectRatio,
        onToggleKeepTakes = viewModel::setKeepUnusedTakes,
        onClearCache = viewModel::clearTemporaryCache,
        onDownloadPack = viewModel::downloadPack,
        onReplayOnboarding = onReplayOnboarding
    )
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun SettingsScreen(
    settings: UserSettings,
    capabilities: DeviceCapabilities?,
    packs: List<TemplatePackInfo>,
    cacheCleanupMessage: String?,
    onSelectMode: (ExperienceMode) -> Unit,
    onSelectProfile: (com.shortfilm.domain.model.RenderProfile) -> Unit,
    onSelectRatio: (AspectRatio) -> Unit,
    onToggleKeepTakes: (Boolean) -> Unit,
    onClearCache: () -> Unit,
    onDownloadPack: (String) -> Unit,
    onReplayOnboarding: () -> Unit = {}
) {
    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        item {
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(stringResource(R.string.settings_title), style = MaterialTheme.typography.headlineMedium)
                Text(
                    text = stringResource(R.string.settings_subtitle),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }

        capabilities?.let { caps ->
            item {
                SettingsCard(title = stringResource(R.string.settings_hardware_title, caps.deviceModel)) {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        CinemaBadge(
                            text = stringResource(R.string.settings_profile_tier, caps.tier.labelFr),
                            containerColor = CinemaGold.copy(alpha = 0.22f),
                            contentColor = CinemaGold
                        )
                        CinemaBadge(
                            text = stringResource(R.string.settings_free_storage_gb, caps.availableStorageMb / 1024),
                            containerColor = CinemaTeal.copy(alpha = 0.18f),
                            contentColor = CinemaTeal
                        )
                    }
                    Text(
                        text = caps.tier.captureSpecFr,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        CinemaBadge(stringResource(if (caps.supports4K) R.string.settings_4k_yes else R.string.settings_4k_no))
                        val fpsLabel = stringResource(
                            when {
                                caps.supports4K60Fps -> R.string.settings_fps_4k60
                                caps.supports1080p60Fps -> R.string.settings_fps_1080p60
                                caps.supports60Fps -> R.string.settings_fps_yes
                                else -> R.string.settings_fps_fallback
                            }
                        )
                        CinemaBadge(fpsLabel)
                        CinemaBadge(
                            stringResource(if (caps.supportsVideoStabilization) R.string.settings_stab_hw else R.string.settings_stab_sw)
                        )
                        CinemaBadge(
                            stringResource(R.string.settings_zoom_presets, caps.zoomPresets.joinToString("/") { it.label })
                        )
                    }
                }
            }
        }

        item {
            SettingsCard(title = stringResource(R.string.settings_experience_mode_title)) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    ExperienceMode.entries.forEach { mode ->
                        FilterChip(
                            selected = settings.defaultExperienceMode == mode,
                            onClick = { onSelectMode(mode) },
                            label = { Text(mode.labelFr) }
                        )
                    }
                }
                Text(
                    text = settings.defaultExperienceMode.descriptionFr,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }

        item {
            SettingsCard(title = stringResource(R.string.settings_render_profile_title)) {
                RenderProfileSelector(
                    selectedProfile = settings.preferredRenderProfile,
                    onProfileSelected = onSelectProfile
                )
                Text(
                    text = settings.preferredRenderProfile.descriptionFr,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }

        item {
            SettingsCard(title = stringResource(R.string.settings_aspect_ratio_title)) {
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    AspectRatio.entries.forEach { ratio ->
                        FilterChip(
                            selected = settings.preferredAspectRatio == ratio,
                            onClick = { onSelectRatio(ratio) },
                            label = { Text(ratio.labelFr, maxLines = 1, softWrap = false) }
                        )
                    }
                }
            }
        }

        item {
            SettingsCard(title = stringResource(R.string.settings_storage_title)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = stringResource(R.string.settings_keep_takes_title),
                            style = MaterialTheme.typography.titleMedium
                        )
                        Text(
                            text = stringResource(R.string.settings_keep_takes_subtitle),
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Switch(
                        checked = settings.keepUnusedTakes,
                        onCheckedChange = onToggleKeepTakes
                    )
                }
                OutlinedButton(
                    onClick = onClearCache,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(stringResource(R.string.settings_clear_cache_button))
                }
                if (cacheCleanupMessage != null) {
                    Text(
                        text = cacheCleanupMessage,
                        style = MaterialTheme.typography.bodySmall,
                        color = CinemaTeal
                    )
                }
            }
        }

        if (packs.isNotEmpty()) {
            item {
                val installedCount = packs.count { it.isInstalled }
                SettingsCard(title = stringResource(R.string.settings_packs_title, installedCount, packs.size)) {
                    packs.forEach { pack ->
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(pack.title, style = MaterialTheme.typography.bodyLarge)
                                Text(
                                    text = stringResource(if (pack.isInstalled) R.string.settings_pack_installed else R.string.settings_pack_ready),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            OutlinedButton(
                                onClick = { onDownloadPack(pack.id) },
                                enabled = !pack.isInstalled && !pack.isDownloading
                            ) {
                                Text(
                                    stringResource(
                                        when {
                                            pack.isInstalled -> R.string.settings_pack_status_ok
                                            pack.isDownloading -> R.string.settings_pack_status_sync
                                            else -> R.string.settings_pack_action_install
                                        }
                                    )
                                )
                            }
                        }
                    }
                }
            }
        }

        item {
            val context = LocalContext.current
            val versionName = remember(context) {
                runCatching {
                    context.packageManager.getPackageInfo(context.packageName, 0).versionName
                }.getOrNull() ?: "1.0.0-rc1"
            }
            SettingsCard(title = stringResource(R.string.settings_privacy_title)) {
                Text(
                    text = stringResource(R.string.settings_privacy_summary, versionName),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                OutlinedButton(
                    onClick = onReplayOnboarding,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("settings_replay_onboarding_button")
                ) {
                    Text(stringResource(R.string.settings_replay_onboarding_button))
                }
            }
        }
    }
}

@Composable
private fun SettingsCard(
    title: String,
    content: @Composable () -> Unit
) {
    Card(
        colors = CardDefaults.cardColors(containerColor = CinemaSurface),
        shape = RoundedCornerShape(18.dp),
        modifier = Modifier
            .fillMaxWidth()
            .border(1.dp, CinemaOutline, RoundedCornerShape(18.dp))
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Text(title, style = MaterialTheme.typography.titleMedium)
            content()
        }
    }
}
