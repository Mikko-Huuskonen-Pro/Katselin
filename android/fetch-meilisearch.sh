#!/usr/bin/env bash
# Meilisearch for Katselin Android.
#
# Preferred (NDK / bionic, PoC M1 PASS):
#   Build in Katselin-haku: ./android/build-android.sh both
#   Copy:                  ./android/copy-jniLibs.sh
#   → android/apk/servoapp/src/main/jniLibs/{arm64-v8a,x86_64}/libmeilisearch.so
#   KotisatamaAssets sets KOTISATAMA_MEILISEARCH_BIN from nativeLibraryDir.
#
# Legacy (glibc Linux binary into assets — will NOT run on Android):
#   ./android/fetch-meilisearch.sh
#   MEILISEARCH_ARCH=amd64 ./android/fetch-meilisearch.sh
#
# Output (legacy only):
#   android/apk/servoapp/src/main/assets/kotisatama/bin/meilisearch

set -euo pipefail

if [[ "${1:-}" == "--android-ndk" ]]; then
  echo "Use Katselin-haku NDK build + copy-jniLibs.sh instead of this script."
  echo "  (cd ../Katselin-haku && ./android/build-android.sh both && ./android/copy-jniLibs.sh)"
  exit 0
fi

VERSION="${MEILISEARCH_VERSION:-1.12.8}"
ARCH="${MEILISEARCH_ARCH:-aarch64}"
ROOT="$(cd "$(dirname "$0")/.." && pwd)"
DEST="$ROOT/android/apk/servoapp/src/main/assets/kotisatama/bin"
TMP="$(mktemp -d)"

mkdir -p "$DEST"
ARCHIVE="meilisearch-linux-${ARCH}"
URL="https://github.com/meilisearch/meilisearch/releases/download/v${VERSION}/${ARCHIVE}"

echo "Downloading Meilisearch v${VERSION} (linux ${ARCH})..."
echo "WARNING: glibc binary will not execute on Android. Prefer NDK libmeilisearch.so."
curl -fsSL "$URL" -o "$TMP/meilisearch"
chmod +x "$TMP/meilisearch"
mv "$TMP/meilisearch" "$DEST/meilisearch"
rm -rf "$TMP"

echo "Installed: $DEST/meilisearch"
echo "Note: official Linux binary is glibc-linked and will not run on Android bionic."
