package com.termux.app.diagnostics;

import android.app.ActivityManager;
import android.app.ApplicationExitInfo;
import android.content.Context;
import android.os.Build;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.TimeZone;

/**
 * The "Recent exits" section of the exported report: the last few times Android ended this
 * package's processes, and for a "not responding" exit the main and render threads' stacks, so a
 * freeze can be placed in code without a debugger. Read from the system's exit records (API 30+).
 *
 * <p>Privacy: a trace holds only stack frames (class and method names, lock owners; a native frame
 * names its library's path). Only the header lines and the {@code "main"} and {@code "RenderThread"}
 * blocks are kept; no other thread and no intent is copied. Nothing is sent anywhere: the text
 * joins the report the user chooses to export.
 *
 * <p>Reading a trace can take a few hundred KB, so call {@link #section} where the export already
 * does its slow work (a worker thread), never on the main thread.
 *
 * <p>Parsing and formatting are pure static functions; {@link #section} is the thin Android read.
 */
public final class ExitRecords {
    /** Exit lines printed, newest first. */
    public static final int MAX_RECORDS = 5;
    /**
     * Records asked of Android. The package's other processes share one history, so a few kills of a
     * helper process after a freeze would push the freeze out of a window of {@link #MAX_RECORDS}:
     * the lines come from the newest of these, the traces from all of them.
     */
    static final int RECORD_WINDOW = 30;
    /** ANR traces kept, newest first. */
    static final int MAX_ANR_TRACES = 2;
    /** Cap on the text kept for one thread block of a trace. */
    static final int MAX_BLOCK_CHARS = 16 * 1024;
    /** Cap on the bytes read from one trace stream, so a huge dump cannot fill memory. */
    static final int MAX_TRACE_READ_CHARS = 1024 * 1024;

    private static final int REASON_ANR = 6;
    private static final int REASON_CRASH_NATIVE = 5;

    private ExitRecords() {
    }

    /** The whole section as report text, ending in a newline. Never throws. */
    @NonNull
    public static String section(@Nullable Context context) {
        StringBuilder out = new StringBuilder("## Recent exits\n\n");
        try {
            if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R) {
                return out.append("This Android version keeps no exit records.\n").toString();
            }
            appendRecords(out, context);
        } catch (Throwable error) {
            out.append("could not read\n");
        }
        return out.toString();
    }

    private static void appendRecords(StringBuilder out, @Nullable Context context) {
        if (context == null) {
            out.append("could not read\n");
            return;
        }
        ActivityManager manager = (ActivityManager) context.getSystemService(Context.ACTIVITY_SERVICE);
        List<ApplicationExitInfo> records = manager == null ? null
            : manager.getHistoricalProcessExitReasons(context.getPackageName(), 0, RECORD_WINDOW);
        if (records == null || records.isEmpty()) {
            out.append("No exits recorded.\n");
            return;
        }
        String mainProcess = context.getPackageName();
        TimeZone zone = TimeZone.getDefault();
        List<String> details = new ArrayList<>();
        int anrTraces = 0;
        int lines = 0;
        out.append("```text\n");
        for (ApplicationExitInfo info : records) {
            if (info == null) continue;
            try {
                int reason = info.getReason();
                boolean listed = lines < MAX_RECORDS;
                boolean traced = reason == REASON_ANR && anrTraces < MAX_ANR_TRACES;
                // An older freeze past the listed lines still gets its line, so its trace has one.
                if (listed || traced) {
                    lines++;
                    out.append(formatLine(info.getTimestamp(), reason, info.getImportance(),
                        info.getPss(), info.getRss(), info.getDescription(), info.getProcessName(),
                        mainProcess, zone)).append('\n');
                }
                if (traced) {
                    anrTraces++;
                    details.add(anrDetail(info, zone));
                } else if (listed && reason == REASON_CRASH_NATIVE) {
                    details.add(nativeCrashDetail(info, zone));
                }
            } catch (Throwable error) {
                out.append("could not read\n");
            }
        }
        out.append("```\n");
        for (String detail : details) out.append('\n').append(detail);
    }

    @NonNull
    private static String anrDetail(@NonNull ApplicationExitInfo info, @NonNull TimeZone zone) {
        String title = "### Not responding at " + isoTime(info.getTimestamp(), zone) + "\n\n```text\n";
        String text;
        try (InputStream stream = info.getTraceInputStream()) {
            text = readCapped(stream);
        } catch (Throwable error) {
            return title + "could not read\n```\n";
        }
        return title + traceSummary(text) + "```\n";
    }

    @NonNull
    private static String nativeCrashDetail(@NonNull ApplicationExitInfo info, @NonNull TimeZone zone) {
        String title = "### Native crash at " + isoTime(info.getTimestamp(), zone) + "\n\n```text\n";
        long bytes;
        try (InputStream stream = info.getTraceInputStream()) {
            bytes = countBytes(stream);
        } catch (Throwable error) {
            return title + "could not read\n```\n";
        }
        return title + nativeCrashLine(bytes) + "\n```\n";
    }

    /** The line for a native crash record, whose trace is a protobuf tombstone and is not parsed. */
    @NonNull
    static String nativeCrashLine(long bytes) {
        return bytes <= 0 ? "no native crash record kept"
            : "native crash record present, " + bytes + " bytes";
    }

    private static long countBytes(@Nullable InputStream stream) throws IOException {
        if (stream == null) return 0;
        byte[] buffer = new byte[8192];
        long total = 0;
        int n;
        while ((n = stream.read(buffer)) > 0) total += n;
        return total;
    }

    /** Up to {@link #MAX_TRACE_READ_CHARS} chars of the stream as UTF-8; empty for null. */
    @NonNull
    static String readCapped(@Nullable InputStream stream) throws IOException {
        if (stream == null) return "";
        StringBuilder text = new StringBuilder();
        char[] buffer = new char[8192];
        BufferedReader reader = new BufferedReader(new InputStreamReader(stream, StandardCharsets.UTF_8));
        int n;
        while (text.length() < MAX_TRACE_READ_CHARS && (n = reader.read(buffer)) > 0) text.append(buffer, 0, n);
        return text.toString();
    }

    // ---- pure formatting and parsing ----

    /** One record on one line: time, reason, importance, memory, description, other process name. */
    @NonNull
    static String formatLine(long timestampMs, int reason, int importance, long pssKb, long rssKb,
                             @Nullable String description, @Nullable String processName,
                             @Nullable String mainProcess, @NonNull TimeZone zone) {
        StringBuilder line = new StringBuilder(isoTime(timestampMs, zone)).append("  ")
            .append(reasonName(reason)).append("  importance ").append(importanceName(importance))
            .append("  pss ").append(megabytes(pssKb)).append("  rss ").append(megabytes(rssKb));
        if (description != null && !description.trim().isEmpty()) {
            line.append("  ").append(description.trim().replace('\n', ' ').replace('\r', ' '));
        }
        if (processName != null && !processName.isEmpty() && !processName.equals(mainProcess)) {
            line.append("  process ").append(processName);
        }
        return line.toString();
    }

    @NonNull
    static String isoTime(long timestampMs, @NonNull TimeZone zone) {
        SimpleDateFormat format = new SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ssZ", Locale.US);
        format.setTimeZone(zone);
        return format.format(new java.util.Date(timestampMs));
    }

    @NonNull
    static String megabytes(long kb) {
        return kb <= 0 ? "n/a" : (kb / 1024) + " MB";
    }

    /** Every {@code ApplicationExitInfo.REASON_*} by name; an unknown one by its number. */
    @NonNull
    static String reasonName(int reason) {
        switch (reason) {
            case 0: return "UNKNOWN";
            case 1: return "EXIT_SELF";
            case 2: return "SIGNALED";
            case 3: return "LOW_MEMORY";
            case 4: return "CRASH";
            case 5: return "CRASH_NATIVE";
            case 6: return "ANR";
            case 7: return "INITIALIZATION_FAILURE";
            case 8: return "PERMISSION_CHANGE";
            case 9: return "EXCESSIVE_RESOURCE_USAGE";
            case 10: return "USER_REQUESTED";
            case 11: return "USER_STOPPED";
            case 12: return "DEPENDENCY_DIED";
            case 13: return "OTHER";
            case 14: return "FREEZER";
            case 15: return "PACKAGE_STATE_CHANGE";
            case 16: return "PACKAGE_UPDATED";
            default: return String.valueOf(reason);
        }
    }

    /** {@code RunningAppProcessInfo.IMPORTANCE_*} by name; an unknown one by its number. */
    @NonNull
    static String importanceName(int importance) {
        switch (importance) {
            case 100: return "FOREGROUND";
            case 125: return "FOREGROUND_SERVICE";
            case 200: return "VISIBLE";
            case 230: return "PERCEPTIBLE";
            case 300: return "SERVICE";
            case 325: return "TOP_SLEEPING";
            case 350: return "CANT_SAVE_STATE";
            case 400: return "CACHED";
            case 1000: return "GONE";
            default: return String.valueOf(importance);
        }
    }

    /**
     * A trace's header lines (the {@code ----- pid} line, {@code Cmd line}, {@code Subject}) from
     * the process's part, then the {@code "main"} thread's block, then the {@code "RenderThread"}
     * block: a main thread stuck in {@code drawFrame} or {@code setStopped} is waiting on the render
     * thread, and only that thread's stack says on what. Each block is capped at
     * {@link #MAX_BLOCK_CHARS} with a note when cut. Other threads and other processes' parts are
     * left out. Ends in a newline.
     */
    @NonNull
    static String traceSummary(@Nullable String trace) {
        if (trace == null || trace.trim().isEmpty()) return "trace is empty\n";
        String[] lines = trace.split("\r?\n", -1);
        StringBuilder out = new StringBuilder();
        int mainAt = -1, renderAt = -1;
        boolean sawPid = false, sawCmd = false, sawSubject = false;
        for (int i = 0; i < lines.length; i++) {
            String line = lines[i];
            // One process's part ends here: a later thread would be another process's. A trace
            // with no leading pid line still ends its part at the next process once main is seen.
            boolean inPart = sawPid || mainAt >= 0;
            if (inPart && (line.startsWith("----- end ") || line.startsWith("----- pid "))) break;
            if (line.startsWith("\"main\"")) { if (mainAt < 0) mainAt = i; }
            else if (line.startsWith("\"RenderThread\"")) { if (renderAt < 0) renderAt = i; }
            else if (!sawPid && line.startsWith("----- pid ")) { sawPid = true; out.append(line).append('\n'); }
            else if (mainAt < 0 && !sawCmd && line.startsWith("Cmd line")) { sawCmd = true; out.append(line).append('\n'); }
            else if (mainAt < 0 && !sawSubject && line.startsWith("Subject")) { sawSubject = true; out.append(line).append('\n'); }
        }
        if (mainAt < 0) return out.append("no main thread block in the trace\n").toString();
        appendBlock(out, lines, mainAt, "main thread");
        if (renderAt >= 0) appendBlock(out, lines, renderAt, "RenderThread");
        return out.toString();
    }

    /** The thread block starting at {@code from}, to the next blank line, capped at {@link #MAX_BLOCK_CHARS}. */
    private static void appendBlock(@NonNull StringBuilder out, @NonNull String[] lines, int from, @NonNull String name) {
        StringBuilder block = new StringBuilder();
        boolean cut = false;
        for (int i = from; i < lines.length && !lines[i].trim().isEmpty(); i++) {
            if (block.length() + lines[i].length() + 1 > MAX_BLOCK_CHARS) {
                int room = MAX_BLOCK_CHARS - block.length();
                if (room > 0) block.append(lines[i], 0, Math.min(room, lines[i].length()));
                cut = true;
                break;
            }
            block.append(lines[i]).append('\n');
        }
        out.append(block);
        if (block.length() == 0 || block.charAt(block.length() - 1) != '\n') out.append('\n');
        if (cut) out.append("[").append(name).append(" block cut at 16 KB]\n");
    }
}
