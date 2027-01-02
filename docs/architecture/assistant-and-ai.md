# The Assistant and the models

How the Assistant answers and how models run now, for someone changing that code. What the user sees is in
[the guide](../en/On_Device_AI.md), why it is so in [the decisions](#decisions), the words in
[the glossary](../glossary/local-ai.md). Change this page in the commit that changes what it says.

## Before you change it

- **Nothing loosens a risk rule.** A call is refused or judged on what it will really do, after any extension changed it, and then the user is asked. The model can add to that
  judgement and never take from it. The yes is for that one thing: if the screen, the page or the command is another by then, nothing is done.
- **What an answer may do is decided in one place for every door.** A tool, `launcherctl` from a command, a coding agent and a page in the browser all go by the same
  rules. Close a new way round them, as the sandbox and the started agents do.
- **Switches for dangerous things are no launcher settings.** `launcherctl` and the Assistant change those, and must not be able to switch this on.
- **Who can reach the local API can name files.** A path in a request goes through `TaiMediaAccess`, or it reads anything the app can.
- **A model that does not fit takes the phone down with it.** It does not fail. Every load goes through `TaiLoadBudget`.
- **Name the feature, not the settings.** A request says which feature it is for, and `TaiFeaturePlan` decides the model, the processor, the window and how long it
  stays. An option sent by hand counts as the user's own choice, and beats what this phone has measured.
- **Questions, answers and files are the user's.** Only what tools printed is let go, and only when the user chose a time.
- **An answer outlives its page.** `AssistantEngine` belongs to the process. Don't keep a view in it, and don't make the engine only to show a state.

## The Assistant

| Part | Owns |
|---|---|
| `AssistantEngine` | Runs the answers, one for each chat |
| `GuidedAnswer` | A model without tools, and every one on the phone: one request, with the right parts of the guide and the settings |
| `agent/AgentLoop` | A model with tools: it asks the model, runs the calls, and asks again until the answer is words. It knows no tool by name |
| `agent/AgentTool`, `agent/Risk`, `agent/ApprovalMode` | A tool, what one call of it could do, and when the user is asked |
| `link/` | One link for each coding agent: Claude Code, Codex, OpenCode, pi |
| `extensions/` | pi's extensions, in a Node process that ends after five idle minutes |
| `AssistantShells`, `CommandShell` | Which terminal is whose, and a shell that takes one command at a time |
| `web/`, `phone/` | The browser of a chat, and other apps under a Stop button. Both judge a button by the same words (`act/`) |
| `AssistantLookTool`, `app/sight/` | A picture of a place for the model, in front or not; `launcherctl screenshot` is the same look ([0106](../adr/0106-an-agent-sees-the-launcher-as-the-launcher-draws-it.md)) |
| `AssistantPicturesView`, `AssistantPictures` | Pictures in an answer and over a question's answers, files of this phone only ([0108](../adr/0108-a-chat-shows-pictures-from-the-phone.md)) |
| `AssistantChanges`, `app/state/` | What the chats change of the launcher: saved before, on the card after, and the way back ([0107](../adr/0107-what-a-chat-changes-of-the-launcher-can-go-back.md)) |
| `AssistantAnswers` | Whether a chat works, asks or has ended. All who show it read it here |
| `AssistantChatStore` | The chats, in a database no other app can read |
| `AssistantDock`, `AssistantPageView` | The line and the widget on the Dock, and the page. The chat is one view, lent to the Dock |

These are under `app/src/main/java/com/termux/app/assistant/`.

- **A new tool** is a class with a name, a schema, a risk for its arguments and a run. The launcher is one tool and does what `launcherctl` does.
- **The guide is part of the Assistant.** `docs/en` is packed into the app at each build, and the `asked:` line under a heading is how a question finds it. A missing answer
  is mostly a missing section.
- **A coding agent's messages** are tested against recordings of the real programs (`scripts/agent-links/record.py`). Record again when one changes.

## Models and speech

They are under `app/src/main/java/com/termux/ai/`.

| Part | Owns |
|---|---|
| `FeatureRequest` | The one way a feature asks for an answer, on the phone or online |
| `TaiFeaturePlan` | How a feature runs here, each value with its reason: the user's pick, then what was measured here, then the default |
| `TaiTierPolicy` | What each size of phone is offered. It suggests, and never blocks |
| `TaiLoadBudget`, `TaiLoadPreflight` | Whether a model may load now, and how |
| `TaiResidency` | What is loaded, and what has to go first |
| `TaiGpuVerdict` | Whether this phone's graphics chip gives right answers, found by running it |
| `MultiBackendTaiRuntime` | The engines, in `:tai_runtime`: LiteRT-LM and MNN for chat, others for speech |
| `TaiRemoteProvider` | The user's online service. Its model is `remote/<id>` and has no file |

- The launcher never loads a model in its own process. What is resident is known in `:tai_runtime` alone, so a plan made in the launcher sees no models loaded.
- Plans and measurements are read from files: never on the main thread.
- Speech models offered are few on purpose: a new one replaces one.
- Dictation's own rules are in `app/terminal/inappkeyboard/voice/`, and its measurements in `project-docs/reference/voice-ai/`.

### The feature load plan

Comments in `TaiFeaturePlan` cite these rules by number.

1. Every feature has a plan, also those that only run on the processor.
2. It holds where the feature runs, the model, the processor, speculative decoding, the window and how long it stays, each with its reason.
3. The user's pick comes first, then what was measured for this feature here, then the default. Only a pick is sent as one, so a past failure can steer the rest.
4. Without a measurement a feature follows the GPU verdict, and speculative decoding is on where the model can, but for app sorting, whose
   answers are too short for it until a check measures it faster.
5. Cleanup has a window of 2048 and app sorting 1024. The others have the automatic one. A loaded model is used again if its window is large enough.
6. A request names its feature. What an outside program sends by hand counts as a pick for that request.
7. Cleanup stays loaded until it is idle. App sorting goes when its run is done, and puts nothing back.
8. Features in a group stay loaded together while in use. Where they do not fit, the chat's window shrinks first, then read aloud loads for each answer. Voice typing is never closed while
   somebody speaks. Only `RELEASE_ALL` breaks a group: Android's low-memory signal, or free memory under the launcher's own last limit (`TaiPressureWatch`).
9. The plan also decides between the phone and the online service.
10. Each feature's row shows its plan in one line.
11. Measured means this feature's own work. The general benchmark counts for chat only, and a failed load always counts.

### The feature check

Comments in `TaiFeatureCheck` cite these.

1. It is part of the benchmark's first page.
2. It runs each feature's real request, for all but voice typing.
3. It compares the plan's own set-up with the other processor and with speculative decoding switched, so at most 3 runs.
4. Speculative decoding counts only if it really ran, and is judged by the speed of the answer. Where it was asked for and did not run, the plan stops asking.
5. It runs when the user asks, and is offered once after a model is installed.
6. Each feature gets one plain figure.
7. A result belongs to one model file and one version of the engine. An older one is shown greyed and not used.
8. A run on the graphics chip also settles the GPU verdict for the whole phone.

## What must stay fast

- **Save an answer once a second, in one write** (`0f2c6cfd50`: 14.2 ms a save before, 0.2 after).
- **What the Assistant runs has the lowest priority.** At the launcher's own it made one frame in six late (`d59d52206e`).
- **The cursor turns at 30 frames a second**, because each of its frames draws the launcher's whole window again.
- **Nothing runs for an idle Assistant**: no process, no scan of the disk, no list of models until the user opens it.

## Decisions

| For | Read |
|---|---|
| One request for every feature | [0027](../adr/0027-ai-requests-go-through-one-feature-request.md) |
| Guided answers | [0035](../adr/0035-the-model-chooses-the-app-does.md) |
| The agent, its tools, and when it asks | [0078](../adr/0078-a-capable-model-gets-plain-tools.md), [0075](../adr/0075-the-assistants-terminal-is-its-own.md) |
| Extensions, and the separate Linux folder | [0081](../adr/0081-pi-extensions-run-in-a-node-process-of-their-own.md), [0103](../adr/0103-a-chat-can-work-in-a-separate-linux-folder.md) |
| Coding agents | [0091](../adr/0091-the-assistant-gives-work-to-coding-agents.md), [0094](../adr/0094-the-user-talks-with-a-coding-agent-and-signs-in-from-the-page.md), [0098](../adr/0098-every-model-stands-in-one-list.md) |
| Other apps, and the web | [0087](../adr/0087-the-assistant-uses-other-apps-under-a-stop-button.md), [0093](../adr/0093-the-assistant-uses-the-web-in-a-browser-of-its-own.md) |
| What is kept | [0084](../adr/0084-the-assistant-keeps-what-the-user-said-and-made.md) |
| How it looks, on its page and in the Dock | [0099](../adr/0099-the-assistant-is-one-piece-of-glass-and-a-cursor.md) |
| The API and `launcherctl` | [0083](../adr/0083-launcherctl-speaks-of-workspaces-windows-and-panes.md), [0086](../adr/0086-an-agent-calls-its-terminals-by-name.md) |
