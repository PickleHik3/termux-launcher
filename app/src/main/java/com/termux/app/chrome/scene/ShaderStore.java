package com.termux.app.chrome.scene;

import android.content.Context;
import android.content.SharedPreferences;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.annotation.WorkerThread;

import android.graphics.BitmapFactory;

import com.termux.app.chrome.FramedPicture;
import com.termux.app.chrome.WallCanvasRecord;
import com.termux.app.chrome.wallpaper.LayeredPhotoWallpaper;
import com.termux.app.wall.WallShaderView;
import com.termux.shared.termux.settings.preferences.TermuxPreferenceConstants.TERMUX_APP;

import org.json.JSONException;
import org.json.JSONObject;

import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;

/**
 * Where shaders and the motion choice live, and the pending marker.
 *
 * <pre>
 * files/wallpaper/shaders/&lt;id&gt;/source.glsl   the user's text, as pasted
 * files/wallpaper/shaders/&lt;id&gt;/source.prev.glsl  the text a Send to AI paste replaced, until its Undo, Done or Close
 * files/wallpaper/shaders/&lt;id&gt;/meta.json     {"name", "quality": full|half|quarter, "rate": 15|30|60, "texture": file name or absent, "depth": file name or absent}
 * files/wallpaper/shaders/&lt;id&gt;/&lt;texture&gt;     the iChannel0 image (the photo), when one is picked
 * files/wallpaper/shaders/&lt;id&gt;/&lt;depth&gt;       the iChannel1 image (its depth image), when there is one
 * files/wallpaper/motion-pending            the applied choice's proof key, cleared after 3 s of drawing it
 * files/wallpaper/motion-proven             the last 8 proof keys that drew 3 s, newest first, one per line: applying one again writes no marker
 * </pre>
 *
 * <p>The choice itself is {@link TERMUX_APP#KEY_WALLPAPER_MOTION} ({@link WallpaperMotion}). The
 * picker applies a shader with {@link #apply} after {@link ShaderCheck} passed.</p>
 */
public final class ShaderStore {

    public static final String WALLPAPER_DIR = "wallpaper";
    static final String SHADERS_DIR = "shaders";
    public static final String SOURCE_FILE = "source.glsl";
    public static final String META_FILE = "meta.json";
    /** The source a Send to AI paste replaced, kept for its Undo. */
    public static final String PREVIOUS_SOURCE_FILE = "source.prev.glsl";
    static final String PENDING_FILE = "motion-pending";
    /**
     * Written by every {@link #apply} (wall time), so re-applying the shader already in use (same
     * {@code wallpaper_motion} string, which SharedPreferences does not report as a change) still
     * reaches the scene's preference listener.
     */
    public static final String KEY_MOTION_APPLIED_AT = "wallpaper_motion_applied_at";
    /** The name a depth image made on the phone is written under, inside the shader's folder. */
    public static final String MADE_DEPTH_FILE = "made-depth.png";
    /** The framed photo the step wrote, until it is adopted as the texture. */
    static final String PENDING_PHOTO_FILE = "framed-photo.part";
    /** A shader or meta file longer than this is not read (a pasted shader is a few KB). */
    static final long MAX_TEXT_BYTES = 1L << 20;

    private ShaderStore() {}

    /** Whose work a shader is, as the file it came in said; kept so sharing it on says so too. */
    public static final class About {
        public static final About NONE = new About("", "", "", "", "");
        @NonNull public final String tagline;
        @NonNull public final String author;
        @NonNull public final String licence;
        @NonNull public final String credit;
        @NonNull public final String source;

        public About(@NonNull String tagline, @NonNull String author, @NonNull String licence,
                     @NonNull String credit, @NonNull String source) {
            this.tagline = tagline;
            this.author = author;
            this.licence = licence;
            this.credit = credit;
            this.source = source;
        }

        @NonNull
        static About read(@NonNull JSONObject o) {
            return new About(o.optString("tagline"), o.optString("author"), o.optString("licence"),
                o.optString("credit"), o.optString("source"));
        }

        /** Puts what is known into {@code o}, under the names a scene file uses. */
        void write(@NonNull JSONObject o) throws JSONException {
            if (!tagline.isEmpty()) o.put("tagline", tagline);
            if (!author.isEmpty()) o.put("author", author);
            if (!licence.isEmpty()) o.put("licence", licence);
            if (!credit.isEmpty()) o.put("credit", credit);
            if (!source.isEmpty()) o.put("source", source);
        }
    }

    /** A shader's settings; immutable. */
    public static final class Meta {
        @NonNull public final String name;
        @NonNull public final ShaderSafety.Quality quality;
        public final int rateHz;
        /** The iChannel0 image's file name inside the shader's folder, or null. */
        @Nullable public final String texture;
        /** The iChannel1 (depth) image's file name inside the shader's folder, or null. */
        @Nullable public final String depth;
        /**
         * Keep moving (ADR 0066): draw at the rate all the time instead of resting between wakes.
         * Absent reads as off, so shaders saved before it rest too.
         */
        public final boolean keepMoving;
        /** Speed, Intensity, Colours and the own knobs' values (ADR 0066). */
        @NonNull public final ShaderKnobs knobs;
        @NonNull public final About about;

        public Meta(@NonNull String name, @NonNull ShaderSafety.Quality quality, int rateHz,
                    @Nullable String texture, @Nullable String depth) {
            this(name, quality, rateHz, texture, depth, false);
        }

        public Meta(@NonNull String name, @NonNull ShaderSafety.Quality quality, int rateHz,
                    @Nullable String texture, @Nullable String depth, boolean keepMoving) {
            this(name, quality, rateHz, texture, depth, keepMoving, ShaderKnobs.DEFAULT);
        }

        public Meta(@NonNull String name, @NonNull ShaderSafety.Quality quality, int rateHz,
                    @Nullable String texture, @Nullable String depth, boolean keepMoving,
                    @NonNull ShaderKnobs knobs) {
            this(name, quality, rateHz, texture, depth, keepMoving, knobs, About.NONE);
        }

        public Meta(@NonNull String name, @NonNull ShaderSafety.Quality quality, int rateHz,
                    @Nullable String texture, @Nullable String depth, boolean keepMoving,
                    @NonNull ShaderKnobs knobs, @NonNull About about) {
            this.about = about;
            this.keepMoving = keepMoving;
            this.knobs = knobs;
            this.name = name;
            this.quality = quality;
            this.rateHz = shaderRateHz(rateHz);
            this.texture = WallpaperMotion.safeName(texture) ? texture : null;
            this.depth = WallpaperMotion.safeName(depth) ? depth : null;
        }

        @NonNull
        public static Meta defaults(@NonNull String name) {
            return new Meta(name, ShaderSafety.Quality.HALF, 30, null, null);
        }

        @NonNull
        public static Meta parse(@Nullable String json, @NonNull String fallbackName) {
            if (json == null) return defaults(fallbackName);
            try {
                JSONObject o = new JSONObject(json);
                return new Meta(o.optString("name", fallbackName),
                    ShaderSafety.Quality.parse(o.optString("quality", "half")),
                    o.optInt("rate", 30), o.has("texture") ? o.optString("texture", null) : null,
                    o.has("depth") ? o.optString("depth", null) : null,
                    o.optBoolean("keepMoving", false), ShaderKnobs.read(o), About.read(o));
            } catch (JSONException e) {
                return defaults(fallbackName);
            }
        }

        @NonNull
        public String toJson() {
            try {
                JSONObject o = new JSONObject();
                o.put("name", name);
                o.put("quality", quality.key());
                o.put("rate", rateHz);
                if (texture != null) o.put("texture", texture);
                if (depth != null) o.put("depth", depth);
                if (keepMoving) o.put("keepMoving", true);
                knobs.write(o);
                about.write(o);
                return o.toString(2);
            } catch (JSONException e) {
                throw new IllegalStateException(e);
            }
        }
    }

    @NonNull
    public static File shadersDir(@NonNull Context context) {
        return new File(new File(context.getFilesDir(), WALLPAPER_DIR), SHADERS_DIR);
    }

    @NonNull
    public static File shaderDir(@NonNull Context context, @NonNull String id) {
        if (!WallpaperMotion.safeName(id)) throw new IllegalArgumentException("bad shader id");
        return new File(shadersDir(context), id);
    }

    @NonNull
    public static File sourceFile(@NonNull Context context, @NonNull String id) {
        return new File(shaderDir(context, id), SOURCE_FILE);
    }

    @NonNull
    public static File metaFile(@NonNull Context context, @NonNull String id) {
        return new File(shaderDir(context, id), META_FILE);
    }

    /** The shader's iChannel0 image, or null when it has none. */
    @Nullable
    public static File textureFile(@NonNull Context context, @NonNull String id, @NonNull Meta meta) {
        return meta.texture == null ? null : new File(shaderDir(context, id), meta.texture);
    }

    /** The shader's iChannel1 (depth) image, or null when it has none. */
    @Nullable
    public static File depthFile(@NonNull Context context, @NonNull String id, @NonNull Meta meta) {
        return meta.depth == null ? null : new File(shaderDir(context, id), meta.depth);
    }

    /** Whether {@code name} is the file a depth image made on the phone is written under. */
    public static boolean isMadeDepth(@Nullable String name) {
        return MADE_DEPTH_FILE.equals(name);
    }

    @WorkerThread
    @NonNull
    public static Meta readMeta(@NonNull Context context, @NonNull String id) {
        return Meta.parse(readText(metaFile(context, id)), id);
    }

    @WorkerThread
    public static void writeMeta(@NonNull Context context, @NonNull String id, @NonNull Meta meta)
        throws IOException {
        writeText(metaFile(context, id), meta.toJson());
    }

    @WorkerThread
    public static void writeSource(@NonNull Context context, @NonNull String id, @NonNull String source)
        throws IOException {
        writeText(sourceFile(context, id), source);
    }

    @NonNull
    public static File previousSourceFile(@NonNull Context context, @NonNull String id) {
        return new File(shaderDir(context, id), PREVIOUS_SOURCE_FILE);
    }

    /**
     * Keeps the saved source beside it before another replaces it, written as the source is.
     *
     * @return false when there was no source to keep
     */
    @WorkerThread
    public static boolean keepPreviousSource(@NonNull Context context, @NonNull String id) throws IOException {
        String source = readText(sourceFile(context, id));
        if (source == null) return false;
        writeText(previousSourceFile(context, id), source);
        return true;
    }

    /** The kept source becomes the source again, in one rename. @return false when none was kept */
    @WorkerThread
    public static boolean restorePreviousSource(@NonNull Context context, @NonNull String id) {
        File previous = previousSourceFile(context, id);
        return previous.isFile() && previous.renameTo(sourceFile(context, id));
    }

    @WorkerThread
    public static void dropPreviousSource(@NonNull Context context, @NonNull String id) {
        //noinspection ResultOfMethodCallIgnored
        previousSourceFile(context, id).delete();
    }

    /** The file's text, or null when it cannot be read. */
    @Nullable
    public static String readText(@NonNull File file) {
        if (!file.isFile() || file.length() > MAX_TEXT_BYTES) return null;
        try (java.io.FileInputStream in = new java.io.FileInputStream(file)) {
            java.io.ByteArrayOutputStream out = new java.io.ByteArrayOutputStream((int) file.length());
            byte[] buf = new byte[8192];
            int n;
            while ((n = in.read(buf)) > 0) out.write(buf, 0, n);
            return new String(out.toByteArray(), StandardCharsets.UTF_8);
        } catch (IOException | RuntimeException e) {
            return null;
        }
    }

    private static void writeText(@NonNull File file, @NonNull String text) throws IOException {
        File dir = file.getParentFile();
        if (dir != null && !dir.isDirectory() && !dir.mkdirs()) throw new IOException("cannot make " + dir);
        File staged = new File(file.getPath() + ".tmp");
        try (FileOutputStream out = new FileOutputStream(staged, false)) {
            out.write(text.getBytes(StandardCharsets.UTF_8));
            out.getFD().sync();
        }
        if (!staged.renameTo(file)) throw new IOException("cannot replace " + file);
    }

    // ---- Saved shaders: list, new id, delete, texture (the picker's needs) ---------------------

    /** The video rate (15 / 30 / 60): a key of the app's own preferences, read by the video source. */
    public static final String KEY_VIDEO_RATE = "wallpaper_video_rate_hz";

    /** One saved shader as the list shows it. */
    public static final class Entry {
        @NonNull public final String id;
        @NonNull public final String name;

        public Entry(@NonNull String id, @NonNull String name) {
            this.id = id;
            this.name = name;
        }
    }

    /** A new shader id: safe as a folder name, unique in practice. */
    @NonNull
    public static String newId() {
        return "s" + Long.toString(System.currentTimeMillis(), 36)
            + Integer.toString(new java.util.Random().nextInt(36 * 36), 36);
    }

    /** The saved shaders (those with a source file), by name. */
    @WorkerThread
    @NonNull
    public static java.util.List<Entry> list(@NonNull Context context) {
        java.util.ArrayList<Entry> out = new java.util.ArrayList<>();
        File[] dirs = shadersDir(context).listFiles();
        if (dirs == null) return out;
        for (File dir : dirs) {
            String id = dir.getName();
            if (!dir.isDirectory() || !WallpaperMotion.safeName(id) || !new File(dir, SOURCE_FILE).isFile()) continue;
            out.add(new Entry(id, readMeta(context, id).name));
        }
        java.util.Collections.sort(out, (a, b) -> {
            int c = a.name.compareToIgnoreCase(b.name);
            return c != 0 ? c : a.id.compareTo(b.id);
        });
        return out;
    }

    /** Removes the shader's folder: source, settings, photo and depth image. */
    @WorkerThread
    public static void delete(@NonNull Context context, @NonNull String id) {
        File dir = shaderDir(context, id);
        // The source first: without it the folder is no shader, whatever else is left of it.
        //noinspection ResultOfMethodCallIgnored
        sourceFile(context, id).delete();
        File[] files = dir.listFiles();
        if (files != null) {
            for (File f : files) {
                //noinspection ResultOfMethodCallIgnored
                f.delete();
            }
        }
        //noinspection ResultOfMethodCallIgnored
        dir.delete();
    }

    /**
     * Copies the picked image into the shader's folder as its iChannel0 texture and returns the
     * file name to store in {@link Meta#texture}. The previous texture file goes. The stored name
     * is never the shader's depth image ({@code depthName}) nor {@link #MADE_DEPTH_FILE}.
     *
     * @param displayName the picked file's name, used (cleaned) as the stored name
     */
    @WorkerThread
    @NonNull
    public static String importTexture(@NonNull Context context, @NonNull String id, @NonNull android.net.Uri uri,
                                       @Nullable String displayName, @Nullable String previous,
                                       @Nullable String depthName) throws IOException {
        return importImage(context, id, uri, textureName(displayName), "photo-", previous, depthName);
    }

    /**
     * Copies the picked image into the shader's folder as its iChannel1 depth image and returns the
     * file name to store in {@link Meta#depth}. The previous depth file goes. The stored name is
     * never the photo's ({@code photoName}) nor {@link #MADE_DEPTH_FILE}.
     */
    @WorkerThread
    @NonNull
    public static String importDepth(@NonNull Context context, @NonNull String id, @NonNull android.net.Uri uri,
                                     @Nullable String displayName, @Nullable String previousDepth,
                                     @Nullable String photoName) throws IOException {
        return importImage(context, id, uri, textureName(displayName), "depth-", previousDepth, photoName);
    }

    /** The one copy: the cleaned name, prefixed when it would take the other image's name. */
    @NonNull
    private static String importImage(@NonNull Context context, @NonNull String id, @NonNull android.net.Uri uri,
                                      @NonNull String cleaned, @NonNull String clashPrefix,
                                      @Nullable String previous, @Nullable String other) throws IOException {
        String name = storedName(cleaned, clashPrefix, other);
        File dir = shaderDir(context, id);
        if (!dir.isDirectory() && !dir.mkdirs()) throw new IOException("cannot make " + dir);
        File target = new File(dir, name);
        File staged = new File(dir, name + ".tmp");
        try (java.io.InputStream in = context.getContentResolver().openInputStream(uri);
             FileOutputStream out = new FileOutputStream(staged, false)) {
            if (in == null) throw new IOException("cannot open " + uri);
            byte[] buf = new byte[16384];
            int n;
            while ((n = in.read(buf)) > 0) out.write(buf, 0, n);
        }
        if (previous != null && !previous.equals(name) && WallpaperMotion.safeName(previous)) {
            FramedPicture.delete(new File(dir, previous));
        }
        // A picture copied as it is has no framing: a record of an older picture by this name goes.
        if (!FramedPicture.move(staged, target)) throw new IOException("cannot replace " + target);
        return name;
    }

    /** The stored name for {@code cleaned}: prefixed when it would take the other image's name or the made depth's. */
    @NonNull
    private static String storedName(@NonNull String cleaned, @NonNull String clashPrefix, @Nullable String other) {
        String name = cleaned;
        if (name.equals(other) || isMadeDepth(name)) {
            int keep = Math.min(name.length(), 64 - clashPrefix.length());
            name = textureName(clashPrefix + name.substring(name.length() - keep));
        }
        return name;
    }

    /**
     * Where the framing step writes a shader photo kept whole; its home view record goes beside
     * it. A name no {@link #textureName} can make, so it never clashes with an image.
     */
    @NonNull
    public static File pendingPhoto(@NonNull Context context, @NonNull String id) {
        return new File(shaderDir(context, id), PENDING_PHOTO_FILE);
    }

    /** Forgets a framed photo the user did not apply. */
    @WorkerThread
    public static void discardPendingPhoto(@NonNull Context context, @NonNull String id) {
        File pending = pendingPhoto(context, id);
        FramedPicture.delete(pending);
    }

    /**
     * The framed photo the step wrote becomes the shader's iChannel0 texture under the cleaned
     * name of the picked file, its home view record beside it, and the name to store in
     * {@link Meta#texture} comes back. Naming follows {@link #importTexture}.
     */
    @WorkerThread
    @NonNull
    public static String adoptPendingPhoto(@NonNull Context context, @NonNull String id,
                                           @Nullable String displayName, @Nullable String depthName)
        throws IOException {
        File pending = pendingPhoto(context, id);
        if (!pending.isFile()) throw new IOException("no framed photo for " + id);
        String name = storedName(textureName(displayName), "photo-", depthName);
        File target = new File(shaderDir(context, id), name);
        if (!FramedPicture.move(pending, target)) throw new IOException("cannot replace " + target);
        return name;
    }

    /**
     * The shader photo's home view as fractions of the photo ({@code {left, top, right, bottom}},
     * top-left origin), or null for a photo set without framing, which the shader is told the
     * centre cover of. Reads the record and the picture's size, a few hundred bytes.
     */
    @WorkerThread
    @Nullable
    public static float[] photoHome(@Nullable File texture) {
        if (texture == null || !texture.isFile()) return null;
        BitmapFactory.Options bounds = new BitmapFactory.Options();
        bounds.inJustDecodeBounds = true;
        BitmapFactory.decodeFile(texture.getPath(), bounds);
        if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null;
        WallCanvasRecord record = WallCanvasRecord.read(texture, bounds.outWidth, bounds.outHeight);
        if (record == null) return null;
        float[] home = new float[4];
        return WallShaderView.homeFractionsInto(record.pictureWidth, record.pictureHeight, record.home,
            home) ? home : null;
    }

    /** Deletes the image file {@code name} (photo or depth) of shader {@code id}, and the home view record beside it. */
    @WorkerThread
    public static void removeTexture(@NonNull Context context, @NonNull String id, @Nullable String name) {
        if (name == null || !WallpaperMotion.safeName(name)) return;
        File file = new File(shaderDir(context, id), name);
        FramedPicture.delete(file);
    }

    /** A stored texture name from a picked file's name: one safe segment that cannot clash with the shader files. */
    @NonNull
    static String textureName(@Nullable String displayName) {
        StringBuilder b = new StringBuilder();
        String raw = displayName == null ? "" : displayName.trim();
        for (int i = 0; i < raw.length(); i++) {
            char c = raw.charAt(i);
            b.append(c == '/' || c == '\\' || c == ':' || c < 0x20 ? '_' : c);
        }
        String n = b.toString();
        if (n.length() > 64) n = n.substring(n.length() - 64);
        if (n.isEmpty() || n.startsWith(".") || n.equals(SOURCE_FILE) || n.equals(META_FILE) || n.equals(MADE_DEPTH_FILE)
            || n.equals(PREVIOUS_SOURCE_FILE) || n.equals(ShaderLayeredLink.FILE)
            || n.endsWith(".tmp")) {
            return "texture";
        }
        return WallpaperMotion.safeName(n) ? n : "texture";
    }

    /** A shader's frame rate: 0 (Still), 15, 30 or 60; anything else is 30. */
    public static int shaderRateHz(int hz) {
        return hz == 0 || hz == 15 || hz == 60 ? hz : SceneFramePolicy.DEFAULT_RATE_HZ;
    }

    public static int readVideoRate(@NonNull SharedPreferences prefs) {
        int v = prefs.getInt(KEY_VIDEO_RATE, 30);
        return v == 15 || v == 60 ? v : 30;
    }

    public static void writeVideoRate(@NonNull SharedPreferences prefs, int hz) {
        prefs.edit().putInt(KEY_VIDEO_RATE, hz == 15 || hz == 60 ? hz : 30).apply();
    }

    // ---- The motion choice and the pending marker --------------------------------------------

    @NonNull
    public static WallpaperMotion readMotion(@NonNull SharedPreferences prefs) {
        return WallpaperMotion.parse(prefs.getString(TERMUX_APP.KEY_WALLPAPER_MOTION,
            TERMUX_APP.DEFAULT_VALUE_WALLPAPER_MOTION));
    }

    /**
     * Makes {@code motion} the active choice. A moving choice writes the pending marker first,
     * holding its {@link #proofKey}, so a crash before it has drawn {@link ShaderSafety#PENDING_CLEAR_MS}
     * reverts to photo at the next start; a choice whose content already drew that long (the proven
     * key) writes none, as it is not on trial. A photo clears the marker and keeps the proven key:
     * going back to that same content later needs no new trial. A moving choice also ends a Layered
     * photo: it is a photo's.
     */
    public static void apply(@NonNull Context context, @NonNull SharedPreferences prefs,
                             @NonNull WallpaperMotion motion) {
        if (motion.moves()) {
            String key = proofKey(context, motion);
            synchronized (PENDING_LOCK) {
                // A marker left by another choice guards what is no longer active: it goes too.
                if (readProven(context).contains(key)) clearPending(context);
                else writePending(context, key);
            }
            LayeredPhotoWallpaper.forget(prefs);
        } else {
            clearPending(context);
        }
        prefs.edit().putString(TERMUX_APP.KEY_WALLPAPER_MOTION, motion.format())
            .putLong(KEY_MOTION_APPLIED_AT, System.currentTimeMillis()).apply();
    }

    /** Holds the last {@link #PROVEN_MAX} {@link #proofKey}s a layer drew {@link ShaderSafety#PENDING_CLEAR_MS} with. */
    static final String PROVEN_FILE = "motion-proven";
    /** How many proven keys are kept; the oldest beyond it is forgotten. */
    static final int PROVEN_MAX = 8;
    /** The marker and the proven keys change together: an apply on main, a proof on the render thread. */
    private static final Object PENDING_LOCK = new Object();

    /** Whether the files {@code motion} plays are still here; a photo needs none. */
    public static boolean installed(@NonNull Context context, @NonNull WallpaperMotion motion) {
        if (!motion.moves()) return true;
        if (motion.id == null) return false;
        return motion.kind == WallpaperMotion.Kind.SHADER ? sourceFile(context, motion.id).isFile() : VideoImport.file(context, motion.id).isFile();
    }

    /**
     * What a moving choice plays, as one line: its stored form plus the stamps of the files it reads
     * (a shader's source with its length, photo and depth image; a video's import record, or the file
     * itself for an import from before records). An edited source or a new import is a new key.
     * A few stat calls; main thread or the render thread once per layer.
     */
    @NonNull
    static String proofKey(@NonNull Context context, @NonNull WallpaperMotion motion) {
        String format = motion.format();
        if (motion.id == null) return proofKey(format);
        if (motion.kind == WallpaperMotion.Kind.SHADER) {
            Meta meta = readMeta(context, motion.id);
            File source = sourceFile(context, motion.id);
            File texture = textureFile(context, motion.id, meta);
            File depth = depthFile(context, motion.id, meta);
            // The photo's and depth image's names too: another image with the same time is another key.
            return proofKey(format, source.lastModified(), source.length(),
                texture == null ? 0L : texture.lastModified(), depth == null ? 0L : depth.lastModified())
                + '|' + keyText(meta.texture) + '|' + keyText(meta.depth);
        }
        if (motion.kind == WallpaperMotion.Kind.VIDEO) {
            File record = new File(VideoImport.dir(context), VideoVariants.META_FILE);
            File stamp = record.isFile() ? record : VideoImport.file(context, motion.id);
            return proofKey(format, stamp.lastModified(), stamp.length());
        }
        return proofKey(format);
    }

    /** {@code format|fact,fact,...}: pure. */
    @NonNull
    static String proofKey(@NonNull String format, @NonNull long... facts) {
        StringBuilder sb = new StringBuilder(format.length() + 16 * facts.length + 1).append(format).append('|');
        for (int i = 0; i < facts.length; i++) {
            if (i > 0) sb.append(',');
            sb.append(facts[i]);
        }
        return sb.toString();
    }

    /**
     * A file name as key text: empty when absent; control characters, '|', ',' and '%' are written
     * as %XX, so two different names never share a key.
     */
    @NonNull
    static String keyText(@Nullable String name) {
        if (name == null) return "";
        StringBuilder sb = new StringBuilder(name.length());
        for (int i = 0; i < name.length(); i++) {
            char c = name.charAt(i);
            if (c < 0x20 || c == 0x7f || c == '|' || c == ',' || c == '%') {
                sb.append('%').append(Character.forDigit((c >> 4) & 0xf, 16))
                    .append(Character.forDigit(c & 0xf, 16));
            } else {
                sb.append(c);
            }
        }
        return sb.toString();
    }

    /** {@code current} with {@code key} moved or added at the front, at most {@code max} long: pure. */
    @NonNull
    static List<String> provenWith(@NonNull List<String> current, @NonNull String key, int max) {
        List<String> out = new ArrayList<>(Math.min(max, current.size() + 1));
        out.add(key);
        for (String k : current) {
            if (out.size() >= max) break;
            if (!k.equals(key)) out.add(k);
        }
        return out;
    }

    /** The proven keys, newest first; empty when there are none. A one-line file is a set of one. */
    @NonNull
    private static List<String> readProven(@NonNull Context context) {
        List<String> keys = new ArrayList<>();
        String text = readSmall(provenFile(context));
        if (text == null) return keys;
        for (String line : text.split("\n")) {
            String k = line.trim();
            if (!k.isEmpty()) keys.add(k);
        }
        return keys;
    }

    /**
     * A layer built for {@code key} drew {@link ShaderSafety#PENDING_CLEAR_MS}: the key is proven,
     * and the marker goes only when it is this apply's (or a marker from before keys, which is
     * empty). A marker a newer apply wrote stays. Render thread, once per layer.
     */
    static void proved(@NonNull Context context, @NonNull String key) {
        synchronized (PENDING_LOCK) {
            File proven = provenFile(context);
            // Proven first: a stop between the two leaves a marker naming a proven key, which is stale.
            List<String> keys = readProven(context);
            if (keys.isEmpty() || !keys.get(0).equals(key)) {
                writeSmall(proven, String.join("\n", provenWith(keys, key, PROVEN_MAX)));
            }
            File marker = pendingFile(context);
            if (!marker.isFile()) return;
            String held = readSmall(marker);
            if (held == null || held.isEmpty() || held.equals(key)) clearPending(context);
        }
    }

    /** True when a marker holds a key that has since been proven: it guards nothing. */
    static boolean pendingIsStale(@NonNull Context context) {
        synchronized (PENDING_LOCK) {
            String held = readSmall(pendingFile(context));
            return held != null && !held.isEmpty() && readProven(context).contains(held);
        }
    }

    @NonNull
    static File pendingFile(@NonNull Context context) {
        return new File(new File(context.getFilesDir(), WALLPAPER_DIR), PENDING_FILE);
    }

    @NonNull
    static File provenFile(@NonNull Context context) {
        return new File(new File(context.getFilesDir(), WALLPAPER_DIR), PROVEN_FILE);
    }

    static void writePending(@NonNull Context context, @NonNull String key) {
        // No marker on failure: a crash would not revert, which is how it was before the guard.
        writeSmall(pendingFile(context), key);
        // A new choice is not on trial until a layer starts for it.
        //noinspection ResultOfMethodCallIgnored
        armedFile(context).delete();
    }

    static boolean hasPending(@NonNull Context context) {
        return pendingFile(context).isFile();
    }

    static void clearPending(@NonNull Context context) {
        //noinspection ResultOfMethodCallIgnored
        pendingFile(context).delete();
        //noinspection ResultOfMethodCallIgnored
        armedFile(context).delete();
    }

    /**
     * A layer is starting for the marked choice: from now a crash before it proves itself is the
     * choice's doing. A choice that never got to play (Live blur off) is not on trial, and the next
     * start leaves it be ({@link #pendingArmed}).
     */
    static void armPending(@NonNull Context context) {
        synchronized (PENDING_LOCK) {
            if (hasPending(context) && !pendingArmed(context)) writeSmall(armedFile(context), "1");
        }
    }

    /** Whether a layer started for the marked choice ({@link #armPending}). */
    static boolean pendingArmed(@NonNull Context context) {
        return armedFile(context).isFile();
    }

    @NonNull
    static File armedFile(@NonNull Context context) {
        return new File(new File(context.getFilesDir(), WALLPAPER_DIR), PENDING_FILE + "-armed");
    }

    private static void writeSmall(@NonNull File file, @NonNull String text) {
        File dir = file.getParentFile();
        if (dir != null) dir.mkdirs();
        try (FileOutputStream out = new FileOutputStream(file, false)) {
            out.write(text.getBytes(StandardCharsets.UTF_8));
        } catch (IOException ignored) {
            // Best effort: a missing marker or record only loses a guard or a skip.
        }
    }

    /** The file's text, trimmed; null when it is missing, unreadable or longer than eight keys can be. */
    @Nullable
    private static String readSmall(@NonNull File file) {
        if (!file.isFile() || file.length() > 16384L) return null;
        try {
            return new String(java.nio.file.Files.readAllBytes(file.toPath()), StandardCharsets.UTF_8).trim();
        } catch (IOException | RuntimeException e) {
            return null;
        }
    }
}
