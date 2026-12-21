package com.termux.app.terminal;

import android.graphics.RenderEffect;
import android.graphics.RuntimeShader;
import android.os.Build;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.annotation.RequiresApi;

import com.termux.shared.logger.Logger;

/**
 * The Starfield pane look (API 33+): stars at three depths drawn over a pane's glass as its
 * render effect, under the terminal's text, which is a sibling drawn above the glass. The same
 * function as the bundled Starfield wallpaper ({@code assets/shaders/scenes/starfield/image.glsl}),
 * its layer table taken from {@link StarfieldSky}; where each layer is read follows
 * {@link StarfieldSky#layerPoint}.
 *
 * <p>Over the Starfield wallpaper the glass it is drawn on already holds the wallpaper's stars,
 * blurred; the glass takes that light off the wallpaper frame it samples
 * ({@link StarfieldSky#starlight}, told through {@link StarlessGlass}), before its own rim, tint,
 * veil and grain go over it, so the far and mid layers are drawn once, sharp, the wallpaper's
 * near layer not at all (spec decision 8), and the slab keeps its rim. Only the stored wallpaper
 * frame is ever made starless: a glass showing Live blur's picture
 * ({@link StarlessGlass#showsLivePicture}) leaves the one sky and is drawn as over any other
 * wallpaper.
 *
 * <p>Nothing here moves on its own: {@link RetroEffectBinder} wraps a new effect only when the
 * pane's place, the window's size or the wallpaper's pan moved, so a pane at rest draws nothing.
 */
public final class StarfieldEffect {

    private static final String LOG_TAG = "StarfieldEffect";

    private static String f(float v) {
        return Float.toString(v);
    }

    private static String rgb(float[] c) {
        return "float3(" + String.format(java.util.Locale.ROOT, "%.3f, %.3f, %.3f", c[0], c[1], c[2]) + ")";
    }

    /** One layer's line: sampled at {@code at(q, ...)} plus its seed, then its table row. */
    private static String layerLine(StarfieldSky.Layer l, String wall) {
        return "    s += layer(at(q, anchor, view, " + f(l.pan) + ", " + f(l.ride) + ", " + wall
            + ") + " + f(l.seed) + ", " + f(l.cells) + ", " + f(l.density) + ", " + f(l.size)
            + ", " + f(l.bright) + ", " + f(l.glint) + ");\n";
    }

    static final String AGSL =
        "uniform shader content;\n"
        // The view's top-left in window px, its scale, and the window's size.
        + "uniform float2 uLoc;\n"
        + "uniform float2 uScale;\n"
        + "uniform float2 uRoot;\n"
        // The wallpaper's pan (tlViewOffset) in screens, and 1 over the Starfield wallpaper.
        + "uniform float2 uPan;\n"
        + "uniform float uOneSky;\n"
        // Dave Hoskins' hash without sine (MIT), as the wallpaper's.
        + "float hash21(float2 p) {\n"
        + "    float3 p3 = fract(float3(p.xyx) * 0.1031);\n"
        + "    p3 += dot(p3, p3.yzx + 33.33);\n"
        + "    return fract((p3.x + p3.y) * p3.z);\n"
        + "}\n"
        // One layer, as the wallpaper's: q in screen heights, cells per screen height.
        + "float3 layer(float2 q, float cells, float density, float size, float bright, float glint) {\n"
        + "    float2 g = q * cells;\n"
        + "    float2 cell = floor(g);\n"
        + "    float2 f = fract(g) - 0.5;\n"
        + "    float h = hash21(cell);\n"
        + "    if (h < 1.0 - density) return float3(0.0);\n"
        + "    float2 off = (float2(hash21(cell + 3.1), hash21(cell + 7.7)) - 0.5) * 0.4;\n"
        + "    float r = length(f - off);\n"
        + "    float core = smoothstep(size, 0.0, r);\n"
        + "    float halo = exp(-r * r / (size * size * 2.5)) * 0.30;\n"
        + "    float s = (core + halo) * bright * (0.55 + 0.45 * hash21(cell + 1.3));\n"
        + "    if (glint > 0.0 && h > 1.0 - density * 0.12) {\n"
        + "        float2 a = abs(f - off);\n"
        + "        float spikes = (exp(-a.x * 120.0) * exp(-a.y * 16.0) + exp(-a.y * 120.0) * exp(-a.x * 16.0))\n"
        + "            * smoothstep(0.3, 0.1, r);\n"
        + "        s += spikes * glint;\n"
        + "    }\n"
        + "    float3 tint = mix(float3(0.75, 0.85, 1.0), float3(1.0, 0.85, 0.65), step(0.7, hash21(cell + 9.4)));\n"
        + "    return tint * s;\n"
        + "}\n"
        // Where a layer is read (StarfieldSky#layerPoint): with wall 1 where the wallpaper draws
        // it (its pan), with wall 0 riding its share of the pane's own movement.
        + "float2 at(float2 q, float2 anchor, float2 view, float pan, float ride, float wall) {\n"
        + "    return mix(q - anchor * ride, q + view * pan, wall);\n"
        + "}\n"
        + "half4 main(float2 p) {\n"
        + "    half4 c = content.eval(p);\n"
        + "    float a = float(c.a);\n"
        + "    float hgt = max(uRoot.y, 1.0);\n"
        // This pixel and the pane's top-left in the wallpaper's sky: screen heights, y up.
        + "    float2 w = uLoc + p * uScale;\n"
        + "    float2 q = float2(w.x, uRoot.y - w.y) / hgt;\n"
        + "    float2 anchor = float2(uLoc.x, uRoot.y - uLoc.y) / hgt;\n"
        + "    float2 view = uPan * float2(uRoot.x / hgt, -1.0);\n"
        + "    float3 sky = mix(" + rgb(StarfieldSky.SKY_BOTTOM) + ", " + rgb(StarfieldSky.SKY_TOP)
        + ", q.y);\n"
        // Over the Starfield the glass is that sky, its own stars already taken off the frame it
        // sampled (StarlessGlass); in the pane's own sky a faint night goes over it.
        + "    float3 g = float3(c.rgb);\n"
        + "    float3 col = mix(g, sky * a, " + f(StarfieldSky.NIGHT_TINT) + " * (1.0 - uOneSky));\n"
        + "    float3 s = float3(0.0);\n"
        + layerLine(StarfieldSky.FAR, StarfieldSky.FAR.inWallpaperSky ? "uOneSky" : "0.0")
        + layerLine(StarfieldSky.MID, StarfieldSky.MID.inWallpaperSky ? "uOneSky" : "0.0")
        + layerLine(StarfieldSky.NEAR, StarfieldSky.NEAR.inWallpaperSky ? "uOneSky" : "0.0")
        // Only where the glass is: its corners stay cut.
        + "    col = clamp(col + s * a, 0.0, a);\n"
        + "    return half4(half3(col), c.a);\n"
        + "}\n";

    /**
     * A glass the Starfield is drawn over that samples the wallpaper itself: told whether the
     * one sky is on, so it takes the wallpaper's starlight off what it samples, under its own
     * rim and dressing ({@link StarfieldSky#starlight}).
     */
    public interface StarlessGlass {
        void setStarlessSky(boolean on);

        /**
         * Whether the glass shows Live blur's picture of what is beneath it rather than the
         * stored wallpaper frame. That picture holds more than the wallpaper (pages, panes,
         * widgets), so the starlight rule never runs on it: such a pane leaves the one sky and
         * draws its own three layers, as over any other wallpaper (spec decision 9). Read by
         * {@link RetroEffectBinder} before each frame; a glass whose answer changes between
         * those reads asks for one more frame.
         */
        boolean showsLivePicture();
    }

    /** The compiled program (a {@code RuntimeShader}), kept as Object off API 33. */
    @Nullable private Object mShader;
    private boolean mFailed;

    /**
     * The effect for one pane drawn from {@code place}, or null for none (unsupported phone, or a
     * shader that failed to compile, which is not tried again).
     */
    @Nullable
    public RenderEffect effectFor(@NonNull StarfieldSky.Place place) {
        if (!PaneRetroEffect.available() || mFailed) return null;
        android.os.Trace.beginSection("Effect.starfield.build");
        try {
            return Api33.build(this, place);
        } catch (RuntimeException e) {
            mFailed = true;
            Logger.logError(LOG_TAG, "starfield shader failed, effect disabled: " + e);
            return null;
        } finally {
            android.os.Trace.endSection();
        }
    }

    @RequiresApi(Build.VERSION_CODES.TIRAMISU)
    private static final class Api33 {
        static RenderEffect build(@NonNull StarfieldEffect owner, @NonNull StarfieldSky.Place u) {
            if (owner.mShader == null) owner.mShader = new RuntimeShader(AGSL);
            RuntimeShader shader = (RuntimeShader) owner.mShader;
            shader.setFloatUniform("uLoc", u.windowX, u.windowY);
            shader.setFloatUniform("uScale", u.scaleX, u.scaleY);
            shader.setFloatUniform("uRoot", u.rootWidth, u.rootHeight);
            shader.setFloatUniform("uPan", u.panX, u.panY);
            shader.setFloatUniform("uOneSky", u.oneSky);
            // The effect keeps the uniforms it was made with; the next write starts a new copy.
            return RenderEffect.createRuntimeShaderEffect(shader, "content");
        }
    }
}
