#Requires -Version 5.1
[CmdletBinding()]
param([switch]$Provision)

Set-StrictMode -Version Latest
$ErrorActionPreference = 'Stop'
$root = Split-Path -Parent $PSScriptRoot
$apk = Join-Path $root 'dist/fcontrol.apk'
$admin = 'ru.fcontrol/.admin.FcontrolDeviceAdminReceiver'
$listeners = @(
    'ru.fcontrol/ru.fcontrol.runtime.IncomingCallListener_T15'
    'ru.fcontrol/ru.fcontrol.runtime.NotificationBadgeListener_T16'
)

$hash = (Get-FileHash -LiteralPath $apk -Algorithm SHA256).Hash.ToLowerInvariant()
$checksum = [IO.File]::ReadAllText("$apk.sha256").TrimEnd([char[]]"`r`n")
if ((Get-Item -LiteralPath $apk).Length -eq 0 -or $checksum -cne "$hash  dist/fcontrol.apk") {
    throw 'Missing or invalid APK. Check the SHA-256 checksum.'
}
Write-Host 'SHA-256 OK  dist/fcontrol.apk'

$adb = Join-Path $root 'platform-tools/adb.exe'
if (-not (Test-Path -LiteralPath $adb -PathType Leaf)) {
    $adb = (Get-Command adb.exe -CommandType Application | Select-Object -First 1).Source
}

function Invoke-Adb {
    $result = & $adb @args
    if ($LASTEXITCODE -ne 0) { throw "ADB failed ($LASTEXITCODE): $result" }
    return ($result -join "`n").Trim()
}

$listing = Invoke-Adb devices
$targets = [regex]::Matches($listing, '(?m)^(?!List of devices attached)(\S+)\s+([^\s]+)')
if ($targets.Count -eq 0) { throw 'No device found. Connect a phone and enable USB debugging.' }
$serial = $env:ANDROID_SERIAL
if (-not $serial) {
    if ($targets.Count -eq 1) {
        $serial = $targets[0].Groups[1].Value
    } else {
        Write-Host $listing
        $serial = Read-Host 'Enter the device ID from the first column'
    }
}
$selected = @($targets | Where-Object { $_.Groups[1].Value -ceq $serial })
if ($selected.Count -ne 1) { throw 'Select exactly one device from adb devices.' }
switch ($selected[0].Groups[2].Value) {
    'device' {}
    'unauthorized' { throw 'Unlock the phone and authorize USB debugging.' }
    default { throw "Device '$serial' is not ready. Check adb devices." }
}

function Invoke-PhoneShell {
    Invoke-Adb -s $serial shell @args
}

function Test-FcontrolOwner([string]$Owners) {
    return $Owners.Contains("admin=$admin,DeviceOwner") -or
        $Owners.Contains('admin=ru.fcontrol/ru.fcontrol.admin.FcontrolDeviceAdminReceiver,DeviceOwner')
}

$sdk = Invoke-PhoneShell getprop ro.build.version.sdk
if ($sdk -notmatch '^[0-9]+$' -or [int]$sdk -lt 33) { throw 'Android 13 or later is required.' }
if ((Invoke-PhoneShell am get-current-user) -ne '0') { throw 'Switch to Android user 0.' }

$owners = Invoke-PhoneShell dpm list-owners
$assignOwner = $false
if (Test-FcontrolOwner $owners) {
    if ((Invoke-PhoneShell dumpsys activity activities) -notmatch 'mLockTaskModeState=NONE(\s|$)') {
        throw 'Exit child mode through the parent PIN before installing.'
    }
} elseif ($Provision -and $owners -ceq 'no owners') {
    $accounts = [regex]::Matches((Invoke-PhoneShell dumpsys account), '(?m)^\s*Accounts:\s+([0-9]+)\s*$')
    if ($accounts.Count -ne 1 -or $accounts[0].Groups[1].Value -ne '0') {
        throw 'First setup requires a single account-free user. Check Android accounts.'
    }
    $assignOwner = $true
} else {
    throw 'Expected fcontrol as Device Owner. Use provision-device_T25.ps1 only for first setup.'
}

Invoke-Adb -s $serial install -r -t $apk
$installed = Invoke-PhoneShell pm path ru.fcontrol
if ($installed -notmatch '^package:(/[^\r\n]+)$') { throw 'Expected one installed APK.' }
$installedHash = (Invoke-PhoneShell sha256sum $Matches[1]) -split '\s+'
if ($installedHash[0] -ne $hash) { throw 'Installed APK differs from dist/fcontrol.apk.' }

if ($assignOwner) { Invoke-PhoneShell dpm set-device-owner --user 0 $admin }
if (-not (Test-FcontrolOwner (Invoke-PhoneShell dpm list-owners))) {
    throw 'Device Owner verification failed.'
}
foreach ($listener in $listeners) {
    Invoke-PhoneShell cmd notification allow_listener $listener 0
    $timer = [Diagnostics.Stopwatch]::StartNew()
    while ($true) {
        $enabled = Invoke-PhoneShell settings get secure enabled_notification_listeners
        if (($enabled -split ':') -ccontains $listener) { break }
        if ($timer.Elapsed.TotalSeconds -ge 10) { throw "Notification access not enabled for $listener." }
        Start-Sleep -Milliseconds 200
    }
}
if ($Provision) {
    $launch = Invoke-PhoneShell am start -W -n ru.fcontrol/.ui.MainActivity_T4
    if (-not $launch.Contains('Status: ok')) { throw "Could not start fcontrol: $launch" }
}
Write-Host 'Verified dist/fcontrol.apk, Device Owner and notification access.'
