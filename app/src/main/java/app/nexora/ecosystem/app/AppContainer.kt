package app.nexora.ecosystem.app

import android.content.Context
import app.nexora.ecosystem.core.data.AppSettingsRepository
import app.nexora.ecosystem.core.data.DataStoreSettingsRepository
import app.nexora.ecosystem.core.data.FileMetadataRepository
import app.nexora.ecosystem.core.data.NexoraSqliteOpenHelper
import app.nexora.ecosystem.core.data.SqliteFileMetadataRepository
import app.nexora.ecosystem.core.nav.TypedEventBus
import app.nexora.ecosystem.core.resource.AndroidSystemTelemetryProvider
import app.nexora.ecosystem.core.resource.DefaultResourceCoordinator
import app.nexora.ecosystem.core.resource.ResourceCoordinator
import app.nexora.ecosystem.core.security.AndroidKeystoreCryptoEngine
import app.nexora.ecosystem.core.security.CryptoEngine
import app.nexora.ecosystem.core.security.SecurityConfirmationGate

/**
 * Single application composition root connecting NEXORA Core services.
 * Avoids heavyweight DI frameworks while keeping strict dependency inversion.
 */
class AppContainer(appContext: Context) {
    private val telemetryProvider = AndroidSystemTelemetryProvider(appContext)
    private val sqliteHelper = NexoraSqliteOpenHelper(appContext)

    val resourceCoordinator: ResourceCoordinator = DefaultResourceCoordinator(telemetryProvider)
    val cryptoEngine: CryptoEngine = AndroidKeystoreCryptoEngine()
    val confirmationGate: SecurityConfirmationGate = SecurityConfirmationGate()
    val settingsRepository: AppSettingsRepository = DataStoreSettingsRepository(appContext)
    val sqliteFileRepository: SqliteFileMetadataRepository = SqliteFileMetadataRepository(sqliteHelper)
    val fileMetadataRepository: FileMetadataRepository = sqliteFileRepository
    val eventBus: TypedEventBus = TypedEventBus()
}
