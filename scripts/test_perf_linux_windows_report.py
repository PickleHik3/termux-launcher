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
        self.assertEqual(c["client_pids"], [1234])
        self.assertEqual(c["session_pids"], [77])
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


class PowerTest(unittest.TestCase):
    def test_discharging_uses_the_trace_counters(self):
        f = report.power_figures(-500_000.0, 4_000_000.0, False, None)
        self.assertAlmostEqual(f["cur_ma"], -500.0)
        self.assertAlmostEqual(f["volt_v"], 4.0)
        self.assertAlmostEqual(f["power_mw"], 2000.0)
        self.assertEqual(f["source"], "trace")
        self.assertFalse(f["sign_inverted"])

    def test_positive_current_on_battery_is_flagged_and_uses_the_magnitude(self):
        f = report.power_figures(500_000.0, 4_000_000.0, False, None)
        self.assertAlmostEqual(f["power_mw"], 2000.0)
        self.assertTrue(f["sign_inverted"])

    def test_charging_has_no_power_figure(self):
        f = report.power_figures(800_000.0, 4_200_000.0, True, None)
        self.assertIsNone(f["power_mw"])
        self.assertFalse(f["sign_inverted"])
        self.assertAlmostEqual(f["cur_ma"], 800.0)

    def test_sysfs_stands_in_when_the_trace_has_no_current(self):
        sysfs = report.parse_sysfs_power("1 -400000 3900000\n2 -600000 4100000\n")
        f = report.power_figures(None, None, False, sysfs)
        self.assertEqual(f["source"], "sysfs")
        self.assertAlmostEqual(f["cur_ma"], -500.0)
        self.assertAlmostEqual(f["power_mw"], 500.0 * 4.0)

    def test_sysfs_supplies_a_missing_trace_voltage_only(self):
        sysfs = {"current_ua": -1.0, "voltage_uv": 4_000_000.0}
        f = report.power_figures(-250_000.0, None, False, sysfs)
        self.assertAlmostEqual(f["cur_ma"], -250.0)
        self.assertEqual(f["source"], "trace + sysfs voltage")
        self.assertAlmostEqual(f["power_mw"], 1000.0)

    def test_nothing_anywhere_is_none(self):
        f = report.power_figures(None, None, False, None)
        self.assertIsNone(f["cur_ma"])
        self.assertIsNone(f["power_mw"])
        self.assertIsNone(f["source"])

    def test_unreadable_sysfs_file(self):
        self.assertIsNone(report.parse_sysfs_power("unreadable: /sys/class/power_supply/battery/current_now\n"))
        self.assertIsNone(report.parse_sysfs_power(""))

    def test_batt_means_picks_the_instantaneous_current(self):
        m = report.batt_means({"batt.current_ua": [(1, -100.0), (2, -300.0)],
                               "batt.current.avg_ua": [(1, 5.0)],
                               "batt.voltage_uv": [(1, 4_000_000.0)],
                               "batt.charge_uah": [(1, 100.0), (2, 90.0)]})
        self.assertAlmostEqual(m["current_ua"], -200.0)
        self.assertAlmostEqual(m["voltage_uv"], 4_000_000.0)
        self.assertAlmostEqual(m["charge_uah"], 95.0)
        self.assertEqual(report.batt_means({}), {"current_ua": None, "voltage_uv": None, "charge_uah": None})

    def test_state_charging_and_brightness(self):
        text = ("[start] 10:00:00\nbattery AC powered: false\nbattery USB powered: false\n"
                "brightness 120 mode 0\n[end] 10:01:00\nbattery USB powered: false\nbrightness 120 mode 0\n")
        self.assertEqual(report.parse_state(text), {"charging": False, "brightness_changed": False,
                                                    "brightness_basis": "setting"})
        plugged = text.replace("USB powered: false\nbrightness 120 mode 0\n[end]",
                               "USB powered: true\nbrightness 90 mode 0\n[end]")
        st = report.parse_state(plugged)
        self.assertTrue(st["charging"])
        self.assertTrue(st["brightness_changed"])
        unknown = report.parse_state("brightness null mode null\nbrightness null mode null\n")
        self.assertIsNone(unknown["brightness_changed"])

    def test_power_above_idle_and_charging_cells(self):
        rounds = [("1", {"idle-none": {"power_mw": 1000.0},
                         "window-a": {"power_mw": 1800.0},
                         "desktop-a": {"power_mw": None, "charging": True}})]
        report.annotate_power_above_idle(rounds)
        self.assertAlmostEqual(rounds[0][1]["window-a"]["power_above_idle"], 800.0)
        self.assertIsNone(rounds[0][1]["desktop-a"]["power_above_idle"])
        self.assertEqual(report.metric_cell([rounds[0][1]["desktop-a"]], "power_above_idle", 0), "charging")
        self.assertEqual(report.metric_cell([rounds[0][1]["window-a"]], "power_above_idle", 0), "800")

    def test_contaminated_idle_is_not_a_baseline(self):
        clean = {"power_mw": 1000.0}
        dirty = {"power_mw": 1500.0, "x11_flags": ["a Single screen X server was already running"]}
        rounds = [("1", {"idle-none": clean, "window-a": {"power_mw": 1800.0}}),
                  ("2", {"idle-none": dirty, "window-a": {"power_mw": 1800.0}})]
        report.annotate_power_above_idle(rounds)
        self.assertAlmostEqual(rounds[0][1]["window-a"]["power_above_idle"], 800.0)  # floor 1000, not 1250
        self.assertEqual(len(report.clean_base_rounds(rounds)), 1)
        allbad = [("1", {"idle-none": dirty, "window-a": {"power_mw": 1800.0}})]
        report.annotate_power_above_idle(allbad)
        self.assertIsNone(allbad[0][1]["window-a"]["power_above_idle"])
        self.assertEqual(report.clean_base_rounds(allbad), [])
        # the CPU/PSS deltas use the same floor: no clean round -> n/a
        allbad[0][1]["window-a"]["cpu_total_cores"] = 1.0
        allbad[0][1]["idle-none"]["cpu_total_cores"] = 0.5
        text = "\n".join(report.build_comparisons(allbad))
        self.assertIn("every delta reads n/a", text)

    def test_no_idle_baseline_is_none(self):
        rounds = [("1", {"window-a": {"power_mw": 1800.0}})]
        report.annotate_power_above_idle(rounds)
        self.assertIsNone(rounds[0][1]["window-a"]["power_above_idle"])


class MemoryTest(unittest.TestCase):
    ROWS = ("10\t1\t1000\tcom.termux\n"
            "11\t1\t500\tcom.termux:linuxwindows\n"
            "12\t11\t300\t/data/data/com.termux/files/usr/bin/Xwayland :0 -rootless\n"
            "20\t1\t50\tsh\n"
            "21\t20\t200\txfwm4 --replace\n"
            "22\t20\t100\txfce4-panel\n"
            "30\t1\t400\tsh run.sh\n"
            "31\t30\t600\tfirefox --kiosk\n"
            "32\t31\t700\tfirefox -contentproc\n"
            "40\t1\t5\tsh\n")

    def test_parse(self):
        rows = report.parse_pss_all(self.ROWS + "bad line\n")
        self.assertEqual(len(rows), 10)
        self.assertEqual(rows[2], (12, 11, 300, "/data/data/com.termux/files/usr/bin/Xwayland :0 -rootless"))

    def test_split_by_owner(self):
        split = report.pss_split(report.parse_pss_all(self.ROWS), client_pids=[30], session_pids=[20])
        self.assertEqual(split["launcher"], 1000)
        self.assertEqual(split["compositor"], 500)
        self.assertEqual(split["xserver"], 300)
        self.assertEqual(split["desktop"], 50 + 200 + 100)
        self.assertEqual(split["clients"], 400 + 600 + 700)
        self.assertEqual(split["other"], 5)
        self.assertEqual(split["total"], 1000 + 500 + 300 + 350 + 1700 + 5)

    def test_client_inside_the_session_tree_is_not_counted_as_desktop(self):
        rows = report.parse_pss_all("20\t1\t50\tsh\n21\t20\t200\txfwm4\n23\t21\t900\tfirefox\n")
        split = report.pss_split(rows, client_pids=[23], session_pids=[20])
        self.assertEqual(split["desktop"], 250)
        self.assertEqual(split["clients"], 900)

    def test_no_rows_is_none(self):
        self.assertIsNone(report.pss_split([], [1], [2]))

    def test_winsize(self):
        sizes = report.parse_winsize("term\t1280x720\ngl\tunknown\n")
        self.assertEqual(sizes, {"term": (1280, 720), "gl": None})
        self.assertEqual(report.winsize_text(sizes), "term 1280x720 (921600 px), gl unknown")
        self.assertEqual(report.winsize_text({}), "n/a")


class DesktopCpuTest(unittest.TestCase):
    # upid, pid, parent upid: 1 session shell -> 2 xfwm4 -> 3 firefox (a client started inside the
    # session tree, to prove the split), 4 an unrelated client, 5 Xwayland under the session
    PROCS = [(1, 100, 0), (2, 101, 1), (3, 102, 2), (4, 200, 0), (5, 103, 1)]

    def test_desktop_is_the_session_tree_without_clients_and_x_servers(self):
        desktop, clients = report.split_trees(self.PROCS, client_pids=[102, 200], session_pids=[100],
                                              excluded_upids=[5])
        self.assertEqual(clients, {3, 4})
        self.assertEqual(desktop, {1, 2})

    def test_no_session_means_no_desktop(self):
        desktop, clients = report.split_trees(self.PROCS, [200], [], [])
        self.assertEqual(desktop, set())
        self.assertEqual(clients, {4})

    def test_total_cores_counts_each_group_once(self):
        # compositor 100+50, Xwayland 30, desktop 200, clients 400, launcher 300, surfaceflinger 20
        self.assertAlmostEqual(report.total_cores([100.0, 50.0, 30.0, 200.0, 400.0, 300.0, 20.0]), 1.1)

    def test_top_desktop_by_mean_over_rounds(self):
        rounds = [("1", {"p": {"desktop_top": [("xfwm4", 30.0), ("panel", 10.0)], "cpu_desktop": 50.0}}),
                  ("2", {"p": {"desktop_top": [("xfwm4", 50.0), ("xfdesktop", 20.0)], "cpu_desktop": 80.0}}),
                  ("3", {"q": {}})]
        # a process a round does not list counts 0 there (it is inside that round's "all others")
        self.assertEqual(report.top_desktop(rounds, "p", 2), [("xfwm4", 40.0), ("xfdesktop", 10.0)])
        self.assertEqual(report.top_desktop(rounds, "q"), [])

    def test_presented_frames_per_second(self):
        types = ["On-time Present", "Late Present", "Dropped Frame", "Unknown Present", "Early Present"]
        self.assertAlmostEqual(report.presented_per_s(types, 2.0), 1.5)
        self.assertIsNone(report.presented_per_s([], 2.0))


class ComparisonTest(unittest.TestCase):
    def phase(self, cores, backend=None, power=None, pss_mb=None, fps=None, charging=False):
        return {"cpu_total_cores": cores, "backend": backend, "power_above_idle": power,
                "pss_total_kb": None if pss_mb is None else pss_mb * 1024, "shown_fps": fps,
                "charging": charging}

    def test_workload_and_column_names(self):
        self.assertEqual(report.workload_of("window-gtk-static"), ("gtk-static", "windows"))
        self.assertEqual(report.workload_of("desktop-firefox-scroll-flip"), ("firefox-scroll-flip", "desktop"))
        self.assertIsNone(report.workload_of("idle-none"))
        self.assertIsNone(report.workload_of("window-"))
        self.assertEqual(report.column_of("windows", None), "windows")
        self.assertEqual(report.column_of("desktop", "window"), "desktop in a window")
        self.assertEqual(report.column_of("desktop", "screen"), "desktop on Single screen")
        self.assertEqual(report.column_of("desktop", None), report.UNKNOWN_COLUMN)
        self.assertEqual(report.column_of("desktop", "unknown"), report.UNKNOWN_COLUMN)  # in neither desktop column

    def test_desktop_column_follows_the_detected_backend_not_the_folder(self):
        # one folder holds a desktop phase on each backend
        run = [("1", {"desktop-gl": self.phase(1.0, "window")}),
               ("2", {"desktop-gl": self.phase(2.0, "screen")})]
        g = report.comparison_groups([run])
        self.assertEqual(set(g["gl"]), {"desktop in a window", "desktop on Single screen"})
        self.assertEqual(g["gl"]["desktop on Single screen"][0]["cpu_total_cores"], 2.0)

    def test_two_folders_make_one_table_per_metric(self):
        a = [("1", {"window-gl": self.phase(1.0, power=100.0, pss_mb=500, fps=60.0),
                    "desktop-gl": self.phase(1.5, "window", power=300.0, pss_mb=900, fps=58.0)}),
             ("2", {"window-gl": self.phase(1.2, power=120.0, pss_mb=520, fps=59.0),
                    "desktop-gl": self.phase(1.7, "window", power=340.0, pss_mb=910, fps=57.0)})]
        b = [("1", {"desktop-gl": self.phase(1.3, "screen", power=200.0, pss_mb=700, fps=60.0),
                    "idle-none": self.phase(0.1)})]
        text = "\n".join(report.comparison_tables([a, b]))
        self.assertIn("### Total CPU (cores)", text)
        self.assertIn("| workload | windows | desktop in a window | desktop on Single screen |", text)
        self.assertIn("| gl | 1.10 (1-1.20) | 1.60 (1.50-1.70) | 1.30 |", text)
        self.assertIn("### Power above idle-none (mW)", text)
        self.assertIn("| gl | 110 (100-120) | 320 (300-340) | 200 |", text)
        self.assertIn("### Total PSS (MB)", text)
        self.assertIn("| gl | 510 (500-520) | 905 (900-910) | 700 |", text)
        self.assertIn("### Frames on screen per second", text)
        self.assertNotIn("Client FPS", text)  # nobody printed one

    def test_missing_setup_and_charging_cells(self):
        a = [("1", {"window-gl": self.phase(1.0, power=None, charging=True)})]
        text = "\n".join(report.comparison_tables([a]))
        self.assertIn("| gl | 1 | n/a | n/a |", text)
        self.assertIn("| gl | charging | n/a | n/a |", text)

    def test_unknown_backend_gets_its_own_column(self):
        a = [("1", {"desktop-idle": self.phase(0.5, None)})]
        self.assertIn(report.UNKNOWN_COLUMN, "\n".join(report.comparison_tables([a])))

    def test_client_fps_table_appears_when_a_client_printed_one(self):
        a = [("1", {"window-gl": {"client_fps": 55.0}})]
        self.assertIn("### Client FPS", "\n".join(report.comparison_tables([a])))



class FixUpPowerTest(unittest.TestCase):
    def test_auto_brightness_change_is_detected_with_unchanged_settings(self):
        text = ("brightness 120 mode 1 actual 0.30 dumpsys\nbrightness 120 mode 1 actual 0.62 dumpsys\n")
        st = report.parse_state(text)
        self.assertTrue(st["brightness_changed"])
        self.assertEqual(st["brightness_basis"], "actual")

    def test_same_actual_brightness_is_same(self):
        text = "brightness 1 mode 1 actual 0.300 dumpsys\nbrightness 1 mode 1 actual 0.301 dumpsys\n"
        self.assertFalse(report.parse_state(text)["brightness_changed"])

    def test_auto_mode_without_an_actual_reading_is_unknown_not_same(self):
        text = "brightness 120 mode 1 actual unknown\nbrightness 120 mode 1 actual unknown\n"
        st = report.parse_state(text)
        self.assertIsNone(st["brightness_changed"])
        self.assertIsNone(report.parse_state("brightness 120 mode 1\nbrightness 120 mode 1\n")["brightness_changed"])

    def test_voltage_only_sample_can_complete_trace_current(self):
        sysfs = report.parse_sysfs_power("1 NA 4000000\n2 NA 4000000\n")
        self.assertEqual(sysfs, {"current_ua": None, "voltage_uv": 4_000_000.0})
        f = report.power_figures(-500_000.0, None, False, sysfs)
        self.assertAlmostEqual(f["volt_v"], 4.0)
        self.assertAlmostEqual(f["power_mw"], 2000.0)
        self.assertEqual(f["source"], "trace + sysfs voltage")

    def test_a_missing_current_never_turns_a_voltage_into_current(self):
        sysfs = report.parse_sysfs_power("1 NA 4000000\n2 -300000 NA\n3 -500000 NA\n")
        self.assertAlmostEqual(sysfs["current_ua"], -400_000.0)
        self.assertAlmostEqual(sysfs["voltage_uv"], 4_000_000.0)
        # the old two-field shape (a blank closed up) is skipped, not read as a current
        self.assertIsNone(report.parse_sysfs_power("1 4000000\n"))
        f = report.power_figures(None, None, False, report.parse_sysfs_power("1 NA 4000000\n"))
        self.assertIsNone(f["cur_ma"])
        self.assertIsNone(f["power_mw"])


class FixUpDesktopTest(unittest.TestCase):
    # upid, pid, parent upid, name, cmdline
    NAMED = [(1, 100, 0, "sh", ""), (2, 101, 1, "xfwm4", ""),
             (5, 103, 1, "/usr/bin/Xwayland :1", ""),
             (6, 500, 0, "termux-x11 com.termux :0 -xstartup x", ""),   # outside the session tree
             (7, 501, 0, "termux-x11-im", ""),
             (8, 600, 0, "xfconfd", "")]                                 # reparented to init

    def test_single_screen_xserver_is_included_once(self):
        servers = report.xserver_upids(self.NAMED)
        self.assertEqual(servers, {5, 6})  # termux-x11-im is a helper, not a server
        procs = [(u, pid, par) for u, pid, par, _, _ in self.NAMED]
        desktop, clients = report.split_trees(procs, [], [100], list(servers) + [9])
        self.assertTrue(servers.isdisjoint(desktop | clients))
        # each group once: server 80 ms/s (both servers summed in one query), desktop 200
        self.assertAlmostEqual(report.total_cores([None, None, 80.0, 200.0, None, 300.0, None]), 0.58)

    def test_xserver_by_command_line_when_the_name_was_not_set(self):
        self.assertTrue(report.is_xserver("app_process", "app_process / com.termux.x11.CmdEntryPoint :0"))
        self.assertFalse(report.is_xserver("com.termux", ""))
        # the bundled launcher's unnamed server (X11CliInstaller): app_process ... com.termux.x11.Loader
        loader = "app_process -Xnoimage-dex2oat / com.termux.x11.Loader :1 -xstartup x"
        self.assertTrue(report.is_xserver("app_process", loader))
        rows = report.parse_pss_all("700\t1\t900\t" + loader + "\n")
        self.assertEqual(report.pss_split(rows, [], [])["xserver"], 900)

    def test_top_five_reconciles_when_leaders_change(self):
        rounds = [("1", {"p": {"desktop_top": [("a", 80.0)], "cpu_desktop": 100.0}}),
                  ("2", {"p": {"desktop_top": [("b", 80.0)], "cpu_desktop": 100.0}})]
        top = report.top_desktop(rounds, "p")
        total, rest = report.desktop_total_and_rest(rounds, "p", top)
        self.assertEqual(total, 100.0)
        self.assertAlmostEqual(sum(ms for _, ms in top) + rest, total)
        self.assertEqual(dict(top), {"a": 40.0, "b": 40.0})
        self.assertAlmostEqual(rest, 20.0)
        self.assertFalse(report.is_xserver(None, None))

    def test_reparented_session_service_counts_as_desktop(self):
        procs = [(u, pid, par) for u, pid, par, _, _ in self.NAMED]
        desktop, _ = report.split_trees(procs, [], [100], [5, 6])
        self.assertNotIn(8, desktop)  # parentage alone misses it
        desktop, _ = report.split_trees(procs, [], [100], [5, 6], marked_pids=[600])
        self.assertEqual(desktop, {1, 2, 8})

    def test_marked_client_stays_a_client(self):
        procs = [(1, 100, 0), (8, 600, 0)]
        desktop, clients = report.split_trees(procs, [600], [100], [], marked_pids=[600])
        self.assertEqual(desktop, {1})
        self.assertEqual(clients, {8})

    def test_desktop_group_file(self):
        rows = report.parse_desktop_group("600\t1\t900\txfconfd\t/usr/lib/xfconfd\n7\t1\t5\tsleep\t\nbad\n")
        self.assertEqual(rows[0], (600, 1, 900, "xfconfd", "/usr/lib/xfconfd"))
        self.assertEqual(rows[1][3:], ("sleep", ""))
        self.assertIsNone(report.parse_desktop_group(None))
        self.assertEqual(report.parse_desktop_group(""), [])

    def test_top_five_and_total_agree(self):
        # one real shape: a hundred short 'sleep' processes, nameless services, a few big ones
        rows = [("xfwm4", None, 10, 10_000_000_000), (None, "xfce4-panel", 11, 4_000_000_000),
                (None, None, 12, 2_000_000_000)] + [("sleep", None, 100 + i, 10_000_000) for i in range(10)]
        top, total = report.rank_processes(rows, 100.0, limit=3)
        self.assertEqual([n for n, _ in top], ["xfwm4", "xfce4-panel", "pid 12"])
        self.assertAlmostEqual(total, 161.0, places=6)
        rounds = [("1", {"p": {"desktop_top": top, "cpu_desktop": total}})]
        tot, rest = report.desktop_total_and_rest(rounds, "p", report.top_desktop(rounds, "p", 3))
        self.assertAlmostEqual(sum(ms for _, ms in top) + rest, tot)
        self.assertAlmostEqual(rest, 1.0)  # the sleeps, summed under one name

    def test_presented_fps_counts_shared_display_token_once(self):
        rows = [(10, "On-time Present"), (10, "On-time Present"),  # two layers, one display frame
                (11, "Dropped Frame"), (12, "Late Present"), (None, "Early Present")]
        self.assertAlmostEqual(report.presented_per_s(rows, 1.0), 3.0)
        self.assertEqual(report.presented_per_s([(1, "Dropped Frame")], 2.0), 0.0)
        self.assertIsNone(report.presented_per_s([], 2.0))

    def test_reparented_session_service_pss_counts_as_desktop(self):
        rows = report.parse_pss_all("20\t1\t50\tsh\n21\t20\t200\txfwm4\n600\t1\t900\t/usr/lib/xfconfd\n"
                                    "500\t1\t700\ttermux-x11 com.termux :0 -xstartup x\n")
        split = report.pss_split(rows, [], [20])
        self.assertEqual(split["desktop"], 250)
        self.assertEqual(split["xserver"], 700)
        self.assertEqual(split["other"], 900)
        split = report.pss_split(rows, [], [20], marked_pids=[600])
        self.assertEqual(split["desktop"], 1150)
        self.assertEqual(split["other"], 0)
        self.assertEqual(split["total"], 50 + 200 + 900 + 700)


class FixUpInvalidTest(unittest.TestCase):
    def phase(self, cores, backend=None, invalid=None):
        return {"cpu_total_cores": cores, "backend": backend, "invalid": invalid or []}

    def test_dead_client_and_validity_file_make_a_phase_invalid(self):
        clients = report.parse_clients("client\tgl\t10\tsession\tgpu\tdead\t\n")
        self.assertEqual(clients["dead_clients"], ["gl"])
        why = report.invalid_reasons(clients, "invalid\tclient gl never printed a GL_RENDERER line\n")
        self.assertEqual(len(why), 2)
        self.assertEqual(report.invalid_reasons(report.parse_clients("client\tgl\t10\tx11\tgpu\talive\t\n"), ""), [])

    def test_dead_gl_client_is_not_aggregated(self):
        a = [("1", {"desktop-gl": self.phase(0.1, "window", ["client gl was not running"]),
                    "window-gl": self.phase(1.0)}),
             ("2", {"desktop-gl": self.phase(1.4, "window"), "window-gl": self.phase(1.2)})]
        text = "\n".join(report.comparison_tables([a]))
        self.assertIn("| gl | 1.10 (1-1.20) | 1.40 | n/a |", text)  # round 1's 0.1 is not in the median
        only_bad = [("1", {"desktop-gl": self.phase(0.1, "window", ["dead"])})]
        self.assertIn("| gl | n/a | invalid | n/a |", "\n".join(report.comparison_tables([only_bad])))

    def test_invalid_phase_is_shown_as_invalid_and_kept_out_of_the_tables(self):
        rounds = [("1", {"window-a": {"invalid": ["client a was not running"], "cpu_total_cores": 0.1},
                         "window-b": {"invalid": [], "cpu_total_cores": 2.0}})]
        valid = report.valid_rounds(rounds)
        self.assertEqual(list(valid[0][1]), ["window-b"])
        self.assertEqual(report.invalid_lines(rounds), ["window-a (round 1): client a was not running"])
        text = "\n".join(report.build_tables(rounds))
        self.assertIn("| window-a | invalid |", text)

    def test_single_screen_server_flags(self):
        c = report.parse_clients("x11server_at_start\t5\t:0\tpre-existing\nx11server\t5\t:0\tpre-existing\n"
                                 "session_backend\twindow\n")
        self.assertEqual(c["x11_at_start"], [(5, ":0", "pre-existing")])
        self.assertEqual(len(report.x11_flags(c)), 1)
        mid = report.parse_clients("x11server\t5\t:0\trun-started\nsession_backend\twindow\n")
        self.assertEqual(len(report.x11_flags(mid)), 1)
        own = report.parse_clients("x11server\t5\t:0\trun-started\nsession_backend\tscreen\n")
        self.assertEqual(report.x11_flags(own), [])
        self.assertEqual(report.flagged_x11([("1", {"idle-none": {"x11_flags": ["a", "a"]}})]),
                         {"idle-none": ["a"]})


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

    def test_new_scenario_runs_every_phase_in_order(self):
        path = os.path.join(HERE, "perf-scenarios", "desktop-vs-windows.txt")
        r = subprocess.run(["bash", os.path.join(HERE, "perf-linux-windows.sh"), "unused-out", path],
                           env={**os.environ, "DRY_RUN": "1"}, capture_output=True, text=True)
        self.assertEqual(r.returncode, 0, r.stderr)
        phases = [l.split()[1] for l in r.stdout.splitlines() if l.startswith("phase ")]
        self.assertEqual(phases[:3], ["idle-none", "desktop-idle", "window-gtk-static"])
        self.assertEqual(phases[-2:], ["desktop-idle-flip", "desktop-firefox-scroll-flip"])
        self.assertEqual(len(phases), 16)
        self.assertIn("client firefox|session|gpu|", r.stdout)
        self.assertIn("xfwm-compositing flip", r.stdout)
        self.assertIn("session-settle 20", r.stdout)
        self.assertIn("--kiosk", r.stdout)
        self.assertIn("/tl-perf-lw/files/scroll.html", r.stdout)
        self.assertTrue(os.path.isfile(os.path.join(HERE, "perf-scenarios", "linux-windows-files", "scroll.html")))

    def test_session_client_needs_a_session(self):
        r = self.run_dry("phase a\nclient a session gpu -- ls\n")
        self.assertNotEqual(r.returncode, 0)
        self.assertIn("exactly one 'session' line", r.stderr)

    def test_session_client_with_two_sessions_is_an_error(self):
        r = self.run_dry("phase a\nsession s:one\nsession s:two\nclient a session gpu -- ls\n")
        self.assertNotEqual(r.returncode, 0)

    def test_session_client_parses_with_its_session_after_it(self):
        r = self.run_dry("phase a\nclient a session software -- @OZONE@ app\nsession s:one\n")
        self.assertEqual(r.returncode, 0, r.stderr)
        self.assertIn("client a|session|software|x11 app", r.stdout)

    def test_compositing_words_and_placement(self):
        r = self.run_dry("phase a\nsession s:one\nxfwm-compositing sideways\n")
        self.assertNotEqual(r.returncode, 0)
        self.assertIn("keep, on, off or flip", r.stderr)
        r = self.run_dry("phase a\nxfwm-compositing flip\n")
        self.assertNotEqual(r.returncode, 0)
        self.assertIn("no 'session'", r.stderr)
        r = self.run_dry("phase a\nsession s:one\nxfwm-compositing on\nsession-settle 5\n")
        self.assertEqual(r.returncode, 0, r.stderr)
        self.assertIn("xfwm-compositing on", r.stdout)
        self.assertIn("session-settle 5", r.stdout)

    def test_session_settle_needs_whole_seconds_and_a_session(self):
        self.assertNotEqual(self.run_dry("phase a\nsession s:one\nsession-settle soon\n").returncode, 0)
        self.assertNotEqual(self.run_dry("phase a\nsession-settle 5\n").returncode, 0)
        self.assertNotEqual(self.run_dry("session-settle 5\n").returncode, 0)

    def test_scenario_variables_can_be_overridden_by_the_environment(self):
        r = self.run_dry(GL_SCENE="terrain")
        self.assertEqual(r.returncode, 0, r.stderr)
        self.assertIn("terrain", r.stdout)


class QueuedFramesTest(unittest.TestCase):
    def test_queued_buffers_give_a_rate(self):
        self.assertAlmostEqual(report.queued_per_s(1700, 20), 85.0)

    def test_nothing_queued_is_not_a_rate(self):
        self.assertIsNone(report.queued_per_s(0, 20))
        self.assertIsNone(report.queued_per_s(10, 0))


if __name__ == "__main__":
    unittest.main()
