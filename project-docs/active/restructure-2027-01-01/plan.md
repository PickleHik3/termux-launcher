# Restructure: modules the compiler enforces, an activity that only wires, two editions on one branch

Status: accepted 2027-01-01, on `v2-redesign` at 9af1d554ef. Nothing is started.

Agents who work on this start with [`PROTOCOL.md`](PROTOCOL.md). Progress is in
[`STATUS.md`](STATUS.md), decisions and changes to this plan in [`DECISIONS.md`](DECISIONS.md), and
`./status.sh` prints what the tree itself says.

**With #564.** That ticket gives each main fact one owner (its parts 1 to 9) and stays the record for
that. Its part 10, "Keep it that way", is carried out here. Where the two differ, this plan stands.

**Where and when.** All of it happens on the branch `restructure`, cut from `v2-redesign` at 9af1d554ef
(`PROTOCOL.md`, "The base branch"). v2.0 ships from `v2-redesign` meanwhile and is not touched by this
work, so no phase waits for it. `restructure` reaches `v2-redesign` in one merge after `v2.0.0` is tagged.

## Why

- `:app` holds 2,929 main Java files; 27 of its 46 top-level packages import each other in one cycle.
- `TermuxActivity.java` is 29,071 lines, holds about 50 nested `*Host` adapters, and is in 4,232 of
  19,601 commits. 175 test files name it.
- The Trmx edition is a branch 306 commits from this one. Its real difference is 59 files
  (about 2,000 lines): the application id, ABI rules, the `repath` tool and the "Made for Termux" notice.
- Unit tests are picked by grepping class names (`scripts/touched-tests.sh`), because one module
  gives Gradle nothing to pick by.

## How the numbers were made

`boundaries.py` beside this file scans the sources of every module (when the plan was written only
`app/src/main/java`) for imports and inline fully qualified names, maps each file to a target module,
and counts references that break the layering. It reads text: a name in a comment counts, a wildcard import is refused, tests are not
scanned. Nothing was built or run. Treat the counts as sizes of work, not as exact lists.

With the module map below, 1,733 of 4,677 cross-module references are out of bounds.

## Target

```
shell      app/ (manifest, flavors) and shell/ (the activity, one Host class per feature)
surface    editmode, setup, settings-ui (frame only), launcherctl, help
feature    dock, desktop, terminal, keyboard, voice, home, drawer, widgets, wallpaper,
           assistant, linux
service    ai, apps, install, privileged          ui    look, glass
core       platform, model, notice, settings
vendor     terminal-emulator, terminal-view, termux-shared, termux-am-library,
           inapp-keyboard, x11-server, wayland-host, phonon-host, repath
```

A module sees the layers under it and nothing beside it. Two exceptions are written into the map:
`ui:glass` sees `ui:look`, and a `surface` module sees a feature only through that feature's `api`
package. Only `shell` sees everything.

## Rules for every step

1. A move and an edit are separate commits. A move commit changes `package`/`import` lines and paths only.
2. Java package names stay as they are unless a class changes owner. Modules are source roots.
3. Stored and public names never change: preference keys and their values, intent extras, backup
   files, `launcherctl` routes, `terl_*` keys, and the class names in the manifest. `TermuxActivity`,
   `TermuxService` and `RunCommandService` keep their full names; other apps and saved shortcuts use them.
4. Tests are not rewritten in the commit that moves the code they cover.
5. One writer at a time in `TermuxActivity.java`. A host extraction is one small branch, merged before
   the next starts, with `v2-redesign` merged into `restructure` just before it.
6. A branch's edits, move commits not counted, stay under 250 changed lines. In #564's review
   figures, branches over 500 lines were sent back at least half the time.
7. No count goes up: out-of-bounds references, and #564's structure counts (update methods and
   their calls, remembered states, questions back to the host, areas that use each other both ways).
   Moving a host must not add a question to it.
8. Nothing is split only because it is long. A file is split when a module boundary runs through it.
9. Anything a user would see, feel or find in Settings is asked first.
10. Must not come back: startup work that was removed (f16616f5a6 runtime files once per process,
    c24f2c6ac1 no X11 display opened for the greeting), the whole window repainted when one part
    of the Dock moves (59eabea12f: a moving part sits in a box that clips), and a slower suite. The
    full suite was 23% of build time in late December; per-module test tasks must lower that.

## Phase 0: guards and baselines (no code moves)

| # | Step | Done when |
|---|---|---|
| 0.0 | **Pictures compared by a machine.** One command runs a fixed tour (Home, a terminal, the drawer, Settings, every page of edit mode; in light, dark, large text and turned) on a base build and on this checkout's, with no agent turn in between, and prints which pictures differ, each as a pair side by side. Start from `scripts/app-driver.sh both OLD.apk` with `smoke` and `smoke edit`. First measure its noise: the same build on both sides, three times. Then remove what makes equal builds differ (the clock, the cursor, live blur, the wallpaper, animations), by fixing the state before a shot or by masking a named region, never by a looser comparison of the whole picture. The base build's pictures are kept per commit so they are made once. | Details under the table. |
| 0.1 | Make `boundaries.py` a committed check: it scans every module's source root, not only `app/`, and fails when a count in a committed counts file goes up. Add it to `scripts/contract-tests.sh`. | A new out-of-bounds reference fails the gate; lowering a count needs the file lowered in the same branch. |
| 0.2 | Commit the script behind #564's structure counts and hold them the same way. `TermuxActivityOnlyShrinksTest` (limit 29,250 lines) stays beside them. | The four counts of rule 7 are in the gate. |
| 0.3 | A check for rule 1: given a commit marked as a move, it fails unless only paths, `package` and `import` lines changed. | It passes on a real rename and fails on a rename with one edited line. |
| 0.4 | Renumber the duplicate ADRs (0011, 0088) and correct the 23 that name classes that no longer exist. | #564 part 10's last box can be ticked. |

Step 0.5 (`scripts/` grouped) was moved to the end, under phase 7.

**Step 0.0, done when** (written before the work, and judged by the reviewer, not the worker):

- The same build on both sides gives no differing picture in three runs one after the other.
- A change made on purpose on one screen (a padding raised by 4 dp, a label reworded) is reported on
  the pictures of that screen in every state, and on no other.
- The run's wall time and the count of pictures are written into the evidence line, with what was
  masked and why. Nothing the tour shows is masked only because it was hard to make still.
- `PROTOCOL.md`'s table names the command in the row for edits, in place of the emulator run by hand.
- A proposed wording for step 1 of the `pre-merge-review` skill is left in `notes/skill-step-1.md` for
  the developer: the comparison first, and looking only at pairs that differ. The skill itself lives
  outside this repository and is not edited by the agent.

It needs a leased emulator, which this step allows. It does not need the test phone or pong. What it
does not cover stays as it is: faults that depend on the order of steps (#564's random-order tests),
and motion, which is filmed and looked at only when a change is about motion.

The root `AGENTS.md` (written 1 January, about 50 lines) is the only file of instructions for
agents. It is kept that short: a rule that a test or the compiler can hold goes there instead, and
there are no per-module instruction files.

The baseline is #564's: dac047d874, with its builds, pictures, 22,227 unit tests, cold start and
frame times on the test phone. Phase 1 opens by taking it again on the commit it starts from (step
1.0), by the same method, because v2.0 lands in between.

## Phase 1: two editions, one branch

First, because every later move would otherwise be merged into `trmx-edition` as a rename conflict.

| # | Step | Done when |
|---|---|---|
| 1.0 | Take #564's baseline again on the starting commit: structure counts, unit tests, pictures, cold start (30 starts, builds taking turns) and frame times (3 rounds of 20) on the test phone. Done by someone who does none of the restructuring. | The numbers are in `baseline.md` in this folder, each labelled with its device. |
| 1.1 | Merge `trmx-edition` into `restructure`, keeping `com.termux` as the identity, so the edition's files are in the tree for 1.2 to 1.5 to sort. From then on a change on `trmx-edition` is carried over by hand. | The merge, held against the same merge with `trmx-edition` winning every line, differs only in identity and in what `v2-redesign` rewrote since; and every hook `trmx-edition` added to shared code is followed to its caller (`DECISIONS.md`, 2 January). |
| 1.2 | Add the flavor dimension `edition` with `termux` (`com.termux`) and `trmx` (`io.trmx.tl`): application id, manifest placeholders, ABI splits (trmx builds x86_64 and arm64 only, no universal APK). | `assembleTermuxDebug` and `assembleTrmxDebug` both build here. |
| 1.3 | Move Trmx-only files to `app/src/trmx/`: `assets/repath/`, `RepathTool`, `MadeForTermuxNotice`, `strings_made_for_termux.xml`, the icon, `shortcuts.xml`, the store and motd differences. Code both editions call gets a no-op twin in `src/termux/`. | No `if (edition)` was added to shared code for these. |
| 1.3b | The Made for Termux notice comes in a separate terminal's window too. | A command that fails on a `com.termux` path there shows the notice, by a test that was red before; and on a device once the Trmx edition runs (1.8). |
| 1.4 | `TermuxConstants.TERMUX_PACKAGE_NAME` (134 uses) comes from a per-flavor generated constant in `termux-shared`, still a compile-time constant. Audit the 50 literal `"com.termux"` strings in main code. | The trmx APK has no `com.termux` path except where it runs Termux's own packages. |
| 1.5 | The four `terminal-emulator` files that differ are hooks, not identity: take them on trunk for both. | The emulator module has no flavor. |
| 1.6 | `AppEdition` reads `BuildConfig`; the `NIX` and `VAJ` values, their 11 main and 14 test files' branches, the Nix and VAJ guides, and their CI and script paths are deleted. Nothing is kept for taking over from a retired edition. | `grep -ri 'nix\|vaj'` finds only history and release notes. |
| 1.7 | CI builds both flavors from one commit. The full suite runs on `termux`; `trmx` runs only tests tagged for it. `cut-prerelease.sh`, `sign-apk.sh` and `merge-gated.sh` lose their per-edition branch steps. | One tag produces both editions' APKs. |
| 1.8 | Compare each flavor's APK with the last branch-built one: manifest, resource names, dex class list, native libs. Install each over its last pre-release on a device and check data survives. | Differences are listed and explained; the upgrade keeps sessions, settings and layout. |

**Found in 1.1 and 1.2, for the steps after them:**

- A module that differs between the editions applies `gradle/editions.gradle`, which names the two and their ids. Its tests are
  then `testTermuxDebugUnitTest`; `touched-tests.sh` and `suite-summary.py` see that by themselves.
- The page `Termux_Guides.md` and its line in `SPECIAL_PAGES` stay shared: `GuideIndexCoverageTest` wants every page in the index.
- 1.7: the Trmx edition's welcome links to that page on the branch `trmx-edition` (`EditionMotd` in `src/trmx/`), which
  is to go.
- 1.7: the workflows, `cut-prerelease.sh` and its test still name `app/build/outputs/apk/<type>/`, which is
  `apk/<edition>/<type>/` now. The APKs' file names do not say the edition, and the glossary's "Edition" still has a branch for each.
- 1.7: the lint reports of `app`, `termux-shared`, `x11-server` and `loader` are `lint-results-termuxDebug.txt` now; `unit_tests.yml`,
  `cut-prerelease.sh` and its test look for `lint-results-debug.txt`, and would call a lint error "lint did not run".
- 1.7: `gradle-slot` and `apk-store`, which are not in this repository, know only the old task and folder;
  `scripts/keep-apk.sh` stands in and goes when they know both.

## Phase 2: sink the hubs

A few small classes that import nothing of the app's are named from everywhere. The 1,733 already
assumes 2.1 and 2.2 are done; 2.3 and 2.4 take a further 181 off it.

| # | Move | To | Refs it clears |
|---|---|---|---|
| 2.1 | `ReducedMotion`, `AnimationSpeed`, `AtOnce`, `Spring`, `AppEdition` | `core:platform` | 93 |
| 2.2 | `AppNotice`, `AppNoticeItem`, `NotificationTap` and the rest of `notice/` | `core:notice` | 104 |
| 2.3 | `PaneKind`, `UseAs`, `WindowStateMark`, `X11Apps`, and the dock's model (`DockLayout`, `DockItem`, `DockRow`, `DockAct`, `DockBlock`, `DockButton`, `DockLayoutKind`) | `core:model` | 148 |
| 2.4 | `LauncherToolRegistry` becomes a registry in `core` that features add tools to | `core:model` | 33 |
| 2.5 | The questions that 3 or more host interfaces ask under the same name (30 in #564's baseline) become a few shared interfaces: context, preferences, reduced motion, glass, ink | `core:platform`, `ui:look` | #564 part 10's second box |
| 2.6 | `core:platform`, `core:model`, `core:notice` become Gradle modules (16 references to cut between them and the layers above) | | They compile alone. |

**Found in 2.3a, for the rest of 2.3:** what each class names of the layers above, to be cut before it moves.

- 2.3d: seventeen classes go together, since they name each other: the seven of the table, `FrequentShow`, `PinnedLook`, `MediaLook`,
  `DockCells`, `DockTrim`, `DockGroup` and `DockDivider` beside them, and `ControlBarTool`, `ControlBarToolOrder` and `ReadingKind` of
  `app/controlbar`. None imports Android. What ties them to another part is `AzFold.MIN_CELLS`, a number that `DockBlock` asks for, and
  the app's own `R`, which `DockBlock` names in 16 lines and a module of its own would not have. `DockLayouts` stays: it asks for the
  layouts as shipped. 677 lines name one of the seventeen or `DockLayouts` in full, which has to end before the move (rule 1).

**Found before 2.4:** the registry names nothing of the app's but the app's own `R`, in 199 places, and links to
`TerminalActionDispatcher` in comments.

- 2.4a: the move alone clears its 33 references.
- 2.4b: the order of registration is the order of the command palette, of the list of keys in Settings and of what
  `launcherctl` prints, so a test holds the whole order before anything is taken out. 23 test classes ask the registry, and nearly
  all run without `TermuxApplication`, so a feature that is not there must not leave them an empty list unseen.
- 2.6: the tools that are still in the registry then need their texts (`tool_*` in six languages) in `core:model`'s own resources. Every other
  feature brings its tools along when it becomes a module, in phases 4 and 5.

## Phase 3: settings

`app/settings` reaches up into 11 modules (73 references) because it knows every feature's store.

| # | Step | Done when |
|---|---|---|
| 3.1 | Each feature declares its settings and registers them (the glossary's Setting declaration and Settings registry); `core:settings` knows no feature. | 73 goes to 0 (86 since `app/state` came on 2 January). |
| 3.2 | Split `TermuxAppSharedPreferences` (4,918 lines) and the 433 keys of `TermuxPreferenceConstants` by owner. Key strings do not change. | A backup made before the split restores to the same preferences after it, checked by a test with a stored backup. |
| 3.3 | The 141 files that open SharedPreferences themselves go through their feature's store. | The boundary check refuses `getSharedPreferences` outside a store. |

## Phase 4: services and ui

In this order; each row ends with the package as a Gradle module. The figure is what is left out of bounds today.

| # | Module | From | To cut |
|---|---|---|---|
| 4.1 | `service:install` | `install`, `store` | 2 |
| 4.2 | `service:privileged` | `privileged` | 2 |
| 4.3 | `service:ai` | `ai` without `Layered*` (that is wallpaper code) | 10: voice polish rules, the drawer's category prompt, two settings doors |
| 4.4 | `ui:look` | `look`, `theme`, `fonts`, `colours`, `material` | 15: `WallPages`, the terminal font loader |
| 4.5 | `service:apps` | `launcher/data`, `icon`, `notifications` | 68: the drawer's categories (28) and TAI's sort plan (13) move in or behind an interface |
| 4.6 | `ui:glass` | `chrome`, `glass` without `chrome/wallpaper` and `chrome/scene` | 92: pane styles from `terminal` (28), `WallCanvas` and framing from `wall` (21), scene frames (16) |

## Phase 5: the activity becomes wiring

Runs beside phases 4 and 6, one nested class at a time; `STATUS.md` has a box for each of the 56.
The measure is rule 7's counts, not the file's length.

| # | Step | Done when |
|---|---|---|
| 5.1 | Each nested `*Host` becomes a top-level class in `shell/`. Where #564 has an open box for the fact a host relays (where the user is, the keyboard's state, the focused pane), the host moves after that box is ticked, or moves with its fields untouched. Copies of a fact are not carried to a new home. Two hosts raise `state` by one without remembering anything new, for `structure.py` reads a nested class's lines only once they stand further left: `DepthEffectsHost` (`int bottom = windowTop + mLastStatusBarInsetTop;`: swap the two terms) and `GeometryHost` (the second line of `mHeldPanes`: put the name on a line of its own; on one line the field is counted at once). Do that first, in an edit commit. A package of its own for the hosts would add the pair `app app/shell`; `com.termux.app` adds none. | Its box in `STATUS.md`; no count of rule 7 went up. |
| 5.2 | What several hosts share (the pane controller, the wall, the keyboard owner) becomes a small `ShellScope` object they are built with, not the activity. | No host holds a `TermuxActivity`. |
| 5.3 | The 47 files outside the activity that name it get the interface they need instead. | Only `shell/` and the manifest name it. |
| 5.4 | Lifecycle, intents and result launchers stay. | The 14 `TermuxActivity*Test` classes pass unchanged, and the activity has no field that another class's state could own. |

## Phase 6: features, then surfaces

Cheapest first. A feature's own settings pages, strings, layouts and tests move with it.

| # | Module | To cut | Mostly |
|---|---|---|---|
| 6.1 | `voice` | 7 | key handler, field editor |
| 6.2 | `keyboard` | 20 | clipboard, paste |
| 6.3 | `linux` (x11, wayland, sound) | 46 | key handling (30), pane styles |
| 6.4 | `wallpaper` | 63 | `WallCanvas`, `BehindBox`, `WallFraming`, `EditSurfaceLook` |
| 6.5 | `home` | 66 | widgets (27), folder policy |
| 6.6 | `drawer` | 66 | `AppShelf` (14), page policy |
| 6.7 | `desktop` | 84 | pane surface and content frames from `terminal` (40) |
| 6.8 | `terminal` | 116 | keyboard (29), desktop (27), `TermuxService` (8) |
| 6.9 | `assistant` | 109 | `DockAssistant` (12), terminal floats and restore (34) |
| 6.10 | `widgets` | 132 | home (64), weather and clock renderers |
| 6.11 | `dock` | 186 | desktop (65), home and widgets (73) |
| 6.12 | surfaces: `help` 10, `launcherctl` 36, `setup` 114, `editmode` 193, `settings-ui` 207 | | Each feature gets an `api` package; settings pages move into their feature and leave the frame. |

After phase 2 these figures will be lower; rerun the script before briefing each row.

## Phase 7: tests, resources, docs

| # | Step | Done when |
|---|---|---|
| 7.1 | `touched-tests.sh` picks by Gradle module; the class-name grep is kept only inside `shell`. A changed class still runs its own test and the random-order tests (`*MixTest`). | A change in `feature:dock` runs dock's tests and its dependants', nothing else. |
| 7.2 | Tests that need no Android leave Robolectric (1,145 classes use it today). | Full-suite time is under the baseline of 1.0. |
| 7.3 | The source-rule tests (`*SourceRulesTest`, `*SourceTest`, `UnusedCodeTest` and its 1,927-line list) learn the module roots. One is deleted only when the compiler now refuses what it guarded. | None reads `app/src/main/java` by a fixed path; each deleted one names the module boundary that replaced it. |
| 7.4 | `strings.xml` (3,413 lines, 25 locales) is split by module; `check-translations.py` walks all of them. | No string lives in `app/` that one feature alone uses. |
| 7.5 | The 38 docs and scripts that cite class paths are fixed; glossary files and ADRs are listed by module in `GLOSSARY-MAP.md`; `project-docs/` folds into `docs/`. | Every path a doc names resolves. |
| 7.6 | Repeat 1.0 on the last commit and compare, by someone who did none of the restructuring. | Cold start and frame times on the test phone are not worse; build and suite times are reported beside the baseline. |
| 0.5 | The last step, just before `restructure` goes into `v2-redesign`: group `scripts/` into `gate/ release/ perf/ device/ voice/ codegen/`, with a forwarding stub at each old path for one release. | Every path CI, the docs and the skills name still resolves. |

**Step 0.5** was planned for phase 0. Git follows a moved file only when its old path is gone, and a stub, a small script or a
symlink, stops that: each edit `v2-redesign` makes to a script would be a conflict (160 commits there touched `scripts/` in the
two weeks before 2 January). For whoever does it:

- Scripts find the root by `dirname "$0"/..`, or `parent.parent` in Python: one level more in a group. Full list:
  `git grep -nE 'dirname|BASH_SOURCE|__file__|import\.meta|parents\[' scripts`.
- `voice-eval/common.py` imports its parent folder's modules: moved together into `voice/` it needs no change.
- `merge-check.sh` runs `scripts/contract-tests.sh` of an older commit too, so the old path has to stay valid there.
- Outside this repository only `~/.config/ad/hub.md` names a script here (`scripts/app-driver.sh`).

## Decided

See [`DECISIONS.md`](DECISIONS.md). In short: Nix and VAJ code is deleted and their branches left
alone; `v2-redesign` is the branch both editions ship from; device work is on the test phone; other
work goes on beside this, which is why rules 5 and 6 exist.
