#!/usr/bin/env bash
# Cases for scripts/merge-gated.sh, in throwaway repos with a stub for the checks: no Gradle, no
# network. Each case has its own repo, so they run side by side.
#   scripts/test_merge_gated.sh
set -u
SCRIPTS=$(cd "$(dirname "$0")" && pwd)
T=$(mktemp -d); trap 'rm -rf "$T"' EXIT
export GIT_AUTHOR_NAME=t GIT_AUTHOR_EMAIL=t@t GIT_COMMITTER_NAME=t GIT_COMMITTER_EMAIL=t@t
export GIT_CONFIG_GLOBAL=/dev/null GIT_CONFIG_SYSTEM=/dev/null

setup() { # a repo on `main` with an origin and the branches a, b (own files) and c1, c2 (one file)
    R=$T/$1; mkdir -p "$R/scripts"; git init -q -b main "$R"; git init -q --bare "$R.git"; cd "$R" || exit 1
    cp "$SCRIPTS/merge-gated.sh" scripts/
    # The stub fails when the tree holds a file "bad", and when the tree changes while it runs.
    cat > scripts/contract-tests.sh <<'S'
#!/usr/bin/env bash
cd "$(dirname "$0")/.." || exit 1
mkdir -p build; head=$(git rev-parse HEAD); echo "check $head" | tee -a build/contract-tests.log
sleep "${STUB_SLEEP:-0}"
[ "$(git rev-parse HEAD)" = "$head" ] || { echo "the tree moved under the build"; exit 1; }
[ ! -e bad ]
S
    printf '#!/bin/sh\necho none\n' > scripts/unit-tests-status.sh
    chmod +x scripts/*.sh; echo build > .gitignore; echo 0 > shared; git add -A; git commit -qm base
    local b; for b in a b bad; do git checkout -q -b "$b" main; echo "$b" > "$b"; git add -A; git commit -qm "$b"; done
    for b in c1 c2; do git checkout -q -b "$b" main; echo "$b" > shared; git commit -qam "$b"; done
    git checkout -q main; git remote add origin "$R.git"; git push -q origin main; git fetch -q
}
bad=0
is() { if [ "$2" = "$3" ]; then echo "ok   $CASE: $1"; else echo "FAIL $CASE: $1: wanted '$3', got '$2'"; bad=1; fi; }
has() { case "$2" in *"$3"*) echo "ok   $CASE: $1" ;; *) echo "FAIL $CASE: $1: no '$3' in: $2"; bad=1 ;; esac; }
at() { git rev-parse "$1"; }
subjects() { git log --first-parent --format=%s "$1" | paste -sd,; }
mg() { scripts/merge-gated.sh "$@" 2>&1; }
until_checking() { local i; for i in $(seq 100); do grep -q check build/contract-tests.log 2> /dev/null && return; sleep 0.05; done; }

case_push() {
    out=$(mg a); is "exit" $? 0; is "origin has it" "$(subjects origin/main)" "Merge a,base"
    out=$(mg a); is "again: exit" $? 0; has "again: nothing to do" "$out" "already in main"
}
case_two_at_once() {
    export STUB_SLEEP=1; mg a > out-a & local p=$!; until_checking; mg b > out-b; is "second exit" $? 0
    wait $p; is "first exit" $? 0; has "the second says whom it waits for" "$(cat out-b)" "waits for the merge of a"
    is "both pushed" "$(subjects origin/main)" "Merge b,Merge a,base"
}
case_failed_check() {
    before=$(at main); out=$(mg bad); is "exit" $? 1; is "merge taken out" "$(at main)" "$before"
    is "origin untouched" "$(at origin/main)" "$before"; is "log kept" "$(ls build/merge-failed-bad.log)" build/merge-failed-bad.log
    out=$(mg a); is "the next merge is clean" "$(subjects origin/main)" "Merge a,base"
}
case_conflict() {
    mg c1 > /dev/null; before=$(at main); out=$(mg c2); is "exit" $? 2; has "names the file" "$out" "  shared"
    is "nothing merged" "$(at main)" "$before"; is "tree clean" "$(git status --porcelain -uno)" ""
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
case_terminated() {
    before=$(at main); export STUB_SLEEP=2; scripts/merge-gated.sh a > out-a 2>&1 & local p=$!; until_checking; kill -TERM $p; wait $p
    is "exit" $? 143; is "merge taken out" "$(at main)" "$before"; is "no note left" "$(ls .git/merge-gated.owner 2> /dev/null)" ""
}
case_killed() {
    export STUB_SLEEP=1; scripts/merge-gated.sh a > out-a 2>&1 & local p=$!; until_checking; kill -KILL $p; wait $p 2> /dev/null; sleep 1.2
    is "left behind" "$(subjects main)" "Merge a,base"; out=$(mg b); has "the next run takes it out" "$out" "took the merge of a out"
    is "only the checked one is pushed" "$(subjects origin/main)" "Merge b,base"
}
case_moved_while_waiting() {
    export STUB_SLEEP=2; mg a > /dev/null & until_checking; mg b > out-b & local p=$!; sleep 0.7
    git update-ref refs/heads/b "$(git commit-tree -p b -m late 'b^{tree}')"; wait $p; is "exit" $? 4; is "not merged" "$(subjects main)" "Merge a,base"
}
case_origin_ahead() {
    git push -q origin a:main; out=$(mg b); is "exit" $? 0; is "levels first" "$(git log --first-parent --format=%s origin/main | paste -sd,)" "Merge b,a,base"
}
case_diverged() {
    git push -q origin a:main; git commit -q --allow-empty -m mine; before=$(at main); out=$(mg b); is "exit" $? 1
    has "says so" "$out" "cannot fast-forward"; is "nothing merged" "$(at main)" "$before"
}
case_push_refused() {
    printf '#!/bin/sh\nexit 1\n' > "$R.git/hooks/pre-receive"; chmod +x "$R.git/hooks/pre-receive"
    before=$(at main); out=$(mg a); is "exit" $? 1; has "says so" "$out" "push FAILED"; is "merge taken out" "$(at main)" "$before"
}
case_dirty() { echo x >> shared; out=$(mg a); is "exit" $? 64; is "edit kept" "$(git diff --name-only)" shared; is "not merged" "$(subjects main)" base; }

cases=$(declare -F | sed -n 's/^declare -f case_//p')
for c in $cases; do (CASE=$c; setup "$c"; "case_$c"; exit $bad) > "$T/$c.log" 2>&1 & pids="${pids:-} $!"; done
fail=0; for p in $pids; do wait "$p" || fail=1; done
for c in $cases; do cat "$T/$c.log"; done
[ $fail = 0 ] && echo "all passed" || echo "FAILED"
exit $fail
