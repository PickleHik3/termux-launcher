# Widgets
<!-- asked: how do I add widgets to my home screen? | my home page has no widgets at all | add home screen widget -->

Home pages hold a grid of widgets, Android home-screen widgets and the launcher's own, beside app
icons and folders. This page covers adding, arranging and sizing them.

App icons share the same grid; see [Home screen and apps](Home_Screen_And_Apps.md).

## Add a widget
<!-- asked: how do I add a widget to my page? | I held an empty spot but no widget option appears -->

1. **Hold an empty cell** on the page. The menu offers **Edit**, **Widgets**, **Wallpaper**,
   **Float terminal** and **Settings**. If it offers **Unlock Home** in place of **Widgets**, Home is
   [locked](Home_Screen_And_Apps.md#lock-home): tap it, then hold again.
2. Tap **Widgets**. The picker lists the launcher's own widgets first, under **Trmx
   Launcher**, then the widgets of your other apps. Each card shows its sizes in cells and, for the launcher's own, what the widget is for.
3. **Tap** a card to place the widget on the page you are on, at the size shown.

For an app's widget, Android may ask you to allow the launcher to create widgets.

### Place it on another page
<!-- asked: how do I move a widget to another page? | my home page is full so I cannot place anything | move widget to next page -->

Cards stay usable even when the page on screen is full. A tap with no room says "No room on this
page. Hold the widget to place it on another page."

- **Hold** a card to pick the widget up.
- Rest it at the edge of the page for a moment to turn to the next page. Past the last page it makes
  a new one.
- Let go where you want it.

Only a widget bigger than the whole grid is greyed out ("too big for this grid").

## The launcher's own widgets
<!-- asked: how do I use the clock widget? | how do I show the whole month or a big date | I cannot find the weather widget in the picker | weather widget sizes -->

Ten widgets come with the launcher and show only in it, drawn in the launcher's colours and following its theme,
wallpaper colours and glass. The picker shows one card per widget, with its sizes grouped on it and
a line that says what it is for:

| Widget | What it does |
|---|---|
| **Clock** | Keep time on one of nine faces: Analog, Bauhaus, Numerals, Slab, Flip, LCD, LED matrix, Tape or Minimal. The date from 2 × 1 and the next alarm from 2 × 2; at 4 × 1 and 4 × 2 up to two more cities or time zones, with how far they are from you at 4 × 2. |
| **Glance** | Glance at the date and the weather now, then the one thing that matters most: the next event, an alarm or a low battery. Drawn Bare, at 2 × 1 and 4 × 1 only. |
| **Device** | Watch the battery first: charge and charging state, then time to full or the drain rate, storage, memory and temperature, and at 4 × 2 the last 24 hours of battery. |
| **Calendar** | See the day, the week or the month, and what is next. The date at 1 × 1, your next event at 2 × 1, this week at 4 × 1. At 2 × 2 it shows today's **Events**, the **Month**, the month as **Dots** (bigger on days with events) or today's **Date**; at 4 × 2 it shows **Five weeks** from this one, an **Almanac** page or your **Day**. |
| **Weather** | See the sky now, then the coming hours and days, for the phone's location or a place you pick. With no location, a tap offers the place picker. |
| **Media** | Control what is playing, with play, pause, previous and next. |
| **Notifications** | See messages and people first, grouped by app with counts, with **Clear all** on the larger sizes. It starts at 2 × 1. |
| **Tasks** | Keep your open tasks in reach: a task list kept in `~/notes/tasks.md`. |
| **Notes** | Keep a note on Home: a file kept in `~/notes/scratch.md`, with the note's first heading as a title, the text below it and how long ago it changed. |
| **Terminal** | Keep a live shell on the page and type into it in place. Resizing the widget changes the terminal's rows and columns. |

Widgets placed before the redesign keep working: the analog and digital clocks open as the Clock,
Battery and System as Device, and Agenda and the month Calendar as Calendar, each with the settings
it had.

- Every widget has a most useful size. Past it, a bigger widget only gains room; it does not add
  anything. Clock and Calendar are fullest at 4 × 2, Glance at 4 × 1.
- Tasks and Notes are plain markdown files, so the shell sees exactly what the card shows. Tap
  the note to open the file in your editor.
- Clock, Calendar, Notifications, Tasks and Notes have settings of their own, on the card a tap
  raises in [edit mode](Edit_Mode.md). The Clock's are its **face**, **Seconds**, **24-hour time** and
  **Time zones** (a city like "Tokyo" or a zone like "Asia/Kolkata"; leave one empty for none). The
  Calendar's are what it shows **At 2×2** and **At 4×2**; each size keeps its own choice.
  Notifications has the **Icon pack** its apps are drawn from. Tasks and Notes take the file path
  (Notes can switch between several files).
- Glance and Calendar ask for calendar access on the card itself. Notifications and Media ask for
  notification access the same way.

### Open terminals
<!-- asked: is there a widget with my running sessions | open a terminal from the home screen of another launcher | terminal widget for Nova or Pixel launcher -->

**Open terminals** is an Android widget, so any launcher can show it. It lists the terminals that are
open, each with its name or program and its folder. Tap one to open it as a
[separate terminal](Panes_Windows_And_Sessions.md#a-terminal-of-its-own), or **+** for a new one.
Made one row high, it is only a **New terminal** button.

### Glass
<!-- asked: how do I make a widget glass or bare? | my widget still shows a card background I want gone | widget glass on off -->

Every widget's settings have a **Glass** row:

- **Page** follows the Look, so one switch changes every widget at once.
- **On** and **Off** set this widget apart from the page.
- **Bare** draws no card at all, only the content on the wallpaper. Glance is always Bare. A Bare Terminal keeps a thin outline so you can still see where it is.

The Terminal's card in [edit mode](Edit_Mode.md) has an **Outline** switch. It starts on for a Bare
Terminal and off for one with a card, and draws a thin line round either. With a CRT chosen as the
widget's **Screen effect**, the outline is an old television's case instead, like the one round a
Workspace's panes. Turn **Outline** off to keep the screen alone.

Widgets wear the Look's glass and corners (a Terminal in its CRT case is squarer), never the Dock's or keyboard's own values.

To make one widget more or less see-through than the rest, open Edit mode and tap it: its card
has an **Opacity** slider. A widget follows the Look until you move it; the dot at the end of the
row puts it back. Bare widgets, Glance, app widgets and a widget whose Glass is **Off** have no
glass to change, so they show no slider.

## Move, resize and remove
<!-- asked: how do I resize a widget on the screen? | I dragged a widget but it will not shrink | resize move delete widget | how do I remove a widget from Home -->

**Hold a widget** to pick it up where it stands, without opening edit mode:

- drag it to move it; widgets in the way slide aside into free space;
- drag its handles to resize it;
- drop it on the bin in the bar to remove it; the notice that follows brings it back with a tap;
- a bar offers **Add widget**, the grid, the widget's settings, a bin, **Undo**, **Revert** and
  **Done**.

Back puts down a widget you are carrying. In [edit mode](Edit_Mode.md) a tap on a widget selects it
and raises its card, with its own options and replace and bin glyphs.

## Pages
<!-- asked: how do I add a new home page? | I cannot swipe to the next home page | add home page -->

- Swipe sideways anywhere on a Home page to move between pages.
- Add, move and remove pages in [Overview](Panes_Windows_And_Sessions.md#overview): tap **+** after
  the last page, or hold a page to drag it or open its menu.

## Grid size
<!-- asked: how do I change the home screen grid size? | my widgets moved to another page after I shrunk the grid | change grid size -->

The grid is set per orientation, in whole cells, and is capped at what the screen fits. Change it
from the grid button in the bar while you hold a widget, or on edit mode's Home card (**Layout**
tab). Widgets that no longer fit a smaller grid move to free space or to a new page; none are
dropped.

## The keyboard on Home
<!-- asked: how do I get the keyboard on the home screen? | the keyboard does not stay open on my home page | open keyboard on home -->

Home does not keep the keyboard up. Tap Search in the Dock for the command palette and the keyboard
together, over the page. A text field inside a widget opens the phone's keyboard.
