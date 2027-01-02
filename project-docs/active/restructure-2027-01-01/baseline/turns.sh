#!/usr/bin/env bash
# turns.sh LABEL ROUND [pages]: the sideways steps by finger on the HTC, each swipe measured on its own and then asked where it ended, so that
# a swipe that did not turn the page is told apart. RAW/htc-swipes/turns.tsv: build, round, movement, number, direction, from, to, frames, missed, histogram.
. "$(dirname "${BASH_SOURCE[0]}")/common.sh"; export SLOT=htc; L=$1; R=$2; B=$RAW/htc-swipes; mkdir -p "$B/pics"
f=$(mktemp); trap 'rm -f "$f"' EXIT
where() { "$D" sh 'launcherctl motion-log places' 2>/dev/null | grep -o '"front":"[^"]*"' | head -1 | cut -d'"' -f4; }
size() { IFS=x read -r w h < <($A shell 'dumpsys window displays | grep -m1 -oE "cur=[0-9]+x[0-9]+"' | tr -d '\r' | cut -d= -f2); }
one() { # NAME NUMBER there|back HEIGHT%: one swipe and its line
  local y=$((h*$4/100)) a=$((w*82/100)) b=$((w*18/100)) from=$at raw; [ "$3" = there ] || { a=$((w*18/100)); b=$((w*82/100)); }
  [ "$($A shell 'dumpsys window | grep mCurrentFocus | grep -c com.termux/' | tr -d '\r')" != 0 ] || { echo "$L $R $1: the launcher is not in front" | tee -a "$B/notes.txt"; exit 1; }
  printf 'wait 250\nswipe %s %s %s %s 260\nwait 1100\n' $a $y $b $y > "$f"
  $A shell 'dumpsys gfxinfo com.termux reset >/dev/null'; $A play "$f" >/dev/null 2>&1; raw=$($A shell dumpsys gfxinfo com.termux | tr -d '\r'); at=$(where)
  [ "$2" -lt 1 ] || awk -v m="$L	$R	$1	$2	$3	$from	$at" -F': *' '/^Total frames/{t=$2} /^Number Frame deadline missed:/{x=$2} /^HISTOGRAM/{g=$2} END{printf "%s\t%s\t%s\t%s\n",m,t,x,g}' <<<"$raw" >> "$B/turns.tsv"; }
many() { # NAME "START ACTIONS" HEIGHT%: two warm-up pairs, then ten there and ten back, each time from the same place
  local i; size
  for i in -1 0 $(seq ${N:-10}); do
    if [ "$i" = -1 ] || [ "$at" != "$start" ]; then for s in $2; do "$D" run "$s" >/dev/null 2>&1; sleep 1.6; done; at=$(where); start=$at; fi
    one "$1" $i there $3; [ "$i" != 1 ] || $A shot "$B/pics/t-$L-$R-${1// /_}.png" >/dev/null
    one "$1" $i back $3
  done; awk -F'\t' -v l="$L" -v r="$R" -v m="$1" '$1==l&&$2==r&&$3==m{n[$5" "$6" > "$7]++} END{for(k in n) print l, r, m ": " k, n[k]}' "$B/turns.tsv"; }
lease; trap 'rm -f "$f"; $A shell "wm user-rotation lock 0" >/dev/null' EXIT   # upright again, however this ends
$A shell 'wm user-rotation lock 0' >/dev/null; $A shell 'am start -n com.termux/.app.TermuxActivity' >/dev/null 2>&1; sleep 6; "$D" home >/dev/null 2>&1; sleep 2
[ "${3:-}" = nopages ] || many "Home pages" wall.widgets 45
many "Assistant sideways upright" "workspace.go.1 wall.assistant" 20
$A shell 'wm user-rotation lock 1' >/dev/null; sleep 4
many "Assistant sideways on its side" "workspace.go.1 wall.assistant" 20
$A shell 'wm user-rotation lock 0' >/dev/null; "$D" home >/dev/null 2>&1
exit 0   # all swipes are in, also when Home is not in front yet
