package com.termux.ai;

import android.os.Bundle;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;

/**
 * Text on its way between the app and the runtime process, in either direction: inside the message
 * while it is short, else in a file under {@code cacheDir/tai-ipc} the message names. Whoever reads
 * the file deletes it.
 */
final class TaiIpcText {
    /**
     * The longest text a message carries itself. The messages are one-way, and Android lets those hold
     * about 520,000 bytes at a time between them, at two bytes a character: past that it drops the
     * message. A quarter of it leaves room for what else is on the way, a stream's tokens above all.
     */
    static final int INLINE_CHARS = 64 * 1024;

    private TaiIpcText() {
    }

    /** Puts {@code text} into {@code data} under {@code key}, or its file's path under {@code fileKey}. */
    static void put(@NonNull Bundle data, @NonNull String key, @NonNull String fileKey, @NonNull String text,
                    @NonNull File cacheDir, @NonNull String fileName) throws IOException {
        if (text.length() <= INLINE_CHARS) {
            data.putString(key, text);
            return;
        }
        File dir = new File(cacheDir, TaiManager.STT_IPC_DIR);
        if (!dir.isDirectory() && !dir.mkdirs() && !dir.isDirectory()) {
            throw new IOException("Could not create On-device AI IPC cache directory.");
        }
        File file = new File(dir, fileName);
        try (FileOutputStream output = new FileOutputStream(file)) {
            output.write(text.getBytes(StandardCharsets.UTF_8));
        } catch (IOException e) {
            delete(file.getPath());
            throw e;
        }
        data.putString(fileKey, file.getAbsolutePath());
    }

    /** What {@link #put} wrote to {@code path}; empty when there is no path. */
    @NonNull
    static String read(@Nullable String path) throws IOException {
        if (path == null || path.trim().isEmpty()) return "";
        try (InputStream stream = new FileInputStream(path);
             ByteArrayOutputStream output = new ByteArrayOutputStream()) {
            byte[] buffer = new byte[8192];
            int read;
            while ((read = stream.read(buffer)) != -1) output.write(buffer, 0, read);
            return output.toString(StandardCharsets.UTF_8.name());
        }
    }

    /** {@link #read}, and the file is gone when it returns. */
    @NonNull
    static String take(@NonNull String path) throws IOException {
        try {
            return read(path);
        } finally {
            delete(path);
        }
    }

    static void delete(@Nullable String path) {
        if (path == null || path.trim().isEmpty()) return;
        try {
            //noinspection ResultOfMethodCallIgnored
            new File(path).delete();
        } catch (Exception ignored) {
        }
    }
}
