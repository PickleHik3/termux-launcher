---
status: accepted
date: 2027-01-02
---

# Home is arranged from outside as one file

An agent or a script may move, add and take off what is on Home's pages, and change the pinned apps. The user does that with a finger, an item at a time, and sees at each step what gave room to
what. A command sees nothing of that.

## Decision

1. **One file says what Home holds** (`launcherctl home get|set`, `HomeText`). Setting it is one step: all of it is stored and drawn at once, or nothing is and the answer names everything that is wrong.
2. **An item keeps its id**, so a file needs only what is to change, and a widget that stays keeps what runs in it. An id that is gone since names a new item like the old one, so a file printed
   earlier can be set again. A page that comes back has its id again, and with it its name and its own look (`HomePageOwner.remakeHomePage`).
3. **Home's own controller puts it there** (`HomeDesk`, `LauncherWidgetHostController.arrange`), by the steps it takes for a finger. While the user has something in hand, or Home is not laid out, it refuses.
4. **Widgets of other apps are moved and taken off, never added.** Android asks the user for that. One that was taken off is kept with Android while a saved state or Undo may bring it back
   (`WidgetsInStates`).
5. **Lock Home layout holds here too**, and the answer says who can take it off. The pinned apps are not under it, as in the Dock. Undo and a saved state go back through it: they are the user's way out.
6. **An item says only what is set by a name people can read**: packages, and the words of each widget's own options (`WidgetOptions`), with the values it offers.

## Rejected

- **A command for each step** (move, add, remove): a rearrangement is a dozen of them, each has to find room among what the next one is going to move, and Undo would stand between.
- **A picture of Home ahead of time**, as `layout picture` makes of the Dock: it would start real widgets and terminals to draw them. Home can be set, pictured and set back in about a second each.
