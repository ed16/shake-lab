#!/usr/bin/env bash
set -euo pipefail
source "$(dirname "$0")/env.sh"
cd "$SHAKE_ROOT"
if ! command -v adb >/dev/null; then echo "ADB не найден. Запусти scripts/setup-android.sh или установи Platform Tools в Android Studio."; exit 1; fi
if [ ! -f artifacts/shake-lab-debug.apk ]; then bash scripts/build-apk.sh; fi
adb "$@" install -r artifacts/shake-lab-debug.apk
adb "$@" shell am start -n com.shakelab.app/.MainActivity
