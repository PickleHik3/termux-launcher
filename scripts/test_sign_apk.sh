#!/usr/bin/env bash
# Cases for scripts/sign-apk.sh and scripts/make-release-key.sh, on an empty APK with a throwaway key.
#   scripts/test_sign_apk.sh
set -u
SCRIPTS=$(cd "$(dirname "$0")" && pwd); ROOT=$(dirname "$SCRIPTS")
export ANDROID_HOME="${ANDROID_HOME:-$HOME/Android/Sdk}"
T=$(mktemp -d); trap 'rm -rf "$T"' EXIT; cd "$T" || exit 1
tool() { find "$ANDROID_HOME/build-tools" -name "$1" | sort -V | tail -n 1; }
APKSIGNER=$(tool apksigner)
# A failed case leaves a file, since the cases after the key is made run side by side.
says() { # NAME EXIT TEXT COMMAND...
    local name=$1 want=$2 text=$3 out code; shift 3
    out=$("$@" 2>&1); code=$?
    if [ "$code" = "$want" ] && grep -qF -- "$text" <<<"$out"; then echo "ok   $name"
    else printf 'FAIL %s: exit %s, wanted %s and "%s"\n%s\n' "$name" "$code" "$want" "$text" "$out"; touch "$T/bad"; fi
}
test_key() { "$APKSIGNER" sign --ks "$ROOT/app/testkey_untrusted.jks" --ks-key-alias alias --ks-pass pass:xrj45yWGLbsO7W0v "$1"; }

echo '<manifest xmlns:android="http://schemas.android.com/apk/res/android" package="a.b"><uses-sdk android:minSdkVersion="26" android:targetSdkVersion="28"/></manifest>' > m.xml
"$(tool aapt2)" link -I "$(ls "$ANDROID_HOME"/platforms/*/android.jar | sort -V | tail -n 1)" --manifest m.xml -o plain.apk || exit 1
cp plain.apk unsigned.apk; test_key plain.apk

export RELEASE_LINEAGE=$T/lineage.bin RELEASE_KEYSTORE=$T/key/release.jks
fresh() { cp plain.apk "$1"; }
fresh a.apk
says "no lineage: signing stops" 1 "no lineage" "$SCRIPTS/sign-apk.sh" a.apk
says "no lineage: the editions keep the test key" 0 "keep the test key" "$SCRIPTS/sign-apk.sh" --edition termux a.apk

says "a commit from before the switch stops once there is a key" 1 "no lineage in this commit" env RELEASE_KEYSTORE_BASE64=x "$SCRIPTS/sign-apk.sh" --edition termux a.apk

export RELEASE_KEYSTORE_PASSWORD=throwaway
says "the key is made" 0 "$T/key/release.jks" "$SCRIPTS/make-release-key.sh" "$T/key"
says "a key inside the repository is refused" 1 "inside the repository" env RELEASE_LINEAGE="$T/none.bin" "$SCRIPTS/make-release-key.sh" "$ROOT/app/key" &
{
    mkdir -p repo/app repo/scripts; cp "$ROOT/SECURITY.md" repo/; cp "$ROOT/app/testkey_untrusted.jks" repo/app/; cp "$SCRIPTS/make-release-key.sh" repo/scripts/
    says "the key made for real" 0 "Commit app/release-lineage.bin and SECURITY.md" env -u RELEASE_LINEAGE repo/scripts/make-release-key.sh "$T/real"
    says "SECURITY.md names its certificate" 0 "" grep -qE '^    [0-9a-f]{64}$' repo/SECURITY.md
} &
says "a second key is refused" 1 "there already" "$SCRIPTS/make-release-key.sh" "$T/key" &
says "a second key elsewhere is refused" 1 "a release key exists" "$SCRIPTS/make-release-key.sh" "$T/other" &
says "the test key alone fails the check" 1 "not signed with the release key" "$SCRIPTS/sign-apk.sh" --check plain.apk &
{
    says "Termux is signed" 0 "lineage in place" "$SCRIPTS/sign-apk.sh" --edition termux a.apk
    says "and passes the check" 0 "lineage in place" "$SCRIPTS/sign-apk.sh" --check a.apk
    says "signing again still passes" 0 "lineage in place" "$SCRIPTS/sign-apk.sh" a.apk
} &
fresh b.apk
{
    says "Nix keeps the test key" 0 "keeps the test key" "$SCRIPTS/sign-apk.sh" --edition nix b.apk
    says "Nix was left alone" 0 "" cmp plain.apk b.apk
} &
fresh c.apk
cp unsigned.apk u.apk
says "an APK that Gradle did not sign with the test key stops" 1 "does not come signed with the test key" "$SCRIPTS/sign-apk.sh" u.apk &
says "an unknown edition stops" 1 "no edition" "$SCRIPTS/sign-apk.sh" --edition beta c.apk &
says "a missing key stops, even with the lineage" 1 "no release key" env RELEASE_KEYSTORE="$T/none/release.jks" "$SCRIPTS/sign-apk.sh" --edition trmx c.apk &
fresh d.apk
says "the key from the workflow's secret" 0 "lineage in place" env RELEASE_KEYSTORE="$T/none/release.jks" RELEASE_KEYSTORE_BASE64="$(base64 -w0 key/release.jks)" "$SCRIPTS/sign-apk.sh" --edition trmx d.apk &

release=(--ks key/release.jks --ks-key-alias release --ks-pass env:RELEASE_KEYSTORE_PASSWORD)
old=(--ks "$ROOT/app/testkey_untrusted.jks" --ks-key-alias alias --ks-pass pass:xrj45yWGLbsO7W0v)
# The mistake a stable release could make: the right key, without the old one vouching for it.
{
    fresh e.apk; "$APKSIGNER" sign "${release[@]}" e.apk
    says "the release key without the lineage fails the check" 1 "" "$SCRIPTS/sign-apk.sh" --check e.apk
} &
# From Android 13 on instead of 14, updates with an old add-on installed are refused there.
{
    fresh f.apk; "$APKSIGNER" sign --lineage "$RELEASE_LINEAGE" --rotation-min-sdk-version 33 "${old[@]}" --next-signer "${release[@]}" f.apk
    says "the release key on Android 13 fails the check" 1 "from Android 14 on" "$SCRIPTS/sign-apk.sh" --check f.apk
} &
# A lineage that leaves the test key its default trust: it could still join the launcher's user id.
{
    "$APKSIGNER" rotate --out open.bin --old-signer "${old[@]}" --new-signer "${release[@]}"
    fresh g.apk
    says "a lineage that trusts the test key too far fails" 1 "trusts the test key with" env RELEASE_LINEAGE="$T/open.bin" "$SCRIPTS/sign-apk.sh" g.apk
} &
wait
[ ! -e "$T/bad" ]
