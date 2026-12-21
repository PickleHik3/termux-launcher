---
status: accepted
date: 2026-12-19
amends: 0044 §4 (a widget may stand between the layers, as a picture of itself; the wallpaper clock retires)
---

# One widget stands behind the subject, as a picture of itself

Spec: `project-docs/active/depth-redesign-2026-12-19.md`, stage 3.

ADR 0044 §4 put a wallpaper clock of the launcher's own between a Layered photo's layers and ruled
out a widget there, because a widget is a view that takes touches and could not live inside the
wallpaper. On 2026-12-19 the developer asked for any widget behind the subject, and then, seeing
that the launcher's Clock widget already draws the same faces, for the wallpaper clock to go:
"clocks exist as widgets too, so one widget entry is enough".

1. **One widget stands behind the subject, or nothing.** It is any widget the Add sheet offers: an
   app's widget or one of the launcher's own, the Clock among them. Its size and place are shares
   of the home view, and it belongs to the launcher's Depth effects look, not to one photo:
   it carries from one photo to the next.
2. **It is a picture of itself.** The widget is hosted like a Home widget, in a container attached
   to the window (so it gets its updates and its clocks tick) that the view system never draws and
   that takes no touches. When it changes it is recorded again into a picture, at most once a
   second, and the wallpaper's own view draws that picture between the layers. Glass's composed
   frame takes the newest picture once a minute, the clock's old rule: at rest the wallpaper redraws
   only when the widget changed.
3. **The launcher's own widgets stand Bare.** Their ink goes straight on the photo, as it does on
   Home with Bare chosen; a glass card would sample the wallpaper it is drawn into.
4. **An app's widget behind the subject has its own widget host.** Home's host recovers onto a page
   every widget it owns that Home does not show. The depth host keeps only the widget the stored
   look names, and the one an open edit names; any other it owns is deleted, which is also how an
   add that was never saved is cleaned up.
5. **The wallpaper clock retires.** A look that had it on gets the Clock widget in its place, with
   the same face, date line, size and place. Lost on purpose: the clock's colour taken from the
   photo under it and its six fixed colours; the Clock widget's Bare ink takes their place. The
   unlock entrance plays on whatever stands behind the subject.

Consequences: the clock's own drawing, its colours and its card go; edit mode's ring, move and
resize act on the widget behind the subject. A Shader linked to a Layered photo draws the same
picture behind the subject it drew the clock in.
