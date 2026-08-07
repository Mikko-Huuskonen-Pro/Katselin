#!/usr/bin/env bash
set -euo pipefail
export PATH="$HOME/.cargo/bin:$HOME/.local/bin:$PATH"
export ANDROID_SDK_ROOT="${ANDROID_SDK_ROOT:-$HOME/Android/Sdk}"
export ANDROID_NDK_ROOT="${ANDROID_NDK_ROOT:-$HOME/Android/Sdk/ndk/28.2.13676358}"
export KATSELIN_ENGINE_ROOT="/mnt/c/Users/gigli/Kotisatama/Kotisatama"
ENGINE=/mnt/c/Users/gigli/Kotisatama/Kotisatama
KATSELIN=/mnt/c/Users/gigli/Kotisatama/Katselin
LOG="$KATSELIN/scripts/android-repack.log"
echo "mach package x86_64" | tee "$LOG"
cd "$ENGINE"
rm -rf "$KATSELIN/android/apk/servoapp/build/intermediates/built_in_kotlinc/x64Release"
./mach package --target x86_64-linux-android --profile checked-release 2>&1 | tee -a "$LOG"
echo "MACH_EXIT=$?" | tee -a "$LOG"
ls -la "$ENGINE/target/x86_64-linux-android/checked-release/servoapp.apk" | tee -a "$LOG"
ls "$KATSELIN/android/apk/servoapp/build/intermediates/built_in_kotlinc/x64Release/compileX64ReleaseKotlin/classes/org/servo/servoshell/LocaleHelper"*.class | tee -a "$LOG"
