# Glossary: Wallpaper, Linux apps and the terminal

What the words mean. How the parts work is in the architecture pages on [the wallpaper](../architecture/wallpaper.md),
[Linux apps](../architecture/linux-apps.md) and [the terminal](../architecture/terminal.md). Terms are alphabetical. `_Avoid_` lines list the words not to use for a term.

**App menu**:
The card a long press on an app icon opens, in the Dock, on Home or in the drawer.
_Avoid_: context popup, anchored menu (the class), popup, context menu

**Command palette**:
The launcher's one search, over apps, actions, contacts and open panes. A leading `>` keeps only the actions. Code: `TerminalCommandPaletteController`.
_Avoid_: command dock, search sheet, launcher search, keycap strip

**Commit** (a key):
The moment a key press is sent: on release, never on finger-down.
_Avoid_: send, key-down

**Depth effects** (ADR 0044):
What the user sees of a **layered photo**: a photo whose subject stands in front of a widget. It is a switch on edit mode's Wallpaper card. Code: `DepthEffects`.
_Avoid_: Layered photo (in anything a user reads), depth wallpaper, 3D wallpaper

**Desktop**:
A whole Linux desktop that is installed and opened as one thing, such as XFCE or sway. Code: `DesktopCatalogue`.
_Avoid_: display (that is X11 Display or Wayland Display), session (a terminal's), desktop environment (too long for a row, and wrong for sway and labwc), DE,
window manager (in copy)

**Echo**:
What the shell writes back for a key. The character on the screen is the echo, not the key press.
_Avoid_: local echo (the app never draws a character before the shell sends it)

**Foreign wallpaper**:
A wallpaper set outside the launcher, of which there is no original. Code: `HomeWallpaper`.
_Avoid_: external wallpaper

**Framed picture**:
A picture file together with the record of its **home view**. They are copied, moved and deleted as one. Code: `FramedPicture`.
_Avoid_: cropped picture

**Framing** (ADR 0047):
Placing a picture under the picker's dotted lines, where the middle cell is the **home view**.
_Avoid_: cropping (nothing the user sees is cut to the screen; the picture keeps its reach)

**Home view** (ADR 0047):
The screen-sized part of a **managed wallpaper** that Home page 1 shows at rest. Code: `WallCanvas`.
_Avoid_: crop, safe area, focus area

**Keep moving** (ADR 0066):
The switch that makes a shader wallpaper move all the time, in place of resting between **wakes**.
_Avoid_: ambient mode, always on

**Layered photo** (ADR 0044):
The code's name for **Depth effects**: one photo held as a background, a widget and a subject. Code: `LayeredPhotoWallpaper`.
_Avoid_: depth wallpaper, depth photo (Depth is a glass setting), 3D wallpaper

**Lent buffer** (ADR 0059):
A picture buffer the compositor owns and lends to a **Linux app**, which draws straight into it.
_Avoid_: zero-copy (in copy), host buffer, shared buffer

**Linux app**:
An app from the prefix or a distro, listed in the drawer from its desktop file. Code: `LinuxAppCatalog`.
_Avoid_: X11 app (some run in a terminal), desktop entry (the file, not the app)

**Managed wallpaper**:
A wallpaper set in the launcher, of which it keeps its own copy. Only this kind can move or bend in glass. Code: `ManagedWallpaper`.
_Avoid_: custom wallpaper, in-app wallpaper

**Notice**:
The app's one short message: a small glass pill at the top. Code: `AppNotice`.
_Avoid_: toast, pill (that is the dictation card), banner, chip

**Parallax**:
The wallpaper moving with the places, by a share of their way.
_Avoid_: wallpaper scroll, wall motion, Drift

**Reach** (ADR 0047):
The part of a **managed wallpaper** beyond its **home view**, which is the room **parallax** has.
_Avoid_: overscan, bleed, margin (margin is the layers' share of the reach)

**Read-out**:
A **notice** that names what is going on, such as a pane's size while it is dragged. Any real notice takes its place.
_Avoid_: size banner, resize overlay, hint

**Scene gallery** (ADR 0066):
The hosted collection of **scene packages**, as a website and as a row on the shader page. Code: `SceneGallery`.
_Avoid_: store, marketplace, tlstore

**Scene package** (ADR 0066):
A shader wallpaper as one `.tlscene` file: its source, settings, credit and a poster. Code: `ScenePackage`.
_Avoid_: shader pack, theme

**Slide depth**:
A **layered photo**'s subject going a little further than its background while places slide. Code: `LayeredPhotoLayers`.
_Avoid_: layer parallax, depth parallax

**Subject mask**:
The part of a **layered photo** that stands in front, found by the phone and changed by the user's taps.
_Avoid_: cut-out, foreground, segmentation

**Surface**:
One piece of glass whose look can be set: the Dock, the keyboard, the windows, the sheets, the Home widgets. Code: `TrmxSurface`.
_Avoid_: panel, layer, widget (for the Home widgets' glass say "the Widgets surface")

**Terminal engine** (ADR 0026):
What reads a pane's output and keeps its screen and history: Termux's own, or libghostty. Code: `TerminalContent`, `TerminalEngine`.
_Avoid_: core (in prose), backend, Ghostty mode, renderer (drawing is the same for both)

**Terminal entry**:
The launcher's own app entry that goes to the terminal.
_Avoid_: terminal icon (in prose), Create Pane, Open Workspace

**Terminal palette** (ADR 0095):
The one set of terminal colours every shell wears. Code: `TerminalPalette`.
_Avoid_: colour scheme (the file it can be built from), Material palette

**Use as** (`use_as`):
What the app is for its user: Home screen, Terminal first or Terminal only. Code: `UseAs`.
_Avoid_: usage mode, launcher mode, terminal alone

**Wake** (ADR 0066):
What makes a resting shader wallpaper move for about 4 s. Code: `SceneWake`.
_Avoid_: trigger, play, animate (for the state)

**Wallpaper tilt**:
A **layered photo**'s layers moving as the phone is tilted. On screen it is Tilt. Code: `LayeredTiltMotion`.
_Avoid_: gyro parallax, 3D parallax, Parallax (the Wallpaper card's slide), Move with the phone (the old label)

**Wayland Display**, **X11 Display**:
The two ways Linux apps reach the screen: the launcher's own compositor, where each app's window is a pane, and an X server with all apps in one pane. Settings
calls them Windows and Single screen. Code: `LinuxDisplayBackend`.
_Avoid_: backend (in copy), Termux:X11, compositor (in copy)

**Widget behind the subject** (ADR 0064):
The one widget between a **layered photo**'s background and its subject. It is a picture of the widget. Code: `BehindWidget`, `BehindLayer`.
_Avoid_: wallpaper clock (retired), depth widget, depth clock

**Window layer** (ADR 0028):
One of the named layers of the launcher's window, from the ground to the notices. Code: `WindowLayer`.
_Avoid_: layer (on its own), z-level, overlay
