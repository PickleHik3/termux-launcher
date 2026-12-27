package com.termux.app.controlbar;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;

import androidx.annotation.NonNull;
import androidx.core.graphics.ColorUtils;

/**
 * The keyboard's mark on its peek card: a long, low keyboard with an arrow up among its keys, in
 * the ink; while a finger is on it, in the accent on a glow. Every edge stands on whole pixels, so
 * its small keys are even. It holds no state and draws only when the card does.
 */
final class KeyboardMark {

    /** Its alpha over the ink: above the hairline's, for it is a picture to be read. */
    static final int ALPHA = 0xC0;

    private static final float LINE_DP = 1.5f;
    private static final float CORNER_DP = 4f;
    private static final float KEY_DP = 1.9f;
    /** Two rows of keys on each side of the arrow: how many, how far apart, and the first one's place from the middle. */
    private static final int KEYS = 6;
    private static final float KEY_STEP_DP = 3.9f;
    private static final float FIRST_KEY_DP = 8.2f;
    private static final float ROWS_APART_DP = 2f;
    private static final float ARROW_HALF_DP = 4.2f;
    private static final float ARROW_RISE_DP = 3.9f;
    private static final float ARROW_LINE_DP = 1.7f;

    @NonNull private final Paint mLine = new Paint(Paint.ANTI_ALIAS_FLAG);
    @NonNull private final Paint mFill = new Paint(Paint.ANTI_ALIAS_FLAG);
    @NonNull private final Path mArrow = new Path();
    private final int mWidth;
    private final int mHeight;
    private final int mStroke;
    private final float mCorner;
    private final int mKey;
    private final int mKeyStep;
    private final int mFirstKey;
    private final int mRowsApart;
    private final float mArrowLine;

    KeyboardMark(@NonNull Context context) {
        float density = context.getResources().getDisplayMetrics().density;
        // Even both ways, with even gaps between its rows, so its halves mirror to the pixel.
        mWidth = even(KeyboardHandle.MARK_WIDTH_DP * density);
        mHeight = even(KeyboardHandle.MARK_HEIGHT_DP * density);
        mStroke = whole(LINE_DP * density);
        mCorner = CORNER_DP * density;
        mKey = whole(KEY_DP * density);
        mKeyStep = Math.max(mKey + 1, whole(KEY_STEP_DP * density));
        mFirstKey = whole(FIRST_KEY_DP * density);
        mRowsApart = even(ROWS_APART_DP * density);
        mLine.setStyle(Paint.Style.STROKE);
        mLine.setStrokeCap(Paint.Cap.ROUND);
        mLine.setStrokeJoin(Paint.Join.ROUND);
        float half = ARROW_HALF_DP * density;
        float rise = ARROW_RISE_DP * density / 2f;
        mArrow.moveTo(-half, rise);
        mArrow.lineTo(0f, -rise);
        mArrow.lineTo(half, rise);
        mArrowLine = ARROW_LINE_DP * density;
    }

    /** Draws the mark centred on {@code centerX}, {@code centerY}, {@code shown} of it there. */
    void draw(@NonNull Canvas canvas, float centerX, float centerY, int ink, int accent, boolean lit, float shown) {
        if (shown <= 0f) return;
        int color = ColorUtils.setAlphaComponent(lit ? accent : ink, Math.round((lit ? 0xFF : ALPHA) * Math.min(1f, shown)));
        int x = Math.round(centerX);
        int y = Math.round(centerY);
        int left = x - mWidth / 2;
        int top = y - mHeight / 2;
        float in = mStroke / 2f;
        if (lit) {
            mFill.setColor(ColorUtils.setAlphaComponent(accent,
                Math.round(KeyboardHandleDrawable.GLOW_ALPHA * Math.min(1f, shown))));
            canvas.drawRoundRect(left, top, left + mWidth, top + mHeight, mCorner, mCorner, mFill);
        }
        mLine.setColor(color);
        mLine.setStrokeWidth(mStroke);
        canvas.drawRoundRect(left + in, top + in, left + mWidth - in, top + mHeight - in,
            mCorner - in, mCorner - in, mLine);
        mFill.setColor(color);
        for (int key = 0; key < KEYS; key++) {
            int from = mFirstKey + key * mKeyStep;
            for (int row = 0; row < 2; row++) {
                int keyTop = row == 0 ? y - mRowsApart / 2 - mKey : y + mRowsApart / 2;
                key(canvas, x + from, keyTop);
                key(canvas, x - from - mKey, keyTop);
            }
        }
        mLine.setStrokeWidth(mArrowLine);
        int save = canvas.save();
        canvas.translate(x, y);
        canvas.drawPath(mArrow, mLine);
        canvas.restoreToCount(save);
    }

    private void key(@NonNull Canvas canvas, int left, int top) {
        float round = mKey / 3f;
        canvas.drawRoundRect(left, top, left + mKey, top + mKey, round, round, mFill);
    }

    private static int whole(float px) {
        return Math.max(1, Math.round(px));
    }

    private static int even(float px) {
        return Math.max(2, 2 * Math.round(px / 2f));
    }
}
