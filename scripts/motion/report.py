#!/usr/bin/env python3
"""One page out of OUTDIR/results.json: what a person would notice first, then every flow with its numbers.

    report.py OUTDIR [TITLE]        writes OUTDIR/report.html, and prints the worst of it. After compare.py, for what that said
"""
import collections
import html
import json
import pathlib
import statistics
import sys

import flows

# What a fault is called on the page, and how much it weighs: what anybody sees comes before what only a counter sees.
KINDS = {
    "flash": ("The picture flashes", 9), "cut": ("It jumps with no movement", 8), "hop": ("It jumps on its way", 8),
    "back": ("It goes back for a frame", 7), "start": ("It jumps as it starts", 6), "landing": ("It snaps into place", 6),
    "blink": ("A part blinks", 6), "pop": ("A fade is cut short", 5), "late": ("It moves again after landing", 5),
    "resize": ("It gets its size at once", 1),
}


SHOWN = 1.8     # a fault counts as seen when the picture there changed this many times more than in the frames around it


def weight(f):
    """A fault's rank: its kind, how far it went, and whether it came back in another round, look or kind of run."""
    size = min(3, abs(f["size"]) / (60 if f["source"] == "place" else 30))
    return KINDS[f["kind"]][1] + size + min(3, f["times"] - 1)


def gather(results):
    """(faults, times): every fault once with where it was seen, and the numbers of each flow in each look."""
    faults, times = {}, {}
    for r in results:
        look = r["look"] + (f", {r['state']}" if r["state"] and r["state"] != flows.BATCHES.get(r["batch"], {}).get("state") else "")
        for flow, found in r["flows"].items():
            if r["kind"] == "time":
                times[r["batch"], flow, look] = summary(found, r["period"])
                continue
            for f in found:
                key = (flow, f["kind"], f["view"], f["axis"])
                kept = faults.setdefault(key, dict(f, flow=flow, batch=r["batch"], times=0, looks=set()))
                kept["times"] += 1
                kept["looks"].add(look)
                if abs(f["size"]) > abs(kept["size"]):
                    kept.update(size=f["size"], at=f["at"], words=f["words"])
                # The pictures of the time it showed most.
                if f.get("shown", 0) >= kept.get("shown", 0):
                    kept.update(shown=f.get("shown", 0), strip=f.get("strip") or kept.get("strip"))
    return sorted(faults.values(), key=weight, reverse=True), times


def drawing(results):
    """["flow in look, look"]: the flows that end with the launcher still drawing (measure.drawing_at_rest)."""
    looks = collections.defaultdict(set)
    for r in results:
        for flow in r.get("drawing", {}):
            looks[flow].add(r["look"])
    return [f"{flow} in {', '.join(sorted(where))}" for flow, where in sorted(looks.items())]


def summary(rounds, period):
    mid = lambda k: statistics.median([r[k] for r in rounds if r[k] is not None] or [0])
    worst = max(rounds, key=lambda r: r["worst"])
    when = collections.Counter()
    for r in rounds:
        when.update(r["when"])
    frames = sum(r["frames"] for r in rounds)
    lost = sum(r["missed"] for r in rounds)
    return dict(rounds=len(rounds), frames=mid("frames"), first=mid("first"), missed=mid("missed"), idle=mid("idle"), worst=worst["worst"],
                share=100 * lost / max(1, lost + frames), main=mid("main"), render=mid("render"), rest=mid("rest"),
                when=dict(when), why=worst["why"], period=period)


def page(title, results, left, compared=""):
    faults, times = gather(results)
    e = html.escape
    about = next((r["about"] for r in results), "")
    build = next((x.split("=")[1] for x in about.splitlines() if "versionName" in x), "unknown")
    period = statistics.median([r["period"] for r in results]) if results else 0
    out = [f"<!doctype html><meta charset=utf-8><meta name=viewport content='width=device-width,initial-scale=1'><title>{e(title)}</title>", CSS,
           f"<h1>{e(title)}</h1><p>Build {e(build)}. {len(results)} runs of "
           f"{len({r['batch'] for r in results})} groups of movements, in {len({r['look'] for r in results})} looks. "
           f"The screen was drawn every {period:.1f} ms.</p>"]
    if compared:
        out.append(f"<h2>Against an earlier pass</h2><pre>{e(compared)}</pre>")
    hidden = [f for f in faults if f["kind"] == "resize" or f["source"] == "place" and f["shown"] < SHOWN]
    plain = [f for f in faults if f not in hidden]
    out.append(f"<h2>What moves wrongly ({len(plain)})</h2><p>The worst first. “Seen” counts the times it happened, over all "
               "rounds and looks: once may be chance.</p>")
    for f in plain[:80]:
        unit = "px" if f["source"] == "place" and f["kind"] not in ("blink", "pop") else ""
        size = f"{abs(f['size']):.0f} {unit}".strip() if unit else ""
        part = e(f["view"]) + (f" and {f['others']} more with it" if f["others"] else "")
        out.append(f"<article><h3>{e(KINDS[f['kind']][0])}: {e(f['flow'].replace('-', ' '))}</h3><p>{part} {e(f['words'])}"
                   f"{', by ' + size if size else ''}, {f['at']} ms after the start. Seen {f['times']}×, in: "
                   f"{e(', '.join(sorted(f['looks'])))}. <small>From the {'positions' if f['source'] == 'place' else 'film'}"
                   f"{', ' + {'x': 'sideways', 'y': 'up or down', 'w': 'width', 'h': 'height'}[f['axis']] if f['axis'] else ''}.</small></p>"
                   + (f"<img loading=lazy src='{e(f['strip'])}' alt='The frame before, the frame, and the one after'>" if f.get("strip") else "")
                   + "</article>")
    out.append("<h2>Every movement, timed</h2><p>Medians of the rounds. “Missed” is how many screen refreshes passed without "
               "the new frame that was due. “Idle” is how many passed in the middle with nothing asked for: a finger that stands still, or an "
               "animation that asks for its frames too seldom.</p><div class=wide><table><tr><th>Movement<th>Look<th>First frame<th>Missed"
               "<th>Share<th>Idle<th>Longest wait<th>Main thread<th>Render thread<th>Still drawing at rest<th>Busy with, in the worst frame</tr>")
    for (batch, flow, look), t in sorted(times.items(), key=lambda kv: (-kv[1]["share"], kv[0])):
        bad = " class=bad" if t["share"] > 10 or t["worst"] > 6 * t["period"] else ""
        why = "; ".join(f"{k} {v} ms" for k, v in t["why"][:3])
        out.append(f"<tr{bad}><td>{e(flow.replace('-', ' '))}<td>{e(look)}<td>{t['first']:.0f} ms<td>{t['missed']:.0f}"
                   f"<td>{t['share']:.0f} %<td>{t['idle']:.0f}<td>{t['worst']:.0f} ms<td>{t['main']:.1f} ms<td>{t['render']:.1f} ms"
                   f"<td>{t['rest']:.0f}<td><small>{e(why)}</small></tr>")
    out.append("</table></div>")
    if hidden:
        out.append(f"<details><summary>{len(hidden)} places where a view moved or got its size at once and the film shows "
                   "nothing of it</summary><ul>" + "".join(
                       f"<li>{e(f['flow'])}: {e(f['view'])} {e(f['words'])}, {abs(f['size']):.0f}, {f['at']} ms in" for f in hidden)
                   + "</ul></details>")
    played = {r["batch"] for r in results}
    still = sorted({(flow, r["look"]) for r in results for flow in r["still"]})
    out.append("<h2>What was not measured</h2><ul>"
               + "".join(f"<li>{e(flow.replace('-', ' '))}, {e(look)}: fewer than four frames drawn, so it has no animation or did not happen" for flow, look in still)
               + "".join(f"<li>{e(b)}: {e(v.get('needs') or 'not played in this pass')}" for b, v in flows.BATCHES.items() if b not in played)
               + "".join(f"<li>{e(' '.join(row.split(chr(9))[:3]))}: {e(row.split(chr(9))[-1])}" for row in left)
               + "".join(f"<li>{e(names)}: {e(why)}" for why, names in flows.LEFT_OUT.items()) + "</ul>")
    return "\n".join(out), plain, times


CSS = """<style>
:root{color-scheme:light dark;--b:#fff;--t:#1b1b1f;--s:#5c5c66;--l:#d9d9e0;--r:#fbe3e1}
@media(prefers-color-scheme:dark){:root{--b:#141417;--t:#ececf1;--s:#a3a3ad;--l:#33333b;--r:#40211f}}
body{background:var(--b);color:var(--t);font:16px/1.5 system-ui,sans-serif;max-width:70rem;margin:2rem auto;padding:0 1rem}
h1,h2,h3{line-height:1.2;text-wrap:balance}h3{margin:0 0 .3rem;font-size:1.05rem}small{color:var(--s)}
article{border-top:1px solid var(--l);padding:1rem 0}article img{max-width:100%;border:1px solid var(--l)}article p{margin:.2rem 0 .6rem}
pre{white-space:pre-wrap;font-size:.9rem}.wide{overflow-x:auto}table{border-collapse:collapse;font-variant-numeric:tabular-nums;font-size:.9rem}
th,td{text-align:left;padding:.35rem .7rem .35rem 0;border-bottom:1px solid var(--l);vertical-align:top}.bad td{background:var(--r)}
</style>"""


def main():
    root = pathlib.Path(sys.argv[1])
    title = sys.argv[2] if len(sys.argv) > 2 else "The motion pass"
    left = (root / "left-out.tsv").read_text().splitlines() if (root / "left-out.tsv").exists() else []
    compared = (root / "compare.txt").read_text() if (root / "compare.txt").exists() else ""
    results = json.loads((root / "results.json").read_text())
    text, faults, times = page(title, results, sorted(set(left)), compared)
    (root / "report.html").write_text(text)
    for f in faults[:25]:
        print(f"{f['flow']:30s} {f['kind']:8s} {f['size']:8.0f} at {f['at']:5d} ms  x{f['times']}  {f['source']:5s} {f['view']} {f['axis']}"
              f" +{f['others']}  film {f.get('shown', '-')}")
    still = sorted({r["batch"] + ": " + flow for r in results for flow in r["still"]})
    print("-- fewer than four frames drawn, no animation or it did not happen:", ", ".join(still) or "none")
    print("-- still drawing 300 ms before the next flow, a long animation or frames without end:", "; ".join(drawing(results)) or "none")
    print("-- missed refreshes")
    for (_, flow, look), t in sorted(times.items(), key=lambda kv: -kv[1]["share"])[:25]:
        print(f"{flow:30s} {look:16s} first {t['first']:5.0f} ms  missed {t['missed']:4.0f} ({t['share']:3.0f} %)  idle {t['idle']:3.0f}  longest {t['worst']:4.0f} ms"
              f"  main {t['main']:5.1f}  render {t['render']:5.1f}  at rest {t['rest']:3.0f}")
    print(root / "report.html")


if __name__ == "__main__":
    main()
