package com.termux.app.controlbar;

import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RectF;
import android.graphics.drawable.Drawable;

import androidx.annotation.NonNull;
import androidx.core.graphics.ColorUtils;

import com.termux.app.tiling.WindowKind;

import java.util.Map;

/** Draws the window marks (and a Home page's dots) in the control bar's top row. */
final class MarkDrawer {
    static final float MARK_HEIGHT_DP = 36f;
    static final float DOT_DP = 7f;
    static final float MARK_ICON_DP = 17f;
    static final float MARK_CORNER_DP = 12f;
    @NonNull private final BarDrawKit mKit;
    @NonNull private final Paint mFill;
    @NonNull private final RectF mScratch;
    @NonNull private final Map<WindowKind, Drawable> mKindIcons;
    @NonNull private final ToolDrawer mTools;

    MarkDrawer(@NonNull BarDrawKit kit, @NonNull Map<WindowKind, Drawable> kindIcons,
               @NonNull ToolDrawer tools) {
        mKit = kit;
        mFill = kit.fill;
        mScratch = kit.scratch;
        mKindIcons = kindIcons;
        mTools = tools;
    }

    private float dp(float value) {
        return mKit.dp(value);
    }

    /** The marks in the top row, from the strip the view placed; {@code carried} is the held mark's window, or -1. */
    void drawMarks(@NonNull Canvas canvas, @NonNull ControlBarRows rows, @NonNull MarkStrip strip,
                   float stripLeft, float topRowTop, float topRowBottom, long carried) {
        float centre = (topRowTop + topRowBottom) / 2f;
        float markHeight = Math.min(dp(MARK_HEIGHT_DP), topRowBottom - topRowTop);
        for (int i = 0; i < strip.count(); i++) {
            ControlBarRows.Mark mark = rows.marks.get(i);
            float l = stripLeft + strip.cellStart(i);
            float r = stripLeft + strip.cellEnd(i);
            if (mark.kind == null) {
                // A Home page's dot.
                mFill.setColor(mark.lit ? mKit.accent : ColorUtils.setAlphaComponent(mKit.ink, 110));
                canvas.drawCircle((l + r) / 2f, centre, dp(DOT_DP) / 2f, mFill);
                continue;
            }
            mScratch.set(l, centre - markHeight / 2f, r, centre + markHeight / 2f);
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
}
