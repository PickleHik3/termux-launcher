package com.termux.app.chrome.wallpaper;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;

/**
 * {@link PendingWallpaper}'s transaction record as one small file: its content is the state's
 * name. A write goes to a temporary file, is synced to disk, then renamed over the record, so a
 * reader finds the old state or the new one, never a torn one, and a state that {@link #write}
 * reported is on disk before the step it guards begins. No Android, so it is tested on the JVM.
 */
final class PendingTxnRecord {

    private final File mFile;

    PendingTxnRecord(@NonNull File file) {
        mFile = file;
    }

    /** Writes {@code state} durably; false when it could not (the old state stays). */
    boolean write(@NonNull PendingWallpaper.Txn state) {
        File dir = mFile.getParentFile();
        if (dir != null && !dir.isDirectory() && !dir.mkdirs()) return false;
        File staged = new File(mFile.getPath() + ".tmp");
        try (FileOutputStream out = new FileOutputStream(staged, false)) {
            out.write(state.name().getBytes(StandardCharsets.UTF_8));
            out.flush();
            out.getFD().sync();
        } catch (IOException | RuntimeException e) {
            //noinspection ResultOfMethodCallIgnored
            staged.delete();
            return false;
        }
        if (staged.renameTo(mFile)) return true;
        //noinspection ResultOfMethodCallIgnored
        staged.delete();
        return false;
    }

    /**
     * The state on disk, null when there is no record. A file that is not a known state (an
     * empty one from an older build) reads as PREVIEWING: the safe one, which puts the previous
     * picture back.
     */
    @Nullable
    PendingWallpaper.Txn read() {
        if (!mFile.isFile()) return null;
        try {
            String name = new String(Files.readAllBytes(mFile.toPath()), StandardCharsets.UTF_8).trim();
            for (PendingWallpaper.Txn state : PendingWallpaper.Txn.values()) {
                if (state.name().equals(name)) return state;
            }
        } catch (IOException | RuntimeException ignored) {
            // Unreadable: treated as a record that is there.
        }
        return PendingWallpaper.Txn.PREVIEWING;
    }

    /** Removes the record; false when it is still there (its snapshot must then be kept). */
    boolean clear() {
        //noinspection ResultOfMethodCallIgnored
        new File(mFile.getPath() + ".tmp").delete();
        return !mFile.exists() || mFile.delete();
    }
}
