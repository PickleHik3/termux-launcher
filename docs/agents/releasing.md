# Releasing

Editions, versions, tags, the stable cut, the pre-release channel and the release notes. AGENTS.md
("Branches, commits and PRs") has the table of which branch each kind of work starts on.

## Editions and their branches

**Every release ships all four editions**, each with its own tag, notes and APK run. Do not ask
which editions to release; releasing one is the thing that needs a reason. Each edition's branch
receives `dev` by merging:

- `main`: Termux edition (`com.termux`). Tag `vX.Y.Z`.
- `nix-edition`: Nix edition (`com.termux.launcher.nix`). Tag `nix-vX.Y.Z`, published with
  `--latest=false` (not `--prerelease`: CI refuses a stable tag that carries it). Backed by the
  PickleHik3/nix-on-droid fork, branch `launcher-nix`; bootstrap zips live on the `nix-bootstrap`
  tag.
- `io-vaj-package`: VAJ edition (`io.vaj.tl`). Tag `vaj-vX.Y.Z`. The demo edition and the least
  recommended to install: its packages come from the developer's own apt repository
  (`repo.pathayam.xyz`), updated sometimes, no promises. Do not describe it as maintained or
  production-ready.
- `trmx-edition`: Trmx edition (`io.trmx.tl`). Tag `trmx-vX.Y.Z`, first shipped in the 2.0
  pre-releases, so it takes `v2-redesign` where the others take `dev` until 2.0 is out. It runs
  Termux's own packages: `repath/` rewrites their paths on the phone, which needs an application id
  exactly as long as `com.termux`. The Termux base a fresh install takes is the pinned one of the
  Termux edition (`BootstrapPackage`), so it needs no pin of its own. 64-bit only (`arm64-v8a` and
  `x86_64`, no universal APK). What `repath/build.sh` builds is committed; run it after a change to
  its sources or to the id, and commit its output.

**Companion apps** (PickleHik3/termux-api, termux-styling, termux-boot) are forks with one branch per
edition (`master` / `nix-pkg` / `io-vaj-package`, tags `vX.Y.Z` / `nix-vX.Y.Z` / `vX.Y.Z-vaj`),
released on their own cadence and not part of a launcher cut (Nix ones via
`github_release_build.yml` with `nix-v*` tags). Each is signed with the shared
`testkey_untrusted.jks`, the same key as the launcher's published APKs; that is what lets it join the
edition's `sharedUserId`. Both publish the release build type. `targetSdk` stays 28 (AGENTS.md). In
termux-boot the edition is three values at the top of `app/build.gradle`.

**The next pre-release drop also releases the Trmx edition's three add-ons, for the first time** (built
2026-12-27, branch `trmx-edition` in each repository): their API needs a Trmx app newer than 2.0.0-pre.14,
so they follow the drop's own releases, the same day: the card on the Nix and VAJ editions opens
`docs/en/Moving_To_Trmx.md`, which links to them. For termux-api `trmx-v0.53.2`, termux-styling `trmx-v0.32.3` and
termux-boot `trmx-v0.8.2`: push the tag on that branch first (without it GitHub would tag `master`, another
edition's code), then
`gh workflow run github_release_build.yml --repo PickleHik3/<repo> --ref trmx-edition -f release_tag=<tag>`;
`-f dry_run=true` builds and checks without publishing. Then fill in the README ("none yet" in the editions
table, "there are none for `io.trmx.tl` yet") and `docs/en/Get_Started.md` ("the Trmx edition has none yet"),
and shorten this paragraph to the branch and the tag form.

## Versioning and tags

One plain `X.Y.Z` `versionName` for every edition: no `-nix` / `-vaj` / `-trmx` suffix, no
`+hotfixN`. The edition comes from the package name and is shown on the About screen's `Edition`
line. `versionCode` stays **1020**; never change it.

- **Tags** carry the edition as a prefix: `vX.Y.Z`, `nix-vX.Y.Z`, `vaj-vX.Y.Z`, `trmx-vX.Y.Z`.
  `attach_debug_apks_to_release.yml` strips the prefix and `v` and aborts unless the rest equals
  `versionName`.
- A stable with any promoted feature bumps the minor (`1.1.0`); one with only fixes bumps the patch
  (`1.0.6`) and its notes have no `## New`.
- **Nightlies** (`debug_build.yml`) build as `X.Y.Z+dev.<shortsha>`. A manual run can build the
  release type for speed comparisons (`X.Y.Z+rel.<shortsha>`):
  `gh workflow run debug_build.yml --ref <branch> -f build_type=release`. Pushes to `dev` prune
  artifacts to the newest two runs per live branch (`prune_artifacts.yml`).
- **APK names**: `termux-app_v<versionName>_<edition>_<abi>.apk`, edition one of `termux`, `nix`, `vaj`,
  `trmx`, e.g. `termux-app_v2.0.0_termux_arm64-v8a.apk` (Obtainium links pick by `_<edition>_`; up to
  2.0.0-pre.13 `apt-android-7` stood before the ABI). Local builds are `termux-app_apt-android-7-debug_<abi>.apk`.
- Legacy tags (`v0.2.x-nix`, `v0.2.x-vaj`, `v0.2.37+hotfix1`, `v0.2.35-a`) stay as they are.

**Each release branch owns its `versionName`; `dev`'s is not authoritative.** The last shipped version
is the one on `main`, `nix-edition`, `io-vaj-package` and `trmx-edition`, or the latest tag; never read it from
`dev`'s `app/build.gradle`.

## Cutting a stable release

1. **Owed checks first**: run `project-docs/device-checks.md` (agent-drivable) and hand
   `project-docs/developer-checks.md` to the developer. Cut only when both are empty or the developer
   accepts what is left. Record each accepted item as an `Accepted owed: <item>` line in the body of
   the `main` `release:` commit, and delete it from the checks file in the same pass.
   `scripts/pin-bootstrap.sh` moves the Termux base of a fresh install to Termux's newest release; run
   it in time for the fresh-install check on the emulator.
2. A minor cut first promotes from `pre` ("Promoting from `pre` to a stable"). **For 2.0.0 only**,
   raise `AppearanceReset.NUMBER` by one on `pre` before the promotion; never raise it for any
   other release without the developer's say. Number 1 also covers the one-look model (ADR 0031):
   the first drop that carries it must carry 1 unreleased; if a release carrying 1 ships first,
   raise it to 2 with that drop.
   **Also for 2.0.0 only**, the README gives the Trmx edition its first stable Obtainium link
   (`obt-trmx`, made from `obt-nix`), in both tables, and drops the lines that call it pre-release only;
   `docs/en/Moving_To_Trmx.md` changes with it (the card on the Nix and VAJ editions opens the copy at their own tag).
3. Per edition (see `Release v1.0.1 (merge dev into io-vaj-package)` then `release: vaj-v1.0.1`):
   merge `dev`; set `versionName` to the plain `X.Y.Z` in a `release:` commit; push; tag;
   `gh release create <tag> --draft --notes-file <file>` (never `--prerelease` on a stable); the
   notes open with their own `## Highlights` (see "Release notes"), not the last drop's;
   dispatch `attach_debug_apks_to_release.yml` with the tag.
4. **Publish only when all four APK runs have finished**, in the order `nix-vX.Y.Z`, `vaj-vX.Y.Z`,
   `trmx-vX.Y.Z`, then `vX.Y.Z`, a few seconds apart: `gh release edit <tag> --draft=false`, with
   `--latest=false` on the edition tags and `--latest` on `vX.Y.Z`. Publishing the plain `vX.Y.Z`
   (or `vX.Y.Z-pre.N`) fires `announce_release_discord.yml`, which posts once linking them all.
   Reason for drafts and the order: Obtainium takes the newest published release by date, ignores
   the Latest badge, skips drafts and releases with no APK, and ignores edition. Termux last means a
   user on the bare repo URL gets the Termux build.
5. **A stable and the next drop are published together**, the drop right after, so a pre-release
   user is never left on a build older than the stable. The stable's notes close with a
   `## Still in the pre-release channel` list of the Experimental lines that did not ship.

## From pong to `pre`

Work reaches the channel only after all of these:

1. **Used on pong** in normal use with no crash or freeze, as a staging or diagnostic build (a
   debug one along the way, the base as staging before the cut, which the cut checks:
   [building](building.md#what-runs-on-pong)). Just
   before the cut, a release build of the candidate (`BUILD_TYPE=release scripts/dev-install.sh`)
   goes on as the final check; it is the only time pong runs one.
2. **Suite green** on the branch with `pre` merged in.
3. **Within budget**: frame-path work holds the pong baselines in [`performance.md`](performance.md);
   an on-device AI load is admitted at its intended context with no `oom_guard` stop in `tai logs`.
4. **The developer says it goes in the next drop.**

When a drop changes what a first install or an upgrade runs, two checks run on the emulator first (a
long-lived phone cannot show either). `cut-prerelease.sh` lists the files and holds `--publish`:

- **Fresh install**, no network until the bootstrap step: download-and-verify and first-run come up.
  On the Trmx edition too, which rewrites what it downloaded: `pkg install` something there and run it.
- **Upgrade install** over the previous stable's APK, with customised surfaces (Home dock height,
  Corners or Margin set apart, a non-default dock style): migrations run and the look survives (the
  migrations item in `project-docs/device-checks.md`).

The shipped drop is installed on pong from the GitHub release through Obtainium, never from a local
build. Then it gets a line under `## Experimental` in `project-docs/prerelease-notes.md` naming its
pull request or branch, status `<!-- stays: P1 -->`.

## Promoting from `pre` to a stable

A minor cut decides, line by line, which `## Experimental` items ship (background:
`project-docs/active/release-promotion-heuristics-research.md`). Every Experimental line ends with a
status HTML comment, set at each drop and re-judged at the cut: `<!-- ready -->`,
`<!-- stays: P2, P6 -->` (the failing checks) or `<!-- drop: <reason> -->`. A line is **ready** only
when all of these hold:

| | Check | Holds when |
|---|---|---|
| P1 | Soak | In at least two published drops, and no behaviour change for 3 days; 7 days for on-device AI, memory-budget, backup or data-format and settings-schema work. A behaviour change restarts the clock; a cosmetic fix does not. |
| P2 | Device checks | Nothing owed for it in `device-checks.md` or `developer-checks.md`, or the developer accepts what is left (recorded as in "Cutting a stable release"). |
| P3 | No open bug | No open issue or known regression against it from the channel. |
| P4 | Release build | The cherry-picked `dev`, built as `assembleRelease`, installed on pong and the feature used (step 3 below). |
| P5 | Within budget | As in "From pong to `pre`", measured again on the candidate. |
| P6 | Swap-safe | For anything that writes settings, config, backups or caches: on the emulator, stable, then drop, then stable, then drop keeps settings, does not crash, and the feature comes back. (`versionCode` 1020 means Android never refuses the downgrade, so nothing else catches it.) |
| P7 | Off switch | A change to existing behaviour ships with a setting that restores the old behaviour, or a default that leaves it as it was, for at least its first stable. |
| P8 | Finished | No open design question; the stable notes line, help and `docs/en/` are written. |
| P9 | All editions | It was in the `nix-`, `vaj-` and `trmx-` drops; anything touching packages, bootstrap, tlstore or the companions ran on the Nix edition once. |
| P10 | Developer | The developer says yes for this line. |

**2.0 exceptions (2026-12-12), 2.0 only.** 2.0 reaches `dev` whole after a pre-release drop has run on
pong, not by cherry-picking, so the steps below do not apply to it. Trmx replaces Classic with no
off switch (an exception to P7); installs from v1 get a one-time upgrade at start-up (ADR 0037).

A plain merge of `v2-redesign` into `dev` conflicts in about 150 files, because 1.3.0 was picked from
it. Record `dev` as merged instead, and only at the 2.0 cut: done earlier, it makes the next drop's
edition merges conflict in about 40 files each. All of it starts from `B`, the commit the last drop
was cut from (`git tag -l --format='%(contents:body)' v2.0.0-pre.N`), with nothing merged on top:

1. A branch at `B`: `git merge -s ours origin/dev`. Bring over what only `dev` has: the `## v1.3.0`
   section of `project-docs/release-notes.md`, and anything `git log B..origin/dev` shows that was
   not picked from here. `dev` then fast-forwards to that branch.
2. Each edition branch fast-forwards to its last drop tag (`nix-v2.0.0-pre.N`), which holds it, then
   merges `dev`: no conflict, and the tree stays the tag's, plus those notes.
3. `main` merges `dev`: one conflict, `versionName`. Then set `2.0.0` and cut as above.

- **Stays on `pre`** when any check fails, when it depends on an item that stays (promote both or
  neither), or while it is still being changed.
- **Revert on `pre`** (and remove the line) when it crashes, freezes the phone, loses data or breaks
  an existing feature and the next drop has no fix; when it has stayed four drops or three weeks with
  the same blocker and nothing rides on it; or when it blocks unrelated promotions.
- **Features never ride a patch.** A fix for the current stable lands on `dev`, is checked on a
  staging or release build before the tag, and ships in the next patch. A change to
  working-as-designed behaviour is a feature even when reported as a bug. A fix for something only
  `pre` has goes to `pre`.

Steps:

1. Stamp every Experimental line's status; list the ready lines and their commits
   (`git log --oneline v<stable>..pre`).
2. On `dev`, `git cherry-pick -x` each ready feature's commits, oldest first (`-m 1` for a merge
   commit). Keep `dev`'s `versionName`.
3. Run the full suite on `dev`, build and install on pong with
   `BUILD_TYPE=release scripts/dev-install.sh` (it checks the launcher came back up), use each
   promoted feature once, and run the two per-drop emulator checks. Without this the cut is not
   ready.
4. Cut the minor as in "Cutting a stable release". The notes' `## New` comes from the promoted
   lines; those lines leave `prerelease-notes.md`.
5. Cut the next drop (`X.Y+1.0-pre.1`) straight after. Its merge of `dev` into `pre` meets the
   cherry-picks already there; on a conflict, keep `pre`'s side.

## The pre-release channel

A rolling channel beside the stable releases and the first stop for new work: `pre` then `dev` then
the release branches. A drop ships all four editions. `scripts/cut-prerelease.sh` performs a drop
end to end, printing `device-checks.md` and `developer-checks.md` first. These are the rules it
encodes; keep them if it changes.

- **`pre` is the channel's persistent branch.** Channel work targets `pre`; nothing is force-pushed.
  A drop brings `pre` level with `v2-redesign` (`--no-ff`), merges any extra branches named on the
  command line, then adds one `release: vX.Y.Z-pre.N` commit setting `versionName`. Promotion
  cherry-picks onto `dev`, never merges `pre` whole.
- **`pre-nix`, `pre-vaj` and `pre-trmx` are disposable build branches**, rebuilt per drop in
  worktrees from the edition's previous drop tag with `origin/nix-edition`, `origin/io-vaj-package`
  or `origin/trmx-edition` and then `pre` merged in (the previous tag already holds `pre`, so the
  merge is clean). An edition with no drop yet starts from its branch, with nothing to compare
  its difference from `pre` with: read that one whole. The edition branches come from `origin`, so
  the script stops when one here has commits that were not pushed. The first drop of a new
  series starts from the last series' final drop tag and merges the edition branch, which now holds
  the stable: expect one conflict, resolve to the edition's side. The script checks `applicationId`
  and prints the edition's difference from `pre`; if it lists any line, `--publish` stops until each
  was read, then takes `--edition-diff-ok`. They are never pushed or merged anywhere; their tags
  carry the commits.
- **The base's unit tests and lint gate the cut.** CI runs the whole suite, then Android lint, on
  `v2-redesign` nightly, not per push (`.github/workflows/unit_tests.yml`, started by `main`'s
  `nightly_unit_tests.yml`); the script reads the result for the base commit
  (`scripts/unit-tests-status.sh`). Red stops it
  (`--suite-red-ok` only on the developer's word); none or still running is a warning to settle
  before `--publish`: a base merged since the last night has no run until one is started with
  `gh workflow run unit_tests.yml --repo PickleHik3/termux-launcher --ref v2-redesign`.
- **Pong's build gates the publish.** The script reads pong's launcher version through `ad`
  (`PONG_DEVICE`, default pong): `scripts/pong-install.sh` and `dev-install.sh` name a build
  `<versionName>+dev.<sha>`, `.debug` on a debug one. Unless it is the base's own commit as a
  staging or release build, `--publish` stops (`--pong-ok` only on the developer's word); a dry run
  warns. Before a publish, another session's lease on pong is waited on for up to five minutes,
  then `--publish` stops with its holder named; a lease of the cutting session's own is read under
  as it is. A phone that is off or unreachable only warns. Branches named on the command line go
  into the drop unchecked: try each on pong, then put the base's staging build back before
  `--publish`.
- **An unpublished cut holds the base.** While the drop's tag exists locally and not on origin,
  `scripts/merge-gated.sh` refuses merges into the branch the cut came from. A fix reaches the drop
  only if the developer says so: the merging session runs with `CUT_OK=1` and tells the cutting
  session, which runs `scripts/cut-prerelease.sh --discard X.Y.Z-pre.N` and cuts again. `--discard`
  also clears an abandoned cut: it returns `pre` to where it was and refuses once a tag is on origin.
- **Version `X.Y.Z-pre.N`.** `X.Y.Z` is the next minor above the current stable (`1.1.0-pre.1` while
  1.0.x is current). A stable patch does not change it; the stable `1.1.0` retires the series and the
  next drop, published with it, is `1.2.0-pre.1`. `N` counts from 1 and is never reused. `dev`'s own
  `versionName` is untouched. Between drops `pre` carries the last drop's version, so nightlies from
  `pre` build as `X.Y.Z-pre.N+dev.<sha>`.
- **Tags `vX.Y.Z-pre.N`, `nix-vX.Y.Z-pre.N`, `vaj-vX.Y.Z-pre.N`, `trmx-vX.Y.Z-pre.N`**, annotated.
  Every release is created `--draft --prerelease --latest=false`; CI aborts when a `-pre` tag's
  release lacks the flag. As with a stable, publish only after the APK runs finish: Nix, VAJ, Trmx,
  then the plain tag last (its publish fires the Discord post).
- **One visible pre-release per edition.** Publishing a drop turns the previous drop's releases into
  drafts (APKs and tags kept, so a bug report can be reproduced), and drafts beyond the newest two
  drops per edition are deleted, tag kept. Stables are never retired.
- **Same key, same `versionCode`.** A drop is the same R8-shrunk release build as a stable, signed
  with `testkey_untrusted.jks`, `versionCode` 1020, so stable and pre-release install over each other
  with no uninstall and the companions pair with both.
- **Notes are rolling**: `project-docs/prerelease-notes.md`, kept on `pre` (and on `dev` after a
  promotion), in the release-notes voice, listing everything the channel carries beyond the latest
  stable: `## Highlights` first (see "Release notes"), then `## New in this drop` (only what this
  drop adds over the previous one, checked against `git log v<previous drop>..pre`, replaced whole
  each drop), then `## Experimental` (each line ending in its status comment), then a closing
  `## Editions` list of what is exclusive to one of the other editions. The whole file is every
  drop's release body (guidance sits in HTML comments, which GitHub does not render). When a stable ships,
  the lines that shipped move into `release-notes-v<version>.md`.
- **tlstore** orders launcher versions as semver.org does, so an item a pre-release may have names that
  pre-release: `min-launcher=2.0.0-pre.13` is met from there on, `2.0.0` included, and
  `min-launcher=2.0.0` by no `2.0.0-pre.N` (until tlstore 0.31 the other way round).
- **Reports from the channel.** Before a cut, read Discord #general and the open support threads back to
  the last drop's post (100 messages a call), not only the newest. Each crash, lock-out or loss of
  data is fixed, answered or filed as an issue. Ask for the About version string (ends in `-pre.N`);
  the fix goes to `v2-redesign`, and to `dev` as well when the current stable has the bug too.

The cut: `scripts/cut-prerelease.sh X.Y.Z-pre.N [branch ...]` opens `pre` in a worktree, merges
`v2-redesign` and the named branches, sets `versionName`, commits and tags, builds the three edition
branches the same way, and prints what it would publish. `--publish` compiles the three editions, pushes `pre` and the tags,
creates each release as a draft (`gh release create --draft --prerelease --latest=false --notes-file
project-docs/prerelease-notes.md`), dispatches `attach_debug_apks_to_release.yml` on each tag, waits
for the runs, publishes Nix, VAJ, Trmx, then the plain tag, and retires the previous drop. An
edition that does not compile stops it before anything is public. A failed APK run stops it with the
releases still drafts and the tags public, so it cannot run again: it prints the steps left to do by
hand. Merges already done are skipped, so after resolving a conflict re-run it; `--only nix` (or `termux`, `vaj`, `trmx`)
redoes one edition. A dry run leaves local tags: discard them (the script prints how) before
publishing. Run it with the notes already describing the drop and the suite green on `pre`.

## Release notes

Release notes are the only changelog and live in one place at a time:

- While a release is being written: `project-docs/release-notes-v<version>.md` (what
  `gh release create --notes-file` points at).
- While in the pre-release channel and not in a stable: `project-docs/prerelease-notes.md`. A stable
  cut starts from it; what ships moves out into `release-notes-v<version>.md`.
- Once every edition of the version is published, move (never copy) the notes into
  `project-docs/release-notes.md` (newest first, `## v<version>`, per-edition notes folded into a
  closing `### Editions` list) and delete the per-version file. Entries there are kept as they
  shipped.

The technical record is `git log`. Write notes from the commit range (`git log v<previous>..dev`).
A commit that changes what a user of a released build meets ends with a `Notes:` trailer, its line in
the notes voice. Start from them, then read the range for what carries none:

    scripts/release-notes-lines.sh v<previous> <base>

A line that is wrong, or whose change was taken out again before any release, is struck by the commit
that finds it so: it ends with `Notes-drop: <commit that carries the line>`, and the script leaves
that line out. The right line, if there is one, is that commit's own `Notes:`.

**Highlights.** Every release's notes, stable and pre-release, open with `## Highlights`: at most
five short lines on what users will notice, in plain words ("Resizable app icons in the app bar"),
then `- Performance and bug fixes` when the release has changes or fixes. The list is the whole
Discord post (`announce_release_discord.yml` posts it with the download links, nothing else), and it
heads the GitHub release too. A drop's list covers that drop; a stable's covers the whole release
since the last stable, written afresh (nothing checks a stable's, so read it before the cut). Write
it with the notes; `cut-prerelease.sh` refuses a drop without one, with more than five, or with the
previous drop's list unchanged.

**Fact-check before the cut.** Every line is a claim about the build, and lines written from commit
subjects are often wrong. Give the notes branch to the `code-reviewer` with one job: hold each line
against the code at the base and the previous release's notes, and fail any it cannot confirm.

Voice: for someone holding the phone, one line per item saying what they can now do or what stopped
happening. No mechanism, root cause, class or file names, heap figures, test counts or bold lead-ins.
Name an issue number where a fix closes one. Config paths appear only because people type them. Leave
out everything not visible to a user of the released build (refactors, internals, and any defect
introduced and fixed within the same release cycle).

Editions are a section, not a file:

- The body ships with the `com.termux` release. Group under `## New` / `## Changes` / `## Fixes` (and
  `## Security` when a review is behind it), with `###` sub-headings per surface under `## New` (App
  Drawer, Widgets Page, Keybinds, Terminal, Launcher, Extra Keys).
- A closing `## Editions` list carries only what is exclusive to Nix, VAJ or Trmx. When an edition has
  nothing exclusive, say so.
- For the `nix-`, `vaj-` and `trmx-` releases pass the same notes file, or an extract, to `gh release create`.
