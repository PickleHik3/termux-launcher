---
status: accepted
date: 2026-12-30
amends: 0083 (launcherctl speaks of Workspaces, windows and panes): the commands an agent starts with; 0078 (the Assistant's agent): when a command is asked about
---

# An agent calls its terminals by name, and what it has launcherctl do is asked about when it arrives

After ADR 0083 the commands were right and still took five of them to run one: open a pane, keep its id, type, wait
for a pattern, read, and the exit code was never known. Two things an agent needs most, whether it worked and what it
printed, were guesses from the screen. The Assistant had better tools for its own terminal, which no other agent could use.

The developer approved the smaller shape on 2026-12-30, in writing, and chose that a terminal the Assistant starts
stays in the chat until it is opened.

## Decision

1. **A terminal has a name its caller chose.** `run`, `start`, `status`, `read`, `wait`, `send`, `stop` and `show` take it.
   The first use opens it, and it keeps its folder and variables. Names belong to the caller, a pane or a chat, so two agents
   may both have `tests`, and neither reaches the other's or the user's. A terminal that a pane opened is a pane itself, with
   names of its own; one that a chat opened speaks for that chat.
2. **`run` answers with the output and the command's exit code**, and `--` before the command is required, so nothing
   of the command is ever read as an option. After a minute it gives 124 and the command goes on. 125 is launcherctl's own.
   A command that takes its shell along (`exit 4`) still gives its code.
3. **Exit codes come from the shell's marks (OSC 133), so these terminals run the launcher's own bash**, whatever the
   user's login shell is. `pane open` still runs the login shell.
4. **Nothing moves the user but `show` and `launch`.** A chat's terminals are out of sight until shown. An agent in a pane
   gets a window beside its own.
5. **The Assistant's terminal tools and the commands are one piece of code** (`NamedTerminals` over `AssistantShells`), and
   the tools take a name too.
6. **There are two checks.** The first reads the command before it runs, as before. The second is new: the script tells the
   launcher its real words when a chat's program calls it, and what goes beyond what was allowed is asked about then, with
   those words. The time the user takes does not count against the command, nor against what waits for it. What a call was
   let do holds for the command it started, also after the call has ended: "make; launcherctl notify done" was read and
   allowed as a whole. What the user runs themselves in a terminal they took to a Workspace is theirs, and not asked about.
7. **The short help shows about fifteen commands**, `--help all` every one. Nothing was removed.

## Limits

- The second check is in the script. A program that talks to the local API itself is not held by it, as before.
- What the user said yes to covers whatever is no worse in the same command.
- The panes of a Workspace the Assistant set up are the user's, and what runs there is not asked about a second time.

## Rejected

- **Ids in place of names**: they have to be kept, copied and explained, and a model loses them when its context is cut.
- **`run` without `--`**: `run tests --watch` could be read two ways.
- **Asking when the terminal is opened** rather than for the command: it says nothing about what will run.
- **Showing each terminal in a Workspace as it opens**: gains a view of the work, but fills the user's Workspaces with things
  they did not open.
