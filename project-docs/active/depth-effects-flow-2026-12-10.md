# Depth effects: the flow (2026-12-10)

Confirmed by the developer on the grill board (session "How Depth effects should flow", four
rounds). Evidence: an emulator capture of today's flow, two driven pong runs (staging 79048294b),
and a clickable prototype (`.grill/depth-effects/prototype.html`, Today and Proposed).

## The flow

```mermaid
flowchart TD
  W["Wallpaper card: Depth effects row"] -->|"✦ not made: tap"| M["Depth card: Make"]
  M -->|Make| P["Making: bar, Stop, picture shows what is found"]
  P -->|Stop| M
  P -->|leave edit mode| N["Notice when ready"]
  N -->|tap| D
  P -->|fails| F["Reason and Try again"]
  F -->|Try again| P
  P -->|done| D["Depth card, made"]
  W -->|"› made: tap"| D
  D -->|"Clock ›"| K["Clock card"]
  K -->|"‹ or Back"| D
  D -->|"‹ or Back"| W
```

## Decisions

| Part | Choice | Why |
|---|---|---|
| The row | Opens the Depth card. ✦ until made, the step ("3 of 6") while making, then › and a switch. The switch only shows or hides what is made. | The switch started a download and a long make and read "on" before anything existed; off was the only Stop; off-then-on was the only way back into the card. |
| Making | In the Depth card: a bar, Stop, "You can leave. A notice says when it is ready." The picture shows depth, then the subject, as they are found. | One line of text under the switch, no Stop, nothing on the picture. |
| Choosing | A mode opened from "In front". The card folds to a bar, the same on every photo (changed 2026-12-11): Less, a slider and More, then Undo last tap, Back to what was found, ✓. The slider cuts the photo's depth map, which every photo has; the reset arrow goes back to the subject found, or to the map's own cut where none was. Taps on the picture choose only here, over either; a tap on something an earlier tap changed takes that tap back whole. A make whose subject model is unsure of the photo (more than 8 % of its mask left half-transparent, measured on pong) uses the depth cut instead of that mask. | Every tap on the picture ran the model while the Depth card was up, including taps meant to leave. |
| Way back | Clock card under the Depth card, Depth card under the Wallpaper card. ‹ in each head and Back go up one; Back above that leaves edit mode as today. | The path in the bar shrinks to "…" on a phone; Back went straight to "Keep your changes?". |
| Clock card | "Clock behind the subject ›" opens it; a tap on the clock still does. | Face, Size, Colour and Date were reachable only by tapping the clock. |
| Another photo | The row shows ✦ again for it; nothing starts by itself; the first photo's layers wait if you go back to it. A photo that was made before (one of the recent wallpapers chosen again; matched by the photo's own bytes) comes back with its layers and the choices made over them, Depth effects on, with nothing made again (added 2026-12-11). The recent photos list the photo itself, once, not the picture cut from it when Depth effects was set. Made layers are kept for the wallpaper now, for Home's photo with Depth effects off, for each recent photo (the ones chosen again take back), for every saved shader built on one, for what an open edit mode visit holds, and for a day after a make that was not set; the rest are removed when a Layered photo is set and before a new make (decided 2026-12-11: on when it comes back, prune what cannot). | The switch stayed on for a photo with no depth, and Done wrote nothing for it. |
| Which picture | Every way of setting a photo keeps the picture it sets as the full photo (`PhotoOriginals`): edit mode, `launcherctl wallpaper set` (the file it was handed), settings restore (the restored picture). Video, shader and generated clear it. | On pong, Depth effects made the dragon, an older photo's kept original, while the dunes were on screen: `launcherctl`/restore set a picture without touching the kept original. |
| Kept photos | One full photo at rest; the second (for Undo) only while edit mode is open and a set runs. | Undo ends with the visit; `restorePrevious` is read only inside a set and its crash recovery. |
| Clock colour | "From the photo" lightens or darkens its colour until it stands out from what lies behind the clock. | Dark blue on a dark sky on pong. |
| Clock height | The drag stops below the status bar. | The clock slid under the status pill, clipped, and the next grab selected the Dock. |
| Clock place | A new make puts the clock where the subject hides least; then it stays where it is dragged. | The moon (part of the subject) hid "10:". |
| Lock screen | "Also on the lock screen" is off until turned on (today `LayeredStore` reads `lock` with default true). | Done replaced pong's lock screen picture without asking. |

## Everything at the card's root (2026-12-14)

The developer's round of 2026-12-14 replaced the choosing bar and moved every control to the
Depth card's root: no control of Depth effects opens a page of its own but the clock's look.

| Part | Choice | Why |
|---|---|---|
| Fine tune | One capsule on the card: Less, a slider and More; a finger glyph that lights to choose by tapping the picture, Undo last tap while lit, the reset arrow; a hint line while lit. The cut shows on the live picture as the slider moves (the new front drawn at once from its alpha, the refined pictures after). Replaces "In front ›", the choosing bar and its ✓. Back puts the finger out. | Realtime feedback while sliding; no page behind a page. |
| Names | "Clock behind the subject" is **Clock**, "Move with the phone" is **Tilt** (first Parallax; renamed so it does not share a name with the Wallpaper card's page slide), "Also on the lock screen" is **Set lock screen**, "In front" is **Fine tune**. The making screen shares the strings. | The developer's names. |
| Tilt | A switch, and under it while on a **Strength** slider (0.1 to 1 of the full travel, 0.4 by default; full strength moves the subject as far as before, so the default is 60% less). Every layer moves with the tilt, the same way, the nearest most (background 0.3, clock 0.6, subject 1), on a damped spring, and glides home when the switch goes off. | The clock stood still while the photo moved; the subject and background moved opposite ways. |
| Clock card | Face, Colour and Date. The Size slider is gone: the clock is sized by its corner bracket (the Dock's look) or a pinch, and moved by a drag in any direction, snapping to the middle. | One surface for the clock's size and place. |
| Edges | The front is refined against the photo at full size (`LayeredMatte`), the hole behind it filled to match, and its rim unmixed from the background at draw time. | The cut-out's edge showed a halo, most of all with the layers moving apart. |

## Bugs found on the way

| Bug | State |
|---|---|
| Changing the clock jumped to the Home card | Fixed on this branch: `DepthEffects.things()` listed the clock only while its drawing was ready, so a face/size/colour change made edit mode's `refreshOneBar` read it as removed. Test `DepthEffectsTest.clockStaysListedWhileItsDrawingIsNotReady`; checked on the emulator. |
| Taps on the picture never answered on pong; the reset arrow did nothing visible | Cause not found. Trace while building the choosing bar. |
| The miniature kept the old clock colour | Likely the jump. Not checked on pong. |
| The step count went 1, 3, then 1 again on the emulator | A second download restarts the count. The new bar counts on. Cause not traced. |
| Tilt (then Parallax) switched off, something still moved (pong 2026-12-14) | A reading already on its way when the switch went off still placed the layers, and a load landing applied the switch as it stood when the load began. Both fixed (`switchedOffTheLayersGoHomeAndStay`); a pong check is owed. |

## Order of building

1. Kept photos: every route keeps what it sets, one at rest. Stops the wrong picture.
2. Lock screen off by default. Clock colour floor, height limit, first place.
3. The row, the Depth card, making in the card, ‹ and Back.
4. The choosing bar with taps and the slider; the taps that never answered.
5. The clock row's door to the Clock card. Another photo shows ✦.
6. Review, merge with the clock fix, then a pong round.

## Not decided, on purpose

- Glyphs and exact words (✦, the ring, each line): set while building, in edit mode's style.
- How found depth looks on the picture while making: set while building, judged on pong.
- How many made photos keep their layers: as today.
