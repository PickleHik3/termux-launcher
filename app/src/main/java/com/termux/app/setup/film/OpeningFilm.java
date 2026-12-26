package com.termux.app.setup.film;

import static com.termux.app.setup.film.FilmPen.clamp;
import static com.termux.app.setup.film.FilmPen.lerp;
import static com.termux.app.setup.film.FilmPen.seg;
import static com.termux.app.setup.film.FilmPen.settle;

import androidx.annotation.NonNull;

/** The first film: a prompt becomes a house, the app in one move. */
final class OpeningFilm {

    private OpeningFilm() {}

    static void opening(@NonNull FilmPen pen, float t, boolean up) {
        pen.ground(-10f * FilmPen.sin(t * .4f));
        float come = settle(t, .5f, 1.5f);
        float house = settle(t, 2.4f, 3.2f) * (1f - seg(t, 6.2f, 6.9f));
        pen.canvas.save();
        pen.canvas.translate(160f, 188f);
        pen.alpha = clamp(come);
        pen.line(pen.colours.mint, 15f, lerp(-64f, -72f, house), lerp(-46f, 4f, house),
            lerp(-14f, 0f, house), lerp(0f, -62f, house), lerp(-64f, 72f, house), lerp(46f, 4f, house));
        pen.alpha = clamp(come) * (house > .02f || t * 1.4f % 1f < .6f ? 1f : .12f);
        pen.line(pen.colours.coral, 15f, lerp(10f, -46f, house), lerp(48f, 58f, house),
            lerp(66f, 46f, house), lerp(48f, 58f, house));
        pen.canvas.restore();
        pen.alpha = 1f;
    }
}
