package org.crdroid.memorycenter.system

/** Result of invoking a privileged Android platform control operation. */
sealed interface PlatformActionResult<out T> {
    data class Success<T>(val value: T) : PlatformActionResult<T>
    data class PermissionDenied(val missingPermission: String, val detail: String) : PlatformActionResult<Nothing>
    data class Failed(val reason: String, val cause: Throwable? = null) : PlatformActionResult<Nothing>
}

/** Audit of whether privileged crDroid ROM permissions are actually granted to Memory Center. */
data class PrivilegeStatus(
    val isPrivilegedSystemApp: Boolean,
    val hasUsageStats: Boolean,
    val hasChangeAppIdleState: Boolean,
    val hasManageAppOpsModes: Boolean,
    val hasKillBackgroundProcesses: Boolean,
    val hasForceStopPackages: Boolean,
    val hasWriteDeviceConfig: Boolean,
    val hasReadDeviceConfig: Boolean,
    val hasManageNetworkPolicy: Boolean,
    val hasQueryAllPackages: Boolean,
) {
    val canControlStandby: Boolean get() = hasChangeAppIdleState || hasManageAppOpsModes
    val canTuneFrameworkConfig: Boolean get() = hasWriteDeviceConfig && hasReadDeviceConfig
    val modeLabel: String
        get() = when {
            isPrivilegedSystemApp && canControlStandby && canTuneFrameworkConfig ->
                "Privileged crDroid System Integration"
            canControlStandby || hasKillBackgroundProcesses ->
                "Partial Platform Access (Missing Some Privileged Permissions)"
            else ->
                "Unprivileged / Inspection-Only Mode"
        }
}

/** Active runtime signals used to protect user-critical apps from cleanup or sleep. */
data class LiveProtectionSignals(
    val foregroundPackage: String?,
    val defaultLauncherPackage: String?,
    val activeInputMethodPackages: Set<String>,
    val activeAccessibilityPackages: Set<String>,
    val activeVpnPackages: Set<String>,
    val activeMediaPackages: Set<String>,
    val defaultDialerPackage: String?,
    val isCallActive: Boolean,
    val thermalStatus: Int,
)

/** UsageStats + Standby + AppOps summary for a package. */
data class InstalledPackagePlatformInfo(
    val packageName: String,
    val uid: Int,
    val label: String,
    val isSystemApp: Boolean,
    val isUpdatedSystemApp: Boolean,
    val isPersistent: Boolean,
    val category: Int,
    val lastTimeUsedEpochMs: Long,
    val totalForegroundTimeMs: Long,
    val standbyBucket: Int,
    val backgroundRestrictedByAppOps: Boolean,
    val backgroundNetworkRestricted: Boolean,
)

/** Platform interface abstracting Android 16 system service controls for clean testability. */
interface PlatformControlBridge {
    fun auditPrivileges(): PrivilegeStatus
    fun readLiveProtectionSignals(): LiveProtectionSignals
    fun queryInstalledPackages(lookbackDays: Int = 30): List<InstalledPackagePlatformInfo>
    fun queryRecentlyResumedPackages(sinceEpochMs: Long): Set<String>

    fun setStandbyBucket(packageName: String, bucket: Int): PlatformActionResult<Unit>
    fun setBackgroundAppOpsRestricted(packageName: String, uid: Int, restricted: Boolean): PlatformActionResult<Unit>
    fun setBackgroundNetworkRestricted(uid: Int, restricted: Boolean): PlatformActionResult<Unit>
    fun killBackgroundProcesses(packageName: String): PlatformActionResult<Unit>
    fun forceStopPackage(packageName: String): PlatformActionResult<Unit>

    fun getDeviceConfig(namespace: String, key: String): String?
    fun setDeviceConfig(namespace: String, key: String, value: String?, makeDefault: Boolean = false): PlatformActionResult<Unit>
    fun readSystemProperty(key: String, defaultValue: String = ""): String
    fun readKernelVersion(): String
}
