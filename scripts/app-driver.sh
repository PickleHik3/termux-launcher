#!/usr/bin/env bash
# Drives the launcher on a leased emulator: the steps that are about this app, on top of the
# android-control skill's `ad`, which does the single ones (tap, wait, ui, shot, zoom).
#
#   ad lease acquire --any "what you are checking"    # prints the slot; then `ad -s SLOT emu start`
#   SLOT=<slot> scripts/app-driver.sh COMMAND
#
# SLOT=htc is the agents' own phone (HTC 5G Hub), with a real GPU: the first choice for performance, smoothness and
# the assistant. It takes the arm64 build (apk-store get REF --abi arm64-v8a) and a phone's shape until `done`.
#
#   fresh [apk]     wipe-install the debug APK, wait for the bootstrap, clear the first run (2-3 min)
#   update [apk]    install over the top (keeps data), relaunch
#   ready           start the app, wait for the bootstrap, clear the first-run flow, cards and tips; ends on Home
#   sh 'CMD'        run CMD in the terminal's own environment (launcherctl works), print its output. The app
#                   is started first when it is not running: Android gives a stopped app no network
#   ai              setup's AI card, on its list of models to download; restarts the app
#   term 'CMD'      run CMD in a new window on screen, print what the window shows; exit 1 if it failed
#   run ID [N=V]    a command palette action, e.g. workspace.go.2 or overview.toggle; go anywhere
#                   this way and swipe only when the swipe is the check (sh 'launcherctl action list')
#   home            Home page 1, with nothing open over it
#   drawer          the app drawer
#   settings        Settings
#   edit [CARD [PAGE]]
#                   edit mode, on a card of its strip (global wallpaper home workspace dock keyboard)
#                   and the page named on its tab: edit workspace Shape
#   shot NAME       screenshot to $OUT/NAME.png once the screen is still, prints the path
#   film NAME 'CMD' run CMD as sh does ('launcherctl pane open', 'launcherctl action run overview.toggle') with
#                   animations 4 times slower and film it: a sheet of the motion in $OUT/NAME/sheet.png,
#                   every frame beside it. A file instead of CMD is touches for `ad play`. This is for how
#                   motion looks; frame times are the HTC's to tell
#   smoke           a shot of Home, a terminal, the drawer and Settings, and a crash check (1-2 min)
#   smoke edit [light|dark|large|side]
#                   the same for edit mode: every page of every card on its strip, top and end, in
#                   light, in dark and with large text, or in the one named (about 4 min each)
#   in STATE... -- CMD [-- CMD...]
#                   the commands (ones from here, or scripts of yours) in those states, then each put back
#                   as it was: light, dark, large (text), side (turned), buttons (three-button navigation),
#                   ID=VALUE (a setting: dock.style=floating). large restarts the app and dark closes edit
#                   mode, so open the screen in there: in dark large -- edit workspace Shape -- shot shape
#   both OLD.apk CMD
#                   CMD on that build, then on this checkout's, into $OUT/old and $OUT/new, and which
#                   pictures differ, side by side in $OUT/new/pair.png (of films, look at both sheets):
#                   both "$(apk-store get v2-redesign)" in dark side -- smoke
#   compare [BASE]  builds this checkout, takes a fixed tour on it (Home, a terminal, the drawer, the first page of
#                   Settings, every page of edit mode, each down to its end; in light, dark, large and side) and says
#                   which pictures differ from those of BASE, by as little as one pixel: each as a pair in
#                   $OUT/pairs. BASE is a commit (default: where this branch left the main working branch; built when
#                   apk-store has no build of it) or an APK, and its pictures are kept, so they are taken once. Both
#                   are walked by this checkout's names for edit mode's tabs. Wipes the app; an emulator only
#   tour [STATE...] only the tour, on the app as it is now, into $OUT
#   done            stock launcher back as home, app stopped, lease released
#
# A smoke run checks that each screen opened and nothing crashed; judging the shots is yours.
# Env: SLOT (required), OUT (shots, default /tmp/trmx-shots/$SLOT), PKG (default com.termux), AD (path to
# ad), APK (the build to install, default this checkout's debug one for the slot: gradle-slot :app:assembleTermuxDebug).
set -u
usage() { sed -n '2,/^set -u/{/^set -u/d;s/^# \{0,1\}//;p}' "$0"; exit 2; }
[ $# -gt 0 ] || usage
SLOT=${SLOT:?name the emulator slot you leased: SLOT=local-2 scripts/app-driver.sh ...}
PKG=${PKG:-com.termux} OUT=${OUT:-/tmp/trmx-shots/$SLOT}
ROOT=$(cd "$(dirname "$0")/.." && pwd)
AD=${AD:-$HOME/.claude/skills/android-control/ad}
ACT=$PKG/com.termux.app.TermuxActivity
F=/data/data/$PKG/files
export AD_RUNAS_PRELUDE="P=$F; export HOME=\$P/home PREFIX=\$P/usr TMPDIR=\$P/usr/tmp PATH=\$P/usr/bin:/system/bin LD_PRELOAD=\$P/usr/lib/libtermux-exec-ld-preload.so TERMUX_EXEC__SYSTEM_LINKER_EXEC__MODE=disable; cd \$HOME"

fails=0
a() { "$AD" -s "$SLOT" "$@"; }
die() { echo "FAIL $*" >&2; exit 1; }
# Emulators and the HTC only, whatever the name: `fresh` wipes data, and the rest taps and types. The HTC goes by its
# name or its id in ad's targets (`hub`), as a lease on its bare address would be a second one, and must have the
# serial its line there gives, so a phone that answers in its place is refused.
HTC="" ABI=x86_64 STOCK=com.google.android.apps.nexuslauncher/.NexusLauncherActivity
case "$(a shell 'getprop ro.boot.qemu; getprop ro.kernel.qemu')" in
    *1*) ;;
    *)  case "${SLOT,,}" in htc|hub) ;; *) die "$SLOT is not a running emulator you hold the lease on, nor the HTC" ;; esac
        hw=$(sed -n 's/^hub[[:space:]].*[[:space:]]hw=\([^[:space:]]*\).*/\1/p' "$HOME/.config/ad/targets" 2>/dev/null)
        [ -n "$hw" ] && [ "$(a shell getprop ro.serialno)" = "$hw" ] ||
            die "$SLOT does not have the HTC's serial, or you do not hold its lease"
        # Its Trmx holds the ssh server that installs go through.
        [ "$PKG" != io.trmx.tl ] || die "Trmx on the HTC is its way in: drive com.termux there"
        HTC=1 ABI=arm64-v8a STOCK=com.android.launcher3/.uioverrides.QuickstepLauncher
        if [ "$1" != done ] && ! a shell wm size | grep -q 'Override size: 1080x2340'; then
            a shell 'input keyevent 224; settings put system accelerometer_rotation 0; settings put system user_rotation 0
                wm size 1080x2340; wm density 420' >/dev/null || die "could not give the HTC a phone's shape (do you hold its lease?)"
            sleep 3
        fi ;;
esac
tree() { a ui 2>/dev/null; }
step() { if [ "$2" = 0 ]; then echo "ok   $1"; else echo "FAIL $1"; fails=$((fails + 1)); fi; }
# within SECS CMD...: retry CMD until it succeeds; gives up after SECS.
within() { local end=$((SECONDS + $1)); shift; until "$@"; do [ $SECONDS -lt $end ] || return 1; sleep 1; done; }
sees() { local t; t=$(tree); grep -qE "$1" <<<"$t"; }
tshell() { a runas "$PKG" "$1"; }
# runas reaches the app's files with the app stopped too, but a command then has no network.
app_shell() { [ -n "$(a shell "pidof $PKG")" ] || { start; within 30 answers; }; tshell "$1"; }
# Until the screen is still; one that never is (a video wallpaper, a program running) is said and passed.
rest() { local o; o=$(a wait --still 6 2>&1) || echo "     $o" >&2; }
shot() { mkdir -p "$OUT"; rest; a shot "$OUT/$1.png"; }
apk() { echo "${APK:-$ROOT/app/build/outputs/apk/termux/debug/termux-app_apt-android-7-debug_$ABI.apk}"; }

bootstrapped() { local o; o=$(a shell "run-as $PKG ls files/usr/bin/login" 2>/dev/null); [[ $o == files/usr/bin/login* ]]; }
# The buttons that lead through the first run and close the one-time cards, by the names their texts have in
# the app's resources, so a reworded one is still found. Skip is what older builds said (both OLD.apk).
WAY_THROUGH="first_launch_showcase_continue setup_continue flow_review_open_home flow_review_open_terminal
    practice_end first_launch_done appearance_reset_card_dismiss trmx_edition_card_dismiss extra_keys_moved_dismiss
    glass_reset_nudge_decline action_wallpaper_read_permission_dismiss"
BUTTONS=()
buttons() {
    local n b; BUTTONS=(Skip)
    for n in $WAY_THROUGH; do
        b=$(sed -n "s/.*<string name=\"$n\">\(.*\)<\/string>.*/\1/p" "$ROOT"/app/src/main/res/values/*.xml | head -n 1)
        [ -n "$b" ] || die "no text named $n any more: which button is it now? (WAY_THROUGH in $0)"
        BUTTONS+=("$b")
    done
}
# One move through the first run: a page's one button, the end of the practice that follows, a card; then the
# tips, which come one after another. The Dock is in the tree under the sheet, so its presence alone does
# not mean the flow is over.
settled() {
    local t b; t=$(tree)
    for b in "${BUTTONS[@]}"; do
        if grep -qE "(Button|TextView) text=\"$b\"" <<<"$t"; then a tap "$b" >/dev/null; return 1; fi
    done
    if grep -q 'desc="Dismiss tip"' <<<"$t"; then a tap "Dismiss tip" >/dev/null; return 1; fi
    grep -q 'id=control_bar' <<<"$t"
}
# The cards after the first run, and some tips, come only once Home is in front, and a moment later. Home has
# no worded button of its own, so one that is still there belongs to a card nobody told WAY_THROUGH about.
# Terminal only has no Home, and builds from before 20 December 2026 cannot be sent there: said, and passed.
clear_home() {
    local n t left
    home || { echo "     Home did not open, so the cards that come there were not looked for" >&2; return 0; }
    for n in 1 2; do sleep 2; within 20 settled || die "a card or tip did not clear; see $(shot stuck)"; done
    t=$(tree); [ -n "$t" ] || die "could not read the screen, so a card may still be open"
    left=$(grep -oE 'Button text="[^"]*"' <<<"$t" | head -n 3 | tr '\n' ' ')
    [ -z "$left" ] || die "still open on Home: $left(a new card? then add its button to WAY_THROUGH; or a widget that a check left); see $(shot stuck)"
}
ready() {
    # The buttons are known by their English names; a language another check left is put back.
    buttons
    a shell cmd locale set-app-locales "$PKG" --locales en-US >/dev/null
    start
    within 240 bootstrapped || die "no bootstrap after 4 minutes (33 MB, downloaded from GitHub); see $(shot stuck)"
    within 180 settled || die "the first-run flow did not clear; see $(shot stuck)"
    clear_home
    echo "ok   ready"
}
start() { # am warns on stderr when the app is already in front
    a shell cmd package set-home-activity "$ACT" >/dev/null
    a shell am start -W -n "$ACT" >/dev/null 2>&1
}
apk_package() {
    local aapt; aapt=$(ls -d "$HOME"/Android/Sdk/build-tools/*/aapt2 2>/dev/null | sort -V | tail -1)
    [ -z "$aapt" ] || "$aapt" dump packagename "$1" 2>/dev/null
}
install() { # install <apk or ""> [--fresh]
    local f=${1:-$(apk)}; [ -f "$f" ] || die "no $f; build it: gradle-slot :app:assembleTermuxDebug"
    # By what the APK is, not by PKG: Trmx installed over itself on the HTC stops the server it came through.
    [ -z "$HTC" ] || [ "$(apk_package "$f")" = com.termux ] || die "only com.termux goes on the HTC, and $f is not known to be it"
    a install "$f" ${2:-} | tail -1 | grep -q Success || die "install of $f"
    # An APK of another edition goes in beside the app, and an install that never arrived says nothing.
    [ "$(a shell "md5sum \$(pm path $PKG | cut -d: -f2 | head -n 1) </dev/null" | cut -c1-32)" = "$(md5sum <"$f" | cut -c1-32)" ] ||
        die "$PKG on $SLOT is not $f: is that another edition's build (then uninstall it there), or did the install not arrive?"
    ready
}
front() { tshell 'launcherctl motion-log places' | grep -o '"front":"[^"]*"'; }
# Edit mode is open when its Done button is in the tree.
editing() { sees 'desc="Done,'; }
# Not the same as "! editing": a tree that could not be read says nothing.
edit_closed() { local t; t=$(tree); [ -n "$t" ] && ! grep -q 'desc="Done,' <<<"$t"; }
home() {
    local n
    a shell am start -n "$ACT" >/dev/null 2>&1
    # An edit mode left open covers Home without changing the page underneath; Back first closes
    # what its card raised (a keyboard, a selection), then edit mode.
    for n in 1 2 3; do editing || break; a back >/dev/null; sleep 1; done
    within 5 edit_closed || return 1
    sees 'id=app_drawer_host' && { a back >/dev/null; sleep 1; }
    tshell 'launcherctl motion-log go home:1' >/dev/null; rest
    [[ $(front) == *Home* ]]
}
# By action, not by swipe: a check that is about the gesture makes the gesture itself.
run() { tshell "launcherctl action run $*"; }
drawer() { home && run app.open_app_drawer >/dev/null && within 5 sees 'id=app_drawer_host'; }
# The focused window, not a label: the drawer shows an app called Settings too.
in_settings() { a top 2>/dev/null | grep -q "mCurrentFocus.*$PKG/.*SettingsActivity"; }
settings() { a shell am start -n "$PKG/com.termux.app.activities.SettingsActivity" >/dev/null 2>&1; within 10 in_settings; }
term() {
    # The command goes in as a script, so its quotes reach the shell as written.
    local b; b=$(printf '%s\n' "$1" | base64 -w0)
    tshell "echo $b | base64 -d > \$PREFIX/tmp/driver-cmd.sh
        id=\$(launcherctl window open --print-id --title driver -- bash -l) || exit 1
        echo \"\$id\" > \$PREFIX/tmp/driver-id
        sleep 1
        launcherctl pane write \"\$id\" --enter '. \$PREFIX/tmp/driver-cmd.sh; echo \"[exit \$?]\"' >/dev/null
        launcherctl pane wait \"\$id\" --regex '\\[exit [0-9]+\\]' --timeout 20000 >/dev/null
        launcherctl pane read \"\$id\" --lines 40" |
    python3 -I -c 'import json,sys; t=sys.stdin.read(); r=json.loads(t) if t[:1]=="{" else sys.exit("no answer from launcherctl; is the app in front? (app-driver.sh ready)"); print(r.get("text", r)); sys.exit("[exit 0]" not in r.get("text",""))'
}
# Fails when the log could not be read, too.
no_crash() { local o; o=$(a shell 'logcat -d -b crash && echo read-ok' 2>/dev/null); [[ $o == *read-ok* && $o != *"$PKG"* ]]; }
film() { # <name> <command or file of touches>
    local was said how=(runas "$PKG" "$2")
    [ ! -f "$2" ] || how=(play "$2")
    was=$(a shell settings get global animator_duration_scale) || die "could not read the animation speed"
    if [ "$was" = null ]; then undo a shell settings delete global animator_duration_scale
    else undo a shell settings put global animator_duration_scale "$was"; fi
    a shell settings put global animator_duration_scale 4 || die "could not slow the animations"
    said=$(a frames 5 "$OUT/$1" -- "${how[@]}" 2>&1) || die "no film: $said"
    tail -1 <<<"$said"
}
smoke() {
    a logclear >/dev/null 2>&1
    home; step "home" $?; shot 1-home
    term 'echo driver-$((6*7))' | grep -q '^driver-42'; step "a command runs in a new window" $?; shot 2-terminal
    drawer; step "drawer opens" $?; shot 3-drawer
    settings; step "settings opens" $?; shot 4-settings
    home
    no_crash; step "no crash" $?
    return $((fails > 0))
}
# A strip entry's centre as "x y"; the strip scrolls, so a later one may not be there yet.
chip() { tree | grep "edit_strip_$1" | grep -o '@[0-9]*,[0-9]*' | head -1 | tr -d @ | tr , ' '; }
# Taps the strip entry $1 at $2 $3 until it is the one in force: a busy device can miss the first tap.
strip_on() { tree | grep "edit_strip_$1" | grep -q selected && return 0; a tap $2 $3 >/dev/null 2>&1; sleep 1; return 1; }
edit_open() { editing || { home; a shell am start -n "$ACT" --es com.termux.app.extra.EDIT_MODE_CARD rest >/dev/null 2>&1; within 30 editing; }; }
edit_card() {
    local at first; at=$(chip "$1")
    if [ -z "$at" ]; then
        first=$(chip dock); [ -z "$first" ] || a swipe $first $((${first% *} - 500)) ${first#* } 500 >/dev/null 2>&1
        sleep 1; at=$(chip "$1")
    fi
    [ -n "$at" ] && within 8 strip_on "$1" $at
}
edit() {
    case "${1:-global}" in global|wallpaper|home|workspace|dock|keyboard) ;; *) usage ;; esac
    edit_open; step "edit mode opens" $?
    [ -z "${1:-}" ] || { edit_card "$1"; step "edit strip: $1" $?; }
    [ -z "${2:-}" ] || { within 8 tab "$2"; step "$1: $2" $?; }
    return $((fails > 0))
}
# The pages of each card, by the English names on their tabs; a renamed one fails its step.
pages() {
    case "$1" in
    global) echo Look Shape Colour Reading ;;
    wallpaper) echo Photo Video Shader ;;
    home) echo Layout Icons ;;
    workspace) echo Look Shape Terminal Display ;;
    keyboard) echo Layout Appearance ;;
    esac
}
# Taps the control whose text is exactly $1.
tab() { local at; at=$(tree | grep "text=\"$1\".*\[clickable" | grep -o '@[0-9]*,[0-9]*' | head -1 | tr -d @ | tr , ' '); [ -n "$at" ] && a tap $at >/dev/null 2>&1; }
# The page as it opens and, where it goes on under the screen's end, its end.
page_shots() {
    local on="100 2250 100 1500" back="100 1600 100 2100" down=3 up=4 w h
    shot "$1"
    # On its side the card is the right half of the screen, and half as high: twice the swipes.
    read -r w h < <(od -An -tu4 --endian=big -j16 -N8 "$OUT/$1.png")
    [ "$w" -lt "$h" ] || { on="1500 980 1500 600"; back="1500 640 1500 960" down=6 up=8; }
    # The first swipe may only raise the card; the next ones scroll it.
    for _ in $(seq $down); do a swipe $on 300 >/dev/null 2>&1; done; shot "$1-end"
    if cmp -s "$OUT/$1.png" "$OUT/$1-end.png"; then rm "$OUT/$1-end.png"; return; fi
    # Back to the top until the page's own tab ($2) shows: one swipe more would put the card away.
    for _ in $(seq $up); do
        [ -n "${2:-}" ] && sees "text=\"$2\".*\[clickable" && break
        a swipe $back 400 >/dev/null 2>&1; sleep 1
    done
}
smoke_edit_in() {
    local look=$1 n=1 c p
    home
    edit_open; step "$look: edit mode opens" $?; shot "edit-$look-0-open"
    for c in global wallpaper home workspace dock keyboard; do
        edit_card $c; step "$look: edit strip: $c" $?
        if [ -z "$(pages $c)" ]; then page_shots "edit-$look-$n-$c"; fi
        for p in $(pages $c); do
            within 8 tab "$p"; step "$look: $c: $p" $?
            page_shots "edit-$look-$n-$c-$p" "$p"
        done
        n=$((n + 1))
    done
    # Back first closes what the last card raised (a keyboard, a selection), then edit mode.
    for c in 1 2 3; do editing || break; a back >/dev/null; sleep 1; done
    within 5 edit_closed; step "$look: Back leaves edit mode" $?
}
smoke_edit() {
    local look keep=${#UNDO[@]}
    a logclear >/dev/null 2>&1
    for look in ${1:-light dark large}; do
        case "$look" in light|dark|large|side) ;; *) usage ;; esac
        state "$look"; smoke_edit_in "$look"; as_it_was $keep
    done
    no_crash; step "no crash" $?
    return $((fails > 0))
}

# States. Each one notes how to undo itself; as_it_was does that, last first, whatever ends the run, down to
# the KEEP that were there before (states around a command that sets its own).
UNDO=()
undo() { local w; printf -v w '%q ' "$@"; UNDO+=("$w"); }
as_it_was() { # [KEEP]
    local n
    for ((n = ${#UNDO[@]} - 1; n >= ${1:-0}; n--)); do
        eval "${UNDO[n]}" >/dev/null 2>&1 || echo "FAIL not put back: ${UNDO[n]}" >&2
        unset "UNDO[n]"
    done
}
answers() { [ -n "$(front)" ]; }
restart() { a stop "$PKG" >/dev/null 2>&1; start; within 30 answers; }
# Setup shows the card only to someone who said yes to AI, and that answer is a preference. Written before
# the stop: Android brings a stopped home screen back at once, and it reads its preferences then.
ai() {
    local f=/data/data/$PKG/shared_prefs/${PKG}_preferences.xml
    tshell "grep -q 'name=\"setup_wants_ai\"' $f || sed -i 's|</map>|<boolean name=\"setup_wants_ai\" value=\"true\" /></map>|' $f
        sed -i 's|name=\"setup_wants_ai\" value=\"false\"|name=\"setup_wants_ai\" value=\"true\"|' $f" >/dev/null
    a stop "$PKG" >/dev/null 2>&1
    a shell am start -W -n "$ACT" --ez com.termux.app.extra.SHOW_SETUP_CARDS true \
        --es com.termux.app.extra.SETUP_CARD_ID ai >/dev/null 2>&1
    within 30 sees "$(sed -n 's/.*<string name="tai_welcome_title">\(.*\)<\/string>.*/\1/p' "$ROOT"/app/src/main/res/values/*.xml | head -n 1)" || die "the list of models did not open; see $(shot stuck)"
    echo "ok   ai"
}
# Auto-rotate goes first: written right after the rotation, Android turns it off again within 0.3 s.
turned() { a shell "settings put system accelerometer_rotation $2; settings put system user_rotation $1"; }
setting() { local o; o=$(tshell "launcherctl config set $(printf '%q %q' "$1" "$2")" 2>&1); grep -q '"ok":true' <<<"$o" || { echo "${o:0:300}" >&2; return 1; }; }
state() {
    local s=$1 old
    case "$s" in
    light|dark)
        old=$(a shell cmd uimode night | grep -o 'yes\|no\|auto') || die "could not read light or dark"
        undo a shell cmd uimode night "$old"
        a shell cmd uimode night "$([ "$s" = dark ] && echo yes || echo no)" >/dev/null ;;
    large) # the layout keeps the old scale until the app starts again
        old=$(a shell settings get system font_scale); undo restart; undo a shell settings put system font_scale "${old/null/1.0}"
        a shell settings put system font_scale 1.3; restart || die "the app did not come back with large text" ;;
    side)
        old=$(a shell 'settings get system user_rotation; settings get system accelerometer_rotation' | paste -sd' ')
        old=${old//null/0}; [[ "$old" =~ ^[0-3]\ [01]$ ]] || die "could not read the rotation: $old"
        undo turned $old; turned 1 0 ;;
    buttons)
        old=$(a shell cmd overlay list | sed -n 's/^\[x\] \(com.android.internal.systemui.navbar.*\)/\1/p' | head -1)
        s=com.android.internal.systemui.navbar.threebutton
        if [ -n "$old" ]; then undo a shell cmd overlay enable-exclusive --category "$old"; else undo a shell cmd overlay disable $s; fi
        a shell cmd overlay enable-exclusive --category $s ;;
    ?*.?*=*)
        # From the settings file, which says "follow" for a surface on Global; "config get" gives Global's number.
        old=$(tshell 'launcherctl config export' | awk -v k="${s%%=*} = " 'index($0, k) == 1 { print substr($0, length(k) + 1) }')
        [ -n "$old" ] || die "${s%%=*} has no value in launcherctl config export to go back to"
        undo setting "${s%%=*}" "$old"; setting "${s%%=*}" "${s#*=}" || die "$s was not taken" ;;
    *) echo "no such state: $s" >&2; as_it_was; usage ;;
    esac
}
in_states() {
    local rc=0 keep=${#UNDO[@]} x cmd=()
    while [ $# -gt 0 ] && [ "$1" != -- ]; do state "$1"; shift; done
    [ $# -gt 1 ] || { as_it_was; usage; }
    rest
    for x in "${@:2}" --; do   # the first that fails is the last
        if [ "$x" != -- ]; then cmd+=("$x"); continue; fi
        ANY=1 dispatch "${cmd[@]}" || { rc=$?; break; }
        cmd=()
    done
    as_it_was $keep; return $rc
}
both() { # <old apk> <command...>
    local old=$1 new side rc=0; shift; new=$(apk)
    [ -f "$old" ] || die "no older build at $old"
    [ $# -gt 0 ] || usage
    [ -f "$new" ] || die "no $new; build it: gradle-slot :app:assembleTermuxDebug"
    mkdir -p "$OUT/old" "$OUT/new"; rm -f "$OUT"/old/*.png "$OUT"/new/*.png
    for side in old new; do
        echo "== $side: ${!side}"; export APK=${!side}   # what "update" or "fresh" in CMD installs, too
        (install "$APK") || return 1
        # On its own, so a command that fails still puts its own states back and the other build runs.
        (UNDO=(); trap as_it_was EXIT; OUT=$OUT/$side; ANY=1 dispatch "$@") || { echo "FAIL on the $side build" >&2; rc=1; }
    done
    if compgen -G "$OUT/new/*.png" >/dev/null; then a pair "$OUT/old" "$OUT/new" || rc=1
    else echo "no pictures to compare; films: $OUT/old/*/sheet.png and $OUT/new/*/sheet.png"; fi
    return $rc
}

# The tour. What moves by itself is put in one state first, never left out of the comparison:
#   the clock       10:08 on 1 January 2027, set again before each screen (Home's clock and date, the status bar)
#   the status bar  Android's demo mode: full bars, no notification icons
#   memory          the app is shown a file of ours in place of /proc/meminfo: 50%
#   what runs left  the app is wiped before, and the terminal's window is closed after its picture
# What is done on the device goes there as one script: a call costs 0.4 s over the network, a picture 0.2 s there.
TOUR=/data/local/tmp/tour
TOUR_SH="cd $TOUR || exit 1"'
noon() { su 0 date 010110082027.00 >/dev/null; }
# Once the app has handled all input and drawn it: a screen waiting for a slow frame, over 1 s, looks still too.
look() { input mouse scroll 2 2 --axis VSCROLL,0; dumpsys gfxinfo '$PKG' >/dev/null; screencap now; }
# Three looks 0.3 s apart must be the same to the last pixel, within some 10 s.
snap() {
    n=0 left=25; look
    while [ $n -lt 2 ]; do
        mv now last; sleep 0.3; look
        if cmp -s now last; then n=$((n + 1)); elif [ $left -gt 0 ]; then n=0 left=$((left - 1))
        else echo "MOVES $1"; break; fi
    done
    gzip -1 <now >"$1.gz"
}
# A tap too early is lost, and the picture would be of the screen before: tapped again until the screen changes.
tap_on() { # NAME X Y
    look; mv now top
    for i in 1 2 3; do
        input tap $2 $3
        for j in 1 2 3 4 5 6 7 8 9 10; do sleep 0.2; look; cmp -s now top || return 0; done
    done
    echo "NO CHANGE at the tap for $1"; exit 1
}
# A page from top to end, NAME, NAME-2..., in steps shorter than what shows of it. By the mouse wheel: a flick goes on
# at a page'"'"'s ends to move edit mode'"'"'s card. Then back to the first picture, or the next tab'"'"'s tap hits a setting.
page() { # NAME "X Y of its tab, when it is not in force" "X Y on the page" NOTCHES of 64 dp
    [ -z "$2" ] || tap_on "$1" $2
    noon; snap "$1"; cp now first
    p=2
    while :; do
        mv now before; input mouse scroll $3 --axis VSCROLL,-$4; snap "$1-$p"
        ! cmp -s now before || { rm "$1-$p.gz"; break; }
        [ $p -lt 20 ] || { echo "NO END of $1"; exit 1; }
        p=$((p + 1))
    done
    [ $p -gt 2 ] || return 0
    input mouse scroll $3 --axis VSCROLL,99
    for i in 1 2 3 4 5 6 7 8 9 10 11 12 13 14 15; do sleep 0.2; look; ! cmp -s now first || return 0; done
    gzip -1 <now >"$1-lost.gz"; echo "LOST after $1: its top did not come back, see $1-lost"; exit 1
}
'
# Its last word says that it came to its end: a connection that drops is an exit 0 too.
on_device() { local o; o=$(a shell "$TOUR_SH$1; echo done" 2>&1); [ "$o" = "done" ] || { echo "${o:-no answer}" >&2; return 1; }; }
real_time() { a shell "su 0 date @$(date +%s)"; }
global() { # NAME VALUE, a system setting
    local old; old=$(a shell settings get global "$1") && [ -n "$old" ] || die "could not read the setting $1"
    if [ "$old" = null ]; then undo a shell settings delete global "$1"; else undo a shell settings put global "$1" "$old"; fi
    a shell settings put global "$1" "$2"
}
still() { # puts the device in the tour's state; each is undone at the end
    global auto_time 0; undo real_time
    global heads_up_notifications_enabled 0; global sysui_demo_allowed 1
    undo a shell am broadcast -a com.android.systemui.demo -e command exit
    local demo="am broadcast -a com.android.systemui.demo -e command" c
    a shell "for c in enter 'clock -e hhmm 1008' 'notifications -e visible false' \
            'battery -e level 100 -e plugged false' 'network -e wifi show -e level 4 -e fully true' \
            'network -e mobile hide' 'status -e location hide -e alarm hide -e volume hide'
        do $demo \$c; done" >/dev/null
    # Only the app's own process sees this file, and only until it ends.
    tshell 'printf "%s kB\n" "MemTotal: 4000000" "MemFree: 1000000" "MemAvailable: 2000000" "Buffers: 1000" \
        "Cached: 900000" "SwapTotal: 0" "SwapFree: 0" > $PREFIX/tmp/meminfo'
    undo a shell "su 0 nsenter -t \$(pidof $PKG) -m -- umount /proc/meminfo"
    a shell "su 0 nsenter -t \$(pidof $PKG) -m -- mount -o bind $F/usr/tmp/meminfo /proc/meminfo"
}
tour_snap() { on_device "noon; snap $1"; step "$1" $?; }
at() { grep "$1" <<<"$2" | grep -o '@[0-9]*,[0-9]*' | head -1 | tr -d @ | tr , ' '; } # the "x y" of a node in a tree
card_on() { # CARD "X Y of its button": taps it until it is chosen, and leaves that screen's tree in $t
    local i; [ -n "$2" ] || return 1
    for i in 1 2 3 4 5 6; do
        a tap $2 >/dev/null 2>&1; sleep 0.5
        t=$(tree); ! grep -q "edit_strip_$1.*\[clickable,selected" <<<"$t" || return 0
    done
    return 1
}
tour_edit() { # LOOK
    local card="540 2000 4" n=5 c p t at todo strip handle
    edit_open; step "$1: edit mode opens" $?
    edit_card global; strip=$(tree)
    if [ "$1" = side ]; then card="1700 800 3"   # the card is on the right there and has one height, so no handle
    else
        tour_snap "$1-5-edit-low"
        handle="desc=\"$(sed -n 's/.*<string name="edit_mode_sheet_handle">\(.*\)<\/string>.*/\1/p' "$ROOT"/app/src/main/res/values/*.xml)\""
        on_device "tap_on handle $(at "$handle" "$strip"); snap up; rm up.gz"; step "$1: the card goes up by its handle" $?
        strip=$(tree)
    fi
    for c in global wallpaper home workspace dock keyboard; do
        card_on $c "$(at "edit_strip_$c" "$strip")"; step "$1: edit strip: $c" $?
        todo="noon"
        for p in $(pages $c); do
            at=$(at "text=\"$p\".*\[clickable" "$t")
            [ -n "$at" ]; step "$1: $c has the tab $p" $?
            ! grep -q "text=\"$p\".*\[clickable,selected" <<<"$t" || at=""
            todo+="; page $1-$n-$c-$p '$at' '${card% *}' ${card##* }"
        done
        [ -n "$(pages $c)" ] || todo+="; page $1-$n-$c '' '${card% *}' ${card##* }"
        on_device "$todo"; step "$1-$n-$c" $?
        n=$((n + 1))
    done
}
tour_in() { # LOOK
    local list="540 1200"; [ "$1" != side ] || list="1100 500"
    still
    home; step "$1: home" $?; tour_snap "$1-1-home"
    term 'echo driver-$((6*7))' | grep -q '^driver-42' && within 20 sees 'desc="Memory 50%"'; step "$1: a command runs in a new window" $?
    tour_snap "$1-2-terminal"; tshell 'launcherctl window close "$(cat $PREFIX/tmp/driver-id)"' >/dev/null
    drawer; step "$1: drawer opens" $?; on_device "noon; page $1-3-drawer '' '$list' 4"; step "$1-3-drawer" $?
    settings; step "$1: settings opens" $?; sleep 2   # its scroll bar goes after 1.5 s
    on_device "noon; page $1-4-settings '' '$list' 4"; step "$1-4-settings" $?
    home; tour_edit "$1"; home
}
tour() {
    local look keep=${#UNDO[@]}
    [ -z "$HTC" ] || die "the tour sets the clock as root: take an emulator"
    a logclear >/dev/null 2>&1
    restart; step "the app starts again" $?   # a wiped app's first terminal may open before its greeting is written
    a shell "rm -rf $TOUR; mkdir -p $TOUR" >/dev/null
    for look in ${*:-light dark large side}; do
        case $look in light|dark) ;; *) state light ;; esac   # not in whichever the device was left in
        state "$look"; tour_in "$look"; as_it_was $keep
    done
    no_crash; step "no crash" $?
    mkdir -p "$OUT"; for look in ${*:-light dark large side}; do rm -f "$OUT/$look"-[0-9]*.png; done
    a shell "cd $TOUR && rm -f now last top first before && tar -cf all.tar *.gz" && a adb pull $TOUR/all.tar "$OUT/all.tar" >/dev/null &&
        python3 -I "$ROOT/scripts/picture-pairs.py" unpack "$OUT/all.tar" "$OUT"; step "pictures fetched" $?
    rm -f "$OUT/all.tar"; a shell "rm -rf $TOUR"
    return $((fails > 0))
}
# What else decides how a picture comes out: the device and what is set and installed on it, and the tour itself.
# Pictures of another device, or from before another session changed this one, are not compared with.
tour_key() {
    { a shell 'getprop ro.build.fingerprint; getprop persist.sys.timezone; getprop persist.sys.locale; wm size; wm density
            for s in "system font_scale" "global animator_duration_scale" "secure navigation_mode"; do settings get $s; done
            dumpsys SurfaceFlinger | grep -m1 "^GLES"; su 0 sh -c "md5sum /data/system/users/0/wallpaper*" 2>&1
            pm list packages --show-versioncode | sort' | grep -v "package:$PKG "
        cat "$ROOT/scripts/app-driver.sh" "$ROOT/scripts/picture-pairs.py"; } | md5sum | cut -c1-8
}
tour_of() { (install "$1" --fresh) && (UNDO=() fails=0; trap as_it_was EXIT; OUT=$2; tour); } # APK DIR
debug_task() { # CHECKOUT: what builds its com.termux; one from before the editions has a single app
    [ -f "$1/gradle/editions.gradle" ] && echo :app:assembleTermuxDebug || echo :app:assembleDebug
}
built() { # COMMIT: its build, made in a worktree of its own for the time it takes when none is kept
    local wt; wt=$(dirname "$(dirname "$(git -C "$ROOT" rev-parse --path-format=absolute --git-common-dir)")")/wt-compare-base-$$
    (cd "$ROOT" && apk-store get "$1" --abi "$ABI" 2>/dev/null) && return
    echo "== building ${1:0:10}, of which no build is kept" >&2
    trap "git -C '$ROOT' worktree remove --force '$wt' 2>/dev/null" EXIT   # it runs in a $(...) of its own
    git -C "$ROOT" worktree add -f --detach "$wt" "$1" >"$ROOT/build/compare-base.log" 2>&1 &&
        (cd "$wt" && gradle-slot "$(debug_task "$wt")" && "$ROOT/scripts/keep-apk.sh" "$(git rev-parse HEAD)" "$wt") >>"$ROOT/build/compare-base.log" 2>&1
    (cd "$ROOT" && apk-store get "$1" --abi "$ABI")
}
compare() { # [BASE]
    local main base old name kept store head=""
    [ -z "$HTC" ] || die "the tour sets the clock as root and wipes the app: take an emulator"
    store=$(git -C "$ROOT" rev-parse --path-format=absolute --git-common-dir)/tour
    if [ -f "${1:-}" ]; then old=$1 name=apk-$(md5sum <"$1" | cut -c1-10)
    else
        main=$(git -C "$ROOT" config claude.mainBranch)
        base=$(git -C "$ROOT" rev-parse -q --verify "${1:-$(git -C "$ROOT" merge-base HEAD "${main:-HEAD}")}^{commit}") || die "no commit $1 here"
        name=${base:0:10}
    fi
    mkdir -p "$ROOT/build"
    [ -n "$(git -C "$ROOT" status --porcelain)" ] || head=$(git -C "$ROOT" rev-parse HEAD)
    [ -n "${APK:-}" ] || (cd "$ROOT" && gradle-slot :app:assembleTermuxDebug && scripts/keep-apk.sh "$head") >"$ROOT/build/compare-build.log" 2>&1 ||
        die "this checkout does not build: $ROOT/build/compare-build.log"
    kept=$store/$name-$(tour_key)
    if [ ! -d "$kept" ]; then
        [ -n "${old:-}" ] || old=$(built "$base") || die "$name does not build: $ROOT/build/compare-base.log"
        echo "== $name, which has no pictures yet"
        rm -rf "$kept.part"
        tour_of "$old" "$kept.part" || die "the tour failed on $name, so nothing is kept of it: $kept.part"
        mv "$kept.part" "$kept"
        ls -dt "$store"/*/ | tail -n +6 | xargs -rd '\n' rm -r   # some 80 MB each
    fi
    touch "$kept"
    echo "== this checkout"
    rm -rf "$OUT/new"; tour_of "$(apk)" "$OUT/new"; step "the tour" $?
    python3 -I "$ROOT/scripts/picture-pairs.py" pairs "$kept" "$OUT/new" "$OUT/pairs"; step "no picture differs from $name" $?
    return $((fails > 0))
}

dispatch() {
case "$1" in
fresh)  install "${2:-}" --fresh ;;
update) install "${2:-}" ;;
smoke)  case "${2:-}" in edit) smoke_edit "${3:-}" ;; "") smoke ;; *) usage ;; esac ;;
ready|home|drawer|settings|ai) "$1" ;;
edit)   edit "${2:-}" "${3:-}" ;;
run)    : "${2:?ID}"; run "$(printf '%q ' "${@:2}")" ;;
sh)     app_shell "${2:?CMD}" ;;
film)   : "${2:?NAME}" "${3:?CMD}"; film "$2" "$3" ;;
term)   term "${2:?CMD}" ;;
shot)   shot "${2:?NAME}" ;;
tour)   tour "${@:2}" ;;
compare) compare "${2:-}" ;;
done)
    a shell cmd package set-home-activity "$STOCK"
    [ -z "$HTC" ] || a shell 'wm size reset; wm density reset'
    a stop "$PKG"; a lease release ;;
in)     in_states "${@:2}" ;;
both)   both "${2:?OLD.apk}" "${@:3}" ;;
# A script of the caller's own runs in a state or on two builds, as a command here does.
*)      [ -n "${ANY:-}" ] || usage; type -P "$1" >/dev/null || die "no command here and no script: $1"; "$@" ;;
esac
}
export SLOT PKG OUT AD
trap as_it_was EXIT; trap 'exit 130' INT TERM
dispatch "$@"
