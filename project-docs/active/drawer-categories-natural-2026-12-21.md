# Drawer categories: natural and user-made

21 December 2026 · Decided in a grilling session with the developer · Built 21 December 2026, reviews moved into a row 22 December 2026; suggestions from the on-device model stay off

The app drawer files every app into one of twelve fixed, store-style categories, sorted by a model
(on-device, online, or a prompt pasted into an AI chat). This note records what changes so the list
can fit the person's phone: an AI default, categories you make yourself, and a model pass that
proposes a better list from your installed apps.

## Why

A look at pong's 110 launchable apps against `~/.termux/app-categories.conf` (21 December):

- **Utilities is a dump.** It holds 25+ apps: settings, browsers, Shizuku and other root tools,
  wallpapers, icon packs, launchers, voice input, weather, recorder.
- **AI has no home.** The prompt describes Work & School (`productivity`) as including "AI
  assistants", so Claude, ChatGPT and Gemini sit beside Excel. Edge Gallery lands in Photo.
- **Clear misfiles.** Mobilism is in Travel, GitHub Store and Petzone are in Social, and Google
  Home is in Media.
- **The groups that make a phone personal can't exist.** On pong those are audio gear (FiiO,
  iBasso, EarFun, JamesDSP), Kuwait services (Sahel, PACI Mobile ID, Zain, Wataniya), self-hosted
  apps (Immich, Nextcloud, Hoarder), tinkering (Hail, Installer X, Obtainium, Morphe) and
  look-and-feel apps (Kustom, wallpapers, icon packs).

Rating of the defaults: about 6/10 for a general user and 4/10 on pong. They are a safe start, but
they are store shelves, not the way people think of their phone.

A grouping fitted to pong's own apps, for reference: AI · Chats & Calls · Social · Terminal & Dev ·
Tinkering · Look & Feel · Audio · Self-hosted · Kuwait services · Watch & Listen · Work · Games.
Pets has only two apps, so under decision 13 it would be folded into a neighbour unless made by
hand.

The code already expects this. `LauncherCategoryOverrideStore` stores slugs opaquely, and
`LauncherCategoryFile` keeps unknown sections "because free-form category titles are coming". What
holds it back is the fixed `AppDrawerCategory` enum and the prompt. The prompt's 78.8% accuracy was
benchmarked only on the fixed list and its tuned descriptions.

## Decisions

1. **Hybrid list.** The defaults keep shipping. "Suggest categories for my apps" asks the model to
   propose changes to the list from the installed apps. You can also add, rename and delete
   categories by hand.
2. **AI becomes a default.** "AI assistants" is removed from the Work & School description, and the
   on-device benchmark is run again before release.
3. **Preview, then apply.** Any change to the list first shows the moves it would make
   ("App: old → new"), with a tick box per app and one tap to apply them all. Apps you placed by hand
   never move, unless their category is deleted.
4. **Where suggestions are offered.** "Suggest categories" is a row in the "Sort apps into
   categories" sheet. The drawer also nudges once when a single category holds more than about a
   fifth of your apps.
5. **Making a category by hand.** "New category…" sits at the bottom of the app menu's Category
   picker: name it, and the app goes there. Rename and delete go on the long-press of a category
   header in the drawer.
6. **The model fills hand-made categories.** Making one offers "Fill with matching apps?", and the
   moves go through the preview.
7. **What a suggestion may change.** It may add, split, rename and merge categories, each change as
   its own tick box in the preview.
8. **Which model routes can suggest.** The online model and "Copy a prompt for an AI chat" can do
   it from day one. The on-device model joins only after a test on pong shows its suggestions are
   sensible, since proposing a list from about 110 apps at once is much harder than sorting one
   app. Until then the row says it needs an online model or an AI chat. (22 December: Gemma 4 E2B
   and E4B were tried on a server. Neither list was worth keeping: renames for their own sake, a
   second Media category, merges into Other. The developer keeps the on-device route off.)
9. **Deleting a category.** Its apps are sorted again by the model and the built-in rules, and the
   result is shown as a preview. They are never dropped into Other.
10. **New installs.** A new app is filed into any category, yours included, as soon as it is
    sorted, with no preview. This is today's behaviour.
11. **Language.** Suggested names are written in the phone's language. The defaults stay
    translated as they are today.
12. **AI on phones that already sorted.** Shipped defaults are pinned for existing installs, so
    there the AI category arrives as an offer in the row above the categories (decision 16), each
    app shown with where it is now. New installs get it from the start.
13. **Size limit.** A suggestion stops at about 16 categories in total, and folds groups of one or
    two apps into a neighbour. There is no limit on categories made by hand. (16 is the developer's
    decision of 27 December 2026, up from 14: with Devices & Home and Personalisation the defaults
    alone are 14, which left a suggestion nothing to add. Defaults still on offer count towards it.)
14. **Order.** An accepted suggestion goes where the model places it (for example, AI near Work). A
    category you make goes last, above Other. Dragging headers to reorder works as today.
15. **The category file.** A new `[section]` in `~/.termux/app-categories.conf` creates that
    category, so categories can be made over ssh as well as in the drawer.
16. **Where a review waits.** (22 December, the developer's choice over a notice and a dialog.) A row
    above the categories stays until it is answered. It says one thing at a time: a sort running,
    apps with a better place (decision 21), or a sort that did not finish with Try again. An offer that
    goes by itself in three seconds is missed. While the row says anything, no pill asks beside it.

17. **The built-in rules go first, and only sure answers skip the model.** (22 December.) Google Play
    declares Productivity for banks, VPNs and the dialer alike, and Social for browsers; the rules
    took both as certain, so on pong 27 apps were filed wrongly and never reached a model. Now, in
    order: the known-apps list, a declared category that says something (games, audio, maps…), what
    the app declares it can do (browser, VPN, keyboard, launcher, mail…), and a telling word in its
    name. A hint, or Productivity alone, is a guess: shown there, and still the model's to sort.

    Measured on popular Play apps the words were not written from, with Play's genre as the answer:
    sure answers went from 57% right to 90%. F-Droid apps: from 0% placed surely to 25%, 90% right.
    On pong 93 of 110 apps are sure, and 17 are left for a model (the list was written knowing pong,
    so other phones will leave more). Gemma 4 E4B, asked about pong's apps in one block, disagreed on
    27 of the 51 it answered that the rules are sure of; the rules read right in nearly all.

18. **The rules check the model.** (22 December.) A move to one of the shipped categories, for an app
    the rules are sure belongs in another, is doubtful: it comes first in the review, under "Check
    these", and unticked. The rules know nothing of a category you made or renamed, so a move into or out of
    one is never doubtful, right or wrong.

19. **Utilities is split.** Two more defaults: **Devices & Home** (`devices_home`: headphones and
    audio gear, watches, smart home, TV remotes, printers, car and camera companions) and
    **Personalisation** (`personalisation`: launchers, icon packs, wallpapers, widgets, themes,
    keyboards), after Utilities. Browsers, files, security, VPNs, weather, clocks, calculators,
    system, developer and root tools stay. The sorting prompt's Work & School gains learning and
    school, and Travel & Local government and local services.
20. **Until a phone takes a default, its apps stay where they were.** The known-apps list, the rules
    and a model answer that names Devices & Home or Personalisation file the app in Utilities
    (`AppDrawerCategoryList.place`, which also keeps AI apps in Work & School), and Utilities'
    description still names personalisation. A category you made under one of these names stays yours:
    nothing is filed in it for you, and that default is not offered. Its name counts in English, US
    spelling included, and in the phone's language. "AI" in an app's name says nothing until the AI
    category is there.
21. **One question for everything that waits.** (30 December, the developer's word, in place of "one
    offer for both, after AI".) Every newer default the phone lacks and a model's moves to review are one
    row and one card, each app once, under the category it would go to, with where it is now. An app in
    both goes where the offer puts it, unless the model chose a category you made. A new category is taken
    when one of its apps is ticked and turned down for good when none is; Don't move turns all of it
    down. Apps placed by hand, or filed in a category you made, are not offered a newer default; an
    unticked app of a category that was taken is held where it is. A section for one of them typed into
    `app-categories.conf` takes it, as with AI.

22. **What the split did to the model's accuracy** (27 December). On pong, the app's batched prompt
    over 114 installed apps, with an answer key written before either run (not the set behind the
    78.8%, which was not kept, so the figures don't compare with it). On the 97 apps outside the two
    new categories, old and new prompt tied: Gemma 4 E2B 71 right, E4B 79. On the other 17, the new
    prompt named the new category for 13 (E2B) and 12 (E4B); the old one said Utilities for 15 and 14.

## Assumed, confirmed with the design

- Suggestions, Recently added, Linux apps, Desktops and Other stay fixed: they can't be renamed or
  deleted, and the model is never offered them. Linux apps and Desktops can still be reached by
  drag, as today.
- A default you rename becomes your own text and is no longer translated. A default can be deleted
  like any other category.

## Left to the implementation

These are code decisions, not product ones:

- the prompt for proposing a list, and how each custom category gets the one-line description the
  sorting prompt needs;
- the benchmark set for custom categories, and the on-device test that unlocks decision 8;
- how custom categories are stored next to the enum's stable slugs, which stay as they are for
  stored overrides;
- removing entries for uninstalled apps from `app-categories.conf` (pong's file lists apps that are
  no longer installed).

## Code today

- `drawer/AppDrawerCategory`: the fixed enum (slug, label resource, synthetic flag).
- `drawer/AppDrawerCategoryClassifier`: the order of the rules (decision 17), after a user override
  and Linux identity. `AppDrawerCategoryNames` reads the words, `AppDrawerSystemRoleResolver` what
  apps declare, and `res/raw/app_drawer_category_overrides.csv` is the known-apps list: one line
  per package, sorted, each checked against a public app list before it goes in.
- `data/LauncherCategorySortPrompt`: the benchmarked prompt and the category descriptions.
- `data/LauncherCategoryRemoteSort`, `LauncherCategorySortService`, `LauncherCategoryPasteImporter`:
  the three ways a sort runs.
- `data/LauncherCategoryOverrideStore` (placements made by drag) and `data/LauncherCategoryFile`
  (the hand-editable file).
