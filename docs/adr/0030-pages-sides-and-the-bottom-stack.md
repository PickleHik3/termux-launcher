---
status: accepted
date: 2026-11-17
amends: 0023 §2 (what only one side has belongs to that side, not to each page; rows ride the keyboard's top across a crossing)
---

# Pages, sides and the bottom stack

> Amended 2026-12-24: the two sides' rows, the scene that paired them and the crossing between them
> are gone with the old Dock. What stands is the keyboard's part: one pure scene
> (`place/KeyboardScene`), one writer (`KeyboardRenderer`), and Home's keyboard memory kept per
> page.

Runs on the frame order of [ADR 0028](0028-one-frame-pipeline-a-view-property-has-one-writer.md).

ADR 0023 §2 said what only one page has travels with that page, but it was never built; a second
row host (a hidden copy promoted at the landing) was built instead. A Terminal to Home landing still
swapped the dock slab's picture, rows fell and rose in place, and with a floating terminal open on
Home the keyboard snapped up in one frame after a Home 2 to Terminal landing. The keyboard's numbers
had five owners, there was no page interface (six enums named page kinds), and a side owning rows
had no name.

## 1. One page contract

Every stop on the wall implements it: each Home page and each window (terminal, display, Assistant).
One `PageKind` (Home, Terminal, Display, Assistant) replaces the six kind sets. A page has:

- a kind and a **side**;
- its view, laid out once in its wall cell;
- a **rest**: a pure answer to what it asks of the chrome (keyboard up or down, the extra-keys target,
  the system IME, what the bars show, its look kind), tested without Android;
- on-front and off-front work, run once at the structure point;
- Back;
- a declaration of its own glass entries (panes, widgets, floats).

Pose is not a member: the wall's writer writes every page's slide and transition from the scene, and
the wall's hold-still is a Hold. Which page is in front and how far the seam has travelled are
snapshot state; one-time work (focus, the system IME, resuming a session) runs when the front page
changes, called by the pipeline and never from a wall callback.

## 2. Sides and ownership

A **side** is Home or the Workspace. Terminal, display and Assistant windows are Workspace pages.

| Owner | Owns |
|---|---|
| page | Home page: widget grid, glyph row. Terminal window: its panes. Display window: the X11 screen. Assistant: its chat |
| side | Home: apps row, A–Z row, search field, Home's own extra-keys bar. Workspace: extra keys, minimal-layout tab, the window chips |
| shared chrome | status bar, the stack's slab and the keyboard, the Home pill, the page switch panel (positioned from the scene) |

Each side owns its own extra-keys bar; when both show one, both travel. The page switcher key's cap
shows its own side's page, so a landing changes no cap. Floats and widgets are content of the Home
page they sit on.

## 3. Back is one chain

The host owns it: first anything raised over the page (a sheet, a menu, the Appearance editor, the
switch panel), then the front page, then the wall's default, Home page 1.

## 4. Rows travel with their side and ride the keyboard's top

Within a side rows stay put: Home 1 to Home 2 and Terminal to Display move no row, and a key set or
row layout changes in place (between pages of one side whose layouts differ, a landing may move rows
to their new edges and the guard counts nothing). Between sides rows move two ways at once, sideways
with their side and vertically glued to the keyboard's top. The stack's writer places them from the
scene. The glass slab belongs to the shared stack: it never slides, and its height and look blend
([ADR 0029](0029-each-glass-surface-keeps-one-picture.md) section 8). Rows carry no glass. Floating
follows the same rule with its own card geometry: the card stays put and blends, the rows inside
travel. Docked and Floating keep resolving geometry apart.

**A row is the stack's only when both ends of a crossing show it in the same place:** the same edge
and, along the bottom, the same side of the keyboard (over or under it). Otherwise it belongs to its
side and travels sideways with it. The extra-keys bar is always the Workspace's and the status bar
stays the stack's (`SideRows` decides per crossing). Nothing re-parents at the page change or the
settle; a row under the keyboard on one side may appear there once the keyboard has moved, rather
than slide.

Both sides' rows stay laid out and dressed at all times, on screen or off. A landing writes nothing
to a row; it switches touch and focus. A change that arrives mid-crossing (an app installed, a
badge, a key edit) applies when it happens. The landing guard covers rows as it covers materials.

The apps row stays whole as Home's row. Its crossing morph is deleted; the tick strip, the A–Z focus
targets and the lift targets are written by their owners from values it exposes. It exposes its rest
height and reads no other view's live geometry to place itself. Touch-time reads stay as input.

**On Home the keyboard does not lift the rows** (2026-11-21). "Glued to the keyboard's top" holds for
the Terminal's side only: Home's rows and Home's dock card keep the rect they have with the keyboard
down, and the keyboard (in-app or system) draws over them. The dock's lift the scene answers is zero
on Home (`place/HomeKeyboardCover.liftsRows`), and the parity test pins a Home row's drawn place to
its keyboard-down rect at every reveal. Rows both sides share blend from Home's place to the
Terminal's by Home's share of the scene. Floats and terminal widgets on Home meet the keyboard's own
top, not the dock's.

## 5. The stack's scene owns every keyboard number

One pure scene computes the keyboard's top, the dock's lift, flush absorption, the rows' and extra
keys' positions, the strip under the pill and the room left for the page. Its inputs come from the
snapshot: each side's rest, the seam's progress, the keyboard's measured height, and the system
IME's inset or animation progress. Every phase reads that one answer, with one parity test. The
keyboard module only reports its height.

- **The keyboard follows the seam.** In a crossing its height is a pure function of the seam's
  progress on the look's curve: a drag held halfway holds it halfway, reversing reverses it, and
  progress 1 is the arriving rest.
- **A page is sized for its own rest; a crossing never resizes anything.** A resize happens only when
  a page's own rest changes (the keyboard toggled on it, rotation, a window resized). Resume and
  focus never resize unless the rest changed. The guard counts "a crossing resized" and expects zero.
- **System IME.** On Android 11 and later its `WindowInsetsAnimation` progress is a snapshot input,
  so the dock and rows ride it up. Below 11 a named Hold with a backstop waits for the insets. Every
  path that shows the IME still calls `TermuxActivity.onSystemImeRequested()` first.
- **No reveal gate and no close correction.** The keyboard shows on the frame it is asked for.
- **A toggle at rest changes the room on the first frame.** Opening, the terminal shrinks on the
  first frame and the keyboard rises into the freed room. Closing, it grows on the first frame and
  the shell fills the uncovered rows as it redraws. The keyboard never waits on the shell.

## 6. The top stack

A top stack like the bottom one: one shared slab that stays put and blends, its own scene and
writer, the status bar's content on it, and the window chips as Workspace content sliding across it.
The bars' wallpaper twins move in, and they get no legibility correction.

## 7. Order

Pages move behind the contract in this order: Assistant, Home, Display, then Terminal.

## Consequences

- The activity loses the wall host, the chrome's commit on demand and the keyboard lift math.
- Home 2 to Terminal with a float open on Home is a named pong check: no keyboard snap, no second
  resize.
- Readers that find rows by the stack's ids (`DockDress`, `DockRowViews`, `CrossingViews`,
  `SurfaceLongPress`, `HelpTargets`) reach rows through their side.
