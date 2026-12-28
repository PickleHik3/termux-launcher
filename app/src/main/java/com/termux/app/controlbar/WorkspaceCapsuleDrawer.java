package com.termux.app.controlbar;

import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RectF;

import androidx.annotation.NonNull;
import com.termux.app.chrome.ConcentricCorner;
import androidx.annotation.Nullable;
import androidx.core.graphics.ColorUtils;

import com.termux.app.terminal.WindowStateMark;
import com.termux.app.tiling.PaneMarkLook;

import java.util.ArrayList;
import java.util.List;

/**
 * Holds and draws the bar's Workspaces capsule (spec terl-tiling-rework, decision 6) as the view
 * placed it ({@link WorkspaceCapsule}): the capsule in the bar's capsule glass, the front
 * Workspace's lit plate with its number and "+n", and every other Workspace's number in the idle
 * ink, a hairline between two plain numbers and a state mark (#488) on a number whose Workspace
 * holds a marked window. The window pips on the plate are {@link WindowPipDrawer}'s. The corners
 * are worked out from the bar's radius at each draw (a few float steps); nothing is allocated per
 * frame and every label is made when the capsule is placed.
 */
final class WorkspaceCapsuleDrawer {
    @NonNull private final BarDrawKit mKit;
    @NonNull private final WindowPipDrawer mPips;
    /** The whole capsule, the front's plate, its number's and "+n"'s cells, in view px. */
    @NonNull final RectF capsule = new RectF();
    @NonNull final RectF plate = new RectF();
    @NonNull private final RectF mNumber = new RectF();
    @NonNull private final RectF mMore = new RectF();
    /** The "…" cell for numbers that did not fit, empty with none; a tap on it opens the Switcher. */
    @NonNull final RectF ellipsis = new RectF();
    /** How many Workspaces the "…" cell stands for. */
    int hiddenNumbers;
    /** Every other Workspace's cell, its number, its label and its state, in the capsule's order. */
    @NonNull final List<RectF> cells = new ArrayList<>();
    @NonNull private final List<Integer> mNumbers = new ArrayList<>();
    @NonNull private final List<String> mLabels = new ArrayList<>();
    @NonNull private final List<Integer> mShown = new ArrayList<>();
    @NonNull private final List<WindowStateMark> mStates = new ArrayList<>();
    /** Whether cell i's start meets the previous plain cell's end: a hairline stands between. */
    @NonNull private final List<Boolean> mJoined = new ArrayList<>();
    @Nullable private String mFrontLabel;
    @Nullable private String mMoreLabel;
    @NonNull private WindowStateMark mMoreState = WindowStateMark.NONE;
    private boolean mRail;
    /** The room between the bar's outline and the capsule, along its line and across it. */
    private float mInsetAlong;
    private float mInsetAcross;
    /** The room between the capsule's edge and the plate. */
    private float mPlateInset;
    @NonNull private final RectF mDisc = new RectF();
    @NonNull private final Paint.FontMetrics mMetrics = new Paint.FontMetrics();

    WorkspaceCapsuleDrawer(@NonNull BarDrawKit kit, @NonNull WindowPipDrawer pips) {
        mKit = kit;
        mPips = pips;
    }

    /** No capsule: nothing is drawn and no number answers a touch. */
    void clear() {
        capsule.setEmpty();
        plate.setEmpty();
        mNumber.setEmpty();
        mMore.setEmpty();
        ellipsis.setEmpty();
        hiddenNumbers = 0;
        cells.clear();
        mNumbers.clear();
        mLabels.clear();
        mShown.clear();
        mStates.clear();
        mJoined.clear();
        mFrontLabel = null;
        mMoreLabel = null;
        mMoreState = WindowStateMark.NONE;
    }

    /** Whether the "…" cell holds ({@code x}, {@code y}). */
    boolean ellipsisAt(float x, float y) {
        return !ellipsis.isEmpty() && ellipsis.contains(x, y);
    }

    private float mCapsuleCorner;
    private float mPlateCorner;

    boolean shown() {
        return !capsule.isEmpty();
    }

    /**
     * Places the capsule from {@code plan}, its line from {@code start} along x (a row) or y (the
     * rail, {@code rail}), across from {@code acrossFrom} to {@code acrossTo}; the plate stands
     * {@code plateInset} in from it. {@code insetAlong} and {@code insetAcross} are the room
     * between the bar's outline and the capsule, which its corners nest by.
     */
    void place(@NonNull ControlBarRows rows, @NonNull WorkspaceCapsule.Plan plan, boolean rail, float start,
               float acrossFrom, float acrossTo, float plateInset, float insetAlong, float insetAcross) {
        clear();
        mRail = rail;
        mPlateInset = plateInset;
        mInsetAlong = insetAlong;
        mInsetAcross = insetAcross;
        set(capsule, start, acrossFrom, start + plan.lengthPx, acrossTo);
        float plateFrom = acrossFrom + plateInset;
        float plateTo = acrossTo - plateInset;
        set(plate, start + plan.plateStart, plateFrom, start + plan.plateEnd, plateTo);
        set(mNumber, start + plan.numberStart, plateFrom, start + plan.numberEnd, plateTo);
        // The Display place in front has no number to show.
        mFrontLabel = rows.shownNumber() > 0 ? String.valueOf(rows.shownNumber()) : "";
        if (rows.hiddenPips > 0 && plan.moreEnd > plan.moreStart) {
            set(mMore, start + plan.moreStart, plateFrom, start + plan.moreEnd, plateTo);
            mMoreLabel = moreLabel(rows.hiddenPips);
            mMoreState = rows.hiddenState;
        }
        if (plan.hiddenNumbers > 0 && plan.ellipsisEnd > plan.ellipsisStart) {
            set(ellipsis, start + plan.ellipsisStart, plateFrom, start + plan.ellipsisEnd, plateTo);
            hiddenNumbers = plan.hiddenNumbers;
        }
        // The plan's own front: one source of truth, even when the front is not in the list.
        int front = plan.front;
        boolean lastPlain = false;
        for (int i = plan.first; i <= plan.last && i < rows.workspaces.size(); i++) {
            if (i == front) {
                lastPlain = false;
                continue;
            }
            RectF cell = new RectF();
            set(cell, start + plan.cellStart(i), plateFrom, start + plan.cellEnd(i), plateTo);
            ControlBarFront.Workspace workspace = rows.workspaces.get(i);
            cells.add(cell);
            mNumbers.add(workspace.number);
            mLabels.add(String.valueOf(workspace.shown));
            mShown.add(workspace.shown);
            mStates.add(workspace.state);
            mJoined.add(lastPlain);
            lastPlain = true;
        }
    }

    /** What stands for the numbers that did not fit. */
    static final String ELLIPSIS = "\u2026";

    /** "+n": the windows past the pips shown. */
    @NonNull
    static String moreLabel(int hidden) {
        return "+" + hidden;
    }

    /** The Workspace number whose cell holds ({@code x}, {@code y}), or -1. */
    int numberAt(float x, float y) {
        for (int i = 0; i < cells.size(); i++) if (cells.get(i).contains(x, y)) return mNumbers.get(i);
        return -1;
    }

    /** Plain number {@code index}'s Workspace number. */
    int numberOf(int index) {
        return mNumbers.get(index);
    }

    /** Plain number {@code index}'s Workspace as it is shown: its number past the Display place. */
    int shownOf(int index) {
        return mShown.get(index);
    }

    /** Plain number {@code index}'s state (#488). */
    @NonNull
    WindowStateMark stateOf(int index) {
        return mStates.get(index);
    }

    private void set(@NonNull RectF out, float alongFrom, float acrossFrom, float alongTo, float acrossTo) {
        if (mRail) out.set(acrossFrom, alongFrom, acrossTo, alongTo);
        else out.set(alongFrom, acrossFrom, alongTo, acrossTo);
    }

    /**
     * Takes the corner concentric with the bar's {@code barCornerPx} (the nearer edge's gap sets
     * it) and the plate's with the capsule's; true when either moved.
     */
    float capsuleCornerPx() { return mCapsuleCorner; }

    boolean followCorner(float barCornerPx, float density) {
        float across = mRail ? capsule.width() : capsule.height();
        float plateAcross = mRail ? plate.width() : plate.height();
        float outer = ConcentricCorner.radiusPx(barCornerPx, Math.min(mInsetAlong, mInsetAcross), across, density);
        float inner = ConcentricCorner.radiusPx(outer, mPlateInset, plateAcross, density);
        boolean changed = outer != mCapsuleCorner || inner != mPlateCorner;
        mCapsuleCorner = outer;
        mPlateCorner = inner;
        return changed;
    }

    /**
     * The capsule, its plate and its numbers, under the pips: the capsule in the bar's capsule
     * glass, the plate in {@code placeBacking} under the accent's tint (the place badge's look).
     */
    void draw(@NonNull Canvas canvas, int placeBacking) {
        if (capsule.isEmpty()) return;
        float density = mKit.density;
        float outer = mCapsuleCorner;
        mKit.capsule.draw(canvas, capsule, outer, mKit.capsuleBacking, mKit.ink, CapsuleLook.Role.TOOLS);
        Paint fill = mKit.fill;
        int idle = ColorUtils.setAlphaComponent(mKit.ink, Math.round(255f * PageSegments.IDLE_INK));
        // A hairline between two plain numbers, as far in as the plate.
        fill.setStyle(Paint.Style.FILL);
        fill.setColor(ColorUtils.setAlphaComponent(mKit.ink, CapsuleLook.borderAlpha()));
        float hair = CapsuleLook.BORDER_DP * density;
        for (int i = 0; i < cells.size(); i++) {
            if (!mJoined.get(i)) continue;
            RectF cell = cells.get(i);
            if (mRail) canvas.drawRect(cell.left, cell.top - hair / 2f, cell.right, cell.top + hair / 2f, fill);
            else canvas.drawRect(cell.left - hair / 2f, cell.top, cell.left + hair / 2f, cell.bottom, fill);
        }
        if (!plate.isEmpty()) {
            float corner = mPlateCorner;
            com.termux.app.chrome.RetroCaseSkin plastic = mKit.plastic();
            if (plastic == null || !plastic.hides()) {
                mKit.capsule.drawFill(canvas, plate, corner, placeBacking);
                fill.setColor(mKit.onGlass(ColorUtils.setAlphaComponent(mKit.accent, PlacePill.TINT_ALPHA)));
                canvas.drawRoundRect(plate, corner, corner, fill);
                mKit.capsule.drawFinish(canvas, plate, corner, mKit.ink, CapsuleLook.Role.PLACE);
            }
            if (plastic != null) plastic.drawPiece(canvas, plate, com.termux.app.chrome.RetroCaseSkin.Piece.BADGE, false, false,
            mKeyShape);
        }
        Paint text = mKit.text;
        if (mFrontLabel != null) drawLabel(canvas, text, mFrontLabel, mNumber, mKit.ink);
        if (!ellipsis.isEmpty()) drawLabel(canvas, text, ELLIPSIS, ellipsis, idle);
        if (mMoreLabel != null) {
            drawLabel(canvas, text, mMoreLabel, mMore, idle);
            if (PaneMarkLook.draws(mMoreState)) drawMark(canvas, mMore, mMoreState);
        }
        for (int i = 0; i < cells.size(); i++) {
            RectF cell = cells.get(i);
            drawLabel(canvas, text, mLabels.get(i), cell, idle);
            WindowStateMark state = mStates.get(i);
            if (PaneMarkLook.draws(state)) drawMark(canvas, cell, state);
        }
    }

    @NonNull private final com.termux.app.chrome.RetroCaseSkin.Shape mKeyShape =
        (canvas, paint) -> canvas.drawRoundRect(plate, mPlateCorner, mPlateCorner, paint);

    private void drawLabel(@NonNull Canvas canvas, @NonNull Paint text, @NonNull String label,
                           @NonNull RectF cell, int colour) {
        text.setColor(colour);
        text.getFontMetrics(mMetrics);
        float baseline = cell.centerY() - (mMetrics.ascent + mMetrics.descent) / 2f;
        canvas.drawText(label, cell.centerX() - mKit.measure.width(label, text.getTextSize(), text.getTypeface()) / 2f, baseline, text);
    }

    /** A Workspace's state (#488) on its number: as on a pip, on the cell's centred disc. */
    private void drawMark(@NonNull Canvas canvas, @NonNull RectF cell, @NonNull WindowStateMark state) {
        float side = Math.min(cell.width(), cell.height());
        float pad = PageSegments.TRACK_PAD_DP * mKit.density;
        float half = Math.max(0f, side / 2f - pad);
        mDisc.set(cell.centerX() - half, cell.centerY() - half, cell.centerX() + half, cell.centerY() + half);
        float scale = WindowPips.scale(side, side, mKit.density);
        mPips.drawStateMark(canvas, state, mDisc, scale);
    }
}
