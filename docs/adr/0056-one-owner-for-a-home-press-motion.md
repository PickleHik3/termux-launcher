# 0056. One owner for a home press's motion

Date: 2026-12-15. Status: accepted (the developer, 2026-12-15). Amends ADR 0034 §3.

## Context

A swipe home with the app drawer open played two animations on pong (recording
`screen-20261215-112448`). The system shrank and faded the launcher's window under the swipe, and
the HOME intent reached the launcher about 50 ms in. The launcher then ran its own 250 ms Home exit
(ADR 0034 §3), which ended after the system's motion had finished: the window came back showing only
the wallpaper, Home cut in, and a keyboard the drawer's search had raised slid down after that.

With a third-party home, gesture navigation is handled by the phone maker's launcher (AOSP
`FallbackSwipeHandler`): when the home window is in front, it scales and fades that window with the
finger, sends HOME on release, then fades the window back in and springs it back to full size. The
home app is told nothing about when this motion ends. AOSP sends no gesture contract for this case,
and Android's documentation has no guidance for it. How long the system's motion has left after
release depends on how fast the swipe was, which launcher draws it, the Android version and the
system animator scale. Our own General › Animation speed changes none of it. No motion of the
launcher's can be timed to fit inside the system's.

Launcher3 animates its close on HOME because on Pixel it is also the Recents provider: it is given
the swipe and its window is never shrunk. We are never given the swipe.

## Decision

1. Every home press has exactly one owner of its motion, decided once, when the press comes
   (`HomeExitPolicy.motion`):
   - **System**: gesture navigation, or a window not shown (the system brings it in from another
     app).
   - **Launcher**: button navigation with the launcher in front.
   - **None**: reduce motion, or Animation speed Off, on a press the launcher would own.
2. On a press the system owns, the launcher lands at once. Everything open closes now, a keyboard a
   surface raised goes down without its slide, and the wall does not spring. A landing that changes
   the screen (surfaces closing, or a page of another kind turning to Home) is held behind one frame
   with no pages (`HomeLandingGate`), so the system fades in the final frame. Nothing of the
   launcher's moves under or after the system's motion.
3. On a press the launcher owns, the Home exit of ADR 0034 §3 plays, at General › Animation speed
   (Slower stretches it, Faster shortens it, Off makes it instant).
4. The answer to the unsaved-changes question is the launcher's motion: the swipe's motion ended
   while it asked.
5. A new surface or motion on the home press path asks the policy and does not test gesture
   navigation, visibility or the motion settings itself.

## Considered

- **Keep the fade, and overlap it with the system's motion as Launcher3 does.** The surfaces would
  keep a motion of their own. But it would only work if our length fits a system motion we neither
  own nor hear about; any other swipe speed, launcher or animator scale shows two motions again.
- **Make the fade shorter.** The same timing bet, with a smaller margin.
- **Run Workspaces and surfaces in a separate non-home task, so the system animates them as an
  app.** This was rejected for Workspaces on 2026-12-13 as not worth its cost, and it does not
  apply to the drawer.

## Consequences

- With gesture navigation, the drawer, sheets and editors no longer fade on Home. The system's fade
  carries them out.
- Animation speed now also governs the Home exit on button navigation; before, the exit ignored it.
- Coming back from another app is the system's motion too, so a keyboard that returns with the
  page appears in place, without its slide.
- A home swipe that closes nothing (the setup guide stays on Home) is not held: nothing on screen
  changes.
- The button-navigation exit still settles Home and lowers a raised keyboard at its end, one after
  the other. Making those move with the fade is a follow-up under rule 3.
