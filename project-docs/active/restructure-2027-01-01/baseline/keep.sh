#!/usr/bin/env bash
# keep.sh save|check|back|forget: the HTC launcher's own settings, copied off the phone before an older build goes on, and put back
# after it. All of shared_prefs, databases and files/ but the two big folders (usr, home); of home only .termux, .config and .launcherctl,
# and no downloaded model (files/tai/models): no build rewrites those.
# shared_prefs/tai_secrets.xml, where the app keeps its keys, is never copied, deleted or written. `forget` deletes the copy: only after
# a `back` that succeeded, for the phone has nothing else to put back.
set -u; umask 077
. "$(dirname "${BASH_SOURCE[0]}")/common.sh"; K=$RAW/keep; T=${2:-$K/data.tar}; PKG=com.termux
sums() { tar -xOf "$T" "$1" 2>/dev/null | sha256sum | cut -c1-16; }
case ${1:-} in
  save)
    [ ! -e "$T" ] || { echo "there is a copy already: $T"; exit 1; }
    mkdir -p "$K"; rm -f "$T.part"; $A shell am force-stop $PKG
    $A adb exec-out "run-as $PKG sh -c 'l=; for d in shared_prefs databases no_backup; do [ -e \$d ] && l=\"\$l \$d\"; done; for f in files/* files/.[a-z]*; do case \$f in files/usr|files/home) ;; *) [ -e \"\$f\" ] && l=\"\$l \$f\";; esac; done; for d in .termux .config .launcherctl; do [ -e files/home/\$d ] && l=\"\$l files/home/\$d\"; done; tar --exclude=files/tai/models --exclude=shared_prefs/tai_secrets.xml\\* -cf - \$l 2>/dev/null'" > "$T.part" && "$0" check "$T.part" && mv "$T.part" "$T" ||
      { rm -f "$T.part"; echo "no copy was made: change nothing on the phone"; exit 1; } ;;
  check) # the copy is whole, and holds the settings, without the keys' file. One that was cut off between two files opens
         # like a whole one: only the 1,024 zero bytes that end a tar are missing.
    list=$(tar -tf "$T") && [ "$(tail -c 1024 "$T" | tr -d '\0' | wc -c)" = 0 ] || { echo "cut off: $T"; exit 1; }
    n=$(wc -l <<<"$list")
    echo "copy: $n files, $(du -h "$T" | cut -f1), termux_ai $(sums shared_prefs/termux_ai.xml), preferences $(sums shared_prefs/com.termux_preferences.xml)"
    [[ $list != *tai_secrets* && $list == *shared_prefs/termux_ai.xml* ]] && [ "$n" -gt 10 ] ;;
  back) # with the app stopped in the same command
    "$0" check "$T" || { echo "the copy is not good: nothing was put back"; exit 1; }
    $A adb push "$T" /data/local/tmp/keep.tar >/dev/null || exit 1
    out=$($A shell "am force-stop $PKG; chmod 644 /data/local/tmp/keep.tar; run-as $PKG sh -c 'find shared_prefs -type f ! -name tai_secrets.xml\\* -delete; rm -rf databases no_backup; tar -xf /data/local/tmp/keep.tar'; echo put back: \$?; rm -f /data/local/tmp/keep.tar" | tr -d '\r'); echo "$out"
    [[ $out == *"put back: 0"* ]] || { echo "NOT put back whole. The copy is still good: run back again"; exit 1; }
    bad=0; for f in termux_ai com.termux_preferences; do
      here=$($A adb exec-out "run-as $PKG cat shared_prefs/$f.xml" | sha256sum | cut -c1-16); [ "$here" = "$(sums shared_prefs/$f.xml)" ] && echo "$f: as in the copy" || { echo "$f: NOT as in the copy"; bad=1; }
    done; [ $bad = 0 ] ;;
  forget) rm -rf "$K"; echo "copy deleted" ;;
  *) sed -n 2,5p "$0"; exit 2 ;;
esac
