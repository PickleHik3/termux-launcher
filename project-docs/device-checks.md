# Device checks owed (Agent)

Built, merged, not yet seen on a device, and an agent can drive it over adb: the emulator, or pong
with the developer's go-ahead. An item that needs the developer's hand goes to
`project-docs/developer-checks.md` instead.

**Only the developer adds items.** An agent proposes a check in chat and writes it here only after
the developer says yes to that item (`docs/agents/testing.md`, "Owed checks"). Nothing else puts an
item here: not a plan, a handoff, a review or a wrap-up.

One line per item: date · commit or PR · what to look at · what passes · how (device, route).
Seen items are **deleted**, never ticked; the commit or a bug is the record.

Cleared 2026-12-18: every item was dropped unchecked (the list as it stood is in git at
39df2412c2).

- 2026-12-18 · 3c3fd800f2 (field intake) · Ctrl+V from a hardware keyboard in the drawer search ·
  the clipboard text lands in the query, nothing reaches the terminal behind it · office emulator
  first (`input keycombination KEYCODE_CTRL_LEFT KEYCODE_V` with the drawer search open), then pong
