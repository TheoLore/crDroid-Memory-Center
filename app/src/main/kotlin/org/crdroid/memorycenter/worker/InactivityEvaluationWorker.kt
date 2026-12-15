package org.crdroid.memorycenter.worker

import android.content.Context
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import org.crdroid.memorycenter.MemoryCenterApplication
import java.util.concurrent.TimeUnit

/**
 * Lightweight periodic worker (6-hour cadence, battery-not-low) for automatic inactivity
 * sleeping, wake reconciliation, and optional high-pressure gentle cleanup.
 * Avoids polling loops, persistent foreground notifications, and unnecessary wakelocks.
 */
class InactivityEvaluationWorker(
    appContext: Context,
    params: WorkerParameters,
) : CoroutineWorker(appContext, params) {

    override suspend fun doWork(): Result {
        val app = applicationContext as? MemoryCenterApplication ?: return Result.failure()
        val container = app.container
        val compatibility = container.evaluateCompatibility()
        if (!compatibility.isSupported) return Result.success()

        val perfState = container.performanceStore.load()
        if (perfState.emergencyDisabled) return Result.success()

        val snapshot = container.snapshotSource.captureSnapshot(includeProcesses = true)
        val sleepCfg = container.sleepStore.load()
        val cleanerPrefs = container.cleanerStore.load()
        val inventory = container.appInventoryService.buildInventory(
            snapshot = snapshot,
            sleepStates = sleepCfg.packageStates,
            cleanerExclusions = cleanerPrefs.excludedPackages,
        )

        val summary = container.sleepManager.evaluateInactivityAndWakes(inventory, compatibility)
        container.cleanerEngine.maybeAutoCleanOnPressure(inventory, compatibility)
        container.logger.info(
            component = "Worker",
            action = "periodicPass",
            message = "Evaluated=${summary.evaluatedCount} slept=${summary.movedToSleeping.size} deepSlept=${summary.movedToDeepSleeping.size} woke=${summary.wokePackages.size}",
        )
        return Result.success()
    }

    companion object {
        private const val UNIQUE_WORK_NAME = "memory_center_inactivity_eval"

        fun schedulePeriodic(context: Context) {
            val constraints = Constraints.Builder()
                .setRequiresBatteryNotLow(true)
                .build()
            val request = PeriodicWorkRequestBuilder<InactivityEvaluationWorker>(6, TimeUnit.HOURS)
                .setConstraints(constraints)
                .build()
            WorkManager.getInstance(context).enqueueUniquePeriodicWork(
                UNIQUE_WORK_NAME,
                ExistingPeriodicWorkPolicy.KEEP,
                request,
            )
        }
    }
}
