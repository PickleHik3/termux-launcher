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
| `MoodEngine` | mood | `engine/neurochemical_engine.py`, `engine/interactions.py`, `engine/impulse.py` | `float[8]` levels and baselines; `impulse(chem, delta, durationS, source)`; `advance(dtS)` in sub-steps; a fixed pool of sustained drips; saturation per app source. |
| `MoodProjection` | mood | `emotions/projection.py`, `expression/face.py` | Static weight tables; `emotions(engine, float[8] out)`, `muscles(engine, float[12] out)`, `dominant(float[8])`. |
| `AppMoodEvents` | mood | ours | The app events' impulses (table below). |
| `MoodGate` | mood | ours | Pure: whether a turn is read by the model or by rules. |
| `MoodPrompt` | mood | `interpreter/prompt_builder.py` | The adapted system prompt and the user prompt builder. |
| `MoodReply` | mood | `interpreter/llm_interpreter.py` (`_extract_json_payload`, 56-79), `interpreter/validator.py` | Pure parse and validate of the model's text into at most 8 impulses. |
| `MoodRules` | mood | ours (see "Rules" and Open) | The on-device reading of the user's text. |
| `MoodInterpreter` | mood | `interpreter/llm_interpreter.py` (196-256) | The one-shot `FeatureRequest` call, its timeout and cancel. The one class in `mood` that touches `com.termux.ai`. |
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

- Decay: `level += (baseline - level) * (1 - 2^(-dt / halfLife))` (chemicals.py:95-101).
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
- **No glow shadow** (`shadowBlur`, 249-252): a blurred shadow per dot is a layer per dot. The
  lit dot's growing radius carries the light.
- **No endless frame loop** (`requestAnimationFrame` at 200 runs forever) and no 10 Hz push
  (`REFRESH_HZ`, web_ui.py:61): see "Rest and motion".
- **No random blinks or saccades** (blinks every 2.4-6.0 s at 210, glances every 1.8-5.0 s at
  214): see "Rest and motion".
- **Coverage**: Kindalive reads a canvas's antialiased alpha (231, 241). We sample each dot's
  cell on a 4 x 4 lattice of sub-points against the same shapes (strokes as capsules around the
  centre line; the quadratic flattened into 16 segments once per frame). Numbers match at cell
  centres and in the open (golden tests), not pixel for pixel at edges.
- **Unlit colour**: Kindalive's white at 3.5% (257) reads only on black; ours is onSurface at 8%
  (`02`, reads on glass and on Solid).
- **Gaze** adds a vertical offset (Kindalive moves eyes sideways only, 150): "Looking down".
- **Speaking flap** (217-228) is not ported now (Open: look).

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
differs from the last one applied. The step between the two sizes (Open: motion) is drawn by the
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

**At rest nothing draws** (performance.md rule 1). The bot draws a frame only while one of these
is true, and each ends on its own:

1. **Ease**: some muscle's current value is more than 0.005 from its target. With `k = 1 -
   exp(-dt / 0.11)` a full step of 1.0 is inside 0.005 after `0.11 * ln(200) = 0.58 s`; then the
   current value snaps to the target and the ease stops.
2. **Blink**: a blink is running (0.16 s).
3. **Gaze**: the gaze is more than 0.01 cells from its target (tau 0.06, about 0.3 s).
4. **Waiting**: a request is waiting for its first word, at most 30 s (decided 12-03 for
   Thinking): the eyes glance to `(±1.1, -0.8)` and back to `(0, -0.8)`, a new target every
   0.9-1.6 s (seeded), each move a gaze ease. The first word, the end of the request, or 30 s end
   it; at the cap the gaze holds.

**Blinks**: never on a timer. One blink 0.5-1.0 s after the page becomes active; one at Send;
one 0.3 s after an answer ends. That is all.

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

**Reduced motion** (animator scale 0): no eases, blinks or glances; each change draws its target
once.

**Frames** come from `FrameStep.ASSISTANT_FACE` through the page's one `PipelineFaceClock`, which
keeps up to two pending frame tasks in a fixed two-slot array (the bar's director and the bot)
and runs both in its step. No new frame hook: `WindowSourceRulesTest.FRAME_HOOKS` does not grow.

**At-rest test** (pong, asked first, rate named): the AI page in front, untouched, 60 s after the
last event, `dumpsys gfxinfo` over 10 s counts no frames from the page (the same as the bar mark).
A second reading after a setting is applied: frames for about 0.6 s, then none.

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
one `drawPoints` for the unlit dots; one `drawCircle` per lit dot (typically 150-300). The K2
slice measures `BotRaster.render` and `onDraw` on pong (asked first) and names the display rate;
over 2 ms for the render, it drops to 3 x 3 samples and reports.

## The interpreter

**When**: once per user message, at Send, in parallel with the answer, when `MoodGate` says the
model reads it. Not on the answer: the bot reacts to what the person said; what the app did
(answer done, error, card) comes through app events.

**Input**: the message (first 2,000 characters) and, as one prior turn, the previous answer of
the chat (first 600 characters) if there is one (Kindalive sends history, prompt_builder.py:138-142).

**System prompt**, adapted from `INTERPRETER_SYSTEM_PROMPT` (prompt_builder.py:12-128). Kept
verbatim: "Available chemicals and what they represent" (40-48), the intensity scale (50-59), the
rules (61-81) with "robot" read as "assistant", "JSON FORMAT REQUIREMENTS" (83-89), and the
single-event and multi-fact calibration lines (93-113). Dropped: the reply and voice
instructions (13-38) and the full grandmother JSON (117-125), replaced by its impulses-only form.
The opening becomes:

> You read how a message to a phone's assistant moves the assistant's neurochemical mood model.
> Return a JSON object with exactly one field: {"impulses": [ ... ]}.
> `impulses` is a JSON array of chemical-impulse objects (0 to 8 of them), each like
> {"chemical": "dopamine", "delta": 0.25}, with "duration_seconds" only for ambient conditions.

and the end: "Respond ONLY with the JSON object. No prose outside it, no markdown fences." Most
messages to an assistant are requests, not news; one added calibration line says so: `"what's
the weather tomorrow"` → `[]`; `"thanks, that worked!"` → `dopamine 0.15, oxytocin 0.10`.

**User prompt**: Kindalive's freeform preamble (158-173) with "the robot's OWNER is speaking to
the robot" read as "the person is talking to the assistant", then `Current dominant mood: <name>`
and `Current chemical summary: <top 4 by |level - 0.5|, as name=0.00>` (197-203), then
`Message: <text>`. No personality and no affinity lines (we have neither).

**Schema**: `{"impulses": [{"chemical": string, "delta": number, "duration_seconds": number?}]}`;
a bare array is accepted too (llm_interpreter.py:89-96).

**Request**: `FeatureRequest.Call.chat(TaiFunction.ASSISTANT, body).priority(INTERACTIVE)
.timeoutMs(10_000)` started with `FeatureRequest.get(ctx).start(call, sink)` so it has a
`Handle`. The body names the model explicitly: the resolution's remote name (`remote/<id>`), so
the call can never fall to a local load if the pick changes under it. `stream: false`,
`temperature: 0` (config/interpreter.toml), `max_tokens: 512` (Kindalive asks 1024 with a reply
to write; impulses need far less, and reasoning models need room). No `response_format`: not
every OpenAI-compatible server takes it.

**Validation** (`MoodReply`): strip code fences (llm_interpreter.py:26-28); start at the first
`[` or `{` (71-77); drop a `+` before a number and trailing commas (36-39, 51-52); parse; more
than 8 impulses rejects the reply (validator.py:38-41); an unknown chemical is skipped (53-57); a
missing or non-numeric delta rejects it (60-66); delta clamped to [-0.5, 0.5] (69); duration to
[0, 300] s, non-numeric as 0 (72-77). A rejected reply, a timeout or a transport error gives **no
impulses**. Kindalive instead applies a cortisol +0.05 nudge on failure (fallback_rules.py:17-24);
we do not, or a flaky network would make the bot drift into stress.

**Cancel with the turn**: at most one mood call in flight. A newer Send, Stop, New chat, opening
another chat, deleting the chat and the page's release cancel it (`Handle.cancel()`); a result
applies only if its turn token is still current. A result that lands after the answer ended
still applies (the person's words still count).

**Threads and logs**: the call runs on the assistant's background executor; impulses apply on
the main thread. Logs name the outcome only (`mood: model, 3 impulses` / `mood: failed
<errorCode>`): never the message, the reply text, the prompt or the key, and nothing goes to the
motion log.

## The gate

`MoodGate.useModel(resolution, remoteReady)`: true only when the Assistant's chat request goes
to the remote provider (the same resolution `FeatureRequest` uses for `TaiFunction.ASSISTANT`;
*check in code* that `TaiFunctionModels.resolve(ASSISTANT)` is that rule) and the remote is set
up. Every on-device model is gated off, E4B included: the runtime answers one request at a time,
so a mood call would queue in front of or behind the answer, and the brief's rule is that
nothing leaves the phone for moods when the chat runs on it. Gated turns use `MoodRules` and the
app events.

## Rules (on-device and fallback)

Kindalive has no rule interpreter to port: its rules are the one cortisol nudge above; the 14
source rules were removed upstream (fallback_rules.py:6-8). The bot on a phone model gets its
moods from two places:

1. **App events** (`AppMoodEvents`, always, model or not; each has its own source id, so repeats
   saturate):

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

2. **`MoodRules`** on the message, gated turns only: a short lexicon (Open: rules has the
   proposed table). Nothing else reads the text.

These replace `06`'s PLEASED / UNSURE reactions on the page: the chemistry shows them, and they
fade by decay instead of a fixed 1.67 s / 1.85 s.

## Dot colour

Open (below). Until the developer picks, builders use option A.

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
- `BotDirectorTest`, fake clock:
  - A full muscle step stops scheduling frames by 0.59 s; one frame of 16.67 ms moves 0.1406 of
    the gap; after 0.11 s, 0.632.
  - At rest, active: no frame task, no drift tick.
  - Inactive: zero pending callbacks after any event.
  - The drift tick backs off 30, 60, 120 s… to 600 s and stops when every muscle is within 0.03 of
    rest; a drift tick draws one frame or none.
  - Waiting glances stop at 30 s; blinks occur only at the three events.
- `MoodReplyTest`: fences, prose before the JSON, `+0.35`, trailing commas, 9 impulses (rejected),
  an unknown chemical (skipped), delta 0.9 (0.5), duration 900 (300), a bare array.
- `MoodGateTest`: remote resolution and set up gives true; remote not set up, E2B, E4B give false.
- `MoodInterpreterTest`: a fake `FeatureRequest`; a newer Send, Stop and release cancel; a stale
  token drops the result; no log line carries the message or key (capture the logger).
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
  returns on keyboard down.
- **Themes and scheme**: light, dark, black, Material You, scheme chrome: colours only from the
  palette (accent and onSurface), never system roles.
- **Density and font scale**: the cell has a floor (2.5 dp) and a cap (8 dp); at large font the
  thread's room shrinks first; the band follows `H`, not font.
- **Editions**: nothing names a package. The licence entry is in every edition through the merge.
- **The system IME**: no new path.
- **Remote and on-device chat**: the gate; the remote send fix (`09`, K0).

## Open: look

1. **Dot colour.** (A) Every lit dot in the palette's accent, its alpha from coverage and glow; the
   off dots onSurface at 8%. The face's shape carries the mood. (B) Kindalive's tint: the lit dots
   take the dominant emotion's colour (web_ui.py:75-84: happiness #E6A23C, excitement #D96B2C,
   anger #C4513F, calm #4FB7A6, bonding #7FB3D9, anxiety #B892D1, sadness #6B87A8, euphoria
   #C678DD), eased with the muscles' `k`. (C) The accent, mixed 30% toward (B)'s colour.
   **Recommend A**: it follows the scheme on every theme, and B's eight hues ignore Material You
   and light panes (rust red on a light glass pane reads as an error). B is a one-function swap
   later if the developer wants Kindalive's look.
2. **Speaking flap** (face3d.js:217-228, a jaw flap at syllable rate while the reply is spoken).
   **Recommend not now**: the page shows text, not speech, and a flap while streaming is a
   continuous animation for the whole answer. Port it with voice output.
3. **Size cap.** `CELL_MAX` 8 dp gives a 279 dp wide face on the canvas frame (72% of the width).
   **Recommend keeping 8** and judging on pong; 7 dp (252 x 210) is the fallback if it feels heavy.

## Open: rules

The lexicon `MoodRules` applies on gated (on-device) turns, matched on lowercased whole words,
first match per row, at most three rows per message, English only. **Recommend this table**:

| Words | Impulses |
|---|---|
| thanks, thank you, thx, cheers | oxytocin +0.15, dopamine +0.10 |
| great, awesome, perfect, love, nice, works, worked | dopamine +0.15, endorphins +0.05 |
| sorry, sad, tired, lonely | cortisol +0.10, oxytocin +0.05 |
| broken, wrong, doesn't work, failed, stupid | cortisol +0.10, adrenaline +0.05 |
| hello, hi, hey, good morning | oxytocin +0.10, dopamine +0.05 |
| "!" two or more times | adrenaline +0.10 |

Each row has its own source id, so repeats saturate. The alternative is app events only (no text
reading at all on the phone). Recommend the lexicon: the developer asked for "some pre defined
emotions" on device, and app events alone barely move the face in a plain question-and-answer
chat.

## Open: motion

The step between the two band sizes at keyboard up and down. **Recommend**: the layout happens
once at the ride's start (the band and pitch jump to the target); the `BotView`'s scale on its
RenderNode (pivot at the face's top centre) runs from the old size to the new over the ride's own
fraction, so the face shrinks with the keyboard and no frame lays out. The alternative, a jump
with no scale, is simpler and visibly abrupt.

## Open: landscape

The table hides the bot on a landscape phone (cell 2.25 dp). **Recommend** keeping that: the bar
mark still shows a request, and a side column would be a second layout to own. The alternative is
a band on the left, 40% of the width, beside the thread.

## Open: settings

None declared. One candidate if the developer wants it: `assistant_mood_reads_messages`, boolean,
default true, title "Moods from your messages", summary "The remote model also reads how each
message feels, in one short extra request." **Recommend not now**: the text goes only to the
server the chat already uses, and the extra request is small (roughly 700 prompt tokens with the
trimmed prompt, under 100 out; *estimated*, K3 measures it). If added, the coordinating session
sequences it after the open settings branch merges.

## Open: persistence

**Recommend** the mood lives in memory only and starts at the baselines with the process (no
store, no seed jitter: Kindalive's `RESET_JITTER` 0.22, web_ui.py:92, is for a demo). The launcher
process rarely dies, so the mood carries across days anyway.
