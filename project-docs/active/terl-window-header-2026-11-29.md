# Terl window header (2026-11-29)

The developer's design for every Terl window's header is
[terl-window-header-spec-2026-11-29.html](terl-window-header-spec-2026-11-29.html) ("Adaptive glass
terminal tabs", v1.0). Build it as written, with these decisions:

- **Height:** the spec's 56dp header (36dp capsule, 48dp touch row) on every window, single ones included.
- **Every kind:** Linux app windows, the Display and other non-terminal windows get the same header; their
  capsule shows the app's name instead of a folder, and they can join tab groups like terminals.
- **Label:** a terminal tab shows the running program's title while a program runs (the session title it
  sets), and the folder (spec section 04) at the shell prompt. Collisions follow section 04.
- **Hold a tab:** lifts that one tab, at any time (no navigation mode). Drops follow the spec's section 05,
  mapped onto Auto: a header or a window's centre = group (at the insertion marker, or appended), the
  marked edge zones = beside (detach).
- **Grip:** the header's free space carries a faint matrix of dots, a drag surface. Holding the dots lifts
  the whole window (a group with all its tabs); the dots brighten while a drag is active.
- **Window buttons**, right-aligned: Minimize (hides the window, its mark stays dimmed in the bar; a tap
  brings it back), Maximize (fills the Workspace, a second tap restores the layout), Close (an idle shell
  closes at once, a running program asks first; on a group it closes the shown tab).
- **Narrow:** below the width where tabs, dots and three buttons fit, the buttons fold into one ⋯ that opens
  the window menu (Minimize, Maximize, Close and the existing items).
- **Overflow:** the spec's scrolling strip replaces the "+N" chip.

After the first pong round (2026-11-29):

- **Padding and corners:** one 10dp padding above the capsules, before the first and after the last
  control (the 56dp header keeps its 36dp capsule and 48dp touch row). Every capsule's corner is the
  window's resolved corner less that padding (concentric), at least 4dp, at most half the capsule.
- **Tabs:** while every tab keeps the expanded width (n·88 + (n−1)·4 dp) they all expand equally; the
  grip's least room yields to them. The shown tab is never wider than its room.
- **Maximize** stands on the header and in the window menu only where maximising would change the
  window's bounds; a maximised window always shows Restore.
- **Minimize** on a tab group minimises the whole group; any of its marks brings back the same tabs,
  order, shown tab and width.
- **Touch:** each control presses only on its own 48dp square, the grip on its drawn dots padded towards
  48dp, a tab on its capsule; the inset and the gaps take nothing.
