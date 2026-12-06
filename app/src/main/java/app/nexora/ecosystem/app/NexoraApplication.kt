package app.nexora.ecosystem.app

import android.app.Application
import android.content.ComponentCallbacks2
import android.os.Process
import app.nexora.ecosystem.core.resource.MemoryPressureLevel
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

class NexoraApplication : Application() {
    lateinit var container: AppContainer
        private set

    private val appScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    override fun onCreate() {
        // Isolated processes cannot access app storage safely; exit early.
        if (Process.isIsolated()) {
            return
        }
        super.onCreate()
        container = AppContainer(this)
        appScope.launch {
            container.sqliteFileRepository.refresh()
        }
    }

    @Suppress("DEPRECATION")
    override fun onTrimMemory(level: Int) {
        super.onTrimMemory(level)
        if (!::container.isInitialized) return
        val pressure = when {
            level >= ComponentCallbacks2.TRIM_MEMORY_COMPLETE -> MemoryPressureLevel.CRITICAL
            level >= ComponentCallbacks2.TRIM_MEMORY_RUNNING_CRITICAL -> MemoryPressureLevel.CRITICAL
            level >= ComponentCallbacks2.TRIM_MEMORY_RUNNING_LOW -> MemoryPressureLevel.HIGH
            level >= ComponentCallbacks2.TRIM_MEMORY_UI_HIDDEN -> MemoryPressureLevel.MODERATE
            else -> return
        }
        appScope.launch {
            container.resourceCoordinator.onMemoryPressure(pressure)
        }
    }
}
