# Depth effects: choosing the front, and any widget behind the subject (2026-12-19)

Asked by the developer on 2026-12-19: a better Depth effects UI that lets any Android widget stand
in the depth layer; the clock must remember how it was set instead of going back to Minimal with
every new photo; choosing what is in front and what is behind must be easy to read; the first mask
smears on busy photos with floating particles. They are willing to simplify the UI and the
algorithms behind it. Mockup: `~/.cache/claude-tmp/.../depth-mock.png` (not kept; the picture is
described below).

## Decided (developer, 2026-12-19)

1. **The front is chosen by tapping things.** A photo starts with its main subject alone in
   front: floating particles and small pieces stay behind. **Choose front** dims what is behind
   and lights what is in front; a tap on a thing brings it forward or sends it back. Undo, Start
   over and Done close it. Gone: Fine tune's Less / slider / More, the finger button and the reset
   arrow (Undo and Start over take their place).
2. **One thing stands behind the subject:** any one widget (one of the launcher's own or an
   Android app's), or nothing. The wallpaper clock retires: the launcher's Clock widget takes its
   place ("clocks exist as widgets too, so one widget entry is enough"), and a clock set up before
   moves to the Clock widget with its face, date line, size and place. Both kinds land in this
   round (ADR 0064).
3. **It is look only.** Outside edit mode it takes no touches, as the clock does today. ADR 0044
   section 4 is amended: a widget may stand between the layers, as a picture of itself.
4. **It carries over.** What stands behind the subject, with its look, size and place, belongs to
   the launcher, not to one photo. A new photo's depth map is made on the user's word; once made,
   the widget is where it was. Tilt, its strength and Lock screen carry over the same way (the
   same rule: a choice of the user's, not a fact of the photo). Fixes: every new photo's clock
   went back to Minimal.

## The Depth effects card, after

| Row | What it does |
|---|---|
| **In front** · *Main subject ›* | Opens Choose front. |
| **Behind the subject** · *Clock ›* | Selects the widget that stands there (its card: its own settings, Replace, Remove); with nothing there, opens the Add sheet's widgets. |
| **Tilt** (and **Strength** while on) | Unchanged. |
| **Lock screen** | Unchanged (was "Set lock screen"). |

**Choose front:** the live picture with the back dimmed (about 55 %) and the front at full
light; a hint line, "Tap a thing to bring it forward or send it back"; a small card with Undo,
Start over and Done. Edit mode's other touches wait while it is open; Back is Done.

## Model

- **`DepthLook`** (launcher-wide, one value in the launcher's preferences): what stands behind
  the subject and where, Tilt, Strength, Lock screen. Read by the wallpaper, glass's composer and
  the Depth cards; written on Done. Seeded once from the active Layered photo's old per-photo
  values.
- **`LayeredStore.Choices`** keeps only what belongs to the photo: its front (what the make
  found, the taps over it) and how its layers were made. The old per-photo clock, tilt, strength
  and lock are read once, for the seed, and never written again.
- **Behind the subject** is one widget or none (`BehindWidget`): a launcher built-in (its kind and
  settings, drawn Bare) or an app widget (its id on the depth widget host, its provider). Size and
  place are shares of the home view.

## Drawing a widget behind the subject

The wallpaper's own view and glass's composer draw one **middle layer** between the background
and the subject, through one interface: the clock's art, or a widget's picture.

- A widget is hosted like a Home widget, in a container that is attached to the window (so it
  gets its updates) and never drawn by the view system; nothing in it takes touches.
- When it changes, it is recorded again into a picture, at most once a second; the wallpaper
  view draws the picture. Glass's composed frame takes the latest picture at most once a minute
  (the clock's rule, ADR 0044 section 4).
- One widget, one picture of its box: memory is the widget's views plus one recording.

## The first mask

- **Main subject only:** of the hardened mask's regions, the largest stays and so does any
  region at least a quarter of its size; the rest go behind. The same rule applies to a depth
  cut. Pure and tested next to `LayeredMath.harden`.
- Taps keep their rules (`LayeredTaps`): a tap outside the front adds the object there, inside
  removes it, a tap on what a tap changed takes that tap back.
- A depth-cut photo (the subject model undecided or unavailable) keeps the level its make chose;
  nothing in the UI moves it any more.

## Stages

1. `DepthLook`: carry-over of the clock, Tilt, Strength and Lock screen.
2. Main subject only; Choose front; the Fine tune controls go.
3. Behind the subject: the middle layer, and any widget in it; the wallpaper clock retires
   (ADR 0064).
