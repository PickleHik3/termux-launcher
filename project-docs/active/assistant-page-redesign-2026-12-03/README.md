# AI page redesign, build spec (2026-12-03)

The developer approved the redesign on 12-01 and 12-02. It was never specced; this is the spec.
Builders work from this folder only. Names follow `docs/GLOSSARY.md`; under Terl the Assistant is
the **AI page** (ADR 0043, which amends ADR 0022); with Terl off it is the wall's Assistant page.
The same view serves both, so nothing here forks on Terl.

Source design: the canvas "Assistant page redesign" (source files in
`/home/amalvajdan/reports/ai-page-canvas/project/`: Idle, Composing, Conversation, DotFace,
FaceGlyph). Its numbers are frame pixels on a 390 x 844 frame, taken as dp. `Main` and
`MarkStates` are older (12-01) and show the Constellation options; they are not used.

## What changes

A face. The page gets a hero mark, the **Dot face**: a 17x13 LED dot grid that looks at the user,
thinks while a request runs, and goes still at rest. A 9x7 mini of it goes in the header while
composing, beside the "Thinking" status in a conversation, and in the control bar in place of the
sparkle. The rest is the wave-1 page, re-dressed around the face where the canvas says so.

| Part | File | Relation to wave 1 |
|---|---|---|
| Face model and Java port | `01-face-model.md` | new |
| Face view, director, motion rules | `02-face-view-and-motion.md` | new |
| Idle (empty chat) | `03-idle.md` | supersedes 01.1 |
| Composing (typing, dictating) | `04-composing.md` | adds to 02 |
| Conversation | `05-conversation.md` | adds to 01.3 to 01.8 |
| Setting-change card | `06-setting-change-card.md` | re-dresses the card, adds "Not now" |
| Header and bar mini-mark | `07-header-and-bar-mark.md` | changes 01.0 top bar, control bar sparkle |
| Copy | `08-copy.md` | new strings |
| Build order and tests | `09-build-order.md` | |

## Decisions (settled, not reopened here)

1. Hero mark is the **Dot face** (after github.com/smithandrewjohn/kindalive), not Constellation.
   17x13 on the page, 9x7 in the header and bar. Its look is set by **energy** (how open the eyes
   are), **mood** (the mouth's curve) and **attention** (where the pupils look), not one fixed frame
   per state.
2. Codex's generator `~/reports/dotface-anim/gen/dotface.py` is the source of truth (parametric
   face, 8x8 supersampled coverage, LED persistence 24 ms rise / 74 ms fall, spring easing);
   `REPORT.md` has the timings; `FIX-1.md` fixed "pleased" to ^ ^ arcs. We **port the generator to
   Java** as a pure tested model plus a small view. The ~6 MB of baked frames are not shipped. The
   canvas's `FaceGlyph` is a hand-drawn approximation of the same face; where it and the generator
   differ, the generator wins.
3. The mark **holds still at rest**: no continuous repaint. Blinks and glances are short discrete
   animations on a timer that stops when the page is not visible. (Canvas note: "it moves only while
   the Assistant listens, thinks or speaks".)
4. The quick-action tiles are **deferred** whatever the canvas shows: Find an app, Summarize
   clipboard, Ask about this screen, and the 2x2 tile grid and the chip row that hold them. They need
   new assistant tools and reverse wave-1's "no starter prompts". Build the page without them.

## Supersedes and keeps (wave-1 spec, `../assistant-page-wave1-spec/`)

- **Superseded:** 01.1 Empty chat (`03-idle.md`); the top bar's title area (`07`); the settings
  card's look (`06`).
- **Kept as written:** 01.2 to 01.10 states and numbers, 02 composer behaviour, 03 model chip,
  04 no model, 05 Chats list, 06 wall entry, 07 look. Where the canvas disagrees with a kept number
  and no decision above settles it, the wave-1 number stands and the conflict is an open question
  below.
- ADR 0022 and 0043 stand.

## Resolved by the canvas

- Idle: the face sits above the heading (the old question of rail versus face).
- Composing: no hero; a 26 x 20 mini sits in the header before the title (`04`).
- Asleep: the canvas's Asleep state is "No model loaded", so a missing model shows it (`01`, `03`).
- Face accessibility: the glyph is an image labelled "Assistant, <state>", so it is spoken (`08`).
- Face and mini sizes: hero 109 x 83 (dot 5, gap 1.5), mini 26 x 20 (dot 2, gap 1) and 35 x 27
  (dot 3, gap 1) (`02`).
- Setting-change card layout (`06`).
- Reactions: an applied setting lifts the mood, an impossible request lowers it (`06`).

## Dependencies

- A separate branch is fixing the page's **bottom edge against the keyboard and control bar** and
  the **Chats header overlap**. The 12-03 emulator check found: with Terl on, the control bar draws
  over the composer's last 10 px; the composer drops then jumps instead of following the keyboard;
  Chats and New chat titles draw over each other while switching. **This spec does not redo that.**
  Slices that touch `AssistantPageView` layout or `AssistantComposer` geometry start after that
  branch merges.
- Performance rules: `docs/agents/performance.md` (rule 1: at rest, nothing draws).

## Out of scope

Quick-action tiles and chips; new assistant tools; model or chat-store changes; Chats list
redesign; the bottom-edge fix; baked frame assets; a mood or personality setting; sound; a face on
Home or in any other page; the answer actions row (the canvas omits it; wave-1 keeps it).

## Open questions

1. Surfaces. The canvas draws the header, the composer and the dock as separate glass pills on the
   wallpaper, with no page pane. Wave-1 01.0 and ADR 0022 have one glass pane (corner 24) holding
   top bar, thread and composer. Which does the page build? (This spec keeps the pane.)
2. Composer layout. Wave-1: one row, 56 growing to six lines. Canvas Idle: the field on top, a row
   under it with Attach left and a 48 dp accent Dictate right. Composing: field, Dictate 44, Send 48
   accent, accent 1.5 px focus border, no Attach. Conversation: Attach, field, Stop 48. Which?
3. Type scale. Canvas: heading 26/600, header title 17/600, answer 15 at 1.55 line height, your
   message 15 in a 78% bubble tinted from the accent at 24%. Wave-1: heading 28/34, title 18/24
   Medium, answer 16/24, your message 16 in 84% on primaryContainer. Which?
4. Header title. Canvas Idle and Composing say "Assistant" (Composing also drops New chat); a
   conversation shows its chat's title. Wave-1 shows "New chat" until the first answer names it.
5. Model chip. Canvas adds a green status dot, a chevron, and "· on phone" in Idle ("E4B ·
   on phone"); wave-1 03 is the model name with its states. Keep the suffix and dot?
6. Idle subline "Runs on this phone. Nothing leaves it." is true only for an on-device model. Show it
   only then (proposed), or drop it?
7. Recent chats. Canvas shows vertical 56 dp rows (one is drawn). Wave-1 shows the last three as
   152 x 72 cards in a sideways rail. How many rows, and does the rail go? (This spec builds rows,
   three of them.)
8. The "Change a setting" tile works with today's tools (`set_setting`). It is not one of the three
   deferred actions but is part of the tile grid. Keep it out with the rest (proposed)?
9. What does "Not now" do to the card: remove it, or leave it resolved as "Not applied"? New
   behaviour; wave-1 has only Apply and Undo.
10. Waiting status text: canvas "Thinking" beside the mini (`assistant_status_thinking` exists);
    wave-1 01.3 "Working on it". Which?
11. Control bar mark: static ready pose only (proposed), or mirror thinking and answering? Mirroring
    needs the bar to redraw on a timer while a request runs.
12. Long thinking loops: stop after 30 s and hold the pose (proposed), or run until the request ends?
13. Supersample 8x8 as in the generator, or 4x4 to halve the per-frame cost? Decide after the golden
    test and a pong measurement.
