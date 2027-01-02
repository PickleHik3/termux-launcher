#!/usr/bin/env bash
# Keeps a debug build of the Termux edition in apk-store, so that `apk-store get COMMIT` finds it.
# gradle-slot does that by itself for a build that goes to outputs/apk/debug; with two editions it goes
# to outputs/apk/termux/debug, which apk-store does not know, so the files are linked to where it looks
# for as long as it takes.
#
#   scripts/keep-apk.sh COMMIT [CHECKOUT]
#
# COMMIT is the one the build was made from, noted before it began; without one, or when the checkout has
# moved on or has changes by now, nothing is kept. Says nothing and never fails.
cd "${2:-$(dirname "$0")/..}" || exit 0
built=app/build/outputs/apk/termux/debug old=app/build/outputs/apk/debug
[ -n "${1:-}" ] && [ -d "$built" ] && command -v apk-store > /dev/null || exit 0
# They change what is in the APK, or which come out, and the commit stays the same (gradle-slot's list).
[ -z "${WAYLAND_ABIS:-}${TERMUX_PACKAGE_VARIANT:-}${TLSTORE_LOCAL:-}${TERMUX_APK_VERSION_TAG:-}" ] || exit 0
[ -z "${TERMUX_SPLIT_APKS_FOR_DEBUG_BUILDS:-}${JITPACK_NDK_VERSION:-}$(compgen -e ORG_GRADLE_PROJECT_)" ] || exit 0
mkdir -p "$old" && rm -f "$old"/*.apk && ln "$built"/*.apk "$old"/ && apk-store save --type debug --commit "$1" > /dev/null 2>&1
rm -rf app/build/outputs/apk/debug
exit 0
