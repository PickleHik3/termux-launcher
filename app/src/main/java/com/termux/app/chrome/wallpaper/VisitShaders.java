package com.termux.app.chrome.wallpaper;

import android.content.Context;
import android.content.SharedPreferences;
import android.os.Handler;
import android.os.Looper;

import androidx.annotation.MainThread;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.annotation.WorkerThread;

import com.termux.app.chrome.scene.ScenePreview;
import com.termux.app.chrome.scene.ShaderStore;
import com.termux.app.chrome.scene.WallpaperMotion;
import com.termux.shared.logger.Logger;
import com.termux.shared.termux.settings.preferences.TermuxAppSharedPreferences;

import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collection;
import java.util.Collections;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * What one visit to edit mode did to the saved shaders, so that Undo, Revert and leaving without keeping take it back:
 * an Apply in a shader's editor, which writes over its files, and Delete, which only takes it off the list until the
 * visit is kept. The files never go while the scene may still read them, and a process that dies keeps what was
 * applied and has deleted nothing.
 *
 * <p>Edit mode has one visit at a time, carried over a rebuild of the window ({@link #current}). Files are read and
 * written on the Wallpaper card's worker ({@link WallpaperLiveHost#IO}), in the order they were asked for.</p>
 */
final class VisitShaders {

    private static final String LOG_TAG = "VisitShaders";
    private static final String DIR = "shaders_before";
    private static final AtomicInteger SEQ = new AtomicInteger();

    /** One change to one shader, as what stood before it. */
    static final class Change {
        @NonNull final String id;
        /** It was on the list. */
        final boolean listed;
        /** A copy of its files; null when the change left them alone. */
        @Nullable final File files;
        /** It put the shader back to how the visit found it. */
        final boolean opening;

        Change(@NonNull String id, boolean listed, @Nullable File files, boolean opening) {
            this.id = id;
            this.listed = listed;
            this.files = files;
            this.opening = opening;
        }
    }

    /** The visit under way, and those that ended and whose files are still being settled. */
    private static final List<VisitShaders> VISITS = new CopyOnWriteArrayList<>();
    @NonNull private static VisitShaders sCurrent = new VisitShaders();
    /** File work asked for and not done yet, of any visit; main thread. */
    private static int sWriting;
    private static final List<Runnable> sWhenWritten = new ArrayList<>();
    private static boolean sSwept;

    /** Every change that stands, oldest first. Guarded by this. */
    private final List<Change> mStanding = new ArrayList<>();
    /** The shaders that are off the list. Guarded by this. */
    private final Set<String> mOff = new HashSet<>();
    private final String mName = System.currentTimeMillis() + "-" + SEQ.incrementAndGet();

    private VisitShaders() {
        VISITS.add(this);
    }

    /** The visit under way. */
    @NonNull
    static synchronized VisitShaders current() {
        return sCurrent;
    }

    /** The visit is over; the next starts with nothing changed. The caller keeps what it is handed, or lets it go. */
    @MainThread
    @NonNull
    static synchronized VisitShaders end() {
        VisitShaders ended = sCurrent;
        sCurrent = new VisitShaders();
        return ended;
    }

    /** Whether {@code id} is deleted for now: its files are there, and nothing lists or plays it. Any thread. */
    static boolean isOff(@NonNull String id) {
        for (VisitShaders each : VISITS) {
            synchronized (each) {
                if (each.mOff.contains(id)) return true;
            }
        }
        return false;
    }

    // ------------------------------------------------------------------ the changes

    /**
     * {@code id} is about to be written by an Apply: its files are copied first, without {@code drafts}, the pictures
     * picked for it that no Apply has kept. {@code listed}: it is saved already; a copy made just now goes again with Undo.
     */
    @WorkerThread
    @NonNull
    Change applies(@NonNull Context context, @NonNull String id, boolean listed, @NonNull Collection<String> drafts)
        throws IOException {
        mContext = context.getApplicationContext();
        File files = listed ? folder(context) : null;
        if (files != null) copy(ShaderStore.shaderDir(context, id), files, drafts);
        Change change = new Change(id, listed, files, false);
        synchronized (this) {
            mStanding.add(change);
        }
        return change;
    }

    /** {@code id} goes off the list. Its files go when the visit is kept. */
    @MainThread
    @NonNull
    Change delete(@NonNull Context context, @NonNull String id) {
        mContext = context.getApplicationContext();
        Change change = new Change(id, true, null, false);
        synchronized (this) {
            mStanding.add(change);
            mOff.add(id);
        }
        return change;
    }

    /** What {@code change} did is taken back; the newest first. The files follow ({@link #whenWritten}). */
    @MainThread
    void undo(@NonNull Change change) {
        synchronized (this) {
            if (!mStanding.remove(change)) return;
            list(change.id, change.listed);
        }
        final Context app = mContext;
        if (change.files != null && app != null) write(() -> putBack(app, change));
    }

    /** Every shader as the visit found it; a change for each that was not, for one step together. */
    @MainThread
    @NonNull
    List<Change> putOpeningBack() {
        final Context app = mContext;
        List<Change> out = new ArrayList<>();
        if (app == null) return out;
        synchronized (this) {
            Set<String> ids = new LinkedHashSet<>();
            for (Change each : mStanding) ids.add(each.id);
            for (String id : ids) {
                if (!changed(id)) continue;
                Change first = first(id, false), written = first(id, true), last = null;
                for (Change each : mStanding) if (each.id.equals(id) && each.files != null) last = each;
                final File now = last == null || last.opening ? null : folder(app);
                Change back = new Change(id, !mOff.contains(id), now, true);
                if (now != null) {
                    write(() -> {
                        copy(ShaderStore.shaderDir(app, id), now, Collections.emptyList());
                        putBack(app, written);
                    });
                }
                list(id, first.listed);
                mStanding.add(back);
                out.add(back);
            }
        }
        return out;
    }

    /** Whether {@code id} stands otherwise than the visit found it. */
    synchronized boolean changed(@NonNull String id) {
        for (int i = mStanding.size() - 1; i >= 0; i--) {
            if (mStanding.get(i).id.equals(id)) return !mStanding.get(i).opening;
        }
        return false;
    }

    /**
     * The window was rebuilt, which puts a tried wallpaper back: a deleted shader that plays again for that is on the
     * list again too. What stands then, oldest first, for the new window's steps.
     */
    @MainThread
    @NonNull
    List<Change> rebuilt() {
        final Context app = mContext;
        if (app == null) return Collections.emptyList();
        WallpaperMotion plays = stored(app);
        for (Change each : changes()) {
            if (plays != null && each.files == null && each.listed && !each.opening && isOff(each.id)
                && LiveSceneLogic.inUse(plays, each.id)) undo(each);
        }
        return changes();
    }

    @NonNull
    private synchronized List<Change> changes() {
        return new ArrayList<>(mStanding);
    }

    /** The wallpaper Done set last; null when it cannot be read. */
    @Nullable
    private static WallpaperMotion stored(@NonNull Context app) {
        TermuxAppSharedPreferences prefs = TermuxAppSharedPreferences.build(app, false);
        SharedPreferences stored = prefs == null ? null : prefs.getSharedPreferences();
        return stored == null ? null : ShaderStore.readMotion(stored);
    }

    /** The first change of {@code id}, or the first that wrote its files; null when there is none. */
    @Nullable
    private Change first(@NonNull String id, boolean written) {
        for (Change each : mStanding) if (each.id.equals(id) && (!written || each.files != null)) return each;
        return null;
    }

    private void list(@NonNull String id, boolean listed) {
        if (listed) mOff.remove(id);
        else mOff.add(id);
    }

    // ------------------------------------------------------------------ the end of the visit

    /**
     * The visit was kept, and the wallpaper it chose is set, or is not to be: what was deleted goes for good. A shader
     * that plays all the same, as the wallpaper after it could not be set, stays on the list.
     */
    @MainThread
    void keep() {
        final Context app = mContext;
        if (untouched() || app == null) return;
        final WallpaperMotion plays = stored(app);
        write(() -> {
            for (String id : off()) if (plays != null && !LiveSceneLogic.inUse(plays, id)) ShaderStore.delete(app, id);
            settled(app);
        });
    }

    /**
     * The visit ended without being kept. Discard has put everything back by then; on any other way out, as another app
     * that came in front, what was deleted is back and what was applied stays: nobody said that either should go.
     */
    @MainThread
    void letGo() {
        final Context app = mContext;
        if (untouched() || app == null) return;
        write(() -> {
            final List<String> made = new ArrayList<>();
            synchronized (this) {
                for (String id : off()) {
                    if (changed(id)) mOff.remove(id);
                    else made.add(id);
                }
            }
            // Copies made during the visit go once nothing plays them: the preview ends on the main thread.
            main().post(() -> WallpaperLiveHost.IO.execute(() -> {
                for (String id : made) ShaderStore.delete(app, id);
                settled(app);
            }));
        });
    }

    private boolean untouched() {
        if (mContext != null) return false;
        VISITS.remove(this);
        return true;
    }

    /** The app's, once something was changed, also where Undo took all of it back; null before. */
    @Nullable private volatile Context mContext;

    @NonNull
    private synchronized List<String> off() {
        return new ArrayList<>(mOff);
    }

    @WorkerThread
    private void settled(@NonNull Context app) {
        VISITS.remove(this);
        deleteTree(new File(root(app), mName));
    }

    // ------------------------------------------------------------------ the files

    /** {@code then} runs on the main thread once every file asked for is written: at once when none is on its way. */
    @MainThread
    static void whenWritten(@NonNull Runnable then) {
        if (sWriting == 0) then.run();
        else sWhenWritten.add(then);
    }

    private interface Work {
        void run() throws IOException;
    }

    @MainThread
    private static void write(@NonNull Work work) {
        sWriting++;
        WallpaperLiveHost.IO.execute(() -> {
            try {
                work.run();
            } catch (IOException | RuntimeException e) {
                Logger.logStackTraceWithMessage(LOG_TAG, "Putting a shader back failed", e);
            }
            main().post(() -> {
                if (--sWriting > 0) return;
                List<Runnable> waited = new ArrayList<>(sWhenWritten);
                sWhenWritten.clear();
                for (Runnable each : waited) each.run();
                // The shader that plays may be one of them.
                ScenePreview.reread();
            });
        });
    }

    @NonNull
    private static Handler main() {
        return new Handler(Looper.getMainLooper());
    }

    /** A name for the files as they stand now. */
    @NonNull
    private File folder(@NonNull Context context) {
        return new File(new File(root(context), mName), String.valueOf(SEQ.incrementAndGet()));
    }

    @NonNull
    static File root(@NonNull Context context) {
        return new File(new File(context.getFilesDir(), ShaderStore.WALLPAPER_DIR), DIR);
    }

    /** What a process that died left: its changes stand, so the copies of before go. Once a process, before the first. */
    @WorkerThread
    static void sweepOnce(@NonNull Context context) {
        synchronized (VisitShaders.class) {
            if (sSwept) return;
            sSwept = true;
        }
        deleteTree(root(context));
    }

    /** The shader's files as {@code before} holds them: each replaced in one move, the source last, then what came since goes. */
    @WorkerThread
    private static void putBack(@NonNull Context app, @NonNull Change before) throws IOException {
        File to = ShaderStore.shaderDir(app, before.id);
        if (before.files == null || !before.files.isDirectory()) return;
        copy(before.files, to, Collections.emptyList());
        List<String> held = Arrays.asList(names(before.files));
        for (String name : names(to)) {
            //noinspection ResultOfMethodCallIgnored
            if (!held.contains(name)) new File(to, name).delete();
        }
    }

    /** Each file keeps its time: whether a shader is the one that proved itself is read from it. */
    @WorkerThread
    private static void copy(@NonNull File from, @NonNull File to, @NonNull Collection<String> without) throws IOException {
        if (!to.isDirectory() && !to.mkdirs()) throw new IOException("cannot make " + to);
        List<String> names = new ArrayList<>(Arrays.asList(names(from)));
        names.removeIf(name -> {
            for (String each : without) if (name.equals(each) || name.startsWith(each + ".")) return true;
            return false;
        });
        // The source last: a shader read meanwhile has the pictures and settings its text asks for.
        if (names.remove(ShaderStore.SOURCE_FILE)) names.add(ShaderStore.SOURCE_FILE);
        byte[] piece = new byte[1 << 16];
        for (String name : names) {
            File source = new File(from, name), staged = new File(to, name + ".tmp"), target = new File(to, name);
            try (FileInputStream in = new FileInputStream(source); FileOutputStream out = new FileOutputStream(staged, false)) {
                for (int n; (n = in.read(piece)) > 0; ) out.write(piece, 0, n);
            }
            if (!staged.setLastModified(source.lastModified())) Logger.logError(LOG_TAG, "No time set on " + staged);
            if (!staged.renameTo(target)) throw new IOException("cannot replace " + target);
        }
    }

    @NonNull
    private static String[] names(@NonNull File dir) {
        String[] names = dir.list((d, name) -> new File(d, name).isFile());
        return names == null ? new String[0] : names;
    }

    private static void deleteTree(@NonNull File f) {
        File[] children = f.listFiles();
        if (children != null) for (File c : children) deleteTree(c);
        //noinspection ResultOfMethodCallIgnored
        f.delete();
    }
}
