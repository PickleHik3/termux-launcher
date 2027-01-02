#!/usr/bin/env python3
"""python3 -I test_moves.py: what moves.py lets pass as a move, in a repository of its own."""
import shutil
import subprocess
import sys
import tempfile
import unittest
from pathlib import Path

SCRIPT = Path(__file__).resolve().parent / "moves.py"
SRC = "src/main/java/com/termux/app/"
MARKED = "move the Dock\n\nRestructure: 2.2\nMove: pure\n\nCo-Authored-By: Someone <s@s>"   # as commits are written here
DOCK = """/* A licence. */
package com.termux.app.dock;

import android.view.View;

/** The Dock. */
public class Dock {

    int width() { return 1; }
}
"""
USER = """package com.termux.app.page;
import com.termux.app.dock.Dock;
// see /* this
class Page { Dock d; }
"""


class Moves(unittest.TestCase):
    def setUp(self):
        self.root = Path(tempfile.mkdtemp())
        self.addCleanup(shutil.rmtree, self.root)
        self.git("init", "-q", "-b", "trunk")
        for key, value in (("user.name", "t"), ("user.email", "t@t"), ("claude.mainBranch", "trunk"), ("commit.gpgsign", "false")):
            self.git("config", key, value)
        self.write("app/" + SRC + "dock/Dock.java", DOCK)
        self.write("app/" + SRC + "page/Page.java", USER)
        self.write("app/icon.png", "\0one")
        self.commit("start")
        self.git("checkout", "-q", "-b", "work")

    def git(self, *args):
        subprocess.run(["git", "-C", self.root, *args], check=True, capture_output=True)

    def write(self, path, text):
        (self.root / path).parent.mkdir(parents=True, exist_ok=True)
        (self.root / path).write_text(text)

    def move(self, dock=DOCK, user=USER):
        """The Dock to a module and a package of its own, and its user's import after it."""
        (self.root / "app" / SRC / "dock/Dock.java").unlink()
        self.write("feature/dock/" + SRC + "bar/Dock.java", dock.replace("app.dock;", "app.bar;"))
        self.write("app/" + SRC + "page/Page.java", user.replace("app.dock.Dock", "app.bar.Dock"))

    def commit(self, message):
        self.git("add", "-A")
        self.git("commit", "-q", "-m", message)

    def check(self, *args):
        r = subprocess.run([sys.executable, "-I", SCRIPT, *args], cwd=self.root, capture_output=True, text=True)
        return r.returncode, r.stdout + r.stderr

    def refused(self, *said):
        self.commit(MARKED)
        code, out = self.check()
        self.assertEqual(1, code, out)
        for s in said:
            self.assertIn(s, out)

    def test_paths_packages_and_imports_are_a_move(self):
        self.move(DOCK.replace("import android.view.View;\n", "import android.view.View;\n\nimport com.termux.app.dock.Left;\n"))
        (self.root / "app/icon.png").rename(self.root / "feature/dock/icon.png")
        self.commit(MARKED)
        self.assertEqual((0, "moves: 1 looked at, 0 not pure\n"), self.check())

    def test_one_edited_line_is_not(self):
        self.move(DOCK.replace("return 1", "return 2"))
        self.refused("bar/Dock.java: edited", "-    int width() { return 1; }", "+    int width() { return 2; }")

    def test_nor_is_an_edit_in_a_file_that_stayed(self):
        self.move(user=USER.replace("see", "look at"))
        self.refused("page/Page.java: edited")

    def test_nor_is_a_line_that_only_looks_like_an_import(self):
        self.move(DOCK.replace("    int", "import gone.Away;\n    int"))
        self.refused("bar/Dock.java: edited")

    def test_nor_is_a_new_file_or_one_that_went(self):
        self.move()
        self.write("feature/dock/build.gradle", "x")
        (self.root / "app/icon.png").unlink()
        self.refused("feature/dock/build.gradle: new", "app/icon.png: gone")

    def test_nor_is_an_import_of_another_class_of_the_same_name(self):
        self.move(DOCK.replace("android.view.View", "my.own.View"))
        self.refused("View was android.view.View and is my.own.View")

    def test_nor_is_another_wildcard(self):
        self.write("app/" + SRC + "dock/Dock.java", DOCK.replace("view.View", "view.*"))
        self.commit("a wildcard")
        self.write("app/" + SRC + "dock/Dock.java", DOCK.replace("view.View", "text.*"))
        self.refused("* was android.view.* and is android.text.*")

    def test_a_wildcard_follows_a_package_that_moved(self):
        self.git("checkout", "-q", "trunk")
        self.write("scripts/Talk.java", "import com.termux.app.dock.*;\nclass Talk { Dock d; }\n")
        self.commit("a user of the whole package")
        self.git("checkout", "-q", "-B", "work")
        self.move()
        self.write("scripts/Talk.java", "import com.termux.app.bar.*;\nclass Talk { Dock d; }\n")
        self.commit(MARKED)
        self.assertEqual(0, self.check()[0])

    def test_a_commit_without_a_message_is_no_trouble(self):
        self.git("commit", "-q", "--allow-empty", "--allow-empty-message", "-m", "")
        self.assertEqual((0, "moves: 0 looked at, 0 not pure\n"), self.check())

    def test_a_moved_file_takes_the_resources_of_its_new_module(self):
        self.write("app/" + SRC + "page/Page.java", USER.replace("import", "import com.termux.R;\nimport"))
        self.write("app/" + SRC + "dock/Dock.java", DOCK.replace("import android", "import com.termux.R;\nimport android"))
        self.git("checkout", "-q", "trunk")
        self.commit("resources")
        self.git("checkout", "-q", "-B", "work")
        self.move(DOCK.replace("import android", "import com.termux.dock.R;\nimport android"), USER.replace("import", "import com.termux.R;\nimport"))
        self.commit(MARKED)
        self.assertEqual((0, "moves: 1 looked at, 0 not pure\n"), self.check())
        self.write("app/" + SRC + "page/Page.java", USER.replace("import", "import com.termux.dock.R;\nimport"))
        self.refused("R was com.termux.R and is com.termux.dock.R")

    def test_what_comes_in_with_the_release_branch_is_not_this_branchs(self):
        self.move()
        self.commit("a rename over there")
        self.git("update-ref", "refs/remotes/origin/v2-redesign", "HEAD")
        self.assertEqual((0, "moves: 0 looked at, 0 not pure\n"), self.check())

    def test_nor_is_a_mode(self):
        self.move()
        (self.root / "app/icon.png").chmod(0o755)
        self.refused("app/icon.png: its mode went from 100644 to 100755")

    def test_a_rename_without_the_mark_is_named(self):
        self.move()
        self.commit("move the Dock quietly")
        code, out = self.check()
        self.assertEqual(0, code)
        self.assertIn("not marked as a move", out)
        self.assertEqual(0, self.check("HEAD")[0])

    def test_a_branch_can_be_named_from_elsewhere(self):
        self.move(DOCK.replace("return 1", "return 2"))
        self.commit(MARKED)
        self.git("checkout", "-q", "trunk")
        self.assertEqual((0, "moves: 0 looked at, 0 not pure\n"), self.check())
        self.assertEqual(1, self.check("trunk..work")[0])


if __name__ == "__main__":
    unittest.main()
