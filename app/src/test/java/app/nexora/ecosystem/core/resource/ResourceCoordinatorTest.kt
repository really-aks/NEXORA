package app.nexora.ecosystem.core.resource

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ResourceCoordinatorTest {

    private class FakeTelemetryProvider(
        private var availRamMb: Long = 3200L,
        private var heapUsedMb: Long = 64L
    ) : SystemTelemetryProvider {
        override fun sample(): MeasuredSystemTelemetry = MeasuredSystemTelemetry(
            javaHeapUsedMb = heapUsedMb,
            javaHeapMaxMb = 512L,
            processPssMb = 110L,
            deviceAvailableRamMb = availRamMb,
            deviceTotalRamMb = 8192L,
            internalStorageFreeGb = 42.5f,
            internalStorageTotalGb = 128.0f,
            batteryPercent = 80,
            isCharging = false,
            isPowerSaveMode = false,
            thermalStatus = ThermalStatusLevel.NOMINAL,
            sampledAtEpochMs = 1_000L
        )
    }

    @Test
    fun acquireAndReleaseLeaseUpdatesSnapshotAccounting() = runTest {
        var now = 10_000L
        val coordinator = DefaultResourceCoordinator(
            telemetryProvider = FakeTelemetryProvider(),
            initialBudget = ResourceBudget(softLeasedMemoryLimitMb = 256),
            clockMs = { now }
        )

        val result = coordinator.acquireLease(
            ResourceLeaseRequest(
                owner = "UnitTest",
                kind = ResourceKind.CPU_WORK,
                priority = ResourcePriority.FOREGROUND_WORK,
                estimatedMemoryMb = 128,
                reason = "Index check"
            )
        )

        assertTrue(result is ResourceLeaseResult.Acquired)
        val lease = (result as ResourceLeaseResult.Acquired).lease
        assertEquals(1, coordinator.snapshot.value.activeLeases.size)
        assertEquals(128, coordinator.snapshot.value.estimatedLeasedMemoryMb)
        assertEquals(1L, coordinator.snapshot.value.totalAcquiredCount)

        val released = coordinator.releaseLease(lease.id)
        assertTrue(released)
        assertFalse(coordinator.releaseLease(lease.id)) // idempotent second release
        assertEquals(0, coordinator.snapshot.value.activeLeases.size)
        assertEquals(0, coordinator.snapshot.value.estimatedLeasedMemoryMb)
        assertEquals(1L, coordinator.snapshot.value.totalReleasedCount)
    }

    @Test
    fun deniesLeaseWhenMemoryOrAiSlotBudgetExceeded() = runTest {
        val coordinator = DefaultResourceCoordinator(
            telemetryProvider = FakeTelemetryProvider(),
            initialBudget = ResourceBudget(
                softLeasedMemoryLimitMb = 200,
                maxConcurrentAiModelSlots = 1
            )
        )

        val first = coordinator.acquireLease(
            ResourceLeaseRequest(
                owner = "AiEngine",
                kind = ResourceKind.AI_MODEL_SLOT,
                priority = ResourcePriority.FOREGROUND_WORK,
                estimatedMemoryMb = 150
            )
        )
        assertTrue(first is ResourceLeaseResult.Acquired)

        val secondAi = coordinator.acquireLease(
            ResourceLeaseRequest(
                owner = "SecondModel",
                kind = ResourceKind.AI_MODEL_SLOT,
                priority = ResourcePriority.FOREGROUND_WORK,
                estimatedMemoryMb = 10
            )
        )
        assertTrue(secondAi is ResourceLeaseResult.Denied)

        val overMem = coordinator.acquireLease(
            ResourceLeaseRequest(
                owner = "PdfRenderer",
                kind = ResourceKind.MEMORY,
                priority = ResourcePriority.FOREGROUND_WORK,
                estimatedMemoryMb = 80
            )
        )
        assertTrue(overMem is ResourceLeaseResult.Denied)
        assertEquals(2L, coordinator.snapshot.value.totalDeniedCount)
    }

    @Test
    fun withLeaseReleasesOnThrownException() = runTest {
        val coordinator = DefaultResourceCoordinator(FakeTelemetryProvider())
        val req = ResourceLeaseRequest(
            owner = "FailingTask",
            kind = ResourceKind.STORAGE_IO,
            priority = ResourcePriority.FOREGROUND_WORK,
            estimatedMemoryMb = 64
        )

        var caught = false
        try {
            coordinator.withLease(req) {
                assertEquals(1, coordinator.snapshot.value.activeLeases.size)
                throw IllegalStateException("Simulated disk error")
            }
        } catch (_: IllegalStateException) {
            caught = true
        }

        assertTrue(caught)
        assertEquals(0, coordinator.snapshot.value.activeLeases.size)
        assertEquals(1L, coordinator.snapshot.value.totalReleasedCount)
    }

    @Test
    fun withLeaseReleasesOnCoroutineCancellation() = runTest {
        val coordinator = DefaultResourceCoordinator(FakeTelemetryProvider())
        val req = ResourceLeaseRequest(
            owner = "CancellableTask",
            kind = ResourceKind.CPU_WORK,
            priority = ResourcePriority.BACKGROUND_INDEX,
            estimatedMemoryMb = 48
        )

        var entered = false
        var cancelled = false
        val job = launch {
            try {
                coordinator.withLease(req) {
                    entered = true
                    delay(10_000)
                }
            } catch (ce: CancellationException) {
                cancelled = true
                throw ce
            }
        }

        testScheduler.advanceTimeBy(100)
        assertTrue(entered)
        assertEquals(1, coordinator.snapshot.value.activeLeases.size)

        job.cancel()
        testScheduler.advanceUntilIdle()

        assertTrue(cancelled)
        assertEquals(0, coordinator.snapshot.value.activeLeases.size)
        assertEquals(1L, coordinator.snapshot.value.totalReleasedCount)
    }

    @Test
    fun memoryPressureTrimsRegisteredCachesAndBlocksBackgroundWorkUnderCritical() = runTest {
        val coordinator = DefaultResourceCoordinator(FakeTelemetryProvider())
        var trimmedLevel: MemoryPressureLevel? = null

        coordinator.registerCache(object : CacheTrimmable {
            override val cacheId: String = "thumb_cache"
            override fun trim(level: MemoryPressureLevel): Long {
                trimmedLevel = level
                return 4_096_000L
            }
        })

        val summary = coordinator.onMemoryPressure(MemoryPressureLevel.CRITICAL)
        assertEquals(MemoryPressureLevel.CRITICAL, trimmedLevel)
        assertEquals(1, summary.cachesTrimmed)
        assertEquals(4_096_000L, summary.estimatedBytesReclaimed)

        val bgAttempt = coordinator.acquireLease(
            ResourceLeaseRequest(
                owner = "Indexer",
                kind = ResourceKind.CPU_WORK,
                priority = ResourcePriority.BACKGROUND_INDEX,
                estimatedMemoryMb = 16
            )
        )
        assertTrue(bgAttempt is ResourceLeaseResult.Denied)
    }

    @Test
    fun staleLeaseDetectionIdentifiesLongHeldLeases() = runTest {
        var now = 1_000L
        val coordinator = DefaultResourceCoordinator(
            telemetryProvider = FakeTelemetryProvider(),
            clockMs = { now }
        )

        coordinator.acquireLease(
            ResourceLeaseRequest("LeakyOwner", ResourceKind.MEMORY, ResourcePriority.FOREGROUND_WORK, 16)
        )
        now = 65_000L

        val stale = coordinator.findStaleLeases(maxAgeMs = 30_000L)
        assertEquals(1, stale.size)
        assertEquals("LeakyOwner", stale.first().owner)
    }
}
