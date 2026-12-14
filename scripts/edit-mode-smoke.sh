#!/usr/bin/env bash
# A two-minute look at edit mode on an emulator: opens it, visits the six surfaces on the
# strip, and saves a screenshot of each, so the session that built a change sees the screen before
# a full device round. It checks only that each chip is there to tap and that nothing crashed;
# judging the pictures is the reader's job.
#
#   ad -s <slot> lease acquire "edit-mode smoke"      # the caller holds the lease
#   scripts/edit-mode-smoke.sh <slot> <out-dir> [package]
#
# Needs a build installed and set as home (docs/agents/device-map.md). Emulators only.
set -u
slot=${1:?usage: edit-mode-smoke.sh <slot> <out-dir> [package]}
out=${2:?usage: edit-mode-smoke.sh <slot> <out-dir> [package]}
pkg=${3:-com.termux}
ad=${AD:-$HOME/.claude/skills/android-control/ad}
# Emulators only: an emulator-* serial, or a named emulator slot. A port is no proof (pong and the
# Surface answer on :5555 too).
case "$slot" in
    emu|emu[0-9]*|office|omen) ;;
    *) case "$("$ad" -s "$slot" serial 2>/dev/null)" in
           emulator-*) ;;
           *) echo "FAIL: $slot is not an emulator slot" >&2; exit 2 ;;
       esac ;;
esac
mkdir -p "$out"
fails=0
step() { # step <name> <ok?> : one result line per step
    if [ "$2" = 0 ]; then echo "ok   $1"; else echo "FAIL $1"; fails=$((fails + 1)); fi
}
a() { "$ad" -s "$slot" "$@"; }
# Edit mode is open when its Done button is in the tree (`ad find` exits 0 with no match, so read the tree).
open() { a ui 2>/dev/null | grep -q 'desc="Done,'; }

a logclear >/dev/null 2>&1
a home >/dev/null; sleep 1
open && { a back >/dev/null; sleep 1; }   # an edit mode left open by an earlier run
a shell am start -n "$pkg/com.termux.app.TermuxActivity" --es com.termux.app.extra.EDIT_MODE_CARD rest >/dev/null; sleep 2
open; step "edit mode opens (Done in the bar)" $?
a shot "$out/00-open.png" >/dev/null
# A strip entry's centre from the tree (ids edit_strip_<name>); the strip scrolls, so the later ones
# are brought in first. `ad ui` prints each node's centre as @x,y.
centre() { a ui 2>/dev/null | grep "edit_strip_$1" | grep -o '@[0-9]*,[0-9]*' | head -1 | tr -d @ | tr , ' '; }
n=1
for chip in Global Wallpaper Home Workspace Dock Keyboard; do
    id=$(echo "$chip" | tr 'A-Z' 'a-z')
    at=$(centre "$id")
    if [ -z "$at" ]; then
        first=$(centre dock); [ -n "$first" ] && a swipe $first $(( ${first% *} - 500 )) ${first#* } 500 >/dev/null 2>&1
        sleep 1; at=$(centre "$id")
    fi
    if [ -n "$at" ]; then a tap $at >/dev/null 2>&1; rc=0; else rc=1; fi
    sleep 2
    a shot "$out/$(printf %02d $n)-$chip.png" >/dev/null
    step "chip $chip" $rc
    n=$((n + 1))
done
# Back first closes what the last card raised (a keyboard, a selection); edit mode leaves within three.
for _ in 1 2 3; do open || break; a back >/dev/null; sleep 1; done
open && rc=1 || rc=0; step "Back leaves edit mode" $rc
a shot "$out/99-left.png" >/dev/null
crash=$(a crash 2>/dev/null | grep -c "$pkg" || true)
[ "${crash:-0}" = 0 ]; step "no crash of $pkg" $?
echo "shots: $out"
exit $((fails > 0))
