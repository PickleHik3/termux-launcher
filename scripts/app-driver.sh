#!/usr/bin/env bash
# Drives the launcher on a leased emulator: the steps that are about this app, on top of the
# android-control skill's `ad`, which does the single ones (tap, wait, ui, shot, zoom).
#
#   ad lease acquire --any "what you are checking"    # prints the slot; then `ad -s SLOT emu start`
#   SLOT=<slot> scripts/app-driver.sh COMMAND
#
#   fresh [apk]     wipe-install the debug APK, wait for the bootstrap, clear the first run (2-3 min)
#   update [apk]    install over the top (keeps data), relaunch
#   ready           start the app, wait for the bootstrap, clear the first-run flow and tips
#   sh 'CMD'        run CMD in the terminal's own environment (launcherctl works), print its output
#   term 'CMD'      run CMD in a new window on screen, print what the window shows; exit 1 if it failed
#   run ID [N=V]    a command palette action, e.g. workspace.go.2 or overview.toggle; go anywhere
#                   this way and swipe only when the swipe is the check (sh 'launcherctl action list')
#   home            Home page 1, with nothing open over it
#   drawer          the app drawer
#   settings        Settings
#   edit [CARD [PAGE]]
#                   edit mode, on a card of its strip (global wallpaper home workspace dock keyboard)
#                   and the page named on its tab: edit workspace Shape
#   shot NAME       screenshot to $OUT/NAME.png, prints the path
#   film NAME 'CMD' run CMD as sh does ('launcherctl pane open', 'launcherctl action run overview.toggle') with
#                   animations 4 times slower and film it: a sheet of the motion in $OUT/NAME/sheet.png,
#                   every frame beside it. A file instead of CMD is touches for `ad play`. This is for how
#                   motion looks; frame times are pong's to tell
#   smoke           a shot of Home, a terminal, the drawer and Settings, and a crash check (1-2 min)
#   smoke edit [light|dark|large]
#                   the same for edit mode: every page of every card on its strip, top and end, in
#                   light, in dark and with large text, or in the one named (about 1-2 min each)
#   done            stock launcher back as home, app stopped, lease released
#
# A smoke run checks that each screen opened and nothing crashed; judging the shots is yours.
# Env: SLOT (required), OUT (shots, default /tmp/trmx-shots/$SLOT), PKG (default com.termux), AD (path to
# ad). The default APK is this checkout's debug x86_64 build (gradle-slot :app:assembleDebug).
set -u
usage() { sed -n '2,34p' "$0" | sed 's/^# \{0,1\}//'; exit 2; }
[ $# -gt 0 ] || usage
SLOT=${SLOT:?name the emulator slot you leased: SLOT=omen scripts/app-driver.sh ...}
PKG=${PKG:-com.termux} OUT=${OUT:-/tmp/trmx-shots/$SLOT}
ROOT=$(cd "$(dirname "$0")/.." && pwd)
AD=${AD:-$HOME/.claude/skills/android-control/ad}
ACT=$PKG/com.termux.app.TermuxActivity
F=/data/data/$PKG/files
export AD_RUNAS_PRELUDE="P=$F; export HOME=\$P/home PREFIX=\$P/usr TMPDIR=\$P/usr/tmp PATH=\$P/usr/bin:/system/bin LD_PRELOAD=\$P/usr/lib/libtermux-exec-ld-preload.so TERMUX_EXEC__SYSTEM_LINKER_EXEC__MODE=disable; cd \$HOME"

fails=0
a() { "$AD" -s "$SLOT" "$@"; }
die() { echo "FAIL $*" >&2; exit 1; }
# Emulators only, whatever the name: `fresh` wipes data, and the rest taps and types.
case "$(a shell 'getprop ro.boot.qemu; getprop ro.kernel.qemu')" in
    *1*) ;; *) die "$SLOT is not a running emulator you hold the lease on" ;;
esac
tree() { a ui 2>/dev/null; }
step() { if [ "$2" = 0 ]; then echo "ok   $1"; else echo "FAIL $1"; fails=$((fails + 1)); fi; }
# within SECS CMD...: retry CMD until it succeeds; gives up after SECS.
within() { local end=$((SECONDS + $1)); shift; until "$@"; do [ $SECONDS -lt $end ] || return 1; sleep 1; done; }
sees() { local t; t=$(tree); grep -qE "$1" <<<"$t"; }
tshell() { a runas "$PKG" "$1"; }
shot() { mkdir -p "$OUT"; a shot "$OUT/$1.png"; }
apk() { echo "$ROOT/app/build/outputs/apk/debug/termux-app_apt-android-7-debug_x86_64.apk"; }

bootstrapped() { local o; o=$(a shell "run-as $PKG ls files/usr/bin/login" 2>/dev/null); [[ $o == files/usr/bin/login* ]]; }
# One move through the first run: a page's one button, Skip on the practice that follows; then the tips, which come one after another. The Dock is in the tree under the sheet, so its presence
# alone does not mean the flow is over.
settled() {
    local t b; t=$(tree)
    for b in Skip "Get started" Continue "Open Home" "Open terminal"; do
        if grep -qE "(Button|TextView) text=\"$b\"" <<<"$t"; then a tap "$b" >/dev/null; return 1; fi
    done
    if grep -q 'desc="Dismiss tip"' <<<"$t"; then a tap "Dismiss tip" >/dev/null; return 1; fi
    grep -q 'id=control_bar' <<<"$t"
}
ready() {
    # The buttons are known by their English names; a language another check left is put back.
    a shell cmd locale set-app-locales "$PKG" --locales en-US >/dev/null
    start
    within 90 bootstrapped || die "no bootstrap after 90 s (it is downloaded from GitHub); see $(shot stuck)"
    within 180 settled || die "the first-run flow did not clear; see $(shot stuck)"
    sleep 2; within 20 settled || die "a tip did not clear; see $(shot stuck)"
    echo "ok   ready"
}
start() { # am warns on stderr when the app is already in front
    a shell cmd package set-home-activity "$ACT" >/dev/null
    a shell am start -W -n "$ACT" >/dev/null 2>&1
}
install() { # install <apk or ""> [--fresh]
    local f=${1:-$(apk)}; [ -f "$f" ] || die "no $f; build it: gradle-slot :app:assembleDebug"
    a install "$f" ${2:-} | tail -1 | grep -q Success || die "install of $f"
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
    tshell 'launcherctl motion-log go home:1' >/dev/null; sleep 1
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
    # Whatever ends the film, the speed goes back to what it was.
    trap 'a shell settings '"$([ "$was" = null ] && echo delete global animator_duration_scale || echo put global animator_duration_scale "$was")"' >/dev/null' EXIT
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
    sleep 1; shot "$1"
    # The first swipe may only raise the card; the next ones scroll it.
    for _ in 1 2 3; do a swipe 100 2250 100 1500 300 >/dev/null 2>&1; done; sleep 1; shot "$1-end"
    if cmp -s "$OUT/$1.png" "$OUT/$1-end.png"; then rm "$OUT/$1-end.png"; return; fi
    # Back to the top until the page's own tab ($2) shows: one swipe more would put the card away.
    for _ in 1 2 3 4; do
        [ -n "${2:-}" ] && sees "text=\"$2\".*\[clickable" && break
        a swipe 100 1600 100 2100 400 >/dev/null 2>&1; sleep 1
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
    local look night font
    night=$(a shell cmd uimode night | grep -o 'yes\|no\|auto'); font=$(a shell settings get system font_scale)
    # Whatever ends the run, the phone goes back to the look and the text size it had.
    trap 'a shell cmd uimode night '"${night:-no}"' >/dev/null; a shell settings put system font_scale '"${font/null/1.0}"' >/dev/null' EXIT
    a logclear >/dev/null 2>&1
    for look in ${1:-light dark large}; do
        case "$look" in
        light) a shell 'cmd uimode night no; settings put system font_scale 1.0' >/dev/null ;;
        dark) a shell 'cmd uimode night yes; settings put system font_scale 1.0' >/dev/null ;;
        large) a shell 'cmd uimode night no; settings put system font_scale 1.3' >/dev/null ;;
        *) usage ;;
        esac
        # The layout keeps the old scale until the app starts again.
        a stop "$PKG" >/dev/null 2>&1; start; sleep 3
        smoke_edit_in "$look"
    done
    no_crash; step "no crash" $?
    return $((fails > 0))
}

case "$1" in
fresh)  install "${2:-}" --fresh ;;
update) install "${2:-}" ;;
smoke)  case "${2:-}" in edit) smoke_edit "${3:-}" ;; "") smoke ;; *) usage ;; esac ;;
ready|home|drawer|settings) "$1" ;;
edit)   edit "${2:-}" "${3:-}" ;;
run)    : "${2:?ID}"; run "$(printf '%q ' "${@:2}")" ;;
sh)     tshell "${2:?CMD}" ;;
film)   : "${2:?NAME}" "${3:?CMD}"; film "$2" "$3" ;;
term)   term "${2:?CMD}" ;;
shot)   shot "${2:?NAME}" ;;
done)
    a shell cmd package set-home-activity com.google.android.apps.nexuslauncher/.NexusLauncherActivity
    a stop "$PKG"; a lease release ;;
*)      usage ;;
esac
