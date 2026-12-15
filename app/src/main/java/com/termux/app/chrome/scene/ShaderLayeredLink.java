package com.termux.app.chrome.scene;

import android.content.Context;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.annotation.WorkerThread;

import com.termux.ai.LayeredStore;

import org.json.JSONException;
import org.json.JSONObject;

import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;

/**
 * The link from a shader's photo to the Layered photo it was taken from: what gives the shader a
 * subject mask (iChannel2) and the launcher a wallpaper clock and a front to draw over its output.
 *
 * <p>Picking a Layered photo as a shader's photo copies the photo and its depth map into the
 * shader's folder, as a gallery pick does, and writes {@code layered.json} beside them:
 * {@code {"photo": the copied photo's file name, "layered": the Layered photo's id}}. The link holds
 * only while {@code photo} is the shader's current photo, so choosing another photo ends it without
 * anything else to clean up. The mask and the clock are read from the Layered photo's own folder,
 * so a Layered photo that is gone leaves a plain photo shader.</p>
 */
public final class ShaderLayeredLink {

    /** The link's file inside a shader's folder. */
    public static final String FILE = "layered.json";

    @NonNull public final String photo;
    @NonNull public final String layeredId;

    public ShaderLayeredLink(@NonNull String photo, @NonNull String layeredId) {
        this.photo = photo;
        this.layeredId = layeredId;
    }

    @NonNull
    public String toJson() {
        try {
            return new JSONObject().put("photo", photo).put("layered", layeredId).toString();
        } catch (JSONException e) {
            throw new IllegalStateException(e);
        }
    }

    /** The link in {@code json}, or null when it is not one. */
    @Nullable
    public static ShaderLayeredLink parse(@Nullable String json) {
        if (json == null) return null;
        try {
            JSONObject o = new JSONObject(json);
            String photo = o.optString("photo", "");
            String id = o.optString("layered", "");
            if (!WallpaperMotion.safeName(photo) || !WallpaperMotion.safeName(id)) return null;
            return new ShaderLayeredLink(photo, id);
        } catch (JSONException e) {
            return null;
        }
    }

    /** True when this link belongs to {@code texture}, the shader's photo now. */
    public boolean holdsFor(@Nullable String texture) {
        return photo.equals(texture);
    }

    @WorkerThread
    public static void write(@NonNull Context context, @NonNull String shaderId,
                             @NonNull ShaderLayeredLink link) throws IOException {
        File file = new File(ShaderStore.shaderDir(context, shaderId), FILE);
        File staged = new File(file.getPath() + ".tmp");
        try (FileOutputStream out = new FileOutputStream(staged, false)) {
            out.write(link.toJson().getBytes(StandardCharsets.UTF_8));
        }
        if (!staged.renameTo(file)) throw new IOException("cannot replace " + file);
    }

    /**
     * The shader's link when it holds for its photo and the Layered photo is still made, else
     * null. Reads two small files.
     */
    @WorkerThread
    @Nullable
    public static ShaderLayeredLink read(@NonNull Context context, @NonNull String shaderId,
                                         @Nullable String texture) {
        ShaderLayeredLink link = parse(ShaderStore.readText(
            new File(ShaderStore.shaderDir(context, shaderId), FILE)));
        if (link == null || !link.holdsFor(texture)) return null;
        return LayeredStore.isMade(LayeredStore.dir(context, link.layeredId)) ? link : null;
    }

    /**
     * The Layered photos the saved shaders are built on, whether or not each still holds for its
     * shader's photo: what must stay in the Layered photo store for them. Reads a small file per shader.
     */
    @WorkerThread
    @NonNull
    public static java.util.Set<String> layeredIds(@NonNull Context context) {
        java.util.Set<String> ids = new java.util.HashSet<>();
        for (ShaderStore.Entry shader : ShaderStore.list(context)) {
            ShaderLayeredLink link = parse(ShaderStore.readText(
                new File(ShaderStore.shaderDir(context, shader.id), FILE)));
            if (link != null) ids.add(link.layeredId);
        }
        return ids;
    }

    /**
     * The Layered photo's subject mask file (8-bit grey, the photo's shape), or null when it has
     * none: its matte, the front refined against the photo's own edges, which is what the
     * Layered photo itself draws ({@link LayeredStore#MATTE_FILE}). A photo made before the matte
     * existed gives its front ({@link LayeredStore#SUBJECT_FILE}) until its layers are brought up
     * to date, which the front over the shader does on its worker ({@code ShaderFrontView}).
     */
    @Nullable
    public static File maskFile(@NonNull Context context, @Nullable ShaderLayeredLink link) {
        if (link == null) return null;
        File dir = LayeredStore.dir(context, link.layeredId);
        File matte = new File(dir, LayeredStore.MATTE_FILE);
        if (matte.isFile() && matte.length() > 0L) return matte;
        File front = new File(dir, LayeredStore.SUBJECT_FILE);
        return front.isFile() ? front : null;
    }
}
