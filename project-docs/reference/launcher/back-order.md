# Back order

Back closes one thing per press: the topmost thing open, and nothing under it. The developer
decided the order on 2026-12-02: the keyboard first, then search, then the open sheet (the
drawer, a menu, a popup, edit mode's cards in their own order), then the page.

This list is the source. `TrmxBackPolicy.ORDER` is the same list, and
`TermuxActivity.createOverlayRegistry` registers the layers in it, each tagged
`// terl-back: NAME`. `TrmxBackOrderSourceTest` reads the numbered list below and fails when the
policy or the registry disagrees with it. To change the order, change this list first.

## The order, top first

1. **Keyboard** (`KEYBOARD`): the launcher's keyboard goes down (its own hold menu with it), and
   nothing else moves. One still on its way up turns round. Search, a sheet, a rename or a Linux
   app it was typing into stays open for the next press. On Home with the keyboard always on, Back leaves the keyboard up and goes on
   down the list. Under the wallpaper picker and the terminal's menu, which cover it, the keyboard
   is passed over too, and in edit mode, where it is part of the miniature.
2. **Popup** (`POPUP`): the newest popup in the layer closes (a menu card, a status card, the
   reply composer). A popup opened from another layer, the palette or the drawer, closes before
   that layer.
3. **Hint card** (`HINT_CARD`): the Trmx key's hint card goes away.
4. **Search** (`SEARCH`): the bar's search (the command palette) closes.
5. **Edit Dock** (`DOCK_EDITOR`): one level per press: the sheet or a card closes, then the
   selection clears, then the editor. Every step is saved already.
6. **Edit mode** (`EDIT_MODE`): one level per press: the picker or a sheet closes, then what opened
   inside the card (a Look's question is answered no, a colour's field shuts), then the page opened
   from another goes back to that one (Edit Dock to the Dock's card, unless it is what was opened, as from Settings), then a palette or keyboard raised with the preview buttons
   goes down, then edit mode itself, which asks when something changed.
7. **Quick reply** (`QUICK_REPLY`): the bar's quick reply card closes with no change.
8. **The bar's sheets** (`SHEET`): the open one closes: a reading's card, the Home hold menu,
   Home's widget picker (the hold menu's Add widget, the palette's), Home edited in place (a held
   widget: Back keeps the edit like Done, or puts a widget being dragged back where it was), a dock
   folder.
9. **Overview** (`OVERVIEW`): back to the place it was opened over.
10. **Assistant in the Dock** (`ASSISTANT`): the card that is open in its chat closes (the chats, the
    models, the changes), then the chat becomes a line on the Dock again, or the field it was called
    with goes; the place over it stays as it was.
11. **Drawer** (`DRAWER_SHEET`): a typed search is cleared first, then the drawer closes.
12. **Navigation mode** (`NAVIGATION_MODE`): the mode ends; the window in front stays in front.
13. **Full screen** (`FULL_SCREEN`): the window gets its room back.
14. **The window in front** (`PAGE`): a Linux app or the Display hears Back as its own key. On
    Home and in a terminal window Back does nothing. On the AI page Back closes its open card,
    then drops the text field's focus; past those it does nothing.
    That holds with nothing running in the terminal too: upstream Termux's "Back leaves the app
    when the terminal has no emulator" is gone.

## Around the list

- **The phone's own keyboard** (Android's, chosen in Settings) takes Back before the launcher
  hears it, so it always goes down first and alone.
- **Before any window hears Back.** The keyboard and popup steps run in the key route itself
  (`takeBackBeforeWindows`), before a Linux window, the Display or a terminal is offered the key,
  so neither reaches an app underneath. The release of a press they took is swallowed too.
- **Layers with no place in the list** are registered between the ones above, still one per press:
  the setup wizard and help before Overview; the dictation card's edit, a terminal rename, find in
  scrollback, the terminal's action sheet and the terminal sheet (a row's unfolded actions fold
  first) before the drawer; and the first launch's wallpaper picker after it.
