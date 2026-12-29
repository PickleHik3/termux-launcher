# Termux Launcher

A fork of Termux that is also an Android **home launcher**: the terminal is the home screen, with
the app drawer, dock, widgets, status chrome and an embedded keyboard drawn around a live session.
The developer is the maintainer and uses it daily; **pong** is their phone. Project words (places,
surfaces, gestures, editions): [`GLOSSARY-MAP.md`](GLOSSARY-MAP.md) lists every term and the one
glossary file to read for it.

## Things that matter here

- **It is the home screen.** A crash leaves the phone without one. Keep null-tolerance at input
  boundaries, and never hold window drawing without a fail-safe (`RelaunchReveal` has three).
  `am force-stop` is not a clean restart: the system relaunches at once and reads shared prefs, so
  edit prefs before the force-stop.
- **Memory.** The process never dies, so every retained byte is paid for forever. Anything holding
  pixels sits behind a bounded store (`KittyImageStore.FrameBudget`, `LauncherIconStore`); count the
  pixels a drawable holds, not its declared size. See
  [`docs/agents/performance.md`](docs/agents/performance.md) for per-frame, at-rest and start-up work.
- **Feel.** No continuously repainting animations and no layout work per frame; the one exception is
  Now playing's scrolling title and sound bars (`MediaTitleItem`, ADR 0051). "Janky" from the
  developer means it looks wrong, not that it dropped frames.
- **Finish.** A change that shows on screen is done when it looks like part of a current first-party
  app: aligned, evenly spaced, at home beside its neighbours. Working but tacked on is unfinished.
  Follow [UI finish](docs/agents/ui-finish.md) for each one, from before building to the pictures.
- **Editions.** `main`, `nix-edition`, `io-vaj-package` and `trmx-edition` each have their own package
  and prefix: name the package through `context.getPackageName()` or `TermuxConstants`, never `com.termux`.

## Hazards

1. `gh` resolves to upstream `termux/termux-app`: pass `--repo PickleHik3/termux-launcher`.
2. The developer edits this tree while you work. A compile error in a file you did not touch is
   probably theirs: retry, don't fix or revert it.
3. Never commit a `*.zip` (bootstrap zips are gitignored; one cost a history rewrite).
4. Ask before installing on, force-stopping or sending input to pong, saying why an emulator won't do
   ([testing](docs/agents/testing.md), "When a check needs pong"; for a check, `ad -s pong word` shows
   whether they have given it until they take it back), and pass `-s <serial>` to every adb
   command (bare `adb` often reaches the phone).
5. Merging `dev` into an edition branch: read [releasing.md](docs/agents/releasing.md) first.

## Building and testing

- Build with `gradle-slot <tasks>` in place of `./gradlew` (it queues builds across sessions).
  Never `./gradlew --stop`: it kills every session's daemon.
- To see a change in the running app: `scripts/app-driver.sh` on a leased emulator (install, first
  run, commands in the terminal, the main screens, screenshots).
- Fast loop `gradle-slot :app:assembleDebug`; a phone build is `:app:assembleStaging` (a diagnostic
  round on pong may be debug; before a cut pong runs the base as staging, and
  `scripts/cut-prerelease.sh` checks it: [building](docs/agents/building.md)).
- To compare with an older version, install its APK, don't build it: `apk-store get v2-redesign^1` prints the
  path ([building](docs/agents/building.md), "An older version").
- A fix that missed is followed by a look, not by another fix from reading: `dumpsys activity <pkg>`
  names the views and which are hidden (a hidden parent hides them too); `launcherctl motion-log dump`
  gives the glass route and the keyboard's owner, once Settings › System › Diagnostics › Motion log is
  on; a perfetto trace shows what runs on the bad frames ([performance](docs/agents/performance.md));
  `apk-store` gives an older build to measure beside this one. At the third fix to one state, list all
  that writes and reads it and give it one owner.
- Tests: `gradle-slot :app:testDebugUnitTest --tests '<classes you touched>'`
  (`scripts/touched-tests.sh v2-redesign` prints the filters); `scripts/suite-summary.py` lists what
  failed. Before the first review, run `scripts/contract-tests.sh`; after a review's fixes only the touched
  tests, since the merge runs the contract tests again (`--regenerate` whenever a settings declaration
  changes). The full suite runs in CI after the merge, not on a branch ([building](docs/agents/building.md)).
- A test earns its place by going red on a regression no other test catches. A bug fix gets one,
  at the seam where the bug lived, red before the fix (that is also the failing test
  diagnosing-bugs asks for). One layer per behaviour: a page-level test makes the rule-level
  restatement redundant. Assert what the user or the next layer sees; wiring (a repaint, a
  listener, a refresh call), constants and source text are left to the compiler and the device
  check. A bug only motion or a device shows is proven by the log or the recording instead.
- An existing test that reads source text stays when no other test covers what it checks, even if it
  has never gone red. Drop one only when another test covers it, or it only watches for a deleted name.
- Open only the doc the task needs, and within it the section you need:
  - [building](docs/agents/building.md): build variants, installs, pong's install tiers;
  - [testing](docs/agents/testing.md): test scopes, device checks, owed checks;
  - [device map](docs/agents/device-map.md): reaching each screen, running commands inside the
    app, device quirks;
  - [Linux apps](docs/agents/linux-apps.md): the display, sound, proot-distro;
  - [tlstore](docs/agents/tlstore.md); [privileged lane](docs/agents/privileged-lane.md) (before
    touching `privileged/`); [issues](docs/agents/issue-tracker.md);
    [domain and ADRs](docs/agents/domain.md).

## Code

Follow `.editorconfig` and the surrounding code.

- New activity-facing behaviour goes through a Host interface or module (`TerminalHost`,
  `ChromeRenderer`, `DockLayoutPolicy`), not into `TermuxActivity`.
- Keep geometry and policy pure and tested (`DockLayoutPolicy`, `PaneShape`); views apply the
  answer. A number two phases share (keyboard reveal, dock lift) comes from one policy both read.
- No magic padding, negative margins or per-size special cases. Never request a layout from inside
  measure, layout or draw.
- Docked and Floating dock styles resolve geometry differently on purpose: don't unify them.
- Every path that shows the system IME calls `TermuxActivity.onSystemImeRequested()` first.
- `inapp-keyboard/` is vendored Unexpected Keyboard: record local changes in
  `inapp-keyboard/UPSTREAM.md`.

Changes often work on the tested path only. Try: both dock styles, keyboard up and down, one pane and
many, two of the same item, inherited and own surface values, light/dark/Material You, font scale,
the phone turned either way and back, gesture and three-button navigation, cancel and Undo, a second
visit, editions.

## User-facing text

A short title and one sentence saying what the user gets. No mechanism, protocol names or design
history: "Arrange panes automatically as you open and move them", not "tiles like Hyprland".

A place named in text ("Settings › Workspace") goes stale when that page moves or is renamed: fix every
mention in the same change. After a changed text `scripts/contract-tests.sh` lists the places that still say
the old words and the translations that stayed. It misses short names that stand unmarked: search for those.

The app is fully translated into Portuguese, French, Russian, Spanish and German. A commit that adds
or changes a user-facing string does the same in `values-pt`, `values-fr`, `values-ru`, `values-es`
and `values-de` (the file of the same name), and text goes in resources, counts as `plurals`.
Word choices are in [docs/agents/translations.md](docs/agents/translations.md).

## Already decided

Raise these if you think they are wrong; don't silently undo them.

- No negative or concave corner radius. A stored `-1` radius means "follow the style", resolved only
  in `resolveAutoCornerRadiusDp`.
- Z order is the window layer (`WindowLayer`, joined through `WindowLayers`); no `bringToFront`.
- The launcher shell, edit mode included, stays left to right in every language; only the sheet plane
  follows the locale (`activity_termux.xml`).
- Shipped defaults are pinned for existing installs (`adoptShippedSurfaceDefaults()`). Only raising
  `AppearanceReset.NUMBER` resets carried-over appearance, and only on the developer's say.
- `SettingsLayoutUtils.applyItemLayout` overwrites every preference's layout; a preference with its
  own layout goes on the exemption list.
- `targetSdkVersion` stays 28 everywhere, companions included (sdk 29+ denies exec in `$PREFIX`).
- No exec fallback through the system linker.

## Branches, commits and PRs

| The work | Branch from and merge into |
|---|---|
| A feature or behaviour change, or a fix for the pre-release channel | `v2-redesign` |
| A fix for the current stable | `dev` |

- Start every piece of work by creating a new branch in a worktree of its own, before the first edit:
  `git worktree add -b <type>/<name> ../wt-<name> <base>`, with the base from the table. Edit, build and
  commit there. The main checkout stays on `v2-redesign`, shared with the developer and other sessions.
  Never touch the local `pre` branch (the developer's testing branch).
- Merge into `v2-redesign` with `scripts/merge-gated.sh <branch>` after a review (a hook enforces it).
  Run it in the background: it waits for the merge before it. It merges and checks in its own
  worktree, `../wt-merge-check` (never work there), and the main checkout moves only to a merge that
  passed. Never merge there by hand. A push also carries earlier merges still waiting there;
  `--no-push` is only for a merge the developer asked to hold.
- Don't wait for the developer's go-ahead to merge a branch whose review left nothing to fix, above
  all when it also passed its check on an emulator. Merge it (the script pushes too) and say so
  afterwards, with the minor findings left as they are in one line each. Ask first only when a P0 or P1
  finding or a failed check is still open.
- Nor for the next step of the same work: fix a bug you met on the way that someone meets in normal use,
  and the same mistake beside it, before calling the work done (one outside this work gets its own
  branch); trace the oddity, draw the picture, remove code nothing reaches; then report it. Ask first
  about what the user would see or lose (a look, behaviour, default, setting, gesture), pong (hazard 4),
  a release or a post, and deleting what git doesn't hold; meanwhile do what the answer can't change.
- Conventional-commit subjects, one concern per commit. A commit that changes what users of a
  released build see ends with a `Notes:` trailer (its release-notes line). One that makes an
  unreleased commit's line untrue ends with `Notes-drop: <that commit>`.
- Open a PR or cut a release only when the developer asks. Releases: [releasing.md](docs/agents/releasing.md).
