"""Tests for the pure parts of perf-linux-windows-report.py and the runner's scenario parser.
Run: python3 -m unittest scripts/test_perf_linux_windows_report.py (no trace or device needed)."""
import importlib.util
import os
import subprocess
import unittest

HERE = os.path.dirname(os.path.abspath(__file__))
spec = importlib.util.spec_from_file_location("report", os.path.join(HERE, "perf-linux-windows-report.py"))
report = importlib.util.module_from_spec(spec)
spec.loader.exec_module(report)

MS = 1_000_000


class PercentileTest(unittest.TestCase):
    def test_nearest_rank(self):
        v = list(range(1, 101))
        self.assertEqual(report.percentile(v, 50), 50.0)
        self.assertEqual(report.percentile(v, 95), 95.0)
        self.assertEqual(report.percentile(v, 99), 99.0)
        self.assertEqual(report.percentile([7], 99), 7.0)

    def test_no_values_is_none(self):
        self.assertIsNone(report.percentile([], 50))
        self.assertIsNone(report.median([None, None]))
        self.assertIsNone(report.agg([]))

    def test_median_and_agg(self):
        self.assertEqual(report.median([3, 1, 2]), 2.0)
        self.assertEqual(report.median([1, 2, 3, 4]), 2.5)
        self.assertEqual(report.agg([4, None, 2, 9]), (4.0, 2, 9))


class PostIntervalTest(unittest.TestCase):
    def test_counter_events_skip_the_baseline_and_flat_samples(self):
        ev = report.counter_events([(30, 7), (10, 5), (20, 5), (40, 9)])
        self.assertEqual(ev, [(30, 2), (40, 2)])

    def test_event_times_repeat_a_jump(self):
        self.assertEqual(report.event_times([(10, 2), (20, 1)]), [10, 10, 20])

    def test_rate(self):
        self.assertAlmostEqual(report.rate_per_s([(1, 30), (2, 30)], 2), 30.0)
        self.assertIsNone(report.rate_per_s([], 0))

    def test_pooled_intervals_over_budget(self):
        # 60 Hz: 16.67 ms period, limit 25 ms. Window a posts every 16 ms with one 40 ms gap; window b
        # posts every 16 ms. Gaps are taken inside each window, never between windows.
        a = [0, 16 * MS, 32 * MS, 72 * MS, 88 * MS]
        b = [5 * MS, 21 * MS, 37 * MS]
        s = report.pooled_interval_stats([a, b], 1000 / 60)
        # 4 + 2 gaps; one over 25 ms
        self.assertAlmostEqual(s["post_over"], 1 / 6)
        self.assertEqual(s["post_p50"], 16.0)
        self.assertEqual(s["post_p99"], 40.0)

    def test_no_posts_is_none(self):
        s = report.pooled_interval_stats([], 16.7)
        self.assertEqual(s, {"post_p50": None, "post_p95": None, "post_p99": None, "post_over": None})
        self.assertEqual(report.pooled_interval_stats([[5]], 16.7)["post_over"], None)


class CommitTest(unittest.TestCase):
    def test_never_posted_share(self):
        # a: 100 commits, 80 posts; b: 50 commits, 50 posts (a post count above commits does not
        # offset another window's loss)
        self.assertAlmostEqual(report.never_posted_share({"a": 100, "b": 50}, {"a": 80, "b": 60}),
                               20 / 150)

    def test_never_posted_without_commits(self):
        self.assertIsNone(report.never_posted_share({}, {"a": 3}))

    def test_post_metrics_full_and_missing(self):
        posts = {"1": [(0, 0), (1_000, 10), (2_000, 20)]}
        commits = {"1": [(0, 0), (1_000, 20), (2_000, 40)]}
        c2p = {"1": [(1_000, 4_000), (2_000, 8_000)]}
        st = report.post_metrics(posts, commits, c2p, [(1, 1_000), (2, 3_000)], 2.0, 16.7)
        self.assertAlmostEqual(st["commits_s"], 20.0)
        self.assertAlmostEqual(st["commit_unposted"], 0.5)
        self.assertEqual(st["posts_per_window"], [10.0])
        self.assertEqual(st["c2p_p95"], 8.0)
        self.assertEqual(st["late_p50"], 1.0)
        empty = report.post_metrics({}, {}, {}, [], 2.0, 16.7)
        for k in ("post_p50", "post_over", "commits_s", "commit_unposted", "c2p_p50", "late_p95",
                  "posts_total"):
            self.assertIsNone(empty[k], k)
        self.assertEqual(empty["posts_per_window"], [])


class InputToPostTest(unittest.TestCase):
    def test_matches_the_next_post(self):
        lat = report.input_to_post_ms([10 * MS, 100 * MS], [5 * MS, 22 * MS, 130 * MS])
        self.assertEqual(lat, [12.0, 30.0])

    def test_post_at_the_same_instant_counts_zero(self):
        self.assertEqual(report.input_to_post_ms([10 * MS], [10 * MS]), [0.0])

    def test_no_post_after_or_too_late_is_unmatched(self):
        self.assertEqual(report.input_to_post_ms([10 * MS], [5 * MS]), [])
        self.assertEqual(report.input_to_post_ms([0], [3_000 * MS]), [])

    def test_no_input_is_empty(self):
        self.assertEqual(report.input_to_post_ms([], [1, 2]), [])


class SectionTest(unittest.TestCase):
    def test_ms_per_post_and_second(self):
        slices = {"Wl.copy": [(0, 2 * MS, 1), (1, 4 * MS, 1)], "Wl.lock": []}
        st = report.section_metrics(slices, 3, 2.0)
        self.assertAlmostEqual(st["copy_ms_post"], 2.0)
        self.assertAlmostEqual(st["copy_ms_s"], 3.0)
        self.assertIsNone(st["lock_ms_s"])
        self.assertIsNone(st["tick_ms_post"])

    def test_no_posts_keeps_the_per_second_figure(self):
        st = report.section_metrics({"Wl.tick": [(0, MS, 1)]}, None, 1.0)
        self.assertIsNone(st["tick_ms_post"])
        self.assertAlmostEqual(st["tick_ms_s"], 1.0)


class CpuTest(unittest.TestCase):
    def test_descendants_include_nested_children_and_the_root(self):
        rows = [(1, 100, 0), (2, 200, 1), (3, 300, 2), (4, 400, 0), (5, 500, 4)]
        self.assertEqual(report.descendants(rows, {100}), {1, 2, 3})
        self.assertEqual(report.descendants(rows, {500}), {5})
        self.assertEqual(report.descendants(rows, {999}), set())

    def test_total_cores(self):
        self.assertAlmostEqual(report.total_cores([500.0, None, 1500.0]), 2.0)
        self.assertIsNone(report.total_cores([None, None]))

    def test_parse_clients(self):
        text = ("host\t10\nxwayland\t11\t:0\nclient\tgl\t1234\tx11\tgpu\n"
                "session\tsession:xfce\t77\nclient\tbad\tx\tx11\tgpu\n")
        c = report.parse_clients(text)
        self.assertEqual(c["client_pids"], [1234, 77])
        self.assertEqual(c["xwayland_pids"], [11])
        self.assertEqual(c["host_pids"], [10])
        self.assertEqual(c["labels"], ["gl (x11, gpu)", "session:xfce (session)"])


class RendererTest(unittest.TestCase):
    def test_gpu_client_on_llvmpipe_is_a_fallback(self):
        c = report.parse_clients("client\tgl\t5\tx11\tgpu\talive\tllvmpipe (LLVM 19)\n"
                                 "client\tgl2\t6\twl\tsoftware\talive\tllvmpipe\n"
                                 "client\tgl3\t7\twl\tgpu\tdead\tTurnip Adreno (TM) 830\n")
        self.assertEqual(c["software_fallback"], ["gl"])
        self.assertEqual(c["renderers"], ["llvmpipe (LLVM 19)", "llvmpipe", "Turnip Adreno (TM) 830"])
        self.assertIn("DEAD", c["labels"][2])

    def test_fallback_warnings_across_rounds(self):
        rounds = [("1", {"gl-x11": {"software_fallback": ["gl"]}}),
                  ("2", {"gl-x11": {"software_fallback": ["gl"]}, "gl-wl": {}})]
        self.assertEqual(report.fallback_warnings(rounds), ["gl-x11: gl"])

    def test_renderer_cell(self):
        rounds = [("1", {"p": {"renderer": "Turnip"}}), ("2", {"p": {"renderer": None}})]
        self.assertEqual(report.renderer_cell(rounds, "p"), "Turnip")


class FramesTest(unittest.TestCase):
    def test_jank_split(self):
        n, any_j, app_j = report.jank_split(
            ["None", "App Deadline Missed", "Buffer Stuffing", "App Deadline Missed, Buffer Stuffing"])
        self.assertEqual(n, 4)
        self.assertAlmostEqual(any_j, 0.75)
        self.assertAlmostEqual(app_j, 0.5)

    def test_no_frames_is_none(self):
        self.assertEqual(report.jank_split([]), (0, None, None))


class InputsTest(unittest.TestCase):
    def test_refresh_sources(self):
        self.assertEqual(report.refresh_hz({"refresh_hz": "120"}, ""), (120.0, "run.txt"))
        self.assertEqual(report.refresh_hz({}, "mode{fps=90.0}"), (90.0, "display dump"))
        self.assertEqual(report.refresh_hz({}, ""), (60.0, "assumed"))

    def test_power_save(self):
        self.assertTrue(report.power_save_on({"power_save": "1"}))
        self.assertFalse(report.power_save_on({"power_save": "0"}))
        self.assertFalse(report.power_save_on({}))

    def test_meminfo_and_fps(self):
        self.assertEqual(report.parse_meminfo_pss("  TOTAL PSS:   164320  TOTAL RSS: 2\n"), 164320)
        self.assertEqual(report.parse_meminfo_pss("      TOTAL   123456   1   2\n"), 123456)
        self.assertIsNone(report.parse_meminfo_pss("nothing"))
        self.assertEqual(report.parse_glmark2_fps("[jellyfish] x FPS: 60 FrameTime\n[j] FPS: 40\n"), 50.0)
        self.assertIsNone(report.parse_glmark2_fps(""))


class PairingTest(unittest.TestCase):
    def test_x11_phase_pairs_with_its_wl_twin(self):
        names = ["idle-none", "gl-x11", "gl-wl", "gl-x11-full", "gl-wl-full", "input-x11",
                 "gl-x11-software", "idle-static-x11"]
        self.assertEqual(report.pair_phases(names),
                         [("gl-x11", "gl-wl"), ("gl-x11-full", "gl-wl-full")])

    def test_delta_with_missing(self):
        self.assertEqual(report.delta(2, 5), 3)
        self.assertIsNone(report.delta(None, 5))


class FormatTest(unittest.TestCase):
    def test_cell_range_and_missing(self):
        self.assertEqual(report.cell([10.0, 14.0]), "12 (10-14)")
        self.assertEqual(report.cell([12.5]), "12.5")
        self.assertEqual(report.cell([None, None]), "n/a")
        self.assertEqual(report.cell([0.25, 0.5], 0, True), "38% (25-50)")

    def test_ranked_median(self):
        self.assertEqual(report.ranked_median([[60, 30], [58], [62, 28]]), [60.0, 29.0])
        self.assertEqual(report.ranked_median([]), [])

    def test_signed(self):
        self.assertEqual(report.signed(2.5), "+2.5")
        self.assertEqual(report.signed(None), "n/a")


class ScenarioParserTest(unittest.TestCase):
    """The parser lives in perf-linux-windows.sh; DRY_RUN=1 prints what it understood."""

    def run_dry(self, text=None, **env):
        args = ["bash", os.path.join(HERE, "perf-linux-windows.sh"), "unused-out"]
        path = None
        if text is not None:
            path = os.path.join(os.environ.get("TMPDIR", "/tmp"), "linux-windows-test-scenario.txt")
            with open(path, "w") as f:
                f.write(text)
            args.append(path)
        try:
            return subprocess.run(args, env={**os.environ, "DRY_RUN": "1", **env},
                                  capture_output=True, text=True)
        finally:
            if path:
                os.remove(path)

    def test_default_scenario_phases_in_order(self):
        r = self.run_dry()
        self.assertEqual(r.returncode, 0, r.stderr)
        phases = [l.split()[1] for l in r.stdout.splitlines() if l.startswith("phase ")]
        self.assertEqual(phases, [
            "idle-none", "idle-static-x11", "gl-x11", "gl-wl", "gl-x11-full", "gl-wl-full",
            "term-x11", "term-wl", "firefox-x11", "firefox-wl", "chromium-x11", "chromium-wl",
            "mixed", "four-windows", "gl-x11-software", "desktop-xfce-idle", "input-x11"])
        self.assertIn("client gl|x11|gpu|", r.stdout)
        self.assertIn("client gl|wl|gpu|", r.stdout)
        self.assertIn("client gl|x11|software|", r.stdout)
        self.assertIn("session session:xfce|manual=0", r.stdout)

    def test_phases_select(self):
        r = self.run_dry(PHASES="gl-x11,mixed")
        self.assertEqual(r.returncode, 0, r.stderr)
        self.assertIn("run: gl-x11 mixed", r.stdout)

    def test_unknown_phase_selection_is_an_error(self):
        r = self.run_dry(PHASES="nope")
        self.assertNotEqual(r.returncode, 0)

    def test_client_before_phase_is_an_error(self):
        r = self.run_dry("client a x11 gpu -- ls\n")
        self.assertNotEqual(r.returncode, 0)
        self.assertIn("before any 'phase'", r.stderr)

    def test_bad_route_is_an_error(self):
        r = self.run_dry("phase a\nclient a gtk gpu -- ls\n")
        self.assertNotEqual(r.returncode, 0)
        self.assertIn("route", r.stderr)

    def test_unknown_line_is_an_error(self):
        r = self.run_dry("phase a\nfrobnicate 1\n")
        self.assertNotEqual(r.returncode, 0)
        self.assertIn("unknown line", r.stderr)

    def test_scenario_variables_can_be_overridden_by_the_environment(self):
        r = self.run_dry(GL_SCENE="terrain")
        self.assertEqual(r.returncode, 0, r.stderr)
        self.assertIn("terrain", r.stdout)


if __name__ == "__main__":
    unittest.main()
