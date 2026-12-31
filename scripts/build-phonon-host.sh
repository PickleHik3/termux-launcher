#!/usr/bin/env bash
# Builds phonon-host/ (the Phonon voice of Read aloud) and puts libtlphonon.so for arm64-v8a and
# x86_64 in app/src/main/jniLibs, and the licence texts of what is in them in THIRD_PARTY_LICENSES.txt.
# All of it is committed: run this after a change in phonon-host/ and commit the result too. The engine has no 32-bit build.
# Needs: rustup with the targets aarch64-linux-android and x86_64-linux-android, cargo-ndk, the NDK.
set -euo pipefail

ROOT="$(cd "$(dirname "$0")/.." && pwd)"
CRATE="$ROOT/phonon-host"
export PATH="$HOME/.cargo/bin:$PATH"
export ANDROID_NDK_HOME="${ANDROID_NDK_HOME:-$HOME/Android/Sdk/ndk/$(sed -n 's/^ndkVersion=//p' "$ROOT/gradle.properties")}"
export CARGO_TARGET_DIR="${CARGO_TARGET_DIR:-$CRATE/target}"

# The engine picks its arithmetic when it is compiled. dotprod and fp16 make it fast enough and are on
# nearly every phone since 2019; PhononNative.supported() keeps the library away from the others, where
# it would crash. 16 KB pages: Android 15.
COMMON="-C link-arg=-Wl,-z,max-page-size=16384 --remap-path-prefix=$HOME=~ --remap-path-prefix=$ROOT=."
export CARGO_TARGET_AARCH64_LINUX_ANDROID_RUSTFLAGS="$COMMON -C target-cpu=generic -C target-feature=+dotprod,+fp16"
export CARGO_TARGET_X86_64_LINUX_ANDROID_RUSTFLAGS="$COMMON -C target-cpu=x86-64-v2"
unset RUSTFLAGS CARGO_ENCODED_RUSTFLAGS

cd "$CRATE"
for abi in arm64-v8a:aarch64-linux-android x86_64:x86_64-linux-android; do
    cargo ndk -t "${abi%%:*}" -P 26 build --release --locked
    install -m 755 "$CARGO_TARGET_DIR/${abi#*:}/release/libtlphonon.so" "$ROOT/app/src/main/jniLibs/${abi%%:*}/libtlphonon.so"
done
python3 "$CRATE/licenses.py"
ls -l "$ROOT"/app/src/main/jniLibs/{arm64-v8a,x86_64}/libtlphonon.so
