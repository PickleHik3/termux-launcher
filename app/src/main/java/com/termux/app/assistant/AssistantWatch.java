package com.termux.app.assistant;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.termux.app.assistant.face.BotDirector.Bearing;
import com.termux.terminal.TerminalContent;
import com.termux.terminal.TerminalEmulator;

import java.util.regex.Pattern;

/**
 * What the small face does while the Assistant works in its terminal: where it looks and what it
 * shows. It takes up few places and stays with each: a line keeps its eyes while it scrolls up, and
 * only when that line is old do they go to the newest. Pure: it is told the time and the screen.
 */
final class AssistantWatch {

    interface Face {
        /** The eyes go to this column and row of the screen. */
        void lookAt(float col, float row);

        /** The eyes go to the user. */
        void lookUp();

        void show(@NonNull Bearing bearing);
    }

    /** A line keeps the eyes this long, and one that says what went wrong longer. */
    static final long HOLD_MS = 1300L, FAULT_HOLD_MS = 2400L;
    /** After something went wrong the next command is watched with a thought, this long. */
    static final long PONDER_MS = 2500L;
    private static final int FAULT_ROWS = 14;
    /** The eyes rest this far along a line, of at most this many columns. */
    private static final float ALONG = .4f;
    private static final int LINE_MOST = 42;
    private static final Pattern FAULT = Pattern.compile(
        "\\b(error|failed|failure|fatal|not found|no such|cannot|can't|denied|unable|panic|exception)\\b", Pattern.CASE_INSENSITIVE);

    private final Face face;
    @Nullable private String heldText;
    private int heldRow;
    private long heldSince, heldFor;
    private float sentCol = -1f, sentRow = -1f;
    @Nullable private AssistantJob.Step last;
    private boolean faulted;
    private long ponderUntil;

    AssistantWatch(@NonNull Face face) {
        this.face = face;
    }

    /** The job moved on: its newest step began, ended, or waits for the user. */
    void onStep(@NonNull AssistantJob.Step step, @Nullable TerminalEmulator screen, long now) {
        if (step == last) return;
        last = step;
        switch (step.state) {
            case ASKING:
                show(Bearing.WATCH);
                up();
                break;
            case RUNNING:
                show(faulted ? Bearing.PONDER : Bearing.WATCH);
                ponderUntil = faulted ? now + PONDER_MS : 0L;
                faulted = false;
                if (screen != null) hold(screen, newest(screen), now, HOLD_MS);
                break;
            case DONE:
                faulted = step.failed();
                if (faulted) show(Bearing.CONCERN);
                if (screen == null) break;
                int row = faulted ? fault(screen) : newest(screen);
                hold(screen, row, now, faulted ? FAULT_HOLD_MS : HOLD_MS);
                break;
            default:
                break;
        }
    }

    /** The answer is done: it looks up from the terminal at the user. */
    void onEnd() {
        show(faulted || last != null && last.state != AssistantJob.State.DONE ? Bearing.WATCH : Bearing.CONTENT);
        up();
        last = null;
        faulted = false;
    }

    /** The window went: when it comes back, what stands there is new to it. */
    void forget() {
        last = null;
        heldText = null;
        ponderUntil = 0L;
        sentCol = sentRow = -1f;
    }

    /** Looks at the screen again. */
    void look(@NonNull TerminalEmulator screen, long now) {
        if (ponderUntil != 0L && now >= ponderUntil) {
            ponderUntil = 0L;
            show(Bearing.WATCH);
        }
        if (heldText != null) {
            int row = find(screen);
            if (row >= 0) {
                heldRow = row;
                int newest = newest(screen);
                if (now - heldSince < heldFor || newest - row <= 1) {
                    send();
                    return;
                }
            } else if (now - heldSince < heldFor / 2) {
                // Gone from view already: the eyes wait where it left before they come back down.
                return;
            }
        }
        hold(screen, newest(screen), now, HOLD_MS);
    }

    private void show(@NonNull Bearing bearing) {
        face.show(bearing);
    }

    private void up() {
        heldText = null;
        sentCol = sentRow = -1f;
        face.lookUp();
    }

    private void hold(@NonNull TerminalEmulator screen, int row, long now, long ms) {
        heldText = line(screen, row);
        heldRow = row;
        heldSince = now;
        heldFor = ms;
        send();
    }

    private void send() {
        String text = heldText == null ? "" : heldText;
        float col = ALONG * Math.min(LINE_MOST, text.length());
        if (col == sentCol && heldRow == sentRow) return;
        sentCol = col;
        sentRow = heldRow;
        face.lookAt(col, heldRow);
    }

    /** The held line's row now: output only pushes it up. */
    private int find(@NonNull TerminalEmulator screen) {
        for (int row = Math.min(heldRow, screen.mRows - 1); row >= 0; row--) {
            if (line(screen, row).equals(heldText)) return row;
        }
        return -1;
    }

    /** The last row with words on it, down to the cursor's. */
    private static int newest(@NonNull TerminalEmulator screen) {
        for (int row = Math.min(screen.getCursorRow(), screen.mRows - 1); row > 0; row--) {
            if (!line(screen, row).isEmpty()) return row;
        }
        return 0;
    }

    /** The lowest row that says what went wrong, else the newest. */
    private static int fault(@NonNull TerminalEmulator screen) {
        int newest = newest(screen);
        for (int row = newest; row >= Math.max(0, newest - FAULT_ROWS); row--) {
            if (FAULT.matcher(line(screen, row)).find()) return row;
        }
        return newest;
    }

    @NonNull
    private static String line(@NonNull TerminalEmulator screen, int row) {
        TerminalContent content = screen.getContent();
        return content.text(0, row, content.columns(), row, false, false).trim();
    }
}
