package com.termux.app.controlbar;

import android.content.Context;

import androidx.annotation.NonNull;

import com.termux.R;

import java.util.Objects;

/** What the Dock's model item says: the Assistant's model and whether it is ready. */
public final class DockModel {

    /** Ready to answer; loading or downloading; there and not loaded; none chosen. */
    public enum State { READY, BUSY, IDLE, NONE }

    public static final DockModel UNKNOWN = new DockModel("", State.NONE);

    /** Its readable name; empty for none. */
    @NonNull public final String name;
    @NonNull public final State state;

    public DockModel(@NonNull String name, @NonNull State state) {
        this.name = name;
        this.state = name.isEmpty() ? State.NONE : state;
    }

    /** What the item shows: the name, or that there is none. */
    @NonNull
    String shown(@NonNull Context context) {
        return state == State.NONE ? context.getString(R.string.assistant_chip_no_model) : name;
    }

    /** What TalkBack says of it. */
    @NonNull
    String spoken(@NonNull Context context) {
        switch (state) {
            case READY: return context.getString(R.string.assistant_chip_ready, name);
            case BUSY: return context.getString(R.string.assistant_chip_loading, name);
            case IDLE: return context.getString(R.string.assistant_chip_not_loaded, name);
            default: return context.getString(R.string.assistant_chip_none);
        }
    }

    @Override
    public boolean equals(Object other) {
        return other instanceof DockModel && name.equals(((DockModel) other).name) && state == ((DockModel) other).state;
    }

    @Override
    public int hashCode() {
        return Objects.hash(name, state);
    }
}
