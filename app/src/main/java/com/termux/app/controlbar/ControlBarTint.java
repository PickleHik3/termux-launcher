package com.termux.app.controlbar;

import androidx.annotation.ColorInt;
import androidx.annotation.NonNull;

import com.termux.app.chrome.GlassInk;
import com.termux.app.chrome.OnGlass;

/**
 * The control bar's tint correction layer (control bar refinement, "Material and contrast"; ADR
 * 0029 section 9), pure. The card's glass is not rebuilt per page: the bar draws one fill over it,
 * in the look's tint colour, whose alpha is the extra the page's face needs so the scheme's ink
 * holds the target for text. The face the layer is worked out on is the kept one, already under the
 * look's glass and tint. It only deepens: zero when the look already holds, never negative, capped
 * at {@link #DEEPEN}. Over a face the ink choice already serves ({@link GlassInk#faceInk}) the layer
 * stays at zero or small.
 *
 * <p>Worked out once per page at rest from the kept face, never per frame and never in a crossing.
 */
public final class ControlBarTint {

    private ControlBarTint() {}

    /** The most the layer's alpha reaches, of 255 (30%). */
    public static final int DEEPEN = 77;
    /** The step the alpha is searched in, of 255. */
    static final int STEP = 5;

    /** The layer and the ink the bar wears on a face. */
    public static final class Result {
        /** The layer: the look's tint colour at the extra alpha; alpha 0 draws nothing. */
        @ColorInt public final int layer;
        /** The bar's ink on the face under the layer. */
        @ColorInt public final int ink;

        Result(int layer, int ink) {
            this.layer = layer;
            this.ink = ink;
        }
    }

    /**
     * The layer and ink on {@code face}: the least alpha within {@link #DEEPEN} at which {@code
     * themeInk} holds {@code target} on the layer over the face (none when it already holds; none
     * either when no alpha improves on none), and the ink chosen on that composite ({@link
     * GlassInk#faceInk}). A transparent face (nothing measured) has no layer and the theme's ink.
     *
     * @param tintColour the look's tint colour; its alpha is ignored
     */
    @NonNull
    public static Result decide(@ColorInt int face, @ColorInt int tintColour, @ColorInt int themeInk,
                                double target) {
        return decide(face, tintColour, themeInk, target, DEEPEN);
    }

    /**
     * The most the layer may reach for a Look that owns {@code floorShare} percent of its floors
     * ({@code TerlLookStore#floorShare}): {@link #DEEPEN} whole, none at 0 (Clear and Prism keep
     * their own clearness and the ink alone reads on the bare face).
     */
    public static int deepenFor(int floorShare) {
        return com.termux.app.look.TerlGlass.lift(0, DEEPEN, floorShare);
    }

    /** {@link #decide(int, int, int, double)} with the layer capped at {@code deepen} (of 255). */
    @NonNull
    public static Result decide(@ColorInt int face, @ColorInt int tintColour, @ColorInt int themeInk,
                                double target, int deepen) {
        int rgb = tintColour & 0x00FFFFFF;
        int cap = Math.max(0, Math.min(DEEPEN, deepen));
        if ((face >>> 24) == 0) return new Result(rgb, themeInk);
        int under = OnGlass.opaque(face);
        int ink = OnGlass.opaque(themeInk);
        int chosen = 0;
        double none = OnGlass.ratio(ink, under);
        if (none < target) {
            for (int a = STEP; a <= cap; a += STEP) {
                if (OnGlass.ratio(ink, OnGlass.composite((a << 24) | rgb, under)) >= target) {
                    chosen = a;
                    break;
                }
            }
            if (chosen == 0 && cap > 0
                    && OnGlass.ratio(ink, OnGlass.composite((cap << 24) | rgb, under)) > none) {
                // None holds: the cap, only when it reads better than nothing.
                chosen = cap;
            }
        }
        int layer = (chosen << 24) | rgb;
        int composite = chosen == 0 ? under : OnGlass.composite(layer, under);
        return new Result(layer, GlassInk.faceInk(composite, themeInk, target));
    }
}
