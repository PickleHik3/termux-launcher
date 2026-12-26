# A single window without a frame (2026-12-16)

Decided in the grill of 2026-12-16 (board session "A single window without a frame", 17 questions,
confirmed with the go-ahead to build). A window of one tile shows its terminal or Linux app edge to
edge, as Termux does; the first split brings today's frames back.

## When a window goes bare

| Window holds | Looks |
|---|---|
| One pane | Bare |
| One tab group, alone | Bare, its tabs on the title line |
| Two or more tiles | Today's frames on every tile |
| A Float | Always framed |
| A pane maximised in a split | Framed, as today |
| A Linux app (Wayland, X11, the Display) | Same rules as a terminal |

- Every new window and every new Workspace starts bare.
- The first split frames every tile of that window; back to one tile, it is bare again.
- Settings: **Frame a single pane** ("Show the border and title bar when a window holds one pane."),
  Edit mode › Workspace › Shape, under Title bar position. Off (bare) for new installs; existing
  installs are pinned on (framed) once, by `PaneLookPin` with its own marker (an install that already
  adopted the shipped defaults would never run them again). A `Notes:` line names the switch.
- Only where one window shows at a time (a phone, portrait). A wide view that shows windows side by
  side keeps them framed.

## How a bare window looks

- No rim, no corners, no margin. The window's ground runs edge to edge, behind both bars and round
  Floating's bars (no wallpaper strips).
- Text sits about 2 dp from the screen's sides.
- **Only lines that scrolled away run under the top row.** The screen the shell and programs see
  always starts below the bar, so the bar never resizes the shell. Full-screen programs (alternate
  screen) show plain ground under the bar. Built in the app alone; no shell config is touched.
- **Docked:** old lines show in the top row's round bottom corners. Below 5 dp the row's bottom
  corners are square and the text is cut straight.
- **Live glass** is followed as it really runs (`LiveBlurPolicy.live`), not the switch alone. While it
  runs, old lines show through the top row, blurred, on Floating and on Docked. While it is out,
  Floating's text starts below the bar (Docked keeps its corners).
- Old lines stop at the bottom of Android's status bar, never under the clock.
- Text never runs under the Dock.
- **The terminal's look runs to all four edges** (the developer, 2026-12-16): behind Android's
  status bar, under and around the Dock and the keyboard, under the navigation pill, no brighter
  areas. While a bare window is in front, the Workspace's ground layer paints the terminal's own
  ground in place of the Wallpaper tint everywhere outside the window, at full strength under the
  bars too (the bars' lighter tint is set aside for a bare window), and every glass reads it as it
  reads the tint. Chosen over drawing the pane itself past its view; accepted: behind the status
  bar the wallpaper is not blurred as the pane's is.
- **Linux apps** start below the bar, never under it; the bar and its corners show plain ground.

## The window's glass to every edge (2026-12-17)

The owner, after seeing the Workspace's Opacity and Blur reach only the terminal (behind the status
bar and the navigation handle a flat tint over the sharp wallpaper). This overturns "accepted:
behind the status bar the wallpaper is not blurred" above.

- **Window's glass under all.** Around a bare window the screen wears the window's own glass at the
  Workspace's Opacity and Blur: the ground strip draws the window's stored glass (the panes' frame,
  no pixels of its own) under its ground, the windows cut out (`GroundStripView.setBareGlass`).
- **The chrome looks through the window.** The Dock, the keyboard and the top row see the window's
  frost behind them and their own Opacity and Blur add on top: Live glass records the strip; stored
  glass no blurrier than the window draws the window's glass under its tint
  (`GroundUnderGlass.setOwnBlurDp`), a blurrier one keeps its own frost. A glass whose own frame
  bends (Prism, a clear keyboard) draws its bend, edge and rim in that frame: the window's glass
  reaches it as its tint only, and the keyboard takes its frame at the window's Blur where that is
  blurrier, so it bends the window's frost as the Dock does (2026-12-18). A Clear or Prism Dock reads
  as its edge light over the frost, never a sharp hole. Rejected: the chrome sees the raw wallpaper;
  the chrome takes the Workspace's glass.
- **Linux apps too.** A bare Linux app or card window reports what it wears (`BareGround`): its glass
  tinted at the Opacity, or its flat tint at full Opacity.
- **The Workspace card** dims Border colour, Wallpaper tint, Dim other windows, Corner radius and
  Padding while a bare window stands in front, still movable, under "Shows on split windows."
- **Flipping Frame a single pane** moves as the first split does; the lone pane is framed where it
  stands, not opened again (`TilingDesktop.splitOpened`). The ground cross-fades over the same time
  and the rows fade with it.
- Owed on pong: the Live route (the emulators run none), and the flip's motion at speed.

## The title line

| Title bar position | Bare window | Framed panes |
|---|---|---|
| Top | A thin line joined under the top row, same glass, hairline between | Today's title bar on each pane's top |
| Bottom | A thin line joined to the top of the Dock | Today's, on each pane's bottom |
| Off (new) | No line | No title bars; rim and corners stay; keys and Overview move, tab and close |

- The line holds what a title bar holds: the name or the tabs, and the pane pill.
- When the bar it joins holds nothing, the line stands alone in that bar's place: under Android's
  status bar at the top; on the keyboard or the screen's bottom edge at the bottom.
- Needs attention / finished: the bell or tick sits on the line before the pill, and the line glows
  amber. With Off, the Dock's window pip carries it (it already does).
- Floating (carried over from Docked, not asked): the line joins the floating top row's card, in the
  same glass.

## Motion

| Change | What moves |
|---|---|
| First split | One motion: text slides out from under the bar, margins and corners grow, the rim fades in, the new pane opens; the app's split timing |
| Back to one tile | The same, reversed; old lines go back under the bar |
| Swipe between a bare and a split window | The title line slides out from under the top row with the finger, by a clip, no layout per frame; a swipe let go puts it back |
| Live glass starts or stops | The band of old lines fades in or out; the shell is not resized |

## Left open on purpose

- Exact timings and easing: the app's split motion, tuned on pong.
- How many old lines the band holds: follows the bar's height and the text size.
- Edit mode's miniature shows the bare look when the switch is off; how it draws it is a build detail.
- Home and its Floats are not touched.

## Build notes

- Slice 1 (2026-12-16): the switch, Title bar Off, the rule, and the bare geometry. Windows stand a
  screen apart while single windows are bare (`Metrics.withBare`), so a bare window's reach never
  covers its neighbour mid-swipe; framed-only layouts keep the tiles' gap between windows.
- Slice 2 (2026-12-16): a bare window's frame reaches up to Android's status bar (`TilingDesktop`'s
  bare reach); its ground runs behind the top row. A terminal with no top bar of its own keeps its
  grid below the row (`HostedFloatSlot.textTopInsetPx`, so the shell is never resized) and draws its
  scrolled-away lines above it (`TerminalView.setHistoryBand`, none on the alternate screen). They
  show when Docked or while Live glass runs (`TilingDesktop.setTopRowShowsHistory`). A Linux app, a
  card, or a terminal under its own top title bar starts below the row, the title bar standing
  there too. A Docked row's corners are square under 5 dp (`ControlBarMorph.dockedRowCornerPx`). A
  bare pane's glass has every edge a seam, so no light-model edge runs down the screen's sides. A
  bare pane folded over the keyboard stays edge to edge (`Windows.bareOverFold`).
- Slice 3, top (2026-12-16): the title line is a view in the chrome layer behind the top row
  (`TitleLineView`, placed by `TitleLine`, owned by `ControlBar`). It wears the row's glass, square
  where it meets the row (the row's bottom corners go square, `ControlBarView.setLineBelow`) with a
  hairline between, and draws the bare pane's own bar (`TilingTabStrip` in line mode) where the pane
  stands. It takes no touch: the pane's bar stands right under it (`TilingDesktop.setTitleLineBand`),
  so tabs, pill and carries work as before. A bare terminal reaches up under row and line. With no
  row the line stands alone in its place (Docked from the screen's top; Floating as a card). Over
  Home it hides. The mark sits before the pill and the line glows amber for attention.
- Slice 3, bottom (2026-12-16): with the title bar at the bottom the line stands on the Dock's top
  (a second `TitleLineView`, behind the Dock in its parent), the Dock's top corners square while it
  does (`ControlBarView.setLineAbove`), keyboard up or down, Docked or Floating. The pane keeps the
  line's room along its bottom and fills it with its body's ground, so the line's round corners
  show the pane. With no Dock standing (hidden, palette open, Home), a side Dock,
  or the folded tabs on the Dock's top edge, the pane wears its own bar.
- Slice 4, first split (2026-12-16): a window turning bare or split on the page in front moves as
  a drop's landing does (`LandingSlide`, split mode): frames keep their layout and slide by their
  box, the opened pane opens out of the edge it shares, and each frame keeps its bare or framed
  look and its text where it stood until the single layout at the end, when the title line and the
  ground follow. Timing is the app's move (`StackMotion.MOVE_MS`); not yet seen at speed on pong.
- Slice 4, swipe (2026-12-16): while the row moves (finger, settle, a focus's scroll) the title line
  shows as much of its height as its bare windows show of themselves (`Page.lineShare`), cut by a
  clip from the bar it joins (`TitleLineView.setShare`), its parts drawn where their windows stand.
  A split window in front still hands its page's bare windows to the line, so the line comes out
  as the finger brings one in; at rest on the split window the share is none and the line hides.
- Slice 4, band fade (2026-12-16): the band of old lines fades in or out over 220 ms when it turns
  on or off on screen (`TerminalView.setHistoryBand`): it is drawn whole in a layer and thinned
  there, the frame's ground laid back under it; the grid and the session's rows never move. A
  pane leaving its slot drops the band at once.
- Slice 4, Edit mode (2026-12-16): the miniature draws the real Workspace scaled, so it shows the
  bare look or the frame as the switch turns, with no code of its own (seen on the office emulator).
- A swipe's stops are where the row rests on each window (`Windows.Box.stop`), not a bare window's
  widened box, whose left would read as the window before it.
- Owed on pong: the split motion at speed (the office emulator's frames cannot show it, and the
  landing's backstop is not scaled by Animator duration scale), the band fade (the office emulator
  runs no Live glass), and the amber glow (a bell's mark clears as its window comes in front).
- A terminal under a text top inset fills its margins with row 0's colours from row 0 down only, so
  no colour runs up under the bar.
- Seen on the office emulator: with small corners, the bottoms of the hidden line's glyphs show in
  the few pixels of grid slack under the row, as a dotted strip. Aligning the grid to the row is a
  possible follow-up.
