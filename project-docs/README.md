# project-docs

Developer records that code, tests or the release scripts read. User guides live in
[`../docs/en/`](../docs/en/), decisions in [`../docs/adr/`](../docs/adr/README.md), and the project's words in
[`../GLOSSARY-MAP.md`](../GLOSSARY-MAP.md).

A finished spec is deleted, not kept. What still holds moves to [`../docs/architecture/`](../docs/architecture/overview.md) first, and
what was planned and not built to [`backlog.md`](backlog.md). Old specs are in git history: `git log --all -- project-docs/active/<name>`.
Keep a document here only while work is open or something reads it.

| | |
|---|---|
| [`active/`](active/) | Specs for open work. |
| [`reference/`](reference/) | Measurements and files tests and generators read (`launcher/back-order.md`, `terminal/ghostty-parity-input-differences-*.md`, `help-diagrams/`, `voice-ai/`). |
| [`verification/`](verification/) | Runnable probes: on-device scripts, the escape-parser fuzz harness, the voice cleanup eval. |
| [`backlog.md`](backlog.md) | Unfinished terminal work, each deferred item with its reason, and what finished specs left open. |
| [`device-checks.md`](device-checks.md), [`developer-checks.md`](developer-checks.md) | How checks owed on a device are listed, and checks only the developer can make. |
| [`possible-bugs.md`](possible-bugs.md) | What may go wrong but nobody has seen yet, with how to tell. |
| [`release-notes.md`](release-notes.md) | The changelog: every shipped release, newest first, written for someone holding the phone. |
| [`prerelease-notes.md`](prerelease-notes.md) | The pre-release channel's rolling list; every drop's GitHub release body is this whole file. A line moves into the release notes once it ships in a stable. |

The release being written keeps its own `release-notes-v<version>.md` so `gh release create
--notes-file` can point at it; once every edition is published it moves into `release-notes.md`.
