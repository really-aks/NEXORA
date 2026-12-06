package app.nexora.ecosystem.core.resource

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.util.UUID

/**
 * Central NEXORA Resource Coordinator.
 * Coordinates leases, soft memory/concurrency budgets, cache trimming under pressure,
 * and observable diagnostics across all studios.
 */
interface ResourceCoordinator {
    val snapshot: StateFlow<ResourceSnapshot>

    suspend fun acquireLease(request: ResourceLeaseRequest): ResourceLeaseResult
    suspend fun releaseLease(leaseId: String): Boolean

    /**
     * Executes [block] while holding a resource lease, guaranteeing lease release
     * on normal completion, thrown exceptions, and coroutine cancellation.
     */
    suspend fun <T> withLease(
        request: ResourceLeaseRequest,
        block: suspend (ResourceLease) -> T
    ): LeaseExecutionResult<T>

    suspend fun registerCache(cache: CacheTrimmable)
    suspend fun unregisterCache(cacheId: String)
    suspend fun onMemoryPressure(level: MemoryPressureLevel): CacheTrimSummary
    suspend fun refreshTelemetry(): MeasuredSystemTelemetry
    suspend fun findStaleLeases(maxAgeMs: Long): List<ResourceLease>
}

sealed interface LeaseExecutionResult<out T> {
    data class Completed<T>(val value: T) : LeaseExecutionResult<T>
    data class Denied(val reason: String) : LeaseExecutionResult<Nothing>
}

class DefaultResourceCoordinator(
    private val telemetryProvider: SystemTelemetryProvider,
    private val initialBudget: ResourceBudget = ResourceBudget(),
    private val clockMs: () -> Long = { System.currentTimeMillis() }
) : ResourceCoordinator {

    private val mutex = Mutex()
    private val activeLeases = linkedMapOf<String, ResourceLease>()
    private val registeredCaches = linkedMapOf<String, CacheTrimmable>()

    private var currentBudget: ResourceBudget = initialBudget
    private var currentPressure: MemoryPressureLevel = MemoryPressureLevel.NORMAL
    private var totalAcquired: Long = 0L
    private var totalDenied: Long = 0L
    private var totalReleased: Long = 0L
    private var lastTrim: CacheTrimSummary? = null
    private var lastMeasured: MeasuredSystemTelemetry = telemetryProvider.sample()

    private val _snapshot = MutableStateFlow(buildSnapshotLocked())
    override val snapshot: StateFlow<ResourceSnapshot> = _snapshot.asStateFlow()

    override suspend fun acquireLease(request: ResourceLeaseRequest): ResourceLeaseResult = mutex.withLock {
        val denial = evaluateBudgetDenialLocked(request)
        if (denial != null) {
            totalDenied++
            _snapshot.value = buildSnapshotLocked()
            return@withLock ResourceLeaseResult.Denied(denial)
        }

        val lease = ResourceLease(
            id = "lease-${UUID.randomUUID().toString().take(8)}",
            owner = request.owner,
            kind = request.kind,
            priority = request.priority,
            estimatedMemoryMb = request.estimatedMemoryMb,
            reason = request.reason,
            acquiredAtEpochMs = clockMs()
        )
        activeLeases[lease.id] = lease
        totalAcquired++
        _snapshot.value = buildSnapshotLocked()
        ResourceLeaseResult.Acquired(lease)
    }

    override suspend fun releaseLease(leaseId: String): Boolean = mutex.withLock {
        val removed = activeLeases.remove(leaseId) != null
        if (removed) {
            totalReleased++
            _snapshot.value = buildSnapshotLocked()
        }
        removed
    }

    override suspend fun <T> withLease(
        request: ResourceLeaseRequest,
        block: suspend (ResourceLease) -> T
    ): LeaseExecutionResult<T> {
        return when (val acquired = acquireLease(request)) {
            is ResourceLeaseResult.Denied -> LeaseExecutionResult.Denied(acquired.reason)
            is ResourceLeaseResult.Acquired -> {
                try {
                    val output = block(acquired.lease)
                    LeaseExecutionResult.Completed(output)
                } catch (ce: CancellationException) {
                    throw ce
                } finally {
                    withContext(NonCancellable) {
                        releaseLease(acquired.lease.id)
                    }
                }
            }
        }
    }

    override suspend fun registerCache(cache: CacheTrimmable) {
        mutex.withLock {
            registeredCaches[cache.cacheId] = cache
            _snapshot.value = buildSnapshotLocked()
        }
    }

    override suspend fun unregisterCache(cacheId: String) {
        mutex.withLock {
            registeredCaches.remove(cacheId)
            _snapshot.value = buildSnapshotLocked()
        }
    }

    override suspend fun onMemoryPressure(level: MemoryPressureLevel): CacheTrimSummary {
        val cachesSnapshot = mutex.withLock {
            currentPressure = level
            registeredCaches.values.toList()
        }

        var reclaimed = 0L
        var trimmedCount = 0
        for (cache in cachesSnapshot) {
            val bytes = runCatching { cache.trim(level).coerceAtLeast(0L) }.getOrDefault(0L)
            reclaimed += bytes
            trimmedCount++
        }

        val summary = CacheTrimSummary(
            triggeredLevel = level,
            cachesTrimmed = trimmedCount,
            estimatedBytesReclaimed = reclaimed,
            occurredAtEpochMs = clockMs()
        )

        mutex.withLock {
            lastTrim = summary
            lastMeasured = telemetryProvider.sample()
            _snapshot.value = buildSnapshotLocked()
        }
        return summary
    }

    override suspend fun refreshTelemetry(): MeasuredSystemTelemetry {
        val fresh = telemetryProvider.sample()
        mutex.withLock {
            lastMeasured = fresh
            if (currentPressure != MemoryPressureLevel.CRITICAL) {
                currentPressure = derivePressureFromTelemetry(fresh)
            }
            _snapshot.value = buildSnapshotLocked()
        }
        return fresh
    }

    override suspend fun findStaleLeases(maxAgeMs: Long): List<ResourceLease> = mutex.withLock {
        val now = clockMs()
        activeLeases.values.filter { now - it.acquiredAtEpochMs >= maxAgeMs }
    }

    private fun evaluateBudgetDenialLocked(request: ResourceLeaseRequest): String? {
        if (currentPressure == MemoryPressureLevel.CRITICAL &&
            request.priority.rank <= ResourcePriority.BACKGROUND_INDEX.rank
        ) {
            return "Denied under CRITICAL memory pressure for ${request.priority.label} work"
        }

        val effectiveMemLimit = when (currentPressure) {
            MemoryPressureLevel.NORMAL -> currentBudget.softLeasedMemoryLimitMb
            MemoryPressureLevel.MODERATE -> (currentBudget.softLeasedMemoryLimitMb * 85) / 100
            MemoryPressureLevel.HIGH -> (currentBudget.softLeasedMemoryLimitMb * 65) / 100
            MemoryPressureLevel.CRITICAL -> (currentBudget.softLeasedMemoryLimitMb * 45) / 100
        }.coerceAtLeast(32)

        val currentLeasedMb = activeLeases.values.sumOf { it.estimatedMemoryMb }
        if (request.estimatedMemoryMb > 0 && currentLeasedMb + request.estimatedMemoryMb > effectiveMemLimit) {
            return "Estimated memory budget exceeded (${currentLeasedMb + request.estimatedMemoryMb} MB > $effectiveMemLimit MB soft limit)"
        }

        when (request.kind) {
            ResourceKind.CPU_WORK -> {
                val activeCpu = activeLeases.values.count { it.kind == ResourceKind.CPU_WORK }
                if (activeCpu >= currentBudget.maxConcurrentCpuSlots) {
                    return "CPU concurrency limit reached ($activeCpu/${currentBudget.maxConcurrentCpuSlots})"
                }
            }
            ResourceKind.STORAGE_IO -> {
                val activeIo = activeLeases.values.count { it.kind == ResourceKind.STORAGE_IO }
                if (activeIo >= currentBudget.maxConcurrentStorageIoSlots) {
                    return "Storage I/O slot limit reached ($activeIo/${currentBudget.maxConcurrentStorageIoSlots})"
                }
            }
            ResourceKind.AI_MODEL_SLOT -> {
                val activeAi = activeLeases.values.count { it.kind == ResourceKind.AI_MODEL_SLOT }
                if (activeAi >= currentBudget.maxConcurrentAiModelSlots) {
                    return "AI model slot already occupied ($activeAi/${currentBudget.maxConcurrentAiModelSlots})"
                }
            }
            ResourceKind.MEMORY, ResourceKind.MEDIA_DECODE -> Unit
        }
        return null
    }

    private fun derivePressureFromTelemetry(t: MeasuredSystemTelemetry): MemoryPressureLevel {
        val avail = t.deviceAvailableRamMb
        val heapRatio = if (t.javaHeapMaxMb > 0L) t.javaHeapUsedMb.toFloat() / t.javaHeapMaxMb else 0f
        return when {
            (avail != null && avail < 400L) || heapRatio >= 0.90f -> MemoryPressureLevel.CRITICAL
            (avail != null && avail < 900L) || heapRatio >= 0.78f -> MemoryPressureLevel.HIGH
            (avail != null && avail < 1500L) || heapRatio >= 0.65f -> MemoryPressureLevel.MODERATE
            else -> MemoryPressureLevel.NORMAL
        }
    }

    private fun buildSnapshotLocked(): ResourceSnapshot {
        val leases = activeLeases.values.toList()
        return ResourceSnapshot(
            measured = lastMeasured,
            budget = currentBudget,
            pressureLevel = currentPressure,
            activeLeases = leases,
            estimatedLeasedMemoryMb = leases.sumOf { it.estimatedMemoryMb },
            registeredCacheCount = registeredCaches.size,
            totalAcquiredCount = totalAcquired,
            totalDeniedCount = totalDenied,
            totalReleasedCount = totalReleased,
            lastTrimSummary = lastTrim
        )
    }
}
