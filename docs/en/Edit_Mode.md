# Edit mode
<!-- asked: how do I change the home screen look | edit mode feels confusing | change launcher look -->

Edit mode is where you change how the launcher looks and where things sit: the glass and colours,
the wallpaper, Home's pages, icons and widgets, the Dock, the keyboard's size and the terminals'
look. It works on the live desktop: tap the thing you want to change and its card rises low on the
screen, in reach of your thumb. Settings holds only behaviour.

Edit mode replaces the Appearance editor, the widget editor, the extra-keys editor and the wallpaper
picker of 1.x.

## Open it
<!-- asked: how do I open edit mode | I cannot find edit mode | open edit mode -->

- Touch and hold an empty area of Home and tap **Edit**.
- Tap **Edit** in [Overview](Panes_Windows_And_Sessions.md#overview).
- Press the leader key, then comma (see [Keyboard shortcuts](Keyboard_Shortcuts.md)).
- **Settings → Keyboard & input → Dock layout** opens Edit Dock, and the Settings
  rows that name a card (**Icon pack**, **Height and key spacing**) open that card.
- Settings search finds edit mode's controls too.

Holding a widget picks it up where it stands without opening edit mode; see
[Widgets](Widgets.md).

## Find your way
<!-- asked: how do I move icons around | dragging widgets does nothing | select and drag items -->

- At the top: a live miniature of the desktop, and under it a strip naming the six things edit
  mode changes: **Global**, **Wallpaper**, **Home**, **Workspace**, **Dock** and **Keyboard**. Tap
  one to select it; a ring in the miniature shows what its card changes.
- **Tap** a surface in the miniature to select it: a widget, Home, a window, the Dock or the keyboard.
  **Drag** a widget to move it, and use its handles to size it. **Hold** a second one to add it to the
  selection.
- The miniature is for picking what to change, not for using: apps and windows in it do nothing, a
  tap on something in the Dock opens it in Edit Dock, and a swipe does not turn the page. Switch between Home and your Workspaces with the
  buttons beside it; tap the lit one again for the next page. Its dots show which page you see.
- To add, move, rename or remove Home pages and Workspaces, use
  [Overview](Panes_Windows_And_Sessions.md#overview).

## The bar
<!-- asked: how do I undo changes in edit mode | I want to cancel my edits | undo revert done -->

One bar, always the same: **Back**, the selection, **Undo**, **Revert** and **Done**.

- The selection names the path, such as `Dock > Esc`. Tap a parent's name to select the parent, or
  tap the selection for a searchable list of everything.
- Every change applies at once. **Undo** steps back one change (one slider drag is one step);
  **Revert** drops everything since edit mode opened. Tapped Revert by mistake? **Undo** brings it
  all back.
- **Done** shows how many changes you made, and leaves. **Back** asks **Keep your changes?**:
  **Keep**, or **Discard** to put everything back.

A setting changed from outside while you edit (by `launcherctl` or the Assistant) keeps its new
value; Undo and Revert leave it alone.

## The cards

### Global
<!-- asked: how do I make things less blurry | everything looks too dark | global look settings -->

The look every surface wears, in tabs:

- **Look**: swipe through the Looks on the live desktop: **Clear**, **Frosted**, **Tinted**,
  **Solid**, **Prism** and **Custom**. **Opacity**, **Blur** and **Tint** sit under every Look;
  moving one makes Custom of the Look you wear. Picking a Look puts every surface on it, asking
  first if one holds its own value. **Grain** adds a fine texture, and with **Glass refraction** on,
  **Depth**, **Edge brightness** and **Edge width** set how much the glass bends and how its edge
  shines.
- **Shape**: **Corner radius** (up to 24 dp; windows follow it until you give them their own),
  **Margin**, and **Full screen**, which hides Android's status and navigation bars.
- **Colour**: the theme (system, light, dark or black) and **Colours from wallpaper**.
- **Reading**: **Contrast**, **Keep text readable** and **Thicker glass behind text**, for text
  that stays readable on a busy wallpaper.

See [Look and themes](Look_And_Themes.md).

### Wallpaper
<!-- asked: how do I set a new wallpaper | my wallpaper will not save | pick wallpaper photo -->

The wallpaper picker itself: **Photo**, **Video** and **Shader**, your recent picks, Android's own
picker, and a crop glyph to frame the picture on the live screen. Below it: **Parallax** and, for a
photo, **Depth effects**. Video and Shader play only while **Live blur** is on: while it is off,
their tabs show a **Live blur** row that opens the setting. A picked photo, video or shader shows
at once and is kept only on **Done**; Back puts the old wallpaper back. See
[Wallpaper](Wallpaper.md).

### Home
<!-- asked: how do I change icon size | home screen grid is wrong | home layout icons -->

**Layout** (**Columns**, **Rows**, **A–Z letters** along an edge of Home, and **Wallpaper tint**, which
shades the wallpaper behind Home and the AI page) and **Icons** (**Show app labels**, **Icon size**,
**Icon pack** and **Monochrome icons**). Tap a widget,
icon or folder on a Home page for its own card.

### Workspace
<!-- asked: how do I change terminal font | linux apps are too small | workspace terminal display -->

The windows, in tabs:

- **Look**: the **Screen effect**, such as CRT, then the panes' **Opacity** and **Blur**, **Border
  colour**, **Wallpaper tint** (shades the wallpaper between and around windows) and **Dim other
  panes**. See [Look and themes](Look_And_Themes.md).
- **Shape**: **Frame a single terminal** and **Frame a single Display** (a pane alone on the screen
  keeps its border), **Corner radius**, **Gap between panes**, **Title bar position**, where the
  **Workspaces** stand and **Fold panes into tabs**.
- **Terminal**: **Terminal font size**, **Font**, **Cursor**, **Cursor animation** and **Cursor
  trail**, for every terminal. See [Terminal fonts](Terminal_Fonts.md) and
  [The terminal's look](Look_And_Themes.md#the-terminals-look).
- **Display**: **Display scaling** for Linux apps' screen, from 30% to 300%, **Touch mode** and the
  keyboard over it. See [The Linux display](X11_Display.md).

### Dock
<!-- asked: how do I edit the dock | dock buttons are missing | dock appearance layout | how do I show status items | status readings disappeared -->

**Edit Dock**, the page for the Dock's rows, buttons and items, then **Opacity**, **Blur**,
**Form** (**Docked** or **Floating**), **Dock side in landscape** and
**Dock size in landscape**. See [Arrange the Dock](Dock.md#arrange-the-dock).

The size of the Dock's app icons is in **Edit Dock**: tap the apps, and **Icon size** is on their card,
with **Spacing** and **Apps per page**.

The status readings are items in the Dock too: **Edit Dock** adds, moves and removes them.

### Keyboard
<!-- asked: how do I resize keyboard | keyboard is too tall | keyboard height opacity -->

**Layout** holds the keyboard's **Form**, **Height**, **Key spacing**, **Key corners** and **Bottom
padding**, and a floating keyboard's **Width** and **Floating height**.
**Appearance** holds **Opacity**, **Blur** and **Keyboard style**, the page for its theme and font.
While the Dock and the keyboard are both docked they are one sheet and share Opacity and Blur; the
miniature rings both. See [Keyboard](Keyboard.md).

## Own values
<!-- asked: how do I give the dock its own blur | dock follows global look | give dock own blur -->

The Dock, the keyboard and windows can hold their own Opacity and Blur instead of following Global.
The mark beside the slider shows which: a link follows Global, a broken link is the surface's own.
Tap the broken link for **Follow Global**. The app drawer, search and menus match the Dock. Home
widgets always wear the Look.

While you drag Opacity or Blur, a meter beside the slider shows how readable text will be on
screen. Below readable it turns amber and offers **Dim wallpaper** in one tap. Nothing is blocked.
