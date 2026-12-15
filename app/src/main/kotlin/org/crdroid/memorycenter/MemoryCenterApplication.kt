package org.crdroid.memorycenter

import android.app.Application
import org.crdroid.memorycenter.worker.InactivityEvaluationWorker

/** Application entry point initializing the modular container and lightweight WorkManager schedule. */
class MemoryCenterApplication : Application() {
    lateinit var container: MemoryCenterContainer
        private set

    override fun onCreate() {
        super.onCreate()
        container = MemoryCenterContainer(this)
        InactivityEvaluationWorker.schedulePeriodic(this)
    }
}
