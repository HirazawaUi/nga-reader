#!/usr/bin/env bash
# Build, analyze and verify the NGA Reader debug APK.
#
# Requirements: macOS, JDK 21, Android SDK (platform 36 + build-tools), and the
# official Android CLI (https://developer.android.com/tools/agents/android-cli).
# This script does not install or update the SDK or the Android CLI.
set -euo pipefail

ROOT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
cd "$ROOT_DIR"

fail() {
  printf 'build.sh: %s\n' "$*" >&2
  exit 1
}

# --- JDK -------------------------------------------------------------------
if [[ -z "${JAVA_HOME:-}" || ! -x "${JAVA_HOME}/bin/java" ]]; then
  for candidate in \
    "/opt/homebrew/opt/openjdk@21/libexec/openjdk.jdk/Contents/Home" \
    "/Library/Java/JavaVirtualMachines/temurin-21.jdk/Contents/Home"; do
    if [[ -x "$candidate/bin/java" ]]; then
      JAVA_HOME="$candidate"
      break
    fi
  done
fi
[[ -n "${JAVA_HOME:-}" && -x "$JAVA_HOME/bin/java" ]] || fail "JDK 21 not found. Set JAVA_HOME."
export JAVA_HOME
export PATH="$JAVA_HOME/bin:$PATH"

# --- Android CLI ------------------------------------------------------------
ANDROID_BIN=""
for candidate in \
  "$HOME/.local/opt/android-cli/android" \
  "$(command -v android 2>/dev/null || true)"; do
  if [[ -n "$candidate" && -x "$candidate" ]]; then
    ANDROID_BIN="$candidate"
    break
  fi
done
[[ -n "$ANDROID_BIN" ]] || fail "Android CLI not found. Install it from https://developer.android.com/tools/agents/android-cli"
export PATH="$(dirname "$ANDROID_BIN"):$PATH"

# --- SDK --------------------------------------------------------------------
SDK_DIR="${ANDROID_HOME:-${ANDROID_SDK_ROOT:-$HOME/Library/Android/sdk}}"
[[ -d "$SDK_DIR" ]] || fail "Android SDK not found at $SDK_DIR"
export ANDROID_HOME="$SDK_DIR"
export ANDROID_SDK_ROOT="$SDK_DIR"

# --- Build ------------------------------------------------------------------
printf '==> Local tests\n'
./gradlew --no-daemon testDebugUnitTest

printf '==> android build (official CLI)\n'
"$ANDROID_BIN" build '.?app:assembleDebug'

printf '==> ./gradlew assembleDebug\n'
./gradlew --no-daemon assembleDebug

APK="$ROOT_DIR/app/build/outputs/apk/debug/app-debug.apk"
[[ -s "$APK" ]] || fail "APK is missing or empty: $APK"
unzip -tqq "$APK" >/dev/null || fail "Not a valid APK zip: $APK"
unzip -p "$APK" AndroidManifest.xml >/dev/null 2>&1 || fail "APK has no AndroidManifest.xml: $APK"

# --- Analyze ----------------------------------------------------------------
printf '==> android analyze\n'
"$ANDROID_BIN" analyze "$APK"

# --- Signature --------------------------------------------------------------
APKSIGNER=""
if command -v apksigner >/dev/null 2>&1; then
  APKSIGNER="$(command -v apksigner)"
else
  for candidate in "$SDK_DIR"/build-tools/*/apksigner; do
    if [[ -x "$candidate" ]]; then
      APKSIGNER="$candidate"
    fi
  done
fi
[[ -n "$APKSIGNER" ]] || fail "apksigner not found under $SDK_DIR/build-tools"
printf '==> apksigner verify --verbose\n'
"$APKSIGNER" verify --verbose "$APK"

# --- Fingerprint ------------------------------------------------------------
printf '==> shasum -a 256\n'
SHA256="$(shasum -a 256 "$APK" | awk '{print $1}')"
SIZE="$(wc -c < "$APK" | tr -d " ")"

printf '\nAPK: %s\n' "$APK"
printf 'SIZE: %s bytes\n' "$SIZE"
printf 'SHA-256: %s\n' "$SHA256"
