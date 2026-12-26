package com.termux.app.setup.film;

import androidx.annotation.NonNull;
import androidx.annotation.StringRes;

import com.termux.R;

/**
 * The first launch's films, each made by hand and drawn by the app: what stands on the stage at any
 * moment is worked out from the time alone, so a film is sharp at every size and costs no file.
 */
public enum Film {

    OPENING(0, 7.4f, 4f, OpeningFilm::opening),
    TILING(R.string.film_tiling, 11.4f, 3f, PaneFilms::tiling,
        new Line(0f, R.string.film_tiling_line), new Line(3.2f, R.string.film_tiling_share_line),
        new Line(6.4f, R.string.film_tiling_push_line)),
    FLOATING(R.string.film_floating, 9.6f, 3f, PaneFilms::floating, new Line(0f, R.string.film_floating_line)),
    SCREENS(R.string.film_screens, 8.8f, 3.4f, ScreenFilms::screens, new Line(0f, R.string.film_screens_line)),
    PICTURES(R.string.film_pictures, 9f, 3.4f, ScreenFilms::pictures, new Line(0f, R.string.film_pictures_line)),
    LINUX_APPS(R.string.film_linux, 9.2f, 6.9f, AppFilms::linux, new Line(0f, R.string.film_linux_line)),
    VOICE(R.string.film_voice, 10.2f, 3f, AppFilms::voice, new Line(0f, R.string.film_voice_line)),
    SORTING(R.string.film_sorting, 8.2f, 5f, AppFilms::sorting, new Line(0f, R.string.film_sorting_line)),

    USE_HOME(0, 6.2f, 2.6f, (pen, t, up) -> UseAsFilms.draw(pen, t, UseAsFilms.Mode.HOME, up)),
    USE_TERMINAL_HOME(0, 6.2f, 2.6f, (pen, t, up) -> UseAsFilms.draw(pen, t, UseAsFilms.Mode.TERMINAL_HOME, up)),
    USE_TERMINAL(0, 6.2f, 2.6f, (pen, t, up) -> UseAsFilms.draw(pen, t, UseAsFilms.Mode.TERMINAL, up));

    /** Draws the film as it stands at {@code t}; {@code up} is the way the finger swipes to a terminal. */
    interface Scene {
        void draw(@NonNull FilmPen pen, float t, boolean up);
    }

    /** What is said from {@link #from} on. */
    static final class Line {
        final float from;
        @StringRes final int words;

        Line(float from, @StringRes int words) {
            this.from = from;
            this.words = words;
        }
    }

    /** What the film shows, in a word or two; 0 for a film that belongs to something named beside it. */
    @StringRes public final int title;
    /** How long it runs before it starts again, in seconds. */
    final float length;
    /** The moment that says the most, for a phone that keeps still. */
    final float still;
    @NonNull final Scene scene;
    @NonNull private final Line[] mLines;

    Film(@StringRes int title, float length, float still, @NonNull Scene scene, @NonNull Line... lines) {
        this.title = title;
        this.length = length;
        this.still = still;
        this.scene = scene;
        mLines = lines;
    }

    /** How many sentences go with it, one after another. */
    public int lineCount() {
        return mLines.length;
    }

    @StringRes
    public int line(int at) {
        return mLines[at].words;
    }

    /** Which sentence belongs to the moment {@code t}. */
    int lineAt(float t) {
        int at = 0;
        for (int i = 1; i < mLines.length; i++) if (t >= mLines[i].from) at = i;
        return at;
    }
}
