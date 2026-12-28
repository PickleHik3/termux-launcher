package com.termux.app.controlbar;

import android.annotation.SuppressLint;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Path;
import android.graphics.drawable.Drawable;
import android.view.MotionEvent;
import android.view.View;
import android.view.accessibility.AccessibilityNodeInfo;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.termux.R;

/**
 * The keyboard's peek card (spec "The tiling wall", The keyboard): with the keyboard down on a
 * Workspace, its top border peeks from the screen's bottom edge: a {@link KeyboardHandle#BAND_DP}
 * band above Android's navigation, and the keyboard's glass running on below it, under the gesture
 * pill or the button bar, to the edge (its foot). The keyboard's mark ({@link KeyboardMark}) stands
 * on it, halfway between its top and what Android draws. A tap on the band or the mark shows the
 * keyboard, a pull up on the band brings it out under the finger ({@link KeyboardHandleTouch}); a
 * swipe from the foot is Android's.
 *
 * <p>While the keyboard moves the card draws only the rows the keyboard does not: its band while it
 * owns the strip (the keyboard's glass is cut under it, {@link KeyboardHandle#glassCutPx}), and its
 * foot below the keyboard's drawn bottom ({@link KeyboardHandle#peekFootDrawnPx}), and the corners
 * the keyboard's round top leaves open ({@link KeyboardHandle#peekCornersTopPx}). The mark goes
 * with the card's rows, and the hairline takes its place as the keyboard's top passes the band
 * ({@link KeyboardHandle#lineShare}), where the keyboard's own stands next. One layer of
 * glass, one handle, at every frame. The glass is drawn past the card's bottom by its own height
 * and clipped there, so the edge that touches the screen has no corners and no rim (the docked
 * edge rule). Translation and a clip only per frame; nothing repaints at rest.
 */
final class KeyboardPeekView extends View {

    /** How far round the mark a tap still counts as on it, in dp. */
    private static final float MARK_TOUCH_DP = 4f;

    @NonNull private final KeyboardHandle.Listener mListener;
    @NonNull private final KeyboardHandleDrawable mHandle;
    @NonNull private final KeyboardMark mMark;
    @NonNull private final KeyboardHandleTouch mTouch;
    private final float mDensity;
    /** The keyboard's glass as the glass service wears it for this card; null for none. */
    @Nullable private Drawable mGlass;
    /** The foot under Android's navigation and the band above it, laid out, px. */
    private int mFootPx;
    private int mBandPx;
    /** How much of the foot is Android's to swipe, and how high Android draws in it, px. */
    private int mAndroidPx;
    private int mAndroidDrawnPx;
    /** How much of the hairline stands in the mark's place on this frame ({@link KeyboardHandle#lineShare}). */
    private float mLineShare;
    /** The rows drawn on this frame, px up from the card's bottom: the foot's, and the band's start. */
    private int mFootDrawnPx;
    private int mBandFromPx;
    /** Whether the band (and its handle) draws: the card owns the strip. */
    private boolean mBandDrawn = true;

    /** The keyboard's top while its round corners show under the band, px up from the card's bottom, and their radius; 0 for none. */
    private int mCornersTopPx;
    private float mCornerPx;
    @NonNull private final Path mKeyboardShape = new Path();

    KeyboardPeekView(@NonNull Context context, @NonNull KeyboardHandle.Listener listener) {
        super(context);
        mListener = listener;
        mHandle = new KeyboardHandleDrawable(context);
        mHandle.setCallback(this);
        mMark = new KeyboardMark(context);
        mDensity = context.getResources().getDisplayMetrics().density;
        mTouch = new KeyboardHandleTouch(context, listener, mHandle, true);
        setContentDescription(context.getString(R.string.control_bar_keyboard_pill));
        setVisibility(GONE);
    }

    /** The scheme's ink, the accent the press glows in and the case the bar is dressed as; null for none. */
    void setInks(int ink, int accent, @Nullable com.termux.app.chrome.RetroCase worn) {
        mHandle.setInks(ink, accent);
        mHandle.setCase(worn);
    }

    /** The card's handle. */
    @NonNull
    KeyboardHandleDrawable handle() {
        return mHandle;
    }

    /** A press on the card lights {@code other} too (the handle in the keyboard's glass). */
    void pressTogether(@NonNull KeyboardHandleDrawable other) {
        mTouch.pressTogether(other);
    }

    /**
     * The keyboard's glass, as the glass service wears it for this card; null for none. Kept and
     * drawn by the card, not as its background, so it can run past the card's bottom; a let-go
     * glass stays, undrawn while the card is hidden, until a new one replaces it.
     */
    void setGlass(@Nullable Drawable glass) {
        if (mGlass == glass) return;
        if (mGlass != null) mGlass.setCallback(null);
        mGlass = glass;
        if (glass != null) {
            glass.setCallback(this);
            placeGlass(getWidth(), getHeight());
        }
        invalidate();
    }

    /**
     * The foot and the band, laid out (read at a layout, compared first), and of the foot what is
     * Android's to swipe ({@code androidPx}) and how high it draws there ({@code androidDrawnPx}).
     */
    void setFoot(int footPx, int bandPx, int androidPx, int androidDrawnPx) {
        int foot = Math.max(0, footPx);
        int band = Math.max(0, bandPx);
        if (foot == mFootPx && band == mBandPx && androidPx == mAndroidPx && androidDrawnPx == mAndroidDrawnPx) return;
        mFootPx = foot;
        mBandPx = band;
        mAndroidPx = androidPx;
        mAndroidDrawnPx = androidDrawnPx;
        placeHandle(getWidth());
        invalidate();
    }

    /** The foot under Android's navigation, px. */
    int footPx() {
        return mFootPx;
    }

    /**
     * The rows drawn on this frame ({@link KeyboardHandle#peekFootDrawnPx},
     * {@link KeyboardHandle#peekBandFromPx}), px up from the card's bottom; {@code bandDrawn}
     * while the card owns the strip. Compared first: a frame that changes nothing redraws nothing.
     */
    void setDrawnRows(int footDrawnPx, int bandFromPx, boolean bandDrawn) {
        if (footDrawnPx == mFootDrawnPx && bandFromPx == mBandFromPx && bandDrawn == mBandDrawn) return;
        mFootDrawnPx = footDrawnPx;
        mBandFromPx = bandFromPx;
        boolean ownershipChanged = bandDrawn != mBandDrawn;
        mBandDrawn = bandDrawn;
        if (ownershipChanged) {
            setImportantForAccessibility(bandDrawn
                ? IMPORTANT_FOR_ACCESSIBILITY_AUTO : IMPORTANT_FOR_ACCESSIBILITY_NO);
        }
        invalidate();
    }

    /** How much of the hairline stands in the mark's place on this frame ({@link KeyboardHandle#lineShare}). */
    void setLineShare(float share) {
        if (share == mLineShare) return;
        mLineShare = share;
        invalidate();
    }

    /**
     * The keyboard's top under the band on this frame ({@link KeyboardHandle#peekCornersTopPx}), px
     * up from the card's bottom, its corners {@code cornerPx} round: the card draws what they leave
     * open. 0 for none.
     */
    void setKeyboardCorners(int topPx, float cornerPx) {
        if (topPx == mCornersTopPx && (topPx == 0 || cornerPx == mCornerPx)) return;
        mCornersTopPx = topPx;
        mCornerPx = cornerPx;
        invalidate();
    }

    /** The foot's rows drawn now, px up from the card's bottom. */
    int footDrawnPx() {
        return mFootDrawnPx;
    }

    /** Where the band's rows start now, px up from the card's bottom; the card's height where the band is not drawn. */
    int bandFromPx() {
        return mBandDrawn ? mBandFromPx : getHeight();
    }

    @Override
    protected boolean verifyDrawable(@NonNull Drawable who) {
        return who == mHandle || who == mGlass || super.verifyDrawable(who);
    }

    @Override
    protected void onSizeChanged(int w, int h, int oldw, int oldh) {
        super.onSizeChanged(w, h, oldw, oldh);
        placeHandle(w);
        placeGlass(w, h);
    }

    @Override
    public void onVisibilityAggregated(boolean isVisible) {
        super.onVisibilityAggregated(isVisible);
        // As a background would be told: a glass that pauses while unseen hears it.
        if (mGlass != null && mGlass.isVisible() != isVisible) mGlass.setVisible(isVisible, false);
    }

    /** The handle in the band at the card's top. */
    private void placeHandle(int w) {
        mHandle.setBounds(0, 0, w, Math.min(getHeight(), mBandPx > 0 ? mBandPx : getHeight()));
    }

    /** The glass runs a card's height past the bottom, so its bottom corners and rim are off the screen. */
    private void placeGlass(int w, int h) {
        if (mGlass != null) mGlass.setBounds(0, 0, w, 2 * h);
    }

    @Override
    protected void onDraw(@NonNull Canvas canvas) {
        int w = getWidth();
        int h = getHeight();
        if (w <= 0 || h <= 0) return;
        int footTop = h - Math.min(h, mFootDrawnPx);
        int bandBottom = mBandDrawn ? h - Math.min(h, mBandFromPx) : 0;
        Drawable glass = mGlass;
        if (bandBottom > 0 || footTop < h) {
            int save = canvas.save();
            canvas.clipRect(0, 0, w, h);
            // The rows between the band and the foot are the keyboard's own glass.
            if (bandBottom < footTop) canvas.clipOutRect(0, bandBottom, w, footTop);
            if (glass != null) glass.draw(canvas);
            canvas.restoreToCount(save);
        }
        if (glass != null && mCornersTopPx > 0) drawKeyboardCorners(canvas, glass, w, h, bandBottom, footTop);
        // Whole, over the keyboard's own rows too: only its glass stands there while the card owns the strip.
        if (mBandDrawn && mLineShare < 1f) {
            mMark.draw(canvas, w / 2f, markCenterY(), mHandle.ink(), mHandle.accent(), mHandle.pressed(),
                1f - mLineShare);
        }
        if (mBandDrawn && mLineShare > 0f) {
            mHandle.setAlpha(Math.round(0xFF * mLineShare));
            mHandle.draw(canvas);
        }
    }

    /** The mark's middle, px down the card. */
    private float markCenterY() {
        return getHeight() - KeyboardHandle.markCenterPx(mAndroidDrawnPx, getHeight(), mDensity);
    }

    /** The card's glass in the two corners the keyboard's round top leaves open between the band and the foot. */
    private void drawKeyboardCorners(@NonNull Canvas canvas, @NonNull Drawable glass, int w, int h,
                                     int bandBottom, int footTop) {
        float top = h - mCornersTopPx;
        int to = Math.min(footTop, (int) Math.ceil(top + mCornerPx));
        if (to <= bandBottom) return;
        mKeyboardShape.rewind();
        // Its lower corners are below the rows drawn here.
        mKeyboardShape.addRoundRect(0, top, w, top + 3f * mCornerPx, mCornerPx, mCornerPx, Path.Direction.CW);
        int save = canvas.save();
        canvas.clipRect(0, bandBottom, w, to);
        canvas.clipOutPath(mKeyboardShape);
        glass.draw(canvas);
        canvas.restoreToCount(save);
    }

    @SuppressLint("ClickableViewAccessibility")
    @Override
    public boolean onTouchEvent(@NonNull MotionEvent ev) {
        // A swipe under Android's navigation is Android's: it goes home, as it did before the card
        // reached it. The mark reaches into that room, so a tap on it there counts. Once the
        // keyboard owns the strip, the band is the keyboard's too; a drag already under way keeps going.
        if (ev.getActionMasked() == MotionEvent.ACTION_DOWN) {
            boolean onBand = onBand(ev.getY());
            if (!onBand && !onMark(ev.getX(), ev.getY())) return false;
            mTouch.setTapOnly(!onBand);
        }
        return mTouch.onTouchEvent(this, ev);
    }

    /** Whether a touch at {@code yPx} down the card is above Android's own room, while the card owns the strip. */
    boolean onBand(float yPx) {
        return mBandDrawn && yPx < getHeight() - mAndroidPx;
    }

    /** Whether a touch is on the mark or close round it, above what Android draws, while the card owns the strip. */
    boolean onMark(float xPx, float yPx) {
        return mBandDrawn && yPx < getHeight() - mAndroidDrawnPx
            && Math.abs(xPx - getWidth() / 2f) <= KeyboardHandle.TOUCH_WIDTH_DP * mDensity / 2f
            && Math.abs(yPx - markCenterY()) <= (KeyboardHandle.MARK_HEIGHT_DP / 2f + MARK_TOUCH_DP) * mDensity;
    }

    @Override
    public void onInitializeAccessibilityNodeInfo(@NonNull AccessibilityNodeInfo info) {
        super.onInitializeAccessibilityNodeInfo(info);
        // A card showing only its foot is not a control: the keyboard above it owns the strip.
        if (!mBandDrawn) return;
        // One control, "Keyboard": a screen reader shows or hides it as a tap or a swipe does.
        info.addAction(new AccessibilityNodeInfo.AccessibilityAction(
            R.id.keyboard_pill_action_show, getContext().getString(R.string.control_bar_keyboard_pill_show)));
        info.addAction(new AccessibilityNodeInfo.AccessibilityAction(
            R.id.keyboard_pill_action_hide, getContext().getString(R.string.control_bar_keyboard_pill_hide)));
    }

    @Override
    public boolean performAccessibilityAction(int action, @Nullable android.os.Bundle arguments) {
        if (mBandDrawn && KeyboardGrip.performAction(action, mListener)) return true;
        return super.performAccessibilityAction(action, arguments);
    }

    @Override
    protected void onDetachedFromWindow() {
        mTouch.release();
        super.onDetachedFromWindow();
    }
}
