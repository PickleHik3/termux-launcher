---
status: accepted
date: 2026-12-21
---

# Glass goes live only where something other than a still wallpaper is beneath it

Recording and blurring a still wallpaper on every frame of motion shows what the stored frame shows already. On a Nothing Phone 2 it
cost 7.4 ms of render thread a frame against 5.5, twice the late frames on a Home swipe, and a much slower keyboard. So a still wallpaper
takes the stored frame, and glass goes live where something else is beneath it. A tiled window does the same.

## Decision

1. **The route follows what is beneath.** The Dock and the keyboard take
   the parity route (the stored frame; no recording, no blur layer, no Live slot) while the ground
   is still and no other glass stands where their blur reads (their rect grown by the blur radius)
   and is drawn beneath them. Otherwise they take the effect route, as every Live surface did
   before.
2. **Floats and sheets stay live.** They stand over whatever a page holds, glass or not, so they keep
   the effect route. That covers the app drawer's card and the palette.
3. **A playing scene keeps everything live.** While a shader or video wallpaper's layer is up, the
   ground moves, and the stored frame cannot show it.
4. **Decided at rest, never in motion.** What is beneath is looked at once the window has stood
   400 ms with nothing laid out, registered or let go (`GlassRoutePolicy.QUIET_MS`), and never while
   the wall moves. A surface not yet looked at keeps the effect route.
5. **What counts as beneath is other glass.** The Dock and the keyboard never stand over a page's own
   content ("where no Workspace ever stands", `WorkspaceGround`), and the glass is where that
   content is drawn (windows, widgets, Floats, the keyboard). Stacking order comes from the view
   tree (`LiveCore.recordsBeneath`), not from registration order. The keyboard sits in its own row
   below the Dock, but it is drawn first and within the Dock's blur reach, so it counts beneath the
   Dock. Only what is on the screen counts: the Workspace one screen over, kept in the window beside
   Home, is drawn nowhere.

6. **A widget's card follows the ground alone.** Only the ground is ever beneath it: Floats and the
   Dock are drawn over it. So it takes the parity route whenever the ground is still, with no look,
   shown or not. The Home page beside the one in front is kept hidden until a turn shows it; a look
   would skip its cards, and they would slide in Live and change only once the page rests.
   The AI page's pane is such a card too: it declares through its page's
   own slab set (`DeclaredSlabs.followGround`), with the same frosted edge while Live is on.
7. **Glass coming in promotes at once; going back waits for rest.**
   Before each frame the window draws, glass on the stored frame for want of anything beneath it
   is looked at again: the moment other glass comes where its blur reads (a window dragged,
   opening, closing or growing towards it), it goes live, just after that frame. Without this the
   window joined the Dock's blur only 400 ms after the gesture ended. The move back to the stored
   frame stays the look at rest, and nothing changes while the wall or the ground moves. The look
   runs on the frames the window draws anyway (a still screen draws none; a terminal's output or
   the clock's tick does), allocates nothing, and runs only while some surface is stored for want
   of anything beneath it; glass in a layer above the surface is passed over before the costlier
   Z walk. A widget's card is never promoted: nothing but the ground is ever beneath it
   (decision 6).

The stored route glides with a slide as the live one does (`FrameGlide`), so a Home
swipe looks the same on either route.

## Consequences

- With Live blur on over a still wallpaper, a Home page with only widgets and the Dock draws no live
  layers at all. The cost comes back only where a Float, the keyboard, a sheet or a scene is there.
- Non-glass content drawn beneath the Dock or the keyboard would not be seen by the rule. Nothing does that
  today; anything that starts to must wear glass or keep those surfaces on the effect route.
- A resting shader wallpaper (ADR 0066) still counts as moving, so its glass stays live while it
  rests.
