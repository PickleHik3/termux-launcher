# 02 Face view and its motion rules

**Amended 12-03 (the bot, `10`):** on the page, `FaceView` (hero, header mini, status-row mini) is
replaced by the bot. The `FaceDirector` stays for the control bar mark only and is never active,
so rule 4's idle blinks and glances no longer run. The bot's own rest and motion rules are in `10`.

## Classes (package `com.termux.app.assistant.face`)

- `FaceView extends View`. Draws the two channel arrays as round dots, dot to gap 10:3. Off colour:
  onSurface at 8% over the pane (reads on glass and on Solid). Accent: palette `primary`. White:
  palette `onSurface`. Dot colour for accent a and white w is `(1-a-w)*off + a*accent + w*white`
  mixed in ints; one reused `Paint`; `drawCircle` per dot (221 hero, 63 mini). No `Bitmap`, no
  cached `RenderNode`: nothing here keeps pixels, so no memory budget is owed. Sizes (canvas):
  dot to gap is 10:3. Hero on the page: dot 5 dp, gap 1.5 dp, 109 x 83 dp. Mini in the header and the
  bar: dot 2, gap 1, 26 x 20 dp. Mini beside the "Thinking" status: dot 3, gap 1, 35 x 27 dp.
  `FaceView` takes dot and gap in dp and measures to `cols*dot + (cols-1)*gap` by the same for rows.
  Soft cheeks and the spark's tail are the accent at 42% (canvas `SOFT`); asleep lights its dots in
  onSurfaceVariant at 45%.
- `FaceDirector`, not a view. Owns one `FaceTimeline`, `FaceMorph`, `FaceLeds` and the channel
  arrays; feeds one or two `FaceView`s (hero and header mini share a director so they never
  disagree). API: `setState(FaceState)`, `setAttention(x, y)` (-1..1, held), `react(Reaction)` with
  `PLEASED` or `UNSURE` (one shot, returns to the current state), `setActive(boolean)`, `release()`.
  Time and scheduling come through a small `FaceClock` interface (Handler-backed in the app, fake in
  tests).

## When it draws

1. **At rest nothing draws.** `READY` is one stored frame: draw once and park. No
   `postInvalidate`, no choreographer callback, no looping animator.
2. Frames are driven by `postOnAnimation` only while something moves, from elapsed time. The last
   frame is the target's canonical sample; then the director stops scheduling.
3. Loops (`LISTENING`, `THINKING`, `ANSWERING`) draw only while the state they mirror lasts:
   listening while dictating, thinking and answering while a request runs. They end with the
   activity. The director keeps ticking while a request runs even when the AI page is away, so the
   control bar mark can mirror it (`07`); the bar redraws only on frame changes during a request, and
   with no request running the director schedules nothing. `THINKING` stops after 30 s and holds its pose (decided 12-03).
   `ASLEEP` is a loop in the generator; on the page it is held as one still frame (a breathing face
   at rest breaks rule 1) and only `doze` and `wake` are animated.
4. Idle gestures only in `READY` and only while active: next blink after a uniform 3.5 to 7.5 s;
   one in eight is a double blink (hero only; the mini uses its single blink); a glance every 12 to
   24 s (hero only); at least 1.5 s between a glance and a blink. One `Handler.postDelayed` token.
   When a gesture ends the director parks and schedules the next.
5. **Active** means: the page is the current page, attached, its window visible, and no editor or
   sheet covers it. Hooks: the page's shown and hidden callbacks (`Page`) and
   `onDetachedFromWindow`. Going inactive removes every pending callback, settles to the state's
   canonical frame and draws nothing. Going active redraws once and arms the idle timer from a
   fresh random interval.
6. A state change cancels idle timers and any gesture; the morph starts from the sampled params,
   so a change mid-blink does not jump.
7. Reduced motion (system animator scale 0): no gestures, loops or morphs; each state change draws
   the target's canonical frame at once.
   Inactive (page away) differs only for a running request: the page's views stop drawing, but the
   director still advances for the bar mark and stops when the request ends or thinking hits its cap.
8. The face is a child of the page's pane (no window-level view; `WindowLayers` untouched).

## Attention

`setAttention` aims the gaze with held values: composer focused and typing looks down at the field,
(0, +1) (*proposed*; the canvas does not draw it); otherwise (0, 0). The eyes move once on change (saccade 52 to 60 ms) and stay.
No touch tracking.

## Hot path

No allocation per frame: three reused `FaceParams`, the channel arrays and the `Paint`.
`FaceView.onDraw` reads two `float[]` and draws; it sets no layout, text or visibility. Per frame
at 60 Hz: 221 circles plus one `FaceRaster.render` (14,144 subcell samples per channel at SS 8).
The slice measures `render` on pong (ask first) and names the display rate; if it exceeds 2 ms,
take SS 4 (decided 12-03: start at SS 8 so the golden test matches the generator; drop to SS 4 only if pong shows a per-frame cost and the two look the same side by side). Emulator numbers do not count for frame time.

## Tests

Pure `FaceDirectorTest` with a fake clock:
- READY, inactive: no frame callback and no timer pending.
- Going inactive leaves zero pending callbacks.
- Over 1000 seeded draws: blink interval in [3.5, 7.5] s, glance in [12, 24] s, a glance and a
  blink at least 1.5 s apart, double blinks about one in eight.
- `setState` mid-blink: the first morph frame is within 0.05 per channel of the last blink frame.
- Reduced motion: one frame per state change.
- THINKING stops scheduling at 30 s.
- A request running with the page inactive: the director still schedules frames for a bar listener;
  after the request ends, or at the 30 s cap, it schedules nothing.

`FaceViewTest` (Robolectric): draws 221 and 63 circles for the two sizes; no `Paint` or array is
allocated across 100 `onDraw` calls.
