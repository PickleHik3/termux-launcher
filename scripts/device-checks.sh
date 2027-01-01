#!/usr/bin/env bash
# What the next pass over a device goes through: every merge since the last pass that changed the
# app, with the checks left for it (merge-gated.sh --check), or the files it changed when none was.
#
#   scripts/device-checks.sh [FROM]         merges after FROM, or after the last pass
#   scripts/device-checks.sh --done COMMIT  COMMIT has had its pass: the next list starts after it
set -u
cd "$(dirname "$0")/.." || exit 1
here=$(git config --get claude.mainBranch || git symbolic-ref --quiet --short HEAD)
last=refs/device-checked
commit() { git rev-parse --verify --quiet "$1^{commit}" || { echo "no commit $1 here" >&2; exit 64; }; }
if [ "${1:-}" = --done ]; then
    sha=$(commit "${2:-}") || exit 64
    git update-ref "$last" "$sha" && echo "the next list starts after ${sha:0:10}"
    exit
fi
from=${1:-$last}
git rev-parse --verify --quiet "$from^{commit}" > /dev/null || { sed -n '2,/^set -u/p' "$0" | sed '$d'; exit 64; }
quiet=0
while read -r c; do
    files=$(git diff --name-only "$c^1" "$c" -- '*src/main/*' '*.gradle')
    [ -n "$files" ] || { quiet=$((quiet + 1)); continue; }
    git log -1 --format='%h %s' "$c"
    checks=$(git log -1 --format='%(trailers:key=Device-check,valueonly,unfold)' "$c" | sed '/^$/d; s/^/  - /')
    if [ -n "$checks" ]; then echo "$checks"; else
        echo "  no check was left; it changed $(wc -l <<< "$files") files: $(head -4 <<< "$files" | sed 's|.*/||' | paste -sd' ' -)"
    fi
done < <(git log --first-parent --reverse --format=%H "$from..$here")
echo "$quiet more changed nothing in the app. All of it is in $(git rev-parse --short=10 "$here")."
