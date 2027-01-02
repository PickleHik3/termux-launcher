#!/usr/bin/env bash
# swipes.sh: the ticket's finger table, one round a build, 16 swipes a movement (#564's night-perf/turns.sh), each build
# from the saved settings with a second Home page and the stock launcher as home. Run after phone.sh.
. "$(dirname "${BASH_SOURCE[0]}")/common.sh"; H=$RAW/htc-swipes; apks
on_phone() { $A shell 'md5sum $(pm path com.termux | cut -d: -f2)' | cut -c1-32; }
mkdir -p $H
"$P/keep.sh" check || { echo "no good copy of the settings: nothing was installed"; exit 1; }
lease
trap '$A shell cmd package set-home-activity com.termux/.app.TermuxActivity' EXIT
$A shell cmd package set-home-activity com.android.launcher3/.uioverrides.QuickstepLauncher
for L in old new; do
  echo "== $L $(date +%T)"
  sum=$(md5sum <"${APK[$L]}" | cut -c1-32)
  [ "$(on_phone)" = "$sum" ] || $A install "${APK[$L]}" | tail -3
  [ "$(on_phone)" = "$sum" ] || { echo "INSTALL FAILED: $L"; exit 1; }
  "$P/keep.sh" back | tail -4; [ "${PIPESTATUS[0]}" = 0 ] || { echo "settings not put back"; exit 1; }
  "$P/pages.sh" >/dev/null || echo "no second page"
  N=8 "$P/turns.sh" $L 1 || echo "STOPPED before its end: $L"
done
echo "== done $(date +%T)"
