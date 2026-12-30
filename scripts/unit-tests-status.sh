#!/usr/bin/env bash
# The newest result of CI's unit tests and Android lint (.github/workflows/unit_tests.yml) for a commit
# or a branch.
#
#   scripts/unit-tests-status.sh --commit SHA | --branch NAME
#
# Prints one line, "<state> <url> <about>": green, red or running with the run's page, or "none" when no
# run exists or GitHub cannot be asked. <about> is the run's commit and, for a red one, the steps that
# failed: "at f71f9ab58c, 42 commits behind: Run unit tests". For a branch it is the newest run that
# finished, so it can be about a commit well behind the branch's head.
# Always exits 0: the callers (merge-gated.sh, cut-prerelease.sh) decide what a state means.
set -u
REPO_SLUG="PickleHik3/termux-launcher"
[ $# -eq 2 ] || { sed -n '2,10p' "$0"; exit 64; }
case "$1" in
    # GitHub matches a whole commit id only: a short one would read as "no run".
    --commit) filter=(--commit "$(git rev-parse --verify --quiet "$2^{commit}" || echo "$2")") ;;
    --branch) filter=(--branch "$2" --status completed) ;;
    *) sed -n '2,10p' "$0"; exit 64 ;;
esac
command -v gh >/dev/null || { echo none; exit 0; }
# A run that a newer push cancelled says nothing; the newest other run is the answer.
line="$(timeout 20 gh run list --repo "$REPO_SLUG" --workflow unit_tests.yml "${filter[@]}" --limit 10 \
    --json status,conclusion,url,headSha,databaseId \
    --jq 'map(select(.conclusion != "cancelled"))[0] // empty | "\(.status)|\(.conclusion)|\(.url)|\(.headSha)|\(.databaseId)"' 2>/dev/null)"
# A run still going has an empty conclusion: split on a character, so the fields keep their places.
IFS='|' read -r status conclusion url sha id <<<"$line"
about() {
    local behind; printf 'at %s' "${sha:0:10}"
    if [ "$1" = --branch ] && behind=$(git rev-list --count "$sha..$2" 2>/dev/null) && [ "$behind" -gt 0 ]; then printf ', %s commits behind' "$behind"; fi
}
failed_steps() {
    timeout 20 gh run view "$id" --repo "$REPO_SLUG" --json jobs \
        --jq '[.jobs[].steps[] | select(.conclusion == "failure") | .name] | join(", ")
            | ": " + if . == "" then "no step failed, GitHub stopped it; start it again" else . end' 2>/dev/null
}
case "$status|$conclusion" in
    "completed|success") echo "green $url $(about "$@")" ;;
    "|") echo none ;;
    completed\|*) echo "red $url $(about "$@")$(failed_steps)" ;;
    *) echo "running $url $(about "$@")" ;;
esac
