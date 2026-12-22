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

## 2026-12-07: the bar meets the content

Decision 1 said the edge facing the content is a straight hairline. It was replaced on 2026-12-04 by a
6 dp fade of the bar's tint into the body (`TitleBar.seamFade`); a hairline and a hard tint edge had drawn
a dark seam (pong). That lived only in a code comment; this records it. The fade itself looks bad over
a content whose own top row is solid, so the bar now joins it (`TitleBarJoin`, pure and tested):

- **Shell window, facing row one solid colour** (a full-screen app's bar: tmux, nvim, htop): the bar
  takes that colour as the terminal draws it (a cell background is opaque whatever Windows Opacity
  says) and draws no fade. Tab labels, icons, the pin and the pill take light or dark ink by the
  colour's luminance (`TitleBarJoin.ink`); the focused window's pill keeps its accent.
- **Shell window otherwise** (a plain prompt, a row of mixed colours, a cell on the default
  background): unchanged, fade included.
- **Linux window, facing row one solid colour** (a GTK or Qt app with a plain header): the bar takes
  that colour exactly as a shell's does (same rule, `TitleBarJoin`; no second copy), no fade, ink by
  luminance. The Wayland host reads it (below).
- **Linux window otherwise** (a gradient or rounded client-drawn header, a translucent row, any window
  with subsurfaces or popups, or a row the host cannot read) and **X11 Display, always** (a single
  pane): the bar ends in a straight edge, no fade, no hairline; colour unchanged (the window tint). A
  floated window's backing drops its matching ground fade.
- **Assistant card:** unchanged.
- The row that touches the bar is the one sampled: the top visible row with the bar at Top, the
  bottom one at Bottom. A tab group uses its shown tab.
- The sampler is the terminal's existing edge-colour pass (`TerminalView.computeEdgeColors`), now
  also run for a second reader, `EdgeRowListener`, that the window frame sets while its bar is a
  shell's. It runs with the Wallpaper colors preference off and paints no margin. It adds a pass of
  rows plus columns cells only when the terminal draws, and tells the bar only when the colours
  changed.
- **Reading a Wayland window** (`wayland-host/src/edge_rows.rs`): when the host posts a frame it reads
  the first and the last row of the part of the buffer the window shows (the window geometry, stride,
  offset and format honoured; a dmabuf inside its existing sync bracket) and asks if each is one
  opaque colour: every pixel the same word, XRGB opaque, ARGB at alpha 255. It stops at the first
  differing pixel and allocates nothing. The answer (`0xFFRRGGBB`, or 0) is told to the launcher only
  when it changes (`Handover::posted_edges`, like the opacity), through `onWindowEdgeRows` to
  `TilingDesktop.linuxEdgeRows`, which keeps it by host window id and hands it to the frame showing
  the window. A tree with subsurfaces answers none, as a part may cover the row; a menu or tooltip over the
  window leaves the row it had (12-22). The
  host ignores `wl_surface.set_buffer_transform` and shows the buffer as it is, so the rows read are
  the rows shown. Both edges are read, so a bar at Bottom wears the bottom row. The bar wears the colour as read, as a shell's does,
  so a Linux window drawn below 100 percent opacity may show a bar a little more solid than its row.
- X11 Display is not read: it is one pane and its bar stays straight.
- 2026-12-22 (#547): the bar no longer follows every sample. Matrix rain, or a Linux window whose first
  row or popup comes and goes, made the row solid in one frame and not in the next, and the bar
  blinked between the colour and its glass. `SteadyRow` holds what the bar wears, for shells and Linux
  windows alike: one colour giving way to another is followed at once, but gaining or losing a colour
  waits until the row has stood by it for 120 ms, or for 1 s when it had last changed under 1 s before.
  A pane, tab or side newly shown is worn as it first reads.
