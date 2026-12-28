package com.termux.app.terminal;

import android.graphics.RenderEffect;
import android.graphics.RuntimeShader;
import android.os.Build;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.annotation.RequiresApi;

import com.termux.shared.logger.Logger;

/**
 * The Starfield pane look (API 33+): stars at three depths in a pane's glass, under the terminal's
 * text, as the pane's render effect. The pane's content is text over nothing, so the stars go
 * wherever the text leaves the glass showing: light laid over it, with a faint night under them.
 * The same function as the bundled Starfield wallpaper
 * ({@code assets/shaders/scenes/starfield/image.glsl}), its layer table taken from
 * {@link StarfieldSky}, which also says where each layer is read ({@link StarfieldSky#layerPoint}).
 *
 * <p>Over the Starfield wallpaper the far and mid layers sit where the wallpaper draws them (spec
 * decision 8): sharp over that sky's own blurred light in the glass.
 *
 * <p>Nothing here moves on its own: {@link RetroEffectBinder} wraps a new effect only when the
 * pane's place, the window's size or the wallpaper's pan moved, so a pane at rest draws nothing.
 */
public final class StarfieldEffect {

    private static final String LOG_TAG = "StarfieldEffect";

    /** The sky's fade where the pane's ground goes on past it ({@link RetroUniforms#runsPast}). */
    private static final float FADE_DP = 32f;

    private static String f(float v) {
        return Float.toString(v);
    }

    private static String rgb(float[] c) {
        return "float3(" + String.format(java.util.Locale.ROOT, "%.3f, %.3f, %.3f", c[0], c[1], c[2]) + ")";
    }

    /** One layer's line: sampled at {@code q} from where the layer starts, then its table row. */
    private static String layerLine(StarfieldSky.Layer l, String start) {
        return "    s += layer(q + " + start + ", " + f(l.cells) + ", " + f(l.density) + ", " + f(l.size)
            + ", " + f(l.bright) + ", " + f(l.glint) + ");\n";
    }

    static final String AGSL =
        "uniform shader content;\n"
        // The view's top-left in window px, its scale, and the window's size.
        + "uniform float2 uLoc;\n"
        + "uniform float2 uScale;\n"
        + "uniform float2 uRoot;\n"
        // Where each layer is read at the sky's origin (StarfieldSky#layerPoint).
        + "uniform float2 uFar;\n"
        + "uniform float2 uMid;\n"
        + "uniform float2 uNear;\n"
        // How much of the night lies under the stars: none over the Starfield wallpaper.
        + "uniform float uNight;\n"
        // The pane's card, its corners' radius, and how much of the look is drawn.
        + "uniform float4 uCard;\n"
        + "uniform float uRadius;\n"
        + "uniform float uAmount;\n"
        // How far in from the left, the top, the right and the bottom the sky fades out, in px; 0
        // for an edge it is cut at.
        + "uniform float4 uFade;\n"
        // Named, so that layer() holds only the numbers the wallpaper's own has.
        // How many of a star's core radii its light reaches: past it the halo is under a thousandth.
        + "const float REACH = 3.8;\n"
        // The same for a glint, which is as wide as a star of this core.
        + "const float GLINT = 0.08;\n"
        + "const float3 DARK = float3(0.0);\n"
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
        + "    if (r > max(size, glint * GLINT) * REACH) return DARK;\n"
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
        + "half4 main(float2 p) {\n"
        + "    half4 c = content.eval(p);\n"
        + "    float a = float(c.a);\n"
        + "    float hgt = max(uRoot.y, 1.0);\n"
        // This pixel in the wallpaper's sky: screen heights, y up.
        + "    float2 w = uLoc + p * uScale;\n"
        + "    float2 q = float2(w.x, uRoot.y - w.y) / hgt;\n"
        + "    float3 sky = mix(" + rgb(StarfieldSky.SKY_BOTTOM) + ", " + rgb(StarfieldSky.SKY_TOP)
        + ", q.y);\n"
        + "    float3 s = float3(0.0);\n"
        + layerLine(StarfieldSky.FAR, "uFar")
        + layerLine(StarfieldSky.MID, "uMid")
        + layerLine(StarfieldSky.NEAR, "uNear")
        + "    float4 from = float4(p - uCard.xy, uCard.zw - p);\n"
        + "    float4 in4 = clamp(from / max(uFade, float4(0.001)), 0.0, 1.0);\n"
        + "    in4 *= in4 * (3.0 - 2.0 * in4);\n"
        + "    float shown = in4.x * in4.y * in4.z * in4.w;\n"
        // Under the text: what it leaves of the glass takes the night (in the pane's own sky) and
        // the stars' light.
        + "    float open = (1.0 - a) * shown;\n"
        + "    float night = uNight * open;\n"
        + "    float3 col = clamp(float3(c.rgb) + sky * night + s * uAmount * open, 0.0, 1.0);\n"
        + "    a = max(a + night, max(col.r, max(col.g, col.b)));\n"
        // The card's own corners: a view's outline clip does not reach its render effect.
        + "    float2 h = (uCard.zw - uCard.xy) * 0.5;\n"
        + "    float2 d = abs(p - uCard.xy - h) - (h - uRadius);\n"
        + "    float edge = length(max(d, float2(0.0))) + min(max(d.x, d.y), 0.0) - uRadius;\n"
        + "    return half4(half3(col), half(a)) * half(clamp(0.5 - edge, 0.0, 1.0));\n"
        + "}\n";

    /** The compiled program (a {@code RuntimeShader}), kept as Object off API 33. */
    @Nullable private Object mShader;
    private boolean mFailed;

    /**
     * The effect for one pane drawn from {@code place}, cut to {@code pane}'s card, or null for
     * none (unsupported phone, or a shader that failed to compile, which is not tried again).
     */
    @Nullable
    public RenderEffect effectFor(@NonNull StarfieldSky.Place place, @NonNull RetroUniforms pane) {
        if (!PaneRetroEffect.available() || mFailed) return null;
        android.os.Trace.beginSection("Effect.starfield.build");
        try {
            return Api33.build(this, place, pane);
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
        static RenderEffect build(@NonNull StarfieldEffect owner, @NonNull StarfieldSky.Place u,
                                  @NonNull RetroUniforms pane) {
            if (owner.mShader == null) owner.mShader = new RuntimeShader(AGSL);
            RuntimeShader shader = (RuntimeShader) owner.mShader;
            shader.setFloatUniform("uLoc", u.windowX, u.windowY);
            shader.setFloatUniform("uScale", u.scaleX, u.scaleY);
            shader.setFloatUniform("uRoot", u.rootWidth, u.rootHeight);
            start(shader, "uFar", StarfieldSky.FAR, u);
            start(shader, "uMid", StarfieldSky.MID, u);
            start(shader, "uNear", StarfieldSky.NEAR, u);
            shader.setFloatUniform("uNight",
                StarfieldSky.NIGHT_TINT * Math.min(pane.amount, 1f) * (1f - u.oneSky));
            shader.setFloatUniform("uCard", pane.cardLeft, pane.cardTop, pane.cardRight, pane.cardBottom);
            shader.setFloatUniform("uRadius", pane.radius);
            shader.setFloatUniform("uAmount", pane.amount);
            float fade = FADE_DP * pane.density;
            shader.setFloatUniform("uFade", pane.openLeft * fade, pane.openTop * fade,
                pane.openRight * fade, pane.openBottom * fade);
            // The effect keeps the uniforms it was made with; the next write starts a new copy.
            return RenderEffect.createRuntimeShaderEffect(shader, "content");
        }

        private static void start(@NonNull RuntimeShader shader, @NonNull String name,
                                  @NonNull StarfieldSky.Layer layer, @NonNull StarfieldSky.Place u) {
            float[] at = new float[2];
            u.layerStart(layer, at);
            shader.setFloatUniform(name, at[0], at[1]);
        }
    }
}
