#!/usr/bin/env bash
# Starts CI's unit tests and Android lint (.github/workflows/unit_tests.yml) on a branch, unless a run
# is going there or began in the last few hours.
#
#   scripts/unit-tests-start.sh BRANCH
#
# scripts/merge-gated.sh calls it after a push to the main working branch, so the whole suite runs on
# what was merged, on GitHub's machines, and not on each branch on the developer's.
#
# At most one start every SUITE_EVERY_HOURS (default 4): a run takes 20 to 28 minutes, and GitHub turned
# Actions off here once, at about 9 runner hours a day. A run still going is left alone, since a new start
# would cancel it. What is merged after the day's last start is tested by the nightly run.
#
# Prints one line when it started a run or could not, and nothing when none was due. Always exits 0: the
# merge it follows is done.
set -u
[ $# -eq 1 ] || { sed -n '2,5p' "$0"; exit 64; }
BRANCH=$1
REPO_SLUG="PickleHik3/termux-launcher"
EVERY=${SUITE_EVERY_HOURS:-4}
BY_HAND="gh workflow run unit_tests.yml --repo $REPO_SLUG --ref $BRANCH"
command -v gh > /dev/null || exit 0
# The newest run that was not cancelled: its status and its age in minutes. Nothing when there is none.
if ! line=$(timeout 20 gh run list --repo "$REPO_SLUG" --workflow unit_tests.yml --branch "$BRANCH" --limit 10 \
    --json status,conclusion,createdAt \
    --jq 'map(select(.conclusion != "cancelled"))[0] // empty | "\(.status) \((now - (.createdAt | fromdateiso8601)) / 60 | floor)"' 2> /dev/null); then
    echo "could not ask GitHub when CI's unit tests last ran on $BRANCH, so none were started"
    exit 0
fi
read -r status age <<< "$line"
if [ -n "$line" ]; then
    [ "$status" = completed ] || exit 0
    [ "$age" -ge $((EVERY * 60)) ] || exit 0
fi
if timeout 20 gh workflow run unit_tests.yml --repo "$REPO_SLUG" --ref "$BRANCH" > /dev/null 2>&1; then
    echo "started CI's unit tests and lint on $BRANCH; a later merge prints the result"
else
    echo "could not start CI's unit tests on $BRANCH; by hand: $BY_HAND"
fi
exit 0
