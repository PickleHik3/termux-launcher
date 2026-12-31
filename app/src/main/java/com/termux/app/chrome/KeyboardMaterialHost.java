package com.termux.app.chrome;

import android.graphics.drawable.Drawable;

import androidx.annotation.Nullable;

/**
 * Which view wears the keyboard's material: the one decision behind every background set on the
 * keys' host or on the Floating card's frame (the dress ladder, the drawer's sheet, the look blend
 * across a page crossing). One Drawable lives on one view: while the keyboard floats the frame
 * alone wears material (glass, sheet, blend) and the keys' host inside it is bare; otherwise the
 * keys' host wears it and the frame wears none.
 *
 * <p>Pure: views are passed as opaque objects and compared by identity.</p>
 */
public final class KeyboardMaterialHost {

    private KeyboardMaterialHost() {}

    /**
     * The view that may wear material now; null when floating before the card is built (nothing
     * wears it, the keys' host stays bare).
     */
    @Nullable
    public static <V> V owner(@Nullable V keysHost, @Nullable V floatingFrame, boolean floating) {
        return floating ? floatingFrame : keysHost;
    }

    /** Whether {@code view} may wear material (a background that is not null) in this form. */
    public static <V> boolean mayWear(@Nullable V view, @Nullable V keysHost,
                                      @Nullable V floatingFrame, boolean floating) {
        return view != null && view == owner(keysHost, floatingFrame, floating);
    }

    /** Whether the keys' host is held bare: it is while the keyboard floats. */
    public static boolean keysHostBare(boolean floating) {
        return floating;
    }

    /** Whether the look blend may be installed on the keys' host: never while floating. */
    public static boolean blendOnKeysHost(boolean floating) {
        return !floating;
    }

    /**
     * What a look blend starts from: the background the keys' host was given, {@code inner}, and never the one it
     * shows. In a screen effect's or a Linux window's colours that one is the {@link KeyboardBed} with {@code inner}
     * in it; a blend of it goes back into the same bed, which then holds itself and never finishes drawing.
     */
    @Nullable
    public static Drawable blendsFrom(boolean floating, @Nullable Drawable inner) {
        return keysHostBare(floating) ? null : inner;
    }

    /**
     * The radius of the sheet's top corners, px: the Floating card's own while it wears the sheet,
     * else the keyboard stack's larger top corner.
     */
    public static float sheetTopRadiusPx(boolean floating, float frameRadiusPx,
                                         float stackTopLeftPx, float stackTopRightPx) {
        if (floating) return Math.max(0f, frameRadiusPx);
        return Math.max(0f, Math.max(stackTopLeftPx, stackTopRightPx));
    }

    /**
     * How far the sheet's glass runs on below its host, px. A keyboard that is a slice of the
     * Docked frame meets the screen's bottom edge: the glass runs one radius past it, so only its
     * top corners show. A keyboard that is a card of its own (the Floating Style, a floating
     * keyboard, a split half) is clipped to its own outline: its glass stops at its bottom, rim
     * and all.
     *
     * @param onFloatingFrame whether the sheet is on the floating keyboard's card frame
     * @param keysHostIsCard  whether the keys' host is dressed as a card of its own
     */
    public static int sheetExtendBelowPx(boolean onFloatingFrame, boolean keysHostIsCard,
                                         float topRadiusPx) {
        return onFloatingFrame || keysHostIsCard ? 0 : (int) Math.ceil(Math.max(0f, topRadiusPx));
    }
}
