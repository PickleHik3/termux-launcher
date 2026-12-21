#!/usr/bin/env bash
# Merges a worker's branch into the branch checked out here and pushes only when the merge builds
# and the contract tests pass.
#
#   scripts/merge-gated.sh BRANCH [-m MESSAGE] [--no-push] [PATTERN...]
#
#   MESSAGE   merge commit subject (default: "Merge BRANCH")
#   PATTERN   extra :app test filters for what the branch touched, e.g. 'com.termux.app.tiling.*'
#
# Exit 0: merged, checked, pushed (or kept local with --no-push).
# Exit 2: conflicts; resolve them, commit, then run scripts/contract-tests.sh --build yourself.
# Exit 1: merged but a check or the push failed; the merge stays local. Fix on top, or drop it
#         with the `git reset --hard` line printed below.
# Exit 3: a pre-release drop is cut from this branch and not published (its vX.Y.Z-pre.N tag is
#         here and not on origin). A merge now is left out of that drop unless it is cut again,
#         so nothing was merged: ask the developer whether this goes in the drop. With their
#         yes, run again with CUT_OK=1 and tell the session that is cutting; an abandoned cut
#         goes with scripts/cut-prerelease.sh --discard.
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
[ $# -ge 1 ] || { sed -n '2,27p' "$0"; exit 64; }
branch=$1; shift
message="Merge $branch"
push=1
patterns=()
while [ $# -gt 0 ]; do
    case "$1" in
        -m) message=$2; shift 2 ;;
        --no-push) push=0; shift ;;
        *) patterns+=("$1"); shift ;;
    esac
done

if [ -n "$(git status --porcelain --untracked-files=no)" ]; then
    echo "the tree has uncommitted changes; commit or stash them first" >&2
    exit 64
fi
here=$(git rev-parse --abbrev-ref HEAD)
before=$(git rev-parse --short HEAD)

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
            sed -n '14,18p' "$0" | sed 's/^# *//' >&2
            exit 3
        fi
    fi
fi

if ! git merge --no-ff "$branch" -m "$message" > /dev/null 2>&1; then
    echo "conflicts merging $branch into $here:"
    git diff --name-only --diff-filter=U | sed 's/^/  /'
    echo "resolve, commit, then: scripts/contract-tests.sh --build ${patterns[*]:-}"
    exit 2
fi

if ! scripts/contract-tests.sh --build "${patterns[@]}"; then
    echo "NOT pushed. The merge is local on $here; to drop it: git reset --hard $before"
    exit 1
fi

after=$(git rev-parse --short HEAD)

# Issue numbers the merged commits close the way GitHub reads closing keywords. Commits already on
# another long-lived branch or upstream are left out: they closed their issues where they landed,
# and an issue opened again since stays open. Read before the push, which moves origin/$here.
closed_by_merge() {
    local ref skip=()
    for ref in main dev v2-redesign nix-edition io-vaj-package; do
        [ "$ref" != "$here" ] && git rev-parse -q --verify "origin/$ref" > /dev/null && skip+=("^origin/$ref")
    done
    git log --format=%B "$before..HEAD" "${skip[@]}" --not --remotes=upstream \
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
            "Fixed on \`$here\` in $(git rev-parse HEAD) (merge of \`$branch\`). It reaches users with the next release from that branch." \
            > /dev/null 2>&1; then
            echo "closed issue #$n"
        else
            echo "could not close issue #$n; close it by hand"
        fi
    done
}
if [ "$push" = 1 ]; then
    git push origin "$here" 2>&1 | tail -1
    if [ "${PIPESTATUS[0]}" != 0 ]; then
        echo "merged $branch into $here at $after; the push FAILED, so it is local only"
        echo "to merge again on the new tip: git reset --hard $before && git pull && scripts/merge-gated.sh $branch"
        [ -z "$fixed" ] || echo "issues left open (close them once the merge is on origin): $fixed"
        exit 1
    fi
    read -r tests url <<< "$(scripts/unit-tests-status.sh --branch "$here")"
    case "$tests" in
        red) echo "CI's unit tests are RED on $here: $url (read it before the next merge)" ;;
        green) echo "CI's unit tests were green on $here at their last finished run" ;;
    esac
    echo "merged $branch into $here at $after and pushed"
    close_issues
else
    echo "merged $branch into $here at $after (not pushed)"
    [ -z "$fixed" ] || echo "issues left open (a later git push does not close them): $fixed"
fi
