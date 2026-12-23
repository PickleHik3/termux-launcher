#!/usr/bin/env bash
# Merges a worker's branch into the branch checked out here and pushes only when the merge builds
# and the contract tests pass.
#
#   scripts/merge-gated.sh BRANCH [-m MESSAGE] [--no-push] [PATTERN...]
#
#   MESSAGE   merge commit subject (default: "Merge BRANCH")
#   --no-push hold the merge here because the developer asked. Later merges are then held with it,
#             until someone pushes by hand on the developer's word.
#   PATTERN   extra :app test filters for what the branch touched, e.g. 'com.termux.app.tiling.*'
#
# One merge at a time in a checkout: sessions share it, and a second merge under a running build
# breaks both. A run waits for the one before it, up to a few minutes each, so start it in the
# background. A push also carries earlier merges that were never pushed; each passed its own checks.
#
# Exit 0: merged, checked, pushed (or kept local: --no-push, or an earlier merge is held).
# Exit 1: a check or the push failed, or the branch here and origin's have diverged. This merge was
#         taken out again and BRANCH is as it was. Merge the branch here into BRANCH in its own
#         worktree to see a failed check there; the log is kept beside contract-tests.log.
# Exit 2: conflicts, and the merge was called off. Merge the branch here into BRANCH in its own
#         worktree, resolve, commit, have that commit reviewed, then run this again.
# Exit 3: a pre-release drop is cut from this branch and not published (its vX.Y.Z-pre.N tag is
#         here and not on origin). A merge now is left out of that drop unless it is cut again,
#         so nothing was merged: ask the developer whether this goes in the drop. With their
#         yes, run again with CUT_OK=1 and tell the session that is cutting; an abandoned cut
#         goes with scripts/cut-prerelease.sh --discard.
# Exit 4: BRANCH got a new commit while this waited, so nothing was merged: review it, run again.
#
# After a push it prints what CI's unit tests last said about the branch
# (scripts/unit-tests-status.sh): the gate runs only the contract tests and your patterns, and the
# whole suite runs in CI nightly (or on `gh workflow run unit_tests.yml --ref v2-redesign`), so the
# line can be about an older commit than this merge. A red line is yours to read before the next merge.
#
# After a push it also closes the issues the merged commits name with a GitHub closing keyword
# ("Fixes #12", "closes #12", "Resolves: #12"; one keyword per issue), with a comment naming this
# branch. GitHub closes them only on the default branch, main, which work reaches at a release.
set -u
ROOT=$(cd "$(dirname "$0")/.." && pwd)
cd "$ROOT"
usage() { sed -n '2,/^set -u/p' "$0" | sed '$d'; exit 64; }
branch=
message=
push=1
patterns=()
while [ $# -gt 0 ]; do
    case "$1" in
        -m) [ $# -ge 2 ] || usage; message=$2; shift ;;
        --no-push) push=0 ;;
        -*) usage ;;
        *) if [ -z "$branch" ]; then branch=$1; else patterns+=("$1"); fi ;;
    esac
    shift
done
[ -n "$branch" ] || usage
message=${message:-Merge $branch}
sha=$(git rev-parse --verify --quiet "$branch^{commit}") || { echo "no branch $branch here" >&2; exit 64; }

# The queue. The lock is this checkout's own. NOTE says who holds it and, while a merge is not yet
# checked, how to take it out. Children get no lock (9>&-): a Gradle daemon or git's background
# gc would keep it long after this script.
STATE=$(git rev-parse --absolute-git-dir)/merge-gated
NOTE=$STATE.owner
HELD=$STATE.held
note_get() { sed -n "s/^$1=//p" "$NOTE" 2> /dev/null | head -1; }
owner=0
unchecked=0
take_out() { # <base> <branch head> <branch>: undoes that merge if it is what HEAD is, or is half done
    if [ "$(git rev-parse HEAD)" = "$1" ]; then
        git merge --abort 2> /dev/null
    elif [ "$(git rev-parse HEAD^1 HEAD^2 2> /dev/null)" = "$1"$'\n'"$2" ] && git reset -q --keep "$1" 9>&-; then
        echo "took the merge of $3 out again: $here is back at ${1:0:10}"
    else
        echo "could NOT take the unchecked merge of $3 out of $here: look at git status and git log" >&2
        return 1
    fi
    return 0
}
finish() {
    [ "$owner" = 1 ] || return
    [ "$unchecked" = 0 ] || take_out "$before" "$sha" "$branch"
    rm -f "$NOTE"
}
trap finish EXIT
trap 'exit 130' INT
trap 'exit 143' TERM HUP
if command -v flock > /dev/null; then
    exec 9>> "$STATE.lock"
    if ! flock -n 9; then
        echo "$branch waits for the merge of $(note_get branch) (pid $(note_get pid), since $(note_get since))" >&2
        until flock -w 1 9; do :; done  # in slices: bash runs a trap only between commands
    fi
else
    echo "no flock on this machine: merging without the queue" >&2
fi

# A note still here is from a run that was killed. Its merge was never checked, so it goes.
here=$(git rev-parse --abbrev-ref HEAD)
left=$(note_get before)
[ -z "$left" ] || take_out "$left" "$(note_get sha)" "$(note_get branch)" || { rm -f "$NOTE"; exit 1; }
owner=1
printf 'branch=%s\npid=%s\nsince=%s\n' "$branch" "$$" "$(date +%H:%M)" > "$NOTE"

if [ "$(git rev-parse --verify --quiet "$branch^{commit}")" != "$sha" ]; then
    echo "$branch moved while this waited (it was ${sha:0:10}): NOT merged. Review the new head, then run this again." >&2
    exit 4
fi
if [ -n "$(git status --porcelain --untracked-files=no)" ]; then
    echo "the tree has uncommitted changes; commit or stash them first" >&2
    exit 64
fi

# Level with origin first, so the push at the end is not refused after the checks have run.
if timeout 20 git fetch -q origin "$here" 2> /dev/null 9>&- \
    && ! git merge-base --is-ancestor "origin/$here" HEAD \
    && ! git merge -q --ff-only "origin/$here" > /dev/null 2>&1 9>&-; then
    echo "$here cannot fast-forward to origin/$here: $branch was NOT merged. See: git log --oneline --left-right $here...origin/$here" >&2
    exit 1
fi
if git merge-base --is-ancestor "$sha" HEAD; then
    echo "$branch is already in $here; nothing to merge"
    exit 0
fi
before=$(git rev-parse HEAD)

# The newest drop tag, when origin lacks it, is a cut in progress; its annotation names the commit
# it was cut from (scripts/cut-prerelease.sh). A branch that holds that commit is the cut's base.
cut=$(git tag --list 'v[0-9]*-pre.[0-9]*' | sort -V | tail -1)
if [ -n "$cut" ] && [ "${CUT_OK:-}" != 1 ]; then
    cut_base=$(git tag -l --format='%(contents:body)' "$cut" | sed -n 's/^base: .* \([0-9a-f]\{40\}\)$/\1/p')
    if [ -n "$cut_base" ] && git merge-base --is-ancestor "$cut_base" HEAD 2> /dev/null; then
        timeout 20 git ls-remote --exit-code --tags origin "refs/tags/$cut" > /dev/null 2>&1
        # 2 is "origin has no such tag"; any other failure is the network's, and the push reports it.
        if [ $? -eq 2 ]; then
            echo "$cut is cut from $here and not published: $branch was NOT merged." >&2
            sed -n '/^# Exit 3:/,/--discard\.$/p' "$0" | sed 's/^# *//' >&2
            exit 3
        fi
    fi
fi

printf 'before=%s\nsha=%s\n' "$before" "$sha" >> "$NOTE"
unchecked=1
if ! GIT_REFLOG_ACTION="merge $branch" git merge --no-ff "$sha" -m "$message" > "$STATE.out" 2>&1 9>&-; then
    conflicts=$(git diff --name-only --diff-filter=U)
    if [ -z "$conflicts" ]; then
        echo "git would not merge $branch into $here:"
        tail -5 "$STATE.out"
        exit 1
    fi
    echo "conflicts merging $branch into $here, so the merge was called off:"
    sed 's/^/  /' <<< "$conflicts"
    echo "merge $here into $branch in its own worktree, resolve, commit, review that commit, then run this again"
    exit 2
fi
after=$(git rev-parse HEAD)

if ! scripts/contract-tests.sh --build "${patterns[@]}" 9>&-; then
    log=build/merge-failed-${branch//\//-}.log
    cp build/contract-tests.log "$log" 2> /dev/null && echo "log kept: $ROOT/$log"
    echo "NOT merged: the checks failed with $branch in $here"
    exit 1
fi

# Issue numbers the merged commits close the way GitHub reads closing keywords. Commits already on
# another long-lived branch or upstream are left out: they closed their issues where they landed,
# and an issue opened again since stays open. Read before the push, which moves origin/$here.
closed_by_merge() {
    local ref skip=()
    for ref in main dev v2-redesign nix-edition io-vaj-package; do
        [ "$ref" != "$here" ] && git rev-parse -q --verify "origin/$ref" > /dev/null && skip+=("^origin/$ref")
    done
    git log --format=%B "$before..$after" "${skip[@]}" --not --remotes=upstream \
        | grep -oiE '\b(close[sd]?|fix(e[sd])?|resolve[sd]?):?[[:space:]]+(PickleHik3/termux-launcher)?#[0-9]+' \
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

held= # merges the developer asked to hold that a push from here would send
while read -r commit name; do
    git merge-base --is-ancestor "$commit" HEAD 2> /dev/null || continue
    git merge-base --is-ancestor "$commit" "origin/$here" 2> /dev/null || held="$held $name"
done < <(cat "$HELD" 2> /dev/null)
[ -n "$held" ] || rm -f "$HELD"

if [ "$push" = 1 ] && [ -z "$held" ]; then
    earlier=$(git log --first-parent --format='  %h %s' "origin/$here..$before" 2> /dev/null)
    # The commit that was checked, not HEAD: nothing committed here meanwhile goes out unchecked.
    git push origin "$after:refs/heads/$here" 2>&1 9>&- | tail -1
    if [ "${PIPESTATUS[0]}" != 0 ]; then
        echo "NOT merged: the checks passed and the push FAILED. Run this again; it starts by getting level with origin."
        exit 1
    fi
    unchecked=0
    [ -z "$earlier" ] || printf 'the push also sent what was merged here earlier:\n%s\n' "$earlier"
    read -r tests url <<< "$(scripts/unit-tests-status.sh --branch "$here")"
    case "$tests" in
        red) echo "CI's unit tests are RED on $here: $url (read it before the next merge)" ;;
        green) echo "CI's unit tests were green on $here at their last finished run" ;;
    esac
    echo "merged $branch into $here at ${after:0:10} and pushed"
    close_issues
else
    unchecked=0
    [ "$push" = 1 ] || echo "$after $branch" >> "$HELD"
    echo "merged $branch into $here at ${after:0:10} (not pushed)"
    [ "$push" = 0 ] || echo "the developer asked to hold$held, and a push would send it too. On their word: git push origin $here"
    [ -z "$fixed" ] || echo "issues left open (a later git push does not close them): $fixed"
fi
