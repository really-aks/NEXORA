package app.nexora.ecosystem.feature.command

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Bolt
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import app.nexora.ecosystem.core.data.AppSettings
import app.nexora.ecosystem.core.data.AppSettingsRepository
import app.nexora.ecosystem.core.data.VisualQualityTier
import app.nexora.ecosystem.core.nav.NexoraDestination
import app.nexora.ecosystem.core.resource.MemoryPressureLevel
import app.nexora.ecosystem.core.resource.ResourceCoordinator
import app.nexora.ecosystem.ui.theme.NexoraRadius
import app.nexora.ecosystem.ui.theme.NexoraSpacing
import kotlinx.coroutines.launch

private data class ExecutableCommand(
    val id: String,
    val title: String,
    val subtitle: String,
    val execute: suspend () -> String
)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CommandCenterSheet(
    settings: AppSettings,
    settingsRepository: AppSettingsRepository,
    resourceCoordinator: ResourceCoordinator,
    onNavigate: (NexoraDestination) -> Unit,
    onDismiss: () -> Unit
) {
    val scope = rememberCoroutineScope()
    var query by remember { mutableStateOf("") }
    var executionFeedback by remember { mutableStateOf<String?>(null) }

    val commands = remember(settings) {
        listOf(
            ExecutableCommand("nav_home", "Go to Home Workspace", "Open main dashboard") {
                onNavigate(NexoraDestination.HOME); "Navigated to Home"
            },
            ExecutableCommand("nav_studios", "Go to Studios Directory", "Inspect ecosystem roadmap") {
                onNavigate(NexoraDestination.STUDIOS); "Navigated to Studios"
            },
            ExecutableCommand("nav_search", "Go to Universal Search", "Query SQLite metadata store") {
                onNavigate(NexoraDestination.SEARCH); "Navigated to Search"
            },
            ExecutableCommand("nav_ai", "Go to AI Readiness", "Inspect AI memory headroom") {
                onNavigate(NexoraDestination.AI); "Navigated to AI"
            },
            ExecutableCommand("nav_settings", "Go to Settings & Core Lab", "Configure theme and diagnostics") {
                onNavigate(NexoraDestination.SETTINGS); "Navigated to Settings"
            },
            ExecutableCommand("trim_caches", "Trim Registered Caches", "Ask ResourceCoordinator to reclaim cache memory") {
                val res = resourceCoordinator.onMemoryPressure(MemoryPressureLevel.MODERATE)
                "Trimmed ${res.cachesTrimmed} caches (${res.estimatedBytesReclaimed} bytes)"
            },
            ExecutableCommand("refresh_telemetry", "Refresh System Telemetry", "Sample heap, PSS, RAM, thermal & battery") {
                val m = resourceCoordinator.refreshTelemetry()
                "Sampled: Heap ${m.javaHeapUsedMb}/${m.javaHeapMaxMb} MB • Thermal ${m.thermalStatus.label}"
            },
            ExecutableCommand(
                "toggle_motion",
                if (settings.reducedMotion) "Disable Reduced Motion" else "Enable Reduced Motion",
                "Toggle accessibility reduced-motion mode"
            ) {
                val next = !settings.reducedMotion
                settingsRepository.setReducedMotion(next)
                "Reduced motion ${if (next) "enabled" else "disabled"}"
            },
            ExecutableCommand("tier_eco", "Switch to Clean Eco Mode", "Flat surfaces for best battery efficiency") {
                settingsRepository.setQualityTier(VisualQualityTier.CLEAN_ECO)
                "Switched visual tier to Clean Eco"
            },
            ExecutableCommand("tier_ultra", "Switch to Ultra Glass Mode", "Liquid Glass surfaces + specular depth") {
                settingsRepository.setQualityTier(VisualQualityTier.ULTRA_GLASS)
                "Switched visual tier to Ultra Glass"
            }
        )
    }

    val filtered = remember(commands, query) {
        val clean = query.trim().lowercase()
        if (clean.isEmpty()) commands
        else commands.filter {
            it.title.lowercase().contains(clean) || it.subtitle.lowercase().contains(clean)
        }
    }

    ModalBottomSheet(onDismissRequest = onDismiss) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = NexoraSpacing.lg, vertical = NexoraSpacing.sm),
            verticalArrangement = Arrangement.spacedBy(NexoraSpacing.sm)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text("Universal Command Center", style = MaterialTheme.typography.headlineSmall)
                    Text(
                        "Typed local actions active • Natural-language AI routing connects in Milestone 5",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                IconButton(onClick = onDismiss) {
                    Icon(Icons.Rounded.Close, contentDescription = "Close Command Center")
                }
            }

            OutlinedTextField(
                value = query,
                onValueChange = { query = it },
                placeholder = { Text("Filter commands (e.g. trim, eco, search)...") },
                leadingIcon = { Icon(Icons.Rounded.Search, contentDescription = null) },
                singleLine = true,
                shape = RoundedCornerShape(NexoraRadius.control),
                modifier = Modifier.fillMaxWidth()
            )

            executionFeedback?.let { msg ->
                Text(
                    text = msg,
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.secondary
                )
            }

            HorizontalDivider()

            filtered.take(6).forEach { cmd ->
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable {
                            scope.launch {
                                executionFeedback = cmd.execute()
                            }
                        }
                        .padding(vertical = NexoraSpacing.sm),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(NexoraSpacing.md)
                ) {
                    Icon(Icons.Rounded.Bolt, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                    Column(modifier = Modifier.weight(1f)) {
                        Text(cmd.title, style = MaterialTheme.typography.bodyMedium)
                        Text(
                            cmd.subtitle,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }

            Spacer(Modifier.height(NexoraSpacing.lg))
        }
    }
}
