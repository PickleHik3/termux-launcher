package com.termux.app.overview;

import androidx.annotation.NonNull;

import java.util.ArrayList;
import java.util.List;

/**
 * Where a card's panes ({@link CardFacts}) land inside the card, in the card's own pixels. Pure geometry:
 * the view asks once per size, keeps the answer in plain lists and draws from them, so nothing is
 * measured or allocated while it draws and nothing is redrawn at rest.
 */
public final class CardGeometry {

    private CardGeometry() { }

    /** A pane's rectangle on a card. */
    public static final class PaneBox {
        public final float left;
        public final float top;
        public final float right;
        public final float bottom;
        @NonNull public final CardFacts.Pane pane;
        public final boolean floating;

        PaneBox(float left, float top, float right, float bottom, @NonNull CardFacts.Pane pane,
                boolean floating) {
            this.left = left;
            this.top = top;
            this.right = right;
            this.bottom = bottom;
            this.pane = pane;
            this.floating = floating;
        }

        public float width() { return right - left; }
        public float height() { return bottom - top; }
    }

    /**
     * A Workspace window's panes inside a {@code width} x {@code height} area: the tiles of its
     * tree by weight with {@code gap} between them, then its floats over them.
     */
    @NonNull
    public static List<PaneBox> workspace(@NonNull CardFacts.Workspace facts, float width,
                                          float height, float gap) {
        List<PaneBox> out = new ArrayList<>();
        if (width <= 0f || height <= 0f) return out;
        if (facts.root != null) {
            tile(facts.root, 0f, 0f, width, height, gap, out);
        }
        for (CardFacts.Floating f : facts.floats) {
            float l = clamp01(f.left) * width;
            float t = clamp01(f.top) * height;
            float r = Math.max(l, clamp01(f.right) * width);
            float b = Math.max(t, clamp01(f.bottom) * height);
            if (r - l < 1f || b - t < 1f) continue;
            out.add(new PaneBox(l, t, r, b, f.pane, true));
        }
        return out;
    }

    private static void tile(@NonNull CardFacts.Node node, float l, float t, float r, float b,
                             float gap, @NonNull List<PaneBox> out) {
        if (node instanceof CardFacts.Pane) {
            out.add(new PaneBox(l, t, r, b, (CardFacts.Pane) node, false));
            return;
        }
        CardFacts.Split split = (CardFacts.Split) node;
        float wa = split.weightA > 0f ? split.weightA : 0f;
        float wb = split.weightB > 0f ? split.weightB : 0f;
        float share = wa + wb <= 0f ? 0.5f : wa / (wa + wb);
        if (split.sideBySide) {
            float room = Math.max(0f, r - l - gap);
            float cut = l + room * share;
            tile(split.a, l, t, cut, b, gap, out);
            tile(split.b, cut + gap, t, r, b, gap, out);
        } else {
            float room = Math.max(0f, b - t - gap);
            float cut = t + room * share;
            tile(split.a, l, t, r, cut, gap, out);
            tile(split.b, l, cut + gap, r, b, gap, out);
        }
    }

    private static float clamp01(float v) {
        return v < 0f ? 0f : Math.min(v, 1f);
    }

    /**
     * The part of a pane picture {@code pictureW} x {@code pictureH} a card {@code cardW} x
     * {@code cardH} shows: the centre, cropped to the card's proportions so the picture fills the
     * card unstretched. Written as {left, top, right, bottom} into {@code out}, in picture px; all
     * zero when either has no size.
     */
    static void pictureSource(int pictureW, int pictureH, float cardW, float cardH, @NonNull int[] out) {
        pictureSource(pictureW, pictureH, cardW, cardH, false, out);
    }

    /**
     * As {@link #pictureSource(int, int, float, float, int[])}, kept to the picture's top when
     * {@code fromTop}: a terminal's text starts on its top line, so a new one's middle is empty.
     */
    static void pictureSource(int pictureW, int pictureH, float cardW, float cardH, boolean fromTop,
                              @NonNull int[] out) {
        if (pictureW <= 0 || pictureH <= 0 || cardW <= 0f || cardH <= 0f) {
            out[0] = out[1] = out[2] = out[3] = 0;
            return;
        }
        float card = cardW / cardH;
        float picture = (float) pictureW / pictureH;
        int w = pictureW;
        int h = pictureH;
        if (picture > card) w = Math.max(1, Math.round(pictureH * card));
        else h = Math.max(1, Math.round(pictureW / card));
        out[0] = (pictureW - w) / 2;
        out[1] = fromTop ? 0 : (pictureH - h) / 2;
        out[2] = out[0] + w;
        out[3] = out[1] + h;
    }
}
