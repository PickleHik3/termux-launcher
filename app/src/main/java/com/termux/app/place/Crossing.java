package com.termux.app.place;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.termux.app.chrome.MotionLog;
import com.termux.app.page.PageKind;
import com.termux.app.place.PlaceChromeTravel.Frame;
import com.termux.app.terminal.GeometryScheduler;
import com.termux.app.wall.PageRef;

/**
 * A crossing (ADR 0012): one slide of the wall between Home and the Terminal, from the first frame
 * the wall moves to the frame it lands, owned here from begin to land. The activity hands it the
 * wall's frames and applies nothing of a crossing that this does not answer.
 *
 * <p>It holds, for the crossing's life:
 * <ul>
 *   <li>both halves' resolved arrangements (#141) and the store revision they were resolved at,
 *       taken at {@link #begin}, so every reader asks {@link #arrangement} or
 *       {@link #heldArrangement} and no one reads a changing layout mid-slide; a store that moved
 *       under the slide is the landing's to apply ({@link Landing#storeMoved});</li>
 *   <li>the hold the slide keeps on the content: the room it was committed with, the band the
 *       chrome's live edge rises through, the keyboard and the content pre-rolled for it, the
 *       grid's paused resize, and the travel cover the pane controller applies to the window in
 *       front;</li>
 *   <li>{@link SeamCrossing}, which stays the tested answerer of what each frame shows.</li>
 * </ul>
 *
 * <p>A frame is two calls, in the order the activity applies them: {@link #frame} for the seam's
 * answers, and {@link #keyboard} once the seam's layout pass has run (the keyboard's travel). A reversal, or a window chip tapped mid-slide,
 * needs nothing of its own: the rests stay, so no measurement jumps. {@link #land} clears everything the crossing held in one step; the stack's
 * dress, which the page's commit still reads, goes at {@link #end}.
 *
 * <p>Its adapter is only what moves: the {@link Stack}, the {@link Cover} and the
 * {@link Keyboard}; the dock's rows travel with their side, so a crossing asks nothing of them. Frames read and write fields only; nothing here
 * allocates after {@link #begin}.
 */
public final class Crossing {

    /** The docked keyboard, which travels with the wall. */
    public interface Stack {
        /** The keyboard's container drawn {@code px} below its layout. */
        void translate(float px);

        /**
         * The crossing's two ends by side, the wall's progress between them (0 the side it began on,
         * 1 the side it arrives on) and the way the leaving page slides out
         * ({@link KeyboardRide#LEAVES_LEFT} or {@link KeyboardRide#LEAVES_RIGHT}): a keyboard one end
         * has up rides with that end's page.
         */
        void sides(boolean fromHome, boolean toHome, float progress, int leavesDirection);

        /** The crossing is over: the page in front is drawn at its rest. */
        void endSides();
    }

    /** The travel cover, which the pane controller holds and applies to the window in front. */
    public interface Cover {
        void cover(int px);
    }

    /** The in-app keyboard, brought up for a slide. */
    public interface Keyboard {
        /** Bring the keyboard up below the screen for {@code target}'s half, quietly. */
        void preRoll(@NonNull PageKind target);
    }

    /** What a landing has left to do, read before the next crossing. The same object each time. */
    public static final class Landing {
        boolean held;
        boolean keyboardPreRolled;
        boolean contentPreRolled;
        boolean storeMoved;
        @Nullable GeometryScheduler.Transition gridHold;
        @NonNull SeamCrossing.Landing seam;

        Landing(@NonNull SeamCrossing.Landing seam) {
            this.seam = seam;
        }

        /** Whether the slide held the content: one geometry pass gives it its room now. */
        public boolean held() { return held; }
        /** Whether the keyboard was brought up for the slide rather than by the page. */
        public boolean keyboardPreRolled() { return keyboardPreRolled; }
        /** Whether the content was given the arriving room for the slide, under a paused grid. */
        public boolean contentPreRolled() { return contentPreRolled; }
        /**
         * Whether the arrangements' store moved while the crossing held them: the chrome reads the
         * store again from here, and the landing lays it out whole.
         */
        public boolean storeMoved() { return storeMoved; }
        /** The grid's paused resize, for the settle to end after its layout; null if none. */
        @Nullable public GeometryScheduler.Transition gridHold() { return gridHold; }
        /** What the seam's crossing has left to do; nothing for a hold let go on its own. */
        @NonNull public SeamCrossing.Landing seam() { return seam; }
    }

    @NonNull private final Stack mStack;
    @NonNull private final Cover mCover;
    @NonNull private final Keyboard mKeyboard;

    private final SeamCrossing mSeam = new SeamCrossing();

    // ---- What a crossing holds from begin ----
    @Nullable private PageKind mCommitted;
    /** The ends as the crossing began: the committed page's, and the other's it first reached. */
    @Nullable private SeamCrossing.Endpoint mHere;
    @Nullable private SeamCrossing.Endpoint mThere;
    private int mRevision;
    /** The committed half standing the seam's layout, made once per layout the seam stands. */
    @Nullable private ResolvedArrangement mStanding;
    @Nullable private ResolvedArrangement mStandingFrom;

    // ---- The hold on the content ----
    private boolean mHoldsContent;
    private int mHeldReservationPx;
    private int mHeldOverlapPx;
    private boolean mKeyboardPreRolled;
    @Nullable private PageKind mKeyboardPlace;
    private boolean mContentPreRolled;
    @Nullable private GeometryScheduler.Transition mGridHold;
    @Nullable private PageKind mRoomArriving;
    private int mRoomChangePx;
    private int mCoverPx;

    // ---- What the frames ease ----

    private final Landing mLanding = new Landing(new SeamCrossing.Landing());
    /** What a hold let go on its own hands back for the seam: nothing to do. Never written. */
    private final SeamCrossing.Landing mNoSeam = new SeamCrossing.Landing();

    public Crossing(@NonNull Stack stack, @NonNull Cover cover,
                    @NonNull Keyboard keyboard) {
        mStack = stack;
        mCover = cover;
        mKeyboard = keyboard;
    }

    // ---- Begin and frame ----

    /**
     * The crossing begins on the first frame that reaches {@code there}: both ends' arrangements
     * ({@link SeamCrossing.Endpoint#arrangement}, which a crossing's ends must carry) are held
     * from here to the landing. Called again for a frame that reaches another page of the other
     * half, the seam reads the ends again and everything else stays as it is held.
     *
     * @param revision the store revision the arrangements were resolved at
     */
    public void begin(@NonNull SeamCrossing.Endpoint here, @NonNull SeamCrossing.Endpoint there,
                      @NonNull SeamCrossing.Stage stage, int revision) {
        boolean begins = !crossing();
        if (begins && (here.arrangement == null || there.arrangement == null))
            throw new IllegalArgumentException("a crossing's ends carry their arrangements");
        mSeam.begin(here, there, stage);
        if (!begins) return;
        if (MotionLog.enabled) {
            MotionLog.log("crossing-begin", "revision=" + revision);
            com.termux.app.window.CrossingWindow.shared().open(android.os.SystemClock.uptimeMillis());
        }
        mCommitted = here.page.kind;
        mHere = here;
        mThere = there;
        mRevision = revision;
    }

    /**
     * One frame of the crossing: the seam's answers for it ({@link SeamCrossing#frame}), and the
     * dock's dress at the chrome's progress into the other half, handed to the row to draw.
     */
    @NonNull
    public SeamCrossing.Answers frame(@NonNull Frame frame, boolean dressable,
                                      boolean bandEaseRuns, boolean fieldUnderPalette) {
        return frame(frame, frame, dressable, bandEaseRuns, fieldUnderPalette);
    }

    /**
     * The same, with the wall's own frame beside the chrome's, which the look blend moves on
     * ({@link SeamCrossing#frame(Frame, Frame, boolean, boolean, boolean)}).
     */
    @NonNull
    public SeamCrossing.Answers frame(@NonNull Frame frame, @NonNull Frame wallFrame,
                                      boolean dressable, boolean bandEaseRuns,
                                      boolean fieldUnderPalette) {
        SeamCrossing.Answers answers = mSeam.frame(frame, wallFrame, dressable, bandEaseRuns,
            fieldUnderPalette);
        SeamCrossing.Endpoint here = mHere;
        SeamCrossing.Endpoint there = mThere;
        if (here != null && there != null) {
            // The wall moves toward the arriving side, so the leaving page slides the other way.
            mStack.sides(here.page.isHome(), there.page.isHome(),
                SeamTravel.otherEndFraction(wallFrame, here.page),
                KeyboardRide.leavesDirectionOf(wallFrame.towardSide));
        }
        return answers;
    }

    /**
     * The keyboard for this frame, once the seam's layout pass has run: drawn below its layout by
     * what the seam's reveal hides of it, which is returned (the cover reads it, {@link #coverAt}).
     *
     * @param keyboardPx the keyboard's height as its container lays it out, 0 while none is there
     */
    public float keyboard(@NonNull SeamCrossing.Answers seam, int keyboardPx) {
        float travel = KeyboardScene.keyboardTranslationPx(seam.keyboardReveal(), keyboardPx);
        mStack.translate(travel);
        return travel;
    }

    /**
     * One frame of a keyboard swipe, which drives the same travel by its finger while the wall
     * stands still: the stack drawn {@code translationPx} down, all of it the keyboard's, and the
     * cover for it under the hold.
     */
    public void keyboardSwipe(float translationPx) {
        mStack.translate(translationPx);
        coverAt(translationPx);
    }

    /** Whether a crossing has begun and not yet landed. */
    public boolean crossing() {
        return mCommitted != null;
    }

    /** The seam's answerer, for the chrome's reads between frames. */
    @NonNull
    public SeamCrossing seam() {
        return mSeam;
    }

    /**
     * The arrangement the chrome stands in: the committed half's, held from the crossing's begin,
     * standing the layout the seam composes from both halves while it stands one
     * ({@link SeamCrossing#layout}). At rest, {@code committed} itself.
     */
    @NonNull
    public ResolvedArrangement arrangement(@NonNull ResolvedArrangement committed) {
        ResolvedArrangement held = mCommitted == null || mHere == null ? committed
            : mHere.arrangement;
        if (held == null) held = committed;
        PlaceLayout seam = mSeam.layout();
        if (seam == null) return held;
        if (mStanding == null || mStandingFrom != held || mStanding.layout() != seam) {
            mStanding = held.standing(seam);
            mStandingFrom = held;
        }
        return mStanding;
    }

    /**
     * {@code page}'s arrangement as the crossing holds it, for every chrome reader while one runs;
     * null while none runs, and the store answers. {@code page} is the end it names ({@link
     * #heldEnd}).
     */
    @Nullable
    public ResolvedArrangement heldArrangement(@NonNull PageRef page) {
        SeamCrossing.Endpoint end = heldEnd(page);
        return end == null ? null : end.arrangement;
    }

    /**
     * The committed page a reader asking by {@code kind} alone is answered with while a crossing
     * runs whose committed end is of that kind: a Home pager that commits to another Home page
     * mid-settle moves the store's Home page in front, while the chrome still stands in the one
     * the crossing began on (C6). Null while none runs, or the committed end is of another kind.
     */
    @Nullable
    public PageRef heldCommittedPage(@NonNull PageKind kind) {
        SeamCrossing.Endpoint here = mHere;
        if (mCommitted == null || here == null || here.page.kind != kind) return null;
        return here.page;
    }

    /**
     * The end {@code page} names while a crossing runs: the end that is that page or whose
     * arrangement is resolved for it, else the end of its kind (Home's end for any Home page, the
     * Terminal's for the Terminal page); a page of a kind neither end has is no end, and the
     * store answers it (a Home ↔ Home crossing holds no Terminal half). Between two pages of
     * one kind (two Home pages), a page of that kind with no id said names the committed end:
     * the reader asking by kind alone is asking what the chrome stands in. Null while none runs.
     */
    @Nullable
    private SeamCrossing.Endpoint heldEnd(@NonNull PageRef page) {
        SeamCrossing.Endpoint here = mHere;
        SeamCrossing.Endpoint there = mThere;
        if (here == null || there == null) return null;
        if (page.id < 0 && here.page.kind == there.page.kind && page.kind == here.page.kind)
            return here;
        if (standsFor(here, page)) return here;
        if (standsFor(there, page)) return there;
        if (here.page.kind == page.kind) return here;
        if (there.page.kind == page.kind) return there;
        return null;
    }

    private static boolean standsFor(@NonNull SeamCrossing.Endpoint end, @NonNull PageRef page) {
        return end.page.equals(page)
            || (end.arrangement != null && end.arrangement.page().equals(page));
    }

    // ---- The hold on the content ----

    /** From here to the landing, the content keeps the room it was committed with. */
    public void hold(int reservationPx) {
        if (mHoldsContent) return;
        if (MotionLog.enabled) MotionLog.log("hold", "reservationPx=" + reservationPx);
        mHoldsContent = true;
        mHeldReservationPx = reservationPx;
    }

    public boolean holdsContent() {
        return mHoldsContent;
    }

    /** The content reservation the hold keeps. */
    public int heldReservationPx() {
        return mHeldReservationPx;
    }

    /**
     * How far the content reaches under the stack as the hold's pass laid it out
     * ({@link PlaceChromeTravel#heldOverlapPx}); ignored while nothing holds.
     */
    public void heldOverlap(int px) {
        if (mHoldsContent) mHeldOverlapPx = px;
    }

    /**
     * The keyboard brought up for {@code target}'s half for the rest of the slide, under the hold
     * ({@code reservationPx} is the room it is taken at, if it begins the hold).
     */
    public void preRollKeyboard(@NonNull PageKind target, int reservationPx) {
        hold(reservationPx);
        mKeyboardPreRolled = true;
        mKeyboardPlace = target;
        mKeyboard.preRoll(target);
    }

    public boolean keyboardPreRolled() {
        return mKeyboardPreRolled;
    }

    /** The page the pre-rolled keyboard travels toward; null while nothing is pre-rolled. */
    @Nullable
    public PageKind keyboardPlace() {
        return mKeyboardPlace;
    }

    /**
     * The content given {@code roomGivenBackPx} more room for the rest of the slide (ADR 0003,
     * amended): the hold's reservation drops by it. Answers whether the grid's resize still has to
     * be paused ({@link #gridHold(GeometryScheduler.Transition)}).
     */
    public boolean giveRoomBack(int roomGivenBackPx, int reservationPx) {
        hold(reservationPx);
        mContentPreRolled = true;
        mHeldReservationPx = Math.max(0, mHeldReservationPx - roomGivenBackPx);
        return mGridHold == null;
    }

    public boolean contentPreRolled() {
        return mContentPreRolled;
    }

    /** The grid's paused resize under a pre-rolled content, ended after the landing's layout. */
    public void gridHold(@Nullable GeometryScheduler.Transition hold) {
        mGridHold = hold;
    }

    /** Whether the room change toward {@code arriving} is known for this crossing. */
    public boolean knowsRoomToward(@NonNull PageKind arriving) {
        return arriving == mRoomArriving;
    }

    /** The room change toward the page it was last worked out for. */
    public int roomChangePx() {
        return mRoomChangePx;
    }

    /** Notes the room change toward {@code arriving}, worked out once per crossing. */
    public void roomChange(@NonNull PageKind arriving, int px) {
        mRoomArriving = arriving;
        mRoomChangePx = px;
    }

    /**
     * The travel cover for a frame whose stack is drawn {@code stackTranslationPx} down: however far
     * its live top stands up into the room the content holds ({@link
     * PlaceChromeTravel#coveredRoomPx}). Only while the content is held.
     */
    public void coverAt(float stackTranslationPx) {
        if (!mHoldsContent) return;
        int px = Math.max(0, PlaceChromeTravel.coveredRoomPx(mHeldOverlapPx, stackTranslationPx));
        mCoverPx = px;
        mCover.cover(px);
    }

    // ---- What the frames ease ----

    // ---- Land ----

    /**
     * The wall landed on {@code landed}: everything the crossing held is cleared in one step (the
     * content hold, the keyboard and content pre-rolls, the cover, the stack's translation and
     * sink, the rests and the held arrangements), the row lays out the landed half's rest, which its last frame already drew, and the seam's crossing lands.
     * Answers what the settle has left to do; {@code revision} is the store's now, and a store
     * that moved under the slide is the landing's to lay out ({@link Landing#storeMoved}).
     */
    @NonNull
    public Landing land(@NonNull PageRef landed, int revision) {
        if (MotionLog.enabled) MotionLog.log("land", "landed=" + landed + " revision=" + revision);
        Landing landing = releaseInto(mLanding);
        landing.storeMoved = mCommitted != null && revision != mRevision;
        landing.seam = mSeam.land(landed.kind);
        mCommitted = null;
        mHere = null;
        mThere = null;
        mRevision = 0;
        mStanding = null;
        mStandingFrom = null;
        return landing;
    }

    /**
     * The hold alone lets go, for a keyboard swipe that drove the travel while the wall stood still:
     * the content hold, the pre-rolls, the cover and the stack's translation, in one step. No seam
     * crossed, so the seam has nothing left to do.
     */
    @NonNull
    public Landing releaseHold() {
        Landing landing = releaseInto(mLanding);
        landing.storeMoved = false;
        landing.seam = mNoSeam;
        return landing;
    }

    @NonNull
    private Landing releaseInto(@NonNull Landing landing) {
        landing.held = mHoldsContent;
        landing.keyboardPreRolled = mKeyboardPreRolled;
        landing.contentPreRolled = mContentPreRolled;
        landing.gridHold = mGridHold;
        boolean covered = mHoldsContent || mCoverPx != 0;
        if (MotionLog.enabled) {
            MotionLog.log("hold-released", "held=" + mHoldsContent);
        }
        mHoldsContent = false;
        mHeldReservationPx = 0;
        mHeldOverlapPx = 0;
        mKeyboardPreRolled = false;
        mKeyboardPlace = null;
        mContentPreRolled = false;
        mRoomArriving = null;
        mRoomChangePx = 0;
        // The grid's hold is handed to the settle, which ends it after its layout.
        mGridHold = null;
        mStack.translate(0f);
        mStack.endSides();
        mCoverPx = 0;
        if (covered) mCover.cover(0);
        return landing;
    }

    /** After the page's commit, the stack's dress the seam kept through it lets go. */
    public void end() {
        mSeam.end();
    }

    /**
     * Whether nothing of a crossing is held: no hold, no pre-roll, no cover, no ease, no
     * rest, no arrangement, and the seam standing nothing. True between crossings.
     */
    public boolean idle() {
        return !mHoldsContent && mHeldReservationPx == 0 && mHeldOverlapPx == 0
            && !mKeyboardPreRolled && mKeyboardPlace == null && !mContentPreRolled
            && mGridHold == null && mRoomArriving == null && mRoomChangePx == 0 && mCoverPx == 0
            && mCommitted == null && mHere == null && mThere == null
            && mRevision == 0
            && mSeam.layout() == null && mSeam.other() == null && mSeam.keyboardDressPage() == null;
    }

    private static float clamp01(float value) {
        return value < 0f ? 0f : value > 1f ? 1f : value;
    }
}
