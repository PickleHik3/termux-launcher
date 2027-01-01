---
status: accepted
date: 2026-12-27
---

# The Assistant works in a terminal of its own

A capable model ([0078](0078-a-capable-model-gets-plain-tools.md)) does whole jobs: it runs a build, reads what it printed and tries again. It must not type into what somebody is doing.

## Decision

1. **A chat has shells of its own** (`AssistantShells`): a first one, started by the first thing that needs a terminal, and more by a name the model chooses ([0086](0086-an-agent-calls-its-terminals-by-name.md)). None is a pane. "Open in Workspace" hands one over, and from then on it is the user's to close. A new chat's shell ends the others that sit idle at their prompt.
2. **When a command is asked about** is [0078](0078-a-capable-model-gets-plain-tools.md) §8. "Always allow" holds for that chat until the launcher's process ends, and is never written down.
3. **The model waits for the program, not for a clock.** A call returns when the command ended, stands at a question, was silent for a while, or after a minute as "still running". The shell's prompt marks say when it ended and how, so this shell always has them.
4. **It can be watched** in the card of the command it runs, and scrolls with the chat (`AssistantTerminalStage`). It opens when the model asks for that or the user taps a step. One the model opened closes a moment after the answer, one the user opened stays. Closed by hand, it stays closed
   for that answer.
5. **What it did stays with the answer** (`AssistantJob`): each command, what it printed, how it ended.
6. **It may set up a Workspace of new panes, asked for as one step.** One card lists every pane's command. The panes are the user's at once: what runs in them outlives the chat. It moves, splits and closes nothing that the user has.
7. **Away from its page the Dock says what it is doing** ([0099](0099-the-assistant-is-one-piece-of-glass-and-a-cursor.md)).
8. **The chat's shell is a bash that reads none of the user's files**, set up by a file and never by a typed line: the user's own shell may show such a line as gibberish, or refuse what is written for bash. What every shell gets from the launcher and from packages it gets too. The price is that the user's
   aliases are not there. A pane of a Workspace runs the user's own shell, and the model is told which that is.
9. **The user may share one of their terminals with one chat.** The model gets it as a numbered pane, with its last lines at each question. Typing into it, and ctrl+c, ask in every mode, and a yes for the chat holds for that terminal alone. The user picks it from a list, so nothing is sent they did not point at, and takes it back
   with one tap.
