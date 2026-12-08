package com.shortfilm.feature.home

import android.Manifest
import android.content.pm.PackageManager
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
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
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AutoAwesomeMotion
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.MovieCreation
import androidx.compose.material.icons.filled.Videocam
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import com.shortfilm.core.designsystem.theme.CinemaGold
import com.shortfilm.core.designsystem.theme.CinemaOutline
import com.shortfilm.core.designsystem.theme.CinemaSuccess
import com.shortfilm.core.designsystem.theme.CinemaSurface
import com.shortfilm.core.designsystem.theme.CinemaSurfaceElevated
import com.shortfilm.core.designsystem.theme.CinemaTeal
import kotlinx.coroutines.launch

private data class OnboardingPage(
    val stepLabel: String,
    val title: String,
    val description: String,
    val accent: Color,
    val icon: ImageVector
)

private val onboardingPages = listOf(
    OnboardingPage(
        stepLabel = "ÉTAPE 1 · SCÉNARIO",
        title = "Choisis ton scénario guidé",
        description = "18 modèles prêts à tourner (Voyage, Lifestyle, Souvenirs, Commercial, Sports, Cinéma) avec plans, mouvements et musique adaptés.",
        accent = CinemaGold,
        icon = Icons.Default.AutoAwesomeMotion
    ),
    OnboardingPage(
        stepLabel = "ÉTAPE 2 · TOURNAGE",
        title = "Filme plan par plan sans effort",
        description = "Suis les repères visuels de cadrage et les guides de mouvement en direct, ou importe un clip existant depuis ta galerie.",
        accent = CinemaTeal,
        icon = Icons.Default.Videocam
    ),
    OnboardingPage(
        stepLabel = "ÉTAPE 3 · MONTAGE AUTO",
        title = "Montage auto & vie privée garantie",
        description = "Sélection des meilleurs moments, étalonnage LUT 3D, transitions GPU et musique synchronisée. Traitement 100 % local : aucune vidéo envoyée en ligne.",
        accent = CinemaGold,
        icon = Icons.Default.MovieCreation
    )
)

@Composable
fun OnboardingScreen(
    onComplete: () -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val pagerState = rememberPagerState(pageCount = { onboardingPages.size })

    var permissionsGranted by remember {
        mutableStateOf(
            ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED &&
                ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED
        )
    }

    val permissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestMultiplePermissions()
    ) { grants ->
        val camOk = grants[Manifest.permission.CAMERA] == true ||
            ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED
        val micOk = grants[Manifest.permission.RECORD_AUDIO] == true ||
            ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED
        permissionsGranted = camOk && micOk
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .statusBarsPadding()
            .navigationBarsPadding()
            .padding(20.dp),
        verticalArrangement = Arrangement.SpaceBetween
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = "Short Film Maker",
                style = MaterialTheme.typography.titleMedium,
                color = CinemaGold,
                fontWeight = FontWeight.Bold
            )
            TextButton(
                onClick = onComplete,
                modifier = Modifier.testTag("onboarding_skip_button")
            ) {
                Text("Passer", color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }

        HorizontalPager(
            state = pagerState,
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f)
        ) { pageIdx ->
            val page = onboardingPages[pageIdx]
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(horizontal = 8.dp),
                verticalArrangement = Arrangement.Center,
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Box(
                    modifier = Modifier
                        .size(104.dp)
                        .clip(CircleShape)
                        .background(CinemaSurface)
                        .border(1.dp, page.accent.copy(alpha = 0.7f), CircleShape),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = page.icon,
                        contentDescription = null,
                        tint = page.accent,
                        modifier = Modifier.size(48.dp)
                    )
                }

                Spacer(Modifier.height(28.dp))

                Text(
                    text = page.stepLabel,
                    style = MaterialTheme.typography.labelMedium,
                    color = page.accent
                )

                Spacer(Modifier.height(10.dp))

                Text(
                    text = page.title,
                    style = MaterialTheme.typography.headlineMedium,
                    textAlign = TextAlign.Center
                )

                Spacer(Modifier.height(14.dp))

                Text(
                    text = page.description,
                    style = MaterialTheme.typography.bodyLarge,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center
                )

                if (pageIdx == onboardingPages.lastIndex) {
                    Spacer(Modifier.height(24.dp))
                    if (permissionsGranted) {
                        Row(
                            modifier = Modifier
                                .clip(RoundedCornerShape(14.dp))
                                .background(CinemaSuccess.copy(alpha = 0.14f))
                                .border(1.dp, CinemaSuccess, RoundedCornerShape(14.dp))
                                .padding(horizontal = 14.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Default.CheckCircle,
                                contentDescription = null,
                                tint = CinemaSuccess,
                                modifier = Modifier.size(18.dp)
                            )
                            Text(
                                text = "Caméra et micro prêts",
                                style = MaterialTheme.typography.labelLarge,
                                color = CinemaSuccess
                            )
                        }
                    } else {
                        OutlinedButton(
                            onClick = {
                                permissionLauncher.launch(
                                    arrayOf(
                                        Manifest.permission.CAMERA,
                                        Manifest.permission.RECORD_AUDIO
                                    )
                                )
                            },
                            modifier = Modifier.testTag("onboarding_permissions_button")
                        ) {
                            Icon(
                                imageVector = Icons.Default.Videocam,
                                contentDescription = null,
                                tint = CinemaGold,
                                modifier = Modifier.size(18.dp)
                            )
                            Spacer(Modifier.width(8.dp))
                            Text("Préparer Caméra & Micro")
                        }
                    }
                }
            }
        }

        Column(
            modifier = Modifier.fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(16.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                onboardingPages.indices.forEach { idx ->
                    val selected = idx == pagerState.currentPage
                    Box(
                        modifier = Modifier
                            .height(8.dp)
                            .width(if (selected) 26.dp else 8.dp)
                            .clip(CircleShape)
                            .background(if (selected) CinemaGold else CinemaSurfaceElevated)
                            .border(1.dp, if (selected) CinemaGold else CinemaOutline, CircleShape)
                    )
                }
            }

            val isLastPage = pagerState.currentPage == onboardingPages.lastIndex
            Button(
                onClick = {
                    if (isLastPage) {
                        onComplete()
                    } else {
                        scope.launch {
                            pagerState.animateScrollToPage(pagerState.currentPage + 1)
                        }
                    }
                },
                colors = ButtonDefaults.buttonColors(containerColor = CinemaGold),
                modifier = Modifier
                    .fillMaxWidth()
                    .height(52.dp)
                    .testTag(if (isLastPage) "onboarding_finish_button" else "onboarding_next_button")
            ) {
                Text(
                    text = if (isLastPage) "Commencer" else "Suivant",
                    fontWeight = FontWeight.Bold
                )
            }
        }
    }
}
