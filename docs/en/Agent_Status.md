# Agent status
<!-- asked: how do I see agent status without opening the terminal pane? | I cannot tell if my coding agent is working or stuck. | agent status dot -->

What an AI coding agent in a terminal pane is doing, shown where you can see it without opening the
pane.

## What is shown
<!-- asked: how do I know if my agent needs me or is idle? | the dot in my window title never changes color. | window title dot -->

- **Window titles**: a small round dot in front of the label, in the working
  accent while the agent works, the warm attention colour when it is waiting for you, and the muted
  label colour when it is idle. Screen readers get one extra sentence after the window name.

- **The Assistant's Chats list**: an agent that needs you, or that finished while you looked elsewhere, has a row at the
  top. Tap it to go to its pane. See [See what waits for you](On_Device_AI.md#see-what-waits-for-you).

The three states:

| State | Word | Means |
| --- | --- | --- |
| working | **Working** | the agent is on a turn |
| blocked | **Needs you** | it is waiting for an answer: a permission prompt or a question |
| idle | **Idle** | it is running, at its prompt, with nothing to do |

A window rolls up its panes and a session rolls up its windows: **Needs you** over **Working** over
**Idle** over nothing at all.

## Where the reading comes from
<!-- asked: how does the launcher decide my agent state? | my agent is not recognized so no status appears. | agent state source -->

Three sources, in this order; a hook report always wins while it stands:

1. **Hooks.** The agent reports its own state with `launcherctl agent <state>`. A report holds
   until the next report, until `launcherctl agent clear`, or until the agent process leaves the
   pane's foreground.
2. **The terminal title.** Many agents put their state in the window title they set; a title that
   says working or waiting settles it.
3. **Screen rules.** For agents that report nothing, the bottom dozen or so rows of the pane are
   matched against rules for that agent, at most once per pane every 750 ms and only when the text
   changed. **Needs you** is strict here: it takes a visible approval or question prompt, never a
   quiet pane. Agents with no rules of their own only read as **Working** or **Idle**, from the
   pane's CPU use.

Claude Code, Codex, pi, OpenCode, Gemini CLI, Cursor, Cline, GitHub Copilot CLI, Droid and Kiro
have screen rules; Amp, Qwen, Grok, Hermes and Kiro are also read from their titles. An agent is
recognised by the name of the program in the pane's foreground, so one running inside a
proot-distro guest is read the same way as one installed in the launcher's own prefix.

Panes whose foreground is not a known agent are never read.

## The commands
<!-- asked: how do I change my agent status from the command line? | the status dot would not go away after I tried to clear it. | set agent status -->

```sh
launcherctl agent working|blocked|idle|clear [--agent NAME] [--pane ID]
launcherctl agent session --agent NAME [--id ID]
launcherctl agent install-hooks
```

`launcherctl agent` reports for the pane it runs in (every shell has `TERMUX_LAUNCHER_PANE`, the
same pane id the `/v1/panes` routes use) unless `--pane` names another. Over HTTP it is
`POST /v1/panes/{id}/agent` with `{"agent":"claude","state":"working"}`. See
[LauncherCtl](LauncherCtl.md).

`launcherctl agent install-hooks` merges five hooks into `~/.claude/settings.json`, creating the
file if it is missing and leaving every hook already there alone. Run it once; it is safe to run
again, and nothing installs hooks unless you ask (Save's **Set up resume** asks for you):

| Claude Code event | Reported state |
| --- | --- |
| `UserPromptSubmit` | working |
| `Notification` | blocked |
| `Stop` | idle |
| `SessionEnd` | clear |
| `SessionStart` | the conversation id (see below) |

## Resuming a conversation
<!-- asked: how do I resume my agent conversation in a pane? | resume failed and my pane started a new conversation. | resume conversation -->

A saved Workspace, and the launcher's own panes after Android stops it, bring each agent back in
the conversation it was in (`claude --resume`, `codex resume` or `opencode --session` with its id).
When that conversation is gone the pane says so and starts the agent fresh. The id comes from the
agent itself, which tells the launcher the conversation of the pane it runs in, with
`POST /v1/panes/{id}/agent-session` and `{"agent":"claude","session_id":"..."}`:

| Agent | How the id arrives |
| --- | --- |
| Claude Code | the `SessionStart` hook above |
| Codex | a `SessionStart` hook in `~/.codex/hooks.json` |
| OpenCode | the plugin `~/.config/opencode/plugins/termux-launcher-session.js` |

`launcherctl agent install-hooks` sets up all three without touching a hook or plugin you wrote;
Save offers the same as **Set up resume** when a Workspace runs an agent without one. Codex skips a
hook until you trust it once: open Codex and run `/hooks`.

## Adding a screen rule
<!-- asked: how do I add a screen rule for my agent? | my agent screen rules are not matching properly. | add screen rule -->

For contributors: the rules are one ordered table, `AgentScreenRules`. Add an agent's rules in the
order **blocked, working, idle** (first match wins, so a screen showing both a prompt and a stale
working footer reads as blocked) and add its binary name to `KNOWN_AGENTS` in `AgentStatus` (plus
`hasScreenRules` if it now has rules). Agents run by an interpreter (`node`, `bun`, `npx` and the
like) are recognised from the script name. `AgentScreenRulesTest` takes sample screens as plain
strings, so a new agent is a few fixtures and one assertion each.
