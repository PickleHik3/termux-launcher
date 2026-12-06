package com.termux.app.chrome;

import android.content.Context;
import android.graphics.Rect;

import androidx.annotation.ColorInt;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.termux.app.launcher.widget.builtin.BuiltinWidgetGlass;
import com.termux.app.launcher.widget.builtin.BuiltinWidgetStyle;
import com.termux.app.terminal.PaneGlass;
import com.termux.app.terminal.PaneSurfaceStyle;

/**
 * The dress of a Home widget card that follows the page, as one source for everything that
 * dresses like one: Home's built-in widgets and the AI page's chat pane (ADR 0025, amended
 * 2026-12-06), so a card on Home and the pane beside it wear the same glass, tint, veil and
 * solid card. The look is the Look's glass ({@link LookGlassStyle}: Global's values through the
 * Widgets element), never the terminal's; the card is the widget card on the page's ink side.
 *
 * <p>Pure: asked on a dress pass, never per frame.</p>
 */
public final class HomeCardDress {

    private HomeCardDress() {
    }

    /** The look a Home card wears, from the wall's pane style; null with no style. */
    @Nullable
    public static LookGlassStyle look(@Nullable PaneSurfaceStyle wallStyle) {
        return wallStyle == null ? null : wallStyle.lookGlass();
    }

    /**
     * Whether a card that follows the page wears its glass now ({@link BuiltinWidgetGlass#glassWorn}
     * with the page's switch, which the Look's spec carries: glass off is a solid Widgets cell).
     */
    public static boolean glassWorn(@Nullable PaneSurfaceStyle look, boolean frameReady,
                                    @NonNull BuiltinWidgetGlass.SystemAsks asks) {
        return BuiltinWidgetGlass.glassWorn(true, false, PaneGlass.isActive(look), frameReady,
            asks.batterySaver, asks.outlineText, asks.highContrast);
    }

    /** Whether such a card holds the Look's blur frame ({@link BuiltinWidgetGlass#holdsFrame}). */
    public static boolean holdsFrame(@NonNull BuiltinWidgetGlass.SystemAsks asks) {
        return BuiltinWidgetGlass.holdsFrame(true, false, asks.batterySaver, asks.outlineText,
            asks.highContrast);
    }

    /** The card's colour on the side {@code dark} asks for (the page's pale ink, or night). */
    @ColorInt
    public static int card(@NonNull Context context, boolean dark) {
        return BuiltinWidgetStyle.cardOn(context, dark);
    }

    /**
     * Solves the card at {@code rootRect} as a widget's is ({@link WidgetBody#solve}): the card's
     * weakest text ink and accent on {@code dark}'s side, its lift and veil over a slab tinted
     * {@code tint} when {@code glassWorn}, else the solid card.
     */
    public static void solve(@NonNull Context context, @NonNull WidgetInkSource ink,
                             @NonNull Rect rootRect, boolean glassWorn, boolean dark,
                             @ColorInt int tint, @NonNull WidgetBody.Answer out) {
        solve(context, ink, rootRect, glassWorn, dark, tint,
            BuiltinWidgetStyle.textInkOn(context, dark), BuiltinWidgetStyle.primaryOn(context, dark),
            out);
    }

    /**
     * {@link #solve} for a card whose text is not the widget's ink: the veil is solved against
     * {@code textInk} (its weakest text) and {@code graphicInk} (its accent), so the AI pane holds
     * the inks it draws to the target.
     */
    public static void solve(@NonNull Context context, @NonNull WidgetInkSource ink,
                             @NonNull Rect rootRect, boolean glassWorn, boolean dark,
                             @ColorInt int tint, @ColorInt int textInk, @ColorInt int graphicInk,
                             @NonNull WidgetBody.Answer out) {
        WidgetBody.solve(ink, rootRect, glassWorn, card(context, dark), tint, textInk, graphicInk,
            out);
    }

    /** Whether the solid card draws its rim at the outline role, where it would vanish. */
    public static boolean edgeRimWanted(@ColorInt int card, @ColorInt int wallpaper) {
        return BuiltinWidgetGlass.edgeRimWanted(card, wallpaper);
    }
}
