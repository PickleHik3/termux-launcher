---
status: accepted
date: 2026-11-26
---

# Every shell shares one runtime folder

`XDG_RUNTIME_DIR` names the folder where programs leave the sockets that others find them by. A desktop started with a value of its own made Herdr look in another folder than the user's other shells, and start a second, empty
core. And sway, labwc, weston, niri and Hyprland each stop at start when it is unset.

## Decision

1. **Every shell gets the same value**: the prefix's tmp folder (`$TMPDIR`), which Termux's own guides use and which holds the Wayland socket.
   A Linux container is the exception: its shells and its desktop share a private folder of the container's own (`RuntimeFolderProfile`).
2. **It is a default**, filled in only where the variable is empty. A user's own value stays.
3. **It reaches every shell the same way**, those the launcher did not start too: ssh logins and boot scripts. fish gets it through its own start-up folder.
4. **It follows no setting**, and is in place before the first shell opens.

## Consequences

- A desktop's documented command works as written, and its apps find its socket.
- A change that gives some of the prefix's shells another value brings the two cores back.
