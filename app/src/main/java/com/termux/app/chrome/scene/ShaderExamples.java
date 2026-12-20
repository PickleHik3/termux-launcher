package com.termux.app.chrome.scene;

import android.content.Context;
import android.content.res.AssetManager;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.annotation.WorkerThread;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;

/**
 * The scenes bundled in {@code assets/shaders/scenes} (ADR 0066, spec §5): an {@code index.json}
 * giving their order as a list of slugs, and per slug a folder holding {@code image.glsl} and
 * {@code scene.json}, read by {@link ScenePackage}. Read-only: picking or applying one saves a
 * copy as the user's own, so a scene that leaves the set later keeps working for whoever has it.
 */
public final class ShaderExamples {

    public static final String DIR = "shaders/scenes";

    /** One bundled scene: its slug (the folder), what its {@code scene.json} says, and its source. */
    public static final class Example {
        @NonNull public final String slug;
        @NonNull public final String name;
        @NonNull public final ShaderSafety.Quality quality;
        public final int rateHz;
        /** The shader text, or null before it is read. */
        @Nullable public final String source;
        @Nullable public final ScenePackage.Scene scene;

        public Example(@NonNull String slug, @NonNull String name, @NonNull ShaderSafety.Quality quality,
                       int rateHz, @Nullable String source) {
            this(slug, name, quality, rateHz, source, null);
        }

        Example(@NonNull String slug, @NonNull String name, @NonNull ShaderSafety.Quality quality,
                int rateHz, @Nullable String source, @Nullable ScenePackage.Scene scene) {
            this.slug = slug;
            this.name = name;
            this.quality = quality;
            this.rateHz = rateHz;
            this.source = source;
            this.scene = scene;
        }

        /** Drawn over the user's own photo: a saved copy takes the Home photo. */
        public boolean overPhoto() {
            return scene != null && scene.overPhoto;
        }

        /** The settings a saved copy starts with (no photo yet). */
        @NonNull
        public ShaderStore.Meta meta() {
            return scene != null ? scene.meta() : new ShaderStore.Meta(name, quality, rateHz, null, null);
        }
    }

    private ShaderExamples() {}

    /**
     * The slugs an {@code index.json} lists, in order; unsafe or repeated ones are skipped, and
     * everything when the text is not a JSON array of strings.
     */
    @NonNull
    public static List<String> parseOrder(@Nullable String json) {
        List<String> out = new ArrayList<>();
        if (json == null) return out;
        try {
            JSONArray a = new JSONArray(json);
            for (int i = 0; i < a.length(); i++) {
                Object v = a.opt(i);
                String slug = v instanceof String ? (String) v : "";
                if (WallpaperMotion.safeName(slug) && !out.contains(slug)) out.add(slug);
            }
        } catch (JSONException e) {
            out.clear();
        }
        return out;
    }

    /** One scene from its folder's two files; null when either is missing or {@code scene.json} is unreadable. */
    @Nullable
    static Example example(@NonNull String slug, @Nullable String sceneJson, @Nullable String source) {
        ScenePackage.Scene scene = ScenePackage.parseScene(sceneJson);
        if (scene == null || source == null || source.trim().isEmpty()) return null;
        return new Example(slug, scene.name, scene.quality, scene.rateHz, source, scene);
    }

    /** Every bundled scene in order; one whose files are missing or unreadable is left out. */
    @WorkerThread
    @NonNull
    public static List<Example> load(@NonNull Context context) {
        AssetManager assets = context.getAssets();
        List<Example> out = new ArrayList<>();
        for (String slug : parseOrder(readAsset(assets, DIR + "/index.json"))) {
            Example e = example(slug, readAsset(assets, DIR + "/" + slug + "/" + ScenePackage.SCENE_JSON),
                readAsset(assets, DIR + "/" + slug + "/" + ScenePackage.IMAGE));
            if (e != null) out.add(e);
        }
        return out;
    }

    /** One scene by slug, or null. */
    @WorkerThread
    @Nullable
    public static Example find(@NonNull Context context, @NonNull String slug) {
        for (Example e : load(context)) if (e.slug.equals(slug)) return e;
        return null;
    }

    @Nullable
    private static String readAsset(@NonNull AssetManager assets, @NonNull String path) {
        try (InputStream in = assets.open(path)) {
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            byte[] buf = new byte[4096];
            int n;
            while ((n = in.read(buf)) > 0) out.write(buf, 0, n);
            return new String(out.toByteArray(), StandardCharsets.UTF_8);
        } catch (IOException e) {
            return null;
        }
    }
}
