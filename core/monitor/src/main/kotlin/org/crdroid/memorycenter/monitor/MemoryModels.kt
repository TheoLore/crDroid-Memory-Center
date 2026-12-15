package org.crdroid.memorycenter.monitor

/** Qualitative memory pressure derived from Linux PSI and available RAM headroom. */
enum class MemoryPressureLevel {
    NOMINAL,
    MODERATE,
    HIGH,
    CRITICAL,
}

/** Process importance bucket mapped from ActivityManager.RunningAppProcessInfo. */
enum class ProcessImportanceBucket {
    FOREGROUND,
    FOREGROUND_SERVICE,
    VISIBLE,
    PERCEPTIBLE,
    BACKGROUND,
    CACHED,
    SYSTEM_PERSISTENT,
}

/** Raw non-overlapping breakdown parsed from `/proc/meminfo` (all values in bytes). */
data class MemInfo(
    val memTotalBytes: Long,
    val memFreeBytes: Long,
    val memAvailableBytes: Long,
    val buffersBytes: Long,
    val cachedBytes: Long,
    val shmemBytes: Long,
    val slabBytes: Long,
    val sReclaimableBytes: Long,
    val sUnreclaimBytes: Long,
    val kernelStackBytes: Long,
    val pageTablesBytes: Long,
    val vmallocUsedBytes: Long,
    val anonPagesBytes: Long,
    val activeFileBytes: Long,
    val inactiveFileBytes: Long,
    val swapTotalBytes: Long,
    val swapFreeBytes: Long,
    val kReclaimableBytes: Long = 0L,
) {
    /** Working memory pressure estimate: physical RAM not readily available without reclaim/oom. */
    val usedBytes: Long
        get() = (memTotalBytes - memAvailableBytes).coerceAtLeast(0L)

    val usedPercent: Float
        get() = if (memTotalBytes > 0L) (usedBytes * 100f) / memTotalBytes else 0f

    /** Kernel slab + stack + page tables + vmalloc (reported separately, not summed on top of MemTotal). */
    val kernelMemoryBytes: Long
        get() = slabBytes + kernelStackBytes + pageTablesBytes + vmallocUsedBytes

    /** Easily reclaimable page cache + reclaimable slab (excluding shmem which is tmpfs/anon-backed). */
    val reclaimableBytes: Long
        get() = (sReclaimableBytes + inactiveFileBytes).coerceAtLeast(0L)

    /** Clean page cache + buffers (excluding Shmem). */
    val pageCacheExclShmemBytes: Long
        get() = (buffersBytes + (cachedBytes - shmemBytes).coerceAtLeast(0L)).coerceAtLeast(0L)
}

/** Linux Pressure Stall Information parsed from `/proc/pressure/memory`. */
data class PsiMemoryStats(
    val someAvg10: Float,
    val someAvg60: Float,
    val someAvg300: Float,
    val someTotalUs: Long,
    val fullAvg10: Float,
    val fullAvg60: Float,
    val fullAvg300: Float,
    val fullTotalUs: Long,
) {
    companion object {
        val EMPTY = PsiMemoryStats(0f, 0f, 0f, 0L, 0f, 0f, 0f, 0L)
    }
}

/** Live zRAM configuration and compression accounting from `/sys/block/zram0/`. */
data class ZramStats(
    val enabled: Boolean,
    val diskSizeBytes: Long,
    val compAlgorithm: String,
    val origDataSizeBytes: Long,
    val comprDataSizeBytes: Long,
    val memUsedTotalBytes: Long,
    val samePagesBytes: Long = 0L,
    val hugePagesCount: Long = 0L,
    val swapTotalBytes: Long = 0L,
    val swapUsedBytes: Long = 0L,
    val swapInPages: Long = 0L,
    val swapOutPages: Long = 0L,
) {
    val compressionRatio: Float
        get() = if (memUsedTotalBytes > 0L && origDataSizeBytes > 0L) {
            origDataSizeBytes.toFloat() / memUsedTotalBytes.toFloat()
        } else {
            0f
        }

    val zramUsagePercent: Float
        get() = if (diskSizeBytes > 0L) {
            (origDataSizeBytes * 100f) / diskSizeBytes.toFloat()
        } else {
            0f
        }

    companion object {
        val DISABLED = ZramStats(
            enabled = false,
            diskSizeBytes = 0L,
            compAlgorithm = "none",
            origDataSizeBytes = 0L,
            comprDataSizeBytes = 0L,
            memUsedTotalBytes = 0L,
        )
    }
}

/** Per-process PSS/RSS memory observation from ActivityManager + Debug.MemoryInfo. */
data class ProcessMemoryEntry(
    val pid: Int,
    val uid: Int,
    val processName: String,
    val packageNames: List<String>,
    val importanceBucket: ProcessImportanceBucket,
    val isSystemApp: Boolean,
    val totalPssKb: Long,
    val dalvikPssKb: Long,
    val nativePssKb: Long,
    val privateDirtyKb: Long,
    val cpuTimeMs: Long = 0L,
)

/**
 * Aggregated non-overlapping snapshot of physical RAM, zRAM, PSI, and process memory.
 * Note: Per-app PSS totals represent proportional user-space memory and overlap with AnonPages/Shmem,
 * so UI layers display them in separate sections rather than summing them into MemUsed.
 */
data class MemorySnapshot(
    val timestampEpochMs: Long,
    val memInfo: MemInfo,
    val psi: PsiMemoryStats,
    val zram: ZramStats,
    val cpuLoadAvg1m: Float,
    val cpuLoadAvg5m: Float,
    val cpuLoadAvg15m: Float,
    val freezerEnabled: Boolean,
    val processes: List<ProcessMemoryEntry>,
) {
    val pressureLevel: MemoryPressureLevel
        get() {
            val availMb = memInfo.memAvailableBytes / (1024L * 1024L)
            return when {
                psi.fullAvg10 >= 15f || availMb < 350L -> MemoryPressureLevel.CRITICAL
                psi.fullAvg10 >= 5f || psi.someAvg10 >= 25f || availMb < 650L -> MemoryPressureLevel.HIGH
                psi.someAvg10 >= 8f || availMb < 1024L -> MemoryPressureLevel.MODERATE
                else -> MemoryPressureLevel.NOMINAL
            }
        }

    val totalAppPssBytes: Long
        get() = processes.sumOf { it.totalPssKb } * 1024L

    val systemProcessPssBytes: Long
        get() = processes.filter { it.isSystemApp }.sumOf { it.totalPssKb } * 1024L

    val userAppPssBytes: Long
        get() = processes.filter { !it.isSystemApp }.sumOf { it.totalPssKb } * 1024L
}
