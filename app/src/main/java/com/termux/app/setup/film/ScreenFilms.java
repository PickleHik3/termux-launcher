package com.termux.app.setup.film;

import static com.termux.app.setup.film.FilmPen.H;
import static com.termux.app.setup.film.FilmPen.W;
import static com.termux.app.setup.film.FilmPen.even;
import static com.termux.app.setup.film.FilmPen.hash;
import static com.termux.app.setup.film.FilmPen.lerp;
import static com.termux.app.setup.film.FilmPen.seg;

import android.graphics.Color;
import android.graphics.LinearGradient;
import android.graphics.Path;
import android.graphics.RadialGradient;
import android.graphics.Shader;

import androidx.annotation.NonNull;

/** The films about what a terminal shows: old screens, and pictures. */
final class ScreenFilms {

    private static final float X = 24f, Y = 40f, WIDE = 272f, TALL = 316f;
    /** One dot of the TFT screen, and how many of them stand side by side. */
    private static final float DOT = 4f;

    private static final Shader CRT_GROUND = new RadialGradient(160f, 190f, 210f,
        new int[] {0xFF0F3D22, 0xFF04110A}, new float[] {.1f, 1f}, Shader.TileMode.CLAMP);
    private static final Shader CRT_SCAN = new LinearGradient(0f, 0f, 0f, 60f,
        new int[] {0x007DFFAE, 0x1A7DFFAE, 0x007DFFAE}, new float[] {0f, .6f, 1f}, Shader.TileMode.CLAMP);
    private static final Shader TFT_SHINE = new LinearGradient(X, Y, X + WIDE, Y + TALL,
        new int[] {0x33A0C8FF, 0x00A0C8FF, 0x00A0C8FF}, new float[] {0f, .5f, 1f}, Shader.TileMode.CLAMP);

    private ScreenFilms() {}

    /** One terminal, wiped from plain to a CRT, from that to a TFT, and back. */
    static void screens(@NonNull FilmPen pen, float t, boolean up) {
        pen.ground(0f);
        float crt = lerp(-12f, 284f, seg(t, 1.4f, 2.3f));
        float tft = lerp(-12f, 284f, seg(t, 4.3f, 5.2f));
        float plain = lerp(-12f, 284f, seg(t, 7.2f, 8.1f));
        if (part(pen, crt, 296f)) {
            plain(pen, t);
            pen.canvas.restore();
        }
        if (part(pen, tft, crt)) {
            crt(pen, t);
            pen.canvas.restore();
        }
        if (part(pen, plain, tft)) {
            tft(pen, t);
            pen.canvas.restore();
        }
        if (part(pen, -12f, plain)) {
            plain(pen, t);
            pen.canvas.restore();
        }
        edge(pen, crt);
        edge(pen, tft);
        edge(pen, plain);
    }

    private static boolean part(@NonNull FilmPen pen, float from, float to) {
        if (to - from < 1f) return false;
        pen.canvas.save();
        pen.canvas.clipRect(X + from - 12f, 0f, X + to - 12f + (to > 280f ? 24f : 0f), H);
        return true;
    }

    private static void edge(@NonNull FilmPen pen, float at) {
        if (at > -10f && at < 283f) pen.round(X + at - 13f, Y - 10f, 2.5f, TALL + 20f, 2f, 0xE6FFFFFF);
    }

    private static void words(@NonNull FilmPen pen, int colour, float t) {
        float wide = pen.text("hello", X + 26f, Y + 78f, 44f, true, colour);
        if (FilmPen.caret(t)) pen.rect(X + 30f + wide, Y + 44f, 20f, 40f, colour);
        for (int i = 0; i < 9; i++) {
            pen.alpha = i % 3 == 0 ? .95f : .5f;
            pen.round(X + 26f + (i % 3 == 0 ? 0f : 16f), Y + 116f + i * 20f, 40f + 130f * hash(i + 4), 7f, 3f, colour);
        }
        pen.alpha = 1f;
    }

    private static void plain(@NonNull FilmPen pen, float t) {
        pen.round(X, Y, WIDE, TALL, 22f, pen.colours.far);
        words(pen, pen.colours.soft, t);
    }

    private static void crt(@NonNull FilmPen pen, float t) {
        float right = X + WIDE, low = Y + TALL, out = 9f;
        Path glass = pen.path;
        glass.rewind();
        glass.moveTo(X + 14f, Y + 8f);
        glass.quadTo(X + WIDE / 2f, Y - out, right - 14f, Y + 8f);
        glass.quadTo(right - 2f, Y + 10f, right - 5f, Y + 24f);
        glass.quadTo(right + out, Y + TALL / 2f, right - 5f, low - 24f);
        glass.quadTo(right - 2f, low - 8f, right - 14f, low - 8f);
        glass.quadTo(X + WIDE / 2f, low + out, X + 14f, low - 8f);
        glass.quadTo(X + 2f, low - 8f, X + 5f, low - 24f);
        glass.quadTo(X - out, Y + TALL / 2f, X + 5f, Y + 24f);
        glass.quadTo(X + 2f, Y + 10f, X + 14f, Y + 8f);
        glass.close();
        pen.canvas.drawPath(glass, pen.shade(CRT_GROUND));
        pen.canvas.save();
        pen.canvas.clipPath(glass);
        pen.paint.setShadowLayer(7f, 0f, 0f, 0xFF5DFF9A);
        words(pen, 0xFF7DFFAE, t);
        pen.flat();
        for (float y = Y - 10f; y < low + 10f; y += 4f) pen.rect(X - 10f, y, WIDE + 20f, 1.7f, 0x57000000);
        pen.canvas.translate(0f, Y + t * 70f % (TALL + 90f) - 60f);
        pen.canvas.drawRect(X - 10f, 0f, right + 10f, 60f, pen.shade(CRT_SCAN));
        pen.canvas.restore();
    }

    private static void tft(@NonNull FilmPen pen, float t) {
        pen.canvas.save();
        pen.clipRound(X, Y, WIDE, TALL, 10f);
        pen.rect(X, Y, WIDE, TALL, 0xFF1B2C4D);
        dots(pen, t);
        for (float x = X; x < X + WIDE; x += DOT) pen.rect(x, Y, .9f, TALL, 0x8C060A18);
        for (float y = Y; y < Y + TALL; y += DOT) pen.rect(X, y, WIDE, .9f, 0x8C060A18);
        pen.canvas.drawRect(X, Y, X + WIDE, Y + TALL, pen.shade(TFT_SHINE));
        pen.canvas.restore();
    }

    /** "hello" as the dots of a screen with few of them, five across and seven down to a letter. */
    private static final int[][] LETTERS = {
        {16, 16, 22, 25, 17, 17, 17}, {0, 0, 14, 17, 31, 16, 14}, {12, 4, 4, 4, 4, 4, 14},
        {12, 4, 4, 4, 4, 4, 14}, {0, 0, 14, 17, 17, 17, 14}};

    private static void dots(@NonNull FilmPen pen, float t) {
        int ink = 0xFFCFE3FF;
        float big = DOT * 1.25f, x0 = X + 24f, y0 = Y + 44f;
        for (int n = 0; n < LETTERS.length; n++)
            for (int row = 0; row < 7; row++)
                for (int col = 0; col < 5; col++)
                    if ((LETTERS[n][row] >> 4 - col & 1) != 0)
                        pen.rect(x0 + (n * 6 + col) * big, y0 + row * big, big, big, ink);
        if (FilmPen.caret(t)) pen.rect(x0 + 30f * big, y0, big * 4f, big * 7f, ink);
        for (int i = 0; i < 9; i++) {
            pen.alpha = i % 3 == 0 ? .95f : .5f;
            float wide = DOT * Math.round((40f + 130f * hash(i + 4)) / DOT);
            pen.rect(X + (i % 3 == 0 ? 24f : 40f), Y + 116f + i * 20f, wide, DOT * 2f, ink);
        }
        pen.alpha = 1f;
    }

    // ---- pictures ------------------------------------------------------------------------------

    /** Three evenings: sky above and below, and the hill in front. */
    private static final int[][] SKIES = {
        {0xFF2B2350, 0xFFC0607A, 0xFF171330}, {0xFF6D1F16, 0xFFF0A355, 0xFF3A100C}, {0xFF0D3B38, 0xFF8ED0B7, 0xFF082321}};
    private static final Shader[] SKY = {sky(0, 148f), sky(1, 150f), sky(2, 150f)};

    @NonNull
    private static Shader sky(int at, float tall) {
        return new LinearGradient(0f, 0f, 0f, tall, SKIES[at][0], SKIES[at][1], Shader.TileMode.CLAMP);
    }

    /** Commands typed in a terminal, and the pictures that answer them. */
    static void pictures(@NonNull FilmPen pen, float t, boolean up) {
        pen.ground(0f);
        if (!pen.open(24f, 34f, WIDE, 332f, pen.colours.far, 0f, 20f)) return;
        float shown = 1f - seg(t, 8.3f, 8.8f);
        pen.canvas.translate(0f, -(seg(t, 4f, 4.7f) * 150f + seg(t, 6.2f, 6.7f) * 40f));
        pen.alpha = shown;
        command(pen, 68f, "icat moon.png", even(t, .3f, 1.2f));
        picture(pen, 0, 42f, 84f, 236f, 148f, even(t, 1.4f, 2.6f), shown);
        command(pen, 262f, "icat dune.png leaf.png", even(t, 2.9f, 3.9f));
        picture(pen, 1, 42f, 278f, 112f, 150f, even(t, 4.5f, 5.4f), shown);
        picture(pen, 2, 166f, 278f, 112f, 150f, even(t, 4.9f, 5.8f), shown);
        command(pen, 456f, "done", even(t, 6.7f, 7.2f));
        pen.alpha = 1f;
        pen.close();
    }

    private static void command(@NonNull FilmPen pen, float y, @NonNull String words, float typed) {
        if (typed <= 0f) return;
        pen.text("$", 42f, y, 15f, false, pen.colours.mint);
        float wide = pen.text(words.substring(0, (int) (typed * words.length())), 60f, y, 15f, false, pen.colours.soft);
        if (typed < 1f) pen.rect(62f + wide, y - 13f, 8f, 16f, pen.colours.soft);
    }

    /** A picture arriving from the top, line by line. */
    private static void picture(@NonNull FilmPen pen, int at, float x, float y, float w, float h, float come,
                                float shown) {
        if (come <= 0f) return;
        pen.canvas.save();
        pen.canvas.translate(x, y);
        pen.canvas.save();
        pen.canvas.clipRect(0f, 0f, w, h * come);
        pen.clipRound(0f, 0f, w, h, 8f);
        pen.canvas.drawRect(0f, 0f, w, h, pen.shade(SKY[at]));
        pen.dot(w * .68f, h * .36f, h * .15f, 0xFFFFF1CF);
        Path hill = pen.path;
        hill.rewind();
        hill.moveTo(0f, h);
        hill.lineTo(0f, h * .72f);
        hill.quadTo(w * .25f, h * .42f, w * .5f, h * .7f);
        hill.quadTo(w * .74f, h * .92f, w, h * .58f);
        hill.lineTo(w, h);
        pen.canvas.drawPath(hill, pen.fill(SKIES[at][2]));
        pen.canvas.restore();
        if (come < 1f) {
            pen.alpha = .8f * shown;
            pen.rect(0f, h * come - 1f, w, 2f, Color.WHITE);
            pen.alpha = shown;
        }
        pen.canvas.restore();
    }
}
