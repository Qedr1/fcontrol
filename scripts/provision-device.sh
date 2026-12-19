#!/usr/bin/env bash
set -euo pipefail

readonly EXPECTED_MODEL="SM-G9910"
readonly PACKAGE_NAME="ru.fcontrol"
readonly ADMIN_COMPONENT="ru.fcontrol/ru.fcontrol.admin.FcontrolDeviceAdminReceiver"
readonly PROJECT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
readonly GRADLEW="${PROJECT_DIR}/gradlew_T4"
readonly APK="${PROJECT_DIR}/app/build/outputs/apk/debug/app-debug.apk"

device_model="$(adb shell getprop ro.product.model | tr -d '\r')"
if [[ "${device_model}" != "${EXPECTED_MODEL}" ]]; then
    echo "Отказ: ожидался ${EXPECTED_MODEL}, подключён ${device_model:-неизвестный телефон}." >&2
    exit 2
fi

owner_output="$(adb shell dpm list-owners)"
if [[ "${owner_output}" == *"${PACKAGE_NAME}"* ]]; then
    echo "fcontrol уже назначен Device Owner."
elif [[ "${owner_output}" != *"no owners"* ]]; then
    echo "Отказ: на телефоне уже назначен другой владелец политики." >&2
    exit 3
else
    account_line="$(adb shell dumpsys account | rg -o 'Accounts: [0-9]+' | head -n 1 || true)"
    if [[ -z "${account_line}" ]]; then
        echo "Отказ: не удалось надёжно определить количество аккаунтов на телефоне." >&2
        exit 4
    fi
    account_entries="${account_line##* }"
    if [[ "${account_entries}" != "0" ]]; then
        echo "Отказ: телефон содержит записи аккаунтов. Удалите аккаунты самостоятельно или отдельно разрешите factory reset." >&2
        exit 4
    fi
fi

ANDROID_HOME=/opt/android-sdk "${GRADLEW}" :app:assembleDebug
mkdir -p "${PROJECT_DIR}/dist"
cp "${APK}" "${PROJECT_DIR}/dist/fcontrol.apk"
sha256sum "${PROJECT_DIR}/dist/fcontrol.apk" > "${PROJECT_DIR}/dist/fcontrol.apk.sha256"

adb install -r -t "${PROJECT_DIR}/dist/fcontrol.apk"
if [[ "${owner_output}" != *"${PACKAGE_NAME}"* ]]; then
    adb shell dpm set-device-owner "${ADMIN_COMPONENT}"
fi

verified_owner="$(adb shell dpm list-owners)"
if [[ "${verified_owner}" != *"${PACKAGE_NAME}"* ]]; then
    echo "Ошибка: Device Owner не подтверждён после provisioning." >&2
    exit 5
fi

adb shell am start -W -n "${PACKAGE_NAME}/ru.fcontrol.ui.MainActivity_T4"

echo "Готово: ${PACKAGE_NAME} назначен Device Owner на ${EXPECTED_MODEL}."
cat "${PROJECT_DIR}/dist/fcontrol.apk.sha256"
