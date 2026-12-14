package com.termux.app.launcher.icon;

import androidx.annotation.NonNull;

/**
 * A Gaussian blur of ARGB pixels as three box passes (the usual approximation), pure so it can be
 * tested without a canvas. It runs once, when a reflection is rendered, never per frame.
 * Colour is blurred premultiplied so a transparent edge does not bleed its hidden colour in.
 */
final class AppDeckBlur {

    private AppDeckBlur() {
    }

    /** The box radius whose three passes approximate a Gaussian of {@code sigmaPx}; 0 when too small to matter. */
    static int boxRadius(float sigmaPx) {
        if (!(sigmaPx >= 0.5f)) return 0;
        double ideal = Math.sqrt(12.0 * sigmaPx * sigmaPx / 3.0 + 1.0);
        return Math.max(1, (int) Math.round((ideal - 1.0) / 2.0));
    }

    /** Blurs {@code argb} (non-premultiplied, {@code width * height}) in place by {@code sigmaPx}. */
    static void blur(@NonNull int[] argb, int width, int height, float sigmaPx) {
        int radius = boxRadius(sigmaPx);
        if (radius == 0 || width <= 0 || height <= 0) return;
        int count = width * height;
        int[] a = new int[count];
        int[] r = new int[count];
        int[] g = new int[count];
        int[] b = new int[count];
        for (int i = 0; i < count; i++) {
            int p = argb[i];
            int alpha = p >>> 24;
            a[i] = alpha;
            r[i] = ((p >> 16) & 0xFF) * alpha / 255;
            g[i] = ((p >> 8) & 0xFF) * alpha / 255;
            b[i] = (p & 0xFF) * alpha / 255;
        }
        int[] scratch = new int[count];
        for (int[] channel : new int[][] {a, r, g, b}) {
            for (int pass = 0; pass < 3; pass++) {
                boxAlongRows(channel, scratch, width, height, radius);
                boxAlongColumns(scratch, channel, width, height, radius);
            }
        }
        for (int i = 0; i < count; i++) {
            int alpha = a[i];
            if (alpha <= 0) {
                argb[i] = 0;
                continue;
            }
            int red = Math.min(255, r[i] * 255 / alpha);
            int green = Math.min(255, g[i] * 255 / alpha);
            int blue = Math.min(255, b[i] * 255 / alpha);
            argb[i] = (alpha << 24) | (red << 16) | (green << 8) | blue;
        }
    }

    /** Mean over a window of 2 * radius + 1 along each row; outside the image counts as 0. */
    private static void boxAlongRows(int[] src, int[] dst, int width, int height, int radius) {
        int span = 2 * radius + 1;
        for (int y = 0; y < height; y++) {
            int row = y * width;
            int sum = 0;
            for (int x = 0; x <= radius && x < width; x++) sum += src[row + x];
            for (int x = 0; x < width; x++) {
                dst[row + x] = sum / span;
                int add = x + radius + 1;
                int drop = x - radius;
                if (add < width) sum += src[row + add];
                if (drop >= 0) sum -= src[row + drop];
            }
        }
    }

    private static void boxAlongColumns(int[] src, int[] dst, int width, int height, int radius) {
        int span = 2 * radius + 1;
        for (int x = 0; x < width; x++) {
            int sum = 0;
            for (int y = 0; y <= radius && y < height; y++) sum += src[y * width + x];
            for (int y = 0; y < height; y++) {
                dst[y * width + x] = sum / span;
                int add = y + radius + 1;
                int drop = y - radius;
                if (add < height) sum += src[add * width + x];
                if (drop >= 0) sum -= src[drop * width + x];
            }
        }
    }
}
