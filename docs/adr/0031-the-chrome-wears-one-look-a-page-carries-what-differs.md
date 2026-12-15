---
status: accepted
date: 2026-11-19
supersedes: 0013 (each half wears its own Look); 0017 §2 where it gives a look value a page row; 0018 §3 (the kind row of the look grid)
amends: 0017 §1 (an element no longer carries every property: a surface may own Opacity and Blur, nothing else) and §3 (presence is still the override, in two places not six); 0029 §8 (a surface both ends share has one look, so nothing moves between looks; its second sentence stands); 0025 (the Terminal's pages share one background, not one look of the chrome)
---

# The chrome wears one look; a page carries what differs

Decided with the developer on 2026-11-19, in a review of the Appearance settings and a grilling
round after it. The rows, card by card, are in
`project-docs/active/appearance-one-look-2026-11-19.md`.

Since ADR 0013 a surface's glass could differ between Home and the Workspace, and the look grid of
ADR 0017 and 0018 kept that as a row per kind of page. The chrome stays put while pages move
(ADR 0023), so every chrome surface whose look differed had to be carried from one look to the
other in step with the swipe: the dock's sheet and frost, the bars' frost and ink, the keyboard's
bed, the top band. On `fix/wr-peek-blend`, nine of the fourteen crossing fixes of 11-18 and 11-19
correct something that can only happen when the two ends' looks differ, in about a thousand lines
of blend code and as many of tests. The editor paid as well: ten glass rows repeated on eight
cards, an Applies to row on four of them, about 170 places a value could be stored, and four
different answers to "what does a Global change do to a narrower value". What users had asked for
with a look per side was a darker terminal (2026-10-24), which is a property of the terminal's own
pages, not of the chrome around them. The shipped looks used the kind row for one value, the
keyboard's frost on Home.

We decided that **the chrome wears one look on every page, and a page carries what differs**.

## 1. Two places

A look value lives on **Global** or on one **surface**. There is no row for a page or a kind of
page. A surface's value is read from its own cell if it holds one, else Global, else the shipped
look. Presence is still the override (ADR 0017 §3): an absent key follows, and Reset deletes the
key.

## 2. What a surface may own

The status bar, the dock and the keyboard may each hold their own **Opacity** and **Blur** (the
Frost stop). A surface holding its own Blur wears that stop's grain; one following Global's Blur
wears Global's Grain (developer, 2026-11-19). The keyboard keeps its keys' opacity. Nothing ships
per surface: on a fresh install the keyboard wears Global's glass like the dock and the status bar
(developer, 2026-11-19). Tint and its colour, Grain,
Rim, Edge, Depth, Corners, Vibrancy and Margin are Global's alone. Widgets hold nothing: they wear
Global's glass while Glass widgets is on, and each widget still chooses for itself. Sheets (the
drawer, folders, menus, the command palette, notices) hold nothing either and wear Global with a
floor on opacity, set in code, so text over a busy page stays readable. The keyboard has no floor
and no rule of its own: floating or docked, it wears the same look.

## 3. Own stays

Nothing set on Global, a preset included, clears a surface's own value. This replaces "last change
wins" (2026-11-04), which existed because a moved slider became an own value without saying so.
An own value now shows a reset arrow in a fixed slot at its row's end; the same arrow in a surface
card's header puts that surface back on Global, and in the Global card's header every surface,
after asking once.

## 4. The Terminal's background is the page's own

The terminal's panes have **Opacity** and **Blur**, and the Terminal's pages have a **Wallpaper
dim** for everything around the panes. None of the three follows Global or takes a preset, and
they travel with the page as the ground and the pane slabs already do. The Terminal ships darker
than the chrome's glass. Home's pages have no wallpaper dim.

## 5. Glass shows the ground beneath it

Chrome glass draws the wallpaper dim of the page under it, the seam included while a page edge
passes beneath. A dimmed Terminal page therefore darkens the bars around it without the bars
holding a second look. This section is accepted as the intent and is prototyped before it is
built: if it cannot be drawn within the frame budget, the chrome keeps the same picture on every
page and this section is withdrawn, not the decision.

## 6. Words

**Global** replaces Base, in the app, the code, the docs and `launcherctl`. **Terminal** replaces
Workspace as the name of the side, its card and its rows.

## 7. Upgrading

Nothing is converted. The change ships with a one-time Appearance reset (`AppearanceReset.NUMBER`),
which drops every stored look value; the per-kind and per-page keys are deleted with it.

## Considered options

- **One look, plus a "Solid around the terminal" switch.** Rejected: the chrome would still have
  two looks, so every blend stays, for one case in place of ten properties.
- **Keep a look per side.** Rejected for the cost above.
- **A surface owns nothing.** Rejected: a keyboard that has to be more solid than the dock would
  need a rule in code where a slider is plainer.
- **A surface owns every property, everywhere.** Rejected: ten rows on each of three cards, most
  never touched, and a tint or rim per surface is not what makes a surface readable.
- **Global wins over own values.** Rejected once own values are marked and can be reset one by one
  or all at once.
- **The terminal's background follows Global until changed.** Rejected: it is the 10-24 complaint
  again, with the terminal darkening when something else was meant.

## Consequences

- `LookGrid` loses its kind and page rows; only Opacity and Frost keep an element column, for the
  status bar, the dock and the keyboard. `launcherctl look` loses `--kind` and `--page`.
- The crossing has no look to blend for a shared surface. What remains differs by shape or by
  presence, not by look: the Peek dock's card against the slab, the keyboard up at one end and
  down at the other, the rows each side shows.
- The editor has six cards (Global, Home, Terminal, Status bar, Dock, Keyboard) and no Applies to
  row. The Workspace, Widgets and Menus and dialogs cards go.
- A dock that is clear on Home and solid around the terminal is no longer possible, nor a surface
  with its own tint, grain, rim or corners.

- 2026-12-06 (ADR 0025, amended): the AI page is no longer one of the Terminal's pages for §4.
  It has no wallpaper dim, as Home's pages have none, and its pane wears a Home widget card's
  glass, not the terminal panes' Opacity and Blur.

- 2026-12-11 (amended, Terl): a Look owns how far the legibility floors lift it (its floor share):
  the bar's and keyboard's readable floor, the sheets' floor and the drawer's frost, and the
  windows' contrast floor. Frosted, Tinted, Solid and Custom wear them whole; Clear and Prism
  wear none, so their transparency reaches every surface, not only the Home widgets. Edit mode's
  own surfaces and the first-run tip card keep their floor in every Look.

- 2026-12-11 (amended again, Terl): surfaces stack in two tiers. The content layer (the Home
  widgets, the tiled windows) wears the Look as it is. A raised surface, one that stands over the
  content layer or over another raised one (the control bar, whose glass the palette grows in,
  with its pills and peek card; the keyboard; every sheet, menu and card in the sheets layer; the
  Floats), wears at least the Tint stop's Blur (12 dp) in every Look, so what is beneath it reads
  as colour, never as text under its own. Its Opacity, Tint and Grain stay the Look's, so Clear
  and Prism keep their thin tint and Prism its bend. A raised surface wears that Blur from its
  first frame wherever it stands, so its glass never changes while it opens, grows or moves. An
  own Blur set on the bar, the keyboard or the windows is worn as set, and an opaque surface needs
  no picture. Flat elements with no picture of their own that stand over text (the rename chip,
  the scrollback find strip) are fills of at least 85%. Research and alternatives:
  `docs/research/glass-layering-inventory-2026-12-11.md`,
  `docs/research/stacked-glass-guidance-2026-12-11.md`.

- 2026-12-12 (amended, Trmx): the Wallpaper dim (Wallpaper tint) belongs to the Workspaces and
  is set on the Workspace's card, not the Wallpaper card. It darkens the wallpaper around and
  between a Workspace's windows, and Home keeps its wallpaper at full brightness. A window is a hole
  in it: what is behind a pane is the panes' Opacity's to decide, so a pane looks the same at any
  tint. The Dock, the bars and the keyboard show it through their glass as §5 says, Live or stored
  alike, and their ink reads it; so do the sheets. A glass shows it whole, windows included: the
  palette grown from the bar, a sheet or a Floating keyboard over a window darkens evenly, as its
  Live blur of the page does, rather than showing the window as a sharp lighter shape. As the stack moves it travels with the Workspace, a soft seam on
  the Workspace's leading edge, and fades in where no Workspace stands (behind the Dock and the
  bars) (`WorkspaceGround`).

- 2026-12-15 (amended, Trmx): Home has a Wallpaper tint of its own (`home_wallpaper_dim`, 0 by
  default), set on the Home card, so a user can dim a bright wallpaper behind Home too. The
  developer's decision, reversing "Home keeps its wallpaper at full brightness" above. It is the
  ground of Home's pages and the AI page (which wears Home's look, so the two still read as one
  wall and their swipes keep their frozen pages layer), drawn by the ground strip like any
  page's ground. It never lies under a Workspace's tint: as the stack moves it fades out with the
  share the Workspace's tint fades in with (`WorkspaceGround.pageAlpha`), so on a Workspace only
  the Workspace's tint shows and a window is still a hole down to the wallpaper.

- 2026-12-15 (amended, Trmx): a built-in widget that wears glass may hold its own **Opacity**,
  so one widget can be more or less see-through than the rest. The developer's decision, after
  testers asked for a widget's background opacity to blend it with the wallpaper; §2's "Widgets
  hold nothing" no longer stands for that one number. Everything else about a widget's glass,
  Blur included, stays the Look's. A widget with no own value follows the Look, as a surface
  does, and the marker dot on its row puts it back. The value is reached only from a widget's
  card in Edit mode, never from a section or card of its own; Bare widgets, Glance, app widgets
  (the launcher draws no card behind those) and a widget whose Glass is Off show no slider. It
  lives in the widget's own record, under the key `glass_opacity` of its settings, so removing
  the widget removes it. A Look picked in Edit mode puts every widget back (the pick asks first,
  naming the widgets) as one Undo step with the Look; the first-launch flow's pick leaves a
  widget's own Opacity, since it names surfaces and not widgets, and the appearance reset scrubs
  it with the surfaces' own values. Cost: none. A widget's glass is the page's glass with one
  number changed: it draws from the same resident frame and asks the blur cache and the Live
  glass service for exactly what a widget following the Look asks.

  A per-widget **Blur** was built and left out (kept on the branch
  `feat/editor-widget-glass-blur`). Every widget's radius would be asked for on every chrome
  pass, shown or not, and each of Blur's seven non-zero stops is its own resident frame in the
  wallpaper blur cache: on pong the 5 and 7 dp stops were full-size frames (about 15.6 MB each;
  half size, about 4 MB, since 2026-12-15), not the quarter-size ones, so a few widgets could push the cache over its count cap and evict
  the page's own frame, and a drag crossing a stop with no frame resident shows a solid card
  until one is baked. It would take asking only for the radii of widgets that are attached, shown
  and wearing glass; keeping the old look until the new radius's frame is resident; a test that
  the cache's count and byte caps hold with every stop in use; and a decision on the
  full-size-frame cost at the 5 and 7 dp stops. A stored `glass_blur` from that build is ignored
  and cleared wherever `glass_opacity` is.

