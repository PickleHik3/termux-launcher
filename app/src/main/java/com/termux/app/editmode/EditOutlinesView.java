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
    /** The Wallpaper chip: 26dp tall at least; where the labels stand is EditOutlines.placeLabels'. */
    private static final float CHIP_HEIGHT_DP = 26f;
    private static final float CHIP_PAD_DP = 10f;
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
    /** The selection ring: the stage light ink, so it reads on the miniature in every theme. */
    private final int mRing;
    private boolean mChipDown;
    /** The system bar's height over the overlay: the chip stands under it. */
    private int mTopInset;

    EditOutlinesView(@NonNull Context context, int accent, @NonNull Runnable onWallpaperChip) {
        super(context);
        mDensity = context.getResources().getDisplayMetrics().density;
        mAccent = accent;
        mRing = com.termux.app.surfaces.EditSurfaceLook.stageLook(context).ink;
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
        placeLabels();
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

    /** The widgets' boxes no label covers: {left, top, right, bottom} each, {@code count} of them. */
    void setAvoid(@NonNull float[] boxes, int count) {
        boolean same = count == mAvoidCount;
        for (int i = 0; same && i < 4 * count; i++) same = boxes[i] == mAvoid[i];
        if (same) return;
        if (mAvoid.length < 4 * count) mAvoid = new float[4 * count];
        System.arraycopy(boxes, 0, mAvoid, 0, 4 * count);
        mAvoidCount = count;
        placeLabels();
        invalidate();
    }

    @NonNull private float[] mAvoid = new float[0];
    private int mAvoidCount;

    /** Whether ({@code x}, {@code y}) is on the Wallpaper chip as placed. */
    boolean hitsChip(float x, float y) {
        return !mChip.isEmpty() && mChip.contains(x, y);
    }

    /** Takes {@code outlines}; places and redraws the labels only when they differ from the ones drawn. */
    void setOutlines(@NonNull List<EditOutlines.Outline> outlines) {
        if (same(outlines, mOutlines)) return;
        mOutlines = outlines;
        measureLabels();
        invalidate();
    }

    @Override
    protected void onSizeChanged(int width, int height, int oldWidth, int oldHeight) {
        super.onSizeChanged(width, height, oldWidth, oldHeight);
        measureLabels();
    }

    /** Each outline's label as drawn, cut to its outline ({@link #measureLabels}). */
    @NonNull private String[] mShown = new String[0];
    /** Each label's pill {width, height}, from its words and the font scale. */
    @NonNull private float[] mSizes = new float[0];
    /** Each label's pill as placed, {left, top, right, bottom} per outline; NaN left for none. */
    @NonNull private float[] mLabelBoxes = new float[0];

    /**
     * Cuts each label to its outline and sizes its pill, once per change of the outlines or the
     * view's size, then places them: onDraw measures and allocates nothing.
     */
    private void measureLabels() {
        List<EditOutlines.Outline> outlines = mOutlines;
        float d = mDensity;
        float scaled = getResources().getDisplayMetrics().scaledDensity;
        int n = outlines.size();
        if (mShown.length != n) {
            mShown = new String[n];
            mSizes = new float[2 * n];
            mLabelBoxes = new float[4 * n];
        }
        for (int i = 0; i < n; i++) {
            EditOutlines.Outline outline = outlines.get(i);
            boolean chip = outline.labelAt == EditOutlines.LabelAt.CHIP;
            mText.setTextSize((chip ? CHIP_SP : LABEL_SP) * scaled);
            float padX = (chip ? CHIP_PAD_DP : PILL_PAD_X_DP) * d;
            float room = Math.max(0f, outline.box.width() - 2f * EditOutlines.INSIDE_LEFT_DP * d - 2f * padX);
            String shown = ellipsize(outline.label, labelRoom(room, outline.label, getWidth() - 2f * padX,
                outline.surface == EditOutlines.Surface.WINDOW));
            mShown[i] = shown;
            if (shown.isEmpty()) {
                mSizes[2 * i] = 0f;
                mSizes[2 * i + 1] = 0f;
                continue;
            }
            mText.getFontMetrics(mMetrics);
            mSizes[2 * i] = mText.measureText(shown) + 2f * padX;
            mSizes[2 * i + 1] = pillHeight(mMetrics.descent - mMetrics.ascent, chip, d);
        }
        placeLabels();
    }

    /**
     * A pill's height: the text and its padding, one line at any font scale; the Wallpaper chip is
     * never shorter than its 26dp.
     */
    static float pillHeight(float textHeight, boolean chip, float density) {
        float fit = textHeight + 2f * PILL_PAD_Y_DP * density;
        return chip ? Math.max(CHIP_HEIGHT_DP * density, fit) : fit;
    }

    /** Places the labels ({@link EditOutlines#placeLabels}) and the chip's tap target with them. */
    private void placeLabels() {
        mChip.setEmpty();
        if (mLabelBoxes.length < 4 * mOutlines.size()) return;
        EditOutlines.placeLabels(mOutlines, mSizes, mAvoid, mAvoidCount, getWidth(), getHeight(),
            mTopInset, mDensity, mLabelBoxes);
        for (int i = 0; i < mOutlines.size(); i++) {
            if (mOutlines.get(i).labelAt != EditOutlines.LabelAt.CHIP || Float.isNaN(mLabelBoxes[4 * i])) continue;
            mChip.set(mLabelBoxes[4 * i], mLabelBoxes[4 * i + 1], mLabelBoxes[4 * i + 2], mLabelBoxes[4 * i + 3]);
        }
    }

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

    /** Each label's pill as placed, {left, top, right, bottom} per outline (NaN left: none), for tests. */
    @NonNull
    float[] labelBoxes() {
        return mLabelBoxes;
    }

    /** Whether {@code outline}'s line would cover the thing its card edits: a lit window's rim. */
    static boolean hidesItsRim(@NonNull EditOutlines.Outline outline) {
        return outline.lit && outline.surface == EditOutlines.Surface.WINDOW;
    }

    @Override
    protected void onDraw(@NonNull Canvas canvas) {
        float d = mDensity;
        for (int i = 0; i < mOutlines.size() && i < mShown.length; i++) {
            EditOutlines.Outline outline = mOutlines.get(i);
            // A window whose card is open shows its own rim (the card changes its colour and
            // corners): a ring on that edge would cover it, seen on a device at the miniature's size.
            if (hidesItsRim(outline)) continue;
            float stroke = (outline.lit ? LIT_STROKE_DP : DASH_STROKE_DP) * d;
            mLine.setStrokeWidth(stroke);
            mLine.setPathEffect(outline.lit ? null : mDash);
            mLine.setColor(outline.lit ? mRing : withAlpha(mInk,
                outline.surface == EditOutlines.Surface.WALLPAPER ? FRAME_ALPHA : DASH_ALPHA));
            float half = stroke / 2f;
            mScratch.set(outline.box.left + half, outline.box.top + half,
                outline.box.right - half, outline.box.bottom - half);
            float radius = Math.max(0f, Math.min(outline.radiusPx,
                Math.min(mScratch.width(), mScratch.height()) / 2f));
            canvas.drawRoundRect(mScratch, radius, radius, mLine);
        }
        // The pills over every outline, each where placeLabels put it.
        for (int i = 0; i < mOutlines.size() && i < mShown.length; i++) {
            if (mShown[i].isEmpty() || Float.isNaN(mLabelBoxes[4 * i])) continue;
            drawLabel(canvas, mOutlines.get(i), mShown[i], i);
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
        int at = 4 * index;
        mScratch.set(mLabelBoxes[at], mLabelBoxes[at + 1], mLabelBoxes[at + 2], mLabelBoxes[at + 3]);
        float height = mScratch.height();
        mPill.setColor(chip && outline.lit ? mAccent : withAlpha(mSurface, PILL_ALPHA));
        canvas.drawRoundRect(mScratch, height / 2f, height / 2f, mPill);
        if (chip) {
            mLine.setPathEffect(null);
            mLine.setStrokeWidth(d);
            mLine.setColor(withAlpha(mInk, CHIP_RIM_ALPHA));
            canvas.drawRoundRect(mScratch, height / 2f, height / 2f, mLine);
        }
        canvas.drawText(text, mScratch.left + padX,
            mScratch.top + (height - textHeight) / 2f - metrics.ascent, mText);
    }

    /**
     * The room a label has before it is cut: its outline's, or for a one-word tag the whole view's
     * ({@code viewRoom}, 0 or less while the view is not laid out: no limit), so a word that fits
     * on screen is never cut ("Do...").
     */
    static float labelRoom(float outlineRoom, @NonNull String label, float viewRoom) {
        return labelRoom(outlineRoom, label, viewRoom, false);
    }

    /**
     * As above; a {@code pane} (a window's name, which may have to stand inside it) never goes
     * past its own width, so the inside spot can always hold the pill.
     */
    static float labelRoom(float outlineRoom, @NonNull String label, float viewRoom, boolean pane) {
        if (pane || label.indexOf(' ') >= 0) return outlineRoom;
        return Math.max(outlineRoom, viewRoom > 0f ? viewRoom : Float.MAX_VALUE);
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
