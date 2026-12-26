package com.termux.app.chrome.wallpaper;

import java.io.File;

/**
 * A fake screen, phone and disk for {@link PendingWallpaper}: what is shown, what Android holds,
 * the kept previous, the record and the photo original. {@link #crashAt} makes the n-th port call
 * throw, standing for a process death between two steps (state stays as it was left).
 */
final class FakeWallpaperPort implements PendingWallpaper.Port {

    /** Thrown at the crash point. */
    static final class Crash extends RuntimeException {
    }

    String onScreen = "committed";
    String phone = "committed";
    /** The kept previous picture's name; null when none. */
    String previous;
    boolean previousPartial;
    PendingWallpaper.Txn record;
    String original = "orig-committed";
    boolean failShow;
    boolean failKeep;
    boolean failRecord;
    boolean failKeepOriginal;
    boolean failRestore;
    /** The restore puts the picture back but its preferences do not reach the file. */
    boolean failRestorePrefs;
    boolean failClearTxn;
    boolean failLockRestoreOnce;
    /** The preferences are in the file: set by a restore, which a record's removal must follow. */
    boolean prefsDurable;
    boolean prefsDurableWhenRecordCleared;
    String commitError;
    int phoneSets;
    String lastRecordLock;
    int calls;
    int crashAt = -1;
    /** The flags of the last phone set. */
    int lastFlags;
    /** Launcher-only sets that landed. */
    int appOnlySets;
    /** Shows and sets fail for a picture whose file is gone, as the Android port's do. */
    boolean requireFiles;

    private void step() {
        if (depth == 0) stepsOutsideTxn++;
        if (calls++ == crashAt) throw new Crash();
    }

    @Override public boolean keepPrevious() {
        step();
        if (failKeep) {
            previousPartial = true;
            return false;
        }
        previous = onScreen;
        return true;
    }

    @Override public boolean showInApp(File picture) {
        step();
        if (failShow || (requireFiles && !picture.isFile())) return false;
        onScreen = picture.getName();
        return true;
    }

    @Override public boolean restorePrevious() {
        step();
        if (previous == null || failRestore) return false;
        if (failLockRestoreOnce) {
            failLockRestoreOnce = false;
            return false;
        }
        onScreen = previous;
        prefsDurable = !failRestorePrefs;
        return prefsDurable;
    }

    @Override public void dropPrevious() {
        step();
        previous = null;
        previousPartial = false;
    }

    @Override public String commitOnPhone(File picture, int flags, String recordLock) {
        step();
        if (commitError != null) return commitError;
        if (requireFiles && !picture.isFile()) return "not_found";
        lastFlags = flags;
        phone = picture.getName();
        if ((flags & 1) != 0) homeSets++;
        lastRecordLock = recordLock;
        // A Home set replaces the exact copy; a lock-only set leaves the screen alone.
        if ((flags & 1) != 0) onScreen = phone;
        phoneSets++;
        return null;
    }

    @Override public String commitAppOnly(File picture) {
        step();
        if (commitError != null) return commitError;
        if (requireFiles && !picture.isFile()) return "not_found";
        // The launcher's own picture: the exact copy, not the phone.
        onScreen = picture.getName();
        homeSets++;
        appOnlySets++;
        return null;
    }

    @Override public boolean showPhone() {
        step();
        if (failShow) return false;
        onScreen = "phone's";
        return true;
    }

    @Override public String commitPhone() {
        step();
        if (commitError != null) return commitError;
        onScreen = "phone's";
        homeSets++;
        return null;
    }

    @Override public boolean keepOriginal(File originalFile) {
        step();
        if (failKeepOriginal) return false;
        original = originalFile.getName();
        return true;
    }

    @Override public void clearOriginal() {
        step();
        original = null;
    }

    @Override public boolean writeTxn(PendingWallpaper.Txn state) {
        step();
        if (failRecord) return false;
        record = state;
        return true;
    }

    /** Home sets that landed (counted by every set but the engine's previews and restores). */
    long homeSets;
    long heldSets = -1L;
    /** Open transactions; the steps that ran outside one. */
    int depth;
    int stepsOutsideTxn;

    /** Another writer (launcherctl, a live scene) sets {@code name} on Home and Lock. */
    void foreignHomeSet(String name) {
        onScreen = name;
        phone = name;
        homeSets++;
    }

    /** Runs once at the next {@link #begin}: another wallpaper write that took the lock first. */
    Runnable onBegin;

    @Override public void begin() {
        Runnable first = onBegin;
        onBegin = null;
        if (first != null) first.run();
        depth++;
    }

    @Override public void end() {
        depth--;
    }

    @Override public void holdTaken() {
        heldSets = homeSets;
    }

    @Override public boolean holdCurrent() {
        return heldSets < 0 || heldSets == homeSets;
    }

    @Override public PendingWallpaper.Txn txn() {
        return record;
    }

    @Override public boolean clearTxn() {
        step();
        if (failClearTxn) return false;
        prefsDurableWhenRecordCleared = prefsDurable;
        record = null;
        return true;
    }
}
