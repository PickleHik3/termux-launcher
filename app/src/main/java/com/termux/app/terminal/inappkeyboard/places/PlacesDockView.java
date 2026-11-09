package com.termux.app.terminal.inappkeyboard.places;

import android.animation.ValueAnimator;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Rect;
import android.graphics.RectF;
import android.graphics.Typeface;
import android.graphics.drawable.Drawable;
import android.os.Bundle;
import android.text.TextPaint;
import android.text.TextUtils;
import android.view.MotionEvent;
import android.view.View;
import androidx.core.view.accessibility.AccessibilityNodeInfoCompat;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.core.content.ContextCompat;
import androidx.core.graphics.ColorUtils;
import androidx.customview.widget.ExploreByTouchHelper;

import com.termux.R;
import com.termux.shared.termux.extrakeys.PlaceSwitchGlyph;
import com.termux.shared.termux.font.NerdFontSpans;

import java.util.ArrayList;
import java.util.List;

/**
 * The places dock: a glass panel standing over the keyboard's letter rows, just above the space
 * row. The view itself is as big as the keyboard and transparent outside the panel, so a touch
 * anywhere on the keys closes the dock without typing; the panel holds four place columns, each a
 * glyph at the bottom with that place's windows stacked above it ({@link PlacesDockModel}).
 *
 * <p>The finger that held the space bar keeps the touch and hands it over through
 * {@link #handoffMove} and {@link #handoffUp}; a finger that lands here afterwards is the dock's
 * own. Under a finger a cell glows in its place's colour, lifts about 12% and a small name label
 * stands above the finger. Nothing animates at rest: the lift is one short animator per change
 * of cell, and instant with reduced motion.
 */
public final class PlacesDockView extends View {

    /** What the dock tells its controller. */
    public interface Listener {
        /** The finger moved onto a cell, or off every cell (null). */
        void onCellEntered(@Nullable PlacesDockModel.Cell cell);

        /** A finger was released over a cell. */
        void onCellChosen(@NonNull PlacesDockModel.Cell cell);

        /** A touch landed outside the panel. */
        void onDismissRequested();
    }

    /** The colours the dock is painted in, resolved by the host from the keyboard's own glass. */
    public static final class Palette {
        /** The keyboard's glass; the panel is this at {@link #PANEL_ALPHA}. */
        public final int glass;
        public final int ink;
        /** The four place colours, {@link PlacesDockModel.Place} order. */
        @NonNull public final int[] placeColors;

        public Palette(int glass, int ink, @NonNull int[] placeColors) {
            this.glass = glass;
            this.ink = ink;
            this.placeColors = placeColors;
        }
    }

    /** The panel's glass over blurred keys, and over keys that cannot be blurred (before API 31). */
    static final int FROSTED_ALPHA = 0x99;
    static final int UNBLURRED_ALPHA = 0xF6;
    static final float LIFT = 1.12f;
    static final long LIFT_MS = 110L;
    private static final float CELL_HEIGHT_DP = 44f;
    private static final float PAD_DP = 8f;
    private static final float CORNER_DP = 20f;
    private static final float GLYPH_SP = 22f;
    private static final float TEXT_SP = 12f;
    private static final float LABEL_SP = 12f;

    private final Palette mPalette;
    private final boolean mReducedMotion;
    @NonNull private final Listener mListener;
    @NonNull private final com.termux.app.GlassRimDrawable mRim;
    private final android.graphics.Path mClip = new android.graphics.Path();
    /** The keys, blurred once into a node and drawn clipped to the panel; null when not frosted. */
    @Nullable private View mBackdropSource;
    @Nullable private android.graphics.RenderNode mBackdrop;
    private boolean mBackdropDirty = true;
    private boolean mBackdropBlurred;
    private final float mDensity;
    private final Paint mPanelPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint mFillPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint mStrokePaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final TextPaint mTextPaint = new TextPaint(Paint.ANTI_ALIAS_FLAG);
    private final TextPaint mGlyphPaint = new TextPaint(Paint.ANTI_ALIAS_FLAG);
    private final TextPaint mLabelPaint = new TextPaint(Paint.ANTI_ALIAS_FLAG);
    private final RectF mPanel = new RectF();
    private final RectF mRect = new RectF();
    private final Rect mIconBounds = new Rect();
    @Nullable private final Drawable mAssistantIcon;

    @Nullable private PlacesDockModel mModel;
    @Nullable private PlacesDockLayout mLayout;
    /** The model's cells flattened once, in column order, glyph first: virtual view ids. */
    private final List<PlacesDockModel.Cell> mCells = new ArrayList<>();
    /** The text each cell draws, ellipsized once per layout. */
    private final List<String> mTexts = new ArrayList<>();

    private final int mCellHeightPx;
    private final int mPadPx;
    private int mSpaceTop;

    @Nullable private PlacesDockModel.Cell mHot;
    private float mHotX;
    private float mHotY;
    /** 0..1, how far the hot cell has lifted. */
    private float mLift;
    @Nullable private ValueAnimator mLiftAnimator;
    /** Set once a touch of the dock's own was dismissed or handled, so the rest of it is ignored. */
    private boolean mOwnTouchActive;
    private boolean mOwnTouchIgnored;
    @Nullable private final ExploreByTouchHelper mAccessibility;

    /**
     * @param frosted whether the keys under the panel are blurred, so the panel can let them
     *                through as colour; otherwise it is nearly opaque and they never read as text.
     */
    public PlacesDockView(@NonNull Context context, @NonNull Palette palette,
                          boolean reducedMotion, boolean frosted, @NonNull Listener listener) {
        super(context);
        mPalette = palette;
        mReducedMotion = reducedMotion;
        mListener = listener;
        mDensity = context.getResources().getDisplayMetrics().density;
        mCellHeightPx = Math.round(CELL_HEIGHT_DP * mDensity);
        mPadPx = Math.round(PAD_DP * mDensity);
        setClickable(true);
        setFocusable(false);
        setWillNotDraw(false);
        setContentDescription(context.getString(R.string.places_dock_title));

        mPanelPaint.setColor(ColorUtils.setAlphaComponent(palette.glass,
            frosted ? FROSTED_ALPHA : UNBLURRED_ALPHA));
        mRim = new com.termux.app.GlassRimDrawable(mDensity, CORNER_DP * mDensity);
        mStrokePaint.setStyle(Paint.Style.STROKE);
        mStrokePaint.setStrokeWidth(Math.max(1f, mDensity));
        Typeface symbols = NerdFontSpans.typeface(context);
        mGlyphPaint.setTypeface(symbols);
        mGlyphPaint.setTextSize(GLYPH_SP * mDensity);
        mGlyphPaint.setTextAlign(Paint.Align.CENTER);
        mTextPaint.setTextSize(TEXT_SP * mDensity);
        mTextPaint.setTextAlign(Paint.Align.CENTER);
        mTextPaint.setColor(palette.ink);
        mLabelPaint.setTextSize(LABEL_SP * mDensity);
        mLabelPaint.setTextAlign(Paint.Align.CENTER);
        mLabelPaint.setFakeBoldText(true);
        Drawable icon = ContextCompat.getDrawable(context, R.drawable.ic_wall_assistant);
        mAssistantIcon = icon == null ? null : icon.mutate();

        mAccessibility = new CellAccessibility(this);
        androidx.core.view.ViewCompat.setAccessibilityDelegate(this, mAccessibility);
    }

    /**
     * Frosts the panel with a blurred copy of [keys]: taken when the dock is first drawn and
     * drawn only inside the panel, so the keys outside it, the space row among them, stay sharp.
     * Needs API 31 and a hardware canvas; without them the panel is simply near-opaque.
     */
    public void setBackdropSource(@Nullable View keys) {
        mBackdropSource = keys;
        mBackdropDirty = true;
        invalidate();
    }

    /** The keys changed under the dock: the copy is taken again at the next draw. */
    public void invalidateBackdrop() {
        mBackdropDirty = true;
        invalidate();
    }

    /** True when the backdrop was drawn, so the panel's fill may be translucent. */
    private boolean drawBackdrop(@NonNull Canvas canvas, float corner) {
        View keys = mBackdropSource;
        if (keys == null || android.os.Build.VERSION.SDK_INT < android.os.Build.VERSION_CODES.S
            || !canvas.isHardwareAccelerated() || keys.getWidth() <= 0 || keys.getHeight() <= 0)
            return false;
        if (mBackdrop == null) mBackdrop = new android.graphics.RenderNode("placesDockBackdrop");
        android.graphics.RenderNode node = mBackdrop;
        if (mBackdropDirty || node.getWidth() != keys.getWidth()
            || node.getHeight() != keys.getHeight()) {
            mBackdropDirty = false;
            node.setPosition(0, 0, keys.getWidth(), keys.getHeight());
            float radius = 14f * mDensity;
            // False when the node cannot take the effect: an unblurred copy would put the letters
            // back, so then the panel stays the near-opaque one.
            mBackdropBlurred = node.setRenderEffect(android.graphics.RenderEffect.createBlurEffect(
                radius, radius, android.graphics.Shader.TileMode.CLAMP));
            Canvas rec = node.beginRecording(keys.getWidth(), keys.getHeight());
            try {
                keys.draw(rec);
            } finally {
                node.endRecording();
            }
        }
        if (!mBackdropBlurred || !node.hasDisplayList()) return false;
        int save = canvas.save();
        mClip.rewind();
        mClip.addRoundRect(mPanel, corner, corner, android.graphics.Path.Direction.CW);
        canvas.clipPath(mClip);
        // The copy is blurred, so its keys are mostly transparent smears and the real keys under
        // the panel would show through the gaps as letters: an opaque base of the glass first.
        mFillPaint.setColor(ColorUtils.setAlphaComponent(mPalette.glass, 255));
        canvas.drawRect(mPanel, mFillPaint);
        canvas.drawRenderNode(node);
        canvas.restoreToCount(save);
        return true;
    }

    /** The cell height in px: what the controller sizes the panel's capacity by. */
    public int cellHeightPx() {
        return mCellHeightPx;
    }

    public int paddingPx() {
        return mPadPx;
    }

    /**
     * The row above which the panel stands: the top of the space row, in this view's pixels. The
     * panel's bottom is a pad above it and its top a pad below the view's top.
     */
    public void setSpaceTop(int spaceTopPx) {
        if (mSpaceTop == spaceTopPx) return;
        mSpaceTop = spaceTopPx;
        relayout();
    }

    /** The height of the panel for a view whose space row stands at {@code spaceTopPx}. */
    public static int panelHeight(int spaceTopPx, int padPx) {
        return Math.max(0, spaceTopPx - 2 * padPx);
    }

    public void setModel(@NonNull PlacesDockModel model) {
        mModel = model;
        mCells.clear();
        for (PlacesDockModel.Column column : model.columns()) {
            mCells.add(column.glyph);
            mCells.addAll(column.cells);
        }
        mHot = null;
        mLift = 0f;
        mBackdropDirty = true;
        relayout();
        if (mAccessibility != null) mAccessibility.invalidateRoot();
    }

    @Nullable
    public PlacesDockModel.Cell hotCell() {
        return mHot;
    }

    @Override protected void onSizeChanged(int w, int h, int oldw, int oldh) {
        super.onSizeChanged(w, h, oldw, oldh);
        relayout();
    }

    private void relayout() {
        int w = getWidth();
        if (w <= 0 || mModel == null) return;
        int panelH = panelHeight(mSpaceTop, mPadPx);
        mPanel.set(mPadPx, mPadPx, w - mPadPx, mPadPx + panelH);
        mRim.setBounds(Math.round(mPanel.left), Math.round(mPanel.top),
            Math.round(mPanel.right), Math.round(mPanel.bottom));
        mLayout = new PlacesDockLayout(mPanel.width(), panelH, mCellHeightPx, mPadPx);
        mTexts.clear();
        float room = mLayout.columnWidth() - 2f * mPadPx / 2f;
        for (PlacesDockModel.Cell cell : mCells) {
            mTexts.add(cell.kind == PlacesDockModel.CellKind.PLACE ? glyphOf(cell)
                : TextUtils.ellipsize(cell.label, mTextPaint, room,
                    TextUtils.TruncateAt.END).toString());
        }
        invalidate();
    }

    /** The panel's width in this view's pixels, for the controller's capacity maths. */
    public int panelHeightPx() {
        return panelHeight(mSpaceTop, mPadPx);
    }

    // ---- drawing --------------------------------------------------------------------------

    @Override protected void onDraw(@NonNull Canvas canvas) {
        PlacesDockModel model = mModel;
        PlacesDockLayout layout = mLayout;
        if (model == null || layout == null) return;
        float corner = CORNER_DP * mDensity;
        boolean frostedNow = drawBackdrop(canvas, corner);
        mPanelPaint.setColor(ColorUtils.setAlphaComponent(mPalette.glass,
            frostedNow ? FROSTED_ALPHA : UNBLURRED_ALPHA));
        canvas.drawRoundRect(mPanel, corner, corner, mPanelPaint);
        // The keyboard's own lit-glass edge, not a flat stroke.
        mRim.draw(canvas);

        canvas.save();
        canvas.translate(mPanel.left, mPanel.top);
        for (int i = 0; i < mCells.size(); i++) {
            PlacesDockModel.Cell cell = mCells.get(i);
            if (cell == mHot) continue;
            drawCell(canvas, layout, model, cell, i, 0f);
        }
        // The cell under the finger goes last, so its lift and glow stand over its neighbours.
        if (mHot != null) {
            int i = mCells.indexOf(mHot);
            if (i >= 0) drawCell(canvas, layout, model, mHot, i, mLift);
        }
        canvas.restore();

        if (mHot != null) drawLabel(canvas, mHot);
    }

    private void cellRect(PlacesDockLayout layout, PlacesDockModel model,
                          PlacesDockModel.Cell cell, RectF out) {
        int column = PlacesDockLayout.columnOf(cell);
        int row = PlacesDockLayout.rowOf(model, cell);
        float left = layout.left(column);
        float top = layout.top(row);
        out.set(left, top, left + layout.columnWidth(), top + layout.cellHeight());
    }

    private void drawCell(Canvas canvas, PlacesDockLayout layout, PlacesDockModel model,
                          PlacesDockModel.Cell cell, int index, float lift) {
        cellRect(layout, model, cell, mRect);
        int color = mPalette.placeColors[cell.place.ordinal()];
        float cx = mRect.centerX();
        float cy = mRect.centerY();
        canvas.save();
        if (lift > 0f) {
            float s = 1f + (LIFT - 1f) * lift;
            canvas.scale(s, s, cx, cy);
            drawGlow(canvas, mRect, color, lift);
        }
        switch (cell.kind) {
            case PLACE:
                drawGlyph(canvas, cell, color, cx, cy);
                if (cell.current) drawUnderline(canvas, mRect, color);
                break;
            case START_DISPLAY:
                mTextPaint.setColor(color);
                drawCentredText(canvas, mTexts.get(index), cx, cy);
                break;
            case OVERFLOW:
                mTextPaint.setColor(ColorUtils.setAlphaComponent(mPalette.ink, 200));
                drawCentredText(canvas, mTexts.get(index), cx, cy);
                break;
            default:
                mTextPaint.setColor(cell.current ? color : mPalette.ink);
                drawCentredText(canvas, mTexts.get(index), cx, cy);
                if (cell.current) drawUnderline(canvas, mRect, color);
                break;
        }
        canvas.restore();
    }

    private void drawGlyph(Canvas canvas, PlacesDockModel.Cell cell, int color, float cx,
                           float cy) {
        int alpha = cell.dimmed ? 70 : cell.current ? 255 : PlaceSwitchGlyph.UNFOCUSED_ALPHA;
        int tint = ColorUtils.setAlphaComponent(color, alpha);
        if (cell.place == PlacesDockModel.Place.ASSISTANT) {
            if (mAssistantIcon == null) return;
            int half = Math.round(GLYPH_SP * mDensity * 0.5f);
            mIconBounds.set(Math.round(cx) - half, Math.round(cy) - half,
                Math.round(cx) + half, Math.round(cy) + half);
            mAssistantIcon.setBounds(mIconBounds);
            mAssistantIcon.setTint(tint);
            mAssistantIcon.draw(canvas);
            return;
        }
        mGlyphPaint.setColor(tint);
        Paint.FontMetrics fm = mGlyphPaint.getFontMetrics();
        canvas.drawText(glyphOf(cell), cx, cy - (fm.ascent + fm.descent) / 2f, mGlyphPaint);
    }

    private void drawCentredText(Canvas canvas, String text, float cx, float cy) {
        Paint.FontMetrics fm = mTextPaint.getFontMetrics();
        canvas.drawText(text, cx, cy - (fm.ascent + fm.descent) / 2f, mTextPaint);
    }

    private void drawUnderline(Canvas canvas, RectF rect, int color) {
        float w = Math.min(rect.width() * 0.5f, 28f * mDensity);
        float y = rect.bottom - 5f * mDensity;
        mFillPaint.setColor(color);
        float h = 2f * mDensity;
        canvas.drawRoundRect(rect.centerX() - w / 2f, y, rect.centerX() + w / 2f, y + h, h, h,
            mFillPaint);
    }

    /** The place's colour spreading out from the cell: a few rings fading outward. */
    private void drawGlow(Canvas canvas, RectF rect, int color, float amount) {
        float radius = 10f * mDensity;
        float corner = 14f * mDensity;
        for (int ring = 3; ring >= 0; ring--) {
            float grow = radius * ring / 3f;
            int alpha = Math.round((ring == 0 ? 52 : 14) * amount);
            mFillPaint.setColor(ColorUtils.setAlphaComponent(color, alpha));
            canvas.drawRoundRect(rect.left - grow, rect.top - grow, rect.right + grow,
                rect.bottom + grow, corner + grow, corner + grow, mFillPaint);
        }
        mStrokePaint.setColor(ColorUtils.setAlphaComponent(color, Math.round(160 * amount)));
        canvas.drawRoundRect(rect, corner, corner, mStrokePaint);
    }

    /** The small name above the finger, kept inside the view. */
    private void drawLabel(Canvas canvas, PlacesDockModel.Cell cell) {
        String text = cell.label;
        float padH = 10f * mDensity;
        float padV = 6f * mDensity;
        float maxText = getWidth() - 2f * mPadPx - 2f * padH;
        String shown = TextUtils.ellipsize(text, mLabelPaint, Math.max(0f, maxText),
            TextUtils.TruncateAt.END).toString();
        float w = mLabelPaint.measureText(shown) + 2f * padH;
        Paint.FontMetrics fm = mLabelPaint.getFontMetrics();
        float h = fm.descent - fm.ascent + 2f * padV;
        float x = Math.max(mPadPx + w / 2f, Math.min(getWidth() - mPadPx - w / 2f, mHotX));
        float bottom = Math.max(h, mHotY - 48f * mDensity);
        mRect.set(x - w / 2f, bottom - h, x + w / 2f, bottom);
        int color = mPalette.placeColors[cell.place.ordinal()];
        mFillPaint.setColor(ColorUtils.setAlphaComponent(mPalette.glass, 245));
        canvas.drawRoundRect(mRect, h / 2f, h / 2f, mFillPaint);
        mStrokePaint.setColor(ColorUtils.setAlphaComponent(color, 200));
        canvas.drawRoundRect(mRect, h / 2f, h / 2f, mStrokePaint);
        mLabelPaint.setColor(color);
        canvas.drawText(shown, mRect.centerX(), mRect.centerY() - (fm.ascent + fm.descent) / 2f,
            mLabelPaint);
    }

    @NonNull
    static String glyphOf(@NonNull PlacesDockModel.Cell cell) {
        switch (cell.place) {
            case HOME: return "";
            case TERMINAL: return "";
            case DISPLAY: return "";
            default: return "";
        }
    }

    // ---- the handed-over finger ------------------------------------------------------------

    /** The finger that held the space bar moved: {@code x}, {@code y} in this view's pixels. */
    public void handoffMove(float x, float y) {
        track(x, y);
    }

    /**
     * That finger came up. A release over a cell chooses it; anywhere else the dock stays open
     * for taps.
     */
    public void handoffUp(float x, float y) {
        PlacesDockModel.Cell cell = cellAtView(x, y);
        setHot(null, x, y);
        if (cell != null) mListener.onCellChosen(cell);
    }

    /** The system took the touch away: nothing is chosen. */
    public void handoffCancel() {
        setHot(null, mHotX, mHotY);
    }

    private void track(float x, float y) {
        setHot(cellAtView(x, y), x, y);
    }

    private void setHot(@Nullable PlacesDockModel.Cell cell, float x, float y) {
        mHotX = x;
        mHotY = y;
        if (cell == mHot) {
            if (cell != null) invalidate();
            return;
        }
        mHot = cell;
        mListener.onCellEntered(cell);
        liftTo(cell == null ? 0f : 1f);
        invalidate();
    }

    @Nullable
    private PlacesDockModel.Cell cellAtView(float x, float y) {
        PlacesDockLayout layout = mLayout;
        PlacesDockModel model = mModel;
        if (layout == null || model == null) return null;
        return layout.cellAt(model, x - mPanel.left, y - mPanel.top);
    }

    private void liftTo(float target) {
        if (mLiftAnimator != null) mLiftAnimator.cancel();
        if (mReducedMotion || !isAttachedToWindow()) {
            mLift = target;
            return;
        }
        ValueAnimator animator = ValueAnimator.ofFloat(mLift, target);
        animator.setDuration(LIFT_MS);
        animator.addUpdateListener(a -> {
            mLift = (Float) a.getAnimatedValue();
            invalidate();
        });
        mLiftAnimator = animator;
        animator.start();
    }

    @Override protected void onDetachedFromWindow() {
        super.onDetachedFromWindow();
        if (mLiftAnimator != null) mLiftAnimator.cancel();
    }

    // ---- the dock's own touches -------------------------------------------------------------

    @Override public boolean onTouchEvent(@NonNull MotionEvent event) {
        switch (event.getActionMasked()) {
            case MotionEvent.ACTION_DOWN: {
                mOwnTouchIgnored = false;
                if (!mPanel.contains(event.getX(), event.getY())) {
                    // A tap on the keys, or anywhere outside the panel: the dock closes and the
                    // key under it is never pressed, because this view took the touch.
                    mOwnTouchIgnored = true;
                    mListener.onDismissRequested();
                    return true;
                }
                mOwnTouchActive = true;
                track(event.getX(), event.getY());
                return true;
            }
            case MotionEvent.ACTION_MOVE:
                if (mOwnTouchActive && !mOwnTouchIgnored) track(event.getX(), event.getY());
                return true;
            case MotionEvent.ACTION_UP:
                if (mOwnTouchActive && !mOwnTouchIgnored) handoffUp(event.getX(), event.getY());
                mOwnTouchActive = false;
                return true;
            case MotionEvent.ACTION_CANCEL:
                if (mOwnTouchActive) handoffCancel();
                mOwnTouchActive = false;
                return true;
            default:
                return true;
        }
    }

    // ---- TalkBack ---------------------------------------------------------------------------

    @Override public boolean dispatchHoverEvent(@NonNull MotionEvent event) {
        if (mAccessibility != null && mAccessibility.dispatchHoverEvent(event)) return true;
        return super.dispatchHoverEvent(event);
    }

    /** Every cell a focusable button with its name; activating one chooses it. */
    private final class CellAccessibility extends ExploreByTouchHelper {
        CellAccessibility(@NonNull View host) {
            super(host);
        }

        @Override protected int getVirtualViewAt(float x, float y) {
            PlacesDockModel.Cell cell = cellAtView(x, y);
            return cell == null ? INVALID_ID : mCells.indexOf(cell);
        }

        @Override protected void getVisibleVirtualViews(@NonNull List<Integer> ids) {
            for (int i = 0; i < mCells.size(); i++) ids.add(i);
        }

        @Override protected void onPopulateNodeForVirtualView(int id,
                @NonNull AccessibilityNodeInfoCompat info) {
            PlacesDockModel model = mModel;
            PlacesDockLayout layout = mLayout;
            if (model == null || layout == null || id < 0 || id >= mCells.size()) {
                info.setContentDescription("");
                info.setBoundsInParent(new Rect(0, 0, 1, 1));
                return;
            }
            PlacesDockModel.Cell cell = mCells.get(id);
            cellRect(layout, model, cell, mRect);
            Rect bounds = new Rect(Math.round(mRect.left + mPanel.left),
                Math.round(mRect.top + mPanel.top), Math.round(mRect.right + mPanel.left),
                Math.round(mRect.bottom + mPanel.top));
            info.setBoundsInParent(bounds);
            info.setClassName("android.widget.Button");
            info.setContentDescription(describe(cell));
            info.addAction(AccessibilityNodeInfoCompat.ACTION_CLICK);
            info.setClickable(true);
            info.setSelected(cell.current);
        }

        @Override protected boolean onPerformActionForVirtualView(int id, int action,
                @Nullable Bundle arguments) {
            if (action != AccessibilityNodeInfoCompat.ACTION_CLICK || id < 0 || id >= mCells.size())
                return false;
            mListener.onCellChosen(mCells.get(id));
            return true;
        }
    }

    @NonNull
    private String describe(@NonNull PlacesDockModel.Cell cell) {
        if (cell.kind == PlacesDockModel.CellKind.OVERFLOW)
            return getContext().getString(R.string.places_dock_more, cell.overflowCount);
        if (cell.dimmed) return getContext().getString(R.string.places_dock_add, cell.label);
        if (cell.current) return getContext().getString(R.string.places_dock_current, cell.label);
        return cell.label;
    }
}
