#!/usr/bin/env python3
"""The crossing matrix's report: reads every crossing pong-crossings.sh filled and writes report.html
and summary.json into OUTDIR.

    report.py OUTDIR

Per crossing, from the recording (every real frame; screenrecord writes a frame only when the
screen changes):
  - motion runs: frames that change, gaps under 120 ms merged;
  - stalls: a gap of more than 2.5 frame intervals inside a run (a frame the phone missed);
  - jumps: one frame inside a run moving far more than the frames around it;
  - settles: change in a band after a run has ended (glass easing in late, a layout pass);
  - flashes: a band suddenly much darker (or brighter) than the frames either side, a black flash.
From the device: missed frames and the longest frame (gfxinfo framestats), CPU per thread during the
crossing and in the two seconds after it (at rest), memory and graphics memory before and after.
From the motion log: the glass lines per surface (route, frame, glide, fade) and the cache's re-cuts.
"""
import glob
import html
import json
import os
import re
import shutil
import statistics
import subprocess
import sys

from PIL import Image, ImageChops, ImageDraw

BANDS = [("status", 0.0, 0.06), ("top", 0.06, 0.40), ("middle", 0.40, 0.70),
         ("dock", 0.70, 0.95), ("nav", 0.95, 1.0)]
WIDTH = 270
FRAME_MS = 1000.0 / 90.0
MOVING = 1.0          # whole-frame mean change that counts as motion
SETTLE = 0.8          # band change after a run that counts as a settle
FLASH_DROP = 0.55     # a band this fraction of both neighbours' luma, and...
FLASH_MIN = 18        # ...at least this many levels darker


def run(cmd):
    return subprocess.run(cmd, check=False, capture_output=True, text=True).stdout


def frames_of(d):
    fdir = os.path.join(d, "frames")
    clip = os.path.join(d, "clip.mp4")
    if not os.path.exists(clip):
        return [], []
    if not os.path.isdir(fdir) or not os.listdir(fdir):
        os.makedirs(fdir, exist_ok=True)
        run(["ffmpeg", "-v", "quiet", "-i", clip, "-vf", f"scale={WIDTH}:-2", "-fps_mode",
             "passthrough", os.path.join(fdir, "f_%04d.png")])
    pts = [float(x.strip().strip(",")) for x in run(
        ["ffprobe", "-v", "error", "-select_streams", "v", "-show_entries", "frame=pts_time",
         "-of", "csv=p=0", clip]).split() if x.strip().strip(",")]
    files = sorted(glob.glob(os.path.join(fdir, "f_*.png")))
    n = min(len(files), len(pts))
    return files[:n], pts[:n]


def scan(files):
    """Per frame: luma image; per band its mean luma and the mean change from the frame before."""
    lumas, bands, diffs, whole = [], [], [], []
    prev = None
    for f in files:
        im = Image.open(f).convert("L")
        w, h = im.size
        boxes = [(0, int(a * h), w, max(int(a * h) + 1, int(b * h))) for _, a, b in BANDS]
        bands.append([mean(im.crop(b)) for b in boxes])
        if prev is None:
            diffs.append([0.0] * len(BANDS))
            whole.append(0.0)
        else:
            d = ImageChops.difference(im, prev)
            diffs.append([mean(d.crop(b)) for b in boxes])
            whole.append(mean(d))
        lumas.append(mean(im))
        prev = im
    return lumas, bands, diffs, whole


def mean(im):
    h = im.histogram()
    n = sum(h)
    return sum(k * c for k, c in enumerate(h)) / n if n else 0.0


def runs_of(pts, whole):
    runs = []
    for i, d in enumerate(whole):
        if d < MOVING:
            continue
        if runs and pts[i] - pts[runs[-1][1]] < 0.12:
            runs[-1][1] = i
        else:
            runs.append([i, i])
    runs = [r for r in runs if r[1] > r[0]]
    # A run's tail: the frames that keep changing a little, with no pause, as a spring comes to rest.
    for r in runs:
        while (r[1] + 1 < len(pts) and pts[r[1] + 1] - pts[r[1]] < 0.05
               and whole[r[1] + 1] > 0.1):
            r[1] += 1
    return runs


def analyse(pts, bands, diffs, whole):
    found = []
    runs = runs_of(pts, whole)
    for a, b in runs:
        moves = [whole[i] for i in range(a, b + 1) if whole[i] >= MOVING]
        typical = statistics.median(moves) if moves else 0
        for i in range(a + 1, b + 1):
            gap = (pts[i] - pts[i - 1]) * 1000
            if gap > 2.5 * FRAME_MS:
                found.append({"kind": "stall", "frame": i, "t": pts[i],
                              "detail": f"{gap:.0f} ms without a new frame mid-motion"})
            if whole[i] > max(8.0, 3.0 * typical) and i not in (a, b):
                found.append({"kind": "jump", "frame": i, "t": pts[i],
                              "detail": f"moved {whole[i]:.1f} against a typical {typical:.1f}"})
    inside = set()
    for a, b in runs:
        inside.update(range(a, b + 1))
    for i in range(1, len(pts)):
        if i in inside or whole[i] < 10.0:
            continue
        found.append({"kind": "cut", "frame": i, "t": pts[i],
                      "detail": f"the screen changed in one frame ({whole[i]:.1f}) with no motion "
                                f"around it"})
    ends = [b for _, b in runs]
    starts = [a for a, _ in runs] + [len(pts)]
    for k, b in enumerate(ends):
        nxt = starts[k + 1]
        late = [i for i in range(b + 1, nxt) if pts[i] - pts[b] <= 1.5
                and max(diffs[i]) > SETTLE]
        # One faint frame is the encoder refining the picture, not the screen moving.
        if len(late) == 1 and max(diffs[late[0]]) < 2.0:
            late = []
        if late:
            first, last = late[0], late[-1]
            band = BANDS[max(range(len(BANDS)), key=lambda j: max(diffs[i][j] for i in late))][0]
            size = max(max(diffs[i]) for i in late)
            found.append({"kind": "settle", "frame": first, "t": pts[first],
                          "detail": f"{len(late)} frames change {1000*(pts[first]-pts[b]):.0f}-"
                                    f"{1000*(pts[last]-pts[b]):.0f} ms after the motion, most in "
                                    f"the {band} band (up to {size:.1f})"})
    for i in range(1, len(pts) - 1):
        for j, (name, _, _) in enumerate(BANDS):
            here, before, after = bands[i][j], bands[i - 1][j], bands[i + 1][j]
            low = min(before, after)
            if here < FLASH_DROP * low and low - here >= FLASH_MIN:
                found.append({"kind": "flash", "frame": i, "t": pts[i],
                              "detail": f"{name} band dark for one frame: {here:.0f} between "
                                        f"{before:.0f} and {after:.0f}"})
            high = max(before, after)
            if here > high / FLASH_DROP and here - high >= FLASH_MIN * 1.5:
                found.append({"kind": "flash", "frame": i, "t": pts[i],
                              "detail": f"{name} band bright for one frame: {here:.0f} between "
                                        f"{before:.0f} and {after:.0f}"})
    motion_ms = sum(1000 * (pts[b] - pts[a]) for a, b in runs)
    return found, runs, motion_ms


def device(d):
    path = os.path.join(d, "device.txt")
    if not os.path.exists(path):
        return {}
    text = open(path, errors="replace").read()
    parts = {}
    for chunk in re.split(r"^==", text, flags=re.M):
        head, _, body = chunk.partition("\n")
        parts[head.split()[0] if head.split() else ""] = (head, body)
    out = {}
    times = {}
    for key in ("T0", "T1", "T2"):
        if key in parts:
            try:
                times[key] = float(parts[key][0].split()[1])
            except (IndexError, ValueError):
                pass
    cpu = {k: threads(parts.get(k, ("", ""))[1]) for k in ("CPU0", "CPU1", "CPU2")}
    if "T0" in times and "T1" in times:
        out["during_ms"] = round(1000 * (times["T1"] - times["T0"]))
        out["cpu_during"] = cpu_delta(cpu["CPU0"], cpu["CPU1"])
    if "T1" in times and "T2" in times:
        span = times["T2"] - times["T1"]
        rest = cpu_delta(cpu["CPU1"], cpu["CPU2"])
        out["rest_cpu_pct"] = round(100 * sum(rest.values()) / 1000 / span, 1) if span > 0 else None
        out["rest_top"] = top(rest, 4)
    if "cpu_during" in out:
        out["cpu_ms"] = sum(out["cpu_during"].values())
        out["cpu_top"] = top(out["cpu_during"], 6)
        del out["cpu_during"]
    out["mem_before"] = memory(parts.get("MEM0", ("", ""))[1])
    out["mem_after"] = memory(parts.get("MEM1", ("", ""))[1])
    out.update(gfx(parts.get("GFX", ("", ""))[1]))
    return out


def threads(body):
    out = {}
    for line in body.splitlines():
        m = re.match(r"(\d+) \((.*)\) \S+ (.*)", line)
        if not m:
            continue
        rest = m.group(3).split()
        try:
            ticks = int(rest[10]) + int(rest[11])
        except (IndexError, ValueError):
            continue
        out[m.group(1)] = (m.group(2), ticks)
    return out


def cpu_delta(a, b):
    """Milliseconds of CPU per thread name between two snapshots (USER_HZ 100)."""
    out = {}
    for tid, (name, ticks) in b.items():
        if tid not in a:
            continue
        delta = (ticks - a[tid][1]) * 10
        if delta > 0:
            out[name] = out.get(name, 0) + delta
    return out


def top(table, n):
    return [[k, v] for k, v in sorted(table.items(), key=lambda kv: -kv[1])[:n]]


def memory(body):
    out = {}
    for line in body.splitlines():
        s = line.strip()
        m = re.match(r"(Native Heap|Java Heap|Graphics|GL mtrack|EGL mtrack)[: ]+(\d+)", s)
        if m and m.group(1) not in out:
            out[m.group(1)] = int(m.group(2))
        m = re.match(r"TOTAL PSS:\s+(\d+)", s)
        if m:
            out["TOTAL PSS"] = int(m.group(1))
        m = re.match(r"Views:\s+(\d+)", s)
        if m:
            out["Views"] = int(m.group(1))
    return out


def gfx(body):
    out = {}
    m = re.search(r"Total frames rendered: (\d+)", body)
    if m:
        out["frames"] = int(m.group(1))
    m = re.search(r"Janky frames: (\d+)", body)
    if m:
        out["janky"] = int(m.group(1))
    for p in ("90th", "99th"):
        m = re.search(p + r" percentile: (\d+)ms", body)
        if m:
            out[p] = int(m.group(1))
    lines = body.splitlines()
    worst = 0.0
    long_frames = 0
    for k, line in enumerate(lines):
        if not line.startswith("Flags,"):
            continue
        head = line.rstrip(",").split(",")
        try:
            iv, done, flags = head.index("IntendedVsync"), head.index("FrameCompleted"), 0
        except ValueError:
            continue
        for row in lines[k + 1:]:
            if not row or row.startswith("---"):
                break
            cols = row.rstrip(",").split(",")
            try:
                if int(cols[flags]) != 0:
                    continue
                ms = (int(cols[done]) - int(cols[iv])) / 1e6
            except (IndexError, ValueError):
                continue
            if 0 < ms < 5000:
                worst = max(worst, ms)
                if ms > 2 * FRAME_MS + 4:
                    long_frames += 1
    if worst:
        out["worst_frame_ms"] = round(worst, 1)
        out["long_frames"] = long_frames
    return out


def glass(d):
    path = os.path.join(d, "motion.log")
    lines = open(path, errors="replace").read().splitlines() if os.path.exists(path) else []
    surfaces, routes, cache = {}, {}, {}
    timeline = []
    invariants = 0
    for line in lines:
        if "INVARIANT" in line:
            invariants += 1
        m = re.search(r" glass s=(\S+) r=(\S+)", line)
        if m:
            surfaces[m.group(1)] = surfaces.get(m.group(1), 0) + 1
            routes[m.group(2)] = routes.get(m.group(2), 0) + 1
            if " fade" in line:
                routes["fades"] = routes.get("fades", 0) + 1
            timeline.append(line)
            continue
        m = re.search(r" glass-cache (\S+)", line)
        if m:
            cache[m.group(1)] = cache.get(m.group(1), 0) + 1
            timeline.append(line)
    return {"lines": len(lines), "surfaces": surfaces, "routes": routes, "cache": cache,
            "invariants": invariants, "timeline": timeline[:80]}


def strip(d, files, i, name):
    picks = [k for k in (i - 1, i, i + 1) if 0 <= k < len(files)]
    ims = [Image.open(files[k]).convert("RGB") for k in picks]
    w, h = ims[0].size
    out = Image.new("RGB", (w * len(ims), h), "white")
    for k, im in enumerate(ims):
        ImageDraw.Draw(im).rectangle((0, 0, w - 1, h - 1), outline="red" if picks[k] == i else "gray")
        out.paste(im, (k * w, 0))
    target = os.path.join(d, name)
    out.save(target)
    return target


def severity(f):
    return {"flash": 0, "cut": 1, "jump": 2, "settle": 3, "stall": 4}[f["kind"]]


def main():
    out = sys.argv[1]
    tag = open(os.path.join(out, "tag.txt")).read().strip() if os.path.exists(
        os.path.join(out, "tag.txt")) else os.path.basename(out)
    build = open(os.path.join(out, "build.txt")).read().strip() if os.path.exists(
        os.path.join(out, "build.txt")) else ""
    order = [l.split("\t")[0] for l in open(os.path.join(out, "plan.tsv")).read().splitlines()
             if l.strip()] if os.path.exists(os.path.join(out, "plan.tsv")) else sorted(
        os.path.basename(p) for p in glob.glob(os.path.join(out, "*")) if os.path.isdir(p))
    results = []
    for name in order:
        d = os.path.join(out, name)
        if not os.path.isdir(d):
            continue
        files, pts = frames_of(d)
        found, runs, motion_ms = ([], [], 0)
        if len(files) > 2:
            lumas, bands, diffs, whole = scan(files)
            found, runs, motion_ms = analyse(pts, bands, diffs, whole)
        found.sort(key=lambda f: (severity(f), f["t"]))
        for k, f in enumerate(found[:6]):
            f["strip"] = os.path.relpath(strip(d, files, f["frame"], f"strip-{k}.png"), out)
        results.append({"name": name, "frames": len(files), "motion_ms": round(motion_ms),
                        "runs": len(runs), "findings": found, "device": device(d), "glass": glass(d)})
    json.dump({"tag": tag, "build": build, "crossings": results},
              open(os.path.join(out, "summary.json"), "w"), indent=1)
    write_html(out, tag, build, results)
    print(f"report: {os.path.join(out, 'report.html')}")
    for r in results:
        kinds = {}
        for f in r["findings"]:
            kinds[f["kind"]] = kinds.get(f["kind"], 0) + 1
        dev = r["device"]
        print(f"{r['name']:44s} motion {r['motion_ms']:5d} ms  "
              + " ".join(f"{k}={v}" for k, v in sorted(kinds.items()))
              + f"  janky={dev.get('janky', '?')} worst={dev.get('worst_frame_ms', '?')}ms"
              + f" cpu={dev.get('cpu_ms', '?')}ms rest={dev.get('rest_cpu_pct', '?')}%")


def delta(dev, key):
    a, b = dev.get("mem_before", {}).get(key), dev.get("mem_after", {}).get(key)
    return None if a is None or b is None else round((b - a) / 1024, 1)


def write_html(out, tag, build, results):
    e = html.escape
    rows, sections = [], []
    for r in results:
        dev, g = r["device"], r["glass"]
        kinds = {}
        for f in r["findings"]:
            kinds[f["kind"]] = kinds.get(f["kind"], 0) + 1
        bad = bool(kinds.get("flash") or kinds.get("jump") or kinds.get("settle") or kinds.get("cut"))
        cells = [
            f"<a href='#{e(r['name'])}'>{e(r['name'])}</a>", str(r["motion_ms"]),
            str(kinds.get("flash", 0)), str(kinds.get("cut", 0)), str(kinds.get("jump", 0)),
            str(kinds.get("settle", 0)),
            str(kinds.get("stall", 0)), str(dev.get("janky", "")), str(dev.get("worst_frame_ms", "")),
            str(dev.get("cpu_ms", "")), e(", ".join(f"{n} {v}" for n, v in dev.get("cpu_top", [])[:2])),
            str(dev.get("rest_cpu_pct", "")), str(delta(dev, "TOTAL PSS")), str(delta(dev, "Graphics")),
            e(", ".join(f"{k} {v}" for k, v in sorted(g["routes"].items()))),
            e(", ".join(f"{k} {v}" for k, v in sorted(g["cache"].items()))), str(g["invariants"]),
        ]
        rows.append(f"<tr class='{'bad' if bad else ''}'>" + "".join(f"<td>{c}</td>" for c in cells) + "</tr>")
        items = "".join(
            f"<li><b>{e(f['kind'])}</b> at {f['t']:.2f} s: {e(f['detail'])}"
            + (f"<br><img src='{e(f['strip'])}'>" if f.get("strip") else "") + "</li>"
            for f in r["findings"][:12])
        sections.append(
            f"<h3 id='{e(r['name'])}'>{e(r['name'])}</h3>"
            f"<p>{r['frames']} frames, {r['runs']} motion runs, {r['motion_ms']} ms moving. "
            f"CPU during {dev.get('cpu_ms', '?')} ms over {dev.get('during_ms', '?')} ms: "
            f"{e(', '.join(f'{n} {v} ms' for n, v in dev.get('cpu_top', [])))}. "
            f"At rest {dev.get('rest_cpu_pct', '?')} %: "
            f"{e(', '.join(f'{n} {v} ms' for n, v in dev.get('rest_top', [])))}. "
            f"Memory before {e(json.dumps(dev.get('mem_before', {})))}, after "
            f"{e(json.dumps(dev.get('mem_after', {})))} (KB).</p>"
            f"<ul>{items or '<li>nothing found</li>'}</ul>"
            f"<details><summary>glass log ({len(g['timeline'])} lines; surfaces "
            f"{e(', '.join(f'{k} {v}' for k, v in g['surfaces'].items()))})</summary>"
            f"<pre>{e(chr(10).join(g['timeline']))}</pre></details>")
    head = ["crossing", "moving ms", "flashes", "cuts", "jumps", "settles", "stalls", "janky", "worst ms",
            "CPU ms", "top threads", "rest CPU %", "ΔPSS MB", "ΔGraphics MB", "glass routes",
            "glass cache", "invariants"]
    page = f"""<!DOCTYPE html><html><head><meta charset='utf-8'><title>Crossings: {e(tag)}</title>
<style>body{{font:14px system-ui;margin:24px;max-width:1400px}}table{{border-collapse:collapse;font-size:12px}}
td,th{{border:1px solid #ccc;padding:3px 6px;text-align:right}}td:first-child,th:first-child{{text-align:left}}
tr.bad{{background:#fde8e8}}img{{max-width:100%;margin:4px 0}}pre{{font-size:11px;white-space:pre-wrap}}</style>
</head><body><h1>Crossings: {e(tag)}</h1><p>{e(build)}. Flashes, jumps and settles are what a person
sees; stalls are frames the phone missed mid-motion. Glass routes count the glass lines per route.</p>
<table><tr>{''.join(f'<th>{h}</th>' for h in head)}</tr>{''.join(rows)}</table>
{''.join(sections)}</body></html>"""
    open(os.path.join(out, "report.html"), "w").write(page)


if __name__ == "__main__":
    main()
