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
    /** Px per design px: the glyphs' size, the corner, the arrows. */
    private float mUnit = 1f;
    /** Px per design px along the reel's axis: where the stations stand and how far a drag turns it. */
    private float mAlong = 1f;
    /** The corner the Dock gives the reel, px; negative while it keeps its own. */
    private float mCornerPx = -1f;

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
     * Stands the reel in {@code block}: its shape by {@code cells} and {@code lines}, from the
     * block's start (the chip stands from its span's start, as Home's badge does). Its glyphs are
     * scaled to what the block allows at the design's proportion ({@link WorkspaceReelGeometry#unitPx});
     * a reel that turns up and down stands the block's whole height, its stations spread along it.
     * Travel is along y but for the square one when {@code squareSideways} (the landscape rail),
     * which keeps the design's proportion. {@code rtl} mirrors a horizontal reel's order.
     */
    void place(@NonNull RectF block, float widthDp, int lines, boolean squareSideways, boolean rtl) {
        mShape = WorkspaceReelGeometry.shapeOf(widthDp, lines);
        mRail.setEmpty();
        mWords.setEmpty();
        mVertical = WorkspaceReelGeometry.vertical(mShape, squareSideways);
        mDir = !mVertical && rtl ? -1 : 1;
        if (mShape.flat()) {
            // Every place along the block, the row or column as thick as the square reel is tall.
            float cross = Math.max(0f, Math.min(mVertical ? block.width() : block.height(),
                mKit.dp(WorkspaceReelGeometry.SHORT_SIDE)));
            mUnit = cross / WorkspaceReelGeometry.SHORT_SIDE;
            mAlong = mUnit;
            if (mVertical) {
                mReel.set(block.centerX() - cross / 2f, block.top, block.centerX() + cross / 2f, block.bottom);
            } else {
                mReel.set(block.left, block.centerY() - cross / 2f, block.right, block.centerY() + cross / 2f);
            }
            mTurn.set(mReel);
            return;
        }
        mUnit = WorkspaceReelGeometry.unitPx(mShape, block.width(), block.height());
        float w = mShape.width * mUnit;
        // A reel that turns up and down stands its block's whole height (spec: the reel "fills the
        // tile's height"): its glyphs keep the size its width allows, and the stations spread along
        // the rest.
        float h = mVertical ? block.height() : mShape.height * mUnit;
        mAlong = mVertical ? h / mShape.height : mUnit;
        float left = rtl ? block.right - w : block.left;
        mTurn.set(left, block.centerY() - h / 2f, left + w, block.centerY() + h / 2f);
        mReel.set(mTurn);
        if (mShape != WorkspaceReelGeometry.Shape.NAME) return;
        // The container runs on past the turning part: the name, then the rail of dots at its end.
        float width = Math.min(block.width(), mKit.dp(WorkspaceReelGeometry.NAME_MOST_DP));
        if (rtl) mReel.left = mReel.right - width;
        else mReel.right = mReel.left + width;
        int dots = mNumbers.length <= MOST_DOTS ? mNumbers.length : 0;
        float pitch = mKit.dp(DOT_DP + DOT_GAP_DP);
        float end = mKit.dp(NAME_END_DP);
        float rail = dots <= 1 ? 0f : dots * pitch;
        // The name comes first: the rail stands only where the name keeps its least room beside it.
        if (width - mTurn.width() - rail - 2f * end < mKit.dp(NAME_WORDS_LEAST_DP)) rail = 0f;
        if (rtl) {
            if (rail > 0f) mRail.set(mReel.left + end, mReel.top, mReel.left + end + rail, mReel.bottom);
            mWords.set((rail > 0f ? mRail.right : mReel.left) + end, mReel.top, mTurn.left, mReel.bottom);
        } else {
            if (rail > 0f) mRail.set(mReel.right - end - rail, mReel.top, mReel.right - end, mReel.bottom);
            mWords.set(mTurn.right, mReel.top, (rail > 0f ? mRail.left : mReel.right) - end, mReel.bottom);
        }
    }

    /** A dot of the name form's rail and the air between two, dp; past {@link #MOST_DOTS} places the rail is left out. */
    private static final float DOT_DP = 4f;
    private static final float DOT_GAP_DP = 5f;
    private static final int MOST_DOTS = 8;
    /** The room the name keeps before the rail is left out, dp. */
    private static final float NAME_WORDS_LEAST_DP = 84f;
    /** After the rail, and between the name and the rail, dp. */
    private static final float NAME_END_DP = 10f;
    /** The part that turns: the whole reel, but in the name form its square at the start. */
    @NonNull private final RectF mTurn = new RectF();
    /** The name form's rail of dots and the room its words have; empty in the other forms. */
    @NonNull private final RectF mRail = new RectF();
    @NonNull private final RectF mWords = new RectF();
    /** The place in front by name, and that name as last cut to its room. */
    @NonNull private String mName = "";
    @NonNull private String mNameShown = "";
    private float mNameRoom = -1f;
    @NonNull private final Paint.FontMetrics mMetrics = new Paint.FontMetrics();

    /** The place in front by name ("Home", a Workspace's name, "Workspace 2"), which the name form writes. */
    void setName(@NonNull String name) {
        if (name.equals(mName)) return;
        mName = name;
        mNameRoom = -1f;
    }

    /** The reel's rectangle in the block, empty before {@link #place}. */
    @NonNull
    RectF rect() {
        return mReel;
    }

    /** The reel's corner, concentric with the Dock card's ({@code ConcentricCorner}); negative for its own. */
    void setCornerPx(float cornerPx) {
        mCornerPx = cornerPx;
    }

    /** The reel's corner as it is drawn: the one set, else its own, half its smaller side at most. */
    float cornerPx() {
        float corner = mCornerPx < 0f ? WorkspaceReelGeometry.CORNER * mUnit : mCornerPx;
        return Math.min(corner, Math.min(mReel.width(), mReel.height()) / 2f);
    }

    boolean vertical() {
        return mVertical;
    }

    int dir() {
        return mDir;
    }

    /** Px per design px along the reel's axis: a drag of this many px turns it one design px. */
    float alongUnit() {
        return mAlong;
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
        return (mVertical ? y - mTurn.centerY() : x - mTurn.centerX()) / mAlong;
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
        // The name form: a dot goes to its place; the name is the place in front.
        if (!mRail.isEmpty() && x >= mRail.left - mKit.dp(DOT_GAP_DP) && x <= mRail.right + mKit.dp(DOT_GAP_DP)) {
            float along = mWords.right <= mTurn.left ? mRail.right - x : x - mRail.left;
            return WorkspaceReelGeometry.flatStationAt(Math.max(0f, Math.min(mRail.width(), along)), mRail.width(),
                motion.count());
        }
        if (!mTurn.contains(x, y)) return -1;
        float half = (mVertical ? WorkspaceReelGeometry.STATION_HEIGHT : WorkspaceReelGeometry.STATION_WIDTH) / 2f;
        return WorkspaceReelGeometry.stationAt(alongOf(x, y), motion.position(), motion.count(),
            mShape.radius, half, mDir);
    }

    @NonNull private final com.termux.app.chrome.RetroCaseSkin.Shape mKeyShape =
        (canvas, paint) -> canvas.drawRoundRect(mReel, cornerPx(), cornerPx(), paint);

    /** The container (the badge's own glass over {@code backing}, so the scheme and the ink follow), then the stations. */
    void draw(@NonNull Canvas canvas, @NonNull WorkspaceReelMotion motion, int backing) {
        if (mReel.isEmpty()) return;
        float corner = cornerPx();
        // The reel wears the bar's piece corner on all four corners, wherever it stands.
        com.termux.app.chrome.RetroCaseSkin plastic = mKit.plastic();
        if (plastic == null || !plastic.hides()) {
            mKit.fill.setColor(mKit.onGlass(ColorUtils.setAlphaComponent(mKit.accent, PlacePill.TINT_ALPHA)));
            mKit.capsule.drawFill(canvas, mReel, corner, backing);
            canvas.drawRoundRect(mReel, corner, corner, mKit.fill);
            mKit.capsule.drawFinish(canvas, mReel, corner, mKit.ink, CapsuleLook.Role.PLACE);
        }
        if (plastic != null) plastic.drawPiece(canvas, mReel, com.termux.app.chrome.RetroCaseSkin.Piece.BADGE, false, false,
            mKeyShape);
        if (mShape.flat()) {
            drawFlat(canvas, motion);
            return;
        }
        int kept = mKit.keptInk(mKit.ownInk);
        if (mShader == null || mShaderInk != kept) {
            int opaque = kept | 0xFF000000;
            int clear = kept & 0x00FFFFFF;
            mShader = new LinearGradient(0f, 0f, 1f, 0f, new int[] {clear, opaque, opaque, clear}, MASK_STOPS,
                Shader.TileMode.CLAMP);
            mShaderInk = kept;
        }
        float position = motion.position();
        int last = motion.count() - 1;
        int from = Math.max(0, (int) Math.ceil(position - WorkspaceReelGeometry.VISIBLE_RANGE));
        int to = Math.min(last, (int) Math.floor(position + WorkspaceReelGeometry.VISIBLE_RANGE));
        float radius = mShape.radius;
        float cx = mTurn.centerX();
        float cy = mTurn.centerY();
        float axisStart = mVertical ? mTurn.top : mTurn.left;
        float axisLength = mVertical ? mTurn.height() : mTurn.width();
        int inkAlpha = android.graphics.Color.alpha(mKit.ink);
        // One line has no room for the neighbours: they show only in a turn, arrows at rest.
        boolean oneLine = WorkspaceReelGeometry.oneLine(mShape);
        float neighbours = oneLine ? WorkspaceReelGeometry.neighbourShare(position) : 1f;
        // Back to front: the farther stations first, the front one last.
        for (int pass = 0; pass < 2; pass++) {
            for (int i = from; i <= to; i++) {
                float d = i - position;
                if ((Math.abs(d) < 0.5f) != (pass == 1)) continue;
                int alpha = Math.round(inkAlpha * WorkspaceReelGeometry.alpha(d) * (pass == 1 ? 1f : neighbours));
                if (alpha <= 0) continue;
                float offset = mDir * WorkspaceReelGeometry.offset(d, radius) * mAlong;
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
        if (oneLine && neighbours < 1f) drawArrows(canvas, position, last, Math.round(inkAlpha * ARROW_ALPHA * (1f - neighbours)));
        if (mShape == WorkspaceReelGeometry.Shape.NAME) drawName(canvas, motion);
    }

    /** The arrows' share of the ink, their half width and their height, design px, and their air from the reel's edge. */
    private static final float ARROW_ALPHA = 0.5f;
    private static final float ARROW_HALF = 3.2f;
    private static final float ARROW_HEIGHT = 2.2f;
    private static final float ARROW_EDGE = 2.6f;

    /** A small arrow at each end of a one-line reel that has a place past it: up for the one before, down for the one after. */
    private void drawArrows(@NonNull Canvas canvas, float position, int last, int alpha) {
        if (alpha <= 0 || !mVertical) return;
        int front = Math.round(position);
        mChevron.setColor(mKit.ink);
        mChevron.setAlpha(alpha);
        float width = mChevron.getStrokeWidth();
        mChevron.setStrokeWidth(CHEVRON_STROKE * mUnit * 0.8f);
        float cx = mTurn.centerX();
        float half = ARROW_HALF * mUnit;
        float height = ARROW_HEIGHT * mUnit;
        float edge = ARROW_EDGE * mUnit;
        if (front > 0) {
            float tip = mTurn.top + edge;
            canvas.drawLine(cx - half, tip + height, cx, tip, mChevron);
            canvas.drawLine(cx, tip, cx + half, tip + height, mChevron);
        }
        if (front < last) {
            float tip = mTurn.bottom - edge;
            canvas.drawLine(cx - half, tip - height, cx, tip, mChevron);
            canvas.drawLine(cx, tip, cx + half, tip - height, mChevron);
        }
        mChevron.setStrokeWidth(width);
    }

    /** The name form's words and its rail: the place in front by name, then a dot per place, the front one lit. */
    private void drawName(@NonNull Canvas canvas, @NonNull WorkspaceReelMotion motion) {
        Paint text = mKit.text;
        float size = text.getTextSize();
        int colour = text.getColor();
        Paint.Align align = text.getTextAlign();
        Typeface face = text.getTypeface();
        text.setTypeface(mKit.labelFace);
        text.setTextSize(mKit.sp(BarType.READING_SP));
        float room = mWords.width();
        if (room != mNameRoom) {
            mNameRoom = room;
            String shown = mName;
            if (room <= 0f) shown = "";
            else if (text.measureText(shown) > room) {
                String ellipsis = "\u2026";
                int kept = text.breakText(shown, true, Math.max(0f, room - text.measureText(ellipsis)), null);
                shown = kept <= 0 ? "" : shown.substring(0, kept).trim() + ellipsis;
            }
            mNameShown = shown;
        }
        boolean mirrored = mWords.right <= mTurn.left;
        if (!mNameShown.isEmpty()) {
            text.setColor(mKit.ink);
            text.setTextAlign(mirrored ? Paint.Align.RIGHT : Paint.Align.LEFT);
            text.getFontMetrics(mMetrics);
            canvas.drawText(mNameShown, mirrored ? mWords.right : mWords.left,
                mWords.centerY() - (mMetrics.ascent + mMetrics.descent) / 2f, text);
        }
        text.setTypeface(face);
        text.setTextSize(size);
        text.setColor(colour);
        text.setTextAlign(align);
        if (mRail.isEmpty()) return;
        int count = motion.count();
        float slot = mRail.width() / Math.max(1, count);
        float r = mKit.dp(DOT_DP) / 2f;
        int lit = Math.round(motion.position());
        for (int i = 0; i < count; i++) {
            float cx = mirrored ? mRail.right - (i + 0.5f) * slot : mRail.left + (i + 0.5f) * slot;
            mKit.fill.setColor(i == lit ? mKit.ink : ColorUtils.setAlphaComponent(mKit.ink,
                Math.round(android.graphics.Color.alpha(mKit.ink) * 0.35f)));
            canvas.drawCircle(cx, mRail.centerY(), r, mKit.fill);
        }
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
