#!/usr/bin/env python3
"""Plays the motion pass on a phone and brings back its traces and films. measure.py reads them, report.py shows them,
and compare.py says what has become worse since an earlier pass.

    run.py DEVICE OUTDIR [--quick] [--only REGEX] [--kind time,film] [--look NAMES] [--allow leave,screen,turn,letters,private]
    run.py DEVICE OUTDIR --check         only see whether the pass can run here, and print where things are on the screen
    run.py DEVICE OUTDIR --rehearse      play everything once with nothing recorded, and look before every flow: first thing
                                         on a phone the pass was never on. In the owner's look, or in those of --look. The
                                         pictures are in OUTDIR/rehearsal
    run.py DEVICE OUTDIR --restore       put back what OUTDIR/settings.tsv and OUTDIR/phone.tsv still hold

Each batch of flows.py is played twice: "time" with a trace alone, several rounds; "film" with the launcher's motion probe
writing where every view stands, and the screen recorded. They are apart because the probe and the recorder cost frames.
A run that is in OUTDIR already is not played again, so a pass that was stopped goes on where it was.

It drives the phone: ask its owner first. It holds the lease from its first step until all is put back. Before each batch it closes what is open,
goes to the batch's place and looks at the screen: where that is not as expected it touches nothing. It stops when the
lease is refused, when the launcher is not in front, and when a terminal of the owner's is gone or one more is there. It
puts back every setting it changed, the launcher's and the phone's, also when it is stopped, and says what it could not.
The recordings stay on the phone while it plays, for a copy under way takes the link and the processor, and come over every
ten runs and at the end. They show the owner's Home and the names in their palette: delete them when they are read. Other
apps and the Assistant's page are filmed only with "private" in --allow, the list of chats and the clipboard never.

Needs `ad` of the android-control skill (AD), and a way into the launcher's own shell: an ssh alias (MOTION_SSH; pong's and
the HTC's are known) or, on a build that can be debugged, run-as.
"""
import argparse
import gzip
import json
import os
import pathlib
import re
import shlex
import shutil
import signal
import subprocess
import sys
import time
from concurrent.futures import ThreadPoolExecutor

import flows

HERE = pathlib.Path(__file__).resolve().parent
AD = os.environ.get("AD", os.path.expanduser("~/.claude/skills/android-control/ad"))
PKG = os.environ.get("PKG", "com.termux")
SSH = {"pong": "termux", "htc": "htc-launcher"}
TRACES = "/data/misc/perfetto-traces"
TEMP = "/data/local/tmp"
FRONT = f"{PKG}/com.termux.app.TermuxActivity"
TOUCHES = ("tap", "hold", "swipe", "down", "move", "up", "key", "wait")
COMMANDS = ("action", "config", "keyboard", "motion-log")
PRELUDE = (f"P=/data/data/{PKG}/files; export HOME=$P/home PREFIX=$P/usr TMPDIR=$P/usr/tmp PATH=$P/usr/bin:/system/bin "
           "LD_PRELOAD=$P/usr/lib/libtermux-exec-ld-preload.so TERMUX_EXEC__SYSTEM_LINKER_EXEC__MODE=disable; cd $HOME")
SOCKET = f"{os.environ.get('XDG_RUNTIME_DIR', '/tmp')}/motion-%C"  # one connection for the whole pass
# Quiet where no trace records, as in a rehearsal.
MARK = ("m() { echo \"B|$$|ad mark $1\" > /sys/kernel/tracing/trace_marker; echo \"E|$$\" > /sys/kernel/tracing/trace_marker; :; }"
        " 2>/dev/null")


class Stop(Exception):
    """The pass cannot go on: the owner is on the phone, or the launcher is not in front."""


class Skip(Exception):
    """This phone has not got what the batch plays with."""


class Phone:
    def __init__(self, name):
        self.name = name
        self.ssh = os.environ.get("MOTION_SSH", SSH.get(name, ""))
        self.env = dict(os.environ, AD_RUNAS_PRELUDE=PRELUDE)
        self.held, self.putting_back = None, False

    def ad(self, *args, text=None, check=True, timeout=120, back=False):
        """With `back`, and while the pass puts back what it changed, `ad` lets a command through also when the owner has
        taken the phone back."""
        p = subprocess.run([AD, "-s", self.name, *args], input=text, text=True, capture_output=True,
                           env=dict(self.env, AD_YES="1") if back or self.putting_back else self.env,
                           timeout=timeout, **({} if text is not None else {"stdin": subprocess.DEVNULL}))
        if check and p.returncode:
            raise Stop(f"ad {' '.join(args)[:80]}: {(p.stderr or p.stdout).strip()[-300:]}")
        return p.stdout

    def take(self, purpose="the motion pass"):
        """The lease, from the pass's first step until all is put back. One this session held before is left as it is."""
        if self.held is None:
            self.held = "(you)" in next((x for x in self.ad("lease", "status", check=False).splitlines()
                                         if x.startswith(self.name + " is leased")), "")
        if not self.held:
            self.ad("lease", "acquire", "--for", "30", purpose)

    def give(self):
        if not self.held:
            self.ad("lease", "release", check=False)

    def shell(self, command, **kw):
        return self.ad("shell", command, **kw)

    def termux(self, script, check=True, timeout=120):
        if not self.ssh:
            return self.ad("runas", PKG, script, check=check, timeout=timeout)
        # Through sh: the owner's own shell may be another (fish on pong).
        p = subprocess.run(["ssh", "-o", "BatchMode=yes", "-o", "ControlMaster=auto", "-o", f"ControlPath={SOCKET}",
                            "-o", "ControlPersist=60", self.ssh, "sh -s"], input=script, text=True, capture_output=True, timeout=timeout)
        if check and p.returncode:
            raise Stop(f"ssh {self.ssh}, exit {p.returncode}: {(p.stderr or p.stdout).strip()[-300:]}")
        return p.stdout

    def play(self, steps):
        return self.ad("play", "-", text="\n".join(steps) + "\n", timeout=300)

    def in_front(self):
        return FRONT in self.shell("dumpsys window | grep mCurrentFocus", check=False)

    def nodes(self):
        """[(name, id, flags, (left, top, right, bottom))] of what is on the screen."""
        found = []
        for line in self.ad("ui").splitlines():
            box = re.search(r"\((-?\d+),(-?\d+)\)-\((-?\d+),(-?\d+)\)", line)
            if not box:
                continue
            desc = re.search(r'desc="([^"]*)"', line)
            ident = re.search(r"\bid=(\S+)", line)
            flags = re.search(r"\[([a-z,-]+)\]", line)
            found.append((desc[1] if desc else "", ident[1] if ident else "", flags[1] if flags else "",
                          tuple(map(int, box.groups()))))
        return found


# --- where things are -------------------------------------------------------------------------------------------------

def centre(box):
    return (box[0] + box[2]) // 2, (box[1] + box[3]) // 2


def find(nodes, pattern, flag="", ident=""):
    for desc, name, flags, box in nodes:
        if ident and name != ident or flag and flag not in flags:
            continue
        if re.search(pattern, desc):
            return box
    return None


def free_spot(nodes, box):
    """A point half way up the box to start a swipe from: between its buttons, and where there is no room, on an app."""
    y = (box[1] + box[3]) // 2
    middle = (box[0] + box[2]) / 2
    taken = [(d, b) for d, _, f, b in nodes if "clickable" in f and b[1] <= y <= b[3] and b != box]
    spots = []
    for x in range(box[0] + 20, box[2] - 20, 4):
        on = next((d for d, b in taken if b[0] - 6 <= x <= b[2] + 6), None)
        # A swipe that starts on one of these is the button's own.
        if on is None or not re.match(r"Navigation|Trackpad|Assistant|Keyboard|Workspace|Home page|Search|New|Float|Overview", on):
            spots.append((on is not None, abs(x - middle), x))
    return (min(spots)[2], y) if spots else None


def free_heights(nodes, across, height, dp):
    """The heights above the Dock at which a finger can go down at every one of `across` and touch nothing but the page: no
    widget, whose rows a swipe may send away, no icon and no button."""
    # Whatever is not as large as the page itself counts, also what says nothing of itself.
    boxes = [b for d, _, f, b in nodes if b[3] - b[1] < (.8 if d or "click" in f else .6) * height]
    dock = find(nodes, r"^Dock$", ident="control_bar")
    return [y for y in range(int(60 * dp), int((dock[1] if dock else .7 * height) - 24 * dp), 8)
            if not any(b[0] - 8 <= x <= b[2] + 8 and b[1] - 8 <= y <= b[3] + 8 for x in across for b in boxes)]


def home_points(nodes, width, height, dp, others=()):
    at = {}
    dock = find(nodes, r"^Dock$", ident="control_bar")
    spot = dock and free_spot(nodes, dock)
    if spot:
        x, y = spot
        at["home.dock"], at["home.dock.up"], at["home.dock.up2"] = (x, y), (x, y - 190 * dp), (x, y - 260 * dp)
        at["home.dock.left"], at["home.dock.left2"] = (max(8, x - .45 * width), y), (max(8, x - .6 * width), y)
    for name, pattern in (("home.page1", r"^Home page 1 of"), ("home.page2", r"^Home page 2 of"), ("home.search", r"^Search$")):
        box = find(nodes, pattern, "clickable")
        if box:
            at[name] = centre(box)
    letters = find(nodes, r"^Alphabet$")
    if letters:
        # In the Dock they lie, beside Home they stand.
        x, y = centre(letters)
        lying = letters[2] - letters[0] > letters[3] - letters[1]
        inside = 24 * dp
        at["home.letters.mid"] = (x, y)
        at["home.letters.left"] = (letters[0] + inside, y) if lying else (x, letters[1] + inside)
        at["home.letters.right"] = (letters[2] - inside, y) if lying else (x, letters[3] - inside)
    row = find(nodes, r"^App page \d+ of [2-9]")
    if row:
        y, wide = centre(row)[1], row[2] - row[0]
        at["home.apps.left"], at["home.apps.right"] = (row[0] + .15 * wide, y), (row[0] + .85 * wide, y)
    # An app to press: one that opens quickly and holds nothing private, on a page or else on the Dock.
    icons = [(d, b) for d, _, f, b in nodes if "long-clickable" in f and b[2] - b[0] < width * .6]
    for wanted in ("Settings", "Clock", "Calculator", "Files", "Browser", "YT Music"):
        box = next((b for d, b in icons if d.startswith(wanted)), None)
        if box:
            x, y = centre(box)
            at["home.icon"] = (x, y)
            break
    rows = free_heights([*nodes, *others], [.15 * width, .85 * width], height, dp)
    if rows:
        y = min(rows, key=lambda v: abs(v - .45 * height))
        at["home.free.left"], at["home.free.right"], at["home.free.mid"] = (.15 * width, y), (.85 * width, y), (.5 * width, y)
    low = [y for y in free_heights(nodes, [.5 * width], height, dp) if y > .4 * height]
    if low:
        at["home.low"] = (.5 * width, min(low, key=lambda v: abs(v - .62 * height)))
    # An empty place: the point of the page that is furthest from anything that answers a touch.
    boxes = [b for _, _, f, b in nodes if "clickable" in f] + ([dock] if dock else [])
    bottom = int((dock[1] if dock else height * .8) - 40 * dp)
    spots = [(min([max(l - x, x - r, t - y, y - b) for l, t, r, b in boxes] or [0]), x, y)
             for x in range(width // 6, width, width // 6) for y in range(int(90 * dp), bottom, int(30 * dp))]
    room, x, y = max(spots, default=(0, 0, 0))
    if room > 24 * dp:
        at["home.empty"] = (x, y)
    return at


def workspace_points(nodes, prefix, height, dp, strip=None):
    """`strip` is where Android's own gesture area at the foot begins: a drag from there is Android's."""
    at = {}
    dock = find(nodes, r"^Dock$", ident="control_bar")
    spot = dock and free_spot(nodes, dock)
    if spot:
        x, y = spot
        at[prefix + "dock"], at[prefix + "dock.down"] = (x, y), (x, min(height - 2, y + 80 * dp))
    box = find(nodes, r"^Keyboard$", "clickable")
    if box:
        at[prefix + "keyboard"] = centre(box)
    for n in (1, 2):
        # The Dock's tabs of a folded window, or the windows in the top bar.
        box = find(nodes, rf"^{n} · motion-", "clickable") or find(nodes, rf"^motion-{'ab'[n - 1]}\b.*window", "clickable")
        if box:
            at[f"{prefix}tab{n}"] = centre(box)
    title = find(nodes, r"^Move window$")
    if title:
        y = centre(title)[1]
        wide = title[2] - title[0]
        at[prefix + "title.left"], at[prefix + "title.right"] = (title[0] + .15 * wide, y), (title[0] + .75 * wide, y)
        at[prefix + "title.mid"] = (title[0] + .4 * wide, y)
    pill = find(nodes, r"^Float$"), find(nodes, r"^Maximize$")
    if all(pill):
        at[prefix + "pill"] = centre((pill[1][0], pill[1][1], pill[0][2], pill[0][3]))
    host = find(nodes, r"", ident="inapp_keyboard_container")
    if host:
        x, top = centre(host)[0], host[1]
        tall = host[3] - host[1]
        if tall < 120 * dp:
            # Above Android's strip, where the handle reaches into it.
            grip = min(top + 14 * dp, (strip or height) - 8)
            if grip > top + 2:
                at[prefix + "handle"] = (x, grip)
                at[prefix + "handle.up"], at[prefix + "handle.half"] = (x, top - 240 * dp), (x, top - 90 * dp)
        else:
            at[prefix + "handle"], at[prefix + "handle.down"] = (x, top + 6 * dp), (x, height - 30 * dp)
            row = top + .15 * tall
            at[prefix + "key1"], at[prefix + "key2"], at[prefix + "key3"] = (
                (host[0] + f * (host[2] - host[0]), row) for f in (.25, .45, .65))
            at[prefix + "delete"] = (host[2] - .06 * (host[2] - host[0]), top + .6 * tall)
    return at


def named(steps):
    """The places of the screen that the first touch of a flow names."""
    return re.findall(r"\{((?:home|ws|wskb)\.[^}]+)\}", next((s for s in steps if "{home." in s or "{ws" in s), ""))


def fill(step, at):
    """The step with its {points} as numbers."""
    def put(m):
        if m[1] in at:
            return at[m[1]] if isinstance(at[m[1]], str) else str(round(at[m[1]]))
        if m[1] not in at["named"]:
            raise Skip(f"no {m[1]} on this phone's screen")
        return "{} {}".format(*(round(v) for v in at["named"][m[1]]))
    return re.sub(r"\{([^}]+)\}", put, step)


# --- one run ----------------------------------------------------------------------------------------------------------

class Pass:
    def __init__(self, phone, out):
        self.phone, self.out = phone, out
        self.changed = {}
        self.points = {}
        self.terminals, self.spare, self.home_pages = None, 1, 1

    def measure(self):
        """How large the screen is and what Android keeps of it."""
        phone = self.phone
        size = phone.shell("wm size; wm density")
        self.width, self.height = map(int, re.findall(r"(\d+)x(\d+)", size)[-1])
        self.dp = int(re.findall(r"density: (\d+)", size)[-1]) / 160
        # Android keeps the foot for its gestures only where it has no buttons there.
        foot = phone.shell("settings get secure navigation_mode; dumpsys window | grep 'type=mandatorySystemGestures' "
                           "| grep 'sideHint=BOTTOM'", check=False)
        at = re.search(r"frame=\[\d+,(\d+)\]", foot)
        self.strip = int(at[1]) if at and foot.split()[:1] == ["2"] else None

    def home_key(self):
        home = self.phone.shell("cmd package resolve-activity --brief -a android.intent.action.MAIN "
                                "-c android.intent.category.HOME | tail -1").strip()
        if not home.startswith(PKG + "/"):
            raise Stop(f"the Home key goes to {home} on this phone, and the flows press it")

    def check(self):
        """Whether the pass can run here: each thing it stands on, tried once, with no flow played."""
        good = True
        phone = self.phone
        print(phone.shell(f"dumpsys package {PKG} | grep -m1 versionName; getprop ro.build.version.release; "
                          "dumpsys battery | grep -E ' level|powered: true'; settings get system display_refresh_rate_mode"))
        if not phone.in_front():
            raise Stop("the launcher is not in front")
        self.home_key()
        said = phone.termux("launcherctl motion-log probe on; launcherctl motion-log probe off")
        if said.count('"ok":true') != 2:
            good = False
            print("NO PROBE in this build: films say less")
        # A mark of each of the three ways in, in one short trace.
        phone.shell(f"perfetto --txt -c - -o {TRACES}/motion-check.pftrace --background > {TEMP}/motion-check.pid; sleep 1",
                    text=(HERE / "trace.pbtxt").read_text())
        phone.termux(MARK + "\nm termux#1")
        phone.shell(MARK + "\nm shell#1")
        phone.play(["mark touch#1", "wait 50"])
        phone.shell(f"kill -INT $(cat {TEMP}/motion-check.pid); sleep 1.5")
        here = self.out / "check.pftrace"
        phone.ad("adb", "pull", f"{TRACES}/motion-check.pftrace", str(here))
        phone.shell(f"rm -f {TRACES}/motion-check.pftrace {TEMP}/motion-check.pid", check=False)
        trace = here.read_bytes()
        for way in ("termux", "shell", "touch"):
            there = f"ad mark {way}#1".encode() in trace
            good &= there
            print(f"marks from {way}: {'yes' if there else 'NO, its batches cannot be measured'}")
        named = {}
        for prefix in ("home.", "ws.", "wskb."):
            named.update(self.read(prefix))
        for k, v in named.items():
            print(f"  {k:20s}", *map(round, v))
        for name, batch in flows.BATCHES.items():
            lacking = [p for p in re.findall(r"\{((?:home|ws|wskb)\.[^}]+)\}", batch["steps"])
                       if p not in named and not p.startswith("ws.tab")]
            if lacking:
                print(f"will be left out: {name}, for want of {', '.join(sorted(set(lacking)))}")
        return good

    KEPT = (("global", "stay_on_while_plugged_in"), ("system", "accelerometer_rotation"), ("system", "user_rotation"))

    def stay_awake(self):
        """Keeps the screen on while the phone is on its charger, and notes the phone's own settings that the pass touches."""
        kept = self.out / "phone.tsv"
        if not kept.exists():
            said = self.phone.shell("; ".join(f"settings get {space} {name}" for space, name in self.KEPT)).split()
            if len(said) != len(self.KEPT):
                raise Stop("the phone did not say how its rotation and its stay-awake setting stand")
            kept.write_text("".join(f"{space}\t{name}\t{v}\n" for (space, name), v in zip(self.KEPT, said)))
        self.phone.shell("settings put global stay_on_while_plugged_in 15; input keyevent WAKEUP")

    def phone_back(self):
        """Puts the phone's own settings back. The note of them goes only once the phone says they are."""
        kept = self.out / "phone.tsv"
        if not kept.exists():
            return []
        rows = [line.split("\t") for line in kept.read_text().splitlines()]
        put = lambda space, name, v: f"settings delete {space} {name} >/dev/null" if v == "null" else f"settings put {space} {name} {v}"
        # The rotation itself before the switch that lets it turn by itself.
        said = self.phone.shell("; ".join(put(*r) for r in reversed(rows)) + "; "
                                + "; ".join(f"settings get {r[0]} {r[1]}" for r in rows), check=False, back=True).split()
        left = [f"{r[1]} is not back to {r[2]}" for r, now in zip(rows, said + ["?"] * 9) if r[2] != now and r[1] != "user_rotation"]
        if not left:
            kept.unlink()
        return left

    # settings

    def settings(self):
        """The launcher's settings before the pass, kept in OUTDIR the first time."""
        kept = self.out / "settings.tsv"
        if not kept.exists():
            rows = re.findall(r"^([a-z][\w.-]+) = (.*)$", self.phone.termux("launcherctl config list"), re.M)
            if len(rows) < 50:
                raise Stop("launcherctl config list answered too little to put the settings back from")
            kept.write_text("".join(f"{k}\t{v}\n" for k, v in rows))
        return dict(line.split("\t", 1) for line in kept.read_text().splitlines())

    def scene(self):
        """Notes in OUTDIR what the pass is played on and with, for compare.py. A pass that goes on with another build or
        other settings would be no pass of either, so it stops."""
        said = self.phone.shell(f"getprop ro.product.model; sha256sum $(pm path {PKG} | head -1 | cut -d: -f2) | cut -c1-12; "
                                f"dumpsys package {PKG} | grep -m1 versionName").strip().split("\n")
        if len(said) != 3 or not re.fullmatch(r"[0-9a-f]{12}", said[1].strip()):
            raise Stop("the phone did not say which build it has")
        # What is on Home by its kind and place alone: nothing the owner wrote goes into the note.
        shown = self.phone.termux(
            "cd $HOME; echo wallpaper $(cat $HOME/.termux/background/background.* 2>/dev/null | cksum); echo widgets $(grep -oE "
            "'provider&quot;:&quot;[^&]*|cell&quot;:[^}]*' ../../shared_prefs/launcher_widget_repository.xml 2>/dev/null | cksum)", check=False)
        now = dict(phone=self.phone.name, package=PKG, model=said[0].strip(), build=said[1].strip(), version=said[2].split("=")[-1].strip(),
                   home_pages=self.home_pages, settings=self.settings(),
                   **{k: v.strip() for k, v in re.findall(r"^(wallpaper|widgets) (.+)$", shown, re.M)})
        kept = self.out / "scene.json"
        if not kept.exists():
            if any(self.out.glob("*/about.txt")):
                raise Stop("this OUTDIR holds runs, and no note of the build they were played with: take a new one")
            kept.write_text(json.dumps(dict(now, when=time.strftime("%Y-%m-%d %H:%M"))))
            return
        then = json.loads(kept.read_text())
        other = [k for k in ("phone", "package", "build", "wallpaper", "widgets") if then.get(k) != now.get(k)]
        other += [k for k in then["settings"].keys() & now["settings"].keys() if then["settings"][k] != now["settings"][k]]
        if other:
            raise Stop(f"this OUTDIR was begun with another {', '.join(sorted(other)[:4])}: take a new one")

    def listed(self):
        return dict(re.findall(r"^([a-z][\w.-]+) = (.*)$", self.phone.termux("launcherctl config list"), re.M))

    def set(self, wanted, sure=False):
        """Leaves these settings changed and the others as they were. `sure` looks at the whole list: a flow may have
        changed one."""
        own = self.settings()
        unknown = [k for k in wanted if k not in own]
        if unknown:
            raise Skip(f"this build has no setting {unknown[0]}")
        if wanted == self.changed and not sure:
            return
        for _ in range(4):
            now = self.listed()
            # What a look takes along with it (its own glass values) stays while it is on, and goes back after.
            todo = {k: v for k, v in {**own, **wanted}.items() if now.get(k) != v
                    and not (wanted and k not in wanted and k not in self.changed and k.startswith("look."))}
            if not todo:
                break
            # The look first and alone: it brings most of the other values along, and one that is written by itself no longer
            # follows its look.
            first = ["look"] if "look" in todo else sorted(todo)
            self.phone.termux("; ".join(f"launcherctl config set {k} {shlex.quote(todo[k])} >/dev/null 2>&1" for k in first)
                              + "; sleep 2")
        self.changed = dict(wanted)
        self.points = {}

    # the terminals of the pass's own

    def prepare(self, batch, state, probe):
        """Goes to the batch's place, with a terminal of the pass's own in front on a Workspace."""
        # With its page off the launcher asks whether to turn it on, and the question stays over every batch after this one.
        if {**self.settings(), **self.changed}.get(batch.get("on")) == "false":
            raise Skip(f"{batch['on']} is off")
        text = {"long text": "seq -f 'line %g of the motion pass, long enough to cross the whole screen' 1 2500; exec sh",
                "reader": "stty -echo; cat > /dev/null",
                "busy": "while :; do seq 1 120; sleep 0.05; done"}.get(state, "exec sh")
        place = batch["place"]
        lines = [self.close_own() + "; sleep 0.3; launcherctl motion-log places",
                 f"launcherctl motion-log probe {'on' if probe else 'off'} >/dev/null; launcherctl keyboard hide >/dev/null 2>&1; :"]
        if place.startswith("workspace") or "{ws" in batch["steps"] or batch.get("window"):
            where = "new" if place == "workspace:own" else "1"
            lines.append(f"O=$(launcherctl window open --workspace {where} --title motion-a --tag motion --focus"
                         f" -- sh -c {shlex.quote(text)}) || {{ echo \"$O\"; exit 5; }}")
            lines.append("A=${O#*'\"id\":\"'}; A=${A%%'\"'*}; echo $A > $TMPDIR/motion-own")
            lines.append("echo \"$O\"")
            if state == "two panes":
                lines.append("launcherctl pane open --from $A --title motion-b --tag motion --no-focus --print-id -- sh"
                             " >> $TMPDIR/motion-own")
            elif state == "second workspace":
                lines.append("launcherctl window open --workspace new --title motion-b --tag motion --no-focus --print-id"
                             " -- sh >> $TMPDIR/motion-own")
            lines.append("sleep 0.4")
        said = self.phone.termux("\n".join(lines))
        self.same_terminals(said)
        opened = re.findall(r'"workspace":(\d+)', said.split('"places"')[-1].split("\n", 1)[-1])
        if place == "workspace:own":
            self.spare = int(opened[0])
        self.phone.termux(f"launcherctl motion-log go {self.place(batch)} >/dev/null || exit 4; sleep 0.8")

    def place(self, batch):
        """Where a batch plays. One that stays in a Workspace has an empty one to itself, so that no command of it can reach
        a terminal of the owner's; one that crosses to Home plays in the Workspace next to Home."""
        return batch["place"].replace("own", str(self.spare)).replace("last", str(self.home_pages))

    def same_terminals(self, said):
        """Stops the pass when the owner's terminals are not the ones it began with: a touch went where it should not."""
        line = next((x for x in said.splitlines() if '"places"' in x), "")
        if not line:
            raise Stop("the launcher did not say which terminals it has")
        self.home_pages = json.loads(line)["places"]["homePages"] or 1
        here = {w["number"]: len(w["panes"]) for w in json.loads(line)["places"]["workspaces"] if w["panes"]}
        if self.terminals is None:
            self.terminals = here
        if here != self.terminals:
            raise Stop(f"the terminals in each Workspace are {here}, and they were {self.terminals}")

    @staticmethod
    def close_own():
        return ("[ -f $TMPDIR/motion-own ] && for i in $(sort -rn $TMPDIR/motion-own); do "
                "launcherctl pane close $i >/dev/null 2>&1; done; rm -f $TMPDIR/motion-own")

    def where(self, batch, state):
        """The points a batch names, by the screen as it is now. It leaves the phone at the batch's start."""
        steps = batch["steps"]
        at = {"named": {}}
        at.update({k: v * self.width for k, v in {"right": .85, "left": .15, "centre": .5}.items()})
        at.update(mid=.45 * self.height, low=.62 * self.height, high=.25 * self.height)
        # One for every page, and Home's layout keeps it.
        at["keyboard.type"] = self.settings().get("layout.home.portrait.keyboard_form", "docked")
        at["last"] = str(self.home_pages)
        start = "home." if batch["place"].startswith("home") else "ws."
        moved = False
        for prefix in ("home.", "ws.", "wskb."):
            if prefix == start or "{" + prefix not in steps or batch.get("keyboard") and prefix == "wskb.":
                continue
            key = prefix if prefix == "home." else prefix + state
            if key not in self.points:
                self.points[key], moved = self.read(prefix, self.place(batch)), True
            at["named"].update(self.points[key])
        if moved:
            self.phone.termux(f"launcherctl motion-log go {self.place(batch)} >/dev/null; sleep 0.8")
        at["named"].update(self.seen(start))
        if batch.get("keyboard"):
            self.phone.termux("launcherctl keyboard show >/dev/null; sleep 1.1")
            at["named"].update(self.seen("wskb."))
            if "wskb.handle.down" not in at["named"]:
                raise Skip("the launcher's keyboard did not come up")
        return at

    def seen(self, prefix):
        """The points of the place the phone is at, from its screen as it is now, with nothing open over it."""
        if not self.phone.in_front():
            raise Stop("the launcher is not in front")
        nodes = self.phone.nodes()
        over = next((i for _, i, _, _ in nodes if i in ("command_palette_host", "action_sheet_scrim")), None)
        if over or not find(nodes, r"^Dock$", ident="control_bar"):
            raise Skip(f"something lay over the screen ({over or 'no Dock to be seen'})")
        if prefix == "home.":
            if "other pages" not in self.points:
                # Every page must have room where a finger sweeps across them: a sweep that does not take leaves the next one on
                # another page than it was meant for.
                here = next((d.split()[2] for d, _, f, _ in nodes if d.startswith("Home page ") and "selected" in f), "1")
                others = []
                for n in range(1, self.home_pages + 1):
                    if str(n) != here:
                        self.phone.termux(f"launcherctl motion-log go home:{n} >/dev/null; sleep 0.8")
                        others += [x for x in self.phone.nodes() if x[0] != "Dock"]
                if others:
                    self.phone.termux(f"launcherctl motion-log go home:{here} >/dev/null; sleep 0.8")
                self.points["other pages"] = others
            return home_points(nodes, self.width, self.height, self.dp, self.points["other pages"])
        return workspace_points(nodes, prefix, self.height, self.dp, self.strip)

    def read(self, prefix, place="workspace:1"):
        """The points of another place than the batch's start: goes there, looks, and leaves the keyboard down."""
        if prefix == "home." or not place.startswith("workspace"):
            place = "home:1" if prefix == "home." else "workspace:1"
        keys = "show" if prefix == "wskb." else "hide"
        self.phone.termux(f"launcherctl motion-log go {place} >/dev/null; launcherctl keyboard {keys} >/dev/null 2>&1; sleep 1")
        found = self.seen(prefix)
        if keys == "show":
            self.phone.termux("launcherctl keyboard hide >/dev/null; sleep 0.8")
        return found

    # playing

    def play(self, name, times, at, kind="time", only=None):
        """The batch's flows, so many times over, each named in the trace as NAME#ROUND before its first step."""
        for channel, lines in self.script(name, times, at, kind, only):
            if channel == "look":
                wrong = self.wrong(lines, at, self.place(flows.BATCHES[name]))
                if wrong:
                    raise Skip(f"stopped before {lines[0]}: {wrong}")
            elif channel == "touch":
                said = self.phone.play(lines)
                if "not in front" in said:
                    raise Stop("the launcher left the front while a batch was played")
            elif channel == "termux":
                # Its own number, for finish(): the shell goes on when the connection to it is cut.
                self.phone.termux("\n".join(["echo $$ > $TMPDIR/motion-shell", MARK, *lines, "rm -f $TMPDIR/motion-shell"]))
            else:
                self.phone.shell(MARK + "\n" + "\n".join(lines))

    def script(self, batch, times, at, kind="time", only=None):
        """[(channel, lines)]: runs of steps that one connection can play without a break."""
        parts = []
        for turn in range(1, times + 1):
            for name, steps in flows.flows_of(batch):
                if kind == "film" and flows.private(name) or only and name != only:
                    continue
                head = f"{name}#{turn}"
                if flows.BATCHES[batch].get("stays") and steps[0].split()[0] in COMMANDS + ("SPLIT", "CLOSE"):
                    # Somebody who took the phone in the middle of a batch is somewhere else by now.
                    guard = (f"launcherctl motion-log places | grep -q '\"front\":\"Workspace {self.spare}\"' "
                             "|| { echo 'the phone is somewhere else' >&2; exit 9; }")
                    if parts and parts[-1][0] == "termux":
                        parts[-1][1].append(guard)
                    else:
                        parts.append(("termux", [guard]))
                # The first round is looked at, flow by flow: a movement that ended elsewhere than it should, in this look of
                # all, must not have the next finger come down on whatever is there. The rounds after it are the same again, and
                # are looked at where they begin.
                if parts and (turn == 1 or name == flows.flows_of(batch)[0][0]) and not only and flows.BATCHES[batch].get("asks") != "leave" and named(steps):
                    parts[-1][1].append("mark end#0" if parts[-1][0] == "touch" else "m end#0")
                    parts.append(("look", [name, *steps]))
                for step in steps:
                    channel, line = self.line(step, at)
                    # Starting the touch player takes seconds, so a key among commands goes through the shell.
                    if step.startswith("key ") and any(s.split()[0] in COMMANDS for s in flows.BATCHES[batch]["steps"].split("\n") if s.strip()):
                        channel, line = "shell", "input keyevent " + step.split()[1]
                    # `ad play` stops at once where another app is in front, which is what this batch is about.
                    if flows.BATCHES[batch].get("asks") == "leave" and channel == "touch":
                        channel, line = "shell", "input " + line.replace("key ", "keyevent ")
                        if "tap" in line:
                            line = (f"case \"$(dumpsys window | grep mCurrentFocus)\" in *{FRONT}*) {line};; "
                                    "*) echo 'another app is in front' >&2; exit 9;; esac")
                    if channel == "any":
                        channel = parts[-1][0]
                    if not parts or parts[-1][0] != channel:
                        parts.append((channel, []))
                    lines = parts[-1][1]
                    if channel == "touch":
                        lines += [f"mark {head}"] if head else []
                        lines.append(line)
                    else:
                        lines += [f"m {head}"] if head else []
                        wait = re.fullmatch(r"wait (\d+)", line)
                        lines.append(f"sleep {int(wait[1]) / 1000}" if wait else line)
                    head = ""
        if not parts:
            return parts
        # The end of the last flow.
        channel, lines = parts[-1]
        lines.append("mark end#0" if channel == "touch" else "m end#0")
        return parts

    def line(self, step, at):
        word = step.split()[0]
        if word == "wait":
            return "any", step
        if word == "key" and step.split()[1] in ("POWER", "WAKEUP"):
            return "shell", "input keyevent " + step.split()[1]
        if word in TOUCHES:
            return "touch", fill(step, at)
        if word in COMMANDS:
            return "termux", f"launcherctl {fill(step, at)} >/dev/null"
        if step == "SPLIT":
            return "termux", ("launcherctl pane open --from $(head -1 $TMPDIR/motion-own) --title motion-b --tag motion"
                              " --focus --print-id -- sh >> $TMPDIR/motion-own")
        if step == "CLOSE":
            return "termux", ("launcherctl pane close $(tail -1 $TMPDIR/motion-own) >/dev/null;"
                              " sed -i '$d' $TMPDIR/motion-own")
        x = self.width // 2
        return "shell", {"start": f"am start -n {step.split()[-1]} >/dev/null",
                         "turn": f"settings put system user_rotation {step.split()[-1]}",
                         "unlock": f"input swipe {x} {int(self.height * .8)} {x} {int(self.height * .25)} 160",
                         # A phone with buttons at its foot has no such gesture.
                         "gesture-home": "input keyevent HOME" if self.strip is None else f"input swipe {x} {self.height - 4} {x} {int(self.height * .55)} 140"}[word]

    def played(self, name, look):
        """The batch that is played for this one in a look: the way to a Workspace depends on where the Workspaces lie."""
        place = flows.LOOKS[look].get("workspaces.place", self.settings().get("workspaces.place"))
        return "home-workspace-beside" if name == "home-workspace" and place == "beside" else name

    def run(self, name, look, state, kind):
        name = self.played(name, look)
        batch = flows.BATCHES[name]
        state = state or batch.get("state", "")
        target = self.out / f"{name}.{look}{'.' + state.replace(' ', '-') if state else ''}.{kind}"
        if (target / "done").exists() or (target / "on-phone.tsv").exists():
            return "there already"
        phone = self.phone
        phone.take()
        trace = film = ""
        try:
            # HOME closes what the batch before may have left open.
            before = phone.shell("F=$(dumpsys window | grep mCurrentFocus); echo \"$F\"; "
                                 f"case \"$F\" in *{FRONT}*) input keyevent HOME; sleep 0.7;; esac")
            if FRONT not in before:
                raise Stop("the launcher is not in front")
            self.set(flows.LOOKS[look])
            self.prepare(batch, state, kind == "film")
            at = self.where(batch, state)
            # Every step must have its point before anything is recorded.
            times = flows.rounds(name, kind)
            self.script(name, times, at, kind)
            target.mkdir(parents=True, exist_ok=True)
            stamp = f"motion-{os.getpid()}-{int(time.time())}"
            trace, film = f"{TRACES}/{stamp}.pftrace", f"{TEMP}/{stamp}.mp4"
            turned = batch.get("asks") == "turn"
            began = phone.shell(("settings put system accelerometer_rotation 0; " if turned else "")
                                + f"P=$(perfetto --txt -c - -o {trace} --background); echo on $P; "
                                + (f"screenrecord --bit-rate 40000000 --time-limit 175 {film} >/dev/null 2>&1 & echo on $!; "
                                   if kind == "film" else "") + "sleep 1",
                                text=(HERE / "trace.pbtxt").read_text().replace("com.termux", PKG))
            recorders = re.findall(r"^on (\d+)", began, re.M)
            if len(recorders) != (2 if kind == "film" else 1):
                raise Stop(f"the recording did not start: {began[-200:]}")
            try:
                if kind == "film":
                    # Once more with the trace running: then it has every view's place from the start.
                    phone.termux("launcherctl motion-log probe on >/dev/null; sleep 0.2")
                self.play(name, times, at, kind)
            finally:
                pids = " ".join(recorders)
                after = phone.shell(f"kill -INT {pids}; for p in {pids}; do for i in 1 2 3 4 5 6 7 8 9 10 11 12; do "
                                    "kill -0 $p 2>/dev/null || break; sleep 0.3; done; kill -0 $p 2>/dev/null && "
                                    "{ kill -TERM $p; echo STILL RECORDING; }; done; "
                                    + ("input keyevent HOME; sleep 1.2; " if batch.get("asks") == "leave" else "") +
                                    "dumpsys window | grep mCurrentFocus; dumpsys battery | grep -E 'level|temperature'; "
                                    "dumpsys thermalservice | grep -m1 'Thermal Status'; "
                                    f"dumpsys package {PKG} | grep -m1 versionName", check=False, back=True)
            if "STILL RECORDING" in after:
                raise Stop("the recording would not stop, and the next one would be spoilt by it")
            (target / "about.txt").write_text(f"batch {name}\nlook {look}\nstate {state}\nkind {kind}\npackage {PKG}\n"
                                              f"size {self.width} {self.height}\nsteps {json.dumps(flows.prints(name))}\n{after}")
            if FRONT not in after:
                raise Stop("the launcher was not in front at the end of the batch")
            (target / "on-phone.tsv").write_text(f"{trace}\ttrace.pftrace\n" + (f"{film}\tfilm.mp4\n" if kind == "film" else ""))
            trace = film = ""
            if name == "theme":
                self.set(flows.LOOKS[look], sure=True)
            return "played"
        finally:
            if trace:
                # A run that did not reach its end: nobody would fetch these, and they may show what the owner did since.
                phone.shell(f"rm -f {trace} {film}", check=False, back=True)

    def bring(self):
        """The recordings that are still on the phone, packed for the way, and taken off it once they are here whole."""
        todo = [(p.parent, *line.split("\t")) for p in sorted(self.out.glob("*/on-phone.tsv"))
                if not (p.parent / "done").exists() for line in p.read_text().splitlines()]
        if not todo:
            return
        with ThreadPoolExecutor(3) as pool:
            for (target, _, name), job in [(j, pool.submit(self.fetch, *j)) for j in todo]:
                try:
                    job.result()
                except Exception as why:  # it stays on the phone, and the next run of the pass tries again
                    print(f"not brought over: {target.name}/{name}: {str(why)[-200:]}", file=sys.stderr)
        for target in {j[0] for j in todo}:
            if all((target / line.split("\t")[1]).exists() for line in (target / "on-phone.tsv").read_text().splitlines()):
                (target / "done").write_text("")

    def fetch(self, target, there, name):
        here = target / name
        if name.endswith(".pftrace"):
            packed = f"{TEMP}/{pathlib.Path(there).name}.gz"
            self.phone.shell(f"gzip -1 -c {there} > {packed}", timeout=180)
            self.phone.ad("adb", "pull", packed, f"{here}.gz", timeout=600)
            with gzip.open(f"{here}.gz") as a, open(f"{here}.part", "wb") as b:
                shutil.copyfileobj(a, b)
            os.replace(f"{here}.part", here)
            os.remove(f"{here}.gz")
            there += f" {packed}"
        else:
            self.phone.ad("adb", "pull", there, f"{here}.part", timeout=600)
            os.replace(f"{here}.part", here)
        self.phone.shell(f"rm -f {there}", check=False)

    # the rehearsal

    def wrong(self, steps, at, place):
        """Looks whether the first touch of these steps meets what it is meant for; says what is wrong, or nothing. Where the
        launcher is takes a second; what is on the screen takes three, and is asked only before a tap or a long press."""
        names = named(steps)
        if not names:
            return ""
        front = json.loads(self.phone.termux("launcherctl motion-log places"))["places"]["front"]
        meant = "Home" if names[0].startswith("home.") else "Workspace " + (place.split(":")[1] if place.startswith("workspace") else "1")
        # A page is swept only where both ends were seen to be free, which is the first two.
        swept = any(n.startswith("home.free") for n in names)
        if not (front in ("Home page 1", "Home page 2") if swept else front.startswith("Home") if meant == "Home" else front == meant):
            return f"the launcher is at {front}, not at {meant}"
        if not any(s.startswith(("tap {", "hold {")) for s in steps[:2]):
            return ""
        now = self.seen(names[0].split(".")[0] + ".")
        for n in names:
            if n not in now:
                return f"{n} is not on the screen"
            if max(abs(a - b) for a, b in zip(now[n], at["named"][n])) > 12 * self.dp:
                return f"{n} is at {now[n]}, not at {at['named'][n]}"
        return ""

    def rehearse(self, name, state, look="own"):
        """Plays a batch once, flow by flow, with nothing recorded: looks at the screen before each, counts the owner's
        terminals after it, and keeps a picture. For a phone this pass was never on."""
        name = self.played(name, look)
        batch, phone = flows.BATCHES[name], self.phone
        whole = batch.get("asks") not in (None, "beside") and batch["asks"]
        shots = f"{TEMP}/motion-shots"
        phone.take()
        phone.shell(f"input keyevent HOME; mkdir -p {shots}; sleep 0.7")
        if not phone.in_front():
            raise Stop("the launcher is not in front")
        self.set(flows.LOOKS[look])
        self.prepare(batch, state or batch.get("state", ""), False)
        at = self.where(batch, state or batch.get("state", ""))
        self.script(name, 1, at)
        for i, (flow, steps) in enumerate(flows.flows_of(name)):
            wrong = self.wrong(steps, at, self.place(batch))
            if wrong:
                return f"{flow}: {wrong}"
            if whole == "turn":
                phone.shell("settings put system accelerometer_rotation 0")
            self.play(name, 1, at, "time", None if whole else flow)
            picture = f"{shots}/{name}.{look}.{i:02d}.{flow}.png"
            said = phone.shell("dumpsys window | grep mCurrentFocus"
                               + ("" if flows.private(flow) or whole or batch.get("films") else f"; screencap -p {picture}"))
            if FRONT not in said:
                phone.shell(f"rm -f {picture}", check=False)
                raise Stop(f"the launcher is not in front after {flow}")
            if whole:
                break
        if name == "theme":
            self.set(flows.LOOKS[look], sure=True)
        # Its own are closed first, so what is left is the owner's.
        self.same_terminals(phone.termux(self.close_own() + "; sleep 0.3; launcherctl motion-log places"))
        return "as meant"

    def bring_shots(self):
        shots = f"{TEMP}/motion-shots"
        shutil.rmtree(self.out / "rehearsal", ignore_errors=True)
        self.phone.ad("adb", "pull", shots, str(self.out / "rehearsal"), timeout=600)
        self.phone.shell(f"rm -rf {shots}", check=False)

    def finish(self):
        """The phone as it was: its settings, no probe, no terminal of ours, each part by itself. Says what is not back."""
        left = []
        def part(what, do):
            try:
                left.extend(do() or [])
            except (Stop, Skip, subprocess.TimeoutExpired, OSError, ValueError) as why:
                left.append(f"{what}: {str(why)[-160:]}")
        self.phone.putting_back = True
        try:
            self.phone.take()
        except Stop:
            pass  # somebody else has the phone: the launcher's own shell may still be open to us
        # A script of a batch goes on by itself when the pass is stopped, and would change again what is put back here.
        part("a batch still under way", lambda: self.phone.termux(
            "[ -f $TMPDIR/motion-shell ] && kill $(cat $TMPDIR/motion-shell); rm -f $TMPDIR/motion-shell", check=False) and None)
        part("the phone's own settings", self.phone_back)
        part("the launcher's settings", self.settings_back)
        part("the pass's terminals", lambda: self.phone.termux(
            self.close_own() + "; launcherctl motion-log probe off >/dev/null", check=False) and None)
        self.phone.putting_back = False
        return left

    def settings_back(self):
        kept = self.out / "settings.tsv"
        if not kept.exists():
            return []
        self.set({}, sure=True)
        now = self.listed()
        left = [f"{k} is {now.get(k)}, it was {v}" for k, v in self.settings().items() if now.get(k) != v]
        for k in now.keys() - self.settings().keys():
            print(f"note: {k} = {now[k]} is written out now; before the pass it had no value of its own")
        if not left:
            # The next sitting notes them anew: the owner may have changed one by then.
            kept.replace(self.out / "settings-before.tsv")
        return left


def main():
    ask = argparse.ArgumentParser(description=__doc__, formatter_class=argparse.RawDescriptionHelpFormatter)
    ask.add_argument("device")
    ask.add_argument("out", type=pathlib.Path)
    ask.add_argument("--quick", action="store_true")
    ask.add_argument("--only", default="")
    ask.add_argument("--kind", default="time,film")
    ask.add_argument("--look", default="")
    ask.add_argument("--allow", default="")
    ask.add_argument("--restore", action="store_true")
    ask.add_argument("--rehearse", action="store_true")
    ask.add_argument("--check", action="store_true")
    o = ask.parse_args()
    o.out.mkdir(parents=True, exist_ok=True)
    for end in (signal.SIGTERM, signal.SIGHUP):
        signal.signal(end, lambda *_: sys.exit(1))
    allow = [a for a in o.allow.split(",") if a]
    looks = [x for x in o.look.split(",") if x]
    runs = [r for r in flows.plan(o.quick, allow, looks) if re.search(o.only, r[0]) and r[3] in o.kind.split(",")]
    if not runs and not o.restore and not o.check:
        sys.exit(f"nothing to play: no batch matches --only {o.only!r} with --kind {o.kind} and --look {o.look or 'as planned'}")
    phone = Phone(o.device)
    it = Pass(phone, o.out)
    if o.restore:
        left = it.finish()
        phone.give()
        print("\n".join(left) or "everything is back")
        sys.exit(1 if left else 0)
    try:
        phone.take()
        it.measure()
        if o.check:
            sys.exit(0 if it.check() else 1)
    except Stop as why:
        phone.give()
        sys.exit(f"the pass cannot run here: {why}")
    finally:
        if o.check:
            phone.give()
    stopped = ""
    began = time.time()
    try:
        if not it.phone.in_front():
            raise Stop("the launcher is not in front")
        it.home_key()
        it.settings()
        it.same_terminals(it.phone.termux("launcherctl motion-log places"))
        if not o.rehearse:
            it.scene()
        it.stay_awake()
        if o.rehearse:
            for name, state, look in dict.fromkeys((r[0], r[2], r[1]) for r in runs if o.look or r[1] == "own"):
                try:
                    print(f"{name} {look}: {it.rehearse(name, state, look)}", flush=True)
                except Skip as why:
                    print(f"{name} {look}: left out: {why}", flush=True)
            runs = []
        for n, (name, look, state, kind) in enumerate(runs, 1):
            try:
                said = it.run(name, look, state, kind)
            except Skip as why:
                said = f"left out: {why}"
                with open(o.out / "left-out.tsv", "a") as f:
                    f.write(f"{name}\t{look}\t{state}\t{kind}\t{why}\n")
            print(f"{n}/{len(runs)} {name} {look} {state or '-'} {kind}: {said}", flush=True)
            if n % 10 == 0:
                it.bring()
    except (Stop, subprocess.TimeoutExpired) as why:
        stopped = str(why)
    finally:
        left = it.finish()
        try:
            it.bring_shots() if o.rehearse else it.bring()
        except (Stop, subprocess.TimeoutExpired) as why:
            print(f"{'pictures' if o.rehearse else 'recordings'} are still on the phone, the next run fetches them: {why}", file=sys.stderr)
        phone.give()
        for what in left:
            print("NOT BACK:", what, file=sys.stderr)
        print(f"{(time.time() - began) / 60:.1f} minutes; " + (
            f"not everything is back: run.py {o.device} {o.out} --restore" if left else "everything is back as it was"))
    if stopped:
        sys.exit(f"stopped: {stopped}")


if __name__ == "__main__":
    main()
