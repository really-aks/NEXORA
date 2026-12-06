package app.nexora.ecosystem.core.resource

enum class ResourceKind(val displayName: String) {
    MEMORY("Memory"),
    CPU_WORK("CPU Slot"),
    STORAGE_IO("Storage I/O"),
    MEDIA_DECODE("Media Decode"),
    AI_MODEL_SLOT("AI Model Slot")
}

enum class ResourcePriority(val rank: Int, val label: String) {
    CRITICAL_UI(5, "Critical UI"),
    ACTIVE_PLAYBACK(4, "Active Playback"),
    FOREGROUND_WORK(3, "Foreground Work"),
    BACKGROUND_INDEX(2, "Background Index"),
    MAINTENANCE(1, "Maintenance")
}

enum class MemoryPressureLevel(val label: String) {
    NORMAL("Normal"),
    MODERATE("Moderate"),
    HIGH("High"),
    CRITICAL("Critical")
}

enum class ThermalStatusLevel(val label: String) {
    NOMINAL("Nominal"),
    MODERATE("Moderate"),
    SEVERE("Severe"),
    CRITICAL("Critical"),
    UNAVAILABLE("Unavailable")
}

data class ResourceBudget(
    val softLeasedMemoryLimitMb: Int = 512,
    val maxConcurrentCpuSlots: Int = 3,
    val maxConcurrentStorageIoSlots: Int = 2,
    val maxConcurrentAiModelSlots: Int = 1
) {
    init {
        require(softLeasedMemoryLimitMb > 0) { "softLeasedMemoryLimitMb must be positive" }
        require(maxConcurrentCpuSlots > 0) { "maxConcurrentCpuSlots must be positive" }
        require(maxConcurrentStorageIoSlots > 0) { "maxConcurrentStorageIoSlots must be positive" }
        require(maxConcurrentAiModelSlots > 0) { "maxConcurrentAiModelSlots must be positive" }
    }
}

data class ResourceLeaseRequest(
    val owner: String,
    val kind: ResourceKind,
    val priority: ResourcePriority,
    val estimatedMemoryMb: Int = 0,
    val reason: String = ""
) {
    init {
        require(owner.isNotBlank()) { "Lease owner must not be blank" }
        require(estimatedMemoryMb >= 0) { "estimatedMemoryMb must not be negative" }
    }
}

data class ResourceLease(
    val id: String,
    val owner: String,
    val kind: ResourceKind,
    val priority: ResourcePriority,
    val estimatedMemoryMb: Int,
    val reason: String,
    val acquiredAtEpochMs: Long
)

sealed interface ResourceLeaseResult {
    data class Acquired(val lease: ResourceLease) : ResourceLeaseResult
    data class Denied(val reason: String) : ResourceLeaseResult
}

/**
 * Measured device/process telemetry separated explicitly from coordinator estimates.
 * Fields are nullable when Android does not expose a reliable measurement.
 */
data class MeasuredSystemTelemetry(
    val javaHeapUsedMb: Long,
    val javaHeapMaxMb: Long,
    val processPssMb: Long?,
    val deviceAvailableRamMb: Long?,
    val deviceTotalRamMb: Long?,
    val internalStorageFreeGb: Float?,
    val internalStorageTotalGb: Float?,
    val batteryPercent: Int?,
    val isCharging: Boolean?,
    val isPowerSaveMode: Boolean,
    val thermalStatus: ThermalStatusLevel,
    val sampledAtEpochMs: Long
)

data class CacheTrimSummary(
    val triggeredLevel: MemoryPressureLevel,
    val cachesTrimmed: Int,
    val estimatedBytesReclaimed: Long,
    val occurredAtEpochMs: Long
)

data class ResourceSnapshot(
    val measured: MeasuredSystemTelemetry,
    val budget: ResourceBudget,
    val pressureLevel: MemoryPressureLevel,
    val activeLeases: List<ResourceLease>,
    val estimatedLeasedMemoryMb: Int,
    val registeredCacheCount: Int,
    val totalAcquiredCount: Long,
    val totalDeniedCount: Long,
    val totalReleasedCount: Long,
    val lastTrimSummary: CacheTrimSummary?
)

interface CacheTrimmable {
    val cacheId: String
    fun trim(level: MemoryPressureLevel): Long
}

interface SystemTelemetryProvider {
    fun sample(): MeasuredSystemTelemetry
}
