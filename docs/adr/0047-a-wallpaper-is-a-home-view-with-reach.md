---
status: accepted
date: 2026-11-29
amends: 0002 (the stale "a quarter of a screen per place slide"); 0044 decision 3 and its slide depth
---

# A wallpaper is a home view with reach around it

Spec: [#464](https://github.com/PickleHik3/termux-launcher/issues/464) (Layered photo), which forced
the question; this decision covers every managed wallpaper.

Until now a photo was cut in a third-party cropper to a frame one and a half screens wide and one
screen tall. The frame said nothing about pages: the user could not tell which part would be on
Home page 1, the lock screen was handed the frame's centre while Home page 1 showed its left edge,
a video never moved, and a shader was told only how far along the row the user was. A Layered photo
then needed room above, below and beyond both ends for its layers, which the frame did not have.
On 2026-11-29 the developer asked for one model, shown to the user as a dotted overlay with the
home screen in the middle and the picture's extension drawn outward.

1. **Every managed wallpaper has a home view.** It is the screen-sized part Home page 1 shows at
   rest. The lock screen and the system's copy show the same part, so unlocking does not shift
   the picture. The home view is stored with the wallpaper as a rectangle inside its picture.
2. **Around the home view is reach, per side, and the pan is anchored on the home view.** Home
   page 1 is not always the wall's first page: the optional AI page sits to its left. So the pan
   is measured from Home page 1: it rests exactly on the home view whatever the row holds, the
   pages to its right spread the right reach evenly between them, and the pages to its left
   spread the left reach. Opening a window or switching the AI page on never moves what Home page
   1 shows. With nothing left of Home page 1 this gives the same numbers as the rule it replaces
   (the whole spare spread over the row from the first page). Reach above and below is kept in the
   model for the tiling desktop's drift between Workspaces, which is not built; no wallpaper pays
   memory for it until it is.
3. **Reach is what the picture offers under the user's framing, up to the standard.** The standard
   is half a screen to the right and, when a page sits left of Home page 1 at the time of framing,
   a quarter of a screen to the left. The user is no longer forced to zoom until the frame is
   full: a picture framed with less beside the home view pans less that way, and a side with none
   does not move (those pages show the home view). The picker opens on the framing that gives the
   full standard reach.

   **A wallpaper set before this decision is not touched.** It has no home view on record and
   keeps the old rule as it was, so no existing install's wallpaper shifts, on Home page 1 or on
   the lock screen. It takes the new rule the next time it is framed.
4. **Framing is one step, with one overlay, for every kind.** The launcher's own framing view
   replaces the third-party cropper: the picture moves and zooms under a dotted overlay whose
   centre cell is the home view and whose lines run out as far as the reach goes on each side;
   past the reach the picture is dimmed. Photo and Layered photo use it; Video uses it in place of
   its fixed centre fit and pans when its framing leaves reach; a photo under a Shader is framed
   the same way. A shader with no photo has nothing to frame.
5. **A shader is told the same thing a photo is.** Beside the row fraction it already gets, a
   shader gets the view's offset from the home view in screens, on both axes, and for a photo
   shader the home view's rectangle inside the photo. Existing shaders are unaffected.
6. **A Layered photo's layers take their room from the reach.** The layer policy states how much
   margin each side needs for the most its layers can move; a Layered photo's canvas is the home
   view, the sideways reach and that margin, so no layer's edge can enter the screen and a
   subject cut off by the photo's edge never shows its cut. A plain photo has no margin and costs
   what it did.
7. **Slide depth is measured from the home view.** The subject pans a fixed share further than
   its background across the whole row, in either direction, so the layers register exactly on
   Home page 1 and sit slightly parted on the others. This replaces "distance from rest on the page in front", which
   jumped when a swipe committed. The alternative that kept every page's rest picture equal to the
   photo (the subject leading and settling back) was not true parallax.
8. **Glass matches at rest by re-cutting the shared frame.** Glass still samples one stored,
   pre-blurred frame (ADR 0004). When a page settles on a wallpaper whose layers are parted there,
   and once a minute while the wallpaper clock is on, the frame is cut again from the composed
   picture, off the main thread. During a slide the frame is the previous page's; that is accepted.
   Giving every glass surface two frames to place was the alternative, and would have reopened the
   one-frame rule for every surface.
9. **A Layered photo keeps a patch, not a second picture.** The filled background differs from the
   photo only where the subject was, so the store holds the filled patch and the mask over the
   subject's bounds, and memory follows the subject's size.

Landscape keeps its rule: no parallax, the home view alone.

## Amendment, 2026-12-04: reach below for Terl's drift

Under Terl a photo keeps one eighth of a screen below its home view, the room the one wallpaper
drifts down through as the stack moves. Nothing is kept above: Home anchors at the home view, so
the drift never goes up. Existing photos are re-fitted once on load (about 12% zoom, the home
view's top kept and the bottom cropped); the blur cache budget grows by the same eighth, 72 to
81 MB, since the frame is that much taller. Layered photos and shader or video stills are not
re-fitted. This replaces "no wallpaper pays memory for it" above, and "older wallpapers are
untouched" for photos.

## Amendment, 2026-12-15: the re-fit follows where the Workspaces stand

The re-fit to the standard reach below applies only while the Workspaces are below Home, where the
wallpaper drifts down through that reach. With the Workspaces beside Home nothing drifts down, the
framing step gives the photo no reach below, and a stored framing is left as it was framed; before
this, the load-time re-fit zoomed such a photo by about 12% right after it was applied. That a
Layered photo and a shader's or video's still are never re-fitted is a rule of its own, not a side
effect of the Layered margin rule. One module, `HomeViewPolicy`, answers the reach below, the
margins and whether a framing is re-fitted, for the framing step, the re-fit, the Layered cut and
the scene's drift. Switching the Workspaces place does not rewrite a stored record: a photo framed
beside is re-fitted at the next read of the wallpaper's facts once the Workspaces are below.
