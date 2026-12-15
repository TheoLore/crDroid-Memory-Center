# Testing & Baseline Validation Protocol (Redmi 9T 4 GB `chime`)

## 1. Automated CI Verification (Verified in GitHub Actions)

- `./gradlew testDebugUnitTest`:
  - `:core:compatibility`: Verifies `chime`/`lime`/`lemon` crDroid 12.14 Android 16 (SDK 36) acceptance and MIUI/HyperOS/One UI/wrong-SDK rejection.
  - `:core:monitor`: Verifies `/proc/meminfo`, `/proc/pressure/memory` PSI, `/sys/block/zram0/mm_stat`, `/proc/swaps`, and `/proc/vmstat` non-overlapping accounting.
  - `:core:apps`: Verifies protection of SystemUI, Launcher, Telephony, IME, Accessibility, VPN, active media, and foreground games.
  - `:core:sleep`: Verifies Deep Sleep policy application, ROM compatibility gating, and automatic wake-up when user opens a deep-slept app.
  - `:core:engine`: Verifies Smart Cleaner real `MemAvailable` delta calculation and auto-respawn suppression.
  - `:core:performance`: Verifies 5 profiles and Emergency Disable stock restore.
- `./gradlew ktlintCheck lintDebug`
- `./gradlew :app:assembleDebug :app:assembleRelease`

## 2. On-Device Baseline & A/B Validation Checklist (Requires Connected Redmi 9T)

Because no physical Redmi 9T (`chime`) was connected during CI build creation, run the following before and after installing the ROM integration:

1. Capture clean-boot baseline (5 min post-boot, idle):
   ```bash
   adb shell dumpsys meminfo --oom
   adb shell cat /proc/meminfo /proc/pressure/memory /sys/block/zram0/mm_stat
   ```
2. Measure cold/warm launch latency and background app retention across 6-app switching.
3. Verify Google Play Services, messaging notifications, phone calls, accessibility, and VPN remain uninterrupted.
4. Run 20-minute gaming session under `GAMING` profile and compare thermal status (`dumpsys thermalservice`) and LMKD kill counts (`logcat -d -s lowmemorykiller`).
