package com.termux.app.x11;

import android.content.Context;
import android.content.SharedPreferences;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.termux.shared.termux.TermuxConstants;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;

/**
 * What the user chose for Linux apps' graphics (#162): the profile every app is started with
 * ({@link #AUTO} keeps the probe's ranking), the apps that draw in software whatever that profile
 * is, and the last benchmark's result per profile. The launcher no longer decides alone; the
 * Graphics acceleration page writes here and {@link X11LinuxAppRunner#installedEnv} reads it on
 * every launch.
 *
 * <p>Kept in the launcher's own preferences file, read fresh on every call rather than cached:
 * the page and the runner each hold an instance, and a pick made on the page must reach the very
 * next tap in the drawer. {@link SharedPreferences} is already the process's one in-memory copy.
 */
public final class X11GpuProfileStore {

    /** The pick that follows the probe's ranking: the launcher's choice, as it was before the page. */
    public static final String AUTO = "auto";

    private static final String PREFS_KEY_PICK = "x11_gpu_profile_pick";
    private static final String PREFS_KEY_SOFTWARE_APPS_V1 = "x11_gpu_software_apps_v1";
    private static final String PREFS_KEY_RESULTS_V1 = "x11_gpu_benchmark_v1";

    /**
     * Where {@code termux-x11-gpu-setup} leaves its per-profile results, one tab-separated line
     * each ({@link Results#parse}). The script owns the measuring, this store the keeping.
     */
    public static final String RESULTS_FILE_PATH = TermuxConstants.TERMUX_HOME_DIR_PATH
        + "/.config/termux-launcher/x11-gpu-results.tsv";

    /** How one profile's test ended, in the script's words. */
    public enum Outcome {
        OK("ok"),
        CRASHED("crashed"),
        TIMED_OUT("timed-out"),
        NOT_ACCELERATED("not-accelerated"),
        SKIPPED("skipped"),
        UNAVAILABLE("unavailable");

        @NonNull public final String id;

        Outcome(@NonNull String id) { this.id = id; }

        @Nullable
        public static Outcome of(@Nullable String id) {
            for (Outcome outcome : values()) if (outcome.id.equals(id)) return outcome;
            return null;
        }
    }

    /** One profile's last result. */
    public static final class Score {
        @NonNull public final String profile;
        @NonNull public final Outcome outcome;
        /** glmark2's score; 0 when the test did not finish. */
        public final int score;
        /** The GL renderer the test drew with, as glmark2 named it; empty when unknown. */
        @NonNull public final String renderer;

        /**
         * The windowed pass under Windows (Wayland Display), when the run had one: a native client
         * ({@link #window}) and an X11 client through the X server windows share
         * ({@link #xWindow}). Null when not measured.
         */
        @Nullable public final Score window;
        @Nullable public final Score xWindow;

        public Score(@NonNull String profile, @NonNull Outcome outcome, int score, @NonNull String renderer) {
            this(profile, outcome, score, renderer, null, null);
        }

        public Score(@NonNull String profile, @NonNull Outcome outcome, int score, @NonNull String renderer,
                     @Nullable Score window, @Nullable Score xWindow) {
            this.profile = profile;
            this.outcome = outcome;
            this.score = score;
            this.renderer = renderer;
            this.window = window;
            this.xWindow = xWindow;
        }

        /**
         * What this profile did where Linux apps open: the off-screen test for Single screen;
         * for Windows the native window's result, or the X11 window's when that one did not
         * finish while the native one did. A profile that did not finish off-screen is not tried
         * in a window, so that result stands; one with no window result (a run on Single screen,
         * an older script, a window pass that could not start) shows its off-screen result.
         */
        @NonNull
        public Score forRoute(boolean windows) {
            if (!windows || window == null) return this;
            if (window.outcome == Outcome.OK && xWindow != null && xWindow.outcome != Outcome.OK) return xWindow;
            return window;
        }
    }

    /** One benchmark run: when it finished and each profile's {@link Score}, in the order tested. */
    public static final class Results {
        public final long timestamp;
        @NonNull public final Map<String, Score> byProfile;
        /**
         * The profiles this phone proved better for battery: apps drawing with one are shown on
         * the screen without a copy of every frame, and the picture was checked. Each proof is its
         * own line in the script's file ({@code battery <tab> profile <tab> proven}).
         */
        @NonNull private final Set<String> batteryProven;

        public Results(long timestamp, @NonNull Map<String, Score> byProfile) {
            this(timestamp, byProfile, Collections.emptySet());
        }

        public Results(long timestamp, @NonNull Map<String, Score> byProfile, @NonNull Set<String> batteryProven) {
            this.timestamp = timestamp;
            this.byProfile = Collections.unmodifiableMap(new LinkedHashMap<>(byProfile));
            this.batteryProven = Collections.unmodifiableSet(new TreeSet<>(batteryProven));
        }

        /** Whether this phone proved {@code profile} better for battery (the page marks it so). */
        public boolean provenForBattery(@NonNull String profile) {
            return batteryProven.contains(profile);
        }

        /** Every profile proved better for battery. */
        @NonNull
        public Set<String> batteryProven() {
            return batteryProven;
        }

        @Nullable
        public Score get(@NonNull String profile) {
            return byProfile.get(profile);
        }

        /**
         * The script's file: {@code profile <tab> outcome <tab> score <tab> renderer} per line,
         * {@code #} lines ignored, unknown profiles or outcomes skipped. Null when no line reads (a file with
         * only battery lines, from the setup's graphics check, reads).
         * A run under Windows adds six columns, the native window's then the X11 window's
         * {@code outcome <tab> score <tab> renderer}, empty where it was not measured; a reader
         * that knows only the first four still reads the line. A {@code battery <tab> profile <tab>
         * proven} line marks a profile the phone proved better for battery ({@link #provenForBattery}).
         */
        @Nullable
        public static Results parse(@NonNull String text, long timestamp) {
            Map<String, Score> scores = new LinkedHashMap<>();
            Set<String> proven = new TreeSet<>();
            for (String line : text.split("\n")) {
                if (line.isEmpty() || line.startsWith("#")) continue;
                String[] fields = line.split("\t", -1);
                if (fields.length < 3) continue;
                if ("battery".equals(fields[0].trim())) {
                    X11GpuProbe.Profile named = X11GpuProbe.Profile.of(fields[1].trim());
                    if (named != null && "proven".equals(fields[2].trim())) proven.add(named.id);
                    continue;
                }
                X11GpuProbe.Profile profile = X11GpuProbe.Profile.of(fields[0].trim());
                Outcome outcome = Outcome.of(fields[1].trim());
                if (profile == null || outcome == null) continue;
                int score;
                try {
                    score = Integer.parseInt(fields[2].trim());
                } catch (NumberFormatException e) {
                    score = 0;
                }
                String renderer = fields.length > 3 ? fields[3].trim() : "";
                scores.put(profile.id, new Score(profile.id, outcome, Math.max(0, score), renderer,
                    windowed(profile.id, fields, 4), windowed(profile.id, fields, 7)));
            }
            return scores.isEmpty() && proven.isEmpty() ? null : new Results(timestamp, scores, proven);
        }

        /** The windowed run in {@code fields} from {@code at} (outcome, score, renderer), or null. */
        @Nullable
        private static Score windowed(@NonNull String profile, @NonNull String[] fields, int at) {
            if (fields.length <= at) return null;
            Outcome outcome = Outcome.of(fields[at].trim());
            if (outcome == null) return null;
            int score = 0;
            if (fields.length > at + 1) {
                try {
                    score = Math.max(0, Integer.parseInt(fields[at + 1].trim()));
                } catch (NumberFormatException ignored) {
                    // Not a number: no score.
                }
            }
            String renderer = fields.length > at + 2 ? fields[at + 2].trim() : "";
            return new Score(profile, outcome, score, renderer);
        }

        @NonNull
        private static JSONObject runJson(@NonNull Score score) throws JSONException {
            return new JSONObject().put("profile", score.profile).put("outcome", score.outcome.id)
                .put("score", score.score).put("renderer", score.renderer);
        }

        @Nullable
        private static Score runFromJson(@NonNull String profile, @Nullable JSONObject item) {
            if (item == null) return null;
            Outcome outcome = Outcome.of(item.optString("outcome", ""));
            return outcome == null ? null
                : new Score(profile, outcome, item.optInt("score", 0), item.optString("renderer", ""));
        }

        @NonNull
        JSONObject toJson() throws JSONException {
            JSONArray array = new JSONArray();
            for (Score score : byProfile.values()) {
                // Fields are only added, so an older launcher reads its four.
                JSONObject item = runJson(score);
                if (score.window != null) item.put("window", runJson(score.window));
                if (score.xWindow != null) item.put("x_window", runJson(score.xWindow));
                array.put(item);
            }
            // Added after the profiles: an older launcher ignores it.
            return new JSONObject().put("timestamp", timestamp).put("profiles", array)
                .put("battery_proven", new JSONArray(batteryProven));
        }

        @Nullable
        static Results fromJson(@NonNull JSONObject json) {
            JSONArray array = json.optJSONArray("profiles");
            if (array == null) return null;
            Map<String, Score> scores = new LinkedHashMap<>();
            for (int i = 0; i < array.length(); i++) {
                JSONObject item = array.optJSONObject(i);
                if (item == null) continue;
                X11GpuProbe.Profile profile = X11GpuProbe.Profile.of(item.optString("profile", ""));
                Outcome outcome = Outcome.of(item.optString("outcome", ""));
                if (profile == null || outcome == null) continue;
                scores.put(profile.id, new Score(profile.id, outcome, item.optInt("score", 0),
                    item.optString("renderer", ""), runFromJson(profile.id, item.optJSONObject("window")),
                    runFromJson(profile.id, item.optJSONObject("x_window"))));
            }
            Set<String> proven = new TreeSet<>();
            JSONArray provenArray = json.optJSONArray("battery_proven");
            for (int i = 0; provenArray != null && i < provenArray.length(); i++) {
                X11GpuProbe.Profile named = X11GpuProbe.Profile.of(provenArray.optString(i, ""));
                if (named != null) proven.add(named.id);
            }
            return scores.isEmpty() && proven.isEmpty() ? null
                : new Results(json.optLong("timestamp", 0L), scores, proven);
        }
    }

    /**
     * Whether Linux apps open in Windows (Wayland Display) in this build: the benchmark then tests
     * in a window too, and the page shows those results. Reads preferences.
     */
    public static boolean opensInWindows(@NonNull Context context) {
        return com.termux.app.wayland.LinuxDisplayBackend.current(context)
            == com.termux.app.wayland.LinuxDisplayBackend.WAYLAND;
    }

    @NonNull private final SharedPreferences sharedPreferences;

    public X11GpuProfileStore(@NonNull Context context) {
        this.sharedPreferences = context.getApplicationContext().getSharedPreferences(
            TermuxConstants.TERMUX_DEFAULT_PREFERENCES_FILE_BASENAME_WITHOUT_EXTENSION,
            Context.MODE_PRIVATE);
    }

    /** {@link #AUTO}, or a {@link X11GpuProbe.Profile#id}. Anything else stored reads as {@link #AUTO}. */
    @NonNull
    public String pick() {
        String stored = sharedPreferences.getString(PREFS_KEY_PICK, AUTO);
        return stored != null && X11GpuProbe.Profile.of(stored) != null ? stored : AUTO;
    }

    /** Stores {@code pick}; {@link #AUTO} or an unknown id clears it back to following the ranking. */
    public void setPick(@NonNull String pick) {
        if (X11GpuProbe.Profile.of(pick) == null) {
            sharedPreferences.edit().remove(PREFS_KEY_PICK).apply();
        } else {
            sharedPreferences.edit().putString(PREFS_KEY_PICK, pick).apply();
        }
    }

    /** Whether {@code appId} ({@link LinuxAppCatalog.LinuxApp#id}) draws in software whatever the pick. */
    public boolean drawsInSoftware(@NonNull String appId) {
        return softwareApps().contains(appId);
    }

    public void setDrawsInSoftware(@NonNull String appId, boolean software) {
        Set<String> ids = softwareApps();
        boolean changed = software ? ids.add(appId) : ids.remove(appId);
        if (!changed) return;
        JSONArray array = new JSONArray();
        for (String id : ids) array.put(id);
        sharedPreferences.edit().putString(PREFS_KEY_SOFTWARE_APPS_V1, array.toString()).apply();
    }

    /** The apps set to draw in software, sorted; a copy. */
    @NonNull
    public Set<String> softwareApps() {
        Set<String> ids = new TreeSet<>();
        String raw = sharedPreferences.getString(PREFS_KEY_SOFTWARE_APPS_V1, "");
        if (raw == null || raw.trim().isEmpty()) return ids;
        try {
            JSONArray array = new JSONArray(raw);
            for (int i = 0; i < array.length(); i++) {
                String id = array.optString(i, "");
                if (!id.isEmpty()) ids.add(id);
            }
        } catch (JSONException ignored) {
            // A damaged value is no override at all, never a crash on the way to an app.
        }
        return ids;
    }

    /** The last benchmark, or null when none has been read. */
    @Nullable
    public Results results() {
        String raw = sharedPreferences.getString(PREFS_KEY_RESULTS_V1, "");
        if (raw == null || raw.trim().isEmpty()) return null;
        try {
            return Results.fromJson(new JSONObject(raw));
        } catch (JSONException e) {
            return null;
        }
    }

    public void saveResults(@NonNull Results results) {
        try {
            sharedPreferences.edit().putString(PREFS_KEY_RESULTS_V1, results.toJson().toString()).apply();
        } catch (JSONException ignored) {
            // Nothing above throws for these types.
        }
    }

    /**
     * Adds the user's side to the probe's JSON ({@code launcherctl x11 gpu}): {@code pick}, and
     * {@code in_use} / {@code in_use_env}, what an app without its own switch is started with now.
     * Fields are only ever added here, so older readers of the JSON keep working.
     */
    public void putChoice(@NonNull JSONObject json, @NonNull X11GpuProbe.Result gpu) {
        String pick = pick();
        X11LinuxAppRunner.GpuChoice choice = X11LinuxAppRunner.installedEnv(gpu, pick, false);
        try {
            json.put("pick", pick);
            json.put("in_use", choice.profile == null ? JSONObject.NULL : choice.profile.id);
            json.put("in_use_env", new JSONArray(choice.env));
            json.put("software_apps", new JSONArray(softwareApps()));
        } catch (JSONException ignored) {
            // Nothing above throws for these types.
        }
    }

    /**
     * Takes in the script's results file when it is newer than what is kept. Returns whether
     * anything changed. File work: off the main thread.
     */
    public boolean importResults(@NonNull File file) {
        if (!file.isFile()) return false;
        long modified = file.lastModified();
        Results kept = results();
        if (kept != null && kept.timestamp >= modified) return false;
        String text;
        try {
            text = new String(Files.readAllBytes(file.toPath()), StandardCharsets.UTF_8);
        } catch (Exception e) {
            return false;
        }
        Results read = Results.parse(text, modified);
        if (read == null) return false;
        // A graphics check that only replaced the battery lines leaves the benchmark's own rows as
        // they were: "last benchmark" keeps its time.
        if (kept != null && !kept.byProfile.isEmpty() && sameRun(kept, read)) {
            read = new Results(kept.timestamp, read.byProfile, read.batteryProven);
        }
        saveResults(read);
        return true;
    }

    /** Whether {@code a} and {@code b} hold the same benchmark rows (only the battery lines may differ). */
    private static boolean sameRun(@NonNull Results a, @NonNull Results b) {
        if (!a.byProfile.keySet().equals(b.byProfile.keySet())) return false;
        for (Score x : a.byProfile.values()) {
            Score y = b.byProfile.get(x.profile);
            if (y == null || x.outcome != y.outcome || x.score != y.score || !x.renderer.equals(y.renderer)) return false;
        }
        return true;
    }
}
