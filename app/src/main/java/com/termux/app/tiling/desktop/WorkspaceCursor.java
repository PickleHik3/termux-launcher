package com.termux.app.tiling.desktop;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.ColorMatrix;
import android.graphics.ColorMatrixColorFilter;
import android.graphics.drawable.Drawable;
import android.os.SystemClock;
import android.view.View;

import androidx.annotation.DrawableRes;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.core.content.ContextCompat;

import com.termux.R;

import java.util.EnumMap;

/**
 * Workspace Trackpad mode's one cursor (ADR 0046): a still view in the desktop's overlay, above
 * every window, moved by translation only and redrawn only when its shape or a busy frame changes.
 * Its hotspot ({@link CursorShape}) stands at the cursor's point. The set's accent placeholder
 * (pure magenta) takes the launcher's accent through one colour matrix that leaves black, white and
 * grey as they are; the set reads on light and dark alike.
 */
final class WorkspaceCursor extends View {

    private int mSizePx;
    @NonNull private final EnumMap<CursorShape, Drawable[]> mDrawables = new EnumMap<>(CursorShape.class);
    @NonNull private CursorShape mShape = CursorShape.DEFAULT;
    private int mFrame;
    private long mShapeSince;
    private int mAccent;
    @Nullable private ColorMatrixColorFilter mTint;
    private float mX;
    private float mY;
    private final Runnable mStep = this::step;

    WorkspaceCursor(@NonNull Context context) {
        super(context);
        mSizePx = sizePxFor(context);
        setWillNotDraw(false);
        setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
        setVisibility(GONE);
    }

    private static int sizePxFor(@NonNull Context context) {
        float density = context.getResources().getDisplayMetrics().density;
        float smallestWidthDp = context.getResources().getConfiguration().smallestScreenWidthDp;
        return Math.round(CursorShape.sizeDp(smallestWidthDp) * density);
    }

    @Override
    protected void onConfigurationChanged(android.content.res.Configuration newConfig) {
        super.onConfigurationChanged(newConfig);
        int size = sizePxFor(getContext());
        if (size == mSizePx) return;
        mSizePx = size;
        layoutOnce();
        moveTo(mX, mY);
        invalidate();
    }

    /** Lays the view out at its drawable's size; the overlay lays nothing out itself. */
    void layoutOnce() {
        if (getWidth() != mSizePx) layout(0, 0, mSizePx, mSizePx);
    }

    /** The accent the placeholder takes. */
    void setAccent(int accent) {
        if (mTint != null && accent == mAccent) return;
        mAccent = accent;
        // Magenta (1,0,1) goes to the accent while white, grey and black stay: red and blue
        // columns carry half the accent each, green carries what white still needs.
        float r = Color.red(accent) / 255f;
        float g = Color.green(accent) / 255f;
        float b = Color.blue(accent) / 255f;
        mTint = new ColorMatrixColorFilter(new ColorMatrix(new float[]{
            r / 2f, 1f - r, r / 2f, 0f, 0f,
            g / 2f, 1f - g, g / 2f, 0f, 0f,
            b / 2f, 1f - b, b / 2f, 0f, 0f,
            0f, 0f, 0f, 1f, 0f}));
        for (Drawable[] frames : mDrawables.values()) for (Drawable d : frames) d.setColorFilter(mTint);
        invalidate();
    }

    /** Puts the hotspot at ({@code x}, {@code y}) in the desktop's px: two translations, nothing laid out. */
    void moveTo(float x, float y) {
        mX = x;
        mY = y;
        setTranslationX(x - CursorShape.hotspotPx(mShape.hotspotX, mSizePx));
        setTranslationY(y - CursorShape.hotspotPx(mShape.hotspotY, mSizePx));
    }

    void setShape(@NonNull CursorShape shape) {
        if (shape == mShape) return;
        mShape = shape;
        mFrame = 0;
        mShapeSince = SystemClock.uptimeMillis();
        moveTo(mX, mY);
        removeCallbacks(mStep);
        if (shape.animated() && getVisibility() == VISIBLE) postDelayed(mStep, CursorShape.FRAME_MS);
        invalidate();
    }

    @NonNull
    CursorShape shape() {
        return mShape;
    }

    void show(boolean shown) {
        int visibility = shown ? VISIBLE : GONE;
        if (getVisibility() == visibility) return;
        setVisibility(visibility);
        removeCallbacks(mStep);
        if (shown && mShape.animated()) postDelayed(mStep, CursorShape.FRAME_MS);
    }

    /** A busy or progress frame: steps only while that shape shows. */
    private void step() {
        if (!mShape.animated() || getVisibility() != VISIBLE || !isAttachedToWindow()) return;
        int frame = mShape.frameAt(SystemClock.uptimeMillis() - mShapeSince);
        if (frame != mFrame) {
            mFrame = frame;
            invalidate();
        }
        postDelayed(mStep, CursorShape.FRAME_MS);
    }

    @Override
    protected void onDetachedFromWindow() {
        removeCallbacks(mStep);
        super.onDetachedFromWindow();
    }

    @Override
    protected void onDraw(@NonNull Canvas canvas) {
        Drawable[] frames = framesOf(mShape);
        Drawable d = frames[Math.min(mFrame, frames.length - 1)];
        d.setBounds(0, 0, mSizePx, mSizePx);
        d.draw(canvas);
    }

    @NonNull
    private Drawable[] framesOf(@NonNull CursorShape shape) {
        Drawable[] frames = mDrawables.get(shape);
        if (frames != null) return frames;
        frames = new Drawable[shape.frames];
        for (int i = 0; i < frames.length; i++) {
            Drawable d = ContextCompat.getDrawable(getContext(), drawableOf(shape, i));
            d = d != null ? d.mutate() : new android.graphics.drawable.ColorDrawable(0);
            if (mTint != null) d.setColorFilter(mTint);
            frames[i] = d;
        }
        mDrawables.put(shape, frames);
        return frames;
    }

    @DrawableRes
    static int drawableOf(@NonNull CursorShape shape, int frame) {
        switch (shape) {
            case PRESSED: return R.drawable.ic_cursor_pressed;
            case LINK: return R.drawable.ic_cursor_link;
            case TEXT: return R.drawable.ic_cursor_text;
            case BUSY: return BUSY[Math.max(0, Math.min(BUSY.length - 1, frame))];
            case PROGRESS: return PROGRESS[Math.max(0, Math.min(PROGRESS.length - 1, frame))];
            case HANG: return R.drawable.ic_cursor_hang;
            case NOT_ALLOWED: return R.drawable.ic_cursor_not_allowed;
            case GRAB: return R.drawable.ic_cursor_grab;
            case GRABBING: return R.drawable.ic_cursor_grabbing;
            case MOVE: return R.drawable.ic_cursor_move;
            case RESIZE_EW: return R.drawable.ic_cursor_resize_ew;
            case RESIZE_NS: return R.drawable.ic_cursor_resize_ns;
            case RESIZE_NWSE: return R.drawable.ic_cursor_resize_nwse;
            case RESIZE_NESW: return R.drawable.ic_cursor_resize_nesw;
            case CROSSHAIR: return R.drawable.ic_cursor_crosshair;
            case DEFAULT:
            default:
                return R.drawable.ic_cursor_default;
        }
    }

    private static final int[] BUSY = {R.drawable.ic_cursor_busy_0, R.drawable.ic_cursor_busy_1,
        R.drawable.ic_cursor_busy_2, R.drawable.ic_cursor_busy_3, R.drawable.ic_cursor_busy_4,
        R.drawable.ic_cursor_busy_5, R.drawable.ic_cursor_busy_6, R.drawable.ic_cursor_busy_7};
    private static final int[] PROGRESS = {R.drawable.ic_cursor_progress_0, R.drawable.ic_cursor_progress_1,
        R.drawable.ic_cursor_progress_2, R.drawable.ic_cursor_progress_3, R.drawable.ic_cursor_progress_4,
        R.drawable.ic_cursor_progress_5, R.drawable.ic_cursor_progress_6, R.drawable.ic_cursor_progress_7};
}
