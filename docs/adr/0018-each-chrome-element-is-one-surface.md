---
status: accepted in part (the elements it names are gone since 2026-12-24)
date: 2026-10-31
amended-by: 0029 (§1 for glass), 0028 (§4's guards), 0038 (one Dock holds what the elements showed), 0063 (glass is handed out per wearer)
amends: 0017 (a page-kind tier joins the grid), 0012 (a crossing lays out nothing), 0009 (one glass surface per element), 0016 §2 (the stack picture is a capture of the element's own view), 0004 (every sheet samples the shared frame)
supersedes: the Floating rule in `project-docs/active/home-dock-styles-2026-10-20.md` (no foot under Floating)
---

# Each chrome element is one surface, owned by one module

> Amended 2026-12-24: the elements this record gave an owner each (status bar, window bar, Dock with
> its foot, extra keys) are gone. One Dock holds what they showed (ADR 0038), and glass is handed
> out per wearer (ADR 0063).

> Superseded 2026-12-16: Peek glass, Lens beads and Wall strip are retired; Glass tray is the only design (ADR 0057).

Device checks on pong found the same shape in every chrome element: the dock's look is resolved in
four places; `launcherctl look` wrote the grid and nothing redrew (no owner of "a look changed"); the
dock's glass stopped on a hard line above the gesture pill (the card is in the content tree, the
strip under the pill a second surface in the window's decor, with its own capture, tint, rim rule and
refresh ledger); the keyboard read one look for every screen, so it was fully transparent over Home's
widgets; and the Home to Terminal swipe swapped the dock on its first frame. Policy is pure and tested
where it was extracted, and the joints between extractions are where the bugs sat. `TermuxActivity`
holds most of the joints. The map is in `project-docs/active/chrome-elements-2026-10-31.md`.

## 1. One module per element, one surface each

The chrome is five elements: the **status bar**, the **dock** (with its foot under the gesture pill),
the **strip row** (the extra-keys row), the **keyboard**, and the **sheets** (command palette, app
drawer, folders, anchored menus, notices, the Home float). Each is one module with four parts:

- a pure **Spec**: geometry (position, size, insets, corners, seams), look (which look-grid cells it
  reads and the resolved glass) and motion answers (crossing, reveal, drag), built from inputs the
  host passes and tested without Android;
- one **View** hierarchy that applies the Spec and draws nothing the Spec did not say. The element's
  whole surface is in it, including any part under a system inset. No second surface: no decor-level
  overlay, no wallpaper twin, no copy that must stay in step;
- a **Host** interface naming what the element needs from outside (insets, the page in front, the
  wallpaper frame, a place to post a redraw) and what it reports back;
- a **Controller** that owns the element's events and holds its state across configuration changes.

`TermuxActivity` implements the hosts and nothing else of an element ("extend the seams, not
`TermuxActivity`" now governs the chrome).

The only copy of an element that may exist is the **stack picture** a crossing takes (ADR 0016 §2),
a capture of the element's own view.

The dock's foot is the dock. The dock view extends under the navigation inset; the foot is the same
surface with the same blur, tint and program, and the card's bottom edge is a seam, not a rim, whenever
the foot continues it. This holds for Docked and for Peek under Floating; the Floating rule that there
is no foot is withdrawn.

## 2. One path from a look to a surface

Every element resolves its look through one function, `ElementGlass.of(element, page context)`, and
the page context comes from one place, `SeamDress.lookPage`. No element reads a preference getter for
a look value. A look write (editor, Settings, `launcherctl`, migration) reaches every element through
one redress request; there is no second notification path and no reader caches a resolved look past
the request.

Every sheet samples the shared pre-blurred wallpaper frame at the Sheets element's frost, as the dock
and keyboard do. The command palette and app drawer do not capture the live window; the sheet's tint,
opacity, corners and rim come from the Sheets cells.

## 3. A page-kind tier in the look grid

ADR 0017's grid answers "everywhere" and "this page". Each kind of page has a different focus (Home:
widgets, the keyboard must stand off them; Display: the X11 screen, the keyboard should barely cover
it; Terminal: the text), so a kind-wide answer sits between the page and the wall.

Keys gain a kind suffix: `look.<property>[.<element>][@<page>|@kind:<home|terminal|display>]`. Read
order: element@page, all@page, element@kind, all@kind, element, Base, the shipped look **for that
kind**. Presence is the override; absence follows. A new page of a kind starts with no cells and wears
its kind's look. A Display page with no bound window reads the Display kind, never the Terminal page's
cells.

Shipped looks differ per kind where the focus differs: the keyboard on Home pages ships lifted (Mist:
frost stop 5, opacity 60, grain on), on Display pages Clear (opacity 10, frost 0), on the Terminal page
as before. Every other element ships one look for every kind. The editor's Where chip offers
Everywhere, the page's kind (Home pages, Terminal, Display pages) and This page.

Installs holding cells the 2026-10-30 fold built from Home-only keys get a one-way step that moves
those element cells into the Home kind; a value the user set since stays where it is.

## 4. One rest per page kind

Each page kind owns a rest: the terminal's grid, the keyboard's shown state and form, the dock's rows
and design, the strip row, the status bar's state. A rest changes only by an act on that page, never by
a page change. A crossing animates between two rests with pictures and translations and lays out
nothing; the landing finds every element at its rest. The terminal's PTY size follows the Terminal
kind's rest alone: no resize per crossing (amends `project-docs/active/motion-invariants-2026-10-30.md`).
A Home page's own layout never carries a dock of its own: the dock is the Home kind's rest, read and
written there from every Home page (ADR 0020). The dock is Home's dock, in Home's design, for every
combination of style, design, keyboard form and orientation.

## Amendments

- **2026-11-17:** [ADR 0029](0029-each-glass-surface-keeps-one-picture.md) accepts §1 for glass: one
  entry per element drawn by its own view, no wallpaper twin, the foot is the slab's own bottom with the
  decor strip deleted. §4's "a crossing lays out nothing" is enforced by
  [ADR 0028](0028-one-frame-pipeline-a-view-property-has-one-writer.md)'s guards and source-scan test.
  The rest was still a proposal then; what holds of it now is in the status above.
- **2026-11-21, on Home the keyboard covers the dock ([#309](https://github.com/PickleHik3/termux-launcher/issues/309)):**
  §4's "the dock over the keyboard on a Home page" changes. Whenever a keyboard is up on Home (the
  in-app keyboard in any form, the system keyboard, the command palette, a terminal widget, a Home
  float), the dock stays where it stands with the keyboard down and the keyboard draws over it, in
  Docked and Floating and every Dock design. Everything on the dock stays with it (the A-Z row, the
  Peek card, no longer refused by the keyboard or the system keyboard's lift on Home). The Terminal is
  unchanged: its rows ride the keyboard. One pure policy answers which page's rows the keyboard lifts
  (`place/HomeKeyboardCover`); the Docked dock and keyboard are never one glass surface on Home, so the
  keyboard wears its own coat and the covered dock is cut at its top.

## Consequences

- Five modules under their own packages, each with a Spec test suite; `TermuxActivity` loses the
  element methods and keeps the five hosts.
- The decor nav-bar overlay, the status bar's wallpaper twin and the palette's live blur are deleted,
  with their blur bitmap, capture buffer and per-frame capture cost.
- The look grid store gains the kind suffix and a migration flag `look_grid_kind_migrated`; the editor
  gains one chip option per kind; `launcherctl look` gains `--kind`.
- A sheet no longer shows the content under it, only the wallpaper: one blur source for every glass.
