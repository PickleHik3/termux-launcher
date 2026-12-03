# In-app keyboard: shown/hidden semantics as built (2026-12-03)

Research note, not a decision. Read from the code at 477baa6bc (v2-redesign), ADR 0048 and
`project-docs/active/tiling-wall-2026-11-30.md`. Line numbers are at that commit; the main checkout
moves, so re-grep a name if a number is off. "Under Terl" = the tiling desktop is on (`mTilingDesktop != null`).
Paths are under `app/src/main/java/com/termux/app/` unless they start with `docs/` or `project-docs/`.
`TA` = `TermuxActivity.java`; `TD` = `tiling/desktop/TilingDesktop.java`; `TPC` = `terminal/TerminalPaneController.java`;
`KB` = `terminal/inappkeyboard/TermuxInAppKeyboard.java`.

Not verified on a device. The phone's motion log (`launcherctl motion-log dump`) no longer holds the
scenario (the ring buffer showed only Home-page lines, t=773196306..773212062, no Workspace events).
Line numbers marked `~` are approximate (read from a nearby block, not re-checked).

## 1. The state model

**There is one keyboard, not one per Workspace.** Under Terl the keyboard is one object for every
place: `controlbar/TerlKeyboardRest.java:5` ("The keyboard is one for every place"); the desktop only
*reads* it (`TD:3797` `setKeyboardUp`, wired at `TA:39808` as `isInAppKeyboardShown() || isImeVisible()`) and
lays windows out for the room with it down, the focused window taking what it leaves (`TD:4151-4158`, ADR 0048 section 6).

| What | Where it lives | Owner | Persisted? |
|---|---|---|---|
| Up or down now | `KB` `mVisible` (`KB:357` `isVisible()` = enabled and visible and no external field; `KB:365` `isHeadingUp()` follows a move in flight) | `TermuxInAppKeyboard`, driven by `show`/`hide` (`KB:634`, `KB:725`) | Only in the instance-state bundle (`KB:487-491`, restored `KB:393-394`); a cold start with no bundle starts **up** (`KB:395-398`). Not in prefs. |
| Turned off (Settings / hide key) | prefs `isKeyboardTurnedOff` | `KB:752-766` `setTurnedOff` | Yes (prefs). Off: nothing raises it except a person (`KB:640`). |
| Kept down (pill) | `KeyboardHandle.mKeptDown` (`controlbar/KeyboardHandle.java:83,205-217`), mirrored into `KB:625` `setKeptDown` | the handle's swipe/tap only (`TA:41326`, `TA:30695`) | **No**, memory only: "or the launcher restarts" (class doc `KeyboardHandle.java:15-19`). Read in exactly one place: a tap on a terminal (`terminal/TermuxTerminalViewClient.java:362`). |
| Per-place memory (v1 wall) | `PlaceLayoutStore.setKeyboardOpen(place, up)` / `wasKeyboardOpen` | `TA:29855-29870` `rememberPlaceKeyboard`; applied at settle by `TA:28422` `applyPlaceKeyboard` -> `restWantsKeyboard` (`TA:1236`) -> `PlaceKeyboard.keyboardOnEnter` (`place/PlaceKeyboard.java:25`) | Yes (prefs). Written at settle, at `onStop` (`TA:12381-12384`), at Back (`TA:24258`, `TA:32442`). |
| Per Home page memory | `PlaceLayoutStore.wasHomePageKeyboardOpen(page)` | `TA:29950` `rememberHomePageKeyboard`; up only where the page holds a terminal (`PlaceKeyboard.homePageKeyboardUp`) | Yes (prefs) |
| Home "always on" | Home layout's keyboard element | `isHomeKeyboardAlwaysOn()` | Yes (layout) |
| Typing owner | `TypingClaim.owner(...)` (`terminal/inappkeyboard/TypingClaim.java`) | `TA:25578` `restoreInAppKeyboardTypingClaim` | No (derived each time) |
| A Linux window's text field "raised it" | `LinuxTextFieldPolicy.raised` (`wayland/LinuxTextFieldPolicy.java`) | `wayland/LinuxWindowsController.java:421,2512` | No |
| Palette "raised it" | `TerminalCommandPaletteController.mRaisedKeyboard` (`terminal/TerminalCommandPaletteController.java:345`) | the palette | No |
| Drawer "raised it" | `SheetsController` drawer-raised flag and "claimed" flag (`chrome/sheets/SheetsController.java:~425-450`) | the drawer | No |

**Per Workspace, window, bay: nothing.** Per-place memory belongs to the v1 wall (`PageKind` Home, Terminal, Display,
Assistant). Under Terl "the wall is Home's pages alone" (`TA:24220`, `TA:30821`, `wall/PaneWallController.java:466`), so
`mLastWallPage` is HOME for every Workspace and several Home-only rules fire while a Workspace is in front (I-1).
ADR 0048 section 6 and the tiling spec (`project-docs/active/tiling-wall-2026-11-30.md:144-156`) state the intended model:
one keyboard; windows keep their places and the focused one takes the room; one "kept down" state "for the whole
Workspace area ... across windows, bays and Workspaces".

**Which keyboard types.** The launcher's in-app keyboard, or the phone's (system IME, taken through `TA:12168`
`onSystemImeRequested` -> `SystemImeRide` hold, 1.5 s backstop `place/SystemImeRide.java:30`), or a hardware keyboard
(`KB:321` `yieldsToHardwareKeyboard`). The handle and peek card stand only for a docked in-app keyboard with no
hardware or phone keyboard (`TA:41501-41507` `keyboardHandleAppliesNow`, `controlbar/KeyboardHandle.java:~198`).

**How a show/hide moves.** `KeyboardMoveRoute` (`terminal/inappkeyboard/KeyboardMoveRoute.java:27-59`): MOVE (the one
move, #490, `controlbar/KeyboardMove`, 300 ms up / 250 ms down per `launcher/drawer/AppDrawerController.java:415`) for
TERMINAL_TAP, KEYBOARD_ACTION, TOOL, FOCUS, TEXT_ENTRY, DRAWER_SEARCH shows and KEYBOARD_ACTION, USER_EVENT, TOOL, FOCUS,
DRAWER_SEARCH hides. INSTANT for FIRST_ENABLE, HEIGHT_ADJUSTMENT, WALL_PAGE, PREFERENCE_DISABLED, DESTROYED,
HARDWARE_KEYBOARD, and for everything under reduced motion or a Floating keyboard. A MOVE can also be refused by
`KeyboardTravelGate` (crossing, drawer, editor, room not settled, display routes ...: `terminal/inappkeyboard/KeyboardTravelGate.java:26-52`)
and then lands instantly (`TA:30500-30515` logs `kbd-move-refused`). The window arrangement follows the move (`TD:3814-3847`).

## 2. Event table

"Animated" = the one move (KeyboardMove). "Instant" = no move.

| # | Event | Effect on keyboard | Animated? | Source |
|---|---|---|---|---|
| E1 | Tap in a terminal pane | Raises it (TERMINAL_TAP) **unless kept down** | move | `TermuxTerminalViewClient.java:360-371`; kept-down check `:362` |
| E2 | Tap on a full-screen TUI that tracks the mouse | Same as E1 | move | `TermuxTerminalViewClient.java:352-354` |
| E3 | Tap on a Linux window | Nothing by itself; focus moves; a text field in it may raise (E21) | n/a | `wayland/LinuxWindowsController.java:2090` |
| E4 | Handle (in the keyboard's glass) tap | Hides and sets kept down | move | `controlbar/KeyboardHandleTouch.java:127`, `TA:41322-41337` |
| E5 | Peek card tap (keyboard down) | Shows, clears kept down; turns "off" back on | move | `KeyboardHandleTouch.java:127`, `TA:41326-41333` |
| E6 | Handle/card drag | Keyboard follows the finger; release settles by "a third of the way or a flick"; a release that changes it sets/clears kept down | one move under the finger | `TA:30664-30720` (`beginKeyboardHandleDrag`, `endKeyboardHandleDrag`) |
| E7 | Wall keyboard swipe off a window's bottom border (`beginKeyboardSwipeTravel`) | Up shows (turns "off" back on), down hides. **On Home pages** the swipe is the palette gesture. No Workspace caller under Terl (no hit in `tiling/`, `controlbar/`) | drawn travel, lands instant | `TA:30046-30075`, `TA:30243-30290`, `TA:30960-31000` |
| E8 | Keyboard key / `keyboard.show/hide` tool / chord / control-bar Keyboard | Toggle; "off" -> on | move | `TA:41475-41490` `toggleLauncherKeyboard`; tools `TA:16836`, `TA:17695-17780` (TOOL) |
| E9 | Page change Workspace -> Workspace (goTo, swipe) | Keyboard untouched by the page change itself | n/a | `TD:3135-3148` `placeChanged` calls only `frontCommitted`; no keyboard call |
| E10 | Workspace -> Home **committed** | Down, unless Home wants it (always on, restored float, Home page left up). A drag toward Home let go back commits nothing | instant (WALL_PAGE) | `TA:41551-41566` `onFrontCommitted`; `controlbar/TerlKeyboardRest.java:31-34` |
| E11 | Home -> Workspace | Untouched: keyboard stays as Home had it | n/a | no call in `placeChanged`; `TA:29950` |
| E12 | v1 wall page change (non-Terl) | Up/down by place memory; a keyboard pre-rolled for a place the wall did not stay on goes away quietly | instant (WALL_PAGE) | `TA:28359-28367` `syncWallKeyboard`, `TA:28422-28443`, `TA:29636-29660` |
| E13 | Overview (Terl) open/close | No show/hide of its own; takes the typing claim; its Go-to field brings the keyboard like the drawer's search | claim only | `overview/OverviewController.java:104-114`, `TA:39836`, `TypingClaim.java` (OVERVIEW) |
| E14 | Window closed by pill/menu/tool, **next focus is a shell** | Keyboard stays; the float's focus is handed to the neighbour first | n/a | `TD:3098-3126`; test `tiling/desktop/TilingDesktopTest.java:1394-1425` |
| E15 | Window closed by pill/menu/tool, **next focus is a Linux or Display window (even in another Workspace)** | **Hides** | move (USER_EVENT) | `TD:3119-3125`, `TPC:2060-2068`, `TA:41930-41940`. The culprit, section 3 |
| E16 | Shell exits (`exit`, Ctrl-D, killed), it was the focused window | Hides **whatever comes next**: v1 removes the float before the desktop's close runs | move (USER_EVENT) | `TPC:3250-3256` -> `removeWindow` `TPC:2060-2068`, then `onHostedFloatEnded` (`TA:~41925`) -> `TD:2031-2035` |
| E17 | Last window of the last Workspace closes | Focus let go; keyboard down | move | `TD:3093-3097`, `TA:41930-41940` |
| E18 | Focus moves window -> window in a Workspace (tap, nav, minimise, fold tab) | Keyboard stays; typing is re-routed to the new owner | n/a | `TD:3995-4016` `applyFocus` -> `handHomeFloatFocusToWindow`; `TPC:4404`; `TA:41942`; test `TilingDesktopTest.java:1438-1442` |
| E19 | Focus moves to a **Display** window | If Display takes the phone's keyboard ("Use Android keyboard") and the launcher keyboard was up: the phone's takes over; else unchanged | system IME's own | `TA:39935-39960`, `x11/DisplayKeyboardCarry.java:15-17` |
| E20 | Focus leaves the Display for another window | If the phone's keyboard was up over the Display: it goes and the launcher's comes up (KEYBOARD_ACTION) | move | `TA:39946-39959`, `DisplayKeyboardCarry.java:27-30` |
| E21 | A Linux app's text field takes focus (window holds the keys, "keyboard pops up" on) | **Raises** (FOCUS) and remembers "a field raised it" | move | `wayland/LinuxTextFieldPolicy.java` `focused`, `LinuxWindowsController.java:2475-2520`, `TA:42180-42196` |
| E22 | That field closes while its window holds the keys | **Lowers, only if a field raised it**, one main-thread turn later; a keyboard you raised stays | move (FOCUS/USER_EVENT) | `LinuxTextFieldPolicy.java` `left`/`lowerDue`, `LinuxWindowsController.java:2488-2507`, `TA:2008-2012`, `TA:42197-42208` |
| E23 | Linux window loses focus / is destroyed | Focus loss: field forgotten, keyboard never lowered. Destroy (WINDOW_GONE) is treated as the field closing (can lower a field-raised keyboard) | move | `LinuxTextFieldPolicy.java` `left(.., Cause)`, `LinuxWindowsController.java:1094` |
| E24 | Command palette opens | Raises the in-app keyboard if down (TEXT_ENTRY) and remembers it raised it; one already up stays | move | `TerminalCommandPaletteController.java:428-441`, `TA:40885-40905`, `terminal/CommandPaletteBarKeyboard.java` |
| E25 | Palette closes | Lowers only if the palette raised it | move | `TerminalCommandPaletteController.java:475-477`, `TA:40923-40937` |
| E26 | App drawer search | Raises (DRAWER_SEARCH); not written as the place's memory | drawer's own reveal | `chrome/sheets/SheetsController.java:425-433`, `place/PlaceKeyboard.keyboardToRemember` |
| E27 | Drawer closes | Lowers only if search raised it and you have not claimed it since | move | `SheetsController.java:436-452` |
| E28 | Scroll the drawer list with the keyboard up | Slides it away; **under Terl it then goes down for real**, even if it was up before the drawer opened | drawer's reveal | `TA:23495-23512`, `controlbar/TerlKeyboardRest.java:21-23` |
| E29 | Back key (Terl) | Keyboard down first, **alone** (Home with always on excepted); the next Back reaches the window. Does not set kept down | move (USER_EVENT) | `TA:32433-32446` `closeKeyboardForBack`, `chrome/TerlBackPolicy.java:71-74` |
| E30 | Back key (v1 / Home) | After layers, Home's keyboard goes and its memory is written down | move | `TA:24252-24262`, `place/PlaceKeyboard.backClosesKeyboard` |
| E31 | System IME requested (field, rename, drawer search on the phone's keyboard) | `onSystemImeRequested()` takes the `system-ime` Hold; only an owned keyboard's insets move the layout; backs off at 1.5 s | system's own | `TA:12168-12179`, `place/SystemImeRide.java:23-50` |
| E32 | A phone-keyboard field owns input | In-app keyboard reads as not visible while an external field is active | n/a | `KB:357-359` |
| E33 | Screen off / stop / leave to another app | Place memory written; `mVisible` kept; a system IME Android restores on return is put away unless asked | n/a | `TA:12376-12385`, `TA:12184-12200` |
| E34 | App resume | `KB.onResume` re-suppresses system IME, re-checks hardware; the return hold decides whether panes resize | n/a | `KB:428-436`, `TA:12330-12370` |
| E35 | Process restart / recreate | Bundle `STATE_VISIBLE`; **no bundle = up**; turned-off and hardware-setting start down | instant | `KB:376-410` |
| E36 | Configuration change (rotation, hardware keyboard) | View rebuilt. With "only if no hardware keyboard", an **automatic** show (tap, focus, first enable, text entry) is put down (HARDWARE_KEYBOARD) and brought back (FIRST_ENABLE) when it goes | instant | `KB:341-355`, `KB:506-523` |
| E37 | Floating keyboard form | Every show/hide INSTANT; no handle, no peek card, no travel | instant | `KeyboardMoveRoute.java:31-32,50-51`, `TA:41501-41507` |
| E38 | Keyboard turned off (Settings, Layout editor element removed) | Goes down now; stays down; focus signals ignored; a person's ask (key, handle UP, swipe up) turns it back on | move / instant | `TA:20778-20783`, `KB:1584`, `KB:752-766`, `TA:42187-42192` |
| E39 | Minimal mode on/off | On: remember, then hide; off: restore place memory | instant | `TA:29796-29825` |
| E40 | Appearance editor open/close | Raises for its fields; at Done takes down what it raised (Home always-on keeps) | move (TOOL) | `TA:17770-17783`, `place/PlaceKeyboard.editorEndKeepsKeyboard` |
| E41 | Home float focus released (tap beside floats; float minimised/closed) | Hides unless Home holds it. **Also fires for Workspace windows under Terl** (I-1) | move (USER_EVENT) | `TA:41930-41940` |
| E42 | Home page turned away from a terminal float | Keyboard rides out with its page; recorded per page | pager's rest | `TA:41947-41958`, `TA:29950` |
| E43 | Tap beside Home floats | Hides unless Home holds it; Home page memory down | move | `TA:41960-41975` |
| E44 | Quick-reply / widget text field | Raises for the field; goes down with it | move | `TA:36780-36800` |
| E45 | Mouse mode (Display) | Touchpad and keyboard share one frame; the keyboard goes "behind the pad" rather than away | frame swap | `TA:32436` `hideKeyboardByHand` -> `mTouchpad.applyDisplayFrameKeyboard` |

## 3. The traced scenario

Developer's account: Wayland app in Workspace 2; keyboard up on Workspaces 1 and 2; closed Workspace 1; the moment
Workspace 1 was exited the keyboard closed by itself.

Facts the trace rests on:

1. Closing the last window of Workspace 1 empties it; `TilingStack.normalize()` drops it and renumbers, and the
   Workspace that takes its number comes to the front (`tiling/TilingStack.java:965-996`). Old Workspace 2 is now
   Workspace 1 and in front. The front place stays a **Workspace**, never Home, so `onFrontCommitted`'s Home hide (E10,
   `TA:41551-41566`) does not fire.
2. A Workspace's shell window is a "hosted float" of v1's float layer (`TD:3995-4016`, `TPC` `mHostedFloats`). For a shell
   window the keyboard's typing target is "the focused Home float" (`mFocusedHomeFloat`).
3. A Linux/Wayland window has **no** hosted float (`panes.hostedFloatFor(...)` is null for it).

**Culprit (most likely).** The pill/menu close, `TD:3098-3113` `closeWindow(id, hosted)`, calls `mStack.close(id)` (front and
focus are now the Wayland window in Workspace 2) and then `letHostedGo(hosted)` (`TD:3116-3126`). `letHostedGo` hands the
float's focus on **only if the next window is a shell** (`heir = panes.hostedFloatFor(...)`, `TD:3121-3123`). With a Wayland
window next, `heir == null`, and it falls to `panes.removeWindow(hosted)` (`TD:3125`). `TPC:2060-2068` (the hosted-float
branch) finds `mFocusedHomeFloat == w`, clears it and calls `mHost.onHomeFloatFocusReleased()`, the plain "let go" release.
`TA:41930-41940` answers it:

```
if (mLastWallPage == PageKind.HOME && mInAppKeyboard != null && mInAppKeyboard.isVisible() && !homeHoldsKeyboardUp())
    mInAppKeyboard.hide(HideReason.USER_EVENT);      // TA:41934-41938
```

`mLastWallPage` is HOME for every Workspace under Terl, and `homeHoldsKeyboardUp()` is only always-on or a restored float
(`TA:30009-30013`), so the keyboard is hidden as a MOVE (USER_EVENT is a MOVE reason): "closed by itself". The code's
stated intent is the opposite: `TD:3093-3097` and the test `TilingDesktopTest.java:1394-1425` say a pill close "leaves the keyboard
as it was" and only the very last window "lets focus go". The test has shell heirs only; a Linux or Display heir is not covered.
`applyFocus` (`TD:4006-4014`) does hand focus *over* to a non-shell window (`handHomeFloatFocusToWindow`, keyboard stays), but
`letHostedGo` runs first and releases.

**Ranked candidates and what tells them apart**

| Rank | Candidate | Fits because | Tell-apart |
|---|---|---|---|
| 1 | Close of Workspace 1's focused shell window releases its float with a non-shell heir: `TD:3119-3125` -> `TPC:2060-2068` -> `TA:41930-41940` | Needs only "a Wayland window is in front after the close". Synchronous inside the close; `reason=USER_EVENT` | Repeat with a **terminal** in Workspace 2: pill close keeps the keyboard (heir path, test `:1394`), Wayland hides it. One `kbd-move-ask show=false reason=USER_EVENT home=true` with no other event first |
| 1b | Same hide through shell exit (`exit`/Ctrl-D) instead of the pill: v1 removes the float first (`TPC:3250-3256`), so even a **shell** heir comes too late | "Closed Workspace 1" by typing `exit` | `exit` hides with a terminal in Workspace 2 as well; pill close with a terminal does not |
| 2 | `LinuxTextFieldPolicy` lowers a keyboard a Wayland field raised: the window comes to the front, its field deactivates -> `left(id, FIELD_DEACTIVATED)` -> `LOWER_SOON` -> `lowerDue` -> `lowerKeyboard` (`wayland/LinuxWindowsController.java:2488-2507`, `TA:2008-2012`) | Only if that **field** raised the keyboard, not a tap | The `kbd-move-ask` arrives a main-thread turn **after** the window became front, not inside the close; the Wayland app had a focused text field; an earlier `kbd-move-ask show=true reason=FOCUS` for it |
| 3 | The window is the X11 **Display**: `DisplayContent.focus` -> text-focus policy `onTextFocusSignal(false)` -> `hideKeyboardForTextFocus` (`TA:39935-39960`, `TA:33624-33636`, `TA:42197-42204`) | If it is the Display, not a Linux window, with "keyboard follows text" | reason=`FOCUS` rather than USER_EVENT |
| 4 | Home commit (`TA:41551-41566`) | Only if closing Workspace 1 landed on Home | Ruled out by "Workspace 2 existed with the app". Would be reason=`WALL_PAGE`, INSTANT (a snap) |
| 5 | Drawer scroll, Back, handle (E4, E28, E29) | Nothing in the account | n/a |

Without changing code, on pong: a `kbd-move-ask` with `reason=USER_EVENT`, `home=true`, within one frame of the Workspace
renumbering and with no drawer/Back line before it is candidate 1/1b; `reason=FOCUS` is 3. The log does not name the caller; six
caller frames on `kbd-move-ask` would pin it (not done: research only).

## 4. Inconsistencies

**State that leaks or is mis-owned under Terl**

- **I-1. Home-only rules fire for Workspaces.** `mLastWallPage` is HOME for every Workspace, so `onHomeFloatFocusReleased`
  (`TA:41934`), `onTapBesideHomeFloats` (`TA:41960-41975`), `rememberPlaceKeyboard(mLastWallPage)` at stop (`TA:12381-12384`) and
  the v1 Back entry (`TA:24252-24262`, guarded by `mPages.isCommitted(HOME)`, probably true under Terl because the wall is Home-only;
  not traced) act with Home semantics while a Workspace is in front. At `onStop` this can write the Workspace's keyboard into
  **Home page** memory (`homePageKeyboardToRemember`: up only where the page holds a terminal). No user-visible case traced.
- **I-2. Persistence is split three ways.** Up/down is bundle-only (a cold start is **up**, `KB:395-398`), place memory is prefs, kept-down is
  memory-only. After a restart a keyboard kept down on purpose comes back (documented, `KeyboardHandle.java:15-19`) and the keyboard itself
  starts up.
- **I-3. Pill close and `exit` treat the same intent differently.** Pill close of the focused shell hands focus to a shell neighbour and keeps the
  keyboard (E14); a shell that exits hides it before the desktop picks a neighbour (E16). A Linux/Display next window hides it on the pill path too (E15).
- **I-4. Shell heir vs non-shell heir.** `applyFocus` hands over to any window (`TD:4006-4014`; test `TilingDesktopTest.java:1438`), but the close path hands
  over only to shells (`TD:3123`). The closing code's own comment (`TD:3093-3097`) promises the keyboard stays unless no window is left.
- **I-5. Whether a close hides the keyboard depends on what is next, not on what you did:** the last window of a Workspace hides it if a Wayland app is next, keeps it if
  a terminal is.

**Kept-down is narrower than its description**

- **I-6. "Kept down ... across every window, bay and Workspace"** (`KeyboardHandle.java:15-19`, spec `tiling-wall-2026-11-30.md:151-155`) is enforced only on a tap on a
  terminal (`TermuxTerminalViewClient.java:362`). It does not stop a Linux text field raising (E21), the palette (E24), the drawer search (E26), a Go-to or quick-reply field, or the keyboard key (E8).
- **I-7. Three hides by hand, one is "kept".** Back (E29) and the hide key (E8) put it down but a tap raises it again; the handle (E4) and a down-drag keep it down. All three are the user hiding it.
- **I-8. Kept down with the keyboard up.** A Linux field raise (E21) while kept down leaves the keyboard up with `mKeptDown == true`; its tap rule then no longer matches what is on screen.

**Page-model leftovers**

- **I-9. The keyboard swipe** has no Workspace caller under Terl (no hit in `tiling/`, `controlbar/`); the handle and peek card are the only door there, and on Home the swipe is the
  palette gesture (`TA:30046-30075`). `docs/GLOSSARY.md:271-280` still calls it "the one way to the keyboard in the Terminal". The swipe (v1 wall), the handle and the keyboard key are three
  doors with different kept-down rules.
- **I-10. Home arrival hides, Workspace arrival does not restore.** Workspace -> Home hides unless Home asks (E10); Home -> Workspace brings nothing back. Workspace (up) -> Home -> Workspace returns without the keyboard.
- **I-11. WALL_PAGE hides are INSTANT** (`KeyboardMoveRoute.java:59`) while the same keyboard slides when hidden by Back, the handle or a close (USER_EVENT/KEYBOARD_ACTION). Going to Home under Terl snaps it away (`TA:41563`).
- **I-12. Drawer.** Scrolling the list puts the keyboard down for real under Terl even if it was up before the drawer opened (E28), while closing the drawer lowers it only if the search raised it (E27).

**Modes that change the rules**

- **I-13. Floating keyboard**: every show/hide snaps, there is no handle or peek card, so kept down is unreachable, yet taps still raise it (`TA:41501-41507`). (Docked/Floating differing is by design, AGENTS.md; the missing way to keep it down is the gap.)
- **I-14. Hardware keyboard**: automatic shows are held back and restored on removal (`KB:341-355`); a person's ask goes through. The handle disappears (`applies()`), so kept down cannot be changed while one is attached though it stays in force.
- **I-15. Phone keyboard vs in-app**: the handle stands down for the phone's keyboard; the Display with "Use Android keyboard" carries the phone's keyboard across focus (E19-E20), with different close rules (`TA:40923-40937`).
- **I-16. Mouse mode** swaps the keyboard for a touchpad instead of hiding it (E45), so "hidden" is not always hidden.

## 5. Open questions for the developer

Each is one decision, phrased as what the user sees.

**Q1. Closing the window you are typing in, when the next window is a Wayland (or Display) app.** Today the keyboard slides down (E15).
 - A. Keyboard stays up and types into the Wayland app, as when focus moves between windows. *(Recommended: matches E18, the intent in `closeWindow`, and "one keyboard for every place".)*
 - B. Keyboard goes down whenever the window you were typing in closes, terminals included.
 - C. Stays only if the next window can take typing (a terminal, or a Wayland app with a text field focused); else down.

**Q2. Typing `exit` in the focused terminal, another terminal next.** Today the keyboard goes down, while the pill's close keeps it (I-3).
 - A. Same as the pill: stays up, types into the neighbour. *(Recommended: one behaviour for closing a window.)*
 - B. Both go down.
 - C. Leave it: `exit` ends a session, the pill closes a window.

**Q3. Is the keyboard one thing for all Workspaces, or does each remember its own?**
 - A. One keyboard everywhere (as built): up on one means up on all. *(Recommended: matches ADR 0048 and the single handle.)*
 - B. Each Workspace remembers its own: leaving one down and returning to another shows each as it was.
 - C. One keyboard, but a Workspace with nothing to type into (a Wayland app with no field focused) never shows it.

**Q4. Workspace -> Home -> Workspace.** Today Home arrives without the keyboard and the Workspace does not get it back (I-10).
 - A. The Workspace comes back as you left it, keyboard included. *(Recommended)*
 - B. The keyboard stays down after any trip to Home.
 - C. Home keeps whatever you had: it never hides on the way there.

**Q5. What does "kept down" stop?** Today only a tap on a terminal respects it (I-6).
 - A. It blocks every automatic raise (taps, Wayland fields, Go-to); only the handle/card, the keyboard key and a palette or drawer you open yourself bring it back. *(Recommended: the pill means "I put it away on purpose", yet you can still open a palette.)*
 - B. As built: only terminal taps; fields and palettes still raise it.
 - C. It blocks everything automatic, palette and drawer search included (they then take the phone's keyboard or none).

**Q6. Which hides count as "I put it away on purpose"?** Today only the handle's tap or down-drag (I-7).
 - A. Handle, down-swipe, Back and the keyboard key all keep it down until you pull it up. *(Recommended: all are you hiding it.)*
 - B. Only the handle/card (as built); Back and the key put it down and a tap raises it again.
 - C. Nothing is kept: a tap always raises it; the handle only moves it.

**Q7. After a launcher restart.** Today kept down is forgotten and a cold start shows the keyboard up (I-2).
 - A. Remember kept down and the last up/down across restarts. *(Recommended)*
 - B. Always start with the keyboard down.
 - C. As built.

**Q8. A Wayland field raised the keyboard; you leave the field.** Today it lowers a turn later, only if the field raised it (E22).
 - A. Lowers (as built): the keyboard follows the field. *(Recommended)*
 - B. Stays up until you hide it.
 - C. Lowers only if you did not touch the keyboard meanwhile.

**Q9. Screen off, or leaving the app and coming back.**
 - A. Returns exactly as it was, with no flash. *(Recommended)*
 - B. Always back down on return.
 - C. As built: by place memory; a phone keyboard Android restores is put away unless you asked for it.

**Q10. Going to Home from a Workspace with the keyboard up.** Today it snaps away (I-11).
 - A. Slides down with the page change. *(Recommended: every other hide moves.)*
 - B. Snaps (as built).
 - C. Stays up on Home when Home has a terminal to type into.

**Q11. Back with the keyboard up.** Today Back puts the keyboard down alone, then does nothing under Terl (E29).
 - A. As built: Back puts the keyboard down first. *(Recommended)*
 - B. Back goes to the window first (e.g. Esc to the terminal); the keyboard stays.
 - C. Back never touches the keyboard; hide it with the handle.

**Q12. Floating keyboard.** It has no handle or peek card, so nothing can keep it down (I-13).
 - A. Give it its own grab or close that sets kept down. *(Recommended)*
 - B. Leave it: it appears and goes in place, taps raise it.
 - C. A Floating keyboard is not raised by taps at all, only by the key.

Also for the grill, not a question: the glossary entry "Keyboard swipe" (`docs/GLOSSARY.md:271-280`) and the tiling spec's kept-down text still describe a swipe Workspaces no longer have (I-9).
