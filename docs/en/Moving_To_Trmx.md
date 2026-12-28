# Moving to the Trmx edition
<!-- asked: is the Nix edition going away | VAJ edition is not getting security updates anymore | what is the Trmx edition | which edition replaces Nix and VAJ -->

The **Nix edition** (`com.termux.launcher.nix`) and the **VAJ edition** (`io.vaj.tl`) retire with
version 2.0 and get no updates after that. The **Trmx edition** (`io.trmx.tl`) takes their place:

- It is the same launcher, with the same settings.
- It installs beside the edition you have, and beside the official Termux app too.
- `pkg install` gets Termux's own packages, straight from Termux's repositories.

**Nothing is removed, and nothing moves by itself.** The two apps keep separate files, so you can try
Trmx for a while and take your things over when you like it. Trmx needs a 64-bit phone, as the Nix
and VAJ editions do.

## 1. Install it
<!-- asked: how do I install the Trmx edition | where is the Trmx APK | add Trmx to Obtainium -->

- **With Obtainium:** [add the Trmx edition](https://apps.obtainium.imranr.dev/redirect?r=obtainium://app/%7B%22id%22%3A%22io.trmx.tl%22%2C%22url%22%3A%22https%3A%2F%2Fgithub.com%2FPickleHik3%2Ftermux-launcher%22%2C%22author%22%3A%22PickleHik3%22%2C%22name%22%3A%22Termux%20Launcher%20%28Trmx%29%20pre-release%22%2C%22additionalSettings%22%3A%22%7B%5C%22includePrereleases%5C%22%3Atrue%2C%5C%22fallbackToOlderReleases%5C%22%3Atrue%2C%5C%22filterReleaseTitlesByRegEx%5C%22%3A%5C%22%5Etrmx-v%5B0-9%5D%5C%22%2C%5C%22verifyLatestTag%5C%22%3Afalse%2C%5C%22apkFilterRegEx%5C%22%3A%5C%22_trmx_%5C%22%2C%5C%22invertAPKFilter%5C%22%3Afalse%2C%5C%22autoApkFilterByArch%5C%22%3Atrue%2C%5C%22versionExtractionRegEx%5C%22%3A%5C%22%5B0-9%5D.%2A%5C%22%7D%22%7D).
- **By hand:** open the [Trmx releases](https://github.com/PickleHik3/termux-launcher/releases?q=trmx&expanded=true),
  take the newest one and install its `arm64-v8a` APK.

Until 2.0.0 is out, the Trmx edition comes as a pre-release only.

Open it once and let it finish its first start. The two apps have much the same name and icon. To see
which one you are in, open **Settings → System → About & help → Version and build**: the new one's
package name is `io.trmx.tl`.

## 2. Take your settings along
<!-- asked: how do I move my launcher settings to Trmx | my Dock layout did not copy to the new edition | import settings from Nix edition -->

1. In the old app, open **Settings › System › Backup & restore** and tap **Export settings**.
2. In Trmx, open the same page, tap **Import settings** and pick the file you saved.

This brings the look, the Dock, the drawer, the keyboard and your files in `~/.termux`. Trmx restarts,
which closes its open terminals. Widgets, permissions and downloaded fonts need setting up again. If
you use on-device AI, **Export AI models** and **Import AI models** on the same page move the models.

## 3. Take your files along
<!-- asked: how do I move my home folder to the Trmx edition | my files are not in the new app | back up my Nix home -->

In **both** apps, let the terminal reach your phone's storage: **Settings › System › Permissions &
services › Files and media**.

In the **old** app, save what you want to keep. Name your own files and folders in place of these:

```sh
cd ~
/system/bin/tar -chf /sdcard/Download/my-files.tar projects notes.txt .ssh .gitconfig
```

`tar` says so when one of them is not there, and saves the rest. The `h` saves what a link points to:
in the Nix edition, files that Home Manager wrote are links to the Nix store.

In **Trmx**:

```sh
cd ~
tar -xf /sdcard/Download/my-files.tar
```

The file can hold your SSH keys, and other apps can read Downloads: delete it once you are done, with
`rm /sdcard/Download/my-files.tar`.

A script that starts with a path of the old app, such as `#!/data/data/io.vaj.tl/files/usr/bin/bash`
or `#!/nix/store/…/bin/bash`, has to be changed: `termux-fix-shebang my-script` does it.

## 4. Install your programs
<!-- asked: how do I install my Nix packages in Trmx | what replaces nix profile install | pkg names for my programs -->

Packages do not move over. Install the ones you use again:

```sh
pkg install git openssh neovim
```

From the **VAJ** edition, `apt-mark showmanual` in the old app lists what you installed there. Coming
from the **Nix** edition, this is what changes:

| Nix edition | Trmx edition |
|---|---|
| `nix profile install nixpkgs#foo` | `pkg install foo` |
| a line in `nix-on-droid.nix`, then `nix-on-droid switch` | `pkg install foo` |
| `nix flake update`, then switch | `pkg upgrade` |
| `nix search nixpkgs foo` | `pkg search foo` |

Termux has fewer packages than Nix, and no list in a file with a rollback. For a program it does not
have, [a Linux distribution inside the terminal](Linux_Apps_From_A_Distro.md) often does.

The add-on apps belong to one edition each. If you use one, install the newest `trmx` release of
[Termux:API](https://github.com/PickleHik3/termux-api/releases?q=trmx&expanded=true),
[Termux:Styling](https://github.com/PickleHik3/termux-styling/releases?q=trmx&expanded=true) or
[Termux:Boot](https://github.com/PickleHik3/termux-boot/releases?q=trmx&expanded=true).

## 5. Switch over
<!-- asked: how do I make Trmx my home app | can I uninstall the Nix edition now | remove the old edition -->

1. In Trmx, open **Settings › System › Default home app** and pick it.
2. Use it for a few days with both installed.
3. When nothing is missing, uninstall the old app and its add-ons. **This deletes that app's files for
   good.**

Something you need is not there? [Open an issue](https://github.com/PickleHik3/termux-launcher/issues)
and say what you use it for.
