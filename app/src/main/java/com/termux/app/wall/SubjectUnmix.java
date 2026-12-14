package com.termux.app.wall;

import androidx.annotation.NonNull;

/**
 * Takes the old background out of a Layered photo's subject at its edge. A photo's edge pixel is a
 * mix: {@code I = a F + (1 - a) B}, the subject's colour {@code F} over what stood behind it,
 * {@code B}, by the matte's {@code a}. Drawn as it is over anything but {@code B} (the clock, or
 * the background moved by parallax), the edge carries a fringe of the old background. The plate
 * behind the subject ({@code LayeredPhotoPictures#patch}) is that background filled in, so it
 * stands for {@code B}, and the subject is drawn as {@code a F = I - (1 - a) B}, held to
 * {@code 0..a}. At rest over the plate this gives back {@code I} exactly. Where the plate holds
 * nothing (past its edge, or where an edited front kept none of it) the background is taken to be
 * the pixel itself, which gives {@code a I}: the subject as it was drawn before.
 *
 * <p>The live screen does this per pixel in a shader ({@link #AGSL}); glass's composed frame,
 * drawn in software, does it here. One formula, so both agree.</p>
 */
public final class SubjectUnmix {
    private SubjectUnmix() {}

    /**
     * The shader the live screen draws the subject with, on Android 13 and later. Its children are
     * the frame ({@code frame}), the matte as alpha ({@code matte}) and the plate ({@code plate},
     * transparent where it has nothing), all in the coordinates the subject is drawn in. The answer
     * is premultiplied, as a shader's is.
     */
    public static final String AGSL = ""
        + "uniform shader frame;\n"
        + "uniform shader matte;\n"
        + "uniform shader plate;\n"
        + "half4 main(float2 p) {\n"
        + "    half a = matte.eval(p).a;\n"
        + "    if (a <= 0.0) return half4(0.0);\n"
        + "    half3 i = frame.eval(p).rgb;\n"
        + "    half4 b = plate.eval(p);\n"
        + "    half3 behind = b.rgb + (1.0 - b.a) * i;\n"
        + "    return half4(clamp(i - (1.0 - a) * behind, half3(0.0), half3(a)), a);\n"
        + "}\n";

    /**
     * One channel of the premultiplied subject over an opaque plate: {@code image}, {@code plate}
     * and {@code alpha} 0..255. The answer is 0..{@code alpha}.
     */
    public static int premultiplied(int image, int plate, int alpha) {
        return premultiplied(image, plate, 255, alpha);
    }

    /**
     * One channel of the premultiplied subject: {@code image} 0..255, {@code plate} premultiplied
     * by {@code plateAlpha} (0: the plate holds nothing here, and the pixel stands for its own
     * background), {@code alpha} the matte, 0..255. The answer is 0..{@code alpha}.
     */
    public static int premultiplied(int image, int plate, int plateAlpha, int alpha) {
        if (alpha <= 0) return 0;
        float behind = plate + (255 - plateAlpha) * image / 255f;
        int value = Math.round(image - (255 - alpha) * behind / 255f);
        return value < 0 ? 0 : Math.min(value, alpha);
    }

    /**
     * {@code image} (packed ARGB, opaque) turned in place into the subject's own colour, straight
     * (not premultiplied): drawn through the matte afterwards it is {@code a F}. {@code plate} is
     * premultiplied ARGB over the same pixels; {@code alpha} is the matte, one value a pixel,
     * 0..255. A pixel with no matte keeps its colour (nothing of it is drawn). Every array holds
     * at least {@code n} pixels.
     */
    public static void toStraight(@NonNull int[] image, @NonNull int[] plate, @NonNull int[] alpha, int n) {
        if (image.length < n || plate.length < n || alpha.length < n) {
            throw new IllegalArgumentException("pictures shorter than " + n);
        }
        for (int i = 0; i < n; i++) {
            int a = alpha[i];
            if (a <= 0 || a >= 255) continue;
            int c = image[i];
            int b = plate[i];
            int pa = b >>> 24;
            int r = straight(premultiplied((c >> 16) & 0xFF, (b >> 16) & 0xFF, pa, a), a);
            int g = straight(premultiplied((c >> 8) & 0xFF, (b >> 8) & 0xFF, pa, a), a);
            int bl = straight(premultiplied(c & 0xFF, b & 0xFF, pa, a), a);
            image[i] = (c & 0xFF000000) | (r << 16) | (g << 8) | bl;
        }
    }

    private static int straight(int premultiplied, int alpha) {
        return Math.min(255, Math.round(premultiplied * 255f / alpha));
    }
}
