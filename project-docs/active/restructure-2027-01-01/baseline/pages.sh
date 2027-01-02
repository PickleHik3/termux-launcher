#!/usr/bin/env bash
# pages.sh: gives the HTC's Home a second page with a clock on it, in the launcher's own stored pages and widgets, with the app stopped.
# keep.sh back takes it away.
. "$(dirname "${BASH_SOURCE[0]}")/common.sh"; d=$(mktemp -d); trap 'rm -rf "$d"' EXIT
for f in wall_pages launcher_widget_repository; do $A adb exec-out "run-as com.termux cat shared_prefs/$f.xml" > "$d/$f.xml"; done
python3 -I - "$d" <<'P' || exit 1
import sys, json, re, html
def edit(name, change):
    p = f'{sys.argv[1]}/{name}.xml'; s = open(p).read(); m = re.search(r'(<string name="state">)(.*?)(</string>)', s, re.S)
    d = json.loads(html.unescape(m.group(2))); out = change(d)
    open(p, 'w').write(s[:m.start(2)] + html.escape(json.dumps(d, separators=(',', ':')), quote=True) + s[m.end(2):]); return out
def wall(d):
    if sum(p['kind'] == 'HOME' for p in d['pages']) != 1: sys.exit('Home has more than one page already')
    new = d['next']; d['next'] = new + 1; d['pages'].insert(1, {'id': new, 'kind': 'HOME'}); return new
new = edit('wall_pages', wall)
def widgets(d):
    c = json.loads(json.dumps(next(r for r in d['records'] if r.get('builtin') == 'clock')))
    c['id'] = min(r['id'] for r in d['records']) - 1; c['page'] = new; d['records'].append(c); d['pages'] = 2; d['pageIds'] = [1, new]
edit('launcher_widget_repository', widgets)
P
$A shell am force-stop com.termux
for f in wall_pages launcher_widget_repository; do $A adb push "$d/$f.xml" /data/local/tmp/$f.xml >/dev/null || exit 1; done
$A shell "am force-stop com.termux; chmod 644 /data/local/tmp/*.xml; for f in wall_pages launcher_widget_repository; do run-as com.termux sh -c \"cat /data/local/tmp/\$f.xml > shared_prefs/\$f.xml\"; rm /data/local/tmp/\$f.xml; done"
