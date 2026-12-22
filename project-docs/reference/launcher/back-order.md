# Back order under Terl

Back closes one thing per press: the topmost thing open, and nothing under it. The developer
decided the order on 2026-12-02: the keyboard first, then search, then the open sheet (the
drawer, a menu, a popup, edit mode's cards in their own order), then the page.

This list is the source. `TerlBackPolicy.ORDER` is the same list, and
`TermuxActivity.createOverlayRegistry` registers the layers in it, each tagged
`// terl-back: NAME`. `TerlBackOrderSourceTest` reads the numbered list below and fails when the
policy or the registry disagrees with it. To change the order, change this list first.

## The order, top first

1. **Keyboard** (`KEYBOARD`): the launcher's keyboard goes down, and nothing else moves. Search,
   a sheet, a rename or a Linux app it was typing into stays open for the next press. On Home with
   the keyboard always on, Back leaves the keyboard up and goes on down the list. Under the
   Appearance editor's wallpaper picker, which covers it, the keyboard is passed over too.
2. **Popup** (`POPUP`): the newest popup in the layer closes (a menu card, a status card, the
   reply composer). A popup opened from another layer, the palette or the drawer, closes before
   that layer.
3. **Carried window** (`CARRY`): a Linux window being carried drops back where it came from.
4. **Hint card** (`HINT_CARD`): the Terl key's hint card goes away.
5. **Search** (`SEARCH`): the bar's search (the command palette) closes.
6. **Dock editor** (`DOCK_EDITOR`): one level per press: the sheet or a card closes, then the
   selection clears, then the editor. Every step is saved already.
7. **Edit mode** (`EDIT_MODE`): one level per press: the picker closes, then the card, then edit
   mode itself. Nothing asks; the changes stay.
8. **Quick reply** (`QUICK_REPLY`): the bar's quick reply card closes with no change.
9. **The bar's sheets** (`SHEET`): the open one closes: a reading's card, a held mark's window
   menu, the Home hold menu, Home's widget picker (the hold menu's Add widget, the palette's),
   Home edited in place (a held widget: Back keeps the edit like Done, or puts a widget being
   dragged back where it was), a dock folder.
10. **Overview** (`OVERVIEW`): back to the page it was opened from.
11. **Drawer** (`DRAWER_SHEET`): a typed search is cleared first, then the drawer closes.
12. **Navigation mode** (`NAVIGATION_MODE`): the mode ends; the window in front stays in front.
13. **Full screen** (`FULL_SCREEN`): the window gets its room back.
14. **The window in front** (`PAGE`): a Linux app or the Display hears Back as its own key. On
    Home and in a terminal window Back does nothing. On the AI page Back closes its Chats list,
    then drops the composer's focus; past those it does nothing.
    That holds with nothing running in the terminal too: upstream Termux's "Back leaves the app
    when the terminal has no emulator" is gone.

## Around the list

- **The phone's own keyboard** (Android's, chosen in Settings) takes Back before the launcher
  hears it, so it always goes down first and alone.
- **Before any window hears Back.** The keyboard and popup steps run in the key route itself
  (`takeBackBeforeWindows`), before a Linux window, the Display or a terminal is offered the key,
  so neither reaches an app underneath. The release of a press they took is swallowed too.
- **Layers between Overview and the drawer** keep the order they had before Terl: the page bar's
  popup, the setup wizard, help, the dictation card's edit, a terminal rename, find in scrollback,
  Home's and the terminal's action sheets, the terminal sheet (a row's unfolded actions fold
  first), then after the drawer the Appearance editor. They are not tagged because Terl does not
  open most of them; they are still one layer per press.
- **With Terl off** v1's chain runs unchanged: the keyboard is not first; Home's keyboard goes
  down after every layer, and the front page's Back runs last.
