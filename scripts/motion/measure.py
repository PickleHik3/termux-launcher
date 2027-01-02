#!/usr/bin/env python3
"""Reads the runs of run.py and says what each flow's motion did wrong. Writes OUTDIR/results.json.

    measure.py OUTDIR [--again]        (uv run --no-project --with perfetto --with numpy python measure.py OUTDIR)

From a "time" run: how long the first new frame took, the refreshes missed while something moved and when, whose fault
Android says each late frame was, the work of the main and the render thread, what the worst frame was busy with, and
frames still drawn once all is at rest. From a "film" run: every view and the wallpaper, frame by frame, tested for jumps,
each with what the film shows of it; and the film's own flashes, cuts and late changes, which also see what is drawn on a
canvas.

The rules are plain functions over lists of numbers, tested by scripts/test_motion_measure.py.
"""
import collections
import json
import pathlib
import re
import statistics
import struct
import subprocess
import sys
from concurrent.futures import ProcessPoolExecutor

import flows

MS = 1e6
STILL_MS = 120          # no new frame for this long, and nobody at work: the motion was over
HOP_PX = 24             # the smallest step that can count as a jump
LAND_PX = 8             # the smallest last step that can count as a snap into place
LATE_PX = 1.5           # a move after landing that can be seen


# --- rules over one value, frame by frame ------------------------------------------------------------------------------

def motions(times, values, still=STILL_MS):
    """[(first, last)] frames of each motion: the value changes, with no rest longer than `still` inside."""
    found = []
    for i in range(1, len(values)):
        if abs(values[i] - values[i - 1]) < .05:
            continue
        if found and times[i] - times[found[-1][1]] <= still:
            found[-1][1] = i
        else:
            found.append([i - 1, i])
    return [tuple(m) for m in found]


def jumps(times, values, period, finger=()):
    """What is wrong with one value's way through the frames: [(kind, frame, size, words)].

    Speed is compared and not the step, so a refresh that was missed while the thing moved evenly is no jump here: the
    "time" run counts it. `finger` holds the times at which a finger turned or let go, where speed may change at once.
    """
    found = []
    runs = motions(times, values)
    for n, (a, b) in enumerate(runs):
        steps = [(values[i] - values[i - 1]) for i in range(a + 1, b + 1)]
        gaps = [max(period * .5, min(times[i] - times[i - 1], STILL_MS)) for i in range(a + 1, b + 1)]
        # The first frame after a rest stands for one refresh, however long the rest was.
        gaps[0] = min(gaps[0], period)
        speed = [s / g for s, g in zip(steps, gaps)]
        travel = sum(abs(s) for s in steps)
        moving = [i for i, s in enumerate(steps) if abs(s) >= .05]
        if len(moving) == 1:
            if travel >= HOP_PX:
                found.append(("cut", a + 1, steps[moving[0]], "jumps to its new place in one frame"))
            elif travel >= LATE_PX and n and times[a + 1] - times[runs[n - 1][1]] < 700 \
                    and abs(values[runs[n - 1][1]] - values[runs[n - 1][0]]) > HOP_PX:
                found.append(("late", a + 1, steps[moving[0]], "moves again after it had landed"))
            continue
        for i in range(len(steps)):
            frame = a + 1 + i
            # A finger that turned or let go since the frame before last: the speed may change here.
            if any(times[max(0, frame - 2)] - period <= f <= times[frame] for f in finger):
                continue
            around = [abs(speed[j]) for j in (i - 2, i - 1, i + 1, i + 2) if 0 <= j < len(speed)]
            usual = statistics.median(around)
            sides = [speed[j] for j in (i - 1, i + 1) if 0 <= j < len(speed)]
            if len(sides) == 2 and sides[0] * sides[1] > 0 and speed[i] * sides[0] < 0 and abs(steps[i]) > 4:
                found.append(("back", frame, steps[i], "goes back for one frame"))
            elif i == 0:
                # A motion may start at full speed. It may not start with more than that.
                if abs(steps[0]) > HOP_PX and abs(speed[0]) > 2.2 * max(map(abs, speed[1:4])):
                    found.append(("start", frame, steps[0], "jumps as it starts"))
            elif i == len(steps) - 1:
                if abs(steps[i]) > LAND_PX and abs(speed[i]) > 3 * max(usual, .05):
                    found.append(("landing", frame, steps[i], "snaps into place at the end"))
            elif abs(steps[i]) > HOP_PX and abs(speed[i]) > 3 * max(usual, .05):
                found.append(("hop", frame, steps[i], "jumps on its way"))
        if n and times[a + 1] - times[runs[n - 1][1]] < 700 and travel < HOP_PX and travel >= LATE_PX \
                and abs(values[runs[n - 1][1]] - values[runs[n - 1][0]]) > HOP_PX:
            found.append(("late", a + 1, sum(steps), "moves again after it had landed"))
    return found


def blinks(times, shown):
    """Frames at which something that was to be seen was away for less than 120 ms, or came for less."""
    found = []
    for i in range(1, len(shown)):
        if shown[i] == shown[i - 1]:
            continue
        for j in range(i + 1, len(shown)):
            if times[j] - times[i] > 120:
                break
            if shown[j] == shown[i - 1]:
                found.append(("blink", i, times[j] - times[i],
                              "is gone for a moment" if shown[i - 1] else "shows for a moment"))
                break
    return found


def pops(times, alpha, period):
    """Opacity that changes at once in the middle of a fade."""
    found = []
    for a, b in motions(times, [v * 1000 for v in alpha]):
        steps = [alpha[i] - alpha[i - 1] for i in range(a + 1, b + 1)]
        if len(steps) > 2:
            i = max(range(len(steps)), key=lambda k: abs(steps[k]))
            rest = sorted(abs(s) for k, s in enumerate(steps) if k != i)
            gap = times[a + 1 + i] - times[a + i]
            if abs(steps[i]) > .35 and abs(steps[i]) > 3 * rest[-1] and (gap < 2.5 * period or i == 0):
                found.append(("pop", a + 1 + i, steps[i], "changes its opacity at once in the middle of a fade"))
    return found


def missed(presents, busy, period, began=None):
    """(refreshes missed while there was something to draw, {moment: n}, longest gap, when it began, refreshes that passed
    with nobody at work).

    `began` is when the launcher began each frame. Between two frames it may have had nothing to do: a finger that stands,
    a clock that ticks after the landing. Those refreshes are no fault of the drawing, so they are counted apart; an
    animation that asks for its frames too seldom shows up there.
    """
    when, worst, at, idle = collections.Counter(), 0, None, 0
    began = began or presents
    start = presents[0] if presents else 0
    for a, b, last, s in zip(presents, presents[1:], began, began[1:]):
        if b - a > STILL_MS and b - a - covered(busy, a, b) > .5 * (b - a):
            start = b
            continue
        n = max(0, round((b - a) / period) - 1)
        # Whole refreshes between the beginnings of the two frames in which the launcher did nothing at all.
        free = min(n, int((s - last - covered(busy, last, s)) / period + .1)) if n and began is not presents else 0
        idle, n, gap = idle + free, n - free, b - a - free * period
        if n:
            when["start" if a - start < 150 else "middle" if b < presents[-1] - 120 else "landing"] += n
        if gap > worst:
            worst, at = gap, b - gap
    return sum(when.values()), dict(when), worst, at, idle


def covered(spans, a, b):
    """How much of a..b lies in one of `spans`, which are sorted by their start."""
    total, upto = 0, a
    for x, y in spans:
        x, y = max(x, upto), min(y, b)
        if y > x:
            total, upto = total + y - x, y
    return total


# --- a trace -----------------------------------------------------------------------------------------------------------

class Trace:
    def __init__(self, path, package="com.termux"):
        from perfetto.trace_processor import TraceProcessor
        self.tp = TraceProcessor(trace=str(path))
        self.marks = [(r.ts / MS, r.name[8:]) for r in self.q("select ts, name from slice where name glob 'ad mark *' order by ts")]
        # The launcher by its main thread's name too: Android may hand over the processes' names late.
        # A thread's name holds the last 15 letters of a longer one.
        app = (f"(p.name glob '{package}*' or p.upid in (select upid from thread where is_main_thread "
               f"and (name glob '{package}*' or name = '{package[-15:]}')))")
        # When the screen showed a frame is in the row of the display's frame it went into. The app's own row ends when the app
        # was done with it, which moves about by milliseconds that nobody sees.
        self.presents = [(r.at / MS, r.j, r.began / MS) for r in self.q(
            "select d.ts + d.dur at, a.jank_type j, a.ts began from actual_frame_timeline_slice a "
            "join process p using (upid) join actual_frame_timeline_slice d on d.display_frame_token = a.display_frame_token "
            f"and d.surface_frame_token is null where {app} and a.dur > 0 and d.dur > 0 order by 1")]
        self.slices = [(r.id, r.parent_id, r.ts / MS, r.dur / MS, r.name, r.main) for r in self.q(
            "select s.id id, s.parent_id parent_id, s.ts ts, s.dur dur, s.name name, t.is_main_thread main from slice s "
            "join thread_track k on s.track_id = k.id join thread t using (utid) join process p using (upid) "
            f"where {app} and (t.is_main_thread or t.name = 'RenderThread') and s.dur > 0 order by s.ts")]
        # The main thread at work or waiting for a processor, also where no section names what it does.
        self.ran = [(r.ts / MS, (r.ts + r.dur) / MS) for r in self.q(
            "select s.ts ts, s.dur dur from thread_state s join thread t using (utid) join process p using (upid) "
            f"where {app} and t.is_main_thread and s.state in ('Running', 'R', 'R+') and s.dur > 0 order by s.ts")]
        kids = collections.Counter()
        for s in self.slices:
            if s[1] is not None:
                kids[s[1]] += s[3]
        self.own = {s[0]: s[3] - kids[s[0]] for s in self.slices}
        said = [r.value / MS for r in self.q("select c.value value from counter c join track k on c.track_id = k.id "
                                             "where k.name = 'VsyncPeriod' and c.value > 0")]
        ends = [e for e, _, _ in self.presents]
        gaps = [b - a for a, b in zip(ends, ends[1:]) if 5 < b - a < 22]
        # The screen's refresh as Android wrote it down, or else the commonest time between two frames.
        self.period = statistics.median(said or gaps or [1000 / 60])

    def q(self, text):
        return list(self.tp.query(text))

    def flows(self):
        for (a, name), (b, _) in zip(self.marks, self.marks[1:]):
            if not name.startswith("end#"):
                yield name.split("#")[0], int(name.split("#")[1]), a, b


def drawing_at_rest(flows_found, drawn):
    """{flow: frames drawn in its last 300 ms}, of those with more than a cursor or a clock makes: something may ask for ever.

    Drawn, not shown: a frame in which nothing changed never reaches the screen, and costs the same work.
    """
    out = {}
    for name, _, a, b in flows_found:
        n = sum(1 for x in drawn if max(a, b - 300) < x < b)
        if n > 12:
            out[name] = max(n, out.get(name, 0))
    return out


def time_of(t):
    """{flow: [numbers of each round]}"""
    out = collections.defaultdict(list)
    frames = [s for s in t.slices if s[5] and s[4].startswith("Choreographer#doFrame")]
    draws = [s for s in t.slices if not s[5] and s[4].startswith("DrawFrame")]
    for name, turn, a, b in t.flows():
        p = [x for x in t.presents if a <= x[0] < b]
        # Several windows may be drawn into one frame of the screen: it began with the first of them.
        first = {}
        for x in p:
            first[round(x[0], 2)] = min(x[2], first.get(round(x[0], 2), x[2]))
        ends = sorted(first)
        busy = sorted([(s[2], s[2] + s[3]) for s in frames + draws if a - 200 <= s[2] < b]
                      + [r for r in t.ran if a - 200 <= r[0] < b])
        n, when, worst, at, idle = missed(ends, busy, t.period, [first[e] for e in ends])
        why = []
        if at is not None and worst > 1.5 * t.period:
            own = collections.Counter()
            for s in t.slices:
                if s[2] < at + worst and s[2] + s[3] > at - t.period:
                    own[("" if s[5] else "render: ") + re.sub(r"\d[\d./x]*", "#", s[4])[:60]] += t.own[s[0]]
            why = [[k, round(v, 1)] for k, v in own.most_common(4) if v > 1]
        main = sorted(s[3] for s in frames if a <= s[2] < b)
        draw = sorted(s[3] for s in draws if a <= s[2] < b)
        at95 = lambda v: round(v[int(.95 * (len(v) - 1))], 1) if v else 0
        out[name].append(dict(
            round=turn, frames=len(ends), first=round(ends[0] - a, 1) if ends else None, missed=n, when=when, idle=idle,
            worst=round(worst, 1), why=why, app=sum("App Deadline" in x[1] for x in p),
            system=sum("SurfaceFlinger" in x[1] or "Display" in x[1] for x in p), main=at95(main), render=at95(draw),
            rest=sum(1 for e in ends if e > b - 300)))
    return out


def places_of(t):
    """[(time the frame was meant for, {view^parent: {axis: value}})]: what the probe wrote, each frame whole.

    A frame that several windows were drawn in is one frame. The probe's clock stands still while the phone sleeps and
    the trace's does not, so it is moved onto the trace's by what lies between them.
    """
    rows = t.q("select c.ts ts, k.name name, c.value value from counter c join track k on c.track_id = k.id "
               "where k.name glob 'M:*' order by c.ts")
    probes = [(r.ts / MS, (r.ts + r.dur) / MS) for r in t.q("select ts, dur from slice where name = 'MotionProbe' order by ts")]
    frames, now, clock, i = [], {}, None, 0
    for begin, end in probes:
        while i < len(rows) and rows[i].ts / MS <= end:
            if rows[i].name == "M:clock":
                clock = rows[i].value / 1000
            else:
                view, axis = rows[i].name[2:].rsplit(":", 1)
                now[view] = dict(now.get(view, {}), **{axis: rows[i].value})
            i += 1
        if frames and clock is not None and frames[-1][1] == clock:
            frames[-1] = (frames[-1][0], clock, dict(now))
        else:
            frames.append((begin, clock, dict(now)))
    between = [b - c for b, c, _ in frames if c is not None]
    if not between:
        return [(b, views) for b, _, views in frames]
    ahead = statistics.median(between)
    return [(c + ahead if c is not None else b, views) for b, c, views in frames]


def place_of(t, steps, width=1080, height=2400):
    """{flow: [(kind, view, size in px, ms after the flow began, words, views that did it too)]}"""
    out = collections.defaultdict(list)
    frames = places_of(t)
    for name, turn, a, b in t.flows():
        here = [f for f in frames if a - 40 <= f[0] < b]
        if len(here) < 3:
            continue
        times = [f[0] for f in here]
        found = []
        views = {v for f in here for v in f[1]}
        finger = fingers(steps.get(name, []), a)
        for view in views:
            states = [f[1].get(view, {}) for f in here]
            shown = [s.get("v", 1) if s else 0 for s in states]
            there = lambda i: seen(states[i], states[i - 1], width, height)
            found += [(k, view, "", times[i], s, w) for k, i, s, w in blinks(times, shown) if there(i)]
            alpha = [s.get("a", 1000) / 1000 for s in states]
            found += [(k, view, "", times[i], s, w) for k, i, s, w in pops(times, alpha, t.period) if shown[i] and there(i)]
            for axis in "xywh":
                values = [s.get(axis) for s in states]
                for lo, hi in stretches(values, shown):
                    part = [v / 10 for v in values[lo:hi]]
                    for kind, i, size, words in jumps(times[lo:hi], part, t.period, finger):
                        if axis in "wh" and kind in ("cut", "late"):
                            kind, words = "resize", "gets its new size in one frame"
                        if there(lo + i):
                            found.append((kind, view, axis, times[lo + i], size, words))
        for kind, view, axis, at, size, words, others in together(found):
            spot = next((f[1][view] for f in here if f[0] == at), {})
            box = [spot.get(k, 0) / 10 for k in "xywh"]
            out[name].append(dict(round=turn, source="place", kind=kind, axis=axis, at=round(at - a), size=round(size, 1),
                                  view=view.split("^")[0].split("@")[0] or "a view with no name", words=words, others=others,
                                  box=[box[0], box[1], box[0] + box[2], box[1] + box[3]]))
    return out


def stretches(values, shown):
    """The parts of a view's life in which it was there and to be seen."""
    found, lo = [], None
    for i in range(len(values) + 1):
        there = i < len(values) and values[i] is not None and shown[i]
        if there and lo is None:
            lo = i
        elif not there and lo is not None:
            if i - lo > 2:
                found.append((lo, i))
            lo = None
    return found


def seen(now, before, width, height):
    """Whether any of the view was on the screen in this frame or the one before. One with no height holds no picture."""
    for s in (now, before):
        x, y = s.get("x", 0) / 10, s.get("y", 0) / 10
        w, h = s.get("w", 1e5) / 10, s.get("h", 1e5) / 10
        if w > 8 and h > 8 and x < width and y < height and x + w > 0 and y + h > 0 and s.get("a", 1000) > 20:
            return True
    return False


def together(found):
    """Views that do the same thing in the same frame are one finding, told for the one that holds the others."""
    groups = collections.defaultdict(list)
    for f in found:
        groups[f[0], round(f[3])].append(f)
    out = []
    for group in groups.values():
        inside = {g[1].split("^")[0] for g in group}
        tops = [g for g in group if g[1].split("^")[-1] not in inside]
        # Of those that stand in nothing else of the group, the one that went furthest, and one with a name before one without.
        top = max(tops or group, key=lambda g: (not g[1].startswith("@"), abs(g[4])))
        out.append((*top, len({g[1] for g in group}) - 1))
    return sorted(out, key=lambda f: f[3])


def fingers(flow, began):
    """When the played finger went down, turned or let go. The player keeps to the steps' times from its mark on."""
    at, found = began, []
    for step in flow:
        word, *rest = step.split()
        if word in ("tap", "down", "up"):
            found.append(at)
        elif word in ("swipe", "hold", "move"):
            took = int(next(x for x in reversed(rest) if x.isdigit()))
            found += [at, at + took]
            at += took
        elif word == "wait":
            at += int(rest[0])
    return found


# --- a film ------------------------------------------------------------------------------------------------------------

def film_times(path):
    """The time of each frame on the trace's clock, from the block that Android's recorder leaves in the file."""
    data = pathlib.Path(path).read_bytes()
    at = data.find(b"#VV1NSC0PET1ME2#")
    if at < 0:
        return []
    _, _, n = struct.unpack("<IqI", data[at + 16:at + 32])
    return [x / MS for x in struct.unpack(f"<{n}Q", data[at + 32:at + 32 + 8 * n])]


def film_frames(path, wide=180):
    import numpy
    size = subprocess.run(["ffprobe", "-v", "error", "-select_streams", "v", "-show_entries", "stream=width,height", "-of",
                           "csv=p=0", str(path)], capture_output=True, text=True).stdout.strip().split(",")
    high = round(int(size[1]) * wide / int(size[0]) / 2) * 2
    raw = subprocess.run(["ffmpeg", "-v", "error", "-i", str(path), "-vf", f"scale={wide}:{high}", "-fps_mode", "passthrough",
                          "-pix_fmt", "gray", "-f", "rawvideo", "-"], capture_output=True).stdout
    return numpy.frombuffer(raw, numpy.uint8).reshape(-1, high, wide)


def film_faults(times, pictures, rows=12, columns=6):
    """What the picture did in one flow: [(kind, frame, size, words, where)]. Brightness runs from 0 to 255."""
    import numpy
    if len(times) < 3:
        return []
    n, h, w = pictures.shape
    p = pictures[:, :h // rows * rows, :w // columns * columns].astype(numpy.float32)
    blocks = p.reshape(n, rows, h // rows, columns, w // columns).mean(axis=(2, 4))
    change = numpy.abs(numpy.diff(p, axis=0)).mean(axis=(1, 2))
    found = []
    where = lambda r, c: f"{'top' if r < rows / 3 else 'middle' if r < 2 * rows / 3 else 'bottom'} {'left' if c < columns / 2 else 'right'}"
    # A flash: a part of the picture goes brighter or darker for one or two frames and comes back, and so does the picture as
    # a whole. Where that goes on moving, something bright only went past.
    for i in range(1, n - 1):
        for far in (1, 2):
            if i + far >= n or times[i + far] - times[i - 1] > 90:
                continue
            away = blocks[i] - (blocks[i - 1] + blocks[i + far]) / 2
            back = numpy.abs(blocks[i + far] - blocks[i - 1])
            hit = (numpy.abs(away) > 14) & (back < .25 * numpy.abs(away))
            went = numpy.abs(p[i] - p[i - 1]).mean()
            if hit.sum() >= 2 and numpy.abs(p[i + far] - p[i - 1]).mean() < .35 * went:
                r, c = divmod(int(numpy.argmax(numpy.abs(away) * hit)), columns)
                found.append(("flash", i, float(away[r, c]), "goes {} for {} ms and comes back".format(
                    "bright" if away[r, c] > 0 else "dark", round(times[i + far] - times[i])), where(r, c)))
                break
    # A cut: the picture changes at once, with no movement around it.
    for i in range(len(change)):
        near = [change[j] for j in (i - 2, i - 1, i + 1, i + 2) if 0 <= j < len(change)
                and abs(times[j + 1] - times[i + 1]) < STILL_MS]
        if change[i] > 8 and change[i] > 6 * max(near, default=0):
            found.append(("cut", i + 1, float(change[i]), "the picture changes at once", "the screen"))
    # A late change: after the picture came to rest, more of it changes.
    moving = [i for i in range(len(change)) if change[i] > .6]
    for x, y in zip(moving, moving[1:]):
        rest = times[y + 1] - times[x + 1]
        if STILL_MS < rest < 700 and sum(change[max(0, x - 8):x + 1]) > 8 and change[y] > .6:
            size = numpy.abs(blocks[y + 1] - blocks[y])
            r, c = divmod(int(size.argmax()), columns)
            if size[r, c] > 3 and not any(f[0] == "flash" and abs(f[1] - y) <= 2 for f in found):
                found.append(("late", y + 1, float(size[r, c]), f"changes again {round(rest)} ms after it had come to rest", where(r, c)))
    return found


def shows(times, pictures, at, box, scale):
    """(how much more the picture changed there and then than in the frames around it, which frame it was).

    A frame is in the film a few refreshes after it was drawn, so the greatest change of the next 70 ms is taken. A view
    can change its place while what it draws stays where it was: then this is about 1, and nobody saw a thing.
    """
    import numpy
    x0, y0, x1, y1 = (int(v * scale) for v in box)
    h, w = pictures.shape[1:]
    x0, y0, x1, y1 = max(0, x0), max(0, y0), min(w, x1 + 1), min(h, y1 + 1)
    if x1 - x0 < 2 or y1 - y0 < 2:
        return 0.0, None
    change = lambda i: float(numpy.abs(pictures[i, y0:y1, x0:x1].astype(numpy.int16) - pictures[i - 1, y0:y1, x0:x1]).mean())
    here = [(change(i), i) for i in range(1, len(times)) if at <= times[i] <= at + 70]
    if not here:
        return 0.0, None
    most, frame = max(here)
    around = [change(i) for i in range(1, len(times)) if abs(times[i] - times[frame]) < 130 and i != frame]
    return most / max(1.0, statistics.median(around) if around else 1.0), frame


def film_of(t, path, out, places=None, width=1080):
    """{flow: [fault]}: the film's own, and the probe's with what the film shows of them. Each has three frames of the film
    beside each other in OUTDIR."""
    times, pictures = film_times(path), film_frames(path)
    n = min(len(times), len(pictures))
    found, wanted = collections.defaultdict(list), []
    began = {(name, turn): a for name, turn, a, _ in t.flows()}
    for name, faults in (places or {}).items():
        for f in faults:
            how, frame = shows(times[:n], pictures[:n], began[name, f["round"]] + f["at"], f.pop("box"), pictures.shape[2] / width)
            f.update(shown=round(how, 1), frame=frame)
            found[name].append(f)
            if frame and f["kind"] != "resize":
                wanted.append(f)
    for name, turn, a, b in t.flows():
        here = [i for i in range(n) if a <= times[i] < b]
        if not here:
            continue
        lo = max(0, here[0] - 1)
        for kind, i, size, words, where in film_faults(times[lo:here[-1] + 1], pictures[lo:here[-1] + 1]):
            f = dict(round=turn, source="film", kind=kind, view=where, axis="", at=round(times[lo + i] - a), size=round(size, 1), words=words,
                     others=0, frame=lo + i)
            found[name].append(f)
            wanted.append(f)
    for f in sorted(wanted, key=lambda f: f.get("shown", 9), reverse=True)[:60]:
        strip = out / f"frame-{f['frame']}.jpg"
        first = max(0, f["frame"] - 1)
        subprocess.run(["ffmpeg", "-v", "error", "-y", "-i", str(path), "-vf",
                        f"select='between(n,{first},{first + 2})',scale=300:-2,tile=3x1", "-frames:v", "1", str(strip)])
        f["strip"] = str(strip.relative_to(out.parent)) if strip.exists() else ""
    return found


# --- all of it --------------------------------------------------------------------------------------------------------

def one(target):
    target = pathlib.Path(target)
    about = dict(line.split(" ", 1) for line in (target / "about.txt").read_text().splitlines() if " " in line.strip())
    t = Trace(target / "trace.pftrace", about.get("package", "com.termux").strip())
    width, height = map(int, about.get("size", "1080 2400").split())
    kind = about["kind"]
    out = dict(batch=about["batch"], look=about["look"], state=about.get("state", "").strip(), kind=kind,
               period=round(t.period, 2), about=(target / "about.txt").read_text())
    if kind == "time":
        out["flows"] = time_of(t)
    else:
        out["flows"] = film_of(t, target / "film.mp4", target,
                                place_of(t, dict(flows.flows_of(about["batch"])), width, height), width)
    # A flow in which the launcher drew next to nothing did not happen: a tap that missed, a page that is not there.
    drew = collections.Counter()
    for name, _, a, b in t.flows():
        drew[name] += sum(1 for x in t.presents if a <= x[0] < b)
    out["still"] = [n for n, steps in flows.flows_of(about["batch"]) if drew[n] < 4
                    and not (kind == "film" and flows.private(n))]
    out["drawing"] = drawing_at_rest(
        t.flows(), [s[2] for s in t.slices if not s[5] and s[4].startswith("DrawFrame")])
    t.tp.close()
    (target / "result.json").write_text(json.dumps(out))
    return out


def main():
    root = pathlib.Path(sys.argv[1])
    todo = sorted(p.parent for p in root.glob("*/done"))
    fresh = [p for p in todo if "--again" in sys.argv or not (p / "result.json").exists()]
    with ProcessPoolExecutor(6) as pool:
        for path, job in [(p, pool.submit(one, p)) for p in fresh]:
            try:
                job.result()
            except Exception as why:
                print(f"{path.name} could not be read: {why!r}"[:400], file=sys.stderr)
    done = [json.loads((p / "result.json").read_text()) for p in todo if (p / "result.json").exists()]
    (root / "results.json").write_text(json.dumps(done))
    print(f"{len(done)} of {len(todo)} runs read into {root / 'results.json'}")


if __name__ == "__main__":
    main()
