package com.termux.app.place;

import android.os.Trace;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.termux.app.chrome.ChromeRenderer;
import com.termux.app.terminal.GeometryScheduler;

/**
 * The crossing's per-frame driver (ADR 0018 D17, step one), moved out of the activity line for
 * line: the chrome's travel with the wall, the chrome between two Home pages, the seam as a frame
 * reaches it, the look blend and the room the travel reads. It reaches the activity only through
 * {@link Host}; the {@link Crossing} it drives is handed in.
 */
public final class CrossingController {

    /** What only the activity gives the crossing's driver. */
    public interface Host {
        // ---- window and views ------------------------------------------------------

        /** The activity, as the Context the animation speed is read in. */
        @NonNull android.content.Context context();

        /** Whether reduced motion is on. */
        boolean isReducedMotionEnabled();

        /** Whether the split panes are on. */
        boolean isSplitPanesEnabled();

        /** The preferences; null before they are read. */
        @Nullable com.termux.shared.termux.settings.preferences.TermuxAppSharedPreferences preferences();

        /** The chrome's renderer; null where the activity has none. */
        @Nullable com.termux.app.chrome.ChromeRenderer chrome();

        // ---- wall and pages --------------------------------------------------------

        /** The page the wall is committed to. */
        @NonNull com.termux.app.page.PageKind lastWallPage();

        /** The place the wall has committed to, the Terminal's page read as the display's while it is in front. */
        @NonNull com.termux.app.page.PageKind currentWallPlace();

        /** The pane wall's controller; null before it is built. */
        @Nullable com.termux.app.wall.PaneWallController paneWallController();

        /** The wall's pages. */
        com.termux.app.wall.WallPages wallPages();

        /** The id of the Home page in front. */
        int homePageInFront();

        /** The first Home page of the run Home's frame pages inside. */
        int homeRunFirst();

        /** The last Home page of that run; -1 for none. */
        int homeRunLast();

        /** Whether Home's pane has a controller yet. */
        boolean hasWidgetPaneController();

        /** How far Home's pager is shifted, as a fraction of its width. */
        float homePageShiftFraction();

        /** Whether Home's pager is settling. */
        boolean isHomePageSettling();

        /** The index of the Home page in front. */
        int homePageIndex();

        /** Runs {@code action} once Home's page settles. */
        void runWhenHomePageSettles(@NonNull Runnable action);

        /**
         * Home page {@code pageId}'s own keyboard as a crossing end carries it
         * ({@link PlaceKeyboard#pageKeyboard}); the crossing rule's Q1. Read once per pager step.
         */
        default int homePageKeyboard(int pageId) { return PlaceKeyboard.PAGE_REST; }

        /**
         * The two Home ends of a crossing between Home pages carry {@code leaving}'s and
         * {@code arriving}'s keyboards ({@code KeyboardRenderer#setHomePageKeyboards}).
         */
        default void setHomePagesKeyboards(int leaving, int arriving) {}

        /**
         * The window end of a crossing from Home carries the arriving page's own keyboard where it
         * differs from the Terminal's rest ({@code KeyboardRenderer#setWindowEndKeyboard}).
         */
        default void setWindowEndKeyboard(boolean fromHome, boolean toHome,
                                          boolean arrivingRestKeyboardUp) {}

        /**
         * Two Home pages that differ only in their keyboard, which no crossing pairs: the stack's
         * scene reads the pager's travel for them, so the keyboard rides with its page and
         * everything else stays ({@code KeyboardRenderer#setEnds}). {@code progress} 0 is the page
         * in front, 1 its neighbour.
         */
        default void rideHomePagesKeyboard(int leaving, int arriving, float progress,
                                           int leavesDirection) {}

        /** Home's pager is at rest on the page in front: it takes its own keyboard. */
        default void onHomePageAtRest() {}

        /** Whether the app drawer is engaged. */
        boolean isAppDrawerEngaged();

        /** Whether a surface editor is active. */
        boolean surfaceEditorActive();

        // ---- arrangement and dress -------------------------------------------------

        /** The layout store; null before the preferences are read. */
        @Nullable PlaceLayoutStore placeLayoutStore();

        /** The orientation the place is arranged for now. */
        PlaceOrientation currentPlaceOrientation();

        /** The arrangement on screen. */
        ResolvedArrangement arrangement();

        /** The arrangement the committed place wears. */
        ResolvedArrangement committedArrangement();

        /** {@code page}'s arrangement, the crossing's held one while it runs. */
        ResolvedArrangement arrangementOf(@NonNull com.termux.app.wall.PageRef page);

        /** {@code page}'s arrangement, the crossing's held one while it runs. */
        ResolvedArrangement arrangementOf(@NonNull com.termux.app.page.PageKind page);

        /** The revision the arrangements were resolved at. */
        int arrangementRevision();

        /** The half of the wall {@code page} is arranged in. */
        com.termux.app.wall.PageRef arrangedPageOf(@NonNull com.termux.app.page.PageKind page);

        /** The page the crossing's end for {@code page} stands on. */
        com.termux.app.wall.PageRef endpointPageOf(@NonNull com.termux.app.page.PageKind page);

        /** The dress {@code page} wears. */
        @NonNull com.termux.app.chrome.Dress dressOf(@NonNull com.termux.app.page.PageKind page);

        /** The dress {@code page} wears. */
        @NonNull com.termux.app.chrome.Dress dressOf(@NonNull com.termux.app.wall.PageRef page);

        /** The layout variant the dresses give {@code page}. */
        com.termux.app.place.LayoutVariant dressLayoutOf(@NonNull com.termux.app.wall.PageRef page);

        /** The look id of {@code page}. */
        int lookIdOf(@NonNull com.termux.app.wall.PageRef page);

        /** A crossing began: the legibility store stands down from measuring until it lands. */
        default void legibilityCrossingBegan() {}

        /**
         * A crossing between two kinds of page begins: the inks over each page's ground drift
         * from {@code here}'s to {@code there}'s on the crossing's curve, from what rest
         * measured, and the keyboard fades toward a page where it is down.
         */
        default void beginLegendBlend(@NonNull com.termux.app.wall.PageRef here,
                                      @NonNull com.termux.app.wall.PageRef there) {}

        /** The legends at {@code share} (0 at {@code here}'s ink, 1 at {@code there}'s). */
        default void legendBlend(float share) {}

        /** The blend is over; the landing's re-dress inks the legends for the page it lands on. */
        default void endLegendBlend() {}

        /** The look {@code page} wears. */
        com.termux.app.look.PageLook.Snapshot pageLookOf(@NonNull com.termux.app.wall.PageRef page);

        /** The stack dressed again for the half it now stands in. */
        void restyleStackForDress(boolean shapeDiffers);

        /** The layout variant last applied to the chrome; set to null to apply the next again. */
        void setAppliedChromeVariant(@Nullable com.termux.app.place.LayoutVariant variant);

        /** The chrome's layout applied for the place on screen. */
        void syncChromeArrangement();

        // ---- keyboard --------------------------------------------------------------

        /** The in-app keyboard; null before it is built. */
        @Nullable com.termux.app.terminal.inappkeyboard.TermuxInAppKeyboard inAppKeyboard();

        /** Whether the in-app keyboard is shown. */
        boolean isInAppKeyboardShown();

        /** Whether the keyboard floats in a frame of its own. */
        boolean isKeyboardFloating();

        /** Whether the committed place has its keyboard up. */
        boolean committedKeyboardVisible();

        /** Whether {@code place} brings its keyboard up on arrival. */
        boolean wantsKeyboardOnEnter(@NonNull com.termux.app.page.PageKind place);

        /** The keyboard's height as the pass measures it. */
        int keyboardMeasureHeightPx();

        /** The keyboard's height as last measured. */
        int keyboardDesiredHeightPx();

        /** The keyboard's height as the stack lays it out; 0 while it is down or floating. */
        int travelKeyboardLaidOutPx();

        /** Whether a display window is the Terminal's window in front (its keyboard form rules). */
        default boolean displayWindowInFront() {
            return false;
        }

        /** The IME's lift, px. */
        int imeLiftPx();

        /** Home's keyboard is always on: the cover does not apply to its rows (#309). */
        default boolean homeKeyboardAlwaysOn() {
            return false;
        }

        /** The room the content is reserved as applied. */
        int appliedContentReservationPx();

        /** The content held at the room it was committed with. */
        void beginTravelHold();

        /** Whether a keyboard swipe drives the travel. */
        boolean keyboardSwipeTravel();

        /** A keyboard up on both places crosses from one material to the other. */
        void syncKeyboardMaterialTravel(@NonNull com.termux.app.place.PlaceChromeTravel.Frame frame);

        // ---- container -------------------------------------------------------------

        /** The gap under the keyboard's container in this Style ({@link KeyboardRoom#edgeGapPx}). */
        int keyboardEdgeGapPx(boolean floating);

        /** How far below its layout the keyboard's container is drawn. */
        float keyboardTravelPx();

        // ---- chrome travel state ---------------------------------------------------

        /** The rest {@code place}'s chrome leaves. */
        com.termux.app.place.PlaceChromeTravel.Rest chromeRestOf(@NonNull com.termux.app.page.PageKind place);

        /** The rests as the travel frame asks for them, bound once. */
        com.termux.app.place.PlaceChromeTravel.States chromeRestStates();

        /** Whether a frame stands down on a joined Docked frame, bound once. */
        
        /** Whether something was moved or faded during this slide. */
        boolean chromeTravelMoved();

        /** Records that something was moved or faded during this slide. */
        void setChromeTravelMoved(boolean moved);

        /** A landing's re-dress still waiting for its post, had now. */
        void flushLandingRestyle();

        // ---- settle and layout passes ----------------------------------------------

        /** Settles the chrome on {@code page}, landed on {@code landed}. */
        void settlePlaceChrome(@NonNull com.termux.app.page.PageKind page, @Nullable com.termux.app.wall.PageRef landed);

        /** The place's layout pass run now. */
        void syncPlaceLayout();

        /** A geometry pass requested in this frame. */
        void geometryRequestNow(@NonNull GeometryScheduler.Reason reason, @NonNull GeometryScheduler.ResizePolicy policy);
    }

    @NonNull private final Crossing mCrossing;
    @NonNull private final Host mHost;

    public CrossingController(@NonNull Crossing crossing, @NonNull Host host) {
        mCrossing = crossing;
        mHost = host;
    }

    // ---- The chrome travelling with the wall ------------------------------------------------

    /**
     * One frame of the chrome's travel between two places (PlaceChromeTravel). The dock rises or
     * falls and the keyboard slides in or out as a function of the wall's live offset, between the
     * state of the place being left and the place being arrived at — Home with the dock at the
     * bottom and the keyboard down, the terminal with the dock riding on its keyboard. Only
     * translationY and alpha change per frame; nothing is laid out.
     *
     * <p>What the frame needs that is not laid out yet is pre-rolled once, in the first frame
     * that asks for it: the keyboard is brought up at its full height below the screen, and the
     * content is held at the room it was committed with so it costs the terminal no resize. TermuxActivity#settlePlaceChrome makes the
     * outcome the layout, or undoes the pre-roll if the wall came back to where it started.
     */
    public void syncChromeTravel(float offsetPx) {
        Trace.beginSection("Wall.chromeTravel");
        try {
            doSyncChromeTravel(offsetPx);
        } finally {
            Trace.endSection();
        }
    }

    private void doSyncChromeTravel(float offsetPx) {
        if (mHost.paneWallController() == null) return;
        com.termux.app.wall.PaneWallLayout wall = mHost.paneWallController().wall();
        // A crossing between two Home pages is Home's pager's (syncHomePagesTravel): a wall at
        // rest writes nothing over it. A gesture that carries on past the last Home page into the
        // wall lands it here, on the page in front, before the wall's own crossing begins.
        if (homePagesCrossing()) {
            if (!wall.isMoving() && offsetPx == 0f) return;
            landHomePagesCrossing();
        }
        // A keyboard swipe drives the same travel by its finger while the wall stands still; the
        // layout passes it causes must not write the wall's resting frame over it.
        if (mHost.keyboardSwipeTravel()) return;
        // At rest there is nothing to travel: the settle that follows the last frame owns the
        // chrome, and a wall that never moved has no transforms to put back.
        if (!wall.isMoving() && offsetPx == 0f && !mHost.chromeTravelMoved()) return;
        // Reduced motion snaps the wall, so the chrome snaps with it, at settle. The app drawer
        // and the editors own the stack while they are up and move it their own way.
        if (mHost.isReducedMotionEnabled() || mHost.isAppDrawerEngaged() || mHost.surfaceEditorActive()
            || mHost.appliedContentReservationPx() < 0) return;
        // The Terminal's page is the display's place while the display window is in front of it,
        // so the chrome travels to and from the state that place rests in.
        // The cells' kinds around the current cell, so a slide between two cells of a kind's
        // pages and the one beside reads the arriving cell's dress (ADR 0016 section 3). A far
        // jump reads the page it left beside the arriving one, as its slide shows it.
        java.util.List<com.termux.app.page.PageKind> pages =
            mHost.paneWallController().slideCellKinds();
        int cellAt = mHost.paneWallController().currentCellIndex();
        // A slide toward another window of the Terminal stays on its place: the wall's offset
        // alone reads the previous window as Home, the place on the left.
        com.termux.app.place.PlaceChromeTravel.InnerPages inner =
            mHost.paneWallController()::showsInnerPage;
        // Each step of the frame is its own section (Travel.<step>), so a trace names what a slow
        // drag frame spent its time in.
        Trace.beginSection("Travel.frame");
        // The keyboard, the dock and the status bar all read the wall's own offset: they follow the
        // seam on the look's curve (PlaceChromeTravel#curve).
        com.termux.app.place.PlaceChromeTravel.Frame frame =
            com.termux.app.place.PlaceChromeTravel.at(pages, cellAt, offsetPx, wall.getWidth(),
                mHost.chromeRestStates(), inner);
        Trace.endSection();
        // Across the seam, how the stack crosses and which half's dress it wears are read before
        // the keyboard's pre-roll, so a keyboard brought up for the other half is measured in it.
        Trace.beginSection("Travel.readSeam");
        readSeamTravel(frame);
        Trace.endSection();
        // Every answer the seam has for this frame, from what the crossing read as it began, and
        // the dock's dress at the chrome's progress into the other half.
        Trace.beginSection("Travel.answers");
        com.termux.app.place.SeamCrossing.Answers seam = mCrossing.frame(frame,
            mHost.preferences() != null && mHost.chrome() != null, false, false);
        Trace.endSection();
        Trace.beginSection("Travel.blends");
        // The inks over each page's ground, and the keyboard toward a page where it is down,
        // cross with the wall.
        syncEndBlend(seam);
        // The band behind the system bar crosses with the bar's glass by the same share, written
        // by the top stack's renderer from the status travel below.
        Trace.endSection();
        // The keyboard is never pre-rolled for a crossing (ADR 0030 section 5): it stays laid out on
        // a page that has it down, and one that is not laid out shows at the landing.
        // A crossing moves no page's room: each page's room is its own rest's (PageRoom), written
        // at rest, so nothing is given back or taken, and no pane resizes while it runs.
        // Across the seam the dock's rows and the status bar are the halves' own: the stack is
        // given the other half's rows where none of them shows, and their reveal is the seam's.
        syncSeamTravel(seam);
        Trace.beginSection("Travel.stack");
        travelKeyboard(seam);
        Trace.endSection();
        // A keyboard up on both places crosses from one material to the other with the wall.
        Trace.beginSection("Travel.material");
        mHost.syncKeyboardMaterialTravel(frame);
        Trace.endSection();
    }

    // ---- The chrome between two Home pages (#173 slice E) -------------------------------------

    /**
     * The two Home pages a crossing on Home's own pager runs between, by id: the one in front as
     * it began (its committed end) and the neighbour the shift opened; -1 while none runs.
     */
    private int mHomeCrossHereId = -1;
    private int mHomeCrossThereId = -1;
    /** Home's rest as that crossing began, which both of its ends stand in; null while none runs. */
    @Nullable private com.termux.app.place.PlaceChromeTravel.Rest mHomeCrossRest;
    /** The crossing's landing waits on Home's page settle (runWhenHomePageSettles), once. */
    private boolean mHomeCrossLandingQueued;
    private final Runnable mLandHomePagesCrossingAfterSettle = () -> {
        mHomeCrossLandingQueued = false;
        landHomePagesCrossing();
    };
    /**
     * The pager's step as last read: the index of the Home page in front, the side its shift
     * opens (-1 left, 1 right, 0 at rest), and the pages and store revision it was read against.
     * A frame of the same step reads none of it again, so a slide between two Home pages that
     * dress alike builds nothing per frame.
     */
    private int mHomeStepIndex = -1;
    private int mHomeStepSide;
    private int mHomeStepRevision;
    @Nullable private com.termux.app.wall.WallPages mHomeStepPages;
    /** That step's pages by id: the one in front and its neighbour on the side; -1 for none. */
    private int mHomeStepFrontId = -1;
    private int mHomeStepTowardId = -1;
    /** Whether that step was already asked to begin a crossing, which it did or not, once. */
    private boolean mHomeStepTried;

    /** Whether the crossing that runs is one between two Home pages, on Home's own pager. */
    private boolean homePagesCrossing() {
        return mCrossing.crossing() && mCrossing.seam().oneKind();
    }

    /**
     * One frame of Home's own pager (onHomePageShifted): where it slides between two Home pages
     * whose chrome differs in the dock's rows or in a status bar only one of them wears, the
     * chrome morphs with the slide, through the same crossing the wall's travel runs
     * (doSyncChromeTravel) on a frame of the pager (PlaceChromeTravel#homePages). Begun on the
     * finger's first frame toward a neighbour that crosses, begun again when the shift opens the
     * other neighbour, landed where the pager's settle lands. Two Home pages that dress alike,
     * reduced motion and Animation speed Off begin nothing: the layout switches at the settle, as
     * before.
     */
    public void syncHomePagesTravel() {
        if (!mHost.hasWidgetPaneController() || mHost.paneWallController() == null) return;
        boolean running = homePagesCrossing();
        float fraction = mHost.homePageShiftFraction();
        // At rest with nothing running, or while the wall's own crossing owns the chrome, there is
        // nothing to read. At rest the next gesture may ask to begin again, whatever refused the
        // last one (the drawer, a keyboard swipe, reduced motion) having maybe let go.
        if (!running && fraction == 0f) {
            mHomeStepTried = false;
            if (mHomePagerMoved && !mHost.isHomePageSettling()) homePageAtRest();
            return;
        }
        mHomePagerMoved = true;
        if (!running && mCrossing.crossing()) return;
        boolean settling = mHost.isHomePageSettling();
        // The shift came back to rest with no settle to wait for: the crossing lands here.
        if (running && fraction == 0f && !settling) {
            landHomePagesCrossing();
            return;
        }
        int side = fraction == 0f ? 0 : fraction > 0f ? -1 : 1;
        int index = mHost.homePageIndex();
        com.termux.app.wall.WallPages pages = mHost.wallPages();
        int revision = mHost.arrangementRevision();
        if (index != mHomeStepIndex || side != mHomeStepSide || pages != mHomeStepPages
            || revision != mHomeStepRevision) {
            readHomeStep(pages, index, side, revision);
        }
        int front = mHomeStepFrontId;
        int toward = mHomeStepTowardId;
        // Two Home pages that differ in their keyboard alone pair no crossing: the scene reads the
        // pager's travel for them (a running crossing hands the scene its own).
        if (!running) rideHomePagesKeyboard(side, Math.abs(fraction));
        if (running) {
            // At rest mid-settle the page in front's partner is the crossing's other end.
            if (side == 0) toward = front == mHomeCrossHereId ? mHomeCrossThereId
                : front == mHomeCrossThereId ? mHomeCrossHereId : -1;
            // Either way round: after the pager's commit the arriving page is in front and the
            // committed one is its neighbour.
            boolean samePair = front >= 0 && toward >= 0
                && ((front == mHomeCrossHereId && toward == mHomeCrossThereId)
                    || (front == mHomeCrossThereId && toward == mHomeCrossHereId));
            if (!samePair) {
                // The shift opened another neighbour: this crossing lands on the page in front
                // and a crossing toward the new one may begin below.
                landHomePagesCrossing();
                running = false;
            }
        }
        if (!running) {
            // Begun only under the finger: a page change from elsewhere switches at its settle.
            if (side == 0 || front < 0 || toward < 0 || settling || mHomeStepTried) return;
            mHomeStepTried = true;
            if (!beginHomePagesCrossing(front, toward)) return;
        }
        com.termux.app.place.PlaceChromeTravel.Rest rest = mHomeCrossRest;
        if (rest == null) return;
        int widthPx = mHost.paneWallController().wall().getWidth();
        com.termux.app.place.PlaceChromeTravel.Frame frame =
            com.termux.app.place.PlaceChromeTravel.homePages(rest, front, toward,
                fraction * widthPx, widthPx);
        syncHomePagesFrame(frame);
        // The landing waits for the settle under way, the page that comes in or the one coming back.
        if (settling && !mHomeCrossLandingQueued) {
            mHomeCrossLandingQueued = true;
            mHost.runWhenHomePageSettles(mLandHomePagesCrossingAfterSettle);
        }
    }

    /** Whether Home's pager moved since it last came to rest: a rest after it is a landing. */
    private boolean mHomePagerMoved;
    /** Whether the pager's travel drives the stack's two Home ends for the keyboard alone. */
    private boolean mHomeKeyboardRides;
    /** The step's pages' own keyboards ({@link Host#homePageKeyboard}); REST for none. */
    private int mHomeStepFrontKeyboard = PlaceKeyboard.PAGE_REST;
    private int mHomeStepTowardKeyboard = PlaceKeyboard.PAGE_REST;

    /**
     * The keyboard rides with its Home page on a pager step no crossing pairs: where the page in
     * front and its neighbour differ in their own keyboard, the stack's two Home ends carry them
     * and the pager's progress is the scene's p. Elsewhere a pairing left from an earlier frame
     * lets go.
     */
    private void rideHomePagesKeyboard(int side, float progress) {
        int a = mHomeStepFrontKeyboard;
        int b = mHomeStepTowardKeyboard;
        boolean rides = side != 0 && mHomeStepTowardId >= 0 && a != PlaceKeyboard.PAGE_REST
            && b != PlaceKeyboard.PAGE_REST && a != b;
        if (!rides) {
            if (mHomeKeyboardRides) {
                mHomeKeyboardRides = false;
                mHost.setHomePagesKeyboards(PlaceKeyboard.PAGE_REST,
                    PlaceKeyboard.PAGE_REST);
                mHost.rideHomePagesKeyboard(PlaceKeyboard.PAGE_REST,
                    PlaceKeyboard.PAGE_REST, 0f, KeyboardRide.LEAVES_UNKNOWN);
            }
            return;
        }
        mHomeKeyboardRides = true;
        mHost.rideHomePagesKeyboard(a, b, progress > 1f ? 1f : progress,
            KeyboardRide.leavesDirectionOf(side));
    }

    /** Home's pager at rest: a keyboard pairing lets go and the page in front takes its keyboard. */
    private void homePageAtRest() {
        mHomePagerMoved = false;
        if (mHomeKeyboardRides) {
            mHomeKeyboardRides = false;
            mHost.rideHomePagesKeyboard(PlaceKeyboard.PAGE_REST, PlaceKeyboard.PAGE_REST,
                0f, KeyboardRide.LEAVES_UNKNOWN);
        }
        mHost.onHomePageAtRest();
    }

    /** The pager's step read once (mHomeStep*): which Home pages its frames name. */
    private void readHomeStep(@NonNull com.termux.app.wall.WallPages pages, int index, int side,
                              int revision) {
        mHomeStepIndex = index;
        mHomeStepSide = side;
        mHomeStepPages = pages;
        mHomeStepRevision = revision;
        mHomeStepTried = false;
        java.util.List<Integer> ids = pages.homePageIdsForRepository();
        mHomeStepFrontId = index >= 0 && index < ids.size() ? ids.get(index) : -1;
        int neighbour = index + side;
        // A neighbour past the run Home's frame pages inside is never turned to (ADR 0015, A2a).
        boolean inRun = mHost.homeRunLast() < 0
            || (neighbour >= mHost.homeRunFirst() && neighbour <= mHost.homeRunLast());
        mHomeStepTowardId = side != 0 && inRun && neighbour >= 0 && neighbour < ids.size()
            ? ids.get(neighbour) : -1;
        mHomeStepFrontKeyboard = mHomeStepFrontId >= 0 ? mHost.homePageKeyboard(mHomeStepFrontId)
            : PlaceKeyboard.PAGE_REST;
        mHomeStepTowardKeyboard = mHomeStepTowardId >= 0
            ? mHost.homePageKeyboard(mHomeStepTowardId) : PlaceKeyboard.PAGE_REST;
    }

    /**
     * A crossing between Home pages {@code hereId}, in front, and {@code thereId}, its neighbour,
     * modelled on the wall's (readSeamTravel): both ends with their dresses, arrangements resolved
     * for their own ids, and rests. Begun only where the two cross (SeamCrossing#crosses).
     * Whether it began.
     */
    private boolean beginHomePagesCrossing(int hereId, int thereId) {
        if (mHost.preferences() == null || mHost.chrome() == null || mHost.paneWallController() == null) return false;
        // Reduced motion and Animation speed Off land the page at once: the layout switches with it.
        if (mHost.isReducedMotionEnabled() || com.termux.app.AnimationSpeed.multiplier(mHost.context()) <= 0f)
            return false;
        com.termux.app.wall.PaneWallLayout wall = mHost.paneWallController().wall();
        if (mHost.lastWallPage() != com.termux.app.page.PageKind.HOME || wall.isMoving()
            || mHost.keyboardSwipeTravel() || mHost.isAppDrawerEngaged() || mHost.surfaceEditorActive()
            || mHost.appliedContentReservationPx() < 0 || mCrossing.crossing()) return false;
        PlaceLayoutStore store = mHost.placeLayoutStore();
        if (store == null) return false;
        PlaceOrientation orientation = mHost.currentPlaceOrientation();
        com.termux.app.wall.PageRef herePage =
            com.termux.app.wall.PageRef.of(com.termux.app.page.PageKind.HOME, hereId);
        com.termux.app.wall.PageRef therePage =
            com.termux.app.wall.PageRef.of(com.termux.app.page.PageKind.HOME, thereId);
        // The cheap refusals first (SeamCrossing#crosses): two Home pages on one layout arrange
        // alike, and two that dress the dock or the search field apart flip; neither crosses.
        if (mHost.dressLayoutOf(herePage) == mHost.dressLayoutOf(therePage)) return false;
        com.termux.app.chrome.Dress hereDress = mHost.dressOf(herePage);
        com.termux.app.chrome.Dress thereDress = mHost.dressOf(therePage);
        if (hereDress.dockDesign() != thereDress.dockDesign()
            || hereDress.searchField() != thereDress.searchField()) return false;
        ResolvedArrangement hereArrangement = mHost.arrangementOf(herePage);
        ResolvedArrangement thereArrangement = mHost.arrangementOf(therePage);
        PlaceLayout hereLayout = hereArrangement.layout();
        PlaceLayout thereLayout = thereArrangement.layout();
        // One keyboard across Home's pages: up on both or on neither, as it is now.
        boolean keyboardUp = mHost.committedKeyboardVisible() && !mHost.isKeyboardFloating();
        com.termux.app.place.SeamCrossing.Endpoint here =
            com.termux.app.place.SeamCrossing.Endpoint.of(herePage, hereDress,
                mHost.pageLookOf(herePage), hereArrangement, hereLayout,
                stackDressOf(hereDress, herePage, orientation),
                keyboardUp);
        com.termux.app.place.SeamCrossing.Endpoint there =
            com.termux.app.place.SeamCrossing.Endpoint.of(therePage, thereDress,
                mHost.pageLookOf(therePage), thereArrangement, thereLayout,
                stackDressOf(thereDress, therePage, orientation),
                keyboardUp);
        // Two Home pages that dress alike are a plain flip.
        if (!com.termux.app.place.SeamCrossing.crosses(here, there)) return false;
        mHomeCrossRest = mHost.chromeRestOf(com.termux.app.page.PageKind.HOME);
        // The crossing hands the scene its ends; each Home end carries its own page's keyboard.
        mHomeKeyboardRides = false;
        mHost.setHomePagesKeyboards(mHost.homePageKeyboard(hereId),
            mHost.homePageKeyboard(thereId));
        mHomeCrossHereId = hereId;
        mHomeCrossThereId = thereId;
        // A bar only one of them wears rides with its page while Home's pages slide flat, and
        // fades in place under a transition that turns them.
        boolean pagesSlide = wall.pageTransition()
            == com.termux.app.launcher.home.HomePageTransition.SLIDE;
        mCrossing.begin(here, there,
            com.termux.app.place.SeamCrossing.Stage.of(mHost.isSplitPanesEnabled(), pagesSlide),
            mHost.arrangementRevision());
        return true;
    }

    /**
     * One frame of a crossing between two Home pages, the wall's travel pass (doSyncChromeTravel)
     * without what only the wall's slide has: no keyboard or content pre-roll, no terminal
     * displacement, no material blend, no band ease (both ends dress the dock alike).
     * The dock's rows morph and rise or sink by the crossing's answers.
     */
    private void syncHomePagesFrame(@NonNull com.termux.app.place.PlaceChromeTravel.Frame frame) {
        Trace.beginSection("Home.pagesTravel");
        try {
            com.termux.app.place.SeamCrossing.Answers seam = mCrossing.frame(frame,
                mHost.preferences() != null && mHost.chrome() != null, false, false);
            syncSeamTravel(seam);
            float translation = travelKeyboard(seam);
            if (mCrossing.holdsContent()) mCrossing.coverAt(translation);
        } finally {
            Trace.endSection();
        }
    }

    /**
     * The crossing between two Home pages lands on the Home page in front (the one the pager
     * settled on, or the committed one after a settle back) through the wall's own settle, the
     * wall resting on Home: transforms put back, the hold let go, the landed page's layout
     * applied. Nothing while none runs.
     */
    public void landHomePagesCrossing() {
        mHomeCrossLandingQueued = false;
        if (!homePagesCrossing()) return;
        int committedId = mHomeCrossHereId;
        int landedId = mHost.homePageInFront();
        mHomeCrossHereId = -1;
        mHomeCrossThereId = -1;
        mHomeCrossRest = null;
        mHost.settlePlaceChrome(com.termux.app.page.PageKind.HOME,
            com.termux.app.wall.PageRef.of(com.termux.app.page.PageKind.HOME, landedId));
        // Landed on the other page: its layout is applied now, even where a re-arrangement that
        // waited for the settle (onWidgetPageRendered) already ran under the crossing's hold and
        // noted the variant applied.
        if (landedId != committedId) {
            mHost.setAppliedChromeVariant(null);
            mHost.syncChromeArrangement();
        }        // The landed page takes its own keyboard on the landing's frame.
        homePageAtRest();
    }

    /**
     * The seam as this frame reaches it. Once per gesture, on the first frame that reaches the
     * other half, the crossing begins (SeamCrossing.begin): it is handed both halves' dresses, their
     * layouts and which of them keeps a keyboard in the stack, and reads from them how the dock's
     * rows cross, whether the halves dress the stack differently and how the bar crosses. The
     * status bar wears the Terminal's dress from then on (SeamDress), so a bar about to be laid
     * out over Home is dressed for it now. Every frame after is the crossing's to answer.
     */
    private void readSeamTravel(@NonNull com.termux.app.place.PlaceChromeTravel.Frame frame) {
        com.termux.app.page.PageKind other =
            com.termux.app.place.SeamTravel.otherHalfPage(frame, mHost.lastWallPage());
        PlaceLayoutStore store = mHost.placeLayoutStore();
        if (store == null) return;
        if (other == null || other == mCrossing.seam().other()) return;
        // A landing's re-dress still waiting for its post is had before a new crossing reads
        // the halves' dresses.
        if (!mCrossing.crossing()) {
            Trace.beginSection("Seam.flushLanding");
            mHost.flushLandingRestyle();
            Trace.endSection();
        }
        // Each step of a crossing's first frame is its own section (Seam.<step>), so a trace
        // names what a slow swipe start spent its time in.
        Trace.beginSection("Seam.ends");
        PlaceOrientation orientation = mHost.currentPlaceOrientation();
        PlaceLayout committed = mHost.committedArrangement().layout();
        ResolvedArrangement otherArrangement = mHost.arrangementOf(other);
        PlaceLayout otherLayout = otherArrangement.layout();
        com.termux.app.chrome.Dress committedDress = mHost.dressOf(mHost.lastWallPage());
        com.termux.app.chrome.Dress otherDress = mHost.dressOf(other);
        boolean begins = !mCrossing.crossing();
        // The crossing's two ends: the committed page and the one this frame reaches.
        com.termux.app.wall.PageRef herePage = mHost.endpointPageOf(mHost.lastWallPage());
        com.termux.app.wall.PageRef therePage = mHost.endpointPageOf(other);
        Trace.endSection();
        Trace.beginSection("Seam.endpoints");
        boolean otherHome = therePage.isHome();
        // A keyboard in the stack, not one floating in a frame of its own: the committed half's
        // as it is up now, the other's as it wants one on arrival.
        // Each end carries its page's arrangement, held for the crossing's life with the revision
        // it was resolved at: from here every chrome reader reads them (arrangementOf).
        com.termux.app.place.SeamCrossing.Endpoint here =
            com.termux.app.place.SeamCrossing.Endpoint.of(herePage, committedDress,
                mHost.pageLookOf(herePage), mHost.committedArrangement(), committed,
                stackDressOf(committedDress, herePage, orientation),
                mHost.committedKeyboardVisible() && !mHost.isKeyboardFloating());
        com.termux.app.place.SeamCrossing.Endpoint there =
            com.termux.app.place.SeamCrossing.Endpoint.of(therePage, otherDress,
                mHost.pageLookOf(therePage), otherArrangement, otherLayout,
                stackDressOf(otherDress, therePage, orientation),
                mHost.inAppKeyboard() != null && mHost.inAppKeyboard().isEnabled() && mHost.wantsKeyboardOnEnter(other));
        // The stack's window end is the Terminal's rest: toward another window page it carries
        // that page's own keyboard, the one the travel ends on and the landing applies.
        mHost.setWindowEndKeyboard(herePage.isHome(), otherHome, restKeyboardShown(other));
        // The pages turn across the seam by the page transition; a bar that cannot stand still
        // then fades in place rather than riding a turned page (SeamCrossing.Stage#pagesSlide).
        boolean pagesSlide = mHost.paneWallController() == null
            || mHost.paneWallController().wall().pageTransition()
                == com.termux.app.launcher.home.HomePageTransition.SLIDE;
        Trace.endSection();
        Trace.beginSection("Seam.begin");
        mCrossing.begin(here, there,
            com.termux.app.place.SeamCrossing.Stage.of(mHost.isSplitPanesEnabled(), pagesSlide),
            mHost.arrangementRevision());
        Trace.endSection();
        if (!begins) return;
        Trace.beginSection("Seam.blends");
        // What differs by page and not by look crosses with the wall (syncEndBlend).
        mEndBlendShare = Float.NaN;
        mHost.endLegendBlend();
        mHost.legibilityCrossingBegan();
        if (mCrossing.seam().endsBlend()) mHost.beginLegendBlend(herePage, therePage);
        Trace.endSection();
        // From here to the landing the chrome travels over the wallpaper: its bands keep the
        // even-out they stand on, so the ground moving under them asks for no whole apply each
        // frame. The landing lets it go after its own frame (runLandingSettle).
        if (mHost.chrome() != null) mHost.chrome().holdEvenOut();
    }

    /**
     * What the stack wears in {@code dress} on {@code page}: its Style, Corners, Margin, its
     * layout's sizes and the dock's and keyboard's look on the page's half.
     */
    @NonNull
    private com.termux.app.place.SeamDress.StackDress stackDressOf(
            @NonNull com.termux.app.chrome.Dress dress,
            @NonNull com.termux.app.wall.PageRef page, @NonNull PlaceOrientation orientation) {
        PlaceLayoutStore store = mHost.placeLayoutStore();
        com.termux.app.place.WallShape shape = dress.shape();
        if (store == null)
            return com.termux.app.place.SeamDress.StackDress.of(shape, Float.NaN, Float.NaN, -1);
        PlaceLayoutStore sizes = store.forVariant(dress.layout());
        return com.termux.app.place.SeamDress.StackDress.of(shape,
            sizes.dockHeightScale(orientation), sizes.keyboardHeightScale(orientation),
            sizes.keyboardChinDp(orientation), com.termux.app.place.HalfLook.read(mHost.preferences(),
                mHost.lookIdOf(page)));
    }

    /**
     * One frame of the dock's rows across the seam between Home and the Terminal, as the crossing
     * answers it: the stack stands the other half's rows, dressed for that half, from the frame
     * the plan says — laid out there once, while none of them shows, under the content's hold —
     * and from Home the Terminal's status bar is laid out as the slide starts, off screen with
     * its page. Returns the dock's reveal for this frame.
     */
    private void syncSeamTravel(@NonNull com.termux.app.place.SeamCrossing.Answers seam) {
        if (seam.relayout()) {
            Trace.beginSection("Wall.seamLayout");
            try {
                // The content keeps the room it was committed with: a stack that grows or shrinks
                // here, or a bar that comes, moves nothing it holds.
                mHost.beginTravelHold();
                mCrossing.seam().standLayout();
                mHost.setChromeTravelMoved(true);
                // The stack changes halves with its rows, so it is dressed for the half it now
                // stands in this same pass, while none of it shows (SeamDress). The sizes follow
                // through the pass below (applyPlaceSizes).
                if (seam.restyle()) mHost.restyleStackForDress(seam.restyleShape());
                mHost.syncPlaceLayout();
                // In this frame, so the stack's height the translation below reads is the new one.
                mHost.geometryRequestNow(GeometryScheduler.Reason.PLACE_TRAVEL,
                    GeometryScheduler.ResizePolicy.AT_SETTLE);
            } finally {
                Trace.endSection();
            }
        }
        if (seam.moved()) mHost.setChromeTravelMoved(true);
    }

    /** The keyboard drawn where this frame of the crossing has it; answers how far below its layout. */
    private float travelKeyboard(@NonNull com.termux.app.place.SeamCrossing.Answers seam) {
        boolean wasMoved = mHost.keyboardTravelPx() != 0f;
        float translation = mCrossing.keyboard(seam, mHost.travelKeyboardLaidOutPx());
        if (translation != 0f || wasMoved) mHost.setChromeTravelMoved(true);
        return translation;
    }

    /** The end share last applied; NaN while none has been. */
    private float mEndBlendShare = Float.NaN;

    /**
     * One frame of a crossing between two kinds of page (SeamCrossing.Answers#endShare): what
     * differs by page and not by look (the inks over each page's ground, the keyboard toward a
     * page where it is down) is set at the share's step, only when the step changes (at most
     * SeamCrossing.END_STEPS times a crossing), never at rest; nothing is built or laid out.
     */
    private void syncEndBlend(@NonNull com.termux.app.place.SeamCrossing.Answers seam) {
        float share = seam.endShare();
        if (Float.isNaN(share) || share == mEndBlendShare) return;
        mEndBlendShare = share;
        mHost.legendBlend(share);
    }

    /** The crossing is over: what crossed with it keeps the end it reached. */
    public void endEndBlend() {
        mHost.endLegendBlend();
    }

    /**
     * How much more room the content has at {@code arriving} than at the place the chrome is
     * committed to: positive is room given back on the way there, negative is room the arriving
     * place's chrome takes. Both places are read off one model of a stack at rest
     * ({@link KeyboardOverlayPolicy#restReservationPx}), so the difference is exact where the
     * model is — the keyboard's room, the margin under the stack — and the settle's own pass finds
     * nothing left to move. The terminal's dock padding is known only for the place on screen and
     * is a fraction of a row; arriving on the terminal, the settle takes it as it always has.
     */
    public int travelRoomChangePx(@NonNull com.termux.app.page.PageKind arriving) {
        if (mCrossing.knowsRoomToward(arriving)) return mCrossing.roomChangePx();
        mCrossing.roomChange(arriving, travelRestReservationPx(mHost.lastWallPage())
            - travelRestReservationPx(arriving));
        return mCrossing.roomChangePx();
    }

    /** The room a place's chrome leaves the content at rest, from the stack as it stands. */
    public int travelRestReservationPx(@NonNull com.termux.app.page.PageKind place) {
        return travelRestReservationPx(place, restKeyboardShown(place));
    }

    /**
     * Whether a place's rest has the keyboard up, as its room ({@link #travelRestReservationPx})
     * reads it: what stands on that rest (the control bar's form) is read for the same keyboard.
     */
    public boolean restKeyboardShown(@NonNull com.termux.app.page.PageKind place) {
        return mHost.chromeRestOf(place).keyboardReveal() > 0f;
    }

    /**
     * The same, for the place with its keyboard up or down as {@code keyboardShown} says. Stack
     * layout answers it from the place's own rest: its own rows and Search field, whichever half
     * is committed. Read off the half on screen, the Terminal's rest from Home came out a row
     * short, and its landing resized the grid a second time.
     */
    public int travelRestReservationPx(@NonNull com.termux.app.page.PageKind place,
                                        boolean keyboardShown) {
        com.termux.app.wall.PageRef side = mHost.arrangedPageOf(place);
        ResolvedArrangement own = mHost.arrangementOf(side);
        com.termux.app.place.KeyboardRoom.RestInput in =
            new com.termux.app.place.KeyboardRoom.RestInput(mHost.keyboardEdgeGapPx(own.floating()), side.kind);
        in.imeLiftPx = mHost.imeLiftPx();
        in.homeKeyboardAlwaysOn = mHost.homeKeyboardAlwaysOn();
        in.keyboardShown = keyboardShown;
        // The keyboard's height as the pass measures it while one shows (ChromeSpec), else the
        // last one measured.
        in.keyboardHeightPx = Math.max(0, mHost.isInAppKeyboardShown()
            ? mHost.keyboardMeasureHeightPx() : mHost.keyboardDesiredHeightPx());
        // The place's own arrangement decides it, like its Style: the one on screen when it is the
        // committed place, else its half's stored layout.
        PlaceLayout placeLayout = place == mHost.lastWallPage()
            ? mHost.arrangement().layout() : own.layout();
        in.keyboardOverlays = KeyboardOverlayPolicy.overlays(place == mHost.lastWallPage()
            ? KeyboardOverlayPolicy.keyboardPlace(place, mHost.displayWindowInFront()) : place,
            placeLayout);
        return PageRoom.bottomInsetPx(in);
    }
}
