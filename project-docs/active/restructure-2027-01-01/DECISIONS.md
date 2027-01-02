# Decisions

Newest last. An entry is never edited or removed; a later entry overrules it and says so.

**2027-01-01 · The plan is accepted**, with these choices made by the developer:

- Only two editions are released from now on: `com.termux` and `io.trmx.tl`. No work goes into Nix or VAJ.
  Their code is deleted in step 1.6 and nothing is kept for taking over from them. Their remote
  branches are left as they are.
- `v2-redesign` is the one branch both editions ship from.
- Other work continues beside the restructure.
- The work is done by agents the developer starts, each in a session of its own; `PROTOCOL.md` is how
  they hand over to each other.

**2027-01-01 · Changes after reading #564** (this plan stands where the two differ):

- #564 parts 1 to 9 stay in the ticket. Its part 10 is this plan: the counts that may only go down
  (0.2), the shared questions (2.5), the Gradle modules (2.6, 4, 6) and the decision records (0.4).
- v2.0 ships first, as #564 decided on 1 January. Phase 0 may start now; phases 1 to 7 wait for the
  `v2.0.0` tag. Editions moved to flavors just before a release would put the release at risk for
  nothing a user gets.
- No committed instructions for agents: the root `AGENTS.md` and the per-module ones are out of the
  plan. They were removed on purpose on 29 December (3e258cfe2f) and #564 rules out more.
- The line cap on `TermuxActivity` already exists (`TermuxActivityOnlyShrinksTest`). The plan's own cap
  is dropped; #564's structure counts are held instead, and phase 5 is measured by them.
- A host leaves the activity after #564 has given the fact it relays an owner, or with its fields
  untouched, so that copies are not moved to a new place and kept.
- Nothing is split for its length alone: splitting `TilingDesktopTest` is out.
- The source-rule tests stay and learn the module roots; the plan had most of them deleted.
- The baseline is #564's (dac047d874, the test phone), taken again at the start of phase 1.
- Edits in one branch stay under 250 lines, from #564's review figures.

**2027-01-01 · A new `AGENTS.md`, one file.** Asked for by the developer. The old one and
`docs/agents/` (about 1,800 lines together) went on 29 December because they made the work
complicated and slow. The new one is about 50 lines: what is different here, the commands, what to ask
first, and a pointer to this folder. This overrules "No committed instructions for agents" above.
Per-module instruction files stay out. When it grows past a page, cut it rather than add a second file.

**2027-01-01 · One base branch, `restructure`.** Asked for by the developer. Everything branches from
it and merges into it; step branches are `rs/<step>-…` (git cannot hold `restructure/…` beside a branch
named `restructure`). Because v2.0 ships from `v2-redesign` untouched, no phase waits for the tag any
more: this overrules "phases 1 to 7 wait for the `v2.0.0` tag" above. What waits for the tag is the
one merge of `restructure` into `v2-redesign`. The price is drift: `v2-redesign` is merged into
`restructure` at least every second day. Step 1.1 changes with it: `trmx-edition` is merged into
`restructure` instead of the other way round, so the release branches are left alone.

**2027-01-01 · A clone and a folder of its own, `~/tl-restructure/`.** Asked for by the developer:
nothing of this work lies loose in the home folder or touches the other checkouts. `base/` is the
clone on `restructure`; step worktrees and the merge script's own worktree stand beside it.

**2027-01-01 · A step is checked by its kind** (`PROTOCOL.md`, "How much checking a step gets"). The
developer's changes were taking about four hours each for pictures and emulator passes. A move that
changes no behaviour needs neither; the device comes in at a phase's end.

**2027-01-01 · Worked with Claude Code.** `CLAUDE.md` is committed on `restructure` as one line that
loads `AGENTS.md`, because Claude Code reads only the former (the file is in `.gitignore`, so it was
added by force). The clone's `claude.mainBranch` is `restructure`, which makes the review gate hold
there. Merges are made with `--no-push`: the developer has not yet said that `restructure` may be pushed.

**2027-01-01 · Step 0.0: pictures are compared by a machine.** Looking at pictures by hand before each
review takes most of the developer's time per change. The step makes one command that compares a tour
on two builds and shows only what differs; the restructure's edits are then checked by "no picture
differs". Merging after a clean review without asking stays as it is: the developer does not want to be
asked before a merge.

**2027-01-02 · A backup on GitHub, `restructure-backup`.** Asked for by the developer: after each merge
`restructure` is pushed to that branch of `origin`, as a copy and nothing else. No CI run and no nightly
may come of it, so nobody starts a workflow on it and no workflow is given its name. `restructure` itself
is still not pushed, and merges keep `--no-push`.

**2027-01-02 · The out-of-bounds references are held as a list, not as a number** (step 0.1, the worker's
choice, judged in its review). `boundaries.txt` has one line for each. A number cannot say which reference
is new, lets one in when another goes, and merges wrongly when two branches lower it at once.

**2027-01-02 · Row 5.1 of the plan names two hosts to reword before they move** (from the review of step
0.2). Their move would raise `state` by one without anything new being remembered, because `structure.py`
goes by how far a line is indented. Its rules stay as the ticket had them, so the line is changed instead.

**2027-01-02 · A merge of `v2-redesign` or `trmx-edition` may raise the counts by what it brings.** The
developer's answer, for these merges only: their daily work goes on, and waiting for each new reference
would stop both sides. The merge's message says what rose and through which classes. A count that this
work's own commits would raise is still asked first. The first such merge (step 0.4, 28dca83d9f) took the
references out of bounds from 1740 to 1743 (`BubbleSign`, `CursorView` and `TurningSign` use the Dock's
`DockAssistant` and `DockAssistantSign`; `BarSign` uses `PaneMarkLook`; two went) and the remembered states
from 650 to 654 (`MotionProbe`).

**2027-01-02 · Step 0.5, the scripts grouped, is done last.** The developer's answer: just before
`restructure` goes into `v2-redesign`. A stub at a script's old path stops git from carrying an edit over to
the new one, so nearly every merge from `v2-redesign` would have to be repaired by hand until then. No other
step waits for it.

**2027-01-02 · Step 1.1 is complete by another check than the plan's.** The developer's answer. `git diff
restructure origin/trmx-edition` cannot list only identity, because `trmx-edition` last took `v2-redesign` in
on 25 December. Instead the merge was held against the same merge with `trmx-edition` winning every line, and
each hook it added to shared code was followed to its caller; the review did the second again. It was merged
without having run on a device: that becomes possible with 1.2, and 1.8 does it.

**2027-01-02 · `app/sight` is `feature:desktop`'s and `app/state` is `core:settings`'s** (the worker's choice,
judged in the review of the merge that brought them). `app/sight` takes the picture of a place, and the places
are the desktop's. `app/state` reads and writes every feature's store, as the backup in `app/settings` does, and
step 3.1 cuts most of its references the same way. Not those of `SetupWallpaper` to `DeviceControlRoutes`: they act
once a picture has landed, and need an interface. Other modules for the two gave totals from 1769 to 1783, this one
1773; the lowest, `ui:glass` for both, would only hide what they reach.

**2027-01-02 · `AtOnce` goes to `core:platform` with step 2.1** (found in the same review). `ReducedMotion` and
`AnimationSpeed` ask it, and from `core:model` the two modules would need each other. It imports nothing of the app's.

**2027-01-02 · The Made for Termux notice also comes in a separate terminal's window.** The developer's answer. A
command from a Termux guide fails there just as it does in the launcher, and until now only the launcher's
terminals offered to run it again. It is new behaviour, so it is a step of its own, 1.3b, after the move.

**2027-01-02 · Step 2.2 is done together with 2.6** (the worker's choice, found when 2.2 was up). The package
`app/notice` counts as `core:notice` already, rule 2 keeps its package name, and the module it goes to comes with
2.6. Moved now, its files would only stand in another folder of `app` and move a second time.

**2027-01-02 · Where the classes of 2.3 go** (the worker's choice). Into packages that are `core:model`'s already:
`PaneKind` to `app/page`, beside `PageKind`, and `X11Apps` to `app/launcher/model`, beside the `AppRef` it makes. The dock's
model gets a package of its own, `app/controlbar/dock/model`, as the launcher's has.

**2027-01-02 · How step 2.4 is divided** (the worker's choice). The registry goes to `app/models` whole, which is
`core:model`'s already, and then learns to take tools from a feature. Taking all registrations out now would be 660 lines in seven
branches, most of them for features that are not modules yet; each brings its own when it becomes one.
