---
status: accepted
date: 2026-09-05
---

# The X11 server is Termux:X11, inside the app

With X11 the Display is a pane among the others, so its view has to belong to the launcher. Android lets no ordinary app embed another app's surface.

## Decision

1. **The server is Termux:X11's, kept in this repository** (`x11-server/`, what differs is in its `UPSTREAM.md`) and shipped in the APK. The prebuilt library comes from one pinned commit and a few small patches, so taking in a newer version stays cheap. There is no second app to install or to keep in step.
2. **It runs in a process of its own**, started by the launcher's `termux-x11` command, so its crash does not reach the home screen. The loader is built for each edition and build type, because it trusts one package and one signature. The server hands its Binder to a receiver that is not exported.
3. **It starts on demand**, when a Linux app or the Display is opened, and never with the launcher unless the user asks for that: a home app's process never ends.
4. **Programs draw with the GPU by themselves** and hand over finished buffers; the server draws in software. Its DRI3 takes only memory that can be mapped and Android's own buffers (AHardwareBuffer), and no other dma-buf. `X11GpuProbe` ranks the drivers for this phone, and `launcherctl x11 gpu --env` prints what a program needs. The launcher writes none of it into a shell.

## Rejected

- **Winlator's X server in Java**: it speaks only what Wine needs.
- **Termux:GUI**: it draws Android's views for programs written for it, and is no display server.
- **VNC and XSDL**: no way to the GPU, and slower.

Wayland apps are [0058](0058-linux-windows-at-rest-own-a-layer.md) and the records after it.
