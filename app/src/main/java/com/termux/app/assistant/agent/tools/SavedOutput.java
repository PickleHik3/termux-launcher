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
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Predicate;

/**
 * The whole of an output that is sent to the model cut, in a file it can read and search. Made only once something is
 * cut. A phone has little room: one file takes no more than {@link #MOST_CHARS}, a chat keeps its newest few, and those
 * of all chats together are kept to a size ({@link #trim}). When it cannot be written the output is simply cut, as
 * without it.
 */
public final class SavedOutput {
    @VisibleForTesting static final int FILES_MOST = 20;
    private static final long MOST_CHARS = 32L * 1024 * 1024;
    /** Those a command still writes after its call: their files stay, and are read while they grow. */
    private static final Set<SavedOutput> LEFT = ConcurrentHashMap.newKeySet();

    @Nullable private final File folder;
    private final String program;
    @Nullable private volatile File file;
    @Nullable private Writer out;
    private long written;
    private volatile boolean left, cleared;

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
            for (int i = 0; i <= old.length - FILES_MOST; i++) if (!isLeft(old[i])) delete(old[i]);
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
                shut();
                return;
            }
            written += piece.length();
            out.write(piece);
            if (left) out.flush();
        } catch (IOException e) {
            // No room: half a file that says it is whole would mislead.
            shut();
            if (file != null) delete(file);
            file = null;
        }
    }

    /** The command goes on after its call: from here on the file has at once what is added. */
    void leave() {
        left = true;
        LEFT.add(this);
        add("");
    }

    /** The outputs of its chat were removed: nobody reads it any more. */
    boolean isCleared() {
        return cleared;
    }

    private static boolean isLeft(File file) {
        for (SavedOutput each : LEFT) if (file.equals(each.file)) return true;
        return false;
    }

    void close() {
        LEFT.remove(this);
        shut();
    }

    private void shut() {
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

    /**
     * Removes the oldest outputs until those of all chats, a folder each under {@code all}, take no more than
     * {@code mostBytes}, and all from before {@code beforeMs}. A chat that is at work ({@code working}, by its folder's
     * name) and a command that still writes keep their own, which are counted.
     */
    public static void trim(@NonNull File all, long mostBytes, long beforeMs, @NonNull Predicate<String> working) {
        File[] chats = all.listFiles(File::isDirectory);
        if (chats == null) return;
        List<File> may = new ArrayList<>();
        long bytes = 0;
        for (File chat : chats) {
            File[] files = chat.listFiles();
            if (files == null) continue;
            boolean works = working.test(chat.getName());
            for (File each : files) {
                bytes += each.length();
                if (!works && !isLeft(each)) may.add(each);
            }
        }
        // When it was last written, not its name: what a program left running prints is new.
        Map<File, Long> written = new HashMap<>();
        for (File each : may) written.put(each, each.lastModified());
        may.sort(Comparator.comparing(written::get));
        for (File each : may) {
            if (bytes <= mostBytes && written.get(each) >= beforeMs) break;
            bytes -= each.length();
            delete(each);
            // Goes only when that was its last.
            if (each.getParentFile() != null) delete(each.getParentFile());
        }
    }

    /** Removes a chat's outputs; a command that still writes one is told ({@link #isCleared}). */
    public static void clear(@NonNull File folder) {
        for (SavedOutput each : LEFT) if (folder.equals(each.folder)) each.cleared = true;
        File[] files = folder.listFiles();
        if (files != null) for (File each : files) delete(each);
        delete(folder);
    }

    private static void delete(File file) {
        //noinspection ResultOfMethodCallIgnored
        file.delete();
    }
}
