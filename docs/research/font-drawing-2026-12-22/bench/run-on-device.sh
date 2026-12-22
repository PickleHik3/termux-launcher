# Runs on the device from /data/local/tmp/fbench, beside fp.old.apk and fp.new.apk. Old and new take
# turns, the order swapped each round. It stops when another app comes to the front. Read out.txt with
# stat.py. The apps stay installed.
D=/data/local/tmp/fbench; cd $D; : > out.txt
front() { dumpsys window | grep mCurrentFocus; }
free() { case "$(front)" in *com.termux/com.termux.app.TermuxActivity*|*com.termux.view.ProbeActivity*) return 0;; esac; return 1; }
free || { echo "BUSY before install: phone in use"; exit 3; }
pm install -r fp.old.apk; pm install -r fp.new.apk
r=1; while [ $r -le 6 ]; do
  if [ $((r % 2)) = 1 ]; then o="fp.old fp.new"; else o="fp.new fp.old"; fi
  for p in $o; do
    free || { echo "STOPPED at run $r: $(front)"; am force-stop fp.old; am force-stop fp.new; exit 4; }
    am force-stop $p; t=$(date +'%m-%d %H:%M:%S.000')
    am start -W -n $p/com.termux.view.ProbeActivity --ei run $r >/dev/null 2>&1
    i=0; while [ $i -lt 40 ]; do logcat -d -s FBENCH:* -T "$t" > part.txt; grep -q END part.txt && break; sleep 0.5; i=$((i+1)); done
    cat part.txt >> out.txt
    free || { echo "STOPPED after run $r: $(front)"; am force-stop fp.old; am force-stop fp.new; exit 4; }
    am force-stop $p; sleep 1
  done; r=$((r+1)); done
dumpsys thermalservice | grep -m1 "Thermal Status"; dumpsys battery | grep temperature; echo DONE
