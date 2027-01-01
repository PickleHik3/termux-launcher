---
status: accepted
date: 2026-12-30
amended-by: 0098 (point 1: the agents' place in the model list)
---

# The user talks with a coding agent on the Assistant page, and signs in there

[ADR 0091](0091-the-assistant-gives-work-to-coding-agents.md) lets the Assistant give work to Claude Code, Codex, OpenCode
and pi. It needs an online model, which most users who have a Claude or ChatGPT subscription have no key for, and each agent
had to be signed in to in a terminal first.

The developer chose on 2026-12-30: the agents stand in the model list; the sign-in is done as t3code does it, from a button
and the user's browser, by one way for all agents; the ways with an API key stay; what else an agent has (memory, skills,
settings) is as in t3code, its own.

## Decision

*Point 1's place in the list, and "a pick in one that has begun opens a new chat" for another model of the same agent, are replaced by
[ADR 0098](0098-every-model-stands-in-one-list.md).*

1. **The agents stand in the model list**, above the models, while "Other agents" is on, and only those that are installed.
   What is picked answers in new chats from then on, also after a restart. A chat stays with whom it began: a pick in one that
   has begun opens a new chat. The model in use, or used before an agent, is the first one under them: in its own place among a
   service's hundreds, the list went there as soon as it was known, away from the agents and under the finger.
2. **It is a chat like any other.** It is an `agent_runs` row with no name and no parent. So its chat is called by its first
   question, stands in the Chats list and counts for the folders used last. The agent gets the user's words, and nothing
   besides but point 11: what 0091 tells an agent that works in the background is left out. All of 0091's rules on questions, Stop and "Open in
   terminal" hold.
3. **It needs no model of the launcher's.** Its folder is chosen before the first question, for an agent's conversation belongs
   to the folder it began in. If that folder is gone the question is not sent. The sandbox is not for agents.
4. **Memory, skills and settings are the agent's own**, as in a terminal. Nothing is passed on from one agent to another, nor
   between an agent and the Assistant.
5. **One way to sign in, for all four** (`AgentAccounts`): the agent's own command (`claude auth login`, `codex login`,
   `opencode auth login`, `pi auth login`) runs in a terminal nobody sees. The page it wants to open is written to a file by a
   stand-in for `xdg-open`, or else read from what it prints, and opens in the user's browser. The browser tells the command by
   itself, as both are on this phone. Claude Code and pi also take a code; "Paste code" hands them what the user copied.
6. **The launcher opens only pages of Anthropic and OpenAI there**, and never reads, keeps or logs a sign-in. The code goes
   from the clipboard to the agent's command; what the command printed is forgotten with it. What is copied has to look like
   such a code (it ends in `#` and the long random word the page was opened with), as a user may have just copied a password.
7. **Whether the user is signed in is the agent's to say.** Claude Code and Codex have a command for it, and only their plain
   "no" is shown as one. pi and OpenCode work with many services and have no such answer: their sign-in, with a ChatGPT account,
   stands in their card, and beside "Try again" after an answer that failed.
8. **A sign-in ends the agent's programs that idle**, and those at work after their turn. Codex reads its account when it
   starts, and the link keeps a program for two minutes: "Try again" would fail again.
9. **No Fork in such a chat.** The copy would be the Assistant's, and send what was said with the agent to the service of its
   model.

10. **An agent uses the web through the Assistant's browser** ([ADR 0093](0093-the-assistant-uses-the-web-in-a-browser-of-its-own.md)),
   by a command: `launcherctl browser`. It is the same tool with all its rules, called inside the answer the agent is making
   (`AssistantAgentTurn.browses`), so the questions stand in the agent's chat and the chat has one page. The command line itself is
   judged as harmless: what `click e12` does is known only where the page is. The step shows the tool's words in place of the
   command's. No MCP server: each agent would need its own set-up, and all four can run a command. "Web browser" on the
   Experimental page counts for agents too. Only an agent that is answering in a chat can use it: a pane outside any chat has
   nowhere to ask, and has terminal-browser. **Which chat it is says a random word** (`LAUNCHERCTL_CHAT`) that each chat's programs
   are started with, for the page may be open under the user's sign-ins. The name launcherctl goes by elsewhere grants nothing
   (ADR 0083): any agent can say another chat's number, or read a pane's id from `pane list`. All programs are of one Android
   user, so one that sets out to read another's environment can still find the word; this keeps apart agents that were led
   astray or mixed up.
11. **While the browser is on, an agent is told of it as it starts** (`LauncherctlBrowser.tells`). The launcher's skill was not
   enough: terminal-browser installs a skill of its own, and pi went by that one, also with the command named in the description
   of ours. It is the only thing an agent is told besides the user's words, and it is added to the user's own instructions: each
   agent has a way that replaces those (Codex's `developerInstructions`, pi's `--append-system-prompt`), so Codex is first asked
   what they are, and pi is told by an extension. When the browser is switched on or off, the next message starts the program again.
   Claude Code keeps what it was told as the conversation began until it compacts it, so an older chat of its has only the skill.

## Accounts

This replaces what 0091 said on sign-ins. The launcher starts the unmodified program the user installed, and the user signs in
on Anthropic's or OpenAI's own page. Anthropic's page on this (read 2026-12-30) says that others may not offer Claude.ai login
in their own applications, that users may sign in to an unmodified Claude Code, and that running Claude Code in a product needs
its commercial terms. Its help pages say that `claude -p`, which the link uses, draws from the subscription, and that Anthropic
may change that. Whether a button that starts Claude Code's own sign-in is within these words is not said there. The developer
knows this and settles it with Anthropic before a release. pi offers a sign-in with a Claude account too; it is left out, as pi
is not Claude Code.

## Limits

- The commands and their words are those of Claude Code 2.1.358, Codex 0.180.0, OpenCode 2.7.0 and pi 1.12.0. They were tried on
  a computer up to the browser page, and with a wrong code. A sign-in that ends well was tried with a stand-in only.
- Codex, OpenCode and pi all wait for the browser at port 1455. One sign-in runs at a time, and one that is not finished ends
  after ten minutes.
