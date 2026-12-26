package com.termux.app.setup.film;

import static com.termux.app.setup.film.FilmPen.BOTTOM;
import static com.termux.app.setup.film.FilmPen.GAP;
import static com.termux.app.setup.film.FilmPen.LEFT;
import static com.termux.app.setup.film.FilmPen.RIGHT;
import static com.termux.app.setup.film.FilmPen.TOP;
import static com.termux.app.setup.film.FilmPen.clamp;
import static com.termux.app.setup.film.FilmPen.cos;
import static com.termux.app.setup.film.FilmPen.even;
import static com.termux.app.setup.film.FilmPen.lerp;
import static com.termux.app.setup.film.FilmPen.seg;
import static com.termux.app.setup.film.FilmPen.settle;
import static com.termux.app.setup.film.FilmPen.sin;

import android.graphics.Color;
import android.graphics.Path;

import androidx.annotation.NonNull;

/** The films about what the phone can do beside the terminal: Linux apps, voice, sorting apps. */
final class AppFilms {

    private static final float WIDE = RIGHT - LEFT;
    private static final float TALL = BOTTOM - TOP;
    private static final float TURN = (float) (Math.PI * 2);

    private AppFilms() {}

    // ---- Linux apps ----------------------------------------------------------------------------

    /** A paint program opens under the terminal that started it, and draws. */
    static void linux(@NonNull FilmPen pen, float t, boolean up) {
        pen.ground(0f);
        float open = settle(t, .9f, 1.7f) * (1f - seg(t, 8.3f, 8.9f));
        FilmPen.Bars typed = new FilmPen.Bars();
        typed.words = 40;
        typed.shown = 6f + t * 1.4f;
        pen.block(LEFT, TOP, WIDE, lerp(TALL, TALL * .32f, open), pen.colours.mint, pen.colours.ink, 5, t, 0f, typed);
        float y = lerp(BOTTOM + 60f, TOP + TALL * .32f + GAP, open), tall = TALL * .68f - GAP;
        float drawn = even(t, 2.3f, 6.8f) * 2f;
        pen.alpha = clamp(open * 1.6f);
        if (pen.open(LEFT, y, WIDE, tall, 0xFFF4EFE2, 0f, 20f)) {
            pen.rect(LEFT, y, WIDE, 30f, 0xFF26332F);
            int[] buttons = {pen.colours.coral, pen.colours.sand, pen.colours.mint};
            for (int i = 0; i < 3; i++) pen.dot(LEFT + 20f + i * 17f, y + 15f, 5f, buttons[i]);
            pen.rect(LEFT, y + 30f, 34f, tall, 0xFFE2DAC6);
            for (int i = 0; i < 6; i++)
                pen.round(LEFT + 9f, y + 42f + i * 24f, 16f, 16f, 5f, i == 1 ? pen.colours.coral : 0xFFB9B09A);
            Path flower = pen.path;
            flower.rewind();
            flower.moveTo(flowerX(0f), flowerY(0f, y));
            for (int i = 1; i <= 80f * drawn; i++) flower.lineTo(flowerX(i / 80f), flowerY(i / 80f, y));
            if (drawn > 0f) pen.canvas.drawPath(flower, pen.stroke(pen.colours.coral, 7f));
            pen.close();
        }
        float come = seg(t, 1.6f, 2.3f);
        float px = t < 2.3f ? lerp(270f, flowerX(0f), come) : flowerX(drawn);
        float py = t < 2.3f ? lerp(y + 190f, flowerY(0f, y), come) : flowerY(drawn, y);
        pen.alpha = clamp(open * 1.4f - .4f);
        pointer(pen, px, py);
        pen.alpha = 1f;
    }

    private static float petal(float u) {
        return 46f * cos(2.5f * u * TURN);
    }

    private static float flowerX(float u) {
        return 166f + petal(u) * cos(u * TURN) * 1.25f;
    }

    private static float flowerY(float u, float y) {
        return y + 128f + petal(u) * sin(u * TURN) * 1.15f;
    }

    private static final float[] POINTER = {0f, 0f, 0f, 19f, 5f, 14.6f, 8.6f, 22f, 11.8f, 20.5f, 8.4f, 13.4f, 14.5f, 13f};

    private static void pointer(@NonNull FilmPen pen, float x, float y) {
        Path arrow = pen.path;
        arrow.rewind();
        arrow.moveTo(x, y);
        for (int i = 2; i < POINTER.length; i += 2) arrow.lineTo(x + POINTER[i], y + POINTER[i + 1]);
        arrow.close();
        pen.fill(0xFF111111);
        pen.lift(0f);
        pen.canvas.drawPath(arrow, pen.paint);
        pen.flat();
        pen.canvas.drawPath(arrow, pen.stroke(Color.WHITE, 1.6f));
    }

    // ---- voice ---------------------------------------------------------------------------------

    /** Someone talks and it is written; then it is read back, word by word. */
    static void voice(@NonNull FilmPen pen, float t, boolean up) {
        pen.ground(0f);
        float talk = clamp(seg(t, .3f, .6f) - seg(t, 3.9f, 4.3f));
        float read = clamp(seg(t, 5.3f, 5.7f) - seg(t, 9f, 9.4f));
        int voice = seg(t, 5f, 5.5f) > .5f ? pen.colours.coral : pen.colours.mint;
        for (int i = 0; i < 13; i++) {
            float e = 1f - Math.abs(i - 6f) / 7.1f;
            float tall = 8f + clamp(talk + read) * 62f * e
                * (.35f + .65f * Math.abs(sin(t * 7f + i * 1.7f) * cos(t * 3.1f + i)));
            pen.round(156f + (i - 6f) * 13f, 100f - tall / 2f, 8f, tall, 4f, voice);
        }
        for (int i = 0; i < 3 && read > 0f; i++) {
            // The bars' middle is 100 from the top edge: a ring has faded out before it gets there.
            float q = (t * .9f + i / 3f) % 1f, r = 70f + q * 28f;
            pen.alpha = read * (1f - q) * .6f;
            pen.canvas.drawArc(160f - r, 100f - r, 160f + r, 100f + r, 194.4f, 151.2f, false, pen.stroke(voice, 2f));
        }
        pen.alpha = 1f;
        FilmPen.Bars said = new FilmPen.Bars();
        said.words = 18;
        said.lineHeight = 22f;
        said.thick = 9f;
        said.shown = even(t, .8f, 4.4f) * 18f * (1f - seg(t, 9.6f, 10f));
        said.lit = read > .1f ? even(t, 5.6f, 9.1f) * 18f : -1f;
        pen.block(24f, 178f, 272f, 188f, pen.colours.sand, pen.colours.ink, 4, t, 0f, said);
        for (int i = 0; i < 6 && talk > 0f; i++) {
            float q = (t * .8f + i / 6f) % 1f;
            pen.alpha = talk * sin((float) (q * Math.PI));
            pen.round(lerp(100f + i * 24f, 60f + i * 53f % 190f, q) - 12f, lerp(128f, 200f, q * q), 24f, 7f, 3.5f,
                pen.colours.mint);
        }
        pen.alpha = 1f;
    }

    // ---- sorting apps --------------------------------------------------------------------------

    private static final int APPS = 16;

    /** Which of the four trays app {@code n} belongs to. */
    private static int tray(int n) {
        return (n * 7 + (n >> 2)) % 4;
    }

    /** Apps lying about go to four trays, each with its own kind. */
    static void sorting(@NonNull FilmPen pen, float t, boolean up) {
        pen.ground(0f);
        int[] kinds = {pen.colours.mint, pen.colours.coral, pen.colours.sand, pen.colours.blue};
        float trays = seg(t, 1.6f, 2.2f) * (1f - seg(t, 7f, 7.5f));
        for (int i = 0; i < 4; i++) {
            float x = 24f + i % 2 * 141f, y = 40f + i / 2 * 166f + (1f - trays) * 14f;
            pen.alpha = trays;
            pen.round(x, y, 131f, 156f, 22f, 0x0EFFFFFF);
            pen.round(x, y, 131f, 156f, 22f, pen.stroke(0x29FFFFFF, 1.2f));
            pen.alpha = trays * .9f;
            pen.round(x + 18f, y + 18f, 46f + 12f * (i % 3), 8f, 4f, kinds[i]);
        }
        pen.alpha = 1f;
        int[] placed = new int[4];
        for (int n = 0; n < APPS; n++) {
            int kind = tray(n), at = placed[kind]++;
            float in = settle(t, 2.2f + n * .1f, 3f + n * .1f) * (1f - seg(t, 7.1f, 7.8f));
            float arc = sin((float) (Math.PI * clamp(in))), loose = 3f * (1f - in);
            float x = lerp(52f + n % 4 * 72f + 10f * sin(n * 5f), 24f + kind % 2 * 141f + 40f + at % 2 * 51f, in)
                + loose * sin(t * 1.7f + n);
            float y = lerp(74f + n / 4 * 84f + 12f * cos(n * 3f), 40f + kind / 2 * 166f + 62f + at / 2 * 48f, in)
                + loose * cos(t * 1.4f + n * 2f) - 26f * arc;
            pen.canvas.save();
            pen.canvas.translate(x, y);
            pen.canvas.scale(1f + .12f * arc, 1f + .12f * arc);
            pen.fill(kinds[kind]);
            pen.lift(.1f);
            pen.round(-19f, -19f, 38f, 38f, 13f, pen.paint);
            pen.flat();
            pen.alpha = .85f;
            glyph(pen, kind);
            pen.alpha = 1f;
            pen.canvas.restore();
        }
    }

    /** Talk, play, make, look: the four kinds. */
    private static void glyph(@NonNull FilmPen pen, int kind) {
        int ink = pen.colours.ink;
        Path shape = pen.path;
        shape.rewind();
        switch (kind) {
            case 0:
                pen.round(-9f, -8f, 18f, 13f, 5f, ink);
                shape.moveTo(-5f, 4f);
                shape.lineTo(-5f, 10f);
                shape.lineTo(1f, 4f);
                pen.canvas.drawPath(shape, pen.fill(ink));
                break;
            case 1:
                shape.moveTo(-5f, -8f);
                shape.lineTo(8f, 0f);
                shape.lineTo(-5f, 8f);
                pen.canvas.drawPath(shape, pen.fill(ink));
                break;
            case 2:
                pen.line(ink, 3f, -7f, 7f, 4f, -4f);
                pen.dot(5f, -5f, 4.5f, ink);
                break;
            default:
                pen.canvas.drawCircle(0f, 0f, 7.5f, pen.stroke(ink, 3f));
                pen.dot(0f, 0f, 2.6f, ink);
                break;
        }
    }
}
