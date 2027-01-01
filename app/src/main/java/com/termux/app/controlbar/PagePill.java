package com.termux.app.controlbar;

import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.graphics.Typeface;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.core.graphics.ColorUtils;

/**
 * Draws a pages pill (#485, board "Home"): one capsule track behind every pip, the accent thumb
 * where {@link PillThumb} stands it now, and each pip's label (a number, or an icon such as the
 * Assistant's sign) in the idle ink, turning to the ink on the accent as the thumb covers it.
 *
 * <p>The cells come from the {@link MarkStrip} the view placed, the heights from
 * {@link PageSegments}; the caller owns the thumb and its clock and asks for frames while
 * {@link PillThumb#movingAt} holds. Nothing here allocates per frame or lays anything out.
 */
final class PagePill {

    /** A pip's label: its text, or an icon where the text is null. */
    interface Labels {
        @Nullable String text(int pip);

        /** Draws the icon {@code size} px in {@code cell}: in {@code idle}, {@code cover} of the way to {@code onAccent}, {@code shown} of it. */
        void drawIcon(@NonNull Canvas canvas, @NonNull RectF cell, float size, int idle, int onAccent, float cover, float shown);
    }

    /** An icon label's size, in dp: the numbers' cap height and a little. */
    static final float ICON_DP = 15f;

    @NonNull private final BarDrawKit mKit;
    @NonNull private final Paint mDigit = new Paint(Paint.ANTI_ALIAS_FLAG);
    /** The digits' widths, kept with what they came from: a glide's frame measures none. */
    @NonNull private final FittedWords.Measure mDigitMeasure = new FittedWords.Measure(mDigit);
    @NonNull private final Paint mThumbPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    @NonNull private final Paint.FontMetrics mMetrics = new Paint.FontMetrics();
    @NonNull private final RectF mRect = new RectF();
    /** The track's outline, which a scrolled row is cut to. */
    @NonNull private final Path mOutline = new Path();
    @NonNull private final float[] mEdges = new float[4];
    @NonNull private final float[] mFit = new float[4];
    @NonNull private final float[] mAlong = new float[2];
    /** The widest number measured, and what it was measured for. */
    private float mWidest;
    private int mWidestNumbers = -1;
    private float mWidestSize;
    @Nullable private Typeface mWidestFace;

    PagePill(@NonNull BarDrawKit kit) {
        mKit = kit;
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

    /** Sets {@link #mRect} from a span along the strip and one across it: x and y on a row, y and x down the rail. */
    private void setRect(boolean rail, float alongFrom, float acrossFrom, float alongTo, float acrossTo) {
        if (rail) mRect.set(acrossFrom, alongFrom, acrossTo, alongTo);
        else mRect.set(alongFrom, acrossFrom, alongTo, acrossTo);
    }

    /**
     * The pill along {@code strip} from {@code stripStart}, centred on {@code centre} in a band
     * {@code bandPx} across: the track, the thumb at {@code now} and every pip's label. Down the
     * rail ({@code rail}) the strip runs in y and the band is in x, the labels still upright.
     * A strip longer than {@code roomPx} shows that much of itself from {@code scrollPx} on, the
     * last label in view dimmed at an end with more past it ({@link PageRowScroll}).
     *
     * <p>Without {@code chrome} the track and the thumb are left to the caller (the dock's move
     * between Home and a Workspace draws one pill and one thumb for both, {@link PlaceMorph}) and
     * the lit pip's label takes {@code litInk} (0..1) of the ink on the accent.</p>
     */
    void draw(@NonNull Canvas canvas, @NonNull MarkStrip strip, float stripStart, float roomPx,
              float scrollPx, float centre, float bandPx, boolean rail, @NonNull PillThumb thumb, long now,
              @NonNull Labels labels, boolean chrome, float litInk) {
        int count = strip.count();
        if (count <= 0) return;
        float height = PageSegments.heightPx(bandPx, mKit.density);
        float top = PageSegments.top(centre, height);
        float length = strip.packedLength();
        mStart = stripStart;
        mEnd = stripStart + Math.min(length, roomPx);
        mOrigin = stripStart - scrollPx;
        mPast = Math.max(0f, length - roomPx) - scrollPx;
        PageSegments.track(mStart, mEnd, top, height, mEdges);
        setRect(rail, mEdges[0], mEdges[1], mEdges[2], mEdges[3]);
        if (chrome) mKit.capsule.draw(canvas, mRect, height / 2f, mKit.capsuleBacking, mKit.ink, CapsuleLook.Role.TOOLS);
        int save = canvas.save();
        if (length > roomPx) {
            mOutline.rewind();
            mOutline.addRoundRect(mRect, height / 2f, height / 2f, Path.Direction.CW);
            canvas.clipPath(mOutline);
        }
        if (chrome) {
            drawThumb(canvas, strip, top, height, rail, thumb.leavingSlot(), thumb.leavingAlphaAt(now));
            drawThumb(canvas, strip, top, height, rail, thumb.slotAt(now), thumb.arrivingAlphaAt(now));
        }

        int idle = ColorUtils.setAlphaComponent(mKit.ink, Math.round(255f * PageSegments.IDLE_INK));
        int onAccent = PillThumb.inkOnAccent(mKit.accent);
        float size = mKit.sp(BarType.SEGMENT_SP);
        for (int i = 0; i < count; i++) {
            setRect(rail, mOrigin + strip.cellStart(i), top, mOrigin + strip.cellEnd(i), top + height);
            float cover = chrome ? thumb.coverAt(i, now) : (i == thumb.lit() ? litInk : 0f);
            // A number dims before an end with more past it; under the thumb it only leaves with it.
            float idleShown = shown(strip.cellCentre(i), PageRowScroll.fadePx(strip.cellWidth()));
            float shown = idleShown + (shown(strip.cellCentre(i), strip.cellWidth() / 2f) - idleShown) * cover;
            if (shown <= 0f) continue;
            String text = labels.text(i);
            if (text == null) {
                labels.drawIcon(canvas, mRect, iconPx(mRect.width(), mRect.height(), mKit.density), idle, onAccent, cover, shown);
                continue;
            }
            int ink = AssistantMark.ink(idle, onAccent, cover, shown);
            mDigit.setTextSize(size);
            mDigit.setTextSize(size * PageSegments.labelScale(mDigitMeasure.width(text, mDigit.getTextSize(), mDigit.getTypeface()), mRect.width(), mKit.density));
            mDigit.setColor(ink);
            mDigit.getFontMetrics(mMetrics);
            canvas.drawText(text, mRect.centerX(), mRect.centerY() - (mMetrics.ascent + mMetrics.descent) / 2f,
                mDigit);
        }
        canvas.restoreToCount(save);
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

    /** Where the row being drawn is shown from and to, where its first cell would start, and what is past its end. */
    private float mStart;
    private float mEnd;
    private float mOrigin;
    private float mPast;

    /** How much shows of what stands with its middle {@code along} the strip, fading over {@code fadePx} ({@link PageRowScroll#shown}). */
    private float shown(float along, float fadePx) {
        return PageRowScroll.shown(mOrigin + along, mStart, mEnd, mStart - mOrigin, mPast, fadePx);
    }

    /** The thumb at {@code slot} along the strip at {@code alpha} of the accent; none at 0. */
    private void drawThumb(@NonNull Canvas canvas, @NonNull MarkStrip strip, float top, float height,
                           boolean rail, float slot, float alpha) {
        if (!(alpha > 0f) || slot < 0f) return;
        PillThumb.edges(strip, slot, mAlong);
        alpha *= shown((mAlong[0] + mAlong[1]) / 2f, (mAlong[1] - mAlong[0]) / 2f);
        PageSegments.litFill(mOrigin + mAlong[0], mOrigin + mAlong[1], top, height, mKit.density, mEdges);
        setRect(rail, mEdges[0], mEdges[1], mEdges[2], mEdges[3]);
        float radius = PlaceMorph.cornerPx(mRect.width(), mRect.height());
        mThumbPaint.setColor(ColorUtils.setAlphaComponent(mKit.accent,
            Math.round((mKit.accent >>> 24) * Math.min(1f, alpha))));
        canvas.drawRoundRect(mRect, radius, radius, mThumbPaint);
    }
}
