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
     * is read anew. {@code leastPx}: how long its shorter side is at least, where the file has that much.
     */
    void show(@NonNull ImageView view, @NonNull String path, int leastPx) {
        view.setTag(path);
        String key = path + "\n" + new File(path).lastModified() + "\n" + leastPx;
        Bitmap now = held.get(key);
        view.setImageBitmap(now);
        if (now != null) return;
        io.execute(() -> {
            Bitmap read = read(path, leastPx);
            if (read == null) return;
            main.post(() -> {
                held.put(key, read);
                if (path.equals(view.getTag())) view.setImageBitmap(read);
            });
        });
    }

    void letGo() {
        held.evictAll();
    }

    @Nullable
    private static Bitmap read(@NonNull String path, int leastPx) {
        BitmapFactory.Options options = new BitmapFactory.Options();
        options.inJustDecodeBounds = true;
        BitmapFactory.decodeFile(path, options);
        int least = Math.min(options.outWidth, options.outHeight), sample = 1;
        if (least <= 0) return null;
        while (least / (sample * 2) >= leastPx) sample *= 2;
        options.inJustDecodeBounds = false;
        options.inSampleSize = sample;
        try {
            Bitmap read = BitmapFactory.decodeFile(path, options);
            return read == null ? null : AgentImage.upright(read, new File(path));
        } catch (OutOfMemoryError e) {
            return null;
        }
    }
}
