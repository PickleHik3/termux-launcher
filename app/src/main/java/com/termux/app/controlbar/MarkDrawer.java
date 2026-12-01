package com.termux.app.controlbar;

import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RectF;
import android.graphics.Typeface;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.core.graphics.ColorUtils;

/**
 * Draws Home's numbered page segments in the control bar; a Workspace's window pips are
 * {@link WindowPipDrawer}'s.
 */
final class MarkDrawer {
    @NonNull private final BarDrawKit mKit;
    @NonNull private final Paint mFill;
    @NonNull private final RectF mScratch;
    /** The page numbers' paint, and the numbers as text, made as the page count grows. */
    @NonNull private final Paint mDigit = new Paint(Paint.ANTI_ALIAS_FLAG);
    @NonNull private final Paint.FontMetrics mMetrics = new Paint.FontMetrics();
    @NonNull private String[] mLabels = new String[0];
    private float mWidest;
    private int mWidestPages = -1;
    private float mWidestSize;
    @Nullable private Typeface mWidestFace;
    /** Scratch for the segments' track and fill, reused every frame. */
    @NonNull private final float[] mEdges = new float[4];

    MarkDrawer(@NonNull BarDrawKit kit) {
        mKit = kit;
        mFill = kit.fill;
        mScratch = kit.scratch;
        mDigit.setTextAlign(Paint.Align.CENTER);
        mDigit.setTypeface(kit.segmentFace);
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

    /** A Home page segment's width when there are {@code pages} of them: for the widest number. */
    float segmentCellPx(int pages) {
        float size = mKit.sp(BarType.SEGMENT_SP);
        Typeface face = mDigit.getTypeface();
        // Measured with the segment paint once per page count, size or face, never per frame.
        if (pages != mWidestPages || size != mWidestSize || face != mWidestFace) {
            mDigit.setTextSize(size);
            float widest = 0f;
            for (int i = 0; i < pages; i++) widest = Math.max(widest, mDigit.measureText(label(i)));
            mWidest = widest;
            mWidestPages = pages;
            mWidestSize = size;
            mWidestFace = face;
        }
        return PageSegments.cellPx(mWidest, mKit.density);
    }

    /**
     * Home's page numbers, from the strip the view placed: from {@code stripLeft} along the row, in
     * the band from {@code topRowTop} to {@code topRowBottom}. A Workspace's marks are its window
     * pips ({@link WindowPipDrawer}).
     */
    void drawMarks(@NonNull Canvas canvas, @NonNull ControlBarRows rows, @NonNull MarkStrip strip,
                   float stripLeft, float topRowTop, float topRowBottom) {
        float centre = (topRowTop + topRowBottom) / 2f;
        drawTrack(canvas, rows, strip, stripLeft, centre, topRowBottom - topRowTop);
        for (int i = 0; i < strip.count(); i++) {
            if (rows.marks.get(i).kind != null) continue;
            drawSegment(canvas, i, stripLeft + strip.cellStart(i), stripLeft + strip.cellEnd(i), centre,
                topRowBottom - topRowTop, rows.marks.get(i).lit);
        }
    }

    /**
     * The Home pages' track: one long capsule of the capsule glass behind every page number, drawn
     * once under the segments (Home's marks are its page numbers, so they stand together).
     */
    private void drawTrack(@NonNull Canvas canvas, @NonNull ControlBarRows rows,
                           @NonNull MarkStrip strip, float stripLeft, float centre, float rowHeight) {
        int first = -1;
        int last = -1;
        for (int i = 0; i < strip.count(); i++) {
            if (rows.marks.get(i).kind != null) continue;
            if (first < 0) first = i;
            last = i;
        }
        if (first < 0) return;
        float height = PageSegments.heightPx(rowHeight, mKit.density);
        PageSegments.track(stripLeft + strip.cellStart(first), stripLeft + strip.cellEnd(last),
            PageSegments.top(centre, height), height, mEdges);
        mScratch.set(mEdges[0], mEdges[1], mEdges[2], mEdges[3]);
        mKit.capsule.draw(canvas, mScratch, height / 2f, mKit.capsuleBacking, mKit.ink,
            CapsuleLook.Role.TOOLS);
    }

    /**
     * A Home page's number in its cell on the track: the page in front over a filled pill
     * ({@link PageSegments#LIT_FILL} of the ink) inside the track, the others' numbers at
     * {@link PageSegments#IDLE_INK} of the ink. Single line; shrunk only when the strip narrows
     * the cell below the number.
     */
    private void drawSegment(@NonNull Canvas canvas, int index, float l, float r, float centre,
                             float rowHeight, boolean lit) {
        float height = PageSegments.heightPx(rowHeight, mKit.density);
        float top = PageSegments.top(centre, height);
        if (lit) {
            PageSegments.litFill(l, r, top, height, mKit.density, mEdges);
            mScratch.set(mEdges[0], mEdges[1], mEdges[2], mEdges[3]);
            float radius = mScratch.height() / 2f;
            mFill.setColor(ColorUtils.setAlphaComponent(mKit.ink,
                Math.round(255f * PageSegments.LIT_FILL)));
            canvas.drawRoundRect(mScratch, radius, radius, mFill);
        }
        String text = label(index);
        float size = mKit.sp(BarType.SEGMENT_SP);
        mDigit.setTextSize(size);
        mDigit.setTextSize(size * PageSegments.labelScale(mDigit.measureText(text), r - l, mKit.density));
        mDigit.setColor(lit ? mKit.ink
            : ColorUtils.setAlphaComponent(mKit.ink, Math.round(255f * PageSegments.IDLE_INK)));
        mDigit.getFontMetrics(mMetrics);
        canvas.drawText(text, (l + r) / 2f, top + height / 2f - (mMetrics.ascent + mMetrics.descent) / 2f,
            mDigit);
    }
}
