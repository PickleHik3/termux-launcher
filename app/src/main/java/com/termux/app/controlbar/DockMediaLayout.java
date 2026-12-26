package com.termux.app.controlbar;

import android.graphics.RectF;

import androidx.annotation.NonNull;

/**
 * Where a Now playing item's parts stand in its cells (spec dock-items-by-size-2026-12-09, "Now
 * playing"): the cover, the title, the artist, the progress line and the buttons, by the form its
 * size holds ({@link DockItemForm}). Pure: the drawer draws these rectangles and a tap reads them,
 * so a button is exactly where it is drawn. Lengths are px; {@code density} is px per dp.
 */
final class DockMediaLayout {

    /** What a tap on the item does. */
    enum Target {
        /** No button under the finger: play or pause. */
        ELSEWHERE,
        PREVIOUS,
        PLAY,
        NEXT
    }

    /** Room at the item's edges, dp: the same as every other sized item keeps. */
    static final float PAD_DP = 3f;
    private static final float LINE_PAD_DP = 12f;
    /** Between the cover and the words, and between the stacked lines, dp. */
    static final float GAP_DP = 6f;
    /** A button is never larger than this, dp. */
    static final float MOST_BUTTON_DP = 40f;
    /** A button smaller than this is not offered, dp: a thumb needs this much. */
    static final float LEAST_BUTTON_DP = 22f;
    /** The progress line's thickness, dp. */
    static final float PROGRESS_DP = 2f;
    /** The share of the item's width the cover may always take beside the words. */
    static final float COVER_SHARE = 0.45f;
    /** The room the title keeps beside a cover, and the title with the three buttons, dp. */
    static final float LEAST_TITLE_DP = 64f;
    static final float LEAST_CARD_DP = 3f * LEAST_BUTTON_DP + 5f * GAP_DP;

    @NonNull final RectF cover = new RectF();
    @NonNull final RectF title = new RectF();
    @NonNull final RectF artist = new RectF();
    @NonNull final RectF progress = new RectF();
    @NonNull final RectF previous = new RectF();
    @NonNull final RectF play = new RectF();
    @NonNull final RectF next = new RectF();

    /**
     * Places the parts of {@code form} in {@code cell}; {@code valuePx} and {@code captionPx} are
     * the heights of a line of the title's and the artist's type. A part the form has not is left
     * empty; a button too small for a thumb is left out, and the item then plays or pauses.
     */
    void place(@NonNull DockItemForm.Form form, @NonNull RectF cell, float density, float valuePx,
               float captionPx) {
        cover.setEmpty();
        title.setEmpty();
        artist.setEmpty();
        progress.setEmpty();
        previous.setEmpty();
        play.setEmpty();
        next.setEmpty();
        float pad = PAD_DP * density;
        float gap = GAP_DP * density;
        float most = MOST_BUTTON_DP * density;
        float least = LEAST_BUTTON_DP * density;
        switch (form) {
            case MEDIA_LINE:
            case MEDIA_LINE_BUTTONS: {
                boolean three = form == DockItemForm.Form.MEDIA_LINE_BUTTONS;
                // The words start clear of the item's round corner.
                float words = LINE_PAD_DP * density;
                float side = Math.min(Math.min(cell.height(), most), cell.width() / (three ? 5f : 3f));
                if (side < least) {
                    title.set(cell.left + words, cell.top, cell.right - words, cell.bottom);
                    break;
                }
                float right = cell.right - pad;
                if (three) {
                    square(next, right - side, cell.centerY(), side);
                    right -= side;
                }
                square(play, right - side, cell.centerY(), side);
                right -= side;
                if (three) {
                    square(previous, right - side, cell.centerY(), side);
                    right -= side;
                }
                title.set(cell.left + words, cell.top, Math.max(cell.left + words, right - gap), cell.bottom);
                break;
            }
            case MEDIA_COVER: {
                float side = Math.max(0f, Math.min(cell.width(), cell.height()) - 2f * pad);
                cover.set(cell.centerX() - side / 2f, cell.centerY() - side / 2f, cell.centerX() + side / 2f,
                    cell.centerY() + side / 2f);
                break;
            }
            case MEDIA_COVER_TITLE:
            case MEDIA_CARD:
            case MEDIA_FULL: {
                // The cover stands as tall as the item wherever the words keep their least room.
                float kept = (form == DockItemForm.Form.MEDIA_COVER_TITLE ? LEAST_TITLE_DP : LEAST_CARD_DP) * density;
                float side = Math.max(0f, Math.min(cell.height() - 2f * pad,
                    Math.max(cell.width() * COVER_SHARE, cell.width() - 2f * pad - gap - kept)));
                cover.set(cell.left + pad, cell.centerY() - side / 2f, cell.left + pad + side,
                    cell.centerY() + side / 2f);
                float left = cover.right + gap;
                float right = cell.right - pad;
                float width = Math.max(0f, right - left);
                boolean card = form != DockItemForm.Form.MEDIA_COVER_TITLE;
                boolean full = form == DockItemForm.Form.MEDIA_FULL;
                // The column's lines over its buttons, the whole stack centred on the cover.
                float words = valuePx + (card ? captionPx : 0f) + (full ? gap + PROGRESS_DP * density : 0f);
                float room = cell.height() - 2f * pad - words - gap;
                float side3 = Math.min(Math.min(most, room), card ? width / 3f : width);
                boolean buttons = side3 >= least;
                float stack = words + (buttons ? gap + side3 : 0f);
                float y = cell.centerY() - stack / 2f;
                title.set(left, y, right, y + valuePx);
                y += valuePx;
                if (card) {
                    artist.set(left, y, right, y + captionPx);
                    y += captionPx;
                }
                if (full) {
                    y += gap;
                    progress.set(left, y, right, y + PROGRESS_DP * density);
                    y = progress.bottom;
                }
                if (!buttons) break;
                y += gap;
                float centre = y + side3 / 2f;
                if (card) {
                    square(previous, left, centre, side3);
                    square(play, left + side3, centre, side3);
                    square(next, left + 2f * side3, centre, side3);
                } else {
                    square(play, left, centre, side3);
                }
                break;
            }
            default:
                break;
        }
    }

    /** What a tap at {@code (x, y)} does, after {@link #place}. */
    @NonNull
    Target targetAt(float x, float y) {
        if (previous.contains(x, y)) return Target.PREVIOUS;
        if (play.contains(x, y)) return Target.PLAY;
        if (next.contains(x, y)) return Target.NEXT;
        return Target.ELSEWHERE;
    }

    private static void square(@NonNull RectF out, float left, float centreY, float side) {
        out.set(left, centreY - side / 2f, left + side, centreY + side / 2f);
    }
}
