---
status: accepted
date: 2026-11-27
---

# The Trmx key is the leader

Desktop shortcuts need a key that nothing in front expects. Super fails on a phone: Android takes it from hardware keyboards, and Linux apps want it themselves.

## Decision

1. **The Trmx key**, a key of the launcher's own that no app ever gets, is the leader by default. On the launcher's keyboard it is a swipe up and right on Ctrl: let go for one shortcut, hold for the card with all of them.
2. **The leader is a setting**: the Trmx key, Ctrl+Alt, or keys of the user's own. It refuses what Android takes. With the Trmx key, a hardware keyboard uses Ctrl+Alt.
3. **One rule on every screen**: the launcher takes a shortcut with the leader only where one is bound. All else goes to what is in front, a terminal, a Linux app, the Display or a field.
4. **Shortcuts are kept relative to the leader**, so changing it keeps them.

In files and stored bindings the key is still written `terl`.
