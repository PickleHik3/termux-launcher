package com.termux.app.setup.film;

import static com.termux.app.setup.film.FilmPen.clamp;
import static com.termux.app.setup.film.FilmPen.lerp;
import static com.termux.app.setup.film.FilmPen.seg;

import android.graphics.Color;

import androidx.annotation.ColorInt;
import androidx.annotation.NonNull;

/** Use as, one film for each choice: a finger presses Home, and what comes up is the difference. */
final class UseAsFilms {

    enum Mode { HOME, TERMINAL_HOME, TERMINAL }

    /** The phone's screen on the stage, and its Home button under it. */
    private static final float X = 84f, Y = 26f, WIDE = 152f, TALL = 290f;
    private static final float BUTTON_X = 160f, BUTTON_Y = 352f;
    /** Another launcher is somebody else's: greys, none of the film's colours. */
    private static final int[] OTHER = {0xFF6A6A78, 0xFF7C7C8C, 0xFF5B5B69, 0xFF73738A};
    /** Where the app's own icon stands on it. */
    private static final float ICON_X = X + 47.5f, ICON_Y = Y + 128f, ICON = 26f;

    private static final FilmPen.Bars SMALL = new FilmPen.Bars();
    static {
        SMALL.corner = 11f;
        SMALL.thick = 4f;
        SMALL.lineHeight = 11f;
    }

    private UseAsFilms() {}

    static void draw(@NonNull FilmPen pen, float t, @NonNull Mode mode, boolean up) {
        // The phone would cut a moon in half.
        pen.hills(0f, false);
        float press = seg(t, 1f, 1.1f) - seg(t, 1.25f, 1.4f);
        pen.round(X - 5f, Y - 5f, WIDE + 10f, TALL + 10f, 27f, pen.stroke(0xFF5D7F79, 2.4f));
        pen.canvas.save();
        pen.clipRound(X, Y, WIDE, TALL, 22f);
        if (mode == Mode.TERMINAL) leaving(pen, t);
        else {
            // The terminals stand under Home whichever way the finger is told to go.
            float home = seg(t, 1.15f, 1.8f) - seg(t, 3.7f, 4.4f);
            float below = mode == Mode.HOME ? 1f - home : home;
            homePage(pen, Y - below * TALL);
            pen.canvas.save();
            pen.canvas.translate(0f, (1f - below) * TALL);
            terminals(pen, t);
            pen.canvas.restore();
            dock(pen);
        }
        pen.canvas.restore();
        button(pen, press);
        pen.finger(BUTTON_X + 4f, BUTTON_Y + 8f, press, seg(t, .7f, 1f) - seg(t, 1.4f, 1.7f));
        if (mode == Mode.TERMINAL) {
            pen.finger(ICON_X + 13f, ICON_Y + 13f, seg(t, 3.75f, 3.85f) - seg(t, 4f, 4.15f),
                seg(t, 3.3f, 3.6f) - seg(t, 4.1f, 4.3f));
        } else {
            boolean rises = (mode == Mode.HOME) == up;
            float y = lerp(rises ? 272f : 246f, rises ? 190f : 300f, seg(t, 3.6f, 4.3f));
            pen.finger(160f, y, 1f, seg(t, 3.3f, 3.55f) - seg(t, 4.3f, 4.5f));
        }
    }

    /** Home puts the app away, and the launcher that was there before comes up. */
    private static void leaving(@NonNull FilmPen pen, float t) {
        pen.rect(X, Y, WIDE, TALL, 0xFF2A2A30);
        pen.alpha = .7f;
        for (int row = 0; row < 5; row++)
            for (int i = 0; i < 4; i++)
                if (row != 2 || i != 1)
                    pen.round(X + 14f + i * 33.5f, Y + 44f + row * 42f, ICON, ICON, 9f, OTHER[(i + row) % 4]);
        pen.alpha = 1f;
        float away = seg(t, 1.15f, 1.75f) - seg(t, 4f, 4.6f);
        float x = lerp(X, ICON_X, away), y = lerp(Y, ICON_Y, away);
        float w = lerp(WIDE, ICON, away), h = lerp(TALL, ICON, away);
        pen.canvas.save();
        pen.clipRound(x, y, w, h, lerp(22f, 9f, away));
        pen.canvas.translate(x, y);
        pen.canvas.scale(w / WIDE, h / TALL);
        pen.canvas.translate(-X, -Y);
        terminals(pen, t);
        dock(pen);
        pen.canvas.restore();
        if (away <= .8f) return;
        pen.alpha = (away - .8f) * 5f;
        pen.round(ICON_X, ICON_Y, ICON, ICON, 9f, pen.colours.mint);
        pen.line(pen.colours.ink, 2.4f, ICON_X + 7f, ICON_Y + 8f, ICON_X + 12f, ICON_Y + 13f, ICON_X + 7f, ICON_Y + 18f);
        pen.line(pen.colours.ink, 2.4f, ICON_X + 14f, ICON_Y + 19f, ICON_X + 19f, ICON_Y + 19f);
        pen.alpha = 1f;
    }

    private static void homePage(@NonNull FilmPen pen, float y) {
        pen.rect(X, y, WIDE, TALL, pen.colours.teal);
        pen.dot(X + WIDE - 42f, y + 62f, 19f, pen.colours.sand);
        pen.path.rewind();
        pen.path.moveTo(X, y + TALL);
        pen.path.lineTo(X, y + 150f);
        pen.path.quadTo(X + 50f, y + 105f, X + 95f, y + 145f);
        pen.path.quadTo(X + 130f, y + 170f, X + WIDE, y + 128f);
        pen.path.lineTo(X + WIDE, y + TALL);
        pen.canvas.drawPath(pen.path, pen.fill(pen.colours.far));
        pen.round(X + 14f, y + 30f, 62f, 52f, 13f, pen.colours.mint);
        pen.text("25", X + 27f, y + 67f, 30f, true, pen.colours.ink);
        int[] apps = {pen.colours.mint, pen.colours.coral, pen.colours.sand, pen.colours.soft};
        for (int row = 1; row < 3; row++)
            for (int i = 0; i < 4; i++)
                pen.round(X + 14f + i * 33.5f, y + 112f + row * 42f, ICON, ICON, 9f, apps[(i + row) % 4]);
    }

    private static void terminals(@NonNull FilmPen pen, float t) {
        float half = (WIDE - 23f) / 2f;
        pen.rect(X, Y, WIDE, TALL, pen.colours.ink);
        pane(pen, X + 8f, Y + 26f, WIDE - 16f, pen.colours.mint, 2, t);
        pane(pen, X + 8f, Y + 125f, half, pen.colours.sand, 5, t);
        pane(pen, X + 15f + half, Y + 125f, half, pen.colours.coral, 8, t);
    }

    private static void pane(@NonNull FilmPen pen, float x, float y, float w, @ColorInt int colour, int seed, float t) {
        pen.block(x, y, w, 92f, colour, pen.colours.ink, seed, t, 0f, SMALL);
    }

    private static void dock(@NonNull FilmPen pen) {
        float y = Y + TALL - 62f;
        pen.round(X + 8f, y, WIDE - 16f, 32f, 13f, 0xDB081211);
        for (int i = 0; i < 5; i++)
            pen.round(X + 22f + i * 25f, y + 11f, 11f, 11f, 4f, i == 2 ? pen.colours.mint : 0xFF7F9C97);
    }

    /** The phone's own Home button, under the screen so it is seen for what it is. */
    private static void button(@NonNull FilmPen pen, float press) {
        float r = 19f - press * 2f, x = BUTTON_X, y = BUTTON_Y;
        pen.dot(x, y, r, press > 0f ? pen.colours.mint : pen.colours.far);
        pen.canvas.drawCircle(x, y, r, pen.stroke(pen.colours.mint, 2f));
        int ink = press > .3f ? pen.colours.ink : pen.colours.mint;
        pen.line(ink, 2.3f, x - 8f, y, x, y - 7.5f, x + 8f, y);
        pen.line(ink, 2.3f, x - 5.5f, y - 1f, x - 5.5f, y + 7f, x + 5.5f, y + 7f, x + 5.5f, y - 1f);
    }
}
