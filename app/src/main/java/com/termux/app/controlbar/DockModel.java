package com.termux.app.controlbar;

import android.content.Context;

import androidx.annotation.NonNull;

import com.termux.R;
import com.termux.app.page.ModelMark;
import com.termux.app.page.PageDock;

import java.util.Objects;

/** What the Dock's model item says: the Assistant's model and whether it is ready. */
public final class DockModel {

    public static final DockModel UNKNOWN = new DockModel("", "", PageDock.Model.NONE, ModelMark.NO_RING);

    /** Its readable name; empty for none. */
    @NonNull public final String name;
    /** How hard it is told to think, which stands quieter after the name; empty for its own choice. */
    @NonNull public final String level;
    @NonNull public final PageDock.Model state;
    /** How much of its window the open chat takes; {@link ModelMark#NO_RING} where that is not known. */
    public final int percent;

    public DockModel(@NonNull String name, @NonNull String level, @NonNull PageDock.Model state, int percent) {
        this.name = name;
        this.level = level;
        this.state = name.isEmpty() ? PageDock.Model.NONE : state;
        this.percent = percent;
    }

    /** What the item shows: the name, or that there is none. */
    @NonNull
    String shown(@NonNull Context context) {
        return state == PageDock.Model.NONE ? context.getString(R.string.assistant_chip_no_model) : name;
    }

    /** What TalkBack says of it. */
    @NonNull
    String spoken(@NonNull Context context) {
        return spoken(context, name, level, state, percent);
    }

    /** What TalkBack says of a model's name and level with its mark. */
    @NonNull
    public static String spoken(@NonNull Context context, @NonNull String model, @NonNull String level, @NonNull PageDock.Model state, int percent) {
        String name = level.isEmpty() ? model : model + " " + level;
        switch (state) {
            case READY: return percent >= 0 ? context.getString(R.string.assistant_chip_full, name, percent)
                : context.getString(R.string.assistant_chip_ready, name);
            case BUSY: return context.getString(R.string.assistant_chip_loading, name);
            case IDLE: return context.getString(R.string.assistant_chip_not_loaded, name);
            default: return context.getString(R.string.assistant_chip_none);
        }
    }

    @Override
    public boolean equals(Object other) {
        return other instanceof DockModel && name.equals(((DockModel) other).name) && level.equals(((DockModel) other).level) && state == ((DockModel) other).state
            && percent == ((DockModel) other).percent;
    }

    @Override
    public int hashCode() {
        return Objects.hash(name, level, state, percent);
    }
}
