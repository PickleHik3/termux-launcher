package com.termux.app.controlbar;

import androidx.annotation.ColorInt;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.termux.app.chrome.GlassInk;
import com.termux.app.glass.LegibilityBand;
import com.termux.app.glass.LegibilityBlend;
import com.termux.app.glass.LegibilityCorrection;
import com.termux.app.glass.LegibilityStore;

/**
 * The control bar's legibility correction (ADR 0029 section 9): the bar is the dock's glass entry
 * under Terl, so it keeps the dock band's correction, one per page, measured at the page's rest
 * and never in a crossing; its ink is chosen on that face as v1's dock band chooses the extra
 * keys' ({@link GlassInk#faceInk}), not the theme's colour as it is.
 */
public final class ControlBarLegibility {

    /** Measures the face the bar's content stands on under its glass now; transparent when unread. */
    public interface Measure {
        @ColorInt
        int faceUnderGlass();
    }

    private ControlBarLegibility() {}

    /**
     * The face kept for the bar on {@code page} at this rest rectangle and look: the one the store
     * holds, else measured now and kept. In a crossing the store measures nothing: the face last
     * kept for the page, whatever rect it was measured at. Transparent when there is none.
     */
    @ColorInt
    public static int face(@NonNull LegibilityStore store, long page, int left, int top, int right,
                           int bottom, int look, @NonNull Measure measure) {
        if (store.crossing()) {
            LegibilityCorrection kept = store.peek(page, LegibilityBand.DOCK);
            return kept == null ? 0 : kept.face(0);
        }
        LegibilityCorrection kept = store.get(page, LegibilityBand.DOCK, left, top, right, bottom, look);
        if (kept != null) return kept.face(0);
        int face = measure.faceUnderGlass();
        if ((face >>> 24) == 0) return 0;
        store.recordFace(page, LegibilityBand.DOCK, left, top, right, bottom, look, face);
        return face;
    }

    /**
     * Measures {@code page} at this rest if it has nothing fresh kept, so a crossing toward it
     * finds both ends kept (ADR 0029 section 9: a page never visited is measured once, at rest,
     * before its first crossing). Nothing in a crossing. Whether it was measured.
     */
    public static boolean prepare(@NonNull LegibilityStore store, long page, int left, int top,
                                  int right, int bottom, int look, @NonNull Measure measure) {
        if (!store.needsMeasure(page, LegibilityBand.DOCK, left, top, right, bottom, look)) return false;
        int face = measure.faceUnderGlass();
        if ((face >>> 24) == 0) return false;
        return store.recordFace(page, LegibilityBand.DOCK, left, top, right, bottom, look, face);
    }

    /** Measures the face under the bar's glass at a rect of the wallpaper's frame. */
    public interface RectMeasure {
        @ColorInt
        int faceUnderGlass(int left, int top, int right, int bottom);
    }

    /**
     * {@link #face} for a page that stands {@code panPx} into a panning wallpaper's frame (a Home
     * page's own place on the row, {@code WallParallax#offsetPx}): measured, and kept, at the bar's
     * rect shifted there, so each Home page reads its own wallpaper and not the one under the page
     * in front (review P2, 11-28: Home 2 kept Home 1's face). 0 for a wallpaper that does not pan.
     */
    @ColorInt
    public static int face(@NonNull LegibilityStore store, long page, int left, int top, int right,
                           int bottom, int look, float panPx, @NonNull RectMeasure measure) {
        int pan = Math.round(panPx);
        return face(store, page, left + pan, top, right + pan, bottom, look,
            () -> measure.faceUnderGlass(left + pan, top, right + pan, bottom));
    }

    /** {@link #prepare} at {@code page}'s own place on a panning wallpaper ({@link #face(LegibilityStore, long, int, int, int, int, int, float, RectMeasure)}). */
    public static boolean prepare(@NonNull LegibilityStore store, long page, int left, int top,
                                  int right, int bottom, int look, float panPx,
                                  @NonNull RectMeasure measure) {
        int pan = Math.round(panPx);
        return prepare(store, page, left + pan, top, right + pan, bottom, look,
            () -> measure.faceUnderGlass(left + pan, top, right + pan, bottom));
    }

    // ---- the place pill's own face (pong round 4) ------------------------------------------------

    /** The place pill's accent tint over its face, of 255. */
    public static final int PLACE_TINT_ALPHA = 51;

    /**
     * The bar's face and the place pill's ({@code out[0]}, {@code out[1]}) for a page that stands
     * {@code panPx} into a panning wallpaper, both kept per page in the dock band's correction and
     * measured at its rest only. The pill's label is solved on the face under the pill itself, not
     * on the whole bar's mean (pong round 4, a10: on Home 2 the bar's mean was blue enough for its
     * pale ink while the pill stood on pale beige, 1.45:1; ADR 0014 holds an ink to the ground it
     * stands on). {@code place*} is the pill in the bar's screen space; an empty one takes the
     * bar's face. Transparent faces when unread. Nothing is allocated when the faces are kept.
     */
    public static void faces(@NonNull LegibilityStore store, long page, int left, int top, int right,
                             int bottom, int look, float panPx, int placeLeft, int placeTop,
                             int placeRight, int placeBottom, @NonNull RectMeasure measure,
                             @NonNull int[] out) {
        int pan = Math.round(panPx);
        boolean place = placeRight > placeLeft && placeBottom > placeTop;
        int key = placeLook(look, place, placeLeft - left, placeTop - top, placeRight - left,
            placeBottom - top);
        LegibilityCorrection kept = store.crossing() ? store.peek(page, LegibilityBand.DOCK)
            : store.get(page, LegibilityBand.DOCK, left + pan, top, right + pan, bottom, key);
        if (kept != null || store.crossing()) {
            out[0] = kept == null ? 0 : kept.face(0);
            out[1] = kept == null ? 0 : placeFaceOf(kept);
            return;
        }
        int face = measure.faceUnderGlass(left + pan, top, right + pan, bottom);
        if ((face >>> 24) == 0) {
            out[0] = 0;
            out[1] = 0;
            return;
        }
        int under = place ? measure.faceUnderGlass(placeLeft + pan, placeTop, placeRight + pan, placeBottom)
            : face;
        if ((under >>> 24) == 0) under = face;
        store.record(page, LegibilityBand.DOCK, left + pan, top, right + pan, bottom, key,
            LegibilityCorrection.ofRows(new int[] {face, under}, LegibilityCorrection.TONE_NONE));
        out[0] = face;
        out[1] = under;
    }

    /**
     * {@link #prepare} with the place pill's face kept beside the bar's ({@link #faces}): a page
     * a swipe away is measured once, at rest, at its own place on a panning wallpaper.
     */
    public static boolean prepare(@NonNull LegibilityStore store, long page, int left, int top,
                                  int right, int bottom, int look, float panPx, int placeLeft,
                                  int placeTop, int placeRight, int placeBottom,
                                  @NonNull RectMeasure measure) {
        int pan = Math.round(panPx);
        boolean place = placeRight > placeLeft && placeBottom > placeTop;
        int key = placeLook(look, place, placeLeft - left, placeTop - top, placeRight - left,
            placeBottom - top);
        if (!store.needsMeasure(page, LegibilityBand.DOCK, left + pan, top, right + pan, bottom, key)) return false;
        int[] out = new int[2];
        faces(store, page, left, top, right, bottom, look, panPx, placeLeft, placeTop, placeRight,
            placeBottom, measure, out);
        return (out[0] >>> 24) != 0;
    }

    /** The place pill's face in a kept correction: its second row, the bar's face when it has none. */
    @ColorInt
    public static int placeFaceOf(@NonNull LegibilityCorrection kept) {
        return kept.rows() > 1 ? kept.face(1) : kept.face(0);
    }

    /** The look key with the pill's rect in the bar folded in: a pill that moved is measured again. */
    private static int placeLook(int look, boolean place, int left, int top, int right, int bottom) {
        if (!place) return look;
        return (((look * 31 + left) * 31 + top) * 31 + right) * 31 + bottom;
    }

    /**
     * The place pill's ink: the theme's held to {@code target} on the pill's own body, its face
     * with the accent's tint over it ({@link #PLACE_TINT_ALPHA}); the theme's with no face.
     */
    @ColorInt
    public static int placeInk(@ColorInt int placeFace, @ColorInt int accent, @ColorInt int themeInk,
                               double target) {
        if ((placeFace >>> 24) == 0) return themeInk;
        return GlassInk.faceInk(placeBody(placeFace, accent), themeInk, target);
    }

    /** What the pill's label stands on: its face, opaque, under the accent's tint. */
    @ColorInt
    public static int placeBody(@ColorInt int placeFace, @ColorInt int accent) {
        return androidx.core.graphics.ColorUtils.compositeColors(
            androidx.core.graphics.ColorUtils.setAlphaComponent(accent, PLACE_TINT_ALPHA),
            placeFace | 0xFF000000);
    }

    /**
     * {@link #crossingInks} for the place pill, each end on the pill's face that page kept; null
     * when either end has none.
     */
    @Nullable
    public static int[] crossingPlaceInks(@NonNull LegibilityStore store, long here, long there,
                                          @ColorInt int accent, @ColorInt int themeInk, double target) {
        LegibilityCorrection from = store.peek(here, LegibilityBand.DOCK);
        LegibilityCorrection to = store.peek(there, LegibilityBand.DOCK);
        if (from == null || to == null) return null;
        return new int[] {placeInk(placeFaceOf(from), accent, themeInk, target),
            placeInk(placeFaceOf(to), accent, themeInk, target)};
    }

    /**
     * The bar's ink at each end of a crossing from {@code here} to {@code there}, chosen on the
     * faces each page kept at its rest ({here, there}); null when either end has none kept, and
     * the ink then stands as it is until the landing. Nothing is measured.
     */
    @Nullable
    public static int[] crossingInks(@NonNull LegibilityStore store, long here, long there,
                                     @ColorInt int themeInk, double target) {
        LegibilityCorrection from = store.peek(here, LegibilityBand.DOCK);
        LegibilityCorrection to = store.peek(there, LegibilityBand.DOCK);
        if (from == null || to == null) return null;
        return new int[] {ink(from.face(0), themeInk, target), ink(to.face(0), themeInk, target)};
    }

    /** The bar's ink {@code share} of the way across (ADR 0029 section 8: ink blends with the glass). */
    @ColorInt
    public static int blend(@ColorInt int here, @ColorInt int there, float share) {
        return LegibilityBlend.color(here, there, share);
    }

    /** The bar's ink on {@code face}: the theme's held to {@code target}, or the theme's with no face. */
    @ColorInt
    public static int ink(@ColorInt int face, @ColorInt int themeInk, double target) {
        if ((face >>> 24) == 0) return themeInk;
        return GlassInk.faceInk(face, themeInk, target);
    }

    /** What the bar's face depends on beyond the wallpaper and its rect: its Opacity, Blur and the tint. */
    public static int look(int opacityPercent, int blurDp, int tintPercent) {
        return (opacityPercent * 131 + blurDp) * 31 + tintPercent;
    }
}
