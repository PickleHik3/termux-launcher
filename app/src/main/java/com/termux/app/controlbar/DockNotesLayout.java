package com.termux.app.controlbar;

import android.graphics.RectF;

import androidx.annotation.NonNull;

import java.util.ArrayList;
import java.util.List;

/**
 * Where a Notifications item's parts stand in its cells (spec dock-items-by-size-2026-12-09,
 * "Notifications", and dock-item-sizes-and-forms-2026-12-12): the waiting apps' icons in a row
 * from the item's start, the last slot a "+n" when they do not all fit, or the newest
 * notifications in tight rows, as many as the item is tall. Pure: the drawer draws these rectangles and a
 * tap reads them. Lengths are px; {@code density} is px per dp.
 */
final class DockNotesLayout {

    /** Room at the item's edges, dp. */
    static final float PAD_DP = 3f;
    /** Between two icons, and between a line's icon and its words, dp. */
    static final float GAP_DP = 3f;
    /** An app icon in the row is never larger than this, dp: three to two cells. */
    static final float MOST_ICON_DP = 18f;
    /** A row of the list, dp: tight, and not tied to the Dock's lines. */
    static final float ROW_DP = 22f;
    /** A row's icon, dp. */
    static final float LIST_ICON_DP = 14f;
    /** Room at the start and end of the icon row and of the list's rows, dp. */
    static final float EDGE_DP = 8f;

    /** The apps' icons shown, in order, each a square; the rectangles are kept and reused. */
    @NonNull final List<RectF> icons = new ArrayList<>();
    @NonNull private final List<RectF> mIconPool = new ArrayList<>();
    @NonNull private final List<RectF> mLinePool = new ArrayList<>();
    /** The "+n" slot after them; empty when every app is shown. */
    @NonNull final RectF more = new RectF();
    /** How many apps the "+n" stands for. */
    int moreCount;
    /** The notifications' lines, newest first: each line's whole rectangle, its icon and its words. */
    @NonNull final List<RectF> lines = new ArrayList<>();
    @NonNull final List<RectF> lineIcons = new ArrayList<>();
    @NonNull final List<RectF> lineWords = new ArrayList<>();

    /**
     * Places {@code form} in {@code cell} for {@code apps} waiting apps and {@code notes}
     * notifications. A part the form has not is left empty.
     */
    void place(@NonNull DockItemForm.Form form, @NonNull RectF cell, float density, int apps, int notes) {
        icons.clear();
        more.setEmpty();
        moreCount = 0;
        lines.clear();
        lineIcons.clear();
        lineWords.clear();
        float pad = PAD_DP * density;
        float gap = GAP_DP * density;
        switch (form) {
            case NOTE_APPS: {
                if (apps <= 0) break;
                float side = Math.max(0f, Math.min(cell.height() - 2f * pad, MOST_ICON_DP * density));
                if (side <= 0f) break;
                // From the item's start, as many as fit: the row is the part that takes spare width.
                float edge = EDGE_DP * density;
                float room = cell.width() - 2f * edge;
                int fit = Math.max(1, (int) Math.floor((room + gap) / (side + gap)));
                int shown = apps <= fit ? apps : fit - 1;
                // A cell too narrow for the edges holds its one icon in the middle.
                float left = room < side ? cell.centerX() - side / 2f : cell.left + edge;
                float top = cell.centerY() - side / 2f;
                for (int i = 0; i < shown; i++) {
                    float x = left + i * (side + gap);
                    icons.add(rect(mIconPool, i).set4(x, top, x + side, top + side));
                }
                if (shown < apps) {
                    float x = left + shown * (side + gap);
                    more.set(x, top, x + side, top + side);
                    moreCount = apps - shown;
                }
                break;
            }
            case NOTE_LIST: {
                // Tight rows from the top, as many as the item is tall: not one per Dock line.
                float height = ROW_DP * density;
                int count = Math.min(notes, (int) Math.floor((cell.height() - 2f * pad) / height));
                float side = LIST_ICON_DP * density;
                float edge = EDGE_DP * density;
                float top = cell.top + (cell.height() - Math.max(1, (int) Math.floor((cell.height() - 2f * pad) / height)) * height) / 2f;
                for (int i = 0; i < count; i++) {
                    float y = top + i * height;
                    lines.add(rect(mLinePool, 3 * i).set4(cell.left, y, cell.right, y + height));
                    float iconLeft = cell.left + edge;
                    lineIcons.add(rect(mLinePool, 3 * i + 1).set4(iconLeft, y + (height - side) / 2f, iconLeft + side,
                        y + (height + side) / 2f));
                    lineWords.add(rect(mLinePool, 3 * i + 2).set4(iconLeft + side + 2f * gap, y, cell.right - edge, y + height));
                }
                break;
            }
            default:
                break;
        }
    }

    /** Rectangle {@code index} of {@code pool}, made the first time it is needed. */
    @NonNull
    private static Box rect(@NonNull List<RectF> pool, int index) {
        while (pool.size() <= index) pool.add(new Box());
        return (Box) pool.get(index);
    }

    /** A pooled rectangle whose set hands itself back. */
    static final class Box extends RectF {
        @NonNull
        Box set4(float left, float top, float right, float bottom) {
            set(left, top, right, bottom);
            return this;
        }
    }

    /** The notification line under {@code (x, y)}, newest first, or -1 for none (the item as a whole). */
    int lineAt(float x, float y) {
        for (int i = 0; i < lines.size(); i++) if (lines.get(i).contains(x, y)) return i;
        return -1;
    }
}
