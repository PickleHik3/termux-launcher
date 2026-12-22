package com.termux.app.controlbar;

import android.text.Layout;
import android.text.StaticLayout;
import android.text.TextPaint;
import android.text.TextUtils;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

/**
 * A name under a Dock icon as one line. It is made whole, when its button is placed; where even its
 * smallest letters do not go into the shape it is drawn on, it is cut to that room, and the cut line
 * is kept until the room changes.
 */
final class NameLine {

    @NonNull private final String mText;
    @NonNull private final TextPaint mPaint;
    @NonNull private final Layout mWhole;
    private final float mWholeWidth;
    @Nullable private Layout mCut;
    private int mCutRoom;

    NameLine(@NonNull String text, @NonNull TextPaint paint) {
        mText = text;
        mPaint = paint;
        mWholeWidth = Layout.getDesiredWidth(text, paint);
        mWhole = lineOf((int) Math.ceil(mWholeWidth));
    }

    @NonNull
    TextPaint paint() {
        return mPaint;
    }

    /** The line for a place that takes one {@code roomPx} wide: whole, or cut to it. */
    @NonNull
    Layout within(float roomPx) {
        if (mWholeWidth <= roomPx) return mWhole;
        int room = Math.max(1, (int) roomPx);
        if (mCut == null || mCutRoom != room) {
            mCutRoom = room;
            mCut = lineOf(room);
        }
        return mCut;
    }

    @NonNull
    private Layout lineOf(int width) {
        return StaticLayout.Builder.obtain(mText, 0, mText.length(), mPaint, Math.max(1, width))
            .setMaxLines(1)
            .setEllipsize(TextUtils.TruncateAt.END)
            .setIncludePad(false)
            .build();
    }
}
