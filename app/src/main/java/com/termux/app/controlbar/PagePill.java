package com.termux.app.controlbar;

import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RectF;
import android.graphics.Typeface;
import android.graphics.drawable.Drawable;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.core.graphics.ColorUtils;

/**
 * Draws a pages pill (#485, board "Home"): one capsule track behind every pip, the accent thumb
 * where {@link PillThumb} stands it now, and each pip's label (a number, or an icon such as the
 * Assistant's sparkle) in the idle ink, turning to the ink on the accent as the thumb covers it.
 *
 * <p>The cells come from the {@link MarkStrip} the view placed, the heights from
 * {@link PageSegments}; the caller owns the thumb and its clock and asks for frames while
 * {@link PillThumb#movingAt} holds. Nothing here allocates per frame or lays anything out.
 */
final class PagePill {

    /** A pip's label: its text, or its icon where the text is null. */
    interface Labels {
        @Nullable String text(int pip);

        @Nullable Drawable icon(int pip);
    }

    /** An icon label's size, in dp: the numbers' cap height and a little. */
    static final float ICON_DP = 15f;

    @NonNull private final BarDrawKit mKit;
    @NonNull private final ToolDrawer mTools;
    @NonNull private final Paint mDigit = new Paint(Paint.ANTI_ALIAS_FLAG);
    /** The digits' widths, kept with what they came from: a glide's frame measures none. */
    @NonNull private final FittedWords.Measure mDigitMeasure = new FittedWords.Measure(mDigit);
    @NonNull private final Paint mThumbPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    @NonNull private final Paint.FontMetrics mMetrics = new Paint.FontMetrics();
    @NonNull private final RectF mRect = new RectF();
    @NonNull private final float[] mEdges = new float[4];
    @NonNull private final float[] mFit = new float[4];
    @NonNull private final float[] mAlong = new float[2];
    /** The widest number measured, and what it was measured for. */
    private float mWidest;
    private int mWidestNumbers = -1;
    private float mWidestSize;
    @Nullable private Typeface mWidestFace;

    PagePill(@NonNull BarDrawKit kit, @NonNull ToolDrawer tools) {
        mKit = kit;
        mTools = tools;
        mDigit.setTextAlign(Paint.Align.CENTER);
        mDigit.setTypeface(kit.segmentFace);
        mThumbPaint.setStyle(Paint.Style.FILL);
    }

    /**
     * A pip's width when the pill holds the numbers 1 to {@code numbers}: for the widest of them,
     * measured once per count, size or face, never per frame.
     */
    float cellPx(int numbers, @NonNull Labels labels) {
        float size = mKit.sp(BarType.SEGMENT_SP);
        Typeface face = mDigit.getTypeface();
        if (numbers != mWidestNumbers || size != mWidestSize || face != mWidestFace) {
            mDigit.setTextSize(size);
            float widest = 0f;
            for (int i = 0; i < numbers; i++) {
                String text = labels.text(i);
                if (text != null) widest = Math.max(widest, mDigitMeasure.width(text, mDigit.getTextSize(), mDigit.getTypeface()));
            }
            mWidest = widest;
            mWidestNumbers = numbers;
            mWidestSize = size;
            mWidestFace = face;
        }
        return PageSegments.cellPx(mWidest, mKit.density);
    }

    /**
     * The pill along {@code strip} from {@code stripLeft}, centred on {@code centre} in a row
     * {@code rowHeight} tall: the track, the thumb at {@code now} and every pip's label.
     */
    void draw(@NonNull Canvas canvas, @NonNull MarkStrip strip, float stripLeft, float centre,
              float rowHeight, @NonNull PillThumb thumb, long now, @NonNull Labels labels) {
        draw(canvas, strip, stripLeft, centre, rowHeight, thumb, now, labels, true, 1f);
    }

    /**
     * {@link #draw(Canvas, MarkStrip, float, float, float, PillThumb, long, Labels)}; without
     * {@code chrome} the track and the thumb are left to the caller (the dock's move between Home
     * and a Workspace draws one pill and one thumb for both, {@link PlaceMorph}) and the lit pip's
     * label takes {@code litInk} (0..1) of the ink on the accent.
     */
    void draw(@NonNull Canvas canvas, @NonNull MarkStrip strip, float stripLeft, float centre,
              float rowHeight, @NonNull PillThumb thumb, long now, @NonNull Labels labels,
              boolean chrome, float litInk) {
        int count = strip.count();
        if (count <= 0) return;
        float height = PageSegments.heightPx(rowHeight, mKit.density);
        float top = PageSegments.top(centre, height);
        PageSegments.track(stripLeft + strip.cellStart(0), stripLeft + strip.cellEnd(count - 1), top,
            height, mEdges);
        if (chrome) {
            mRect.set(mEdges[0], mEdges[1], mEdges[2], mEdges[3]);
            mKit.capsule.draw(canvas, mRect, height / 2f, mKit.capsuleBacking, mKit.ink, CapsuleLook.Role.TOOLS);
            drawThumb(canvas, strip, stripLeft, top, height, thumb.leavingSlot(), thumb.leavingAlphaAt(now));
            drawThumb(canvas, strip, stripLeft, top, height, thumb.slotAt(now), thumb.arrivingAlphaAt(now));
        }

        int idle = ColorUtils.setAlphaComponent(mKit.ink, Math.round(255f * PageSegments.IDLE_INK));
        int onAccent = PillThumb.inkOnAccent(mKit.accent);
        float size = mKit.sp(BarType.SEGMENT_SP);
        for (int i = 0; i < count; i++) {
            float l = stripLeft + strip.cellStart(i);
            float r = stripLeft + strip.cellEnd(i);
            float cover = chrome ? thumb.coverAt(i, now) : (i == thumb.lit() ? litInk : 0f);
            int ink = PillThumb.blend(idle, onAccent, cover);
            String text = labels.text(i);
            if (text == null) {
                mRect.set(l, top, r, top + height);
                mTools.drawIcon(canvas, labels.icon(i), mRect, iconPx(r - l, height, mKit.density), ink);
                continue;
            }
            mDigit.setTextSize(size);
            mDigit.setTextSize(size * PageSegments.labelScale(mDigitMeasure.width(text, mDigit.getTextSize(), mDigit.getTypeface()), r - l, mKit.density));
            mDigit.setColor(ink);
            mDigit.getFontMetrics(mMetrics);
            canvas.drawText(text, (l + r) / 2f, top + height / 2f - (mMetrics.ascent + mMetrics.descent) / 2f,
                mDigit);
        }
    }

    /**
     * An icon label's size in a cell {@code cellPx} wide and {@code heightPx} tall: {@link #ICON_DP},
     * held inside the thumb's fill ({@link PageSegments#litFill}) where that is smaller.
     */
    float iconPx(float cellPx, float heightPx, float density) {
        float[] fill = mFit;
        PageSegments.litFill(0f, cellPx, 0f, heightPx, density, fill);
        return Math.max(0f, Math.min(ICON_DP * density, Math.min(fill[2] - fill[0], fill[3] - fill[1])));
    }

    /** The thumb at {@code slot} along the strip at {@code alpha} of the accent; none at 0. */
    private void drawThumb(@NonNull Canvas canvas, @NonNull MarkStrip strip, float stripLeft, float top,
                           float height, float slot, float alpha) {
        if (!(alpha > 0f) || slot < 0f) return;
        PillThumb.edges(strip, slot, mAlong);
        PageSegments.litFill(stripLeft + mAlong[0], stripLeft + mAlong[1], top, height, mKit.density, mEdges);
        mRect.set(mEdges[0], mEdges[1], mEdges[2], mEdges[3]);
        float radius = mRect.height() / 2f;
        mThumbPaint.setColor(ColorUtils.setAlphaComponent(mKit.accent,
            Math.round((mKit.accent >>> 24) * Math.min(1f, alpha))));
        canvas.drawRoundRect(mRect, radius, radius, mThumbPaint);
    }
}
