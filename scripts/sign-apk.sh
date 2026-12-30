#!/usr/bin/env bash
# Signs APKs with the release key, vouched for by the public test key every earlier release carries.
#
#   scripts/sign-apk.sh APK...           sign in place, then check
#   scripts/sign-apk.sh --check APK...   check only
#   scripts/sign-apk.sh --edition EDITION APK...
#                                        sign as that edition is signed: Termux and Trmx move to the
#                                        release key once the lineage is committed; until then, and
#                                        for Nix and VAJ, which retire after v2, the APKs stay as
#                                        they are
#
# Android takes an update only from the key it knows. The lineage (app/release-lineage.bin, made once
# by scripts/make-release-key.sh) is the old key's signature under the new one, so an install of any
# earlier release takes the update and keeps its data. It has to be in every release from the first
# one on, stables included: without it somebody coming from an older release is refused, and nobody
# who already has the new key notices (ADR 0088). So a missing key or lineage stops here.
#
# The APK comes in signed by Gradle with the test key, and must: the X11 loader inside it trusts the
# hash of that certificate, which Android still reports first for an app whose key has changed.
#
#   RELEASE_KEYSTORE            the key (default ~/.config/trmx-release-key/release.jks)
#   RELEASE_KEYSTORE_BASE64     the key itself, in base64: how the release workflow holds it
#   RELEASE_KEYSTORE_PASSWORD   its password (default: the file `password` beside it)
#   RELEASE_LINEAGE             the lineage (default app/release-lineage.bin)
#   ANDROID_HOME                the SDK (default ~/Android/Sdk)
set -euo pipefail

ROOT="$(cd "$(dirname "$0")/.." && pwd)"
KEYSTORE="${RELEASE_KEYSTORE:-$HOME/.config/trmx-release-key/release.jks}"
LINEAGE="${RELEASE_LINEAGE:-$ROOT/app/release-lineage.bin}"
TEST_KEYSTORE="$ROOT/app/testkey_untrusted.jks"
TEST_CERT=b6da01480eefd5fbf2cd3771b8d1021ec791304bdd6c4bf41d3faabad48ee5e1
# Android 14. Android 9 to 13 know a lineage too, but refuse one that keeps the test key out of the
# shared user id while an add-on with that key is installed (tried on 9, 12 and 13; 14 brought
# canJoinSharedUserId's "rotate away from an untrusted key"). An APK can carry only one lineage to a
# key, so those versions go on with the test key, like Android 8.
FIRST_SDK=34

die() { echo "sign-apk: $*" >&2; exit 1; }

SDK="${ANDROID_HOME:-$HOME/Android/Sdk}"
APKSIGNER="$(find "$SDK/build-tools" -name apksigner 2>/dev/null | sort -V | tail -n 1)"
[ -n "$APKSIGNER" ] || die "no apksigner under $SDK/build-tools"

check_only=0
case "${1:-}" in
  --check) check_only=1; shift ;;
  --edition)
    edition="${2:-}"; shift 2 || die "--edition needs a name"
    case "$edition" in
      termux|trmx)
        if [ ! -f "$LINEAGE" ]; then
          # A branch from before the switch: with the test key it would be refused by everybody who
          # already has a release signed with the release key.
          [ -z "${RELEASE_KEYSTORE_BASE64:-}" ] || die "there is a release key but no lineage in this commit; merge app/release-lineage.bin into it"
          echo "no release key yet: the $edition APKs keep the test key"; exit 0
        fi ;;
      nix|vaj) echo "the $edition edition keeps the test key"; exit 0 ;;
      *) die "no edition '$edition'" ;;
    esac ;;
esac
[ $# -gt 0 ] || die "name the APKs"
[ -f "$LINEAGE" ] || die "no lineage at $LINEAGE; scripts/make-release-key.sh makes it"

# The certificates in the lineage, oldest first.
certs() { "$APKSIGNER" lineage --in "$1" --print-certs | sed -n 's/^Signer #[0-9]* in lineage certificate SHA-256 digest: //p'; }
mapfile -t chain < <(certs "$LINEAGE")
[ "${#chain[@]}" -ge 2 ] || die "$LINEAGE names ${#chain[@]} keys, not an old and a new one"
[ "${chain[0]}" = "$TEST_CERT" ] || die "$LINEAGE does not start at the test key"
release_cert="${chain[-1]}"

check() {
  local apk="$1" signers trust
  # One line per range of Android versions: "FROM|TO|certificate". Build-tools 35 write 34 as "after 33",
  # and 37 put "V3.1 Signer: (" where older ones have "Signer (".
  signers="$("$APKSIGNER" verify --print-certs "$apk" | sed -nE 's/^(V[0-9.]+ )?Signer:? \(minSdkVersion=(.*), maxSdkVersion=([0-9]*)\) certificate SHA-256 digest: /\2|\3|/p')"
  grep -qxE "($((FIRST_SDK - 1)) \(dev release=true\)|$FIRST_SDK)\|2147483647\|$release_cert" <<<"$signers" ||
    die "$apk is not signed with the release key from Android 14 on"
  [ "$(wc -l <<<"$signers")" = 2 ] && grep -qxE "[0-9]+\|$((FIRST_SDK - 1))\|$TEST_CERT" <<<"$signers" ||
    die "$apk does not carry the test key for Android 9 to 13"
  signers="$("$APKSIGNER" verify --print-certs --min-sdk-version 26 --max-sdk-version 27 "$apk" | sed -n 's/^.*Signer.* certificate SHA-256 digest: //p')"
  [ "$signers" = "$TEST_CERT" ] ||
    die "$apk does not carry the test key for Android 8"
  [ "$(certs "$apk" 2>/dev/null)" = "$(printf '%s\n' "${chain[@]}")" ] ||
    die "$apk carries no lineage: installs of earlier releases would refuse it"
  # What the test key may still do: hand over an installed app. Anyone has that key, so it may not
  # share the app's user id or take the app back.
  trust="$("$APKSIGNER" lineage --in "$apk" --print-certs -v | sed '/^Signer #2/,$d' | sed -n 's/^Has \(.*\) capability *: /\1=/p' | tr '\n' ' ')"
  [ "$trust" = "installed data=true shared UID=false permission=true rollback=false auth=false " ] ||
    die "$apk trusts the test key with: $trust"
}

if [ "$check_only" = 0 ]; then
  if [ -n "${RELEASE_KEYSTORE_BASE64:-}" ]; then
    KEYSTORE="$(umask 077; mktemp)"; trap 'rm -f "$KEYSTORE"' EXIT
    base64 -d <<<"$RELEASE_KEYSTORE_BASE64" > "$KEYSTORE" || die "RELEASE_KEYSTORE_BASE64 is not base64"
  fi
  [ -f "$KEYSTORE" ] || die "no release key at $KEYSTORE"
  if [ -z "${RELEASE_KEYSTORE_PASSWORD:-}" ]; then
    [ -f "$(dirname "$KEYSTORE")/password" ] || die "no RELEASE_KEYSTORE_PASSWORD and no password file beside $KEYSTORE"
    RELEASE_KEYSTORE_PASSWORD="$(cat "$(dirname "$KEYSTORE")/password")"
  fi
  export RELEASE_KEYSTORE_PASSWORD
fi

for apk in "$@"; do
  [ -f "$apk" ] || die "no $apk"
  if [ "$check_only" = 0 ]; then
    signers="$("$APKSIGNER" verify --print-certs --min-sdk-version 26 --max-sdk-version 27 "$apk" 2>&1 || true)"
    grep -qF "$TEST_CERT" <<<"$signers" || die "$apk does not come signed with the test key; the X11 loader in it would refuse the launcher"
    "$APKSIGNER" sign --lineage "$LINEAGE" --rotation-min-sdk-version "$FIRST_SDK" \
      --ks "$TEST_KEYSTORE" --ks-key-alias alias --ks-pass pass:xrj45yWGLbsO7W0v \
      --next-signer --ks "$KEYSTORE" --ks-key-alias release --ks-pass env:RELEASE_KEYSTORE_PASSWORD \
      "$apk"
    rm -f "$apk.idsig"
  fi
  check "$apk"
  echo "signed with the release key, lineage in place: $(basename "$apk")"
done
