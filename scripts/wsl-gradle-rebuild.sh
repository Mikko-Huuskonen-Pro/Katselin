#!/usr/bin/env bash
set -euo pipefail
export PATH="$HOME/.cargo/bin:$HOME/.local/bin:$PATH"
export ANDROID_SDK_ROOT="${ANDROID_SDK_ROOT:-$HOME/Android/Sdk}"
export ANDROID_NDK_ROOT="${ANDROID_NDK_ROOT:-$HOME/Android/Sdk/ndk/28.2.13676358}"
export KATSELIN_ENGINE_ROOT="/mnt/c/Users/gigli/Kotisatama/Kotisatama"
ROOT=/mnt/c/Users/gigli/Kotisatama/Katselin
LOG="$ROOT/scripts/android-rebuild-gradle.log"
cd "$ROOT/android/apk"
echo "Gradle clean + assembleX64Release" | tee "$LOG"
./gradlew clean :servoapp:assembleX64Release --no-daemon 2>&1 | tee -a "$LOG"
echo "GRADLE_EXIT=$?" | tee -a "$LOG"
ls -la servoapp/build/outputs/apk/x64Release/ | tee -a "$LOG"
ls servoapp/build/intermediates/built_in_kotlinc/x64Release/compileX64ReleaseKotlin/classes/org/servo/servoshell/LocaleHelper*.class | tee -a "$LOG"
