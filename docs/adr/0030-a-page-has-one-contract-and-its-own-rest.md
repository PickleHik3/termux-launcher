---
status: accepted
date: 2026-11-17
---

# A page has one contract, and is sized for its own rest

## 1. One page contract

Every stop on Home's wall implements `page/Page`: its kind, its view, what it asks for at rest, the work it does when it comes in front or leaves, Back, and the glass that stands on it. One `PageKind` names the
kinds. How a page is moved is no part of it: the wall's writer places every page. Work that is done once (focus, the system keyboard) runs when the page in front changes, never from a callback of the wall.

## 2. Back is one chain

First whatever stands over the page, then the page, then the wall's own answer. The order is in `project-docs/reference/launcher/back-order.md`.

## 3. A page is sized for its own rest

- **A slide resizes nothing.** A page's size changes only when its own rest does: the keyboard toggled on it, the phone turned. Coming back to the launcher resizes nothing either (`place/PageRoom`).
- **The keyboard is one pure scene** (`place/KeyboardScene`) with one writer (`KeyboardRenderer`). Halfway through a slide it stands halfway, turned back it goes back, and at the end it is at the arriving page's rest.
- **The system keyboard's own animation is an input**, from Android 11 on. Before that a named wait holds for the insets.
- **No gate before the keyboard shows**: it shows on the frame it is asked for, and never waits for the shell.
- **On Home the keyboard covers and moves nothing**; elsewhere the content ends above a docked one, and a floating one covers on every page (`place/HomeKeyboardCover`, `place/KeyboardOverlayPolicy`).
