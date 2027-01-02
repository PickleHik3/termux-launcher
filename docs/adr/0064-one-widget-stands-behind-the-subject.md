---
status: accepted
date: 2026-12-19
---

# One widget stands behind the subject, as a picture of itself

A widget takes touches and is a view, so it cannot live inside the wallpaper. Its picture can.

## Decision

1. **One widget, or none**: an app's or the launcher's own. Its size and place are shares of the home view. It belongs to the launcher's Depth effects, not to one photo, and goes along to the next.
2. **It is a picture of itself.** The widget is hosted attached to the window, so it gets its updates, and is never drawn there and takes no touches. When it changes it is recorded again, at most once a second. The glass takes the newest picture once a minute.
3. **The launcher's own widgets stand Bare there.** A card of glass would sample the wallpaper it is drawn into.
4. **An app's widget there has a widget host of its own.** Home's host puts every widget it owns back onto a page. This one keeps only what the stored look or an open edit names, and deletes the rest.
5. **It is Home's and the Assistant's.** On the way to a Workspace it fades out ([0097](0097-a-place-is-a-column-and-a-row.md)).
