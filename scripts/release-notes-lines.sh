#!/usr/bin/env bash
# The `Notes:` lines of the commits in a range, newest first, for writing a release's notes.
#
#   scripts/release-notes-lines.sh FROM [TO]     FROM is the previous release's tag; TO defaults to HEAD
#
# A line that turned out wrong, or whose change was taken out again before any release, is left out
# by a later commit in the range that ends with `Notes-drop: <commit>`, one trailer for each commit
# whose line goes. What was left out is told on stderr. A trailer that names no commit of the range
# with a line fails.
#
# A line counts wherever it stands in the message. Git itself reads trailers from the last paragraph
# alone, so a blank line before Co-Authored-By, or a "Refs #12" beside it, would lose the note.
set -euo pipefail
[ $# -ge 1 ] && [ $# -le 2 ] || { sed -n '2,12p' "$0" | sed 's/^# \{0,1\}//' >&2; exit 2; }
from=$1 to=${2:-HEAD}
for end in "$from" "$to"; do
    git rev-parse --verify --quiet "$end^{commit}" >/dev/null || { echo "no commit $end" >&2; exit 2; }
done

# <key> [log options]: commit<TAB>value, one for each "<key>:" line of the range's messages. A value
# goes on over the indented lines under it, as a trailer's does.
told_by() {
    local key=$1; shift
    git log "$@" --format='@%H%n%B' "$from..$to" | awk -v key="$key:" '
        function out() { if (value != "") print commit "\t" value; value = "" }
        /^@[0-9a-f]+$/ { out(); commit = substr($0, 2); next }
        index($0, key) == 1 { out(); value = substr($0, length(key) + 1); sub(/^[ \t]+/, "", value); next }
        value != "" && /^[ \t]+[^ \t]/ { line = $0; sub(/^[ \t]+/, "", line); value = value " " line; next }
        { out() }
        END { out() }'
}
lines=$(told_by Notes --no-merges)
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
done < <(told_by Notes-drop | cut -f2- | sort -u)
[ -z "$lines" ] || cut -f2- <<<"$lines"
exit $failed
