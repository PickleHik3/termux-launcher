package com.termux.app.terminal;

import android.graphics.RenderEffect;
import android.graphics.RuntimeShader;
import android.os.Build;

import androidx.annotation.ChecksSdkIntAtLeast;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.annotation.RequiresApi;

import com.termux.shared.logger.Logger;

/**
 * The terminal effect on one pane (API 33+): the CRT's bend, glow and phosphor, or the TFT's
 * cells, drawn through the pane's content as its render effect.
 *
 * <p>The content is text over nothing: the pane's glass and its tint are drawn by the frame round
 * it. So the picture bends over glass that does not, a corner the bend empties shows that same
 * glass, and what shades the picture has to shade the glass under it too, which a render effect
 * does by laying black over it (its alpha). Text shaded alone would sink into the glass.
 *
 * <p>The scanlines, the stripes and the tint ({@link RetroVeil}) are drawn here for a pane
 * ({@code uVeil} 0), a bright glyph keeping its rows (its beam fills the gap). A sample's tile has
 * the veil laid over all of it instead ({@code uVeil} 1), and each pixel is put out already divided
 * by what the veil will take there.
 *
 * <p>Each owner ({@link RetroEffectBinder}) holds one instance, which compiles its look's program once and
 * only re-writes uniforms (and re-wraps the effect) when what it draws moved.
 */
public final class PaneRetroEffect {

    private static final String LOG_TAG = "PaneRetroEffect";

    /** How far the picture's corners darken, as designed; a light ground takes half. */
    static final float VIGNETTE = 0.12f;

    /** The red and blue images' distance apart at the picture's edge, in px; none at its centre. */
    static final float FRINGE_PX = 0.45f;

    /** At uDim 1, the share of saturation and of brightness the picture loses. */
    static final float DIM_SATURATION = 0.20f;
    static final float DIM_BRIGHTNESS = 0.10f;

    /** The 1 px unsharp mask that gives a stem the bend splits over two pixels its weight back. */
    static final float SHARPEN = 0.18f;

    /** The glow: how far its four taps stand off, where a pixel starts to bloom, and its weight. */
    static final float GLOW_DP = 1.7f;
    static final float GLOW_FLOOR = 0.38f;
    static final float GLOW_WEIGHT = 0.26f;

    /**
     * The gap between two rows at a dark pixel and at a bright one, whose beam spills into it; and
     * the brightness (of the strongest channel, so a pure blue counts as lit) between the two.
     */
    static final float GAP_DARK = 0.28f;
    static final float GAP_BRIGHT = 0.11f;
    static final float BRIGHT_FROM = 0.25f;
    static final float BRIGHT_TO = 0.85f;
    /** On a one-colour tube, what is left of a dark ink's brightness on a light ground. */
    static final float INK_TONE = 0.70f;
    /** The most a gap ever darkens the picture, whatever the Strength. */
    static final float MOST_GAP = 0.60f;
    /** The phosphor stripes in the picture, for a dark pixel; a bright one shows a third of them. */
    static final float STRIPE = 0.07f;

    /** What both programs share: the card, and what becomes of a pixel once its colour is read. */
    private static final String SHARED =
        "uniform shader content;\n"
        + RetroVeil.AGSL
        // This view's 0 in the veil's px, inside one period, and a px of this view in the veil's:
        // every line is one line of the screen, whichever pane it crosses.
        + "uniform float2 uOrigin;\n"
        + "uniform float2 uScale;\n"
        // How much of the veil is laid over the picture: 0 for a pane, 1 for a sample's tile.
        + "uniform float uVeil;\n"
        // The card, left/top/right/bottom, and its corners' radius.
        + "uniform float4 uCard;\n"
        + "uniform float uRadius;\n"
        // 1 on a light ground, whose text is ink: ink does not glow and takes no light back, it
        // darkens with the ground behind it, so it reads as well as it did without the effect.
        + "uniform float uInk;\n"
        // The phosphor and how strongly the picture takes it; with uTintKeep 1 a pixel that has a
        // colour of its own keeps it (PaneRetroStyle#keepsColour).
        + "uniform float4 uTint;\n"
        + "uniform float uTintKeep;\n"
        // 0..1: an unfocused pane.
        + "uniform float uDim;\n"
        // What the ambient flicker (PaneAmbient) leaves of the light now, 1 for all.
        + "uniform float uLight;\n"
        + "const half3 LUMA = half3(0.299, 0.587, 0.114);\n"
        // The card's own rounded corners: a view's outline clip does not reach what its own
        // render effect puts out.
        + "float cardMask(float2 p) {\n"
        + "    float2 h = (uCard.zw - uCard.xy) * 0.5;\n"
        + "    float2 q = abs(p - uCard.xy - h) - (h - uRadius);\n"
        + "    float d = length(max(q, float2(0.0))) + min(max(q.x, q.y), 0.0) - uRadius;\n"
        + "    return clamp(0.5 - d, 0.0, 1.0);\n"
        + "}\n"
        // How much of the glass under the picture is left: it takes the vignette, and the lines
        // where no veil lays them.
        + "half under(half gap, half vig) {\n"
        + "    return vig * mix(1.0 - half(gapDepth()) * gap, 1.0, half(uVeil));\n"
        + "}\n"
        // The picture's colour rgb at q, a point of the screen in the veil's px, through the
        // phosphor and between the lines.
        + "half3 shown(half3 rgb, float2 q, half gapHere, half vig) {\n"
        // The phosphor glows by the strongest channel as much as by luma, so blue and red text
        // are not the faint ones on a one-colour tube.
        + "    half mx = max(rgb.r, max(rgb.g, rgb.b));\n"
        + "    half sat = (mx - min(rgb.r, min(rgb.g, rgb.b))) / max(mx, 0.001);\n"
        + "    half ink = dot(rgb, LUMA);\n"
        + "    half lit = mix(ink, mx, 0.5);\n"
        + "    half tw = half(uTint.a) * (1.0 - half(uTintKeep) * smoothstep(0.15, 0.5, sat));\n"
        + "    half inked = ink * mix(" + INK_TONE + ", 1.0, smoothstep(0.4, 0.8, ink));\n"
        + "    rgb = mix(rgb, mix(lit * 1.25, inked, half(uInk)) * half3(uTint.rgb), tw) * half(uLight);\n"
        + "    rgb = mix(rgb, half3(dot(rgb, LUMA)), " + DIM_SATURATION + " * half(uDim))\n"
        + "        * (1.0 - " + DIM_BRIGHTNESS + " * half(uDim));\n"
        // What this pixel should be multiplied by, and what the veil will multiply it by.
        + "    half bright = smoothstep(" + BRIGHT_FROM + ", " + BRIGHT_TO + ", mx);\n"
        + "    half amount = half(uAmount);\n"
        + "    half gap = min(mix(" + GAP_DARK + ", " + GAP_BRIGHT + ", bright) * amount, "
        + MOST_GAP + ");\n"
        + "    half3 stripes = 1.0 - stripesAt(q.x);\n"
        + "    half3 want = (1.0 - gap * gapHere) * (1.0 - " + STRIPE
        + " * half(uStripes) * amount * (1.0 - 0.7 * bright) * stripes);\n"
        // The light the gaps take from anything lit is put back into its rows, so mid-tone text
        // is as bright on the whole as it was without the effect.
        + "    want *= 1.0 + smoothstep(0.08, 0.35, mx) * gap * 0.5 / (1.0 - gap * 0.5);\n"
        + "    half3 screen = veilAt(gapHere, stripes);\n"
        + "    want = mix(want, screen, half(uInk));\n"
        + "    return clamp(rgb * want * vig / mix(half3(1.0), screen, half(uVeil)), 0.0, 1.0);\n"
        + "}\n"
        // The pixel put out, the glass it stands on shaded under it.
        + "half4 laid(half3 rgb, half a, half gapHere, half vig) {\n"
        + "    a = 1.0 - (1.0 - a) * under(gapHere, vig);\n"
        + "    return half4(rgb, max(a, max(rgb.r, max(rgb.g, rgb.b))));\n"
        + "}\n";

    /** The TFT's: its picture is flat and has no beam, so no pixel looks at another. */
    static final String TFT_AGSL = SHARED
        + "half4 main(float2 p) {\n"
        + "    float m = cardMask(p);\n"
        + "    if (m <= 0.0) return half4(0.0);\n"
        + "    float2 in2 = min(p - uCard.xy, uCard.zw - p) + 0.5;\n"
        + "    half pic = half(clamp(min(in2.x, in2.y), 0.0, 1.0));\n"
        + "    float2 lo = uCard.xy + 0.5;\n"
        + "    half4 col = content.eval(clamp(p, lo, max(uCard.zw - 0.5, lo)));\n"
        + "    float2 q = p * uScale + uOrigin;\n"
        + "    half gapHere = gapAt(q);\n"
        + "    half3 rgb = col.rgb;\n"
        // Most of a terminal is empty: nothing there to colour, only the glass to shade.
        + "    if (max(rgb.r, max(rgb.g, rgb.b)) > 0.0) rgb = shown(rgb, q, gapHere, 1.0) * pic;\n"
        + "    return laid(rgb, col.a * pic, gapHere, 1.0) * half(m);\n"
        + "}\n";

    /** The CRT family's. */
    static final String CRT_AGSL = SHARED
        + "uniform float uDensity;\n"
        // The rect the bend is worked out over (the card as laid out: a travel that shortens it
        // cuts the picture off).
        + "uniform float4 uBendBox;\n"
        + "uniform float2 uBend;\n"
        + "uniform float uVignette;\n"
        // 1 blends neighbouring pixels sideways like a video cable (Composite signal).
        + "uniform float uComposite;\n"
        // The live screen event (PaneScreenEvent): kind id (0 none, 1 bell tear, 2 power on,
        // 3 power off, 4 focus wobble, 5 death snow, 6 ambient tear), progress, and a random.
        + "uniform float uEvent;\n"
        + "uniform float uEventT;\n"
        + "uniform float uSeed;\n"
        + "half4 main(float2 p) {\n"
        + "    float m = cardMask(p);\n"
        + "    if (m <= 0.0) return half4(0.0);\n"
        + "    float2 size = max(uBendBox.zw - uBendBox.xy, float2(1.0));\n"
        + "    float2 c = (p - uBendBox.xy) / size * 2.0 - 1.0;\n"
        + "    float r2 = dot(c, c);\n"
        // ScreenBend#source.
        + "    float2 w = c * (1.0 + uBend * r2) / (1.0 + uBend);\n"
        + "    float2 at = (w * 0.5 + 0.5) * size + uBendBox.xy;\n"
        // Past the picture's bowed edge there is no picture, only the pane's glass.
        + "    float2 in2 = min(at - uCard.xy, uCard.zw - at) + 0.5;\n"
        + "    half pic = half(clamp(min(in2.x, in2.y), 0.0, 1.0));\n"
        + "    float2 lo = uCard.xy + 0.5;\n"
        + "    float2 hi = max(uCard.zw - 0.5, lo);\n"
        + "    float tall = max(uCard.w - uCard.y, 1.0);\n"
        + "    float cy = (uCard.y + uCard.w) * 0.5;\n"
        + "    float split = 0.0;\n"
        // Bell tear: one band of rows shifted sideways and split red/blue, both fading out; the
        // ambient tear (6) is the same band at half the shift.
        + "    if ((uEvent > 0.5 && uEvent < 1.5) || uEvent > 5.5) {\n"
        + "        float amb = uEvent > 5.5 ? 1.0 : 0.0;\n"
        + "        float bandH = 13.5 * uDensity;\n"
        + "        float bandY = uCard.y + fract(uSeed * 7.13) * max(tall - bandH, 0.0);\n"
        + "        float inBand = step(bandY, p.y) * step(p.y, bandY + bandH) * (1.0 - uEventT);\n"
        + "        at.x += inBand * (uSeed < 0.5 ? -1.0 : 1.0) * mix(6.0, 3.0, amb) * uDensity;\n"
        + "        split = inBand * mix(1.5, 1.0, amb);\n"
        + "    }\n"
        // Focus wobble: a damped sideways shear, nothing on the centre row, full at the edges.
        + "    if (uEvent > 3.5 && uEvent < 4.5) {\n"
        + "        float d = clamp(abs(p.y - cy) / (tall * 0.5), 0.0, 1.0);\n"
        + "        at.x += 4.0 * uDensity * sin(TAU * 3.0 * uEventT) * (1.0 - uEventT) * d;\n"
        + "    }\n"
        + "    at = clamp(at, lo, hi);\n"
        + "    half4 col = content.eval(at);\n"
        + "    half a = col.a;\n"
        // Light round what is bright, over the glass too: it fills what is not lit yet. Ink has none.
        + "    float2 g = float2(1.0, 0.8) * " + GLOW_DP + " * uDensity;\n"
        + "    half3 round = content.eval(clamp(at - g, lo, hi)).rgb\n"
        + "        + content.eval(clamp(at + float2(-g.x, g.y), lo, hi)).rgb\n"
        + "        + content.eval(clamp(at + g, lo, hi)).rgb\n"
        + "        + content.eval(clamp(at + float2(g.x, -g.y), lo, hi)).rgb;\n"
        + "    half3 glow = max(round * 0.25 - " + GLOW_FLOOR + ", 0.0)\n"
        + "        * (" + GLOW_WEIGHT + " / (1.0 - " + GLOW_FLOOR + ") * half(uAmount) * (1.0 - half(uInk)));\n"
        + "    float2 q = p * uScale + uOrigin;\n"
        + "    half gapHere = gapAt(q);\n"
        + "    half vig = half(1.0 - uVignette * pow(clamp(r2 * 0.5, 0.0, 1.0), 1.4));\n"
        // Most of a terminal is empty glass that no glow reaches: it is only shaded, and leaves here,
        // before the reads round a glyph. Snow and the power line (events 2, 3 and 5) lie over it too.
        + "    if (a + max(glow.r, max(glow.g, glow.b)) <= 0.0 && uEvent < 1.5)\n"
        + "        return half4(half3(0.0), 1.0 - under(gapHere, vig)) * half(m);\n"
        // Red and blue land a little outward and inward along the bend's radius.
        + "    float2 fringe = w * " + FRINGE_PX + " * uAmount + float2(split, 0.0);\n"
        + "    half3 rgb = half3(content.eval(clamp(at + fringe, lo, hi)).r, col.g,\n"
        + "        content.eval(clamp(at - fringe, lo, hi)).b);\n"
        + "    half3 beside = content.eval(clamp(at - float2(1.0, 0.0), lo, hi)).rgb\n"
        + "        + content.eval(clamp(at + float2(1.0, 0.0), lo, hi)).rgb;\n"
        + "    half3 near = beside\n"
        + "        + content.eval(clamp(at + float2(0.0, 1.0), lo, hi)).rgb\n"
        + "        + content.eval(clamp(at - float2(0.0, 1.0), lo, hi)).rgb;\n"
        // Nothing to sharpen where nothing bends: those samples are exact and would only ring.
        + "    half k = " + SHARPEN + " * half(step(0.0001, uBend.x) * (1.0 - uComposite));\n"
        + "    half3 sharp = clamp(rgb * (1.0 + 4.0 * k) - k * near, 0.0, a);\n"
        // The cable: luma over three pixels, colour over five, so a dither fuses into its shade.
        + "    half3 wide = (rgb + beside + 0.5 * round) * 0.2;\n"
        + "    half yc = dot(0.25 * beside + 0.5 * rgb, LUMA);\n"
        + "    half3 cable = clamp(half3(yc) + wide - half3(dot(wide, LUMA)), 0.0, a);\n"
        + "    rgb = mix(sharp, cable, half(uComposite));\n"
        + "    rgb += glow * (1.0 - rgb);\n"
        + "    rgb = shown(rgb, q, gapHere, vig) * pic;\n"
        + "    half4 o = laid(rgb, a * pic, gapHere, vig);\n"
        + "    if (uEvent < 1.5) return o * half(m);\n"
        + "    rgb = o.rgb;\n"
        + "    a = o.a;\n"
        // Death snow: grey grains, new every frame, over the glass as over the text.
        + "    if (uEvent > 4.5 && uEvent < 5.5) {\n"
        + "        float2 grain = floor(p / 1.5) + float2(uSeed * 97.0, floor(uEventT * 18.0) * 13.0);\n"
        + "        float n = fract(sin(dot(grain, float2(12.9898, 78.233))) * 43758.5453);\n"
        + "        half in5 = half(smoothstep(0.0, 0.2, uEventT)) * pic;\n"
        + "        rgb = mix(rgb, half3(half(n)), in5);\n"
        + "        a = mix(a, 1.0, in5);\n"
        + "    }\n"
        // Power on: a bright line at the centre, held while the pane slides in, opening to the whole
        // picture as it lands; power off: the picture squashes into that line, which then fades. The
        // screen round it is black both ways, not the pane's glass, which comes with the picture.
        + "    if (uEvent > 1.5 && uEvent < 3.5) {\n"
        + "        float off = step(2.5, uEvent);\n"
        + "        float open = mix(smoothstep(0.25, 0.85, uEventT), 1.0 - smoothstep(0.0, 0.7, uEventT), off);\n"
        + "        float fade = 1.0 - off * smoothstep(0.7, 1.0, uEventT);\n"
        + "        float from = abs(p.y - cy);\n"
        + "        float lineH = 2.0 * uDensity;\n"
        + "        float halfH = max(tall * 0.5 * open, lineH * 0.5);\n"
        + "        float seen = 1.0 - smoothstep(halfH - 0.5, halfH + 0.5, from);\n"
        + "        float line = (1.0 - smoothstep(0.0, lineH, from)) * (1.0 - open);\n"
        + "        rgb = half3(clamp(float3(rgb) * mix(1.6, 1.0, open) * seen + line, 0.0, 1.0) * fade);\n"
        + "        a = half(1.0 - seen * open * (1.0 - float(a)));\n"
        + "        a = max(a, max(rgb.r, max(rgb.g, rgb.b)));\n"
        + "    }\n"
        + "    return half4(rgb, a) * half(m);\n"
        + "}\n";

    private Program mProgram;
    private boolean mFailed;

    /** True on phones that run an AGSL shader at all. */
    @ChecksSdkIntAtLeast(api = Build.VERSION_CODES.TIRAMISU)
    public static boolean available() {
        return Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU;
    }

    /**
     * The effect for {@code style} drawn with {@code uniforms}, or null for no effect (NONE,
     * unsupported phone, empty size, or a shader that failed to compile).
     */
    @Nullable
    public RenderEffect effectFor(@NonNull PaneRetroStyle style, @NonNull RetroUniforms uniforms) {
        if (style == PaneRetroStyle.NONE || !available() || mFailed
            || uniforms.width <= 0f || uniforms.height <= 0f)
            return null;
        android.os.Trace.beginSection("Effect.retro.build");
        try {
            boolean tube = style.usesCrt();
            if (mProgram == null || mProgram.mTube != tube) mProgram = new Program(tube);
            return mProgram.build(style, uniforms);
        } catch (RuntimeException e) {
            mFailed = true;
            Logger.logError(LOG_TAG, "retro shader failed, effect disabled: " + e);
            return null;
        } finally {
            android.os.Trace.endSection();
        }
    }

    @RequiresApi(Build.VERSION_CODES.TIRAMISU)
    private static final class Program {
        private final boolean mTube;
        private final RuntimeShader mShader;

        Program(boolean tube) {
            mTube = tube;
            mShader = new RuntimeShader(tube ? CRT_AGSL : TFT_AGSL);
        }

        RenderEffect build(PaneRetroStyle style, RetroUniforms u) {
            RuntimeShader shader = mShader;
            float[] tint = style.tint();
            shader.setFloatUniform("uOrigin", u.phaseX, u.phaseY);
            shader.setFloatUniform("uScale", u.scaleX, u.scaleY);
            shader.setFloatUniform("uVeil", u.veil);
            shader.setFloatUniform("uCard", u.cardLeft, u.cardTop, u.cardRight, u.cardBottom);
            shader.setFloatUniform("uRadius", u.radius);
            shader.setFloatUniform("uInk", u.lightGround);
            shader.setFloatUniform("uTint", tint[0], tint[1], tint[2], tint[3]);
            shader.setFloatUniform("uTintKeep", style.keepsColour() ? 1f : 0f);
            shader.setFloatUniform("uDim", u.dim);
            shader.setFloatUniform("uLight", light(u.flicker, u.time));
            writeScreen(shader, style, u.period, u.amount);
            if (mTube) writeTube(shader, u);
            // The effect keeps the uniforms it was made with; the next write starts a new copy.
            return RenderEffect.createRuntimeShaderEffect(shader, "content");
        }

        private static void writeTube(@NonNull RuntimeShader shader, @NonNull RetroUniforms u) {
            shader.setFloatUniform("uDensity", u.density);
            shader.setFloatUniform("uBendBox", u.cardLeft, u.cardTop, u.cardRight, u.bendBottom);
            float w = u.cardRight - u.cardLeft;
            float h = u.bendBottom - u.cardTop;
            shader.setFloatUniform("uBend", ScreenBend.along(u.bend, Math.min(w, h), w),
                ScreenBend.along(u.bend, Math.min(w, h), h));
            shader.setFloatUniform("uVignette", u.cornersEndInALine() ? 0f
                : VIGNETTE * u.amount * (u.lightGround > 0f ? 0.5f : 1f));
            shader.setFloatUniform("uComposite", u.composite);
            shader.setFloatUniform("uEvent", u.event);
            shader.setFloatUniform("uEventT", u.eventT);
            shader.setFloatUniform("uSeed", u.seed);
        }
    }

    /** What the ambient flicker of depth {@code flicker} leaves of the light at {@code seconds}: two slow waves. */
    private static float light(float flicker, float seconds) {
        double turn = 2.0 * Math.PI * seconds;
        double wave = Math.sin(turn * 1.3) * 0.6 + Math.sin(turn * 0.37 + 1.7) * 0.4;
        return (float) (1.0 - flicker * (0.5 + 0.5 * wave));
    }

    /** The uniforms {@link RetroVeil#AGSL} declares. */
    @RequiresApi(Build.VERSION_CODES.TIRAMISU)
    private static void writeScreen(@NonNull RuntimeShader shader, @NonNull PaneRetroStyle style,
                                   float periodPx, float amount) {
        float[] tint = style.tint();
        shader.setFloatUniform("uPeriod", periodPx);
        shader.setFloatUniform("uGrid", style == PaneRetroStyle.TFT ? 1f : 0f);
        shader.setFloatUniform("uAmount", amount);
        shader.setFloatUniform("uStripes", RetroVeil.stripes(style));
        shader.setFloatUniform("uScreenTint", tint[0], tint[1], tint[2], RetroVeil.tintAmount(style));
    }
}
