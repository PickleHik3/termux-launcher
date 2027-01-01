#!/usr/bin/env python3
"""Draws the launcher's own wallpapers and their thumbnails: tools/wallpapers/draw.py [NAME...]

Needs numpy, scipy and Pillow. Writes portrait.webp and thumbnail.webp under app/src/main/assets/wallpapers/NAME;
the landscape pictures are not drawn here. TrmxWallpapers knows its pictures by their bytes: before a drawn
one replaces a released one, add the released one's length and SHA-256 to TrmxWallpapers.EARLIER.
"""
import os, sys
from concurrent.futures import ProcessPoolExecutor
from importlib import import_module

HERE = os.path.dirname(os.path.abspath(__file__))
OUT = os.path.join(HERE, "..", "..", "app", "src", "main", "assets", "wallpapers")
NAMES = ("ridge", "dusk", "dune", "carbon")


def draw(name):
    sys.path.insert(0, HERE)
    from PIL import Image
    picture = import_module(name).picture
    to = os.path.join(OUT, name)
    picture.save(os.path.join(to, "portrait.webp"), quality=92, method=6)
    # What Home shows of it, as the tile's picture.
    picture.resize((144, 320), Image.LANCZOS, box=(162, 514, 162 + 1151, 514 + 2560)).save(
        os.path.join(to, "thumbnail.webp"), quality=88, method=6)
    return name


if __name__ == "__main__":
    with ProcessPoolExecutor(4) as pool:
        for done in pool.map(draw, sys.argv[1:] or NAMES):
            print("drawn:", done)
