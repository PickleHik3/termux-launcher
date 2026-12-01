#!/usr/bin/env python3
"""Summarises a scripts/perf-linux-windows.sh run: python3 scripts/perf-linux-windows-report.py <outdir>.

Reads <outdir>/<round>/<phase>/{trace.pftrace,gfxinfo.txt,meminfo-launcher.txt,
meminfo-compositor.txt,clients.txt,client-*.log} and <outdir>/run.txt, and writes
<outdir>/summary.md: one row per phase (median across the rounds, min-max in brackets) in four
tables (posting, compositor cost, CPU, launcher), then each x11 phase against its wl twin and each
phase against idle-none. Needs the perfetto package for the traces:
    python3 -m venv .venv && .venv/bin/pip install perfetto && .venv/bin/python <this script> <outdir>
The arithmetic is plain Python over rows and is unit-tested in
scripts/test_perf_linux_windows_report.py without a trace. Every metric is None ("n/a") when its
track is missing from the trace, so a build without the Wl.* trace points still reports.

Trace points read (the compositor process is com.termux:linuxwindows):
  sections on the compositor thread: Wl.tick Wl.lock Wl.copy Wl.post Wl.commit Wl.input
  compositor process counters: Wl.commits:<id> Wl.posts:<id> Wl.commitToPostUs:<id>
                               Wl.tickLateUs Wl.callbacks Wl.shown:<id>
  launcher main process counter: Wl.texFrames:<id>
"""
import os
import re
import sys

APP = "com.termux"
COMPOSITOR = "com.termux:linuxwindows"
SECTIONS = ("Wl.tick", "Wl.lock", "Wl.copy", "Wl.post", "Wl.commit", "Wl.input")
COST_SECTIONS = ("Wl.lock", "Wl.copy", "Wl.post", "Wl.tick")
OVER_BUDGET = 1.5  # an interval over this many refresh periods is a missed post
DEFAULT_HZ = 60.0
# An input with no post within this long after it is not matched (nothing on screen changed).
INPUT_MATCH_LIMIT_NS = 2_000_000_000


# --- pure arithmetic over query results ------------------------------------------------------------

def percentile(values, p):
    """Nearest-rank percentile (p in 0..100); None for no values."""
    if not values:
        return None
    ordered = sorted(values)
    rank = max(1, -(-len(ordered) * p // 100))
    return float(ordered[int(rank) - 1])


def median(values):
    vals = [v for v in values if v is not None]
    if not vals:
        return None
    s = sorted(vals)
    mid = len(s) // 2
    return float(s[mid]) if len(s) % 2 else (s[mid - 1] + s[mid]) / 2.0


def agg(values):
    """(median, min, max) of the values that exist; None when none do."""
    vals = [v for v in values if v is not None]
    if not vals:
        return None
    return (median(vals), min(vals), max(vals))


def per_second(ns, seconds):
    return ns / 1e6 / seconds if seconds and seconds > 0 else None


def window_id(counter_name):
    """The <id> of 'Wl.posts:<id>'."""
    return counter_name.split(":", 1)[1] if ":" in counter_name else counter_name


def counter_events(series):
    """series: [(ts, value)] of a cumulative counter -> [(ts, n)]: each rise, with its size. The first
    sample is the baseline, not an event."""
    ordered = sorted(series)
    out = []
    for (_, prev), (ts, v) in zip(ordered, ordered[1:]):
        if v > prev:
            out.append((ts, v - prev))
    return out


def event_times(events):
    """One timestamp per counted event (a rise of 2 counts twice at the same time)."""
    out = []
    for ts, n in events:
        out.extend([ts] * int(round(n)))
    return out


def rate_per_s(events, seconds):
    if seconds is None or seconds <= 0:
        return None
    return sum(n for _, n in events) / seconds


def intervals_ms(times_ns):
    ordered = sorted(times_ns)
    return [(b - a) / 1e6 for a, b in zip(ordered, ordered[1:])]


def pooled_interval_stats(times_per_window, period_ms):
    """interval_stats over the gaps of every window, each window's gaps taken on its own."""
    gaps = [g for t in times_per_window for g in intervals_ms(t)]
    limit = OVER_BUDGET * period_ms
    return {"post_p50": percentile(gaps, 50), "post_p95": percentile(gaps, 95),
            "post_p99": percentile(gaps, 99),
            "post_over": (sum(1 for g in gaps if g > limit) / len(gaps)) if gaps else None}


def never_posted_share(commits, posts):
    """commits, posts: total counts per window id ({id: n}). The share of commits that no post
    followed: commits beyond the posts, per window (a post can only carry one commit), summed."""
    total = sum(commits.values())
    if not commits or total <= 0:
        return None
    lost = sum(max(0.0, c - posts.get(w, 0.0)) for w, c in commits.items())
    return lost / total


def input_to_post_ms(input_starts_ns, post_times_ns, limit_ns=INPUT_MATCH_LIMIT_NS):
    """Each input slice start to the first post at or after it (post times of every window)."""
    posts = sorted(post_times_ns)
    out = []
    j = 0
    for start in sorted(input_starts_ns):
        while j < len(posts) and posts[j] < start:
            j += 1
        if j < len(posts) and posts[j] - start <= limit_ns:
            out.append((posts[j] - start) / 1e6)
    return out


def jank_split(jank_types):
    """jank_types: the jank_type of every frame -> (frames, share of any jank, share of frames that
    missed the app deadline). 'App Deadline Missed' is matched inside a comma list too."""
    n = len(jank_types)
    if n == 0:
        return (0, None, None)
    any_jank = sum(1 for j in jank_types if j and j != "None")
    app = sum(1 for j in jank_types if j and "App Deadline Missed" in j)
    return (n, any_jank / n, app / n)


def descendants(proc_rows, root_pids):
    """proc_rows: [(upid, pid, parent_upid)]; the upids of the processes whose pid is a root and of
    everything under them, however deep."""
    children = {}
    for upid, _, parent in proc_rows:
        children.setdefault(parent, []).append(upid)
    found = set()
    stack = [u for u, pid, _ in proc_rows if pid in root_pids]
    while stack:
        u = stack.pop()
        if u in found:
            continue
        found.add(u)
        stack.extend(children.get(u, []))
    return found


def parse_clients(text):
    """clients.txt: 'client<TAB>name<TAB>pid<TAB>route<TAB>profile', 'session<TAB>id<TAB>pid',
    'xwayland<TAB>pid<TAB>display', 'host<TAB>pid'. Returns the pids to sum the CPU of, and labels."""
    out = {"client_pids": [], "xwayland_pids": [], "host_pids": [], "labels": [],
           "renderers": [], "software_fallback": []}
    for line in text.splitlines():
        f = line.split("\t")
        try:
            if f[0] == "client" and len(f) >= 5:
                out["client_pids"].append(int(f[2]))
                state = f[5] if len(f) > 5 else ""
                renderer = f[6].strip() if len(f) > 6 else ""
                extra = (", DEAD" if state == "dead" else "") + (f", {renderer}" if renderer else "")
                out["labels"].append(f"{f[1]} ({f[3]}, {f[4]}{extra})")
                if renderer:
                    out["renderers"].append(renderer)
                    if f[4] == "gpu" and "llvmpipe" in renderer.lower():
                        out["software_fallback"].append(f[1])
            elif f[0] == "session" and len(f) >= 3:
                out["client_pids"].append(int(f[2]))
                out["labels"].append(f"{f[1]} (session)")
            elif f[0] == "xwayland" and len(f) >= 2:
                out["xwayland_pids"].append(int(f[1]))
            elif f[0] == "host" and len(f) >= 2:
                out["host_pids"].append(int(f[1]))
        except ValueError:
            continue
    return out


def power_save_on(keys):
    return keys.get("power_save", "").strip().lower() in ("1", "true", "on")


def refresh_hz(run_keys, display_text):
    """The refresh rate: run.txt's refresh_hz, else the first fps/refreshRate figure in the display
    dump, else 60. Returns (hz, source)."""
    try:
        hz = float(run_keys.get("refresh_hz", ""))
        if hz > 0:
            return hz, "run.txt"
    except ValueError:
        pass
    m = re.search(r"(?:renderFrameRate|refreshRate|fps)=([\d.]+)", display_text or "")
    if m and float(m.group(1)) > 0:
        return float(m.group(1)), "display dump"
    return DEFAULT_HZ, "assumed"


def parse_gfxinfo(text):
    out = {}
    m = re.search(r"Total frames rendered:\s*(\d+)", text)
    if m:
        out["frames"] = int(m.group(1))
    m = re.search(r"Janky frames:\s*(\d+)\s*\(([\d.]+)%\)", text)
    if m:
        out["janky_pct"] = float(m.group(2))
    return out


def parse_meminfo_pss(text):
    """PSS in KB of the TOTAL row of `dumpsys meminfo <process>`; None when absent."""
    m = re.search(r"TOTAL PSS:\s*(\d+)", text) or re.search(r"^\s*TOTAL\s+(\d+)", text, re.M)
    return int(m.group(1)) if m else None


def parse_glmark2_fps(text):
    """The FPS figures glmark2 printed ('[jellyfish] ... FPS: 62 FrameTime: 16.1 ms') -> median."""
    return median([float(x) for x in re.findall(r"FPS:\s*(\d+(?:\.\d+)?)", text)])


def pair_phases(names):
    """[(x11 phase, wl twin)]: the twin of a name with an '-x11' part has it as '-wl'."""
    have = set(names)
    out = []
    for n in names:
        twin = n.replace("-x11", "-wl", 1) if "-x11" in n else None
        if twin and twin != n and twin in have:
            out.append((n, twin))
    return out


def mb(kb):
    return None if kb is None else kb / 1024.0


def delta(a, b):
    """b - a, None if either is missing."""
    return None if a is None or b is None else b - a


def ranked_median(rounds_of_lists):
    """[[rate of the busiest window, next, ...] per round] -> median per rank, over the rounds that
    have that rank."""
    width = max((len(r) for r in rounds_of_lists), default=0)
    return [median([r[i] for r in rounds_of_lists if len(r) > i]) for i in range(width)]


# --- formatting ------------------------------------------------------------------------------------

def num(v, digits=1):
    if v is None:
        return "n/a"
    if abs(v) >= 100 or v == int(v):
        return str(int(round(v)))
    return f"{v:.{digits}f}"


def cell(values, digits=1, pct=False):
    """'median (min-max)' over rounds; n/a when no round has the figure. pct: values are 0..1."""
    a = agg([None if v is None else (v * 100 if pct else v) for v in values])
    if a is None:
        return "n/a"
    med, lo, hi = a
    suffix = "%" if pct else ""
    if len([v for v in values if v is not None]) == 1:
        return num(med, digits) + suffix
    return f"{num(med, digits)}{suffix} ({num(lo, digits)}-{num(hi, digits)})"


def signed(v, digits=1):
    if v is None:
        return "n/a"
    s = num(v, digits)
    return s if s.startswith("-") or s == "0" else "+" + s


def table(header, rows):
    out = ["| " + " | ".join(header) + " |", "|" + "---|" * len(header)]
    for r in rows:
        out.append("| " + " | ".join(r) + " |")
    return out


# --- trace queries (need the perfetto package) -----------------------------------------------------

def sched_ms_per_s(tp, where, seconds):
    r = next(iter(tp.query(
        "select coalesce(sum(s.dur), 0) d, count(*) c from sched s join thread t using(utid) "
        f"left join process p using(upid) where {where}")))
    return per_second(r.d, seconds) if r.c else None


def analyse_trace(path, clients, period_ms):
    """Every metric of one phase as a flat dict (None = not in the trace)."""
    from perfetto.trace_processor import TraceProcessor

    tp = TraceProcessor(trace=path)
    st = {}
    try:
        b = next(iter(tp.query("select start_ts, end_ts from trace_bounds")))
        seconds = (b.end_ts - b.start_ts) / 1e9
        st["trace_s"] = seconds
        comp = [r.upid for r in tp.query(f"select upid from process where name = '{COMPOSITOR}'")]
        app = [r.upid for r in tp.query(f"select upid from process where name = '{APP}'")]
        in_comp = "t.upid in (%s)" % ",".join(map(str, comp)) if comp else "0"
        in_app = "t.upid in (%s)" % ",".join(map(str, app)) if app else "0"

        # Wl.* slices, grouped by thread: the compositor thread is the one holding most of them.
        slices = {}
        for r in tp.query(
                "select s.name n, s.ts ts, s.dur d, t.utid u from slice s "
                "join thread_track tt on s.track_id = tt.id join thread t using(utid) "
                f"where s.name in ({','.join(repr(x) for x in SECTIONS)}) and {in_comp}"):
            slices.setdefault(r.n, []).append((r.ts, r.d, r.u))
        counts = {}
        for rows in slices.values():
            for _, _, u in rows:
                counts[u] = counts.get(u, 0) + 1
        comp_utid = max(counts, key=counts.get) if counts else None

        # Counters.
        series = {}
        for r in tp.query(
                "select t.name n, c.ts ts, c.value v, t.upid up from counter c "
                "join process_counter_track t on c.track_id = t.id "
                "where t.name like 'Wl.%'"):
            series.setdefault((r.up, r.n), []).append((r.ts, r.v))
        comp_set, app_set = set(comp), set(app)

        def by_prefix(prefix, upids):
            return {window_id(n): s for (up, n), s in series.items()
                    if up in upids and n.startswith(prefix + ":")}

        def plain(name, upids):
            out = []
            for (up, n), s in series.items():
                if up in upids and n == name:
                    out.extend(s)
            return out

        posts = by_prefix("Wl.posts", comp_set)
        commits = by_prefix("Wl.commits", comp_set)
        st.update(post_metrics(posts, commits, by_prefix("Wl.commitToPostUs", comp_set),
                               plain("Wl.tickLateUs", comp_set), seconds, period_ms))
        st["tex_frames_s"] = sum_rates(by_prefix("Wl.texFrames", app_set), seconds)
        st.update(section_metrics(slices, st.get("posts_total"), seconds))
        st["input_to_post_ms"] = input_to_post_ms(
            [ts for ts, _, _ in slices.get("Wl.input", [])],
            [t for s in posts.values() for t in event_times(counter_events(s))])
        st["input_n"] = len(slices.get("Wl.input", []))

        # CPU, in ms per second of trace.
        comp_total = sched_ms_per_s(tp, in_comp, seconds)
        comp_thread = (sched_ms_per_s(tp, f"t.utid = {comp_utid}", seconds)
                       if comp_utid is not None else None)
        st["cpu_comp_thread"] = comp_thread
        st["cpu_comp_rest"] = (None if comp_total is None else
                               comp_total - (comp_thread or 0.0))
        st["cpu_xwayland"] = sched_ms_per_s(tp, "p.name like '%Xwayland%'", seconds)
        procs = [(r.upid, r.pid, r.parent_upid) for r in
                 tp.query("select upid, pid, parent_upid from process")]
        mine = descendants(procs, set(clients["client_pids"]))
        st["cpu_clients"] = (sched_ms_per_s(tp, "t.upid in (%s)" % ",".join(map(str, mine)), seconds)
                             if mine else None)
        st["cpu_main"] = (sched_ms_per_s(tp, f"{in_app} and t.tid = p.pid", seconds)
                          if app else None)
        st["cpu_render"] = (sched_ms_per_s(tp, f"{in_app} and t.name = 'RenderThread'", seconds)
                            if app else None)
        st["cpu_sf"] = sched_ms_per_s(tp, "p.name = '/system/bin/surfaceflinger' "
                                      "or p.name = 'surfaceflinger'", seconds)
        st["cpu_total_cores"] = total_cores([st[k] for k in (
            "cpu_comp_thread", "cpu_comp_rest", "cpu_xwayland", "cpu_clients", "cpu_main",
            "cpu_render", "cpu_sf")])

        # Frames of the launcher.
        jt = []
        for up in app:
            jt += [r.jank_type for r in tp.query(
                f"select jank_type from actual_frame_timeline_slice where upid = {up}")]
        n, any_j, app_j = jank_split(jt)
        st["frames_s"] = n / seconds if n and seconds > 0 else None
        st["jank_any"], st["jank_app"] = any_j, app_j
        return st
    finally:
        tp.close()


def sum_rates(series_by_id, seconds):
    if not series_by_id:
        return None
    return sum(rate_per_s(counter_events(s), seconds) or 0.0 for s in series_by_id.values())


def total_cores(parts_ms_s):
    present = [p for p in parts_ms_s if p is not None]
    return sum(present) / 1000.0 if present else None


def post_metrics(posts, commits, commit_to_post, tick_late, seconds, period_ms):
    """posts/commits: {window id: [(ts, value)]}; commit_to_post: {id: series} in microseconds;
    tick_late: [(ts, value)] microseconds. All None where the track is missing."""
    st = {"posts_total": None, "commits_total": None}
    ev = {w: counter_events(s) for w, s in posts.items()}
    rates = sorted(((rate_per_s(e, seconds) or 0.0) for e in ev.values()), reverse=True)
    st["posts_per_window"] = rates
    if ev:
        st["posts_total"] = sum(n for e in ev.values() for _, n in e)
    # Intervals are taken inside each window, then pooled.
    st.update(pooled_interval_stats([event_times(e) for e in ev.values()], period_ms))
    cev = {w: counter_events(s) for w, s in commits.items()}
    ctot = {w: sum(n for _, n in e) for w, e in cev.items()}
    ptot = {w: sum(n for _, n in e) for w, e in ev.items()}
    st["commits_s"] = (sum(ctot.values()) / seconds) if cev and seconds > 0 else None
    st["commits_total"] = sum(ctot.values()) if cev else None
    st["commit_unposted"] = never_posted_share(ctot, ptot)
    c2p = [v / 1000.0 for s in commit_to_post.values() for _, v in s if v > 0]
    st["c2p_p50"], st["c2p_p95"] = percentile(c2p, 50), percentile(c2p, 95)
    late = [v / 1000.0 for _, v in tick_late]
    st["late_p50"], st["late_p95"] = percentile(late, 50), percentile(late, 95)
    return st


def section_metrics(slices, posts_total, seconds):
    """slices: {name: [(ts, dur_ns, utid)]}. ms per post and per second of trace per section."""
    st = {}
    for name in COST_SECTIONS:
        key = name.split(".", 1)[1].lower()
        rows = slices.get(name)
        if not rows:
            st[f"{key}_ms_post"] = st[f"{key}_ms_s"] = None
            continue
        total = sum(d for _, d, _ in rows)
        st[f"{key}_ms_s"] = per_second(total, seconds)
        st[f"{key}_ms_post"] = (total / 1e6 / posts_total) if posts_total else None
    return st


# --- report ----------------------------------------------------------------------------------------

def read(path):
    try:
        with open(path) as f:
            return f.read()
    except OSError:
        return ""


def run_keys(outdir):
    return {l.split(":", 1)[0].strip(): l.split(":", 1)[1].strip()
            for l in read(os.path.join(outdir, "run.txt")).splitlines() if ":" in l}


def collect(outdir, hz):
    """[(round, {phase: stats})] with the phases in run order (by directory mtime)."""
    rounds = sorted(d for d in os.listdir(outdir) if d.isdigit() and os.path.isdir(os.path.join(outdir, d)))
    result = []
    period_ms = 1000.0 / hz
    for rnd in rounds:
        phases = {}
        rdir = os.path.join(outdir, rnd)
        for phase in sorted(os.listdir(rdir), key=lambda p: os.path.getmtime(os.path.join(rdir, p))):
            pdir = os.path.join(rdir, phase)
            trace = os.path.join(pdir, "trace.pftrace")
            if not os.path.isfile(trace):
                continue
            clients = parse_clients(read(os.path.join(pdir, "clients.txt")))
            st = analyse_trace(trace, clients, period_ms)
            st["labels"] = clients["labels"]
            st["renderer"] = ", ".join(sorted(set(clients["renderers"]))) or None
            st["software_fallback"] = clients["software_fallback"]
            for k, v in parse_gfxinfo(read(os.path.join(pdir, "gfxinfo.txt"))).items():
                st["gfx_" + k] = v
            st["pss_launcher"] = parse_meminfo_pss(read(os.path.join(pdir, "meminfo-launcher.txt")))
            st["pss_compositor"] = parse_meminfo_pss(read(os.path.join(pdir, "meminfo-compositor.txt")))
            fps = []
            for f in sorted(os.listdir(pdir)):
                if f.startswith("client-") and f.endswith(".log"):
                    fps.append(parse_glmark2_fps(read(os.path.join(pdir, f))))
            st["client_fps"] = median(fps)
            phases[phase] = st
        result.append((rnd, phases))
    return result


def renderer_cell(rounds, phase):
    seen = sorted({r for r in values(rounds, phase, "renderer") if r})
    return "; ".join(seen) if seen else "n/a"


def fallback_warnings(rounds):
    """['phase: client'] for every gpu-profile client that rendered on llvmpipe, any round."""
    out = []
    for _, phases in rounds:
        for ph, st in phases.items():
            for c in st.get("software_fallback") or []:
                line = f"{ph}: {c}"
                if line not in out:
                    out.append(line)
    return out


def phase_order(rounds):
    order = []
    for _, phases in rounds:
        for p in phases:
            if p not in order:
                order.append(p)
    return order


def values(rounds, phase, key):
    return [phases[phase].get(key) for _, phases in rounds if phase in phases]


def med(rounds, phase, key):
    return median(values(rounds, phase, key))


def window_cell(rounds, phase):
    lists = [st.get("posts_per_window") or [] for st in
             [p[phase] for _, p in rounds if phase in p]]
    ranked = ranked_median(lists)
    return " / ".join(num(v) for v in ranked) if ranked else "n/a"


def input_values(rounds, phase, pct):
    out = []
    for _, p in rounds:
        if phase in p:
            out.append(percentile(p[phase].get("input_to_post_ms") or [], pct))
    return out


def build_tables(rounds):
    order = phase_order(rounds)
    L = []

    def block(title, header, getters):
        rows = []
        for ph in order:
            rows.append([ph] + [g(ph) for g in getters])
        L.extend([f"### {title}", ""] + table(["phase"] + header, rows) + [""])

    def c(key, digits=1, pct=False):
        return lambda ph: cell(values(rounds, ph, key), digits, pct)

    block("Posting", ["posts/s per window (busiest first)", "post interval p50 ms", "p95", "p99",
                      "over 1.5x refresh", "commits/s", "commits never posted",
                      "commit-to-post p50 ms", "p95", "tick late p50 ms", "p95", "texFrames/s",
                      "input-to-post p50 ms", "p95", "client FPS", "renderer"],
          [lambda ph: window_cell(rounds, ph), c("post_p50"), c("post_p95"), c("post_p99"),
           c("post_over", 0, True), c("commits_s"), c("commit_unposted", 0, True), c("c2p_p50"),
           c("c2p_p95"), c("late_p50"), c("late_p95"), c("tex_frames_s"),
           lambda ph: cell(input_values(rounds, ph, 50)), lambda ph: cell(input_values(rounds, ph, 95)),
           c("client_fps"), lambda ph: renderer_cell(rounds, ph)])
    block("Compositor cost (ms per post / ms per second of trace)",
          ["Wl.lock", "Wl.copy", "Wl.post", "Wl.tick"],
          [lambda ph, k=k: f"{cell(values(rounds, ph, k + '_ms_post'), 2)} / "
                           f"{cell(values(rounds, ph, k + '_ms_s'))}"
           for k in ("lock", "copy", "post", "tick")])
    block("CPU (ms per second of trace; total in cores)",
          ["compositor thread", "rest of compositor", "Xwayland", "clients", "launcher main",
           "RenderThread", "surfaceflinger", "total cores"],
          [c("cpu_comp_thread"), c("cpu_comp_rest"), c("cpu_xwayland"), c("cpu_clients"),
           c("cpu_main"), c("cpu_render"), c("cpu_sf"), c("cpu_total_cores", 2)])
    block("Launcher frames and memory",
          ["frames/s", "janky, any type", "janky, app deadline missed", "gfxinfo janky %",
           "PSS launcher MB", "PSS compositor MB"],
          [c("frames_s"), c("jank_any", 0, True), c("jank_app", 0, True), c("gfx_janky_pct"),
           lambda ph: cell([None if v is None else v / 1024 for v in values(rounds, ph, "pss_launcher")]),
           lambda ph: cell([None if v is None else v / 1024 for v in values(rounds, ph, "pss_compositor")])])
    return L


def build_comparisons(rounds):
    order = phase_order(rounds)
    L = ["### x11 against its wl twin (wl minus x11)", ""]
    pairs = pair_phases(order)
    rows = []
    for x, w in pairs:
        rows.append([f"{x} / {w}",
                     signed(delta(med(rounds, x, "cpu_total_cores"), med(rounds, w, "cpu_total_cores")), 2),
                     signed(delta(med(rounds, x, "post_p95"), med(rounds, w, "post_p95"))),
                     signed(delta(med(rounds, x, "post_over"), med(rounds, w, "post_over")), 2)])
    L += (table(["pair", "total CPU cores", "post interval p95 ms", "over-budget share"], rows)
          if rows else ["No x11/wl pair ran."]) + [""]
    base = "idle-none"
    L += [f"### Each phase against {base} (phase minus {base})", ""]
    if base not in order:
        return L + [f"{base} did not run."]
    rows = []
    for ph in order:
        if ph == base:
            continue
        rows.append([ph,
                     signed(delta(med(rounds, base, "cpu_total_cores"), med(rounds, ph, "cpu_total_cores")), 2),
                     signed(delta(med(rounds, base, "cpu_main"), med(rounds, ph, "cpu_main"))),
                     signed(mb(delta(med(rounds, base, "pss_launcher"), med(rounds, ph, "pss_launcher")))),
                     signed(mb(delta(med(rounds, base, "pss_compositor"), med(rounds, ph, "pss_compositor")))),
                     signed(delta(med(rounds, base, "jank_any"), med(rounds, ph, "jank_any")), 2)])
    return L + table(["phase", "total CPU cores", "launcher main ms/s", "PSS launcher MB",
                      "PSS compositor MB", "janky share (any)"], rows)


def build_summary(outdir, rounds, hz, hz_source):
    run = read(os.path.join(outdir, "run.txt")).strip()
    L = ["# Linux windows summary", ""]
    if power_save_on(run_keys(outdir)):
        L += ["> **WARNING: battery saver was on in this run; the numbers are not a baseline.**", ""]
    fb = fallback_warnings(rounds)
    if fb or "renderer_warning:" in run:
        L += ["> **WARNING: software fallback: these gpu-profile clients rendered on llvmpipe, so their "
              "rows measure the CPU renderer, not the GPU: " + (", ".join(fb) or "see run.txt") + "**", ""]
    L += [f"Refresh {num(hz)} Hz ({hz_source}); an interval over {OVER_BUDGET}x the period "
          f"({num(OVER_BUDGET * 1000.0 / hz)} ms) counts as over budget. Cells are the median over "
          f"{len(rounds)} round(s), min-max in brackets; n/a means the track is not in the trace.",
          "", "```", run, "```", ""]
    L += build_tables(rounds)
    L += build_comparisons(rounds)
    L += ["", "### Clients opened per phase", ""]
    seen = set()
    for _, phases in rounds:
        for ph, st in phases.items():
            if ph not in seen:
                seen.add(ph)
                L.append(f"- {ph}: {', '.join(st.get('labels') or []) or 'none'}")
    return "\n".join(L) + "\n"


def main(argv):
    if len(argv) != 2:
        print(__doc__, file=sys.stderr)
        return 2
    outdir = argv[1]
    try:
        import perfetto  # noqa: F401
    except ImportError:
        print("perf-linux-windows-report: the perfetto package is missing; run\n"
              "  python3 -m venv .venv && .venv/bin/pip install perfetto\nand use .venv/bin/python",
              file=sys.stderr)
        return 1
    keys = run_keys(outdir)
    first = next(iter(sorted(d for d in os.listdir(outdir) if d.isdigit())), None)
    display = ""
    if first:
        for ph in sorted(os.listdir(os.path.join(outdir, first))):
            display = read(os.path.join(outdir, first, ph, "display.txt"))
            if display:
                break
    hz, source = refresh_hz(keys, display)
    rounds = collect(outdir, hz)
    if not any(p for _, p in rounds):
        print(f"perf-linux-windows-report: no <round>/<phase>/trace.pftrace under {outdir}", file=sys.stderr)
        return 1
    path = os.path.join(outdir, "summary.md")
    with open(path, "w") as f:
        f.write(build_summary(outdir, rounds, hz, source))
    print(path)
    return 0


if __name__ == "__main__":
    sys.exit(main(sys.argv))
