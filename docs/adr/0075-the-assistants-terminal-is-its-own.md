---
status: accepted
date: 2026-12-27
amends: 0022 §3 and 0035 (a model may now run commands, asked for one by one)
amended-by: 0090 (§2: the card says neither the question nor where the output goes; "Allow for this chat" is "Always allow"; §4: the terminal opens in its command's card, in the chat)
---

# An online model works in a terminal of its own, and asks before each command

[ADR 0035](0035-the-model-chooses-the-app-does.md) let the model propose a settings change that the
app makes on a tap. The developer wants an online model to do whole jobs: run a build, read what it
printed, try again. An on-device model gets none of this: help and settings are what it does well.

1. **One shell a chat, its own.** The first command starts it in the terminal service
   (`AssistantShells`). It is never a pane of a Workspace, and one of the user's shells only when they
   share it (9), so a job cannot type into what somebody is doing. "Open in Workspace" hands it over:
   from then on it is the user's to close. A new chat's shell ends the others that sit at their prompt
   with nothing running behind it.
2. **Every command asks.** The card shows the whole command, and says that what it prints is sent to
   the model. "Allow for this chat" holds for that chat until the launcher's process ends, and is
   never written down. Text typed at a running program asks the same way.
3. **The model waits for the program, not the clock.** A call returns when the command ends, when it
   stands at a question, when it has been silent a while, or after a minute as "still running"
   (`AssistantShells#run`). The shell's own prompt marks say when it ended and how, so the
   Assistant's shell loads them itself.
4. **It can be watched.** It shows in the chat, in the card of the command it runs, with the folder,
   "Open in Workspace" and "Hide" on that card (`AssistantTerminalStage`, `AssistantWatch`). It opens
   when the model asks for it with a command (`show`), or when the user taps a step; work goes on
   without it, named in the chat step by step. One the model opened closes a moment after the answer,
   one the user opened stays. Hide closes it, and for that answer the model cannot open it again. As
   the answer goes on it moves down to the newest command. (Until 2026-12-29 it opened for every
   command; until 2026-12-30 in a window over the chat, which a scroll closed.)
   It is the one terminal view of the pane controller, hosted as a Terminal widget's is
   (`HostedOwner`); its size stays that of the page with the keyboard down.
5. **What it did stays in the chat** as a job under the answer (`AssistantJob`): each command, what
   it printed and how it ended.
6. **It may set up a Workspace of new panes, asked for as one step.** "Make me a dashboard" is a job
   whose result is the user's to keep, so one card lists every pane's command, and the launcher goes to
   the new Workspace while the panes come (`TilingDesktop#addTo`). The model reaches those panes by
   number, and no other pane but one shared with the chat (9). They are the user's at once: what runs
   in them outlives the answer and the chat, and Stop ends only the step under way. It does not move,
   split or close what the user has: for that the Assistant says how, as with any other question.
7. **Away from its page it is a face, what it runs and Stop.** Over the Workspace it works in stands a
   small card (`AssistantAway`), raised as a menu is (`PhysicalSurface`), so it does not read as part of
   the terminals under it. (Until 2026-12-29 it wore their glass and had words only when it needed the
   user or had ended.)
8. **A chat's own shell is a bash that reads none of the user's files; a pane is the shell the user has.**
   (Amended 2026-12-29.) The chat's shell is the agent's to work in. Set up by a line typed at the
   user's fish, it showed that line as gibberish once a plugin closed the brackets in it, and refused
   what is written for bash. So it starts as bash with its set-up given as a file
   (`AssistantBash#terminal`), and nothing is typed at it. What every shell gets from the launcher and
   from packages (`etc/profile.d`, ADR 0036) it gets too. The price: what the user's start-up files
   set is not there, and "Open in Workspace" hands over a bash. A pane of a Workspace is the user's to
   keep, so it opens their shell as their own terminals do, and gets one typed line that only reads the
   same file. There the model is told the shell's name, and a line it refuses is dropped and told as not
   run (fish leaves it standing at the next prompt). Where no bash is installed the chat has the user's
   shell too. Neither is interrupted while it starts.
9. **The user may share a terminal, from the message box and with one chat.** The model gets it as a
   pane with a number, and its last lines with each question, unsaved: the chat keeps the question
   alone. "Allow for this chat" there is an answer of its own, for that terminal, and ctrl+c asks as
   well, since what it would stop is the user's. The user takes it back in one tap: what runs there runs
   on, and nothing more is read. Offered only while the model can use a terminal; a list to pick from, never
   "the one in front", so that nothing is sent the user did not point at. Panes the Assistant set
   up are not in the list: it reads and uses those anyway, so taking them back would do nothing. What is typed at
   the user's prompt runs as a command does, on a cleared line, and a key there does nothing: the card
   could not show what it would run.
