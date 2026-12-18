#!/usr/bin/env bash
# The full unit suite of the checkout it runs in, one at a time on this machine.
#
#   scripts/full-suite.sh [LOGFILE]
#
# Several worktrees build at once here, and two full suites side by side each take about twice as
# long. A lock in ~/.cache makes a second suite wait for the first; builds and scoped test runs
# don't take it and keep running beside a suite. The suite also holds two of the machine's Gradle
# slots (gradle-slot, from claude-setup) so it shares the cores with other builds; without
# gradle-slot it runs ./gradlew directly. Prints one line per module from the result XML
# (tests, skipped, failures + errors), then each failing test (scripts/suite-summary.py), and exits
# with Gradle's code.
set -u
ROOT=$(cd "$(dirname "$0")/.." && pwd)
LOG=${1:-$ROOT/build/full-suite.log}
mkdir -p "$(dirname "$LOG")" "$HOME/.cache"
LOCK=$HOME/.cache/termux-launcher-full-suite.lock

exec 9>"$LOCK"
if ! flock -n 9; then
    echo "another full suite is running ($(cat "$LOCK.owner" 2>/dev/null)); waiting" >&2
    flock 9
fi
echo "$ROOT since $(date +%H:%M)" > "$LOCK.owner"

cd "$ROOT"
start=$(date +%s)
if command -v gradle-slot >/dev/null; then
    gradle-slot --slots 2 --label "full-suite $(basename "$ROOT")" -- testDebugUnitTest --continue > "$LOG" 2>&1
else
    ./gradlew testDebugUnitTest --continue > "$LOG" 2>&1
fi
code=$?
echo "gradle exit=$code in $(( $(date +%s) - start )) s; log $LOG"
rm -f "$LOCK.owner"
flock -u 9

python3 -I "$ROOT/scripts/suite-summary.py" "$ROOT"
exit $code
