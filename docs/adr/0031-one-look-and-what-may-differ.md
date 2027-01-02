---
status: accepted
date: 2026-11-19
---

# There is one look; few things may differ from it

A look for each side of the launcher meant that the Dock and the keyboard had to change their glass in step with every slide. It cost a thousand lines and most of the faults in a slide. What people wanted with it was a
darker terminal, which is a thing of the terminal's own.

## 1. Two places for a value

A look value is on **Global** or on one **surface**. Nothing is kept for a page. A value that is there is the surface's own; where none is, Global's holds, and resetting deletes the key. Setting Global clears nobody's own
value. Picking a Look puts every surface on it, and asks first if one has its own.

## 2. Who may have its own

- The Dock, the keyboard and the windows: **Opacity** and **Blur**, and nothing else.
- A widget of the launcher's with glass: **Opacity** alone. A blur of its own would need a stored frame of its own.
- The sheets (the drawer, the palette, menus, Overview, edit mode) have none. They wear the Dock's values where it has its own, else Global's.

Blur moves in eight steps, because each one is a stored frame ([0004](0004-every-glass-surface-samples-the-shared-frame.md)). Grain goes with Blur unless it is set.

## 3. Glass stands in tiers

One resolver answers for each wearer ([0063](0063-glass-is-resolved-per-wearer-and-handed-out-by-the-service.md)):

- **The content** (panes, Linux windows, widgets, the Assistant's page) wears the Look as it is.
- **The chrome beside it** (the top bar, the Dock, a docked keyboard) wears the Look or its own values. In the Floating style it is a hole in the Wallpaper tint, as the windows are.
- **Raised glass** (Floats, a floating keyboard, sheets, menus) always has at least a light blur, unless it has its own or is opaque.
- **A fill on glass** is at least 85% solid and is no glass itself.

**Thicker glass behind text** raises the least Opacity of glass with words on it, in the Looks that take it: Clear and Prism do not. It changes no blur but the app drawer's, which it raises too. Edit mode's own glass always wears both floors, in every Look.

## 4. The ground belongs to the place

The **Wallpaper tint** of the Workspaces darkens what is round their windows, and Home has one of its own. Each travels with its place, and never lies under the other.

## 5. Glass shows the ground beneath it

So a dark Workspace darkens the glass over it without the glass having a second look.
