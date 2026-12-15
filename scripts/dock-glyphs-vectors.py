#!/usr/bin/env python3
"""Write the Dock buttons' glyphs as vector drawables.

Reads every <name>.svg in the folder given (24-unit box, stroked paths only, as the glyph round
draws them) and writes app/src/main/res/drawable/ic_dk_<name>.xml in the same form as the
ic_rl_* cap glyphs: a white 2-unit round stroke the view tints. The SVGs are not kept in the
repository.

Run from the repository root:

    scripts/dock-glyphs-vectors.py <folder of svg>
"""

import os
import sys
import xml.etree.ElementTree as ET

OUT_DIR = "app/src/main/res/drawable"
SVG_NS = "{http://www.w3.org/2000/svg}"
EXPECTED = {"fill": "none", "stroke": "#FFFFFF", "stroke-width": "2", "stroke-linecap": "round",
            "stroke-linejoin": "round"}


def vector(svg_path):
    root = ET.parse(svg_path).getroot()
    if root.get("viewBox") != "0 0 24 24":
        raise ValueError("not a 24-unit box: " + svg_path)
    lines = ['<vector xmlns:android="http://schemas.android.com/apk/res/android" android:width="24dp" '
             'android:height="24dp" android:viewportWidth="24" android:viewportHeight="24">']
    for element in root:
        if element.tag != SVG_NS + "path" or not element.get("d"):
            raise ValueError("unexpected markup in %s: %s" % (svg_path, element.tag))
        for key, value in EXPECTED.items():
            if element.get(key) != value:
                raise ValueError("%s: %s is %s" % (svg_path, key, element.get(key)))
        lines.append('  <path android:strokeColor="#FFFFFFFF" android:strokeWidth="2" '
                     'android:strokeLineCap="round" android:strokeLineJoin="round" '
                     'android:fillColor="#00000000" android:pathData="%s"/>' % element.get("d"))
    if len(lines) == 1:
        raise ValueError("no path in " + svg_path)
    lines.append("</vector>")
    return "\n".join(lines) + "\n"


def main():
    if len(sys.argv) != 2 or not os.path.isdir(sys.argv[1]):
        sys.exit(__doc__)
    names = sorted(name[:-4] for name in os.listdir(sys.argv[1]) if name.endswith(".svg"))
    for name in names:
        with open(os.path.join(OUT_DIR, "ic_dk_%s.xml" % name), "w", encoding="utf-8") as handle:
            handle.write(vector(os.path.join(sys.argv[1], name + ".svg")))
    print("%d glyphs written" % len(names))


if __name__ == "__main__":
    main()
