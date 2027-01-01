package com.termux.app.controlbar;

import android.content.Context;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.annotation.StringRes;

import com.termux.R;

import java.util.Objects;

/** What the Dock's Assistant widget shows ({@link DockAssistantDrawer}). A value: it is told whole, on a change alone. */
public final class DockAssistant {

    public enum State {
        REST(R.string.dock_item_assistant),
        WORKS(R.string.dock_assistant_works),
        /** A command, a file or a setting waits for the user's yes. */
        ASKS(R.string.dock_assistant_needs, R.string.dock_assistant_asks),
        DONE(R.string.dock_assistant_done),
        /** The answer broke off, which the user has not seen yet. */
        FAILED(R.string.dock_assistant_failed);

        /** Beside the sign, where there is little room; and read out. */
        @StringRes final int words, spoken;

        State(@StringRes int words) {
            this(words, words);
        }

        State(@StringRes int words, @StringRes int spoken) {
            this.words = words;
            this.spoken = spoken;
        }
    }

    /** What a tap on the widget is for. */
    public enum Tap {
        /** No button: the chat with what it answered or asks, else the field. */
        ELSEWHERE,
        /** The step it is at, where the widget says that: the chat with it. */
        JOB,
        /** Its field, for something new. */
        FIELD,
        TALK, STOP, CHATS, FOLDER, MODEL, REFUSE, RUN, ALWAYS
    }

    /** A step that waits for the user's word, for a widget with room to ask it. */
    public static final class Ask {
        /** Which answer's step it is: the user's word goes back with it. */
        public final long message;
        public final int step;
        /** What it asks to do, and whether that is a command. */
        @NonNull public final String what;
        public final boolean typed;
        /** What a delete takes, "12 files, 3 MB"; "" for nothing said. */
        @NonNull public final String takes;
        /** It cannot be taken back. */
        public final boolean loses;
        /** What the buttons say; {@code always} is "" where it is asked each time. */
        @NonNull public final String no, yes, always;
        /** It is more than those buttons answer: something to choose, or something to read beside the command. */
        public final boolean whole;
        /** It opens over the Dock's rows where the widget does not ask it itself; beside a side Dock it opens at a tap. */
        public final boolean above;

        public Ask(long message, int step, @NonNull String what, boolean typed, @NonNull String takes, boolean loses,
                   @NonNull String no, @NonNull String yes, @NonNull String always, boolean whole, boolean above) {
            this.message = message;
            this.step = step;
            this.what = what;
            this.typed = typed;
            this.takes = takes;
            this.loses = loses;
            this.no = no;
            this.yes = yes;
            this.always = always;
            this.whole = whole;
            this.above = above;
        }

        @Override
        public boolean equals(@Nullable Object other) {
            if (!(other instanceof Ask)) return false;
            Ask o = (Ask) other;
            return message == o.message && step == o.step && typed == o.typed && loses == o.loses && whole == o.whole && above == o.above
                && what.equals(o.what) && takes.equals(o.takes) && no.equals(o.no) && yes.equals(o.yes) && always.equals(o.always);
        }

        @Override
        public int hashCode() {
            return Objects.hash(message, step, what);
        }
    }

    public static final DockAssistant REST = new DockAssistant(State.REST, false);

    @NonNull public final State state;
    /** A question the user put off still waits: a mark says so while the sign rests. */
    public final boolean waits;
    /** The step it is at, how its answer begins, or why that broke off; "" for nothing to say but the state. {@link #typed}: a command. */
    @NonNull public final String step;
    public final boolean typed;
    /** What that step runs, where the step has a name of its own. */
    @NonNull public final String runs;
    /** How far it is, "4 of 5". */
    @NonNull public final String count;
    /** What the user asked, and what it said last while it works. */
    @NonNull public final String asked, said;
    /** When it began, by the clock; 0 for not known. */
    public final long sinceMs;
    /** Where the next question works, and what answers it. */
    @NonNull public final String folder, model;
    @Nullable public final Ask ask;

    public DockAssistant(@NonNull State state, boolean waits) {
        this(state, waits, "", false, "", "", "", "", 0L, "", "", null);
    }

    private DockAssistant(@NonNull State state, boolean waits, @NonNull String step, boolean typed, @NonNull String runs, @NonNull String count,
                          @NonNull String asked, @NonNull String said, long sinceMs, @NonNull String folder, @NonNull String model, @Nullable Ask ask) {
        this.state = state;
        this.waits = waits;
        this.step = step;
        this.typed = typed;
        this.runs = runs;
        this.count = count;
        this.asked = asked;
        this.said = said;
        this.sinceMs = sinceMs;
        this.folder = folder;
        this.model = model;
        this.ask = ask;
    }

    /** With the step it is at, or for one that ended the first words of its answer. */
    @NonNull
    public DockAssistant at(@NonNull String step, boolean typed, @NonNull String runs, @NonNull String count) {
        return new DockAssistant(state, waits, step, typed, runs, count, asked, said, sinceMs, folder, model, ask);
    }

    /** With what the chat is about. */
    @NonNull
    public DockAssistant of(@NonNull String asked, @NonNull String said, long sinceMs) {
        return new DockAssistant(state, waits, step, typed, runs, count, asked, said, sinceMs, folder, model, ask);
    }

    /** With where the next question goes. */
    @NonNull
    public DockAssistant next(@NonNull String folder, @NonNull String model) {
        return new DockAssistant(state, waits, step, typed, runs, count, asked, said, sinceMs, folder, model, ask);
    }

    @NonNull
    public DockAssistant asking(@Nullable Ask ask) {
        return new DockAssistant(state, waits, step, typed, runs, count, asked, said, sinceMs, folder, model, ask);
    }

    /** What its sign is. */
    @NonNull
    State sign() {
        return ask != null ? State.ASKS : state;
    }

    /** Its sign has a dot for a question put off; a question that stands says it itself. */
    boolean marksWaiting() {
        return waits && sign() != State.ASKS;
    }

    @NonNull
    private State saidState() {
        return waits && state == State.REST ? State.ASKS : state;
    }

    /** The one word there is room for beside the sign: at rest the Assistant's name, unless something waits; at work how far it is. */
    @NonNull
    String words(@NonNull Context context) {
        return state == State.WORKS && !count.isEmpty() ? count : context.getString(saidState().words);
    }

    /** The one word under a large sign. */
    @NonNull
    String word(@NonNull Context context) {
        return saidState() == State.REST ? context.getString(R.string.dock_assistant_ask) : words(context);
    }

    /** What it says on a line of its own, where the step or the answer has room. */
    @NonNull
    String line(@NonNull Context context) {
        switch (state) {
            case REST: return context.getString(R.string.assistant_composer_hint);
            case ASKS: return context.getString(R.string.dock_assistant_needs);
            case FAILED: return step.isEmpty() ? context.getString(R.string.dock_assistant_broke_off) : step;
            default: return step.isEmpty() ? context.getString(state.words) : step;
        }
    }

    /** What a screen reader says for its sign on a way to its page, {@code name}: that, and the state while it has one. */
    @NonNull
    String spokenOn(@NonNull Context context, @NonNull String name) {
        return saidState() == State.REST ? name : context.getString(R.string.control_bar_reading, name, context.getString(saidState().spoken));
    }

    /** What a screen reader says for it: its name, and its state while it has one, with what it does or answered. */
    @NonNull
    String spoken(@NonNull Context context) {
        String name = context.getString(R.string.dock_item_assistant);
        if (state == State.REST && !waits) return name;
        String stands = context.getString(saidState().spoken), said = context.getString(R.string.control_bar_reading, name, stands);
        if (saidState() == State.ASKS) return said;
        return said + (step.isEmpty() || step.equals(stands) ? "" : ". " + step) + (count.isEmpty() ? "" : ". " + count);
    }

    @Override
    public boolean equals(@Nullable Object other) {
        if (!(other instanceof DockAssistant)) return false;
        DockAssistant o = (DockAssistant) other;
        return state == o.state && waits == o.waits && typed == o.typed && sinceMs == o.sinceMs && step.equals(o.step) && runs.equals(o.runs)
            && count.equals(o.count) && asked.equals(o.asked) && said.equals(o.said) && folder.equals(o.folder) && model.equals(o.model)
            && Objects.equals(ask, o.ask);
    }

    @Override
    public int hashCode() {
        return Objects.hash(state, waits, step, count, asked, said, ask);
    }
}
