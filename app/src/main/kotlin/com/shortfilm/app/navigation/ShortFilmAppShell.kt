package com.shortfilm.app.navigation

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AutoAwesomeMotion
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.VideoLibrary
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import com.shortfilm.app.R
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavDestination.Companion.hierarchy
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import com.shortfilm.core.designsystem.theme.CinemaGold
import com.shortfilm.core.designsystem.theme.CinemaSurface
import com.shortfilm.core.designsystem.theme.CinemaSurfaceElevated
import android.net.Uri
import com.shortfilm.engine.renderer.RenderRequestOptions
import com.shortfilm.engine.renderer.RenderRequestOptionsCodec
import com.shortfilm.feature.editor.FilmEditorRoute
import com.shortfilm.feature.export.FilmExportRoute
import com.shortfilm.feature.guidedcamera.GuidedCameraRoute
import com.shortfilm.feature.home.HomeRoute
import com.shortfilm.feature.home.OnboardingScreen
import com.shortfilm.feature.project.MyFilmsRoute
import com.shortfilm.feature.project.ProjectPreparationRoute
import com.shortfilm.feature.settings.SettingsRoute
import com.shortfilm.feature.templates.TemplateDetailRoute
import com.shortfilm.feature.templates.TemplatesCatalogRoute

private enum class TopLevelDestination(
    val routePattern: String,
    val baseRoute: String,
    @androidx.annotation.StringRes val labelRes: Int,
    val icon: ImageVector
) {
    HOME("home", "home", R.string.nav_home, Icons.Default.Home),
    TEMPLATES("templates?category={category}", "templates", R.string.nav_templates, Icons.Default.AutoAwesomeMotion),
    MY_FILMS("my_films", "my_films", R.string.nav_my_films, Icons.Default.VideoLibrary),
    PROFILE("settings", "settings", R.string.nav_profile, Icons.Default.Person)
}

@Composable
fun ShortFilmAppShell(
    externalRouteRequest: String? = null,
    onExternalRouteConsumed: () -> Unit = {},
    appShellViewModel: AppShellViewModel = hiltViewModel()
) {
    val onboardingCompleted by appShellViewModel.onboardingCompleted.collectAsStateWithLifecycle()
    if (onboardingCompleted == null && externalRouteRequest.isNullOrBlank()) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(MaterialTheme.colorScheme.background)
        )
        return
    }

    val navController = rememberNavController()
    val backStackEntry by navController.currentBackStackEntryAsState()
    val currentDestination = backStackEntry?.destination
    val startDestination = if (onboardingCompleted == false && externalRouteRequest.isNullOrBlank()) {
        "onboarding"
    } else {
        TopLevelDestination.HOME.routePattern
    }

    LaunchedEffect(externalRouteRequest) {
        if (!externalRouteRequest.isNullOrBlank()) {
            navController.navigate(externalRouteRequest) {
                launchSingleTop = true
            }
            onExternalRouteConsumed()
        }
    }

    val topLevelRoutes = rememberTopLevelRouteSet()
    val showBottomBar = currentDestination?.route in topLevelRoutes

    Scaffold(
        bottomBar = {
            if (showBottomBar) {
                NavigationBar(containerColor = CinemaSurface) {
                    TopLevelDestination.entries.forEach { dest ->
                        val selected = currentDestination?.hierarchy?.any {
                            it.route == dest.routePattern
                        } == true
                        NavigationBarItem(
                            selected = selected,
                            onClick = {
                                navController.navigate(dest.baseRoute) {
                                    popUpTo(navController.graph.findStartDestination().id) {
                                        saveState = true
                                    }
                                    launchSingleTop = true
                                    restoreState = true
                                }
                            },
                            icon = { Icon(dest.icon, contentDescription = stringResource(dest.labelRes)) },
                            label = { Text(stringResource(dest.labelRes)) },
                            colors = NavigationBarItemDefaults.colors(
                                selectedIconColor = CinemaGold,
                                selectedTextColor = CinemaGold,
                                indicatorColor = CinemaSurfaceElevated
                            )
                        )
                    }
                }
            }
        }
    ) { innerPadding ->
        NavHost(
            navController = navController,
            startDestination = startDestination,
            modifier = Modifier.padding(innerPadding)
        ) {
            composable("onboarding") {
                OnboardingScreen(
                    onComplete = {
                        appShellViewModel.completeOnboarding()
                        navController.navigate(TopLevelDestination.HOME.routePattern) {
                            popUpTo("onboarding") { inclusive = true }
                        }
                    }
                )
            }

            composable(TopLevelDestination.HOME.routePattern) {
                HomeRoute(
                    onExploreTemplates = { category ->
                        val target = if (category == null) {
                            "templates"
                        } else {
                            "templates?category=${category.id}"
                        }
                        navController.navigate(target)
                    },
                    onOpenTemplate = { templateId ->
                        navController.navigate("template_detail/$templateId")
                    },
                    onOpenProject = { projectId ->
                        navController.navigate("project_prep/$projectId")
                    }
                )
            }

            composable(
                route = TopLevelDestination.TEMPLATES.routePattern,
                arguments = listOf(
                    navArgument("category") {
                        type = NavType.StringType
                        defaultValue = ""
                    }
                )
            ) {
                TemplatesCatalogRoute(
                    onOpenTemplate = { templateId ->
                        navController.navigate("template_detail/$templateId")
                    }
                )
            }

            composable(TopLevelDestination.MY_FILMS.routePattern) {
                MyFilmsRoute(
                    onOpenProject = { projectId ->
                        navController.navigate("project_prep/$projectId")
                    },
                    onExploreTemplates = {
                        navController.navigate("templates")
                    }
                )
            }

            composable(TopLevelDestination.PROFILE.routePattern) {
                SettingsRoute(
                    onReplayOnboarding = {
                        appShellViewModel.resetOnboarding()
                        navController.navigate("onboarding") {
                            launchSingleTop = true
                        }
                    }
                )
            }

            composable(
                route = "template_detail/{templateId}",
                arguments = listOf(navArgument("templateId") { type = NavType.StringType })
            ) {
                TemplateDetailRoute(
                    onBack = { navController.popBackStack() },
                    onProjectCreated = { projectId ->
                        navController.navigate("project_prep/$projectId") {
                            popUpTo("template_detail/{templateId}") { inclusive = true }
                        }
                    }
                )
            }

            composable(
                route = "project_prep/{projectId}",
                arguments = listOf(navArgument("projectId") { type = NavType.StringType })
            ) {
                ProjectPreparationRoute(
                    onBack = { navController.popBackStack() },
                    onLaunchGuidedCamera = { projectId, shotIndex ->
                        navController.navigate("guided_camera/$projectId?shotIndex=$shotIndex")
                    },
                    onOpenFilmEditor = { projectId ->
                        navController.navigate("editor/$projectId")
                    },
                    onResumeInterruptedExport = { projectId, job ->
                        val opts = RenderRequestOptionsCodec.decodeOrDefault(job.optionsJson)
                        val encodedOpts = Uri.encode(RenderRequestOptionsCodec.encode(opts))
                        navController.navigate("export/$projectId?options=$encodedOpts")
                    }
                )
            }

            composable(
                route = "guided_camera/{projectId}?shotIndex={shotIndex}",
                arguments = listOf(
                    navArgument("projectId") { type = NavType.StringType },
                    navArgument("shotIndex") {
                        type = NavType.IntType
                        defaultValue = -1
                    }
                )
            ) {
                GuidedCameraRoute(
                    onBackToPreparation = { navController.popBackStack() }
                )
            }

            composable(
                route = "editor/{projectId}",
                arguments = listOf(navArgument("projectId") { type = NavType.StringType })
            ) {
                FilmEditorRoute(
                    onBack = { navController.popBackStack() },
                    onStartExport = { request ->
                        val opts = RenderRequestOptions(
                            colorGradingOverride = request.colorGradingOverride,
                            lutIntensityOverride = request.lutIntensityOverride,
                            visualEffectsOverride = request.visualEffectsOverride,
                            speedOverridesByShotId = request.speedOverridesByShotId,
                            transitionOverridesByShotId = request.transitionOverridesByShotId,
                            transitionDurationOverridesMsByShotId = request.transitionDurationOverridesMsByShotId,
                            keepOriginalAudio = request.keepOriginalAudio,
                            showOpeningTitle = request.showOpeningTitle,
                            openingTitleOverride = request.openingTitleOverride,
                            openingSubtitleOverride = request.openingSubtitleOverride,
                            showClosingTitle = request.showClosingTitle,
                            closingTitleOverride = request.closingTitleOverride,
                            closingSubtitleOverride = request.closingSubtitleOverride,
                            shortEdgePx = request.shortEdgePx,
                            multiVersion = request.multiVersion
                        )
                        val encodedOpts = Uri.encode(RenderRequestOptionsCodec.encode(opts))
                        navController.navigate("export/${request.projectId}?options=$encodedOpts")
                    }
                )
            }

            composable(
                route = "export/{projectId}?options={options}&grading={grading}&keepAudio={keepAudio}&showTitle={showTitle}&shortEdge={shortEdge}&multiVersion={multiVersion}&speeds={speeds}",
                arguments = listOf(
                    navArgument("projectId") { type = NavType.StringType },
                    navArgument("options") {
                        type = NavType.StringType
                        defaultValue = ""
                    },
                    navArgument("grading") {
                        type = NavType.StringType
                        defaultValue = ""
                    },
                    navArgument("keepAudio") {
                        type = NavType.BoolType
                        defaultValue = false
                    },
                    navArgument("showTitle") {
                        type = NavType.BoolType
                        defaultValue = true
                    },
                    navArgument("shortEdge") {
                        type = NavType.IntType
                        defaultValue = 1080
                    },
                    navArgument("multiVersion") {
                        type = NavType.BoolType
                        defaultValue = false
                    },
                    navArgument("speeds") {
                        type = NavType.StringType
                        defaultValue = ""
                    }
                )
            ) {
                FilmExportRoute(
                    onBackToEditor = { navController.popBackStack() },
                    onDoneGoHome = {
                        navController.navigate("home") {
                            popUpTo(navController.graph.findStartDestination().id) {
                                inclusive = false
                            }
                            launchSingleTop = true
                        }
                    }
                )
            }
        }
    }
}

@Composable
private fun rememberTopLevelRouteSet(): Set<String> =
    TopLevelDestination.entries.map { it.routePattern }.toSet()
