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
# On a branch that is still to be merged it is refused (exit 5): after a merge CI runs the suite on the
# merged result (scripts/merge-gated.sh). Of 70 runs here from 25 to 29 December 2026, 54 passed, 10 were
# stopped and 6 failed, and they were 23% of all build time. A removal or refactor too large to merge
# without it: EARLY=1 before the command, once, on the reviewed head.
set -u
ROOT=$(cd "$(dirname "$0")/.." && pwd)
unmerged() { # true on a branch still to be merged; false on a machine without the review gate
    local main head branch
    [ -z "${EARLY:-}${CI:-}" ] || return 1
    main=$(git -C "$ROOT" config --get claude.mainBranch) && head=$(git -C "$ROOT" rev-parse HEAD) || return 1
    branch=$(git -C "$ROOT" symbolic-ref --quiet --short HEAD)
    case "$branch" in main | pre | pre-nix | pre-vaj | pre-trmx | nix-edition | io-vaj-package | trmx-edition) return 1 ;; esac  # never reviewed
    git -C "$ROOT" config --get-all claude.noReviewBranch | grep -qxF "${branch:-HEAD}" && return 1
    [ "$branch" != "$main" ] || return 1
    # A merged commit, a base or a release, may run; with edits on it, it is a branch before its first commit.
    ! git -C "$ROOT" merge-base --is-ancestor "$head" "$main" 2> /dev/null \
        || [ -n "$(git -C "$ROOT" status --porcelain --untracked-files=no)" ]
}
if unmerged; then
    echo "full suite NOT run: this branch is not merged yet, and CI runs the suite after the merge. Until then" >&2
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
