---
status: accepted
date: 2026-11-24
---

# A home press clears what is open, then goes home

1. **With nothing open**, a home press goes to what Start in names when the launcher is in front, and back to the page that was left when it comes from another app. With Start in on Workspace it goes to Workspace 1 from everywhere ([0015](0015-home-is-a-list-of-pages.md)).
2. **With something open**, whatever holds unsaved changes asks first, over itself, and nothing else moves meanwhile.
3. **Then everything open leaves together**, and the press lands on the page underneath, or goes on to Workspace 1 when that is Start in. The wall does not turn. Who moves the screen while it does is [0056](0056-one-owner-for-a-home-press-motion.md).
4. **`OverlayRegistry` is the one owner of this.** A surface with unsaved changes has to say so there, or a home press throws them away.
5. **Settings runs in a task of its own**, so a home press leaves it behind and tears nothing down on screen.

Back and ✕ step out one layer at a time.
