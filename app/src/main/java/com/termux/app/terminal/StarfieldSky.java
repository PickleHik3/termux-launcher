package com.termux.app.terminal;

import androidx.annotation.NonNull;

/**
 * Where the Starfield pane look ({@link PaneRetroStyle#STARFIELD}) reads its stars: the layer
 * table it shares with the bundled Starfield wallpaper ({@code assets/shaders/scenes/starfield/image.glsl}),
 * and the map from a point of the pane to the sky. Pure arithmetic; {@link StarfieldEffect} draws
 * the same map in AGSL, built from these numbers.
 *
 * <p>The sky's coordinates are the wallpaper's: {@code q} in screen heights, origin at the bottom
 * left of the full scene layer (the window), y up. A point of the pane at window px
 * ({@code x}, {@code y}) is {@code q = (x, H - y) / H} for a window {@code H} px tall.
 *
 * <ul>
 *   <li><b>One sky</b> (the wallpaper in use is the bundled Starfield): the far and mid layers sit
 *   where the wallpaper draws them, {@code q + view * pan + seed} with the wallpaper's own pan,
 *   so they line up with the sky around the pane; the near layer rides with the pane.</li>
 *   <li><b>Own sky</b> (any other wallpaper): each layer follows its {@link Layer#ride} share of
 *   the pane's own movement, {@code q - anchor * ride + seed}, where {@code anchor} is the pane's
 *   top-left in sky coordinates: ride 1 is fixed to the pane, 0 would be fixed to the screen.</li>
 * </ul>
 */
public final class StarfieldSky {

    /** One row of the layer table (spec "The layer table"). */
    public static final class Layer {
        /** Cells per screen height. */
        public final float cells;
        /** Share of cells that hold a star. */
        public final float density;
        /** A star's core radius, in cells. */
        public final float size;
        public final float bright;
        /** The cross glint's strength on the brightest few, 0 for none. */
        public final float glint;
        /** Screens moved per screen of the wallpaper's pan. */
        public final float pan;
        /** Offset into the hash, so layers do not share stars. */
        public final float seed;
        /** Share of the pane's own movement the layer follows in the pane's own sky. */
        public final float ride;
        /** Whether, over the Starfield wallpaper, the pane shows the wallpaper's own layer here. */
        public final boolean inWallpaperSky;

        Layer(float cells, float density, float size, float bright, float glint, float pan,
              float seed, float ride, boolean inWallpaperSky) {
            this.cells = cells;
            this.density = density;
            this.size = size;
            this.bright = bright;
            this.glint = glint;
            this.pan = pan;
            this.seed = seed;
            this.ride = ride;
            this.inWallpaperSky = inWallpaperSky;
        }
    }

    public static final Layer FAR = new Layer(90f, 0.20f, 0.10f, 0.40f, 0f, 0.05f, 0f, 0.2f, true);
    public static final Layer MID = new Layer(38f, 0.16f, 0.08f, 0.80f, 0f, 0.15f, 7f, 0.5f, true);
    public static final Layer NEAR = new Layer(14f, 0.20f, 0.05f, 1.00f, 1f, 0.35f, 13f, 1.0f, false);

    /** Far to near, the order both shaders add them in. */
    public static final Layer[] LAYERS = {FAR, MID, NEAR};

    /** The night sky, {@code r, g, b}, at the bottom and at the top of the screen. */
    public static final float[] SKY_BOTTOM = {0.020f, 0.024f, 0.055f};
    public static final float[] SKY_TOP = {0.045f, 0.035f, 0.080f};

    /**
     * How much of the night sky the pane lays over its glass in its own sky, so its stars read
     * over a bright photo; over the Starfield wallpaper the glass is that sky already.
     */
    public static final float NIGHT_TINT = 0.30f;

    /**
     * Over the Starfield the glass samples the wallpaper blurred, its stars with it: soft blobs
     * of all three layers, the near ones where the wallpaper draws them. The pane takes that
     * light off the wallpaper frame it samples, before anything of the slab's own goes over it
     * (refraction's rim, tint, veil, grain), so only the wallpaper's starlight goes: per frame
     * pixel, its local mean (the pixel and four neighbours a smoothing step away) less the
     * darkest of {@link #GLASS_RING_TAPS} samples on a ring {@link #GLASS_RING} screen heights
     * out, which reaches past a blurred near star with its glint. A smooth sky stays.
     */
    public static final float GLASS_RING = 0.035f;
    /** The smoothing step, in screen px; converted to the frame's px as the ring is. */
    public static final float GLASS_SMOOTH_PX = 1.5f;
    public static final int GLASS_RING_TAPS = 8;

    /** One channel of the wallpaper frame a pane samples, at frame px ({@code x}, {@code y}). */
    public interface Glass {
        float at(float x, float y);
    }

    private StarfieldSky() {}

    /**
     * The wallpaper's starlight at frame px ({@code x}, {@code y}), whose own sample is
     * {@code center}, for a ring {@code ringPx} and a smoothing step {@code smoothPx} in the
     * frame's px: what the slab's program subtracts from the frame ({@link #starlightAgsl}).
     * Every tap is kept inside the frame box ({@code left}, {@code top})-({@code right},
     * {@code bottom}), so a pixel nearer the edge than the ring reads the frame's last real
     * column there rather than what lies past it, and keeps its sky.
     */
    public static float starlight(@NonNull Glass frame, float x, float y, float center,
                                  float ringPx, float smoothPx, float left, float top,
                                  float right, float bottom) {
        float d = smoothPx;
        float mean = (center + tap(frame, x + d, y, left, top, right, bottom)
            + tap(frame, x - d, y, left, top, right, bottom)
            + tap(frame, x, y + d, left, top, right, bottom)
            + tap(frame, x, y - d, left, top, right, bottom)) * 0.2f;
        float low = mean;
        for (int i = 0; i < GLASS_RING_TAPS; i++) {
            double t = i * (2.0 * Math.PI / GLASS_RING_TAPS);
            low = Math.min(low, tap(frame, x + ringPx * (float) Math.cos(t),
                y + ringPx * (float) Math.sin(t), left, top, right, bottom));
        }
        return Math.max(mean - low, 0f);
    }

    /** {@link #starlight} over a frame with no edge in reach. */
    public static float starlight(@NonNull Glass frame, float x, float y, float center,
                                  float ringPx, float smoothPx) {
        return starlight(frame, x, y, center, ringPx, smoothPx, -Float.MAX_VALUE,
            -Float.MAX_VALUE, Float.MAX_VALUE, Float.MAX_VALUE);
    }

    private static float tap(@NonNull Glass frame, float x, float y, float left, float top,
                             float right, float bottom) {
        return frame.at(Math.max(left, Math.min(right, x)), Math.max(top, Math.min(bottom, y)));
    }

    /** The frame at ({@code x}, {@code y}) with the wallpaper's starlight taken off. */
    public static float starlessFrame(@NonNull Glass frame, float x, float y, float ringPx,
                                      float smoothPx) {
        float g = frame.at(x, y);
        return Math.max(g - starlight(frame, x, y, g, ringPx, smoothPx), 0f);
    }

    /** {@link #starlessFrame} with every tap kept inside the frame box, as {@link #starlight}. */
    public static float starlessFrame(@NonNull Glass frame, float x, float y, float ringPx,
                                      float smoothPx, float left, float top, float right,
                                      float bottom) {
        float g = frame.at(x, y);
        return Math.max(g - starlight(frame, x, y, g, ringPx, smoothPx, left, top, right, bottom),
            0f);
    }

    /**
     * The ring in a frame's px: {@link #GLASS_RING} of a window {@code rootHeightPx} tall, for a
     * frame {@code frameHeightPx} tall covering {@code rectHeightPx} of the screen.
     */
    public static float ringInFrame(float rootHeightPx, float frameHeightPx, float rectHeightPx) {
        return GLASS_RING * rootHeightPx * frameScale(frameHeightPx, rectHeightPx);
    }

    /** {@link #GLASS_SMOOTH_PX} in a frame's px, as {@link #ringInFrame}. */
    public static float smoothInFrame(float frameHeightPx, float rectHeightPx) {
        return GLASS_SMOOTH_PX * frameScale(frameHeightPx, rectHeightPx);
    }

    private static float frameScale(float frameHeightPx, float rectHeightPx) {
        return rectHeightPx > 0f && frameHeightPx > 0f ? frameHeightPx / rectHeightPx : 1f;
    }

    /**
     * {@link #starlight} in AGSL, sampling the child shader {@code child} in its own px: a
     * {@code half3 starlight(float2 f, half3 center, float ring, float d)} function for a program
     * that already holds the pixel's own sample, so the rule costs it twelve more samples. Every
     * tap goes through the program's {@code float2 keep(float2)} function, which holds it
     * inside the frame box, so no tap reads past the frame.
     */
    @NonNull
    public static String starlightAgsl(@NonNull String child, @NonNull String keep) {
        StringBuilder out = new StringBuilder()
            .append("half3 starlight(float2 f, half3 center, float ring, float d) {\n")
            .append("    half3 mean = (center + ").append(child).append(".eval(").append(keep)
            .append("(f + float2(d, 0.0))).rgb + ")
            .append(child).append(".eval(").append(keep).append("(f - float2(d, 0.0))).rgb\n")
            .append("        + ").append(child).append(".eval(").append(keep)
            .append("(f + float2(0.0, d))).rgb + ")
            .append(child).append(".eval(").append(keep).append("(f - float2(0.0, d))).rgb) * 0.2;\n")
            .append("    half3 low = mean;\n");
        // The ring's taps written out, no loop: the glass program holds none.
        for (int i = 0; i < GLASS_RING_TAPS; i++) {
            double t = i * (2.0 * Math.PI / GLASS_RING_TAPS);
            out.append("    low = min(low, ").append(child).append(".eval(").append(keep)
                .append("(f + ring * float2(")
                .append(String.format(java.util.Locale.ROOT, "%.6f, %.6f", Math.cos(t), Math.sin(t)))
                .append("))).rgb);\n");
        }
        return out.append("    return max(mean - low, half3(0.0));\n").append("}\n").toString();
    }

    /** The sky point of window px ({@code x}, {@code y}) in a window {@code rootHeight} px tall. */
    public static void skyPoint(float rootHeight, float x, float y, @NonNull float[] out) {
        float h = Math.max(rootHeight, 1f);
        out[0] = x / h;
        out[1] = (rootHeight - y) / h;
    }

    /**
     * Where {@code layer} is sampled for the sky point {@code q}: {@code anchor} is the pane's
     * top-left as a sky point, {@code pan} the wallpaper's {@code tlViewOffset} in screens and
     * {@code aspect} the window's width over its height.
     */
    public static void layerPoint(@NonNull Layer layer, boolean oneSky, float qx, float qy,
                                  float anchorX, float anchorY, float panX, float panY,
                                  float aspect, @NonNull float[] out) {
        if (oneSky && layer.inWallpaperSky) {
            out[0] = qx + panX * aspect * layer.pan + layer.seed;
            out[1] = qy - panY * layer.pan + layer.seed;
        } else {
            out[0] = qx - anchorX * layer.ride + layer.seed;
            out[1] = qy - anchorY * layer.ride + layer.seed;
        }
    }

    /**
     * Where the bundled Starfield wallpaper samples {@code layer} at {@code fragCoord}
     * ({@code fx}, {@code fy}, GL: y up) of a scene {@code resX} by {@code resY}: the reference
     * shader's map, for checking the pane against it.
     */
    public static void wallpaperPoint(@NonNull Layer layer, float fx, float fy, float resX,
                                      float resY, float panX, float panY, @NonNull float[] out) {
        out[0] = fx / resY + panX * (resX / resY) * layer.pan + layer.seed;
        out[1] = fy / resY - panY * layer.pan + layer.seed;
    }

    /**
     * What one pane's stars are drawn from: where the view stands in the window and at what
     * scale, the window's size, and the wallpaper's pan and whether it is the Starfield. A
     * reusable holder: {@link RetroEffectBinder} fills a scratch one before every frame and wraps
     * a new effect only when it no longer {@link #equals} the one on screen.
     */
    public static final class Place {
        /** The view's top-left in window px. */
        public float windowX;
        public float windowY;
        /** The view's scale and every ancestor's, multiplied. */
        public float scaleX = 1f;
        public float scaleY = 1f;
        /** The window's size in px: the full scene layer the wallpaper is drawn over. */
        public float rootWidth;
        public float rootHeight;
        /** The wallpaper's pan ({@code tlViewOffset}), in screens; 0 in the pane's own sky. */
        public float panX;
        public float panY;
        /** 1 over the bundled Starfield wallpaper, 0 otherwise. */
        public float oneSky;

        /**
         * Fills every field. Outside the one sky the pan draws nothing, so it is kept at 0 and a
         * pan alone does not wrap a new effect.
         *
         * @return this, for chaining
         */
        @NonNull
        public Place set(float windowX, float windowY, float scaleX, float scaleY,
                         float rootWidth, float rootHeight, float panX, float panY,
                         boolean oneSky) {
            this.windowX = windowX;
            this.windowY = windowY;
            this.scaleX = scaleX > 0f && !Float.isInfinite(scaleX) ? scaleX : 1f;
            this.scaleY = scaleY > 0f && !Float.isInfinite(scaleY) ? scaleY : 1f;
            this.rootWidth = rootWidth;
            this.rootHeight = rootHeight;
            this.panX = oneSky ? panX : 0f;
            this.panY = oneSky ? panY : 0f;
            this.oneSky = oneSky ? 1f : 0f;
            return this;
        }

        /** The sky point of the view's own px ({@code px}, {@code py}), as the AGSL works it out. */
        public void skyPointOf(float px, float py, @NonNull float[] out) {
            skyPoint(rootHeight, windowX + px * scaleX, windowY + py * scaleY, out);
        }

        public void copyFrom(@NonNull Place other) {
            windowX = other.windowX;
            windowY = other.windowY;
            scaleX = other.scaleX;
            scaleY = other.scaleY;
            rootWidth = other.rootWidth;
            rootHeight = other.rootHeight;
            panX = other.panX;
            panY = other.panY;
            oneSky = other.oneSky;
        }

        @Override
        public boolean equals(Object o) {
            if (this == o) return true;
            if (!(o instanceof Place)) return false;
            Place p = (Place) o;
            return Float.compare(windowX, p.windowX) == 0 && Float.compare(windowY, p.windowY) == 0
                && Float.compare(scaleX, p.scaleX) == 0 && Float.compare(scaleY, p.scaleY) == 0
                && Float.compare(rootWidth, p.rootWidth) == 0
                && Float.compare(rootHeight, p.rootHeight) == 0
                && Float.compare(panX, p.panX) == 0 && Float.compare(panY, p.panY) == 0
                && Float.compare(oneSky, p.oneSky) == 0;
        }

        @Override
        public int hashCode() {
            int h = Float.floatToIntBits(windowX);
            h = 31 * h + Float.floatToIntBits(windowY);
            h = 31 * h + Float.floatToIntBits(scaleX);
            h = 31 * h + Float.floatToIntBits(scaleY);
            h = 31 * h + Float.floatToIntBits(rootWidth);
            h = 31 * h + Float.floatToIntBits(rootHeight);
            h = 31 * h + Float.floatToIntBits(panX);
            h = 31 * h + Float.floatToIntBits(panY);
            return 31 * h + Float.floatToIntBits(oneSky);
        }
    }
}
