package com.termux.app.assistant.face;

import androidx.annotation.NonNull;

import com.termux.app.terminal.StarfieldSky;

/**
 * The Starfield's stars on the AI page's sheet, worked out once as points: the panes' own sky ({@link StarfieldSky}),
 * whose program would run for every pixel of a page that hardly moves. One of its three layers each. Pure.
 */
final class SheetSky {

    /** A star's core and its halo, as multiples of the layer's own size: points are hard where the panes' stars are soft. */
    static final float CORE = .62f, HALO = 1.9f, HALO_ALPHA = .2f;
    /** Four values per star: x, y, its brightness 0 to 1, and its kind. */
    static final int STRIDE = 4;
    static final int BLUE = 0, WARM = 1, GLINT = 2;

    /** Star after star, px on the page. */
    final float[] stars;
    final int count;
    /** The core's radius, px. */
    final float radius;

    private SheetSky(float[] stars, int count, float radius) {
        this.stars = stars;
        this.count = count;
        this.radius = radius;
    }

    /**
     * {@code layer} over a page {@code width} by {@code height} px and {@code spare} px past each of its sides, for a
     * layer that moves less than the page; {@code screen} is the window's height, which the panes measure by. Without
     * a {@code face}, on its side, there are words all the way up.
     */
    @NonNull
    static SheetSky build(@NonNull StarfieldSky.Layer layer, float width, float height, float spare, float screen,
                          boolean face) {
        float cell = Math.max(1f, screen) / layer.cells;
        int from = (int) Math.floor(-spare / cell), to = (int) Math.ceil((width + spare) / cell);
        int rows = (int) Math.ceil(height / cell);
        float[] out = new float[STRIDE * 64];
        int n = 0;
        for (int row = 0; row < rows; row++) {
            for (int column = from; column < to; column++) {
                // The layer's seed keeps two layers from sharing their stars.
                float cx = column + SEED_CELLS + layer.seed, cy = row + layer.seed;
                float h = hash(cx, cy);
                if (h < 1f - layer.density) continue;
                if ((n + 1) * STRIDE > out.length) out = java.util.Arrays.copyOf(out, 2 * out.length);
                int at = n++ * STRIDE;
                out[at] = (column + .5f + (hash(cx + 3.1f, cy + 3.1f) - .5f) * .4f) * cell;
                out[at + 1] = (row + .5f + (hash(cx + 7.7f, cy + 7.7f) - .5f) * .4f) * cell;
                out[at + 2] = Math.min(1f, layer.bright * (.55f + .45f * hash(cx + 1.3f, cy + 1.3f)))
                    * (face ? behindWords(out[at + 1] / Math.max(1f, screen)) : WORDS);
                out[at + 3] = layer.glint > 0f && h > 1f - layer.density * .12f ? GLINT
                    : hash(cx + 9.4f, cy + 9.4f) >= .7f ? WARM : BLUE;
            }
        }
        return new SheetSky(out, n, layer.size * cell * CORE);
    }

    /** How bright the sky is where the chat's words stand, of what it is round the face. */
    static final float WORDS = .4f;

    /**
     * What a star keeps of its light {@code down} the page: between two words a bright one reads as a dot of theirs.
     * A share of the window, not of the page, whose foot goes up with the keyboard.
     */
    static float behindWords(float down) {
        float t = Math.max(0f, Math.min(1f, (down - .25f) / .2f));
        return 1f - (1f - WORDS) * t * t * (3f - 2f * t);
    }

    /** Keeps the hash's cells above 0 for the stars left of the page. */
    private static final float SEED_CELLS = 256f;

    /** Dave Hoskins' hash without sine (MIT), as the panes' sky has it. */
    static float hash(float x, float y) {
        float a = fract(x * .1031f), b = fract(y * .1031f), c = a;
        float dot = a * (b + 33.33f) + b * (c + 33.33f) + c * (a + 33.33f);
        a += dot;
        b += dot;
        c += dot;
        return fract((a + b) * c);
    }

    private static float fract(float v) {
        return v - (float) Math.floor(v);
    }
}
