package com.termux.app.controlbar;

import android.graphics.Canvas;
import android.graphics.LinearGradient;
import android.graphics.Matrix;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.graphics.Shader;
import android.graphics.Typeface;
import android.os.Build;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.core.graphics.ColorUtils;

/**
 * Draws the Workspaces reel: the Place block alone in the Dock ({@link WorkspaceReelGeometry} has
 * its numbers). Canvas only: the glyph paths and paints are built once, a draw moves and scales
 * the canvas per station and allocates nothing; nothing here repaints on its own.
 */
final class WorkspaceReelDrawer {

    /** The glyphs' viewBox, and how the 28 x 26 viewport fits it (xMidYMid meet). */
    private static final float VIEW_W = 30f;
    private static final float VIEW_H = 28f;
    private static final float GLYPH_FIT = Math.min(28f / VIEW_W, 26f / VIEW_H);
    private static final float STROKE = 1.7f;
    private static final float CHEVRON_STROKE = 1.6f;
    private static final float NUMBER_SIZE = 12f;
    private static final float NUMBER_SIZE_WIDE = 9f;
    private static final float NUMBER_X = 20f;
    private static final float NUMBER_BASELINE = 18.5f;
    private static final float[] MASK_STOPS = {0f, WorkspaceReelGeometry.EDGE_FADE,
        1f - WorkspaceReelGeometry.EDGE_FADE, 1f};

    @NonNull private final BarDrawKit mKit;
    @NonNull private final Paint mStroke = new Paint(Paint.ANTI_ALIAS_FLAG);
    @NonNull private final Paint mChevron = new Paint(Paint.ANTI_ALIAS_FLAG);
    @NonNull private final Paint mNumber = new Paint(Paint.ANTI_ALIAS_FLAG);
    @NonNull private final Path mHouse = new Path();
    @NonNull private final Path mTerminal = new Path();
    @NonNull private final Path mChevronPath = new Path();
    @NonNull private final Matrix mMask = new Matrix();
    @NonNull private final RectF mReel = new RectF();
    @NonNull private final RectF mTint = new RectF();
    @Nullable private Shader mShader;
    private int mShaderInk;
    @NonNull private String[] mNumbers = new String[0];
    private int mFirstLevel;
    private WorkspaceReelGeometry.Shape mShape = WorkspaceReelGeometry.Shape.SQUARE;
    private boolean mVertical = true;
    private int mDir = 1;
    private float mUnit = 1f;

    WorkspaceReelDrawer(@NonNull BarDrawKit kit) {
        mKit = kit;
        for (Paint paint : new Paint[] {mStroke, mChevron}) {
            paint.setStyle(Paint.Style.STROKE);
            paint.setStrokeCap(Paint.Cap.ROUND);
            paint.setStrokeJoin(Paint.Join.ROUND);
        }
        mStroke.setStrokeWidth(STROKE);
        mChevron.setStrokeWidth(CHEVRON_STROKE);
        mNumber.setStyle(Paint.Style.FILL);
        mNumber.setTextAlign(Paint.Align.CENTER);
        mNumber.setTypeface(Build.VERSION.SDK_INT >= Build.VERSION_CODES.P
            ? Typeface.create(Typeface.DEFAULT, 550, false) : Typeface.DEFAULT);
        mHouse.moveTo(4f, 12f);
        mHouse.lineTo(15f, 3f);
        mHouse.lineTo(26f, 12f);
        mHouse.lineTo(26f, 24f);
        mHouse.lineTo(19f, 24f);
        mHouse.lineTo(19f, 16f);
        mHouse.lineTo(11f, 16f);
        mHouse.lineTo(11f, 24f);
        mHouse.lineTo(4f, 24f);
        mHouse.close();
        mTerminal.addRoundRect(2f, 4f, 28f, 24f, 4.5f, 4.5f, Path.Direction.CW);
        mChevronPath.moveTo(7f, 10f);
        mChevronPath.lineTo(11f, 14f);
        mChevronPath.lineTo(7f, 18f);
    }

    /**
     * Stands the reel in {@code block}: its shape by {@code cells} and {@code lines}, drawn at the
     * design's proportion from the block's start (the chip stands from its span's start, as Home's
     * badge does) and centred up and down, scaled to the block's short side. Travel is along
     * y for the tall reel and x for the wide one; the square one goes along x when
     * {@code squareSideways} (the landscape rail). {@code rtl} mirrors a horizontal reel's order.
     */
    void place(@NonNull RectF block, int cells, int lines, boolean squareSideways, boolean rtl) {
        mShape = WorkspaceReelGeometry.shapeOf(cells, lines);
        mVertical = WorkspaceReelGeometry.vertical(mShape, squareSideways);
        mDir = !mVertical && rtl ? -1 : 1;
        if (mShape.flat()) {
            // Every place along the block, the row or column as thick as the square reel is tall.
            float cross = Math.max(0f, Math.min(mVertical ? block.width() : block.height(),
                mKit.dp(WorkspaceReelGeometry.SHORT_SIDE)));
            mUnit = cross / WorkspaceReelGeometry.SHORT_SIDE;
            if (mVertical) {
                mReel.set(block.centerX() - cross / 2f, block.top, block.centerX() + cross / 2f, block.bottom);
            } else {
                mReel.set(block.left, block.centerY() - cross / 2f, block.right, block.centerY() + cross / 2f);
            }
            return;
        }
        mUnit = WorkspaceReelGeometry.unitPx(mShape, block.width(), block.height());
        float w = mShape.width * mUnit;
        float h = mShape.height * mUnit;
        float left = rtl ? block.right - w : block.left;
        mReel.set(left, block.centerY() - h / 2f, left + w, block.centerY() + h / 2f);
    }

    /** The reel's rectangle in the block, empty before {@link #place}. */
    @NonNull
    RectF rect() {
        return mReel;
    }

    /** The reel's corner as it is drawn: its own, half its smaller side at most. */
    float cornerPx() {
        return Math.min(WorkspaceReelGeometry.CORNER * mUnit, Math.min(mReel.width(), mReel.height()) / 2f);
    }

    boolean vertical() {
        return mVertical;
    }

    int dir() {
        return mDir;
    }

    /** Px per design px. */
    float unit() {
        return mUnit;
    }

    /** The cylinder's radius of the shape in front, design px. */
    float radius() {
        return mShape.radius;
    }

    /**
     * The stations are the levels {@code first} to {@code first + count - 1}: Home at 0, a
     * Workspace at its number. Builds the numbers' text once per change, not per draw.
     */
    void setStations(int first, int count, int displayLevel) {
        if (first == mFirstLevel && count == mNumbers.length && displayLevel == mDisplayLevel) return;
        mFirstLevel = first;
        mDisplayLevel = displayLevel;
        mNumbers = stationLabels(first, count, displayLevel);
    }

    /**
     * The numbers on {@code count} stations from level {@code first}: each place's shown number,
     * none on Home (level 0) or on the Display place at {@code displayLevel} (0 for none).
     */
    @NonNull
    static String[] stationLabels(int first, int count, int displayLevel) {
        String[] labels = new String[Math.max(0, count)];
        for (int i = 0; i < labels.length; i++) {
            int shown = ControlBarRows.shown(first + i, displayLevel);
            labels[i] = shown > 0 ? String.valueOf(shown) : "";
        }
        return labels;
    }

    /** The Display place's level (ADR 0055), 0 for none: its station is a screen with no number. */
    private int mDisplayLevel;

    /** {@code (x, y)}'s distance from the reel's centre along its axis, design px, on the screen's side. */
    float alongOf(float x, float y) {
        return (mVertical ? y - mReel.centerY() : x - mReel.centerX()) / mUnit;
    }

    /** Whether every place stands side by side (a row or a column), with no reel to turn. */
    boolean flat() {
        return mShape.flat();
    }

    /** The station a touch at {@code (x, y)} lands on, or -1. */
    int stationAt(float x, float y, @NonNull WorkspaceReelMotion motion) {
        if (mReel.isEmpty() || !mReel.contains(x, y)) return -1;
        if (mShape.flat()) {
            float length = mVertical ? mReel.height() : mReel.width();
            float along = mVertical ? y - mReel.top : mDir > 0 ? x - mReel.left : mReel.right - x;
            return WorkspaceReelGeometry.flatStationAt(along, length, motion.count());
        }
        float half = (mVertical ? WorkspaceReelGeometry.STATION_HEIGHT : WorkspaceReelGeometry.STATION_WIDTH) / 2f;
        return WorkspaceReelGeometry.stationAt(alongOf(x, y), motion.position(), motion.count(),
            mShape.radius, half, mDir);
    }

    /** The container (the badge's own glass over {@code backing}, so the scheme and the ink follow), then the stations. */
    void draw(@NonNull Canvas canvas, @NonNull WorkspaceReelMotion motion, int backing) {
        if (mReel.isEmpty()) return;
        float corner = cornerPx();
        mKit.capsule.drawFill(canvas, mReel, corner, backing);
        mKit.fill.setColor(ColorUtils.setAlphaComponent(mKit.accent, PlacePill.TINT_ALPHA));
        canvas.drawRoundRect(mReel, corner, corner, mKit.fill);
        mKit.capsule.drawFinish(canvas, mReel, corner, mKit.ink, CapsuleLook.Role.PLACE);
        if (mShape.flat()) {
            drawFlat(canvas, motion);
            return;
        }
        if (mShader == null || mShaderInk != mKit.ink) {
            int opaque = mKit.ink | 0xFF000000;
            int clear = mKit.ink & 0x00FFFFFF;
            mShader = new LinearGradient(0f, 0f, 1f, 0f, new int[] {clear, opaque, opaque, clear}, MASK_STOPS,
                Shader.TileMode.CLAMP);
            mShaderInk = mKit.ink;
        }
        float position = motion.position();
        int last = motion.count() - 1;
        int from = Math.max(0, (int) Math.ceil(position - WorkspaceReelGeometry.VISIBLE_RANGE));
        int to = Math.min(last, (int) Math.floor(position + WorkspaceReelGeometry.VISIBLE_RANGE));
        float radius = mShape.radius;
        float cx = mReel.centerX();
        float cy = mReel.centerY();
        float axisStart = mVertical ? mReel.top : mReel.left;
        float axisLength = mVertical ? mReel.height() : mReel.width();
        int inkAlpha = android.graphics.Color.alpha(mKit.ink);
        // Back to front: the farther stations first, the front one last.
        for (int pass = 0; pass < 2; pass++) {
            for (int i = from; i <= to; i++) {
                float d = i - position;
                if ((Math.abs(d) < 0.5f) != (pass == 1)) continue;
                int alpha = Math.round(inkAlpha * WorkspaceReelGeometry.alpha(d));
                if (alpha <= 0) continue;
                float offset = mDir * WorkspaceReelGeometry.offset(d, radius) * mUnit;
                float cross = WorkspaceReelGeometry.crossScale(d, radius) * mUnit * GLYPH_FIT;
                float along = WorkspaceReelGeometry.alongScale(d, radius) * mUnit * GLYPH_FIT;
                canvas.save();
                if (mVertical) {
                    canvas.translate(cx, cy + offset);
                    canvas.scale(cross, along);
                } else {
                    canvas.translate(cx + offset, cy);
                    canvas.scale(along, cross);
                }
                canvas.translate(-VIEW_W / 2f, -VIEW_H / 2f);
                // The edge fade is the reel's: a gradient over the reel's axis, in this station's own space.
                float centreAxis = mVertical ? cy + offset : cx + offset;
                float localCentre = mVertical ? VIEW_H / 2f : VIEW_W / 2f;
                float start = localCentre + (axisStart - centreAxis) / along;
                float length = axisLength / along;
                if (mVertical) {
                    mMask.setRotate(90f);
                    mMask.preScale(length, 1f);
                    mMask.postTranslate(0f, start);
                } else {
                    mMask.setScale(length, 1f);
                    mMask.postTranslate(start, 0f);
                }
                mShader.setLocalMatrix(mMask);
                mStroke.setShader(mShader);
                mChevron.setShader(mShader);
                mNumber.setShader(mShader);
                mStroke.setAlpha(alpha);
                mChevron.setAlpha(alpha);
                mNumber.setAlpha(alpha);
                drawGlyph(canvas, mFirstLevel + i, i);
                canvas.restore();
            }
        }
        mStroke.setShader(null);
        mChevron.setShader(null);
        mNumber.setShader(null);
    }

    /** A place that is not in front, in a row or column: this share of the ink. */
    private static final float FLAT_AWAY_ALPHA = 0.55f;
    /** The mark behind the place in front, in a row or column. */
    private static final int FLAT_FRONT_ALPHA = 44;

    /**
     * Every place side by side, each in an equal share of the row or column: the one in front on
     * a quiet mark, which slides as the place changes; the others a little quieter.
     */
    private void drawFlat(@NonNull Canvas canvas, @NonNull WorkspaceReelMotion motion) {
        int count = Math.max(1, motion.count());
        float length = mVertical ? mReel.height() : mReel.width();
        float slot = length / count;
        float cross = mVertical ? mReel.width() : mReel.height();
        float scale = Math.min(mUnit * GLYPH_FIT, slot * 0.9f / (mVertical ? VIEW_H : VIEW_W));
        float position = motion.position();
        float inset = mKit.dp(3f);
        float front = slotCentre(position, slot);
        if (mVertical) {
            mTint.set(mReel.left + inset, front - slot / 2f + inset, mReel.right - inset, front + slot / 2f - inset);
        } else {
            mTint.set(front - slot / 2f + inset, mReel.top + inset, front + slot / 2f - inset, mReel.bottom - inset);
        }
        float tintCorner = Math.min(mTint.width(), mTint.height()) / 2f;
        mKit.fill.setColor(ColorUtils.setAlphaComponent(mKit.ink, FLAT_FRONT_ALPHA));
        canvas.drawRoundRect(mTint, tintCorner, tintCorner, mKit.fill);
        int inkAlpha = android.graphics.Color.alpha(mKit.ink);
        int lit = Math.round(position);
        mStroke.setShader(null);
        mChevron.setShader(null);
        mNumber.setShader(null);
        for (int i = 0; i < count; i++) {
            int alpha = i == lit ? inkAlpha : Math.round(inkAlpha * FLAT_AWAY_ALPHA);
            mStroke.setColor(mKit.ink);
            mChevron.setColor(mKit.ink);
            mNumber.setColor(mKit.ink);
            mStroke.setAlpha(alpha);
            mChevron.setAlpha(alpha);
            mNumber.setAlpha(alpha);
            float centre = slotCentre(i, slot);
            canvas.save();
            if (mVertical) canvas.translate(mReel.centerX(), centre);
            else canvas.translate(centre, mReel.centerY());
            canvas.scale(scale, scale);
            canvas.translate(-VIEW_W / 2f, -VIEW_H / 2f);
            drawGlyph(canvas, mFirstLevel + i, i);
            canvas.restore();
        }
    }

    /** The centre along the row or column of place {@code station} (it may be between two). */
    private float slotCentre(float station, float slot) {
        if (mVertical) return mReel.top + (station + 0.5f) * slot;
        return mDir > 0 ? mReel.left + (station + 0.5f) * slot : mReel.right - (station + 0.5f) * slot;
    }

    private void drawGlyph(@NonNull Canvas canvas, int level, int index) {
        if (level == 0) {
            canvas.drawPath(mHouse, mStroke);
            return;
        }
        canvas.drawPath(mTerminal, mStroke);
        // The Display place: the screen alone, no prompt and no number.
        if (level == mDisplayLevel) return;
        canvas.drawPath(mChevronPath, mChevron);
        if (index >= mNumbers.length) return;
        mNumber.setTextSize(level > 9 ? NUMBER_SIZE_WIDE : NUMBER_SIZE);
        canvas.drawText(mNumbers[index], NUMBER_X, NUMBER_BASELINE, mNumber);
    }
}
