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
        ASKS(R.string.assistant_chat_waits, R.string.dock_assistant_asks),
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

    public static final DockAssistant REST = new DockAssistant(State.REST, false);

    @NonNull public final State state;
    /** A question the user put off still waits: a mark says so while the sign rests. */
    public final boolean waits;

    public DockAssistant(@NonNull State state, boolean waits) {
        this.state = state;
        this.waits = waits;
    }

    @NonNull
    private State said() {
        return waits && state == State.REST ? State.ASKS : state;
    }

    /** What it says beside the sign: at rest the Assistant's name, unless something waits. */
    @NonNull
    String words(@NonNull Context context) {
        return context.getString(said().words);
    }

    /** What a screen reader says for it: its name, and its state while it has one. */
    @NonNull
    String spoken(@NonNull Context context) {
        String name = context.getString(R.string.dock_item_assistant);
        return state == State.REST && !waits ? name : context.getString(R.string.control_bar_reading, name,
            context.getString(said().spoken));
    }

    @Override
    public boolean equals(@Nullable Object other) {
        if (!(other instanceof DockAssistant)) return false;
        DockAssistant o = (DockAssistant) other;
        return state == o.state && waits == o.waits;
    }

    @Override
    public int hashCode() {
        return Objects.hash(state, waits);
    }
}
