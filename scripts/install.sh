#!/usr/bin/env bash
set -euo pipefail
source "$(dirname "$0")/env.sh"
if ! command -v adb >/dev/null; then echo "ADB не найден. Запусти scripts/setup-android.sh или установи Platform Tools в Android Studio."; exit 1; fi
if [[ ${1:-} == --apk ]]; then
    apk=${2:?Specify a debug APK path}
    shift 2
else
    apk="$SHAKE_ROOT/artifacts/shake-lab-debug.apk"
    if [[ ! -f "$apk" ]]; then bash "$SHAKE_ROOT/scripts/build-apk.sh"; fi
fi
component=$(python3 "$SHAKE_ROOT/scripts/apk.py" "$apk")
adb "$@" install -r "$apk"
adb "$@" shell am start -n "$component"
