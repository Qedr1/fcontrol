#!/usr/bin/env bash
set -euo pipefail

PROJECT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
cd "$PROJECT_DIR"
readonly MODE="${1-dist}"
readonly TEST_APK="app/build/outputs/apk/androidTest/debug/app-debug-androidTest.apk"
readonly ADMIN="ru.fcontrol/.admin.FcontrolDeviceAdminReceiver"
readonly LISTENERS=(
    "ru.fcontrol/ru.fcontrol.runtime.IncomingCallListener_T15"
    "ru.fcontrol/ru.fcontrol.runtime.NotificationBadgeListener_T16"
)

fail() {
    echo "$1" >&2
    exit "${2:-1}"
}

readonly USAGE="Usage: $0 [dist|all|--tests-only|--provision]"
[[ $# -le 1 ]] || fail "$USAGE" 2
case "$MODE" in
    dist|--provision)
        apk=dist/fcontrol.apk
        # Compare the complete entry so a checksum for a different file cannot authorize installation.
        [[ -s "$apk" && -f "$apk.sha256" ]] || fail "Missing $apk or $apk.sha256" 6
        digest="$(sha256sum "$apk")"
        [[ "$digest" == "$(<"$apk.sha256")" ]] || fail "SHA-256 mismatch for $apk" 6
        echo "SHA-256 OK  $apk"
        ;;
    all|--tests-only)
        [[ -s "$TEST_APK" ]] || fail "Build :app:assembleDebugAndroidTest first." 6
        if [[ "$MODE" == all ]]; then
            apk=app/build/outputs/apk/debug/app-debug.apk
            [[ -s "$apk" ]] || fail "Build :app:assembleDebug first." 6
            digest="$(sha256sum "$apk")"
        fi
        ;;
    *) fail "$USAGE" 2 ;;
esac

serial="${ANDROID_SERIAL:-}"
if [[ -z "$serial" && "$MODE" == --provision ]]; then
    serial="$(adb get-serialno)"
fi
[[ -n "$serial" && "$serial" != unknown ]] || fail "Set ANDROID_SERIAL to the target device serial." 2
device=(adb -s "$serial")
device_model="$("${device[@]}" shell getprop ro.product.model | tr -d '\r')"
[[ "$device_model" == SM-G9910 ]] || fail "Expected SM-G9910, got $device_model" 3
[[ "$("${device[@]}" shell am get-current-user | tr -d '\r')" == 0 ]] || fail "Switch to Android user 0." 3

has_owner() {
    [[ "$1" == *"admin=$ADMIN,DeviceOwner"* ||
       "$1" == *"admin=ru.fcontrol/ru.fcontrol.admin.FcontrolDeviceAdminReceiver,DeviceOwner"* ]]
}

owner="$("${device[@]}" shell dpm list-owners | tr -d '\r')"
assign_owner=false
if has_owner "$owner"; then
    lock_state="$("${device[@]}" shell dumpsys activity activities)"
    [[ "$lock_state" =~ mLockTaskModeState=NONE([[:space:]]|$) ]] ||
        fail "Exit child mode through the parent PIN before installing." 5
elif [[ "$MODE" == --provision && "$owner" == *"no owners"* ]]; then
    accounts="$("${device[@]}" shell dumpsys account | tr -d '\r' | awk '/^[[:space:]]*Accounts:[[:space:]]+[0-9]+[[:space:]]*$/ {print $2}')"
    [[ "$accounts" == 0 ]] || fail "First setup requires a single account-free user. Check Android accounts." 4
    assign_owner=true
else
    fail "Expected fcontrol as Device Owner. Use provision-device.sh only for first setup." 4
fi

if [[ "$MODE" != --tests-only ]]; then
    "${device[@]}" install -r -t "$apk"
    installed_path="$("${device[@]}" shell pm path ru.fcontrol | tr -d '\r')"
    [[ "$installed_path" == package:/* && "$installed_path" != *$'\n'* ]] || fail "Expected one installed APK." 7
    installed_sha="$("${device[@]}" shell sha256sum "${installed_path#package:}" | awk '{print $1}')"
    [[ "$installed_sha" == "${digest%% *}" ]] || fail "Installed APK differs from $apk." 8

    if [[ "$assign_owner" == true ]]; then
        "${device[@]}" shell dpm set-device-owner "$ADMIN"
    fi
    verified_owner="$("${device[@]}" shell dpm list-owners)"
    has_owner "$verified_owner" || fail "Device Owner verification failed." 4

    for listener in "${LISTENERS[@]}"; do
        "${device[@]}" shell cmd notification allow_listener "$listener" 0
        deadline=$((SECONDS + 10))
        while true; do
            listeners="$("${device[@]}" shell settings get secure enabled_notification_listeners | tr -d '\r')"
            [[ ":${listeners}:" == *":$listener:"* ]] && break
            (( SECONDS < deadline )) || fail "Notification access not enabled for $listener." 9
            sleep 0.2
        done
    done
    if [[ "$MODE" == --provision ]]; then
        "${device[@]}" shell am start -W -n ru.fcontrol/.ui.MainActivity_T4
    fi
    echo "Verified $apk, Device Owner and notification access."
fi
if [[ "$MODE" == all || "$MODE" == --tests-only ]]; then
    "${device[@]}" install -r -t "$TEST_APK"
fi
