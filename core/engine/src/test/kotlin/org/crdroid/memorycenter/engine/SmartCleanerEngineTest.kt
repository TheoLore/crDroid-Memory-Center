package org.crdroid.memorycenter.engine

import com.google.common.truth.Truth.assertThat
import kotlinx.coroutines.test.runTest
import org.crdroid.memorycenter.apps.AppSafetyTier
import org.crdroid.memorycenter.apps.ManagedAppEntry
import org.crdroid.memorycenter.apps.SleepState
import org.crdroid.memorycenter.compatibility.CompatibilityEvaluator
import org.crdroid.memorycenter.compatibility.DeviceBuildSnapshot
import org.crdroid.memorycenter.diagnostics.DiagnosticLogger
import org.crdroid.memorycenter.monitor.MemInfo
import org.crdroid.memorycenter.monitor.MemorySnapshot
import org.crdroid.memorycenter.monitor.MemorySnapshotSource
import org.crdroid.memorycenter.monitor.ProcessImportanceBucket
import org.crdroid.memorycenter.monitor.ProcessMemoryEntry
import org.crdroid.memorycenter.monitor.PsiMemoryStats
import org.crdroid.memorycenter.monitor.ZramStats
import org.crdroid.memorycenter.system.InstalledPackagePlatformInfo
import org.crdroid.memorycenter.system.LiveProtectionSignals
import org.crdroid.memorycenter.system.PlatformActionResult
import org.crdroid.memorycenter.system.PlatformControlBridge
import org.crdroid.memorycenter.system.PrivilegeStatus
import org.junit.Test

class SmartCleanerEngineTest {

    private class InMemoryStore(var prefs: CleanerPreferences = CleanerPreferences()) : CleanerStateStore {
        override suspend fun load() = prefs
        override suspend fun save(prefs: CleanerPreferences) {
            this.prefs = prefs
        }
    }

    private fun makeSnapshot(availMb: Long, runningBg: List<String>): MemorySnapshot {
        val availBytes = availMb * 1024L * 1024L
        val totalBytes = 3800L * 1024L * 1024L
        return MemorySnapshot(
            timestampEpochMs = 1_000L,
            memInfo = MemInfo(totalBytes, 100L, availBytes, 20L, 400L, 10L, 200L, 100L, 100L, 20L, 30L, 40L, 1200L, 200L, 200L, 0L, 0L),
            psi = PsiMemoryStats.EMPTY,
            zram = ZramStats.DISABLED,
            cpuLoadAvg1m = 0.5f,
            cpuLoadAvg5m = 0.4f,
            cpuLoadAvg15m = 0.3f,
            freezerEnabled = true,
            processes = runningBg.mapIndexed { i, pkg ->
                ProcessMemoryEntry(1000 + i, 10200 + i, pkg, listOf(pkg), ProcessImportanceBucket.BACKGROUND, false, 80_000L, 20_000L, 40_000L, 50_000L)
            },
        )
    }

    private val supported = CompatibilityEvaluator.evaluate(
        DeviceBuildSnapshot("lime", "lime", "chime", "chime", "chime", "fp", "16", 36, "1", "2026-11-01", "12.14", "16.0", "bengal", 3_900_000_000L),
    )

    @Test
    fun `measures real delta, preserves protected apps, and suppresses auto-restarting apps`() = runTest {
        var callCount = 0
        val source = object : MemorySnapshotSource {
            override suspend fun captureSnapshot(includeProcesses: Boolean): MemorySnapshot {
                callCount++
                return if (callCount == 1) {
                    makeSnapshot(700, listOf("com.example.heavy", "com.example.sticky"))
                } else {
                    // Only com.example.heavy actually stayed stopped; sticky restarted immediately!
                    makeSnapshot(840, listOf("com.example.sticky"))
                }
            }
        }
        val killed = mutableListOf<String>()
        val bridge = object : PlatformControlBridge {
            override fun auditPrivileges() = PrivilegeStatus(true, true, true, true, true, true, true, true, true, true)
            override fun readLiveProtectionSignals() = LiveProtectionSignals(null, null, emptySet(), emptySet(), emptySet(), emptySet(), null, false, 0)
            override fun queryInstalledPackages(lookbackDays: Int) = emptyList<InstalledPackagePlatformInfo>()
            override fun queryRecentlyResumedPackages(sinceEpochMs: Long) = emptySet<String>()
            override fun setStandbyBucket(packageName: String, bucket: Int) = PlatformActionResult.Success(Unit)
            override fun setBackgroundAppOpsRestricted(packageName: String, uid: Int, restricted: Boolean) = PlatformActionResult.Success(Unit)
            override fun setBackgroundNetworkRestricted(uid: Int, restricted: Boolean) = PlatformActionResult.Success(Unit)
            override fun killBackgroundProcesses(packageName: String): PlatformActionResult<Unit> {
                killed.add(packageName)
                return PlatformActionResult.Success(Unit)
            }
            override fun forceStopPackage(packageName: String) = PlatformActionResult.Success(Unit)
            override fun getDeviceConfig(namespace: String, key: String): String? = null
            override fun setDeviceConfig(namespace: String, key: String, value: String?, makeDefault: Boolean) = PlatformActionResult.Success(Unit)
            override fun readSystemProperty(key: String, defaultValue: String) = defaultValue
            override fun readKernelVersion() = "4.19.325"
        }
        val store = InMemoryStore(
            CleanerPreferences(restartSuppressionCounts = mapOf("com.example.sticky" to 2)),
        )
        val engine = SmartCleanerEngine(source, bridge, store, DiagnosticLogger(), settleDelayMs = 0L)

        val inventory = listOf(
            ManagedAppEntry("com.example.heavy", 10200, "Heavy", false, false, false, 90_000, ProcessImportanceBucket.BACKGROUND, true, true, 0L, 10, false, false, SleepState.NORMAL, AppSafetyTier.USER_ELIGIBLE, null, false),
            ManagedAppEntry("com.example.sticky", 10201, "Sticky", false, false, false, 70_000, ProcessImportanceBucket.BACKGROUND, true, true, 0L, 10, false, false, SleepState.NORMAL, AppSafetyTier.USER_ELIGIBLE, null, false),
            ManagedAppEntry("com.android.systemui", 1000, "SystemUI", true, true, false, 150_000, ProcessImportanceBucket.SYSTEM_PERSISTENT, true, true, 0L, 10, false, false, SleepState.NEVER_SLEEPING, AppSafetyTier.PROTECTED_CRITICAL, "Critical system process", false),
        )

        val result = engine.cleanMemory(inventory, supported, CleanupMode.SMART)
        assertThat(result.executed).isTrue()
        assertThat(killed).containsExactly("com.example.heavy")
        assertThat(result.skippedAutoRestartApps).containsExactly("com.example.sticky")
        assertThat(result.measuredAvailableGainBytes).isEqualTo(140L * 1024L * 1024L)
        assertThat(store.prefs.history).hasSize(1)
    }
}
