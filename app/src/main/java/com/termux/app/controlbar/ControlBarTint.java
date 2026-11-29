package com.termux.app.controlbar;

import android.graphics.Color;

import androidx.annotation.ColorInt;
import androidx.annotation.NonNull;

import com.termux.app.chrome.GlassInk;
import com.termux.app.chrome.OnGlass;

/**
 * The control bar's adaptive tint (control bar refinement, "Material and contrast"; ADR 0029
 * section 9), pure. The face {@link ControlBarLegibility} kept for the page also sets the card's
 * tint: its opacity moves within a bounded range around the look's own, never its colour, so
 * the user's Opacity and Blur stay the base. Where the face would leave the scheme's ink short of
 * the target the tint deepens; where it already holds with room the tint thins. The ink is then
 * chosen on the composite, so text holds the text target and glyphs the lower one.
 *
 * <p>Worked out once per page at rest from the kept face, never per frame and never in a crossing.
 */
public final class ControlBarTint {

    private ControlBarTint() {}

    /** The most the tint's opacity deepens above the look's own, of 255 (30%). */
    public static final int DEEPEN = 77;
    /** The most it thins below the look's own, as a share of that opacity. */
    public static final float THIN_SHARE = 0.5f;
    /** The step the opacity is searched in, of 255. */
    static final int STEP = 5;

    /** The tint and the ink the bar wears on a face. */
    public static final class Result {
        /** The card's tint: the look's colour at the corrected opacity. */
        @ColorInt public final int tint;
        /** The bar's ink on the card over the face. */
        @ColorInt public final int ink;

        Result(int tint, int ink) {
            this.tint = tint;
            this.ink = ink;
        }
    }

    /** The lowest opacity the look's {@code alpha} may thin to. */
    public static int floor(int alpha) {
        return Math.round(alpha * (1f - THIN_SHARE));
    }

    /** The highest opacity the look's {@code alpha} may deepen to. */
    public static int ceiling(int alpha) {
        return Math.min(255, alpha + DEEPEN);
    }

    /**
     * The tint and ink on {@code face}: the least opacity within {@link #floor} and {@link
     * #ceiling} at which {@code themeInk} holds {@code target} on the tint over the face (the
     * ceiling when none does), and the ink chosen on that composite ({@link GlassInk#faceInk}).
     * A transparent face (nothing measured) keeps the look's tint and the theme's ink.
     *
     * @param lookTint the look's own tint, its opacity included
     */
    @NonNull
    public static Result decide(@ColorInt int face, @ColorInt int lookTint, @ColorInt int themeInk,
                                double target) {
        if ((face >>> 24) == 0) return new Result(lookTint, themeInk);
        int alpha = Color.alpha(lookTint);
        int rgb = lookTint & 0x00FFFFFF;
        int under = OnGlass.opaque(face);
        int chosen = ceiling(alpha);
        for (int a = floor(alpha); a < chosen; a += STEP) {
            int composite = OnGlass.composite((a << 24) | rgb, under);
            if (OnGlass.ratio(OnGlass.opaque(themeInk), composite) >= target) {
                chosen = a;
                break;
            }
        }
        int tint = (chosen << 24) | rgb;
        int ink = GlassInk.faceInk(OnGlass.composite(tint, under), themeInk, target);
        return new Result(tint, ink);
    }
}
