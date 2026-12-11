# Stacked glass: what the platform vendors say

Date: 2026-12-11

## Question

The launcher draws many translucent glass surfaces (blur, tint, grain, refraction edge) that can stack: a menu over the app drawer over a terminal window over widgets over the wallpaper; a keyboard under a command palette; edit-mode cards over everything. Looks range from Clear (~8% tint) and Prism (~4%, no blur) to Frosted (60% + blur) and Solid (92%). Stacked surfaces read badly: clear over clear collides text, frost over frost goes muddy. What do the platform vendors' own documents say about layering translucent materials, dimming, legibility and fallbacks?

Sources are primary only: Apple WWDC25 session transcripts and the HIG data feed, Android reference and AOSP docs, Material Components source docs, Microsoft Learn and Fluent 2, W3C WCAG. Quotes are kept short. Pages that render by script (m3.material.io, the HIG page itself) returned no body text; where a claim could not be confirmed from a primary page, it is listed under "Gaps".

## Findings

### 1. Apple Liquid Glass (iOS/macOS 26)

**Glass on glass is to be avoided.**
- "always avoid glass on glass. Stacking Liquid Glass elements on top of each other can quickly make the interface feel cluttered and confusing." (WWDC25 219, https://developer.apple.com/videos/play/wwdc2025/219/)
- HIG-linked "Adopting Liquid Glass": "avoid overcrowding or layering Liquid Glass elements on top of each other." Also "overusing this material in multiple custom controls can provide a subpar user experience". (https://developer.apple.com/tutorials/data/documentation/technologyoverviews/adopting-liquid-glass.json)
- WWDC25 284 shows the practice: on Maps, "when the sheet expands, Maps removes the buttons. This prevents glass elements from overlapping other glass elements, and keeps the illusion of a single floating layer of glass intact." (https://developer.apple.com/videos/play/wwdc2025/284/)
- Glass is one floating layer: "It floats above your content ... limit Liquid Glass to the most important elements of your app." (WWDC25 284)
- HIG: "Don't use Liquid Glass in the content layer." Standard materials go there; the exception is controls that take a glass look only while activated, like sliders and toggles. (https://developer.apple.com/tutorials/data/design/human-interface-guidelines/materials.json)
- Glass cannot sample glass: "glass can not sample other glass, so having nearby glass elements in different containers will result in inconsistent behavior." The fix is a shared container (`GlassEffectContainer`) so neighbours share one sampling region. (WWDC25 323, https://developer.apple.com/videos/play/wwdc2025/323/)

**Content above glass gets fills and vibrancy, not another material.**
- "When placing elements on top of Liquid Glass, avoid applying the material to both layers. Instead, use fills, transparency, and vibrancy for the top elements to make them feel like a thin overlay that is part of the material." (WWDC25 219)
- HIG: "Regardless of the material you choose, use vibrant colors on top of it." (HIG Materials JSON above)
- Text inside glass is vibrant: "SwiftUI automatically uses a vibrant text color that adapts to maintain legibility against colorful backgrounds." (WWDC25 323)

**Regular vs Clear.**
- "There are two to choose from: Regular and Clear. They should never be mixed". Regular "works in any size, over any content and anything can be placed on top of it." Clear "does not have adaptive behaviors. It is permanently more transparent." (WWDC25 219)
- HIG: Regular "blurs and adjusts the luminosity of background content to maintain legibility". Use it for "components [with] a significant amount of text, such as alerts, sidebars, or popovers." Clear is for components over media such as photos and videos; "Only use clear Liquid Glass for components that appear over visually rich backgrounds." (HIG Materials JSON)

**Dimming layer.**
- Clear "needs a dimming layer to darken the underlying content. Without it, legibility gets noticeably worse." Small glass can use "localized dimming". Use Clear only when the content layer "won't be negatively affected" by the dim. (WWDC25 219)
- HIG gives a number: "If the underlying content is bright, consider adding a dark dimming layer of 35% opacity." Not needed if the content is already dark or the system control brings its own dim. (HIG Materials JSON)

**Legibility adaptation.**
- Small elements (nav and tab bars) "constantly adapt their appearance depending on what's behind them" and flip light/dark. Larger ones (menus, sidebars) adapt "but they don't flip from light to dark." Glyphs flip to keep contrast. Shadow opacity rises over text and falls over a solid light background. (WWDC25 219)
- Remove custom backgrounds: "Any custom backgrounds and appearances you use in these elements might overlay or interfere with Liquid Glass". Audit sheet and popover backgrounds. (Adopting Liquid Glass JSON)
- Sheets "adapt their appearance from smaller to larger heights"; remove custom backgrounds to get that. (WWDC25 284)

**Scroll edge effect.**
- "As content begins to scroll underneath a glass element, the effect gently dissolves the content into the background, lifting the glass visually above the moving content." Over dark content it applies "a subtle dimming instead". A "hard" style is uniform across the bar height. (WWDC25 219)
- "a subtle blur and fade effect applied to content under system toolbars. If your app has any extra backgrounds or darkening effects behind the bar items, make sure to remove them, as these will interfere." (WWDC25 323)
- "helps maintain sufficient legibility and contrast for controls by obscuring content that scrolls beneath them." (Adopting Liquid Glass JSON)

**Accessibility settings.**
- "Reduced Transparency, makes Liquid Glass frostier and obscures more of the content behind it." "Increased contrast, makes elements predominantly black or white and highlights them with a contrasting border." "Reduced Motion decreases the intensity of some effects and disables any elastic properties". Available "automatically whenever you use the new material." (WWDC25 219)
- Apps are told to test custom elements, colors and animations under these settings. (Adopting Liquid Glass JSON)
- Note: Reduce Transparency on Liquid Glass makes it frostier, not opaque. The documents here do not say it goes fully solid.

### 2. Apple standard materials (UIBlurEffect / Material)

- Four thicknesses on iOS: "ultra-thin, thin, regular (default), and thick." Thicker "can provide better contrast for text and other elements with fine features." Thinner "can help people retain their context by providing a visible reminder of the content that's in the background." (HIG Materials JSON)
- "Choose materials and effects based on semantic meaning and recommended usage", not the colour they happen to give. (same)
- Vibrancy levels: labels `label`, `secondaryLabel`, `tertiaryLabel`, `quaternaryLabel`; fills `fill`, `secondaryFill`, `tertiaryFill`; one separator level that "works well on all materials". "Avoid quaternary on thin and ultra-thin materials, because the contrast is too low." (same)
- By layer, as the HIG states it for visionOS: `thin` highlights interactive elements, `regular` separates sections such as a sidebar, `thick` "creates a dark element that stays distinct over a regular background". For tvOS: ultraThin for full-screen views, thin/regular/thick for overlays that partially obscure content. (same)
- So the thickness ladder is ordered by what a surface covers: whole screen thinnest, overlays on top of content thicker, an element placed over another material thickest.

### 3. Material Design 3 and Android

**Tonal surfaces, not translucency, separate stacked surfaces.**
- Material3 components "use tonal surface color roles by default instead of elevation overlays". Roles: `colorSurfaceContainerLowest`, `Low`, `Container`, `High`, `Highest`, plus `colorSurfaceDim` and `colorSurfaceBright`. Card, Dialog and Menu use these as default container colors. (https://raw.githubusercontent.com/material-components/material-components-android/master/docs/theming/Color.md)
- Changing a container colour may require changing its content colour "to maintain ... the contrast requirement"; non-dynamic themes can use the `ColorContrast` API for medium/high contrast. (same)
- Modal surfaces use a scrim and a shadow: "Modal bottom sheets are above a scrim while standard bottom sheets don't have a scrim", and they "render a shadow on the content below them, to indicate that they are modal." Default sheet container is `colorSurfaceContainerLow`. No scrim opacity is given on that page. (https://raw.githubusercontent.com/material-components/material-components-android/master/docs/components/BottomSheet.md)
- M3 does not offer a translucent/glass guidance in the fetched sources. Its stack is opaque tonal containers plus scrim plus shadow.

**Android blur APIs.**
- `Window.setBackgroundBlurRadius`: "Blurs the screen behind the window within the bounds of the window." "The window background drawable is drawn on top of the blurred region." The window must be translucent and floating. (https://developer.android.com/reference/android/view/Window#setBackgroundBlurRadius(int))
- It "can also be disabled at runtime, e.g. during battery saving mode, when multimedia tunneling is used or when minimal post processing is requested", and some GPUs do not support it. Then "no blur will be computed or drawn, resulting in a transparent window background." Listen with `WindowManager.addCrossWindowBlurEnabledListener`. (same)
- `FLAG_BLUR_BEHIND` / `setBlurBehindRadius` blur the whole screen behind the window; background blur only inside the window's bounds. (same; https://developer.android.com/reference/android/view/WindowManager.LayoutParams#FLAG_BLUR_BEHIND)
- `FLAG_DIM_BEHIND` with `dimAmount` (0.0 none to 1.0 opaque) dims everything behind; `dimColor` defaults to black. (WindowManager.LayoutParams page above)
- AOSP guidance on the fallback: when blur is off, for background blur "make the window background drawable more opaque"; for blur behind "add a dim layer with a higher dim amount". The sample uses a dim of 0.1 with blur on and 0.4 with blur off. Users can switch blurs off in Developer options ("Allow window-level blurs"). `WindowManager#isCrossWindowBlurEnabled()` reports state. (https://source.android.com/docs/core/display/window-blurs)

### 4. Microsoft Fluent / Windows 11

- Mica is the base: "opaque, dynamic material" for "the backdrop of your application — behind all other content." Recommended "as the base layer of your app". "Don't apply backdrop material more than once in an application." (https://learn.microsoft.com/en-us/windows/apps/design/style/mica)
- Above the base, a content layer uses a low-opacity solid fill (`LayerFillColorDefaultBrush`), "the layer picks up the material behind it". Mica Alt adds a commanding layer between (`LayerOnMicaBaseAltFillColorDefaultBrush`). So layers above the material are fills, not more material. (same)
- Acrylic is for transient surfaces: "Use background acrylic for transient UI elements", such as context menus, flyouts, light-dismiss panes. It "helps maintain a visual relationship with the content that triggered the transient UI." (https://learn.microsoft.com/en-us/windows/apps/design/style/acrylic)
- No stacking: "Avoid layering multiple acrylic surfaces: multiple layers of background acrylic can create distracting optical illusions." "Don't place multiple acrylic panes next to each other because this results in an undesirable visible seam." "Don't put desktop acrylic on large background surfaces." For vertical panes that section content, "use an opaque background instead of acrylic". (acrylic page)
- Recipe: "background, blur, exclusion blend, color/tint overlay, noise"; the exclusion blend layer was added "to ensure contrast and legibility". (acrylic page)
- Fallbacks to solid: both acrylic kinds turn solid with Transparency effects off, Battery Saver, or low-end hardware; background acrylic also when the window deactivates or on Xbox/tablet mode. "Acrylic effects are automatically disabled when a device enters Battery Saver mode." Mica uses `SolidBackgroundFillColorBase` in the same cases. High Contrast shows the user's chosen background colour. (acrylic and mica pages)
- Legibility: resources are tuned so text meets contrast on acrylic; "We don't recommend placing accent-colored text on your acrylic surfaces", avoid hyperlinks over acrylic, and "if you choose to customize the acrylic tint color or opacity level, keep the impact on legibility in mind." (acrylic page)
- Elevation uses shadow plus a 1 px contour: Flyout 32, Dialog and Window 128, Card 8, Control 2, Layer 1. "When two or more objects occupy the same location on the screen, only the object with the highest elevation will be rendered". A dialog "should cast a noticeable shadow to clearly separate it from the content behind it." Two-layer system: base and content. (https://learn.microsoft.com/en-us/windows/apps/design/signature-experiences/layering)
- Fluent 2 "Smoke": a scrim that "dims the interface beneath an important surface so it recedes" and signals interaction below a modal is blocked; always translucent black. Acrylic and mica are "occluding materials" used as base layers beneath interactive UI. (https://fluent2.microsoft.design/material)

### 5. Text contrast

- WCAG 2.2 SC 1.4.3: text 4.5:1; large text (18 pt, or 14 pt bold) 3:1. SC 1.4.11: UI component boundaries and graphics 3:1 against adjacent colours. (https://www.w3.org/TR/WCAG22/#contrast-minimum)
- Platforms do not rely on the wallpaper being benign. Apple adapts glass luminosity and flips glyphs; Microsoft adds an exclusion-blend layer and tests text on its acrylic; Android tells apps to raise opacity or dim when blur drops. All three put a floor under contrast rather than trusting the backdrop.
- APIs differ on a point worth noting: WCAG's ratio is defined against a single background colour; over a blurred, moving backdrop the worst case must be measured or bounded by the material (tint/dim floor).

## Gaps

- m3.material.io pages (elevation, scrim opacity) and the HIG Materials page returned no body text via fetch; M3 claims rest on Material Components Android docs. M3 scrim opacity (commonly 32% black in the spec) was not confirmed from a primary page here.
- Apple's own text on Reduce Transparency does not say "solid"; it says frostier.
- APCA is not an official WCAG requirement and was not sought.

## Rules we could adopt

1. **One glass layer per stack.** Apple (219, 284, Adopting Liquid Glass), Microsoft (acrylic: avoid layering; mica: apply backdrop once). Anything above a glass surface is not glass.
2. **Surfaces above glass use fills and vibrancy, not their own blur.** Apple (219: "use fills, transparency, and vibrancy for the top elements"), Microsoft (content layer is a low-opacity solid over mica), Material (tonal container roles). In the launcher: a menu over a glass drawer takes a tonal solid with at most the base tint, no blur, no grain.
3. **Transient surfaces get the stronger material; base surfaces the lighter one.** Apple (Regular for alerts, sidebars, popovers; thinner materials keep context, thicker give contrast), Microsoft (acrylic for transient surfaces, opaque for sectioning panes). Order by coverage: full-screen thinnest, overlays thicker, element over another material thickest.
4. **Clear and low-tint looks only over rich backgrounds, and only with a dim.** Apple (Clear needs dimming; 35% dark dim over bright content). Never mix Regular and Clear in one stack (Apple 219). So a Clear/Prism surface that ends up above another surface should be promoted to a stronger look for the stack.
5. **A scrim separates a modal from what is beneath.** Apple (dimming layer), Material (modal sheets sit over a scrim and cast shadow), Microsoft Fluent smoke, Android (`FLAG_DIM_BEHIND` / `dimAmount`). The scrim also tells the user lower layers are blocked.
6. **Dim harder when blur is missing.** Android (dim 0.1 with blur vs 0.4 without; more opaque window background), Apple (Reduce Transparency makes glass frostier).
7. **Always have an opaque fallback.** Android (blur can be disabled by battery saver, GPU, tunneling; result is a transparent window unless the app reacts; `isCrossWindowBlurEnabled` + listener), Microsoft (solid on transparency off, Battery Saver, low-end hardware, inactive window), Apple (Reduce Transparency, Increase Contrast with a border). Drive the fallback from a single state that every surface reads.
8. **Separate stacked surfaces by edge, not by transparency.** Microsoft (1 px contour plus shadow, elevation values), Material (shadow on modal, tonal containers), Apple (Increase Contrast adds a contrasting border). A thin contour and shadow on the upper surface keeps edges legible when tints are low.
9. **Text sits on a bounded-contrast floor.** WCAG 4.5:1 body, 3:1 large and UI boundaries; Microsoft tunes the tint and warns that custom opacity hurts legibility; Apple adapts luminosity and flips glyphs. A Look's minimum tint/dim should be chosen so text passes at the brightest wallpaper, not on the average one.
10. **No accent or low-emphasis text on thin materials.** Microsoft (no accent-coloured text or links on acrylic), Apple (no quaternary labels on thin/ultra-thin).
11. **Fade content under floating glass at the edge.** Apple (scroll edge effect; remove extra darkening behind bars, which interferes). Applies to a keyboard or palette over scrolling terminal text.
12. **Neighbouring glass shares one backdrop.** Apple (glass cannot sample glass; use a shared container); Microsoft (no adjacent acrylic panes, seam). Adjacent panes of one look should be one surface or have a deliberate gap and edge.
13. **Do not decorate the content layer with glass.** Apple (no glass in the content layer), Microsoft (no desktop acrylic on large background surfaces). Terminal and widgets are content; keep chrome on top and the rest plain.
