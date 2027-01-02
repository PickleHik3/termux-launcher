# Following a Termux guide
<!-- asked: does a Termux guide work here | what does Running as Termux mean | a script says it only works in Termux | bad interpreter /data/data/com.termux -->

Guides written for the Termux app work here too. Copy the commands as they are: `pkg install`,
`curl … | bash`, a script you download and run. The packages are Termux's own.

One thing differs. This app keeps its files in a folder of its own, and some scripts have Termux's
folder, `/data/data/com.termux`, written into them. The launcher notices those and takes care of it.

## "Running as Termux"
<!-- asked: what is the grey line Running as Termux | why did it install proot | getting proot needed once -->

This grey line means the script was written for the Termux app, so it runs where it finds this app's
files in Termux's folder. What it installs is moved to this app's paths afterwards and works
like anything else you install.

The first time, it installs `proot`, a small Termux package. A script takes up to a second longer to
start this way, and one that runs thousands of small commands takes about twice as long.

## A command failed
<!-- asked: the command failed because of the termux path | Made for Termux notice | run the last command again as Termux -->

When the error names Termux's folder, a message says **Made for Termux**. Tap it to run the
command again as Termux. The message needs Bash, the shell you start with, or another shell with the
launcher's [shell integration](Programs_Inside_The_Terminal.md).

You can also do it yourself:

```sh
as-termux                   # the last command again, as Termux
as-termux ./install.sh      # any command
```

If it fails as Termux too, a second message copies the details and opens the launcher's issue page,
where you paste them. Please report it there, not to the Termux team or the guide's author: the
difference is on our side.

## What does not carry over
<!-- asked: Termux:API does not work | can I restore my Termux backup | can I use Termux and this app together -->

- **Add-ons made for the Termux app** cannot talk to this one. It has its own
  [Termux:API](https://github.com/PickleHik3/termux-api/releases?q=trmx&expanded=true),
  [Termux:Styling](https://github.com/PickleHik3/termux-styling/releases?q=trmx&expanded=true) and
  [Termux:Boot](https://github.com/PickleHik3/termux-boot/releases?q=trmx&expanded=true): take the newest
  release whose tag starts with `trmx-`. There is no Termux:Widget for it.
- **A backup made in the Termux app** has its folder written into thousands of files. Install the
  packages again and copy over your own files instead.
- **`pacman`** is not supported. Use `pkg` or `apt`.
- **Two SSH servers** cannot share port 8022. If the Termux app runs one, start yours with
  `sshd -p 8023`.

The Termux app can stay installed beside this one; neither touches the other's files.
