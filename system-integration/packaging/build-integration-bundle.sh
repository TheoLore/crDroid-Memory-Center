#!/usr/bin/env bash
set -euo pipefail

# Packages compiled MemoryCenter APK(s), Soong Android.bp, privapp-permissions XML,
# SELinux policy, and crDroid 12.14 (16.0) integration patches into a verifiable release bundle.

ROOT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")/../.." && pwd)"
OUT_DIR="${1:-${ROOT_DIR}/dist}"
BUNDLE_STAGE="${OUT_DIR}/bundle_stage"

rm -rf "${BUNDLE_STAGE}"
mkdir -p "${BUNDLE_STAGE}/system_ext/priv-app/MemoryCenter" \
         "${BUNDLE_STAGE}/system_ext/etc/permissions" \
         "${BUNDLE_STAGE}/source-tree/packages/apps/MemoryCenter" \
         "${BUNDLE_STAGE}/recovery"

APK_RELEASE="${ROOT_DIR}/app/build/outputs/apk/release/app-release-unsigned.apk"
APK_DEBUG="${ROOT_DIR}/app/build/outputs/apk/debug/app-debug.apk"

if [[ -f "${APK_RELEASE}" ]]; then
    cp "${APK_RELEASE}" "${BUNDLE_STAGE}/system_ext/priv-app/MemoryCenter/MemoryCenter-unsigned.apk"
fi
if [[ -f "${APK_DEBUG}" ]]; then
    cp "${APK_DEBUG}" "${BUNDLE_STAGE}/MemoryCenter-dev-debug.apk"
fi

cp "${ROOT_DIR}/system-integration/permissions/privapp-permissions-org.crdroid.memorycenter.xml" \
   "${BUNDLE_STAGE}/system_ext/etc/permissions/"
cp "${ROOT_DIR}/system-integration/Android.bp" \
   "${BUNDLE_STAGE}/source-tree/packages/apps/MemoryCenter/Android.bp"
cp -R "${ROOT_DIR}/system-integration/sepolicy" "${BUNDLE_STAGE}/"
cp -R "${ROOT_DIR}/system-integration/patches" "${BUNDLE_STAGE}/"
cp "${ROOT_DIR}/system-integration/recovery/rollback-memory-center.sh" "${BUNDLE_STAGE}/recovery/"
cp "${ROOT_DIR}/README.md" "${ROOT_DIR}/docs/"*.md "${BUNDLE_STAGE}/" 2>/dev/null || true

mkdir -p "${OUT_DIR}"
BUNDLE_ZIP="${OUT_DIR}/crDroid-Memory-Center-12.14-chime-integration.zip"
rm -f "${BUNDLE_ZIP}"
(cd "${BUNDLE_STAGE}" && zip -rq "${BUNDLE_ZIP}" .)

(
    cd "${OUT_DIR}"
    rm -f SHA256SUMS.txt
    for f in *.zip *.apk; do
        [[ -f "$f" ]] && sha256sum "$f" >> SHA256SUMS.txt
    done
)

echo "Built bundle: ${BUNDLE_ZIP}"
cat "${OUT_DIR}/SHA256SUMS.txt"
