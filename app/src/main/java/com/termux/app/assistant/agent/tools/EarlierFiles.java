package com.termux.app.assistant.agent.tools;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.annotation.VisibleForTesting;
import androidx.annotation.WorkerThread;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.Arrays;

/**
 * What files were before a chat changed them, a folder for each chat, so that the user can put one back. What it is
 * put back over is kept in its place: that comes back the same way, and nothing is lost by trying.
 */
@WorkerThread
public final class EarlierFiles {
    /** A larger file is not kept: a phone has little room, and what the user reads and writes is smaller. */
    @VisibleForTesting static final int MOST_BYTES = 512 * 1024;
    @VisibleForTesting static final int MOST_FILES = 50;

    public enum Outcome {
        BACK,
        /** As {@link #BACK}, and the file was no longer as the change had left it. */
        BACK_OVER_NEWER,
        FAILED
    }

    private final File root;

    public EarlierFiles(@NonNull File root) {
        this.root = root;
    }

    /** Keeps {@code file} as it is now; the name it can be put back by, or null when it cannot be kept. */
    @Nullable
    public String keep(long chatId, @NonNull File file) {
        File folder = folder(chatId);
        try {
            if (!file.isFile()) return null;
            byte[] now = read(file);
            if (now == null || !folder.isDirectory() && !folder.mkdirs() && !folder.isDirectory()) return null;
            File[] old = folder.listFiles();
            if (old != null && old.length >= MOST_FILES) {
                // The names begin with the time.
                Arrays.sort(old);
                for (int i = 0; i <= old.length - MOST_FILES; i++) delete(old[i]);
            }
            File copy = File.createTempFile(System.currentTimeMillis() + "-", "", folder);
            Files.write(copy, now);
            return copy.getName();
        } catch (IOException | RuntimeException e) {
            return null;
        }
    }

    public void forget(long chatId, @NonNull String name) {
        delete(new File(folder(chatId), name));
    }

    /**
     * Puts what is kept as {@code name} back at {@code file}, and keeps what stood there under that name.
     *
     * @param left {@link #mark} of the file as the change left it
     */
    @NonNull
    public Outcome swap(long chatId, @NonNull String name, @NonNull File file, @NonNull String left) {
        File copy = new File(folder(chatId), name);
        try {
            byte[] before = copy.isFile() ? read(copy) : null, now = file.isFile() ? read(file) : null;
            // What cannot be kept is not written over; what is gone is not made again behind the user's back.
            if (before == null || now == null) return Outcome.FAILED;
            Files.write(file, before);
            Files.write(copy, now);
            return mark(now).equals(left) ? Outcome.BACK : Outcome.BACK_OVER_NEWER;
        } catch (IOException | RuntimeException e) {
            return Outcome.FAILED;
        }
    }

    /** What tells whether {@code file} is as it was; "" for one that is not kept. */
    @NonNull
    public static String mark(@NonNull File file) {
        try {
            byte[] now = file.isFile() ? read(file) : null;
            return now == null ? "" : mark(now);
        } catch (IOException | RuntimeException e) {
            return "";
        }
    }

    private static String mark(byte[] text) {
        try {
            StringBuilder out = new StringBuilder();
            byte[] hash = MessageDigest.getInstance("SHA-256").digest(text);
            for (int i = 0; i < 12; i++) out.append(String.format(java.util.Locale.ROOT, "%02x", hash[i]));
            return out.toString();
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }

    /** Null when it is too large. */
    @Nullable
    private static byte[] read(File file) throws IOException {
        if (file.length() > MOST_BYTES) return null;
        ByteArrayOutputStream out = new ByteArrayOutputStream((int) Math.max(32, file.length()));
        try (InputStream in = new FileInputStream(file)) {
            byte[] buffer = new byte[16 * 1024];
            for (int n; (n = in.read(buffer)) > 0; ) {
                out.write(buffer, 0, n);
                if (out.size() > MOST_BYTES) return null;
            }
        }
        return out.toByteArray();
    }

    @NonNull
    public File folder(long chatId) {
        return new File(root, String.valueOf(chatId));
    }

    private static void delete(File file) {
        //noinspection ResultOfMethodCallIgnored
        file.delete();
    }
}
