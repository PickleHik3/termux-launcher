#!/usr/bin/env bash
# The contract tests: the source scans, generated docs and registry invariants that a change in any
# package can break (an import cycle, a new overlay, a declaration without phrases or an upgrade
# fate, a stale settings corpus). Run them before every handoff and every merge; a scoped test run
# alone misses them. scripts/check-translations.py runs with them, and after a changed text its list of
# translations that stayed and places that still say the old words: read it, it fails nothing.
# scripts/check-docs.py runs too: links, ADR numbers, the ADR index and the glossary map. The
# restructure's module layering and its structure counts are held here too: a new reference out of bounds
# fails (boundaries.py), so does one more of what structure.py counts, and so does a commit marked
# `Move: pure` that edits something (moves.py).
#
#   scripts/contract-tests.sh [--regenerate] [--build] [PATTERN...]
#
#   --regenerate  rewrite the settings corpus and reference first (after adding or changing a
#                 declaration) and the list of tools, and take out of unused-code.txt what is gone or in use, then check
#   --build       also build both editions' debug APKs, and run the tests of what only the Trmx one has
#   PATTERN       extra :app test filters, e.g. 'com.termux.app.tiling.*'
#
# Prints the failing classes and exits with Gradle's code. A run that passed is written down for the files
# as they were, committed or not: scripts/merge-gated.sh pushes a branch whose head has such a run at once.
set -u
ROOT=$(cd "$(dirname "$0")/.." && pwd)
cd "$ROOT"
if [ ! -f local.properties ] && [ -z "${ANDROID_HOME:-}" ] && [ -d "$HOME/Android/Sdk" ]; then
    export ANDROID_HOME="$HOME/Android/Sdk"
fi

# Tests that guard the whole tree, not one feature. One that reads the tree's own files needs no
# line here: source_tests below finds it.
APP_CONTRACTS=(
    com.termux.app.window.WindowSourceRulesTest
    com.termux.app.window.LayeredGlassSourceRulesTest
    com.termux.app.place.layout.LayoutSourceRulesTest
    com.termux.app.chrome.OverlayExitStatedTest
    com.termux.app.chrome.TrmxBackOrderSourceTest
    com.termux.app.TermuxActivityOnlyShrinksTest
    com.termux.app.UnusedCodeTest
    com.termux.app.look.OneLookSourceTest
    com.termux.app.activities.SettingsDoorSourceTest
    com.termux.app.wall.WallDisplaySeamSourceTest
    com.termux.app.wall.WallHomeSeamSourceTest
    com.termux.app.terminal.AgentScreenRulesTest
    com.termux.app.settings.SettingsCorpusTest
    com.termux.app.settings.SettingsReferenceTest
    com.termux.app.settings.ListenerSettingsHaveAReaderTest
    com.termux.app.settings.EverySettingReachesTheScreenTest
    com.termux.app.fragments.settings.MigratedKeysReachTheRegistryTest
    com.termux.app.fragments.settings.SettingsRegistryScreensTest
    com.termux.app.upgrade.TrmxUpgradeFatesTest
    com.termux.app.terminal.io.ExtraKeyEligibilityTest
    com.termux.app.models.LauncherToolRegistryTest
    com.termux.app.models.ToolListTest
    com.termux.app.x11.EnvironmentVariablesDocumentedTest
    com.termux.app.assistant.GuideIndexCoverageTest
    com.termux.app.fragments.settings.trmx.TrmxSettingWordsTest
    com.termux.app.launcher.widget.builtin.BuiltinWidgetRowsTest
)
SHARED_CONTRACTS=(
    'com.termux.shared.termux.settings.registry.*'
)

regenerate=0
build=0
patterns=()
for arg in "$@"; do
    case "$arg" in
        --regenerate) regenerate=1 ;;
        --build) build=1 ;;
        *) patterns+=("$arg") ;;
    esac
done

gw() { if command -v gradle-slot >/dev/null; then gradle-slot -- "$@"; else ./gradlew "$@"; fi; }  # one Gradle slot (claude-setup)

# Every plain JUnit test that reads sources, layouts, assets or the user guide: a change anywhere
# can break it, and together they take seconds.
source_tests() {
    grep -rlE --include='*Test.java' 'src/main[/"]|docs/en' app/src/test/java | xargs grep -L Robolectric \
        | xargs grep -l '@Test' | sed 's|^app/src/test/java/||; s|\.java$||; s|/|.|g'
}

app_args=()
for t in $(printf '%s\n' "${APP_CONTRACTS[@]}" $(source_tests) | sort -u) "${patterns[@]}"; do app_args+=(--tests "$t"); done
shared_args=()
for t in "${SHARED_CONTRACTS[@]}"; do shared_args+=(--tests "$t"); done

if [ "$regenerate" = 1 ]; then
    REGENERATE_SETTINGS_CORPUS=1 REGENERATE_SETTINGS_REFERENCE=1 REGENERATE_UNUSED_CODE=1 REGENERATE_TOOL_LIST=1 gw -q :app:testTermuxDebugUnitTest \
        --tests com.termux.app.UnusedCodeTest \
        --tests com.termux.app.models.ToolListTest \
        --tests com.termux.app.settings.SettingsCorpusTest \
        --tests com.termux.app.settings.SettingsReferenceTest > /dev/null 2>&1
    echo "regenerated the settings corpus and reference, tool-list.txt and unused-code.txt (commit them)"
fi

tasks=(:termux-shared:testTermuxDebugUnitTest "${shared_args[@]}" :app:testTermuxDebugUnitTest "${app_args[@]}")
[ "$build" = 1 ] && tasks+=(:app:assembleTermuxDebug :app:assembleTrmxDebug :app:testTrmxDebugUnitTest)

# The tree a commit of everything here would have, without touching the index.
tree_now() {
    local index; index=$(mktemp) && cp "$(git rev-parse --git-path index)" "$index" \
        && GIT_INDEX_FILE=$index git add -A 2> /dev/null && GIT_INDEX_FILE=$index git write-tree 2> /dev/null
    rm -f "$index"
}

LOG=$ROOT/build/contract-tests.log
mkdir -p "$ROOT/build"
tree=$(tree_now)
started=$(date +%s)
gw --continue "${tasks[@]}" > "$LOG" 2>&1
code=$?

python3 -I - "$ROOT" "$started" <<'PY'
import glob, os, sys, xml.etree.ElementTree as E
root, started = sys.argv[1], int(sys.argv[2])
bad = []
unused = []
for m, task in (('app', 'testTermuxDebugUnitTest'), ('app', 'testTrmxDebugUnitTest'), ('termux-shared', 'testTermuxDebugUnitTest')):
    for p in glob.glob(f'{root}/{m}/build/test-results/{task}/*.xml'):
        if os.path.getmtime(p) < started:  # an earlier run's: this one did not get to its tests
            continue
        r = E.parse(p).getroot()
        if int(r.get('failures')) + int(r.get('errors')):
            bad.append(r.get('name'))
            if r.get('name').endswith('.UnusedCodeTest'):  # its message names the code and what to do
                unused = [f.get('message') or '' for f in r.iter('failure')]
for name in sorted(bad):
    print('FAILED', name)
print('\n'.join(unused), end='\n' if unused else '')
if any(n.endswith(('SettingsCorpusTest', 'SettingsReferenceTest', 'ToolListTest')) for n in bad):
    print('hint: scripts/contract-tests.sh --regenerate, then read and commit the corpus, the reference and tool-list.txt')
PY
grep -a -m10 -E 'error:|What went wrong' "$LOG" || true
[ "$code" = 0 ] || grep -aoE "Execution failed for task '[^']+'" "$LOG" | sort -u  # a build step that failed beside a test
python3 -I scripts/check-translations.py || [ "$code" != 0 ] || code=1
for check in "boundaries.py --check" "structure.py --check" moves.py; do
    python3 -I project-docs/active/restructure-2027-01-01/$check || [ "$code" != 0 ] || code=1
done
python3 -I scripts/check-docs.py || [ "$code" != 0 ] || code=1
# "build" when the app was built too; a run without it does not take that back.
if [ "$code" = 0 ] && [ -n "$tree" ] && [ "$tree" = "$(tree_now)" ]; then
    [ "$build" = 0 ] || scripts/keep-apk.sh "$(git rev-parse HEAD)"
    passed=$(git rev-parse --git-common-dir)/contract-passed
    mkdir -p "$passed"
    find "$passed" -type f -mtime +30 -delete 2> /dev/null
    if [ "$build" = 1 ]; then echo build > "$passed/$tree"; elif [ ! -e "$passed/$tree" ]; then echo tests > "$passed/$tree"; fi
fi
# A head that no longer merges is reviewed twice: before main is merged into it and after.
if [ "$build" = 0 ] && main=$(git config claude.mainBranch); then
    clash=$(git merge-tree --write-tree --name-only --no-messages HEAD "$main" 2> /dev/null) ||
        sed "1d; s/^/conflicts with $main, merge it in before a review: /" <<< "$clash"
fi
# For the branch's author to read; it fails nothing. The merge gate's own run (SHARE_BUILD) leaves it out.
if [ -z "${SHARE_BUILD:-}" ] && main=$(git config claude.mainBranch); then
    python3 -I scripts/check-translations.py --since "$main"
fi
echo "contract tests exit=$code (log $LOG)"
exit $code
