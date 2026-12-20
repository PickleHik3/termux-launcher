#!/usr/bin/env bash
# The crossing matrix on pong: every way between places, each recorded at every real frame with the
# glass motion log, missed frames, CPU per thread and memory around it; then a report.
#
#   scripts/pong-crossings.sh OUTDIR [--tag LABEL] [--only REGEX] [--perfetto]
#
# The matrix comes from the stack as it stands (`launcherctl motion-log places`, scripts/crossings/plan.py):
# every Home page pair, the Dock's page pill, each Workspace step up and down, the Home key and the Home
# gesture from each Workspace, and Overview, the keyboard, the drawer and the palette. Each crossing
# starts from its place (`launcherctl motion-log go`), so one that goes wrong does not move the rest.
# --tag names the run (the wallpaper, say) in the report. --perfetto records one system trace over the
# whole run (scheduling, frames, the launcher's sections) into OUTDIR/trace.perfetto-trace.
#
# It drives the phone: ask the developer first (AGENTS.md). It refuses to start, and stops, when the
# launcher is not in front. RESCAN=1 rebuilds the report from a filled OUTDIR without the device.
#
# Needs: the android-control `ad` tool (AD), an ssh alias to pong's Termux with launcherctl (PONG_SSH,
# default termux), ffmpeg/ffprobe, python3 with Pillow.
set -u

OUT=${1:?usage: pong-crossings.sh OUTDIR [--tag LABEL] [--only REGEX] [--perfetto]}
shift
TAG=run
ONLY=.
PERFETTO=0
while [ $# -gt 0 ]; do
    case "$1" in
        --tag) TAG=$2; shift 2 ;;
        --only) ONLY=$2; shift 2 ;;
        --perfetto) PERFETTO=1; shift ;;
        *) echo "unknown argument: $1" >&2; exit 2 ;;
    esac
done

HERE="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
AD=${AD:-$HOME/.claude/skills/android-control/ad}
TARGET=${PONG_TARGET:-pong}
SSHA=${PONG_SSH:-termux}
PKG=${PKG:-com.termux}
mkdir -p "$OUT"
OUT=$(cd "$OUT" && pwd)

if [ "${RESCAN:-0}" != 1 ]; then
    adbs() { "$AD" -s "$TARGET" adb shell "$@" </dev/null; }
    ctl() { ssh -n "$SSHA" "launcherctl motion-log $*"; }
    FRONT="dumpsys window | grep mCurrentFocus | grep -q '$PKG/com.termux.app.TermuxActivity'"

    "$AD" -s "$TARGET" lease acquire --for 90 "crossing matrix ($TAG)" >/dev/null || exit 1
    trap '"$AD" -s "$TARGET" lease release >/dev/null 2>&1' EXIT
    adbs "$FRONT" || { echo "the launcher is not in front: stopping" >&2; exit 3; }
    adbs "svc power stayon true"

    ctl places > "$OUT/places.json" || { echo "launcherctl motion-log places failed" >&2; exit 1; }
    python3 "$HERE/crossings/plan.py" "$OUT/places.json" | grep -E "$ONLY" > "$OUT/plan.tsv"
    adbs "dumpsys package $PKG | grep -m1 versionName" > "$OUT/build.txt"
    echo "$TAG" > "$OUT/tag.txt"
    echo "$(wc -l < "$OUT/plan.tsv") crossings; places in $OUT/places.json"

    PERFETTO_PID=
    if [ "$PERFETTO" = 1 ]; then
        "$AD" -s "$TARGET" adb push "$HERE/crossings/trace.pbtxt" /data/local/tmp/crossings.pbtxt >/dev/null
        PERFETTO_PID=$(adbs "cat /data/local/tmp/crossings.pbtxt | perfetto --txt -c - \
            -o /data/misc/perfetto-traces/crossings.perfetto-trace --background" | tr -dc 0-9)
        sleep 1
    fi

    MEM="dumpsys meminfo $PKG | grep -E 'TOTAL PSS|Native Heap|Java Heap|Graphics|GL mtrack|EGL mtrack|Views:'"
    CPU='for t in /proc/$P/task/*; do cat $t/stat 2>/dev/null; done'
    while IFS=$'\t' read -r NAME SETUP SECS STEPS; do
        [ -n "$NAME" ] || continue
        D="$OUT/$NAME"; mkdir -p "$D"
        echo "== $NAME (from $SETUP)"
        adbs "$FRONT" || { echo "the launcher left the front: stopping" >&2; break; }
        ctl go "$SETUP" > "$D/setup.json"
        # The Dock gestures are placed for the keyboard down: a Terminal Workspace raises it.
        case "$SETUP" in workspace:*) ssh -n "$SSHA" "launcherctl keyboard hide" >/dev/null 2>&1 ;; esac
        sleep 2.5
        ctl clear >/dev/null
        adbs "P=\$(pidof $PKG); $FRONT || exit 3
dumpsys gfxinfo $PKG reset >/dev/null
echo ==MEM0; $MEM
echo ==CPU0; $CPU
screenrecord --time-limit $SECS --bit-rate 20000000 /data/local/tmp/crossing.mp4 & sleep 0.8
echo ==T0 \$(cut -d' ' -f1 /proc/uptime)
$STEPS
wait
echo ==CPU1; $CPU
echo ==T1 \$(cut -d' ' -f1 /proc/uptime)
sleep 2
echo ==CPU2; $CPU
echo ==T2 \$(cut -d' ' -f1 /proc/uptime)
echo ==MEM1; $MEM
echo ==GFX; dumpsys gfxinfo $PKG framestats" > "$D/device.txt"
        "$AD" -s "$TARGET" adb pull /data/local/tmp/crossing.mp4 "$D/clip.mp4" </dev/null >/dev/null 2>&1
        ctl dump > "$D/motion.log"
        printf '%s\n%s\n%s\n' "$SETUP" "$SECS" "$STEPS" > "$D/crossing.txt"
    done < "$OUT/plan.tsv"

    if [ -n "$PERFETTO_PID" ]; then
        # The trace runs to hundreds of MB: adb over Tailscale is relayed and slow, so it goes
        # through xfer (R2) from the phone's Termux instead.
        KEY="crossings-$(date +%s).perfetto-trace"
        adbs "kill -TERM $PERFETTO_PID; sleep 3; cp /data/misc/perfetto-traces/crossings.perfetto-trace /data/local/tmp/$KEY && chmod 644 /data/local/tmp/$KEY"
        ssh -n "$SSHA" "xfer put /data/local/tmp/$KEY" >/dev/null
        adbs "rm -f /data/local/tmp/$KEY"
        xfer get "$KEY" "$OUT" >/dev/null && mv "$OUT/$KEY" "$OUT/trace.perfetto-trace"
    fi
    ctl go home:1 >/dev/null
    adbs "svc power stayon false"
fi

python3 "$HERE/crossings/report.py" "$OUT"
