---
status: accepted
date: 2026-11-17
---

# Each glass surface keeps one picture for its life

The pops in glass came from surfaces that changed their picture after a landing, never from timing.

## 1. One service

Every glass surface joins `GlassService` and is told what it gets. The service owns the kind, the layers, when a picture is taken again, the order of the commit and the release. A surface
decides nothing about timing. The commit is the frame table's last step and goes back to front ([0028](0028-one-frame-pipeline-a-view-property-has-one-writer.md)).

## 2. Three kinds

- **Wallpaper**: the stored frame ([0004](0004-every-glass-surface-samples-the-shared-frame.md)).
- **Live**: what the window draws beneath the surface, in its real order, and nothing above it. Each view's own recorded drawing is used again and blurred on the GPU (`LiveBackdrop`). It needs Android 13,
  the switches Glass refraction and Live blur, and a wallpaper the launcher draws. Battery saver, the Low memory preset and Reduce idle activity turn it off (`LiveBlurPolicy`).
- **Snapshot**: one such picture, for a menu that stands in a window of its own, and below Android 12 for every sheet. From Android 12 on, a sheet without Live shows the stored frame (`PanelBackdropPolicy`).

Before Android 12 a picture is drawn in software as a sheet opens, and freed when it closes.

## 3. One picture for life

A Live surface always draws the same layers: the ground, the pages and what is near. At rest nothing in them is displaced. So the first frame of a slide and the last are the picture at rest. The pages'
layer is frozen and moved, and taken again at most every 250 ms, once what it shows has changed and no finger is at work. All pages' pictures share one pool, sized by the phone's memory (`GlassPagePool`).

## 4. Kinds change only on a policy event

That is: one of the switches and savers above, short memory, or a slot coming free. Motion and landings never change one. At most 8 surfaces record at once: the Dock first, then Floats, then widgets. A sheet at rest
frees the slots of what it covers wholly.

## 5. A surface is drawn once, by its own view

There are no copies that must stay in step.

## 6. Glass that rests on the screen's bottom runs to its edge

It goes on under the gesture pill, and its rim runs along the top and the sides only.

## 7. A view that holds glass is laid out once for each rest

A slide moves, clips and fades it and never changes its size. What looks different at the two ends is two cards, each at its own size. The Dock crosses this way (`controlbar/ControlBarCrossfade`).

## 8. What both ends of a slide share blends on one curve

Opacity, tint and grain blend as numbers, and blur as a fade between two frames. Ink blends with the glass between pale and dark, so words never flip.

## 9. Ink is measured at rest

One correction is kept for each page and band. It is measured again only when the wallpaper, the colours, day or night, or the band's place changes. A slide blends two kept values and measures nothing.

## 10. Panes

The panes' glass is aimed where the panes stand by one owner (`PaneGlassAim`). How they hold live glass by distance is `GlassResidency`'s.
