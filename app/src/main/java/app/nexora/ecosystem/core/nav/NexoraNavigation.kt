package app.nexora.ecosystem.core.nav

import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.asSharedFlow

/**
 * The five confirmed top-level navigation destinations for NEXORA V1.0.
 * The Universal Command Center is intentionally NOT a sixth destination; it opens globally as a modal sheet.
 */
enum class NexoraDestination(val route: String, val label: String) {
    HOME("home", "Home"),
    STUDIOS("studios", "Studios"),
    SEARCH("search", "Search"),
    AI("ai", "AI"),
    SETTINGS("settings", "Settings")
}

enum class StudioAvailability(val label: String) {
    FOUNDATION_ONLY("Foundation Active"),
    PLANNED("Planned")
}

data class StudioCatalogItem(
    val id: String,
    val title: String,
    val subtitle: String,
    val targetMilestone: String,
    val availability: StudioAvailability
)

object NexoraStudioCatalog {
    val entries: List<StudioCatalogItem> = listOf(
        StudioCatalogItem("intelligence", "Intelligence Studio", "Local AI runtime, RAG & guarded tools", "Milestone 5", StudioAvailability.PLANNED),
        StudioCatalogItem("files", "Universal Files Studio", "SAF storage explorer, indexing & archive tools", "Milestone 4", StudioAvailability.PLANNED),
        StudioCatalogItem("documents", "Documents Studio", "PDF reader/editor & offline document formats", "Milestone 4", StudioAvailability.PLANNED),
        StudioCatalogItem("media", "Media Studio", "Music, video & photo playback and processing", "Milestone 6", StudioAvailability.PLANNED),
        StudioCatalogItem("automation", "Automation Studio", "Routines, visual workflows & event triggers", "Milestone 7", StudioAvailability.PLANNED),
        StudioCatalogItem("private", "Private Studio", "Keystore-backed encrypted notes & files vault", "Milestone 8", StudioAvailability.PLANNED),
        StudioCatalogItem("device", "Device Studio", "Hardware diagnostics, sensors, IR & Shizuku", "Milestone 7", StudioAvailability.PLANNED),
        StudioCatalogItem("connect", "Connect Studio", "Encrypted LAN pairing, sync, SMB & WebDAV", "Milestone 8", StudioAvailability.PLANNED),
        StudioCatalogItem("create", "Create Studio", "Sandboxed Mini-App Forge & custom widgets", "Milestone 9", StudioAvailability.PLANNED)
    )
}

data class CommandExecutionRecord(
    val id: String,
    val commandTitle: String,
    val resultMessage: String,
    val succeeded: Boolean,
    val timestampEpochMs: Long
)

sealed interface NexoraEvent {
    data class NavigateTo(val destination: NexoraDestination) : NexoraEvent
    data class StatusBanner(val message: String, val isError: Boolean = false) : NexoraEvent
}

class TypedEventBus {
    private val _events = MutableSharedFlow<NexoraEvent>(extraBufferCapacity = 16)
    val events: SharedFlow<NexoraEvent> = _events.asSharedFlow()

    fun emit(event: NexoraEvent) {
        _events.tryEmit(event)
    }
}
