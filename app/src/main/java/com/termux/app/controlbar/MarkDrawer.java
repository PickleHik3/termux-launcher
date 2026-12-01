package com.termux.app.controlbar;

import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RectF;
import android.graphics.Typeface;
import android.graphics.drawable.Drawable;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.core.graphics.ColorUtils;

import com.termux.app.tiling.WindowKind;

import java.util.Map;

/**
 * Draws the window marks in the control bar: a Workspace's bays as miniatures in their real shape
 * (ADR 0048), the focused window's pane lit, or Home's numbered page segments.
 */
final class MarkDrawer {
    static final float MARK_HEIGHT_DP = 36f;
    static final float MARK_ICON_DP = 17f;
    static final float MARK_CORNER_DP = 12f;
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
    @NonNull private final Map<WindowKind, Drawable> mKindIcons;
    @NonNull private final ToolDrawer mTools;
    /** Scratch for the segments' track and fill, reused every frame. */
    @NonNull private final float[] mEdges = new float[4];

    MarkDrawer(@NonNull BarDrawKit kit, @NonNull Map<WindowKind, Drawable> kindIcons,
               @NonNull ToolDrawer tools) {
        mKit = kit;
        mFill = kit.fill;
        mScratch = kit.scratch;
        mKindIcons = kindIcons;
        mTools = tools;
        mDigit.setTextAlign(Paint.Align.CENTER);
        mDigit.setTypeface(kit.segmentFace);
    }

    private float dp(float value) {
        return mKit.dp(value);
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

    /** The room inside a miniature's outline round its panes, and between two panes, in dp. */
    static final float MINIATURE_INSET_DP = 2f;
    static final float MINIATURE_CORNER_DP = 4f;

    /**
     * {@code rows}' bays as a strip of miniatures {@code acrossPx} across it, {@code gapPx} apart,
     * in {@code lengthPx}: along a row, or down the rail when {@code rail} ({@link MarkStrip#bays}).
     */
    @NonNull
    static MarkStrip bayStrip(@NonNull ControlBarRows rows, float acrossPx, float gapPx, float lengthPx,
                              boolean rail) {
        float[] aspects = rows.bayAspects == null ? new float[0] : rows.bayAspects;
        int n = rows.marks.size();
        int[] bayOf = new int[n];
        float[] panes = new float[n * 4];
        int lit = -1;
        for (int i = 0; i < n; i++) {
            ControlBarRows.Mark mark = rows.marks.get(i);
            bayOf[i] = mark.bay;
            float[] pane = mark.pane == null ? new float[] {0f, 0f, 1f, 1f} : mark.pane;
            System.arraycopy(pane, 0, panes, i * 4, 4);
            if (mark.lit) lit = i;
        }
        return MarkStrip.bays(bayOf, panes, aspects, lit, acrossPx, gapPx, lengthPx, rail);
    }

    /** A miniature's breadth across a strip whose band is {@code bandPx} across: the design's, or the band. */
    static float miniatureAcrossPx(float bandPx, float density) {
        return Math.max(0f, Math.min(ControlBarView.MINIATURE_HEIGHT_DP * density, bandPx));
    }

    /** Sets the scratch rect from a span along the strip and one across it. */
    private void setScratch(boolean rail, float alongFrom, float acrossFrom, float alongTo, float acrossTo) {
        if (rail) mScratch.set(acrossFrom, alongFrom, acrossTo, alongTo);
        else mScratch.set(alongFrom, acrossFrom, alongTo, acrossTo);
    }

    /**
     * A Workspace's miniatures: each bay's outline, each window's pane in it, the focused one in the
     * accent, the carried one stronger, a minimised one dim. Drawn from the strip the view placed,
     * along a row or down the rail.
     */
    private void drawBays(@NonNull Canvas canvas, @NonNull ControlBarRows rows, @NonNull MarkStrip strip,
                          float stripStart, float bandFrom, float bandTo, boolean rail, long carried) {
        float centre = (bandFrom + bandTo) / 2f;
        float breadth = miniatureAcrossPx(bandTo - bandFrom, mKit.density);
        float from = centre - breadth / 2f;
        float inset = dp(MINIATURE_INSET_DP);
        float corner = dp(MINIATURE_CORNER_DP);
        mFill.setStyle(Paint.Style.STROKE);
        mFill.setStrokeWidth(dp(1f));
        mFill.setColor(ColorUtils.setAlphaComponent(mKit.ink, 64));
        for (int b = 0; b < strip.bayCount(); b++) {
            setScratch(rail, stripStart + strip.bayStart(b), from, stripStart + strip.bayEnd(b), from + breadth);
            canvas.drawRoundRect(mScratch, corner, corner, mFill);
        }
        mFill.setStyle(Paint.Style.FILL);
        for (int i = 0; i < strip.count(); i++) {
            ControlBarRows.Mark mark = rows.marks.get(i);
            setScratch(rail, stripStart + strip.cellStart(i) + inset, from + strip.acrossStart(i) * breadth + inset,
                stripStart + strip.cellEnd(i) - inset, from + strip.acrossEnd(i) * breadth - inset);
            if (mScratch.width() <= 0f || mScratch.height() <= 0f) continue;
            int ink;
            if (mark.target == carried) ink = ColorUtils.setAlphaComponent(mKit.accent, 230);
            else if (mark.lit) ink = mKit.accent;
            else ink = ColorUtils.setAlphaComponent(mKit.ink, 77);
            if (mark.dim) ink = ColorUtils.setAlphaComponent(ink, 40);
            mFill.setColor(ink);
            float r2 = Math.min(corner - inset / 2f, Math.min(mScratch.width(), mScratch.height()) / 2f);
            canvas.drawRoundRect(mScratch, r2, r2, mFill);
        }
    }

    /**
     * The marks, from the strip the view placed: from {@code stripLeft} along it, in the band from
     * {@code topRowTop} to {@code topRowBottom} across it; down the rail ({@code rail}) the strip
     * runs in y and the band is in x (a Workspace's marks; Home's page numbers stay on a row).
     * {@code carried} is the held mark's window, or -1.
     */
    void drawMarks(@NonNull Canvas canvas, @NonNull ControlBarRows rows, @NonNull MarkStrip strip,
                   float stripLeft, float topRowTop, float topRowBottom, boolean rail, long carried) {
        if (strip.isBays()) {
            drawBays(canvas, rows, strip, stripLeft, topRowTop, topRowBottom, rail, carried);
            return;
        }
        float centre = (topRowTop + topRowBottom) / 2f;
        float markHeight = Math.min(dp(MARK_HEIGHT_DP), topRowBottom - topRowTop);
        drawTrack(canvas, rows, strip, stripLeft, centre, topRowBottom - topRowTop);
        for (int i = 0; i < strip.count(); i++) {
            ControlBarRows.Mark mark = rows.marks.get(i);
            float l = stripLeft + strip.cellStart(i);
            float r = stripLeft + strip.cellEnd(i);
            if (mark.kind == null) {
                drawSegment(canvas, i, l, r, centre, topRowBottom - topRowTop, mark.lit);
                continue;
            }
            setScratch(rail, l, centre - markHeight / 2f, r, centre + markHeight / 2f);
            if (mark.lit || mark.target == carried) {
                // The carried mark wears the accent as the lit one does, a little stronger.
                mFill.setColor(ColorUtils.setAlphaComponent(mKit.accent, mark.target == carried ? 110 : 61));
                canvas.drawRoundRect(mScratch, dp(MARK_CORNER_DP), dp(MARK_CORNER_DP), mFill);
            }
            // The mark's foot: a short bar, the accent when lit.
            float footInset = Math.min(dp(10f), mScratch.width() / 3f);
            mFill.setColor(mark.lit ? mKit.accent : ColorUtils.setAlphaComponent(mKit.ink, 51));
            canvas.drawRoundRect(mScratch.left + footInset, mScratch.bottom - dp(6f),
                mScratch.right - footInset, mScratch.bottom - dp(3f), dp(2f), dp(2f), mFill);
            // A minimised window's mark is dimmed; a tap on it shows the window again.
            int ink = mark.lit ? mKit.accent : ColorUtils.setAlphaComponent(mKit.ink, 170);
            if (mark.dim) ink = ColorUtils.setAlphaComponent(ink, 80);
            mTools.drawIcon(canvas, mKindIcons.get(mark.kind), mScratch,
                Math.min(dp(MARK_ICON_DP), mScratch.width() - dp(4f)), ink);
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
