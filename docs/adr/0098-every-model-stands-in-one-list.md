---
status: accepted
date: 2026-12-31
---

# Every model stands in one list, an agent's too

The card at the model's name had two lists: an agent a row ([ADR 0094](0094-the-user-talks-with-a-coding-agent-and-signs-in-from-the-page.md)),
and under them the models of the online service and the phone. Which model an agent answered with was its own default, and
could only be changed in a terminal.

The developer chose on 2026-12-31: one list; each model that comes with a sign-in to Claude Code, Codex, OpenCode or pi in a
row of its own; a glyph at the end of each row for where it comes from: the agent's own mark, a key for the online service, a
phone for the phone's own, in place of the word "Local".

## Decision

1. **The agent says its models** (`AgentModels`), in the mode it has for programs like this one, and no model is asked
   anything: Claude Code as it begins its `stream-json`, Codex by `model/list`, OpenCode by `opencode models --verbose`, pi by
   `get_available_models`. The launcher has no list of its own that would be old in a month. Claude Code runs none of the user's
   hooks and MCP servers for this; pi keeps the user's extensions, which may bring models.
2. **Asked only when the user opens the list**, one agent after the other, and at most every ten minutes: each is a program
   as large as the launcher. What it said is kept (`AgentModelLists`), so the list is whole at once and changes behind that. After
   a sign-in the agent is asked again.
3. **An agent has one row for itself** while it is not signed in, has not said its models yet, or has none. Its own default
   has no row; who had an agent picked before this decision keeps that default, and its row, until they pick a model.
4. **The one in use stands first, then the five used last**, wherever they come from; then the agents' models in each agent's
   order, the phone's two, and the service's list, which may have hundreds. This replaces 0094's point 1 on the order.
5. **A chat stays with its agent and may change the model.** Another model of the same agent answers from the next message on,
   in the same conversation: the program is started again with it, and the real ones go on with what was said. A model from elsewhere opens a new chat, as 0094 has it.
6. **How hard the model thinks is chosen over the list**, in the words of the model in use: each says its own levels. "Default"
   is the agent's own choice, also in a chat that had a level: Claude Code and Codex go back to theirs when they are told
   none (measured with the real ones, 2026-12-31), OpenCode is told `default`, and pi, which has no word for it and keeps the
   last level, is told the one its settings name. (The user's settings: a level in a project's own `.pi/settings.json` counts
   for a chat's first message only, as pi's rules of trust say whether it reads that file.) A level goes along to another
   model that knows the word. For the online service it is the Assistant's
   setting "Thinking", the same one; the phone's models have none. The name at the text field says the level with the model.
7. **The search is at the foot of the card**, next to the thumb and the keyboard. It finds by name, by id and by where a model comes from.
   While it is typed into, the list is all the card has.
8. **The agents' marks** are used only to say which agent a model comes from. This replaces 0091's "without logos".
