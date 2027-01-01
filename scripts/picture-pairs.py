#!/usr/bin/env python3
"""Pictures of two builds, compared to the last pixel, for `app-driver.sh compare`.

  picture-pairs.py unpack TAR DIR      a tar of `screencap | gzip` files into DIR/NAME.png
  picture-pairs.py pairs OLD NEW OUT   the pictures of the same name that differ, each as OUT/NAME.png: old on the
                                       left and new on the right, or old above new when they are wide, with what
                                       differs in red. Exit 1 when one does, or is on one side only. OUT is a new
                                       or empty folder, or one of an earlier run, which is emptied"""
import glob
import gzip
import os
import shutil
import struct
import sys
import tarfile
from concurrent.futures import ProcessPoolExecutor

from PIL import Image, ImageChops, ImageDraw

CELL = 40       # px: places that differ and are closer than this are one box
TALL = 1500     # px of a pair's height, so a reader does not shrink it further
GAP = 12
MARK = ".picture-pairs"     # in every OUT: only a folder that has it is emptied


def picture(raw):
    """screencap's own format: width, height, format and colour space, then RGBA."""
    w, h, kind, _ = struct.unpack("<4I", raw[:16])
    if kind != 1 or len(raw) != 16 + w * h * 4:
        raise ValueError(f"not a whole RGBA picture: {w}x{h}, format {kind}, {len(raw)} bytes")
    return Image.frombuffer("RGBA", (w, h), raw[16:], "raw", "RGBA", 0, 1).convert("RGB")


def write(job):
    data, target = job
    picture(gzip.decompress(data)).save(target, compress_level=3)


def unpack(tar, into):
    os.makedirs(into, exist_ok=True)
    with tarfile.open(tar) as t:
        jobs = [(t.extractfile(m).read(), f"{into}/{os.path.basename(m.name)[:-3]}.png")
                for m in t if m.isfile() and m.name.endswith(".gz")]
    with ProcessPoolExecutor(8) as pool:
        list(pool.map(write, jobs))
    print(f"{len(jobs)} pictures in {into}")


def places(a, b):
    """A box around each place where the two differ, the largest first."""
    r, g, bl = ImageChops.difference(a, b).split()
    m = ImageChops.lighter(ImageChops.lighter(r, g), bl).point(lambda v: 255 if v else 0)
    if not m.getbbox():
        return []
    left = {(x, y) for y in range(-(-m.height // CELL)) for x in range(-(-m.width // CELL))
            if m.crop((x * CELL, y * CELL, (x + 1) * CELL, (y + 1) * CELL)).getbbox()}
    boxes = []
    while left:
        todo, place = [left.pop()], []
        while todo:
            x, y = todo.pop()
            place.append((x, y))
            near = {(x + i, y + k) for i in (-1, 0, 1) for k in (-1, 0, 1)} & left
            left -= near
            todo += near
        x0, y0 = min(p[0] for p in place) * CELL, min(p[1] for p in place) * CELL
        x1, y1 = (max(p[0] for p in place) + 1) * CELL, (max(p[1] for p in place) + 1) * CELL
        bx = m.crop((x0, y0, x1, y1)).getbbox()
        boxes.append((x0 + bx[0], y0 + bx[1], x0 + bx[2], y0 + bx[3]))
    return sorted(boxes, key=lambda b: (b[0] - b[2]) * (b[3] - b[1]))


def pair(job):
    """The line to print about one picture, or None when both sides are the same."""
    name, old, new, out = job
    a, b = (Image.open(f"{d}/{name}.png").convert("RGB") for d in (old, new))
    if a.size == b.size:
        boxes = places(a, b)
        if not boxes:
            return None
        more = f"; {len(boxes) - 4} smaller places" if len(boxes) > 4 else ""
        said = "; ".join("%d,%d to %d,%d" % x for x in boxes[:4]) + more
    else:
        boxes, said = [], "was %dx%d, is %dx%d" % (*a.size, *b.size)
    for im in (a, b):
        for x0, y0, x1, y1 in boxes:    # around the place, not over its edge, but never outside the picture
            ImageDraw.Draw(im).rectangle((max(0, x0 - 8), max(0, y0 - 8), min(im.width - 1, x1 + 8),
                                          min(im.height - 1, y1 + 8)), outline="red", width=4)
    wide = a.width > a.height
    k = min(1, TALL / (a.height + b.height + GAP if wide else max(a.height, b.height)))
    a, b = (i.resize((round(i.width * k), round(i.height * k))) for i in (a, b))
    at = (0, a.height + GAP) if wide else (a.width + GAP, 0)
    both = Image.new("RGB", (max(a.width, at[0] + b.width), max(a.height, at[1] + b.height)), "red")
    both.paste(a, (0, 0))
    both.paste(b, at)
    both.save(f"{out}/{name}.png")
    return f"DIFFERS {name}  {said}"


def empty(out, *kept):
    """Makes OUT an empty folder, and refuses one that holds anything but an earlier run's pairs."""
    real = os.path.realpath(out)
    for d in map(os.path.realpath, kept):
        if os.path.commonpath((real, d)) in (real, d):
            sys.exit(f"FAIL {out} and {d} are in one another: the pairs want a folder of their own")
    if os.path.isdir(out) and os.listdir(out) and not os.path.exists(f"{out}/{MARK}"):
        sys.exit(f"FAIL {out} holds files that are not from here: name a new or an empty folder")
    shutil.rmtree(out, ignore_errors=True)
    os.makedirs(out)
    open(f"{out}/{MARK}", "w").close()


def pairs(old, new, out):
    a, b = ({os.path.basename(f)[:-4] for f in glob.glob(glob.escape(d) + "/*.png")} for d in (old, new))
    if not a & b:
        sys.exit("FAIL no picture is on both sides")
    empty(out, old, new)
    for name in sorted(a ^ b):
        print(f"{'GONE' if name in a else 'ADDED'} {name}: only the {'old' if name in a else 'new'} side has it")
    with ProcessPoolExecutor(8) as pool:
        said = [s for s in pool.map(pair, [(n, old, new, out) for n in sorted(a & b)]) if s]
    print("\n".join(said + [f"{len(a & b) - len(said)} of {len(a | b)} pictures are the same"
                            + (f"; those that differ are in {out}" if said else "")]))
    return 1 if said or a ^ b else 0


if __name__ == "__main__":
    if sys.argv[1:2] == ["unpack"] and len(sys.argv) == 4:
        sys.exit(unpack(*sys.argv[2:]))
    if sys.argv[1:2] == ["pairs"] and len(sys.argv) == 5:
        sys.exit(pairs(*sys.argv[2:]))
    sys.exit(__doc__)
