package com.termux.app.chrome.scene;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import org.json.JSONException;
import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.util.zip.ZipEntry;
import java.util.zip.ZipException;
import java.util.zip.ZipInputStream;
import java.util.zip.ZipOutputStream;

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
    /** A poster is a preview: past this it is refused before it is decoded. */
    public static final int MAX_POSTER_BYTES = 2 * 1024 * 1024;
    /** scene.json is a handful of fields: past this it is refused unread. */
    public static final int MAX_SCENE_JSON_BYTES = 64 * 1024;
    /** How deep scene.json may nest; its fields are one level, the knobs two. */
    static final int MAX_SCENE_DEPTH = 8;
    /** The file name's extension. */
    public static final String EXTENSION = ".tlscene";

    /** Why a file was refused, before anything of it was saved. */
    public enum Reason {
        /** Not a zip, or without its scene.json and image.glsl. */
        NOT_A_PACKAGE,
        /** An entry other than the three known names, a folder, a path, or one twice. */
        UNKNOWN_ENTRY,
        /** An entry past its cap. */
        TOO_LARGE,
        /** scene.json does not parse, names another format, or has no name. */
        BAD_SCENE,
        /** It asks for a newer launcher than this one. */
        NEEDS_NEWER,
        /** A download that is not the file the gallery listed. */
        MISMATCH
    }

    public static final class Refused extends Exception {
        @NonNull public final Reason reason;

        public Refused(@NonNull Reason reason) {
            super(reason.name());
            this.reason = reason;
        }
    }

    /** What a package holds, checked. */
    public static final class Contents {
        @NonNull public final Scene scene;
        @NonNull public final String source;
        /** The poster's bytes, not yet decoded; null when it has none. */
        @Nullable public final byte[] poster;

        Contents(@NonNull Scene scene, @NonNull String source, @Nullable byte[] poster) {
            this.scene = scene;
            this.source = source;
            this.poster = poster;
        }
    }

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
        /** The knob values it was shared with; the defaults for a scene that names none. */
        @NonNull public final ShaderKnobs knobs;

        Scene(@NonNull String name, @NonNull String tagline, @NonNull String author, @NonNull String licence,
              @NonNull String credit, @NonNull String source, boolean keepMovingDefault,
              @NonNull ShaderSafety.Quality quality, int rateHz, @NonNull String minLauncher, boolean overPhoto,
              @NonNull ShaderKnobs knobs) {
            this.knobs = knobs;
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
            return new ShaderStore.Meta(name, quality, rateHz, null, null, keepMovingDefault, knobs,
                new ShaderStore.About(tagline, author, licence, credit, source));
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
                text(o, "minLauncher"), CHANNEL_PHOTO.equals(o.optString("channel0", "")),
                knobs(o.optJSONObject("knobs")));
        } catch (JSONException e) {
            return null;
        }
    }

    @NonNull
    private static ShaderKnobs knobs(@Nullable JSONObject o) {
        return o == null ? ShaderKnobs.DEFAULT : ShaderKnobs.read(o);
    }

    /**
     * Reads and checks a {@code .tlscene} file (spec §5a). Every entry is one of the three known
     * names, at most once, and read with its cap counted as it is read, whatever the zip claims;
     * the scene must parse and run on {@code runningVersion}. Nothing is written anywhere.
     */
    @NonNull
    public static Contents read(@NonNull InputStream in, @NonNull String runningVersion)
        throws Refused, IOException {
        byte[] sceneJson = null;
        byte[] source = null;
        byte[] poster = null;
        try (ZipInputStream zip = new ZipInputStream(in)) {
            ZipEntry entry;
            while ((entry = zip.getNextEntry()) != null) {
                String name = entry.getName();
                if (entry.isDirectory()) throw new Refused(Reason.UNKNOWN_ENTRY);
                if (SCENE_JSON.equals(name) && sceneJson == null) {
                    sceneJson = readCapped(zip, MAX_SCENE_JSON_BYTES);
                } else if (IMAGE.equals(name) && source == null) {
                    source = readCapped(zip, ShaderStore.MAX_TEXT_BYTES);
                } else if (POSTER.equals(name) && poster == null) {
                    poster = readCapped(zip, MAX_POSTER_BYTES);
                } else {
                    throw new Refused(Reason.UNKNOWN_ENTRY);
                }
            }
        } catch (ZipException | RuntimeException e) {
            // A damaged zip, or an entry name that is not text (IllegalArgumentException).
            throw new Refused(Reason.NOT_A_PACKAGE);
        }
        if (sceneJson == null || source == null) throw new Refused(Reason.NOT_A_PACKAGE);
        String json = new String(sceneJson, StandardCharsets.UTF_8);
        // The JSON parser recurses: a deep file would overflow the thread's stack. This scan refuses
        // the plain case; the parser also reads comments and unquoted keys, which can hide nesting
        // from it, so the import's worker still catches StackOverflowError as the real guard.
        if (depth(json) > MAX_SCENE_DEPTH) throw new Refused(Reason.BAD_SCENE);
        Scene scene = parseScene(json);
        if (scene == null) throw new Refused(Reason.BAD_SCENE);
        if (!launcherAtLeast(runningVersion, scene.minLauncher)) throw new Refused(Reason.NEEDS_NEWER);
        return new Contents(scene, new String(source, StandardCharsets.UTF_8), poster);
    }

    /**
     * The deepest nesting of objects and arrays in {@code json}, brackets inside strings not
     * counted; a string opens with either quote, as the parser reads both.
     */
    static int depth(@NonNull String json) {
        int depth = 0;
        int max = 0;
        char quote = 0;
        for (int i = 0; i < json.length(); i++) {
            char c = json.charAt(i);
            if (quote != 0) {
                if (c == '\\') i++;
                else if (c == quote) quote = 0;
            } else if (c == '"' || c == '\'') {
                quote = c;
            } else if (c == '{' || c == '[') {
                max = Math.max(max, ++depth);
            } else if (c == '}' || c == ']') {
                depth--;
            }
        }
        return max;
    }

    @NonNull
    private static byte[] readCapped(@NonNull InputStream in, long cap) throws IOException, Refused {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        byte[] buf = new byte[8192];
        long total = 0;
        int n;
        while ((n = in.read(buf)) > 0) {
            total += n;
            if (total > cap) throw new Refused(Reason.TOO_LARGE);
            out.write(buf, 0, n);
        }
        return out.toByteArray();
    }

    /**
     * Writes a saved shader as a {@code .tlscene}: its source, its settings and knob values, and
     * {@code poster} when given. The shader's own photo stays on the phone: a shader that has one
     * is marked as drawn over the importer's photo instead.
     */
    public static void write(@NonNull OutputStream out, @NonNull ShaderStore.Meta meta, @NonNull String source,
                             @Nullable byte[] poster) throws IOException {
        JSONObject o = new JSONObject();
        try {
            o.put("format", FORMAT);
            o.put("name", meta.name);
            o.put("quality", meta.quality.key());
            o.put("rate", meta.rateHz);
            o.put("keepMovingDefault", meta.keepMoving);
            if (meta.texture != null) o.put("channel0", CHANNEL_PHOTO);
            JSONObject k = new JSONObject();
            meta.knobs.write(k);
            if (k.length() > 0) o.put("knobs", k);
            meta.about.write(o);
        } catch (JSONException e) {
            throw new IllegalStateException(e);
        }
        ZipOutputStream zip = new ZipOutputStream(out);
        put(zip, SCENE_JSON, o.toString().getBytes(StandardCharsets.UTF_8));
        put(zip, IMAGE, source.getBytes(StandardCharsets.UTF_8));
        if (poster != null) put(zip, POSTER, poster);
        zip.finish();
    }

    private static void put(@NonNull ZipOutputStream zip, @NonNull String name, @NonNull byte[] bytes)
        throws IOException {
        zip.putNextEntry(new ZipEntry(name));
        zip.write(bytes);
        zip.closeEntry();
    }

    /**
     * Whether launcher {@code running} is at least {@code min} (empty: any). Versions are
     * {@code MAJOR.MINOR.PATCH} with an optional {@code -pre.N}, which sorts below its release;
     * a {@code v} prefix and {@code +build} are ignored. A minimum it cannot read is not met. A
     * {@code dev} build reports the version it was cut from, so it may be refused a newer scene.
     */
    public static boolean launcherAtLeast(@NonNull String running, @NonNull String min) {
        if (min.trim().isEmpty()) return true;
        long[] want = version(min);
        long[] have = version(running);
        if (want == null) return false;
        if (have == null) return true;
        for (int i = 0; i < want.length; i++) {
            if (have[i] != want[i]) return have[i] > want[i];
        }
        return true;
    }

    /** Major, minor, patch, then the pre-release number (a release counts as above any). */
    @Nullable
    private static long[] version(@NonNull String text) {
        String t = text.trim();
        if (t.startsWith("v") || t.startsWith("V")) t = t.substring(1);
        int plus = t.indexOf('+');
        if (plus >= 0) t = t.substring(0, plus);
        String pre = null;
        int dash = t.indexOf('-');
        if (dash >= 0) {
            pre = t.substring(dash + 1);
            t = t.substring(0, dash);
        }
        String[] parts = t.split("\\.");
        if (parts.length != 3) return null;
        long[] out = new long[4];
        try {
            for (int i = 0; i < 3; i++) out[i] = Long.parseLong(parts[i]);
            if (pre == null) {
                out[3] = Long.MAX_VALUE;
            } else {
                String digits = pre.replaceAll("[^0-9]", "");
                out[3] = digits.isEmpty() ? 0 : Long.parseLong(digits);
            }
        } catch (NumberFormatException e) {
            return null;
        }
        return out;
    }

    /** Lower-case hex SHA-256 of {@code bytes}, as the gallery's index gives it. */
    @NonNull
    public static String sha256(@NonNull byte[] bytes) {
        try {
            byte[] d = java.security.MessageDigest.getInstance("SHA-256").digest(bytes);
            StringBuilder s = new StringBuilder(d.length * 2);
            for (byte b : d) s.append(String.format(java.util.Locale.ROOT, "%02x", b & 0xff));
            return s.toString();
        } catch (java.security.NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }

    @NonNull
    private static String text(@NonNull JSONObject o, @NonNull String key) {
        Object v = o.opt(key);
        return v instanceof String ? ((String) v).trim() : "";
    }
}
