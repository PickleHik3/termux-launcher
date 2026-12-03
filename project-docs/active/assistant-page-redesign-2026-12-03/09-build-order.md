# 09 Build order, slices and tests

Pure model tests first. Each slice lists the files it touches (all under
`app/src/main/java/com/termux/app/` unless noted); slices in the same wave touch disjoint files and
can run in parallel. Workers run compile and the touched tests only; the caller runs
`scripts/contract-tests.sh` and the full suite. Pong checks are the caller's, asked first.

**Amended 12-03:** S1 to S8 below are the Dot face slices, built through `6647df6c4` (*check git*
for which merged). The bot (`10`) is built as slices **K0 to K6** at the end of this sheet; they
remove the page's hero, header mini and status-row mini that S5, S6 added, and keep S7's bar mark.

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

## The bot: slices K0 to K6 (12-03)

Same rules as above: paths under `app/src/main/java/com/termux/app/` unless noted, tests under the
matching `app/src/test/java/...`; slices in one wave touch disjoint files. Every file that ports
Kindalive carries the MIT header (`10`, "Parts"). Nothing in `controlbar/`, `settings/`,
`TermuxActivity` or the keyboard files.

### Wave A: no dependencies, in parallel

**K0 Remote send gate** (a bug, found in code 12-03). With the Assistant's pick set to a remote
model, `TaiSettings.getDefaultAssistantModel()` returns `remote/<id>`; `ModelAvailability.stateOf`
gives `REMOTE_READY`, which `AssistantModelStatus.stateOf` maps through its default branch to
`NOT_DOWNLOADED` (and `compute` to `NONE` when neither Gemma is on the phone), so
`AssistantModelPresenter.canAnswer` is false and `AssistantPageController.submit` holds every
message, though `FeatureRequest` would have sent it to the remote. The chip also says E2B
(`shortName`'s fallback) or No model. A second case: with Automatic and "Prefer remote", the
default id is the local model while the request goes remote; the page then gates on the local
model's state. Fix: `AssistantModelStatus` gains `Kind.REMOTE_READY` and
`Kind.REMOTE_NOT_SET_UP` (not collapsed to `NONE`), and reads whether the Assistant's request goes
remote from the same resolution `FeatureRequest` uses (`TaiFunctionModels.resolve(ASSISTANT)`,
off the main thread in its poll; *check in code* that this is the rule); `canAnswer` is true for
`REMOTE_READY`; the chip shows the remote model's name (the server's id, ellipsized) and no "· on
phone"; the Idle subline stays hidden. Files: `assistant/AssistantModelStatus.java`,
`assistant/AssistantModelPresenter.java`, and the chip's text where it is set (*check*:
`AssistantChatView` or `AssistantPageController`; K0 merges before Wave C, so the overlap with K4
and K5 is sequential). Tests: `AssistantModelStatusTest` (remote ready, remote not set up, not
collapsed to NONE), a presenter test (`canAnswer` and the chip for both). The same fix is a
candidate for `dev` if the stable has the remote picker; the coordinating session decides.

**K1 Mood engine.** New `assistant/mood/MoodChemicals`, `MoodEngine`, `MoodProjection`,
`AppMoodEvents`. Tests `MoodEngineTest`, `MoodProjectionTest`, `AppMoodEventsTest` with `10`'s
golden numbers. Pure; no existing file. Fixes the muscle and emotion index order of `10`. The
engine takes a half-life scale (`MoodEngine.PAGE_HALF_LIFE_SCALE` 1/24 for the page, 1 in the
goldens; `10`, "The mood tag", Fade), with a test of both.

**K6 Licence and credit.** `THIRD_PARTY_NOTICES.md`: an entry under "Vendored and adapted code"
(Kindalive, MIT, Copyright (c) 2026 Andrew Smith; which files port which, the commit the port was
read at) and an "MIT notice for Kindalive" section with the full text, as nlohmann/json has; the
licence table gains `LICENSES/MIT-Kindalive.txt` (new, the full MIT text with Kindalive's
copyright). The app's licence screen already shows `THIRD_PARTY_NOTICES.md`, so `app/build.gradle`
needs no change. `docs/en/On_Device_AI.md`: one short paragraph under "Where it lives" that the
Assistant's face and mood are adapted from Kindalive, with the link, and that the Assistant's reply
ends with a short mood line the app hides, so nothing more is sent anywhere than the chat's own
request. Docs only.

### Wave B: after K1, in parallel

**K2 Bot drawing.** New `assistant/face/BotRaster`, `BotDirector`, `BotView`, `BotBand`;
`assistant/face/PipelineFaceClock` gains its second slot. Tests `BotRasterTest`,
`BotDirectorTest`, `BotBandTest`, `PipelineFaceClockTest`, `BotViewTest` (Robolectric: 1080 dots
across one `drawPoints` and the lit circles; nothing allocated across 100 `onDraw`). Also the
speaking flap (`10`, "Speaking"): `BotDirector.onSpeechText(nowMs)` and `endSpeech()`, the jaw added
before the raster, 30 Hz at most; tests in `BotDirectorTest`. Reads K1's `MoodProjection` index
order only. Measures `render` on pong only if the caller asks.

**K3 Mood tag.** The prompt addition, the stream filter, the parse and the mapping (`10`, "The mood
tag"). New `assistant/mood/MoodTag`, `MoodTagFilter`, `MoodRecipes`, `MoodTagPrompt`,
`MoodTagGate`; edits `assistant/AssistantEngine.java` only: the system line on plain turns and its
window reserve in `run`, one filter per `Generation` fed from `appendDelta` and flushed after
`call.await()` (dropped on stop and error), `Listener.onMoodTag(long chatId, long messageId,
MoodTag tag)` as a `default` no-op delivered through the engine's `notifier` before `finish`, and the
gate read in `run` (*check in code*: `TaiFunctionModels.resolve(ASSISTANT)` for the id). Tests
`MoodTagTest`, `MoodTagFilterTest`, `MoodRecipesTest`, `MoodTagGateTest` and additions to
`AssistantEngineTest` (`10`, "Tests"). Uses K1's chemical index order only (constants in
`MoodRecipes`, no import of the engine). The engine's stream path is K3's alone: no other slice in
any wave edits `AssistantEngine.java` (*check git*: the bottom-edge branch should not). K3 also
reports the measured prompt and output token cost and, from the LiteRT runtime, whether the
conversation is rebuilt every turn (`10`, Storage and history). Not built: the old interpreter
call, the gate by model size and the word list.

### Wave C: after K0, K2, K3 and the bottom-edge branch; K4 and K5 in parallel

Agree in both briefs: the controller's view interface (`AssistantPageController.FaceViews`, today
`bindFace`, `showHeaderMark`, `setScreen`) becomes `bindBot(BotDirector)` and `setScreen(Screen)`;
`AssistantPageView` calls `BotDirector.setActive(boolean)` from its shown and hidden callbacks and
`onDetachedFromWindow`.

**K4 Page views.** `assistant/AssistantChatView` (the band and `BotView` above the thread; the
hero, the header mini and `showHeaderMark` removed), `assistant/AssistantPageView` (`BotBand`
applied in the layout the keyboard ride makes, compared before set; the interface above; the
scale step if the developer picks it, `10` Open 2), `assistant/AssistantThreadAdapter` (the
status row text only; `bindFace` gone), `assistant/AssistantUi` (`dressFace` if unused),
`assistant/face/FaceView` and its test deleted if nothing references them. Tests:
`AssistantChatViewTest`, `AssistantPageStatusRowTest`, `AssistantPageRideTest` (the band changes
once per ride, never per frame).

**K5 Controller wiring.** `assistant/AssistantPageController`: owns `MoodEngine` and
`BotDirector`, created with the page and dropped in its release; feeds app events (`10`) and gaze;
implements `AssistantEngine.Listener.onMoodTag` (agree the name and signature with K3's brief):
expands the tag by `MoodRecipes`, applies the impulses, then the Answer done event; tells the
director when visible text arrives (`onSpeechText`) and when a request ends (`endSpeech`: done,
stop, error, retry, chat change). No second request, no interpreter. Keeps the `FaceDirector` and
`FaceStateMapper` for the bar mark, never active. Tests: `AssistantPageFaceTest` rewritten for the
bot, a new `AssistantPageMoodTest` (a tag becomes impulses before Answer done; no tag gives the app
event alone; a tag after stop or error never applies; the flap starts and ends with the text). `FaceStateMapper` keeps only what the bar needs; its page-only
reactions (`PLEASED`, `UNSURE` on the status row) go if nothing else reads them.

### After Wave C

Compile, the touched tests, `scripts/contract-tests.sh`; the caller runs the full suite. One pong
batch (asked first, serial named): the at-rest reading of `10`; the band at keyboard up and down
on Docked and Floating; one request per message on both the on-device model and the remote (the remote's request count;
the `mood:` log line says tag ok or no tag); tag compliance for E2B, E4B and the remote model (20
plain prompts each, `10`, "The gate"); the speaking flap's look and its end; a setting applied (^ ^
eyes, then still within a second); how long a mood takes to fade. Owed items go on `project-docs/device-checks.md`.
