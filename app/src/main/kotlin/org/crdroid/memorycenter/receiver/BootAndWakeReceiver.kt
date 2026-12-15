package org.crdroid.memorycenter.receiver

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import org.crdroid.memorycenter.MemoryCenterApplication
import org.crdroid.memorycenter.apps.SleepState
import org.crdroid.memorycenter.sleep.SleepActionOutcome
import org.crdroid.memorycenter.worker.InactivityEvaluationWorker

/**
 * Restores persisted sleep/performance state across reboots and handles immediate wake-up
 * broadcasts emitted by the crDroid frameworks/base patch when a user launches a deep-slept app.
 */
class BootAndWakeReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent) {
        val action = intent.action ?: return
        val app = context.applicationContext as? MemoryCenterApplication ?: return
        val container = app.container
        val pendingResult = goAsync()

        CoroutineScope(Dispatchers.IO).launch {
            try {
                val compatibility = container.evaluateCompatibility()
                if (!compatibility.isSupported) {
                    container.logger.warn("BootReceiver", action, "Skipped policy restore: ${compatibility.summary}")
                    return@launch
                }

                when (action) {
                    Intent.ACTION_LOCKED_BOOT_COMPLETED, Intent.ACTION_BOOT_COMPLETED -> {
                        val perfState = container.performanceStore.load()
                        if (!perfState.emergencyDisabled) {
                            container.performanceController.applyProfile(perfState.profile, compatibility)
                        }
                        val snap = container.snapshotSource.captureSnapshot(includeProcesses = false)
                        val sleepCfg = container.sleepStore.load()
                        val cleanerPrefs = container.cleanerStore.load()
                        val inventory = container.appInventoryService.buildInventory(
                            snap,
                            sleepCfg.packageStates,
                            cleanerPrefs.excludedPackages,
                        )
                        val restored = container.sleepManager.restorePersistedPolicies(inventory, compatibility)
                        container.logger.info("BootReceiver", "restore", "Restored $restored sleep policy entries")
                        InactivityEvaluationWorker.schedulePeriodic(context)
                    }
                    ACTION_PACKAGE_USER_OPENED -> {
                        val pkg = intent.getStringExtra(EXTRA_PACKAGE_NAME) ?: return@launch
                        val sleepCfg = container.sleepStore.load()
                        if (sleepCfg.packageStates[pkg] == SleepState.DEEP_SLEEPING) {
                            val snap = container.snapshotSource.captureSnapshot(includeProcesses = false)
                            val cleanerPrefs = container.cleanerStore.load()
                            val entry = container.appInventoryService.buildInventory(
                                snap,
                                sleepCfg.packageStates,
                                cleanerPrefs.excludedPackages,
                            ).firstOrNull { it.packageName == pkg } ?: return@launch
                            val target = if (sleepCfg.wakeDeepSleepToNormalOnOpen) SleepState.NORMAL else SleepState.SLEEPING
                            val outcome = container.sleepManager.setPackageSleepState(entry, target, compatibility)
                            if (outcome is SleepActionOutcome.Applied) {
                                container.logger.audit("WakeReceiver", "wakeOnLaunch", "Woke $pkg to $target")
                            }
                        }
                    }
                }
            } finally {
                pendingResult.finish()
            }
        }
    }

    companion object {
        const val ACTION_PACKAGE_USER_OPENED = "org.crdroid.memorycenter.ACTION_PACKAGE_USER_OPENED"
        const val EXTRA_PACKAGE_NAME = "package_name"
    }
}
