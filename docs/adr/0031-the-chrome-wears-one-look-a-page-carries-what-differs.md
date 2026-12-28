---
status: accepted
date: 2026-11-19
supersedes: 0013; 0017 §2 where it gives a look value a page row; 0018 §3 (the look grid's kind row)
amends: 0017 §1 (a surface may own Opacity and Blur, nothing else) and §3 (presence is still the override, in two places); 0029 §8 (a shared surface has one look, so nothing blends between looks); 0025 (the Terminal's pages share one background, not one look)
---

# The chrome wears one look; a page carries what differs

The rows, card by card, are in `project-docs/active/appearance-one-look-2026-11-19.md`.

Since ADR 0013 a surface's glass could differ between Home and the Workspace, with a look row per
kind of page. The chrome stays put while pages move (ADR 0023), so every chrome surface whose look
differed had to be carried from one look to the other in step with the swipe (the dock's sheet and
frost, the bars' frost and ink, the keyboard's bed, the top band). That cost about a thousand lines
of blend code and as many of tests, and most crossing fixes were for things that can only happen
when the two ends' looks differ. The editor paid too: ten glass rows repeated on eight cards, an
Applies to row, about 170 places a value could be stored. What users wanted with a look per side was
a darker terminal, which is a property of the terminal's own pages, not of the chrome around them.

We decided that **the chrome wears one look on every page, and a page carries what differs**.

## 1. Two places

A look value lives on **Global** or on one **surface**. There is no row for a page or a kind of
page. A surface's value is read from its own cell if it holds one, else Global, else the shipped
look. Presence is the override (ADR 0017 §3): an absent key follows, and Reset deletes the key.

## 2. What a surface may own

The status bar, the dock and the keyboard may each hold their own **Opacity** and **Blur** (the
Frost stop). A surface holding its own Blur wears that stop's grain; one following Global's Blur
wears Global's Grain. The keyboard keeps its keys' opacity. Nothing ships per surface: on a fresh
install the keyboard wears Global's glass like the dock and the status bar. Tint and its colour,
Grain, Rim, Edge, Depth, Corners, Vibrancy and Margin are Global's alone. Widgets hold nothing
(except the one number in the amendments below): they wear Global's glass while Glass widgets is on,
and each widget still chooses for itself. Sheets (the drawer, folders, menus, the command palette,
notices) hold nothing and wear Global with a floor on opacity, set in code, so text over a busy page
stays readable. The keyboard has no floor and no rule of its own: floating or docked, it wears the
same look.

## 3. Own stays

Nothing set on Global, a preset included, clears a surface's own value. An own value shows a reset
arrow in a fixed slot at its row's end; the same arrow in a surface card's header puts that surface
back on Global, and in the Global card's header every surface, after asking once.

## 4. The Terminal's background is the page's own

The terminal's panes have **Opacity** and **Blur**, and the Terminal's pages have a **Wallpaper
dim** for everything around the panes. None of the three follows Global or takes a preset, and they
travel with the page as the ground and the pane slabs do. The Terminal ships darker than the
chrome's glass.

## 5. Glass shows the ground beneath it

Chrome glass draws the wallpaper dim of the page under it, the seam included while a page edge
passes beneath. A dimmed Terminal page therefore darkens the bars around it without the bars holding
a second look. If this cannot be drawn within the frame budget, the chrome keeps the same picture on
every page and this section is withdrawn, not the decision.

## 6. Words

**Global** replaces Base, in the app, the code, the docs and `launcherctl`. **Terminal** replaces
Workspace as the name of the side, its card and its rows.

## 7. Upgrading

Nothing is converted. The change ships with a one-time Appearance reset (`AppearanceReset.NUMBER`)
that drops every stored look value; the per-kind and per-page keys are deleted with it.

## Consequences

- `LookGrid` loses its kind and page rows; only Opacity and Frost keep an element column, for the
  status bar, the dock and the keyboard. `launcherctl look` loses `--kind` and `--page`.
- The crossing has no look to blend for a shared surface. What remains differs by shape or presence:
  the Peek dock's card against the slab, the keyboard up at one end and down at the other, the rows
  each side shows.
- The editor has six cards (Global, Home, Terminal, Status bar, Dock, Keyboard) and no Applies to
  row. A dock that is clear on Home and solid around the terminal is no longer possible, nor a
  surface with its own tint, grain, rim or corners.

## Amendments (rules as they stand)

- **AI page (2026-12-06, ADR 0025).** The AI page is not one of the Terminal's pages for §4. It has
  no wallpaper dim, and its pane wears a Home widget card's glass.
- **Floor share (2026-12-11).** A Look owns how far the legibility floors lift it: the bar's and
  keyboard's readable floor, the sheets' floor and the drawer's frost, and the windows' contrast
  floor. Frosted, Tinted, Solid and Custom wear them whole; Clear and Prism wear none. Edit mode's
  own surfaces and the first-run tip card keep their floor in every Look.
- **Two tiers (2026-12-11).** The content layer (Home widgets, tiled windows) wears the Look as it
  is. A raised surface, one standing over the content layer or another raised one (the control bar
  with its pills and peek card; the keyboard; every sheet, menu and card in the sheets layer; the
  Floats), wears at least the Tint stop's Blur (12 dp) in every Look, from its first frame wherever
  it stands, so its glass never changes while it opens, grows or moves. Its Opacity and Tint stay
  the Look's; its Grain is the worn Blur's stop's, so a raised glass carries the Tint stop's light
  grain even under a Look with none (Prism; the developer, 2026-12-18, replacing "Grain stays the
  Look's"). An own Blur set on the bar, the keyboard or the windows is worn as set, and an
  opaque surface needs no picture. Flat elements with no picture of their own that stand over text
  (the rename chip) are fills of at least 85%; the scrollback find strip, in the Dock's place, wears
  the palette's glass.
- **Workspace wallpaper dim (2026-12-12).** The Wallpaper dim belongs to the Workspaces and is set on
  the Workspace's card. It darkens the wallpaper around and between a Workspace's windows; a window
  is a hole in it, so a pane looks the same at any tint (what is behind a pane is the panes' Opacity's
  to decide). The Dock, bars, keyboard and sheets show it through their glass as §5 says, Live or
  stored alike, and their ink reads it. A glass shows it whole, windows included, so a palette, sheet
  or Floating keyboard over a window darkens evenly. As the stack moves it travels with the
  Workspace, a soft seam on its leading edge, and fades in where no Workspace stands (`WorkspaceGround`).
- **Home wallpaper dim (2026-12-15).** Home has a Wallpaper tint of its own (`home_wallpaper_dim`, 0
  by default), set on the Home card. It is the ground of Home's pages and the AI page, drawn by the
  ground strip like any page's ground. It never lies under a Workspace's tint: as the stack moves it
  fades out with the share the Workspace's tint fades in with (`WorkspaceGround.pageAlpha`).
- **Per-widget Opacity (2026-12-15).** A built-in widget that wears glass may hold its own
  **Opacity**; §2's "Widgets hold nothing" no longer stands for that one number. Everything else
  about a widget's glass, Blur included, stays the Look's. A widget with no own value follows the
  Look, and the marker dot on its row puts it back. It is reached only from a widget's card in Edit
  mode; Bare widgets, Glance, app widgets and a widget whose Glass is Off show no slider. It lives in
  the widget's own record under the settings key `glass_opacity`. A Look picked in Edit mode puts
  every widget back (the pick asks first, naming the widgets) as one Undo step; the first-launch
  flow's pick leaves it, and the appearance reset scrubs it. It costs nothing: it draws from the
  same resident frame. A per-widget Blur is left out (each Blur stop is its own resident frame in the
  wallpaper blur cache and a few widgets could evict the page's own); a stored `glass_blur` is
  ignored and cleared wherever `glass_opacity` is.
- **Glass tiers (2026-12-17).** Every surface is one of four tiers, answered by one resolver
  (`TrmxGlass.resolve(surface, stand, look)`): the **content layer** (panes, the bare window, Display
  and Linux windows, Home widgets, AI page cards) wears the Look as it is; **base chrome**, which sits
  beside the content (the top bar and the strip behind Android's status bar, the Dock and all on it,
  the fold pills, a docked keyboard), wears the Look or the Bar and Keyboard's own values;
  **raised** glass, which stands over content or chrome (Floats, a floating keyboard, the palette,
  the drawer and its layers, Overview, the Workspace list, the A–Z rail, sheets, menus, popups,
  cards), always wears at least the Tint stop's Blur, in every Look, unless it holds its own Blur or
  is opaque; an **element on glass** is a fill of at least 85%. This restores "Two tiers" above
  against ADR 0033's amendment of 2026-12-12, which had put the raised Blur behind the switch.
  **Thicker glass behind text** only lifts Opacity floors on text-carrying glass (base chrome 30,
  raised 60, the drawer 60 with the Mist stop's frost), in Looks that wear the floors; it moves no
  Blur. Edit mode's own glass keeps its full floor always; the palette, popups, cards and the A–Z
  rail lose the floor they were forced to. In the Floating style base chrome is a hole in a
  Workspace's Wallpaper tint, as the windows are (the strip leaves its cards out, its stored glass
  lays none: `WorkspaceGround.chromeAlpha`), so it matches the panes; its darkness is its own
  Opacity. Docked, the joined frame is the margin and keeps the tint. This replaces the Workspace
  wallpaper dim's "the Dock, bars, keyboard and sheets show it" for base chrome, and the bars'
  lighter half tint (2026-12-15). Raised glass still shows the tint whole. Checked against
  `docs/research/liquid-glass-guidelines-2026-12-17.md`.
- **Sheets wear the Dock's values (2026-12-28).** The sheets (the drawer, the palette, menus, popups,
  Overview, the Workspace list, edit mode's own glass) take their Opacity and Blur from the Dock where
  it holds its own, else from Global (`TrmxSurface.valuesFrom`). Before, they read Global alone, so a
  Dock, keyboard and windows made solid one by one still opened a blurred drawer and search card, and
  no control reached those. They still hold no value of their own and have no card in edit mode; a card
  of their own was turned down. They keep raised glass's least Blur and their floors: a Dock's Blur is
  set for glass beside the content. It reaches everyone, not only new installs: nothing stored changes.
  The drawer's card wears the rim the Dock and the other sheets wear.
