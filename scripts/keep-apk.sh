#!/usr/bin/env bash
# Keeps this checkout's debug build of the Termux edition in apk-store, under its commit, so that
# `apk-store get COMMIT` finds it. gradle-slot does that by itself for a build that goes to
# outputs/apk/debug; with two editions it goes to outputs/apk/termux/debug, which apk-store does not
# know, so the files are linked to where it looks for as long as it takes. Says nothing and never
# fails: a checkout with changes, or without apk-store, keeps none.
#
#   scripts/keep-apk.sh [CHECKOUT]
cd "${1:-$(dirname "$0")/..}" || exit 0
built=app/build/outputs/apk/termux/debug old=app/build/outputs/apk/debug
[ -d "$built" ] && command -v apk-store > /dev/null || exit 0
mkdir -p "$old" && rm -f "$old"/*.apk && ln "$built"/*.apk "$old"/ && apk-store save --type debug > /dev/null 2>&1
rm -rf app/build/outputs/apk/debug
exit 0
