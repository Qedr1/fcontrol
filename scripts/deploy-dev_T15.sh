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

apk_digest() {
    if command -v sha256sum >/dev/null; then
        sha256sum "$1"
    else
        shasum -a 256 "$1"
    fi
}

readonly USAGE="Usage: $0 [dist|all|--tests-only|--provision]"
[[ $# -le 1 ]] || fail "$USAGE" 2
case "$MODE" in
    dist|--provision)
        apk=dist/fcontrol.apk
        # Compare the complete entry so a checksum for a different file cannot authorize installation.
        [[ -s "$apk" && -f "$apk.sha256" ]] || fail "Missing $apk or $apk.sha256" 6
        digest="$(apk_digest "$apk")"
        [[ "$digest" == "$(<"$apk.sha256")" ]] || fail "SHA-256 mismatch for $apk" 6
        echo "SHA-256 OK  $apk"
        ;;
    all|--tests-only)
        [[ -s "$TEST_APK" ]] || fail "Build :app:assembleDebugAndroidTest first." 6
        if [[ "$MODE" == all ]]; then
            apk=app/build/outputs/apk/debug/app-debug.apk
            [[ -s "$apk" ]] || fail "Build :app:assembleDebug first." 6
            digest="$(apk_digest "$apk")"
        fi
        ;;
    *) fail "$USAGE" 2 ;;
esac

targets="$(adb devices | tr -d '\r' | awk 'NR > 1 && NF >= 2 {print $1, $2}')"
[[ -n "$targets" ]] || fail "No device found. Connect a phone and enable USB debugging." 2
serial="${ANDROID_SERIAL:-}"
if [[ -z "$serial" ]]; then
    if [[ "$targets" == *$'\n'* ]]; then
        printf '%s\n' "$targets" >&2
        read -r -p "Enter the device ID from the first column: " serial || fail "Select one device." 2
    else
        serial="${targets%% *}"
    fi
fi
state="$(while read -r id status; do
    if [[ "$id" == "$serial" ]]; then printf '%s\n' "$status"; fi
done <<< "$targets")"
case "$state" in
    device) ;;
    unauthorized) fail "Unlock the phone and authorize USB debugging." 2 ;;
    no) fail "No USB permissions. Check the udev rules and group membership." 2 ;;
    *) fail "Device '$serial' is missing, offline or ambiguous. Check adb devices." 2 ;;
esac
device=(adb -s "$serial")
sdk="$("${device[@]}" shell getprop ro.build.version.sdk | tr -d '\r')"
[[ "$sdk" =~ ^[0-9]+$ && "$sdk" -ge 33 ]] || fail "Android 13 or later is required." 3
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
elif [[ "$MODE" == --provision && "$owner" =~ ^[[:space:]]*no[[:space:]]+owners[[:space:]]*$ ]]; then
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
        "${device[@]}" shell dpm set-device-owner --user 0 "$ADMIN"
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
        launch="$("${device[@]}" shell am start -W -n ru.fcontrol/.ui.MainActivity_T4)"
        [[ "$launch" == *"Status: ok"* ]] || fail "Could not start fcontrol: $launch" 10
    fi
    echo "Verified $apk, Device Owner and notification access."
fi
if [[ "$MODE" == all || "$MODE" == --tests-only ]]; then
    "${device[@]}" install -r -t "$TEST_APK"
fi
