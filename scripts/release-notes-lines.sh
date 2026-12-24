#!/usr/bin/env bash
# The `Notes:` lines of the commits in a range, newest first, for writing a release's notes.
#
#   scripts/release-notes-lines.sh FROM [TO]     FROM is the previous release's tag; TO defaults to HEAD
#
# A line that turned out wrong, or whose change was taken out again before any release, is left out
# by a later commit in the range that ends with `Notes-drop: <commit>`, one trailer for each commit
# whose line goes. What was left out is told on stderr. A trailer that names no commit of the range
# with a line fails.
set -euo pipefail
[ $# -ge 1 ] && [ $# -le 2 ] || { sed -n '2,9p' "$0" | sed 's/^# \{0,1\}//' >&2; exit 2; }
from=$1 to=${2:-HEAD}
for end in "$from" "$to"; do
    git rev-parse --verify --quiet "$end^{commit}" >/dev/null || { echo "no commit $end" >&2; exit 2; }
done

# commit<TAB>line, one for each line of a Notes trailer
lines=$(git log --no-merges --format='@%H%n%(trailers:key=Notes,valueonly,unfold)' "$from..$to" |
    awk '/^@[0-9a-f]+$/ { commit = substr($0, 2); next } NF { print commit "\t" $0 }')
failed=0
declare -A struck=()
while read -r named; do
    [ -n "$named" ] || continue
    commit=$(git rev-parse --verify --quiet "$named^{commit}") || commit=none
    [ -z "${struck[$commit]:-}" ] || continue
    if ! told=$(grep "^$commit"$'\t' <<<"$lines"); then
        echo "Notes-drop: $named has no Notes line in $from..$to" >&2; failed=1; continue
    fi
    struck[$commit]=1
    cut -f2- <<<"$told" | sed 's/^/left out: /' >&2
    lines=$(grep -v "^$commit"$'\t' <<<"$lines" || true)
done < <(git log --format='%(trailers:key=Notes-drop,valueonly)' "$from..$to" | sort -u)
[ -z "$lines" ] || cut -f2- <<<"$lines"
exit $failed
