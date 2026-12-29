package com.termux.app.assistant.agent.tools;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.annotation.VisibleForTesting;

import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.OutputStreamWriter;
import java.io.Writer;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;

/**
 * The whole of an output that is sent to the model cut, in a file it can read and search. Made only once something is
 * cut. A phone has little room: one file takes no more than {@link #MOST_CHARS}, and a chat keeps its newest few. When
 * it cannot be written the output is simply cut, as without it.
 */
public final class SavedOutput {
    @VisibleForTesting static final int FILES_MOST = 20;
    private static final long MOST_CHARS = 32L * 1024 * 1024;

    @Nullable private final File folder;
    private final String program;
    @Nullable private File file;
    @Nullable private Writer out;
    private long written;

    SavedOutput(@Nullable File folder, @NonNull String program) {
        this.folder = folder;
        this.program = program;
    }

    void begin(@NonNull String soFar) {
        if (folder == null || !folder.isDirectory() && !folder.mkdirs() && !folder.isDirectory()) return;
        File[] old = folder.listFiles();
        if (old != null && old.length >= FILES_MOST) {
            // The names begin with the time.
            Arrays.sort(old);
            for (int i = 0; i <= old.length - FILES_MOST; i++) delete(old[i]);
        }
        try {
            file = File.createTempFile(System.currentTimeMillis() + "-" + program + "-", ".txt", folder);
            out = new OutputStreamWriter(new FileOutputStream(file), StandardCharsets.UTF_8);
        } catch (IOException e) {
            file = null;
        }
        add(soFar);
    }

    void add(@NonNull String piece) {
        if (out == null) return;
        try {
            if (written + piece.length() > MOST_CHARS) {
                out.write("\n[the rest was too long to save]\n");
                close();
                return;
            }
            written += piece.length();
            out.write(piece);
        } catch (IOException e) {
            // No room: half a file that says it is whole would mislead.
            close();
            if (file != null) delete(file);
            file = null;
        }
    }

    void close() {
        Writer open = out;
        out = null;
        if (open == null) return;
        try {
            open.close();
        } catch (IOException e) {
            if (file != null) delete(file);
            file = null;
        }
    }

    @Nullable
    String path() {
        return file == null ? null : file.getPath();
    }

    /** Removes a chat's outputs. */
    public static void clear(@NonNull File folder) {
        File[] files = folder.listFiles();
        if (files != null) for (File each : files) delete(each);
        delete(folder);
    }

    private static void delete(File file) {
        //noinspection ResultOfMethodCallIgnored
        file.delete();
    }
}
