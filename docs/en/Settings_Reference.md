# Settings reference

<!-- Generated from the launcher's settings; do not edit by hand. To update it, run
REGENERATE_SETTINGS_REFERENCE=1 ./gradlew :app:testDebugUnitTest --tests 'com.termux.app.settings.SettingsReferenceTest' -->

Every setting [`launcherctl config`](LauncherCtl.md#config) can read and change, with the values it accepts and what a fresh install uses. A value outside the range is refused and nothing changes.

## Colours and text

| Setting | Id | Values | Default | What it does |
|---|---|---|---|---|
| Theme | `theme.mode` | system, light, dark, black | system | Whether the launcher follows the system's light or dark setting, stays light or dark, or goes dark on true black. |
| Terminal contrast | `terminal.contrast` | softer, default, harder | default | How hard the terminal's colours are, from soft pastels to the deepest background and brightest text. |
| Control style | `terminal.control_style` | graphite, ink, stone | graphite | How the Dock, keyboard and search look with a CRT effect. |
| Effect strength | `terminal.effect_strength` | 0 to 100 | 50 | How strong the terminal effect looks, in percent. |
| Screen curve | `terminal.effect_curve` | 0 to 100 | 35 | How far a CRT effect bends the terminal, in percent. |
| Glance in search | `search.glance` | false, true | true | Shows the date, the weather and what is next when search opens. |
| Cursor | `terminal.cursor_style` | block, bar, underline | block | The terminal cursor's shape: a block, a bar or an underline. |
| Cursor blink | `terminal.cursor_blink` | off, on | off | Whether the terminal cursor blinks. |
| Cursor animation | `terminal.cursor_animation` | none, breathe, comet, pixel_stack, echo | none | What the cursor does while it waits: breathe, a comet along an underline, a stack of pixels lighting up, a bar with an echo, or none. |
| Command status on the cursor | `terminal.cursor_commands` | false, true | false | Shows when a command runs, finishes or fails. Bash and zsh need one line from the guide first. |
| Keep text readable | `terminal.adaptive_legibility` | false, true | false | Shifts the terminal's colours with what is behind the glass, so text stays readable. |
| Extra keys row | `terl.extra_keys` | false, true | false | The old extra-keys strip. It never shows: its keys are Dock buttons, arranged in the Dock editor. |
| Drawer item | `terl.drawer_tool` | false, true | false | Shows the drawer's button in Home's bottom row. |
| Dock side in landscape | `bar.rail_side` | right, left | right | Which side of the screen the Dock stands on when the phone is turned sideways. |
| Dock size in landscape | `bar.rail_size` | 60 to 150 | 100 | How big the Dock and its icons are when the phone is turned sideways, in percent; smaller leaves more room for your windows. |
| Status shown | `bar.reading` | false, true | true | Shows status where it last stood, or hides it. Status says where. |
| Indicators | `bar.reading_detail` | glyphs, values | glyphs | Shows the processor, memory and battery as glyphs, or with their percentage beside them. |
| Processor | `bar.show_processor` | false, true | true | Shows how busy the processor is in the dock's status. |
| Memory | `bar.show_memory` | false, true | true | Shows how much memory is in use in the dock's status. |
| Battery | `bar.show_battery` | false, true | true | Shows the battery's charge in the dock's status. |
| Weather | `bar.show_weather` | false, true | true | Shows the weather and temperature in the dock's status. |
| Now playing | `bar.show_media` | false, true | true | Shows what is playing in the dock's status, in the weather's place. |
| Apps per page | `bar.apps_per_page` | 0 to 12 | 0 | How many apps each page of the dock holds; 0 fits as many as the dock has room for. |
| Dock icon size | `bar.app_icon_size` | 70 to 200 | 100 | How big the app icons in the dock are, in percent; 200 makes them as big as the dock has room for. |
| Dock icon spacing | `bar.app_gap` | -1 to 32 | -1 | The space between the app icons in the dock, in dp; -1 spreads them evenly across it. |
| Status | `bar.status_place` | dock, top, hidden | top | Shows the indicators and weather in the dock, in a bar at the top, or not at all. |
| Button hints | `gestures.dock_hints` | false, true | true | Hold a Dock button to see what it does. Turn this off to hold the key itself, as in Termux. |
| Swipe on the Dock to move | `gestures.dock_swipe` | false, true | true | Swipe the Dock or a window's title bar to move to the next window or Workspace. |
| Swipe direction | `gestures.dock_swipe_direction` | natural, directional | natural | Whether a swipe on the Dock moves the screen with your finger, as Home's pages do, or goes the way you swipe. |
| Margin | `windows.gap` | 0 to 24 | 8 | The air around the dock at the screen's edges, in dp. 0 stands the dock flush. |
| Gap | `windows.tile_gap` | 0 to 24 | 4 | The air between windows, in dp. |
| Corners | `windows.corners` | -1 to 24 | -1 | How round the windows' corners are, in dp; -1 follows Global's Corners. |
| Title bar | `windows.title_bar` | top, bottom, off | top | Whether each window's title bar sits at its top or its bottom edge, or is off. |
| Frame a single terminal | `windows.frame_single_pane` | false, true | false | Show the border and title bar when a window holds one terminal. |
| Frame a single Display | `windows.frame_single_display` | false, true | false | Show the border and title bar when a window holds one Linux app or the Display. |
| Rim | `windows.rim` | false, true | true | A line round the window that has the keys. |
| Border colour | `windows.rim_colour` | primary, secondary, tertiary | primary | The colour of the focused window's border: one of the theme's colours, or a custom colour in edit mode. |
| Dim other panes | `windows.unfocused_dim` | 0 to 60 | 0 | How much the panes you are not typing in are darkened, in percent. |
| Fold panes into tabs | `windows.keyboard` | false, true | false | Shows one pane at a time, full size, with the others as pills above the Dock. |
| Workspaces | `workspaces.place` | below, beside | below | Whether Workspaces stand below Home's pages, or beside them on one sideways row. |
| Ask before | `assistant.ask_before` | every_change, files_and_settings, deleting_only | files_and_settings | What the Assistant asks you about before it does it, with an online model. |
| Moods on the face | `assistant.moods` | false, true | true | The Assistant's face shows how the chat feels to an online model. Adds a few lines to its instructions. |
| Temperature | `assistant.temperature` | default, 0–2 | default | How varied an online model's answers are: low is steady, high is surprising. |
| Thinking | `assistant.thinking` | default, low, medium, high | default | How long an online model thinks before it answers. |
| Context window | `assistant.context_window` | auto, 8k, 16k, 32k, 64k, 128k, 200k, 400k, 1m | auto | How much of a chat your online model can take at once, in tokens. |
| Summarise long chats | `assistant.summarise_long_chats` | false, true | true | Sums up the older part of a long chat, so the Assistant can go on with it. |
| Summarise at | `assistant.summarise_at` | auto, 50k, 100k, 200k, 500k | auto | How long a chat gets before its older part is summed up, in tokens. |
| Allow vibration | `system.vibration` | false, true | true | Lets the launcher and its keyboard vibrate. Off silences both. |
| Launcher vibration | `system.launcher_vibration` | false, true | true | Gives a light tick as you slide over the Dock and the app index. |
| Show in Recents when not the default launcher | `system.show_in_recents` | false, true | true | Keeps the launcher in the Recents screen while another app is your home screen. |
| Sound | `sound.enabled` | false, true | true | Plays sound from the terminal and Linux apps. |
| Media controls | `sound.media_controls` | false, true | true | Shows what is playing in the terminal or a Linux app and lets you control it from notifications. |
| Terminal font size | `terminal.font_size` | From a third of the default size up to 256 px | About 12 dp of text, whatever the screen | How large the terminal's text is, in pixels. |
| Compact font size | `terminal.compact_font_size` | From a third of the default size up to 256 px | About 12 dp of text, whatever the screen | How large text is in Compact windows; until you set one it follows the terminal's. |
| Scratchpad font size | `terminal.scratchpad_font_size` | From a third of the default size up to 256 px | About 12 dp of text, whatever the screen | How large text is in the scratchpad; until you set one it follows the terminal's. |
| Colour scheme | `terminal.colours` | wallpaper, own, dracula, nord, gruvbox_dark, solarized_dark, solarized_light, catppuccin_mocha, catppuccin_latte, tokyo_night | wallpaper | The terminal's colours: from the wallpaper, your own colors.properties, or a built-in scheme. |

## Motion and battery

| Setting | Id | Values | Default | What it does |
|---|---|---|---|---|
| Animation speed | `motion.animation_speed` | slower, normal, faster, off | normal | How fast the launcher's own animations run, or whether they play at all. |
| Page transition | `motion.page_transition` | slide | slide | How Home's pages turn. Slide is the only way left; an older choice is read as Slide. |
| Idle animations | `motion.idle_animations` | false, true | false | Lets the retro screen effect play small glitches while the terminal sits idle. |
| Idle glitch rate | `motion.idle_tear_rate` | rare, sometimes, often | rare | How often the idle animations glitch the terminal. |
| Cursor trail | `motion.cursor_trail` | false, true | true | Draws a trail behind the terminal's cursor as it moves. |
| Wallpaper parallax | `motion.wallpaper_parallax` | false, true | true | Moves the wallpaper a little as pages and windows slide. |
| Reduce idle activity | `battery.reduce_idle` | false, true | false | Lets the launcher do less in the background while you are not using it. |
| Glass refraction | `glass.refraction` | false, true | true | Makes glass surfaces bend and shine the way real glass does. |
| Terminal effect | `terminal.effect` | none, crt, crt_green, crt_amber, crt_material, tft, starfield | none | Gives the terminal an old monitor look, stars in its glass, or none. |
| Screen events | `terminal.screen_events` | false, true | true | Lets the terminal's bell and other events flicker the screen effect. |
| Effect blending | `terminal.effect_composite` | false, true | false | Blends the retro effect into the terminal's colours. |
| Effects | `battery.effects` | low_memory, balanced, full; reads custom for your own mix | full on a phone with more than 6 GB of RAM, else balanced | Sets the glass, wallpaper and terminal effects together. |
| Live blur | `glass.live_blur` | true or false | true on a phone with more than 6 GB of RAM, else false | Blurs whatever moves behind glass surfaces, not just the wallpaper, and lets Video and Shader wallpapers play. |

## Dock and Home

| Setting | Id | Values | Default | What it does |
|---|---|---|---|---|
| Battery in the status bar | `status.battery` | false, true | false | The old status bar's battery. It never shows: Battery is a Dock item, placed in the Dock editor. |
| Media in the status bar | `status.media` | false, true | true | The old status bar's song. It never shows: Now playing is a Dock item, placed in the Dock editor. |
| Weather in the status bar | `status.weather` | false, true | true | The old status bar's weather. It never shows: Weather is a Dock item, placed in the Dock editor. |
| AM and PM on a new clock | `status.clock_am_pm` | false, true | true | Whether a Clock you add to Home starts on 12 hours. Each Clock has its own setting after that. |
| Dock style | `dock.style` | docked, floating | docked | Whether the dock and bars sit on the screen's edge or float as cards. |
| Notification dots | `notifications.dots` | false, true | false | Marks app icons that have notifications. |
| Notification badge | `notifications.badge_style` | dot, count | dot | Whether an app icon shows a dot or the number of notifications. |
| Quick reply swipe | `home.quick_reply_swipe` | false, true | true | Swipe up on an app icon that has a notification to reply from the dock. |
| Auto-open keyboard | `drawer.search_on_open` | false, true | false | Automatically show the keyboard when opening the app drawer. |
| Open the only match | `drawer.open_only_match` | false, true | false | Opens the app by itself when a search finds just one. |
| Search apps from the terminal | `drawer.search_prefix_enabled` | false, true | true | Type the prefix in the terminal to search your apps. |
| Button names | `dock.button_names` | false, true | true | Shows a small name under each icon on the Dock. |
| Labels | `home.labels` | false, true | true | Shows the names under Home's icons and folders. |
| Label size | `home.label_size` | small, default, large | default | How large the names under Home's icons and folders are. |
| Label shadow | `home.label_shadow` | false, true | true | Puts a soft shadow under Home's names, so they read on a light wallpaper. |
| Two-line labels | `home.label_two_lines` | false, true | false | Lets a long name under a Home icon take a second line. |
| Folders | `home.folders` | compact, default, comfortable | default | How tightly a Home folder packs its apps. |
| Widget numerals | `home.numerals` | sans, mono | sans | Whether Home's clock and widgets draw their numbers in a sans or a monospaced face. |
| AI page | `home.ai_page` | false, true | false | Adds the Assistant as a page to the left of your first Home page. |
| Lock Home layout | `home.lock_layout` | false, true | false | Stops icons and widgets from being moved by accident. Taps still open them. |
| Monochrome icons | `home.monochrome_icons` | false, true | false | Draws every app icon in grey. |
| Dock clock face | `dock.clock_face` | analog, slab, flip, lcd, led, minimal | slab | The face the clock in the dock wears when it is two or three rows tall. |
| Navigation button look | `dock.navigation_look` | arrows, line | arrows | Whether the navigation button in the dock is four arrows or a line; both point the way you are heading as you swipe. |
| App search prefix | `drawer.search_prefix` | any characters; the first one starts the search | % | Type this character in the terminal to start app search. |
| Use as | `home.use_as` | home, terminal_home, terminal | home | Whether Trmx is your home screen with Home pages, your home screen opening on a terminal, or a terminal that opens on its windows. |
| Home | `home.start_in` | home, workspace | home | Where the launcher opens and where the Home button takes you: a Home page or Workspace 1. Chosen in Overview: hold its card and pick Set as home. |
| Home Dock row 1 | `bar.home.row.1` | keys, buttons and blocks; . is an empty cell | not set | The buttons and blocks on row 1 of the Home Dock, left to right. |
| Home Dock row 1 shown | `bar.home.row.1.show` | always, keyboard down or typing, then optionally , every page | always | When row 1 of the Home Dock shows. |
| Home Dock row 2 | `bar.home.row.2` | keys, buttons and blocks; . is an empty cell | not set | The buttons and blocks on row 2 of the Home Dock, left to right. |
| Home Dock row 2 shown | `bar.home.row.2.show` | always, keyboard down or typing, then optionally , every page | always | When row 2 of the Home Dock shows. |
| Terminal Dock row 1 | `bar.terminal.row.1` | keys, buttons and blocks; . is an empty cell | not set | The buttons and blocks on row 1 of the Terminal Dock, left to right. |
| Terminal Dock row 1 shown | `bar.terminal.row.1.show` | always, keyboard down or typing, then optionally , every page | always | When row 1 of the Terminal Dock shows. |
| Terminal Dock row 2 | `bar.terminal.row.2` | keys, buttons and blocks; . is an empty cell | not set | The buttons and blocks on row 2 of the Terminal Dock, left to right. |
| Terminal Dock row 2 shown | `bar.terminal.row.2.show` | always, keyboard down or typing, then optionally , every page | always | When row 2 of the Terminal Dock shows. |

## Keys

| Setting | Id | Values | Default | What it does |
|---|---|---|---|---|
| Leader | `keys.leader` | terl, ctrl+alt, custom | terl | What starts every shortcut: the Trmx key (Ctrl+Alt on a hardware keyboard), Ctrl+Alt, or keys you choose. |
| Custom leader | `keys.leader_chord` | two or more keys with Ctrl or Alt | none | The keys of a custom leader: ctrl+shift is held with the key, ctrl+b is pressed before it. |

## Terminals, keyboard and Linux apps

| Setting | Id | Values | Default | What it does |
|---|---|---|---|---|
| Terminal core | `terminal.core` | termux, libghostty | termux | Which engine new terminals run on. |
| Scrollback | `terminal.scrollback` | 100 to 50000 | 2000 | How many lines a terminal keeps for scrolling back. |
| Bell | `terminal.bell` | vibrate, beep, ignore | vibrate | What a terminal does when a program rings its bell. |
| Display server | `linux.display_server` | x11, wayland | x11; wayland on a new install, Android 13 or later | Whether Linux apps open on X11 or on Wayland, each app in its own window. |
| One Linux app at a time | `linux.one_at_a_time` | false, true | true | Opens each Linux app full size. You can still split or float it yourself. |
| Camera cutout | `cutout.mode` | automatic, custom | automatic | Keeps clear of the camera where the phone reports it, or where you place it. |
| Room around the camera | `cutout.inset` | 0 to 24 | 4 | How much space is kept clear around the camera cutout, in dp. |
| Key sound | `keyboard.key_sound` | false, true | false | Plays a click as you type on the launcher keyboard. |
| Key preview | `keyboard.key_popup` | false, true | true | Shows the letter above your finger as you press a key. |
| Vibrate on keypress | `keyboard.haptics` | false, true | true | Gives a short vibration for each key you press. |
| Key corners | `keyboard.key_corners` | -1 to 24 | -1 | How round the launcher keyboard's keys are, in dp; -1 follows Global's Corners. |
| Opacity | `linux.opacity` | 20 to 100 | 100 | How see-through Linux windows are, in percent. An app's own page can set its own. |
| Keyboard layout | `keyboard.layout` | qwerty, qwertz, azerty, dvorak, colemak, custom | qwerty | The letters the launcher keyboard types: QWERTY, QWERTZ, AZERTY, Dvorak, Colemak, or your own layout. |
| Key spacing | `keyboard.key_spacing` | 0 to 80 | 30 | The space between the launcher keyboard's keys. |

## Look

| Setting | Id | Values | Default | What it does |
|---|---|---|---|---|
| Global blur | `look.blur` | 0 to 7 | 2 | How frosted the glass is, from clear to heavily frosted. |
| Global grain | `look.grain` | 0 to 100 | 3 | How much film grain sits on the glass, in percent. |
| Global opacity | `look.opacity` | 0 to 100 | 34 | How solid the glass is, in percent. |
| Global tint | `look.tint` | 0 to 100 | 0 | How strongly the theme colour tints the glass, in percent. |
| Global tint colour | `look.colour` | primary, secondary, tertiary | primary | Which theme colour tints the glass. |
| Global depth | `look.depth` | 0 to 45 | 9 | How strongly the glass bends the wallpaper at its edge, in dp. |
| Global corners | `look.corners` | 0 to 24 | 24 | How round the Dock, the top bar, the keyboard and the windows are, in dp. |
| Global shine | `look.shine` | 0 to 100 | 50 | How much light catches the glass's rim and lens. |
| Global vibrancy | `look.vibrancy` | 70 to 150 | 100 | How much the glass lifts the colours behind it. |
| Global margin | `look.margin` | 0 to 24 | 8 | The gap between the Dock, the top bar, the windows and the screen edge, in dp. |
| Status bar opacity | `look.status.opacity` | 0 to 100 | 34 | The old status bar's opacity. Nothing on screen wears it. |
| Status bar blur | `look.status.blur` | 0 to 7 | 2 | The old status bar's blur. Nothing on screen wears it. |
| Dock opacity | `look.dock.opacity` | 0 to 100 | 34 | The dock's own opacity; until you set one it follows the Global look. |
| Dock blur | `look.dock.blur` | 0 to 7 | 2 | The dock's own blur; until you set one it follows the Global look. |
| Keyboard opacity | `look.keyboard.opacity` | 0 to 100 | 34 | The keyboard's own opacity; until you set one it follows the Global look. |
| Keyboard blur | `look.keyboard.blur` | 0 to 7 | 2 | The keyboard's own blur; until you set one it follows the Global look. |
| Terminal background opacity | `look.background.opacity` | 0 to 100 | 40 | How solid the terminal panes' background is, in percent. |
| Terminal background blur | `look.background.blur` | 0 to 48 | 8 | How blurred the wallpaper behind the terminal panes is, in dp. |
| Terminal background wallpaper dim | `look.background.dim` | 0 to 100 | 0 | How much the wallpaper behind the terminal is darkened, in percent. |

## Layout sizes

| Setting | Id | Values | Default | What it does |
|---|---|---|---|---|
| Icon size | `layout.sizes.icon_size` | s, m, l or xl | m | How large app icons are on Home. |
| Dock height in portrait | `layout.sizes.portrait.dock_height` | 0.4 to 3.0 | 2.18 | How tall the dock is, as a multiple of the standard height. |
| Keyboard height in portrait | `layout.sizes.portrait.keyboard_height` | 0.5 to 1.6 | The standard height | How tall the in-app keyboard is, as a multiple of the standard height. |
| Keyboard bottom space in portrait | `layout.sizes.portrait.keyboard_chin` | 0 to 48 | 0 | The space under the in-app keyboard, in dp. |
| Dock height in landscape | `layout.sizes.landscape.dock_height` | 0.4 to 3.0 | 2.18 | How tall the dock is, as a multiple of the standard height. |
| Keyboard height in landscape | `layout.sizes.landscape.keyboard_height` | 0.5 to 1.6 | The standard height | How tall the in-app keyboard is, as a multiple of the standard height. |
| Keyboard bottom space in landscape | `layout.sizes.landscape.keyboard_chin` | 0 to 48 | 0 | The space under the in-app keyboard, in dp. |

The other layout fields, such as where a bar sits on a page, are listed by `launcherctl config list` and described under [layout](LauncherCtl.md#layout).
