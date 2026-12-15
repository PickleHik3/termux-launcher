---
status: accepted
date: 2026-11-29
---

# Trackpad is a Workspace mode

Spec: `project-docs/active/terl-switcher-auto-trackpad-2026-11-29.md`, section C. Builds on ADR 0037
(every shell is a window).

Linux apps took one of three input modes, chosen per app: Touch, Direct (an absolute pointer under the
finger) or Trackpad (a relative pointer with a cursor). Under Terl a Workspace holds terminals and
Linux apps side by side, and a per-window trackpad means a cursor that stops at its window's edge,
one cursor per window, and terminals with no cursor at all. The developer wants the desktop feel of
one pointer over the whole screen.

## Decision

1. **Workspace Trackpad mode** is one mode for the whole Workspace, turned on and off from the control
   bar, the `mouse.toggle` command, or Esc. Off when the launcher starts; Home stays touch.
2. **One cursor** is drawn above every window, in the chrome window layer. A finger anywhere in the
   Workspace moves it; the window under it gets clicks, drags and scrolls: Linux windows as pointer
   events, terminals as mouse events (focus, selection, scroll, mouse reporting to programs).
3. **Direct touch stays** for the control bar, the keyboard, the border holds and the gaps.
4. Holding the cursor on a window's top bar picks the window up; it drops by Auto's rule (ADR 0045).
5. **The per-app choice is Touch or Direct.** Trackpad is no longer a per-app value.

## Considered

- **Keep Trackpad per app.** No new mode, but the cursor stays boxed in one window and terminals never
  get one.
- **A cursor only over Linux windows.** Smaller, but crossing from a terminal into an app switches
  input models mid-gesture.

## Consequences

- The per-window cursor and trackpad of the unmerged `fix/x11-touch-herdr` are replaced by one cursor;
  its Touch emulation and Direct pointer become the per-app modes.
- `TerminalView` gains one entry for a synthetic pointer that reuses its mouse paths.
- Stored per-app "Trackpad" values are read as another mode (the spec's open question decides which).
