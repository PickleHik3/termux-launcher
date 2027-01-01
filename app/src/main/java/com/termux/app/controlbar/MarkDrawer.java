package com.termux.app.controlbar;

import android.graphics.Canvas;
import android.graphics.RectF;
import android.graphics.drawable.Drawable;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.core.graphics.ColorUtils;

import com.termux.app.tiling.PaneKind;

import java.util.Map;

/**
 * Draws Home's pages pill in the control bar ({@link PagePill}); a Workspace's window pips are
 * {@link WindowPipDrawer}'s.
 */
final class MarkDrawer {
    @NonNull private final BarDrawKit mKit;
    /** The page numbers as text, made as the page count grows. */
    @NonNull private String[] mLabels = new String[0];
    /** Home's pages pill (#485), and its thumb, which the view moves. */
    @NonNull private final PagePill mPill;
    @NonNull private final PillThumb mThumb;
    /** The rows the pill's labels read, set for each draw. */
    @Nullable private ControlBarRows mLabelRows;
    @NonNull private final Map<PaneKind, Drawable> mKindIcons;
    @NonNull private final ToolDrawer mTools;
    /**
     * Home's pips as the pill labels them: the Assistant's sign for the AI page, else the
     * page's number. Before a draw sets the rows, pip {@code i} is number {@code i} + 1.
     */
    @NonNull private final PagePill.Labels mPillLabels = new PagePill.Labels() {
        @Nullable @Override public String text(int pip) {
            ControlBarRows rows = mLabelRows;
            if (rows == null || pip >= rows.marks.size()) return label(pip);
            ControlBarRows.Mark mark = rows.marks.get(pip);
            return mark.isAssistant() ? null : label((int) mark.target);
        }

        @Override public void drawIcon(@NonNull Canvas canvas, @NonNull RectF cell, float size, int idle, int onAccent, float cover, float shown) {
            if (mAssistant != null && mAssistant.draw(canvas, cell, size, idle, onAccent, cover, shown, mNow)) return;
            mTools.drawIcon(canvas, mKindIcons.get(PaneKind.ASSISTANT), cell, size, AssistantMark.ink(idle, onAccent, cover, shown));
        }
    };

    /** What says how the Assistant's job goes; null: its icon stands still. */
    @Nullable private final AssistantMark mAssistant;
    private long mNow;

    MarkDrawer(@NonNull BarDrawKit kit, @NonNull Map<PaneKind, Drawable> kindIcons,
               @NonNull ToolDrawer tools, @NonNull PillThumb thumb, @Nullable AssistantMark assistant) {
        mAssistant = assistant;
        mKit = kit;
        mKindIcons = kindIcons;
        mTools = tools;
        mThumb = thumb;
        mPill = new PagePill(kit);
    }

    /** The Assistant's sign alone in {@code cell}, as big as in Home's pill: a Workspace's way to it, before its windows. */
    void drawAssistant(@NonNull Canvas canvas, @NonNull RectF cell, float bandPx, long now) {
        mNow = now;
        float across = PageSegments.heightPx(bandPx, mKit.density);
        int idle = ColorUtils.setAlphaComponent(mKit.ink, Math.round(255f * PageSegments.IDLE_INK));
        mPillLabels.drawIcon(canvas, cell, mPill.iconPx(across, across, mKit.density), idle, idle, 0f, 1f);
    }

    /** The page number {@code index} + 1 as text. */
    @NonNull
    private String label(int index) {
        if (index >= mLabels.length) {
            String[] grown = new String[Math.max(index + 1, mLabels.length * 2)];
            System.arraycopy(mLabels, 0, grown, 0, mLabels.length);
            for (int i = mLabels.length; i < grown.length; i++) grown[i] = String.valueOf(i + 1);
            mLabels = grown;
        }
        return mLabels[index];
    }

    /** A Home page segment's width when there are {@code pages} numbers: for the widest of them. */
    float segmentCellPx(int pages) {
        mLabelRows = null;
        return mPill.cellPx(pages, mPillLabels);
    }

    /**
     * Home's pages pill, from the strip the view placed: from {@code stripStart} along it, in the
     * band from {@code bandFrom} to {@code bandTo} across it (in x down the {@code rail}); its thumb
     * where it stands at {@code now}. A strip longer than {@code roomPx} is scrolled by
     * {@code scrollPx}. Without {@code chrome} the caller draws the track and the
     * thumb and the lit pip's label takes {@code litInk} of the ink on the accent
     * ({@link PagePill}). A Workspace's marks are its window pips ({@link WindowPipDrawer}).
     */
    void drawMarks(@NonNull Canvas canvas, @NonNull ControlBarRows rows, @NonNull MarkStrip strip,
                   float stripStart, float roomPx, float scrollPx, float bandFrom, float bandTo,
                   boolean rail, long now, boolean chrome, float litInk) {
        mLabelRows = rows;
        mNow = now;
        mPill.draw(canvas, strip, stripStart, roomPx, scrollPx, (bandFrom + bandTo) / 2f, bandTo - bandFrom, rail,
            mThumb, now, mPillLabels, chrome, litInk);
    }
}
