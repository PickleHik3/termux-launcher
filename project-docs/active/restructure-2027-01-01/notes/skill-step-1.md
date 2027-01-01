# Step 1 of the `pre-merge-review` skill, proposed

The skill is the developer's own (`~/.claude/skills/pre-merge-review/SKILL.md`), outside this repository, so step 0.0
did not edit it. Today its step 1 has the agent open each screen in each state and look at every picture. Where the
project can compare pictures by machine, this would stand in front of the list in step 1:

> 1. **Try it as its user.**
>    - **Compare first.** When the project has a picture comparison (`SLOT=<emulator> scripts/app-driver.sh compare` in
>      termux-launcher), run it before anything else. It walks the same screens on the base build and on this branch, in
>      light, dark, large text and turned, with no turn of yours in between.
>      - **No picture differs:** the looks of those screens are checked. Don't open, photograph or look at them again.
>      - **Some differ:** look at those pairs only. Each is either what the branch meant to change, and then goes to the
>        reviewer as the final picture, or a fault to fix.
>      - **It fails** before it compares: that is a failed check, not a reason to look by hand instead.
>    - **Paths.** What no picture of a resting screen shows, and only what this change can reach: turned and back with
>      the state kept, nothing / one / many / two alike, cancel, Back and Undo, a second visit, a restart.
>    - **Looks.** Only for a screen the comparison does not visit, or one that is new.

**Siblings**, **Checks** and **Order** stay as they are. In step 3, "the paths of the final pictures" becomes "the line
the comparison ended with, and the pairs that differ".

What the comparison does not see: anything that moves, a gesture, sound and touch feedback, real blur and frame times on
a phone, and every screen outside its tour (the pages inside Settings, dialogs, the assistant). A change to one of
those still needs its own look.
