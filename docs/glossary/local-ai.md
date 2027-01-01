# Glossary: Local AI

What the words mean. How the Assistant and the models work is in [their architecture page](../architecture/assistant-and-ai.md), how to use them
in [the guide](../en/On_Device_AI.md). Terms are alphabetical. `_Avoid_` lines list the words not to use for a term.

**Agent**, **Guided** (ADR 0078):
The two ways the Assistant answers. An agent is a model with tools, which works until it answers with words; a guided model gets one request with what the
app picked for it. Code: `AgentLoop`, `GuidedAnswer`.
_Avoid_: agent mode, tool turn

**Answer's state**:
Whether a chat's answer works, asks the user or has ended. Code: `AssistantAnswers`.
_Avoid_: status (that is the Dock's, `AssistantStatus`)

**Ask before**:
What an agent asks the user about first: every change, changes to the user's files and settings (Auto, the default), or only losses (Full). Code:
`ApprovalMode`, `Risk`.
_Avoid_: permissions, sandbox

**Assistant's terminal** (ADR 0075):
The shell a chat's model runs programs in, apart from the user's own. Code: `AssistantShells`, `CommandShell`.
_Avoid_: agent shell, sandbox (nothing walls it off from the user's files)

**Default model**:
The model that answers when a program or the Assistant names none. It need not be loaded. In code the `tai_role_default_assistant` role.
_Avoid_: default assistant model (its old name), current model, loaded model (a model can be the default without being loaded)

**Feature** (AI feature):
A launcher task that uses a model: the Assistant, cleanup, app sorting, search by meaning, chat in programs, voice typing, read aloud. Code: `TaiFunction`.
_Avoid_: function (in prose), role, task

**Feature check**:
The part of the benchmark that runs each **feature**'s real work on this phone, for the **feature load plan** to read. Code: `TaiFeatureCheck`.
_Avoid_: speed test, feature bench

**Feature group**:
**Features** that stay loaded together while in use, such as voice typing and cleanup.
_Avoid_: session, bundle

**Feature load plan**:
The one answer to "how does this feature run on this phone": the model, where it runs, the window and how long it stays, each with its reason. Code:
`TaiFeaturePlan`.
_Avoid_: load policy, load options (those are what one load was given, not the plan)

**Feature request** (ADR 0027):
The one way a **feature** asks for an answer: it names itself and gets events back, and the plan does the rest. Code: `FeatureRequest`.
_Avoid_: chat call, request pipeline, transport

**GPU verdict**:
Whether this phone's graphics chip gives right answers, found by running it. Code: `TaiGpuVerdict`.
_Avoid_: GPU path (the code's name for the family rule), GPU support

**Guide index**:
The user guide packed into the app at build time, for the Assistant's answers about the launcher. Code: `GuideIndex`.
_Avoid_: docs bundle, embeddings, knowledge base

**Launcherctl**:
The launcher's local server and its command. `launcherctl` is the command for everything but AI, `tai` the one for models. Code: `LauncherCtlApiServer`.
_Avoid_: the API server, the launcher daemon

**Local model**:
A model on this phone.
_Avoid_: Model centre (the pages' old name), offline model

**Model availability**:
Which models are on this phone, and which one serves a **feature** in what state.
_Avoid_: model presence (presence means loaded in the runtime), installed models, model status

**On-device AI**:
The launcher's own AI: the models on the phone, and the local endpoint for programs.
_Avoid_: the AI backend, the internal AI, the model server, TAI (as a product name in prose)

**Online model**:
The one model outside this phone, reached with the user's own key or address. In code it is `remote`.
_Avoid_: remote model, free online assistant, cloud key

**Speculative decoding**:
Making several tokens a step from a draft that the model checks. Only some models can.
_Avoid_: Eagle, MTP, draft model (older names in code, the CLI and the bench)

**Summary** (of notifications, ADR 0076):
The Assistant's answer to "What did I miss?": a line on what waits, and a line for each app. Code: `AssistantMissed`.
_Avoid_: digest, briefing

**TAI**:
The code's name for **On-device AI**: the `tai` command, `com.termux.ai` and the `:tai_runtime` process.
_Avoid_: TAI (as a product name in prose)
