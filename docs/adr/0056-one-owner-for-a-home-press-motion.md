---
status: accepted
date: 2026-12-15
---

# One owner for a home press's motion

With gestures, Android itself shrinks and fades the launcher's window as the finger swipes home, and tells a home app of another maker nothing about it. The launcher's own fade then ran on behind it, and Home cut in late.

## Decision

1. **Each home press has one owner of its motion**, decided once as it comes (`HomeExitPolicy.motion`): **the system**, with gestures or when the launcher's window is not shown; **the launcher**, with buttons while it is in front; or **nobody**, with motion off.
2. **Where the system owns it, the launcher lands at once.** All closes, the keyboard goes without a slide, and the wall does not spring. If that changes the screen, one frame is held back (`HomeLandingGate`), so that the system fades in the final picture.
3. **Where the launcher owns it**, what is open fades and shrinks a little in one group, for about 250 ms at the chosen Animation speed.
4. **The answer to a question about unsaved changes is the launcher's**: the swipe was over when it was asked.
5. **Anything new on this path asks the policy** and does not look at gestures or motion settings itself.
