package com.termux.app.controlbar;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.ColorFilter;
import android.graphics.LinearGradient;
import android.graphics.Matrix;
import android.graphics.Paint;
import android.graphics.PixelFormat;
import android.graphics.Rect;
import android.graphics.Shader;
import android.graphics.drawable.Drawable;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.core.graphics.ColorUtils;

import com.termux.app.chrome.RetroCase;
import com.termux.app.terminal.inappkeyboard.ScreenColours;

import java.util.Objects;


/**
 * The keyboard's grab handle ({@link KeyboardHandle}): a short hairline centred in its bounds, in
 * the ink. While a finger is down on it ({@link #setPressed}) it thickens and glows in the accent.
 * On a screen effect's case the line is the case's own ({@link #wear}). It draws only when asked:
 * nothing repaints at rest.
 */
public final class KeyboardHandleDrawable extends Drawable {

    /** The line's alpha over the ink at rest: visible on the glass, quieter than the keys' labels. */
    static final int LINE_ALPHA = 0x73;
    /**
     * The glow round the pressed bar: its spread in dp and its alpha over the accent. Small enough
     * that the glow stays inside the handle's band, where a floating card's top edge would cut it.
     */
    static final float GLOW_DP = 1.5f;
    static final int GLOW_ALPHA = 0x59;

    @NonNull private final Paint mPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final float mDensity;
    private int mInk = 0xFFFFFFFF;
    private int mAccent = 0xFF8AB4F8;
    private boolean mPressed;
    /** The case it stands on, which has a line of its own; null on glass and a window's colours. */
    @Nullable private RetroCase mCase;
    /** Starfield's line, a unit long: light in its middle, gone at its ends. */
    @Nullable private LinearGradient mGlint;
    @NonNull private final Matrix mAt = new Matrix();
    /** The drawable's own alpha ({@link #setAlpha}), multiplied into each colour drawn. */
    private int mAlpha = 0xFF;

    public KeyboardHandleDrawable(@NonNull Context context) {
        mDensity = context.getResources().getDisplayMetrics().density;
        mPaint.setStyle(Paint.Style.FILL);
    }

    /** The scheme's ink for the glass and the accent the press glows in; redraws only on a change. */
    public void setInks(int ink, int accent) {
        if (mInk == ink && mAccent == accent) return;
        mInk = ink;
        mAccent = accent;
        invalidateSelf();
    }

    /** The inks for {@code screen}'s colours, or these on the glass, and the line its case has for a handle. */
    public void wear(@Nullable ScreenColours screen, int ink, int accent) {
        setInks(screen == null ? ink : screen.ink, screen == null ? accent : screen.accent);
        setCase(screen == null ? null : screen.worn());
    }

    /** The case the handle stands on; null for none. */
    void setCase(@Nullable RetroCase worn) {
        if (Objects.equals(worn, mCase)) return;
        mCase = worn;
        mGlint = null;
        invalidateSelf();
    }

    /** A finger is down on the handle ({@code pressed}) or let go. */
    public void setPressed(boolean pressed) {
        if (mPressed == pressed) return;
        mPressed = pressed;
        invalidateSelf();
    }

    /** A host that wears this drawable as a view's art lights it with the view's pressed state. */
    @Override
    public boolean isStateful() {
        return true;
    }

    @Override
    protected boolean onStateChange(@NonNull int[] state) {
        boolean pressed = false;
        for (int attr : state) {
            if (attr == android.R.attr.state_pressed) pressed = true;
        }
        setPressed(pressed);
        return false;
    }

    public boolean pressed() {
        return mPressed;
    }

    int ink() {
        return mInk;
    }

    int accent() {
        return mAccent;
    }

    @Override
    public void draw(@NonNull Canvas canvas) {
        Rect b = getBounds();
        if (b.isEmpty()) return;
        float w = KeyboardHandle.BAR_WIDTH_DP * mDensity;
        // Never thinner than a pixel, or a low density rounds the line away.
        float h = Math.max(1f, (mPressed ? KeyboardHandle.BAR_PRESSED_HEIGHT_DP
            : KeyboardHandle.BAR_HEIGHT_DP) * mDensity);
        float cx = b.exactCenterX();
        float cy = b.exactCenterY();
        float left = cx - w / 2f;
        float top = cy - h / 2f;
        float right = cx + w / 2f;
        float bottom = cy + h / 2f;
        float r = h / 2f;
        if (mPressed) {
            float glow = GLOW_DP * mDensity;
            mPaint.setColor(scaled(ColorUtils.setAlphaComponent(mAccent, GLOW_ALPHA)));
            canvas.drawRoundRect(left - glow, top - glow, right + glow, bottom + glow, r + glow,
                r + glow, mPaint);
            mPaint.setColor(scaled(ColorUtils.setAlphaComponent(mAccent, 0xFF)));
        } else if (mCase != null && mCase.finish == RetroCase.Finish.TFT) {
            mPaint.setColor(scaled(mCase.lit));
            float step = w / (CELLS - CELL_AIR);
            for (int i = 0; i < CELLS; i++) {
                canvas.drawRect(left + i * step, top, left + (i + 1f - CELL_AIR) * step, bottom, mPaint);
            }
            return;
        } else if (mCase != null && mCase.finish == RetroCase.Finish.STARFIELD) {
            if (mGlint == null) mGlint = new LinearGradient(0f, 0f, 1f, 0f,
                new int[] {mCase.lit & 0x00FFFFFF, mCase.lit, mCase.lit & 0x00FFFFFF}, null, Shader.TileMode.CLAMP);
            mAt.setScale(w, 1f);
            mAt.postTranslate(left, 0f);
            mGlint.setLocalMatrix(mAt);
            mPaint.setColor(scaled(0xFF000000));
            mPaint.setShader(mGlint);
            canvas.drawRect(left, top, right, bottom, mPaint);
            mPaint.setShader(null);
            return;
        } else if (mCase != null && mCase.finish == RetroCase.Finish.INK) {
            mPaint.setColor(scaled(mCase.lit));
        } else {
            mPaint.setColor(scaled(ColorUtils.setAlphaComponent(mInk, LINE_ALPHA)));
        }
        canvas.drawRoundRect(left, top, right, bottom, r, r, mPaint);
    }

    /** The TFT's line is a row of its cells, this many, and of each cell's step this much is air. */
    private static final int CELLS = 8;
    private static final float CELL_AIR = 0.45f;

    @Override
    public void setAlpha(int alpha) {
        if (mAlpha == alpha) return;
        mAlpha = alpha;
        invalidateSelf();
    }

    /** {@code color} with this drawable's alpha multiplied into its own; no allocation. */
    private int scaled(int color) {
        if (mAlpha == 0xFF) return color;
        int a = (color >>> 24) * mAlpha / 0xFF;
        return (color & 0x00FFFFFF) | (a << 24);
    }

    @Override
    public void setColorFilter(@Nullable ColorFilter colorFilter) {
        mPaint.setColorFilter(colorFilter);
        invalidateSelf();
    }

    @Override
    public int getOpacity() {
        return PixelFormat.TRANSLUCENT;
    }
}
