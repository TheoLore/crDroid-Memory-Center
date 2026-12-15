package org.crdroid.memorycenter.system

import android.Manifest
import android.accessibilityservice.AccessibilityServiceInfo
import android.annotation.SuppressLint
import android.app.ActivityManager
import android.app.AppOpsManager
import android.app.role.RoleManager
import android.app.usage.UsageEvents
import android.app.usage.UsageStatsManager
import android.content.Context
import android.content.pm.ApplicationInfo
import android.content.pm.PackageManager
import android.media.session.MediaSessionManager
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.net.NetworkPolicyManager
import android.os.PowerManager
import android.os.SystemProperties
import android.provider.DeviceConfig
import android.telecom.TelecomManager
import android.view.accessibility.AccessibilityManager
import android.view.inputmethod.InputMethodManager
import org.crdroid.memorycenter.diagnostics.DiagnosticLogger
import java.io.File
import java.util.concurrent.TimeUnit

/**
 * Genuine Android 16 (API 36) privileged platform bridge.
 * Refuses to fabricate privilege if permissions are missing and propagates explicit results.
 */
class AndroidPlatformBridge(
    private val context: Context,
    private val logger: DiagnosticLogger,
) : PlatformControlBridge {

    private val pm: PackageManager = context.packageManager
    private val am: ActivityManager = context.getSystemService(ActivityManager::class.java)
    private val usm: UsageStatsManager = context.getSystemService(UsageStatsManager::class.java)
    private val appOps: AppOpsManager = context.getSystemService(AppOpsManager::class.java)
    private val powerManager: PowerManager = context.getSystemService(PowerManager::class.java)

    override fun auditPrivileges(): PrivilegeStatus {
        val selfInfo = runCatching { pm.getApplicationInfo(context.packageName, 0) }.getOrNull()
        val isSystem = selfInfo != null &&
            ((selfInfo.flags and ApplicationInfo.FLAG_SYSTEM) != 0 ||
                (selfInfo.flags and ApplicationInfo.FLAG_UPDATED_SYSTEM_APP) != 0)

        fun granted(perm: String): Boolean =
            context.checkSelfPermission(perm) == PackageManager.PERMISSION_GRANTED

        val hasUsageStats = granted(Manifest.permission.PACKAGE_USAGE_STATS) || hasUsageStatsAppOp()

        return PrivilegeStatus(
            isPrivilegedSystemApp = isSystem,
            hasUsageStats = hasUsageStats,
            hasChangeAppIdleState = granted("android.permission.CHANGE_APP_IDLE_STATE"),
            hasManageAppOpsModes = granted("android.permission.MANAGE_APP_OPS_MODES"),
            hasKillBackgroundProcesses = granted(Manifest.permission.KILL_BACKGROUND_PROCESSES),
            hasForceStopPackages = granted("android.permission.FORCE_STOP_PACKAGES"),
            hasWriteDeviceConfig = granted("android.permission.WRITE_DEVICE_CONFIG"),
            hasReadDeviceConfig = granted("android.permission.READ_DEVICE_CONFIG"),
            hasManageNetworkPolicy = granted("android.permission.MANAGE_NETWORK_POLICY"),
            hasQueryAllPackages = granted(Manifest.permission.QUERY_ALL_PACKAGES),
        )
    }

    private fun hasUsageStatsAppOp(): Boolean = runCatching {
        val mode = appOps.unsafeCheckOpNoThrow(
            AppOpsManager.OPSTR_GET_USAGE_STATS,
            android.os.Process.myUid(),
            context.packageName,
        )
        mode == AppOpsManager.MODE_ALLOWED
    }.getOrDefault(false)

    @SuppressLint("MissingPermission")
    override fun readLiveProtectionSignals(): LiveProtectionSignals {
        val running = runCatching { am.runningAppProcesses }.getOrNull().orEmpty()
        val foregroundPkg = running
            .firstOrNull { it.importance == ActivityManager.RunningAppProcessInfo.IMPORTANCE_FOREGROUND }
            ?.pkgList
            ?.firstOrNull()

        val launcherPkg = runCatching {
            val roleManager = context.getSystemService(RoleManager::class.java)
            roleManager?.getRoleHolders(RoleManager.ROLE_HOME)?.firstOrNull()
        }.getOrNull()

        val dialerPkg = runCatching {
            context.getSystemService(TelecomManager::class.java)?.defaultDialerPackage
        }.getOrNull()

        val isCallActive = runCatching {
            context.getSystemService(TelecomManager::class.java)?.isInCall == true
        }.getOrDefault(false)

        val imes = runCatching {
            context.getSystemService(InputMethodManager::class.java)
                ?.enabledInputMethodList
                ?.map { it.packageName }
                ?.toSet()
        }.getOrNull().orEmpty()

        val accessibility = runCatching {
            context.getSystemService(AccessibilityManager::class.java)
                ?.getEnabledAccessibilityServiceList(AccessibilityServiceInfo.FEEDBACK_ALL_MASK)
                ?.mapNotNull { it.resolveInfo?.serviceInfo?.packageName }
                ?.toSet()
        }.getOrNull().orEmpty()

        val mediaPkgs = runCatching {
            context.getSystemService(MediaSessionManager::class.java)
                ?.getActiveSessions(null)
                ?.map { it.packageName }
                ?.toSet()
        }.getOrNull().orEmpty()

        val vpnPkgs = detectActiveVpnPackages()
        val thermal = runCatching { powerManager.currentThermalStatus }.getOrDefault(PowerManager.THERMAL_STATUS_NONE)

        return LiveProtectionSignals(
            foregroundPackage = foregroundPkg,
            defaultLauncherPackage = launcherPkg,
            activeInputMethodPackages = imes,
            activeAccessibilityPackages = accessibility,
            activeVpnPackages = vpnPkgs,
            activeMediaPackages = mediaPkgs,
            defaultDialerPackage = dialerPkg,
            isCallActive = isCallActive,
            thermalStatus = thermal,
        )
    }

    private fun detectActiveVpnPackages(): Set<String> = runCatching {
        val cm = context.getSystemService(ConnectivityManager::class.java) ?: return emptySet()
        val activeNetwork = cm.activeNetwork ?: return emptySet()
        val caps = cm.getNetworkCapabilities(activeNetwork) ?: return emptySet()
        if (!caps.hasTransport(NetworkCapabilities.TRANSPORT_VPN)) return emptySet()
        // If VPN is active, protect installed apps holding BIND_VPN_SERVICE permission.
        pm.getInstalledPackages(PackageManager.GET_SERVICES)
            .filter { pkgInfo ->
                pkgInfo.services?.any { it.permission == Manifest.permission.BIND_VPN_SERVICE } == true
            }
            .map { it.packageName }
            .toSet()
    }.getOrDefault(emptySet())

    @SuppressLint("QueryPermissionsNeeded")
    override fun queryInstalledPackages(lookbackDays: Int): List<InstalledPackagePlatformInfo> {
        val now = System.currentTimeMillis()
        val start = now - TimeUnit.DAYS.toMillis(lookbackDays.toLong())
        val usageMap = runCatching {
            usm.queryUsageStats(UsageStatsManager.INTERVAL_BEST, start, now)
                ?.groupBy { it.packageName }
                ?.mapValues { (_, stats) ->
                    val lastUsed = stats.maxOfOrNull { it.lastTimeUsed } ?: 0L
                    val fgMs = stats.sumOf { it.totalTimeInForeground }
                    lastUsed to fgMs
                }
        }.getOrNull().orEmpty()

        val npm = runCatching { NetworkPolicyManager.from(context) }.getOrNull()
        val canReadNetPolicy = auditPrivileges().hasManageNetworkPolicy

        val apps = runCatching {
            pm.getInstalledApplications(PackageManager.ApplicationInfoFlags.of(0L))
        }.getOrDefault(emptyList())

        return apps.map { app ->
            val usage = usageMap[app.packageName]
            val bucket = runCatching { usm.appStandbyBucket }.let {
                getPackageStandbyBucket(app.packageName)
            }
            val appOpsRestricted = isAppOpsBackgroundRestricted(app.packageName, app.uid)
            val netRestricted = if (canReadNetPolicy && npm != null) {
                runCatching {
                    (npm.getUidPolicy(app.uid) and NetworkPolicyManager.POLICY_REJECT_METERED_BACKGROUND) != 0
                }.getOrDefault(false)
            } else {
                false
            }
            val label = runCatching { pm.getApplicationLabel(app).toString() }.getOrDefault(app.packageName)

            InstalledPackagePlatformInfo(
                packageName = app.packageName,
                uid = app.uid,
                label = label,
                isSystemApp = (app.flags and ApplicationInfo.FLAG_SYSTEM) != 0,
                isUpdatedSystemApp = (app.flags and ApplicationInfo.FLAG_UPDATED_SYSTEM_APP) != 0,
                isPersistent = (app.flags and ApplicationInfo.FLAG_PERSISTENT) != 0,
                category = app.category,
                lastTimeUsedEpochMs = usage?.first ?: 0L,
                totalForegroundTimeMs = usage?.second ?: 0L,
                standbyBucket = bucket,
                backgroundRestrictedByAppOps = appOpsRestricted,
                backgroundNetworkRestricted = netRestricted,
            )
        }
    }

    override fun queryRecentlyResumedPackages(sinceEpochMs: Long): Set<String> {
        val now = System.currentTimeMillis()
        if (sinceEpochMs >= now) return emptySet()
        return runCatching {
            val events = usm.queryEvents(sinceEpochMs, now) ?: return emptySet()
            val event = UsageEvents.Event()
            val resumed = LinkedHashSet<String>()
            while (events.hasNextEvent()) {
                events.getNextEvent(event)
                if (event.eventType == UsageEvents.Event.ACTIVITY_RESUMED) {
                    resumed.add(event.packageName)
                }
            }
            resumed
        }.getOrDefault(emptySet())
    }

    override fun setStandbyBucket(packageName: String, bucket: Int): PlatformActionResult<Unit> {
        if (!auditPrivileges().hasChangeAppIdleState) {
            return PlatformActionResult.PermissionDenied(
                missingPermission = "android.permission.CHANGE_APP_IDLE_STATE",
                detail = "Privileged crDroid permission required to change standby bucket for $packageName",
            )
        }
        return runCatching {
            val method = UsageStatsManager::class.java.getMethod(
                "setAppStandbyBucket",
                String::class.java,
                Int::class.javaPrimitiveType,
            )
            method.invoke(usm, packageName, bucket)
            Unit
        }.fold(
            onSuccess = { PlatformActionResult.Success(Unit) },
            onFailure = {
                logger.error("System", "setStandbyBucket", "Failed for $packageName: ${it.message}")
                PlatformActionResult.Failed("Failed to set standby bucket for $packageName", it)
            },
        )
    }

    override fun setBackgroundAppOpsRestricted(
        packageName: String,
        uid: Int,
        restricted: Boolean,
    ): PlatformActionResult<Unit> {
        if (!auditPrivileges().hasManageAppOpsModes) {
            return PlatformActionResult.PermissionDenied(
                missingPermission = "android.permission.MANAGE_APP_OPS_MODES",
                detail = "Privileged permission required to update background AppOps for $packageName",
            )
        }
        val mode = if (restricted) AppOpsManager.MODE_IGNORED else AppOpsManager.MODE_ALLOWED
        return runCatching {
            val setModeMethod = AppOpsManager::class.java.getMethod(
                "setMode",
                String::class.java,
                Int::class.javaPrimitiveType,
                String::class.java,
                Int::class.javaPrimitiveType,
            )
            setModeMethod.invoke(appOps, "android:run_any_in_background", uid, packageName, mode)
            setModeMethod.invoke(appOps, "android:run_in_background", uid, packageName, mode)
            Unit
        }.fold(
            onSuccess = { PlatformActionResult.Success(Unit) },
            onFailure = {
                logger.error("System", "setBackgroundAppOps", "Failed for $packageName: ${it.message}")
                PlatformActionResult.Failed("Failed to update AppOps for $packageName", it)
            },
        )
    }

    override fun setBackgroundNetworkRestricted(uid: Int, restricted: Boolean): PlatformActionResult<Unit> {
        if (!auditPrivileges().hasManageNetworkPolicy) {
            return PlatformActionResult.PermissionDenied(
                missingPermission = "android.permission.MANAGE_NETWORK_POLICY",
                detail = "Privileged permission required to restrict background network for uid=$uid",
            )
        }
        return runCatching {
            val npm = NetworkPolicyManager.from(context)
            val current = npm.getUidPolicy(uid)
            val updated = if (restricted) {
                current or NetworkPolicyManager.POLICY_REJECT_METERED_BACKGROUND
            } else {
                current and NetworkPolicyManager.POLICY_REJECT_METERED_BACKGROUND.inv()
            }
            npm.setUidPolicy(uid, updated)
            Unit
        }.fold(
            onSuccess = { PlatformActionResult.Success(Unit) },
            onFailure = {
                logger.error("System", "setNetworkPolicy", "Failed for uid=$uid: ${it.message}")
                PlatformActionResult.Failed("Failed to update network policy for uid=$uid", it)
            },
        )
    }

    @SuppressLint("MissingPermission")
    override fun killBackgroundProcesses(packageName: String): PlatformActionResult<Unit> {
        if (!auditPrivileges().hasKillBackgroundProcesses) {
            return PlatformActionResult.PermissionDenied(
                missingPermission = Manifest.permission.KILL_BACKGROUND_PROCESSES,
                detail = "KILL_BACKGROUND_PROCESSES missing for $packageName",
            )
        }
        return runCatching {
            am.killBackgroundProcesses(packageName)
            Unit
        }.fold(
            onSuccess = { PlatformActionResult.Success(Unit) },
            onFailure = { PlatformActionResult.Failed("killBackgroundProcesses failed for $packageName", it) },
        )
    }

    override fun forceStopPackage(packageName: String): PlatformActionResult<Unit> {
        if (!auditPrivileges().hasForceStopPackages) {
            return PlatformActionResult.PermissionDenied(
                missingPermission = "android.permission.FORCE_STOP_PACKAGES",
                detail = "FORCE_STOP_PACKAGES missing for $packageName",
            )
        }
        return runCatching {
            val method = ActivityManager::class.java.getMethod("forceStopPackage", String::class.java)
            method.invoke(am, packageName)
            Unit
        }.fold(
            onSuccess = { PlatformActionResult.Success(Unit) },
            onFailure = { PlatformActionResult.Failed("forceStopPackage failed for $packageName", it) },
        )
    }

    override fun getDeviceConfig(namespace: String, key: String): String? = runCatching {
        DeviceConfig.getProperty(namespace, key)
    }.getOrNull()

    override fun setDeviceConfig(
        namespace: String,
        key: String,
        value: String?,
        makeDefault: Boolean,
    ): PlatformActionResult<Unit> {
        if (!auditPrivileges().hasWriteDeviceConfig) {
            return PlatformActionResult.PermissionDenied(
                missingPermission = "android.permission.WRITE_DEVICE_CONFIG",
                detail = "Privileged WRITE_DEVICE_CONFIG required for $namespace/$key",
            )
        }
        return runCatching {
            val ok = DeviceConfig.setProperty(namespace, key, value, makeDefault)
            if (!ok) error("DeviceConfig.setProperty returned false for $namespace/$key")
        }.fold(
            onSuccess = { PlatformActionResult.Success(Unit) },
            onFailure = { PlatformActionResult.Failed("Failed to write DeviceConfig $namespace/$key", it) },
        )
    }

    override fun readSystemProperty(key: String, defaultValue: String): String = runCatching {
        SystemProperties.get(key, defaultValue)
    }.getOrDefault(defaultValue)

    override fun readKernelVersion(): String = runCatching {
        File("/proc/version").readText().trim()
    }.getOrDefault("Unavailable")

    private fun getPackageStandbyBucket(packageName: String): Int = runCatching {
        val method = UsageStatsManager::class.java.getMethod("getAppStandbyBucket", String::class.java)
        method.invoke(usm, packageName) as? Int ?: UsageStatsManager.STANDBY_BUCKET_ACTIVE
    }.getOrDefault(UsageStatsManager.STANDBY_BUCKET_ACTIVE)

    private fun isAppOpsBackgroundRestricted(packageName: String, uid: Int): Boolean = runCatching {
        val mode = appOps.unsafeCheckOpNoThrow("android:run_any_in_background", uid, packageName)
        mode != AppOpsManager.MODE_ALLOWED
    }.getOrDefault(false)
}
