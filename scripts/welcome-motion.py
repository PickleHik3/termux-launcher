#!/usr/bin/env python3
"""Draws the terminal welcome's logo as it arrives, from the logo that ships: app/src/main/assets/motd/.

    scripts/welcome-motion.py            writes play-dark, play-light and settle beside the logos
    scripts/welcome-motion.py --sheet F  also draws every frame into the picture F, to look at

A cursor blinks after the prompt, runs on as the house's floor, wall and roof, hops off the roof's end
and opens into the x, while the name fades in. play-* holds the frames as Kitty graphics commands,
ready to print: the terminal plays them once and rests on the last, which is the logo itself. settle
deletes every frame but that one, so nothing of the animation stays in memory.
"""
import base64, io, math, sys
from pathlib import Path
from PIL import Image, ImageChops, ImageDraw

HERE = Path(__file__).resolve().parent.parent / "app/src/main/assets/motd"
W, H, FRAMES, MS = 448, 168, 38, 33
IMAGE = 0x74726D78  # "trmx": one image in the terminal, whichever program else draws there
CHUNK = 4000
# The mark of ic_service_notification, in its 108 box, and where that box stands in the picture.
SCALE, LEFT, TOP, PEN, SS = 160 / 108, -21, 4, 7.5, 4
CHEVRON = [(20.8, 17.9), (40.7, 42.2), (20.8, 63.5)]
HOUSE = [(19.8, 88.2), (87.3, 88.2), (87.3, 66.4), (53, 31)]
DOOR = [(70.2, 88.2), (70.2, 75.9)]
X_AT, X_ARM = (84, 25.1), 8.6
NAME_FROM = 133
COLOURS = {"dark": ((0x13, 0xC8, 0xF5), (0x05, 0xE2, 0x7C)), "light": ((0x00, 0x7A, 0x99), (0x00, 0x89, 0x56))}


def part(t, a, b): return min(1.0, max(0.0, (t - a) / (b - a)))
def ease_out(t): return 1 - (1 - t) ** 3
def ease(t): return 4 * t ** 3 if t < .5 else 1 - (2 - 2 * t) ** 3 / 2
def at(p): return ((p[0] * SCALE + LEFT) * SS, (p[1] * SCALE + TOP) * SS)


def stroke(draw, points, share=1.0):
    """The first `share` of a line through `points`, with round ends and corners."""
    if share <= 0: return
    pts, r = [at(p) for p in points], PEN * SCALE * SS / 2
    left = share * sum(math.dist(a, b) for a, b in zip(pts, pts[1:]))
    ends = [pts[0]]
    for a, b in zip(pts, pts[1:]):
        d = math.dist(a, b); k = min(1.0, left / d) if d else 1.0
        end = (a[0] + (b[0] - a[0]) * k, a[1] + (b[1] - a[1]) * k)
        draw.line([a, end], fill=255, width=round(2 * r)); ends.append(end); left -= d
        if left <= 0: break
    for x, y in ends: draw.ellipse([x - r, y - r, x + r, y + r], fill=255)


def gradient(theme):
    (x0, y0), (x1, y1) = [(p * SCALE + LEFT, q * SCALE + TOP) for p, q in ((20, 18), (88, 88))]
    dx, dy = x1 - x0, y1 - y0; a, b = COLOURS[theme]; out = Image.new("RGB", (W, H)); px = out.load()
    for y in range(H):
        for x in range(W):
            k = min(1, max(0, ((x - x0) * dx + (y - y0) * dy) / (dx * dx + dy * dy)))
            px[x, y] = tuple(round(m + (n - m) * k) for m, n in zip(a, b))
    return out


def frame(t, logo, colours):
    mask = Image.new("L", (W * SS, H * SS)); d = ImageDraw.Draw(mask)
    stroke(d, CHEVRON)
    if not .07 < t < .16: stroke(d, HOUSE, .16 + .84 * ease(part(t, .18, .62)))
    stroke(d, DOOR, ease_out(part(t, .52, .70)))
    hop, opens = part(t, .60, .78), max(.02, ease_out(part(t, .78, .93)))
    if 0 < hop < 1:
        u, v = 53 + (X_AT[0] - 53) * hop, 31 + (X_AT[1] - 31) * hop - 68 * hop * (1 - hop)
        stroke(d, [(u, v), (u, v)])
    elif hop >= 1:
        for s in (1, -1):
            a = X_ARM * opens; stroke(d, [(X_AT[0] - a, X_AT[1] - a * s), (X_AT[0] + a, X_AT[1] + a * s)])
    out = colours.convert("RGBA"); out.putalpha(mask.resize((W, H), Image.LANCZOS))
    shown = ease_out(part(t, .50, .95))
    if shown > 0:
        name = Image.new("RGBA", (W, H)); name.paste(logo.crop((NAME_FROM, 0, W, H)), (NAME_FROM - round(10 * (1 - shown)), 0))
        name.putalpha(name.getchannel("A").point(lambda a: round(a * shown)))
        out.alpha_composite(name)
    return out


def png(image):
    """A palette keeps a frame of two colours and their soft edges at a quarter of the size."""
    out = io.BytesIO(); image.quantize(128, method=Image.Quantize.FASTOCTREE, dither=Image.Dither.NONE).save(out, "PNG", optimize=True)
    return out.getvalue()


def command(first, following, data):
    text = base64.b64encode(data).decode(); parts = [text[i:i + CHUNK] for i in range(0, len(text), CHUNK)]
    return "".join(f"\033_G{first if i == 0 else following},m={int(i < len(parts) - 1)};{p}\033\\" for i, p in enumerate(parts))


def main():
    sheet, most = [], 0
    for theme in COLOURS:
        logo, colours = Image.open(HERE / f"{theme}.png").convert("RGBA"), gradient(theme)
        shots = []  # (picture, how long it stands)
        for i in range(FRAMES):
            shot = frame(i / (FRAMES - 1), logo, colours) if i < FRAMES - 1 else logo
            if shots and ImageChops.difference(shots[-1][0], shot).getbbox(alpha_only=False) is None: shots[-1][1] += MS
            else: shots.append([shot, MS])
        out = ""
        for i, (shot, ms) in enumerate(shots):
            data = (HERE / f"{theme}.png").read_bytes() if i == len(shots) - 1 else png(shot)
            if i == 0:
                out += command(f"a=T,i={IMAGE},f=100,c=16,r=3,C=1,q=2", "q=2", data)
                # Loading: it plays what has come and waits on the last frame.
                out += f"\033_Ga=a,i={IMAGE},r=1,z={ms},s=2,q=2\033\\"
            else: out += command(f"a=f,i={IMAGE},f=100,z={ms},q=2", "a=f,q=2", data)
        (HERE / f"play-{theme}").write_text(out)
        most = max(most, len(shots)); sheet.append([s for s, _ in shots])
        print(theme, len(shots), "frames,", sum(ms for _, ms in shots), "ms,", round(len(out) / 1024), "KB")
    (HERE / "settle").write_text(f"\033_Ga=d,d=f,i={IMAGE},r=1,q=2\033\\" * (most - 1))
    if "--sheet" in sys.argv:
        cols = 8; rows = [math.ceil(len(s) / cols) for s in sheet]; out = Image.new("RGB", (cols * 224, sum(rows) * 84)); y = 0
        for shots, n, bg in zip(sheet, rows, ("#0E1A15", "#FEFDF1")):
            out.paste(bg, (0, y, out.width, y + n * 84))
            for i, s in enumerate(shots):
                s = s.resize((224, 84), Image.LANCZOS); out.paste(s, (i % cols * 224, y + i // cols * 84), s)
            y += n * 84
        out.save(sys.argv[sys.argv.index("--sheet") + 1])


if __name__ == "__main__": main()
