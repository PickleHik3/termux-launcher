package com.termux.app.chrome.scene;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import org.json.JSONException;
import org.json.JSONObject;

/**
 * A scene package (ADR 0066, spec §5a): {@code image.glsl}, {@code scene.json} and an optional
 * {@code poster.jpg}. The bundled scenes are packages unzipped under {@code assets/shaders/scenes/},
 * and a {@code .tlscene} file is one zipped; this reads the parts both share. Pure.
 */
public final class ScenePackage {

    /** The one {@code format} this release reads. */
    public static final int FORMAT = 1;
    public static final String SCENE_JSON = "scene.json";
    public static final String IMAGE = "image.glsl";
    public static final String POSTER = "poster.jpg";
    /** {@code channel0}'s value for a scene drawn over the user's own photo. */
    public static final String CHANNEL_PHOTO = "photo";

    /** What a {@code scene.json} says about its scene. */
    public static final class Scene {
        @NonNull public final String name;
        @NonNull public final String tagline;
        @NonNull public final String author;
        @NonNull public final String licence;
        /** Who the scene is adapted from, or empty. */
        @NonNull public final String credit;
        /** A link to where it came from, or empty. */
        @NonNull public final String source;
        public final boolean keepMovingDefault;
        @NonNull public final ShaderSafety.Quality quality;
        public final int rateHz;
        /** The oldest launcher release it runs on, or empty for any. */
        @NonNull public final String minLauncher;
        /** Drawn over the user's own photo ({@code iChannel0}). */
        public final boolean overPhoto;

        Scene(@NonNull String name, @NonNull String tagline, @NonNull String author, @NonNull String licence,
              @NonNull String credit, @NonNull String source, boolean keepMovingDefault,
              @NonNull ShaderSafety.Quality quality, int rateHz, @NonNull String minLauncher, boolean overPhoto) {
            this.name = name;
            this.tagline = tagline;
            this.author = author;
            this.licence = licence;
            this.credit = credit;
            this.source = source;
            this.keepMovingDefault = keepMovingDefault;
            this.quality = quality;
            this.rateHz = rateHz;
            this.minLauncher = minLauncher;
            this.overPhoto = overPhoto;
        }

        /** The settings a saved copy starts with (no photo yet). */
        @NonNull
        public ShaderStore.Meta meta() {
            return new ShaderStore.Meta(name, quality, rateHz, null, null, keepMovingDefault);
        }
    }

    private ScenePackage() {}

    /**
     * The scene a {@code scene.json} describes; null when it is not a JSON object, names a
     * {@code format} this release does not read, or has no name. Absent fields read as their
     * defaults: half quality, 30 Hz, resting between wakes.
     */
    @Nullable
    public static Scene parseScene(@Nullable String json) {
        if (json == null) return null;
        try {
            JSONObject o = new JSONObject(json);
            if (o.optInt("format", FORMAT) != FORMAT) return null;
            String name = o.optString("name", "").trim();
            if (name.isEmpty()) return null;
            return new Scene(name, text(o, "tagline"), text(o, "author"), text(o, "licence"), text(o, "credit"),
                text(o, "source"), o.optBoolean("keepMovingDefault", false),
                ShaderSafety.Quality.parse(o.optString("quality", "half")), o.optInt("rate", 30),
                text(o, "minLauncher"), CHANNEL_PHOTO.equals(o.optString("channel0", "")));
        } catch (JSONException e) {
            return null;
        }
    }

    @NonNull
    private static String text(@NonNull JSONObject o, @NonNull String key) {
        Object v = o.opt(key);
        return v instanceof String ? ((String) v).trim() : "";
    }
}
