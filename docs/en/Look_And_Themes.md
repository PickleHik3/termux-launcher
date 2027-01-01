# Look and themes
<!-- asked: how do I change the look and theme | everything looks different after I updated | change appearance -->

This page covers the glass every surface wears, the colours, the terminal's look (cursor trail and
screen effects) and icons. All of it is changed in [edit mode](Edit_Mode.md); the wallpaper has its
own page, [Wallpaper](Wallpaper.md).

(Before 2.0 this was the Appearance editor with six cards. Edit mode replaces it; the cards are now
Global, Wallpaper, Home, Workspace, Dock and Keyboard.)

## Looks
<!-- asked: how do I switch to frosted glass | every surface looks the same now | pick a glass look -->

A **Look** is the glass every surface wears: the Dock, the keyboard, windows, sheets, menus and Home
widgets. On edit mode's Global card, swipe through the Looks one at a time, full size on the live
desktop:

- **Clear**: clear glass with a visible edge.
- **Frosted**: a blurred face.
- **Tinted**: glass mixed with the accent colour.
- **Solid**: opaque, a plain window.
- **Prism**: clear glass with the deepest bend at its edges.
- **Custom**: your own numbers, kept while you try the others.

**Opacity**, **Blur** and **Tint** sit under every Look. Moving one makes Custom of the Look you
wear. Picking a Look puts every surface on it, asking first if a surface holds a value of its own.
One Look covers every page and both orientations.

## Glass
<!-- asked: how do I make the glass bend light | the glass stays flat and boring | turn on glass refraction -->

The glass behaves as a physical slab: its edges bend what lies behind them and catch the light of
the wallpaper around, and a focused window is lit from beneath its glass. Anything standing over
glass blurs what is beneath it, so text over a window or widget stays readable. Menus, popovers and
pills wear solid tonal fills with a lit top edge and a soft shadow instead.

The bending needs Android 13 or newer and a wallpaper set through the launcher (edit mode's
Wallpaper card, or `launcherctl wallpaper set`); with any other wallpaper the glass stays flat. Its
motion follows **Animation speed**, and reduced motion, battery saver and **Reduce idle activity**
keep it still.

Under **Settings → System**, in **Glass** and **Battery & performance**:

- **Glass refraction** off makes the glass flat frosted glass, with no bending and no light from
  the wallpaper, and swipes get smoother on a weaker phone.
- **Live blur** blurs whatever moves behind glass, not just the wallpaper, and lets Video and
  Shader wallpapers play. It costs battery and memory.

The two glass switches are there from Android 13. **Reduce idle activity** turns both off, and
turning either on again turns **Reduce idle activity** off. Each says so when the glass still waits
for something, such as a wallpaper set through the launcher.

Why glass works this way: [ADR 0033](../adr/0033-glass-is-a-physical-material.md).

## Effects
<!-- asked: my phone feels slow | the launcher uses too much memory | how do I turn all the effects off | make it lighter for my old phone | low memory preset -->

**Settings → System → Effects** sets the effects together:

- **Low memory** switches off the costliest effects and wears plain frosted glass.
- **Balanced** bends the glass and slides the wallpaper with your pages, but keeps **Live blur** off,
  so Video and Shader wallpapers stay still.
- **Full** adds **Live blur**. It is there from Android 13.

A preset moves the switches on the page and locks none of them. Change any one yourself and
**Effects** shows the preset that matches, or none for your own mix. Leaving **Low memory** brings
back the look and effects it replaced, except what you changed in the meantime.

On a first install, a phone with 8 GB of memory or more and a strong graphics chip keeps every effect
on. Any other starts on **Balanced**. Pick another here at any time; an update never changes your choice.

## A surface's own look
<!-- asked: how do I give the dock its own blur | my dock keeps following the global look | set dock blur only -->

The Dock, the keyboard and windows may each hold their own **Opacity** and **Blur** instead of
following Global; set them on that thing's card in edit mode. A link by the row means it follows
Global, a broken link that the value is its own; tap the broken link for **Follow Global**. The app
drawer, search and menus match the Dock. Home widgets always wear the Look. The AI page looks like a
window: it has the windows' **Opacity** and **Blur** and the terminal's background.

**Wallpaper tint**, on the Workspace card, shades the wallpaper between and around windows only.
Home has its own **Wallpaper tint** on the Home card, for a dimmer wallpaper behind Home; it is off
until you set it. The Dock, bars and keyboard show either through their glass.

## Shape and colour
<!-- asked: how do I turn on dark mode | switch between the light and dark theme | how do I make terminal text sharper | the text is too faint to read | harder contrast -->

On the Global card:

- **Shape**: **Corner radius**, up to 24 dp, for every surface (windows follow it until you set
  their own on the Workspace card), and **Margin**.
- **Colour**: the theme (**System**, **Light**, **Dark** or **Black**), the accent, and **Colours
  from wallpaper**, which matches the launcher and the terminal to the wallpaper.
- **Reading**: **Contrast**, **Keep text readable** and **Thicker glass behind text**.

**Contrast** (**Softer**, **Default** or **Harder**) sets how strongly the terminal's text stands
out: Harder gives brighter text, a deeper background and richer colours. The launcher's own words on
glass follow it too, as on the keyboard and in the app drawer. On a see-through terminal it is judged against the wallpaper you can
see; over a wallpaper too bright for light text, the terminal switches to dark text and tells your
programs it is in light mode.

**Thicker glass behind text** makes bars, sheets and menus more solid so text stays easy to read.

To make the launcher's text larger, use Android's own **Font size**; the launcher has no text size
of its own. A pinch zooms a terminal.

## The terminal's look
<!-- asked: how do I add a cursor trail | change cursor trail | animate the cursor | show on the cursor when a command is done or failed -->

On the Workspace card's **Terminal** tab, for every terminal: the font, its size and the cursor.
Their colours are on the Global card's **Colour** tab.

- **Cursor animation**: what the cursor does while it waits. **Off**, **Blink**, **Breathe** (your
  cursor fades out and in), **Comet** (a light runs along an underline), **Pixel stack** (four blocks
  light up from the bottom) or **Echo** (a thin bar sends out a wave). It stops after 15 seconds until
  the next key, and gives way when a program such as vim sets its own cursor.
- **Cursor trail**: **Off**, **Default**, **Motion blur**, **Railgun**, **Torpedo**, **Pixie dust**,
  **Comet**, each shown on a small terminal; tap one to use it. The trail follows you into another
  pane after a pause.

**Settings → Workspace → Command status on the cursor**, off by default, shows how a command is doing
in the terminal you type in: a line moves in a frame while it runs, the cursor grows once when it has
worked, and shakes in red when it has failed. The line rests too once the terminal has stood still for
15 seconds. The shell has to say when a command starts and ends. fish 4 does so by itself; for bash or zsh
add one line, then open a new shell:

```sh
# in ~/.bashrc
source ~/.termux/shell-integration/termux-launcher.bash
# or in ~/.zshrc
source ~/.termux/shell-integration/termux-launcher.zsh
```

Fonts are on [Terminal fonts](Terminal_Fonts.md).

## The screen effect
<!-- asked: terminal effects make the text blurry | make the scanlines weaker | make the CRT screen flat | where did the CRT effect go | make the CRT keyboard see-through | make the Dock solid with the CRT | the top bar is see-through with the CRT | change the CRT to green or amber | make the Dock match the CRT | make the Assistant look like a CRT -->

First on the Workspace card's **Look** tab. Each effect is shown on a small terminal; tap one to use
it.

- **Screen effect**: **None**, **CRT**, **TFT** or **Starfield**. The Dock, bars, keyboard and command
  palette change to match it on a Workspace; their own tint comes back with **None**, and on Home.
  They are as see-through as their **Opacity** says: the Look's, or the one on edit mode's Dock and
  Keyboard cards. 100% makes them solid. Needs Android 13 or newer.
- **On the Assistant's page**: the page, its Dock and the keyboard there wear the effect too. On for new
  installs; an updated one keeps the page as it was until you turn this on.
- **CRT colour** (CRT only): **None** keeps your terminal's colours; **Material**, **Green** and
  **Amber** make the whole picture one colour.
- **Control style** (CRT only): what the Dock, bars, keyboard and command palette are made of.
  **Graphite** is dark, **Ink** is black with thin lines, **Stone** is pale with raised buttons. Over a
  dark wallpaper a see-through Stone turns a little darker and its text pale, so it stays readable.
- **Effect strength**: how much of the effect you see.
- **Screen curve** (CRT only): how far the picture bends, from flat to deeply curved.
- **Composite signal** (CRT only, off by default): blends neighbouring pixels sideways so dithering
  and pixel art read as shades; text gets a little softer.

## A border round a single window
<!-- asked: how do I put a border around one window | my Linux app has no border | the CRT effect looks better with a border | hide the border of a single terminal -->

A terminal or Linux app alone in its window fills the screen with no border or title bar. To give
it both, turn on, on the Workspace card:

- **Frame a single terminal**, on the **Shape** tab, for terminals;
- **Frame a single Display**, on the same tab, for Linux apps and the X11 Display.

A Linux app in the Display place always has them.

## Icon pack
<!-- asked: how do I install a new icon pack | all my icons turned grey | change icon pack -->

**Icon pack** is on edit mode's Home card, **Icons** tab, previewed on your real Dock. Tap a tile to
apply it at once; the first tile, **System**, uses the apps' own icons. **Settings → Home →
Monochrome icons** draws every icon in grey.

## Tools that follow the terminal colours
<!-- asked: how do I make starship match my colors | my command line tools lost their theme | sync tui app themes -->

Pick tools in **Settings → Workspace → TUI app themes** and the launcher writes their theme file whenever the palette changes, then
wires it into the tool's own config. Turning one off puts its config back. Built in: Starship,
Helix, tmux, bat, Yazi, fzf, lazygit, Neovim and herdr.

Each tool's config stays yours apart from the lines the launcher writes, which sit between
`# >>> launcher-material >>>` and `# <<< launcher-material <<<` markers. For herdr that is
`auto_switch` in `[theme]` and the `[theme.custom.dark]` and `[theme.custom.light]` palettes; a
line of your own with one of those names is commented out with a `# launcher-material:` prefix
and put back when you turn the tool off. The sidebar rows in `[ui.sidebar.spaces]`,
`[ui.sidebar.agents]` and `[ui.sidebar.agents.rows_by_agent]` are only defaults: write your own
row there and the launcher keeps it, content and colours, through every re-theme.

To add your own, make a folder `~/.termux/theme-templates/<id>/` holding a `template.properties`
manifest, the file to render and its hooks:

```properties
name      = Starship
summary   = Prompt palette
input     = starship.toml
output    = ~/.config/launcher-material/starship.toml
post_hook = apply.sh
undo_hook = undo.sh
```

- Templates in that folder apply because they are there; an id that matches a shipped template
  replaces it. `output` understands `~`, `$VAR` and `${VAR}`.
- The input is plain text with `{{ colors.<token>.<mode>.<format> }}` placeholders, for example
  `{{ colors.primary.dark.hex }}`. Tokens are the keys in `~/.termux/material-colors.properties`;
  mode is `default`, `dark` or `light`; formats are `hex`, `hex_stripped`, `rgb`, `rgba`, `red`,
  `green` and `blue`. `{{ mode }}` renders `dark` or `light`. An unknown token or format skips the
  template and logs why.
- `post_hook` runs after the file is written, `undo_hook` when the template is turned off. Both run
  as `bash <hook>` from the template folder with `TERMUX_THEME_ID`, `TERMUX_THEME_DIR`,
  `TERMUX_THEME_OUTPUT` and `TERMUX_THEME_MODE` set, and are stopped after thirty seconds. Make them
  repeatable, and have the undo remove exactly what the apply added.
- An optional `setup_hook` is for a tool switched on by a line in your shell startup file. Turning
  the tool on offers you the command to run once; the launcher never edits that file itself.

### Colours in your own scripts
<!-- asked: how do I use the launcher colours in my shell script | tmux status line in wallpaper colours | material colors variables -->

The launcher also writes its palette to `~/.termux/material-colors.sh` and `.properties`. A wallpaper palette adds
`material-colors-dark.*` and `material-colors-light.*`. The store's fish setup
reads the colours already. For bash or zsh, add this to the shell's startup file:

```sh
if [ -r "$HOME/.termux/material-colors.sh" ]; then
    . "$HOME/.termux/material-colors.sh"
fi
```

Each token is then a variable, such as `TERMUX_MATERIAL_PRIMARY` or `TERMUX_MATERIAL_SURFACE_CONTAINER`. tmux reads one as
`#{E:NAME}`:

```tmux
set -g status-style "fg=#{E:TERMUX_MATERIAL_ON_SURFACE},bg=#{E:TERMUX_MATERIAL_SURFACE_CONTAINER}"
```

## Theming from a color scheme
<!-- asked: how do I use my termux color scheme | the launcher does not match termux colors | import color scheme -->

Turn **Colours from wallpaper** off, or apply a Termux:Styling scheme, and the launcher's chrome
(the Dock, the app drawer, the keyboard, the command palette) is built from
`~/.termux/colors.properties`. This
needs Android 11 or newer; below that only the terminal follows the scheme.

The scheme is the anchor: `background` becomes the surface, `foreground` the text, `color4` (or a
distinct `cursor`) the accent, `color1` the error colour and `color8` the dividers. The remaining
tones are derived from the background, with contrast repaired afterwards. A scheme that names neither
`background` nor `foreground` stands on the terminal's own black and white.

Override any colour in `~/.termux/launcher-theme.properties`, one token per line:

```properties
primary                = color3
surface_container_high = lighten(surface, 0.08)
outline_variant        = mix(on_surface, surface, 0.78)
scrollbar              = alpha(on_surface_variant, 0.3)
```

A value is a hex colour, a scheme key (`background`, `foreground`, `cursor`, `color0` to `color15`),
another token, or `lighten`, `darken`, `mix` or `alpha` over those. Amounts take `0.25` or `25%`.
Lines that do not parse are ignored and logged. Single tokens in this file also apply on top of
wallpaper colours.

The tokens are `surface`, `surface_dim`, `surface_bright`, `surface_container_lowest`,
`surface_container_low`, `surface_container`, `surface_container_high`,
`surface_container_highest`, `on_surface`, `on_surface_variant`, `outline`, `outline_variant`,
`scrollbar`, `primary`, `on_primary`, `primary_container`, `on_primary_container`, the
`secondary`, `tertiary` and `error` families spelled the same way, and `inverse_surface`,
`inverse_on_surface` and `inverse_primary`.

## Reduce idle activity
<!-- asked: how do I save battery when idle | animations keep running when i am away -->

**Settings → System → Reduce idle activity** ("Lets the launcher do less in the background while
you are not using it.") is off by default. With it on:

- **Glass refraction** and **Live blur** are off, so the glass keeps still and Video and Shader
  wallpapers do not play;
- clocks change their digits in place instead of turning them;
- a long title in Now playing does not scroll, and its **Sound bars** move less often;
- the CPU and memory readings are taken a third as often;
- the CRT screen effect's **Idle animations** do not play.
