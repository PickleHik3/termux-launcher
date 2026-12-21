package com.termux.app.chrome.wallpaper;

import android.graphics.Bitmap;
import android.graphics.BitmapFactory;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.annotation.WorkerThread;

import com.termux.ai.LayeredStore;
import com.termux.ai.LayeredTapping;
import com.termux.ai.LayeredTaps;

import java.io.File;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * The grey planes a Layered photo's folder holds (its depth map, its subject and every tap's
 * object), read for Depth effects at a size an edit can hold. Worker thread; no state.
 */
final class LayeredPlanes {

    private LayeredPlanes() {}

    /** The longest side a plane is read at: a larger one is read at a power-of-two fraction. */
    static final int MAX_SIDE = 1024;

    /** A grey picture's levels, row by row. */
    static final class Gray {
        final byte[] pixels;
        final int width;
        final int height;

        Gray(byte[] pixels, int width, int height) {
            this.pixels = pixels;
            this.width = width;
            this.height = height;
        }
    }

    /**
     * What tapping needs from a photo's folder: the subject found at the front's size (null where
     * the make found none: the size is still the front's), whether the objects in the photo are
     * saved (a tap then needs no encoder run), the saved taps and every tap's object.
     */
    static final class Taps {
        @Nullable byte[] autoPlane;
        int autoWidth;
        int autoHeight;
        boolean tapFeatures;
        @Nullable List<LayeredTaps.Tap> savedTaps;
        @Nullable Map<Integer, byte[]> objects;
    }

    /** {@code dir}'s subject found and every tap's object it holds; null when it holds no front. */
    @WorkerThread
    @Nullable
    static Taps taps(@NonNull File dir, @NonNull LayeredStore.Choices choices) {
        File auto = new File(dir, LayeredStore.SUBJECT_AUTO_FILE);
        if (!auto.isFile()) auto = new File(dir, LayeredStore.SUBJECT_FILE);
        Gray gray = auto.isFile() ? gray(auto) : null;
        if (gray == null) return null;
        Taps out = new Taps();
        // A depth cut with no subject behind it: the front file gives the size, not a subject.
        out.autoPlane = choices.foundSubject() ? gray.pixels : null;
        out.tapFeatures = LayeredTapping.hasFeatures(dir);
        out.autoWidth = gray.width;
        out.autoHeight = gray.height;
        out.savedTaps = choices.taps;
        out.objects = new HashMap<>();
        File[] files = dir.listFiles();
        if (files == null) return out;
        for (File file : files) {
            int tapId = LayeredTaps.idOfFile(file.getName());
            if (tapId <= 0 || out.objects.size() >= 2 * LayeredTaps.MAX_TAPS) continue;
            Gray object = gray(file);
            if (object != null) {
                out.objects.put(tapId, LayeredTaps.fit(object.pixels, object.width, object.height, gray.width,
                    gray.height));
            }
        }
        return out;
    }

    /** A grey picture's levels, no more than {@link #MAX_SIDE} on its longer side; null when unreadable. */
    @WorkerThread
    @Nullable
    static Gray gray(@NonNull File file) {
        BitmapFactory.Options bounds = new BitmapFactory.Options();
        bounds.inJustDecodeBounds = true;
        BitmapFactory.decodeFile(file.getPath(), bounds);
        if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null;
        BitmapFactory.Options options = new BitmapFactory.Options();
        int sample = 1;
        while (Math.max(bounds.outWidth, bounds.outHeight) / sample > MAX_SIDE) sample *= 2;
        options.inSampleSize = sample;
        options.inPreferredConfig = Bitmap.Config.ARGB_8888;
        Bitmap bitmap;
        try {
            bitmap = BitmapFactory.decodeFile(file.getPath(), options);
        } catch (OutOfMemoryError e) {
            return null;
        }
        if (bitmap == null) return null;
        try {
            int w = bitmap.getWidth();
            int h = bitmap.getHeight();
            int[] row = new int[w];
            byte[] plane = new byte[w * h];
            for (int y = 0; y < h; y++) {
                bitmap.getPixels(row, 0, w, 0, y, w, 1);
                for (int x = 0; x < w; x++) plane[y * w + x] = (byte) ((row[x] >> 16) & 0xFF);
            }
            return new Gray(plane, w, h);
        } finally {
            bitmap.recycle();
        }
    }
}
