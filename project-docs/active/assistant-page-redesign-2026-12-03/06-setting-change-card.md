# 06 Setting-change card

The card is built by `SettingsCard` / `AssistantCards` and drawn through `AssistantThreadAdapter`.
Its behaviour is kept: the changes it offers with one Apply for all, Undo after applying ("Changed
since you applied it" when the setting moved), links into Settings rows for settings the Assistant
may not change itself, and "No matching setting" with Search Settings. Nothing here is the model's
text; the app builds it from checked values. Strings keep their current keys (`assistant_card_*`).

## What this redesign adds

The canvas shows a setting-change card. It could not be read (README), so **its layout is not
specified here**; the first UI slice compares the current card to the canvas and lists the
differences under a new open question before changing anything. Settings pages are fragile: keep the
footprint to the card's own files.

The face adds two reactions, both through `FaceDirector.react`:

| Event | Face |
|---|---|
| Apply succeeds | `PLEASED` (^ ^ arcs, 1.67 s) then back to `READY` |
| Undo | none |
| No matching setting card appears | `UNSURE` (1.85 s) then `READY` |
| Apply fails or the setting changed under it | `UNSURE` |

`PLEASED` and `UNSURE` are the only places these reactions are used besides the error in `05`.
The reaction plays on the header mini; the hero is not on screen once a card exists.

## Hit every surface

Card on a light pane and a dark pane; glass and Solid; the card's own surface follows the page
palette (`AssistantInk`), never system roles; large font scale (single-line ellipsized labels,
`minWidth=0` as in AGENTS.md density rule).

## Code

`AssistantThreadAdapter.Actions.applyCard` and `undoCard` already reach the controller;
`AssistantPageController.applyCard` calls `director.react(PLEASED)` on success. `AssistantCards`
and `SettingsCard` are unchanged by the face.

## Tests

`FaceStateMapperTest` cases for apply success, apply failure, no-match. `AssistantCardStateTest`
and `AssistantCardFactsTest` stay green unchanged.
