package com.termux.app.chrome;

/**
 * The exception to ADR 0031's one look for the chrome: while the app drawer is open, the in-app
 * keyboard card under it wears the drawer's glass ({@link SheetGlass}) and dim, so the two cards
 * read as one material. Its shape stays its own. Once the drawer is shut the keyboard is back to
 * its own look.
 *
 * <p>Pure: the drawer's own handoff fraction goes in (0 shut, 1 the sheet's glass has taken over,
 * see {@code AppDrawerController}), so the keyboard follows the drawer's motion with no animator
 * of its own and no step at either end.</p>
 */
public final class KeyboardSheetLook {

    private KeyboardSheetLook() {}

    /**
     * The view that wears the sheet: the Floating card's frame while the keyboard floats (its
     * glass is on the frame, the keys' host inside paints nothing), else the keys' host.
     */
    @androidx.annotation.Nullable
    public static <V> V dressTarget(@androidx.annotation.Nullable V keysHost,
                                    @androidx.annotation.Nullable V floatingFrame,
                                    boolean floating) {
        // Floating before its card is built: nothing wears it (the keys' host inside the card
        // paints no glass of its own, so dressing it would double the card's).
        if (floating) return floatingFrame;
        return keysHost;
    }

    /**
     * What to do when the sheet's target may have changed (a form change, the card built or
     * destroyed) while a sheet is set: the view to release through the ordinary disengage path,
     * or null when the wearer still is the target. Releasing drops the sheet glass; the next
     * frame of the drawer rebuilds it for the new target and engages that.
     */
    @androidx.annotation.Nullable
    public static <V> V viewToRelease(@androidx.annotation.Nullable V worn,
                                      @androidx.annotation.Nullable V target) {
        return worn != null && worn != target ? worn : null;
    }

    /** Which view wears the sheet now, so a change of target can undress the old one. */
    public static final class Wearer<V> {
        @androidx.annotation.Nullable private V mWorn;

        @androidx.annotation.Nullable
        public V worn() {
            return mWorn;
        }

        public void set(@androidx.annotation.Nullable V view) {
            mWorn = view;
        }
    }

    /**
     * How much of the sheet's glass the keyboard wears, 0..1: the drawer's fraction while the
     * keyboard is up, 0 while it is down (a keyboard that is not drawn has nothing to dress).
     */
    public static float glassFraction(boolean keyboardShown, float drawerFraction) {
        if (!keyboardShown || !(drawerFraction > 0f)) return 0f;
        return Math.min(1f, drawerFraction);
    }

    /**
     * The black alpha (0..255) the keyboard lays under the sheet's glass: the drawer's own dim
     * over the scene ({@code GlassBackdropTint}) at its progress, in step with the glass. The
     * drawer's glass sits over that dim; the keyboard card is the dim's hole, so without its own
     * it would sit over the undimmed wallpaper and read lighter.
     */
    public static int dimAlpha(float fraction, float drawerProgress) {
        if (!(fraction > 0f)) return 0;
        int full = com.termux.app.GlassBackdropTint.colorFor(drawerProgress) >>> 24;
        return Math.round(full * Math.min(1f, fraction));
    }

    /**
     * The keyboard host's clip while it wears the sheet: Docked's slice of the frame starts at the
     * extra keys' top, which the drawer hides, so the keyboard stands as its own card with its top
     * corners rounded at its own top (the drawer's dim runs round them). Its own clip otherwise.
     */
    @androidx.annotation.Nullable
    public static LiveChromeShape.Clip outline(@androidx.annotation.Nullable LiveChromeShape.Clip own,
                                               boolean wearsSheet) {
        if (!wearsSheet || own == null) return own;
        return LiveChromeShape.ownTop(own);
    }
}
