package com.termux.app.assistant;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

/**
 * Tells from looks at a shell how the command typed at it stands. The shell's own prompt marks
 * decide where it has them; one that has none is judged by sitting at its prompt.
 */
final class AssistantCommandEnd {

    enum Verdict {
        /** Look again. */
        GOING,
        ENDED,
        /** It runs on: it asks something, says nothing, or is a server. */
        RUNNING,
        /** The shell waits for the rest of the line (an open quote, a heredoc without its end): nothing ran. */
        UNFINISHED
    }

    /** What a shell says about itself at one moment. */
    static final class Look {
        boolean alive = true;
        /** It marks its prompts and commands; one of them runs. */
        boolean marks, running;
        int ended, prompts;
        /** Whether what is in front is the shell that stood at the prompt; null when that cannot be read. */
        @Nullable Boolean idle;
        /** The cursor stands after words. */
        boolean midLine;
        /** The cursor's column, a space, and the last line: the same again at an untouched prompt. */
        @NonNull String line = "";
        /** Where on the screen that is, so that anything printed changes it. */
        @NonNull String place = "";

        boolean busy() {
            return running || Boolean.FALSE.equals(idle);
        }

        /** The last line alone. */
        @NonNull
        String words() {
            return line.substring(line.indexOf(' ') + 1).trim();
        }

        /**
         * The shell would not run {@code command}: it gave a new prompt with no command ended, and the line
         * stands there again (fish, for what is not its syntax).
         */
        boolean refused(@NonNull Look before, @NonNull String command) {
            if (!marks || running || prompts <= before.prompts || ended != before.ended) return false;
            String last = command.trim(), stands = words();
            last = last.substring(last.lastIndexOf('\n') + 1).trim();
            // In a narrow pane only its end is on the last line.
            return !stands.isEmpty() && (stands.contains(last) || last.endsWith(stands));
        }

        /** Its command has ended and the next prompt stands, going by the marks. */
        boolean endedSince(@NonNull Look before) {
            return ended > before.ended && prompts > before.prompts;
        }
    }

    /** A prompt just drawn that stands this long is not followed at once by a line typed ahead. */
    static final long STILL_MS = 80L;
    /** How long a shell without marks sits at its prompt before the command counts as ended. */
    static final long QUIET_MS = 600L;
    /** How long one with marks sits there, saying nothing, before the line counts as unfinished. */
    static final long UNSAID_MS = 2_500L;
    /** A screen that stands still this long with the cursor after some words is a program's question. */
    static final long ASKS_MS = 4_000L;
    /** A command that prints nothing for this long is reported as running. */
    static final long SILENT_MS = 15_000L;

    @NonNull private final Look before;
    @NonNull private String place;
    private long placeSince;
    private long quietSince = -1L;
    private final boolean patient;

    /** {@code before}: the shell at its prompt, just before the command was typed. */
    AssistantCommandEnd(@NonNull Look before, long now) {
        this(before, now, false);
    }

    /** {@code patient}: one that says nothing goes on, however long, and only a question is taken for one. */
    AssistantCommandEnd(@NonNull Look before, long now, boolean patient) {
        this.patient = patient;
        this.before = before;
        place = before.place;
        placeSince = now;
    }

    @NonNull
    Verdict at(@NonNull Look is, long now) {
        if (!is.place.equals(place)) {
            place = is.place;
            placeSince = now;
        }
        // A new prompt, also the first of another shell the command opened. The next line typed ahead may start at it.
        boolean next = is.marks && is.prompts > before.prompts;
        if (next) return !is.busy() && now - placeSince >= STILL_MS ? Verdict.ENDED : runs(is, now);
        // At the very prompt it was typed at, with no mark to say so: another shell took this one's place.
        boolean back = Boolean.TRUE.equals(is.idle) && is.line.equals(before.line) && !is.place.equals(before.place);
        boolean quiet = back || Boolean.TRUE.equals(is.idle) && !is.running;
        if (!quiet) quietSince = -1L;
        else if (quietSince < 0L) quietSince = now;
        else if (now - quietSince >= (is.marks ? UNSAID_MS : QUIET_MS)) {
            if (back || !is.marks && !asksForMore(is)) return Verdict.ENDED;
            // A shell far away (ssh) may mark its prompts alone: what still prints there is no open line.
            if (!is.marks || is.midLine && now - placeSince >= UNSAID_MS) return Verdict.UNFINISHED;
        }
        return runs(is, now);
    }

    @NonNull
    private Verdict runs(@NonNull Look is, long now) {
        if (patient) return asks(is) && now - placeSince >= ASKS_MS ? Verdict.RUNNING : Verdict.GOING;
        return now - placeSince >= (is.midLine ? ASKS_MS : SILENT_MS) ? Verdict.RUNNING : Verdict.GOING;
    }

    /** The cursor stands after words that end as a question does: "Password:", "Continue? [Y/n]", a program's own prompt. */
    static boolean asks(@NonNull Look is) {
        String words = is.words();
        return is.midLine && !words.isEmpty() && "?:>])}#$%".indexOf(words.charAt(words.length() - 1)) >= 0;
    }

    /** The second prompt of a plain shell, where its first is another. */
    private boolean asksForMore(@NonNull Look is) {
        return ">".equals(is.words()) && !">".equals(before.words());
    }
}
