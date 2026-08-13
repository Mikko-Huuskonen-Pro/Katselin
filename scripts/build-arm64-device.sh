#!/usr/bin/env bash
set -euo pipefail
export ANDROID_SDK_ROOT="${ANDROID_SDK_ROOT:-$HOME/Android/Sdk}"
export ANDROID_NDK_ROOT="${ANDROID_NDK_ROOT:-$ANDROID_SDK_ROOT/ndk/28.2.13676358}"
export CARGO_TARGET_DIR="${CARGO_TARGET_DIR:-$HOME/ks-target-android}"
export PATH="$ANDROID_SDK_ROOT/platform-tools:$PATH"
KATSELIN_ROOT="$(cd "$(dirname "$0")/.." && pwd)"
cd "$KATSELIN_ROOT"
exec ./scripts/build-android.sh \
  --skip-bootstrap \
  --skip-tests \
  --skip-whitelist-sync \
  --target aarch64-linux-android \
  "$@"
