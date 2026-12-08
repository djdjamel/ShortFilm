package com.shortfilm.feature.home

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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.MovieCreation
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Videocam
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.shortfilm.core.common.DurationFormatters
import com.shortfilm.core.designsystem.component.CameraMovementGuideCanvas
import com.shortfilm.core.designsystem.component.CinemaBadge
import com.shortfilm.core.designsystem.component.DifficultyBadge
import com.shortfilm.core.designsystem.theme.CinemaCrimson
import com.shortfilm.core.designsystem.theme.CinemaGold
import com.shortfilm.core.designsystem.theme.CinemaOutline
import com.shortfilm.core.designsystem.theme.CinemaSurface
import com.shortfilm.core.designsystem.theme.CinemaSurfaceElevated
import com.shortfilm.core.designsystem.theme.CinemaSurfaceVariant
import com.shortfilm.core.designsystem.theme.CinemaTeal
import com.shortfilm.core.designsystem.theme.ShortFilmTheme
import com.shortfilm.core.designsystem.theme.parseHexColorOrDefault
import com.shortfilm.domain.model.FilmProject
import com.shortfilm.domain.model.FilmTemplate
import com.shortfilm.domain.model.RenderProfile
import com.shortfilm.domain.model.TemplateCategory

@Composable
fun HomeRoute(
    onExploreTemplates: (TemplateCategory?) -> Unit,
    onOpenTemplate: (String) -> Unit,
    onOpenProject: (String) -> Unit,
    viewModel: HomeViewModel = hiltViewModel()
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    HomeScreen(
        state = state,
        onExploreTemplates = onExploreTemplates,
        onOpenTemplate = onOpenTemplate,
        onOpenProject = onOpenProject,
        onDeleteProject = viewModel::deleteProject
    )
}

@Composable
fun HomeScreen(
    state: HomeUiState,
    onExploreTemplates: (TemplateCategory?) -> Unit,
    onOpenTemplate: (String) -> Unit,
    onOpenProject: (String) -> Unit,
    onDeleteProject: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    var projectPendingDelete by remember { mutableStateOf<FilmProject?>(null) }

    projectPendingDelete?.let { target ->
        AlertDialog(
            onDismissRequest = { projectPendingDelete = null },
            title = { Text(stringResource(R.string.home_delete_project_title)) },
            text = {
                Text(stringResource(R.string.home_delete_project_message, target.title))
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        onDeleteProject(target.id)
                        projectPendingDelete = null
                    }
                ) {
                    Text(stringResource(R.string.home_action_delete), color = CinemaCrimson)
                }
            },
            dismissButton = {
                TextButton(onClick = { projectPendingDelete = null }) {
                    Text(stringResource(R.string.home_action_cancel))
                }
            }
        )
    }
    LazyColumn(
        modifier = modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background),
        contentPadding = PaddingValues(bottom = 28.dp),
        verticalArrangement = Arrangement.spacedBy(22.dp)
    ) {
        item {
            HeroBanner(
                onStartNewFilm = {
                    val firstId = state.featuredTemplates.firstOrNull()?.id
                    if (firstId != null) onOpenTemplate(firstId) else onExploreTemplates(null)
                },
                onExploreAll = { onExploreTemplates(null) }
            )
        }

        state.recentProject?.let { project ->
            item {
                ResumeProjectCard(
                    project = project,
                    onResume = { onOpenProject(project.id) },
                    onRequestDelete = { projectPendingDelete = project },
                    modifier = Modifier.padding(horizontal = 16.dp)
                )
            }
        }

        item {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text(
                    text = stringResource(R.string.home_explore_by_category),
                    style = MaterialTheme.typography.titleLarge,
                    modifier = Modifier.padding(horizontal = 16.dp)
                )
                LazyRow(
                    contentPadding = PaddingValues(horizontal = 16.dp),
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    items(TemplateCategory.entries) { category ->
                        CategoryCard(
                            category = category,
                            onClick = { onExploreTemplates(category) }
                        )
                    }
                }
            }
        }

        item {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column {
                    Text(
                        text = stringResource(R.string.home_featured_stories_title),
                        style = MaterialTheme.typography.titleLarge
                    )
                    Text(
                        text = stringResource(R.string.home_featured_stories_subtitle),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }

        items(state.featuredTemplates, key = { it.id }) { template ->
            FeaturedTemplateCard(
                template = template,
                preferredProfile = state.preferredProfile,
                onClick = { onOpenTemplate(template.id) },
                modifier = Modifier.padding(horizontal = 16.dp)
            )
        }
    }
}

@Composable
private fun HeroBanner(
    onStartNewFilm: () -> Unit,
    onExploreAll: () -> Unit
) {
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .padding(fromTop = 16.dp, horizontal = 16.dp)
            .clip(RoundedCornerShape(22.dp))
            .background(
                Brush.linearGradient(
                    colors = listOf(
                        Color(0xFF1F2638),
                        Color(0xFF151A26),
                        Color(0xFF2B2112)
                    )
                )
            )
            .border(1.dp, CinemaOutline, RoundedCornerShape(22.dp))
            .padding(22.dp)
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Icon(
                    imageVector = Icons.Default.MovieCreation,
                    contentDescription = null,
                    tint = CinemaGold,
                    modifier = Modifier.size(18.dp)
                )
                Text(
                    text = stringResource(R.string.home_hero_eyebrow),
                    style = MaterialTheme.typography.labelMedium,
                    color = CinemaGold
                )
            }
            Text(
                text = stringResource(R.string.home_hero_title),
                style = MaterialTheme.typography.headlineMedium
            )
            Text(
                text = stringResource(R.string.home_hero_subtitle),
                style = MaterialTheme.typography.bodyLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Spacer(modifier = Modifier.height(4.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Button(
                    onClick = onStartNewFilm,
                    colors = ButtonDefaults.buttonColors(containerColor = CinemaGold),
                    contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp)
                ) {
                    Icon(
                        imageVector = Icons.Default.Videocam,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = stringResource(R.string.home_hero_start_film),
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        softWrap = false
                    )
                }
                OutlinedButton(
                    onClick = onExploreAll,
                    contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp)
                ) {
                    Text(
                        text = stringResource(R.string.home_hero_catalog),
                        maxLines = 1,
                        softWrap = false
                    )
                }
            }
        }
    }
}

private fun Modifier.padding(fromTop: androidx.compose.ui.unit.Dp, horizontal: androidx.compose.ui.unit.Dp): Modifier =
    this.padding(top = fromTop, start = horizontal, end = horizontal)

@Composable
private fun ResumeProjectCard(
    project: FilmProject,
    onResume: () -> Unit,
    onRequestDelete: () -> Unit,
    modifier: Modifier = Modifier
) {
    Card(
        modifier = modifier
            .fillMaxWidth()
            .clickable(onClick = onResume),
        colors = CardDefaults.cardColors(containerColor = CinemaSurfaceElevated),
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
                CinemaBadge(
                    text = stringResource(R.string.home_project_in_progress_badge, project.status.labelFr.uppercase()),
                    containerColor = CinemaTeal.copy(alpha = 0.2f),
                    contentColor = CinemaTeal
                )
                Text(
                    text = stringResource(R.string.home_shots_fraction, project.completedShotsCount, project.totalShotsCount),
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            Text(
                text = project.title,
                style = MaterialTheme.typography.titleLarge
            )
            Text(
                text = stringResource(
                    R.string.home_project_mode_render,
                    project.experienceMode.labelFr,
                    project.renderProfile.labelFr,
                    project.aspectRatio.code
                ),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            LinearProgressIndicator(
                progress = { project.progressFraction.coerceIn(0f, 1f) },
                modifier = Modifier
                    .fillMaxWidth()
                    .height(6.dp)
                    .clip(RoundedCornerShape(3.dp)),
                color = CinemaGold,
                trackColor = CinemaSurface
            )
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp, Alignment.End),
                verticalAlignment = Alignment.CenterVertically
            ) {
                OutlinedButton(
                    onClick = onRequestDelete,
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp)
                ) {
                    Icon(
                        imageVector = Icons.Default.DeleteOutline,
                        contentDescription = stringResource(R.string.home_cd_delete_project),
                        tint = CinemaCrimson,
                        modifier = Modifier.size(16.dp)
                    )
                    Spacer(Modifier.width(4.dp))
                    Text(
                        text = stringResource(R.string.home_action_delete),
                        color = CinemaCrimson,
                        maxLines = 1,
                        softWrap = false
                    )
                }
                Button(
                    onClick = onResume,
                    contentPadding = PaddingValues(horizontal = 14.dp, vertical = 8.dp)
                ) {
                    Icon(Icons.Default.PlayArrow, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(4.dp))
                    Text(
                        text = stringResource(R.string.home_action_resume),
                        maxLines = 1,
                        softWrap = false
                    )
                }
            }
        }
    }
}

@Composable
private fun CategoryCard(
    category: TemplateCategory,
    onClick: () -> Unit
) {
    Column(
        modifier = Modifier
            .width(164.dp)
            .height(122.dp)
            .clip(RoundedCornerShape(16.dp))
            .background(CinemaSurface)
            .border(1.dp, CinemaOutline, RoundedCornerShape(16.dp))
            .clickable(onClick = onClick)
            .padding(14.dp),
        verticalArrangement = Arrangement.SpaceBetween
    ) {
        Icon(
            imageVector = Icons.Default.AutoAwesome,
            contentDescription = null,
            tint = CinemaGold,
            modifier = Modifier.size(20.dp)
        )
        Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(
                text = category.labelFr,
                style = MaterialTheme.typography.titleMedium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                text = category.subtitleFr,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
private fun FeaturedTemplateCard(
    template: FilmTemplate,
    preferredProfile: RenderProfile,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val accent = parseHexColorOrDefault(template.accentHex)
    val firstShot = template.allShots.firstOrNull()
    val durationSec = template.durationSecondsFor(preferredProfile)

    Card(
        modifier = modifier
            .fillMaxWidth()
            .border(1.dp, CinemaOutline, RoundedCornerShape(18.dp))
            .clickable(onClick = onClick),
        colors = CardDefaults.cardColors(containerColor = CinemaSurface),
        shape = RoundedCornerShape(18.dp)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(14.dp),
            horizontalArrangement = Arrangement.spacedBy(14.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            if (firstShot != null) {
                CameraMovementGuideCanvas(
                    movement = firstShot.cameraMovement,
                    framingGuide = firstShot.framingGuide,
                    accentColor = accent,
                    showLabelOverlay = false,
                    modifier = Modifier.size(width = 104.dp, height = 116.dp)
                )
            }
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Row(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    CinemaBadge(
                        text = template.category.labelFr,
                        containerColor = accent.copy(alpha = 0.18f),
                        contentColor = accent
                    )
                    DifficultyBadge(difficulty = template.difficulty)
                }
                Text(
                    text = template.name,
                    style = MaterialTheme.typography.titleLarge
                )
                Text(
                    text = template.tagline,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 2
                )
                Row(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    CinemaBadge(
                        text = stringResource(
                            R.string.home_template_duration_profile,
                            DurationFormatters.formatSecondsCompact(durationSec),
                            preferredProfile.labelFr
                        ),
                        containerColor = CinemaSurfaceVariant
                    )
                    CinemaBadge(
                        text = stringResource(R.string.home_template_shots_count, template.totalShots),
                        containerColor = CinemaSurfaceVariant
                    )
                }
            }
        }
    }
}

@Preview(showBackground = true, widthDp = 390, heightDp = 844)
@Composable
fun HomeScreenPreview() {
    ShortFilmTheme {
        HomeScreen(
            state = HomeUiState(isLoading = false),
            onExploreTemplates = {},
            onOpenTemplate = {},
            onOpenProject = {},
            onDeleteProject = {}
        )
    }
}
