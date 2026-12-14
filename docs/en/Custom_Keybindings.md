# Custom keybindings
<!-- asked: how do i change launcher shortcuts | my keybinding file is not working | edit bindings file -->

One file, `~/.termux/termux-launcher-bindings.conf`, changes or adds launcher shortcuts: run any
action, type text, send a key, launch an app, or chain several strokes. This page is the file's
grammar. The defaults it starts from are in [Keyboard shortcuts](Keyboard_Shortcuts.md).

## Edit and apply
<!-- asked: how do i apply new keybindings | i edited the file but shortcuts did not change | run termux-reload-settings -->

The app seeds the file on install, every line commented out, and never overwrites it. A pristine
copy is kept in `~/.termux/launcher/examples/termux-launcher-bindings.conf`. After an edit:

```sh
termux-reload-settings
```

Whatever the file binds is what the app shows: the palette's shortcut column, the shortcut card and
**Settings → Keyboard & input → Shortcut keys** all read the same bindings.

## Ctrl+Alt means the leader
<!-- asked: how do i set the leader key | my leader shortcut does not trigger | change leader key -->

In this file `ctrl+alt+` stands for the leader, whatever you chose in **Settings → Keyboard & input →
Leader** (see [Keyboard shortcuts](Keyboard_Shortcuts.md#the-leader)). `map ctrl+alt+g pane.maximise`
binds leader+`G`: the Trmx key then `G` on the launcher keyboard, Ctrl+Alt+G on a hardware keyboard,
or your own leader then `G`. Change the leader and the binding follows it. Strokes without
`ctrl+alt` (such as `ctrl+shift+v`) are typed as written.

**Settings → Keyboard & input → Shortcut keys** writes this file for you.

## Lines
<!-- asked: how do i remove a keybinding | my comment line is being treated as a command | unmap keys -->

```text
# Comments start with #.
map ctrl+alt+g pane.maximise
map --when splits-on ctrl+alt+e pane.maximise
unmap ctrl+alt+o          # removes Pop out pane from leader+O
map ctrl+alt+space>g pane.float
```

- `map <keys> <action> [arguments]` binds keys to an action.
- `unmap <keys>` removes every binding for those keys.
- `leader <stroke>` sets a prefix key (below).
- `#` starts a comment anywhere outside quotes.

## Writing keys
<!-- asked: how do i make a key chord | capital letter in binding acts different than lowercase | join key strokes -->

- A stroke is modifiers and a key joined by `+`: `ctrl+alt+r`. Modifiers are `ctrl` (or
  `control`), `alt` and `shift`, in any case.
- **An upper-case letter means Shift.** `Ctrl+Alt+R` is `ctrl+alt+shift+r`, a different binding
  from `ctrl+alt+r`. Multi-letter key names are not affected: `Left` and `left` are the same.
- Key names: `a` to `z`, `0` to `9`, `f1` to `f12`, `left`, `right`, `up`, `down`, `space`,
  `tab`, `enter`, `escape`, `backspace`, `delete`, `home`, `end`, `pageup`, `pagedown`, `minus`,
  `equals`, `plus`, and the characters `` ` `` `[` `]` `/` `\` `;` `'` `,` `.` written as
  themselves (``ctrl+alt+` ``).
- `>` joins strokes into a chord of up to 8 strokes: `ctrl+alt+space>p`.

## When a binding applies
<!-- asked: how do i limit a shortcut to split view | my splits-off binding never runs | when splits on -->

`--when` takes `always` (the default), `splits-on` or `splits-off`. From 2.0 panes are always on, so
a `splits-off` line never applies.

## Actions
<!-- asked: how do i type text with a shortcut | my shortcut only runs the first action | send text to shell -->

- **An action id** from [Command palette and actions](Command_Palette_And_Actions.md), with its
  arguments after it.
- **`send-text "…"`** types text into the focused shell. Inside quotes `\n`, `\r`, `\t` and `\e`
  (Escape) work; single quotes take the text literally.
- **`send-key <stroke>`** sends one key: `send-key ctrl+c`.
- **`pop-mode`** leaves the current mode (below).

Repeat a `map` line with the same keys to run several actions in order:

```text
map ctrl+alt+j send-text "cd ~/src\n"
map ctrl+alt+j send-text "git status\n"
```

## Arguments
<!-- asked: how do i pass arguments to a shortcut | my argument with spaces is rejected | quote shortcut arguments -->

Positional words fill an action's required arguments in order; `name=value` reaches any argument.
Values are checked, so an unknown value or a number out of range is reported rather than run.
Quote a value with spaces.

```text
map ctrl+alt+shift+w pane.rename "build logs"
map ctrl+alt+shift+i fonts.install maple-mono ligatures=never
```

## Names in the legend
<!-- asked: how do i name a shortcut in the legend | all my shortcuts show launch app | set shortcut label -->

`--label "Name"` (1 to 32 characters) is what the shortcut legend prints. Without it the legend
prints the action's title, so every app shortcut would read "Launch app". In a multi-line binding
the first label wins.

```text
map --label WhatsApp ctrl+alt+shift+a app.launch com.whatsapp
map --label "Repo status" ctrl+alt+j send-text "cd ~/src\n"
```

`app.launch` takes a package name, an app label or a stable id; an exact package match wins,
otherwise the best fuzzy match.

`contact.open` takes a contact's lookup key, then optionally `contact_id=`, and opens that
contact's card. The key stays with the contact when it is renamed, so binding contacts from the
palette, which writes both for you, is the easy way.

## Bind from the palette
<!-- asked: how do i bind a shortcut from the palette | the palette will not let me capture this key | bind from palette -->

Hold an app, a contact or an action in the palette (or press leader+`Enter` on it), then press a
key combination: `⏎` saves, `⌫` clears, `Esc` cancels. The palette writes the line under a managed
header in the bindings file, labelled with the row's name, keeps your comments and order, and
applies it at once. Binding a row again moves its shortcut instead of adding a second one.

- Rows that open a list or ask for a value cannot be bound here; write those in the file.
- A bare key is refused; add Ctrl, Alt or Shift.
- `⏎`, `Esc` and `⌫` cannot be captured. Bind those in the file.
- If the combination is taken, the palette says by what and saves anyway, replacing it.

## A prefix key
<!-- asked: how do i use a prefix key instead of ctrl alt | ctrl space opens android instead of my leader | set custom leader -->

```text
leader ctrl+space
```

Every default and custom `ctrl+alt+…` binding then also answers to the prefix followed by the same
key: `Ctrl+Space` then `Shift+P` opens the palette. The leader keeps working. A sequence you write
yourself is never overwritten, and only the first `leader` line counts. While **Android language
shortcut** is on (Settings → Keyboard & input → Hardware keyboard), `Ctrl+Space` goes to Android
instead. The **Custom** leader in Settings does the same job without editing the file.

## Modes
<!-- asked: how do i create a key mode | my mode does not exit when i press q | enter key mode -->

A key can enter a named mode, in which single keys run actions:

```text
map --new-mode nav --timeout 10 --on-unknown passthrough --on-action keep ctrl+alt+shift+v
map --mode nav h window.previous
map --mode nav l window.next
map --mode nav q pop-mode
map --mode nav escape pop-mode
```

| Option | Values | Default |
|---|---|---|
| `--new-mode` | a name: 1 to 32 of `A-Z a-z 0-9 _ . -` | |
| `--timeout` | seconds, 0 to 3600 | 2 |
| `--on-unknown` | `beep`, `ignore`, `end`, `passthrough` | `beep` |
| `--on-action` | `keep` or `end` | `keep` |

Modes can stack; `pop-mode` leaves the top one. An overlay shows a pending chord and the active
mode.

## Defaults you replace
<!-- asked: how do i override a default shortcut | my map removed close pane instead of adding | replace default binding -->

Mentioning a key sequence with `map` or `unmap` replaces **every** default for that sequence. A
line like `map ctrl+alt+w app.launch com.whatsapp` is valid, but it removes **Close pane** from
leader+`W`. Check [Keyboard shortcuts](Keyboard_Shortcuts.md) before taking a stroke; leader+`Enter`,
leader+`Tab`, leader+`Space` and leader+`1` to `0` (with and without Shift) are all taken.

## Errors and limits
<!-- asked: how do i see which binding claimed a key | my bindings file is too big and none load | check key inspector -->

- A bad line is skipped and the rest of the file still loads. Errors are logged and summarised in
  a short message.
- The file may be at most 256 KiB, 4,096 lines and 4,096 characters per line. Going over any of
  these discards the **whole file**: no custom binding loads and the defaults apply.
- **Key inspector** in the palette shows which binding claimed a key.

Keyboard swipes are not set here. They live in `~/.termux/keyboard/layout.xml`
([Keyboard](Keyboard.md#your-own-layout)); on-screen keys are Dock buttons ([The Dock](Dock.md)).
