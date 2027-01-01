package com.termux.app.chrome.wallpaper;

import android.content.Context;
import android.net.Uri;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.termux.app.chrome.ManagedWallpaper;
import com.termux.app.chrome.FramedPicture;
import com.termux.app.chrome.WallpaperPictureReader;
import com.termux.shared.logger.Logger;
import com.termux.shared.termux.settings.preferences.TermuxAppSharedPreferences;
import com.termux.shared.termux.settings.preferences.TermuxPreferenceConstants.TERMUX_APP;

import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;

/**
 * {@link PendingWallpaper.Port} on the launcher's files: the exact copy under
 * {@code managed-wallpaper/} is what the live screen reads, so a preview replaces it (app-only
 * mark, {@link ManagedWallpaper#previewInApp}) and the one previous copy sits in
 * {@code managed-wallpaper/previous/} with a small state file (the app-only mark, the system id,
 * the colour seed and the copy's age), so putting it back leaves the screen as it was. The marker
 * is {@code managed-wallpaper/previous/pending}: the transaction record ({@link PendingTxnRecord}), which
 * is what recovery reads, never the app-only preference. All blocking; off the main thread. After a
 * show, undo or discard returns true the caller re-reads the picture the way a landed managed
 * file is ({@code refreshWallpaperSourceFacts}, {@code blurCache().clearForWallpaperChange()}).
 */
public final class PendingWallpaperPort implements PendingWallpaper.Port {

    private static final String LOG_TAG = "PendingWallpaperPort";
    private static final String PREVIOUS_DIR = "previous";
    private static final String COPY = "exact.png";
    private static final String STATE = "state";
    private static final String MARKER = "pending";

    @NonNull private final Context mApp;
    @NonNull private final HomeWallpaper mHome;

    public PendingWallpaperPort(@NonNull Context context) {
        mApp = context.getApplicationContext();
        mHome = HomeWallpaper.of(mApp);
    }

    @NonNull
    private File previousDir() {
        File dir = new File(WallpaperPictureReader.managedWallpaperExactFile(mApp).getParentFile(),
            PREVIOUS_DIR);
        //noinspection ResultOfMethodCallIgnored
        dir.mkdirs();
        return dir;
    }

    @Nullable
    private TermuxAppSharedPreferences prefs() {
        return TermuxAppSharedPreferences.build(mApp, false);
    }

    /** All or nothing: the state file, written last and atomically, is what makes a snapshot usable. */
    @Override
    public boolean keepPrevious() {
        WallpaperMutationLock.lock();
        try {
            return keepPreviousLocked();
        } finally {
            WallpaperMutationLock.unlock();
        }
    }

    private boolean keepPreviousLocked() {
        TermuxAppSharedPreferences prefs = prefs();
        if (prefs == null) return false;
        File exact = WallpaperPictureReader.managedWallpaperExactFile(mApp);
        File dir = previousDir();
        File copy = new File(dir, COPY);
        File state = new File(dir, STATE);
        File stateStaged = new File(dir, STATE + ".tmp");
        dropPrevious();
        try {
            boolean hadExact = exact.isFile();
            long mtime = 0L;
            if (hadExact) {
                FramedPicture.copy(exact, copy);
                mtime = exact.lastModified();
            }
            String text = (hadExact ? 1 : 0) + " " + mtime + " " + (prefs.isWallpaperAppOnly() ? 1 : 0)
                + " " + prefs.getManagedWallpaperSystemId() + " " + prefs.getWallpaperAppOnlySeed()
                + " " + prefs.getWallpaperAppOnlySeedStamp();
            Files.write(stateStaged.toPath(), text.getBytes(StandardCharsets.UTF_8));
            if (!stateStaged.renameTo(state)) throw new IOException("state not promoted");
            return true;
        } catch (IOException | RuntimeException e) {
            Logger.logStackTraceWithMessage(LOG_TAG, "Keeping the previous picture failed", e);
            dropPrevious();
            return false;
        }
    }

    /** Home sets counted when the hold was taken; -1 before any. */
    private long mHeldSets = -1L;

    @Override
    public void begin() {
        WallpaperMutationLock.lock();
    }

    @Override
    public void end() {
        WallpaperMutationLock.unlock();
    }

    @Override
    public void holdTaken() {
        mHeldSets = WallpaperMutationLock.homeSets();
    }

    @Override
    public boolean holdCurrent() {
        return mHeldSets < 0 || mHeldSets == WallpaperMutationLock.homeSets();
    }

    @Override
    public boolean showInApp(@NonNull File picture) {
        TermuxAppSharedPreferences prefs = prefs();
        WallpaperMutationLock.lock();
        try {
            Uri staged = ManagedWallpaper.stageSource(picture, ManagedWallpaper.previewTempFile(mApp));
            return prefs != null && staged != null && ManagedWallpaper.previewInApp(mApp, staged, prefs);
        } finally {
            WallpaperMutationLock.unlock();
        }
    }

    /** The exact copy stays on disk, unmarked: nothing reads it then, and a restore replaces it. */
    @Override
    public boolean showPhone() {
        WallpaperMutationLock.lock();
        try {
            TermuxAppSharedPreferences prefs = prefs();
            return prefs != null && prefs.commitWallpaperAppOnlyState(false,
                TERMUX_APP.DEFAULT_VALUE_MANAGED_WALLPAPER_SYSTEM_ID, prefs.getWallpaperAppOnlySeed(),
                prefs.getWallpaperAppOnlySeedStamp());
        } finally {
            WallpaperMutationLock.unlock();
        }
    }

    @Override
    public boolean restorePrevious() {
        WallpaperMutationLock.lock();
        try {
            return restorePreviousLocked();
        } finally {
            WallpaperMutationLock.unlock();
        }
    }

    private boolean restorePreviousLocked() {
        TermuxAppSharedPreferences prefs = prefs();
        File stateFile = new File(previousDir(), STATE);
        if (prefs == null || !stateFile.isFile()) return false;
        try {
            String[] s = new String(Files.readAllBytes(stateFile.toPath()), StandardCharsets.UTF_8)
                .trim().split(" ");
            boolean hadExact = "1".equals(s[0]);
            long mtime = Long.parseLong(s[1]);
            File exact = WallpaperPictureReader.managedWallpaperExactFile(mApp);
            File copy = new File(previousDir(), COPY);
            if (hadExact) {
                if (!copy.isFile()) return false;
                // Copied beside the exact copy and renamed over it: a failure midway leaves it whole.
                FramedPicture.copy(copy, exact);
                //noinspection ResultOfMethodCallIgnored
                exact.setLastModified(mtime);
            } else {
                // Home had no copy of its own: the preview must go, or the restore has not happened
                // and the record and snapshot stay for a retry.
                FramedPicture.delete(exact);
                if (exact.exists()) {
                    Logger.logError(LOG_TAG, "Removing the preview failed");
                    return false;
                }
            }
            // One synchronous edit, after the copy is back: the callers drop the record and the
            // snapshot next, so a write that did not reach the file keeps them.
            if (!prefs.commitWallpaperAppOnlyState("1".equals(s[2]), Integer.parseInt(s[3]),
                Integer.parseInt(s[4]), Long.parseLong(s[5]))) {
                Logger.logError(LOG_TAG, "Persisting the previous picture's preferences failed");
                return false;
            }
            return true;
        } catch (IOException | RuntimeException e) {
            Logger.logStackTraceWithMessage(LOG_TAG, "Putting the previous picture back failed", e);
            return false;
        }
    }

    /**
     * The photo that was set for the launcher alone; null when Home's picture is the phone's. A
     * photo that is only being tried is not one: the set picture is then the copy kept aside. The
     * caller holds the wallpaper lock.
     */
    @Nullable
    File launchersOwnPhoto() {
        TermuxAppSharedPreferences prefs = prefs();
        if (prefs == null) return null;
        File stateFile = new File(previousDir(), STATE);
        if (!stateFile.isFile()) {
            return WallpaperPictureReader.appOnlyPictureOnDisk(mApp, prefs)
                ? WallpaperPictureReader.managedWallpaperExactFile(mApp) : null;
        }
        try {
            String[] s = new String(Files.readAllBytes(stateFile.toPath()), StandardCharsets.UTF_8).trim().split(" ");
            File copy = new File(previousDir(), COPY);
            return "1".equals(s[0]) && "1".equals(s[2]) && copy.isFile() ? copy : null;
        } catch (IOException | RuntimeException e) {
            Logger.logStackTraceWithMessage(LOG_TAG, "Reading the previous picture's state failed", e);
            return null;
        }
    }

    @Override
    public void dropPrevious() {
        File dir = previousDir();
        File copy = new File(dir, COPY);
        deleteCopy(copy);
        //noinspection ResultOfMethodCallIgnored
        new File(dir, STATE).delete();
        //noinspection ResultOfMethodCallIgnored
        new File(dir, STATE + ".tmp").delete();
    }

    private static void deleteCopy(@NonNull File copy) {
        FramedPicture.delete(copy);
    }

    /** The engine's own set is running (guarded by the wallpaper lock): it is not a newer one. */
    private static boolean sOwnSet;

    static boolean ownSetRunning() {
        return sOwnSet;
    }

    /**
     * Another set replaced Home's picture for good (called under the wallpaper lock): a pending
     * preview's record goes, then its snapshot, so a recovery after a death finds nothing to put
     * back over the newer picture. The live engine learns it from the set count.
     */
    static void dropForNewerHomeSet(@NonNull Context context) {
        PendingWallpaperPort port = new PendingWallpaperPort(context);
        if (port.txn() == null) return;
        if (port.clearTxn()) {
            port.dropPrevious();
            Logger.logInfo(LOG_TAG, "A newer Home set ended the pending preview's record");
        } else {
            Logger.logError(LOG_TAG, "Removing the stale preview record failed");
        }
    }

    @Nullable
    @Override
    public String commitOnPhone(@NonNull File picture, int flags, @Nullable String recordLock) {
        WallpaperMutationLock.lock();
        boolean outer = !sOwnSet;
        sOwnSet = true;
        try {
            return WallpaperSlots.applyPhotoNow(mApp, picture, flags, true, recordLock,
                HomeWallpaper.SetKind.EDIT_COMMIT);
        } finally {
            if (outer) sOwnSet = false;
            WallpaperMutationLock.unlock();
        }
    }

    @Nullable
    @Override
    public String commitAppOnly(@NonNull File picture) {
        WallpaperMutationLock.lock();
        boolean outer = !sOwnSet;
        sOwnSet = true;
        try {
            return WallpaperSlots.applyAppOnlyNow(mApp, picture, HomeWallpaper.SetKind.EDIT_COMMIT);
        } finally {
            if (outer) sOwnSet = false;
            WallpaperMutationLock.unlock();
        }
    }

    @Nullable
    @Override
    public String commitPhone() {
        WallpaperMutationLock.lock();
        boolean outer = !sOwnSet;
        sOwnSet = true;
        try {
            TermuxAppSharedPreferences prefs = prefs();
            if (prefs == null || !showPhone()) return "wallpaper_failed";
            LayeredPhotoWallpaper.forget(prefs.getSharedPreferences());
            FramedPicture.delete(WallpaperPictureReader.managedWallpaperExactFile(mApp));
            WallpaperMutationLock.homeSetLanded(mApp);
            return null;
        } finally {
            if (outer) sOwnSet = false;
            WallpaperMutationLock.unlock();
        }
    }

    @Override
    public boolean keepOriginal(@NonNull File original) {
        return mHome.adopt(original);
    }

    @Override
    public void clearOriginal() {
        mHome.clear();
    }

    @Override
    public boolean writeTxn(@NonNull PendingWallpaper.Txn state) {
        boolean ok = record().write(state);
        if (!ok) Logger.logError(LOG_TAG, "Writing the transaction record failed: " + state);
        return ok;
    }

    @Nullable
    @Override
    public PendingWallpaper.Txn txn() {
        return record().read();
    }

    @Override
    public boolean clearTxn() {
        return record().clear();
    }

    @NonNull
    private PendingTxnRecord record() {
        return new PendingTxnRecord(new File(previousDir(), MARKER));
    }
}
