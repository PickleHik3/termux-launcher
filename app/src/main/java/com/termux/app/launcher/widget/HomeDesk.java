package com.termux.app.launcher.widget;

import android.os.Bundle;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.termux.app.launcher.widget.builtin.BuiltinWidgetView;

import java.util.List;

/** Home of the launcher that is open, as a command or a saved state reads and arranges it. Main thread. */
public abstract class HomeDesk {
    @Nullable private static HomeDesk sOpen;

    /** The one of the launcher that is open; null while there is none. */
    @Nullable
    public static HomeDesk open() {
        return sOpen;
    }

    public static void opened(@NonNull HomeDesk desk) {
        sOpen = desk;
    }

    /** {@code desk}'s launcher is gone, unless another has taken its place since. */
    public static void closed(@NonNull HomeDesk desk) {
        if (sOpen == desk) sOpen = null;
    }

    @NonNull public abstract HomeArrangement now();

    /** What keeps {@code next} from being put on Home at this moment, in words; null for nothing. */
    @Nullable public abstract String refuses(@NonNull HomeArrangement next);

    /** Has Home hold {@code next} and nothing else, on the screen too. False, with Home as it was, where that was not stored. */
    public abstract boolean put(@NonNull HomeArrangement next);

    /** A key that no item of Home has or had; those below it are free too. */
    public abstract int freeKey();

    /** The launcher's own widgets, with the sizes they have on the grid as it is. */
    @NonNull public abstract List<WidgetProviderItem> ownWidgets();

    /** What can be set on the own widget {@code item}, as its card in edit mode has it. */
    @NonNull public abstract List<BuiltinWidgetView.ConfigField> settingsOf(@NonNull LauncherWidgetRecord item);

    /** What an own widget of {@code kind} holds as it is placed; null for nothing. */
    @Nullable public abstract Bundle holdsAtFirst(@NonNull String kind);

    /** Why the widget {@code item} can't be {@code columns} by {@code rows}, in words; null where it can. */
    @Nullable public abstract String refusesSize(@NonNull LauncherWidgetRecord item, int columns, int rows);

    /** What the widget of another app calls itself. */
    @NonNull public abstract String nameOf(@NonNull LauncherWidgetRecord item);
}
