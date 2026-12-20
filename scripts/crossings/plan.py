#!/usr/bin/env python3
"""The crossing matrix for pong-crossings.sh, from the stack as `launcherctl motion-log places` gives it.

    plan.py PLACES_JSON > plan.tsv

One line per crossing: name, setup place (home:N / workspace:N), seconds to record, then the on-device
shell steps. Every Home page pair, every Workspace step up and down, the Home key and the Home gesture
from each Workspace, the Dock's page pill, and the surfaces over a place (Overview, the keyboard, the
app drawer, the palette). Coordinates are pong's (1080x2412, gesture navigation) from the flow-audit kit.
"""
import json
import sys

HOME_NEXT = "input swipe 900 1300 150 1300 250"
HOME_PREV = "input swipe 150 1300 900 1300 250"
TO_WORKSPACE = "input swipe 580 2255 580 1850 200"
WS_NEXT = "input swipe 420 2218 420 1850 200"
WS_PREV = "input swipe 420 2180 420 2390 200"
HOME_KEY = "input keyevent 3"
HOME_GESTURE = "input swipe 540 2405 540 1500 140"
BACK = "input keyevent 4"
# Overview: on Home a hold on an empty stretch of the Dock bar, in a Workspace a hold on the top bar's left chip.
# A still swipe is a hold of exactly its duration (separate motionevents drift by the shell's start-up).
OVERVIEW_HOME = "input swipe 660 2255 660 2255 1200"
# A tap on the place badge (the top bar's left chip); a hold there is its own menu.
OVERVIEW_WS = "input tap 75 177"
KEYBOARD = "input tap 997 2218"
DRAWER = "input swipe 540 1700 540 900 250"
PALETTE = "input tap 790 2255"
# launcherctl from the adb shell, as the app's own user with Termux's environment.
CTL = ("run-as com.termux sh -c 'P=/data/data/com.termux/files; export HOME=$P/home PREFIX=$P/usr "
       "TMPDIR=$P/usr/tmp PATH=$P/usr/bin:/system/bin LD_PRELOAD=$P/usr/lib/libtermux-exec-ld-preload.so "
       "TERMUX_EXEC__SYSTEM_LINKER_EXEC__MODE=disable; cd $HOME; launcherctl {}' >/dev/null")
# The Dock's page pill: one item per Home page, from the left.
PILL_X = [131, 335, 539, 743]
PILL_Y = 2255


def label(workspace):
    kinds = []
    for pane in workspace.get("panes", []):
        kind = pane.get("kind", "?")
        app = pane.get("app") or ""
        kinds.append(app.split(".")[-1] if kind == "linux_app" and app else kind)
    return "+".join(kinds) or "empty"


def main():
    places = json.load(open(sys.argv[1]))
    places = places.get("places", places)
    homes = max(1, int(places.get("homePages", 1)))
    workspaces = [w for w in places.get("workspaces", []) if w.get("panes")]
    rows = []

    def add(name, setup, steps, seconds=4):
        rows.append((name, setup, str(seconds), steps))

    for i in range(1, homes):
        add(f"home{i}-to-home{i+1}.swipe", f"home:{i}", HOME_NEXT)
        add(f"home{i+1}-to-home{i}.swipe", f"home:{i+1}", HOME_PREV)
    if 1 < homes <= len(PILL_X):
        for i in range(1, homes + 1):
            for j in range(1, homes + 1):
                if i != j:
                    add(f"home{i}-to-home{j}.pill", f"home:{i}", f"input tap {PILL_X[j-1]} {PILL_Y}")
    if homes > 1:
        add(f"home{homes}-to-home.homekey", f"home:{homes}", HOME_KEY)

    names = {w["number"]: f"ws{w['number']}" for w in workspaces}

    def panes_of(n):
        return next(w for w in workspaces if w["number"] == n)["panes"]

    def at(n, pane=None):
        """A Workspace with a known window in front: the one named, else its first that is not a
        shell (the windows a user arranges beside one), else its first."""
        if pane is None:
            ps = panes_of(n)
            pane = next((x for x in ps if x["kind"] != "shell"), ps[0])
        return f"workspace:{n}@{pane['id']}"
    numbers = sorted(names)
    if numbers:
        first = numbers[0]
        for i in range(1, homes + 1):
            add(f"home{i}-to-{names[first]}.dock", f"home:{i}", TO_WORKSPACE)
    # The Dock swipe steps through a Workspace's windows and leaves it only from one window: in a
    # Workspace of several it is a window step, named so.
    def many(n):
        return len(next(w for w in workspaces if w["number"] == n)["panes"]) > 1
    if numbers:
        if many(first):
            add(f"{names[first]}.dock-window-prev", at(first), WS_PREV)
        else:
            add(f"{names[first]}-to-home.dock", at(first), WS_PREV)
    for a, b in zip(numbers, numbers[1:]):
        if many(a):
            add(f"{names[a]}.dock-window-next", at(a), WS_NEXT)
        else:
            add(f"{names[a]}-to-{names[b]}.dock", at(a), WS_NEXT)
        if not many(b):
            add(f"{names[b]}-to-{names[a]}.dock", at(b), WS_PREV)
    for n in numbers:
        add(f"{names[n]}-to-home.homekey", at(n), HOME_KEY)
        add(f"{names[n]}-to-home.gesture", at(n), HOME_GESTURE)
        add(f"{names[n]}.overview", at(n), f"{OVERVIEW_WS}; sleep 1.5; {BACK}", 6)
        workspace = next(w for w in workspaces if w["number"] == n)
        panes = workspace["panes"]
        # Focus moving between the Workspace's windows: each in turn, then back to the first.
        if len(panes) > 1:
            for before, pane in zip(panes, panes[1:] + panes[:1]):
                what = (pane.get("app") or pane["kind"]).split(".")[-1]
                add(f"{names[n]}.focus-{what}", at(n, before), CTL.format(f"window focus {pane['id']}"))
        shell = next((x for x in panes if x["kind"] == "shell"), None)
        if shell is not None:
            add(f"{names[n]}.keyboard", at(n, shell), f"{KEYBOARD}; sleep 1.6; {BACK}", 5)

    add("home1.overview", "home:1", f"{OVERVIEW_HOME}; sleep 1.5; {BACK}", 6)
    # The drawer opens with its keyboard up: the first Back hides the keyboard, the second the drawer.
    add("home1.drawer", "home:1", f"{DRAWER}; sleep 1.6; {BACK}; sleep 0.5; {BACK}", 6)
    add("home1.palette", "home:1", f"{PALETTE}; sleep 1.6; {BACK}", 5)

    for row in rows:
        print("\t".join(row))


if __name__ == "__main__":
    main()
