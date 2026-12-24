#!/usr/bin/env bash
# The Linux windows round: Linux GUI clients on the Wayland Display (GL, GTK, terminals, browsers, a
# desktop session; each through Xwayland and natively) measured phase by phase with a perfetto
# trace, gfxinfo, meminfo and the device's power state. Phases do not accumulate: each one closes
# what the last opened and starts its own. The report is scripts/perf-linux-windows-report.py.
#
# Usage: DEVICE=<serial> [LABEL=<build label>] [PHASE_SECONDS=20] [ROUNDS=2] [SETTLE=8] \
#          [PHASES=a,b] scripts/perf-linux-windows.sh <outdir> [scenario]
#
# The scenario defaults to scripts/perf-scenarios/linux-windows.txt (grammar in its header). Output:
# <outdir>/run.txt and <outdir>/<round>/<phase>/{trace.pftrace,gfxinfo.txt,meminfo-launcher.txt,
# meminfo-compositor.txt,pss-all.txt,power-sysfs.txt,winsize.txt,clients.txt,state.txt,display.txt,
# xfwm-compositing.txt (session phases),client-<name>.log,client-<name>.env}.
#
# This DRIVES THE PHONE: it opens Linux windows (hand-launched clients and launcherctl) and sends
# swipes. Run it only on a device whose owner agreed (AGENTS.md), with the launcher in front. Every
# launch and input is gated, in the same adb command, on the launcher being the top resumed activity,
# and the whole run aborts on the first miss. Everything the run opened is closed at the end and on
# error: clients by an environment tag only they carry (never another process), terminal windows by
# launcherctl, a desktop session by stopping its own shell. Browser profiles are fresh temporary
# folders, removed at the end. It never uses `input text` or `input keyevent`. The one thing it
# changes in a desktop session is xfwm4's compositing key, and only for a phase that says
# `xfwm-compositing on|off|flip`: the value it read is written back before the session is closed
# and on any abort. It reads brightness and never sets it. Battery, brightness, per-process PSS and
# the client window sizes are recorded for every phase.
#
# Other variables: WORKDIR (the workload folder with anim.html and big.c), GPU profile lines come
# from `launcherctl x11 gpu --env`, HOST_STOP_WAIT (seconds to wait for the compositor to exit
# between phases, default 45; 0 skips: phases then share a warm compositor), MESA_OVERLAY=0 (do not
# use the patched Mesa for native Wayland GL), REFRESH_HZ (override the detected refresh rate).
#
# Needs: adb, a debuggable build (run-as), perfetto on the device, and the Linux apps the scenario
# names installed in Termux, plus python3, nc or socat there (to start the compositor, which starts
# on the first connection to its socket). DRY_RUN=1 only parses the scenario (no DEVICE needed).
set -euo pipefail

SCRIPT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
OUT="${1:-}"
SCENARIO="${2:-$SCRIPT_DIR/perf-scenarios/linux-windows.txt}"
PKG=com.termux
HOST_PROC="$PKG:linuxwindows"
PBTXT="$SCRIPT_DIR/perf-scenarios/linux-windows.pbtxt"
FILES_DIR="$SCRIPT_DIR/perf-scenarios/linux-windows-files"
PHASE_SECONDS="${PHASE_SECONDS:-20}"
ROUNDS="${ROUNDS:-2}"
SETTLE="${SETTLE:-8}"
PHASES="${PHASES:-}"
HOST_STOP_WAIT="${HOST_STOP_WAIT:-45}"
MESA_OVERLAY="${MESA_OVERLAY:-1}"
WORKDIR="${WORKDIR:-/data/data/$PKG/files/home/perf-heavy-mix}"
LABEL="${LABEL:-unlabelled}"
DRY_RUN="${DRY_RUN:-0}"
DEVICE_TMP=/data/misc/perfetto-traces
# Where the run keeps its scripts, logs and profile folders on the device (inside the prefix's tmp).
RUN_DIR_NAME=tl-perf-lw
# @FILES@ in a scenario: the shipped workload files, copied there at the start (expands on the device).
# shellcheck disable=SC2016
FILES_REF='$TMPDIR/'"$RUN_DIR_NAME/files"
TAG="tlperf-$(date +%s)-$$"
# Termux's own environment, as docs/agents/device-map.md gives it for run-as.
# shellcheck disable=SC2016  # expands on the device
PRELUDE="P=/data/data/$PKG/files; "'export HOME=$P/home PREFIX=$P/usr TMPDIR=$P/usr/tmp PATH=$P/usr/bin:/system/bin LD_PRELOAD=$P/usr/lib/libtermux-exec-ld-preload.so TERMUX_EXEC__SYSTEM_LINKER_EXEC__MODE=disable; cd $HOME'
# The gate: the launcher is the top resumed activity (the developer is not using another app).
GATE="dumpsys activity activities | grep -q 'topResumedActivity.*$PKG/.app.TermuxActivity'"

die() {
  echo "perf-linux-windows: $*" >&2
  exit 1
}

usage() {
  echo "Usage: DEVICE=<serial> [LABEL=..] [PHASE_SECONDS=20] [ROUNDS=2] [SETTLE=8] [PHASES=a,b] $0 <outdir> [scenario]" >&2
  exit 2
}

[ -n "$OUT" ] || usage
[ -f "$SCENARIO" ] || die "scenario not found: $SCENARIO"
[ "$DRY_RUN" = 1 ] || [ -n "${DEVICE:-}" ] || usage

# --- scenario ---------------------------------------------------------------------------------
# PHASE_NAMES[i]; PHASE_CLIENTS[i] one "name|route|profile|command" per line; PHASE_WINDOWS[i] one
# "title|command"; PHASE_SESSIONS[i] one "id|manual"; PHASE_SETTLE[i] seconds; PHASE_GESTURES[i] the
# gesture lines; PHASE_SSETTLE[i] the session-settle seconds ("" = not set); PHASE_COMPOSITING[i]
# keep|on|off|flip ("" = not set). Comment lines start with '#'; a command may contain '#'.
declare -a PHASE_NAMES=() PHASE_CLIENTS=() PHASE_WINDOWS=() PHASE_SESSIONS=() PHASE_SETTLE=() PHASE_GESTURES=() PHASE_SSETTLE=() PHASE_COMPOSITING=()
declare -A VARS=()

# $1 with every @NAME@ replaced by its variable (the environment's value wins), three passes so a
# variable may use another.
expand() {
  local s="$1" name value
  for _ in 1 2 3; do
    for name in "${!VARS[@]}"; do
      value="${!name-}"
      [ -n "$value" ] || value="${VARS[$name]}"
      s="${s//@$name@/$value}"
    done
  done
  s="${s//@DIR@/$WORKDIR}"
  s="${s//@FILES@/$FILES_REF}"
  printf '%s' "$s"
}

# Whether phase $1 starts a client inside its desktop session (route session).
phase_has_session_client() {
  local l
  while IFS= read -r l; do
    [[ "$l" == *"|session|"* ]] && return 0
  done <<<"${PHASE_CLIENTS[$1]}"
  return 1
}

parse_scenario() {
  local line trimmed cmd rest name route profile body title id manual n=-1
  while IFS= read -r line || [ -n "$line" ]; do
    trimmed="${line#"${line%%[![:space:]]*}"}"
    case "$trimmed" in '' | '#'*) continue ;; esac
    read -r cmd rest <<<"$trimmed"
    case "$cmd" in
      var)
        name="${rest%% *}"
        [[ "$name" =~ ^[A-Z][A-Z0-9_]*$ && "$rest" == *" "* ]] || die "scenario: 'var NAME VALUE': $trimmed"
        VARS[$name]="${rest#* }"
        ;;
      phase)
        [ -n "$rest" ] || die "scenario: 'phase' needs a name"
        n=$((n + 1))
        PHASE_NAMES[n]="$rest" PHASE_CLIENTS[n]="" PHASE_WINDOWS[n]="" PHASE_SESSIONS[n]=""
        PHASE_SETTLE[n]=0 PHASE_GESTURES[n]="" PHASE_SSETTLE[n]="" PHASE_COMPOSITING[n]=""
        ;;
      session-settle)
        [ "$n" -ge 0 ] || die "scenario: 'session-settle' before any 'phase'"
        [[ "$rest" =~ ^[0-9]+$ ]] || die "scenario: 'session-settle' needs whole seconds: $trimmed"
        PHASE_SSETTLE[n]="$rest"
        ;;
      xfwm-compositing)
        [ "$n" -ge 0 ] || die "scenario: 'xfwm-compositing' before any 'phase'"
        [[ "$rest" == keep || "$rest" == on || "$rest" == off || "$rest" == flip ]] ||
          die "scenario: 'xfwm-compositing' is keep, on, off or flip: $trimmed"
        PHASE_COMPOSITING[n]="$rest"
        ;;
      settle)
        [ "$n" -ge 0 ] || die "scenario: 'settle' before any 'phase'"
        [[ "$rest" =~ ^[0-9]+$ ]] || die "scenario: 'settle' needs whole seconds: $trimmed"
        PHASE_SETTLE[n]="$rest"
        ;;
      client)
        [ "$n" -ge 0 ] || die "scenario: 'client' before any 'phase'"
        [[ "$rest" == *" -- "* ]] || die "scenario: client line needs ' -- ': $trimmed"
        read -r name route profile <<<"${rest%% -- *}"
        [ -n "$name" ] || die "scenario: client needs a name: $trimmed"
        [[ "$route" == x11 || "$route" == wl || "$route" == session ]] || die "scenario: client route must be x11, wl or session: $trimmed"
        [[ "$profile" == gpu || "$profile" == software ]] || die "scenario: client profile must be gpu or software: $trimmed"
        body="${rest#* -- }"
        # @OZONE@ is the --ozone-platform value for the route.
        if [ "$route" = x11 ] || [ "$route" = session ]; then body="${body//@OZONE@/x11}"; else body="${body//@OZONE@/wayland}"; fi
        PHASE_CLIENTS[n]+="$name|$route|$profile|$(expand "$body")"$'\n'
        ;;
      window)
        [ "$n" -ge 0 ] || die "scenario: 'window' before any 'phase'"
        [[ "$rest" == *" -- "* ]] || die "scenario: window line needs ' -- ': $trimmed"
        title="${rest%% *}"
        PHASE_WINDOWS[n]+="$title|$(expand "${rest#* -- }")"$'\n'
        ;;
      session)
        [ "$n" -ge 0 ] || die "scenario: 'session' before any 'phase'"
        read -r id manual <<<"$rest"
        [ -n "$id" ] || die "scenario: 'session' needs an id"
        [ -z "$manual" ] || [ "$manual" = --manual-close ] || die "scenario: session takes only --manual-close: $trimmed"
        PHASE_SESSIONS[n]+="$id|$([ -n "$manual" ] && echo 1 || echo 0)"$'\n'
        ;;
      swipe | hold | tap | sleep | repeat | end)
        [ "$n" -ge 0 ] || die "scenario: gesture before any 'phase'"
        PHASE_GESTURES[n]+="$trimmed"$'\n'
        ;;
      *) die "scenario: unknown line '$trimmed'" ;;
    esac
  done <"$SCENARIO"
  [ "$n" -ge 0 ] || die "scenario: no phases"
  local i sessions
  for i in "${!PHASE_NAMES[@]}"; do
    sessions="$(printf '%s' "${PHASE_SESSIONS[i]}" | grep -c . || true)"
    if phase_has_session_client "$i"; then
      [ "$sessions" -eq 1 ] || die "scenario: phase ${PHASE_NAMES[i]} has a 'session' client, so it needs exactly one 'session' line"
    fi
    if [ -n "${PHASE_COMPOSITING[i]}" ] && [ "$sessions" -lt 1 ]; then
      die "scenario: phase ${PHASE_NAMES[i]} has 'xfwm-compositing' but no 'session'"
    fi
    if [ -n "${PHASE_SSETTLE[i]}" ] && [ "$sessions" -lt 1 ]; then
      die "scenario: phase ${PHASE_NAMES[i]} has 'session-settle' but no 'session'"
    fi
  done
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
    [ "${PHASE_SETTLE[i]}" -gt 0 ] && echo "  settle ${PHASE_SETTLE[i]}"
    [ -z "${PHASE_SSETTLE[i]}" ] || echo "  session-settle ${PHASE_SSETTLE[i]}"
    [ -z "${PHASE_COMPOSITING[i]}" ] || echo "  xfwm-compositing ${PHASE_COMPOSITING[i]}"
    while IFS= read -r l; do [ -n "$l" ] && echo "  client $l"; done <<<"${PHASE_CLIENTS[i]}"
    while IFS= read -r l; do [ -n "$l" ] && echo "  window $l"; done <<<"${PHASE_WINDOWS[i]}"
    while IFS= read -r l; do [ -n "$l" ] && echo "  session ${l%|*}|manual=${l##*|}"; done <<<"${PHASE_SESSIONS[i]}"
    while IFS= read -r l; do [ -n "$l" ] && echo "  gesture $l"; done <<<"${PHASE_GESTURES[i]}"
  done
  echo "run: $(for i in "${RUN_PHASES[@]}"; do printf '%s ' "${PHASE_NAMES[i]}"; done | sed 's/ $//')"
  exit 0
fi

# --- device -----------------------------------------------------------------------------------
adb_() { adb -s "$DEVICE" "$@"; }
sh_() { adb_ shell "$@" | tr -d '\r'; }
# A script on stdin, run as the app user in Termux's environment (no quoting through two shells).
runas() { printf '%s; %s\n' "$PRELUDE" "$1" | adb_ shell "run-as $PKG sh" | tr -d '\r'; }
# The same, but only while the launcher is in front: the gate and the script share one adb command,
# and a miss aborts the whole run.
runas_gated() {
  local out
  out="$(printf '%s; %s\n' "$PRELUDE" "$1" | adb_ shell "$GATE || { echo GATE_MISS; exit 3; }; run-as $PKG sh" | tr -d '\r')" ||
    die "adb failed: aborting, nothing more is sent"
  case "$out" in *GATE_MISS*) die "the launcher is not in front: aborting, nothing more is sent" ;; esac
  printf '%s\n' "$out"
}
# One adb call that checks the gate and then does the input.
gated() {
  adb_ shell "$GATE && $*" >/dev/null || die "the launcher is not in front (or adb failed): aborting, nothing more is sent"
}

# Device-side snippets (run through runas), kept as plain text so nothing is quoted twice.
read -r -d '' DEV_TAGGED <<'EOF' || true
for d in /proc/[0-9]*; do
  [ -O "$d" ] || continue
  tr '\0' '\n' < "$d/environ" 2>/dev/null | grep -qx "TL_PERF_LW=$TAG" && echo "${d#/proc/}"
done
EOF
read -r -d '' DEV_HOST <<'EOF' || true
for d in /proc/[0-9]*; do
  [ -O "$d" ] || continue
  [ "$(tr -d '\0' < "$d/cmdline" 2>/dev/null)" = "$HOSTPROC" ] && { echo "${d#/proc/}"; break; }
done
EOF
# Every Xwayland: "<pid> <display>" per line (the display read from its command line, else from the
# lock file that holds its pid), nothing while none runs. A desktop session in a window has its own
# rootful one beside the shared rootless one, so a display equal to $SKIPDISP (the session's) is left
# out when the caller wants the shared one.
read -r -d '' DEV_XWAYLAND <<'EOF' || true
for d in /proc/[0-9]*; do
  [ -O "$d" ] || continue
  a="$(tr '\0' ' ' < "$d/cmdline" 2>/dev/null)" || continue
  case "$a" in
    Xwayland | Xwayland\ * | */Xwayland | */Xwayland\ *)
      pid="${d#/proc/}"; disp=""
      for w in $a; do case "$w" in :[0-9]*) disp="$w"; break ;; esac; done
      if [ -z "$disp" ]; then
        for l in "$TMPDIR"/.X*-lock; do
          [ -f "$l" ] || continue
          [ "$(tr -dc 0-9 < "$l")" = "$pid" ] && { n="${l##*/.X}"; disp=":${n%-lock}"; }
        done
      fi
      [ -n "$SKIPDISP" ] && [ "$disp" = "$SKIPDISP" ] && continue
      echo "$pid $disp" ;;
  esac
done
EOF
# Desktop session shells: a process whose environment names itself as the session (the launcher's
# own marker, exported by every session script before it execs).
read -r -d '' DEV_SESSIONS <<'EOF' || true
for d in /proc/[0-9]*; do
  [ -O "$d" ] || continue
  p="${d#/proc/}"
  tr '\0' '\n' < "$d/environ" 2>/dev/null | grep -qx "TERMUX_X11_SESSION_PID=$p" && echo "$p"
done
EOF
# The process whose environment carries everything the session exported (DISPLAY, the D-Bus address):
# xfwm4 or xfce4-session among the processes that name session $SESS, else the session shell.
read -r -d '' DEV_SESSION_ENVPID <<'EOF' || true
best="$SESS"
for d in /proc/[0-9]*; do
  [ -O "$d" ] || continue
  tr '\0' '\n' < "$d/environ" 2>/dev/null | grep -qx "TERMUX_X11_SESSION_PID=$SESS" || continue
  c="$(tr '\0' ' ' < "$d/cmdline" 2>/dev/null)"
  case "$c" in
    xfwm4* | */xfwm4* | xfce4-session* | */xfce4-session*) best="${d#/proc/}"; break ;;
  esac
done
echo "$best"
EOF
# The environment of process $ENVPID as `export NAME='value'` lines in $OUTF (names only, values quoted).
read -r -d '' DEV_SESSION_ENVFILE <<'EOF' || true
tr '\0' '\n' < "/proc/$ENVPID/environ" 2>/dev/null |
  sed -e "s/'/'\\\\''/g" -e "s/^\([A-Za-z_][A-Za-z0-9_]*\)=\(.*\)\$/export \1='\2'/" |
  grep '^export ' | grep -v '^export _=' > "$OUTF"
wc -l < "$OUTF"
EOF
# xfwm4's compositing key in the session's environment ($ENVF): the value, UNSET (the key was never
# set: Xfce's default, compositing on), NO_XFCONF, SET_FAILED, RESET_FAILED or READ_FAILED. With $SETV
# (true or false) it sets the key first (--create: a key that was never set has to be made); with
# $RESETV=1 it resets the key to its default first (what puts back a key that was never set).
read -r -d '' DEV_XFWM <<'EOF' || true
. "$ENVF"
T=""; command -v timeout >/dev/null 2>&1 && T="timeout 15"
command -v xfconf-query >/dev/null 2>&1 || { echo NO_XFCONF; exit 0; }
if [ -n "$SETV" ]; then $T xfconf-query -c xfwm4 -p /general/use_compositing --create -t bool -s "$SETV" >/dev/null 2>&1 || { echo SET_FAILED; exit 0; }; fi
if [ "$RESETV" = 1 ]; then $T xfconf-query -c xfwm4 -p /general/use_compositing -r >/dev/null 2>&1 || { echo RESET_FAILED; exit 0; }; fi
out="$($T xfconf-query -c xfwm4 -p /general/use_compositing 2>&1)"; rc=$?
if [ "$rc" -eq 0 ]; then echo "$out"; else
  case "$out" in *"does not exist"* | *"not exist"*) echo UNSET ;; *) echo READ_FAILED ;; esac
fi
EOF
# Every process of the app's user: pid, parent pid, PSS in kB (smaps_rollup), command line.
read -r -d '' DEV_PSS <<'EOF' || true
for d in /proc/[0-9]*; do
  [ -O "$d" ] || continue
  p="${d#/proc/}"
  pss="$(sed -n 's/^Pss:[[:space:]]*\([0-9]*\) kB.*/\1/p' "$d/smaps_rollup" 2>/dev/null | head -1)"
  [ -n "$pss" ] || continue
  pp="$(sed -n 's/^PPid:[[:space:]]*//p' "$d/status" 2>/dev/null | head -1)"
  c="$(tr '\0' ' ' < "$d/cmdline" 2>/dev/null)"
  printf '%s\t%s\t%s\t%s\n' "$p" "$pp" "$pss" "$c"
done
EOF
# The size of the largest visible X window of process $PID on display $DISP, "WxH", else "unknown".
read -r -d '' DEV_WINSIZE <<'EOF' || true
command -v xdotool >/dev/null 2>&1 || { echo unknown; exit 0; }
best=""; area=0
for w in $(DISPLAY="$DISP" xdotool search --onlyvisible --pid "$PID" 2>/dev/null); do
  g="$(DISPLAY="$DISP" xdotool getwindowgeometry "$w" 2>/dev/null | sed -n 's/^ *Geometry: *//p' | head -1)"
  case "$g" in [0-9]*x[0-9]*) ;; *) continue ;; esac
  a=$(( ${g%x*} * ${g#*x} ))
  [ "$a" -gt "$area" ] && { area="$a"; best="$g"; }
done
echo "${best:-unknown}"
EOF
# A 1 Hz sample of the battery's own counters for $N seconds: "<epoch> <current_now uA> <voltage_now uV>",
# each field read on its own and NA when that one could not be read (never an empty field, which a
# split on blanks would close up).
read -r -d '' DEV_POWER <<'EOF' || true
f=/sys/class/power_supply/battery
c="$(cat "$f/current_now" 2>/dev/null)"; v="$(cat "$f/voltage_now" 2>/dev/null)"
[ -n "$c$v" ] || { echo "unreadable: $f/current_now and $f/voltage_now"; exit 0; }
i=0
while [ "$i" -lt "$N" ]; do
  c="$(cat "$f/current_now" 2>/dev/null)"; v="$(cat "$f/voltage_now" 2>/dev/null)"
  echo "$(date +%s) ${c:-NA} ${v:-NA}"
  i=$((i + 1)); sleep 1
done
EOF
# The display panel's brightness as the backlight node reports it (adaptive brightness moves it while
# the setting stays put): "<value> backlight", else "unknown". Runs through adb shell, not run-as.
read -r -d '' DEV_BACKLIGHT <<'EOF' || true
for f in /sys/class/backlight/*/brightness; do
  [ -f "$f" ] || continue
  v="$(cat "$f" 2>/dev/null)"
  case "$v" in '' | *[!0-9]*) continue ;; esac
  echo "$v backlight"; exit 0
done
echo unknown
EOF
# Every X server of this app's user: "<pid> <display>", the server being the process that names itself
# "termux-x11 <package> ..." ($PKGNAME): the Single screen display's server.
read -r -d '' DEV_X11SERVERS <<'EOF' || true
for d in /proc/[0-9]*; do
  [ -O "$d" ] || continue
  a="$(tr '\0' ' ' < "$d/cmdline" 2>/dev/null)" || continue
  case "$a" in
    "termux-x11 $PKGNAME" | "termux-x11 $PKGNAME "*)
      disp=""
      for w in $a; do case "$w" in :[0-9]*) disp="$w"; break ;; esac; done
      echo "${d#/proc/} ${disp:-unknown}" ;;
  esac
done
EOF
# The desktop group by marker, not parentage: every process of the user whose environment carries
# TERMUX_X11_SESSION_PID=$SESS and not the run's tag (Xfce's bus and services reparent to init, so the
# tree misses them): "pid<TAB>ppid<TAB>pss kB<TAB>comm<TAB>command line".
read -r -d '' DEV_GROUP <<'EOF' || true
for d in /proc/[0-9]*; do
  [ -O "$d" ] || continue
  e="$(tr '\0' '\n' < "$d/environ" 2>/dev/null)" || continue
  printf '%s\n' "$e" | grep -qx "TERMUX_X11_SESSION_PID=$SESS" || continue
  printf '%s\n' "$e" | grep -qx "TL_PERF_LW=$TAG" && continue
  p="${d#/proc/}"
  pss="$(sed -n 's/^Pss:[[:space:]]*\([0-9]*\) kB.*/\1/p' "$d/smaps_rollup" 2>/dev/null | head -1)"
  pp="$(sed -n 's/^PPid:[[:space:]]*//p' "$d/status" 2>/dev/null | head -1)"
  m="$(tr -d '\n' < "$d/comm" 2>/dev/null)"
  c="$(tr '\0' ' ' < "$d/cmdline" 2>/dev/null)"
  printf '%s\t%s\t%s\t%s\t%s\n' "$p" "$pp" "${pss:-0}" "$m" "$c"
done
EOF
# Connects to the compositor's socket (which starts it) and holds the connection a few seconds.
read -r -d '' DEV_POKE <<'EOF' || true
S="$TMPDIR/wayland-0"
if command -v python3 >/dev/null 2>&1; then
  python3 -c 'import socket,sys,time; s=socket.socket(socket.AF_UNIX); s.connect(sys.argv[1]); time.sleep(5)' "$S" >/dev/null 2>&1 &
elif command -v nc >/dev/null 2>&1; then
  (sleep 5 | nc -U "$S") >/dev/null 2>&1 &
elif command -v socat >/dev/null 2>&1; then
  (sleep 5 | socat - "UNIX-CONNECT:$S") >/dev/null 2>&1 &
else
  echo NO_TOOL
fi
true
EOF

dev_tagged() { runas "TAG=$TAG; $DEV_TAGGED"; }
dev_host_pid() { runas "HOSTPROC='$HOST_PROC'; $DEV_HOST"; }
# The shared Xwayland (the first that is not the desktop session's own), and all of them.
dev_xwayland() { runas "SKIPDISP='$SESSION_DISPLAY'; $DEV_XWAYLAND" | sed -n 1p; }
dev_xwayland_all() { runas "SKIPDISP=''; $DEV_XWAYLAND"; }
dev_sessions() { runas "$DEV_SESSIONS" | sort -n; }
dev_x11servers() { runas "PKGNAME='$PKG'; $DEV_X11SERVERS" | sort -n; }

# What the run has open, for closing it.
declare -a OPENED=()        # launcher terminal window ids
declare -a SESSION_PIDS=()  # desktop session shells this run started
declare -a CLIENT_NAMES=() CLIENT_PIDS=() CLIENT_ROUTES=() CLIENT_PROFILES=() CLIENT_DIRS=() CLIENT_DISPLAYS=() CLIENT_CMDS=()
CLIENT_N=0
MANUAL_LEFT=""
# The phase's desktop session: its DISPLAY (":N"), the backend it landed on (window: a rootful
# Xwayland of its own; screen: the in-app X server), whether it was read yet, and xfwm4's
# compositing key (the one in force, and whether the run changed it and owes a restore).
SESSION_DISPLAY="" SESSION_BACKEND="" SESSION_READY=0
COMP_ORIG="" COMP_EFFECTIVE="" COMP_CHANGED=0
# The Single screen X server ("termux-x11 <package>") is not the run's to stop: the app has no route
# to stop it that a shell can reach, and a pid is never killed by name alone. The run records the
# servers that ran when it started (X11_PRE_PIDS: never the run's) and, at each phase start and
# record time, which run now: pre-existing or one that appeared during the run (run-started).
X11_PRE_PIDS=" " X11_AT_START=""
SESSION_ENVF="\$TMPDIR/$RUN_DIR_NAME/session.env"
# The device run folder is this run's only after the lock in it was taken (see take_run_lock); the
# marker file in it says a compositing restore is owed, which keeps a later run from taking it over.
RUN_OWNED=0
RESTORE_OWED_F="\$TMPDIR/$RUN_DIR_NAME/restore-owed"

# Alive means a process whose state is not Z (a zombie: exited, not reaped, /proc entry still there)
# or X (dead).
pid_alive() {
  [ -n "$(runas "s=\"\$(sed -n 's/^State:[[:space:]]*\\(.\\).*/\\1/p' /proc/$1/status 2>/dev/null)\"; case \"\$s\" in '' | Z | X) ;; *) echo y ;; esac")" ]
}

close_windows() {
  local id
  for id in "${OPENED[@]:-}"; do
    [ -n "$id" ] && runas "launcherctl window close $id" >/dev/null 2>&1 || true
  done
  OPENED=()
}

close_clients() {
  local n
  [ -n "$(dev_tagged 2>/dev/null || true)" ] || { CLIENT_NAMES=() CLIENT_PIDS=() CLIENT_ROUTES=() CLIENT_PROFILES=() CLIENT_DIRS=() CLIENT_DISPLAYS=() CLIENT_CMDS=(); return 0; }
  runas "TAG=$TAG; for p in \$($DEV_TAGGED); do kill -TERM \$p 2>/dev/null; done; true" >/dev/null 2>&1 || true
  for n in 1 2 3 4 5 6 7 8 9 10 11 12 13 14 15 16; do
    [ -n "$(dev_tagged 2>/dev/null || true)" ] || break
    sleep 0.5
  done
  runas "TAG=$TAG; for p in \$($DEV_TAGGED); do kill -KILL \$p 2>/dev/null; done; true" >/dev/null 2>&1 || true
  CLIENT_NAMES=() CLIENT_PIDS=() CLIENT_ROUTES=() CLIENT_PROFILES=() CLIENT_DIRS=() CLIENT_DISPLAYS=() CLIENT_CMDS=()
}

# xfwm4's compositing key as the session sees it ("true", "false", UNSET, NO_XFCONF, READ_FAILED,
# SET_FAILED, RESET_FAILED); $1 sets it first, $2 = reset resets it to Xfce's default first.
xfwm_get() {
  local reset=0
  [ "${2:-}" = reset ] && reset=1
  runas "ENVF=\"$SESSION_ENVF\"; SETV='${1:-}'; RESETV=$reset; $DEV_XFWM" | tail -1
}

# The line that puts xfwm4's compositing back by hand, for the original $1 ("unset" = reset).
comp_manual_cmd() {
  if [ "$1" = unset ]; then
    echo "xfconf-query -c xfwm4 -p /general/use_compositing -r"
  else
    echo "xfconf-query -c xfwm4 -p /general/use_compositing --create -t bool -s $1"
  fi
}

# Puts back the compositing value this run read, if the run changed it (a key that was never set goes
# back by a reset). Returns 1 and KEEPS the obligation when the restore cannot be verified (the bus
# is gone, the session is dead): the caller stops the run and the line to run by hand is printed.
restore_compositing() {
  [ "$COMP_CHANGED" = 1 ] || return 0
  local now
  for _ in 1 2 3; do
    if [ "$COMP_ORIG" = unset ]; then
      now="$(xfwm_get "" reset 2>/dev/null || true)"
      if [ "$now" = UNSET ]; then COMP_CHANGED=0; runas "rm -f \"$RESTORE_OWED_F\"" >/dev/null 2>&1 || true; return 0; fi
    else
      now="$(xfwm_get "$COMP_ORIG" 2>/dev/null || true)"
      if [ "$now" = "$COMP_ORIG" ]; then COMP_CHANGED=0; runas "rm -f \"$RESTORE_OWED_F\"" >/dev/null 2>&1 || true; return 0; fi
    fi
    sleep 1
  done
  echo "perf-linux-windows: WARNING: could not put xfwm4's compositing back to '$COMP_ORIG' (read back '$now'); the run stops. Restore it by hand in the desktop session: $(comp_manual_cmd "$COMP_ORIG")" >&2
  echo "compositing_not_restored: original $COMP_ORIG; by hand: $(comp_manual_cmd "$COMP_ORIG"); desktop session left open" >>"$OUT/run.txt"
  return 1
}

close_sessions() {
  local p n
  restore_compositing || true # still owed when it fails: close_phase stops the run on it
  # The session's bus is what the retry and the by-hand command need: while the restore is owed the
  # session stays open (its pids stay listed, so the cleanup tries again).
  [ "$COMP_CHANGED" != 1 ] || return 0
  for p in "${SESSION_PIDS[@]:-}"; do
    [ -n "$p" ] || continue
    runas "kill -TERM $p 2>/dev/null; true" >/dev/null 2>&1 || true
    for n in 1 2 3 4 5 6 7 8 9 10 11 12 13 14 15 16 17 18 19 20 21 22 23 24; do
      pid_alive "$p" || break
      sleep 0.5
    done
    if pid_alive "$p"; then runas "kill -KILL $p 2>/dev/null; true" >/dev/null 2>&1 || true; fi
    if pid_alive "$p"; then echo "perf-linux-windows: WARNING: desktop session $p is still running" >&2; fi
  done
  SESSION_PIDS=()
  SESSION_DISPLAY="" SESSION_BACKEND="" SESSION_READY=0
}

# Ends everything the run opened in the phase, then waits for the compositor to exit (it stops 30 s
# after its last window) so the next phase starts from the same cold state.
close_phase() {
  local n host
  close_windows
  close_sessions
  close_clients
  if [ "$COMP_CHANGED" = 1 ]; then
    die "xfwm4's compositing is not back at '$COMP_ORIG' and cannot be verified: no further phase runs. Restore it by hand: $(comp_manual_cmd "$COMP_ORIG")"
  fi
  [ "$HOST_STOP_WAIT" -gt 0 ] || return 0
  for ((n = 0; n < HOST_STOP_WAIT; n++)); do
    host="$(dev_host_pid || true)"
    [ -n "$host" ] || return 0
    sleep 1
  done
  echo "perf-linux-windows: WARNING: the compositor (pid $host) still runs ${HOST_STOP_WAIT} s after the last window closed: other Linux windows may be open; this phase did not start cold" >&2
}

# Says which Single screen X servers the run saw start and leaves running (never stopped by the run),
# in run.txt and on stderr, with how to stop one by hand.
report_x11_left() {
  local l pid disp
  [ -n "${OUT:-}" ] && [ -d "$OUT" ] || return 0
  while IFS= read -r l; do
    [ -n "$l" ] || continue
    pid="${l%% *}" disp="${l#* }"
    [[ "$X11_PRE_PIDS" == *" $pid "* ]] && continue
    echo "x11_server_left_running: pid $pid display $disp (started during this run)" >>"$OUT/run.txt"
    echo "perf-linux-windows: NOTE: the Single screen X server (pid $pid, $disp) that appeared during this run is still running; the run does not stop it. Stop it from the Display window's Stop, or kill $pid after checking its command line starts with 'termux-x11 $PKG'." >&2
  done <<<"$(dev_x11servers 2>/dev/null || true)"
}

cleanup() {
  local rc=$?
  trap - EXIT
  close_windows
  close_sessions
  close_clients
  if [ "$COMP_CHANGED" = 1 ]; then
    # Keep the folder (it holds the lock and the restore-owed marker) and the session; fail the run.
    echo "perf-linux-windows: the desktop session was LEFT OPEN because xfwm4's compositing is still not back at '$COMP_ORIG'. Restore it by hand in that session: $(comp_manual_cmd "$COMP_ORIG")" >&2
    echo "perf-linux-windows: the device folder \$TMPDIR/$RUN_DIR_NAME (this run's lock) is kept; remove it by hand once the setting is back" >&2
    [ "$rc" -ne 0 ] || rc=1
  elif [ "$RUN_OWNED" = 1 ]; then
    runas "rm -rf \"\$TMPDIR/$RUN_DIR_NAME\"" >/dev/null 2>&1 || true
  fi
  # Only a run that held the lock has traces there: a refused run must not delete a recording run's.
  if [ "$RUN_OWNED" = 1 ]; then adb_ shell "rm -f $DEVICE_TMP/linux-windows-*.pftrace" >/dev/null 2>&1 || true; fi
  if [ -n "$MANUAL_LEFT" ]; then echo "perf-linux-windows: left open on purpose (--manual-close):$MANUAL_LEFT" >&2; fi
  report_x11_left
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

# --- preflight --------------------------------------------------------------------------------
[ -f "$PBTXT" ] || die "missing $PBTXT"
adb_ get-state >/dev/null 2>&1 || die "no device with serial '$DEVICE'"

# One run per device: the device run folder holds the run's restore state, so it is taken with an
# atomic mkdir (no -p) and a lock file in it, "<tag> <host> <host pid>". A folder that exists is
# refused, unless its lock is stale: same host, that host pid gone, no process of that tag left, and
# no compositing restore owed. Nothing deletes a folder this run does not own (RUN_OWNED).
take_run_lock() {
  local dirq="\$TMPDIR/$RUN_DIR_NAME" held otag="" ohost="" opid="" left owed
  if [ "$(runas "mkdir \"$dirq\" 2>/dev/null && echo y" || true)" != y ]; then
    held="$(runas "cat \"$dirq/lock\" 2>/dev/null" | head -1 || true)"
    read -r otag ohost opid <<<"$held"
    if [ -z "$otag" ] || [ "$ohost" != "$(uname -n)" ] || kill -0 "$opid" 2>/dev/null; then
      die "another run holds the device folder $RUN_DIR_NAME (lock: '${held:-none}'; this run is $TAG, pid $$): not starting. If no run is going, remove the folder on the device by hand."
    fi
    left="$(runas "TAG=$otag; $DEV_TAGGED" | head -1 || true)"
    owed="$(runas "[ -e \"$RESTORE_OWED_F\" ] && cat \"$RESTORE_OWED_F\"" || true)"
    if [ -n "$left" ] || [ -n "$owed" ]; then
      [ -z "$owed" ] || echo "perf-linux-windows: the earlier run owes xfwm4 a compositing restore to '$owed': put it back by hand in the desktop session" >&2
      die "an earlier run ($otag, host pid $opid, gone) left processes running or a compositing restore owed: not taking over its folder; deal with that, then remove the folder on the device by hand."
    fi
    echo "perf-linux-windows: NOTE: taking over the device folder of a stale run ($otag, host pid $opid gone, no tagged process, no restore owed)" >&2
    runas "rm -rf \"$dirq\"; mkdir \"$dirq\"" >/dev/null 2>&1 || true
  fi
  runas "printf '%s %s %s\\n' '$TAG' '$(uname -n)' '$$' > \"$dirq/lock\"" >/dev/null
  [ "$(runas "cut -d' ' -f1 \"$dirq/lock\"" | head -1)" = "$TAG" ] || die "could not take the lock in the device folder"
  RUN_OWNED=1
}
trap cleanup EXIT
take_run_lock
sh_ "$GATE && echo ok" | grep -q ok || die "the launcher is not in front: the developer may be using the phone; not starting"

# Commands the selected phases use (found by name in their commands), plus the runner's own.
missing=""
need="launcherctl base64 setsid tr grep"
for i in "${RUN_PHASES[@]}"; do
  for c in glmark2-es2-wayland glmark2-es2 glmark2 gtk3-widget-factory gtk3-demo vte-2.91 firefox chromium-browser; do
    if [[ "${PHASE_CLIENTS[i]}" == *"$c "* || "${PHASE_CLIENTS[i]}" == *"|$c"* ]]; then
      [[ " $need " == *" $c "* ]] || need+=" $c"
    fi
  done
done
for i in "${RUN_PHASES[@]}"; do
  if [ -n "${PHASE_COMPOSITING[i]}" ] && [ "${PHASE_COMPOSITING[i]}" != keep ]; then
    [[ " $need " == *" xfconf-query "* ]] || need+=" xfconf-query"
  fi
done
for c in $need; do
  [ -n "$(runas "command -v $c" || true)" ] || missing+=" $c"
done
for f in anim.html big.c; do
  [ -n "$(runas "[ -f $WORKDIR/$f ] && echo y" || true)" ] || missing+=" $WORKDIR/$f"
done
[ -n "$(runas "[ -x \$PREFIX/bin/Xwayland ] && echo y" || true)" ] || missing+=" Xwayland"
[ -z "$missing" ] || die "missing on the device:$missing (install them, then run again)"
[ -n "$(runas "command -v python3 || command -v nc || command -v socat" || true)" ] ||
  die "the device has none of python3, nc or socat: nothing can start the compositor for X11 clients"

read -r W H < <(sh_ wm size | awk -F'[ x]+' '/Override size/ { o = $3 " " $4 } /Physical size/ { p = $3 " " $4 } END { print (o != "" ? o : p) }')
[[ "$W" =~ ^[0-9]+$ && "$H" =~ ^[0-9]+$ ]] || die "wm size parse: screen size not found"

# The Wayland Display must be the chosen one: the socket exists while the launcher owns it.
[ -n "$(runas "[ -S \$TMPDIR/wayland-0 ] && echo y" || true)" ] ||
  die "no \$PREFIX/tmp/wayland-0: Display is not set to Wayland (Settings), or the home screen has not been shown since the launcher started"

power_save() { sh_ settings get global low_power | head -1; }
refresh_hz_now() {
  sh_ dumpsys display | sed -n 's/.*mActiveSfDisplayMode.*fps=\([0-9.]*\).*/\1/p' | head -1
}
POWER_SAVE="$(power_save)"
HZ="${REFRESH_HZ:-$(refresh_hz_now || true)}"
if [ "$POWER_SAVE" = 1 ]; then
  echo "perf-linux-windows: WARNING ##############################################################" >&2
  echo "perf-linux-windows: BATTERY SAVER IS ON (low_power=1): the numbers are NOT a baseline." >&2
  echo "perf-linux-windows: Turn it off and run again. Recording it in run.txt and carrying on." >&2
  echo "perf-linux-windows: ########################################################################" >&2
fi

# The perfetto config as sent: the voltage counter is dropped when the phone's perfetto does not know
# it (a text config with an unknown name fails the whole trace), and the report then takes the
# voltage from the sysfs sampler.
PBTXT_TEXT="$(cat "$PBTXT")"
probe_perfetto() { # $1 the counters line
  printf 'buffers { size_kb: 1024 }\nduration_ms: 1000\ndata_sources { config { name: "android.power" target_buffer: 0 android_power_config { battery_poll_ms: 1000 %s } } }\n' "$1" |
    adb_ shell "perfetto --txt -c - -o $DEVICE_TMP/lw-probe.pftrace" >/dev/null 2>&1
  local rc=$?
  adb_ shell "rm -f $DEVICE_TMP/lw-probe.pftrace" >/dev/null 2>&1 || true
  return $rc
}
if ! probe_perfetto "battery_counters: BATTERY_COUNTER_CURRENT battery_counters: BATTERY_COUNTER_VOLTAGE"; then
  probe_perfetto "battery_counters: BATTERY_COUNTER_CURRENT" ||
    die "perfetto on the device cannot record the android.power data source (see its error with: adb shell perfetto --txt ...)"
  PBTXT_TEXT="$(printf '%s\n' "$PBTXT_TEXT" | grep -v BATTERY_COUNTER_VOLTAGE)"
  echo "perf-linux-windows: NOTE: this perfetto does not know BATTERY_COUNTER_VOLTAGE; the report takes the voltage from the sysfs sampler" >&2
fi

mkdir -p "$OUT"
POWER_WARN=""
BATT_LEVEL="$(sh_ dumpsys battery | awk '/level:/ { print $2; exit }')"
BATT_POWERED="$(sh_ dumpsys battery | grep -cE '(AC|USB|Wireless) powered: true' || true)"
if [ "${BATT_POWERED:-0}" != 0 ] || { [[ "$BATT_LEVEL" =~ ^[0-9]+$ ]] && [ "$BATT_LEVEL" -lt 50 ]; }; then
  echo "perf-linux-windows: WARNING: the phone is plugged in or below 50 % (level ${BATT_LEVEL:-?}): power numbers need it unplugged and above 50 %; a plugged-in phase reads 'charging' in the report" >&2
  POWER_WARN="power_warning: level ${BATT_LEVEL:-?}, powered ${BATT_POWERED:-?}"
fi
{
  echo "build: $(sh_ dumpsys package "$PKG" | awk -F= '/versionName=/ { print $2; exit }')"
  echo "label: $LABEL"
  echo "device: $(sh_ getprop ro.product.model) (Android $(sh_ getprop ro.build.version.release)), ${W}x$H"
  echo "scenario: $(basename "$SCENARIO"), phases run: ${PHASES:-all}"
  echo "phase_seconds: $PHASE_SECONDS rounds: $ROUNDS settle: $SETTLE"
  echo "power_save: ${POWER_SAVE:-unknown}"
  echo "refresh_hz: ${HZ:-}"
  echo "battery_start: $(sh_ dumpsys battery | awk '/level:/ { l = $2 } /temperature:/ { t = $2 } /powered: true/ { p = p $0 } END { gsub(/ +/, " ", p); print "level " l ", temp " t "/10 C," p }')"
  echo "thermal_start: $(sh_ dumpsys thermalservice | grep -m1 -i 'thermal status' || echo unknown)"
  echo "gpu_env: $(runas 'launcherctl x11 gpu --env' | tr '\n' ';')"
  echo "time: $(date -u +%Y-%m-%dT%H:%M:%SZ)"
} >"$OUT/run.txt"
[ -z "$POWER_WARN" ] || echo "$POWER_WARN" >>"$OUT/run.txt"
# The Single screen X servers that already run are the user's: never the run's to stop, and any phase
# that runs beside one is flagged by the report.
while IFS= read -r l; do
  [ -n "$l" ] && X11_PRE_PIDS+="${l%% *} "
done <<<"$(dev_x11servers || true)"
if [ "$X11_PRE_PIDS" != " " ]; then
  echo "x11_server_at_start:$X11_PRE_PIDS(already running before the run; it stays)" >>"$OUT/run.txt"
  echo "perf-linux-windows: NOTE: a Single screen X server already runs (pid$X11_PRE_PIDS): every phase runs beside it and is flagged in the report" >&2
fi

# --- clients ----------------------------------------------------------------------------------

# The script a client runs: the environment the app gives a Linux app on the Wayland Display, then
# the command. Mirrors, for BOTH routes (an X11 app under the Wayland Display gets the same lines as a
# native one: launchOnWayland does not tell them apart), these places in the app:
#   X11LinuxAppRunner.java:872-879  waylandEnv = LinuxWindowsEnv.forClient + gpuEnv(profile env), then
#                                   withMesaOverlay only for turnip-zink (:1236-1246 for waylandEnv)
#   LinuxWindowsEnv.java:57-67      gpuEnv: LIBGL_KOPPER_DRI2=1 and VK_DRIVER_FILES=<freedreno ICD>
#                                   for turnip-zink; :164-173 forClient: absolute WAYLAND_DISPLAY, DISPLAY=:n
#   X11LinuxAppRunner.java:1673-1676 script(): DISPLAY, the runtime-folder default
#                                   (RuntimeFolderProfile.java:83-87), TOUCH_ENV MOZ_USE_XINPUT2=1 (:44)
#   MesaWaylandOverlay.resolveVersion  the patched Mesa is used only when lib/libEGL_mesa.so.0 and
#                                   MESA_VERSION exist and mesa is installed: any version when the overlay
#                                   carries lib/libgallium-<its version>.so, else the same upstream version
#   X11GpuProbe.java:373-388, :361-370  the turnip-zink and software profile lines
# The profile's own lines come from `launcherctl x11 gpu --env` (X11GpuProbe.java:192) and are never
# enough alone. The route then forces the toolkit backend (the app itself says GDK_BACKEND=wayland,x11).
client_script() { # route profile display tmp cmd
  local route="$1" profile="$2" display="$3" tmp="$4" cmd="$5"
  if [ "$route" = session ]; then
    # The desktop session's own environment (DISPLAY, D-Bus, XDG_*, every GL/Mesa/Vulkan and
    # LD_LIBRARY_PATH variable it has): an app started from the Xfce menu gets exactly this.
    # shellcheck disable=SC2016
    printf '%s\n' '. "$TL_DIR/session.env"'
  else
    # shellcheck disable=SC2016  # these lines expand on the device
    printf '%s\n' 'export XDG_RUNTIME_DIR="${XDG_RUNTIME_DIR:-$TMPDIR}"' 'export WAYLAND_DISPLAY=$TMPDIR/wayland-0' \
      'export MOZ_USE_XINPUT2=1'
  fi
  printf 'export TL_PERF_LW=%s\n' "$TAG"
  # CLIENT_ENV="A=1 B=2": extra variables for every client, to measure an environment change.
  local kv
  for kv in ${CLIENT_ENV:-}; do printf 'export %s\n' "$kv"; done
  [ -z "$display" ] || printf 'export DISPLAY=%s\n' "$display"
  if [ "$route" = x11 ] || [ "$route" = session ]; then
    printf '%s\n' 'export GDK_BACKEND=x11 MOZ_ENABLE_WAYLAND=0 QT_QPA_PLATFORM=xcb'
  else
    printf '%s\n' 'export GDK_BACKEND=wayland MOZ_ENABLE_WAYLAND=1 QT_QPA_PLATFORM=wayland'
  fi
  if [ "$profile" = software ]; then
    printf '%s\n' 'export LIBGL_ALWAYS_SOFTWARE=1 GALLIUM_DRIVER=llvmpipe MESA_LOADER_DRIVER_OVERRIDE=llvmpipe'
  elif [ "$route" != session ]; then
    # (a session client's gpu profile is the session's own environment, added to nothing)
    # GPU_PROFILE_ENV="A=1 B=2": these lines stand in for the picked profile's, to measure a
    # graphics profile the phone has not picked (the lines are in `launcherctl x11 gpu --table`).
    if [ -n "${GPU_PROFILE_ENV:-}" ]; then
      for kv in $GPU_PROFILE_ENV; do printf 'export %s\n' "$kv"; done
    else
      # shellcheck disable=SC2016
      printf '%s\n' 'eval "$(launcherctl x11 gpu --env)"'
    fi
    # shellcheck disable=SC2016
    printf '%s\n' 'if [ "${MESA_LOADER_DRIVER_OVERRIDE:-}" = zink ] && [ -n "${TU_DEBUG:-}" ]; then' \
      '  export LIBGL_KOPPER_DRI2=1 VK_DRIVER_FILES=$PREFIX/share/vulkan/icd.d/freedreno_icd.aarch64.json' \
      '  export MESA_VK_WSI_DEBUG=${MESA_VK_WSI_DEBUG:-sw}' \
      '  O=$PREFIX/opt/tl-mesa-wayland; OV=overlay-missing' \
      '  if [ -f "$O/lib/libEGL_mesa.so.0" ] && [ -f "$O/MESA_VERSION" ]; then' \
      '    ov=$(head -1 "$O/MESA_VERSION"); ov=${ov#*:}; ov=${ov%-*}' \
      '    m=$(ls -d "$PREFIX"/var/lib/pacman/local/mesa-[0-9]* 2>/dev/null | head -1); m=${m##*/mesa-}' \
      '    [ -n "$m" ] || m=$(awk "/^Package: mesa\$/ { f = 1; next } f && /^Version:/ { print \$2; exit } /^\$/ { f = 0 }" "$PREFIX/var/lib/dpkg/status" 2>/dev/null)' \
      '    m=${m#*:}; m=${m%-*}' \
      '    if [ -n "$m" ] && { [ "$m" = "$ov" ] || [ -f "$O/lib/libgallium-$ov.so" ]; }; then OV=overlay-used; else OV="overlay-mismatch(mesa=$m overlay=$ov)"; fi' \
      '  fi'
    if [ "$MESA_OVERLAY" = 1 ]; then
      # shellcheck disable=SC2016
      printf '%s\n' '  [ "$OV" = overlay-used ] && export LD_LIBRARY_PATH="$O/lib${LD_LIBRARY_PATH:+:$LD_LIBRARY_PATH}"'
    else
      printf '%s\n' '  OV=overlay-disabled'
    fi
    printf '%s\n' 'fi'
  fi
  # shellcheck disable=SC2016
  printf '%s\n' 'env | grep -E "^(GDK_|MOZ_|QT_|WAYLAND|DISPLAY|DBUS_SESSION|XDG_RUNTIME|LIBGL|GALLIUM|MESA|TU_|VK_|LD_LIBRARY|TL_PERF)" | sort > "$TL_DIR/env.txt"' \
    'echo "overlay=${OV:-none}" >> "$TL_DIR/env.txt"'
  printf 'cd %q\n' "$WORKDIR"
  printf 'exec %s\n' "${cmd//@TMP@/$tmp}"
}

# Launches one client; its pid is the one the script's own shell becomes (it execs the program).
open_client() { # "name|route|profile|command"
  local name route profile cmd dir tmp pid display cdisplay b64 script
  IFS='|' read -r name route profile cmd <<<"$1"
  CLIENT_N=$((CLIENT_N + 1))
  dir="\$TMPDIR/$RUN_DIR_NAME/$CLIENT_N-$name"
  tmp="$dir/profile"
  if [ "$route" = session ]; then
    [ -n "$SESSION_DISPLAY" ] || die "client $name: the desktop session has no DISPLAY read yet"
    display="" cdisplay="$SESSION_DISPLAY"
  else
    display="$(dev_xwayland | awk '{ print $2 }')"
    cdisplay="$display"
    if [ "$route" = x11 ] && [ -z "$display" ]; then die "client $name: Xwayland has no display (is it running?)"; fi
  fi
  script="$(client_script "$route" "$profile" "$display" "$tmp" "$cmd")"
  b64="$(printf '%s\n' "$script" | base64 -w0)"
  pid="$(runas_gated "TL_DIR=\"$dir\"; mkdir -p \"\$TL_DIR/profile\"; cp \"$SESSION_ENVF\" \"\$TL_DIR/session.env\" 2>/dev/null; printf '%s' '$b64' | base64 -d > \"\$TL_DIR/run.sh\"
export TL_DIR
( setsid sh -c 'echo \$\$ > \"\$TL_DIR/pid\"; exec sh \"\$TL_DIR/run.sh\"' </dev/null >\"\$TL_DIR/out.log\" 2>&1 & )
for i in 1 2 3 4 5 6 7 8 9 10 11 12 13 14 15 16 17 18 19 20; do [ -s \"\$TL_DIR/pid\" ] && break; sleep 0.1; done
cat \"\$TL_DIR/pid\"" | tail -1)"
  [[ "$pid" =~ ^[0-9]+$ ]] || die "client $name did not start"
  CLIENT_NAMES+=("$name") CLIENT_PIDS+=("$pid") CLIENT_ROUTES+=("$route") CLIENT_PROFILES+=("$profile") CLIENT_DIRS+=("$dir") CLIENT_DISPLAYS+=("$cdisplay") CLIENT_CMDS+=("$cmd")
}

open_window() { # "title|command"
  local title command id quoted
  IFS='|' read -r title command <<<"$1"
  quoted="cd $WORKDIR && $command"
  quoted="${quoted//\'/\'\\\'\'}"
  id="$(runas_gated "launcherctl window open --print-id --title '$title' -- sh -c '$quoted'" | tail -1)"
  [ -n "$id" ] || die "window '$title' did not open"
  OPENED+=("$id")
  WINDOW_TITLES+=("$title")
}
declare -a WINDOW_TITLES=()

# Opens a desktop session as a drawer tap does; its shell is the new process that names itself as
# the session. It is stopped by its pid (its own watcher then ends the rest).
open_session() { # "id|manual"
  local id manual before after p
  IFS='|' read -r id manual <<<"$1"
  before=" $(dev_sessions | tr '\n' ' ')"
  runas_gated "launcherctl linux-app open '$id'; true" >/dev/null
  for _ in $(seq 1 60); do
    sleep 0.5
    after="$(dev_sessions)"
    for p in $after; do
      [[ "$before" == *" $p "* ]] && continue
      if [ "$manual" = 1 ]; then MANUAL_LEFT+=" $id (pid $p)"; else SESSION_PIDS+=("$p"); fi
      SESSION_IDS+=("$id|$p")
      return 0
    done
  done
  die "session $id: no new session shell appeared in 30 s (did the open work, is another session of it already running?)"
}
declare -a SESSION_IDS=()

# Waits for Xwayland to report a display, after poking the compositor's socket so it starts.
ensure_xwayland() {
  local n
  [ -z "$(dev_xwayland)" ] || return 0
  if [ "$(runas_gated "$DEV_POKE" | tail -1)" = NO_TOOL ]; then die "nothing to connect to the compositor's socket with"; fi
  for ((n = 0; n < 60; n++)); do
    [ -z "$(dev_xwayland | awk '{ print $2 }')" ] || return 0
    sleep 0.5
  done
  die "Xwayland did not appear within 30 s of the compositor starting (see \$PREFIX/tmp/tl-xwayland.log on the device)"
}

# The GL_RENDERER glmark2 printed ("llvmpipe (LLVM ...)"); empty for any other client.
client_renderer() { # client dir on the device
  runas "sed -n 's/^ *GL_RENDERER: *//p' \"$1/out.log\" | head -1" | head -1 | tr '\t' ' '
}

# Reads the phase's desktop session once it has had its settle: the process that carries its
# environment (written to session.env for session clients), its DISPLAY, the backend it landed on
# (window: that DISPLAY is an Xwayland of its own; screen: nothing of ours serves it, so it is the
# launcher's in-app X server) and xfwm4's compositing key, which an `xfwm-compositing` line sets.
# strict: what a session client or a compositing change needs is missing -> abort; lenient: note it.
session_prepare() { # round phase-index strict|lenient
  local r="$1" idx="$2" mode="$3" name="${PHASE_NAMES[$2]}" dir sess envpid lines disp pid d want v t got orig
  dir="$OUT/$r/$name"
  mkdir -p "$dir"
  SESSION_READY=1
  sess="${SESSION_IDS[0]#*|}"
  envpid="$(runas "SESS=$sess; $DEV_SESSION_ENVPID" | tail -1)"
  [[ "$envpid" =~ ^[0-9]+$ ]] || envpid="$sess"
  if [ "$envpid" = "$sess" ]; then
    echo "perf-linux-windows: NOTE: phase $name: no xfwm4 or xfce4-session found under the session yet; reading the session shell's environment (it may lack the D-Bus address)" >&2
  fi
  lines="$(runas "mkdir -p \"\$TMPDIR/$RUN_DIR_NAME\"; ENVPID=$envpid; OUTF=\"$SESSION_ENVF\"; $DEV_SESSION_ENVFILE" | tail -1)"
  disp="$(runas ". \"$SESSION_ENVF\" 2>/dev/null; printf %s \"\$DISPLAY\"" | tail -1)"
  # ":0.0" names screen 0 of display :0.
  case "$disp" in :*) disp="${disp%%.*}" ;; esac
  if ! [[ "${lines:-0}" =~ ^[0-9]+$ && "${lines:-0}" -gt 0 && "$disp" =~ ^:[0-9]+$ ]]; then
    if [ "$mode" = strict ]; then
      die "phase $name: could not read the desktop session's environment or DISPLAY (process $envpid, ${lines:-0} variables, DISPLAY '$disp')"
    fi
    echo "perf-linux-windows: WARNING: phase $name: the desktop session's DISPLAY could not be read; its backend is recorded as unknown" >&2
    SESSION_BACKEND=unknown
    return 0
  fi
  SESSION_DISPLAY="$disp"
  # Positive evidence only: window = an Xwayland serves that DISPLAY, screen = a "termux-x11 <package>"
  # server does; no match, or both, = unknown.
  local is_win=0 is_scr=0
  while read -r pid d; do
    if [ "$d" = "$disp" ]; then is_win=1; fi
  done <<<"$(dev_xwayland_all)"
  while read -r pid d; do
    if [ "$d" = "$disp" ]; then is_scr=1; fi
  done <<<"$(dev_x11servers 2>/dev/null || true)"
  SESSION_BACKEND=unknown
  if [ "$is_win" = 1 ] && [ "$is_scr" = 0 ]; then SESSION_BACKEND=window; fi
  if [ "$is_scr" = 1 ] && [ "$is_win" = 0 ]; then SESSION_BACKEND=screen; fi
  if [ "$SESSION_BACKEND" = unknown ]; then
    echo "perf-linux-windows: WARNING: phase $name: no Xwayland or termux-x11 server matches the session's DISPLAY $disp; its backend is recorded as unknown" >&2
  fi
  # xfwm4's compositing key: read always, changed only by the phase's xfwm-compositing line.
  v="$(xfwm_get 2>/dev/null || true)"
  # A key that was never set is Xfce's default (compositing on); it is put back by a reset.
  orig="$v"
  case "$v" in
    UNSET) v=true orig=unset ;;
    true | false) ;;
    *) v=unknown ;;
  esac
  COMP_EFFECTIVE="$v"
  want="${PHASE_COMPOSITING[idx]:-keep}"
  if [ "$want" != keep ]; then
    [ "$v" != unknown ] || die "phase $name: 'xfwm-compositing $want' needs xfwm4's compositing key to be readable with xfconf-query in the session (it is not: recorded unknown, nothing changed)"
    case "$want" in
      on) t=true ;;
      off) t=false ;;
      *) if [ "$v" = true ]; then t=false; else t=true; fi ;;
    esac
    if [ "$t" != "$v" ]; then
      # The marker first: without it a killed run would leave no record of the value to put back.
      [ "$(runas "printf '%s\\n' '$orig' > \"$RESTORE_OWED_F\" && echo y" 2>/dev/null | tail -1)" = y ] ||
        die "phase $name: could not write the restore marker on the device; xfwm4's compositing was not changed"
      COMP_ORIG="$orig" COMP_CHANGED=1 # owed from here on: cleanup puts it back
      got="$(xfwm_get "$t" 2>/dev/null || true)"
      [ "$got" = "$t" ] || die "phase $name: could not set xfwm4's compositing to $t (got '$got'); it will be put back to $orig"
      COMP_EFFECTIVE="$t"
    fi
  fi
  printf 'read: %s\nrequested: %s\nin force: %s\n' "$v" "$want" "$COMP_EFFECTIVE" >"$dir/xfwm-compositing.txt"
}

state_snapshot() { # label
  echo "[$1] $(date -u +%H:%M:%S)"
  sh_ dumpsys battery | awk '/AC powered|USB powered|Wireless powered|status:|level:|temperature:/ { gsub(/^ +/, ""); print "battery " $0 }'
  echo "thermal $(sh_ dumpsys thermalservice | grep -m1 -i 'thermal status' || echo unknown)"
  echo "power_save $(power_save)"
  echo "brightness $(sh_ settings get system screen_brightness | head -1) mode $(sh_ settings get system screen_brightness_mode | head -1) actual $(actual_brightness)"
}

# The display's actual brightness, "<value> <source>" or "unknown": the figure the display power
# controller reports in dumpsys display (0..1), else the backlight node when readable. The setting
# above is not it: adaptive brightness moves the panel while the setting stays put.
actual_brightness() {
  local d name v
  d="$(sh_ dumpsys display || true)"
  for name in mScreenBrightness mSdrScreenBrightness mCurrentScreenBrightness mBrightness; do
    v="$(printf '%s\n' "$d" | sed -n "s/.*[ {,]$name=\\([0-9][0-9.]*\\).*/\\1/p" | head -1)"
    if [ -n "$v" ]; then echo "$v dumpsys"; return 0; fi
  done
  v="$(adb_ shell "$DEV_BACKLIGHT" 2>/dev/null | tr -d '\r' | tail -1)"
  echo "${v:-unknown}"
}

# A 1 Hz sample of the battery's sysfs counters for the phase, the report's fallback when the trace
# has no battery counters (the file says so when the counters cannot be read).
power_sysfs() { # phase dir
  adb_ shell "N=$PHASE_SECONDS; $DEV_POWER" | tr -d '\r' >"$1/power-sysfs.txt" 2>&1
}

# The Single screen X servers that run now, "<pid> <display> <origin>" per line: pre-existing (ran
# before the run) or run-started (appeared during it).
x11_server_lines() {
  local l
  while IFS= read -r l; do
    [ -n "$l" ] || continue
    if [[ "$X11_PRE_PIDS" == *" ${l%% *} "* ]]; then echo "$l pre-existing"; else echo "$l run-started"; fi
  done <<<"$(dev_x11servers || true)"
}

# What makes the phase's numbers not comparable, one reason per line in validity.txt (empty = valid):
# a client or the session dead at the end (it was recorded at the start too), or a glmark2 client that
# never printed its renderer. The report shows such a phase as invalid and keeps it out of the medians.
write_validity() { # phase dir
  local dir="$1" n l
  : >"$dir/validity.txt"
  for n in "${!CLIENT_NAMES[@]}"; do
    pid_alive "${CLIENT_PIDS[n]}" || printf 'invalid\tclient %s was not running at the end of the phase\n' "${CLIENT_NAMES[n]}" >>"$dir/validity.txt"
    if [[ "${CLIENT_CMDS[n]}" == *glmark2* && -z "$(client_renderer "${CLIENT_DIRS[n]}")" ]]; then
      printf 'invalid\tclient %s never printed a GL_RENDERER line\n' "${CLIENT_NAMES[n]}" >>"$dir/validity.txt"
    fi
  done
  for l in "${SESSION_IDS[@]:-}"; do
    [ -n "$l" ] || continue
    pid_alive "${l#*|}" || printf 'invalid\tdesktop session %s was not running at the end of the phase\n' "${l%|*}" >>"$dir/validity.txt"
  done
}

record_phase() { # round phase-index
  local r="$1" idx="$2" name="${PHASE_NAMES[$2]}" dir pf pw cfg settle n host xw l
  dir="$OUT/$r/$name"
  mkdir -p "$dir"
  settle="$SETTLE"
  [ "${PHASE_SETTLE[idx]}" -gt "$settle" ] && settle="${PHASE_SETTLE[idx]}"
  sleep "$settle"
  gated true
  if [ "${#SESSION_IDS[@]}" -gt 0 ] && [ "$SESSION_READY" != 1 ]; then session_prepare "$r" "$idx" lenient; fi
  {
    state_snapshot start
    sh_ dumpsys display | grep -iE 'mActiveSfDisplayMode|mActiveMode|renderFrameRate' | head -5 || true
  } >"$dir/state.txt"
  sh_ dumpsys display | { grep -iE 'mActiveSfDisplayMode|mActiveMode|renderFrameRate' || true; } | head -5 >"$dir/display.txt"
  host="$(dev_host_pid || true)"
  xw="$(dev_xwayland_all || true)"
  {
    for n in "${!CLIENT_NAMES[@]}"; do
      printf 'client\t%s\t%s\t%s\t%s\t%s\t%s\n' "${CLIENT_NAMES[n]}" "${CLIENT_PIDS[n]}" "${CLIENT_ROUTES[n]}" \
        "${CLIENT_PROFILES[n]}" "$(pid_alive "${CLIENT_PIDS[n]}" && echo alive || echo dead)" \
        "$(client_renderer "${CLIENT_DIRS[n]}")"
    done
    for n in "${!WINDOW_TITLES[@]}"; do printf 'window\t%s\t%s\n' "${WINDOW_TITLES[n]}" "${OPENED[n]:-?}"; done
    for n in "${SESSION_IDS[@]:-}"; do [ -n "$n" ] && printf 'session\t%s\t%s\n' "${n%|*}" "${n#*|}"; done
    while IFS= read -r l; do
      if [ -n "$l" ]; then printf 'xwayland\t%s\t%s\n' "${l%% *}" "${l#* }"; fi
    done <<<"$xw"
    if [ "${#SESSION_IDS[@]}" -gt 0 ]; then
      printf 'session_backend\t%s\n' "${SESSION_BACKEND:-unknown}"
      printf 'session_display\t%s\n' "${SESSION_DISPLAY:-unknown}"
      printf 'compositing\t%s\n' "${COMP_EFFECTIVE:-unknown}"
    fi
    # Single screen X servers: at the phase's start (before it opened anything) and now.
    while IFS= read -r l; do [ -n "$l" ] && printf 'x11server_at_start\t%s\n' "${l// /$'\t'}"; done <<<"$X11_AT_START"
    while IFS= read -r l; do [ -n "$l" ] && printf 'x11server\t%s\n' "${l// /$'\t'}"; done <<<"$(x11_server_lines)"
    [ -z "$host" ] || printf 'host\t%s\n' "$host"
  } >"$dir/clients.txt"
  # Silent software fallback: a gpu-profile client whose renderer says llvmpipe.
  while IFS=$'\t' read -r kind cname _ _ cprofile _ crenderer; do
    if [ "$kind" = client ] && [ "$cprofile" = gpu ] && [[ "$crenderer" == *llvmpipe* ]]; then
      echo "perf-linux-windows: WARNING: phase $name client $cname asked for the gpu profile but renders on '$crenderer' (software fallback)" >&2
      echo "renderer_warning: $name/$cname gpu profile rendered on $crenderer" >>"$OUT/run.txt"
    fi
  done <"$dir/clients.txt"
  if grep -q $'\tdead\t' "$dir/clients.txt"; then
    echo "perf-linux-windows: WARNING: a client of phase $name is not running (it exited or crashed); see $dir/client-*.log" >&2
  fi
  sh_ dumpsys gfxinfo "$PKG" reset >/dev/null
  cfg="$(printf '%s\n' "$PBTXT_TEXT" | sed "s/@DURATION_MS@/$((PHASE_SECONDS * 1000))/")"
  # The config goes in on stdin; the trace stops itself at its duration.
  printf '%s\n' "$cfg" | adb_ shell "perfetto --txt -c - -o $DEVICE_TMP/linux-windows-$r-$name.pftrace" >"$dir/perfetto.log" 2>&1 &
  pf=$!
  power_sysfs "$dir" &
  pw=$!
  sleep 2
  if [ -n "${PHASE_GESTURES[$idx]}" ]; then
    G=()
    while IFS= read -r l; do [ -n "$l" ] && G+=("$l"); done <<<"${PHASE_GESTURES[$idx]}"
    play 0 "${#G[@]}"
  fi
  wait "$pf" || die "perfetto failed: see $dir/perfetto.log"
  wait "$pw" || true
  state_snapshot end >>"$dir/state.txt"
  sh_ dumpsys gfxinfo "$PKG" >"$dir/gfxinfo.txt"
  sh_ dumpsys meminfo "$PKG" >"$dir/meminfo-launcher.txt"
  sh_ dumpsys meminfo "$HOST_PROC" >"$dir/meminfo-compositor.txt" || true
  for n in "${!CLIENT_NAMES[@]}"; do
    runas "cat \"${CLIENT_DIRS[n]}/out.log\"" >"$dir/client-${CLIENT_NAMES[n]}.log" 2>/dev/null || true
    runas "cat \"${CLIENT_DIRS[n]}/env.txt\"" >"$dir/client-${CLIENT_NAMES[n]}.env" 2>/dev/null || true
  done
  runas "$DEV_PSS" >"$dir/pss-all.txt" 2>/dev/null || true
  # The desktop group by marker (the tree misses Xfce's services, which reparent to init).
  : >"$dir/desktop-group.txt"
  for n in "${SESSION_IDS[@]:-}"; do
    [ -n "$n" ] && runas "SESS=${n#*|}; TAG=$TAG; $DEV_GROUP" >>"$dir/desktop-group.txt" 2>/dev/null || true
  done
  write_validity "$dir"
  for n in "${!CLIENT_NAMES[@]}"; do
    printf '%s\t%s\n' "${CLIENT_NAMES[n]}" \
      "$(runas "DISP='${CLIENT_DISPLAYS[n]:-}'; PID=${CLIENT_PIDS[n]}; $DEV_WINSIZE" 2>/dev/null | tail -1)"
  done >"$dir/winsize.txt"
  adb_ pull "$DEVICE_TMP/linux-windows-$r-$name.pftrace" "$dir/trace.pftrace" >/dev/null || die "could not pull the trace"
  adb_ shell rm -f "$DEVICE_TMP/linux-windows-$r-$name.pftrace"
  frames="$(sed -n 's/^ *Total frames rendered: *\([0-9]*\).*/\1/p' "$dir/gfxinfo.txt" | head -1)"
  janky="$(sed -n 's/^ *Janky frames: *\([0-9]*\).*/\1/p' "$dir/gfxinfo.txt" | head -1)"
  echo "round $r phase $name: ${frames:-?} frames, ${janky:-?} janky, ${#CLIENT_NAMES[@]} clients -> $dir"
}

# Phase $1 has a client that needs the shared Xwayland (route x11 or wl).
phase_has_xw_client() {
  local l
  while IFS= read -r l; do
    [ -n "$l" ] && [[ "$l" != *"|session|"* ]] && return 0
  done <<<"${PHASE_CLIENTS[$1]}"
  return 1
}

# Phase $1 has to read its session before anything else in it: a session client, a compositing
# change or an explicit session-settle asks for it.
phase_reads_session() {
  [ -n "${PHASE_SESSIONS[$1]}" ] || return 1
  phase_has_session_client "$1" || [ -n "${PHASE_COMPOSITING[$1]}" ] || [ -n "${PHASE_SSETTLE[$1]}" ]
}

run_phase() { # round phase-index
  local idx="$2" l
  close_phase
  WINDOW_TITLES=() SESSION_IDS=() SESSION_DISPLAY="" SESSION_BACKEND="" SESSION_READY=0
  COMP_ORIG="" COMP_EFFECTIVE="" COMP_CHANGED=0
  X11_AT_START="$(x11_server_lines)"
  if [ -n "$X11_AT_START" ]; then
    echo "perf-linux-windows: NOTE: phase ${PHASE_NAMES[idx]} starts with a Single screen X server running: $(printf '%s' "$X11_AT_START" | tr '\n' ';'); the report flags the phase" >&2
  fi
  gated true
  # The compositor starts Xwayland with itself; a client of the x11 or wl route gets DISPLAY like the
  # app's own launches do, so it is up and its display read before the first client starts. A session
  # client takes the session's own DISPLAY and needs no shared Xwayland (a desktop phase must not
  # carry one it did not ask for).
  if phase_has_xw_client "$idx"; then ensure_xwayland; fi
  while IFS= read -r l; do [ -n "$l" ] && open_window "$l"; done <<<"${PHASE_WINDOWS[idx]}"
  if phase_reads_session "$idx"; then
    # The session first, then its settle, then what runs inside it.
    while IFS= read -r l; do [ -n "$l" ] && open_session "$l"; done <<<"${PHASE_SESSIONS[idx]}"
    sleep "${PHASE_SSETTLE[idx]:-20}"
    gated true
    session_prepare "$1" "$idx" strict
    while IFS= read -r l; do [ -n "$l" ] && open_client "$l"; done <<<"${PHASE_CLIENTS[idx]}"
  else
    while IFS= read -r l; do [ -n "$l" ] && open_client "$l"; done <<<"${PHASE_CLIENTS[idx]}"
    while IFS= read -r l; do [ -n "$l" ] && open_session "$l"; done <<<"${PHASE_SESSIONS[idx]}"
  fi
  record_phase "$1" "$idx"
}

runas "mkdir -p \"\$TMPDIR/$RUN_DIR_NAME/files\"" >/dev/null
# The shipped workload files (@FILES@ in a scenario), written through run-as, never pushed into app data.
if [ -d "$FILES_DIR" ]; then
  for f in "$FILES_DIR"/*; do
    [ -f "$f" ] || continue
    fname="$(basename "$f")"
    [[ "$fname" =~ ^[A-Za-z0-9._-]+$ ]] || die "workload file name '$fname' has characters the runner will not pass to the device"
    runas "printf '%s' '$(base64 -w0 "$f")' | base64 -d > \"\$TMPDIR/$RUN_DIR_NAME/files/$fname\"" >/dev/null
    [ "$(runas "wc -c < \"\$TMPDIR/$RUN_DIR_NAME/files/$fname\"" | tr -d ' ')" = "$(wc -c <"$f" | tr -d ' ')" ] ||
      die "workload file $fname did not arrive intact on the device"
  done
fi
for ((r = 1; r <= ROUNDS; r++)); do
  for i in "${RUN_PHASES[@]}"; do
    run_phase "$r" "$i"
  done
  close_phase
done
echo "done: $OUT (report: scripts/perf-linux-windows-report.py $OUT)"
