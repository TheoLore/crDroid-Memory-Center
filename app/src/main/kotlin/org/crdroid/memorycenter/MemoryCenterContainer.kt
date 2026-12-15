package org.crdroid.memorycenter

import android.content.Context
import org.crdroid.memorycenter.apps.AppInventoryService
import org.crdroid.memorycenter.compatibility.CompatibilityEvaluator
import org.crdroid.memorycenter.compatibility.CompatibilityReport
import org.crdroid.memorycenter.data.DataStoreCleanerStateStore
import org.crdroid.memorycenter.data.DataStorePerformanceStateStore
import org.crdroid.memorycenter.data.DataStoreSleepConfigStore
import org.crdroid.memorycenter.diagnostics.DiagnosticLogger
import org.crdroid.memorycenter.engine.SmartCleanerEngine
import org.crdroid.memorycenter.performance.PerformanceController
import org.crdroid.memorycenter.sleep.SleepPolicyManager
import org.crdroid.memorycenter.system.AndroidDeviceSnapshotReader
import org.crdroid.memorycenter.system.AndroidMemorySnapshotSource
import org.crdroid.memorycenter.system.AndroidPlatformBridge

/** Application-wide dependency graph keeping platform integration modular and testable. */
class MemoryCenterContainer(context: Context) {
    private val appContext = context.applicationContext

    val logger = DiagnosticLogger(maxEntries = 600)
    val platformBridge = AndroidPlatformBridge(appContext, logger)
    val snapshotSource = AndroidMemorySnapshotSource(appContext, platformBridge)
    val deviceSnapshotReader = AndroidDeviceSnapshotReader(platformBridge)

    val sleepStore = DataStoreSleepConfigStore(appContext)
    val cleanerStore = DataStoreCleanerStateStore(appContext)
    val performanceStore = DataStorePerformanceStateStore(appContext)

    val appInventoryService = AppInventoryService(platformBridge)
    val sleepManager = SleepPolicyManager(sleepStore, platformBridge, logger)
    val cleanerEngine = SmartCleanerEngine(snapshotSource, platformBridge, cleanerStore, logger)
    val performanceController = PerformanceController(performanceStore, platformBridge, logger)

    fun evaluateCompatibility(): CompatibilityReport =
        CompatibilityEvaluator.evaluate(deviceSnapshotReader.readSnapshot())
}
