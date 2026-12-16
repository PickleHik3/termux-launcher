package com.termux.app.controlbar;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

/**
 * The control bar's state morph (control bar refinement, "Motion"), pure: the one owner of the
 * bar's outline in each of its four states and between any two of them. Its thickness at rest is
 * {@link ControlBarPlacement}'s; the palette open is the one row plus the palette's wanted height
 * above it. The view draws the outline this answers on every frame of a morph; the room the pages
 * keep (the terminal's, Home's grid) reads {@link #roomDp}, which never moves mid-morph.
 *
 * <p>Geometry is in the bar's own coordinates, its bottom edge fixed: the bar stands on what it
 * stands on (the stack, Android's navigation) and a morph changes only how far its top reaches up.
 * The view's bounds change once per morph ({@link Run#boundsPx}): at the start when the outline
 * grows, at the end when it shrinks, so the drawn outline never leaves them and no layout runs per
 * frame.</p>
 *
 * <p>The landscape rail is no state of this: it stands down a side at one width and is laid out,
 * not morphed; the palette beside a rail keeps its own place ({@code CommandPaletteBarRoom}).</p>
 */
public final class ControlBarMorph {

    /** How long a morph runs, ms. */
    public static final long DURATION_MS = 300L;

    /** The morph's curve, {@code cubic-bezier(0.2, 0.8, 0.2, 1)}. */
    public static final float EASE_X1 = 0.2f;
    public static final float EASE_Y1 = 0.8f;
    public static final float EASE_X2 = 0.2f;
    public static final float EASE_Y2 = 1f;

    private ControlBarMorph() {}

    /** What the bar is showing: its outline and the parts it draws follow from this. */
    public enum State {
        /** Two rows on Home: the App deck under the top row. */
        HOME,
        /** Two rows on a Workspace: the two capsules under the top row. */
        WORKSPACE,
        /** One row on the keyboard (and under the Terminal launcher mode). */
        KEYBOARD_UP,
        /** One row with the command palette's results grown above it, in the same glass. */
        PALETTE_OPEN;

        /** The state a row form shows in {@code place}; null for the rail, which does not morph. */
        @Nullable
        public static State of(@NonNull ControlBarForm form, @NonNull ControlBarPlacement.Place place,
                               boolean paletteOpen) {
            switch (form) {
                case TWO_ROWS:
                    // The palette stands in the one row: it opens with the keyboard up.
                    if (paletteOpen) return PALETTE_OPEN;
                    return place == ControlBarPlacement.Place.HOME ? HOME : WORKSPACE;
                case ONE_ROW:
                    return paletteOpen ? PALETTE_OPEN : KEYBOARD_UP;
                default:
                    return null;
            }
        }

        /** The form the bar is laid out in for this state. */
        @NonNull
        public ControlBarForm form() {
            return this == HOME || this == WORKSPACE ? ControlBarForm.TWO_ROWS : ControlBarForm.ONE_ROW;
        }

        /** Whether this state's outline holds the palette's results above its row. */
        public boolean holdsPalette() {
            return this == PALETTE_OPEN;
        }
    }

    /**
     * The room the pages keep for the bar in {@code state}, dp: Placement's thickness for its form
     * and {@code place} (with Home's A–Z row when it is a row of the card). The palette lies over
     * the pages, so it keeps the one row's room: opening it or typing in it resizes nothing.
     */
    public static float roomDp(@NonNull State state, @NonNull ControlBarPlacement.Place place,
                               boolean azRow) {
        return roomDp(state, place, azRow, true);
    }

    /** {@link #roomDp(State, ControlBarPlacement.Place, boolean)} with status's place (#492). */
    public static float roomDp(@NonNull State state, @NonNull ControlBarPlacement.Place place,
                               boolean azRow, boolean statusInDock) {
        return ControlBarPlacement.thicknessDp(state.form(), place, azRow, statusInDock);
    }

    /**
     * {@link #roomDp(State, ControlBarPlacement.Place, boolean, boolean)} for the layout in front:
     * {@code layoutDp} is its whole thickness on its grid ({@link DockButtonRows#layoutDp}, 0 for
     * no Dock); a change of it morphs like any other change of the room.
     */
    public static float roomDp(@NonNull State state, @NonNull ControlBarPlacement.Place place,
                               boolean azRow, boolean statusInDock, float layoutDp) {
        return ControlBarPlacement.thicknessDp(state.form(), place, azRow, statusInDock, layoutDp);
    }

    /**
     * The outline's height at rest in {@code state}, dp: its room, and in {@link State#PALETTE_OPEN}
     * the palette's wanted height ({@code paletteDp}) above the row.
     */
    public static float heightDp(@NonNull State state, @NonNull ControlBarPlacement.Place place,
                                 boolean azRow, float paletteDp) {
        float room = roomDp(state, place, azRow);
        return state.holdsPalette() ? room + Math.max(0f, paletteDp) : room;
    }

    /** The morph's curve at {@code t} (0..1, held inside), allocating nothing. */
    public static float ease(float t) {
        if (!(t > 0f)) return 0f;
        if (t >= 1f) return 1f;
        // Solve x(s) = t for the curve's parameter s, then read y(s): Newton, then halving.
        float s = t;
        for (int i = 0; i < 8; i++) {
            float x = bezier(s, EASE_X1, EASE_X2) - t;
            if (Math.abs(x) < 1e-6f) return bezier(s, EASE_Y1, EASE_Y2);
            float slope = bezierSlope(s, EASE_X1, EASE_X2);
            if (Math.abs(slope) < 1e-6f) break;
            s -= x / slope;
        }
        float lo = 0f;
        float hi = 1f;
        s = t;
        for (int i = 0; i < 32; i++) {
            float x = bezier(s, EASE_X1, EASE_X2);
            if (Math.abs(x - t) < 1e-6f) break;
            if (x < t) lo = s;
            else hi = s;
            s = (lo + hi) / 2f;
        }
        return bezier(s, EASE_Y1, EASE_Y2);
    }

    private static float bezier(float s, float p1, float p2) {
        float u = 1f - s;
        return 3f * u * u * s * p1 + 3f * u * s * s * p2 + s * s * s;
    }

    private static float bezierSlope(float s, float p1, float p2) {
        float u = 1f - s;
        return 3f * u * u * p1 + 6f * u * s * (p2 - p1) + 3f * s * s * (1f - p2);
    }

    /** The outline's height {@code fraction} of the way from {@code fromPx} to {@code toPx}, on the curve. */
    public static float heightPx(float fromPx, float toPx, float fraction) {
        return fromPx + (toPx - fromPx) * ease(fraction);
    }

    /**
     * The outline in bounds {@code boundsPx} tall and {@code widthPx} wide, drawn {@code heightPx}
     * tall from their bottom, written to {@code out} as left, top, right, bottom. Never outside the
     * bounds.
     */
    public static void outline(@NonNull float[] out, float widthPx, float boundsPx, float heightPx) {
        float bounds = Math.max(0f, boundsPx);
        float height = Math.max(0f, Math.min(heightPx, bounds));
        out[0] = 0f;
        out[1] = bounds - height;
        out[2] = Math.max(0f, widthPx);
        out[3] = bounds;
    }

    /**
     * The palette's part of an outline {@code heightPx} tall: what stands above the state's room
     * ({@code roomPx}) and the folded tabs' clearance ({@code clearPx}), px.
     */
    public static float paletteDrawnPx(float heightPx, float roomPx, float clearPx) {
        return Math.max(0f, heightPx - roomPx - clearPx);
    }

    /**
     * The top of the row the palette stands on, px from the top of bounds {@code boundsPx} tall:
     * the state's room, measured as {@link #paletteDrawnPx} measures it, and the clearance above
     * it. The palette's content reads this less the drawn part as its top, so that top is the
     * {@link #outline}'s whenever the palette is drawn; on Home the cells stand in both rows' box,
     * whose top is a row higher than the palette's room.
     */
    public static float paletteRowTopPx(float boundsPx, float roomPx, float clearPx) {
        return boundsPx - roomPx - clearPx;
    }

    /** The outline's top corners' radius at {@code heightPx}: the card's, never past half its height. */
    public static float topCornerPx(float radiusPx, float heightPx) {
        return Math.max(0f, Math.min(radiusPx, Math.max(0f, heightPx) / 2f));
    }

    /** Below this many dp a Docked top row's corners are square (spec bare-single-window 2026-12-16). */
    public static final float DOCKED_ROW_SQUARE_BELOW_DP = 5f;

    /**
     * A Docked top row's free corners: square when Global's Corners ({@code radiusPx}) are under
     * {@link #DOCKED_ROW_SQUARE_BELOW_DP}, so a terminal under it is cut straight; else {@code shownPx},
     * the corner as the row shows it, where a bare window's old lines show through.
     */
    public static float dockedRowCornerPx(float radiusPx, float shownPx, float density) {
        return radiusPx < DOCKED_ROW_SQUARE_BELOW_DP * density ? 0f : shownPx;
    }

    /** The outline's bottom corners' radius: square while the bar stands flush, else the top's. */
    public static float bottomCornerPx(boolean flush, float radiusPx, float heightPx) {
        return flush ? 0f : topCornerPx(radiusPx, heightPx);
    }

    /**
     * One morph, from where the outline stands to a state's height, and where it is at any time.
     * Retargeting starts the next morph from the height drawn now, so an interrupted morph never
     * jumps. Its bounds grow at the start and shrink only at the end. Holds no references and
     * allocates nothing after it is made.
     */
    public static final class Run {
        private float mFromPx;
        private float mToPx;
        private float mBoundsPx;
        private long mStartMs;
        private long mDurationMs;
        private boolean mSettled = true;
        /** This morph's curve; null for the morph's own ({@link #ease}). */
        @Nullable private CubicCurve mCurve;

        /** A morph standing at rest at {@code heightPx}. */
        public Run(float heightPx) {
            mFromPx = heightPx;
            mToPx = heightPx;
            mBoundsPx = heightPx;
        }

        /**
         * Morphs to {@code toPx} from where the outline stands at {@code nowMs}. With
         * {@code jump} (reduced motion, animators off, the view not in a window) it lands at once.
         */
        public void retarget(float toPx, long nowMs, boolean jump) {
            retarget(toPx, nowMs, jump, null);
        }

        /**
         * {@link #retarget(float, long, boolean)} on {@code curve} (null: the morph's own): the
         * move between Home and a Workspace runs on {@link PlaceMorph#CURVE}.
         */
        public void retarget(float toPx, long nowMs, boolean jump, @Nullable CubicCurve curve) {
            float from = heightAt(nowMs);
            float boundsNow = boundsPx(nowMs);
            mFromPx = from;
            mToPx = toPx;
            mStartMs = nowMs;
            mDurationMs = DURATION_MS;
            mCurve = curve;
            if (jump || from == toPx) {
                land();
                return;
            }
            mSettled = false;
            // Growing: the bounds take the larger outline now; shrinking: they keep what they have.
            mBoundsPx = Math.max(boundsNow, toPx);
        }

        /** Lands at its target at once: the fail-safe, and the end of every morph. */
        public void land() {
            mFromPx = mToPx;
            mBoundsPx = mToPx;
            mSettled = true;
        }

        /** The morph's progress at {@code nowMs}, 0..1; 1 once settled. */
        public float fractionAt(long nowMs) {
            if (mSettled || mDurationMs <= 0L) return 1f;
            float t = (nowMs - mStartMs) / (float) mDurationMs;
            return Math.max(0f, Math.min(1f, t));
        }

        /** The outline's height at {@code nowMs}. */
        public float heightAt(long nowMs) {
            if (mSettled) return mToPx;
            float fraction = fractionAt(nowMs);
            CubicCurve curve = mCurve;
            if (curve == null) return heightPx(mFromPx, mToPx, fraction);
            return mFromPx + (mToPx - mFromPx) * curve.at(fraction);
        }

        /**
         * The bounds the view is laid out at {@code nowMs}: the larger of where the morph came
         * from and where it goes while it runs, its target once it has finished.
         */
        public float boundsPx(long nowMs) {
            if (mSettled || fractionAt(nowMs) >= 1f) return mToPx;
            return mBoundsPx;
        }

        /** Whether the morph has finished by {@code nowMs}: its bounds may shrink to its target. */
        public boolean doneAt(long nowMs) {
            return mSettled || fractionAt(nowMs) >= 1f;
        }

        /** The height it is going to. */
        public float targetPx() {
            return mToPx;
        }

        /** The height it came from (where the last retarget found it). */
        public float fromPx() {
            return mFromPx;
        }
    }
}
