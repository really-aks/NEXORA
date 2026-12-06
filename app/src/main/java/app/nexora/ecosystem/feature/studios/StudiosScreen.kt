package app.nexora.ecosystem.feature.studios

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import app.nexora.ecosystem.core.nav.NexoraStudioCatalog
import app.nexora.ecosystem.ui.components.NexoraCleanCard
import app.nexora.ecosystem.ui.components.NexoraStatusBadge
import app.nexora.ecosystem.ui.theme.NexoraColors
import app.nexora.ecosystem.ui.theme.NexoraSpacing

/**
 * Honest Milestone 1 Studios directory.
 * No fake buttons or placeholder screens pretending to be implemented; each studio
 * clearly reports its scheduled milestone until implemented.
 */
@Composable
fun StudiosScreen() {
    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(horizontal = NexoraSpacing.lg, vertical = NexoraSpacing.md),
        verticalArrangement = Arrangement.spacedBy(NexoraSpacing.md)
    ) {
        item {
            Column {
                Text("Studios", style = MaterialTheme.typography.headlineLarge)
                Spacer(Modifier.height(NexoraSpacing.xs))
                Text(
                    text = "Studios are built incrementally on top of NEXORA Core. Items below are intentionally disabled until their milestone is implemented and verified.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }

        items(NexoraStudioCatalog.entries, key = { it.id }) { studio ->
            NexoraCleanCard {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = studio.title,
                        style = MaterialTheme.typography.titleMedium,
                        modifier = Modifier.weight(1f)
                    )
                    NexoraStatusBadge(
                        label = studio.targetMilestone,
                        tint = NexoraColors.SecondaryCyan
                    )
                }
                Spacer(Modifier.height(NexoraSpacing.xs))
                Text(
                    text = studio.subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }
}
