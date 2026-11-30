#!/usr/bin/env python3
"""Summarises a scripts/perf-heavy-mix.sh run: python3 scripts/perf-heavy-mix-report.py <outdir>.

Reads <outdir>/<round>/<phase>/{trace.pftrace,gfxinfo.txt,meminfo-app.txt,meminfo-windows.txt}
and writes <outdir>/summary.md. Needs the perfetto package for the traces:
    python3 -m venv .venv && .venv/bin/pip install perfetto && .venv/bin/python <this script> <outdir>
The arithmetic (busy split, percentiles, counters, meminfo, comparison) is plain Python over rows
and is unit-tested in scripts/test_perf_heavy_mix_report.py without a trace.
"""
import os
import re
import sys

APP = "com.termux"
WINDOWS = "com.termux:linuxwindows"
# Sections whose time is reported on its own; doFrame is matched by prefix (its name carries the
# frame number).
TRACKED = ("Terminal.append", "Kitty.fileRead", "Terminal.mirror", "Terminal.render", "Kitty.draw")
DO_FRAME = "Choreographer#doFrame"
BUCKETS = TRACKED + (DO_FRAME,)


def bucket_of(name):
    if name in TRACKED:
        return name
    if name.startswith(DO_FRAME):
        return DO_FRAME
    return None


def split_busy(rows):
    """Busy time of one thread split into the tracked sections, in ns.

    rows: (id, parent_id, name, dur_ns) for every slice of the thread. Each tracked slice is
    counted without the tracked slices nested inside it (Kitty.draw inside Terminal.render, both
    inside doFrame), so the buckets add up without double counting; "rest" is the thread's
    top-level busy time minus them.
    """
    by_id = {r[0]: r for r in rows}
    totals = {b: 0 for b in BUCKETS}
    busy = 0
    for sid, parent, name, dur in rows:
        if parent is None or parent not in by_id:
            busy += dur
        bucket = bucket_of(name)
        if bucket is None:
            continue
        totals[bucket] += dur
        ancestor = parent
        while ancestor is not None and ancestor in by_id:
            outer = bucket_of(by_id[ancestor][2])
            if outer is not None:
                totals[outer] -= dur
                break
            ancestor = by_id[ancestor][1]
    totals["rest"] = busy - sum(totals[b] for b in BUCKETS)
    totals["busy"] = busy
    return totals


def per_second(ns, seconds):
    """Nanoseconds of work as milliseconds per second of trace."""
    return ns / 1e6 / seconds if seconds > 0 else 0.0


def percentile(values, p):
    """Nearest-rank percentile (p in 0..100); 0 for no values."""
    if not values:
        return 0.0
    ordered = sorted(values)
    rank = max(1, -(-len(ordered) * p // 100))
    return float(ordered[int(rank) - 1])


def counter_stats(series, seconds):
    """series: [(ts, value)] of one counter; first, last, delta, per-second delta and max."""
    if not series:
        return {"first": 0.0, "last": 0.0, "delta": 0.0, "per_s": 0.0, "max": 0.0}
    ordered = sorted(series)
    first, last = ordered[0][1], ordered[-1][1]
    return {
        "first": first,
        "last": last,
        "delta": last - first,
        "per_s": (last - first) / seconds if seconds > 0 else 0.0,
        "max": max(v for _, v in ordered),
    }


def parse_gfxinfo(text):
    out = {}
    m = re.search(r"Total frames rendered:\s*(\d+)", text)
    if m:
        out["frames"] = int(m.group(1))
    m = re.search(r"Janky frames:\s*(\d+)\s*\(([\d.]+)%\)", text)
    if m:
        out["janky"] = int(m.group(1))
        out["janky_pct"] = float(m.group(2))
    return out


def parse_meminfo(text):
    """PSS in KB of the TOTAL, Graphics and Native Heap rows of `dumpsys meminfo <pkg>`."""
    out = {}
    m = re.search(r"TOTAL PSS:\s*(\d+)", text) or re.search(r"^\s*TOTAL\s+(\d+)", text, re.M)
    if m:
        out["total_kb"] = int(m.group(1))
    m = re.search(r"^\s*Graphics:\s*(\d+)", text, re.M)
    if m:
        out["graphics_kb"] = int(m.group(1))
    m = re.search(r"^\s*Native Heap:?\s+(\d+)", text, re.M)
    if m:
        out["native_kb"] = int(m.group(1))
    return out


def compare(phases):
    """phases: [(name, {metric: value})]; the first is the baseline. Returns (names, rows) where
    each row is (metric, [value of the baseline, then the difference of each later phase])."""
    names = [n for n, _ in phases]
    metrics = []
    for _, stats in phases:
        for k in stats:
            if k not in metrics:
                metrics.append(k)
    rows = []
    for k in metrics:
        base = phases[0][1].get(k)
        cells = [base]
        for _, stats in phases[1:]:
            v = stats.get(k)
            cells.append(None if v is None or base is None else v - base)
        rows.append((k, cells))
    return names, rows


def mean_phases(per_round):
    """per_round: [{phase: {metric: value}}] -> [(phase, mean metrics)] in first-seen order."""
    order, acc = [], {}
    for rnd in per_round:
        for phase, stats in rnd.items():
            if phase not in acc:
                order.append(phase)
                acc[phase] = {}
            for k, v in stats.items():
                acc[phase].setdefault(k, []).append(v)
    return [(p, {k: sum(v) / len(v) for k, v in acc[p].items()}) for p in order]


def growth_verdict(stats):
    """Whether the kitty store kept growing during the trace: a rise in the stored bytes or the
    image count between the first and last sample (overlaid patches would pile up here)."""
    b = stats.get("kitty_store_growth")
    n = stats.get("kitty_images_growth")
    if b is None and n is None:
        return "no Kitty.storeBytes or Kitty.images counter in the trace (no kitty images drawn)"
    grew = (b or 0) > 0 or (n or 0) > 0
    detail = f"stored bytes {fmt(b)}, images {fmt(n)} over the trace"
    return ("GROWING: " if grew else "flat or falling: ") + detail


def fmt(v):
    if v is None:
        return "-"
    if isinstance(v, float) and v != int(v):
        return f"{v:.1f}"
    return str(int(v))


def fmt_delta(v):
    if v is None:
        return "-"
    s = fmt(v)
    return s if s.startswith("-") or s == "0" else "+" + s


def table(header, rows):
    out = ["| " + " | ".join(header) + " |", "|" + "---|" * len(header)]
    for r in rows:
        out.append("| " + " | ".join(r) + " |")
    return out


# --- trace queries (need the perfetto package) ---------------------------------------------------

def thread_rows(tp, upid, where):
    rows = tp.query(
        "select s.id, s.parent_id, s.name, s.dur from slice s "
        "join thread_track tt on s.track_id = tt.id join thread t using(utid) "
        f"where t.upid = {upid} and {where} and s.dur > 0"
    )
    return [(r.id, r.parent_id, r.name, r.dur) for r in rows]


def process_upids(tp, name):
    return [r.upid for r in tp.query(f"select upid from process where name = '{name}'")]


def analyse_trace(path):
    from perfetto.trace_processor import TraceProcessor

    tp = TraceProcessor(trace=path)
    try:
        b = next(iter(tp.query("select start_ts, end_ts from trace_bounds")))
        seconds = (b.end_ts - b.start_ts) / 1e9
        stats = {"trace_s": seconds}
        for upid in process_upids(tp, APP):
            pid = next(iter(tp.query(f"select pid from process where upid = {upid}"))).pid
            main = split_busy(thread_rows(tp, upid, f"t.tid = {pid}"))
            render = split_busy(thread_rows(tp, upid, "t.name = 'RenderThread'"))
            for label, sp in (("main", main), ("render", render)):
                stats[f"{label}_busy_ms_s"] = per_second(sp["busy"], seconds)
                for k in BUCKETS + ("rest",):
                    stats[f"{label}_{k}_ms_s"] = per_second(sp[k], seconds)
            decode = sum(r[3] for r in thread_rows(tp, upid, "s.name = 'Kitty.decode'"))
            stats["decode_ms_s"] = per_second(decode, seconds)
            frames = [r.dur for r in tp.query(
                f"select dur, jank_type from actual_frame_timeline_slice where upid = {upid}")]
            stats["frames"] = len(frames)
            stats["frame_p50_ms"] = percentile(frames, 50) / 1e6
            stats["frame_p90_ms"] = percentile(frames, 90) / 1e6
            stats["frame_p99_ms"] = percentile(frames, 99) / 1e6
            jank = {}
            for r in tp.query(
                    f"select jank_type, count(*) c from actual_frame_timeline_slice "
                    f"where upid = {upid} and jank_type != 'None' group by jank_type"):
                jank[r.jank_type] = r.c
            stats["janky_frames"] = sum(jank.values())
            # Buffer Stuffing alone is the pipeline running ahead, not a missed frame
            # (performance.md): the app-side figure leaves it out.
            stats["app_janky_frames"] = sum(v for k, v in jank.items() if k != "Buffer Stuffing")
            for k, v in jank.items():
                stats[f"jank:{k}"] = v
            break
        for upid in process_upids(tp, WINDOWS):
            cpu = next(iter(tp.query(
                "select coalesce(sum(s.dur), 0) d from sched s join thread t using(utid) "
                f"where t.upid = {upid}"))).d
            stats["wl_cpu_ms_s"] = per_second(cpu, seconds)
            for label, name in (("wl_copy", "Wl.copy"), ("wl_commit", "Wl.commit")):
                stats[f"{label}_ms_s"] = per_second(
                    sum(r[3] for r in thread_rows(tp, upid, f"s.name = '{name}'")), seconds)
            break
        for r in tp.query(
                "select t.name n, c.ts ts, c.value v from counter c "
                "join process_counter_track t on c.track_id = t.id "
                "where t.name like 'Term.%' or t.name like 'Kitty.%'"):
            stats.setdefault("_series", {}).setdefault(r.n, []).append((r.ts, r.v))
        for r in tp.query(
                "select p.name pn, max(c.value) v from counter c "
                "join process_counter_track t on c.track_id = t.id join process p using(upid) "
                "where t.name = 'mem.rss' and p.name in ('com.termux', 'com.termux:linuxwindows') "
                "group by p.name"):
            stats["peak_rss_kb:" + r.pn] = r.v / 1024
        return stats
    finally:
        tp.close()


def finish_counters(stats):
    """Turn the raw counter series into per-session and Kitty numbers."""
    series = stats.pop("_series", {})
    seconds = stats.get("trace_s", 0)
    sessions = {}
    for name, s in series.items():
        c = counter_stats(s, seconds)
        if name.startswith("Term.parsed:"):
            sessions.setdefault(name.split(":", 1)[1], {})["bytes_s"] = c["per_s"]
        elif name.startswith("Term.queued:"):
            sessions.setdefault(name.split(":", 1)[1], {})["queued_max"] = c["max"]
        elif name.startswith("Term.budgetHit:"):
            sessions.setdefault(name.split(":", 1)[1], {})["budget_s"] = c["per_s"]
        elif name == "Kitty.dropped":
            stats["kitty_dropped"] = c["last"]
        elif name == "Kitty.fileBytes":
            stats["kitty_file_bytes_s"] = c["per_s"]
        elif name == "Kitty.images":
            stats["kitty_images"] = c["last"]
            stats["kitty_images_growth"] = c["delta"]
        elif name == "Kitty.storeBytes":
            stats["kitty_store_bytes"] = c["last"]
            stats["kitty_store_growth"] = c["delta"]
    stats["_sessions"] = sessions


# --- report --------------------------------------------------------------------------------------

def read(path):
    try:
        with open(path) as f:
            return f.read()
    except OSError:
        return ""


def collect(outdir):
    rounds = sorted(d for d in os.listdir(outdir) if d.isdigit() and os.path.isdir(os.path.join(outdir, d)))
    result = []
    for rnd in rounds:
        phases = {}
        rdir = os.path.join(outdir, rnd)
        for phase in sorted(os.listdir(rdir), key=lambda p: os.path.getmtime(os.path.join(rdir, p))):
            pdir = os.path.join(rdir, phase)
            trace = os.path.join(pdir, "trace.pftrace")
            if not os.path.isfile(trace):
                continue
            stats = analyse_trace(trace)
            finish_counters(stats)
            gfx = parse_gfxinfo(read(os.path.join(pdir, "gfxinfo.txt")))
            for k, v in gfx.items():
                stats["gfxinfo_" + k] = v
            for label, fname in (("app", "meminfo-app.txt"), ("windows", "meminfo-windows.txt")):
                for k, v in parse_meminfo(read(os.path.join(pdir, fname))).items():
                    stats[f"pss_{label}_{k}"] = v
            phases[phase] = stats
        result.append((rnd, phases))
    return result


def phase_section(name, st):
    L = [f"#### {name}", ""]
    rows = [[k, fmt(st.get(f"main_{k}_ms_s")), fmt(st.get(f"render_{k}_ms_s"))]
            for k in ("busy",) + BUCKETS + ("rest",)]
    L += table(["busy ms per second", "main thread", "RenderThread"], rows) + [""]
    L.append(f"- Decode worker(s): {fmt(st.get('decode_ms_s'))} ms/s in Kitty.decode; Kitty.fileBytes {fmt(st.get('kitty_file_bytes_s'))} B/s; Kitty.dropped "
             f"{fmt(st.get('kitty_dropped'))}, Kitty.storeBytes {fmt(st.get('kitty_store_bytes'))}")
    L.append(f"- com.termux:linuxwindows: {fmt(st.get('wl_cpu_ms_s'))} ms/s CPU; Wl.copy "
             f"{fmt(st.get('wl_copy_ms_s'))} ms/s, Wl.commit {fmt(st.get('wl_commit_ms_s'))} ms/s "
             "(Wl.commit contains Wl.copy)")
    L.append(f"- Kitty store growth: {growth_verdict(st)}")
    sessions = st.get("_sessions", {})
    if sessions:
        L += ["", *table(["session", "parsed B/s", "queued max B", "budgetHit /s"],
                         [[s, fmt(v.get("bytes_s")), fmt(v.get("queued_max")), fmt(v.get("budget_s"))]
                          for s, v in sorted(sessions.items())])]
    jank = ", ".join(f"{k[5:]} {v}" for k, v in sorted(st.items()) if k.startswith("jank:")) or "none"
    L += ["", f"- Frames (frame timeline): {fmt(st.get('frames'))}, janky {fmt(st.get('janky_frames'))}, "
          f"app-janky (not Buffer Stuffing alone) {fmt(st.get('app_janky_frames'))} "
          f"({jank}); p50 {fmt(st.get('frame_p50_ms'))} / p90 {fmt(st.get('frame_p90_ms'))} / "
          f"p99 {fmt(st.get('frame_p99_ms'))} ms",
          f"- gfxinfo: {fmt(st.get('gfxinfo_frames'))} frames, Janky {fmt(st.get('gfxinfo_janky'))} "
          f"({fmt(st.get('gfxinfo_janky_pct'))}%)",
          f"- PSS KB, com.termux: total {fmt(st.get('pss_app_total_kb'))}, graphics "
          f"{fmt(st.get('pss_app_graphics_kb'))}, native heap {fmt(st.get('pss_app_native_kb'))}",
          f"- PSS KB, linuxwindows: total {fmt(st.get('pss_windows_total_kb'))}, graphics "
          f"{fmt(st.get('pss_windows_graphics_kb'))}, native heap {fmt(st.get('pss_windows_native_kb'))}",
          f"- Peak RSS KB: com.termux {fmt(st.get('peak_rss_kb:com.termux'))}, linuxwindows "
          f"{fmt(st.get('peak_rss_kb:com.termux:linuxwindows'))}", ""]
    return L


def flat(st):
    return {k: v for k, v in st.items() if not k.startswith("_") and isinstance(v, (int, float))}


def build_summary(outdir, rounds):
    run = read(os.path.join(outdir, "run.txt")).strip()
    keys = {l.split(":", 1)[0]: l.split(":", 1)[1].strip() for l in run.splitlines() if ":" in l}
    L = ["# Heavy mix summary", "",
         f"Engine {keys.get('engine', '?')}, terminal-browser presenter {keys.get('tb_presenter', '?')}, "
         f"tiles {keys.get('tb_tiles', '?')}, label {keys.get('label', '?')}", "",
         "```", run, "```", ""]
    for rnd, phases in rounds:
        L += [f"## Round {rnd}", ""]
        for name, st in phases.items():
            L += phase_section(name, st)
    L += ["## Phases against the first phase", "",
          "First column: the first phase's value (mean of the rounds); the others: their difference "
          "from it.", ""]
    names, rows = compare(mean_phases([{n: flat(s) for n, s in p.items()} for _, p in rounds]))
    keep = [r for r in rows if r[0] != "trace_s"]
    L += table(["metric"] + [names[0] + " (base)"] + names[1:],
               [[k] + [fmt(cells[0])] + [fmt_delta(c) for c in cells[1:]] for k, cells in keep])
    return "\n".join(L) + "\n"


def main(argv):
    if len(argv) != 2:
        print(__doc__, file=sys.stderr)
        return 2
    outdir = argv[1]
    try:
        import perfetto  # noqa: F401
    except ImportError:
        print("perf-heavy-mix-report: the perfetto package is missing; run\n"
              "  python3 -m venv .venv && .venv/bin/pip install perfetto\nand use .venv/bin/python",
              file=sys.stderr)
        return 1
    rounds = collect(outdir)
    if not any(p for _, p in rounds):
        print(f"perf-heavy-mix-report: no <round>/<phase>/trace.pftrace under {outdir}", file=sys.stderr)
        return 1
    path = os.path.join(outdir, "summary.md")
    with open(path, "w") as f:
        f.write(build_summary(outdir, rounds))
    print(path)
    return 0


if __name__ == "__main__":
    sys.exit(main(sys.argv))
