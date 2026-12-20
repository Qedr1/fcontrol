#!/usr/bin/env bash
set -euo pipefail

PROJECT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
readonly PROJECT_DIR
readonly GRADLEW="${PROJECT_DIR}/gradlew_T4"
readonly TEST_REGISTRY="${PROJECT_DIR}/app/src/androidTest/functional-tests_T4.tsv"
readonly REPORT_DIR="${PROJECT_DIR}/app/build/outputs/androidTest-results/connected/debug"
readonly APP_APK="${PROJECT_DIR}/app/build/outputs/apk/debug/app-debug.apk"
readonly TEST_APK="${PROJECT_DIR}/app/build/outputs/apk/androidTest/debug/app-debug-androidTest.apk"
readonly ORCHESTRATOR_APK="/root/.gradle/caches/modules-2/files-2.1/androidx.test/orchestrator/1.6.1/1bebfe617034ce61d85192c0dcebf884cff77b99/orchestrator-1.6.1.apk"
readonly TEST_SERVICES_APK="/root/.gradle/caches/modules-2/files-2.1/androidx.test.services/test-services/1.6.0/bb413f9b14b0bb96c17f3b1c6411845b4dcbcc03/test-services-1.6.0.apk"

# The full test suite clears app data and reboots the selected test device.
: "${ANDROID_SERIAL:?Укажите ANDROID_SERIAL тестового устройства. Прогон удалит данные приложения и перезагрузит устройство.}"
[[ "$(adb get-serialno)" == "$ANDROID_SERIAL" ]] || exit 2
[[ "$(adb shell am get-current-user | tr -d '\r')" == 0 ]] || { echo "Требуется пользователь Android 0." >&2; exit 2; }

original_stay_on="$(adb shell settings get global stay_on_while_plugged_in | tr -d '\r')"
original_screen_timeout="$(adb shell settings get system screen_off_timeout | tr -d '\r')"
original_lock_timeout="$(adb shell settings get secure lock_screen_lock_after_timeout | tr -d '\r')"
restore_display_policy() {
    if [[ "${original_stay_on}" == "null" ]]; then
        adb shell settings delete global stay_on_while_plugged_in >/dev/null 2>&1 || true
    else
        adb shell settings put global stay_on_while_plugged_in "${original_stay_on}" >/dev/null 2>&1 || true
    fi
    adb shell settings put system screen_off_timeout "${original_screen_timeout}" >/dev/null 2>&1 || true
    adb shell settings put secure lock_screen_lock_after_timeout "${original_lock_timeout}" >/dev/null 2>&1 || true
}
trap restore_display_policy EXIT
adb shell svc power stayon true
adb shell settings put system screen_off_timeout 1800000
adb shell settings put secure lock_screen_lock_after_timeout 1800000
adb shell input keyevent KEYCODE_WAKEUP
adb shell wm dismiss-keyguard

if [[ "${1:-}" == "--negative-control" ]]; then
    started="$(mktemp)"
    trap 'rm -f -- "$started"; restore_display_policy' EXIT
    set +e
    ANDROID_HOME=/opt/android-sdk "${GRADLEW}" :app:connectedDebugAndroidTest
    test_status=$?
    set -e
    if [[ "${test_status}" == "0" ]]; then
        echo "Ошибка: отрицательный контроль неожиданно прошёл." >&2
        exit 3
    fi
    expected_count="$(awk 'NR > 1 && NF { count++ } END { print count + 0 }' "${TEST_REGISTRY}")"
    reports=()
    for file in "$REPORT_DIR"/TEST-*.xml; do
        if [[ -f "$file" && "$file" -nt "$started" ]]; then reports+=("$file"); fi
    done
    [[ ${#reports[@]} == 1 ]] || { echo "Ожидается один новый отчёт Gradle." >&2; exit 5; }
    TEST_REPORT="${reports[0]}"
    report_tests="$(head -n 2 "${TEST_REPORT}" | rg -o 'tests="[0-9]+"' | head -n 1 | rg -o '[0-9]+')"
    report_failures="$(head -n 2 "${TEST_REPORT}" | rg -o 'failures="[0-9]+"' | head -n 1 | rg -o '[0-9]+')"
    if [[ "${report_tests}" != "${expected_count}" || "${report_failures}" != "${expected_count}" ]]; then
        echo "Ошибка: отрицательный контроль ожидал ${expected_count} функциональных отказов, получено tests=${report_tests}, failures=${report_failures}." >&2
        exit 5
    fi
    echo "Отрицательный контроль: все ${expected_count} сценариев ожидаемо остановлены отсутствием Device Owner."
    exit 0
fi

owner_output="$(adb shell dpm list-owners)"
if [[ "${owner_output}" != *"ru.fcontrol"* ]]; then
    echo "Отказ: сначала назначьте ru.fcontrol Device Owner через provision-device.sh." >&2
    exit 4
fi

ANDROID_HOME=/opt/android-sdk "${GRADLEW}" :app:assembleDebug :app:assembleDebugAndroidTest

installed_path="$(adb shell pm path ru.fcontrol | sed 's/package://' | tr -d '\r')"
installed_sha="$(adb shell sha256sum "${installed_path}" | awk '{print $1}')"
built_sha="$(sha256sum "${APP_APK}" | awk '{print $1}')"
if [[ "${installed_sha}" != "${built_sha}" ]]; then
    echo "Отказ: установленный Device Owner APK не совпадает с текущей сборкой. Повторите provisioning до настройки PIN." >&2
    exit 5
fi

usage_access="$(adb shell appops get ru.fcontrol android:get_usage_stats 2>/dev/null || true)"
if [[ "${usage_access}" != *"allow"* ]]; then
    echo "Отказ: включите для fcontrol доступ к статистике использования." >&2
    exit 6
fi

adb install -r -t "${TEST_SERVICES_APK}"
adb install -r -t "${ORCHESTRATOR_APK}"
adb install -r -t "${TEST_APK}"

# Resolve the package on the phone.
# shellcheck disable=SC2016
test_output="$(adb shell 'CLASSPATH=$(pm path androidx.test.services) app_process / androidx.test.services.shellexecutor.ShellMain am instrument -w -e clearPackageData true -e targetInstrumentation ru.fcontrol.test/androidx.test.runner.AndroidJUnitRunner androidx.test.orchestrator/.AndroidTestOrchestrator')"
echo "${test_output}"
expected_count="$(awk 'NR > 1 && NF { count++ } END { print count + 0 }' "${TEST_REGISTRY}")"
[[ "${test_output}" == *"OK (${expected_count} tests)"* ]] || { echo "Ошибка: полный телефонный прогон не прошёл все ${expected_count} сценариев." >&2; exit 7; }

recovery_test_output="$(adb shell am instrument -w \
    -e class ru.fcontrol.RebootRecoveryTest_T4 \
    ru.fcontrol.test/androidx.test.runner.AndroidJUnitRunner)"
echo "${recovery_test_output}"
[[ "${recovery_test_output}" == *"OK (1 test)"* ]] || { echo "Ошибка: подготовка реальной перезагрузки не прошла." >&2; exit 8; }

adb reboot
timeout 180s adb wait-for-device
boot_deadline=$((SECONDS + 180))
while [[ "$(adb shell getprop sys.boot_completed | tr -d '\r')" != "1" ]]; do
    if (( SECONDS >= boot_deadline )); then
        echo "Ошибка: телефон не завершил загрузку за 180 секунд." >&2
        exit 9
    fi
    sleep 2
done
adb shell input keyevent KEYCODE_WAKEUP
adb shell wm dismiss-keyguard

recovery_deadline=$((SECONDS + 30))
while true; do
    owner_after_reboot="$(adb shell dpm list-owners)"
    home_after_reboot="$(adb shell cmd package resolve-activity --brief -a android.intent.action.MAIN -c android.intent.category.HOME)"
    policy_after_reboot="$(adb shell dumpsys device_policy)"
    service_after_reboot="$(adb shell dumpsys activity services ru.fcontrol)"
    foreground_after_reboot="$(adb shell dumpsys activity activities | rg -m 1 'mResumedActivity|topResumedActivity' || true)"
    if [[ "${owner_after_reboot}" == *"ru.fcontrol"* &&
        "${home_after_reboot}" == *"ru.fcontrol"* &&
        "${policy_after_reboot}" == *"ru.fcontrol"* &&
        "${service_after_reboot}" == *"UsageMonitorService_T4"* &&
        "${foreground_after_reboot}" == *"ru.fcontrol"* ]]; then
        break
    fi
    if (( SECONDS >= recovery_deadline )); then
        break
    fi
    sleep 1
done

[[ "${owner_after_reboot}" == *"ru.fcontrol"* ]] || { echo "Ошибка: Device Owner не восстановлен." >&2; exit 10; }
[[ "${home_after_reboot}" == *"ru.fcontrol"* ]] || { echo "Ошибка: fcontrol не восстановлен как Home." >&2; exit 11; }
[[ "${policy_after_reboot}" == *"ru.fcontrol"* ]] || { echo "Ошибка: политика fcontrol отсутствует после загрузки." >&2; exit 12; }
[[ "${service_after_reboot}" == *"UsageMonitorService_T4"* ]] || { echo "Ошибка: монитор использования не запущен после загрузки." >&2; exit 13; }
[[ "${foreground_after_reboot}" == *"ru.fcontrol"* ]] || { echo "Ошибка: детский экран не восстановлен после загрузки." >&2; exit 14; }

echo "Все зарегистрированные сценарии и реальная перезагрузка телефона прошли."
