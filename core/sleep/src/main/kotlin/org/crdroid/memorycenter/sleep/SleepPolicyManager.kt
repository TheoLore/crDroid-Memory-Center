package org.crdroid.memorycenter.sleep

import android.app.usage.UsageStatsManager
import org.crdroid.memorycenter.apps.AppSafetyTier
import org.crdroid.memorycenter.apps.ManagedAppEntry
import org.crdroid.memorycenter.apps.SleepState
import org.crdroid.memorycenter.compatibility.CompatibilityReport
import org.crdroid.memorycenter.diagnostics.DiagnosticLogger
import org.crdroid.memorycenter.system.PlatformActionResult
import org.crdroid.memorycenter.system.PlatformControlBridge
import java.util.concurrent.TimeUnit

/**
 * Genuine Samsung Device Care-inspired Sleep / Deep Sleep controller built on Android 16
 * App Standby Buckets, AppOps background modes, NetworkPolicyManager, and background process trim.
 *
 * Never disables packages through PackageManager and never relies on permanent force-stop.
 */
class SleepPolicyManager(
    private val store: SleepConfigStore,
    private val bridge: PlatformControlBridge,
    private val logger: DiagnosticLogger,
) {

    suspend fun setPackageSleepState(
        app: ManagedAppEntry,
        targetState: SleepState,
        compatibility: CompatibilityReport,
        allowProtectedOverride: Boolean = false,
    ): SleepActionOutcome {
        if (!compatibility.isSupported) {
            return SleepActionOutcome.Blocked(compatibility.summary)
        }
        if (app.safetyTier == AppSafetyTier.PROTECTED_CRITICAL &&
            (targetState == SleepState.SLEEPING || targetState == SleepState.DEEP_SLEEPING)
        ) {
            return SleepActionOutcome.Blocked(
                "Protected component (${app.protectionReason ?: "Critical system"}) cannot be put to sleep.",
            )
        }
        if (app.safetyTier == AppSafetyTier.ESSENTIAL_SERVICE &&
            targetState == SleepState.DEEP_SLEEPING &&
            !allowProtectedOverride
        ) {
            return SleepActionOutcome.Blocked(
                "Essential service (${app.packageName}) requires explicit confirmation and is not deep-slept automatically.",
            )
        }

        val config = store.load()
        val actions = mutableListOf<String>()
        val warnings = mutableListOf<String>()

        when (targetState) {
            SleepState.NORMAL, SleepState.NEVER_SLEEPING -> {
                applyNormalPolicy(app, actions, warnings)
            }
            SleepState.SLEEPING -> {
                applySleepingPolicy(app, actions, warnings)
            }
            SleepState.DEEP_SLEEPING -> {
                applyDeepSleepingPolicy(app, config.restrictNetworkOnDeepSleep, actions, warnings)
            }
        }

        val updatedMap = config.packageStates.toMutableMap()
        if (targetState == SleepState.NORMAL) {
            updatedMap.remove(app.packageName)
        } else {
            updatedMap[app.packageName] = targetState
        }
        store.save(config.copy(packageStates = updatedMap))

        logger.audit(
            component = "SleepManager",
            action = "setSleepState",
            message = "${app.packageName} -> $targetState",
            metadata = mapOf("actions" to actions.joinToString(), "warnings" to warnings.joinToString()),
        )

        return SleepActionOutcome.Applied(
            packageName = app.packageName,
            newState = targetState,
            appliedActions = actions,
            warnings = warnings,
        )
    }

    /** Re-applies persisted sleep/deep-sleep states after reboot. */
    suspend fun restorePersistedPolicies(
        inventory: List<ManagedAppEntry>,
        compatibility: CompatibilityReport,
    ): Int {
        if (!compatibility.isSupported) return 0
        val config = store.load()
        val byPkg = inventory.associateBy { it.packageName }
        var restored = 0
        config.packageStates.forEach { (pkg, state) ->
            val entry = byPkg[pkg] ?: return@forEach
            if (state == SleepState.SLEEPING || state == SleepState.DEEP_SLEEPING) {
                val res = setPackageSleepState(entry, state, compatibility)
                if (res is SleepActionOutcome.Applied) restored++
            }
        }
        return restored
    }

    /**
     * Wakes any DEEP_SLEEPING app that the user explicitly launched in the foreground,
     * and optionally puts inactive eligible apps to sleep / deep sleep.
     */
    suspend fun evaluateInactivityAndWakes(
        inventory: List<ManagedAppEntry>,
        compatibility: CompatibilityReport,
        nowEpochMs: Long = System.currentTimeMillis(),
    ): InactivityPassSummary {
        if (!compatibility.isSupported) {
            return InactivityPassSummary(0, emptyList(), emptyList(), emptyList(), compatibility.summary)
        }
        val config = store.load()
        val byPkg = inventory.associateBy { it.packageName }
        val woke = mutableListOf<String>()

        val since = if (config.lastWakeCheckEpochMs > 0L) {
            config.lastWakeCheckEpochMs
        } else {
            nowEpochMs - TimeUnit.HOURS.toMillis(6)
        }
        val recentlyOpened = bridge.queryRecentlyResumedPackages(since)

        recentlyOpened.forEach { pkg ->
            if (config.packageStates[pkg] == SleepState.DEEP_SLEEPING) {
                val app = byPkg[pkg] ?: return@forEach
                val nextState = if (config.wakeDeepSleepToNormalOnOpen) SleepState.NORMAL else SleepState.SLEEPING
                if (setPackageSleepState(app, nextState, compatibility) is SleepActionOutcome.Applied) {
                    woke.add(pkg)
                }
            }
        }

        val movedToSleep = mutableListOf<String>()
        val movedToDeep = mutableListOf<String>()

        if (config.autoSleepEnabled) {
            val sleepCutoff = nowEpochMs - TimeUnit.DAYS.toMillis(config.sleepingInactivityDays.toLong())
            val deepCutoff = nowEpochMs - TimeUnit.DAYS.toMillis(config.deepSleepingInactivityDays.toLong())

            inventory.filter { it.canAutoSleep && it.lastUsedEpochMs > 0L && !it.isRunning }.forEach { app ->
                when {
                    app.lastUsedEpochMs < deepCutoff && app.sleepState != SleepState.DEEP_SLEEPING -> {
                        if (setPackageSleepState(app, SleepState.DEEP_SLEEPING, compatibility) is SleepActionOutcome.Applied) {
                            movedToDeep.add(app.packageName)
                        }
                    }
                    app.lastUsedEpochMs < sleepCutoff && app.sleepState == SleepState.NORMAL -> {
                        if (setPackageSleepState(app, SleepState.SLEEPING, compatibility) is SleepActionOutcome.Applied) {
                            movedToSleep.add(app.packageName)
                        }
                    }
                }
            }
        }

        val latest = store.load()
        store.save(latest.copy(lastWakeCheckEpochMs = nowEpochMs))

        return InactivityPassSummary(
            evaluatedCount = inventory.size,
            movedToSleeping = movedToSleep,
            movedToDeepSleeping = movedToDeep,
            wokePackages = woke,
        )
    }

    private fun applyNormalPolicy(
        app: ManagedAppEntry,
        actions: MutableList<String>,
        warnings: MutableList<String>,
    ) {
        recordResult("Standby=ACTIVE", bridge.setStandbyBucket(app.packageName, UsageStatsManager.STANDBY_BUCKET_ACTIVE), actions, warnings)
        recordResult("AppOps=ALLOWED", bridge.setBackgroundAppOpsRestricted(app.packageName, app.uid, restricted = false), actions, warnings)
        recordResult("NetPolicy=ALLOWED", bridge.setBackgroundNetworkRestricted(app.uid, restricted = false), actions, warnings)
    }

    private fun applySleepingPolicy(
        app: ManagedAppEntry,
        actions: MutableList<String>,
        warnings: MutableList<String>,
    ) {
        recordResult("Standby=RARE", bridge.setStandbyBucket(app.packageName, UsageStatsManager.STANDBY_BUCKET_RARE), actions, warnings)
        recordResult("AppOps=BG_RESTRICTED", bridge.setBackgroundAppOpsRestricted(app.packageName, app.uid, restricted = true), actions, warnings)
        recordResult("NetPolicy=ALLOWED", bridge.setBackgroundNetworkRestricted(app.uid, restricted = false), actions, warnings)
    }

    private fun applyDeepSleepingPolicy(
        app: ManagedAppEntry,
        restrictNetwork: Boolean,
        actions: MutableList<String>,
        warnings: MutableList<String>,
    ) {
        recordResult("Standby=RESTRICTED", bridge.setStandbyBucket(app.packageName, UsageStatsManager.STANDBY_BUCKET_RESTRICTED), actions, warnings)
        recordResult("AppOps=STRICT_BG_RESTRICTED", bridge.setBackgroundAppOpsRestricted(app.packageName, app.uid, restricted = true), actions, warnings)
        if (restrictNetwork) {
            recordResult("NetPolicy=REJECT_METERED_BG", bridge.setBackgroundNetworkRestricted(app.uid, restricted = true), actions, warnings)
        }
        recordResult("BgTrim", bridge.killBackgroundProcesses(app.packageName), actions, warnings)
        warnings.add("Push notifications and background sync are paused until you open ${app.label}.")
    }

    private fun recordResult(
        label: String,
        result: PlatformActionResult<Unit>,
        actions: MutableList<String>,
        warnings: MutableList<String>,
    ) {
        when (result) {
            is PlatformActionResult.Success -> actions.add(label)
            is PlatformActionResult.PermissionDenied -> warnings.add("$label skipped (${result.missingPermission})")
            is PlatformActionResult.Failed -> warnings.add("$label failed (${result.reason})")
        }
    }
}
