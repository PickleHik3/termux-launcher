#!/usr/bin/env bash
# Cases for scripts/release-notes-lines.sh, in a throwaway repo.
#   scripts/test_release_notes_lines.sh
set -u
LINES_SH=$(cd "$(dirname "$0")" && pwd)/release-notes-lines.sh
T=$(mktemp -d); trap 'rm -rf "$T"' EXIT
export GIT_AUTHOR_NAME=t GIT_AUTHOR_EMAIL=t@t GIT_COMMITTER_NAME=t GIT_COMMITTER_EMAIL=t@t
export GIT_CONFIG_GLOBAL=/dev/null GIT_CONFIG_SYSTEM=/dev/null
cd "$T" && git init -q -b main . || exit 1
commit() { git commit -q --allow-empty -m "$1"; }
bad=0
is() { if [ "$2" = "$3" ]; then echo "ok   $1"; else printf 'FAIL %s:\n--- wanted\n%s\n--- got\n%s\n' "$1" "$3" "$2"; bad=1; fi; }
co='Co-Authored-By: t <t@t>'

commit start; git tag start
commit "fix: a

Notes: In the last paragraph.
$co"
commit "fix: b

Notes: Over a blank line.

$co"
commit "fix: c

Refs #12
Notes: Beside a reference.
$co"
commit "fix: d

Notes: Long enough to go on
  over a second line.

$co"
commit "fix: e

The Notes: line of an earlier commit is only spoken of here.

$co"
is "each line is found, newest first" "$("$LINES_SH" start 2>&1)" "Long enough to go on over a second line.
Beside a reference.
Over a blank line.
In the last paragraph."

commit "fix: f

Notes-drop: $(git rev-parse --short HEAD~2)

$co"
is "a dropped line is left out" "$("$LINES_SH" start 2> err)" "Long enough to go on over a second line.
Over a blank line.
In the last paragraph."
is "and named" "$(cat err)" "left out: Beside a reference."

commit "fix: g

Notes-drop: $(git rev-parse --short HEAD~1)
$co"
"$LINES_SH" start > /dev/null 2>&1
is "dropping a commit without a line fails" $? 1
exit $bad
