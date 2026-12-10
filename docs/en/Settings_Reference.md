# Settings reference

<!-- Generated from the launcher's settings; do not edit by hand. To update it, run
REGENERATE_SETTINGS_REFERENCE=1 ./gradlew :app:testDebugUnitTest --tests 'com.termux.app.settings.SettingsReferenceTest' -->

Every setting [`launcherctl config`](LauncherCtl.md#config) can read and change, with the values it accepts and what a fresh install uses. A value outside the range is refused and nothing changes.

## Colours and text

| Setting | Id | Values | Default | What it does |
|---|---|---|---|---|
| Theme | `theme.mode` | system, light, dark, black | system | Whether the launcher follows the system's light or dark setting, stays light or dark, or goes dark on true black. |
| Terminal contrast | `terminal.contrast` | softer, default, harder | default | How hard the terminal's colours are, from soft pastels to the deepest background and brightest text. |
| Text size | `text.size` | 80 to 150 | 100 | How large text is across the launcher's own screens, in percent. |
| Glance in search | `search.glance` | false, true | true | Shows the date, the weather and what is next when search opens. |
| Cursor | `terminal.cursor_style` | block, bar, underline | block | The terminal cursor's shape: a block, a bar or an underline. |
| Cursor blink | `terminal.cursor_blink` | off, on | off | Whether the terminal cursor blinks. |
| Adaptive legibility | `terminal.adaptive_legibility` | false, true | false | Shifts the terminal's colours with what is behind the glass, so text stays readable. |
| Terl desktop | `terl.desktop` | false, true | false | Opens on Home and Workspaces of windows, in place of the dock and status bar. |
| Extra keys row | `terl.extra_keys` | false, true | false | The old extra-keys strip. With the Terl desktop on it never shows: its keys are Dock buttons, arranged in the Dock editor. |
| Drawer item | `terl.drawer_tool` | false, true | false | Shows the drawer's button in Home's bottom row. |
| Rail side | `bar.rail_side` | right, left | right | Which side of the screen the control bar stands down in landscape. |
| Status shown | `bar.reading` | false, true | true | Shows status where it last stood, or hides it. Status says where. |
| Reading shown | `bar.reading_kind` | cpu, ram, battery, weather, media | battery | Which reading stands at the end of the bar's top row. |
| Indicators | `bar.reading_detail` | glyphs, values | glyphs | Shows the processor, memory and battery as glyphs, or with their percentage beside them. |
| Status style | `bar.status_style` | calm, expressive | calm | Calm shows quiet meters in one colour; Expressive shows coloured glyphs. |
| Processor | `bar.show_processor` | false, true | true | Shows how busy the processor is in the dock's status. |
| Memory | `bar.show_memory` | false, true | true | Shows how much memory is in use in the dock's status. |
| Battery | `bar.show_battery` | false, true | true | Shows the battery's charge in the dock's status. |
| Weather | `bar.show_weather` | false, true | true | Shows the weather and temperature in the dock's status. |
| Now playing | `bar.show_media` | false, true | true | Shows what is playing in the dock's status, in the weather's place. |
| Apps per page | `bar.apps_per_page` | 0 to 12 | 0 | How many apps each page of the dock holds; 0 fits as many as the dock has room for. |
| Status | `bar.status_place` | dock, top, hidden | top | Shows the indicators and weather in the dock, in a bar at the top, or not at all. |
| Swipe on the Dock to move | `gestures.dock_swipe` | false, true | true | Swipe anywhere on the Dock, apart from your apps, to move to the next pane, window or Workspace. |
| Margin | `windows.gap` | 0 to 24 | 8 | The air around the dock at the screen's edges, in dp. 0 stands the dock flush. |
| Gap | `windows.tile_gap` | 0 to 24 | 4 | The air between windows, in dp. |
| Corners | `windows.corners` | 0 to 48 | 4 | How round the windows' corners are, in dp. Home, the dock and the cards keep Global's Corners. |
| Title bar | `windows.title_bar` | top, bottom | top | Whether each window's title bar sits at its top or its bottom edge. |
| Rim | `windows.rim` | false, true | true | A line round the window that has the keys. |
| Rim colour | `windows.rim_colour` | primary, secondary, tertiary | primary | The colour of the focused window's rim: one of the theme's colours, or a custom colour in edit mode. |
| Unfocused dim | `windows.unfocused_dim` | 0 to 60 | 0 | How much the windows without the keys are darkened, in percent. |
| Fold windows into tabs | `windows.keyboard` | false, true | true | With the keyboard up, the window you're in takes the room and the others wait as tabs in the bar. |
| Workspaces | `workspaces.place` | below, beside | below | Whether Workspaces stand below Home's pages, or beside them on one sideways row. |
| Terminal font size | `terminal.font_size` | From a third of the default size up to 256 px | About 12 dp of text, whatever the screen | How large the terminal's text is, in pixels. |
| Compact font size | `terminal.compact_font_size` | From a third of the default size up to 256 px | About 12 dp of text, whatever the screen | How large text is in Compact windows; until you set one it follows the terminal's. |
| Scratchpad font size | `terminal.scratchpad_font_size` | From a third of the default size up to 256 px | About 12 dp of text, whatever the screen | How large text is in the scratchpad; until you set one it follows the terminal's. |
| Colour scheme | `terminal.colours` | wallpaper, own, dracula, nord, gruvbox_dark, solarized_dark, solarized_light, catppuccin_mocha, catppuccin_latte, tokyo_night | wallpaper | The terminal's colours: from the wallpaper, your own colors.properties, or a built-in scheme. |

## Motion and battery

| Setting | Id | Values | Default | What it does |
|---|---|---|---|---|
| Animation speed | `motion.animation_speed` | slower, normal, faster, off | normal | How fast the launcher's own animations run, or whether they play at all. |
| Page transition | `motion.page_transition` | slide, depth, fade, stack | slide | How a page turns when you swipe between Home pages, the Terminal and windows. |
| Idle animations | `motion.idle_animations` | false, true | false | Lets the retro screen effect play small glitches while the terminal sits idle. |
| Idle glitch rate | `motion.idle_tear_rate` | rare, sometimes, often | rare | How often the idle animations glitch the terminal. |
| Cursor trail | `motion.cursor_trail` | false, true | true | Draws a trail behind the terminal's cursor as it moves. |
| Wallpaper parallax | `motion.wallpaper_parallax` | false, true | true | Moves the wallpaper a little as pages and windows slide. |
| Live windows | `motion.live_windows` | false, true | true | Keeps windows updating while you swipe between them. |
| Reduce idle activity | `battery.reduce_idle` | false, true | false | Lets the launcher do less in the background while you are not using it. |
| Glass refraction | `glass.refraction` | false, true | true | Makes glass surfaces bend and shine the way real glass does. |
| Terminal effect | `terminal.effect` | none, crt, crt_green, crt_amber, crt_material, tft, starfield | none | Gives the terminal an old monitor look, stars in its glass, or none. |
| Screen events | `terminal.screen_events` | false, true | true | Lets the terminal's bell and other events flicker the screen effect. |
| Effect blending | `terminal.effect_composite` | false, true | false | Blends the retro effect into the terminal's colours. |
| Low memory preset | `battery.low_memory_preset` | false, true | false | Switches off the costliest effects and lightens the look so the launcher runs on less. |
| Live blur | `glass.live_blur` | true or false | true with Terl on a phone with more than 6 GB of RAM, else false | Blurs whatever moves behind glass surfaces, not just the wallpaper. |

## Status bar, dock and Home

| Setting | Id | Values | Default | What it does |
|---|---|---|---|---|
| Battery in the status bar | `status.battery` | false, true | false | Shows the battery level in the status bar. |
| Media in the status bar | `status.media` | false, true | true | Shows what is playing in the status bar. |
| Weather in the status bar | `status.weather` | false, true | true | Shows the weather in the status bar. |
| AM and PM on the clock | `status.clock_am_pm` | false, true | true | Shows AM or PM beside the status bar clock. |
| Dock style | `dock.style` | docked, floating | docked | Whether the dock and bars sit on the screen's edge or float as cards. |
| Notification dots | `notifications.dots` | false, true | false | Marks app icons that have notifications. |
| Notification badge | `notifications.badge_style` | dot, count | dot | Whether an app icon shows a dot or the number of notifications. |
| Quick reply swipe | `home.quick_reply_swipe` | false, true | true | Swipe up on an app icon that has a notification to reply from the dock. |
| Auto-open keyboard | `drawer.search_on_open` | false, true | false | Automatically show the keyboard when opening the app drawer. |
| Frequent apps in dock | `drawer.most_used_page` | false, true | false | Adds a page to the dock with the apps you open most. |
| Open the only match | `drawer.open_only_match` | false, true | false | Opens the app by itself when a search finds just one. |
| Reflection | `dock.reflection` | 0 to 100 | 50 | How strongly the dock's apps reflect below them, from off to full. |
| A–Z letters | `home.az_edge` | off, left, right, bottom | off | Where Home's A–Z letters stand: off, or along the left, right or bottom edge. |
| Labels | `home.labels` | false, true | true | Shows the names under Home's icons and folders. |
| Label size | `home.label_size` | small, default, large | default | How large the names under Home's icons and folders are. |
| Label shadow | `home.label_shadow` | false, true | true | Puts a soft shadow under Home's names, so they read on a light wallpaper. |
| Two-line labels | `home.label_two_lines` | false, true | false | Lets a long name under a Home icon take a second line. |
| Folders | `home.folders` | compact, default, comfortable | default | How tightly a Home folder packs its apps. |
| Widget numerals | `home.numerals` | sans, mono | sans | Whether Home's clock and widgets draw their numbers in a sans or a monospaced face. |
| AI page | `home.ai_page` | false, true | false | Adds the Assistant as a page to the left of your first Home page. |
| Monochrome icons | `home.monochrome_icons` | false, true | false | Draws every app icon in grey. |
| Dock clock face | `dock.clock_face` | analog, numerals, slab, flip, lcd, led, tape, minimal | slab | The face the clock in the dock wears when it is two or three rows tall. |
| App search prefix | `drawer.search_prefix` | any characters; the first one starts the search | % | Type this character in the terminal to start app search. |
| Use Terl as | `home.use_as` | home, terminal | home | Whether Terl is your home screen with Home pages, or a terminal that opens on its windows. |
| Home | `home.start_in` | home, workspace | home | Where the launcher opens and where the Home button takes you: a Home page or Workspace 1. Chosen in Overview: hold its card and pick Set as home. |
| Home Dock cells | `bar.home.cells` | 6 to 12 | 10 | How many cells wide the Home Dock is. |
| Home Dock row height | `bar.home.row_height` | 36 to 56 | 44 | How tall a button row of the Home Dock is, in dp. |
| Home Dock row 1 | `bar.home.row.1` | keys, buttons and blocks; . is an empty cell | not set | The buttons and blocks on row 1 of the Home Dock, left to right. |
| Home Dock row 1 shown | `bar.home.row.1.show` | always, keyboard down or typing, then optionally , every page | always | When row 1 of the Home Dock shows. |
| Home Dock row 2 | `bar.home.row.2` | keys, buttons and blocks; . is an empty cell | not set | The buttons and blocks on row 2 of the Home Dock, left to right. |
| Home Dock row 2 shown | `bar.home.row.2.show` | always, keyboard down or typing, then optionally , every page | always | When row 2 of the Home Dock shows. |
| Terminal Dock cells | `bar.terminal.cells` | 6 to 12 | 10 | How many cells wide the Terminal Dock is. |
| Terminal Dock row height | `bar.terminal.row_height` | 36 to 56 | 44 | How tall a button row of the Terminal Dock is, in dp. |
| Terminal Dock row 1 | `bar.terminal.row.1` | keys, buttons and blocks; . is an empty cell | not set | The buttons and blocks on row 1 of the Terminal Dock, left to right. |
| Terminal Dock row 1 shown | `bar.terminal.row.1.show` | always, keyboard down or typing, then optionally , every page | always | When row 1 of the Terminal Dock shows. |
| Terminal Dock row 2 | `bar.terminal.row.2` | keys, buttons and blocks; . is an empty cell | not set | The buttons and blocks on row 2 of the Terminal Dock, left to right. |
| Terminal Dock row 2 shown | `bar.terminal.row.2.show` | always, keyboard down or typing, then optionally , every page | always | When row 2 of the Terminal Dock shows. |

## Keys

| Setting | Id | Values | Default | What it does |
|---|---|---|---|---|
| Leader | `keys.leader` | terl, ctrl+alt, custom | terl | What starts every shortcut: the Terl key (Ctrl+Alt on a hardware keyboard), Ctrl+Alt, or keys you choose. |
| Custom leader | `keys.leader_chord` | two or more keys with Ctrl or Alt | none | The keys of a custom leader: ctrl+shift is held with the key, ctrl+b is pressed before it. |

## Terminals, keyboard and Linux apps

| Setting | Id | Values | Default | What it does |
|---|---|---|---|---|
| Terminal core | `terminal.core` | termux, libghostty | termux | Which engine new terminals run on. |
| Scrollback | `terminal.scrollback` | 100 to 50000 | 2000 | How many lines a terminal keeps for scrolling back. |
| Bell | `terminal.bell` | vibrate, beep, ignore | vibrate | What a terminal does when a program rings its bell. |
| Display server | `linux.display_server` | x11, wayland | x11 | Whether Linux apps open on X11 or on Wayland, each app in its own window. |
| Camera cutout | `cutout.mode` | automatic, custom | automatic | Keeps clear of the camera where the phone reports it, or where you place it. |
| Room around the camera | `cutout.inset` | 0 to 24 | 4 | How much space is kept clear around the camera cutout, in dp. |
| Key sound | `keyboard.key_sound` | false, true | false | Plays a click as you type on the launcher keyboard. |
| Key preview | `keyboard.key_popup` | false, true | true | Shows the letter above your finger as you press a key. |
| Vibrate on keypress | `keyboard.haptics` | false, true | true | Gives a short vibration for each key you press. |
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
| Global corners | `look.corners` | -1 to 40 | 24 | How round the corners are, in dp; the lowest value follows each surface's style. |
| Global shine | `look.shine` | 0 to 100 | 50 | How much light catches the glass's rim and lens. |
| Global vibrancy | `look.vibrancy` | 70 to 150 | 100 | How much the glass lifts the colours behind it. |
| Global edge gap | `look.margin` | 0 to 48 | 12 | The gap between the glass and the screen edge, in dp. |
| Status bar opacity | `look.status.opacity` | 0 to 100 | 34 | The status bar's own opacity; until you set one it follows the Global look. |
| Status bar blur | `look.status.blur` | 0 to 7 | 2 | The status bar's own blur; until you set one it follows the Global look. |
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
| Wall strip height in portrait | `layout.sizes.portrait.wall_strip_height` | 56 to 128 | 84 | How tall the strip of wall controls is, in dp. |
| Dock height in landscape | `layout.sizes.landscape.dock_height` | 0.4 to 3.0 | 2.18 | How tall the dock is, as a multiple of the standard height. |
| Keyboard height in landscape | `layout.sizes.landscape.keyboard_height` | 0.5 to 1.6 | The standard height | How tall the in-app keyboard is, as a multiple of the standard height. |
| Keyboard bottom space in landscape | `layout.sizes.landscape.keyboard_chin` | 0 to 48 | 0 | The space under the in-app keyboard, in dp. |
| Wall strip height in landscape | `layout.sizes.landscape.wall_strip_height` | 56 to 128 | 84 | How tall the strip of wall controls is, in dp. |

The other layout fields, such as where a bar sits on a page, are listed by `launcherctl config list` and described under [layout](LauncherCtl.md#layout).
