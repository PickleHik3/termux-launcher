#!/usr/bin/env bash
# The heavy-mix round: Claude Code, nvim and two terminal-browser windows open at once, measured
# phase by phase (idle, text, browser, browser-offscreen, browser-offscreen-gestures) with a
# perfetto trace, gfxinfo, meminfo and the terminal's own performance counters per phase. The
# report is scripts/perf-heavy-mix-report.py.
#
# Usage: DEVICE=<serial> [LABEL=<build/engine label>] [PHASE_SECONDS=20] [ROUNDS=2] \
#          scripts/perf-heavy-mix.sh <outdir> [scenario]
#
# The scenario defaults to scripts/perf-scenarios/heavy-mix.txt (grammar in its header). Output:
# <outdir>/run.txt and <outdir>/<round>/<phase>/{trace.pftrace,gfxinfo.txt,meminfo-app.txt,
# meminfo-windows.txt,terminal-performance.json}.
#
# This DRIVES THE PHONE: it opens windows and sends swipes. Run it only on a device whose owner
# agreed (AGENTS.md), with the launcher in front. Every input is gated in the same adb command on
# the launcher being the top resumed activity, and the whole run aborts on the first miss. Windows
# the run opened are closed at the end, and on error.
#
# TB_PRESENTER (auto|full|patched|animation) and TB_TILES (auto|on|off) set terminal-browser's
# render.presenter and render.tiles for the run and restore them afterwards; PHASES=a,b runs only
# those phases.
#
# Needs: adb, a debuggable build (run-as), perfetto on the device, and terminal-browser, nvim and
# claude installed in Termux. DRY_RUN=1 only parses the scenario and prints it (no DEVICE needed).
set -euo pipefail

SCRIPT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
OUT="${1:-}"
SCENARIO="${2:-$SCRIPT_DIR/perf-scenarios/heavy-mix.txt}"
PKG=com.termux
PBTXT="$SCRIPT_DIR/perf-scenarios/heavy-mix.pbtxt"
PHASE_SECONDS="${PHASE_SECONDS:-20}"
ROUNDS="${ROUNDS:-2}"
SETTLE="${SETTLE:-8}"
CLAUDE_MODEL="${CLAUDE_MODEL:-haiku}"
# terminal-browser's global render settings for this run; empty leaves them as they are.
TB_PRESENTER="${TB_PRESENTER:-}"
TB_TILES="${TB_TILES:-}"
# A comma list of phase names to run (default: all), for a variant round without the text phases.
PHASES="${PHASES:-}"
TB_BIN=/data/data/com.termux/files/home/.local/bin/terminal-browser
WORKDIR="${WORKDIR:-/data/data/com.termux/files/home/perf-heavy-mix}"
LABEL="${LABEL:-unlabelled}"
DRY_RUN="${DRY_RUN:-0}"
DEVICE_TMP=/data/misc/perfetto-traces
# Termux's own environment, as docs/agents/device-map.md gives it for run-as.
# shellcheck disable=SC2016  # expands on the device
PRELUDE='P=/data/data/com.termux/files; export HOME=$P/home PREFIX=$P/usr TMPDIR=$P/usr/tmp PATH=$P/usr/bin:/system/bin LD_PRELOAD=$P/usr/lib/libtermux-exec-ld-preload.so TERMUX_EXEC__SYSTEM_LINKER_EXEC__MODE=disable; cd $HOME'
# The gate: the launcher is the top resumed activity (the developer is not using another app).
GATE="dumpsys activity activities | grep -q 'topResumedActivity.*com.termux/.app.TermuxActivity'"

die() {
  echo "perf-heavy-mix: $*" >&2
  exit 1
}

usage() {
  echo "Usage: DEVICE=<serial> [LABEL=..] [PHASE_SECONDS=20] [ROUNDS=2] $0 <outdir> [scenario]" >&2
  exit 2
}

[ -n "$OUT" ] || usage
[ -f "$SCENARIO" ] || die "scenario not found: $SCENARIO"
[ "$DRY_RUN" = 1 ] || [ -n "${DEVICE:-}" ] || usage

# --- scenario ---------------------------------------------------------------------------------
# PHASE_NAMES[i]; PHASE_WINDOWS[i] one "title|nofocus|reopen|command" per line; PHASE_GESTURES[i] the
# gesture lines. Comment lines start with '#'; a window command may contain '#'.
declare -a PHASE_NAMES=() PHASE_WINDOWS=() PHASE_GESTURES=()
parse_scenario() {
  local line trimmed cmd rest title nofocus reopen n=-1
  while IFS= read -r line || [ -n "$line" ]; do
    trimmed="${line#"${line%%[![:space:]]*}"}"
    case "$trimmed" in '' | '#'*) continue ;; esac
    read -r cmd rest <<<"$trimmed"
    case "$cmd" in
      phase)
        [ -n "$rest" ] || die "scenario: 'phase' needs a name"
        n=$((n + 1))
        PHASE_NAMES[n]="$rest" PHASE_WINDOWS[n]="" PHASE_GESTURES[n]=""
        ;;
      window)
        [ "$n" -ge 0 ] || die "scenario: 'window' before any 'phase'"
        [[ "$rest" == *" -- "* ]] || die "scenario: window line needs ' -- ': $trimmed"
        title="${rest%% *}"
        nofocus=0 reopen=0
        [[ "${rest%% -- *}" == *" --no-focus"* ]] && nofocus=1
        [[ "${rest%% -- *}" == *" --reopen"* ]] && reopen=1
        PHASE_WINDOWS[n]+="$title|$nofocus|$reopen|${rest#* -- }"$'\n'
        ;;
      swipe | hold | tap | sleep | repeat | end)
        [ "$n" -ge 0 ] || die "scenario: gesture before any 'phase'"
        PHASE_GESTURES[n]+="$trimmed"$'\n'
        ;;
      *) die "scenario: unknown line '$trimmed'" ;;
    esac
  done <"$SCENARIO"
  [ "$n" -ge 0 ] || die "scenario: no phases"
}
parse_scenario

# Phases to run: indices into PHASE_NAMES.
declare -a RUN_PHASES=()
for i in "${!PHASE_NAMES[@]}"; do
  if [ -z "$PHASES" ] || [[ ",$PHASES," == *",${PHASE_NAMES[i]},"* ]]; then RUN_PHASES+=("$i"); fi
done
[ "${#RUN_PHASES[@]}" -gt 0 ] || die "PHASES='$PHASES' matches no phase in the scenario"
if [ -n "$PHASES" ]; then
  IFS=, read -r -a wanted <<<"$PHASES"
  for w in "${wanted[@]}"; do
    [[ " ${PHASE_NAMES[*]} " == *" $w "* ]] || die "PHASES: no phase named '$w' (have: ${PHASE_NAMES[*]})"
  done
fi

if [ "$DRY_RUN" = 1 ]; then
  for i in "${!PHASE_NAMES[@]}"; do
    echo "phase ${PHASE_NAMES[i]}"
    while IFS= read -r l; do [ -n "$l" ] && echo "  window $l"; done <<<"${PHASE_WINDOWS[i]}"
    while IFS= read -r l; do [ -n "$l" ] && echo "  gesture $l"; done <<<"${PHASE_GESTURES[i]}"
  done
  exit 0
fi

# --- device -----------------------------------------------------------------------------------
adb_() { adb -s "$DEVICE" "$@"; }
sh_() { adb_ shell "$@" | tr -d '\r'; }
# A script on stdin, run as the app user in Termux's environment (no quoting through two shells).
runas() { printf '%s; %s\n' "$PRELUDE" "$1" | adb_ shell "run-as $PKG sh" | tr -d '\r'; }

# One adb call that checks the gate and then does the input; a miss aborts the whole run.
gated() {
  adb_ shell "$GATE && $*" >/dev/null || die "the launcher is not in front (or adb failed): aborting, nothing more is sent"
}

# The windows this run has open: ids, and the "title|nofocus|reopen|command" each came from.
declare -a OPENED=() SPECS=()
close_all() {
  local id
  for id in "${OPENED[@]:-}"; do
    [ -n "$id" ] && runas "launcherctl window close $id" >/dev/null 2>&1 || true
  done
  OPENED=() SPECS=()
}
PREV_PRESENTER="" PREV_TILES=""
cleanup() {
  local rc=$?
  trap - EXIT
  close_all
  # Put terminal-browser's settings back as they were.
  [ -n "$TB_PRESENTER" ] && [ -n "$PREV_PRESENTER" ] && runas "$TB_BIN config set render.presenter $PREV_PRESENTER" >/dev/null 2>&1
  [ -n "$TB_TILES" ] && [ -n "$PREV_TILES" ] && runas "$TB_BIN config set render.tiles $PREV_TILES" >/dev/null 2>&1
  adb_ shell "rm -f $DEVICE_TMP/heavy-mix-*.pftrace" >/dev/null 2>&1 || true
  exit $rc
}

# Gesture player: perf-frametime.sh's grammar, minus its drag-in-progress actions. Coordinates
# are thousandths of the screen.
px() { echo $(($1 * W / 1000)); }
py() { echo $(($1 * H / 1000)); }
declare -a G=()
play() {
  local to=$2 i=$1 cmd a b c d e depth j n
  while [ "$i" -lt "$to" ]; do
    read -r cmd a b c d e <<<"${G[$i]}"
    case "$cmd" in
      swipe) gated input swipe "$(px "$a")" "$(py "$b")" "$(px "$c")" "$(py "$d")" "${e:-250}" ;;
      tap) gated input tap "$(px "$a")" "$(py "$b")" ;;
      hold)
        # press, hold e ms, then drag to c,d: one on-device sequence so the hold is real
        gated "input motionevent DOWN $(px "$a") $(py "$b"); sleep $(awk -v m="$e" 'BEGIN { print m / 1000 }');" \
          "input motionevent MOVE $(px "$c") $(py "$d"); input motionevent UP $(px "$c") $(py "$d")"
        ;;
      sleep) sleep "$a" ;;
      repeat)
        depth=1 j=$((i + 1))
        while [ "$j" -lt "$to" ] && [ "$depth" -gt 0 ]; do
          case "${G[$j]%% *}" in repeat) depth=$((depth + 1)) ;; end) depth=$((depth - 1)) ;; esac
          j=$((j + 1))
        done
        [ "$depth" -eq 0 ] || die "scenario: 'repeat' has no 'end'"
        for ((n = 0; n < a; n++)); do play $((i + 1)) $((j - 1)); done
        i=$j
        continue
        ;;
      end) die "scenario: stray 'end'" ;;
      *) die "scenario: unknown gesture '$cmd'" ;;
    esac
    i=$((i + 1))
  done
}

# The debug API's terminal.state through curl on the device; $1 is the arguments JSON.
terminal_state() {
  runas "curl -s -m 15 -X POST -H \"Authorization: Bearer \$(cat ~/.launcherctl/token)\" \
-H 'Content-Type: application/json' \
--data '{\"tool\":\"terminal.state\",\"arguments\":$1,\"confirm\":true}' \
\"\$(cat ~/.launcherctl/endpoint)/v1/agent/execute\""
}

# --- preflight --------------------------------------------------------------------------------
[ -f "$PBTXT" ] || die "missing $PBTXT"
adb_ get-state >/dev/null 2>&1 || die "no device with serial '$DEVICE'"
trap cleanup EXIT
sh_ "$GATE && echo ok" | grep -q ok || die "the launcher is not in front: the developer may be using the phone; not starting"

missing=""
for c in /data/data/com.termux/files/home/.local/bin/terminal-browser \
  /data/data/com.termux/files/home/.local/bin/claude /data/data/com.termux/files/usr/bin/nvim; do
  [ -n "$(runas "[ -x $c ] && echo y" || true)" ] || missing+=" $c"
done
for c in launcherctl curl; do
  [ -n "$(runas "command -v $c" || true)" ] || missing+=" $c"
done
for f in anim.html big.c scroll.vim task.txt; do
  [ -n "$(runas "[ -f $WORKDIR/$f ] && echo y" || true)" ] || missing+=" $WORKDIR/$f"
done
[ -z "$missing" ] || die "missing on the device:$missing (install them, then run again)"

read -r W H < <(sh_ wm size | awk -F'[ x]+' '/Override size/ { o = $3 " " $4 } /Physical size/ { p = $3 " " $4 } END { print (o != "" ? o : p) }')
[[ "$W" =~ ^[0-9]+$ && "$H" =~ ^[0-9]+$ ]] || die "wm size parse: screen size not found"

# The engine is read from the app's preferences, so a label cannot misstate it ("ghostty" is Fast;
# absent or "standard" is Standard).
ENGINE="$(runas "sed -n 's/.*name=\"terminal_engine\">\([^<]*\)<.*/\1/p' /data/data/$PKG/shared_prefs/${PKG}_preferences.xml" | head -1)"
ENGINE="${ENGINE:-standard}"

tb_get() { runas "env -u LD_PRELOAD $TB_BIN config get $1" | tail -1 | awk "{print \$NF}"; }
PREV_PRESENTER="$(tb_get render.presenter)"
PREV_TILES="$(tb_get render.tiles)"
if [ -n "$TB_PRESENTER" ]; then
  runas "env -u LD_PRELOAD $TB_BIN config set render.presenter $TB_PRESENTER" >/dev/null || die "could not set render.presenter"
fi
if [ -n "$TB_TILES" ]; then
  runas "env -u LD_PRELOAD $TB_BIN config set render.tiles $TB_TILES" >/dev/null || die "could not set render.tiles"
fi
EFF_PRESENTER="$(tb_get render.presenter)"
EFF_TILES="$(tb_get render.tiles)"

mkdir -p "$OUT"
{
  echo "build: $(sh_ dumpsys package "$PKG" | awk -F= '/versionName=/ { print $2; exit }')"
  echo "label: $LABEL"
  echo "engine: $ENGINE"
  echo "claude_model: $CLAUDE_MODEL"
  echo "tb_presenter: $EFF_PRESENTER"
  echo "tb_tiles: $EFF_TILES"
  echo "device: $(sh_ getprop ro.product.model) (Android $(sh_ getprop ro.build.version.release)), ${W}x$H"
  echo "scenario: $(basename "$SCENARIO"), phases run: ${PHASES:-all}"
  echo "phase_seconds: $PHASE_SECONDS rounds: $ROUNDS"
  echo "time: $(date -u +%Y-%m-%dT%H:%M:%SZ)"
} >"$OUT/run.txt"

open_window() { # "title|nofocus|reopen|command"
  local title nofocus reopen command flag="" id quoted
  IFS='|' read -r title nofocus reopen command <<<"$1"
  command="${command//@DIR@/$WORKDIR}"
  command="${command//@MODEL@/$CLAUDE_MODEL}"
  [ "$nofocus" = 1 ] && flag="--no-focus"
  # sh -c in the workload folder, so $(...) in the command expands there and relative names resolve.
  quoted="cd $WORKDIR && $command"
  quoted="${quoted//\'/\'\\\'\'}"
  id="$(runas "launcherctl window open --print-id --title '$title' $flag -- sh -c '$quoted'" | tail -1)"
  [ -n "$id" ] || die "window '$title' did not open"
  OPENED+=("$id")
  SPECS+=("$1")
}

# Windows marked --reopen are closed and opened again, so they are working during this phase.
reopen_marked() {
  local k specs=("${SPECS[@]:-}") ids=("${OPENED[@]:-}") flag
  OPENED=() SPECS=()
  for k in "${!specs[@]}"; do
    [ -n "${specs[k]}" ] || continue
    IFS='|' read -r _ _ flag _ <<<"${specs[k]}"
    if [ "$flag" = 1 ]; then
      runas "launcherctl window close ${ids[k]}" >/dev/null 2>&1 || true
      open_window "${specs[k]}"
    else
      OPENED+=("${ids[k]}")
      SPECS+=("${specs[k]}")
    fi
  done
}

record_phase() { # round phase-name
  local dir="$OUT/$1/$2" name="heavy-mix-$1-$2" cfg frames janky pss
  mkdir -p "$dir"
  sleep "$SETTLE"
  sh_ dumpsys gfxinfo "$PKG" reset >/dev/null
  terminal_state '{"resetPerformance":true}' >/dev/null || echo "perf-heavy-mix: terminal.state reset failed" >&2
  cfg="$(sed "s/@DURATION_MS@/$((PHASE_SECONDS * 1000))/" "$PBTXT")"
  # The config goes in on stdin; the trace stops itself at its duration.
  printf '%s\n' "$cfg" | adb_ shell "perfetto --txt -c - -o $DEVICE_TMP/$name.pftrace" >"$dir/perfetto.log" 2>&1 &
  local pf=$!
  sleep 2
  if [ -n "${PHASE_GESTURES[$3]}" ]; then
    G=()
    while IFS= read -r l; do [ -n "$l" ] && G+=("$l"); done <<<"${PHASE_GESTURES[$3]}"
    play 0 "${#G[@]}"
  fi
  wait "$pf" || die "perfetto failed: see $dir/perfetto.log"
  sh_ dumpsys gfxinfo "$PKG" >"$dir/gfxinfo.txt"
  sh_ dumpsys meminfo "$PKG" >"$dir/meminfo-app.txt"
  sh_ dumpsys meminfo "$PKG:linuxwindows" >"$dir/meminfo-windows.txt" || true
  terminal_state '{}' >"$dir/terminal-performance.json" || true
  adb_ pull "$DEVICE_TMP/$name.pftrace" "$dir/trace.pftrace" >/dev/null || die "could not pull the trace"
  adb_ shell rm -f "$DEVICE_TMP/$name.pftrace"
  frames="$(sed -n 's/^ *Total frames rendered: *\([0-9]*\).*/\1/p' "$dir/gfxinfo.txt" | head -1)"
  janky="$(sed -n 's/^ *Janky frames: *\([0-9]*\).*/\1/p' "$dir/gfxinfo.txt" | head -1)"
  pss="$(awk '/^ *TOTAL PSS:/ { print $3; exit } /^ *TOTAL +[0-9]/ { print $2; exit }' "$dir/meminfo-app.txt")"
  echo "round $1 phase $2: ${frames:-?} frames, ${janky:-?} janky, PSS ${pss:-?} KB -> $dir"
}

for ((r = 1; r <= ROUNDS; r++)); do
  for i in "${RUN_PHASES[@]}"; do
    reopen_marked
    while IFS= read -r spec; do
      [ -n "$spec" ] && open_window "$spec"
    done <<<"${PHASE_WINDOWS[i]}"
    record_phase "$r" "${PHASE_NAMES[i]}" "$i"
  done
  close_all
done
echo "done: $OUT (report: scripts/perf-heavy-mix-report.py $OUT)"
