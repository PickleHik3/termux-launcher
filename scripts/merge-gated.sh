#!/usr/bin/env bash
# Merges a worker's branch into the branch checked out here and pushes it.
#
#   scripts/merge-gated.sh BRANCH [-m MESSAGE] [--check TEXT]... [--no-push] [PATTERN...]
#
#   MESSAGE   merge commit subject (default: "Merge BRANCH")
#   --check   what is left to look at after the merge: "DEVICE IMPORTANCE: what to do: what is seen when it
#             is right". scripts/device-checks.sh says which words those are and lists what is left.
#   --no-push hold the merge here because the developer asked. Later merges are then held with it,
#             until someone pushes by hand on the developer's word.
#   PATTERN   extra :app test filters for what the branch touched, e.g. 'com.termux.app.tiling.*'
#
# A branch whose head passed scripts/contract-tests.sh is merged and pushed at once, in seconds. The
# merged result is checked after that: the last line names the command (scripts/merge-check.sh). Start it
# in the background, give your report without waiting for it, and repair what it says this merge broke.
# A branch without such a run is built and tested merged first, which takes minutes, and is pushed only
# when nothing new fails. So is one that changes native code or the build and passed without --build.
# Decided by the developer on 1 January 2027: of 194 merges checked before the push in three days, 12
# failed. Of the 16 failures on file then, one was code that did not compile.
#
# The merge is made without a checkout, and the branch here moves only once it is pushed. A merge waits
# for the one before it, for seconds. A push also carries earlier merges that were never pushed.
#
# Exit 0: merged and pushed (or kept local: --no-push, or an earlier merge is held).
# Exit 1: a check before the push or the push failed, or the branch here and origin's have diverged. Not merged.
#         To see a failed check, merge the branch named in the output into BRANCH in its own
#         worktree; the log's path is printed.
# Exit 2: conflicts, not merged. Merge the branch named in the output into BRANCH in its own
#         worktree, resolve, commit, have that commit reviewed, then run this again.
# Exit 3: a pre-release drop is cut from this branch and not on its way out (its vX.Y.Z-pre.N tag is
#         here, and origin has neither the tag nor the branch cut/<tag> that it is built from). A merge
#         now is left out of that drop unless it is cut again,
#         so nothing was merged: ask the developer whether this goes in the drop. With their
#         yes, run again with CUT_OK=1 and tell the session that is cutting; an abandoned cut
#         goes with scripts/cut-prerelease.sh --discard.
# Exit 4: BRANCH got a new commit while this waited, so nothing was merged: review it, run again.
# Exit 5: BRANCH's head has no review stamp with the verdict merge (pre-merge-review skill).
#
# After a push it prints what CI's unit tests last said about the branch
# (scripts/unit-tests-status.sh): the checks here are only the contract tests and your patterns. The whole
# suite runs in CI on the merged result: a push to the main working branch starts it when the last run
# began over four hours ago (scripts/unit-tests-start.sh), and it runs nightly. So the line can be about
# an older commit than this merge. A red line is yours to read before the next merge.
#
# After a push it also closes the issues the merged commits name with a GitHub closing keyword
# ("Fixes #12", "closes #12", "Resolves: #12"; one keyword per issue), with a comment naming this
# branch. GitHub closes them only on the default branch, main, which work reaches at a release.
set -u
ROOT=$(cd "$(dirname "$0")/.." && pwd)
SELF=$ROOT/scripts/$(basename "$0")
cd "$ROOT" || exit 1
usage() { sed -n '2,/^set -u/p' "$SELF" | sed '$d'; exit 64; }
branch=
message=
push=1
checks=()
patterns=()
while [ $# -gt 0 ]; do
    case "$1" in
        -m) [ $# -ge 2 ] || usage; message=$2; shift ;;
        --check) [ $# -ge 2 ] && [ -n "$2" ] || usage; scripts/device-checks.sh --valid "${2//$'\n'/ }" || exit 64; checks+=(--trailer "Device-check: ${2//$'\n'/ }"); shift ;;
        --no-push) push=0 ;;
        -*) usage ;;
        *) if [ -z "$branch" ]; then branch=$1; else patterns+=("$1"); fi ;;
    esac
    shift
done
[ -n "$branch" ] || usage
message=${message:-Merge $branch}
[ ${#checks[@]} -eq 0 ] || message=$(printf '%s\n' "$message" | git interpret-trailers --no-divider "${checks[@]}")
sha=$(git rev-parse --verify --quiet "$branch^{commit}") || { echo "no branch $branch here" >&2; exit 64; }
here=$(git symbolic-ref --quiet --short HEAD) || { echo "no branch is checked out here to merge into" >&2; exit 64; }
if [ "$branch" = "$here" ]; then
    echo "$branch is the branch checked out here ($ROOT): nothing was merged. Run the script of the checkout it goes into." >&2
    exit 64
fi

for tool in python3 timeout; do
    command -v "$tool" > /dev/null || { echo "$tool is missing (timeout comes with coreutils)" >&2; exit 64; }
done

# The main working branch takes a commit only with a review stamp on it (the pre-merge-review skill).
# hooks/review-gate.py asks the same of the command as typed; a path or a branch it cannot read
# there is plain here.
if [ "$here" = "$(git config --get claude.mainBranch)" ] && ! git merge-base --is-ancestor "$sha" HEAD \
    && ! git merge-base --is-ancestor "$sha" "refs/remotes/origin/$here" 2> /dev/null \
    && ! git config --get-all claude.noReviewBranch | grep -qxF -- "${branch#origin/}"; then
    python3 -Ic '
import json, sys
r = json.load(open(sys.argv[1]))
sys.exit(not (r.get("kind") in ("skip", "asset", "small") or (r.get("kind"), r.get("verdict")) == ("review", "merge")))
' "${CX_STATE:-$HOME/.local/state/cx}/stamps/$sha" 2> /dev/null || {
        echo "${sha:0:10} ($branch) has no review stamp that lets it in: NOT merged. Follow the pre-merge-review skill." >&2
        exit 5
    }
fi

COMMON=$(cd "$(git rev-parse --git-common-dir)" && pwd)
STATE=$COMMON/merge-gated
OUT=$(mktemp)
trap 'rm -f "$OUT"' EXIT
trap 'exit 130' INT
trap 'exit 143' TERM HUP

still_reviewed() { # the branch is where its review stamp was read
    [ "$(git rev-parse --verify --quiet "$branch^{commit}")" = "$sha" ] && return
    echo "$branch moved while this waited (it was ${sha:0:10}): NOT merged. Review the new head, then run this again." >&2
    exit 4
}

# Merge onto the newer of the branch here and origin's, so the push at the end is not refused.
find_base() {
    from=$here
    timeout 20 git fetch -q origin "$here" 2> /dev/null 9>&-
    if git rev-parse --verify --quiet "origin/$here" > /dev/null && ! git merge-base --is-ancestor "origin/$here" "refs/heads/$here"; then
        from=origin/$here
        if ! git merge-base --is-ancestor "refs/heads/$here" "$from"; then
            echo "$here and $from have diverged: $branch was NOT merged. See: git log --oneline --left-right $here...$from" >&2
            exit 1
        fi
    fi
    base=$(git rev-parse "$from^{commit}")
    git merge-base --is-ancestor "$sha" "$base" || return 0
    echo "$branch is already in $from; nothing to merge"
    advance "$base" || { echo "but $here could not move up to $from:"; tail -5 "$OUT"; }
    exit 0
}

advance() { # <commit>: moves the branch here forward to it, with the files when it is checked out
    local try
    for try in 1 2 3 4 5; do  # another git command here may hold index.lock for a moment
        if [ "$(git symbolic-ref --quiet --short HEAD)" = "$here" ]; then
            GIT_REFLOG_ACTION="merge $branch" git merge -q --ff-only "$1" > "$OUT" 2>&1 9>&- && return
        else
            git fetch -q . "$1:refs/heads/$here" > "$OUT" 2>&1 9>&- && return
        fi
        grep -q 'index\.lock' "$OUT" || break
        sleep "$try"
    done
    return 1
}

# The newest drop tag, when origin lacks it, is a cut in progress; its annotation names the commit
# it was cut from (scripts/cut-prerelease.sh). A branch that holds that commit is the cut's base.
# Asked before a check and again before the push: a cut can start in between.
stop_for_a_cut() {
    local cut cut_base
    cut=$(git tag --list 'v[0-9]*-pre.[0-9]*' | sort -V | tail -1)
    if [ -n "$cut" ] && [ "${CUT_OK:-}" != 1 ]; then
        cut_base=$(git tag -l --format='%(contents:body)' "$cut" | sed -n 's/^base: .* \([0-9a-f]\{40\}\)$/\1/p')
        if [ -n "$cut_base" ] && git merge-base --is-ancestor "$cut_base" "$base" 2> /dev/null; then
            timeout 20 git ls-remote --exit-code origin "refs/tags/$cut" "refs/heads/cut/$cut" > /dev/null 2>&1 9>&-
            # 2 is "origin has neither"; any other failure is the network's, and the push reports it.
            if [ $? -eq 2 ]; then
                echo "$cut is cut from $here and not published: $branch was NOT merged." >&2
                sed -n '/^# Exit 3:/,/--discard\.$/p' "$SELF" | sed 's/^# *//' >&2
                exit 3
            fi
        fi
    fi
}

# The merge commit, made from the two commits alone: no checkout, and no old resolution (rerere) in it.
make_merge() {
    local tree code
    tree=$(git merge-tree --write-tree --name-only --no-messages "$base" "$sha" 2> "$OUT")
    code=$?
    if [ "$code" = 1 ]; then
        echo "NOT merged: conflicts merging $branch into $from:"
        sed '1d; s/^/  /' <<< "$tree"
        echo "merge $from into $branch in its own worktree, resolve, commit, review that commit, then run this again"
        exit 2
    fi
    if [ "$code" != 0 ] || ! after=$(git commit-tree "$tree" -p "$base" -p "$sha" -F - <<< "$message" 2>> "$OUT"); then
        echo "NOT merged: git would not merge $branch into $from:"
        tail -5 "$OUT"
        exit 1
    fi
}

# The head passed scripts/contract-tests.sh, which writes that down for the files it ran on. Without --build
# that run compiled no native code and read no lock file, so it is not enough for a branch that changes those.
built='\.(gradle|properties|toml|lock|c|cpp|h|rs|zig|mk|patch|so|pro|aidl)$|(^|/)build-[^/]*\.sh$|(^|/)CMakeLists'
passed() {
    local run fork
    run=$(cat "$COMMON/contract-passed/$(git rev-parse "$sha^{tree}")" 2> /dev/null)
    [ "$run" != build ] || return 0
    why="no run of scripts/contract-tests.sh passed on its head"
    [ -n "$run" ] && fork=$(git merge-base "$base" "$sha") || return 1
    git diff --name-only "$fork" "$sha" | grep -qE "$built" || return 0
    why="it changes native code or the build, and its tests passed without --build"
    return 1
}

find_base
# A commit marked `Move: pure` is looked at here each time: a passed run is remembered for the files, and the
# mark is the commit's, which can come after that run.
moves=project-docs/active/restructure-2027-01-01/moves.py
if [ -f "$moves" ] && ! python3 -I "$moves" "$base..$sha" > "$OUT" 2>&1; then
    echo "NOT merged: a commit of $branch is marked as a move and edits something:"
    cat "$OUT"
    exit 1
fi
checked=
if ! passed; then
    stop_for_a_cut
    make_merge
    checked=$after
    echo "$branch is checked before the push: $why" >&2
    scripts/merge-check.sh --before "$branch" "$checked" "${patterns[@]}"
    case $? in
        0) ;;
        1) echo "NOT merged: the checks failed. To see it, merge $from into $branch in its own worktree"; exit 1 ;;
        *) echo "NOT merged: the checks could not run"; exit 1 ;;
    esac
fi

# One merge at a time from here on. python3 takes the lock, on this shell's fd 9, because macOS has no
# flock command. Children get no lock (9>&-): git's background gc would keep it long after this script.
exec 9>> "$STATE.push.lock"
until python3 -Ic 'import fcntl; fcntl.flock(9, fcntl.LOCK_EX | fcntl.LOCK_NB)' 2> /dev/null; do sleep 0.5; done
still_reviewed
find_base
stop_for_a_cut
if [ -z "$checked" ] || [ "$(git rev-parse "$checked^1")" != "$base" ]; then make_merge; fi

# Issue numbers the merged commits close the way GitHub reads closing keywords. Commits already on
# another long-lived branch or upstream are left out: they closed their issues where they landed,
# and an issue opened again since stays open. Read before the push, which moves origin/$here.
closed_by_merge() {
    local ref skip=()
    for ref in main dev v2-redesign nix-edition io-vaj-package trmx-edition; do
        [ "$ref" != "$here" ] && git rev-parse -q --verify "origin/$ref" > /dev/null && skip+=("^origin/$ref")
    done
    git log --format=%B "$base..$after" "${skip[@]}" --not --remotes=upstream \
        | grep -v '^Device-check:' | grep -oiE '\b(close[sd]?|fix(e[sd])?|resolve[sd]?):?[[:space:]]+(PickleHik3/termux-launcher)?#[0-9]+' \
        | grep -oE '[0-9]+$' | sort -un
}
fixed=$(closed_by_merge | sed "s/^/#/" | tr "\n" " ")

# The push already happened: a failure here is reported and never fails the merge.
close_issues() {
    local n state repo=PickleHik3/termux-launcher
    for n in ${fixed//#/}; do
        state=$(timeout 20 gh issue view "$n" --repo "$repo" --json state -q .state 2> /dev/null)
        case "$state" in
            OPEN) ;;
            CLOSED) continue ;;
            *) echo "could not read issue #$n; close it by hand if this merge fixes it"; continue ;;
        esac
        if timeout 20 gh issue close "$n" --repo "$repo" --comment \
            "Fixed on \`$here\` in $after (merge of \`$branch\`). It reaches users with the next release from that branch." \
            > /dev/null 2>&1; then
            echo "closed issue #$n"
        else
            echo "could not close issue #$n; close it by hand"
        fi
    done
}

remind() { # a merge that left nothing for the next pass over a device
    [ "$here" != "$(git config --get claude.mainBranch)" ] || scripts/device-checks.sh --missing "$after"
}

# Merges the developer asked to hold that a push from here would send. One leaves the list only once
# origin has it on the branch it was merged into: a merge into another branch says nothing about it.
held=
keep=
while read -r commit into name; do
    if git merge-base --is-ancestor "$commit" "origin/$here" 2> /dev/null; then
        [ "$into" != "$here" ] || continue
    elif git merge-base --is-ancestor "$commit" "$after" 2> /dev/null; then
        held="$held $name"
    fi
    keep+="$commit $into $name"$'\n'
done < <(cat "$STATE.held" 2> /dev/null)
printf '%s' "$keep" > "$STATE.held"

if ! git merge-base --is-ancestor "refs/heads/$here" "$after"; then
    echo "NOT merged: $here got a commit from elsewhere just now. Run this again." >&2
    exit 1
fi
trap : INT TERM HUP  # from here to the end the steps belong together; each is short or has a limit
if [ "$push" = 1 ] && [ -z "$held" ]; then
    earlier=$(git log --first-parent --format='  %h %s' "origin/$here..$base" 2> /dev/null)
    timeout -k 5 180 git push origin "$after:refs/heads/$here" 2>&1 9>&- | tail -1
    if [ "${PIPESTATUS[0]}" != 0 ]; then
        echo "NOT merged: the push FAILED. Run this again; it starts from origin's newest."
        exit 1
    fi
    echo "merged $branch into $here at ${after:0:10} and pushed"
    remind
    [ -z "$earlier" ] || printf 'the push also sent what was merged here earlier:\n%s\n' "$earlier"
    if ! advance "$after"; then
        echo "origin has it, but $here in this checkout is behind and could not follow. The next merge tries again;"
        echo "cut no drop from it before that. What stood in the way:"
        tail -5 "$OUT"
    fi
    exec 9>&-  # the next merge can go; what follows only asks GitHub
    read -r tests url about <<< "$(scripts/unit-tests-status.sh --branch "$here")"
    case "$tests" in
        red) echo "CI's unit tests or lint are RED on $here $about: $url (read it before the next merge)" ;;
        green) echo "CI's unit tests were green on $here $about" ;;
    esac
    [ "$here" != "$(git config --get claude.mainBranch)" ] || scripts/unit-tests-start.sh "$here"
    close_issues
else
    if ! advance "$after"; then
        echo "NOT merged: the checkout here could not move to the merge:"
        tail -5 "$OUT"
        exit 1
    fi
    [ "$push" = 1 ] || echo "$after $here $branch" >> "$STATE.held"
    echo "merged $branch into $here at ${after:0:10} (not pushed)"
    remind
    [ "$push" = 0 ] || echo "the developer asked to hold$held, and a push would send it too. On their word: git push origin $here"
    [ -z "$fixed" ] || echo "issues left open (a later git push does not close them): $fixed"
fi
if [ "$after" != "$checked" ]; then
    echo "Now check the merged result: start this in the background, and report without waiting for it"
    printf '  %s' "$ROOT/scripts/merge-check.sh ${after:0:10}"
    [ ${#patterns[@]} -eq 0 ] || printf ' %q' "${patterns[@]}"
    echo
fi
