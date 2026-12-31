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

    /** One frame's way in the slide. */
    private static final class Way {
        @NonNull final TilingDesktopView.PaneFrame frame;
        /** How its pane stands at the start, and at the end. */
        @NonNull final PaneStand from = new PaneStand(), to = new PaneStand();
        /** The placement it takes at the end; null for a frame laid out at its place already. */
        @Nullable ScrollingLayoutPolicy.Placement target;
        /** Where it is laid out meanwhile. */
        float laidLeft, laidTop;
        /** How much of itself it was shown at last, 0..1. */
        float shown = 1f;
        /** A split's pane that opens from nothing: laid out as it will stand, so only its box moves. */
        boolean opens;
        /** The Display on its way to full screen: laid out at its place there from the start, and uncovered. */
        boolean ahead;
        /** The look held for it, which it takes at the end ({@link #holdBare}). */
        @Nullable EndLook look;
        /** In a ride: the box it was laid out in as that began, and what cut it there ({@link #turnBack}). */
        @Nullable PaneStand began;
        /** In a ride: its terminal, null for none: the rows travel with the frame. */
        @Nullable com.termux.view.TerminalView text;

        Way(@NonNull TilingDesktopView.PaneFrame frame) {
            this.frame = frame;
        }

        void laidAt(@NonNull android.widget.FrameLayout.LayoutParams lp) {
            laidLeft = lp.leftMargin;
            laidTop = lp.topMargin;
        }

        /** How much taller it gets in a ride. */
        float grows() {
            return began == null ? 0f : to.height - began.height;
        }

        // Its edges on whole px: between two, the ground beside what the frame holds would leave a line there.

        int left(float t) {
            return Math.round(PaneStand.mix(from.left, to.left, t));
        }

        int top(float t) {
            return Math.round(PaneStand.mix(from.top, to.top, t));
        }

        int right(float t) {
            return Math.round(from.left + from.width + (to.left + to.width - from.left - from.width) * t);
        }

        int bottom(float t) {
            return Math.round(from.top + from.height + (to.top + to.height - from.top - from.height) * t);
        }
    }

    /** The frames that slide, in the order the render placed them. */
    @NonNull private final List<Way> mWays = new ArrayList<>();
    /** Where a step has a frame; reused, so a step allocates nothing. */
    @NonNull private final PaneStand mNow = new PaneStand();

    @Nullable
    private Way wayOf(@NonNull TilingDesktopView.PaneFrame frame) {
        for (int i = 0; i < mWays.size(); i++) if (mWays.get(i).frame == frame) return mWays.get(i);
        return null;
    }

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

    /** The box a step gives a frame; reused as {@link #mNow} is. */
    @NonNull private final float[] mCutNow = new float[PaneStand.CUT];

    /** What cut {@code frame} where it stood: as the slide before left it ({@link #mFrom}), or as it stands. */
    @Nullable
    private float[] cutFrom(@NonNull TilingDesktopView.PaneFrame frame) {
        PaneStand from = stood(frame);
        return from == null ? frame.cutNow() : from.cut == null ? null : from.cut.clone();
    }

    /** What cuts the frame of {@code way} at {@code t}, where it shows from {@code left} to {@code bottom}. */
    private void cut(@NonNull Way way, float t, float left, float top, float right, float bottom) {
        way.frame.setSlideBox(PaneStand.cutBetween(way.from, way.to, t, left, top, right, bottom, mCutNow) ? mCutNow : null);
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
    /** The carried pane's, once a render placed it. */
    @Nullable private Way mCarriedWay;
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
    /**
     * The keyboard's move ({@code controlbar/KeyboardMove}) carries the frames, not a clock of this
     * slide's own: {@link #rideTo} says how far, the finger's drag of the keyboard included, and
     * {@link #finish} or {@link #turnBack} lands it. Each render on the way says again where the
     * frames end.
     */
    private final boolean mRide;
    /** What a ride's gaps between panes were shortened by as it began. */
    private final float mEdgeScaleFrom;

    /**
     * A ride on the keyboard's move over {@code page}; see {@link #mRide}. {@code from}: where the slide it
     * takes over had the frames ({@link #giveTo}); null for none.
     */
    @NonNull
    static LandingSlide ride(@NonNull TilingDesktopView.Page page, @NonNull Host host,
                             @Nullable Map<TilingDesktopView.PaneFrame, PaneStand> from) {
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
    List<TilingDesktopView.PaneFrame> giveTo(@NonNull Map<TilingDesktopView.PaneFrame, PaneStand> from) {
        boxesNow(from);
        for (Way way : mWays) {
            PaneStand now = from.get(way.frame);
            now.textX = way.opens ? 0f : now.textX - way.to.textX;
            now.textY = way.opens ? 0f : now.textY - way.to.textY;
        }
        List<TilingDesktopView.PaneFrame> leaving = leaving();
        mLeaving.clear();
        return leaving;
    }

    /**
     * This ride takes over from {@code before}, which has ended: its frames, laid out where they were going, show
     * where they stood ({@link #mFrom}) and go on from there; those {@code leaving} close on the way.
     */
    void goOnFrom(@NonNull LandingSlide before, @NonNull List<TilingDesktopView.PaneFrame> leaving) {
        if (mFrom == null) return;
        for (Map.Entry<TilingDesktopView.PaneFrame, PaneStand> each : mFrom.entrySet()) {
            TilingDesktopView.PaneFrame frame = each.getKey();
            if (!(frame.getLayoutParams() instanceof android.widget.FrameLayout.LayoutParams)) continue;
            android.widget.FrameLayout.LayoutParams lp =
                (android.widget.FrameLayout.LayoutParams) frame.getLayoutParams();
            if (!leaving.contains(frame)) {
                Way way = beginRiding(frame, lp);
                prepare(way);
                rideStep(way);
                continue;
            }
            PaneStand stood = each.getValue();
            Way way = new Way(frame);
            way.from.boxOf(stood);
            way.to.boxOf(stood);
            way.laidAt(lp);
            way.from.solidFrom = way.to.solidFrom = stood.solidFrom;
            way.from.hidden = way.to.hidden = stood.hidden;
            mLeaving.add(way);
            startLeavingCut(way);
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
            Way way = mLeaving.get(i);
            if (mAimLeaving && aimLeaving(way, true) == null) {
                mLeaving.remove(i);
                page.letGo(way.frame);
                continue;
            }
            way.frame.fadeOffLine(mT);
            box(way, mT);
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
                 @Nullable Map<TilingDesktopView.PaneFrame, PaneStand> from) {
        this(page, carried, host, split, from, false);
    }

    private LandingSlide(@NonNull TilingDesktopView.Page page, long carried, @NonNull Host host, boolean split,
                         @Nullable Map<TilingDesktopView.PaneFrame, PaneStand> from, boolean ride) {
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
    @Nullable private final Map<TilingDesktopView.PaneFrame, PaneStand> mFrom;
    /** Where the slide before this one left {@code frame}; null when it had none. */
    @Nullable
    private PaneStand stood(@NonNull TilingDesktopView.PaneFrame frame) {
        return mFrom == null ? null : mFrom.get(frame);
    }

    /** How far the slide has gone, 0..1, as last stepped. */
    private float mT;

    /** How each frame stands now, those on their way out too, into {@code into}: what a slide that turns this one back starts from. */
    void boxesNow(@NonNull Map<TilingDesktopView.PaneFrame, PaneStand> into) {
        float[] pair = new float[2];
        for (Way way : mWays) {
            PaneStand now = standNow(way, pair);
            way.frame.contentShift(pair);
            now.textX = pair[0];
            now.textY = pair[1];
            into.put(way.frame, now);
        }
        for (Way way : mLeaving) into.put(way.frame, standNow(way, pair));
    }

    /** What the frame itself knows better is read from it. */
    @NonNull
    private PaneStand standNow(@NonNull Way way, @NonNull float[] pair) {
        PaneStand now = new PaneStand();
        now.between(way.from, way.to, mT);
        now.edgeOut = way.frame.edgeOut();
        way.frame.roomNow(pair);
        now.roomTop = pair[0];
        now.roomBottom = pair[1];
        now.cut = way.frame.cutNow();
        return now;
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
        for (Way way : mWays) way.look = null;
        leaving.addAll(leaving());
        mLeaving.clear();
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
        Way way = mSplit && !mEnded ? wayOf(frame) : null;
        if (way == null || way.opens) return false;
        way.look = look;
        return true;
    }

    /** {@code frame}'s bar goes along to the look held for it ({@link #holdBare}). */
    void takeBar(@NonNull TilingDesktopView.PaneFrame frame) {
        Way way = wayOf(frame);
        if (way != null && way.look != null) way.look.takeBar();
    }

    /**
     * The box {@code frame}'s terminal fills once it lands as a bare window (left, top, right,
     * bottom, in the frame's own px then), into {@code out}; false when it does not land as one.
     */
    boolean bareBoxAtEnd(@NonNull TilingDesktopView.PaneFrame frame, @NonNull float[] out) {
        Way way = mSplit && !mEnded ? wayOf(frame) : null;
        if (way == null) return false;
        EndLook look = way.look;
        if (!(look == null ? frame.bare() : look.bare())) return false;
        float[] room = new float[2];
        if (look != null) look.roomIn(room);
        else frame.roomLaid(room);
        out[0] = 0f;
        out[1] = room[0];
        out[2] = way.to.width;
        out[3] = way.to.height - room[1];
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
            float[] gone = covered(mLeaving.get(i).frame);
            float[] room = mLeaving.get(i).from.edges();
            if (gone == null) continue;
            // From that one's edge, not the place's own: a bare window's lies further out, and a gap would open between them.
            float[] line = openingFrom(own, gone);
            boolean flat = line[1] == line[3];
            return sameEdge(line, own, flat ? new float[] {place[0], room[1], place[2], room[3]}
                : new float[] {room[0], place[1], room[2], place[3]});
        }
        return null;
    }

    /**
     * The frames of the panes this split's render took from the window: they stay for the slide, closing
     * as a split opens ({@link #openingFrom}). Where each goes is known from the start on ({@link #startLeaving}).
     */
    @NonNull private final List<Way> mLeaving = new ArrayList<>();

    /** {@code frame}'s pane left the window in this render: its frame goes with the slide; false when it does not. */
    boolean leave(@NonNull TilingDesktopView.PaneFrame frame) {
        if (!mSplit || !recording() || !(frame.getLayoutParams() instanceof android.widget.FrameLayout.LayoutParams)) {
            return false;
        }
        mLeaving.add(new Way(frame));
        return true;
    }

    /**
     * Pane {@code id} is shown again while its frame was on its way out: that frame, which turns back
     * from where it stands; null when none of this slide's is its.
     */
    @Nullable
    TilingDesktopView.PaneFrame comeBack(long id) {
        if (!mSplit || !recording()) return null;
        for (Way way : mLeaving) {
            if (way.frame.mPaneId != id) continue;
            mLeaving.remove(way);
            way.frame.stay();
            return way.frame;
        }
        return null;
    }

    /** The frames on their way out. */
    @NonNull
    List<TilingDesktopView.PaneFrame> leaving() {
        List<TilingDesktopView.PaneFrame> frames = new ArrayList<>(mLeaving.size());
        for (Way way : mLeaving) frames.add(way.frame);
        return frames;
    }

    /**
     * Every pane that left goes to the edge away from the frame that takes its room, whose own edge
     * follows it there. One whose room no frame here takes is let go at once.
     */
    private void startLeaving() {
        boolean several = mLeaving.size() > 1;
        for (int i = mLeaving.size() - 1; i >= 0; i--) {
            Way way = mLeaving.get(i);
            TilingDesktopView.PaneFrame frame = way.frame;
            android.widget.FrameLayout.LayoutParams lp =
                (android.widget.FrameLayout.LayoutParams) frame.getLayoutParams();
            PaneStand stood = stood(frame);
            if (stood == null) way.from.box(lp.leftMargin, lp.topMargin, lp.width, lp.height);
            else way.from.boxOf(stood);
            way.from.moveBy(mStartX, mStartY);
            // One that was still opening, or closing already, goes on as see-through as it was.
            way.from.solidFrom = way.to.solidFrom = stood == null || stood.solidFrom == 0f
                ? solidFrom(way.from.width, way.from.height) : stood.solidFrom;
            way.laidAt(lp);
            way.from.hidden = stood == null ? 0f : stood.hidden;
            way.to.hidden = overTiles() ? 1f : way.from.hidden;
            Way taker = aimLeaving(way, several);
            if (taker == null) {
                mLeaving.remove(i);
                page.letGo(frame);
                continue;
            }
            frame.leaveBeside(taker.frame);
            startLeavingCut(way);
            box(way, 0f);
        }
    }

    /**
     * A frame on its way out stays in its window, whose edge it closes to; to full screen, which takes it
     * past that edge, it goes whole.
     */
    private void startLeavingCut(@NonNull Way way) {
        way.from.cut = shifted(cutFrom(way.frame), mStartX, mStartY);
        way.to.cut = mFull ? null : way.frame.windowNow();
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

    /** Where {@code way}, of a frame on its way out, goes; the way of the frame that takes its room, null for none. */
    @Nullable
    private Way aimLeaving(@NonNull Way way, boolean several) {
        float[] place = way.from.edges();
        if (overTiles()) {
            way.to.boxOf(way.from);
            prepare(way);
            return mostOver(place, true, null);
        }
        // A maximised pane closes where its own place in the row was.
        float[] own = covered(way.frame);
        if (own == null) own = place;
        Way taker = mostOver(own, true, null);
        if (taker == null) return null;
        float[] other = own == place ? null : covered(taker.frame);
        float[] end = taker.to.edges();
        float[] to;
        if (other == null) {
            to = openingFrom(place, taker.from.edges());
            // Full screen goes past the place's own edge too.
            if (several || mFull) pushedTo(to, place, end);
        } else {
            to = sameEdge(openingFrom(own, other), own, new float[] {Math.min(own[0], end[0]),
                Math.min(own[1], end[1]), Math.max(own[2], end[2]), Math.max(own[3], end[3])});
        }
        way.to.edges(to);
        prepare(way);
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
        for (Way way : mWays) if (!places.containsKey(way.frame.mPaneId)) return false;
        for (Way way : mWays) {
            ScrollingLayoutPolicy.Placement p = places.get(way.frame.mPaneId);
            way.to.box(p.left, p.top, p.right - p.left, p.bottom - p.top);
            if (way.target != null) {
                way.target = p;
                if (!way.ahead) continue;
            }
            // One that opens is laid out as it will stand.
            way.frame.place(p);
            android.widget.FrameLayout.LayoutParams lp =
                (android.widget.FrameLayout.LayoutParams) way.frame.getLayoutParams();
            way.laidAt(lp);
            // So is the Display, which is uncovered on its way there.
            if (!way.ahead) way.from.box(way.laidLeft, way.laidTop, lp.width, lp.height);
        }
        goOn();
        return true;
    }

    /** Every frame goes on from as far as the slide is, on the way it has now. */
    private void goOn() {
        float t = mT;
        for (Way way : mLeaving) aimLeaving(way, mLeaving.size() > 1);
        open();
        for (int i = 0; i < mWays.size(); i++) {
            Way way = mWays.get(i);
            prepare(way);
            aimText(way);
            step(way, t);
        }
        for (Way way : mLeaving) box(way, t);
    }

    /**
     * The view under the page went {@code px} to the right on the screen, as a Dock at its left takes its room
     * or gives it: the frames still leave from where they stood there.
     */
    void viewMoved(int px) {
        if (!mFull || mEnded || !mStarted) return;
        for (Way way : mWays) if (!way.opens) way.from.moveBy(-px, 0f);
        for (Way way : mLeaving) way.from.moveBy(-px, 0f);
        goOn();
    }

    /**
     * The way of the frame that covers the most of {@code place} (left, top, right, bottom), where it starts or
     * {@code atEnd}, {@code but} one; null when none covers any. One that opens starts nowhere.
     */
    @Nullable
    private Way mostOver(@NonNull float[] place, boolean atEnd, @Nullable Way but) {
        Way most = null;
        float area = 0f;
        for (Way way : mWays) {
            PaneStand stand = atEnd ? way.to : way.from;
            float wide = Math.min(place[2], stand.left + stand.width) - Math.max(place[0], stand.left);
            float high = Math.min(place[3], stand.top + stand.height) - Math.max(place[1], stand.top);
            if (way == but || wide <= 0f || high <= 0f || wide * high <= area) continue;
            if (!atEnd && way.opens) continue;
            area = wide * high;
            most = way;
        }
        return most;
    }

    private void letLeavingGo() {
        for (Way way : mLeaving) page.letGo(way.frame);
        mLeaving.clear();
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
        for (Way way : mWays) if (way.text != null) way.text.dropTravelDisplacement();
    }

    /** Whether nothing was drawn since the keyboard began to carry the frames: they still show where they stood. */
    boolean undrawnRide() {
        return mRide && !mEnded && page.getDrawingTime() == mArmedAtDrawing;
    }

    /** The keyboard has gone {@code share} (0 to 1) of its way: every frame stands as far along its own. */
    void rideTo(float share) {
        if (mEnded || share == mT) return;
        mT = share;
        for (int i = 0; i < mWays.size(); i++) rideStep(mWays.get(i));
        rideLeaving();
        if (page.handlesGoAlong()) page.moveHandles(mT);
        else if (!mWays.isEmpty()) page.showEdgesAt(edgeScaleNow());
    }

    /** What the gaps between the panes are shortened by where the ride stands. */
    float edgeScaleNow() {
        return mEdgeScaleFrom + (mEdgeScaleY - mEdgeScaleFrom) * mT;
    }

    /**
     * The frame of {@code way} as far along as the ride: its box, and its text with it. The rows are drawn
     * once, where they stand at the end the frame is laid out for, and the text's frame is moved by
     * what is left of the way, so no row and no terminal effect is worked out again before the ride
     * lands.
     */
    private void rideStep(@NonNull Way way) {
        step(way, mT);
        // What a slide taken over had left of its text's way.
        if (way.from.textX != 0f || way.from.textY != 0f)
            way.frame.setContentShift(Math.round(mNow.textX), Math.round(mNow.textY));
        com.termux.view.TerminalView text = way.text;
        if (text == null) return;
        int change = Math.round(way.grows());
        boolean grows = change > 0;
        com.termux.app.terminal.PaneContentFrame carried = textFrame(text);
        text.setTravelDisplacement(change, carried == null ? mT : grows ? 1f : 0f);
        if (carried != null) carried.carryTo(text.travelDisplacementFor(change) * (grows ? mT - 1f : mT));
    }

    /** The rows drawn where they are at {@code t} (0 or 1) of a ride, and their frame in its place. */
    private static void landText(@NonNull Way way, float t) {
        com.termux.view.TerminalView text = way.text;
        if (text == null) return;
        text.setTravelDisplacement(Math.round(way.grows()), t);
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
        for (int i = 0; i < mWays.size(); i++) {
            Way way = mWays.get(i);
            PaneStand began = way.began;
            // Laid out where it was, it is cut as it was there.
            way.frame.setSlideBox(began == null ? null : began.cut);
            way.frame.clearDragBox();
            showSolid(way, 1f);
            if (began != null)
                TilingDesktopView.placeAt(way.frame, began.left, began.top, began.left + began.width, began.top + began.height);
            landText(way, 0f);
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
        for (Way way : mWays) {
            com.termux.view.TerminalView text = way.text;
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
        Way way = wayOf(frame);
        if (way == null) {
            if (params.leftMargin == left && params.topMargin == top && params.width == width
                && params.height == height) {
                frame.place(target);
                return;
            }
            way = beginRiding(frame, params);
        }
        way.to.box(left, top, width, height);
        mAimLeaving = true;
        boolean grows = way.grows() > 0f;
        if (grows) frame.place(target);
        way.target = grows ? null : target;
        way.laidAt(params);
        prepare(way);
        rideStep(way);
    }

    /**
     * {@code frame}, laid out as {@code laid} says, rides from here on, so far to that same place: from it, or
     * from where the slide this ride took over had it ({@link #mFrom}), its text with what that had left to go.
     */
    @NonNull
    private Way beginRiding(@NonNull TilingDesktopView.PaneFrame frame, @NonNull android.widget.FrameLayout.LayoutParams laid) {
        Way way = new Way(frame);
        way.laidAt(laid);
        PaneStand began = way.began = new PaneStand();
        began.box(laid.leftMargin, laid.topMargin, laid.width, laid.height);
        began.cut = frame.cutNow();
        way.from.boxOf(began);
        way.to.boxOf(began);
        PaneStand stood = stood(frame);
        if (stood != null) {
            way.from.boxOf(stood);
            way.from.textX = stood.textX;
            way.from.textY = stood.textY;
            way.from.solidFrom = stood.solidFrom;
            way.to.solidFrom = Math.min(stood.solidFrom, solidFrom(began.width, began.height));
        }
        way.from.cut = cutFrom(frame);
        mWays.add(way);
        way.text = frame.terminal();
        // Where the rows stand now, ahead of the layout that follows.
        if (way.text != null) way.text.beginTravelDisplacement();
        return way;
    }

    boolean ended() {
        return mEnded;
    }

    /** Whether {@code frame} opens in this slide: laid out as it will stand. */
    boolean opens(@NonNull TilingDesktopView.PaneFrame frame) {
        Way way = wayOf(frame);
        return way != null && way.opens;
    }

    /** Whether {@code frame} slides. */
    boolean holds(@NonNull TilingDesktopView.PaneFrame frame) {
        return wayOf(frame) != null;
    }

    /** Where {@code frame} will be laid out as the slide ends, px on the strip; false for one that is there. */
    boolean restOf(@NonNull TilingDesktopView.PaneFrame frame, @NonNull android.graphics.Rect out) {
        Way way = mEnded ? null : wayOf(frame);
        if (way == null) return false;
        out.set(Math.round(way.to.left), Math.round(way.to.top), Math.round(way.to.left + way.to.width),
            Math.round(way.to.top + way.to.height));
        return true;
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
        Way placed = wayOf(frame);
        if (placed != null) {
            // Placed again by a later render before the start (the mode's exit): the newest target is the end.
            placed.to.box(target.left, target.top, target.right - target.left, target.bottom - target.top);
            if (placed.target != null) placed.target = target;
            if (placed.target == null || placed.ahead) frame.place(target);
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
        Way way = new Way(frame);
        PaneStand from = way.from, to = way.to;
        // The carried pane starts where it is laid out until start() gives it the pill.
        from.box(params.leftMargin, params.topMargin, params.width, params.height);
        to.box(target.left, target.top, target.right - target.left, target.bottom - target.top);
        // Nothing shows through the Display's picture: on its way to full screen it has its size there from
        // the start and is uncovered, or the room it grows into stands empty until it lands.
        way.ahead = mFull && !created && frame.holdsDisplay() && to.width >= from.width && to.height >= from.height;
        if (way.ahead) frame.place(target);
        way.laidAt(params);
        from.edgeOut = frame.edgeOut();
        float[] room = new float[2];
        frame.roomNow(room);
        from.roomTop = room[0];
        from.roomBottom = room[1];
        // Turned back mid-way: from where the last slide left it, its text where it stood.
        PaneStand stood = stood(frame);
        if (stood != null) {
            from.of(stood);
            from.nearLine = frame.nearLine();
        } else if (created && overTiles()) {
            from.hidden = 1f;
        }
        from.moveBy(mStartX, mStartY);
        // Behind a Float it comes into sight where it will stand.
        if (created && overTiles()) from.boxOf(to);
        if (opens && from.solidFrom == 0f) from.solidFrom = solidFrom(to.width, to.height);
        // Split again as it opens, a pane may end smaller than it was to be: whole there all the same.
        to.solidFrom = Math.min(from.solidFrom, solidFrom(to.width, to.height));
        // Where these go is known as it starts (aimText).
        to.edgeOut = from.edgeOut;
        to.roomTop = from.roomTop;
        to.roomBottom = from.roomBottom;
        from.barInLeft = frame.barInLeft();
        from.barInRight = frame.barInRight();
        // Full screen's room may be known only behind this render (aimAgain): its pane waits for it.
        if (!carried && !opens && !mFull && staysPut(way)) {
            frame.place(target);
            if (stood != null) frame.restContent();
            frame.landBar();
            return;
        }
        mWays.add(way);
        if (carried) mCarriedWay = way;
        way.opens = opens;
        way.target = created ? null : target;
        // The carried pane comes from the finger, over every window; one that opens has its window's from holdWindows.
        from.cut = opens || carried ? null : shifted(cutFrom(frame), mStartX, mStartY);
        prepare(way);
        step(way, 0f);
    }

    /** Whether {@code way} ends where it starts, on the whole px its end is laid out on. */
    private static boolean staysPut(@NonNull Way way) {
        PaneStand from = way.from, to = way.to;
        return Math.abs(from.left - Math.round(to.left)) < 0.5f && Math.abs(from.top - Math.round(to.top)) < 0.5f
            && Math.abs(from.left + from.width - Math.round(to.left + to.width)) < 0.5f
            && Math.abs(from.top + from.height - Math.round(to.top + to.height)) < 0.5f;
    }

    /** The most the frame's box grows past its laid-out bounds on the way: how far its glass records. */
    private void prepare(@NonNull Way way) {
        ViewGroup.LayoutParams lp = way.frame.getLayoutParams();
        float reach = Math.max(Math.max(way.from.width, way.to.width) - lp.width,
            Math.max(way.from.height, way.to.height) - lp.height);
        // A ride moves each picture as it is, worked out once (rideStep).
        way.frame.prepareDragBox(Math.round(Math.max(0f, reach)), !mRide);
    }

    /** {@code frame} is taken over by something that moves it itself (a keyboard cover): it stands at its end at once. */
    void release(@NonNull TilingDesktopView.PaneFrame frame) {
        Way way = wayOf(frame);
        if (way == null) return;
        showSolid(way, 1f);
        if (mRide) landText(way, 1f);
        mWays.remove(way);
        if (way == mCarriedWay) mCarriedWay = null;
        frame.setSlideBox(way.to.cut);
        if (way.target != null) frame.place(way.target);
        else frame.clearDragBox();
        frame.landBar();
        if (way.look != null) way.look.wear();
        if (!mRide) frame.restContent();
    }

    /** The page's windows as the render set them: a frame on its way goes from the cut it had to its new window's. */
    void holdWindows(@NonNull List<Windows.Box> boxes, @NonNull Map<Long, Windows.Box> clips,
                     @NonNull List<Windows.Edge> edges, float edgeScaleY) {
        mBoxes = boxes;
        mClips = clips;
        mEdges = edges;
        mEdgeScaleY = edgeScaleY;
        for (int i = 0; i < mWays.size(); i++) {
            Way way = mWays.get(i);
            Windows.Box clip = clips.get(way.frame.mPaneId);
            Windows.Box window = clip == null ? null : page.windowHolding(boxes, clip);
            way.to.cut = clip == null ? null : page.cutOf(clip, window);
            // A pane that opens comes from its window's edge, not from past it; full screen's from where that pushed it.
            if (way.opens)
                way.from.cut = mFull || clip == null ? null : page.cutOf(window == null ? clip : window, window);
            cut(way, mT, way.left(mT), way.top(mT), way.right(mT), way.bottom(mT));
            way.frame.cutAgain();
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
        if (mWays.isEmpty()) {
            finish();
            return;
        }
        if (!mSplit && pill != null && mCarriedWay != null) {
            mCarriedWay.from.edges(pill);
            prepare(mCarriedWay);
            step(mCarriedWay, 0f);
        }
        for (int i = 0; i < mWays.size(); i++) aimText(mWays.get(i));
        page.setHandlesShown(page.handlesGoAlong());
        ValueAnimator slide = ValueAnimator.ofFloat(0f, 1f);
        slide.setDuration(StackMotion.moveMs(page.getContext()));
        slide.setInterpolator(new PathInterpolator(StackMotion.EASE[0], StackMotion.EASE[1], StackMotion.EASE[2],
            StackMotion.EASE[3]));
        slide.addUpdateListener(a -> {
            float t = (float) a.getAnimatedValue();
            for (int i = 0; i < mWays.size(); i++) step(mWays.get(i), t);
            for (int i = 0; i < mLeaving.size(); i++) {
                mLeaving.get(i).frame.fadeOffLine(a.getAnimatedFraction());
                box(mLeaving.get(i), t);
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
        // Under a Float each is at its place already.
        if (overTiles()) return;
        for (int i = mWays.size() - 1; i >= 0; i--) {
            Way way = mWays.get(i);
            if (!way.opens) continue;
            float[] place = way.to.edges();
            Way stood = mostOver(place, false, way);
            float[] from;
            if (stood != null) from = pushedTo(openingFrom(place, stood.to.edges()), place, stood.from.edges());
            else if (way == mCarriedWay) from = openingFrom(place, place);
            else from = uncoveredFrom(way.frame, place);
            if (from == null) {
                release(way.frame);
                continue;
            }
            way.from.edges(from);
            prepare(way);
            step(way, 0f);
        }
    }

    /**
     * Where the frame's text goes in it on the way: to its place there once it is laid out at
     * its end, in the look it takes then. A shell's rows go where its one resize, at the end, puts
     * them: the last line stays in a pane that shrinks, and one that grows shows the lines above.
     * The dropped pane, laid out where it was picked up, shows them there from the start.
     */
    private void aimText(@NonNull Way way) {
        // A split's opened pane is laid out as it will stand.
        if (mRide || way.opens) return;
        TilingDesktopView.PaneFrame frame = way.frame;
        PaneStand from = way.from, to = way.to;
        EndLook look = way.look;
        if (look != null) {
            from.nearLine = frame.nearLine();
            to.nearLine = look.lined() ? 1f : 0f;
        }
        ViewGroup.LayoutParams laid = frame.getLayoutParams();
        float[] now = new float[3];
        float[] end = new float[3];
        frame.textAt(laid.width, laid.height, now);
        // It may land going on under a camera at a side it was clear of, or clear of one it was under.
        ScrollingLayoutPolicy.Placement target = way.target;
        to.barInLeft = target == null ? 0f : Math.round(target.reachLeft) - frame.sideLeft();
        to.barInRight = target == null ? 0f : Math.round(target.reachRight) - frame.sideRight();
        int width = Math.round(to.width - to.barInLeft - to.barInRight);
        int height = Math.round(to.height);
        if (look != null) look.textAt(width, height, end);
        else frame.textAt(width, height, end);
        to.textX = end[0] + to.barInLeft - now[0];
        // A drop's new look may size the shell as it begins: only what is left from there.
        float rows = end[2] - now[2];
        to.textY = end[1] - now[1] + rows;
        // Where a bare window shows them they go on up to its top; elsewhere the grid is the first.
        boolean history = look == null ? frame.historyBand() : look.history();
        to.linesAbove = rows <= 0f ? 0f : history ? end[1] + rows : rows;
        if (mFull) {
            // Back from full screen its rows went by there: the bare look lands with them, or they fade in from nothing.
            if (rows <= 0f && history) to.linesAbove = end[1];
            // On the way in those a bare window shows are there from the first frame.
            if (stood(frame) == null && frame.historyBand()) from.linesAbove = now[1];
        }
        if (way == mCarriedWay) {
            from.textX = to.textX;
            from.textY = to.textY;
            from.linesAbove = to.linesAbove;
        }
        // A drop's frames took their looks as it began.
        if (!mSplit) return;
        to.edgeOut = (look == null ? frame.bare() : look.bare()) ? 1f : 0f;
        float[] room = new float[2];
        if (look != null) look.roomIn(room);
        else frame.roomLaid(room);
        to.roomTop = room[0];
        to.roomBottom = room[1];
        if (way.ahead) placeAhead(way);
        // Full screen has no title bar. One that does not go along to its title line comes with that as it lands.
        from.barShown = frame.barShown();
        to.barShown = frame.barStays() && !(mFull && look != null && look.lined() && frame.lineShare() < 0f) ? 1f : 0f;
    }

    /**
     * The Display, laid out ahead of its box ({@link Way#ahead}): with the room its title gives back as well, which its
     * picture moves up into on the way, or a strip as tall as the title stands empty under it until it lands.
     */
    private static void placeAhead(@NonNull Way way) {
        PaneStand to = way.to;
        float[] room = new float[2];
        way.frame.roomLaid(room);
        float gives = Math.max(0f, room[0] + room[1] - to.roomTop - to.roomBottom);
        TilingDesktopView.placeAt(way.frame, to.left, to.top, to.left + to.width, to.top + to.height + gives);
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
        for (int i = 0; i < mWays.size(); i++) {
            Way way = mWays.get(i);
            TilingDesktopView.PaneFrame frame = way.frame;
            ScrollingLayoutPolicy.Placement target = way.target;
            // The keyboard may still hold the shells as this lands.
            com.termux.view.TerminalView text = mRide || target == null ? null : frame.terminal();
            if (text != null) text.landHeldGrid();
            if (target != null) frame.place(target);
            else frame.clearDragBox();
            showSolid(way, 1f);
            if (mRide) landText(way, 1f);
            frame.landBar();
            EndLook look = way.look;
            way.look = null;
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
        if (mCarriedWay == null) return false;
        PaneStand now = new PaneStand();
        now.between(mCarriedWay.from, mCarriedWay.to, t);
        System.arraycopy(now.edges(), 0, out, 0, 4);
        return true;
    }

    /** The frame's box {@code t} along its {@code way}, what cuts it there, and how solid it is. */
    private void box(@NonNull Way way, float t) {
        int left = way.left(t);
        int top = way.top(t);
        int right = way.right(t);
        int bottom = way.bottom(t);
        cut(way, t, left, top, right, bottom);
        way.frame.setDragBox(left - way.laidLeft, top - way.laidTop, right - left, bottom - top);
        PaneStand from = way.from, to = way.to;
        if (from.solidFrom > 0f || from.hidden != to.hidden) {
            showSolid(way, solid(right - left, bottom - top, PaneStand.mix(from.solidFrom, to.solidFrom, t))
                * (1f - PaneStand.mix(from.hidden, to.hidden, t)));
        }
    }

    private static void showSolid(@NonNull Way way, float share) {
        if (share == 1f && way.shown == 1f) return;
        // Set each time: the render a slide takes over in shows every pane whole again.
        way.shown = share;
        way.frame.setAlpha(share);
    }

    /** The frame shown {@code t} along its way, and all that goes along with it: {@link PaneStand}'s fields, worn. */
    private void step(@NonNull Way way, float t) {
        mT = t;
        TilingDesktopView.PaneFrame frame = way.frame;
        PaneStand now = mNow;
        now.between(way.from, way.to, t);
        // The edge first: the box's corner rounds with it.
        if (way.from.edgeOut != way.to.edgeOut) frame.setEdgeOut(now.edgeOut);
        box(way, t);
        // The text goes with its frame, and what it keeps clear of there (a title bar, the top row
        // a bare pane reaches under, round corners) changes on the way: it lands where the layout
        // will have it.
        if (mRide || way.opens) return;
        frame.setContentShift(Math.round(now.textX), Math.round(now.textY));
        frame.setBarIn(now.barInLeft, now.barInRight);
        if (mSplit) {
            if (frame.setNearLine(now.nearLine)) page.barMoved();
            // Set as the slide starts: a render before it says whether the bar stays.
            if (mStarted) frame.setBarShown(now.barShown);
            frame.setPictureRoom(Math.round(now.roomTop), Math.round(now.roomBottom));
        }
        frame.showLinesAbove(Math.round(Math.max(way.from.linesAbove, way.to.linesAbove)), Math.round(now.linesAbove));
    }
}
