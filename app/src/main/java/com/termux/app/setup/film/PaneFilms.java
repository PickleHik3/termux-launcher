package com.termux.app.setup.film;

import static com.termux.app.setup.film.FilmPen.BOTTOM;
import static com.termux.app.setup.film.FilmPen.GAP;
import static com.termux.app.setup.film.FilmPen.H;
import static com.termux.app.setup.film.FilmPen.LEFT;
import static com.termux.app.setup.film.FilmPen.RIGHT;
import static com.termux.app.setup.film.FilmPen.TOP;
import static com.termux.app.setup.film.FilmPen.clamp;
import static com.termux.app.setup.film.FilmPen.keys;
import static com.termux.app.setup.film.FilmPen.lerp;
import static com.termux.app.setup.film.FilmPen.seg;
import static com.termux.app.setup.film.FilmPen.settle;

import androidx.annotation.NonNull;

/** The films about terminals in panes: how they take their place, are resized, and come loose. */
final class PaneFilms {

    private static final float WIDE = RIGHT - LEFT;
    private static final float TALL = BOTTOM - TOP;

    private PaneFilms() {}

    /**
     * Two terminals open and find their place; a gap is dragged and both sides share the room; a
     * second gap is dragged and the neighbour keeps its size, going off the edge.
     */
    static void tiling(@NonNull FilmPen pen, float t, boolean up) {
        pen.ground(0f);
        float end = seg(t, 10.5f, 11.1f);
        float second = settle(t, .8f, 1.5f) * (1f - end);
        float third = settle(t, 2.1f, 2.8f) * (1f - end);
        float share = keys(t, 3.7f, .5f, 4.6f, .34f, 5.5f, .58f, 5.9f, .56f);
        float push = keys(t, 7f, 0f, 8.1f, 78f, 9.1f, 78f, 10f, 0f);
        float seam = TOP + TALL * share;
        float half = WIDE / 2f - GAP / 2f;
        float low = lerp(BOTTOM + 40f, seam + GAP / 2f, second);
        float lowTall = TALL * (1f - share) - GAP / 2f;
        pen.block(LEFT, TOP, WIDE, lerp(TALL, TALL * share - GAP / 2f, second), pen.colours.mint, 2, t);
        pen.alpha = clamp(second * 1.5f);
        pen.block(LEFT, low, lerp(WIDE, half, third) + push, lowTall, pen.colours.sand, 3, t);
        pen.alpha = clamp(third * 1.5f);
        pen.block(lerp(RIGHT + 40f, LEFT + half + GAP, third) + push, low, half, lowTall, pen.colours.coral, 4, t);
        pen.alpha = 1f;
        pen.finger(160f, seam, seg(t, 3.5f, 3.7f) - seg(t, 5.9f, 6.1f),
            clamp(seg(t, 3.2f, 3.5f) - seg(t, 6.1f, 6.35f)));
        pen.finger(160f + push, low + lowTall * .5f, seg(t, 6.8f, 7f) - seg(t, 10f, 10.2f),
            clamp(seg(t, 6.5f, 6.8f) - seg(t, 10.2f, 10.45f)));
    }

    /** One terminal is lifted out, moved about, goes along Home, and is put back. */
    static void floating(@NonNull FilmPen pen, float t, boolean up) {
        float lift = seg(t, 1f, 1.5f) - seg(t, 8.3f, 8.8f);
        float home = seg(t, 4f, 4.9f) - seg(t, 7f, 7.9f);
        pen.ground(0f);
        pen.canvas.save();
        pen.canvas.translate(0f, (home - 1f) * H);
        home(pen);
        pen.canvas.restore();
        float half = WIDE / 2f - GAP / 2f, off = home * H;
        float low = TOP + TALL * .46f + GAP, lowTall = TALL * .54f - GAP;
        pen.block(LEFT, TOP + off, WIDE, TALL * .46f, pen.colours.mint, 3, t);
        pen.block(LEFT, low + off, lerp(half, WIDE, lift), lowTall, pen.colours.sand, 6, t);
        float x = lerp(LEFT + half + GAP,
            keys(t, 1.5f, 130f, 2.4f, 48f, 3.3f, 116f, 5.2f, 116f, 6.2f, 40f, 6.8f, 60f, 8.2f, 130f), lift);
        float y = lerp(low,
            keys(t, 1.5f, 190f, 2.4f, 74f, 3.3f, 126f, 5.2f, 126f, 6.2f, 150f, 6.8f, 144f, 8.2f, 190f), lift);
        float wide = lerp(half, 158f, lift);
        pen.block(x, y, wide, lerp(lowTall, 142f, lift), pen.colours.coral, pen.colours.ink, 9, t, lift, FilmPen.PLAIN);
        float held = seg(t, .5f, .8f) - seg(t, 3.4f, 3.7f) + seg(t, 4.9f, 5.1f) - seg(t, 6.8f, 7f)
            + seg(t, 7.8f, 8f) - seg(t, 8.8f, 9f);
        pen.finger(x + wide / 2f, y + 10f, 1f, clamp(held));
    }

    private static void home(@NonNull FilmPen pen) {
        pen.dot(226f, 92f, 46f, pen.colours.sand);
        pen.ridge(190f, pen.colours.teal, 1f);
        pen.ridge(236f, pen.colours.far, 5f);
        pen.rect(0f, 270f, FilmPen.W, 130f, pen.colours.far);
        int[] icons = {pen.colours.mint, pen.colours.coral, pen.colours.sand, pen.colours.soft};
        for (int i = 0; i < 4; i++) pen.round(34f + i * 67f, 322f, 50f, 50f, 17f, icons[i]);
    }
}
