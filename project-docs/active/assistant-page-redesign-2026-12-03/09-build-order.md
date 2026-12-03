# 09 Build order, slices and tests

Pure model tests first. Each slice lists the files it touches (all under
`app/src/main/java/com/termux/app/` unless noted); slices in the same wave touch disjoint files and
can run in parallel. Workers run compile and the touched tests only; the caller runs
`scripts/contract-tests.sh` and the full suite. Pong checks are the caller's, asked first.

## Wave 1: the model (pure)

**S1 Face model and port.** New `assistant/face/`: `FaceParams`, `FacePoses`, `FaceState`,
`FaceTimeline`, `FaceMorph`, `FaceRaster`, `FaceLeds`; tests `FaceModelGoldenTest`, `FaceLedsTest`,
`FaceMorphTest`, `FaceTimelineTest`, `FacePosesTest` under `app/src/test/java/.../assistant/face/`;
fixture `app/src/test/resources/face/`. Spec `01`. Gate: golden test within 0.01 per channel.

## Wave 2: runs in parallel after S1 (disjoint files)

**S2 Face view and director.** New `assistant/face/FaceDirector`, `FaceClock`, `FaceView`,
`FaceMark`; tests `FaceDirectorTest`, `FaceViewTest`, `FaceMarkTest`. Spec `02`, the pure part of
`07`. Touches no existing file.

**S3 Copy.** `res/values/strings_assistant.xml` only. Spec `08`.

**S4 State mapper.** New `assistant/face/FaceStateMapper` and its test: model status, request phase,
errors, card results to state and reaction. Specs `03`, `04`, `05`, `06`. Pure; no existing file.
(S4 needs only S1's `FaceState`.)

## Wave 3: after S2, S4 and the bottom-edge branch (serial where they share a file)

**S5 Page wiring.** `assistant/AssistantPageController` (owns the director, feeds the mapper from
engine status, composer callbacks, card results; releases the director on detach),
`assistant/AssistantPageView` (shown and hidden, calls `setActive`). Spec `02`, `04`, `05`, `06`.
Tests: `AssistantPageBackTest` and a new `AssistantPageFaceTest` for active and inactive.

**S6 Idle, header, Composing and status-row views.** `assistant/AssistantThreadAdapter` (the status
row's mini, `05`) and `assistant/AssistantChatView` (hero in the empty block,
header mini, `showHeaderMark`). Specs `03`, `04`, `07` header. Test: `AssistantChatViewTest`
additions. Depends on S5's API (`showHeaderMark`, `setActive` on the views); agree the two method
names in the briefs. S5 and S6 touch disjoint files and may run in parallel once those names are
fixed.

**S7 Control bar mark.** `controlbar/MarkDrawer.java`, `controlbar/PagePill.java`. Spec `07`, bar
part: the mark mirrors the director while a request runs and parks on `READY` otherwise, so S7 also adds a
bar-side listener on `FaceDirector` that redraws on frame changes only (needs S2's director API).
Depends on S2's `FaceMark` and `FaceDirector` only, so it can start with Wave 3 and runs in parallel with S5 and
S6.

S7 tests: `MarkDrawer` draws the mark for the AI pip only; at rest (no request) the bar schedules no
callback; during a request it redraws only when the director's frame changes; after the request ends,
or at the 30 s cap, it draws once more and schedules nothing.

**S8 Setting-change card.** `assistant/AssistantCards.java`, `assistant/SettingsCard.java`,
`assistant/AssistantThreadAdapter.java` (card item and `declineCard`), strings from S3. Spec `06`.
Runs after S6, because S6 also edits `AssistantThreadAdapter` (the status row's face, `05`); S5
implements `declineCard` in `AssistantPageController`, so agree that name in the briefs. Not now's resolved look is "Not applied" kept in the thread (decided 12-03).

## Merge and checks

- After each wave: compile, touched tests, `scripts/contract-tests.sh` (add `--regenerate` only if a
  settings declaration changed; none is expected).
- After wave 3: one device check batch on pong (ask first, name the serial): Idle blink and glance
  timing, stillness at rest (no `Choreographer` frames while parked, see `docs/agents/performance.md`),
  keyboard up and down on Docked and Floating, bar mark at both styles, a request run through
  waiting, streaming, finished, error. Owed items go on `project-docs/device-checks.md`.
- Hit every surface: dock styles, keyboard up and down, one pane and many (the AI page is one
  surface; nothing to clamp), inherited and detached (the face uses palette, no surface property),
  reverse states (every reaction returns to ready), themes and scheme, density and font scale,
  editions (nothing here names a package), the system IME (no new path).

## Not in any slice

Quick-action tiles, new assistant tools, the bottom-edge fix, baked frames.
