#!/usr/bin/env bash
# 実機テスト実行前の安全ガード。
# - 接続デバイスがちょうど 1 台でなければ中止する。
# - 対象パッケージ以外には一切触らない方針を明示する。
# 使い方: bash scripts/device_guard.sh
set -euo pipefail

PKG="com.yunfie.illustia"

if ! command -v adb >/dev/null 2>&1; then
  echo "ERROR: adb not found on PATH." >&2
  exit 3
fi

COUNT=$(adb devices | awk 'NR>1 && $2=="device"' | wc -l | tr -d ' ')
if [ "$COUNT" -ne 1 ]; then
  echo "ERROR: expected exactly 1 connected device, found $COUNT. Aborting." >&2
  echo "       (devices with state != 'device' are ignored; check 'adb devices')" >&2
  adb devices >&2
  exit 2
fi

echo "OK: single device attached; target package=$PKG"
echo "ALLOWED: install/uninstall of $PKG, connectedDebugAndroidTest, 'adb logcat --pid' of $PKG only."
echo "FORBIDDEN: touching other packages, changing system settings, pulling personal data."
