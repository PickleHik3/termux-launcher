---
status: accepted
date: 2026-11-17
amends: 0021 §1 (a fourth kind, Compositor; kinds change only on a policy event) and §2b (rest and layers switch removed; "See through: One layer" removed), 0014 (legibility correction measured at rest, kept per page)
accepts: 0018 §1 for glass (no twins; the foot is the slab's own bottom). 0018 itself stays proposed.
amended-by: 0063 (an entry names its wearer; the handle carries the picture; Compositor has no fallback picture)
---

# Each glass surface keeps one picture for its life

Builds on [ADR 0028](0028-one-frame-pipeline-a-view-property-has-one-writer.md), whose frame order the glass commit is the last step of.

Glass had eight mechanisms and no registry: the stored frame aimed per draw (status bar, window bar,
sheet bars), the pane frame aim, Live pictures (dock, floats, widgets), panel pictures (drawer,
menus, palette, sheet), refraction effects, the Display keyboard's frost, the decor strip under the
gesture pill, and the tint sampler. ADR 0021 §2b let a Live surface switch between one recording at
rest and backdrop layers while moving. A prototype on pong showed a shared glass clock changed
nothing: the pops came from surfaces changing picture after a landing (the dock slab swapping from
the frozen picture to the live one; a float rebuilding its page layer). Timing was never the cause.

## 1. One service, one registry

Every glass surface registers one entry:

| Part | Meaning |
|---|---|
| element | which look cells it reads, through the one element-glass path |
| view | the view it draws in; its place is read each frame |
| wants | Wallpaper, Snapshot, Live or Compositor |
| priority | budget order: dock, then floats, then widgets |

The service owns the granted kind, the layers, refresh, commit order and release. A surface decides
nothing about timing. The commit is step 4 of the one pre-draw hook, walking the registry back to
front in the window's layer order. The "one clock" is the frame snapshot's wall phase and offset; no
surface asks the wall whether it moves. Refraction effects stay the effect builder, not a source.

## 2. Four kinds

Wallpaper (the stored pre-blurred frame), Snapshot, Live, and **Compositor**: the keyboard's frost
over the X11 screen on the Display page, which the recorder cannot draw. The service grants
Compositor or, when it is refused, leaves the keyboard's bed see-through over the Display (the app
stays visible; ADR 0063 §3 corrects the earlier "falls back to Wallpaper"); its show, release and
failure follow the same policy events and guards as the others.

## 3. One picture per surface for its life

A Live surface always draws its backdrop layers (ground, pages, local); at rest they are the same
layers with nothing displaced. A landing has nothing to swap, and a float never rebuilds its layer
mid-swipe. Each layer keeps its own refresh trigger. Soft edges of translucent content may differ
from one blurred composite at rest.

**The pages layer is frozen at rest.** It is held, moved by the pages' travel, and never swapped for
live pages when the wall starts or stops. Only a surface's first capture (start-up) draws pages live
until it lands. It is retaken when content behind it changes:

- The wall reports a content generation: any invalidation under its pages (not while it moves).
- A surface retakes at most once per 250 ms (`PageLayerRefresh.REFRESH_INTERVAL_MS`); a change
  inside the interval is taken as soon as it ends. Nothing changed means nothing captured.
- The new picture replaces the old when its capture lands; the old is drawn until then. A surface
  holds one picture and has one in flight, both counted against the pool.
- A layer left off where it was taken (pages moved by a shift) is retaken once the wall rests.

**Whole-page slots.** Each page is held whole and untransformed in its own slot (its bounds plus the
blur's reach, at a quarter scale), and the wall's decor in one more. A page's place is its pose's
matrix drawn over the slot, so Carousel, Depth, Stack and sink transitions redraw a few bitmaps and
never capture again; a slide is the layer's translation alone, a fade only changes slot alphas.

**One pool.** The pages layers of every surface share `GlassPagePool`, sized by the phone's RAM and
read once per process (`ActivityManager.getMemoryInfo`, `isLowRamDevice`). Pages are always frozen
in a crossing; the tier sets only how sharply:

| RAM | Pages captured at | Pool |
|---|---|---|
| more than 4 GiB and not a low-RAM device | a quarter | 6 MiB = 6,291,456 B |
| 4 GiB or less, or a low-RAM device | an eighth | 2 MiB = 2,097,152 B |

The live blur node keeps its own quarter scale; under a glass that does not blur it is a half, where
that still fits the picture's share (`LivePicture.scaleFor`, 2026-12-24). Worst case is eight blur layers plus the pool,
8 x 1,152,000 + 6,291,456 = 15,507,456 B (`LiveBackdropBudgetTest`).

- **Priority.** While the wall moves, surfaces overlapping it are served first (`GlassPagePool.order`).
  A capture counts against the pool from its start; the held picture of the same surface stays
  beside it while both fit, else it goes first. A surface with no room keeps its last picture
  without recording again; one holding none draws live.
- **Trim.** At `TRIM_MEMORY_RUNNING_LOW` and above every surface lets go of its pages pictures and
  the pool is empty; the next crossing takes one capture per surface at its start.
- **The effect runs live.** Slots are captured without blur, colours or frost; those are the page
  node's render effect, set where the atlas is drawn, so radius, tint or frost changes reach the
  frozen layer at once. The refraction shader is drawn at draw time, never recorded.
- **Live blur off** holds no pages layer (surfaces draw their stored frame); the setting stays the
  low-memory path.

A surface with more than three pages near it, or whose pages do not fit the pool, keeps pages live.

## 4. Kinds change only on a policy event

A surface asks for a kind. The service grants it from the Live blur policy and the slot budget at
registration, and re-grants only when a policy input changes: the Live blur switch, battery saver,
a memory trim or a slot freeing. The change applies at once, even mid-swipe, and is counted by the
guards. Motion and landings never change a kind.

One exception: a sheet at rest covers the surfaces it hides wholly (on a lower layer, inside the
sheet's rect or not shown), and a covered surface is granted Wallpaper until the sheet leaves rest.
That frees Live slots, so an open drawer and its search capsule always get Live (`GlassCover`,
`GlassRegistry.setCovered`).

## 5. No twins

One entry per element, drawn by the element's own view; the registry refuses a second. The status
bar's and window bar's wallpaper twins move into the bars with the top of the window
([ADR 0030](0030-pages-sides-and-the-bottom-stack.md) section 6).

## 6. The bottom edge

Every glass surface whose resting edge is the screen's bottom draws its glass to the physical edge,
under the gesture pill: the Docked stack slab (keyboard up or down), the long-press menus on Home
and the terminal, the More menu, the app drawer and the command palette. Its rim runs along the top
and sides only; in Docked with the keyboard up the keyboard's borders are that rim. The foot is the
slab's own bottom and the decor nav strip is deleted. Floating keeps its own geometry: its card
floats, and only Peek under Floating reaches the edge.

## 7. See through is removed

"See through: One layer" and its row in Battery & performance go. What sits above a surface never
changes its picture, apart from a sheet at rest covering it wholly (section 4). The 8-slot budget and
layers-always bound the cost.

## 8. How shared surfaces blend

A surface both ends of a crossing share (status bar, dock slab, keyboard, the strip under the pill)
moves from the leaving look to the arriving look on one curve of the crossing's progress. A surface
only one end has (pane slabs, widgets, floats, a page's wallpaper dim) keeps its look and travels
with its page; it never blends.

- Opacity, tint, grain, veil and the solid fill blend as numbers. Frost is a crossfade of the two
  blurred frames, not a radius. Rim style and Fancier Glass crossfade.
- Ink blends with the glass between pale and dark on the same curve, so legends never flip. Contrast
  is lowest around the middle of a light-to-dark crossing; that is accepted.
- The status bar stops switching its look at the seam.

## 9. Legibility corrections

One correction per page and band (dock, keyboard, strip, panes), measured at the page's rest
position, and again only when the wallpaper, the palette, light or dark, or the band's rest
rectangle changes; over a live scene it is taken from the scene's frame at rest, never chased per
frame. A crossing blends two stored values and measures nothing; a page never yet visited is measured
once before its first crossing. The tint sampler becomes this store. The status bar and window bar
get no correction.

## 10. Join order

Done: the registry with Live at its core; pane slabs read the frame snapshot; panels register (the
drawer, palette and sheet draw layered Live glass; menus, in their own window, keep a registered
Snapshot; `LayeredGlassSourceRulesTest` keeps the one-picture branch out); the stored-frame bars
register and their twins go; the slab extends under the pill and the decor strip is deleted.

## Consequences

- A float's glass and the dock's draw the same layers at rest and moving, so a swipe's first frame
  and the landed frame are the same picture.
- Users lose the "One layer" setting; the default (All layers) stays.
- Memory is bounded: at most 8 live surfaces by priority, each a blur layer and, beneath the wall, a
  pages layer (`LiveBackdrop.BUDGET_BYTES`).
- Glass that must be on screen the frame it is asked for (the keyboard) draws what the service
  already holds; if the stored frame is not resident, it shows its frost or tint for a frame or two.
