#!/usr/bin/env bash
# Merges a worker's branch into the branch checked out here and pushes it, once the merge builds
# and the contract tests pass.
#
#   scripts/merge-gated.sh BRANCH [-m MESSAGE] [--check TEXT]... [--no-push] [PATTERN...]
#
#   MESSAGE   merge commit subject (default: "Merge BRANCH")
#   --check   what to look at on a device after the merge: what to do, and what is seen when it is
#             right. One session goes through these in one pass (scripts/device-checks.sh).
#   --no-push hold the merge here because the developer asked. Later merges are then held with it,
#             until someone pushes by hand on the developer's word.
#   PATTERN   extra :app test filters for what the branch touched, e.g. 'com.termux.app.tiling.*'
#
# The merge is made and checked in a worktree of its own, wt-merge-check beside the main checkout,
# which this script empties of edits on every run: don't work there. The branch here moves only to a
# merge that passed, so a failed one leaves nothing behind and others can build here meanwhile.
# One merge at a time: a run waits for the one before it, up to a few minutes each, so start it in
# the background. A push also carries earlier merges that were never pushed; each passed its checks.
#
# Exit 0: merged, checked, pushed (or kept local: --no-push, or an earlier merge is held).
# Exit 1: a check or the push failed, or the branch here and origin's have diverged. Not merged.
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
# (scripts/unit-tests-status.sh): the gate runs only the contract tests and your patterns. The whole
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
        --check) [ $# -ge 2 ] && [ -n "$2" ] || usage; checks+=(--trailer "Device-check: ${2//$'\n'/ }"); shift ;;
        --no-push) push=0 ;;
        -*) usage ;;
        *) if [ -z "$branch" ]; then branch=$1; else patterns+=("$1"); fi ;;
    esac
    shift
done
[ -n "$branch" ] || usage
message=${message:-Merge $branch}
[ ${#checks[@]} -eq 0 ] || message=$(printf '%s\n' "$message" | git interpret-trailers "${checks[@]}")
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

# The queue: one lock for the repo, since there is one worktree to check in. python3 takes it, on
# this shell's fd 9, because macOS has no flock command. Children get no lock (9>&-): a Gradle
# daemon or git's background gc would keep it long after this script.
COMMON=$(cd "$(git rev-parse --git-common-dir)" && pwd)
STATE=$COMMON/merge-gated
CHECK=$(dirname "$(dirname "$COMMON")")/wt-merge-check
note_get() { sed -n "s/^$1=//p" "$STATE.owner" 2> /dev/null | head -1; }
take_lock() { python3 -Ic 'import fcntl; fcntl.flock(9, fcntl.LOCK_EX | fcntl.LOCK_NB)' 2> /dev/null; }
trap 'exit 130' INT
trap 'exit 143' TERM HUP
exec 9>> "$STATE.lock"
if ! take_lock; then
    echo "$branch waits for the merge of $(note_get branch) (pid $(note_get pid), since $(note_get since))" >&2
    until take_lock; do sleep 1; done
fi
trap 'rm -f "$STATE.owner"' EXIT
printf 'branch=%s\npid=%s\nsince=%s\n' "$branch" "$$" "$(date +%H:%M)" > "$STATE.owner"

if [ "$(git rev-parse --verify --quiet "$branch^{commit}")" != "$sha" ]; then
    echo "$branch moved while this waited (it was ${sha:0:10}): NOT merged. Review the new head, then run this again." >&2
    exit 4
fi

# Merge onto the newer of the branch here and origin's, so the push at the end is not refused.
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

advance() { # <commit>: moves the branch here forward to it, with the files when it is checked out
    local try
    for try in 1 2 3 4 5; do  # another git command here may hold index.lock for a moment
        if [ "$(git symbolic-ref --quiet --short HEAD)" = "$here" ]; then
            GIT_REFLOG_ACTION="merge $branch" git merge -q --ff-only "$1" > "$STATE.out" 2>&1 9>&- && return
        else
            git fetch -q . "$1:refs/heads/$here" > "$STATE.out" 2>&1 9>&- && return
        fi
        grep -q 'index\.lock' "$STATE.out" || break
        sleep "$try"
    done
    return 1
}

if git merge-base --is-ancestor "$sha" "$base"; then
    echo "$branch is already in $from; nothing to merge"
    advance "$base" || { echo "but $here could not move up to $from:"; tail -5 "$STATE.out"; }
    exit 0
fi

# The newest drop tag, when origin lacks it, is a cut in progress; its annotation names the commit
# it was cut from (scripts/cut-prerelease.sh). A branch that holds that commit is the cut's base.
# Asked before the checks and again after them: a cut can start in between.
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
stop_for_a_cut

# The worktree the merge is checked in. Its build output stays between runs; edits do not.
if [ ! -e "$CHECK" ]; then
    git worktree prune
    git worktree add -q --detach "$CHECK" "$base" 9>&- || exit 1
fi
if [ "$(cd "$(git -C "$CHECK" rev-parse --git-common-dir)" 2> /dev/null && pwd)" != "$COMMON" ]; then
    echo "$CHECK is not a worktree of this repo; move it away" >&2
    exit 1
fi
rm -f "$(git -C "$CHECK" rev-parse --absolute-git-dir)/index.lock"  # from a killed run: the lock is ours
if ! { git -C "$CHECK" reset -q --hard && git -C "$CHECK" checkout -q --detach "$base" && git -C "$CHECK" clean -fdq; } 9>&-; then
    echo "could not get $CHECK ready: $branch was NOT merged" >&2
    exit 1
fi

# rerere off: it would stage an old resolution, and a conflict would not show as one.
if ! git -C "$CHECK" -c rerere.enabled=false merge --no-ff "$sha" -m "$message" > "$STATE.out" 2>&1 9>&-; then
    conflicts=$(git -C "$CHECK" diff --name-only --diff-filter=U)
    if [ -z "$conflicts" ]; then
        echo "NOT merged: git would not merge $branch into $from:"
        tail -5 "$STATE.out"
        exit 1
    fi
    echo "NOT merged: conflicts merging $branch into $from:"
    sed 's/^/  /' <<< "$conflicts"
    echo "merge $from into $branch in its own worktree, resolve, commit, review that commit, then run this again"
    exit 2
fi
after=$(git -C "$CHECK" rev-parse HEAD)

# SHARE_BUILD: the first build of each new worktree starts from what this one leaves in the build cache (app/build.gradle).
if ! SHARE_BUILD=1 "$CHECK/scripts/contract-tests.sh" --build "${patterns[@]}" 9>&-; then
    log=$CHECK/build/merge-failed-${branch//\//-}.log
    cp "$CHECK/build/contract-tests.log" "$log" 2> /dev/null && echo "log kept: $log"
    echo "NOT merged: the checks failed. To see it, merge $from into $branch in its own worktree"
    exit 1
fi
if ! git merge-base --is-ancestor "refs/heads/$here" "$after"; then
    echo "NOT merged: $here got a commit from elsewhere during the checks. Run this again." >&2
    exit 1
fi
stop_for_a_cut

# Issue numbers the merged commits close the way GitHub reads closing keywords. Commits already on
# another long-lived branch or upstream are left out: they closed their issues where they landed,
# and an issue opened again since stays open. Read before the push, which moves origin/$here.
closed_by_merge() {
    local ref skip=()
    for ref in main dev v2-redesign nix-edition io-vaj-package trmx-edition; do
        [ "$ref" != "$here" ] && git rev-parse -q --verify "origin/$ref" > /dev/null && skip+=("^origin/$ref")
    done
    git log --format=%B "$base..$after" "${skip[@]}" --not --remotes=upstream \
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

trap : INT TERM HUP  # from here to the end the steps belong together; each is short or has a limit
if [ "$push" = 1 ] && [ -z "$held" ]; then
    earlier=$(git log --first-parent --format='  %h %s' "origin/$here..$base" 2> /dev/null)
    timeout -k 5 180 git push origin "$after:refs/heads/$here" 2>&1 9>&- | tail -1
    if [ "${PIPESTATUS[0]}" != 0 ]; then
        echo "NOT merged: the checks passed and the push FAILED. Run this again; it starts from origin's newest."
        exit 1
    fi
    echo "merged $branch into $here at ${after:0:10} and pushed"
    if [ "$here" = "$(git config --get claude.mainBranch)" ] && ! git diff --quiet "$after^1" "$after" -- '*src/main/*' \
        && [ -z "$(git log -1 --format='%(trailers:key=Device-check)' "$after")" ]; then
        echo "no --check was given: the next device pass sees only which files this changed"
    fi
    [ -z "$earlier" ] || printf 'the push also sent what was merged here earlier:\n%s\n' "$earlier"
    if ! advance "$after"; then
        echo "origin has it, but $here in this checkout is behind and could not follow. The next merge tries again;"
        echo "cut no drop from it before that. What stood in the way:"
        tail -5 "$STATE.out"
    fi
    read -r tests url about <<< "$(scripts/unit-tests-status.sh --branch "$here")"
    case "$tests" in
        red) echo "CI's unit tests or lint are RED on $here $about: $url (read it before the next merge)" ;;
        green) echo "CI's unit tests were green on $here $about" ;;
    esac
    [ "$here" != "$(git config --get claude.mainBranch)" ] || scripts/unit-tests-start.sh "$here" 9>&-
    close_issues
else
    if ! advance "$after"; then
        echo "NOT merged: the checks passed, but the checkout here could not move to the merge:"
        tail -5 "$STATE.out"
        exit 1
    fi
    [ "$push" = 1 ] || echo "$after $here $branch" >> "$STATE.held"
    echo "merged $branch into $here at ${after:0:10} (not pushed)"
    [ "$push" = 0 ] || echo "the developer asked to hold$held, and a push would send it too. On their word: git push origin $here"
    [ -z "$fixed" ] || echo "issues left open (a later git push does not close them): $fixed"
fi
