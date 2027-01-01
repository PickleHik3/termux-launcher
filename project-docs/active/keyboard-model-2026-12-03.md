# The keyboard model (2026-12-03)

The developer's decisions from the 12-03 grilling, made against the as-built map in
[`docs/research/keyboard-behaviour-semantics-2026-12-03.md`](../../docs/research/keyboard-behaviour-semantics-2026-12-03.md)
(event ids E*, inconsistencies I*, questions Q*). It replaces the "kept down" state of ADR 0048 section 6 and the
tiling spec (`tiling-wall-2026-11-30.md`, kept-down text).

## One rule: whoever raised the keyboard lowers it

There is one keyboard for every place (Home, every Workspace, every window); Workspaces do not remember their own.

**Raised by you** — a pull-up on the peek card or handle, or a tap on a terminal (a tap, not a scroll):
- stays up through a window closing (whatever comes next: terminal, Wayland or Display app), `exit` in the
  focused terminal, focus moving between windows, a Wayland app in front, a trip to Home, the drawer, screen off
  and on, leaving the launcher and coming back, and a launcher restart;
- goes down only when you lower it: a swipe down or tap on the handle, Back (keyboard first, then the window),
  the keyboard's hide key, or the handle popup's close.

**Raised by something else** — a Wayland text field taking focus, the command palette, the drawer search, the
Appearance editor's fields, a quick-reply or widget field:
- goes down when that thing ends (the field loses focus, including focus moving to another window; the palette or
  search closes), unless you raised it yourself meanwhile.

**Down by you is "away for now"**: a terminal tap (not a scroll) or a Wayland text field taking focus brings it back,
and so does a pull-up on the peek card. There is no lock: nothing keeps it away from terminal taps.
A tap that moves focus to another pane is not such a tap (decided 2026-12-17): it only focuses the pane, so you
can switch panes with the keyboard down; the next tap, on the pane now focused, brings it back.

## Places

- **Workspace → Home → Workspace**: the keyboard slides down with the page change (no snap) and comes back when you
  return, as you left it. What raises it on Home meanwhile (the drawer's search, the palette, a field, your tap on a
  terminal there) only borrows it: it goes down on Home when that closes, when you tap beside the terminal or turn to
  a page without one, and the Workspace still gets it back. One that the Assistant beside a
  Workspace puts down (Send, Back, its chats) comes back with the Workspace as well. The keyboard key and the keyboard's
  handle put it away for good, there and on Home.
- **Drawer**: scrolling the list puts the keyboard down; closing the drawer brings back a keyboard you had raised.
- **Restart**: up or down is remembered across a launcher restart (today a cold start is always up).
- **Screen off, leaving and returning**: exactly as it was, no flash.

## The handle, both styles

- Docked and Floating both carry the minimal grab handle inside the keyboard's glass, and both show the same thin peek
  card at the bottom of the screen when put away.
- Docked: dragging the handle moves the keyboard up and down with the finger; a tap puts it away.
- Floating: dragging the handle moves the keyboard around the screen; a tap puts it away.
- A long press on the handle opens popup pills like the window title bar's capsule: **close** (away for now) and the
  other style (**Floating** while docked, **Docked** while floating).

## Fixes this asks for (from the research)

- E15/I-4: a close with a Wayland or Display window next hides the keyboard (`TilingDesktop.letHostedGo` hands focus
  on only to shells, then `onHomeFloatFocusReleased`, now `PaneHost.onTerminalFocusGivenUp`, hides it).
- E16/I-3: `exit` hides it before a neighbour is chosen.
- I-1: Home-only rules (`mLastWallPage` is HOME for every Workspace) act while a Workspace is in front.
- E23: a field that raised it is forgotten, not lowered, when its window loses focus.
- I-10/I-11: Home arrival snaps it away and the Workspace never gets it back.
- I-12: drawer scroll leaves it down after the drawer closes.
- I-2: the up/down state lives only in the instance-state bundle; a cold start is up.
- I-6/I-7/I-8: kept down goes; `KeyboardHandle.mKeptDown` and its terminal-tap check are replaced by the ownership rule.
- I-9: the glossary's "Keyboard swipe" entry describes a door Workspaces no longer have.

## Floating under Terl (decided later on 12-03)

- Floating is allowed under Terl. This reverses 3332d689b ("under Terl the keyboard is Docked"): the layout wears the
  stored form, and the edit-mode Keyboard card offers Floating again. A Floating keyboard takes no room: Workspace
  windows keep their full height and the card floats over them.
- The Floating card is glass like the Docked keyboard (through the glass service), with the same minimal handle in
  its glass top.

## Mouse mode (decided 12-03)

- In a Linux display's mouse mode, the keyboard the mode brings up is the mode's: leaving mouse mode lowers it, while a
  keyboard you had up before stays (`x11/DisplayTouchpad` raise/lower go through the owner as a named raiser).

## A Home terminal's focus ending (2026-12-15)

The focus owner (`TerminalFocus`) says why a Home terminal's focus ended; the keyboard hears it as one
owner event (`KeyboardOwner.eventFor(cause)`), and the owner's table is the only rule:

- Focus ended and nothing took it (`HOME_TERMINAL_PUT_AWAY`: a tap on Home beside the terminal, a home
  press, edit mode, minimise, the widget's slot gone, the Workspace naming no pane for it): the keyboard
  goes down, whoever raised it, unless Home keeps it up (always on, a restored Float). Down or parked
  already: nothing, and a park is not ended.
- A free Float's page turned away (`HOME_TERMINAL_TURNED_AWAY`): nothing lowers it; it rides out with the
  page and the pager's rest records it.
- A hand-over to another pane (`FOCUS_MOVED`) and a close (`WINDOW_CLOSED`): nobody lowered it; it stays.
- Focus moving to another terminal says nothing to the keyboard.

These are the outcomes the activity's two direct hides gave before the rule moved here. A render no
longer moves focus (`TilingDesktop` follows the stack's pane only when it changes), so a release
reaches this table only with its cause. Only a keyboard that shows (`isVisible()`) is lowered:
one still rising or a field's system keyboard is left as it was; a slide's preview, which the owner was never told of, is lowered directly.
