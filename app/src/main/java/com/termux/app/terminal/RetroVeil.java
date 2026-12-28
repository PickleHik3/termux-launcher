package com.termux.app.terminal;

import androidx.annotation.NonNull;

/**
 * A terminal effect's scanlines (or the TFT's grid), its phosphor stripes and its tint. Each pane
 * draws them in its own picture ({@link PaneRetroEffect}); where there is no such picture, on the
 * ground round a bare window and over a pane that is no terminal, a layer lays them instead
 * ({@link com.termux.app.chrome.RetroVeilView}), and over an effect's sample tile as well. All use
 * the same function on the same rows, so a line runs on from one to the other.
 *
 * <p>Pure arithmetic and shader text.
 */
public final class RetroVeil {

    private RetroVeil() {}

    /** The scanlines' period in dp, before it is snapped to whole px. */
    static final float LINE_DP = 2.2f;
    /** The TFT cell's, wider than a line so its grid reads as cells. */
    static final float CELL_DP = 3f;
    /** Under this many px a line and its gap no longer both land on pixels. */
    static final int LEAST_PERIOD_PX = 4;

    /** How dark the gap between two lines goes, and how far each stripe holds back the others. */
    static final float GAP = 0.20f;
    static final float STRIPE = 0.035f;
    /** The most a gap ever darkens, whatever the Strength. */
    static final float MOST_GAP = 0.42f;
    /** How far a one-colour phosphor (Green, Amber) tints the screen round the panes. */
    static final float TINT = 0.60f;
    /** The same for Material, whose phosphor is the hue the chrome already wears. */
    static final float TINT_KEEPING = 0.30f;

    /**
     * The period of the lines (or cells) at {@code density}, in whole px: a fraction of a px would
     * draw one line in a few fainter than the rest.
     */
    public static float periodPx(@NonNull PaneRetroStyle style, float density) {
        float dp = style == PaneRetroStyle.TFT ? CELL_DP : LINE_DP;
        return Math.max(LEAST_PERIOD_PX, Math.round(dp * Math.max(0f, density)));
    }

    /** How far {@code style} tints the screen, 0 for none. */
    public static float tintAmount(@NonNull PaneRetroStyle style) {
        if (style.tint()[3] <= 0f) return 0f;
        return style.keepsColour() ? TINT_KEEPING : TINT;
    }

    /** What a pane's glass is multiplied by, RGB, for the tint its picture has; white is nothing to do. */
    public static int glassTint(@NonNull PaneRetroStyle style) {
        float tinted = tintAmount(style);
        if (tinted <= 0f) return 0xFFFFFFFF;
        float[] tint = style.tint();
        int out = 0xFF;
        for (int i = 0; i < 3; i++) out = out << 8 | Math.round(255f * (1f + (tint[i] - 1f) * tinted));
        return out;
    }

    private static float gapDepth(float amount) {
        return Math.min(GAP * amount, MOST_GAP);
    }

    /**
     * One period of the pattern as opaque pixels, {@code period} by {@code period}, row by row:
     * {@code veilAt} at each pixel's middle, or with {@code gapsOnly} the lines alone, in grey. The
     * veil repeats it over the screen, a lookup where the function would be worked out for every
     * pixel of every frame. The period is whole px ({@link #periodPx}), so it repeats exactly.
     */
    @NonNull
    public static int[] tile(@NonNull PaneRetroStyle style, int period, float amount, boolean gapsOnly) {
        int[] out = new int[period * period];
        float[] tint = style.tint();
        float tinted = tintAmount(style);
        boolean grid = style == PaneRetroStyle.TFT;
        for (int y = 0; y < period; y++) {
            for (int x = 0; x < period; x++) {
                double gy = 0.5 - 0.5 * Math.cos(TAU * (y + 0.5) / period);
                double gx = 0.5 - 0.5 * Math.cos(TAU * (x + 0.5) / period);
                double gap = 1.0 - gapDepth(amount)
                    * (grid ? Math.max(Math.pow(gx, 4), Math.pow(gy, 4)) : gy);
                int argb = 0xFF;
                for (int i = 0; i < 3; i++) {
                    double v = gap;
                    if (!gapsOnly) {
                        double lit = 0.5 + 0.5 * Math.cos(TAU * ((x + 0.5) / period - (2 * i + 1) / 6.0));
                        v *= (1.0 - STRIPE * stripes(style) * amount * (1.0 - lit))
                            * (1.0 + (tint[i] - 1.0) * tinted);
                    }
                    argb = argb << 8 | (int) Math.round(255.0 * Math.max(0.0, Math.min(1.0, v)));
                }
                out[y * period + x] = argb;
            }
        }
        return out;
    }

    private static final double TAU = 2.0 * Math.PI;

    /** 1 where the tube has stripes of three phosphors, 0 for a one-colour tube, which has none. */
    public static float stripes(@NonNull PaneRetroStyle style) {
        return style.tint()[3] > 0f && !style.keepsColour() ? 0f : 1f;
    }

    /**
     * The uniforms and functions both programs share. {@code gapAt(q)}, at a point in the veil's own px, is 0 in
     * the middle of a lit row and 1 in the middle of a gap; {@code veilAt(gap, 1 - stripesAt(q.x))} is what the
     * veil multiplies the screen by there. A pane works each out once a pixel, so they are told to it.
     */
    static final String AGSL =
        "uniform float uPeriod;\n"
        // 1 draws the TFT's grid, thin lines both ways, in place of the scanlines.
        + "uniform float uGrid;\n"
        // RetroTuning#amount: how much of every part is drawn.
        + "uniform float uAmount;\n"
        + "uniform float uStripes;\n"
        // The phosphor's colour, and how far it tints the screen (RetroVeil#tintAmount).
        + "uniform float4 uScreenTint;\n"
        + "const float TAU = 6.2831853;\n"
        + "half gapAt(float2 q) {\n"
        + "    half2 g = half2(0.5 - 0.5 * cos(TAU * q / uPeriod));\n"
        + "    half2 thin = g * g * g * g;\n"
        + "    return mix(g.y, max(thin.x, thin.y), half(uGrid));\n"
        + "}\n"
        // Three smooth stripes a third of a period apart, each 1 in its own middle.
        + "half3 stripesAt(float x) {\n"
        + "    return half3(0.5 + 0.5 * cos(TAU * (x / uPeriod - float3(1.0, 3.0, 5.0) / 6.0)));\n"
        + "}\n"
        + "float gapDepth() {\n"
        + "    return min(" + GAP + " * uAmount, " + MOST_GAP + ");\n"
        + "}\n"
        + "half3 veilAt(half gap, half3 unlit) {\n"
        + "    half3 stripe = 1.0 - " + STRIPE + " * half(uStripes * uAmount) * unlit;\n"
        + "    return (1.0 - half(gapDepth()) * gap) * stripe\n"
        + "        * mix(half3(1.0), half3(uScreenTint.rgb), half(uScreenTint.a));\n"
        + "}\n";

    /**
     * What the tint is worked out for behind the window where what stands there cannot be read (a
     * live scene, a Linux app's surface, no stored wallpaper): a mid tone.
     */
    public static final float BEHIND_TONE = 0.30f;

    /** The veil itself: {@link #tile}, which it multiplies the window by, let in by {@code uShare}. */
    public static final String VEIL_AGSL =
        "uniform shader uTile;\n"
        + "uniform float uShare;\n"
        + "half4 main(float2 p) {\n"
        + "    return half4(mix(half3(1.0), uTile.eval(p).rgb, half(uShare)), 1.0);\n"
        + "}\n";

    /**
     * The veil for what stands behind the window (the system's wallpaper, a live scene, the
     * Display's surface), which the window shows through its clear pixels and nothing drawn in it
     * can multiply. Laid under the window's own content ({@code DST_OVER}), before the veil: shade as
     * deep as the gaps and the phosphor's darkest channel, so the rows run on, and the light the
     * other channels keep, taken from {@code uWallpaper}, a stored copy of that picture. With
     * {@code low} the tint's least channel, {@code W * low} comes through the shade and
     * {@code W * (t - low)} is laid, which is {@code W * t}: the wallpaper as the glass beside it
     * shows it, dark or pale. Where the window is opaque it lays nothing.
     */
    public static final String BEHIND_AGSL =
        // {@link #tile}, the lines alone.
        "uniform shader uTile;\n"
        + "uniform float4 uScreenTint;\n"
        + "uniform float uShare;\n"
        // The stored wallpaper, or one flat mid tone, and its aim: screen px = frame px * xy + zw.
        + "uniform shader uWallpaper;\n"
        + "uniform float4 uAim;\n"
        // 1 where uWallpaper is the picture; 0 for the mid tone, whose shade is let up a little,
        // being wrong for a pale one.
        + "uniform float uKnown;\n"
        + "half4 main(float2 p) {\n"
        + "    float3 t = mix(float3(1.0), uScreenTint.rgb, uScreenTint.a);\n"
        + "    float low = min(t.r, min(t.g, t.b));\n"
        + "    float k = low + 0.2 * (1.0 - uKnown) * (max(t.r, max(t.g, t.b)) - low);\n"
        + "    float gap = float(uTile.eval(p).r);\n"
        // The veil multiplies this light too, so it is laid with the veil's tint divided out.
        + "    float3 wall = float3(uWallpaper.eval((p - uAim.zw) / uAim.xy).rgb);\n"
        + "    float3 light = max(t - k, 0.0) * wall / t;\n"
        + "    return half4(half3(light), half(1.0 - k * gap)) * half(uShare);\n"
        + "}\n";
}
