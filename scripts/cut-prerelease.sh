#!/usr/bin/env bash
# Cut a pre-release channel drop on every edition.
#
#   scripts/cut-prerelease.sh [--publish] [--pong-ok] [--installs-ok] [--base <ref>] [--only termux|nix|vaj|trmx] X.Y.Z-pre.N [branch ...]
#   scripts/cut-prerelease.sh --discard X.Y.Z-pre.N
#
# `pre` is the channel's own, persistent branch: features bound for the channel are merged into it
# (pull requests target it); what is ready is cherry-picked onto dev at a stable minor cut.
# A drop brings `pre` level with <base> (default: git config claude.mainBranch, else dev), merges
# each extra branch named on the command line, and adds one `release: vX.Y.Z-pre.N` commit setting
# versionName, tagged vX.Y.Z-pre.N. The Nix, VAJ and Trmx builds come from three disposable branches
# rebuilt per drop in worktrees:
#   pre-nix  = the edition's previous drop tag + merge nix-edition    + merge pre   tag nix-vX.Y.Z-pre.N
#   pre-vaj  = the edition's previous drop tag + merge io-vaj-package + merge pre   tag vaj-vX.Y.Z-pre.N
#   pre-trmx = the edition's previous drop tag + merge trmx-edition   + merge pre   tag trmx-vX.Y.Z-pre.N
# The previous drop's tag already holds pre merged into the edition, so pre merges onto it cleanly;
# onto the edition branch itself it conflicts in every file a promotion cherry-picked. With no
# earlier drop the branch starts from the edition branch. Each keeps its edition's identity
# (applicationId is checked after the merge, and the edition's difference from pre is compared with
# the previous drop's: a change stops --publish until it was read, then --edition-diff-ok); only
# versionName follows pre. A merge conflict stops the script with the
# merge left in place: resolve it in that worktree (identity and versionName to the branch's side,
# as for a release cut), commit, and re-run; merges already done are skipped. The release body is
# project-docs/prerelease-notes.md as it is on pre after the merges.
#
# The unit tests' CI result for <base> (scripts/unit-tests-status.sh) is read first: a red one stops
# the cut unless --suite-red-ok is passed on the developer's word; none or one still running warns.
# Then what pong runs (PONG_DEVICE, default pong, read through `ad`): the base's own commit as a
# shrunk build (staging or release, as scripts/pong-install.sh and dev-install.sh name them
# <versionName>+dev.<sha>), since only R8 shows a hole in the keep rules and pong's day-to-day
# rounds may be debug. Anything else stops --publish unless --pong-ok is passed on the developer's
# word; a dry run warns. Another session's lease on the phone is waited on for up to five minutes
# before a publish (then it stops, naming the holder); a phone that is off or unreachable warns.
# PONG_DEVICE is a name from ad's targets or an address, not an emulator serial. Branches named on
# the command line are not checked: try each on pong, then put the base's staging build back.
# Last, when the drop changes what a first install or an upgrade runs, --publish stops until the two
# install checks were made: a fresh install (on the Trmx edition too, where you also pkg install
# something and run it), and an upgrade over the previous stable with a customised look. Pass
# --installs-ok after them.
#
# Without --publish nothing leaves this machine: the worktrees stay under .claude/worktrees/ for
# inspection and the publish commands are printed. With --publish: compile the editions, push pre
# and the tags, create the GitHub releases as drafts (--prerelease --latest=false), dispatch the APK
# build on each tag, wait for the builds, publish them with the plain tag last, and retire the drop before: its releases become drafts (kept with their APKs and tags, for a bug
# report that names the build), and drafts beyond the newest KEEP_RETIRED drops are deleted, tag
# kept. The public list shows one pre-release per edition. The edition branches themselves are
# never pushed; their tags carry the commits.
#
# --discard drops a cut that was not published: the edition worktrees and branches, the local tags,
# and pre back where the cut found it (recorded in git config when the cut starts, so a commit of
# your own on pre survives). It refuses once a tag is on origin. A cut that exists only
# here also makes scripts/merge-gated.sh stop a merge into the base, so discard one you abandon.
set -euo pipefail

REPO_SLUG="PickleHik3/termux-launcher"
# Retired drops kept as drafts per edition; older drafts are deleted (their tags stay).
KEEP_RETIRED=2
ROOT="$(cd "$(dirname "$0")/.." && pwd)"
WT_DIR="$ROOT/.claude/worktrees"
NOTES="project-docs/prerelease-notes.md"
GRADLE="app/build.gradle"
if command -v gradle-slot >/dev/null; then GRADLE_CMD=(gradle-slot --); else GRADLE_CMD=(./gradlew); fi

die() { echo "cut-prerelease: $*" >&2; exit 1; }

PUBLISH=0
DISCARD=0
SUITE_RED_OK=0
PONG_OK=0
EDITION_DIFF_OK=0
INSTALLS_OK=0
BASE="$(git -C "$ROOT" config --get claude.mainBranch || echo dev)"
ONLY=""
while [ $# -gt 0 ]; do
    case "$1" in
        --publish) PUBLISH=1; shift ;;
        --discard) DISCARD=1; shift ;;
        --suite-red-ok) SUITE_RED_OK=1; shift ;;
        --pong-ok) PONG_OK=1; shift ;;
        --edition-diff-ok) EDITION_DIFF_OK=1; shift ;;
        --installs-ok) INSTALLS_OK=1; shift ;;
        --base) [ $# -ge 2 ] || die "--base needs a ref"; BASE="$2"; shift 2 ;;
        --only) [ $# -ge 2 ] || die "--only needs termux, nix, vaj or trmx"; ONLY="$2"; shift 2 ;;
        -h|--help) sed -n '2,/^set -euo/{/^set -euo/!p}' "$0"; exit 0 ;;
        --*) die "unknown option $1" ;;
        *) break ;;
    esac
done
[ $# -ge 1 ] || die "usage: $0 [--publish] [--pong-ok] [--installs-ok] [--base <ref>] [--only termux|nix|vaj|trmx] X.Y.Z-pre.N [branch ...] | --discard X.Y.Z-pre.N"
VERSION="$1"; shift
EXTRA=("$@")

printf '%s' "$VERSION" | grep -qE '^(0|[1-9][0-9]*)\.(0|[1-9][0-9]*)\.(0|[1-9][0-9]*)-pre\.[1-9][0-9]*$' \
    || die "version must be X.Y.Z-pre.N (got '$VERSION')"

# The checks still owed (agent-drivable, then the developer's): shown, not gated, so a drop never
# ships an unseen item unknowingly. Items are the "- " lines of each file.
for CHECKS in project-docs/device-checks.md project-docs/developer-checks.md; do
    [ "$DISCARD" -eq 1 ] && break
    if [ -f "$CHECKS" ] && grep -q '^- ' "$CHECKS"; then
        echo "cut-prerelease: checks still owed ($CHECKS):" >&2
        grep '^- ' "$CHECKS" | cut -c1-120 | sed 's/^/    /' >&2
    fi
done

# The plain tag last: its publish fires the Discord post that links the others.
ALL_EDITIONS=(nix vaj trmx termux)
EDITIONS=("${ALL_EDITIONS[@]}")
git fetch -q origin pre nix-edition io-vaj-package trmx-edition 2>/dev/null && EDITION_REF="origin/" || { echo "cut-prerelease: warning: could not fetch origin; using local branches" >&2; EDITION_REF=""; }
# The editions start from their previous drop's tag, which another machine may have cut. On its own
# line: a tag that differs from origin's fails this fetch, and that must not cost the one above.
git fetch -q --tags origin 2>/dev/null || echo "cut-prerelease: warning: could not fetch origin's tags (one here differs from origin's?); using the tags this clone has" >&2
src_of()    { case "$1" in nix) echo "${EDITION_REF}nix-edition" ;; vaj) echo "${EDITION_REF}io-vaj-package" ;; trmx) echo "${EDITION_REF}trmx-edition" ;; esac; }
branch_of() { case "$1" in termux) echo pre ;; nix) echo pre-nix ;; vaj) echo pre-vaj ;; trmx) echo pre-trmx ;; esac; }
tag_of()    { case "$1" in termux) echo "v$VERSION" ;; nix) echo "nix-v$VERSION" ;; vaj) echo "vaj-v$VERSION" ;; trmx) echo "trmx-v$VERSION" ;; esac; }
appid_of()  { case "$1" in termux) echo com.termux ;; nix) echo com.termux.launcher.nix ;; vaj) echo io.vaj.tl ;; trmx) echo io.trmx.tl ;; esac; }
# An edition's pre-release tags: the prefix of tag_of, then X.Y.Z-pre.N and nothing else.
tag_re_of() { case "$1" in termux) echo '^v[0-9]+\.[0-9]+\.[0-9]+-pre\.[0-9]+$' ;; nix) echo '^nix-v[0-9]+\.[0-9]+\.[0-9]+-pre\.[0-9]+$' ;; vaj) echo '^vaj-v[0-9]+\.[0-9]+\.[0-9]+-pre\.[0-9]+$' ;; trmx) echo '^trmx-v[0-9]+\.[0-9]+\.[0-9]+-pre\.[0-9]+$' ;; esac; }
if [ -n "$ONLY" ]; then
    case "$ONLY" in termux|nix|vaj|trmx) EDITIONS=("$ONLY") ;; *) die "--only takes termux, nix, vaj or trmx" ;; esac
fi

# The edition's newest drop tag below this drop's, or nothing. `sort -V` orders pre.9 before pre.10.
prev_tag_of() { # <edition>
    local cur; cur="$(tag_of "$1")"
    { git tag --list | grep -E "$(tag_re_of "$1")" || true; echo "$cur"; } | sort -V -u | grep -B1 -x -F "$cur" | grep -vx -F "$cur" || true
}
# Where the cut found pre, kept in this repository's git config from the first run of a cut until
# it is published or discarded: --discard returns pre there.
before_key() { echo "cutprerelease.$VERSION.before"; }
# The worktree that has <branch> out, or nothing.
wt_with() { git worktree list --porcelain | awk -v b="branch refs/heads/$1" '/^worktree /{w=substr($0,10)} $0==b{print w}'; }

cd "$ROOT"
if [ "$DISCARD" -eq 1 ]; then
    for e in "${ALL_EDITIONS[@]}"; do
        rc=0; git ls-remote --exit-code --tags origin "refs/tags/$(tag_of "$e")" >/dev/null 2>&1 || rc=$?
        [ "$rc" -ne 0 ] || die "tag $(tag_of "$e") is on origin: that drop is published or being published; nothing was discarded"
        [ "$rc" -eq 2 ] || die "could not ask origin whether $(tag_of "$e") is published; nothing was discarded"
    done
    PRE_WT="$(wt_with pre)"
    [ -z "$PRE_WT" ] || [ -z "$(git -C "$PRE_WT" status --porcelain --untracked-files=no)" ] || die "$PRE_WT has uncommitted changes; nothing was discarded"
    head="$(git rev-parse --verify --quiet refs/heads/pre)" || die "there is no local pre branch; nothing was discarded"
    before="$(git config --get "$(before_key)" || true)"
    if [ -n "$before" ] && [ "$head" != "$before" ]; then
        # Where the cut found pre. Only the cut's own commits may lie beyond it: its merges, the
        # versionName alignment and the release commit. Anything else is someone's work.
        git merge-base --is-ancestor "$before" "$head" || die "pre is at $(git rev-parse --short "$head"), which does not hold $(git rev-parse --short "$before"), where this cut began; nothing was discarded"
        foreign="$(git log --first-parent --format='%h %s' "$before..$head" | grep -vE "^[0-9a-f]+ (Merge .* into pre|chore: align versionName with .* for the merge|release: v$VERSION)$" || true)"
        [ -z "$foreign" ] || die "pre holds commits this cut did not make; nothing was discarded:
$foreign"
        if [ -n "$PRE_WT" ]; then git -C "$PRE_WT" reset -q --hard "$before"; else git branch -q -f pre "$before"; fi
        echo "pre is back at $(git rev-parse --short "$before"), where the cut found it"
    elif [ -z "$before" ] && [ "$head" != "$(git rev-parse origin/pre)" ]; then
        die "pre is at $(git rev-parse --short "$head") and this cut left no record of where it began; if every commit of origin/pre..pre is the cut's, reset pre to origin/pre by hand"
    fi
    git config --unset "$(before_key)" 2>/dev/null || true
    for e in "${ALL_EDITIONS[@]}"; do
        [ "$e" = termux ] && continue
        wt="$(wt_with "$(branch_of "$e")")"
        [ -z "$wt" ] || git worktree remove --force "$wt"
        git branch -q -D "$(branch_of "$e")" 2>/dev/null || true
    done
    for e in "${ALL_EDITIONS[@]}"; do git tag -d "$(tag_of "$e")" >/dev/null 2>&1 && echo "deleted the local tag $(tag_of "$e")" || true; done
    echo "discarded v$VERSION"
    exit 0
fi
git rev-parse --verify --quiet "$BASE^{commit}" >/dev/null || die "base ref '$BASE' does not exist"
# The editions come from origin: work on one that was never pushed would be left out without a word.
for e in "${EDITIONS[@]}"; do
    [ "$e" != termux ] && [ -n "$EDITION_REF" ] || continue
    b="$(src_of "$e")"; b="${b#"$EDITION_REF"}"
    git rev-parse --verify --quiet "refs/heads/$b" >/dev/null || continue
    n="$(git rev-list --count "origin/$b..refs/heads/$b")"
    [ "$n" -eq 0 ] || die "$b has $n commits here that origin/$b lacks, and the drop is cut from origin's; push it first"
done
# The unit tests and lint CI ran on the base: a known red stops the cut, an unknown one is said.
read -r SUITE SUITE_URL SUITE_ABOUT <<<"$("$ROOT/scripts/unit-tests-status.sh" --commit "$(git rev-parse "$BASE^{commit}")")"
case "$SUITE" in
    green) echo "unit tests: green on $BASE ($(git rev-parse --short "$BASE"))" ;;
    red)
        [ "$SUITE_RED_OK" -eq 1 ] || die "CI is red (unit tests or lint) on $BASE ($(git rev-parse --short "$BASE"); $SUITE_ABOUT): $SUITE_URL. Fix them first; --suite-red-ok cuts anyway, on the developer's word"
        echo "cut-prerelease: warning: CI is red (unit tests or lint) on $BASE ($SUITE_URL); cutting anyway (--suite-red-ok)" >&2 ;;
    running) echo "cut-prerelease: warning: unit tests are still running on $BASE ($SUITE_URL); wait for them before --publish" >&2 ;;
    *) echo "cut-prerelease: warning: no unit-test result for $BASE at $(git rev-parse --short "$BASE") (CI runs nightly and after some merges, so a newer base has none; or not pushed); start one with gh workflow run unit_tests.yml --repo PickleHik3/termux-launcher --ref v2-redesign, or run scripts/full-suite.sh and gradle-slot :app:lintDebug, before --publish" >&2 ;;
esac
# What pong runs: the base's commit as a shrunk build, or --publish stops.
PONG_DEVICE="${PONG_DEVICE:-pong}"
AD="${AD:-$HOME/.claude/skills/android-control/ad}"
# ad keeps a device's lease under its name with anything but [A-Za-z0-9._-] made "_".
PONG_KEY="${PONG_DEVICE//[^A-Za-z0-9._-]/_}"
# Who holds the phone's lease now ("<key> is leased by <owner> for ...", " (you)" at the end when
# it is this session's), or nothing.
pong_lease_line() { "$AD" lease status 2>/dev/null | awk -v k="$PONG_KEY is leased by " 'index($0, k) == 1' || true; }
# Sets PONG_V to the launcher's versionName on the phone, or PONG_HELD when another session holds
# its lease; fails when neither was found (the phone is off or unreachable). ad's acquire never
# touches the phone, so a refusal means another session holds it: a publish that it would stop
# waits up to five minutes for it, a dry run or --pong-ok does not. A lease this session holds is
# read under as it is, never acquired again (that would cut its time and purpose) nor released.
PONG_V=""
PONG_HELD=""
pong_version() {
    local line acquired=0 purpose="cut-prerelease: read the launcher's version"
    [ -x "$AD" ] || return 1
    line="$(pong_lease_line)"
    case "$line" in
        *" (you)") ;;
        *)
            if ! "$AD" -s "$PONG_DEVICE" lease acquire "$purpose" >/dev/null 2>&1; then
                PONG_HELD="$(pong_lease_line)"
                PONG_HELD="${PONG_HELD:-$PONG_KEY is leased by another session}"
                [ "$PUBLISH" -eq 1 ] && [ "$PONG_OK" -eq 0 ] || return 1
                echo "cut-prerelease: $PONG_HELD; waiting up to 5 min for it" >&2
                if ! timeout 300 "$AD" -s "$PONG_DEVICE" lease acquire --wait "$purpose" >/dev/null 2>&1; then
                    line="$(pong_lease_line)"
                    PONG_HELD="${line:-$PONG_HELD}"
                    return 1
                fi
                PONG_HELD=""
            fi
            acquired=1 ;;
    esac
    PONG_V="$(timeout 90 "$AD" -s "$PONG_DEVICE" shell "dumpsys package com.termux" 2>/dev/null \
        | sed -n 's/^ *versionName=//p' | head -1 | tr -d '\r')" || true
    [ "$acquired" -eq 0 ] || "$AD" -s "$PONG_DEVICE" lease release >/dev/null 2>&1 || true
    [ -n "$PONG_V" ]
}
PONG_PROBLEM=""
PONG_FIX="install a staging build of $BASE (scripts/pong-install.sh) and use it first"
if pong_version; then
    pong_meta="${PONG_V#*+dev.}"
    pong_sha="${pong_meta%%.*}"
    pong_kind="${pong_meta#"$pong_sha"}"
    if [ "$pong_meta" = "$PONG_V" ]; then
        PONG_PROBLEM="$PONG_DEVICE runs $PONG_V, which names no commit"
    elif [ -n "$pong_kind" ]; then
        PONG_PROBLEM="$PONG_DEVICE runs $PONG_V, a ${pong_kind#.} build, not staging or release"
    elif [ "$(git rev-parse --verify --quiet "$pong_sha^{commit}" || true)" != "$(git rev-parse "$BASE^{commit}")" ]; then
        PONG_PROBLEM="$PONG_DEVICE runs $PONG_V, not $BASE ($(git rev-parse --short "$BASE"))"
    else
        echo "$PONG_DEVICE: runs $BASE as a shrunk build ($PONG_V)"
    fi
elif [ -n "$PONG_HELD" ]; then
    PONG_PROBLEM="what $PONG_DEVICE runs could not be read: $PONG_HELD"
    PONG_FIX="run the cut again once that session lets go of it"
else
    echo "cut-prerelease: warning: could not read what $PONG_DEVICE runs; put a staging build of $BASE on it (scripts/pong-install.sh) before --publish" >&2
fi
if [ -n "$PONG_PROBLEM" ]; then
    if [ "$PUBLISH" -eq 1 ] && [ "$PONG_OK" -eq 0 ]; then
        die "$PONG_PROBLEM; $PONG_FIX, or pass --pong-ok on the developer's word"
    elif [ "$PONG_OK" -eq 1 ]; then
        echo "cut-prerelease: warning: $PONG_PROBLEM; going on (--pong-ok)" >&2
    else
        echo "cut-prerelease: warning: $PONG_PROBLEM; before --publish, $PONG_FIX" >&2
    fi
fi
git rev-parse --verify --quiet "refs/heads/pre" >/dev/null || die "branch pre does not exist locally; git branch pre origin/pre"
for b in "${EXTRA[@]}"; do
    git rev-parse --verify --quiet "$b^{commit}" >/dev/null || die "branch '$b' does not exist"
done
# The two install checks are owed only when something they run changed since the drop before.
prev_drop="$(prev_tag_of termux)"
INSTALLS=""
[ -z "$prev_drop" ] || INSTALLS="$(for b in "$BASE" "${EXTRA[@]}"; do git diff --name-only "$prev_drop...$b" -- \
    app/src/main/java/com/termux/app/upgrade app/src/main/java/com/termux/app/TermuxInstaller.java \
    app/src/main/java/com/termux/app/setup app/src/main/java/com/termux/app/install \
    'app/src/main/java/com/termux/app/Bootstrap*.java' '*/src/main/*Migration.java' \
    '*/src/main/*Upgrade.java' '*/src/main/*/AppearanceReset.java'; done | sort -u)"
# The Trmx edition rewrites what a first install downloads, with code of its own.
if [[ " ${EDITIONS[*]} " == *" trmx "* ]]; then
    prev_trmx="$(prev_tag_of trmx)"
    if [ -z "$prev_trmx" ]; then trmx_installs="the Trmx edition, whose first drop this is"; else
        trmx_installs="$(git diff --name-only "$prev_trmx" "$(src_of trmx)" -- repath app/src/main/assets/repath \
            app/src/main/java/com/termux/app/RepathTool.java app/src/main/java/com/termux/app/TermuxInstaller.java)"
    fi
    INSTALLS="$(printf '%s\n%s\n' "$INSTALLS" "$trmx_installs" | sed '/^$/d' | sort -u)"
fi
if [ -n "$INSTALLS" ] && [ "$INSTALLS_OK" -eq 0 ]; then
    INSTALLS_SAY="since $prev_drop this drop changes what a first install or an upgrade runs:
$(sed 's/^/    /' <<<"$INSTALLS")
Make the two install checks on an emulator: a fresh install (on the Trmx edition too, where you also
pkg install something and run it), and an upgrade over the previous stable with a customised look"
    [ "$PUBLISH" -eq 0 ] || die "$INSTALLS_SAY, then publish with --installs-ok"
    echo "cut-prerelease: warning: $INSTALLS_SAY before --publish" >&2
fi
# A tag on origin means N was used; a local one is a dry run's or an interrupted run's, and is
# accepted below only where it already points at the commit this run would tag.
for e in "${EDITIONS[@]}"; do
    git ls-remote --exit-code --tags origin "refs/tags/$(tag_of "$e")" >/dev/null 2>&1 && die "tag $(tag_of "$e") already exists on origin; N is never reused"
done
if [ -n "$(git status --porcelain -- "$GRADLE" "$NOTES")" ]; then
    echo "cut-prerelease: warning: uncommitted changes to $GRADLE or $NOTES in this checkout are not part of the drop (it builds from '$BASE')." >&2
fi

version_in() { grep -m1 -E '^\s+versionName "' "$1/$GRADLE" | sed -r 's/.*"([^"]+)".*/\1/'; }
# Sets the bare versionName line; commits with <message> when that changed anything.
set_version() { # <dir> <version> <message>
    local line_re='^(\s+versionName )"[^"]+"$'
    [ "$(grep -cE "$line_re" "$1/$GRADLE")" = "1" ] || die "expected exactly one bare versionName line in $1/$GRADLE"
    [ "$(version_in "$1")" = "$2" ] && return 0
    sed -i -E "s/$line_re/\1\"$2\"/" "$1/$GRADLE"
    grep -qE "^\s+versionName \"$2\"$" "$1/$GRADLE" || die "failed to set versionName in $1/$GRADLE"
    git -C "$1" commit -q -am "$3"
}
# Tags the worktree's HEAD; an existing local tag is fine only when it already sits there. <note>
# becomes the annotation's body: the plain tag's names the base, which scripts/merge-gated.sh reads
# to hold merges into it until the drop is published or discarded.
tag_head() { # <dir> <tag> [<note>]
    if git rev-parse --verify --quiet "refs/tags/$2" >/dev/null; then
        [ "$(git rev-parse "refs/tags/$2^{commit}")" = "$(git -C "$1" rev-parse HEAD)" ] \
            || die "local tag $2 points elsewhere than $1's HEAD; a stale dry run? git tag -d $2 and re-run"
        return 0
    fi
    git -C "$1" tag -a "$2" -m "$2" ${3:+-m "$3"}
}
version_of_ref() { git show "$1:$GRADLE" | grep -m1 -E '^\s+versionName "' | sed -r 's/.*"([^"]+)".*/\1/'; }
# Merges <ref> into the worktree's branch unless it is already in. The branch's versionName is
# first set to <ref>'s, so that one line (which every release: commit rewrites) never conflicts;
# a real conflict stops the script with the merge left in place.
merge_into() { # <dir> <ref> <what>
    if git -C "$1" merge-base --is-ancestor "$2" HEAD; then return 0; fi
    set_version "$1" "$(version_of_ref "$2")" "chore: align versionName with $3 for the merge"
    if ! git -C "$1" merge --no-ff --no-edit "$2" >/dev/null; then
        echo "cut-prerelease: merging $3 into $(git -C "$1" rev-parse --abbrev-ref HEAD) conflicts in:" >&2
        git -C "$1" diff --name-only --diff-filter=U >&2
        die "resolve it in $1 (identity and versionName to the branch's side), commit, and re-run; the merge is left in place"
    fi
}
# A worktree on an existing branch, or a fresh one reset to <start>; refuses to drop uncommitted work.
worktree_on() { # <dir> <branch> [<start>]
    if [ -e "$1" ]; then
        [ -z "$(git -C "$1" status --porcelain 2>/dev/null)" ] \
            || die "$1 has uncommitted changes (a conflict being resolved?); finish there and re-run, or remove it: git worktree remove --force '$1'"
        if [ "$(git -C "$1" rev-parse --abbrev-ref HEAD)" = "$2" ]; then return 0; fi
        git worktree remove --force "$1"
    fi
    git worktree prune
    if [ $# -ge 3 ]; then git worktree add -B "$2" "$1" "$3" >/dev/null; else git worktree add "$1" "$2" >/dev/null; fi
}

# --- pre: the persistent channel branch, brought level with base plus the named branches ---------
# The worktree that already has pre out (often the main checkout) is used as it is: git keeps a
# branch in one worktree, and switching a shared checkout away moves other sessions' commits. Its
# untracked files are its own business; only tracked changes would leak into the drop.
PRE_WT="$(wt_with pre)"
if [ -n "$PRE_WT" ]; then
    [ -z "$(git -C "$PRE_WT" status --porcelain --untracked-files=no)" ] \
        || die "$PRE_WT has pre out with uncommitted changes; commit or stash them there and re-run"
else
    PRE_WT="$WT_DIR/pre"
    worktree_on "$PRE_WT" pre
fi
if [ -n "$EDITION_REF" ] && ! git -C "$PRE_WT" merge -q --ff-only origin/pre 2>/dev/null; then
    die "local pre and origin/pre have diverged; reconcile them first"
fi
git config --get "$(before_key)" >/dev/null || git config "$(before_key)" "$(git -C "$PRE_WT" rev-parse HEAD)"
merge_into "$PRE_WT" "$BASE" "$BASE"
for b in "${EXTRA[@]}"; do merge_into "$PRE_WT" "$b" "branch '$b'"; done
[ -f "$PRE_WT/$NOTES" ] || die "$NOTES is missing from pre"
if ! grep -qE '^- ' "$PRE_WT/$NOTES" || grep -qE '^- Nothing yet' "$PRE_WT/$NOTES"; then
    die "$NOTES still has its placeholder lines; write the drop's notes first"
fi
# The Highlights list is the Discord post: present, at most five lines, and this drop's own.
prev_notes="$(mktemp)"
[ -z "$prev_drop" ] || git show "$prev_drop:$NOTES" > "$prev_notes" 2>/dev/null || true
# A drop cut before the list lived in the notes got it on its release page afterwards (pre.12).
if [ -n "$prev_drop" ] && ! grep -q '^## Highlights' "$prev_notes"; then
    gh release view "$prev_drop" --repo "$REPO_SLUG" --json body -q .body > "$prev_notes" 2>/dev/null || true
fi
highlights_problem=$(python3 - "$PRE_WT/$NOTES" "$prev_notes" "$prev_drop" <<'PY'
import re, sys
def highlights(path):
    md = re.sub(r"<!--.*?-->", "", open(path).read(), flags=re.S)
    found = re.search(r"^##\s+Highlights\s*\n(.*?)(?=^#{1,2}\s|\Z)", md, flags=re.S | re.M)
    return [l.strip() for l in (found.group(1) if found else "").splitlines() if l.startswith("- ")]
lines = highlights(sys.argv[1])
features = [l for l in lines if l != "- Performance and bug fixes"]
if not lines:
    print("has no ## Highlights list (the Discord post); write one")
elif len(features) > 5:
    print(f"lists {len(features)} highlights; keep at most five, then 'Performance and bug fixes'")
elif features and features == [l for l in highlights(sys.argv[2]) if l != "- Performance and bug fixes"]:
    print(f"has the same Highlights as {sys.argv[3]}; write this drop's")
PY
)
rm -f "$prev_notes"
[ -z "$highlights_problem" ] || die "$NOTES $highlights_problem"
if [[ " ${EDITIONS[*]} " == *" termux "* ]]; then
    set_version "$PRE_WT" "$VERSION" "release: v$VERSION"
    tag_head "$PRE_WT" "v$VERSION" "base: $BASE $(git rev-parse "$BASE^{commit}")"
    echo "pre = $(git -C "$PRE_WT" rev-parse --short HEAD) (base $BASE at $(git rev-parse --short "$BASE")), tag v$VERSION"
fi
PRE_HEAD="$(git -C "$PRE_WT" rev-parse HEAD)"
# Where an edition's tag is cut from: pre's own worktree, or its disposable branch's.
wt_of() { [ "$1" = termux ] && echo "$PRE_WT" || echo "$WT_DIR/$(branch_of "$1")"; }

# --- the edition builds: disposable branches, each its edition plus pre ---------------------------
for e in "${EDITIONS[@]}"; do
    [ "$e" = termux ] && continue
    wt="$WT_DIR/$(branch_of "$e")"
    prev="$(prev_tag_of "$e")"
    worktree_on "$wt" "$(branch_of "$e")" "${prev:-$(src_of "$e")}"
    # What the edition branch gained since the previous drop; nothing to do when that is nothing.
    [ -z "$prev" ] || merge_into "$wt" "$(src_of "$e")" "$(src_of "$e")"
    merge_into "$wt" "$PRE_HEAD" "pre"
    got="$(grep -m1 -E '^\s+applicationId\s' "$wt/$GRADLE" | sed -r 's/.*"([^"]+)".*/\1/')"
    [ "$got" = "$(appid_of "$e")" ] || die "$(branch_of "$e") has applicationId '$got', expected '$(appid_of "$e")'; the merge took the wrong identity"
    [ "$(version_in "$wt")" = "$VERSION" ] || die "$(branch_of "$e") has versionName '$(version_in "$wt")', expected '$VERSION'"
    tag_head "$wt" "$(tag_of "$e")"
    echo "$(branch_of "$e") = $(git -C "$wt" rev-parse --short HEAD) from ${prev:-$(src_of "$e")}, tag $(tag_of "$e")"
    # The edition's difference from pre should be the previous drop's: identity only. Any other
    # line is content that reached one side only, and wants a look before publishing.
    plain_prev="v${prev#*-v}"
    if [ -n "$prev" ] && git rev-parse --verify --quiet "refs/tags/$plain_prev" >/dev/null; then
        no_noise() { grep -vE '^(index |@@ )|versionName "' || true; }
        changed="$(diff <(git diff -U0 "$plain_prev" "$prev" | no_noise) <(git diff -U0 "$PRE_HEAD" "$(git -C "$wt" rev-parse HEAD)" | no_noise) | grep -E '^[<>]' || true)"
        if [ -z "$changed" ]; then
            echo "  its difference from pre is the same as $prev's"
        else
            echo "  its difference from pre changed since $prev; check every line is the edition's own:"
            # Reads to the end: a reader that stops early would end the script here (pipefail).
            printf '%s\n' "$changed" | cut -c1-160 | awk 'NR <= 30 {print "    " $0} END {if (NR > 30) print "    and " NR - 30 " more"}'
            [ "$PUBLISH" -ne 1 ] || [ "$EDITION_DIFF_OK" -eq 1 ] \
                || die "nothing was pushed: read those lines, then publish with --edition-diff-ok"
        fi
    elif [ -z "$prev" ]; then
        echo "  its first drop, so there is no earlier difference from pre to compare; read it: git diff $PRE_HEAD $(tag_of "$e")"
        [ "$PUBLISH" -ne 1 ] || [ "$EDITION_DIFF_OK" -eq 1 ] \
            || die "nothing was pushed: read that difference, then publish with --edition-diff-ok"
    fi
done
echo "notes = $PRE_WT/$NOTES (same content on every edition)"

# An edition can merge cleanly and still not compile: its own code may call what the base renamed or
# dropped. A public tag burns N, so each one compiles first. The log of one that fails stays beside
# its worktree. Without the native display, whose build takes minutes and has no Java in it.
compile_editions() {
    local e wt ok=0 pids=()
    for e in "${EDITIONS[@]}"; do
        [ "$e" = termux ] && continue
        wt="$(wt_of "$e")"
        [ -e "$wt/local.properties" ] || [ ! -f "$ROOT/local.properties" ] || cp "$ROOT/local.properties" "$wt/"
        (cd "$wt" && "${GRADLE_CMD[@]}" -q -Pwayland=false :app:compileReleaseJavaWithJavac) > "$wt.compile.log" 2>&1 &
        pids+=("$e:$!")
    done
    for e in "${pids[@]}"; do
        wt="$(wt_of "${e%%:*}")"
        if wait "${e#*:}"; then
            echo "$(branch_of "${e%%:*}") compiles"
            rm -f "$wt.compile.log"
        else
            ok=1
            echo "cut-prerelease: $(branch_of "${e%%:*}") does not compile ($wt.compile.log):" >&2
            grep -m5 -A1 -E 'error:|What went wrong' "$wt.compile.log" >&2 || true
        fi
    done
    return "$ok"
}

if [ "$PUBLISH" -ne 1 ]; then
    echo
    echo "Nothing was pushed. Inspect the worktrees, then publish with:"
    echo "  git -C '$PRE_WT' push origin pre"
    for e in "${EDITIONS[@]}"; do
        wt="$(wt_of "$e")"; t="$(tag_of "$e")"
        echo "  git -C '$wt' push origin '$t'"
        echo "  gh release create '$t' --repo $REPO_SLUG --draft --prerelease --latest=false --title '$t' --notes-file '$PRE_WT/$NOTES'"
        echo "  gh workflow run attach_debug_apks_to_release.yml --repo $REPO_SLUG --ref '$t' -f release_tag='$t'"
    done
    echo "  (wait for the attach runs, then publish nix, vaj, trmx and the plain tag last:"
    echo "   gh release edit <tag> --repo $REPO_SLUG --draft=false --latest=false)"
    echo "or re-run this script with --publish, which also retires the previous drop (drafts, then"
    echo "deletes beyond the newest $KEEP_RETIRED drafts per edition). To discard the drop:"
    echo "  $0 --discard $VERSION"
    exit 0
fi

# The drop before this one, per edition: every other published pre-release becomes a draft, and
# drafts beyond the newest KEEP_RETIRED are deleted. A release that cannot be found is skipped;
# the tag is never touched. Read-only listing first, so a failing gh never half-retires. An
# edition's first drop has none to retire.
retire_previous() { # <edition> <this drop's tag>
    local re; re="$(tag_re_of "$1")"
    gh release list --repo "$REPO_SLUG" --limit 200 --json tagName,isDraft,isPrerelease \
        --jq '.[] | select(.isPrerelease and (.isDraft|not)) | .tagName' \
        | { grep -E "$re" | grep -vx "$2" || true; } | while read -r old; do
            gh release edit "$old" --repo "$REPO_SLUG" --draft >/dev/null && echo "retired $old to a draft"
        done
    gh release list --repo "$REPO_SLUG" --limit 200 --json tagName,isDraft,isPrerelease,createdAt \
        --jq '[.[] | select(.isPrerelease and .isDraft)] | sort_by(.createdAt) | reverse | .[].tagName' \
        | { grep -E "$re" || true; } | tail -n +"$((KEEP_RETIRED + 1))" | while read -r old; do
            gh release delete "$old" --repo "$REPO_SLUG" --yes && echo "deleted draft $old (tag kept)"
        done
}

# Obtainium picks a repo's newest published release by date, whatever its edition, and skips drafts
# (project-docs/active/obtainium-channels-research.md). So every release is created as a draft, its
# APKs are attached while nobody can see it, and only then are they published, the editions
# first and the plain tag last, a few seconds apart: a user without an edition filter gets the
# Termux build, and nobody is offered a release that has no APK yet. The plain tag's publish also
# fires the Discord post. A re-run skips a release that already exists, so no tag gets two drafts.
newest_attach_run() { # <tag> -> id of the newest attach run dispatched on it, or nothing
    gh run list --repo "$REPO_SLUG" --workflow attach_debug_apks_to_release.yml --branch "$1" \
        --event workflow_dispatch --limit 1 --json databaseId --jq '.[0].databaseId // empty'
}
attach_run_after() { # <tag> <id before dispatch> -> the new run's id, waiting for it to appear
    local id
    for _ in $(seq 30); do
        id="$(newest_attach_run "$1")"
        [ -n "$id" ] && [ "$id" != "$2" ] && { echo "$id"; return; }
        sleep 4
    done
    die "no new attach run appeared for $1"
}

echo "compiling the editions before anything is pushed (a few minutes)"
compile_editions || die "nothing was pushed: commit the fix in that worktree, delete that edition's local tag (git tag -d <edition>-v$VERSION) and run this again; the next drop starts from the tag and keeps the fix"
git -C "$PRE_WT" push -q origin pre
declare -A RUN
for e in "${EDITIONS[@]}"; do
    wt="$(wt_of "$e")"; t="$(tag_of "$e")"
    git -C "$wt" push -q origin "$t"
    gh release view "$t" --repo "$REPO_SLUG" >/dev/null 2>&1 \
        || gh release create "$t" --repo "$REPO_SLUG" --draft --prerelease --latest=false --title "$t" --notes-file "$PRE_WT/$NOTES"
    before="$(newest_attach_run "$t")"
    gh workflow run attach_debug_apks_to_release.yml --repo "$REPO_SLUG" --ref "$t" -f "release_tag=$t"
    RUN[$e]="$(attach_run_after "$t" "$before")"
    echo "$t: draft created, attach run ${RUN[$e]}"
done
for e in "${EDITIONS[@]}"; do
    gh run watch "${RUN[$e]}" --repo "$REPO_SLUG" --exit-status >/dev/null \
        || die "the attach run for $(tag_of "$e") failed; the releases are still drafts and the tags are pushed, so this command cannot run again (N is never reused). Fix it, start that tag's run again (gh workflow run attach_debug_apks_to_release.yml --repo $REPO_SLUG --ref <tag> -f release_tag=<tag>), then publish nix, vaj, trmx and the plain tag last (gh release edit <tag> --repo $REPO_SLUG --draft=false --latest=false) and retire the drop before by hand."
done
for e in "${EDITIONS[@]}"; do # termux is last in EDITIONS
    t="$(tag_of "$e")"
    gh release edit "$t" --repo "$REPO_SLUG" --draft=false --latest=false >/dev/null
    echo "published $t"
    sleep 3
done
for e in "${EDITIONS[@]}"; do
    retire_previous "$e" "$(tag_of "$e")"
    if [ "$e" != termux ]; then git worktree remove "$(wt_of "$e")"; git branch -q -D "$(branch_of "$e")"; fi
done
git config --unset "$(before_key)" 2>/dev/null || true
echo "published"
