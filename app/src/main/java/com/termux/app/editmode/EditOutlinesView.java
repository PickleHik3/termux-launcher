package com.termux.app.editmode;

import android.annotation.SuppressLint;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.DashPathEffect;
import android.graphics.Paint;
import android.graphics.RectF;
import android.graphics.Typeface;
import android.view.MotionEvent;
import android.view.View;

import androidx.annotation.NonNull;

import java.util.ArrayList;
import java.util.List;

/**
 * Draws {@link EditOutlines} over the live scene: dashed outlines in white, the open card's solid
 * in the accent, each with its label in a small dark pill (the prototype's {@code .eo}). It takes
 * no touch but the Wallpaper chip's, which opens the Wallpaper card. Its outlines are set only when
 * they change; nothing here runs per frame.
 */
@SuppressLint("ViewConstructor")
final class EditOutlinesView extends View {

    /**
     * The prototype's dashed line: 1.5dp in the scheme's on-surface ink at 55 % (the screen's
     * frame at 35 %), so it reads in the light theme too (review P3-2).
     */
    private static final float DASH_STROKE_DP = 1.5f;
    private static final float DASH_ON_DP = 5f;
    private static final float DASH_OFF_DP = 4f;
    private static final int DASH_ALPHA = 0x8C;
    private static final int FRAME_ALPHA = 0x59;
    private static final float LIT_STROKE_DP = 2f;
    /** The label pill: 10sp semi-bold in the on-surface ink on the scheme's surface at 72 %. */
    private static final float LABEL_SP = 10f;
    private static final float CHIP_SP = 11f;
    private static final int PILL_ALPHA = 0xB8;
    private static final float PILL_PAD_X_DP = 7f;
    private static final float PILL_PAD_Y_DP = 2f;
    /** An inside label's place from its outline's top-left; an edge label's from its outline's left. */
    private static final float INSIDE_LEFT_DP = 8f;
    private static final float INSIDE_TOP_DP = 5f;
    /** The air between two labels that would have overlapped, one beside the other. */
    private static final float LABEL_GAP_DP = 6f;
    private static final float EDGE_LEFT_DP = 14f;
    /** The Wallpaper chip: 26dp tall, 30dp from the top and 12dp from the right of the screen. */
    private static final float CHIP_HEIGHT_DP = 26f;
    private static final float CHIP_TOP_DP = 30f;
    private static final float CHIP_RIGHT_DP = 12f;
    private static final float CHIP_PAD_DP = 10f;
    /** The chip's gap under the system bar. */
    private static final float CHIP_UNDER_BAR_DP = 6f;
    private static final int CHIP_RIM_ALPHA = 0x33;

    private final float mDensity;
    @NonNull private final Runnable mOnWallpaperChip;
    @NonNull private final Paint mLine = new Paint(Paint.ANTI_ALIAS_FLAG);
    @NonNull private final Paint mPill = new Paint(Paint.ANTI_ALIAS_FLAG);
    @NonNull private final Paint mText = new Paint(Paint.ANTI_ALIAS_FLAG);
    @NonNull private final DashPathEffect mDash;
    @NonNull private final RectF mScratch = new RectF();
    @NonNull private final RectF mChip = new RectF();
    @NonNull private final Paint.FontMetrics mMetrics = new Paint.FontMetrics();
    /** The scheme's ink and surface, read once: the dashes, the labels and their pills. */
    private final int mInk;
    private final int mSurface;
    @NonNull private List<EditOutlines.Outline> mOutlines = new ArrayList<>();
    private int mAccent;
    private boolean mChipDown;
    /** The system bar's height over the overlay: the chip stands under it. */
    private int mTopInset;

    EditOutlinesView(@NonNull Context context, int accent, @NonNull Runnable onWallpaperChip) {
        super(context);
        mDensity = context.getResources().getDisplayMetrics().density;
        mAccent = accent;
        mInk = com.google.android.material.color.MaterialColors.getColor(context,
            com.google.android.material.R.attr.colorOnSurface, 0xFFFFFFFF);
        mSurface = com.google.android.material.color.MaterialColors.getColor(context,
            com.google.android.material.R.attr.colorSurface, 0xFF0A0E16);
        mOnWallpaperChip = onWallpaperChip;
        mDash = new DashPathEffect(new float[] {DASH_ON_DP * mDensity, DASH_OFF_DP * mDensity}, 0f);
        mLine.setStyle(Paint.Style.STROKE);
        mPill.setStyle(Paint.Style.FILL);
        mText.setColor(mInk);
        mText.setTypeface(Typeface.create(Typeface.DEFAULT, Typeface.BOLD));
        setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
        setWillNotDraw(false);
    }

    /** The system bar's height at the overlay's top; the Wallpaper chip stands clear of it. */
    void setTopInset(int px) {
        if (px == mTopInset) return;
        mTopInset = px;
        invalidate();
    }

    /**
     * The window's real top room, read from the root insets (status bar and cutout) when the
     * overlay joins the window: the insets dispatched to the overlay can be consumed above it.
     */
    @Override
    protected void onAttachedToWindow() {
        super.onAttachedToWindow();
        androidx.core.view.WindowInsetsCompat root =
            androidx.core.view.ViewCompat.getRootWindowInsets(this);
        if (root != null) setTopInset(topRoom(root));
    }

    /** The status bar's and the cutout's height at the window's top. */
    static int topRoom(@NonNull androidx.core.view.WindowInsetsCompat insets) {
        return insets.getInsets(androidx.core.view.WindowInsetsCompat.Type.systemBars()
            | androidx.core.view.WindowInsetsCompat.Type.displayCutout()).top;
    }

    /** The Wallpaper chip's top: never above its resting place, always {@code gap} below the bar. */
    static float chipTop(float restingTop, float topInset, float gap) {
        return Math.max(restingTop, topInset + gap);
    }

    /**
     * The Wallpaper chip's left: at its resting place at the right, or, where that would sit on a
     * widget, to the left of that widget's edge ({@code gap} clear), until nothing is under it.
     * {@code avoid} holds {left, top, right, bottom} per widget in this view's px. The resting place
     * when no free spot lies right of {@code minLeft} (the chip then still takes its own taps, see
     * {@link #hitsChip}). Allocates nothing.
     */
    static float chipLeft(float width, float height, float top, float restingRight, float[] avoid,
                          int count, float gap, float minLeft) {
        float resting = restingRight - width;
        float left = resting;
        for (int moves = 0; moves <= count; moves++) {
            int hit = -1;
            for (int i = 0; i < count; i++) {
                int at = 4 * i;
                if (left < avoid[at + 2] && avoid[at] < left + width
                    && top < avoid[at + 3] && avoid[at + 1] < top + height) {
                    hit = at;
                    break;
                }
            }
            if (hit < 0) return left;
            left = avoid[hit] - gap - width;
            if (left < minLeft) return resting;
        }
        return resting;
    }

    /** The widgets' boxes the chip keeps clear of: {left, top, right, bottom} each, {@code count} of them. */
    void setAvoid(@NonNull float[] boxes, int count) {
        boolean same = count == mAvoidCount;
        for (int i = 0; same && i < 4 * count; i++) same = boxes[i] == mAvoid[i];
        if (same) return;
        if (mAvoid.length < 4 * count) mAvoid = new float[4 * count];
        System.arraycopy(boxes, 0, mAvoid, 0, 4 * count);
        mAvoidCount = count;
        invalidate();
    }

    @NonNull private float[] mAvoid = new float[0];
    private int mAvoidCount;

    /** Whether ({@code x}, {@code y}) is on the Wallpaper chip as last drawn. */
    boolean hitsChip(float x, float y) {
        return !mChip.isEmpty() && mChip.contains(x, y);
    }

    /** Takes {@code outlines}; redraws only when they differ from the ones drawn. */
    void setOutlines(@NonNull List<EditOutlines.Outline> outlines) {
        if (same(outlines, mOutlines)) return;
        mOutlines = outlines;
        // The labels are cut to their outlines here, once per change: onDraw allocates nothing.
        float d = mDensity;
        float scaled = getResources().getDisplayMetrics().scaledDensity;
        mShown = new String[outlines.size()];
        mLabelBoxes = new float[4 * outlines.size()];
        for (int i = 0; i < outlines.size(); i++) {
            EditOutlines.Outline outline = outlines.get(i);
            boolean chip = outline.labelAt == EditOutlines.LabelAt.CHIP;
            mText.setTextSize((chip ? CHIP_SP : LABEL_SP) * scaled);
            float padX = (chip ? CHIP_PAD_DP : PILL_PAD_X_DP) * d;
            float room = Math.max(0f, outline.box.width() - 2f * INSIDE_LEFT_DP * d - 2f * padX);
            mShown[i] = ellipsize(outline.label,
                labelRoom(room, outline.label, getWidth() - 2f * padX));
        }
        invalidate();
    }

    /** Each outline's label as drawn, cut to its outline ({@link #setOutlines}). */
    @NonNull private String[] mShown = new String[0];
    /** Each label's pill as placed this draw, {left, top, right, bottom} per outline; NaN left for none. */
    @NonNull private float[] mLabelBoxes = new float[0];

    private static boolean same(@NonNull List<EditOutlines.Outline> a, @NonNull List<EditOutlines.Outline> b) {
        if (a.size() != b.size()) return false;
        for (int i = 0; i < a.size(); i++) {
            EditOutlines.Outline x = a.get(i);
            EditOutlines.Outline y = b.get(i);
            if (x.surface != y.surface || !x.box.equals(y.box) || x.radiusPx != y.radiusPx
                || !x.label.equals(y.label) || x.labelAt != y.labelAt || x.lit != y.lit) return false;
        }
        return true;
    }

    /** The outlines drawn now, for tests. */
    @NonNull
    List<EditOutlines.Outline> outlines() {
        return mOutlines;
    }

    @Override
    protected void onDraw(@NonNull Canvas canvas) {
        mChip.setEmpty();
        float d = mDensity;
        for (int i = 0; i < mOutlines.size() && i < mShown.length; i++) {
            EditOutlines.Outline outline = mOutlines.get(i);
            float stroke = (outline.lit ? LIT_STROKE_DP : DASH_STROKE_DP) * d;
            mLine.setStrokeWidth(stroke);
            mLine.setPathEffect(outline.lit ? null : mDash);
            mLine.setColor(outline.lit ? mAccent : withAlpha(mInk,
                outline.surface == EditOutlines.Surface.WALLPAPER ? FRAME_ALPHA : DASH_ALPHA));
            float half = stroke / 2f;
            mScratch.set(outline.box.left + half, outline.box.top + half,
                outline.box.right - half, outline.box.bottom - half);
            float radius = Math.max(0f, Math.min(outline.radiusPx,
                Math.min(mScratch.width(), mScratch.height()) / 2f));
            canvas.drawRoundRect(mScratch, radius, radius, mLine);
            mLabelBoxes[4 * i] = Float.NaN;
            if (!mShown[i].isEmpty()) drawLabel(canvas, outline, mShown[i], i);
        }
    }

    private void drawLabel(@NonNull Canvas canvas, @NonNull EditOutlines.Outline outline,
                           @NonNull String text, int index) {
        float d = mDensity;
        float scaled = getResources().getDisplayMetrics().scaledDensity;
        boolean chip = outline.labelAt == EditOutlines.LabelAt.CHIP;
        mText.setTextSize((chip ? CHIP_SP : LABEL_SP) * scaled);
        Paint.FontMetrics metrics = mMetrics;
        mText.getFontMetrics(metrics);
        float textHeight = metrics.descent - metrics.ascent;
        float padX = (chip ? CHIP_PAD_DP : PILL_PAD_X_DP) * d;
        float height = chip ? CHIP_HEIGHT_DP * d : textHeight + 2f * PILL_PAD_Y_DP * d;
        float width = mText.measureText(text) + 2f * padX;
        float left;
        float top;
        if (chip) {
            top = chipTop(CHIP_TOP_DP * d, mTopInset, CHIP_UNDER_BAR_DP * d);
            left = chipLeft(width, height, top, getWidth() - CHIP_RIGHT_DP * d, mAvoid, mAvoidCount,
                LABEL_GAP_DP * d, 0f);
        } else if (outline.labelAt == EditOutlines.LabelAt.ON_EDGE) {
            left = labelLeft(outline.box.left + EDGE_LEFT_DP * d, width, getWidth(), LABEL_GAP_DP * d);
            top = outline.surface == EditOutlines.Surface.STATUS
                ? statusLabelTop(outline.box.top, outline.box.bottom, height, INSIDE_TOP_DP * d, mTopInset)
                : outline.box.top - height / 2f;
        } else {
            left = outline.box.left + INSIDE_LEFT_DP * d;
            top = insideLabelTop(outline.box.top, height, INSIDE_TOP_DP * d, mTopInset);
        }
        // Two labels never draw over each other: a later one stands beside the earlier on its
        // line, or is left out when the line has no room for it.
        float[] boxes = mLabelBoxes;
        boxes[4 * index] = left;
        boxes[4 * index + 1] = top;
        boxes[4 * index + 2] = left + width;
        boxes[4 * index + 3] = top + height;
        // The Wallpaper chip keeps its place (it takes a tap); the others keep clear of it.
        if (!chip && !placeApart(boxes, index, getWidth(), LABEL_GAP_DP * d)) return;
        left = boxes[4 * index];
        // Standing beside another label never lifts the Status label back under the top inset.
        if (outline.surface == EditOutlines.Surface.STATUS && boxes[4 * index + 1] < mTopInset) {
            boxes[4 * index + 1] = top;
            boxes[4 * index + 3] = top + height;
        }
        top = boxes[4 * index + 1];
        mScratch.set(left, top, left + width, top + height);
        mPill.setColor(chip && outline.lit ? mAccent : withAlpha(mSurface, PILL_ALPHA));
        canvas.drawRoundRect(mScratch, height / 2f, height / 2f, mPill);
        if (chip) {
            mChip.set(mScratch);
            mLine.setPathEffect(null);
            mLine.setStrokeWidth(d);
            mLine.setColor(withAlpha(mInk, CHIP_RIM_ALPHA));
            canvas.drawRoundRect(mScratch, height / 2f, height / 2f, mLine);
        }
        canvas.drawText(text, left + padX, top + (height - textHeight) / 2f - metrics.ascent, mText);
    }

    /**
     * Places label {@code index} of {@code boxes} ({left, top, right, bottom} per label, a NaN left
     * for one not drawn) clear of every label before it: where it overlaps one, it moves to stand
     * {@code gapPx} right of that one, on its line (its top), and is checked again. False, with
     * its left set to NaN, when it would run past {@code rightPx} (the screen's right edge): it is
     * left out. Allocates nothing; called from the draw.
     */
    static boolean placeApart(@NonNull float[] boxes, int index, float rightPx, float gapPx) {
        int at = 4 * index;
        float width = boxes[at + 2] - boxes[at];
        float height = boxes[at + 3] - boxes[at + 1];
        // Each move puts it right of a label it overlapped, so it moves right every time: at most
        // once per earlier label.
        for (int moves = 0; moves <= index; moves++) {
            int hit = -1;
            for (int j = 0; j < index; j++) {
                int other = 4 * j;
                if (Float.isNaN(boxes[other])) continue;
                if (boxes[at] < boxes[other + 2] && boxes[other] < boxes[at + 2]
                    && boxes[at + 1] < boxes[other + 3] && boxes[other + 1] < boxes[at + 3]) {
                    hit = other;
                    break;
                }
            }
            if (hit < 0) return true;
            boxes[at] = boxes[hit + 2] + gapPx;
            boxes[at + 1] = boxes[hit + 1];
            boxes[at + 2] = boxes[at] + width;
            boxes[at + 3] = boxes[at + 1] + height;
            if (boxes[at + 2] > rightPx) break;
        }
        boxes[at] = Float.NaN;
        return false;
    }

    /**
     * Where a Home or window label stands: above the outline's top edge, so it never covers the
     * surface's own first row; where that would run under the status bar, riding the edge.
     */
    static float insideLabelTop(float boxTop, float height, float gap, float topInset) {
        float above = boxTop - gap - height;
        return above >= topInset ? above : boxTop - height / 2f;
    }

    /**
     * Where the status bar's label stands: riding the strip's top edge when the label's upper half
     * fits between {@code topInset} and the edge, else fully inside the strip (never half above it,
     * under the system bar), {@code gap} below the edge or as low as the strip lets it.
     */
    static float statusLabelTop(float boxTop, float boxBottom, float height, float gap, float topInset) {
        float onEdge = boxTop - height / 2f;
        if (onEdge >= topInset) return onEdge;
        return Math.max(boxTop, Math.min(boxTop + gap, boxBottom - height));
    }

    /**
     * The room a label has before it is cut: its outline's, or for a one-word tag the whole view's
     * ({@code viewRoom}, 0 or less while the view is not laid out: no limit), so a word that fits
     * on screen is never cut ("Do...").
     */
    static float labelRoom(float outlineRoom, @NonNull String label, float viewRoom) {
        if (label.indexOf(' ') >= 0) return outlineRoom;
        return Math.max(outlineRoom, viewRoom > 0f ? viewRoom : Float.MAX_VALUE);
    }

    /** A label's left, kept inside the view: {@code gap} from the right edge at most, never left of 0. */
    static float labelLeft(float left, float width, float viewWidth, float gap) {
        if (viewWidth <= 0f) return left;
        return Math.max(0f, Math.min(left, viewWidth - gap - width));
    }

    @NonNull
    private String ellipsize(@NonNull String label, float room) {
        if (mText.measureText(label) <= room) return label;
        int end = mText.breakText(label, true, Math.max(0f, room - mText.measureText("…")), null);
        return end <= 0 ? "" : label.substring(0, end) + "…";
    }

    private static int withAlpha(int colour, int alpha) {
        return (colour & 0x00FFFFFF) | (alpha << 24);
    }

    /** Only the Wallpaper chip takes a touch; everything else reaches the scene under it. */
    @SuppressLint("ClickableViewAccessibility")
    @Override
    public boolean onTouchEvent(@NonNull MotionEvent event) {
        boolean inChip = !mChip.isEmpty() && mChip.contains(event.getX(), event.getY());
        switch (event.getActionMasked()) {
            case MotionEvent.ACTION_DOWN:
                mChipDown = inChip;
                return inChip;
            case MotionEvent.ACTION_UP:
                if (mChipDown && inChip) mOnWallpaperChip.run();
                mChipDown = false;
                return true;
            case MotionEvent.ACTION_CANCEL:
                mChipDown = false;
                return true;
            default:
                return mChipDown;
        }
    }

    /** The Wallpaper chip's rect as last drawn, for tests; empty before a draw. */
    @NonNull
    RectF chipRect() {
        return mChip;
    }

}
