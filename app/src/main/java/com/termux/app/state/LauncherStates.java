package com.termux.app.state;

import android.annotation.SuppressLint;
import android.content.Context;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.annotation.VisibleForTesting;
import androidx.annotation.WorkerThread;

import com.termux.app.launcher.widget.HomeArrangement;
import com.termux.app.launcher.widget.WidgetsInStates;
import com.termux.shared.logger.Logger;
import com.termux.shared.termux.settings.registry.SettingDeclaration;

import java.io.File;
import java.util.Collection;
import java.util.Collections;
import java.util.Map;
import java.util.TreeMap;
import java.util.TreeSet;
import java.util.concurrent.Callable;

/**
 * Saves the launcher by itself before a chat changes it, whichever way the chat does, and puts it back: what one answer
 * changed, all a chat changed, or a whole state saved by name. What was changed again since by someone else stays.
 *
 * <p>Each change stands between two looks at the launcher, and one at a time, so that what one chat changes is not taken
 * for another's. Nothing here may be called on the main thread: a look asks it for the stores.
 */
public final class LauncherStates {
    private static final String LOG_TAG = "LauncherStates";
    private static final String CONF = Setup.FILE + "/" + LauncherFiles.CONF;

    /** How a setting reads in Settings, for the words of a change. */
    public static final class Value {
        @NonNull public final SettingDeclaration setting;
        @NonNull public final String value;
        /** What its row shows: off for a switch another setting holds off. */
        @NonNull public final String shown;

        public Value(@NonNull SettingDeclaration setting, @NonNull String value, @NonNull String shown) {
            this.setting = setting;
            this.value = value;
            this.shown = shown;
        }
    }

    /** The launcher at one moment: what its stores hold, and what its settings read. */
    public static final class Look {
        @NonNull public final Setup setup;
        @NonNull public final Map<String, Value> settings;

        Look(@NonNull Setup setup, @NonNull Map<String, Value> settings) {
            this.setup = setup;
            this.settings = settings;
        }
    }

    /** The launcher did not say how it is set up. What it did say would read as if all the rest were gone. */
    public static final class Unread extends Exception {
        public Unread(@Nullable Throwable cause) {
            super("The launcher did not answer", cause);
        }
    }

    /** Where the launcher's setup is read and written: {@link SetupStores}, or a map in a test. */
    interface Stores {
        /** Everything as it is now, or nothing. {@code pictures}: with the wallpapers, which takes longer. */
        @NonNull Look read(boolean pictures) throws Unread;
        /** What the user's own files hold, and nothing else. */
        @NonNull Setup readFiles();
        /** Keeps what {@code file} holds and gives the value its entry has; null where it cannot be. */
        @Nullable String keep(@NonNull File file);
        /** Writes each entry what it is to hold, null for one that is to go; gives those that could not be. */
        @NonNull Collection<String> write(@NonNull Map<String, String> writes);
    }

    /** What a stretch of work changed, and the settings before and after, for its words. */
    public static final class Changed {
        @NonNull public final Map<String, Setup.Change> changes;
        @NonNull public final Map<String, Value> before, after;

        public Changed(@NonNull Map<String, Setup.Change> changes, @NonNull Map<String, Value> before, @NonNull Map<String, Value> after) {
            this.changes = changes;
            this.before = before;
            this.after = after;
        }
    }

    /** Hears what an answer of a chat changed, once it is saved, still within the stretch of work: on its thread. */
    public interface Heard {
        void changed(long chat, long answer, @NonNull Changed what);
    }

    /** What putting back came to. */
    public static final class Back {
        /** The entries that are as they were. */
        @NonNull public final Collection<String> back = new TreeSet<>();
        /** Left as they are: they were changed again since. */
        @NonNull public final Collection<String> kept = new TreeSet<>();
        /** They could not be written. */
        @NonNull public final Collection<String> failed = new TreeSet<>();
        /** Nothing was touched, as the launcher did not say how it is set up now. */
        public boolean unread;

        @NonNull
        private static Back unread(@NonNull Unread why) {
            Logger.logStackTraceWithMessage(LOG_TAG, "Nothing was put back", why);
            Back back = new Back();
            back.unread = true;
            return back;
        }
    }

    @SuppressLint("StaticFieldLeak") @Nullable private static LauncherStates shared;

    @NonNull private final Stores stores;
    @NonNull private final SavedStates saved;
    private final Object oneAtATime = new Object();
    @Nullable private volatile Heard heard;
    /** What the settings file changed when it was last applied, and the file's name among the kept ones: whoever wrote it did that. */
    @Nullable private String confWritten;
    @Nullable private Changed confChanged;

    @NonNull
    public static synchronized LauncherStates of(@NonNull Context context) {
        if (shared == null) {
            Context app = context.getApplicationContext();
            File folder = new File(app.getFilesDir(), "states");
            KeptFiles kept = new KeptFiles(new File(folder, "files"));
            shared = new LauncherStates(new SetupStores(app, kept), new SavedStates(folder, kept,
                homes -> WidgetsInStates.are(app, HomeArrangement.widgetsIn(homes))));
        }
        return shared;
    }

    @VisibleForTesting
    LauncherStates(@NonNull Stores stores, @NonNull SavedStates saved) {
        this.stores = stores;
        this.saved = saved;
    }

    /** {@code heard} is told of every change from now on. */
    public void hear(@NonNull Heard heard) {
        this.heard = heard;
    }

    /** What is saved. Read from any thread. */
    @NonNull
    public SavedStates saved() {
        return saved;
    }

    /**
     * Does {@code work} for {@code answer} of {@code chat} and keeps what it changed. {@code pictures}: it may set a
     * wallpaper. Where the launcher cannot be saved first, {@code work} is not done and this throws {@link Unread}.
     */
    @WorkerThread
    public <T> T by(long chat, long answer, boolean pictures, @NonNull Callable<T> work) throws Exception {
        synchronized (oneAtATime) {
            Look before = stores.read(pictures);
            try {
                return work.call();
            } finally {
                try {
                    Look after = stores.read(pictures);
                    keep(chat, answer, new Changed(before.setup.to(after.setup), before.settings, after.settings));
                } catch (Unread e) {
                    Logger.logStackTraceWithMessage(LOG_TAG, "What a chat changed is not known", e);
                }
            }
        }
    }

    /** What the user's own files hold now, for {@link #byFiles}. */
    @WorkerThread
    @NonNull
    public Setup files() {
        return stores.readFiles();
    }

    /** {@code answer} of {@code chat} wrote files itself since {@code before}; gives what they hold now, and held last where that cannot be read. */
    @WorkerThread
    @NonNull
    public Setup byFiles(long chat, long answer, @NonNull Setup before) {
        synchronized (oneAtATime) {
            Setup now = stores.readFiles();
            keep(chat, answer, new Changed(before.to(now), Collections.emptyMap(), Collections.emptyMap()));
            return now.or(before);
        }
    }

    private void keep(long chat, long answer, @NonNull Changed changed) {
        Changed all = changed;
        Setup.Change conf = all.changes.get(CONF);
        if (conf != null && conf.after != null && conf.after.equals(confWritten) && confChanged != null) {
            all = new Changed(Setup.joined(confChanged.changes, all.changes), confChanged.before, confChanged.after);
            confWritten = null;
            confChanged = null;
        }
        if (all.changes.isEmpty()) return;
        saved.changed(chat, answer, all.changes);
        Heard told = heard;
        if (told != null) told.changed(chat, answer, all);
    }

    /**
     * Does {@code work}, which has the settings file {@code text} change the settings. Where a chat wrote the file, that is
     * the chat's doing: it is known for it now, or only once the chat's step has ended.
     */
    @WorkerThread
    public void byConf(@NonNull File file, @NonNull Runnable work) {
        synchronized (oneAtATime) {
            Look before, after;
            try {
                before = stores.read(false);
            } catch (Unread e) {
                // The file is the user's: it applies all the same.
                Logger.logStackTraceWithMessage(LOG_TAG, "What the settings file changed is not known", e);
                work.run();
                return;
            }
            work.run();
            try {
                after = stores.read(false);
            } catch (Unread e) {
                Logger.logStackTraceWithMessage(LOG_TAG, "What the settings file changed is not known", e);
                return;
            }
            Map<String, Setup.Change> changes = before.setup.to(after.setup);
            String held = stores.keep(file);
            changes.remove(CONF);
            if (held == null || changes.isEmpty()) return;
            Changed changed = new Changed(changes, before.settings, after.settings);
            for (SavedStates.State each : saved.list()) {
                for (long answer : each.answers()) {
                    Setup.Change wrote = each.changes(answer).get(CONF);
                    if (wrote == null || !held.equals(wrote.after)) continue;
                    keep(each.chat, answer, changed);
                    return;
                }
            }
            confWritten = held;
            confChanged = changed;
        }
    }

    /** Puts back what {@code answer} of {@code chat} changed. */
    @WorkerThread
    @NonNull
    public Back undo(long chat, long answer) {
        synchronized (oneAtATime) {
            SavedStates.State state = saved.ofChat(chat);
            if (state == null) return new Back();
            Map<String, Setup.Change> last = new TreeMap<>(state.changes(answer));
            Collection<String> touched = state.touched(answer);
            Back back;
            try {
                back = back(last, touched);
            } catch (Unread e) {
                return Back.unread(e);
            }
            saved.undone(chat, answer, back.back);
            // A later answer changed them again: its Undo leads back to what this one left.
            for (String entry : touched) if (!last.containsKey(entry)) back.kept.add(entry);
            return back;
        }
    }

    /**
     * Puts the launcher back to {@code state}: undoes all its chat changed, or writes the whole of it. What that changes
     * is saved first as {@code before}, where it has a name and anything changes, so that there is a way back from here as well.
     */
    @WorkerThread
    @NonNull
    public Back backTo(@NonNull SavedStates.State state, @Nullable String before) {
        synchronized (oneAtATime) {
            try {
                Setup now = stores.read(true).setup;
                Map<String, Setup.Change> changes = new TreeMap<>(state.changes());
                boolean lockLeft = state.whole == null && leavesLock(now, changes, changes.keySet());
                Setup.Way way = state.whole != null ? now.backTo(state.whole) : now.back(changes);
                if (lockLeft) way.kept.add(Setup.WALLPAPER + "/" + SetupWallpaper.LOCK);
                saved.hold(state);
                if (before != null && !way.writes.isEmpty()) saved.save(before, now);
                Back back = write(way);
                if (state.whole != null) return back;
                held(changes, back);
                if (back.failed.isEmpty()) {
                    saved.remove(state.id);
                } else {
                    // What could not be written can be tried again.
                    Collection<String> done = new TreeSet<>(back.back);
                    done.addAll(back.kept);
                    for (long answer : state.answers()) saved.undone(state.chat, answer, done);
                }
                return back;
            } catch (Unread e) {
                return Back.unread(e);
            }
        }
    }

    /** Saves the launcher as it is now as {@code name}. */
    @WorkerThread
    @NonNull
    public SavedStates.State save(@NonNull String name) throws Unread {
        synchronized (oneAtATime) {
            return saved.save(name, stores.read(true).setup);
        }
    }

    @NonNull
    private Back back(@NonNull Map<String, Setup.Change> changes, @NonNull Collection<String> touched) throws Unread {
        boolean pictures = false;
        for (String entry : changes.keySet()) pictures |= Setup.part(entry).equals(Setup.WALLPAPER);
        Setup now = stores.read(pictures).setup;
        leavesLock(now, changes, touched);
        Back back = write(now.back(changes));
        held(changes, back);
        return back;
    }

    /** Takes the lock screen out of {@code changes} where it is to stay as it is; whether the user is to be told so. */
    private static boolean leavesLock(@NonNull Setup now, @NonNull Map<String, Setup.Change> changes, @NonNull Collection<String> touched) {
        if (!SetupWallpaper.lockStays(now, changes, touched)) return false;
        boolean told = !SetupWallpaper.lockKeptItsPicture(changes);
        changes.remove(Setup.WALLPAPER + "/" + SetupWallpaper.LOCK);
        return told;
    }

    /** What read as before all along is back as well. */
    private static void held(@NonNull Map<String, Setup.Change> changes, @NonNull Back back) {
        for (String entry : changes.keySet()) if (!back.failed.contains(entry) && !back.kept.contains(entry)) back.back.add(entry);
        // With Home's picture not back, the lock screen has what it had all along: no fault to name.
        if (back.failed.contains(Setup.WALLPAPER + "/" + SetupWallpaper.HOME) && SetupWallpaper.lockKeptItsPicture(changes))
            back.failed.remove(Setup.WALLPAPER + "/" + SetupWallpaper.LOCK);
    }

    @NonNull
    private Back write(@NonNull Setup.Way way) {
        Back back = new Back();
        back.kept.addAll(way.kept);
        back.failed.addAll(way.cannot);
        if (way.writes.isEmpty()) return back;
        back.failed.addAll(stores.write(new TreeMap<>(way.writes)));
        boolean pictures = false;
        for (String entry : way.writes.keySet()) pictures |= Setup.part(entry).equals(Setup.WALLPAPER);
        for (String entry : way.writes.keySet()) if (!back.failed.contains(entry)) back.back.add(entry);
        try {
            Setup now = stores.read(pictures).setup;
            // Put back, and it reads otherwise than it was kept: a picture is packed anew. It is the same to every state.
            // That the lock screen shows Home's picture names none, and where it got one of its own for that, other states still mean Home's.
            for (String entry : back.back) if (now.knows(entry) && !SetupWallpaper.SAME.equals(way.writes.get(entry))) saved.reads(entry, way.writes.get(entry), now.entries.get(entry));
        } catch (Unread e) {
            Logger.logStackTraceWithMessage(LOG_TAG, "How it reads now is not known", e);
        }
        return back;
    }
}
