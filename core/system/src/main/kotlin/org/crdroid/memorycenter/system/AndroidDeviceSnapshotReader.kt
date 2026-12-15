package org.crdroid.memorycenter.system

import android.os.Build
import org.crdroid.memorycenter.compatibility.DeviceBuildSnapshot
import org.crdroid.memorycenter.monitor.ProcfsParsers
import java.io.File

/** Collects verified Android build, ROM, and hardware properties for the compatibility gate. */
class AndroidDeviceSnapshotReader(
    private val bridge: PlatformControlBridge,
) {
    fun readSnapshot(): DeviceBuildSnapshot {
        val memTotalBytes = runCatching {
            ProcfsParsers.parseMemInfo(File("/proc/meminfo").readText()).memTotalBytes
        }.getOrDefault(0L)

        return DeviceBuildSnapshot(
            productDevice = bridge.readSystemProperty("ro.product.device", Build.DEVICE),
            vendorDevice = bridge.readSystemProperty("ro.product.vendor.device"),
            buildProduct = bridge.readSystemProperty("ro.build.product", Build.PRODUCT),
            crdroidDevice = bridge.readSystemProperty("ro.crdroid.device"),
            lineageDevice = bridge.readSystemProperty("ro.lineage.device"),
            buildFingerprint = bridge.readSystemProperty("ro.build.fingerprint", Build.FINGERPRINT),
            versionRelease = bridge.readSystemProperty("ro.build.version.release", Build.VERSION.RELEASE),
            sdkInt = bridge.readSystemProperty("ro.build.version.sdk").toIntOrNull() ?: Build.VERSION.SDK_INT,
            versionIncremental = bridge.readSystemProperty("ro.build.version.incremental", Build.VERSION.INCREMENTAL),
            securityPatch = bridge.readSystemProperty("ro.build.version.security_patch", Build.VERSION.SECURITY_PATCH),
            crdroidBuildVersion = bridge.readSystemProperty("ro.crdroid.build.version"),
            crdroidVersion = bridge.readSystemProperty("ro.crdroid.version"),
            boardPlatform = bridge.readSystemProperty("ro.board.platform"),
            totalRamBytes = memTotalBytes,
            miuiVersionName = bridge.readSystemProperty("ro.miui.ui.version.name"),
            oneUiVersion = bridge.readSystemProperty("ro.build.version.oneui"),
            hardwareSku = bridge.readSystemProperty("ro.boot.product.hardware.sku"),
        )
    }
}
