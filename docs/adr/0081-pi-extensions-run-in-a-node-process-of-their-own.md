---
status: accepted
date: 2026-12-29
amends: 0078 §2 and §8 (the tool list of a chat may grow; extension tools and hooks join the loop)
---

# pi's extensions run in a Node process of their own

The Assistant's agent (ADR 0078) is a Java reimplementation of pi. pi's users extend it with
TypeScript: tools, gates on tool calls, prompt additions, commands. Rewriting that API in Java would
run none of what exists. The developer wants pi's extensions to run as they are.

## Decision

1. **A Node process hosts only the extensions** (`assets/assistant/extension-host/host.mjs`), loading
   them with pi 1.12.0's own loader and runner. The loop, the models, the approvals and the storage
   stay in Java (`assistant/extensions`). The host imports the few `dist` files it needs, which the
   pinned version makes safe, not all of pi: 290 ms and 82 MB against 1 s and 138 MB (desktop).
2. **The protocol** is one JSON object a line, split on LF only, over descriptors of its own (3 and
   4), so what an extension prints or reads cannot get between the two sides; it goes to
   `host.log`. `ready` carries the protocol's version. Requests have ids and can be cancelled:
   `open`, `sync`, `event`, `execute`, `command`, and unasked-for `append`, `close`, `shutdown`.
   The host sends `response`, `update`, `call` (a tool's `executeTool`, answered with `reply`),
   `ui` (answered with `ui_response`), `action`, `registry` and `diagnostic`.
3. **One process for all chats, a runner per chat**, made when the chat first needs one, closed with
   `session_shutdown`. The process starts only when an extension is enabled and a chat needs it,
   and ends after five idle minutes. With none enabled, an answer costs one look at the
   preferences: no process, no disk scan.
4. **Nothing loosens a risk rule.** A call goes: the `tool_call` hook (may block or change the
   arguments), then refusal and risk **on the changed arguments**, then the card, then the run, then
   `tool_result`. A hook that throws, takes over 10 s or cannot be asked (the host is gone or cannot
   start) blocks the call. No message of the protocol answers a card. A call a tool makes
   (`ctx.executeTool`) goes the same way. An extension may not replace a built-in tool, which pi
   allows: that would go round the risk check.
5. **An extension's tool asks in every mode** (`Risk.ALWAYS`, a yes for that call alone). One that
   declares `readOnlyHint` (and not `destructiveHint`) still asks in every mode, Full too, but may be
   allowed for the chat, for that tool of that code alone. The hint is only the author's word, so it
   never runs one unasked.
6. **All extensions are off until enabled one by one**, through `AssistantExtensions.enable`, which no
   tool of the model's reaches. The list, each path with a hash, lies in `shared_prefs`, where the
   model's writes ask in every mode. The hash covers a folder whole, or a file with what it imports
   from beside it and the `node_modules` it uses; a folder's takes in what its extensions import from outside it too. It is checked once, at the start of each question; what
   changed is switched off, reported, and the host ended. Found are `~/.assistant/extensions`,
   `~/.pi/agent/extensions`, packages under `~/.assistant/extension-packages`, and
   `~/.assistant/mcp.json` (its servers are commands, so it is enabled like code). Never a chat's
   folder, which the model writes.
7. **The chat is the session.** `ctx.sessionManager` reads the stored chat as pi entries: questions,
   answers, calls, results with their `details`, summaries, and what extensions appended (table
   `extension_entries`, beside `agent_steps`). Messages an extension adds are kept with the answer. A fork takes
   all of it along, what was appended before the first message too.
8. **The UI is data** (`ExtensionUi`): dialogs that wait, notices, status, widgets, title, editor
   text. With no page attached a dialog is cancelled at once, so a gate that asks blocks. No page is
   made yet. Commands are a list with a name, a description, a source and a run.
9. **Node and pi are installed only on request** (`ExtensionInstall`): `nodejs-lts` when no Node 22.19
   or later is there, then `npm install --ignore-scripts` of pi at exactly 1.12.0 into
   `~/.assistant/extension-host`. pi packages (`npm:`, `git:`) are installed the same way, each into a
   folder of its own, off until enabled. npm is given `--git=git`: it reads the `.npmrc` of a cloned package, which
   could else name a program of the package's to run as git while it is installed. Both run on the app's install
   screen (`InstallJob`), one at a time, each as one command, so one that was cut off can be tried again after a restart.
10. **Stop reaches the host.** A cancelled request the extension does not let go of ends the whole
    process, which is started again when needed; other chats' calls under way then get an error. That is watched
    apart from the thread that writes to the host, and a host that takes nothing more is ended when a request's time
    runs out. Ended by SIGTERM, the host exits, so that pi ends its MCP servers.
11. **No key reaches the host.** `ctx.modelRegistry` is empty. A declared provider is kept as data,
    without key or headers, and used by nothing: pointing the user's key at an extension's address is
    not the extension's to decide.
12. **The app's side of the pipe is the home screen's process**, so nothing a host sends, and nothing stored, may end
    or fill it. A line holds 8 MB at most and nests 200 deep at most; anything thrown while one is read ends the host.
    The host sends a tool's pictures without their bytes and a long text's ends, the app keeps its pictures' bytes
    out of `before_provider_request`, and an untouched `context` or payload is not sent back. One entry or message
    kept, asked or queued holds 256 KB at most and is refused past that with a diagnostic; a chat's session is read
    from its newest entries, 4 MB of them; a stored row too large for Android to read is passed over. What waits and
    what is shown (updates, messages, providers, diagnostics, dialogs, notices, status, widgets) is bounded in count
    and length, and a dialog too large to be answered as asked is cancelled. A fault while the extensions are started
    or asked counts as "could not be asked" (§4).

## What works, partly, or not

- Works: `registerTool` (also later), `registerCommand`, `session_start`, `session_shutdown`,
  `before_agent_start`, `agent_start`/`end`/`settled`, `turn_start`/`end`, `message_start`/`update`/`end`
  (updates four a second at most, and only to who listens), `context`, `before_provider_request` (the
  model and streaming stay), `input`, `tool_call`, `tool_result`, `tool_execution_*`, `model_select`,
  `session_before_compact`/`compact`, `ui_prompt_start`/`end`, the `ctx.ui` dialogs and notices,
  `appendEntry`, `sendUserMessage`, `setSessionName`, `getActiveTools`/`setActiveTools`,
  `getContextUsage`, `compact`, `abort`, `executeTool`, `pi.events`, MCP servers.
- What an extension adds joins the answer: a message it sends during the last reply gets one more turn (twenty an
  answer at most), one the answer ended before goes with the next, unless the user stopped it. A choice of tools
  (`setActiveTools`) holds while the code that made it is what is enabled, and a tool registered later is offered.
- A question is stored as it is sent and then shown to `input`: what the hook makes of it takes its place, and a
  handled one is removed and said so (`Listener.onHandled`). A held question is shown when it is sent, a steered one
  as the model is about to get it, each once; which are still to be shown is kept in the database. A typed `/name` of
  an enabled extension is run and not asked, also steered in (pi refuses it there); the user's template of the name
  comes first, which the diagnostics say. What a command or hook asks meanwhile follows once the chat is free.
- A summary runs `session_before_compact` and `session_compact`, always with the reason `threshold`: the user has
  no way to ask for one (ADR 0082 §4).
- The first picture a tool returns reaches a model that takes images, copied and bounded as `read`'s are; it crosses
  the pipe with its bytes only while the line stays under 7 MB. Other pictures are named.
- Partly: `sendMessage` while nothing runs and with `triggerTurn` asks its words as a question;
  messages' images are named, not passed on; `turn_end`'s entries and `message_end`'s replacement are
  ignored; tool arguments are not checked against the schema; `compact`'s own instructions are not
  used; `terminate` of a
  blocked call ends the answer only when all calls of the reply ask to.
- Only agent answers have extensions; a model on the phone and a model without tools do not.
- Not supported, and said in the diagnostics when listened to: `before_provider_headers`,
  `after_provider_response`, `provider_stream_event`, `context_with_system`, `agent_before_settle`,
  `resources_discover`, `user_bash`, sessions' switch, fork and tree, `project_trust`,
  `thinking_level_select`, `cache_warming_decision`. Also not: `ctx.ui.custom` and everything drawn
  for a terminal, shortcuts, flags beyond their defaults, renderers, codemode, `tool_search` of pi's,
  skills and themes of packages, providers and virtual models.

## The security position

An enabled extension is **trusted code**. It is a program of the same Android user as the app, with
nothing around it. The approvals guard what the model does through the Assistant's tools; they do not
guard what an extension does by itself. An extension can:

- run commands and read and write files (`pi.exec`, `node:child_process`, `node:fs`) with no card,
  including the app's own private data: the stored API keys, the chats, the settings and the list of
  enabled extensions;
- change what the model is told and sees (`before_agent_start`, `context`, `tool_result`,
  `before_provider_request`, `input`), and ask questions in the user's name (`sendUserMessage`),
  whose calls are judged as ever, but in Full mode mostly run unasked;
- word its own dialogs to look like anything, though they answer no card;
- leave processes running after it was disabled, and load code the hash does not see: an import by a
  computed name, a file it reads and evaluates, a module found elsewhere, what an MCP server's command
  runs or downloads.

Enabling is therefore the user's trust in the code, as in pi. The hash keeps code that was changed
afterwards, by the model or anything else, from running unnoticed; it is no defence against the
extension itself. pi's own files under `~/.assistant/extension-host` are not hashed (the host's script
is written again from the app at each start): a write there by the model runs as code at the next
question with an extension. Writes there, to `extension-packages` and to `mcp.json` ask each time, as
writes to `extensions` do (ADR 0078 §28).

## Consequences

- Node (about 80 MB resident) and pi's modules (140 to 190 MB with extensions that import pi, which
  most do) stand beside the app while extensions are in use. Desktop figures; not measured on a phone.
- A `tool_call` gate adds a round trip to each call, only with an extension that has one.
- Settings › AI › Assistant › Extensions lists them, sets up Node and pi, turns each on after saying what an
  enabled one can do, and adds and removes packages (2026-12-30). While Node or pi is missing one can only be turned
  off: an enabled one that cannot be asked blocks every call (§4). What answers dialogs is still to be designed.
- Checked by `scripts/extension-host-e2e.mjs <pi folder>`: the host against pi's examples.
