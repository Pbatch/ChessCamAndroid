#!/usr/bin/env bash
# Builds ChessCamRecorder's Rust core for Android, which settings.gradle.kts then picks up.
#   ANDROID_NDK_HOME=~/android/android-ndk-r28c scripts/build-core.sh [recorder folder, default ../ChessCamRecorder]
# Needs cargo-ndk (cargo install cargo-ndk) and the Rust targets aarch64-linux-android and x86_64-linux-android.
set -euo pipefail
recorder="${1:-$(cd "$(dirname "$0")/.." && pwd)/../ChessCamRecorder}"
: "${ANDROID_NDK_HOME:?Set ANDROID_NDK_HOME to the NDK root}"
"$recorder/scripts/build-ffi.sh" android
