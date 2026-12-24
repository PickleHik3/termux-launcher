package com.termux.app.launcher.drawer;

import android.content.Context;
import android.graphics.Color;
import android.graphics.Rect;
import android.view.View;

import androidx.annotation.ColorInt;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.termux.app.chrome.GlassAnchor;
import com.termux.app.chrome.GlassInk;
import com.termux.app.chrome.GlassRefraction;
import com.termux.app.chrome.OnGlass;
import com.termux.app.chrome.PageMarkInk;
import com.termux.app.chrome.WidgetBody;
import com.termux.app.chrome.WidgetInkSource;
import com.termux.app.launcher.widget.builtin.BuiltinWidgetGlass;
import com.termux.app.launcher.widget.builtin.BuiltinWidgetStyle;
import com.termux.app.terminal.PaneGlass;
import com.termux.app.terminal.PaneGlassBackdropView;
import com.termux.app.terminal.PaneSurfaceStyle;

/**
 * The glass of the drawer's search pill and its section switch: the card's glass source worn or
 * put down on the same terms as a Home widget's ({@link BuiltinWidgetGlass}), and the pill's ink
 * and accent measured on what shows through it, on the widget's side (night or the page's pale
 * ink, {@link WidgetBody}). Dress passes only, never per frame.
 */
public final class AppDrawerPillGlass {

    /** The ground and the inks measured for one rect, from {@link #measure}. */
    public static final class Ink {
        /** The opaque ground the glyphs stand on. */
        @ColorInt public int ground = Color.TRANSPARENT;
        /** The veil the pill needs under the glyphs; transparent for none. */
        @ColorInt public int veil = Color.TRANSPARENT;
        /** The neutral ink of the pill's body (the card's weakest text ink), opaque. */
        @ColorInt public int ink = Color.WHITE;
        /** The other pages' glyphs: {@link #ink} at its alpha ({@link PageMarkInk#other}). */
        @ColorInt public int other = Color.WHITE;
        /** The current page's glyph: the accent made legible on {@link #ground}. */
        @ColorInt public int accent = Color.WHITE;
        /** The pill kept the widget card's whole body because its ink failed on the bare veil. */
        public boolean bodyKept;
    }

    private AppDrawerPillGlass() {
    }

    /**
     * Dresses {@code glass} in the Look's glass at {@code radiusPx}, or hides it where the solid
     * fallback applies. {@code concave}: it wears the concave lens where the Look's Fancier Glass
     * is on ({@link #refractionFor}); otherwise, and with Fancier Glass off, the plain blur.
     *
     * @return whether the glass shows
     */
    static boolean dress(@NonNull Context context, @Nullable PaneSurfaceStyle look,
                         @NonNull View frame, @NonNull PaneGlassBackdropView glass,
                         float radiusPx, boolean concave) {
        boolean onWallpaper = PaneGlass.isActive(look);
        WidgetInkSource ink = look instanceof WidgetInkSource ? (WidgetInkSource) look : null;
        boolean worn = false;
        if (onWallpaper) {
            BuiltinWidgetGlass.SystemAsks asks = BuiltinWidgetGlass.SystemAsks.current(context);
            worn = BuiltinWidgetGlass.glassWorn(true, false, true,
                ink == null || ink.widgetFrameReady(), asks.batterySaver, asks.outlineText,
                asks.highContrast);
        }
        if (!worn) {
            if (glass.getVisibility() != View.GONE) glass.setVisibility(View.GONE);
            return false;
        }
        PaneGlass.applyAtRadius(look, frame, glass, radiusPx);
        // Glass pressed into the card wears no convex cue: no raised rim,
        // and never the convex refraction, whose bend and gathered edge light are a lens's
        // standing out. On a slab this thin that bend also folded the picture back on itself
        // and smeared it into vertical streaks. The concave glass bends the other way, within a
        // slope that cannot fold.
        glass.setRim(-1f, look);
        glass.setRefraction(refractionFor(concave, look.paneGlassRefraction(), look.paneGlassTintColor()));
        glass.invalidateOutline();
        return true;
    }

    /**
     * The refraction the glass wears: the concave lens over the Look's Fancier Glass
     * ({@code refraction}, null while it is off), or none for the plain blur. Pure.
     */
    @Nullable
    static GlassRefraction.Look refractionFor(boolean concave,
                                              @Nullable GlassRefraction.Look refraction,
                                              @ColorInt int tint) {
        if (!concave || refraction == null) return null;
        return refraction.withConcave(true);
    }

    /**
     * Measures the ground under {@code rect} (in {@code view}'s own coordinates) on the widget
     * band and solves the pill on it ({@link #solveOnGlass}); the {@code glass} slab is drawn
     * through the even-out the ink was solved on. With no Look to ask, {@code out} keeps its pale
     * ink and the raw accent, and the slab no correction.
     */
    static void measure(@NonNull View view, @NonNull Rect rect, @Nullable PaneSurfaceStyle look,
                        @ColorInt int accent, boolean glassWorn, @NonNull Ink out,
                        @NonNull WidgetBody.Answer body, @Nullable PaneGlassBackdropView glass,
                        @NonNull int[] origin, @NonNull int[] rootScratch, @NonNull Rect scratch) {
        out.accent = accent;
        if (!(look instanceof WidgetInkSource) || rect.isEmpty()) {
            if (glass != null) glass.setEvenOut(null);
            return;
        }
        WidgetInkSource source = (WidgetInkSource) look;
        GlassAnchor.layoutOriginOnScreen(view, origin, rootScratch);
        scratch.set(rect);
        scratch.offset(origin[0], origin[1]);
        solveOnGlass(view.getContext(), source, scratch, glassWorn, look.paneGlassTintColor(), accent,
            body, out);
        if (glass != null) glass.setEvenOut(glassWorn ? body.evenOut : null);
    }

    /**
     * The pill at {@code rootRect}. On glass it lays no lift over the slab (the widget card's lift
     * is a raised cue): only the veil the band asks for the card's text ink on the bare tinted
     * glass, at the smallest alpha that does the job. If the ink still falls under the large text
     * floor there, the widget card's whole body is laid ({@link #solve}) and {@link Ink#bodyKept}
     * says so. Without glass, the opaque card as a widget's.
     */
    public static void solveOnGlass(@NonNull Context context, @NonNull WidgetInkSource source,
                             @NonNull Rect rootRect, boolean glassWorn, @ColorInt int tint,
                             @ColorInt int accent, @NonNull WidgetBody.Answer body,
                             @NonNull Ink out) {
        boolean dark = BuiltinWidgetGlass.darkCard(false, source.widgetPolarity());
        int textInk = BuiltinWidgetStyle.textInkOn(context, dark);
        int card = BuiltinWidgetStyle.cardOn(context, dark);
        out.bodyKept = false;
        if (glassWorn) {
            OnGlass.Resolution answer = source.widgetInk(rootRect, tint, card, textInk,
                BuiltinWidgetStyle.primaryOn(context, dark));
            body.lift = Color.TRANSPARENT;
            body.body = tint;
            body.resolution = answer;
            body.fill = answer.veil;
            body.evenOut = source.widgetEvenOut(rootRect);
            if (OnGlass.ratio(textInk, OnGlass.opaque(answer.surface))
                    >= OnGlass.TARGET_LARGE_TEXT) {
                finish(answer.surface, answer.veil, textInk, accent, out);
                return;
            }
            out.bodyKept = true;
        }
        solve(context, source, rootRect, glassWorn, tint, accent, body, out);
        finish(out.ground, out.veil, textInk, accent, out);
    }

    /** The pill's inks on {@code surface}. */
    private static void finish(@ColorInt int surface, @ColorInt int veil, @ColorInt int ink,
                               @ColorInt int accent, @NonNull Ink out) {
        int ground = OnGlass.opaque(surface);
        out.veil = veil;
        out.ink = ink;
        out.ground = ground;
        out.accent = PageMarkInk.current(ground, accent, GlassInk.isPaleSide(ink, ground));
        out.other = PageMarkInk.other(ground, ink, out.accent);
    }

    /**
     * The pill's body and glyph inks at {@code rootRect}. The body is a widget's card on the
     * widget's side (the dark card at night or on the page's pale ink,
     * {@link BuiltinWidgetGlass#darkCard}, {@link BuiltinWidgetStyle#cardOn}) on the Look's glass
     * tinted {@code tint} or solid, solved by the widgets' own recipe ({@link WidgetBody#solve})
     * with the card's weakest text ink and its accent, as a widget asks. The glyphs are then
     * solved on that ground, on the card's side: the accent and the rest in the card's text ink ({@link PageMarkInk}).
     */
    public static void solve(@NonNull Context context, @NonNull WidgetInkSource source,
                             @NonNull Rect rootRect, boolean glassWorn, @ColorInt int tint,
                             @ColorInt int accent, @NonNull WidgetBody.Answer body,
                             @NonNull Ink out) {
        // Night is the card's own, as a widget's style keeps it (cardOn keeps a night card dark).
        boolean dark = BuiltinWidgetGlass.darkCard(false, source.widgetPolarity());
        int textInk = BuiltinWidgetStyle.textInkOn(context, dark);
        WidgetBody.solve(source, rootRect, glassWorn, BuiltinWidgetStyle.cardOn(context, dark),
            tint, textInk, BuiltinWidgetStyle.primaryOn(context, dark), body);
        OnGlass.Resolution answer = body.resolution;
        out.ground = answer.surface;
        // On glass the fill over the slab is the lift and the veil, as a widget's card draws it;
        // without glass the opaque card the ink was measured for.
        out.veil = glassWorn ? body.fill : body.body;
        // The card's own text ink, not the answer's binding ink (which may be the accent).
        out.ink = textInk;
        out.accent = PageMarkInk.current(answer.surface, accent,
            GlassInk.isPaleSide(textInk, answer.surface));
        out.other = PageMarkInk.other(answer.surface, textInk, out.accent);
    }
}
