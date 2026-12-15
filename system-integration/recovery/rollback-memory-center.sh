#!/system/bin/sh
# Recovery / ADB Rollback Script for crDroid Memory Center
# Restores DeviceConfig defaults, clears app sleep overrides, and removes sideloaded dev package if present.

set -e

echo "[MemoryCenter Rollback] Resetting DeviceConfig overrides to stock defaults..."
cmd device_config delete activity_manager_native_boot use_freezer || true
cmd device_config delete activity_manager freeze_debounce_timeout || true
cmd device_config delete activity_manager max_cached_processes || true
cmd device_config delete activity_manager use_compaction || true

echo "[MemoryCenter Rollback] Resetting standby buckets modified by Memory Center..."
for pkg in $(pm list packages -3 | sed 's/package://'); do
    am set-standby-bucket "$pkg" active 2>/dev/null || true
    cmd appops set "$pkg" RUN_ANY_IN_BACKGROUND allow 2>/dev/null || true
    cmd appops set "$pkg" RUN_IN_BACKGROUND allow 2>/dev/null || true
done

echo "[MemoryCenter Rollback] If uninstalling dev APK:"
echo "  adb uninstall org.crdroid.memorycenter"
echo "[MemoryCenter Rollback] If rolling back a full ROM integration, dirty-flash the stock crDroid 12.14 chime ZIP in recovery."
