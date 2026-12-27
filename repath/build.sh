#!/usr/bin/env bash
# Builds tl-repath, as-termux's shell hook and am's caller for the app's assets. NEW must be as long as com.termux.
set -eu
cd "$(dirname "$0")"
NDK=${ANDROID_NDK_HOME:-$HOME/Android/Sdk/ndk/29.0.14206865}/toolchains/llvm/prebuilt/linux-x86_64/bin
NEW=${NEW:-io.trmx.tl}
for abi in x86_64:x86_64 arm64-v8a:aarch64; do
    out=../app/src/main/assets/repath/${abi%%:*}
    mkdir -p "$out"
    cc=("$NDK/${abi##*:}-linux-android26-clang" -O2 -Wall -Wextra -s "-DNEW=\"$NEW\"")
    "${cc[@]}" -static tl-repath.c as-termux-run.c -lz -o "$out/tl-repath"
    # 16 KB pages: this one is loaded into every shell.
    "${cc[@]}" -shared -fPIC -Wl,-z,max-page-size=16384 as-termux-hook.c -o "$out/libtl-as-termux.so"
done
sdk=${ANDROID_HOME:-$HOME/Android/Sdk}
classes=$(mktemp -d)
trap 'rm -r "$classes"' EXIT
javac --release 8 -Xlint:-options -d "$classes" AmCaller.java
"$(find "$sdk/build-tools" -name d8 | sort -V | tail -n 1)" --release --min-api 26 \
    --output ../app/src/main/assets/repath/am.jar "$classes/AmCaller.class"
