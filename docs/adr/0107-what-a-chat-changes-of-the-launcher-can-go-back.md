---
status: accepted
date: 2027-01-02
---

# What a chat changes of the launcher can go back

An agent may change the whole launcher, with its tool, with `launcherctl` or by writing a file. The user lets it do so once for a chat, so the way back must not depend on what the
agent remembers to do.

## Decision

1. **The launcher saves itself** (`app/state`). A look at everything before a stretch of work and one after it give what changed (`Setup`). The first change of a chat makes its state
   (`SavedStates`), and each answer adds a step: entry, before, after. Nobody has to ask for it, and nothing has to be told which setting a command sets.
2. **A state holds the setup and nothing else**: every setting but the Assistant's own, the rows of the Dock, the layouts, the wallpapers, and the user's files that say how the launcher looks
   or acts (`LauncherFiles`). No chat, model, account or permission. What is on Home's pages is one entry and the pinned apps are another (ADR 0109): an
   icon that gives room to another moves with it, so single items could not go back by themselves. If the user moved something on a page since, Home stays as it is, and the card says so.
   A wallpaper is kept with the part of it that the user chose and with the whole photo Depth effects is made from. Where the lock screen showed Home's picture and someone has given Home
   another since, it stays as it is: it never had that one.
3. **A look is whole, or nothing is changed.** The launcher may be too busy to say how it is set up, for instance while a new theme has it drawn anew. What it did not say would read as gone, and Undo
   would then take every setting away. So a look waits up to a minute, and where it still fails the change is not made and the agent is told to try again (`Unread`). A file that is there but
   is not copied, one of more than 64 MB or a folder of more than 200, is known to be there: it is never called put back, and only the Undo of the chat that put it
   there deletes it.
4. **Putting back is by entry, and only where it still reads what the chat made of it.** What the user or another chat changed since stays, and the card names it. What a later answer
   changed again is that answer's to undo. What the launcher reads back in another form than it was written counts as the same.
5. **The card of an answer is made from what changed**, whichever way it was done: a line for each setting, and one for the Dock, a layout, a wallpaper or a file. Undo is on it. Where the
   changes of more than one answer stand, the newest card also has "Put everything back".
6. **The ten newest states are kept**, the contents of files once for all of them, in the app's own folder. They are in Settings › System › Backup & restore, and `launcherctl state` saves, lists
   and restores them. Going back saves what was there first, and is a change like any other where a chat does it. A state saved by name is the whole setup and goes back whole. What could not be
   written stays in its state, to be tried again.
7. **One yes covers the launcher for the chat**, for whichever tool or command asks first. It covers a command only where the rest of it, judged by itself, would not ask
   (`besidesLauncher`). Deleting files and the clipboard ask as before. A file the launcher reads changes it also when the file is new, so writing one asks like a setting does.
8. **Only the Assistant's own settings (`assistant.`) are closed to an agent.** Every other one it may change, and what would change one of those asks each time, in `terl.conf` too. A file for
   `launcherctl config apply` is looked into, and is covered where it leaves them as they are. One that the command is still to write is looked into when it is applied (`BashRisk.ahead`).
9. **The user's lock on Home holds for an agent too.** To take it off asks each time, and so does going back to a state while it is on (`OwnTerms`).

## Who did it

A tool says it itself. `launcherctl` sends the terminal or the chat it runs for, and only a terminal of a chat's own counts: what is typed in the user's terminals is the user's. Files are looked at
around each step that may write. The settings file takes effect a moment after it is written, so its effect is held against the chat that wrote that very text.

## Rejected

- **A command the agent runs first** ("save, then change"): one that forgets it leaves no way back.
- **Undo inside each command**: every new one would need its own, and a file written by hand would have none.
- **Going back to the whole state of before**: it would take along what the user did in between.
- **A yes for each change**: making a launcher over takes dozens, and a user who taps yes dozens of times reads none of them.
