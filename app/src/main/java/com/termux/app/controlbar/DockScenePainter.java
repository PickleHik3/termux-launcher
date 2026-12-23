package com.termux.app.controlbar;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.graphics.drawable.Drawable;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.core.content.ContextCompat;
import androidx.core.graphics.ColorUtils;

import com.termux.R;
import com.termux.app.tiling.desktop.CursorShape;

/**
 * Draws a {@link DockScene}'s pose into a box: windows as outlines, panes as filled blocks (the one
 * in front in the accent), a finger as a dot and the Workspace's own pointer. One painter for the
 * cue on a Dock button and the picture in its hint: only the {@link #size} differs.
 */
final class DockScenePainter {

    /** An outline's and a gap's width, a corner, a finger's radius and the pointer's size, dp. */
    private static final float GLYPH_LINE_DP = 1.5f;
    private static final float GLYPH_CORNER_DP = 3f;
    private static final float GLYPH_POINTER_DP = 11f;
    private static final float CARD_LINE_DP = 1.5f;
    private static final float CARD_CORNER_DP = 6f;
    private static final float CARD_FINGER_DP = 5f;
    private static final float CARD_POINTER_DP = 18f;
    /** A pane not in front, a window's outline, and what of a pane is past its window, in the ink. */
    private static final float PANE_INK = 0.38f;
    private static final float WINDOW_INK = 0.7f;
    private static final float PAST = 0.4f;

    @NonNull private final Paint mPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    @NonNull private final RectF mRect = new RectF();
    @NonNull private final RectF mWindow = new RectF();
    @NonNull private final RectF mRaised = new RectF();
    @NonNull private final Path mPath = new Path();
    @Nullable private final Drawable mPointer;
    private float mLine;
    private float mCorner;
    private float mFinger;
    private float mPointerSize;

    DockScenePainter(@NonNull Context context) {
        Drawable pointer = ContextCompat.getDrawable(context, R.drawable.ic_cursor_default);
        mPointer = pointer == null ? null : pointer.mutate();
    }

    /** Sized for a Dock glyph ({@code card} false) or a hint's picture. */
    void size(boolean card, float density) {
        mLine = (card ? CARD_LINE_DP : GLYPH_LINE_DP) * density;
        mCorner = (card ? CARD_CORNER_DP : GLYPH_CORNER_DP) * density;
        // On a button a dot on a border reads as a switch's thumb: the panes move by themselves there.
        mFinger = card ? CARD_FINGER_DP * density : 0f;
        mPointerSize = (card ? CARD_POINTER_DP : GLYPH_POINTER_DP) * density;
    }

    /** Draws {@code pose} of {@code scene} laid out on {@code box}, at {@code alpha}; what reaches past it is the caller's to cut. */
    void draw(@NonNull Canvas canvas, @NonNull DockScene scene, @NonNull DockScene.Pose pose, @NonNull RectF box,
              int ink, int accent, float alpha) {
        if (alpha <= 0f || box.isEmpty()) return;
        int save = canvas.save();
        for (int i = 0; i < DockScene.Pose.WINDOWS; i++) {
            if (pose.windowAlpha(i) <= 0f) continue;
            place(pose, box, pose.windowX(i), 0f, pose.windowX(i) + 1f, 1f, mRect);
            mRect.inset(mLine / 2f, mLine / 2f);
            mPaint.setStyle(Paint.Style.STROKE);
            mPaint.setStrokeWidth(mLine);
            mPaint.setColor(faded(ink, WINDOW_INK * pose.windowAlpha(i) * alpha));
            canvas.drawRoundRect(mRect, mCorner, mCorner, mPaint);
        }
        mPaint.setStyle(Paint.Style.FILL);
        for (int i = 0; i < DockScene.Pose.PANES; i++) {
            float shown = pose.paneAlpha(i) * alpha;
            if (shown <= 0f) continue;
            int color = ColorUtils.blendARGB(faded(ink, PANE_INK), accent | 0xFF000000, clamp(pose.lit(i)));
            int cut = canvas.save();
            for (int j = Math.max(i + 1, scene.raisedFrom); scene.raisedFrom > 0 && i < scene.raisedFrom
                && j < DockScene.Pose.PANES; j++) {
                if (pose.paneAlpha(j) > 0f) cutOut(canvas, pose, box, j);
            }
            drawPane(canvas, pose, box, i, color, shown);
            canvas.restoreToCount(cut);
        }
        if (mFinger > 0f && pose.fingerAlpha() > 0f) {
            // Ringed against the ink, so it stands out on a pane of either colour.
            int solid = ink | 0xFF000000;
            float x = x(pose, box, pose.fingerX());
            float y = y(pose, box, pose.fingerY());
            mPaint.setColor(faded(ColorUtils.calculateLuminance(solid) > 0.5 ? 0xFF000000 : 0xFFFFFFFF,
                pose.fingerAlpha() * alpha));
            canvas.drawCircle(x, y, mFinger + mLine, mPaint);
            mPaint.setColor(faded(solid, pose.fingerAlpha() * alpha));
            canvas.drawCircle(x, y, mFinger, mPaint);
        }
        if (mPointer != null && pose.pointerAlpha() > 0f) {
            float left = x(pose, box, pose.pointerX())
                - CursorShape.DEFAULT.hotspotX / CursorShape.VIEWPORT * mPointerSize;
            float top = y(pose, box, pose.pointerY())
                - CursorShape.DEFAULT.hotspotY / CursorShape.VIEWPORT * mPointerSize;
            canvas.translate(left, top);
            mPointer.setBounds(0, 0, Math.round(mPointerSize), Math.round(mPointerSize));
            mPointer.setAlpha(Math.round(255f * clamp(pose.pointerAlpha() * alpha)));
            mPointer.draw(canvas);
        }
        canvas.restoreToCount(save);
    }

    /** Pane {@code i}, faint where it reaches past the window it stands in. */
    private void drawPane(@NonNull Canvas canvas, @NonNull DockScene.Pose pose, @NonNull RectF box, int i, int color,
                          float shown) {
        boolean past = pose.windowAlpha(0) > 0f && pose.windowAlpha(1) <= 0f && pose.right(i) > 1f
            && pose.left(i) < 1f;
        paneRect(pose, box, i, mRect);
        if (mRect.isEmpty()) return;
        float corner = Math.min(mCorner, Math.min(mRect.width(), mRect.height()) / 2f);
        if (!past) {
            mPaint.setColor(faded(color, shown));
            canvas.drawRoundRect(mRect, corner, corner, mPaint);
            return;
        }
        place(pose, box, 0f, 0f, 1f, 1f, mWindow);
        int save = canvas.save();
        canvas.clipRect(mWindow);
        mPaint.setColor(faded(color, shown));
        canvas.drawRoundRect(mRect, corner, corner, mPaint);
        canvas.restoreToCount(save);
        save = canvas.save();
        canvas.clipOutRect(mWindow);
        mPaint.setColor(faded(color, shown * PAST));
        canvas.drawRoundRect(mRect, corner, corner, mPaint);
        canvas.restoreToCount(save);
    }

    /** Leaves room round floating pane {@code i} in what is drawn next. */
    private void cutOut(@NonNull Canvas canvas, @NonNull DockScene.Pose pose, @NonNull RectF box, int i) {
        paneRect(pose, box, i, mRaised);
        if (mRaised.isEmpty()) return;
        mRaised.inset(-mLine, -mLine);
        mPath.rewind();
        mPath.addRoundRect(mRaised, mCorner + mLine, mCorner + mLine, Path.Direction.CW);
        canvas.clipOutPath(mPath);
    }

    /** Pane {@code i} as drawn: a gap in from its place, and clear of the window's outline. */
    private void paneRect(@NonNull DockScene.Pose pose, @NonNull RectF box, int i, @NonNull RectF out) {
        place(pose, box, pose.left(i), pose.top(i), pose.right(i), pose.bottom(i), out);
        out.inset(mLine / 2f, mLine / 2f);
        // Inside an outlined window it keeps the same gap from the outline as from its neighbour.
        float edge = 2f * mLine;
        for (int w = 0; w < DockScene.Pose.WINDOWS; w++) {
            float from = pose.windowX(w);
            if (pose.windowAlpha(w) <= 0f || pose.left(i) < from - EPS || pose.left(i) > from + 1f + EPS) continue;
            out.left = Math.max(out.left, x(pose, box, from) + edge);
            out.top = Math.max(out.top, y(pose, box, 0f) + edge);
            out.bottom = Math.min(out.bottom, y(pose, box, 1f) - edge);
            if (pose.right(i) <= from + 1f + EPS) out.right = Math.min(out.right, x(pose, box, from + 1f) - edge);
        }
    }

    private static final float EPS = 0.001f;

    private static float x(@NonNull DockScene.Pose pose, @NonNull RectF box, float x) {
        return box.centerX() + (x - pose.cameraX()) * box.width() * pose.scale();
    }

    private static float y(@NonNull DockScene.Pose pose, @NonNull RectF box, float y) {
        return box.centerY() + (y - 0.5f) * box.height() * pose.scale();
    }

    private static void place(@NonNull DockScene.Pose pose, @NonNull RectF box, float left, float top, float right,
                              float bottom, @NonNull RectF out) {
        out.set(x(pose, box, left), y(pose, box, top), x(pose, box, right), y(pose, box, bottom));
    }

    private static float clamp(float share) {
        return Math.max(0f, Math.min(1f, share));
    }

    private static int faded(int color, float share) {
        return ColorUtils.setAlphaComponent(color, Math.round((color >>> 24) * clamp(share)));
    }
}
