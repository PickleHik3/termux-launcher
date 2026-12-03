# Terl title bar: one thin glass bar per window, desktop tiles (2026-12-02)

Decided with the developer on 2026-12-02 (grilled one decision at a time). Amends
[`tiling-wall-2026-11-30.md`](tiling-wall-2026-11-30.md) ("The window pill", the tab group's tab
bar, the "As built" note on #496) and the Float's name strip. Terms are the glossary's; the
**titlebar** (glossary: Titlebar) now covers Terl windows too.

## Why

From the developer: the pill on the border needs two taps to reach the window's controls, which is
bad design. They want one persistent, very thin glass bar per window (the **titlebar**) with the tabs on the left and
a pill on the right: drag the pill and the window comes up at once, tap it and the controls show.
Tiles should look like desktop tiles, moving away from Material: nearly square corners and a
small gap.

## Decisions

1. **Every window has a titlebar.** An 18 dp glass bar flush with the window's top edge:
   terminals, Linux app windows, Workspace Floats and Home floats. A terminal added as a widget has
   none. The bar takes its 18 dp from the window (the terminal starts under it). Its outer corners
   follow the window's corners; the edge facing the window's content is a straight hairline.
2. **Top or bottom.** Edit mode's Workspace card gets a row "Title bar: Top | Bottom", Top by
   default; one choice for every window. At Bottom the bar sits flush with the window's bottom
   edge and everything that floats under the bar floats above it instead.
3. **Left: the name or the tabs.** A sole window shows its name (program title, else folder). A
   tab group shows its tabs there (shrinking as today: names while they fit, then icons beside the
   shown tab's name). A long press on a name (a tab's or a sole window's) opens Rename.
4. **Right: the window pill.** A short capsule centred in the bar's height with even padding from
   the bar's right inner edge. The focus colour on the focused window, dim on the others.
5. **Drag the pill: the window comes up at once.** No hold; past the touch slop it is carried. On a
   tab group the pill carries the whole group.
6. **Tap the pill: four buttons.** The pill grows into four glass buttons, 30 dp, floating just
   under the bar, right-aligned under the pill: minimise, maximise, float, close. Maximise is
   today's Maximised (the window fills the Workspace; the bar and dock stay). Nothing else: the
   chevron and the window card are gone from the pill. The buttons close on a tap anywhere else,
   Back, about 3 s without a touch, or once one is used. Close asks first when the shell is
   running a program, as the window card's Close does.
7. **Tabs.** A tap on another tab switches to it. A tap on the shown tab floats a small glass pill
   under it with Close for that tab only. Dragging a tab slides it along the tab row (it holds to
   the row's line for a little) to reorder; pulled further it tears away into a free carry,
   dropped by the usual rules.
8. **Carrying to the screen's edges.** Drops stay as today (a window's centre makes a group, its
   side splits it, a gap makes a new bay). Held against the left or right screen edge, the carry
   pages to the neighbouring bay (a new bay past the row's end). Held against the top or bottom
   edge it goes to the Workspace above or below, the way widgets move between pages; below the
   last Workspace a new one is made. Up into Home is blocked: windows never move onto Home by a
   carry.
9. **The window card** stays, reached from a hold on the window's pip in the Workspaces capsule
   (its only route now).
10. **Desktop tiles.** The Workspace card gets its own Corners row next to Gap, for windows and
    Home floats only. New installs: 4 dp corners, 4 dp gap, 8 dp of air at the Workspace's edges
    (was 14, 8 and 12). Home, the dock, the keyboard and cards keep Global's Corners on every page,
    so the dock never changes shape between Home and a Workspace. Existing installs keep what they
    have stored (shipped defaults stay pinned); no reset.
11. **Glass, from the glass service's kinds** (ADR 0021/0029/0031/0033):
    - the title bar wears the window's own glass, a step more tint, so it reads as part of the
      window;
    - the pill is a raised physical capsule, deeper and more refractive than the bar;
    - the four buttons and a tab's Close pill are real popup glass (the popup round's surface),
      reading as floating above everything.

## Replaced

The 44 x 5 dp resting pill on the border and its 96 x 22 dp touch area; the tab group's 26 dp tab
band; a Float's 22 dp name strip (the title bar moves a Float the same way); the pill tap opening
the window card.

## Build order

1. Title bar, pill, buttons and tab interactions on every window kind; the look settings (Workspace
   Corners, Title bar side, new defaults).
2. Carrying to the screen's edges (8).
