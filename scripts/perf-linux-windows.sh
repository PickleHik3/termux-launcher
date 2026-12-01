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
# meminfo-compositor.txt,clients.txt,state.txt,display.txt,client-<name>.log,client-<name>.env}.
#
# This DRIVES THE PHONE: it opens Linux windows (hand-launched clients and launcherctl) and sends
# swipes. Run it only on a device whose owner agreed (AGENTS.md), with the launcher in front. Every
# launch and input is gated, in the same adb command, on the launcher being the top resumed activity,
# and the whole run aborts on the first miss. Everything the run opened is closed at the end and on
# error: clients by an environment tag only they carry (never another process), terminal windows by
# launcherctl, a desktop session by stopping its own shell. Browser profiles are fresh temporary
# folders, removed at the end. It never uses `input text` or `input keyevent`.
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
# gesture lines. Comment lines start with '#'; a command may contain '#'.
declare -a PHASE_NAMES=() PHASE_CLIENTS=() PHASE_WINDOWS=() PHASE_SESSIONS=() PHASE_SETTLE=() PHASE_GESTURES=()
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
  printf '%s' "$s"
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
        PHASE_SETTLE[n]=0 PHASE_GESTURES[n]=""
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
        [[ "$route" == x11 || "$route" == wl ]] || die "scenario: client route must be x11 or wl: $trimmed"
        [[ "$profile" == gpu || "$profile" == software ]] || die "scenario: client profile must be gpu or software: $trimmed"
        body="${rest#* -- }"
        # @OZONE@ is the --ozone-platform value for the route.
        if [ "$route" = x11 ]; then body="${body//@OZONE@/x11}"; else body="${body//@OZONE@/wayland}"; fi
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
# The shared Xwayland: "<pid> <display>" (the display read from its command line, else from the
# lock file that holds its pid), nothing while none runs.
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
      echo "$pid $disp"; break ;;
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
dev_xwayland() { runas "$DEV_XWAYLAND"; }
dev_sessions() { runas "$DEV_SESSIONS" | sort -n; }

# What the run has open, for closing it.
declare -a OPENED=()        # launcher terminal window ids
declare -a SESSION_PIDS=()  # desktop session shells this run started
declare -a CLIENT_NAMES=() CLIENT_PIDS=() CLIENT_ROUTES=() CLIENT_PROFILES=() CLIENT_DIRS=()
CLIENT_N=0
MANUAL_LEFT=""

pid_alive() { [ -n "$(runas "[ -d /proc/$1 ] && echo y")" ]; }

close_windows() {
  local id
  for id in "${OPENED[@]:-}"; do
    [ -n "$id" ] && runas "launcherctl window close $id" >/dev/null 2>&1 || true
  done
  OPENED=()
}

close_clients() {
  local n
  [ -n "$(dev_tagged 2>/dev/null || true)" ] || { CLIENT_NAMES=() CLIENT_PIDS=() CLIENT_ROUTES=() CLIENT_PROFILES=() CLIENT_DIRS=(); return 0; }
  runas "TAG=$TAG; for p in \$($DEV_TAGGED); do kill -TERM \$p 2>/dev/null; done; true" >/dev/null 2>&1 || true
  for n in 1 2 3 4 5 6 7 8 9 10 11 12 13 14 15 16; do
    [ -n "$(dev_tagged 2>/dev/null || true)" ] || break
    sleep 0.5
  done
  runas "TAG=$TAG; for p in \$($DEV_TAGGED); do kill -KILL \$p 2>/dev/null; done; true" >/dev/null 2>&1 || true
  CLIENT_NAMES=() CLIENT_PIDS=() CLIENT_ROUTES=() CLIENT_PROFILES=() CLIENT_DIRS=()
}

close_sessions() {
  local p n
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
}

# Ends everything the run opened in the phase, then waits for the compositor to exit (it stops 30 s
# after its last window) so the next phase starts from the same cold state.
close_phase() {
  local n host
  close_windows
  close_sessions
  close_clients
  [ "$HOST_STOP_WAIT" -gt 0 ] || return 0
  for ((n = 0; n < HOST_STOP_WAIT; n++)); do
    host="$(dev_host_pid || true)"
    [ -n "$host" ] || return 0
    sleep 1
  done
  echo "perf-linux-windows: WARNING: the compositor (pid $host) still runs ${HOST_STOP_WAIT} s after the last window closed: other Linux windows may be open; this phase did not start cold" >&2
}

cleanup() {
  local rc=$?
  trap - EXIT
  close_windows
  close_sessions
  close_clients
  runas "rm -rf \"\$TMPDIR/$RUN_DIR_NAME\"" >/dev/null 2>&1 || true
  adb_ shell "rm -f $DEVICE_TMP/linux-windows-*.pftrace" >/dev/null 2>&1 || true
  if [ -n "$MANUAL_LEFT" ]; then echo "perf-linux-windows: left open on purpose (--manual-close):$MANUAL_LEFT" >&2; fi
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
trap cleanup EXIT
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

mkdir -p "$OUT"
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
#   MesaWaylandOverlay.java:60-100,150-153  the patched Mesa is used only when lib/libEGL_mesa.so.0 and
#                                   MESA_VERSION exist and the installed mesa's upstream version equals it
#   X11GpuProbe.java:373-388, :361-370  the turnip-zink and software profile lines
# The profile's own lines come from `launcherctl x11 gpu --env` (X11GpuProbe.java:192) and are never
# enough alone. The route then forces the toolkit backend (the app itself says GDK_BACKEND=wayland,x11).
client_script() { # route profile display tmp cmd
  local route="$1" profile="$2" display="$3" tmp="$4" cmd="$5"
  # shellcheck disable=SC2016  # these lines expand on the device
  printf '%s\n' 'export XDG_RUNTIME_DIR="${XDG_RUNTIME_DIR:-$TMPDIR}"' 'export WAYLAND_DISPLAY=$TMPDIR/wayland-0' \
    'export MOZ_USE_XINPUT2=1'
  printf 'export TL_PERF_LW=%s\n' "$TAG"
  # CLIENT_ENV="A=1 B=2": extra variables for every client, to measure an environment change.
  local kv
  for kv in ${CLIENT_ENV:-}; do printf 'export %s\n' "$kv"; done
  [ -z "$display" ] || printf 'export DISPLAY=%s\n' "$display"
  if [ "$route" = x11 ]; then
    printf '%s\n' 'export GDK_BACKEND=x11 MOZ_ENABLE_WAYLAND=0 QT_QPA_PLATFORM=xcb'
  else
    printf '%s\n' 'export GDK_BACKEND=wayland MOZ_ENABLE_WAYLAND=1 QT_QPA_PLATFORM=wayland'
  fi
  if [ "$profile" = software ]; then
    printf '%s\n' 'export LIBGL_ALWAYS_SOFTWARE=1 GALLIUM_DRIVER=llvmpipe MESA_LOADER_DRIVER_OVERRIDE=llvmpipe'
  else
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
      '    if [ -n "$m" ] && [ "$m" = "$ov" ]; then OV=overlay-used; else OV="overlay-mismatch(mesa=$m overlay=$ov)"; fi' \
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
  printf '%s\n' 'env | grep -E "^(GDK_|MOZ_|QT_|WAYLAND|DISPLAY|XDG_RUNTIME|LIBGL|GALLIUM|MESA|TU_|VK_|LD_LIBRARY|TL_PERF)" | sort > "$TL_DIR/env.txt"' \
    'echo "overlay=${OV:-none}" >> "$TL_DIR/env.txt"'
  printf 'cd %q\n' "$WORKDIR"
  printf 'exec %s\n' "${cmd//@TMP@/$tmp}"
}

# Launches one client; its pid is the one the script's own shell becomes (it execs the program).
open_client() { # "name|route|profile|command"
  local name route profile cmd dir tmp pid display b64 script
  IFS='|' read -r name route profile cmd <<<"$1"
  CLIENT_N=$((CLIENT_N + 1))
  dir="\$TMPDIR/$RUN_DIR_NAME/$CLIENT_N-$name"
  tmp="$dir/profile"
  display="$(dev_xwayland | awk '{ print $2 }')"
  if [ "$route" = x11 ] && [ -z "$display" ]; then die "client $name: Xwayland has no display (is it running?)"; fi
  script="$(client_script "$route" "$profile" "$display" "$tmp" "$cmd")"
  b64="$(printf '%s\n' "$script" | base64 -w0)"
  pid="$(runas_gated "TL_DIR=\"$dir\"; mkdir -p \"\$TL_DIR/profile\"; printf '%s' '$b64' | base64 -d > \"\$TL_DIR/run.sh\"
export TL_DIR
( setsid sh -c 'echo \$\$ > \"\$TL_DIR/pid\"; exec sh \"\$TL_DIR/run.sh\"' </dev/null >\"\$TL_DIR/out.log\" 2>&1 & )
for i in 1 2 3 4 5 6 7 8 9 10 11 12 13 14 15 16 17 18 19 20; do [ -s \"\$TL_DIR/pid\" ] && break; sleep 0.1; done
cat \"\$TL_DIR/pid\"" | tail -1)"
  [[ "$pid" =~ ^[0-9]+$ ]] || die "client $name did not start"
  CLIENT_NAMES+=("$name") CLIENT_PIDS+=("$pid") CLIENT_ROUTES+=("$route") CLIENT_PROFILES+=("$profile") CLIENT_DIRS+=("$dir")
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

state_snapshot() { # label
  echo "[$1] $(date -u +%H:%M:%S)"
  sh_ dumpsys battery | awk '/AC powered|USB powered|Wireless powered|status:|level:|temperature:/ { gsub(/^ +/, ""); print "battery " $0 }'
  echo "thermal $(sh_ dumpsys thermalservice | grep -m1 -i 'thermal status' || echo unknown)"
  echo "power_save $(power_save)"
}

record_phase() { # round phase-index
  local r="$1" idx="$2" name="${PHASE_NAMES[$2]}" dir pf cfg settle n host xw
  dir="$OUT/$r/$name"
  mkdir -p "$dir"
  settle="$SETTLE"
  [ "${PHASE_SETTLE[idx]}" -gt "$settle" ] && settle="${PHASE_SETTLE[idx]}"
  sleep "$settle"
  gated true
  {
    state_snapshot start
    sh_ dumpsys display | grep -iE 'mActiveSfDisplayMode|mActiveMode|renderFrameRate' | head -5 || true
  } >"$dir/state.txt"
  sh_ dumpsys display | { grep -iE 'mActiveSfDisplayMode|mActiveMode|renderFrameRate' || true; } | head -5 >"$dir/display.txt"
  host="$(dev_host_pid || true)"
  xw="$(dev_xwayland || true)"
  {
    for n in "${!CLIENT_NAMES[@]}"; do
      printf 'client\t%s\t%s\t%s\t%s\t%s\t%s\n' "${CLIENT_NAMES[n]}" "${CLIENT_PIDS[n]}" "${CLIENT_ROUTES[n]}" \
        "${CLIENT_PROFILES[n]}" "$(pid_alive "${CLIENT_PIDS[n]}" && echo alive || echo dead)" \
        "$(client_renderer "${CLIENT_DIRS[n]}")"
    done
    for n in "${!WINDOW_TITLES[@]}"; do printf 'window\t%s\t%s\n' "${WINDOW_TITLES[n]}" "${OPENED[n]:-?}"; done
    for n in "${SESSION_IDS[@]:-}"; do [ -n "$n" ] && printf 'session\t%s\t%s\n' "${n%|*}" "${n#*|}"; done
    [ -z "$xw" ] || printf 'xwayland\t%s\t%s\n' "${xw%% *}" "${xw#* }"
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
  cfg="$(sed "s/@DURATION_MS@/$((PHASE_SECONDS * 1000))/" "$PBTXT")"
  # The config goes in on stdin; the trace stops itself at its duration.
  printf '%s\n' "$cfg" | adb_ shell "perfetto --txt -c - -o $DEVICE_TMP/linux-windows-$r-$name.pftrace" >"$dir/perfetto.log" 2>&1 &
  pf=$!
  sleep 2
  if [ -n "${PHASE_GESTURES[$idx]}" ]; then
    G=()
    while IFS= read -r l; do [ -n "$l" ] && G+=("$l"); done <<<"${PHASE_GESTURES[$idx]}"
    play 0 "${#G[@]}"
  fi
  wait "$pf" || die "perfetto failed: see $dir/perfetto.log"
  state_snapshot end >>"$dir/state.txt"
  sh_ dumpsys gfxinfo "$PKG" >"$dir/gfxinfo.txt"
  sh_ dumpsys meminfo "$PKG" >"$dir/meminfo-launcher.txt"
  sh_ dumpsys meminfo "$HOST_PROC" >"$dir/meminfo-compositor.txt" || true
  for n in "${!CLIENT_NAMES[@]}"; do
    runas "cat \"${CLIENT_DIRS[n]}/out.log\"" >"$dir/client-${CLIENT_NAMES[n]}.log" 2>/dev/null || true
    runas "cat \"${CLIENT_DIRS[n]}/env.txt\"" >"$dir/client-${CLIENT_NAMES[n]}.env" 2>/dev/null || true
  done
  adb_ pull "$DEVICE_TMP/linux-windows-$r-$name.pftrace" "$dir/trace.pftrace" >/dev/null || die "could not pull the trace"
  adb_ shell rm -f "$DEVICE_TMP/linux-windows-$r-$name.pftrace"
  frames="$(sed -n 's/^ *Total frames rendered: *\([0-9]*\).*/\1/p' "$dir/gfxinfo.txt" | head -1)"
  janky="$(sed -n 's/^ *Janky frames: *\([0-9]*\).*/\1/p' "$dir/gfxinfo.txt" | head -1)"
  echo "round $r phase $name: ${frames:-?} frames, ${janky:-?} janky, ${#CLIENT_NAMES[@]} clients -> $dir"
}

run_phase() { # round phase-index
  local idx="$2" l
  close_phase
  WINDOW_TITLES=() SESSION_IDS=()
  gated true
  # The compositor starts Xwayland with itself; a client, whatever its route, gets DISPLAY like the
  # app's own launches do, so it is up and its display read before the first client starts.
  if [ -n "${PHASE_CLIENTS[idx]}" ]; then ensure_xwayland; fi
  while IFS= read -r l; do [ -n "$l" ] && open_window "$l"; done <<<"${PHASE_WINDOWS[idx]}"
  while IFS= read -r l; do [ -n "$l" ] && open_client "$l"; done <<<"${PHASE_CLIENTS[idx]}"
  while IFS= read -r l; do [ -n "$l" ] && open_session "$l"; done <<<"${PHASE_SESSIONS[idx]}"
  record_phase "$1" "$idx"
}

runas "rm -rf \"\$TMPDIR/$RUN_DIR_NAME\"; mkdir -p \"\$TMPDIR/$RUN_DIR_NAME\"" >/dev/null
for ((r = 1; r <= ROUNDS; r++)); do
  for i in "${RUN_PHASES[@]}"; do
    run_phase "$r" "$i"
  done
  close_phase
done
echo "done: $OUT (report: scripts/perf-linux-windows-report.py $OUT)"
