---
status: accepted
date: 2026-11-27
---

# The settings store is the truth; a settings file applies once

Every setting can be changed in Settings, in edit mode, by `launcherctl`, by the Assistant and from a file, `~/.config/terl/terl.conf`. Two sources of truth disagree as soon as both are edited.

## Decision

1. **The store is the truth.** A saved file is applied once, and the launcher remembers what it applied, so an unchanged file never undoes what was changed since. One that changed while the launcher was not running applies at the next start.
2. **The launcher never writes into the file by itself.** Export brings it up to date when the user asks.
3. **A file is a patch.** What it leaves out keeps its value. `follow` puts a surface back on Global and `default` resets a setting.
4. **A save is one update**: all its lines or none, with a notice that names the line.
5. **A setting is declared once** (`SettingDeclarations`): its id, range, default, key and what to refresh. Every door reads and saves through the one registry.

## Consequences

- The file can fall behind until it is exported. That is the price of never writing into it.
- `follow` and `default` may be no setting's value.
