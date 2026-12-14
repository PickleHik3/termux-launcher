"""Tests for the pure parts of perf-heavy-mix-report.py and the runner's scenario parser.
Run: python3 -m unittest scripts/test_perf_heavy_mix_report.py (no trace or device needed)."""
import importlib.util
import os
import subprocess
import unittest

HERE = os.path.dirname(os.path.abspath(__file__))
spec = importlib.util.spec_from_file_location("report", os.path.join(HERE, "perf-heavy-mix-report.py"))
report = importlib.util.module_from_spec(spec)
spec.loader.exec_module(report)

MS = 1_000_000


class SplitBusyTest(unittest.TestCase):
    def test_nested_sections_are_not_double_counted(self):
        # doFrame 10 ms holds Terminal.render 6 ms, which holds Kitty.draw 2 ms; a 3 ms
        # Terminal.append sits alone at the top level.
        rows = [
            (1, None, "Choreographer#doFrame 42", 10 * MS),
            (2, 1, "Terminal.render", 6 * MS),
            (3, 2, "Kitty.draw", 2 * MS),
            (4, 1, "traversal", 1 * MS),
            (5, None, "Terminal.append", 3 * MS),
        ]
        t = report.split_busy(rows)
        self.assertEqual(t["busy"], 13 * MS)
        self.assertEqual(t["Kitty.draw"], 2 * MS)
        self.assertEqual(t["Terminal.render"], 4 * MS)
        self.assertEqual(t[report.DO_FRAME], 4 * MS)  # 10 - 6
        self.assertEqual(t["Terminal.append"], 3 * MS)
        self.assertEqual(t["rest"], 0)
        # busy = every bucket plus rest
        self.assertEqual(sum(t[b] for b in report.BUCKETS) + t["rest"], t["busy"])

    def test_file_read_is_taken_out_of_append(self):
        t = report.split_busy([(1, None, "Terminal.append", 5 * MS), (2, 1, "Kitty.fileRead", 3 * MS)])
        self.assertEqual((t["Terminal.append"], t["Kitty.fileRead"], t["rest"]), (2 * MS, 3 * MS, 0))

    def test_rest_is_untracked_top_level_time(self):
        t = report.split_busy([(1, None, "binder", 5 * MS), (2, None, "Terminal.mirror", MS)])
        self.assertEqual(t["rest"], 5 * MS)
        self.assertEqual(t["Terminal.mirror"], MS)

    def test_empty(self):
        t = report.split_busy([])
        self.assertEqual(t["busy"], 0)
        self.assertEqual(t["rest"], 0)


class ArithmeticTest(unittest.TestCase):
    def test_per_second(self):
        self.assertAlmostEqual(report.per_second(500 * MS, 20), 25.0)
        self.assertEqual(report.per_second(1, 0), 0.0)

    def test_percentile_nearest_rank(self):
        v = list(range(1, 101))
        self.assertEqual(report.percentile(v, 50), 50.0)
        self.assertEqual(report.percentile(v, 90), 90.0)
        self.assertEqual(report.percentile(v, 99), 99.0)
        self.assertEqual(report.percentile([], 50), 0.0)
        self.assertEqual(report.percentile([7], 99), 7.0)

    def test_counter_stats(self):
        c = report.counter_stats([(30, 900), (10, 100), (20, 400)], 10)
        self.assertEqual((c["first"], c["last"], c["delta"], c["max"]), (100, 900, 800, 900))
        self.assertAlmostEqual(c["per_s"], 80.0)
        self.assertEqual(report.counter_stats([], 10)["max"], 0.0)

    def test_parse_gfxinfo(self):
        g = report.parse_gfxinfo("Total frames rendered: 250\nJanky frames: 12 (4.80%)\n")
        self.assertEqual((g["frames"], g["janky"], g["janky_pct"]), (250, 12, 4.8))

    def test_parse_meminfo_new_and_old_layouts(self):
        new = "  Native Heap    81234   81100\n  Graphics:    5000\n  TOTAL PSS:   164320  TOTAL RSS: 2\n"
        self.assertEqual(report.parse_meminfo(new),
                         {"total_kb": 164320, "graphics_kb": 5000, "native_kb": 81234})
        old = "           TOTAL   123456   1   2\n"
        self.assertEqual(report.parse_meminfo(old), {"total_kb": 123456})

    def test_compare_differences_against_first(self):
        names, rows = report.compare([("idle", {"a": 10, "b": 1}), ("text", {"a": 15, "b": 1}),
                                      ("browser", {"a": 8})])
        self.assertEqual(names, ["idle", "text", "browser"])
        self.assertEqual(dict(rows)["a"], [10, 5, -2])
        self.assertEqual(dict(rows)["b"], [1, 0, None])

    def test_mean_phases(self):
        m = dict(report.mean_phases([{"idle": {"a": 2}}, {"idle": {"a": 4}}]))
        self.assertEqual(m["idle"]["a"], 3)

    def test_fmt_delta(self):
        self.assertEqual(report.fmt_delta(5), "+5")
        self.assertEqual(report.fmt_delta(-2.5), "-2.5")
        self.assertEqual(report.fmt_delta(0), "0")


class GrowthTest(unittest.TestCase):
    def test_growing_flat_and_absent(self):
        self.assertTrue(report.growth_verdict({"kitty_store_growth": 4096.0}).startswith("GROWING"))
        self.assertTrue(report.growth_verdict({"kitty_store_growth": 0.0, "kitty_images_growth": -2.0})
                        .startswith("flat"))
        self.assertIn("no Kitty", report.growth_verdict({}))


class ScenarioParserTest(unittest.TestCase):
    """The parser lives in perf-heavy-mix.sh; DRY_RUN=1 prints what it understood."""

    def run_dry(self, text):
        path = os.path.join(os.environ.get("TMPDIR", "/tmp"), "heavy-mix-test-scenario.txt")
        with open(path, "w") as f:
            f.write(text)
        try:
            return subprocess.run(
                ["bash", os.path.join(HERE, "perf-heavy-mix.sh"), "unused-out", path],
                env={**os.environ, "DRY_RUN": "1"}, capture_output=True, text=True)
        finally:
            os.remove(path)

    def test_default_scenario_phases(self):
        r = subprocess.run(["bash", os.path.join(HERE, "perf-heavy-mix.sh"), "unused-out"],
                           env={**os.environ, "DRY_RUN": "1"}, capture_output=True, text=True)
        self.assertEqual(r.returncode, 0, r.stderr)
        phases = [l.split()[1] for l in r.stdout.splitlines() if l.startswith("phase ")]
        self.assertEqual(phases, ["idle", "text", "browser", "browser-offscreen",
                                  "browser-offscreen-gestures"])
        self.assertIn("window browser-b|1|0|/data/data/com.termux/files/home/.local/bin/terminal-browser file://@DIR@/anim.html", r.stdout)
        self.assertIn("window claude|0|1|env -u LD_PRELOAD ", r.stdout)

    def test_window_before_phase_is_an_error(self):
        r = self.run_dry("window x -- ls\n")
        self.assertNotEqual(r.returncode, 0)
        self.assertIn("before any 'phase'", r.stderr)

    def test_unknown_line_is_an_error(self):
        r = self.run_dry("phase a\nfrobnicate 1\n")
        self.assertNotEqual(r.returncode, 0)
        self.assertIn("unknown line", r.stderr)


if __name__ == "__main__":
    unittest.main()
