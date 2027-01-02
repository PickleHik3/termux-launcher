"""Tests for the rules of motion/measure.py, the catalogue of motion/flows.py and what motion/run.py makes of both.
Run: python3 -m unittest scripts/test_motion_measure.py (no trace or device needed; the film's rules need numpy)."""
import json
import math
import os
import pathlib
import re
import sys
import tempfile
import unittest

sys.path.insert(0, os.path.join(os.path.dirname(os.path.abspath(__file__)), "motion"))
import flows  # noqa: E402
import measure  # noqa: E402
import run  # noqa: E402

PERIOD = 11.1


def spring(frames=60, travel=900.0, rest=12):
    """A motion that starts at full speed and eases into its place, as the launcher's do."""
    way = [travel * (1 - math.exp(-.22 * i) * (1 + .22 * i)) for i in range(frames)]
    return [0.0] * 5 + way + [travel] * rest


def clock(values):
    return [i * PERIOD for i in range(len(values))]


def kinds(values, times=None, **kw):
    return [k for k, *_ in measure.jumps(times or clock(values), values, PERIOD, **kw)]


class JumpsTest(unittest.TestCase):
    def test_a_spring_is_clean(self):
        self.assertEqual(kinds(spring()), [])

    def test_a_spring_that_overshoots_is_clean(self):
        way = [900 * (1 - math.exp(-.2 * i) * math.cos(.25 * i)) for i in range(50)]
        self.assertEqual(kinds([0.0] * 4 + way), [])

    def test_a_frame_too_far_is_a_hop(self):
        v = spring()
        v[22:] = [x + 90 for x in v[22:]]
        self.assertIn("hop", kinds(v))

    def test_a_frame_back_is_seen(self):
        v = [i * 20.0 for i in range(30)]
        v[15] -= 32
        self.assertIn("back", kinds(v))

    def test_all_in_one_frame_is_a_cut(self):
        self.assertEqual(kinds([0.0] * 10 + [300.0] * 10), ["cut"])

    def test_a_snap_at_the_end(self):
        v = spring()
        v[25:] = [900.0] * len(v[25:])
        self.assertIn("landing", kinds(v))

    def test_a_small_move_after_landing(self):
        v = spring(rest=30)
        v[85:] = [x + 4 for x in v[85:]]
        self.assertEqual(kinds(v), ["late"])

    def test_a_missed_refresh_in_an_even_motion_is_no_jump(self):
        v, t = [i * 20.0 for i in range(30)], clock(range(30))
        del v[14], t[14]
        self.assertEqual(kinds(v, t), [])

    def test_a_finger_may_change_the_speed_at_once(self):
        v = [0.0] * 3 + [i * 4.0 for i in range(10)] + [36 + i * 60.0 for i in range(1, 10)]
        self.assertEqual(kinds(v, finger=[12 * PERIOD]), [])

    def test_when_the_finger_turned_and_let_go(self):
        steps = ["down {a} {b}", "move {c} {d} 300", "move {a} {b} 200 flat", "up", "wait 900", "swipe 1 2 3 4 120", "wait 50"]
        self.assertEqual(measure.fingers(steps, 1000), [1000, 1000, 1300, 1300, 1500, 1500, 2400, 2520])

    def test_a_blink(self):
        self.assertEqual([k for k, *_ in measure.blinks(clock(range(9)), [1, 1, 1, 0, 0, 1, 1, 1, 1])], ["blink"])
        self.assertEqual(measure.blinks(clock(range(9)), [1, 1, 1, 0, 0, 0, 0, 0, 0]), [])

    def test_a_pop_in_a_fade(self):
        self.assertEqual([k for k, *_ in measure.pops(clock(range(8)), [0, .05, .1, .15, .2, .95, 1, 1], PERIOD)], ["pop"])
        self.assertEqual(measure.pops(clock(range(8)), [0, .2, .4, .6, .8, 1, 1, 1], PERIOD), [])


class MissedTest(unittest.TestCase):
    def test_refreshes_missed_in_a_motion_and_rests_that_are_none(self):
        p = [i * PERIOD for i in range(20)]
        late = p[:10] + [x + 2 * PERIOD for x in p[10:]]
        n, when, worst, *_ = measure.missed(late + [late[-1] + 900, late[-1] + 911.1], [], PERIOD)
        self.assertEqual(n, 2)
        self.assertAlmostEqual(worst, 3 * PERIOD, places=3)

    def test_a_long_stall_with_somebody_at_work_counts(self):
        n, *_ = measure.missed([0, PERIOD, PERIOD + 300], [(PERIOD + 5, PERIOD + 290)], PERIOD)
        self.assertEqual(n, 26)

    def test_refreshes_with_nothing_to_draw_are_counted_apart(self):
        # Every frame is on the screen two refreshes after the launcher began it. The one after the landing began late.
        shown = [i * PERIOD for i in range(10)] + [9 * PERIOD + 100]
        began = [x - 2 * PERIOD for x in shown]
        busy = [(x, x + 4) for x in began]
        n, _, worst, _, idle = measure.missed(shown, busy, PERIOD, began)
        self.assertEqual(n, 0)
        self.assertEqual(idle, 8)
        # The same gap with the main thread at work all along.
        n, *_, idle = measure.missed(shown, busy[:-1] + [(began[-2], began[-1] + 4)], PERIOD, began)
        self.assertEqual((n, idle), (8, 0))


class RestTest(unittest.TestCase):
    def test_a_flow_that_ends_still_drawing_is_named(self):
        found = [("ends", 1, 0, 1000), ("goes-on", 1, 1000, 2000), ("cursor", 1, 2000, 3000)]
        drawn = [x * PERIOD for x in range(int(600 / PERIOD))] + [1000 + x * PERIOD for x in range(int(1000 / PERIOD))] + [2100, 2750, 2850]
        out = measure.drawing_at_rest(found, drawn)
        self.assertEqual(list(out), ["goes-on"])
        self.assertAlmostEqual(out["goes-on"], 300 / PERIOD, delta=2)


class FilmTest(unittest.TestCase):
    def setUp(self):
        try:
            import numpy
        except ImportError:
            self.skipTest("numpy is not here")
        self.np = numpy

    def film(self, n=20):
        return self.np.full((n, 48, 24), 60, self.np.uint8)

    def test_a_flash_a_cut_and_a_still_picture(self):
        still = self.film()
        self.assertEqual(measure.film_faults(clock(still), still), [])
        flash = self.film()
        flash[9, :16] = 200
        self.assertIn("flash", [f[0] for f in measure.film_faults(clock(flash), flash)])
        # A bright thing that goes past, as a clock on a page that is swiped away.
        past = self.film()
        for i in range(20):
            past[i, 2 * i:2 * i + 6] = 220
        self.assertNotIn("flash", [f[0] for f in measure.film_faults(clock(past), past)])
        cut = self.film()
        cut[9:] = 120
        self.assertEqual([f[0] for f in measure.film_faults(clock(cut), cut)], ["cut"])


class CatalogueTest(unittest.TestCase):
    def test_everything_that_animates_is_played_or_left_out_for_a_reason(self):
        _, _, _, missing, gone = flows.coverage()
        self.assertEqual(missing, [], "say in scripts/motion/flows.py which batch plays these, or why none does")
        self.assertEqual(gone, [], "scripts/motion/flows.py names files that are gone")

    def test_every_batch_ends_its_steps_with_a_wait(self):
        for name in flows.BATCHES:
            for flow, steps in flows.flows_of(name):
                self.assertTrue(steps and steps[-1].startswith("wait "), f"{name}: {flow}")


class PlayerTest(unittest.TestCase):
    SCREEN = [("Dock", "control_bar", "", (21, 1873, 1059, 2188)), ("Home page 1 of 2", "", "clickable,selected", (236, 2066, 434, 2174)),
              ("Home page 2 of 2", "", "clickable", (436, 2066, 634, 2174)), ("Search", "", "clickable,long-clickable", (743, 2067, 845, 2172)),
              ("Files", "", "clickable,long-clickable", (540, 1910, 700, 2036)), ("Alphabet", "", "", (1000, 300, 1080, 1700)),
              ("Clock, 11:23 PM", "", "clickable", (556, 100, 1054, 783))]

    def player(self, name):
        it = run.Pass.__new__(run.Pass)
        it.width, it.height, it.dp, it.spare, it.strip = 1080, 2340, 2.625, 3, None
        every = {p: (10, 20) for b in flows.BATCHES.values() for p in re.findall(r"\{((?:home|ws|wskb)\.[^}]+)\}", b["steps"])}
        return it.script(name, 2, {"named": every, "left": 100, "right": 900, "centre": 540, "mid": 1000, "low": 1500, "high": 500, "keyboard.type": "docked", "last": "2"})

    def test_places_are_found_by_name(self):
        at = run.home_points(self.SCREEN, 1080, 2340, 2.625)
        self.assertEqual(at["home.page2"], (535, 2120))
        self.assertEqual(at["home.letters.mid"], (1040, 1000))
        self.assertEqual(at["home.letters.left"][0], at["home.letters.right"][0])
        x, y = at["home.empty"]
        for _, _, flags, (left, top, right, bottom) in self.SCREEN:
            self.assertFalse("clickable" in flags and left <= x <= right and top <= y <= bottom)

    def test_a_finger_that_sweeps_across_home_goes_down_on_nothing_of_the_owner_s(self):
        list_of_notes = ("Notifications", "", "", (30, 800, 1050, 1300))
        for second in ([], [list_of_notes]):
            at = run.home_points(self.SCREEN, 1080, 2340, 2.625, second)
            for point in ("home.free.left", "home.free.right"):
                x, y = at[point]
                for _, _, _, (left, top, right, bottom) in [*self.SCREEN[1:], *second]:
                    self.assertFalse(left <= x <= right and top <= y <= bottom, (point, at[point]))
        # A list as tall as the page leaves no room, and then the batch is left out.
        full = run.home_points([*self.SCREEN, ("Notifications", "", "", (30, 100, 1050, 1860))], 1080, 2340, 2.625)
        self.assertNotIn("home.free.left", full)

    def test_a_handle_in_android_s_gesture_area_is_not_pulled(self):
        foot = [("Keyboard", "", "clickable", (900, 2100, 1040, 2200)), ("", "ws_bottom", "", (0, 2270, 1080, 2340))]
        self.assertNotIn("ws.handle", run.workspace_points(foot, "ws.", 2340, 2.625, 2260))

    def test_a_place_that_is_not_there_leaves_the_batch_out(self):
        with self.assertRaises(run.Skip):
            run.fill("tap {home.page2}", {"named": {}})

    def test_every_batch_makes_a_script_with_a_mark_for_each_flow_and_round(self):
        for name in flows.BATCHES:
            lines = [line for channel, part in self.player(name) if channel != "look" for line in part]
            marks = [line.split()[1] for line in lines if line.startswith(("mark ", "m "))]
            wanted = [f"{flow}#{turn}" for turn in (1, 2) for flow, _ in flows.flows_of(name)]
            self.assertEqual([m for m in marks if m != "end#0"], wanted, name)
            self.assertEqual(marks[-1], "end#0", name)
            self.assertFalse([line for line in lines if re.search(r"(?<!\$)\{[\w.]+\}", line)], name)

    def test_a_finger_comes_down_in_the_first_round_only_after_a_look(self):
        for name, batch in flows.BATCHES.items():
            if batch.get("asks") == "leave":
                continue
            looked, seen = None, 0
            for channel, lines in self.player(name):
                if channel == "look":
                    looked, seen = lines[0], seen + 1
                    continue
                for line in lines:
                    flow, _, turn = line.split()[1].partition("#") if line.startswith(("mark ", "m ")) else ("", "", "")
                    first = flow == flows.flows_of(name)[0][0]
                    # The very first was seen when its places were read.
                    if run.named(dict(flows.flows_of(name)).get(flow, [])) and (first if turn == "2" else not first):
                        self.assertEqual(looked, flow, name)
            self.assertLessEqual(seen, len(flows.flows_of(name)))

    def test_a_sweep_is_planned_with_every_home_page_in_view(self):
        it = run.Pass.__new__(run.Pass)
        it.width, it.height, it.dp, it.spare, it.home_pages, it.points, it.strip = 1080, 2340, 2.625, 3, 3, {}, None
        went = []
        first = [(d, i, "clickable,selected" if d.startswith("Home page 1") else f, b) for d, i, f, b in self.SCREEN if not d.startswith("Clock")]
        pages = {"1": [], "2": [], "3": [("Notifications", "", "", (30, 800, 1050, 1300))]}
        it.phone = type("Phone", (), dict(
            in_front=lambda _: True, nodes=lambda _: first + pages[went[-1] if went else "1"],
            termux=lambda _, script, **k: went.extend(re.findall(r"go home:(\d)", script)) or ""))()
        x, y = it.seen("home.")["home.free.left"]
        self.assertFalse(800 <= y <= 1300, y)
        self.assertEqual(went, ["2", "3", "1"])

    def test_the_way_to_a_workspace_follows_where_the_workspaces_lie(self):
        it = run.Pass.__new__(run.Pass)
        for own, look, wanted in (("below", "own", "home-workspace"), ("beside", "own", "home-workspace-beside"),
                                  ("below", "workspaces-beside", "home-workspace-beside")):
            it.settings = lambda own=own: {"workspaces.place": own}
            self.assertEqual(it.played("home-workspace", look), wanted)

    def test_only_home_pages_that_were_looked_at_are_swept(self):
        it = run.Pass.__new__(run.Pass)
        for front, good in (("Home page 1", True), ("Home page 2", True), ("Home page 3", False), ("Home page 12", False), ("Workspace 1", False)):
            it.phone = type("Phone", (), dict(termux=lambda _, script, **k: json.dumps({"places": {"front": front}})))()
            self.assertEqual(it.wrong(["swipe {home.free.left} {home.free.right} 120"], {}, "home:1") == "", good, front)

    def test_a_movement_that_ended_elsewhere_stops_the_batch(self):
        it = run.Pass.__new__(run.Pass)
        it.spare, it.dp, it.home_pages = 3, 2.625, 1
        sent = []
        it.phone = type("Phone", (), dict(
            termux=lambda _, script, **k: '{"places": {"front": "Home page 1"}}',
            play=lambda _, lines: sent.append(lines) or ""))()
        it.script = lambda *a: [("touch", ["tap 1 1"]), ("look", ["next", "swipe {ws.dock} {ws.dock.down} 120"]), ("touch", ["tap 2 2"])]
        with self.assertRaises(run.Skip):
            it.play("keyboard", 1, {"named": {"ws.dock": (1, 1)}})
        self.assertEqual(sent, [["tap 1 1"]])

    def test_a_tap_goes_only_to_a_button_that_is_still_there(self):
        it = run.Pass.__new__(run.Pass)
        it.spare, it.dp, it.home_pages = 3, 2.625, 1
        it.phone = type("Phone", (), dict(termux=lambda _, script, **k: '{"places": {"front": "Workspace 3"}}'))()
        at = {"named": {"ws.keyboard": (900, 2000)}}
        for now, good in (({"ws.keyboard": (905, 2003)}, True), ({"ws.keyboard": (300, 2000)}, False), ({}, False)):
            it.seen = lambda prefix, now=now: now
            self.assertEqual(it.wrong(["tap {ws.keyboard}"], at, "workspace:3") == "", good)


class EndTest(unittest.TestCase):
    """What the pass changed goes back, also when somebody else has the phone by then."""

    class Phone:
        def __init__(self, lease):
            self.lease, self.did, self.putting_back = lease, [], False
            self.launcher = {f"some.setting{i}": "1" for i in range(60)} | {"look": "frost"}
            self.own = {"stay_on_while_plugged_in": "15", "accelerometer_rotation": "0", "user_rotation": "1"}

        def take(self, *_):
            if not self.lease:
                raise run.Stop("leased by somebody else")

        def shell(self, command, **_):
            self.did.append("phone")
            if not self.lease:
                return ""
            for name, v in re.findall(r"settings put \w+ (\w+) (\S+?)(?:;|$)", command):
                self.own[name] = v
            return "\n".join(self.own[name] for name in re.findall(r"settings get \w+ (\w+)", command))

        def termux(self, script, **_):
            self.did.append("script stopped" if "motion-shell" in script else "launcher")
            for k, v in re.findall(r"config set (\S+) (\S+)", script):
                self.launcher[k] = v
            return "\n".join(f"{k} = {v}" for k, v in self.launcher.items())

    def end(self, lease):
        phone = self.Phone(lease)
        with tempfile.TemporaryDirectory() as out:
            it = run.Pass(phone, pathlib.Path(out))
            (it.out / "settings.tsv").write_text("".join(f"{k}\t{v}\n" for k, v in phone.launcher.items()))
            (it.out / "phone.tsv").write_text("global\tstay_on_while_plugged_in\t7\nsystem\taccelerometer_rotation\t1\nsystem\tuser_rotation\t0\n")
            phone.launcher["look"] = "prism"
            left = it.finish()
            return phone, left, {p.name for p in it.out.iterdir()}

    def test_an_ordinary_end_puts_all_of_it_back(self):
        phone, left, files = self.end(lease=True)
        self.assertEqual(left, [])
        self.assertEqual(phone.launcher["look"], "frost")
        self.assertEqual(phone.own, {"stay_on_while_plugged_in": "7", "accelerometer_rotation": "1", "user_rotation": "0"})
        self.assertEqual(files, {"settings-before.tsv"})
        self.assertEqual(phone.did[0], "script stopped")

    def test_what_could_not_go_back_is_named_and_kept_for_later(self):
        phone, left, files = self.end(lease=False)
        self.assertEqual(phone.launcher["look"], "frost")
        self.assertEqual(len(left), 2, left)
        self.assertIn("phone.tsv", files)


if __name__ == "__main__":
    unittest.main()
