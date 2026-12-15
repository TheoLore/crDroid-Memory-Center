package org.crdroid.memorycenter.sleep

import com.google.common.truth.Truth.assertThat
import kotlinx.coroutines.test.runTest
import org.crdroid.memorycenter.apps.AppSafetyTier
import org.crdroid.memorycenter.apps.ManagedAppEntry
import org.crdroid.memorycenter.apps.SleepState
import org.crdroid.memorycenter.compatibility.CompatibilityEvaluator
import org.crdroid.memorycenter.compatibility.DeviceBuildSnapshot
import org.crdroid.memorycenter.diagnostics.DiagnosticLogger
import org.crdroid.memorycenter.system.InstalledPackagePlatformInfo
import org.crdroid.memorycenter.system.LiveProtectionSignals
import org.crdroid.memorycenter.system.PlatformActionResult
import org.crdroid.memorycenter.system.PlatformControlBridge
import org.crdroid.memorycenter.system.PrivilegeStatus
import org.junit.Test
import java.util.concurrent.TimeUnit

class SleepPolicyManagerTest {

    private class MemoryStore(var config: SleepConfig = SleepConfig()) : SleepConfigStore {
        override suspend fun load(): SleepConfig = config
        override suspend fun save(config: SleepConfig) {
            this.config = config
        }
    }

    private class RecordingBridge(
        val resumed: Set<String> = emptySet(),
    ) : PlatformControlBridge {
        val actions = mutableListOf<String>()

        override fun auditPrivileges() = PrivilegeStatus(true, true, true, true, true, true, true, true, true, true)
        override fun readLiveProtectionSignals() = LiveProtectionSignals(null, null, emptySet(), emptySet(), emptySet(), emptySet(), null, false, 0)
        override fun queryInstalledPackages(lookbackDays: Int) = emptyList<InstalledPackagePlatformInfo>()
        override fun queryRecentlyResumedPackages(sinceEpochMs: Long) = resumed
        override fun setStandbyBucket(packageName: String, bucket: Int): PlatformActionResult<Unit> {
            actions.add("bucket:$packageName:$bucket")
            return PlatformActionResult.Success(Unit)
        }
        override fun setBackgroundAppOpsRestricted(packageName: String, uid: Int, restricted: Boolean): PlatformActionResult<Unit> {
            actions.add("appops:$packageName:$restricted")
            return PlatformActionResult.Success(Unit)
        }
        override fun setBackgroundNetworkRestricted(uid: Int, restricted: Boolean): PlatformActionResult<Unit> {
            actions.add("net:$uid:$restricted")
            return PlatformActionResult.Success(Unit)
        }
        override fun killBackgroundProcesses(packageName: String): PlatformActionResult<Unit> {
            actions.add("killbg:$packageName")
            return PlatformActionResult.Success(Unit)
        }
        override fun forceStopPackage(packageName: String) = PlatformActionResult.Success(Unit)
        override fun getDeviceConfig(namespace: String, key: String): String? = null
        override fun setDeviceConfig(namespace: String, key: String, value: String?, makeDefault: Boolean) = PlatformActionResult.Success(Unit)
        override fun readSystemProperty(key: String, defaultValue: String) = defaultValue
        override fun readKernelVersion() = "4.19.325"
    }

    private val supportedReport = CompatibilityEvaluator.evaluate(
        DeviceBuildSnapshot(
            productDevice = "lime",
            vendorDevice = "lime",
            buildProduct = "chime",
            crdroidDevice = "chime",
            lineageDevice = "chime",
            buildFingerprint = "Redmi/lime",
            versionRelease = "16",
            sdkInt = 36,
            versionIncremental = "1",
            securityPatch = "2026-11-01",
            crdroidBuildVersion = "12.14",
            crdroidVersion = "16.0",
            boardPlatform = "bengal",
            totalRamBytes = 3_900_000_000L,
        ),
    )

    private val unsupportedReport = CompatibilityEvaluator.evaluate(
        DeviceBuildSnapshot(
            productDevice = "a04s",
            vendorDevice = "a04s",
            buildProduct = "a04s",
            crdroidDevice = "",
            lineageDevice = "",
            buildFingerprint = "samsung",
            versionRelease = "14",
            sdkInt = 34,
            versionIncremental = "1",
            securityPatch = "2026-01-01",
            crdroidBuildVersion = "",
            crdroidVersion = "",
            boardPlatform = "exynos",
            totalRamBytes = 3_800_000_000L,
            oneUiVersion = "60100",
        ),
    )

    private fun appEntry(
        pkg: String,
        tier: AppSafetyTier = AppSafetyTier.USER_ELIGIBLE,
        lastUsedEpochMs: Long = 0L,
        sleepState: SleepState = SleepState.NORMAL,
    ) = ManagedAppEntry(
        packageName = pkg,
        uid = 10250,
        label = pkg,
        isSystemApp = tier != AppSafetyTier.USER_ELIGIBLE,
        isPersistent = false,
        isGame = false,
        ramPssKb = 60_000L,
        importanceBucket = null,
        isRunning = false,
        isBackgroundRunning = false,
        lastUsedEpochMs = lastUsedEpochMs,
        standbyBucket = 10,
        appOpsRestricted = false,
        networkRestricted = false,
        sleepState = sleepState,
        safetyTier = tier,
        protectionReason = if (tier == AppSafetyTier.PROTECTED_CRITICAL) "SystemUI" else null,
        excludedFromCleaner = false,
    )

    @Test
    fun `refuses sleep changes on unsupported ROMs and protects critical components`() = runTest {
        val store = MemoryStore()
        val bridge = RecordingBridge()
        val manager = SleepPolicyManager(store, bridge, DiagnosticLogger())

        val blockedRom = manager.setPackageSleepState(appEntry("com.example.app"), SleepState.DEEP_SLEEPING, unsupportedReport)
        assertThat(blockedRom).isInstanceOf(SleepActionOutcome.Blocked::class.java)
        assertThat(bridge.actions).isEmpty()

        val blockedSys = manager.setPackageSleepState(
            appEntry("com.android.systemui", tier = AppSafetyTier.PROTECTED_CRITICAL),
            SleepState.DEEP_SLEEPING,
            supportedReport,
        )
        assertThat(blockedSys).isInstanceOf(SleepActionOutcome.Blocked::class.java)
    }

    @Test
    fun `applies deep sleep and wakes app automatically when user opens it`() = runTest {
        val now = 1_796_558_218_000L
        val store = MemoryStore(
            SleepConfig(
                packageStates = mapOf("com.example.shop" to SleepState.DEEP_SLEEPING),
                lastWakeCheckEpochMs = now - 10_000L,
            ),
        )
        val bridge = RecordingBridge(resumed = setOf("com.example.shop"))
        val manager = SleepPolicyManager(store, bridge, DiagnosticLogger())

        val inventory = listOf(
            appEntry("com.example.shop", sleepState = SleepState.DEEP_SLEEPING, lastUsedEpochMs = now),
            appEntry("com.example.stale", sleepState = SleepState.NORMAL, lastUsedEpochMs = now - TimeUnit.DAYS.toMillis(9)),
        )

        val pass = manager.evaluateInactivityAndWakes(inventory, supportedReport, nowEpochMs = now)
        assertThat(pass.wokePackages).containsExactly("com.example.shop")
        assertThat(pass.movedToDeepSleeping).containsExactly("com.example.stale")
        assertThat(store.config.packageStates["com.example.shop"]).isNull()
        assertThat(store.config.packageStates["com.example.stale"]).isEqualTo(SleepState.DEEP_SLEEPING)
    }
}
