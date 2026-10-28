#!/usr/bin/env bash
set -euo pipefail
SHAKE_SETUP_ROOT="$(cd "$(dirname "$0")/.." && pwd)"
cd "$SHAKE_SETUP_ROOT"
case "$(uname -s)" in
    Darwin) sdk_os=mac; java_os=macos ;;
    Linux) sdk_os=linux; java_os=linux ;;
    *) echo "На Windows открой проект в Android Studio (см. README)."; exit 1 ;;
esac
case "$(uname -m)" in
    arm64|aarch64) java_arch=aarch64 ;;
    x86_64) java_arch=x64 ;;
    *) echo "Неизвестная архитектура JDK"; exit 1 ;;
esac
mkdir -p .tooling/downloads .tooling/jdk .tooling/android-sdk/cmdline-tools
if [ ! -x .tooling/jdk/Contents/Home/bin/java ] && [ ! -x .tooling/jdk/bin/java ]; then
    echo "Загружаем Amazon Corretto JDK 17…"
    curl -fL --retry 3 -o .tooling/downloads/corretto.tar.gz "https://corretto.aws/downloads/latest/amazon-corretto-17-${java_arch}-${java_os}-jdk.tar.gz"
    tar -xzf .tooling/downloads/corretto.tar.gz -C .tooling/jdk --strip-components=1
fi
if [ ! -x .tooling/android-sdk/cmdline-tools/latest/bin/sdkmanager ]; then
    echo "Загружаем Android Command Line Tools…"
    curl -fL --retry 3 -o .tooling/downloads/commandline.zip "https://dl.google.com/android/repository/commandlinetools-${sdk_os}-13114758_latest.zip"
    unzip -q .tooling/downloads/commandline.zip -d .tooling/android-sdk/cmdline-tools
    mv .tooling/android-sdk/cmdline-tools/cmdline-tools .tooling/android-sdk/cmdline-tools/latest
fi
source scripts/env.sh
export ANDROID_HOME="$SHAKE_SETUP_ROOT/.tooling/android-sdk"
echo "Далее Android SDK предложит принять лицензии Google."
"$ANDROID_HOME/cmdline-tools/latest/bin/sdkmanager" --licenses
"$ANDROID_HOME/cmdline-tools/latest/bin/sdkmanager" 'platform-tools' 'platforms;android-35' 'build-tools;35.0.0'
echo "Готово. Сборка: bash scripts/build-apk.sh"
