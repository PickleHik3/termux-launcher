---
status: superseded by 0009 and 0015
date: 2026-10-17
---

# One wall, two halves: Home drops the pane model, the Workspace keeps it

The launcher had been three places on a pane wall (Home, Terminal, Display), each a bordered pane
paged by a border drag. This ADR split the wall into two halves: Home as a conventional launcher
with pages and no panes, and the Workspace holding terminal and display windows in one row; usage
mode and the Display place retired.

[ADR 0009](0009-one-chrome-across-the-wall.md) put one chrome back across both halves, and
[ADR 0015](0015-the-wall-is-a-list-of-pages.md) replaced the two halves with one list of pages.
Code comments that cite 0008 mean the Home/Workspace split it introduced. The full text is in git
history.
