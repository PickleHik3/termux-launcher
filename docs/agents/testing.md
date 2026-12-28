# Testing and device checks

## Unit and layout tests

- JUnit 4, Robolectric where Android behaviour is needed, AndroidX Test for instrumentation.
  Tests sit beside their module in `src/test/java` / `src/androidTest/java`, mirror the
  production package, and end in `Test`.
- Robolectric layout tests use `@GraphicsMode(GraphicsMode.Mode.NATIVE)` so text has real
  metrics; a layout assertion in legacy mode proves nothing.
- The full suite is green (thousands of tests). If failures appear, compare the failing test
  *name lists* against a clean worktree, never the counts.
- `TerminalIOPreferencesDataStoreLazyModeTest` is a known order-dependent flake (a static
  singleton in `TerminalIOPreferencesFragment`); it passes alone.

## The emulator

The emulator is for screenshots, drivable checks and how a motion looks (`app-driver.sh film` on `office`
or `omen`); pong is the truth for frame times and for what the emulator cannot show (below).
Use the host's android-control skill (`ad`) rather than re-deriving the setup. What must hold:

- An AVD such as `tl16`, with a GPU mode that survives the app's blur (swiftshader segfaults).
- Install the **x86_64** split, and name the device on every call: if qemu dies, bare adb silently
  falls back to the phone.
- This launcher becomes the emulator's home screen when installed. Set the stock launcher back
  as home before you hand the emulator over.
- Simulate other phones with `wm size` / `wm density` / `font_scale`.
- Another phone's graphics chip, for which drivers it is offered and what the pages say:
  `ad -s SLOT shell setprop debug.tl.gpu Mali-G57`, any GL renderer name (`Mali-G52` is one known to
  freeze), then start the app again. The drivers still run on the real chip, so it says nothing about
  whether they work there. Restarting the device clears the switch; results of a test run under it stay,
  so clear the app's data too. List every `debug.tl` switch with
  `git grep -hoE 'debug\.tl\.[a-z_]+' -- '*/src/main/*.java' | sort -u`; each is explained where it is read.
- Swap checks (stable → drop → stable) need release builds of both; they install over each other
  because every build shares one signing key.
- `SLOT=<slot> scripts/app-driver.sh fresh` puts the debug build on a clean emulator and gets past the
  first run; `smoke` then opens Home, a terminal, the drawer and Settings, and `smoke edit` every
  page of every edit mode card in light, dark and large text (`smoke edit dark` for one), with a
  screenshot of each and a crash check: a quick look before a device round. `both OLD.apk CMD` answers "did I
  change this?": the same pictures on both builds, with what differs. The rest of its commands are in its header.
- `SLOT=hub` drives the developer's Android 15 test device the same way, on a real GPU, so Live glass shows
  there as on a phone. It is no emulator: `ad lease acquire --any` never gives it (lease it by name), and
  `update` installs there but `fresh` is refused.
- When you are done, force-stop the app and release the lease (`app-driver.sh done` does
  both and sets the stock home back), and stop any background monitor or logcat loop.

What the emulator cannot tell you:

- **Frame times.** `gfxinfo` on a software renderer reports every frame as janky, and a desktop GPU is not
  the phone's: measure on pong.
- **Dialogs.** A UI-bounds dump does not see dialog windows; screenshot and tap fresh coordinates.
- **Microphone.** There is none; voice checks need pong.

## When a check needs pong

A check goes on an emulator: `office` or `omen`, which have a real GPU, or a local one. Pong is the
developer's own phone and is often in use, so it is for what an emulator cannot show: how motion
feels, frame times and memory, the microphone, a phone's own graphics driver.

1. Ask the developer for it: the check, why an emulator cannot show it, and how long it takes. They
   decide. When a plan names phone checks, ask before its first step, not at the end.
   `ad -s pong word` prints what they last said about pong as a whole. A `free` there counts for every
   session until they take it back, so a check needs no question; an install or a force-stop still does.
   Record `ad -s pong word free "their words"` only when they give pong in general ("pong is free"), and
   `busy "their words"` as soon as they want it back. A yes to one check covers that check and is not
   recorded; after a `busy`, put `AD_YES=1` before each of its commands.
2. No answer yet, a no, or pong in use: do the check on `office` or `omen`, go on with the work, and
   say in the report what was not seen. That is a statement, not a check kept for later: one still to
   do goes through [Owed checks](#owed-checks).

A step before a cut that names pong ([building](building.md), [releasing](releasing.md)) waits for it.

## Pong rounds

Until the next release ships (the developer set this on 2026-11-18):

- Every build installed on pong is a logging build. The motion log stays on, and the diagnostic
  lines a wave adds go into pong's APK. A diag commit is reverted only on the branch that merges,
  after pong's APK is built from a head that still has it; say which diag commits the APK carries.
- A defect seen on pong is chased on pong's log, not reproduced on the emulator first. The
  emulator sweeps the other setups (Floating, other layouts, keyboard states) for regressions.
- One recorded round is `scripts/pong-round.sh <outdir>`: both Home ⇄ Terminal crossings at every
  frame, the motion log per crossing, a frame scan and strips of the biggest jumps
  (`summary.txt`). It runs only when the developer has said they are off the phone, or pong's
  word is `free` (step 1 above).
- The developer's own use is evidence too: `ssh termux launcherctl motion-log dump` reads it
  with no taps or screenshots, so it may run while they use the phone.
- A keyboard that came up, stayed up or went away by itself is read from the dump's `kb:` lines
  (`KeyboardLog`) before any code: `kb:ime-ask by=` names who asked for Android's keyboard,
  `kb:show` and `kb:hide` carry the reason and the owner, `kb:field-begin`/`-end` a real text
  field taking over. Ask the reporter for the dump right after it happens: the ring holds the
  last 2000 lines.
- Owed tap checks for a build (`project-docs/device-checks.md`) go into the same round, one
  `device-checker` batch right after the recording, not separate rounds.

## Owed checks

Say which items you verified, on what, and which are reasoned from the code.

A check that passed on the emulator is done. It is not a candidate for either list, and it is not
suggested in any other form: no "worth a look on pong", no "confirm on a real phone", layout
included. Only what was not run on the emulator, or what the emulator cannot show (the list
above), can be a candidate.

Only the developer adds to either list. An agent never writes an item on its own, and never keeps
one somewhere else instead (memory, a handoff, a plan, a report).

Most changes owe nothing worth listing: what breaks shows up in the developer's daily use and
becomes a bug. Propose a check only when it is high value and high importance: a failure would
be serious (a crash or a black Home, lost data or settings, a broken update or migration, the
keyboard or an input path) and would not show up in ordinary use. Then:

1. Propose it in chat, one line per check: what to look at, why it matters, which list it would
   go on (agent or developer). Rarely more than two.
2. Write only the checks the developer says yes to, in the change's own commit or a docs commit
   right after it. Without a yes, the check is recorded nowhere.

A subagent cannot ask: it puts its proposals in its report, and the session that spawned it asks.
Approved items go on:

- `project-docs/device-checks.md`, for an item an agent can drive over adb;
- `project-docs/developer-checks.md`, for one that needs the developer's hand (feel, a thumb
  mid-gesture that adb cannot reproduce, a lock screen, taste).

A doubt no check can settle now (a setup nobody here runs) goes, on the same yes, to
`project-docs/possible-bugs.md`; read it when a report comes in.

Frame timing and Perfetto traces of scripted gestures are agent work: `scripts/perf-frametime.sh`
and the `device-checker` play the swipes with `adb shell input`, and a Perfetto trace is recorded
over adb while they run (the launcher's `Wall.*` and `LiveBackdrop.*` sections name the steps).
On pong such a run drives their phone: ask first, unless its word is `free` ("When a check needs pong").

A pong round for Home ⇄ Terminal motion is `scripts/pong-round.sh <outdir> [--start home1|home2]`.
It leases pong, refuses unless the launcher is in front, records both crossings at every real
frame, dumps and clears the motion log per crossing, and writes `summary.txt`: the build, the
landings, the guard and INVARIANT counters, and the jumps in band brightness that stand alone
(the swipe's own motion is a run of jumps), with a strip of frames around each. Look at the strips
before calling a round clean. `RESCAN=1` re-scans a filled outdir without the device.

Delete an item once it has been seen. Batched functional checks run through the host's
`device-checker` agent where there is one; it gets the user-facing summary and the items, never
the diff.

## Picture reports

Tests whose only job is to write pictures for a person to look at are skipped in an ordinary run
(`ReportRenders.assumeRequested()`). Run them with `-Preports.renders`, for example
`gradle-slot :app:testDebugUnitTest --tests 'com.termux.app.surfaces.*' -Preports.renders`.
They write PNGs under `app/build/reports/editor-rows` (card sheets), `editor-row-kinds` and
`tile-grid`. A new picture-only test calls `ReportRenders.assumeRequested()` first;
a test that also asserts something stays ungated.
