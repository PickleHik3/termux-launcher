---
status: superseded by 0037
date: 2026-11-09
---

# The Workspace is Terminal, Display and Assistant pages

Terminal pages, Display pages and the Assistant page became one entity, the Workspace: they share
one layout, dress and look, so a swipe between any two of them changes no chrome, and a swipe
between any of them and Home is the Workspace's one crossing. The Display's own layout (0020 §4)
and the Assistant's own dress and look cells (0022 §2) were retired; their stored documents were
left in place, never read, so a downgrade finds them.

[ADR 0037](0037-every-shell-is-a-window.md) replaced pages with windows. The full text is in git
history.
