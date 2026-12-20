package com.termux.app.chrome.wallpaper;

import android.content.Context;
import android.graphics.Bitmap;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.annotation.WorkerThread;

import com.termux.app.chrome.scene.SceneStill;
import com.termux.app.chrome.scene.ScenePackage;
import com.termux.app.chrome.scene.ShaderLook;
import com.termux.app.chrome.scene.ShaderStore;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;

/**
 * Writes a saved shader as a {@code .tlscene} file in the cache for the share sheet (spec §5b). The
 * poster is the shader's own still; a shader drawn over a photo gets none, since that still would
 * show the photo, which stays on the phone.
 */
final class SceneExport {

    /** Under the cache, served by the share provider's {@code scenes} path. */
    static final String DIR = "scenes";
    private static final int POSTER_W = 540;
    private static final int POSTER_H = 1170;

    private SceneExport() {}

    /** The written file, or null when the shader is not saved or could not be written. */
    @WorkerThread
    @Nullable
    static File write(@NonNull Context app, @NonNull String id, @Nullable ShaderLook look) {
        String source = ShaderStore.readText(ShaderStore.sourceFile(app, id));
        if (source == null) return null;
        ShaderStore.Meta meta = ShaderStore.readMeta(app, id);
        File dir = new File(app.getCacheDir(), DIR);
        File[] old = dir.listFiles();
        if (old != null) for (File f : old) f.delete();
        if (!dir.isDirectory() && !dir.mkdirs()) return null;
        File out = new File(dir, fileName(meta.name));
        try (FileOutputStream stream = new FileOutputStream(out, false)) {
            ScenePackage.write(stream, meta, source, meta.texture == null ? poster(source, meta, look) : null);
            return out;
        } catch (IOException | RuntimeException e) {
            out.delete();
            return null;
        }
    }

    @Nullable
    private static byte[] poster(@NonNull String source, @NonNull ShaderStore.Meta meta, @Nullable ShaderLook look) {
        Bitmap still;
        try {
            still = SceneStill.render(source, null, null, null, null, POSTER_W, POSTER_H, look, meta.knobs);
        } catch (RuntimeException e) {
            return null;
        }
        if (still == null) return null;
        ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        still.compress(Bitmap.CompressFormat.JPEG, 85, bytes);
        still.recycle();
        return bytes.size() <= ScenePackage.MAX_POSTER_BYTES ? bytes.toByteArray() : null;
    }

    /** The shader's name as a file name: letters, digits, spaces and dashes; "shader" when none are left. */
    @NonNull
    static String fileName(@NonNull String name) {
        String safe = name.replaceAll("[^\\p{L}\\p{N} _-]", "").trim();
        if (safe.length() > 60) safe = safe.substring(0, 60).trim();
        return (safe.isEmpty() ? "shader" : safe) + ScenePackage.EXTENSION;
    }
}
