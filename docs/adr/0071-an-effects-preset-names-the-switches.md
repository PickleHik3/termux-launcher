---
status: accepted
date: 2026-12-24
---

# An effects preset names where the switches stand, and never locks one

Low memory preset was a mode over the other settings: while it was on, the glass switches went grey,
and a weak phone was put in it at the first launch. The developer turned both down. Nothing a person
can choose is taken from them, on any phone, and an update never moves anyone's settings.

1. **A preset is a name.** Low memory, Balanced and Full are three columns over the effects' own
   switches (`EffectsPreset.Effect`). Picking one writes the switches; the Effects row reads its name
   back from them, and shows none for the user's own mix. No level is stored.
2. **No row goes grey.** A switch shows what is on in fact, so Glass refraction and Live blur read off
   under Reduce idle activity. Turning one on by hand first turns off what kept it out,
   whether by its row, `launcherctl` or the Assistant (`ChangedByHand`). A settings file writes only
   the lines it has. What the glass still waits for, such as a wallpaper set in the launcher,
   is said in the row's line.
3. **An update writes nothing.** There is no migration: the row names what is already stored. A
   changed default would reach people who never chose, so a pick is stored even where it equals the
   default.
4. **Low memory keeps a record** of each key it changed, with what it held and what it wrote. Leaving
   it restores the keys that still hold what it wrote; what was changed by hand since stays. The Look
   goes back whole or not at all. An older build's record lacks what it wrote, but that never varied, so a
   change made by hand is still told apart; its Look counts as changed once another one is worn.
5. **The first launch starts gently.** A phone with 8 GB or more and a strong GPU (`DeviceTier`)
   starts on Full. Any other starts on Balanced. Nobody is started on Low memory. Setup's last page
   asked for the choice at first; the developer took the question off it on 2026-12-25, and Settings
   has it.

A new glass, battery or motion setting gets a line in the table, or a reason in `EffectsPresetTest`
why it has none. The Settings rows make room for a switch; `launcherctl config set` and a settings
file write the one setting they name.
