"""Tests for the rules of motion/compare.py: what counts as worse, and what may be held against what.
Run: python3 -m unittest scripts/test_motion_compare.py (no trace or device needed)."""
import contextlib
import copy
import io
import json
import os
import pathlib
import shutil
import sys
import tempfile
import unittest
from unittest import mock

sys.path.insert(0, os.path.join(os.path.dirname(os.path.abspath(__file__)), "motion"))
import compare  # noqa: E402
import flows  # noqa: E402
import run  # noqa: E402

PERIOD = 11.1


def rounds(*shares, worst=33, first=22, main=10, render=12):
    """Rounds of 50 refreshes with these shares of late frames."""
    return [dict(round=i, frames=50 - s // 2, missed=s // 2, worst=worst, first=first, main=main, render=render, rest=0)
            for i, s in enumerate(shares, 1)]


def fault(kind="hop", view="Dock", at=300):
    return dict(round=1, source="place", kind=kind, axis="y", at=at, size=90, view=view, words="jumps on its way", others=0, shown=4.0)


class RuleTest(unittest.TestCase):
    def judge(self, good, new):
        return compare.judge([compare.numbers(r) for r in good], [compare.numbers(r) for r in new], PERIOD)

    def test_rounds_that_differ_as_much_as_before_are_the_same(self):
        self.assertEqual(self.judge(rounds(6, 20, 10, 24, 12), rounds(22, 8, 24, 20, 14)), ({}, {}))

    def test_one_bad_round_is_not_worse(self):
        self.assertEqual(self.judge(rounds(4, 6, 4, 8, 6), rounds(6, 4, 40, 6, 42)), ({}, {}))

    def test_a_movement_of_few_rounds_needs_them_all(self):
        good = rounds(4, 6, 8)
        self.assertEqual(self.judge(good, rounds(20, 24, 8)), ({}, {}))
        self.assertIn("share", self.judge(good, rounds(20, 24, 22))[0])

    def test_most_rounds_beyond_all_of_before_are_worse_and_the_other_way_round_better(self):
        good, bad = rounds(4, 6, 4, 8, 6), rounds(20, 24, 22, 6, 26)
        self.assertEqual(self.judge(good, bad)[0], {"share": (6, 22)})
        self.assertEqual(self.judge(bad, rounds(2, 4, 4, 2, 4))[1], {"share": (22, 4)})

    def test_what_nobody_could_notice_is_the_same(self):
        self.assertEqual(self.judge(rounds(0, 0, 0, 0, 0, main=3), rounds(2, 2, 2, 2, 2, main=4.5)), ({}, {}))

    def test_one_late_frame_of_a_short_movement_is_not_worse(self):
        short = lambda missed: [dict(frames=5, missed=missed, worst=22, first=20, main=5, render=5, rest=0)] * 3
        self.assertEqual(self.judge(short(0), short(1)), ({}, {}))

    def test_two_rounds_say_nothing(self):
        self.assertEqual(self.judge(rounds(4, 4), rounds(40, 40, 40)), ({}, {}))

    def test_a_fault_is_known_by_its_view_or_its_moment(self):
        self.assertEqual(compare.new_faults([fault()], [fault(at=900), fault(view="Keys", at=350)]), [])
        self.assertEqual(len(compare.new_faults([fault()], [fault(view="Keys", at=900), fault(kind="flash")])), 2)


class PassTest(unittest.TestCase):
    """Whole passes, from the files that run.py and measure.py leave, through the command."""

    def setUp(self):
        self.dir = tempfile.TemporaryDirectory()
        self.addCleanup(self.dir.cleanup)
        self.root = pathlib.Path(self.dir.name)
        self.n = 0
        patch = mock.patch.object(compare, "HISTORY", self.root / "history")
        patch.start()
        self.addCleanup(patch.stop)

    def write(self, out, shares, faults=(), build="aaa", hot=(), kinds=("time", "film"), still=(), periods=(PERIOD, PERIOD), **scene):
        out.mkdir(parents=True)
        self.n += 1
        kept = dict(phone="pong", when=f"2027-01-02 10:{self.n:02d}", build=build, version="2.0.0", home_pages=2, wallpaper="1 2",
                    widgets="3 4", settings={"look": "frost", "sound.enabled": "true"})
        (out / "scene.json").write_text(json.dumps({**kept, **scene}))
        about = lambda kind: f"steps {json.dumps(flows.prints('keyboard'))}\nThermal Status: {2 if kind in hot else 0}\n"
        found = dict(time={"keyboard-open": rounds(*shares)}, film={"keyboard-open": list(faults)} if faults else {})
        (out / "results.json").write_text(json.dumps([
            dict(batch="keyboard", look="own", state="", kind=kind, period=period, about=about(kind), still=list(still), flows=found[kind])
            for kind, period in zip(("time", "film"), periods) if kind in kinds]))
        return out

    def run_it(self, out, *more):
        said = io.StringIO()
        with mock.patch.object(sys, "argv", ["compare.py", str(out), *more]), contextlib.redirect_stdout(said):
            code = compare.main()
        return code, said.getvalue()

    def passed(self, *args, **kw):
        return self.run_it(self.write(self.root / f"pass{self.n}", *args, **kw))

    def test_the_first_pass_is_good_and_the_next_is_held_against_it(self):
        self.assertEqual(self.passed((4, 6, 4, 8, 6))[0], 2)
        code, said = self.passed((6, 6, 4, 4, 8), build="bbb")
        self.assertEqual(code, 0)
        self.assertIn("2027-01-02 10:01", said)

    def test_worse_is_said_only_after_it_was_played_again(self):
        self.passed((4, 6, 4, 8, 6))
        out = self.write(self.root / "slow", (20, 24, 22, 26, 20), build="bbb")
        code, said = self.run_it(out)
        self.assertEqual(code, 3)
        self.assertIn("run.py pong", said)
        self.assertIn("--only '^(keyboard)$' --kind time", said)
        self.write(out / "again", (20, 22, 22, 26, 20), build="bbb")
        code, said = self.run_it(out)
        self.assertEqual(code, 1)
        self.assertIn("keyboard open: late frames 6 → 22 %", said)

    def test_a_suspect_that_does_not_come_back_is_let_go(self):
        self.passed((4, 6, 4, 8, 6))
        out = self.write(self.root / "slow", (20, 24, 22, 26, 20), build="bbb")
        self.write(out / "again", (4, 6, 6, 4, 8), build="bbb")
        self.assertEqual(self.run_it(out)[0], 0)

    def test_a_slow_pass_does_not_become_what_the_next_is_held_against(self):
        self.passed((4, 6, 4, 8, 6))
        self.assertEqual(self.passed((20, 24, 22, 26, 20), build="bbb")[0], 3)
        self.assertEqual(self.passed((20, 24, 22, 26, 20), build="ccc")[0], 3)

    def test_a_pass_that_is_called_good_is(self):
        self.passed((4, 6, 4, 8, 6))
        out = self.write(self.root / "slow", (20, 24, 22, 26, 20), build="bbb")
        self.run_it(out, "--good")
        self.assertEqual(self.passed((20, 24, 22, 26, 20), build="ccc")[0], 0)

    def test_a_new_jump_must_show_twice_too(self):
        self.passed((4, 6, 4, 8, 6))
        out = self.write(self.root / "jumps", (4, 6, 4, 8, 6), [fault()], build="bbb")
        code, said = self.run_it(out)
        self.assertEqual(code, 3)
        self.assertIn("--kind film", said)
        self.write(out / "again", (4, 6, 4, 8, 6), [fault(at=310)], build="bbb", kinds=["film"])
        self.assertEqual(self.run_it(out)[0], 1)
        # Played again for its numbers alone, a jump is still open.
        shutil.rmtree(out / "again")
        self.write(out / "again", (4, 6, 4, 8, 6), build="bbb", kinds=["time"])
        self.assertEqual(self.run_it(out)[0], 3)

    def test_what_the_good_pass_lacks_is_never_called_the_same(self):
        bad = dict(shares=(60, 64, 62, 60, 66), faults=[fault()], build="bbb")
        for lacking, first in (("time", dict(hot=["time"])), ("time", dict(kinds=["film"])), ("film", dict(kinds=["time"]))):
            with self.subTest(first), mock.patch.object(compare, "HISTORY", self.root / f"history{self.n}"):
                self.passed((4, 6, 4, 8, 6), **first)
                code, said = self.passed(**dict(bad, kinds=[lacking]))
                self.assertEqual(code, 2, said)
                self.assertIn("good from now on: " + ("1 timed" if lacking == "time" else "3 filmed"), said)
                # And the other kind is still held against the first pass.
                self.assertEqual(self.passed(**bad)[0], 3)

    def test_each_kind_of_run_has_its_own_refresh_rate(self):
        self.passed((4, 6, 4, 8, 6))
        code, said = self.passed((4, 6, 4, 8, 6), periods=(8.33, PERIOD))
        self.assertIn("every 11.1 ms then and every 8.33 ms now", said)
        self.assertEqual(code, 0)

    def test_a_second_play_that_does_not_count_is_said(self):
        self.passed((4, 6, 4, 8, 6))
        slow = dict(shares=(20, 24, 22, 26, 20), build="bbb")
        for more, words in ((dict(hot=["time"]), "again/keyboard.own.time"), (dict(wallpaper="9 9"), "another wallpaper")):
            out = self.write(self.root / f"slow{self.n}", **slow)
            self.write(out / "again", **slow, **more)
            code, said = self.run_it(out)
            self.assertEqual(code, 3)
            self.assertIn(words, said)
            self.assertIn("elete", said)

    def test_another_edition_is_another_app(self):
        self.passed((4, 6, 4, 8, 6))
        out = self.write(self.root / "other", (4, 6, 4, 8, 6), package="io.trmx.tl")
        self.assertEqual(self.run_it(out)[0], 2)
        self.assertIn("PKG=io.trmx.tl python3", self.run_it(self.write(self.root / "slow", (20, 24, 22, 26, 20), package="io.trmx.tl"))[1])

    def test_other_settings_give_no_verdict_and_a_good_one_of_their_own(self):
        self.passed((4, 6, 4, 8, 6))
        prism = dict(settings={"look": "prism", "sound.enabled": "true"})
        code, said = self.passed((20, 24, 22, 26, 20), build="bbb", **prism)
        self.assertEqual(code, 2)
        self.assertIn("look was frost, is prism", said)
        self.assertEqual(self.passed((20, 24, 22, 26, 20), build="ccc", **prism)[0], 0)
        self.assertEqual(self.passed((20, 24, 22, 26, 20), build="ccc")[0], 3)

    def test_what_cannot_change_a_movement_does_not_part_two_passes(self):
        self.passed((4, 6, 4, 8, 6))
        self.assertEqual(self.passed((4, 6, 4, 8, 6), settings={"look": "frost", "sound.enabled": "false", "bar.new": "1"})[0], 0)
        # The keyboard plays on a Workspace of its own: what stands on Home is nothing to it. The wallpaper is behind everything.
        self.assertEqual(self.passed((4, 6, 4, 8, 6), widgets="9 9")[0], 0)
        self.assertEqual(self.passed((4, 6, 4, 8, 6), wallpaper="9 9")[0], 2)

    def test_a_hot_phone_s_runs_are_left_out(self):
        self.passed((4, 6, 4, 8, 6))
        code, said = self.passed((40, 40, 40, 40, 40), build="bbb", hot=["time", "film"])
        self.assertEqual(code, 2)
        self.assertIn("the phone was hot", said)

    def test_to_show_is_not_to_remember(self):
        self.run_it(self.write(self.root / "one", (4, 6, 4, 8, 6)), "--show")
        self.assertEqual(self.passed((20, 24, 22, 26, 20), build="bbb")[0], 2)

    def test_a_movement_that_does_not_happen_any_more(self):
        self.passed((4, 6, 4, 8, 6))
        none = dict(shares=(0, 0, 0, 0, 0), build="bbb", still=["keyboard-open"])
        out = self.write(self.root / "missed", **none)
        code, said = self.run_it(out)
        self.assertEqual(code, 3)
        self.assertIn("keyboard open: did not happen", said)
        self.write(out / "again", **none)
        self.assertEqual(self.run_it(out)[0], 1)
        shutil.rmtree(out / "again")
        self.write(out / "again", (4, 6, 4, 8, 6), build="bbb")
        self.assertEqual(self.run_it(out)[0], 0)

    def test_a_movement_that_was_slow_once_and_did_not_happen_once_can_be_cleared(self):
        self.passed((4, 6, 4, 8, 6))
        out = self.write(self.root / "slow", (20, 24, 22, 26, 20), build="bbb")
        self.write(out / "again", (0, 0, 0, 0, 0), build="bbb", still=["keyboard-open"])
        code, said = self.run_it(out)
        self.assertEqual(code, 3)
        self.assertIn("delete their folders", said)

    def test_what_is_never_filmed_is_not_counted_as_filmed(self):
        private = [f for b in flows.BATCHES for f in flows.prints(b) if flows.private(f)]
        batch = next(b for b in flows.BATCHES if private[0] in flows.prints(b))
        out = self.write(self.root / "one", (4, 6, 4))
        results = json.loads((out / "results.json").read_text())
        results[1].update(batch=batch, about=f"steps {json.dumps(flows.prints(batch))}", flows={})
        (out / "results.json").write_text(json.dumps(results))
        kept = compare.read(out)["flows"]
        self.assertFalse([k for k in kept if flows.private(k.split("|")[1])])

    def test_what_did_not_happen_is_never_the_good_one(self):
        self.passed((4, 6, 4, 8, 6))
        self.run_it(self.write(self.root / "missed", (0, 0, 0, 0, 0), build="bbb", still=["keyboard-open"]), "--good")
        code, said = self.passed((6, 6, 4, 4, 8), build="ccc")
        self.assertEqual(code, 0)
        self.assertNotIn("first time", said)

    def test_the_print_of_a_movement_follows_its_steps(self):
        before = flows.prints("keyboard")
        changed = copy.deepcopy(flows.BATCHES)
        changed["keyboard"]["steps"] = changed["keyboard"]["steps"].replace("wait 130", "wait 90")
        with mock.patch.object(flows, "BATCHES", changed):
            now = flows.prints("keyboard")
        self.assertEqual([f for f in before if before[f] != now[f]], ["keyboard-turned-round"])


class SceneTest(unittest.TestCase):
    """What run.py notes of a pass, with a phone that only answers."""

    def setUp(self):
        self.dir = tempfile.TemporaryDirectory()
        self.addCleanup(self.dir.cleanup)
        self.out = pathlib.Path(self.dir.name)
        self.build, self.now = "0123456789ab", {"look": "frost", "glass.live_blur": "true"}

    def note(self):
        it = run.Pass.__new__(run.Pass)
        it.out, it.home_pages, it.settings = self.out, 2, lambda: self.now
        it.phone = type("Phone", (), dict(name="pong", shell=lambda _, command: f"A065\n{self.build}\n    versionName=2.0.0\n",
                                          termux=lambda _, script, **k: "wallpaper 1 2\nwidgets 3 4\n"))()
        it.scene()

    def test_it_is_written_once_and_the_pass_may_go_on(self):
        self.note()
        before = (self.out / "scene.json").read_text()
        self.assertEqual({k: json.loads(before)[k] for k in ("phone", "build", "version", "wallpaper")},
                         dict(phone="pong", build="0123456789ab", version="2.0.0", wallpaper="1 2"))
        self.now["new.setting"] = "1"
        self.note()
        self.assertEqual((self.out / "scene.json").read_text(), before)

    def test_a_pass_does_not_go_on_with_another_build_or_other_settings(self):
        self.note()
        before = (self.out / "scene.json").read_text()
        for change in (lambda: setattr(self, "build", "ba9876543210"), lambda: self.now.update(look="prism")):
            kept = self.build, dict(self.now)
            change()
            with self.assertRaises(run.Stop):
                self.note()
            self.build, self.now = kept
        self.assertEqual((self.out / "scene.json").read_text(), before)

    def test_runs_of_a_build_nobody_noted_are_not_given_this_one(self):
        (self.out / "drawer.own.time").mkdir()
        (self.out / "drawer.own.time" / "about.txt").write_text("batch drawer\n")
        with self.assertRaises(run.Stop):
            self.note()

    def test_a_phone_that_does_not_name_its_build_stops_the_pass(self):
        self.build = ""
        with self.assertRaises(run.Stop):
            self.note()


if __name__ == "__main__":
    unittest.main()
