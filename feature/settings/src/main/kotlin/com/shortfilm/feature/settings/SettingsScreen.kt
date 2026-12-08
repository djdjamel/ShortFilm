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
                Text("Profil & Préférences", style = MaterialTheme.typography.headlineMedium)
                Text(
                    text = "Paramètres par défaut et capacités caméra détectées sur cet appareil.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }

        capabilities?.let { caps ->
            item {
                SettingsCard(title = "Diagnostic Matériel · ${caps.deviceModel}") {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        CinemaBadge(
                            text = "Profil ${caps.tier.labelFr}",
                            containerColor = CinemaGold.copy(alpha = 0.22f),
                            contentColor = CinemaGold
                        )
                        CinemaBadge(
                            text = "${caps.availableStorageMb / 1024} Go libres",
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
                        CinemaBadge(if (caps.supports4K) "4K UHD : Oui" else "4K UHD : Non")
                        val fpsLabel = when {
                            caps.supports4K60Fps -> "60 fps : 1080p & 4K vérifié"
                            caps.supports1080p60Fps -> "60 fps : 1080p vérifié"
                            caps.supports60Fps -> "60 fps : Oui"
                            else -> "60 fps : Fallback 30 fps"
                        }
                        CinemaBadge(fpsLabel)
                        CinemaBadge(if (caps.supportsVideoStabilization) "Stabilisation : Active" else "Stabilisation : Logicielle")
                        CinemaBadge("Zoom : ${caps.zoomPresets.joinToString("/") { it.label }}")
                    }
                }
            }
        }

        item {
            SettingsCard(title = "Mode d'expérience par défaut") {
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
            SettingsCard(title = "Profil de rendu privilégié") {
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
            SettingsCard(title = "Format de cadrage par défaut") {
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
            SettingsCard(title = "Stockage local & Prises multiples") {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "Conserver toutes les prises (Takes)",
                            style = MaterialTheme.typography.titleMedium
                        )
                        Text(
                            text = "Permet de comparer et remplacer un plan après le tournage.",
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
                    Text("Nettoyer le cache et les rendus temporaires")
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
                SettingsCard(title = "Packs téléchargeables ($installedCount/${packs.size} installés)") {
                    packs.forEach { pack ->
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(pack.title, style = MaterialTheme.typography.bodyLarge)
                                Text(
                                    text = if (pack.isInstalled) "Installé localement" else "Prêt au téléchargement",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            OutlinedButton(
                                onClick = { onDownloadPack(pack.id) },
                                enabled = !pack.isInstalled && !pack.isDownloading
                            ) {
                                Text(if (pack.isInstalled) "OK" else if (pack.isDownloading) "Sync..." else "Installer")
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
            SettingsCard(title = "Guide de démarrage & Confidentialité") {
                Text(
                    text = "Version $versionName · Traitement 100 % local : vos prises vidéo, montages et exports restent sur votre appareil et ne sont envoyés vers aucun serveur.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                OutlinedButton(
                    onClick = onReplayOnboarding,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("settings_replay_onboarding_button")
                ) {
                    Text("Revoir le guide de démarrage")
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
