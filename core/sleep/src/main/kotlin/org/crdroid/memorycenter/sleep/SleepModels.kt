package org.crdroid.memorycenter.sleep

import kotlinx.serialization.Serializable
import org.crdroid.memorycenter.apps.SleepState

/** Persisted sleep configuration and per-package state surviving reboot. */
@Serializable
data class SleepConfig(
    val autoSleepEnabled: Boolean = true,
    val sleepingInactivityDays: Int = 3,
    val deepSleepingInactivityDays: Int = 7,
    val restrictNetworkOnDeepSleep: Boolean = true,
    val wakeDeepSleepToNormalOnOpen: Boolean = true,
    val lastWakeCheckEpochMs: Long = 0L,
    val packageStates: Map<String, SleepState> = emptyMap(),
)

/** Persistence boundary for sleep policies. */
interface SleepConfigStore {
    suspend fun load(): SleepConfig
    suspend fun save(config: SleepConfig)
}

/** Result of applying or rejecting a sleep policy change. */
sealed interface SleepActionOutcome {
    data class Applied(
        val packageName: String,
        val newState: SleepState,
        val appliedActions: List<String>,
        val warnings: List<String> = emptyList(),
    ) : SleepActionOutcome

    data class Blocked(val reason: String) : SleepActionOutcome
}

/** Summary of an automatic inactivity evaluation pass. */
data class InactivityPassSummary(
    val evaluatedCount: Int,
    val movedToSleeping: List<String>,
    val movedToDeepSleeping: List<String>,
    val wokePackages: List<String>,
    val skippedReason: String? = null,
)
