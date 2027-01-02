#!/usr/bin/env bash
# Dev-loop installer: keeps one ABI's native libs to cut the adb transfer, re-signs
# with the repo test key, and installs, fresh or as an upgrade. No APK carries a
# bootstrap: the app downloads it on first run.
#
# Staging (./gradlew :app:assembleTermuxStaging) is the release build's R8 shrinking,
# still debuggable. BUILD_TYPE=debug installs the unshrunk debug APK instead.
# Pong's development builds are staging (the default); a diagnostic round may be debug.
# BUILD_TYPE=release is for a drop
# candidate on pong, a day before a pre-release cut: release builds have no ABI splits and come out
# unsigned without the CI's TERMUX_RELEASE_* variables, so this takes the universal APK,
# keeps only arm64-v8a's native libs, drops the bootstraps and signs it as every
# build is: with the test key, and the release key over it where that is on this machine (ADR 0088). Staging and release are built here, versioned
# <versionName>+dev.<sha> (".dirty" with uncommitted changes) so About tells them apart;
# TERMUX_APP_VERSION_NAME overrides the version, NO_BUILD=1 installs the last build as is.
#
# ABI=x86_64 keeps that ABI's libs instead (an x86 emulator). SIGNED_APK=<path> also leaves the
# signed APK there, for a checker to install; with DEVICE=none nothing is installed.
#
# Always installs with --no-incremental (an incremental install once left the launcher
# dead, black home screen), then checks the launcher process is up.
set -euo pipefail

DEVICE="${DEVICE:-127.0.0.1:5555}"
BUILD_TYPE="${BUILD_TYPE:-staging}"
REPO="$(cd "$(dirname "$0")/.." && pwd)"
ABI="${ABI:-arm64-v8a}"
ABI_SUFFIX="$ABI"; [ "$BUILD_TYPE" = release ] && ABI_SUFFIX=universal
# Staging and release are built here, versioned <versionName>+dev.<sha>, so About and
# tlstore's min-launcher gate see the same string whichever tier is on the phone. Debug is
# installed as last built.
if [ "$BUILD_TYPE" != debug ] && [ -z "${NO_BUILD:-}" ]; then
  if [ -z "${TERMUX_APP_VERSION_NAME:-}" ]; then
    base="$(sed -n 's/^ *versionName "\(.*\)"/\1/p' "$REPO/app/build.gradle" | head -1)"
    sha="$(git -C "$REPO" rev-parse --short=9 HEAD)"
    [ -z "$(git -C "$REPO" status --porcelain --untracked-files=no)" ] || sha="$sha.dirty"
    export TERMUX_APP_VERSION_NAME="$base+dev.$sha"
  fi
  echo "building $BUILD_TYPE $TERMUX_APP_VERSION_NAME"
  (cd "$REPO" && if command -v gradle-slot >/dev/null; then gradle-slot -- -q ":app:assembleTermux${BUILD_TYPE^}"; else ./gradlew -q ":app:assembleTermux${BUILD_TYPE^}"; fi)
fi
APK="$REPO/app/build/outputs/apk/termux/$BUILD_TYPE/termux-app_apt-android-7-${BUILD_TYPE}_${ABI_SUFFIX}.apk"
[ -f "$APK" ] || { echo "no $APK; build it first (gradle-slot :app:assembleTermux${BUILD_TYPE^})" >&2; exit 1; }
BT="$(ls -d "${ANDROID_HOME:-$HOME/android-sdk}"/build-tools/* | sort -V | tail -1)"
WORK="$(mktemp -d)"
trap 'rm -rf "$WORK"' EXIT

python3 - "$APK" "$WORK/stripped.apk" "$ABI" <<'PY'
import sys, zipfile
zin = zipfile.ZipFile(sys.argv[1])
with zipfile.ZipFile(sys.argv[2], "w") as zout:
    for item in zin.infolist():
        if item.filename.startswith("assets/bootstrap-"):
            continue
        if item.filename.startswith("lib/") and not item.filename.startswith(f"lib/{sys.argv[3]}/"):
            continue
        zout.writestr(item, zin.read(item.filename), compress_type=item.compress_type)
PY
"$BT/zipalign" -f 4 "$WORK/stripped.apk" "$WORK/aligned.apk"
"$BT/apksigner" sign --ks "$REPO/app/testkey_untrusted.jks" \
  --ks-key-alias alias --ks-pass pass:xrj45yWGLbsO7W0v --key-pass pass:xrj45yWGLbsO7W0v \
  "$WORK/aligned.apk"
# A phone that has a release signed with the release key takes only that key (ADR 0088).
if [ -f "$REPO/app/release-lineage.bin" ]; then
  if [ -f "${RELEASE_KEYSTORE:-$HOME/.config/trmx-release-key/release.jks}" ]; then "$REPO/scripts/sign-apk.sh" "$WORK/aligned.apk"
  else echo "no release key here: this build goes over other test builds, not over a release" >&2; fi
fi

ls -la "$WORK/aligned.apk"
if [ -n "${SIGNED_APK:-}" ]; then cp "$WORK/aligned.apk" "$SIGNED_APK"; echo "signed APK: $SIGNED_APK"; fi
[ "$DEVICE" != none ] || exit 0
adb connect "$DEVICE" >/dev/null 2>&1 || true
adb -s "$DEVICE" install -r --no-incremental "$WORK/aligned.apk"
sleep 6
pid="$(adb -s "$DEVICE" shell pidof com.termux | tr -d '\r')"
[ -n "$pid" ] || { echo "the launcher is not running after the install: check the device" >&2; exit 1; }
echo "launcher up (pid $pid): $(adb -s "$DEVICE" shell dumpsys package com.termux | grep -m1 versionName | tr -d ' ')"
