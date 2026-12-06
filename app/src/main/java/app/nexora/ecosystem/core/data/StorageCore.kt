package app.nexora.ecosystem.core.data

import android.content.ContentValues
import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import app.nexora.ecosystem.core.security.SecurityValidator
import app.nexora.ecosystem.core.security.ValidationResult
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withContext

interface FileMetadataRepository {
    val records: Flow<List<FileMetadataRecord>>
    suspend fun upsert(record: FileMetadataRecord): StorageResult<FileMetadataRecord>
    suspend fun search(query: String): StorageResult<List<FileMetadataRecord>>
    suspend fun deleteById(id: String): StorageResult<Boolean>
    suspend fun count(): StorageResult<Int>
    fun schemaVersion(): Int
}

interface AppSettingsRepository {
    val settings: Flow<AppSettings>
    suspend fun setThemeMode(mode: ThemeMode)
    suspend fun setQualityTier(tier: VisualQualityTier)
    suspend fun setReducedMotion(enabled: Boolean)
}

/**
 * Pure-Kotlin in-memory repository used for JVM unit tests and deterministic verification.
 */
class InMemoryFileMetadataRepository : FileMetadataRepository {
    private val items = linkedMapOf<String, FileMetadataRecord>()
    private val _records = MutableStateFlow<List<FileMetadataRecord>>(emptyList())
    override val records: Flow<List<FileMetadataRecord>> = _records.asStateFlow()

    override suspend fun upsert(record: FileMetadataRecord): StorageResult<FileMetadataRecord> {
        val nameCheck = SecurityValidator.validateFileName(record.displayName)
        if (nameCheck is ValidationResult.Rejected) {
            return StorageResult.Error(StorageErrorCode.INVALID_INPUT, nameCheck.reason)
        }
        if (record.uriString.isBlank() || record.sizeBytes < 0L) {
            return StorageResult.Error(StorageErrorCode.INVALID_INPUT, "Invalid URI or negative size")
        }
        // Maintain UNIQUE(uri_string) semantics
        val existingByUri = items.values.firstOrNull { it.uriString == record.uriString && it.id != record.id }
        if (existingByUri != null) {
            items.remove(existingByUri.id)
        }
        items[record.id] = record
        publish()
        return StorageResult.Success(record)
    }

    override suspend fun search(query: String): StorageResult<List<FileMetadataRecord>> {
        val q = query.trim().lowercase()
        val list = items.values
            .filter { q.isEmpty() || it.displayName.lowercase().contains(q) || it.studioTag.lowercase().contains(q) }
            .sortedByDescending { it.addedEpochMs }
        return StorageResult.Success(list)
    }

    override suspend fun deleteById(id: String): StorageResult<Boolean> {
        val existed = items.remove(id) != null
        publish()
        return if (existed) StorageResult.Success(true)
        else StorageResult.Error(StorageErrorCode.NOT_FOUND, "Record '$id' not found")
    }

    override suspend fun count(): StorageResult<Int> = StorageResult.Success(items.size)
    override fun schemaVersion(): Int = NexoraSchema.CURRENT_VERSION

    private fun publish() {
        _records.value = items.values.sortedByDescending { it.addedEpochMs }
    }
}

/**
 * Android SQLite engine using WAL mode, foreign keys, and explicit versioned migrations.
 * Contains ONLY foundational tables (app_meta, file_metadata).
 */
class NexoraSqliteOpenHelper(context: Context) : SQLiteOpenHelper(
    context.applicationContext,
    DATABASE_NAME,
    null,
    NexoraSchema.CURRENT_VERSION
) {
    override fun onConfigure(db: SQLiteDatabase) {
        super.onConfigure(db)
        db.setForeignKeyConstraintsEnabled(true)
        db.enableWriteAheadLogging()
    }

    override fun onCreate(db: SQLiteDatabase) {
        db.beginTransaction()
        try {
            NexoraSchema.initialCreateStatements.forEach { sql -> db.execSQL(sql) }
            val meta = ContentValues().apply {
                put("meta_key", "schema_created_version")
                put("meta_value", NexoraSchema.CURRENT_VERSION.toString())
                put("updated_at_ms", System.currentTimeMillis())
            }
            db.insertWithOnConflict("app_meta", null, meta, SQLiteDatabase.CONFLICT_REPLACE)
            db.setTransactionSuccessful()
        } finally {
            db.endTransaction()
        }
    }

    override fun onUpgrade(db: SQLiteDatabase, oldVersion: Int, newVersion: Int) {
        when (val plan = SchemaMigrationPlanner.plan(oldVersion, newVersion, NexoraSchema.migrations)) {
            is StorageResult.Error -> throw IllegalStateException(plan.message)
            is StorageResult.Success -> {
                db.beginTransaction()
                try {
                    plan.data.forEach { migration ->
                        migration.sqlStatements.forEach { stmt -> db.execSQL(stmt) }
                    }
                    db.setTransactionSuccessful()
                } finally {
                    db.endTransaction()
                }
            }
        }
    }

    companion object {
        const val DATABASE_NAME = "nexora_core.db"
    }
}

class SqliteFileMetadataRepository(
    private val dbHelper: NexoraSqliteOpenHelper
) : FileMetadataRepository {

    private val _records = MutableStateFlow<List<FileMetadataRecord>>(emptyList())
    override val records: Flow<List<FileMetadataRecord>> = _records.asStateFlow()

    suspend fun refresh() {
        val loaded = search("")
        if (loaded is StorageResult.Success) {
            _records.value = loaded.data
        }
    }

    override suspend fun upsert(record: FileMetadataRecord): StorageResult<FileMetadataRecord> {
        val nameCheck = SecurityValidator.validateFileName(record.displayName)
        if (nameCheck is ValidationResult.Rejected) {
            return StorageResult.Error(StorageErrorCode.INVALID_INPUT, nameCheck.reason)
        }
        if (record.uriString.isBlank() || record.sizeBytes < 0L) {
            return StorageResult.Error(StorageErrorCode.INVALID_INPUT, "Invalid URI or negative file size")
        }
        return withContext(Dispatchers.IO) {
            runCatching {
                val db = dbHelper.writableDatabase
                val values = ContentValues().apply {
                    put("id", record.id)
                    put("uri_string", record.uriString)
                    put("display_name", record.displayName)
                    put("mime_type", record.mimeType)
                    put("size_bytes", record.sizeBytes)
                    put("last_modified_ms", record.lastModifiedEpochMs)
                    put("added_at_ms", record.addedEpochMs)
                    put("studio_tag", record.studioTag)
                    put("checksum_sha256", record.checksumSha256)
                }
                db.insertWithOnConflict("file_metadata", null, values, SQLiteDatabase.CONFLICT_REPLACE)
                refreshLocked(db)
                record
            }.fold(
                onSuccess = { StorageResult.Success(it) },
                onFailure = { StorageResult.Error(StorageErrorCode.IO_FAILURE, it.localizedMessage ?: "SQLite write error", it) }
            )
        }
    }

    override suspend fun search(query: String): StorageResult<List<FileMetadataRecord>> {
        return withContext(Dispatchers.IO) {
            runCatching {
                val db = dbHelper.readableDatabase
                val clean = query.trim()
                val cursor = if (clean.isEmpty()) {
                    db.query("file_metadata", null, null, null, null, null, "added_at_ms DESC", "200")
                } else {
                    val like = "%$clean%"
                    db.query(
                        "file_metadata",
                        null,
                        "display_name LIKE ? OR studio_tag LIKE ? OR mime_type LIKE ?",
                        arrayOf(like, like, like),
                        null,
                        null,
                        "added_at_ms DESC",
                        "200"
                    )
                }
                val list = mutableListOf<FileMetadataRecord>()
                cursor.use { c ->
                    while (c.moveToNext()) {
                        list.add(
                            FileMetadataRecord(
                                id = c.getString(c.getColumnIndexOrThrow("id")),
                                uriString = c.getString(c.getColumnIndexOrThrow("uri_string")),
                                displayName = c.getString(c.getColumnIndexOrThrow("display_name")),
                                mimeType = c.getString(c.getColumnIndexOrThrow("mime_type")),
                                sizeBytes = c.getLong(c.getColumnIndexOrThrow("size_bytes")),
                                lastModifiedEpochMs = c.getLong(c.getColumnIndexOrThrow("last_modified_ms")),
                                addedEpochMs = c.getLong(c.getColumnIndexOrThrow("added_at_ms")),
                                studioTag = c.getString(c.getColumnIndexOrThrow("studio_tag")),
                                checksumSha256 = c.getString(c.getColumnIndexOrThrow("checksum_sha256"))
                            )
                        )
                    }
                }
                list
            }.fold(
                onSuccess = { StorageResult.Success(it) },
                onFailure = { StorageResult.Error(StorageErrorCode.IO_FAILURE, it.localizedMessage ?: "SQLite read error", it) }
            )
        }
    }

    override suspend fun deleteById(id: String): StorageResult<Boolean> {
        return withContext(Dispatchers.IO) {
            runCatching {
                val db = dbHelper.writableDatabase
                val rows = db.delete("file_metadata", "id = ?", arrayOf(id))
                refreshLocked(db)
                rows > 0
            }.fold(
                onSuccess = { deleted ->
                    if (deleted) StorageResult.Success(true)
                    else StorageResult.Error(StorageErrorCode.NOT_FOUND, "Record '$id' not found")
                },
                onFailure = { StorageResult.Error(StorageErrorCode.IO_FAILURE, it.localizedMessage ?: "SQLite delete error", it) }
            )
        }
    }

    override suspend fun count(): StorageResult<Int> {
        return withContext(Dispatchers.IO) {
            runCatching {
                val db = dbHelper.readableDatabase
                db.rawQuery("SELECT COUNT(*) FROM file_metadata", null).use { c ->
                    if (c.moveToFirst()) c.getInt(0) else 0
                }
            }.fold(
                onSuccess = { StorageResult.Success(it) },
                onFailure = { StorageResult.Error(StorageErrorCode.IO_FAILURE, it.localizedMessage ?: "SQLite count error", it) }
            )
        }
    }

    override fun schemaVersion(): Int = NexoraSchema.CURRENT_VERSION

    private fun refreshLocked(db: SQLiteDatabase) {
        val list = mutableListOf<FileMetadataRecord>()
        db.query("file_metadata", null, null, null, null, null, "added_at_ms DESC", "200").use { c ->
            while (c.moveToNext()) {
                list.add(
                    FileMetadataRecord(
                        id = c.getString(c.getColumnIndexOrThrow("id")),
                        uriString = c.getString(c.getColumnIndexOrThrow("uri_string")),
                        displayName = c.getString(c.getColumnIndexOrThrow("display_name")),
                        mimeType = c.getString(c.getColumnIndexOrThrow("mime_type")),
                        sizeBytes = c.getLong(c.getColumnIndexOrThrow("size_bytes")),
                        lastModifiedEpochMs = c.getLong(c.getColumnIndexOrThrow("last_modified_ms")),
                        addedEpochMs = c.getLong(c.getColumnIndexOrThrow("added_at_ms")),
                        studioTag = c.getString(c.getColumnIndexOrThrow("studio_tag")),
                        checksumSha256 = c.getString(c.getColumnIndexOrThrow("checksum_sha256"))
                    )
                )
            }
        }
        _records.value = list
    }
}

private val Context.nexoraSettingsStore: DataStore<Preferences> by preferencesDataStore(name = "nexora_settings")

class DataStoreSettingsRepository(private val context: Context) : AppSettingsRepository {
    private val keyTheme = stringPreferencesKey("theme_mode")
    private val keyQuality = stringPreferencesKey("quality_tier")
    private val keyReducedMotion = booleanPreferencesKey("reduced_motion")

    override val settings: Flow<AppSettings> = context.nexoraSettingsStore.data
        .catch { emit(androidx.datastore.preferences.core.emptyPreferences()) }
        .map { prefs ->
            val theme = prefs[keyTheme]?.let { runCatching { ThemeMode.valueOf(it) }.getOrNull() } ?: ThemeMode.DARK
            val quality = prefs[keyQuality]?.let { runCatching { VisualQualityTier.valueOf(it) }.getOrNull() } ?: VisualQualityTier.BALANCED
            val reduced = prefs[keyReducedMotion] ?: false
            AppSettings(themeMode = theme, qualityTier = quality, reducedMotion = reduced)
        }

    override suspend fun setThemeMode(mode: ThemeMode) {
        context.nexoraSettingsStore.edit { it[keyTheme] = mode.name }
    }

    override suspend fun setQualityTier(tier: VisualQualityTier) {
        context.nexoraSettingsStore.edit { it[keyQuality] = tier.name }
    }

    override suspend fun setReducedMotion(enabled: Boolean) {
        context.nexoraSettingsStore.edit { it[keyReducedMotion] = enabled }
    }
}
