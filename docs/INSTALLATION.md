# Installation, Build & Recovery Instructions

## A. Full crDroid 12.14 (`16.0`) ROM Integration (Recommended Production Method)

Building a full Android 16 ROM requires an x86_64 Linux build host with ~300+ GB free storage and 32+ GB RAM.

1. Sync `crdroidandroid` `16.0` (`crDroid 12.14`) with `chime` device/kernel/vendor trees.
2. Clone this repository into `packages/apps/MemoryCenter`:
   ```bash
   git clone -b android-16 https://github.com/TheoLore/crDroid-Memory-Center.git packages/apps/MemoryCenter
   cp packages/apps/MemoryCenter/system-integration/Android.bp packages/apps/MemoryCenter/Android.bp
   ```
3. Apply the integration patches:
   ```bash
   git -C packages/apps/crDroidSettings apply ../../../packages/apps/MemoryCenter/system-integration/patches/packages_apps_crDroidSettings/0001-crDroidSettings-Add-Memory-Center-entry.patch
   git -C frameworks/base apply ../../packages/apps/MemoryCenter/system-integration/patches/frameworks_base/0001-fwb-MemoryCenter-wake-hook-and-4gb-defaults.patch
   git -C device/xiaomi/chime apply ../../../packages/apps/MemoryCenter/system-integration/patches/device_xiaomi_chime/0001-chime-4gb-memory-and-MemoryCenter-integration.patch
   cp packages/apps/MemoryCenter/system-integration/sepolicy/private/memorycenter_app.te device/xiaomi/chime/sepolicy/private/
   git -C vendor/crdroid apply ../../packages/apps/MemoryCenter/system-integration/patches/vendor_crdroid/0001-vendor_crdroid-Include-MemoryCenter.patch
   ```
4. Build crDroid for `chime`:
   ```bash
   source build/envsetup.sh
   brunch chime
   ```
5. Verify checksums (`sha256sum`) and flash via recovery as usual. After boot, open **Settings → crDroid Settings → Miscellaneous → Memory Center**.

## B. Standalone Gradle APK Build (Development Inspection Only)

```bash
./gradlew :app:assembleDebug :app:assembleRelease testDebugUnitTest
```

> **Note**: Sideloading a standalone APK without platform signing and `privapp-permissions-org.crdroid.memorycenter.xml` in `system_ext/etc/permissions/` places the app in **Inspection-Only Mode**: live `/proc/meminfo`, zRAM, PSI, and compatibility verification work, while privileged standby/DeviceConfig mutations remain gated by Android security.

## C. Safe Rollback & Recovery

1. **In-App Emergency Reset**: Open **Policies → Emergency Disable & Restore Defaults** to clear all `DeviceConfig` overrides immediately.
2. **ADB Rollback Script**:
   ```bash
   adb push system-integration/recovery/rollback-memory-center.sh /data/local/tmp/
   adb shell sh /data/local/tmp/rollback-memory-center.sh
   ```
3. **Full ROM Rollback**: Dirty-flash your clean stock crDroid 12.14 `chime` ZIP in recovery (preserves `/data`).
