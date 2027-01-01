#!/usr/bin/env python3
"""Remembers what a pass measured, and says which movements have become worse since.

    compare.py OUTDIR                 holds OUTDIR (read by measure.py) against the pass that counts as good, and remembers it
    compare.py OUTDIR --good          from now on later passes are held against this one: after a change that was meant
    compare.py --list                 the passes that are remembered
    --phone NAME --build WORDS        for a pass that has no scene.json, and to give a build a name, such as its commit
    --show                            only says it, and remembers nothing

A movement that nobody has measured yet under the same conditions has nothing to be held against: it becomes the good one
by itself. The same conditions are the same phone, refresh rate, steps and settings, the same wallpaper, and for what
plays on Home the same widgets and pages. Where they differ the movement gets no verdict, and the reason is said.

One build differs from itself: of 117 movements on the Pong half lay 4 points of late frames or more apart between their own
rounds, and one in ten 18. So a number is only suspected when the new rounds, all of them or all but one of five, lie outside
ALL rounds of the good pass, and their middle one by more than SHARE of it and more than a person could notice (NUMBERS).
What is suspected is played again, into OUTDIR/again with the command that is printed, and is called worse only when it comes
out worse in the same number there too.
A jump or a flash that the good pass does not have goes the same way.

Ends with 0: nothing worse; 1: worse; 2: nothing could be compared; 3: something has to be played again first.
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

import flows
import report

HISTORY = pathlib.Path(os.environ.get("MOTION_HISTORY", "~/reports/motion-history")).expanduser()
SHARE = .15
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
        if len(a) < 3 or len(b) < 3:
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

def read(out, phone="", build=""):
    """A pass as it is remembered: what it was played on, and every movement with its rounds and faults."""
    scene = json.loads((out / "scene.json").read_text()) if (out / "scene.json").exists() else {}
    if not scene:
        kept = next((p for p in (out / "settings.tsv", out / "settings-before.tsv") if p.exists()), None)
        if not phone or not kept:
            sys.exit(f"{out} does not say which phone and settings it was played with: give --phone, and keep its settings.tsv")
        began = min(p.stat().st_mtime for p in out.glob("*/about.txt"))
        scene = dict(phone=phone, when=time.strftime("%Y-%m-%d %H:%M", time.localtime(began)),
                     settings=dict(line.split("\t", 1) for line in kept.read_text().splitlines()))
    if build:
        scene["name"] = build
    found, looks, hot = {}, {}, []
    for r in json.loads((out / "results.json").read_text()):
        about = dict(line.split(" ", 1) for line in r["about"].splitlines() if " " in line.strip())
        scene.setdefault("version", next((x.split("=")[1] for x in r["about"].splitlines() if "versionName" in x), "unknown"))
        heat = re.search(r"Thermal Status: (\d)", r["about"])
        if heat and heat[1] != "0":
            hot.append(f"{r['batch']} {r['look']} {r['kind']}")
            continue
        steps = json.loads(about["steps"]) if "steps" in about else flows.prints(r["batch"])
        looks.setdefault(r["look"], {**scene["settings"], **flows.LOOKS.get(r["look"], {})})
        for flow in steps.keys() | r["flows"].keys():
            it = found.setdefault("|".join((r["batch"], flow, r["look"], r["state"])),
                                  dict(steps=steps.get(flow), period=r["period"], rounds=[], faults=[], filmed=False, still=False))
            it["still"] |= flow in r["still"]
            if r["kind"] == "time":
                it["rounds"] += [numbers(x) for x in r["flows"].get(flow, [])]
            else:
                it["filmed"] = True
                it["faults"] += [{k: f[k] for k in ("kind", "view", "axis", "at", "size", "words")} for f in r["flows"].get(flow, [])
                                 if f["kind"] != "resize" and (f["source"] == "film" or f.get("shown", 0) >= report.SHOWN)]
    return dict(scene=scene, looks=looks, flows=found, hot=hot, good=[])


def name_of(scene):
    return scene.get("name") or " ".join(x for x in (scene.get("version"), scene.get("build")) if x)


def remembered(phone):
    """[(file, pass)], the newest first."""
    return [(p, json.loads(p.read_text())) for p in sorted((HISTORY / phone).glob("*.json"), reverse=True)]


def against(it, key, past):
    """(the good pass's movement with the rounds of every pass of that build, that pass), or (nothing, why not)."""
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
            if q is not p and key in q["flows"] and p["scene"].get("build") and q["scene"].get("build") == p["scene"]["build"] \
                    and not differs(p, q, key, theirs, q["flows"][key]):
                theirs["rounds"] = theirs["rounds"] + q["flows"][key]["rounds"]
                theirs["faults"] = theirs["faults"] + q["flows"][key]["faults"]
                theirs["filmed"] |= q["flows"][key]["filmed"]
        return theirs, p
    return None, why


def compare(it, again, past):
    """{worse, suspects, better, same, still, unlike, new, unseen}: every movement of the pass in one of them."""
    out = dict(worse=[], suspects=[], better=[], same=[], still=[], unlike=[], new=[], unseen=[], against=[])
    for key, mine in sorted(it["flows"].items()):
        theirs, other = against(it, key, past)
        row = dict(key=key)
        if theirs is None:
            out["unseen" if mine["still"] else "unlike" if other else "new"].append(dict(row, why=other))
            continue
        out["against"].append(f"{other['scene']['when']}, build {name_of(other['scene'])}")
        if mine["still"] and not theirs["still"]:
            out["still"].append(row)
            continue
        worse, better = judge(theirs["rounds"], mine["rounds"], mine["period"])
        faults = new_faults(theirs["faults"], mine["faults"]) if theirs["filmed"] else []
        second = (again or {"flows": {}})["flows"].get(key)
        if second:
            # A number or a fault stands only when its own kind of run was played again and says it too.
            if second["rounds"]:
                once, _ = judge(theirs["rounds"], second["rounds"], mine["period"])
                sure = {k: v for k, v in worse.items() if k in once}
                worse = {}
            else:
                sure = {}
            twice = []
            if second["filmed"]:
                twice, faults = [f for f in faults if any(same_fault(f, g) for g in second["faults"])], []
            if sure or twice:
                out["worse"].append(dict(row, numbers=sure, faults=twice))
                continue
        if worse or faults:
            out["suspects"].append(dict(row, numbers=worse, faults=faults))
        elif better:
            out["better"].append(dict(row, numbers=better))
        else:
            out["same"].append(row)
    out["against"] = sorted(set(out["against"]))
    return out


# --- words ------------------------------------------------------------------------------------------------------------

def called(key):
    _, flow, look, state = key.split("|")
    return flow.replace("-", " ") + ("" if look == "own" else f" ({look}{', ' + state if state else ''})")


def words(row):
    told = [f"{NUMBERS[k][0]} {was:g} → {now:g} {NUMBERS[k][1]}".strip() for k, (was, now) in row.get("numbers", {}).items()]
    told += [f"{report.KINDS[f['kind']][0].lower()}: {f['view']} {f['words']}, {f['at']} ms in" for f in row.get("faults", [])]
    return f"{called(row['key'])}: " + "; ".join(told)


def commands(rows, phone, out):
    """What plays the suspects again: whole groups, for a movement starts where the one before it ended."""
    todo = collections.defaultdict(lambda: (set(), set(), set()))
    for row in rows:
        batch, _, look, _ = row["key"].split("|")
        batches, kinds, allow = todo[look]
        batches.add("home-workspace" if batch == "home-workspace-beside" else batch)
        kinds |= ({"time"} if row["numbers"] else set()) | ({"film"} if row["faults"] else set())
        for word in (flows.BATCHES[batch].get("asks"), flows.BATCHES[batch].get("films") if row["faults"] else None):
            if word and word != "beside":
                allow.add(word)
    here = pathlib.Path(__file__).resolve().parent
    return [f"python3 {here / 'run.py'} {phone} {shlex.quote(str(out / 'again'))} --look {look} --only '^({'|'.join(sorted(b))})$' "
            f"--kind {','.join(sorted(k, reverse=True))}" + (f" --allow {','.join(sorted(a))}" if a else "")
            for look, (b, k, a) in sorted(todo.items())]


def say(it, found, out):
    scene = it["scene"]
    print(f"{scene['phone']}, {scene['when']}, build {name_of(scene)}")
    print("held against: " + ("; ".join(found["against"]) or "nothing, no movement was measured under these conditions before"))
    for what, title in (("worse", "WORSE, both times it was played"), ("suspects", "perhaps worse, play again to know"),
                        ("still", "did not happen, or drew next to nothing"), ("better", "better")):
        if found[what]:
            print(f"\n{title} ({len(found[what])})")
            for row in found[what]:
                print("  " + (words(row) if "numbers" in row else called(row["key"])))
    print(f"\nthe same: {len(found['same'])} movements")
    if found["new"]:
        print(f"measured for the first time, and good from now on: {len(found['new'])}")
    if found["unseen"]:
        print(f"never drew enough to be measured: {', '.join(sorted({called(row['key']) for row in found['unseen']}))}")
    for why, n in collections.Counter(row["why"] for row in found["unlike"]).most_common():
        print(f"no verdict for {n}, and good from now on under the new conditions: {why}")
    if it["hot"]:
        print("left out, the phone was hot: " + ", ".join(it["hot"]))
    if found["suspects"]:
        print("\nTo play those again, with the phone's owner asked first:")
        print("\n".join("  " + c for c in commands(found["suspects"], scene["phone"], out)))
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
            print(f"{x['scene']['phone']:6s} {x['scene']['when']}  {len(x['flows'])} movements, {len(x['good'])} count as good  build {name_of(x['scene'])}")
        return 0
    if not o.out:
        ask.error("which OUTDIR?")
    it = read(o.out, o.phone, o.build)
    again = None
    if (o.out / "again" / "results.json").exists():
        again = read(o.out / "again", o.phone, o.build)
        if again["scene"].get("build") != it["scene"].get("build"):
            sys.exit("OUTDIR/again was played with another build, so it says nothing about this one")
        # What was played again under other conditions does not count as having been played again.
        again["flows"] = {k: v for k, v in again["flows"].items() if k in it["flows"] and not differs(again, it, k, v, it["flows"][k])}
    file = HISTORY / it["scene"]["phone"] / (re.sub(r"\D+", "-", it["scene"]["when"]) + ".json")
    before = json.loads(file.read_text()) if file.exists() else {}
    found = compare(it, again, [p for f, p in remembered(it["scene"]["phone"]) if f != file])
    told = io.StringIO()
    with contextlib.redirect_stdout(told):
        say(it, found, o.out)
    print(told.getvalue(), end="")
    if not o.show:
        fresh = [row["key"] for row in found["new"] + found["unlike"]]
        it["good"] = sorted(it["flows"]) if o.good else sorted(set(before.get("good", [])) | set(fresh))
        it["scene"].setdefault("name", before.get("scene", {}).get("name", ""))
        for key, second in (again or {"flows": {}})["flows"].items():
            it["flows"][key]["rounds"] += second["rounds"]
            it["flows"][key]["faults"] += second["faults"]
        file.parent.mkdir(parents=True, exist_ok=True)
        file.write_text(json.dumps(it))
        (o.out / "compare.txt").write_text(told.getvalue())  # report.py shows it
    if found["worse"]:
        return 1
    if found["suspects"]:
        return 3
    return 0 if found["same"] or found["better"] else 2


if __name__ == "__main__":
    sys.exit(main())
