#!/usr/bin/env bash
# Makes the key that signs releases, and the lineage in which the public test key vouches for it.
# Run once, by the person who keeps the key. Whoever loses it can never update an installed app again.
#
#   scripts/make-release-key.sh [FOLDER]     default ~/.config/trmx-release-key
#
# Leaves release.jks in FOLDER, which is yours alone, and here app/release-lineage.bin and a new last
# paragraph in SECURITY.md, which are public and to be committed: from that commit on, releases are
# signed with the new key (ADR 0088).
# It asks for a password; RELEASE_KEYSTORE_PASSWORD answers for a test.
set -euo pipefail

ROOT="$(cd "$(dirname "$0")/.." && pwd)"
DIR="${1:-$HOME/.config/trmx-release-key}"
LINEAGE="${RELEASE_LINEAGE:-$ROOT/app/release-lineage.bin}"
die() { echo "make-release-key: $*" >&2; exit 1; }

SDK="${ANDROID_HOME:-$HOME/Android/Sdk}"
APKSIGNER="$(find "$SDK/build-tools" -name apksigner 2>/dev/null | sort -V | tail -n 1)"
[ -n "$APKSIGNER" ] || die "no apksigner under $SDK/build-tools"
case "$(realpath -m "$DIR")/" in "$ROOT"/*) die "$DIR is inside the repository; the key must not be" ;; esac
[ ! -e "$DIR/release.jks" ] || die "$DIR/release.jks is there already; a second key would lock out everybody who has the first"
[ ! -e "$LINEAGE" ] || die "$LINEAGE is there already, so a release key exists: find that one"

if [ -z "${RELEASE_KEYSTORE_PASSWORD:-}" ]; then
  read -rsp "A password for the new key: " RELEASE_KEYSTORE_PASSWORD; echo
  read -rsp "The same again: " again; echo
  [ "$RELEASE_KEYSTORE_PASSWORD" = "$again" ] || die "the two differ; nothing was made"
fi
[ "${#RELEASE_KEYSTORE_PASSWORD}" -ge 6 ] || die "the password needs at least 6 characters"
export RELEASE_KEYSTORE_PASSWORD

umask 077
mkdir -p "$DIR"
keytool -genkeypair -keystore "$DIR/release.jks" -storetype PKCS12 -alias release -keyalg RSA -keysize 4096 \
  -validity 18250 -dname "CN=Trmx Launcher" -storepass:env RELEASE_KEYSTORE_PASSWORD 2>/dev/null ||
  die "keytool made no key"

# The test key hands over installed apps and nothing else: anyone has it, so it may not join the
# launcher's user id (its files) or take an app back. Permission stays on, or Android 16 refuses an
# app that defines a permission of its own. Every app in one shared user needs the same settings.
if ! "$APKSIGNER" rotate --out "$LINEAGE" \
  --old-signer --ks "$ROOT/app/testkey_untrusted.jks" --ks-key-alias alias --ks-pass pass:xrj45yWGLbsO7W0v \
  --set-installed-data true --set-shared-uid false --set-permission true --set-rollback false --set-auth false \
  --new-signer --ks "$DIR/release.jks" --ks-key-alias release --ks-pass env:RELEASE_KEYSTORE_PASSWORD
then
  # Nothing was signed with this key yet, so it can go, and the next run starts clean.
  rm -f "$DIR/release.jks" "$LINEAGE"; die "apksigner made no lineage; the new key is deleted again, run this once more"
fi
chmod 644 "$LINEAGE"

cert="$("$APKSIGNER" lineage --in "$LINEAGE" --print-certs | sed -n 's/^Signer #2 in lineage certificate SHA-256 digest: //p')"

# The policy says which key to expect, so that anyone can check an APK. Not for a lineage made elsewhere, as a test does.
if [ "$LINEAGE" = "$ROOT/app/release-lineage.bin" ]; then
  sed -i '/^Known and intended: every published APK/,$d' "$ROOT/SECURITY.md"
  cat >> "$ROOT/SECURITY.md" <<TEXT
v2 releases of the Termux and Trmx editions, and releases of their add-ons, are signed with this project's
release key when they were made after $(date +%F). On Android 14 and later, Android then takes updates from
that key alone. Its certificate's SHA-256 digest:

    $cert

Known and intended: every other release, the Nix and VAJ editions, and all APKs on Android 8 to 13 count as
signed with the repository's shared test key (\`testkey_untrusted.jks\`), which anyone can use. Install builds
only from this project's GitHub releases.
TEXT
fi
cat <<TEXT

The key:         $DIR/release.jks
Its certificate: $cert
The lineage:     $LINEAGE (public)

Do the rest in one sitting, and put no test build on a phone until step 4 is done: from step 2 to step 4 the
Termux and Trmx releases stop at signing.

1. Copy release.jks and the password to a place that is not this computer, now.
2. Give GitHub both, in this repo and in each add-on's:
     for r in termux-launcher termux-api termux-styling termux-boot; do
       base64 -w0 "$DIR/release.jks" | gh secret set RELEASE_KEYSTORE_BASE64 -R PickleHik3/\$r
       gh secret set RELEASE_KEYSTORE_PASSWORD -R PickleHik3/\$r
     done
3. For builds from this computer to go over a release on a phone, leave release.jks where it is and put the
   password in a file "password" beside it (chmod 600). Otherwise move release.jks away from here:
   dev-install.sh, pong-install.sh and a drop's check on the release phone stop when they find the key without
   its password.
4. Commit app/release-lineage.bin and SECURITY.md and push them: the add-ons read the lineage from GitHub. No
   drop may be prepared and unpublished then: its commit has no lineage, so its APKs can't be built any more.
   main gets the same SECURITY.md, since GitHub shows that one.
TEXT
