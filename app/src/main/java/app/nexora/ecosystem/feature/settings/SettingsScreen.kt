package app.nexora.ecosystem.feature.settings

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.nexora.ecosystem.BuildConfig
import app.nexora.ecosystem.core.data.AppSettings
import app.nexora.ecosystem.core.data.AppSettingsRepository
import app.nexora.ecosystem.core.data.FileMetadataRepository
import app.nexora.ecosystem.core.data.ThemeMode
import app.nexora.ecosystem.core.data.VisualQualityTier
import app.nexora.ecosystem.core.resource.ResourceCoordinator
import app.nexora.ecosystem.core.security.AndroidKeystoreCryptoEngine
import app.nexora.ecosystem.core.security.CryptoEngine
import app.nexora.ecosystem.core.security.CryptoResult
import app.nexora.ecosystem.core.security.NexoraCapability
import app.nexora.ecosystem.core.security.PermissionDecision
import app.nexora.ecosystem.core.security.SecurityConfirmationGate
import app.nexora.ecosystem.ui.components.NexoraCleanCard
import app.nexora.ecosystem.ui.components.NexoraSectionHeader
import app.nexora.ecosystem.ui.theme.NexoraRadius
import app.nexora.ecosystem.ui.theme.NexoraSpacing
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@Composable
fun SettingsScreen(
    settings: AppSettings,
    settingsRepository: AppSettingsRepository,
    resourceCoordinator: ResourceCoordinator,
    cryptoEngine: CryptoEngine,
    confirmationGate: SecurityConfirmationGate,
    fileRepository: FileMetadataRepository
) {
    val scope = rememberCoroutineScope()
    val snapshot by resourceCoordinator.snapshot.collectAsStateWithLifecycle()
    val auditEntries by confirmationGate.auditLog.collectAsStateWithLifecycle()
    var cryptoTestStatus by remember { mutableStateOf("Not yet tested on this session.") }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(horizontal = NexoraSpacing.lg, vertical = NexoraSpacing.md),
        verticalArrangement = Arrangement.spacedBy(NexoraSpacing.md)
    ) {
        item {
            Column {
                Text("Settings & Core Lab", style = MaterialTheme.typography.headlineLarge)
                Spacer(Modifier.height(NexoraSpacing.xs))
                Text(
                    text = "NEXORA ${BuildConfig.VERSION_NAME} • Persisted via Jetpack DataStore",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }

        // Theme & Hybrid Liquid Glass Controls
        item {
            NexoraCleanCard {
                NexoraSectionHeader("Appearance", "Hybrid Liquid Glass + clean productivity surfaces")
                Spacer(Modifier.height(NexoraSpacing.sm))

                Text("Theme Mode", style = MaterialTheme.typography.labelMedium)
                Row(horizontalArrangement = Arrangement.spacedBy(NexoraSpacing.sm)) {
                    ThemeMode.entries.forEach { mode ->
                        FilterChip(
                            selected = settings.themeMode == mode,
                            onClick = { scope.launch { settingsRepository.setThemeMode(mode) } },
                            label = { Text(mode.label) }
                        )
                    }
                }

                Spacer(Modifier.height(NexoraSpacing.sm))
                Text("Visual Quality Tier", style = MaterialTheme.typography.labelMedium)
                Row(horizontalArrangement = Arrangement.spacedBy(NexoraSpacing.sm)) {
                    VisualQualityTier.entries.forEach { tier ->
                        FilterChip(
                            selected = settings.qualityTier == tier,
                            onClick = { scope.launch { settingsRepository.setQualityTier(tier) } },
                            label = { Text(tier.label) }
                        )
                    }
                }
                Text(
                    text = settings.qualityTier.summary,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )

                Spacer(Modifier.height(NexoraSpacing.sm))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text("Reduced Motion", style = MaterialTheme.typography.bodyMedium)
                        Text(
                            "Disables AGSL specular shader passes and nonessential animations",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Switch(
                        checked = settings.reducedMotion,
                        onCheckedChange = { scope.launch { settingsRepository.setReducedMotion(it) } }
                    )
                }
            }
        }

        // SecurityCore Diagnostics (Android Keystore AES-256-GCM round-trip self-test)
        item {
            NexoraCleanCard {
                NexoraSectionHeader(
                    title = "SecurityCore Diagnostics",
                    subtitle = "Foundational Keystore & boundary checks (full Vault arrives in Milestone 8)"
                )
                Spacer(Modifier.height(NexoraSpacing.sm))
                Text(
                    text = "Android Keystore available: ${cryptoEngine.isHardwareBackedAvailable()}",
                    style = MaterialTheme.typography.bodySmall
                )
                Text(
                    text = "Audit decisions recorded: ${auditEntries.size}",
                    style = MaterialTheme.typography.bodySmall
                )
                Text(
                    text = "Last crypto test: $cryptoTestStatus",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Spacer(Modifier.height(NexoraSpacing.sm))
                Button(
                    onClick = {
                        scope.launch {
                            cryptoTestStatus = "Running AES-256-GCM round-trip..."
                            val result = withContext(Dispatchers.Default) {
                                val probe = "nexora-keystore-probe".toByteArray(Charsets.UTF_8)
                                when (val enc = cryptoEngine.encrypt(AndroidKeystoreCryptoEngine.DIAGNOSTIC_SELF_TEST_ALIAS, probe)) {
                                    is CryptoResult.Failure -> "Encrypt failed: ${enc.reason}"
                                    is CryptoResult.Success -> {
                                        when (val dec = cryptoEngine.decrypt(enc.data)) {
                                            is CryptoResult.Failure -> "Decrypt failed: ${dec.reason}"
                                            is CryptoResult.Success -> {
                                                val ok = dec.data.contentEquals(probe)
                                                if (ok) "PASSED (AES-256-GCM, 12-byte random IV)" else "Mismatch"
                                            }
                                        }
                                    }
                                }
                            }
                            confirmationGate.recordDecision(
                                capability = NexoraCapability.BIOMETRIC_AUTH,
                                actionSummary = "Keystore AES-GCM diagnostic check",
                                decision = PermissionDecision.ALLOW_ONCE
                            )
                            cryptoTestStatus = result
                        }
                    },
                    shape = RoundedCornerShape(NexoraRadius.control),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text("Run Keystore AES-GCM Self-Test")
                }
            }
        }

        // StorageCore & ResourceCore Summary
        item {
            NexoraCleanCard {
                NexoraSectionHeader("StorageCore & ResourceCore", "Active runtime diagnostics")
                Spacer(Modifier.height(NexoraSpacing.sm))
                Text("SQLite Schema Version: v${fileRepository.schemaVersion()}", style = MaterialTheme.typography.bodySmall)
                Text("Registered Caches: ${snapshot.registeredCacheCount}", style = MaterialTheme.typography.bodySmall)
                Text("Power Save Mode: ${snapshot.measured.isPowerSaveMode}", style = MaterialTheme.typography.bodySmall)
            }
        }
    }
}
