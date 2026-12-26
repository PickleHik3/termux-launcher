package com.termux.app.controlbar;

import android.graphics.Canvas;
import android.graphics.ColorFilter;
import android.graphics.CornerPathEffect;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.PixelFormat;
import android.graphics.drawable.Drawable;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.core.graphics.ColorUtils;

/**
 * The navigation item's glyph: four arrows, or one line. It leans the way {@link NavigationMotion}
 * says. The arrow on that side reaches out, grows and takes the accent while the others draw in and
 * fade; the line stretches sideways towards it, or bends into an arrowhead up or down. At rest the
 * arrows are Material's {@code open_with}, stroke for stroke. The bar's drawers draw it like any tool's
 * icon; the view gives it its room ({@link #setRoom}) and asks for its frames.
 */
final class NavigationGlyph extends Drawable {

    /** Material's {@code open_with} on its 960 grid, from the centre: the stem's start, the tip, the head's arms, the stroke. */
    private static final float GRID = 960f;
    private static final float STEM = 120f;
    private static final float TIP = 343f;
    private static final float ARM = 113f;
    private static final float STROKE = 80f;
    /** The arrow heading the user's way: how much further it reaches, dp, and how much its head and stroke grow. */
    private static final float REACH_DP = 6f;
    private static final float HEAD_GROWS = 0.35f;
    private static final float STROKE_GROWS = 0.35f;
    /** The other arrows meanwhile: how far they draw in and how much ink they lose. */
    private static final float OTHERS_DRAW_IN = 0.22f;
    private static final float OTHERS_FADE = 0.6f;

    /** The line: its thickness, its share of the item's width and the lengths that is held to, dp. */
    private static final float LINE_DP = 4f;
    private static final float LINE_SHARE = 0.6f;
    private static final float LINE_LEAST_DP = 22f;
    private static final float LINE_MOST_DP = 72f;
    /** Sideways: how far the leading end reaches, dp, the trailing end's share of it, and how thin that end gets. */
    private static final float STRETCH_DP = 12f;
    private static final float TRAIL = 0.3f;
    private static final float TRAIL_THINS = 0.5f;
    /** Up or down: the bend's height at most, dp and as a share of the half length; the ends' part of it; how the ends draw in. */
    private static final float BEND_DP = 12f;
    private static final float BEND_SHARE = 0.75f;
    private static final float BEND_ENDS = 0.4f;
    private static final float BEND_DRAWS_IN = 0.15f;

    private static final JoystickSteps.Dir[] WAYS =
        {JoystickSteps.Dir.UP, JoystickSteps.Dir.RIGHT, JoystickSteps.Dir.DOWN, JoystickSteps.Dir.LEFT};

    @NonNull private final NavigationMotion mMotion;
    private float mDensity;
    @NonNull private final Paint mStroke = new Paint(Paint.ANTI_ALIAS_FLAG);
    @NonNull private final Paint mFill = new Paint(Paint.ANTI_ALIAS_FLAG);
    @NonNull private final Path mPath = new Path();
    private int mInk = 0xFFFFFFFF;
    private int mAccent = 0xFFFFFFFF;
    private int mAlpha = 255;
    private boolean mLine;
    private float mRoomWidth;
    private float mRoomHeight;
    private float mCornerPx;

    NavigationGlyph(@NonNull NavigationMotion motion, float density) {
        mMotion = motion;
        mDensity = density;
        mStroke.setStyle(Paint.Style.STROKE);
        mStroke.setStrokeCap(Paint.Cap.ROUND);
        mStroke.setStrokeJoin(Paint.Join.ROUND);
    }

    void setDensity(float density) {
        mDensity = density;
    }

    /** One line in place of the four arrows; whether that changed anything. */
    boolean setLine(boolean line) {
        if (mLine == line) return false;
        mLine = line;
        return true;
    }

    /**
     * The item's cell, which the glyph stays inside, and {@code round}: how round the Dock's own
     * pieces are, 0 (square) to 1 (round ends). The line's ends are as round.
     */
    void setRoom(float widthPx, float heightPx, float round, int accent) {
        mRoomWidth = widthPx;
        mRoomHeight = heightPx;
        mAccent = accent;
        float corner = Math.max(0f, Math.min(1f, round)) * LINE_DP * mDensity / 2f;
        if (corner == mCornerPx) return;
        mCornerPx = corner;
        mFill.setPathEffect(corner > 0f ? new CornerPathEffect(corner) : null);
    }

    @Override
    public void draw(@NonNull Canvas canvas) {
        int save = canvas.save();
        canvas.translate(getBounds().exactCenterX(), getBounds().exactCenterY());
        if (mLine) drawLine(canvas);
        else drawArrows(canvas);
        canvas.restoreToCount(save);
    }

    private void drawArrows(@NonNull Canvas canvas) {
        float unit = getBounds().width() / GRID;
        float lean = Math.min(1f, Math.abs(mMotion.x()) + Math.abs(mMotion.y()));
        for (int i = 0; i < WAYS.length; i++) {
            float own = mMotion.amount(WAYS[i]);
            // What the lean takes from the arrows it is not on; an arrow it is leaving keeps its part.
            float others = Math.max(0f, lean - own);
            float half = (i % 2 == 0 ? mRoomHeight : mRoomWidth) / 2f;
            float stroke = STROKE * unit * (1f + STROKE_GROWS * own);
            float tip = TIP * unit;
            float reach = Math.max(0f, Math.min(REACH_DP * mDensity, half - tip - stroke / 2f));
            float out = tip * (1f - OTHERS_DRAW_IN * others) + reach * own;
            float arm = ARM * unit * (1f + HEAD_GROWS * own);
            mPath.rewind();
            mPath.moveTo(-arm, -out + arm);
            mPath.lineTo(0f, -out);
            mPath.lineTo(arm, -out + arm);
            mPath.moveTo(0f, -STEM * unit);
            mPath.lineTo(0f, -out);
            mStroke.setStrokeWidth(stroke);
            mStroke.setColor(ink(own, 1f - OTHERS_FADE * others));
            canvas.drawPath(mPath, mStroke);
            canvas.rotate(90f);
        }
    }

    private void drawLine(@NonNull Canvas canvas) {
        float x = mMotion.x();
        float y = mMotion.y();
        float across = Math.abs(x);
        float up = Math.abs(y);
        float thick = LINE_DP * mDensity;
        float half = Math.max(LINE_LEAST_DP * mDensity,
            Math.min(LINE_MOST_DP * mDensity, mRoomWidth * LINE_SHARE)) / 2f;
        float stretch = Math.max(0f, Math.min(STRETCH_DP * mDensity, mRoomWidth / 2f - half));
        float ends = half * (1f - BEND_DRAWS_IN * up);
        float left = -ends + stretch * (x < 0f ? x : x * TRAIL);
        float right = ends + stretch * (x > 0f ? x : x * TRAIL);
        float thin = thick * (1f - TRAIL_THINS * Math.min(1f, across)) / 2f;
        float leftHalf = x > 0f ? thin : thick / 2f;
        float rightHalf = x < 0f ? thin : thick / 2f;
        float middleHalf = (leftHalf + rightHalf) / 2f;
        float bend = Math.max(0f, Math.min(Math.min(BEND_DP * mDensity, half * BEND_SHARE), mRoomHeight / 2f - thick));
        float middle = (left + right) / 2f;
        float tip = bend * (1f - BEND_ENDS) * y;
        float tail = -bend * BEND_ENDS * y;
        // Each arm is as thick bent as straight, its end cut square to it.
        float run = (right - left) / 2f;
        float rise = tail - tip;
        float arm = Math.max(1f, (float) Math.hypot(run, rise));
        float sin = rise / arm;
        float cos = run / arm;
        float mitre = middleHalf / Math.max(0.5f, cos);
        mPath.rewind();
        mPath.moveTo(left - sin * leftHalf, tail - cos * leftHalf);
        if (up > 0f) mPath.lineTo(middle, tip - mitre);
        mPath.lineTo(right + sin * rightHalf, tail - cos * rightHalf);
        mPath.lineTo(right - sin * rightHalf, tail + cos * rightHalf);
        if (up > 0f) mPath.lineTo(middle, tip + mitre);
        mPath.lineTo(left + sin * leftHalf, tail + cos * leftHalf);
        mPath.close();
        mFill.setColor(ink(Math.min(1f, across + up), 1f));
        canvas.drawPath(mPath, mFill);
    }

    /** The bar's ink on its way to the accent by {@code lit}, at {@code strength} of its alpha. */
    private int ink(float lit, float strength) {
        int color = ColorUtils.blendARGB(mInk, mAccent, Math.max(0f, Math.min(1f, lit)));
        return ColorUtils.setAlphaComponent(color, Math.round(((color >>> 24) & 0xFF) * strength * mAlpha / 255f));
    }

    /** The drawers ink every tool with its tint; a glyph drawn each frame needs no filter for it. */
    @Override
    public void setTint(int tint) {
        mInk = tint;
    }

    @Override
    public void setAlpha(int alpha) {
        mAlpha = alpha;
    }

    @Override
    public void setColorFilter(@Nullable ColorFilter filter) {
    }

    @Override
    public int getOpacity() {
        return PixelFormat.TRANSLUCENT;
    }
}
