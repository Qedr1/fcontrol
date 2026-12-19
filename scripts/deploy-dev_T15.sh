#!/usr/bin/env bash
set -euo pipefail

PROJECT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
readonly PROJECT_DIR
readonly DEVICE_SERIAL="${ANDROID_SERIAL:?Set ANDROID_SERIAL to the target device serial}"
readonly APP_APK="${PROJECT_DIR}/app/build/outputs/apk/debug/app-debug.apk"
readonly TEST_APK="${PROJECT_DIR}/app/build/outputs/apk/androidTest/debug/app-debug-androidTest.apk"
readonly LISTENERS=(
    "ru.fcontrol/ru.fcontrol.runtime.IncomingCallListener_T15"
    "ru.fcontrol/ru.fcontrol.runtime.NotificationBadgeListener_T16"
)
readonly MODE="${1:-all}"
[[ $# -le 1 && ( "${MODE}" == "all" || "${MODE}" == "--tests-only" ) ]] || {
    echo "Usage: $0 [--tests-only]" >&2
    exit 2
}

device_model="$(adb -s "${DEVICE_SERIAL}" shell getprop ro.product.model | tr -d '\r')"
[[ "${device_model}" == "SM-G9910" ]] || { echo "Expected SM-G9910, got ${device_model}" >&2; exit 3; }
owner="$(adb -s "${DEVICE_SERIAL}" shell dpm list-owners)"
[[ "${owner}" == *"admin=ru.fcontrol/.admin.FcontrolDeviceAdminReceiver,DeviceOwner"* ]] || {
    echo "ru.fcontrol is not the device owner. Provisioning is not performed by this upgrade script." >&2
    exit 4
}
lock_state="$(adb -s "${DEVICE_SERIAL}" shell dumpsys activity activities | rg 'mLockTaskModeState=')"
[[ "${lock_state}" == *"=NONE"* ]] || {
    echo "Exit child mode through the parent PIN before installing." >&2
    exit 5
}
[[ -f "${TEST_APK}" ]] || { echo "Build :app:assembleDebugAndroidTest first." >&2; exit 6; }
if [[ "${MODE}" == "all" ]]; then
    [[ -f "${APP_APK}" ]] || { echo "Build :app:assembleDebug first." >&2; exit 6; }
    adb -s "${DEVICE_SERIAL}" install -r -t "${APP_APK}"
    installed_path="$(adb -s "${DEVICE_SERIAL}" shell pm path ru.fcontrol | tr -d '\r')"
    [[ "${installed_path}" == package:/* && "${installed_path}" != *$'\n'* ]] || {
        echo "Expected one installed APK." >&2
        exit 7
    }
    installed_path="${installed_path#package:}"
    installed_sha="$(adb -s "${DEVICE_SERIAL}" shell sha256sum "${installed_path}" | awk '{print $1}')"
    built_sha="$(sha256sum "${APP_APK}" | awk '{print $1}')"
    [[ "${installed_sha}" == "${built_sha}" ]] || { echo "Installed APK differs from the build." >&2; exit 8; }
fi
adb -s "${DEVICE_SERIAL}" install -r -t "${TEST_APK}"
if [[ "${MODE}" == "all" ]]; then
    for listener in "${LISTENERS[@]}"; do
        adb -s "${DEVICE_SERIAL}" shell cmd notification allow_listener "${listener}" 0
        listener_deadline=$((SECONDS + 10))
        while true; do
            listeners="$(adb -s "${DEVICE_SERIAL}" shell settings get secure enabled_notification_listeners | tr -d '\r')"
            [[ ":${listeners}:" == *":${listener}:"* ]] && break
            (( SECONDS < listener_deadline )) || { echo "Notification-listener access was not enabled: ${listener}" >&2; exit 9; }
        done
    done
fi
echo "Device upgrade verified. Application data was not cleared."
