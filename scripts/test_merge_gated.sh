#!/usr/bin/env bash
# Cases for scripts/merge-gated.sh, the check after its push (merge-check.sh) and the record of a passed run
# it goes by (contract-tests.sh), what it leaves to CI (unit-tests-start.sh, full-suite.sh) and to the
# next device pass (device-checks.sh), in
# throwaway repos with stubs for the checks, gh and gradle-slot: no Gradle, no network. Each case has its own repo, so they run side by side.
#   scripts/test_merge_gated.sh
set -u
SCRIPTS=$(cd "$(dirname "$0")" && pwd)
T=$(mktemp -d); trap 'rm -rf "$T"' EXIT
export GIT_AUTHOR_NAME=t GIT_AUTHOR_EMAIL=t@t GIT_COMMITTER_NAME=t GIT_COMMITTER_EMAIL=t@t
export GIT_CONFIG_GLOBAL=/dev/null GIT_CONFIG_SYSTEM=/dev/null
# gh answers a list with $GH_RUN ("fail": it cannot) and writes down every other call.
mkdir "$T/bin" "$T/home"; export PATH=$T/bin:$PATH HOME=$T/home GH_RUN=
cat > "$T/bin/gh" <<'S'
#!/bin/sh
[ "$GH_RUN" != fail ] || exit 1
case "$1 $2" in "run list") [ -z "$GH_RUN" ] || echo "$GH_RUN" ;; *) echo "$*" >> gh-calls ;; esac
S
printf '#!/bin/sh\necho "$*"\n' > "$T/bin/gradle-slot"; chmod +x "$T/bin/"*
unset EARLY CI SUITE_EVERY_HOURS

setup() { # a repo on `main` with an origin and the branches a, b, bad (own files) and c1, c2 (one file)
    R=$T/$1/repo; C=$T/$1/wt-merge-check; mkdir -p "$R/scripts"; git init -q -b main "$R"; git init -q --bare "$R.git"; cd "$R" || exit 1
    cp "$SCRIPTS/merge-gated.sh" "$SCRIPTS/merge-check.sh" "$SCRIPTS/unit-tests-start.sh" "$SCRIPTS/full-suite.sh" "$SCRIPTS/device-checks.sh" scripts/; echo > scripts/suite-summary.py
    # The stub fails when the tree holds a file whose name starts with bad, and when the tree changes while it runs.
    cat > scripts/contract-tests.sh <<'S'
#!/usr/bin/env bash
cd "$(dirname "$0")/.." || exit 1
mkdir -p build; head=$(git rev-parse HEAD); echo "check $head share=${SHARE_BUILD:-0}" >> build/contract-tests.log
sleep "${STUB_SLEEP:-0}"
[ "$(git rev-parse HEAD)" = "$head" ] || { echo "the tree moved under the build"; exit 1; }
code=0; for f in bad*; do [ ! -e "$f" ] || { echo "FAILED $f"; code=1; }; done; [ $code = 0 ] || echo "$(ls -d bad* | wc -l) unused:"
[ ! -e step ] || { echo "Execution failed for task ':x:step'"; code=1; }
[ ! -e broken ] || { echo "X.java:1: error: $(cat broken)"; code=1; }; [ ! -e quiet ] || code=1
echo "contract tests exit=$code (log here)"; exit $code
S
    printf '#!/bin/sh\necho none\n' > scripts/unit-tests-status.sh
    chmod +x scripts/*.sh; printf 'build\ngh-calls\n' > .gitignore; echo 0 > shared; git add -A; git commit -qm base
    local b; for b in a b bad; do git checkout -q -b "$b" main; echo "$b" > "$b"; git add -A; git commit -qm "$b"; done
    for b in c1 c2; do git checkout -q -b "$b" main; echo "$b" > shared; git commit -qam "$b"; done
    git checkout -q main; git remote add origin "$R.git"; git push -q origin main; git fetch -q
}
bad=0
is() { if [ "$2" = "$3" ]; then echo "ok   $CASE: $1"; else echo "FAIL $CASE: $1: wanted '$3', got '$2'"; bad=1; fi; }
has() { case "$2" in *"$3"*) echo "ok   $CASE: $1" ;; *) echo "FAIL $CASE: $1: no '$3' in: $2"; bad=1 ;; esac; }
hasnt() { case "$2" in *"$3"*) echo "FAIL $CASE: $1: '$3' in: $2"; bad=1 ;; *) echo "ok   $CASE: $1" ;; esac; }
at() { git rev-parse "$1"; }
subjects() { git log --first-parent --format=%s "$1" | paste -sd, -; }
mg() { scripts/merge-gated.sh "$@" 2>&1; }
mc() { scripts/merge-check.sh "$@" 2>&1; }
passed() { mkdir -p .git/contract-passed; echo "${2:-tests}" > ".git/contract-passed/$(git rev-parse "$1^{tree}")"; }  # <branch> [build]
checks() { grep -c check "$C/build/contract-tests.log" 2> /dev/null || true; }
until_checking() {
    local i
    for i in $(seq 100); do grep -q check "$C/build/contract-tests.log" 2> /dev/null && return; sleep 0.05; done
    echo "FAIL $CASE: the check never started ($i tries)"; bad=1
}

case_push() {
    out=$(mg a); is "exit" $? 0; is "origin has it" "$(subjects origin/main)" "Merge a,base"
    is "so has the checkout" "$(at main) $(cat a)" "$(at origin/main) a"
    has "its build is shared through the cache" "$(cat "$C/build/contract-tests.log")" "share=1"
    out=$(mg a); is "again: exit" $? 0; has "again: nothing to do" "$out" "already in main"
}
case_checks_for_the_device_pass() {
    git config claude.mainBranch main; local b n H=project-docs/device-checks-done.md
    for b in a b words; do git config --add claude.noReviewBranch "$b"; done
    git checkout -q -b words main; mkdir docs; echo w > docs/w.md; git add -A; git commit -qm words; git checkout -q main
    n=$(at main)
    for b in a b; do git checkout -q "$b"; mkdir -p app/src/main; echo "$b" > "app/src/main/$b.java"; git add -A; git commit -qm "$b app"; done; git checkout -q main
    out=$(mg a --check 'open the chat: it stays still'); is "a check without a device: exit" $? 64
    has "it says which there are" "$out" "  htc     HTC"; has "and how important" "$out" "  critical  data"; is "nothing merged" "$(at main)" "$n"
    out=$(mg a --check 'htc urgent: open the chat'); is "a word nobody knows: exit" $? 64
    out=$(mg a --check 'htc minor: open the chat: it stays still' --check $'local normal: turn the phone:\nthe Dock follows' --check 'local critical: restart: the files are there'); is "exit" $? 0
    is "subject as before" "$(git log -1 --format=%s main)" "Merge a"; is "no reminder" "$(grep -c 'no --check' <<< "$out")" 0
    out=$(mg b -m $'Merge b\n\nDevice-check: by hand'); is "a line written by hand counts" "$(grep -c 'no --check' <<< "$out")" 0
    out=$(mg words); is "nothing of the app: no reminder" "$(grep -c 'no --check' <<< "$out")" 0
    out=$(scripts/device-checks.sh 2>&1); is "no start yet: exit" $? 64; has "it says how to start" "$out" "git update-ref"
    git update-ref refs/device-checked "$n"; local ma mb; ma=$(git rev-parse --short=10 main~2); mb=$(git rev-parse --short=10 main~1)
    out=$(scripts/device-checks.sh)
    has "by device, the critical ones first, then the oldest" "$out" "Local 1 or 2 (any emulator can take these)
  critical  $ma.3  restart: the files are there
  normal    $ma.2  turn the phone: the Dock follows
  normal    $mb.1  by hand
HTC
  minor     $ma.1  open the chat: it stays still
4 left, 1 critical"
    out=$(scripts/device-checks.sh htc); has "one device" "$out" "1 left, 0 critical"; hasnt "and no other" "$out" "Local 1"
    out=$(scripts/device-checks.sh --done "$ma.3" "$ma.9" 2>&1); is "one that is not in the list: exit" $? 64; is "nothing written down" "$([ -e $H ] && echo yes)" ""
    out=$(scripts/device-checks.sh --done "$ma.3" "$ma.2"); is "two are done, and nothing more is said" "$out" "2 done, 2 left"
    out=$(cd scripts && ./device-checks.sh --done "$mb.1" -m 'the Dock was gone'); has "what was wrong has to go somewhere" "$out" "open an issue"; has "with what was wrong" "$(tail -1 $H)" "$mb.1 · local normal · by hand · the Dock was gone"
    has "the history tells agents to leave it" "$(cat $H)" "Agents: don't read this"; is "a line for each" "$(grep -c '^- ' $H)" 3
    out=$(scripts/device-checks.sh); has "the HTC's is still there" "$out" "$ma.1"; hasnt "what is done is not" "$out" "$ma.3"; hasnt "nor shown from the history" "$out" "by hand"
    is "the list still starts before the oldest" "$(at refs/device-checked)" "$n"
    out=$(scripts/device-checks.sh --done "$ma.1"); is "the start moves up with the last one" "$(at refs/device-checked)" "$(at main)"
    out=$(scripts/device-checks.sh); has "an empty list" "$out" "Nothing is left"
    git checkout -q -b d main; echo d > app/src/main/d.java; git add -A; git commit -qm d; git config --add claude.noReviewBranch d; git checkout -q main
    out=$(mg d); has "without one it says so" "$out" "no --check was given"; out=$(scripts/device-checks.sh); has "and the list names the files" "$out" ".0  Merge d: 1 files, d.java"
    out=$(scripts/device-checks.sh htc); has "the list of one device says there are such" "$out" "Nothing is left to look at on htc, up to $(git rev-parse --short=10 main). 1 merged without a check"
    for b in e f; do git checkout -q -b "$b" main; mkdir -p wayland-host scripts; echo "$b" > "$([ "$b" = e ] && echo wayland-host/lib.rs || echo scripts/f.sh)"; git add -A; git commit -qm "$b"; git config --add claude.noReviewBranch "$b"; git checkout -q main; done
    out=$(mg e); has "a library built into the app counts as the app" "$out" "no --check was given"
    out=$(mg f -m $'Merge f\n\n--- as before\n\nmore' --check 'omen normal: fixes #7: the list stays'); is "a script with a check: no reminder" "$(grep -c 'no --check' <<< "$out")" 0
    is "a check closes no issue" "$(grep -c 'issue' <<< "$out")" 0
    out=$(scripts/device-checks.sh); has "a check is listed whatever the merge changed" "$out" ".1  fixes #7: the list stays"; has "the library too, after the rest" "$out" "Merge e: 1 files, lib.rs"
    out=$(scripts/device-checks.sh --done "$(git rev-parse --short=10 main~2).0"); is "the oldest done: the start moves to it" "$(at refs/device-checked)" "$(at main~2)"
}
case_two_at_once() {
    export STUB_SLEEP=1; mg a > out-a & local p=$!; until_checking; mg b > out-b; is "second exit" $? 0
    wait $p; is "first exit" $? 0; has "the second says whom it waits for" "$(cat out-b)" "waits for the check of a"
    is "both pushed" "$(subjects origin/main)" "Merge b,Merge a,base"
}
case_unchecked_stays_out() {
    export STUB_SLEEP=1; before=$(at main); mg bad > out-bad & local p=$!; until_checking
    is "main while it is checked" "$(at main)" "$before"
    touch .git/index.lock; wait $p; is "exit" $? 1; rm .git/index.lock
    is "main after it failed" "$(at main)" "$before"; is "origin after it failed" "$(at origin/main)" "$before"
    is "log kept" "$(ls "$C/build/merge-failed-bad.log")" "$C/build/merge-failed-bad.log"
    out=$(mg bad); is "it fails again" $? 1; out=$(mg a); is "the next goes without it" "$(subjects origin/main)" "Merge a,base"
}
case_passed_branch_goes_at_once() {
    passed a; out=$(mg a); is "exit" $? 0; is "pushed" "$(subjects origin/main)" "Merge a,base"; is "nothing was built" "$(checks)" ""
    has "says what to run next" "$out" "$R/scripts/merge-check.sh $(git rev-parse --short=10 main)"
    passed b; out=$(mg b 'com.x.*' 'y z'); has "with the patterns" "$out" "$(git rev-parse --short=10 main) com.x.\* y\ z"
    out=$(mg c1); is "one without a run: exit" $? 0; has "is checked first" "$out" "c1 is checked before the push: no run of"
    is "once" "$(checks)" 1; is "and not again" "$(grep -c 'merge-check.sh' <<< "$out")" 0
}
case_a_marked_move_is_looked_at_though_its_files_passed() {  # the record is of files, the mark is a commit's
    local M=project-docs/active/restructure-2027-01-01; mkdir -p $M; cp "$SCRIPTS/../$M/moves.py" $M; git add -A; git commit -qm moves; git push -q origin main
    git checkout -q -b edit main; echo more >> shared; git commit -qam $'an edit\n\nMove: pure\n\nCo-Authored-By: t'; git checkout -q -b move main; mkdir d; git mv shared d/; git commit -qm $'a move\n\nMove: pure'; git checkout -q main
    passed edit; passed move; before=$(at main)
    out=$(mg edit); is "an edit under the mark: exit" $? 1; has "it is named" "$out" "shared: edited"; is "main" "$(at main)" "$before"
    out=$(mg move); is "a move: exit" $? 0; is "nothing was built" "$(checks)" ""
}
case_a_rename_without_the_mark_holds_nothing_up() {  # main fails already, and the branch's only news is that line
    echo > bad0; sed -i 's/^code=0;/[ ! -e moved ] || echo "moves: not marked as a move, but it renames sources: x"; &/' scripts/contract-tests.sh
    git add -A; git commit -qm 'main fails'; git push -q origin main; git checkout -q -b r main; echo > moved; git add -A; git commit -qm r; git checkout -q main
    out=$(mg r); is "exit" $? 0
}
case_passed_without_the_native_build() {
    git checkout -q -b n main; echo n > lib.rs; git add -A; git commit -qm n; git checkout -q main; passed n
    out=$(mg n); is "exit" $? 0; has "is checked first" "$out" "passed without --build"; is "built" "$(checks)" 1
    git checkout -q -b n2 main; echo 2 > lib.rs; git commit -qam n2; git checkout -q main; passed n2 build
    out=$(mg n2); is "with --build: exit" $? 0; is "with --build: at once" "$(checks)" 1
}
case_passed_does_not_wait_for_a_check() {
    export STUB_SLEEP=3; passed b; mg a > out-a & local p=$!; until_checking; out=$(mg b); is "exit" $? 0
    is "in before the one being checked" "$(subjects origin/main)" "Merge b,base"; wait $p; is "the other: exit" $? 0
    is "then the other" "$(subjects origin/main)" "Merge a,Merge b,base"
}
case_check_after() {
    local a b; passed a; passed b; mg a > /dev/null; a=$(at main); mg b > /dev/null; b=$(at main)
    out=$(mc "$a"); is "exit" $? 0; has "the newest merge speaks for it" "$out" "${b:0:10} on main builds and passes"; is "one build" "$(checks)" 1
    out=$(mc "$b"); is "the next: exit" $? 0; is "the next: no build" "$(checks)" 1
    out=$(mc "$a" 'com.x.*'); is "patterns of its own: a build" "$(checks)" 2
    out=$(mc nowhere); is "no such commit" $? 64; out=$(mc); is "no commit" $? 64
}
case_check_after_finds_who_broke_it() {
    local a one b two; git checkout -q -b bad2 main; echo x > bad2; git add -A; git commit -qm bad2; git checkout -q main
    for b in a bad b bad2; do passed $b; done
    mg a > /dev/null; a=$(at main); mg bad > /dev/null; one=$(at main); mg b > /dev/null; b=$(at main); mg bad2 > /dev/null; two=$(at main)
    out=$(mc "$a"); is "before it: exit" $? 0; has "before it: says so" "$out" "${a:0:10} is fine. A later merge"
    out=$(mc "$one"); is "it: exit" $? 1; has "it: says so" "$out" "${one:0:10} is pushed and BROKE this on main:"; has "it: names it" "$out" "FAILED bad"
    out=$(mc "$b"); is "after it: exit" $? 0; has "after it: says so" "$out" "${b:0:10} broke nothing. This failed on main before it:"
    out=$(mc "$two"); is "a second one: exit" $? 1; is "a second one: names its own first" "$(sed -n 2,3p <<< "$out" | grep -c .)" 2
    has "a second one: its own" "$(sed -n 2p <<< "$out")" "FAILED bad2"
    git checkout -q -b repair main; git rm -q bad bad2; git commit -qm repair; git checkout -q main; out=$(mg repair); is "the repair: exit" $? 0
    out=$(mc "$one"); is "after the repair: exit" $? 0; has "after the repair: says so" "$out" "which holds it, builds and passes"
}
case_repairs_get_in_one_at_a_time() {
    local b; git checkout -q -b bad2 main; echo x > bad2; git add -A; git commit -qm bad2; git checkout -q main
    passed bad; passed bad2; mg bad > /dev/null; mg bad2 > /dev/null
    for b in bad bad2; do git checkout -q -b "fix-$b" main; git rm -q "$b"; echo > "fix-$b"; git add -A; git commit -qm "fix $b"; git checkout -q main; done
    out=$(mg fix-bad); is "the first: exit" $? 0; has "the first: says what is left" "$out" "fix-bad breaks nothing. This failed at"; is "the first: only that" "$(grep -c '^FAILED' <<< "$out")" 1
    git checkout -q -b bad3 main; echo x > bad3; git add -A; git commit -qm bad3; git checkout -q main
    git checkout -q -b step main; echo > step; git add -A; git commit -qm step; git checkout -q main
    out=$(mg step); is "a build step beside the old one: exit" $? 1; has "names the step" "$out" ":x:step"
    out=$(mg bad3); is "a new failure beside the old one: exit" $? 1; has "names it" "$out" "FAILED bad3"
    out=$(mg fix-bad2); is "the second: exit" $? 0; is "the second: all pass" "$(grep -c '^FAILED' <<< "$out")" 0
}
case_check_after_a_build_that_breaks() {
    local b; for b in broken quiet; do git checkout -q -b "$b" main; echo one > "$b"; git add -A; git commit -qm "$b"; git checkout -q main; done
    passed broken; mg broken > /dev/null; out=$(mc "$(at main)"); is "exit" $? 1; has "names the error" "$out" "X.java:1: error: one"
    git checkout -q -b more main; echo two > broken; git commit -qam more; git checkout -q main; passed more; mg more > /dev/null
    out=$(mc "$(at main)"); is "another error in its place: exit" $? 1; has "another error: named" "$(sed -n 2p <<< "$out")" "error: two"
    git checkout -q -b mend main; git rm -q broken; git commit -qm mend; git checkout -q main; mg mend > /dev/null
    passed quiet; mg quiet > /dev/null; out=$(mc "$(at main)"); is "one that says nothing: exit" $? 1
    before=$(at main); out=$(mg a); is "before a push, a build that fails on both: exit" $? 1; is "before a push: not merged" "$(at main)" "$before"
    is "only passes are kept" "$(ls .git/merge-gated.checks | grep -c "$(at main)")" 0
}
case_two_passed_at_once() {
    passed a; passed b; mg a > out-a & local p=$!; mg b > out-b; is "one: exit" $? 0; wait $p; is "the other: exit" $? 0
    is "both pushed" "$(subjects origin/main | tr , '\n' | LC_ALL=C sort | paste -sd,)" "Merge a,Merge b,base"; is "checkout level" "$(at main)" "$(at origin/main)"
}
case_record_of_a_passed_run() {
    cp "$SCRIPTS/contract-tests.sh" scripts/real.sh; echo > scripts/check-translations.py; echo > scripts/check-docs.py
    local M=project-docs/active/restructure-2027-01-01 f; mkdir -p $M; for f in boundaries structure moves; do echo > $M/$f.py; done
    mkdir -p app/src/test/java/x; echo '@Test src/main/' > app/src/test/java/x/XTest.java; git add -A; git commit -qm more
    local record=.git/contract-passed
    echo new > new; out=$(scripts/real.sh); is "exit" $? 0; git add -A; git commit -qm new; is "before the commit" "$(cat "$record/$(git rev-parse 'HEAD^{tree}')")" tests
    is "the index is left alone" "$(git status --porcelain)" ""
    out=$(scripts/real.sh --build); out=$(scripts/real.sh); is "with the app, and that stays" "$(cat "$record/$(git rev-parse 'HEAD^{tree}')")" build
    echo 'import sys; sys.exit(1)' > scripts/check-docs.py; out=$(scripts/real.sh); is "one that fails: exit" $? 1; is "one that fails: none" "$(ls "$record" | wc -l)" 1
    echo 'open("made", "w")' > scripts/check-docs.py; out=$(scripts/real.sh); is "files that changed meanwhile: none" "$(ls "$record" | wc -l)" 1
}
case_conflict() {
    git config rerere.enabled true; git config rerere.autoupdate true
    mg c1 > /dev/null; before=$(at main); out=$(mg c2); is "exit" $? 2; has "names the file" "$out" "  shared"
    is "nothing merged" "$(at main)" "$before"; is "checkout clean" "$(git status --porcelain -uno)" ""
    git checkout -q c2; git merge -q main > /dev/null 2>&1; echo both > shared; git commit -qam resolved; git checkout -q main
    out=$(mg c2); is "resolved in the branch" $? 0
    out=$(mg a); is "the next is clean" $? 0
}
case_hold() {
    out=$(mg --no-push a); is "flag before the branch: exit" $? 0; is "kept here" "$(subjects main)" "Merge a,base"
    out=$(mg b); is "a later merge: exit" $? 0; has "is held with it" "$out" "asked to hold a"; is "origin untouched" "$(subjects origin/main)" base
    git push -q origin main; out=$(mg c1); is "after a push by hand" "$(subjects origin/main)" "Merge c1,Merge b,Merge a,base"
}
case_carries_earlier() {
    git merge -q --no-ff a -m "Merge a"; out=$(mg b); has "names what else went" "$out" "Merge a"
    is "both pushed" "$(subjects origin/main)" "Merge b,Merge a,base"
}
case_killed() {
    local s
    for s in TERM KILL; do
        before=$(at main); rm -f "$C/build/contract-tests.log"
        STUB_SLEEP=1 scripts/merge-gated.sh bad > out 2>&1 & local p=$!; until_checking; kill -$s $p; wait $p 2> /dev/null; sleep 1.2
        is "$s: nothing merged" "$(at main)" "$before"
    done
    touch "$(git -C "$C" rev-parse --absolute-git-dir)/index.lock"; echo x >> "$C/shared"
    out=$(mg b); is "the next one goes through" "$(subjects origin/main)" "Merge b,base"
}
case_moved_while_waiting() {
    export STUB_SLEEP=2; mg a > /dev/null & until_checking; mg b > out-b & local p=$!; sleep 0.7
    git update-ref refs/heads/b "$(git commit-tree -p b -m late 'b^{tree}')"; wait $p; is "exit" $? 4; is "not merged" "$(subjects main)" "Merge a,base"
}
case_origin_ahead() {
    git push -q origin a:main; out=$(mg b); is "exit" $? 0; is "starts from origin" "$(subjects origin/main)" "Merge b,a,base"; is "checkout level" "$(at main)" "$(at origin/main)"
}
case_diverged() {
    git push -q origin a:main; git commit -q --allow-empty -m mine; before=$(at main); out=$(mg b); is "exit" $? 1
    has "says so" "$out" "have diverged"; is "nothing merged" "$(at main)" "$before"
}
case_commit_here_during_checks() {
    export STUB_SLEEP=1; mg a > out-a & local p=$!; until_checking; git commit -q --allow-empty -m mine; wait $p; is "exit" $? 0
    is "the merge goes on top of it" "$(subjects main)" "Merge a,mine,base"; has "and is to be checked again" "$(cat out-a)" "scripts/merge-check.sh $(git rev-parse --short=10 main)"
}
case_push_refused() {
    printf '#!/bin/sh\nexit 1\n' > "$R.git/hooks/pre-receive"; chmod +x "$R.git/hooks/pre-receive"
    before=$(at main); out=$(mg a); is "exit" $? 1; has "says so" "$out" "push FAILED"; is "nothing merged" "$(at main)" "$before"
}
case_edits_in_the_checkout() {
    echo mine >> shared; out=$(mg a); is "elsewhere: exit" $? 0; is "elsewhere: edit kept" "$(tail -1 shared)" mine; is "elsewhere: merged" "$(subjects main)" "Merge a,base"
    out=$(mg c1); is "in the way: exit" $? 0; has "in the way: says so" "$out" "could not follow"; is "in the way: edit kept" "$(tail -1 shared)" mine
    is "in the way: origin has it" "$(subjects origin/main)" "Merge c1,Merge a,base"
    git checkout -q shared; out=$(mg b); is "cleared: level again" "$(subjects main)" "Merge b,Merge c1,Merge a,base"
}
case_drop_being_cut() {
    git tag -a v1.2.3-pre.1 -m drop -m "base: main $(at main)"; before=$(at main)
    out=$(cd scripts && ./merge-gated.sh a 2>&1); is "exit" $? 3; has "says what to do" "$out" "CUT_OK=1"; is "nothing merged" "$(at main)" "$before"
    out=$(CUT_OK=1 mg a); is "with the developer's yes" $? 0
    git push -q origin v1.2.3-pre.1; out=$(mg b); is "once published" $? 0
    git tag -a v1.2.3-pre.2 -m drop -m "base: main $(at main)"; git push -q origin main:refs/heads/cut/v1.2.3-pre.2
    out=$(mg c1); is "once it is being built" $? 0
}
case_drop_cut_during_checks() {
    export STUB_SLEEP=1; before=$(at main); mg a > out-a & local p=$!; until_checking
    git tag -a v1.2.3-pre.1 -m drop -m "base: main $(at main)"; wait $p; is "exit" $? 3
    is "nothing merged" "$(at main)" "$before"; is "origin untouched" "$(at origin/main)" "$before"
}
case_hold_outlives_another_branch() {
    git branch dev; git push -q origin dev; git worktree add -q ../dev dev
    mg --no-push a > /dev/null; out=$(../dev/scripts/merge-gated.sh b 2>&1); is "dev: exit" $? 0; is "dev: pushed" "$(subjects origin/dev)" "Merge b,base"
    out=$(mg c1); has "main still holds a" "$out" "asked to hold a"; is "origin's main untouched" "$(subjects origin/main)" base
}
case_no_python() {
    mkdir ../bin; local t; for t in bash git sed basename dirname timeout; do ln -s "$(command -v $t)" ../bin/; done
    out=$(PATH=$PWD/../bin timeout 5 scripts/merge-gated.sh a 2>&1); is "exit" $? 64; has "says what is missing" "$out" "python3 is missing"
}
case_into_itself() {
    git worktree add -q ../wa a; before=$(at main); out=$(../wa/scripts/merge-gated.sh a 2>&1); is "exit" $? 64
    has "says where to run it" "$out" "Run the script of the checkout it goes into"; is "nothing merged" "$(at main)" "$before"
}
case_review_stamp() {
    git config claude.mainBranch main; git config --add claude.noReviewBranch b
    export CX_STATE=$T/$CASE/cx; mkdir -p "$CX_STATE/stamps"; before=$(at main)
    out=$(mg a); is "none: exit" $? 5; is "none: nothing merged" "$(at main)" "$before"
    echo '{"kind": "review", "verdict": "fix-first"}' > "$CX_STATE/stamps/$(at a)"; out=$(mg a); is "fix-first: exit" $? 5
    echo '{"kind": "review", "verdict": "merge"}' > "$CX_STATE/stamps/$(at a)"; out=$(mg a); is "merge: exit" $? 0
    out=$(mg b); is "a branch that needs none" $? 0
}
started() { cat gh-calls 2> /dev/null | grep -c '^workflow run unit_tests.yml .*--ref main$'; rm -f gh-calls; }
case_suite_in_ci() {
    out=$(mg a); is "not the main working branch: none started" "$(started)" 0
    git config claude.mainBranch main; git config claude.noReviewBranch b
    out=$(mg --no-push b); is "not pushed: none started" "$(started)" 0
    git push -q origin main; git config --add claude.noReviewBranch c1
    out=$(mg c1); is "exit" $? 0; has "says so" "$out" "started CI's unit tests and lint on main"; is "started" "$(started)" 1
}
case_suite_start() {
    local s=scripts/unit-tests-start.sh
    out=$(GH_RUN="completed 239" $s main); is "a run under 4 hours old" "$(started)$out" 0
    out=$(GH_RUN="completed 240" $s main); is "4 hours old" "$(started)" 1
    out=$(GH_RUN="in_progress 500" $s main); is "one still going" "$(started)$out" 0
    out=$(GH_RUN="completed 60" SUITE_EVERY_HOURS=1 $s main); is "another interval" "$(started)" 1
    out=$(GH_RUN=fail $s main); is "GitHub unreachable: exit" $? 0; is "GitHub unreachable: none started" "$(started)" 0; has "GitHub unreachable: says so" "$out" "could not ask"
}
case_full_suite() {
    local s=scripts/full-suite.sh
    git checkout -q a; out=$($s 2>&1); is "no main working branch named: exit" $? 0
    git config claude.mainBranch main; out=$($s 2>&1); is "unmerged: exit" $? 5; has "unmerged: says why" "$out" "CI runs the suite after the merge"
    out=$(EARLY=1 $s 2>&1); is "EARLY=1: exit" $? 0; has "EARLY=1: it ran" "$(cat build/full-suite.log)" "testDebugUnitTest --continue"
    git checkout -q -b new main; out=$($s 2>&1); is "merged: exit" $? 0
    echo edit >> shared; out=$($s 2>&1); is "edits before the first commit: exit" $? 5; git checkout -q shared
    git checkout -q main; echo edit >> shared; out=$($s 2>&1); is "edits on the main working branch: exit" $? 0; git checkout -q shared
    git checkout -q b; git config --add claude.noReviewBranch b; out=$($s 2>&1); is "a branch that needs no review: exit" $? 0
}
case_detached() { git checkout -q --detach; out=$(mg a); is "exit" $? 64; is "no branch called HEAD" "$(git ls-remote origin refs/heads/HEAD)" ""; }

cases=$(declare -F | sed -n 's/^declare -f case_//p')
pids=
for c in $cases; do (CASE=$c; setup "$c"; "case_$c"; exit $bad) > "$T/$c.log" 2>&1 & pids="$pids $!"; done
fail=0; for p in $pids; do wait "$p" || fail=1; done
for c in $cases; do cat "$T/$c.log"; done
[ $fail = 0 ] && echo "all passed" || echo "FAILED"
exit $fail
