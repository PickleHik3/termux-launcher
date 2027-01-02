#!/usr/bin/env bash
# base.sh LABEL ROUND: one round of one build on the HTC: 10 cold starts after a warm-up, then each movement ten times there
# and back by launcher action. Into RAW/htc: raw/ (the dumps), a line for each movement in frames.tsv, for each start in start.tsv.
. "$(dirname "${BASH_SOURCE[0]}")/common.sh"; export SLOT=htc; L=$1; R=$2; B=$RAW/htc; mkdir -p "$B/raw" "$B/pics"
f=$(mktemp); trap 'rm -f "$f"' EXIT
reset() { $A shell 'dumpsys gfxinfo com.termux reset >/dev/null'; }
row() { # NAME: what the frames since the reset were
  local raw=$B/raw/$L-$R-${1// /_}.txt; $A shell dumpsys gfxinfo com.termux | tr -d '\r' > "$raw"
  awk -v m="$L	$R	$1" -F': *' '/^Total frames/{t=$2} /^50th percentile/{a=$2} /^90th percentile/{b=$2} /^95th percentile/{c=$2} /^99th percentile/{d=$2} /^Number Frame deadline missed:/{x=$2}
    END{printf "%s\tframes=%s\tmissed=%s\tp50=%s\tp90=%s\tp95=%s\tp99=%s\n",m,t,x,a,b,c,d}' "$raw" | tee -a "$B/frames.tsv"; }
play() { "$D" sh "for i in \$(seq $1); do for a in $2 $3; do launcherctl action run \$a | grep -q '\"ok\":true' || echo refused \$a; sleep 1.3; done; done" 2>&1 | grep refused | sort | uniq -c; }
acts() { # NAME START THERE BACK
  "$D" run "$2" >/dev/null 2>&1; sleep 1.5; play 4 "$3" "$4"; reset; play 10 "$3" "$4"; row "$1"; }
lease
$A shell 'dumpsys battery | grep temperature; wm user-rotation lock 0' | tr -d '\r' | sed "s/^/$L $R/" | tee -a "$B/notes.txt"
$A shell 'am start -n com.termux/.app.TermuxActivity' >/dev/null 2>&1; sleep 6
for i in warm 1 2 3 4 5 6 7 8 9 10; do
  t=$($A shell 'am force-stop com.termux; sleep 2; am start -W -n com.termux/.app.TermuxActivity' | tr -d '\r' | awk -F': ' '/^LaunchState/{s=$2} /^TotalTime/{t=$2} /^WaitTime/{w=$2} END{print s "\t" t "\t" w}')
  [ "$i" = warm ] || printf '%s\t%s\t%s\t%s\n' "$L" "$R" "$i" "$t" | tee -a "$B/start.tsv"; sleep 4
done
"$D" home >/dev/null 2>&1; sleep 2
acts "Home and Workspace 1" wall.widgets workspace.go.1 wall.widgets
acts "Home and the Assistant" wall.widgets wall.assistant wall.widgets
acts "Workspace 1 and 2" workspace.go.1 workspace.go.2 workspace.go.1
acts "Overview" workspace.go.1 overview.toggle overview.toggle
acts "Keyboard" workspace.go.1 keyboard.show keyboard.hide
acts "Drawer" wall.widgets app.open_app_drawer wall.widgets
"$D" home >/dev/null 2>&1; exit 0
