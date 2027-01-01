#!/usr/bin/env bash
set -euo pipefail
SHAKE_SETUP_ROOT="$(cd "$(dirname "$0")/.." && pwd)"
cd "$SHAKE_SETUP_ROOT"
# Compare AWS latest_sha256 with the matching versioned Corretto download.
jdk_version=17.0.21.1.2
case "$(uname -s)-$(uname -m)" in
    Darwin-arm64)
        java_platform=macosx-aarch64
        java_sha=111f743800958e4b013f46a53c7f86dd43a0815a0ca8407a52ed699d2d855b60 ;;
    Darwin-x86_64)
        java_platform=macosx-x64
        java_sha=015521f588ea39cb595a05b8b40ae7151ee6b68ea56813f3011924e2e21cfcb0 ;;
    Linux-x86_64)
        java_platform=linux-x64
        java_sha=d8a350b5988f58e6186ddc1db584af170e9d56862816d4a578e9570d85307e2c ;;
    Linux-aarch64|Linux-arm64)
        java_platform=linux-aarch64
        java_sha=f58bea1d8fca5788081a438e46997af0fe62491ef29b6ba4d9258cbfe8eeb5bb ;;
    *) echo "Неподдерживаемая платформа (см. README)." >&2; exit 1 ;;
esac
# Google repository2-1.xml, command-line tools 19.0 (13114758).
case "$java_platform" in
    macosx-*)
        sdk_os=mac
        sdk_sha=5673201e6f3869f418eeed3b5cb6c4be7401502bd0aae1b12a29d164d647a54e
        java_bin=Contents/Home/bin/java ;;
    linux-*)
        sdk_os=linux
        sdk_sha=7ec965280a073311c339e571cd5de778b9975026cfcbe79f2b1cdcb1e15317ee
        java_bin=bin/java ;;
esac

download_verified() {
    local url=$1 file=$2 expected=$3
    curl -fsSL --proto '=https' --retry 3 -o "$file" "$url"
    if command -v sha256sum >/dev/null; then
        printf '%s  %s\n' "$expected" "$file" | sha256sum -c -
    else
        printf '%s  %s\n' "$expected" "$file" | shasum -a 256 -c -
    fi
}

tools=.tooling/android-sdk/cmdline-tools/latest
mkdir -p .tooling
stage=$(mktemp -d .tooling/setup.XXXXXXXX)
trap 'rm -rf "$stage"' EXIT

# Never merge a staged archive into an incomplete existing installation.
check_install() {
    local target=$1 executable=$2
    if [[ ! -x "$target/$executable" && ( -e "$target" || -L "$target" ) ]]; then
        echo "Проверь неполную установку в $target." >&2
        exit 1
    fi
}
check_install .tooling/jdk "$java_bin"
check_install "$tools" bin/sdkmanager
if [[ ! -x ".tooling/jdk/$java_bin" ]]; then
    download_verified "https://corretto.aws/downloads/resources/$jdk_version/amazon-corretto-$jdk_version-$java_platform.tar.gz" "$stage/jdk.tar.gz" "$java_sha"
    mkdir "$stage/jdk"
    tar -xzf "$stage/jdk.tar.gz" -C "$stage/jdk" --strip-components=1
    test -x "$stage/jdk/$java_bin"
fi
if [[ ! -x "$tools/bin/sdkmanager" ]]; then
    download_verified "https://dl.google.com/android/repository/commandlinetools-${sdk_os}-13114758_latest.zip" "$stage/tools.zip" "$sdk_sha"
    unzip -q "$stage/tools.zip" -d "$stage"
    test -x "$stage/cmdline-tools/bin/sdkmanager"
fi
if [[ -d "$stage/cmdline-tools" ]]; then
    mkdir -p "$(dirname "$tools")"
    mv "$stage/cmdline-tools" "$tools"
fi
if [[ -d "$stage/jdk" ]]; then
    mv "$stage/jdk" .tooling/jdk
fi
source scripts/env.sh
export ANDROID_HOME="$SHAKE_SETUP_ROOT/.tooling/android-sdk"
echo "Далее Android SDK предложит принять лицензии Google."
"$ANDROID_HOME/cmdline-tools/latest/bin/sdkmanager" --licenses
"$ANDROID_HOME/cmdline-tools/latest/bin/sdkmanager" 'platform-tools' 'platforms;android-36' 'build-tools;35.0.0'
echo "Готово. Сборка: bash scripts/build-apk.sh"
