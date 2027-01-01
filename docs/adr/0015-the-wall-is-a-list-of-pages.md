---
status: accepted
date: 2026-10-27
amended-by: 0016 (one cell per page; a page may neighbour one of its own kind), 0020 (§3's page layouts)
supersedes: 0008's two halves and its Start in; 0013 (each half wears its own Look)
amends: 0009 (one chrome, dressed per page kind), 0012 (a crossing is any slide between neighbouring pages)
---

# The wall is a list of pages

Amended by 0016 (2026-10-30): the wall slot and its window of neighbours are replaced by one cell per
page; the adjacency rule W4 is lifted (two Display pages may be neighbours); W8 and the empty-Terminal
over-swipe (`emptyStop`, `seamIntoEmpty`) are retired. The empty Terminal page is always a stop.

Amended 2026-12-24: **Edit pages** below no longer exists. Its jobs are **Overview**'s, the only one
(`overview/StackOverview`, opened by a pinch on Home among other doors).

ADR 0008 split the wall into two halves, Home and the Workspace, and later decisions took the halves
for granted. Home pages always came first, the Workspace's row followed, the display was a window in
that row, and Start in was a setting beside the default Home page. Users expect to arrange pages, add
pages of different kinds and pick one as home. The model also leaked: a getter without a half answers
the Workspace, so Home's drawer and corner tab wore the Workspace dock's glass, and one ground behind
the wall carried the terminal's tint onto Home.

## Decision

The wall is one ordered list of **pages**, each of a **page kind**, arranged in Edit pages in any
order, one of them the **home page**.

## 1. Three page kinds

- **Home page**: a grid of widgets and icons. Any number.
- **Terminal page** (renamed from the Workspace): at most one. It shows one session's row of windows
  side by side. Windows extend it sideways (Ctrl+Alt+C, the chip bar's +, a `Terminal=true` Linux app
  insert a window after the current one); sessions extend it vertically (Ctrl+Alt+Shift+C makes one,
  Ctrl+Alt+Up/Down swaps the row in place). Edit pages shows it as one card and moves it as one. A
  window closes when its last pane exits. With no windows the page stays and starts a shell when the
  wall lands on it. After a cold start every window returns in place with its name, split tree and
  each pane's working directory, with fresh shells. Removing the page with windows open asks first
  ("Close N windows and remove Terminal?", Save sessions offered), then closes them.
- **Display page**: any number, all showing the one X display. It is **unbound** (the screen as it is)
  or **bound** to a Linux app: landing on a bound page raises and maximises its app, launching it if
  needed. Landing (a committed release, not a peek) on any Display page starts the display; until then
  the page shows a still card with the bound app's icon and name, or "Display". Leaving leaves the
  display running. A Linux app tapped in the drawer goes to the page bound to it, else the first
  unbound Display page, else a new unbound Display page inserted after the current one. The display is
  not a window of the terminal row.
- **Temporary Display pages**: a Linux app tapped in the drawer with no bound Display page and no
  unbound one on the wall gets a **temporary** Display page after the current one. It is not listed in
  Edit pages and is removed (the wall landing on its neighbour) when the display stops or the last app
  on it has been gone for two seconds; a display that launch started stops with it. A second launch
  runs on the temporary page. "Add display" in Edit pages, or choosing Display as home, makes the page
  lasting where it stands, app still on it. The marker is a `temporary` flag on the page in the
  `wall_pages` JSON (store version 2; a version-1 value reads with every page lasting). At start, a
  temporary page with no display running or kept to be claimed is removed for good.

Names: Home pages are "Home 1...n" by position, the Terminal page "Terminal", a Display page its bound
app's name or "Display". Edit pages renames them.

## 2. Edit pages and the home page

Add offers Home, Terminal (only while there is none) and Display, which opens a picker: "Whole
display" first, then the Linux apps. A new page lands after the selected one. A long press on a page
card offers Set as home, Rename, Bind app (Display pages) and Remove.

Exactly one page, of any kind, is the **home page**. A cold start lands on it and a home press inside
the launcher goes to it. A home press from another app returns to the page that was left (the window,
on the Terminal page); a second press goes to the home page. Removing the home page makes the first
page home. **Start in** and **Use as** are retired as settings: the welcome sheet's choice only seeds
the wall ([Home 1][Terminal] with Home 1 as home, or [Terminal] as home with Home's settings hidden
until a Home page is added).

## 3. One chrome, dressed per page kind

Page layouts are superseded by ADR 0020 (one layout per page kind).

There is one status bar, dock and keyboard, standing still while the wall moves. Each page kind has a
default **dress**: the dock is shown on Home pages; Terminal and Display pages show the status bar and
the extra keys, dock off. Each element can be shown or hidden per kind. Sizes stay linked across every
page so nothing resizes on a swipe. The extra keys are an element of their own, not part of the dock.
Minimal mode covers the Terminal page and every Display page; Home pages ignore it.

The keyboard remembers open or closed per page kind: Home pages share the transient palette and
keyboard (or Always on), the Terminal page remembers its own, Display pages share the display's
keyboard memory and Keyboard mode. Window chips are the Terminal page's windows (the current
session's) and the Floats; a Display page's bar shows one chip per app open on the display (none for
an empty display); Home pages have none.

## 4. A crossing is any slide between neighbouring pages

The crossing module owns every slide between two adjacent pages, holds both pages' resolved
arrangements and morphs dress and look from the leaving page to the arriving one. Between two pages
with the same dress nothing morphs. A session swap on the Terminal page is not a crossing; the row is
replaced in place.

**The pages turn, the chrome eases, nothing lands.** A crossing moves its pages by the **Page
transition** (Slide, Depth, Fade, Carousel, Stack), the same setting every other page move uses; a
live Display page still slides. The status bar, window bar, dock and keyboard stay flat on screen
while the pages turn, and every difference between the two dresses (Margin, glass opacity, frost,
tint) eases with the wall's offset, so the landing frame changes nothing in the chrome. There is no
landing re-dress after the slide.

## 5. Floats and carrying

There is one **Float**: a session window floating over a Home page or over a window of the Terminal
page, with one titlebar, glass and chip. Making a pane float lifts it out of its window's split tree
into a Float pinned to that window; Dock sends a Float into the row as a window, Return to split puts
it back in its old tree. Display pages take no Floats.

A **carry** moves something held across pages: hold a Float's titlebar, an app icon, a folder or a
widget, and page the wall with a second finger's swipe or by resting the held thing at a side edge for
about half a second (repeating while held). Floats drop on Home pages and Terminal windows; icons and
folders on Home pages, the dock and folders; widgets on Home pages. A release over a page that takes
nothing (a Display page) flies the thing back. **Multi-pick**: a drag that picks up an icon, folder or
widget starts a stack; tapping more items on Home pages or the dock flies them into it, tapping a
stacked one sends it back, and the drop lays them out from the drop cell in pick order.

## 6. Looks: Base, then the page

There are two layers. **Base** is wall-wide; each page follows it or detaches individual values. The
Terminal page counts as one page for all its windows. A page may detach its Look stop (opacity, tint,
blur and grain of the chrome as it shows them) and its own surface: the canvas on the Terminal page,
Home's own look and the **Widgets** surface on a Home page. Shapes (corners, margin, Style, sizes)
stay wall-wide.

The Appearance editor writes to Base by default. Each card carries a scope chip, **Global | <page
name>**; choosing the page detaches its values (seeded from Base) and later edits go there. Reset
returns a page to Base.

Each page paints its own ground from its own resolved Look; the Terminal page's canvas tint stays on
the Terminal page. Widgets follow their page's Widgets surface; per widget there is only the form,
Card or Bare. Bare's "dimmed only where it would not read" is part of the legibility contract (ADR
0014's even-out), not a dim in view code.

## 7. Upgrading

One-way. The wall becomes [Home 1...n][Terminal], plus one unbound Display page after Terminal when
the display window was in the row or Start in was Display. The home page is Start in's: Home -> the
default Home page, Workspace -> Terminal, Display -> that Display page. Terminal-only users get
[Terminal] (and the Display page when used). Sessions, windows and their order carry over. Look values
equal on both halves become Base with nothing detached; where they differed, Home's value becomes Base
and the Terminal page (and a migrated Display page) detach the Workspace's. The Widgets surface starts
from Base. The dock stays on the Terminal page for upgraders (new installs get it off), a Home layout
becomes the Home pages' dress, and the shared layout becomes the Terminal and Display pages'. Floating
panes are lifted once into Floats pinned to their window; Home floats keep their page.

## Consequences

- `WallHalf` and every getter pair with and without a half go; a look value is asked for a page
  (`PageLook`, `project-docs/active/page-look-2026-10-27.md`).
- Page storage gains a list of pages (kind, name, binding, look overrides, dress) beside Home's widget
  repository (`WallPages`, stable page ids, `project-docs/active/page-list-2026-10-27.md`); the
  Terminal page's windows need a persistent store for the cold-start restore.
- The crossing module's two-half snapshot becomes a pair of neighbouring pages (ground, dress and
  crossings: `project-docs/active/page-chrome-2026-10-27.md`).
- ADR 0014's even-out for the keyboard, dock, status bar and widgets applies per page.
- Docs and Settings strings that say Workspace are renamed to Terminal.
