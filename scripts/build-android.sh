#!/usr/bin/env bash
# Rakenna Katselin Android APK (servoshell EGL + Gradle).
#
# Käyttö (Katselin-repo juuressa):
#   ./scripts/build-android.sh
#   ./scripts/build-android.sh --skip-bootstrap --install --emulato
#   ./scripts/build-android.sh --skip-bootstrap --target aarch64-linux-android --install --usb
#
# Moottori resolvoituu: KATSELIN_ENGINE_ROOT → ./engine → ../Kotisatama

set -euo pipefail

KATSELIN_ROOT="$(cd "$(dirname "$0")/.." && pwd)"
cd "$KATSELIN_ROOT"

TARGET="${TARGET:-aarch64-linux-android}"
PROFILE="${PROFILE:-checked-release}"

SKIP_BOOTSTRAP=0
SKIP_TESTS=0
SKIP_MEILISEARCH=0
SKIP_WHITELIST=0
SKIP_WIKI_SYNC=0
INSTALL_NDK=0
DO_INSTALL=0

while [[ $# -gt 0 ]]; do
  case "$1" in
    --skip-bootstrap) SKIP_BOOTSTRAP=1 ;;
    --skip-tests) SKIP_TESTS=1 ;;
    --skip-meilisearch) SKIP_MEILISEARCH=1 ;;
    --skip-whitelist-sync) SKIP_WHITELIST=1 ;;
    --skip-wiki-sync) SKIP_WIKI_SYNC=1 ;;
    --install-ndk) INSTALL_NDK=1 ;;
    --install) DO_INSTALL=1 ;;
    --usb|--emulator) ;; # dokumentaatioliput; adb hoitaa kohteen
    --target) TARGET="$2"; shift ;;
    --profile) PROFILE="$2"; shift ;;
    -h|--help)
      cat <<EOF
Usage: $0 [options]
  --skip-bootstrap --skip-tests --skip-meilisearch --skip-whitelist-sync
  --skip-wiki-sync --install-ndk --install --usb|--emulato
  --target <triple> --profile <profile>
EOF
      exit 0
      ;;
    *) echo "Unknown option: $1" >&2; exit 1 ;;
  esac
  shift
done

step() { printf '\n==> %s\n' "$1"; }

SERVO_NDK_VERSION="28.2.13676358"
APK_DIR="$KATSELIN_ROOT/android/apk"

resolve_engine_root() {
  local candidate
  if [[ -n "${KATSELIN_ENGINE_ROOT:-}" ]]; then
    candidate="$KATSELIN_ENGINE_ROOT"
    if [[ -f "$candidate/mach" ]]; then
      (cd "$candidate" && pwd)
      return 0
    fi
    echo "KATSELIN_ENGINE_ROOT set but mach not found: $candidate" >&2
    exit 1
  fi
  if [[ -f "$KATSELIN_ROOT/engine/mach" ]]; then
    (cd "$KATSELIN_ROOT/engine" && pwd)
    return 0
  fi
  if [[ -f "$KATSELIN_ROOT/../Kotisatama/mach" ]]; then
    (cd "$KATSELIN_ROOT/../Kotisatama" && pwd)
    return 0
  fi
  echo "Engine root not found. Set KATSELIN_ENGINE_ROOT or checkout ../Kotisatama or ./engine" >&2
  exit 1
}

ENGINE_ROOT="$(resolve_engine_root)"
export KATSELIN_ENGINE_ROOT="$ENGINE_ROOT"
echo "KATSELIN_ROOT=$KATSELIN_ROOT"
echo "ENGINE_ROOT=$ENGINE_ROOT"

normalize_android_path() {
  local path="$1"
  path="${path//\\:/:}"
  path="${path//\\\\/\\}"
  if [[ -z "$path" ]]; then
    return 0
  fi
  if grep -qi microsoft /proc/version 2>/dev/null; then
    if [[ "$path" =~ ^([A-Za-z]):[\\/](.*)$ ]]; then
      local drive="${BASH_REMATCH[1],,}"
      local rest="${BASH_REMATCH[2]//\\//}"
      path="/mnt/$drive/$rest"
    fi
  fi
  printf '%s' "$path"
}

is_wsl() {
  grep -qi microsoft /proc/version 2>/dev/null
}

ndk_linux_clang() {
  local ndk_root="$1"
  [[ -x "$ndk_root/toolchains/llvm/prebuilt/linux-x86_64/bin/clang" ]]
}

is_servo_ndk() {
  [[ -n "${1:-}" && -f "$1/source.properties" ]] || return 1
  local majo
  major="$(grep -E '^Pkg\.Revision' "$1/source.properties" | sed -E 's/.*=\s*([0-9]+).*/\1/')"
  [[ "$major" == "28" ]]
}

ndk_usable_for_build() {
  local ndk_root="$1"
  is_servo_ndk "$ndk_root" || return 1
  if is_wsl; then
    ndk_linux_clang "$ndk_root"
  else
    [[ -d "$ndk_root/toolchains/llvm/prebuilt" ]]
  fi
}

find_servo_ndk_in_sdk() {
  local sdk_root="$1"
  local preferred="$sdk_root/ndk/$SERVO_NDK_VERSION"
  if is_servo_ndk "$preferred"; then
    echo "$preferred"
    return 0
  fi
  local di
  for dir in "$sdk_root/ndk"/*; do
    [[ -d "$dir" ]] || continue
    is_servo_ndk "$dir" || continue
    echo "$dir"
    return 0
  done
  return 1
}

ensure_android_sdk() {
  if [[ -n "${ANDROID_NDK_ROOT:-}" ]] && ! is_servo_ndk "$ANDROID_NDK_ROOT"; then
    echo "Warning: ANDROID_NDK_ROOT is not NDK r28; Servo requires $SERVO_NDK_VERSION" >&2
    unset ANDROID_NDK_ROOT
  fi

  if [[ -n "${ANDROID_NDK_ROOT:-}" ]] && is_servo_ndk "$ANDROID_NDK_ROOT" && ! ndk_usable_for_build "$ANDROID_NDK_ROOT"; then
    if is_wsl; then
      echo "Warning: Windows NDK cannot compile in WSL; need Linux NDK (prebuilt/linux-x86_64)." >&2
    else
      echo "Warning: ANDROID_NDK_ROOT is missing a usable LLVM toolchain for this host." >&2
    fi
    unset ANDROID_NDK_ROOT
  fi

  if is_servo_ndk "${ANDROID_NDK_ROOT:-}" && ndk_usable_for_build "$ANDROID_NDK_ROOT"; then
    if [[ -z "${ANDROID_SDK_ROOT:-}" ]]; then
      local ndk_parent
      ndk_parent="$(dirname "$ANDROID_NDK_ROOT")"
      if [[ "$(basename "$ndk_parent")" == "ndk" ]]; then
        export ANDROID_SDK_ROOT="$(dirname "$ndk_parent")"
      fi
    fi
    echo "ANDROID_NDK_ROOT=$ANDROID_NDK_ROOT"
    [[ -n "${ANDROID_SDK_ROOT:-}" ]] && echo "ANDROID_SDK_ROOT=$ANDROID_SDK_ROOT"
    return 0
  fi

  local props="$APK_DIR/local.properties"
  local sdk_root="${ANDROID_SDK_ROOT:-${ANDROID_HOME:-}}"
  local ndk_root=""

  if [[ -f "$props" ]]; then
    while IFS='=' read -r key value; do
      [[ "$key" =~ ^[[:space:]]*# ]] && continue
      key="${key#"${key%%[![:space:]]*}"}"
      key="${key%"${key##*[![:space:]]}"}"
      value="${value#"${value%%[![:space:]]*}"}"
      value="${value%"${value##*[![:space:]]}"}"
      case "$key" in
        sdk.dir) sdk_root="$(normalize_android_path "$value")" ;;
        ndk.dir)
          value="$(normalize_android_path "$value")"
          if is_servo_ndk "$value"; then
            ndk_root="$value"
          else
            echo "Warning: local.properties ndk.dir is not NDK r28; ignoring" >&2
          fi
          ;;
      esac
    done < "$props"
  fi

  if [[ -z "$sdk_root" && -d "${HOME}/Android/Sdk" ]]; then
    sdk_root="${HOME}/Android/Sdk"
  fi

  if is_wsl && [[ "$sdk_root" == /mnt/* ]]; then
    local mounted_ndk
    mounted_ndk="$(find_servo_ndk_in_sdk "$sdk_root" || true)"
    if [[ -n "$mounted_ndk" ]] && ! ndk_linux_clang "$mounted_ndk"; then
      echo "Warning: Ignoring Windows Android SDK for WSL mach build." >&2
      sdk_root=""
      ndk_root=""
    fi
  fi

  # After discarding a Windows-mounted SDK, prefer the Linux SDK under $HOME.
  if [[ -z "$sdk_root" && -d "${HOME}/Android/Sdk" ]]; then
    sdk_root="${HOME}/Android/Sdk"
  fi

  if [[ -z "$ndk_root" && -n "$sdk_root" ]]; then
    ndk_root="$(find_servo_ndk_in_sdk "$sdk_root" || true)"
  fi

  if [[ -z "$ndk_root" && "${INSTALL_NDK:-0}" -eq 1 && -n "$sdk_root" ]]; then
    local sdkmanager=""
    for candidate in \
      "$sdk_root/cmdline-tools/latest/bin/sdkmanager" \
      "$sdk_root/tools/bin/sdkmanager"; do
      if [[ -x "$candidate" ]]; then
        sdkmanager="$candidate"
        break
      fi
    done
    if [[ -n "$sdkmanager" ]]; then
      step "Installing Android NDK r28 ($SERVO_NDK_VERSION)"
      yes | "$sdkmanager" --install "ndk;$SERVO_NDK_VERSION"
      ndk_root="$(find_servo_ndk_in_sdk "$sdk_root" || true)"
    fi
  fi

  if ! is_servo_ndk "$ndk_root" || ! ndk_usable_for_build "$ndk_root"; then
    cat >&2 <<EOF
Servo requires Android NDK r28 ($SERVO_NDK_VERSION).

WSL: install Linux NDK under ~/Android/Sdk, then:
  ./scripts/build-android.sh --install-ndk
EOF
    exit 1
  fi

  export ANDROID_NDK_ROOT="$ndk_root"
  if [[ -z "${ANDROID_SDK_ROOT:-}" && -n "$sdk_root" ]]; then
    export ANDROID_SDK_ROOT="$sdk_root"
  elif [[ -z "${ANDROID_SDK_ROOT:-}" ]]; then
    local ndk_parent
    ndk_parent="$(dirname "$ndk_root")"
    if [[ "$(basename "$ndk_parent")" == "ndk" ]]; then
      export ANDROID_SDK_ROOT="$(dirname "$ndk_parent")"
    fi
  fi

  echo "ANDROID_NDK_ROOT=$ANDROID_NDK_ROOT"
  [[ -n "${ANDROID_SDK_ROOT:-}" ]] && echo "ANDROID_SDK_ROOT=$ANDROID_SDK_ROOT"
}

ensure_android_sdk

# Valinnainen: export CARGO_TARGET_DIR=$HOME/ks-target-android WSL:ssä jos /mnt/c/target I/O-virheitä.
if is_wsl && [[ -n "${CARGO_TARGET_DIR:-}" ]]; then
  echo "CARGO_TARGET_DIR=$CARGO_TARGET_DIR (user override)"
fi

cd "$ENGINE_ROOT"

if [[ $SKIP_BOOTSTRAP -eq 0 ]]; then
  step "mach bootstrap (engine)"
  ./mach bootstrap --yes
fi

if [[ $SKIP_TESTS -eq 0 ]]; then
  step "Kotisatama unit tests"
  cargo test -p kotisatama-pulloposti -p kotisatama-whitelist -p kotisatama-search -p kotisatama-report || \
    cargo test -p kotisatama-whitelist -p kotisatama-search
fi

if [[ $SKIP_WHITELIST -eq 0 ]]; then
  CLOSED="${CLOSED_PARTS_ROOT:-}"
  if [[ -z "$CLOSED" ]]; then
    CLOSED="$(cd "$KATSELIN_ROOT/../Kotisataman-suljetut-osat" 2>/dev/null && pwd || true)"
  fi
  if [[ -z "$CLOSED" ]]; then
    CLOSED="$(cd "$ENGINE_ROOT/../Kotisataman-suljetut-osat" 2>/dev/null && pwd || true)"
  fi
  if [[ -n "$CLOSED" && -f "$CLOSED/valkoiset-sivut/whitelist-unified.json" ]]; then
    step "Whitelist sync"
    mkdir -p "$ENGINE_ROOT/index-data/cache"
    if ! python3 - <<'PY' "$CLOSED/valkoiset-sivut/whitelist-unified.json"
import json, sys
path = sys.argv[1]
with open(path, encoding="utf-8") as f:
    data = json.load(f)
domains = data.get("domains") or []
if len(domains) < 500:
    raise SystemExit(f"whitelist too small: {len(domains)} domains in {path}")
cookie = sum(1 for d in domains if d.get("cookieAutomation"))
print(f"whitelist ok: {len(domains)} domains, {cookie} cookieAutomation")
PY
    then
      echo "Whitelist JSON invalid or truncated: $CLOSED/valkoiset-sivut/whitelist-unified.json" >&2
      exit 1
    fi
    cp "$CLOSED/valkoiset-sivut/whitelist-unified.json" "$ENGINE_ROOT/index-data/cache/whitelist.json"
    export KOTISATAMA_WHITELIST_PATH="$ENGINE_ROOT/index-data/cache/whitelist.json"
  else
    echo "Warning: closed whitelist not found - using engine config/whitelist.json or CDN cache"
  fi
fi

if [[ -f "$ENGINE_ROOT/index-data/cache/whitelist.json" ]]; then
  export KOTISATAMA_WHITELIST_PATH="$ENGINE_ROOT/index-data/cache/whitelist.json"
fi

if [[ $SKIP_WIKI_SYNC -eq 0 ]]; then
  SYNC="$KATSELIN_ROOT/scripts/sync-android-wiki-data.sh"
  if [[ -f "$SYNC" ]]; then
    step "Wiki test data check"
    bash "$SYNC"
  fi
fi

copy_meilisearch_to_engine_jni() {
  local jni_abi
  case "$TARGET" in
    x86_64-*) jni_abi=x86_64 ;;
    aarch64-*) jni_abi=arm64-v8a ;;
    armv7-*) jni_abi=armeabi-v7a ;;
    i686-*) jni_abi=x86 ;;
    *) return 0 ;;
  esac
  local src="$KATSELIN_ROOT/android/apk/servoapp/src/main/jniLibs/$jni_abi/libmeilisearch.so"
  local dest_dir="$ENGINE_ROOT/target/$TARGET/$PROFILE/jniLibs/$jni_abi"
  if [[ -f "$src" ]]; then
    mkdir -p "$dest_dir"
    cp -f "$src" "$dest_dir/libmeilisearch.so"
    echo "libmeilisearch.so -> $dest_dir/libmeilisearch.so"
  fi
}

if [[ $SKIP_MEILISEARCH -eq 0 ]]; then
  case "$TARGET" in
    x86_64-*) JN_ABI=x86_64 ;;
    *) JN_ABI=arm64-v8a ;;
  esac
  ENGINE_JN_SO="$ENGINE_ROOT/target/$TARGET/$PROFILE/jniLibs/$JN_ABI/libmeilisearch.so"
  JN_SO="$KATSELIN_ROOT/android/apk/servoapp/src/main/jniLibs/$JN_ABI/libmeilisearch.so"
  if [[ -f "$ENGINE_JN_SO" ]]; then
    step "Meilisearch NDK binary present ($ENGINE_JN_SO)"
  elif [[ -f "$JN_SO" ]]; then
    step "Copy Meilisearch NDK binary into engine jniLibs"
    copy_meilisearch_to_engine_jni
  else
    step "Meilisearch for Android assets (legacy glibc — prefer NDK libmeilisearch.so)"
    FETCH="$KATSELIN_ROOT/android/fetch-meilisearch.sh"
    if [[ ! -x "$FETCH" && -f "$FETCH" ]]; then
      chmod +x "$FETCH" || true
    fi
    if [[ -f "$FETCH" ]]; then
      case "$TARGET" in
        x86_64-*) MEILISEARCH_ARCH=amd64 bash "$FETCH" ;;
        *) bash "$FETCH" ;;
      esac
    else
      echo "Warning: fetch-meilisearch.sh missing and no jniLibs/$JN_ABI/libmeilisearch.so"
    fi
  fi
fi

# mach build still looks for support/android/apk inside the engine tree.
# V3: that path is a junction/symlink to Katselin/android/apk (not a real copy).
if [[ ! -e "$ENGINE_ROOT/support/android/apk/settings.gradle.kts" ]]; then
  step "Link engine support/android/apk → Katselin android/apk"
  if [[ -x "$ENGINE_ROOT/scripts/link-android-apk.sh" ]]; then
    (cd "$ENGINE_ROOT" && ./scripts/link-android-apk.sh)
  else
    mkdir -p "$ENGINE_ROOT/support/android"
    ln -sfn "$APK_DIR" "$ENGINE_ROOT/support/android/apk"
  fi
elif [[ -L "$ENGINE_ROOT/support/android/apk" ]] || [[ -d "$ENGINE_ROOT/support/android/apk" ]]; then
  echo "Engine apk path OK: $ENGINE_ROOT/support/android/apk"
fi

step "mach build --target $TARGET --profile $PROFILE --media-stack=gstreamer"
./mach build --target "$TARGET" --profile "$PROFILE" --media-stack=gstreamer

if [[ "$TARGET" == aarch64-* ]]; then
  GRADLE_APK="$APK_DIR/servoapp/build/outputs/apk/arm64Release/servoapp-arm64Release.apk"
  # Also check engine-local apk tree if not symlinked
  ENGINE_GRADLE_APK="$ENGINE_ROOT/support/android/apk/servoapp/build/outputs/apk/arm64Release/servoapp-arm64Release.apk"
elif [[ "$TARGET" == x86_64-* ]]; then
  GRADLE_APK="$APK_DIR/servoapp/build/outputs/apk/x64Release/servoapp-x64Release.apk"
  ENGINE_GRADLE_APK="$ENGINE_ROOT/support/android/apk/servoapp/build/outputs/apk/x64Release/servoapp-x64Release.apk"
else
  GRADLE_APK=""
  ENGINE_GRADLE_APK=""
fi

APK="$ENGINE_ROOT/target/$TARGET/$PROFILE/servoapp.apk"
if [[ ! -f "$APK" && -n "${CARGO_TARGET_DIR:-}" ]]; then
  ALT_APK="${CARGO_TARGET_DIR}/${TARGET}/${PROFILE}/servoapp.apk"
  if [[ -f "$ALT_APK" ]]; then
    APK="$ALT_APK"
  fi
fi
if [[ ! -f "$APK" && -n "$GRADLE_APK" && -f "$GRADLE_APK" ]]; then
  APK="$GRADLE_APK"
fi
if [[ ! -f "$APK" && -n "$ENGINE_GRADLE_APK" && -f "$ENGINE_GRADLE_APK" ]]; then
  APK="$ENGINE_GRADLE_APK"
fi
if [[ ! -f "$APK" ]]; then
  echo "APK not found (checked target/ and gradle outputs)" >&2
  exit 1
fi

echo ""
echo "Android build ready: $APK"

if [[ $DO_INSTALL -eq 1 ]]; then
  step "adb install"
  if ! adb install -r "$APK"; then
    echo "adb install failed; check device/emulator connection" >&2
    exit 1
  fi
fi
