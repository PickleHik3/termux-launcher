# Change the launcher by command
<!-- asked: what can the assistant change in the launcher | customise the launcher from a script | change the whole look from the shell | let an agent set up my launcher -->

What you set by touch in Settings and in [edit mode](Edit_Mode.md) can be read and changed by command too, from a script,
from a coding agent or by the [Assistant](On_Device_AI.md#the-assistants-page). This page lists the parts, and for each the
way to read it, to change it and to see it. A change shows at once unless the table says otherwise, and a value that is not
allowed is refused with the reason, with nothing changed.

## The parts
<!-- asked: which commands change the look | where is each part of the launcher stored | list everything I can customise -->

| Part | Read | Change | More |
|---|---|---|---|
| Every setting: colours, text, glass, corners, gaps, title bars, motion, gestures, keyboard, sound | `launcherctl settings find WORDS`, `launcherctl config list` | `launcherctl settings set ID VALUE`, or many at once with `launcherctl config apply FILE` | [Settings reference](Settings_Reference.md) |
| The Look, and how opaque and blurred the Dock, the keyboard and the windows are | `config list`, the ids that begin with `look` | `launcherctl config set look frost`; `follow` gives a part back to the Look | [Look and themes](Look_And_Themes.md) |
| What stands on the Dock, on each of its four layouts and at the top of the screen | `config list`, the ids that begin with `bar.home`, `bar.terminal`, `bar.linux_apps`, `bar.assistant` | `launcherctl config set bar.home.row.1 'apps*80% search*20%'` | [Dock lines](#dock-lines) |
| Home's grid, the size of its icons, the keyboard's height | `launcherctl layout get home`, `launcherctl layout get sizes` | `launcherctl layout set home FILE` | [Layout fields](#layout-fields) |
| What the launcher opens on, and whether there is a Home | `settings get home.use_as` | `home`: Home's pages; `terminal_home`: a terminal, with Home a step away; `terminal`: windows only. With `terminal` there is no Home and no Assistant's page either, so a chat and its Undo cannot be opened: the way back is **Settings → System → Use as** or an [earlier state](Launcher_Settings.md#earlier-states) | [Home screen and apps](Home_Screen_And_Apps.md) |
| The wallpaper of Home and of the lock screen | `launcherctl wallpaper get` | `launcherctl wallpaper set FILE [--home\|--lock]` | [Wallpaper](Wallpaper.md) |
| The terminal's colours | `settings get terminal.colours` | a built-in scheme: `settings set terminal.colours nord`; your own: `own`, with `~/.termux/colors.properties` | [Look and themes](Look_And_Themes.md#theming-from-a-color-scheme) |
| Single colours of the launcher | `~/.termux/launcher-theme.properties` | the same file, one colour a line, then `termux-reload-settings` | [Look and themes](Look_And_Themes.md) |
| The colours of tools in the terminal, such as a prompt or an editor | `~/.termux/theme-templates/` | a folder for each tool | [Look and themes](Look_And_Themes.md#tools-that-follow-the-terminal-colours) |
| The terminal's fonts | `~/.termux/fonts.conf` | the same file, then `termux-reload-settings` | [Terminal fonts](Terminal_Fonts.md) |
| Shortcuts | `~/.termux/termux-launcher-bindings.conf` | the same file, then `termux-reload-settings` | [Custom keybindings](Custom_Keybindings.md) |
| The keyboard's keys | `~/.termux/keyboard/layout.xml`, which replaces the built-in layout | the same file, then `termux-reload-settings` | [Keyboard](Keyboard.md#your-own-layout) |
| The app drawer's categories | `~/.termux/app-categories.conf` | the same file | [Home screen and apps](Home_Screen_And_Apps.md#categories) |

These take your hand: adding a widget of another app, the icon pack, video and shader wallpapers, Android's permissions, and the
settings of the Assistant itself. `launcherctl action run edit_mode.open` opens edit mode, `appearance.set_wallpaper` the
wallpaper picker.

## Dock lines
<!-- asked: what can I write in a bar.home.row line | dock block names | add a button to the dock by command | make a dock item wider from the config -->

One line is one row, read from left to right:

```
bar.home.row.1 = apps*60% search*20% assistant:status*20%
bar.home.row.2 = esc tab ctrl . left down up right
bar.home.row.2.show = typing
bar.home.top = clock*25% .*50% (battery*12.5% weather*12.5%)
```

The Docks are `bar.home`, `bar.terminal` (a Workspace), `bar.linux_apps` (a Linux app in front; `follow` is the Terminal's, `own` a copy to change)
and `bar.assistant`. `top` in place of `row.1` is the bar at the top of the screen.

**What a word stands for:**

| Word | Item |
|---|---|
| `apps`, `frequent`, `az` | your pinned apps, the apps you open most, the A–Z letters |
| `chip`, `marks` | the Workspaces, the window marks |
| `cpu`, `memory`, `gpu`, `battery`, `weather`, `notifications`, `clock`, `media`, `text_size` | status items; each can stand once in a Dock |
| `assistant:status`, `assistant:model` | the Assistant's button or field, and the model it answers with (on its own Dock) |
| `search`, `navigation`, `keyboard`, `new`, `mouse`, `menu` | the launcher's own buttons: Search, the four arrows, Keyboard, New terminal, Trackpad, the window menu |
| `action:ID` | any action of `launcherctl action list`, such as `action:overview.toggle` |
| `app:PACKAGE` | one app, such as `app:com.android.chrome` |
| `esc`, `tab`, `ctrl`, `left`, `f5`, `ctrl+c`, `/` | a key, a modifier or keys together |
| `field` | a text field for the phone's own keyboard |
| a name of yours | a button you defined: `bar.button.NAME` |

**Width, height and groups:** `*20%` is a share of the row's width; words without one share what is left evenly. `.` is empty
room and `.*30%` that much of it. `( )` puts what stands between them on one plate, and `divider` draws a line before the next
item. `x2` after the width makes an item two lines tall, and `bar.home.row.1.line.2` is what stands on the second line, with
`.` under the tall item:

```
bar.home.row.1 = clock*25%x2 search*25% keyboard*25% battery*25%
bar.home.row.1.line.2 = .*25% cpu*25% memory*25% weather*25%
```

**Pages and when a row shows:** `bar.home.row.1.page.2` is the row's second page, a swipe away. `bar.home.row.1.show` is `always`,
`keyboard down` or `typing`, and `, every page` after it keeps the row the same on every page. At most four rows show with the
keyboard down and three while typing; a row with only `az` is not counted.

**A button of your own** has a tap, and if you like a swipe up and a label:

```
bar.button.gs = type "git status" enter, up: type "git stash" enter, label "gs"
bar.button.mail = app com.android.email, label "Mail"
bar.button.stop = key ctrl+c, label "Stop"
bar.button.detach = keys ctrl+b d, label "Detach"
```

`type "…"` writes text, with `enter` after it to run it. `key` is one key or keys together, `keys` several one after the other, `action` an
action's id and `app` a package.

**Looks of an item:** `media:title`, `media:bars` and `media:hide`, joined with `+`, are Now playing's scrolling title, sound bars and hiding while
nothing plays. `bar.home.reflection = off` and `bar.home.outline = off` take away what is under and behind the pinned apps. Settings for all Docks are
`bar.app_icon_size`, `bar.app_gap`, `bar.apps_per_page`, `dock.button_names`, `dock.clock_face` and `bar.rail_side`.

`default` as a value takes a line away again.

## Layout fields
<!-- asked: change the home grid by command | icon size from the shell | what can a layout file hold -->

`launcherctl layout get home` and `layout get sizes` print what is set and leave out what is at its default. `portrait` and `landscape` each
hold their own values. `layout set` takes what `layout get` prints.

| Document | Field | Values |
|---|---|---|
| `home`, in `portrait` or `landscape` | `widget_columns`, `widget_rows` | Home's grid, in cells; the screen's own limits hold |
| `sizes` | `icon_size` | `s`, `m`, `l`, `xl`: Home's icons |
| `sizes`, in `portrait` or `landscape` | `keyboard_height` | `0.5` to `1.6` of the standard height |
| `sizes`, in `portrait` or `landscape` | `keyboard_chin` | room under the keyboard, `0` to `48` dp |

## See it, and see it before it is there
<!-- asked: preview a dock layout before applying it | take a picture of my home screen from the shell | show me options as pictures -->

- `launcherctl screenshot home now.png` makes a picture of Home as it is. `home:2`, `workspace`, `workspace:2`, `display` and `front` are the other
  [places](LauncherCtl.md#screenshot). You stay where you are.
- `launcherctl layout picture home FILE... OUT.png` draws a place with the Dock lines or the layout in `FILE`, without changing anything. It takes well
  under a second, so several can be drawn side by side. Settings, colours and wallpapers can't be drawn ahead of time.
- In a chat with the Assistant a picture is shown by a line that is only `![words](file.png)`, more of them under each other as one row. A
  question of the Assistant's can have a picture with each answer.

## Go back
<!-- asked: undo what the assistant changed | save my setup before I try something | restore an earlier launcher setup -->

- In a chat, what each answer changed stands on a card with **Undo**, and **Put everything back** takes back all of the chat. Nobody has to
  save anything for that.
- `launcherctl state save NAME` keeps the launcher as it is, `launcherctl state list` shows what is kept and `launcherctl state restore NAME`
  goes back. The newest ten are also in [Settings](Launcher_Settings.md#earlier-states). Settings, the Dock, layouts, wallpapers and the files
  above are in it; chats, accounts and Home's icons and widgets are not.
- `launcherctl config export > setup.conf` writes the settings and the Dock as lines, and `launcherctl config apply setup.conf` reads them.
