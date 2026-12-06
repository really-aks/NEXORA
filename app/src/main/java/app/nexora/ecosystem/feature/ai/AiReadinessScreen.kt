package app.nexora.ecosystem.feature.ai

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.nexora.ecosystem.core.resource.ResourceCoordinator
import app.nexora.ecosystem.core.resource.ResourceKind
import app.nexora.ecosystem.ui.components.NexoraCleanCard
import app.nexora.ecosystem.ui.components.NexoraGlassSurface
import app.nexora.ecosystem.ui.components.NexoraStatusBadge
import app.nexora.ecosystem.ui.theme.NexoraColors
import app.nexora.ecosystem.ui.theme.NexoraSpacing

/**
 * Honest Milestone 1 Intelligence readiness screen.
 * Displays real memory headroom from ResourceCoordinator without a fake/non-functional chat box.
 */
@Composable
fun AiReadinessScreen(
    resourceCoordinator: ResourceCoordinator
) {
    val snapshot by resourceCoordinator.snapshot.collectAsStateWithLifecycle()
    val aiSlotsUsed = snapshot.activeLeases.count { it.kind == ResourceKind.AI_MODEL_SLOT }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(horizontal = NexoraSpacing.lg, vertical = NexoraSpacing.md),
        verticalArrangement = Arrangement.spacedBy(NexoraSpacing.md)
    ) {
        item {
            Column {
                Text("AI Assistant", style = MaterialTheme.typography.headlineLarge)
                Spacer(Modifier.height(NexoraSpacing.xs))
                Text(
                    text = "Local AI runtime integration is scheduled for Milestone 5 after Core, Home, Files, and Documents foundations are verified.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }

        item {
            NexoraGlassSurface(accentTint = MaterialTheme.colorScheme.primary) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(NexoraSpacing.sm)
                    ) {
                        Icon(Icons.Rounded.AutoAwesome, contentDescription = null, tint = MaterialTheme.colorScheme.secondary)
                        Text("Intelligence Studio", style = MaterialTheme.typography.titleMedium)
                    }
                    NexoraStatusBadge(label = "Milestone 5", tint = NexoraColors.Warning)
                }
                Spacer(Modifier.height(NexoraSpacing.md))
                Text(
                    text = "AI Model Slots Occupied: $aiSlotsUsed / ${snapshot.budget.maxConcurrentAiModelSlots}",
                    style = MaterialTheme.typography.bodyMedium
                )
                Text(
                    text = "Measured Device Available RAM: ${snapshot.measured.deviceAvailableRamMb?.let { "$it MB" } ?: "Unavailable"}",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Text(
                    text = "Thermal Status: ${snapshot.measured.thermalStatus.label}",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }

        item {
            NexoraCleanCard {
                Text("Planned Intelligence Architecture", style = MaterialTheme.typography.titleMedium)
                Spacer(Modifier.height(NexoraSpacing.sm))
                Text(
                    text = "• Explicit model lifecycle (not installed → loading → ready → busy → unloading → failed)\n" +
                        "• Mandatory AI_MODEL_SLOT lease via ResourceCoordinator\n" +
                        "• Typed, allowlisted tool calls gated by SecurityConfirmationGate\n" +
                        "• BM25 document retrieval over StorageCore metadata",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }
}
