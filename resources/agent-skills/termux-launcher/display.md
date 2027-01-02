# Apps on the display

Depth: `docs/X11_Display.md`.

`launcherctl screenshot` leaves Linux apps out: you cannot see what the display renders, so say so plainly
rather than implying you will check it. For a web page, use terminal-browser (SKILL.md), never a
browser on the display.

## Opening an Android app

```sh
launcherctl launch <name>       # see launcherctl.md
```

## Opening a Linux (X11) app

The launcher has an embedded X11 display (no separate Termux:X11 app needed). The drawer's Linux
apps are the ones to open by id:

```sh
launcherctl linux-apps | cut -f1,2          # id and name of every Linux app the drawer shows
launcherctl linux-app open distro:arch:firefox   # as a tap in the drawer, on the display the user chose
launcherctl launch gimp                     # or by name, like an Android app
```

or by hand:

```sh
termux-x11 :0 &
export DISPLAY=:0
gimp &
```

`linux-app open` prints `opened ID` once the launch is handed over; it does not wait for a window.
It exits 1 with a one-line reason when the id is unknown or Linux apps are unavailable (the
launcher's Home has to have been shown since it started). `launcherctl launch <query>` matches a
Linux app the same way it matches an Android one.

## GPU acceleration

```sh
launcherctl x11 gpu           # which acceleration row fits this phone, JSON
launcherctl x11 gpu --env     # same, as KEY=value lines
launcherctl x11 gpu --table   # the profiles the graphics benchmark tries
eval "$(launcherctl x11 gpu --env)"
```

The environment a Linux app gets (display, sound, graphics) is listed in
`docs/Linux_Environment.md`; whole desktops are in `docs/Desktops.md`.

Or let it self-test: `termux-x11-gpu-setup`.

## The on-screen keyboard following an X11 text field

```sh
launcherctl keyboard show --source focus
launcherctl keyboard hide --source focus
launcherctl keyboard hide --hold     # keep it down while a full-screen program runs
```

## What you cannot do

- See what a Linux app shows: a picture of the launcher has its pane without what is in it.
- No clipboard read from an X11 app beyond the same OSC 52 rules as the terminal.
- Settings, the look and layouts can be changed (`launcherctl.md` → *Settings, the look and
  layouts*), but only when the user asks.
