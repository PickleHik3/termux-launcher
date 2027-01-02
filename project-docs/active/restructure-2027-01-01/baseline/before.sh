#!/usr/bin/env bash
# before.sh: what is on the HTC before anything is changed, and a copy of its APK. Needs the lease.
. "$(dirname "${BASH_SOURCE[0]}")/common.sh"; H=$RAW/htc; mkdir -p "$H"
$A shell 'date; dumpsys package com.termux | grep -E "versionCode|versionName|lastUpdateTime|firstInstallTime|signatures"
  p=$(pm path com.termux); echo "$p"; md5sum $(echo "$p" | cut -d: -f2)
  for s in "system accelerometer_rotation" "system user_rotation" "system font_scale" "global animator_duration_scale" "global window_animation_scale" "global transition_animation_scale"; do echo "setting $s = $(settings get $s)"; done
  wm size; wm density; cmd uimode night
  for s in 1 2 3 5; do echo "volume $s: $(cmd audio get-stream-volume $s 2>&1)"; done
  cmd package resolve-activity --brief -c android.intent.category.HOME -a android.intent.action.MAIN
  dumpsys battery | grep -E "temperature|level|powered"; dumpsys window | grep mCurrentFocus; uptime' | tr -d '\r' | tee $H/before.txt
$A top | tee -a $H/before.txt
p=$($A shell 'pm path com.termux' | tr -d '\r' | cut -d: -f2); [ "$(echo "$p" | wc -l)" = 1 ] || { echo "more than one APK: $p"; exit 1; }
[ -e $H/before.apk ] || $A adb pull "$p" $H/before.apk
md5sum $H/before.apk | tee -a $H/before.txt
