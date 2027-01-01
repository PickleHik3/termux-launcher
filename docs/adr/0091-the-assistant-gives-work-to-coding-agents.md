---
status: accepted
date: 2026-12-30
---

# The Assistant gives work to the coding agents that are installed

Users have Claude Code, Codex, OpenCode or pi in Termux, each with an account and strengths of its own. Started as a terminal program, whether one is done
or waits for a yes is a guess from its screen. But each has a mode without a window, in which it says what it does as messages and asks its client
before each step.

A started agent runs in the chat, with "Open in terminal". Two run at once on phones with up to 6 GB, four above. All of it is behind a switch on the
Experimental page.

## Decision

1. **A started agent has a chat of its own.** It is written to the chat database as any other, so its answer, its steps,
   Stop, the inbox, the notices and the Storage page are the ones that are there. The chat that started it has one line for
   it, which leads there, and it does not stand in the Chats list. One that a program in a pane started does, as nothing
   else leads to it.
2. **One link for each agent** (`assistant/link`): Claude Code's `stream-json`, `codex app-server`, OpenCode's `acp`, and
   pi's `rpc` with a small extension that asks. A link knows its agent's messages and nothing of chats. What they said is
   recorded from the real programs (`scripts/agent-links/record.py`), and the tests play it back.
3. **Its steps are judged as the Assistant's are.** The same rules say what is asked, and "Ask before" holds for it too;
   what never runs from a chat never runs from an agent. The question names the agent and goes to the user. Whoever started
   it cannot answer it. The agent's own settings may allow more: the link has it ask all the same, for the tools of MCP
   servers too. Codex could answer in the user's place with a model of its own, and type into a program that runs on; the
   link switches off both.
   "Put back" holds for its files too. The file is kept while the agent waits for its yes: a step it only tells of may be done
   already, and has no "Put back".
4. **Four tools**: `agent_start`, `agent_status`, `agent_send`, `agent_stop`. An agent that was started this way gets none
   of them, nor does a chat in the sandbox, which they would reach around.
5. **An answer that gave work away is done when that work is.** It waits, at no cost, until one of its agents ends or the
   user says something, and is told by a note from the launcher. Stop stops them with it, also those that wait for a place.
   Nothing an agent was to do begins by itself after the launcher was closed. Once the answer is over, news of an
   agent waits for the next question.
6. **The second agent in one Git project works in a worktree** on a branch of its own, `agent/NAME-CHAT`. The first works in
   the project itself, as the user expects of one agent. When the user deletes a copy's files, the project is told, and a
   branch without commits of its own goes too. The agent could have written the file that names the project, so no hook of
   that project runs then, nor what it names for fetching. Whoever gives the work knows the project by its path, and the
   first real model wrote that path into each task, which led the agents past their copies: in what they say to an agent the
   launcher puts its copy in place of the project. What the user types in the agent's own chat stays as it is.
7. **The program ends two minutes after its last word** and is started again with its own name for the conversation. "Open
   in terminal" ends it too, and runs the agent's own `--resume` there: two programs of one conversation would each go on
   without the other.
8. **`launcherctl start NAME --agent AGENT -- TEXT`** gives the same to a program in a pane. The verbs that take a
   terminal's name take an agent's. What a pane started has its name for as long as the launcher runs; its chat stays.

9. **An agent's chat is part of the one that started it**: deleted with it, brought back by Undo with it, and its files are
   in the count.
10. **An agent works alone, and only while its answer runs.** Codex's own helpers and goals are switched off, OpenCode's
    are refused, and Claude Code runs its helpers and commands inside its turn: what they did would otherwise be asked about
    nowhere, or go on after Stop.

How the user signs in is [ADR 0094](0094-the-user-talks-with-a-coding-agent-and-signs-in-from-the-page.md).

## Limits

- Only programs in `~/.local/bin` and `$PREFIX/bin` are found.
- An agent sees what the launcher's own programs see. A key that is exported only in a shell's start-up file is not there.
- OpenCode ends its turn when a step is refused.
- OpenCode asks only for what its settings say, and those changed from version 1 to 2. The link knows both, does not start
  another version, and stops the answer when a file was changed that was not asked about.
- A new version of an agent may change its messages. The versions that were recorded stand in `AgentLinkTest` and the guide.
