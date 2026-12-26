# Possible bugs

Things that may go wrong and that nobody has seen yet: a case the code reasons about but no device
showed. A bug someone has seen goes to the issues instead, and a check owed for a change goes to
[`device-checks.md`](device-checks.md) or [`developer-checks.md`](developer-checks.md).

**Only the developer adds items**, or an agent once the developer has said yes to that item in chat.

One entry each: date · what the user would see · why it could happen · how to tell · where to fix it.
Read this file when a report sounds like one of them. Delete an entry once it is seen (it becomes an
issue) or ruled out.

- 2026-12-23 · **The terminal's notification stays up whenever the launcher is out of sight, with
  nothing running** (Home layouts; Terminal only always shows it) · with a Home layout it shows only
  while a program runs, and a helper that a prompt or plugin keeps in the background counts as one.
  Suspects: zsh with powerlevel10k, whose waiting copy of the shell has the shell's own command line
  (its `gitstatusd` is already let through); other prompt or plugin daemons; the same shell started
  twice inside itself; tmux, which counts on purpose; the Nix edition, whose process tree was only
  reasoned about · with every terminal at its prompt, leave the launcher for 15 seconds: the
  notification must not be there. If it is, `ps -A -o PID,PPID,S,ARGS` in a terminal names the
  helper · `HELPERS` and `addIdleShell` in `app/src/main/java/com/termux/app/RunningPrograms.java`,
  with a case in `RunningProgramsTest`.
