# CRT shader references: crt-lottes, cool-retro-term, CRT-Royale, CRT-Guest-Advanced

Research note. Researched 2026-12-22.

Question: what can the launcher's CRT effect take from these four, technically and by licence?

Method: the three repositories were cloned shallow and read as files; nothing was built or run.
Line anchors point at these commits:

- [`libretro/slang-shaders@3f4b8a35`](https://github.com/libretro/slang-shaders/tree/3f4b8a3570d77de3f954effe053f62e855350885) (2026-12-13), the Vulkan-era shader set, read for lottes, royale and guest.
- [`libretro/glsl-shaders@69d34290`](https://github.com/libretro/glsl-shaders/tree/69d34290a8bb300764b7fcf4171c820874c6e09a) (2026-12-13). It has lottes (same headers) and royale; it has only the older guest shaders, not Guest-Advanced.
- [`Swordfish90/cool-retro-term@1394ce82`](https://github.com/Swordfish90/cool-retro-term/tree/1394ce82fa53d2a87d5adc4d99f9eeba598ea53d) (2026-05-31).

The two libretro repositories are libretro's own distributions. Whether TroggleMonkey's or
guest(r)'s upstream copies differ from them was not checked **[unverified]**. Android facts come
from developer.android.com, fetched today. Our side is `v2-redesign` at `19899b2b02`. My own
readings are marked **[inference]**, unchecked claims **[unverified]**.

Short paths below: `lottes` = `crt/shaders/crt-lottes.slang`, `lottes-fast` =
`crt/shaders/crt-lottes-fast.slang`, `royale/` = `crt/shaders/crt-royale/`, `guest/` =
`crt/shaders/guest/` (all in slang-shaders); `ours` =
`app/src/main/java/com/termux/app/terminal/PaneRetroEffect.java`.

## 1. Summary

1. **All four assume a source much coarser than the screen.** The libretro three draw one scanline
   per source row and resample horizontally; lottes-fast says so outright: "Make sure input to this
   filter is already low-resolution", not "rendering to hi-res with nearest sampling"
   ([lottes-fast#L45-L47](https://github.com/libretro/slang-shaders/blob/3f4b8a3570d77de3f954effe053f62e855350885/crt/shaders/crt-lottes-fast.slang#L45-L47)).
   cool-retro-term switches its raster off unless there are at least 2 to 4 screen pixels per
   terminal pixel ([ShaderTerminal.qml#L103-L105](https://github.com/Swordfish90/cool-retro-term/blob/1394ce82fa53d2a87d5adc4d99f9eeba598ea53d/app/qml/ShaderTerminal.qml#L103-L105)).
   Our input is sharp text at native resolution, so their beam and resampling code does not transfer.
   What transfers is how they keep brightness, shape the mask and add wide glow.
2. **Best value: recover the brightness the scanlines and mask take**, with no extra samples.
3. **Linearising colour would do nothing for scanlines and mask** beyond renaming their constants
   (§3). It only matters for the additive parts, chiefly any wide halation.
4. **Licences: all four can be used in our GPL-3.0-only app**, with per-file exceptions (§2).

## 2. Licences

Ours: "released under GPLv3-only" (`README.md:176-177`; `LICENSE`). Neither libretro repository
has a root licence file, so each file stands on its own header or directory.

| Source | What the files say | Use in our app |
|---|---|---|
| crt-lottes (`lottes`, the multipass variants) | "PUBLIC DOMAIN CRT STYLED SCAN-LINE SHADER by Timothy Lottes" and "Please take and use, change, or whatever." ([#L53-L64](https://github.com/libretro/slang-shaders/blob/3f4b8a3570d77de3f954effe053f62e855350885/crt/shaders/crt-lottes.slang#L53-L64)) | Code and ideas |
| crt-lottes-fast | "LICENSE = UNLICENSE (aka PUBLIC DOMAIN)", full text follows ([#L63-L93](https://github.com/libretro/slang-shaders/blob/3f4b8a3570d77de3f954effe053f62e855350885/crt/shaders/crt-lottes-fast.slang#L63-L93)) | Code and ideas |
| `crt/shaders/fakelottes.slang` | **No licence statement.** Its header says only that effects were "lifted from crt-lottes by hunterk" | Ideas only; take code from lottes |
| cool-retro-term | QML files: "either version 3 of the License, or (at your option) any later version" ([ShaderTerminal.qml#L7-L10](https://github.com/Swordfish90/cool-retro-term/blob/1394ce82fa53d2a87d5adc4d99f9eeba598ea53d/app/qml/ShaderTerminal.qml#L7-L10)). **The `.frag`/`.vert` files have no header.** [`packaging/debian/copyright`](https://github.com/Swordfish90/cool-retro-term/blob/1394ce82fa53d2a87d5adc4d99f9eeba598ea53d/packaging/debian/copyright) says `Files: *`, `License: GPL-3`; the root also holds `gpl-2.0.txt` and `gpl-3.0.txt` | Code, under GPL-3. Fonts and images (the noise texture) not checked **[unverified]** |
| CRT-Royale, `.h` files and most pass `.slang` files | "version 2 of the License, or any later version" ([brightpass#L8-L10](https://github.com/libretro/slang-shaders/blob/3f4b8a3570d77de3f954effe053f62e855350885/crt/shaders/crt-royale/src/crt-royale-brightpass.slang#L8-L10)), Copyright 2014 TroggleMonkey | Code, under GPL-3 |
| Royale's blur and maths helpers: `include/blur-functions.h`, `include/special-functions.h`, `include/gamma-management.h`, `blurs/shaders/royale/blur9fast-vertical.slang` | **MIT**, not the directory's GPL | Code; keep the MIT notice |
| Royale wrapper passes without a header (several `*-fake-bloom*`, `*-intel`, the main `bloom-approx`, `scanlines-horizontal-apply-mask` and `geometry-aa-last-pass` `.slang`), `user-settings.h`, `user-cgp-constants.h`, the mask PNGs | **No header.** `royale/LICENSE.TXT` is the GPL version 2 text; alone it does not say "or later" | Prefer the headed `.h` files. Do not copy the PNGs on this reading |
| CRT-Guest-Advanced (`guest/advanced`, `fast`, `hd`) | "either version 2 of the License, or (at your option) any later version", Copyright guest(r), some with Dr. Venom ([fast pass2#L11-L14](https://github.com/libretro/slang-shaders/blob/3f4b8a3570d77de3f954effe053f62e855350885/crt/shaders/guest/fast/crt-guest-advanced-pass2.slang#L11-L14)) | Code, under GPL-3. `stock.slang` and the LUT PNGs carry nothing **[unverified]** |

Copying GPL code means keeping the copyright lines, marking our changes and adding an entry to
`THIRD_PARTY_NOTICES.md`. Writing our own maths from the idea needs none of that. None of the items
in §6 needs copied code.

## 3. Our shader, checked

`ours` draws `CRT_AGSL` with **12 `content.eval` calls per pixel** (`ours:219,265,270-276,282-286`):
the plain pixel, the picture, red and blue, four glow taps, four 1 px neighbours.

| Reading to check | Verdict |
|---|---|
| Blends in display-encoded colour, no linearisation | **Correct.** No `pow`, no `toLinearSrgb`. AGSL works in the destination colour space unless told otherwise ([RuntimeShader](https://developer.android.com/reference/android/graphics/RuntimeShader)) |
| Scanlines and mask only darken, no compensation | **Correct for those two** (both peak at 1.0, `ours:315-329`), with one qualification: the bloom is added before them and not clamped (`ours:303`), so values above 1 in solid bright areas absorb some of the darkening before the final clamp **[inference]**. The tint's ×1.3 (`ours:311`) and the 4 % centre haze (`ours:355`) add light too. Thin strokes on dark get little of this |
| No wide halation | **Correct.** Content-driven light reaches 2 dp sideways and 1 dp up and down (`ours:137-138`). The haze is positional, not from the picture |

Two further points:

- Every colour output is clamped to the pixel's own alpha. Where a pane's picture is transparent,
  the bloom adds nothing, so its reach over translucent glass is shorter than the tap distance
  **[inference]**. Any halation would have to add alpha as well as colour.
- The sharpen mixes a centre whose red and blue are split (`col`, `ours:270-271`) with unsplit
  neighbours (`ours:282-286`), so it acts on the fringe too **[inference]**.

Darkening at present, my arithmetic with a plain 2.2 gamma: mean over a period is scanline
`(floor + 1) / 2` times mask `0.933`. Dim content keeps about 0.79 of its encoded value (about 0.60
of its light), bright content about 0.90 (0.79 of its light).

**Why linearising is not on the list for scanlines and mask:** for a pure power curve,
`(k · x^2.2)^(1/2.2) = k^(1/2.2) · x`. Multiplying in linear light is multiplying by another
constant in encoded light (sRGB differs only near black). `SCAN_FLOOR_DARK` 0.70 encoded is about
0.46 in light; we can tune that number directly. Linear light changes the picture where things are
**added or averaged**: bloom, halation, sheen, chroma and composite means, sharpen.
`toLinearSrgb`/`fromLinearSrgb` exist for that ([AGSL vs GLSL](https://developer.android.com/develop/ui/views/graphics/agsl/agsl-vs-glsl)).

## 4. The four sources

Sample counts are texture fetches per output pixel of that pass, counted from the source at
default parameters. A pass may run at a lower resolution, so counts do not add up to a cost.

### 4.1 crt-lottes

| Variant | Passes | Samples | How counted |
|---|---|---|---|
| `crt-lottes` | 1 | 42 | `Tri` = 3+5+3 taps, `Bloom` = 5+7+7+7+5, one `Fetch` each ([#L233-L263](https://github.com/libretro/slang-shaders/blob/3f4b8a3570d77de3f954effe053f62e855350885/crt/shaders/crt-lottes.slang#L233-L263)). Without `DO_BLOOM`: 11 |
| `crt-lottes-multipass` | 3 | 1, 31, 12 | stock, bloom pass, scan pass (`Tri` + 1 bloom fetch) |
| `crt-lottes-multipass-glow` | 7 | not counted | adds separate linearise, blur and threshold passes |
| `crt-lottes-fast` | 1 | 8 | `colA0..3`, `colB0..3` (`#L526-L546`); 2 with `CRTS_2_TAP` |
| `fakelottes` | 1 | 1 | one `texture` of `Source`, everything else procedural |

Input: low-resolution game frames.

- **Gamma:** sRGB to linear per fetch, back at the end (`lottes#L99`, `#L117`).
- **Beam:** vertical Gaussian over three source lines, `exp2(scale*pow(abs(pos), shape))`
  (`#L153`), `hardScan` -8; horizontal Gaussian resample, `hardPix` -3.
- **Mask:** four types, default 3 (stretched VGA, slanted by `pos.x += pos.y*3.0`), dark channels
  0.5, lit channel **1.5** (`#L24-L25`). The above-1 lit channel is its compensation, with
  `brightBoost`.
- **Bloom:** 5×7 kernel added at 0.15 (`#L343`).
- **Curvature:** separate x and y, `pos *= 1 + (other axis)² * warp`, 0.031 and 0.041 (`#L273`).
- **lottes-fast** is the more useful one: a tone curve that lifts mid grey by the inverse of the
  computed darkening. `midOut = 0.18/((1.5-thin)*(0.5*mask+0.5))` (`#L320`), applied to the
  largest channel so hue is kept, `peak = peak/(peak*tone.y + tone.z)` (`#L602`). Its comment warns
  it compresses highlights and "won't get back peak brightness" (`#L34-L38`). Its
  `GRILLE_LITE` mask darkens one channel per third instead of two, which is brighter.

Ours already: comparable curvature, cheaper glow. Missing: compensation. Harmful to text: the
horizontal Gaussian (it blurs every stem), one scanline per source row (impossible when source rows
are screen rows), mask at 0.5/1.5.

### 4.2 cool-retro-term

Passes: a Qt `FastBlur` bloom source at half resolution, radius 40 at the default quality
([TerminalContainer.qml#L58-L68](https://github.com/Swordfish90/cool-retro-term/blob/1394ce82fa53d2a87d5adc4d99f9eeba598ea53d/app/qml/TerminalContainer.qml#L58-L68)),
a burn-in feedback pass, a static pass, a dynamic pass and a bezel pass. Samples: static 4 (source,
two RGB shift, bloom), dynamic 4 (noise, screen, burn-in, frame), burn-in 2, bezel 0; the blur's
own taps are inside Qt and not counted. Input: a rendered terminal, at a "virtual resolution"
coarser than the display.

- **Gamma:** none. All in encoded colour.
- **Scanlines:** a triangle profile per virtual pixel row, blended between a dimmed and a boosted
  copy of the texel: `pixelHigh = (1.3 - 0.2*texel)*texel`, `pixelLow = (0.7 + 0.1*texel)*texel`
  ([terminal_dynamic.frag#L74-L85](https://github.com/Swordfish90/cool-retro-term/blob/1394ce82fa53d2a87d5adc4d99f9eeba598ea53d/app/shaders/terminal_dynamic.frag#L74-L85)).
  The 0.3 boost is the compensation, and it weakens as the texel gets brighter.
- **Mask:** "subpixel" mode is a smooth sine per channel, `(3 + sin(angle.x + offsets)) / 4`
  (same file, `#L98-L104`). No hard edges, so no uneven stripe widths.
- **Bloom:** `finalColor += clamp(blur * bloom * alpha, 0, 0.5)`, then divided by `1 + bloom`; the
  dynamic pass multiplies by the same factor afterwards
  ([terminal_static.frag#L80-L85](https://github.com/Swordfish90/cool-retro-term/blob/1394ce82fa53d2a87d5adc4d99f9eeba598ea53d/app/shaders/terminal_static.frag#L80-L85)).
  Setting default 0.55, scaled by 2.5.
- **Curvature:** radial, `dist = dot(cc,cc)*k; p + cc*(1+dist)*dist` (`#L44-L49`).
- **Also:** static grain `±0.0125` in the static pass (`#L94-L95`), bezel reflection of the blurred
  picture, burn-in (`max(old - decay, new)`,
  [burn_in.frag#L31](https://github.com/Swordfish90/cool-retro-term/blob/1394ce82fa53d2a87d5adc4d99f9eeba598ea53d/app/shaders/burn_in.frag#L31)),
  rolling line, static noise, jitter, horizontal sync tear, flicker.

Ours already: tint with kept colour (their `chromaColor`), bezel, recess, vignette, event tears.
Missing: wide bloom, smooth mask, burn-in, bezel reflection. Harmful or ruled out: jitter and sync
(move glyphs), rolling line and animated noise (decision 3, "nothing rolls"), burn-in (below).

### 4.3 CRT-Royale

| Preset | Passes |
|---|---|
| `crt-royale` | 12 |
| `crt-royale-fake-bloom` (and `-intel`) | 9 |
| `crt-royale-fast` | 8; its mask pass reads no halation texture |

Samples in the full preset, in pass order: linearise 1 (3 if interlaced); vertical scanlines 3;
bloom-approx 48 (16-tap Gaussian resize × 3 misconverged channels; 3 if bilinear); two blurs 5
each; two mask-resize passes (loop-based, not counted); scanline plus mask 8 (2 taps × 3 channels,
mask, halation); brightpass 2; bloom vertical up to 9; bloom horizontal plus reconstitute up to 12;
geometry 1 at the default flat mode. Input: low-resolution video, up to interlaced 1080.

- **Gamma:** decodes a simulated CRT at 2.5, encodes for the display at 2.2
  ([user-settings.h#L127-L128](https://github.com/libretro/slang-shaders/blob/3f4b8a3570d77de3f954effe053f62e855350885/crt/shaders/crt-royale/user-settings.h#L127-L128)); linear (sRGB framebuffers) between.
- **Beam:** generalised Gaussian, width per channel
  `sigma = min + (max - min) * color^(1/3)`, 0.02 to 0.3 (`royale/src/scanline-functions.h#L85-L86`,
  `user-settings.h#L190-L198`); three scanlines; misconvergence offsets on.
- **Mask:** textured grille, slot (default) or shadow, 3 px triads (`user-settings.h#L265,L287`).
- **Compensation:** auto-dim 0.5 plus `mask_amplify = 1/average mask brightness` (slot 46/255, about
  5.5×) ([bind-shader-params.h#L305-L313](https://github.com/libretro/slang-shaders/blob/3f4b8a3570d77de3f954effe053f62e855350885/crt/shaders/crt-royale/src/bind-shader-params.h#L305-L313), `user-cgp-constants.h#L43`).
  Since that would clip, a brightpass picks what to blur instead of clipping, and adds it back
  (`bloom-horizontal-reconstitute.slang#L150-L154`).
- **Halation:** light under the glass lights the wrong phosphors: a blurred copy, averaged to grey,
  mixed in **before** the mask, weight **0** by default
  (`scanlines-horizontal-apply-mask.h#L219-L226`). **Diffusion:** the coloured blur mixed in after,
  weight 0.075 (`reconstitute#L159-L162`).
- **Curvature:** ray-traced sphere or cylinder with antialiased resampling, off by default.

Ours already: cheap curvature with edge handling. Missing: compensation, halation, diffusion.
Harmful to text: misconvergence (splits channels by 0.1 to 0.6 texel), a textured 3 px slot mask at
full strength, the diffusion mix, which is a `lerp` and so lowers local contrast.

### 4.4 CRT-Guest-Advanced

| Preset | Passes |
|---|---|
| `crt-guest-advanced` (also `-ntsc`, `-pal`) | 12 |
| `crt-guest-advanced-hd` | 12 |
| `crt-guest-advanced-fast` | 9 |
| `crt-guest-advanced-fastest` | 5 |

Fast preset samples per pass: 1, 1, 1 (pre-shaders, LUT off), 2 (linearise), 7 (horizontal filter:
6 + 1 flag), 7 and 7 (bloom/halation blur, radius 3 at source-derived sizes), 6 (scanlines), 14
(composite; more with deconvergence or edge mask). The advanced, HD and fastest presets were not
counted by execution. Input: low-resolution game frames; the HD preset is for higher-resolution
content and was not read in detail.

- **Gamma:** input 2.4, float framebuffers, output 2.4
  (`guest/fast/linearize.slang#L52-L56,L198`).
- **Beam:** two source lines, `exp2(-shape * (x*width)² * sat)`, where width moves from `beam_min`
  1.30 (dark) to `beam_max` 1.00 (bright), and `sat` thins the channels a colour is weak in
  ([pass2#L214-L221](https://github.com/libretro/slang-shaders/blob/3f4b8a3570d77de3f954effe053f62e855350885/crt/shaders/guest/fast/crt-guest-advanced-pass2.slang#L214-L221)).
  The sum is scaled back when it exceeds 1 (`#L383-L385`).
- **Mask:** 15 layouts, applied between a `pow` pair (`mask_gamma`); Trinitron types fade from
  `mcut` on dark to `maskstr` on bright,
  `mix(mix(1, mask, mcut), mix(1, mask, maskstr), mx)`
  ([deconvergence-f#L367-L389](https://github.com/libretro/slang-shaders/blob/3f4b8a3570d77de3f954effe053f62e855350885/crt/shaders/guest/fast/deconvergence-f.slang#L367-L389)).
- **Compensation:** `bright boost` 1.40 dark to 1.10 bright, times a per-mask dark compensation
  (`deconvergence-f#L771-L773`).
- **Glow, bloom, halation:** glow adds `0.5 * blur * 0.08` (`#L820-L821`); bloom and halation
  (both 0 by default) add the blur in gamma space, halation weighted toward the mask
  (`#L799-L806`).
- **Curvature:** `pos.x / sqrt(1 - c_shape*pos.y²)`, mixed in by 0.03/0.04 (`pass2#L255-L260`).

Ours already: brightness-dependent scanline depth (their beam width, more cheaply). Missing:
compensation, brightness-dependent mask, saturation-aware beam, wide glow. Harmful to text: the
subtractive-sharpness resampler, afterglow, interlace handling.

## 5. What AGSL and RenderEffect allow

- One AGSL `RenderEffect` gets **one** content input, named in `createRuntimeShaderEffect`
  ([RenderEffect](https://developer.android.com/reference/android/graphics/RenderEffect)). Other
  `uniform shader`s can be bitmaps or gradients (`setInputShader`), so a mask texture is possible;
  another effect's output is not.
- A blurred copy therefore cannot be read inside `CRT_AGSL`. It can be combined outside it:
  `createBlendModeEffect(dst, src, mode)` with `createBlurEffect` (API 31) on one branch, or
  `createChainEffect` to run passes in sequence.
- No feedback: no pass can read the previous frame, so burn-in and afterglow are not available
  from `RenderEffect` **[inference]**.
- AGSL is GLSL ES 1.0 based: constant-bound loops, no preprocessor.
- Whether `content.eval` in a `RenderEffect` samples bilinearly or nearest at fractional positions
  is not documented on the pages read **[unverified]**. The sharpen (`ours:112`) assumes bilinear.

## 6. Recommendations, ranked

All keep the static, screen-phased pattern (`uOrigin`), so scanlines still run unbroken and a pane
at rest schedules no frames. Constant changes amend decision 5 and wave 9 of
`project-docs/active/agsl-crt-trail-effects-2026-11-02.md` and should apply to panes and chrome
alike.

| # | Technique, source | What changes on screen | Extra cost | One pass? | Conflicts | Licence |
|---|---|---|---|---|---|---|
| 1 | **Brightness compensation** on the largest channel (lottes-fast tone curve; guest bright boost) | Dim and mid text and the phosphor tint recover brightness; the pattern stays. For example `peak' = g*peak / (1 + (g-1)*peak)` with `g` about 1 / mean darkening | 0 samples, a few operations | Yes | Also lifts dark backgrounds and anti-aliased edges, so text may look heavier. Cannot make full white brighter | Own maths; lottes is public domain |
| 2 | **Mask fades on bright pixels** (guest `mcut`/`maskstr`; royale's brightpass is the costly version) | White text is less striped and brighter; dim areas keep the triad | 0 samples | Yes | Stripes stay phased; retunes `TRIAD_DEPTH` | Own maths (idea from GPL-2+) |
| 3 | **Smooth, mean-preserving triad** (cool-retro-term sine; lottes lit channel above 1) | Cosine stripes instead of hard thirds: no uneven stripes when `3 dp` is not a multiple of three pixels, and less average darkening | 0 samples, 3 cosines | Yes | Colour stripes at mean 1.0 clip on white, so pair with 2 | Own maths |
| 4 | **Per-channel scanline depth** (royale sigma per channel; guest `sat`) | Coloured text keeps deeper gaps in its weak channels and reads more saturated | 0 samples (`scanFloor` as `float3`) | Yes | None | Own maths |
| 5 | **Wide halation**, additive, low weight (royale diffusion; guest halation; cool-retro-term bloom) | A soft halo around bright blocks, the most visible "tube" cue we lack | A downscaling blur over the whole surface, plus a blend; more if a threshold pass precedes it | **No**: a chained or blended `RenderEffect` | "Every pixel has a budget" (`docs/agents/performance.md`). Lifts the black around text. Add, do not `lerp` as royale does | Platform blur; own maths |
| 6 | **Static grain**, about ±1 % (cool-retro-term) | Hides banding in the vignette, sheen and haze, if there is any | 0 samples | Yes | Must be a function of position only, never of time | Own maths |

For 5: the blur must see the **bent** picture, or the halo sits up to a cell off at the corners
**[inference]**, so the blur belongs after the CRT pass, or the branch needs the same bend. It must
add alpha (§3). Light will not cross from one surface to the next, since each view has its own
effect. Try 1 to 4 first.

## 7. Skip

| What | Why |
|---|---|
| Any horizontal beam resampler (lottes `hardPix`, royale, guest `h_sharp`) | Blurs native-resolution stems; 3 to 7 more samples per line |
| Gaussian scanlines resampled from source rows | Source rows are screen rows; there is nothing to reconstruct |
| Misconvergence and stronger deconvergence | Colour fringes on small text; our 0.6 px split is enough |
| Textured slot or shadow masks, strong masks (royale, lottes 0.5/1.5) | At native resolution they eat glyph detail; asset licence unclear |
| Linear-light conversion for scanlines and mask | No visible gain over retuning constants (§3) |
| New curvature maths | Ours is pinned at the edge midpoints and has an inverse for the cursor |
| Burn-in, afterglow | No previous-frame input; decay would draw frames at rest (decision 4) |
| Rolling line, live static, jitter, sync tear, constant flicker | Decisions 3 and 4; tears and flicker already exist as events and under Idle animations |
| Interlace, NTSC/PAL, LUT colour grading | Video signal features |
| Bezel reflection (cool-retro-term) | Needs a blurred mirror sample, and wave 7 made the band solid on purpose |

## 8. Open questions for a prototype or a device

1. What `g` in item 1 looks right on the phone, and whether small text turns too heavy, in light
   and dark palettes and over translucent glass.
2. Whether the terminal view's picture is opaque or transparent behind text in each glass setting,
   which decides how far bloom and any halo are visible at all.
3. The frame cost of a second blurred branch, on a pane and on the chrome, while output streams.
4. Whether a `RenderEffect` with a blur is recomputed when other parts of the window redraw while
   the pane is still.
5. Whether a blend of two branches over the same content evaluates the CRT shader twice.
6. Whether `content.eval` filters bilinearly inside our effect (§5).
7. Whether the hard triad stripes actually alias at the phone's density, and whether banding exists
   for grain to hide.
8. The cost of `pow` for linear-light halation, if item 5 goes ahead.
