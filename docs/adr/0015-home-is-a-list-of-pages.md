---
status: accepted
date: 2026-10-27
---

# Home is a list of pages

## Decision

1. **Home's wall is one ordered list of pages**: the Home pages, and the Assistant's page before the first while it is on
   ([0043](0043-the-assistant-is-a-page-beside-home.md)). Terminals, Linux apps and the Display are panes of the Workspaces, never pages here
   ([0037](0037-every-shell-and-app-is-a-pane.md)).
2. **The list and the page in front are the only answer** to which pages exist and which is next (`WallPages`). What happens to be laid out is nobody
   else's to read: a swipe and a key once disagreed about the neighbour because they read that.
3. **One cell for each page**, laid out once and moved by translation. Pages are added and put in order in Overview.
4. **A jump to a page far off slides one page's width**, and the pages in between are never shown.
5. **Something carried goes along**: an icon, a folder, a widget or a Float is held while the pages turn, by resting at the side or with a second
   finger. While a carry lasts, a tap on more items adds them to it, and the drop lays them out in that order.
6. **Start in** says which place is home: Home, or Workspace 1. With Workspace 1 a cold start and the Home button always land there; with Home a cold start
   opens where the desktop was left (`tiling/HomePlacePolicy`, [0051](0051-the-dock-is-layouts-of-buttons.md)).
