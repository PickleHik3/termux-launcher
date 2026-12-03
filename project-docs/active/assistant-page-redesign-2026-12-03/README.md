# AI page redesign, build spec (2026-12-03)

The developer approved the redesign on 12-01 and 12-02. It was never specced; this is the spec.
Builders work from this folder only. Names follow `docs/GLOSSARY.md`; under Terl the Assistant is
the **AI page** (ADR 0043, which amends ADR 0022); with Terl off it is the wall's Assistant page.
The same view serves both, so nothing here forks on Terl.

## What changes

A face. The page gets a hero mark, the **Dot face**: a 17x13 LED dot grid that looks at the user,
thinks while a request runs, and goes still at rest. A 9x7 mini of it goes in the page header and
replaces the sparkle in the control bar. Everything else is the wave-1 page, re-dressed around the
face.

| Part | File | Relation to wave 1 |
|---|---|---|
| Face model and Java port | `01-face-model.md` | new |
| Face view, director, motion rules | `02-face-view-and-motion.md` | new |
| Idle (empty chat) | `03-idle.md` | supersedes 01.1 |
| Composing (typing, dictating) | `04-composing.md` | adds to 02 |
| Conversation | `05-conversation.md` | adds to 01.3 to 01.8 |
| Setting-change card | `06-setting-change-card.md` | keeps behaviour, adds reactions |
| Header and bar mini-mark | `07-header-and-bar-mark.md` | changes 01.0 top bar, control bar sparkle |
| Copy | `08-copy.md` | new strings |
| Build order and tests | `09-build-order.md` | |

## Decisions (settled, not reopened here)

1. Hero mark is the **Dot face** (after github.com/smithandrewjohn/kindalive), not Constellation.
   17x13 on the page, 9x7 in the header and bar. Its look is set by **energy, mood and attention**
   values, not one fixed frame per state.
2. Codex's generator `~/reports/dotface-anim/gen/dotface.py` is the source of truth (parametric
   face, 8x8 supersampled coverage, LED persistence 24 ms rise / 74 ms fall, spring easing);
   `REPORT.md` has the timings; `FIX-1.md` fixed "pleased" to ^ ^ arcs. We **port the generator to
   Java** as a pure tested model plus a small view. The ~6 MB of baked frames are not shipped.
3. The mark **holds still at rest**: no continuous repaint. Blinks and glances are short discrete
   animations on a timer that stops when the page is not visible.
4. The quick-action tiles (Find an app, Summarize clipboard, Ask about this screen) are
   **deferred** until the AI implementation is refined. Build the page without them. They would
   need new assistant tools (today it has only `set_setting` and `ask_user`) and they reverse
   wave-1's "no starter prompts".

## Supersedes and keeps (wave-1 spec, `../assistant-page-wave1-spec/`)

- **Superseded:** 01.1 Empty chat (see `03-idle.md`, subject to open question 1); the top bar's
  title area (`07`).
- **Kept as written:** 01.2 to 01.10 states and numbers, 02 composer sizes (56 growing to six
  lines, corner 28), 03 model chip, 04 no model, 05 Chats list, 06 wall entry, 07 look (glass
  pane, Solid when glass is off). Where a file here says "adds", it adds to those sheets.
- ADR 0022 and 0043 stand.

## Dependencies

- A separate branch is fixing the page's **bottom edge against the keyboard and control bar** and
  the **Chats header overlap**. The 12-03 emulator check found: with Terl on, the control bar draws
  over the composer's last 10 px; the composer drops then jumps instead of following the keyboard;
  Chats and New chat titles draw over each other while switching. **This spec does not redo that.**
  Slices that touch `AssistantPageView` layout or `AssistantComposer` geometry start after that
  branch merges.
- Performance rules: `docs/agents/performance.md` (rule 1: at rest, nothing draws).

## Out of scope

Quick-action tiles; new assistant tools; model or chat-store changes; Chats list redesign; the
bottom-edge fix; baked frame assets; a mood or personality setting; sound; a face on Home or in
any other page.

## Could not be read

The design canvas (https://claude.ai/artifact/1si2oP68YrvRqVWkX99yn3) answered "not found" to the
artifact reader in the session that wrote this spec. Idle, Composing, Conversation and the
setting-change card are therefore specified from the decisions above, the wave-1 spec, the current
code and the animation report, **not from the canvas's pixels**. Every number marked *proposed* is
mine and must be checked against the canvas by whoever briefs the first UI slice; any mismatch goes
back to the developer.

## Open questions

1. Idle: does the face replace the Recent chats rail, or sit above it? Wave-1 01.1 shows the rail
   (last three chats); the canvas was unreadable. Default built: face above the heading, rail kept
   below it.
2. Composing: does the hero shrink to the 9x7 header mark when the keyboard rises, or stay hero?
   Default: hero hides and the header mini shows, because the keyboard leaves about 300 dp.
3. Control bar mark: static ready pose only (proposed), or does it mirror thinking and answering?
   Mirroring needs the bar to redraw on a timer while a request runs.
4. Long thinking loops: stop the thinking loop after 30 s and hold the pose (proposed), or run
   until the request ends?
5. "Asleep" when no model is installed or loaded (wave-1 04 No model): proposed, but it can read
   as "broken"; confirm.
6. Supersample 8x8 as in the generator, or 4x4 to halve the per-frame cost? Decide after the
   golden test shows whether the difference is visible at 17x13.
7. Face accessibility: a spoken state ("Assistant, thinking") on the face, or hide the face from
   accessibility because the status line already says it?
