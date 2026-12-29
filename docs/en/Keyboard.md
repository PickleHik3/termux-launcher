# The built-in keyboard
<!-- asked: how do I open the keyboard settings? | corner swipes type the wrong symbol | keyboard corner swipes -->

This page covers the on-screen keyboard that ships inside the launcher: showing and hiding it, its
swipes and layers, and the settings that change how it types and looks. The keys in the Dock are a
separate thing; see [The Dock](Dock.md).

The keyboard is a port of [Unexpected Keyboard](https://github.com/Julow/Unexpected-Keyboard) by
Jules Aguillon. Every key carries up to eight extra characters on its corners, typed by swiping
the key toward them. The port is built into the app as a view, so there is nothing to install and
your system keyboard in other apps is unchanged.

## Show, hide or switch it off
<!-- asked: how do I hide the keyboard? | keyboard will not go away | show hide keyboard | the keyboard stopped coming up when I tap the terminal | how do I turn the keyboard back on | how do I bring the keyboard back once closed | what is the little keyboard at the bottom of the screen -->

- **Tap a terminal** to bring the keyboard up. A text field in a Linux app raises it too, and a
  program can raise and lower it with `launcherctl`.
- The keyboard has a short **handle** at its top: swipe it down, or tap it, to put the keyboard
  away. On Home, a swipe down on an empty area does the same.
- You can also swipe straight down over the keys, across two rows or so, starting on the upper rows.
  Nothing is typed. A shorter swipe still types the character on the key's corner.
- On a Workspace with the keyboard down, a small **keyboard mark** with an arrow stands at the bottom
  of the screen: tap it to bring the keyboard back. You can also pull the keyboard up by the
  strip's top edge, above the mark. With gesture navigation a swipe that starts lower is Android's own.
- Whatever raised the keyboard lowers it: leaving a page puts away the keyboard its search, palette
  or text field raised.
- **Keyboard on/off** in the [command palette](Command_Palette_And_Actions.md) keeps the keyboard
  shut until you turn it back on.

**Tapping a terminal no longer brings the keyboard up?** It is switched off. Tap the keyboard
mark at the bottom of the screen, or the Dock's **Keyboard** button: each turns it back on.

**Settings → Keyboard & input → Keyboard** chooses **Trmx's** (the default), **Your phone's** or
**None**. On the Display its keys go to the Linux program.

## Corner swipes and modifiers
<!-- asked: how do I paste with the keyboard? | Ctrl key will not stay locked | keyboard copy paste -->

- Swipe a key toward a corner to type the character printed there.
- **Ctrl** and **Alt** are real modifiers. Tap one to latch it for the next key; hold it to lock
  it until you tap it again.
- A swipe up-right on **Ctrl** is the **Trmx key**: let go and the next key runs a shortcut, or
  hold to see your shortcuts. See [Keyboard shortcuts](Keyboard_Shortcuts.md).
- On the QWERTY layout, swipes on **A**, **X**, **C** and **V** are **Select all**, **Cut**,
  **Copy** and **Paste**, wherever you type: a terminal, a Linux window or a text field.

## Swipes on the bottom row
<!-- asked: how do I open the command palette? | move the cursor with the space bar | which key opens clipboard history -->

| Key | Swipe | What it does |
|---|---|---|
| Ctrl | up-right | The Trmx key (see [Keyboard shortcuts](Keyboard_Shortcuts.md)) |
| Ctrl | down-left | Meta |
| Ctrl | down-right | Numeric layer |
| Alt | up-left | Fn layer |
| Alt | up-right | Clipboard history (see [Clipboard history](Touch_Links_And_Clipboard.md#clipboard-history)) |
| Alt | down-right | Open Settings |
| Space bar | up | [Command palette](Command_Palette_And_Actions.md) |
| Space bar | slide left / right | Move the text cursor |
| Space bar | down | Previous layout in your layout cycle |
| Key right of the space bar | up, down, left, right | Arrow keys |
| Key right of the space bar | up-left / up-right / down-left / down-right | Home / Page Up / Page Down / End |
| Enter | up | Dictation (see [Dictation](Voice_Input.md)) |

Shift's up-right swipe is Caps Lock and Backspace's is Delete.

## The Fn layer
<!-- asked: how do I turn on the Fn layer? | Fn layer types F keys instead of letters | Fn layer keys -->

Fn is the up-left swipe on the Alt key; there is no separate Fn key. While it is on:

- the top row types F1 to F10, and Z and X type F11 and F12;
- A and S type Esc and Tab;
- D, F and G type Home, Up and End; H, J, K and L type Page Up, Left, Down and Right;
- C, V and B type Insert, Delete and Page Down;
- N and M send `^C` and `^D`.

## Layouts
<!-- asked: how do I change the keyboard layout? | my custom layout file is not used | keyboard layout cycle -->

**Settings → Keyboard & input → Keyboard layout** picks the letters (QWERTY, QWERTZ, AZERTY,
Dvorak, Colemak or Custom), and **Edit layout** edits the keys and their swipes.
**Settings → Keyboard & input → Layouts and keys** ("The layouts you switch between")
picks which layouts the keyboard steps through, in order, up to 16. The first entry, **Launcher
layout (layout.xml, else QWERTY)**, is your own `~/.termux/keyboard/layout.xml` when it exists and
the bundled QWERTY otherwise. A swipe down on the space bar steps through the cycle. The palette
rows **Cycle keyboard layout** and **Switch keyboard layout** do the same, and the palette lists
each layout by name once the cycle holds more than one.

**Keyboard extra keys**, on the same page, adds optional keys (copy, paste, F11 and
F12, dead keys and more) to the keyboard's own layout. It does not touch the Dock's buttons.
While the clipboard holds a picture, the paste key shows a photo instead, and pasting puts in the
picture as a file. A screenshot taken in the last half hour, after your last copy, is offered the
same way: paste puts it in once, then the key goes back to the clipboard. Paste with a modifier
(plain paste) always takes the clipboard. Offering screenshots needs the storage permission
(**Settings → System → Permissions & services**, or `termux-setup-storage`).

## Size and look
<!-- asked: how do I make the keyboard keys bigger | how do I make the keyboard taller | how do I make the keyboard transparent? | keyboard keys feel too large now | keyboard height opacity -->

- **Height**, **Opacity** and **Blur**: tap the keyboard in [edit mode](Edit_Mode.md) for its card.
  **Settings → Keyboard & input → Height and key spacing** opens the same card. Opacity and Blur
  can be the keyboard's own or follow Global.
- **Settings → Keyboard & input → Keyboard style** ("Theme, key colours and typeface") holds a live
  preview, the colour groups (**Key fill**, **Border**, **Label**, **Corner labels**, **Bottom
  label**, **Background**), swatches you tap or drag across keys to paint them, and a hex editor.
- Typing into a Linux app or desktop on Wayland Display, the keyboard takes its colours from that
  window. While a screen effect is on, it wears the effect's look. A key you gave a colour of your own keeps it;
  a letter's colour gives way where it could not be read.
  An imported palette or a **Background** of your own keeps the whole keyboard as it is, and a **Light** or
  **Dark** theme stays light or dark.
- **Font**, on the same page: **Choose font file…** takes a TTF or OTF file from internal storage;
  **Use system default** goes back. With a custom font the space bar's icons keep the bundled
  symbols font.

The card's Layout tab also holds **Key spacing**, **Key corners** and **Bottom padding**, the room
under the last row of keys. **Form** docks the keyboard along the bottom or lets it float; a floating
keyboard has its own **Width** and **Floating height**. The split keyboard of 1.x is gone.

## Typing and feedback
<!-- asked: how do I turn off key vibration? | keyboard clicks are driving me crazy | key sound vibrate -->

**Settings → Keyboard & input** holds **Key sound**, **Key preview** and **Vibrate on keypress**.

## Hardware keyboards
<!-- asked: how do I connect a hardware keyboard? | hardware keyboard does not type in terminal | hardware keyboard settings -->

**Settings → Keyboard & input → Hardware keyboard**:

- **Hide on-screen keyboard** while a hardware keyboard is connected.
- **Android language shortcut**: "Ctrl+Space switches Android keyboard languages. Off sends it to
  the terminal." Off by default.

If your phone's keyboard covers terminal content, try **Settings → Workspace → Clipboard & compatibility →
Keyboard resize workaround**; turn it off if it causes gaps or jumpy resizing.

## Your own layout
<!-- asked: how do I create a custom keyboard layout? | my layout xml file does not load | custom keyboard layout -->

`~/.termux/keyboard/layout.xml` replaces the whole bundled layout, every key and every swipe. The
app never creates it. Start from the shipped example:

```sh
mkdir -p ~/.termux/keyboard
cp ~/.termux/launcher/examples/keyboard-layout.xml ~/.termux/keyboard/layout.xml
termux-reload-settings
```

Any swipe slot can run a launcher action written `tool:<action id>`, optionally
`tool:<action id>:<glyph>` to choose what the slot draws (see
[Command palette and actions](Command_Palette_And_Actions.md) for the ids). Label font and key
radius are settings, not attributes of the file.
