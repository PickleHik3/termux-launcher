package com.termux.app.chrome.wallpaper;

import androidx.annotation.NonNull;

/**
 * The line round the subject Depth effects puts in front, as edit mode draws it on the live screen:
 * the pixels of a front mask that sit on its edge. Pure.
 */
public final class SubjectOutline {

    private SubjectOutline() {}

    /** A mask value at or above this is in front. */
    static final int FRONT = 128;

    /**
     * The edge of {@code front} ({@code width x height}, 0..255 per pixel, row by row) as 255 where a
     * front pixel has a back pixel beside it and 0 elsewhere. The picture's own border is not an
     * edge: a subject cut off by the photo's edge is outlined only where it can be seen. Empty
     * (all 0) when nothing is in front.
     */
    @NonNull
    public static byte[] edgeOf(@NonNull byte[] front, int width, int height) {
        byte[] out = new byte[Math.max(0, width) * Math.max(0, height)];
        if (width <= 0 || height <= 0 || front.length < out.length) return out;
        for (int y = 0; y < height; y++) {
            int row = y * width;
            for (int x = 0; x < width; x++) {
                if ((front[row + x] & 0xFF) < FRONT) continue;
                boolean edge = (x > 0 && (front[row + x - 1] & 0xFF) < FRONT)
                    || (x < width - 1 && (front[row + x + 1] & 0xFF) < FRONT)
                    || (y > 0 && (front[row - width + x] & 0xFF) < FRONT)
                    || (y < height - 1 && (front[row + width + x] & 0xFF) < FRONT);
                if (edge) out[row + x] = (byte) 0xFF;
            }
        }
        return out;
    }

    /** True when {@code edge} marks at least one pixel. */
    public static boolean any(@NonNull byte[] edge) {
        for (byte b : edge) if (b != 0) return true;
        return false;
    }

    /**
     * {@code front} made {@code step} times smaller each way: each pixel is the largest of its
     * {@code step x step} block, so a thin part of the subject stays in front. Its size is
     * {@code ceil(width / step) x ceil(height / step)}.
     */
    @NonNull
    public static byte[] shrink(@NonNull byte[] front, int width, int height, int step) {
        int w = (width + step - 1) / step;
        int h = (height + step - 1) / step;
        byte[] out = new byte[Math.max(0, w) * Math.max(0, h)];
        if (step <= 0 || front.length < width * height) return out;
        for (int y = 0; y < height; y++) {
            int row = y * width;
            int outRow = (y / step) * w;
            for (int x = 0; x < width; x++) {
                int v = front[row + x] & 0xFF;
                int at = outRow + x / step;
                if (v > (out[at] & 0xFF)) out[at] = (byte) v;
            }
        }
        return out;
    }

    /**
     * {@code packed} ({@code width} bytes a row) laid out {@code rowBytes} bytes a row, as a
     * picture's buffer wants it; {@code packed} itself when the rows are not padded.
     */
    @NonNull
    public static byte[] rows(@NonNull byte[] packed, int width, int height, int rowBytes) {
        if (rowBytes == width) return packed;
        byte[] out = new byte[Math.max(0, rowBytes) * Math.max(0, height)];
        int copy = Math.min(width, rowBytes);
        for (int y = 0; y < height; y++) System.arraycopy(packed, y * width, out, y * rowBytes, copy);
        return out;
    }
}
