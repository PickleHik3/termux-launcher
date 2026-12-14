package com.termux.app.wall;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

/**
 * What a shader wallpaper is told about the view (ADR 0047), pure and tested beside
 * {@link WallVideo}: the view's offset from the home view in screens ({@code tlViewOffset}) and,
 * for a shader with a photo, the home view's rectangle inside the photo ({@code tlPhotoHome}).
 *
 * <p>The rectangle is {@code {u0, v0, u1, v1}} in the photo's own texture space, the one
 * {@code texture(iChannel0, uv)} reads: origin bottom-left, 0..1 over the whole photo. A photo
 * framed under the framing step has the home view it was framed with; one set before that has the
 * centre cover of the whole photo for the screen, the fit a photo wallpaper starts on.</p>
 */
public final class WallShaderView {

    private WallShaderView() {}

    /**
     * The view's offset from the home view in screens: the anchored pan
     * ({@link WallCanvas#anchoredPanPx}) over the screen's width. Zero for a screen with no width.
     */
    public static float offsetScreens(float panPx, int screenWidthPx) {
        return screenWidthPx > 0 ? panPx / screenWidthPx : 0f;
    }

    /**
     * The home view as fractions of a photo kept whole ({@code {left, top, right, bottom}}, origin
     * top-left), from a framing record's home view in the photo's pixels. False when it is not a
     * rectangle inside a photo of that size.
     */
    public static boolean homeFractionsInto(int photoWidth, int photoHeight, @NonNull int[] home,
                                            @NonNull float[] out) {
        if (photoWidth <= 0 || photoHeight <= 0) return false;
        out[WallCanvas.LEFT] = clamp01((float) home[WallCanvas.LEFT] / photoWidth);
        out[WallCanvas.TOP] = clamp01((float) home[WallCanvas.TOP] / photoHeight);
        out[WallCanvas.RIGHT] = clamp01((float) home[WallCanvas.RIGHT] / photoWidth);
        out[WallCanvas.BOTTOM] = clamp01((float) home[WallCanvas.BOTTOM] / photoHeight);
        return out[WallCanvas.RIGHT] > out[WallCanvas.LEFT] && out[WallCanvas.BOTTOM] > out[WallCanvas.TOP];
    }

    /**
     * The {@code tlPhotoHome} value: {@code fractions} (the home view as fractions of the photo,
     * top-left origin) as the shader's {@code {u0, v0, u1, v1}}; with none, the centre cover of the
     * whole photo for a {@code targetWidth x targetHeight} screen. The whole photo when its size is
     * not known. Allocation-free; {@code scratch} holds four floats.
     */
    public static void photoHomeInto(@Nullable float[] fractions, int photoWidth, int photoHeight,
                                     int targetWidth, int targetHeight, @NonNull float[] scratch,
                                     @NonNull float[] out) {
        if (fractions != null) {
            System.arraycopy(fractions, 0, scratch, 0, 4);
        } else {
            scratch[WallCanvas.LEFT] = 0f;
            scratch[WallCanvas.TOP] = 0f;
            scratch[WallCanvas.RIGHT] = 1f;
            scratch[WallCanvas.BOTTOM] = 1f;
            WallVideo.coverWithin(scratch, photoWidth, photoHeight, targetWidth, targetHeight);
        }
        WallVideo.uvRectInto(scratch, out);
    }

    private static float clamp01(float v) {
        return Math.max(0f, Math.min(1f, v));
    }
}
