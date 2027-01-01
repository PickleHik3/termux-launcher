# Glossary: Local AI

Terms are alphabetical. `_Avoid_` lines list the words not to use for a term.

**Agent**, **Guided**:
The two ways the Assistant answers (ADR 0078). An agent is an online model that takes tools: it reads and
changes files, runs commands and calls the launcher until it answers with words (`AgentLoop`). A guided
model, every on-device one, gets one request with what the app picked for the question.
_Avoid_: agent mode, tool turn

**Answer's state**:
Whether a chat's answer works, asks the user or has ended. One place says so (`AssistantAnswers`); the Dock, the list over the
chats with its number, the notifications and the strip over other apps read it, and each keeps only what is its own: what was put
off, put aside or seen. With the user's word a question is answered, before the engine goes on.
_Avoid_: status (that is the Dock's, `AssistantStatus`)

**Ask before**:
What an agent asks the user about first, by the risk of each call (`Risk`, `ApprovalMode`): every change,
changes to the user's files and settings (Auto, the default), or only losses (Full).
_Avoid_: permissions, sandbox

**Assistant's terminal**:
The shell an online model runs terminal programs in, one a chat, apart from the user's own (`AssistantShells` keeps whose each is, `CommandShell` drives it,
ADR 0075). While it works the AI page shows it in a window over the chat; "Open in Workspace" makes
it a pane of the user's. The panes of a Workspace it sets up are the user's from the start. A terminal
the user shares with a chat stays theirs: the model reads it, and types there on the user's yes.
_Avoid_: agent shell, sandbox (nothing walls it off from the user's files)

**Summary** (of notifications):
What the Assistant answers to "What did I miss?": one line on what waits for the user and a card with a
line for each app (`AssistantMissed`, ADR 0076). It covers what is in the shade since the last one.
_Avoid_: digest, briefing

**Default model**:
The model On-device AI answers with when a program, or the Assistant page, names none: Settings › AI's
**Assistant** row chooses it. In code it is the `tai_role_default_assistant` role (ADR 0027).
_Avoid_: default assistant model (its old name), current model, loaded model (a model can be the
default without being loaded)

**Feature** (AI feature):
A launcher task that uses a model: the assistant, cleanup, app sorting, search by meaning, chat in
programs, voice typing, read aloud. Each has its own row under AI › Features, except chat in
programs, which follows the Assistant's. In code it is a `TaiFunction`.
_Avoid_: function (in prose), role, task

**Feature check**:
The part of the benchmark that runs each feature's real workload on this phone, compares CPU and GPU
and speculative decoding on and off, and records the result the feature load plan reads.
_Avoid_: speed test, feature bench

**Feature group**:
Features that work together and stay loaded together while in use: voice typing and cleanup, search
by meaning and chat in programs, a spoken conversation with a program such as dawn.
_Avoid_: session, bundle

**Feature load plan**:
The one answer to "how does this feature run on this phone": on-device or remote, the model, CPU or
GPU, speculative decoding, the context window and how long the model stays loaded, each with the
reason it was chosen (your pick, measured on this phone, or the phone's default). Requests name the
feature and the runtime follows the plan; the feature's page shows the same plan under **Advanced**.
_Avoid_: load policy, load options (those are what one load was given, not the plan)

**Feature request**:
The one way a Feature asks for an answer: it names the Feature, the messages and where the answer
goes, and gets back events (Waiting, Loading, Text, Done, Error) and a handle that cancels that
request alone. It follows the Feature load plan, chooses on-device or remote and loads the model.
Launcherctl's chat routes, the Assistant page and Cleanup all go through it (ADR 0027).
_Avoid_: chat call, request pipeline, transport

**GPU verdict**:
Whether the phone's GPU gives fast, correct answers. It starts from a rule by GPU family and becomes a
measurement once the self-test or a feature check has run on the GPU; "Try GPU again" clears it.
_Avoid_: GPU path (the code's name for the family rule), GPU support

**Guide index**:
The user guide (`docs/en`) packed into the APK at build time for the Assistant's help answers: one
entry a heading, with the page, the heading's anchor, its text and its **asked as** lines, the ways a
person would ask for that section, written as `<!-- asked: one | two -->` under the heading. Built
every build, never committed (`bundleGuideIndex`, read by `GuideIndex`). A guided model gets the best
sections with the question (`AssistantHelpTurn`); an agent reads the pages as files (ADR 0078).
_Avoid_: docs bundle, embeddings, knowledge base

**Launcherctl**:
The launcher's localhost HTTP server and its command-line tool. The server exposes the OpenAI- and
Ollama-compatible endpoint, model management, app launch, the routes a program drives Workspaces, windows
and panes of its own with (ADR 0083), notifications, progress, clipboard and the device commands. The
Assistant's agent is the first user of `launcherctl`, people's scripts the second. `launcherctl` is the client for everything but AI, and `tai` is the client for the model routes. Both read
`~/.launcherctl/endpoint` and `~/.launcherctl/token`. See `docs/en/LauncherCtl_API.md`.
_Avoid_: the API server, the launcher daemon

**Local model**:
A model on this phone. Settings › AI lists each as a row that opens the model's page; **Add a model** is
the page that gets one, and **All models** lists them all on a phone with more than five. In code the
three are one class, `TaiModelCentreFragment`.
_Avoid_: Model centre (the pages' old name), offline model

**Model availability**:
Which models are on this phone and, for a Feature, which model serves it and that model's state:
missing, downloading, on the phone, loading, loaded, remote ready, remote not set up. Every screen
that shows a model's state reads it here (ADR 0027).
_Avoid_: model presence (presence means loaded in the runtime), installed models, model status

**On-device AI**:
The launcher's on-device AI: the models it holds and the local endpoint programs in the terminal
talk to. Programs reach it the way they reach any OpenAI-compatible service. Its runtime and
command are **TAI**.
_Avoid_: the AI backend, the internal AI, the model server, TAI (as a product name in prose)

**Online model**:
The one model outside this phone, reached with the user's own key or at their own address, and the AI
features page that sets it up. The services offered are `TaiRemotePresets`; the app never ships a key.
"Use first" says whether it or the local model answers when both can. In code it is `remote`.
_Avoid_: remote model, free online assistant, cloud key

**Speculative decoding**:
Generating several tokens per step from a draft the model checks, so replies come faster. Only some
model files support it.
_Avoid_: Eagle, MTP, draft model (older names in code, the CLI and the bench)

**TAI**:
Short for the on-device AI runtime: the `tai` command, the `com.termux.ai` code prefix and the
`:tai_runtime` process that keeps native model work out of the app process. In prose the product is
On-device AI; "TAI" appears in code, the CLI and the few in-app strings that still say it.
_Avoid_: TAI (as a product name in prose)
