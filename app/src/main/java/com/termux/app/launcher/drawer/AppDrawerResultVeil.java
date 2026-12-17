package com.termux.app.launcher.drawer;

import com.termux.app.look.TrmxGlass;

/**
 * How much more of the sheet's glass a search result's row wears so its two lines read over any
 * wallpaper, pure: the sheet and the row's veil together stand at the sheets' legible floor
 * ({@link TrmxGlass#SHEETS_OPACITY_FLOOR_PERCENT}, the glass the command palette reads on). A sheet
 * already that thick (Frosted, Tinted, Solid) adds nothing; a see-through one (Clear, Prism) adds
 * only what it lacks. Solved where the drawer's glass is dressed, never per frame.
 */
final class AppDrawerResultVeil {

    private AppDrawerResultVeil() {}

    /** The veil's alpha, 0 to 1, over a sheet of {@code sheetOpacity} (0 to 1). */
    static float alphaFor(float sheetOpacity) {
        float sheet = Math.max(0f, Math.min(1f, sheetOpacity));
        float floor = TrmxGlass.SHEETS_OPACITY_FLOOR_PERCENT / 100f;
        if (sheet >= floor) return 0f;
        return 1f - (1f - floor) / (1f - sheet);
    }
}
