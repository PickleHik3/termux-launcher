#!/usr/bin/env bash
# phone.sh: cold start and frame times on the HTC, #564's night-perf/all.sh order: builds in turns, each round from the
# launcher's saved settings with a second Home page.
. "$(dirname "${BASH_SOURCE[0]}")/common.sh"; H=$RAW/htc; apks
on_phone() { $A shell 'md5sum $(pm path com.termux | cut -d: -f2)' | cut -c1-32; }
put() { # APK
  local sum; sum=$(md5sum <"$1" | cut -c1-32)
  [ "$(on_phone)" = "$sum" ] && return 0
  $A install "$1" | tail -3
  [ "$(on_phone)" = "$sum" ] || { echo "INSTALL FAILED: $1"; exit 1; }
}
mkdir -p $H/pics
"$P/keep.sh" check || { echo "no good copy of the settings: nothing was installed"; exit 1; }
lease
# The stock launcher is home while measuring, and com.termux again however the script ends. A run with
# com.termux as home once read no cold start at all (baseline.md says more).
# AS_HOME=1 leaves com.termux home, as on a phone in use: for the frame times; its starts are not counted.
if [ -z "${AS_HOME:-}" ]; then
  trap '$A shell cmd package set-home-activity com.termux/.app.TermuxActivity' EXIT
  $A shell cmd package set-home-activity com.android.launcher3/.uioverrides.QuickstepLauncher
fi
home() { $A shell 'cmd package resolve-activity --brief -c android.intent.category.HOME -a android.intent.action.MAIN | tail -1' | tr -d '\r'; }
for r in "new 1" "old 1" "old 2" "new 2" "new 3" "old 3"; do
  set -- $r; echo "== $1 $2 $(date +%T)"
  lease
  put "${APK[$1]}"
  "$P/keep.sh" back | tail -4; [ "${PIPESTATUS[0]}" = 0 ] || { echo "settings not put back"; exit 1; }
  "$P/pages.sh" >/dev/null || echo "no second page"
  $A shell 'date +%T; cmd uimode night; wm size | tail -1; wm density | tail -1' | tr -d '\r' | sed "s/^/$1 $2 before: /"; echo "$1 $2 before: home $(home)"
  "$P/base.sh" $1 $2
  $A lease status | grep '^htc'
  SLOT=htc "$D" sh 'launcherctl motion-log places' > $H/$1-$2-places.json
  $A shot $H/pics/$1-$2-end.png >/dev/null
  $A shell 'date +%T; cmd uimode night; dumpsys battery | grep temperature; cat /proc/loadavg' | tr -d '\r' | sed "s/^/$1 $2 after: /"; echo "$1 $2 after: home $(home)"
done
echo "== done $(date +%T)"
