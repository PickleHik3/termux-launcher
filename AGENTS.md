# Termux Launcher

A fork of Termux that is also the Android home screen: the terminal, app drawer, Dock, widgets and an
in-app keyboard in one activity. Project words are in [`GLOSSARY-MAP.md`](GLOSSARY-MAP.md), decisions in
[`docs/adr/`](docs/adr/), open specs in [`project-docs/active/`](project-docs/active/). Read what the
task needs, not all of it.

## What is different here

- **It is the home screen and its process never ends.** A crash leaves the phone without a launcher,
  and a leak is paid for until the next reboot. Anything that holds pixels sits behind a bounded store.
- **Two editions, `com.termux` and `io.trmx.tl`.** Name the package through `context.getPackageName()`
  or `TermuxConstants`, never as a literal.
- **`targetSdkVersion` stays 28.** Higher denies exec in `$PREFIX`.
- **No layout work or repainting per frame**, and never a layout request from inside measure, layout or draw.
- **New behaviour goes behind a Host interface or into its own class**, not into `TermuxActivity`.
  Geometry and policy are pure and tested; views apply the answer.

## Commands

| | |
|---|---|
| Build | `gradle-slot :app:assembleTermuxDebug`, or `Trmx` for the other edition (it queues builds across sessions; never `./gradlew --stop`) |
| Tests for a change | `gradle-slot :app:testTermuxDebugUnitTest $(scripts/touched-tests.sh v2-redesign)` |
| Before a review | `scripts/contract-tests.sh` (`--regenerate` after a settings declaration or a tool changed) |
| Merge | `scripts/merge-gated.sh <branch>`, after a review, in the background |
| See it run | `scripts/app-driver.sh` on an emulator |

The full suite runs in CI after a merge, not on a branch.

## Working

- One piece of work, one branch, in a worktree of its own: `git worktree add -b <type>/<name> ../wt-<name> v2-redesign`.
  The main checkout stays on `v2-redesign`; the developer edits it while you work, so a compile error
  in a file you did not touch is probably theirs.
- Conventional-commit subjects, one concern per commit. A commit that changes what users see ends with
  a `Notes:` trailer, its line for the release notes.
- A bug fix comes with a test that was red before it.
- A changed or new user-facing string is changed in `values-pt`, `-fr`, `-ru`, `-es` and `-de` too.
- Never commit a `*.zip`.

## Ask the developer first

- Anything a user would see, feel or lose: a look, a default, a setting, a gesture.
- Anything on their phone (pong): installing, force-stopping, input. Pass `-s <serial>` to every adb command.
- A release, a PR, a post, or deleting something git does not hold.

Otherwise carry on and report afterwards: a clean review is merged without waiting.

## The restructure

The code is being split into modules on the branch `restructure`, in a clone of its own
(`~/tl-restructure/base`), not on `v2-redesign`. When started to work on it, read first:
[`project-docs/active/restructure-2027-01-01/PROTOCOL.md`](project-docs/active/restructure-2027-01-01/PROTOCOL.md).
