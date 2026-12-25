#!/usr/bin/env bash
# The newest result of CI's unit tests and Android lint (.github/workflows/unit_tests.yml) for a commit
# or a branch.
#
#   scripts/unit-tests-status.sh --commit SHA | --branch NAME
#
# Prints one line, "<state> <url>": green, red or running with the run's page, or "none" when no
# run exists or GitHub cannot be asked. For a branch it is the newest run that finished, so a red
# line is about a commit that may be behind the branch's head: the run's page names it.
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
    --json status,conclusion,url \
    --jq 'map(select(.conclusion != "cancelled"))[0] // empty | "\(.status)|\(.conclusion)|\(.url)"' 2>/dev/null)"
# A run still going has an empty conclusion: split on a character, so the fields keep their places.
IFS='|' read -r status conclusion url <<<"$line"
case "$status|$conclusion" in
    "completed|success") echo "green $url" ;;
    "|") echo none ;;
    completed\|*) echo "red $url" ;;
    *) echo "running $url" ;;
esac
