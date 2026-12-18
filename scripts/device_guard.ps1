# 実機テスト実行前の安全ガード（Windows / PowerShell 版）。
# - 接続デバイスがちょうど 1 台でなければ中止する（exit 2）。
# - 対象パッケージ以外には一切触らない方針を明示する。
# 使い方: powershell -File scripts/device_guard.ps1

$ErrorActionPreference = 'Stop'
$Pkg = 'com.yunfie.illustia'

$adb = Get-Command adb -ErrorAction SilentlyContinue
if (-not $adb) {
    Write-Error 'adb not found on PATH.'
    exit 3
}

$connected = @(adb devices 2>$null | Select-Object -Skip 1 | Where-Object { $_ -match '\sdevice$' })
if ($connected.Count -ne 1) {
    Write-Host "ERROR: expected exactly 1 connected device, found $($connected.Count). Aborting." -ForegroundColor Red
    adb devices
    exit 2
}

Write-Host "OK: single device attached; target package=$Pkg" -ForegroundColor Green
Write-Host "ALLOWED: install/uninstall of $Pkg, connectedDebugAndroidTest, 'adb logcat --pid' of $Pkg only."
Write-Host "FORBIDDEN: touching other packages, changing system settings, pulling personal data."
