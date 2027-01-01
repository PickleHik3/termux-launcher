#!/usr/bin/env python3
"""Cases for scripts/picture-pairs.py, on small pictures made here: no device.

  python3 -I scripts/test_picture_pairs.py"""
import gzip
import io
import os
import struct
import subprocess
import sys
import tarfile
import tempfile
import unittest

from PIL import Image

SCRIPT = os.path.join(os.path.dirname(os.path.abspath(__file__)), "picture-pairs.py")


def run(*args):
    done = subprocess.run([sys.executable, "-I", SCRIPT, *args], capture_output=True, text=True)
    return done.returncode, done.stdout + done.stderr


class Pairs(unittest.TestCase):
    def setUp(self):
        self.dir = tempfile.TemporaryDirectory()
        self.addCleanup(self.dir.cleanup)
        self.old, self.new, self.out = (os.path.join(self.dir.name, d) for d in ("old", "new", "out"))
        os.mkdir(self.old)
        os.mkdir(self.new)

    def put(self, folder, name, dots=(), size=(300, 600)):
        im = Image.new("RGB", size, (40, 50, 60))
        for at, colour in dots:
            im.putpixel(at, colour)
        im.save(f"{folder}/{name}.png")

    def made(self):
        return [f for f in os.listdir(self.out) if not f.startswith(".")]

    def compare(self):
        return run("pairs", self.old, self.new, self.out)

    def test_the_same_pictures_pass_and_leave_no_pair(self):
        for name in ("a", "b"):
            self.put(self.old, name)
            self.put(self.new, name)
        code, said = self.compare()
        self.assertEqual((code, said.strip()), (0, "2 of 2 pictures are the same"))
        self.assertEqual(self.made(), [])

    def test_one_pixel_one_level_off_is_a_difference_wherever_it_is(self):
        for at in ((0, 0), (150, 10), (299, 599)):
            self.put(self.old, "a")
            self.put(self.new, "a", [(at, (40, 50, 61))])
            code, said = self.compare()
            self.assertEqual(code, 1)
            self.assertIn(f"DIFFERS a  {at[0]},{at[1]} to {at[0] + 1},{at[1] + 1}", said)
            self.assertEqual(self.made(), ["a.png"])

    def test_only_the_picture_that_differs_is_named(self):
        for name in ("a", "b", "c"):
            self.put(self.old, name)
            self.put(self.new, name, [((5, 5), (0, 0, 0))] if name == "b" else [])
        code, said = self.compare()
        self.assertEqual(code, 1)
        self.assertEqual([line.split()[1] for line in said.splitlines() if line.startswith("DIFFERS")], ["b"])
        self.assertIn("2 of 3 pictures are the same", said)

    def test_places_far_apart_get_a_box_each(self):
        self.put(self.old, "a")
        self.put(self.new, "a", [((5, 5), (0, 0, 0)), ((6, 5), (0, 0, 0)), ((200, 500), (0, 0, 0))])
        self.assertIn("5,5 to 7,6; 200,500 to 201,501", self.compare()[1])

    def test_a_picture_on_one_side_only_fails(self):
        self.put(self.old, "a")
        self.put(self.new, "a")
        self.put(self.old, "gone")
        self.put(self.new, "come")
        code, said = self.compare()
        self.assertEqual(code, 1)
        self.assertIn("GONE gone: only the old side has it", said)
        self.assertIn("ADDED come: only the new side has it", said)

    def test_another_size_differs(self):
        self.put(self.old, "a")
        self.put(self.new, "a", size=(600, 300))
        code, said = self.compare()
        self.assertEqual(code, 1)
        self.assertIn("DIFFERS a  was 300x600, is 600x300", said)

    def test_the_old_is_on_the_left_and_above_when_wide_with_the_change_in_red(self):
        for size, new_at in (((300, 600), (312, 0)), ((600, 300), (0, 312))):
            self.put(self.old, "a", size=size)
            Image.new("RGB", size, (200, 210, 220)).save(f"{self.new}/a.png")
            self.compare()
            both = Image.open(f"{self.out}/a.png")
            self.assertEqual(both.size, (new_at[0] + size[0], new_at[1] + size[1]))
            self.assertEqual(both.getpixel((100, 100)), (40, 50, 60))
            self.assertEqual(both.getpixel((new_at[0] + 100, new_at[1] + 100)), (200, 210, 220))
            self.assertEqual(both.getpixel((1, 100)), (255, 0, 0), "the box of a change that fills the picture")

    def test_a_folder_with_files_of_someone_elses_is_left_alone(self):
        self.put(self.old, "a")
        self.put(self.new, "a")
        kept = os.path.join(self.dir.name, "old", "a.png")
        for out in (self.dir.name, self.old, os.path.join(self.new, "pairs")):
            code, said = run("pairs", self.old, self.new, out)
            self.assertNotEqual(code, 0)
            self.assertIn("in one another", said)
            self.assertTrue(os.path.exists(kept))
        os.mkdir(self.out)
        open(f"{self.out}/mine", "w").close()
        self.assertNotEqual(self.compare()[0], 0)
        self.assertEqual(self.made(), ["mine"])

    def test_a_mistyped_side_costs_nothing(self):
        self.put(self.old, "a")
        self.put(self.new, "a", [((5, 5), (0, 0, 0))])
        self.compare()
        self.assertNotEqual(run("pairs", self.old + "x", self.new, self.out)[0], 0)
        self.assertEqual(self.made(), ["a.png"])

    def test_no_picture_to_compare_fails(self):
        self.put(self.old, "a")
        self.assertNotEqual(self.compare()[0], 0)

    def test_an_earlier_runs_pairs_are_gone(self):
        self.put(self.old, "a")
        self.put(self.new, "a", [((5, 5), (0, 0, 0))])
        self.compare()
        self.put(self.new, "a")
        self.assertEqual(self.compare()[0], 0)
        self.assertEqual(self.made(), [])


class Unpack(unittest.TestCase):
    def tar(self, folder, raw):
        name = os.path.join(folder, "all.tar")
        with tarfile.open(name, "w") as tar:
            data = gzip.compress(raw)
            info = tarfile.TarInfo("light-1-home.gz")
            info.size = len(data)
            tar.addfile(info, io.BytesIO(data))
        return name

    def test_a_screencap_becomes_the_picture_it_was(self):
        with tempfile.TemporaryDirectory() as d:
            raw = struct.pack("<4I", 2, 1, 1, 0) + bytes((1, 2, 3, 255, 4, 5, 6, 255))
            self.assertEqual(run("unpack", self.tar(d, raw), d)[0], 0)
            self.assertEqual(Image.open(f"{d}/light-1-home.png").tobytes(), bytes((1, 2, 3, 4, 5, 6)))

    def test_half_a_screencap_is_refused(self):
        with tempfile.TemporaryDirectory() as d:
            self.assertNotEqual(run("unpack", self.tar(d, struct.pack("<4I", 2, 1, 1, 0) + bytes(4)), d)[0], 0)


if __name__ == "__main__":
    unittest.main()
