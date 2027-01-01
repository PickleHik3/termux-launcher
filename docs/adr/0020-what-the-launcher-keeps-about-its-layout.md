---
status: accepted
date: 2026-11-01
---

# What the launcher keeps about its layout

The Dock's rows are not here: they are its own ([0051](0051-the-dock-is-layouts-of-buttons.md)).

## 1. What is kept

For each orientation: the keyboard's type and size, Home's widget grid, and where a floating keyboard and the dictation pill were left. Whether the keyboard
was up is kept for each page. Every Home page has the same grid. No page has sizes of its own, so a slide resizes nothing. A size is
layout and not look: picking a Look never changes one.

## 2. One icon size

One size in four steps, for Home's icons in both orientations. A cell too small for it shrinks its icon.

## 3. Home turned on its side

Every item keeps its cell, and only the cell's size changes. Widgets are laid out for the size they get, never zoomed, and app widgets are told both
orientations' sizes. Labels hide where a cell is too short.

## 4. Each orientation has its own grid, over one arrangement

- Landscape uses its own columns and rows where it holds them, else portrait's.
- There is one arrangement of widgets, portrait's. Where the two grids differ, landscape shows it re-flowed, and portrait's comes back exactly when the phone is
  turned back: what was moved there meanwhile is not kept, what was added or removed is. Where the grids are the same, an edit made turned is an ordinary edit.
- Each orientation's grid is held to what its own screen can carry.

## 5. How it is stored

One file, `layouts`, with a JSON document for each kind and one for the sizes. It is read whole into one immutable object and written a document at a time,
and no code builds a key name from strings. Documents and fields that older releases wrote are carried along and not read. An upgrade brings an older
store here as it opens (`PlaceLayoutUpgrade`).

## 6. From a shell

`launcherctl layout get <kind>` prints a document, and `launcherctl layout set <kind> FILE` checks one and applies it at once.
