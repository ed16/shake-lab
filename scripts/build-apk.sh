#!/usr/bin/env bash
set -euo pipefail
source "$(dirname "$0")/env.sh"
cd "$SHAKE_ROOT"
./gradlew :app:testDebugUnitTest :app:lintDebug :app:assembleDebug "$@"
mkdir -p artifacts
cp app/build/outputs/apk/debug/app-debug.apk artifacts/shake-lab-debug.apk
echo "APK: $SHAKE_ROOT/artifacts/shake-lab-debug.apk"
