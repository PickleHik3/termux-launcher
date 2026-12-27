package com.termux.app.terminal;

import android.content.Context;
import android.content.Intent;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.annotation.WorkerThread;

import java.util.List;
import java.util.function.ToIntFunction;

/**
 * Where the palette's settings and guide rows come from and where they lead. Settings and the
 * guide live in packages that build on this one, so the palette is handed them
 * ({@code PaletteSearchSources}) rather than importing them.
 */
public interface CommandPaletteSources {

    /** No settings and no guide: actions' synonyms alone. */
    CommandPaletteSources NONE = new CommandPaletteSources() { };

    /** Takes what {@link #load} finds. */
    interface Sink {
        /**
         * One setting: {@code target} is what {@link #settingIntent} opens it by, {@code identity}
         * names it so that it is listed once.
         */
        void setting(@NonNull String title, @NonNull String summary, @NonNull List<String> phrases,
                     @NonNull String breadcrumb, @NonNull String target, boolean editMode,
                     @NonNull String identity);

        /** One guide section, its headings joined by " › " in {@code path}. */
        void section(@NonNull String heading, @NonNull String path, @NonNull String target,
                     @NonNull List<String> asked);

        /** How equally strong guide sections are ordered; places count the sections given. */
        void guideOrder(@NonNull GuideOrder order);
    }

    /** The sections {@code query} points at, as places in the order given, best first. */
    interface GuideOrder {
        @NonNull List<Integer> order(@NonNull String query);
    }

    /** Reads every setting and guide section into {@code sink}; a source that fails throws. */
    @WorkerThread
    default void load(@NonNull Context context, @NonNull Sink sink) { }

    /**
     * Settings search's rank of a title for {@code needle}, both lower case: 0 best, -1 for none.
     * What the needle alone decides is worked out once, here, for all the titles.
     */
    @NonNull
    default ToIntFunction<String> titleRanks(@NonNull String needle) {
        return title -> -1;
    }

    @Nullable
    default Intent settingIntent(@NonNull Context context, @NonNull String target) {
        return null;
    }

    @Nullable
    default Intent guideIntent(@NonNull Context context, @NonNull String target) {
        return null;
    }
}
