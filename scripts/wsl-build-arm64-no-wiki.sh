#!/usr/bin/env bash
# Arm64 APK without bundled Wikipedia (cold-start baseline).
# Reuses existing mach/native build; only re-packages Gradle assets.
set -euo pipefail
export PATH="$HOME/.local/bin:$HOME/.cargo/bin:$PATH"
export ANDROID_SDK_ROOT="${ANDROID_SDK_ROOT:-$HOME/Android/Sdk}"
if [ -d "$HOME/Android/Sdk/ndk/28.2.13676358" ]; then
  export ANDROID_NDK_ROOT="$HOME/Android/Sdk/ndk/28.2.13676358"
fi

ROOT=/mnt/c/Users/gigli/Kotisatama/Katselin
ENGINE=/mnt/c/Users/gigli/Kotisatama/Kotisatama
APK_DIR="$ROOT/android/apk"
ASSETS="$APK_DIR/servoapp/src/main/assets/kotisatama"
OUT_APK="$ROOT/servoapp-arm64-no-wiki.apk"
TARGET_DIR="$ENGINE/target/aarch64-linux-android/checked-release"
GRADLE_PROPS="$APK_DIR/gradle.properties"
MARKER="# KOTISATAMA-TEMP-excludeWikiAssets"

if [[ ! -f "$TARGET_DIR/libservoshell.so" ]]; then
  echo "Missing $TARGET_DIR/libservoshell.so — run full arm64 build first" >&2
  exit 1
fi

echo "Removing wiki assets from $ASSETS ..."
rm -f "$ASSETS/index.dump"
rm -rf "$ASSETS/snapshots-full" "$ASSETS/snapshots-lapsi"

# Ensure Gradle project property even if -P is dropped by tooling.
if ! grep -q "$MARKER" "$GRADLE_PROPS" 2>/dev/null; then
  printf '\n%s\nexcludeWikiAssets=true\n' "$MARKER" >> "$GRADLE_PROPS"
fi
cleanup() {
  if [[ -f "$GRADLE_PROPS" ]]; then
    # shellcheck disable=SC2016
    sed -i "/$MARKER/,+1d" "$GRADLE_PROPS" || true
  fi
}
trap cleanup EXIT

export SERVO_TARGET_DIR="$TARGET_DIR"
cd "$APK_DIR"
# Drop stale wiki from previous packaging intermediates.
rm -rf \
  "$APK_DIR/servoapp/build/intermediates/assets/arm64Release" \
  "$APK_DIR/servoapp/build/intermediates/compressed_assets/arm64Release" \
  "$APK_DIR/servoapp/build/intermediates/merged_assets"

echo "Gradle assembleArm64Release (excludeWikiAssets, SERVO_TARGET_DIR=$SERVO_TARGET_DIR) ..."
./gradlew --no-daemon \
  :servoapp:copyKotisatamaAssets \
  :servoapp:assembleArm64Release \
  :servoview:assembleArm64Release \
  -PexcludeWikiAssets \
  --rerun-tasks

SRC=""
for candidate in \
  "$APK_DIR/servoapp/build/outputs/apk/arm64/release/"*.apk \
  "$APK_DIR/servoapp/build/outputs/apk/arm64Release/"*.apk \
  "$TARGET_DIR/servoapp.apk"
do
  if [[ -f "$candidate" ]]; then
    SRC="$candidate"
    break
  fi
done

if [[ -z "$SRC" ]]; then
  echo "APK not found after build" >&2
  find "$APK_DIR/servoapp/build/outputs" -name "*.apk" 2>/dev/null || true
  exit 1
fi

cp -f "$SRC" "$OUT_APK"
# Keep 5k wiki APK untouched at servoapp-arm64.apk
ls -lh "$OUT_APK" "$SRC"
echo "NO_WIKI_APK=$OUT_APK"
