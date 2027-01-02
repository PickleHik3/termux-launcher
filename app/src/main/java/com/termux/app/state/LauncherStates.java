package com.termux.app.state;

import android.annotation.SuppressLint;
import android.content.Context;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.annotation.VisibleForTesting;
import androidx.annotation.WorkerThread;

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
    private static final String CONF = SetupStores.FILE + "/.config/terl/terl.conf";

    /** How a setting reads in Settings, for the words of a change. */
    public static final class Value {
        @NonNull public final SettingDeclaration setting;
        @NonNull public final String value;

        Value(@NonNull SettingDeclaration setting, @NonNull String value) {
            this.setting = setting;
            this.value = value;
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

    /** Where the launcher's setup is read and written: {@link SetupStores}, or a map in a test. */
    interface Stores {
        /** Everything as it is now. {@code pictures}: with the wallpapers, which takes longer. */
        @NonNull Look read(boolean pictures);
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

        Changed(@NonNull Map<String, Setup.Change> changes, @NonNull Map<String, Value> before, @NonNull Map<String, Value> after) {
            this.changes = changes;
            this.before = before;
            this.after = after;
        }
    }

    /** Hears what was changed, still within the stretch of work: on its thread. */
    public interface Listener {
        void changed(@NonNull Changed what);
    }

    /** What putting back came to. */
    public static final class Back {
        /** The entries that are as they were. */
        @NonNull public final Collection<String> back = new TreeSet<>();
        /** Left as they are: they were changed again since. */
        @NonNull public final Collection<String> kept = new TreeSet<>();
        /** They could not be written. */
        @NonNull public final Collection<String> failed = new TreeSet<>();
    }

    @SuppressLint("StaticFieldLeak") @Nullable private static LauncherStates shared;

    @NonNull private final Stores stores;
    @NonNull private final SavedStates saved;
    private final Object oneAtATime = new Object();
    /** What the settings file changed when it was last applied, and the file's name among the kept ones: whoever wrote it did that. */
    @Nullable private String confWritten;
    @NonNull private Map<String, Setup.Change> confChanged = Collections.emptyMap();

    @NonNull
    public static synchronized LauncherStates of(@NonNull Context context) {
        if (shared == null) {
            Context app = context.getApplicationContext();
            File folder = new File(app.getFilesDir(), "states");
            KeptFiles kept = new KeptFiles(new File(folder, "files"));
            shared = new LauncherStates(new SetupStores(app, kept), new SavedStates(folder, kept));
        }
        return shared;
    }

    @VisibleForTesting
    LauncherStates(@NonNull Stores stores, @NonNull SavedStates saved) {
        this.stores = stores;
        this.saved = saved;
    }

    /** What is saved. Read from any thread. */
    @NonNull
    public SavedStates saved() {
        return saved;
    }

    /**
     * Does {@code work} for {@code answer} of {@code chat} and keeps what it changed. {@code pictures}: it may set a
     * wallpaper. {@code heard} is told of it, where there is anything.
     */
    @WorkerThread
    public <T> T by(long chat, long answer, boolean pictures, @NonNull Listener heard, @NonNull Callable<T> work) throws Exception {
        synchronized (oneAtATime) {
            Look before = stores.read(pictures);
            try {
                return work.call();
            } finally {
                Look after = stores.read(pictures);
                keep(chat, answer, new Changed(before.setup.to(after.setup), before.settings, after.settings), heard);
            }
        }
    }

    /** What the user's own files hold now, for {@link #byFiles}. */
    @WorkerThread
    @NonNull
    public Setup files() {
        return stores.readFiles();
    }

    /** {@code answer} of {@code chat} wrote files itself since {@code before}; gives what they hold now. */
    @WorkerThread
    @NonNull
    public Setup byFiles(long chat, long answer, @NonNull Setup before, @NonNull Listener heard) {
        synchronized (oneAtATime) {
            Setup now = stores.readFiles();
            keep(chat, answer, new Changed(before.to(now), Collections.emptyMap(), Collections.emptyMap()), heard);
            return now;
        }
    }

    private void keep(long chat, long answer, @NonNull Changed changed, @NonNull Listener heard) {
        Map<String, Setup.Change> all = changed.changes;
        Setup.Change conf = all.get(CONF);
        if (conf != null && conf.after != null && conf.after.equals(confWritten)) {
            all = Setup.joined(confChanged, all);
            confWritten = null;
            confChanged = Collections.emptyMap();
        }
        if (all.isEmpty()) return;
        saved.changed(chat, answer, all);
        heard.changed(new Changed(all, changed.before, changed.after));
    }

    /**
     * Does {@code work}, which has the settings file {@code text} change the settings. Where a chat wrote the file, that is
     * the chat's doing: it is known for it now, or only once the chat's step has ended.
     */
    @WorkerThread
    public void byConf(@NonNull File file, @NonNull Runnable work) {
        synchronized (oneAtATime) {
            Look before = stores.read(false);
            work.run();
            Map<String, Setup.Change> changes = before.setup.to(stores.read(false).setup);
            String held = stores.keep(file);
            changes.remove(CONF);
            if (held == null || changes.isEmpty()) return;
            for (SavedStates.State each : saved.list()) {
                for (long answer : each.answers()) {
                    Setup.Change wrote = each.changes(answer).get(CONF);
                    if (wrote == null || !held.equals(wrote.after)) continue;
                    saved.changed(each.chat, answer, changes);
                    return;
                }
            }
            confWritten = held;
            confChanged = changes;
        }
    }

    /** Puts back what {@code answer} of {@code chat} changed. */
    @WorkerThread
    @NonNull
    public Back undo(long chat, long answer) {
        synchronized (oneAtATime) {
            SavedStates.State state = saved.ofChat(chat);
            if (state == null) return new Back();
            Map<String, Setup.Change> last = state.changes(answer);
            Back back = back(last);
            saved.undone(chat, answer, back.back);
            // A later answer changed them again: its Undo leads back to what this one left.
            for (String entry : state.touched(answer)) if (!last.containsKey(entry)) back.kept.add(entry);
            return back;
        }
    }

    /**
     * Puts the launcher back to {@code state}: undoes all its chat changed, or writes the whole of it. What that changes
     * is saved first as {@code before}, where it has a name, so that there is a way back from here as well.
     */
    @WorkerThread
    @NonNull
    public Back backTo(@NonNull SavedStates.State state, @Nullable String before) {
        synchronized (oneAtATime) {
            if (before != null) saved.save(before, stores.read(true).setup);
            if (state.whole == null) {
                Back back = back(state.changes());
                saved.remove(state.id);
                return back;
            }
            Setup now = stores.read(true).setup;
            return write(now.backTo(state.whole));
        }
    }

    /** Saves the launcher as it is now as {@code name}. */
    @WorkerThread
    @NonNull
    public SavedStates.State save(@NonNull String name) {
        synchronized (oneAtATime) {
            return saved.save(name, stores.read(true).setup);
        }
    }

    @NonNull
    private Back back(@NonNull Map<String, Setup.Change> changes) {
        boolean pictures = false;
        for (String entry : changes.keySet()) pictures |= Setup.part(entry).equals(SetupStores.WALLPAPER);
        Setup.Way way = stores.read(pictures).setup.back(changes);
        Back back = write(way);
        for (String entry : changes.keySet()) if (!back.failed.contains(entry) && !back.kept.contains(entry)) back.back.add(entry);
        return back;
    }

    @NonNull
    private Back write(@NonNull Setup.Way way) {
        Back back = new Back();
        back.kept.addAll(way.kept);
        if (way.writes.isEmpty()) return back;
        back.failed.addAll(stores.write(new TreeMap<>(way.writes)));
        boolean pictures = false;
        for (String entry : way.writes.keySet()) pictures |= Setup.part(entry).equals(SetupStores.WALLPAPER);
        Map<String, String> now = stores.read(pictures).setup.entries;
        for (Map.Entry<String, String> each : way.writes.entrySet()) {
            if (back.failed.contains(each.getKey())) continue;
            back.back.add(each.getKey());
            // Put back, and it reads otherwise than it was kept: a picture is packed anew. It is the same to every state.
            saved.reads(each.getKey(), each.getValue(), now.get(each.getKey()));
        }
        return back;
    }
}
