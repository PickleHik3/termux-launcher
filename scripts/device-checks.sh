#!/usr/bin/env bash
# What the next pass over a device goes through: every merge since the last pass that changed what is
# installed, with the checks left for it (merge-gated.sh --check), or the files it changed when none was.
#
#   scripts/device-checks.sh [FROM]           merges after FROM, or after the last pass
#   scripts/device-checks.sh --done COMMIT    COMMIT has had its pass: the next list starts after it
#   scripts/device-checks.sh --missing COMMIT says so when this merge changed the app and left no check
set -u
ROOT=$(cd "$(dirname "$0")/.." && pwd)
SELF=$ROOT/scripts/$(basename "$0")
cd "$ROOT" || exit 1
last=refs/device-checked
usage() { sed -n '2,/^set -u/p' "$SELF" | sed '$d'; exit 64; }
commit() { git rev-parse --verify --quiet "$1^{commit}" || { echo "no commit $1 here" >&2; exit 64; }; }
checks() { git log -1 --format='%(trailers:key=Device-check,valueonly,unfold)' "$1" | sed '/^$/d; s/^/  - /'; }
app_files() { # everything but what no user ever installs
    git diff --name-only "$1^1" "$1" -- . ':!docs' ':!project-docs' ':!scripts' ':!tools' ':!ci' ':!.github' ':!resources' \
        ':!screenshots' ':!.gitignore' ':!.gitattributes' ':!.editorconfig' ':!*.md' ':!*src/test/*' ':!*src/androidTest/*'
}
case "${1:-}" in
    --done)
        [ $# -eq 2 ] || usage
        sha=$(commit "$2") || exit 64
        git update-ref "$last" "$sha" && echo "the next list starts after ${sha:0:10}"
        exit ;;
    --missing)
        [ $# -eq 2 ] || usage
        sha=$(commit "$2") || exit 64
        [ -n "$(checks "$sha")" ] || [ -z "$(app_files "$sha")" ] \
            || echo "no --check was given: the next device pass sees only which files this changed"
        exit ;;
    -*) usage ;;
esac
from=${1:-$last}
[ -n "${1:-}" ] || git rev-parse --verify --quiet "$from" > /dev/null || usage
from=$(commit "$from") || exit 64
to=$(commit "$(git config --get claude.mainBranch || echo HEAD)") || exit 64
quiet=0
for c in $(git log --first-parent --reverse --format=%H "$from..$to"); do
    left=$(checks "$c")
    files=$(app_files "$c")
    if [ -z "$left$files" ]; then quiet=$((quiet + 1)); continue; fi
    git log -1 --format='%h %s' "$c"
    if [ -n "$left" ]; then echo "$left"; else
        echo "  no check was left; files changed: $(grep -c . <<< "$files"), $(head -4 <<< "$files" | sed 's|.*/||' | paste -sd' ' -)"
    fi
done
echo "$quiet more changed nothing in the app. The list goes up to ${to:0:10}."
