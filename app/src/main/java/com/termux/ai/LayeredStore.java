package com.termux.ai;

import android.content.Context;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.annotation.WorkerThread;

import org.json.JSONException;
import org.json.JSONObject;

import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * Where a Layered photo's files live, beside the shaders: one folder per Layered
 * photo, new id per make.
 *
 * <pre>
 * files/wallpaper/layered/&lt;id&gt;/photo.&lt;ext&gt;   the photo as given to the make (the original extension)
 * files/wallpaper/layered/&lt;id&gt;/depth.png        the depth map: 8-bit grey, white = near
 * files/wallpaper/layered/&lt;id&gt;/subject.png      the Subject mask: 8-bit grey at the photo's aspect, white = front
 * files/wallpaper/layered/&lt;id&gt;/background.png   the photo with the area behind the matte filled
 * files/wallpaper/layered/&lt;id&gt;/matte.png        the front refined against the photo at the background's size ({@link LayeredLayers})
 * files/wallpaper/layered/&lt;id&gt;/choices.json     {@link Choices}: how the front was found and what was chosen
 * files/wallpaper/layered/&lt;id&gt;/objects.bin      what tap-to-choose found in the photo ({@link SamEmbedding}), when it ran
 * files/wallpaper/layered/&lt;id&gt;/subject-auto.png the automatic subject mask, once taps edited subject.png
 * files/wallpaper/layered/&lt;id&gt;/tap-&lt;n&gt;.png       each tap's object ({@link LayeredTaps})
 * </pre>
 *
 * <p>A folder is a made Layered photo once its choices say {@code made}; until then it is a make in
 * progress or a failed one that a retry with the same id resumes from the files it already holds
 * ({@link #held}). Removing the Layered photo is {@link #delete}: the folder and everything in it.
 * The plain Photo kind keeps its single managed picture elsewhere and is not touched here. The
 * File-based methods carry no Context so the making job tests on plain files.</p>
 */
public final class LayeredStore {
    static final String WALLPAPER_DIR = "wallpaper";
    static final String LAYERED_DIR = "layered";
    public static final String PHOTO_BASE = "photo";

    /**
     * The name the user's framing is kept under in a folder: its home view record
     * ({@link com.termux.app.chrome.WallCanvasRecord#fileFor}) names the home view in the folder's
     * photo's pixels. A make writes it from the record beside the photo it is given, so a folder
     * made of a framed photo always holds it; one made from the shell is framed by the default.
     */
    public static final String HOME_VIEW_FILE = "home";
    public static final String DEPTH_FILE = "depth.png";
    public static final String SUBJECT_FILE = "subject.png";
    public static final String BACKGROUND_FILE = "background.png";
    /**
     * The front as drawn: {@link #SUBJECT_FILE} refined against the photo's own edges at the
     * background's size ({@link LayeredLayers#writeIn}). Derived; a photo made before it has none
     * until {@link LayeredLayers#ensureCurrent} makes it.
     */
    public static final String MATTE_FILE = "matte.png";
    public static final String CHOICES_FILE = "choices.json";
    /** The automatic subject mask, kept unchanged once taps have edited {@link #SUBJECT_FILE}. */
    public static final String SUBJECT_AUTO_FILE = "subject-auto.png";
    /** The choices' schema; a file written by a newer schema reads as not made. */
    public static final int SCHEMA_VERSION = 1;
    /** A choices file longer than this is not read (it is a few hundred bytes). */
    static final long MAX_CHOICES_BYTES = 1L << 16;

    /** How the front (the subject mask) was found. */
    public enum Front {
        /** The subject model's mask. */
        SUBJECT("subject"),
        /** The depth map cut at a level, where no subject model runs. */
        DEPTH("depth"),
        /** No front was made yet. */
        NONE("none");

        @NonNull public final String stored;

        Front(@NonNull String stored) {
            this.stored = stored;
        }

        @NonNull
        public static Front parse(@Nullable String value) {
            for (Front front : values()) {
                if (front.stored.equals(value)) return front;
            }
            return NONE;
        }
    }

    /**
     * The wallpaper clock as the user set it on the making screen, saved inside {@link Choices}
     * under {@code "clock"}; immutable. A choices file without one (made before the clock existed)
     * reads as {@link #OFF}; a new make starts at {@link #NEW_MAKE}. Size and height are shares of
     * the home view ({@code com.termux.app.wall.WallpaperClockPolicy} owns their meaning and
     * range); the face is a Clock face key; colour 0 means "from the photo".
     */
    public static final class Clock {
        /** The face a new clock starts on: Minimal, the thin large digits. */
        public static final String DEFAULT_FACE = "minimal";
        public static final float DEFAULT_SIZE = 0.72f;
        public static final float DEFAULT_HEIGHT = 0.2f;
        /** Where a clock stands across the home view when nothing moved it: the middle. */
        public static final float DEFAULT_ACROSS = 0.5f;

        /** No clock: what a Layered photo made before the clock reads as. */
        public static final Clock OFF = new Clock(false, DEFAULT_FACE, DEFAULT_SIZE, DEFAULT_HEIGHT, 0, 0, false);
        /** What a new make starts with: on, coloured from the photo, no date. */
        public static final Clock NEW_MAKE = new Clock(true, DEFAULT_FACE, DEFAULT_SIZE, DEFAULT_HEIGHT, 0, 0,
            false);

        public final boolean on;
        @NonNull public final String face;
        /** The clock's width as a share of the home view's, 0..1. */
        public final float size;
        /** Where the clock's centre stands, as a share of the home view's height from its top, 0..1. */
        public final float height;
        /** Where the clock's centre stands, as a share of the home view's width from its left, 0..1. */
        public final float across;
        /** The colour the user picked (opaque ARGB), or 0 for the colour measured from the photo. */
        public final int colour;
        /** The colour last measured from the photo for this size and height; 0 when not measured yet. */
        public final int measured;
        /** A date line under the time. */
        public final boolean date;

        /** A clock in the middle across the home view. */
        public Clock(boolean on, @NonNull String face, float size, float height, int colour, int measured,
                     boolean date) {
            this(on, face, size, height, DEFAULT_ACROSS, colour, measured, date);
        }

        public Clock(boolean on, @NonNull String face, float size, float height, float across, int colour,
                     int measured, boolean date) {
            this.on = on;
            this.face = face.isEmpty() ? DEFAULT_FACE : face;
            this.size = unit(size, DEFAULT_SIZE);
            this.height = unit(height, DEFAULT_HEIGHT);
            this.across = unit(across, DEFAULT_ACROSS);
            this.colour = colour == 0 ? 0 : colour | 0xFF000000;
            this.measured = measured == 0 ? 0 : measured | 0xFF000000;
            this.date = date;
        }

        /** True when the colour is measured from the photo. */
        public boolean fromPhoto() {
            return colour == 0;
        }

        /** This clock turned {@code value} on or off. */
        @NonNull public Clock withOn(boolean value) {
            return new Clock(value, face, size, height, across, colour, measured, date);
        }

        /** This clock in face {@code value}. */
        @NonNull public Clock withFace(@NonNull String value) {
            return new Clock(on, value, size, height, across, colour, measured, date);
        }

        /** This clock at size {@code value} (0..1); the colour measured for the old box no longer stands. */
        @NonNull public Clock withSize(float value) {
            return new Clock(on, face, value, height, across, colour, measured, date);
        }

        /** This clock with its centre at ({@code acrossValue}, {@code heightValue}) of the home view. */
        @NonNull public Clock withPlace(float acrossValue, float heightValue) {
            return new Clock(on, face, size, heightValue, acrossValue, colour, measured, date);
        }

        /** This clock at size {@code sizeValue} with its centre at ({@code acrossValue}, {@code heightValue}). */
        @NonNull public Clock withBox(float sizeValue, float acrossValue, float heightValue) {
            return new Clock(on, face, sizeValue, heightValue, acrossValue, colour, measured, date);
        }

        /** This clock in colour {@code value} (0: from the photo), measured afresh. */
        @NonNull public Clock withColour(int value) {
            return new Clock(on, face, size, height, across, value, 0, date);
        }

        /** This clock with {@code value} as the colour last measured from the photo. */
        @NonNull public Clock withMeasured(int value) {
            return new Clock(on, face, size, height, across, colour, value, date);
        }

        /** This clock with a date line under the time or without. */
        @NonNull public Clock withDate(boolean value) {
            return new Clock(on, face, size, height, across, colour, measured, value);
        }

        @Override
        public boolean equals(Object o) {
            if (!(o instanceof Clock)) return false;
            Clock that = (Clock) o;
            return on == that.on && face.equals(that.face) && size == that.size && height == that.height
                && across == that.across && colour == that.colour && measured == that.measured
                && date == that.date;
        }

        @Override
        public int hashCode() {
            return java.util.Arrays.hashCode(new Object[] {on, face, size, height, across, colour, measured, date});
        }

        @NonNull
        JSONObject toJson() throws JSONException {
            JSONObject json = new JSONObject().put("on", on).put("face", face).put("size", (double) size)
                .put("height", (double) height).put("across", (double) across).put("date", date);
            if (colour != 0) json.put("colour", colour);
            if (measured != 0) json.put("measured", measured);
            return json;
        }

        /** The clock {@code json} holds; {@link #OFF} for none. */
        @NonNull
        static Clock parse(@Nullable JSONObject json) {
            if (json == null) return OFF;
            return new Clock(json.optBoolean("on", false), json.optString("face", DEFAULT_FACE),
                (float) json.optDouble("size", DEFAULT_SIZE), (float) json.optDouble("height", DEFAULT_HEIGHT),
                (float) json.optDouble("across", DEFAULT_ACROSS), json.optInt("colour", 0),
                json.optInt("measured", 0), json.optBoolean("date", false));
        }

        private static float unit(float value, float fallback) {
            if (Float.isNaN(value) || Float.isInfinite(value)) return fallback;
            return Math.max(0f, Math.min(1f, value));
        }
    }

    /** What the make and the user chose, saved as {@link #CHOICES_FILE}; immutable. */
    public static final class Choices {
        /**
         * Parallax's strength when nothing set it, 0..1 of the most it moves: a new make's, and a
         * file's from before the strength was saved: the subject moves 0.4 of what it moved before
         * the strength existed (the whole), which showed too much of the filled background.
         */
        public static final float DEFAULT_PARALLAX = 0.4f;

        @NonNull public final Front front;
        /** The subject model that made the mask ({@code ormbg}, {@code u2net}); empty when it was not a model. */
        @NonNull public final String model;
        /**
         * The depth-cut level 0..1 when {@link #front} is {@link Front#DEPTH}; NaN otherwise. The
         * front is what the taps change: the subject a model found, or the depth map cut here.
         */
        public final float level;
        /** The mask covers too little to be a front: the clock is drawn on top and the background is the photo. */
        public final boolean empty;
        /** Every layer is saved: the Layered photo can be opened without running a model. */
        public final boolean made;
        public final long createdAtMs;
        /**
         * The saved mask is decisive ({@link LayeredMath#harden}): solid or nothing, a short soft edge.
         * False for a photo made before that, whose soft mask draws half-transparent; the making job
         * re-makes such a photo from its saved photo.
         */
        public final boolean hard;
        /** The wallpaper clock; {@link Clock#OFF} for a file without one. */
        @NonNull public final Clock clock;
        /** Parallax (Wallpaper tilt): the layers move as the phone is tilted; false for a file without it. */
        public final boolean tilt;
        /** How far Parallax moves the layers, 0..1 of its most; {@link #DEFAULT_PARALLAX} for a file without it. */
        public final float parallax;
        /**
         * The taps that edited the front, in order ({@link LayeredTaps}); empty for a file without
         * them. Once the front is not the found subject as made (taps, or a depth cut chosen over
         * it), {@link #SUBJECT_AUTO_FILE} holds the found subject and {@link #SUBJECT_FILE} the front.
         */
        @NonNull public final List<LayeredTaps.Tap> taps;
        /** The same flat photo goes on the lock screen too; true for a file without it. */
        public final boolean lock;
        /**
         * Which way {@link #MATTE_FILE} and {@link #BACKGROUND_FILE} were derived from the front
         * ({@link LayeredLayers#EDGES}); 0 for a file from before the matte, whose background was
         * filled behind the mask itself. {@link LayeredLayers#ensureCurrent} makes them again when
         * this is older than the current way.
         */
        public final int edges;

        public Choices(@NonNull Front front, @NonNull String model, float level, boolean empty, boolean made,
                       long createdAtMs, boolean hard, @NonNull Clock clock) {
            // A new make: Parallax and Set lock screen start off; the lock screen changes only when
            // the user asks.
            this(front, model, level, empty, made, createdAtMs, hard, clock, false, false,
                Collections.<LayeredTaps.Tap>emptyList());
        }

        public Choices(@NonNull Front front, @NonNull String model, float level, boolean empty, boolean made,
                       long createdAtMs, boolean hard, @NonNull Clock clock, boolean tilt, boolean lock,
                       @NonNull List<LayeredTaps.Tap> taps) {
            this(front, model, level, empty, made, createdAtMs, hard, clock, tilt, DEFAULT_PARALLAX, lock, taps,
                0);
        }

        /** Every field; the one constructor each copy goes through, so none is dropped on the way. */
        public Choices(@NonNull Front front, @NonNull String model, float level, boolean empty, boolean made,
                       long createdAtMs, boolean hard, @NonNull Clock clock, boolean tilt, float parallax,
                       boolean lock, @NonNull List<LayeredTaps.Tap> taps, int edges) {
            this.lock = lock;
            this.tilt = tilt;
            this.parallax = strength(parallax);
            this.front = front;
            this.model = model;
            this.level = level;
            this.empty = empty;
            this.made = made;
            this.createdAtMs = createdAtMs;
            this.hard = hard;
            this.clock = clock;
            this.taps = Collections.unmodifiableList(new ArrayList<>(taps));
            this.edges = Math.max(0, edges);
        }

        /**
         * True when the photo keeps a subject a model found, to draw or to go back to: its front is
         * that subject (with or without taps), or a depth cut chosen over it, which leaves
         * {@link #model} and {@link #SUBJECT_AUTO_FILE} in place. A make that found none has neither.
         */
        public boolean foundSubject() {
            return front == Front.SUBJECT || !model.isEmpty();
        }

        /** These choices with {@code next} as the taps and {@code nowEmpty} as whether the front is empty. */
        @NonNull
        public Choices withTaps(@NonNull List<LayeredTaps.Tap> next, boolean nowEmpty) {
            return new Choices(front, model, level, nowEmpty, made, createdAtMs, hard, clock, tilt, parallax, lock,
                next, edges);
        }

        /**
         * These choices with a new front: what it stands on ({@code nextFront}, at {@code nextLevel}
         * for a depth cut, NaN otherwise), whether it is empty, and the taps over it.
         */
        @NonNull
        public Choices withFront(@NonNull Front nextFront, float nextLevel, boolean nowEmpty,
                                 @NonNull List<LayeredTaps.Tap> next) {
            return new Choices(nextFront, model, nextLevel, nowEmpty, made, createdAtMs, hard, clock, tilt, parallax,
                lock, next, edges);
        }

        /** Choices with no wallpaper clock. */
        public Choices(@NonNull Front front, @NonNull String model, float level, boolean empty, boolean made,
                       long createdAtMs, boolean hard) {
            this(front, model, level, empty, made, createdAtMs, hard, Clock.OFF);
        }

        /** These choices with {@code next} as the wallpaper clock. */
        @NonNull
        public Choices withClock(@NonNull Clock next) {
            return new Choices(front, model, level, empty, made, createdAtMs, hard, next, tilt, parallax, lock, taps,
                edges);
        }

        /** These choices with Parallax {@code on} or off. */
        @NonNull
        public Choices withTilt(boolean on) {
            return new Choices(front, model, level, empty, made, createdAtMs, hard, clock, on, parallax, lock, taps,
                edges);
        }

        /** These choices with Parallax's strength {@code value} (0..1). */
        @NonNull
        public Choices withParallax(float value) {
            return new Choices(front, model, level, empty, made, createdAtMs, hard, clock, tilt, value, lock, taps,
                edges);
        }

        /** These choices with the lock screen option {@code on} or off. */
        @NonNull
        public Choices withLock(boolean on) {
            return new Choices(front, model, level, empty, made, createdAtMs, hard, clock, tilt, parallax, on, taps,
                edges);
        }

        /** These choices with the matte and background derived the {@code value} way ({@link LayeredLayers#EDGES}). */
        @NonNull
        public Choices withEdges(int value) {
            return new Choices(front, model, level, empty, made, createdAtMs, hard, clock, tilt, parallax, lock, taps,
                value);
        }

        /** Choices whose mask is not hardened (the schema before {@link #hard}). */
        public Choices(@NonNull Front front, @NonNull String model, float level, boolean empty, boolean made,
                       long createdAtMs) {
            this(front, model, level, empty, made, createdAtMs, false);
        }

        @NonNull
        public Choices madeNow() {
            return new Choices(front, model, level, empty, true, createdAtMs, hard, clock, tilt, parallax, lock, taps,
                edges);
        }

        @NonNull
        public String toJson() {
            try {
                JSONObject json = new JSONObject().put("version", SCHEMA_VERSION).put("front", front.stored)
                    .put("model", model).put("empty", empty).put("made", made).put("createdAt", createdAtMs)
                    .put("hard", hard).put("clock", clock.toJson()).put("tilt", tilt)
                    .put("parallax", (double) parallax).put("lock", lock).put("edges", edges);
                if (!Float.isNaN(level)) json.put("level", (double) level);
                if (!taps.isEmpty()) json.put("taps", LayeredTaps.toJson(taps));
                return json.toString();
            } catch (JSONException e) {
                throw new IllegalStateException(e);
            }
        }

        /** The choices {@code text} holds; null when it is not this schema's JSON. */
        @Nullable
        public static Choices parse(@Nullable String text) {
            if (text == null) return null;
            try {
                JSONObject json = new JSONObject(text);
                if (json.optInt("version", 0) != SCHEMA_VERSION) return null;
                float level = json.has("level") ? (float) json.optDouble("level", Double.NaN) : Float.NaN;
                return new Choices(Front.parse(json.optString("front", "")), json.optString("model", ""), level,
                    json.optBoolean("empty", false), json.optBoolean("made", false), json.optLong("createdAt", 0L),
                    json.optBoolean("hard", false), Clock.parse(json.optJSONObject("clock")),
                    json.optBoolean("tilt", false), (float) json.optDouble("parallax", DEFAULT_PARALLAX),
                    json.optBoolean("lock", true), LayeredTaps.parse(json.optJSONArray("taps")),
                    json.optInt("edges", 0));
            } catch (JSONException e) {
                return null;
            }
        }

        /** A strength held to 0..1; not a number is the default. */
        private static float strength(float value) {
            if (Float.isNaN(value) || Float.isInfinite(value)) return DEFAULT_PARALLAX;
            return Math.max(0f, Math.min(1f, value));
        }
    }

    private LayeredStore() {}

    /** One path segment: not empty, no separators, not {@code .} or {@code ..}, at most 128 chars. */
    static boolean safeName(@Nullable String name) {
        if (name == null || name.isEmpty() || name.length() > 128) return false;
        if (".".equals(name) || "..".equals(name)) return false;
        for (int i = 0; i < name.length(); i++) {
            char c = name.charAt(i);
            if (c == '/' || c == '\\' || c == '\0' || c == '\n' || c == ':') return false;
        }
        return true;
    }

    // ---- Context-based ----------------------------------------------------------------------

    @NonNull
    public static File root(@NonNull Context context) {
        return rootIn(context.getFilesDir());
    }

    @NonNull
    public static File dir(@NonNull Context context, @NonNull String id) {
        return dirIn(root(context), id);
    }

    /** The made Layered photos, newest first. */
    @WorkerThread
    @NonNull
    public static List<Entry> list(@NonNull Context context) {
        return listIn(root(context));
    }

    /** Removes the Layered photo's folder and everything in it; true when it is gone. */
    @WorkerThread
    public static boolean delete(@NonNull Context context, @NonNull String id) {
        return deleteIn(root(context), id);
    }

    // ---- File-based -------------------------------------------------------------------------

    @NonNull
    public static File rootIn(@NonNull File filesDir) {
        return new File(new File(filesDir, WALLPAPER_DIR), LAYERED_DIR);
    }

    @NonNull
    public static File dirIn(@NonNull File root, @NonNull String id) {
        if (!safeName(id)) throw new IllegalArgumentException("bad layered id");
        return new File(root, id);
    }

    /** A new id: safe as a folder name, unique in practice, as the shader store makes them. */
    @NonNull
    public static String newId() {
        return "l" + Long.toString(System.currentTimeMillis(), 36)
            + Integer.toString(new java.util.Random().nextInt(36 * 36), 36);
    }

    /** One made Layered photo as a list shows it. */
    public static final class Entry {
        @NonNull public final String id;
        @NonNull public final Choices choices;

        Entry(@NonNull String id, @NonNull Choices choices) {
            this.id = id;
            this.choices = choices;
        }
    }

    @NonNull
    public static List<Entry> listIn(@NonNull File root) {
        List<Entry> out = new ArrayList<>();
        File[] dirs = root.listFiles();
        if (dirs == null) return out;
        for (File dir : dirs) {
            String id = dir.getName();
            if (!dir.isDirectory() || !safeName(id)) continue;
            Choices choices = readChoices(dir);
            if (choices != null && choices.made) out.add(new Entry(id, choices));
        }
        Collections.sort(out, (a, b) -> {
            int c = Long.compare(b.choices.createdAtMs, a.choices.createdAtMs);
            return c != 0 ? c : a.id.compareTo(b.id);
        });
        return out;
    }

    /** Removes the folder and its files; true when it is gone (also when it never was). */
    public static boolean deleteIn(@NonNull File root, @NonNull String id) {
        return deleteDir(dirIn(root, id));
    }

    /** Removes {@code dir} and its files. */
    public static boolean deleteDir(@NonNull File dir) {
        File[] files = dir.listFiles();
        if (files != null) {
            for (File f : files) {
                //noinspection ResultOfMethodCallIgnored
                f.delete();
            }
        }
        //noinspection ResultOfMethodCallIgnored
        dir.delete();
        return !dir.exists();
    }

    /**
     * Removes every folder under {@code root} that is not a made Layered photo, except {@code keepId}'s:
     * the leftovers of failed makes, which only a retry with their own id could resume.
     */
    public static void deleteUnfinishedIn(@NonNull File root, @Nullable String keepId) {
        File[] dirs = root.listFiles();
        if (dirs == null) return;
        for (File dir : dirs) {
            String id = dir.getName();
            if (!dir.isDirectory() || id.equals(keepId)) continue;
            Choices choices = readChoices(dir);
            if (choices == null || !choices.made) deleteDir(dir);
        }
    }

    /** The names of the layer files {@code dir} already holds (non-empty), among depth, subject and background. */
    @NonNull
    public static List<String> held(@NonNull File dir) {
        List<String> names = new ArrayList<>();
        for (String name : new String[] {DEPTH_FILE, SUBJECT_FILE, BACKGROUND_FILE}) {
            File file = new File(dir, name);
            if (file.isFile() && file.length() > 0L) names.add(name);
        }
        return names;
    }

    /**
     * The made Layered photo under {@code root} whose photo is byte for byte {@code photo}, or
     * null: the layers Depth effects takes back when it is turned on for a photo chosen again, with
     * the choices made over them, in place of a new make. Where several were made of it (before a photo took its layers back),
     * {@code prefer} wins when it is one of them (the wallpaper now), else the one whose choices
     * were written last: the one last set or changed. Reads the photo once per folder holding one
     * of its length: not on the main thread.
     */
    @Nullable
    public static String madeFromIn(@NonNull File root, @NonNull File photo, @NonNull String prefer) {
        long length = photo.length();
        if (length <= 0L) return null;
        File[] dirs = root.listFiles();
        if (dirs == null) return null;
        String last = null;
        long lastAt = Long.MIN_VALUE;
        for (File dir : dirs) {
            String id = dir.getName();
            if (!dir.isDirectory() || !safeName(id)) continue;
            File own = photoIn(dir);
            if (own == null || own.length() != length) continue;
            boolean preferred = id.equals(prefer);
            long at = new File(dir, CHOICES_FILE).lastModified();
            if (!preferred && last != null && at <= lastAt) continue;
            Choices choices = readChoices(dir);
            if (choices == null || !choices.made || held(dir).size() != 3) continue;
            if (!sameBytes(own, photo)) continue;
            if (preferred) return id;
            last = id;
            lastAt = at;
        }
        return last;
    }

    /**
     * {@code dir} was set as the wallpaper now: among several made of one photo,
     * {@link #madeFromIn} takes the one set or changed last. Its choices are not rewritten.
     */
    public static void markSet(@NonNull File dir) {
        //noinspection ResultOfMethodCallIgnored
        new File(dir, CHOICES_FILE).setLastModified(System.currentTimeMillis());
    }

    /**
     * Removes the made Layered photos under {@code root} that can no longer come back: every one
     * not in {@code keep} whose choices were last written before {@code keepSinceMs}. Folders
     * that are not made (a make running or failed) are left to {@link #deleteUnfinishedIn}.
     *
     * @return how many were removed
     */
    public static int pruneIn(@NonNull File root, @NonNull java.util.Set<String> keep, long keepSinceMs) {
        File[] dirs = root.listFiles();
        if (dirs == null) return 0;
        int removed = 0;
        for (File dir : dirs) {
            String id = dir.getName();
            if (!dir.isDirectory() || !safeName(id) || keep.contains(id)) continue;
            if (new File(dir, CHOICES_FILE).lastModified() >= keepSinceMs) continue;
            Choices choices = readChoices(dir);
            if (choices == null || !choices.made) continue;
            if (deleteDir(dir)) removed++;
        }
        return removed;
    }

    /** True when two files of one length hold the same bytes. */
    private static boolean sameBytes(@NonNull File a, @NonNull File b) {
        byte[] one = new byte[1 << 16];
        byte[] other = new byte[1 << 16];
        try (java.io.InputStream x = new java.io.FileInputStream(a);
             java.io.InputStream y = new java.io.FileInputStream(b)) {
            while (true) {
                int n = fill(x, one);
                if (n != fill(y, other)) return false;
                if (n <= 0) return true;
                for (int i = 0; i < n; i++) {
                    if (one[i] != other[i]) return false;
                }
            }
        } catch (IOException e) {
            return false;
        }
    }

    /** Reads until {@code into} is full or the stream ends; the count read. */
    private static int fill(@NonNull java.io.InputStream in, @NonNull byte[] into) throws IOException {
        int at = 0;
        while (at < into.length) {
            int n = in.read(into, at, into.length - at);
            if (n < 0) break;
            at += n;
        }
        return at;
    }

    /** The photo file inside {@code dir} (whatever its extension), or null. */
    @Nullable
    public static File photoIn(@NonNull File dir) {
        File[] files = dir.listFiles();
        if (files == null) return null;
        for (File f : files) {
            String name = f.getName();
            if (f.isFile() && name.startsWith(PHOTO_BASE + ".")) return f;
        }
        return null;
    }

    /** The choices of {@code dir}; null when there are none or they are not readable. */
    @Nullable
    public static Choices readChoices(@NonNull File dir) {
        File file = new File(dir, CHOICES_FILE);
        if (!file.isFile() || file.length() > MAX_CHOICES_BYTES) return null;
        try {
            return Choices.parse(new String(Files.readAllBytes(file.toPath()), StandardCharsets.UTF_8));
        } catch (IOException e) {
            return null;
        }
    }

    /** Writes the choices through a temporary file, so a reader never sees half of them. */
    public static void writeChoices(@NonNull File dir, @NonNull Choices choices) throws IOException {
        File tmp = new File(dir, CHOICES_FILE + ".tmp");
        Files.write(tmp.toPath(), choices.toJson().getBytes(StandardCharsets.UTF_8));
        Files.move(tmp.toPath(), new File(dir, CHOICES_FILE).toPath(), java.nio.file.StandardCopyOption.REPLACE_EXISTING);
    }

    /** Saves {@code clock} into {@code dir}'s choices, the rest kept; false when there are none to keep. */
    @WorkerThread
    public static boolean writeClock(@NonNull File dir, @NonNull Clock clock) {
        Choices choices = readChoices(dir);
        if (choices == null) return false;
        if (choices.clock.equals(clock)) return true;
        try {
            writeChoices(dir, choices.withClock(clock));
            return true;
        } catch (IOException e) {
            return false;
        }
    }

    /** Saves Wallpaper tilt {@code on} into {@code dir}'s choices, the rest kept; false when there are none to keep. */
    @WorkerThread
    public static boolean writeTilt(@NonNull File dir, boolean on) {
        Choices choices = readChoices(dir);
        if (choices == null) return false;
        if (choices.tilt == on) return true;
        try {
            writeChoices(dir, choices.withTilt(on));
            return true;
        } catch (IOException e) {
            return false;
        }
    }

    /** Saves Parallax's strength {@code value} into {@code dir}'s choices, the rest kept; false when there are none to keep. */
    @WorkerThread
    public static boolean writeParallax(@NonNull File dir, float value) {
        Choices choices = readChoices(dir);
        if (choices == null) return false;
        Choices next = choices.withParallax(value);
        if (next.parallax == choices.parallax) return true;
        try {
            writeChoices(dir, next);
            return true;
        } catch (IOException e) {
            return false;
        }
    }

    /** Saves the lock screen option {@code on} into {@code dir}'s choices, the rest kept; false when there are none to keep. */
    @WorkerThread
    public static boolean writeLock(@NonNull File dir, boolean on) {
        Choices choices = readChoices(dir);
        if (choices == null) return false;
        if (choices.lock == on) return true;
        try {
            writeChoices(dir, choices.withLock(on));
            return true;
        } catch (IOException e) {
            return false;
        }
    }

    /** True when {@code dir} holds a made Layered photo: the three layers and choices that say so. */
    public static boolean isMade(@NonNull File dir) {
        Choices choices = readChoices(dir);
        return choices != null && choices.made && held(dir).size() == 3;
    }
}
