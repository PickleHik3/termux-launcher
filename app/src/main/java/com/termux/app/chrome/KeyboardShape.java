package com.termux.app.chrome;

import androidx.annotation.NonNull;

/**
 * The keyboard's shape in the Style on screen (ADR 0007): its corners, and the edges that carry
 * rim light. A card (Floating, or the floating keyboard under either Style) is round at every
 * corner. Under Docked the keyboard stands flush with the screen, which rounds its own corners, so
 * only the top two are the keyboard's; beside a column of letters it is square there too.
 *
 * <p>Pure: no view, no context.
 */
public final class KeyboardShape {

    private KeyboardShape() {}

    /** Four corner radii over the bounds of the view that wears them. */
    public static final class Clip {
        public final float topLeft;
        public final float topRight;
        public final float bottomRight;
        public final float bottomLeft;
        /** The largest of the four. */
        public final float radius;
        /**
         * Whether the outline draws each corner at its own radius (a path) rather than all at the
         * largest: only a clip a screen corner raised asks for it ({@link #atLeast}).
         */
        public final boolean perCorner;

        private Clip(float topLeft, float topRight, float bottomRight, float bottomLeft,
                     boolean perCorner) {
            this.topLeft = topLeft;
            this.topRight = topRight;
            this.bottomRight = bottomRight;
            this.bottomLeft = bottomLeft;
            this.perCorner = perCorner;
            this.radius = Math.max(Math.max(topLeft, topRight), Math.max(bottomRight, bottomLeft));
        }
    }

    /** Corners, held to half the keys' height. */
    public static float radiusPx(float cornersPx, int keysHeightPx) {
        return Math.max(0f, Math.min(cornersPx, keysHeightPx / 2f));
    }

    /** Every corner at {@code radiusPx}. */
    @NonNull
    public static Clip card(float radiusPx) {
        float r = Math.max(0f, radiusPx);
        return new Clip(r, r, r, r, false);
    }

    /** Docked's keyboard: its top corners at {@code radiusPx}, or square {@code besideLetters}. */
    @NonNull
    public static Clip docked(float radiusPx, boolean besideLetters) {
        float r = besideLetters ? 0f : Math.max(0f, radiusPx);
        return new Clip(r, r, 0f, 0f, false);
    }

    /** The edges Docked's keyboard draws rim light on, as {@link ChromeEdgeRule} bits. */
    public static int dockedRimEdges(boolean besideLetters) {
        return besideLetters ? ChromeEdgeRule.NONE : ChromeEdgeRule.TOP;
    }

    /**
     * {@code clip} with its top-left and, or, top-right corner square: something stands on it
     * there, whose own square edge meets it. The same clip when nothing changes.
     */
    @NonNull
    public static Clip squareTop(@NonNull Clip clip, boolean left, boolean right) {
        float topLeft = left ? 0f : clip.topLeft;
        float topRight = right ? 0f : clip.topRight;
        if (topLeft == clip.topLeft && topRight == clip.topRight) return clip;
        return new Clip(topLeft, topRight, clip.bottomRight, clip.bottomLeft, clip.perCorner);
    }

    /**
     * {@code clip} with its bottom corners rounded at least to {@code bottomPx}: a screen corner
     * it stands in (FullScreenCornerPolicy). The same clip when that asks for no more.
     */
    @NonNull
    public static Clip atLeast(@NonNull Clip clip, float bottomPx) {
        float b = Math.max(0f, bottomPx);
        if (clip.bottomLeft >= b && clip.bottomRight >= b) return clip;
        return new Clip(clip.topLeft, clip.topRight, Math.max(clip.bottomRight, b),
            Math.max(clip.bottomLeft, b), true);
    }
}
