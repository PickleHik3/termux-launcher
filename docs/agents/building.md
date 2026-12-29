# Building, installing and CI

Run everything from the repository root with the checked-in wrapper, through `gradle-slot` (from
claude-setup): it holds one of the machine's few Gradle build slots while the build runs, so
parallel worktrees stop starving each other; `gradle-slot --status` lists the holders, and a build
that seems slow is queued, never killed. Queued time counts toward a 10-minute tool limit, so run
long builds in the background. Without `gradle-slot` (CI, the phone) use `./gradlew`. Builds need an Android SDK
and a JDK compatible with AGP 8.13.2; the code targets Java 11.

## Gradle tasks

- `gradle-slot :app:assembleStaging`: what goes on a phone and into nightlies. It has the release
  build's R8 shrinking and keep rules, but it is debuggable (`run-as` works) and signed with the
  published test key. Debug builds skip R8, so a hole in the keep rules only shows in a shrunk
  build; 1.0.0 shipped one.
- `gradle-slot assembleDebug` / `:app:assembleDebug`: unshrunk debug APKs, for fast local iteration.
- `gradle-slot :app:testDebugUnitTest --tests '<pattern>'`: the unit tests for what you changed,
  while you work. One Robolectric class takes about 10 s; a wide package or the whole suite takes
  minutes and holds a build slot, so `gradle-slot` refuses a unit-test task with no `--tests`. The whole
  suite runs in CI on what was merged: `scripts/merge-gated.sh` starts it after a merge, at most every four
  hours. Here it is `scripts/full-suite.sh`, in the background; it refuses an unmerged branch (`EARLY=1`,
  once, on the reviewed head, for a removal or refactor too large to merge without it).
- `gradle-slot :app:connectedDebugAndroidTest`: instrumentation on a connected emulator or device.
- `gradle-slot :app:lintDebug`: Android lint, errors only (about 3 minutes; CI runs it nightly after the
  unit tests). `:app:updateLintBaselineDebug` records what is there: only for a finding that is wrong
  or by design.
- `gradle-slot :app:verifyReleaseHardening`: release build safety settings.
- `-Pghostty=true` on any of these builds the Fast terminal engine (libghostty-vt, pinned tarball,
  arm64-v8a and x86_64 only) and its tests' host library; it needs Zig 0.17 and the NDK. Without it
  the APK has no library and Settings hides **Terminal engine**. A machine builds it by default with
  `ghostty=true` in `~/.gradle/gradle.properties` (the developer's build machine has it); a
  `-Pghostty=false` on the command line still leaves it out. Zig compiles the library once per
  machine into `~/.cache/termux-launcher-ghostty`, and later builds only link it. CI's nightly
  `assembleStaging` and the release workflow's `assembleRelease` pass it (`mlugg/setup-zig`), so
  drops carry the engine.
- The Wayland compositor host (`wayland-host/`, Rust, smithay) is part of every build by default:
  `libtlwayland.so` for arm64-v8a, x86_64 and armeabi-v7a, and `BuildConfig.WAYLAND_DISPLAY` true.
  `-Pwayland=false` turns it off: no Rust runs, the APK carries no library and Settings hides the
  Display choice. The default needs rustup with the three Android targets (`rustup target add
  aarch64-linux-android x86_64-linux-android armv7-linux-androideabi`), `cargo-ndk`, `meson`,
  `ninja` and `bison`, and runs the script from `preBuild`, so tests and compiles on a machine
  without them want `-Pwayland=false`; the first build takes about ten minutes for libxkbcommon.
  CI's nightly and the release workflow install that toolchain (`dtolnay/rust-toolchain`, a cache
  of cargo and `wayland-host/target`) and pass no flag. Locally the library is built once and then
  restored from Gradle's build cache (`buildWaylandHost` is cacheable), so a new worktree runs no
  Rust until `wayland-host/` changes. New installs open Linux apps on
  Wayland Display from Android 13, except Nix and VAJ; updates keep theirs
  (`LinuxDisplayBackend.keepsX11`).
- A `libtlwayland.so` tombstone: the build keeps an unstripped copy per ABI in
  `app/build/wayland/symbols/<abi>/`; symbolize with
  `$ANDROID_NDK_HOME/ndk-stack -sym app/build/wayland/symbols/<abi> -i tombstone.txt`.

## Installing

`scripts/dev-install.sh` builds and installs the arm64 staging APK, fresh or as an upgrade.
Target the device with `DEVICE=<serial>`; `BUILD_TYPE=debug` installs the debug APK instead. It
keeps only arm64-v8a, signs with the test key every build shares, installs with
`--no-incremental` and checks the launcher came back up. For pong, where the network link is slow,
the host's `ad -s pong install <apk>` sends the APK through the device-drops route instead of adb.
`scripts/pong-install.sh [commit ...]` is the whole pong round in one command: it refuses unless the
named commits are in HEAD, builds, fails on a build error, installs through `ad`,
confirms the phone's update time changed and restarts the phone's sshd. Use it instead of a
hand-written chain. `BUILD_TYPE=debug` builds and installs the debug APK instead of staging.

### An older version

`gradle-slot` keeps each debug or staging APK it builds from a clean commit in `apk-store` (claude-setup),
and `scripts/merge-gated.sh` builds every merge, so the "before" of a comparison is normally on disk already:

```
scripts/app-driver.sh both "$(apk-store get v2-redesign)" smoke     # emulator: the same pictures on it and on yours, and what differs
scripts/app-driver.sh update "$(apk-store get v2-redesign^1)"       # emulator: swap it in, data kept
ad -s pong install "$(apk-store get abc1234 --abi arm64-v8a)"       # phone; --type staging for that tier
apk-store ls                                                        # what is there
```

`get` takes any commit git knows. When it has no such build it names the nearest one before it; build the
commit in a worktree of its own only if that will not do, and that build is stored too. A patched build or a
signed release goes in by hand with `apk-store put FILE NAME`, so the next session can `get NAME`. An older
build over a newer one keeps the app's data: a setting a newer version migrated stays migrated.

`adb -s <serial> shell run-as <pkg> …` reads and edits the app's files on a debug or staging build.

## What runs on pong

Install on pong only when the developer asks. An asked-for install may go on in the background
while another app is in front; device testing (taps, screenshots, recordings) waits until the
launcher is in front and the developer is not using the phone.

1. **Day to day**, pong runs a **staging** or **diagnostic** build (a branch's temporary logging
   commits on top, which are never merged), named `<versionName>+dev.<sha>` so tlstore's
   `min-launcher` gating sees the same version string a release dev build shows.
   A diagnostic build stays on pong: after a merge, build the next one on top rather than swapping
   a clean build in, until a cut, which wants the base itself as staging (below).
   - **Diagnostic rounds may be debug builds** (`BUILD_TYPE=debug scripts/pong-install.sh`): debug
     skips R8, about 80 s of a staging build's 100 s (the APK is about the same size, so the
     upload is not shorter). Debug and staging share the test key and the package, so either
     installs over the other with pong's data kept; About shows `+dev.<sha>.debug` on a debug one.
   - **Before a cut, pong runs the cut's base as staging** (or release). Only a shrunk build shows a
     hole in the R8 keep rules (1.0.0 shipped one), and staging became pong's build after an
     update behaved on users' phones unlike the diagnostic builds pong had run. Merges need no
     staging round: nothing reaches users before a cut, and `scripts/cut-prerelease.sh` reads
     pong's version and stops `--publish` unless it is the base's commit, not debug
     ([releasing](releasing.md)).
2. The **release** build goes on only just before an update ships to users, as the final check of
   the candidate commit: `BUILD_TYPE=release DEVICE=<pong> scripts/dev-install.sh`. Never
   `adb install` a release APK by hand: a local release build has no ABI splits (one ~100 MB
   universal APK) and is unsigned unless the CI's `TERMUX_RELEASE_*` variables are set, which
   fails as `INSTALL_PARSE_FAILED_NO_CERTIFICATES`. For a checker's emulator,
   `BUILD_TYPE=release ABI=x86_64 DEVICE=none SIGNED_APK=<path> scripts/dev-install.sh` leaves a
   signed APK at the path and installs nothing.
3. A **shipped** build is the CI artifact from the GitHub release, installed through Obtainium.
   Only that exercises the real signing key, the ABI splits and the bootstrap download.

Staging is enough for development because it differs from release only in `debuggable` and the
signing key. `debuggable` also means Android never compiles it: a staging build stalls on the first
use of a screen and stays slower than what users run, so judge speed on a release build
([performance](performance.md), rule 10). The user bugs that never showed on pong came from fresh
installs, upgrades across migrations, other densities and font scales and other editions; those are
checked on the emulator per drop (`releasing.md`).

## CI

When the machine is busy, let CI build. A push to `dev` runs "Build nightly"
(`.github/workflows/debug_build.yml`: `testDebugUnitTest`, then `assembleStaging`):

```
gh run list --repo PickleHik3/termux-launcher --branch dev
gh run view <id> --repo PickleHik3/termux-launcher --log-failed
```
