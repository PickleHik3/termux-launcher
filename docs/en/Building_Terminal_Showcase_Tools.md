# Building terminal showcase tools
<!-- asked: how do I add animated images to my terminal | my terminal gif only shows the first picture | terminal image tools -->

Trmx Launcher supports Sixel and the Kitty graphics protocol, including terminal-driven animated
images. The normal Termux `fastfetch` package can send a static Kitty image, but it currently sends
only the first frame of an animated GIF. Sigye v0.6.0 does not build from its unmodified source on
Android because its clipboard dependency has no Android backend.

You do not need to build either one: `tlstore install fastfetch sigye` installs ready ones
([Tlstore](Tlstore.md)). This page is for building them yourself.

The pinned, auditable recipes for both are in the
[PickleHik3/tlstore](https://github.com/PickleHik3/tlstore) repository under `recipes/`; paths below are
relative to a checkout of it. They install into `~/.local`, leaving files owned by APT untouched. The
store's own builds can be newer than these recipes.

## Before building
<!-- asked: how do I make my locally built program run first | the old version still opens instead of my new build | get build source code -->

The build goes into `~/.local/bin`, which new terminals search before `$PREFIX/bin`, so the locally
built Fastfetch wins over the Termux package. If your shell's own startup file sets `PATH`, keep
`~/.local/bin` first there.

Clone the recipe repository if you do not already have its source tree:

```sh
pkg install git
git clone --depth 1 https://github.com/PickleHik3/tlstore.git
cd tlstore
```

The recipes use exact upstream commits. Review the scripts and adjacent patch files before running
them if you want to verify every source change.

## Sigye clock
<!-- asked: how do I build the animated clock program | the build stops because the compiler is too old | install animated clock -->

This recipe builds Sigye v0.6.0. Its `arboard` dependency deliberately
has no Android backend, so the unmodified release fails to compile for Termux. The included patch
makes `arboard` a non-Android dependency and uses the Termux clipboard command on Android.

Install the compiler and build:

```sh
pkg install git rust
./recipes/termux/sigye/build.sh
sigye
```

Sigye v0.6.0 requires Rust 1.97.1 or newer. If `rustc --version` reports an older version, update
the Termux `rust` package before building.

Sigye itself runs without Termux:API. Its `u` and `i` clipboard shortcuts additionally require the
`termux-api` package and the matching Termux:API Android add-on:

```sh
pkg install termux-api
```

Use the Termux:API build matching your launcher edition. Without it, Sigye keeps running and reports
that the clipboard is unavailable.

## Fastfetch with animated Kitty graphics
<!-- asked: how do I set up fastfetch to show a moving gif | fastfetch logo stays still instead of animating | fastfetch moving logo -->

Install the native toolchain and image libraries, then run the recipe:

```sh
pkg install git clang cmake ninja pkg-config linux-headers imagemagick chafa zlib
./recipes/termux/fastfetch/build.sh   # same checkout
hash -r
fastfetch --version
fastfetch --list-features
```

The feature list must contain `imagemagick7` and `zlib`. The patch coalesces GIF frames, sends them
as Kitty animation frames, preserves their delays, and asks Trmx Launcher to keep looping the
animation after Fastfetch exits.

Get the example and change the image path in it. This replaces a `config.jsonc` you already have:

```sh
mkdir -p ~/.config/fastfetch
curl -fL -o ~/.config/fastfetch/config.jsonc https://raw.githubusercontent.com/PickleHik3/termux-launcher/4b598870df5cb44947e9fc475d8b245a59324cf6/docs/en/examples/fastfetch.jsonc
fastfetch
```

The important logo settings are:

```jsonc
"logo": {
  "type": "kitty",
  "source": "/absolute/path/to/image.gif",
  "width": 21
}
```

Use `"kitty"`, not `"kitty-direct"`: Android terminals cannot use Kitty's desktop file-transfer
path, while the direct in-band protocol is supported. Fastfetch's image cache is versioned by the
patch so an old static cached logo is not reused.

The patch places the logo through Kitty's Unicode placeholders, the mechanism
`kitten icat --unicode-placeholder` uses: the image is transmitted once as a virtual placement
(`U=1`) and Fastfetch then prints a grid of U+10EEEE cells whose foreground colour names the image
id and whose combining marks name each cell's row and column. Nothing about the placement depends
on where a terminal leaves the cursor after a graphics command, and the logo is ordinary text, so
it scrolls with the buffer and is repainted from the stored image by anything that redraws those
cells — tmux, a full-screen editor, a resize.

A placeholder grid is a whole number of cells, so the transmission carries both a column and a row
count and a logo whose pixel height is not a multiple of the cell height sits in a box up to one
cell taller than itself; Trmx Launcher scales it to fit that box without distorting it. The image
cache is versioned by the patch (`kittyc4`/`kittyu4`), so a logo cached by an earlier build is not
replayed.

This needs a terminal that implements Unicode placeholders, not only the graphics protocol. Termux
Launcher does; a terminal that ignores `U=1` stores the image, draws nothing, and shows the
placeholder cells as missing glyphs.

Set `"printRemaining": true` whenever the logo is taller than the module list. The logo is text
now, so the shell prompt that lands inside it clears those lines and the bottom of the image
disappears; `printRemaining` pads past the logo before Fastfetch exits. Sizing the logo to the
module list (`"width"`/`"height"`) does the same job by making it shorter.

Cross-building instead of building on the phone needs one extra piece: `recipes/cross/
termux-pwd-polyfill.h`, force-included by `recipes/cross/build-fastfetch.sh`. Bionic answers
`getpwuid()` for an app uid with `pw_dir="/data"`, and Fastfetch trusts passwd over `$HOME`, so a
binary built against the stock NDK sysroot looks for its config in `/data/.config/fastfetch`, never
finds it, and silently falls back to the built-in ASCII logo. Termux's own package builds avoid
this because termux-packages patches `pwd.h` inside its copy of the NDK sysroot. To check a binary
on device:

```sh
fastfetch -s Title --format json | grep -o '"homeDir":"[^"]*"'
```

It must report the Termux home, not `/data/`.

## Kitten (kitty's client binary)
<!-- asked: how do I display images in my terminal | the terminal remote control command does nothing | show images in terminal -->

`kitten` is the standalone Go client from kitty. Programs shell out to it — `kitten icat` is what
several file managers and Fastfetch's `kitty-icat` logo type invoke — and it is not in the Termux
repositories. Unlike the two recipes above it cannot practically be built on the phone: kitty's
generated Go sources are produced by a generator that needs a built kitty application, so the
recipe for it is a host cross-build. See `recipes/cross/README.md` in [PickleHik3/tlstore](https://github.com/PickleHik3/tlstore).

Trmx Launcher implements the in-band Kitty graphics protocol that `kitten icat` uses, so a
`kitten` binary built this way displays images here. Two things it will not do:

- `kitten icat` warns that it cannot create shared memory, because Android has no `/dev/shm`. It
  falls back to the in-band transfer, which is the supported path — the warning is noise.
- `kitten @ …` remote control does nothing. Trmx Launcher implements no kitty remote-control
  endpoint; `launcherctl` and the terminal action registry cover that ground with a different
  interface.

## Building on a host instead of on the phone
<!-- asked: how do I build these tools on my computer | building on my phone takes too long | build on my computer instead -->

Everything in `recipes/termux` can also be cross-compiled from a Linux host with the Android NDK,
which is useful when a device build is slow or the device is unavailable. `recipes/cross` contains
those scripts, including a helper that assembles a Termux sysroot from published `.deb` packages —
no Docker image and no `termux-packages` checkout are involved.

Host-built binaries are still unverified until they run on a device. Install them the same way the
on-device recipes do, into `~/.local/bin`.

### One build per launcher edition
<!-- asked: how do I build fastfetch for my specific app version | fastfetch will not start missing library error | build for my app version -->

Fastfetch is the exception to build once, install anywhere. It links `libandroid-glob` and
`dlopen`s ImageMagick and Chafa, finding all of them through a `RUNPATH` written at link time, and
the passwd polyfill bakes in the home directory and login shell as well. A binary built for one
edition's install prefix does not start under another's:

```
CANNOT LINK EXECUTABLE "fastfetch": library "libandroid-glob.so" not found
```

So pass the edition's prefix to both scripts. Take the sysroot from that edition's own repository
rather than relocating another one — the absolute paths inside the packaged `.pc` files carry the
prefix they were built for:

```sh
TL_SYSROOT=$PWD/sysroot-vaj TL_CACHE=$PWD/debs-vaj \
    TL_TERMUX_REPO=https://repo.pathayam.xyz recipes/cross/termux-sysroot.sh
TL_SYSROOT=$PWD/sysroot-vaj TL_OUT=$PWD/out-vaj \
    TERMUX_PREFIX=/data/data/io.vaj.tl/files/usr \
    TERMUX_HOME=/data/data/io.vaj.tl/files/home recipes/cross/build-fastfetch.sh
```

`readelf -d out-vaj/fastfetch | grep RUNPATH` must name the prefix you asked for, and every
`/data/data/...` string in the binary must too:

```sh
strings -a out-vaj/fastfetch | grep -o "/data/data/[^\"]*" | sort -u
```

The build fails outright if the polyfill did not take the prefix, because a binary that keeps the
default one would resolve the home directory to another edition's.

The tlstore catalog installs the asset matching the edition it runs in — `fastfetch-aarch64` for
`com.termux`, `fastfetch-io.vaj.tl-aarch64` for `io.vaj.tl` — and skips the item with a build hint
when nothing is published for that prefix.

Nothing else needs this. Building on the phone is edition-correct by construction:
`recipes/termux/fastfetch/build.sh` uses the running edition's own toolchain and prefix. `sigye` and
`kitten` carry neither a `RUNPATH` nor any absolute prefix, so one build of each serves every
edition.

## Recipe controls and troubleshooting
<!-- asked: how do I change where the build gets installed | fastfetch keeps using the old saved image | refresh logo cache -->

Both scripts support these environment variables:

- `TL_INSTALL_PREFIX` changes the install root; the default is `~/.local`.
- `TL_BUILD_JOBS` limits parallel compilation; for example, use `TL_BUILD_JOBS=2` on a device short
  on memory.
- `TL_KEEP_BUILD=1` preserves the temporary source/build tree and prints its location when the
  script exits.

If the system Fastfetch still runs, check `command -v fastfetch` and put `~/.local/bin` first in
`PATH`. If a previous logo is reused, regenerate Fastfetch's image cache with
`fastfetch --logo-recache true`.

These patches are intentionally pinned. When either upstream revision changes, refresh and retest
the patch instead of silently applying it to different source.
