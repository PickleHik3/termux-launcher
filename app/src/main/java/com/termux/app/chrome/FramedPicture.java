package com.termux.app.chrome;

import androidx.annotation.NonNull;

import com.termux.shared.logger.Logger;

import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;

/**
 * A picture file and the home view record beside it ({@link WallCanvasRecord}) as one thing: the
 * one place that copies, moves and deletes the pair, so a picture never travels without its
 * framing and never keeps a stale one. The record stays a sidecar file ({@code <name>.canvas}), so
 * pictures stored before this existed keep their framing.
 *
 * <p>A copy or move stages the picture and its record beside the target, then promotes them with
 * the target's old record set aside: a failure leaves the target and its record as they were, and
 * a death between the two renames leaves the new picture with none, never with the old one's. A
 * picture with no record clears the target's. Any thread; the caller holds whatever lock keeps
 * two writers off one target.</p>
 */
public final class FramedPicture {

    private static final String LOG_TAG = "FramedPicture";
    private static final String PART = ".part";
    private static final String ASIDE = ".old";

    private FramedPicture() {
    }

    /** {@code picture} and its record's file, for a caller that lists a folder. */
    @NonNull
    public static File[] files(@NonNull File picture) {
        return new File[] {picture, WallCanvasRecord.fileFor(picture)};
    }

    /** Whether {@code picture} has a record beside it (not that it fits). */
    public static boolean hasFraming(@NonNull File picture) {
        return WallCanvasRecord.fileFor(picture).isFile();
    }

    /**
     * Makes {@code to} a copy of {@code from} with its record, or without one when {@code from}
     * has none. Staged: a failure throws and leaves {@code to} and its record as they were. Copying
     * a picture onto itself changes nothing.
     */
    public static void copy(@NonNull File from, @NonNull File to) throws IOException {
        if (sameFile(from, to)) return;
        File picturePart = partOf(to);
        File recordPart = partOf(WallCanvasRecord.fileFor(to));
        try {
            copyBytes(from, picturePart);
            File record = WallCanvasRecord.fileFor(from);
            if (record.isFile()) {
                try {
                    copyBytes(record, recordPart);
                } catch (IOException e) {
                    // The picture goes without framing rather than not at all, as it always has.
                    Logger.logStackTraceWithMessage(LOG_TAG, "Failed to copy the home view record", e);
                    recordPart.delete();
                }
            }
            if (!promote(picturePart, recordPart.isFile() ? recordPart : null, to)) {
                throw new IOException("Cannot replace " + to);
            }
        } finally {
            picturePart.delete();
            recordPart.delete();
        }
    }

    /**
     * Renames {@code from} to {@code to} and its record with it (or removes {@code to}'s when
     * {@code from} has none). False, with {@code to} and its record as they were, when the picture
     * could not be renamed.
     */
    public static boolean move(@NonNull File from, @NonNull File to) {
        if (sameFile(from, to)) return from.isFile();
        if (!from.isFile()) return false;
        File record = WallCanvasRecord.fileFor(from);
        return promote(from, record.isFile() ? record : null, to);
    }

    /** Deletes {@code picture} and its record. */
    public static void delete(@NonNull File picture) {
        //noinspection ResultOfMethodCallIgnored
        picture.delete();
        clearFraming(picture);
    }

    /** Removes {@code picture}'s record and leaves the picture: a picture put there with none. */
    public static void clearFraming(@NonNull File picture) {
        File record = WallCanvasRecord.fileFor(picture);
        if (record.exists() && !record.delete()) {
            Logger.logError(LOG_TAG, "Failed to remove a stale home view record");
        }
    }

    /**
     * Makes {@code to}'s record a copy of {@code from}'s, or removes it when {@code from} has none:
     * for a picture whose bytes are already where they belong, or whose framing is kept under a
     * name of its own.
     */
    public static void carryFraming(@NonNull File from, @NonNull File to) {
        if (sameFile(from, to)) return;
        File record = WallCanvasRecord.fileFor(from);
        File target = WallCanvasRecord.fileFor(to);
        if (!record.isFile()) {
            clearFraming(to);
            return;
        }
        File part = partOf(target);
        try {
            copyBytes(record, part);
            if (!part.renameTo(target)) throw new IOException("rename failed");
        } catch (IOException e) {
            Logger.logStackTraceWithMessage(LOG_TAG, "Failed to carry the home view record", e);
            clearFraming(to);
        } finally {
            part.delete();
        }
    }

    /**
     * Puts {@code picture} at {@code to} and {@code record} (null for none) beside it. The target's
     * old record is moved aside first and put back when the picture cannot be placed.
     */
    private static boolean promote(@NonNull File picture, File record, @NonNull File to) {
        File target = WallCanvasRecord.fileFor(to);
        File aside = new File(target.getPath() + ASIDE);
        boolean hadOld = target.exists();
        if (hadOld) {
            aside.delete();
            if (!target.renameTo(aside)) {
                Logger.logError(LOG_TAG, "Failed to set the old home view record aside");
                return false;
            }
        }
        if (!picture.renameTo(to)) {
            if (hadOld && !aside.renameTo(target)) {
                Logger.logError(LOG_TAG, "Failed to put the old home view record back");
            }
            return false;
        }
        if (record != null && !record.renameTo(target)) {
            Logger.logError(LOG_TAG, "Failed to place the home view record");
            record.delete();
        }
        if (hadOld) aside.delete();
        return true;
    }

    private static boolean sameFile(@NonNull File a, @NonNull File b) {
        return a.getAbsoluteFile().equals(b.getAbsoluteFile());
    }

    @NonNull
    private static File partOf(@NonNull File file) {
        return new File(file.getPath() + PART);
    }

    private static void copyBytes(@NonNull File from, @NonNull File to) throws IOException {
        try (InputStream in = new FileInputStream(from); OutputStream out = new FileOutputStream(to, false)) {
            byte[] buffer = new byte[8192];
            int read;
            while ((read = in.read(buffer)) != -1) out.write(buffer, 0, read);
            out.flush();
        }
    }
}
