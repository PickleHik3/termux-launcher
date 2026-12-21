---
status: accepted
date: 2026-12-20
amends: docs/agents/performance.md (a store's budget is its figure on the phone's memory tier)
---

# The launcher judges memory pressure itself, and every pixel store's budget follows the phone's tier

The trims were written for Android's memory warnings. Android 14 (API 34) stopped sending
`TRIM_MEMORY_RUNNING_MODERATE`, `RUNNING_LOW`, `RUNNING_CRITICAL`, `MODERATE` and `COMPLETE`. Only
`UI_HIDDEN` and `BACKGROUND` still arrive, and per the reference page the running levels come back
in API 38 with a new meaning: pressure against the app's own limit. So on a current phone nothing
trimmed while the launcher was in front, which is where a home app spends most of its time. The
stored blur frames (cleared only at `MODERATE`) were never trimmed at all. Measured on pong
(Android 16, 2026-12-20), a process up for 30 h held 268 MB and 21 MB of GPU memory with the screen
off, against 172 MB fresh. Every pixel store also set its own size: some by the phone's RAM
(terminal images, icons, the page-picture pool), some fixed (stored blur frames 72 MB, Layered photo
pictures 24 MB).

We decided, with the developer (2026-12-20):

1. **One memory budget** (`app/memory/MemoryBudget`) gives every store that holds pixels its budget
   and the signal to let go: stored blur frames, Live glass and page pictures, window pictures, the
   terminal's animated images, icons, and Layered photo pictures.
2. **A memory tier per phone.** LOW is a low-RAM phone or 4 GB and under (half of every budget), MID
   is above 4 GB to 6 GB (three quarters), and HIGH is above 6 GB (the budgets as written). A store
   that already sizes itself by the phone takes only the step-down (3).
3. **A step-down after a kill.** When Android's exit records (API 30+) show that the launcher's own
   process was killed for low memory, the launcher starts one tier lower and steps back up 3 days
   after the last such kill. The AI runtime's and Linux windows' processes never count. A kill while
   an AI model was resident is put down to the model, which has its own budget (`TaiLoadBudget`):
   `:tai_runtime` logs its resident spans (`TaiResidentLog`) for the launcher to read.
4. **On Android 14+, the launcher reads free memory itself**, at quiet moments only: a place at rest
   (at most every 5 s) and the window back in front. It trims ahead of the system:
   - below 2× the system's threshold, the first step;
   - below 1.5×, the second;
   - below 1.2×, or when the system calls memory low, the last.

   What was let go stays let go until memory is above 2.4×. Each step reaches the stores as the
   running level of the same meaning, so a store reads one number on any release.
5. **The steps let go cheapest first; what shows goes last.**
   - **FAR:** views and pictures neither on screen nor one gesture away, and blur amounts no glass
     shows.
   - **NEIGHBOURS:** the neighbours' views and window pictures, and the frozen page pictures.
     Animated terminal images pause on the frame they show.
   - **FRONT_ONLY:** only what is on screen is kept. Live glass falls back to the stored frame, and a
     Linux window on its own layer goes back to its view.
6. **Nothing extra at screen off or an app switch.** What `UI_HIDDEN` and `BACKGROUND` already let
   go stays as it was.
7. **Silent.** Tier, counted kills and step changes go to the log, never to the screen.

Considered:
- A screen-off release: the developer declined it.
- A timer that reads memory: rejected, because no continuous work runs (performance.md).
- Counting every kill: rejected, because the model's kills would shrink the launcher's glass for
  days.
