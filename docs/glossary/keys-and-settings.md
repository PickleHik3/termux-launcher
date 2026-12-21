# Glossary: Keys and settings

Terms are alphabetical. `_Avoid_` lines list the words not to use for a term.

**Edit keys**:
Select all, Cut, Copy and Paste on the launcher keyboard, as south-east swipes on A, X, C and V. Each
means the action wherever it is used: a terminal copies its selection and pastes as a terminal does, a
Linux window gets the app's own chord (its paste following the app's Paste shortcut), a text field
edits as Android does. Only the QWERTY layout carries them so far.
_Avoid_: Ctrl+C keys (in a terminal Ctrl+C stops the program), clipboard keys (the clipboard history is Alt's swipe)

**Field intake**:
The one place a launcher text field (the drawer search, the command palette, find, a rename, the
dictation editor, a sheet's field) takes its keys, from the launcher keyboard, a hardware keyboard or
a system keyboard alike. The **edit keys** and the Ctrl chords act on the field the same way whichever
keyboard struck them, and nothing typed at the field reaches the terminal behind it. The Assistant's
field types as a window does and is not one. In code, `FieldIntake`.
_Avoid_: interceptor (the keyboard's slot a field intake fills), focusless intake

**Hint card**:
A small glass card on the first Home that teaches one gesture where it is done (hold a **Dock button** to see
what it does, slide along the marks, hold empty Home for **edit mode**) and leaves once the user has
done it. There is no tour; Settings > System > Tips brings the cards back.
_Avoid_: tour, onboarding, setup (a **setup** is a tlstore item)

**Leader**:
What starts every desktop binding: the **Trmx key**, Ctrl+Alt, or a custom combination of two or more
keys, chosen in Settings > Keys & keyboard. A leader of modifiers alone is held while the key is
pressed; one that includes a normal key is a **prefix**, pressed and let go before the key. Bindings
are written against the leader ("leader+Q closes the pane"), so changing the leader keeps them.
Trmx takes a leader chord only when it is bound; anything else goes to whatever is in front, on every
screen.
_Avoid_: modifier (one key; a leader may be two), Super key, hotkey prefix

**Trmx key**:
A key of Trmx's own that no app ever receives, the default **leader**, marked by Trmx's glyph. On the
launcher keyboard it is a north-east swipe on Ctrl (a plain tap is still Ctrl): swiping and letting go
makes the next key a chord, swiping and holding slides out the hint card of the current bindings. A
hardware keyboard has none; there Ctrl+Alt plays its part.
_Avoid_: Super, Meta, Windows key (Android takes those from hardware keyboards; Meta is an ordinary key apps receive)

**terl.conf**:
The text form of every setting, `~/.config/terl/terl.conf`, one `id = value` per line with comments
allowed, using the **settings registry**'s ids. Saving it applies it once, all of it or none: a line
that cannot be read, or a setting that refuses its value, shows a notice and changes nothing. The
settings themselves are the truth (ADR 0041): an unchanged file never applies again, and Trmx never
writes into the file by itself. A setting the file leaves out keeps its value; `follow` puts a
surface back on **Global** and `default` resets any setting. Every Settings row and **edit mode**
control offers Copy as config, Export writes the whole file, and launcherctl reads and writes the
same ids.
_Avoid_: kitty.conf, termux.properties (other files), preferences file
