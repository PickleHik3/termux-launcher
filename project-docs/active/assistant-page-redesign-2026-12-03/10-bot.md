# 10 The bot (Kindalive port)

Amends this folder on 12-03 (README, "Decided 12-03, the bot"). The page's face is no longer the
17x13 Dot face: it is a **bot** in a fixed band at the top of the page, looking down at the chat,
whose expression comes from a small mood model. Both the face and the mood are ported from
**Kindalive** (github.com/smithandrewjohn/kindalive, MIT, "Copyright (c) 2026 Andrew Smith").
Line references below are to that repository (`kindalive/...`), read at the copy the 12-03 brief
named; builders get the files they port copied into their brief, read only, and commit none of them.

The control bar keeps its 9x7 mark and its behaviour (`07`): the existing `FaceDirector` keeps
running for it alone. Nothing here changes `controlbar/`.

## Parts and their homes

Package `com.termux.app.assistant.mood` (new, pure Java, no Android imports) and
`com.termux.app.assistant.face` (the drawing). Every file that ports Kindalive starts with a header
naming Kindalive, its URL, "Copyright (c) 2026 Andrew Smith", "MIT License" and the Kindalive file
it adapts.

| Class | Package | Ports | Job |
|---|---|---|---|
| `MoodChemicals` | mood | `engine/chemicals.py` | Int constants for the 8 chemicals in Kindalive's order (DOPAMINE 0, SEROTONIN 1, OXYTOCIN 2, TESTOSTERONE 3, CORTISOL 4, ADRENALINE 5, ENDORPHINS 6, GABA 7), their baselines and half-lives, `parse(String)` (case-insensitive, -1 for unknown). |
| `MoodEngine` | mood | `engine/neurochemical_engine.py`, `engine/interactions.py`, `engine/impulse.py` | `float[8]` levels and baselines; `impulse(chem, delta, durationS, source)`; `advance(dtS)` in sub-steps; a fixed pool of sustained drips; saturation per app source; a half-life scale (constructor; 1 for the goldens, `PAGE_HALF_LIFE_SCALE` 1/24 on the page). |
| `MoodProjection` | mood | `emotions/projection.py`, `expression/face.py` | Static weight tables; `emotions(engine, float[8] out)`, `muscles(engine, float[12] out)`, `dominant(float[8])`. |
| `AppMoodEvents` | mood | ours | The app events' impulses (table below). |
| `MoodTag` | mood | ours | Pure value and parser: up to two (emotion, strength) pairs from the text of a tag; tolerant, never throws. |
| `MoodTagFilter` | mood | ours | Pure stream filter: holds and strips the trailing tag, releases lookalikes, `flush`. |
| `MoodRecipes` | mood | ours, from `emotions/projection.py` weights | The emotion-to-impulses table and the summing, clamping expansion of a `MoodTag`. |
| `MoodTagPrompt` | mood | ours | The system-prompt line and its token reserve. |
| `MoodTagGate` | mood | ours | Pure: whether this model id is asked for a tag (default yes). |
| `BotRaster` | face | `expression/web_assets/face3d.js` `drawMask` (134-195) | Muscles, blink and gaze into a `float[1080]` coverage grid, 36 x 30. |
| `BotDirector` | face | `face3d.js` `frame` (199-230), ours for the rest rules | Eases muscles, runs blinks and gaze, owns the cadence timer and active state; drives `BotView`. |
| `BotView` | face | `face3d.js` dot drawing (233-261) | `View`: draws the coverage grid as dots. |
| `BotBand` | face | ours | Pure geometry: band height and dot pitch per room and keyboard state (below). |
| `PipelineFaceClock` | face | existing | Gains a second frame slot so the bot and the bar's director share `FrameStep.ASSISTANT_FACE`. |

Muscle index order, fixed so K1 and K2 can build in parallel (Kindalive's `MUSCLE_NAMES`,
face3d.js:24-29): 0 brow_inner_raise, 1 brow_outer_raise, 2 brow_lower, 3 eyelid_upper_raise,
4 eyelid_lower_tighten, 5 cheek_raise, 6 nose_wrinkle, 7 lip_corner_pull, 8 lip_corner_depress,
9 jaw_open, 10 lip_pucker, 11 lip_press. Emotion order (emotion_vector.py:12-19): happiness,
excitement, anger, calm, bonding, anxiety, sadness, euphoria.

## Numbers ported

Chemistry (`engine/chemicals.py:39-48`, species defaults; no personality presets, no seed jitter):

| Chemical | Baseline | Half-life |
|---|---|---|
| dopamine | 0.3 | 1200 s |
| serotonin | 0.5 | 14400 s |
| oxytocin | 0.2 | 1800 s |
| testosterone | 0.3 | 7200 s |
| cortisol | 0.2 | 3600 s |
| adrenaline | 0.1 | 180 s |
| endorphins | 0.2 | 1800 s |
| gaba | 0.4 | 3600 s |

- Decay: `level += (baseline - level) * (1 - 2^(-dt / halfLife))` (chemicals.py:95-101). The page
  runs every half-life divided by 24 ("The mood tag", Fade); the goldens run at scale 1.
- Sub-step at most 0.5 s (`MAX_SUB_STEP`, neurochemical_engine.py:19); each sub-step runs drips,
  then decay, then interactions, then clamps to [0, 1] (neurochemical_engine.py:127-151).
- Instant impulse adds `delta` at once (neurochemical_engine.py:79-81); a sustained one drips
  `delta / duration` per second (impulse.py:44, neurochemical_engine.py:131-142).
- Saturation: an impulse with a source id is scaled by `1 / (1 + 0.3 n)`, n its count in the last
  300 s (neurochemical_engine.py:22-23, 88-106). Kindalive's LLM impulses carry no source id
  (validator.py:80), so only our app events saturate.
- Interactions (interactions.py:34-38, 43, 52-101), all read from a snapshot taken after decay:
  `dSerotonin = -cortisolExcess * 0.03 * dt`; `dAdrenaline = -gaba * 0.15 * adrenalineExcess * dt
  + testosteroneExcess * 0.015 * dt`; `dGaba = -adrenalineExcess * 0.30 * max(0, gaba - 0.5 *
  gabaBaseline) * dt`; `dCortisol = -oxytocin * 0.30 * cortisolExcess * dt`, where an excess is
  `max(0, level - baseline)`. Scale 1.0. The cortisol baseline drift (rules 6 and 7,
  interactions.py:111-118: +0.001/s above 0.7, -0.0005/s below 0.15, baseline held in [0.1, 0.5])
  is ported too, since a chronic-stress drift is part of the model; it never fires at rest.
- Emotions: the eight weighted sums of projection.py:47-97, clamped to [0, 1]; an inverted term
  is `weight * max(0, baseline - level)`.
- Muscles: the twelve weighted sums of face.py:83-157, same rules.
- Face drawing (face3d.js, grid units, grid 36 x 30, `cx = 18`): eyes at y 10.5, `dx` 7.6
  (140); smile `s = lip_corner_pull - lip_corner_depress` (139); `openK = clamp(0.52 + 0.55 *
  eyelid_upper_raise - 0.55 * eyelid_lower_tighten, 0.10, 1.2) * (1 - blink)` (142-144); happy
  eyes when `s > 0.34` and `blink < 0.5`: a round-capped arc, line 2.2, centre (0, 1.8), radius
  4.0, from 1.18 pi to 1.82 pi (154-159); otherwise an ellipse of half-width 3.3 and half-height
  `max(0.7, 1.0 + 3.6 * openK)`, rotated `sx * brow_lower * 0.45` rad (161-166); brows shown when
  `brow_lower > 0.18 || brow_inner_raise > 0.28 || brow_outer_raise > 0.4` (147-148), a
  round-capped line 1.7 from `(ex - sx*4, 10.5 - 5.2 - 1.3*brow_outer_raise)` to `(ex + sx*3,
  10.5 - 5.2 + 2.6*brow_lower - 1.6*brow_inner_raise)` (171-177); mouth at y 21.5, half-width `7.0
  * (1 - 0.3 * lip_pucker)` (182): when `jaw_open > 0.10` a filled ellipse centred `(18, 21.5 +
  1.6 s)` with half-height `1.4 + 5.6 * jaw_open` (184-187), else a quadratic stroke, line 2.1,
  from `(18 - halfW, 21.5 - 1.6 s)` through control `(18, 21.5 + 5.2 s)` to `(18 + halfW, 21.5 -
  1.6 s)` (189-193).
- Motion: muscles ease with `k = 1 - exp(-dt / 0.11)` (203); a blink lasts 0.16 s with the
  triangle profile `1 - |phase - 0.5| * 2` (209-211); gaze eases with tau 0.06 s (215).
- Dots: a dot with coverage `lit > 0.06` is lit (244), radius `0.42 cell * (0.72 + 0.42 lit)`
  (235, 247), alpha `0.22 + 0.78 * min(1, lit) * glow` (245) with `glow = 0.55 + 0.6 *
  intensity`, intensity the dominant emotion's value (web_ui.py:519); an unlit dot has radius
  `0.21 cell` (256).

Changed on purpose, with why:
- **No breathing** (face3d.js:236 multiplies glow by `0.92 + 0.08 sin(1.6 t)`): breath is 1.
- **Glow as a gradient, not a shadow** (`shadowBlur`, 249-252): a blurred shadow per dot is a
  layer per dot, so each lit dot gets one radial-gradient circle under it with the blurred dot's
  profile (sigma 0.42 cell times coverage, four coverage bands; `BotView.GLOW_PROFILES`). Added
  12-04: without the glow a feature read as a perforated cluster of dots and the face as creepy.
- **No endless frame loop** (`requestAnimationFrame` at 200 runs forever) and no 10 Hz push
  (`REFRESH_HZ`, web_ui.py:61): see "Rest and motion".
- **Random blinks and glances only while shown** (blinks every 2.4-6.0 s at 210, glances every
  1.8-5.0 s at 214): delayed tasks, not a frame loop, and only while the page is active; see
  "Rest and motion".
- **Coverage**: Kindalive reads a canvas's antialiased alpha (231, 241). We sample each dot's
  cell on a 4 x 4 lattice of sub-points against the same shapes (strokes as capsules around the
  centre line; the quadratic flattened into 16 segments once per frame). Numbers match at cell
  centres and in the open (golden tests), not pixel for pixel at edges.
- **Unlit colour**: Kindalive's white at 3.5% (257) reads only on black; ours is onSurface at 8%
  (`02`, reads on glass and on Solid).
- **Gaze** adds a vertical offset (Kindalive moves eyes sideways only, 150): "Looking down".
- **Speaking flap** (217-228) is ported slower and smaller, for streaming text ("Speaking").

## The band

A fixed band under the header, above the thread, in every state. The thread scrolls in the room
below it; the band is not a thread item and never scrolls. One owner: `BotBand`, pure, read by the
chat's measure. `AssistantPageView` and `AssistantChatView` apply its answer and never compute a
band number themselves.

Inputs: the chat's inner width `W` and its height **with the keyboard down** `H` (dp), and
whether the keyboard is up. Constants: `SHARE = 0.40`, header `56`, `MARGIN = 0.94`
(face3d.js:119), `CELL_MAX = 8 dp`, `CELL_MIN = 2.5 dp`, cells rounded down to 0.25 dp.

- Keyboard down: `band = round(SHARE * H) - 56` (header plus band is 40% of the chat); `cell =
  floor4(min(CELL_MAX, W * MARGIN / 36, band * MARGIN / 30))`.
- Keyboard up: `cell = floor4(cellDown / 2)` (half of the keyboard-down face, decided 12-03,
  rounded down to 0.25 dp); `band = ceil(30 * cell / MARGIN)`.
- Either: if `cell < CELL_MIN`, the band is 0 and the bot is gone (the bar mark remains). The
  face, `36 cell x 30 cell`, is centred in the band.
- `H` is the keyboard-down height so the up size is the same however tall the keyboard is. The
  page keeps the last keyboard-down height it measured; before it has one (first opened with the
  keyboard up), it uses its height plus the ride's floor inset (*check in code*: the names in
  `AssistantPageView` and `PageKeyboardRide`).

| Room (dp) | Keyboard | band | cell | face |
|---|---|---|---|---|
| 358 x 760 (canvas frame, page padding 16) | down | 248 | 7.75 | 279 x 232.5 |
| same | up | 120 | 3.75 | 135 x 112.5 |
| 358 x 600 (short screen, large font) | down | 184 | 5.75 | 207 x 172.5 |
| same | up | 88 | 2.75 | 99 x 82.5 |
| 760 x 330 (landscape) | down | 76 | 2.25 → below 2.5 | none |

States: Idle, Composing and Conversation all use the table; only the keyboard changes the band.
The size change is a layout on keyboard up and down only, in the layout the keyboard ride already
makes at its start (`PageKeyboardRide.laidOutInsetPx`); a frame of the ride lays nothing out.
Compare before set: the band's height and the bot's pitch are written only when `BotBand`'s answer
differs from the last one applied. The step between the two sizes (Open 2) is drawn by the
view's scale on the RenderNode, not by layout.

## Looking down

The bot looks at the chat: a held gaze offset `(gx, gy)` in grid cells adds to both eyes' centres
(`ex + gx`, `10.5 + gy`), and `0.5 gy` to the brows; the mouth stays. Values (ours; the developer
asked for "looking down"):

| Moment | Gaze |
|---|---|
| Rest, every screen | (0, +1.0), at the thread |
| Field focused (Composing, or a follow-up) | (0, +1.6), at the field |
| Waiting for the first word | glances, below |
| Streaming | (0, +1.0) |
| Asleep | (0, +1.0), eyes closed |

A change eases with tau 0.06 s and stays. No touch tracking.

## Rest and motion

**Between motions nothing draws** (performance.md rule 1). The bot draws a frame only while one
of these is true, and each ends on its own; while the page is shown, idle life (below) starts a
short blink or glance every few seconds:

1. **Ease**: some muscle's current value is more than 0.005 from its target. With `k = 1 -
   exp(-dt / 0.11)` a full step of 1.0 is inside 0.005 after `0.11 * ln(200) = 0.58 s`; then the
   current value snaps to the target and the ease stops.
2. **Blink**: a blink is running (0.16 s).
3. **Gaze**: the gaze is more than 0.01 cells from its target (tau 0.06, about 0.3 s).
4. **Waiting**: a request is waiting for its first word, at most 30 s (decided 12-03 for
   Thinking): the eyes glance to `(±1.1, -0.8)` and back to `(0, -0.8)`, a new target every
   0.9-1.6 s (seeded), each move a gaze ease. The first word, the end of the request, or 30 s end
   it; at the cap the gaze holds.
5. **Speaking**: text is arriving in the answer ("Speaking"): 30 Hz at most, ending with the
   answer.

**Blinks**: one blink 0.5-1.0 s after the page becomes active; one at Send; one 0.3 s after an
answer ends.

**Idle life** (changed 12-04, overriding "never on a timer"): a still face reads as a stare, and
that stare made the bot creepy. While the page is active (in front, shown, attached, its window
visible, so the screen on), the bot runs Kindalive's own schedule: the next blink 2.4-6 s after
the last began, and a sideways glance to a target uniform in `±1.1` cells every 1.8-5 s (at the
current height; the waiting glances take over while a request waits). Each is one
`postDelayed` task and a short motion (a blink 0.16 s, a glance about 0.3 s), with no frame between
them: on average about 0.15 s of frames in every second shown, at most 3 s in any 10 s. Inactive, asleep or reduced motion, none is
posted. No breathing: it would draw every frame.

**Chemistry cadence**: the engine is a pure state with no clock of its own. It advances (a) at
every event, by the elapsed time since its last advance, before the event's impulses apply, and
(b) on one `Handler.postDelayed` token, the **drift tick**, only while the page is active and the
mood is visibly away from rest:
- Visibly away: some muscle differs from its value at the baselines (rest muscles, below) by
  0.03 or more. Otherwise no drift tick is armed: the clock stops.
- Period: 5 s while a sustained drip runs; otherwise 30 s, doubling after each tick that changed
  no muscle by 0.03 or more since the last drawn target, up to 600 s; back to 30 s after any
  impulse.
- A drift tick whose targets moved 0.03 or more from the drawn ones draws **one** frame at the new
  targets, with no ease (a drift step is small by construction); otherwise it draws nothing.
  Impulses ease (rule 1); drift does not.

**Off screen**: inactive (the `02` definition of active: the current page, attached, its window
visible, no editor or sheet over it) cancels every frame task and the drift tick and draws
nothing. Impulses still land in the engine while away (a request can finish off screen). Going
active advances the engine by the time away, draws once at the targets with no ease and no
replay, arms one blink and, if visibly away, the drift tick. Catch-up past 600 s applies decay in
closed form per chemical (exact, since decay composes) and skips interactions (they vanish at
baseline and are small near it); up to 600 s it uses 0.5 s sub-steps (1200 at most).

**Reduced motion** (animator scale 0): no eases, blinks or glances, and no idle life; each change
draws its target once.

**Frames** come from `FrameStep.ASSISTANT_FACE` through the page's one `PipelineFaceClock`, which
keeps up to two pending frame tasks in a fixed two-slot array (the bar's director and the bot)
and runs both in its step. No new frame hook: `WindowSourceRulesTest.FRAME_HOOKS` does not grow.

**At-rest test** (pong, asked first, rate named): the AI page in front, untouched, 60 s after the
last event, `dumpsys gfxinfo` over 10 s counts only idle life's frames (2-5 blinks and 2-6
glances: at most 3 s of frames, under 360 at 120 Hz); on Home, or with the screen off, it counts none from
the page. With animations off, none on the page either.
A second reading after a setting is applied: frames for about 0.6 s, then none. A third after a
streamed answer: frames at 30 Hz or less while text arrives, none within 0.5 s of the end.

## Memory

All allocated once per `BotView` / `BotDirector` / `MoodEngine`, freed with the page (the
controller drops them in its release; nothing static holds them):

| What | Size |
|---|---|
| Coverage, 36 x 30 floats | 4,320 B |
| Unlit dot centres for one `drawPoints` (round cap), 2 x 1080 floats | 8,640 B |
| Muscles current and target, emotions, gaze, blink | under 200 B |
| Mouth polyline, 17 points | 136 B |
| Chemistry levels and baselines | 64 B |
| Sustained drip pool, 16 slots (chemical, rate, remaining) | 192 B |
| Saturation, one ring of 8 timestamps per app source (8 sources) | 512 B |
| Two `Paint`s | |

About 14 KB. No `Bitmap` and no cached layer: the view's display list holds the still frame. The
lattice is sampled on the fly into the coverage array, so supersampling has no scratch.

Per frame: 1080 cells x 16 samples, each tested only against shapes whose bounds hold the cell;
one `drawPoints` for the unlit dots; two `drawCircle`s per lit dot, its glow and the dot (typically 150-300 lit dots). The K2
slice measures `BotRaster.render` and `onDraw` on pong (asked first) and names the display rate;
over 2 ms for the render, it drops to 3 x 3 samples and reports.

## The mood tag

One request per message, as Kindalive does. The Assistant's reply itself carries the mood: its
last line is a short tag the app strips before the text is shown, stored or sent back. The page
makes no second request and no model is gated off a mood reading by size; the tag works the same
for the remote model and for the on-device ones. (Decided 12-03; replaces the separate
interpreter call, its gate and the on-device word list.)

### Format

```
[[mood: happiness 0.6, calm 0.3]]
```

- One or two pairs of an emotion word from Kindalive's eight (happiness, excitement, anger, calm,
  bonding, anxiety, sadness, euphoria) and a strength, separated by commas, in `[[mood: ` ... `]]`.
- Parsing is tolerant: case-insensitive, spaces optional around the colon and the comma, the
  strength optional (0.5), a strength above 1 read as 1, a strength of 0 or below skips the pair, an
  unknown word skips the pair, a third pair is ignored. No valid pair, or a missing `]]`, gives no
  mood. A strength is a decimal (`0.6`, `.6`); a percentage or a word is not one.

**Why emotion words and not chemical impulses.** The chemistry of `Numbers ported` is eight
numbers with signs. A model that can write nested JSON with eight float deltas can also write
this; the 2B-class on-device models (E2B) cannot be trusted to, and the JSON costs about 60 output
tokens against about 14 here. Kindalive's own projection is the inverse of what we need: emotions
are weighted sums of the chemicals (projection.py:47-97), so one emotion word carries a whole
chemical pattern that the app expands, and two words recover most blends. What is lost: a mood the
eight words cannot say (mixed chemistry such as high cortisol with high dopamine). Raw impulses stay
a possible second format for big models; nothing here builds it.

### Emotion to impulses

Each word expands to one recipe, the chemical impulses at strength 1.0, derived from Kindalive's
emotion weights: `delta = 0.5 * weight / (largest |weight| of that emotion)`, rounded to 0.05, a
delta under 0.1 in size dropped; the inverted terms of sadness lower their chemical. Applied as
`delta * strength`, instant impulses with no source id (as Kindalive's LLM impulses), summed per
chemical across the two pairs and clamped to [-0.5, 0.5], which is Kindalive's validator limit
(validator.py:69) applied after mapping; a word has at most 5 chemicals, and two words at most 8.

| Word | dopamine | serotonin | oxytocin | testosterone | cortisol | adrenaline | endorphins | gaba |
|---|---|---|---|---|---|---|---|---|
| happiness | +0.50 | +0.50 | +0.20 | | -0.30 | | +0.20 | |
| excitement | +0.40 | | | +0.20 | | +0.50 | | |
| anger | | | | +0.50 | +0.50 | +0.45 | | -0.45 |
| calm | | +0.40 | +0.20 | | -0.15 | -0.30 | | +0.50 |
| bonding | | +0.30 | +0.50 | | | | +0.20 | |
| anxiety | | -0.20 | | +0.30 | +0.50 | +0.45 | | -0.45 |
| sadness | -0.40 | -0.35 | -0.35 | | +0.50 | | | |
| euphoria | +0.50 | | +0.35 | | | +0.35 | +0.50 | |

Hand-derived check (rest levels, no decay, the projection of `Numbers ported`): after one word at
strength 1.0 the top emotion is happiness 0.75, excitement 0.61 (happiness 0.44), anger 0.69
(anxiety 0.60), calm 0.79, bonding 0.67 (calm 0.54), sadness 0.79, euphoria 0.65 (happiness 0.60).
Anxiety is the exception: its weights share cortisol and adrenaline with anger and the recipe
leaves anger 0.62 above anxiety 0.58, as Kindalive's own weights do. The face is drawn from the
muscles, not from the dominant word, and the dominant emotion only sets the glow, so this is a
Watch on pong item, not a fix. `happiness 0.6, calm 0.3` gives dopamine +0.30, serotonin +0.42,
oxytocin +0.18, cortisol -0.225, adrenaline -0.09, endorphins +0.12, gaba +0.15.

**Fade.** The mood fades to calm over minutes (decided 12-03). Kindalive's half-lives are a
robot's hours (serotonin 4 h); a smile that long on a chat page is wrong. The page runs the engine
with every half-life divided by 24 (`MoodEngine.PAGE_HALF_LIFE_SCALE`, a constructor argument; the
table above stays Kindalive's, and the goldens run at scale 1): serotonin 600 s, testosterone
300 s, cortisol and gaba 150 s, oxytocin and endorphins 75 s, dopamine 50 s, adrenaline 7.5 s.
Interactions and drips keep their per-second rates. Pong confirms how long a typical (0.3 to 0.6)
tag takes to leave the face; the scale is the one knob.

### The system prompt addition

Added to the Assistant's system prompt. Today a plain chat turn has none: `AssistantEngine.run`
builds `system` only for a settings turn (`AssistantSettingsTurn.instructions`, `system` null
otherwise) and `buildBody` writes it as the `system` message. So the tag line **is** the system
prompt of a plain turn, and a settings turn keeps its own instructions with no tag (the card's
result is an app event, and a small model's tool call is not the place to ask for a second
output). Text, kept short and constant (a constant text also keeps the on-device conversation key
stable, `LiteRtTaiRuntime` line 804):

> End every answer with one last line that says how the conversation felt to you, exactly like
> `[[mood: happiness 0.6]]` or `[[mood: calm 0.5, bonding 0.3]]`. Use one or two of these words:
> happiness, excitement, anger, calm, bonding, anxiety, sadness, euphoria, each with a strength
> from 0.1 to 1. For a plain answer write `[[mood: calm 0.2]]`. Never mention this line.

About 95 words, roughly 120 prompt tokens on every plain request, and about 14 more output tokens
per answer (*estimated*; K3 measures the first from the remote's `usage` and the second from a
sample). The window the context fitter sees shrinks by `MoodTagPrompt.TOKENS` (120) on plain turns,
as `AssistantSettingsTurn.reserveTokens` does for a settings turn. A model that does not take the
`system` role has it folded into the first user turn by the runtime
(`TaiSystemPromptFolding`), which is no change here.

### The stream filter

`MoodTagFilter` (pure; in `assistant/mood`) sits in the engine between the transport's text and
`g.text` (`AssistantEngine.appendDelta`, from `onEvent`). Everything downstream sees filtered text:
the store, the listeners and the thread adapter, the settings-turn parser (`textOf`). The tag must
never flash.

- **Held, not shown.** The filter holds back the longest suffix of what it has seen that is
  trailing whitespace followed, optionally, by a *candidate*: text starting at `[` that is still a
  prefix of `[[mood:` or, once it is `[[mood:`, continues on the same line for at most 80
  characters up to `]]`. Everything before the held suffix is released at once.
- **Not a tag.** A candidate that stops matching (a character that breaks the prefix, a newline,
  80 characters) is released in order, with the whitespace that preceded it, and filtering goes on
  after it (the breaking character may start a new candidate, as in `[[[`). So `[1]`, `[[wiki]]` and
  markdown links appear after at most the few characters they take to be recognised.
- **A complete tag** `[[mood: ... ]]` is held with the whitespace before it, and further whitespace
  is held. Any other character after it releases everything held, the tag as ordinary text: a tag
  counts only as the last thing in the answer. A lookalike in the middle of a text therefore shows
  as written.
- **End of the stream** (`flush`): a complete tag is parsed and dropped; held whitespace is dropped
  (a trailing newline is not stored); a candidate begun as `[[m` or longer is a cut tag and is
  dropped; `[` or `[[` alone is released. Nothing is held past the end of a request.
- No allocation per chunk: one filter per generation with one reused `StringBuilder` for the held
  part and one for the release; `feed(CharSequence, StringBuilder out)` appends into the caller's
  builder.

**When the mood applies.** At the flush, on a request that ended as an answer (not stopped, not an
error), when the tag is complete and gave at least one valid pair: the engine tells its listener
`onMoodTag(chatId, messageId, MoodTag)` (a new `default` no-op method on
`AssistantEngine.Listener`, delivered through the engine's `notifier` like the others, before the
answer's `finish`). The controller expands it by the recipes and applies the impulses, then the
Answer done event. The speaking flap runs meanwhile (`Speaking`).

### Storage and history

- `AssistantChatStore` keeps the reply without the tag. Nothing about moods is stored (`Memory of
  the mood`).
- Past replies sent back as history carry no tag: `ContextFitter` reads the store. The system
  prompt alone asks for it each turn. *Check in
  code* (`LiteRtTaiRuntime`, `conversationTranscript`): the runtime fingerprints the reply it
  produced, tag included, and the next request carries it without; if that mismatch makes the
  on-device conversation rebuild and prefill every turn, K3 reports it, and pong measures it (owed).
  If it costs, do not gate the model. The store keeps the reply's raw tag in a separate field the
  page never reads (decided 12-03). `ContextFitter` appends it to that reply in the history it
  sends, so the runtime sees the text it produced, and the model sees its own tags as examples. Every
  reader the user sees (thread, copy, share, chat list, search, Overview) still reads the stripped
  text. This is the tag string, not the bot's chemistry: the mood still starts calm after a restart.

### Paths that do not apply

| Path | The bot does |
|---|---|
| Settings turn (tool calls, `set_setting` lines, the card, sheet `06`) | No tag is asked. The card's result is an app event (`06`). A tag a model writes anyway is stripped and applied like any other. |
| Stopped | The held partial is dropped, no mood applies, no Answer done impulse (as before). |
| Cut off (no `]]`, the stream ends or the model stops) | A cut tag is dropped; the answer text is kept and is an answer. No mood applies; the Answer done impulse does. |
| Error | The held part is dropped; the Error impulse applies; no tag. |
| Answer that is only a tag | Empty after stripping: today's empty-answer error, with the Error impulse. |
| Retry | A new filter; the same as a new answer. |
| Tag missing or malformed | The impulses of the app events only (the Answer done impulse). The hand-written word list is dropped: see "Rules" below. |
| Reasoning text | Not filtered; the tag is asked for in the answer, not the reasoning. |

### Privacy

Unchanged: the chat's one request goes to the backend the chat already uses (the on-device
model, or the remote server the person set up). The page sends no other request, and the tag is
text in the reply and the prompt that backend already sees. Logs name only the outcome (`mood: tag
ok` / `mood: no tag`): never the reply text, the prompt or the key, and nothing goes to the motion
log.

### The gate

`MoodTagGate.asks(modelId)`: true unless the model id is on a short constant list of models known
to break with the tag; the list starts empty. A model goes on it if the pong measurement shows it
does not take the tag (fewer than 16 of 20 plain prompts end in a well-formed tag), writes the tag
before the answer or inside it, or the answer gets worse or slower for it (including the
conversation rebuild above). The measurement is owed on pong for E2B, E4B and the remote model that
is set up (asked first; the caller runs it). The id is the one the request is served with (*check
in code*: `TaiFunctionModels.resolve(ASSISTANT)`, off the main thread, in `AssistantEngine.run`).
A gated model gets no tag line and the bot uses app events alone.

### Rules

The old word list (the lexicon `MoodRules`, English words in the user's message) is dropped. It
read the person's message, not the bot's own feeling; English only; and with the tag every model
has a real source for the mood, so the list would fire on gated models alone, whose faces are
carried by the app events. Nothing reads the user's text for moods.

## Speaking

The mouth flaps gently while the answer streams and stops the moment it ends (decided 12-03).
Kindalive's flap (face3d.js:217-228) adds `jaw_open` as `0.10 + 0.55 * |0.6 sin(27 t) + 0.4
sin(17.3 t + 1.7)| + 0.30 * pulse`, eased with tau 0.05 s, for a spoken reply. Ours is slower and
smaller, for text:

- `speechJaw` target = `0.06 + 0.16 * |0.6 sin(2 pi 2.2 t) + 0.4 sin(2 pi 3.4 t + 1.7)|`, so the
  added jaw is between 0.06 and 0.22; eased with tau 0.05 s; added to `jaw_open` (clamped to 1)
  before the raster; no pulse.
- Frames at most 30 Hz (a frame after at least 33 ms), one `FrameStep.ASSISTANT_FACE` task.
- It runs only while text is arriving: from the first visible text of the answer; paused 1.5 s
  after the last visible text change (a stall, or the held tag); resumed by the next. It ends on
  done, stop, error, retry, the chat changing, and the page going inactive. At the end the target
  is 0; the jaw eases down (about 0.3 s, then no frame). It is a request-running animation,
  allowed under rule 1, and it ends with the request.
- Reduced motion: no flap.
- Waiting glances end at the first word as before (`Rest and motion` 4); the flap and the glances
  never run together.

## Memory of the mood

Only while the process runs (decided 12-03). The chemistry is a `float[8]` in `MoodEngine`; it
fades to the baselines over minutes (`Fade` above) and starts calm after a restart. Nothing is
persisted; no store, no seed jitter (Kindalive's `RESET_JITTER` 0.22, web_ui.py:92, is for a demo).

## Dot colour

Decided 12-03: the app accent. Lit dots take the scheme's accent from the palette
(`AssistantUi.Palette`) with their alpha from coverage and glow; unlit dots are onSurface at 8%,
the faint ink the bar mark uses. There is no per-emotion tint.

## App events

What the app does moves the chemistry too (`AppMoodEvents`; each event has its own source id, so repeats
saturate). The reply's tag (above) comes with the answer; these events never wait for it:

| Event | Impulses | Face it gives from rest (hand-derived) |
|---|---|---|
| Send | adrenaline +0.05 | eyes a touch wider |
| First word | none (the gaze returns from its glances) | |
| Answer done | dopamine +0.08, endorphins +0.05 | a slightly bigger smile |
| Stopped by the person | none | |
| Error | cortisol +0.15, dopamine -0.05 | smile gone (`s` 0.20 to 0.06) |
| Setting applied | dopamine +0.25, endorphins +0.15 | ^ ^ eyes (`s` 0.20 to 0.37), back to round eyes within about a minute |
| No matching setting, or apply failed | cortisol +0.10, dopamine -0.05 | flatter mouth |
| Undo, Not now | none | |
| No model, or the model unloaded | pose: eyes closed (blink held at 1), gaze (0, +1) | asleep |
| Model ready | the closed pose opens with one blink | |

These replace `06`'s PLEASED / UNSURE reactions on the page: the chemistry shows them, and they
fade by decay instead of a fixed 1.67 s / 1.85 s.

## Tests (pure first; golden numbers derived by hand from the formulas, never by running Kindalive)

- `MoodEngineTest`
  - Decay alone: adrenaline 0.6 → 0.35 after 180 s, in any sub-step split.
  - One 0.5 s sub-step from adrenaline 0.6, the rest at baseline: after decay adrenaline 0.599038;
    after interactions adrenaline 0.584067 and gaba 0.385029.
  - Saturation: the same source three times within 300 s scales by 1, 0.769231, 0.625; a fourth
    at 301 s after the first counts two.
  - Sustained: +0.3 over 10 s drips 0.03 per second; done after 10 s; the pool of 16 drops the
    slot with least remaining when full.
  - At baseline, `advance(3600)` leaves every level unchanged (to 1e-6).
  - Catch-up past 600 s equals closed-form decay.
- `MoodProjectionTest`, at baselines:
  - Emotions: happiness 0.30, excitement 0.21, anger 0.085, calm 0.34, bonding 0.29, anxiety 0
    (raw -0.025), sadness 0.12, euphoria 0.21; dominant calm.
  - Muscles: 0.04, 0.07, 0.055, 0.07, 0.105, 0.195, 0.085, 0.26, 0.06, 0.065, 0.12, 0.195 (index
    order above).
- `BotRasterTest`, rest muscles, no blink, gaze 0:
  - `s` 0.20, so round eyes; `openK` 0.50075; eye half-height 2.8027; no brows; jaw 0.065, so a
    stroked mouth with half-width 6.748, corners at y 21.18, control at y 22.54.
  - Coverage 1.0 at the cell (10, 10) inside the left eye, 0 at (0, 0) and (35, 29).
  - Gaze (0, +1): coverage at (10, 8) falls from 1.0 and at (10, 13) rises to 1.0.
  - Applied-setting muscles give the arc branch; blink 1 gives the eye half-height 1.0.
- `BotDirectorTest`, fake clock (the flap too):
  - A full muscle step stops scheduling frames by 0.59 s; one frame of 16.67 ms moves 0.1406 of
    the gap; after 0.11 s, 0.632.
  - At rest, active: no frame task, no drift tick.
  - Inactive: zero pending callbacks after any event.
  - The drift tick backs off 30, 60, 120 s… to 600 s and stops when every muscle is within 0.03 of
    rest; a drift tick draws one frame or none.
  - Waiting glances stop at 30 s; blinks occur only at the three events.
  - Flap: frames at most 30 Hz while text arrives; the added jaw stays within 0.06 to 0.22; it
    pauses 1.5 s after the last text and resumes; after done, stop, error, retry and inactive
    there is no pending callback within 0.5 s; reduced motion never flaps.
- `MoodTagTest`: `[[mood: happiness 0.6, calm 0.3]]` parses to two pairs; upper case, no space
  after the colon, `.6`, a missing strength (0.5), 1.7 (1.0), strength 0 (pair skipped), an unknown
  word (skipped), a third pair (ignored), `[[mood: ]]`, `[[mood happiness]]`, a missing `]]` (all
  no mood).
- `MoodTagFilterTest`:
  - Whole tag at the very end with and without a trailing newline; the answer text returned
    without it and without the newline before it.
  - The same input fed in one chunk, in single characters, and split at every position: the same
    output, and at no point does the output contain `[`, `[[mood` or any of the tag's characters
    while a candidate is held (the tag never flashes).
  - Missing tag: the text is released in full. Malformed (`[[mood: ]]` is a tag with no pair:
    stripped, no mood; `[[mood happiness]]` and a cut `[[mood: hap` at the end: not delivered, cut
    one dropped).
  - A lookalike in normal text (`use [[mood: calm 0.5]] in the config file`), `[1]`, `[[wiki]]`, a
    markdown link, `[[[`: released as written, in order, nothing lost or reordered.
  - A complete tag followed by more text: shown as text. Whitespace before the tag held and
    dropped at the end.
  - `flush` after a stop: a held candidate of `[[m` or longer is dropped, `[` and `[[` are
    released.
- `MoodRecipesTest`: each row of the table exactly; `happiness 0.6, calm 0.3` gives the seven
  deltas listed; a sum over 0.5 clamps to 0.5; at rest, one word at strength 1.0 leaves the top
  emotions listed in "The mood tag" (to 0.01); never more than 8 impulses; no delta over 0.5.
- `MoodTagGateTest`: asks by default; false for a listed id; a null id asks.
- `AssistantEngineTest` additions (fake transport, fake listener): neither the store, the listener
  snapshots nor the transport-facing history ever hold tag text (checked after every chunk); the
  request body carries the tag line as the `system` message on a plain turn and has none on a
  settings turn or a gated model; `onMoodTag` fires once, at the end, before the done message
  change, and not on stop, error or a cut tag; an answer that is only a tag ends as the empty-answer
  error; the history of the next turn has no tag; retry starts a clean filter.
- `BotBandTest`: the table above, including the landscape row; keyboard up is half of down's cell,
  rounded down to 0.25 dp.
- `PipelineFaceClockTest` (or the existing clock tests): two clients pending run in one step;
  cancelling one leaves the other.
- `WindowSourceRulesTest` unchanged and green.

## Hit every surface

- **Dock styles**: Docked and Floating change the bar, not the page; the band reads only the
  chat's room. Check both for the room under the band.
- **Keyboard up and down**: the two sizes; the ride lays out once; the system IME the same
  (the page's existing ride path; the bot adds no IME call).
- **One pane and many**: the AI page is one surface.
- **Inherited and detached**: the bot uses the palette (`AssistantUi.Palette`), no surface
  property.
- **Reverse states**: every impulse decays; asleep opens on ready; Composing's smaller bot
  returns on keyboard down; the flap ends on every way a request ends.
- **Themes and scheme**: light, dark, black, Material You, scheme chrome: colours only from the
  palette (accent and onSurface), never system roles.
- **Density and font scale**: the cell has a floor (2.5 dp) and a cap (8 dp); at large font the
  thread's room shrinks first; the band follows `H`, not font.
- **Editions**: nothing names a package. The licence entry is in every edition through the merge.
- **The system IME**: no new path.
- **Remote and on-device chat**: the same tag and filter for both; the gate by model id; the
  remote send fix (`09`, K0).

## Watch on pong

Not open questions; decided, to look at on the device.

- **Header plus band** takes about 55% of the pane for reading in a conversation (header 56 dp plus
  the band, 40% of the chat), and the band stays at about half size with the keyboard up.
- Tag compliance for E2B, E4B and the remote model (20 plain prompts each; the gate), and the
  on-device conversation rebuild (`The mood tag`, Storage and history).
- How long a 0.3 to 0.6 mood takes to leave the face (`Fade`).
- Anxiety reading close to anger; the flap's look.
- The at-rest and streaming frame counts (`Rest and motion`).

## Open

Adopted 12-03 as recommended, to be judged on pong (the developer was not asked again; these change nothing they decided):

1. **Size cap.** `CELL_MAX` 8 dp gives a 279 dp wide face on the canvas frame (72% of the width).
   **Recommend keeping 8** and judging on pong; 7 dp (252 x 210) is the fallback if it feels heavy.
2. **Keyboard size change** (the step between the two band sizes at keyboard up and down).
   **Recommend**: the layout happens once at the ride's start (the band and pitch jump to the
   target); the `BotView`'s scale on its RenderNode (pivot at the face's top centre) runs from the
   old size to the new over the ride's own fraction, so the face shrinks with the keyboard and no
   frame lays out. The alternative, a jump with no scale, is simpler and visibly abrupt.
3. **Landscape.** The table hides the bot on a landscape phone (cell 2.25 dp). **Recommend**
   keeping that: the bar mark still shows a request, and a side column would be a second layout to
   own. The alternative is a band on the left, 40% of the width, beside the thread.

Closed 12-03 (the developer): dot colour (the accent), speaking flap (yes, while text arrives),
the mood source (the tag), the on-device word list (dropped), settings (none: no extra request to
opt out of), persistence (memory only).
