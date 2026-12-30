---
status: accepted
date: 2026-12-30
---

# The launcher writes the skill that tells coding agents about it

The `termux-launcher` skill came with tlstore, packed by hand from this repository with a copy of the guide in it. It was
as old as the last time the item was released, while `launcherctl`, which it describes, is written by the launcher at
every start. An agent then read of commands that were gone, and did not read of the new ones.

The developer chose on 2026-12-30 that the app writes it, and only when it finds a coding agent.

## Decision

1. **The app carries the skill and writes it to `~/.agents/skills/termux-launcher`** when it starts after an update, once
   `claude`, `codex`, `opencode` or `pi` is an executable program in `~/.local/bin` or `$PREFIX/bin`. It watches those
   folders, or the way to them while they are not there, so an agent that is installed while the launcher runs finds the
   skill a few seconds later. A home folder
   without a coding agent gets nothing.
2. **A link in `~/.claude/skills`** is made when Claude Code is there. The others read `~/.agents/skills`. Where that is a
   file or a broken link of the user's, Claude Code gets none.
3. **What the user changed or deleted is left so**, the link too. The launcher keeps a digest of what it wrote. When the files are
   not that any more, it writes nothing, and the Assistant's Skills page says so and can put the launcher's own back.
4. **tlstore's copy is replaced.** Its files carry no date (they are packed that way), so one that nobody touched is known.
   The item stays for older launchers, and it is the only way to the skill for reading aloud.
5. **`docs` in the skill is a link to the guide the app writes for the Assistant** (`~/.assistant/guide`), which is
   0.7 MB and would lie there twice.
6. **The text says each thing once**, in the order an agent needs it. The three scripts that only called `launcherctl` with
   the same arguments are gone, as are the retired editions' pages from its list.

## Limits

- An agent installed somewhere else, by `npm` with a prefix of its own for example, is not found.
- Codex 0.180 reads `~/.agents/skills`. One that reads only `~/.codex/skills` finds the launcher's skill there when tlstore
  put its link in it, which leads to the same folder.
