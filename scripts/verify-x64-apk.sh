#!/usr/bin/env bash
set -euo pipefail
APK="/mnt/c/Users/gigli/Kotisatama/Katselin/android/apk/servoapp/build/outputs/apk/x64Release/servoapp-x64Release.apk"
OUT="/mnt/c/Users/gigli/Kotisatama/Katselin/Katselin-x64-emulator.apk"
ls -lh "$APK"
cp -f "$APK" "$OUT"
ls -lh "$OUT"
echo "=== consent asset ==="
unzip -l "$OUT" | grep -i consent || echo "NO CONSENT IN APK"
echo "=== package ==="
AAPT=$(ls /home/gigli/Android/Sdk/build-tools/*/aapt 2>/dev/null | tail -1)
if [[ -n "$AAPT" ]]; then
  "$AAPT" dump badging "$OUT" | head -2
fi
echo "=== settings strings present? ==="
unzip -p "$OUT" resources.arsc >/dev/null 2>&1 || true
# Also check assets folder listing
unzip -l "$OUT" | grep 'assets/kotisatama/' | head -30
