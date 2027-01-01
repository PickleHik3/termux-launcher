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

import java.io.BufferedInputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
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
    /** The files of a saved shader from before its open editor wrote a first picture, by id. Worker only. */
    private final Map<String, File> mBeforeDraft = new HashMap<>();
    /** The visit ended, kept or not: what is written from here on is not taken back. */
    private volatile boolean mOver;
    /** How often Discard was chosen in it. */
    private volatile int mDiscards;
    /** Has Discard ask this visit too, before its first step; null for none. */
    @Nullable private Runnable mOnItsWay;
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
     * The editor of {@code id} is about to write a picture, which may take the name of a saved one: the files are copied
     * before the first. Undo of the Apply goes back to them, and so does an editor that closes without one.
     */
    @WorkerThread
    void drafts(@NonNull Context context, @NonNull String id) throws IOException {
        if (mOver || beforeDraft(context, id) != null || !ShaderStore.sourceFile(context, id).isFile()) return;
        mContext = context.getApplicationContext();
        File files = folder(context, id);
        copy(ShaderStore.shaderDir(context, id), files);
        mBeforeDraft.put(id, files);
    }

    /** The editor of {@code id} closed: without an Apply, its pictures are as they were. */
    @WorkerThread
    void dropsDraft(@NonNull Context context, @NonNull String id) {
        File files = beforeDraft(context, id);
        if (files == null) return;
        mBeforeDraft.remove(id);
        try {
            move(files, ShaderStore.shaderDir(context, id));
        } catch (IOException e) {
            Logger.logStackTraceWithMessage(LOG_TAG, "Dropping a picked picture failed", e);
        }
    }

    /** The copy from before the draft of {@code id}; null for none, or where the shader was saved from elsewhere since. */
    @WorkerThread
    @Nullable
    private File beforeDraft(@NonNull Context context, @NonNull String id) {
        File files = mBeforeDraft.get(id);
        if (files == null) return null;
        if (same(new File(files, ShaderStore.SOURCE_FILE), ShaderStore.sourceFile(context, id))) return files;
        forgetDraft(id);
        return null;
    }

    @WorkerThread
    private void forgetDraft(@NonNull String id) {
        File files = mBeforeDraft.remove(id);
        if (files != null) deleteTree(files);
    }

    /** Each Apply tells {@code told} that it is on its way. */
    @MainThread
    void setOnItsWay(@NonNull Runnable told) {
        mOnItsWay = told;
    }

    /** An Apply starts, which waits for its shader to be checked. {@link #discarded} takes what this returns. */
    @MainThread
    int applying() {
        if (mOnItsWay != null) mOnItsWay.run();
        return mDiscards;
    }

    /** Whether Discard was chosen since {@link #applying}: that Apply has nothing to write any more. */
    boolean discarded(int applying) {
        return mDiscards != applying;
    }

    /** Discard: every shader as the visit found it. */
    @MainThread
    void discard() {
        mDiscards++;
        putOpeningBack();
    }

    /**
     * {@code id} is about to be written by an Apply: its files are copied first. {@code listed}: it is saved already; a
     * copy made just now goes again with Undo.
     */
    @WorkerThread
    @NonNull
    Change applies(@NonNull Context context, @NonNull String id, boolean listed) throws IOException {
        mContext = context.getApplicationContext();
        File files = null;
        if (mOver) {
            forgetDraft(id);
        } else if (listed) {
            files = beforeDraft(context, id);
            if (files == null) copy(ShaderStore.shaderDir(context, id), files = folder(context, id));
            else mBeforeDraft.remove(id);
        }
        Change change = new Change(id, listed, files, false);
        synchronized (this) {
            mStanding.add(change);
            mOff.remove(id);
        }
        return change;
    }

    /** What {@code change} was for could not be written: the editor stays open, over the pictures it picked. */
    @MainThread
    void failed(@NonNull Change change) {
        final Context app = mContext;
        if (change.files == null || app == null) {
            undo(change);
            return;
        }
        synchronized (this) {
            if (!mStanding.remove(change)) return;
        }
        write(() -> {
            File dir = ShaderStore.shaderDir(app, change.id);
            for (String name : new String[] {ShaderStore.META_FILE, ShaderStore.SOURCE_FILE}) {
                File before = new File(change.files, name);
                if (before.isFile()) copy(before, new File(dir, name));
            }
            mBeforeDraft.put(change.id, change.files);
        });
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
        if (change.files != null && app != null) {
            write(() -> {
                forgetDraft(change.id);
                move(change.files, ShaderStore.shaderDir(app, change.id));
            });
        }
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
                // The first to write its files since they were last as the visit found them: it holds those.
                Change first = null, written = null;
                for (Change each : mStanding) {
                    if (!each.id.equals(id)) continue;
                    if (first == null) first = each;
                    if (each.opening) written = null;
                    else if (written == null && each.files != null) written = each;
                }
                final File opening = written == null ? null : written.files;
                final File now = opening == null ? null : folder(app, id);
                Change back = new Change(id, !mOff.contains(id), now, true);
                if (now != null) write(() -> exchange(app, id, opening, now));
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
        mOver = true;
        final Context app = mContext;
        if (untouched() || app == null) return;
        final WallpaperMotion plays = stored(app);
        final String held = PhotoShaderNotification.held();
        write(() -> {
            dropDrafts(app, held);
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
        mOver = true;
        final Context app = mContext;
        if (untouched() || app == null) return;
        final String held = PhotoShaderNotification.held();
        write(() -> {
            dropDrafts(app, held);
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

    /** An editor still open when the visit ends closes without an Apply; what Send to AI waits for stays. */
    @WorkerThread
    private void dropDrafts(@NonNull Context app, @Nullable String held) {
        for (String id : new ArrayList<>(mBeforeDraft.keySet())) if (!id.equals(held)) dropsDraft(app, id);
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

    /** A name for the files of {@code id} as they stand now. */
    @NonNull
    private File folder(@NonNull Context context, @NonNull String id) {
        return new File(new File(root(context), mName), SEQ.incrementAndGet() + "-" + id);
    }

    /** No copy of {@code id} is left to go back to. */
    @WorkerThread
    private void forgetCopies(@NonNull Context context, @NonNull String id) {
        File[] copies = new File(root(context), mName).listFiles();
        if (copies == null) return;
        for (File each : copies) if (each.getName().endsWith("-" + id)) deleteTree(each);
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

    /**
     * Revert: the files the shader stands with are kept in {@code now}, and those of {@code opening} put in their place.
     * Where the phone has no room for both, the shader as the visit found it is the one that stays.
     */
    @WorkerThread
    private void exchange(@NonNull Context app, @NonNull String id, @NonNull File opening, @NonNull File now)
        throws IOException {
        File dir = ShaderStore.shaderDir(app, id);
        if (!opening.isDirectory()) return;
        try {
            File saved = beforeDraft(app, id);
            copy(saved != null ? saved : dir, now);
            copy(opening, dir);
            keepOnly(dir, names(opening));
        } catch (IOException e) {
            Logger.logStackTraceWithMessage(LOG_TAG, "No copy of a shader that is put back", e);
            move(opening, dir);
            // Nor anything between: Undo would put that over the one shader that is left.
            forgetCopies(app, id);
        }
        forgetDraft(id);
    }

    /** {@code from}'s files become those of {@code to}, and {@code from} goes. Each takes its place in one move, which needs no room. */
    @WorkerThread
    private static void move(@NonNull File from, @NonNull File to) throws IOException {
        if (!from.isDirectory()) return;
        if (!to.isDirectory() && !to.mkdirs()) throw new IOException("cannot make " + to);
        List<String> names = names(from);
        for (String name : names) {
            if (!new File(from, name).renameTo(new File(to, name))) throw new IOException("cannot move " + name + " to " + to);
        }
        keepOnly(to, names);
        deleteTree(from);
    }

    @WorkerThread
    private static void copy(@NonNull File from, @NonNull File to) throws IOException {
        if (from.isDirectory()) {
            if (!to.isDirectory() && !to.mkdirs()) throw new IOException("cannot make " + to);
            for (String name : names(from)) copy(new File(from, name), new File(to, name));
            return;
        }
        // A file keeps its time: whether a shader is the one that proved itself is read from it.
        if (same(from, to)) {
            //noinspection ResultOfMethodCallIgnored
            to.setLastModified(from.lastModified());
            return;
        }
        File staged = new File(to.getPath() + ".tmp");
        try {
            try (FileInputStream in = new FileInputStream(from); FileOutputStream out = new FileOutputStream(staged, false)) {
                byte[] piece = new byte[1 << 16];
                for (int n; (n = in.read(piece)) > 0; ) out.write(piece, 0, n);
            }
            if (!staged.setLastModified(from.lastModified())) Logger.logError(LOG_TAG, "No time set on " + staged);
            if (!staged.renameTo(to)) throw new IOException("cannot replace " + to);
        } finally {
            //noinspection ResultOfMethodCallIgnored
            staged.delete();
        }
    }

    private static boolean same(@NonNull File one, @NonNull File other) {
        if (!one.isFile() || !other.isFile() || one.length() != other.length()) return false;
        try (InputStream a = new BufferedInputStream(new FileInputStream(one), 1 << 16);
             InputStream b = new BufferedInputStream(new FileInputStream(other), 1 << 16)) {
            for (int read; (read = a.read()) >= 0; ) if (read != b.read()) return false;
            return true;
        } catch (IOException e) {
            return false;
        }
    }

    private static void keepOnly(@NonNull File dir, @NonNull List<String> names) {
        for (String name : names(dir)) {
            //noinspection ResultOfMethodCallIgnored
            if (!names.contains(name)) new File(dir, name).delete();
        }
    }

    /** The source last: a shader read meanwhile has the pictures and settings its text asks for. */
    @NonNull
    private static List<String> names(@NonNull File dir) {
        String[] found = dir.list((d, name) -> new File(d, name).isFile());
        List<String> names = new ArrayList<>(found == null ? Collections.emptyList() : Arrays.asList(found));
        if (names.remove(ShaderStore.SOURCE_FILE)) names.add(ShaderStore.SOURCE_FILE);
        return names;
    }

    private static void deleteTree(@NonNull File f) {
        File[] children = f.listFiles();
        if (children != null) for (File c : children) deleteTree(c);
        //noinspection ResultOfMethodCallIgnored
        f.delete();
    }
}
