#!/usr/bin/env bash
# Cut a pre-release channel drop on every edition.
#
#   scripts/cut-prerelease.sh [--prepare | --publish] [options] X.Y.Z-pre.N [branch ...]
#   scripts/cut-prerelease.sh --discard X.Y.Z-pre.N
#
#   (neither)     a trial: cut it here, run lint, and say everything that stands in the way of publishing.
#                 Nothing leaves this machine. What the drop is cut from is settled here: what is merged into
#                 the base later is not in it, unless you --discard it and cut again
#   --prepare     then all that takes time, side by side and unseen: the APKs as draft releases, the base's
#                 unit tests, the release phone. Nothing is tagged or published
#   --publish     the tags and the releases, a minute after a --prepare. Without one it does all of that first,
#                 and the phone's pictures are only seen once the drop is out
#   --discard     drop a cut that was not published, its drafts included
#
# Run the same command again after anything stopped it: what was done for these commits is not done twice.
#
#   --base REF               what the drop is cut from (default: git config claude.mainBranch, else dev)
#   --installs-ok CODE       the install checks were made        } the cut prints the code beside what it is
#   --edition-diff-ok CODE   the editions' changes were read     } about, and a later change makes a new one
#   --suite-red-ok           publish on red unit tests or lint   } on the developer's word only
#   --phone-ok               publish without the release phone   }
#   --test-key-ok            this drop once more without the release key, on the developer's word only
#   --key-ok CODE            the checks on the first drop with the release key were made (for --publish)
#   --only termux|nix|vaj|trmx
#
# `pre` is the channel's own, persistent branch: features bound for the channel are merged into it
# (pull requests target it); what is ready is cherry-picked onto dev at a stable minor cut.
# A drop brings `pre` level with <base>, merges each extra branch named on the command line, and adds
# one `release: vX.Y.Z-pre.N` commit setting versionName, tagged vX.Y.Z-pre.N. The Nix, VAJ and Trmx
# builds come from three disposable branches rebuilt per drop in worktrees:
#   pre-nix  = the edition's previous drop tag + merge nix-edition    + merge pre   tag nix-vX.Y.Z-pre.N
#   pre-vaj  = the edition's previous drop tag + merge io-vaj-package + merge pre   tag vaj-vX.Y.Z-pre.N
#   pre-trmx = the edition's previous drop tag + merge trmx-edition   + merge pre   tag trmx-vX.Y.Z-pre.N
# The previous drop's tag already holds pre merged into the edition, so pre merges onto it cleanly;
# onto the edition branch itself it conflicts in every file a promotion cherry-picked. With no
# earlier drop the branch starts from the edition branch. Each keeps its edition's identity
# (applicationId is checked after the merge); only versionName follows pre. Conflicts in README.md go to
# the edition's side and in .github to pre's, since no APK is made from the first and GitHub builds a drop
# with the base's workflow. Any other conflict is left in its worktree: resolve it there (identity and
# versionName to the branch's side), commit, and run again; merges already done are skipped. The release
# body is project-docs/prerelease-notes.md as it is on pre after the merges.
#
# What can stop a drop:
#   the key    a Termux or Trmx drop whose base has no app/release-lineage.bin is not cut at all: the developer
#              is to make the switch to the release key first (ADR 0088), or to say --test-key-ok for this one.
#              The first drop after the switch has checks of its own between --prepare, which has GitHub build and
#              sign its APKs, and --publish. Then --key-ok CODE.
#   lint       `gradle-slot lintDebug` on the cut, at once, unless CI's run on the base is green
#              already. CI finds the same errors 20 minutes later.
#   tests      CI's unit tests on the base commit. --prepare starts a run when there is none.
#   editions   an edition's difference from pre should be the previous drop's: identity only. Any other
#              line is content that reached one side only. Read them, then --edition-diff-ok CODE.
#              Documentation and .github don't count.
#   installs   when what a first install or an upgrade runs changed since the drop before: a fresh install (on
#              the Trmx edition too, where you also pkg install something and run it), and an upgrade over the
#              previous stable with a customised look. Then --installs-ok CODE.
#   phone      the release phone (RELEASE_PHONE, default htc) takes the drop as a staging build, since only R8
#              shows a hole in the keep rules, and goes through `app-driver.sh smoke` on it. Look at its pictures
#              before --publish.
#              Another session's lease on the phone is waited for, up to half an hour.
#   APKs       .github/workflows/attach_debug_apks_to_release.yml builds the four editions in one run.
# Pong is the developer's phone and holds up nothing. When a drop changes gestures or motion, offer them the
# staging build first (in the pre worktree: NO_BUILD=1 scripts/pong-install.sh): a swipe of theirs has found
# what no check here looks for.
#
# Every release starts as a draft on a commit of the branch cut/<tag>, so a build that fails costs no version
# number: the tags are pushed when all of it passed, and a number whose tag is out is never used again.
# Obtainium takes a repo's newest published release by date, whatever its edition, and skips drafts
# (project-docs/active/obtainium-channels-research.md), so the plain tag is published last, a few seconds
# after the others: a user without an edition filter gets the Termux build. That publish also fires the
# Discord post. Then the drop before is retired: its releases become drafts (kept with their APKs and tags,
# for a bug report that names the build), and drafts beyond the newest KEEP_RETIRED drops are deleted, tag
# kept. The public list shows one pre-release per edition. With immutable releases on in the repo's settings
# GitHub refuses to make a published one a draft: those stay public instead, as many, and the public list
# shows them. The edition branches themselves are never pushed; their tags carry the commits.
#
# --discard removes the edition worktrees and branches, the local tags, the drafts and their cut/ branches,
# and puts pre back where the cut found it (recorded in git config when the cut starts, so a commit of
# your own on pre survives). It refuses once a tag is on origin. A cut that exists only
# here also makes scripts/merge-gated.sh stop a merge into the base, so discard one you abandon.
set -euo pipefail

REPO_SLUG="PickleHik3/termux-launcher"
# Retired drops kept per edition, as drafts or, once immutable, public; older ones are deleted (their tags stay).
KEEP_RETIRED=2
ROOT="$(cd "$(dirname "$0")/.." && pwd)"
WT_DIR="$ROOT/.claude/worktrees"
NOTES="project-docs/prerelease-notes.md"
GRADLE="app/build.gradle"
BUILDS="attach_debug_apks_to_release.yml"
PHONE="${RELEASE_PHONE:-htc}"
AD="${AD:-$HOME/.claude/skills/android-control/ad}"
POLL="${CUT_POLL_SECONDS:-20}"
if command -v gradle-slot >/dev/null; then GRADLE_CMD=(gradle-slot --); else GRADLE_CMD=(./gradlew); fi
mkdir -p "$WT_DIR"

say() { echo "cut-prerelease: $*" >&2; }
die() { say "$*"; exit 1; }
[[ "$POLL" =~ ^[0-9]+$ ]] || die "CUT_POLL_SECONDS is whole seconds, not '$POLL'"
usage() { sed -n '2,/^#   --only/{s/^# \{0,1\}//;p}' "$0"; exit "$1"; }

MODE=trial
SUITE_RED_OK=0
PHONE_OK=0
TEST_KEY_OK=""
KEY_OK=""
EDITION_DIFF_OK=""
INSTALLS_OK=""
BASE="$(git -C "$ROOT" config --get claude.mainBranch || echo dev)"
ONLY=""
while [ $# -gt 0 ]; do
    case "$1" in
        --prepare|--publish|--discard) MODE="${1#--}"; shift ;;
        --suite-red-ok) SUITE_RED_OK=1; shift ;;
        --phone-ok) PHONE_OK=1; shift ;;
        --test-key-ok) TEST_KEY_OK=1; shift ;;
        --edition-diff-ok|--installs-ok|--key-ok|--base|--only)
            [ $# -ge 2 ] || die "$1 needs a value"
            case "$1" in
                --edition-diff-ok) EDITION_DIFF_OK="$2" ;; --installs-ok) INSTALLS_OK="$2" ;; --key-ok) KEY_OK="$2" ;;
                --base) BASE="$2" ;; --only) ONLY="$2" ;;
            esac
            shift 2 ;;
        -h|--help) sed -n '2,/^set -euo/{/^set -euo/!{s/^# \{0,1\}//;p}}' "$0"; exit 0 ;;
        --*) die "unknown option $1" ;;
        *) break ;;
    esac
done
[ $# -ge 1 ] || usage 1 >&2
VERSION="$1"; shift
EXTRA=("$@")

grep -qE '^(0|[1-9][0-9]*)\.(0|[1-9][0-9]*)\.(0|[1-9][0-9]*)-pre\.[1-9][0-9]*$' <<<"$VERSION" \
    || die "version must be X.Y.Z-pre.N (got '$VERSION')"

# The plain tag last: its publish fires the Discord post that links the others.
ALL_EDITIONS=(nix vaj trmx termux)
EDITIONS=("${ALL_EDITIONS[@]}")
cd "$ROOT"
git fetch -q origin pre nix-edition io-vaj-package trmx-edition 2>/dev/null && EDITION_REF="origin/" || { say "warning: could not fetch origin; using local branches"; EDITION_REF=""; }
# The editions start from their previous drop's tag, which another machine may have cut. On its own
# line: a tag that differs from origin's fails this fetch, and that must not cost the one above.
git fetch -q --tags origin 2>/dev/null || say "warning: could not fetch origin's tags (one here differs from origin's?); using the tags this clone has"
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
# What this cut remembers in this repository's git config until it is published or discarded: where it found
# pre (--discard returns pre there), and which steps passed for which commit of pre.
KEEP="cutprerelease.$VERSION"
PRE_HEAD=""
commit_of() { git rev-parse --verify --quiet "refs/tags/$(tag_of "$1")^{commit}"; }
mark() { git config "$KEEP.$1" "$PRE_HEAD"; }
marked() { [ "$(git config --get "$KEEP.$1" || true)" = "$PRE_HEAD" ]; }
# The worktree that has <branch> out, or nothing.
wt_with() { git worktree list --porcelain | awk -v b="branch refs/heads/$1" '/^worktree /{w=substr($0,10)} $0==b{print w}'; }
# "draft", "published" or "none"; a GitHub that does not answer is none of them.
release_state() { # <tag>
    local out
    if out="$(gh release view "$1" --repo "$REPO_SLUG" --json isDraft --jq 'if .isDraft then "draft" else "published" end' 2>&1)"; then echo "$out"
    elif [[ "$out" == *"release not found"* ]]; then echo none
    else die "could not ask GitHub about the release $1: $out"; fi
}
# The branches the candidates were pushed to, those that are on origin.
candidates_on_origin() {
    local e refs=()
    for e in "${ALL_EDITIONS[@]}"; do refs+=("refs/heads/cut/$(tag_of "$e")"); done
    git ls-remote --heads origin "${refs[@]}" | cut -f2
}
drop_candidates() {
    local refs; mapfile -t refs < <(candidates_on_origin)
    [ ${#refs[@]} -eq 0 ] || git push -q origin --delete "${refs[@]}"
}

if [ "$MODE" = discard ]; then
    for e in "${ALL_EDITIONS[@]}"; do
        rc=0; git ls-remote --exit-code --tags origin "refs/tags/$(tag_of "$e")" >/dev/null 2>&1 || rc=$?
        [ "$rc" -ne 0 ] || die "tag $(tag_of "$e") is on origin: that drop is published or being published; nothing was discarded"
        [ "$rc" -eq 2 ] || die "could not ask origin whether $(tag_of "$e") is published; nothing was discarded"
    done
    PRE_WT="$(wt_with pre)"
    [ -z "$PRE_WT" ] || [ -z "$(git -C "$PRE_WT" status --porcelain --untracked-files=no)" ] || die "$PRE_WT has uncommitted changes; nothing was discarded"
    head="$(git rev-parse --verify --quiet refs/heads/pre)" || die "there is no local pre branch; nothing was discarded"
    before="$(git config --get "$KEEP.before" || true)"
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
    if [ -n "$(candidates_on_origin)" ]; then # it was prepared
        gh run list --repo "$REPO_SLUG" --workflow "$BUILDS" --limit 20 --json databaseId,displayTitle,status \
            --jq ".[] | select((.displayTitle | startswith(\"APKs $VERSION (\")) and .status != \"completed\") | .databaseId" \
            | while read -r run; do gh run cancel "$run" --repo "$REPO_SLUG" >/dev/null || true; done
        for e in "${ALL_EDITIONS[@]}"; do
            state="$(release_state "$(tag_of "$e")")"
            [ "$state" != draft ] || { gh release delete "$(tag_of "$e")" --repo "$REPO_SLUG" --yes >/dev/null; echo "deleted the draft $(tag_of "$e")"; }
        done
        drop_candidates
    fi
    git config --remove-section "$KEEP" 2>/dev/null || true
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
# --- out ----------------------------------------------------------------------------------------------
# The drop before this one, per edition: every other published pre-release becomes a draft, unless it is
# immutable, and those beyond the newest KEEP_RETIRED are deleted. A release that cannot be found is skipped;
# the tag is never touched. Read-only listing first, so a failing gh never half-retires. An
# edition's first drop has none to retire.
retire_previous() { # <edition> <this drop's tag>
    local re; re="$(tag_re_of "$1")"
    gh release list --repo "$REPO_SLUG" --limit 200 --json tagName,isDraft,isPrerelease,isImmutable \
        --jq '.[] | select(.isPrerelease and (.isDraft or .isImmutable | not)) | .tagName' \
        | { grep -E "$re" | grep -vx "$2" || true; } | while read -r old; do
            gh release edit "$old" --repo "$REPO_SLUG" --draft >/dev/null && echo "retired $old to a draft"
        done
    gh release list --repo "$REPO_SLUG" --limit 200 --json tagName,isDraft,isPrerelease,isImmutable,createdAt \
        --jq '[.[] | select(.isPrerelease and (.isDraft or .isImmutable))] | sort_by(.createdAt) | reverse | .[].tagName' \
        | { grep -E "$re" | grep -vx "$2" || true; } | tail -n +"$((KEEP_RETIRED + 1))" | while read -r old; do
            gh release delete "$old" --repo "$REPO_SLUG" --yes && echo "deleted $old (tag kept)"
        done
}
put_out() {
    local e t wt
    for e in "${EDITIONS[@]}"; do # termux is last in EDITIONS
        t="$(tag_of "$e")"
        case "$(release_state "$t")" in
            draft) gh release edit "$t" --repo "$REPO_SLUG" --draft=false --latest=false >/dev/null; echo "published $t"; sleep $((POLL > 3 ? 3 : POLL)) ;;
            published) echo "$t was out already" ;;
            *) die "there is no release $t, though its tag is out; create it by hand from $NOTES at that tag" ;;
        esac
    done
    for e in "${EDITIONS[@]}"; do retire_previous "$e" "$(tag_of "$e")"; done
    drop_candidates
    for e in "${EDITIONS[@]}"; do
        [ "$e" != termux ] || continue
        wt="$(wt_with "$(branch_of "$e")")"
        [ -z "$wt" ] || git worktree remove --force "$wt"
        git branch -q -D "$(branch_of "$e")" 2>/dev/null || true
    done
    git config --remove-section "$KEEP" 2>/dev/null || true
    echo "published after $((SECONDS / 60)) min"
}

# A tag on origin means N was used, but for a cut from here whose tags are out and whose releases are not all
# published yet: that one goes on, whatever has moved since.
TAGS_OUT=0
for e in "${EDITIONS[@]}"; do
    there="$(git ls-remote origin "refs/tags/$(tag_of "$e")" "refs/tags/$(tag_of "$e")^{}" | tail -1 | cut -f1)" || die "could not ask origin for its tags"
    [ -n "$there" ] || continue
    git config --get "$KEEP.before" >/dev/null && [ "$there" = "$(commit_of "$e")" ] || die "tag $(tag_of "$e") already exists on origin; N is never reused"
    TAGS_OUT=1
done
if [ "$TAGS_OUT" -eq 1 ]; then
    [ "$MODE" = publish ] || die "the tags are out already; --publish finishes it"
    read -ra EDITIONS <<<"$(git config --get "$KEEP.editions")" # all that were tagged, whatever --only says now
    put_out
    exit 0
fi

# --- what the drop is cut from ------------------------------------------------------------------------
# Settled by the first run that gets as far as cutting (see "$KEEP.base" below). A later one goes on from that
# commit, so that a merge into the base in the meantime does not undo what was prepared.
CUT_FROM="$(git config --get "$KEEP.base" || true)"
if [ -n "$CUT_FROM" ]; then
    [ "${CUT_FROM% *}" = "$BASE" ] || die "$VERSION was cut from ${CUT_FROM% *}: name that with --base, or --discard $VERSION first"
    BASE_COMMIT="${CUT_FROM##* }"
else
    BASE_COMMIT="$(git rev-parse --verify --quiet "$BASE^{commit}")" || die "base ref '$BASE' does not exist"
fi
# Whether a commit's Termux and Trmx releases are signed with the release key (ADR 0088).
LINEAGE="app/release-lineage.bin"
has_key() { git cat-file -e "$1:$LINEAGE" 2>/dev/null; }
KEY_EDITIONS="$(printf '%s\n' "${EDITIONS[@]}" | grep -xE 'termux|trmx' || true)"
if [ -n "$KEY_EDITIONS" ] && ! has_key "$BASE_COMMIT"; then
    [ -n "$TEST_KEY_OK" ] || die "nothing was cut. STOP and ask the developer to switch to the release key now: without it
this drop goes out signed with the public test key, which anyone can sign with (docs/adr/0088-releases-get-a-key-of-their-own.md).
Show them these steps, and do none of theirs for them. All in one sitting, with no test build put on a phone in between:
from step 3 until step 5, Termux and Trmx releases stop at signing.
  1. They run $ROOT/scripts/make-release-key.sh
     in a terminal of their own. The password goes into no chat.
  2. They copy the key and its password off this computer. If either is lost, nobody gets an update any more.
  3. They give GitHub both, with the commands the script prints: the launcher and the three add-ons.
  4. They decide whether the key stays on this computer; the script says what that means for test builds.
  5. At once, you commit the two files it wrote there, $LINEAGE and SECURITY.md, to $BASE and push:
     the add-ons read it from GitHub. Then the same SECURITY.md to main, whose text GitHub shows.
Then cut again (--discard $VERSION first if it was cut before): the first drop with the key has checks of its own.
Only if the developer says that this one drop goes out with the test key once more: --test-key-ok. At least one
pre-release has to carry the release key before the stable."
    say "warning: this drop is signed with the public test key once more (--test-key-ok)"
fi
BASE_TIP="$BASE"
if [ "$MODE" != trial ]; then
    git fetch -q origin "+refs/heads/$BASE:refs/remotes/origin/$BASE" 2>/dev/null \
        || die "$BASE is no branch on origin, and GitHub builds and tests a drop on its base branch"
    git merge-base --is-ancestor "$BASE_COMMIT" "origin/$BASE" || die "$BASE has commits here that origin/$BASE lacks; push them first"
    BASE_TIP="origin/$BASE"
fi
later="$(git rev-list --count "$BASE_COMMIT..$BASE_TIP")"
[ "$later" -eq 0 ] || say "warning: $BASE has $later newer commits that are not in this drop, which is cut from $(git rev-parse --short "$BASE_COMMIT"); to take them in: --discard $VERSION, then cut again"
# The editions come from origin: work on one that was never pushed would be left out without a word.
for e in "${EDITIONS[@]}"; do
    [ "$e" != termux ] && [ -n "$EDITION_REF" ] && ! commit_of "$e" >/dev/null || continue
    b="$(src_of "$e")"; b="${b#"$EDITION_REF"}"
    git rev-parse --verify --quiet "refs/heads/$b" >/dev/null || continue
    n="$(git rev-list --count "origin/$b..refs/heads/$b")"
    [ "$n" -eq 0 ] || die "$b has $n commits here that origin/$b lacks, and the drop is cut from origin's; push it first"
done
# The unit tests and lint CI ran on the base: "green", "red", "running" or "none", then the run's page.
# "none" is also what comes back when GitHub does not answer, so it is believed the third time.
suite() {
    local n said
    for n in 1 2 3; do
        said="$("$ROOT/scripts/unit-tests-status.sh" --commit "$BASE_COMMIT")"
        [[ "$said" == none* && "$n" -lt 3 ]] || break
        sleep $((POLL > 4 ? 4 : POLL))
    done
    echo "$said"
}
SUITE_START="gh workflow run unit_tests.yml --repo $REPO_SLUG --ref $BASE"
red_suite() { echo "CI is red (unit tests or lint) on $BASE ($*). Fix that first; --suite-red-ok publishes anyway, on the developer's word"; }
read -r SUITE SUITE_ABOUT <<<"$(suite)"
case "$SUITE" in
    green) echo "unit tests: green on $BASE ($(git rev-parse --short "$BASE_COMMIT"))" ;;
    red) [ "$SUITE_RED_OK" -eq 1 ] || die "$(red_suite "$SUITE_ABOUT")"; say "warning: CI is red on $BASE ($SUITE_ABOUT); going on (--suite-red-ok)" ;;
    running) echo "unit tests: running on $BASE ($SUITE_ABOUT)" ;;
    *) echo "unit tests: no result for $BASE at $(git rev-parse --short "$BASE_COMMIT") yet; --prepare starts a run, or now: $SUITE_START" ;;
esac
git rev-parse --verify --quiet "refs/heads/pre" >/dev/null || die "branch pre does not exist locally; git branch pre origin/pre"
for b in "${EXTRA[@]}"; do
    git rev-parse --verify --quiet "$b^{commit}" >/dev/null || die "branch '$b' does not exist"
done
prev_drop="$(prev_tag_of termux)"
if [ -n "$(git status --porcelain -- "$GRADLE" "$NOTES")" ]; then
    say "warning: uncommitted changes to $GRADLE or $NOTES in this checkout are not part of the drop (it builds from '$BASE')"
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
            || die "$2 was cut before, and what goes in it has changed since: $0 --discard $VERSION, then cut again"
        return 0
    fi
    git -C "$1" tag -a "$2" -m "$2" ${3:+-m "$3"}
}
version_of_ref() { git show "$1:$GRADLE" | sed -rn 's/^\s+versionName "([^"]+)".*/\1/p' | sed -n 1p; }
# Merges <ref> into the worktree's branch unless it is already in. The branch's versionName is
# first set to <ref>'s, so that one line (which every release: commit rewrites) never conflicts.
# <side> is the edition's side of the merge, for an edition: what no APK is made from settles itself
# by it. Any other conflict is left in place, and the merge fails.
merge_into() { # <dir> <ref> <what> [ours|theirs]
    local left out
    if git -C "$1" merge-base --is-ancestor "$2" HEAD; then return 0; fi
    set_version "$1" "$(version_of_ref "$2")" "chore: align versionName with $3 for the merge"
    if out="$(git -C "$1" merge --no-ff --no-edit "$2" 2>&1)"; then return 0; fi
    git -C "$1" rev-parse --verify --quiet MERGE_HEAD >/dev/null || die "could not merge $3 in $1: $out"
    [ $# -lt 4 ] || settle "$1" "$4"
    left="$(git -C "$1" diff --name-only --diff-filter=U)"
    if [ -z "$left" ]; then git -C "$1" commit -q --no-edit; return 0; fi
    say "merging $3 into $(git -C "$1" rev-parse --abbrev-ref HEAD) conflicts in:
$left
resolve it in $1 (identity and versionName to the branch's side), commit, and run again; the merge is left in place"
    return 1
}
settle() { # <dir> <the edition's side: ours|theirs>
    local f t other=theirs; [ "$2" = ours ] || other=ours
    while read -r f; do
        case "$f" in
            README.md) # its own words on the lines both changed, everything else from both
                t="$(mktemp -d)"
                git -C "$1" show ":1:$f" > "$t/base" 2>/dev/null || true
                if git -C "$1" show ":2:$f" > "$t/ours" 2>/dev/null && git -C "$1" show ":3:$f" > "$t/theirs" 2>/dev/null; then
                    git merge-file -p "--$2" "$t/ours" "$t/base" "$t/theirs" > "$1/$f"
                    git -C "$1" add -- "$f"
                fi
                rm -rf "$t" ;;
            .github/*)
                if git -C "$1" checkout -q "--$other" -- "$f" 2>/dev/null; then git -C "$1" add -- "$f"; else git -C "$1" rm -q --cached -- "$f"; rm -f "$1/$f"; fi ;;
        esac
    done < <(git -C "$1" diff --name-only --diff-filter=U)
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
    if [ $# -ge 3 ]; then git worktree add -q -B "$2" "$1" "$3"; else git worktree add -q "$1" "$2"; fi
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
git config --get "$KEEP.before" >/dev/null || git config "$KEEP.before" "$(git -C "$PRE_WT" rev-parse HEAD)"
if ! commit_of termux >/dev/null; then
    merge_into "$PRE_WT" "$BASE_COMMIT" "$BASE" || exit 1
    for b in "${EXTRA[@]}"; do merge_into "$PRE_WT" "$b" "branch '$b'" || exit 1; done
else
    for b in "${EXTRA[@]}"; do
        git -C "$PRE_WT" merge-base --is-ancestor "$b" HEAD || say "warning: '$b' has commits that are not in this drop; to take them in: --discard $VERSION, then cut again"
    done
fi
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
git config "$KEEP.base" "$BASE $BASE_COMMIT"
if [[ " ${EDITIONS[*]} " == *" termux "* ]]; then
    set_version "$PRE_WT" "$VERSION" "release: v$VERSION"
    tag_head "$PRE_WT" "v$VERSION" "base: $BASE $BASE_COMMIT"
    echo "pre = $(git -C "$PRE_WT" rev-parse --short HEAD) (base $BASE at $(git rev-parse --short "$BASE_COMMIT")), tag v$VERSION"
fi
PRE_HEAD="$(git -C "$PRE_WT" rev-parse HEAD)"

# --- jobs beside this one -------------------------------------------------------------------------
LINT_PID="" PHONE_PID=""
stop_job() { # <pid> with its children
    local p; for p in $(pgrep -P "$1" 2>/dev/null); do stop_job "$p"; done
    kill "$1" 2>/dev/null || true
}
leave() {
    [ -z "$LINT_PID" ] || stop_job "$LINT_PID"
    # Without the phone's lease, "done" does nothing.
    [ -z "$PHONE_PID" ] || { stop_job "$PHONE_PID"; SLOT="$PHONE" "$PRE_WT/scripts/app-driver.sh" "done" >/dev/null 2>&1 || true; }
}
trap leave EXIT
trap 'exit 130' INT
trap 'exit 143' TERM HUP

LINT_LOG="$WT_DIR/cut-lint.log"
# One a module; loader and stub lie a folder deeper.
lint_reports() { ls "$PRE_WT"/*/build/reports/lint-results-debug.txt "$PRE_WT"/*/*/build/reports/lint-results-debug.txt 2>/dev/null || true; }
# CI linted the base; it covers the cut too when only the version differs.
if ! marked lint && [ "$SUITE_RED_OK" -eq 0 ] \
    && { [ "$SUITE" != green ] || [ "$(git diff --name-only "$BASE_COMMIT" "$PRE_HEAD")" != "$GRADLE" ]; }; then
    [ -e "$PRE_WT/local.properties" ] || [ ! -f "$ROOT/local.properties" ] || cp "$ROOT/local.properties" "$PRE_WT/"
    # Lint reads no native library, and in a new worktree the two take longer to build than it runs. Gradle
    # knows the second task only with ghostty=true, and refuses to leave out one it does not know.
    lint=(-Pghostty=true lintDebug --continue)
    [ ! -d "$PRE_WT/wayland-host" ] || lint+=(-x :app:buildWaylandHost)
    [ ! -d "$PRE_WT/terminal-emulator/ghostty" ] || lint+=(-x :terminal-emulator:buildGhostty)
    lint_reports | xargs -rd '\n' rm -f
    (cd "$PRE_WT" && exec "${GRADLE_CMD[@]}" -q "${lint[@]}") > "$LINT_LOG" 2>&1 &
    LINT_PID=$!
fi

# --- the edition builds: disposable branches, each its edition plus pre ---------------------------
# An edition's own lines: its difference from pre, without what is no part of the check.
own_lines() { # <pre's commit> <the edition's> [pathspec ...]
    git diff -U0 "$1" "$2" -- "${@:3}" | grep -vE '^(index |@@ )|versionName "' || true
}
CODE_PATHS=(. ':!*.md' ':!docs' ':!project-docs' ':!.github')
code_of() { sha256sum | cut -c1-8; }
cut_edition() { # the loop's own $e, $wt and $prev; fails on a conflict, which stays in the worktree
    # What the edition branch gained since the previous drop; nothing to do when that is nothing.
    if [ -n "$prev" ]; then merge_into "$wt" "$(src_of "$e")" "$(src_of "$e")" theirs || return 1; fi
    merge_into "$wt" "$PRE_HEAD" "pre" ours || return 1
    got="$(grep -m1 -E '^\s+applicationId\s' "$wt/$GRADLE" | sed -r 's/.*"([^"]+)".*/\1/')"
    [ "$got" = "$(appid_of "$e")" ] || die "$(branch_of "$e") has applicationId '$got', expected '$(appid_of "$e")'; the merge took the wrong identity"
    [ "$(version_in "$wt")" = "$VERSION" ] || die "$(branch_of "$e") has versionName '$(version_in "$wt")', expected '$VERSION'"
    tag_head "$wt" "$(tag_of "$e")"
}
STUCK=()
OWN_CHANGES="$WT_DIR/cut-edition-changes.txt"
: > "$OWN_CHANGES"
for e in "${EDITIONS[@]}"; do
    [ "$e" = termux ] && continue
    wt="$WT_DIR/$(branch_of "$e")"
    prev="$(prev_tag_of "$e")"
    if head="$(commit_of "$e")"; then # cut by an earlier run
        [ "$(git rev-parse --verify --quiet "refs/heads/$(branch_of "$e")" || echo "$head")" = "$head" ] && git merge-base --is-ancestor "$PRE_HEAD" "$head" \
            || die "$(tag_of "$e") was cut before, and what goes in it has changed since: $0 --discard $VERSION, then cut again"
        worktree_on "$wt" "$(branch_of "$e")" "$head"
    else
        worktree_on "$wt" "$(branch_of "$e")" "${prev:-$(src_of "$e")}"
        cut_edition || { STUCK+=("$(branch_of "$e")"); continue; }
        head="$(commit_of "$e")"
    fi
    echo "$(branch_of "$e") = $(git rev-parse --short "$head") from ${prev:-$(src_of "$e")}, tag $(tag_of "$e")"
    plain_prev="v${prev#*-v}"
    if [ -z "$prev" ]; then
        echo "  its first drop: all of its difference from pre is new"
        { echo "== $e, first drop"; own_lines "$PRE_HEAD" "$head" "${CODE_PATHS[@]}"; } >> "$OWN_CHANGES"
    elif git rev-parse --verify --quiet "refs/tags/$plain_prev" >/dev/null; then
        # "<" was the edition's own line in the drop before and is not any more, ">" is new.
        changed="$(diff <(own_lines "$plain_prev" "$prev" "${CODE_PATHS[@]}") <(own_lines "$PRE_HEAD" "$head" "${CODE_PATHS[@]}") | grep -E '^[<>]' || true)"
        if [ -z "$changed" ]; then echo "  its difference from pre is the same as $prev's"; else
            echo "  its difference from pre changed since $prev"
            printf '== %s since %s\n%s\n' "$e" "$prev" "$changed" >> "$OWN_CHANGES"
        fi
        cmp -s <(own_lines "$plain_prev" "$prev" docs/en) <(own_lines "$PRE_HEAD" "$head" docs/en) \
            || echo "  its guide pages differ in another way than in $prev; the app's Assistant reads them: git diff $(git rev-parse --short "$PRE_HEAD") $(tag_of "$e") -- docs/en"
    fi
done
echo "notes = $PRE_WT/$NOTES (same content on every edition)"

# --- what is owed before publishing -----------------------------------------------------------------
if [ -n "$LINT_PID" ]; then
    if wait "$LINT_PID"; then LINT_PID=""; mark lint; echo "lint: clean"; else
        LINT_PID=""
        errors="$(lint_reports | xargs -rd '\n' grep -hE ': Error: ' | sed "s#$PRE_WT/##" | sort -u | head -10 || true)"
        if [ -n "$errors" ]; then say "lint found errors ($LINT_LOG). --discard $VERSION, correct them on $BASE, cut again:
$errors"
        else
            why="$(sed -n '/^\* What went wrong:/,/^\* Try:/{//!p}' "$LINT_LOG" | sed -n 1,8p)"
            say "lint did not get to its end, which says nothing about the code; run this again ($LINT_LOG):
${why:-$(tail -5 "$LINT_LOG")}"
        fi
        STUCK+=(lint)
    fi
fi
[ ${#STUCK[@]} -eq 0 ] || die "nothing was pushed: ${STUCK[*]} first, as said above"

OWED=()
owe() { # <option> <the code given> <the code wanted> <what>
    if [ "$2" = "$3" ]; then echo "$1: made for this cut"; return; fi
    [ -z "$2" ] || say "$1 $2 was for something else: what it covers has changed since"
    say "$4"
    OWED+=("$1 $3")
}
if [ -s "$OWN_CHANGES" ]; then
    owe --edition-diff-ok "$EDITION_DIFF_OK" "$(code_of < "$OWN_CHANGES")" "the editions' own lines changed; check that each is the edition's own ($OWN_CHANGES):
$(cut -c1-160 "$OWN_CHANGES" | awk 'NR <= 40 {print "    " $0} END {if (NR > 40) print "    and " NR - 40 " more"}')"
fi
# Phones have the drop before with the test key; this is the first to ask them to take the new one. Its checks
# need the APKs GitHub signed, so they come between --prepare and --publish.
KEY_CODE=""
for e in $KEY_EDITIONS; do
    prev="$(prev_tag_of "$e")"
    if [ -n "$prev" ] && has_key "$(commit_of "$e")" && ! has_key "$prev"; then
        KEY_CODE="$(git cat-file blob "$(commit_of "$e"):$LINEAGE" | code_of)"
        KEY_CHECKS="${KEY_CHECKS:-this is the first drop with the release key. With the developer, after --prepare and before --publish:}
    - $(tag_of "$e"): its APK over $prev on a real phone that has an add-on (gh release download $(tag_of "$e") --repo $REPO_SLUG
      takes it from the draft): the update goes in and the files are still there"
    fi
done
if [ -n "$KEY_CODE" ]; then
    KEY_CHECKS+="
      Not on $PHONE: --prepare has put this drop there already, so an update there shows nothing
    - the same update through Obtainium: it skips drafts, but a scratch repository's release with these APKs will do
    - the add-ons' releases (API, Styling, Boot; Termux and Trmx edition) ready to go out right with this drop: from
      Android 14 on, one signed with the test key can't be installed beside it any more"
    [ "$MODE" != publish ] || owe --key-ok "$KEY_OK" "$KEY_CODE" "$KEY_CHECKS"
fi
# The two install checks are owed only when something they run changed since the drop before.
INSTALL_PATHS=(app/src/main/java/com/termux/app/upgrade app/src/main/java/com/termux/app/TermuxInstaller.java
    app/src/main/java/com/termux/app/setup app/src/main/java/com/termux/app/install
    'app/src/main/java/com/termux/app/Bootstrap*.java' '*/src/main/*Migration.java'
    '*/src/main/*Upgrade.java' '*/src/main/*/AppearanceReset.java')
# The Trmx edition rewrites what a first install downloads, with code of its own.
TRMX_PATHS=(repath app/src/main/assets/repath app/src/main/java/com/termux/app/RepathTool.java app/src/main/java/com/termux/app/TermuxInstaller.java)
installs_since() { # git diff's options: what the install checks cover, plain and Trmx
    local prev_trmx
    [ -z "$prev_drop" ] || git diff "$@" "$prev_drop" "$PRE_HEAD" -- "${INSTALL_PATHS[@]}"
    if [[ " ${EDITIONS[*]} " == *" trmx "* ]]; then
        prev_trmx="$(prev_tag_of trmx)"
        if [ -z "$prev_trmx" ]; then echo "the Trmx edition, whose first drop this is"
        else git diff "$@" "$prev_trmx" "$(tag_of trmx)" -- "${TRMX_PATHS[@]}"; fi
    fi
}
INSTALLS="$(installs_since --name-only | sort -u)"
if [ -n "$INSTALLS" ]; then
    owe --installs-ok "$INSTALLS_OK" "$(installs_since | code_of)" "since $prev_drop this drop changes what a first install or an upgrade runs:
$(sed 's/^/    /' <<<"$INSTALLS")
Make the two install checks on an emulator or the HTC: a fresh install (on the Trmx edition too, on an
emulator, where you also pkg install something and run it), and an upgrade over the previous stable with a customised look"
fi
if [ "$MODE" = trial ]; then
    echo
    echo "Nothing was pushed. Next: $0 --prepare --base $BASE${ONLY:+ --only $ONLY}${TEST_KEY_OK:+ --test-key-ok}${OWED[*]:+ ${OWED[*]}} $VERSION${EXTRA[*]:+ ${EXTRA[*]}}"
    [ ${#OWED[@]} -eq 0 ] || echo "(each code once its check above is made)"
    [ -z "$KEY_CODE" ] || echo "The first drop with the release key: --prepare ends with checks to make before --publish"
    echo "To drop this cut: $0 --discard $VERSION"
    exit 0
fi
[ ${#OWED[@]} -eq 0 ] || die "nothing was pushed: make the checks above, then run this again with ${OWED[*]}"

# --- the slow part, side by side ----------------------------------------------------------------------

# The build run of these very commits is known by its name: "<id> <green|red|running>", or nothing.
TARGETS=""
for e in "${EDITIONS[@]}"; do TARGETS+="${TARGETS:+ }$(tag_of "$e")=$(commit_of "$e")"; done
LABEL="APKs $VERSION ($(code_of <<<"$TARGETS"))"
build_run() {
    gh run list --repo "$REPO_SLUG" --workflow "$BUILDS" --event workflow_dispatch --limit 20 --json databaseId,displayTitle,status,conclusion \
        --jq "map(select(.displayTitle == \"$LABEL\"))[0] // empty
            | \"\(.databaseId) \(if .status != \"completed\" then \"running\" elif .conclusion == \"success\" then \"green\" else \"red\" end)\""
}
until_build() { # <green|red|running|any>...: until the run is in one of these states, two minutes at most
    local n id state
    for n in $(seq 30); do
        read -r id state <<<"$(build_run)" || true
        [[ -z "$id" || " $* " != *" $state "* ]] || return 0
        sleep $((POLL > 4 ? 4 : POLL))
    done
    die "GitHub shows no run called '$LABEL' that is $*; run this again"
}
start_builds() {
    local e t refs=() run id="" state="" empty=0
    for e in "${EDITIONS[@]}"; do refs+=("+$(commit_of "$e"):refs/heads/cut/$(tag_of "$e")"); done
    git push -q origin "${refs[@]}"
    for e in "${EDITIONS[@]}"; do
        t="$(tag_of "$e")"
        case "$(release_state "$t")" in
            none) gh release create "$t" --repo "$REPO_SLUG" --draft --prerelease --latest=false --target "$(commit_of "$e")" --title "$t" --notes-file "$PRE_WT/$NOTES" >/dev/null; empty=1 ;;
            draft) gh release edit "$t" --repo "$REPO_SLUG" --target "$(commit_of "$e")" --notes-file "$PRE_WT/$NOTES" >/dev/null ;;
            published) die "$t is published already" ;;
            *) exit 1 ;;
        esac
    done
    run="$(build_run)" || die "could not ask GitHub for its build runs; run this again"
    read -r id state <<<"$run" || true
    # A draft made just now has no APKs, whatever an earlier run did.
    [ "$state" != green ] || [ "$empty" -eq 0 ] || state=again
    case "$state" in
        green) echo "APKs: built already" ;;
        again) gh run rerun "$id" --repo "$REPO_SLUG" >/dev/null; until_build running green; echo "APKs: run $id is building again, for a draft that was gone" ;;
        running) echo "APKs: building (run $id)" ;;
        red) gh run rerun "$id" --failed --repo "$REPO_SLUG" >/dev/null; until_build running green; echo "APKs: what failed in run $id is building again" ;;
        *) gh workflow run "$BUILDS" --repo "$REPO_SLUG" --ref "$BASE" -f "release_tag=$TARGETS" -f "label=$LABEL" >/dev/null
            until_build running green red; echo "APKs: building ('$LABEL')" ;;
    esac
}
start_suite() {
    [ "$SUITE" = none ] || return 0
    [ "$(git rev-parse "origin/$BASE")" = "$BASE_COMMIT" ] \
        || die "CI never tested $(git rev-parse --short "$BASE_COMMIT") and tests only $BASE's head, which moved on; --discard this cut and cut again"
    gh workflow run unit_tests.yml --repo "$REPO_SLUG" --ref "$BASE" >/dev/null
    echo "unit tests: started on $BASE"
    for _ in $(seq 30); do
        read -r SUITE SUITE_ABOUT <<<"$(suite)"
        [ "$SUITE" = none ] || return 0
        sleep $((POLL > 4 ? 4 : POLL))
    done
    die "no unit test run appeared for $BASE; run this again"
}

# The drop as a staging build on the release phone. The phone is asked for first, since another session may
# hold it while this builds.
PHONE_LOG="$WT_DIR/cut-phone.log" PHONE_SHOTS="$WT_DIR/cut-phone"
phone_check() {
    local lease ok=1 apk="$PRE_WT/app/build/outputs/apk/staging/termux-app_apt-android-7-staging_arm64-v8a.apk"
    # --must waits half an hour, --wait alone a few minutes; an ad without --must takes the last word as the purpose.
    "$AD" -s "$PHONE" lease acquire --wait --must --for 60 "v$VERSION: install the drop and go through it" & lease=$!
    (cd "$PRE_WT" && TERMUX_APP_VERSION_NAME="$VERSION+dev.$(git rev-parse --short=9 HEAD)" \
        "${GRADLE_CMD[@]}" -q -Pghostty=true :app:assembleStaging) || { stop_job "$lease"; echo "the staging build failed"; return 1; }
    # Once the phone has had a build with the release key it takes only that key (ADR 0088). A copy, so that
    # Gradle still knows its own.
    if [ -f "$PRE_WT/app/release-lineage.bin" ] && [ -f "${RELEASE_KEYSTORE:-$HOME/.config/trmx-release-key/release.jks}" ]; then
        cp "$apk" "$WT_DIR/cut-phone.apk"; apk="$WT_DIR/cut-phone.apk"
        "$PRE_WT/scripts/sign-apk.sh" "$apk" || { stop_job "$lease"; rm -f "$apk"; echo "signing the staging build failed"; return 1; }
    fi
    wait "$lease" || { echo "no turn on $PHONE"; return 1; }
    export SLOT="$PHONE" OUT="$PHONE_SHOTS" PKG=com.termux AD
    if "$PRE_WT/scripts/app-driver.sh" update "$apk" \
        && "$PRE_WT/scripts/app-driver.sh" smoke; then ok=0; fi
    "$PRE_WT/scripts/app-driver.sh" "done" || true
    rm -f "$WT_DIR/cut-phone.apk"
    return "$ok"
}

wait_for_all() {
    local pending said="" id state about
    while :; do
        pending=()
        if [ "$SUITE_RED_OK" -eq 0 ] && [ "$SUITE" != green ]; then
            read -r SUITE about <<<"$(suite)"
            case "$SUITE" in
                green) echo "unit tests: green" ;;
                red) read -r id state <<<"$(build_run)" || true
                    [ "$state" != running ] || gh run cancel "$id" --repo "$REPO_SLUG" >/dev/null || true
                    die "nothing was tagged: $(red_suite "$about")" ;;
                none) die "the unit test run on $BASE was cancelled; run this again to start another" ;;
                *) pending+=("unit tests") ;;
            esac
        fi
        if [ -n "$PHONE_PID" ]; then
            if kill -0 "$PHONE_PID" 2>/dev/null; then pending+=("$PHONE")
            elif wait "$PHONE_PID"; then PHONE_PID=""; mark phone; echo "$PHONE: installed, opened and no crash; look at $PHONE_SHOTS/*.png"
            else PHONE_PID=""; die "nothing was tagged: $PHONE did not pass ($PHONE_LOG): $(grep -E '^FAIL|failed|no turn|^ad: ' "$PHONE_LOG" | tail -3 | tr '\n' ' ')"; fi
        fi
        read -r id state <<<"$(build_run)" || true
        case "$state" in
            green) ;;
            red) die "nothing was tagged: the APK build failed (gh run view $id --repo $REPO_SLUG --log-failed). When it was GitHub's or the network's fault, run this again: only what failed is built again" ;;
            *) pending+=("APKs") ;;
        esac
        [ ${#pending[@]} -gt 0 ] || return 0
        [ "${pending[*]}" = "$said" ] || { said="${pending[*]}"; echo "$((SECONDS / 60)) min: waiting for $(IFS=,; echo "${pending[*]}" | sed 's/,/, /g')"; }
        sleep "$POLL"
    done
}

[ "$SUITE_RED_OK" -eq 1 ] || start_suite
start_builds
if [ "$PHONE_OK" -eq 0 ] && ! marked phone; then
    rm -rf "$PHONE_SHOTS"
    phone_check > "$PHONE_LOG" 2>&1 &
    PHONE_PID=$!
fi
wait_for_all
# The sums go up with the APKs, in one step of a run that is green now.
for e in "${EDITIONS[@]}"; do
    files="$(gh release view "$(tag_of "$e")" --repo "$REPO_SLUG" --json assets --jq '.assets[].name')" || die "could not ask GitHub what the draft $(tag_of "$e") holds; run this again"
    [[ "$files" == *.apk* && "$files" == *_sha256sums* ]] || die "nothing was tagged: the draft $(tag_of "$e") holds no APKs. --discard $VERSION, then cut again"
done
if [ "$MODE" = prepare ]; then
    echo "ready after $((SECONDS / 60)) min: the releases are drafts with their APKs, and nothing is tagged. The same command with --publish puts them out"
    [ -z "$KEY_CODE" ] || echo "but first, $KEY_CHECKS
Then --publish with --key-ok $KEY_CODE"
    exit 0
fi
TAG_REFS=(); for e in "${EDITIONS[@]}"; do TAG_REFS+=("refs/tags/$(tag_of "$e")"); done
git config "$KEEP.editions" "${EDITIONS[*]}"
git push -q --atomic origin "$PRE_HEAD:refs/heads/pre" "${TAG_REFS[@]}"

put_out
