#!/usr/bin/env bash
# Cases for scripts/cut-prerelease.sh, in throwaway repos with a pretend GitHub, phone and Gradle: no network, no
# device. Each case has its own repo, so they run side by side.
#   scripts/test_cut_prerelease.sh [case ...]
set -u
SCRIPTS=$(cd "$(dirname "$0")" && pwd)
T=$(mktemp -d); trap 'rm -rf "$T"' EXIT
export GIT_AUTHOR_NAME=t GIT_AUTHOR_EMAIL=t@t GIT_COMMITTER_NAME=t GIT_COMMITTER_EMAIL=t@t
export GIT_CONFIG_GLOBAL=/dev/null GIT_CONFIG_SYSTEM=/dev/null CUT_POLL_SECONDS=0
mkdir "$T/bin"; export PATH=$T/bin:$PATH AD=$T/bin/ad RELEASE_KEYSTORE=$T/no-key

# GitHub: its state is $GH/state.json, every change is a line in $GH/calls. What a run comes to is in $GH/build
# and $GH/suite; a line in $GH/refuse makes the call that holds it fail once; with $GH/immutable, what is published
# from then on is immutable.
cat > "$T/bin/gh" <<'PY'
#!/usr/bin/env python3
import fcntl, json, os, subprocess, sys
root = os.environ["GH"]; a = sys.argv[1:]
lock = open(root + "/lock", "w"); fcntl.flock(lock, fcntl.LOCK_EX)
path = root + "/state.json"
S = json.load(open(path)) if os.path.exists(path) else {"releases": [], "runs": []}
def read(name, default):
    try: return open(f"{root}/{name}").read().strip()
    except OSError: return default
def opt(name): return a[a.index(name) + 1] if name in a else None
def out(value):
    r = subprocess.run(["jq", "-r", opt("--jq")], input=json.dumps(value), capture_output=True, text=True)
    sys.stderr.write(r.stderr); sys.stdout.write(r.stdout); sys.exit(r.returncode)
line = " ".join(a)
refuse = read("refuse", "")
if refuse and refuse in line:
    os.remove(root + "/refuse"); sys.exit("HTTP 503")
what = " ".join(a[:2])
def attach(run): # a green run leaves its APKs on the releases it was started for
    if run["conclusion"] == "success":
        for r in S["releases"]:
            if r["tagName"] in run["tags"]: r["assets"] = [{"name": "app.apk"}, {"name": "app_sha256sums"}]
rel = next((r for r in S["releases"] if len(a) > 2 and r["tagName"] == a[2]), None)
if what == "release view":
    if rel is None: sys.exit("release not found")
    out(rel)
if what == "release list": out(S["releases"])
if what == "run list": out([r for r in S["runs"] if r["workflow"] == opt("--workflow")][::-1])
open(root + "/calls", "a").write(line.split(" --repo")[0] + (" draft=false" if "--draft=false" in a else "") + "\n")
if what == "release create":
    S["releases"].append({"tagName": a[2], "isDraft": "--draft" in a, "isPrerelease": True, "isImmutable": False, "createdAt": f"{len(S['releases']):04}",
                          "body": open(opt("--notes-file")).read(), "targetCommitish": opt("--target"), "assets": []})
elif what == "release edit":
    if "--draft" in a and rel["isImmutable"]: sys.exit("HTTP 422: state cannot be changed when release is immutable")
    if "--draft=false" in a: rel.update(isDraft=False, isImmutable=os.path.exists(root + "/immutable"))
    if "--draft" in a: rel["isDraft"] = True
    if opt("--target"): rel["targetCommitish"] = opt("--target")
elif what == "release delete": S["releases"].remove(rel)
elif what == "workflow run" and a[2] == "unit_tests.yml": open(root + "/suite-now", "w").write(read("suite", "green"))
elif what == "workflow run":
    result = read("build", "success")
    tags = next(x[12:] for x in a if x.startswith("release_tag="))
    S["runs"].append({"tags": [t.split("=")[0] for t in tags.split()], "databaseId": 100 + len(S["runs"]), "workflow": a[2], "displayTitle": next(x[6:] for x in a if x.startswith("label=")),
                      "status": "in_progress" if result == "running" else "completed", "conclusion": result})
    attach(S["runs"][-1])
elif what in ("run rerun", "run cancel"):
    run = next(r for r in S["runs"] if str(r["databaseId"]) == a[2])
    run.update(status="completed", conclusion="cancelled" if a[1] == "cancel" else read("build", "success"))
    attach(run)
else: sys.exit("no such call here: " + line)
json.dump(S, open(path, "w"))
PY
cat > "$T/bin/gradle-slot" <<'S'
#!/usr/bin/env bash
echo "$*" >> "$GH/gradle"
case "$*" in
    *lintDebug*) [ ! -e "$GH/lint-stuck" ] || { printf '* What went wrong:\nTimeout waiting to lock\n\n* Try:\n> --scan\n' >&2; exit 1; }
        [ ! -e "$GH/lint-red" ] || { for m in app host/loader; do mkdir -p "$m/build/reports"; echo "$PWD/$m/A.java:3: Error: no such thing [Bad]" > "$m/build/reports/lint-results-debug.txt"; done; exit 1; } ;;
    *assembleStaging*) mkdir -p app/build/outputs/apk/staging; echo "$TERMUX_APP_VERSION_NAME" > app/build/outputs/apk/staging/termux-app_apt-android-7-staging_arm64-v8a.apk ;;
esac
S
printf '#!/bin/sh\necho "ad $*" >> "$GH/phone"\n' > "$AD"
chmod +x "$T/bin/"*

gradle() { printf 'android {\n        applicationId "%s"\n\n        minSdk\n        targetSdk\n        versionCode\n\n        versionName "%s"\n}\n' "$1" "$2" > app/build.gradle; }
notes() { printf '## Highlights\n- %s\n\n## New\n- %s\n' "$1" "$1" > project-docs/prerelease-notes.md; }
on() { # <branch> <file> <text>: a commit there, on origin too
    git checkout -q "$1"; mkdir -p "$(dirname "$2")"; printf '%s\n' "$3" > "$2"; git add -A; git commit -qm "$1: $2"; git push -q origin "$1"; git checkout -q v2
}
setup() { # the working branch v2, pre and the three edition branches, all on origin
    R=$T/$1/repo; export GH=$T/$1/gh; mkdir -p "$R/scripts" "$GH"; git init -q -b v2 "$R"; git init -q --bare "$R.git"; cd "$R" || exit 1
    cp "$SCRIPTS/cut-prerelease.sh" scripts/
    printf '#!/bin/sh\n[ ! -e "$GH/no-answer" ] || { rm "$GH/no-answer"; echo none; exit; }\ncat "$GH/suite-now" 2>/dev/null || echo none\n' > scripts/unit-tests-status.sh
    printf '#!/bin/sh\necho "driver $*" >> "$GH/phone"; [ "$1" != smoke ] || [ ! -e "$GH/phone-bad" ] || { echo "FAIL drawer opens"; exit 1; }\n' > scripts/app-driver.sh
    chmod +x scripts/*.sh; mkdir -p app/src docs/en project-docs .github/workflows
    echo lineage > app/release-lineage.bin; printf '.claude\napp/build/\n' > .gitignore; gradle com.termux 1.0.0; notes first
    printf 'title\n\nabout\n\nend\n' > README.md; echo guide > docs/en/Guide.md; echo plain > app/src/Code.java; echo ci > .github/workflows/ci.yml
    git add -A; git commit -qm base; git remote add origin "$R.git"; git branch pre; git config claude.mainBranch v2
    local b id; for b in nix-edition:com.termux.launcher.nix io-vaj-package:io.vaj.tl trmx-edition:io.trmx.tl; do
        id=${b#*:}; git checkout -q -b "${b%%:*}" v2; gradle "$id" 1.0.0; echo "$id" > "app/src/$id.java"
        printf 'title\n\nabout %s\n\nend\n' "$id" > README.md; echo "ci $id" > .github/workflows/ci.yml; git add -A; git commit -qm "$id"
    done
    git checkout -q v2; git push -q origin --all; git fetch -q
}
bad=0
is() { if [ "$2" = "$3" ]; then echo "ok   $CASE: $1"; else echo "FAIL $CASE: $1: wanted '$3', got '$2'"; bad=1; fi; }
has() { case "$2" in *"$3"*) echo "ok   $CASE: $1" ;; *) echo "FAIL $CASE: $1: no '$3' in: $2"; bad=1 ;; esac; }
hasnt() { case "$2" in *"$3"*) echo "FAIL $CASE: $1: '$3' in: $2"; bad=1 ;; *) echo "ok   $CASE: $1" ;; esac; }
cut() { scripts/cut-prerelease.sh "$@" 2>&1; }
code() { sed -nE "s/^Nothing was pushed\..* $1 ([0-9a-f]{8}).*/$1 \1/p" <<<"$2"; } # <option> <a trial's output>
refs() { git ls-remote origin | command cut -f2 | grep -v '\^{}' | sort | tr '\n' ' '; }
out_now() { jq -r '[.releases[] | select(.isDraft | not) | .tagName] | sort | join(" ")' "$GH/state.json" 2>/dev/null; }
drafts() { jq -r '[.releases[] | select(.isDraft) | .tagName] | sort | join(" ")' "$GH/state.json" 2>/dev/null; }
published() { grep 'draft=false' "$GH/calls" | command cut -d' ' -f3 | tr '\n' ' '; }
times() { grep -c -- "$1" "$2" 2>/dev/null || true; }
first_drop() { # 1.1.0-pre.1 is out on every edition, and the notes are on to the next
    local o; o=$(cut 1.1.0-pre.1)
    # shellcheck disable=SC2046  # an option and its code
    o=$(cut --publish $(code --edition-diff-ok "$o") $(code --installs-ok "$o") 1.1.0-pre.1) || { echo "FAIL $CASE: the first drop: $o"; exit 1; }
    rm -f "$GH/calls" "$GH/phone" "$GH/gradle" "$GH/suite-now"
    notes second; git commit -qam "notes"; git push -q origin v2
}

case_the_switch_to_the_release_key() {
    git rm -q app/release-lineage.bin; git commit -qm "no key"; git push -q origin v2; before=$(refs)
    for m in "" --prepare --publish; do
        # shellcheck disable=SC2086
        o=$(cut $m 1.1.0-pre.1); is "no key, ${m:-trial}: exit" $? 1; has "no key, ${m:-trial}: asks the developer" "$o" "ask the developer"
    done
    is "no key: origin untouched" "$(refs)" "$before"; is "no key: nothing cut" "$(git tag -l)$(git config --get-regexp cutprerelease)" ""; is "no key: no work done" "$(cat "$GH/gradle" "$GH/calls" 2>/dev/null)" ""
    hasnt "Nix is not asked about it" "$(cut --only nix 1.1.0-pre.1)" "ask the developer"; cut --discard 1.1.0-pre.1 > /dev/null
    o=$(cut --test-key-ok 1.1.0-pre.1); is "on their word: exit" $? 0; has "on their word: said" "$o" "public test key once more"; has "on their word: the next command has it" "$o" " --test-key-ok "
    # shellcheck disable=SC2046
    o=$(cut --publish --test-key-ok $(code --edition-diff-ok "$o") $(code --installs-ok "$o") 1.1.0-pre.1); is "on their word: published" "$?$(out_now)" "0nix-v1.1.0-pre.1 trmx-v1.1.0-pre.1 v1.1.0-pre.1 vaj-v1.1.0-pre.1"
    notes second; git commit -qam notes; git push -q origin v2; o=$(cut 1.1.0-pre.2); is "the word was for one drop: exit" $? 1
    echo lineage > app/release-lineage.bin; notes third; git add -A; git commit -qm key; git push -q origin v2
    o=$(cut 1.1.0-pre.2); is "first with the key, trial: exit" $? 0; has "first with the key, trial: says what comes" "$o" "checks to make before --publish"
    before=$(refs); o=$(cut --publish 1.1.0-pre.2); is "first with the key, unprepared: exit" $? 1; is "first with the key, unprepared: origin untouched" "$(refs)" "$before"
    o=$(cut --prepare 1.1.0-pre.2); is "first with the key, prepare: exit" $? 0; has "first with the key, prepare: the checks" "$o" "Obtainium"
    has "their APK is a draft now" " $(drafts) " " $(sed -n 's/.*gh release download \(v[^ ]*\) .*/\1/p' <<<"$o") "; has "Trmx too" "$o" "trmx-v1.1.0-pre.2: its APK over trmx-v1.1.0-pre.1"; has "not on the release phone" "$o" "Not on htc"
    k=$(sed -n 's/^Then --publish with \(--key-ok [0-9a-f]*\)$/\1/p' <<<"$o")
    o=$(cut --publish 1.1.0-pre.2); is "first with the key, unchecked: exit" $? 1; hasnt "first with the key, unchecked: no tag" "$(refs)" "refs/tags/v1.1.0-pre.2"
    # shellcheck disable=SC2086
    o=$(cut --publish $k 1.1.0-pre.2); is "first with the key, checked: exit" $? 0
    notes fourth; git commit -qam notes; git push -q origin v2; o=$(cut 1.1.0-pre.3); is "the one after: exit" $? 0; hasnt "the one after: nothing more to check" "$o" "release key"
}

case_the_phone_after_the_release_key() {
    printf '#!/bin/sh\necho "sign $*" >> "$GH/phone"; [ ! -e "$GH/sign-bad" ] || exit 1; echo signed >> "$1"\n' > scripts/sign-apk.sh; chmod +x scripts/sign-apk.sh
    git add -A; git commit -qm sign; git push -q origin v2; first_drop
    phone() { grep -E "^(sign|driver update)" "$GH/phone" | sed "s#$PWD/##g" | tr '\n' ' '; }
    echo a > app/src/Code.java; git commit -qam a; git push -q origin v2; o=$(cut --publish 1.1.0-pre.2)
    is "no key here: Gradle's own build" "$(phone)" "driver update .claude/worktrees/pre/app/build/outputs/apk/staging/termux-app_apt-android-7-staging_arm64-v8a.apk "
    export RELEASE_KEYSTORE=$GH/key; echo key > "$RELEASE_KEYSTORE"; rm "$GH/phone"
    echo b > app/src/Code.java; notes third; git commit -qam b; git push -q origin v2; o=$(cut --publish 1.1.0-pre.3); is "with the key: exit" $? 0
    is "with the key: a signed copy" "$(phone)" "sign .claude/worktrees/cut-phone.apk driver update .claude/worktrees/cut-phone.apk "
    hasnt "Gradle's build was left alone" "$(cat .claude/worktrees/pre/app/build/outputs/apk/staging/*.apk)" signed
    is "the copy is gone" "$(ls .claude/worktrees/cut-phone.apk 2>/dev/null)" ""
    touch "$GH/sign-bad"; echo c > app/src/Code.java; notes fourth; git commit -qam c; git push -q origin v2; before=$(git ls-remote --tags origin)
    o=$(cut --publish 1.1.0-pre.4); is "no signature: exit" $? 1; has "no signature: says so" "$o" "signing the staging build failed"
    is "no signature: nothing tagged" "$(git ls-remote --tags origin)" "$before"
}

case_first_drop_and_the_next() {
    before=$(refs); o=$(cut 1.1.0-pre.1); is "trial: exit" $? 0
    is "trial: origin untouched" "$(refs)" "$before"; is "trial: GitHub untouched" "$(cat "$GH/calls" 2>/dev/null)" ""; is "trial: lint ran" "$(times lintDebug "$GH/gradle")" 1
    has "trial: asks for a reading" "$o" "--edition-diff-ok"; has "trial: asks for the installs" "$o" "first drop this is"
    e=$(code --edition-diff-ok "$o"); i=$(code --installs-ok "$o")
    o=$(cut --publish 1.1.0-pre.1); is "without the codes: exit" $? 1; is "without the codes: origin untouched" "$(refs)" "$before"
    # shellcheck disable=SC2086
    o=$(cut --publish $e $i 1.1.0-pre.1); is "publish: exit" $? 0
    is "the plain one last" "$(published)" "nix-v1.1.0-pre.1 vaj-v1.1.0-pre.1 trmx-v1.1.0-pre.1 v1.1.0-pre.1 "
    is "origin has the tags and no candidates" "$(refs)" "refs/heads/io-vaj-package refs/heads/nix-edition refs/heads/pre refs/heads/trmx-edition refs/heads/v2 refs/tags/nix-v1.1.0-pre.1 refs/tags/trmx-v1.1.0-pre.1 refs/tags/v1.1.0-pre.1 refs/tags/vaj-v1.1.0-pre.1 "
    is "pre is out" "$(git rev-parse origin/pre)" "$(git rev-parse 'v1.1.0-pre.1^{commit}')"; is "lint ran once" "$(times lintDebug "$GH/gradle")" 1
    has "the phone got this drop" "$(cat .claude/worktrees/pre/app/build/outputs/apk/staging/*.apk)" "1.1.0-pre.1+dev."; has "and was given back" "$(tail -1 "$GH/phone")" "driver done"
    is "Trmx kept its identity" "$(git show trmx-v1.1.0-pre.1:app/build.gradle | tr -d ' \n')" 'android{applicationId"io.trmx.tl"minSdktargetSdkversionCodeversionName"1.1.0-pre.1"}'
    notes second; echo more > app/src/Code.java; git commit -qam more; git push -q origin v2
    o=$(cut --publish 1.1.0-pre.2); is "next: exit" $? 0; hasnt "next: nothing to ask" "$o" "-ok "
    is "next: only it is out" "$(out_now)" "nix-v1.1.0-pre.2 trmx-v1.1.0-pre.2 v1.1.0-pre.2 vaj-v1.1.0-pre.2"
    is "next: the one before is a draft" "$(drafts)" "nix-v1.1.0-pre.1 trmx-v1.1.0-pre.1 v1.1.0-pre.1 vaj-v1.1.0-pre.1"
    o=$(cut --publish 1.1.0-pre.2); is "again: exit" $? 1; has "again: says why" "$o" "never reused"
}
case_what_settles_itself() {
    first_drop
    printf 'new title\n\nabout everyone\n\nend\n' > README.md; echo "ci 2" > .github/workflows/ci.yml; git commit -qam docs; git push -q origin v2
    on nix-edition docs/en/Guide.md "guide for nix"
    o=$(cut 1.1.0-pre.2); is "exit" $? 0; hasnt "documentation is not asked about" "$o" "--edition-diff-ok"; has "but told" "$o" "guide pages differ"
    is "README: the edition's words, and the rest" "$(git show nix-v1.1.0-pre.2:README.md | tr '\n' ' ')" "new title  about com.termux.launcher.nix  end "
    is ".github: pre's" "$(git show nix-v1.1.0-pre.2:.github/workflows/ci.yml)" "ci 2"
}
case_an_edition_changed() {
    first_drop; on nix-edition app/src/com.termux.launcher.nix.java "nix two"
    o=$(cut 1.1.0-pre.2); is "exit" $? 0; has "shows the line" "$o" "> +nix two"; e=$(code --edition-diff-ok "$o"); before=$(refs)
    o=$(cut --publish --edition-diff-ok 00000000 1.1.0-pre.2); is "a made-up code: exit" $? 1; is "a made-up code: origin untouched" "$(refs)" "$before"
    cut --discard 1.1.0-pre.2 > /dev/null; on nix-edition app/src/com.termux.launcher.nix.java "nix three"; before=$(refs)
    # shellcheck disable=SC2086
    o=$(cut --publish $e 1.1.0-pre.2); is "changed since it was read: exit" $? 1; has "says so" "$o" "changed since"; is "origin untouched" "$(refs)" "$before"
}
case_installs_changed() {
    first_drop; on v2 app/src/main/java/com/termux/app/TermuxInstaller.java "x"; o=$(cut 1.1.0-pre.2)
    has "names the file" "$o" "TermuxInstaller.java"; [ -n "$(code --installs-ok "$o")" ]; is "gives a code" $? 0
}
case_conflicts_are_told_together() {
    first_drop; on nix-edition app/src/Code.java nix; on trmx-edition app/src/Code.java trmx; on v2 app/src/Code.java other; touch "$GH/lint-red"
    o=$(cut 1.1.0-pre.2); is "exit" $? 1; has "nix" "$o" "pre-nix conflicts"; has "trmx" "$o" "pre-trmx conflicts"; has "lint too" "$o" "app/A.java:3: Error: no such thing"; has "lint of a module inside another" "$o" "host/loader/A.java:3: Error: no such thing"
    has "sums up" "$o" "pre-nix pre-trmx lint first"
    rm "$GH/lint-red"; for w in pre-nix pre-trmx; do (cd .claude/worktrees/$w && echo "$w" > app/src/Code.java && git add -A && git commit -q --no-edit); done
    o=$(cut 1.1.0-pre.2); is "resolved: exit" $? 0; has "resolved: asks for a reading" "$o" "--edition-diff-ok"
}
case_lint() {
    first_drop; touch "$GH/lint-red"; before=$(refs)
    o=$(cut --publish 1.1.0-pre.2); is "red: exit" $? 1; is "red: origin untouched" "$(refs)" "$before"
    touch "$GH/lint-stuck"; o=$(cut 1.1.0-pre.2); is "Gradle fails: exit" $? 1; has "Gradle fails: says why" "$o" "Timeout waiting to lock"; hasnt "Gradle fails: not the last report" "$o" "no such thing"; rm "$GH/lint-stuck"
    echo green > "$GH/suite-now"; o=$(cut 1.1.0-pre.2); is "CI had it green already: exit" $? 0
    cut --discard 1.1.0-pre.2 > /dev/null; git worktree remove --force .claude/worktrees/pre; on pre app/src/Pull.java "a pull request"; o=$(cut 1.1.0-pre.2); is "work of pre's own is linted: exit" $? 1
}
case_build_fails_then_goes_on() {
    first_drop; echo failure > "$GH/build"
    o=$(cut --publish 1.1.0-pre.2); is "exit" $? 1; has "says so" "$o" "the APK build failed"; hasnt "no tag" "$(refs)" "tags/v1.1.0-pre.2"; is "nothing new is out" "$(out_now)" "nix-v1.1.0-pre.1 trmx-v1.1.0-pre.1 v1.1.0-pre.1 vaj-v1.1.0-pre.1"
    rm "$GH/build"; o=$(cut --publish 1.1.0-pre.2); is "again: exit" $? 0; is "again: only what failed" "$(times 'run rerun' "$GH/calls")" 1
    is "again: one run, four releases" "$(times 'workflow run attach' "$GH/calls") $(times 'release create' "$GH/calls")" "1 4"
}
case_a_draft_is_gone() {
    first_drop; cut --prepare 1.1.0-pre.2 > /dev/null; gh release delete vaj-v1.1.0-pre.2
    o=$(cut --publish 1.1.0-pre.2); is "exit" $? 0; is "built again" "$(times 'run rerun' "$GH/calls")" 1
    is "every one has its APKs" "$(jq '[.releases[] | select(.isDraft | not) | .assets | length] | min' "$GH/state.json")" 2
}
case_merges_go_on_after_prepare() {
    first_drop; cut --prepare 1.1.0-pre.2 > /dev/null; was=$(git rev-parse v1.1.0-pre.2 nix-v1.1.0-pre.2)
    on v2 app/src/Code.java later; on nix-edition app/src/com.termux.launcher.nix.java "nix later"; git worktree remove --force .claude/worktrees/pre-nix
    o=$(cut --publish 1.1.0-pre.2); is "exit" $? 0; has "says what is not in it" "$o" "v2 has 1 newer commits"
    is "what was prepared is out" "$(git ls-remote origin refs/tags/v1.1.0-pre.2 refs/tags/nix-v1.1.0-pre.2 | command cut -f1 | sort)" "$(sort <<<"$was")"
    is "nothing is built or tried twice" "$(times 'workflow run attach' "$GH/calls") $(times 'driver smoke' "$GH/phone")" "1 1"
}
case_only_one_edition() {
    first_drop; o=$(cut --only termux 1.1.0-pre.2); has "the next command keeps it" "$o" "--prepare --base v2 --only termux 1.1.0-pre.2"
    o=$(cut --publish --only termux 1.1.0-pre.2); is "exit" $? 0; is "only that one" "$(published)" "v1.1.0-pre.2 "
}
case_pre_in_the_main_checkout() {
    git checkout -q pre; o=$(cut 1.1.0-pre.1); is "exit" $? 0; has "cut" "$o" "--edition-diff-ok"
}
case_suite_red_while_waiting() {
    first_drop; echo "red url" > "$GH/suite"; echo running > "$GH/build"
    o=$(cut --publish 1.1.0-pre.2); is "exit" $? 1; has "says so" "$o" "CI is red"; is "the build is stopped" "$(times 'run cancel' "$GH/calls")" 1; hasnt "no tag" "$(refs)" "tags/v1.1.0-pre.2"
    o=$(cut --publish 1.1.0-pre.2); is "known red: exit" $? 1
}
case_phone_then_publish() {
    first_drop; touch "$GH/phone-bad"
    o=$(cut --prepare 1.1.0-pre.2); is "phone fails: exit" $? 1; has "says what" "$o" "FAIL drawer opens"; hasnt "no tag" "$(refs)" "tags/v1.1.0-pre.2"
    rm "$GH/phone-bad"; touch "$GH/no-answer"; o=$(cut --prepare 1.1.0-pre.2); is "prepare: exit" $? 0; hasnt "prepare: no tag" "$(refs)" "tags/v1.1.0-pre.2"; has "prepare: drafts" "$(drafts)" "v1.1.0-pre.2"
    n=$(times 'driver smoke' "$GH/phone"); o=$(cut --publish 1.1.0-pre.2); is "publish: exit" $? 0; is "publish: the phone is not asked again" "$(times 'driver smoke' "$GH/phone")" "$n"
    is "publish: one build" "$(times 'workflow run attach' "$GH/calls")" 1
}
case_immutable_releases() {
    first_drop; touch "$GH/immutable"
    for n in 2 3 4 5; do
        o=$(cut --publish 1.1.0-pre.$n); is "pre.$n: exit" $? 0
        [ $n != 2 ] || is "one from before the setting: a draft still" "$(drafts)" "nix-v1.1.0-pre.1 trmx-v1.1.0-pre.1 v1.1.0-pre.1 vaj-v1.1.0-pre.1"
        rm -f "$GH/suite-now"; notes "after $n"; git commit -qam "notes $n"; git push -q origin v2
    done
    is "this drop and two before it are out" "$(out_now)" "$(for e in nix-v trmx-v v vaj-v; do printf "${e}1.1.0-pre.%s " 3 4 5; done | sed 's/ $//')"
    is "no drafts left" "$(drafts)" ""; has "the tags stay" "$(refs)" "tags/v1.1.0-pre.2"
}
case_stopped_while_publishing() {
    first_drop; echo "release edit trmx-v1.1.0-pre.2 --repo PickleHik3/termux-launcher --draft=false" > "$GH/refuse"
    o=$(cut --publish 1.1.0-pre.2); is "exit" $? 1; has "the tags are out" "$(refs)" "tags/v1.1.0-pre.2"; hasnt "the plain one is not" "$(out_now)" " v1.1.0-pre.2"
    o=$(cut --prepare 1.1.0-pre.2); is "prepare is too late: exit" $? 1
    on v2 app/src/Code.java later; echo "red url" > "$GH/suite-now"; echo "release edit vaj-v1.1.0-pre.1 --repo PickleHik3/termux-launcher --draft" > "$GH/refuse"
    o=$(cut --publish --only termux 1.1.0-pre.2); is "stopped while retiring: exit" $? 1; is "stopped while retiring: all out" "$(published)" "nix-v1.1.0-pre.2 vaj-v1.1.0-pre.2 trmx-v1.1.0-pre.2 v1.1.0-pre.2 "
    o=$(cut --publish 1.1.0-pre.2); is "again: exit" $? 0; is "again: only it is out" "$(out_now)" "nix-v1.1.0-pre.2 trmx-v1.1.0-pre.2 v1.1.0-pre.2 vaj-v1.1.0-pre.2"
    hasnt "again: no candidates left" "$(refs)" "heads/cut/"; is "again: no edition worktrees left" "$(git worktree list | grep -c 'pre-')" 0
}
case_cut_elsewhere_too() {
    first_drop; cut 1.1.0-pre.2 > /dev/null; git push -q origin v2:refs/tags/v1.1.0-pre.2
    o=$(cut --publish 1.1.0-pre.2); is "exit" $? 1; has "says why" "$o" "never reused"; is "nothing new is out" "$(out_now)" "nix-v1.1.0-pre.1 trmx-v1.1.0-pre.1 v1.1.0-pre.1 vaj-v1.1.0-pre.1"
}
case_discard() {
    first_drop; before=$(refs); pre=$(git rev-parse pre); was=$(drafts)
    cut --prepare 1.1.0-pre.2 > /dev/null; has "prepared: on origin" "$(refs)" "heads/cut/v1.1.0-pre.2"
    o=$(cut --discard 1.1.0-pre.2); is "exit" $? 0; is "origin as before" "$(refs)" "$before"; is "drafts as before" "$(drafts)" "$was"; is "pre as before" "$(git rev-parse pre)" "$pre"
    is "no tag here" "$(git tag -l '*pre.2')" ""; is "nothing remembered" "$(git config --get-regexp cutprerelease)" ""
    o=$(cut --discard 1.1.0-pre.1); is "a published one: exit" $? 1; has "a published one stays" "$(refs)" "tags/v1.1.0-pre.1"
}

cases=${*:-$(declare -F | sed -n 's/^declare -f case_//p')}
pids=
for c in $cases; do (CASE=$c; setup "$c"; "case_$c"; exit $bad) > "$T/$c.log" 2>&1 & pids="$pids $!"; done
fail=0; for p in $pids; do wait "$p" || fail=1; done
for c in $cases; do cat "$T/$c.log"; done
[ $fail = 0 ] && echo "all passed" || echo "FAILED"
exit $fail
