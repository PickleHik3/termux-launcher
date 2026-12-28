package com.termux.app.chrome;

import android.graphics.Canvas;
import android.graphics.LinearGradient;
import android.graphics.Matrix;
import android.graphics.Paint;
import android.graphics.Rect;
import android.graphics.RectF;
import android.graphics.Shader;
import android.view.View;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import java.util.Collections;
import java.util.Objects;
import java.util.Set;
import java.util.WeakHashMap;

/**
 * The {@link RetroCase} as the chrome wears it: which one, how far it has come in with the
 * Workspace, and every piece of plastic drawn, so no surface has a drawing of its own. A surface
 * draws its glass while {@link #hides} is false and then asks for its piece, which lies over it at
 * {@link #share}. One per window; allocates nothing per draw, and runs nothing by itself.
 */
public final class RetroCaseSkin {

    /** The top edge a lamp above catches, and the foot a key stands on, dp. */
    private static final float EDGE_DP = 1f;
    private static final float FOOT_DP = 2f;

    private final float mDensity;
    @Nullable private RetroCase mCase;
    private float mShare;
    @NonNull private final Set<View> mWearers = Collections.newSetFromMap(new WeakHashMap<>());
    @NonNull private final Paint mFill = new Paint(Paint.ANTI_ALIAS_FLAG);
    @NonNull private final Paint mShade = new Paint(Paint.ANTI_ALIAS_FLAG);
    @NonNull private final Paint mSeam = new Paint(Paint.ANTI_ALIAS_FLAG);
    /** Light from above, dark below, over a unit height; stretched to each slab. */
    @NonNull private final LinearGradient mFall = new LinearGradient(0f, 0f, 0f, 1f,
        new int[] {0x16FFFFFF, 0x00FFFFFF, 0x00000000, 0x2A000000}, new float[] {0f, 0.5f, 0.5f, 1f},
        Shader.TileMode.CLAMP);
    @NonNull private final Matrix mFallAt = new Matrix();
    @NonNull private final RectF mRect = new RectF();

    public RetroCaseSkin(float density) {
        mDensity = density;
        mShade.setShader(mFall);
        mSeam.setStyle(Paint.Style.STROKE);
    }

    /** A view that chooses its inks ahead of its draws, from {@link #inFront}. */
    public interface Inked {
        /** The case in front is another, or none. */
        void onCaseTurned();
    }

    /** The case worn on a Workspace, null for none; whether that changed it. */
    public boolean setCase(@Nullable RetroCase worn) {
        if (Objects.equals(worn, mCase)) return false;
        RetroCase before = inFront();
        mCase = worn;
        redraw(before);
        return true;
    }

    /** How far the stack stands from Home toward a Workspace ({@link WorkspaceGround#share}); per frame of a move. */
    public void setShare(float share) {
        if (share == mShare) return;
        RetroCase before = inFront();
        mShare = share;
        if (mCase != null) redraw(before);
    }

    /** The case, however far it has come in; null for none. */
    @Nullable
    public RetroCase worn() {
        return mCase;
    }

    /** The case where a surface is one or the other and not between: from halfway in. */
    @Nullable
    public RetroCase inFront() {
        return mShare >= 0.5f ? mCase : null;
    }

    /** {@code glassInk} for what is not drawn again on each frame of a slide: the case's print from halfway in. */
    public int inkOn(int glassInk) {
        RetroCase front = inFront();
        return front == null ? glassInk : front.ink;
    }

    /** {@code accent} for the same: the case's lamp from halfway in. */
    public int lampOn(int accent) {
        RetroCase front = inFront();
        return front == null ? accent : front.lit;
    }

    /** How much of the case shows now, 0 for none. */
    public float share() {
        return mCase == null ? 0f : mShare;
    }

    /** Whether nothing under the plastic can be seen. */
    public boolean hides() {
        return share() >= 1f;
    }

    /** {@code view} draws pieces of the case, and is drawn again as it moves. */
    public void follow(@NonNull View view) {
        mWearers.add(view);
    }

    private void redraw(@Nullable RetroCase before) {
        boolean turned = inFront() != before;
        for (View view : mWearers) {
            if (turned && view instanceof Inked) ((Inked) view).onCaseTurned();
            view.invalidate();
        }
    }

    /**
     * A slab of the case, {@code topPx} cut from its top: what a bar or a card is made of; {@code solid} of the way to
     * hiding what is under it, 1 but for the keyboard's ({@link RetroCase#keyboardBed}).
     */
    public void drawSlab(@NonNull Canvas canvas, @NonNull Rect bounds, float radiusPx, int topPx, float solid) {
        RetroCase c = mCase;
        if (c == null || mShare <= 0f) return;
        float edge = EDGE_DP * mDensity;
        mRect.set(bounds.left, bounds.top + topPx, bounds.right, bounds.bottom);
        // The lit edge lies under the bed; through a thinner one it would show as a second layer.
        if (solid >= 1f) round(canvas, radiusPx, c.bedEdge, 1f);
        mRect.top += edge;
        round(canvas, radiusPx, c.bed, solid);
        mFallAt.setScale(1f, Math.max(1f, mRect.height()));
        mFallAt.postTranslate(0f, mRect.top);
        mFall.setLocalMatrix(mFallAt);
        mShade.setAlpha(Math.round(255f * mShare * solid));
        canvas.drawRoundRect(mRect, radiusPx, radiusPx, mShade);
    }

    /** The recess keys stand in: dark at its top, a lit lip at its foot. */
    public void drawWell(@NonNull Canvas canvas, @NonNull RectF at, float radiusPx) {
        RetroCase c = mCase;
        if (c == null || mShare <= 0f) return;
        float edge = EDGE_DP * mDensity;
        mRect.set(at);
        round(canvas, radiusPx, c.bedEdge, c.light ? 1f : 0.7f);
        mRect.bottom -= edge;
        round(canvas, radiusPx, c.bedFoot, 1f);
        mRect.top += edge;
        round(canvas, radiusPx, c.well, 1f);
    }

    /** A key's outline, drawn in {@code paint} where it stands. */
    public interface Shape {
        void draw(@NonNull Canvas canvas, @NonNull Paint paint);
    }

    /** A push-button of {@code shape}, whose bounds are {@code at}: on its foot, or sunk on it while {@code down}. */
    public void drawKey(@NonNull Canvas canvas, @NonNull RectF at, boolean lit, boolean down, @NonNull Shape shape) {
        RetroCase c = mCase;
        float height = at.height();
        float foot = FOOT_DP * mDensity;
        if (c == null || mShare <= 0f || height <= 2f * foot) return;
        float edge = EDGE_DP * mDensity;
        float top = down ? foot : 0f;
        layer(canvas, at, 0f, height, lit ? c.litFoot : c.keyFoot, shape);
        layer(canvas, at, top, height - foot, lit ? c.litEdge : c.keyEdge, shape);
        layer(canvas, at, top + edge, height - foot - edge, lit ? c.lit : c.key, shape);
    }

    /** The dark rim of a lamp that lies flat in the plastic, under it; nothing on dark plastic, where it glows enough. */
    public void drawLampRim(@NonNull Canvas canvas, @NonNull RectF lamp, float radiusPx) {
        RetroCase c = mCase;
        if (c == null || c.litRim == 0 || mShare <= 0f) return;
        float rim = EDGE_DP * mDensity;
        mRect.set(lamp);
        mRect.inset(-rim, -rim);
        round(canvas, radiusPx + rim, c.litRim, 1f);
    }

    /**
     * How far what is printed on a key moves from the middle of its box, px (down positive), to stand in the
     * middle of the face {@link #drawKey} draws: up from the foot, or down onto it while it is pressed.
     */
    public float printShiftPx(boolean down) {
        if (mCase == null) return 0f;
        return (down ? 0.5f : -0.5f) * FOOT_DP * mDensity * mShare;
    }

    /** {@code shape} pressed into {@code height} px from {@code down} px below its own top. */
    private void layer(@NonNull Canvas canvas, @NonNull RectF at, float down, float height, int colour,
                       @NonNull Shape shape) {
        mFill.setColor(colour);
        mFill.setAlpha(Math.round(255f * mShare));
        int saved = canvas.save();
        canvas.translate(0f, down);
        canvas.scale(1f, height / at.height(), 0f, at.top);
        shape.draw(canvas, mFill);
        canvas.restoreToCount(saved);
    }

    /** The dark glass a reading glows on, set into the plastic. */
    public void drawDisplay(@NonNull Canvas canvas, @NonNull RectF at, float radiusPx) {
        RetroCase c = mCase;
        if (c == null || mShare <= 0f || at.isEmpty()) return;
        float edge = EDGE_DP * mDensity;
        mRect.set(at);
        round(canvas, radiusPx, c.bedEdge, c.light ? 1f : 0.7f);
        mRect.bottom -= edge;
        round(canvas, radiusPx, 0xFF000000, 1f);
        mRect.inset(edge, edge);
        round(canvas, Math.max(0f, radiusPx - edge), c.display, 1f);
    }

    /** How thick a pane's cabinet stands round its screen, dp: inside the room its text keeps from the edge. */
    private static final float CABINET_DP = 4f;
    /** The corner of the screen in it, dp. */
    private static final float SCREEN_CORNER_DP = 8f;

    /**
     * The cabinet round a pane's screen: all of {@code width} by {@code height} but the screen, which
     * stands {@code topPx} and {@code bottomPx} in from the bar's side and a cabinet's edge from the
     * others, in a dark seam. Whole wherever the pane shows; {@code shape} is the caller's to keep.
     */
    public void drawCabinet(@NonNull Canvas canvas, @NonNull Cabinet shape, float width, float height,
                            float topPx, float bottomPx, float shown) {
        drawCabinet(canvas, shape, width, height, topPx, bottomPx, 0f, shown);
    }

    /**
     * A cabinet that stands alone, with no pane's frame to cut its corners: even all round, and cut at
     * {@code cornerPx}, which {@link #cabinetCornerPx} makes one with its screen's.
     */
    public void drawCabinet(@NonNull Canvas canvas, @NonNull Cabinet shape, float width, float height, float cornerPx) {
        drawCabinet(canvas, shape, width, height, 0f, 0f, cornerPx, 1f);
    }

    /** The corner of a cabinet that stands alone. */
    public static float cabinetCornerPx(float density) {
        return (SCREEN_CORNER_DP + CABINET_DP) * density;
    }

    private void drawCabinet(@NonNull Canvas canvas, @NonNull Cabinet shape, float width, float height,
                             float topPx, float bottomPx, float outerPx, float shown) {
        RetroCase c = mCase;
        if (c == null) return;
        float side = CABINET_DP * mDensity;
        shape.set(width, height, side, Math.max(topPx, side), Math.max(bottomPx, side), SCREEN_CORNER_DP * mDensity,
            outerPx);
        int alpha = Math.round(255f * Math.max(0f, Math.min(1f, shown)));
        mFill.setColor(c.bed);
        mFill.setAlpha(alpha);
        canvas.drawPath(shape.mPath, mFill);
        mSeam.setColor(c.seam);
        mSeam.setAlpha(alpha);
        mSeam.setStrokeWidth(EDGE_DP * mDensity);
        canvas.drawRoundRect(shape.mScreen, shape.mCorner, shape.mCorner, mSeam);
    }

    /** One pane's cabinet as last cut; cut again only when its size moves. */
    public static final class Cabinet {
        @NonNull private final android.graphics.Path mPath = new android.graphics.Path();
        @NonNull private final RectF mScreen = new RectF();
        private float mWidth = -1f;
        private float mHeight;
        private float mCorner;
        private float mOuter;

        private void set(float width, float height, float side, float top, float bottom, float corner, float outer) {
            if (width == mWidth && height == mHeight && corner == mCorner && outer == mOuter && mScreen.left == side
                && mScreen.top == top && mScreen.bottom == height - bottom) return;
            mWidth = width;
            mHeight = height;
            mCorner = corner;
            mOuter = outer;
            mScreen.set(side, top, width - side, height - bottom);
            mPath.rewind();
            mPath.setFillType(android.graphics.Path.FillType.EVEN_ODD);
            mPath.addRoundRect(0f, 0f, width, height, outer, outer, android.graphics.Path.Direction.CW);
            mPath.addRoundRect(mScreen, corner, corner, android.graphics.Path.Direction.CW);
        }
    }

    private void round(@NonNull Canvas canvas, float radiusPx, int colour, float alpha) {
        mFill.setColor(colour);
        mFill.setAlpha(Math.round(255f * alpha * mShare));
        canvas.drawRoundRect(mRect, radiusPx, radiusPx, mFill);
    }
}
