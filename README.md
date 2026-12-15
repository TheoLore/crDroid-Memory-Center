# crDroid Memory Center (`org.crdroid.memorycenter`)

System-integrated Android 16 memory manager, real-time kernel RAM/zRAM/PSI monitor, Samsung Device Care-inspired Sleep & Deep Sleep engine, and Smart RAM Cleaner built specifically for the **Xiaomi Redmi 9T (`chime` / `lime` / `lemon`) running crDroid 12.14 (Android 16, SDK 36)**.

## Strict Target Compatibility

- **Supported Device**: Xiaomi Redmi 9T (`chime` build target; `lime` / `lemon` runtime SKU via `libinit`)
- **Chipset**: Qualcomm Snapdragon 662 (SM6115, `ro.board.platform=bengal`), 4 GB LPDDR4X
- **Supported OS / ROM**: crDroid 12.14 (`ro.crdroid.build.version=12.14`, Android 16 / SDK 36)
- **Unsupported Systems**: Refuses to apply active management policies on MIUI, HyperOS, Samsung One UI, other custom ROMs, other devices, or other Android versions.

## Modules

| Module | Responsibility |
| --- | --- |
| `:app` | Material 3 / Material You UI, Dashboard, Cleaner, 8-category App Manager, Policies, Quick Settings tile, Boot/Wake receivers, WorkManager worker |
| `:core:compatibility` | Strict ROM, SDK, SoC, and `chime`/`lime` variant verification gate |
| `:core:monitor` | Non-overlapping `/proc/meminfo`, `/proc/pressure/memory` (PSI), `/sys/block/zram0/mm_stat`, `/proc/vmstat`, and PSS accounting |
| `:core:system` | Privileged Android 16 platform service bridge (`UsageStatsManager`, `AppOpsManager`, `NetworkPolicyManager`, `ActivityManager`, `DeviceConfig`) |
| `:core:apps` | 8-category application inventory and critical safety classifier (SystemUI, Launcher, Telephony, IME, Accessibility, VPN, Media, Games) |
| `:core:sleep` | Persistent 3-state Sleep / Deep Sleep controller (App Standby Buckets + AppOps + NetworkPolicy + user-launch auto-wake; never disables packages) |
| `:core:engine` | Verifiable 7-step Smart RAM Cleaner with measured before/after `MemAvailable` deltas and respawn suppression |
| `:core:performance` | 5 adaptive profiles (`BALANCED`, `PERFORMANCE`, `GAMING`, `BATTERY`, `MANUAL`) + instant Emergency Disable rollback |
| `:core:diagnostics` | Ring-buffer audit log and JSON diagnostic export |
| `:system-stubs` | Compile-only AOSP hidden API stubs for Gradle/CI builds (bypassed by `platform_apis: true` in crDroid Soong builds) |

## System Integration (`system-integration/`)

- `Android.bp`: Soong privileged `system_ext` build rule (`certificate: "platform"`, `privileged: true`, `platform_apis: true`).
- `permissions/privapp-permissions-org.crdroid.memorycenter.xml`: Least-privilege allowlist.
- `sepolicy/private/`: Dedicated `memorycenter_app` domain for `/proc/meminfo`, `/proc/pressure/memory`, `/sys/block/zram0/*`, and system service calls.
- `patches/`: Source patches for `packages/apps/crDroidSettings`, `frameworks/base`, `device/xiaomi/chime`, and `vendor/crdroid` (`16.0` branches).

## Quick Start

See [docs/INSTALLATION.md](docs/INSTALLATION.md), [docs/ARCHITECTURE.md](docs/ARCHITECTURE.md), and [docs/TESTING_AND_BASELINE.md](docs/TESTING_AND_BASELINE.md).
