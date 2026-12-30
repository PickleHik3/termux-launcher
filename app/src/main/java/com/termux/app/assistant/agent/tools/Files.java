package com.termux.app.assistant.agent.tools;

import androidx.annotation.NonNull;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;

/** Whole-file reads and writes for the file tools. */
final class Files {
    /** The largest file {@code edit} takes whole. */
    static final long MOST_EDIT_BYTES = 4L * 1024 * 1024;

    private Files() {
    }

    @NonNull
    static String text(@NonNull File file, long mostBytes) throws IOException {
        if (file.length() > mostBytes) throw new IOException("The file is too large for this (" + file.length() + " bytes).");
        ByteArrayOutputStream out = new ByteArrayOutputStream((int) Math.max(32, file.length()));
        try (InputStream in = new FileInputStream(file)) {
            byte[] buffer = new byte[16 * 1024];
            for (int n; (n = in.read(buffer)) > 0; ) out.write(buffer, 0, n);
        }
        return new String(out.toByteArray(), StandardCharsets.UTF_8);
    }

    /** Writes beside the file and moves it over, so a stopped write leaves the old file whole. */
    static void write(@NonNull File file, @NonNull String text) throws IOException {
        write(file, text.getBytes(StandardCharsets.UTF_8));
    }

    static void write(@NonNull File file, @NonNull byte[] bytes) throws IOException {
        File parent = file.getParentFile();
        if (parent != null && !parent.isDirectory() && !parent.mkdirs() && !parent.isDirectory()) {
            throw new IOException("Cannot make the folder " + parent);
        }
        File temp = new File(parent, "." + file.getName() + ".tmp" + System.nanoTime());
        boolean executable = file.canExecute();
        try {
            try (FileOutputStream out = new FileOutputStream(temp)) {
                out.write(bytes);
                out.getFD().sync();
            }
            if (executable) temp.setExecutable(true);
            if (!temp.renameTo(file)) throw new IOException("Cannot write " + file.getName());
        } finally {
            if (temp.exists()) temp.delete();
        }
    }

    /** True when the start of {@code file} holds a NUL: not text. */
    static boolean binary(@NonNull File file) throws IOException {
        try (InputStream in = new FileInputStream(file)) {
            byte[] buffer = new byte[8192];
            int n = in.read(buffer);
            for (int i = 0; i < n; i++) if (buffer[i] == 0) return true;
        }
        return false;
    }
}
