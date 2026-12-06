package app.nexora.ecosystem.core.resource

import android.app.ActivityManager
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.BatteryManager
import android.os.Debug
import android.os.Environment
import android.os.PowerManager
import android.os.StatFs

class AndroidSystemTelemetryProvider(
    private val context: Context
) : SystemTelemetryProvider {

    override fun sample(): MeasuredSystemTelemetry {
        val runtime = Runtime.getRuntime()
        val heapUsedMb = ((runtime.totalMemory() - runtime.freeMemory()) / BYTES_PER_MB).coerceAtLeast(0L)
        val heapMaxMb = (runtime.maxMemory() / BYTES_PER_MB).coerceAtLeast(1L)

        val pssMb = runCatching { Debug.getPss() / 1024L }.getOrNull()

        val memInfo = runCatching {
            val am = context.getSystemService(Context.ACTIVITY_SERVICE) as? ActivityManager
            val mi = ActivityManager.MemoryInfo()
            if (am != null) {
                am.getMemoryInfo(mi)
                (mi.availMem / BYTES_PER_MB) to (mi.totalMem / BYTES_PER_MB)
            } else null
        }.getOrNull()

        val storageGb = runCatching {
            val stat = StatFs(Environment.getDataDirectory().path)
            val free = stat.availableBytes.toDouble() / BYTES_PER_GB
            val total = stat.totalBytes.toDouble() / BYTES_PER_GB
            free.toFloat() to total.toFloat()
        }.getOrNull()

        val battery = runCatching {
            val intent = context.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
            val level = intent?.getIntExtra(BatteryManager.EXTRA_LEVEL, -1) ?: -1
            val scale = intent?.getIntExtra(BatteryManager.EXTRA_SCALE, 100) ?: 100
            val status = intent?.getIntExtra(BatteryManager.EXTRA_STATUS, -1) ?: -1
            val pct = if (level >= 0 && scale > 0) (level * 100) / scale else null
            val charging = status == BatteryManager.BATTERY_STATUS_CHARGING || status == BatteryManager.BATTERY_STATUS_FULL
            pct to charging
        }.getOrNull()

        val pm = context.getSystemService(Context.POWER_SERVICE) as? PowerManager
        val powerSave = runCatching { pm?.isPowerSaveMode == true }.getOrDefault(false)
        val thermal = runCatching {
            when (pm?.currentThermalStatus) {
                PowerManager.THERMAL_STATUS_NONE, PowerManager.THERMAL_STATUS_LIGHT -> ThermalStatusLevel.NOMINAL
                PowerManager.THERMAL_STATUS_MODERATE -> ThermalStatusLevel.MODERATE
                PowerManager.THERMAL_STATUS_SEVERE -> ThermalStatusLevel.SEVERE
                PowerManager.THERMAL_STATUS_CRITICAL,
                PowerManager.THERMAL_STATUS_EMERGENCY,
                PowerManager.THERMAL_STATUS_SHUTDOWN -> ThermalStatusLevel.CRITICAL
                else -> ThermalStatusLevel.UNAVAILABLE
            }
        }.getOrDefault(ThermalStatusLevel.UNAVAILABLE)

        return MeasuredSystemTelemetry(
            javaHeapUsedMb = heapUsedMb,
            javaHeapMaxMb = heapMaxMb,
            processPssMb = pssMb,
            deviceAvailableRamMb = memInfo?.first,
            deviceTotalRamMb = memInfo?.second,
            internalStorageFreeGb = storageGb?.first,
            internalStorageTotalGb = storageGb?.second,
            batteryPercent = battery?.first,
            isCharging = battery?.second,
            isPowerSaveMode = powerSave,
            thermalStatus = thermal,
            sampledAtEpochMs = System.currentTimeMillis()
        )
    }

    companion object {
        private const val BYTES_PER_MB = 1024L * 1024L
        private const val BYTES_PER_GB = 1024.0 * 1024.0 * 1024.0
    }
}
