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

- 2026-12-22 · 5a56981259 (drawer categories) · the categories' AI paths against a real model:
  Suggest categories by the online route, Fill with matching apps, the re-sort after a delete and
  after kept suggestions, and the "Add an AI category?" offer on an install from before AI with
  Claude or ChatGPT installed and one of them filed under Work & School in app-categories.conf ·
  passes when each review lists sensible changes and moves, Add puts exactly the named apps in AI,
  nothing moves an app placed by hand, and Home never crashes; also judge Gemma 4 E2B and E4B's
  suggestions as evidence for the on-device gate (decision 8 in the design note), which only a
  test on pong opens · omen emulator (tl16) with
  `litert-lm serve` on omencachy's GPU, reached through the Custom provider at `10.0.2.2`.
