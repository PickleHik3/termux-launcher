package com.termux.ai;

import android.graphics.Bitmap;
import android.graphics.BitmapFactory;

import androidx.annotation.NonNull;

import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.StandardCopyOption;

/**
 * Reads and writes the pictures of a Layered photo for {@link LayeredMakePorts}: the one place
 * the making touches Bitmap, so the maths ({@link LayeredMath}, {@link LayeredFill}) stays on
 * arrays. Each decoded picture is a plain array and its bitmap is recycled before the call returns.
 */
final class LayeredImages {
    /**
     * The photo is filled at no more than this on its longer side: the layers are drawn on a phone
     * screen with a little room to move, and a larger fill only costs memory (about 10 bytes a
     * pixel while it runs).
     */
    static final int MAX_SIDE = 2048;

    private LayeredImages() {}

    /** A decoded picture: packed ARGB rows, or one grey byte per pixel. */
    static final class Argb {
        final int[] pixels;
        final int width;
        final int height;

        Argb(@NonNull int[] pixels, int width, int height) {
            this.pixels = pixels;
            this.width = width;
            this.height = height;
        }
    }

    static final class Gray {
        final byte[] pixels;
        final int width;
        final int height;

        Gray(@NonNull byte[] pixels, int width, int height) {
            this.pixels = pixels;
            this.width = width;
            this.height = height;
        }
    }

    /** The photo as ARGB, scaled down to at most {@link #MAX_SIDE} on its longer side. */
    @NonNull
    static Argb decodeArgb(@NonNull File file) throws IOException {
        Bitmap bitmap = decode(file, MAX_SIDE);
        try {
            int w = bitmap.getWidth();
            int h = bitmap.getHeight();
            int[] pixels = new int[w * h];
            bitmap.getPixels(pixels, 0, w, 0, 0, w, h);
            return new Argb(pixels, w, h);
        } finally {
            bitmap.recycle();
        }
    }

    /** A grey PNG (depth map or mask) as one byte per pixel, at its own size. */
    @NonNull
    static Gray decodeGray(@NonNull File file) throws IOException {
        Bitmap bitmap = decode(file, Integer.MAX_VALUE);
        try {
            int w = bitmap.getWidth();
            int h = bitmap.getHeight();
            int[] row = new int[w];
            byte[] gray = new byte[w * h];
            for (int y = 0; y < h; y++) {
                bitmap.getPixels(row, 0, w, 0, y, w, 1);
                for (int x = 0; x < w; x++) gray[y * w + x] = (byte) (row[x] & 0xFF);
            }
            return new Gray(gray, w, h);
        } finally {
            bitmap.recycle();
        }
    }

    @NonNull
    private static Bitmap decode(@NonNull File file, int maxSide) throws IOException {
        if (!file.isFile() || !file.canRead()) throw new IOException("Cannot read " + file.getName());
        BitmapFactory.Options bounds = new BitmapFactory.Options();
        bounds.inJustDecodeBounds = true;
        BitmapFactory.decodeFile(file.getPath(), bounds);
        if (bounds.outWidth <= 0 || bounds.outHeight <= 0) throw new IOException("Not an image: " + file.getName());
        int longer = Math.max(bounds.outWidth, bounds.outHeight);
        int sample = 1;
        while (longer / (sample * 2) >= maxSide) sample *= 2;
        BitmapFactory.Options options = new BitmapFactory.Options();
        options.inSampleSize = sample;
        options.inPreferredConfig = Bitmap.Config.ARGB_8888;
        Bitmap bitmap = BitmapFactory.decodeFile(file.getPath(), options);
        if (bitmap == null) throw new IOException("Could not decode " + file.getName());
        int decodedLonger = Math.max(bitmap.getWidth(), bitmap.getHeight());
        if (decodedLonger <= maxSide) return bitmap;
        float scale = (float) maxSide / decodedLonger;
        Bitmap scaled = Bitmap.createScaledBitmap(bitmap, Math.max(1, Math.round(bitmap.getWidth() * scale)),
            Math.max(1, Math.round(bitmap.getHeight() * scale)), true);
        if (scaled != bitmap) bitmap.recycle();
        return scaled;
    }

    /** Writes an 8-bit grey PNG through a temporary file, so a reader never sees half of it. */
    static void writeGray(@NonNull File out, @NonNull byte[] pixels, int w, int h) throws IOException {
        write(out, DepthMath.encodePng(pixels, w, h, 1));
    }

    /** Writes an opaque RGB PNG of packed ARGB pixels. */
    static void writeRgb(@NonNull File out, @NonNull int[] argb, int w, int h) throws IOException {
        byte[] rgb = new byte[w * h * 3];
        for (int i = 0, at = 0; i < w * h; i++) {
            int p = argb[i];
            rgb[at++] = (byte) (p >> 16);
            rgb[at++] = (byte) (p >> 8);
            rgb[at++] = (byte) p;
        }
        write(out, DepthMath.encodePng(rgb, w, h, 3));
    }

    private static void write(@NonNull File out, @NonNull byte[] png) throws IOException {
        File tmp = new File(out.getPath() + ".tmp");
        Files.write(tmp.toPath(), png);
        Files.move(tmp.toPath(), out.toPath(), StandardCopyOption.REPLACE_EXISTING);
    }
}
