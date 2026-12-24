#!/usr/bin/env bash
# Builds tl-repath for the app's assets. NEW must be as long as com.termux.
set -eu
cd "$(dirname "$0")"
NDK=${ANDROID_NDK_HOME:-$HOME/Android/Sdk/ndk/29.0.14206865}/toolchains/llvm/prebuilt/linux-x86_64/bin
NEW=${NEW:-io.trmx.tl}
for abi in x86_64:x86_64 arm64-v8a:aarch64; do
    out=../app/src/main/assets/repath/${abi%%:*}
    mkdir -p "$out"
    "$NDK/${abi##*:}-linux-android26-clang" -O2 -Wall -Wextra -static -s -DNEW="\"$NEW\"" tl-repath.c -lz -o "$out/tl-repath"
done
