---
status: accepted
date: 2026-12-08
---

# Three words, one action set

## Decision

1. **Three words, for users and in code**: a **Workspace** is a numbered place of windows, a **window** is a group of panes the size of the screen, a **pane** is one shell or Linux app. Linux's and Android's own windows keep their names.
2. **An action's id, its constant and its title use the same words**: `pane.width_increase`, `TOOL_PANE_WIDTH_INCREASE`, "Increase pane width".
3. **Old ids work through one table**, `tools/ToolAliases`, for shortcut files, Dock buttons, swipes and scripts alike. No list offers one. An id cut without a successor does nothing, as an unknown one does.
4. **Numbered actions go from 1 to 15.** The default shortcuts reach 10.
5. **`launcherctl` and the local API use the same words** ([0083](0083-launcherctl-speaks-of-workspaces-windows-and-panes.md)).
