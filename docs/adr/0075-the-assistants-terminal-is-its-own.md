---
status: accepted
date: 2026-12-27
amends: 0022 §3 and 0035 (a model may now run commands, asked for one by one)
---

# An online model works in a terminal of its own, and asks before each command

[ADR 0035](0035-the-model-chooses-the-app-does.md) let the model propose a settings change that the
app makes on a tap. The developer wants an online model to do whole jobs: run a build, read what it
printed, try again. An on-device model gets none of this: help and settings are what it does well.

1. **One shell a chat, its own.** The first command starts it in the terminal service
   (`AssistantShells`). It is never a pane of a Workspace and never one of the user's shells, so a
   job cannot type into what somebody is doing. "Open in Workspace" hands it over: from then on it
   is the user's to close. A new chat's shell ends the others that sit at their prompt with nothing
   running behind it.
2. **Every command asks.** The card shows the whole command, and says that what it prints is sent to
   the model. "Allow for this chat" holds for that chat until the launcher's process ends, and is
   never written down. Text typed at a running program asks the same way.
3. **The model waits for the program, not the clock.** A call returns when the command ends, when it
   stands at a question, when it has been silent a while, or after a minute as "still running"
   (`AssistantShells#run`). The shell's own prompt marks say when it ended and how, so the
   Assistant's shell loads them itself.
4. **It is watched.** While the terminal works it shows in a window the page's dots open, with the
   face small in its corner (`AssistantTerminalStage`, `AssistantWatch`). It is the one terminal
   view of the pane controller, hosted as a Terminal widget's is (`HostedOwner`); its size stays
   that of the page with the keyboard down, and over the keyboard it slides.
5. **What it did stays in the chat** as a job under the answer (`AssistantJob`): each command, what
   it printed and how it ended.
