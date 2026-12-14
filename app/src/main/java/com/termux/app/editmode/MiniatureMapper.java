package com.termux.app.editmode;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.termux.app.things.Thing;

/**
 * The one place edit mode converts between the desktop's coordinates and the screen's while the
 * shell is a miniature. The shell is drawn scaled ({@code BottomInsetFrameLayout#setContentTransform})
 * but lays out at full size, so every view inside it, and every box a thing's provider reports
 * ({@code getLocationOnScreen} plus its unscaled size), stands in desktop coordinates: where it
 * would be on screen at full size. Boxes go out through {@link #toScreen} (the selection ring, the
 * hit test's least touch size); touches come in through {@link #toDesktopX}/{@link #toDesktopY}
 * (the hit test, a widget's move and size). At rest it is the identity. Pure.
 *
 * <p>A desktop point {@code d} stands on screen at {@code c + (d - c) * scale + t}, where {@code c}
 * is the shell's pivot on screen at full size and {@code t} the translation.</p>
 */
public final class MiniatureMapper {

    private float mScale = 1f;
    private float mPivotX;
    private float mPivotY;
    private float mTranslationX;
    private float mTranslationY;

    /**
     * Sets the transform: the shell's pivot on screen at full size ({@code pivotX}, {@code pivotY})
     * and the translation, px; {@code scale} 1 with no translation is the identity.
     */
    public void set(float scale, float pivotX, float pivotY, float translationX, float translationY) {
        mScale = scale > 0f ? scale : 1f;
        mPivotX = pivotX;
        mPivotY = pivotY;
        mTranslationX = translationX;
        mTranslationY = translationY;
    }

    /** Back to the identity: the shell at full size. */
    public void reset() {
        set(1f, 0f, 0f, 0f, 0f);
    }

    /** The pivot and translation now, px; with {@link #scale} the whole transform. */
    public float pivotX() {
        return mPivotX;
    }

    public float pivotY() {
        return mPivotY;
    }

    public float translationX() {
        return mTranslationX;
    }

    public float translationY() {
        return mTranslationY;
    }

    public float scale() {
        return mScale;
    }

    public float toScreenX(float x) {
        return mPivotX + (x - mPivotX) * mScale + mTranslationX;
    }

    public float toScreenY(float y) {
        return mPivotY + (y - mPivotY) * mScale + mTranslationY;
    }

    public float toDesktopX(float x) {
        return mPivotX + (x - mPivotX - mTranslationX) / mScale;
    }

    public float toDesktopY(float y) {
        return mPivotY + (y - mPivotY - mTranslationY) / mScale;
    }

    /** {@code box} (desktop px) as it stands on screen; null stays null. */
    @Nullable
    public Thing.Box toScreen(@Nullable Thing.Box box) {
        if (box == null) return null;
        return new Thing.Box(Math.round(toScreenX(box.left)), Math.round(toScreenY(box.top)),
            Math.round(toScreenX(box.right)), Math.round(toScreenY(box.bottom)));
    }

    /** {@code box} (desktop px) on screen, then shifted to an origin at ({@code originX}, {@code originY}). */
    @NonNull
    public EditOutlines.Box toScreen(@NonNull EditOutlines.Box box, float originX, float originY) {
        return new EditOutlines.Box(toScreenX(box.left) - originX, toScreenY(box.top) - originY,
            toScreenX(box.right) - originX, toScreenY(box.bottom) - originY);
    }

    /**
     * Whether the screen point ({@code x}, {@code y}) touches desktop {@code box}, the box grown
     * about its centre to at least {@code leastPx} on screen each way (a slim status row, the
     * keyboard at a small scale).
     */
    public boolean touches(@NonNull Thing.Box box, float x, float y, float leastPx) {
        float left = toScreenX(box.left);
        float right = toScreenX(box.right);
        float top = toScreenY(box.top);
        float bottom = toScreenY(box.bottom);
        float growX = Math.max(0f, (leastPx - (right - left)) / 2f);
        float growY = Math.max(0f, (leastPx - (bottom - top)) / 2f);
        return x >= left - growX && x < right + growX && y >= top - growY && y < bottom + growY;
    }
}
