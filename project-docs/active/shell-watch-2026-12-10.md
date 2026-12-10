# Shell watch (2026-12-10)

Status: decided (the developer, grill session "What a shell tells the launcher, in one module",
2026-12-10) and built on `feat/shell-watch`. Candidate 4 of the architecture review
(`~/reports/architecture-review-2026-12-10/`). Glossary: **Shell watch**.

## What it is

One module, `ShellWatch` in `com.termux.app.terminal.shellwatch`, reads what every shell on the
desktop tells: whether its command works, asks for the user or finished, which agent runs in it,
and what program has the terminal.

- **In:** the desktop's live shells and the one on screen (`Source`); each shell's output, bell,
  agent report and program report from the terminal. Each input answers false for a shell that is
  not the desktop's, and the caller handles that shell as before.
- **Out:** each shell's mark (`WindowStateMark`) and foreground reading; `Listener.marksChanged`
  (the rims and the desktop's marks redraw) and `Listener.shellsChanged` (headers read again).
- **Seams:** `Source` (the desktop's windows; a fake in tests), `Ticker` (a main-thread Handler; a
  stepped clock in tests), `Foreground` (`WindowForegroundResolver`; a fake in tests).

## Decisions

| Part | Choice |
|---|---|
| Scope | Everything a shell tells: output, foreground reading, agent status, bell, phases, timers |
| Sources | Only the desktop's windows. v1 keeps its own path until the switch-over (#444) |
| Timers | Shell watch runs them on the injected `Ticker` |
| Tests | The rule tests stay; `ShellWatchTest` drives the whole feed through the interface |
| Marks | Shell watch owns a desktop shell's bell, question, blocked agent, progress error and finish; the pane controller draws the rim from it (`TerminalPaneController.ShellMarks`) |
| Seen | Told when the shell on screen may have changed (`onScreenChanged`); it clears that shell's question and finish itself. The shell on screen never takes a mark |
| Home | `terminal/shellwatch/`, with `ShellPhaseTracker`, `ShellActivityTracker`, `ShellWorkingPolicy`, `ShellAttentionCues`, `WindowForegroundResolver`, `ResolverPids` |

Unchanged on purpose: the foreground is read every 2 s while the launcher is started and not
after `onStop`; Linux windows keep their own mark (URGENT); the exact methods were shaped while
building.

## Left for the switch-over (#444)

v1's copy stays until v1 retires: `observeWindowPhases`, `observeWindowAgents`,
`syncPaneAttention` and the v1 chip marks in `windowItem`; `mShellPhases`, `mAgentStatuses`,
`mShellActivityTracker`, `mAttentionShellPids`, `mTimedAttentionShellPids`; the window bar's
`mWindowForegroundResolver` with `scheduleWindowLabelPoll` and `onWindowForegroundResolved`;
`collectAllPanePids`, `syncBackgroundProcessStack`, `paneProgramsKey`; the v1 branches of
`noteShellActivity`, `noteShellAttention`, `reportAgentStatus`; the pane controller's own
`PaneAttention` and the `ShellMarks` fallback to it. After that, `foregroundOf` reads Shell watch
alone and the rules can become package-private.

## Known edge

An agent that reports working by hook while its screen never moves gets looked at only by the
judgement wake, just past `ShellPhaseTracker.QUIET_MS`, which restarts its work stretch; when it
then goes idle the finish can be missed. The old desktop code behaved the same. Real agents redraw
a spinner while they work, which keeps looks coming.
