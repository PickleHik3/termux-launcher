---
status: accepted
date: 2026-12-31
---

# A separate terminal is an activity of its own

Glossary: **Separate terminal**, **Open terminals**, **Shell reports**. Amends ADR 0037 §1.

Every terminal stood in the launcher, and the launcher is one activity: on Android one card in
Recents, or none when it is the home screen, and never half of a split screen beside another app.
Discussion #509 asks for that half, on a foldable, for a session that is already running. The
developer asked for it to open from a widget in any launcher and from a hold on the app's icon.

## Decision

1. A **separate terminal** is `SeparateTerminalActivity`: one shell, a row of the keys a phone's
   keyboard lacks, and Android's keyboard. Each has its own task, so its own card in Recents and its
   own half of a split screen. It is not a small launcher: no Workspaces, glass, wallpaper or
   in-app keyboard.
2. A shell stands in one place: a pane or a separate terminal, never both. `SeparateTerminals` says
   which shells stand in one. Taking a pane out closes the pane and leaves its shell running.
3. Only its card, swiped away, or its shell closes it; Back leaves it in Recents. When the card goes,
   a shell that came out of a pane goes back to one, and so does one at work. A shell that was opened
   there and only waits at its prompt ends.
4. It comes to the front only when the user asks for that shell: a widget row, a tapped notification or
   notice, the Assistant's "go to". The launcher picks a current shell by itself each time it comes
   back, and that never brings a separate terminal forward.
5. The ways in are the app icon's menu, the **Open terminals** widget and the action
   `pane.separate`. The widget is an Android one, so that every launcher can show it.
   In the icon's menu the entry is the last: Android's own launcher shows four, and with the
   Assistant's there are five. Any other place for it would push out **Settings** or **Failsafe**,
   which people have today. So that launcher leaves it out while the Assistant has its page.

## Considered options

- *A second launcher activity in split screen.* It works without new code since ADR 0095, but brings
  the whole launcher along, and as the home app it has no card in Recents to split from.
- *Show the shell in both places.* A shell has one size: the smaller of the two would cut the other.
- *End every shell with its card*, as other apps do. A build started there would die with a swipe
  meant to tidy Recents.
- *The name "pop out".* `pane.pop_out` already floats a pane over every Workspace.

## Consequences

- A shell's screen need not be the launcher: what a terminal view needs (its look, its
  bell, the clipboard question) stands in classes that take a context, used by both.
- After Android has stopped the app, a card opens a new shell in the folder the old one was in. The
  old one is gone, as every shell is then.
- `shortcuts.xml` names the app's package; an edition with another one changes it there as well.
