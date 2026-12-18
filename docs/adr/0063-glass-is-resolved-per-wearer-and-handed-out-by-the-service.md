---
status: accepted (§1's per-wearer answer built; §2's join built: every glass but a window's takes a place from the service by its view and seat, and what a window's recordings leave out is the window's service's; window glass keeps its pane's name, as its routes come before it)
date: 2026-12-18
amends: 0029 §1 (an entry names its wearer, not an element and a priority; the service hands out the picture with the grant) and §2 (Compositor is a granted kind with no picture)
---

# Glass is resolved per wearer and handed out by the Glass service

The 2026-12-18 architecture review
([report](https://amal-build.taild9c5dc.ts.net/reports/glass-architecture-2026-12-18/),
decisions Q1–Q33) found four kinds of glass bug that kept coming back:
- a surface wears a neighbour's look;
- ink is measured on a ground the surface does not show;
- a surface "reads in every Look" at zero blur;
- a surface changes picture on landing.

Each traced to a rule applied in several places:
- the tier and floor rule, through five resolve variants and 16 lift call sites;
- joining the service, through nine paths, two of which skip it;
- the "stored frame until the picture is ready" rule, in four places;
- ink, solved apart from the glass it stands on.

We decided:

1. **Glass is resolved per Wearer.** There are nine wearers:
   - tiled window
   - Float
   - Home widget
   - Dock
   - docked keyboard
   - floating keyboard
   - sheet or popup
   - drawer
   - edit mode

   A caller names its wearer and gets back everything it wears: Opacity, Blur, grain, tint, corners and the fills that follow from them. The tier, floors and own value are decided inside a resolver that is pure over the look store. It measures nothing. A tiled pane's measured lift belongs to ink, and the service applies it.
2. **One way into the Glass service.** A surface gives its view and its wearer and gets back a handle. The service owns the kind, the layers, the picture, re-dress, routing and release. The handle carries the picture: Stored, Live or Snapshot behind one interface. The stored frame is the underlay the service draws until a picture is ready, and also on refusal, on parity, and when a Snapshot fails.
3. **Compositor is a kind the service grants, with no picture.** It is a system layer under the keyboard. When it is refused, the keyboard's bed is left see-through over the Display, so the Linux app stays visible; it does not fall back to Wallpaper. (0029 §2 said that it does; the code never did.)
4. **One paint module draws the glass**, and one rim owner. A surface describes its slab and draws it.
5. **Ink is asked of the service** for a rect. It is answered from the ground that surface was granted and the glass its wearer wears.

**Order:** the resolver first, then the join with pictures, then paint and ink in parallel. Each step is reviewed and looked at on pong.

## Considered and rejected

- **Callers keep passing a surface and a Stand to one resolve.** Rejected because a wrong Stand is how a neighbour's look arrives.
- **Extending the user-facing Surface with Float and tiled-window values.** Rejected because Surface is what the editor shows as the holder of own values, and splitting it would leak into settings.
- **A picture seam beside the service.** Rejected because `GlassPicture` was built that way (09ee457d4a) and is used by nothing.
