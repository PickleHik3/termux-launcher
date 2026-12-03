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

**Amended 12-03, the bot (`10-bot.md`):** on the page, the face is now a **bot** in a fixed band
at the top, looking down at the chat: Kindalive's 36x30 LED face, driven by Kindalive's
neurochemical mood model. The 17x13 hero, the header mini and the mini beside "Thinking" leave the
page. The control bar's 9x7 mark and its behaviour stay as built (`07`). Where a sheet below and
`10` differ, `10` wins.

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
| The bot: mood model, face, band, interpreter | `10-bot.md` | new 12-03; replaces the page's Dot face |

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
Amended 12-03: the mood model is in scope (`10`), still with no mood or personality setting; the
remote send gate (`09`, K0) is the one model-status change, a bug fix.

## Decided 12-03 (the developer, and calls made with them)

1. Surfaces: one glass pane holding top bar, thread and composer, as ADR 0022 and wave-1 01.0 have
   it; not the canvas's separate pills.
2.-5., 7. Where the canvas and wave-1 differ, the canvas wins: the composer per screen as the canvas
   draws it, the canvas's type scale, "Assistant" as the title in Idle and Composing (a
   conversation shows its chat's title), the model chip's status dot, chevron and "· on phone",
   and recent chats as vertical 56 dp rows (three), replacing the card rail.
6. "Runs on this phone. Nothing leaves it." shows only while the chosen model runs on the phone.
8. "Change a setting" stays out with the other tiles.
9. "Not now" leaves the card resolved as "Not applied", kept in the thread like an Undo.
10. The waiting status says "Thinking" (the canvas; `assistant_status_thinking`).
11. The control bar mark mirrors the face while a request runs and holds still otherwise (`07`).
12. Thinking stops animating after 30 s and holds its pose; the bar mark holds with it.
13. Start at 8x8 supersampling so the golden test matches the generator; drop to 4x4 only if pong
    shows a per-frame cost and the two look the same side by side.

## Decided 12-03, the bot (the developer; `10`)

The developer saw the Dot faces beside the Thinking indicator and wanted instead a bot above the
chat, near the top, looking down, like Kindalive in the top half of the screen, with predefined
emotions for on-device AI, Kindalive adopted and credited if its licence allows (it does: MIT).

14. **Placement**: a fixed top band, about 40% of the page (header plus band), in every state,
    the bot looking down at the chat; the thread scrolls below it. Replaces sheet 05's mini beside
    Thinking and sheet 03's Idle hero.
15. **Keyboard up** (Composing, or typing a follow-up): the bot stays in its band at about half
    size, watching the field; it does not go into the header.
16. **Look**: Kindalive's face ported: 12 FACS-named muscles drawn as eye, brow and mouth shapes on
    a 36x30 LED dot grid. The 17x13 hero and the header mini leave the page; the control bar keeps
    its 9x7 mark and its behaviour.
17. **Emotions**: built as a full feature, Kindalive's route: a model reads each message into
    chemical impulses, the engine integrates them, emotions and muscles are projections of the
    chemistry. It runs through the app's remote backend (OpenAI-compatible; the developer's
    NanoGPT key fits the Custom preset). The mood now comes from the Assistant's own reply, with a
    tag at the end (18); on-device models are no longer gated off.

18. **12-03: Dot colour is the app accent.** Lit dots take the scheme's accent and unlit dots a
    faint ink, as the bar mark does; no per-emotion tint.
19. **12-03: Mood source is the same reply, with a tag at the end.** One request per message, as
    Kindalive does; the answer's last line is a short hidden mood tag
    (`[[mood: happiness 0.6, calm 0.3]]`, one or two of Kindalive's eight words with a strength)
    that the app strips before showing or storing the text and expands to chemical impulses. It
    works for external and on-device models alike (a model known to break with it is skipped by id).
    A missing tag leaves only the impulses from app events; the word list is dropped. Replaces the
    separate mood request and its gate (`10`, "The mood tag").
20. **12-03: Talking, while text arrives.** The mouth flaps gently while the answer streams and
    stops the moment it ends (`10`, "Speaking").
21. **12-03: Mood memory only while it runs.** In memory, fades to calm over minutes, starts calm
    after a restart, nothing persisted. The fixed top band of about 40% and keeping it with the
    keyboard up stand; header plus band leaves about 55% of the pane for reading, a watch on pong.

Supersedes for the page: 13 (the bot samples 4 x 4 per dot, `10`; 8 x 8 stays for the bar mark's
model) and the page half of 11 and 12 (the bar keeps both; the bot's waiting glances also stop at
30 s). `02`'s idle blinks and glances on a timer no longer run anywhere: the bot blinks only on
events, and the director has no page view to be active for.

## Open questions

The bot's, with recommendations, are in `10`, "Open": the size cap, the step between band sizes at
keyboard up and down, landscape.
