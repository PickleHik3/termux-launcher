# Glossary: Project and process

Terms are alphabetical. `_Avoid_` lines list the words not to use for a term.

The words for how the project is built, shipped and tested. AGENTS.md has the rules; these are the names.

**Baseline**:
A performance number measured on pong that a change must not move the wrong way: idle PSS, frame
time while typing, frame rate at rest, cold start. A move bigger than the noise in the wrong
direction makes the change **red**. The table is in `docs/agents/performance.md`.
_Avoid_: benchmark (that is `tai benchmark`), target (a target is a goal not yet met)

**Budget**:
A limit the code enforces on what a store may keep, as a constant beside the store with a test that
asserts it: `KittyImageStore.FrameBudget`, `LauncherIconStore`, `DockIconCache`,
`WallpaperBlurCache`. Anything that holds pixels has one, sized on the phone's **Memory tier**. See
`docs/agents/performance.md`.
_Avoid_: cap, quota (in prose; `frameQuotaForThisDevice` is the code's name for a budget's size)

**Companion apps**:
Forks of the Termux plugins (termux-api, termux-styling, termux-boot), one branch per edition and
released on their own cadence, not with a launcher cut. A plugin is only granted the launcher's
permissions when it shares that edition's `sharedUserId` and signature, so each edition needs its
own build; all are signed with the shared `testkey_untrusted.jks`, which is why an F-Droid
plugin never pairs. The Nix edition's are TLNix API, Styling and Boot.
_Avoid_: plugins, add-ons (the README's word for the same apps)

**Edition**:
One shipped applicationId, each on its own release branch: `com.termux` (the Termux edition, on
`main`), `com.termux.launcher.nix` (the Nix edition, on `nix-edition`), `io.vaj.tl` (the VAJ
edition, on `io-vaj-package`) and `io.trmx.tl` (the Trmx edition, on `trmx-edition`). Content
reaches an edition only by merging `dev`. An edition owns its identity (applicationId, package name,
manifest placeholders, ABI and bootstrap rules) and nothing else. Every edition has its own package
and so its own prefix, `/data/data/<pkg>/files/usr`; a literal `com.termux` in code is a bug on the
others.
_Avoid_: flavour, variant, build type

**Hotfix**:
A release that ships fixes only and bumps the patch number: 1.0.1 after 1.0.0. A feature is never a
hotfix; it waits for the next minor or patch release under its own number.
_Avoid_: patch build, point release

**Integ branch**:
A throwaway branch named `integ/<topic-or-device-date>` that combines `dev` with work that is not
on it yet, so that one build can carry it to the developer's phone. It is what is installed on pong
when the note says "integ 8f3d7ed0 = dev plus the dictation marks". It is never released, and
nothing is merged from it.
_Avoid_: staging (the build type), release candidate

**Janky**:
In the developer's words, something that looks wrong: misplaced, stale, abrupt or ugly. Read it as
a visual complaint first. For frames that miss their deadline, write "long frame" or "dropped
frame" and give the number.
_Avoid_: janky (for a frame-time measurement; say "long frame" there)

**Lane**:
The privileged lane: it runs allowlisted tlstore tools as the shell uid (2000) through Shizuku.
`PrivilegedLaneService` runs as shell, `PrivilegedLaneServer` listens on an abstract socket and
accepts only the app's own uid, and the client is `tl-priv` in the tlstore repository. The wire
protocol between them is `tlpriv1` (`LaneRequest`), a contract changed on both sides in step. The
allowlist guards against accidents, not against code already running as that uid. See
`docs/agents/privileged-lane.md`.
_Avoid_: root mode, shell mode

**Memory step**:
How far the launcher lets go when memory runs short: FAR (what is neither on screen nor one gesture
away), NEIGHBOURS (the neighbours too; animated terminal images pause), FRONT_ONLY (all but what is on
screen). On Android 14 and later the launcher judges it from the phone's free memory at quiet
moments; before that Android's running levels name it. ADR 0065.
_Avoid_: trim level (Android's number, which a step is handed over as)

**Memory tier**:
How much a phone lets the launcher hold: LOW, MID or HIGH by its RAM, one lower for three days
after the launcher was killed for low memory. Every **Budget** is its figure on the tier
(`MemoryBudget`, ADR 0065).
_Avoid_: device class, RAM class

**Nightly**:
A build of `dev` between releases, with `versionName` `X.Y.Z+dev.<sha>`: the release it follows,
then the commit it was built from. Build metadata after `+` does not change version precedence, so
a nightly sorts equal to the release before it.
_Avoid_: dev build, snapshot

**Pong**:
The developer's own test phone, a Nothing Phone (2) A065 running Android 16, and the device of
record for measurements and device checks. Its panel is 120 Hz; the launcher runs at 90 Hz while
active and 10 Hz at rest. It is also the developer's daily driver, often in use
while an agent works: ask before installing, force-stopping or sending input to it. Builds for it
usually come from an integ branch.
_Avoid_: the device (when a note means a phone the agent owns), the emulator

**Pre-release**:
The rolling channel that gets new work first. The order is `pre`, then `dev`, then the release
branches. A **drop** is one pre-release, versioned `X.Y.Z-pre.N` and shipped in all four editions.
`X.Y.Z` is the next minor version above the current stable. The rules are in
`docs/agents/releasing.md`.
_Avoid_: beta, nightly (a nightly is any build of `dev`), release candidate

**Release**:
A published version, written as plain `X.Y.Z` and shared by every edition: the four editions ship
the same number in the same pass. Each release branch owns its `versionName`; `dev`'s is not
authoritative. Release notes are the only changelog (`project-docs/release-notes.md`).
_Avoid_: build (for a published version), edition version

**Seams**:
The deep modules and their host interfaces that were extracted out of `TermuxActivity`:
`TerminalHost`, `ChromeRenderer.Surfaces`, `TilingDesktop.Host` and friends. Work on a controller
through its seam, not through the activity.
_Avoid_: managers, helpers

**Staging build**:
`assembleStaging`: the release build's R8 shrinking and keep rules, but debuggable (so `run-as`
works) and signed with the published test key. Nightlies and phones get this build. A debug build
skips R8, so it cannot show a hole in the keep rules.
_Avoid_: release build (that is the published, non-debuggable type), debug build

**Tag**:
The git tag of a release, one per edition: `vX.Y.Z` for the Termux edition, and the same with `nix-`,
`vaj-` or `trmx-` in front for the others. The `versionName` of the release commit is the
plain `X.Y.Z`. The companion apps use their own tags on their own repositories.
_Avoid_: edition suffix, version name (the tag is what the version name is prefixed to)

**VAJ edition**:
`io.vaj.tl`, on the `io-vaj-package` branch: the demo edition and the least recommended one to
install. Its packages come from the developer's own apt repository, updated sometimes, with no
promises. It gets every release like the others, but nothing should describe it as maintained,
revived or production-ready.
_Avoid_: the maintained edition, VAJ (alone, for the migration path to Nix)

**You and the developer**:
**You** is the agent reading AGENTS.md and changing the launcher. **The developer** or **the user**
is the maintainer you are talking to, who also uses the launcher as their daily driver and is often
testing your change on their own phone while you work. **The device** is that phone, pong.
_Avoid_: the owner, the client
