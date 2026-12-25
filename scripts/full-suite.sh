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
#
# It runs on the commit that will be merged: a head without a merge, small or skip stamp is refused
# (exit 5). Of 108 such runs from 22 to 25 December 14 were the one that counted; the others were stopped,
# red, or outdated by a later fix. A removal or refactor too large to go without: EARLY=1 before the command.
set -u
ROOT=$(cd "$(dirname "$0")/.." && pwd)
too_early() { # prints why this head should wait; nothing when it may run, or on a machine without the review gate
    local stamps=${CX_STATE:-$HOME/.local/state/cx}/stamps main head branch
    [ -z "${EARLY:-}${CI:-}" ] && [ -d "$stamps" ] || return 0
    main=$(git -C "$ROOT" config --get claude.mainBranch) && head=$(git -C "$ROOT" rev-parse HEAD) || return 0
    branch=$(git -C "$ROOT" symbolic-ref --quiet --short HEAD)
    case "$branch" in main | pre | pre-nix | pre-vaj | pre-trmx | nix-edition | io-vaj-package | trmx-edition) return 0 ;; esac  # never reviewed
    git -C "$ROOT" config --get-all claude.noReviewBranch | grep -qxF "${branch:-HEAD}" && return 0
    git -C "$ROOT" merge-base --is-ancestor "$head" "$main" 2> /dev/null && return 0  # merged: a base, or a release
    if [ -n "$(git -C "$ROOT" status --porcelain --untracked-files=no)" ]; then echo "there are uncommitted changes"; return 0; fi
    if [ ! -f "$stamps/$head" ]; then echo "${head:0:10} has no review stamp yet"
    elif ! grep -Eq '"kind": "(small|skip|asset)"|"verdict": "merge"' "$stamps/$head"; then echo "the review sent ${head:0:10} back"
    fi
}
why=$(too_early)
if [ -n "$why" ]; then
    echo "full suite NOT run: $why. Run it once, on the stamped head that will be merged; until then" >&2
    echo "scripts/contract-tests.sh and scripts/touched-tests.sh. For a large removal or refactor: EARLY=1 $0" >&2
    exit 5
fi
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
