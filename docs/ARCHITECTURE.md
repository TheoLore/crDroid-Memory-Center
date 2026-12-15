# Architecture — crDroid Memory Center

## 1. Why 4 GB Redmi 9T (`chime`) Reports ~70% RAM Used on Stock crDroid 12.14

From direct inspection of `crdroidandroid/android_device_xiaomi_chime` (`16.0`) and `crdroidandroid/android_kernel_xiaomi_chime` (`16.0`):

1. **Kernel 4.19.325 (`bengal-perf_defconfig`)**: Enables `CONFIG_PSI=y`, `CONFIG_MEMCG=y`, `CONFIG_MEMCG_SWAP=y`, `CONFIG_CGROUP_FREEZER=y`, `CONFIG_ZRAM=y`, `CONFIG_ZRAM_DEDUP=y`, and `androidboot.memcg=1`.
2. **2 GiB zRAM + Aggressive Swappiness**: `rootdir/etc/fstab.zram` allocates 2 GiB (`2147483648` bytes) with `lz4` and `use_dedup=1`, while `rootdir/etc/init.target.rc` sets `vm.swappiness=160`.
3. **Why ~70% is Normal vs Wasteful**: Linux actively uses unallocated RAM for clean filesystem page cache (`Cached` / `Buffers`) and slab caches (`SReclaimable`). Dropping page cache artificially lowers displayed usage while hurting app launch speed. Real memory pressure comes from **anon memory growth + unrestrained background services/jobs/alarms + excessive swap-in/out thrashing**, measurable via `/proc/pressure/memory` (PSI) and `MemAvailable`.

## 2. Non-Overlapping Memory Accounting (`:core:monitor`)

- **Physical Total**: `MemTotal`
- **Immediately Usable**: `MemAvailable`
- **Active Working Used**: `MemTotal - MemAvailable`
- **Clean Page Cache**: `Buffers + max(0, Cached - Shmem)`
- **Kernel Memory**: `Slab + KernelStack + PageTables + VmallocUsed`
- **Reclaimable**: `SReclaimable + Inactive(file)`
- **App PSS**: Summed per-process `Debug.MemoryInfo.getTotalPss()` and categorized separately so shared pages are never double-counted against `MemTotal`.

## 3. Deep Sleep Implementation (`:core:sleep`)

| State | Standby Bucket | AppOps | Network Policy | Process Handling |
| --- | --- | --- | --- | --- |
| `NORMAL` | `ACTIVE` (10) | `MODE_ALLOWED` | Unrestricted | Standard |
| `SLEEPING` | `RARE` (30) | `RUN_ANY_IN_BACKGROUND = IGNORED` | Allowed | Normal LRU |
| `DEEP_SLEEPING` | `RESTRICTED` (45) | `RUN_ANY` + `RUN_IN_BACKGROUND = IGNORED` | Optional `POLICY_REJECT_METERED_BACKGROUND` | Background trim on transition; auto-wakes when user opens app |
| `NEVER_SLEEPING` | `ACTIVE` (10) | `MODE_ALLOWED` | Unrestricted | Excluded from auto-sleep & auto-clean |

## 4. Safety & Low-Overhead Guarantees

- Zero tight polling loops; UI refreshes only while visible, and background inactivity checks run via WorkManager every 6 hours (`setRequiresBatteryNotLow(true)`).
- Never modifies `/proc/sys/vm/drop_caches`.
- Protects SystemUI, active Launcher, Telephony/IMS, IMEs, Accessibility services, VPNs, active MediaSessions, Alarms, and foreground games.
- Instant **Emergency Disable** clears all `DeviceConfig` overrides back to stock crDroid defaults.
