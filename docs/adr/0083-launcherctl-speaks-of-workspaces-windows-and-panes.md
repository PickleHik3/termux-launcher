---
status: accepted
date: 2026-12-30
---

# launcherctl speaks of Workspaces, windows and panes, and is made for the agent first

The Assistant's agent (ADR 0078) is the first user of these commands. People launch apps with them and write a script now and then.

## Decision

1. **The commands use the words of ADR 0054.** A window is listed once, with its Workspace and its panes. `window open`
   always makes a window, whatever Auto tile is set to; `pane open` splits and only becomes a window where there is no
   room. Session is no word here.
2. **A window's id is the lowest number among its panes.** Windows have no identity of their own in the desktop, and
   giving them one would be saved state for this alone. The id changes only when that pane leaves; every command that
   takes a window also takes any pane in it, which does not change.
3. **A pane has a number besides its id**, because a Linux app has no shell to name it by, and because a number is
   short enough to repeat. An id is never digits alone, so the two cannot be confused.
4. **A new pane starts from who asks, not from the focus.** The script sends the pane it runs in. The user may have
   moved on by the time an agent's call arrives.
5. **A program without a pane is a caller by name.** The Assistant's commands run in no terminal, so they carry
   `LAUNCHERCTL_CALLER=assistant-<chat>`. What it opens stands in one Workspace per chat, the one it set up itself
   where there is one, and the user is not taken there unless `--focus` is given. The same holds in the Assistant's own
   terminal while no pane shows it; the launcher knows whose it is. The name places panes and grants nothing: ownership
   is still by pane.
6. **What is asked for is done or refused.** No option is read and ignored. A mistake in the command line says what is
   wrong with the usage line, and exits 2 before anything is sent.
7. **Ownership stays as it was**: typing into, reading, waiting on and closing need a pane the API opened. Resizing does
   not, as it takes nothing from the user that a drag would not give back.
8. **Shapes that programs read are kept**: `windows[].panes[]`, `id`, `windowId`, `geometry`, `features`, the error
   codes, and every option. A window's `index` is only its place in the list.
9. **The script is a file** (`assets/launcherctl/launcherctl.sh`), checked with the shells it meets.

## Rejected

- **A stored id for windows**: see 2.
- **New command names for the agent**: a second vocabulary for the same things, and the help is what it reads.
- **A tool of the agent's own in place of the command**: it has bash, and a command also serves other agents and people.
- **Always taking the user to what the agent opens**: they are typing in the chat.
