#!/usr/bin/env python3
"""python3 -I test_boundaries.py: the layering as boundaries.py reads it, and the check on a small tree of its own."""
import importlib.util
import shutil
import subprocess
import sys
import tempfile
import unittest
from pathlib import Path

SCRIPT = Path(__file__).resolve().parent / "boundaries.py"
spec = importlib.util.spec_from_file_location("boundaries", SCRIPT)
boundaries = importlib.util.module_from_spec(spec)
spec.loader.exec_module(boundaries)
APP = "app/src/main/java/com/termux/"


class Layering(unittest.TestCase):
    def test_what_a_module_may_see(self):
        for a, b, target, bad in (
                ("feature:dock", "core:model", "app.page.Page", False),
                ("core:model", "feature:dock", "app.dock.Dock", True),
                ("feature:dock", "feature:home", "app.launcher.Home", True),
                ("ui:glass", "ui:look", "app.look.Look", False),
                ("ui:look", "ui:glass", "app.glass.Glass", True),
                ("surface:help", "feature:dock", "app.dock.Dock", True),
                ("surface:help", "feature:dock", "app.dock.api.DockApi", False),
                ("feature:home", "feature:dock", "app.dock.api.DockApi", True),
                ("feature:dock", "surface:help", "app.help.Help", True),
                ("vendor:termux-shared", "shell", "app.TermuxActivity", True),
                ("shell", "feature:dock", "app.dock.Dock", False)):
            self.assertEqual(bad, boundaries.bad(a, b, "com.termux." + target), (a, b, target))

    def test_the_module_of_a_file(self):
        for path, module in (
                (APP + "app/TermuxActivity.java", "shell"),
                (APP + "app/Spring.java", "core:platform"),
                (APP + "app/dock/edge/Edge.java", "feature:dock"),
                (APP + "app/brandnew/Thing.java", None),
                ("app/src/trmx/java/com/termux/app/dock/Dock.java", "feature:dock"),
                ("core/platform/src/main/java/com/termux/app/dock/Dock.java", "core:platform"),
                ("dockparts/src/main/java/com/termux/app/dock/Dock.java", None),
                ("app/src/main/aidl/com/termux/app/wayland/ILinuxWindows.aidl", "feature:linux"),
                ("x11-server/stub/src/main/java/com/termux/x11/Stub.java", "vendor:x11-server:stub")):
            self.assertEqual(module, boundaries.mod(path), path)
        self.assertIsNone(boundaries.SOURCE.match("app/src/testDebug/java/com/termux/app/ATest.java"))


class Check(unittest.TestCase):
    def setUp(self):
        self.root = Path(tempfile.mkdtemp())
        self.addCleanup(shutil.rmtree, self.root)
        subprocess.run(["git", "init", "-q", self.root], check=True)
        (self.root / "plan").mkdir()
        shutil.copy(SCRIPT, self.root / "plan")
        self.java("app/src/main", "app/dock/Dock", "")
        self.java("app/src/main", "app/page/Page", "import com.termux.app.dock.Dock;")
        self.assertEqual(0, self.run_it("--write", "--raise")[0])

    def java(self, folder, name, text):
        path = self.root / folder / "java/com/termux" / (name + ".java")
        path.parent.mkdir(parents=True, exist_ok=True)
        path.write_text(text)

    def run_it(self, *args):
        r = subprocess.run([sys.executable, "-I", self.root / "plan/boundaries.py", *args], capture_output=True, text=True)
        return r.returncode, r.stdout + r.stderr

    def test_what_is_listed_passes(self):
        self.assertEqual((0, "boundaries: 1 out of bounds, 1 listed\n"), self.run_it("--check"))

    def test_a_new_reference_fails_and_cannot_be_written_in(self):
        self.java("core/notice/src/main", "app/notice/Notice", "com.termux.app.dock.Dock d;")
        code, said = self.run_it("--check")
        self.assertEqual(1, code)
        self.assertIn("NEW   core:notice Notice -> feature:dock Dock", said)
        self.assertEqual(1, self.run_it("--write")[0])
        self.assertEqual(1, self.run_it("--write", "--moved")[0])
        self.assertEqual(1, self.run_it("--check")[0])

    def test_one_in_for_one_out_fails_too(self):
        self.java("app/src/main", "app/page/Page", "")
        self.java("app/src/main", "app/page/Book", "import com.termux.app.dock.Dock;")
        self.assertEqual(1, self.run_it("--check")[0])
        self.assertEqual(1, self.run_it("--write")[0])
        code, said = self.run_it("--write", "--moved")
        self.assertEqual(0, code)
        self.assertIn("NEW   core:model Book -> feature:dock Dock", said)
        self.assertEqual(0, self.run_it("--check")[0])

    def test_a_reference_that_went_wants_its_line_gone(self):
        self.java("app/src/main", "app/page/Page", "")
        self.assertEqual(1, self.run_it("--check")[0])
        self.assertEqual(0, self.run_it("--write")[0])
        self.assertEqual(0, self.run_it("--check")[0])

    def test_a_package_with_no_module_fails(self):
        self.java("app/src/main", "app/brandnew/Thing", "")
        code, said = self.run_it("--check")
        self.assertEqual(1, code)
        self.assertIn("app/brandnew", said)

    def test_a_wildcard_import_fails(self):
        self.java("app/src/main", "app/page/Book", "import com.termux.app.dock.*;")
        code, said = self.run_it("--check")
        self.assertEqual(1, code)
        self.assertIn("app/page/Book.java", said)


if __name__ == "__main__":
    unittest.main()
