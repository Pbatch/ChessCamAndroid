#!/usr/bin/env bash
# Checks everything: ktlint's formatting (--format to fix it), then the unit tests, Android Lint and a debug build.
set -euo pipefail
cd "$(dirname "$0")/.."
ktlint "$@" 'app/src/**/*.kt' '*.kts' 'app/*.kts'
./gradlew :app:testDebugUnitTest :app:lintDebug :app:assembleDebug --continue
