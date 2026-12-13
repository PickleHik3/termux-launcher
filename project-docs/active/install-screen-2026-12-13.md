# One install screen (2026-12-13)

Every place in the app that installs software runs it inside the app, on one screen that streams
the output (after Morphe's patching screen). Design page with the mockup:
`~/reports/install-screen-2026-12-13/` (not in the tree).

## Decisions (the developer, 2026-12-13)

- All of them move in, not only the places that copied a command.
- Fewer installs: three things to do instead of nine.
  - **Set up Linux apps**: everything Linux apps need (keyboard data, display pieces, sound and its
    add-on, Mesa, Turnip on an Adreno phone, the graphics add-on under Wayland Display) plus the
    apps, desktop and distro picked, in one run. Replaces the copied command, the Graphics add-on
    card, the wizard card's own run; first-start graphics on a fresh install is the graphics part
    of the same list, started on its own.
  - **Install what's missing**: one check of that list; any place that finds a piece missing
    offers it (the Display page's keyboard data, a desktop missing pieces, the add-on behind a
    newer Mesa). Replaces "Install xkeyboard-config", the desktop-pieces notice and the add-on's
    Update card.
  - **A choice**: a desktop's install and remove, the graphics test. Same screen.
  - Unchanged: the bootstrap at first start (nothing to run commands with yet), AI model downloads.
- Leaving the screen never stops a run; a notification (step, percent) and the place that started
  it reopen it. The result and log stay until dismissed or the next run.
- Meters: Download, CPU, Free memory. The log: readable lines with a sign each; Copy log copies the
  raw output.

## How it works

- `InstallRun` (process-wide, main thread API): one run at a time (apt and pacman each hold one
  lock); a second request queues and the screen says so. A run is a bash script under `setsid`,
  stdout and stderr appended to one log file in the prefix's tmp, stdin closed: a command that
  would ask fails instead of waiting. Stop kills the process group. The started run is stored, so
  a launcher that died mid-run shows "interrupted" on the next start; a new run first repairs a
  half-done dpkg.
- Nothing asks mid-run: the distro's username and password are asked on the page first; the
  password is redacted from what the screen shows and copies.
- The script's prelude makes `pkg install` non-interactive on both package managers: apt with
  `-y` and new config files; on a pacman prefix `pacman -S --needed --noconfirm`, skipping the
  `*-repo` names apt needs (they are not packages there).
- `InstallLog` (pure): a sign per line (download, unpack, set up, warning, error, other), the step
  in words, the count (apt's `N newly installed`, pacman's `(i/n)`), and the one sentence a failure
  ends on (no network, no space, a held lock, a package not found).
- Meters, sampled once a second only while the screen shows:
  - Download: Android's traffic counter for the app's own uid (`/proc/net/dev` is closed to apps).
  - CPU: the run's own processes (`/proc/<pid>/stat` of the app's uid), as a share of the whole
    phone. Per-core bars from `cpuidle` were dropped: a core asleep for the whole second does not
    move its idle counter and reads as fully busy (pong, 2026-12-13); `/proc/stat` is denied.
  - Free memory: `MemAvailable`.
- `LinuxAppsNeeds` (pure): the list per edition and display, read against the package database
  once; its missing part is "Install what's missing".

## Slices

1. Runner, log reader, meters' arithmetic, the needs check. Tests.
2. The screen and its notification.
3. Each place moves to it.
4. The old buttons, copied commands and inline terminals go.
