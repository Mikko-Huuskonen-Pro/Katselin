#!/usr/bin/env bash
set -euo pipefail
export PATH="$HOME/.local/bin:$HOME/.cargo/bin:$PATH"
export ANDROID_SDK_ROOT="${ANDROID_SDK_ROOT:-$HOME/Android/Sdk}"
if [ -d "$HOME/Android/Sdk/ndk/28.2.13676358" ]; then
  export ANDROID_NDK_ROOT="$HOME/Android/Sdk/ndk/28.2.13676358"
fi
ROOT=/mnt/c/Users/gigli/Kotisatama/Katselin
LOG="$ROOT/scripts/android-build-wsl.log"
command -v uv
sed 's/\r$//' "$ROOT/scripts/build-android.sh" > "$ROOT/scripts/build-android.lf.sh"
sed 's/\r$//' "$ROOT/android/fetch-meilisearch.sh" > "$ROOT/android/fetch-meilisearch.lf.sh"
chmod +x "$ROOT/scripts/build-android.lf.sh" "$ROOT/android/fetch-meilisearch.lf.sh"
cp "$ROOT/android/fetch-meilisearch.sh" /tmp/fetch-meilisearch.sh.orig
cp "$ROOT/android/fetch-meilisearch.lf.sh" "$ROOT/android/fetch-meilisearch.sh"
chmod +x "$ROOT/android/fetch-meilisearch.sh"
echo "Starting build from $ROOT" | tee "$LOG"
cd "$ROOT"
set +e
bash "$ROOT/scripts/build-android.lf.sh" --skip-bootstrap --skip-tests --target x86_64-linux-android 2>&1 | tee -a "$LOG"
ec=${PIPESTATUS[0]}
set -e
cp /tmp/fetch-meilisearch.sh.orig "$ROOT/android/fetch-meilisearch.sh" || true
rm -f "$ROOT/scripts/build-android.lf.sh" "$ROOT/android/fetch-meilisearch.lf.sh"
echo "BUILD_EXIT_CODE=$ec" | tee -a "$LOG"
exit $ec