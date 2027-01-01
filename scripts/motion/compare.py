#!/usr/bin/env python3
"""Remembers what a pass measured, and says which movements have become worse since.

    compare.py OUTDIR                 holds OUTDIR (read by measure.py) against the pass that counts as good, and remembers it
    compare.py OUTDIR --good          from now on later passes are held against this one: after a change that was meant
    compare.py --list                 the passes that are remembered
    --phone NAME --build WORDS        for a pass that has no scene.json, and to give a build a name, such as its commit
    --show                            only says it, and remembers nothing

The timed runs and the films of a movement are two things here, each held against its own kind. One that nobody has measured
yet under the same conditions has nothing to be held against: it becomes the good one by itself. The same conditions are the same phone, refresh rate, steps and settings, the same wallpaper, and for what
plays on Home the same widgets and pages. Where they differ the movement gets no verdict, and the reason is said.

One build differs from itself: of 117 movements on the Pong half lay 4 points of late frames or more apart between their own
rounds, and one in ten 18. So a number is only suspected when the new rounds, all of them or all but one of five, lie outside
ALL rounds of the good pass, and their middle one by more than SHARE of it and more than a person could notice (NUMBERS).
What is suspected is played again, into OUTDIR/again with the command that is printed, and is called worse only when it comes
out worse in the same number there too.
A jump or a flash that the good pass does not have goes the same way.

Ends with 0: nothing worse; 1: worse, or a movement does not happen any more; 2: nothing could be compared; 3: something has to
be played again first.
The passes are in ~/reports/motion-history/PHONE (MOTION_HISTORY names another place): numbers, settings and the names of
views, no pictures. The rules are tested by scripts/test_motion_compare.py.
"""
import argparse
import collections
import contextlib
import io
import json
import os
import pathlib
import re
import shlex
import statistics
import sys
import time
import traceback

import flows
import report

HISTORY = pathlib.Path(os.environ.get("MOTION_HISTORY", "~/reports/motion-history")).expanduser()
SHARE = .15
LEAST = 3           # a number of fewer rounds than this says nothing
# What a number is called, its unit, and by how much it must differ to matter. "periods" are refreshes of the screen.
NUMBERS = {
    "share": ("late frames", "%", lambda period: 5),
    "worst": ("longest pause", "ms", lambda period: 1.5 * period),
    "first": ("time to the first frame", "ms", lambda period: 2 * period),
    "main": ("work on the main thread", "ms a frame", lambda period: 2),
    "render": ("work on the render thread", "ms a frame", lambda period: 2),
    "rest": ("frames drawn at rest", "", lambda period: 6),
}
# Settings that cannot change how anything moves.
QUIET = ("assistant.", "sound.", "keys.", "system.vibration", "system.launcher_vibration", "system.show_in_recents",
         "keyboard.haptics", "keyboard.key_sound", "terminal.bell", "terminal.scrollback", "home.start_in", "drawer.search_prefix")
NEAR_MS = 120       # a fault of the same kind this near in time is the same one, whatever view told of it


# --- the rules ---------------------------------------------------------------------------------------------------------

def numbers(r):
    """A round of measure.py as the numbers that are compared."""
    return dict(share=100 * r["missed"] / max(1, r["missed"] + r["frames"]), lost=r["missed"], worst=r["worst"], first=r["first"],
                main=r["main"], render=r["render"], rest=r["rest"])


def judge(good, new, period):
    """{number: (good median, new median)} of what is worse, and the same of what is better."""
    worse, better = {}, {}
    for key, (_, _, floor) in NUMBERS.items():
        a = [r[key] for r in good if r.get(key) is not None]
        b = [r[key] for r in new if r.get(key) is not None]
        if len(a) < LEAST or len(b) < LEAST:
            continue
        was, now = statistics.median(a), statistics.median(b)
        if abs(now - was) < max(floor(period), SHARE * was):
            continue
        # Of a movement with few frames, one late frame is a large share.
        if key == "share" and abs(statistics.median(r["lost"] for r in new) - statistics.median(r["lost"] for r in good)) < 2:
            continue
        need = len(b) - len(b) // 5
        if sum(x > max(a) for x in b) >= need:
            worse[key] = (round(was, 1), round(now, 1))
        elif sum(x < min(a) for x in b) >= need:
            better[key] = (round(was, 1), round(now, 1))
    return worse, better


def same_fault(a, b):
    return a["kind"] == b["kind"] and ((a["view"], a["axis"]) == (b["view"], b["axis"]) or abs(a["at"] - b["at"]) <= NEAR_MS)


def new_faults(good, new):
    return [f for f in new if not any(same_fault(f, g) for g in good)]


def differs(a, b, key, mine, theirs):
    """Why a movement of two passes cannot be compared, in words; nothing when it can."""
    if mine.get("steps") != theirs.get("steps"):
        return "the movement itself is played in another way now"
    if round(mine["period"]) != round(theirs["period"]):
        return f"the screen was drawn every {theirs['period']} ms then and every {mine['period']} ms now"
    look = key.split("|")[2]
    now, then = a["looks"].get(look, {}), b["looks"].get(look, {})
    # A setting that only one of the two builds has is no difference that anybody made.
    other = sorted(k for k in now.keys() & then.keys() if now[k] != then[k] and not k.startswith(QUIET))
    if other:
        return "other settings: " + ", ".join(f"{k} was {then[k]}, is {now[k]}" for k in other[:3]) + (
            f" and {len(other) - 3} more" if len(other) > 3 else "")
    place = flows.BATCHES.get(key.split("|")[0], {}).get("place", "home")
    parts = ["wallpaper"] + (["widgets", "home_pages"] if place.startswith("home") or place == "workspace:1" else [])
    changed = [p for p in parts if a["scene"].get(p) and b["scene"].get(p) and a["scene"][p] != b["scene"][p]]
    return "another " + " and other ".join(p.replace("_", " ") for p in changed) if changed else ""


# --- a pass ------------------------------------------------------------------------------------------------------------

def no(why):
    print(why, file=sys.stderr)
    sys.exit(2)


def read(out, phone="", build=""):
    """A pass as it is remembered: what it was played on, and every movement's timed runs and films, each by itself."""
    scene = json.loads((out / "scene.json").read_text()) if (out / "scene.json").exists() else {}
    if not scene:
        kept = next((p for p in (out / "settings.tsv", out / "settings-before.tsv") if p.exists()), None)
        if not phone or not kept:
            no(f"{out} does not say which phone and settings it was played with: give --phone, and keep its settings.tsv")
        began = min(p.stat().st_mtime for p in out.glob("*/about.txt"))
        scene = dict(phone=phone, when=time.strftime("%Y-%m-%d %H:%M", time.localtime(began)),
                     settings=dict(line.split("\t", 1) for line in kept.read_text().splitlines()))
    if build:
        scene["name"] = build
    found, looks, hot = {}, {}, []
    for r in json.loads((out / "results.json").read_text()):
        about = dict(line.split(" ", 1) for line in r["about"].splitlines() if " " in line.strip())
        scene.setdefault("version", next((x.split("=")[1] for x in r["about"].splitlines() if "versionName" in x), "unknown"))
        scene.setdefault("package", about.get("package", "com.termux").strip())
        heat = re.search(r"Thermal Status: (\d)", r["about"])
        if heat and heat[1] != "0":
            hot.append(f"{r['batch']}.{r['look']}{'.' + r['state'].replace(' ', '-') if r['state'] else ''}.{r['kind']}")
            continue
        steps = json.loads(about["steps"]) if "steps" in about else flows.prints(r["batch"])
        looks.setdefault(r["look"], {**scene["settings"], **flows.LOOKS.get(r["look"], {})})
        for flow in steps.keys() | r["flows"].keys():
            if r["kind"] == "film" and flows.private(flow):
                continue  # never filmed, so there is nothing to hold against anything
            it = found.setdefault("|".join((r["batch"], flow, r["look"], r["state"], r["kind"])),
                                  dict(steps=steps.get(flow), period=r["period"], still=False, rounds=[], faults=[]))
            it["still"] |= flow in r["still"] or r["kind"] == "time" and flow not in r["flows"]
            if r["kind"] == "time":
                it["rounds"] += [numbers(x) for x in r["flows"].get(flow, [])]
            else:
                it["faults"] += [{k: f[k] for k in ("kind", "view", "axis", "at", "size", "words")} for f in r["flows"].get(flow, [])
                                 if f["kind"] != "resize" and (f["source"] == "film" or f.get("shown", 0) >= report.SHOWN)]
    return dict(scene=scene, looks=looks, flows=found, hot=hot, good=[])


def enough(key, it):
    """Whether this can be judged, or held against: it happened, and was timed often enough."""
    return not it["still"] and (key.endswith("|film") or len(it["rounds"]) >= LEAST)


def name_of(scene):
    return scene.get("name") or " ".join(x for x in (scene.get("version"), scene.get("build")) if x)


def home_of(scene):
    """Where this phone's passes are kept. Another edition of the launcher is another app."""
    package = scene.get("package", "com.termux")
    return HISTORY / (scene["phone"] + ("" if package == "com.termux" else "." + package))


def remembered(scene):
    """[(file, pass)], the newest first."""
    return [(p, json.loads(p.read_text())) for p in sorted(home_of(scene).glob("*.json"), reverse=True)]


def against(it, key, past):
    """(the good one with the rounds of every pass of that build, its pass), or (nothing, why not)."""
    mine, why = it["flows"][key], ""
    for p in past:
        if key not in p["good"] or key not in p["flows"]:
            continue
        reason = differs(it, p, key, mine, p["flows"][key])
        if reason:
            why = why or reason
            continue
        theirs = dict(p["flows"][key])
        for q in past:
            if q is not p and key in q["flows"] and enough(key, q["flows"][key]) and p["scene"].get("build") \
                    and q["scene"].get("build") == p["scene"]["build"] and not differs(p, q, key, theirs, q["flows"][key]):
                theirs["rounds"] = theirs["rounds"] + q["flows"][key]["rounds"]
                theirs["faults"] = theirs["faults"] + q["flows"][key]["faults"]
        return theirs, p
    return None, why


def compare(it, again, past):
    """{worse, gone, suspects, better, same, unlike, new, unseen}: each movement's timed runs and films in one of them."""
    out = {k: [] for k in ("worse", "gone", "suspects", "better", "same", "unlike", "new", "unseen")}
    held = set()
    for key, mine in sorted(it["flows"].items()):
        theirs, other = against(it, key, past)
        row = dict(key=key, numbers={}, faults=[])
        if theirs is None:
            out["unseen" if not enough(key, mine) else "unlike" if other else "new"].append(dict(row, why=other))
            continue
        held.add(f"{other['scene']['when']}, build {name_of(other['scene'])}")
        second = (again or {"flows": {}})["flows"].get(key)
        if not enough(key, mine):
            # It did not happen: once may be a touch that missed. What was played again speaks for it then.
            if not second or not enough(key, second):
                out["gone" if second else "suspects"].append(row)
                continue
            mine, second = second, None
        worse, better = judge(theirs["rounds"], mine["rounds"], mine["period"])
        faults = new_faults(theirs["faults"], mine["faults"])
        if second and enough(key, second):
            once, _ = judge(theirs["rounds"], second["rounds"], mine["period"])
            worse = {k: v for k, v in worse.items() if k in once}
            faults = [f for f in faults if any(same_fault(f, g) for g in second["faults"])]
            out["worse" if worse or faults else "same"].append(dict(row, numbers=worse, faults=faults))
        elif worse or faults:
            out["suspects"].append(dict(row, numbers=worse, faults=faults))
        else:
            out["better" if better else "same"].append(dict(row, numbers=better))
    return dict(out, against=sorted(held))


# --- words ------------------------------------------------------------------------------------------------------------

def called(key):
    _, flow, look, state, _ = key.split("|")
    return flow.replace("-", " ") + ("" if look == "own" else f" ({look}{', ' + state if state else ''})")


def words(row):
    told = [f"{NUMBERS[k][0]} {was:g} → {now:g} {NUMBERS[k][1]}".strip() for k, (was, now) in row["numbers"].items()]
    told += [f"{report.KINDS[f['kind']][0].lower()}: {f['view']} {f['words']}, {f['at']} ms in" for f in row["faults"]]
    return f"{called(row['key'])}: " + ("; ".join(told) or "did not happen, or drew next to nothing")


def count(rows):
    timed = sum(row["key"].endswith("|time") for row in rows)
    return " and ".join(f"{n} {what}" for n, what in ((timed, "timed"), (len(rows) - timed, "filmed")) if n) or "none"


def commands(rows, scene, out):
    """What plays the suspects again: whole groups, for a movement starts where the one before it ended."""
    todo = collections.defaultdict(lambda: (set(), set()))
    for row in rows:
        batch, _, look, _, kind = row["key"].split("|")
        batches, allow = todo[look, kind]
        batches.add("home-workspace" if batch == "home-workspace-beside" else batch)
        for word in (flows.BATCHES[batch].get("asks"), flows.BATCHES[batch].get("films") if kind == "film" else None):
            if word and word != "beside":
                allow.add(word)
    here = pathlib.Path(__file__).resolve().parent
    package = scene.get("package", "com.termux")
    return [("" if package == "com.termux" else f"PKG={package} ")
            + f"python3 {here / 'run.py'} {scene['phone']} {shlex.quote(str(out / 'again'))} --look {look} "
            f"--only '^({'|'.join(sorted(b))})$' --kind {kind}" + (f" --allow {','.join(sorted(a))}" if a else "")
            for (look, kind), (b, a) in sorted(todo.items())]


def say(it, again, found, out):
    scene = it["scene"]
    print(f"{scene['phone']}, {scene['when']}, build {name_of(scene)}")
    print("held against: " + ("; ".join(found["against"]) or "nothing, no movement was measured under these conditions before"))
    for what, title in (("worse", "WORSE, both times it was played"), ("gone", "DOES NOT HAPPEN ANY MORE, both times it was played"),
                        ("suspects", "perhaps worse, play again to know"), ("better", "better")):
        if found[what]:
            print(f"\n{title} ({len(found[what])})")
            print("\n".join("  " + words(row) for row in found[what]))
    print(f"\nthe same: {count(found['same'])}")
    if found["new"]:
        print(f"measured for the first time, and good from now on: {count(found['new'])}")
    if found["unseen"]:
        print("nothing to judge, for they drew next to nothing or were timed too few times: "
              + ", ".join(sorted({called(row["key"]) for row in found["unseen"]})))
    for why in dict.fromkeys(row["why"] for row in found["unlike"]):
        print(f"no verdict, and good from now on under the new conditions: {count([r for r in found['unlike'] if r['why'] == why])}. {why}")
    if it["hot"]:
        print("left out, the phone was hot: " + ", ".join(it["hot"]))
    if again and again["hot"]:
        print("played again on a hot phone, which says nothing. Delete these and play them once more: "
              + ", ".join(str(out / "again" / x) for x in again["hot"]))
    if again and any(row["key"] in again["flows"] for row in found["suspects"]):
        print(f"some happened in only one of the two plays: delete their folders in {out / 'again'} before you play them once more")
    for why in sorted(set(again["unlike"])) if again else ():
        print(f"played again under other conditions, which says nothing ({why}). Delete {out / 'again'} and play it once more")
    if found["suspects"]:
        print("\nTo play those again, with the phone's owner asked first:")
        print("\n".join("  " + c for c in commands(found["suspects"], scene, out)))
        print(f"  then measure.py {out / 'again'} and compare.py {out} once more")


def main():
    ask = argparse.ArgumentParser(description=__doc__, formatter_class=argparse.RawDescriptionHelpFormatter)
    ask.add_argument("out", nargs="?", type=pathlib.Path)
    ask.add_argument("--phone", default="")
    ask.add_argument("--build", default="")
    ask.add_argument("--good", action="store_true")
    ask.add_argument("--show", action="store_true")
    ask.add_argument("--list", action="store_true")
    o = ask.parse_args()
    if o.list:
        for p in sorted(HISTORY.glob("*/*.json")):
            x = json.loads(p.read_text())
            print(f"{x['scene']['phone']:6s} {x['scene']['when']}  {count([{'key': k} for k in x['flows']])}, {len(x['good'])} count as good  build {name_of(x['scene'])}")
        return 0
    if not o.out:
        ask.error("which OUTDIR?")
    it = read(o.out, o.phone, o.build)
    again = None
    if (o.out / "again" / "results.json").exists():
        again = read(o.out / "again", o.phone, o.build)
        if again["scene"].get("build") != it["scene"].get("build"):
            no(f"{o.out / 'again'} was played with another build, so it says nothing about this one: delete it")
        # What was played again under other conditions does not count as having been played again.
        why = {k: differs(again, it, k, v, it["flows"][k]) for k, v in again["flows"].items() if k in it["flows"]}
        again["unlike"] = [x for x in why.values() if x]
        again["flows"] = {k: again["flows"][k] for k, x in why.items() if not x}
    file = home_of(it["scene"]) / (re.sub(r"\D+", "-", it["scene"]["when"]) + ".json")
    before = json.loads(file.read_text()) if file.exists() else {}
    found = compare(it, again, [p for f, p in remembered(it["scene"]) if f != file])
    told = io.StringIO()
    with contextlib.redirect_stdout(told):
        say(it, again, found, o.out)
    print(told.getvalue(), end="")
    if not o.show:
        fresh = [row["key"] for row in found["new"] + found["unlike"]]
        can = {k for k, v in it["flows"].items() if enough(k, v)}
        it["good"] = sorted(can if o.good else can & (set(before.get("good", [])) | set(fresh)))
        it["scene"].setdefault("name", before.get("scene", {}).get("name", ""))
        for key, second in (again or {"flows": {}})["flows"].items():
            if enough(key, it["flows"][key]) and enough(key, second):
                it["flows"][key]["rounds"] += second["rounds"]
                it["flows"][key]["faults"] += second["faults"]
        file.parent.mkdir(parents=True, exist_ok=True)
        file.write_text(json.dumps(it))
        (o.out / "compare.txt").write_text(told.getvalue())  # report.py shows it
    if found["worse"] or found["gone"]:
        return 1
    if found["suspects"]:
        return 3
    return 0 if found["same"] or found["better"] else 2


if __name__ == "__main__":
    try:
        sys.exit(main())
    except Exception:  # Python would end with 1, and here that says "worse"
        traceback.print_exc()
        sys.exit(2)
