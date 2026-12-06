package com.termux.app.place;

import android.graphics.drawable.Drawable;
import android.os.Trace;
import android.view.View;
import android.view.ViewGroup;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.termux.R;
import com.termux.app.chrome.ChromeRenderer;
import com.termux.app.chrome.MotionLog;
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

        /** The window's view of {@code id}, looked up afresh; null while it has none. */
        @Nullable <T extends View> T findViewById(int id);

        /** The window's view of {@code id}, found once per tree; null while it has none. */
        @Nullable @SuppressWarnings("unchecked") <T extends View> T hotView(int id);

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

        /** The terminal window bar, dressed and laid again. */
        void refreshTerminalWindowBar();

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
        default int homePageKeyboard(int pageId) { return StackEnd.PAGE_KEYBOARD_REST; }

        /**
         * The two Home ends of a crossing between Home pages carry {@code leaving}'s and
         * {@code arriving}'s keyboards ({@code StackRenderer#setHomePageKeyboards}).
         */
        default void setHomePagesKeyboards(int leaving, int arriving) {}

        /**
         * The window end of a crossing from Home carries the arriving page's own keyboard where it
         * differs from the Terminal's rest ({@code StackRenderer#setWindowEndKeyboard}).
         */
        default void setWindowEndKeyboard(boolean fromHome, boolean toHome,
                                          boolean arrivingRestKeyboardUp) {}

        /**
         * Two Home pages that differ only in their keyboard, which no crossing pairs: the stack's
         * scene reads the pager's travel for them, so the keyboard rides with its page and
         * everything else stays ({@code StackRenderer#setEnds}). {@code progress} 0 is the page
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

        /**
         * The layout {@code side}'s rest with its keyboard {@code keyboardShown} reads its dock
         * rows from: {@code halfLayout} (the half's layout now), unless that rest stands it
         * otherwise (a maximised window keeps its extra keys only while the keyboard is up).
         */
        @NonNull
        default PlaceLayout restRowsLayout(@NonNull com.termux.app.wall.PageRef side,
                                           boolean keyboardShown, @NonNull PlaceLayout halfLayout) {
            return halfLayout;
        }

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

        /** The page the stack's rows stand for. */
        com.termux.app.page.PageKind stackDressPage();

        /** The stack as the geometry pass last applied it; null before one. */
        @Nullable com.termux.app.place.StackLayout.Result appliedStack();

        /** The stack dressed again for the half it now stands in. */
        void restyleStackForDress(boolean shapeDiffers);

        /** The extra keys row restated for the place on screen, where it changed. */
        void applyExtraKeysPlaceEligibility();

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

        /**
         * The keyboard's height the stack's container is laid out taller by while the keyboard is
         * down; 0 otherwise. The dock's rows are the container less this.
         */
        default int keyboardDownLaidOutPx() {
            return 0;
        }

        /** The IME's lift, px. */
        int imeLiftPx();

        /** Home's keyboard is always on: the cover does not apply to its rows (#309). */
        default boolean homeKeyboardAlwaysOn() {
            return false;
        }

        /** The toolbar's height as applied. */
        int appliedToolbarHeightPx();

        /** The extra keys row's height for the device's rows and scale. */
        int measuredExtraKeysRowPx();

        /** The room the content is reserved as applied. */
        int appliedContentReservationPx();

        /** The terminal's flush padding it last rested with. */
        int terminalRestFlushPaddingPx();

        /** The content held at the room it was committed with. */
        void beginTravelHold();

        /** Whether a keyboard swipe drives the travel. */
        boolean keyboardSwipeTravel();

        /** A keyboard up on both places crosses from one material to the other. */
        void syncKeyboardMaterialTravel(@NonNull com.termux.app.place.PlaceChromeTravel.Frame frame);

        // ---- dock ------------------------------------------------------------------

        /** One snapshot of both halves for the dock's geometry, rows standing for {@code rowsPage}. */
        @NonNull com.termux.app.dock.DockGeometry.Snapshot dockSnapshot(@NonNull PlaceLayout arrangement, @NonNull com.termux.app.page.PageKind rowsPage);

        /** {@code page}'s half of the dock's geometry. */
        @NonNull com.termux.app.dock.DockGeometry.Half dockHalf(@NonNull com.termux.app.wall.PageRef page, @NonNull PlaceOrientation orientation, @NonNull PlaceLayout fallbackLayout);

        /** The beads as last drawn; null while the dock is a slab. */
        @Nullable com.termux.app.dock.LensBeadGeometry.Beads dockBeads();

        /** Whether the dock's band ease runs. */
        boolean dockBandEaseRunning();

        /** The beads' melt drawn at the crossing's share. */
        void applyDockBeadMelt(boolean settled);

        /** The dock's slab dressed for the half it stands in. */
        void restyleDockSurface();

        /** The Drawer tile laid in the dock's rows. */
        void syncDrawerTile();

        /** The dock's translation the wall's travel owns, px. */
        float dockTravelTranslationPx();

        /** The place the slab's Dock design last travelled to; null for none. */
        @Nullable com.termux.app.page.PageKind dockDesignTravelledTo();

        /** The place the slab's Dock design travelled to. */
        void setDockDesignTravelledTo(@Nullable com.termux.app.page.PageKind place);

        /** The Peek card's listeners set on the rows laid out. */
        void syncPeekListeners();

        /** Whether a Peek host is watched. */
        boolean hasPeekWatchedHost();

        /** The Peek card refreshed. */
        void schedulePeekRefresh();

        // ---- status bar ------------------------------------------------------------

        /** What the bottom status band takes of the stack at rest, px. */
        int bottomStatusBandAtRestPx(boolean floating);

        /** What the bottom status band takes of the stack now, px. */
        int bottomStatusBandPx();

        /** The status bar's travel for this frame; whether it rides. */
        boolean syncStatusTravel(@NonNull com.termux.app.place.PlaceChromeTravel.Frame frame, @NonNull com.termux.app.place.SeamCrossing.Answers seam);

        /** The status bar's Margin ease for this frame. */
        void syncStatusMarginEase(@NonNull com.termux.app.place.SeamCrossing.Answers seam);

        /** The top band begun fading between the ends. */
        void beginTopBandFade(@NonNull com.termux.app.wall.PageRef here, @NonNull com.termux.app.wall.PageRef there);

        /**
         * The top stack's crossing begins between the two ends, or reads its ends again for a
         * frame that reaches another page of the other half; each with the layout it arranges.
         */
        void beginTopStack(@NonNull com.termux.app.wall.PageRef here, @NonNull com.termux.app.wall.PageRef there,
                           @NonNull PlaceLayout hereLayout, @NonNull PlaceLayout thereLayout);

        /** A band only one half's dock carries following its page across the seam. */
        void syncSeamBandShare(@NonNull com.termux.app.place.SeamCrossing.Answers seam);

        // ---- chrome travel state ---------------------------------------------------

        /** The rest {@code place}'s chrome leaves. */
        com.termux.app.place.PlaceChromeTravel.Rest chromeRestOf(@NonNull com.termux.app.page.PageKind place);

        /** The rests as the travel frame asks for them, bound once. */
        com.termux.app.place.PlaceChromeTravel.States chromeRestStates();

        /** Whether a frame stands down on a joined Docked frame, bound once. */
        com.termux.app.place.SeamCrossing.FrameGlass frameStandsDown();

        /** Whether something was moved or faded during this slide. */
        boolean chromeTravelMoved();

        /** Records that something was moved or faded during this slide. */
        void setChromeTravelMoved(boolean moved);

        /** Whether the prompt field stands under the palette. */
        boolean promptFieldUnderPalette();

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
            mHost.preferences() != null && mHost.chrome() != null, mHost.dockBandEaseRunning(),
            mHost.promptFieldUnderPalette());
        Trace.endSection();
        Trace.beginSection("Travel.blends");
        // The inks over each page's ground, and the keyboard toward a page where it is down,
        // cross with the wall.
        syncEndBlend(seam);
        // The band behind the system bar crosses with the bar's glass by the same share, written
        // by the top stack's renderer from the status travel below.
        // A band only one half's dock carries follows its page across the seam.
        mHost.syncSeamBandShare(seam);
        // And Lens beads only one half draws melt into the slab, or come out of it, the same way.
        syncSeamBeadMelt(seam);
        Trace.endSection();
        // The keyboard is never pre-rolled for a crossing (ADR 0030 section 5): it stays laid out on
        // a page that has it down, and one that is not laid out shows at the landing.
        // A crossing moves no page's room: each page's room is its own rest's (PageRoom), written
        // at rest, so nothing is given back or taken, and no pane resizes while it runs.
        // Across the seam the dock's rows and the status bar are the halves' own: the stack is
        // given the other half's rows where none of them shows, and their reveal is the seam's.
        float dockReveal = syncSeamTravel(seam);
        // The key rows the stack stands are drawn for the half it wears, from the frame it stands
        // them: a toolbar brought up rises live, not dead until the settle. A comparison per frame;
        // the rows are restated only on the frame the dress changes.
        mHost.applyExtraKeysPlaceEligibility();
        Trace.beginSection("Travel.stack");
        int keyboardPx = mHost.travelKeyboardLaidOutPx();
        int dockPx = travelDockLaidOutPx(keyboardPx);
        // The stack as the crossing answers it (Crossing#stack): with a keyboard in the stack the
        // rows sink into its top edge, since the stack's own translation carries the keyboard
        // too, both moved by the translation.
        boolean wasMoved = mHost.dockTravelTranslationPx() != 0f;
        float translation = mCrossing.stack(seam, dockReveal, keyboardPx, dockPx,
            travelDockRowsPx(keyboardPx));
        if (translation != 0f || wasMoved) mHost.setChromeTravelMoved(true);
        Trace.endSection();
        // A keyboard up on both places crosses from one material to the other with the wall.
        Trace.beginSection("Travel.material");
        mHost.syncKeyboardMaterialTravel(frame);
        Trace.endSection();
        // The status bar travels with the Terminal's page wherever the frame reaches Home while
        // the pages slide; it fades in place where it cannot ride (a bar on a side or the bottom
        // edge, or pages that turn).
        Trace.beginSection("Travel.status");
        boolean barRides = mHost.syncStatusTravel(frame, seam);
        // A bar that stands still eases from one page's Margin to the other's with the wall.
        mHost.syncStatusMarginEase(seam);
        // Under a transition that turns the pages, a bar one end wears apart fades in place.
        float statusFade = seam.statusFade();
        float statusAlpha = barRides ? 1f : !Float.isNaN(statusFade) ? statusFade
            : frame.statusReveal;
        // The status strip's content fades as the places' rests say.
        if (statusAlpha != 1f) mHost.setChromeTravelMoved(true);
        mCrossing.fade(statusAlpha);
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
    private int mHomeStepFrontKeyboard = StackEnd.PAGE_KEYBOARD_REST;
    private int mHomeStepTowardKeyboard = StackEnd.PAGE_KEYBOARD_REST;

    /**
     * The keyboard rides with its Home page on a pager step no crossing pairs: where the page in
     * front and its neighbour differ in their own keyboard, the stack's two Home ends carry them
     * and the pager's progress is the scene's p. Elsewhere a pairing left from an earlier frame
     * lets go.
     */
    private void rideHomePagesKeyboard(int side, float progress) {
        int a = mHomeStepFrontKeyboard;
        int b = mHomeStepTowardKeyboard;
        boolean rides = side != 0 && mHomeStepTowardId >= 0 && a != StackEnd.PAGE_KEYBOARD_REST
            && b != StackEnd.PAGE_KEYBOARD_REST && a != b;
        if (!rides) {
            if (mHomeKeyboardRides) {
                mHomeKeyboardRides = false;
                mHost.setHomePagesKeyboards(StackEnd.PAGE_KEYBOARD_REST,
                    StackEnd.PAGE_KEYBOARD_REST);
                mHost.rideHomePagesKeyboard(StackEnd.PAGE_KEYBOARD_REST,
                    StackEnd.PAGE_KEYBOARD_REST, 0f, KeyboardColumn.LEAVES_UNKNOWN);
            }
            return;
        }
        mHomeKeyboardRides = true;
        mHost.rideHomePagesKeyboard(a, b, progress > 1f ? 1f : progress,
            KeyboardColumn.leavesDirectionOf(side));
    }

    /** Home's pager at rest: a keyboard pairing lets go and the page in front takes its keyboard. */
    private void homePageAtRest() {
        mHomePagerMoved = false;
        if (mHomeKeyboardRides) {
            mHomeKeyboardRides = false;
            mHost.rideHomePagesKeyboard(StackEnd.PAGE_KEYBOARD_REST, StackEnd.PAGE_KEYBOARD_REST,
                0f, KeyboardColumn.LEAVES_UNKNOWN);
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
            : StackEnd.PAGE_KEYBOARD_REST;
        mHomeStepTowardKeyboard = mHomeStepTowardId >= 0
            ? mHost.homePageKeyboard(mHomeStepTowardId) : StackEnd.PAGE_KEYBOARD_REST;
    }

    /**
     * A crossing between Home pages {@code hereId}, in front, and {@code thereId}, its neighbour,
     * modelled on the wall's (readSeamTravel): both ends with their dresses, arrangements resolved
     * for their own ids, and rests from one snapshot holding the second Home half
     * (DockGeometry.Snapshot#otherHome). Begun only where the two cross (SeamCrossing#crosses).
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
        // Both ends' docks at rest from one snapshot, the arriving page's as its second Home half.
        com.termux.app.dock.DockGeometry.Snapshot rests =
            mHost.dockSnapshot(hereLayout, com.termux.app.page.PageKind.HOME).toBuilder()
                .otherHome(mHost.dockHalf(therePage, orientation, thereLayout))
                .build();
        com.termux.app.dock.DockLayout hereRest =
            com.termux.app.dock.DockGeometry.compute(rests.restOf(herePage));
        com.termux.app.dock.DockLayout thereRest =
            com.termux.app.dock.DockGeometry.compute(rests.restOf(therePage));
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
            com.termux.app.place.SeamCrossing.Stage.of(mHost.dockBeads() != null, mHost.frameStandsDown(),
                mHost.isSplitPanesEnabled(), pagesSlide),
            hereRest, thereRest, mHost.arrangementRevision());
        mHost.beginTopStack(herePage, therePage, hereLayout, thereLayout);
        return true;
    }

    /**
     * One frame of a crossing between two Home pages, the wall's travel pass (doSyncChromeTravel)
     * without what only the wall's slide has: no keyboard or content pre-roll, no terminal
     * displacement, no material blend, no band ease or bead melt (both ends dress the dock alike).
     * The dock's rows morph and rise or sink by the crossing's answers, and the bar rides with the
     * page that wears it or fades by the way toward it (SeamCrossing.Answers#statusFade).
     */
    private void syncHomePagesFrame(@NonNull com.termux.app.place.PlaceChromeTravel.Frame frame) {
        Trace.beginSection("Home.pagesTravel");
        try {
            com.termux.app.place.SeamCrossing.Answers seam = mCrossing.frame(frame,
                mHost.preferences() != null && mHost.chrome() != null, mHost.dockBandEaseRunning(),
                mHost.promptFieldUnderPalette());
            float dockReveal = syncSeamTravel(seam);
            int keyboardPx = mHost.travelKeyboardLaidOutPx();
            int dockPx = travelDockLaidOutPx(keyboardPx);
            boolean wasMoved = mHost.dockTravelTranslationPx() != 0f;
            float translation = mCrossing.stack(seam, dockReveal, keyboardPx, dockPx,
                travelDockRowsPx(keyboardPx));
            if (translation != 0f || wasMoved) mHost.setChromeTravelMoved(true);
            if (mCrossing.holdsContent()) mCrossing.coverAt(translation);
            boolean barRides = mHost.syncStatusTravel(frame, seam);
            float fade = seam.statusFade();
            float statusAlpha = barRides ? 1f : !Float.isNaN(fade) ? fade : frame.statusReveal;
            if (statusAlpha != 1f) mHost.setChromeTravelMoved(true);
            mCrossing.fade(statusAlpha);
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
        // Both ends' docks at rest, worked out once as the crossing begins and held for its
        // life (ADR 0012): an end's rest is its own (Stack layout), its rows in its dress, its
        // Search field and Wall strip wholly in or out, nothing squeezed, whichever end is
        // committed, so one snapshot answers both. A frame that reaches another page of the same
        // half reads the ends' dresses again and the rests the crossing holds.
        com.termux.app.dock.DockLayout hereRest;
        com.termux.app.dock.DockLayout thereRest;
        com.termux.app.dock.DockGeometry.Snapshot rests = null;
        Trace.endSection();
        if (begins) {
            Trace.beginSection("Seam.rests");
            rests = mHost.dockSnapshot(committed, mHost.lastWallPage());
            hereRest = com.termux.app.dock.DockGeometry.compute(rests.restOf(herePage));
            thereRest = com.termux.app.dock.DockGeometry.compute(rests.restOf(therePage));
            Trace.endSection();
        } else {
            hereRest = mCrossing.heldRest(herePage);
            thereRest = mCrossing.heldRest(therePage);
            if (hereRest == null || thereRest == null) return;
        }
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
            com.termux.app.place.SeamCrossing.Stage.of(mHost.dockBeads() != null, mHost.frameStandsDown(),
                mHost.isSplitPanesEnabled(), pagesSlide),
            hereRest, thereRest, mHost.arrangementRevision());
        Trace.endSection();
        Trace.beginSection("Seam.topStack");
        mHost.beginTopStack(herePage, therePage, committed, otherLayout);
        Trace.endSection();
        if (!begins) return;
        Trace.beginSection("Seam.blends");
        // What differs by page and not by look crosses with the wall (syncEndBlend).
        mEndBlendShare = Float.NaN;
        mHost.endLegendBlend();
        mHost.legibilityCrossingBegan();
        if (mCrossing.seam().endsBlend()) mHost.beginLegendBlend(herePage, therePage);
        mHost.beginTopBandFade(herePage, therePage);
        Trace.endSection();
        // From here to the landing the chrome travels over the wallpaper: its bands keep the
        // even-out they stand on, so the ground moving under them asks for no whole apply each
        // frame. The landing lets it go after its own frame (runLandingSettle).
        if (mHost.chrome() != null) mHost.chrome().holdEvenOut();
        // Toward Home, the grid is given the room Home's dock leaves it at rest now, so it is laid
        // out at its final size for the slide rather than re-measured at the landing.
        if (otherHome && rests != null) {
            Trace.beginSection("Seam.homeGrid");
            applyArrivingHomeGridReserve(rests, therePage, thereRest, otherArrangement);
            Trace.endSection();
        }
        // From Home, the bar takes off Home's dress for the Terminal's while it is still hidden,
        // before any pass lays it out over Home.
        if (mCrossing.seam().barTakesTerminalDressFirst()) {
            Trace.beginSection("Seam.terminalBar");
            mHost.refreshTerminalWindowBar();
            mHost.chrome().requestSync(ChromeRenderer.SCOPE_TOP_PANE_FROST);
            Trace.endSection();
        }
    }

    /**
     * The widget pane given the band Home's dock takes from it at rest, as a crossing toward Home
     * begins: Home's own rows in its own dress, its status band and whether its keyboard comes up
     * (Stack layout's rest), the figure Home's settle lays out. From here to the landing no pass
     * hands it another (syncAccessoryStack).
     */
    private void applyArrivingHomeGridReserve(
            @NonNull com.termux.app.dock.DockGeometry.Snapshot rests,
            @NonNull com.termux.app.wall.PageRef homePage,
            @NonNull com.termux.app.dock.DockLayout homeRest, @NonNull ResolvedArrangement home) {
        View widgetPane = mHost.findViewById(R.id.widget_pane);
        if (!(widgetPane instanceof com.termux.app.launcher.widget.WidgetPaneView)) return;
        com.termux.app.place.StackLayout.RestInput in =
            new com.termux.app.place.StackLayout.RestInput(rests, homePage);
        in.toolbarShown = home.dockShown();
        in.extraKeysRowEnabled = home.extraKeysRowShown();
        in.toolbarHeightPx = mHost.appliedToolbarHeightPx();
        in.statusBand = mHost::bottomStatusBandAtRestPx;
        in.imeLiftPx = mHost.imeLiftPx();
        in.homeKeyboardAlwaysOn = mHost.homeKeyboardAlwaysOn();
        in.keyboardShown = mHost.inAppKeyboard() != null && mHost.inAppKeyboard().isEnabled()
            && mHost.wantsKeyboardOnEnter(com.termux.app.page.PageKind.HOME);
        ((com.termux.app.launcher.widget.WidgetPaneView) widgetPane).setDockReservePx(
            com.termux.app.place.StackLayout.restGridDockReservePx(in, homeRest),
            com.termux.app.place.StackLayout.restGridEdgeGapPx(in, homeRest));
        // The page bar's pill as Home's rest shows it, whatever keyboard the page leaving had up.
        ((com.termux.app.launcher.widget.WidgetPaneView) widgetPane).setKeyboardUp(
            com.termux.app.wall.pageswitch.PageBarBand.homeKeyboardUp(false, false,
                in.keyboardShown));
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
    private float syncSeamTravel(@NonNull com.termux.app.place.SeamCrossing.Answers seam) {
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
                // The rows it now stands carry their own half's Drawer tile, laid in while none
                // of them shows.
                mHost.syncDrawerTile();
                // The slab's Dock design goes with the stack's dress, on the frame it changes
                // halves while none of it shows — a slide in's first — so the dock rises as it
                // rests and the settle has nothing to re-dress
                // (SeamCrossing#stackDesign), whether a finger, a home press or a tap started it.
                if (seam.restyle()) {
                    com.termux.app.page.PageKind wears =
                        mCrossing.seam().stackDesignApart() ? mCrossing.seam().other() : null;
                    if (wears != mHost.dockDesignTravelledTo()) {
                        mHost.setDockDesignTravelledTo(wears);
                        mHost.restyleDockSurface();
                    }
                }
                // In this frame, so the stack's height the translation below reads is the new one.
                mHost.geometryRequestNow(GeometryScheduler.Reason.PLACE_TRAVEL,
                    GeometryScheduler.ResizePolicy.AT_SETTLE);
                // The Peek card is cut for the rows this pass stands in this frame's pre-draw,
                // after the traversal lays them out and before any of them shows. The listeners
                // are set here, once the pass above has applied the rows' design: until now only
                // the render pass's re-cut set them, and on pong the card then landed with the
                // dock already half risen.
                mHost.syncPeekListeners();
                if (mHost.hasPeekWatchedHost()) mHost.schedulePeekRefresh();
            } finally {
                Trace.endSection();
            }
        }
        if (seam.moved()) mHost.setChromeTravelMoved(true);
        return seam.dockReveal();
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
     * layout answers it from the place's own rest: its own rows (its dock and extra-keys row, at
     * the height the geometry pass gives that row), Search field and Wall strip, whichever half is
     * committed. Read off the half on screen, the Terminal's rest from Home came out an extra-keys
     * row short, and its landing resized the grid a second time.
     */
    public int travelRestReservationPx(@NonNull com.termux.app.page.PageKind place,
                                        boolean keyboardShown) {
        com.termux.app.wall.PageRef side = mHost.arrangedPageOf(place);
        com.termux.app.dock.DockGeometry.Snapshot snapshot =
            mHost.dockSnapshot(mHost.arrangement().layout(), mHost.stackDressPage());
        com.termux.app.place.StackLayout.RestInput in =
            new com.termux.app.place.StackLayout.RestInput(snapshot, side)
                .ownRows(mHost.restRowsLayout(side, keyboardShown, snapshot.half(side).layout),
                    mHost.measuredExtraKeysRowPx());
        in.statusBand = mHost::bottomStatusBandAtRestPx;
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
            ? mHost.arrangement().layout() : snapshot.half(side).layout;
        in.keyboardOverlays = KeyboardOverlayPolicy.overlays(place == mHost.lastWallPage()
            ? KeyboardOverlayPolicy.keyboardPlace(place, mHost.displayWindowInFront()) : place,
            placeLayout);
        // The Terminal's flush padding is part of its rest: the applied one while it is the place,
        // else the one it last rested with, so Home's terminal page and the slide back are laid
        // out at the height the landing settles at, not one padding taller.
        in.flushPaddingPx = place != com.termux.app.page.PageKind.TERMINAL || keyboardShown ? 0
            : place == mHost.lastWallPage()
                ? (mHost.appliedStack() != null ? mHost.appliedStack().flushPaddingPx : 0)
                : mHost.terminalRestFlushPaddingPx();
        return PageRoom.bottomInsetPx(in);
    }

    /**
     * Everything else the stack lays out above the keyboard, and the margin under it: what has to
     * slide down for the dock to leave the screen. A status bar standing along the bottom is a
     * band of the same stack but not the dock's, so it is left out; it rides along with the
     * container.
     */
    private int travelDockLaidOutPx(int keyboardPx) {
        View stack = mHost.hotView(R.id.accessory_stack_container);
        if (stack == null) return 0;
        ViewGroup.LayoutParams params = stack.getLayoutParams();
        int margin = params instanceof ViewGroup.MarginLayoutParams
            ? Math.max(0, ((ViewGroup.MarginLayoutParams) params).bottomMargin) : 0;
        return com.termux.app.place.PlaceChromeTravel.dockLaidOutPx(travelDockRowsPx(keyboardPx),
            margin);
    }

    /** The dock's rows alone as the stack lays them out above the keyboard, without the margin. */
    private int travelDockRowsPx(int keyboardPx) {
        View stack = mHost.hotView(R.id.accessory_stack_container);
        if (stack == null) return 0;
        ViewGroup.LayoutParams params = stack.getLayoutParams();
        int height = params != null && params.height > 0 ? params.height : 0;
        return com.termux.app.place.PlaceChromeTravel.dockRowsLaidOutPx(height,
            keyboardPx,
            mHost.bottomStatusBandPx());
    }

    /**
     * One frame of a slide across the seam while one half's dock draws Lens beads and the
     * other's does not (SeamCrossing.Answers#beadShare): the beads melt into the slab as the beaded
     * half slides away, swelling under their icons until, cut to the slab's outline, they are the
     * slab, and come back out of it as that half returns, as the Search field's and the Wall
     * strip's bands follow their halves' shares (TermuxActivity#syncSeamBandShare). Where the beaded
     * half's rows leave the screen on the way out they melt over the wall's first stretch, while
     * the chrome still rests (LensBeadGeometry.leavingMeltShare), so they sink as the slab rather
     * than as beads cut flat by the stack's bottom edge; their shadows and glow fade as they
     * swell. Each frame the share moves re-cuts the host's clip and rebuilds the dock's effect
     * once; nothing where both halves draw the same (one layout, one design), and nothing at rest.
     */
    private void syncSeamBeadMelt(@NonNull com.termux.app.place.SeamCrossing.Answers seam) {
        // The crossing answers the share (NaN while nothing melts); this draws it.
        float share = seam.beadShare();
        if (Float.isNaN(share) || Float.compare(share, mCrossing.beadShare()) == 0) return;
        mCrossing.beadShare(share);
        mHost.applyDockBeadMelt(false);
    }
}
