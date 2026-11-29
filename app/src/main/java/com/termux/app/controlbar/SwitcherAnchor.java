package com.termux.app.controlbar;

import androidx.annotation.NonNull;

/**
 * Where the Switcher's chips stand (Terl spec B, decided 2026-11-29), pure. The focused place's
 * chip is centred on the finger's start point, both ways; the other places extend above and below
 * it in the places' own order. The card is its chips plus its padding. When it would run past the
 * free room (under the status bar, over the bar or the keyboards, beside a rail, off a side) the
 * whole column shifts, keeping its order and the focused chip as near the finger as the room
 * allows. Taller than the room, the card fills it and the chips scroll ({@link #scrollToShow}).
 */
public final class SwitcherAnchor {

    /** The card's padding around its chips, in dp; also the room the picked chip's growth needs. */
    public static final float PAD_DP = 8f;
    /** The chips' widest, in dp. */
    public static final float WIDTH_DP = 264f;

    /** A box in the host, px. */
    public static final class Box {
        public final float left;
        public final float top;
        public final float width;
        public final float height;

        Box(float left, float top, float width, float height) {
            this.left = left;
            this.top = top;
            this.width = width;
            this.height = height;
        }

        public float right() {
            return left + width;
        }

        public float bottom() {
            return top + height;
        }
    }

    /** The answer: the card, and each chip's box in the host as if the card did not scroll. */
    public static final class Layout {
        @NonNull public final Box card;
        @NonNull public final Box[] chips;
        /** The chips' width, px. */
        public final float chipWidth;
        /** The chips and padding all told, px: the card's content height. */
        public final float contentHeight;
        /** The content is taller than the card: the chips scroll. */
        public final boolean scrolls;

        Layout(@NonNull Box card, @NonNull Box[] chips, float chipWidth, float contentHeight) {
            this.card = card;
            this.chips = chips;
            this.chipWidth = chipWidth;
            this.contentHeight = contentHeight;
            this.scrolls = contentHeight > card.height + 0.01f;
        }
    }

    private SwitcherAnchor() {}

    /**
     * The layout for {@code count} chips {@code chipH} tall with {@code gap} between, the chip
     * {@code focused} centred on the finger at ({@code fingerX}, {@code fingerY}), inside the free
     * room {@code freeLeft..freeRight} x {@code freeTop..freeBottom} (the host less the insets, the
     * bar, the keyboards and any rail), at {@code density}.
     */
    @NonNull
    public static Layout place(float freeLeft, float freeTop, float freeRight, float freeBottom,
                               float fingerX, float fingerY, int count, int focused, float chipH,
                               float gap, float density) {
        float pad = PAD_DP * density;
        float freeW = Math.max(0f, freeRight - freeLeft);
        float freeH = Math.max(0f, freeBottom - freeTop);
        int n = Math.max(0, count);
        float chipW = Math.max(0f, Math.min(WIDTH_DP * density, freeW - 2f * pad));
        float content = n == 0 ? 0f : n * chipH + (n - 1) * gap + 2f * pad;
        float cardW = chipW + 2f * pad;
        float cardH = Math.min(content, freeH);
        int f = n == 0 ? 0 : Math.max(0, Math.min(focused, n - 1));
        float focusedCentre = pad + f * (chipH + gap) + chipH / 2f;
        float cardTop = clamp(fingerY - focusedCentre, freeTop, freeBottom - cardH);
        float cardLeft = clamp(fingerX - cardW / 2f, freeLeft, freeRight - cardW);
        Box[] chips = new Box[n];
        for (int i = 0; i < n; i++) {
            chips[i] = new Box(cardLeft + pad, cardTop + pad + i * (chipH + gap), chipW, chipH);
        }
        return new Layout(new Box(cardLeft, cardTop, cardW, cardH), chips, chipW, content);
    }

    /**
     * How far the chips scroll so a chip spanning {@code top..bottom} (content px) stands whole in a
     * viewport {@code viewH} tall, from the scroll {@code scroll} now; the content is
     * {@code contentH} tall.
     */
    public static float scrollToShow(float top, float bottom, float scroll, float viewH, float contentH) {
        float max = Math.max(0f, contentH - viewH);
        float s = scroll;
        if (top < s) s = top;
        if (bottom > s + viewH) s = bottom - viewH;
        return clamp(s, 0f, max);
    }

    private static float clamp(float v, float lo, float hi) {
        if (hi < lo) return lo;
        return v < lo ? lo : Math.min(v, hi);
    }
}
