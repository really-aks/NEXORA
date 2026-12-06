package app.nexora.ecosystem.feature.search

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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import app.nexora.ecosystem.core.data.FileMetadataRecord
import app.nexora.ecosystem.core.data.FileMetadataRepository
import app.nexora.ecosystem.core.data.StorageResult
import app.nexora.ecosystem.core.nav.NexoraDestination
import app.nexora.ecosystem.ui.components.NexoraCleanCard
import app.nexora.ecosystem.ui.components.NexoraEmptyState
import app.nexora.ecosystem.ui.components.NexoraErrorState
import app.nexora.ecosystem.ui.components.NexoraLoadingState
import app.nexora.ecosystem.ui.theme.NexoraRadius
import app.nexora.ecosystem.ui.theme.NexoraSpacing
import kotlinx.coroutines.launch
import java.util.UUID

@Composable
fun SearchScreen(
    fileRepository: FileMetadataRepository,
    onNavigate: (NexoraDestination) -> Unit
) {
    val scope = rememberCoroutineScope()
    var query by remember { mutableStateOf("") }
    var isLoading by remember { mutableStateOf(true) }
    var errorMessage by remember { mutableStateOf<String?>(null) }
    var results by remember { mutableStateOf<List<FileMetadataRecord>>(emptyList()) }

    suspend fun runSearch(term: String) {
        isLoading = true
        errorMessage = null
        when (val res = fileRepository.search(term)) {
            is StorageResult.Success -> results = res.data
            is StorageResult.Error -> errorMessage = res.message
        }
        isLoading = false
    }

    LaunchedEffect(query) {
        runSearch(query)
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(horizontal = NexoraSpacing.lg, vertical = NexoraSpacing.md),
        verticalArrangement = Arrangement.spacedBy(NexoraSpacing.md)
    ) {
        item {
            Column {
                Text("Universal Search", style = MaterialTheme.typography.headlineLarge)
                Spacer(Modifier.height(NexoraSpacing.xs))
                Text(
                    text = "Backed by StorageCore SQLite (schema v${fileRepository.schemaVersion()}). Full device SAF indexing connects in Milestone 4.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }

        item {
            OutlinedTextField(
                value = query,
                onValueChange = { query = it },
                placeholder = { Text("Search indexed file metadata...") },
                leadingIcon = { Icon(Icons.Rounded.Search, contentDescription = null) },
                singleLine = true,
                shape = RoundedCornerShape(NexoraRadius.control),
                modifier = Modifier.fillMaxWidth()
            )
        }

        item {
            Button(
                onClick = {
                    scope.launch {
                        val now = System.currentTimeMillis()
                        val sample = FileMetadataRecord(
                            id = "rec-${UUID.randomUUID().toString().take(8)}",
                            uriString = "content://nexora.local/sample/$now",
                            displayName = "nexora_note_${now % 10000}.md",
                            mimeType = "text/markdown",
                            sizeBytes = 2048L,
                            lastModifiedEpochMs = now,
                            addedEpochMs = now,
                            studioTag = "documents"
                        )
                        when (val write = fileRepository.upsert(sample)) {
                            is StorageResult.Success -> runSearch(query)
                            is StorageResult.Error -> errorMessage = write.message
                        }
                    }
                },
                shape = RoundedCornerShape(NexoraRadius.control),
                modifier = Modifier.fillMaxWidth()
            ) {
                Icon(Icons.Rounded.Add, contentDescription = null)
                Text("Persist Sample Metadata Record (SQLite Test)")
            }
        }

        if (isLoading) {
            item { NexoraLoadingState("Querying local metadata store...") }
        } else if (errorMessage != null) {
            item {
                NexoraErrorState(
                    title = "Storage Query Failed",
                    message = errorMessage!!,
                    retryLabel = "Retry",
                    onRetry = { scope.launch { runSearch(query) } }
                )
            }
        } else if (results.isEmpty()) {
            item {
                NexoraEmptyState(
                    title = if (query.isBlank()) "No indexed files yet" else "No matches for \"$query\"",
                    description = "Use the button above to test SQLite persistence, or wait for Universal Files indexing in Milestone 4.",
                    actionLabel = "Go to Settings",
                    onAction = { onNavigate(NexoraDestination.SETTINGS) }
                )
            }
        } else {
            items(results, key = { it.id }) { item ->
                NexoraCleanCard {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(item.displayName, style = MaterialTheme.typography.titleMedium)
                            Text(
                                "${item.mimeType} • ${item.sizeBytes} bytes • tag: ${item.studioTag}",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        IconButton(
                            onClick = {
                                scope.launch {
                                    fileRepository.deleteById(item.id)
                                    runSearch(query)
                                }
                            }
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.DeleteOutline,
                                contentDescription = "Delete metadata record",
                                tint = MaterialTheme.colorScheme.error
                            )
                        }
                    }
                }
            }
        }
    }
}
