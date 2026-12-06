package app.nexora.ecosystem.app

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.GridView
import androidx.compose.material.icons.rounded.Home
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.Terminal
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.unit.dp
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import app.nexora.ecosystem.core.data.AppSettings
import app.nexora.ecosystem.core.data.VisualQualityTier
import app.nexora.ecosystem.core.nav.NexoraDestination
import app.nexora.ecosystem.core.nav.NexoraEvent
import app.nexora.ecosystem.feature.ai.AiReadinessScreen
import app.nexora.ecosystem.feature.command.CommandCenterSheet
import app.nexora.ecosystem.feature.home.HomeWorkspaceScreen
import app.nexora.ecosystem.feature.search.SearchScreen
import app.nexora.ecosystem.feature.settings.SettingsScreen
import app.nexora.ecosystem.feature.studios.StudiosScreen
import app.nexora.ecosystem.ui.components.NexoraAmbientBackground
import app.nexora.ecosystem.ui.theme.LocalNexoraAppearance
import app.nexora.ecosystem.ui.theme.NexoraColors
import app.nexora.ecosystem.ui.theme.NexoraRadius
import kotlinx.coroutines.delay

@Composable
fun NexoraAppShell(
    container: AppContainer,
    settings: AppSettings
) {
    val navController = rememberNavController()
    val snackbarHostState = remember { SnackbarHostState() }
    var showCommandCenter by rememberSaveable { mutableStateOf(false) }

    val backStackEntry by navController.currentBackStackEntryAsState()
    val currentRoute = backStackEntry?.destination?.route ?: NexoraDestination.HOME.route

    fun navigateToDestination(dest: NexoraDestination) {
        navController.navigate(dest.route) {
            popUpTo(navController.graph.findStartDestination().id) {
                saveState = true
            }
            launchSingleTop = true
            restoreState = true
        }
    }

    // Periodic restrained telemetry refresh (every 4s while app is active)
    LaunchedEffect(Unit) {
        while (true) {
            container.resourceCoordinator.refreshTelemetry()
            delay(4000)
        }
    }

    // Subscribe to typed application events
    LaunchedEffect(container.eventBus) {
        container.eventBus.events.collect { event ->
            when (event) {
                is NexoraEvent.NavigateTo -> navigateToDestination(event.destination)
                is NexoraEvent.StatusBanner -> snackbarHostState.showSnackbar(event.message)
            }
        }
    }

    NexoraAmbientBackground {
        Scaffold(
            containerColor = Color.Transparent,
            snackbarHost = { SnackbarHost(hostState = snackbarHostState) },
            floatingActionButton = {
                FloatingActionButton(
                    onClick = { showCommandCenter = true },
                    containerColor = MaterialTheme.colorScheme.primary,
                    contentColor = Color.White,
                    shape = RoundedCornerShape(18.dp)
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Terminal,
                        contentDescription = "Open Universal Command Center"
                    )
                }
            },
            bottomBar = {
                NexoraBottomBar(
                    currentRoute = currentRoute,
                    onSelect = { navigateToDestination(it) }
                )
            }
        ) { innerPadding ->
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding)
            ) {
                NavHost(
                    navController = navController,
                    startDestination = NexoraDestination.HOME.route
                ) {
                    composable(NexoraDestination.HOME.route) {
                        HomeWorkspaceScreen(
                            resourceCoordinator = container.resourceCoordinator,
                            fileRepository = container.fileMetadataRepository,
                            onOpenCommandCenter = { showCommandCenter = true },
                            onNavigate = { navigateToDestination(it) }
                        )
                    }
                    composable(NexoraDestination.STUDIOS.route) {
                        StudiosScreen()
                    }
                    composable(NexoraDestination.SEARCH.route) {
                        SearchScreen(
                            fileRepository = container.fileMetadataRepository,
                            onNavigate = { navigateToDestination(it) }
                        )
                    }
                    composable(NexoraDestination.AI.route) {
                        AiReadinessScreen(
                            resourceCoordinator = container.resourceCoordinator
                        )
                    }
                    composable(NexoraDestination.SETTINGS.route) {
                        SettingsScreen(
                            settings = settings,
                            settingsRepository = container.settingsRepository,
                            resourceCoordinator = container.resourceCoordinator,
                            cryptoEngine = container.cryptoEngine,
                            confirmationGate = container.confirmationGate,
                            fileRepository = container.fileMetadataRepository
                        )
                    }
                }
            }
        }

        if (showCommandCenter) {
            CommandCenterSheet(
                settings = settings,
                settingsRepository = container.settingsRepository,
                resourceCoordinator = container.resourceCoordinator,
                onNavigate = { dest ->
                    showCommandCenter = false
                    navigateToDestination(dest)
                },
                onDismiss = { showCommandCenter = false }
            )
        }
    }
}

@Composable
private fun NexoraBottomBar(
    currentRoute: String,
    onSelect: (NexoraDestination) -> Unit
) {
    val appearance = LocalNexoraAppearance.current
    val cs = MaterialTheme.colorScheme
    val navBg = when {
        appearance.qualityTier == VisualQualityTier.CLEAN_ECO -> cs.surface
        appearance.isDark -> NexoraColors.GlassBottomDark
        else -> NexoraColors.GlassTopLight
    }

    Box(
        modifier = Modifier
            .navigationBarsPadding()
            .padding(horizontal = 12.dp, vertical = 8.dp)
            .clip(RoundedCornerShape(NexoraRadius.sheet))
            .background(navBg)
            .border(0.8.dp, cs.outline, RoundedCornerShape(NexoraRadius.sheet))
    ) {
        NavigationBar(
            containerColor = Color.Transparent,
            tonalElevation = 0.dp
        ) {
            NexoraDestination.entries.forEach { dest ->
                val selected = currentRoute == dest.route
                NavigationBarItem(
                    selected = selected,
                    onClick = { onSelect(dest) },
                    icon = {
                        Icon(
                            imageVector = destinationIcon(dest),
                            contentDescription = dest.label
                        )
                    },
                    label = { Text(dest.label, maxLines = 1) },
                    colors = NavigationBarItemDefaults.colors(
                        selectedIconColor = cs.primary,
                        selectedTextColor = cs.onSurface,
                        indicatorColor = cs.primary.copy(alpha = 0.18f),
                        unselectedIconColor = cs.onSurfaceVariant,
                        unselectedTextColor = cs.onSurfaceVariant
                    )
                )
            }
        }
    }
}

private fun destinationIcon(destination: NexoraDestination): ImageVector = when (destination) {
    NexoraDestination.HOME -> Icons.Rounded.Home
    NexoraDestination.STUDIOS -> Icons.Rounded.GridView
    NexoraDestination.SEARCH -> Icons.Rounded.Search
    NexoraDestination.AI -> Icons.Rounded.AutoAwesome
    NexoraDestination.SETTINGS -> Icons.Rounded.Settings
}
