package app.nexora.ecosystem.feature.home

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Memory
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.nexora.ecosystem.core.data.FileMetadataRepository
import app.nexora.ecosystem.core.nav.NexoraDestination
import app.nexora.ecosystem.core.resource.LeaseExecutionResult
import app.nexora.ecosystem.core.resource.MemoryPressureLevel
import app.nexora.ecosystem.core.resource.ResourceCoordinator
import app.nexora.ecosystem.core.resource.ResourceKind
import app.nexora.ecosystem.core.resource.ResourceLeaseRequest
import app.nexora.ecosystem.core.resource.ResourcePriority
import app.nexora.ecosystem.ui.components.NexoraCleanCard
import app.nexora.ecosystem.ui.components.NexoraGlassSurface
import app.nexora.ecosystem.ui.components.NexoraSectionHeader
import app.nexora.ecosystem.ui.components.NexoraStatusBadge
import app.nexora.ecosystem.ui.theme.NexoraColors
import app.nexora.ecosystem.ui.theme.NexoraRadius
import app.nexora.ecosystem.ui.theme.NexoraSpacing
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.util.Locale

@Composable
fun HomeWorkspaceScreen(
    resourceCoordinator: ResourceCoordinator,
    fileRepository: FileMetadataRepository,
    onOpenCommandCenter: () -> Unit,
    onNavigate: (NexoraDestination) -> Unit
) {
    val snapshot by resourceCoordinator.snapshot.collectAsStateWithLifecycle()
    val indexedRecords by fileRepository.records.collectAsStateWithLifecycle(initialValue = emptyList())
    val scope = rememberCoroutineScope()
    var lastCheckMessage by remember { mutableStateOf("Tap below to verify ResourceCoordinator lease lifecycle live.") }
    var isRunningCheck by remember { mutableStateOf(false) }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(horizontal = NexoraSpacing.lg, vertical = NexoraSpacing.md),
        verticalArrangement = Arrangement.spacedBy(NexoraSpacing.md)
    ) {
        item {
            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                    text = "NEXORA V1.0 • FOUNDATION",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.secondary
                )
                Text(
                    text = "Home Workspace",
                    style = MaterialTheme.typography.headlineLarge,
                    color = MaterialTheme.colorScheme.onBackground
                )
                Text(
                    text = "Everything connected. Everything under control.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }

        // Global Command Center entry bar
        item {
            NexoraGlassSurface(
                modifier = Modifier.clickable { onOpenCommandCenter() },
                cornerRadius = NexoraRadius.pill,
                contentPadding = NexoraSpacing.md
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(NexoraSpacing.sm)
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Search,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.secondary
                    )
                    Text(
                        text = "Open Universal Command Center...",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }

        // Live Resource Coordinator Telemetry (Measured vs Estimated clearly separated)
        item {
            val m = snapshot.measured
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
                        Icon(Icons.Rounded.Memory, contentDescription = null, tint = MaterialTheme.colorScheme.secondary)
                        Text("Resource Coordinator", style = MaterialTheme.typography.titleMedium)
                    }
                    NexoraStatusBadge(
                        label = snapshot.pressureLevel.label,
                        tint = when (snapshot.pressureLevel) {
                            MemoryPressureLevel.NORMAL -> NexoraColors.Success
                            MemoryPressureLevel.MODERATE -> NexoraColors.Warning
                            MemoryPressureLevel.HIGH, MemoryPressureLevel.CRITICAL -> NexoraColors.Error
                        }
                    )
                }

                Spacer(Modifier.height(NexoraSpacing.md))
                MetricLine("Measured Java Heap", "${m.javaHeapUsedMb} MB / ${m.javaHeapMaxMb} MB")
                MetricLine("Measured Process PSS", m.processPssMb?.let { "$it MB" } ?: "Unavailable")
                MetricLine(
                    "Measured Device RAM",
                    if (m.deviceAvailableRamMb != null && m.deviceTotalRamMb != null)
                        "${m.deviceAvailableRamMb} MB free / ${m.deviceTotalRamMb} MB"
                    else "Unavailable"
                )
                MetricLine(
                    "Measured Storage",
                    if (m.internalStorageFreeGb != null && m.internalStorageTotalGb != null)
                        String.format(Locale.US, "%.1f GB free / %.1f GB", m.internalStorageFreeGb, m.internalStorageTotalGb)
                    else "Unavailable"
                )
                MetricLine("Measured Thermal / Battery", "${m.thermalStatus.label} • ${m.batteryPercent?.let { "$it%" } ?: "N/A"}")
                MetricLine(
                    "Estimated Active Leases",
                    "${snapshot.activeLeases.size} active (${snapshot.estimatedLeasedMemoryMb} / ${snapshot.budget.softLeasedMemoryLimitMb} MB soft cap)"
                )
            }
        }

        // Real Interactive Lease Self-Test
        item {
            NexoraCleanCard {
                NexoraSectionHeader(
                    title = "Core Runtime Verification",
                    subtitle = "Acquires a real 32 MB foreground lease for 400ms and releases it automatically."
                )
                Spacer(Modifier.height(NexoraSpacing.sm))
                Text(
                    text = lastCheckMessage,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Spacer(Modifier.height(NexoraSpacing.md))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(NexoraSpacing.sm)
                ) {
                    Button(
                        onClick = {
                            if (isRunningCheck) return@Button
                            scope.launch {
                                isRunningCheck = true
                                lastCheckMessage = "Acquiring 32 MB lease..."
                                val outcome = resourceCoordinator.withLease(
                                    ResourceLeaseRequest(
                                        owner = "HomeWorkspaceSelfCheck",
                                        kind = ResourceKind.CPU_WORK,
                                        priority = ResourcePriority.FOREGROUND_WORK,
                                        estimatedMemoryMb = 32,
                                        reason = "Milestone 1 interactive lease check"
                                    )
                                ) { lease ->
                                    lastCheckMessage = "Holding ${lease.id} (32 MB est.)..."
                                    delay(400)
                                    lease.id
                                }
                                isRunningCheck = false
                                lastCheckMessage = when (outcome) {
                                    is LeaseExecutionResult.Completed -> "Verified: acquired & released ${outcome.value} cleanly."
                                    is LeaseExecutionResult.Denied -> "Lease denied by budget: ${outcome.reason}"
                                }
                            }
                        },
                        enabled = !isRunningCheck,
                        shape = RoundedCornerShape(NexoraRadius.control),
                        modifier = Modifier.weight(1f)
                    ) {
                        Icon(Icons.Rounded.PlayArrow, contentDescription = null)
                        Spacer(Modifier.width(4.dp))
                        Text("Run Lease Check")
                    }
                    OutlinedButton(
                        onClick = {
                            scope.launch {
                                val trim = resourceCoordinator.onMemoryPressure(MemoryPressureLevel.MODERATE)
                                lastCheckMessage = "Trimmed ${trim.cachesTrimmed} caches (${trim.estimatedBytesReclaimed} bytes reclaimed)."
                            }
                        },
                        shape = RoundedCornerShape(NexoraRadius.control)
                    ) {
                        Text("Trim Caches")
                    }
                }
            }
        }

        // Foundation Summary Card
        item {
            NexoraCleanCard {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(NexoraSpacing.sm)
                ) {
                    Icon(Icons.Rounded.Shield, contentDescription = null, tint = NexoraColors.Success)
                    Text("Milestone 1 Core Status", style = MaterialTheme.typography.titleMedium)
                }
                Spacer(Modifier.height(NexoraSpacing.sm))
                MetricLine("Indexed File Records (SQLite)", "${indexedRecords.size} stored")
                MetricLine("Total Leases Acquired / Released", "${snapshot.totalAcquiredCount} / ${snapshot.totalReleasedCount}")
                MetricLine("Leases Denied by Policy", "${snapshot.totalDeniedCount}")
                Spacer(Modifier.height(NexoraSpacing.sm))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(NexoraSpacing.sm)
                ) {
                    OutlinedButton(
                        onClick = { onNavigate(NexoraDestination.STUDIOS) },
                        shape = RoundedCornerShape(NexoraRadius.control),
                        modifier = Modifier.weight(1f)
                    ) { Text("View Roadmap") }
                    OutlinedButton(
                        onClick = { onNavigate(NexoraDestination.SETTINGS) },
                        shape = RoundedCornerShape(NexoraRadius.control),
                        modifier = Modifier.weight(1f)
                    ) { Text("Core Diagnostics") }
                }
            }
        }
    }
}

@Composable
private fun MetricLine(label: String, value: String) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 3.dp),
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Text(label, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Text(value, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurface)
    }
}
