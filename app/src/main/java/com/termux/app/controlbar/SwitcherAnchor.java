package com.termux.app.controlbar;

import androidx.annotation.NonNull;

/**
 * Where the Switcher's chips stand (Terl spec B, decided 2026-11-29), pure. Over a bar its centre
 * is the finger's x, clamped to keep the side gutter, and it stands just above the finger (never
 * below the bar's top or the keyboards' top). Beside a landscape rail it stands on the roomier
 * side of the rail, centred on the finger's y. It is as tall as its chips, capped by the room;
 * past that the chips scroll ({@link #scrollToShow}).
 */
public final class SwitcherAnchor {

    /** The side gutter, in dp. */
    public static final float GUTTER_DP = 16f;
    /** The gap between the finger (or the rail) and the chips, in dp. */
    public static final float LIFT_DP = 12f;
    /** The chips' widest, in dp. */
    public static final float WIDTH_DP = 264f;

    /** The panel's box in the host, px. */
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

    private SwitcherAnchor() {}

    /**
     * The panel for a host {@code hostW} x {@code hostH} whose free room starts at {@code topLimit}
     * (the status inset), a bar spanning {@code barLeft..barRight} and {@code barTop..barBottom},
     * the keyboards' top {@code keysTop} (the host's height when none), the finger at
     * ({@code fingerX}, {@code fingerY}), chips {@code contentH} tall all told, at {@code density}.
     */
    @NonNull
    public static Box place(float hostW, float hostH, float topLimit, float barLeft, float barTop,
                            float barRight, float barBottom, float keysTop, float fingerX,
                            float fingerY, float contentH, boolean rail, float density) {
        float gutter = GUTTER_DP * density;
        float lift = LIFT_DP * density;
        float top0 = Math.max(0f, topLimit) + gutter;
        float floor = Math.min(hostH, keysTop);
        if (rail) {
            boolean railOnRight = (barLeft + barRight) / 2f > hostW / 2f;
            float room = railOnRight ? barLeft - lift - gutter : hostW - gutter - (barRight + lift);
            float width = Math.max(0f, Math.min(WIDTH_DP * density, room));
            float left = railOnRight ? barLeft - lift - width : barRight + lift;
            float bottomLimit = Math.min(floor, barBottom) - gutter;
            float height = Math.max(0f, Math.min(contentH, bottomLimit - top0));
            float top = clamp(fingerY - height / 2f, top0, bottomLimit - height);
            return new Box(left, top, width, height);
        }
        float width = Math.max(0f, Math.min(WIDTH_DP * density, hostW - 2f * gutter));
        float left = clamp(fingerX - width / 2f, gutter, hostW - gutter - width);
        float bottom = Math.min(Math.min(fingerY, barTop), floor) - lift;
        float height = Math.max(0f, Math.min(contentH, bottom - top0));
        return new Box(left, bottom - height, width, height);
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
