---
status: accepted
date: 2027-01-02
---

# An agent sees the launcher as the launcher draws it

An agent that changes the launcher has to see what it changed, on a place the user may not be on, without reading what is not its to read.

## Decision

1. **The launcher draws the picture of itself** (`app/sight`). No screen is captured, so no other app, dialog or notification can be in it, and no permission is
   needed. `launcherctl screenshot` and the Assistant's tool are the same look.
2. **A place that is not in front is gone to for it**, in one step of the main thread: `AtOnce` has everything land where it goes, the window is laid out until
   nothing asks for more, its drawing is recorded, and the launcher is back before the screen draws. So the picture is the place itself, with the user's own sizes, glass and
   wallpaper. The launcher stands still for it, 0.05 to 0.25 seconds on a phone.
3. **The place is pictured as it is at rest**: without the keyboard and the chat that stand there only now. They are back with the cursor where it was, and no program
   in a terminal hears of a size or a focus meanwhile.
4. **What a terminal or a Linux app shows is left out**, unless the user shared that terminal or the asker opened it. Glass over it is recorded anew, since it holds a copy; a panel's still picture of it is
   left out too, and there is no look at all while Overview shows its pictures of the panes. Home is shown as it is. Whoever asks is told that something was left out.
5. **The user sees what the model saw**: the step in the chat opens the picture.

## Rejected

- **Android's screen capture** (MediaProjection, `screencap` through Shizuku): it sees other apps, asks each time or needs setting up, and shows only what is in front.
- **Drawing a place into a window nobody sees**: a second desktop, Dock and wallpaper to keep in step with the first.
- **Blurring the terminals**: large text can be read through a blur.
- **Taking the user to the place**: the launcher would jump about while they read the answer.
