#!/usr/bin/env bash
# Builds one probe APK from compiled terminal classes, so two versions can be installed side by side.
#   build.sh PACKAGE VIEW_CLASSES EMULATOR_CLASSES MONO.ttf SANS.ttf    writes ./PACKAGE.apk
# PACKAGE is fp.old or fp.new (stat.py reads those names). The class folders are
# terminal-{view,emulator}/build/intermediates/javac/debug/compileDebugJavaWithJavac/classes.
set -euo pipefail
here=$(cd "$(dirname "$0")" && pwd)
sdk=${ANDROID_HOME:-$HOME/Android/Sdk}; jar=$sdk/platforms/android-35/android.jar; bt=$sdk/build-tools/35.0.0
ann=$(find ~/.gradle/caches/modules-2 -name 'annotation-jvm-1.9*.jar' -print -quit)
pkg=$1 view=$2 emulator=$3
work=$(mktemp -d); trap 'rm -rf "$work"' EXIT
mkdir -p "$work"/{src,cls,dex,assets}
cp "$here/ProbeActivity.java.txt" "$work/src/ProbeActivity.java"
cp "$4" "$work/assets/jb.ttf"; cp "$5" "$work/assets/ds.ttf"
sed "s/package=\"[^\"]*\"/package=\"$pkg\"/" "$here/AndroidManifest.xml" > "$work/AndroidManifest.xml"
javac -nowarn -d "$work/cls" --release 11 -cp "$view:$emulator:$jar:$ann" "$work/src/ProbeActivity.java"
find "$work/cls" "$view" "$emulator" -name '*.class' > "$work/list"
"$bt/d8" --release --min-api 29 --lib "$jar" --output "$work/dex" @"$work/list"
"$bt/aapt2" link -o "$work/p.apk" --manifest "$work/AndroidManifest.xml" -I "$jar" -A "$work/assets"
(cd "$work/dex" && python3 -c "import zipfile; zipfile.ZipFile('$work/p.apk', 'a', zipfile.ZIP_DEFLATED).write('classes.dex')")
"$bt/zipalign" -f 4 "$work/p.apk" "$pkg.apk"
"$bt/apksigner" sign --ks ~/.android/debug.keystore --ks-pass pass:android "$pkg.apk"
