#!/usr/bin/env python3
"""python3 -I test_structure.py: what structure.py counts in a small app, and that none of its counts rises for another."""
import shutil
import subprocess
import sys
import tempfile
import unittest
from pathlib import Path

HERE = Path(__file__).resolve().parent
ACTIVITY = """package com.termux.app;
public class TermuxActivity {
    private int mLastWidth;
    private final Dock mDock = new Dock();
    // private int mLastInAComment;
    void refreshDock() {
        mDock.toString();
    }
    void onResume() {
        refreshDock();
        refreshDock();
        other.refreshDock();
    }
}
"""
DOCK = """package com.termux.app.dock;
import com.termux.app.page.Page;
public class Dock {
    public interface Host {
        boolean isUp();
        void close();
    }
}
"""
PAGE = "package com.termux.app.page;\nimport com.termux.app.dock.Dock;\nclass Page {\n}\n"
LISTED = ["call refreshDock", "call refreshDock", "pair app/dock app/page", "question Dock.Host isUp",
          "state TermuxActivity mLastWidth", "update refreshDock"]


class Structure(unittest.TestCase):
    def setUp(self):
        self.root = Path(tempfile.mkdtemp())
        self.addCleanup(shutil.rmtree, self.root)
        subprocess.run(["git", "init", "-q", self.root], check=True)
        for script in ("boundaries.py", "structure.py"):
            shutil.copy(HERE / script, self.root)
        self.java("app/TermuxActivity", ACTIVITY)
        self.java("app/dock/Dock", DOCK)
        self.java("app/page/Page", PAGE)
        self.assertEqual(0, self.run_it("--write", "--raise")[0])

    def java(self, name, text, module="app"):
        path = self.root / module / "src/main/java/com/termux" / (name + ".java")
        path.parent.mkdir(parents=True, exist_ok=True)
        path.write_text(text)
        return path

    def run_it(self, *args):
        r = subprocess.run([sys.executable, "-I", self.root / "structure.py", *args], capture_output=True, text=True)
        return r.returncode, r.stdout + r.stderr

    def test_each_kind_is_listed_and_passes(self):
        self.assertEqual(LISTED, (self.root / "structure.txt").read_text().splitlines())
        self.assertEqual(0, self.run_it("--check")[0])

    def test_one_more_of_each_kind_fails_and_is_named(self):
        for name, old, new, line in (
                ("app/TermuxActivity", "    void onResume", "    void syncBar() {\n    }\n    void onResume", "update syncBar"),
                ("app/TermuxActivity", "        other.", "        refreshDock();\n        other.", "call refreshDock"),
                ("app/page/Page", "}\n", "    boolean mWasOpen;\n}\n", "state Page mWasOpen"),
                ("app/dock/Dock", "        void close", "        int width();\n        void close", "question Dock.Host width"),
                ("app/dock/Dock", "import", "import com.termux.app.TermuxActivity;\nimport", "pair app app/dock")):
            activity = ACTIVITY.replace("other", "com.termux.app.dock.Dock") if line.startswith("pair") else ACTIVITY
            self.java("app/TermuxActivity", activity)
            before = {"app/TermuxActivity": activity, "app/page/Page": PAGE, "app/dock/Dock": DOCK}[name]
            self.java(name, before.replace(old, new, 1))
            code, said = self.run_it("--check")
            self.assertEqual((1, True), (code, f"NEW   {line}" in said), said)
            self.java(name, before)

    def test_no_count_rises_for_another(self):
        self.java("app/dock/Dock", DOCK.replace("boolean isUp", "void isUp"))
        self.java("app/page/Page", PAGE.replace("}\n", "    boolean mWasOpen;\n}\n"))
        self.assertEqual(1, self.run_it("--write", "--moved")[0])

    def test_a_host_that_left_the_activity_takes_its_calls_along_in_the_count(self):
        self.java("app/TermuxActivity", ACTIVITY.replace("        refreshDock();\n        refreshDock();\n", "        refreshDock();\n"))
        self.java("app/DockHost", "package com.termux.app;\nfinal class DockHost {\n    void shown() {\n        mActivity.refreshDock();\n    }\n}\n")
        code, said = self.run_it("--check")
        self.assertEqual(0, code, said)
        self.assertNotIn("GONE", said)

    def test_a_class_in_a_module_of_its_own_still_counts(self):
        self.java("app/dock/Dock", "").unlink()
        self.java("app/dock/Dock", DOCK, "feature/dock")
        self.assertEqual(0, self.run_it("--check")[0])

    def test_two_files_of_one_path_both_count(self):
        for edition in ("termux", "trmx"):
            path = self.root / "app/src" / edition / "java/com/termux/app/page/Edition.java"
            path.parent.mkdir(parents=True)
            path.write_text("class Edition {\n    boolean mWasOpen;\n}\n")
        code, said = self.run_it("--check")
        self.assertEqual((1, True), (code, "NEW   state Edition mWasOpen (2 times)" in said), said)

    def test_the_refusal_names_the_count_that_rose(self):
        self.java("app/page/Page", PAGE.replace("}\n", "    boolean mWasOpen;\n}\n"))
        self.assertIn("state rose from 1 to 2", self.run_it("--write", "--moved")[1])


if __name__ == "__main__":
    unittest.main()
