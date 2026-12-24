# Device checks owed (Agent)

Built, merged, not yet seen on a device, and an agent can drive it over adb: the emulator, or pong
with the developer's go-ahead. An item that needs the developer's hand goes to
`project-docs/developer-checks.md` instead.

**Only the developer adds items.** An agent proposes a check in chat and writes it here only after
the developer says yes to that item (`docs/agents/testing.md`, "Owed checks"). Nothing else puts an
item here: not a plan, a handoff, a review or a wrap-up.

One line per item: date · commit or PR · what to look at · what passes · how (device, route).
Seen items are **deleted**, never ticked; the commit or a bug is the record.

Cleared 2026-12-18: every item was dropped unchecked (the list as it stood is in git at
39df2412c2).

Before the three drawer category items on pong: back up the `app_launcher_category_*` prefs and
`~/.termux/app-categories.conf`, and put them back afterwards unless the developer keeps the result.
Ask before starting: it takes the phone for some minutes and sends its app names to the online
model's provider.

- 2026-12-22 · e320ae2c69 · Suggest categories with a real online model, then review the moves ·
  moves into a shipped category that the built-in rules are sure is wrong come first under "Check
  these", unticked; the rest are ticked; Move files exactly the ticked ones; a rotation while the settings page
  shows the review keeps the ticks · pong, staging build of `v2-redesign`, drawer settings → Sort apps into
  categories → Suggest categories.
- 2026-12-22 · e320ae2c69 · Delete a category, then delete another while a fill is running · both
  questions are answered: neither set of apps is lost or left without a review or a Try again row ·
  pong, same build, hold a category's title in the drawer.
- 2026-12-22 · 7ac753ae42 · First drawer open after a cold start, on Categories · no visible wait or
  jump while the longer known-apps list is read, and apps don't change category after it opens ·
  pong, same build, screen recording and `scripts/perf-frametime.sh`.
- 2026-12-24 · bdb2842e38 · Re-measure the swipes in the four slide timing scenarios (`pong.txt`,
  `pong-home-terminal-swipe.txt`, `pong-home-swipe-widgets.txt`, `pong-home-float-swipe.txt`) · every
  slide lands: `scripts/perf-frametime.sh` prints "Slides that landed" with both numbers equal and
  exits 0. The first two still swipe sideways between Home and a Workspace, which is now up and down
  on the Dock; correct the coordinates and comments, then update the scripted gestures baseline in
  `docs/agents/performance.md` if `pong.txt` changed · pong, before the next slide timings, each
  scenario with `DEVICE=<serial> ON_DEVICE=1`.
- 2026-12-24 · 87bdc88d1c (branch `trmx-edition`) · A real Termux guide from start to finish in the edition that
  runs Termux's packages under its own name (`io.trmx.tl`) · the first start finishes installing; the guide's script
  prints "Running as Termux", ends by itself and gives the prompt back; what it installed runs in a new
  window; `ls /data/data/com.termux/files/usr/etc/apt` shows "Made for Termux", and a tap runs it again with the files
  listed · pong, a build of that branch, installed new: the developer first uninstalls the older `io.trmx.tl` there,
  which wipes that edition's data. A script that installs programs of its own, such as AnLinux's Alpine and
  termux-ohmyzsh; both pass on x86_64 (emulator or container).
- 2026-12-25 · AFTER PUBLISHING the next 2.0.0 drop · Ask the developer: limit the store's graphics driver to it?
  Not a device check: a question that waits for the drop's version number. The store's graphics driver
  (`mesa-wayland-egl` 26.3.3+tl.7) can be installed by launchers without the guard that tests it on the phone first
  and blocks it after a freeze (ADR 0072). That guard is in no drop up to pre.12. Gain: older launchers are no longer
  offered the driver without it; phones that already have it keep it. Loss: on Wayland, a phone without the driver
  draws Linux apps in software until its launcher is updated, and pre.12 may show an install offer the store refuses.
  On a yes, in the tlstore repo: add `;min-launcher=2.0.0-pre.N` (the drop just published) to the options of
  `mesa-wayland-egl` in `scripts/items.tsv` (not `keep-older.sh`, which would keep the driver for older
  launchers), commit to `main`, then `gh workflow run release.yml --repo PickleHik3/tlstore`; a push alone
  publishes nothing. · passes when the developer has answered and a yes is published; then delete this item.
