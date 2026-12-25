#!/usr/bin/env bash
# Moves the Termux base a fresh install gets to Termux's newest release: rewrites the release name
# and the four checksums in BootstrapPackage.java. Each file is downloaded and hashed here, and
# compared with the checksum GitHub lists. Then try a fresh install on an emulator.
#
#   scripts/pin-bootstrap.sh
set -euo pipefail
cd "$(git rev-parse --show-toplevel)"
file=app/src/main/java/com/termux/app/BootstrapPackage.java
tmp=$(mktemp -d); trap 'rm -rf "$tmp"' EXIT
curl -fsSL -m 30 -o "$tmp/release.json" https://api.github.com/repos/termux/termux-packages/releases/latest
python3 -I - "$tmp/release.json" >"$tmp/list" <<'PY'
import json, re, sys
release = json.load(open(sys.argv[1]))
tag = release["tag_name"]
assets = {a["name"]: a for a in release["assets"]}
if not re.fullmatch(r"bootstrap-[\w.+-]+", tag):
    sys.exit(f"pin-bootstrap: the newest release is {tag}, not a bootstrap")
print(tag)
for arch in ("aarch64", "arm", "x86_64", "i686"):
    asset = assets[f"bootstrap-{arch}.zip"]
    print(arch, asset["digest"].removeprefix("sha256:"), asset["browser_download_url"])
PY
tag=$(head -1 "$tmp/list")
pids=()
while read -r arch _ url; do
    curl -fsSL -m 300 -o "$tmp/$arch.zip" "$url" & pids+=($!)
done < <(tail -n +2 "$tmp/list")
for pid in "${pids[@]}"; do wait "$pid"; done
edits=(-e "s|RELEASE = \"[^\"]*\"|RELEASE = \"$tag\"|")
while read -r arch listed _; do
    sum=$(sha256sum "$tmp/$arch.zip" | cut -d' ' -f1)
    [ "$sum" = "$listed" ] || { echo "pin-bootstrap: $arch is $sum, GitHub lists $listed" >&2; exit 1; }
    edits+=(-e "s|SHA256_${arch^^} = \"[^\"]*\"|SHA256_${arch^^} = \"$sum\"|")
done < <(tail -n +2 "$tmp/list")
sed -i "${edits[@]}" "$file"
if git diff --quiet -- "$file"; then echo "already on $tag"; else echo "now on $tag"; fi
