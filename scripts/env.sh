#!/usr/bin/env bash
# Source this file from any directory. Existing Android Studio installations also work.
SHAKE_ROOT="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
if [ -d "$SHAKE_ROOT/.tooling/jdk/Contents/Home" ]; then
    export JAVA_HOME="$SHAKE_ROOT/.tooling/jdk/Contents/Home"
elif [ -d "$SHAKE_ROOT/.tooling/jdk/bin" ]; then
    export JAVA_HOME="$SHAKE_ROOT/.tooling/jdk"
fi
if [ -d "$SHAKE_ROOT/.tooling/android-sdk/platforms" ]; then
    export ANDROID_HOME="$SHAKE_ROOT/.tooling/android-sdk"
elif [ -z "${ANDROID_HOME:-}" ] && [ -d "$HOME/Library/Android/sdk" ]; then
    export ANDROID_HOME="$HOME/Library/Android/sdk"
elif [ -z "${ANDROID_HOME:-}" ] && [ -d "$HOME/Android/Sdk" ]; then
    export ANDROID_HOME="$HOME/Android/Sdk"
fi
export ANDROID_USER_HOME="$SHAKE_ROOT/.tooling/android-user"
export GRADLE_USER_HOME="$SHAKE_ROOT/.tooling/gradle-user"
if [ -n "${JAVA_HOME:-}" ]; then export PATH="$JAVA_HOME/bin:$PATH"; fi
if [ -n "${ANDROID_HOME:-}" ]; then export PATH="$ANDROID_HOME/platform-tools:$ANDROID_HOME/emulator:$ANDROID_HOME/cmdline-tools/latest/bin:$PATH"; fi
