#!/usr/bin/env bash
set -euo pipefail
source "$(dirname "$0")/env.sh"
if [ -z "${ANDROID_HOME:-}" ]; then echo "Сначала запусти bash scripts/setup-android.sh"; exit 1; fi
case "$(uname -s)-$(uname -m)" in
    Darwin-arm64) image_arch=arm64-v8a ;;
    *-x86_64) image_arch=x86_64 ;;
    *) echo "Используй поддерживаемый Android Emulator хост: macOS ARM64 или x86_64."; exit 1 ;;
esac
image="system-images;android-37.0;default;${image_arch}"
if [ ! -x "$ANDROID_HOME/emulator/emulator" ] || [ ! -f "$ANDROID_HOME/system-images/android-37.0/default/$image_arch/system.img" ]; then
    sdkmanager emulator "$image"
fi
avd_name=ShakeLabApi37
avd_path="$SHAKE_ROOT/.tooling/avd/$avd_name"
export ANDROID_AVD_HOME="$SHAKE_ROOT/.tooling/avd"
mkdir -p "$ANDROID_AVD_HOME"
if [ ! -f "$ANDROID_AVD_HOME/$avd_name.ini" ]; then
    echo no | avdmanager create avd --name "$avd_name" --package "$image" --device pixel_9 --path "$avd_path"
fi
exec emulator -avd "$avd_name" -memory 4096 -no-snapshot "$@"
