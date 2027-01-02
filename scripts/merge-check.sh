#!/usr/bin/env bash
# Builds a merge and runs the contract tests on it, in a worktree of its own.
#
#   scripts/merge-check.sh COMMIT [PATTERN...]
#
# For a merge that scripts/merge-gated.sh pushed before it was checked: that prints this command. Run it
# in the background, and hold no report for it. It checks the newest merge, which holds COMMIT too, and
# only when that fails COMMIT itself and the one before it. One check at a time; a run ends at once when
# the check of a later merge was green.
#
#   PATTERN   extra :app test filters, as for merge-gated.sh
#
# Exit 0: COMMIT broke nothing. What fails through another merge is named.
# Exit 1: COMMIT broke what is named. Repair it now: every new branch starts from it.
# Exit 2: the worktree could not be made ready, so nothing was checked.
#
#   scripts/merge-check.sh --before BRANCH COMMIT [PATTERN...]
#
# is merge-gated.sh's own call, before it pushes a branch that has no passed run. It checks COMMIT, and when
# a test fails the commit before it: what failed there already holds no merge up, so a repair can get in.
#
# The worktree is wt-merge-check beside the main checkout. Every run empties it of edits: don't work there.
set -u
ROOT=$(cd "$(dirname "$0")/.." && pwd)
SELF=$ROOT/scripts/$(basename "$0")
cd "$ROOT" || exit 1
usage() { sed -n '2,/^set -u/p' "$SELF" | sed '$d'; exit 64; }
branch=
if [ "${1:-}" = --before ]; then [ $# -ge 3 ] || usage; branch=$2; shift 2; fi
case "${1:--}" in -*) usage ;; esac
commit=$(git rev-parse --verify --quiet "$1^{commit}") || { echo "no commit $1 here" >&2; exit 64; }
shift
patterns=("$@")
name=${branch:-${commit:0:10}}

COMMON=$(cd "$(git rev-parse --git-common-dir)" && pwd)
STATE=$COMMON/merge-gated
CHECK=$(dirname "$(dirname "$COMMON")")/wt-merge-check
# An empty file for each commit that passed (and its patterns). A failure is kept for this run only, in
# $FAILED, so that running again checks again.
PASSED=$STATE.checks
mkdir -p "$PASSED"
find "$PASSED" -type f -mtime +7 -delete 2> /dev/null
FAILED=$(mktemp -d) || exit 2
trap 'rm -rf "$FAILED"' EXIT
key=
[ ${#patterns[@]} -eq 0 ] || key=.$(printf '%s\n' "${patterns[@]}" | git hash-object --stdin | cut -c1-10)

covered() { # a later merge that holds this one was green; not enough for a run with patterns of its own
    local f green
    [ -z "$branch$key" ] || return 1
    for f in "$PASSED"/*; do
        green=${f##*/}; green=${green%%.*}
        git merge-base --is-ancestor "$commit" "$green" 2> /dev/null || continue
        echo "${commit:0:10} is fine: ${green:0:10}, which holds it, builds and passes"
        return 0
    done
    return 1
}

# The queue: one lock for the repo, since there is one worktree to check in. python3 takes it, on
# this shell's fd 9, because macOS has no flock command. Children get no lock (9>&-): a Gradle
# daemon or git's background gc would keep it long after this script.
note_get() { sed -n "s/^$1=//p" "$STATE.owner" 2> /dev/null | head -1; }
take_lock() { python3 -Ic 'import fcntl; fcntl.flock(9, fcntl.LOCK_EX | fcntl.LOCK_NB)' 2> /dev/null; }
trap 'exit 130' INT
trap 'exit 143' TERM HUP
covered && exit 0
exec 9>> "$STATE.lock"
if ! take_lock; then
    echo "$name waits for the check of $(note_get branch) (pid $(note_get pid), since $(note_get since))" >&2
    # A branch that waits to be merged goes before a merge that is in already.
    until take_lock; do if [ -n "$branch" ]; then sleep 1; else sleep 3; fi; done
    covered && exit 0
fi
trap 'rm -rf "$FAILED" "$STATE.owner"' EXIT
printf 'branch=%s\npid=%s\nsince=%s\n' "$name" "$$" "$(date +%H:%M)" > "$STATE.owner"

prepare() { # <commit>: gets the worktree to it. Its build output stays between runs; edits do not.
    if [ ! -e "$CHECK" ]; then
        git worktree prune
        git worktree add -q --detach "$CHECK" "$1" 9>&- || return 1
    fi
    if [ "$(cd "$(git -C "$CHECK" rev-parse --git-common-dir)" 2> /dev/null && pwd)" != "$COMMON" ]; then
        echo "$CHECK is not a worktree of this repo; move it away" >&2
        return 1
    fi
    rm -f "$(git -C "$CHECK" rev-parse --absolute-git-dir)/index.lock"  # from a killed run: the lock is ours
    { git -C "$CHECK" reset -q --hard && git -C "$CHECK" checkout -q --detach "$1" && git -C "$CHECK" clean -fdq; } 9>&- && return
    echo "could not get $CHECK ready" >&2
    return 1
}

check() { # <commit>: true when it builds and passes; else what was printed is in $FAILED/<commit>
    local log
    [ ! -e "$PASSED/$1$key" ] || return 0
    [ ! -e "$FAILED/$1" ] || return 1
    prepare "$1" || exit 2
    # SHARE_BUILD: the first build of each new worktree starts from what this one leaves in the build cache (app/build.gradle).
    if SHARE_BUILD=1 "$CHECK/scripts/contract-tests.sh" --build "${patterns[@]}" > "$STATE.check.out" 2>&1 9>&-; then
        : > "$PASSED/$1$key" && return
    fi
    mv "$STATE.check.out" "$FAILED/$1"
    log=$name; [ "$1" = "$commit" ] || log=${1:0:10}
    log=$CHECK/build/merge-failed-${log//\//-}.log
    cp "$CHECK/build/contract-tests.log" "$log" 2> /dev/null && echo "log kept: $log" >> "$FAILED/$1"
    return 1
}

failing() { # <commit>: what is wrong with it, a line each and sorted: failed classes, compile errors, documents
    grep -vE '^(contract tests exit=|log kept: |hint: |moves: |.*: 0 problems$|$)' "$FAILED/$1" 2> /dev/null | sort -u
}

before=$(git rev-parse "$commit^1")
new_failures() { # what fails in COMMIT and not in the commit before it. Nothing to compare with: all of it
    check "$before"
    # A number alone makes no new failure: a count that went down, a line that moved.
    awk 'function plain(s) { s = " " s; gsub(/[^A-Za-z_0-9][0-9]+/, " #", s); return s }
         FILENAME == ARGV[1] { old[plain($0)] = 1; next }
         !(plain($0) in old)' <(failing "$before") <(failing "$commit") > "$FAILED/new"
    [ -s "$FAILED/new" ] && return
    # Failed without a word it can be held to, while the commit before it passed.
    [ -e "$FAILED/$before" ] || cat "$FAILED/$commit" > "$FAILED/new"
    [ -s "$FAILED/new" ]
}

if [ -n "$branch" ]; then
    check "$commit" && exit 0
    # Only a test that ran and failed can have failed before. A build that does not get that far stops the
    # merge: Gradle not starting looks the same on both commits.
    if ! grep -q '^FAILED ' "$FAILED/$commit" || new_failures; then cat "$FAILED/$commit"; exit 1; fi
    printf '%s breaks nothing. This failed at %s before it, and still does:\n%s\n' "$branch" "${before:0:10}" "$(failing "$commit")"
    exit 0
fi

here=$(git symbolic-ref --quiet --short HEAD)
tip=$commit
for ref in "refs/heads/$here" "refs/remotes/origin/$here"; do
    git merge-base --is-ancestor "$tip" "$ref" 2> /dev/null && tip=$(git rev-parse "$ref")
done
if check "$tip"; then
    echo "${commit:0:10} is fine: ${tip:0:10} on $here builds and passes"
    exit 0
fi
if check "$commit"; then
    printf '%s is fine. A later merge into %s fails, and its own check says so:\n%s\n' "${commit:0:10}" "$here" "$(failing "$tip")"
    exit 0
fi
if ! new_failures; then
    printf '%s broke nothing. This failed on %s before it:\n%s\n' "${commit:0:10}" "$here" "$(failing "$commit")"
    exit 0
fi
printf '%s is pushed and BROKE this on %s:\n%s\n' "${commit:0:10}" "$here" "$(cat "$FAILED/new")"
grep '^log kept: ' "$FAILED/$commit"
echo "Repair it now, on a new branch from $here: every new branch starts from it."
exit 1
