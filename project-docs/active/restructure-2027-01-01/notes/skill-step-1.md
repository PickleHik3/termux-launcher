# Step 1 of the `pre-merge-review` skill, proposed

The skill is the developer's own (`~/.claude/skills/pre-merge-review/SKILL.md`), outside this repository, so step 0.0
did not edit it. Its step 1 (as of 1 January 2027) lets one sentence decide the look: "On <screen>, the user now sees
___ instead of ___." Its first case, nothing to fill in, rests on tests alone, and its second looks at the one page
that was meant to change. Neither sees a page that changed by accident. One more case, between those two:

>    - **Nothing should look different, but the edit reaches code that draws a screen** (a class cut in two, a host out
>      of the activity, a shared style, size or string): compare by machine where the project can. In termux-launcher
>      `SLOT=<emulator> scripts/app-driver.sh compare` takes 14 minutes, 29 when the base has no pictures yet, with no
>      turn of yours in between.
>      - **No picture differs:** the look is done. Don't open those screens again.
>      - **Some differ:** look at those pairs only. Each is a fault to fix, or what the branch meant to change.
>      - **It fails before it compares:** that is a failed check, not a reason to look by hand instead.
>
>      A file moved and nothing else, docs and scripts stay with the case above: no device.

In "One still card or page looks different" one sentence is added at the end:

>      A change to something many pages share is compared as in the case above, and only the pairs it names are looked at.

In step 3, "the paths of the final pictures" gets: "or the line the comparison ended with, and the pairs that differ".

The comparison does not see what moves, a gesture, sound and touch feedback, real blur and frame times on a phone, or a
screen outside its tour (the pages inside Settings, dialogs, the assistant). The skill's other cases stay as they are
for those.
