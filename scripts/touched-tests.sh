#!/usr/bin/env bash
# Prints the Gradle test filters for a diff: the test classes that changed, plus every test class
# that names a changed main class. What only the Trmx edition has is tested in that edition: its few
# tests run together, by a task of their own that comes first. Workers run this in place of a hand-written list, so a change
# in one package still runs the tests in another that drive it.
#
#   scripts/touched-tests.sh <base-ref>            # prints: --tests a.B --tests c.D ...
#   gradle-slot :app:testTermuxDebugUnitTest $(scripts/touched-tests.sh <base-ref>)
#
# The filters are :app's. Another module's tests come first, behind its own task. A filter of your own for
# :app goes after these, not before: Gradle takes a task's filters from where it is named last. When only
# another module has tests, -x leaves :app out, and a filter for :app needs its own run; stderr says so.
#
# A package with more than PACK picked classes (default 8) is named whole. Of a changed class named by
# more than HUB test files (default 30) only its own test and the random-order ones (*MixTest) that
# name it are picked, with a note on stderr. When there is nothing to run it exits 3 and prints a
# filter no test matches: with none, Gradle would run the whole suite.
set -euo pipefail
trmx=""   # the Trmx edition's run, when something of it changed
nothing() {
    [ -z "$trmx" ] || { echo "$trmx -x :app:testTermuxDebugUnitTest"; exit 0; }
    echo "touched-tests: ${1:-no test names a changed class}" >&2; echo "--tests no.touched.tests"; exit 3
}
base="${1:-}"
[ -n "$base" ] || nothing "usage: scripts/touched-tests.sh <base-ref>"
pack="${PACK:-8}"
cd "$(git rev-parse --show-toplevel)"

mapfile -t changed < <(git diff --name-only "$base"...HEAD -- '*.java'; git diff --name-only -- '*.java'; git ls-files --others --exclude-standard -- '*.java')
declare -A tests=()
names=() said=()   # said: what a test of the Trmx edition may name, a shared test it extends among them
for f in "${changed[@]}"; do
    [ -f "$f" ] || continue
    case "$f" in
        */src/test/java/*) tests["$f"]=1; said+=("$(basename "$f" .java)") ;;
        */src/main/java/* | */src/trmx/java/* | */src/termux/java/*)
            n="$(basename "$f" .java)"; names+=("$n"); said+=("$n" "${n}Test") ;;
    esac
done
only=(app/src/trmx app/src/testTrmx)
if [ -n "$(git diff --name-only "$base"...HEAD -- "${only[@]}"; git status --porcelain -- "${only[@]}")" ] ||
    { [ "${#said[@]}" -gt 0 ] && grep -rqwF "${said[@]/#/-e}" --include='*.java' app/src/testTrmx; }; then
    trmx=:app:testTrmxDebugUnitTest
fi
# A class half the suite names (an activity, a shared store) would pick everything: past HUB
# test files the rest is left to the whole suite, which CI runs after the merge, and it is named on stderr.
hub="${HUB:-30}"
if [ "${#names[@]}" -gt 0 ]; then
    while IFS= read -r name; do
        mapfile -t hits < <(grep -rlE --include='*.java' "\\b$name\\b" -- */src/test/java 2>/dev/null || true)
        if [ "${#hits[@]}" -gt "$hub" ]; then
            own=()
            for f in "${hits[@]}"; do [[ "$f" != */"$name"Test.java && "$f" != *MixTest.java ]] || own+=("$f"); done
            echo "touched-tests: $name is named by ${#hits[@]} test files; picked ${#own[@]} (its own and *MixTest), the rest runs in the whole suite, which CI runs after the merge" >&2
            hits=("${own[@]}")
        fi
        for f in "${hits[@]}"; do tests["$f"]=1; done
    done < <(printf '%s\n' "${names[@]}" | sort -u)
fi
[ "${#tests[@]}" -gt 0 ] || nothing

classes=()
for f in "${!tests[@]}"; do
    # A class that runs no test itself matches no filter, which fails the run: a helper is left out,
    # and an abstract base stands for the classes that extend it.
    if grep -qE '^(public )?abstract class' "$f"; then
        mapfile -t runs < <(grep -rlE --include='*.java' "extends $(basename "$f" .java)\\b" -- */src/test/java || true)
    elif grep -qE '@(org\.junit\.)?Test\b' "$f" || { [[ "$f" == *Test.java ]] && grep -q ' extends ' "$f"; }; then
        # The second kind has its tests in its base, or is JUnit 3 as the terminal's are.
        runs=("$f")
    else
        continue
    fi
    for r in "${runs[@]}"; do c="${r#*/src/test/java/}"; c="${c%.java}"; classes+=("${r%%/*} ${c//\//.}"); done
done
[ "${#classes[@]}" -gt 0 ] || nothing
[[ " ${classes[*]}" == *" app "* ]] || echo "touched-tests: no :app tests, its task is left out" >&2
# A package with more than PACK picked classes is named whole, unless it is shallow (a filter
# such as com.termux.app.* would also match every package under it).
printf '%s\n' "${classes[@]}" | sort -u | awk -v pack="$pack" -v trmx="$trmx" -v two="$(grep -l 'editions\.gradle' -- */build.gradle | sed 's|/.*||' | tr '\n' ' ')" '
    function task(m) { return ":" m ((" " two) ~ (" " m " ") ? ":testTermuxDebugUnitTest" : ":testDebugUnitTest") }
    { module[NR] = $1; c[NR] = $2; p = $2; sub(/\.[^.]*$/, "", p); pk[NR] = p; n[$1, p]++ }
    END {
        if (trmx) out = " " trmx
        for (i = 1; i <= NR; i++) {
            m = module[i]; p = pk[i]; depth = split(p, parts, ".")
            if (n[m, p] > pack && depth >= 4) { if ((m, p) in done) continue; done[m, p] = 1; c[i] = p ".*" }
            if (!(m in filters)) order[++modules] = m
            filters[m] = filters[m] " --tests " c[i]
        }
        for (i = 1; i <= modules; i++)
            if (order[i] != "app") out = out " " task(order[i]) filters[order[i]]
        if (!("app" in filters)) out = out " -x " task("app")
        else out = out (out ? " " task("app") : "") filters["app"]
        print substr(out, 2)
    }'
