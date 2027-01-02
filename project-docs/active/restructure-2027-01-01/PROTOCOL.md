# Working on the restructure

For any agent, in any session. Nobody who wrote this will be there to ask: what you need is in this
folder and in the tree. The developer starts each agent and is the only one who changes a decision.

## The files

| | |
|---|---|
| [`plan.md`](plan.md) | What is done, in which order, with each step's "done when". Changed only through `DECISIONS.md`. |
| [`STATUS.md`](STATUS.md) | One box per step. A box is ticked when that step is on `restructure`. |
| [`DECISIONS.md`](DECISIONS.md) | Every decision and every change to the plan, dated, newest last. Nothing is removed from it. |
| `notes/<step>.md` | A step that is open: what is done, what is next, what was not as expected. Deleted by the commit that ticks the box (0.0's `skill-step-1.md` stays until the developer has taken it). |
| `./status.sh` | Prints what the tree says: the counts, the boxes, the branches under way. |
| `boundaries.py`, `boundaries.txt` | Counts the references that break the module layering; the list holds them, and `scripts/contract-tests.sh` fails on a new one. |
| `structure.py`, `structure.txt` | The same for #564's counts: update methods, calls to them, remembered states, questions to a host, areas that use each other both ways. Without `--check` it prints every figure of the ticket's baseline. |
| `moves.py` | Checks that a commit marked as a move changed paths, `package` and `import` lines only. |
| [`baseline.md`](baseline.md), `baseline/` | The figures of the starting commit that 1.8, 7.2 and 7.6 compare with, and the scripts that take them on the test phone. |

`STATUS.md` says what was claimed; `status.sh` says what is true. When they differ, the tree is right
and the difference is a finding.

## The base branch

All of this work branches from `restructure` and merges into it, never into `v2-redesign` directly.
This work has a clone and a folder of its own, apart from the developer's other checkouts:

```
~/tl-restructure/
  base/             the clone, on `restructure`. Nobody edits here; it only receives merges.
  wt-rs-<step>/     one worktree per step under way, removed after its merge
  wt-merge-check/   made and emptied by scripts/merge-check.sh; never work there
```

Every path in this file is inside `~/tl-restructure/`. Nothing is made elsewhere in the home folder,
and no other checkout of this repository is touched.

The clone names `restructure` as its main working branch (`git config claude.mainBranch`, set in
`base`, not committed), so a merge into it needs a review stamp, as a merge into `v2-redesign` does
elsewhere. If the clone is made again, set it again.

- `v2-redesign` is merged into `restructure` at least every second day, and always before a step that
  moves files starts, by the agent about to start that step. Git follows the moved files; a conflict
  is resolved towards `v2-redesign`'s behaviour in the file's new place, and reviewed like any branch.
  What it brings may raise a count without asking, and so may the merge of `trmx-edition` (1.1):
  `boundaries.py` and `structure.py`, each with `--write --raise`, take it into their lists, and the merge's
  message says which count rose, from what to what, and through which classes.
- Nothing flows the other way until the developer says so. `restructure` reaches `v2-redesign` in one
  reviewed merge, after `v2.0.0` is tagged and after an audit and the full suite on its head.
- CI does not run the full suite on `restructure` by itself. Run `scripts/full-suite.sh` in
  `~/tl-restructure/base`, in the background, when a phase ends and whenever an audit asks.

## Every session starts the same way

1. `git fetch`, then `project-docs/active/restructure-2027-01-01/status.sh` in `~/tl-restructure/base`.
2. Read `plan.md`'s rules and the last ten entries of `DECISIONS.md`.
3. Do what you were started for: work a step, review a branch, or audit.

## Working a step

1. **Pick.** The developer names the step, or take the first unticked box whose "needs" are all ticked
   and that has no branch.
2. **Claim.** Make the branch `rs/<step>-<two-or-three-words>` from `restructure` in its own worktree
   (in `base`: `git worktree add -b rs/<step>-<words> ../wt-rs-<step> restructure`), and commit
   `notes/<step>.md` as its first commit. The branch is the claim: a step with a branch is taken. A
   branch with no commit for three days may be taken over by continuing it, not by starting again.
3. **Size.** A step larger than one branch is divided first: add the sub-boxes to `STATUS.md` in a
   branch of their own, then work them one at a time.
4. **Before changing code**, search the history of the files you will touch for regressions and
   slowdowns (`git log -i --grep='regress\|revert\|perf' -- <paths>`) and write them into the note as
   things that must not come back.
5. **Work** under the plan's rules. A commit that moves files has the line `Move: pure` in its message, and
   `scripts/contract-tests.sh` fails when it edits anything. A class that will change its package and is
   named in full inside code gets an import first, in an edit commit of its own. Run `boundaries.py` again before starting a row of phases 4 to 6:
   earlier steps have changed its figures.
6. **Keep the note current** with every commit. If your session ends without warning, the note and the
   commits are all the next agent has.
7. **Finish.** The last commit ticks the box in `STATUS.md` with the evidence line, lowers the counts
   files, and deletes the note. Every commit of the step carries the trailer `Restructure: <step>`.
8. **Hand over.** Review and merge follow the rules your harness already has for this repository
   (`scripts/merge-gated.sh --no-push`, run in `~/tl-restructure/base` so that it merges into
   `restructure`, with the review stamp it asks for; or "commit and stop" where the harness says so).
   `--no-push` stays until `DECISIONS.md` says that `restructure` may be pushed. When the merge
   ends with a `scripts/merge-check.sh` line, run that in the background and repair what it says the merge
   broke. Then back it up: `git push origin restructure:restructure-backup`, a branch no workflow runs on. This protocol adds
   one thing: the reviewer is not the agent that did the work. A reviewing agent that the worker
   starts for the purpose, as the `pre-merge-review` skill does, counts as another agent.

The evidence line says what was run and what it showed, so that another agent can run it again:

```
- [x] 2.1 ReducedMotion, AnimationSpeed, Spring, AppEdition to core:platform · needs 0.1
      done: a1b2c3d4e5 · boundaries 1733 to 1733 (already assumed) · contract-tests pass · touched-tests 412 pass · assembleDebug
```

What was not checked is said on the same line ("not on a device").

## How much checking a step gets

Most of this work changes no behaviour, so most of it needs no device. Do what the step's kind asks
and no more; a picture or an emulator pass that the table does not ask for is not done "to be safe".

| Kind of step | Checked by |
|---|---|
| Docs, scripts, checks (phase 0, 7.5) | The script's own test, `scripts/contract-tests.sh` |
| Moves: files to another package or module, nothing else (most of 2, 4, 6) | The move check (0.3), `assembleDebug`, `scripts/contract-tests.sh`, the touched tests. No device. |
| Edits that cut a reference: an interface in place of a class, a registry, a host out of the activity (2.4, 2.5, 3, 5, parts of 4 and 6) | The same, and `SLOT=<emulator> scripts/app-driver.sh compare` against the base build: no picture differs. It takes the pictures itself (Home, a terminal, the drawer, the first page of Settings and every page of edit mode, in light, dark, large text and turned), a quarter of an hour for each build; look only at the pairs it names. |
| A phase's end, and 1.8 and 7.6 | The full suite on `restructure`, and the comparison on the test phone that the plan names, by someone who did none of the work |

A step that seems to need more than its row is a question for the developer, not a longer check.

## Stop and ask the developer

Write the question into the note, commit it, and stop, when:

- a step cannot meet its "done when" as written, or meeting it needs a change a user would notice;
- a stored or public name would have to change (rule 3);
- a count would have to go up through this work's own commits, even for a while on trunk;
- the plan is wrong about the code. Say what you found; do not work around it.

The answer goes into `DECISIONS.md` by whoever receives it, before work goes on.

## Reviewing a branch

Besides the project's own review:

- Each move commit is a pure move: it carries `Move: pure`, `moves.py` passes, and it names no commit
  that renames sources without the mark.
- Edits, move commits not counted, are under 250 changed lines.
- No count went up, but by what a merge of `v2-redesign` or `trmx-edition` brought and its message names; the
  ones that fell are lowered in the counts files.
- The evidence line is true: run what it names.
- The step's "done when" is met as written, not nearly.

## Auditing

Started by the developer from time to time, and always before a phase is called finished. The auditor
has done none of the work it looks at.

1. Run `status.sh`. Every difference between it and `STATUS.md` is a finding.
2. Take three ticked boxes, the newest and two by chance, and check each "done when" again from the tree.
3. `git log restructure --grep='^Restructure:'` since the last audit: every commit belongs to a step, and no step
   was worked by two branches.
4. Branches named `rs/*` with no commit for three days: name them.
5. How far `restructure` is behind `v2-redesign` (`status.sh` prints it): more than two days is a finding.
   For a finished phase: the counts against the figures the plan gave, the full suite on the head, and
   on the test phone the comparison the phase asks for.
6. Add an entry to the audit log at the foot of `STATUS.md`: date, commit, what was checked, what was
   found. Findings that need a decision go to the developer, not into a fix of your own.

## Measuring

- Whoever did the work does not take the baseline or judge the comparison (steps 1.0, 1.8, 7.6).
- Speed is measured on the test phone, the way #564 did it: builds taking turns, 30 cold starts,
  3 rounds of 20 movements. A figure from an emulator or the desktop is labelled as one.
- The developer's own phone is not used for this work.

## Starting an agent

```
Work the restructure of this repository. Read project-docs/active/restructure-2027-01-01/PROTOCOL.md
and follow "Working a step" for step <N | the next free one>.
```

```
Review branch rs/<...>, which merges into restructure. Read project-docs/active/restructure-2027-01-01/PROTOCOL.md and
follow "Reviewing a branch" besides the usual review.
```

```
Audit the restructure. Read project-docs/active/restructure-2027-01-01/PROTOCOL.md and follow
"Auditing". Change no code.
```
