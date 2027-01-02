package com.termux.app.controlbar;

import android.animation.ValueAnimator;
import android.content.res.Configuration;
import android.graphics.Rect;
import android.view.View;
import android.view.ViewGroup;
import android.widget.RelativeLayout;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.core.graphics.Insets;
import androidx.core.view.ViewCompat;
import androidx.core.view.WindowInsetsCompat;

/**
 * Lays the control bar out in the pages host for its form (#427): a row along the bottom at its
 * rest's answer ({@link ControlBarPlacement#settledBottomPx}), or a rail down one side
 * ({@code bar.rail_side}) clear of the camera and Android's buttons on that edge; the Workspaces end
 * above the row or beside the rail. Each layout parameter is set only when it changed, never from
 * inside a layout pass. On every frame the stack is drawn, {@link #ride} moves a row by the stack's
 * own translation ({@link ControlBarPlacement#rideTyPx}), so it rides on the keyboard with nothing
 * laid out.
 */
public final class ControlBarLayout {

    /** What the layout reads from the launcher; at most a handful of methods. */
    public interface Host {
        /** The band at the screen's bottom the pages keep clear: Android's navigation, unless a keyboard covers it. */
        int keptBottomPx();

        /**
         * What Android holds of the screen's bottom: the full-screen handle and the keyboard's peek
         * card stand above its gesture, the keyboard's mark above what it draws.
         */
        @NonNull
        default KeyboardHandle.Navigation navigation() {
            return KeyboardHandle.Navigation.NONE;
        }

        /** The launcher keyboard's keys' height while it stands laid out but down, else 0. */
        int keyboardDownLaidOutPx();

        /** Whether the launcher's keyboard is up. */
        boolean launcherKeyboardShown();

        /** Whether the phone's own keyboard is up. */
        boolean phoneKeyboardShown();

        /** Whether the launcher is used as a terminal (no Home). */
        boolean terminalMode();

        @NonNull ControlBarPlacement.RailSide railSide();

        /** The camera's keep-out on an edge whose cutout reaches {@code cutoutPx} in ({@code cutout.*}). */
        int cutoutClearPx(int cutoutPx);

        /** The bar's margin in dp ({@code bar.margin}): its air on the sides and below it. */
        int marginDp();
        /**
         * Home's and the wall's pages end {@code leftPx} and {@code rightPx} in from the sides: beside a
         * rail. The Assistant's page has a Dock of its own to stand beside, so its two are its own.
         */
        void pagesBesideBar(int leftPx, int rightPx, int assistantLeftPx, int assistantRightPx);

        /** Runs {@code work} later on the main thread. */
        void post(@NonNull Runnable work);

        /** What the stack under the bar draws and who holds it ({@link Stack}); none by default. */
        @NonNull
        default Stack stack() {
            return NO_STACK;
        }

        /**
         * The bar was laid out again or took another form, or the rows it carries above itself (the
         * folded tabs, the minimised pills) came or went.
         */
        default void barMoved() {}

        /**
         * The bar's drawn top moved ({@link #drawnTopAbovePx}): by a ride, or by a layout landing
         * after the frame that read it; what stands above the bar (the command palette) follows it.
         */
        default void barRode() {}

        /**
         * The capsules' room a folded Workspace keeps changed with the bar's form
         * ({@link FoldTabRow#reserve}): the desktop ends a folded Workspace's focused pane short of it.
         */
        default void foldReserveChanged(@NonNull com.termux.app.tiling.KeyboardFold.Reserve reserve) {}
    }

    /**
     * The launcher keyboard's container, the stack the bar stands on, as the bar reads it on every
     * frame it rides: what it shows and whether another surface holds it. A part of {@link Host}.
     */
    public interface Stack {
        /**
         * Whether the Dock card's Form is Docked: the bar, the palette and the keyboard in the
         * stack are one sheet ({@link DockedSheet}).
         */
        default boolean docked() {
            return false;
        }

        /** Whether the launcher's keyboard stands in its own floating card, out of the stack. */
        default boolean keyboardFloating() {
            return false;
        }

        /**
         * How far the container's top stands above the top of what it shows
         * ({@link KeyboardDrawn#emptyTopPx}): a Floating keyboard keeps a gap over its card, and the
         * bar stands its own margin over the card, not over that gap. 0 when it shows from its top.
         */
        default int emptyTopPx() {
            return 0;
        }

        /**
         * The launcher keyboard's keys' height, up or down: what its down rest sinks the stack by;
         * negative for the host's {@link Host#keyboardDownLaidOutPx}.
         */
        default int keyboardKeysPx() {
            return -1;
        }

        /**
         * Whether the launcher's keyboard is on its way down on its own: a move closing it runs
         * and no hand holds it. It still counts as up ({@link Host#launcherKeyboardShown}) until it
         * lands. A drag on the handle is false while the finger has it, which can turn it either way;
         * let go to fall, it is on its way down too.
         */
        default boolean keyboardGoingDown() {
            return false;
        }

        /** Whether it is up for the open app drawer's search alone, over Workspaces the drawer covers. */
        default boolean drawerSearchHasKeyboard() {
            return false;
        }

        /**
         * Whether another surface holds the stack's transforms (the app drawer, an editor): its
         * writer draws nothing new until it lets go, so the bar stands at the stack's rest for the
         * keyboard now ({@link Host#keyboardDownLaidOutPx}), not on the last frame it drew (pong, 11-28:
         * the drawer scrolled the keyboard down and the bar stayed where the keyboard had been).
         */
        default boolean held() {
            return false;
        }

        /**
         * The stack's translation the bar rides on while it is held ({@link #held}), given its
         * rest's ({@code restPx}): the surface holding it may move the keyboard itself (the
         * drawer's scroll slides it away), and the bar rides on where that surface draws it.
         */
        default float heldTranslationPx(float restPx) {
            return restPx;
        }

        /**
         * The launcher keyboard's top as drawn on this frame, in the stack's own coordinates
         * (translations inside the stack counted, the stack's own left out), or -1 when it is not
         * drawn: the keyboard's peek card rides on it ({@link KeyboardHandle#peekRideTyPx}).
         */
        default int keyboardTopPx() {
            return -1;
        }

        /**
         * The launcher keyboard's bottom as drawn on this frame, in the stack's own coordinates,
         * the cut its slide down takes counted ({@link KeyboardDrawn#glassBottomPx}), or -1 when
         * not known: the keyboard then counts as drawn down to the screen's edge. The peek card's
         * foot draws only below it ({@link KeyboardHandle#peekFootDrawnPx}).
         */
        default int keyboardBottomPx() {
            return -1;
        }

        /** The gap the stack keeps between the keyboard and Android's navigation, px: it is cut there. */
        default int keyboardGapPx() {
            return 0;
        }

        /** How round the launcher keyboard's top corners are drawn, px; 0 for square or not known. */
        default float keyboardTopRadiusPx() {
            return 0f;
        }

        /** How far the keyboard's glass stands in from each side, in px: the peek card's sides. */
        default int keyboardSidePx() {
            return 0;
        }

        /**
         * Whether the launcher's keyboard in the stack wears plain glass the bar's sheet can stand
         * for ({@link DockedSheet#sheetBehindKeyboard}): docked in the stack, not frosting a display
         * behind it. False where nothing says.
         */
        default boolean keyboardOnSheet() {
            return false;
        }
    }

    /** A stack that draws from its top and is never held. */
    private static final Stack NO_STACK = new Stack() { };

    @NonNull private final ControlBar mBar;
    @NonNull private final View mHost;
    @NonNull private final View mStack;
    @Nullable private final View mWorkspaces;
    @NonNull private final Host mLauncher;
    @NonNull private final int[] mLocation = new int[2];
    @NonNull private final Runnable mSync = this::sync;
    /** Whether the launcher's keyboard was up when the form was last read. */
    private boolean mTypingSeen;
    /** {@link #keyboardGoingDown} as {@link #ride} last saw it. */
    private boolean mGoingDownSeen;
    private boolean mSyncPosted;
    private boolean mReleased;
    /** A pane is full screen (#426): the Workspaces reach over the bar's room. */
    private boolean mFullScreen;
    /** The stack's translation on the last frame it was drawn: what the bar rides on. */
    private float mStackTranslationPx;
    /** Android's keyboard on that frame, from where the host is laid out for it, and what the host is shorter by. */
    private float mImeLiftPx;
    private int mImeTakePx;
    /** The bar's last ride, px from where it is laid out. */
    private float mRideTyPx;
    /** How far edit mode lifts the bar above its strip, px; 0 at rest. */
    private int mEditLiftPx;
    /** The bar, the stack or the host moved in the layout pass under way: it rides again once it lands. */
    private boolean mRelaid;
    /** What the folded tabs' pills take above the row-form bar ({@link FoldTabRow}); the panes end above it. */
    private int mFoldRowPx;

    /**
     * @param host the pages host (a RelativeLayout) the bar, the stack and the Workspaces stand in
     * @param stack the keyboard's container the bar stands on
     * @param workspaces the tiling desktop's Workspaces, laid out against the bar
     */
    public ControlBarLayout(@NonNull ControlBar bar, @NonNull View host, @NonNull View stack,
                            @Nullable View workspaces, @NonNull Host launcher) {
        mBar = bar;
        mHost = host;
        mStack = stack;
        mWorkspaces = workspaces;
        mLauncher = launcher;
        mBar.setFoldRowListener(() -> setFoldRow(mBar.foldRowPx()));
        mBar.setEdgeListener(this::edgeMoved);
        // A minimised Float's pill came: it stands where the bar is now, and what stands clear of
        // the bar's top (Overview's sheet) clears the band too.
        mBar.setPillsListener(() -> {
            ridePills();
            mLauncher.barMoved();
        });
        // The ride is measured from where the bar, the stack and the host are laid out: a layout
        // that moves any of them (the bar laid out for a new rest, after its ride already carried
        // it there) rides again from the new place, so the stack's translation is counted once.
        // Once per pass, when the whole pass has landed: ridden from the bar's listener, the stack
        // laid out after it was still at its old place, and the bar's translation flip-flopped
        // within the pass (one owner, one write per pass).
        View.OnLayoutChangeListener relaid = (v, l, t, r, b, ol, ot, or, ob) -> {
            if (t != ot || b != ob) mRelaid = true;
        };
        com.termux.app.window.LayoutWatch.follow(bar.view(), () -> {
            if (!mRelaid) return;
            mRelaid = false;
            rideAgain();
        });
        mRelaidListener = relaid;
        bar.view().addOnLayoutChangeListener(relaid);
        stack.addOnLayoutChangeListener(relaid);
        // Home's A–Z joining the bar (or leaving it) changes its thickness: laid out again.
        bar.setAzRowListener(this::post);
        // The morph's bounds grow at its start and shrink at its end: laid out once each.
        bar.setMorphListener(this::post);
        host.addOnLayoutChangeListener(relaid);
        // Laid out again as the keyboard lands, after the ride that read its old place.
        bar.handleView().addOnLayoutChangeListener(relaid);
        // The bar shown, hidden or under the drawer's sheet decides the sheet behind the keyboard
        // before that frame draws (visibility alone lays nothing out).
        bar.setOnShownChanged(this::syncSheet);
    }

    /**
     * The bar's first layout parameters, for adding it to the host; the Workspaces are laid out
     * for the same form at once ({@link #syncWorkspaces}, as {@link #sync} does), so a start in
     * landscape has no frame of Workspaces above a rail.
     */
    @NonNull
    public RelativeLayout.LayoutParams firstParams() {
        RelativeLayout.LayoutParams params = new RelativeLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT);
        ControlBarForm first = formNow();
        mBar.setTyping(typingFor(mTypingSeen));
        mBar.setForm(first);
        mBar.setTopBarForm(mLauncher.stack().docked(), marginPx());
        apply(params, mBar.form());
        addRoomAnchor();
        syncRoomAnchor(mBar.form());
        mBar.setFlush(flushEdge(mBar.form()));
        syncSheet(mBar.form());
        syncWorkspaces(mBar.form());
        return params;
    }

    /** The bar's shape now: a rail in landscape, one row while typing or under the Terminal mode. */
    @NonNull
    ControlBarForm formNow() {
        mTypingSeen = mLauncher.launcherKeyboardShown();
        return formFor(mTypingSeen);
    }

    /**
     * Whether a keyboard is up on a rest with the launcher's keyboard up or down
     * ({@code launcherUp}): the launcher's or the phone's own. The Dock layout's rows marked
     * typing show then, those marked keyboard down otherwise.
     */
    boolean typingFor(boolean launcherUp) {
        return launcherUp || mLauncher.phoneKeyboardShown();
    }

    /** The Dock's height with the launcher's keyboard up and down, px, as the last pass read it. */
    private int mRowsUpPx;
    private int mRowsDownPx;

    /**
     * How tall the Dock stands on this frame while the launcher's keyboard moves under it over a
     * Workspace or the Assistant's page and brings or takes rows of it, px; NaN with nothing to ride. Its top goes where the panes
     * end ({@link KeyboardMove#roomLeftPx}): a row that shows with the keyboard down opens in what is left
     * between that top at its rest and the Dock's foot going on down. On a clock of its own it grew over
     * bare wallpaper the panes had left for it.
     */
    private float rowsRidePx() {
        if (mImeBringsRows) return phoneRowsPx();
        float offset = mStackTranslationPx;
        if (mRowsUpPx == mRowsDownPx || offset <= 0f || !mLauncher.launcherKeyboardShown()
            || mLauncher.phoneKeyboardShown() || mLauncher.stack().held() || mLauncher.stack().keyboardFloating()
            || mSearch != null || mBar.homeInFront() && mBar.dockKind() != com.termux.app.controlbar.dock.DockLayoutKind.ASSISTANT
            || mBar.paletteOpen() || !mBar.form().ridesKeyboard()
            || Float.isNaN(mDrawnBottomAbovePx)) return Float.NaN;
        int gap = marginPx();
        int upTop = ControlBarPlacement.settledBottomPx(floorPx(), stackDrawnPx(), 0f, gap) + mRowsUpPx;
        int downTop = downRestBottomPx(floorPx(), gap) + mRowsDownPx;
        int least = Math.min(mRowsUpPx, mRowsDownPx), most = Math.max(mRowsUpPx, mRowsDownPx);
        if (Float.isNaN(mFromRowsPx)) {
            float top = upTop - KeyboardMove.roomLeftPx(offset, upTop - downTop, heldKeysPx());
            return Math.max(least, Math.min(most, top - mDrawnBottomAbovePx));
        }
        float left = heldKeysPx() - mFromOffsetPx;
        float top = offset < mFromOffsetPx ? upTop + (mFromTopPx - upTop) * offset / mFromOffsetPx
            : left <= 0f ? downTop : mFromTopPx + (downTop - mFromTopPx) * Math.min(1f, (offset - mFromOffsetPx) / left);
        return Math.max(Math.min(least, mFromRowsPx), Math.min(Math.max(most, mFromRowsPx), top - mDrawnBottomAbovePx));
    }

    /** {@link #rowsRidePx} while Android's keyboard comes or goes: by how far that has carried the Dock up. */
    private float phoneRowsPx() {
        if (mRowsUpPx == mRowsDownPx || mLauncher.launcherKeyboardShown() || mLauncher.stack().held()
            || mSearch != null || mBar.homeInFront() && mBar.dockKind() != com.termux.app.controlbar.dock.DockLayoutKind.ASSISTANT
            || mBar.paletteOpen() || !mBar.form().ridesKeyboard()
            || Float.isNaN(mDrawnBottomAbovePx)) return Float.NaN;
        float up = (mDrawnBottomAbovePx + mImeTakePx - settledBottomPx(marginPx())) / mImeFullPx;
        return mRowsDownPx + (mRowsUpPx - mRowsDownPx) * Math.max(0f, Math.min(1f, up));
    }

    /** What Android's keyboard took of the host as it was last up, px: how far it carries the Dock. */
    private int mImeFullPx;
    /** That keyboard is on its way from or to nothing. One that only changes its height leaves the rows alone. */
    private boolean mImeBringsRows;

    /**
     * The Dock on a frame of the ride at which its rows came to stand for other heights: how tall it was drawn, where its
     * top was and how far the keyboard had gone, px; NaN on a ride with nothing new. From there it goes on evenly to its
     * end. A question opens in the Assistant's field as the keyboard goes: the Dock would be all of that taller at once.
     */
    private float mFromRowsPx = Float.NaN;
    private float mFromTopPx;
    private float mFromOffsetPx;

    /** A ride begins while the Dock still goes to another height at rest: true when it is to go on from where that got. */
    private boolean setsOutFromDrawn() {
        boolean fromUp = mStackTranslationPx < heldKeysPx() / 2f;
        float drawn = mBar.barView().outlineHeightPx();
        if (drawn <= 0f || Math.abs(drawn - (fromUp ? mRowsUpPx : mRowsDownPx)) <= 1f) return false;
        int gap = marginPx();
        mFromRowsPx = drawn;
        mFromTopPx = drawn + (fromUp ? ControlBarPlacement.settledBottomPx(floorPx(), stackDrawnPx(), 0f, gap)
            : downRestBottomPx(floorPx(), gap));
        mFromOffsetPx = fromUp ? 0f : heldKeysPx();
        return true;
    }

    /** The Dock's two heights as this pass reads them. */
    private void readRows(int upPx, int downPx) {
        if (upPx == mRowsUpPx && downPx == mRowsDownPx) return;
        float now = rowsRidePx();
        if (!Float.isNaN(now)) {
            mFromRowsPx = now;
            mFromTopPx = now + mDrawnBottomAbovePx;
            mFromOffsetPx = mStackTranslationPx;
        }
        mRowsUpPx = upPx;
        mRowsDownPx = downPx;
    }

    /** Whether the Dock shows its typing rows, {@code ridePx} tall: the taller end's while any more than the lower stands. */
    private boolean rowsTyping(float ridePx) {
        if (Float.isNaN(ridePx)) return typingFor(mTypingSeen);
        return ridePx > Math.min(mRowsUpPx, mRowsDownPx) + 0.5f == mRowsUpPx > mRowsDownPx;
    }

    /** The rows of a frame of the ride, swapped in place: its bounds hold either end's. At rest a pass swaps them. */
    private void rideRows() {
        float rows = rowsRidePx();
        if (Float.isNaN(rows)) mFromRowsPx = Float.NaN;
        else if (!mImeBringsRows && !mBar.barView().ridesRows() && setsOutFromDrawn()) rows = rowsRidePx();
        boolean typing = rowsTyping(rows);
        if (!Float.isNaN(rows)) {
            mBar.rideRows(rows, (int) Math.ceil(Math.max(rows, Math.max(mRowsUpPx, mRowsDownPx))));
            if (typing != mBar.typing()) mBar.setTyping(typing);
        } else if (typing == mBar.typing()) {
            mBar.rideRows(rows, 0);
        } else {
            post();
            return;
        }
        mRowsNowPx = Float.isNaN(rows) ? typing ? mRowsUpPx : mRowsDownPx : rows;
        rideFoldRow();
    }

    /** The rows as {@link #rideRows} last stood them, px, and the ones the folded tabs' row is laid out over. */
    private float mRowsNowPx;
    private boolean mFoldRowTyping;

    /** The folded tabs' row stands on the Dock's top as its rows come and go under it. */
    private void rideFoldRow() {
        mBar.rideFoldRow(mSearch != null ? 0f : (mFoldRowTyping ? mRowsUpPx : mRowsDownPx) - mRowsNowPx);
    }

    /**
     * The bar's shape on a rest with the launcher's keyboard up or down ({@code launcherUp}): the
     * one {@link #formNow} wears once that rest is reported, and what a page standing on that
     * rest is laid out against, so a fall's landing lays the page out once, for the form the bar
     * returns to (emulator 12-03: the form came back ~0.5 s after the keyboard had gone).
     */
    @NonNull
    ControlBarForm formFor(boolean launcherUp) {
        return formFor(launcherUp, !mBar.homeInFront());
    }

    /** {@link #formFor(boolean)} on a Workspace or on Home ({@code workspace}), whichever is in front. */
    @NonNull
    private ControlBarForm formFor(boolean launcherUp, boolean workspace) {
        boolean landscape = mHost.getResources().getConfiguration().orientation
            == Configuration.ORIENTATION_LANDSCAPE;
        // The palette in the bar's glass stands on the one row, with the keyboard up or down.
        float density = mHost.getResources().getDisplayMetrics().density;
        boolean wide = com.termux.app.tiling.Windows.windowsShown(mHost.getWidth(), density, 0f) > 1;
        return ControlBarForm.of(landscape, launcherUp || mLauncher.phoneKeyboardShown()
            || mBar.paletteOpen(), mLauncher.terminalMode(), workspace, wide);
    }

    /** Whether the A-Z item of the place in front runs down the rail's column ({@link ControlBarForm#azItemRunsDownColumn}). */
    public boolean azItemRunsDownColumn() {
        boolean landscape = mHost.getResources().getConfiguration().orientation
            == Configuration.ORIENTATION_LANDSCAPE;
        float density = mHost.getResources().getDisplayMetrics().density;
        boolean wide = com.termux.app.tiling.Windows.windowsShown(mHost.getWidth(), density, 0f) > 1;
        return ControlBarForm.azItemRunsDownColumn(landscape, !mBar.homeInFront(), wide);
    }

    /**
     * A pane is full screen, or is not (#426): the Workspaces stand over the room the bar had
     * (down to the stack), and the handle stands where the bar's bottom was.
     */
    public void setFullScreen(boolean fullScreen) {
        if (mFullScreen == fullScreen) return;
        mFullScreen = fullScreen;
        // At once, in the pass that asked: the handle and the Workspaces' room change together. The
        // room first: in full screen the bar has no keyboard handle under it, so it stood lower.
        syncRoomAnchor(mBar.form());
        syncSearchGrowth(mBar.form());
        syncWorkspaces(mBar.form());
        syncSearch(mBar.form());
        syncHandle();
        syncKeyboardPeek();
        // The floor changed under the handle: laid out where it stood last time, no layout says so.
        rideAgain();
    }

    /** How far above the host's bottom the Workspaces end once laid out as last asked for, px. */
    public int workspacesFootPx() {
        if (mWorkspaces == null
            || !(mWorkspaces.getLayoutParams() instanceof RelativeLayout.LayoutParams)) return 0;
        RelativeLayout.LayoutParams params = (RelativeLayout.LayoutParams) mWorkspaces.getLayoutParams();
        View room = roomAnchor();
        if (params.getRules()[RelativeLayout.ALIGN_PARENT_BOTTOM] != 0 || room == null)
            return params.bottomMargin;
        ViewGroup.MarginLayoutParams stand = (ViewGroup.MarginLayoutParams) room.getLayoutParams();
        return stand.bottomMargin + stand.height + params.bottomMargin;
    }

    /**
     * What the bar gives the Workspaces as a pane goes full screen, px at each side, into {@code out}. A
     * rail's width is also what it takes again as the pane comes back; a row's height is told on the way in only.
     */
    public void fullScreenGrowth(@NonNull Rect out) {
        out.setEmpty();
        if (mWorkspaces == null || mWorkspaces.getHeight() <= 0) return;
        if (mBar.form().isRail()) {
            // And the camera's room on that side, which a rail keeps them clear of (syncWorkspaces).
            if (railLeft()) out.left = railRoomPx() + mHost.getPaddingLeft();
            else out.right = railRoomPx() + mHost.getPaddingRight();
        } else if (!mFullScreen) {
            out.bottom = Math.max(0, hostBottom() - ControlBarPlacement.workspacesBottomPx(true, stoodOnPx(), 0)
                - mWorkspaces.getBottom());
        }
    }

    /** What a rail takes of the pages' width, px; 0 for a row. */
    private int railRoomPx() {
        ControlBarForm form = mBar.form();
        return form.isRail() ? railInsetPx(thicknessPx(form)) : 0;
    }

    /** How far the rail goes from its place to be off the screen, px; to the left below 0, 0 for a row. */
    public int railAwayPx() {
        int room = railRoomPx();
        if (room == 0) return 0;
        boolean left = railLeft();
        return left ? -room - hostEdgeGapPx(true) : room + hostEdgeGapPx(false);
    }

    /** The gap between the bar's place and the launcher's keyboard, px; -1 where no keyboard as tall as the bar is up. */
    public int keyboardGapPx() {
        return mLauncher.launcherKeyboardShown() && stackDrawnPx() >= mBar.view().getHeight() ? marginPx() : -1;
    }

    /**
     * How much taller the Workspaces will be than they are laid out now with the launcher's keyboard
     * up ({@code opening}) or down, px, asked as it starts on its way: as far as what they stand on
     * goes, and as much as a bar whose own rows change with the keyboard grows or shrinks.
     */
    public int keyboardRoomChangePx(boolean opening) {
        View room = roomAnchor();
        boolean onStack = mBar.form().isRail() || mFullScreen;
        View stands = onStack ? mWorkspaces : room;
        if (stands == null || stands.getBottom() <= 0) return 0;
        int floor = onStack ? mLauncher.keptBottomPx() : floorPx();
        int gap = onStack ? 0 : marginPx();
        int then = opening ? ControlBarPlacement.settledBottomPx(floor, stackDrawnPx(), 0f, gap)
            : downRestBottomPx(floor, gap);
        // The search strip stands in the rows' place, as tall with the keyboard up as down.
        int rows = onStack || mSearch != null || mBar.paletteOpen() ? 0
            : thicknessPx(formFor(opening), typingFor(opening)) - room.getHeight();
        return hostBottom() - stands.getBottom() - then - rows - (onStack ? searchRoomPx() : 0);
    }

    /**
     * {@link KeyboardHandle.Listener#applies} flipped: the card follows now, and the bar's floor
     * and the card's place are laid out again after this frame.
     */
    public void keyboardHandleAppliesChanged() {
        mBar.keyboardHandleAppliesChanged();
        post();
    }

    /** The handle's layout parameters, for adding it to the host: at the bar's bottom, centred. */
    @NonNull
    public RelativeLayout.LayoutParams handleParams() {
        RelativeLayout.LayoutParams params = new RelativeLayout.LayoutParams(
            px(FullScreenHandle.BAND_WIDTH_DP), px(FullScreenHandle.BAND_HEIGHT_DP));
        params.addRule(RelativeLayout.ALIGN_PARENT_BOTTOM);
        params.addRule(RelativeLayout.CENTER_HORIZONTAL);
        params.bottomMargin = handleBottomPx();
        return params;
    }

    /**
     * The keyboard's peek card's layout parameters: the keyboard's top border across the
     * keyboard's width, from the screen's bottom edge up to the bar's floor ({@link #floorPx}):
     * one owner, {@link KeyboardHandle#peekTopPx}. The part under Android's navigation
     * ({@link KeyboardHandle#peekBottomPx}) is the card's foot: its glass only, so the card peeks
     * from the edge instead of floating over the pill.
     */
    @NonNull
    public RelativeLayout.LayoutParams keyboardPeekParams() {
        RelativeLayout.LayoutParams params = new RelativeLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, keyboardPeekHeightPx());
        params.addRule(RelativeLayout.ALIGN_PARENT_BOTTOM);
        int side = mLauncher.stack().keyboardSidePx();
        params.leftMargin = side;
        params.rightMargin = side;
        params.bottomMargin = 0;
        sendKeyboardPeekFoot();
        return params;
    }

    private void sendKeyboardPeekFoot() {
        mBar.setKeyboardPeekFoot(keyboardPeekBottomPx(), px(KeyboardHandle.BAND_DP),
            KeyboardHandle.peekBottomPx(mLauncher.keptBottomPx(), mLauncher.navigation().gesturePx),
            mLauncher.navigation().drawnPx);
    }

    /** What the card's band stands over: Android's own gesture, and the room its mark needs. */
    private int peekClearPx() {
        KeyboardHandle.Navigation navigation = mLauncher.navigation();
        return Math.max(navigation.gesturePx, KeyboardHandle.markFootPx(navigation.drawnPx,
            mHost.getResources().getDisplayMetrics().density));
    }

    private int keyboardPeekBottomPx() {
        return KeyboardHandle.peekBottomPx(mLauncher.keptBottomPx(), peekClearPx());
    }

    private int keyboardPeekHeightPx() {
        return KeyboardHandle.peekCardHeightPx(mLauncher.keptBottomPx(), peekClearPx(), px(KeyboardHandle.BAND_DP));
    }

    /** Moves the peek card to the screen's edge, its height and sides where it is not; only what changed. */
    private void syncKeyboardPeek() {
        View peek = mBar.keyboardPeekView();
        if (!(peek.getLayoutParams() instanceof RelativeLayout.LayoutParams)) return;
        RelativeLayout.LayoutParams params = (RelativeLayout.LayoutParams) peek.getLayoutParams();
        sendKeyboardPeekFoot();
        int side = mLauncher.stack().keyboardSidePx();
        int height = keyboardPeekHeightPx();
        if (params.bottomMargin == 0 && params.leftMargin == side && params.rightMargin == side
            && params.height == height) return;
        params.bottomMargin = 0;
        params.leftMargin = side;
        params.rightMargin = side;
        params.height = height;
        peek.setLayoutParams(params);
    }

    /**
     * The peek card on this frame: shown while the keyboard is down or moving, and which of its
     * rows draw ({@link KeyboardHandle#peekFootDrawnPx}, {@link KeyboardHandle#peekBandFromPx}):
     * every row from the screen's edge to the card's top is drawn by the card or by the keyboard,
     * never both. A clip and a translation only.
     */
    private void ridePeek(float translationPx) {
        // Between Home and a Workspace the card's top is the floor's, and it fades on the way. The pass that learns of
        // the other place comes before the next ride: the floor sets out here, or the card is gone for that frame.
        if (mBar.placeGlides(android.view.animation.AnimationUtils.currentAnimationTimeMillis())) drawnFloorPx();
        boolean glides = floorGlides();
        int shortPx = !glides ? 0 : Math.max(0, peekTopPx() - drawnFloorPx());
        int bandHeight = peekTopPx() - mLauncher.keptBottomPx();
        boolean leaves = glides && !peekUnder() && !mLauncher.launcherKeyboardShown();
        mBar.glidePeek(leaves, shortPx, bandHeight <= 0 ? 1f : 1f - Math.min(1f, shortPx / (float) bandHeight));
        boolean rides = KeyboardHandle.peekShown(mBar.keyboardStripStands() || leaves,
            mLauncher.launcherKeyboardShown(), translationPx);
        float ty = 0f;
        float above = -1f;
        float below = 0f;
        int band = px(KeyboardHandle.BAND_DP);
        int peekBottom = keyboardPeekBottomPx();
        int peekTop = peekTopPx();
        Stack stack = rides ? mLauncher.stack() : NO_STACK;
        int keyboardTop = stack.keyboardTopPx();
        if (keyboardTop >= 0 && mStack.getVisibility() == View.VISIBLE) {
            float stackTop = mStack.getTop() + mStack.getTranslationY();
            above = hostBottom() - (stackTop + keyboardTop);
            int keyboardBottom = stack.keyboardBottomPx();
            below = keyboardBottom < 0 ? 0f : hostBottom() - (stackTop + keyboardBottom);
            ty = KeyboardHandle.peekRideTyPx(above, peekTop);
        }
        // One drawing owner per row: the card's band only while it is all the strip there is, the
        // keyboard's glass not drawn under it; the card's foot under the pill only below the
        // keyboard's drawn bottom.
        boolean owns = KeyboardHandle.peekOwnsStrip(true, rides, ty);
        int foot = KeyboardHandle.peekFootDrawnPx(rides, above, below, peekBottom);
        int from = KeyboardHandle.peekBandFromPx(owns, above, below, foot, peekBottom, peekTop);
        float corner = stack.keyboardTopRadiusPx();
        mBar.ridePeekCorners(KeyboardHandle.peekCornersTopPx(owns, above, below, corner, peekBottom), corner);
        mBar.ridePeekLine(KeyboardHandle.lineShare(above, peekBottom, band));
        mBar.ridePeek(owns, rides, ty, KeyboardHandle.glassCutPx(owns, above, peekBottom, band),
            foot, from);
    }

    /** The handle's foot: the bar's bottom, kept above Android's bottom gesture. */
    private int handleBottomPx() {
        return FullScreenHandle.bottomClearOfGesturesPx(settledBottomPx(marginPx()), mLauncher.navigation().gesturePx);
    }

    /** Moves the handle to the bar's bottom where it is not; only what changed. */
    private void syncHandle() {
        View handle = mBar.handleView();
        if (!(handle.getLayoutParams() instanceof RelativeLayout.LayoutParams)) return;
        RelativeLayout.LayoutParams params = (RelativeLayout.LayoutParams) handle.getLayoutParams();
        int bottom = handleBottomPx();
        if (params.bottomMargin == bottom) return;
        params.bottomMargin = bottom;
        handle.setLayoutParams(params);
    }

    /**
     * The folded tabs' pills took {@code px} (0 for none) above the bar or, beside a rail, the
     * column and its gap: what rides above the bar (the minimised pills, Overview's sheet) clears
     * them. A folded Workspace's pane ends short of them by its own reserve ({@link #syncFoldReserve}).
     */
    public void setFoldRow(int px) {
        int room = Math.max(0, px);
        if (room == mFoldRowPx) return;
        mFoldRowPx = room;
        // A title line ends beside their column, as it does beside the rail.
        syncTitleLineSides(mBar.form());
        // The Workspaces' room does not follow the pills: a folded Workspace keeps their reserve
        // whatever is in front (syncFoldReserve), so a trip Home resizes no pane.
        ridePills();
        // What stands clear of the bar's top (Overview's sheet) clears the row too.
        mLauncher.barMoved();
    }

    /**
     * The minimised panes' pills ({@link MinimisedPills}): a band along the host's bottom, as wide
     * as the host; the ride lifts it above the bar by its translation ({@link #ridePills}).
     */
    @NonNull
    public RelativeLayout.LayoutParams pillsParams() {
        RelativeLayout.LayoutParams params = new RelativeLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, px(MinimisedPills.BAND_DP));
        params.addRule(RelativeLayout.ALIGN_PARENT_BOTTOM);
        return params;
    }

    /**
     * Stands the pills above the bar's drawn top on this frame, and above the folded tabs' row
     * when one floats there; beside a rail, above the stack the rail stands on.
     */
    private void ridePills() {
        boolean rail = mBar.form().isRail();
        float density = mHost.getResources().getDisplayMetrics().density;
        mBar.ridePills(MinimisedPills.bottomAbovePx(standTopAbovePx(), rail ? 0 : mFoldRowPx, density));
    }

    /**
     * How far above the host's bottom what stands on the bar stands on this frame. Riding the keyboard, the
     * outline as drawn, as a wall page's foot reads it: Home's top row folds away over the reveal and the
     * pills come down with it, not a row at once. Otherwise the room the bar is laid out for: its own
     * morphs (the palette closing) report no frames.
     */
    private int standTopAbovePx() {
        return ridingKeyboard() ? Math.round(drawnOutlineTopAbovePx()) : drawnTopAbovePx();
    }

    /** {@link #standTopAbovePx}, px down the window: what Home's Floats and terminal widgets stand over. */
    public int standTopInWindowPx() {
        int[] at = new int[2];
        mHost.getLocationInWindow(at);
        return at[1] + hostBottom() - standTopAbovePx();
    }

    /** The pills' view: a row as wide as the bar's room above it, a column beside a rail ({@link #syncFoldRowAnchor}). */
    @NonNull
    public RelativeLayout.LayoutParams foldRowParams() {
        RelativeLayout.LayoutParams params = new RelativeLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        params.addRule(RelativeLayout.ALIGN_PARENT_BOTTOM);
        return params;
    }

    /**
     * Above a row the pills stand one gap above the bar's rest: its settled bottom (the number the
     * bar's own place comes from) plus its room, so they follow the keyboard and insets even while
     * the palette holds the Workspaces' room anchor still, and the palette's growth never moves
     * them. Beside a rail they stand in a column on the terminal's side, from where the windows
     * start (a Floating rail reaches up beside the top bar) to the rail's bottom, one gap from it.
     */
    private void syncFoldRowAnchor() {
        View row = mBar.foldRowView();
        if (!(row.getLayoutParams() instanceof RelativeLayout.LayoutParams)) return;
        RelativeLayout.LayoutParams params = (RelativeLayout.LayoutParams) row.getLayoutParams();
        ControlBarForm form = mBar.form();
        if (form.isRail()) {
            syncFoldColumnAnchor(row, params);
            return;
        }
        mFoldRowTyping = mBar.typing();
        rideFoldRow();
        // As wide as the Dock: a Floating card's width, a Docked Dock's pinned apps' least inset.
        int side = FoldTabRow.sidePx(mLauncher.stack().docked(), marginPx(),
            px(com.termux.app.dock.DockLayoutPolicy.DOCKED_MIN_SIDE_INSET_DP));
        int bottom = settledBottomPx(marginPx()) + rowRoomPx(form, mBar.typing()) + px(FoldTabRow.GAP_DP);
        int[] rules = params.getRules();
        if (params.bottomMargin == bottom && params.leftMargin == side && params.rightMargin == side
            && params.topMargin == 0
            && rules[RelativeLayout.ABOVE] == 0 && rules[RelativeLayout.ALIGN_TOP] == 0
            && rules[RelativeLayout.ALIGN_BOTTOM] == 0 && rules[RelativeLayout.LEFT_OF] == 0
            && rules[RelativeLayout.RIGHT_OF] == 0
            && rules[RelativeLayout.ALIGN_PARENT_BOTTOM] != 0) return;
        params.addRule(RelativeLayout.ABOVE, 0);
        params.addRule(RelativeLayout.ALIGN_TOP, 0);
        params.addRule(RelativeLayout.ALIGN_BOTTOM, 0);
        params.addRule(RelativeLayout.LEFT_OF, 0);
        params.addRule(RelativeLayout.RIGHT_OF, 0);
        params.addRule(RelativeLayout.ALIGN_LEFT, 0);
        params.addRule(RelativeLayout.ALIGN_RIGHT, 0);
        params.addRule(RelativeLayout.ALIGN_PARENT_BOTTOM);
        params.bottomMargin = bottom;
        params.topMargin = 0;
        params.leftMargin = side;
        params.rightMargin = side;
        row.setLayoutParams(params);
    }

    /** How far down the window a Workspace's windows start, under its top bar, px; 0 with none. */
    private int mWorkspaceTopPx;

    /** See {@link #mWorkspaceTopPx}: the folded tabs' column starts level with them. */
    public void setWorkspaceTopPx(int px) {
        int top = Math.max(0, px);
        if (top == mWorkspaceTopPx) return;
        mWorkspaceTopPx = top;
        syncFoldRowAnchor();
    }

    private void syncFoldColumnAnchor(@NonNull View row, @NonNull RelativeLayout.LayoutParams params) {
        boolean onLeft = mLauncher.railSide() == ControlBarPlacement.RailSide.LEFT;
        int bar = mBar.view().getId();
        int gap = mBar.foldGapPx();
        int railTop = ((RelativeLayout.LayoutParams) mBar.view().getLayoutParams()).topMargin;
        int top = Math.max(0, mWorkspaceTopPx - hostTopPx() - railTop);
        int[] rules = params.getRules();
        if (rules[RelativeLayout.ALIGN_TOP] == bar && rules[RelativeLayout.ALIGN_BOTTOM] == bar
            && rules[RelativeLayout.LEFT_OF] == (onLeft ? 0 : bar)
            && rules[RelativeLayout.RIGHT_OF] == (onLeft ? bar : 0)
            && rules[RelativeLayout.ALIGN_PARENT_BOTTOM] == 0
            && params.leftMargin == (onLeft ? gap : 0) && params.rightMargin == (onLeft ? 0 : gap)
            && params.topMargin == top && params.bottomMargin == 0) return;
        rule(params, RelativeLayout.ABOVE, 0);
        rule(params, RelativeLayout.ALIGN_PARENT_BOTTOM, 0);
        rule(params, RelativeLayout.ALIGN_LEFT, 0);
        rule(params, RelativeLayout.ALIGN_RIGHT, 0);
        rule(params, RelativeLayout.ALIGN_TOP, bar);
        rule(params, RelativeLayout.ALIGN_BOTTOM, bar);
        rule(params, RelativeLayout.LEFT_OF, onLeft ? 0 : bar);
        rule(params, RelativeLayout.RIGHT_OF, onLeft ? bar : 0);
        params.leftMargin = onLeft ? gap : 0;
        params.rightMargin = onLeft ? 0 : gap;
        params.topMargin = top;
        params.bottomMargin = 0;
        row.setLayoutParams(params);
    }

    // ---- scrollback search's strip, in the Dock's place ------------------------------------------

    /** The strip while a search is open, else null. */
    @Nullable private View mSearch;
    /** Asks for a ride once the pass that laid its view out has landed. */
    private final View.OnLayoutChangeListener mRelaidListener;
    private int mSearchHeightPx;
    /** Its air on the sides and below it, px: the palette's card's ({@code SheetSideGap}). */
    private int mSearchGapPx;

    /**
     * Scrollback search's strip stands where a row's Dock stood, on the keys, {@code heightPx} tall
     * and {@code gapPx} clear of what is beside and under it, and the panes end above it; beside a
     * rail it runs from the screen's other side to the rail. Null when the search ends.
     */
    public void setSearch(@Nullable View strip, int heightPx, int gapPx) {
        if (strip == null && mSearch != null && workspacesHeld()) giveSearchRoomBack();
        if (mSearch != null) mSearch.removeOnLayoutChangeListener(mRelaidListener);
        if (strip != null) strip.addOnLayoutChangeListener(mRelaidListener);
        mSearch = strip;
        mSearchHeightPx = Math.max(0, heightPx);
        mSearchGapPx = Math.max(0, gapPx);
        sync();
        // The ride follows in the frame that lays them out.
        mRelaid = true;
        mHost.requestLayout();
    }

    /**
     * The search ended with Home already in front, which holds the Workspaces as they were left:
     * they get the Dock's room back now, so coming back to them resizes nothing.
     */
    private void giveSearchRoomBack() {
        View held = mWorkspaces;
        View room = mRoom;
        if (held == null || !(held.getLayoutParams() instanceof RelativeLayout.LayoutParams)) return;
        RelativeLayout.LayoutParams params = (RelativeLayout.LayoutParams) held.getLayoutParams();
        if (params.getRules()[RelativeLayout.ALIGN_PARENT_BOTTOM] != 0) {
            params.bottomMargin = Math.max(0, params.bottomMargin - mSearchRoomLaidPx);
            held.setLayoutParams(params);
        } else if (room != null && mWorkspaceRoomPx > 0) {
            room.getLayoutParams().height = mWorkspaceRoomPx;
            room.requestLayout();
        }
    }

    /** What the strip took of Workspaces standing on the stack as they were last laid out, px: Home has left full screen since. */
    private int mSearchRoomLaidPx;
    private int mSearchGrowthPx;

    /** Tells the desktop how much of its height is the search's, before the pass that gives it. */
    private void syncSearchGrowth(@NonNull ControlBarForm form) {
        if (mSearch != null && workspacesHeld()) return;
        int growth = mSearch == null ? 0
            : form.isRail() || mFullScreen ? -searchRoomPx() : thicknessPx(form) - rowRoomPx(form, mBar.typing());
        boolean comesOrGoes = mSearchGrowthTold != (mSearch != null);
        mSearchGrowthTold = mSearch != null;
        if (growth == mSearchGrowthPx) return;
        mSearchGrowthPx = growth;
        if (mSearchGrowthListener != null) mSearchGrowthListener.onSearchGrowth(growth, comesOrGoes);
    }

    /** Hears how much of the Workspaces' height is the search's. */
    public interface SearchGrowthListener {
        /**
         * The strip leaves them {@code px} more height than the Dock; negative takes it.
         * {@code comesOrGoes}: the next pass changes their height by the difference. Else what the
         * Dock would take changed under an open strip, or full screen did.
         */
        void onSearchGrowth(int px, boolean comesOrGoes);
    }

    /** Whether the growth last told was an open strip's. */
    private boolean mSearchGrowthTold;
    @Nullable private SearchGrowthListener mSearchGrowthListener;

    public void setSearchGrowthListener(@Nullable SearchGrowthListener listener) {
        mSearchGrowthListener = listener;
    }

    /** The Dock's room above the Workspaces' foot as last laid out for one, search or not, px. */
    private int mWorkspaceRoomPx;

    /** What a row's Dock, or the strip in its place, takes above the bar's bottom, px. */
    private int rowRoomPx(@NonNull ControlBarForm form, boolean typing) {
        return mSearch == null ? thicknessPx(form, typing)
            : Math.max(0, mSearchHeightPx + mSearchGapPx - marginPx());
    }

    /** What the strip takes of Workspaces that stand on the stack: a full-screen pane has no air of its own. */
    private int searchRoomPx() {
        if (mSearch == null) return 0;
        return mSearchHeightPx + mSearchGapPx * (mFullScreen ? 2 : 1);
    }

    private void syncSearch(@NonNull ControlBarForm form) {
        View strip = mSearch;
        if (strip == null || !(strip.getLayoutParams() instanceof RelativeLayout.LayoutParams)) return;
        RelativeLayout.LayoutParams params = (RelativeLayout.LayoutParams) strip.getLayoutParams();
        boolean beside = form.isRail() && !mFullScreen;
        boolean onLeft = beside && mLauncher.railSide() == ControlBarPlacement.RailSide.LEFT;
        int bar = mBar.view().getId();
        int leftOf = beside && !onLeft ? bar : 0;
        int rightOf = onLeft ? bar : 0;
        // The folded tabs' column stands between the rail and the strip.
        int left = mSearchGapPx + (onLeft ? besideRailPx() : 0);
        int right = mSearchGapPx + (beside && !onLeft ? besideRailPx() : 0);
        int bottom = settledBottomPx(mSearchGapPx);
        int[] rules = params.getRules();
        if (rules[RelativeLayout.LEFT_OF] == leftOf && rules[RelativeLayout.RIGHT_OF] == rightOf
            && params.height == mSearchHeightPx && params.bottomMargin == bottom
            && params.leftMargin == left && params.rightMargin == right) return;
        rule(params, RelativeLayout.LEFT_OF, leftOf);
        rule(params, RelativeLayout.RIGHT_OF, rightOf);
        params.height = mSearchHeightPx;
        params.bottomMargin = bottom;
        params.leftMargin = left;
        params.rightMargin = right;
        strip.setLayoutParams(params);
    }

    /**
     * The bar's activity is going. {@code recreate()} keeps the window, so a pass still posted would
     * find the next activity's views in it, and dress that keyboard for this one.
     */
    public void release() {
        mReleased = true;
    }

    /** Asks for {@link #sync} after this frame, once. */
    public void post() {
        if (com.termux.app.window.AtOnce.on()) {
            com.termux.app.window.AtOnce.post(mBar.view(), mSync);
            return;
        }
        if (mSyncPosted) return;
        mSyncPosted = true;
        mLauncher.post(mSync);
    }

    /**
     * Edit mode lifts the bar {@code px} above its strip (round 3), 0 puts it back: the bar moves
     * by its translation and the Workspaces end above it as lifted
     * ({@link ControlBarPlacement#workspacesBottomPx}), so the panes shrink above the bar and
     * the strip. A lift that did not change lays nothing out: the panes resize once on entering
     * and once on leaving.
     */
    public void setEditLift(int px) {
        int lift = Math.max(0, px);
        mBar.setEditLift(lift);
        if (lift == mEditLiftPx) return;
        mEditLiftPx = lift;
        syncWorkspaces(mBar.form());
    }

    /**
     * The keyboard moved into its floating card or back into the stack: the sheet's seams are
     * derived again once (the keyboard stays up, so nothing else re-reads them). Draw state only.
     */
    public void syncSheet() {
        syncSheet(mBar.form());
    }

    /**
     * Docked's one sheet (DockedSheet): whether the bar is part of it, and whether the keyboard in
     * the stack can stand under it. Read here, on a layout pass or a switch of the keyboard's place;
     * each ridden frame only compares the keyboard's reveal ({@link #rideSheet}).
     */
    private void syncSheet(@NonNull ControlBarForm form) {
        Stack stack = mLauncher.stack();
        mSheetDocked = stack.docked();
        mSheetRail = form.isRail();
        mSheetKeyboardFloating = stack.keyboardFloating();
        boolean behind = sheetBehindNow(false);
        if (behind != mSheetBehind) {
            mSheetBehind = behind;
            // The card runs on to the edge, or back to the strip under the pill, on this frame;
            // the keyboard and the peek card take their own glass off, or back on.
            syncFoot(mFootBarBottomAbovePx, mFootDrawnStackPx);
            mBar.setSheetBehindKeyboard(behind);
        }
        showSheet();
    }

    /**
     * {@link DockedSheet#sheetBehindKeyboard} from the inputs now. The keyboard's dressing asks it
     * with {@code apply}: an answer the bar has not applied yet is applied at once, so the bar's
     * card and the keyboard's glass change on the same frame. Without, it only reads.
     */
    public boolean sheetBehindNow(boolean apply) {
        Stack stack = mLauncher.stack();
        boolean behind = DockedSheet.sheetBehindKeyboard(stack.docked(), mBar.form().isRail(),
            mBar.view().getVisibility() == View.VISIBLE && !mBar.steppedAside(),
            stack.keyboardOnSheet(),
            android.os.Build.VERSION.SDK_INT);
        if (apply && behind != mSheetBehind) syncSheet();
        return behind;
    }

    /**
     * The ridden frame's keyboard reveal ({@code translationPx}, the same translation the fold reads):
     * the bar's bottom hairline shows while any of the keyboard is under it. The bar redraws only
     * when the answer flips ({@link ControlBarView#setSheet}); no layout.
     */
    private void rideSheet(float translationPx) {
        mSheetReveal = DockedSheet.keyboardReveal(mLauncher.launcherKeyboardShown(),
            mLauncher.keyboardDownLaidOutPx(), heldKeysPx(), translationPx);
        showSheet();
    }

    /** What of the sheet the keyboard covers: its hairline over it, and the part that gives way under it. */
    private void showSheet() {
        mBar.setSheet(DockedSheet.barJoins(mSheetDocked, mSheetRail), sheetKeyboardSeam());
        mBar.setSheetCovered(mSheetBehind ? mSheetReveal : 0f);
    }

    private boolean sheetKeyboardSeam() {
        return DockedSheet.keyboardSeam(mSheetDocked, mSheetRail, mSheetKeyboardFloating,
            mSheetReveal, mSheetBehind);
    }

    /** The sheet's inputs as {@link #syncSheet} last read them, and the last ridden reveal. */
    private boolean mSheetDocked;
    private boolean mSheetRail;
    private boolean mSheetKeyboardFloating;
    private float mSheetReveal;
    /** Whether the bar's glass is the sheet behind the keyboard ({@link DockedSheet#sheetBehindKeyboard}). */
    private boolean mSheetBehind;

    /** Lays the bar, the Workspaces and the pages out for the form now; only what changed. */
    public void sync() {
        mSyncPosted = false;
        if (mReleased) return;
        // What this pass lays out for: ride() posts the next pass only when going down flips.
        mGoingDownSeen = keyboardGoingDown();
        if (mGoingDownSeen) mBar.onKeyboardLeaving();
        if (!(mBar.view().getLayoutParams() instanceof RelativeLayout.LayoutParams)) return;
        ControlBarForm before = mBar.form();
        ControlBarForm form = formNow();
        readRows(form.isRail() ? 0 : thicknessPx(formFor(true), true), form.isRail() ? 0 : thicknessPx(formFor(false), false));
        mBar.setTyping(rowsTyping(rowsRidePx()));
        rideRows();
        mBar.setForm(form);
        View bar = mBar.view();
        RelativeLayout.LayoutParams params = (RelativeLayout.LayoutParams) bar.getLayoutParams();
        // Before the bar: a rail starts under a Docked one.
        mBar.setTopBarForm(mLauncher.stack().docked(), marginPx());
        boolean moved = apply(params, form);
        if (moved) bar.setLayoutParams(params);
        syncRoomAnchor(form);
        syncFoldRowAnchor();
        syncSearch(form);
        mBar.setFlush(flushEdge(form));
        // A Home/Workspace switch moves the peek card under the bar without a ride.
        syncFoot(mFootBarBottomAbovePx, mFootDrawnStackPx);
        syncSheet(form);
        syncSearchGrowth(form);
        syncWorkspaces(form);
        syncHandle();
        syncKeyboardPeek();
        ridePeek(mStackTranslationPx);
        ridePills();
        // The rail is as wide as its columns: the same number apply() sized it by. The pages are
        // Home's, so it is Home's rail they stand beside, with a Workspace in front too.
        boolean beside = besideHomePages();
        com.termux.app.controlbar.dock.DockLayoutKind front = mBar.dockKind();
        int inset = !beside ? 0 : railInsetPx(front == com.termux.app.controlbar.dock.DockLayoutKind.HOME ? thicknessPx(form)
            : px(mBar.restDp(com.termux.app.controlbar.dock.DockLayoutKind.HOME, true, mBar.typing())));
        // The Assistant's page stands beside its own.
        int assistant = !beside ? 0 : railInsetPx(front == com.termux.app.controlbar.dock.DockLayoutKind.ASSISTANT ? thicknessPx(form)
            : px(mBar.restDp(com.termux.app.controlbar.dock.DockLayoutKind.ASSISTANT, true, mBar.typing())));
        boolean left = beside && mLauncher.railSide() == ControlBarPlacement.RailSide.LEFT;
        // Full screen is a Workspace's: Home's pages keep what the bar keeps.
        mLauncher.pagesBesideBar(left ? inset : 0, left ? 0 : inset, left ? assistant : 0, left ? 0 : assistant);
        if (!form.ridesKeyboard()) {
            mRideTyPx = 0f;
            mBar.ride(0f);
            mBar.rideHandle(0f);
            rideSearch(0f);
            mBar.fold(foldAt(restTranslationPx()));
        }
        // Held, the stack draws no frame to ride on: the bar stands at the rest it was laid out for.
        else if (mLauncher.stack().held()) rideAgain();
        if (moved || before != form) mLauncher.barMoved();
    }

    /** {@link #ride(float, float, int)} with Android's keyboard away. */
    @androidx.annotation.VisibleForTesting
    void ride(float translationPx) {
        ride(translationPx, 0f, 0);
    }

    /**
     * The stack was drawn {@code translationPx} from where it is laid out: a row rides on it. A
     * change of the launcher's keyboard, or a rest the bar is not laid out for yet, lays the bar
     * out after this frame; the ride draws it right meanwhile.
     *
     * <p>While Android's keyboard moves the host is laid out for the keyboard's end from the
     * first frame, {@code imeTakePx} shorter with it up, and the keyboard is drawn {@code imeLiftPx}
     * above that: less than 0 as it comes, more as it goes. The bar stands on it either way.
     */
    public void ride(float translationPx, float imeLiftPx, int imeTakePx) {
        mStackTranslationPx = translationPx;
        if (imeTakePx > 0) mImeFullPx = imeTakePx;
        if (imeLiftPx == 0f || mImeFullPx <= 0) mImeBringsRows = false;
        else if (mImeLiftPx == 0f) mImeBringsRows = imeTakePx <= 0 || -imeLiftPx >= imeTakePx;
        mImeLiftPx = imeLiftPx;
        mImeTakePx = imeTakePx;
        if (mLauncher.launcherKeyboardShown() != mTypingSeen) {
            mTypingSeen = mLauncher.launcherKeyboardShown();
            post();
        }
        // A keyboard starting down, or turned round on its way, still counts as up: the
        // Workspaces standing on the stack follow where it is going (stoodOnPx).
        if (keyboardGoingDown() != mGoingDownSeen) {
            mGoingDownSeen = !mGoingDownSeen;
            post();
        }
        View bar = mBar.view();
        if (!mBar.form().ridesKeyboard() || bar.getHeight() <= 0) {
            mRideTyPx = 0f;
            mDrawnBottomAbovePx = Float.NaN;
            rideRows();
            mBar.ride(0f);
            mBar.rideHandle(0f);
            rideSearch(translationPx);
            syncFoot(settledBottomPx(marginPx()),
                ControlBarPlacement.drawnStackPx(stackDrawnPx(), restTranslationPx()));
            // Nothing to ride: the fold stands at the keyboard's rest.
            mBar.fold(foldAt(restTranslationPx()));
            rideSheet(restTranslationPx());
            ridePeek(translationPx);
            ridePills();
            // What rode along with it hears once that it rides no more: a turn can come mid-ride.
            if (mToldTopAbovePx != Integer.MIN_VALUE) {
                mToldTopAbovePx = Integer.MIN_VALUE;
                mToldOutlineTopAbovePx = Integer.MIN_VALUE;
                mLauncher.barRode();
            }
            tellDockCover();
            return;
        }
        int gap = marginPx();
        ViewGroup.LayoutParams params = bar.getLayoutParams();
        if (params instanceof ViewGroup.MarginLayoutParams
                && ((ViewGroup.MarginLayoutParams) params).bottomMargin != settledBottomPx(gap)) {
            post();
        }
        // Laid out at the rest; what the frame draws (its rows' and keyboard's tops) is a ride.
        int drawnStack = stackDrawnPx();
        float drawn = translationPx;
        if (mLauncher.stack().held()) {
            // Held by another surface, the stack stands where that surface draws the keyboard
            // (else where its writer will draw it at rest), never below the keyboard-down rest
            // the layout lands on when the keyboard goes down for real.
            float held = ControlBarPlacement.drawnStackPx(drawnStack,
                mLauncher.stack().heldTranslationPx(restTranslationPx()));
            float floor = ControlBarPlacement.drawnStackPx(stackDrawnPx(),
                heldKeysPx());
            drawn = drawnStack - Math.max(held, floor);
        }
        int floor = drawnFloorPx();
        float lift = mLauncher.stack().held() ? 0f : mImeLiftPx;
        float below = ControlBarPlacement.imeBelowPx(drawnStack, drawn, lift);
        // It sinks no further than where it stands with that keyboard away: the host's own bottom then.
        float sunk = Math.min(below, mImeTakePx);
        float stood = ControlBarPlacement.onImeTranslationPx(drawnStack, drawn, lift);
        mDrawnBottomAbovePx = ControlBarPlacement.bottomAbovePx(floor,
            ControlBarPlacement.drawnStackPx(drawnStack, stood), gap) - sunk;
        rideRows();
        // From there down to the keyboard, which is lower yet as it starts.
        syncFoot(mDrawnBottomAbovePx + below, ControlBarPlacement.drawnStackPx(drawnStack, stood));
        mRideTyPx = ControlBarPlacement.rideTyPx(hostBottom() - bar.getBottom(),
            floor, drawnStack, stood, gap) + sunk;
        mBar.ride(mRideTyPx);
        View handle = mBar.handleView();
        // It keeps clear of Android's gesture, and as far above Android's keyboard wherever that is drawn.
        int clear = mLauncher.navigation().gesturePx + Math.round(Math.max(0f, lift) - below);
        mBar.rideHandle(handle.getHeight() <= 0 ? 0f : FullScreenHandle.rideTyPx(hostBottom() - handle.getBottom(),
            mDrawnBottomAbovePx, clear));
        rideSearch(drawn);
        ridePeek(translationPx);
        // The same frame's keyboard share folds Home's top row: one number for both.
        mBar.fold(foldAt(drawn));
        rideSheet(drawn);
        int top = drawnTopAbovePx();
        ridePills();
        // The outline's top moves with the fold as well as the ride: a page ending on it hears both.
        int outlineTop = Math.round(drawnOutlineTopAbovePx());
        boolean offRest = offRest();
        if (top != mToldTopAbovePx || outlineTop != mToldOutlineTopAbovePx || offRest != mToldOffRest) {
            mToldOffRest = offRest;
            mToldTopAbovePx = top;
            mToldOutlineTopAbovePx = outlineTop;
            mLauncher.barRode();
        }
        tellDockCover();
    }

    /**
     * The strip in the Dock's place stands on the stack drawn {@code drawn} px down, by its own
     * bounds: over a full-screen pane the Dock is away and its bounds are old.
     */
    private void rideSearch(float drawn) {
        View strip = mSearch;
        if (strip == null) return;
        int stack = stackDrawnPx();
        float lift = mLauncher.stack().held() ? 0f : mImeLiftPx;
        float ty = !mBar.form().ridesKeyboard() || strip.getHeight() <= 0 ? 0f
            : ControlBarPlacement.rideTyPx(hostBottom() - strip.getBottom(), floorPx(), stack,
                ControlBarPlacement.onImeTranslationPx(stack, drawn, lift), mSearchGapPx)
                + Math.min(ControlBarPlacement.imeBelowPx(stack, drawn, lift), mImeTakePx);
        if (strip.getTranslationY() != ty) strip.setTranslationY(ty);
    }

    /** Hears from where the Dock covers its whole width in the Workspaces' view. */
    public interface DockCoverListener {
        /**
         * It does from {@code coverPx} of that view down on this frame, its top past its round
         * corners: below the view's bottom while the keyboard goes down on the way to Home, whose
         * Workspaces keep their room, so what slides under the Dock reaches this line and its
         * corners show no wallpaper.
         */
        void onDockCover(float coverPx);
    }

    @Nullable private DockCoverListener mDockCoverListener;
    /** The line last told; NaN before the first. */
    private float mToldDockCoverPx = Float.NaN;

    /** Sets who hears where the Dock covers its width; told at once where that is now. */
    public void setDockCoverListener(@Nullable DockCoverListener listener) {
        mDockCoverListener = listener;
        mToldDockCoverPx = Float.NaN;
        tellDockCover();
    }

    /**
     * Tells from where the Dock covers its whole width in the Workspaces' view, when that moved:
     * the outline a row draws now, past its round corners; beside a rail, or where the layout shows
     * no Dock, the keyboard as it is drawn, down to where it is cut ({@link Stack#keyboardGapPx}).
     * Asked by every ride and by every frame of a slide through the places, whose morph changes the
     * outline without one.
     */
    public void tellDockCover() {
        View workspaces = mWorkspaces;
        if (mDockCoverListener == null || workspaces == null || workspaces.getHeight() <= 0) return;
        float above;
        if (mBar.form().isRail() || mBar.view().getHeight() <= 0) {
            int kept = mLauncher.keptBottomPx();
            float keyboardTop = ControlBarPlacement.bottomAbovePx(kept,
                ControlBarPlacement.drawnStackPx(stackDrawnPx(), mStackTranslationPx), 0);
            above = Math.max(kept + mLauncher.stack().keyboardGapPx(), keyboardTop - mBar.cornerRadiusPx());
        } else {
            above = drawnOutlineTopAbovePx() - mBar.outlineCornerPx();
        }
        // The strip in a row Dock's place is lower than the Dock was: its middle, past its corners.
        if (mSearch != null && !mBar.form().isRail()) {
            float foot = Float.isNaN(mDrawnBottomAbovePx) ? settledBottomPx(marginPx()) : mDrawnBottomAbovePx;
            above = foot - marginPx() + mSearchGapPx + mSearchHeightPx / 2f;
        }
        float cover = hostBottom() - above - workspaces.getTop();
        if (Float.compare(cover, mToldDockCoverPx) == 0) return;
        mToldDockCoverPx = cover;
        mDockCoverListener.onDockCover(cover);
    }

    /** The card goes to another height by itself, with nothing riding: a page that ends on it hears that too. */
    private void edgeMoved() {
        int outlineTop = Math.round(drawnOutlineTopAbovePx());
        boolean moves = mBar.barView().fieldMoves();
        if (outlineTop == mToldOutlineTopAbovePx && moves == mEdgeMoves) return;
        mEdgeFloorPx = moves && mEdgeMoves ? Math.min(mEdgeFloorPx, outlineTop) : outlineTop;
        mEdgeMoves = moves;
        mToldOutlineTopAbovePx = outlineTop;
        mLauncher.barRode();
    }

    /** The card's height moves by itself, and the lowest its top was on the way. */
    private boolean mEdgeMoves;
    private int mEdgeFloorPx;

    /**
     * Whether a page that ends on the card is carried by its edge now, over the keyboard's ride or as the card
     * goes to another height by itself: it is laid out at {@link #pageFloorAbovePx} and cut to the edge.
     */
    public boolean carriesPage() {
        return ridingKeyboard() || mEdgeMoves;
    }

    /** The lowest the card's top goes on that way, above the host's bottom. */
    public int pageFloorAbovePx() {
        return ridingKeyboard() ? rideFloorAbovePx() : mEdgeFloorPx;
    }

    /** The outline's drawn top last told ({@link Host#barRode}); MIN_VALUE before the first. */
    private int mToldOutlineTopAbovePx = Integer.MIN_VALUE;

    /**
     * How far the bar's outline is drawn above the host's bottom on this frame: where the stack
     * carries its bottom and the rows the outline draws now (Home's top row folding away as the
     * keyboard comes up, {@link ControlBarFold}). What stands on the bar as the user sees it (a
     * wall page's foot, {@link PageKeyboardRide}) ends here. Before the bar rides, its rest's.
     */
    public float drawnOutlineTopAbovePx() {
        if (!mBar.form().ridesKeyboard() || Float.isNaN(mDrawnBottomAbovePx)
            || mBar.view().getHeight() <= 0) return topAbovePx();
        return mDrawnBottomAbovePx + mBar.outlineHeightPx();
    }

    /**
     * Whether the bar is riding the keyboard away from its rest on this frame: its drawn bottom is
     * not the one it is laid out for (or will be, once a posted layout lands), on a stack drawn
     * away from its rest's translation.
     */
    public boolean ridingKeyboard() {
        if (!mBar.form().ridesKeyboard() || Float.isNaN(mDrawnBottomAbovePx)
            || mLauncher.stack().held()) return false;
        return Math.abs(mStackTranslationPx - restTranslationPx()) >= 0.5f
            && Math.abs(mDrawnBottomAbovePx - settledBottomPx(marginPx())) >= 0.5f;
    }

    /**
     * The lowest the bar's drawn top goes while it rides the keyboard, above the host's bottom:
     * standing on Android's navigation (or the pill's band) at its gap, at its thinnest rows (the
     * one row the fold ends on). A page laid out this low never ends above the bar mid-ride. With
     * Android's keyboard on its way up the host is shorter already, and the bar starts below it.
     */
    public int rideFloorAbovePx() {
        ControlBarForm form = mBar.form();
        return floorPx() + marginPx() - (mImeLiftPx < 0f ? mImeTakePx : 0)
            + Math.min(thicknessPx(form), thicknessPx(ControlBarForm.ONE_ROW, true));
    }

    /**
     * Where the stack carries the bar's bottom on this frame, above the host's bottom: the ride's
     * target, the same whether the bar's layout has landed yet or not. NaN while it rides nothing.
     */
    private float mDrawnBottomAbovePx = Float.NaN;

    /** The drawn top last told ({@link Host#barRode}); MIN_VALUE before the first. */
    private int mToldTopAbovePx = Integer.MIN_VALUE;

    /**
     * The bar rides again on what the stack shows now: a surface holding the stack moved the
     * keyboard ({@link Stack#heldTranslationPx}). Translation only.
     */
    public void rideNow() {
        rideAgain();
    }

    /**
     * How far the bar's drawn top stands above the host's bottom on the frame about to be drawn:
     * where the stack carries its bottom (the ride's target, which no layout moves) and its
     * thickness in the form it is drawn in once the pass lands. What ends at the bar's top (the
     * drawer sheet) reads it in the same pass that sets a new form or rest, so the two land
     * together and the layout landing moves neither (one geometry pass). Round 6: read as the
     * new rest ({@link #topAbovePx}) less a ride measured from the old layout, it put the
     * drawer's bottom a keyboard's height into the bar. Before the bar rides, its rest's.
     */
    public int drawnTopAbovePx() {
        if (!mBar.form().ridesKeyboard() || Float.isNaN(mDrawnBottomAbovePx)) return topAbovePx();
        return Math.round(mDrawnBottomAbovePx) + roomPx(mBar.form());
    }

    /** How far above its rest Android's keyboard has the bar on this frame, px; below 0 while that comes up. */
    public float imeRidePx() {
        return mImeLiftPx == 0f || !mBar.form().ridesKeyboard() || Float.isNaN(mDrawnBottomAbovePx) ? 0f
            : mDrawnBottomAbovePx - settledBottomPx(marginPx());
    }

    /** Whether a keyboard, the launcher's or Android's, has the bar away from its rest on this frame. */
    public boolean offRest() {
        return ridingKeyboard() || Math.abs(imeRidePx()) >= 0.5f;
    }

    /** {@link #offRest} as last told ({@link Host#barRode}): coming to rest is told though the top moves no more. */
    private boolean mToldOffRest;

    /** The bar, the stack or the host was laid out again: the bar rides the stack's last frame from there. */
    private void rideAgain() {
        if (mBar.view().getHeight() <= 0 && mSearch == null) return;
        ride(mStackTranslationPx, mImeLiftPx, mImeTakePx);
    }

    /**
     * How far the bar's top stands above the host's bottom at the stack's rest: a row's settled
     * bottom and its thickness; beside a rail, its settled bottom (the stack's top and the gap).
     */
    public int topAbovePx() {
        int bottom = settledBottomPx(marginPx());
        ControlBarForm form = mBar.form();
        return form.isRail() ? bottom : bottom + roomPx(form);
    }

    /** Whether the bar stands as a rail on a side. */
    public boolean isRail() {
        return mBar.form().isRail();
    }

    /**
     * Where the bar's top stands at the stack's rest, in the window, px ({@link #topAbovePx}): the
     * palette's growth and a morph under way not counted. What stands clear of the bar (Overview's
     * sheet) reads this, not the bar's bounds, which hold the palette while it is open or closing.
     */
    public int restTopInWindowPx() {
        int[] at = new int[2];
        mHost.getLocationInWindow(at);
        return at[1] + hostBottom() - topAbovePx();
    }

    /**
     * Where what a row carries above itself at rest ends, in the window, px: the bar's rest top
     * ({@link #restTopInWindowPx}) above the folded tabs' row and the minimised pills when they
     * show. What stands clear of the bar (Overview's sheet) reads this, so neither peeks out under it.
     */
    public int clearTopInWindowPx() {
        return clearTopPx(restTopInWindowPx(), mBar.form().isRail(), mFoldRowPx, mBar.pillsShown(),
            mHost.getResources().getDisplayMetrics().density);
    }

    /** Beside a rail, the room its folded tabs' column takes past the rail, px; 0 for a row. */
    public int besideRailPx() {
        return mBar.form().isRail() ? Math.max(0, mFoldRowPx) : 0;
    }

    /**
     * {@link #clearTopInWindowPx}'s rule: above a row, its folded tabs' row ({@code foldRowPx}) and
     * the pills' band with its lift ({@link MinimisedPills#bottomAbovePx}) when {@code pills}; a
     * rail's rows stand beside it, so its rest top is the answer.
     */
    static int clearTopPx(int restTopPx, boolean rail, int foldRowPx, boolean pills, float density) {
        if (rail) return restTopPx;
        int top = restTopPx - Math.max(0, foldRowPx);
        if (pills) top -= Math.round((MinimisedPills.BAND_DP + MinimisedPills.LIFT_DP) * density);
        return top;
    }

    /**
     * How far the bar's top stands above the screen's bottom on a rest whose stack reserves
     * {@code reservedStackPx} (Home's grid and every wall page end at least this far up): the
     * same drawn stack the bar stands on, the stack's room above what it draws taken off
     * ({@link Stack#emptyTopPx}), at the form's thickness. One owner of the number the bar and
     * the pages read (review P2: Home kept the room the bar no longer stood on).
     *
     * <p>The wall's pages are Home's, so the Dock they end above is Home's, with a Workspace in
     * front too: read off the Dock in front, every trip laid Home's grid out for a Workspace's
     * Dock, out of sight, and back again on the return.
     */
    public int pageTopInsetPx(int reservedStackPx, boolean keyboardUp) {
        return pageTopInsetPx(reservedStackPx, keyboardUp, com.termux.app.controlbar.dock.DockLayoutKind.HOME);
    }

    /** As above for the page whose Dock is {@code dock}'s: Home's, or the Assistant's. */
    public int pageTopInsetPx(int reservedStackPx, boolean keyboardUp, @NonNull com.termux.app.controlbar.dock.DockLayoutKind dock) {
        if (mBar.dockKind() != dock || mBar.isOver(dock)) {
            boolean typing = typingFor(keyboardUp);
            return ControlBarPlacement.topInsetPx(mLauncher.keptBottomPx(), drawnOf(reservedStackPx), marginPx(),
                px(mBar.restDp(dock, formFor(keyboardUp, false).isRail(), typing)));
        }
        ControlBarForm form = formFor(keyboardUp);
        boolean typing = typingFor(keyboardUp);
        int room = form == mBar.form() && typing == mBar.typing() ? roomPx(form) : thicknessPx(form, typing);
        return ControlBarPlacement.topInsetPx(floorPx(), drawnOf(reservedStackPx), marginPx(), room);
    }

    /** Whether the bar stands beside Home's pages as a rail, not under them, whichever place is in front. */
    public boolean besideHomePages() {
        return mBar.homeInFront() ? mBar.form().isRail()
            : formFor(mLauncher.launcherKeyboardShown(), false).isRail();
    }

    /** How far a rail stands in from its side of the host, its own width counted, {@code thicknessPx} thick. */
    private int railInsetPx(int thicknessPx) {
        return railEdgeMarginPx(railLeft(), marginPx()) + thicknessPx;
    }

    private boolean railLeft() {
        return mLauncher.railSide() == ControlBarPlacement.RailSide.LEFT;
    }

    /**
     * The bar's room in {@code form}: its thickness, except while the palette stands in its glass,
     * when it is the bar's room at rest as frozen on opening ({@link #mRestRoomPx}). Home's pages,
     * the sheets and the Workspaces all end on this one number, so the palette's height never lays
     * any of them out.
     */
    private int roomPx(@NonNull ControlBarForm form) {
        if (mBar.paletteOpen() && mRoom != null && mRestRoomPx > 0) return mRestRoomPx;
        return thicknessPx(form);
    }

    /** {@code stackPx} less the room the stack keeps above what it draws ({@link Stack#emptyTopPx}). */
    private int drawnOf(int stackPx) {
        int stack = Math.max(0, stackPx);
        return stack - Math.min(stack, Math.max(0, mLauncher.stack().emptyTopPx()));
    }

    /** The host's bottom inside its padding, where the bar's bottom margin counts from. */
    private int hostBottom() {
        return mHost.getHeight() - mHost.getPaddingBottom();
    }

    /**
     * How tall what the stack draws is laid out above the host's bottom: from the top of its shown
     * content, not of the room it keeps above it ({@link Stack#emptyTopPx}); 0 while it is away.
     */
    private int stackDrawnPx() {
        if (mStack.getVisibility() != View.VISIBLE || mStack.getHeight() <= 0) return 0;
        return drawnOf(hostBottom() - mStack.getTop());
    }

    /**
     * The bar's bottom margin at the stack's rest: its translation there is the down keyboard's
     * share, the number the stack's writer draws at that rest.
     */
    private int settledBottomPx(int gapPx) {
        return settledBottomPx(floorPx(), gapPx);
    }

    /** {@link #settledBottomPx(int)} over {@code floorPx}, the least the bar stands over ({@link #floorPx}). */
    private int settledBottomPx(int floorPx, int gapPx) {
        return ControlBarPlacement.settledBottomPx(floorPx, stackDrawnPx(),
            restTranslationPx(), gapPx);
    }

    /** {@link #settledBottomPx(int, int)} at the rest a launcher keyboard on its way down is going to. */
    private int downRestBottomPx(int floorPx, int gapPx) {
        return ControlBarPlacement.settledBottomPx(floorPx, stackDrawnPx(),
            com.termux.app.place.KeyboardScene.keyboardTranslationPx(0f, heldKeysPx()), gapPx);
    }

    /**
     * What the bar stands over at the stack's rest, above the screen's bottom: the stack, else
     * Android's navigation. A launcher keyboard on its way down counts at the rest it is going to:
     * full screen from the palette, which puts its keyboard away as the action runs, laid the
     * Workspaces out over the falling keys and again as they landed (pong 12-16: 69, 60, 85 rows).
     */
    private int stoodOnPx() {
        if (keyboardLeavesWorkspaces()) {
            return ControlBarPlacement.settledBottomPx(mLauncher.keptBottomPx(), stackDrawnPx(),
                com.termux.app.place.KeyboardScene.keyboardTranslationPx(0f, heldKeysPx()), 0);
        }
        return ControlBarPlacement.settledBottomPx(mLauncher.keptBottomPx(), stackDrawnPx(),
            restTranslationPx(), 0);
    }

    /**
     * The launcher's keyboard stands in the stack and is on its way down: still shown, closing. A
     * floating keyboard is no part of the stack.
     */
    private boolean keyboardGoingDown() {
        Stack stack = mLauncher.stack();
        return mLauncher.launcherKeyboardShown() && stack.keyboardGoingDown() && !stack.keyboardFloating();
    }

    /**
     * The Workspaces are laid out as with the keyboard down: it is on its way there, or up for the app
     * drawer's search, which takes it along ({@link Stack#drawerSearchHasKeyboard}).
     */
    private boolean keyboardLeavesWorkspaces() {
        Stack stack = mLauncher.stack();
        return keyboardGoingDown() || mLauncher.launcherKeyboardShown() && stack.drawerSearchHasKeyboard()
            && !stack.keyboardFloating();
    }

    /** The keyboard's keys' height the down rest sinks the stack by ({@link Stack#keyboardKeysPx}). */
    private int heldKeysPx() {
        int keys = mLauncher.stack().keyboardKeysPx();
        return keys >= 0 ? keys : mLauncher.keyboardDownLaidOutPx();
    }

    /**
     * How far Home's top row has folded away with the stack drawn {@code translationPx} down
     * ({@link ControlBarFold#fraction}): the launcher keyboard's reveal; folded at once for the
     * phone's keyboard, the palette and the Terminal mode, which the one row stands for without
     * a reveal to ride.
     */
    private float foldAt(float translationPx) {
        return ControlBarFold.fraction(mLauncher.launcherKeyboardShown(),
            mLauncher.phoneKeyboardShown() || mBar.paletteOpen() || mLauncher.terminalMode(),
            mLauncher.keyboardDownLaidOutPx(),
            heldKeysPx(), translationPx);
    }

    /** The stack's translation at its rest now: the down keyboard's share, else 0. */
    private float restTranslationPx() {
        int down = mLauncher.launcherKeyboardShown() ? 0 : mLauncher.keyboardDownLaidOutPx();
        return com.termux.app.place.KeyboardScene.keyboardTranslationPx(0f, down);
    }

    /** A title line ends where the windows do: short of a rail, and of the folded tabs' column beside it. */
    private void syncTitleLineSides(@NonNull ControlBarForm form) {
        boolean rail = form.isRail();
        boolean onLeft = rail && railLeft();
        int side = marginPx();
        // The column's room, and the air a window keeps from it; Docked, what the capsules keep from each other.
        int column = rail && mFoldRowPx > 0 ? mFoldRowPx + Math.max(side, mBar.foldGapPx()) : 0;
        int lineRoom = rail && !mFullScreen
            ? topLayerGapPx(onLeft) + railEdgeMarginPx(onLeft, side) + thicknessPx(form) + column : 0;
        int lineAhead = !mBar.homeInFront() ? lineRoom : !workspaceForm().isRail() ? 0
            : topLayerGapPx(railLeft()) + railInsetPx(px(mBar.workspaceRailDp(mBar.typing())));
        mBar.setTitleLineBeside(onLeft ? lineRoom : 0, onLeft ? 0 : lineRoom,
            railLeft() ? lineAhead : 0, railLeft() ? 0 : lineAhead);
    }

    /** Writes the bar's layout for {@code form}; whether anything changed. */
    private boolean apply(@NonNull RelativeLayout.LayoutParams params, @NonNull ControlBarForm form) {
        int side = marginPx();
        int thickness = thicknessPx(form);
        int bottom = settledBottomPx(marginPx());
        boolean rail = form.isRail();
        boolean onLeft = rail && mLauncher.railSide() == ControlBarPlacement.RailSide.LEFT;
        int width = rail ? thickness : ViewGroup.LayoutParams.MATCH_PARENT;
        // A row's bounds are the morph's (ControlBarMorph.Run#boundsPx): its room at rest, the
        // larger end while it morphs, its room and the palette's part while the palette is open.
        int height = rail ? ViewGroup.LayoutParams.MATCH_PARENT
            : Math.max(thickness, mBar.morphBoundsPx());
        int edge = rail ? railEdgeMarginPx(onLeft, side) : side;
        int left = rail && !onLeft ? 0 : edge;
        int right = rail && onLeft ? 0 : edge;
        // Docked, the top status bar is a sheet across the whole screen and the rail starts
        // under it, level with the windows (ControlBarPlacement.statusTopBandPx).
        int topSheet = rail ? mBar.topSheetBottomPx() : 0;
        int top = !rail ? 0 : topSheet > 0 ? Math.max(0, topSheet - hostTopPx()) + px(StatusPlacement.TOP_GAP_DP)
            : side;
        // Floating, it ends beside the rail, a margin's air short of it, in a layer of its own.
        int railRoom = rail && topSheet == 0 ? topLayerGapPx(onLeft) + edge + thickness + side : 0;
        mBar.setTopBarBeside(onLeft ? railRoom : 0, rail && !onLeft ? railRoom : 0);
        syncTitleLineSides(form);
        if (mBar.homeInFront()) {
            // Where a Workspace's will end: its rail has its own width, or a wide screen's is a row.
            int beside = !workspaceForm().isRail() || mBar.workspaceTopIsSheet() ? 0
                : topLayerGapPx(railLeft()) + railInsetPx(px(mBar.workspaceRailDp(mBar.typing()))) + side;
            mBar.setWorkspaceTopBarBeside(railLeft() ? beside : 0, railLeft() ? 0 : beside);
        }
        int[] rules = params.getRules();
        boolean same = rules[RelativeLayout.ALIGN_PARENT_BOTTOM] != 0
            && (rules[RelativeLayout.ALIGN_PARENT_TOP] != 0) == rail
            && (rules[RelativeLayout.ALIGN_PARENT_LEFT] != 0) == onLeft
            && (rules[RelativeLayout.ALIGN_PARENT_RIGHT] != 0) == (rail && !onLeft)
            && rules[RelativeLayout.ABOVE] == 0
            && params.width == width && params.height == height && params.leftMargin == left
            && params.topMargin == top && params.rightMargin == right && params.bottomMargin == bottom;
        if (same) return false;
        params.width = width;
        params.height = height;
        params.removeRule(RelativeLayout.ABOVE);
        params.addRule(RelativeLayout.ALIGN_PARENT_BOTTOM);
        rule(params, RelativeLayout.ALIGN_PARENT_TOP, rail ? RelativeLayout.TRUE : 0);
        rule(params, RelativeLayout.ALIGN_PARENT_LEFT, onLeft ? RelativeLayout.TRUE : 0);
        rule(params, RelativeLayout.ALIGN_PARENT_RIGHT, rail && !onLeft ? RelativeLayout.TRUE : 0);
        params.leftMargin = left;
        params.topMargin = top;
        params.rightMargin = right;
        params.bottomMargin = bottom;
        return true;
    }

    /** The capsules' reserve last told to the desktop (the bar's form's, never the place's). */
    @NonNull private com.termux.app.tiling.KeyboardFold.Reserve mFoldReserve =
        com.termux.app.tiling.KeyboardFold.Reserve.NONE;

    /** Tells the desktop the capsules' reserve when the bar's form or rail side changed it. */
    private void syncFoldReserve(boolean rail, boolean railOnLeft) {
        com.termux.app.tiling.KeyboardFold.Reserve reserve = mBar.foldReserve(rail, railOnLeft);
        if (reserve.equals(mFoldReserve)) return;
        mFoldReserve = reserve;
        mLauncher.foldReserveChanged(reserve);
    }

    /** The Workspaces were laid out with a Workspace in front: Home holds them as they are. */
    private boolean mWorkspacesLaidOut;
    /** They were laid out beside a rail then: turned on its side since, the room is told ahead again. */
    private boolean mWorkspacesBesideRail;
    /** The one in front then was full screen: told ahead again, it still is. */
    private boolean mWorkspacesFullScreen;
    /** The camera's room at the host's sides then: the phone turned round since, they are told ahead again. */
    private int mWorkspacesCameraLeft;
    private int mWorkspacesCameraRight;

    /**
     * Whether the Workspaces keep the layout a Workspace's Dock gave them: Home is in front, and a
     * Workspace was before it. Home's Dock is its own (its rows, its A–Z, no keyboard peek card),
     * so a trip there and back resized every pane (12-16); they follow it again on the way back.
     * Home counts as in front while either the desktop or the bar's rows say so: on the way Home
     * the desktop says it first (leaving full screen lays the Workspaces out before the rows
     * follow), on the way back the rows still say Home until they follow. Before any Workspace was
     * in front they stand on the Dock one will have ({@link #workspaceForm}).
     */
    private boolean workspacesHeld() {
        if (!mWorkspacesLaidOut || !homeAnywhere()) return false;
        if (turnedSinceLaidOut(workspaceForm())) mWorkspacesLaidOut = false;
        return mWorkspacesLaidOut;
    }

    /** Whether the phone was turned since the Workspaces were laid out, whose bar is {@code form} now. */
    private boolean turnedSinceLaidOut(@NonNull ControlBarForm form) {
        return form.isRail() != mWorkspacesBesideRail || mHost.getPaddingLeft() != mWorkspacesCameraLeft
            || mHost.getPaddingRight() != mWorkspacesCameraRight;
    }

    private boolean homeAnywhere() {
        return mBar.homeInFront() || mBar.desktopHomeInFront();
    }

    /**
     * Whether the Workspaces stay as they lie through this pass: Home holds them, or the keyboard is
     * up for the app drawer's search, which goes with the drawer. Laid out over that keyboard the
     * panes jumped behind the opening drawer, and their shells were resized twice for nothing. A
     * turn under the open drawer lays them out again, with the room they have once it is gone
     * ({@link #keyboardLeavesWorkspaces}).
     */
    private boolean workspacesStay() {
        return workspacesHeld() || mWorkspacesLaidOut && mLauncher.stack().drawerSearchHasKeyboard()
            && !turnedSinceLaidOut(mBar.form());
    }

    /** The Workspaces end above a row, or beside a rail and above the stack's rest. */
    private void syncWorkspaces(@NonNull ControlBarForm form) {
        if (mWorkspaces == null || !(mWorkspaces.getLayoutParams() instanceof RelativeLayout.LayoutParams))
            return;
        if (workspacesStay()) return;
        // Only a layout made with a Workspace in front is held; until then the room is told ahead.
        boolean ahead = homeAnywhere();
        if (ahead) {
            form = workspaceForm();
        } else {
            mWorkspacesLaidOut = true;
            mWorkspacesBesideRail = form.isRail();
            mWorkspacesFullScreen = mFullScreen;
            mWorkspacesCameraLeft = mHost.getPaddingLeft();
            mWorkspacesCameraRight = mHost.getPaddingRight();
        }
        RelativeLayout.LayoutParams params = (RelativeLayout.LayoutParams) mWorkspaces.getLayoutParams();
        boolean rail = form.isRail();
        boolean onLeft = rail && mLauncher.railSide() == ControlBarPlacement.RailSide.LEFT;
        int bar = mBar.view().getId();
        // Full screen: nothing of the bar's room is kept; the stack's own still is.
        boolean over = ahead ? mWorkspacesFullScreen : mFullScreen;
        boolean standOnStack = rail || over;
        // Above a row they end on its room (ControlBarMorph.roomDp, the room anchor laid out as the
        // bar's rest), not its bounds: the palette's part of the outline floats over their foot,
        // and a morph's bounds never resize them.
        View room = roomAnchor();
        int above = standOnStack ? 0 : room != null ? room.getId() : bar;
        // Beside a rail they stand clear of a Workspace's own width, not of the bar's bounds: those
        // are Home's while Home is in front, and a wider rail there resized every pane on the trip.
        int beside = !rail || over ? 0 : railInsetPx(ahead ? px(mBar.workspaceRailDp(mBar.typing()))
            : thicknessPx(form));
        syncFoldReserve(rail, onLeft);
        int bottom = ControlBarPlacement.workspacesBottomPx(standOnStack,
            standOnStack ? stoodOnPx() + searchRoomPx() : 0,
            mEditLiftPx);
        mSearchRoomLaidPx = standOnStack ? searchRoomPx() : 0;
        // The folded tabs' row or column is not the Workspaces' edge: a folded Workspace's focused
        // pane ends short of it (KeyboardFold.Reserve), one that does not fold keeps the whole room.
        // The host keeps all of it clear of a camera at the screen's side by its padding. The panes' frames
        // go on under that camera to the screen's edge (TilingDesktop.viewport), so with no rail between
        // the Workspaces take that padding back, as the app drawer does Android's bars
        // (SheetsController.applyAppDrawerEdgeBleed).
        int leftMargin = onLeft && !over ? beside : -mHost.getPaddingLeft();
        int rightMargin = rail && !onLeft && !over ? beside : -mHost.getPaddingRight();
        int[] rules = params.getRules();
        if (rules[RelativeLayout.ABOVE] == above
            && (rules[RelativeLayout.ALIGN_PARENT_BOTTOM] != 0) == standOnStack
            && params.bottomMargin == bottom && params.leftMargin == leftMargin
            && params.rightMargin == rightMargin) return;
        rule(params, RelativeLayout.ABOVE, above);
        rule(params, RelativeLayout.ALIGN_PARENT_BOTTOM, standOnStack ? RelativeLayout.TRUE : 0);
        params.bottomMargin = bottom;
        params.leftMargin = leftMargin;
        params.rightMargin = rightMargin;
        mWorkspaces.setLayoutParams(params);
    }

    /**
     * The bar's room in the host: an empty view laid out where the bar stands at rest, its room
     * tall ({@link #thicknessPx}, {@code ControlBarMorph.roomDp}), which the Workspaces end on.
     * The bar's own bounds may be taller (a morph's larger end, the palette's part of its
     * outline); the room is not. Made with the Workspaces' first layout; null without them or
     * outside a RelativeLayout host.
     */
    @Nullable private View mRoom;

    @Nullable
    View roomAnchor() {
        return mRoom;
    }

    /** Makes the room anchor and adds it under everything in the host, once. */
    private void addRoomAnchor() {
        if (mRoom != null || mWorkspaces == null || !(mHost instanceof RelativeLayout)) return;
        View room = new View(mHost.getContext());
        room.setId(View.generateViewId());
        // It draws nothing and takes no touch: only its place counts.
        room.setVisibility(View.INVISIBLE);
        room.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        // It is laid out before the Workspaces, which ask as they get their size.
        room.addOnLayoutChangeListener((v, l, t, r, b, ol, ot, or, ob) -> mAssistantLaidPx = mAssistantAskedPx);
        RelativeLayout.LayoutParams params = new RelativeLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, 0);
        params.addRule(RelativeLayout.ALIGN_PARENT_BOTTOM);
        ((RelativeLayout) mHost).addView(room, 0, params);
        mRoom = room;
    }

    /**
     * The bar's room at rest in the place in front, px: {@link #roomPx} while the palette is
     * open, frozen as it opened. The room anchor holds a Workspace's while Home is in front.
     */
    private int mRestRoomPx;

    /** What of the room anchor's height is the Assistant's line or chat, px: as asked for, and as laid out. */
    private int mAssistantAskedPx, mAssistantLaidPx;

    /**
     * How much of the Workspaces' height what the Assistant does has now, or with {@code ahead} has after the
     * pass under way, px. It comes and goes by itself: no terminal changes its place for it.
     */
    public int assistantTakesPx(boolean ahead) {
        return mFullScreen ? 0 : ahead ? mAssistantAskedPx : mAssistantLaidPx;
    }

    /** Lays the room anchor out as the bar at rest in {@code form}; only what changed. */
    private void syncRoomAnchor(@NonNull ControlBarForm form) {
        View room = mRoom;
        if (room == null || !(room.getLayoutParams() instanceof RelativeLayout.LayoutParams)) return;
        RelativeLayout.LayoutParams params = (RelativeLayout.LayoutParams) room.getLayoutParams();
        // The palette in the bar's glass floats over the panes: opening it, typing in it and
        // the keyboard going down under it resize nothing. The room follows once it shuts.
        if (mBar.paletteOpen() && mRestRoomPx > 0) return;
        // The rows of the rest the keyboard is going to, as the bottom below.
        boolean typing = typingFor(mTypingSeen && !keyboardLeavesWorkspaces());
        mRestRoomPx = form.isRail() ? 0 : thicknessPx(form, typing);
        if (workspacesStay()) return;
        boolean ahead = homeAnywhere();
        if (ahead) form = workspaceForm();
        int height = form.isRail() ? 0 : ahead ? px(mBar.workspaceLayoutDp(typing)) : rowRoomPx(form, typing);
        mWorkspaceRoomPx = ahead ? height : mRestRoomPx;
        int floor = ahead && mBar.workspaceHasKeyboardHandle(form) ? peekTopPx() : floorPx();
        int side = marginPx();
        // A launcher keyboard on its way down counts at the rest it is going to, as the stack's
        // own stand does (stoodOnPx): the Workspaces take the room it gives back as it starts to
        // fall, under its keys, and are cut at its top while it falls (SlideFloor). Laid out at its
        // up rest they stood short over bare wallpaper until it landed (pong 12-19).
        int bottom = keyboardLeavesWorkspaces() ? downRestBottomPx(floor, side) : settledBottomPx(floor, side);
        int takes = form.isRail() || mSearch != null ? 0 : Math.max(0, height - px(mBar.workspaceRestDp(typing)));
        if (params.height == height && params.bottomMargin == bottom && params.leftMargin == side
            && params.rightMargin == side) {
            mAssistantAskedPx = takes;
            return;
        }
        // The card grows for its field by itself: the panes give up that room once it has covered it, or
        // the wallpaper stood bare between the two on the way. What it gives back they take at once.
        if (!ahead && mBar.barView().fieldSets() && params.height > 0 && height > params.height
            && params.bottomMargin == bottom && params.leftMargin == side) {
            mBar.barView().awaitSet();
            return;
        }
        mAssistantAskedPx = takes;
        params.height = height;
        params.bottomMargin = bottom;
        params.leftMargin = side;
        params.rightMargin = side;
        room.setLayoutParams(params);
    }

    /**
     * The bar's form over a Workspace, which one told ahead is laid out for: Home is in front and no
     * Workspace has been since the start. Home's Dock is taller, and a wide screen's is a rail where
     * a Workspace's is a row, so standing on Home's until the first visit resized every pane in the
     * middle of that slide (pong 12-23).
     */
    @NonNull
    private ControlBarForm workspaceForm() {
        return formFor(mLauncher.launcherKeyboardShown(), true);
    }

    /**
     * The rail's margin from its screen edge: its air, plus what of the camera's keep-out and
     * Android's navigation on that edge the host does not already stand clear of.
     */
    private int railEdgeMarginPx(boolean onLeft, int sidePx) {
        WindowInsetsCompat insets = ViewCompat.getRootWindowInsets(mHost);
        int cutout = 0;
        int navigation = 0;
        if (insets != null) {
            Insets cut = insets.getInsets(WindowInsetsCompat.Type.displayCutout());
            Insets nav = insets.getInsets(WindowInsetsCompat.Type.navigationBars());
            cutout = onLeft ? cut.left : cut.right;
            navigation = onLeft ? nav.left : nav.right;
        }
        return ControlBarPlacement.railEdgeMarginPx(sidePx, navigation,
            mLauncher.cutoutClearPx(cutout), hostEdgeGapPx(onLeft));
    }

    /**
     * How far in from the window's edge the host's children start on that side: its own place and
     * its padding, which holds the camera's cutout.
     */
    private int hostEdgeGapPx(boolean onLeft) {
        mHost.getLocationInWindow(mLocation);
        return onLeft ? mLocation[0] + mHost.getPaddingLeft()
            : mHost.getRootView().getWidth() - (mLocation[0] + mHost.getWidth()) + mHost.getPaddingRight();
    }

    /** How far down the window the host's children start: Android's status bar, where it is kept clear of. */
    private int hostTopPx() {
        mHost.getLocationInWindow(mLocation);
        return mLocation[1] + mHost.getPaddingTop();
    }

    /**
     * How far in from the top bar's layer the host's children start on that side: the camera's
     * room, which the layer runs under, and not Android's buttons, which both stand clear of.
     */
    private int topLayerGapPx(boolean onLeft) {
        View top = mBar.topBarView();
        if (top == null || !(top.getParent() instanceof View)) return 0;
        View layer = (View) top.getParent();
        layer.getLocationInWindow(mLocation);
        int layerGap = onLeft ? mLocation[0]
            : layer.getRootView().getWidth() - (mLocation[0] + layer.getWidth());
        return Math.max(0, hostEdgeGapPx(onLeft) - layerGap);
    }

    private static void rule(@NonNull RelativeLayout.LayoutParams params, int verb, int subject) {
        if (subject != 0) params.addRule(verb, subject);
        else params.removeRule(verb);
    }

    /**
     * How thick the bar stands in {@code form}: its rows, and on Home the A–Z letters' row when
     * Home's A–Z joins it at the bottom ({@link ControlBar#azRowAsked}); a rail's width.
     */
    private int thicknessPx(@NonNull ControlBarForm form) {
        return thicknessPx(form, mBar.typing());
    }

    /**
     * {@link #thicknessPx(ControlBarForm)} with a keyboard up or down ({@code typing}): the Dock
     * layout's rows shown in that state count ({@link ControlBar#thicknessDp}).
     */
    private int thicknessPx(@NonNull ControlBarForm form, boolean typing) {
        ControlBarPlacement.Place place = mBar.place();
        float layout = mBar.thicknessDp(form, typing);
        // A row's room is the morph's (one owner with the outline the bar draws); a rail's its width.
        ControlBarMorph.State state = ControlBarMorph.State.of(form, place, false);
        if (state != null) return px(ControlBarMorph.roomDp(state, place, mBar.azRowAsked(typing),
            mBar.statusInDock(), layout));
        return px(ControlBarPlacement.thicknessDp(form, place, mBar.azRowAsked(typing), mBar.statusInDock(),
            layout));
    }

    /**
     * The room the keyboard's peek card takes over Android's navigation under a Workspace's row,
     * in dp: the card stands above the home gesture (emulator, 2026-11-30: a swipe up on a pill in
     * the bar's margin alone went home).
     */
    static final float KEYBOARD_PEEK_DP = KeyboardHandle.BAND_DP;

    /**
     * The least the bar stands over, above the screen's bottom: Android's navigation, and under a
     * Workspace's row the keyboard's peek card (ADR 0048 §6), whose top is this floor
     * ({@link KeyboardHandle#peekTopPx}, the one owner). A stack drawn taller than this (the
     * keyboard up, rows shown) takes its place, so the card costs nothing over the keyboard.
     */
    private int floorPx() {
        return peekUnder() ? peekTopPx() : mLauncher.keptBottomPx();
    }

    /** The floor as it is drawn, on its way between Home's and a Workspace's; null before the first ride. */
    @Nullable private ControlBarMorph.Run mFloor;
    /** Android's navigation as the floor was last read over it. */
    private int mFloorKeptPx;
    @Nullable private ValueAnimator mFloorAnimator;

    /**
     * {@link #floorPx} as this frame draws it. The peek card comes and goes with a Workspace, and
     * the bar with it stood its height higher, or lower, from one frame to the next: between the
     * two the floor glides, on the time and curve of the bar's own height
     * ({@link PlaceMorph#CURVE}). Any other change of the floor (Android's navigation, a keyboard
     * turned off) is there at once, as what else stands on it is.
     */
    private int drawnFloorPx() {
        int floor = floorPx();
        int kept = mLauncher.keptBottomPx();
        long now = android.view.animation.AnimationUtils.currentAnimationTimeMillis();
        ControlBarMorph.Run run = mFloor;
        if (run == null) {
            run = new ControlBarMorph.Run(floor);
            mFloor = run;
        } else if (Math.round(run.targetPx()) != floor) {
            boolean jump = kept != mFloorKeptPx || !mBar.placeGlides(now);
            run.retarget(floor, now, jump, PlaceMorph.CURVE);
            if (!jump) glideFloor();
            else if (mFloorAnimator != null) mFloorAnimator.cancel();
        }
        mFloorKeptPx = kept;
        return Math.round(run.heightAt(now));
    }

    /** Rides the bar again on every frame until the floor has arrived; a translation only. */
    private void glideFloor() {
        ValueAnimator animator = mFloorAnimator;
        if (animator == null) {
            animator = ValueAnimator.ofFloat(0f, 1f);
            animator.setDuration(PlaceMorph.HEIGHT_MS);
            animator.addUpdateListener(a -> rideAgain());
            mFloorAnimator = animator;
        }
        animator.cancel();
        animator.start();
    }

    /** Whether the drawn floor is on its way between Home's and a Workspace's. */
    private boolean floorGlides() {
        return mFloor != null
            && !mFloor.doneAt(android.view.animation.AnimationUtils.currentAnimationTimeMillis());
    }

    private int peekTopPx() {
        return KeyboardHandle.peekTopPx(mLauncher.keptBottomPx(), peekClearPx(), px(KEYBOARD_PEEK_DP));
    }

    /**
     * Whether the keyboard's peek card stands under the bar: a Workspace's row with the handle
     * shown, or on its way down with the bar. Home counts as soon as the desktop has it in front ({@link #homeAnywhere}).
     */
    private boolean peekUnder() {
        return !homeAnywhere() && !mBar.form().isRail() && mBar.keyboardStripStands();
    }

    /** The bar's drawn bottom and the stack drawn under it the foot was last told, above the host's bottom. */
    private float mFootBarBottomAbovePx;
    private float mFootDrawnStackPx;
    /** The most the foot has run on in this form ({@link #footReachPx}); it only grows. */
    private int mFootReachPx;

    /**
     * Tells the bar how far its Docked card runs on below it on this frame
     * ({@link ControlBarPlacement#footPx}): from its drawn bottom ({@code barBottomAbovePx}) down
     * to what the stack draws under it ({@code drawnStackPx}), both above the host's bottom.
     */
    private void syncFoot(float barBottomAbovePx, float drawnStackPx) {
        mFootBarBottomAbovePx = barBottomAbovePx;
        mFootDrawnStackPx = drawnStackPx;
        int reach = footReachPx();
        // A rail's runs on to its side instead, as far at every height of the stack.
        int side = mBar.form().isRail() ? sideFootPx() : 0;
        mBar.setFoot(side > 0 ? side : ControlBarPlacement.footPx(flushEdge(mBar.form()), peekUnder(), mSheetBehind,
            barBottomAbovePx, drawnUnderPx(drawnStackPx)), Math.max(side, reach));
    }

    /** How far a Docked rail's card runs on to the screen's edge, under the camera there ({@link ControlBarPlacement#sideFootPx}). */
    private int sideFootPx() {
        boolean onLeft = railLeft();
        return ControlBarPlacement.sideFootPx(flushEdge(mBar.form()), sideNavigationPx(onLeft),
            railEdgeMarginPx(onLeft, marginPx()), hostEdgeGapPx(onLeft));
    }

    /** Android's navigation on that side of the window (three buttons with the phone turned), px. */
    private int sideNavigationPx(boolean onLeft) {
        WindowInsetsCompat insets = ViewCompat.getRootWindowInsets(mHost);
        if (insets == null) return 0;
        Insets nav = insets.getInsets(WindowInsetsCompat.Type.navigationBars());
        return onLeft ? nav.left : nav.right;
    }

    /**
     * What the stack drawn {@code drawnStackPx} tall shows of it: all of it, but nothing while
     * the launcher's keyboard, its top, is cut away whole. A Docked keyboard laid out down wears
     * the band under the pill as its foot and is cut with it, so the laid-out stack counts that band though it draws nothing there.
     */
    private float drawnUnderPx(float drawnStackPx) {
        Stack stack = mLauncher.stack();
        return ControlBarPlacement.stackShownPx(drawnStackPx, stack.keyboardTopPx(),
            stack.keyboardBottomPx());
    }

    /**
     * The most the card runs on below the bar, so its glass is laid that far once: Android's
     * navigation and the bar's margin, the most seen in this form, so the phone's keyboard taking
     * the band for a while dresses nothing again. 0 off the bottom edge, and before Android 13,
     * which cannot cut a view to the card's outline (a path): glass laid past the bar would show
     * over the keyboard.
     */
    private int footReachPx() {
        if (android.os.Build.VERSION.SDK_INT < android.os.Build.VERSION_CODES.TIRAMISU
            || flushEdge(mBar.form()) != ControlBarPlacement.FlushEdge.BOTTOM) {
            mFootReachPx = 0;
            return 0;
        }
        mFootReachPx = Math.max(mFootReachPx, mLauncher.keptBottomPx() + marginPx());
        // As the sheet the card runs on behind the keyboard: as far as the bar stands at the
        // keyboard-up rest, read off the laid-out stack, so the rise never outruns the glass.
        if (mSheetBehind) mFootReachPx = Math.max(mFootReachPx, Math.round(
            ControlBarPlacement.bottomAbovePx(floorPx(), stackDrawnPx(), marginPx())));
        return mFootReachPx;
    }

    /** The edge the bar in {@code form} stands flush against: Docked only ({@link ControlBarPlacement.FlushEdge}). */
    @NonNull
    private ControlBarPlacement.FlushEdge flushEdge(@NonNull ControlBarForm form) {
        return ControlBarPlacement.FlushEdge.ofDock(mLauncher.stack().docked(), form.isRail(), mLauncher.railSide());
    }

    /** The bar's margin: its air on the sides and below it. */
    private int marginPx() {
        return px(ControlBarPlacement.clampMarginDp(mLauncher.marginDp()));
    }

    private int px(float dp) {
        return Math.round(dp * mHost.getResources().getDisplayMetrics().density);
    }
}
