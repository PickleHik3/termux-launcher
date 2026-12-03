# 01 Face model and its Java port

Pure Java, no Android imports, so it runs in plain unit tests. Package
`com.termux.app.assistant.face`. Source of truth: `~/reports/dotface-anim/gen/dotface.py` (line
numbers below are that file's) with `REPORT.md` and `FIX-1.md`. The port matches the generator's
numbers, not just its parameters; a golden test proves it (below). Copy the generator into the
slice's brief as a read-only reference; do not commit it.

## Parts

| Class | Ports | Job |
|---|---|---|
| `FaceParams` | `Params` (58) | Mutable holder: size, energy, mood, gaze x/y, follow x/y, lid l/r, mouth width/x, skew, jaw, voice, meter, bars[7], happy, cheek, brow, spark, sleep, spark/sleep epochs. `set(FaceParams)` and `mix(a, b, w, out)`. |
| `FacePoses` | `REST` (85), `PERIOD` (96) | Static start poses: ready, listening, thinking, answering, pleased, unsure, asleep, with the energy, mood and attention in REPORT.md's table. |
| `FaceTimeline` | `state_at` (171), `utterance` (127), `gaze` (155), `blink` (150), `make_beats` (99), `timeline` (431) | Fills a `FaceParams` for a named loop or gesture at time t. Seed 47017 and derived seeds make the beats and phase offsets **once, at class load**, into fixed arrays. |
| `FaceMorph` | `morph` (398), `ease` (34), `recoil` (44) | Minimum-jerk quintic for geometry; energy and mood load the opposite way then follow a spring, damping 0.73; saccades 52 to 60 ms. Starts from the **current sampled params**, not a baked frame zero. |
| `FaceRaster` | `render` (234), `lattice`, `edge`, `capsule`, `ellipse`, `mouth_shape` (190 to 228) | `render(FaceParams, t, float[] accent, float[] white)`: rasterizes onto an SS x SS subcell lattice per cell, white over accent, averages. |
| `FaceLeds` | `respond` (469) | LED persistence: gain `1 - 2^(-dt/halfLife)`, half-life 24 ms rising and 74 ms falling; if accent plus white exceeds 1, scale the sum to 1 keeping hue. |

Two sizes only: hero 17x13 and mini 9x7 (`SIZES`, 22). The mini's differences (taller single-column
eyes, two-dot thinking mouth, three meter peaks, one thinking light, closed blink widens into two
short strokes) stay inside `FaceRaster` behind `size == 9`, as in the generator.

## Pleased

Port the post-`FIX-1` generator: each eye one upturned ^ arc, 4 to 5 dots wide, one stroke thick,
open at the bottom, nothing lit under it; cheeks two or three soft dots on row about 8, outside
the eye columns (left cheek columns 0 and 1, right 15 and 16), arriving a little later and lingering
on the release.

## Allocation rule

`FaceRaster`, `FaceLeds` and `FaceTimeline` write into caller-owned arrays. Subcell scratch
(17 x 13 x 64 = 14,144 floats per channel) is allocated once per `FaceRaster`. No boxing, `List`
or lambdas in `render`. Start at SS 8 (decided 12-03); SS 4 only per `02`.

## State vocabulary

`enum FaceState { READY, LISTENING, THINKING, ANSWERING, PLEASED, UNSURE, ASLEEP }`, one to one
with `FacePoses`. Gestures: `BLINK`, `DOUBLE_BLINK`, `GLANCE` (hero only, except `BLINK`, which the
mini has too). Transitions between states are a `FaceMorph` of the current params into the target's
start pose, using REPORT.md's durations (0.7 to 0.87 s; pleased and unsure are lift, hold, return
over 1.67 s and 1.85 s). Final 180 ms eases the LED residual into the destination.

## Tests (pure, first)

- `FaceModelGoldenTest` with a fixture under `app/src/test/resources/face/` (under 60 KB, not
  the baked library). Pick with a one-off script from `frames/17x13/*.json` and `frames/9x7/*.json`:
  hero `ready`, `listening` (frames 0, 60), `thinking` (90), `answering` (40), `pleased` (peak,
  about frame 60), `unsure` (peak), `asleep`; mini `ready`, `blink` (12). Java `FaceRaster` plus
  `FaceLeds` must match every cell within 0.01 per channel.
- `FaceLedsTest`: rise and fall half-lives; hue-preserving clamp.
- `FaceMorphTest`: endpoints exact; velocity continuous; spring settles within 180 ms of the end.
- `FaceTimelineTest`: loops wrap with a step under 0.04; blink closure 40 ms; double blink
  onsets 247 ms apart.
- `FacePosesTest`: pleased has no lit cell under an eye arc; cheeks outside the eye columns.
