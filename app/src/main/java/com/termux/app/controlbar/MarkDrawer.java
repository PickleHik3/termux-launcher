package com.termux.app.controlbar;

import android.graphics.Canvas;
import android.graphics.RectF;
import android.graphics.drawable.Drawable;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.termux.app.tiling.WindowKind;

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
    @NonNull private final Map<WindowKind, Drawable> mKindIcons;
    /** The AI page's pip: the Dot face's mini, 26 x 20 dp (a dot is about 2.3 dp). */
    static final float AI_MARK_W_DP = 26f;
    static final float AI_MARK_H_DP = 20f;
    @NonNull private final AiBarMark mAiMark;
    @NonNull private final RectF mMarkRect = new RectF();
    @NonNull private final ToolDrawer mTools;
    /**
     * Home's pips as the pill labels them: the Assistant's sparkle for the AI page, else the
     * page's number. Before a draw sets the rows, pip {@code i} is number {@code i} + 1.
     */
    @NonNull private final PagePill.Labels mPillLabels = new PagePill.Labels() {
        @Nullable @Override public String text(int pip) {
            ControlBarRows rows = mLabelRows;
            if (rows == null || pip >= rows.marks.size()) return label(pip);
            ControlBarRows.Mark mark = rows.marks.get(pip);
            return mark.isAssistant() ? null : label((int) mark.target);
        }

        @Nullable @Override public Drawable icon(int pip) {
            return mKindIcons.get(WindowKind.ASSISTANT);
        }

        @Override public boolean drawMark(@NonNull Canvas canvas, int pip, @NonNull RectF cell, int ink) {
            ControlBarRows rows = mLabelRows;
            if (rows == null || pip >= rows.marks.size() || !rows.marks.get(pip).isAssistant()) return false;
            // Inside the thumb's fill, which stands TRACK_PAD in from the cell.
            float room = cell.width() - 2f * mKit.dp(PageSegments.TRACK_PAD_DP);
            mAiMark.draw(canvas, cell, Math.min(mKit.dp(AI_MARK_W_DP), room), mKit.dp(AI_MARK_H_DP), ink, mMarkRect, mKit.density);
            return true;
        }
    };

    MarkDrawer(@NonNull BarDrawKit kit, @NonNull Map<WindowKind, Drawable> kindIcons,
               @NonNull ToolDrawer tools, @NonNull PillThumb thumb, @NonNull AiBarMark aiMark) {
        mKit = kit;
        mAiMark = aiMark;
        mKindIcons = kindIcons;
        mTools = tools;
        mThumb = thumb;
        mPill = new PagePill(kit, tools);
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

    /** The first cell's width: the AI page's own where {@code rows} lead with it, else {@code cell}. */
    float firstCellPx(@NonNull ControlBarRows rows, float cell) {
        boolean ai = rows.home && !rows.marks.isEmpty() && rows.marks.get(0).isAssistant();
        return ai ? PageSegments.markCellPx(mKit.dp(AI_MARK_W_DP), mKit.density) : cell;
    }

    /** A Home page segment's width when there are {@code pages} numbers: for the widest of them. */
    float segmentCellPx(int pages) {
        mLabelRows = null;
        return mPill.cellPx(pages, mPillLabels);
    }

    /**
     * Home's pages pill, from the strip the view placed: from {@code stripLeft} along the row, in
     * the band from {@code topRowTop} to {@code topRowBottom}; its thumb where it stands at
     * {@code now}. Without {@code chrome} the caller draws the track and the thumb and the lit
     * pip's label takes {@code litInk} of the ink on the accent ({@link PagePill}). A Workspace's marks are its window pips ({@link WindowPipDrawer}).
     */
    void drawMarks(@NonNull Canvas canvas, @NonNull ControlBarRows rows, @NonNull MarkStrip strip,
                   float stripLeft, float topRowTop, float topRowBottom, long now, boolean chrome,
                   float litInk) {
        float centre = (topRowTop + topRowBottom) / 2f;
        mLabelRows = rows;
        mPill.draw(canvas, strip, stripLeft, centre, topRowBottom - topRowTop, mThumb, now, mPillLabels,
            chrome, litInk);
    }
}
