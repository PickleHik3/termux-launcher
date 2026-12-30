# Kitty protocol and render features — inventory and rollout

Continues the Kitty feasibility study past the command palette and binding work recorded in
`action-registry-terminal-actions.md`. That covered the study's Phase 1–2; this file covers Phase 4
(protocol/render upgrades) and the first Phase 5 project (the keyboard protocol).

Status: delivered through graphics Tier 2 core — stored images, placements, crop, z-index, and the
full delete forms (slice 14), animation with terminal-driven playback (slice 16), and Unicode
placeholders (slice 17); file/shm media remain excluded. User setup and compatibility guidance are in
[`docs/en/Terminal_Modernization.md`](../../../docs/en/Terminal_Modernization.md); the cross-project
status map is [`terminal-modernization-status.md`](terminal-modernization-status.md).

## Decision

Protocol state lives with the `TerminalEmulator` in the service, not with the view, so it
survives Activity recreation for free. Policy — what a link may be opened with, whether the
cursor animates — lives in `app`, because `terminal-emulator` and `terminal-view` are shared
with upstream Termux and every line added there is rebase surface.

Two mechanisms carry the new per-cell state:

- **The packed style `long`.** Bits 11–13 became the underline style. Bits 0–10 are the
  existing attributes, 15 is `BITMAP`, so bit 14 is now the only free one.
- **Lazily allocated side tables on `TerminalRow`.** A 24 bit decoration colour and a
  hyperlink id do not fit in one spare bit. Each is an `int[]` allocated only for the rows
  that actually carry one, and cleared by `clear()` because an erased row's links are gone
  with its text.

Both are preserved by the same paths: `setChar`, `copyInterval`, reflow inside
`TerminalBuffer.resize`, and `setOrClearEffect` (DECCARA), which now re-encodes through
`TextStyle.withColorsAndEffect` instead of dropping everything it does not know about.

## Slices

- **Slice 1 — underline styles (done).** `TextStyle` gained
  `UNDERLINE_STYLE_{NONE,SINGLE,DOUBLE,CURLY,DOTTED,DASHED}` in bits 11–13, a 4-argument
  `encode`, `decodeUnderlineStyle`, and `withColorsAndEffect`.

  SGR `4:0`–`4:5` map to the styles, plain `SGR 4` is single, `SGR 21` is double (it was
  previously logged as unknown), `SGR 24` and `SGR 0` clear. An unknown style such as `4:9`
  draws a single underline rather than nothing, which is what the specification asks of a
  terminal that does not know it. `mUnderlineStyle` is saved and restored with the cursor.

  `CHARACTER_ATTRIBUTE_UNDERLINE` is kept in step with the style field by
  `setUnderlineStyle`, so DECCARA and any code that only knows the attribute bit still work.
  The renderer treats "bit set, style NONE" as single for exactly that reason.

  `TerminalRenderer` draws the geometry itself instead of `Paint.setUnderlineText(boolean)`,
  which can only draw one straight line: rects for single and double, a `Path` wave for
  curly, and `drawLine` with a cached `DashPathEffect` for dotted and dashed — `drawLine` is
  the one form hardware acceleration accepts a path effect on across all supported API
  levels. Every variant is clamped between the baseline and the bottom of its own cell so a
  decoration never bleeds into the row below.

- **Slice 2 — decoration colour (done).** SGR 58 was already fully parsed into
  `mUnderlineColor` and read nowhere. It is now written per cell into the row's decoration
  table and used as the underline colour, falling back to the cell's foreground.
  `TextStyle.DECORATION_COLOR_DEFAULT` is the "follow the text colour" sentinel that SGR 59
  restores; `SGR 0` now resets it too, which it did not before.

- **Slice 3 — OSC 8 hyperlinks (done).** `TerminalHyperlinks` is the per-session link pool:
  cells store a small id, the pool holds the URI once. Ids are interned by `(id, uri)` so a
  link spanning many cells and several runs costs one string, which is what the `id=`
  parameter is for.

  Bounded on purpose, since escape sequences are untrusted input: 4096 links per session and
  2083 characters per URI, and a URI containing a control character is rejected outright
  rather than percent-decoded. A full pool degrades to plain text — the cells render normally
  and are simply not clickable — instead of pushing the session toward an lmkd kill. The pool is
  dropped on `reset()`. When all 4096 ids are occupied, one saturation-only sweep walks the live
  main and alternate buffers, preserves every referenced id without renumbering cells, and reuses
  unreachable holes. There is no scan on normal scroll, erase, or reflow. `CSI 3 J` deliberately
  does not clear the pool, as cells still on screen may reference those links.

  Activation is policy and lives in `app`: a tap on a linked cell opens a dialog showing the
  full target, because unlike the URL regex path the target is chosen by the application and
  need not resemble the text that was tapped. Only `http, https, mailto, tel, sms, geo, ftp,
  ftps` get an Open button; anything else — `file:` in particular, which either leaks an
  app-private path or throws `FileUriExposedException` — can only be copied.

  Linked cells are underlined when they have no underline of their own, since touch has no
  hover to reveal them on.

- **Slice 4 — cursor trail (done, redesigned).** Originally a hand-rolled convex-hull streak
  (`CursorTrail`) for an in-pane move, separate from a hand-rolled kitty-law smear
  (`PaneMotionOverlayView.flyCursor`) for a pane switch. Replaced with a single, line-for-line
  port of kitty's own `kitty/cursor_trail.c`: `terminal-view`'s `KittyCursorTrail` is the
  engine — pixels and floats only, no Android types, JVM-tested in `KittyCursorTrailTest` — and
  `PaneMotionOverlayView` is its one instance for the whole terminal place. To the engine a pane
  switch is no different from a cursor jumping across one pane: both are just its target rect
  changing, pulled fresh every animated frame from the focused pane's cursor shape (block/hollow
  the full cell, beam the left quarter, underline the bottom quarter — whatever
  `TerminalRenderer` actually draws).

  The engine's own law, ported rather than approximated: four corners, each easing toward its
  own target corner at a rate kitty derives from how much that corner leads the direction of
  travel (`dot` product, min-max normalised across the four, `decay_fast` for the leader,
  `decay_slow` for the trailer); `cursor_trail`'s delay before a new target is picked up at all;
  `cursor_trail_start_threshold` to skip a move too small to be worth animating; opacity that
  rises and falls with DECTCEM on `decay_slow`; and `needs_render` staying true for one extra
  frame after every corner has actually settled. `TerminalEmulator.getCursorPositionChangedAtMillis()`
  is the new timestamp `append()` stamps only when a call actually moved the cursor, which is what
  the delay gates on.

  Read from `~/.config/kitty/kitty.conf` as tunables, not as the on/off switch: `cursor_trail`
  (a positive value only — kitty's own 0-disables use of it is not this app's switch, which stays
  the preference below), `cursor_trail_decay`, `cursor_trail_start_threshold` and
  `cursor_trail_color` (`none` falls back to the cursor's own colour). Parsed by
  `TerminalFontConfig` alongside the font directives it already reads from the same file, and
  applied to `PaneMotionOverlayView` wherever the font config is reloaded.

  On or off is still decided in `app` by `TermuxTerminalViewClient.applyCursorTrailPolicy`: the
  `terminal_cursor_trail` preference (default on), `PowerManager.isPowerSaveMode()`, and now also
  the pane layer's own reduce-motion check — off means no trail at all, for either kind of move.
  `appearance.toggle_cursor_trail` flips the preference and reports the value it moved to;
  `terminal.state` reports it. `TerminalView` no longer draws anything itself: it only reports,
  through the `TerminalView.CursorTrailListener` its pane controller installs, that its cursor may
  have moved or hit a discontinuity (session switch, resize/reflow, scroll/prompt jump, entering
  text selection) — the trail itself is drawn once, above every pane, by the layer that already
  draws the closing-pane ghost.

- **Slice 5 — OSC 133 shell integration (done).** A row carries one mark
  (`TerminalRow.MARK_{PROMPT,COMMAND,OUTPUT}_START`), stored on the row so it follows it
  through the circular buffer and into history for free. Reflow moves a wrapped row's mark to
  the first of the rows it becomes. Blanking a full row clears its mark, which is what makes
  `CSI 2 J` drop them.

  `OSC 133;D` records the exit status, tolerating the trailing `key=value` parameters shells
  add and leaving the status unknown rather than failing the sequence on garbage.
  `hasShellIntegration()` reports whether any mark was ever seen, which is how the app tells
  "no more prompts" apart from "this shell emits no marks".

  `terminal.jump_previous_prompt` / `terminal.jump_next_prompt` scroll to the closest marked
  row. They carry `REQUIRES_SESSION` but not a "needs marks" predicate — no such condition
  exists in `ActionContext` — so they report `409 no_prompt_mark` at execution time with a
  message that distinguishes the two causes.

  **Shipping the shell scripts is deliberately not part of this slice**, only the path they will
  live at (see below). fish 4 already emits marks with no setup, which is what the device pass was
  run against. For bash and zsh, the minimum is a `PS1` that brackets the
  prompt: `\033]133;A\033\\` before it and `\033]133;B\033\\` after.

- **Slice 6 — kitty keyboard protocol (done).** `KittyKeyEncoder` holds the encoding and the
  Android key code table; `TerminalEmulator` holds the negotiation.

  All five progressive enhancement flags are implemented, because the specification asks
  terminals not to implement a subset: disambiguate, report events, report alternate keys,
  report all keys, report associated text. `CSI = flags ; mode u` sets them (mode 1 replaces,
  2 sets bits, 3 clears bits), `CSI > flags u` pushes, `CSI < number u` pops, `CSI ? u`
  answers `CSI ? flags u`. Undefined flag bits are dropped rather than stored.

  The main and alternate screens keep **separate flags and separate stacks**, as required, so
  an editor can change the mode on the alternate screen without knowing what the shell set on
  the main one. Each stack holds 16 entries and evicts its oldest on overflow; popping an
  empty stack resets the flags.

  `encode` is three-valued and that is the whole design: `null` means "not the protocol's
  business, use `KeyHandler`", `""` means "the protocol says this event produces no bytes, so
  swallow it rather than falling through", and anything else is the bytes. That is what keeps
  legacy behaviour exactly intact for the enhancements a program did not ask for.

  Deliberate details, each from the specification rather than convenience:
  - Enter, Tab and Backspace keep their legacy bytes unless all keys are reported, so a user
    can still type `reset` after a program exits without clearing the mode. Escape does not —
    disambiguating it is the point.
  - The key number is always the **unshifted** code point: `ctrl+shift+a` is `CSI 97;6u`,
    never `CSI 65;…`.
  - `CSI A` for an unmodified arrow, `CSI 1;5A` when modified: the number is 1 by default and
    must be omitted when the modifier field is absent.
  - F3 is `CSI 13~`, never `CSI R`, which would collide with the Cursor Position Report.
  - Lock modifiers are stripped from text-producing keys unless all keys are reported.
  - Modifier keys report themselves only under all-keys reporting.
  - Only the base-layout alternate is missing: Android exposes no PC-101 physical mapping to
    derive it from. The shifted alternate is reported, and only when shift is held.

  `TerminalView.handleKittyKeyEvent` runs after the client's own bindings, so app shortcuts
  keep winning, and before the legacy encoders. Text the layout composes (Alt Gr characters,
  dead keys and the key after one) falls through to the legacy path, which owns
  `mCombiningAccent` and sends it as plain text, also under all-keys reporting, where the protocol
  would have a key event instead. `onKeyUp` consults the encoder as well, since release events
  exist only in this protocol.

- **Slice 8 — key inspector (done).** `TerminalKeyInspector` is the in-app equivalent of kitty's
  `kitten show-key`, and closes the last open item from the study's Phase 2. For each key event it
  reports three things that no existing tool shows together: what Android delivered (key code, scan
  code, device, modifiers with the protocol's own modifier value, active keyboard flags), which
  registry binding claimed it, and the exact bytes that reached the shell in `cat -v` notation.
  Android's key logging shows the event but not the encoding; `cat -v` shows the bytes but neither the
  event nor a stroke the app swallowed before the shell could see it.

  **The panel is not focusable, and that is the whole design constraint.** A dialog would take input
  focus, the terminal would stop receiving key events, and the inspector would have nothing left to
  inspect. It is a `FrameLayout` child of `terminal_root_container` with
  `descendantFocusability="blocksDescendants"`, and the close button is clickable but explicitly not
  focusable for the same reason.

  The bytes are reported from `TerminalView` rather than recomputed: a new `KeyInputProbe` — one
  nullable field and four call sites, null in normal use — fires at the three places key input is
  written, tagged `kitty`, `keyhandler` or `text`. Recomputing would mean a second implementation of
  the encoders that could disagree with the real one, which is exactly the failure a diagnostic must
  not have.

  `app.key_inspector` toggles it and is deliberately **bound to nothing**: an inspector that needs a
  chord to open cannot report that chord's own events. `TermuxActivity.onDestroy` closes it, since the
  overlay holds the Activity strongly.

  Verified on device in one pass: `KEYCODE_F5` reported `kitty: ^[[15~`, `ctrl+p` reported
  `kitty: ^[[112;5u`, `q` reported `text: q`, `KEYCODE_DPAD_UP` reported `kitty: ^[[A`,
  `ctrl+alt+v` reported `binding: ctrl+alt+v -> pane.split_vertical` followed by "nothing written to
  the shell", and every release and modifier-key event reported the same. The terminal kept focus
  throughout, which is what makes the reporting possible at all. The `kitty=5` field also showed fish
  4 pushing its own flags (disambiguate plus alternate keys) with no configuration.

- **Slice 7 — one duplicated tool list removed (done).** `LauncherCtlApiServer`'s execute
  route held a **third** copy of the terminal tool list, and a tool absent from it answered
  `501 not_implemented` while being advertised and executable everywhere else — which is
  exactly how the two new jump actions failed on their first device run. That case list is
  now `if (TerminalActionDispatcher.handles(name))`, so the route cannot drift from the
  registry again.

- **Slice 9 — bash and zsh shell integration scripts (done).** App-managed scripts are installed
  idempotently at `~/.termux/shell-integration/termux-launcher.{bash,zsh}` on every process start and
  again after first-install bootstrap completion. Matching files are not rewritten, unrelated files
  in the directory are left alone, and the installer does not edit `.bashrc` or `.zshrc`.

  Users opt in with `source ~/.termux/shell-integration/termux-launcher.bash` from `.bashrc` or the
  corresponding `.zsh` file from `.zshrc`. Both scripts emit `OSC 133;D;<status>` before the next
  prompt, `OSC 133;A` at its start, and `OSC 133;C` before command execution. They deliberately do
  not emit `B` at the end of a one-line prompt: a `TerminalRow` holds one mark, so `B` on the same row
  would replace `A` and make prompt jumping lose that prompt.

  Bash prepends a status-preserving entry to either the string or array form of `PROMPT_COMMAND` and
  uses `PS0` for the command mark. Zsh appends named `precmd` and `preexec` hooks without replacing
  existing hook arrays. Both are guarded against duplicate sourcing.

- **Slice 10 — frame time, allocation, and dropped-frame counters (done).** The Activity window now
  records Android `FrameMetrics` totals, draw durations, deadline misses, and listener-overrun
  reports on a dedicated callback thread. Every visible `TerminalView` also records its own render
  duration and active-frame interval into fixed 240-sample rings, so the draw hot path allocates no
  benchmark objects. Gaps over 250 ms are treated as idle and excluded from pane frame-time
  percentiles.

  `terminal.state` exposes the results under `performance`: measurement duration, process-wide ART
  allocated-byte and GC deltas, whole-window frame metrics, and per-pane renderer metrics. Supplying
  `{"resetPerformance": true}` establishes a common zero point for the window, allocation counters,
  and all currently visible panes before returning state. Allocation/GC runtime stats and percentile
  sorting happen only when state is queried, outside the renderer hot path.

  `jankyFrames` means a measured window frame exceeded its Android deadline (or the display refresh
  budget on Android 7–11). `estimatedDroppedFrames` is a duration/budget estimate, while
  `metricsReportsDropped` separately reports samples Android could not deliver to the listener; none
  of these fields claims SurfaceFlinger presentation telemetry. Pane active-frame intervals are only
  comparable while drawing is active, and process allocation covers the whole app rather than just
  terminal rendering.

- **Slice 10a — the counters were read, and they close the renderer question.** Pong (A065,
  Android 16, 120 Hz so an 8.333 ms budget). Counters reset, then a sustained glyph-heavy workload
  (900 iterations of wide mixed-width lines) held drawing active for 36.3 s and produced 143 window
  frames / 129 pane draws:

  | Metric | Value |
  |---|---|
  | Frame budget | 8.333 ms |
  | Window frame: avg / median / p95 / max | 11.77 / 10.57 / 22.00 / 26.51 ms |
  | Window **draw**: avg / median / p95 / max | 2.38 / 2.45 / 3.23 / 5.18 ms |
  | Pane **render**: avg / median / p95 / max | 2.44 / 2.36 / 3.10 / 5.00 ms |
  | `slowDraws` | 0 |
  | `jankyFrames` / `estimatedDroppedFrames` | 21 / 27 of 143 |
  | Allocation / GC | 12.19 MB over 36.3 s (~336 KB/s), 0 collections |

  A shorter 40 000-line scroll run agreed: draw avg 2.66 ms, max 5.80 ms, `slowDraws` 0.

  **Reading:** Canvas glyph drawing costs about 29% of the frame budget typically and 62% at its
  worst, with zero slow draws, and allocation produced no GC at all in 36 s. Total frame time does
  exceed the 120 Hz budget at the median, but the excess is outside draw — measure/layout/input and
  other UI work — and swapping the glyph renderer cannot recover time that is not spent drawing
  glyphs. At a 60 Hz budget the median frame would sit inside the deadline entirely.

  **Gate outcome:** the study's condition for starting the explicit OpenGL ES / Vulkan renderer was
  that "frame time, allocation, or power cannot be fixed within Canvas". These numbers do not meet
  it, and the GPU renderer additionally owes accessibility, IME positioning, and selection snapshots.
  Recommend closing that XL item as not justified by measurement rather than leaving it open, and
  attributing any future frame-time work to the non-draw portion of the frame. Re-measure if the
  draw percentiles or GC counts move materially.

- **Slice 11 — escape parser fuzzing and per-sequence limits (done).** Every variable-length parser
  now has a finite contract. CSI payloads stop after 256 code points in addition to the existing
  32-argument/9999-value caps. OSC and ordinary DCS accumulators stop at 16,384 UTF-16 units, and
  ignored APC stops after 16,384 code points; OSC 52 is allowed roughly 100 KiB for base64 clipboard
  data, while iTerm image OSC and sixel DCS use the existing bitmap-memory ceiling as their larger
  limit. Checks account for supplementary Unicode code points without crossing a buffer boundary.

  CAN and SUB now cancel APC as well as the other parser states and run the same cleanup path.
  Aborted and completed strings clear their accumulator, oversized backing arrays are trimmed, and
  an interrupted sixel decode releases its partial bitmap. After a limit is exceeded the offending
  code point is discarded and subsequent plain text is parsed normally, matching the old overlong
  DCS recovery behaviour.

  `EscapeSequenceFuzzTest` mutates raw bytes around CSI, OSC, DCS, and APC introducers, varies BEL,
  ST, CAN, SUB, and missing terminators, splits every case at random byte boundaries, then checks all
  screen invariants and parser recovery. Its seed, case count, and maximum input length are system
  properties; `project-docs/verification/fuzz-terminal-escape-parser.sh [seed] [cases] [max-bytes]`
  is the repeatable entry point. The normal suite runs 750 fixed-seed cases, while the completion
  pass ran 5,000 cases with seed `1592639710` and 4096-byte inputs.

- **Slice 12 — multiple cursors protocol (done).** `CSI > ... SP q` now implements kitty's
  support query, coordinate forms, rectangle add/remove, main-cursor point form, cursor shapes, and
  cursor/text colour controls. Extra cursors are emulator-owned state, survive Activity recreation,
  remain fixed when scrollback moves, and are cleared by reset, full-screen erase, or screen switch.
  The Canvas renderer draws them after the base line pass so they do not disturb normal batching;
  wide cells, block/bar/underline shapes, reverse video, special colours, and cursor blink are
  handled. Seven protocol tests cover queries, coordinates, rectangles, colours, scrolling, and
  cleanup.

- **Slice 13 — kitty graphics Tier 1 (done).** APC `ESC_G...ESC\\` now supports canonical
  capability queries, direct PNG transmit, chunking, transmit-and-display, cursor placement,
  cell scaling, cursor-movement suppression, image IDs/acks, quiet modes, and deletion. Unsupported
  Tier 2 media/actions return a bounded protocol error rather than falling through or allocating.

  Base64 input, in-flight transfers, decoded session memory, controls, and dimensions are all
  capped. PNG header validation happens before decode; decoding/scaling runs on one daemon worker,
  and the final placement is posted back through the session's serialized terminal-update path.
  Existing Sixel/iTerm bitmap storage was reused, with explicit bitmap recycling and a corrected
  pixel-vs-byte resize allocation. Eight JVM tests pin parsing, queries, chunking, limits, quiet
  modes, deletion, and non-graphics APC behavior.

  Pong device verification transmitted a 12-by-6-cell pink/green checkerboard to the active PTY,
  observed `Gi=4242;OK`, visually confirmed display, deleted it, and found no app-process fatal,
  bitmap, or protocol error. The temporary local/remote payloads and test process were removed.

- **Slice 13a — real-client pass, two protocol bugs fixed.** The hand-written checkerboard above was
  self-consistent, which is exactly why it proved less than it looked. Running the real clients
  packaged for Termux found two defects that a first-party payload could not:

  - **`q=2` did not suppress success replies.** The check compared `quiet` to `1` and `2` exactly, so
    a `q=2` command still wrote `OK`. Per the protocol `q=1` suppresses success and `q=2` suppresses
    everything. The reply goes to the tty, and with no application reading it, it lands in the
    shell's input line: on device this left `Gi=888985473;OK` in the prompt and broke the next fish
    command outright. The existing test only covered `q=2` with a *failure*, which was suppressed
    correctly, so the bug sat in the gap.
  - **A control-only command was rejected.** The parser required a `;`, answering
    `EINVAL:missing payload separator` when it was absent. The payload is optional, so this rejected
    well-formed input — including the canonical delete form `ESC_G a=d ESC\`, which meant the
    `action == 'd'` branch was unreachable in its most common spelling. Every existing test wrote the
    separator, so again nothing caught it.

  Both are `KittyGraphicsProtocol` fixes with new tests (11 in `KittyGraphicsProtocolTest`).

  **Client outcome.** `kitten` is not packaged for Termux, so `kitten icat` is unavailable; `chafa`
  and `timg` were used instead, and both emit genuine `ESC_Ga=T` sequences. `timg` (`-p k`) sends
  inline PNG (`f=100`, single chunk, image id) and now renders correctly and silently. `chafa`
  (`-f kitty`) sends raw RGBA (`f=32`) as a control-only header plus 296 continuation chunks; after
  the fixes it is cleanly and silently declined, because **Tier 1 is PNG-only by design**. That is
  the honest state: chafa cannot be displayed until Tier 1 accepts raw pixel formats, and chafa has
  no PNG mode to fall back to.

  **This matters for the Tier 2/3 gate**, which was worded as "only after Tier 1 has been proven
  against real clients". Tier 1 is now proven against one real client and shown to structurally
  exclude another — not because of a bug, but because of the PNG-only scope decision. Accepting
  `f=24`/`f=32` raw pixel data is a smaller and better-motivated next step than any of Tier 2's
  image-management features, and should be sequenced first.

- **Slice 13b — raw pixel formats (done).** Tier 1 display now accepts `f=24` (RGB) and `f=32`
  (RGBA, straight alpha) in addition to PNG, including `o=z` zlib-compressed payloads, which closes
  the gap slice 13a identified: `chafa -f kitty` now renders. The support query already validated
  both raw formats, so a client that probed honestly was told yes and then refused at display time.

  The PNG and raw paths share one display tail (`submitDecode`): bound checks, cursor advance, and
  the off-thread decode-and-scale, with a per-path bitmap producer. Raw decode goes through two pure
  static helpers, `rawPixelsToArgb` and `inflate`, kept free of Android types so JVM tests cover
  them directly (`Bitmap` construction itself is only exercised on device, since the module tests
  run with `returnDefaultValues`). Deliberate details:

  - A raw header must carry `s` and `v`, and `s*v*4` is checked against the session decode limit at
    header time, so a doomed transfer is refused before its chunks are accepted rather than after.
  - An uncompressed payload whose size disagrees with `s*v` is answered synchronously; a compressed
    payload can only be measured after inflation, so its mismatch answer comes from the worker.
  - `inflate` requires the stream to produce exactly the expected byte count — a stream that is
    short, over-long, or trailing-garbage is one `EINVAL`, bounded by the existing decode ceiling.
  - Unknown `o=` values are `ENOSYS:unsupported compression` at accept time, not a garbled image.
  - The format rejection message became `ENOSYS:unsupported image format` (there is no PNG-only
    scope left to cite), and the query path now inflates `o=z` probes before validating size.

  Device pass (2026-07-29, Pong, `com.termux` debug upgraded in place, fish): `chafa -f kitty`
  (raw RGBA, control-only header + continuation chunks, `q=2`) renders correctly and silently next
  to `timg -pk` (PNG) in one script run; a hand-rolled `o=z` RGBA transfer with `i=` answered
  `Gi=77;OK`, and a half-transparent zlib image scaled by `c`/`r` composited correctly over the
  wallpaper, confirming straight-alpha conversion. App-scoped logcat had no fatal exception,
  OOM, or emulator error. One earlier probe's malformed ST (a `printf` octal mistake) left reply
  bytes in the shell's input line — probe defect, useful reminder that unconsumed `i=` replies land
  in the prompt exactly as the q=2 bug's replies did.

- **Slice 14 — graphics Tier 2 core: stored images and placements (done).** `a=t` and `a=p` are
  implemented; the PNG-only-then-raw display pipeline above now feeds a bounded image store
  (`KittyImageStore`: 32 MiB / 256 images, ENOSPC over eviction, cleared by RIS but not by screen
  clears, which only drop placements). Image numbers (`I=`) resolve latest-wins, and an `I=`-only
  transmission is assigned a free id that the reply reports (`i=<id>,I=<n>;OK`), which is what
  `kitten icat` relies on.

  **The ordering design is the part worth reading.** Transmission completion *reserves* the image —
  id, number, dimensions, byte budget — synchronously on the update thread while pixels decode on
  the worker, so an `a=p` arriving next in the stream resolves the image and validates its source
  rectangle synchronously (a JVM test pins this with the decode still in flight). The placement's
  own pixel work is bounced decoder→update→decoder so it runs strictly after the transmission's
  completion lands. Store and placement never share a bitmap instance — the placement layer
  recycles; the store only drops references — so a recycle can never corrupt the store.

  Placements support source rectangles (`x,y,w,h`, clamped by `computeCrop`), cell scaling (`c,r`),
  sub-cell pixel offsets (`X,Y`, composited into transparent padding), placement ids (`p=` replaces
  its own (i,p) pair; unidentified placements are additive), and z-index. **z is stamping priority,
  not compositing**: the cell model shows one owner per cell, so a higher z takes the cell, and a
  negative z never overwrites visible text — kitty's draw-under-text becomes keep-the-text. A z<0
  placement whose every cell is withheld fails placement rather than storing an invisible bitmap.

  All delete forms except animation frames are implemented: `a/A`, `i/I` (with optional `p=`),
  `n/N`, `c/C`, `p/P`, `q/Q`, `x/X`, `y/Y`, `z/Z`; uppercase also frees the targeted stored data.
  Intersection forms delete the whole intersecting placement via a scan-then-delete-by-membership
  double pass — a single filter pass would miss the placement's cells left of and above the match.
  `d=a` with an explicit `i`/`I` keeps the legacy id-scoped meaning. Still out of scope, each with
  a bounded `ENOSYS`: animation (`a=a/f/c` — needs a render loop the terminal does not have),
  Unicode placeholders (`U=1`), and file/shared-memory media (`t=f/t/s` — filesystem paths in
  escape sequences are a security decision, not a parser feature).

  **One renderer defect found and fixed on device**: a row mixing text and image cells dropped the
  text run accumulated to the left of the first image cell — `TerminalRenderer` reset the run
  trackers without flushing them (plus two off-by-ones in the reset). Invisible for Tier 1, routine
  under z<0. The fix flushes the pending run before drawing the image cell.

  Device pass (2026-07-29, Pong, `com.termux` debug, fish): stored a 64x32 two-colour RGBA via
  `a=t o=z`, placed it twice (`p=1` full, `p=2` cropped to the right half — rendered pure red),
  deleted `p=1` by id+placement leaving `p=2` intact; `I=9`-only store answered `i=1,I=9;OK`
  (captured via `cat -v`); z=-1 placements kept text glyphs and filled blank cells around and below
  them, before and after the renderer fix. End-to-end: **yazi detected KGP and previewed images**
  through store/place/delete cycles — hovering a PNG rendered it, moving to a JSON file replaced it
  with a text preview, no ghost images, and app-scoped logcat stayed clean throughout.

- **Slice 15 — glyph overhang no longer clipped by neighbour backgrounds (done).** Nerd Font and
  powerline glyphs keep advance = 1 cell but their ink often overhangs it. Runs were drawn
  left-to-right, each painting background rect then text, so the next run's fill painted over the
  previous glyph's overhang — clipped right edges, but only when the neighbour had a non-default
  background (powerline prompts), which is why the symptom came and went.

  Fix: backgrounds and the cursor block for the whole frame are painted before any glyph. The
  per-run scale matrix cancels out for rectangles, so cell backgrounds are exactly cell-aligned and
  the new pass (`drawRowBackgroundAndCursor`) needs no font configuration or shaping — it walks the
  row by code point, merges adjacent equal fills into one rect, and skips default backgrounds
  exactly as before. Colour resolution (palette, bold-is-bright, reverse video) moved into one
  shared `resolveRunColors` so the two passes cannot disagree. The glyph pass keeps its structure;
  `drawTextRun` grew a `drawBackgroundAndCursor` flag, true only for the extra-cursor overlay,
  which still draws its own rects because it runs after everything.

  `test-terminal-protocols.sh` gained an overhang section. Device pass (2026-07-29, Pong,
  `com.termux` debug upgraded in place): powerline arrows and gear icons directly against filled
  cells kept intact right edges, including a four-arrow powerline stack with per-cell colours;
  default-background controls unchanged; cursor and prompt normal; no app-scoped fatal in logcat.

- **Slice 16 — graphics animation: terminal-driven GIF playback (done).** The one Tier 2 exclusion
  slice 14 kept — "needs a render loop the terminal does not have" — implemented as `a=f` (frame
  transmission), `a=a` (control), `a=c` (frame composition), and `d=f`/`d=F` (frame deletion),
  ported against kitty's `graphics.c` rather than the spec alone, because the spec's compose
  section documents its own offsets backwards (`x,y` is the destination, `X,Y` the source — the
  implementation and the spec's own example agree, the prose does not).

  Frames live on `KittyImageStore.Entry` (root frame = the entry's own bitmap) under a separate
  64 MiB / 512-frames-per-image quota, kitty's separate-frame-quota model. Frame data composes
  onto a canvas — a previous frame (`c=`), the frame being edited (`r=`), or a `Y=` background
  colour — via a pure `composeRegion` int[] helper (straight-alpha source-over or `X=1` replace),
  JVM-tested like the other pixel helpers. New frames default to kitty's 40 ms gap; `z<0` is
  gapless; the root frame's gap is set by `a=a,r=1,z=...`, which is what real clients do.

  **The render loop.** `TerminalOutput` gained `postTerminalUpdateDelayed` (session: main-thread
  handler + screen-update notify; default: drop, so JVM tests drive advancement explicitly). One
  tick is armed for the earliest deadline across all running animations; each tick advances due
  frames through `advanceAnimation` — a port of kitty's `scan_active_animations`: gapless frames
  skipped, loop counting on wrap (`v=1` forever, else `v-1`), loading mode waits at the end
  instead of looping, and a waiting loading-mode animation reports no deadline so the scheduler
  cannot spin at 1 ms.

  **The flip is a bitmap swap, not a restamp.** Placements now carry their crop/scale/offset
  transform (`TerminalBitmap.kittyTransform`); a flip draws the new frame into the placement's
  spare buffer off-thread (one `drawBitmap` with src/dst rects) and swaps it in as the displayed
  bitmap on the update thread. Cells are untouched, so a flip cannot flicker, and the two buffers
  rotate so steady-state playback allocates nothing. The update thread is the render thread, so
  the swap cannot tear. Displaced immutable bitmaps are dropped to the GC, never recycled.
  Client-driven animation (`a=a,c=N`, how mpv-style players work) re-renders immediately, and new
  placements of an animated image start from its current frame, not the root.

  Matching kitty exactly: a successful `a=a` sends **no reply**; `d=f` on an image with no extra
  frames is a no-op while `d=F` deletes the whole image; deleting the root frame promotes frame 2.
  Frame chunks must repeat `a=f`, so `isContinuation` accepts it alongside `m`/`q`.

  Tests: `KittyImageStoreTest` grew the advance/loop/gapless/loading/removal state-machine pins
  (10 total), `KittyGraphicsProtocolTest` the synchronous protocol surfaces and `composeRegion`
  math (33 total); the full emulator suite is 283 in both variants.

  Device pass (2026-07-29, Pong, `com.termux` debug upgraded in place): a hand-rolled 4-frame
  animation cycled colours on the terminal's clock with the sending script exited; a 10-frame
  128x96 GIF converted to chunked raw-RGBA `a=f` transmissions (the exact byte shape `kitten
  icat` emits) played at its 200 ms gaps through `cat` of a file — four spaced screenshots show
  four distinct frames, stable placement, clean prompt, no app-scoped logcat errors. `kitten`
  itself was tried on-device and crashes in its own runtime before reaching the terminal
  (seccomp register dump), so it cannot be the verification client on Android; the byte-stream
  replay stands in for it. `test-terminal-protocols.sh` gained a self-contained animation section.

- **Slice 17 — Unicode placeholders and configurable TERM (done).** `U=1` now creates an invisible
  virtual placement prototype instead of stamping bitmap ownership into screen cells. U+10EEEE
  therefore remains ordinary text that tmux, Neovim, and other Unicode-aware hosts can move and
  redraw; `TerminalRenderer` recognizes the grapheme and draws the referenced stored image through
  that cell. The renderer aspect-fits and centers the image in the declared `c` by `r` box, clips
  every draw to its cell, reads the current animation frame, and draws the cursor last.

  `KittyUnicodePlaceholder` is pure Java and owns the fixed 297-code-point alphabet from kitty's
  `rowcolumn-diacritics.txt`. It decodes row, column, the optional most-significant image-id byte,
  the low 24 bits from foreground colour, and placement id from underline colour. The three
  specified left-cell inheritance forms require immediate adjacency and exact encoded-colour
  matches, so a scroll boundary or overlapping style cannot silently borrow unrelated state.
  Identified virtual placements replace their `(image, placement)` predecessor; `d=i/n` removes
  their prototypes while lowercase deletion keeps stored pixels, and retransmission removes them
  with the image.

  The same slice adds `terminal-term` to `termux.properties`. `xterm-256color` remains the default;
  `terminal-term = xterm-kitty` changes new Termux environments after settings reload. Resolution
  and validation are pure Java, and per-launch environment entries are merged after the default so
  an explicit caller value is not clobbered.

  JVM coverage lives in `KittyUnicodePlaceholderTest`, the virtual-placement protocol cases in
  `KittyGraphicsProtocolTest`, and `TerminalTermTest`. Android Canvas rendering and real tmux plus
  Neovim plugin behavior remain device checks because local JVM tests cannot execute a real Canvas.

## User config path

Decided 2026-07-27: everything this roadmap needs to write for the user goes under
**`~/.termux/`**, which already holds this fork's own files and is the same path in both shipped
editions. That answers the study's fork-specific constraint — the shell integration scripts and the
workspace definitions no longer need a path decision before they can be built, and neither ends up
in a `com.termux`-specific location that a later `io.vaj.tl` user would have to be migrated out of.

The shell scripts use `~/.termux/shell-integration/termux-launcher.{bash,zsh}`; fish 4 emits the
marks itself and needs no file. Workspace definitions use `~/.termux/workspaces/<name>.json`.

## Verification

`project-docs/verification/test-terminal-protocols.sh` prints every rendition and protocol
covered here into a terminal for eyeballing.

Unit tests: `UnderlineStyleTest` (16), `HyperlinkTest` (19), `ShellIntegrationTest` (11),
`KittyKeyboardProtocolTest` (29), `TerminalKeyInspectorTest` (6), `CursorTrailHullTest` (6), and
`TermuxShellIntegrationInstallerTest` (2), `TerminalFrameMetricsMonitorTest` (3), and
`TerminalRenderMetricsTest` (3), `EscapeSequenceLimitTest` (7),
`EscapeSequenceFuzzTest` (1 harness test, 750 default cases), `MultipleCursorsProtocolTest` (7),
`KittyGraphicsProtocolTest` (27, including raw-format, compression, placement, delete-form, and
pure-helper coverage), and `KittyImageStoreTest` (6).
The complete `terminal-emulator` (273 tests), `terminal-view` (15 tests), and `:app` (598 tests)
suites pass with 0 failing in both debug and release variants. (The former "48 environmental
failures" baseline was a misdiagnosis and is fixed — see `terminal-modernization-status.md`.)

Device pass (2026-07-27, one build, `com.termux` debug, fish 4 as the shell):

- All six underline variants render distinctly, and the decoration colour is honoured in both
  indexed (`58;5;9`) and truecolor (`58;2;0;180;255`) form.
- An OSC 8 run is underlined and the text after it is not.
- `terminal.jump_previous_prompt` scrolled to `topRow -1`, then reported
  `409 no_prompt_mark` with nothing further back; `jump_next_prompt` returned to `topRow 0`.
- `appearance.toggle_cursor_trail` flipped false then back to true, with `terminal.state`
  tracking it. It needs `"confirm": true` on the remote surface, like the wallpaper toggle.
- At this slice's device pass, `/v1/agent/tools` reported 58 (57 static + 1 MCP) with all three
  new tools present. Later slices add more registry actions; this is a historical verification count.
- With `CSI = 1 ; 1 u` set, `cat -v` received `^[[?1u` for the query, `^[[112;5u` for
  `ctrl+p`, `^[[97;5u` for `ctrl+a`, and `^[[15~` for F5.

One bug the device pass found and fixed: `jumpToPrompt` returned true after clamping to a
`topRow` it was already on, reporting a scroll that had not happened. It now returns false
when the target row is already the top row.

Device pass (2026-07-28, `com.termux` debug upgraded in place): the installer created both files
with owner-only permissions without touching the existing `~/.termux` contents. Bash 5.3.9 and zsh
5.9.2 passed syntax checks and emitted `D;1`, `A`, and `C` in order; pre-existing `PROMPT_COMMAND`,
`precmd_functions`, and `preexec_functions` entries survived, and sourcing each file twice installed
only one copy of its hooks. The repeatable check is `project-docs/verification/test-shell-integration.sh`.

Device performance pass (2026-07-28, same package upgraded in place): after resetting through
`terminal.state`, toggling the toolbar twice generated 25 whole-window frames and 21 pane draws.
The response contained non-zero frame/render percentiles, five deadline misses, six estimated
window drops, an 840,608-byte process allocation delta, and no dropped listener reports or GC; the
toggle ended in its original state. A preceding font-size stress pass made Pong change refresh modes
(90 Hz to 120 Hz), which found and fixed a stale display-budget snapshot. The final pass reported
the current 11.111 ms budget consistently at the window and pane levels, and app-scoped logcat had
no fatal exception or metrics-monitor error.

Parser-hardening device smoke (2026-07-28, final debug APK upgraded in place): `com.termux` launched
and its app-scoped log had no fatal exception, emulator error, out-of-memory, or bounds failure.
Pong was behind its secure keyguard, so the Activity was resumed underneath the lock screen but no
interactive terminal session was created; the oversized-stream oracle is therefore the 228-test JVM
suite and 5,000-case fuzz pass rather than a claimed on-device parser exercise.

## Not started

Everything remaining from the study, including the items this file deferred, is listed in
`backlog.md`. It is kept there rather than here so there is one list to read and one list to
maintain.
