package com.termux.app.wall;

import androidx.annotation.NonNull;

/**
 * Where a video wallpaper's frame is shown (ADR 0047): the framing-to-transform maths of the
 * video layer, pure and tested beside {@link WallCanvas}; the layer and its channel only apply the
 * answers. A video is framed on a still frame of it, so the home view is known as fractions of the
 * frame and nothing here depends on the file's size.
 *
 * <p>Fractions are {@code {left, top, right, bottom}} of the displayed frame (turned upright),
 * origin top-left. The visible window is the home view shifted sideways by the pan the pages ask
 * for ({@link WallCanvas#anchoredPanPx}, the one rule a photo reads too), in screens: a pan of one
 * screen moves the window by the home view's own width.</p>
 */
public final class WallVideo {

    private WallVideo() {}

    /**
     * The home view as fractions of the frame it was framed on, from the framing record: the home
     * view in the stored still's pixels, the still's size and the part of the frame it was cut
     * from. False when the record does not say where the still came from.
     */
    public static boolean homeFractionsInto(int pictureWidth, int pictureHeight, @NonNull int[] home,
                                            int frameWidth, int frameHeight, int[] source,
                                            @NonNull float[] out) {
        if (source == null || pictureWidth <= 0 || pictureHeight <= 0 || frameWidth <= 0
            || frameHeight <= 0) {
            return false;
        }
        float kx = (float) (source[WallCanvas.RIGHT] - source[WallCanvas.LEFT]) / pictureWidth;
        float ky = (float) (source[WallCanvas.BOTTOM] - source[WallCanvas.TOP]) / pictureHeight;
        out[WallCanvas.LEFT] = clamp01((source[WallCanvas.LEFT] + home[WallCanvas.LEFT] * kx) / frameWidth);
        out[WallCanvas.TOP] = clamp01((source[WallCanvas.TOP] + home[WallCanvas.TOP] * ky) / frameHeight);
        out[WallCanvas.RIGHT] = clamp01((source[WallCanvas.LEFT] + home[WallCanvas.RIGHT] * kx) / frameWidth);
        out[WallCanvas.BOTTOM] = clamp01((source[WallCanvas.TOP] + home[WallCanvas.BOTTOM] * ky) / frameHeight);
        return out[WallCanvas.RIGHT] > out[WallCanvas.LEFT] && out[WallCanvas.BOTTOM] > out[WallCanvas.TOP];
    }

    /**
     * The window the video shows when the pages have panned {@code panScreens} (negative to the
     * left of Home page 1) and Trmx's stack {@code panDownScreens} (in screen heights): the home
     * view moved sideways by that many of its own widths and down by that many of its own heights,
     * held inside the frame. Zero pan is the home view exactly.
     */
    public static void windowInto(@NonNull float[] home, float panScreens, float panDownScreens,
                                  @NonNull float[] out) {
        float width = home[WallCanvas.RIGHT] - home[WallCanvas.LEFT];
        float height = home[WallCanvas.BOTTOM] - home[WallCanvas.TOP];
        float left = Float.isNaN(panScreens) ? home[WallCanvas.LEFT]
            : home[WallCanvas.LEFT] + panScreens * width;
        left = Math.max(0f, Math.min(1f - width, left));
        float top = Float.isNaN(panDownScreens) ? home[WallCanvas.TOP]
            : home[WallCanvas.TOP] + panDownScreens * height;
        top = Math.max(0f, Math.min(1f - height, top));
        out[WallCanvas.LEFT] = left;
        out[WallCanvas.TOP] = top;
        out[WallCanvas.RIGHT] = left + width;
        out[WallCanvas.BOTTOM] = top + height;
    }

    /**
     * True when the framing's window can fill a target of {@code targetWidth x targetHeight}: both
     * are portrait or both landscape. A landscape layer (no parallax, ADR 0047) keeps the centre
     * cover of the whole frame the video has always had.
     */
    public static boolean fitsTarget(@NonNull float[] window, int frameWidth, int frameHeight,
                                     int targetWidth, int targetHeight) {
        if (frameWidth <= 0 || frameHeight <= 0 || targetWidth <= 0 || targetHeight <= 0) return false;
        float windowAspect = (window[WallCanvas.RIGHT] - window[WallCanvas.LEFT]) * frameWidth
            / ((window[WallCanvas.BOTTOM] - window[WallCanvas.TOP]) * frameHeight);
        return (windowAspect >= 1f) == (targetWidth >= targetHeight);
    }

    /**
     * Crops {@code window} (in place) to the target's aspect, centred, so a layer a little taller or
     * wider than the screen the framing was made for shows the window without stretching it.
     */
    public static void coverWithin(@NonNull float[] window, int frameWidth, int frameHeight,
                                   int targetWidth, int targetHeight) {
        float width = window[WallCanvas.RIGHT] - window[WallCanvas.LEFT];
        float height = window[WallCanvas.BOTTOM] - window[WallCanvas.TOP];
        if (width <= 0f || height <= 0f || frameWidth <= 0 || frameHeight <= 0 || targetWidth <= 0
            || targetHeight <= 0) {
            return;
        }
        float windowAspect = width * frameWidth / (height * frameHeight);
        float targetAspect = (float) targetWidth / targetHeight;
        if (targetAspect > windowAspect) {
            float keep = height * windowAspect / targetAspect;
            float mid = (window[WallCanvas.TOP] + window[WallCanvas.BOTTOM]) / 2f;
            window[WallCanvas.TOP] = mid - keep / 2f;
            window[WallCanvas.BOTTOM] = mid + keep / 2f;
        } else if (targetAspect < windowAspect) {
            float keep = width * targetAspect / windowAspect;
            float mid = (window[WallCanvas.LEFT] + window[WallCanvas.RIGHT]) / 2f;
            window[WallCanvas.LEFT] = mid - keep / 2f;
            window[WallCanvas.RIGHT] = mid + keep / 2f;
        }
    }

    /**
     * The window as the rectangle the video program samples, {@code {u0, v0, u1, v1}} of the
     * displayed frame with the origin bottom-left, as {@code VideoCrop} takes it.
     */
    public static void uvRectInto(@NonNull float[] window, @NonNull float[] out) {
        out[0] = window[WallCanvas.LEFT];
        out[1] = 1f - window[WallCanvas.BOTTOM];
        out[2] = window[WallCanvas.RIGHT];
        out[3] = 1f - window[WallCanvas.TOP];
    }

    private static float clamp01(float v) {
        return Math.max(0f, Math.min(1f, v));
    }
}
