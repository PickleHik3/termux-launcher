# Contributing

Bugs go to [GitHub issues](https://github.com/PickleHik3/termux-launcher/issues), questions and ideas to
[Discord](https://discord.gg/sWSCRh7aVR), and security reports follow [SECURITY.md](SECURITY.md). Before
a large change, ask first: it may already be decided in [the ADRs](docs/adr/README.md).

## Build

You need JDK 21 (what CI uses) and an Android SDK. Run everything from the repository root.

```sh
./gradlew :app:assembleTermuxDebug -Pwayland=false     # quick, for working on
./gradlew :app:assembleTermuxStaging -Pwayland=false   # shrunk as a release is, for a phone
```

These build the Termux edition; with `Trmx` in place of `Termux` they build the Trmx one.

`-Pwayland=false` leaves out the Wayland host. Without it the build also needs Rust with the Android
targets, `cargo-ndk`, `meson`, `ninja` and `bison`; [the unit test workflow](.github/workflows/unit_tests.yml)
shows the setup. `-Pghostty=true` adds the Fast terminal engine and needs Zig 0.17.

## Test

```sh
./gradlew :app:testTermuxDebugUnitTest -Pwayland=false --tests 'com.termux.app.place.*'   # what you touched
scripts/touched-tests.sh v2-redesign                                                 # prints those filters
ORG_GRADLE_PROJECT_wayland=false scripts/contract-tests.sh                           # before handing over
scripts/check-docs.py                                                                # docs only, a few seconds
```

The contract tests guard the whole tree. After changing a settings declaration, run them with
`--regenerate` and commit what changes. The full suite runs in CI on what was merged. A bug fix comes
with a test that fails without it.

## Branch and commit

- Branch from `v2-redesign` for features and pre-release fixes, and from `dev` for a fix to the current stable.
- Use conventional commit subjects (`fix(dock): …`), one concern per commit.
- If users of a released build will notice the change, end the commit with a `Notes:` line for the release notes.

## Code

- Follow `.editorconfig` and the code around you. New behaviour goes in a module of its own, not in `TermuxActivity`.
- Never write `com.termux` as the package: each edition has its own. Use `context.getPackageName()` or `TermuxConstants`.
- New or changed text on screen is also translated in `values-de`, `values-es`, `values-fr`, `values-pt` and `values-ru`.
- This is the home screen, and its process stays alive: a crash leaves the phone without one, and memory
  you keep is never given back.

## Docs

Each fact has one home:

| Where | What belongs there |
|---|---|
| [`docs/en/`](docs/en/index.md) | How to use the launcher. Ships in the app; change it with the behaviour |
| [`docs/architecture/`](docs/architecture/overview.md) | How a part works now: its rules, owners and past slowdowns. Change it with the code |
| [`docs/adr/`](docs/adr/README.md) | Why something was decided, about a page each |
| [`docs/glossary/`](GLOSSARY-MAP.md) | What a word means, in one to three sentences |
| [`project-docs/active/`](project-docs/README.md) | Specs for open work. Delete one when its work is merged |
| `docs/research/` | Dated measurements. Not updated later, so one may name a spec that is deleted since: `git log --all -- <path>` finds it |

- **New ADR:** take the number after the highest and start with `status` and `date`, as the others do.
- **A decision changes:** rewrite its record so that it says what holds now and why, with what was turned down. Delete a record of
  which nothing holds. Don't write what was true before: git history has it.
- **New term:** add it to the glossary file for its area.
- **After any of these:** run `scripts/check-docs.py --write`. It rewrites the ADR index and the glossary map; don't edit those by hand.
- **Deleting a document:** the same script names the links that still lead to it.
