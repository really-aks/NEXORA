package app.nexora.ecosystem.core.data

enum class ThemeMode(val label: String) {
    DARK("Dark"),
    LIGHT("Light"),
    SYSTEM("System")
}

enum class VisualQualityTier(val label: String, val summary: String) {
    ULTRA_GLASS("Ultra Glass", "Liquid Glass surfaces + specular depth"),
    BALANCED("Balanced", "Restrained translucency tuned for high FPS"),
    CLEAN_ECO("Clean Eco", "Crisp flat surfaces for maximum battery life")
}

data class AppSettings(
    val themeMode: ThemeMode = ThemeMode.DARK,
    val qualityTier: VisualQualityTier = VisualQualityTier.BALANCED,
    val reducedMotion: Boolean = false
)

data class FileMetadataRecord(
    val id: String,
    val uriString: String,
    val displayName: String,
    val mimeType: String,
    val sizeBytes: Long,
    val lastModifiedEpochMs: Long,
    val addedEpochMs: Long,
    val studioTag: String = "general",
    val checksumSha256: String? = null
)

enum class StorageErrorCode {
    INVALID_INPUT,
    IO_FAILURE,
    MIGRATION_FAILURE,
    NOT_FOUND
}

sealed interface StorageResult<out T> {
    data class Success<T>(val data: T) : StorageResult<T>
    data class Error(
        val code: StorageErrorCode,
        val message: String,
        val cause: Throwable? = null
    ) : StorageResult<Nothing>
}

data class SchemaMigration(
    val fromVersion: Int,
    val toVersion: Int,
    val description: String,
    val sqlStatements: List<String>
) {
    init {
        require(toVersion == fromVersion + 1) {
            "Migrations must increment by exactly 1 version ($fromVersion -> $toVersion)"
        }
    }
}

object NexoraSchema {
    const val CURRENT_VERSION: Int = 1

    val initialCreateStatements: List<String> = listOf(
        """
        CREATE TABLE IF NOT EXISTS app_meta (
            meta_key TEXT PRIMARY KEY NOT NULL,
            meta_value TEXT NOT NULL,
            updated_at_ms INTEGER NOT NULL
        )
        """.trimIndent(),
        """
        CREATE TABLE IF NOT EXISTS file_metadata (
            id TEXT PRIMARY KEY NOT NULL,
            uri_string TEXT NOT NULL UNIQUE,
            display_name TEXT NOT NULL,
            mime_type TEXT NOT NULL,
            size_bytes INTEGER NOT NULL,
            last_modified_ms INTEGER NOT NULL,
            added_at_ms INTEGER NOT NULL,
            studio_tag TEXT NOT NULL,
            checksum_sha256 TEXT
        )
        """.trimIndent(),
        "CREATE INDEX IF NOT EXISTS idx_file_metadata_name ON file_metadata(display_name)",
        "CREATE INDEX IF NOT EXISTS idx_file_metadata_added ON file_metadata(added_at_ms DESC)"
    )

    // Explicit future migrations will be appended here as schema versions evolve.
    val migrations: List<SchemaMigration> = emptyList()
}

/**
 * Validates and builds an ordered, gap-free SQL migration path between schema versions.
 */
object SchemaMigrationPlanner {
    fun plan(
        fromVersion: Int,
        toVersion: Int,
        available: List<SchemaMigration>
    ): StorageResult<List<SchemaMigration>> {
        if (fromVersion < 1 || toVersion < 1) {
            return StorageResult.Error(StorageErrorCode.MIGRATION_FAILURE, "Schema versions must be >= 1")
        }
        if (toVersion < fromVersion) {
            return StorageResult.Error(
                StorageErrorCode.MIGRATION_FAILURE,
                "Schema downgrade from v$fromVersion to v$toVersion is not allowed"
            )
        }
        if (fromVersion == toVersion) {
            return StorageResult.Success(emptyList())
        }

        val byStart = available.associateBy { it.fromVersion }
        val steps = mutableListOf<SchemaMigration>()
        var cursor = fromVersion
        while (cursor < toVersion) {
            val step = byStart[cursor]
                ?: return StorageResult.Error(
                    StorageErrorCode.MIGRATION_FAILURE,
                    "Missing migration step from v$cursor to v${cursor + 1}"
                )
            steps.add(step)
            cursor = step.toVersion
        }
        return StorageResult.Success(steps)
    }
}
