package com.termux.app.controlbar;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.graphics.Typeface;
import android.text.Layout;
import android.text.StaticLayout;
import android.text.TextPaint;
import android.text.TextUtils;
import android.view.View;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.annotation.VisibleForTesting;
import androidx.core.graphics.ColorUtils;

import com.termux.app.AnimationSpeed;
import com.termux.app.ReducedMotion;
import com.termux.app.material.M3;

/**
 * A hint's pictures ({@link DockPreview}), side by side with their names under them. They play once
 * when shown and again when asked ({@link #play}), then stand on their last pose; where nothing may
 * move they only stand there. The draw asks for its own next frame while they play, so nothing is
 * left running when they end or the card goes.
 */
final class DockPreviewView extends View {

    /** How long the pictures play, ms. */
    static final long PLAY_MS = 1600L;
    private static final float GAP_DP = 8f;
    private static final float CORNER_DP = 12f;
    /** A picture's height for its width, and the most it is tall, dp: one alone is wider, not taller. */
    private static final float ASPECT = 0.66f;
    private static final float MOST_DP = 88f;
    private static final float NAME_SP = 12f;
    private static final float NAME_GAP_DP = 6f;
    private static final float CHOSEN_DP = 1.5f;
    /** A picture's plate, in the card's ink. */
    private static final float PLATE = 0.07f;

    @NonNull private final DockPreview mPreview;
    @NonNull private final DockScenePainter mPainter;
    @NonNull private final DockScene.Film[] mFilms;
    @NonNull private final DockScene.Pose mPose = new DockScene.Pose();
    @NonNull private final Layout[] mNames;
    @NonNull private final RectF mBox = new RectF();
    @NonNull private final Path mClip = new Path();
    @NonNull private final Paint mPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final float mDensity;
    private final int mInk;
    private final int mQuiet;
    private final int mAccent;
    private float mPictureHeight;
    private boolean mPlaying;
    private long mStartMs = -1L;
    private long mPlayMs;

    DockPreviewView(@NonNull Context context, @NonNull DockPreview preview) {
        super(context);
        mPreview = preview;
        mDensity = getResources().getDisplayMetrics().density;
        mPainter = new DockScenePainter(context);
        mPainter.size(true, mDensity);
        int count = preview.pictures.size();
        mFilms = new DockScene.Film[count];
        for (int i = 0; i < count; i++) mFilms[i] = preview.pictures.get(i).scene.film();
        mNames = new Layout[count];
        mInk = M3.onSurface(context);
        mQuiet = M3.onSurfaceVariant(context);
        mAccent = M3.primary(context);
        // The hint's line says in words what the pictures show.
        setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
    }

    /** Whether the pictures move here at all. */
    boolean moves() {
        return ReducedMotion.mayMove(getContext());
    }

    /** Plays the pictures from the start; where nothing may move they keep standing on their last pose. */
    void play() {
        mPlaying = moves();
        mStartMs = -1L;
        mPlayMs = playMs();
        invalidate();
    }

    @VisibleForTesting
    boolean playing() {
        return mPlaying;
    }

    @VisibleForTesting
    void stand() {
        mPlaying = false;
    }

    /** How long the pictures play from {@link #play}, in ms; 0 where they stand still. */
    long playMs() {
        return moves() ? AnimationSpeed.scale(getContext(), PLAY_MS) : 0L;
    }

    private float pictureWidth(int width) {
        int count = mFilms.length;
        return (width - (count - 1) * GAP_DP * mDensity) / count;
    }

    @Override
    protected void onMeasure(int widthMeasureSpec, int heightMeasureSpec) {
        int width = MeasureSpec.getSize(widthMeasureSpec);
        float each = pictureWidth(width);
        mPictureHeight = Math.min(each * ASPECT, MOST_DP * mDensity);
        float names = 0f;
        for (int i = 0; i < mNames.length; i++) {
            DockPreview.Picture picture = mPreview.pictures.get(i);
            mNames[i] = picture.name == 0 ? null : name(getContext().getText(picture.name), picture.chosen, Math.round(each));
            if (mNames[i] != null) names = Math.max(names, NAME_GAP_DP * mDensity + mNames[i].getHeight());
        }
        setMeasuredDimension(width, Math.round(mPictureHeight + names));
    }

    @NonNull
    private Layout name(@NonNull CharSequence text, boolean chosen, int width) {
        TextPaint paint = new TextPaint(Paint.ANTI_ALIAS_FLAG);
        paint.setTextSize(android.util.TypedValue.applyDimension(android.util.TypedValue.COMPLEX_UNIT_SP, NAME_SP,
            getResources().getDisplayMetrics()));
        paint.setTypeface(Typeface.create(chosen ? "sans-serif-medium" : "sans-serif", Typeface.NORMAL));
        paint.setColor(chosen ? mInk : mQuiet);
        return StaticLayout.Builder.obtain(text, 0, text.length(), paint, Math.max(1, width))
            .setAlignment(Layout.Alignment.ALIGN_CENTER)
            .setMaxLines(2)
            .setEllipsize(TextUtils.TruncateAt.END)
            .setIncludePad(false)
            .build();
    }

    @Override
    protected void onDraw(@NonNull Canvas canvas) {
        float t = 1f;
        if (mPlaying) {
            long now = android.view.animation.AnimationUtils.currentAnimationTimeMillis();
            if (mStartMs < 0L) mStartMs = now;
            t = mPlayMs <= 0L ? 1f : Math.min(1f, (now - mStartMs) / (float) mPlayMs);
            if (t >= 1f) mPlaying = false;
        }
        float each = pictureWidth(getWidth());
        float corner = CORNER_DP * mDensity;
        boolean mirrored = getLayoutDirection() == LAYOUT_DIRECTION_RTL;
        for (int i = 0; i < mFilms.length; i++) {
            DockPreview.Picture picture = mPreview.pictures.get(i);
            int at = mirrored ? mFilms.length - 1 - i : i;
            float left = at * (each + GAP_DP * mDensity);
            mBox.set(left, 0f, left + each, mPictureHeight);
            mPaint.setStyle(Paint.Style.FILL);
            mPaint.setColor(ColorUtils.setAlphaComponent(mInk, Math.round(255f * PLATE)));
            canvas.drawRoundRect(mBox, corner, corner, mPaint);
            int save = canvas.save();
            mClip.rewind();
            mClip.addRoundRect(mBox, corner, corner, Path.Direction.CW);
            canvas.clipPath(mClip);
            // One picture alone keeps a screen's shape in the middle of its wider plate.
            float narrow = Math.max(0f, each - mPictureHeight / ASPECT) / 2f;
            mBox.inset(narrow, 0f);
            mFilms[i].at(t, mPose);
            mPainter.draw(canvas, picture.scene, mPose, mBox, mInk, mAccent, 1f);
            mBox.inset(-narrow, 0f);
            canvas.restoreToCount(save);
            if (picture.chosen) {
                float half = CHOSEN_DP * mDensity / 2f;
                mBox.inset(half, half);
                mPaint.setStyle(Paint.Style.STROKE);
                mPaint.setStrokeWidth(CHOSEN_DP * mDensity);
                mPaint.setColor(mAccent);
                canvas.drawRoundRect(mBox, corner - half, corner - half, mPaint);
            }
            drawName(canvas, mNames[i], left);
        }
        if (mPlaying) postInvalidateOnAnimation();
    }

    private void drawName(@NonNull Canvas canvas, @Nullable Layout name, float left) {
        if (name == null) return;
        int save = canvas.save();
        canvas.translate(left, mPictureHeight + NAME_GAP_DP * mDensity);
        name.draw(canvas);
        canvas.restoreToCount(save);
    }
}
