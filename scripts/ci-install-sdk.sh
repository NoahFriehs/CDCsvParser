#!/usr/bin/env bash
# The Android SDK packages CI builds with (versions pinned in
# app/build.gradle). A package restored from the cache is a no-op.
set -euo pipefail

# The image ships one cmdline-tools version; don't hardcode it.
SDKM="$(ls -d "$ANDROID_HOME"/cmdline-tools/*/bin/sdkmanager | sort -V | tail -1)"
# Licenses may already be accepted on the image; ignore failures.
yes | "$SDKM" --sdk_root="$ANDROID_HOME" --licenses >/dev/null 2>&1 || true

# The NDK download is flaky on the runners (truncated zip -> "Error on
# ZipFile unknown archive"): each package separately with retries, the
# partial state wiped before each.
install() {
  local pkg="$1" a
  for a in 1 2 3 4; do
    "$SDKM" --sdk_root="$ANDROID_HOME" "$pkg" && return 0
    echo "::warning::sdkmanager $pkg failed (attempt $a/4); cleaning partial state, retry"
    # "ndk;27.0.1" lies in ndk/27.0.1.
    rm -rf "${ANDROID_HOME:?}/${pkg/;//}"
    # sdkmanager parks partial failed downloads in .temp and reuses them;
    # force a genuinely fresh download next attempt.
    rm -rf "$ANDROID_HOME/.temp"
    sleep 15
  done
  echo "::error::sdkmanager gave up on $pkg"
  return 1
}

install "cmake;3.22.1"
install "ndk;27.0.12077973"
# compileSdk is 37 minor 1 (Compose 1.13 requires compile API 37.1).
install "platforms;android-37.1"
