package org.crdroid.memorycenter.performance

import kotlinx.serialization.Serializable
import org.crdroid.memorycenter.monitor.MemoryPressureLevel

/** System memory-management policy profile. */
enum class PerformanceProfile {
    BALANCED,
    PERFORMANCE,
    GAMING,
    BATTERY,
    MANUAL,
}

/** Reversible AOSP CachedAppOptimizer / ActivityManager parameters for a 4 GB chime device. */
@Serializable
data class TuningParameters(
    val useFreezer: Boolean = true,
    val freezeDebounceMs: Long = 300_000L,
    val maxCachedProcesses: Int = 32,
    val useCompaction: Boolean = true,
)

/** Persisted policy preferences including emergency kill-switch flag. */
@Serializable
data class PerformancePolicyState(
    val profile: PerformanceProfile = PerformanceProfile.BALANCED,
    val emergencyDisabled: Boolean = false,
    val manualParameters: TuningParameters = TuningParameters(),
    val lastAppliedSummary: String = "Default conservative chime 4 GB policy",
)

/** Adaptive telemetry evaluation produced from current memory, zRAM, thermal, and CPU state. */
data class AdaptiveAdvisory(
    val pressureLevel: MemoryPressureLevel,
    val zramPressureHigh: Boolean,
    val thermalThrottled: Boolean,
    val foregroundGameActive: Boolean,
    val recommendedAction: String,
)

interface PerformanceStateStore {
    suspend fun load(): PerformancePolicyState
    suspend fun save(state: PerformancePolicyState)
}
