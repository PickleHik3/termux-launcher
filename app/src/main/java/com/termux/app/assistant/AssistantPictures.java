package com.termux.app.assistant;

import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.os.Handler;
import android.os.Looper;
import android.util.LruCache;
import android.widget.ImageView;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.termux.app.assistant.agent.AgentImage;

import java.io.File;
import java.util.concurrent.Executor;

/** Reads pictures from their files for the views that show them, and holds those shown last. Main thread. */
final class AssistantPictures {
    private static final int HELD_BYTES = 12 << 20;
    /** No side is longer: Android ends an app that draws a picture of 100 MB, which a long screenshot is. */
    static final int LONGEST_PX = 4096;

    private static final int WHOLE = 10_000;

    private final Executor io;
    private final Handler main = new Handler(Looper.getMainLooper());
    private final LruCache<String, Bitmap> held = new LruCache<String, Bitmap>(HELD_BYTES) {
        @Override protected int sizeOf(String key, Bitmap bitmap) { return bitmap.getByteCount(); }
    };

    AssistantPictures(@NonNull Executor io) {
        this.io = io;
    }

    /**
     * The picture at {@code path} in {@code view}: at once when it is held, else once it is read. A file written anew
     * is read anew. {@code px}: how high it is shown where that is {@code whole}, else how long its shorter side is at least.
     */
    void show(@NonNull ImageView view, @NonNull String path, int px, boolean whole) {
        view.setTag(path);
        String key = path + "\n" + new File(path).lastModified() + "\n" + px + whole;
        Bitmap now = held.get(key);
        view.setImageBitmap(now);
        if (now != null) return;
        io.execute(() -> {
            Bitmap read = read(path, px, whole);
            if (read == null) return;
            main.post(() -> {
                held.put(key, read);
                if (path.equals(view.getTag())) view.setImageBitmap(read);
            });
        });
    }

    /** {@code view} shows none, and none that is still being read. */
    static void letGo(@NonNull ImageView view) {
        view.setTag(null);
        view.setImageDrawable(null);
    }

    void letGo() {
        held.evictAll();
    }

    @Nullable
    private static Bitmap read(@NonNull String path, int px, boolean whole) {
        BitmapFactory.Options options = new BitmapFactory.Options();
        options.inJustDecodeBounds = true;
        BitmapFactory.decodeFile(path, options);
        // A photo may be stored on its side: then its height here is the width it is shown with.
        int side = whole && !"image/jpeg".equals(options.outMimeType) ? options.outHeight : Math.min(options.outWidth, options.outHeight), sample = 1;
        if (side <= 0) return null;
        // No larger than it is shown: a row of them is held at once.
        float scale = Math.min(1f, Math.min(px / (float) side, LONGEST_PX / (float) Math.max(options.outWidth, options.outHeight)));
        while (scale * sample * 2 <= 1f) sample *= 2;
        options.inJustDecodeBounds = false;
        options.inSampleSize = sample;
        if (scale * sample < 1f) {
            options.inScaled = true;
            options.inDensity = WHOLE;
            options.inTargetDensity = Math.max(1, Math.round(WHOLE * scale * sample));
        }
        try {
            Bitmap read = BitmapFactory.decodeFile(path, options);
            if (read == null) return null;
            read.setDensity(Bitmap.DENSITY_NONE);
            return AgentImage.upright(read, new File(path));
        } catch (OutOfMemoryError e) {
            return null;
        }
    }
}
