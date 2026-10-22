# Committing typed characters sooner than finger-up: research for termux-launcher

Date: 2026-10-22. Status: research only. Nothing is built and no decision is recorded here. It reopens
nothing by itself: [decision 2 of the shader and latency spec](../../active/agsl-effects-and-touch-latency-2026-10-22.md)
("Keys still commit on release") stands until the developer says otherwise.

Builds on, and does not repeat:
[`../terminal/agsl-performance-and-touch-latency-research.md`](../terminal/agsl-performance-and-touch-latency-research.md)
(§2.1 pipeline, §2.2 ranks, rank 1 = commit on down for legend-less keys, mosh row) and
[`../../active/keyboard-touch-engine-2026-10-16.md`](../../active/keyboard-touch-engine-2026-10-16.md)
(tap model; decision 3, raw key chosen at down, correction applied at release for plain taps only).

Measured on pong (Nothing Phone 2, 90 Hz, 191 keys, 2026-10-22), from the request: finger rest
down to commit p50 74 ms, p90 95 ms, max 142 ms; commit to echo drawn p50 19 ms; drawn to on screen
p50 15.5 ms. Haptic and key highlight already fire on down.

Legend, as in the sibling notes: **(inference)** my reasoning from the cited facts; **(unverified)**
not checked against a primary source or not measured. Repo line numbers are from `v2-redesign` at
`84f71ccab` and drift. External files were fetched 2026-10-22.

## 0. Answer in brief

- **Nobody commits a letter before finger-up and still keeps swipes.** Every keyboard I read sends a
  tap's character on UP: AOSP LatinIME, HeliBoard, Hacker's Keyboard, Unexpected Keyboard (upstream
  and this fork). The only commits before UP are keys that cannot be swipes by design: Hacker's
  Keyboard sends a repeatable key (backspace, arrows) on DOWN, and Unexpected Keyboard's slider fires
  once the swipe distance is travelled. A tap and a swipe share the same first 70 ms, so a commit
  rule has to pick one of them. (Section 2.)
- **A tap cannot be told from a swipe by time here.** `Pointers.onTouchMove` decides "swipe" by
  distance only (Manhattan distance of about 65 px, roughly 0.6 of a key width, on pong **(inference
  from `Config.java`, not measured)**); there is no time bound and no velocity test. A finger that
  has rested 50 ms can still swipe at 400 ms, so a "still for N ms, then commit" rule breaks slow
  swipes on every letter. (Section 3.)
- **Tap correction already uses the DOWN position.** `settleTap` reads `fx.downX`, `fx.downY`, not the
  release point. Release is needed only for the question "was this a plain tap?". Moving the
  correction to down gains nothing alone; it is an enabler for any option that shows or sends the
  corrected key early. (Section 3.3.)
- **The PTY-termios gate is safe but nearly never opens at a shell prompt.** On Linux, `TCGETS` on a
  pty master returns the slave's termios, and Termux's JNI already calls `tcgetattr(ptm)`. But bash
  and fish at an interactive prompt run with `ECHO` and `ICANON` both off (they echo themselves), so
  the gate stays closed exactly where the developer types. It opens for `cat` and a bare Python
  `input()`. (Section 4.)
- **The one idea with a large gain and no early bytes is a provisional glyph**, gated the way mosh
  gates its predictions (hide after control characters and Enter, show only where echo has been
  observed, withdraw on a miss). It shortens the visible latency, not the byte latency. It is the
  ghost glyph that decision 2 rejected, so it needs the developer's call, and its cost is a
  wrong-letter flash when the finger was heading for a swipe. (Sections 4.2, 4.3.)
- **How much of the 74 ms is worth chasing.** Touch to character on screen is about 74 + 19 + 15.5 =
  108 ms at p50 before the touch pipeline **(inference)**. Published direct-tapping JNDs are 64 to 69
  ms, and visual-feedback quality falls between 100 and 150 ms. So 108 ms sits just past the knee;
  recovering about 30 ms is noticeable, recovering 5 to 10 ms is not. (Section 5.)

## 1. Ranked options

Gain is against the measured 74 ms down-to-commit (or, for the glyph row, against the roughly 108 ms
down-to-pixels). Every gain is **(inference)** unless a source is named. Risk is risk to behaviour the
developer has decided.

| Rank | Option | Keeps | Breaks | Expected gain | Risk | Source |
|---|---|---|---|---|---|---|
| 1 | **Provisional glyph at down, shell prompt only.** Draw the corrected key's glyph in the cursor cell on DOWN, only when the shell is reading a line (OSC 133 state after `B`, before `C`), the foreground process is the shell, no Ctrl/Alt, and an earlier echo was confirmed (mosh's epoch rule). No bytes sent; the real commit and echo replace it. | Swipe legends, release correction (use the down position), long press, repeat, modifiers. All bytes still go on release. | Decision 2's "no ghost glyph". A wrong-letter flash when the finger swipes: the glyph is the tap key, the committed key is the legend. An extra draw path in `TerminalView`. | Glyph visible about one frame after down: up to about 90 ms earlier than today (down + 74 + 19 + 15.5). Byte timing unchanged, so TUIs and the shell see nothing sooner. | Medium. The password leak is bounded by the gate, not zero: it needs OSC 133 `B`/`C` from the shell, and `read -s` or `sudo` run after `C`, outside the gate **(inference)**. | [mosh terminaloverlay.cc](https://raw.githubusercontent.com/mobile-shell/mosh/master/src/frontend/terminaloverlay.cc), [mosh paper §3.2](https://mosh.org/mosh-paper.pdf), `Keyboard2View.java` `settleTap` |
| 2 | **Commit on down for keys with no swipe legend and no latch role** (Hacker's Keyboard does it for repeatable keys). Sets a "sent on down" flag; release sends nothing; long press still starts repeat. | Everything on all other keys. Repeat, long press, modifiers. | Nothing on the keys it touches, but the set may be small: letters all have legends, so it covers Enter, Tab, maybe backspace and arrows. Which keys qualify is **(unverified)** here. | Full dwell, 74 ms p50, on those keys only. | Low to medium. `Pointers.onTouchUp` and the take-back detector must treat a pre-sent key as done. | [Hacker's Keyboard PointerTracker.java:293-315](https://raw.githubusercontent.com/klausw/hackerskeyboard/master/app/src/main/java/org/pocketworkstation/pckeyboard/PointerTracker.java), repo note rank 1 |
| 3 | **Opt-in "fast letters" mode.** A layout variant with the letter swipe legends removed; letters commit on down; the legends move to a symbol layer or a long-press popup. | Repeat, modifiers, correction (down position), haptic. | The headline feature (swipe legends on every letter key) while the mode is on. | Full dwell on all letters, 74 ms p50. | Low technically, high as product; the developer's call. A long-press popup cannot offer alternates after the letter is sent without send-then-retract, so it needs another gesture **(inference)**. | `Pointers.java` onTouchDown / onTouchMove |
| 4 | **"Still for N ms" commit**, with swipes only allowed to start before N. | Legends for quick swipes, correction, repeat, modifiers. | Slow or hesitant swipes; today a swipe has no time limit. | About 74 minus N: 25 to 35 ms at N = 40 to 50 ms, for taps that release after N. p90 is 95 ms, so most taps. | High until swipe-onset timing is measured. I found no such distribution in the repo **(unverified)**. | `Pointers.java` onTouchMove (distance only), request timings |
| 5 | **Lift prediction from contact area or pressure**: commit when `AXIS_SIZE` or pressure falls, before the UP event. | All features, if the signal is reliable. | Nothing by design; a false lift commits a key the finger is still on. | Perhaps 10 to 20 ms. A guess. | High; the signal is **(unverified)**: I did not read the platform rule for when a still finger produces MOVE events with changed size. `fx.contactPx` is already recorded for the tap model. | `Keyboard2View.java` `TapRelease(... fx.contactPx ...)`, [MotionEvent](https://developer.android.com/reference/android/view/MotionEvent) |
| 6 | **Compute correction at down.** `resolveTap` runs on release with the down coordinates; running it on down changes nothing about when the key is sent. | All. | Nothing. | 0 ms alone. Enabler for ranks 1 to 3. | Low. | `Keyboard2View.java` `settleTap`: `x = tapUnitsX(fx.downX)` |
| 7 | **Termios-only gate** for a provisional glyph (`ECHO` and `ICANON` set on the slave). | Everything. | Needs a new JNI getter. | About 0 at a bash or fish prompt, which clear `ECHO` and `ICANON`. Opens for `cat`, `input()`. | Low risk, no use. | [tty_ioctl.c](https://raw.githubusercontent.com/torvalds/linux/master/drivers/tty/tty_ioctl.c), local probe, `terminal-emulator/src/main/jni/termux.c` |
| 8 | **Send on down, retract on swipe.** | Nothing extra. | Raw-mode and password safety. | 74 ms. | Rejected by decision 2; nothing found here changes it. | spec decision 2 |

## 2. What other keyboards do at DOWN and at UP

| Keyboard | At DOWN | At UP | Early commit? | Source |
|---|---|---|---|---|
| AOSP LatinIME `PointerTracker` | `onDownEventInternal`: `onPressKey` (feedback), `startRepeatKey`, `startLongPressTimer`, `setPressedKeyGraphics` (highlight and key preview popup) | `onUpEventInternal` calls `detectAndSendKey` -> `onCodeInput`. A repeatable key that has started repeating returns before the send | None for characters. Repeat keys send from the timer (`onKeyRepeat`) | [PointerTracker.java](https://android.googlesource.com/platform/packages/inputmethods/LatinIME/+/refs/heads/main/java/src/com/android/inputmethod/keyboard/PointerTracker.java), lines 671-712, 956-1000, 1149 |
| HeliBoard `PointerTracker` | Same structure | `onUpEventInternal`, `detectAndSendKey` at line 1136 | None for characters | [PointerTracker.java](https://raw.githubusercontent.com/Helium314/HeliBoard/main/app/src/main/java/helium314/keyboard/keyboard/PointerTracker.java) |
| Hacker's Keyboard `PointerTracker` (terminal-oriented: arrows, Ctrl, Esc) | `onDownEvent`: `onPress`; for a repeatable key it calls `repeatKey(keyIndex)` at once, then starts the repeat timer and sets `mIsRepeatableKey` | `onUpEvent`: `if (!mIsRepeatableKey) detectAndSendKey(...)` | **Yes, repeatable keys on DOWN.** Letters on UP | [PointerTracker.java:293-315, 436-441](https://raw.githubusercontent.com/klausw/hackerskeyboard/master/app/src/main/java/org/pocketworkstation/pckeyboard/PointerTracker.java) |
| Unexpected Keyboard (upstream) | `onTouchDown`: `key_down`, haptic, long-press timer. Nothing is sent for a plain key | `onTouchUp` -> `onPointerUp` -> `key_up` sends. Swipe decided by `dist < swipe_dist_px` (Manhattan), no timer | Slider keys only: `key_down` "Don't wait for the next key_up and move the cursor right away" once the distance is travelled | [Pointers.java:160-215, 281](https://raw.githubusercontent.com/Julow/Unexpected-Keyboard/master/srcs/juloo.keyboard2/Pointers.java), [KeyEventHandler.java:72-103](https://raw.githubusercontent.com/Julow/Unexpected-Keyboard/master/srcs/juloo.keyboard2/KeyEventHandler.java), [Config.java:158-165](https://raw.githubusercontent.com/Julow/Unexpected-Keyboard/master/srcs/juloo.keyboard2/Config.java) |
| FlorisBoard `TextKeyboardLayout` | `onTouchDownInternal` calls `inputEventDispatcher.sendDown(...)` with a long-press callback | `onTouchUpInternal`: `sendUp`, or `sendCancel` then `sendDownUp` when a swipe or popup changed the key; a swipe detector can cancel the touch | The dispatcher's commit point is **(unverified)**: I could not find `InputEventDispatcher.kt`. The cancel-and-resend pattern suggests the character is not committed on down **(inference)** | [TextKeyboardLayout.kt:546-554, 637-680](https://raw.githubusercontent.com/florisboard/florisboard/main/app/src/main/kotlin/dev/patrickgold/florisboard/ime/text/keyboard/TextKeyboardLayout.kt) |
| Thumb-Key (3x3 swipe keys) | Compose `detectDragGestures` plus `combinedClickable` | `onClick` runs the tap action (Compose fires it on release); `onDragEnd` decides direction from max offset and return offset | None found | [KeyboardKey.kt:397-425, 471-486, 644-690](https://raw.githubusercontent.com/dessalines/thumb-key/main/app/src/main/java/com/dessalines/thumbkey/ui/components/keyboard/KeyboardKey.kt) |
| MessagEase | Not reached | | **(unverified)**: closed source | |

Two points:

1. The AOSP family shows the key preview popup on DOWN (`setPressedKeyGraphics` ->
   `onKeyPressed(key, withPreview)`): a glyph above the finger before the character is committed.
   That is the keyboard-side ghost glyph, not one in the text field. Whether it is suppressed in
   password fields I did not establish **(unverified)**.
2. Hacker's Keyboard is the one terminal-oriented precedent for committing on DOWN, and only for
   repeatable keys, which have no swipe meaning there. It is the shape of rank 2.

## 3. Early-commit strategies that keep the features

### 3.1 When can a tap be told from a swipe? Constants in `Pointers.java`

- **The swipe test is distance only.** `onTouchMove`: `dist = |dx| + |dy|`; `dist <
  swipeDistanceFor(ptr)` means "still on the centre". No elapsed-time or velocity test.
- **Distance.** `Config.java:211-212`: `swipeScaling = min(w,h)/10 * dpiRatio`, `swipeDistancePx =
  15/25 * swipeScaling`. On a 1080 px wide screen with `dpiRatio` near 1 that is about 65 px
  (Manhattan: a diagonal needs about 46 px per axis). Key width is about 105 px **(inference; pong's
  real density and `dpiRatio` not read)**.
- **Modifiers need 1.75 times that** (`MODIFIER_SWIPE_SLACK`).
- **Long press** fires after 600 ms (`Config.java:178`, the builder default; whether the app overrides
  it is **(unverified)**). A gesture in progress restarts the timer (`restartLongPress`).
- **`onTouchMove` runs only on MOVE events**, which the platform batches to the frame
  ([§2.1 stage 2](../terminal/agsl-performance-and-touch-latency-research.md)), so crossing 65 px is
  seen up to a frame late **(inference from that note)**.
- **So** the first moment a plain tap is *known* is the UP event. Before it, all that is known is
  "has not left a 65 px diamond" and elapsed time. A finger still for 50 ms is not evidence of a tap,
  because nothing bounds how late a swipe starts.

### 3.2 "Still for N ms" commit (rank 4)

- Gain is about (74 - N) ms per tap that would release after N ms. With p50 74 and p90 95, N = 40
  gains roughly 30 ms on a typical tap and N = 60 about 14 ms **(inference)**.
- To be safe the swipe must also be bounded: after N ms, moving past 65 px must no longer select a
  legend (or would select it with the letter already sent, which is rank 8). That removes slow
  swipes, which work today.
- What to measure first: time from DOWN to crossing the swipe distance for real swipes. If nearly
  all cross within, say, 60 ms, a time bound loses little; if not, rank 4 is dead. Not measured
  **(unverified)**.
- Long press and repeat are untouched: both start after 600 ms, long after N. Latched modifiers and
  Ctrl/Alt chords stay on the release path (`plainTapModifiers` already excludes them).

### 3.3 Using the DOWN position for correction (rank 6)

- `Keyboard2View.settleTap` (called on release) does `x = tapUnitsX(fx.downX)`, `y =
  tapUnitsY(fx.downY)`, `resolveTap(geometry, rawIndex, x, y)`, then `retargetPlainTap`. It already
  uses the down point.
- From release it needs only `plainTapModifiers(pointerId) != null` (no gesture, no hold, no latch).
  Key, modifiers (`ptr.modifiers`) and history are all known at down.
- So the corrected key could be computed on down and cached, with no loss of information. That makes
  rank 1 (the ghost shows the corrected key) and ranks 2 and 3 (send the corrected key) possible
  without waiting for UP. If the press turns out to be a swipe or a hold, the cached answer is
  dropped. The cost of one `resolveTap` call per down was not measured.

### 3.4 Long press, key repeat, modifiers under early commit

- **Repeat after a down-commit.** Hacker's Keyboard sends the first character on down, then repeats
  after `mDelayBeforeKeyRepeatStart`. Here the repeat comes from `handleLongPress` after the
  long-press timeout. With a pre-sent key the release must send nothing, and the repeat starts from
  the held state as now.
- **Modifiers.** State is snapshotted at down (`getModifiers(...)` in `onTouchDown`), so a
  down-commit can use it. Ctrl/Alt taps stay on release ("A shortcut is never guessed at",
  `settleTap`).
- **Take-back detector.** It observes a release (`TapRelease`); a pre-sent key would feed it earlier
  or need a flag. Not read in detail **(unverified)**.

## 4. Terminal-side options that send no bytes early

### 4.1 Reading ECHO and ICANON from the master

- **Linux semantics.** `tty_mode_ioctl` in `drivers/tty/tty_ioctl.c`: if the tty is a pty master,
  `real_tty = tty->link`, the slave. So `TCGETS` (what `tcgetattr` issues) on the master returns the
  slave's termios. `tty_pair_get_tty` in `tty_io.c` does the same for the generic ioctl path.
- **Checked on this machine** (Linux 7.2.9, Python `termios`, `scripts/t.py`): after clearing `ECHO`
  and `ICANON` on the slave, the master's `tcgetattr` shows them cleared. Not run on pong's kernel
  **(unverified)**.
- **Termux already does it.** `terminal-emulator/src/main/jni/termux.c` calls `tcgetattr(ptm, ...)`
  and `tcsetattr` on the master (lines 55-58, 193-198). A new getter JNI function would be needed;
  the call is one syscall, cost not measured.
- **But the gate is closed at a shell prompt.** Local probe (`scripts/t2.py`: start the program in a
  pty, wait 1.5 s, read the master's termios):

  | Program at its prompt | ECHO | ICANON |
  |---|---|---|
  | bash `-i` (readline), with and without rc | off | off |
  | fish `-i` | off | off |
  | `cat` | on | on |
  | python `input('p> ')` | on | on |
  | python `getpass` | off | on |

  Readline and fish put the tty in raw mode and echo themselves, so the kernel flag does not say
  whether a typed letter will appear. zsh (zle) was not installed, so it is **(unverified)**. The
  gate is safe (a password prompt has `ECHO` off, so it closes) but almost never opens where the
  developer types.

### 4.2 What mosh does, and what to borrow

Read: `src/frontend/terminaloverlay.cc` and `.h`, and the paper "Mosh: An Interactive Remote Shell
for Mobile Clients" (Winstein and Balakrishnan, USENIX ATC 2012) §3.2 and §4
([PDF](https://mosh.org/mosh-paper.pdf)).

- **Mosh does not read termios.** "the decision to perform local echo is made entirely based on the
  application's observed behavior" (§3.2).
- **Epochs.** Mosh makes an echo prediction per keystroke "but not necessarily" displays it. "An epoch
  begins tentatively, making predictions only in the background. If any prediction from a certain
  epoch is confirmed by the server, the rest of the predictions in that epoch are immediately
  displayed". Up and down arrows and control characters "cause Mosh to lose confidence and increment
  the epoch". In code, printable single-width characters keep the epoch; CR, other control
  characters, ESC and most CSI call `become_tentative()` (`overlay.cc`, roughly lines 640-830). The
  paper names a typed `passwd` command as the reason the epoch scheme exists.
- **When the display is on.** `PredictionEngine::apply` draws only if `srtt_trigger || glitch_trigger
  || display_preference` is Always or Experimental. The SRTT trigger turns on above 30 ms and off at
  20 ms or below (`overlay.h:215-216`); underline flagging turns on above 80 ms, off at 50 ms. A
  prediction outstanding 250 ms is a glitch and forces display; 5 s underlines.
- **Wrong guesses.** An erroneous prediction was "fixed within an RTT", for 0.9% of keystrokes, mostly
  word wrap (§4). A client-side timeout gave flicker, so the server reports an "echo ack" after 50 ms
  (§3.2).
- **What it would cost here.** The PTY is local and the echo lands in about 19 ms (measured), so
  mosh's "show only when the link is slow" rule would keep the glyph hidden. Here the glyph would be a
  trick to hide the finger's dwell, which mosh never needed. The borrowable parts are the confidence
  gate (epochs; hide after control characters and Enter) and withdrawing a wrong glyph. A wrong
  guess here is a different failure from mosh's: not "the host did not echo", but "the user meant
  another key".
- **Shell state without termios.** The app already parses OSC 133 and resolves the foreground
  process ([`terminal-aware-key-prior.md`](terminal-aware-key-prior.md): "OSC 133 is parsed, and the
  foreground-process resolver names `nvim`, `ssh`"). Prompt-input state (after `B`, before `C`) with
  the shell in the foreground is a better gate than termios **(inference)**. The gaps listed in that
  note (shells that emit only `A` and `C`) apply.

### 4.3 What a wrong provisional glyph costs

- **Password leak.** Gated off when OSC 133 is not in prompt-input state. `read -s` and `sudo` run
  after `C`, so the gate is closed **(inference)**. A shell that never emits `B`/`C` never opens it.
- **Swipe.** The tap key's glyph shows, then the finger swipes to a legend. The glyph is withdrawn on
  crossing the threshold (up to a frame late, §3.1), visible for tens of ms.
- **Correction.** With correction computed at down (rank 6) the glyph shows the corrected key, so no
  flash from correction.
- **Layout effects.** End-of-line wrap, wide characters, fish autosuggest, completion menus. Mosh
  gives up on these (`become_tentative`); the same list applies here **(inference)**.

## 5. Perception: how much of 74 ms is worth chasing

- **Direct tapping JND.** Deber, Jota, Forlines and Wigdor, CHI 2015, "How Much Faster is Fast
  Enough?", read in full ([PDF](https://www.tactuallabs.com/papers/howMuchFasterIsFastEnoughCHI15.pdf)):
  mean latency JND 69 ms direct tapping, 96 ms indirect tapping, 11 ms direct dragging, 55 ms
  indirect dragging. They cite Jota et al. (CHI 2013) at 64 ms for direct tapping and Ng et al. (UIST
  2012) at 6.04 ms for direct dragging, and Jota et al. finding users "unable to perceive latency in
  response to tapping that is less than 24 ms". Dragging is far more sensitive because the object
  trails the finger; for taps the cue is "the purely temporal difference between a tap and its
  graphical response". Caveat: a JND is a difference between two latencies, not an absolute
  detection limit, and the response there was a white square drawn at the touch **(inference:
  contact, not release)**.
- **Improvements are noticeable from a high base.** Experiment 2 (same paper): above a base of about
  33 ms, "improvements of 2 or more fps seem to have an observable difference" (a 60 Hz frame is 16.7
  ms); "smaller improvements of 0.5 or 1 fps were generally not observable". Removing one 60 Hz frame
  (16.7 ms) is "perceptibly noticeable under many circumstances". Tapping improvements were picked
  correctly only 68.2% of the time overall, against higher for dragging.
- **Feedback on press.** Kaaresoja, Brewster and Lantz, ACM Transactions on Applied Perception
  11(2), 2014, varied touch-to-feedback delay 0 to 300 ms: point of subjective simultaneity about 5
  ms tactile, 19 ms audio, 32 ms visual; perceived quality fell between 70 and 100 ms for tactile and
  audio and between 100 and 150 ms for visual; recommended ranges 5-50 ms tactile, 20-70 ms audio,
  30-85 ms visual. Abstract and record only ([eprints.gla.ac.uk/104653](https://eprints.gla.ac.uk/104653));
  full text **(unverified)**.
- **Does feedback on down change perceived latency?** Kaaresoja's result concerns feedback paired
  with the press, judged against the touch. It supports keeping haptic and highlight on down within
  its 5-50 ms tactile bound, so the press itself is felt as immediate **(inference)**. It does not say
  a character that appears 100 ms later is judged kindly, and I found no primary source that
  measures echo latency for key typing **(unverified)**.
- **Arithmetic.** Down to pixels at p50 is 74 + 19 + 15.5 = 108.5 ms, plus touch scan and input
  dispatch, not measured. That is above the direct-tapping JND (64-69 ms) and inside the 100-150 ms
  band where visual quality falls. The recommended 30-85 ms visual band needs at least 25 ms off.
  - Post-commit work (gated echo redraw, spec decision 3): a few ms of the 35 ms at most, under the
    16.7 ms step that Deber found noticeable.
  - Stillness rule (rank 4): 25-35 ms, at the edge of noticeable, at a real cost to swipes.
  - Provisional glyph (rank 1) or legend-less keys (ranks 2, 3): far past any threshold.
- **Verdict (inference).** The finger's rest is worth chasing only by a method that removes most of
  it: a glyph on down, or a commit on down for keys without legends. A method that recovers under 17
  ms is probably not felt. If nothing changes, the post-commit 35 ms is the part the existing spec
  already attacks.

## 6. What I would measure before choosing

1. Time from DOWN to crossing the swipe distance, for real swipes on letter keys (rank 4, and how late
   a glyph would be withdrawn). The latency trace has down and commit sections; this needs one more.
2. The fraction of letter keystrokes that are swipes. If small, a wrong-glyph flash is rare.
3. Which keys in the default layouts have no legend and are not latches (the size of rank 2).
4. Whether the shipped bash, zsh and fish integration emits OSC 133 `B` (rank 1's gate needs it).

## Sources not reached

- **MessagEase**: closed source, no primary source.
- **FlorisBoard `InputEventDispatcher`**: file not found in the repository tree, so whether `sendDown`
  commits a character is unchecked. Only the layout code was read.
- **AOSP password-field key-preview suppression**: `SettingsValues` shows `mKeyPreviewPopupOn` but I
  did not trace its inputs.
- **Jota et al. CHI 2013 and Ng et al. UIST 2012 full text**: the Toronto and Microsoft PDF URLs
  failed; I used Deber et al.'s citation of their figures (64 ms, 6.04 ms, 24 ms).
- **Kaaresoja et al. 2014 full text**: abstract and the Glasgow record only.
- **Platform rule for MOVE events with changed size or pressure on a still finger** (rank 5), and
  Android's touch slop.
- **Termios on pong's kernel**, and zsh/zle behaviour: tested only on this Linux host with bash, fish,
  `cat` and Python.
- **Any primary study of echo latency for key typing**, as opposed to button feedback or dragging.
- **Take-back detector internals and `resolveTap` cost** in this repo.
- Working files are in `/tmp/claude-research-finger-down/` (`src/` fetched code, `scripts/` the two
  pty probes).
