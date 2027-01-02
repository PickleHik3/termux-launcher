---
status: accepted
date: 2026-12-16
---

# The pinned apps have one design

Several designs were offered, which most people never chose between, and each change to the Dock had to be built and checked for every one.

## Decision

1. **One design**: the icons on a plate of glass.
2. **Two switches** on the item's card, both on, kept for each Dock layout: **Reflection**, the mirrored icon under each app, and **Background**, the plate. In a layout's text they are `.reflection` and `.outline`, written only when off.
3. **Icon size** goes up to what the phone's Dock holds. A switch that is off leaves its room to the icons (`AppDeckLayout.largestIconDp`).
