package com.termux.app.launcher.widget.builtin;

import android.content.Context;
import android.graphics.Typeface;

import androidx.annotation.NonNull;

import java.util.EnumMap;
import java.util.Map;

/**
 * The faces the Calendar's large dates are drawn in, each cut down to the characters it draws and
 * renamed (SIL OFL 1.1; see THIRD_PARTY_NOTICES.md). Loaded the first time a design asks and kept
 * for the process; a build that cannot read one gets the platform's nearest.
 */
final class CalendarTypefaces {
    private CalendarTypefaces() { }

    enum Face {
        /** Tall, narrow figures. */
        CONDENSED("fonts/calendar/date-condensed.ttf", "sans-serif-condensed"),
        /** Heavy figures with round ends. */
        ROUNDED("fonts/calendar/date-rounded.ttf", "sans-serif-black"),
        /** Figures and Latin letters, thick strokes against hairlines. */
        SERIF("fonts/calendar/date-serif.ttf", "serif");

        @NonNull final String asset;
        @NonNull final String platform;

        Face(@NonNull String asset, @NonNull String platform) {
            this.asset = asset; this.platform = platform;
        }
    }

    /** The end of Unicode's Latin Extended-A, which the serif was cut to. */
    private static final char LAST_LATIN = '\u017f';

    private static final Map<Face, Typeface> LOADED = new EnumMap<>(Face.class);

    @NonNull static synchronized Typeface of(@NonNull Context context, @NonNull Face face) {
        Typeface loaded = LOADED.get(face);
        if (loaded != null) return loaded;
        try {
            loaded = Typeface.createFromAsset(context.getAssets(), face.asset);
        } catch (RuntimeException ignored) {
            loaded = Typeface.create(face.platform, Typeface.BOLD);
        }
        LOADED.put(face, loaded);
        return loaded;
    }

    /**
     * {@link Face#SERIF} for a name in Latin letters, else the platform's serif: the face is cut
     * down to those, and one letter from another face in the middle of a name would show.
     */
    @NonNull static Typeface serifFor(@NonNull Context context, @NonNull String name) {
        for (int i = 0; i < name.length(); i++) {
            char c = name.charAt(i);
            if (c > LAST_LATIN) return Typeface.create(Face.SERIF.platform, Typeface.BOLD);
        }
        return of(context, Face.SERIF);
    }
}
