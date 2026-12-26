package com.termux.app.x11;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.SharedPreferences;
import android.hardware.display.DisplayManager;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import android.os.Process;
import android.os.SystemClock;
import android.provider.Settings;
import android.system.Os;
import android.system.OsConstants;
import android.view.Display;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.annotation.VisibleForTesting;
import androidx.annotation.WorkerThread;

import com.termux.app.store.InstalledPackageVersion;
import com.termux.app.wayland.MesaWaylandOverlay;
import com.termux.shared.logger.Logger;
import com.termux.shared.termux.TermuxConstants;

import org.json.JSONException;
import org.json.JSONObject;

import java.io.File;
import java.io.FileDescriptor;
import java.io.FileOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;
import java.util.function.IntSupplier;

/**
 * Keeps a graphics driver that froze this phone from being used again, and says what Linux apps may
 * draw with ({@link #evidence}). A frozen phone cannot report anything, so the report is written
 * first: while a driver is at work a note naming it ({@link GraphicsTryNote}) lies on disk, from the
 * graphics test ({@link #TRY_NOTE_PATH}, written by {@code termux-x11-gpu-setup}) and from open
 * Linux apps ({@link #begin}). When the phone has started again since and was not shut down
 * properly, the drivers named there are not used again unless the user says so ({@link #allow}).
 *
 * <p>It also keeps what the phone drew with before the launcher asked for a test, so an update
 * changes nothing ({@link GraphicsEvidence#carried}). Kept in the launcher's preferences, out of
 * settings backups: all of it is about this one phone.
 */
public final class GraphicsGuard {

    private static final String LOG_TAG = "GraphicsGuard";

    /** Where {@code termux-x11-gpu-setup} notes the way it is trying. */
    static final String TRY_NOTE_PATH = TermuxConstants.TERMUX_HOME_DIR_PATH + "/.config/termux-launcher/x11-gpu-trying";
    private static final String USE_NOTE_NAME = "x11-gpu-in-use";

    private static final String KEY_STATE = "x11_gpu_guard_v1";
    private static final String KEY_CLEAN_BOOT = "x11_gpu_guard_clean_boot";

    /**
     * How long an app's note stays at least: some apps' own command ends at once and leaves the app
     * running (Code-OSS, whose first window froze a phone, #162).
     */
    static final long HOLD_MS = 5L * 60L * 1000L;

    /** A driver that froze this phone. */
    public static final class Freeze {
        /** When it was noticed, after the restart. */
        public final long at;
        /** During the graphics test; else while Linux apps were open. */
        public final boolean testing;

        Freeze(long at, boolean testing) {
            this.at = at;
            this.testing = testing;
        }
    }

    /** One app drawing with a driver; {@link #ended} when its process has gone. */
    public static final class Use {
        @NonNull private final GraphicsGuard guard;
        @NonNull private final String profile;
        private final long since = SystemClock.elapsedRealtime();

        private Use(@NonNull GraphicsGuard guard, @NonNull String profile) {
            this.guard = guard;
            this.profile = profile;
        }

        public void ended() {
            guard.later(Math.max(0L, since + HOLD_MS - SystemClock.elapsedRealtime()), () -> guard.drop(this));
        }
    }

    private static final class State {
        /** {@link #carried} has been looked at, once. */
        boolean started;
        @Nullable String carried;
        long carriedAt;
        /** The newest freeze: a test from before it moves Automatic to no other driver. */
        long frozeAt;
        @NonNull final Map<String, Freeze> froze = new LinkedHashMap<>();
    }

    @Nullable private static GraphicsGuard sShared;

    @NonNull private final Context app;
    @NonNull private final SharedPreferences prefs;
    @NonNull private final X11GpuProfileStore store;
    @NonNull private final File tryNote;
    @NonNull private final File useNote;
    @NonNull private final IntSupplier boot;
    @NonNull private final String build;
    @NonNull private final Handler main = new Handler(Looper.getMainLooper());
    /** File work asked for on the main thread; its thread goes when idle. */
    @NonNull private final ThreadPoolExecutor files = new ThreadPoolExecutor(1, 1, 10L, TimeUnit.SECONDS,
        new LinkedBlockingQueue<>(), runnable -> {
            Thread thread = new Thread(runnable, "graphics-guard");
            thread.setDaemon(true);
            return thread;
        });

    /** The apps at work, and what an earlier launcher process left at work. */
    private final Set<Use> uses = new HashSet<>();
    private final Set<String> leftBehind = new TreeSet<>();
    private final Set<Long> survivors = new HashSet<>();
    private boolean leftBehindHeld;
    private boolean useNoteRead;
    @NonNull private String written = "";

    @NonNull
    public static synchronized GraphicsGuard get(@NonNull Context context) {
        if (sShared == null) {
            Context app = context.getApplicationContext();
            sShared = new GraphicsGuard(app, new File(TRY_NOTE_PATH), new File(app.getNoBackupFilesDir(), USE_NOTE_NAME),
                () -> Settings.Global.getInt(app.getContentResolver(), Settings.Global.BOOT_COUNT, GraphicsTryNote.NO_BOOT),
                Build.FINGERPRINT);
            sShared.watchShutdown();
        }
        return sShared;
    }

    @VisibleForTesting
    public static synchronized void resetSharedForTest() {
        sShared = null;
    }

    @VisibleForTesting
    GraphicsGuard(@NonNull Context app, @NonNull File tryNote, @NonNull File useNote, @NonNull IntSupplier boot,
                  @NonNull String build) {
        this.app = app;
        this.prefs = app.getSharedPreferences(
            TermuxConstants.TERMUX_DEFAULT_PREFERENCES_FILE_BASENAME_WITHOUT_EXTENSION, Context.MODE_PRIVATE);
        this.store = new X11GpuProfileStore(app);
        this.tryNote = tryNote;
        this.useNote = useNote;
        this.boot = boot;
        this.build = build;
        files.allowCoreThreadTimeOut(true);
    }

    // ---- what Linux apps may draw with ----

    /** What this phone has shown about its drivers, with a freeze or a finished test since taken in. */
    @WorkerThread
    @NonNull
    public synchronized GraphicsEvidence evidence(@NonNull X11GpuProbe.Result gpu) {
        settle();
        State state = state();
        if (!state.started) start(state, GraphicsEvidence.usedBefore(gpu, store.pick()));
        store.importResults(new File(X11GpuProfileStore.RESULTS_FILE_PATH));
        X11GpuProfileStore.Results results = store.results();
        if (results != null && !ofThisPhone(results, build)) results = null;
        return new GraphicsEvidence(results, X11GpuProfileStore.opensInWindows(app), state.carried, state.carriedAt,
            state.froze.keySet(), state.frozeAt);
    }

    /** The graphics an app without a choice of its own is started with now. */
    @WorkerThread
    @NonNull
    public X11LinuxAppRunner.GpuChoice inUse(@NonNull X11GpuProbe.Result gpu) {
        return X11LinuxAppRunner.installedEnv(gpu, store.pick(), false, evidence(gpu));
    }

    /** {@link #wanted()} where it draws through the store's graphics add-on, else null. */
    @WorkerThread
    @Nullable
    public X11GpuProbe.Profile addOnDriver() {
        X11GpuProbe.Profile driver = wanted();
        return X11LinuxAppRunner.usesMesaOverlay(driver) ? driver : null;
    }

    /** {@code launcherctl x11 gpu --json}: the ways, the choice, and what this phone has shown. */
    @WorkerThread
    @NonNull
    public JSONObject toJson(@NonNull X11GpuProbe.Result gpu) {
        X11LinuxAppRunner.GpuChoice now = inUse(gpu);
        JSONObject json = gpu.toJson(now);
        store.putChoice(json, now, froze().keySet());
        return json;
    }

    /**
     * The driver Linux apps are meant to draw with, whether or not its packages are there; null for
     * software. Cheap where no driver was ever picked, carried over or tested.
     */
    @WorkerThread
    @Nullable
    synchronized X11GpuProbe.Profile wanted() {
        settle();
        State state = state();
        X11GpuProbe.Profile picked = X11GpuProbe.Profile.of(store.pick());
        if (picked != null) {
            return picked == X11GpuProbe.Profile.SOFTWARE || state.froze.containsKey(picked.id) ? null : picked;
        }
        if (state.started ? state.carried == null && store.results() == null
            : !X11GpuProbe.anyDriverInstalled()) return null;
        X11GpuProbe.Result gpu = X11GpuProbe.probe(app);
        return evidence(gpu).wanted(gpu);
    }

    /**
     * The home screen is in front: a freeze is noticed and said now rather than when the next app
     * opens, and a new phone is noted as one before anything can be installed on it.
     */
    @WorkerThread
    synchronized void atHome() {
        settle();
        State state = state();
        if (state.started) return;
        // Asking the graphics chip its name costs a GL context: not where there is nothing to carry.
        if (X11GpuProbe.anyDriverInstalled()) evidence(X11GpuProbe.probe(app));
        else start(state, null);
    }

    private void start(@NonNull State state, @Nullable String carried) {
        state.started = true;
        state.carried = carried;
        state.carriedAt = System.currentTimeMillis();
        // Kept by a launcher that did not name the phone: no backup carried them, so they are this one's.
        X11GpuProfileStore.Results before = store.results();
        if (before != null && before.build.isEmpty()) store.saveResults(before.from(build));
        save(state);
        Logger.logInfo(LOG_TAG, "Linux apps drew with " + (carried == null ? "software" : carried) + " until now");
    }

    /** Whether {@code results} came from the phone of {@code build} and not from another one's home folder. */
    static boolean ofThisPhone(@NonNull X11GpuProfileStore.Results results, @NonNull String build) {
        return GraphicsTryNote.phone(results.build).equals(GraphicsTryNote.phone(build));
    }

    /**
     * Whether {@code r} was tested as another version than the one installed now, or before an
     * Android update: it stays in use, and testing it again is worth offering.
     */
    @WorkerThread
    public boolean changedSinceTested(@NonNull X11GpuProbe.Recommendation r, @Nullable X11GpuProfileStore.Results results) {
        if (results == null || r.profile == X11GpuProbe.Profile.SOFTWARE || !r.installed) return false;
        String tested = results.versions(r.profile.id);
        if (tested.isEmpty()) return false;
        return !results.build.equals(build) || !tested.equals(versions(r.packages));
    }

    /** {@code name=version} of each installed package, and of the graphics add-on, as the test script writes them. */
    @NonNull
    static String versions(@NonNull List<String> packages) {
        List<String> out = new ArrayList<>();
        for (String name : packages) {
            String version = InstalledPackageVersion.installed(name);
            if (version != null) out.add(name + "=" + version);
        }
        String addOn = InstalledPackageVersion.storeItem(MesaWaylandOverlay.ITEM_ID);
        if (addOn != null) out.add(MesaWaylandOverlay.ITEM_ID + "=" + addOn);
        return String.join(" ", out);
    }

    // ---- freezes ----

    /** The drivers that froze this phone, by profile id. */
    @WorkerThread
    @NonNull
    public synchronized Map<String, Freeze> froze() {
        settle();
        return Collections.unmodifiableMap(state().froze);
    }

    /** The user wants {@code profile} although it froze the phone; it is still watched. */
    @WorkerThread
    public synchronized void allow(@NonNull String profile) {
        State state = state();
        if (state.froze.remove(profile) != null) save(state);
    }

    /** Reads the notes a test and an earlier process left, once each. */
    private void settle() {
        int now = boot.getAsInt();
        int ended = prefs.getInt(KEY_CLEAN_BOOT, GraphicsTryNote.NO_BOOT);
        GraphicsTryNote test = GraphicsTryNote.parse(read(tryNote));
        if (test != null) {
            switch (test.meaning(now, ended, build, isTestScript(test.pid))) {
                case GOING:
                    break;
                case FROZE:
                    freeze(test.profiles, true);
                    delete(tryNote);
                    break;
                case STOPPED:
                    // Android ended the test, or the launcher was stopped or updated: nothing about the
                    // driver, so what was known stays and the test is still offered.
                    Logger.logWarn(LOG_TAG, "The graphics test was ended while testing " + test.profiles);
                    delete(tryNote);
                    break;
                default:
                    delete(tryNote);
            }
        }
        if (useNoteRead) return;
        useNoteRead = true;
        written = read(useNote);
        GraphicsTryNote apps = GraphicsTryNote.parse(written);
        if (apps == null) return;
        switch (apps.meaning(now, ended, build, false)) {
            case FROZE:
                freeze(apps.profiles, false);
                writeUseNote();
                break;
            case STOPPED:
                // Only the launcher's process went: its apps may still be open.
                leftBehind.addAll(apps.profiles);
                leftBehindHeld = true;
                later(HOLD_MS, () -> {
                    leftBehindHeld = false;
                    dropLeftBehind();
                });
                break;
            default:
                writeUseNote();
        }
    }

    private void freeze(@NonNull Set<String> profiles, boolean testing) {
        State state = state();
        long now = System.currentTimeMillis();
        for (String profile : profiles) state.froze.put(profile, new Freeze(now, testing));
        state.started = true;
        // One that was not at work stays in use.
        if (state.carried != null && profiles.contains(state.carried)) state.carried = null;
        state.frozeAt = now;
        // On disk before the note that says so goes.
        save(state);
        if (profiles.contains(store.pick())) store.setPick(X11GpuProfileStore.AUTO);
        X11AppSettingsStore apps = new X11AppSettingsStore(app);
        for (String profile : profiles) apps.dropGpuProfile(profile);
        Logger.logWarn(LOG_TAG, "The phone was restarted " + (testing ? "while testing " : "while Linux apps drew with ") + profiles);
        String profile = profiles.iterator().next();
        main.post(() -> GraphicsBenchmarkOnHome.froze(app, profile));
    }

    private static boolean isTestScript(int pid) {
        String command = pid <= 0 ? "" : read(new File("/proc/" + pid + "/cmdline"));
        return command.contains("gpu-setup");
    }

    /** A proper shutdown or restart: whatever was drawing then did not freeze the phone. */
    private void watchShutdown() {
        BroadcastReceiver receiver = new BroadcastReceiver() {
            @Override
            public void onReceive(Context context, Intent intent) {
                // Without a note too: a test may write its next one while the phone goes down.
                shuttingDown();
            }
        };
        IntentFilter filter = new IntentFilter(Intent.ACTION_SHUTDOWN);
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            app.registerReceiver(receiver, filter, Context.RECEIVER_NOT_EXPORTED);
        } else {
            app.registerReceiver(receiver, filter);
        }
    }

    @VisibleForTesting
    void shuttingDown() {
        prefs.edit().putInt(KEY_CLEAN_BOOT, boot.getAsInt()).commit();
    }

    // ---- apps at work ----

    /** An app is about to draw with {@code profile}; null for software, which is never noted. On disk on return. */
    @WorkerThread
    @Nullable
    public synchronized Use begin(@Nullable X11GpuProbe.Profile profile) {
        if (profile == null || profile == X11GpuProbe.Profile.SOFTWARE) return null;
        settle();
        Use use = new Use(this, profile.id);
        uses.add(use);
        writeUseNote();
        return use;
    }

    private synchronized void drop(@NonNull Use use) {
        if (uses.remove(use)) writeUseNote();
    }

    /** An app an earlier launcher process started runs on in the Linux windows host, or has ended. */
    void survivor(long token, boolean running) {
        later(0L, () -> {
            synchronized (this) {
                if (running) survivors.add(token);
                else survivors.remove(token);
            }
            dropLeftBehind();
        });
    }

    private synchronized void dropLeftBehind() {
        if (leftBehindHeld || !survivors.isEmpty() || leftBehind.isEmpty()) return;
        leftBehind.clear();
        writeUseNote();
    }

    private void later(long delayMs, @NonNull Runnable work) {
        Runnable queued = () -> files.execute(work);
        if (delayMs <= 0L) queued.run();
        else main.postDelayed(queued, delayMs);
    }

    /** Makes the note on disk name exactly the drivers at work. */
    private void writeUseNote() {
        Set<String> profiles = new TreeSet<>(leftBehind);
        for (Use use : uses) profiles.add(use.profile);
        int now = boot.getAsInt();
        String text = now == GraphicsTryNote.NO_BOOT ? ""
            : new GraphicsTryNote(profiles, now, Process.myPid(), build).format();
        if (text.equals(written)) return;
        if (text.isEmpty()) {
            delete(useNote);
            written = text;
            return;
        }
        File partial = new File(useNote.getPath() + ".new");
        try (FileOutputStream out = new FileOutputStream(partial)) {
            out.write(text.getBytes(StandardCharsets.UTF_8));
            out.getFD().sync();
        } catch (IOException e) {
            Logger.logWarn(LOG_TAG, "Could not note the graphics in use: " + e);
            return;
        }
        if (!partial.renameTo(useNote)) return;
        syncFolder(useNote);
        written = text;
    }

    private static void delete(@NonNull File file) {
        if (file.delete()) syncFolder(file);
    }

    /** A new or deleted file name survives a freeze only once its folder is on disk too. */
    private static void syncFolder(@NonNull File file) {
        File folder = file.getParentFile();
        if (folder == null) return;
        try {
            FileDescriptor fd = Os.open(folder.getPath(), OsConstants.O_RDONLY, 0);
            try {
                Os.fsync(fd);
            } finally {
                Os.close(fd);
            }
        } catch (Exception e) {
            Logger.logWarn(LOG_TAG, "Could not sync " + folder + ": " + e);
        }
    }

    @NonNull
    private static String read(@NonNull File file) {
        try {
            return file.exists() ? new String(Files.readAllBytes(file.toPath()), StandardCharsets.UTF_8) : "";
        } catch (IOException | RuntimeException e) {
            return "";
        }
    }

    // ---- the test ----

    /** The table for one run of the graphics test: the profiles, and what this phone adds to them. */
    @WorkerThread
    @NonNull
    public String testTable(@NonNull X11GpuProbe.Result gpu) {
        GraphicsEvidence evidence = evidence(gpu);
        X11LinuxAppRunner.GpuChoice now = X11LinuxAppRunner.installedEnv(gpu, store.pick(), false, evidence);
        boolean addOn = evidence.windows && LinuxAppsNeedsProbe.graphicsAddOnMissingButFits(app);
        return gpu.toTable(evidence.windows, new X11GpuProbe.TestPhone(boot.getAsInt(), build, refreshRate(),
            evidence.froze, now.profile, addOn ? MesaWaylandOverlay.ITEM_ID : ""));
    }

    /** The highest refresh rate the phone's own screen has, whole; 0 when it does not say. */
    private int refreshRate() {
        DisplayManager displays = (DisplayManager) app.getSystemService(Context.DISPLAY_SERVICE);
        Display screen = displays == null ? null : displays.getDisplay(Display.DEFAULT_DISPLAY);
        if (screen == null) return 0;
        float highest = screen.getRefreshRate();
        for (Display.Mode mode : screen.getSupportedModes()) highest = Math.max(highest, mode.getRefreshRate());
        return Math.round(highest);
    }

    // ---- what is kept ----

    @NonNull
    private State state() {
        State state = new State();
        String raw = prefs.getString(KEY_STATE, "");
        if (raw == null || raw.isEmpty()) return state;
        try {
            JSONObject json = new JSONObject(raw);
            state.started = true;
            String carried = json.optString("carried", "");
            state.carried = X11GpuProbe.Profile.of(carried) == null ? null : carried;
            state.carriedAt = json.optLong("carried_at", 0L);
            state.frozeAt = json.optLong("froze_at", 0L);
            JSONObject froze = json.optJSONObject("froze");
            for (X11GpuProbe.Profile profile : X11GpuProbe.Profile.values()) {
                JSONObject one = froze == null ? null : froze.optJSONObject(profile.id);
                if (one != null) state.froze.put(profile.id, new Freeze(one.optLong("at", 0L), one.optBoolean("testing", false)));
            }
        } catch (JSONException e) {
            // A damaged value: nothing is known, so nothing but software is used until a test.
            state.started = true;
        }
        return state;
    }

    private void save(@NonNull State state) {
        Map<String, Object> froze = new HashMap<>();
        try {
            for (Map.Entry<String, Freeze> one : state.froze.entrySet()) {
                froze.put(one.getKey(), new JSONObject().put("at", one.getValue().at).put("testing", one.getValue().testing));
            }
            JSONObject json = new JSONObject().put("carried", state.carried == null ? "" : state.carried)
                .put("carried_at", state.carriedAt).put("froze_at", state.frozeAt).put("froze", new JSONObject(froze));
            prefs.edit().putString(KEY_STATE, json.toString()).commit();
        } catch (JSONException ignored) {
            // Nothing above throws for these types.
        }
    }
}
