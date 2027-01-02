---
status: accepted
date: 2026-11-27
---

# The app is Trmx Launcher, and keeps Termux's package

"termux-launcher" leads people to take the project for a part of Termux.

## Decision

1. **On screen the app is Trmx Launcher.** Stored names keep an older spelling, `terl`: preference keys, the `terl+` prefix of a chord, `terl.conf`. They are names in files that users have, so they stay.
2. **The Termux edition keeps the package `com.termux`**, its signing key and its version codes, so it installs over what people have and works with Termux's add-ons. It never claims to be Termux.
3. **The Trmx edition is `io.trmx.tl`**, and installs beside Termux.
4. **Termux's GPLv3 licence and the credit to Termux stay** in the code and the README.

Package names and paths come from `TermuxConstants` and `context.getPackageName()`, never from a written-out name.
