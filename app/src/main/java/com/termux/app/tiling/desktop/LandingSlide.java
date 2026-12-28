package com.termux.app.tiling.desktop;

import android.animation.ValueAnimator;
import android.view.ViewGroup;
import android.view.animation.PathInterpolator;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.termux.app.tiling.Windows;
import com.termux.app.tiling.ScrollingLayoutPolicy;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * A carried pane let go on a landing place (spec landing-frame "Letting go"): on the page it
 * lands on, its frame opens out of the pill at the finger into the landing frame and the other
 * panes slide to their new frames; on the page it left, the panes that close its old slot
 * slide there. Each frame keeps its laid-out bounds for the slide and is shown moved and cut (or
 * grown) by its drag box ({@link TilingDesktopView.PaneFrame#setDragBox}), so no content is laid
 * out or scaled and a growing pane shows its own ground; the new layout is applied once, at the
 * end, and what waits on the layout (the terminals' sizes) runs after every slide has ended.
 *
 * <p>Armed before the drop renders ({@link #take} records each frame the renders place on the
 * page, the drop's and the mode's exit alike) and {@link #start}ed after them. It always ends
 * through {@link #finish}: at the slide's end, on a cancel, on a new pick-up or another render of
 * the page, or at the backstop.
 */
final class LandingSlide {

    /** How long after its start a slide that has not ended is ended anyway, in ms. */
    static final long BACKSTOP_MS = 2 * StackMotion.MOVE_MS;

    /**
     * The backstop for a slide played at {@code scale} of its speed (Animator duration scale): a
     * slowed slide runs its whole length rather than being cut at the unscaled backstop, and no
     * motion (scale 0) still ends at once through the animator.
     */
    static long backstopMs(float scale) {
        return Math.round(BACKSTOP_MS * Math.max(1f, scale));
    }

    private static float animatorScale() {
        return android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.O
            ? ValueAnimator.getDurationScale() : 1f;
    }

    /** What the slide needs of the view. */
    interface Host {
        /** The slide ended: the windows it held back are on. */
        void slideEnded(@NonNull LandingSlide slide);
    }

    /** The page whose frames slide. */
    @NonNull final TilingDesktopView.Page page;
    private final long mCarried;
    @NonNull private final Host mHost;

    @NonNull private final List<TilingDesktopView.PaneFrame> mFrames = new ArrayList<>();
    /** The placement each frame takes at the end; null for a frame laid out at its place already. */
    @NonNull private final List<ScrollingLayoutPolicy.Placement> mTargets = new ArrayList<>();
    /**
     * Per frame: from and to (left, top, width, height), where it is laid out (left, top), how far
     * its text is off its place at the start (x, y) and the end (y at 12, x at 15), how near its
     * title bar is to a title line, from and to (13), and how much shows above its shell's grid of
     * the lines that scrolled away, from and to (16); then how far outside it the glass's edge stands,
     * from and to (18), the room its terminal has short of its top and bottom, from (20) and to (22),
     * how much of itself it was shown at last ({@link #solid}, less 1, at 24), and the size under which
     * it is see-through, from and to (25), 0 for one that neither opens nor closes; then how much of
     * its title bar shows, from and to (27), and how much of itself is still out of sight, from and to (29);
     * and how far in from their places its title bar's name and pill stand, from (32) and to (34).
     */
    @NonNull private final List<float[]> mRects = new ArrayList<>();

    /** How many numbers {@link #mRects} holds for a frame. */
    private static final int WAY = 36;

    /**
     * Below this a pane opening from nothing or closing to it is see-through, the more the thinner:
     * its lit edges run together there and would show as one bright bar.
     */
    static final float SOLID_FROM_DP = 48f;

    /** How much of itself a pane {@code width} by {@code height} px shows at on its way, whole from {@code from} px, 0..1. */
    private static float solid(float width, float height, float from) {
        return from <= 0f ? 1f : Math.max(0f, Math.min(1f, Math.min(width, height) / from));
    }

    /** The size a pane that stands {@code width} by {@code height} px is whole from: at rest it always is. */
    private float solidFrom(float width, float height) {
        return Math.min(SOLID_FROM_DP * page.getResources().getDisplayMetrics().density, Math.min(width, height));
    }

    /** What cuts each frame on its way, those on their way out too ({@link SlideCut}). */
    @NonNull private final Map<TilingDesktopView.PaneFrame, SlideCut> mCuts = new HashMap<>();
    /** The box a step gives a frame; reused, so a step allocates nothing. */
    @NonNull private final float[] mCutNow = new float[SlideCut.BOX];

    /** What cut {@code frame} where it stood: as the slide before left it ({@link #mFrom}), or as it stands. */
    @Nullable
    private float[] cutFrom(@NonNull TilingDesktopView.PaneFrame frame) {
        float[] from = mFrom == null ? null : mFrom.get(frame);
        if (from == null) return frame.cutNow();
        return from[STOOD] == 0f ? null : java.util.Arrays.copyOfRange(from, STOOD + 1, STOOD + 1 + SlideCut.BOX);
    }

    /** {@code frame} starts under the box {@code from}, null for none. */
    private void startCut(@NonNull TilingDesktopView.PaneFrame frame, @Nullable float[] from) {
        SlideCut cut = new SlideCut();
        cut.from = from;
        mCuts.put(frame, cut);
    }

    /** What cuts {@code frame} on its way {@code r} at {@code t}, where it shows from {@code left} to {@code bottom}. */
    private void cut(@NonNull TilingDesktopView.PaneFrame frame, @NonNull float[] r, float t,
                     float left, float top, float right, float bottom) {
        SlideCut cut = mCuts.get(frame);
        frame.setSlideBox(cut != null && cut.at(r, t, left, top, right, bottom, mCutNow) ? mCutNow : null);
    }

    /** The windows the page was given while the slide ran; applied when it ends. */
    @Nullable private List<Windows.Box> mBoxes;
    @Nullable private Map<Long, Windows.Box> mClips;
    @Nullable private List<Windows.Edge> mEdges;
    private float mEdgeScaleY = 1f;
    /** The gaps, and their handles ({@link TilingDesktopView.Page#handlesNow}), before the first render the slide holds. */
    @Nullable List<Windows.Edge> mGapsStood;
    @Nullable float[] mHandlesStood;
    @Nullable private ValueAnimator mAnimator;
    /** The carried pane's frame among {@link #mFrames}, once a render placed it. */
    @Nullable private TilingDesktopView.PaneFrame mCarriedFrame;
    /** A split's frames that open from nothing: laid out as they will stand, so only their box moves. */
    @NonNull private final List<TilingDesktopView.PaneFrame> mOpening = new ArrayList<>();
    /** The backstop's callback, kept so a normal end can take it off the page. */
    @NonNull private final Runnable mBackstop = this::finish;
    private boolean mStarted;
    private boolean mEnded;

    /**
     * A window turning bare or split, or its panes taking new places ({@link PageShown#movesFrom}):
     * the frames slide as a drop's do, an opened pane from {@link #openingFrom}, each with its text
     * ({@link #step}) and its bare look held until the single layout at the end ({@link #holdBare}).
     */
    private final boolean mSplit;
    /** The frames held ({@link #holdBare}), each with the look it takes at the end. */
    @NonNull private final Map<TilingDesktopView.PaneFrame, EndLook> mBareAtEnd = new HashMap<>();

    /**
     * The keyboard's move ({@code controlbar/KeyboardMove}) carries the frames, not a clock of this
     * slide's own: {@link #rideTo} says how far, the finger's drag of the keyboard included, and
     * {@link #finish} or {@link #turnBack} lands it. Each render on the way says again where the
     * frames end.
     */
    private final boolean mRide;
    /** A ride's terminals, per frame, null for a frame without one: their rows travel with the frame. */
    @NonNull private final List<com.termux.view.TerminalView> mTexts = new ArrayList<>();
    /** What a ride's gaps between panes were shortened by as it began. */
    private final float mEdgeScaleFrom;

    /**
     * A ride on the keyboard's move over {@code page}; see {@link #mRide}. {@code from}: where the slide it
     * takes over had the frames ({@link #giveTo}); null for none.
     */
    @NonNull
    static LandingSlide ride(@NonNull TilingDesktopView.Page page, @NonNull Host host,
                             @Nullable Map<TilingDesktopView.PaneFrame, float[]> from) {
        return new LandingSlide(page, com.termux.app.tiling.TilingStack.NO_PANE, host, false, from, true);
    }

    /** Whether the keyboard's move may take the frames over on their way: full screen's go further than the keyboard. */
    boolean givesToRide() {
        return mStarted && !mEnded && !mRide && !mFull && !overTiles();
    }

    /**
     * The keyboard sets off while this slide runs, which ends where it was going: where each frame stands now
     * ({@link #boxesNow}, but for its text, which is what that has left to go), into {@code from}, for the ride
     * to go on from. The frames of closed panes, which go on with it, are the answer.
     */
    @NonNull
    List<TilingDesktopView.PaneFrame> giveTo(@NonNull Map<TilingDesktopView.PaneFrame, float[]> from) {
        boxesNow(from);
        for (int i = 0; i < mFrames.size(); i++) {
            float[] now = from.get(mFrames.get(i));
            float[] r = mRects.get(i);
            boolean opens = mOpening.contains(mFrames.get(i));
            now[4] = opens ? 0f : now[4] - r[15];
            now[5] = opens ? 0f : now[5] - r[12];
        }
        List<TilingDesktopView.PaneFrame> leaving = new ArrayList<>(mLeaving);
        mLeaving.clear();
        mLeavingRects.clear();
        return leaving;
    }

    /**
     * This ride takes over from {@code before}, which has ended: its frames, laid out where they were going, show
     * where they stood ({@link #mFrom}) and go on from there; those {@code leaving} close on the way.
     */
    void goOnFrom(@NonNull LandingSlide before, @NonNull List<TilingDesktopView.PaneFrame> leaving) {
        if (mFrom == null) return;
        for (Map.Entry<TilingDesktopView.PaneFrame, float[]> stood : mFrom.entrySet()) {
            TilingDesktopView.PaneFrame frame = stood.getKey();
            if (!(frame.getLayoutParams() instanceof android.widget.FrameLayout.LayoutParams)) continue;
            android.widget.FrameLayout.LayoutParams lp =
                (android.widget.FrameLayout.LayoutParams) frame.getLayoutParams();
            if (!leaving.contains(frame)) {
                int at = beginRiding(frame, lp);
                prepare(frame, mRects.get(at));
                rideStep(at);
                continue;
            }
            float[] from = stood.getValue();
            float[] r = new float[WAY];
            System.arraycopy(from, 0, r, 0, 4);
            System.arraycopy(from, 0, r, 4, 4);
            r[8] = lp.leftMargin;
            r[9] = lp.topMargin;
            r[25] = r[26] = from[10];
            r[29] = r[30] = from[11];
            mLeaving.add(frame);
            mLeavingRects.add(r);
            startLeavingCut(frame);
        }
        if (before.mBoxes != null && before.mClips != null && before.mEdges != null)
            holdWindows(before.mBoxes, before.mClips, before.mEdges, before.mEdgeScaleY);
        mAimLeaving = true;
    }

    /** The frames that ride have other places to go to since those of closed panes were aimed beside them. */
    private boolean mAimLeaving;

    /** The closed panes' frames as far along as the ride, each to the edge of the one that takes its room. */
    private void rideLeaving() {
        for (int i = mLeaving.size() - 1; i >= 0; i--) {
            TilingDesktopView.PaneFrame frame = mLeaving.get(i);
            float[] r = mLeavingRects.get(i);
            if (mAimLeaving && aimLeaving(frame, r, true) < 0) {
                mLeaving.remove(i);
                mLeavingRects.remove(i);
                page.letGo(frame);
                continue;
            }
            frame.fadeOffLine(mT);
            box(frame, r, mT);
        }
        mAimLeaving = false;
    }

    LandingSlide(@NonNull TilingDesktopView.Page page, long carried, @NonNull Host host) {
        this(page, carried, host, false);
    }

    LandingSlide(@NonNull TilingDesktopView.Page page, long carried, @NonNull Host host, boolean split) {
        this(page, carried, host, split, null);
    }

    /**
     * {@code from}: where a split slide turned back mid-way left each frame ({@link #boxesNow}), so
     * this one goes on from there; null starts every frame where it is laid out.
     */
    LandingSlide(@NonNull TilingDesktopView.Page page, long carried, @NonNull Host host, boolean split,
                 @Nullable Map<TilingDesktopView.PaneFrame, float[]> from) {
        this(page, carried, host, split, from, false);
    }

    private LandingSlide(@NonNull TilingDesktopView.Page page, long carried, @NonNull Host host, boolean split,
                         @Nullable Map<TilingDesktopView.PaneFrame, float[]> from, boolean ride) {
        mRide = ride;
        mEdgeScaleFrom = page.edgeScaleY();
        mEdgeScaleY = mEdgeScaleFrom;
        this.page = page;
        mArmedAtDrawing = page.getDrawingTime();
        mCarried = carried;
        mHost = host;
        mSplit = split;
        mFrom = from;
    }

    /** {@link #LandingSlide(TilingDesktopView.Page, long, Host, boolean, Map)}'s {@code from}. */
    @Nullable private final Map<TilingDesktopView.PaneFrame, float[]> mFrom;
    /** How far the slide has gone, 0..1, as last stepped. */
    private float mT;

    /**
     * Each sliding frame's box as it stands now (left, top, width, height, on the page) and its
     * text's shift (x, y) and what shows above it, into {@code into}: what a slide that turns this
     * one back starts from.
     */
    void boxesNow(@NonNull Map<TilingDesktopView.PaneFrame, float[]> into) {
        for (int i = 0; i < mFrames.size(); i++) {
            TilingDesktopView.PaneFrame frame = mFrames.get(i);
            float[] r = mRects.get(i);
            float left = r[0] + (r[4] - r[0]) * mT;
            float top = r[1] + (r[5] - r[1]) * mT;
            float[] shift = new float[2];
            float[] room = new float[2];
            frame.contentShift(shift);
            frame.roomNow(room);
            into.put(frame, withCut(new float[] {left, top, r[2] + (r[6] - r[2]) * mT, r[3] + (r[7] - r[3]) * mT,
                shift[0], shift[1], r[16] + (r[17] - r[16]) * mT, frame.edgeOut(), room[0], room[1],
                r[25] + (r[26] - r[25]) * mT, r[29] + (r[30] - r[29]) * mT}, frame));
        }
        for (int i = 0; i < mLeaving.size(); i++) {
            float[] r = mLeavingRects.get(i);
            float[] room = new float[2];
            mLeaving.get(i).roomNow(room);
            into.put(mLeaving.get(i), withCut(new float[] {r[0] + (r[4] - r[0]) * mT, r[1] + (r[5] - r[1]) * mT,
                r[2] + (r[6] - r[2]) * mT, r[3] + (r[7] - r[3]) * mT, 0f, 0f, 0f, mLeaving.get(i).edgeOut(),
                room[0], room[1], r[25], r[29] + (r[30] - r[29]) * mT}, mLeaving.get(i)));
        }
    }

    /** Where {@link #boxesNow} says whether something cuts the frame (1, 0), and behind it the box that does. */
    private static final int STOOD = 12;

    /** {@code stood} with what cuts {@code frame} now behind it. */
    @NonNull
    private static float[] withCut(@NonNull float[] stood, @NonNull TilingDesktopView.PaneFrame frame) {
        float[] out = java.util.Arrays.copyOf(stood, STOOD + 1 + SlideCut.BOX);
        float[] cut = frame.cutNow();
        if (cut == null) return out;
        out[STOOD] = 1f;
        System.arraycopy(cut, 0, out, STOOD + 1, SlideCut.BOX);
        return out;
    }

    /**
     * Turned back by the next split slide on the page: stops where it stands, every frame left in
     * its box, laid out as it was and wearing its look; the next slide takes them from there, those
     * of closed panes ({@code leaving}) too, and the next render asks for each frame's look again.
     */
    void interrupt(@NonNull List<TilingDesktopView.PaneFrame> leaving) {
        if (mEnded) return;
        mEnded = true;
        page.removeCallbacks(mBackstop);
        ValueAnimator slide = mAnimator;
        mAnimator = null;
        if (slide != null) {
            slide.removeAllListeners();
            slide.removeAllUpdateListeners();
            slide.cancel();
        }
        mBareAtEnd.clear();
        leaving.addAll(mLeaving);
        mLeaving.clear();
        mLeavingRects.clear();
    }

    /** Whether this slide moves a window turning bare or split, not a drop. */
    boolean split() {
        return mSplit;
    }

    /** The look a frame takes when it lands. */
    interface EndLook {
        /** Takes it; the frame is laid out at its new place by then. */
        void wear();

        /** Where its text starts in the frame from then on, laid out {@code width} by {@code height}, into {@code out}. */
        void textAt(int width, int height, @NonNull float[] out);

        /** Whether it is a bare window's. */
        boolean bare();

        /** Whether its title bar is the line over a bare window then, or none. */
        boolean lined();

        /** The pane's own bar goes along: to the title line this look wears, or from the one worn now. */
        void takeBar();

        /** The room its terminal has then short of the frame's top and bottom, into {@code out}. */
        void roomIn(@NonNull float[] out);

        /** Whether it shows the lines that scrolled away above its grid, up to its top. */
        boolean history();
    }

    /**
     * Whether {@code frame}'s change to {@code look} waits for the end: it slides as a split. One
     * that opens has none to keep: it is laid out as it will stand.
     */
    boolean holdBare(@NonNull TilingDesktopView.PaneFrame frame, @NonNull EndLook look) {
        if (!mSplit || mEnded || mOpening.contains(frame) || !mFrames.contains(frame)) return false;
        mBareAtEnd.put(frame, look);
        return true;
    }

    /** {@code frame}'s bar goes along to the look held for it ({@link #holdBare}). */
    void takeBar(@NonNull TilingDesktopView.PaneFrame frame) {
        EndLook look = mBareAtEnd.get(frame);
        if (look != null) look.takeBar();
    }

    /**
     * The box {@code frame}'s terminal fills once it lands as a bare window (left, top, right,
     * bottom, in the frame's own px then), into {@code out}; false when it does not land as one.
     */
    boolean bareBoxAtEnd(@NonNull TilingDesktopView.PaneFrame frame, @NonNull float[] out) {
        int at = mFrames.indexOf(frame);
        if (!mSplit || mEnded || at < 0) return false;
        EndLook look = mBareAtEnd.get(frame);
        if (!(look == null ? frame.bare() : look.bare())) return false;
        float[] room = new float[2];
        if (look != null) look.roomIn(room);
        else frame.roomLaid(room);
        float[] r = mRects.get(at);
        out[0] = 0f;
        out[1] = room[0];
        out[2] = r[6];
        out[3] = r[7] - room[1];
        return true;
    }

    /** The page's room narrows from a bare window's, or full screen's, at the end: until then the frames slide in from its edges. */
    private boolean mNarrowsAtEnd;
    /** Whether it narrows to a bare window's. */
    private boolean mBareAtLast;

    /**
     * Whether the page keeps the wider room it has until this slide, armed for this render, ends;
     * {@code bare}: a bare window's room comes then, not the framed panes'.
     */
    boolean holdRoom(boolean bare) {
        if (!mSplit || mEnded || !recording() && !mNarrowsAtEnd) return false;
        mNarrowsAtEnd = true;
        mBareAtLast = bare;
        return true;
    }

    /** Whether a pane goes full screen or comes back from it: the page's room changes with its frames. */
    private boolean mFull;
    /** How much further along the strip the frames start than they are laid out: its corner moves with the room. */
    private float mStartX;
    private float mStartY;

    /** This slide takes a pane to full screen or back. */
    void turnsFull() {
        mFull = true;
    }

    boolean full() {
        return mFull;
    }

    /** The Float this slide takes to full screen or back; {@link com.termux.app.tiling.TilingStack#NO_PANE} for a tile. */
    private long mFloat = com.termux.app.tiling.TilingStack.NO_PANE;

    /**
     * The pane that goes is Float {@code id}: it leaves from and lands on its own box, over the tiles, which
     * nothing pushes: they go out of sight where they stand, and come back there.
     */
    void floats(long id) {
        mFloat = id;
    }

    /** Whether a Float goes, over the tiles. */
    boolean overTiles() {
        return mFloat != com.termux.app.tiling.TilingStack.NO_PANE;
    }

    /** How much of the page's Floats showed as this slide began ({@link TilingDesktopView.Page#showFloats}). */
    private float mFloatsFrom = 1f;

    /** The Floats beside the one in full screen are as far on their way as the slide is. */
    private void showFloats(float t) {
        if (!mRide) page.showFloats(mFloatsFrom + (page.floatsAtRest() - mFloatsFrom) * t);
    }

    /** Whether the page shows below its room, as tall as it was, until the pane has come back from full screen. */
    boolean keepsHeight() {
        return mFull && mNarrowsAtEnd && !mEnded;
    }

    /** The strip's corner moved: what stands where it did starts ({@code x}, {@code y}) px along it. */
    void startAt(float x, float y) {
        mStartX = x;
        mStartY = y;
    }

    /** The page took another room meanwhile: it stays as it is when this ends. */
    void roomTaken() {
        mNarrowsAtEnd = false;
    }

    /**
     * The opened pane's box at the start: none wide or tall, on the edge of its place away from the
     * pane it was split off, {@code other}. That pane's edge leaves the same line, so the two part
     * as one: what the first gives up the second has taken, and nothing behind them shows between or
     * beside them on the way. With none beside it, from its middle.
     */
    @NonNull
    static float[] openingFrom(@NonNull float[] place, @NonNull float[] other) {
        float left = place[0];
        float top = place[1];
        float right = place[2];
        float bottom = place[3];
        if (top >= other[3] - 1f) return new float[] {left, bottom, right, bottom};
        if (bottom <= other[1] + 1f) return new float[] {left, top, right, top};
        if (left >= other[2] - 1f) return new float[] {right, top, right, bottom};
        if (right <= other[0] + 1f) return new float[] {left, top, left, bottom};
        float x = (left + right) / 2f;
        float y = (top + bottom) / 2f;
        return new float[] {x, y, x, y};
    }

    /**
     * {@code line}, where a pane at {@code place} opens or closes ({@link #openingFrom}), on the far edge of
     * {@code room} instead of its own place's: with one pane maximised over several, each goes as far as the
     * edge that pushes it, and none is run over on the way.
     */
    @NonNull
    static float[] pushedTo(@NonNull float[] line, @NonNull float[] place, @NonNull float[] room) {
        boolean flat = line[1] == line[3];
        if (flat == (line[0] == line[2])) return line;
        int low = flat ? 1 : 0;
        float edge = line[low] == place[low] ? Math.min(place[low], room[low])
            : Math.max(place[low + 2], room[low + 2]);
        line[low] = edge;
        line[low + 2] = edge;
        return line;
    }

    /** {@code line}, on an edge of {@code of} ({@link #openingFrom}), on the same edge of {@code place}, as long as that is. */
    @NonNull
    static float[] sameEdge(@NonNull float[] line, @NonNull float[] of, @NonNull float[] place) {
        boolean flat = line[1] == line[3];
        if (flat == (line[0] == line[2])) return line;
        int low = flat ? 1 : 0;
        float[] out = place.clone();
        out[low] = out[low + 2] = line[low] == of[low] ? place[low] : place[low + 2];
        return out;
    }

    /** Where the panes stood in the row behind the maximised one that goes in this render; null when none does. */
    @Nullable private Map<Long, ScrollingLayoutPolicy.Placement> mCovered;

    /**
     * The maximised pane goes, and the panes it hid stand in its room: it closes, and they come in,
     * each on the side it has in {@code row}, the row behind it.
     */
    void uncovers(@NonNull Map<Long, ScrollingLayoutPolicy.Placement> row) {
        mCovered = row;
    }

    @Nullable
    private float[] covered(@NonNull TilingDesktopView.PaneFrame frame) {
        ScrollingLayoutPolicy.Placement p = mCovered == null ? null : mCovered.get(frame.mPaneId);
        return p == null ? null : new float[] {p.left, p.top, p.right, p.bottom};
    }

    /** Where {@code frame}, laid out at {@code place}, opens as the maximised pane that hid it goes; null when none did. */
    @Nullable
    private float[] uncoveredFrom(@NonNull TilingDesktopView.PaneFrame frame, @NonNull float[] place) {
        float[] own = covered(frame);
        for (int i = 0; i < mLeaving.size() && own != null; i++) {
            float[] gone = covered(mLeaving.get(i));
            float[] r = mLeavingRects.get(i);
            if (gone == null) continue;
            // From that one's edge, not the place's own: a bare window's lies further out, and a gap would open between them.
            float[] line = openingFrom(own, gone);
            boolean flat = line[1] == line[3];
            return sameEdge(line, own, flat ? new float[] {place[0], r[1], place[2], r[1] + r[3]}
                : new float[] {r[0], place[1], r[0] + r[2], place[3]});
        }
        return null;
    }

    /**
     * The frames of the panes this split's render took from the window, and the way of each, as
     * {@link #mRects}: they stay for the slide, closing as a split opens ({@link #openingFrom}).
     */
    @NonNull private final List<TilingDesktopView.PaneFrame> mLeaving = new ArrayList<>();
    @NonNull private final List<float[]> mLeavingRects = new ArrayList<>();

    /** {@code frame}'s pane left the window in this render: its frame goes with the slide; false when it does not. */
    boolean leave(@NonNull TilingDesktopView.PaneFrame frame) {
        if (!mSplit || !recording() || !(frame.getLayoutParams() instanceof android.widget.FrameLayout.LayoutParams)) {
            return false;
        }
        mLeaving.add(frame);
        return true;
    }

    /**
     * Pane {@code id} is shown again while its frame was on its way out: that frame, which turns back
     * from where it stands; null when none of this slide's is its.
     */
    @Nullable
    TilingDesktopView.PaneFrame comeBack(long id) {
        if (!mSplit || !recording()) return null;
        for (TilingDesktopView.PaneFrame frame : mLeaving) {
            if (frame.mPaneId != id) continue;
            mLeaving.remove(frame);
            frame.stay();
            return frame;
        }
        return null;
    }

    /** The frames on their way out. */
    @NonNull
    List<TilingDesktopView.PaneFrame> leaving() {
        return mLeaving;
    }

    /**
     * Every pane that left goes to the edge away from the frame that takes its room, whose own edge
     * follows it there. One whose room no frame here takes is let go at once.
     */
    private void startLeaving() {
        boolean several = mLeaving.size() > 1;
        for (int i = mLeaving.size() - 1; i >= 0; i--) {
            TilingDesktopView.PaneFrame frame = mLeaving.get(i);
            android.widget.FrameLayout.LayoutParams lp =
                (android.widget.FrameLayout.LayoutParams) frame.getLayoutParams();
            float[] from = mFrom == null ? null : mFrom.get(frame);
            float[] r = new float[WAY];
            r[0] = (from == null ? lp.leftMargin : from[0]) + mStartX;
            r[1] = (from == null ? lp.topMargin : from[1]) + mStartY;
            r[2] = from == null ? lp.width : from[2];
            r[3] = from == null ? lp.height : from[3];
            // One that was still opening, or closing already, goes on as see-through as it was.
            r[25] = r[26] = from == null || from[10] == 0f ? solidFrom(r[2], r[3]) : from[10];
            r[8] = lp.leftMargin;
            r[9] = lp.topMargin;
            r[29] = from == null ? 0f : from[11];
            r[30] = overTiles() ? 1f : r[29];
            int taker = aimLeaving(frame, r, several);
            if (taker < 0) {
                mLeaving.remove(i);
                page.letGo(frame);
                continue;
            }
            frame.leaveBeside(mFrames.get(taker));
            startLeavingCut(frame);
            mLeavingRects.add(0, r);
            box(frame, r, 0f);
        }
    }

    /**
     * {@code frame}, on its way out, stays in its window, whose edge it closes to; to full screen, which takes it
     * past that edge, it goes whole.
     */
    private void startLeavingCut(@NonNull TilingDesktopView.PaneFrame frame) {
        startCut(frame, shifted(cutFrom(frame), mStartX, mStartY));
        mCuts.get(frame).to = mFull ? null : frame.windowNow();
    }

    /** {@code box} moved by ({@code x}, {@code y}) px. */
    @Nullable
    private static float[] shifted(@Nullable float[] box, float x, float y) {
        if (box == null) return null;
        box[0] += x;
        box[1] += y;
        box[2] += x;
        box[3] += y;
        return box;
    }

    /** Where {@code frame}, on its way out from where {@code r} has it, goes; the frame that takes its room, -1 for none. */
    private int aimLeaving(@NonNull TilingDesktopView.PaneFrame frame, @NonNull float[] r, boolean several) {
        float[] place = {r[0], r[1], r[0] + r[2], r[1] + r[3]};
        if (overTiles()) {
            System.arraycopy(r, 0, r, 4, 4);
            prepare(frame, r);
            return mostOver(place[0], place[1], place[2], place[3], 4, -1);
        }
        // A maximised pane closes where its own place in the row was.
        float[] own = covered(frame);
        if (own == null) own = place;
        int taker = mostOver(own[0], own[1], own[2], own[3], 4, -1);
        if (taker < 0) return -1;
        float[] other = own == place ? null : covered(mFrames.get(taker));
        float[] end = target(taker);
        float[] to;
        if (other == null) {
            to = openingFrom(place, start(taker));
            // Full screen goes past the place's own edge too.
            if (several || mFull) pushedTo(to, place, end);
        } else {
            to = sameEdge(openingFrom(own, other), own, new float[] {Math.min(own[0], end[0]),
                Math.min(own[1], end[1]), Math.max(own[2], end[2]), Math.max(own[3], end[3])});
        }
        r[4] = to[0];
        r[5] = to[1];
        r[6] = to[2] - to[0];
        r[7] = to[3] - to[1];
        prepare(frame, r);
        return taker;
    }

    /**
     * The room full screen takes or leaves came out another than the last render had counted on (the
     * keyboard has a share in it): the panes go on from where they stand to their places in
     * {@code layout}. False when it holds other panes, or this slide is no full screen's.
     */
    boolean aimAgain(@NonNull ScrollingLayoutPolicy.Layout layout) {
        if (!mFull || mEnded || !mStarted) return false;
        Map<Long, ScrollingLayoutPolicy.Placement> places = new HashMap<>();
        for (ScrollingLayoutPolicy.Placement p : layout.placements) places.put(p.paneId, p);
        for (TilingDesktopView.PaneFrame frame : mFrames) if (!places.containsKey(frame.mPaneId)) return false;
        for (int i = 0; i < mFrames.size(); i++) {
            TilingDesktopView.PaneFrame frame = mFrames.get(i);
            ScrollingLayoutPolicy.Placement p = places.get(frame.mPaneId);
            float[] r = mRects.get(i);
            r[4] = p.left;
            r[5] = p.top;
            r[6] = p.right - p.left;
            r[7] = p.bottom - p.top;
            if (mTargets.get(i) != null) {
                mTargets.set(i, p);
                if (r[31] != 1f) continue;
            }
            // One that opens is laid out as it will stand.
            frame.place(p);
            android.widget.FrameLayout.LayoutParams lp =
                (android.widget.FrameLayout.LayoutParams) frame.getLayoutParams();
            r[8] = lp.leftMargin;
            r[9] = lp.topMargin;
            // So is the Display, which is uncovered on its way there (r[31]).
            if (r[31] == 1f) continue;
            r[0] = r[8];
            r[1] = r[9];
            r[2] = lp.width;
            r[3] = lp.height;
        }
        goOn();
        return true;
    }

    /** Every frame goes on from as far as the slide is, on the way it has now. */
    private void goOn() {
        float t = mT;
        for (int i = 0; i < mLeaving.size(); i++) aimLeaving(mLeaving.get(i), mLeavingRects.get(i), mLeaving.size() > 1);
        open();
        for (int i = 0; i < mFrames.size(); i++) {
            prepare(mFrames.get(i), mRects.get(i));
            aimText(i);
            step(mFrames.get(i), mRects.get(i), t);
        }
        for (int i = 0; i < mLeaving.size(); i++) box(mLeaving.get(i), mLeavingRects.get(i), t);
    }

    /**
     * The view under the page went {@code px} to the right on the screen, as a Dock at its left takes its room
     * or gives it: the frames still leave from where they stood there.
     */
    void viewMoved(int px) {
        if (!mFull || mEnded || !mStarted) return;
        for (int i = 0; i < mFrames.size(); i++) if (!mOpening.contains(mFrames.get(i))) mRects.get(i)[0] -= px;
        for (float[] r : mLeavingRects) r[0] -= px;
        for (Map.Entry<TilingDesktopView.PaneFrame, SlideCut> cut : mCuts.entrySet())
            if (!mOpening.contains(cut.getKey())) shifted(cut.getValue().from, -px, 0f);
        goOn();
    }

    /**
     * The frame that covers the most of the place given, where it starts ({@code from} 0) or ends
     * (4, as {@link #mRects} holds them), {@code but} one; -1 when none covers any. One that opens starts nowhere.
     */
    private int mostOver(float left, float top, float right, float bottom, int from, int but) {
        int most = -1;
        float area = 0f;
        for (int i = 0; i < mFrames.size(); i++) {
            float[] r = mRects.get(i);
            float wide = Math.min(right, r[from] + r[from + 2]) - Math.max(left, r[from]);
            float high = Math.min(bottom, r[from + 1] + r[from + 3]) - Math.max(top, r[from + 1]);
            if (i == but || wide <= 0f || high <= 0f || wide * high <= area) continue;
            if (from == 0 && mOpening.contains(mFrames.get(i))) continue;
            area = wide * high;
            most = i;
        }
        return most;
    }

    private void letLeavingGo() {
        for (TilingDesktopView.PaneFrame frame : mLeaving) page.letGo(frame);
        mLeaving.clear();
        mLeavingRects.clear();
    }

    /** Whether the slide still records what the render places: armed and not yet started, a ride to its end. */
    boolean recording() {
        return (mRide || !mStarted) && !mEnded;
    }

    /** Whether the keyboard's move carries this slide ({@link #ride}). */
    boolean rides() {
        return mRide;
    }

    /** The page's last drawing as this slide was armed. */
    private final long mArmedAtDrawing;

    /** Full screen takes the frames over ({@link #undrawnRide}): each stands, its text too, where the ride found it. */
    void handOver() {
        turnBack();
        for (com.termux.view.TerminalView text : mTexts) if (text != null) text.dropTravelDisplacement();
    }

    /** Whether nothing was drawn since the keyboard began to carry the frames: they still show where they stood. */
    boolean undrawnRide() {
        return mRide && !mEnded && page.getDrawingTime() == mArmedAtDrawing;
    }

    /** The keyboard has gone {@code share} (0 to 1) of its way: every frame stands as far along its own. */
    void rideTo(float share) {
        if (mEnded || share == mT) return;
        mT = share;
        for (int i = 0; i < mFrames.size(); i++) rideStep(i);
        rideLeaving();
        if (page.handlesGoAlong()) page.moveHandles(mT);
        else if (!mFrames.isEmpty()) page.showEdgesAt(edgeScaleNow());
    }

    /** What the gaps between the panes are shortened by where the ride stands. */
    float edgeScaleNow() {
        return mEdgeScaleFrom + (mEdgeScaleY - mEdgeScaleFrom) * mT;
    }

    /**
     * Frame {@code at} as far along as the ride: its box, and its text with it. The rows are drawn
     * once, where they stand at the end the frame is laid out for, and the text's frame is moved by
     * what is left of the way, so no row and no terminal effect is worked out again before the ride
     * lands.
     */
    private void rideStep(int at) {
        float[] r = mRects.get(at);
        step(mFrames.get(at), r, mT);
        // What a slide taken over had left of its text's way.
        if (r[10] != 0f || r[11] != 0f)
            mFrames.get(at).setContentShift(Math.round(r[10] * (1f - mT)), Math.round(r[11] * (1f - mT)));
        com.termux.view.TerminalView text = mTexts.get(at);
        if (text == null) return;
        int change = Math.round(r[7] - r[23]);
        boolean grows = change > 0;
        com.termux.app.terminal.PaneContentFrame carried = textFrame(text);
        text.setTravelDisplacement(change, carried == null ? mT : grows ? 1f : 0f);
        if (carried != null) carried.carryTo(text.travelDisplacementFor(change) * (grows ? mT - 1f : mT));
    }

    /** Frame {@code at}'s rows drawn where they are at {@code t} (0 or 1), and their frame in its place. */
    private void landText(int at, float t) {
        com.termux.view.TerminalView text = mTexts.get(at);
        if (text == null) return;
        float[] r = mRects.get(at);
        text.setTravelDisplacement(Math.round(r[7] - r[23]), t);
        com.termux.app.terminal.PaneContentFrame carried = textFrame(text);
        if (carried != null) carried.endCarry();
    }

    /** What holds {@code text} and its effect, beside the pane's glass; null for a terminal without one. */
    @Nullable
    private static com.termux.app.terminal.PaneContentFrame textFrame(@NonNull com.termux.view.TerminalView text) {
        android.view.ViewParent parent = text.getParent();
        return parent instanceof com.termux.app.terminal.PaneContentFrame
            ? (com.termux.app.terminal.PaneContentFrame) parent : null;
    }

    /** The keyboard went back where it came from: so do the frames, laid out as they were. */
    void turnBack() {
        if (mEnded) return;
        mEnded = true;
        for (int i = 0; i < mFrames.size(); i++) {
            float[] r = mRects.get(i);
            // Laid out where it was, it is cut as it was there.
            mFrames.get(i).setSlideBox(mLaidCuts.get(mFrames.get(i)));
            mFrames.get(i).clearDragBox();
            showSolid(mFrames.get(i), r, 1f);
            TilingDesktopView.placeAt(mFrames.get(i), r[20], r[21], r[20] + r[22], r[21] + r[23]);
            landText(i, 0f);
        }
        letLeavingGo();
        settleTexts();
        page.landHandles();
        page.showEdgesAt(mEdgeScaleFrom);
        mHost.slideEnded(this);
    }

    /**
     * The rows stop travelling with the terminal's one resize, which lands them where they are
     * drawn; one whose size did not change after all lets go here, behind that resize.
     */
    private void settleTexts() {
        for (com.termux.view.TerminalView text : mTexts) {
            if (text != null) text.post(() -> text.settleTravelDisplacement(false));
        }
    }

    /**
     * A ride's {@link #take}: a frame that grows is laid out at its end at once, under the held
     * terminal grid, and shown at the size it had, so what comes into view is its own; one that
     * shrinks is laid out as it lands. Either way each is laid out once.
     */
    private void takeRiding(@NonNull TilingDesktopView.PaneFrame frame,
                            @NonNull ScrollingLayoutPolicy.Placement target, boolean created) {
        ViewGroup.LayoutParams lp = frame.getLayoutParams();
        int at = mFrames.indexOf(frame);
        if (created || !(lp instanceof android.widget.FrameLayout.LayoutParams)) {
            frame.place(target);
            return;
        }
        android.widget.FrameLayout.LayoutParams params = (android.widget.FrameLayout.LayoutParams) lp;
        // Whole pixels, as the layout takes them.
        int left = Math.round(target.left);
        int top = Math.round(target.top);
        int width = Math.round(target.right) - left;
        int height = Math.round(target.bottom) - top;
        if (at < 0) {
            if (params.leftMargin == left && params.topMargin == top && params.width == width
                && params.height == height) {
                frame.place(target);
                return;
            }
            at = beginRiding(frame, params);
        }
        float[] r = mRects.get(at);
        r[4] = left;
        r[5] = top;
        r[6] = width;
        r[7] = height;
        mAimLeaving = true;
        boolean grows = r[7] > r[23];
        if (grows) frame.place(target);
        mTargets.set(at, grows ? null : target);
        r[8] = params.leftMargin;
        r[9] = params.topMargin;
        prepare(frame, r);
        rideStep(at);
    }

    /** What cut a ride's frames where they were laid out as it began, null for one nothing did ({@link #turnBack}). */
    @NonNull private final Map<TilingDesktopView.PaneFrame, float[]> mLaidCuts = new HashMap<>();

    /**
     * {@code frame}, laid out as {@code laid} says, rides from here on, so far to that same place: from it, or
     * from where the slide this ride took over had it ({@link #mFrom}). Its number among {@link #mFrames}. In a
     * ride {@link #mRects} holds that layout at 20, and at 10 what the slide's text had left to go.
     */
    private int beginRiding(@NonNull TilingDesktopView.PaneFrame frame,
                            @NonNull android.widget.FrameLayout.LayoutParams laid) {
        float[] r = new float[WAY];
        r[8] = r[20] = laid.leftMargin;
        r[9] = r[21] = laid.topMargin;
        r[22] = laid.width;
        r[23] = laid.height;
        System.arraycopy(r, 20, r, 0, 4);
        System.arraycopy(r, 20, r, 4, 4);
        float[] from = mFrom == null ? null : mFrom.get(frame);
        if (from != null) {
            System.arraycopy(from, 0, r, 0, 4);
            r[10] = from[4];
            r[11] = from[5];
            r[25] = from[10];
            r[26] = Math.min(from[10], solidFrom(r[22], r[23]));
        }
        mLaidCuts.put(frame, frame.cutNow());
        startCut(frame, cutFrom(frame));
        mFrames.add(frame);
        mRects.add(r);
        mTargets.add(null);
        com.termux.view.TerminalView text = frame.terminal();
        mTexts.add(text);
        // Where the rows stand now, ahead of the layout that follows.
        if (text != null) text.beginTravelDisplacement();
        return mFrames.size() - 1;
    }

    boolean ended() {
        return mEnded;
    }

    /** Whether {@code frame} opens in this slide: laid out as it will stand. */
    boolean opens(@NonNull TilingDesktopView.PaneFrame frame) {
        return mOpening.contains(frame);
    }

    /** Whether {@code frame} slides. */
    boolean holds(@NonNull TilingDesktopView.PaneFrame frame) {
        return mFrames.contains(frame);
    }

    /**
     * The render places {@code frame} (pane {@code id}) at {@code target}; {@code created} when the
     * frame is new, which stands at its place at once, or in a split opens there ({@link #open}). A frame
     * that keeps its place is placed as usual.
     */
    void take(@NonNull TilingDesktopView.PaneFrame frame, long id, @NonNull ScrollingLayoutPolicy.Placement target,
              boolean created) {
        if (mRide) {
            takeRiding(frame, target, created);
            return;
        }
        int at = mFrames.indexOf(frame);
        if (at >= 0) {
            // Placed again by a later render before the start (the mode's exit): the newest target is the end.
            float[] r = mRects.get(at);
            r[4] = target.left;
            r[5] = target.top;
            r[6] = target.right - target.left;
            r[7] = target.bottom - target.top;
            if (mTargets.get(at) != null) mTargets.set(at, target);
            if (mTargets.get(at) == null || r[31] == 1f) frame.place(target);
            return;
        }
        boolean carried = id == mCarried;
        if (created) frame.place(target);
        ViewGroup.LayoutParams lp = frame.getLayoutParams();
        boolean opens = mSplit && (created || carried);
        if (!(lp instanceof android.widget.FrameLayout.LayoutParams) || (created && !carried && !opens)) {
            if (!created) frame.place(target);
            return;
        }
        android.widget.FrameLayout.LayoutParams params = (android.widget.FrameLayout.LayoutParams) lp;
        float[] r = new float[WAY];
        // The carried pane starts where it is laid out until start() gives it the pill.
        r[0] = params.leftMargin;
        r[1] = params.topMargin;
        r[2] = params.width;
        r[3] = params.height;
        r[4] = target.left;
        r[5] = target.top;
        r[6] = target.right - target.left;
        r[7] = target.bottom - target.top;
        // Nothing shows through the Display's picture: on its way to full screen it has its size there from
        // the start and is uncovered, or the room it grows into stands empty until it lands.
        boolean ahead = mFull && !created && frame.holdsDisplay() && r[6] >= r[2] && r[7] >= r[3];
        if (ahead) {
            frame.place(target);
            r[31] = 1f;
        }
        r[8] = params.leftMargin;
        r[9] = params.topMargin;
        // Turned back mid-way: from where the last slide left it, its text where it stood.
        float[] from = mFrom == null ? null : mFrom.get(frame);
        if (from != null) {
            r[0] = from[0];
            r[1] = from[1];
            r[2] = from[2];
            r[3] = from[3];
            r[10] = from[4];
            r[11] = from[5];
            r[13] = frame.nearLine();
            r[16] = from[6];
            r[25] = from[10];
            r[29] = from[11];
        } else if (created && overTiles()) {
            r[29] = 1f;
        }
        r[0] += mStartX;
        r[1] += mStartY;
        // Behind a Float it comes into sight where it will stand.
        if (created && overTiles()) System.arraycopy(r, 4, r, 0, 4);
        if (opens && r[25] == 0f) r[25] = solidFrom(r[6], r[7]);
        // Split again as it opens, a pane may end smaller than it was to be: whole there all the same.
        r[26] = Math.min(r[25], solidFrom(r[6], r[7]));
        r[18] = r[19] = from == null ? frame.edgeOut() : from[7];
        r[32] = frame.barInLeft();
        r[33] = frame.barInRight();
        float[] room = new float[2];
        frame.roomNow(room);
        r[20] = r[22] = from == null ? room[0] : from[8];
        r[21] = r[23] = from == null ? room[1] : from[9];
        // Full screen's room may be known only behind this render (aimAgain): its pane waits for it.
        if (!carried && !opens && !mFull && standsAt(r)) {
            frame.place(target);
            if (from != null) frame.restContent();
            frame.landBar();
            return;
        }
        mFrames.add(frame);
        if (carried) mCarriedFrame = frame;
        if (opens) mOpening.add(frame);
        mTargets.add(created ? null : target);
        mRects.add(r);
        // The carried pane comes from the finger, over every window; one that opens has its window's from holdWindows.
        startCut(frame, opens || carried ? null : shifted(cutFrom(frame), mStartX, mStartY));
        prepare(frame, r);
        step(frame, r, 0f);
    }

    /** Whether the way {@code r} ends where it starts, on the whole px its end is laid out on. */
    private static boolean standsAt(@NonNull float[] r) {
        return Math.abs(r[0] - Math.round(r[4])) < 0.5f && Math.abs(r[1] - Math.round(r[5])) < 0.5f
            && Math.abs(r[0] + r[2] - Math.round(r[4] + r[6])) < 0.5f
            && Math.abs(r[1] + r[3] - Math.round(r[5] + r[7])) < 0.5f;
    }

    /** The most {@code frame}'s box grows past its laid-out bounds on the way: how far its glass records. */
    private void prepare(@NonNull TilingDesktopView.PaneFrame frame, @NonNull float[] r) {
        ViewGroup.LayoutParams lp = frame.getLayoutParams();
        float reach = Math.max(Math.max(r[2], r[6]) - lp.width, Math.max(r[3], r[7]) - lp.height);
        // A ride moves each picture as it is, worked out once (rideStep).
        frame.prepareDragBox(Math.round(Math.max(0f, reach)), !mRide);
    }

    /** {@code frame} is taken over by something that moves it itself (a keyboard cover): it stands at its end at once. */
    void release(@NonNull TilingDesktopView.PaneFrame frame) {
        int at = mFrames.indexOf(frame);
        if (at < 0) return;
        ScrollingLayoutPolicy.Placement target = mTargets.get(at);
        showSolid(frame, mRects.get(at), 1f);
        if (mRide) landText(at, 1f);
        mFrames.remove(at);
        if (mRide) mTexts.remove(at);
        mTargets.remove(at);
        mRects.remove(at);
        if (frame == mCarriedFrame) mCarriedFrame = null;
        mOpening.remove(frame);
        SlideCut cut = mCuts.remove(frame);
        frame.setSlideBox(cut == null ? null : cut.to);
        if (target != null) frame.place(target);
        else frame.clearDragBox();
        frame.landBar();
        EndLook look = mBareAtEnd.remove(frame);
        if (look != null) look.wear();
        if (!mRide) frame.restContent();
    }

    /** The page's windows as the render set them: a frame on its way goes from the cut it had to its new window's. */
    void holdWindows(@NonNull List<Windows.Box> boxes, @NonNull Map<Long, Windows.Box> clips,
                     @NonNull List<Windows.Edge> edges, float edgeScaleY) {
        mBoxes = boxes;
        mClips = clips;
        mEdges = edges;
        mEdgeScaleY = edgeScaleY;
        for (int i = 0; i < mFrames.size(); i++) {
            TilingDesktopView.PaneFrame frame = mFrames.get(i);
            SlideCut cut = mCuts.get(frame);
            Windows.Box clip = clips.get(frame.mPaneId);
            Windows.Box window = clip == null ? null : page.windowHolding(boxes, clip);
            cut.to = clip == null ? null : page.cutOf(clip, window);
            // A pane that opens comes from its window's edge, not from past it; full screen's from where that pushed it.
            if (mOpening.contains(frame) && mSplit)
                cut.from = mFull || clip == null ? null : page.cutOf(window == null ? clip : window, window);
            float[] r = mRects.get(i);
            int left = leftAt(r, mT);
            int top = topAt(r, mT);
            cut(frame, r, mT, left, top, rightAt(r, mT), bottomAt(r, mT));
            frame.cutAgain();
        }
    }

    /**
     * The renders are done: the frames slide, the carried pane's from {@code pill} (strip
     * coordinates, left, top, right, bottom; null keeps where it was laid out), and the layout is
     * applied at the end.
     */
    void start(@Nullable float[] pill) {
        if (mEnded) return;
        startLeaving();
        if (mSplit) open();
        mStarted = true;
        mFloatsFrom = page.floatsShown();
        if (mFrames.isEmpty()) {
            finish();
            return;
        }
        TilingDesktopView.PaneFrame carried = mCarriedFrame;
        int at = carried == null ? -1 : mFrames.indexOf(carried);
        if (!mSplit && pill != null && at >= 0) {
            float[] r = mRects.get(at);
            r[0] = pill[0];
            r[1] = pill[1];
            r[2] = pill[2] - pill[0];
            r[3] = pill[3] - pill[1];
            prepare(carried, r);
            step(carried, r, 0f);
        }
        for (int i = 0; i < mFrames.size(); i++) aimText(i);
        page.setHandlesShown(page.handlesGoAlong());
        ValueAnimator slide = ValueAnimator.ofFloat(0f, 1f);
        slide.setDuration(StackMotion.moveMs(page.getContext()));
        slide.setInterpolator(new PathInterpolator(StackMotion.EASE[0], StackMotion.EASE[1], StackMotion.EASE[2],
            StackMotion.EASE[3]));
        slide.addUpdateListener(a -> {
            float t = (float) a.getAnimatedValue();
            for (int i = 0; i < mFrames.size(); i++) step(mFrames.get(i), mRects.get(i), t);
            for (int i = 0; i < mLeaving.size(); i++) {
                mLeaving.get(i).fadeOffLine(a.getAnimatedFraction());
                box(mLeaving.get(i), mLeavingRects.get(i), t);
            }
            page.moveHandles(t);
            showFloats(t);
        });
        slide.addListener(new android.animation.AnimatorListenerAdapter() {
            @Override
            public void onAnimationEnd(android.animation.Animator animation) {
                finish();
            }
        });
        mAnimator = slide;
        slide.start();
        page.postDelayed(mBackstop, backstopMs(animatorScale()
            * com.termux.app.AnimationSpeed.multiplier(page.getContext())));
    }

    /**
     * Every pane a split shows anew opens from the edge away from the one whose room it stands in
     * ({@link #openingFrom}), or where the maximised one that hid it goes; one that stands in none's is at its place.
     */
    private void open() {
        for (int i = mOpening.size() - 1; i >= 0; i--) {
            // Under a Float it is at its place already.
            if (overTiles()) break;
            TilingDesktopView.PaneFrame frame = mOpening.get(i);
            int at = mFrames.indexOf(frame);
            float[] place = target(at);
            int stood = mostOver(place[0], place[1], place[2], place[3], 0, at);
            float[] from;
            if (stood >= 0) from = pushedTo(openingFrom(place, target(stood)), place, start(stood));
            else if (frame == mCarriedFrame) from = openingFrom(place, place);
            else from = uncoveredFrom(frame, place);
            if (from == null) {
                release(frame);
                continue;
            }
            float[] r = mRects.get(at);
            r[0] = from[0];
            r[1] = from[1];
            r[2] = from[2] - from[0];
            r[3] = from[3] - from[1];
            prepare(frame, r);
            step(frame, r, 0f);
        }
    }

    /**
     * Where frame {@code at}'s text goes in it on the way: to its place there once it is laid out at
     * its end, in the look it takes then. A shell's rows go where its one resize, at the end, puts
     * them: the last line stays in a pane that shrinks, and one that grows shows the lines above.
     * The dropped pane, laid out where it was picked up, shows them there from the start.
     */
    private void aimText(int at) {
        TilingDesktopView.PaneFrame frame = mFrames.get(at);
        // A split's opened pane is laid out as it will stand.
        if (mRide || mOpening.contains(frame)) return;
        float[] r = mRects.get(at);
        EndLook look = mBareAtEnd.get(frame);
        if (look != null) {
            r[13] = frame.nearLine();
            r[14] = look.lined() ? 1f : 0f;
        }
        ViewGroup.LayoutParams laid = frame.getLayoutParams();
        float[] now = new float[3];
        float[] end = new float[3];
        frame.textAt(laid.width, laid.height, now);
        // It may land going on under a camera at a side it was clear of, or clear of one it was under.
        ScrollingLayoutPolicy.Placement target = mTargets.get(at);
        r[34] = target == null ? 0f : Math.round(target.reachLeft) - frame.sideLeft();
        r[35] = target == null ? 0f : Math.round(target.reachRight) - frame.sideRight();
        int width = Math.round(r[6] - r[34] - r[35]);
        int height = Math.round(r[7]);
        if (look != null) look.textAt(width, height, end);
        else frame.textAt(width, height, end);
        r[15] = end[0] + r[34] - now[0];
        // A drop's new look may size the shell as it begins: only what is left from there.
        float rows = end[2] - now[2];
        r[12] = end[1] - now[1] + rows;
        // Where a bare window shows them they go on up to its top; elsewhere the grid is the first.
        boolean history = look == null ? frame.historyBand() : look.history();
        r[17] = rows <= 0f ? 0f : history ? end[1] + rows : rows;
        if (mFull) {
            // Back from full screen its rows went by there: the bare look lands with them, or they fade in from nothing.
            if (rows <= 0f && history) r[17] = end[1];
            // On the way in those a bare window shows are there from the first frame.
            if ((mFrom == null || !mFrom.containsKey(frame)) && frame.historyBand()) r[16] = now[1];
        }
        if (frame == mCarriedFrame) {
            r[10] = r[15];
            r[11] = r[12];
            r[16] = r[17];
        }
        // A drop's frames took their looks as it began.
        if (!mSplit) return;
        r[19] = (look == null ? frame.bare() : look.bare()) ? 1f : 0f;
        float[] room = new float[2];
        if (look != null) look.roomIn(room);
        else frame.roomLaid(room);
        r[22] = room[0];
        r[23] = room[1];
        if (r[31] == 1f) placeAhead(frame, r);
        // Full screen has no title bar. One that does not go along to its title line comes with that as it lands.
        r[27] = frame.barShown();
        r[28] = frame.barStays() && !(mFull && look != null && look.lined() && frame.lineShare() < 0f) ? 1f : 0f;
    }

    /**
     * The Display, laid out ahead of its box (r[31]): with the room its title gives back as well, which its
     * picture moves up into on the way, or a strip as tall as the title stands empty under it until it lands.
     */
    private static void placeAhead(@NonNull TilingDesktopView.PaneFrame frame, @NonNull float[] r) {
        float[] room = new float[2];
        frame.roomLaid(room);
        float gives = Math.max(0f, room[0] + room[1] - r[22] - r[23]);
        TilingDesktopView.placeAt(frame, r[4], r[5], r[4] + r[6], r[5] + r[7] + gives);
    }

    /** Ends the slide where it is going: every frame laid out at its new place, the windows and handles back. */
    void finish() {
        if (mEnded) return;
        mEnded = true;
        page.removeCallbacks(mBackstop);
        ValueAnimator slide = mAnimator;
        mAnimator = null;
        if (slide != null) {
            slide.removeAllListeners();
            slide.removeAllUpdateListeners();
            slide.cancel();
        }
        for (int i = 0; i < mFrames.size(); i++) {
            TilingDesktopView.PaneFrame frame = mFrames.get(i);
            ScrollingLayoutPolicy.Placement target = mTargets.get(i);
            // The keyboard may still hold the shells as this lands.
            com.termux.view.TerminalView text = mRide || target == null ? null : frame.terminal();
            if (text != null) text.landHeldGrid();
            if (target != null) frame.place(target);
            else frame.clearDragBox();
            showSolid(frame, mRects.get(i), 1f);
            if (mRide) landText(i, 1f);
            frame.landBar();
            EndLook look = mBareAtEnd.remove(frame);
            if (look != null) look.wear();
            if (!mRide) frame.restContent();
        }
        letLeavingGo();
        showFloats(1f);
        if (mNarrowsAtEnd) page.setViewport(false, mBareAtLast);
        if (mRide) settleTexts();
        page.landHandles();
        List<Windows.Box> boxes = mBoxes;
        Map<Long, Windows.Box> clips = mClips;
        List<Windows.Edge> edges = mEdges;
        if (boxes != null && clips != null && edges != null) page.setWindows(boxes, clips, edges, mEdgeScaleY);
        mHost.slideEnded(this);
    }

    /** The carried pane's frame on its way, strip coordinates (left, top, right, bottom), into {@code out}; for tests. */
    boolean carriedBox(@NonNull float[] out, float t) {
        for (int i = 0; i < mFrames.size(); i++) {
            if (mFrames.get(i) != mCarriedFrame) continue;
            float[] r = mRects.get(i);
            out[0] = r[0] + (r[4] - r[0]) * t;
            out[1] = r[1] + (r[5] - r[1]) * t;
            out[2] = out[0] + r[2] + (r[6] - r[2]) * t;
            out[3] = out[1] + r[3] + (r[7] - r[3]) * t;
            return true;
        }
        return false;
    }

    /** Frame {@code at}'s end place, strip coordinates (left, top, right, bottom). */
    @NonNull
    private float[] target(int at) {
        float[] r = mRects.get(at);
        return new float[] {r[4], r[5], r[4] + r[6], r[5] + r[7]};
    }

    /** Frame {@code at}'s place at the start, as {@link #target}. */
    @NonNull
    private float[] start(int at) {
        float[] r = mRects.get(at);
        return new float[] {r[0], r[1], r[0] + r[2], r[1] + r[3]};
    }

    /**
     * {@code frame} shown {@code t} along its way {@code r}, its edges on whole px: between two, the
     * ground beside what the frame holds would leave a line there.
     */
    private void box(@NonNull TilingDesktopView.PaneFrame frame, @NonNull float[] r, float t) {
        int left = leftAt(r, t);
        int top = topAt(r, t);
        int right = rightAt(r, t);
        int bottom = bottomAt(r, t);
        cut(frame, r, t, left, top, right, bottom);
        frame.setDragBox(left - r[8], top - r[9], right - left, bottom - top);
        if (r[25] > 0f || r[29] != r[30]) {
            showSolid(frame, r, solid(right - left, bottom - top, r[25] + (r[26] - r[25]) * t)
                * (1f - r[29] - (r[30] - r[29]) * t));
        }
    }

    private static void showSolid(@NonNull TilingDesktopView.PaneFrame frame, @NonNull float[] r, float share) {
        if (share == 1f && r[24] == 0f) return;
        // Set each time: the render a slide takes over in shows every pane whole again.
        r[24] = share - 1f;
        frame.setAlpha(share);
    }

    private static int leftAt(@NonNull float[] r, float t) {
        return Math.round(r[0] + (r[4] - r[0]) * t);
    }

    private static int topAt(@NonNull float[] r, float t) {
        return Math.round(r[1] + (r[5] - r[1]) * t);
    }

    private static int rightAt(@NonNull float[] r, float t) {
        return Math.round(r[0] + r[2] + (r[4] + r[6] - r[0] - r[2]) * t);
    }

    private static int bottomAt(@NonNull float[] r, float t) {
        return Math.round(r[1] + r[3] + (r[5] + r[7] - r[1] - r[3]) * t);
    }

    private void step(@NonNull TilingDesktopView.PaneFrame frame, @NonNull float[] r, float t) {
        mT = t;
        // The edge first: the box's corner rounds with it.
        if (r[18] != r[19]) frame.setEdgeOut(r[18] + (r[19] - r[18]) * t);
        box(frame, r, t);
        // The text goes with its frame, and what it keeps clear of there (a title bar, the top row
        // a bare pane reaches under, round corners) changes on the way: it lands where the layout
        // will have it.
        if (mRide || mOpening.contains(frame)) return;
        frame.setContentShift(Math.round(r[10] + (r[15] - r[10]) * t), Math.round(r[11] + (r[12] - r[11]) * t));
        frame.setBarIn(r[32] + (r[34] - r[32]) * t, r[33] + (r[35] - r[33]) * t);
        if (mSplit) {
            if (frame.setNearLine(r[13] + (r[14] - r[13]) * t)) page.barMoved();
            // Set as the slide starts: a render before it says whether the bar stays.
            if (mStarted) frame.setBarShown(r[27] + (r[28] - r[27]) * t);
            frame.setPictureRoom(Math.round(r[20] + (r[22] - r[20]) * t), Math.round(r[21] + (r[23] - r[21]) * t));
        }
        frame.showLinesAbove(Math.round(Math.max(r[16], r[17])), Math.round(r[16] + (r[17] - r[16]) * t));
    }
}
