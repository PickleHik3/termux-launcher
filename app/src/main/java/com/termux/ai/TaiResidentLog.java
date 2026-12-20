package com.termux.ai;

import android.content.Context;

import androidx.annotation.NonNull;

import com.termux.app.memory.LowMemoryKills;

import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * When an AI model was resident in {@code :tai_runtime}, written by that process as its first model
 * arrives ({@code S <ms>}) and its last one leaves ({@code E <ms>}), and read by the launcher's
 * process at start, so a low-memory kill while a model was resident is put down to the model
 * ({@link LowMemoryKills}). The last {@link #KEPT_LINES} lines are kept.
 */
public final class TaiResidentLog {

    private TaiResidentLog() {}

    static final String FILE_NAME = "tai-resident.log";
    static final int KEPT_LINES = 32;

    /** {@code :tai_runtime}, any thread: a model is now resident, or none is. Failures are ignored. */
    public static synchronized void record(@NonNull Context context, boolean resident, long nowMs) {
        File file = new File(context.getNoBackupFilesDir(), FILE_NAME);
        try {
            List<String> lines = file.isFile()
                ? new ArrayList<>(Files.readAllLines(file.toPath(), StandardCharsets.UTF_8))
                : new ArrayList<>();
            lines.add((resident ? "S " : "E ") + nowMs);
            while (lines.size() > KEPT_LINES) lines.remove(0);
            File tmp = new File(file.getPath() + ".tmp");
            Files.write(tmp.toPath(), lines, StandardCharsets.UTF_8);
            if (!tmp.renameTo(file)) tmp.delete();
        } catch (IOException | RuntimeException ignored) {
            // A lost line only means a kill is counted that might not have been.
        }
    }

    /** The launcher's process: the resident spans on record, oldest first. */
    @NonNull
    public static List<LowMemoryKills.Resident> read(@NonNull Context context) {
        File file = new File(context.getNoBackupFilesDir(), FILE_NAME);
        if (!file.isFile()) return Collections.emptyList();
        try {
            return parse(Files.readAllLines(file.toPath(), StandardCharsets.UTF_8));
        } catch (IOException | RuntimeException e) {
            return Collections.emptyList();
        }
    }

    /** The spans {@code lines} record: each S opens one, the next E closes it. Pure. */
    @NonNull
    static List<LowMemoryKills.Resident> parse(@NonNull List<String> lines) {
        List<LowMemoryKills.Resident> spans = new ArrayList<>();
        long open = -1L;
        for (String line : lines) {
            String[] parts = line.trim().split(" ");
            if (parts.length != 2) continue;
            long ms;
            try {
                ms = Long.parseLong(parts[1]);
            } catch (NumberFormatException e) {
                continue;
            }
            if ("S".equals(parts[0])) {
                // A start after a start: the runtime died holding a model; that span closes unknown.
                if (open >= 0L) spans.add(new LowMemoryKills.Resident(open, -1L));
                open = ms;
            } else if ("E".equals(parts[0]) && open >= 0L) {
                spans.add(new LowMemoryKills.Resident(open, ms));
                open = -1L;
            }
        }
        if (open >= 0L) spans.add(new LowMemoryKills.Resident(open, -1L));
        return spans;
    }
}
