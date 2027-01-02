package com.termux.app.controlbar;

import android.animation.Animator;
import android.animation.AnimatorListenerAdapter;
import android.animation.ValueAnimator;
import android.annotation.SuppressLint;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Outline;
import android.graphics.Paint;
import android.graphics.Rect;
import android.graphics.RectF;
import android.graphics.drawable.Drawable;
import android.os.Bundle;
import android.view.HapticFeedbackConstants;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewConfiguration;
import android.view.ViewOutlineProvider;
import android.view.animation.PathInterpolator;
import android.view.accessibility.AccessibilityEvent;

import androidx.annotation.DrawableRes;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.core.content.ContextCompat;
import androidx.core.view.ViewCompat;
import androidx.core.view.accessibility.AccessibilityNodeInfoCompat;
import androidx.customview.widget.ExploreByTouchHelper;

import com.termux.app.terminal.PreDrawHook;
import com.termux.app.terminal.WindowStateMark;
import com.termux.app.tiling.PaneMarkLook;
import com.termux.R;
import com.termux.app.ReducedMotion;
import com.termux.app.launcher.icon.AppDeckArt;
import com.termux.app.launcher.icon.AppDeckBead;
import com.termux.app.launcher.notifications.NotificationDots;
import com.termux.app.launcher.widget.builtin.BuiltinWidgetGlass;
import com.termux.app.launcher.items.ItemTarget;
import com.termux.app.launcher.items.ItemTargets;
import com.termux.app.launcher.items.Payload;
import com.termux.app.launcher.items.carry.DockDropPolicy;
import com.termux.app.launcher.model.LauncherAppEntry;
import com.termux.app.tiling.PaneKind;
import com.termux.app.window.AtOnce;

import java.util.ArrayList;
import java.util.Collections;
import java.util.EnumMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * The control bar on screen (#424, #427): one glass card, drawn by hand so a change of front
 * redraws it without laying anything out. The Dock layout in front is placed on its grid
 * ({@link DockButtonRows}): each row shown from the card's padding down, or each as a column down
 * a {@link ControlBarForm#RAIL}; its blocks (the place badge, the marks ({@link MarkStrip}), the
 * readings, the pinned apps) and buttons stand at their cells.
 *
 * <p>The cells are placed when the form, the rows, the pinned apps or the size change
 * ({@link #place}), never in {@link #onDraw}. The controller ({@link ControlBar}) decides what is shown and what a
 * touch does; this view only draws and reports.
 */
@SuppressLint("ViewConstructor")
public final class ControlBarView extends View implements com.termux.app.chrome.LivePicture.Reach,
    com.termux.app.chrome.GroundStripView.GlassSpan {

    /** What a touch on the bar asks for. */
    public interface Listener {
        /*
         * The calls below that open a popover or a menu come twice: with the view they came from
         * (the Dock or the top spot, by touch, key or screen reader), where the popover opens, and
         * without it, for a listener that does not care. The view calls the first.
         */
        default void onTool(@NonNull ControlBarView from, @NonNull ControlBarTool tool) {
            onTool(tool);
        }

        /** A screen reader keeps the modifier {@code act} on, whether it was off or on for one key. */
        default void onDockLock(@NonNull ControlBarView from, @NonNull com.termux.app.controlbar.dock.DockAct act) {
        }

        default void onDockAct(@NonNull ControlBarView from, @NonNull com.termux.app.controlbar.dock.DockAct act,
                               boolean hold) {
            onDockAct(act, hold);
        }

        default void onPinnedApp(@NonNull ControlBarView from, int index) {
            onPinnedApp(index);
        }

        default void onPinnedAppHeld(@NonNull ControlBarView from, int index, @NonNull Rect cell) {
            onPinnedAppHeld(index, cell);
        }

        /**
         * Whether a held mark is carried when the finger moves: a pane's mark is (reorder, or up
         * to the Switcher); a window's mark is not, its hold only opens its card.
         */
        default boolean markCarries(int index) {
            return true;
        }

        default void onMarkHeld(@NonNull ControlBarView from, int index, @NonNull Rect cell) {
            onMarkHeld(index, cell);
        }

        default void onReading(@NonNull ControlBarView from, @Nullable ReadingKind glyph) {
            onReading(glyph);
        }

        default void onReadingHeld(@NonNull ControlBarView from, @NonNull Rect cell, @Nullable ReadingKind glyph) {
            onReadingHeld(cell, glyph);
        }

        default void onPlaceHeld(@NonNull ControlBarView from) {
            onPlaceHeld();
        }

        /** A tap on mark {@code index}, or a slide reaching it. */
        void onMark(int index);

        /** A tap on the Assistant's icon before a Workspace's window marks. */
        default void onAssistantMark() {
        }

        void onTool(@NonNull ControlBarTool tool);

        /**
         * A Dock button's act (ADR 0051): its tap, its second key, or with {@code hold} a modifier
         * held to lock. The view has already left out a dimmed button.
         */
        default void onDockAct(@NonNull com.termux.app.controlbar.dock.DockAct act, boolean hold) {
        }

        /** The Dock's turning rows settled on page {@code page} (0-based): a swipe or a screen reader's action. */
        default void onDockPage(int page) {
        }

        /** A tap on pinned app {@code index}. */
        void onPinnedApp(int index);

        /** A tap on match {@code index} of the terminal's app search, shown in the pins' place. */
        default void onSearchResult(int index) {
        }

        /** A hold on pinned app {@code index}, whose cell is {@code cell} in the bar: its notifications and actions. */
        default void onPinnedAppHeld(int index, @NonNull Rect cell) {
        }

        /**
         * The held pinned app {@code index} moved past the lift distance: it is lifted off the
         * deck as {@code picture}, {@code sizePx} square, its corner at ({@code dx}, {@code dy})
         * from the finger at ({@code rawX}, {@code rawY}). False when it could not be, and the
         * finger is spent.
         */
        default boolean onPinnedAppLift(int index, @NonNull Drawable picture, int sizePx, float dx,
                                        float dy, float rawX, float rawY) {
            return false;
        }

        /** A tap on {@code app} of the Frequent apps item. */
        default void onFrequentApp(@NonNull LauncherAppEntry app) {
        }

        /** A hold on {@code app} of the Frequent apps item, whose cell is {@code cell} in {@code from}: its menu. */
        default void onFrequentAppHeld(@NonNull ControlBarView from, @NonNull LauncherAppEntry app,
                                       @NonNull Rect cell) {
        }

        /**
         * The held app {@code index} of the Frequent apps item moved past the lift distance: a copy
         * of it is carried, as {@link #onPinnedAppLift} says, and moves and ends as a lifted pin does.
         */
        default boolean onFrequentAppLift(int index, @NonNull Drawable picture, int sizePx, float dx,
                                          float dy, float rawX, float rawY) {
            return false;
        }

        /** The finger carrying a lifted pinned app is at ({@code rawX}, {@code rawY}) on screen. */
        default void onPinnedAppCarry(float rawX, float rawY) {
        }

        /** The finger carrying a lifted pinned app let go there, or was cancelled. */
        default void onPinnedAppCarryEnd(float rawX, float rawY, boolean canceled) {
        }

        /**
         * {@code p}, carried in from Home or the drawer, was let go over the deck at
         * {@code landing} ({@link #deckTarget}): pinned there, into the pin there, or after the
         * last. Refused when nothing went.
         */
        @NonNull
        default ItemTarget.Dropped onDeckDrop(@NonNull Payload p,
                                              @NonNull ItemTarget.Landing landing) {
            return ItemTarget.Dropped.REFUSED;
        }

        /**
         * A screen reader's action on pin {@code index}, a pinned app or a folder:
         * {@link #PIN_MOVE_LEFT}, {@link #PIN_MOVE_RIGHT}, {@link #PIN_MOVE_HOME} or
         * {@link #PIN_REMOVE}. True when it was done.
         */
        default boolean onPinAction(int index, int action) {
            return false;
        }

        /** The pin's actions for {@link #onPinAction}. */
        int PIN_MOVE_LEFT = 0;
        int PIN_MOVE_RIGHT = 1;
        int PIN_MOVE_HOME = 2;
        int PIN_REMOVE = 3;
        int PIN_ADD_TO_MOVING = 4;

        /** Whether pin {@code index} can join the carry held on Home ("Add to moving items"). */
        default boolean pinPickable(int index) {
            return false;
        }

        /** A sign for the Assistant's widget; null while nobody gives one, and it is asked again. */
        @Nullable
        default DockAssistantSign assistantSign() {
            return null;
        }

        /** The Dock says over its rows what the Assistant does, and calls it out itself. */
        default boolean assistantLineSays() {
            return false;
        }

        /** The bar is as wide as it never was before. */
        default void onDockWidth() {
        }

        /** What the Assistant writes a title in. */
        @NonNull
        default android.graphics.Typeface assistantSerif() {
            return android.graphics.Typeface.SERIF;
        }

        /** A tap on {@code tap} of the Assistant's widget of {@code from}, which shows {@code shown}. */
        default void onAssistant(@NonNull ControlBarView from, @NonNull DockAssistant.Tap tap, @NonNull DockAssistant shown) {
        }

        /** The Notifications item was tapped: on the line of notification {@code key}, or elsewhere (null). */
        default void onNotifications(@Nullable String key) {
        }

        /** A tap on the reading slot: the status popover, on {@code glyph}'s tab (null where none was touched). */
        default void onReading(@Nullable ReadingKind glyph) {
        }

        /** A hold on the reading slot, whose pill is {@code cell} in the bar: the status popover. */
        default void onReadingHeld(@NonNull Rect cell, @Nullable ReadingKind glyph) {
        }

        /** A hold on the place badge (a Workspace's number and icon): its menu. */
        default void onPlaceHeld() {
        }

        /** A finger slid along the marks and reached another (#443: the slide hint is done). */
        default void onMarksSlid() {
        }

        /** A tap on another Workspace's number in the Workspaces capsule: go there. */
        default void onWorkspace(int number) {
        }

        /** A tap on a folded pane's tab (#487): that pane swaps in. */
        default void onFoldTab(long paneId) {
        }

        /**
         * The finger stayed on {@code button} (a tool as the button that runs it), whose cell in the
         * view is {@code cell}: show what it does. False when no hint could be shown.
         */
        default boolean onHint(@NonNull ControlBarView from, @NonNull com.termux.app.controlbar.dock.DockButton button,
                               @NonNull Rect cell) {
            return false;
        }

        /**
         * A screen reader asks what {@code button} does, as {@link #onHint} with no finger on it: the
         * hint stays until it is closed, then {@code gone} runs. False when no hint could be shown.
         */
        default boolean onHintAsked(@NonNull ControlBarView from,
                                    @NonNull com.termux.app.controlbar.dock.DockButton button,
                                    @NonNull Rect cell, @NonNull Runnable gone) {
            return false;
        }

        /** {@code cue} may play now: takes its one showing. False when it was shown before. */
        default boolean onCue(@NonNull DockCue cue) {
            return false;
        }

        /** Whether a new pane goes on the right of the one in front, not below it. */
        default boolean joinsBeside() {
            return true;
        }

        /**
         * The held button {@code item} was slid along the Dock: it lifts, and the finger, now at
         * ({@code x}, {@code y}) of {@code geometry}, carries it. False where it cannot be moved.
         */
        default boolean onItemLift(@NonNull ControlBarView from,
                                   @NonNull com.termux.app.controlbar.dock.editor.DockEditorStage.Geometry geometry,
                                   @NonNull com.termux.app.controlbar.dock.editor.DockEditorStage.Item item,
                                   float x, float y) {
            return false;
        }

        /** The carried button's finger is at ({@code x}, {@code y}) of the geometry it lifted with. */
        default void onItemCarry(float x, float y) { }

        /** The carried button was let go, or taken away ({@code canceled}): it goes back. */
        default void onItemDrop(boolean canceled) { }

        /** The finger that raised the hint is at ({@code rawX}, {@code rawY}): whether it is on the hint's pictures. */
        default boolean onHintMove(float rawX, float rawY) {
            return false;
        }

        /** The finger that raised the hint lifted: the pictures under it play again, else the hint stays a while. */
        default void onHintLift() {
        }

        /** The hint goes: the press ended another way, or the button lifted off the Dock. */
        default void onHintGone() {
        }

        /** The hint goes: the screen reader that asked for it went on to something else on the Dock. */
        default void onHintLeft() {
        }

        /**
         * A quick flick on the four-arrow button, whose centre is at ({@code centerRawX},
         * {@code centerRawY}): one step {@code dir} at once, no UI but a passing hint. False when
         * there was nowhere to go that way.
         */
        default boolean onThumbFlick(@NonNull JoystickSteps.Dir dir) {
            return false;
        }

        /**
         * A tap on a Workspace's number went one place up or down, which a swipe on the Dock does too:
         * {@code up} the way that swipe goes.
         */
        default void onPlaceTapped(boolean up) {
        }

        /** A swipe on the Dock went up or down through the places. */
        default void onPlaceSwiped() {
        }

        /** The screen a swipe on the Dock moves with the finger; null where a swipe only steps. */
        @Nullable default com.termux.app.touch.ScreenDrag screenDrag() {
            return null;
        }

        /**
         * A finger that pressed on the Search tool slid up (#437): raise the A–Z rail for it.
         * {@code downRawX} is where it pressed. False when it cannot be raised, and the slide
         * raises nothing.
         */
        default boolean onAzCanRaise() {
            return false;
        }

        default boolean onAzRaise(float downRawX) {
            return false;
        }

        /** The sliding finger is at ({@code rawX}, {@code rawY}) on screen, over the A–Z rail. */
        default void onAzTrack(float rawX, float rawY) {
        }

        /** The sliding finger lifted over the A–Z rail: open the app it is on. */
        default void onAzRelease(float rawX, float rawY) {
        }

        /** The sliding finger over the A–Z rail was cancelled. */
        default void onAzCancel() {
        }

        /**
         * A finger slid up on the bar ({@link QuickReplyGesture#OPEN_DP}), not from Search or the
         * four-arrow button: the quick reply's card opens. False when it could not.
         */
        default boolean onQuickReplyOpen(@NonNull Set<String> dotted, @Nullable String start) {
            return false;
        }

        /**
         * Whether a slide up that began on pinned app {@code start} (null off the icons) is the
         * quick reply's: some dock icon ({@code dotted}) shows a notification with a reply action.
         */
        default boolean onQuickReplyClaims(@NonNull Set<String> dotted, @Nullable String start) {
            return false;
        }

        /**
         * A tap on the place badge or its More, a hold where nothing has a hold of its own, or the
         * bar's Overview action: Overview opens and stays.
         */
        default void onOverviewAsked() {
        }

        /** A finger went down where its tap is {@link #onOverviewAsked}: Overview may be made ready. */
        default void onOverviewPressed() {
        }

        /** A hold on mark {@code index} of a Workspace, whose cell is {@code cell} in the bar: its pane's menu (#425). */
        default void onMarkHeld(int index, @NonNull Rect cell) {
        }

        /** What a screen reader offers on mark {@code index}: its pane's menu, lists flattened. */
        @NonNull
        default List<PaneMenu.Row> markActions(int index) {
            return Collections.emptyList();
        }

        /** A screen reader ran {@code row} of mark {@code index}'s pane menu. */
        default void onMarkAction(int index, @NonNull PaneMenu.Row row) {
        }

        /**
         * The moves a drag makes that mark {@code index}'s menu does not hold (grill 12-02): along
         * the tile order as a mark's drag, swaps and sizes as the gap handles; each only where it acts.
         */
        @NonNull
        default List<com.termux.app.tiling.desktop.PaneMove> markMoves(int index) {
            return Collections.emptyList();
        }

        /** A screen reader ran {@code move} on mark {@code index}'s pane; true when it acted. */
        default boolean onMarkMove(int index, @NonNull com.termux.app.tiling.desktop.PaneMove move) {
            return false;
        }

        /**
         * What a screen reader is told once mark {@code index}'s menu row {@code row} ran ("Floating",
         * "Moved to Workspace 2"); null to say nothing, as for a row that asks first or opens something.
         */
        @Nullable
        default String markActionDone(int index, @NonNull PaneMenu.Row row) {
            return null;
        }

        /**
         * Whether the place badge can step {@code step} (-1 up, 1 down) through the places.
         */
        default boolean canStepPlace(int step) {
            return false;
        }

        /** Whether the places stand side by side (Workspaces beside Home), not above and below. */
        default boolean placesSideways() {
            return false;
        }

        /**
         * The first place the Workspaces reel lists as a level: 0 is Home, a Workspace's number is
         * its own; 1 when there is no Home.
         */
        default int placeFirst() {
            return 0;
        }

        /** The last level the reel lists: the last Workspace there is to go to. */
        default int placeLast() {
            return 0;
        }

        /** The Display place's level (ADR 0055), 0 for none: the reel's station with no number. */
        default int placeDisplay() {
            return 0;
        }

        /** The reel chose {@code level} (Home is 0, else a Workspace's number): go there; false when there is no such place. */
        default boolean onPlaceLevel(int level) {
            return false;
        }

        /** Steps the place in front {@code step} through the places; the place it landed on as spoken, or null when it did not move. */
        @Nullable
        default String onStepPlace(int step) {
            return null;
        }

        /** A held mark began to move with the finger: it is carried. */
        default void onMarkDragStart(int index) {
        }

        /** The carried mark, now mark {@code index}, reached mark {@code onto}: its pane takes that slot. */
        default void onMarkReorder(int index, int onto) {
        }

    }

    /** One pinned app: its icon and the name it is spoken by. */
    public static final class PinnedApp {
        @Nullable public final Drawable icon;
        @NonNull public final CharSequence label;
        /** The app's package, which its notification dot is looked up by; null for none. */
        @Nullable public final String packageName;
        /** The app's catalogue entry, which the App deck's art is rendered from; null draws {@link #icon}. */
        @Nullable public final LauncherAppEntry entry;
        /** The dock folder this tile opens, its {@link #icon} the folder's preview; null for an app. */
        @Nullable public final String folderId;
        public PinnedApp(@Nullable Drawable icon, @NonNull CharSequence label) {
            this(icon, label, null);
        }

        public PinnedApp(@Nullable Drawable icon, @NonNull CharSequence label,
                         @Nullable String packageName) {
            this(icon, label, packageName, null);
        }

        public PinnedApp(@Nullable Drawable icon, @NonNull CharSequence label,
                         @Nullable String packageName, @Nullable LauncherAppEntry entry) {
            this(icon, label, packageName, entry, null);
        }

        public PinnedApp(@Nullable Drawable icon, @NonNull CharSequence label,
                         @Nullable String packageName, @Nullable LauncherAppEntry entry,
                         @Nullable String folderId) {
            this.icon = icon;
            this.label = label;
            this.packageName = packageName;
            this.entry = entry;
            this.folderId = folderId;
        }

        /** The key the pin store knows this pin by ({@link DeckPins#key}); null when unknown. */
        @Nullable
        public String key() {
            if (folderId != null) return DeckPins.folderKey(folderId);
            return entry != null ? entry.appRef.stableId() : null;
        }
    }

    /** How much a pin armed to take a carried app as a folder grows. */
    static final float ARMED_SCALE = 1.14f;
    static final float BADGE_HEIGHT_DP = 32f;
    static final float BADGE_ICON_DP = 17f;
    static final float MARK_GAP_DP = 2f;
    static final float TOOL_DP = 40f;
    /**
     * What a rail cell takes down the rail while the rail is short (typing in landscape): a tool's
     * glyph and a little air. Longer cells are spread evenly, and on a shorter rail the buttons close up
     * to {@link #RAIL_BUTTON_LEAST_DP}; past that the rail scrolls, its cells at least this long again.
     * See {@link DockButtonRows#railGrid}.
     */
    static final float RAIL_CELL_MIN_DP = 28f;
    /**
     * The least a button takes down a short rail, whatever size the Dock is drawn at: any less and a
     * thumb hits its neighbour. A bigger Dock's icon may need more.
     */
    private static final float RAIL_BUTTON_LEAST_DP = 24f;
    /** How far in from an end with more past it a rail that scrolls fades: half a cell. */
    private static final float RAIL_FADE_DP = RAIL_CELL_MIN_DP / 2f;
    static final float INNER_GAP_DP = 6f;
    /** The card's air at its ends: the inside air, as above and below ({@link ControlBarPlacement#INSIDE_AIR_DP}). */
    public static final float SIDE_PAD_DP = ControlBarPlacement.INSIDE_AIR_DP;

    @NonNull private final Listener mListener;
    /**
     * Set when this view stands in the top spot: one row, the layout's top row, in a capsule under
     * Android's status bar ({@link #topSpot}); null for the Dock.
     */
    @Nullable private final TopSpot mTopSpot;

    /** Changing rows, the Dock's glass starts at its outline, below the top of the box it is laid out in. */
    @Override
    public int glassTopPx() {
        return drawnTopPx();
    }

    /** The top spot split round the camera wears glass on one side only ({@link TopSpot#wornFromPx}). */
    @Override
    public int glassFromPx() {
        return mTopSpot == null ? -1 : mTopSpot.wornFromPx();
    }

    @Override
    public int glassToPx() {
        return mTopSpot == null ? -1 : mTopSpot.wornToPx();
    }
    @NonNull private final BarDrawKit mKit;
    @NonNull private final ToolDrawer mTools;
    /** The button drawer for the layout's buttons on the grid (ADR 0051). */
    @NonNull final DockButtonDrawer mButtonDrawer;
    @NonNull private final MarkDrawer mMarks;
    /** A Workspace's window pips (#486). */
    @NonNull private final WindowPipDrawer mPips;
    @androidx.annotation.VisibleForTesting
    @NonNull final PlaceDrawer mPlace;
    @androidx.annotation.VisibleForTesting
    @NonNull final ReadingDrawer mReadingDrawer;
    private final int mTouchSlop;
    @NonNull private final MarkSlide mSlide;
    /** Whether the badge's tap and its More open Overview ({@link #setOverviewTapEnabled}). */
    private boolean mOverviewTap;
    /** The navigation glyph and its lean: the way a swipe anywhere on the Dock is taking the user. */
    @NonNull private final NavigationMotion mNavMotion = new NavigationMotion();
    @NonNull private final NavigationGlyph mNavGlyph;
    /** The last frame that moved the glyph, ms; -1 while it rests. */
    private long mNavLastMs = -1L;
    /** Read as a press lands: the share of its own time the glyph's motion takes, 0 for none. */
    private float mNavTime = 1f;
    @NonNull private final Runnable mNavSettle = () -> {
        mNavMotion.reset();
        invalidateNav(false);
    };
    /** Whether a slide up from Search raises the A–Z rail (the bar has one to raise). */
    private boolean mAzEnabled;
    /** Swipe on the Dock to move is on. */
    private boolean mSwipeNavigates;
    /** A swipe on the Dock moves the screen with the finger rather than the way it points. */
    private boolean mSwipeFollows = true;
    /** The finger down now, or the last one: what it landed on and who has it. */
    @NonNull private DockFinger mFinger = DockFinger.none();
    /** The finger moving the screen from this Dock. */
    @NonNull private final com.termux.app.tiling.ScreenDragFinger mScreenFinger =
        new com.termux.app.tiling.ScreenDragFinger(this);
    /** Whether a slide up from a dotted pinned icon opens the quick reply. */
    private boolean mReplyEnabled;
    /** The pinned apps whose icons show a notification dot now, reused. */
    @NonNull private final Set<String> mDockDots = new HashSet<>();

    /** The packages of the pinned icons that show a notification dot (the badge source). */
    @NonNull
    private Set<String> dockDots() {
        mDockDots.clear();
        // Search matches fill the pins' cells but are picks, not pins: no Quick reply. That also
        // covers a Workspace, whose row holds app icons only as matches. Home's pins count in
        // every form (the deck, the one row with the keyboard up, the rail).
        if (mSearchShown) return mDockDots;
        // Only the icons in front: the page's cells are the ones whose dots are on screen.
        int end = Math.min(mPinned.size(), mPinnedFirst + mPinnedCells.size());
        for (int i = mPinnedFirst; i < end; i++) {
            String pkg = mPinned.get(i).packageName;
            if (NotificationDots.shows(true, pkg, mDotPackages)) mDockDots.add(pkg);
        }
        for (int i = 0; i < mFrequent.cells.size(); i++) {
            PinnedApp app = mFrequent.app(i);
            if (app != null && NotificationDots.shows(true, app.packageName, mDotPackages)) {
                mDockDots.add(app.packageName);
            }
        }
        return mDockDots;
    }

    /** What {@link DockFinger} asks of this Dock as the finger moves. */
    @NonNull private final DockFinger.Dock mAsks = new DockFinger.Dock() {
        @Override public boolean swipeMoves() {
            return mSwipeNavigates;
        }

        @Override public boolean scrolls() {
            return mRail.scrolls();
        }

        @Override public boolean moreBelow() {
            return mRail.moreBelow();
        }

        @Override public boolean marksGoDown() {
            return mStripRail;
        }

        @Override public boolean numbersScroll() {
            return mPageScroll.scrolls();
        }

        @Override public int deckPages() {
            return mDeckShown ? mDeck.pages : 0;
        }

        @Override public int runPages() {
            return mDeckShown ? 0 : mRunPages;
        }

        @Override public boolean raiseLetters(float rawX) {
            return mAzEnabled && mListener.onAzRaise(rawX);
        }

        @Override public boolean dotted(@NonNull String app) {
            return mReplyEnabled && QuickReplyGesture.startsOn(app, dockDots());
        }

        @Override public boolean replyWaits(@NonNull String app) {
            return mListener.onQuickReplyClaims(dockDots(), app);
        }
    };
    @NonNull private final Map<ControlBarTool, Drawable> mToolIcons = new EnumMap<>(ControlBarTool.class);
    @NonNull private final Map<PaneKind, Drawable> mKindIcons = new EnumMap<>(PaneKind.class);
    @NonNull private final Map<ReadingKind, Drawable> mReadingIcons = new EnumMap<>(ReadingKind.class);
    /** Whether the form holds the reading slot ({@code bar.reading}); the controller sets it. */
    private boolean mReadingShown = true;
    /** The glyph cluster's numbers: the slot's one object, read at draw; null until it tells. */
    @Nullable private ReadingGlyphs mGlyphs;
    @Nullable private ControlBarRows mRows;
    @NonNull private List<PinnedApp> mPinned = Collections.emptyList();
    @NonNull private final Access mAccess;
    /** The place badge's backing for the ink ({@link PlacePill}), worked out as the ink changes. */
    private int mPlaceBacking = PlacePill.backingColor(0xFFE6E1E5, 0xFFE6E1E5, PLACE_TARGET);
    /** The contrast the badge's words hold over any ground: body text's (OnGlass.TARGET_BODY_TEXT). */
    static final double PLACE_TARGET = 4.5d;
    /** The tool drawn lit (navigation mode's while it is on, #433), or null. */
    @NonNull private java.util.Set<ControlBarTool> mLitTools = java.util.EnumSet.noneOf(ControlBarTool.class);
    /** The tool cell under the finger, on the press plate ({@link #syncToolPress}); -1 for none. */
    private int mToolPressed = -1;
    private float mCornerPx;
    /** The gap the top row's pills keep from the card's top and sides, px; 0 on the rail. */
    private float mPillGapPx;
    /** The badge's and the reading's corner (-1: a pill). */
    private float mPillRadiusPx = -1f;
    /** Standing flush with the screen's bottom (margin 0): the bottom corners are square. */
    /** The screen edge the bar stands flush against (Docked); its corners there are square. */
    @NonNull private ControlBarPlacement.FlushEdge mFlush = ControlBarPlacement.FlushEdge.NONE;
    /** How far the outline runs on below the bounds on the bottom edge ({@link #setFootPx}). */
    private int mFootPx;
    private int mFootReachPx;
    /** Edit mode is open: the bar takes no icon dragged off Home (the miniature takes the touches). */
    private boolean mEditing;

    // Placed by place(): the cells in view coordinates.
    @androidx.annotation.VisibleForTesting
    @NonNull final RectF mBadge = new RectF();
    /** The status items the grid draws each in its own cell (a reading, the notifications mark, the text size, the clock). */
    @NonNull final StatusItemCells mStatusItems = new StatusItemCells();
    @NonNull private final StatusClock mClock = new StatusClock(this);
    /** The status item the finger or a screen reader last touched; null before any. */
    @Nullable private StatusItemCells.Cell mItemTouched;
    /** A Workspace's bottom row's two capsules; empty where it has none. */
    @NonNull private final RectF mWorkspaceLeft = new RectF();
    /** The Workspaces capsule: the front's plate, its pips' plate, the other numbers. */
    @NonNull private final WorkspaceCapsuleDrawer mCapsule;
    /** A row's folded tabs float above the bar as glass pills ({@link FoldTabRow}); a rail's float beside it. */
    @NonNull private final FoldTabRowView mFoldRow;
    @Nullable private Runnable mFoldRowListener;
    @Nullable private Runnable mFoldPillsMoved;
    private int mFoldRowPx;
    /** The first pane whose pip shows ({@link ControlBarRows#pipFirst}): a strip index plus it is a mark's. */
    private int mPipFirst;
    /** A Dock item's window marks that did not fit: the "+n" after the pips, and how many it stands for. */
    @NonNull private final RectF mMarksMore = new RectF();
    /** The Assistant's icon before a Workspace's window marks; empty for none. */
    @NonNull private final RectF mAssistantMark = new RectF();
    private int mMarksHidden;
    /** The "+n" as written for {@link #mMarksHidden}, kept so a draw builds no string. */
    @NonNull private String mMarksMoreLabel = "";
    /** The folded panes' state, shown on the "+n". */
    @NonNull private WindowStateMark mMarksMoreState = WindowStateMark.NONE;
    @NonNull private final RectF mMarksMoreDisc = new RectF();
    @NonNull private final RectF mWorkspaceRight = new RectF();
    @NonNull MarkStrip mStrip = new MarkStrip(0, 0f, 0f, 0f);
    /** What each shown window's tab takes, and the width it gets ({@link WindowPips#hugTabsPx}): grown, never shrunk. */
    @NonNull private float[] mTabWants = new float[0];
    @NonNull private float[] mTabWidths = new float[0];
    /** The room the marks' strip has, from {@link #mStripStart}: the marks and the air after them. */
    private float mStripRoom;
    /** Where the strip starts along its line: x along a row, y down the rail. */
    private float mStripStart;
    /** The band the strip stands in across its line: the row's top and bottom, or the rail's left and right. */
    private float mStripBandFrom;
    private float mStripBandTo;
    /** Whether the strip runs down the rail (a Workspace's window pips in landscape) rather than along a row. */
    private boolean mStripRail;
    @androidx.annotation.VisibleForTesting
    @NonNull final List<RectF> mToolCells = new ArrayList<>();
    @NonNull private final List<ControlBarTool> mToolOrder = new ArrayList<>();
    /** The Button names setting, and each tool's name under its glyph, made when placing. */
    private boolean mNames;
    @NonNull private final java.util.Map<ControlBarTool, NameLine> mToolNames = new java.util.EnumMap<>(ControlBarTool.class);
    /** The Label a tool's button draws in its cell in place of the glyph, laid out when placed. */
    @NonNull private final java.util.Map<ControlBarTool, android.text.Layout> mToolLabels = new java.util.EnumMap<>(ControlBarTool.class);
    @NonNull final List<RectF> mPinnedCells = new ArrayList<>();
    @NonNull private Set<String> mDotPackages = Collections.emptySet();
    @NonNull private final Runnable mHold = this::fireHold;

    // Home's App deck: placed by place(), drawn by mDeckDrawer.
    @androidx.annotation.VisibleForTesting
    @NonNull final AppDeckLayout.Geometry mDeck = new AppDeckLayout.Geometry();
    /** The status row's items laid by content in the grid, as the top bar lays them. */
    @NonNull private final StatusRun mStatusRun = new StatusRun();
    /** An app carried in from outside is over the deck: a short deck spreads one more cell for it. */
    private boolean mDeckOpenCell;
    /** The bottom row is Home's App deck and tools pill (two rows, on Home, with pinned apps). */
    private boolean mDeckShown;
    @NonNull private final DeckDrawer mDeckDrawer;
    /** The Frequent apps item, beside the pins or without them. */
    @androidx.annotation.VisibleForTesting
    @NonNull final FrequentDeck mFrequent;
    /** The pressed icon is a Frequent app: {@link #mPressIndex} counts that item's icons. */
    private boolean mPressFrequent;
    /** Apps a deck page holds as the Dock card chose (#501); 0 is as many as fit. */
    private int mAppsPerPage;
    @androidx.annotation.VisibleForTesting
    @NonNull final DeckArtFeed mArtFeed;
    /** The app page in front, kept across every way back to Home but a home press. */
    private int mAppPage;
    /** The apps area shows the terminal's app search matches; the pins and the pages wait here. */
    private boolean mSearchShown;
    @NonNull private List<PinnedApp> mBasePinned = Collections.emptyList();
    private int mSavedAppPage;
    private int mSavedRunPage;
    /** The match Enter opens, lit; -1 for none. */
    private int mSearchFocus = -1;
    /**
     * Whether a Dock with no app deck may give its row to the terminal's app search matches: a
     * shell's Dock (Terminal's layout) is in front, where the typed word is the shell's.
     */
    private boolean mMatchesMayGiveWay;
    /** Whether the matches now stand in such a row ({@link #giveWayRow}), its own items set aside. */
    private boolean mSearchGivesWay;
    /** How many pins the apps run of the last placement fitted; 0 until one has been placed. */
    private int mPinFit;
    /** The matches the rail's run holds at once (a rail has no page to turn). */
    private static final int SEARCH_RAIL_CAPACITY = 6;
    /** Where the deck stands now, in pages: mid-swipe or settling it is between two. */
    private float mPagePos;
    /** The first pinned app on the page in front: {@link #mPinnedCells}' index 0. */
    private int mPinnedFirst;
    private float mPageStartX;
    // An app carried over the deck (Trmx's dock): one from Home or the drawer, or a lifted pin.
    @NonNull private final DeckDropModel mDrop = new DeckDropModel();
    /**
     * A pin's press, hold, lift and carry, with the carrying finger, a second one swiping the
     * deck's page meanwhile, and the swallow once the carrying finger lifts first: the one carry's
     * state ({@link com.termux.app.launcher.items.carry.Carry}).
     */
    @NonNull private final com.termux.app.launcher.items.carry.Carry mPinCarry =
        new com.termux.app.launcher.items.carry.Carry();
    private float mTurnDownX;
    private long mTurnDownTime;
    /** The lifted pin (absolute index), hidden in its slot while it is carried; -1 for none. */
    private int mLiftSource = -1;
    /** The carried icon is over the deck now, its gap open. */
    private boolean mDropOver;
    @NonNull private final int[] mDropAt = new int[2];
    @NonNull private final int[] mPlaceAt = new int[2];
    /** Pins picked into Home's carry, by key, and the deck's mask of them by index (grown, never shrunk). */
    @NonNull private final java.util.Set<String> mPickedPins = new java.util.HashSet<>();
    @NonNull private boolean[] mPickedMask = new boolean[0];
    /**
     * Each pin's shift around the gap, in px, two numbers a pin (across at 2i, down to another row
     * at 2i+1): now, and the slide's ends. Grown, never shrunk.
     */
    @NonNull private float[] mShift = new float[0];
    @NonNull private float[] mShiftFrom = new float[0];
    @NonNull private float[] mShiftTo = new float[0];
    @Nullable private ValueAnimator mShiftAnimator;
    /** A pin put on the deck from the App menu, growing into its slot; see {@link DeckArrival}. */
    @NonNull private final DeckArrival mArrival = new DeckArrival();
    @Nullable private ValueAnimator mArrivalAnimator;
    /** The arrival's frame: each pin's offset (across at 2i, down at 2i+1), the new pin's scale and alpha. */
    @NonNull private float[] mArrivalOffsets = new float[0];
    private float mArrivalScale = 1f;
    private float mArrivalAlpha = 1f;
    /** How long the arrival waits for a page turn to bring the new pin's page in front, ms. */
    private long mArrivalDelayMs;
    /** Which end of the deck the carried icon rests at (-1, +1) or 0, and where, in px. */
    private int mEdgeDir;
    private float mEdgeX;
    @NonNull private final Runnable mEdgeTurn = this::turnCarriedPage;
    @NonNull private final Runnable mPartTick = this::partTick;
    /**
     * The pinned apps' run where there is no deck (one row over the keyboard, the rail): with more
     * pins than fit, its last cell turns to the next apps ({@link #mRunMore}), a page at a time.
     */
    private int mRunPage;
    private int mRunPages = 1;
    @NonNull private final RectF mRunMore = new RectF();
    @Nullable private Drawable mRunMoreIcon;
    /** The app pressed (absolute index), or -1, and its scale now. */
    private int mPressIndex = -1;
    private float mPressScale = 1f;
    private float mPressFrom = 1f;
    private float mPressTo = 1f;
    private float mPageFrom;
    @Nullable private ValueAnimator mPressAnimator;
    @Nullable private ValueAnimator mPageAnimator;
    @NonNull private final PageLineLight mPageLineLight = new PageLineLight(this);
    @NonNull private final PathInterpolator mEase = new PathInterpolator(0.2f, 0.8f, 0.2f, 1f);
    /** An app page settling after a swipe: emphasized decelerate (board "Motion", #485). */
    @NonNull private final PathInterpolator mPageEase = new PathInterpolator(
        CubicCurve.EMPHASIZED_DECELERATE.x1(), CubicCurve.EMPHASIZED_DECELERATE.y1(),
        CubicCurve.EMPHASIZED_DECELERATE.x2(), CubicCurve.EMPHASIZED_DECELERATE.y2());
    /** Home's pages pill's accent thumb (#485): it travels to the page in front. */
    @NonNull private final PillThumb mPillThumb = new PillThumb();
    /** Reflections drawn: off under battery saver and the system's contrast asks. */
    private boolean mReflections = true;
    @NonNull private final BuiltinWidgetGlass.SystemWatch mSystemWatch;
    @NonNull private final DeckDrawer.Source mDeckSource = new DeckDrawer.Source() {
        @Override public int appCount() {
            return mPinned.size();
        }

        @NonNull @Override public PinnedApp app(int index) {
            return mPinned.get(index);
        }

        @Nullable @Override public AppDeckArt art(int index) {
            return mArtFeed.art(index);
        }

        @Nullable @Override public android.graphics.Bitmap shadow() {
            return mArtFeed.shadow();
        }

        @Nullable @Override public AppDeckBead bead() {
            return mArtFeed.bead();
        }

        @Override public boolean dot(int index) {
            return NotificationDots.shows(true, mPinned.get(index).packageName, mDotPackages);
        }

        @Override public boolean reflections() {
            return mPinnedLook.drawsReflection(mReflections);
        }
    };

    /** The Pinned apps item's Reflection and Background switches of the layout in front. */
    @NonNull private com.termux.app.controlbar.dock.PinnedLook mPinnedLook =
        com.termux.app.controlbar.dock.PinnedLook.DEFAULT;

    /**
     * The layout in front's switches for the Pinned apps item. Placed again when they change: what
     * is off leaves its room to the icons ({@link AppDeckLayout.Geometry#container}).
     */
    void setPinnedLook(@NonNull com.termux.app.controlbar.dock.PinnedLook look) {
        if (look.equals(mPinnedLook)) return;
        mPinnedLook = look;
        mDeck.container = look.outline();
        mDeck.reflection = look.reflection();
        mFrequent.setReflections(look.drawsReflection(mReflections));
        place();
        mDeckDrawer.invalidateContent();
        mFrequent.invalidateContent();
        invalidate();
    }

    /** What a tap on the Text size item runs. */
    static final String MODEL_ACTION = com.termux.launcherctl.LauncherToolRegistry.TOOL_ASSISTANT_MODEL;
    private static final String TEXT_SIZE_ACTION = com.termux.app.controlbar.dock.DockLayoutText.TEXT_SIZE_ACTION;

    // ---- the Workspaces reel: the place block alone in the Dock (WorkspaceReelGeometry) ----------

    @androidx.annotation.VisibleForTesting
    @NonNull final WorkspaceReelDrawer mReelDrawer;
    @NonNull private final WorkspaceReelMotion mReel = new WorkspaceReelMotion();
    /** Whether the Place block was placed as the reel this pass; the badge's rectangle is then its rectangle. */
    private boolean mReelOn;
    /** Whether the last pass placed it too: a reel that has just appeared stands at its place, no travel. */
    private boolean mReelSeen;
    /** The level the reel last followed the launcher to. */
    private int mReelFrontLevel;
    /** The press that began on the reel, the finger's first position, and the station it went down on. */
    private boolean mReelTouch;
    private boolean mReelDragged;
    private float mReelDownX;
    private float mReelDownY;
    private int mReelDownStation = -1;
    /** The time of the settle's last drawn frame (-1 before the first): the draw advances the reel by it. */
    private long mReelLastMs = -1L;
    @NonNull private final RectF mReelBlock = new RectF();
    /** The carried mark's pane, and the mark it stands at now; -1 while nothing is carried. */
    private long mCarried = -1L;
    private int mCarriedIndex = -1;
    /** The last mark a reorder was asked onto, so a refused one is not asked again on every move. */
    private int mReorderAsked = -1;

    public ControlBarView(@NonNull Context context, @NonNull Listener listener) {
        this(context, listener, false);
    }

    /**
     * A view for the top spot: the Dock's own drawing and touch for one row, the top row (fed as a
     * layout of its own, {@code StatusItems.topAsDock}), in a card under Android's
     * status bar. No deck pages, no morph, no fold row; it wears the Dock's glass ({@link TopSpot}).
     */
    @NonNull
    static ControlBarView topSpot(@NonNull Context context, @NonNull Listener listener) {
        return new ControlBarView(context, listener, true);
    }

    private ControlBarView(@NonNull Context context, @NonNull Listener listener, boolean topSpot) {
        super(context);
        mBeforeDraw.setOn(true);
        mListener = listener;
        mTopSpot = topSpot ? new TopSpot(this, this::topCornerPx, this::setTopInsetPx) : null;
        if (mTopSpot != null) mTopSpot.setGapSink(this::setCameraGap);
        mKit = new BarDrawKit(getResources().getDisplayMetrics().density);
        mRestInk = mKit.ownInk;
        mTouchSlop = ViewConfiguration.get(context).getScaledTouchSlop();
        mSlide = new MarkSlide(mTouchSlop);
        mKit.text.setTextAlign(Paint.Align.LEFT);
        mKit.fontScale = getResources().getConfiguration().fontScale;
        mKit.text.setTypeface(mKit.labelFace);
        mKit.text.setTextSize(mKit.sp(BarType.LABEL_SP));
        for (ControlBarTool tool : ControlBarTool.values()) {
            int glyph = toolGlyphRes(tool);
            if (glyph != 0) mToolIcons.put(tool, icon(glyph));
        }
        mNavGlyph = new NavigationGlyph(mNavMotion, mKit.density);
        mCues = new DockCues(context, new CueStage());
        mToolIcons.put(ControlBarTool.NAVIGATION, mCues.wear(DockModes.Mode.NAVIGATION, mNavGlyph, mNavGlyph));
        Drawable mouse = icon(toolGlyphRes(ControlBarTool.MOUSE_MODE));
        mToolIcons.put(ControlBarTool.MOUSE_MODE, mCues.wear(DockModes.Mode.TRACKPAD, mouse, mouse));
        mCues.wear(DockModes.Mode.FIT_PANES, icon(R.drawable.ic_dk_window_fit), icon(R.drawable.ic_dk_window_fit_off));
        mCues.wear(DockModes.Mode.AUTO_TILE, icon(R.drawable.ic_dk_auto_tile_on), icon(R.drawable.ic_dk_auto_tile_off));
        mRunMoreIcon = icon(R.drawable.ic_editor_chevron_right);
        mKindIcons.put(PaneKind.SHELL, icon(R.drawable.ic_ms_terminal));
        mKindIcons.put(PaneKind.LINUX_APP, icon(R.drawable.ic_distro_linux));
        mKindIcons.put(PaneKind.DISPLAY, icon(R.drawable.ic_ms_desktop_windows));
        mKindIcons.put(PaneKind.ASSISTANT, icon(R.drawable.ic_rl_assistant));
        mReadingIcons.put(ReadingKind.CPU, icon(R.drawable.ic_ms_speed));
        mReadingIcons.put(ReadingKind.RAM, icon(R.drawable.ic_ms_memory));
        mReadingIcons.put(ReadingKind.BATTERY, icon(R.drawable.ic_ms_battery_full));
        mReadingIcons.put(ReadingKind.WEATHER, icon(R.drawable.ic_reading_cloud));
        mReadingIcons.put(ReadingKind.MEDIA, icon(R.drawable.ic_ms_music_note));
        mTools = new ToolDrawer(mKit, mToolIcons, mToolCells, mToolOrder, mToolLabels, mPinnedCells);
        mTools.setNames(mToolNames);
        mTools.setPlates(mButtonPills);
        mButtonDrawer = new DockButtonDrawer(context, mKit, mTools, mToolIcons);
        mTurnDrawer = new DockButtonDrawer(context, mKit, mTools, mToolIcons);
        mButtonDrawer.setCues(mCues);
        mTurnDrawer.setCues(mCues);
        mAssistantSign = new AssistantMark(mKit, new BarSign(this, "AssistantMark", listener::assistantSign));
        mMarks = new MarkDrawer(mKit, mKindIcons, mTools, mPillThumb, mAssistantSign);
        mPips = new WindowPipDrawer(mKit, mKindIcons, mTools);
        mCapsule = new WorkspaceCapsuleDrawer(mKit, mPips);
        mFoldRow = new FoldTabRowView(context, mKit, mKindIcons, mTools, new FoldTabRowView.Listener() {
            @Override public void onTab(long paneId) {
                mListener.onFoldTab(paneId);
            }

            @Override public void onMore() {
                if (mOverviewTap) mListener.onOverviewAsked();
            }
        }, () -> {
            if (mFoldPillsMoved != null) mFoldPillsMoved.run();
        });
        mFoldRow.addOnLayoutChangeListener((v, l, t, r, b, ol, ot, or, ob) -> standFoldRow());
        mPlace = new PlaceDrawer(context, mKit, mBadge, icon(R.drawable.ic_ms_home), mKindIcons, mTools);
        mReelDrawer = new WorkspaceReelDrawer(mKit);
        mReadingDrawer = new ReadingDrawer(mKit, mReadingIcons, mTools,
            icon(R.drawable.ic_reading_cpu_outline), icon(R.drawable.ic_reading_cpu_body),
            icon(R.drawable.ic_reading_ram_outline), icon(R.drawable.ic_reading_ram_body),
            icon(R.drawable.ic_reading_battery_outline), icon(R.drawable.ic_reading_battery_body),
            icon(R.drawable.ic_reading_battery_bolt));
        mPlayer = new MediaTitleItem(this, mKit, mReadingDrawer::drawRoundCover);
        mReadingDrawer.setSkyDrawable(new com.termux.app.statusbar.WeatherIconDrawable(context));
        mReadingDrawer.setItemArt(icon(R.drawable.ic_rl_bell), icon(R.drawable.ic_dk_font_size_toggle),
            icon(R.drawable.ic_ms_speed));
        mModelDrawer = new DockModelDrawer(mKit, mTools, icon(R.drawable.ic_assistant_chevron));
        mReadingDrawer.setModelArt(mModelDrawer, icon(R.drawable.ic_ms_smart_toy));
        mAssistantDrawer = new DockAssistantDrawer(mKit, this, mTools, new DockAssistantDrawer.Art(icon(R.drawable.ic_assistant_mic),
            icon(R.drawable.ic_assistant_stop), icon(R.drawable.ic_assistant_up), icon(R.drawable.ic_assistant_chats), icon(R.drawable.ic_symbol_folder)),
            mModelDrawer, listener::assistantSerif, listener::assistantSign);
        mReadingDrawer.setNoWeatherWords(context.getString(R.string.bw_feeds_weather_empty));
        mReadingDrawer.setItemNames(context.getString(R.string.dock_item_cpu), context.getString(R.string.dock_item_memory),
            context.getString(R.string.dock_item_gpu), context.getString(R.string.dock_item_battery));
        mReadingDrawer.setMediaArt(icon(R.drawable.ic_rl_play), icon(R.drawable.ic_rl_pause),
            icon(R.drawable.ic_rl_skip_previous), icon(R.drawable.ic_rl_skip_next));
        mDeckDrawer = new DeckDrawer(mKit);
        mFrequent = new FrequentDeck(context, mKit, () -> {
            invalidate();
            picturesMoved();
        });
        mArtFeed = new DeckArtFeed(context, mKit.density, () -> {
            mDeckDrawer.invalidateContent();
            invalidate();
            picturesMoved();
        });
        // App buttons' icons load their misses on the pinned apps' art thread.
        final DeckArtFeed artFeed = mArtFeed;
        mButtonArt = new DockButtonArt(context.getResources(), artFeed::execute, mMainHandler::post, () -> {
            if (!mButtonItems.isEmpty()) invalidate();
        });
        mSystemWatch = new BuiltinWidgetGlass.SystemWatch(context, this::readSystemAsks);
        setContentDescription(context.getString(R.string.control_bar_description));
        mAccess = new Access();
        ViewCompat.setAccessibilityDelegate(this, mAccess);
        // A screen reader's long press on the bar itself; touch holds are fireHold's. No long-click
        // listener: a long-clickable view takes a keyboard's Enter and Space from what is over it.
        ViewCompat.replaceAccessibilityAction(this,
            AccessibilityNodeInfoCompat.AccessibilityActionCompat.ACTION_LONG_CLICK,
            context.getString(R.string.overview_title), (v, arguments) -> {
                if (!mOverviewTap) return false;
                mListener.onOverviewAsked();
                return true;
            });
        // The helper makes the bar focusable: Android's own highlight would grey the whole of it.
        setDefaultFocusHighlightEnabled(false);
        setClipToOutline(true);
        setOutlineProvider(new ViewOutlineProvider() {
            @Override public void getOutline(View view, Outline outline) {
                if (mTopSpot != null) {
                    // The top spot wears Global's Corners, half its height at most; Docked, its
                    // top runs square behind Android's status bar.
                    if (mFlush == ControlBarPlacement.FlushEdge.NONE && !mLineBelowLeft && !mLineBelowRight) {
                        outline.setRoundRect(0, 0, view.getWidth(), view.getHeight(), topCornerPx());
                    } else if (mLineBelowLeft && mLineBelowRight && mLineBelowPx < topCornerPx()
                            && JoinedCorner.CUTS) {
                        // The line draws in shorter than the corner, which rounds into the spot again.
                        float corner = topCornerPx();
                        JoinedCorner.cardPart(mOutlinePath, mJoinedRoom, view.getWidth(), 0f, view.getHeight(),
                            mFlush == ControlBarPlacement.FlushEdge.NONE ? 0f : -2f * corner,
                            view.getHeight() + mLineBelowPx, corner);
                        outline.setPath(mOutlinePath);
                    } else {
                        float[] radii = mOutlineRadii;
                        java.util.Arrays.fill(radii, topCornerPx());
                        mFlush.squareIn(radii);
                        // A bare window's title line is joined under it: the two meet square, on
                        // each side the line runs to (it ends beside a rail).
                        if (mLineBelowRight) radii[4] = radii[5] = 0f;
                        if (mLineBelowLeft) radii[6] = radii[7] = 0f;
                        mOutlinePath.reset();
                        mOutlinePath.addRoundRect(0, 0, view.getWidth(), view.getHeight(), radii,
                            android.graphics.Path.Direction.CW);
                        outline.setConvexPath(mOutlinePath);
                    }
                    return;
                }
                // The morph's outline (ControlBarMorph), bottom-anchored inside the bounds: the
                // glass is laid at the bounds and this clip is all that moves on a morph's frame.
                float height = outlineHeightPx();
                ControlBarMorph.outline(mOutlineRect, view.getWidth(), view.getHeight(), height);
                // On the board the top row stands apart: the card starts under the room between.
                // A top row that holds something needs a clip of two shapes, which Android cuts
                // from 13 on; before, the card runs up over the top row and the room between.
                boolean apart = mStaged && cardStandsApart();
                boolean twoShapes = apart && mApartTopHolds;
                if (apart) {
                    mOutlineRect[1] = Math.max(mOutlineRect[1], contentTopPx() + mApartDockTop);
                }
                float drawn = mOutlineRect[3] - mOutlineRect[1];
                float top = ControlBarMorph.topCornerPx(mCornerPx, drawn);
                // Docked on the bottom edge, the card runs on under Android's navigation to the
                // screen's edge wherever nothing else is drawn there (ControlBarPlacement#footPx).
                if (mFlush == ControlBarPlacement.FlushEdge.BOTTOM) mOutlineRect[3] += mFootPx;
                // A rail's runs on under the camera beside it, its buttons clear (sideFootPx).
                else if (mFlush == ControlBarPlacement.FlushEdge.LEFT) mOutlineRect[0] -= mFootPx;
                else if (mFlush == ControlBarPlacement.FlushEdge.RIGHT) mOutlineRect[2] += mFootPx;
                if (twoShapes) {
                    // A top row that holds something wears the top bar's capsule, the card its own
                    // corners; the room between them is clear.
                    float[] radii = mApartRadii;
                    java.util.Arrays.fill(radii, top);
                    mFlush.squareIn(radii);
                    mOutlinePath.reset();
                    mOutlinePath.addRoundRect(mOutlineRect[0], mOutlineRect[1], mOutlineRect[2],
                        mOutlineRect[3], radii, android.graphics.Path.Direction.CW);
                    float capsuleTop = contentTopPx() + mApartTop.top;
                    float capsuleBottom = contentTopPx() + mApartTop.bottom;
                    // Over several lines its ends follow the items on the first and the last one.
                    float half = (capsuleBottom - capsuleTop) / 2f / mApartTopLines;
                    mOutlinePath.addRoundRect(mApartTop.left, capsuleTop, mApartTop.right, capsuleBottom,
                        half, half, android.graphics.Path.Direction.CW);
                    outline.setPath(mOutlinePath);
                    return;
                }
                if (mLineAbove && mLineAbovePx < top && JoinedCorner.CUTS) {
                    // The line on it draws in shorter than the corner, which rounds into the Dock again.
                    JoinedCorner.cardPart(mOutlinePath, mJoinedRoom, view.getWidth(), mOutlineRect[1], mOutlineRect[3],
                        mOutlineRect[1] - mLineAbovePx,
                        mOutlineRect[3] + (mFlush == ControlBarPlacement.FlushEdge.BOTTOM ? 2f * top : 0f), top);
                    outline.setPath(mOutlinePath);
                    return;
                }
                if (mFlush != ControlBarPlacement.FlushEdge.NONE || mLineAbove) {
                    // Flush on a screen edge (Docked): the corners there are square, the rest round;
                    // a bare window's title line on its top squares that too.
                    float[] radii = mOutlineRadii;
                    java.util.Arrays.fill(radii, top);
                    mFlush.squareIn(radii);
                    if (mLineAbove) ControlBarPlacement.FlushEdge.TOP.squareIn(radii);
                    mOutlinePath.reset();
                    mOutlinePath.addRoundRect(mOutlineRect[0], mOutlineRect[1], mOutlineRect[2],
                        mOutlineRect[3], radii, android.graphics.Path.Direction.CW);
                    outline.setConvexPath(mOutlinePath);
                } else {
                    outline.setRoundRect(Math.round(mOutlineRect[0]), Math.round(mOutlineRect[1]),
                        Math.round(mOutlineRect[2]), Math.round(mOutlineRect[3]), top);
                }
            }
        });
        // An app carried out of the drawer is Home's; the bar passes its points on (DeckDragRelay).
        setOnDragListener(new DeckDragRelay());
    }

    /** The glyph each tool is drawn with, 0 for a tool drawn without one (the pinned apps). */
    @DrawableRes
    static int toolGlyphRes(@NonNull ControlBarTool tool) {
        switch (tool) {
            case DRAWER: return R.drawable.ic_ms_apps;
            case KEYBOARD: return R.drawable.ic_ms_keyboard;
            case SPLIT: return R.drawable.ic_ms_splitscreen;
            case NEW_TERMINAL: return R.drawable.ic_assistant_add;
            case WINDOW_MENU: return R.drawable.ic_ms_more_horiz;
            case MOUSE_MODE: return R.drawable.ic_ms_mouse;
            // Navigation draws itself ({@link NavigationGlyph}).
            case SEARCH: return R.drawable.ic_ms_search;
            default: return 0;
        }
    }

    @Nullable
    private Drawable icon(@DrawableRes int id) {
        Drawable drawable = ContextCompat.getDrawable(getContext(), id);
        return drawable == null ? null : drawable.mutate();
    }

    // ---- what the controller sets ----------------------------------------------------------------

    /** Where a pane's own icon comes from: a Linux app's, white on clear for tinting; null for its kind's glyph. */
    public interface PaneIcons {
        @Nullable android.graphics.Bitmap icon(long paneId);
    }

    @Nullable private PaneIcons mPaneIconSource;

    /** Where the window marks get a pane's own icon (a Linux app's) for a window of one pane. */
    public void setPaneIcons(@Nullable PaneIcons source) {
        mPaneIconSource = source;
        paneIconsChanged();
    }

    /** A pane's icon may have resolved or changed: the marks wear what the source now answers. */
    public void paneIconsChanged() {
        if (resolvePaneIcons()) invalidate();
    }

    /**
     * Each shown Workspace mark's own icon, read from the source as the rows or the icons change,
     * never per frame; a wrapper is kept while its pixels stay the same, so an unchanged answer
     * draws nothing new. Returns whether any icon changed.
     */
    private boolean resolvePaneIcons() {
        ControlBarRows rows = mRows;
        PaneIcons source = mPaneIconSource;
        if (rows == null || rows.home || source == null) {
            return mPips.setPaneIcons(java.util.Collections.<Long, Drawable>emptyMap());
        }
        java.util.Map<Long, Drawable> was = mPips.paneIcons();
        java.util.Map<Long, Drawable> icons = new java.util.HashMap<>();
        for (ControlBarRows.Mark mark : rows.marks) {
            if (mark.kind == null || mark.kind == com.termux.app.tiling.PaneKind.SHELL) continue;
            android.graphics.Bitmap bitmap = source.icon(mark.target);
            if (bitmap == null) continue;
            Drawable kept = was.get(mark.target);
            icons.put(mark.target, kept instanceof android.graphics.drawable.BitmapDrawable
                && ((android.graphics.drawable.BitmapDrawable) kept).getBitmap() == bitmap ? kept
                : new android.graphics.drawable.BitmapDrawable(getResources(), bitmap));
        }
        return mPips.setPaneIcons(icons.isEmpty() ? java.util.Collections.<Long, Drawable>emptyMap() : icons);
    }

    /** The rows to show; nothing happens when they are the ones shown. */
    public void setRows(@NonNull ControlBarRows rows) {
        if (rows.equals(mRows)) return;
        // Home and a Workspace are two states: the parts fade over the morph between them.
        boolean placeChanged = mRows == null || mRows.home != rows.home;
        if (placeChanged) beginPlaceMove();
        moveThumb(mRows, rows);
        moveWindowThumb(mRows, rows);
        mRows = rows;
        resolvePaneIcons();
        mKit.form = placedForm(mForm);
        scaleKit();
        if (placeChanged) retargetMorph(true);
        place();
        invalidate();
        syncFoldRow();
    }

    @Nullable
    ControlBarRows rows() {
        return mRows;
    }

    /** The places the reel lists changed with the rows unchanged (Home in front): the bar places them again. */
    void placesChanged() {
        if (mRows == null) return;
        place();
        invalidate();
    }

    /**
     * Home's page in front changed in the same pill: its thumb travels there on the emphasized
     * curve, or cross-fades with animation off or reduced motion (#485). A new pill (Home came,
     * a page or the AI page came or went) or a bar not on screen stands it there at once.
     */
    private void moveThumb(@Nullable ControlBarRows before, @NonNull ControlBarRows after) {
        int lit = after.home ? after.litIndex() : -1;
        boolean samePill = before != null && before.home && after.home
            && before.marks.size() == after.marks.size()
            && before.homePageMarks() == after.homePageMarks();
        // The page in front changed: a row of numbers a finger scrolled goes back to it.
        boolean moved = lit != mPillThumb.lit();
        if (!samePill || mThumbLandsAtOnce || com.termux.app.window.AtOnce.on() || !isAttachedToWindow() || getHeight() <= 0) {
            mPillThumb.snap(lit);
            if (moved || !samePill) mPageScroll.follow();
            return;
        }
        Context context = getContext();
        boolean fade = PillThumb.fades(com.termux.app.AnimationSpeed.isOff(context),
            ReducedMotion.isEnabled(context) || !ValueAnimator.areAnimatorsEnabled());
        long duration = PillThumb.durationMs(fade, com.termux.app.AnimationSpeed.multiplier(context));
        long now = android.view.animation.AnimationUtils.currentAnimationTimeMillis();
        if (moved) mPageScroll.follow(stripScrollPx(now), now, fade ? 0L : duration);
        if (mPillThumb.retarget(lit, now, fade, duration)) postInvalidateOnAnimation();
    }

    /** The accent among a Workspace's window marks: on the focused one, and off it only under a finger or on its way from there. */
    @NonNull private final PillThumb mWindowThumb = new PillThumb();

    /** The window in front changed: the accent goes there from where a finger moving the screen left it, else at once. */
    private void moveWindowThumb(@Nullable ControlBarRows before, @NonNull ControlBarRows after) {
        int lit = after.home ? -1 : after.litIndex();
        boolean same = before != null && !before.home && !after.home && before.workspaceNumber == after.workspaceNumber
            && before.marks.size() == after.marks.size();
        long now = android.view.animation.AnimationUtils.currentAnimationTimeMillis();
        if (!same || !mWindowThumb.leaning() && !mWindowThumb.movingAt(now)) {
            mWindowThumb.snap(lit);
            return;
        }
        boolean fade = thumbFades();
        if (fade) mWindowThumb.snap(lit);
        else mWindowThumb.retarget(lit, now, false, thumbMs(false));
        postInvalidateOnAnimation();
    }

    private boolean thumbFades() {
        return PillThumb.fades(com.termux.app.AnimationSpeed.isOff(getContext()),
            ReducedMotion.isEnabled(getContext()) || !ValueAnimator.areAnimatorsEnabled());
    }

    private long thumbMs(boolean fade) {
        return PillThumb.durationMs(fade, com.termux.app.AnimationSpeed.multiplier(getContext()));
    }

    /**
     * The screen under a finger stands {@code slots} of the way to the next place or window: the
     * highlight among the marks goes with it, the Workspaces reel up and down, the pips sideways.
     */
    private void leanMarks(boolean sideways, float slots) {
        removeCallbacks(mMarksSettle);
        ControlBarRows rows = mRows;
        if (rows == null) return;
        if (!sideways) {
            if (!mReelOn || mReelTouch) return;
            mReel.lean(slots);
            invalidateReel();
            return;
        }
        if (rows.home) {
            long now = android.view.animation.AnimationUtils.currentAnimationTimeMillis();
            mPageScroll.follow(stripScrollPx(now), now, thumbFades() ? 0L : thumbMs(false));
        }
        (rows.home ? mPillThumb : mWindowThumb).lean(slots);
        invalidateMarks(false);
    }

    // ---- Home's page numbers, when they are longer than their room (PageRowScroll) ----------------

    @NonNull private final PageRowScroll mPageScroll = new PageRowScroll();
    /** A side Dock's own scroll, for when it is too short for its buttons. */
    @NonNull private final RailScroll mRail = new RailScroll(this, this::railMoved,
        () -> AtOnce.post(this, this::tellRailMoved));

    /** The rail's content moved: the letters' view stands over its cells, so it goes along. */
    private void railMoved() {
        placeAz();
    }

    /** A screen reader is told the new places. */
    private void tellRailMoved() {
        mAccess.invalidateRoot();
    }

    /** Whether this is a side Dock with more in it than it has room for. */
    boolean railScrolls() {
        return mRail.scrolls();
    }

    /** Whether the finger on the numbers scrolls them, so its lift taps none; where it last was along them. */
    private boolean mPagesDragged;
    private float mPagesDragAt;
    /** The finger that has the numbers: another on the Dock does not move them. */
    private int mPagesPointer;
    private boolean mPagesRail;
    @Nullable private android.view.VelocityTracker mPagesVelocity;

    /**
     * Home's {@code count} page numbers, each {@code cell} long. Where they do not fit they are never
     * pressed under {@code least}: as many as fit share the room and the row scrolls to the others.
     */
    @NonNull
    private MarkStrip pagesStrip(int count, float cell, float least, float gap) {
        // Turned on its side, the row starts from the page in front again.
        if (mPagesRail != mStripRail) mPageScroll.follow();
        mPagesRail = mStripRail;
        int shown = count;
        if (WindowPips.packedPx(count, cell, gap) > mStripRoom) {
            shown = PageRowScroll.fits(count, least, gap, mStripRoom);
            cell = PageRowScroll.cellPx(shown, gap, mStripRoom);
        }
        mPageScroll.fit(count, shown, cell + gap);
        return new MarkStrip(count, cell, gap, Math.max(mStripRoom, WindowPips.packedPx(count, cell, gap)));
    }

    /** How much of the strip shows, from {@link #mStripStart}: all of it, or its room where Home's numbers scroll. */
    private float stripShownPx() {
        return mPageScroll.scrolls() ? Math.min(mStrip.packedLength(), mStripRoom) : mStrip.packedLength();
    }

    /** How far the strip is scrolled at {@code now}, px; 0 for window marks and for page numbers that fit. */
    private float stripScrollPx(long now) {
        if (!mPageScroll.scrolls() || mStrip.count() == 0) return 0f;
        return mPageScroll.at(mPillThumb.slotAt(now), now);
    }

    private float stripScrollPx() {
        return stripScrollPx(android.view.animation.AnimationUtils.currentAnimationTimeMillis());
    }

    /** A finger landed on numbers that scroll: one that catches them gliding stops them and is no tap. */
    private void beginPagesDrag(@NonNull MotionEvent event) {
        long now = android.view.animation.AnimationUtils.currentAnimationTimeMillis();
        mPagesDragged = mPageScroll.glidingAt(now);
        if (mPagesDragged) mPageScroll.hold(stripScrollPx(now));
        mPagesPointer = event.getPointerId(0);
        mPagesDragAt = mStripRail ? event.getY() : event.getX();
        if (mPagesVelocity == null) mPagesVelocity = android.view.VelocityTracker.obtain();
        else mPagesVelocity.clear();
        mPagesVelocity.addMovement(event);
    }

    /** It moved: past the slop the numbers go along with it. */
    private void dragPages(@NonNull MotionEvent event) {
        if (mPagesVelocity != null) mPagesVelocity.addMovement(event);
        int finger = event.findPointerIndex(mPagesPointer);
        if (finger < 0) return;
        float at = mStripRail ? event.getY(finger) : event.getX(finger);
        float moved = at - mPagesDragAt;
        if (!mPagesDragged) {
            if (Math.abs(moved) <= mTouchSlop) return;
            mPagesDragged = true;
            mSlide.cancel();
            if (getParent() != null) getParent().requestDisallowInterceptTouchEvent(true);
            mPageScroll.hold(stripScrollPx());
            // The slop is not made up for, so the numbers do not jump under the finger.
            moved -= Math.signum(moved) * mTouchSlop;
        }
        mPagesDragAt = at;
        mPageScroll.dragBy(-moved);
        invalidateMarks(true);
    }

    /** The finger that scrolled them lifted: a flick carries them on. */
    private void releasePages(@NonNull MotionEvent event) {
        float speed = 0f;
        if (mPagesVelocity != null) {
            ViewConfiguration touch = ViewConfiguration.get(getContext());
            mPagesVelocity.addMovement(event);
            mPagesVelocity.computeCurrentVelocity(1000, touch.getScaledMaximumFlingVelocity());
            speed = mStripRail ? mPagesVelocity.getYVelocity(mPagesPointer) : mPagesVelocity.getXVelocity(mPagesPointer);
            if (Math.abs(speed) < touch.getScaledMinimumFlingVelocity()) speed = 0f;
        }
        endPagesDrag(speed);
    }

    /** The finger is off the numbers at {@code speed}, px a second along them; those it scrolled come to rest. */
    private void endPagesDrag(float speed) {
        if (mPagesDragged) {
            mPageScroll.release(-speed, android.view.animation.AnimationUtils.currentAnimationTimeMillis());
            invalidateMarks(true);
            returnPagesLater();
        }
        mPagesDragged = false;
        if (mPagesVelocity == null) return;
        mPagesVelocity.recycle();
        mPagesVelocity = null;
    }

    /** How long numbers a finger scrolled stay there untouched: the page in front may be out of view, ms. */
    static final long PAGES_RETURN_MS = 5000L;

    @NonNull private final Runnable mPagesReturn = this::returnPages;

    private void returnPagesLater() {
        removeCallbacks(mPagesReturn);
        postDelayed(mPagesReturn, PAGES_RETURN_MS);
    }

    /** Brings the numbers back to the page in front, but not from under a finger or a screen reader. */
    private void returnPages() {
        if (mFinger.has(DockFinger.On.MARKS) || scrollingPageNumber(mAccess.getAccessibilityFocusedVirtualViewId())) {
            returnPagesLater();
            return;
        }
        long now = android.view.animation.AnimationUtils.currentAnimationTimeMillis();
        mPageScroll.follow(stripScrollPx(now), now, thumbFades() ? 0L : thumbMs(false));
        invalidateMarks(true);
    }

    /** Whether node {@code id} is one of Home's page numbers while they scroll. */
    private boolean scrollingPageNumber(int id) {
        return mPageScroll.scrolls() && id >= 0 && id < mStrip.count();
    }

    /** A screen reader came to page number {@code id}, which comes into view, or left it. */
    private void onPageNumberRead(int id, boolean reached) {
        if (!scrollingPageNumber(id)) return;
        if (reached) {
            mPageScroll.show(id, stripScrollPx());
            invalidateMarks(true);
        }
        // From reaching it too: a reader switched off there does not say that it left.
        returnPagesLater();
    }

    /** Where the numbers stood when a screen reader was last told their places, px. */
    private int mPagesTold;

    /** Numbers that came to rest somewhere else have new places for a screen reader. */
    private void tellPagesMoved(float scrollPx) {
        int at = Math.round(scrollPx);
        if (at == mPagesTold) return;
        mPagesTold = at;
        post(mAccess::invalidateRoot);
    }

    /** The finger let go: the new place or window takes the highlight on; where none came, it goes back. */
    private void settleMarks() {
        removeCallbacks(mMarksSettle);
        postDelayed(mMarksSettle, MARKS_SETTLE_MS);
    }

    /** What landed tells the rows within a frame or two; after this the highlight goes back by itself, ms. */
    private static final long MARKS_SETTLE_MS = 48L;

    @NonNull private final Runnable mMarksSettle = () -> {
        long now = android.view.animation.AnimationUtils.currentAnimationTimeMillis();
        boolean fade = thumbFades();
        mPillThumb.settle(now, fade, thumbMs(fade));
        mWindowThumb.settle(now, fade, thumbMs(fade));
        invalidateMarks(false);
        if (!mReelOn || mReelTouch || !mReel.dragging()) return;
        mReel.cancel(reelFrontStation());
        if (!reelMayTravel()) mReel.snap();
        invalidateReel();
    };

    /** Repaints the strip of marks and nothing else. */
    private void invalidateMarks(boolean onAnimation) {
        if (mStrip.count() == 0) return;
        float to = mStripStart + stripShownPx();
        if (mStripRail) mMarksPart.set(mStripBandFrom, mStripStart, mStripBandTo, to);
        else mMarksPart.set(mStripStart, mStripBandFrom, to, mStripBandTo);
        invalidatePart(mMarksPart, onAnimation);
    }

    @NonNull private final RectF mMarksPart = new RectF();

    /** Whether a pip change lands at once: the page it follows does not travel. */
    private boolean mThumbLandsAtOnce;

    /**
     * Whether Home's page changes without travelling until this is called again: a home press the
     * system animates lands the wall at once (ADR 0056), and the thumb lands with it rather than
     * glide after a page that has already cut (pong 12-19).
     */
    void setThumbLandsAtOnce(boolean atOnce) {
        mThumbLandsAtOnce = atOnce;
    }

    /** Home's pill thumb, for tests. */
    @NonNull
    PillThumb pillThumb() {
        return mPillThumb;
    }

    /** The bar's shape; nothing happens when it is the one shown. */
    public void setForm(@NonNull ControlBarForm form) {
        if (form == mForm) return;
        ControlBarForm placed = placedForm(form);
        // Home's two rows and its one row on the keyboard are one placement: the top row folds
        // away over the keyboard's reveal (ControlBarFold), so nothing is recorded to fade.
        // The form that follows a place change (a Workspace is one row) is part of that move: its
        // leaving parts stay the ones recorded as it began.
        if (placed != mKit.form && (form.isRail()
                || !placeMoving(android.view.animation.AnimationUtils.currentAnimationTimeMillis()))) {
            mPlaceStartMs = -1L;
            snapshotForMorph();
        }
        endRoomMove();
        mForm = form;
        mKit.form = placed;
        scaleKit();
        retargetMorph(true);
        place();
        invalidate();
        syncFoldRow();
    }

    /** The floating pills' row, added to the pages host above the bar. */
    @NonNull
    FoldTabRowView foldRow() {
        return mFoldRow;
    }

    /** The air between the bar and the pills' row or column, px. */
    int foldGapPx() {
        return Math.round(dp(FoldTabRow.GAP_DP));
    }

    /** What the pills take above a row or beside a rail (the column and its gap), px: 0 when none float (Home, no folded tabs). */
    int foldRowPx() {
        return mFoldRowPx;
    }

    /** How far the open palette stands above the row so it clears the folded tabs' pills, px. */
    int paletteClearPx() {
        // Held while the closing palette's outline still stands above the row, so its content
        // never drops onto the pills before the morph ends.
        boolean standing = mPalettePx > 0f || (mMorph != null && outlineHeightPx() > mRoomPx);
        // Beside a rail the palette stands in its own glass, which clears the column by its place
        // (TermuxActivity's bar bounds), not by a lift in the bar's glass.
        return FoldTabRow.paletteClearPx(standing && !mKit.form.isRail(), mFoldRowPx);
    }

    /** Runs when {@link #foldRowPx} changed: what rides above the bar clears the pills. */
    void setFoldRowListener(@Nullable Runnable listener) {
        mFoldRowListener = listener;
    }

    /** Runs when a pill took a new size: its glass is cut for it again. */
    void setFoldPillsListener(@Nullable Runnable listener) {
        mFoldPillsMoved = listener;
    }

    /** Whether the folded tabs float next to the bar now (above a row, beside a rail): a Workspace's, shown. */
    private boolean foldFloats() {
        return mTopSpot == null && mRows != null && mRows.folded() && getVisibility() != GONE;
    }

    /** Whether the capsules stood for a folded Workspace at the last sync. */
    private boolean mFoldRowOn;

    /** Whether the folded tabs stand on this bar's top edge, or beside its rail. */
    boolean foldRowStands() {
        return mFoldRowOn;
    }

    /** The place in front at the last sync and whether it was folded: the capsules' motion reads both ({@link FoldTabRow#motion}). */
    private int mFoldPlace = FoldTabRow.NO_PLACE;
    private boolean mFoldPlaceFolded;

    /** The place in front as {@link FoldTabRow#motion} names it: Home one number, each Workspace its own. */
    private int foldPlace() {
        if (mRows == null) return FoldTabRow.NO_PLACE;
        return mRows.home ? -1 : mRows.workspaceNumber;
    }

    /**
     * The capsules' room a folded Workspace keeps under the bar's form now ({@link FoldTabRow#reserve}):
     * the row's room, or the column's on the rail's side. Asked ahead for a form that is not in front
     * (Home beside a wide screen's rail, its Workspaces over a row), so it takes that form's size.
     */
    @NonNull
    com.termux.app.tiling.KeyboardFold.Reserve foldReserve(boolean rail, boolean railOnLeft) {
        float density = mKit.screenDensity * (rail ? mRailScale : 1f);
        float gap = FoldTabRow.GAP_DP * density;
        return FoldTabRow.reserve(rail, railOnLeft,
            Math.round(FoldTabRow.roomPx(FoldTabRow.heightPx(TOOL_DP * density), gap)),
            Math.round(FoldTabRow.columnRoomPx(FoldTabRow.COLUMN_DP * density, gap)));
    }

    /**
     * Shows the pills' row for the folded tabs, or hides it; tells the layout when its room changed.
     * The capsules arrive when the Workspace in front folds (its first split) and leave when it
     * unfolds, once each ({@link FoldTabRow#motion}); going to another place shows or hides them at
     * once. The Workspaces' room is not theirs to move: a folded Workspace keeps the capsules'
     * reserve whatever is in front ({@link #foldReserve}).
     */
    private void syncFoldRow() {
        if (mFoldRow == null) return;
        boolean on = foldFloats();
        mFoldRowOn = on;
        int place = foldPlace();
        boolean placeFolded = mRows != null && mRows.folded();
        FoldTabRow.Motion motion = FoldTabRow.motion(mFoldPlace, mFoldPlaceFolded, place, placeFolded);
        mFoldPlace = place;
        mFoldPlaceFolded = placeFolded;
        // Hidden behind the drawer (INVISIBLE) the pills stop drawing but keep their room, so the
        // Workspaces' bottom does not move.
        boolean shown = on && getVisibility() == VISIBLE;
        float height = FoldTabRow.heightPx(dp(TOOL_DP));
        float gap = dp(FoldTabRow.GAP_DP);
        boolean column = mKit.form.isRail();
        boolean leaving = !on && motion == FoldTabRow.Motion.LEAVE && mFoldRow.getVisibility() == VISIBLE;
        // Folded again while leaving: the leave is cut short. A running arrival goes on.
        if (on) mFoldRow.stay();
        if (leaving) {
            // The capsules fade out where they stood, then go; their room is given back now.
            mFoldRow.leave(() -> {
                if (mFoldRowOn) return;
                mFoldRow.setTabs(java.util.Collections.<ControlBarFront.FoldTab>emptyList(), height, gap, column);
                mFoldRow.setVisibility(GONE);
            });
        } else if (!mFoldRow.leaving()) {
            mFoldRow.setTabs(on && mRows != null ? mRows.foldTabs
                : java.util.Collections.<ControlBarFront.FoldTab>emptyList(), height, gap, column);
            int visibility = shown ? VISIBLE : on ? INVISIBLE : GONE;
            boolean arriving = on && motion == FoldTabRow.Motion.ARRIVE && visibility == VISIBLE;
            // Hidden at once (another place in front): whatever motion ran ends where it would.
            if (!on) mFoldRow.settle();
            if (mFoldRow.getVisibility() != visibility) mFoldRow.setVisibility(visibility);
            if (arriving) mFoldRow.arrive();
        }
        standFoldRow();
        android.view.ViewGroup.LayoutParams params = mFoldRow.getLayoutParams();
        // A row is as wide as the bar's room and a pill tall; a column is the column's width and as
        // tall as the rail (the layout's rules, ControlBarLayout#syncFoldRowAnchor).
        int wantWidth = column ? Math.round(dp(FoldTabRow.COLUMN_DP)) : android.view.ViewGroup.LayoutParams.MATCH_PARENT;
        int wantHeight = column ? android.view.ViewGroup.LayoutParams.WRAP_CONTENT : Math.round(height);
        if (on && params != null && (params.height != wantHeight || params.width != wantWidth)) {
            params.height = wantHeight;
            params.width = wantWidth;
            mFoldRow.setLayoutParams(params);
        }
        int room = !on ? 0 : column ? Math.round(FoldTabRow.columnRoomPx(dp(FoldTabRow.COLUMN_DP), gap))
            : Math.round(FoldTabRow.roomPx(height, gap));
        if (room == mFoldRowPx) return;
        mFoldRowPx = room;
        if (mPalettePx > 0f) retargetMorph(true);
        if (mFoldRowListener != null) mFoldRowListener.run();
    }

    @Override
    public void setVisibility(int visibility) {
        super.setVisibility(visibility);
        syncFoldRow();
    }

    /** The pills ride with the bar. */
    @Override
    public void setTranslationY(float translationY) {
        super.setTranslationY(translationY);
        standFoldRow();
    }

    /**
     * Stands the folded tabs' row over the bar. Between Home and a Workspace the bar draws its height on its way from the
     * one's to the other's, and is laid out for the new one a frame later: till it is there the row stands on the
     * outline's top, from where the two are laid out now. An open palette, or one that closes, never moves it.
     */
    private void standFoldRow() {
        if (mFoldRow == null) return;
        float y = getTranslationY() + mFoldRowOffPx;
        if (mFoldRow.getHeight() > 0 && !mKit.form.isRail() && !paletteOpen() && !mPaletteLeaves
            && placeMoving(android.view.animation.AnimationUtils.currentAnimationTimeMillis())) {
            y = getBottom() + getTranslationY() - outlineHeightPx() - Math.round(dp(FoldTabRow.GAP_DP)) - mFoldRow.getBottom();
        }
        mFoldRow.setTranslationY(y);
    }

    /** So does their column, with a rail that leaves through its side. */
    @Override
    public void setTranslationX(float translationX) {
        super.setTranslationX(translationX);
        if (mFoldRow != null) mFoldRow.setTranslationX(translationX);
    }

    /** The form the bar is laid out in (its room), as the layout set it. */
    @NonNull
    ControlBarForm form() {
        return mForm;
    }

    /** The form the layout set ({@link #setForm}); {@link BarDrawKit#form} is the one cells are placed in. */
    @NonNull private ControlBarForm mForm = ControlBarForm.TWO_ROWS;

    /**
     * The form the cells are placed in for the layout's {@code form}: on Home a row is always the
     * two rows, the top row folded away while the keyboard is up ({@link ControlBarFold}), so the
     * app row stands at the same place in both; elsewhere the form itself.
     */
    @NonNull
    private ControlBarForm placedForm(@NonNull ControlBarForm form) {
        return mRows != null && mRows.home && !form.isRail() ? ControlBarForm.TWO_ROWS : form;
    }

    /**
     * Whether the form holds the reading slot ({@code bar.reading}): false takes the status
     * readings out of every form. Nothing happens when it is the one set.
     */
    public void setReading(boolean shown) {
        if (shown == mReadingShown) return;
        mReadingShown = shown;
        place();
        invalidate();
    }

    /** The clock's face and words for its larger forms, made with the first face told. */
    @Nullable private DockClockArt mClockArt;

    @androidx.annotation.VisibleForTesting
    @NonNull
    RectF reelRectForTest() {
        return new RectF(mReelDrawer.rect());
    }

    @androidx.annotation.VisibleForTesting
    @NonNull
    ReadingDrawer readingDrawerForTest() {
        return mReadingDrawer;
    }

    @androidx.annotation.VisibleForTesting
    @Nullable
    DockClockArt clockArtForTest() {
        return mClockArt;
    }

    /** The face the clock wears from two lines tall ({@code dock.clock_face}). */
    void setClockFace(@NonNull String face) {
        if (mClockArt == null) {
            mClockArt = new DockClockArt(getContext());
            mClockArt.setInk(mKit.keptInk(mRestInk));
            mReadingDrawer.setClockArt(mClockArt);
        }
        if (mClockArt.face() == com.termux.app.launcher.widget.builtin.ClockFace.fromKey(face)) return;
        mClockArt.setFace(face);
        invalidate();
    }

    void setFahrenheit(boolean fahrenheit) {
        mReadingDrawer.setFahrenheit(fahrenheit);
    }

    /** What the readings' larger forms read: their history and second facts. */
    void setReadingDetails(@Nullable ReadingDetails details) {
        mReadingDrawer.setReadingDetails(details);
        invalidate();
    }

    /** One drawable per coming hour for the three-line weather, made once. */
    @Nullable private com.termux.app.statusbar.WeatherIconDrawable[] mHourSkies;

    /** The weather's extra lines for its larger forms, from each answer. */
    void setDockWeather(@NonNull DockWeather weather) {
        if (mHourSkies == null) {
            mHourSkies = new com.termux.app.statusbar.WeatherIconDrawable[DockWeather.MOST_HOURS];
            for (int i = 0; i < mHourSkies.length; i++) {
                mHourSkies[i] = new com.termux.app.statusbar.WeatherIconDrawable(getContext());
            }
        }
        boolean same = weather.equals(mDockWeather);
        mDockWeather = weather;
        if (!same) mReadingDrawer.setDockWeather(weather, mHourSkies);
        if (!same && mStatusItems.has(com.termux.app.controlbar.dock.DockBlock.WEATHER) || drawsDetails()) invalidate();
    }

    @Nullable private DockWeather mDockWeather;
    /** {@link #readingMoves} as the items were last drawn. */
    private int mDrawnMoves;

    /** Whether an item draws the last minute or a second fact, which move without their number. */
    private boolean drawsDetails() {
        for (int i = 0; i < mStatusItems.count(); i++) {
            StatusItemCells.Cell cell = mStatusItems.get(i);
            DockItemForm.Form form = DockItemForm.of(cell.block, cell.widthDp, cell.lines);
            if (form == DockItemForm.Form.BARS_LINE || form == DockItemForm.Form.READING_DETAIL) return true;
        }
        return false;
    }

    /** How often what this bar's own items draw of the readings has changed ({@link ReadingGlyphs#moves}). */
    private int readingMoves() {
        ReadingGlyphs glyphs = mGlyphs;
        int moves = 0;
        for (int i = 0; glyphs != null && i < mStatusItems.count(); i++) moves += glyphs.moves(mStatusItems.get(i).block);
        return moves;
    }

    /**
     * What the glyph cluster draws changed ({@link ReadingSlot.Sink#onGlyphs}): the status items
     * read it as they draw. Redraws when one of them shows what changed.
     */
    void setReadingGlyphs(@NonNull ReadingGlyphs glyphs) {
        boolean other = glyphs != mGlyphs;
        mGlyphs = glyphs;
        mReadingDrawer.prepareSky(glyphs);
        if (other || readingMoves() != mDrawnMoves || drawsDetails()) invalidate();
        if (mStaged) {
            int known = (glyphs.cpu() >= 0 ? 1 : 0) | (glyphs.ram() >= 0 ? 2 : 0) | (glyphs.battery() >= 0 ? 4 : 0)
                | (glyphs.gpu() >= 0 ? 8 : 0) | (glyphs.media() ? 16 : 0) | (glyphs.sky() != null ? 32 : 0);
            if (known != mKnownGlyphs) picturesMoved();
            mKnownGlyphs = known;
        }
    }

    /** Apps a deck page holds (#501): 0 is as many as fit; never past what fits. Places again when it moved. */
    void setAppsPerPage(int apps) {
        int wanted = Math.max(0, apps);
        if (wanted == mAppsPerPage) return;
        mAppsPerPage = wanted;
        place();
        mDeckDrawer.invalidateContent();
        invalidate();
    }

    /**
     * The Pinned apps item's Icon size, as a share of the deck's own icon, and its Spacing in dp
     * ({@link AppDeckLayout#GAP_AUTO}: the even spread). Places again when either moved.
     */
    void setAppIconLook(float iconScale, int gapDp) {
        if (iconScale == mDeck.iconScale && gapDp == mDeck.gapDp) return;
        mDeck.iconScale = iconScale;
        mDeck.gapDp = gapDp;
        place();
        mDeckDrawer.invalidateContent();
        invalidate();
    }

    /** Whether status stands in the dock (#492); without it Home's two rows are the app row alone. */
    private boolean mStatusInDock = true;

    /** Moves status in or out of the dock: Home's top row comes or goes, and the bar's height with it. */
    void setStatusInDock(boolean inDock) {
        if (inDock == mStatusInDock) return;
        mStatusInDock = inDock;
        retargetMorph(false);
        place();
        requestLayout();
        invalidate();
    }

    boolean statusInDock() {
        return mStatusInDock;
    }

    /**
     * The status row's pieces (the place badge, the marks, the readings) as one box in this view's
     * own px, into {@code out}; false when status is not in the Dock or nothing of it is drawn.
     * Edit mode rings and targets it.
     */
    boolean statusBounds(@NonNull RectF out) {
        if (!mStatusInDock) return false;
        boolean any = false;
        if (!mBadge.isEmpty()) any = grow(out, mBadge, any);
        // The marks (pips, page segments) are status too: a Marks-only status is only these.
        if (mStrip.count() > 0 && mStripBandTo > mStripBandFrom) {
            float end = mStripStart + stripShownPx();
            if (mStripRail) mStatusMarks.set(mStripBandFrom, mStripStart, mStripBandTo, end);
            else mStatusMarks.set(mStripStart, mStripBandFrom, end, mStripBandTo);
            any = grow(out, mStatusMarks, any);
        }
        if (!mAssistantMark.isEmpty()) any = grow(out, mAssistantMark, any);
        return any;
    }

    /** The marks' box as {@link #statusBounds} measures it; reused. */
    @NonNull private final RectF mStatusMarks = new RectF();

    private static boolean grow(@NonNull RectF out, @NonNull RectF box, boolean has) {
        if (has) out.union(box);
        else out.set(box);
        return true;
    }

    // ---- the Dock layout's button rows (ADR 0051) -----------------------------------------------

    /** The button rows of the layout in front; none until a layout holds some. */
    @NonNull private DockButtonRows mButtonRows = DockButtonRows.NONE;
    /** Whether a keyboard is up (the launcher's or the phone's own): which rows show. */
    private boolean mTyping;
    /** Whether a key has somewhere to go ({@link DockButtonRows#keysHaveTarget}); else keys dim. */
    private boolean mKeyTarget;
    /** Whether Go to Display has somewhere to go; else it dims. */
    private boolean mDisplayOpen = true;
    /** Ctrl, Alt, Shift and Fn as they stand, in {@code DockAct.MODIFIERS}' order; null at rest. */
    @NonNull private final DockButtonLook.State[] mModifierLooks =
        new DockButtonLook.State[com.termux.app.controlbar.dock.DockAct.MODIFIERS.size()];
    /** App buttons' icons, for the App buttons placed now only, given back on a trim. */
    @NonNull private final DockButtonArt mButtonArt;
    /** Reads the App buttons' icons after a placing changed them, out of the layout pass. */
    @NonNull private final Runnable mResolveButtonArt = this::resolveButtonArt;
    @NonNull private final android.os.Handler mMainHandler = new android.os.Handler(android.os.Looper.getMainLooper());
    /**
     * The buttons shown and their targets (their whole cells, the row's full height), in the
     * room's coordinates and in step: what a touch on a button row is hit-tested against.
     */
    @NonNull final List<com.termux.app.controlbar.dock.DockItem> mButtonItems = new ArrayList<>();
    @NonNull final List<RectF> mButtonCells = new ArrayList<>();
    /** Each pill's run behind its members. */
    @NonNull final List<RectF> mButtonPills = new ArrayList<>();
    /** The rows' dividers as placed, beside the pills. */
    @NonNull final List<RectF> mButtonDividers = new ArrayList<>();
    @NonNull private final List<RectF> mTurnDividers = new ArrayList<>();
    /** The band the layout's rows stand in on the grid (a rail's columns, all along it), px; empty when none. */
    @NonNull final RectF mButtonsBand = new RectF();
    /** The press on a Dock button under way, or null ({@link DockButtonPress}). */
    @Nullable private DockButtonPress mButtonPress;
    /** The index in {@link #mButtonItems} drawn pressed, or -1. */
    private int mButtonPressed = -1;
    private float mButtonDownX;
    private float mButtonDownY;
    /** The swipe up passed its firing distance and ticked once. */
    private boolean mButtonTicked;
    /** The swipe up began: the hold and repeat stopped and the parent was asked to keep out. */
    private boolean mButtonSwipeArmed;
    @NonNull private final Runnable mButtonHold = this::onButtonHold;
    @NonNull private final Runnable mButtonRepeat = this::onButtonRepeat;

    /**
     * The Dock layout in front changed its button rows: the bar's room (the one height policy) and
     * the rows drawn follow, morphing like any change of the room.
     */
    void setButtonRows(@NonNull DockButtonRows rows) {
        setButtonRows(rows, false);
    }

    /** As above; with {@code glide} the items slide from where they stand to their new places. */
    void setButtonRows(@NonNull DockButtonRows rows, boolean glide) {
        if (rows.equals(mButtonRows)) {
            mLanding.clear();
            return;
        }
        glide = glide && getWidth() > 0 && !mKit.form.isRail() && !ReducedMotion.isEnabled(getContext())
            && ValueAnimator.areAnimatorsEnabled();
        List<DockGlide.Piece> before = glide ? DockGlide.standing(mGlide, gridPieces()) : null;
        List<RectF> plates = glide ? copies(mButtonPills) : null;
        List<RectF> rules = glide ? copies(mButtonDividers) : null;
        endGlide();
        endRoomMove();
        mRowMove.end();
        if (before != null) before.addAll(mLanding);
        mLanding.clear();
        // What is under a finger may be gone or another: every gesture ends with nothing run.
        cancelGestures();
        boolean frequentComes = frequentPageComes(rows);
        mFieldRides = mPageFolds;
        float had = mButtonRows.fieldDp(mTyping), has = rows.fieldDp(mTyping);
        mFieldGrows = mPageFolds || has > 0f && had > 0f && has != had;
        mFieldAsks = has != had;
        mButtonRows = rows;
        mReadingDrawer.setPlayerLeaves(rows.playerLeaves());
        mRail.toStart();
        // The top row's pin art is rendered only while that row holds the pins.
        if (mTopSpot != null && topPinArtCount() != mTopArtFed) feedPinArt();
        stopTurn();
        mDockPages = rows.pages(mTyping);
        // A layout that lost the page in front shows its first.
        mDockPage = DockPages.pageOf(mDockPage, mDockPages);
        retargetMorph(false);
        mFieldGrows = false;
        mFieldAsks = false;
        place();
        turnFrequentPage(frequentComes);
        if (glide && mGlide.begin(before, gridPieces(), plates, mButtonPills, rules, mButtonDividers)) startGlide();
        invalidate();
    }

    /** The Apps item placed ends with a page of the frequent apps ({@link #endsWithFrequent}). */
    private boolean mFrequentPageAsked;
    /** On Edit Dock: that page was taken away while in front, and stands until the pins have slid back. */
    private boolean mFrequentPageLeaves;

    /**
     * Whether the Apps item of {@code grid} ends with a page of the frequent apps. An item of their own there
     * has them instead: they stand once.
     */
    private static boolean endsWithFrequent(@NonNull List<com.termux.app.controlbar.dock.DockRow> grid) {
        return !gridHolds(grid, com.termux.app.controlbar.dock.DockBlock.FREQUENT_APPS) && gridHasFrequentPage(grid);
    }

    private static boolean gridHasFrequentPage(@NonNull List<com.termux.app.controlbar.dock.DockRow> grid) {
        for (com.termux.app.controlbar.dock.DockRow row : grid) if (row.frequentPage()) return true;
        return false;
    }

    /**
     * Before {@code rows} stand on Edit Dock: whether they bring the frequent apps' page, which then comes in
     * front to be seen; and when they take it away from the front, it stays until the pins are back there.
     */
    private boolean frequentPageComes(@NonNull DockButtonRows rows) {
        List<com.termux.app.controlbar.dock.DockRow> grid = rows.gridRows(placedTyping());
        boolean asks = endsWithFrequent(grid);
        boolean leaves = mFrequentPageLeaves;
        mFrequentPageLeaves = mStaged && !mOtherLayout && !asks && mDeckShown && !mPinned.isEmpty()
            && (leaves || mFrequentPageAsked && onFrequentPage())
            && !gridHolds(grid, com.termux.app.controlbar.dock.DockBlock.FREQUENT_APPS);
        return mStaged && !mOtherLayout && asks && !mFrequentPageAsked;
    }

    private void turnFrequentPage(boolean comes) {
        if (!mDeckShown) {
            mFrequentPageLeaves = false;
        } else if (comes && mDeck.extraPage) {
            // Coming back while it leaves, the pins' page it goes back to is still the first one's.
            if (mPageBeforeFrequent < 0) mPageBeforeFrequent = mAppPage;
            setAppPage(mDeck.pages - 1, true);
        } else if (mFrequentPageLeaves) {
            int last = Math.max(0, mDeck.ownPages() - 1);
            setAppPage(mPageBeforeFrequent < 0 ? last : Math.min(last, mPageBeforeFrequent), true);
            if (!pageSettling()) endFrequentPage();
        }
    }

    /** The pins' page that was in front when Edit Dock brought the frequent apps'; -1 for none. */
    private int mPageBeforeFrequent = -1;

    /** The pins are back in front: the page taken away goes. */
    private void endFrequentPage() {
        if (!mFrequentPageLeaves) return;
        mFrequentPageLeaves = false;
        mPageBeforeFrequent = -1;
        place();
        invalidate();
    }

    /** Whether the Apps item's page in front is the frequent apps'. */
    private boolean onFrequentPage() {
        return mDeckShown && mDeck.extraPage && mAppPage == mDeck.pages - 1;
    }

    /**
     * As {@link #setButtonRows}, for a change nobody's finger made: an item that came or went by itself.
     * Its room opens or closes as its neighbour narrows or widens ({@link DockRoomMove}). With a row more
     * or less the Dock's height moves instead ({@link DockRowMove}); the top bar's height is the layout's,
     * which changes in one step, and its rows with it.
     */
    void moveButtonRows(@NonNull DockButtonRows rows) {
        ControlBarRows shown = placedRows();
        boolean sameHeight = rows.sameHeights(mButtonRows, mTyping);
        boolean moves = shown != null && getWidth() > 0 && isAttachedToWindow() && isShown()
            && !mKit.form.isRail() && !morphing() && !ReducedMotion.isEnabled(getContext())
            && ValueAnimator.areAnimatorsEnabled() && (sameHeight || mTopSpot == null);
        if (!DockRoomMove.can() || !moves || rows.equals(mButtonRows)) {
            setButtonRows(rows, false);
            return;
        }
        int room = contentHeightPx();
        DockRoomMove.Standing before = sameHeight ? standing() : null;
        if (sameHeight) takeDecks();
        Object leaving;
        mLeaves = true;
        mLeavesBare = sameHeight;
        mReadingDrawer.keepCover(true);
        try {
            leaving = DockRoomMove.keep(getWidth(), room, this::drawContent);
        } finally {
            mLeaves = false;
            mLeavesBare = false;
            mReadingDrawer.keepCover(false);
        }
        if (before == null) {
            int row = leavingRow();
            List<RectF> bands = new ArrayList<>();
            for (RectF band : mStageRowRects) bands.add(new RectF(band));
            mRowMoves = true;
            setButtonRows(rows, false);
            mRowMoves = false;
            int now = contentHeightPx();
            if (!morphing() || now == room) return;
            // The rows as they stand with the item, which has none to look for without it.
            boolean gone = row >= 0;
            if (!gone) row = leavingRow();
            List<RectF> with = gone ? bands : mStageRowRects;
            mRowMove.begin(leaving, room, row < 0 ? 0f : DockRowMove.above(with, row),
                row < 0 ? 0f : DockRowMove.below(with, row, gone ? room : now));
            placeAz();
            return;
        }
        DockRoomMove midway = mRoomMove.running() ? mRoomMove : null;
        // A move of its own: what one under way still holds is read by the new one.
        mRoomMove = new DockRoomMove();
        setButtonRows(rows, false);
        if (!mRoomMove.begin(leaving, before, standing(), midway)) return;
        mPinsMove.begin(pinKeys());
        mFrequent.beginMove();
        ValueAnimator animator = ValueAnimator.ofFloat(0f, 1f);
        animator.setDuration(DockRoomMove.MS);
        animator.setInterpolator(mRoomEase);
        animator.addUpdateListener(a -> {
            if (mRoomAnimator != a) return;
            float f = (float) a.getAnimatedValue();
            if (f >= 1f) endRoomMove();
            else roomMoveAt(f);
            invalidate();
        });
        mRoomAnimator = animator;
        animator.start();
    }

    /**
     * As {@link #moveButtonRows}, for a page that takes the rows away from under its field, or gives them back: the
     * field rides on the card's edge, over them, and the page ends on that edge all the way.
     */
    void foldButtonRows(@NonNull DockButtonRows rows) {
        mPageFolds = true;
        try {
            moveButtonRows(rows);
        } finally {
            mPageFolds = false;
        }
    }

    private boolean mPageFolds;
    /** The card is on its way for {@link #foldButtonRows}. */
    private boolean mFieldRides;

    @NonNull private DockRoomMove mRoomMove = new DockRoomMove();
    @Nullable private ValueAnimator mRoomAnimator;
    /** The pins on the way of {@link #mRoomMove}. */
    @NonNull private final DeckMove mPinsMove = new DeckMove();
    /** On its way from one place on the screen to another: it sets out and arrives slowly. */
    @NonNull private final PathInterpolator mRoomEase = new PathInterpolator(
        CubicCurve.EMPHASIZED.x1(), CubicCurve.EMPHASIZED.y1(), CubicCurve.EMPHASIZED.x2(), CubicCurve.EMPHASIZED.y2());

    /** The items, plates and dividers as placed, for {@link DockRoomMove}. */
    @NonNull
    private DockRoomMove.Standing standing() {
        List<DockRoomMove.Plate> plates = new ArrayList<>(mButtonPills.size());
        for (RectF pill : mButtonPills) plates.add(new DockRoomMove.Plate(pill, holdsReadingsOnly(pill), holdsFullLine(pill)));
        return new DockRoomMove.Standing(gridPieces(), plates, copies(mButtonDividers));
    }

    /** Remembers where the apps' icons are, before a change moves them. */
    private void takeDecks() {
        if (mDeckShown) mPinsMove.take(mDeck, mPagePos, pinKeys(), mKit.density);
        mFrequent.takeMove(mPagePos);
    }

    private void roomMoveAt(float f) {
        mRoomMove.at(f);
        mPinsMove.at(f);
        mFrequent.moveAt(f);
    }

    private void endRoomMove() {
        ValueAnimator animator = mRoomAnimator;
        mRoomAnimator = null;
        if (animator != null) animator.cancel();
        mRoomMove.end();
        mPinsMove.end();
        mFrequent.moveAt(1f);
    }

    /** The items being drawn leave out the apps on their way, which the move draws icon by icon. */
    private boolean mAppsApart;

    /** What {@link DockRoomMove} draws of the bar. */
    @NonNull private final DockRoomMove.Bar mRoomBar = new DockRoomMove.Bar() {
        @NonNull private final RectF mShape = new RectF();
        @NonNull private final android.graphics.Path mCut = new android.graphics.Path();

        @Override public void plate(@NonNull Canvas canvas, @NonNull DockRoomMove.Plate plate) {
            mButtonDrawer.drawPill(canvas, plate.pill, dp(DockButtonLook.PLATE_DP), plate.readings, plate.fullLine);
        }

        @Override public void dividers(@NonNull Canvas canvas, @NonNull List<RectF> dividers) {
            mButtonDrawer.drawDividers(canvas, dividers);
        }

        @Override public void items(@NonNull Canvas canvas) {
            ControlBarRows rows = placedRows();
            if (rows == null) return;
            mAppsApart = true;
            drawItems(canvas, rows);
            mAppsApart = false;
        }

        @androidx.annotation.RequiresApi(android.os.Build.VERSION_CODES.Q)
        @Override public void apps(@NonNull android.graphics.RecordingCanvas canvas, @NonNull DockRoomMove.Part part,
                                   @NonNull android.graphics.RenderNode leaving) {
            boolean outline = mPinnedLook.outline() && !mPicturing;
            if (part.item.block() == com.termux.app.controlbar.dock.DockBlock.FREQUENT_APPS) {
                mFrequent.drawMoving(canvas, outline, mPagePos, leaving);
            } else if (mDeckShown && !mDeck.isEmpty()) {
                mDeckDrawer.drawMoving(canvas, mDeck, mDeckSource, mPagePos, outline, mPageLineLight.level(), mPinsMove, leaving);
                if (mFrequent.asPage()) mFrequent.drawMoving(canvas, outline, mPagePos, leaving);
            }
        }

        @Override public void clip(@NonNull Canvas canvas, @NonNull RectF box, @Nullable RectF plate) {
            if (plate == null) {
                canvas.clipRect(box);
                return;
            }
            float corner = DockButtonDrawer.pillShape(plate, dp(DockButtonLook.PLATE_DP), mShape);
            corner = Math.min(corner, mShape.width() / 2f);
            mCut.reset();
            mCut.addRoundRect(mShape, corner, corner, android.graphics.Path.Direction.CW);
            canvas.clipPath(mCut);
        }
    };

    /** The Dock gets or loses a row on its own: its height moves there, on Home too. */
    private boolean mRowMoves;
    @NonNull private final DockRowMove mRowMove = new DockRowMove();

    /** How much of its way a moving row has gone, on this frame. */
    private float rowMoveShown() {
        return mMorph == null ? 1f : ControlBarMorph.ease(mMorph.fractionAt(
            android.view.animation.AnimationUtils.currentAnimationTimeMillis()));
    }

    /** The row stands where it goes, and the letters' view with it. */
    private void endRowMove() {
        if (!mRowMove.on()) return;
        mRowMove.end();
        placeAz();
    }

    /** The letters' view follows its cells. */
    private void placeAz() {
        if (mAzPlaced != null && !mAzItem.isEmpty()) mAzPlaced.run();
    }

    /** The row that holds the item that comes and goes on its own; -1 without one. */
    private int leavingRow() {
        List<com.termux.app.controlbar.dock.DockRow> grid = mButtonRows.gridRows(placedTyping());
        if (mStageRowRects.size() != grid.size()) return -1;
        for (int i = 0; i < grid.size(); i++) {
            if (com.termux.app.controlbar.dock.PlayerAway.asked(grid.get(i))) return i;
        }
        return -1;
    }

    /** The items are being kept as they last stood, for the fade that takes them away. */
    private boolean mLeaves;
    /** Only the items are kept: the plates and the apps' planes are drawn on their way ({@link DockRoomMove}). */
    private boolean mLeavesBare;

    // ---- a button carried along the live Dock (DockItemMove) ---------------------------------------

    /** A held button is carried along the Dock; the finger is its alone until it lifts. */
    private boolean mItemCarried;
    /** The carried button as the Dock drew it: recorded, not a bitmap, which app icons kept on the GPU refuse. */
    @Nullable private android.graphics.Picture mItemPicture;
    /** Where the carried button is drawn, room coordinates, and where in it the finger holds. */
    @NonNull private final RectF mItemBox = new RectF();
    private float mItemGrabX;
    private float mItemGrabY;
    /** The carried button's cells while the Dock cannot stand without it (it is its row's only one). */
    @NonNull private final RectF mItemHole = new RectF();
    /** What was let go: where each was, for the next change of rows to slide it in from. */
    @NonNull private final List<DockGlide.Piece> mLanding = new ArrayList<>();

    /** The rows being set are the carry's own: it goes on over them. */
    private boolean mItemRows;

    /** The rows as the carry would leave them; anything else that changes the rows ends it. */
    void setCarriedRows(@NonNull DockButtonRows rows) {
        mItemRows = true;
        try {
            setButtonRows(rows, true);
        } finally {
            mItemRows = false;
        }
    }

    /** The Dock changed under the carry: the button goes back, and the rest of the touch does nothing. */
    void cancelItemCarry() {
        if (!mItemCarried) return;
        endItemCarry(true);
        mFinger.spend();
    }

    /** The next rows set hold {@code item}, let go at {@code box} (the stage's coordinates): it slides in from there. */
    void landFrom(@NonNull com.termux.app.controlbar.dock.DockItem item, @NonNull RectF box) {
        RectF from = new RectF(box);
        locate();
        mLandX = mStageAt[0];
        mLandY = mStageAt[1] + contentTopPx();
        from.offset(-mLandX, -mLandY);
        DockGlide.Piece piece = new DockGlide.Piece(item, from);
        piece.landed = true;
        mLanding.add(piece);
    }

    /** Where the room stood when {@link #landFrom} read it, in the window root's coordinates. */
    private float mLandX;
    private float mLandY;

    /** Always on; it listens only while the Dock is attached. */
    @NonNull private final PreDrawHook mBeforeDraw = new PreDrawHook(this, this::beforeDraw);

    /**
     * After the layout pass and before its frame is drawn: what was let go sets out from the finger though
     * the Dock grew or shrank under it, and the editor's marks are drawn on the Dock of this frame.
     */
    private void beforeDraw() {
        if (mGlide.running()) {
            locate();
            mGlide.settleLanded(mLandX - mStageAt[0], mLandY - mStageAt[1] - contentTopPx());
        }
        if (mStagePosted) {
            mMainHandler.removeCallbacks(mBuildStage);
            buildStageGeometry();
        }
    }

    /**
     * A finger holding a button went sideways: the button lifts. Up is the hint card's or the second
     * key's, so only a move more along the Dock than across it lifts.
     */
    private boolean liftItem(@NonNull MotionEvent event) {
        float dx = event.getX() - mFinger.x;
        float dy = event.getY() - mFinger.y;
        if (mStaged || mTopSpot != null || mSearchShown || mKit.form.isRail() || Math.abs(dx) <= Math.abs(dy)
            || !com.termux.app.launcher.widget.HomeIconLift.pastLiftDistance(dx, dy,
                com.termux.app.launcher.widget.HomeIconLift.liftDistancePx(mTouchSlop))) return false;
        com.termux.app.controlbar.dock.editor.DockEditorStage.Geometry geometry = stageGeometryNow(true);
        float top = contentTopPx();
        com.termux.app.controlbar.dock.editor.DockEditorStage.Item held = null;
        for (com.termux.app.controlbar.dock.editor.DockEditorStage.Row row : geometry.rows) {
            for (com.termux.app.controlbar.dock.editor.DockEditorStage.Item item : row.items) {
                if (item.bounds.contains(mHeldCell.centerX() + mStageViewX, mHeldCell.centerY() + mStageViewY + top)) held = item;
            }
        }
        if (held == null) return false;
        RectF cell = new RectF(held.bounds.left - mStageViewX, held.bounds.top - mStageViewY - top,
            held.bounds.right - mStageViewX, held.bounds.bottom - mStageViewY - top);
        android.graphics.Picture picture = itemPicture(cell);
        // The press ends with nothing sent before the rows change under it.
        mFinger.letGo();
        cancelButton();
        dropHint();
        if (!mListener.onItemLift(this, geometry, held, event.getX() + mStageViewX,
            event.getY() + top + mStageViewY)) {
            mFinger.spend();
            return true;
        }
        mItemCarried = true;
        mItemPicture = picture;
        mItemBox.set(cell);
        mItemGrabX = mFinger.x - cell.left;
        mItemGrabY = mFinger.y - cell.top;
        performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK);
        android.view.ViewParent parent = getParent();
        if (parent != null) parent.requestDisallowInterceptTouchEvent(true);
        carryItem(event);
        return true;
    }

    /** What stands on {@code cell}, without its plate; null when it cannot be drawn. */
    @Nullable
    private android.graphics.Picture itemPicture(@NonNull RectF cell) {
        ControlBarRows rows = placedRows();
        int width = Math.round(cell.width());
        int height = Math.round(cell.height());
        if (rows == null || width <= 0 || height <= 0) return null;
        android.graphics.Picture picture = new android.graphics.Picture();
        Canvas canvas = picture.beginRecording(width, height);
        try {
            canvas.clipRect(0, 0, width, height);
            canvas.translate(-cell.left, -cell.top);
            drawItems(canvas, rows);
        } catch (RuntimeException e) {
            // Before Android 9 a recording refuses them too: the button is carried unseen, never a crash.
            return null;
        } finally {
            picture.endRecording();
        }
        return picture;
    }

    /** Which readings had a value when the editor's sheet was last told to draw its pictures again. */
    private int mKnownGlyphs;
    /** Icons and first values arrive in bursts: the sheet is told once, after them. */
    private static final long PICTURES_SETTLE_MS = 120L;
    @NonNull private final Runnable mTellPictures = this::tellPictures;
    /** The Clock's picture holds the minute it was drawn in: the next one asks for it again. */
    @NonNull private final Runnable mPictureMinute = this::tellPictures;
    private static final long MINUTE_MS = 60_000L;

    private void tellPictures() {
        com.termux.app.controlbar.dock.editor.DockEditorStage.Listener listener = mStageListener;
        if (mStaged && listener != null) listener.onPicturesChanged();
    }

    /** What {@link #blockPicture} draws changed: an icon or a first value arrived. */
    private void picturesMoved() {
        if (!mStaged || mStageListener == null) return;
        mMainHandler.removeCallbacks(mTellPictures);
        mMainHandler.postDelayed(mTellPictures, PICTURES_SETTLE_MS);
    }

    /** While {@link #blockPicture} records: the apps' own plate is left out, as the list's tile is the ground. */
    private boolean mPicturing;

    /**
     * {@code block} drawn by this Dock as it would stand {@code width} units wide in a row of its own:
     * the cells are placed for that one row, recorded, and placed again for the rows that stand, in
     * one go, so nothing of it is seen. Only while staged; null where it cannot be drawn.
     */
    @Nullable
    android.graphics.Picture blockPicture(@NonNull com.termux.app.controlbar.dock.DockBlock block, int width) {
        if (!mStaged || getWidth() <= 0 || mKit.form.isRail() || mTopSpot != null) return null;
        if (block == com.termux.app.controlbar.dock.DockBlock.CLOCK) {
            mMainHandler.removeCallbacks(mPictureMinute);
            mMainHandler.postDelayed(mPictureMinute, MINUTE_MS - System.currentTimeMillis() % MINUTE_MS);
        }
        int units = Math.max(block.leastWidth(), Math.min(com.termux.app.controlbar.dock.DockLayout.UNITS, width));
        com.termux.app.controlbar.dock.DockItem item =
            com.termux.app.controlbar.dock.DockItem.added(block, 0, units);
        DockButtonRows rows = mButtonRows;
        int page = mDockPage;
        int pages = mDockPages;
        int appPage = mAppPage;
        float pagePos = mPagePos;
        Runnable azPlaced = mAzPlaced;
        Runnable placed = mPlacedListener;
        mAzPlaced = null;
        mPlacedListener = null;
        // A deck that stands keeps its icons at the size it stands at; DeckDrawer scales them for the picture.
        mArtFeed.holdDensity(mDeckShown);
        mFrequent.holdArt(mFrequent.onDeck());
        mPicturing = true;
        if (block == com.termux.app.controlbar.dock.DockBlock.MEDIA) {
            // With nothing playing the list still shows what the widget looks like.
            mReadingDrawer.setSampleMedia(new com.termux.app.statusbar.TopPaneMediaState("",
                getContext().getString(R.string.dock_sample_song), getContext().getString(R.string.dock_sample_artist),
                null, null, 80_000L, 200_000L, true, 0L, 0, null, false, 0f, true));
        }
        try {
            mButtonRows = DockButtonRows.staged(com.termux.app.controlbar.dock.DockLayout.of(
                Collections.singletonList(com.termux.app.controlbar.dock.DockRow.of(
                    com.termux.app.controlbar.dock.DockRow.Show.ALWAYS, true, Collections.singletonList(item)))), false);
            mDockPage = 0;
            mDockPages = 1;
            placeCells();
            if (mStageRowRects.isEmpty()) return null;
            RectF band = mStageRowRects.get(0);
            com.termux.app.controlbar.dock.DockGrid.Span span = new com.termux.app.controlbar.dock.DockGrid(band.left,
                band.right, dp(DockButtonRows.CELL_GAP_DP), com.termux.app.controlbar.dock.DockLayout.UNITS).span(item);
            return itemPicture(new RectF(span.from, band.top, span.to, band.bottom));
        } finally {
            mButtonRows = rows;
            mDockPage = page;
            mDockPages = pages;
            mAppPage = appPage;
            mPagePos = pagePos;
            mAzPlaced = azPlaced;
            mPlacedListener = placed;
            mArtFeed.holdDensity(false);
            mFrequent.holdArt(false);
            mPicturing = false;
            mReadingDrawer.setSampleMedia(null);
            placeCells();
        }
    }

    /** {@link #blockPicture} {@code widthPx} px wide, or as near as the block's least and the line allow. */
    @Nullable
    android.graphics.Picture blockPictureWide(@NonNull com.termux.app.controlbar.dock.DockBlock block, int widthPx) {
        if (mStageRowRects.isEmpty()) return null;
        // An item's drawn width is its units of the line, less the air to the next one.
        float gap = dp(DockButtonRows.CELL_GAP_DP);
        float line = mStageRowRects.get(0).width() + gap;
        return line <= gap ? null : blockPicture(block,
            Math.round((widthPx + gap) * com.termux.app.controlbar.dock.DockLayout.UNITS / line));
    }

    private void carryItem(@NonNull MotionEvent event) {
        float width = mItemBox.width();
        float height = mItemBox.height();
        // It rides under the finger, inside the card: the Dock is all it can stand on.
        float left = Math.max(0f, Math.min(getWidth() - width, event.getX() - mItemGrabX));
        float top = Math.max(0f, Math.min(contentHeightPx() - height, event.getY() - mItemGrabY));
        mItemBox.set(left, top, left + width, top + height);
        // A finger a little off the card still carries along it.
        float near = dp(TOOL_DP);
        // The geometry counts from the view's top; a touch counts from the content's.
        float y = event.getY() + contentTopPx();
        float on = Math.max(contentTopPx() + 1f, Math.min(getHeight() - 1f, y));
        mListener.onItemCarry(Math.max(1f, Math.min(getWidth() - 1f, event.getX())) + mStageViewX,
            (Math.abs(on - y) <= near ? on : y) + mStageViewY);
        invalidate();
    }

    /** The carry's own events; every one is taken until the finger lifts. */
    private void itemTouch(@NonNull MotionEvent event) {
        switch (event.getActionMasked()) {
            case MotionEvent.ACTION_MOVE:
                carryItem(event);
                break;
            case MotionEvent.ACTION_UP:
                endItemCarry(false);
                break;
            case MotionEvent.ACTION_CANCEL:
            case MotionEvent.ACTION_POINTER_DOWN:
                endItemCarry(true);
                mFinger.spend();
                break;
            default:
                break;
        }
    }

    private void endItemCarry(boolean canceled) {
        if (!mItemCarried) return;
        mItemCarried = false;
        mItemPicture = null;
        mItemHole.setEmpty();
        mListener.onItemDrop(canceled);
        invalidate();
    }

    /** Where the carried button is drawn, in the window root's coordinates. */
    @NonNull
    RectF itemBox() {
        RectF box = new RectF(mItemBox);
        locate();
        box.offset(mStageAt[0], mStageAt[1] + contentTopPx());
        return box;
    }

    /** The rows stay as they are with {@code box} (the geometry's coordinates) left empty; null for none. */
    void setItemHole(@Nullable com.termux.app.controlbar.dock.editor.DockEditorStage.Box box) {
        if (box == null) mItemHole.setEmpty();
        else mItemHole.set(box.left - mStageViewX, box.top - mStageViewY - contentTopPx(),
            box.right - mStageViewX, box.bottom - mStageViewY - contentTopPx());
        invalidate();
    }

    /** The items on their way to where a parting put them ({@link #setButtonRows(DockButtonRows, boolean)}). */
    @NonNull private final DockGlide mGlide = new DockGlide();
    @Nullable private ValueAnimator mGlideAnimator;

    private void startGlide() {
        ValueAnimator animator = ValueAnimator.ofFloat(0f, 1f);
        animator.setDuration(com.termux.app.launcher.items.carry.DockReorderPolicy.SLIDE_MS);
        animator.setInterpolator(mEase);
        animator.addUpdateListener(a -> {
            if (mGlideAnimator != a) return;
            float f = (float) a.getAnimatedValue();
            if (f >= 1f) endGlide();
            else mGlide.at(f);
            invalidate();
        });
        mGlideAnimator = animator;
        animator.start();
    }

    /** Everything stands where it was placed. */
    private void endGlide() {
        ValueAnimator animator = mGlideAnimator;
        mGlideAnimator = null;
        if (animator != null) animator.cancel();
        mGlide.end();
    }

    @NonNull
    private static List<RectF> copies(@NonNull List<RectF> of) {
        List<RectF> out = new ArrayList<>(of.size());
        for (RectF each : of) out.add(new RectF(each));
        return out;
    }

    /** Every item of the page in front with its cells, room coordinates, as {@link #placeGrid} placed them. */
    @NonNull
    private List<DockGlide.Piece> gridPieces() {
        List<DockGlide.Piece> out = new ArrayList<>();
        List<com.termux.app.controlbar.dock.DockRow> grid = mButtonRows.gridRows(placedTyping());
        if (mStageRowRects.size() != grid.size()) return out;
        float gap = dp(DockButtonRows.CELL_GAP_DP);
        int cells = com.termux.app.controlbar.dock.DockLayout.UNITS;
        for (int i = 0; i < grid.size(); i++) {
            com.termux.app.controlbar.dock.DockRow row = grid.get(i);
            RectF band = mStageRowRects.get(i);
            com.termux.app.controlbar.dock.DockGrid across =
                new com.termux.app.controlbar.dock.DockGrid(band.left, band.right, gap, cells);
            com.termux.app.controlbar.dock.DockGrid down = DockButtonRows.lines(row, band.top, band.bottom, gap);
            for (com.termux.app.controlbar.dock.DockItem item
                : row.itemsOf(mDockPages > 1 ? DockPages.rowPage(row, mDockPage) : 0)) {
                if (item.first() < 0 || item.end() > cells || item.lineEnd() > row.lines()) continue;
                com.termux.app.controlbar.dock.DockGrid.Span span = across.span(item);
                out.add(new DockGlide.Piece(item, new RectF(span.from, down.from(item.line()), span.to,
                    down.to(item.line(), item.height()))));
            }
        }
        return out;
    }

    /**
     * Hands the pins to the art feed, which renders their icons. The top spot hands only the pins
     * its one line shows, and none while its row holds no pins, so a top row of status items keeps
     * no icon renders.
     */
    private void feedPinArt() {
        if (mTopSpot == null) {
            mArtFeed.setApps(mPinned);
            askBead();
            return;
        }
        int shown = topPinArtCount();
        mTopArtFed = shown;
        mArtFeed.setApps(shown > 0 ? new ArrayList<>(mPinned.subList(0, shown)) : java.util.Collections.emptyList());
        // The dots may have been set before the row held the pins.
        if (shown > 0) askBead();
    }

    /** How many pins the top spot renders art for: those its one line shows, none off its row. */
    private int topPinArtCount() {
        if (!topHoldsDeck()) return 0;
        // Before the deck is placed its line's capacity is unknown: every pin, trimmed once placed.
        return mDeck.perPage > 0 ? Math.min(mPinned.size(), mDeck.perPage) : mPinned.size();
    }

    /** The pins the top spot last rendered art for, so a new line capacity feeds them again. */
    private int mTopArtFed = -1;

    /** Whether the top spot's row holds the pinned apps. */
    private boolean topHoldsDeck() {
        for (com.termux.app.controlbar.dock.DockRow row : mButtonRows.gridRows(false)) {
            if (row.holds(com.termux.app.controlbar.dock.DockBlock.PINNED_APPS)) return true;
        }
        return false;
    }

    @NonNull
    DockButtonRows buttonRows() {
        return mButtonRows;
    }

    /** A keyboard came up or went down: the rows marked for that state show. */
    void setTyping(boolean typing) {
        if (typing == mTyping) return;
        // The other state's rows swap in: every gesture on the old ones ends with nothing run.
        cancelGestures();
        endRoomMove();
        stopTurn();
        mTyping = typing;
        // The rows that show change with the state, and with them the pages: the one in front
        // goes back within range when the other state has fewer.
        mDockPages = mButtonRows.pages(typing);
        mDockPage = DockPages.pageOf(mDockPage, mDockPages);
        retargetMorph(false);
        place();
        invalidate();
    }

    boolean typing() {
        return mTyping;
    }

    /** The layout's whole thickness on its grid, dp; 0 when empty ({@link DockButtonRows#layoutDp}). */
    float layoutDp(boolean typing) {
        return mButtonRows.layoutDp(typing);
    }

    /** How wide the layout stands as the side Dock at its size, dp; 0 when empty ({@link DockButtonRows#railDp}). */
    float railDp(boolean typing) {
        return mButtonRows.railDp(typing, mRailScale);
    }

    /** The side Dock's size, 1 for full ({@link RailSize}); a row keeps its own. */
    private float mRailScale = 1f;

    /** Draws the side Dock at {@code scale} from now on. Compares first; the caller lays it out at its new width. */
    void setRailScale(float scale) {
        if (scale == mRailScale) return;
        mRailScale = scale;
        // Held as big as the side Dock draws them, so turning the phone reads none again.
        mButtonArt.setDensity(mKit.screenDensity * Math.max(1f, scale));
        if (!mKit.form.isRail()) return;
        scaleKit();
        place();
        invalidate();
        syncFoldRow();
    }

    /** What the bar draws at now, of its full size: the side Dock's size on a rail. */
    float drawnScale() {
        return mKit.density / mKit.screenDensity;
    }

    /** The bar's form or the side Dock's size changed: everything it draws follows. */
    private void scaleKit() {
        if (!mKit.setScale(mTopSpot == null && mKit.form.isRail() ? mRailScale : 1f)) return;
        mKit.text.setTextSize(mKit.sp(BarType.LABEL_SP));
        mNavGlyph.setDensity(mKit.density);
    }

    /** How the layout in front is placed in the keyboard state shown. */
    @NonNull
    DockPlacement.Case placement() {
        return placement(placedTyping());
    }

    /** {@link #placement()} with a keyboard up or down ({@code typing}). */
    DockPlacement.Case placement(boolean typing) {
        // A side Dock has no field: with no row either there is nothing of it.
        return mKit.form.isRail() && mButtonRows.gridRows(typing).isEmpty() ? DockPlacement.Case.EMPTY
            : mButtonRows.placement(typing);
    }

    // ---- what stands over the rows: a page's field (PageDock), or the line of what the Assistant does --------------

    /** The field over the rows, as the bar sees it. */
    interface FieldOver {
        /** The card's edge is somewhere else on this frame. */
        void edgeMoved();
        /** Its height, px; 0 with nothing lent. */
        int heightPx();
        /** How far the plate under it shows, 0 to 1; 0 for one that stands on the card itself. */
        float plate();
    }

    /** Null without a field. */
    @Nullable private FieldOver mField;
    /** Only the field took another height: the card's edge moves there, whatever Home's fold does. */
    private boolean mFieldGrows;
    /** The card's height moves for the field's sake ({@link #fieldMoves}). */
    private boolean mFieldMoves;

    /** Whether the card is on its way to another height because the field took one. */
    boolean fieldMoves() {
        return mFieldMoves && morphing();
    }

    /** The field came, went or took another height; and the card is on its way for that, in the place it was in. */
    private boolean mFieldAsks, mFieldSets;

    /** Whether the card is on its way to the height its field asked for: what ends on it waits for it to grow. */
    boolean fieldSets() {
        return mFieldSets && morphing();
    }

    private boolean mSetAwaited;

    /** {@link #fieldSets} holds: what ends on the card is told once it no longer does, however the way ended. */
    void awaitSet() {
        mSetAwaited = true;
    }

    private void tellSet() {
        if (!mSetAwaited || fieldSets()) return;
        mSetAwaited = false;
        notifyMorphBounds();
    }

    /** Whether the card shows no row under the page's field, as while typing. */
    boolean fieldAlone() {
        return mButtonRows.gridRows(placedTyping()).isEmpty();
    }

    void setField(@Nullable FieldOver field) {
        mField = field;
        invalidate();
    }

    /**
     * The field's plate, from just under the card's edge down to the field's foot: as the card goes to another
     * height the plate goes with it, over a field that is that tall already.
     */
    private void drawFieldPlate(@NonNull Canvas canvas) {
        float shown = mField == null || mKit.form.isRail() ? 0f : mField.plate();
        if (shown <= 0f || mField.heightPx() <= 0) return;
        float top = fieldEdgePx(), side = dp(SIDE_PAD_DP);
        float foot = Math.min(fieldTopPx(mField.heightPx()) + mField.heightPx(), fieldFootMostPx());
        if (foot <= top) return;
        int save = canvas.save();
        canvas.translate(side, top);
        if (shown < 1f) canvas.saveLayerAlpha(0f, 0f, getWidth() - 2 * side, foot - top, Math.round(255f * shown));
        drawFieldPlate(canvas, Math.round(getWidth() - 2 * side), Math.round(foot - top));
        canvas.restoreToCount(save);
    }

    /** Where the plate starts under the card's edge as it is drawn, own px. */
    float fieldEdgePx() {
        return outlineTopPx() + dp(ControlBarPlacement.PAD_DP);
    }

    /** The lowest the field shows: the card's foot, own px. */
    float fieldFootMostPx() {
        return getHeight() - dp(ControlBarPlacement.PAD_DP);
    }

    /** What the field wears: the bar's ink and accent at a page's rest, or the case's once its plastic is in. */
    interface FieldInks {
        void wear(int ink, int accent);
    }

    @Nullable private FieldInks mFieldInks;
    private int mFieldInk;
    private int mFieldAccent;

    void setFieldInks(@Nullable FieldInks inks) {
        mFieldInks = inks;
        mFieldInk = 0;
        tellFieldInks();
    }

    /** In a case it is typed on that one's dark glass, whatever its slab is. */
    private int fieldInk() {
        com.termux.app.chrome.RetroCaseSkin skin = mKit.plastic();
        com.termux.app.chrome.RetroCase worn = skin == null ? null : skin.inFront();
        return worn == null ? mKit.keptInk(mRestInk) : worn.displayInk;
    }

    /** Never a crossing's blend: the field is made of views, which take their colours once. */
    private void tellFieldInks() {
        if (mFieldInks == null || mRestInk == 0) return;
        int ink = fieldInk(), accent = mKit.keptAccent();
        if (ink == mFieldInk && accent == mFieldAccent) return;
        mFieldInk = ink;
        mFieldAccent = accent;
        mFieldInks.wear(ink, accent);
    }

    /**
     * The plate the field stands on, as a group of the rows has one: {@code width} by {@code height}, its corner one
     * line's. In a case it is the glass one types on, as the search's is.
     */
    void drawFieldPlate(@NonNull Canvas canvas, int width, int height) {
        mFieldPlate.set(0f, 0f, width, height);
        float corner = pieceCornerPx(topCornerPx(), dp(FIELD_LINE_DP));
        com.termux.app.chrome.RetroCaseSkin skin = mKit.plastic();
        if (skin == null || !skin.hides()) {
            mKit.capsule.draw(canvas, mFieldPlate, corner, mKit.capsuleBacking, mKit.ink, CapsuleLook.Role.TOOLS);
        }
        if (skin != null) skin.drawEntry(canvas, mFieldPlate, corner);
    }

    /** {@code field} stands on the plate away from the bar: it is drawn again as the case comes in. */
    void followCase(@NonNull View field) {
        mKit.follow(field);
    }

    @NonNull private final RectF mFieldPlate = new RectF();
    /** The field's height with one line in it. */
    static final float FIELD_LINE_DP = 48f;

    /**
     * Where the field's top is, own px, for a field {@code heightPx} tall. It hangs from the card's edge while
     * that rides the keyboard or moves between two pages' Docks, and while the rows under it fold; else it
     * stands on the rows, and the edge comes after it.
     */
    float fieldTopPx(int heightPx) {
        if (ridesRows() || mFieldRides && morphing()
            || placeMoving(android.view.animation.AnimationUtils.currentAnimationTimeMillis())) {
            return outlineTopPx() + dp(ControlBarPlacement.PAD_DP);
        }
        return roomTopPx() + dp(ControlBarPlacement.PAD_DP + mButtonRows.fieldDp(placedTyping())) - heightPx;
    }

    /** The rows show under the field alone, which hangs over them as the card opens or closes. */
    private void cutUnderField(@NonNull Canvas canvas, float top) {
        float field = dp(mButtonRows.fieldDp(placedTyping()));
        if (field <= 0f || mStaged) return;
        canvas.clipRect(0f, fieldTopPx(Math.round(field)) + field - top, getWidth(), getHeight() - top);
    }

    /** Home's two layouts change places: the leaving items fade as the card goes to the other's height. */
    void changeHomeLayout() {
        if (mRows != null && mRows.home && !mStaged && !mKit.form.isRail()) beginPlaceMove();
    }

    /** A key has somewhere to go now, or none has: keys are dimmed without one. Redraws only. */
    void setKeyTarget(boolean target) {
        if (target == mKeyTarget) return;
        // Keys pressed for the old target never reach the new one.
        cancelButton();
        mKeyTarget = target;
        if (!mButtonItems.isEmpty()) invalidate();
    }

    /**
     * Where the keys go, or which layout is in front, changed under a press (the bar tells): the
     * press ends with nothing sent and no further repeat.
     */
    void cancelButtonPress() {
        cancelButton();
    }

    /** Whether a press on a Dock button is under way, for tests. */
    boolean buttonPressActive() {
        return mButtonPress != null;
    }

    boolean keyTarget() {
        return mKeyTarget;
    }

    void setDisplayOpen(boolean open) {
        if (open == mDisplayOpen) return;
        mDisplayOpen = open;
        if (!mButtonItems.isEmpty()) invalidate();
    }

    /** A modifier's state changed ({@code index} in {@code DockAct.MODIFIERS}). Redraws only. */
    void setModifierLook(int index, @Nullable DockButtonLook.State state) {
        if (index < 0 || index >= mModifierLooks.length || mModifierLooks[index] == state) return;
        mModifierLooks[index] = state;
        if (!mButtonItems.isEmpty()) invalidate();
    }

    /** Where App buttons' icons come from and the catalogue they resolve against. */
    void setButtonArtSource(@Nullable DockButtonArt.Source source, @Nullable DockButtonArt.Catalogue catalogue) {
        mButtonArt.setSource(source, catalogue);
    }

    /** The launcher's artwork changed: App buttons' icons are read again. */
    void refreshButtonArt() {
        mButtonArt.refresh();
    }

    /** Memory is short: App buttons' icons are given back at the levels {@link DockButtonArt} says. */
    void trimButtonArt(int level) {
        mButtonArt.trim(level);
    }

    /** App buttons' icons as held now, for tests. */
    @NonNull
    DockButtonArt buttonArt() {
        return mButtonArt;
    }

    /**
     * Which keyboard state's button rows the bar shows: the one answer its room (the morph, Home's
     * fold ends) and its placement, drawing and hit bands all read. On Home too: the shipped cells
     * stay in Home's two rows (the fold animates them) while the rows marked typing swap in.
     */
    boolean placedTyping() {
        // The top spot shows its one row, keyboard up or down.
        return mTopSpot == null && mTyping;
    }

    // ---- the Dock editor's stage (ADR 0051, DockEditorStage) -------------------------------------

    /** The Dock stands in a layout for the Dock editor: no ordinary touch, no nodes of its own. */
    private boolean mStaged;
    /** The place whose blocks the staged layout draws when it is not the front's; null for the front's. */
    @Nullable private ControlBarRows mStageRows;
    /** The bar's accessibility importance before it was staged, given back after. */
    private int mStageA11y = IMPORTANT_FOR_ACCESSIBILITY_AUTO;

    /**
     * Stands the Dock in for the Dock editor, or back ({@code staged} false): every gesture in
     * flight ends with nothing run, ordinary touch and the bar's own nodes go until it is back.
     * {@code rows} is the place whose blocks the staged layout draws (Home's for Home's layout on
     * a Workspace page, a Workspace's for a Terminal layout on Home); null draws the front's.
     * The rows themselves come through {@link #setButtonRows}.
     */
    void setStaged(boolean staged, @Nullable ControlBarRows rows) {
        ControlBarRows stageRows = staged ? rows : null;
        if (staged == mStaged && java.util.Objects.equals(stageRows, mStageRows)) return;
        boolean changed = staged != mStaged;
        mStageRows = stageRows;
        if (changed) {
            cancelGestures();
            stopTurn();
            mStaged = staged;
            mFrequentPageLeaves = false;
            mPageBeforeFrequent = -1;
            // The board shows an item's place even when it has nothing to show (an idle Now playing's note).
            mReadingDrawer.setBoard(staged);
            if (staged) {
                mStageA11y = getImportantForAccessibility();
                setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS);
            } else {
                setImportantForAccessibility(mStageA11y);
            }
        }
        place();
        invalidate();
    }

    /** Told when the screen's configuration changed (a rotation, a fold, a split screen); null for none. */
    @Nullable private Runnable mOnConfiguration;

    /**
     * {@code listener} runs when the configuration changes: the bar sizes its items by the screen's
     * width, so the sources their forms read are read again ({@link DockItemForm}).
     */
    void setOnConfiguration(@Nullable Runnable listener) {
        mOnConfiguration = listener;
    }

    @Override
    protected void onConfigurationChanged(android.content.res.Configuration newConfig) {
        super.onConfigurationChanged(newConfig);
        Runnable listener = mOnConfiguration;
        if (listener != null) listener.run();
    }

    /** Whether the Dock stands in a layout for the Dock editor. */
    boolean staged() {
        return mStaged;
    }

    /** Who hears that {@link #stageGeometry} changed; null for none. */
    @Nullable private com.termux.app.controlbar.dock.editor.DockEditorStage.Listener mStageListener;
    /** Where the staged layout stands, as last built after a placing or a layout pass. */
    @NonNull private com.termux.app.controlbar.dock.editor.DockEditorStage.Geometry mStageGeometry =
        com.termux.app.controlbar.dock.editor.DockEditorStage.Geometry.EMPTY;
    /** Each grid row's rectangle as placed, room coordinates, beside {@code gridRows}. */
    @NonNull private final List<RectF> mStageRowRects = new ArrayList<>();
    /** The board's places for a new row as placed, room coordinates, and the row index each makes. */
    @NonNull private final List<RectF> mStageNewRows = new ArrayList<>();
    @NonNull private final List<Integer> mStageNewRowsBefore = new ArrayList<>();
    /** The geometry is built once after the pass that placed or laid out the bar, out of it. */
    private boolean mStagePosted;
    @NonNull private final Runnable mBuildStage = this::buildStageGeometry;
    @NonNull private final int[] mStageAt = new int[2];
    @NonNull private final int[] mStageRootAt = new int[2];

    void setStageListener(@Nullable com.termux.app.controlbar.dock.editor.DockEditorStage.Listener listener) {
        mStageListener = listener;
    }

    /**
     * Where the staged layout stands, in the window root's coordinates; empty while nothing is
     * staged, before the first layout, and on a rail. Built once per pass, so a field read here.
     */
    @NonNull
    com.termux.app.controlbar.dock.editor.DockEditorStage.Geometry stageGeometry() {
        return mStageGeometry;
    }

    private boolean mStageHeld;

    /** Keeps the geometry as it is while the staged rows preview a drop, or lets it follow them again. */
    void holdStageGeometry(boolean hold) {
        if (hold == mStageHeld) return;
        // What stands now is what the drops are read against, a pass still waiting included.
        if (hold && mStagePosted) {
            mMainHandler.removeCallbacks(mBuildStage);
            buildStageGeometry();
        }
        mStageHeld = hold;
        if (!hold) postStageGeometry();
    }

    /** Builds the geometry after this pass (a placing or a layout), once however often it is asked. */
    private void postStageGeometry() {
        if (mStagePosted) return;
        mStagePosted = true;
        mMainHandler.post(mBuildStage);
    }

    /**
     * The bar's translation was written (a ride, a raise, edit mode's lift): the staged layout's
     * place in the window moved with it, though nothing was laid out, so its geometry is read again
     * after this frame. The geometry holds where the bar is drawn, so it follows every write.
     */
    void translationMoved() {
        if (mStaged || !mStageGeometry.isEmpty()) postStageGeometry();
    }

    /** The geometry as placed now; the listener hears it only when it differs from the last. */
    private void buildStageGeometry() {
        mStagePosted = false;
        // While something is carried its drops are read against the Dock as it stood when it was picked up.
        if (mStageHeld) return;
        com.termux.app.controlbar.dock.editor.DockEditorStage.Geometry next = stageGeometryNow();
        if (sameGeometry(next, mStageGeometry)) return;
        mStageGeometry = next;
        com.termux.app.controlbar.dock.editor.DockEditorStage.Listener listener = mStageListener;
        if (listener != null) listener.onGeometryChanged();
    }

    @NonNull
    private com.termux.app.controlbar.dock.editor.DockEditorStage.Geometry stageGeometryNow() {
        return stageGeometryNow(false);
    }

    /** Reads the bar's place in the window root into {@link #mStageAt}. */
    private void locate() {
        getLocationInWindow(mStageAt);
        android.view.ViewGroup root = com.termux.app.window.WindowLayers.windowRoot(getRootView()::findViewById);
        if (root == null) return;
        root.getLocationInWindow(mStageRootAt);
        mStageAt[0] -= mStageRootAt[0];
        mStageAt[1] -= mStageRootAt[1];
    }

    /** As above; {@code live} for the Dock outside the editor, for a button lifted off it. */
    @NonNull
    private com.termux.app.controlbar.dock.editor.DockEditorStage.Geometry stageGeometryNow(boolean live) {
        com.termux.app.controlbar.dock.editor.DockEditorStage.Geometry empty =
            com.termux.app.controlbar.dock.editor.DockEditorStage.Geometry.EMPTY;
        if (!mStaged && !live || mKit.form.isRail() || placement() != DockPlacement.Case.CHANGED || getWidth() <= 0) {
            return empty;
        }
        int height = contentHeightPx();
        boolean typing = placedTyping();
        List<com.termux.app.controlbar.dock.DockRow> grid = mButtonRows.gridRows(typing);
        if (height <= 0 || mStageRowRects.size() != grid.size()) return empty;
        // The room's coordinates to the window root's: the bar's place in it, and its row's top.
        locate();
        float dx = mStageAt[0];
        float dy = mStageAt[1] + contentTopPx();
        mStageViewX = mStageAt[0];
        mStageViewY = mStageAt[1];
        int cells = com.termux.app.controlbar.dock.DockLayout.UNITS;
        float gap = dp(DockButtonRows.CELL_GAP_DP);
        List<com.termux.app.controlbar.dock.editor.DockEditorStage.Row> rows = new ArrayList<>(grid.size());
        for (int i = 0; i < grid.size(); i++) {
            com.termux.app.controlbar.dock.DockRow row = grid.get(i);
            RectF band = mStageRowRects.get(i);
            int index = mButtonRows.gridRowIndex(typing, i);
            boolean turns = DockPages.turns(row);
            int page = mDockPages > 1 ? DockPages.rowPage(row, mDockPage) : 0;
            int pageCount = turns ? Math.max(1, row.pageCount()) : 1;
            // The cells as the row was placed (DockButtonRows.place, placeBlock): the same grid.
            com.termux.app.controlbar.dock.DockGrid cellsGrid =
                new com.termux.app.controlbar.dock.DockGrid(band.left, band.right, gap, cells);
            List<com.termux.app.controlbar.dock.editor.DockEditorStage.Item> items = new ArrayList<>();
            // The band's lines, as placeGrid placed them: an item stands in its own lines.
            com.termux.app.controlbar.dock.DockGrid linesGrid = DockButtonRows.lines(row, band.top, band.bottom, gap);
            for (com.termux.app.controlbar.dock.DockItem item : row.itemsOf(page)) {
                if (item.first() < 0 || item.end() > cells || item.lineEnd() > row.lines()) continue;
                com.termux.app.controlbar.dock.DockGrid.Span span = cellsGrid.span(item);
                com.termux.app.controlbar.dock.editor.DockEditorStage.Box bounds = stageBox(span.from,
                    linesGrid.from(item.line()), span.to, linesGrid.to(item.line(), item.height()), dx, dy);
                // What the Dock draws for it at rest: the ring the editor puts on it is exactly that.
                boolean elsewhere = drawnElsewhere(i, item);
                float radius = elsewhere ? -1f : drawnShape(item, span.from, span.to, mStageShape);
                com.termux.app.controlbar.dock.editor.DockEditorStage.Box drawn = radius < 0f ? bounds
                    : stageBox(mStageShape.left, mStageShape.top, mStageShape.right, mStageShape.bottom, dx, dy);
                items.add(new com.termux.app.controlbar.dock.editor.DockEditorStage.Item(
                    com.termux.app.controlbar.dock.edit.DockEdit.Spot.of(index, page, item.first(), item.line()),
                    bounds, item.width(), item.height(), drawn, radius,
                    com.termux.app.controlbar.dock.edit.DockEdit.leastWidth(item), elsewhere));
            }
            rows.add(new com.termux.app.controlbar.dock.editor.DockEditorStage.Row(index,
                stageBox(band.left, band.top, band.right, band.bottom, dx, dy), page, pageCount, items,
                row.lines()));
        }
        List<com.termux.app.controlbar.dock.editor.DockEditorStage.NewRow> newRows = new ArrayList<>(mStageNewRows.size());
        for (int i = 0; i < mStageNewRows.size(); i++) {
            RectF place = mStageNewRows.get(i);
            newRows.add(new com.termux.app.controlbar.dock.editor.DockEditorStage.NewRow(mStageNewRowsBefore.get(i),
                stageBox(place.left, place.top, place.right, place.bottom, dx, dy)));
        }
        com.termux.app.controlbar.dock.editor.DockEditorStage.Box card = stageBox(0f, 0f, getWidth(), height, dx, dy);
        return new com.termux.app.controlbar.dock.editor.DockEditorStage.Geometry(card,
            cardStandsApart() ? stageBox(0f, mApartDockTop, getWidth(), height, dx, dy) : card, rows, newRows);
    }

    /**
     * Whether the board's Dock card starts under the room left above it. A top row that holds
     * something needs a clip of two shapes, which Android cuts from 13 on; before, the card runs up
     * over the top row and the room between, and the Dock's box (its grip on top) is that card.
     */
    private boolean cardStandsApart() {
        return !Float.isNaN(mApartDockTop)
            && (!mApartTopHolds || android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.TIRAMISU);
    }

    /**
     * Where each block's drawing stands, by {@link #copyKey}. The board stands the rows of both keyboard
     * states at once, so a block may be there twice (Apps always, and again while typing), and but for the
     * status items each kind has one drawing: the copy placed last has it.
     */
    private final java.util.Map<com.termux.app.controlbar.dock.DockBlock, Long> mDrawnCopies =
        new java.util.EnumMap<>(com.termux.app.controlbar.dock.DockBlock.class);

    /** One item of the grid's row {@code row}, by its place. */
    private static long copyKey(int row, @NonNull com.termux.app.controlbar.dock.DockItem item) {
        return ((long) row << 40) | ((long) item.line() << 20) | item.first();
    }

    /** Whether {@code item} of the grid's row {@code row} draws nothing because another copy of it has the drawing. */
    private boolean drawnElsewhere(int row, @NonNull com.termux.app.controlbar.dock.DockItem item) {
        if (!item.isBlock() || StatusItemCells.holds(item.block())) return false;
        Long drawn = mDrawnCopies.get(item.block());
        return drawn != null && drawn != copyKey(row, item);
    }

    /** Scratch for an item's drawn shape while the editor's geometry is built. */
    private final RectF mStageShape = new RectF();

    /**
     * The shape the Dock draws {@code item} as at rest (it spans {@code from} to {@code to} along its
     * row), into {@code out}, from the very rects and corners the drawing reads; returns its corner,
     * or -1 when nothing of it is drawn here (the ring then takes its cells). A key: its cap or its
     * part of a pill; a tool: its part of a pill, else the disc it is lit in; a block: what its drawer
     * draws (the deck's plane, the place badge, reel or capsule, the reading pill, Home's pages
     * track); Status: its drawn pieces together, at the smallest of their corners.
     */
    private float drawnShape(@NonNull com.termux.app.controlbar.dock.DockItem item, float from, float to,
                             @NonNull RectF out) {
        if (item.isBlock()) return blockShape(item, out);
        int drawnAt = mButtonItems.indexOf(item);
        if (drawnAt >= 0 && drawnAt < mButtonCells.size()) {
            return mButtonDrawer.restShape(drawnAt, mButtonCells.get(drawnAt), mButtonPills, item, mButtonArt, out);
        }
        // A tool's button was taken into the tool cells (takeToolButtons): the cell in its span.
        for (int i = 0; i < mToolCells.size(); i++) {
            RectF cell = mToolCells.get(i);
            if (cell.centerX() <= from || cell.centerX() >= to) continue;
            com.termux.app.controlbar.dock.DockButton button = item.button();
            if (button == null || DockButtonLook.toolOf(button.tap()) != mToolOrder.get(i)) continue;
            float part = DockButtonDrawer.pillPart(cell, mButtonPills, dp(DockButtonLook.PLATE_DP), out);
            return part >= 0f ? part : mTools.litShape(i, out);
        }
        return -1f;
    }

    /** {@link #drawnShape} for a block. */
    private float blockShape(@NonNull com.termux.app.controlbar.dock.DockItem item, @NonNull RectF out) {
        com.termux.app.controlbar.dock.DockBlock block = item.block();
        return pieceShape(block, block == com.termux.app.controlbar.dock.DockBlock.PLACE, out);
    }

    /** One block's drawn shape as placed ({@code own}: a Place block of its own, the reel); -1 when it draws nothing. */
    private float pieceShape(@NonNull com.termux.app.controlbar.dock.DockBlock block, boolean own, @NonNull RectF out) {
        ControlBarRows rows = placedRows();
        boolean home = rows != null && rows.home;
        float corner = -1f;
        switch (block) {
            case PINNED_APPS:
                if (!mDeckShown) break;
                out.set(mDeck.plateLeft, mDeck.deckTop, mDeck.deckRight, mDeck.deckBottom);
                corner = mDeck.radiusPx;
                break;
            case FREQUENT_APPS:
                if (!mFrequent.onDeck()) break;
                out.set(mFrequent.geometry.plateLeft, mFrequent.geometry.deckTop, mFrequent.geometry.deckRight,
                    mFrequent.geometry.deckBottom);
                corner = mFrequent.geometry.radiusPx;
                break;
            case PLACE:
                if (own && mReelOn) {
                    out.set(mReelDrawer.rect());
                    corner = mReelDrawer.cornerPx();
                } else if (home) {
                    out.set(mBadge);
                    corner = mPlace.badgeCornerPx();
                } else if (mCapsule.shown()) {
                    out.set(mCapsule.capsule);
                    corner = mCapsule.capsuleCornerPx();
                }
                break;
            case MARKS:
                if (home && mStrip.count() > 0) {
                    // Home's pages track, as PagePill draws it.
                    float height = PageSegments.heightPx(mStripBandTo - mStripBandFrom, mKit.density);
                    float top = PageSegments.top((mStripBandFrom + mStripBandTo) / 2f, height);
                    PageSegments.track(mStripStart, mStripStart + stripShownPx(), top, height, mStageEdges);
                    out.set(mStageEdges[0], mStageEdges[1], mStageEdges[2], mStageEdges[3]);
                    corner = height / 2f;
                } else if (!home && mCapsule.shown()) {
                    out.set(mCapsule.capsule);
                    corner = mCapsule.capsuleCornerPx();
                }
                break;
            default:
                break;
        }
        return corner >= 0f && !out.isEmpty() ? corner : -1f;
    }

    /** Scratch for Home's pages track while the editor's geometry is built. */
    private final float[] mStageEdges = new float[4];
    /** Where this view stood in the editor's coordinates when its geometry was last built. */
    private int mStageViewX;
    private int mStageViewY;

    /**
     * Draws this Dock as it stands now into {@code canvas} with the editor's point ({@code left},
     * {@code top}) at the canvas's origin: the carried item's picture, drawn once per carry. Only the
     * parts the Dock stands on its ground are drawn, not the ground (its glass and tint): the picture
     * carries nothing behind it.
     */
    boolean drawStagedPart(int left, int top, @NonNull android.graphics.Canvas canvas) {
        if (!mStaged || getWidth() <= 0 || mRows == null) return false;
        int saved = canvas.save();
        canvas.translate(mStageViewX - left, mStageViewY - top + roomTopPx());
        drawContent(canvas);
        canvas.restoreToCount(saved);
        return true;
    }

    @NonNull
    private static com.termux.app.controlbar.dock.editor.DockEditorStage.Box stageBox(float left, float top,
                                                                                    float right, float bottom,
                                                                                    float dx, float dy) {
        return new com.termux.app.controlbar.dock.editor.DockEditorStage.Box(Math.round(left + dx),
            Math.round(top + dy), Math.round(right + dx), Math.round(bottom + dy));
    }

    /** Whether two geometries answer alike: the card, and every row and item. */
    static boolean sameGeometry(@NonNull com.termux.app.controlbar.dock.editor.DockEditorStage.Geometry a,
                                @NonNull com.termux.app.controlbar.dock.editor.DockEditorStage.Geometry b) {
        if (a == b) return true;
        if (!a.card.equals(b.card) || !a.dock.equals(b.dock) || a.rows.size() != b.rows.size()
            || !a.newRows.equals(b.newRows)) return false;
        for (int i = 0; i < a.rows.size(); i++) {
            com.termux.app.controlbar.dock.editor.DockEditorStage.Row x = a.rows.get(i);
            com.termux.app.controlbar.dock.editor.DockEditorStage.Row y = b.rows.get(i);
            if (x.index != y.index || x.page != y.page || x.pageCount != y.pageCount || !x.bounds.equals(y.bounds)
                || x.lines != y.lines || x.items.size() != y.items.size()) {
                return false;
            }
            for (int k = 0; k < x.items.size(); k++) {
                com.termux.app.controlbar.dock.editor.DockEditorStage.Item p = x.items.get(k);
                com.termux.app.controlbar.dock.editor.DockEditorStage.Item q = y.items.get(k);
                if (!p.spot.equals(q.spot) || !p.bounds.equals(q.bounds) || p.width != q.width
                    || !p.drawn.equals(q.drawn) || p.drawnRadius != q.drawnRadius
                    || p.elsewhere != q.elsewhere) return false;
            }
        }
        return true;
    }

    /**
     * The rows whose blocks are placed and drawn: the staged place's while the editor stages a
     * layout on the grid, else the front's. A rail keeps today's rail and the front's rows.
     */
    @Nullable
    ControlBarRows placedRows() {
        return mStaged && mStageRows != null && !mKit.form.isRail() ? mStageRows : mRows;
    }

    /** Whether {@code block} is a capsule of app icons: the pinned ones or the frequent ones. */
    private static boolean isApps(@NonNull com.termux.app.controlbar.dock.DockBlock block) {
        return block == com.termux.app.controlbar.dock.DockBlock.PINNED_APPS
            || block == com.termux.app.controlbar.dock.DockBlock.FREQUENT_APPS;
    }

    /** Whether the pinned apps, or the frequent ones, stand among {@code items} on exactly {@code item}'s lines. */
    private static boolean besideApps(@NonNull List<com.termux.app.controlbar.dock.DockItem> items,
                                      @NonNull com.termux.app.controlbar.dock.DockItem item) {
        for (com.termux.app.controlbar.dock.DockItem other : items) {
            if (other != item && other.isBlock()
                    && isApps(other.block())
                    && other.line() == item.line() && other.height() == item.height()) {
                return true;
            }
        }
        return false;
    }

    /**
     * The one-line groups placed from {@code from} on that stand on the line from {@code top} to
     * {@code bottom}, where the pinned apps or the frequent ones just took their place as
     * {@code deck}, wear the apps' capsule's height and corner.
     */
    private void matchAppsLine(@NonNull AppDeckLayout.Geometry deck, int from, float top, float bottom) {
        for (int i = from; i < mButtonPills.size(); i++) {
            RectF pill = mButtonPills.get(i);
            if (!(pill instanceof DockPlate) || ((DockPlate) pill).lines != 1) continue;
            if (Math.abs(pill.top - top) > 0.5f || Math.abs(pill.bottom - bottom) > 0.5f) continue;
            ((DockPlate) pill).matchApps(deck.deckTop, deck.deckBottom, deck.radiusPx);
        }
    }

    /**
     * Places a changed layout on its grid (ADR 0051, {@link DockPlacement.Case#CHANGED}): every row
     * shown, top to bottom from the card's padding, each at the height {@link DockButtonRows}
     * gives it; buttons at their cells as button rows place them (a tool's button as the tool's
     * own cell), and each block in the rectangle of its cells at its own size there, as the fixed
     * rows draw it: Home's place chip from the span's start, a Workspace's capsule from its start
     * at most the span long, the marks along the span, the readings at its end, the app deck
     * filling it. The A–Z item stands in its cells like any block, as tall as its line (a row of
     * the item alone is the letters' thin band); the letters themselves are the engine's view, laid
     * over those cells ({@link #azItem}). The rows' band is where buttons take a press; a
     * press beside them falls through to the blocks.
     */
    /**
     * Grid row {@code index}'s height, px. In the top spot a row is never taller than the capsule:
     * the pinned apps' band shrinks to it.
     */
    private float gridRowPx(boolean typing, int index) {
        float px = dp(mButtonRows.gridRowDp(typing, index));
        // In the top spot the row is the band: no air above or below it (StatusPlacement#topBarHeightPx).
        return mTopSpot != null && getHeight() > 0 ? Math.min(px, topBandPx()) : px;
    }

    /** The board's top row standing apart (DockButtonRows#splitsTop), content px; empty when it does not. */
    private final RectF mApartTop = new RectF();
    /** How many lines that top row has. */
    private int mApartTopLines = 1;
    /** Whether that top row holds anything: it then wears the top bar's capsule, else the editor's dashed outline. */
    private boolean mApartTopHolds;
    /** Where the Dock's card starts under a top row standing apart, content px; NaN when none does. */
    private float mApartDockTop = Float.NaN;

    /** The camera's gap across the top spot, its own x ({@link TopBarCamera}); equal when it has none. */
    private int mGapFromPx;
    private int mGapToPx;
    /** {@link #rowGrid}'s runs: each item's and plate's first cell and end, {@link #mRunCount} of them. */
    @NonNull private int[] mRunFirsts = new int[16];
    @NonNull private int[] mRunEnds = new int[16];
    private int mRunCount;
    /** Whether the part before the camera's gap, and the part after it, hold anything: a card each. */
    private boolean mCardBefore;
    private boolean mCardAfter;

    /**
     * The camera's gap across the top spot, in its own x, from {@code fromPx} to {@code toPx}
     * (equal for none): its cells stand either side of it, its glass as a card each side. Compares
     * first: placed again only on a change.
     */
    void setCameraGap(int fromPx, int toPx) {
        int from = Math.max(0, fromPx);
        int to = Math.max(from, toPx);
        if (to <= from) {
            from = 0;
            to = 0;
        }
        if (from == mGapFromPx && to == mGapToPx) return;
        mGapFromPx = from;
        mGapToPx = to;
        place();
        invalidate();
    }

    /**
     * The grid {@code row}'s cells stand on from {@code left} to {@code right}: across the camera's
     * gap while the top spot has one, its cards' padding ({@code side}) kept at the gap as at the
     * ends, split where no item or plate is cut ({@link TopBarCamera#splitCell}). Gathers the
     * row's runs into {@link #mRunFirsts} and {@link #mRunEnds} for the cards' count.
     */
    @NonNull
    private com.termux.app.controlbar.dock.DockGrid rowGrid(@NonNull com.termux.app.controlbar.dock.DockRow row,
                                                           float left, float right, float gap, float side) {
        int units = com.termux.app.controlbar.dock.DockLayout.UNITS;
        mRunCount = 0;
        if (mTopSpot == null || mGapToPx <= mGapFromPx) {
            return new com.termux.app.controlbar.dock.DockGrid(left, right, gap, units);
        }
        int page = DockPages.rowPage(row, mDockPage);
        for (com.termux.app.controlbar.dock.DockItem item : row.itemsOf(page)) {
            if (!item.isBlock()) addRun(item.first(), item.end());
        }
        for (com.termux.app.controlbar.dock.DockItem item : row.itemsOf(0)) {
            if (item.isBlock()) addRun(item.first(), item.end());
        }
        for (com.termux.app.controlbar.dock.DockGroup group : row.trimOf(page).groups()) {
            addRun(group.first(), group.end());
        }
        float gapFrom = mGapFromPx - side;
        float gapTo = mGapToPx + side;
        int split = TopBarCamera.splitCell(mRunFirsts, mRunEnds, mRunCount, units, gapFrom - left, right - gapTo);
        return com.termux.app.controlbar.dock.DockGrid.holed(left, right, gap, units, gapFrom, gapTo, split);
    }

    private void addRun(int first, int end) {
        if (first < 0 || end <= first) return;
        if (mRunCount == mRunFirsts.length) {
            mRunFirsts = java.util.Arrays.copyOf(mRunFirsts, mRunCount * 2);
            mRunEnds = java.util.Arrays.copyOf(mRunEnds, mRunCount * 2);
        }
        mRunFirsts[mRunCount] = first;
        mRunEnds[mRunCount] = end;
        mRunCount++;
    }

    /** The board's place for a new row at {@code y}, making row {@code before}; where the next thing starts. */
    private float placeNewRow(float y, float left, float right, int before) {
        float room = dp(before == com.termux.app.controlbar.dock.edit.DockEdit.UNDER_TOP ? mButtonRows.newTopRoomDp()
            : mButtonRows.newRowRoomDp());
        if (room <= 0f) return y;
        float air = dp(DockButtonRows.NEW_ROW_AIR_DP);
        mStageNewRows.add(new RectF(left, y + air, right, y + room - air));
        mStageNewRowsBefore.add(before);
        return y + room;
    }

    /** {@code side} is the padding at the row's ends, {@code gapSide} beside the camera's gap. */
    private void placeGrid(@NonNull ControlBarRows rows, int width, float startY, float side, float gapSide) {
        boolean typing = placedTyping();
        List<com.termux.app.controlbar.dock.DockRow> grid = mButtonRows.gridRows(typing);
        mFrequentPageAsked = endsWithFrequent(grid);
        boolean apart = mButtonRows.splitsTop(typing);
        float apartDockTop = Float.NaN;
        mApartTop.setEmpty();
        mApartTopHolds = false;
        float cardPad = dp(ControlBarPlacement.PAD_DP);
        float left = side;
        float right = width - side;
        float gap = dp(DockButtonRows.CELL_GAP_DP);
        float tool = dp(TOOL_DP);
        boolean cardBefore = false;
        boolean cardAfter = false;
        // A Workspace's window pips stand in its capsule when the layout shows one.
        // The Place block on its own is the Workspaces reel, which carries no pips: the marks draw theirs.
        boolean capsule = !rows.home && gridHolds(grid, com.termux.app.controlbar.dock.DockBlock.PLACE)
            && !gridHoldsOwnPlace(grid);
        float y = startY;
        float pressEnd = startY;
        // The board's first place for a new row stands over the Dock's own first row.
        if (!apart) y = placeNewRow(y, left, right, grid.isEmpty() ? 0 : mButtonRows.gridRowIndex(typing, 0));
        boolean staged = mButtonRows.staged();
        int givesWay = mSearchGivesWay ? giveWayRow(typing) : -1;
        for (int i = 0; i < grid.size(); i++) {
            com.termux.app.controlbar.dock.DockRow row = grid.get(i);
            mPlacingTopRow = row.isTop();
            float bottom = y + gridRowPx(typing, i);
            mStageRowRects.add(new RectF(left, y, right, bottom));
            if (i == givesWay) {
                // The terminal's app search matches stand in its band, across every cell; the Dock
                // keeps its height, so nothing above it moves.
                placeBlock(rows, com.termux.app.controlbar.dock.DockBlock.PINNED_APPS, left, right, y, bottom,
                    cardPad, tool, capsule, 1);
                y = bottom;
                if (!row.holdsOnlyAz()) pressEnd = y;
                continue;
            }
            int placed = mButtonItems.size();
            int pillsBefore = mButtonPills.size();
            // The row's cells, round the camera's gap while the top spot has one (TopBarCamera).
            com.termux.app.controlbar.dock.DockGrid cellsGrid = rowGrid(row, left, right, gap, gapSide);
            int split = cellsGrid.splitCell();
            if (split >= 0) {
                cardBefore |= TopBarCamera.holdsBefore(mRunFirsts, mRunCount, split);
                cardAfter |= TopBarCamera.holdsAfter(mRunEnds, mRunCount, split);
            }
            placeRow(row, cellsGrid, left, right, y, bottom, gap);
            // The row's group pills wear the piece corner from the start: what stands at their ends
            // keeps clear of their curve by it (below, StatusItemCells#padOnPlates).
            stampPlates(pillsBefore);
            // A tool's button is the tool itself, with every gesture it has (Search's slide up to
            // A–Z, Navigation's hold and flick): it joins the tool cells, not the button cells.
            takeToolButtons(placed, mToolCells, mToolOrder);
            com.termux.app.controlbar.dock.DockGrid linesGrid = DockButtonRows.lines(row, y, bottom, gap);
            mStatusRun.reset();
            int itemsBefore = mStatusItems.count();
            List<com.termux.app.controlbar.dock.DockItem> own = row.itemsOf(0);
            for (com.termux.app.controlbar.dock.DockItem item : own) {
                if (!item.isBlock() || item.first() < 0 || item.end() > com.termux.app.controlbar.dock.DockLayout.UNITS
                    || item.lineEnd() > row.lines()) {
                    continue;
                }
                mDrawnCopies.put(item.block(), copyKey(i, item));
                com.termux.app.controlbar.dock.DockGrid.Span room = cellsGrid.span(item);
                // A block stands in its own lines of the band, its air in from each side of that room
                // (DockButtonRows.ITEM_AIR_DP), so it never touches a neighbour; at the card's sides
                // the card's padding is its air.
                float air = dp(DockButtonRows.ITEM_AIR_DP);
                float airFrom = cellsGrid.startsPart(room.from) ? 0f : air;
                float airTo = cellsGrid.endsPart(room.to) ? 0f : air;
                com.termux.app.controlbar.dock.DockGrid.Span span = new com.termux.app.controlbar.dock.DockGrid.Span(
                    room.from + airFrom, Math.max(room.from + airFrom, room.to - airTo));
                float blockTop = linesGrid.from(item.line()) + air;
                float blockBottom = Math.max(blockTop, linesGrid.to(item.line(), item.height()) - air);
                // The marks stand by their content, one gap apart, after what came before
                // (StatusRun); the badge and the chip stand from their span's start.
                boolean packs = item.block() == com.termux.app.controlbar.dock.DockBlock.MARKS;
                float from = packs
                    ? mStatusRun.startPx(item.line(), item.first(), span.from, dp(StatusRun.GAP_DP))
                    : span.from;
                // Every item at a group pill's end starts past the pill's curve; the status items
                // keep theirs as they are drawn (padOnPlates), the rest stand in from it here.
                float to = span.to;
                if (!StatusItemCells.holds(item.block()) && !isApps(item.block())) {
                    float centre = (blockTop + blockBottom) / 2f;
                    from += pillEndPadPx(from, (from + to) / 2f, centre, pillsBefore, true);
                    to -= pillEndPadPx(to, (from + to) / 2f, centre, pillsBefore, false);
                    to = Math.max(from, to);
                }
                if (item.block() == com.termux.app.controlbar.dock.DockBlock.PLACE) {
                    // Beside the pinned apps on their lines the chip stands as tall as their capsule
                    // (AppDeckLayout#INSET_DP), as the groups there do (matchAppsLine): two capsules
                    // side by side are never of two heights.
                    float inset = besideApps(own, item) ? dp(AppDeckLayout.INSET_DP) : 0f;
                    placeReel(rows, item, from, to, blockTop + inset, Math.max(blockTop + inset, blockBottom - inset));
                } else if (isApps(item.block())) {
                    // The apps' capsule keeps the Dock's gap from whatever stands beside it in its
                    // row, and the groups on its line wear its height and corner: two capsules
                    // side by side, never touching, never of two heights.
                    // Their neighbour keeps its own air, so the apps keep the rest of the gap.
                    float inner = dp(INNER_GAP_DP) - air;
                    float appsFrom = !cellsGrid.startsPart(room.from) ? room.from + inner : span.from;
                    float appsTo = !cellsGrid.endsPart(room.to) ? room.to - inner : span.to;
                    boolean pins = item.block() == com.termux.app.controlbar.dock.DockBlock.PINNED_APPS;
                    if (pins) {
                        placeBlock(rows, item.block(), appsFrom, Math.max(appsFrom, appsTo), blockTop, blockBottom,
                            cardPad, tool, capsule, item.height());
                    } else {
                        placeFrequent(appsFrom, Math.max(appsFrom, appsTo), blockTop, blockBottom, tool,
                            item.height());
                    }
                    // Group plates stand the line's height less their air above and below (none in
                    // the Dock, their own in the top bar: plateLineAirPx).
                    float lineAir = plateLineAirPx();
                    matchAppsLine(pins ? mDeck : mFrequent.geometry, pillsBefore,
                        linesGrid.from(item.line()) + lineAir, linesGrid.to(item.line(), item.height()) - lineAir);
                } else {
                    placeBlock(rows, item.block(), from, to, blockTop, blockBottom, cardPad, tool,
                        capsule, item.height());
                    if (StatusItemCells.holds(item.block())) mStatusItems.sizeLast(item, getResources().getDisplayMetrics().density);
                }
                if (item.block().isStatus()) {
                    // An item of its own fills its cells; the chip, the marks and the cluster end where they drew.
                    mStatusRun.drew(item.line(), item.first(), item.end(),
                        StatusItemCells.holds(item.block()) ? span.to : statusDrawnEnd(item.block(), capsule));
                }
            }
            // Placed after the apps, whose capsule a plate on their line wears: its corner is known now.
            mStatusItems.padOnPlates(itemsBefore, mButtonPills, pillsBefore, dp(DockButtonLook.PLATE_DP));
            if (mKit.dressed() && !rows.home) {
                mStatusItems.placeWindows(itemsBefore, mButtonPills, pillsBefore, dp(DockButtonRows.ITEM_AIR_DP), gap, false);
            }
            y = bottom;
            if (!row.holdsOnlyAz()) pressEnd = y;
            if (apart && i == 0) {
                mApartTop.set(left, y - gridRowPx(typing, i), right, y);
                mApartTopHolds = DockPlacement.hasItems(row);
                mApartTopLines = Math.max(1, row.lines());
                y = placeNewRow(y, left, right, com.termux.app.controlbar.dock.edit.DockEdit.UNDER_TOP);
                y += dp(DockButtonRows.TOP_APART_DP);
                apartDockTop = y - dp(ControlBarPlacement.PAD_DP);
                y = placeNewRow(y, left, right, grid.size() > 1 ? mButtonRows.gridRowIndex(typing, 1) : 0);
            } else {
                y = placeNewRow(y, left, right, mButtonRows.gridRowIndex(typing, i) + 1);
            }
        }
        if (!java.util.Objects.equals(apartDockTop, mApartDockTop)) {
            mApartDockTop = apartDockTop;
            invalidateOutline();
        } else if (apart) {
            invalidateOutline();
        }
        mPlacingTopRow = false;
        fillFrequent();
        // The top spot's glass stands as cards round the camera's gap, one per side that holds anything.
        mCardBefore = cardBefore;
        mCardAfter = cardAfter;
        if (mTopSpot != null) mTopSpot.setCards(mGapToPx > mGapFromPx, cardBefore, cardAfter, mGapFromPx, mGapToPx);
        // The press band is the rows' own: the letters' thin band at the foot is not one of them.
        if (!grid.isEmpty()) mButtonsBand.set(left, startY, right, pressEnd);
        if (mAzPlaced != null) mAzPlaced.run();
        if (mPlacedListener != null) mPlacedListener.run();
        updateCapsuleRadii();
        mButtonDrawer.setNames(mNames);
        if (!mButtonItems.isEmpty()) mButtonDrawer.prepare(mButtonItems, mButtonCells, mButtonPills);
    }

    /**
     * Places the layout in front down the rail (landscape): each row shown is a column as thick as
     * its band on the grid, the first row the furthest from the rail's outer side, its lines lanes side by
     * side across it ({@link DockButtonRows#across}), and its cells run from the rail's top to its bottom.
     * Buttons stand at their cells as on the grid; the place, the marks, the pinned apps and an older
     * readings cluster stand in their span as the rail draws them (along its length); a status item fills its cell. The A-Z item runs down its cells and its rows
     * do not turn pages: each shows the page in front. Where the rail scrolls ({@link RailScroll}) its
     * cells run on past its bottom.
     */
    private void placeGridRail(@NonNull ControlBarRows rows, int width, int height) {
        boolean typing = placedTyping();
        List<com.termux.app.controlbar.dock.DockRow> grid = mButtonRows.gridRows(typing);
        mFrequentPageAsked = endsWithFrequent(grid);
        // No top row stands apart at the side: the editor's, on a Dock that lay, cuts nothing off this one.
        mApartTop.setEmpty();
        mApartTopHolds = false;
        if (!Float.isNaN(mApartDockTop)) {
            mApartDockTop = Float.NaN;
            invalidateOutline();
        }
        float cardPad = dp(ControlBarPlacement.PAD_DP);
        // A smaller Dock is thinner, not shorter: its ends keep their air, clear of the card's corners.
        float side = Math.max(dp(SIDE_PAD_DP), SIDE_PAD_DP * mKit.screenDensity);
        float top = side;
        float bottom = height - side;
        float gap = dp(DockButtonRows.CELL_GAP_DP);
        boolean capsule = !rows.home && gridHolds(grid, com.termux.app.controlbar.dock.DockBlock.PLACE)
            && !gridHoldsOwnPlace(grid);
        float x = cardPad;
        int givesWay = mSearchGivesWay ? giveWayRow(typing) : -1;
        // Too short for its buttons even closed up, the rail keeps them at their size and scrolls.
        float room = bottom - top;
        float thumb = RAIL_BUTTON_LEAST_DP * mKit.screenDensity;
        DockButtonRows.RailFit fit = new DockButtonRows.RailFit(room, Math.max(thumb, dp(RAIL_CELL_MIN_DP)),
            Math.max(thumb, dp(ToolDrawer.TOOL_ICON_DP)), Math.max(thumb, dp(DockButtonLook.APP_ICON_DP)));
        float length = mButtonRows.railLength(typing, mDockPage, givesWay, fit);
        mRail.fit(length - room, fit.scrolled, dp(RAIL_FADE_DP));
        bottom = top + length;
        for (int i = 0; i < grid.size(); i++) {
            com.termux.app.controlbar.dock.DockRow row = grid.get(i);
            float right = Math.min(width - cardPad,
                x + mButtonRows.railColumnDp(typing, i, mRailScale) * mKit.screenDensity);
            float centre = (x + right) / 2f;
            float tool = Math.min(dp(TOOL_DP), right - x);
            if (i == givesWay) {
                // The matches run down the column the whole rail long, as the pins would.
                placeLine(rows.withToolsOnly(ControlBarTool.PINNED_APPS), RAIL_TOOLS, true, centre, tool, top, bottom);
                x = right;
                continue;
            }
            int placed = mButtonItems.size();
            int page = DockPages.rowPage(row, mDockPage);
            // A short rail (typing in landscape) keeps each button its room; the deck shows fewer.
            com.termux.app.controlbar.dock.DockGrid along =
                mButtonRows.railGrid(row, page, top, bottom, gap, fit);
            mButtonRows.placeDown(row, page, x, right, along, gap, dp(DockButtonRows.ITEM_AIR_DP),
                mButtonItems, mButtonCells, mButtonPills);
            takeToolButtons(placed, mToolCells, mToolOrder, true);
            for (com.termux.app.controlbar.dock.DockItem item : row.itemsOf(0)) {
                if (!item.isBlock() || item.first() < 0 || item.end() > com.termux.app.controlbar.dock.DockLayout.UNITS) continue;
                com.termux.app.controlbar.dock.DockGrid.Span span = along.span(item);
                com.termux.app.controlbar.dock.DockGrid.Span across = mButtonRows.across(row, item, x, right, gap);
                float middle = (across.from + across.to) / 2f;
                float thick = Math.min(tool, across.length());
                switch (item.block()) {
                    case PLACE:
                        placeLine(rows, RAIL_PLACE, true, middle, thick, span.from, span.to);
                        break;
                    case MARKS:
                        // Beside a Workspace's capsule its pips stand there.
                        if (capsule) break;
                        mStripBandFrom = middle - thick / 2f;
                        mStripBandTo = middle + thick / 2f;
                        placeLine(rows, RAIL_MARKS, true, middle, thick, span.from, span.to);
                        break;
                    case PINNED_APPS:
                        placeLine(rows.withToolsOnly(ControlBarTool.PINNED_APPS), RAIL_TOOLS, true, middle, thick,
                            span.from, span.to);
                        break;
                    case FREQUENT_APPS:
                        mFrequent.placeDown(middle, thick, dp(INNER_GAP_DP), span.from, span.to);
                        break;
                    case AZ:
                        // The letters turn with the column: they run down its cells.
                        mAzItem.set(across.from, span.from, across.to, span.to);
                        break;
                    default:
                        placeBlock(rows, item.block(), across.from, across.to, span.from, span.to, cardPad, thick, capsule, 1);
                        if (StatusItemCells.holds(item.block())) {
                            mStatusItems.sizeLast(item, mKit.density);
                        }
                        break;
                }
            }
            x = right;
        }
        if (mKit.dressed() && !rows.home) {
            mStatusItems.placeWindows(0, mButtonPills, 0, 0f, gap, true);
            for (int i = 0; i < mButtonPills.size(); i++) {
                RectF plate = mButtonPills.get(i);
                if (plate instanceof DockPlate) ((DockPlate) plate).fillsColumn = holdsReadingsOnly(plate);
            }
        }
        // The columns' band is where buttons take a press, all along the rail.
        if (x > cardPad) mButtonsBand.set(cardPad, top, x, bottom);
        if (mAzPlaced != null) mAzPlaced.run();
        if (mPlacedListener != null) mPlacedListener.run();
        updateCapsuleRadii();
        // Names stand under icons across a bar; a rail's cells have no room for them.
        mButtonDrawer.setNames(false);
        if (!mButtonItems.isEmpty()) mButtonDrawer.prepare(mButtonItems, mButtonCells, mButtonPills);
    }

    /** The one-zone lines a rail column places a block as ({@link #placeLine}). */
    private static final List<ControlBarRows.Zone> RAIL_PLACE = Collections.singletonList(ControlBarRows.Zone.PLACE);
    private static final List<ControlBarRows.Zone> RAIL_MARKS = Collections.singletonList(ControlBarRows.Zone.MARKS);
    private static final List<ControlBarRows.Zone> RAIL_TOOLS = Collections.singletonList(ControlBarRows.Zone.TOOLS);

    /** Where the status block just placed ends as drawn, px; NaN when it drew nothing. */
    private float statusDrawnEnd(@NonNull com.termux.app.controlbar.dock.DockBlock block, boolean capsule) {
        switch (block) {
            case PLACE:
                return mBadge.isEmpty() ? Float.NaN : mBadge.right;
            case MARKS:
                // Beside a Workspace's capsule the pips stand in it: the marks' span draws nothing.
                if (capsule) return Float.NaN;
                if (mStrip.count() <= 0) return mAssistantMark.isEmpty() ? Float.NaN : mAssistantMark.right;
                // A folded item ends at its "+n".
                return mMarksMore.isEmpty() ? mStripStart + stripShownPx() : mMarksMore.right;
            default:
                return Float.NaN;
        }
    }

    /** The group pills from {@code from} on wear the bar's piece corner ({@link ControlBarPlacement#pieceCornerPx}). */
    private void stampPlates(int from) {
        float corner = pieceCornerPx(topCornerPx(), Float.MAX_VALUE);
        for (int p = Math.max(0, from); p < mButtonPills.size(); p++) {
            RectF pill = mButtonPills.get(p);
            if (pill instanceof DockPlate) ((DockPlate) pill).cornerPx = corner;
        }
    }

    /**
     * How far an item's {@code edgePx} (its start when {@code start}, else its end) stands in from
     * the round end of the group pill it stands in (from {@code pillsFrom}), px: {@link
     * DockPlate#endPadPx} of the pill's corner where the item's edge is the pill's end, else 0.
     */
    private float pillEndPadPx(float edgePx, float centreX, float centreY, int pillsFrom, boolean start) {
        for (int p = Math.max(0, pillsFrom); p < mButtonPills.size(); p++) {
            RectF pill = mButtonPills.get(p);
            if (!pill.contains(centreX, centreY)) continue;
            float past = start ? pill.left - edgePx : edgePx - pill.right;
            return DockPlate.padAtEnd(past,
                DockPlate.endPadPx(DockButtonDrawer.pillShape(pill, dp(DockButtonLook.PLATE_DP), mPillEndShape)));
        }
        return 0f;
    }

    @NonNull private final RectF mPillEndShape = new RectF();

    /** Whether the grid row being placed is the top row ({@link #placeBlock} on the editor's board). */
    private boolean mPlacingTopRow;

    /**
     * One block of a grid row in its span: {@code from} to {@code to} along the row, {@code top}
     * to {@code bottom} across it.
     */
    private void placeBlock(@NonNull ControlBarRows rows, @NonNull com.termux.app.controlbar.dock.DockBlock block,
                            float from, float to, float top, float bottom, float cardPad, float tool,
                            boolean capsule, int appsLines) {
        float centre = (top + bottom) / 2f;
        float room = Math.max(0f, to - from);
        // At most its line's room: the line stands its air in from each neighbour.
        float badge = Math.min(dp(BADGE_HEIGHT_DP), Math.max(0f, bottom - top));
        switch (block) {
            case PLACE:
                if (rows.home) {
                    mBadge.set(from, centre - badge / 2f, from + room,
                        centre + badge / 2f);
                    mPlace.fitBadge(rows);
                    mPillGapPx = ControlBarPlacement.edgeGapPx(cardPad, bottom - top, badge);
                } else {
                    // The Workspaces capsule: as long as it needs, at most its span.
                    float length = placeCapsule(rows, false, centre, tool, from, room);
                    mBadge.set(cell(false, centre, ControlBarRows.Zone.TOOLS, tool, from, from + length));
                    mPlace.unfitBadge();
                }
                break;
            case MARKS: {
                // Where a Workspace's capsule shows, its pips stand there and the strip's geometry
                // is the capsule's (placeCapsule), in whichever order the rows come: this span is
                // left as room.
                if (capsule) break;
                mStripBandFrom = top;
                mStripBandTo = bottom;
                mStripStart = from;
                mStripRoom = room;
                mStripRail = false;
                // Home's numbered segments show only with more than one Home page.
                int shown = rows.home && !PageSegments.shown(rows.marks.size()) ? 0 : rows.marks.size();
                float band = bottom - top;
                float cell = rows.home ? mMarks.segmentCellPx(rows.homePageMarks())
                    : WindowPips.leastCellPx(band, mKit.density);
                float markGap = dp(MARK_GAP_DP);
                if (rows.home) {
                    // Home's pages spread over the item: each segment takes its share, up to a tab's width.
                    if (shown > 0) cell = Math.max(cell, Math.min(dp(WindowPips.TAB_MOST_DP), (room - markGap * (shown - 1)) / shown));
                    mStrip = pagesStrip(shown, cell, cell, markGap);
                } else {
                    // The Assistant's icon stands first, in a cell of its own: one spot leads to it however many
                    // windows share the rest.
                    float lead = rows.assistantFirst ? WindowPips.leadPx(room, pipCell(), cell, markGap) : 0f;
                    if (lead > 0f) {
                        // Its cell reaches so far into the gap before the item that it stands in the middle between
                        // what comes before it and the first window's fill.
                        mAssistantMark.set(Math.max(0f, from - dp(StatusRun.GAP_DP - MARK_GAP_DP - PageSegments.TRACK_PAD_DP)), top,
                            from + pipCell(), bottom);
                        room -= lead;
                        mStripStart = from + lead;
                        mStripRoom = room;
                    }
                    // A Workspace's window marks: as many as the item holds, the rest a "+n" after them.
                    WindowPips.Fold fold = WindowPips.fold(shown, rows.litIndex(), room, cell, markGap);
                    mPipFirst = fold.first;
                    shown = fold.shown;
                    if (fold.hidden != mMarksHidden || mMarksMoreLabel.isEmpty()) {
                        mMarksMoreLabel = fold.hidden > 0 ? WorkspaceCapsuleDrawer.moreLabel(fold.hidden) : "";
                    }
                    mMarksHidden = fold.hidden;
                    // The folded panes' state shows on the "+n", as on the capsule's.
                    WindowStateMark hiddenState = WindowStateMark.NONE;
                    for (int i = 0; i < rows.marks.size(); i++) {
                        if (i >= fold.first && i < fold.first + fold.shown) continue;
                        hiddenState = WindowStateMark.fold(hiddenState, rows.marks.get(i).state);
                    }
                    mMarksMoreState = hiddenState;
                    // Dots and cards spread over the item's spare width; tabs wrap their names (below).
                    float more = fold.hidden > 0 ? pipCell() + markGap : 0f;
                    cell = WindowPips.spreadCellPx(shown, room - more, markGap, cell, band, mKit.density);
                    if (WindowPips.form(cell, band, mKit.density) == WindowPips.Form.TAB) {
                        // A tab wraps its glyph and name, up to a most past which the name is cut.
                        if (mTabWants.length < shown) {
                            mTabWants = new float[shown];
                            mTabWidths = new float[shown];
                        }
                        for (int w = 0; w < shown; w++) {
                            mTabWants[w] = mPips.tabWantPx(rows.marks.get(fold.first + w).label, band);
                        }
                        WindowPips.hugTabsPx(mTabWants, shown, room - more, markGap, mKit.density, mTabWidths);
                        mStrip = new MarkStrip(java.util.Arrays.copyOf(mTabWidths, shown), markGap, mStripRoom);
                    } else {
                        // Spread, the Assistant's icon takes a share as each window does: all stand equally far apart.
                        float all = room + lead - more, least = WindowPips.leastCellPx(band, mKit.density);
                        // Before cards it stays as it stands before a tab: in a card's room it would be lost.
                        if (lead > 0f && shown > 0 && WindowPips.form(cell, band, mKit.density) == WindowPips.Form.PIP
                            && WindowPips.packedPx(shown + 1, least, markGap) <= all) {
                            cell = WindowPips.spreadCellPx(shown + 1, all, markGap, least, band, mKit.density);
                            mAssistantMark.set(from, top, from + cell, bottom);
                            mStripStart = from + cell + markGap;
                            mStripRoom = Math.max(0f, from + room + lead - mStripStart);
                        }
                        mStrip = new MarkStrip(shown, cell, markGap, mStripRoom);
                    }
                    if (fold.hidden > 0) {
                        float at = mStripStart + mStrip.packedLength() + markGap;
                        mMarksMore.set(at, top, Math.min(to, at + pipCell()), bottom);
                        mStripRoom = Math.max(0f, at - markGap - mStripStart);
                    }
                }
                break;
            }
            case PINNED_APPS:
                // The deck fills its span: no leading tools and no tools pill of its own (the
                // layout's buttons beside it are those).
                // On the top row the deck is one line of icons, as many as fit, on one page: in the
                // top spot, and on the editor's board, which stands the top row in this view.
                mDeck.oneLine = mTopSpot != null || mPlacingTopRow;
                // The terminal's app search matches come and go as you type: their icons keep a size.
                mDeck.fullPage = mSearchShown;
                mDeck.arriving = mDeckOpenCell ? 1 : 0;
                // An app carried to a deck with no pins needs their page, empty as it is.
                mDeck.extraPage = showsFrequentPage() && !(mDeckOpenCell && mPinned.isEmpty());
                mDeck.place(from, to, top, bottom, tool, dp(INNER_GAP_DP), 0, 0, mPinned.size(),
                    mKit.density, mDeck.oneLine ? 0 : mAppsPerPage, appsLines);
                followDeckCorner();
                if (mDeckOpenCell) mDeck.spread(mPinned.size() + 1);
                if (mDeck.extraPage) {
                    mFrequent.placePage(mDeck, from, to, top, bottom, tool, dp(INNER_GAP_DP), appsLines, mAppsPerPage);
                    mFrequent.geometry.followCorner(topCornerPx(), pieceAirPx(), mKit.density);
                } else if (mFrequentPageAsked) {
                    mFrequent.await();
                }
                settleDeck();
                break;
            case AZ:
                // Staged for the editor: the board shows the letters in the item's cells; else the
                // engine's view stands over them.
                if (mButtonRows.staged()) mAzStage.set(from, top, to, bottom);
                else {
                    mAzItem.set(from, top, to, bottom);
                }
                break;
            default:
                // A status item of its own stands in its cells; anything else has no place here.
                if (StatusItemCells.holds(block)) mStatusItems.add(block, from, top, to, bottom);
                break;
        }
    }

    /**
     * Whether the Apps item being placed gets the frequent apps' page: it was asked for, the row holds the
     * pins and not search matches, and there is an app to show (Edit Dock shows it empty too).
     */
    private boolean showsFrequentPage() {
        return (mFrequentPageAsked || mFrequentPageLeaves && !mPicturing) && mTopSpot == null && !mPlacingTopRow
            && !mSearchShown
            && (mStaged || mFrequent.ranked());
    }

    /** The Frequent apps in their span, drawn as the Apps item is, on the same terms ({@link #mDeck}). */
    private void placeFrequent(float from, float to, float top, float bottom, float tool, int lines) {
        mDeck.oneLine = mTopSpot != null || mPlacingTopRow;
        mFrequent.place(mDeck, from, to, top, bottom, tool, dp(INNER_GAP_DP), lines);
        mFrequent.geometry.followCorner(topCornerPx(), pieceAirPx(), mKit.density);
    }

    /** The frequent apps' icons, as big as the pinned ones came out on a bar with both. */
    private void fillFrequent() {
        if (!mFrequent.onDeck()) return;
        mFrequent.fill(mDeckShown ? mDeck.shownScale() : mDeck.iconScale);
        mFrequent.settle(topCornerPx(), pieceAirPx());
    }

    /** The apps the layouts' Frequent apps items rank ({@link FrequentDeck#setRanked}). */
    void setFrequentApps(@NonNull Map<com.termux.app.controlbar.dock.DockLayoutKind, List<LauncherAppEntry>> ranked,
                         boolean fresh) {
        if (!mFrequent.setRanked(ranked, fresh) || !mFrequent.placed()) return;
        place();
        mFrequent.askBead();
        invalidate();
    }

    /** The layout whose rows the view is given: its Frequent apps are the ones shown. */
    void setFrequentKind(@NonNull com.termux.app.controlbar.dock.DockLayoutKind kind) {
        mOtherLayout = mFrequent.setKind(kind);
    }

    /** The rows being set are another layout's, so nothing in them came or went. */
    private boolean mOtherLayout;

    /** After the rows of {@link #setFrequentKind}: rows alike in both layouts did not place the item again. */
    void syncFrequentKind() {
        mOtherLayout = false;
        if (!mFrequent.stale()) return;
        place();
        invalidate();
    }

    /** Adds the Frequent apps on show ({@code AppRef#stableId}) to {@code ids}. */
    void addFrequentShown(@NonNull java.util.Set<String> ids) {
        if (!mFrequent.placed()) return;
        for (PinnedApp app : mFrequent.shown())
            if (app.entry instanceof LauncherAppEntry) ids.add(((LauncherAppEntry) app.entry).appRef.stableId());
    }

    /** Makes the Frequent apps' tiles, each with an icon of its own. */
    void setFrequentTiles(@NonNull FrequentDeck.Tiles tiles) {
        mFrequent.setTiles(tiles);
    }

    /**
     * Moves the tool actions among the button items from {@code from} on into {@code cells} and
     * {@code order}, left to right: a tool's button is the tool's own cell, with every gesture it has.
     */
    private void takeToolButtons(int from, @NonNull List<RectF> cells, @NonNull List<ControlBarTool> order) {
        takeToolButtons(from, cells, order, false);
    }

    /** As above; {@code down}: a rail column's cells, narrowed across the column rather than the row. */
    private void takeToolButtons(int from, @NonNull List<RectF> cells, @NonNull List<ControlBarTool> order,
                                 boolean down) {
        for (int k = from; k < mButtonItems.size(); ) {
            com.termux.app.controlbar.dock.DockButton button = mButtonItems.get(k).button();
            com.termux.app.controlbar.dock.DockAct act = button.tap();
            // An Action naming a tool; the Text field is no tool of the bar's (it wears its own glyph).
            ControlBarTool each = act.kind() == com.termux.app.controlbar.dock.DockAct.Kind.ACTION
                ? DockButtonLook.toolOf(act) : null;
            if (each == null) {
                k++;
                continue;
            }
            // As thick as a tool across its row (or a rail's column); its cells along it.
            RectF cell = mButtonCells.remove(k);
            if (down) {
                float half = Math.min(dp(TOOL_DP), cell.width()) / 2f;
                float centre = cell.centerX();
                cell.left = centre - half;
                cell.right = centre + half;
            } else {
                float half = Math.min(dp(TOOL_DP), cell.height()) / 2f;
                float centre = cell.centerY();
                cell.top = centre - half;
                cell.bottom = centre + half;
            }
            cells.add(cell);
            order.add(each);
            // A Label is the tool cell's face; the gestures stay the tool's.
            String label = DockButtonLook.toolCellLabel(button);
            if (label != null) {
                mToolLabels.put(each, mButtonDrawer.toolLabel(button, label,
                    Math.max(1, Math.round(cell.width() - dp(INNER_GAP_DP)))));
            } else if (mNames && !down) {
                mToolNames.put(each, mButtonDrawer.nameLine(DockActionFace.caption(getContext(), each)));
            }
            mButtonItems.remove(k);
        }
    }

    /** Whether one of {@code grid}'s rows holds {@code block} on its first page. */
    /** Whether a row of {@code grid} holds a Place block of its own, which the bar draws as the Workspaces reel. */
    private static boolean gridHoldsOwnPlace(@NonNull List<com.termux.app.controlbar.dock.DockRow> grid) {
        for (com.termux.app.controlbar.dock.DockRow row : grid) {
            for (com.termux.app.controlbar.dock.DockItem item : row.itemsOf(0)) {
                if (item.block() == com.termux.app.controlbar.dock.DockBlock.PLACE) return true;
            }
        }
        return false;
    }

    /**
     * Places the Place block as the Workspaces reel: in the block's rectangle at the design's
     * proportion for its cells and lines (one cell, a long span, two lines), standing in
     * {@link #mBadge} so the badge's touch, hold and screen-reader node are the reel's. The reel
     * lists the stations the launcher reports and rests at the place in front; it travels there
     * when the place changed since the last pass, and stands there at once when it has just
     * appeared or animations are off.
     */
    private void placeReel(@NonNull ControlBarRows rows, @NonNull com.termux.app.controlbar.dock.DockItem item,
                           float from, float to, float top, float bottom) {
        mReelBlock.set(from, top, Math.max(from, to), bottom);
        // The reel turns up and down, Workspaces standing one under another either way (the
        // developer, 2026-12-12); only the landscape rail's square one turns sideways.
        int first = mListener.placeFirst();
        int count = Math.max(1, Math.max(first, mListener.placeLast()) - first + 1);
        // Home's rows name no Display place; the reel lists it from Home too, so it asks.
        mReelDrawer.setStations(first, count, mListener.placeDisplay());
        mReelDrawer.setName(reelName(rows));
        mReelDrawer.place(mReelBlock, mReelBlock.width() / mKit.density, item.height(),
            mKit.form.isRail(), getLayoutDirection() == LAYOUT_DIRECTION_RTL);
        mBadge.set(mReelDrawer.rect());
        mPlace.unfitBadge();
        mReel.setCount(count);
        int level = rows.home ? 0 : rows.workspaceNumber;
        // The reel follows the launcher only when its place changed: a pass in between (a layout
        // while the launcher is still going where the finger chose) leaves the reel's target alone.
        if (!mReelSeen || level != mReelFrontLevel) {
            mReel.front(Math.max(0, Math.min(count - 1, level - first)), !mReelSeen || !reelMayTravel());
            mReelFrontLevel = level;
        }
        mReelOn = true;
        if (mReel.moving() && !mReel.dragging()) invalidateReel();
    }

    /** The place in front as the reel's name form writes it: "Home", the Workspace's name or "Workspace N". */
    @NonNull
    private String reelName(@NonNull ControlBarRows rows) {
        if (rows.home) return getContext().getString(R.string.workspace_list_home);
        if (rows.placeName != null && !rows.placeName.trim().isEmpty()) return rows.placeName.trim();
        return getContext().getString(R.string.workspace_list_unnamed, rows.shownNumber());
    }

    /** Whether the reel may travel to a new place: animations are on and the bar is on screen. */
    private boolean reelMayTravel() {
        return isAttachedToWindow() && getHeight() > 0 && ReducedMotion.mayMove(getContext());
    }

    /**
     * Draws the reel one frame on. While it travels (and no finger holds it) the draw advances it
     * by the frame's real length, so the settle takes the same time at any refresh rate, and asks
     * for the next frame over its own rectangle; once it has settled nothing is asked.
     */
    private void drawReel(@NonNull Canvas canvas) {
        boolean travelling = mReel.moving() && !mReel.dragging();
        if (travelling) {
            long now = android.view.animation.AnimationUtils.currentAnimationTimeMillis();
            float dt = mReelLastMs < 0L ? WorkspaceReelGeometry.FRAME_MS : Math.min(64L, now - mReelLastMs);
            mReelLastMs = now;
            mReel.settle(dt);
        } else {
            mReelLastMs = -1L;
        }
        mReelDrawer.draw(canvas, mReel, mPlaceBacking);
        if (travelling && mReel.moving()) invalidateReel(true);
    }

    /** Repaints the reel's own rectangle (the border's stroke included) and nothing else. */
    private void invalidateReel() {
        invalidateReel(false);
    }

    private void invalidateReel(boolean onAnimation) {
        invalidatePart(mReelDrawer.rect(), onAnimation);
    }

    /** Repaints {@code part} (room coordinates) and nothing else. */
    private void invalidatePart(@NonNull RectF part, boolean onAnimation) {
        if (part.isEmpty()) return;
        int pad = Math.round(dp(2f));
        int top = Math.round(contentTopPx());
        int left = (int) part.left - pad;
        int upper = (int) part.top + top - pad;
        int right = (int) Math.ceil(part.right) + pad;
        int lower = (int) Math.ceil(part.bottom) + top + pad;
        if (onAnimation) postInvalidateOnAnimation(left, upper, right, lower);
        else invalidate(left, upper, right, lower);
    }

    /**
     * Where the navigation glyph stands, room coordinates: its tool cell, or its cell on a row turning
     * its pages; null with none placed, or one that wears a Label.
     */
    @Nullable
    private RectF navCell() {
        if (mToolOrder.contains(ControlBarTool.NAVIGATION)) return toolGlyphCell(ControlBarTool.NAVIGATION);
        for (int i = 0; mTurning && i < mTurnItems.size() && i < mTurnCells.size(); i++) {
            com.termux.app.controlbar.dock.DockButton button = mTurnItems.get(i).button();
            if (button != null && button.label() == null
                && DockButtonLook.toolOf(button.tap()) == ControlBarTool.NAVIGATION) return mTurnCells.get(i);
        }
        return null;
    }

    /** The cell {@code tool} stands in with its glyph; null with none placed, or one that wears a Label. */
    @Nullable
    private RectF toolGlyphCell(@NonNull ControlBarTool tool) {
        int at = mToolOrder.indexOf(tool);
        return at < 0 || at >= mToolCells.size() || mToolLabels.containsKey(tool) ? null : mToolCells.get(at);
    }

    /** The buttons that turn a mode on and off, and the cue one of them may be playing. */
    @NonNull private final DockCues mCues;

    /** The modes as the desktop has them: their buttons show it, and one just changed may play its cue. */
    void setModes(@NonNull DockModes modes) {
        if (!mCues.setModes(modes)) return;
        invalidate();
        mAccess.invalidateRoot();
    }

    /** Whether each mode is on, as its button shows it. */
    @NonNull
    DockCues cues() {
        return mCues;
    }

    /** This bar as its cues see it. */
    private final class CueStage implements DockCues.Stage {
        @NonNull private final Rect mShown = new Rect();

        @Nullable
        @Override
        public RectF cell(@NonNull DockModes.Mode mode) {
            if (mTurning || mStaged) return null;
            if (mode == DockModes.Mode.NAVIGATION) return toolGlyphCell(ControlBarTool.NAVIGATION);
            if (mode == DockModes.Mode.TRACKPAD) return toolGlyphCell(ControlBarTool.MOUSE_MODE);
            for (int i = 0; i < mButtonItems.size() && i < mButtonCells.size(); i++) {
                com.termux.app.controlbar.dock.DockButton button = mButtonItems.get(i).button();
                if (button != null && DockButtonLook.face(button) == DockButtonLook.Face.ACTION_ICON
                    && DockModes.Mode.of(button.tap()) == mode) return mButtonCells.get(i);
            }
            return null;
        }

        @Override
        public void repaint(@NonNull RectF cell, boolean onAnimation) {
            invalidatePart(cell, onAnimation);
        }

        @Override
        public boolean onScreen() {
            return isAttachedToWindow() && isShown() && !mPicturing && getGlobalVisibleRect(mShown);
        }

        @Override
        public boolean take(@NonNull DockCue cue) {
            return mListener.onCue(cue);
        }

        @Override
        public boolean joinsBeside() {
            return mListener.joinsBeside();
        }

        @Override
        public int ink() {
            return mKit.ink;
        }

        @Override
        public int accent() {
            return mKit.accent;
        }

        @Override
        public float density() {
            return mKit.density;
        }
    }

    /** A press landed: how the glyph moves for it. */
    private void navDown() {
        mNavTime = reelMayTravel() ? com.termux.app.AnimationSpeed.springTime(getContext()) : 0f;
        if (mNavTime == 0f) mNavMotion.reset();
    }

    /** A swipe that would take the user {@code way} has gone {@code share} of the travel that does it. */
    private void navLean(@NonNull JoystickSteps.Dir way, float share) {
        if (navCell() == null) return;
        removeCallbacks(mNavSettle);
        mNavMotion.lean(way, share);
        navMoved();
    }

    /** The user went {@code way}. */
    private void navWent(@NonNull JoystickSteps.Dir way) {
        if (navCell() == null) return;
        removeCallbacks(mNavSettle);
        mNavMotion.went(way);
        navMoved();
        if (mNavTime == 0f) postDelayed(mNavSettle, NAV_STILL_MS);
    }

    /** The finger let go, or goes nowhere: the glyph comes back, after a step it is still showing. */
    private void navRelease() {
        if (mNavMotion.heading() == JoystickSteps.Dir.NONE) return;
        mNavMotion.release();
        navMoved();
    }

    private void navMoved() {
        if (mNavTime == 0f) mNavMotion.land();
        invalidateNav(false);
    }

    /** With no motion, how long a step's direction shows, ms. */
    private static final long NAV_STILL_MS = 400L;

    private void invalidateNav(boolean onAnimation) {
        RectF cell = navCell();
        if (cell != null) invalidatePart(cell, onAnimation);
    }

    /** Before the tools draw: the glyph's room, and its motion one frame on. At rest nothing is asked. */
    private void prepareNav() {
        RectF cell = navCell();
        if (cell == null) {
            mNavMotion.reset();
            mNavLastMs = -1L;
            return;
        }
        // A turning row's cell is the row's height, where a tool's is the tool's own.
        float height = mTurning ? Math.min(dp(TOOL_DP), cell.height()) : cell.height();
        mNavGlyph.setRoom(cell.width(), height, pieceCornerPx(topCornerPx(), Float.MAX_VALUE)
            / (dp(DockButtonLook.PLATE_DP) / 2f), mKit.accent);
        if (mNavTime == 0f) return;
        long now = android.view.animation.AnimationUtils.currentAnimationTimeMillis();
        float ms = mNavLastMs < 0L ? WorkspaceReelGeometry.FRAME_MS : Math.min(64L, now - mNavLastMs);
        if (mNavMotion.advance(ms / mNavTime)) {
            mNavLastMs = now;
            invalidateNav(true);
        } else {
            mNavLastMs = -1L;
        }
    }

    /** The way the navigation glyph points now, for tests. */
    @androidx.annotation.VisibleForTesting
    @NonNull
    JoystickSteps.Dir navHeading() {
        return mNavMotion.heading();
    }

    /** The Button names setting: each icon button carries its name under the icon. */
    void setNames(boolean on) {
        if (mNames == on) return;
        mNames = on;
        place();
        invalidate();
    }

    /** Whether the navigation item is one line rather than four arrows ({@code dock.navigation_look}). */
    void setNavigationLook(@NonNull String look) {
        if (mNavGlyph.setLine(com.termux.shared.termux.settings.preferences.TermuxPreferenceConstants.TERMUX_APP
                .TRMX_DOCK_NAVIGATION_LINE.equals(look))) invalidate();
    }

    /** The finger went down on the reel: nothing moves until it has travelled past the slop. */
    private void reelDown(float x, float y) {
        mReelTouch = true;
        mReelDragged = false;
        mReelDownX = x;
        mReelDownY = y;
        mReelDownStation = mReelDrawer.stationAt(x, y, mReel);
    }

    /** The finger moved on the reel: past the slop along its axis the reel follows it, with end resistance. */
    private void reelMove(float x, float y) {
        float along = mReelDrawer.vertical() ? y - mReelDownY : x - mReelDownX;
        float slop = Math.max(mTouchSlop, dp(WorkspaceReelGeometry.TAP_SLOP));
        // A finger that moved is no hold, across the reel too.
        if (Math.hypot(x - mReelDownX, y - mReelDownY) >= slop) removeCallbacks(mHold);
        if (mReelDrawer.flat()) {
            // Every place in a row or column is there to tap: nothing turns, and a finger that
            // slid is no tap.
            if (Math.abs(along) >= slop) mReelDragged = true;
            return;
        }
        if (!mReelDragged) {
            if (Math.abs(along) < slop) return;
            mReelDragged = true;
            mReel.dragStart();
        }
        mReel.dragTo(along / mReelDrawer.alongUnit(), mReelDrawer.dir());
        invalidateReel();
    }

    /**
     * The finger came up. After a drag the reel snaps to the nearest station and the launcher goes
     * there; a tap on a visible neighbour goes there; any other tap is false, left to the badge's.
     */
    private boolean reelUp() {
        boolean dragged = mReelDragged;
        int station = mReelDownStation;
        mReelTouch = false;
        mReelDragged = false;
        if (dragged && mReelDrawer.flat()) return true;
        if (dragged) {
            int landed = mReel.release();
            goToStation(landed);
            return true;
        }
        if (station >= 0 && station != Math.round(mReel.position())) {
            mReel.front(station, false);
            placeTapped(mListener.placeFirst() + station);
            goToStation(station);
            return true;
        }
        return false;
    }

    /** The place at {@code level} was tapped from the one in front: a step a swipe takes too is said so. */
    private void placeTapped(int level) {
        ControlBarRows rows = mRows;
        if (rows == null || !mSwipeNavigates) return;
        int from = rows.home ? 0 : rows.workspaceNumber;
        // Beside Home, Workspace 1 is reached sideways.
        if (Math.abs(level - from) != 1 || mListener.placesSideways() && Math.min(level, from) == 0) return;
        mListener.onPlaceTapped((level > from) == mSwipeFollows);
    }

    /** The finger's stream ended with no choice: the reel returns to the place in front. */
    private void reelCancel() {
        if (!mReelTouch) return;
        boolean dragged = mReelDragged;
        mReelTouch = false;
        mReelDragged = false;
        if (!dragged || mReelDrawer.flat()) return;
        mReel.cancel(reelFrontStation());
        invalidateReel();
    }

    /** The station of the place in front: Home's level is 0, a Workspace's its number, less the first level. */
    private int reelFrontStation() {
        ControlBarRows rows = mRows;
        int level = rows == null || rows.home ? 0 : rows.workspaceNumber;
        return Math.max(0, Math.min(mReel.count() - 1, level - mListener.placeFirst()));
    }

    /** Goes to {@code station} through the launcher; the reel returns to the front when it says no. */
    private void goToStation(int station) {
        performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY);
        int front = reelFrontStation();
        if (station != front) {
            if (mListener.onPlaceLevel(mListener.placeFirst() + station)) {
                boolean on = station > front;
                navWent(mListener.placesSideways() ? on ? JoystickSteps.Dir.RIGHT : JoystickSteps.Dir.LEFT
                    : on ? JoystickSteps.Dir.DOWN : JoystickSteps.Dir.UP);
            } else {
                mReel.cancel(reelFrontStation());
            }
        }
        if (!reelMayTravel()) mReel.snap();
        if (mReel.moving()) invalidateReel();
        invalidateReel();
    }

    private static boolean gridHolds(@NonNull List<com.termux.app.controlbar.dock.DockRow> grid,
                                     @NonNull com.termux.app.controlbar.dock.DockBlock block) {
        for (com.termux.app.controlbar.dock.DockRow row : grid) if (holdsBlock(row, block)) return true;
        return false;
    }

    private static boolean holdsBlock(@NonNull com.termux.app.controlbar.dock.DockRow row,
                                      @NonNull com.termux.app.controlbar.dock.DockBlock block) {
        for (com.termux.app.controlbar.dock.DockItem item : row.itemsOf(0)) {
            if (item.isBlock() && item.block() == block) return true;
        }
        return false;
    }

    /** Whether the layout placed now stands on its grid and holds {@code block}. */
    boolean gridShows(@NonNull com.termux.app.controlbar.dock.DockBlock block) {
        return gridShows(block, placedTyping());
    }

    /** {@link #gridShows(com.termux.app.controlbar.dock.DockBlock)} with a keyboard up or down. */
    boolean gridShows(@NonNull com.termux.app.controlbar.dock.DockBlock block, boolean typing) {
        return placement(typing) == DockPlacement.Case.CHANGED
            && gridHolds(mButtonRows.gridRows(typing), block);
    }

    /** Whether {@code y} (room coordinates) falls on a button row. */
    /** The button under ({@code x}, {@code y}) takes the press: its plate shows and its hold starts. */
    private void beginButton(float x, float y) {
        cancelButton();
        int index = hit(mButtonCells, x, y);
        if (index < 0 || index >= mButtonItems.size()) return;
        com.termux.app.controlbar.dock.DockItem item = mButtonItems.get(index);
        if (item.isBlock()) return;
        mFinger.onButton(item.button().up() != null);
        DockButtonPress press = new DockButtonPress(item.button(),
            !DockButtonLook.dimmed(item.button(), mKeyTarget), mHints);
        if (!press.usable()) {
            // A dimmed button (nothing to act on) sends nothing: no plate, no haptic. Held, it can
            // still be slid along the Dock.
            if (mHints && DockHold.of(item.button()) != DockHold.NONE) {
                mHeldCell.set(mButtonCells.get(index));
                mMainHandler.postDelayed(mDimmedHold, ViewConfiguration.getLongPressTimeout());
            }
            return;
        }
        mButtonPress = press;
        mButtonPressed = index;
        mButtonDownX = x;
        mButtonDownY = y;
        mButtonTicked = false;
        mButtonSwipeArmed = false;
        invalidate();
        performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP);
        mMainHandler.postDelayed(mButtonHold, ViewConfiguration.getLongPressTimeout());
    }

    private void moveButton(float x, float y) {
        DockButtonPress press = mButtonPress;
        if (press == null) {
            if (mFinger.moved(x, y)) mMainHandler.removeCallbacks(mDimmedHold);
            return;
        }
        if (!press.move(x - mButtonDownX, y - mButtonDownY, mTouchSlop,
                dp(com.termux.app.terminal.extrakeys.ExtraKeyPressPolicy.SWIPE_FIRE_DP))) {
            // Sideways past the slop: the press lets go and does nothing else.
            cancelButton();
            return;
        }
        if (!press.swiping()) return;
        if (!mButtonSwipeArmed) {
            mButtonSwipeArmed = true;
            mMainHandler.removeCallbacks(mButtonHold);
            mMainHandler.removeCallbacks(mButtonRepeat);
            android.view.ViewParent parent = getParent();
            if (parent != null) parent.requestDisallowInterceptTouchEvent(true);
        }
        if (!mButtonTicked && press.swipeProgress() >= 1f) {
            mButtonTicked = true;
            performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK);
        }
    }

    /**
     * The cells were placed again under a press: it stays (with its plate) only while the same
     * button stands at its index; otherwise it ends with nothing sent.
     */
    private void keepButtonPress(@NonNull DockButtonPress press, int index) {
        if (index >= 0 && index < mButtonItems.size()) {
            com.termux.app.controlbar.dock.DockItem item = mButtonItems.get(index);
            if (!item.isBlock() && item.button() == press.button()) {
                mButtonPressed = index;
                if (mFinger.grabs) mHeldCell.set(mButtonCells.get(index));
                return;
            }
        }
        mFinger.grabs = false;
        cancelButton();
    }

    private void endButton() {
        DockButtonPress press = mButtonPress;
        clearButtonPress();
        if (press != null) fireButton(press, press.up());
    }

    /** The press ends with nothing sent: a slide away, a cancelled stream, the view going. */
    private void cancelButton() {
        DockButtonPress press = mButtonPress;
        clearButtonPress();
        if (press != null) press.cancel();
    }

    private void clearButtonPress() {
        mMainHandler.removeCallbacks(mButtonHold);
        mMainHandler.removeCallbacks(mButtonRepeat);
        mMainHandler.removeCallbacks(mDimmedHold);
        boolean shown = mButtonPressed >= 0;
        mButtonPress = null;
        mButtonPressed = -1;
        if (shown) invalidate();
    }

    private void onButtonHold() {
        DockButtonPress press = mButtonPress;
        if (press == null) return;
        mFinger.held = true;
        DockButtonPress.Fire fire = press.hold();
        if (fire == DockButtonPress.Fire.HINT) {
            if (mButtonPressed < 0 || mButtonPressed >= mButtonCells.size()) return;
            mHeldCell.set(mButtonCells.get(mButtonPressed));
            raiseHint(press.button());
            return;
        }
        if (fire == DockButtonPress.Fire.GRAB) {
            if (mButtonPressed < 0 || mButtonPressed >= mButtonCells.size()) return;
            mHeldCell.set(mButtonCells.get(mButtonPressed));
            grab();
            return;
        }
        fireButton(press, fire);
        if (fire == DockButtonPress.Fire.LOCK) performHapticFeedback(HapticFeedbackConstants.LONG_PRESS);
        if (fire == DockButtonPress.Fire.TAP && press.repeating()) {
            performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK);
            mMainHandler.postDelayed(mButtonRepeat,
                com.termux.app.terminal.extrakeys.ExtraKeyPressPolicy.REPEAT_INTERVAL_MS);
        }
    }

    // ---- a held button's hint -------------------------------------------------------------------

    /** Whether a hold on one of the launcher's own buttons says what it does (Button hints). */
    private boolean mHints = true;
    /** The finger down raised a hint, and is still down. */
    private boolean mHintUp;
    /** That finger has been on the hint's card. */
    private boolean mHintEntered;
    /** The cell of the button that is held, and for a hint its tool cell's index (-1 for a button's). */
    @NonNull private final RectF mHeldCell = new RectF();
    private int mHintTool = -1;
    @NonNull private final Runnable mDimmedHold = () -> {
        mFinger.held = true;
        grab();
    };

    /** The Button hints setting. */
    public void setHints(boolean on) {
        mHints = on;
    }

    /** The button in {@link #mHeldCell} is the finger's to move. */
    private void grab() {
        mFinger.grabs = true;
        performHapticFeedback(HapticFeedbackConstants.LONG_PRESS);
    }

    /** Whether the finger holds a key or a button of the rows, so its moves turn no page. */
    private boolean holdsButton() {
        return mFinger.grabs || (mButtonPress != null && mButtonPress.held());
    }

    /** Asks for the hint of {@code button}, which stands in {@link #mHeldCell}; the press's lift sends nothing. */
    private void raiseHint(@NonNull com.termux.app.controlbar.dock.DockButton button) {
        mHintEntered = false;
        mHintUp = mListener.onHint(this, button, viewCell(mHeldCell));
        if (mHintUp) performHapticFeedback(HapticFeedbackConstants.LONG_PRESS);
    }

    /** {@code cell} (the rows' coordinates) in the view's, whole pixels. */
    @NonNull
    private Rect viewCell(@NonNull RectF cell) {
        int top = Math.round(contentTopPx());
        return new Rect(Math.round(cell.left), Math.round(cell.top) + top, Math.round(cell.right),
            Math.round(cell.bottom) + top);
    }

    /** The finger under a hint moved: onto the hint, or along the Dock with the button. */
    private void moveHint(@NonNull MotionEvent event) {
        // Once on its card the finger is the card's: coming off it moves nothing.
        if (mListener.onHintMove(event.getRawX(), event.getRawY())) mHintEntered = true;
        else if (!mHintEntered) liftItem(event);
    }

    /** The finger under a hint lifted. */
    private void liftHint() {
        mHintUp = false;
        mHintTool = -1;
        cancelButton();
        mListener.onHintLift();
    }

    /** The hint goes with the press that raised it: the stream was taken away, or something else began. */
    private void dropHint() {
        if (!mHintUp) return;
        mHintUp = false;
        mHintTool = -1;
        mListener.onHintGone();
    }

    private void onButtonRepeat() {
        DockButtonPress press = mButtonPress;
        if (press == null) return;
        DockButtonPress.Fire fire = press.repeat();
        if (fire == DockButtonPress.Fire.NONE) return;
        fireButton(press, fire);
        performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK);
        mMainHandler.postDelayed(mButtonRepeat,
            com.termux.app.terminal.extrakeys.ExtraKeyPressPolicy.REPEAT_INTERVAL_MS);
    }

    /** Performs what {@code fire} names on the press's button: its tap, its second key, a lock. */
    private void fireButton(@NonNull DockButtonPress press, @NonNull DockButtonPress.Fire fire) {
        com.termux.app.controlbar.dock.DockAct act = press.actOf(fire);
        if (act != null) mListener.onDockAct(this, act, fire == DockButtonPress.Fire.LOCK);
    }

    /**
     * Places one button row from {@code top} to {@code bottom}: the page in front of a row that
     * turns ({@link DockPages}), a row that stays its first. While a swipe turns the pages, a
     * turning row's page in front and its neighbours go to the turning lists instead, each a
     * row's span along from the next, so the swipe only translates them.
     */
    private void placeRow(@NonNull com.termux.app.controlbar.dock.DockRow row,
                          @NonNull com.termux.app.controlbar.dock.DockGrid grid, float left, float right,
                          float top, float bottom, float gap) {
        float lineAir = plateLineAirPx();
        top += lineAir;
        bottom = Math.max(top, bottom - lineAir);
        boolean turns = mDockPages > 1 && DockPages.turns(row);
        if (turns) {
            mTurnBands.add(new RectF(left, top, right, bottom));
            mTurnSpanPx = right - left;
            mTurnLeft = left;
            mTurnRight = right;
            mTurnDotsY = Math.max(mTurnDotsY, bottom);
        }
        if (turns) {
            // Every page's App buttons are wanted up front, so turning never waits on an icon. The
            // page in front is among them: while a swipe turns the rows it is placed in the turning
            // lists, not the buttons', and its icons must stay held.
            for (int page = 0; page < mDockPages; page++) {
                java.util.List<com.termux.app.controlbar.dock.DockItem> items = row.itemsOf(page);
                for (int i = 0; i < items.size(); i++) {
                    if (!items.get(i).isBlock()) mArtBesideItems.add(items.get(i));
                }
            }
        }
        if (turns && mTurning) {
            int last = DockPages.lastPlaced(mDockPage, mDockPages);
            for (int page = DockPages.firstPlaced(mDockPage); page <= last; page++) {
                float off = DockPages.offsetPx(page, mDockPage, right - left);
                mButtonRows.place(row, page, left + off, right + off, top, bottom, gap, dp(DockButtonRows.ITEM_AIR_DP),
                    mTurnItems, mTurnCells,
                    mTurnPills);
                mButtonRows.placeDividers(row, page, left + off, right + off, top, bottom, gap,
                    dp(DockButtonLook.DIVIDER_WIDTH_DP), dp(DockButtonLook.DIVIDER_INSET_DP), mTurnDividers);
            }
            return;
        }
        mButtonRows.place(row, DockPages.rowPage(row, mDockPage), grid, top, bottom, gap,
            dp(DockButtonRows.ITEM_AIR_DP), mButtonItems,
            mButtonCells, mButtonPills);
        mButtonRows.placeDividers(row, DockPages.rowPage(row, mDockPage), grid, top, bottom, gap,
            dp(DockButtonLook.DIVIDER_WIDTH_DP), dp(DockButtonLook.DIVIDER_INSET_DP), mButtonDividers);
    }

    // ---- the Dock's pages (ADR 0051): a sideways swipe on the turning rows ----------------------

    /** The page of the turning rows in front (0-based), and how many pages the layout has. */
    private int mDockPage;
    private int mDockPages = 1;
    /** Each turning row's rectangle as placed, room coordinates: where a swipe may start. */
    @NonNull private final List<RectF> mTurnBands = new ArrayList<>();
    /** The turning rows' span, its ends and the bottom of the lowest one, px. */
    private float mTurnSpanPx;
    private float mTurnLeft;
    private float mTurnRight;
    private float mTurnDotsY;
    /** A swipe turns the rows: their pages around the one in front stand in the lists below. */
    private boolean mTurning;
    /** Where the turning rows stand now, in pages. */
    private float mTurnPos;
    private float mTurnStartX;
    private long mRowsDownTime;
    @NonNull private final List<com.termux.app.controlbar.dock.DockItem> mTurnItems = new ArrayList<>();
    /** The buttons on the other pages of the turning rows, placed or not: only their App icons are wanted. */
    @NonNull private final List<com.termux.app.controlbar.dock.DockItem> mArtBesideItems = new ArrayList<>();
    @NonNull private final List<RectF> mTurnCells = new ArrayList<>();
    @NonNull private final List<RectF> mTurnPills = new ArrayList<>();
    /** The turning pages' legends, made once as a swipe starts. */
    @NonNull private final DockButtonDrawer mTurnDrawer;
    /** The page dots' strength: 1 while a swipe runs, fading to 0 after it settles. */
    private float mTurnDotsAlpha;
    @Nullable private ValueAnimator mTurnSettle;
    @Nullable private ValueAnimator mTurnDotsFade;
    private float mTurnFrom;
    private float mTurnTo;
    private int mTurnTarget;
    private int mNextPageActionId = View.NO_ID;
    private int mPrevPageActionId = View.NO_ID;

    /** The page in front of the layout's turning rows (0-based). */
    int dockPage() {
        return mDockPage;
    }

    /** How many pages the layout in front turns through. */
    int dockPages() {
        return mDockPages;
    }

    /** Whether a swipe is turning the rows now, for tests. */
    boolean dockTurning() {
        return mTurning;
    }

    /** The turning rows' pages around the one in front while a swipe runs, for tests. */
    @NonNull
    List<com.termux.app.controlbar.dock.DockItem> turnItems() {
        return mTurnItems;
    }

    /**
     * Brings page {@code page} of the turning rows in front at once (the bar's own kept page, or
     * the Dock editor's); a page past the last is the first. A swipe under way ends.
     */
    void setDockPage(int page) {
        int target = DockPages.pageOf(page, mDockPages);
        if (target == mDockPage) return;
        stopTurn();
        mDockPage = target;
        place();
        invalidate();
    }

    /** Whether ({@code x}, {@code y}) is on a turning row and the rows have pages to turn. */
    private boolean onTurningRow(float x, float y) {
        if (mDockPages <= 1) return false;
        for (int i = 0; i < mTurnBands.size(); i++) if (mTurnBands.get(i).contains(x, y)) return true;
        return false;
    }

    private void startTurn(float x, long downTime) {
        cancelButton();
        stopTurn();
        mTurning = true;
        mTurnStartX = x;
        mRowsDownTime = downTime;
        mTurnPos = mDockPage;
        mTurnDotsAlpha = 1f;
        android.view.ViewParent parent = getParent();
        if (parent != null) parent.requestDisallowInterceptTouchEvent(true);
        // Once, as the swipe starts: the pages either side are placed and only move from here.
        place();
        mTurnDrawer.setNames(mNames);
        mTurnDrawer.prepare(mTurnItems, mTurnCells, mTurnPills);
        invalidate();
    }

    private void trackTurn(float x) {
        mTurnPos = DockPages.dragPosition(mDockPage, x - mTurnStartX, mTurnSpanPx, mDockPages);
        navLeanPages(mTurnPos - mDockPage, mDockPage, mDockPages);
        invalidate();
    }

    /** The finger let go at {@code x}: the rows settle on the nearer page, or one along on a fling. */
    private void endTurn(float x, long eventTime) {
        int page = DockPages.settle(mDockPage, x - mTurnStartX, mTurnSpanPx, eventTime - mRowsDownTime,
            mTouchSlop, mDockPages);
        navWentPages(page - mDockPage);
        settleTurn(page);
    }

    /** Pages turned {@code by} (a part of one) from page {@code page} of {@code pages}: the glyph leans to the next one, if there is one. */
    private void navLeanPages(float by, int page, int pages) {
        boolean leads = by > 0f ? page < pages - 1 : by < 0f && page > 0;
        // Half a page turned is a page gone to: the lean is whole by then.
        if (leads) navLean(by > 0f ? JoystickSteps.Dir.RIGHT : JoystickSteps.Dir.LEFT, Math.abs(by) * 2f);
        else navRelease();
    }

    /** The finger let go of pages {@code by} pages from where they were. */
    private void navWentPages(int by) {
        if (by != 0) navWent(by > 0 ? JoystickSteps.Dir.RIGHT : JoystickSteps.Dir.LEFT);
    }

    /** The rows go to {@code page}, over the deck's settle time, or at once with reduced motion. */
    private void settleTurn(int page) {
        mTurnTarget = page;
        if (ReducedMotion.isEnabled(getContext()) || mTurnPos == page) {
            finishTurn();
            return;
        }
        ValueAnimator settle = mTurnSettle;
        if (settle == null) {
            settle = ValueAnimator.ofFloat(0f, 1f);
            settle.setDuration(AppDeckLayout.PAGE_SETTLE_MS);
            settle.setInterpolator(mPageEase);
            // The fraction, not the boxed value: a frame allocates nothing.
            settle.addUpdateListener(a -> {
                mTurnPos = mTurnFrom + (mTurnTo - mTurnFrom) * a.getAnimatedFraction();
                invalidate();
            });
            settle.addListener(new android.animation.AnimatorListenerAdapter() {
                private boolean mCancelled;

                @Override public void onAnimationStart(android.animation.Animator animation) {
                    mCancelled = false;
                }

                @Override public void onAnimationCancel(android.animation.Animator animation) {
                    mCancelled = true;
                }

                @Override public void onAnimationEnd(android.animation.Animator animation) {
                    if (!mCancelled) finishTurn();
                }
            });
            mTurnSettle = settle;
        }
        mTurnFrom = mTurnPos;
        mTurnTo = page;
        settle.start();
    }

    /** The swipe has settled: the page in front is placed as at rest, and the dots fade. */
    private void finishTurn() {
        int page = mTurnTarget;
        boolean changed = page != mDockPage;
        mTurning = false;
        mDockPage = page;
        mTurnPos = page;
        place();
        fadeDots();
        mAccess.invalidateRoot();
        if (changed) mListener.onDockPage(page);
    }

    /** A swipe under way stops where it is, nothing turned (a cancelled stream, a new layout). */
    private void stopTurn() {
        if (mTurnSettle != null) mTurnSettle.cancel();
        if (mTurnDotsFade != null) mTurnDotsFade.cancel();
        mTurnDotsAlpha = 0f;
        if (!mTurning) return;
        mTurning = false;
        mTurnPos = mDockPage;
        place();
        invalidate();
    }

    /** A settle under way ends at its page now, so a new press meets the rows at rest. */
    private void settleNow() {
        ValueAnimator settle = mTurnSettle;
        if (settle == null || !settle.isRunning()) return;
        settle.cancel();
        finishTurn();
    }

    private void fadeDots() {
        ValueAnimator fade = mTurnDotsFade;
        if (fade == null) {
            fade = ValueAnimator.ofFloat(0f, 1f);
            fade.setDuration(AppDeckLayout.PAGE_SETTLE_MS);
            fade.setStartDelay(AppDeckLayout.PAGE_SETTLE_MS);
            fade.addUpdateListener(a -> {
                mTurnDotsAlpha = 1f - a.getAnimatedFraction();
                invalidate();
            });
            mTurnDotsFade = fade;
        }
        if (ReducedMotion.isEnabled(getContext())) {
            mTurnDotsAlpha = 0f;
            invalidate();
            return;
        }
        fade.start();
    }

    /** A screen reader's Next page and Previous page, offered while a turning row shows. */
    private void syncPageActions() {
        boolean shown = mDockPages > 1 && !mTurnBands.isEmpty();
        boolean next = shown && mDockPage < mDockPages - 1;
        boolean previous = shown && mDockPage > 0;
        if (next != (mNextPageActionId != View.NO_ID)) {
            if (next) {
                mNextPageActionId = ViewCompat.addAccessibilityAction(this,
                    getContext().getString(R.string.dock_next_page), (v, args) -> turnBy(1));
            } else {
                ViewCompat.removeAccessibilityAction(this, mNextPageActionId);
                mNextPageActionId = View.NO_ID;
            }
        }
        if (previous != (mPrevPageActionId != View.NO_ID)) {
            if (previous) {
                mPrevPageActionId = ViewCompat.addAccessibilityAction(this,
                    getContext().getString(R.string.dock_previous_page), (v, args) -> turnBy(-1));
            } else {
                ViewCompat.removeAccessibilityAction(this, mPrevPageActionId);
                mPrevPageActionId = View.NO_ID;
            }
        }
    }

    /** Turns the rows {@code step} pages at once (a screen reader's action). */
    private boolean turnBy(int step) {
        int page = mDockPage + step;
        if (page < 0 || page >= mDockPages) return false;
        setDockPage(page);
        mListener.onDockPage(page);
        mAccess.invalidateRoot();
        return true;
    }

    /** The turning rows' pages and their dots while a swipe runs or its dots fade. */
    private void drawTurning(@NonNull Canvas canvas) {
        if (mTurning && (!mTurnItems.isEmpty() || !mTurnPills.isEmpty() || !mTurnDividers.isEmpty())) {
            int save = canvas.save();
            canvas.clipRect(mTurnLeft, 0f, mTurnRight, getHeight());
            canvas.translate((mDockPage - mTurnPos) * mTurnSpanPx, 0f);
            mButtonDrawer.drawPills(canvas, mTurnPills, plate -> false, plate -> false);
            mButtonDrawer.drawDividers(canvas, mTurnDividers);
            mTurnDrawer.draw(canvas, mTurnItems, mTurnCells, mTurnPills, mModifierLooks, mKeyTarget, mDisplayOpen,
                mButtonArt, -1);
            canvas.restoreToCount(save);
        }
        if (mTurnDotsAlpha > 0f && mDockPages > 1 && !mTurnBands.isEmpty()) {
            mButtonDrawer.drawPageDots(canvas, (mTurnLeft + mTurnRight) / 2f, mTurnDotsY, mDockPages,
                mTurning ? mTurnPos : mDockPage, mTurnDotsAlpha);
        }
    }

    private boolean onButtonRows(float y) {
        return !mButtonsBand.isEmpty() && y >= mButtonsBand.top && y < mButtonsBand.bottom;
    }


    /** The most apps a deck page holds here as last placed; 0 before the deck was placed. */
    int appsPerPageCapacity() {
        return mDeck.capacity;
    }

    /** The largest Icon size the deck's rows hold as last placed, as a share of its own icon. */
    float largestAppIconScale() {
        return mDeck.largestIconScale;
    }

    /** What a line's filling zone wants along a row: Home's page segments packed, or every tool. */
    private float fillWantPx(@NonNull ControlBarRows rows, @NonNull ControlBarRows.Zone zone, float tool) {
        if (zone == ControlBarRows.Zone.MARKS) {
            int shown = rows.home && !PageSegments.shown(rows.marks.size()) ? 0 : rows.marks.size();
            float cell = rows.home ? mMarks.segmentCellPx(rows.homePageMarks()) : pipCell();
            return WindowPips.packedPx(shown, cell, dp(MARK_GAP_DP));
        }
        int count = rows.tools.size();
        return count <= 0 ? 0f : count * tool + (count - 1) * dp(INNER_GAP_DP);
    }


    boolean readingShown() {
        return mReadingShown;
    }

    /** Whether a slide up from the Search tool raises the A–Z rail (#437). */
    /** Lets a slide up from a pinned icon showing a notification dot open the quick reply. */
    public void setQuickReplyEnabled(boolean enabled) {
        mReplyEnabled = enabled;
    }

    public void setAzEnabled(boolean enabled) {
        mAzEnabled = enabled;
    }

    /** "Swipe on the Dock to move": a swipe on the Dock steps between places ({@link DockSwipePolicy}). */
    public void setSwipeNavigates(boolean on) {
        mSwipeNavigates = on;
    }

    /** See {@link #mSwipeFollows}; the four-arrow button's flick points either way. */
    public void setSwipeFollows(boolean follows) {
        mSwipeFollows = follows;
    }

    /** Home's pinned apps, in order; the view keeps these icon instances. */
    public void setPinnedApps(@NonNull List<PinnedApp> apps) {
        // Matches of the terminal's app search stand in the pins' place: the pins wait for them to go.
        if (mSearchShown) {
            mBasePinned = new ArrayList<>(apps);
            return;
        }
        applyPinnedApps(apps);
    }

    private void applyPinnedApps(@NonNull List<PinnedApp> apps) {
        // An icon from outside over the deck starts its gap again on the new pins at its next move.
        if (mDrop.active() && mLiftSource < 0) endDrop();
        // Where the pins stood, read only while a pin is expected: the arrival glides them from there.
        boolean expecting = mArrival.expecting();
        List<String> oldKeys = expecting || mArrival.running() ? pinKeys() : java.util.Collections.emptyList();
        float[] oldXY = expecting ? pinPlaces() : new float[0];
        int[] oldPage = expecting ? pinPages() : new int[0];
        mPinned = new ArrayList<>(apps);
        feedPinArt();
        // Pins picked into Home's carry stay empty in the places they now stand.
        if (!mPickedPins.isEmpty()) syncPickedPins();
        mDeckDrawer.invalidateContent();
        place();
        // The same pins again (new art, a badge) leave an arrival running; any other hand ends it.
        if (mArrival.running() && !oldKeys.equals(pinKeys())) {
            if (mArrivalAnimator != null) mArrivalAnimator.cancel();
            endArrival();
        }
        if (expecting) {
            List<String> newKeys = pinKeys();
            int at = mArrival.arrived(oldKeys, newKeys, mPinned.size(), android.os.SystemClock.uptimeMillis());
            if (at >= 0) startArrival(at, oldKeys, oldXY, oldPage, newKeys);
        }
        invalidate();
    }

    /**
     * The pin keyed {@code key} (its catalogue entry's stable id, or a folder's) is about to be put
     * on the deck from elsewhere: when it comes, it grows into its slot and the others make room.
     */
    void expectArrival(@NonNull String key) {
        mArrival.expect(key, android.os.SystemClock.uptimeMillis());
    }

    /** The pins' keys, in order. */
    @NonNull
    private List<String> pinKeys() {
        List<String> keys = new ArrayList<>(mPinned.size());
        for (int i = 0; i < mPinned.size(); i++) keys.add(DeckArrival.keyOf(mPinned.get(i)));
        return keys;
    }

    /**
     * Each pin's icon centre in the deck's strip as last placed, across then down; zeros with no
     * deck. The centre, not the slot's left: with the even spread a new pin narrows every slot.
     */
    @NonNull
    private float[] pinPlaces() {
        float[] xy = new float[2 * mPinned.size()];
        if (!mDeckShown) return xy;
        for (int i = 0; i < mPinned.size(); i++) {
            int slot = mDeck.slotOf(i);
            xy[2 * i] = mDeck.pageOf(i) * mDeck.pageWidth() + mDeck.slotLeft(slot) + mDeck.targetPx / 2f;
            xy[2 * i + 1] = mDeck.slotCentreY(slot);
        }
        return xy;
    }

    /** Each pin's page as last placed. */
    @NonNull
    private int[] pinPages() {
        int[] pages = new int[mPinned.size()];
        if (!mDeckShown) return pages;
        for (int i = 0; i < mPinned.size(); i++) pages[i] = mDeck.pageOf(i);
        return pages;
    }

    /**
     * Pin {@code at} has just been put on the deck: its page comes in front if it is not, then it
     * grows into its slot while the pins already there glide to theirs. With reduced motion or
     * animations off it fades in and the others stand at once; with no deck shown it just stands.
     */
    private void startArrival(int at, @NonNull List<String> oldKeys, @NonNull float[] oldXY,
                              @NonNull int[] oldPage, @NonNull List<String> newKeys) {
        if (!mDeckShown || mDrop.active() || !isAttachedToWindow()) return;
        Context context = getContext();
        if (!ValueAnimator.areAnimatorsEnabled() || com.termux.app.AnimationSpeed.isOff(context)) return;
        boolean grows = !ReducedMotion.isEnabled(context);
        mArrival.begin(at, oldKeys, oldXY, oldPage, newKeys, pinPlaces(), pinPages(), mPinned.size(), grows);
        int page = mDeck.pageOf(at);
        mArrivalDelayMs = 0L;
        if (page != mAppPage) {
            setAppPage(page, true);
            if (grows) mArrivalDelayMs = AppDeckLayout.PAGE_SETTLE_MS;
        }
        if (mArrivalOffsets.length < 2 * mPinned.size()) mArrivalOffsets = new float[2 * mPinned.size()];
        ValueAnimator animator = mArrivalAnimator;
        if (animator == null) {
            animator = ValueAnimator.ofFloat(0f, 1f);
            animator.setInterpolator(null);
            animator.addUpdateListener(a -> {
                arrivalFrame(a.getCurrentPlayTime() - mArrivalDelayMs);
                invalidate();
            });
            animator.addListener(new AnimatorListenerAdapter() {
                @Override public void onAnimationEnd(Animator a) {
                    endArrival();
                }
            });
            mArrivalAnimator = animator;
        }
        animator.cancel();
        animator.setDuration(mArrivalDelayMs + Math.max(DeckArrival.GROW_MS, DeckArrival.GLIDE_MS));
        arrivalFrame(-mArrivalDelayMs);
        animator.start();
    }

    /** The arrival's frame {@code elapsedMs} in (negative while a page turn brings it in front). */
    private void arrivalFrame(long elapsedMs) {
        if (!mArrival.running()) return;
        // A carry over the deck owns the pins' places from its first move.
        if (mDrop.active()) {
            endArrival();
            return;
        }
        long t = Math.max(0L, elapsedMs);
        int n = Math.min(mArrival.count(), mArrivalOffsets.length / 2);
        for (int i = 0; i < n; i++) {
            mArrivalOffsets[2 * i] = mArrival.offset(i, false, t, mEase);
            mArrivalOffsets[2 * i + 1] = mArrival.offset(i, true, t, mEase);
        }
        mArrivalScale = mArrival.scale(t);
        mArrivalAlpha = elapsedMs < 0L ? 0f : mArrival.alpha(t);
        mDeckDrawer.setArrival(mArrivalOffsets, n, mArrival.arriving(), mArrivalScale, mArrivalAlpha);
    }

    /** The arrival ended, or a carry or a new hand of pins took over: every pin stands at rest. */
    private void endArrival() {
        if (!mArrival.running()) return;
        mArrival.end();
        mDeckDrawer.setArrival(null, 0, -1, 1f, 1f);
        invalidate();
    }

    /** Pin {@code index}'s arrival scale now (1 at rest), for tests. */
    float arrivalScale(int index) {
        return mArrival.running() && index == mArrival.arriving() ? mArrivalScale : 1f;
    }

    /** Pin {@code index}'s arrival offset across now, in px, for tests. */
    float arrivalOffset(int index) {
        return mArrival.running() && 2 * index < mArrivalOffsets.length ? mArrivalOffsets[2 * index] : 0f;
    }

    /** Runs the arrival to the frame {@code elapsedMs} in, for tests. */
    void arrivalAt(long elapsedMs) {
        arrivalFrame(elapsedMs - mArrivalDelayMs);
        if (DeckArrival.done(elapsedMs - mArrivalDelayMs)) {
            if (mArrivalAnimator != null) mArrivalAnimator.cancel();
            endArrival();
        }
    }

    /**
     * Whether the apps area can show the terminal's app search matches: the app deck, wherever the
     * layout put it, or on a shell's Dock with none the row nearest the keyboard, which gives way.
     */
    boolean canShowSearchResults() {
        if (gridShows(com.termux.app.controlbar.dock.DockBlock.PINNED_APPS)) return true;
        return mMatchesMayGiveWay && placement() == DockPlacement.Case.CHANGED
            && giveWayRow(placedTyping()) >= 0;
    }

    /** See {@link #mMatchesMayGiveWay}. */
    void setMatchesMayGiveWay(boolean may) {
        mMatchesMayGiveWay = may;
    }

    /**
     * The grid row that gives way to the matches while {@code typing}: the Dock's last row (the
     * nearest the keyboard, the outermost column on a rail), never the top row or the A-Z strip;
     * -1 when there is none.
     */
    private int giveWayRow(boolean typing) {
        List<com.termux.app.controlbar.dock.DockRow> grid = mButtonRows.gridRows(typing);
        for (int i = grid.size() - 1; i >= 0; i--) {
            com.termux.app.controlbar.dock.DockRow row = grid.get(i);
            if (row.isTop() || row.holdsOnlyAz()) continue;
            return i;
        }
        return -1;
    }

    /** How many matches the apps area holds at once: the deck's page, or the rail's run. */
    int searchCapacity() {
        if (mDeckShown) return Math.max(1, mDeck.perPage);
        return mPinFit > 0 ? mPinFit : SEARCH_RAIL_CAPACITY;
    }

    /**
     * Shows the terminal's app search matches in the pins' place, the first lit as {@code focus}
     * says, or (null or empty) puts the pins back on the page the user was on. The cells are
     * swapped, nothing more: no layout beyond the one the cells already need. Returns how many
     * matches are drawn (the first ones), 0 when none are shown.
     */
    int setSearchResults(@Nullable List<PinnedApp> results, int focus) {
        int shown = 0;
        boolean show = results != null && !results.isEmpty() && canShowSearchResults();
        if (show) {
            if (!mSearchShown) {
                if (mDrop.active()) endDrop();
                mBasePinned = mPinned;
                // A Dock with no deck gives its row to the matches: the same band, the deck's cells.
                if (!gridShows(com.termux.app.controlbar.dock.DockBlock.PINNED_APPS)) {
                    mSearchGivesWay = true;
                    mPinFit = 0;
                }
                mSavedAppPage = mAppPage;
                mSavedRunPage = mRunPage;
                mSearchShown = true;
                stopPageAnimation();
                mAppPage = 0;
                mRunPage = 0;
            }
            mSearchFocus = focus;
            applyPinnedApps(results);
            shown = results.size();
            // More matches than the row fits: it shows what it holds, so no cell turns to "more".
            if (!mDeckShown && mRunPages > 1 && !mPinnedCells.isEmpty()
                    && mPinnedCells.size() < results.size()) {
                shown = mPinnedCells.size();
                applyPinnedApps(new ArrayList<>(results.subList(0, shown)));
            }
            return shown;
        }
        if (!mSearchShown) return 0;
        mSearchShown = false;
        mSearchFocus = -1;
        List<PinnedApp> base = mBasePinned;
        mBasePinned = Collections.emptyList();
        if (mSearchGivesWay) {
            mSearchGivesWay = false;
            mPinFit = 0;
        }
        mAppPage = mSavedAppPage;
        mRunPage = mSavedRunPage;
        stopPageAnimation();
        applyPinnedApps(base);
        return 0;
    }

    /**
     * The App deck's band on screen, for the A-Z scrub that fills it with a letter's apps; false
     * with no deck shown.
     */
    boolean deckBoundsOnScreen(@NonNull RectF out) {
        if (!mDeckShown || mDeck.deckRight <= mDeck.plateLeft || mDeck.deckBottom <= mDeck.deckTop) {
            return false;
        }
        int[] at = new int[2];
        getLocationOnScreen(at);
        float top = at[1] + contentTopPx();
        out.set(at[0] + mDeck.plateLeft, top + mDeck.deckTop, at[0] + mDeck.deckRight, top + mDeck.deckBottom);
        return true;
    }

    /**
     * The deck's app nearest a screen point inside its band (the band reaching
     * {@link #DECK_SLOT_SLACK_DP} past its rim, for a thumb arriving from the letters), its icon as
     * drawn in {@code iconOut} on screen; -1 for none.
     */
    int deckSlotAt(float screenX, float screenY, @NonNull RectF iconOut) {
        RectF band = new RectF();
        if (!deckBoundsOnScreen(band) || mPinnedCells.isEmpty()) return -1;
        float slack = dp(DECK_SLOT_SLACK_DP);
        if (screenX < band.left || screenX > band.right
            || screenY < band.top - slack || screenY > band.bottom + slack) {
            return -1;
        }
        int[] at = new int[2];
        getLocationOnScreen(at);
        float x = screenX - at[0];
        float y = screenY - at[1] - contentTopPx();
        int best = -1;
        float bestDistance = Float.MAX_VALUE;
        for (int i = 0; i < mPinnedCells.size(); i++) {
            RectF cell = mPinnedCells.get(i);
            float dx = x - cell.centerX();
            float dy = y - cell.centerY();
            float distance = dx * dx + dy * dy;
            if (distance < bestDistance) {
                bestDistance = distance;
                best = i;
            }
        }
        if (best < 0 || mPinnedFirst + best >= mPinned.size()) return -1;
        RectF cell = mPinnedCells.get(best);
        float half = com.termux.app.launcher.icon.AppDeckGeometry.diameterPx(mDeck.iconDensity(mKit.density)) / 2f;
        float cx = at[0] + cell.centerX();
        float cy = at[1] + contentTopPx() + cell.centerY();
        iconOut.set(cx - half, cy - half, cx + half, cy + half);
        return mPinnedFirst + best;
    }

    /** How far past the deck's rim a finger still holds an app, in dp: the floating strip's slack. */
    private static final float DECK_SLOT_SLACK_DP =
        com.termux.app.launcher.az.AzFloatingStripPolicy.SLOT_VERTICAL_SLACK_DP;

    /** Whether the terminal's app search matches stand in the pins' place, for tests. */
    boolean searchShown() {
        return mSearchShown;
    }

    /** How many pins the bar holds, apps and folders. */
    int pinnedAppCount() {
        return mPinned.size();
    }

    /** The packages whose pinned icons carry a notification dot; empty while dots are off. */
    public void setDotPackages(@NonNull Set<String> packages) {
        if (mDotPackages.equals(packages)) return;
        mDotPackages = packages.isEmpty() ? Collections.emptySet() : new HashSet<>(packages);
        askBead();
        mFrequent.setDots(mDotPackages);
        mDeckDrawer.invalidateContent();
        invalidate();
    }

    /** The tint correction layer's colour, alpha included ({@link ControlBarTint}); alpha 0 is none. */
    @androidx.annotation.ColorInt private int mTint;
    private final Paint mTintPaint = new Paint();
    /** The sheet's hairlines (DockedSheet): the bar's ink at the capsules' border alpha. */
    private final Paint mSeamPaint = new Paint();
    /** Whether the bar is part of Docked's one sheet: a hairline where the palette meets its row. */
    private boolean mSheet;
    /** Whether the launcher's keyboard stands under the bar in that sheet: a hairline along its bottom. */
    private boolean mKeyboardSeam;

    /** The layer drawn over the glass: set at a page's rest, or blended on a crossing's frames; allocates nothing. */
    public void setTint(@androidx.annotation.ColorInt int tint) {
        if (mTint == tint) return;
        mTint = tint;
        invalidate();
    }

    /** The layer now. */
    int tint() {
        return mTint;
    }

    /** The bar's parts are pieces of {@code skin}'s plastic as far as it has come in. */
    void setRetroCase(@Nullable com.termux.app.chrome.RetroCaseSkin skin) {
        mKit.setSkin(skin);
        if (skin == null) return;
        skin.follow(this);
        // The pills draw their content in the kit's ink from the row, a sibling of the bar.
        skin.follow(mFoldRow);
    }

    /** The skin put on or took off its case: the readings' own displays come and go with it. */
    void retroCaseChanged() {
        place();
        invalidate();
    }

    /** The ink the bar was given at a page's rest, never a crossing's blend. */
    private int mRestInk;

    /** The ink alone, the accent kept: a crossing's blend, set on its frames, allocating nothing. */
    public void setInk(int ink) {
        if (mKit.ownInk == ink) return;
        mKit.ownInk = ink;
        inksChanged();
    }

    /** The bar's inks on its glass: {@code ink} for marks and tools, {@code accent} for what is lit. */
    public void setInks(int ink, int accent) {
        refreshSchemeRoles();
        mRestInk = ink;
        if (mClockArt != null && mClockArt.setInk(mKit.keptInk(ink))) invalidate();
        if (mKit.ownInk == ink && mKit.ownAccent == accent) return;
        mKit.ownInk = ink;
        mKit.ownAccent = accent;
        // The pills draw their content in this ink from the row, a sibling of the bar.
        if (mFoldRow != null) mFoldRow.invalidate();
        inksChanged();
    }

    private void inksChanged() {
        followCase();
        // The capsules' backing is the glass's, under the plastic where there is any.
        mKit.capsuleBacking = ReadingPill.backingColor(mKit.ownInk);
        mPlaceBacking = PlacePill.backingColor(mKit.ownInk, mKit.ownAccent, PLACE_TARGET);
        invalidate();
    }

    /** The accent the deck's bead and dots were last drawn in. */
    private int mDeckAccent;

    /** The inks as far as the plastic has come in; the clock's face and the deck, which are kept drawn, take theirs once. */
    private void followCase() {
        mKit.followCase();
        if (mClockArt != null) mClockArt.setInk(mKit.keptInk(mRestInk));
        int kept = mKit.keptAccent();
        // Told after this frame: the field's views may ask for a layout, and this may be a draw.
        if (mFieldInks != null && (mFieldInk != fieldInk() || mFieldAccent != kept)) AtOnce.post(this, this::tellFieldInks);
        if (kept == mDeckAccent) return;
        mDeckAccent = kept;
        // The bead and the plain dot wear the accent: the deck is recorded again.
        askBead();
        mFrequent.askBead();
        mDeckDrawer.invalidateContent();
        mFrequent.invalidateContent();
    }

    /**
     * Reads the scheme's tertiary and secondary from the bar's theme, which carries the launcher
     * scheme's palette (wallpaper colours included) when it is active, for the memory and battery
     * glyph fills (#491). Falls back to the kit's defaults where the theme has none.
     */
    private void refreshSchemeRoles() {
        int tertiary = com.google.android.material.color.MaterialColors.getColor(this,
            com.google.android.material.R.attr.colorTertiary, mKit.tertiary);
        int secondary = com.google.android.material.color.MaterialColors.getColor(this,
            com.google.android.material.R.attr.colorSecondary, mKit.secondary);
        if (tertiary == mKit.tertiary && secondary == mKit.secondary) return;
        mKit.tertiary = tertiary;
        mKit.secondary = secondary;
        invalidate();
    }

    /** The place badge's backing now, for tests. */
    int placeBacking() {
        return mPlaceBacking;
    }

    /** Lights {@code tools}: their icons wear the accent over a faint accent cell. */
    public void setLitTools(@NonNull java.util.Set<ControlBarTool> tools) {
        if (mLitTools.equals(tools)) return;
        mLitTools = tools;
        invalidate();
        mAccess.invalidateRoot();
    }

    /** Docked's one sheet ({@link DockedSheet}): whether the bar joins it, and the keyboard's seam. */
    public void setSheet(boolean joins, boolean keyboardSeam) {
        if (mSheet == joins && mKeyboardSeam == keyboardSeam) return;
        mSheet = joins;
        mKeyboardSeam = keyboardSeam;
        invalidate();
    }

    /**
     * How far the card runs on past the bar's flush edge, px ({@link ControlBarPlacement#footPx},
     * {@link ControlBarPlacement#sideFootPx}): only the outline moves, over glass already laid that far ({@link FlushGlass}).
     */
    public void setFootPx(int footPx) {
        int foot = Math.max(0, footPx);
        if (mFootPx == foot) return;
        mFootPx = foot;
        invalidateOutline();
    }

    int footPx() {
        return mFootPx;
    }

    /** How much of what the card runs on below the bar the launcher's keyboard covers, 0 to 1. */
    private float mFootCovered;

    /** {@link #mFootCovered} on this frame, for the glass ({@link com.termux.app.chrome.GlassFoot}). */
    public void setFootCovered(float covered) {
        if (mFootCovered == covered) return;
        mFootCovered = covered;
        com.termux.app.chrome.GlassFoot.apply(getBackground(), 0, covered);
    }

    /** The most the card runs on past the bar ({@link #setFootPx}), set once per reach. */
    public void setFootReachPx(int reachPx) {
        mFootReachPx = Math.max(0, reachPx);
    }

    /** A row's card reaches past no side but its bottom ({@link #liveReachBottomPx}); a rail's past its own. */
    @Override public int liveReachPx() {
        return flushAtSide() ? mFootReachPx : 0;
    }

    private boolean flushAtSide() {
        return mFlush == ControlBarPlacement.FlushEdge.LEFT || mFlush == ControlBarPlacement.FlushEdge.RIGHT;
    }

    /**
     * Live blur records what lies under the foot too, below the bar only: the card's glass is laid
     * that far past its bottom (to the screen's edge where it is the sheet behind the keyboard).
     */
    @Override public int liveReachBottomPx() {
        return flushAtSide() ? 0 : mFootReachPx;
    }

    /** The screen edge the bar stands flush against (Docked): its corners there are square. */
    public void setFlush(@NonNull ControlBarPlacement.FlushEdge flush) {
        if (mFlush == flush) return;
        mFlush = flush;
        // A Docked top spot's ends keep clear of the screen's corners (topEndPadPx).
        if (mTopSpot != null) place();
        updateCapsuleRadii();
        invalidateOutline();
    }

    /**
     * Whether the badge's tap, its More and the bar's hold open Overview. The bar's own long-press
     * action already reads "Overview", so the bar takes no second action of that name.
     */
    public void setOverviewTapEnabled(boolean enabled) {
        mOverviewTap = enabled;
    }

    /**
     * Edit mode is open: the bar takes no icon dragged from Home meanwhile ({@link #deckTakes}). A
     * press under way when it opens does nothing more. Edit mode's own layer has every touch.
     */
    void setEditing(boolean editing) {
        mEditing = editing;
        // A slide under way (pages turning, the letters up) is the finger's to finish; a press is not.
        DockFinger.Owner had = mFinger.owner();
        if (had == DockFinger.Owner.MARK || had == DockFinger.Owner.ITEM && !mFinger.on(DockFinger.On.BUTTONS)) mFinger.letGo();
        if (had == DockFinger.Owner.MARK) endCarry();
        removeCallbacks(mHold);
    }

    /** The card's corner radius; its glass is the background the controller sets. */
    public void setCornerRadiusPx(float radiusPx) {
        if (mCornerPx == radiusPx) return;
        mCornerPx = radiusPx;
        if (mTopSpot != null) place();
        updateCapsuleRadii();
        invalidateOutline();
        // The Workspaces capsule and the folded tabs nest their corners in the card's.
        invalidate();
    }

    /** The band at the card's bottom the A–Z letters of the layout in front stand in (a row of the card), px; 0 for none. */
    private int mAzBandPx;

    /**
     * Keeps {@code px} at the card's bottom, above its padding, for the A–Z letters (their own
     * view, laid out over it); the rows share what is left. 0 gives it back.
     */
    public void setAzBandPx(int px) {
        int band = Math.max(0, px);
        if (band == mAzBandPx) return;
        // The A–Z row comes and goes with the layout in front: part of the place move, whose record stands.
        if (!placeMoving(android.view.animation.AnimationUtils.currentAnimationTimeMillis())) snapshotForMorph();
        mAzBandPx = band;
        retargetMorph(true);
        place();
        invalidate();
    }

    /** The band kept for the A–Z letters, px. */
    int azBandPx() {
        return mAzBandPx;
    }

    // ---- the state morph (ControlBarMorph) ------------------------------------------------------

    /** The morph of the outline; null until the bar first has a state to stand in. */
    @Nullable private ControlBarMorph.Run mMorph;
    /** The palette's wanted height above the row, px; 0 while it is shut (control bar's search). */
    private float mPalettePx;
    /** The state's room the cells are placed in (bottom-anchored), px; 0 for none (a rail). */
    private int mRoomPx;
    /** The outline's height at the state's rest, px; -1 before the first. */
    private int mTargetPx = -1;
    @NonNull private final float[] mOutlineRect = new float[4];
    @NonNull private final float[] mOutlineRadii = new float[8];
    /** The card's corners under a top row standing apart on the board. */
    @NonNull private final float[] mApartRadii = new float[8];
    @NonNull private final android.graphics.Path mOutlinePath = new android.graphics.Path();
    /** The leaving state's content, recorded once as a morph starts and faded out over it. */
    @Nullable private Object mSnapNode;
    /** The arriving state's content while a morph runs, faded in. */
    @Nullable private Object mFreshNode;
    /** The leaving content's room, px: it stays on the bottom edge as it fades. */
    private int mSnapRoomPx;
    private boolean mSnapShown;
    /** Told when the bounds the morph wants change: the layout reads {@link #morphBoundsPx}. */
    @Nullable private Runnable mMorphListener;

    void setMorphListener(@Nullable Runnable listener) {
        mMorphListener = listener;
    }

    /**
     * The control bar's search opened the palette in the bar's glass, {@code px} tall above its
     * row (0 shuts it): the outline morphs to it; nothing is laid out per keystroke, only the
     * bounds once per morph.
     */
    public void setPaletteHeightPx(float px) {
        float height = Math.max(0f, px);
        if (height == mPalettePx) return;
        mPalettePx = height;
        retargetMorph(false);
    }

    /** Whether the palette stands in the bar's glass (asked open). */
    public boolean paletteOpen() {
        return mPalettePx > 0f;
    }

    /** The state the bar shows now; null for a rail or before its rows are read. */
    @Nullable
    ControlBarMorph.State morphState() {
        // The top spot is a capsule of its own height: no room to morph, its row centred in it.
        if (mTopSpot != null) return null;
        ControlBarRows rows = mRows;
        // Before the front is read there is no place: the layout's thickness stands.
        if (rows == null) return null;
        return ControlBarMorph.State.of(mForm, ControlBarPlacement.Place.of(rows.home),
            mPalettePx > 0f);
    }

    /** Works out the state's room and outline; morphs to it when it changed. */
    private void retargetMorph(boolean crossfade) {
        ControlBarMorph.State state = morphState();
        if (state == null) {
            mMorphState = null;
            mRoomPx = 0;
            mTargetPx = -1;
            if (mMorph != null) {
                mMorph = null;
                endMorphDrawing();
                invalidateOutline();
                notifyMorphBounds();
            }
            tellSet();
            return;
        }
        ControlBarRows rows = mRows;
        ControlBarPlacement.Place place = ControlBarPlacement.Place.of(rows == null || rows.home);
        boolean az = mAzBandPx > 0;
        ControlBarMorph.State before = mMorphState;
        boolean wasHome = mMorphHome;
        mMorphState = state;
        mMorphHome = place == ControlBarPlacement.Place.HOME;
        mPaletteLeaves = !state.holdsPalette() && ((before != null && before.holdsPalette())
            || (mPaletteLeaves && morphing()));
        mRoomPx = Math.round(ControlBarMorph.roomDp(state, place, az, mStatusInDock,
            layoutDp(placedTyping())) * mKit.density);
        // The palette's px stand above the room as they are: the palette's own number.
        int target = mRoomPx + (state.holdsPalette() && mPalettePx > 0f
            ? Math.round(mPalettePx) + paletteClearPx() : 0);
        if (target == mTargetPx && mMorph != null) {
            if (before != state) notifyMorphBounds();
            return;
        }
        mTargetPx = target;
        // The Dock goes to another height than the row's move set out for.
        if (!mRowMoves) endRowMove();
        long now = android.view.animation.AnimationUtils.currentAnimationTimeMillis();
        if (mMorph == null) {
            mMorph = new ControlBarMorph.Run(target);
        } else {
            boolean moving = placeMoving(now);
            // Home's two rows and its keyboard row are the fold's, which rides the keyboard: the
            // morph lands at once. A morph out of the fold (the palette) starts where it is drawn.
            // Coming from a Workspace, whose dock is one row too, is neither.
            // A row that comes or goes by itself is no fold: the height moves there from where it stands.
            boolean fromFold = wasHome && !moving && !mRowMoves && !mFieldGrows && foldState(before);
            boolean fold = fromFold && foldState(state);
            if (!fold && fromFold && mMorph.doneAt(now)) {
                mMorph = new ControlBarMorph.Run(ControlBarFold.heightPx(twoRowsRoomPx(),
                    appRowRoomPx(), mFold));
            }
            // The fail-safe: no frames to run on (animators off, not in a window), it lands now.
            boolean onItsWay = !mMorph.doneAt(now);
            boolean jump = fold || ridesRows() || !isAttachedToWindow() || getHeight() <= 0
                || !ValueAnimator.areAnimatorsEnabled() || ReducedMotion.isEnabled(getContext())
                || (moving && mPlaceFade);
            // Between Home and a Workspace the dock's height runs on the emphasized curve (#489).
            mMorph.retarget(target, now, jump, moving ? PlaceMorph.CURVE : null);
            mFieldMoves = !jump && (mFieldGrows || mFieldMoves);
            mFieldSets = !jump && (mFieldAsks && !moving || mFieldSets && onItsWay);
            if (jump) endMorphDrawing();
            if (!mMorph.doneAt(now)) postMorphFrame();
        }
        invalidateOutline();
        // Riding the keyboard the bounds hold either end's rows: nothing to lay out.
        if (!ridesRows()) notifyMorphBounds();
        tellSet();
    }

    /**
     * The bounds the layout gives the bar's row now, px: the larger of the morph's two ends
     * while it runs, its target at rest; -1 for a rail (the layout's own thickness).
     */
    public int morphBoundsPx() {
        if (mMorph == null) return -1;
        if (ridesRows()) return Math.max(mRowsTallestPx, mTargetPx);
        long now = android.view.animation.AnimationUtils.currentAnimationTimeMillis();
        if (folding(now)) {
            return (int) Math.ceil(ControlBarFold.boundsPx(twoRowsRoomPx(), mTargetPx, mFold,
                mForm == ControlBarForm.ONE_ROW));
        }
        return (int) Math.ceil(mMorph.boundsPx(now));
    }

    /** The outline's drawn height now, px: the view's height at rest or for a rail. */
    float outlineHeightPx() {
        if (mMorph == null) return getHeight();
        if (ridesRows()) return mRowsRidePx;
        long now = android.view.animation.AnimationUtils.currentAnimationTimeMillis();
        if (folding(now)) return ControlBarFold.heightPx(twoRowsRoomPx(), appRowRoomPx(), mFold);
        return mMorph.heightAt(now);
    }

    /** The outline's height while the keyboard moves and takes rows away or brings them, px; NaN at rest. */
    private float mRowsRidePx = Float.NaN;
    private int mRowsTallestPx;

    boolean ridesRows() {
        return !Float.isNaN(mRowsRidePx) && !paletteOpen();
    }

    /** How far below its place over the bar the folded tabs' row stands, on a bar whose rows come or go under it, px. */
    private float mFoldRowOffPx;

    void rideFoldRow(float offPx) {
        if (offPx == mFoldRowOffPx) return;
        mFoldRowOffPx = offPx;
        standFoldRow();
    }

    /** {@link ControlBar#rideRows}: the outline alone moves; the bounds change once at each end. */
    void rideRows(float heightPx, int tallestPx) {
        if (Float.compare(heightPx, mRowsRidePx) == 0 && tallestPx == mRowsTallestPx) return;
        int before = morphBoundsPx();
        mRowsRidePx = heightPx;
        mRowsTallestPx = tallestPx;
        if (ridesRows() && morphing()) landMorph();
        invalidateOutline();
        invalidate();
        if (morphBoundsPx() != before) notifyMorphBounds();
    }

    // ---- the keyboard fold (ControlBarFold) -----------------------------------------------------

    /** The state the morph last stood for; null before the first. */
    @Nullable private ControlBarMorph.State mMorphState;
    /** Whether that was Home's. */
    private boolean mMorphHome;
    /** The palette was asked shut and the morph out of it may still run: what stands above the room is its. */
    private boolean mPaletteLeaves;
    /** How far Home's top row has folded away: the keyboard's reveal, as the ride last read it. */
    private float mFold;

    /**
     * The keyboard's reveal on this frame ({@link ControlBarFold#fraction}): on Home the top row
     * folds that far, by its outline and alpha only. The bounds change once when the fold leaves
     * its form's end and once when it lands there; nothing is laid out in between.
     */
    public void setFold(float fold) {
        float value = Math.max(0f, Math.min(1f, fold));
        if (value == mFold) return;
        int before = morphBoundsPx();
        mFold = value;
        if (!folding(android.view.animation.AnimationUtils.currentAnimationTimeMillis())) return;
        invalidateOutline();
        invalidate();
        if (morphBoundsPx() != before) notifyMorphBounds();
    }

    /** Whether {@code state} is one of the fold's two ends: Home's two rows or its keyboard row. */
    private boolean foldState(@Nullable ControlBarMorph.State state) {
        return (state == ControlBarMorph.State.HOME || state == ControlBarMorph.State.KEYBOARD_UP)
            && mRows != null && mRows.home;
    }

    /** Whether the fold draws the outline now: Home's rows, no other morph running. */
    private boolean folding(long now) {
        return mMorph != null && foldState(mMorphState) && mMorph.doneAt(now);
    }

    /** Both rows' room on Home, px: the fold's open end and the box Home's cells stand in. */
    private int twoRowsRoomPx() {
        return Math.round(ControlBarMorph.roomDp(ControlBarMorph.State.HOME,
            ControlBarPlacement.Place.HOME, mAzBandPx > 0, mStatusInDock, layoutDp(placedTyping())) * mKit.density);
    }

    /** The app row's room on Home, px: the fold's folded end. */
    private int appRowRoomPx() {
        return Math.round(ControlBarMorph.roomDp(ControlBarMorph.State.KEYBOARD_UP,
            ControlBarPlacement.Place.HOME, mAzBandPx > 0, mStatusInDock, layoutDp(placedTyping())) * mKit.density);
    }

    /** Whether the cells stand in Home's two rows (the top row there, or folded away). */
    private boolean homePlaced() {
        return mRows != null && mRows.home && mKit.form == ControlBarForm.TWO_ROWS;
    }

    /** The palette's part of the outline drawn now, above the row, px: what the palette fills. */
    public float paletteDrawnPx() {
        if (mMorph == null) return 0f;
        return ControlBarMorph.paletteDrawnPx(outlineHeightPx(), mRoomPx, paletteClearPx());
    }

    /**
     * Whether a palette, open or on its way out, fills the outline above the row now; not a Dock
     * that is only changing its rows, whose outline stands above the room too.
     */
    boolean paletteInGlass() {
        return (mPalettePx > 0f || mPaletteLeaves) && paletteDrawnPx() > 0f;
    }

    /**
     * The row the palette stands on, px from the view's top: the state's room, the same one
     * {@link #paletteDrawnPx} stands above, so the palette's top is the outline's. Not the cells'
     * top ({@link #contentTopPx}): on Home those stand in both rows' box, a row above the room.
     */
    float paletteRowTopPx() {
        if (mMorph == null) return contentTopPx() - paletteClearPx();
        return ControlBarMorph.paletteRowTopPx(getHeight(), mRoomPx, paletteClearPx());
    }

    /** Whether a morph is running. */
    public boolean morphing() {
        return mMorph != null && !mMorph.doneAt(
            android.view.animation.AnimationUtils.currentAnimationTimeMillis());
    }

    /**
     * The row's top in the view, px: where the placed cells stand, on a side Dock that scrolls moved up
     * by as much as it is scrolled.
     */
    float contentTopPx() {
        return roomTopPx() - mRail.at();
    }

    /** The top of the room the cells are drawn in, px: they stand bottom-anchored in the state's room. */
    private float roomTopPx() {
        // Between Home and a Workspace the rows ride the outline's top (PlaceMorph).
        if (mSnapShown && placeMoving(android.view.animation.AnimationUtils.currentAnimationTimeMillis())) {
            return PlaceMorph.rowTopPx(getHeight(), outlineHeightPx());
        }
        return ControlBarCrossfade.nodeTopPx(getHeight(), mRoomPx > 0 ? contentHeightPx() : 0);
    }

    /**
     * The height the cells are placed in: the state's room, or the view's (a rail). Home's rows
     * stand in both rows' room whatever the form, bottom-anchored, so the app row keeps its place
     * as the top row folds away above it.
     */
    private int contentHeightPx() {
        if (mRoomPx <= 0) return getHeight();
        if (homePlaced()) return twoRowsRoomPx();
        return mRoomPx;
    }

    private void notifyMorphBounds() {
        if (mMorphListener != null) mMorphListener.run();
    }

    /**
     * Runs the morph's frames on one animator made once, restarted from the Run's own clock on
     * every retarget: each frame re-aims the outline and redraws; its end lands the morph.
     */
    private void postMorphFrame() {
        ValueAnimator animator = mMorphAnimator;
        if (animator == null) {
            animator = ValueAnimator.ofFloat(0f, 1f);
            animator.addUpdateListener(a -> {
                invalidateOutline();
                invalidate();
                standFoldRow();
                if (mRowMove.on()) placeAz();
            });
            animator.addListener(new AnimatorListenerAdapter() {
                private boolean mCancelled;

                @Override public void onAnimationStart(Animator a) {
                    mCancelled = false;
                }

                @Override public void onAnimationCancel(Animator a) {
                    mCancelled = true;
                }

                @Override public void onAnimationEnd(Animator a) {
                    if (!mCancelled) morphEnded();
                }
            });
            mMorphAnimator = animator;
        }
        animator.cancel();
        animator.setDuration(ControlBarMorph.DURATION_MS);
        animator.start();
    }

    @Nullable private ValueAnimator mMorphAnimator;

    /** The morph's time is up: it lands, and a shrinking bar's bounds follow now, once. */
    private void morphEnded() {
        ControlBarMorph.Run morph = mMorph;
        if (morph == null) return;
        boolean shrinks = getHeight() != (int) Math.ceil(morph.targetPx());
        morph.land();
        endMorphDrawing();
        invalidateOutline();
        invalidate();
        standFoldRow();
        if (shrinks) notifyMorphBounds();
        tellSet();
    }

    /** Lands any morph at once: the fail-safe when frames stop (detached). */
    private void landMorph() {
        mPlaceStartMs = -1L;
        if (mMorphAnimator != null) mMorphAnimator.cancel();
        if (mMorph == null) return;
        boolean was = !mMorph.doneAt(android.view.animation.AnimationUtils.currentAnimationTimeMillis());
        mMorph.land();
        endMorphDrawing();
        invalidateOutline();
        if (was) notifyMorphBounds();
        tellSet();
    }

    private void endMorphDrawing() {
        endRowMove();
        // A place move keeps its leaving parts to its own end (its fade outlasts a jumped height).
        if (placeMoving(android.view.animation.AnimationUtils.currentAnimationTimeMillis())) return;
        mSnapShown = false;
    }

    // ---- one dock between Home and a Workspace (PlaceMorph, #489) ------------------------------

    /** When the move between Home and a Workspace began, on the animation clock, ms; -1 for none. */
    private long mPlaceStartMs = -1L;
    /** Whether the move is a short cross-fade in place (Animation speed off, Reduce motion). */
    private boolean mPlaceFade;
    /** Whether the leaving pill's track and thumb are the move's to draw ({@link #mFromTrack}). */
    private boolean mPlaceFrom;
    /** The leaving pill's track and thumb, the arriving one's, and the one drawn now, in room px. */
    @NonNull private final float[] mFromTrack = new float[4];
    @NonNull private final float[] mFromThumb = new float[4];
    @NonNull private final float[] mToTrack = new float[4];
    @NonNull private final float[] mToThumb = new float[4];
    @NonNull private final float[] mPillNow = new float[4];
    @NonNull private final float[] mPillAlong = new float[2];
    @NonNull private final RectF mPillRect = new RectF();
    /** What drawContent's pill draws: its own track and thumb, and its lit pip's share of the on-accent ink. */
    private boolean mPillChrome = true;
    private float mPillLitInk = 1f;

    /** Whether that move runs and things travel in it: not with Reduce motion, whose move is a fade. */
    boolean placeGlides(long now) {
        return placeMoving(now) && !mPlaceFade && isAttachedToWindow();
    }

    /** Whether the move between Home and a Workspace runs at {@code now}. */
    boolean placeMoving(long now) {
        return mPlaceStartMs >= 0L && PlaceMorph.runningAt(now - mPlaceStartMs, mPlaceFade);
    }

    /**
     * Home came in front or went (#489): one dock changes height in place. What it shows now is
     * recorded once to fade out; the pill's track and thumb are left out of the record, for the
     * move to draw one of each from this pill to the next. A rail, a bar not on screen or a first
     * front have no move.
     */
    private void beginPlaceMove() {
        mPlaceStartMs = -1L;
        if (com.termux.app.window.AtOnce.on()) {
            mSnapShown = false;
            return;
        }
        if (mRows == null || mKit.form.isRail()) {
            snapshotForMorph();
            return;
        }
        long now = android.view.animation.AnimationUtils.currentAnimationTimeMillis();
        Context context = getContext();
        mPlaceFade = PillThumb.fades(com.termux.app.AnimationSpeed.isOff(context),
            ReducedMotion.isEnabled(context) || !ValueAnimator.areAnimatorsEnabled());
        mPlaceFrom = !mPlaceFade && pillNow(mFromTrack, mFromThumb, now);
        mPillChrome = !mPlaceFrom;
        mPillLitInk = 1f;
        try {
            snapshotForMorph();
        } finally {
            mPillChrome = true;
        }
        if (!mSnapShown) return;
        mPlaceStartMs = now;
        postInvalidateOnAnimation();
    }

    /** The pill the bar shows now, its track and thumb in room px; false with none to move. */
    private boolean pillNow(@NonNull float[] track, @NonNull float[] thumb, long now) {
        ControlBarRows rows = mRows;
        if (rows == null || mStripRail) return false;
        if (rows.home) {
            return PlaceMorph.pagesPill(mStrip, mStripStart, mStripRoom, stripScrollPx(now), mStripBandFrom, mStripBandTo,
                mPillThumb.slotAt(now), mKit.density, track, thumb, mPillAlong);
        }
        return PlaceMorph.windowPill(mStrip, rows.pipCount, mStripStart, mStripBandFrom, mStripBandTo,
            rows.litIndex() - mPipFirst, mKit.density, track, thumb);
    }

    /**
     * A frame of the move: the rows ride the outline's top; one pill track and one accent thumb go
     * from the leaving pill's to the arriving one's, the leaving parts (recorded once) fade out
     * over it and the arriving ones fade in. Without an arriving pill the leaving track and thumb
     * fade with their parts.
     */
    @androidx.annotation.RequiresApi(api = android.os.Build.VERSION_CODES.Q)
    private void drawPlaceMove(@NonNull android.graphics.RecordingCanvas canvas, long now) {
        long elapsed = now - mPlaceStartMs;
        boolean fade = mPlaceFade;
        float progress = PlaceMorph.progress(elapsed, fade);
        float leavingAlpha = PlaceMorph.leavingAlpha(elapsed, fade);
        boolean travels = mPlaceFrom && pillNow(mToTrack, mToThumb, now);
        int save = canvas.save();
        canvas.translate(0f, PlaceMorph.rowTopPx(getHeight(), outlineHeightPx()));
        if (travels) {
            PlaceMorph.lerp(mFromTrack, mToTrack, progress, mPillNow);
            drawPillTrack(canvas, mPillNow);
            PlaceMorph.lerp(mFromThumb, mToThumb, progress, mPillNow);
            drawPillThumb(canvas, mPillNow);
        } else if (mPlaceFrom && leavingAlpha > 0f) {
            int layer = canvas.saveLayerAlpha(mFromTrack[0], mFromTrack[1], mFromTrack[2], mFromTrack[3],
                Math.round(255f * leavingAlpha));
            drawPillTrack(canvas, mFromTrack);
            drawPillThumb(canvas, mFromThumb);
            canvas.restoreToCount(layer);
        }
        android.graphics.RenderNode leaving = (android.graphics.RenderNode) mSnapNode;
        leaving.setAlpha(leavingAlpha);
        canvas.drawRenderNode(leaving);
        if (mFreshNode == null) mFreshNode = new android.graphics.RenderNode("control-bar-arriving");
        android.graphics.RenderNode arriving = (android.graphics.RenderNode) mFreshNode;
        int room = Math.max(1, contentHeightPx());
        arriving.setPosition(0, 0, getWidth(), room);
        android.graphics.RecordingCanvas fresh = arriving.beginRecording(getWidth(), room);
        mPillChrome = !travels;
        mPillLitInk = travels ? PlaceMorph.CURVE.at(progress) : 1f;
        try {
            drawContent(fresh);
        } finally {
            mPillChrome = true;
            mPillLitInk = 1f;
            arriving.endRecording();
        }
        arriving.setAlpha(PlaceMorph.arrivingAlpha(elapsed, fade));
        canvas.drawRenderNode(arriving);
        canvas.restoreToCount(save);
    }

    private void drawPillTrack(@NonNull Canvas canvas, @NonNull float[] edges) {
        mPillRect.set(edges[0], edges[1], edges[2], edges[3]);
        mKit.capsule.draw(canvas, mPillRect, mPillRect.height() / 2f, mKit.capsuleBacking, mKit.ink,
            CapsuleLook.Role.TOOLS);
    }

    private void drawPillThumb(@NonNull Canvas canvas, @NonNull float[] edges) {
        mPillRect.set(edges[0], edges[1], edges[2], edges[3]);
        float corner = PlaceMorph.cornerPx(mPillRect.width(), mPillRect.height());
        mKit.drawMark(canvas, mPillRect, corner);
    }

    /**
     * Records what the bar shows now, once, so the next state's parts fade in over it. A software
     * build (below Android 10) has no node to record into: the arriving parts show at once.
     */
    private void snapshotForMorph() {
        if (ridesRows() || android.os.Build.VERSION.SDK_INT < android.os.Build.VERSION_CODES.Q || mRows == null
            || getWidth() <= 0 || getHeight() <= 0 || !isAttachedToWindow()) {
            mSnapShown = false;
            return;
        }
        if (mSnapNode == null) mSnapNode = new android.graphics.RenderNode("control-bar-leaving");
        android.graphics.RenderNode node = (android.graphics.RenderNode) mSnapNode;
        int room = contentHeightPx();
        node.setPosition(0, 0, getWidth(), room);
        android.graphics.RecordingCanvas canvas = node.beginRecording(getWidth(), room);
        mPictures = true;
        try {
            drawContent(canvas);
        } finally {
            mPictures = false;
            node.endRecording();
        }
        // Its alpha is all that changes from here: held as one picture, or every icon, shadow and
        // plate in it is blended on its own for each frame of the fade. It goes with the node.
        node.setUseCompositingLayer(true, null);
        mSnapRoomPx = room;
        mSnapShown = true;
    }

    /** A picture of the bar is being made that is kept after it changed: what moves by itself is in it as it is now. */
    private boolean mPictures;

    /** Whether an item that moves by itself may do so apart from the bar: this draw is the one on screen, each item in its place. */
    private boolean movesApart() {
        return !mGlide.running() && !mStaged && !mPictures;
    }

    // ---- placing ---------------------------------------------------------------------------------

    /** The glass's rim keeps to the outline: a morph moves the outline's top inside bounds that stand still. */
    private void syncGlassTop() {
        if (getBackground() == null || mTopSpot != null) return;
        com.termux.app.chrome.GlassTop.apply(getBackground(), cardTopPx());
    }

    /**
     * The drawn glass's top in the view, px: the outline's, under an empty top row standing apart on
     * the board. A top row that holds something is glass too, so the rim goes round both.
     */
    private int cardTopPx() {
        int top = drawnTopPx();
        if (!mStaged || !cardStandsApart() || mApartTopHolds) return top;
        return Math.max(top, Math.round(contentTopPx() + mApartDockTop));
    }

    @Override
    public void invalidateOutline() {
        super.invalidateOutline();
        syncGlassTop();
        if (mField != null) mField.edgeMoved();
    }

    @Override
    public void setBackground(@Nullable Drawable background) {
        super.setBackground(background);
        if (mFootCovered > 0f) com.termux.app.chrome.GlassFoot.apply(background, 0, mFootCovered);
        syncGlassTop();
    }

    @Override
    protected void onSizeChanged(int w, int h, int oldw, int oldh) {
        super.onSizeChanged(w, h, oldw, oldh);
        syncGlassTop();
        // A new height may round the top spot's corner differently: its glass is dressed again.
        if (mTopSpot != null) mTopSpot.dressGlass();
        place();
        // After this pass: what the Dock says over its rows is asked for by how wide an item is.
        if (w != oldw) AtOnce.post(this, mListener::onDockWidth);
    }

    @Nullable private Runnable mPlacedListener;

    /** Runs after the items were placed anew: what stands between them follows. */
    void setPlacedListener(@Nullable Runnable listener) {
        mPlacedListener = listener;
    }

    /** The widest room across the bar no item stands in, as tall as the items, in own px. */
    void widestFree(@NonNull Rect out) {
        List<Integer> ids = new ArrayList<>();
        mAccess.getVisibleVirtualViews(ids);
        List<RectF> taken = new ArrayList<>();
        for (int id : ids) {
            RectF bounds = boundsOf(id);
            if (bounds != null && !bounds.isEmpty()) taken.add(bounds);
        }
        float top = Float.MAX_VALUE;
        float bottom = 0f;
        for (RectF rect : taken) {
            top = Math.min(top, rect.top);
            bottom = Math.max(bottom, rect.bottom);
        }
        // The camera's gap is no room either.
        if (mGapToPx > mGapFromPx) taken.add(new RectF(mGapFromPx, 0f, mGapToPx, getHeight()));
        java.util.Collections.sort(taken, (a, b) -> Float.compare(a.left, b.left));
        float from = 0f;
        // A Docked bar reaches up behind Android's status bar: its items stand under that.
        int own = Math.round(contentTopPx());
        if (bottom > top) out.set(0, own + (int) top, 0, own + (int) Math.ceil(bottom));
        else out.set(0, mTopInsetPx, 0, getHeight());
        for (int i = 0; i <= taken.size(); i++) {
            float to = i < taken.size() ? taken.get(i).left : getWidth();
            if (to - from > out.width()) {
                out.left = (int) Math.ceil(from);
                out.right = (int) to;
            }
            if (i < taken.size()) from = Math.max(from, taken.get(i).right);
        }
    }

    /** The top spot's own part (glass, standing under the status bar); null for the Dock. */
    @Nullable
    TopSpot topSpot() {
        return mTopSpot;
    }

    /** Whether this is the top bar and it stands there ({@link TopSpot#stands}). */
    boolean standsOnTop() {
        return mTopSpot != null && mTopSpot.stands();
    }

    @NonNull
    @Override
    public android.view.WindowInsets onApplyWindowInsets(@NonNull android.view.WindowInsets insets) {
        // The root consumes the system insets before they reach the layers; the top spot reads the pane's own.
        if (mTopSpot != null) mTopSpot.follow();
        return super.onApplyWindowInsets(insets);
    }

    private float dp(float value) {
        return mKit.dp(value);
    }

    /** Places every cell for the rows, the pinned apps and the size. */
    private void place() {
        DockButtonPress press = mButtonPress;
        int pressed = mButtonPressed;
        placeCells();
        if (press != null) keepButtonPress(press, pressed);
        else mFinger.grabs = false;
        wantButtonArt();
        // The page actions follow what was placed: a turning row shown, a page either side.
        syncPageActions();
        mAccess.invalidateRoot();
        // The Dock editor reads where the staged layout stands after this pass (and once more
        // when it is no longer staged, so it hears the geometry go).
        if (mStaged || !mStageGeometry.isEmpty()) postStageGeometry();
    }

    @Override
    protected void onLayout(boolean changed, int left, int top, int right, int bottom) {
        super.onLayout(changed, left, top, right, bottom);
        // The bar moved or the room settled: the staged layout's place in the window may differ.
        if (mStaged) postStageGeometry();
        standFoldRow();
    }

    private void placeCells() {
        int width = getWidth();
        int height = contentHeightPx();
        mToolCells.clear();
        mToolOrder.clear();
        mToolLabels.clear();
        mToolNames.clear();
        mPinnedCells.clear();
        mFrequent.clear();
        mRunMore.setEmpty();
        mRunPages = 1;
        mPlace.clearBadge();
        mReelSeen = mReelOn;
        mReelOn = false;
        mReelDrawer.rect().setEmpty();
        mStatusItems.clear();
        mStrip = new MarkStrip(0, 0f, 0f, 0f);
        mStripRoom = 0f;
        mPageScroll.fit(0, 0, 0f);
        mStripStart = 0f;
        mStripBandFrom = 0f;
        mStripBandTo = 0f;
        mStripRail = false;
        mDeckShown = false;
        mPinnedFirst = 0;
        mWorkspaceLeft.setEmpty();
        mWorkspaceRight.setEmpty();
        mCapsule.clear();
        mPipFirst = 0;
        mMarksMore.setEmpty();
        mAssistantMark.setEmpty();
        mMarksHidden = 0;
        mMarksMoreState = WindowStateMark.NONE;
        mPillGapPx = 0f;
        mTools.setLitInset(0f);
        mButtonItems.clear();
        mArtBesideItems.clear();
        mButtonCells.clear();
        mButtonPills.clear();
        mButtonDividers.clear();
        mTurnDividers.clear();
        mTurnItems.clear();
        mTurnCells.clear();
        mTurnPills.clear();
        mTurnBands.clear();
        mTurnDotsY = 0f;
        // The cells are placed again: no plate stays on whatever lands under an old index.
        mButtonPressed = -1;
        mButtonsBand.setEmpty();
        mStageRowRects.clear();
        mStageNewRows.clear();
        mStageNewRowsBefore.clear();
        mDrawnCopies.clear();
        mAzStage.setEmpty();
        mAzItem.setEmpty();
        ControlBarRows rows = placedRows();
        boolean empty = rows == null || width <= 0 || height <= 0 || placement() == DockPlacement.Case.EMPTY;
        if (empty || !mKit.form.isRail()) mRail.fit(0f, 0f, 0f);
        // Every layout stands on its grid; an empty one places nothing (no room).
        if (empty) return;
        if (mTopSpot != null) {
            // Its rows, centred in the band under any room behind Android's status bar (Docked),
            // from one end pad to the other.
            float band = topBandPx();
            float tall = 0f;
            for (int i = 0; i < mButtonRows.gridRows(false).size(); i++) tall += gridRowPx(false, i);
            placeGrid(rows, width, mTopInsetPx + Math.max(0f, (band - tall) / 2f), topEndPadPx(),
                TopStatusBar.endPadPx(mKit.density));
        } else if (mKit.form.isRail()) {
            placeGridRail(rows, width, height);
        } else {
            placeGrid(rows, width, dp(ControlBarPlacement.PAD_DP + mButtonRows.underFieldDp(placedTyping())), dp(SIDE_PAD_DP), dp(SIDE_PAD_DP));
        }
    }

    /** The screen's top corner radius, px: a Docked top spot's ends stand in it. */
    private float mScreenCornerPx;

    void setScreenCornerPx(float px) {
        if (px == mScreenCornerPx) return;
        mScreenCornerPx = px;
        if (mTopSpot == null) return;
        place();
        invalidate();
    }

    /** The top spot's padding at its ends, px: Docked, its first and last piece clear the screen's round corners. */
    private float topEndPadPx() {
        if (mFlush == ControlBarPlacement.FlushEdge.NONE) return TopStatusBar.endPadPx(mKit.density);
        return TopStatusBar.dockedEndPadPx(mTopInsetPx, pieceCornerPx(topCornerPx(), topBandPx()), mScreenCornerPx,
            mKit.density);
    }

    /** The corner the card's top is drawn with at rest, px; in the top spot, half its band at most. */
    private float topCornerPx() {
        float corner = ControlBarMorph.topCornerPx(mCornerPx, mTopSpot != null ? topCornerBandPx() : getHeight());
        // Docked, small corners on the top row are none at all: what stands under it is cut straight.
        return mTopSpot != null && mFlush != ControlBarPlacement.FlushEdge.NONE
            ? ControlBarMorph.dockedRowCornerPx(mCornerPx, corner, dp(1f)) : corner;
    }

    /**
     * The height the top spot's corners round, px: its band, or with rows under each other the lower of
     * its first and last, so the pieces at the ends of both stand clear of the curve.
     */
    private float topCornerBandPx() {
        int rows = mButtonRows.gridRows(false).size();
        float band = topBandPx();
        return rows < 2 ? band : Math.min(band, Math.min(gridRowPx(false, 0), gridRowPx(false, rows - 1)));
    }

    /**
     * The room at the top spot's top that stands behind Android's status bar while Docked, px; 0
     * Floating. The items stand in the band under it ({@link #topBandPx}).
     */
    private int mTopInsetPx;

    /** The top spot's band, px: its height under the room behind Android's status bar. */
    private float topBandPx() {
        return Math.max(0, getHeight() - mTopInsetPx);
    }

    /** The room behind Android's status bar the top spot reaches into (Docked), px. */
    int topInsetPx() {
        return mTopInsetPx;
    }

    /** Whether a bare window's title line is joined under the top spot's left and right ends. */
    private boolean mLineBelowLeft;
    private boolean mLineBelowRight;
    /** How much of that line shows, px, as far as the corner: past it the two meet square. */
    private int mLineBelowPx = Integer.MAX_VALUE;
    @NonNull private final android.graphics.Path mJoinedRoom = new android.graphics.Path();
    /** Whether a bare window's title line stands on the Dock's top. */
    private boolean mLineAbove;
    /** How much of that line shows, px, as far as the corner: past it the two meet square. */
    private int mLineAbovePx = Integer.MAX_VALUE;

    /**
     * A title line stands on the Dock, or no longer: its top corners go square. {@code shownPx} of the
     * line shows: shorter than the corner, the corner rounds into the Dock again. Compares first.
     */
    void setLineAbove(boolean above, int shownPx) {
        int px = Math.min(shownPx, Math.round(outlineCornerPx()) + 1);
        if (above == mLineAbove && (!above || px == mLineAbovePx)) return;
        mLineAbove = above;
        mLineAbovePx = px;
        invalidateOutline();
    }

    boolean lineAbove() {
        return mLineAbove;
    }

    /** The Dock's outline's top as drawn now, px down the view (the morph's, bottom-anchored). */
    float outlineTopPx() {
        ControlBarMorph.outline(mOutlineRect, getWidth(), getHeight(), outlineHeightPx());
        return mOutlineRect[1];
    }

    /** The Dock's top corners as drawn now, px. */
    float outlineCornerPx() {
        return ControlBarMorph.topCornerPx(mCornerPx, getHeight() - outlineTopPx());
    }

    /** The top spot's corner as drawn, px ({@link #topCornerPx}): a line joined under it carries it on. */
    float shownCornerPx() {
        return topCornerPx();
    }

    /** The bar's ink for a part of it that is a view of its own ({@link BarDrawKit#keptInk}). */
    int inkColour() {
        return mKit.keptInk(mKit.ownInk);
    }

    /**
     * A title line is joined under the top spot's {@code left} and {@code right} ends, or no longer:
     * its bottom corner there goes square, the outline cutting its glass ({@link TopSpot#dressGlass}).
     * {@code shownPx} of the line shows: drawn in shorter than the corner, the corner rounds into the
     * spot again ({@link JoinedCorner}). Compares first.
     */
    void setLineBelow(boolean left, boolean right, int shownPx) {
        int px = Math.min(shownPx, Math.round(topCornerPx()) + 1);
        boolean moved = px != mLineBelowPx;
        mLineBelowPx = px;
        if (moved && mTopSpot != null) mTopSpot.setLineBelowPx(px);
        if (moved && left && right) invalidateOutline();
        if (left == mLineBelowLeft && right == mLineBelowRight) return;
        mLineBelowLeft = left;
        mLineBelowRight = right;
        invalidateOutline();
        if (mTopSpot != null) {
            mTopSpot.setLineBelow(left, right);
            mTopSpot.dressGlass();
        }
    }

    /**
     * The top spot reaches {@code px} up behind Android's status bar (Docked) or not (0): it grows by
     * the change, its band keeping its height. Compares first: a layout only on a change.
     */
    void setTopInsetPx(int px) {
        int inset = Math.max(0, px);
        if (inset == mTopInsetPx) return;
        int was = mTopInsetPx;
        mTopInsetPx = inset;
        android.view.ViewGroup.LayoutParams params = getLayoutParams();
        if (params != null && params.height >= 0) {
            params.height = Math.max(0, params.height - was + inset);
            setLayoutParams(params);
        }
        invalidateOutline();
    }

    /** The corner the card's bottom is drawn with at rest, px: square while the bar is flush. */
    private float bottomCornerPx() {
        return ControlBarMorph.bottomCornerPx(mFlush == ControlBarPlacement.FlushEdge.BOTTOM, mCornerPx, getHeight());
    }

    /**
     * Sets the badge's, the reading's and a Workspace's capsules' corner from the card's: each is
     * concentric with it at the gap it keeps from the card's edge. Worked out when the bar is
     * placed or its corner set, never per frame.
     */
    private void updateCapsuleRadii() {
        float density = dp(1f);
        // The pills stand in the top corners; the capsules and the deck in the bottom ones.
        // Every piece wears the card's rest corner less the air it stands in from the card's edge,
        // wherever it stands (pieceAirPx): Docked's square edge too.
        float card = topCornerPx();
        float pill = mPillGapPx <= 0f ? -1f
            : pieceCornerPx(card, dp(BADGE_HEIGHT_DP));
        boolean changed = pill != mPillRadiusPx;
        mPillRadiusPx = pill;
        mPlace.setCornerPx(pill);
        // The plates in the card's corners run with its arc (DockCard): the card as it now stands.
        // On a side Dock that scrolls they pass the corners, so each keeps its own.
        mKit.card.set(getWidth(), contentHeightPx() + mRail.pastPx(), topCornerPx(), bottomCornerPx(), mFlush);
        mKit.card.setPassing(mRail.scrolls());
        if (mReelOn) {
            // The reel is a piece like any other, wherever on the grid it stands.
            RectF reel = mReelDrawer.rect();
            float was = mReelDrawer.cornerPx();
            mReelDrawer.setCornerPx(pieceCornerPx(card,
                Math.min(reel.width(), reel.height())));
            changed |= mReelDrawer.cornerPx() != was;
        }
        // The groups' pills: the piece corner, held to half each one's height as it is drawn.
        float plates = pieceCornerPx(card, Float.MAX_VALUE);
        for (RectF plated : mButtonPills) {
            if (plated instanceof DockPlate && ((DockPlate) plated).cornerPx != plates) {
                ((DockPlate) plated).cornerPx = plates;
                changed = true;
            }
        }
        changed |= mStatusItems.shapeWindows(dp(DockButtonLook.PLATE_DP), plates, dp(DISPLAY_EDGE_DP));
        // The window tabs' lit fill stands inside the Windows piece: its corner less their gap.
        changed |= mPips.setPieceCornerPx(plates);
        // The Workspaces capsule takes the card's corner less its gap, like every piece.
        changed |= mCapsule.followCorner(card, density);
        if (mFrequent.onDeck() && mFrequent.followCorner(card, pieceAirPx())) {
            if (!mDeckShown) matchPlatesTo(mFrequent.geometry.radiusPx);
            changed = true;
        }
        if (mDeckShown) {
            float was = mDeck.radiusPx;
            followDeckCorner();
            if (mDeck.radiusPx != was) {
                mDeckDrawer.setGeometry(mDeck);
                matchPlatesTo(mDeck.radiusPx);
                changed = true;
            }
        }
        if (changed) invalidate();
    }

    /** The groups beside the apps wear their corner: they take the new one too. */
    private void matchPlatesTo(float radiusPx) {
        for (RectF plated : mButtonPills) {
            if (plated instanceof DockPlate && ((DockPlate) plated).matchesApps()) {
                DockPlate plate = (DockPlate) plated;
                plate.matchApps(plate.appsTop(), plate.appsBottom(), radiusPx);
            }
        }
    }

    /** The deck's and the tools pill's corner, concentric with the card's bottom corner. */
    private void followDeckCorner() {
        mDeck.followCorner(topCornerPx(), pieceAirPx(), mKit.density);
    }

    /**
     * The air a piece stands in from the card's edge, px: the inside air in the Dock and the rail,
     * the items' own in the top bar, which is its row ({@link StatusPlacement#topBarHeightPx}).
     */
    private float pieceAirPx() {
        return dp(mTopSpot != null ? DockButtonRows.ITEM_AIR_DP : ControlBarPlacement.INSIDE_AIR_DP);
    }

    /** The corner a piece {@code acrossPx} across wears in a card of {@code cardCornerPx} ({@link ControlBarPlacement#pieceCornerPx}). */
    private float pieceCornerPx(float cardCornerPx, float acrossPx) {
        return ControlBarPlacement.pieceCornerPx(cardCornerPx, acrossPx, pieceAirPx(), mKit.density);
    }

    /**
     * How far a button row's plates stand in from its line above and below, px: in the top spot the
     * row is the band, so its plates keep their own air from its edges, as its blocks do; in the
     * Dock 0, the card's padding being their air.
     */
    private float plateLineAirPx() {
        return mTopSpot != null ? dp(DockButtonRows.ITEM_AIR_DP) : 0f;
    }

    /**
     * The deck just placed is shown: its page held to its pages, its drawer given the geometry and
     * the page in front's pins their cells.
     */
    private void settleDeck() {
        mDeckShown = true;
        int last = mDeck.pages - 1;
        // The frequent apps' page stays in front when more or fewer pages of pins stand before it.
        if (mFrequentFront && mDeck.extraPage) mAppPage = last;
        if (mAppPage > last) {
            mAppPage = last;
            stopPageAnimation();
            mPagePos = mAppPage;
        } else if (mFinger.owner() != DockFinger.Owner.PAGES && !pageSettling()) {
            mPagePos = mAppPage;
        }
        mPagePos = Math.max(0f, Math.min(last, mPagePos));
        mDeckDrawer.setGeometry(mDeck);
        if (mTopSpot != null && topPinArtCount() != mTopArtFed) feedPinArt();
        // The art is rendered at the size the icons are drawn.
        mArtFeed.setDensity(mDeck.iconDensity(mKit.density));
        placeVisiblePinned();
    }

    /** The page in front's pinned apps as cells, for touch and TalkBack. */
    private void placeVisiblePinned() {
        mPinnedCells.clear();
        if (!mDeckShown) return;
        mPinnedFirst = mDeck.firstOf(mAppPage);
        AppDeckLayout.cellsOf(mDeck, mAppPage, mKit.density, mPinnedCells);
        mFrequent.setFront(onFrequentPage());
    }

    /** The user went to the frequent apps' page last, so it is the one that stays in front. */
    private boolean mFrequentFront;

    /** The Workspaces reel's position in its stations, and whether it still travels (tests). */
    float reelPosition() {
        return mReel.position();
    }

    boolean reelMoving() {
        return mReel.moving();
    }

    /** Whether the Workspaces capsule is placed: never beside the reel (tests). */
    boolean workspaceCapsuleShown() {
        return mCapsule.shown();
    }

    /** Where {@code zone} is drawn (its first cell); empty when the form has none. */
    @NonNull
    RectF zoneBounds(@NonNull ControlBarRows.Zone zone) {
        switch (zone) {
            case PLACE: return new RectF(mBadge);
            case MARKS:
                if (mStrip.count() == 0) return new RectF();
                RectF first = new RectF();
                stripCell(0, first);
                return first;
            case TOOLS:
                if (!mPinnedCells.isEmpty()) return new RectF(mPinnedCells.get(0));
                for (int i = 0; i < mToolOrder.size(); i++) {
                    ControlBarTool tool = mToolOrder.get(i);
                    if (tool != ControlBarTool.NAVIGATION && tool != ControlBarTool.SEARCH)
                        return new RectF(mToolCells.get(i));
                }
                return new RectF();
            default:
                ControlBarTool wanted = zone == ControlBarRows.Zone.NAVIGATION
                    ? ControlBarTool.NAVIGATION : ControlBarTool.SEARCH;
                int index = mToolOrder.indexOf(wanted);
                return index < 0 ? new RectF() : new RectF(mToolCells.get(index));
        }
    }

    /** The badge's wanted width in a row ({@link PlaceDrawer#fullWidth}). */
    private float badgeRowWidth(@NonNull ControlBarRows rows) {
        return mPlace.fullWidth(rows);
    }

    static final float BADGE_LABEL_GAP_DP = 8f;

    /** The badge's width in a span giving it {@code room} ({@link PlaceDrawer#badgeWidthWithin}). */
    float badgeWidthWithin(@NonNull ControlBarRows rows, float room) {
        return mPlace.badgeWidthWithin(rows, room);
    }

    float badgeIconOnlyWidth(@NonNull ControlBarRows rows) {
        return mPlace.iconOnlyWidth(rows);
    }

    /** What the badge reads after its icon in two rows ({@link PlaceDrawer#badgeLabel}). */
    @Nullable
    String badgeLabel(@NonNull ControlBarRows rows) {
        return mPlace.badgeLabel(rows);
    }

    /** The badge's length along the rail: on a Workspace its number above its icon. */
    private float badgeRailLength(@NonNull ControlBarRows rows) {
        return rows.home || rows.badgeKind == null ? dp(BADGE_HEIGHT_DP)
            : dp(6f) + textHeight() + dp(4f) + dp(BADGE_ICON_DP) + dp(8f);
    }

    /** How long a fixed zone runs along its line. */
    private float zoneLength(@NonNull ControlBarRows rows, @NonNull ControlBarRows.Zone zone,
                             boolean vertical, float tool) {
        switch (zone) {
            case PLACE: return vertical ? badgeRailLength(rows) : badgeRowWidth(rows);
            case MARKS:
                // A Workspace's pips before its tools: their own packed length, at most half the
                // line (the row's width, the rail's height).
                if (rows.home) return tool;
                float line = vertical ? contentHeightPx() : getWidth();
                return Math.min(line / 2f, WindowPips.packedPx(rows.marks.size(), pipCell(), dp(MARK_GAP_DP)));
            default: return tool;
        }
    }

    /**
     * Places one line's zones in their order from {@code start} to
     * {@code end} along it, on {@code centre} across it: the zones before the line's filling zone
     * (the marks, or the front's tools) packed from the start, the ones after it from the end, and
     * the filling zone between them.
     */
    private void placeLine(@NonNull ControlBarRows rows, @NonNull List<ControlBarRows.Zone> zones,
                           boolean vertical, float centre, float tool, float start, float end) {
        float gap = dp(INNER_GAP_DP);
        // The tools fill where a line holds them (a Workspace's one row); else the marks.
        int fill = zones.lastIndexOf(ControlBarRows.Zone.TOOLS);
        if (fill < 0) fill = zones.lastIndexOf(ControlBarRows.Zone.MARKS);
        if (fill < 0) fill = zones.size();
        RectF[] cells = new RectF[zones.size()];
        float limit = end;
        for (int i = zones.size() - 1; i > fill; i--) {
            float length = zoneLength(rows, zones.get(i), vertical, tool);
            cells[i] = cell(vertical, centre, zones.get(i), tool, limit - length, limit);
            limit -= length + gap;
        }
        float cursor = start;
        for (int i = 0; i < fill && i < zones.size(); i++) {
            if (zones.get(i) == ControlBarRows.Zone.PLACE && !rows.home) {
                // The Workspaces capsule: as long as it needs, short of the tools' wanted room.
                float room = limit - cursor - (fill < zones.size() ? fillWantPx(rows, zones.get(fill), tool) + gap : 0f);
                float length = placeCapsule(rows, vertical, centre, tool, cursor, room);
                cells[i] = cell(vertical, centre, ControlBarRows.Zone.TOOLS, tool, cursor, cursor + length);
                cursor += length + gap;
                continue;
            }
            float length = zoneLength(rows, zones.get(i), vertical, tool);
            cells[i] = cell(vertical, centre, zones.get(i), tool, cursor, cursor + length);
            cursor += length + gap;
        }
        for (int i = 0; i < zones.size(); i++) {
            ControlBarRows.Zone zone = zones.get(i);
            switch (zone) {
                case PLACE:
                    mBadge.set(cells[i]);
                    if (!vertical && rows.home) mPlace.fitBadge(rows);
                    else mPlace.unfitBadge();
                    break;
                case NAVIGATION:
                    mToolCells.add(cells[i]);
                    mToolOrder.add(ControlBarTool.NAVIGATION);
                    break;
                case SEARCH:
                    mToolCells.add(cells[i]);
                    mToolOrder.add(ControlBarTool.SEARCH);
                    break;
                case MARKS:
                    // A Workspace's pips already stand in its capsule; the room this
                    // zone would fill is still the marks' row, where a sideways swipe steps.
                    if (mCapsule.shown()) {
                        if (i >= fill) mStripRoom = Math.max(mStripRoom, limit - mStripStart);
                        break;
                    }
                    // Marks run along a row (the two rows' top, a Workspace's one row) or down a
                    // Workspace's rail. Placed before the line's filling zone (a Workspace's tools), its own cell; else
                    // the room left between the zones packed from each end.
                    boolean own = i < fill && cells[i] != null;
                    float stripFrom = own ? (vertical ? cells[i].top : cells[i].left) : cursor;
                    float stripTo = own ? (vertical ? cells[i].bottom : cells[i].right) : limit;
                    mStripStart = stripFrom;
                    mStripRoom = Math.max(0f, stripTo - stripFrom);
                    mStripRail = vertical;
                    float first = rows.assistantFirst
                        ? WindowPips.leadPx(mStripRoom, pipCell(), pipCell(), dp(MARK_GAP_DP)) : 0f;
                    if (first > 0f) {
                        // Down the rail the Assistant's icon stands over the windows'.
                        float until = stripFrom + pipCell();
                        if (vertical) mAssistantMark.set(mStripBandFrom, stripFrom, mStripBandTo, until);
                        else mAssistantMark.set(stripFrom, mStripBandFrom, until, mStripBandTo);
                        mStripStart += first;
                        mStripRoom -= first;
                    }
                    // Home's numbered segments show only with more than one Home page.
                    int shown = rows.home && !PageSegments.shown(rows.marks.size()) ? 0 : rows.marks.size();
                    // A Workspace's window pips are round, as tall as the Home pages' track (#486).
                    // Down the rail a Home page's cell is as long as a pip's: its number's width runs across.
                    float cell = rows.home && !vertical ? mMarks.segmentCellPx(rows.homePageMarks()) : pipCell();
                    mStrip = rows.home ? pagesStrip(shown, cell, Math.min(cell, dp(PageSegments.MIN_WIDTH_DP)), dp(MARK_GAP_DP))
                        : new MarkStrip(shown, cell, dp(MARK_GAP_DP), mStripRoom);
                    break;
                case TOOLS:
                    placeTools(rows, vertical, centre, tool, gap, cursor, limit);
                    break;
                default:
                    break;
            }
        }
    }

    /** The room between the card's outline and a part from {@code from} to {@code to} across its line. */
    private float acrossInset(boolean vertical, float from, float to) {
        float breadth = vertical ? getWidth() : contentHeightPx();
        return Math.max(0f, Math.min(from, breadth - to));
    }

    /**
     * Places the Workspaces capsule ({@link WorkspaceCapsule}) from {@code start} along its line,
     * at most {@code maxPx} long, the tools' breadth across it: the capsule, the front's plate and
     * its window pips' strip, and every other Workspace's number. Answers its length.
     */
    private float placeCapsule(@NonNull ControlBarRows rows, boolean vertical, float centre, float tool,
                               float start, float maxPx) {
        RectF across = cell(vertical, centre, ControlBarRows.Zone.TOOLS, tool, start, start);
        float from = vertical ? across.left : across.top;
        float to = vertical ? across.right : across.bottom;
        float inset = dp(PageSegments.TRACK_PAD_DP);
        mStripBandFrom = from + inset;
        mStripBandTo = to - inset;
        float plate = Math.max(0f, mStripBandTo - mStripBandFrom);
        float pipCell = pipCell();
        int count = rows.workspaces.size();
        int front = rows.frontWorkspaceIndex();
        float[] numbers;
        if (front < 0) {
            // Not listed (a front the desktop has not told of): the front's number alone.
            numbers = new float[] {numberLength(rows.shownNumber(), vertical)};
            front = 0;
        } else {
            numbers = new float[count];
            for (int i = 0; i < count; i++) numbers[i] = numberLength(rows.workspaces.get(i).shown, vertical);
        }
        float more = rows.hiddenPips > 0 ? (vertical ? textHeight()
            : mKit.text.measureText(WorkspaceCapsuleDrawer.moreLabel(rows.hiddenPips))) : 0f;
        float ellipsis = vertical ? textHeight() : mKit.text.measureText(WorkspaceCapsuleDrawer.ELLIPSIS);
        WorkspaceCapsule.Plan plan = WorkspaceCapsule.plan(numbers, front, rows.pipCount, pipCell,
            dp(MARK_GAP_DP), more, ellipsis, dp(PageSegments.PAD_DP), plate, inset, maxPx);
        mCapsule.place(rows, plan, vertical, start, from, to, inset, start, acrossInset(vertical, from, to));
        // The corner needs the capsule's breadth, known only now: the radii pass ran before it.
        mCapsule.followCorner(topCornerPx(), dp(1f));
        mStripStart = start + plan.pipsStart;
        mStripRoom = plan.pipsRoom;
        mStripRail = vertical;
        mPipFirst = rows.pipFirst;
        mStrip = new MarkStrip(rows.pipCount, pipCell, dp(MARK_GAP_DP), mStripRoom);
        return plan.lengthPx;
    }

    /** A Workspace's number's length along the capsule's line. */
    private float numberLength(int number, boolean vertical) {
        return vertical ? textHeight() : mKit.text.measureText(String.valueOf(number));
    }

    /** The front's tools, or the pinned apps, as many as fit from {@code from} to {@code to}. */
    private void placeTools(@NonNull ControlBarRows rows, boolean vertical, float centre, float tool,
                            float gap, float from, float to) {
        float at = from;
        int count = rows.tools.size();
        for (int index = 0; index < count; index++) {
            ControlBarTool each = rows.tools.get(index);
            if (each == ControlBarTool.PINNED_APPS) {
                // The tools after the pinned apps keep their room: apps never push one out.
                int later = 0;
                for (int j = index + 1; j < count; j++) {
                    if (rows.tools.get(j) != ControlBarTool.PINNED_APPS) later++;
                }
                float limit = to - later * (tool + gap);
                int fit = 0;
                // The frequent apps' page fills the run, however few the pins.
                boolean frequent = vertical && showsFrequentPage();
                int most = frequent ? Integer.MAX_VALUE : mPinned.size();
                for (float probe = at; fit < most && probe + tool <= limit + gap / 2f; probe += tool + gap) {
                    fit++;
                }
                if (vertical && mFrequentPageAsked) mFrequent.await();
                // More pins than fit: the last cell turns to the next apps, so none is out of reach.
                mPinFit = fit;
                int perRun = frequent ? RunPages.perPageBeforeFrequent(fit, mPinned.size())
                    : RunPages.perPage(fit, mPinned.size());
                mRunPages = frequent ? RunPages.pageCountWithFrequent(fit, mPinned.size())
                    : RunPages.pageCount(fit, mPinned.size());
                if (mRunPage >= mRunPages) mRunPage = 0;
                mPinnedFirst = mRunPage * perRun;
                int shown = Math.max(0, Math.min(perRun, mPinned.size() - mPinnedFirst));
                if (frequent && mRunPage == mRunPages - 1 && (mRunPages > 1 || mPinned.isEmpty())) {
                    mFrequent.placeDown(centre, tool, gap, at, at + perRun * (tool + gap) - gap);
                }
                float first = at;
                for (int i = 0; i < shown; i++) {
                    mPinnedCells.add(cell(vertical, centre, ControlBarRows.Zone.TOOLS, tool, at, at + tool));
                    at += tool + gap;
                }
                if (mRunPages > 1) {
                    float moreAt = first + perRun * (tool + gap);
                    mRunMore.set(cell(vertical, centre, ControlBarRows.Zone.TOOLS, tool, moreAt, moreAt + tool));
                    at = moreAt + tool + gap;
                }
                continue;
            }
            // The pane's menu keeps its room (pong round 4: the one row on the keyboard had none):
            // a tool before it that would take its place gives way, as full screen keeps it first.
            boolean menuLater = each != ControlBarTool.WINDOW_MENU
                && rows.tools.indexOf(ControlBarTool.WINDOW_MENU) > index;
            float reserve = menuLater ? tool + gap : 0f;
            if (at + tool + reserve > to + gap / 2f) {
                if (menuLater) continue;
                break;
            }
            mToolCells.add(cell(vertical, centre, ControlBarRows.Zone.TOOLS, tool, at, at + tool));
            mToolOrder.add(each);
            at += tool + gap;
        }
    }

    /** A zone's size across a row: the badge is a pill, a tool a square cell. */
    private float zoneAcrossPx(@NonNull ControlBarRows.Zone zone, float tool) {
        return zone == ControlBarRows.Zone.PLACE ? dp(BADGE_HEIGHT_DP) : tool;
    }

    /** A zone's cell from {@code a} to {@code b} along its line, centred across it. */
    @NonNull
    private RectF cell(boolean vertical, float centre, @NonNull ControlBarRows.Zone zone, float tool,
                       float a, float b) {
        float across = vertical ? tool : zoneAcrossPx(zone, tool);
        return vertical ? new RectF(centre - across / 2f, a, centre + across / 2f, b)
            : new RectF(a, centre - across / 2f, b, centre + across / 2f);
    }

    /**
     * Docked's one sheet: a 1 px hairline where the palette in the glass meets the bar's row, and
     * one along the bottom while the launcher's keyboard stands under the bar. Over the glass and
     * the tint, under the parts, inside the outline the view clips to. Allocates nothing.
     */
    private void drawSheetSeams(@NonNull Canvas canvas) {
        boolean palette = DockedSheet.paletteSeam(mSheet, mForm.isRail(), paletteInGlass());
        if (!palette && !mKeyboardSeam) return;
        mSeamPaint.setColor(androidx.core.graphics.ColorUtils.setAlphaComponent(mKit.ink, CapsuleLook.borderAlpha()));
        if (palette) {
            float y = paletteRowTopPx();
            canvas.drawRect(0f, y, getWidth(), y + 1f, mSeamPaint);
        }
        if (mKeyboardSeam) canvas.drawRect(0f, getHeight() - 1f, getWidth(), getHeight(), mSeamPaint);
    }

    private float textHeight() {
        return mKit.textHeight();
    }

    // ---- drawing ---------------------------------------------------------------------------------

    @Override
    protected void onDraw(@NonNull Canvas canvas) {
        super.onDraw(canvas);
        followCase();
        // The tint correction layer: one fill over the glass, under the parts, inside the outline
        // the view clips to (the morph's, flush or floating). It corrects the glass: over plastic there is none.
        com.termux.app.chrome.RetroCaseSkin plastic = mKit.plastic();
        int tintAlpha = Math.round((mTint >>> 24) * (plastic == null ? 1f : 1f - plastic.share()));
        if (tintAlpha != 0) {
            mTintPaint.setColor(mTint);
            mTintPaint.setAlpha(tintAlpha);
            if (mTopSpot != null && mTopSpot.standsAsCards()) {
                // Split round the camera: the tint lies on the cards only, as their glass does.
                float corner = topCornerPx();
                if (mCardBefore) canvas.drawRoundRect(0f, 0f, mGapFromPx, getHeight(), corner, corner, mTintPaint);
                if (mCardAfter) canvas.drawRoundRect(mGapToPx, 0f, getWidth(), getHeight(), corner, corner, mTintPaint);
            } else {
                canvas.drawRect(0f, 0f, getWidth(), getHeight(), mTintPaint);
            }
        }
        drawSheetSeams(canvas);
        if (mRows == null) return;
        drawFieldPlate(canvas);
        if (mPlaceStartMs >= 0L) {
            long now = android.view.animation.AnimationUtils.currentAnimationTimeMillis();
            if (mSnapShown && placeMoving(now) && android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.Q
                    && canvas instanceof android.graphics.RecordingCanvas) {
                drawPlaceMove((android.graphics.RecordingCanvas) canvas, now);
                // The move runs on its own clock (a jumped height has no animator): the next frame.
                postInvalidateOnAnimation();
                return;
            }
            // The move is over: its record goes, and the bar draws as at rest from here.
            mPlaceStartMs = -1L;
            mSnapShown = false;
        }
        float top = roomTopPx();
        if (mSnapShown && morphing() && android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.Q
                && canvas instanceof android.graphics.RecordingCanvas) {
            drawCrossfade((android.graphics.RecordingCanvas) canvas, top);
            return;
        }
        int save = canvas.save();
        canvas.translate(0f, top);
        if (mFieldRides) cutUnderField(canvas, top);
        if (mRowMove.on() && morphing() && android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.Q
                && canvas instanceof android.graphics.RecordingCanvas) {
            mRowMove.draw((android.graphics.RecordingCanvas) canvas, getWidth(), contentHeightPx(), rowMoveShown(),
                this::drawContent);
            canvas.restoreToCount(save);
            return;
        }
        cutUnderField(canvas, top);
        drawContent(canvas);
        canvas.restoreToCount(save);
    }

    /**
     * A morph between two states' parts: the leaving ones (recorded once as it began) fade out and
     * the arriving ones fade in, each on the bottom edge; their nodes' alphas are what changes.
     * Every part, the reading pill among them, stands at its own state's rest place inside its
     * node ({@link ControlBarCrossfade}): nothing travels between the two, so nothing crosses.
     */
    @androidx.annotation.RequiresApi(api = android.os.Build.VERSION_CODES.Q)
    private void drawCrossfade(@NonNull android.graphics.RecordingCanvas canvas, float top) {
        float shown = ControlBarMorph.ease(mMorph.fractionAt(
            android.view.animation.AnimationUtils.currentAnimationTimeMillis()));
        android.graphics.RenderNode leaving = (android.graphics.RenderNode) mSnapNode;
        leaving.setAlpha(ControlBarCrossfade.leavingAlpha(shown));
        int save = canvas.save();
        canvas.translate(0f, ControlBarCrossfade.nodeTopPx(getHeight(), mSnapRoomPx));
        canvas.drawRenderNode(leaving);
        canvas.restoreToCount(save);
        if (mFreshNode == null) mFreshNode = new android.graphics.RenderNode("control-bar-arriving");
        android.graphics.RenderNode arriving = (android.graphics.RenderNode) mFreshNode;
        int room = Math.max(1, contentHeightPx());
        arriving.setPosition(0, 0, getWidth(), room);
        android.graphics.RecordingCanvas fresh = arriving.beginRecording(getWidth(), room);
        try {
            drawContent(fresh);
        } finally {
            arriving.endRecording();
        }
        arriving.setAlpha(ControlBarCrossfade.arrivingAlpha(shown));
        save = canvas.save();
        canvas.translate(0f, top);
        canvas.drawRenderNode(arriving);
        canvas.restoreToCount(save);
    }

    @Nullable private android.graphics.drawable.Drawable mEmptyDeckGlyph;
    @Nullable private android.graphics.drawable.Drawable mEmptyFrequentGlyph;
    @NonNull private final RectF mEmptyDeckCell = new RectF();

    /** The Pinned apps' glyph, dim, in the middle of the item: what the Dock editor shows while nothing is pinned. */
    private void drawEmptyDeckNote(@NonNull Canvas canvas) {
        if (mEmptyDeckGlyph == null) {
            mEmptyDeckGlyph = androidx.appcompat.content.res.AppCompatResources.getDrawable(getContext(),
                com.termux.R.drawable.ic_rl_apps);
        }
        drawEmptyNote(canvas, mEmptyDeckGlyph, mDeck);
    }

    @Nullable private Drawable mEmptyMarksGlyph;

    /** The Frequent apps' glyph in its place, as {@link #drawEmptyDeckNote}: no app was opened yet. */
    private void drawEmptyFrequentNote(@NonNull Canvas canvas) {
        if (mEmptyFrequentGlyph == null) {
            mEmptyFrequentGlyph = androidx.appcompat.content.res.AppCompatResources.getDrawable(getContext(),
                com.termux.app.controlbar.dock.DockBlock.FREQUENT_APPS.glyphRes());
        }
        drawEmptyNote(canvas, mEmptyFrequentGlyph, mFrequent.geometry);
    }

    /** The open windows' glyph in its place on Edit Dock, while no window or page has a mark to show. */
    private void drawEmptyMarksNote(@NonNull Canvas canvas) {
        if (mEmptyMarksGlyph == null) {
            mEmptyMarksGlyph = androidx.appcompat.content.res.AppCompatResources.getDrawable(getContext(),
                com.termux.app.controlbar.dock.DockBlock.MARKS.glyphRes());
        }
        mEmptyDeckCell.set(mStripStart, mStripBandFrom, mStripStart + mStripRoom, mStripBandTo);
        drawEmptyNote(canvas, mEmptyMarksGlyph);
    }

    private void drawEmptyNote(@NonNull Canvas canvas, @Nullable Drawable glyph, @NonNull AppDeckLayout.Geometry deck) {
        mEmptyDeckCell.set(deck.plateLeft, deck.deckTop, deck.deckRight, deck.deckBottom);
        drawEmptyNote(canvas, glyph);
    }

    private void drawEmptyNote(@NonNull Canvas canvas, @Nullable Drawable glyph) {
        mTools.drawIcon(canvas, glyph, mEmptyDeckCell, dp(ToolDrawer.TOOL_ICON_DP),
            androidx.core.graphics.ColorUtils.setAlphaComponent(mKit.ink, ReadingDrawer.READING_TRACK_ALPHA));
    }

    /** The parts of the state the bar shows, in its room's coordinates (bottom-anchored by the caller). */
    private void drawContent(@NonNull Canvas canvas) {
        ControlBarRows rows = placedRows();
        if (rows == null) return;
        if (!mRail.scrolls()) {
            drawParts(canvas, rows);
            return;
        }
        int layer = mRail.begin(canvas);
        drawParts(canvas, rows);
        mRail.end(canvas, layer);
    }

    /** The placed parts, where they were placed. */
    private void drawParts(@NonNull Canvas canvas, @NonNull ControlBarRows rows) {
        if (!mLeaves) syncPlayerPlate();
        if (mLeavesBare) {
            drawItems(canvas, rows);
            return;
        }
        if (mRoomMove.running() && android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.Q
                && canvas instanceof android.graphics.RecordingCanvas) {
            mRoomMove.draw((android.graphics.RecordingCanvas) canvas, mRoomBar);
            drawCarried(canvas);
            return;
        }
        // The rows' pills stand behind everything they group: buttons, tools and blocks alike.
        if (!mGlide.running()) {
            mButtonDrawer.drawPills(canvas, mButtonPills, mReadingsOnly, mFullLine);
            mButtonDrawer.drawDividers(canvas, mButtonDividers);
            int whole = canvas.save();
            if (!mItemHole.isEmpty()) canvas.clipOutRect(mItemHole);
            drawItems(canvas, rows);
            canvas.restoreToCount(whole);
            drawCarried(canvas);
            return;
        }
        mGlide.drawOnWay(mButtonPills, true,
            () -> mButtonDrawer.drawPills(canvas, mButtonPills, mReadingsOnly, mFullLine));
        mGlide.drawOnWay(mButtonDividers, false, () -> mButtonDrawer.drawDividers(canvas, mButtonDividers));
        // Each item is the Dock's drawing cut to that item, where it is on its way.
        for (DockGlide.Piece piece : mGlide.pieces()) {
            int saved = canvas.save();
            canvas.clipRect(piece.box);
            canvas.translate(piece.dx(), piece.dy());
            drawItems(canvas, rows);
            canvas.restoreToCount(saved);
        }
        drawCarried(canvas);
    }

    /** The button under the finger, over everything it passes. */
    private void drawCarried(@NonNull Canvas canvas) {
        if (!mItemCarried || mItemPicture == null) return;
        int saved = canvas.save();
        canvas.translate(mItemBox.left, mItemBox.top);
        canvas.drawPicture(mItemPicture);
        canvas.restoreToCount(saved);
    }

    /** What stands on the plates: every item of the rows as placed. */
    private void drawItems(@NonNull Canvas canvas, @NonNull ControlBarRows rows) {
        drawTopRow(canvas, rows);
        // With nothing pinned the apps draw nothing; a carried app brings the plate back as its target,
        // and the Dock editor marks the item's place with its glyph.
        boolean deckEmpty = mDeckShown && mDeck.isEmpty() && !mDrop.active();
        if (deckEmpty && mStaged) drawEmptyDeckNote(canvas);
        boolean pins = mDeckShown && !deckEmpty
            && !(mAppsApart && mRoomMove.movesApps(com.termux.app.controlbar.dock.DockBlock.PINNED_APPS));
        if (pins) {
            if (!mLeavesBare) mDeckDrawer.drawPlanes(canvas, mDeck, mPinnedLook.outline() && !mPicturing);
            int armed = mDrop.armed();
            if (armed >= 0) {
                // A pin armed to take the carried app as a folder grows, as Home's icon does.
                mDeckDrawer.drawContent(canvas, mDeck, mDeckSource, mPagePos, armed, ARMED_SCALE);
            } else {
                mDeckDrawer.drawContent(canvas, mDeck, mDeckSource, mPagePos, mPressFrequent ? -1 : mPressIndex,
                    mPressScale);
            }
        }
        if (mFrequent.onDeck() && !(mAppsApart && mRoomMove.movesApps(mFrequent.asPage()
                ? com.termux.app.controlbar.dock.DockBlock.PINNED_APPS
                : com.termux.app.controlbar.dock.DockBlock.FREQUENT_APPS))) {
            // With nothing opened yet the item draws nothing, as the apps do with nothing pinned.
            if (mFrequent.empty() && mStaged && (!mFrequent.asPage() || onFrequentPage())) drawEmptyFrequentNote(canvas);
            mFrequent.draw(canvas, !mLeavesBare, mPinnedLook.outline() && !mPicturing, mPagePos,
                mPressFrequent ? mPressIndex : -1, mPressScale);
        }
        drawWorkspaceCapsule(canvas, mWorkspaceLeft);
        drawWorkspaceCapsule(canvas, mWorkspaceRight);
        prepareNav();
        mCues.beforeDraw();
        mTools.setMostNames(mButtonDrawer.namesScale(mButtonItems, mButtonCells, mButtonPills));
        mButtonDrawer.setMostNames(mTools.namesScale());
        mTools.draw(canvas, mLitTools, mToolPressed, mPinned, mPinnedFirst, mDotPackages, !mDeckShown);
        if (mFrequent.onRail()) mTools.drawApps(canvas, mFrequent.cells, mFrequent.shown(), 0, mDotPackages);
        if (!mRunMore.isEmpty()) {
            mTools.drawIcon(canvas, mRunMoreIcon, mRunMore, dp(ToolDrawer.TOOL_ICON_DP),
                androidx.core.graphics.ColorUtils.setAlphaComponent(mKit.ink, 220));
        }
        if (pins && !mLeavesBare) mDeckDrawer.drawPageLine(canvas, mDeck, mPagePos, mPageLineLight.level());
        drawSearchFocus(canvas);
        mButtonDrawer.draw(canvas, mButtonItems, mButtonCells, mButtonPills, mModifierLooks,
            mKeyTarget, mDisplayOpen, mButtonArt, mButtonPressed);
        drawTurning(canvas);
        drawAzStage(canvas);
    }

    /** The A–Z strip's band on the editor's board, view px; empty when the layout is not staged or holds none. */
    private final RectF mAzStage = new RectF();
    /** The A-Z item's cells where the grid placed them, view px; empty when none is placed (or the board is staged). */
    private final RectF mAzItem = new RectF();
    @Nullable private Paint mAzStagePaint;

    /** Who is told the item was placed (the letters' view follows it). */
    @Nullable private Runnable mAzPlaced;

    void setAzPlacedListener(@Nullable Runnable listener) {
        mAzPlaced = listener;
    }

    /**
     * Where the A-Z item stands in the card, view px (empty when there is none): the cells the
     * letters' view covers, past the card's ends on a side Dock scrolled that far.
     */
    @NonNull
    RectF azItem() {
        if (mRail.at() == 0) return mAzItem;
        mAzShown.set(mAzItem);
        if (!mAzItem.isEmpty()) mAzShown.offset(0f, -mRail.at());
        return mAzShown;
    }

    /**
     * The item's top as the bar draws it, view px: its room stands on the bar's foot while the bar is still
     * as tall as before, and a row above one that comes or goes rides with the Dock's top edge.
     */
    float azTopPx() {
        int room = contentHeightPx();
        return ControlBarCrossfade.nodeTopPx(getHeight(), mRoomPx > 0 ? room : 0) + azItem().top
            + (mRowMove.on() ? mRowMove.ride(mAzItem.centerY(), room, rowMoveShown()) : 0f);
    }

    /** {@link #azItem} on a side Dock that is scrolled; reused. */
    @NonNull private final RectF mAzShown = new RectF();

    /** The letters the A-Z item's view stands (the pinned-apps mark first), or null for the whole set. */
    @Nullable private java.util.function.Supplier<char[]> mAzLetters;

    void setAzLetters(@Nullable java.util.function.Supplier<char[]> letters) {
        mAzLetters = letters;
    }

    /** Every glyph an A-Z item can stand, the pinned-apps mark first: the board's letters with no view to ask. */
    private static final char[] AZ_ALL = "\u2606ABCDEFGHIJKLMNOPQRSTUVWXYZ#".toCharArray();

    /**
     * The strip as the editor's board draws it: the item's own glyphs in the band, the pinned-apps
     * mark first, folded as the item folds them (pong 2026-12-11: the board read A·G·M·S·Z beside a
     * Dock reading ☆A·F·L·R·#).
     */
    private void drawAzStage(@NonNull Canvas canvas) {
        if (mAzStage.isEmpty()) return;
        if (mAzStagePaint == null) {
            mAzStagePaint = new Paint(Paint.ANTI_ALIAS_FLAG);
            mAzStagePaint.setTextAlign(Paint.Align.CENTER);
        }
        Paint paint = mAzStagePaint;
        paint.setColor(androidx.core.graphics.ColorUtils.setAlphaComponent(mKit.ink, 200));
        paint.setTextSize(Math.min(mAzStage.height() * 0.62f, dp(12f)));
        char[] letters = mAzLetters == null ? null : mAzLetters.get();
        if (letters == null || letters.length == 0) letters = AZ_ALL;
        int count = letters.length;
        float slot = mAzStage.width() / count;
        float base = mAzStage.centerY() - (paint.ascent() + paint.descent()) / 2f;
        // The board folds the letters as the item does: the standing ones, a dot for the rest.
        com.termux.app.launcher.az.AzFold.Plan fold = azStageFold(mAzStage.width(), count,
            paint.getTextSize() * com.termux.app.launcher.az.AzFold.PITCH_EM);
        for (int i = 0; i < count; i++) {
            if (fold.stands(i)) {
                float centre = mAzStage.left + (fold.folded() ? fold.along(i) : slot * (i + 0.5f));
                canvas.drawText(letters, i, 1, centre, base, paint);
            }
            float dot = fold.dotAlong(i);
            if (!Float.isNaN(dot)) canvas.drawText("\u00B7", mAzStage.left + dot, base, paint);
        }
    }

    @Nullable private com.termux.app.launcher.az.AzFold.Plan mAzStageFold;
    private float mAzStageFoldWidth = -1f;
    private float mAzStageFoldPitch = -1f;
    private int mAzStageFoldCount = -1;

    /**
     * The board's A-Z fold, kept while its width, glyph count and pitch stay the same: the board
     * redraws through the miniature's glide and every drag, and the fold allocates.
     */
    @NonNull
    private com.termux.app.launcher.az.AzFold.Plan azStageFold(float width, int count, float pitch) {
        if (mAzStageFold == null || mAzStageFoldWidth != width || mAzStageFoldCount != count
            || mAzStageFoldPitch != pitch) {
            mAzStageFold = com.termux.app.launcher.az.AzFold.plan(width, count, 1, pitch);
            mAzStageFoldWidth = width;
            mAzStageFoldCount = count;
            mAzStageFoldPitch = pitch;
        }
        return mAzStageFold;
    }

    private final Paint mSearchFocusPaint = new Paint(Paint.ANTI_ALIAS_FLAG);

    @NonNull private final RectF mRingIcon = new RectF();
    @NonNull private final RectF mRingBand = new RectF();
    @NonNull private final SearchMatchRing.Result mRing = new SearchMatchRing.Result();

    /**
     * The match Enter opens is ringed in the accent, round its icon as drawn and inside the row's
     * band ({@link SearchMatchRing}). The ring follows the circle the deck draws; an icon that comes in
     * its own shape there, and a flat row's icons, have a rounded square round their box.
     */
    private void drawSearchFocus(@NonNull Canvas canvas) {
        int local = mSearchFocus - mPinnedFirst;
        if (!mSearchShown || local < 0 || local >= mPinnedCells.size()) return;
        RectF cell = mPinnedCells.get(local);
        float corner;
        if (mDeckShown) {
            float size = com.termux.app.launcher.icon.AppDeckGeometry.diameterPx(mDeck.iconDensity(mKit.density));
            mRingIcon.set(cell.centerX() - size / 2f, cell.centerY() - size / 2f,
                cell.centerX() + size / 2f, cell.centerY() + size / 2f);
            corner = com.termux.app.launcher.icon.AppDeckArtRenderer.isCircle(mPinned.get(mSearchFocus).icon)
                ? size / 2f : size * SearchMatchRing.BOX_CORNER_SHARE;
            mDeck.rowBand(local, dp(AppDeckLayout.BORDER_DP), mRingBand);
        } else {
            float size = Math.round(dp(ToolDrawer.PINNED_ICON_DP));
            mRingIcon.set(cell.centerX() - size / 2f, cell.centerY() - size / 2f,
                cell.centerX() + size / 2f, cell.centerY() + size / 2f);
            corner = size * SearchMatchRing.BOX_CORNER_SHARE;
            mRingBand.set(cell);
        }
        SearchMatchRing.place(mRingIcon, corner, mRingBand, mKit.density, mRing);
        // A band with no room leaves no ring; a zero-width stroke would still draw a hairline.
        if (mRing.stroke <= 0f) return;
        mSearchFocusPaint.setStyle(Paint.Style.STROKE);
        mSearchFocusPaint.setStrokeWidth(mRing.stroke);
        mSearchFocusPaint.setColor(mKit.accent);
        canvas.drawRoundRect(mRing.strokeRect, mRing.strokeCorner, mRing.strokeCorner, mSearchFocusPaint);
    }

    /** The top row's parts: the place chip, the marks (Home's page dots), the reading slot. */
    private void drawTopRow(@NonNull Canvas canvas, @NonNull ControlBarRows rows) {
        if (mReelOn) drawReel(canvas);
        else if (rows.home) mPlace.drawBadge(canvas, rows, mPlaceBacking);
        else mCapsule.draw(canvas, mPlaceBacking);
        long now = android.view.animation.AnimationUtils.currentAnimationTimeMillis();
        boolean live = !mPicturing && !mLeaves;
        // In the editor the board is the Dock as it is with nothing going on.
        mAssistantSign.beginDraw(live, movesApart(), mPicturing || mStaged);
        if (mStaged && !mStripRail && mStrip.count() == 0 && mStripRoom > 0f && mStripBandTo > mStripBandFrom) {
            drawEmptyMarksNote(canvas);
        }
        if (rows.home) {
            float scroll = stripScrollPx(now);
            mMarks.drawMarks(canvas, rows, mStrip, mStripStart, mStripRoom, scroll, mStripBandFrom,
                mStripBandTo, mStripRail, now, mPillChrome, mPillLitInk);
            // Home's thumb or its row is travelling: the next frame draws it further; at rest nothing is asked.
            if (mPillThumb.movingAt(now) || mPageScroll.movingAt(now)) postInvalidateOnAnimation();
            else if (!mPagesDragged && !mPillThumb.leaning()) tellPagesMoved(scroll);
        } else {
            mPips.draw(canvas, rows, mStrip, mPipFirst, mStripStart, mStripBandFrom, mStripBandTo, mStripRail,
                mCarried, mPillChrome, mPillLitInk, mWindowThumb.slotAt(now));
            if (mWindowThumb.movingAt(now)) invalidateMarks(true);
            if (!mMarksMore.isEmpty()) drawMarksMore(canvas);
            if (!mAssistantMark.isEmpty()) mMarks.drawAssistant(canvas, mAssistantMark, mStripBandTo - mStripBandFrom, now);
        }
        mAssistantSign.endDraw(live, now);
        if (live) {
            mPlayer.beginDraw();
            mAssistantDrawer.beginDraw(movesApart());
        }
        int items = mStatusItems.count();
        // A picture for the editor's list is drawn with another item's cells: the bar's own stay as drawn.
        if (live) mDrawnMoves = readingMoves();
        if (items > 0) {
            boolean clock = mStatusItems.has(com.termux.app.controlbar.dock.DockBlock.CLOCK);
            String time = clock ? mClock.text() : "";
            mReadingDrawer.beginItems();
            mReadingDrawer.setLineEndPx(getWidth() - dp(SIDE_PAD_DP));
            mReadingDrawer.fitLines(mStatusItems, mGlyphs, mDotPackages.size());
            for (int i = 0; i < items; i++) {
                StatusItemCells.Cell cell = mStatusItems.get(i);
                com.termux.app.chrome.RetroCaseSkin plastic = mKit.plastic();
                boolean glows = plastic != null && (cell.window.isEmpty() ? onDisplay(cell.drawn)
                    : mReadingDrawer.shows(cell.block, cell.widthDp, cell.lines, mGlyphs));
                if (glows) {
                    plastic.drawDisplay(canvas, cell.window, cell.windowCorner);
                    mKit.beginDisplay(plastic);
                }
                if (scrollsTitle(cell)) {
                    drawPlayer(canvas, cell);
                } else if (cell.block == com.termux.app.controlbar.dock.DockBlock.ASSISTANT) {
                    // In the editor the board is the Dock as it is with nothing going on.
                    mAssistantDrawer.draw(canvas, cell.drawn, DockItemForm.of(cell.block, cell.widthDp, cell.lines), cell.onPlate || glows,
                        mPicturing || mStaged, android.view.animation.AnimationUtils.currentAnimationTimeMillis());
                } else {
                    mReadingDrawer.drawItem(canvas, cell.block, cell.drawn, cell.widthDp, cell.lines, mGlyphs, time,
                        mDotPackages.size(), cell.paired ? cell.line : null);
                }
                if (glows) mKit.endDisplay();
                if (cell.block == com.termux.app.controlbar.dock.DockBlock.MEDIA) tickMedia(cell);
                if (live && !mStaged && cell.block == com.termux.app.controlbar.dock.DockBlock.ASSISTANT) tickAssistant();
            }
            mReadingDrawer.endItems();
        } else {
            mReadingDrawer.releaseCover();
        }
        if (live) {
            mPlayer.endDraw();
            mAssistantDrawer.endDraw(android.view.animation.AnimationUtils.currentAnimationTimeMillis());
        }
        mClock.setRunning(items > 0 && isAttachedToWindow() && getVisibility() == VISIBLE
            && mStatusItems.has(com.termux.app.controlbar.dock.DockBlock.CLOCK));
    }

    /** Now playing with its scrolling title, which moves on its own ({@link MediaTitleItem}). */
    @NonNull private final MediaTitleItem mPlayer;
    @NonNull private final RectF mPlayerPill = new RectF();

    /** Whether {@code cell} is Now playing with its scrolling title: a tap opens its card and a hold plays or pauses. */
    private static boolean scrollsTitle(@NonNull StatusItemCells.Cell cell) {
        return DockItemForm.of(cell.block, cell.widthDp, cell.lines, cell.media) == DockItemForm.Form.MEDIA_TITLE;
    }

    /** Now playing with its scrolling title in its pill: its own, its part of a group's, or its display. */
    private void drawPlayer(@NonNull Canvas canvas, @NonNull StatusItemCells.Cell cell) {
        if (mLeaves) {
            // What played may be gone from the feed by now.
            mPlayer.drawAgain(canvas);
            return;
        }
        com.termux.app.statusbar.TopPaneMediaState state = mReadingDrawer.mediaShown(mGlyphs);
        if (state == null) {
            mReadingDrawer.drawNoMedia(canvas, cell.drawn);
            return;
        }
        if (!cell.window.isEmpty()) {
            mPlayerPill.set(cell.window);
        } else {
            float corner = DockButtonDrawer.pillPart(cell.rect, mButtonPills, dp(DockButtonLook.PLATE_DP), mPlayerPill);
            if (corner < 0f || mKit.form.isRail()) {
                // On a side Dock, in a group or not: the cover alone, as large as a button there.
                float most = corner < 0f ? Math.min(cell.drawn.width(), cell.drawn.height())
                    : Math.min(mPlayerPill.width(), mPlayerPill.height());
                float half = Math.min(dp(DockButtonLook.PLATE_DP), most) / 2f;
                mPlayerPill.set(cell.drawn.centerX() - half, cell.drawn.centerY() - half,
                    cell.drawn.centerX() + half, cell.drawn.centerY() + half);
            }
        }
        if (mPicturing) {
            MediaTitleItem.drawStill(canvas, mPlayerPill, state, mKit, this, mReadingDrawer::drawRoundCover);
        } else {
            mPlayer.draw(canvas, mPlayerPill, state, cell.media.bars(), movesApart());
        }
    }

    /** The card with the cover, the title and the bars opened or closed: the item leaves them to it. */
    void setMediaCardOpen(boolean open) {
        mPlayer.setCardOpen(open);
    }

    /** The plate Now playing stands on by itself is drawn only while something plays; the Layout board always shows it. */
    private void syncPlayerPlate() {
        boolean away = !mReadingDrawer.shows(com.termux.app.controlbar.dock.DockBlock.MEDIA, 0f, 1, mGlyphs);
        for (int i = 0; i < mButtonPills.size(); i++) {
            RectF pill = mButtonPills.get(i);
            if (pill instanceof DockPlate && ((DockPlate) pill).player) ((DockPlate) pill).away = away;
        }
    }

    /** What a tall reading keeps from the edge of its own display, dp. */
    private static final float DISPLAY_EDGE_DP = 6f;

    /** Whether a group's plate holds readings and nothing to press: the equipment's small display. */
    @NonNull private final java.util.function.Predicate<RectF> mReadingsOnly = this::holdsReadingsOnly;

    private boolean holdsReadingsOnly(@NonNull RectF plate) {
        boolean reads = false;
        for (int i = 0; i < mStatusItems.count() && !reads; i++) reads = inside(plate, mStatusItems.get(i).drawn);
        return reads && holdsNone(plate, mToolCells) && holdsNone(plate, mButtonCells) && !inside(plate, mBadge);
    }

    /** Whether a reading on a group's plate stands higher than its glyph and number on one line. */
    @NonNull private final java.util.function.Predicate<RectF> mFullLine = this::holdsFullLine;

    private boolean holdsFullLine(@NonNull RectF plate) {
        for (int i = 0; i < mStatusItems.count(); i++) {
            StatusItemCells.Cell cell = mStatusItems.get(i);
            if (inside(plate, cell.drawn)
                && DockItemForm.of(cell.block, cell.widthDp, cell.lines) != DockItemForm.Form.GLYPH_LINE) return true;
        }
        return false;
    }

    private static boolean holdsNone(@NonNull RectF plate, @NonNull List<RectF> cells) {
        for (int i = 0; i < cells.size(); i++) if (inside(plate, cells.get(i))) return false;
        return true;
    }

    private static boolean inside(@NonNull RectF plate, @NonNull RectF cell) {
        return !cell.isEmpty() && plate.contains(cell.centerX(), cell.centerY());
    }

    /** Whether a reading at {@code cell} stands on such a display. */
    private boolean onDisplay(@NonNull RectF cell) {
        for (int i = 0; i < mButtonPills.size(); i++) {
            RectF plate = mButtonPills.get(i);
            if (inside(plate, cell)) return holdsReadingsOnly(plate);
        }
        return false;
    }

    @NonNull private final DockModelDrawer mModelDrawer;

    /** So many wait for the user's answer in the Assistant's Chats list: the count at its button. */
    void setChatsWait(int waiting) {
        String waits = com.termux.launcherctl.LauncherToolRegistry.TOOL_ASSISTANT_CHATS;
        if (mButtonDrawer.setWaits(waits, waiting) | mTurnDrawer.setWaits(waits, waiting)) invalidate();
    }

    /** What the model item says. */
    void setDockModel(@NonNull DockModel model) {
        if (model.equals(mModelDrawer.model())) return;
        mModelDrawer.set(model, model.shown(getContext()));
        if (mStatusItems.has(com.termux.app.controlbar.dock.DockBlock.MODEL)) invalidate();
    }

    @NonNull private final DockAssistantDrawer mAssistantDrawer;
    @NonNull private final Runnable mAssistantTick = this::invalidate;

    /** The Assistant's widget as it comes in, and its minutes; its sign moves by itself. One is booked, whatever drew the bar. */
    private void tickAssistant() {
        removeCallbacks(mAssistantTick);
        long wait = mAssistantDrawer.waitAt(android.view.animation.AnimationUtils.currentAnimationTimeMillis());
        if (wait <= 0L) postInvalidateOnAnimation();
        else if (wait != DockAssistantSign.STILL) postDelayed(mAssistantTick, wait);
    }

    /** The Assistant's sign where the bar leads to its page. */
    @NonNull private final AssistantMark mAssistantSign;

    /** What the Assistant's widget shows, and its sign in Open windows. */
    void setAssistant(@NonNull DockAssistant now) {
        if (now.equals(mAssistantDrawer.value())) return;
        if (mAssistantSign.set(now)) {
            invalidate();
            mAccess.invalidateRoot();
        }
        boolean here = mStatusItems.has(com.termux.app.controlbar.dock.DockBlock.ASSISTANT);
        // Out of sight it goes on too: it is drawn as far as it is then.
        boolean another = now.state != mAssistantDrawer.value().state;
        mAssistantDrawer.set(now, android.os.SystemClock.uptimeMillis());
        if (!here) return;
        invalidate();
        // Another state has other buttons. Its steps are not called out one by one; that it ended, or asks, is.
        mAccess.invalidateRoot();
        if (another && mTopSpot == null && isShown() && now.state != DockAssistant.State.REST && now.state != DockAssistant.State.WORKS
            && !mListener.assistantLineSays()) announceForAccessibility(now.spoken(getContext()));
    }

    /** The Assistant's widget, where the bar has one with buttons; null else. */
    @Nullable
    private StatusItemCells.Cell assistantCell() {
        for (int i = 0; i < mStatusItems.count(); i++) {
            StatusItemCells.Cell cell = mStatusItems.get(i);
            if (cell.block == com.termux.app.controlbar.dock.DockBlock.ASSISTANT) return cell;
        }
        return null;
    }

    /** The buttons of the Assistant's widget now, in the order they are read. */
    @NonNull
    private List<DockAssistant.Tap> assistantTaps() {
        StatusItemCells.Cell cell = assistantCell();
        return cell == null || mStaged ? Collections.emptyList() : mAssistantDrawer.taps(cell.drawn, cell.widthDp, cell.lines);
    }

    @Nullable
    private DockAssistant.Tap assistantTapOf(int id) {
        int index = id - ASSISTANT_BASE;
        if (index < 0 || index >= DockAssistant.Tap.values().length) return null;
        DockAssistant.Tap tap = DockAssistant.Tap.values()[index];
        return assistantTaps().contains(tap) ? tap : null;
    }

    /**
     * What an Assistant's widget {@code item} of the Dock's {@code row} says by itself of {@code now}: the step or the answer, and
     * a question only where all of that is there to read and to answer. What it cannot say the Dock says over its rows.
     */
    boolean assistantSays(@NonNull com.termux.app.controlbar.dock.DockRow row, @NonNull com.termux.app.controlbar.dock.DockItem item, @NonNull DockAssistant now) {
        if (mKit.form.isRail() || getWidth() <= 0) return false;
        com.termux.app.controlbar.dock.DockGrid.Span span = new com.termux.app.controlbar.dock.DockGrid(dp(SIDE_PAD_DP), getWidth() - dp(SIDE_PAD_DP),
            dp(DockButtonRows.CELL_GAP_DP), com.termux.app.controlbar.dock.DockLayout.UNITS).span(item);
        float air = dp(DockButtonRows.ITEM_AIR_DP), high = DockBands.linesDp(Math.max(1, item.height()), DockBands.STANDARD_DP, DockButtonRows.ROW_GAP_DP);
        mAssistantRoom.set(0f, 0f, span.to - span.from - 2f * air, dp(high) - 2f * air);
        DockItemForm.Form form = DockItemForm.of(item.block(), mAssistantRoom.width() / mKit.density, Math.max(1, item.height()));
        if (now.ask != null) return mAssistantDrawer.holds(now, form, mAssistantRoom);
        return form != DockItemForm.Form.ASSISTANT_SIGN && form != DockItemForm.Form.ASSISTANT_TALL;
    }

    @NonNull private final RectF mAssistantRoom = new RectF();

    /** The finger is on this part of the Assistant's widget, or on none. */
    private void pressAssistant(@Nullable DockAssistant.Tap tap) {
        if (mAssistantDrawer.press(tap)) invalidate();
    }

    /** What the Notifications item lists beyond the bell, as last read. */
    void setDockNotes(@NonNull DockNotes notes) {
        mReadingDrawer.setDockNotes(notes);
        if (mStatusItems.has(com.termux.app.controlbar.dock.DockBlock.NOTIFICATIONS)) invalidate();
    }

    /** The size the Notifications item draws an app's icon at, px. */
    int notesIconPx() {
        return mReadingDrawer.notesIconPx();
    }

    /** Redraws a Now playing item when its progress line would move a pixel; nothing while it stands still. */
    @NonNull private final Rect mMediaTickRect = new Rect();
    @NonNull private final Runnable mMediaTick = () -> invalidate(mMediaTickRect);

    /**
     * After Now playing drew {@code cell}: where it shows a progress line that moves, the next draw
     * is asked for when the line moves a pixel (DockMediaProgress), and only then.
     */
    private void tickMedia(@NonNull StatusItemCells.Cell cell) {
        removeCallbacks(mMediaTick);
        com.termux.app.statusbar.TopPaneMediaState state = mGlyphs == null ? null : mGlyphs.mediaState();
        if (state == null || !ReadingDrawer.mediaShowsProgress(cell.widthDp, cell.lines) || !isAttachedToWindow()) return;
        long delay = DockMediaProgress.nextTickMs(state,
            mReadingDrawer.mediaProgressPx(cell.drawn, cell.widthDp, cell.lines), android.os.SystemClock.elapsedRealtime());
        if (delay <= 0L) return;
        int top = Math.round(contentTopPx());
        mMediaTickRect.set((int) cell.rect.left, (int) cell.rect.top + top, (int) Math.ceil(cell.rect.right),
            (int) Math.ceil(cell.rect.bottom) + top);
        postDelayed(mMediaTick, delay);
    }

    /**
     * For tests: the room's height in {@code out[0]}, then in the room's coordinates every part
     * drawContent draws (tools, pinned apps, badge,
     * Workspace capsules, Home's deck and tools pill), 4 floats each; the count of rects written.
     * Empty ones are skipped.
     */
    @androidx.annotation.VisibleForTesting
    int stateRects(@NonNull float[] out) {
        out[0] = contentHeightPx();
        int n = 0;
        for (int i = 0; i < mToolCells.size(); i++) n = putRect(out, n, mToolCells.get(i));
        for (int i = 0; i < mPinnedCells.size(); i++) n = putRect(out, n, mPinnedCells.get(i));
        n = putRect(out, n, mBadge);
        n = putRect(out, n, mWorkspaceLeft);
        n = putRect(out, n, mWorkspaceRight);
        if (mDeckShown) {
            n = putRect(out, n, mDeck.plateLeft, mDeck.deckTop, mDeck.deckRight, mDeck.deckBottom);
            n = putRect(out, n, mDeck.pillLeft, mDeck.deckTop, mDeck.pillRight, mDeck.deckBottom);
        }
        for (int i = 0; i < mFrequent.cells.size(); i++) n = putRect(out, n, mFrequent.cells.get(i));
        if (mFrequent.onDeck() && !mFrequent.asPage()) {
            AppDeckLayout.Geometry deck = mFrequent.geometry;
            n = putRect(out, n, deck.plateLeft, deck.deckTop, deck.deckRight, deck.deckBottom);
        }
        return n;
    }

    private static int putRect(@NonNull float[] out, int n, @NonNull RectF r) {
        return putRect(out, n, r.left, r.top, r.right, r.bottom);
    }

    private static int putRect(@NonNull float[] out, int n, float l, float t, float r, float b) {
        if (r <= l || b <= t || 1 + (n + 1) * 4 > out.length) return n;
        int o = 1 + n * 4;
        out[o] = l;
        out[o + 1] = t;
        out[o + 2] = r;
        out[o + 3] = b;
        return n + 1;
    }

    private void drawWorkspaceCapsule(@NonNull Canvas canvas, @NonNull RectF capsule) {
        if (capsule.isEmpty()) return;
        mKit.capsule.draw(canvas, capsule, capsule.height() / 2f, mKit.capsuleBacking, mKit.ink,
            CapsuleLook.Role.TOOLS);
    }

    // ---- touch -----------------------------------------------------------------------------------

    /** Touches reach the cells in their room's coordinates: the row stands at the bottom. */
    @Override
    public boolean dispatchTouchEvent(@NonNull MotionEvent event) {
        // Staged for the Dock editor: its overlay takes the touches; nothing here acts on one.
        if (mStaged) return true;
        // A top bar on its way out only draws: a new touch is for what stands under it.
        if (mTopSpot != null && mTopSpot.leaving() && event.getActionMasked() == MotionEvent.ACTION_DOWN) {
            return false;
        }
        // A side Dock's scroll keeps the finger it has, and takes one that lands on its glide.
        if (mRail.touch(event)) return true;
        float top = contentTopPx();
        if (top == 0f) return super.dispatchTouchEvent(event);
        event.offsetLocation(0f, -top);
        try {
            return super.dispatchTouchEvent(event);
        } finally {
            event.offsetLocation(0f, top);
        }
    }

    @SuppressLint("ClickableViewAccessibility")
    @Override
    public boolean onTouchEvent(@NonNull MotionEvent event) {
        boolean taken = takeTouch(event);
        syncToolPress();
        return taken;
    }

    /** The tool the finger is on wears the press plate for as long as a lift would still tap it. */
    private void syncToolPress() {
        if (!mFinger.hasItem()) pressAssistant(null);
        int pressed = mHintUp ? mHintTool : mFinger.hasTool() ? mFinger.index : -1;
        if (mToolPressed == pressed) return;
        mToolPressed = pressed;
        invalidate();
    }

    private boolean takeTouch(@NonNull MotionEvent event) {
        mLastRawX = event.getRawX();
        mLastRawY = event.getRawY();
        int action = event.getActionMasked();
        if (mItemCarried) {
            if (action != MotionEvent.ACTION_DOWN) {
                itemTouch(event);
                return true;
            }
            // A carry whose stream was lost goes back before the new press starts.
            endItemCarry(true);
        }
        // Any lean ends with the finger, lifted or taken away; a step this lift takes is shown after it.
        if (action == MotionEvent.ACTION_UP || action == MotionEvent.ACTION_CANCEL) navRelease();
        float x = event.getX();
        float y = event.getY();
        // A finger that is spent (its gestures ended with the placement, say) does nothing to its end.
        if (action == MotionEvent.ACTION_DOWN) {
            // What a finger whose stream was lost still had ends before the new one's press.
            if (mFinger.live() || mHintUp || mPinCarry.held() || mPinCarry.lifted()) cancelGestures();
            navDown();
            mScreenFinger.down(event);
            mFinger = new DockFinger(x, y, event.getRawX(), event.getRawY(), event.getEventTime(), mTouchSlop);
        } else if (mScreenFinger.dragging()) {
            mScreenFinger.onTouch(event);
            return true;
        } else if (mFinger.spent()) {
            return true;
        } else if (mFinger.strayed() && action == MotionEvent.ACTION_UP) {
            cancelGestures();
            return true;
        } else {
            mScreenFinger.track(event);
        }
        // An empty Dock takes no touch.
        if (placement() == DockPlacement.Case.EMPTY) return false;
        if (action == MotionEvent.ACTION_DOWN) {
            if (!landOnButtons(x, y)) land(event, x, y);
            // The bar keeps every touch that lands on it, so nothing under it moves.
            return true;
        }
        if (mHintUp && !mFinger.on(DockFinger.On.SEARCH)) {
            hintTouch(event, action);
            return true;
        }
        // Held and slid along, Search moves as any button does. Its own slide up is the A–Z rail's, so its
        // press goes on below.
        if (mHintUp && action == MotionEvent.ACTION_MOVE && liftItem(event)) return true;
        if (mFinger.has(DockFinger.On.BUTTONS)) {
            buttonsTouch(event, action, x, y);
            return true;
        }
        if (mPinCarry.swallowing()) {
            if (action == MotionEvent.ACTION_UP || action == MotionEvent.ACTION_CANCEL) mPinCarry.streamEnded();
            return true;
        }
        if (mPinCarry.lifted() && carryPointers(event)) return true;
        if (action == MotionEvent.ACTION_MOVE) moved(event, x, y);
        else if (action == MotionEvent.ACTION_UP) lifted(event, x, y);
        else if (action == MotionEvent.ACTION_CANCEL) endGestures();
        return true;
    }

    // ---- where a finger lands ----------------------------------------------------------------------

    /**
     * A press on a button row is the rows' alone (the button under it, or nothing between buttons) and never falls
     * through to the bar's other gestures; one beside them does: false.
     */
    private boolean landOnButtons(float x, float y) {
        // A swipe still settling is caught where it is, as the deck's is, before the press is tested: a tool of a
        // turning row rejoins the cells only once the settle is placed.
        if (mTurning) settleNow();
        // A turning row's empty cells are the rows' too, so a swipe can start anywhere on it but on a tool, which
        // keeps its own gestures. The grid's band holds blocks as well: there only a button takes the press.
        boolean turning = onTurningRow(x, y) && hit(mToolCells, x, y) < 0;
        if (!turning && !(onButtonRows(y) && hit(mButtonCells, x, y) >= 0)) return false;
        mFinger.land(DockFinger.On.BUTTONS, -1);
        mFinger.onTurningRow = turning;
        beginButton(x, y);
        return true;
    }

    /** The finger landed beside the button rows: what stands there has it. */
    private void land(@NonNull MotionEvent event, float x, float y) {
        DockFinger finger = mFinger;
        mPinCarry.ended();
        mPinCarry.down(event.getPointerId(0), false, false, true);
        mReelTouch = false;
        finger.onDeck = mDeckShown && x >= mDeck.deckLeft && x <= mDeck.deckRight
            && y >= mDeck.deckTop && y <= mDeck.deckBottom;
        int at;
        boolean holds = true;
        if (mStrip.count() > 0 && onStrip(x, y) && mSlide.down(mStrip, alongStrip(x, y))) {
            if (mPageScroll.scrolls()) beginPagesDrag(event);
            finger.land(DockFinger.On.MARKS, markOfStrip(mStrip.indexAt(alongStrip(x, y))));
            // A Workspace's mark holds for its pane's menu; Home's dots have no hold.
            holds = mRows != null && !mRows.home;
        } else if (mAssistantMark.contains(x, y)) {
            finger.land(DockFinger.On.ASSISTANT, -1);
            holds = false;
        } else if (!mMarksMore.isEmpty() && mMarksMore.contains(x, y)) {
            // The Switcher lists them all.
            finger.land(DockFinger.On.MARKS_MORE, -1);
            mListener.onOverviewPressed();
            holds = false;
        } else if (!mSwipeNavigates && onMarkRow(x, y)) {
            // The marks' empty room steps panes sideways only while a swipe on the Dock does not move: with it
            // on, empty room is the Dock's like any other.
            finger.land(DockFinger.On.MARK_ROW, -1);
        } else if ((at = mCapsule.numberAt(x, y)) >= 0) {
            finger.land(DockFinger.On.WORKSPACE, -1);
            finger.workspace = at;
        } else if ((at = hit(mToolCells, x, y)) >= 0) {
            ControlBarTool tool = at < mToolOrder.size() ? mToolOrder.get(at) : null;
            finger.land(tool == ControlBarTool.SEARCH ? DockFinger.On.SEARCH
                : tool == ControlBarTool.NAVIGATION ? DockFinger.On.NAVIGATION : DockFinger.On.TOOL, at);
            if (tool == ControlBarTool.SEARCH && mAzEnabled && (mSwipeNavigates || mRail.scrolls())
                && mListener.onAzCanRaise()) finger.lettersCanRise();
        } else if (!mRunMore.isEmpty() && mRunMore.contains(x, y)) {
            finger.land(DockFinger.On.RUN_MORE, -1);
            holds = false;
        } else if ((at = hit(mPinnedCells, x, y)) >= 0) {
            finger.land(DockFinger.On.PINNED, at);
            mPinCarry.down(event.getPointerId(0), true, false, true);
            int pinned = mPinnedFirst + at;
            if (pinned < mPinned.size()) finger.dottedApp = dotted(mPinned.get(pinned));
            if (mDeckShown) pressIn(pinned, false);
        } else if ((at = hit(mFrequent.cells, x, y)) >= 0) {
            finger.land(DockFinger.On.FREQUENT, at);
            mPinCarry.down(event.getPointerId(0), true, false, true);
            finger.frequent = mFrequent.app(at);
            if (finger.frequent != null) finger.dottedApp = dotted(finger.frequent);
            if (mFrequent.onDeck()) pressIn(at, true);
        } else if (!mStaged && mStatusItems.at(x, y) != null) {
            // A status item of its own: a reading's tap opens its page of the popover.
            mItemTouched = mStatusItems.at(x, y);
            finger.land(DockFinger.On.READING, -1);
            if (mItemTouched.block == com.termux.app.controlbar.dock.DockBlock.ASSISTANT) {
                pressAssistant(mAssistantDrawer.tapAt(mItemTouched.drawn, mItemTouched.widthDp, mItemTouched.lines, x, y));
            }
        } else if ((badgeHoldable() || badgeTappable()) && mBadge.contains(x, y)) {
            // Home's badge too: its tap opens Overview (review of round 3). The Workspaces reel is the badge's
            // rectangle: its drag and neighbour taps are its own, its hold and its tap on the front station are
            // the badge's.
            finger.land(DockFinger.On.BADGE, -1);
            if (mOverviewTap) mListener.onOverviewPressed();
            if (mReelOn) reelDown(x, y);
        } else {
            finger.land(DockFinger.On.BAR, -1);
        }
        if (holds) postDelayed(mHold, ViewConfiguration.getLongPressTimeout());
        // Only the pins' run is the apps row's: the empty room after the last pin is the Dock's, as every item's
        // empty room is (developer, 12-11).
        finger.inAppsRow(mDeckShown && onPinsRun(x, y) || mFrequent.onDeck() && mFrequent.onRun(x, y));
    }

    /** The package of {@code app} while its icon shows a notification dot, else null. */
    @Nullable
    private String dotted(@NonNull PinnedApp app) {
        return dockDots().contains(app.packageName) ? app.packageName : null;
    }

    // ---- where it goes -----------------------------------------------------------------------------

    /** The finger under a button's hint. */
    private void hintTouch(@NonNull MotionEvent event, int action) {
        if (action == MotionEvent.ACTION_MOVE) {
            moveHint(event);
        } else if (action == MotionEvent.ACTION_UP) {
            mFinger.letGo();
            liftHint();
        } else if (action == MotionEvent.ACTION_CANCEL) {
            mFinger.letGo();
            cancelButton();
            dropHint();
        }
    }

    /** The finger that landed on the button rows. */
    private void buttonsTouch(@NonNull MotionEvent event, int action, float x, float y) {
        if (action == MotionEvent.ACTION_MOVE) {
            if (mFinger.grabs && liftItem(event)) return;
            if (mTurning) {
                trackTurn(x);
            } else if (swiped(event, x, y)) {
                // The swipe moves the screen, or has not said yet which way it goes.
            } else if (mFinger.onTurningRow && !holdsButton() && Math.abs(x - mFinger.x) > mTouchSlop
                    && Math.abs(x - mFinger.x) >= Math.abs(y - mFinger.y)) {
                // Sideways past the slop on a turning row: the press ends, the rows turn.
                startTurn(mFinger.x, mFinger.time);
                trackTurn(x);
            } else {
                moveButton(x, y);
            }
        } else if (action == MotionEvent.ACTION_UP) {
            mFinger.letGo();
            if (mTurning) endTurn(x, event.getEventTime());
            else endButton();
        } else if (action == MotionEvent.ACTION_CANCEL) {
            mFinger.letGo();
            cancelButton();
            // A cancelled swipe goes back to the page it left.
            if (mTurning) settleTurn(mDockPage);
        }
    }

    /** The finger moved: whoever has it follows, or something takes it ({@link DockFinger}). */
    private void moved(@NonNull MotionEvent event, float x, float y) {
        // A held pinned app's finger lifts it past the lift distance, then carries it.
        if (mPinCarry.held() || mPinCarry.lifted()) {
            pinHeldMove(event, x, y);
            return;
        }
        switch (mFinger.owner()) {
            case MARK:
                // Up is toward the list as a drop (#425).
                carry(event, x, y);
                return;
            case LETTERS:
                mListener.onAzTrack(event.getRawX(), event.getRawY());
                return;
            case PAGES:
                trackPages(x);
                return;
            default:
                break;
        }
        // The four-arrow button keeps its finger until it lifts (tap or flick) or holds.
        if (mFinger.has(DockFinger.On.NAVIGATION)) {
            moveNavigation(event, x, y);
            return;
        }
        // A finger on the Workspaces reel is the reel's alone: its drag is not a swipe between places.
        if (mReelTouch && mFinger.has(DockFinger.On.BADGE) && !(mSwipeNavigates && mReelDrawer.flat())) {
            reelMove(x, y);
            return;
        }
        if (swiped(event, x, y)) return;
        DockFinger.Claim claim = mFinger.claim(x, y, getResources().getDisplayMetrics().density, mAsks);
        if (claim == DockFinger.Claim.NONE) {
            if (mFinger.has(DockFinger.On.MARKS)) slideMarks(event, x, y);
            return;
        }
        // What it landed on has it no more.
        removeCallbacks(mHold);
        mSlide.cancel();
        pressOut();
        switch (claim) {
            case LETTERS:
                dropHint();
                com.termux.app.haptics.Haptics.tick(this, HapticFeedbackConstants.CLOCK_TICK);
                mListener.onAzTrack(event.getRawX(), event.getRawY());
                break;
            case REPLY_OPENS:
                if (mFinger.dottedApp != null && mListener.onQuickReplyOpen(dockDots(), mFinger.dottedApp)) {
                    com.termux.app.haptics.Haptics.tick(this, HapticFeedbackConstants.CLOCK_TICK);
                }
                break;
            case PAGES:
                startPaging(x);
                break;
            case STEPS_ON:
                stepMark(1);
                break;
            case STEPS_BACK:
                stepMark(-1);
                break;
            default:
                break;
        }
    }

    /** The finger moved on the four-arrow button: the glyph leans its way, and a flick's length steps. */
    private void moveNavigation(@NonNull MotionEvent event, float x, float y) {
        if (railTakes(event, mFinger.way(x, y))) return;
        // Its way is where the finger went on the screen, whatever it crosses. One that has travelled a flick's
        // length before the hold is a flick, now: a slow flick never becomes a hold.
        float dx = event.getRawX() - mFinger.rawX;
        float dy = event.getRawY() - mFinger.rawY;
        if (ThumbGesture.flicks(dx, dy, ThumbGesture.FLICK_DP * getResources().getDisplayMetrics().density)) {
            removeCallbacks(mHold);
            mFinger.letGo();
            pressOut();
            step(ThumbGesture.direction(dx, dy));
        } else {
            navLean(ThumbGesture.direction(dx, dy), navShare(
                (float) Math.hypot(dx, dy), dp(ThumbGesture.TAP_SLOP_DP), dp(ThumbGesture.FLICK_DP)));
        }
    }

    /** The finger moved along the marks. */
    private void slideMarks(@NonNull MotionEvent event, float x, float y) {
        if (mPageScroll.scrolls()) {
            // Page numbers with more past an end: a slide brings those in, it does not turn pages.
            dragPages(event);
            return;
        }
        int index = markOfStrip(mSlide.move(alongStrip(x, y)));
        // A slide along the marks is no hold.
        if (mSlide.sliding()) removeCallbacks(mHold);
        // A minimised window's mark is passed over: only a tap shows it again (#425).
        if (index < 0 || markDim(index)) return;
        com.termux.app.haptics.Haptics.tick(this, HapticFeedbackConstants.CLOCK_TICK);
        navWentPages(index - litMark());
        mListener.onMark(index);
        mListener.onMarksSlid();
    }

    /** The finger lifted: whoever has it lets it go, or it was a tap on what it landed on. */
    private void lifted(@NonNull MotionEvent event, float x, float y) {
        removeCallbacks(mHold);
        pressOut();
        // Search's own hint let the slide up through; a lift leaves it standing a while.
        if (mHintUp) {
            mFinger.letGo();
            liftHint();
            return;
        }
        DockFinger finger = mFinger;
        DockFinger.Owner had = finger.owner();
        finger.letGo();
        if (mPinCarry.held() || mPinCarry.lifted()) {
            // A hold without a move leaves the menu up; a lifted app goes where it is let go
            // (the carry it rides decides where: IconCarry's targets, the deck, Home).
            boolean carried = mPinCarry.lifted();
            mPinCarry.ended();
            if (carried) mListener.onPinnedAppCarryEnd(event.getRawX(), event.getRawY(), false);
            return;
        }
        mPinCarry.ended();
        switch (had) {
            case ITEM:
                tapped(finger, event, x, y);
                break;
            case MARK:
                endCarry();
                break;
            case PAGES: {
                int page = AppDeckLayout.settlePage(mAppPage, x - mPageStartX, mDeck.pageWidth(),
                    event.getEventTime() - finger.time, mTouchSlop, mDeck.pages);
                navWentPages(page - mAppPage);
                setAppPage(page, true);
                break;
            }
            case LETTERS:
                mListener.onAzRelease(event.getRawX(), event.getRawY());
                break;
            default:
                break;
        }
    }

    /** The finger lifted on what it landed on. */
    private void tapped(@NonNull DockFinger finger, @NonNull MotionEvent event, float x, float y) {
        if (finger.on(DockFinger.On.NAVIGATION)) {
            liftNavigation(event, finger);
            return;
        }
        if (finger.on(DockFinger.On.MARKS)) {
            if (mPagesDragged) {
                releasePages(event);
                return;
            }
            // A swipe that reached no other mark (from the row's last one outward, say) still goes one pane
            // along its way.
            int swipe = mSlide.swipe(alongStrip(x, y));
            int tap = markOfStrip(mSlide.up());
            if (tap >= 0) mListener.onMark(tap);
            else if (swipe != 0) stepMark(swipe);
            endPagesDrag(0f);
            return;
        }
        // The Workspaces reel took the finger: a drag it snapped, or a tap on a neighbour.
        if (finger.on(DockFinger.On.BADGE) && (mReelTouch && reelUp() || !mOverviewTap)) return;
        if (finger.on(DockFinger.On.BAR) || finger.on(DockFinger.On.MARK_ROW)) return;
        // The tools may have been placed anew under it.
        if ((finger.on(DockFinger.On.TOOL) || finger.on(DockFinger.On.SEARCH)) && finger.index >= mToolOrder.size()) return;
        performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY);
        switch (finger.on()) {
            case TOOL:
            case SEARCH:
                mListener.onTool(this, mToolOrder.get(finger.index));
                break;
            case ASSISTANT:
                mListener.onAssistantMark();
                break;
            case MARKS_MORE:
            case BADGE:
                // Overview stays for a tap.
                mListener.onOverviewAsked();
                break;
            case RUN_MORE:
                nextRunPage();
                break;
            case WORKSPACE:
                placeTapped(finger.workspace);
                mListener.onWorkspace(finger.workspace);
                break;
            case PINNED:
                if (mSearchShown) mListener.onSearchResult(mPinnedFirst + finger.index);
                else mListener.onPinnedApp(this, mPinnedFirst + finger.index);
                break;
            case FREQUENT:
                if (finger.frequent != null && finger.frequent.entry != null) mListener.onFrequentApp(finger.frequent.entry);
                break;
            case READING:
                if (mItemTouched != null) tapItem(mItemTouched, x, y);
                break;
            default:
                break;
        }
    }

    /** The finger lifted off the four-arrow button before its hold: a tap toggles navigation mode, a flick steps. */
    private void liftNavigation(@NonNull MotionEvent event, @NonNull DockFinger finger) {
        float density = getResources().getDisplayMetrics().density;
        float dx = event.getRawX() - finger.rawX;
        float dy = event.getRawY() - finger.rawY;
        ThumbGesture.Kind press = ThumbGesture.onLift(dx, dy,
            ThumbGesture.TAP_SLOP_DP * density, ThumbGesture.FLICK_DP * density);
        if (press == ThumbGesture.Kind.TAP) {
            performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY);
            mListener.onTool(this, ControlBarTool.NAVIGATION);
        } else if (press == ThumbGesture.Kind.FLICK && !(mRail.scrolls()
                && !DockSwipePolicy.sideways(ThumbGesture.direction(dx, dy)))) {
            // Heard of only as it lifts, a flick along a Dock that scrolls still goes nowhere.
            step(ThumbGesture.direction(dx, dy));
        }
    }

    /**
     * Carries out what the finger's swipe, now at ({@code x}, {@code y}), comes to ({@link DockFinger#swipe}).
     * Following the finger, the screen moves with it from here to its lift; pointing the way
     * ({@link #setSwipeFollows}), it takes one step at {@link DockSwipePolicy#FIRE_DP}. False leaves the move to
     * what it began on.
     */
    private boolean swiped(@NonNull MotionEvent event, float x, float y) {
        float dx = x - mFinger.x;
        float dy = y - mFinger.y;
        JoystickSteps.Dir way = mFinger.way(x, y);
        switch (mFinger.swipe(x, y, mAsks)) {
            case WAITS:
                // It moves, whichever way: no hold comes of it, nor a tap should it lift here.
                removeCallbacks(mHold);
                mMainHandler.removeCallbacks(mButtonHold);
                mMainHandler.removeCallbacks(mDimmedHold);
                return true;
            case ITS_OWN:
                navRelease();
                return false;
            case SCROLLS:
                scrollRail(event);
                return true;
            case TURNS_RUN:
                // The run shows one page of apps at a time and has no motion: a swipe along it turns one.
                if (mFinger.owner() != DockFinger.Owner.RUN) cancelGestures();
                mFinger.takeRun();
                if (Math.abs(dx) >= dp(DockSwipePolicy.FIRE_DP)) {
                    mFinger.spend();
                    showRunPage(RunPages.stepped(mRunPage, dx < 0f ? 1 : -1, mRunPages));
                }
                return true;
            case MOVES:
                break;
            default:
                return false;
        }
        boolean sideways = DockSwipePolicy.sideways(way);
        com.termux.app.touch.ScreenDrag screen = mSwipeFollows ? mListener.screenDrag() : null;
        if (screen != null) {
            cancelGestures();
            mFinger.spend();
            mScreenFinger.claim(screen, sideways, event);
            return true;
        }
        float travel = Math.max(Math.abs(dx), Math.abs(dy));
        if (travel < dp(DockSwipePolicy.FIRE_DP)) {
            // Not far enough yet: the glyph leans the way this swipe would step.
            navLean(DockSwipePolicy.step(way, mSwipeFollows), navShare(travel, mTouchSlop, dp(DockSwipePolicy.FIRE_DP)));
            return false;
        }
        cancelGestures();
        mFinger.spend();
        if (!sideways) mListener.onPlaceSwiped();
        step(DockSwipePolicy.step(way, mSwipeFollows));
        return true;
    }

    /** A finger going {@code way} on a side Dock that scrolls: up and down it has it from here ({@link DockSwipePolicy#scrolls}). */
    private boolean railTakes(@NonNull MotionEvent event, @NonNull JoystickSteps.Dir way) {
        if (!mFinger.scrolls(way, mAsks)) return false;
        scrollRail(event);
        return true;
    }

    private void scrollRail(@NonNull MotionEvent event) {
        cancelGestures();
        mFinger.spend();
        navRelease();
        float top = contentTopPx();
        event.offsetLocation(0f, top);
        mRail.take(event);
        event.offsetLocation(0f, -top);
    }

    /** Which way {@code step} on a drag's axis goes, as the navigation glyph points. */
    @NonNull
    private static JoystickSteps.Dir dirOfStep(boolean sideways, int step) {
        if (step == 0) return JoystickSteps.Dir.NONE;
        if (sideways) return step > 0 ? JoystickSteps.Dir.RIGHT : JoystickSteps.Dir.LEFT;
        return step > 0 ? JoystickSteps.Dir.DOWN : JoystickSteps.Dir.UP;
    }

    /**
     * The screen is under a finger, on this Dock or elsewhere, {@code share} of the way to landing
     * {@code step}: the navigation glyph leans there and the highlight on the marks goes along.
     */
    void screenDragged(boolean sideways, int step, float share) {
        if (!mScreenDragShown) {
            mScreenDragShown = true;
            if (!mScreenFinger.dragging()) navDown();
        }
        if (share > 0f) navLean(dirOfStep(sideways, step), share);
        else navRelease();
        leanMarks(sideways, step * share * LANDS_AT);
    }

    /** That drag is over, having landed {@code step} (0: the screen went back). */
    void screenDragEnded(boolean sideways, int step) {
        mScreenDragShown = false;
        if (step != 0) navWent(dirOfStep(sideways, step));
        else navRelease();
        settleMarks();
    }

    private boolean mScreenDragShown;
    /** How far toward the next mark the highlight stands where letting go starts to land: half way. */
    private static final float LANDS_AT = 0.5f;

    /** One step {@code dir}: the navigation glyph shows it when there was somewhere to go, else comes back. */
    private void step(@NonNull JoystickSteps.Dir dir) {
        if (mListener.onThumbFlick(dir)) navWent(dir);
        else navRelease();
    }

    /** How much of the way from {@code fromPx} to {@code toPx} a travel has gone, 0 to 1. */
    private static float navShare(float travelPx, float fromPx, float toPx) {
        if (toPx <= fromPx) return travelPx >= toPx ? 1f : 0f;
        return Math.max(0f, Math.min(1f, (travelPx - fromPx) / (toPx - fromPx)));
    }

    /** The last touch's raw position, for a carry that flies back when the placement ends it. */
    private float mLastRawX;
    private float mLastRawY;

    /**
     * The placement changed (another layout, another keyboard state, an empty Dock): every gesture
     * in flight on the bar ends with nothing run (a button's press, a tool, a pin, a mark, a
     * reading, their pending holds) and the rest of the finger's stream is swallowed.
     */
    private void cancelGestures() {
        cancelButton();
        boolean live = mItemCarried && !mItemRows || mFinger.live() || mTurning || mPinCarry.held() || mPinCarry.lifted();
        if (!mItemRows) endItemCarry(true);
        endGestures();
        if (live) mFinger.spend();
    }

    /** Ends every gesture of the bar's own touch: a cancelled stream, or a placement that changed. */
    private void endGestures() {
        navRelease();
        removeCallbacks(mHold);
        dropHint();
        DockFinger.Owner had = mFinger.owner();
        mFinger.letGo();
        if (mPinCarry.cancel() == com.termux.app.launcher.items.carry.Carry.Effect.FLY_BACK) {
            mListener.onPinnedAppCarryEnd(mLastRawX, mLastRawY, true);
        }
        mPinCarry.ended();
        mSlide.cancel();
        endPagesDrag(0f);
        reelCancel();
        pressOut();
        // A cancelled swipe goes back to the page it left.
        if (had == DockFinger.Owner.PAGES) setAppPage(mAppPage, true);
        endCarry();
        if (had == DockFinger.Owner.LETTERS) mListener.onAzCancel();
    }

    /**
     * The finger stayed on a pinned app, the reading slot, the badge or anywhere else on the bar:
     * hold it, and the tap that would follow is spent.
     */
    private void fireHold() {
        DockFinger finger = mFinger;
        finger.held = true;
        navRelease();
        if (finger.owner() != DockFinger.Owner.ITEM) return;
        if (finger.on(DockFinger.On.MARKS)) {
            int index = finger.index;
            if (!pipShown(index) || mSlide.sliding()) return;
            if (!mListener.markCarries(index)) {
                // A window's mark: its hold opens its card and the rest of the touch is spent.
                finger.letGo();
                mSlide.cancel();
                performHapticFeedback(HapticFeedbackConstants.LONG_PRESS);
                mListener.onMarkHeld(this, index, markCell(index));
                return;
            }
            finger.takeMark();
            // The tap that would follow is spent; the finger now carries the mark if it moves.
            mSlide.cancel();
            performHapticFeedback(HapticFeedbackConstants.LONG_PRESS);
            mListener.onMarkHeld(this, index, markCell(index));
            return;
        }
        if (finger.hasTool()) {
            // With the hints off a tool has no hold: a late lift still taps it.
            if (!mHints || finger.index >= mToolOrder.size()) {
                finger.held = false;
                return;
            }
            mHintTool = finger.index;
            mHeldCell.set(mToolCells.get(finger.index));
            raiseHint(toolButton(finger.index));
            if (!mHintUp) {
                mHintTool = -1;
                return;
            }
            // Pressing Search is the A–Z rail's door too: a finger that rests there before it slides
            // up still raises the rail, so its press goes on under the hint.
            if (!finger.on(DockFinger.On.SEARCH)) finger.letGo();
            syncToolPress();
            return;
        }
        // The Dock's empty room, the marks', another Workspace's number and Home's badge have no hold
        // of their own: theirs is the Dock's, Overview.
        if (finger.on(DockFinger.On.BAR) || finger.on(DockFinger.On.MARK_ROW) || finger.on(DockFinger.On.WORKSPACE)
                || (finger.on(DockFinger.On.BADGE) && !badgeHoldable())) {
            if (!mOverviewTap) {
                finger.held = false;
                return;
            }
            finger.letGo();
            mReelTouch = false;
            performHapticFeedback(HapticFeedbackConstants.LONG_PRESS);
            mListener.onOverviewAsked();
            return;
        }
        if (finger.on(DockFinger.On.BADGE)) {
            finger.letGo();
            mReelTouch = false;
            performHapticFeedback(HapticFeedbackConstants.LONG_PRESS);
            mListener.onPlaceHeld(this);
            return;
        }
        if (finger.on(DockFinger.On.READING)) {
            finger.letGo();
            // The clock, the notifications mark and the text size have no popover.
            ReadingKind kind = mItemTouched == null ? null : StatusItemCells.kindOf(mItemTouched.block);
            if (kind == null) return;
            performHapticFeedback(HapticFeedbackConstants.LONG_PRESS);
            holdItem(mItemTouched, kind);
            return;
        }
        if (finger.on(DockFinger.On.FREQUENT)) {
            holdFrequent();
            return;
        }
        if (!finger.on(DockFinger.On.PINNED)) return;
        // A match is not a pin: its hold has no card, and it is never lifted.
        if (mSearchShown) return;
        int index = finger.index;
        finger.letGo();
        performHapticFeedback(HapticFeedbackConstants.LONG_PRESS);
        // On the deck the finger stays the icon's: a move past the lift distance lifts it. On the
        // top row the hold is the pin's menu alone: a carry belongs to the Dock's own deck.
        if (mDeckShown && mTopSpot == null) mPinCarry.longPress();
        else mPinCarry.cancel();
        finger.heldApp = mPinnedFirst + index;
        Rect held = new Rect();
        heldRect(mPinnedCells.get(index), held);
        mListener.onPinnedAppHeld(this, mPinnedFirst + index, held);
    }

    /** The hold on a frequent app lasted: its menu opens, and in the Dock a move now carries it. */
    private void holdFrequent() {
        int index = mFinger.index;
        PinnedApp app = mFinger.frequent;
        mFinger.letGo();
        if (app == null || app.entry == null || index < 0 || index >= mFrequent.cells.size()) return;
        performHapticFeedback(HapticFeedbackConstants.LONG_PRESS);
        if (mFrequent.onDeck() && mTopSpot == null) mPinCarry.longPress();
        else mPinCarry.cancel();
        mFinger.heldApp = index;
        Rect held = new Rect();
        heldRect(mFrequent.cells.get(index), held);
        mListener.onFrequentAppHeld(this, app.entry, held);
    }

    /**
     * The finger moved with a held mark: past the slop it carries the mark, and the pane takes the
     * slot of each mark it reaches along the bar; up off the bar it holds its slot. Moving a pane to
     * another Workspace is Overview's.
     */
    private void carry(@NonNull MotionEvent event, float x, float y) {
        if (mCarried < 0) {
            if (!mFinger.moved(x, y)) return;
            ControlBarRows rows = mRows;
            if (rows == null || mFinger.index < 0 || mFinger.index >= rows.marks.size()) return;
            mCarried = rows.marks.get(mFinger.index).target;
            mCarriedIndex = mFinger.index;
            mReorderAsked = mFinger.index;
            mListener.onMarkDragStart(mCarriedIndex);
            invalidate();
        }
        // Up off the bar (out either side of the rail) the carried mark holds its slot.
        boolean off = mStripRail ? x < -mTouchSlop || x > getWidth() + mTouchSlop : y < -mTouchSlop;
        if (off) return;
        int onto = markOfStrip(mStrip.nearestIndex(alongStrip(x, y)));
        if (onto < 0 || onto == mCarriedIndex || onto == mReorderAsked) return;
        mReorderAsked = onto;
        mListener.onMarkReorder(mCarriedIndex, onto);
        // The rows came back with the pane in its new slot (or unmoved, when refused).
        int now = carriedIndex();
        if (now >= 0 && now != mCarriedIndex) {
            mCarriedIndex = now;
            com.termux.app.haptics.Haptics.tick(this, HapticFeedbackConstants.CLOCK_TICK);
        }
    }

    /** Whether mark {@code index} is a minimised pane's, drawn dimmed. */
    private boolean markDim(int index) {
        ControlBarRows rows = mRows;
        return rows != null && index >= 0 && index < rows.marks.size() && rows.marks.get(index).dim;
    }

    /** Where the carried window's mark stands in the rows now, or -1. */
    private int carriedIndex() {
        ControlBarRows rows = mRows;
        if (rows == null) return -1;
        for (int i = 0; i < rows.marks.size(); i++) if (rows.marks.get(i).target == mCarried) return i;
        return -1;
    }

    private void endCarry() {
        boolean was = mCarried >= 0;
        mCarried = -1L;
        mCarriedIndex = -1;
        mReorderAsked = -1;
        if (was) invalidate();
    }

    /** Mark {@code index}'s cell in view coordinates, whole pixels. */
    @NonNull
    Rect markCell(int index) {
        RectF cell = new RectF();
        stripCell(index - mPipFirst, cell);
        return viewCell(cell);
    }

    /** The cell of the button whose tap is {@code act}, in window px; false when the bar shows none. */
    boolean buttonInWindow(@NonNull com.termux.app.controlbar.dock.DockAct act, @NonNull Rect out) {
        for (int i = 0; i < mButtonItems.size() && i < mButtonCells.size(); i++) {
            com.termux.app.controlbar.dock.DockItem item = mButtonItems.get(i);
            if (!item.isBlock() && act.equals(item.button().tap()))
                return cellInWindow(viewCell(mButtonCells.get(i)), out);
        }
        ControlBarTool tool = ControlBarToolOrder.tool(act.value());
        Rect cell = tool == null ? null : toolCell(tool);
        return cell != null && cellInWindow(cell, out);
    }

    /** Where {@code block}'s item stands in the window; false when it is not on the Dock. */
    boolean itemInWindow(@NonNull com.termux.app.controlbar.dock.DockBlock block, @NonNull Rect out) {
        for (int i = 0; i < mStatusItems.count(); i++) {
            StatusItemCells.Cell cell = mStatusItems.get(i);
            if (cell.block == block) return cellInWindow(viewCell(cell.rect), out);
        }
        return false;
    }

    private boolean cellInWindow(@NonNull Rect cell, @NonNull Rect out) {
        int[] at = new int[2];
        getLocationInWindow(at);
        out.set(cell);
        out.offset(at[0], at[1]);
        return !out.isEmpty();
    }

    /** Tool {@code tool}'s cell in view coordinates, whole pixels; null when the bar does not show it. */
    @Nullable
    Rect toolCell(@NonNull ControlBarTool tool) {
        int index = mToolOrder.indexOf(tool);
        if (index < 0) return null;
        return viewCell(mToolCells.get(index));
    }

    /**
     * A tap on status item {@code item} at {@code (x, y)}: Now playing's buttons act and elsewhere
     * play or pause, and with its scrolling title it opens its card; a notification line opens its notification and elsewhere the notifications;
     * Text size steps the text; the Assistant's has buttons of its own; a reading opens its page of the popover. The clock does nothing.
     */
    private void tapItem(@NonNull StatusItemCells.Cell item, float x, float y) {
        com.termux.app.statusbar.TopPaneMediaState playing = mGlyphs == null ? null : mGlyphs.mediaState();
        ReadingKind kind = StatusItemCells.kindOf(item.block);
        if (item.block == com.termux.app.controlbar.dock.DockBlock.MEDIA && playing != null && !scrollsTitle(item)) {
            DockMediaActs.run(mReadingDrawer.mediaTargetAt(item.rect, item.widthDp, item.lines, x, y), playing);
        } else if (item.block == com.termux.app.controlbar.dock.DockBlock.NOTIFICATIONS) {
            mListener.onNotifications(mReadingDrawer.notesKeyAt(item.rect, item.widthDp, item.lines, x, y));
        } else if (item.block == com.termux.app.controlbar.dock.DockBlock.TEXT_SIZE) {
            mListener.onDockAct(this, com.termux.app.controlbar.dock.DockAct.action(TEXT_SIZE_ACTION), false);
        } else if (item.block == com.termux.app.controlbar.dock.DockBlock.MODEL) {
            mListener.onDockAct(this, com.termux.app.controlbar.dock.DockAct.action(MODEL_ACTION), false);
        } else if (item.block == com.termux.app.controlbar.dock.DockBlock.ASSISTANT) {
            mListener.onAssistant(this, mAssistantDrawer.tapAt(item.drawn, item.widthDp, item.lines, x, y), mAssistantDrawer.value());
        } else if (kind != null) {
            mListener.onReading(this, kind);
        }
    }

    /**
     * A hold on status item {@code item}: its page of the popover opens, but on Now playing with its
     * scrolling title, whose tap does that, it plays or pauses.
     */
    private void holdItem(@Nullable StatusItemCells.Cell item, @Nullable ReadingKind kind) {
        com.termux.app.statusbar.TopPaneMediaState playing = mGlyphs == null ? null : mGlyphs.mediaState();
        if (item != null && playing != null && scrollsTitle(item)) {
            DockMediaActs.run(DockMediaLayout.Target.ELSEWHERE, playing);
        } else {
            mListener.onReadingHeld(this, readingCell(), kind);
        }
    }

    /** Status item node {@code id}'s cell, or null once the items moved on. */
    @Nullable
    private StatusItemCells.Cell itemOfNode(int id) {
        int index = id - ITEM_BASE;
        return index >= 0 && index < mStatusItems.count() && index < NODE_SPAN ? mStatusItems.get(index) : null;
    }

    private static boolean isItemNode(int id) {
        return id >= ITEM_BASE && id < ITEM_BASE + NODE_SPAN;
    }

    /** Whether status item node {@code id} is a reading, whose hold opens the readings card. */
    private boolean itemHolds(int id) {
        StatusItemCells.Cell item = isItemNode(id) ? itemOfNode(id) : null;
        return item != null && StatusItemCells.kindOf(item.block) != null;
    }

    /** The status item last touched, in view coordinates and whole pixels: where its readings card stands. */
    @NonNull
    Rect readingCell() {
        int top = Math.round(contentTopPx());
        StatusItemCells.Cell item = mItemTouched;
        if (item != null) {
            return new Rect(Math.round(item.rect.left), Math.round(item.rect.top) + top,
                Math.round(item.rect.right), Math.round(item.rect.bottom) + top);
        }
        return new Rect();
    }

    /** Whether the badge stands for a Workspace, whose menu a hold opens (Home's has none yet). */
    /** Whether a tap on the badge opens Overview: on Home and on a Workspace alike. */
    private boolean badgeTappable() {
        return mRows != null && !mBadge.isEmpty() && (mOverviewTap || mReelOn);
    }

    private boolean badgeHoldable() {
        ControlBarRows rows = mRows;
        return rows != null && !rows.home && !mBadge.isEmpty();
    }

    /**
     * The App buttons placed changed: their icons are read once the placing is over (never inside
     * a layout pass). A rail, or no rows shown, wants none: what was held goes.
     */
    private void wantButtonArt() {
        if (!mButtonArt.want(mButtonItems, mArtBesideItems)) return;
        mMainHandler.removeCallbacks(mResolveButtonArt);
        // A picture is made in this very step, and shows what the store holds.
        if (com.termux.app.window.AtOnce.on()) com.termux.app.window.AtOnce.post(this, mResolveButtonArt);
        else mMainHandler.post(mResolveButtonArt);
    }

    private void resolveButtonArt() {
        mButtonArt.resolve();
    }

    @Override
    protected void onWindowVisibilityChanged(int visibility) {
        super.onWindowVisibilityChanged(visibility);
        // Icons given back on a trim while the launcher was away are read again on its return.
        if (visibility == VISIBLE) mButtonArt.shown();
        else mButtonArt.hidden();
    }

    @Override
    protected void onAttachedToWindow() {
        super.onAttachedToWindow();
        mSystemWatch.start();
        readSystemAsks();
        if (mTopSpot != null) mTopSpot.attached();
    }

    @Override
    public void onVisibilityAggregated(boolean visible) {
        super.onVisibilityAggregated(visible);
        mPlayer.setVisible(visible);
        if (mAssistantDrawer.setVisible(visible) | mAssistantSign.setVisible(visible)) invalidate();
        if (!visible) mCues.cancel();
    }

    @Override
    protected void onDetachedFromWindow() {
        if (mTopSpot != null) mTopSpot.detached();
        if (mArrivalAnimator != null) mArrivalAnimator.cancel();
        endArrival();
        landMorph();
        removeCallbacks(mHold);
        removeCallbacks(mPagesReturn);
        mPageScroll.follow();
        mRail.rest();
        removeCallbacks(mMediaTick);
        removeCallbacks(mAssistantTick);
        removeCallbacks(mNavSettle);
        mScreenFinger.release();
        mNavMotion.reset();
        mCues.cancel();
        mPlayer.release();
        mAssistantDrawer.release();
        mAssistantSign.release();
        mReadingDrawer.releaseCover();
        mReel.snap();
        cancelButton();
        if (mPinCarry.cancel() == com.termux.app.launcher.items.carry.Carry.Effect.FLY_BACK) {
            mListener.onPinnedAppCarryEnd(0f, 0f, true);
        }
        mPinCarry.ended();
        mPinCarry.streamEnded();
        endDrop();
        mSystemWatch.stop();
        if (mPressAnimator != null) mPressAnimator.cancel();
        stopPageAnimation();
        mPageLineLight.reset();
        // A turn's settle or dots fade ends with the view: nothing runs on a detached one.
        stopTurn();
        mPagePos = mAppPage;
        mPressIndex = -1;
        mPressScale = 1f;
        mPressTo = 1f;
        mClock.setRunning(false);
        super.onDetachedFromWindow();
    }

    /**
     * Battery saver, outline text or high contrast changed (the launcher's reading of the system's
     * ask for less transparency, as Home's widgets take it): reflections follow.
     */
    private void readSystemAsks() {
        BuiltinWidgetGlass.SystemAsks asks = BuiltinWidgetGlass.SystemAsks.current(getContext());
        boolean sheen = CapsuleLook.sheenWanted(asks.batterySaver, asks.outlineText, asks.highContrast);
        if (sheen != mKit.capsule.sheen()) {
            mKit.capsule.setSheen(sheen);
            invalidate();
        }
        boolean reflections = !(asks.batterySaver || asks.outlineText || asks.highContrast);
        if (reflections == mReflections) return;
        mReflections = reflections;
        mFrequent.setReflections(mPinnedLook.drawsReflection(reflections));
        mDeckDrawer.invalidateContent();
        invalidate();
    }

    /** Whether the capsules' sheen is drawn now, for tests. */
    boolean sheenShown() {
        return mKit.capsule.sheen();
    }

    /** Whether reflections are drawn now, for tests. */
    boolean reflectionsShown() {
        return mDeckShown && mPinnedLook.drawsReflection(mReflections);
    }

    // ---- an app carried over the deck (Trmx's dock) ------------------------------------------------

    /**
     * The deck as a place to put down an app carried in from Home or the drawer, and the place a
     * lifted pin moves along: {@link DeckDropModel} says where the icons stand and where it lands.
     */
    @NonNull
    ItemTarget deckTarget() {
        return mDeckTarget;
    }

    @NonNull private final ItemTarget mDeckTarget = new ItemTarget() {
        @NonNull @Override public ItemTargets.Kind kind() {
            return ItemTargets.Kind.DOCK;
        }

        private boolean accepts(@NonNull Payload p) {
            return deckTakes() && ItemTargets.takes(ItemTargets.Kind.DOCK, p);
        }

        @Override public boolean hover(@NonNull Payload p, float rawX, float rawY) {
            if (!ItemTargets.takes(ItemTargets.Kind.DOCK, p)) {
                deckLeave();
                return false;
            }
            return deckHover(rawX, rawY, !ItemTargets.armsMerge(ItemTargets.Kind.DOCK, p));
        }

        @Override public void leave() {
            deckLeave();
        }

        @Nullable @Override
        public ItemTarget.Landing landing(@NonNull Payload p, float rawX, float rawY) {
            if (mLiftSource >= 0 || !hover(p, rawX, rawY)) return null;
            int at = mDrop.release();
            int into = mDrop.mergeTarget();
            // The icons stand where the new pin leaves them: no slide back first.
            endDrop();
            if (into >= 0) {
                // Only a single app arms a pin; a folder never goes into a folder.
                return ItemTargets.armsMerge(ItemTargets.Kind.DOCK, p)
                    ? ItemTarget.Landing.merge(into) : null;
            }
            return at >= 0 ? ItemTarget.Landing.insert(at) : null;
        }

        @Nullable @Override public ItemTarget.Landing landingAt(@NonNull Payload p) {
            return accepts(p) ? ItemTarget.Landing.append() : null;
        }

        @NonNull @Override
        public ItemTarget.Dropped drop(@NonNull Payload p, @NonNull ItemTarget.Landing landing) {
            return mListener.onDeckDrop(p, landing);
        }
    };

    /** A pin lifted off the deck (or out of a dock folder) is carried at a point: the row parts. */
    boolean hoverLiftedApp(float rawX, float rawY) {
        return deckHover(rawX, rawY, false);
    }

    /** Whether the deck takes a carried app now: shown, on screen, and not being edited. */
    boolean deckTakes() {
        return !mStaged && mDeckShown && !mSearchShown && !mEditing && mDeck.perPage > 0 && getWidth() > 0
            && isShown();
    }

    /**
     * Whether ({@code rawX}, {@code rawY}) on screen is over the deck for a carried app: anywhere
     * not yet far enough above or below it to be Home's ({@link DockDropPolicy#carriedOverRow}).
     */
    boolean overDeck(float rawX, float rawY) {
        if (!deckTakes()) return false;
        getLocationOnScreen(mDropAt);
        float y = rawY - mDropAt[1] - contentTopPx();
        // The deck may share its row with keys or blocks: only its own span along the row takes the app.
        float x = rawX - mDropAt[0];
        if (x < mDeck.deckLeft || x > mDeck.deckRight) return false;
        return DockDropPolicy.carriedOverRow(y, mDeck.deckTop, mDeck.deckBottom, mKit.density);
    }

    /** Whether a pin lifted off the deck, now at ({@code rawX}, {@code rawY}), has left it for Home. */
    boolean handsOverToHome(float rawX, float rawY) {
        getLocationOnScreen(mDropAt);
        float top = mDropAt[1] + contentTopPx();
        float from = mDeck.deckTop;
        float to = mDeck.deckBottom;
        if (mFrequent.carrying()) {
            // A frequent app's own row is still the Dock, above the pins, below them or without them.
            from = mDeckShown ? Math.min(from, mFrequent.geometry.deckTop) : mFrequent.geometry.deckTop;
            to = mDeckShown ? Math.max(to, mFrequent.geometry.deckBottom) : mFrequent.geometry.deckBottom;
        }
        return DockDropPolicy.handsOverToHome(rawX, rawY, mDropAt[0], top + from,
            mDropAt[0] + getWidth(), top + to, mKit.density);
    }

    /**
     * The carried icon is at ({@code rawX}, {@code rawY}): the row parts under it. A carried
     * {@code folder} arms no pin, since a folder never goes into a folder.
     */
    private boolean deckHover(float rawX, float rawY, boolean folder) {
        // A frequent app still over its own place on their page has gone nowhere: let go there, it goes back.
        if (!overDeck(rawX, rawY) || onFrequentPage()
                && mFrequent.overCarried(rawX - mDropAt[0], rawY - mDropAt[1] - contentTopPx())) {
            deckLeave();
            return false;
        }
        // Beside the deck is still the deck: its end slot, and the end that turns the page.
        float x = Math.max(mDeck.deckLeft, Math.min(mDeck.deckRight - 1f, rawX - mDropAt[0]));
        if (!mDrop.active()) {
            turnToPins();
            if (mLiftSource < 0) {
                glideDeckCell(true);
                x = Math.max(mDeck.deckLeft, Math.min(mDeck.deckRight - 1f, rawX - mDropAt[0]));
            }
            mDrop.begin(mPinned.size(), mDeck.perPage, mAppPage, -1, folder ? null : mergeable(-1));
        }
        mDropOver = true;
        long now = android.os.SystemClock.uptimeMillis();
        float y = rawY - mDropAt[1] - contentTopPx();
        if (mDrop.hoverSlot(mDeck.slotAt(x, y), mDeck.slotRatioAt(x), now) || mPinsMoved) applyShifts(true);
        schedulePart(now);
        watchEdge(x);
        return true;
    }

    /** The carried app left the deck: the gap closes and the ends stop turning pages. */
    private void deckLeave() {
        removeCallbacks(mEdgeTurn);
        removeCallbacks(mPartTick);
        mEdgeDir = 0;
        mDropOver = false;
        if (!mDrop.active()) return;
        if (mLiftSource >= 0) {
            // A lifted pin's slot stays empty until the lift ends.
            mDrop.leave();
            applyShifts(true);
        } else {
            mDrop.end();
            glideDeckCell(false);
            applyShifts(true);
            turnBackFromPins();
        }
    }

    /** The pins came in front of the frequent apps' page for a carry over the deck. */
    private boolean mTurnedToPins;

    /** An app carried over the deck goes among the pins: from the frequent apps' page theirs comes in front. */
    private void turnToPins() {
        if (!onFrequentPage()) return;
        mTurnedToPins = true;
        mFrequentFront = false;
        if (mDeck.ownPages() > 0) setAppPage(mDeck.ownPages() - 1, true);
    }

    /** The app carried left the deck again: so does the page it brought in front. */
    private void turnBackFromPins() {
        if (!mTurnedToPins) return;
        mTurnedToPins = false;
        if (mDeck.extraPage && mAppPage == Math.max(0, mDeck.ownPages() - 1)) setAppPage(mDeck.pages - 1, true);
    }

    /**
     * Opens (or closes again) the extra cell a short deck spreads for an app carried in from
     * outside, so its gap has room; the cells are placed again, never per move.
     */
    void openDeckCell(boolean open) {
        if (mDeckOpenCell == open) return;
        mDeckOpenCell = open;
        if (!mDeckShown) return;
        place();
        invalidate();
    }

    /** The pins stand in other places than they are drawn at: the next {@link #applyShifts} slides them there. */
    private boolean mPinsMoved;

    /**
     * {@link #openDeckCell} under a carry: the pins keep the places they are drawn at, and slide from
     * there, along their row or to another one. A pin whose page changed stands at once.
     */
    private void glideDeckCell(boolean open) {
        float[] was = pinPlaces();
        int[] wasPage = pinPages();
        openDeckCell(open);
        float[] now = pinPlaces();
        int[] nowPage = pinPages();
        roomForShifts(nowPage.length);
        for (int i = 0; i < nowPage.length; i++) {
            if (wasPage[i] != nowPage[i]) continue;
            for (int at = 2 * i; at <= 2 * i + 1; at++) {
                mShift[at] += was[at] - now[at];
                if (was[at] != now[at]) mPinsMoved = true;
            }
        }
    }

    /** Pin {@code index} was lifted off the deck: its slot stays empty while it is carried. */
    void beginLift(int index) {
        if (!mDeckShown || index < 0 || index >= mPinned.size()) return;
        mLiftSource = index;
        mDrop.begin(mPinned.size(), mDeck.perPage, mAppPage, index, mergeable(index));
        applyShifts(false);
    }

    /**
     * The lifted pin was let go over the deck at ({@code rawX}, {@code rawY}): the index it takes
     * once it has left its own, or -1 when it stays where it was.
     */
    int releaseLifted(float rawX, float rawY) {
        if (mLiftSource < 0 || !deckHover(rawX, rawY, false)) return -1;
        return mDrop.release();
    }

    /**
     * Where the pin keyed {@code key} stands on the deck's page in front, on screen, the size the
     * deck draws its icon (a lifted pin flies back there): false when the deck is not up or the
     * pin is not on the page in front.
     */
    boolean pinPlaceOnScreen(@NonNull String key, @NonNull Rect out) {
        if (!mDeckShown) return false;
        for (int local = 0; local < mPinnedCells.size(); local++) {
            if (!key.equals(pinnedKey(mPinnedFirst + local))) continue;
            RectF cell = mPinnedCells.get(local);
            int size = com.termux.app.launcher.icon.AppDeckGeometry.diameterPx(mDeck.iconDensity(mKit.density));
            getLocationOnScreen(mPlaceAt);
            int left = Math.round(mPlaceAt[0] + cell.centerX() - size / 2f);
            int top = Math.round(mPlaceAt[1] + cell.centerY() - size / 2f);
            out.set(left, top, left + size, top + size);
            return true;
        }
        return false;
    }

    /**
     * The pin keyed {@code key} joined the carry held on Home ({@code picked}): its place shows
     * empty, by its node's alpha, until it leaves the carry or the stack lands elsewhere.
     */
    void setPinPicked(@NonNull String key, boolean picked) {
        boolean changed = picked ? mPickedPins.add(key) : mPickedPins.remove(key);
        if (!changed) return;
        syncPickedPins();
    }

    /** The deck's hidden-by-pick mask, from the picked keys and the pins as they stand. */
    private void syncPickedPins() {
        int n = mPinned.size();
        if (mPickedMask.length < n) mPickedMask = new boolean[n];
        java.util.Arrays.fill(mPickedMask, false);
        boolean any = false;
        if (!mPickedPins.isEmpty()) {
            for (int i = 0; i < n; i++) {
                String key = pinnedKey(i);
                if (key != null && mPickedPins.contains(key)) {
                    mPickedMask[i] = true;
                    any = true;
                }
            }
        }
        mDeckDrawer.setPicked(any ? mPickedMask : null, n);
        invalidate();
    }

    /** Whether pin {@code index} shows empty because it joined Home's carry, for tests. */
    boolean deckPicked(int index) {
        return index >= 0 && index < mPickedMask.length && mPickedMask[index];
    }

    /** The lift is over, however it ended: every icon stands in its own slot again, shown. */
    void endDeckCarry() {
        mLiftSource = -1;
        mCarriedOutOf = null;
        mFrequent.endCarry();
        endDrop();
    }

    private void endDrop() {
        removeCallbacks(mEdgeTurn);
        removeCallbacks(mPartTick);
        mEdgeDir = 0;
        mDropOver = false;
        mTurnedToPins = false;
        mDrop.end();
        openDeckCell(false);
        if (mShiftAnimator != null) mShiftAnimator.cancel();
        java.util.Arrays.fill(mShift, 0f);
        java.util.Arrays.fill(mShiftTo, 0f);
        mDeckDrawer.setCarry(null, 0, -1);
        invalidate();
    }

    /** Whether each pin takes the app carried (pin {@code lifted}, or -1 from outside) as a folder; reused. */
    @NonNull
    private boolean[] mergeable(int lifted) {
        int n = mPinned.size();
        if (mMergeable.length < n) mMergeable = new boolean[n];
        // A folder carried takes no folder; an app may go into any other pin (the store says no
        // to a folder that is full or holds it already).
        boolean app = lifted < 0 || mPinned.get(lifted).folderId == null;
        for (int i = 0; i < n; i++) {
            mMergeable[i] = app && i != lifted && (mCarriedOutOf == null || !mCarriedOutOf.equals(pinnedKey(i)));
        }
        return mMergeable;
    }

    /** The folder tile the carried app came out of, by its key: it makes room like any slot, and takes nothing. */
    @Nullable private String mCarriedOutOf;

    /** An app of folder {@code folderId} is being carried out of it, until {@link #endDeckCarry}. */
    void carryOutOf(@NonNull String folderId) {
        mCarriedOutOf = DeckPins.folderKey(folderId);
    }

    @NonNull private boolean[] mMergeable = new boolean[0];

    /**
     * The pin a lifted one was let go into as a folder by the last {@link #releaseLifted}, or -1.
     */
    int liftedMergeTarget() {
        return mDrop.mergeTarget();
    }

    /** The key of the pin at {@code index} ({@link PinnedApp#key}), or null. */
    @Nullable
    String pinnedKey(int index) {
        return index >= 0 && index < mPinned.size() ? mPinned.get(index).key() : null;
    }

    /** The bar's drawn top in the view, px: the outline's top, above every row and chip. */
    int drawnTopPx() {
        ControlBarMorph.outline(mAnchorOutline, getWidth(), getHeight(), outlineHeightPx());
        return Math.round(mAnchorOutline[1]);
    }

    private final float[] mAnchorOutline = new float[4];

    /**
     * The bar on screen as it is drawn now, shrunk with edit mode's miniature where that holds it;
     * null while it does not show.
     */
    @Nullable
    Rect drawnOnScreen() {
        if (!isShown() || getAlpha() == 0f || getWidth() <= 0 || getHeight() <= 0) return null;
        int[] at = new int[2];
        getLocationOnScreen(at);
        float scale = 1f;
        for (android.view.ViewParent up = getParent(); up instanceof View; up = up.getParent()) {
            scale *= ((View) up).getScaleY();
        }
        return new Rect(at[0], at[1] + Math.round(drawnTopPx() * scale),
            at[0] + Math.round(getWidth() * scale), at[1] + Math.round(getHeight() * scale));
    }

    /** Whether a finger at ({@code rawX}, {@code rawY}) on screen is on the bar as it is drawn now. */
    boolean isUnder(float rawX, float rawY) {
        if (!isShown() || getWidth() <= 0 || getHeight() <= 0) return false;
        getLocationOnScreen(mDropAt);
        float x = rawX - mDropAt[0];
        float y = rawY - mDropAt[1];
        return x >= 0f && x < getWidth() && y >= drawnTopPx() && y < getHeight();
    }

    /** Pin {@code index}'s cell in the bar, as a hold reports it; false when it is not on screen. */
    boolean pinnedCell(int index, @NonNull Rect out) {
        int local = index - mPinnedFirst;
        if (local < 0 || local >= mPinnedCells.size()) return false;
        heldRect(mPinnedCells.get(local), out);
        return true;
    }

    /** A pin's cell as a hold reports it: the icon's square (the cell's height), centred in a wide cell. */
    private void heldRect(@NonNull RectF cell, @NonNull Rect out) {
        int top = Math.round(contentTopPx());
        float half = Math.min(cell.width(), cell.height()) / 2f;
        out.set(Math.round(cell.centerX() - half), Math.round(cell.top) + top,
            Math.round(cell.centerX() + half), Math.round(cell.bottom) + top);
    }

    /** The dock folder the pin at {@code index} opens, or null for an app. */
    @Nullable
    String pinnedFolderId(int index) {
        return index >= 0 && index < mPinned.size() ? mPinned.get(index).folderId : null;
    }

    /** The carried pin's catalogue entry at {@code index}, or null. */
    @Nullable
    LauncherAppEntry pinnedEntry(int index) {
        return index >= 0 && index < mPinned.size() ? mPinned.get(index).entry : null;
    }

    /** Lifted pin {@code index}'s picture: its deck art, or its plain icon while the art renders. */
    @Nullable
    private Drawable liftPicture(int index) {
        return DeckDrawer.picture(getResources(), mPinned.get(index), mArtFeed.art(index), inkColour());
    }

    /**
     * The fingers while a lifted pin is carried (ADR 0015 §5's carry rule): a
     * second finger's swipe turns the deck's page when it lifts, by the plain swipe's rule
     * ({@link AppDeckLayout#settlePage}), and the carry goes on over the new page; the carrying
     * finger lifting first lets the pin go there. True when the event was this, and is done.
     */
    private boolean carryPointers(@NonNull MotionEvent event) {
        int action = event.getActionMasked();
        if (action == MotionEvent.ACTION_POINTER_DOWN) {
            int index = event.getActionIndex();
            int id = event.getPointerId(index);
            int was = mPinCarry.secondFinger();
            mPinCarry.pointerDown(id);
            if (was < 0 && mPinCarry.secondFinger() == id) {
                mTurnDownX = event.getX(index);
                mTurnDownTime = event.getEventTime();
            }
            return true;
        }
        if (action == MotionEvent.ACTION_MOVE) {
            mPinCarry.move(true, true);
            int index = event.findPointerIndex(mPinCarry.carrier());
            if (index >= 0) {
                mListener.onPinnedAppCarry(rawXOf(event, index), rawYOf(event, index));
            }
            return true;
        }
        if (action != MotionEvent.ACTION_POINTER_UP) return false;
        int index = event.getActionIndex();
        int id = event.getPointerId(index);
        if (id == mPinCarry.secondFinger()) {
            int page = AppDeckLayout.settlePage(mAppPage, event.getX(index) - mTurnDownX,
                mDeck.pageWidth(), event.getEventTime() - mTurnDownTime, mTouchSlop, Math.max(1, mDeck.ownPages()));
            if (mPinCarry.pointerUp(id, false, false, false, page != mAppPage)
                    == com.termux.app.launcher.items.carry.Carry.Effect.TURN) {
                turnCarriedTo(page);
            }
        } else if (id == mPinCarry.carrier()) {
            // The carrying finger lifted first: the pin goes where it is, the rest is swallowed.
            mPinCarry.release(com.termux.app.launcher.items.carry.Carry.Release.NOWHERE, true);
            mPinCarry.ended();
            mListener.onPinnedAppCarryEnd(rawXOf(event, index), rawYOf(event, index), false);
        }
        return true;
    }

    /** A second finger turned the deck to {@code page} under a carried pin. */
    private void turnCarriedTo(int page) {
        setAppPage(page, true);
        if (mDrop.active()) {
            mDrop.turnTo(mAppPage);
            applyShifts(false);
        }
        // A turn at the deck's end needs a full rest there again.
        removeCallbacks(mEdgeTurn);
        mEdgeDir = 0;
        com.termux.app.haptics.Haptics.tick(this, HapticFeedbackConstants.CLOCK_TICK);
    }

    /** Pointer {@code index}'s place on screen ({@code getRawX(int)} is API 29). */
    private static float rawXOf(@NonNull MotionEvent event, int index) {
        return event.getX(index) + (event.getRawX() - event.getX());
    }

    private static float rawYOf(@NonNull MotionEvent event, int index) {
        return event.getY(index) + (event.getRawY() - event.getY());
    }

    /** The held pin's finger moved: past the lift distance it lifts the pin, then carries it. */
    private void pinHeldMove(@NonNull MotionEvent event, float x, float y) {
        if (mPinCarry.lifted()) {
            mPinCarry.move(true, true);
            mListener.onPinnedAppCarry(event.getRawX(), event.getRawY());
            return;
        }
        int distance = com.termux.app.launcher.widget.HomeIconLift.liftDistancePx(mTouchSlop);
        boolean past = com.termux.app.launcher.widget.HomeIconLift.pastLiftDistance(x - mFinger.x,
            y - mFinger.y, distance);
        if (mPinCarry.move(true, past) != com.termux.app.launcher.items.carry.Carry.Effect.LIFT) {
            return;
        }
        if (mFinger.on(DockFinger.On.FREQUENT)) {
            liftFrequent(event, x, y);
            return;
        }
        int local = mFinger.heldApp - mPinnedFirst;
        Drawable picture = local >= 0 && local < mPinnedCells.size() && mFinger.heldApp < mPinned.size()
            ? liftPicture(mFinger.heldApp) : null;
        if (picture == null) {
            mPinCarry.liftFailed();
            return;
        }
        RectF cell = mPinnedCells.get(local);
        int size = com.termux.app.launcher.icon.AppDeckGeometry.diameterPx(mDeck.iconDensity(mKit.density));
        // The picture leaves from where the icon stands: its corner, from the finger.
        float dx = cell.centerX() - size / 2f - x;
        float dy = cell.centerY() - size / 2f - y;
        pressOut();
        if (getParent() != null) getParent().requestDisallowInterceptTouchEvent(true);
        if (!mListener.onPinnedAppLift(mFinger.heldApp, picture, size, dx, dy, event.getRawX(),
                event.getRawY())) {
            mPinCarry.liftFailed();
        }
    }

    /** The held frequent app's finger went past the lift distance: a copy of it is carried. */
    private void liftFrequent(@NonNull MotionEvent event, float x, float y) {
        PinnedApp app = mFrequent.app(mFinger.heldApp);
        // A new ranking under the finger may have put another app there: that one is not carried.
        Drawable picture = app == null || mFinger.frequent == null
            || !java.util.Objects.equals(app.key(), mFinger.frequent.key()) ? null : mFrequent.picture(mFinger.heldApp);
        if (picture == null) {
            mPinCarry.liftFailed();
            return;
        }
        RectF cell = mFrequent.cells.get(mFinger.heldApp);
        int size = mFrequent.iconPx();
        pressOut();
        if (getParent() != null) getParent().requestDisallowInterceptTouchEvent(true);
        if (!mListener.onFrequentAppLift(mFinger.heldApp, picture, size, cell.centerX() - size / 2f - x,
                cell.centerY() - size / 2f - y, event.getRawX(), event.getRawY())) {
            mPinCarry.liftFailed();
        }
    }

    /** Frequent app {@code index} is carried: its place stays empty until {@link #endDeckCarry}. */
    void beginFrequentLift(int index) {
        mFrequent.carry(index);
        invalidate();
    }

    /** The catalogue entry of frequent app {@code index}, or null. */
    @Nullable
    LauncherAppEntry frequentEntry(int index) {
        PinnedApp app = mFrequent.app(index);
        return app == null ? null : app.entry;
    }

    /** Where the carried frequent app came from, on screen: it flies back there. */
    boolean frequentPlaceOnScreen(@NonNull Rect out) {
        if (!mFrequent.carriedPlace(out)) return false;
        getLocationOnScreen(mDropAt);
        out.offset(mDropAt[0], mDropAt[1] + Math.round(contentTopPx()));
        return true;
    }

    /** Room for {@code pins} shifts, two numbers a pin: across, and down to another row of a tall deck. */
    private void roomForShifts(int pins) {
        if (mShift.length >= 2 * pins) return;
        mShift = java.util.Arrays.copyOf(mShift, 2 * pins);
        mShiftFrom = java.util.Arrays.copyOf(mShiftFrom, 2 * pins);
        mShiftTo = java.util.Arrays.copyOf(mShiftTo, 2 * pins);
    }

    /** Each pin's place around the gap, sliding there ({@link DockReorderPolicy#SLIDE_MS}) or at once. */
    private void applyShifts(boolean animate) {
        int n = mPinned.size();
        roomForShifts(n);
        boolean moved = mPinsMoved;
        mPinsMoved = false;
        for (int i = 0; i < n; i++) {
            int by = mDrop.shift(i);
            int slot = mDeck.slotOf(i);
            float across = mDeck.shiftAcross(slot, by);
            float down = mDeck.shiftDown(slot, by);
            if (across != mShiftTo[2 * i] || down != mShiftTo[2 * i + 1]) moved = true;
            mShiftTo[2 * i] = across;
            mShiftTo[2 * i + 1] = down;
        }
        mDeckDrawer.setCarry(mShift, n, mDrop.active() ? mLiftSource : -1);
        if (moved && animate && !ReducedMotion.isEnabled(getContext())
                && ValueAnimator.areAnimatorsEnabled()) {
            System.arraycopy(mShift, 0, mShiftFrom, 0, 2 * n);
            ValueAnimator animator = mShiftAnimator;
            if (animator == null) {
                animator = ValueAnimator.ofFloat(0f, 1f);
                animator.setDuration(com.termux.app.launcher.items.carry.DockReorderPolicy.SLIDE_MS);
                animator.setInterpolator(mEase);
                animator.addUpdateListener(a -> {
                    float f = (float) a.getAnimatedValue();
                    int count = Math.min(2 * mPinned.size(), mShift.length);
                    for (int i = 0; i < count; i++) {
                        mShift[i] = mShiftFrom[i] + (mShiftTo[i] - mShiftFrom[i]) * f;
                    }
                    invalidate();
                });
                mShiftAnimator = animator;
            }
            animator.cancel();
            animator.start();
        } else if (moved) {
            if (mShiftAnimator != null) mShiftAnimator.cancel();
            System.arraycopy(mShiftTo, 0, mShift, 0, 2 * n);
        }
        invalidate();
    }

    /** A parting fell due: the icons part. */
    private void partTick() {
        long now = android.os.SystemClock.uptimeMillis();
        if (mDrop.tick(now)) applyShifts(true);
        schedulePart(now);
    }

    private void schedulePart(long now) {
        removeCallbacks(mPartTick);
        long due = mDrop.nextDueMs();
        if (due >= 0L) postDelayed(mPartTick, Math.max(0L, due - now));
    }

    /** A carried app resting in the band at either end of the deck turns its page after a pause. */
    private void watchEdge(float x) {
        mEdgeX = x;
        int dir = mDrop.edgeDirection(x, mDeck.deckLeft, mDeck.deckRight,
            dp((float) DockDropPolicy.EDGE_BAND_DP));
        if (dir == mEdgeDir) return;
        mEdgeDir = dir;
        removeCallbacks(mEdgeTurn);
        if (dir != 0) postDelayed(mEdgeTurn, DockDropPolicy.EDGE_HOLD_MS);
    }

    /**
     * The rest at the deck's end lasted: the next page slides in, and the one after follows after
     * the same pause while the app stays there.
     */
    private void turnCarriedPage() {
        int dir = mDrop.edgeDirection(mEdgeX, mDeck.deckLeft, mDeck.deckRight,
            dp((float) DockDropPolicy.EDGE_BAND_DP));
        mEdgeDir = dir;
        if (dir == 0 || !mDropOver) return;
        setAppPage(mAppPage + dir, true);
        mDrop.turnTo(mAppPage);
        applyShifts(false);
        com.termux.app.haptics.Haptics.tick(this, HapticFeedbackConstants.CLOCK_TICK);
        postDelayed(mEdgeTurn, DockDropPolicy.EDGE_HOLD_MS);
    }

    /** Pin {@code index}'s shift around the gap now, in px, for tests. */
    float deckShift(int index) {
        return index >= 0 && 2 * index < mShift.length ? mShift[2 * index] : 0f;
    }

    /** Pin {@code index}'s icon centre as drawn now, across then down, for tests. */
    @androidx.annotation.VisibleForTesting
    @NonNull
    float[] pinDrawnAt(int index) {
        float[] at = pinPlaces();
        roomForShifts(mPinned.size());
        return new float[] {at[2 * index] + mShift[2 * index], at[2 * index + 1] + mShift[2 * index + 1]};
    }

    /** Whether pin {@code index} is hidden in its slot (it is lifted), for tests. */
    boolean deckHidden(int index) {
        return mDrop.active() && index == mLiftSource;
    }

    // ---- the App deck's pages and press ----------------------------------------------------------

    /** A home press: the deck goes back to its first app page (any other way back keeps it). */
    public void resetAppPage() {
        setAppPage(0, isShown());
        if (mRunPage != 0) {
            mRunPage = 0;
            place();
            invalidate();
        }
    }

    /** The run's next-apps cell: the next page of pins, back to the first after the last. */
    private void nextRunPage() {
        showRunPage(RunPages.next(mRunPage, mRunPages));
    }

    private void showRunPage(int page) {
        if (page == mRunPage) return;
        mRunPage = page;
        place();
        invalidate();
    }

    /** The app page in front, for tests. */
    int appPage() {
        return mAppPage;
    }

    /** How many app pages the deck has; 1 when it is not shown. */
    int appPageCount() {
        return mDeckShown ? mDeck.pages : 1;
    }

    /** Where the deck stands, for tests. */
    @NonNull
    AppDeckLayout.Geometry deckGeometry() {
        return mDeck;
    }

    boolean deckShown() {
        return mDeckShown;
    }

    /** How much of the page line's light shows now, for tests. */
    @androidx.annotation.VisibleForTesting
    float pageLineLevel() {
        return mPageLineLight.level();
    }

    /** The pressed app's scale now, for tests. */
    float pressScale() {
        return mPressScale;
    }

    /** Brings app page {@code page} in front: settling over the swipe's time, or at once. */
    void setAppPage(int page, boolean animate) {
        // Every swipe on the deck ends here, a cancelled one too.
        mPageLineLight.release();
        if (!mDeckShown) {
            mAppPage = Math.max(0, page);
            mPagePos = mAppPage;
            mFrequentFront = false;
            return;
        }
        int target = Math.max(0, Math.min(mDeck.pages - 1, page));
        mFrequentFront = mDeck.extraPage && target == mDeck.pages - 1;
        boolean changed = target != mAppPage;
        mAppPage = target;
        if (changed && animate) {
            mPageLineLight.hold();
            mPageLineLight.release();
        }
        placeVisiblePinned();
        mAccess.invalidateRoot();
        if (!animate || ReducedMotion.isEnabled(getContext()) || mPagePos == target) {
            stopPageAnimation();
            mPagePos = target;
            invalidate();
        } else {
            ValueAnimator animator = pageAnimator();
            animator.cancel();
            mPageFrom = mPagePos;
            animator.start();
        }
        if (changed) mAccess.sendEventForVirtualView(DECK_NODE, AccessibilityEvent.TYPE_VIEW_SCROLLED);
    }

    private void startPaging(float x) {
        stopPageAnimation();
        mPagePos = mAppPage;
        mPageLineLight.hold();
        mPageStartX = x;
        if (getParent() != null) getParent().requestDisallowInterceptTouchEvent(true);
    }

    private void trackPages(float x) {
        mPagePos = AppDeckLayout.dragPosition(mAppPage, x - mPageStartX, mDeck.pageWidth(), mDeck.pages);
        navLeanPages(mPagePos - mAppPage, mAppPage, mDeck.pages);
        invalidate();
    }

    /** Whether the deck's page is settling toward {@link #mAppPage}. */
    boolean pageSettling() {
        return mPageAnimator != null && mPageAnimator.isRunning();
    }

    private void stopPageAnimation() {
        if (mPageAnimator != null) mPageAnimator.cancel();
    }

    @NonNull
    private ValueAnimator pageAnimator() {
        ValueAnimator animator = mPageAnimator;
        if (animator != null) return animator;
        animator = ValueAnimator.ofFloat(0f, 1f);
        animator.setDuration(AppDeckLayout.PAGE_SETTLE_MS);
        animator.setInterpolator(mPageEase);
        // The fraction, not the boxed value: a frame allocates nothing. It settles on the page in
        // front as it is each frame, so a page that moved under it (capacity) is where it lands.
        animator.addUpdateListener(a -> {
            mPagePos = mPageFrom + (mAppPage - mPageFrom) * a.getAnimatedFraction();
            if (a.getAnimatedFraction() >= 1f) endFrequentPage();
            invalidate();
        });
        mPageAnimator = animator;
        return animator;
    }

    /** App {@code app} (of the pins, or of the {@code frequent} apps) is pressed: it sinks to the press scale, its reflection with it. */
    private void pressIn(int app, boolean frequent) {
        if (mPressAnimator != null) mPressAnimator.cancel();
        mPressIndex = app;
        mPressFrequent = frequent;
        mPressScale = 1f;
        animatePress(AppDeckLayout.PRESS_SCALE, AppDeckLayout.PRESS_IN_MS);
    }

    /** The finger left the pressed app: it comes back, once. */
    private void pressOut() {
        if (mPressIndex < 0 || mPressTo == 1f) return;
        animatePress(1f, AppDeckLayout.PRESS_OUT_MS);
    }

    private void animatePress(float to, long durationMs) {
        mPressTo = to;
        if (ReducedMotion.isEnabled(getContext()) || !isAttachedToWindow()) {
            if (mPressAnimator != null) mPressAnimator.cancel();
            mPressScale = to;
            if (to == 1f) mPressIndex = -1;
            invalidate();
            return;
        }
        ValueAnimator animator = mPressAnimator;
        if (animator == null) {
            animator = ValueAnimator.ofFloat(0f, 1f);
            animator.setInterpolator(mEase);
            animator.addUpdateListener(a -> {
                mPressScale = mPressFrom + (mPressTo - mPressFrom) * a.getAnimatedFraction();
                invalidate();
            });
            animator.addListener(new AnimatorListenerAdapter() {
                private boolean mCancelled;

                @Override public void onAnimationStart(Animator a) {
                    mCancelled = false;
                }

                @Override public void onAnimationCancel(Animator a) {
                    mCancelled = true;
                }

                @Override public void onAnimationEnd(Animator a) {
                    if (!mCancelled && mPressTo == 1f) {
                        mPressIndex = -1;
                        mPressScale = 1f;
                        invalidate();
                    }
                }
            });
            mPressAnimator = animator;
        }
        animator.cancel();
        mPressFrom = mPressScale;
        animator.setDuration(durationMs);
        animator.start();
    }

    /** Asks for the notification bead in the accent when the deck has a dot to wear it. */
    private void askBead() {
        if (mDotPackages.isEmpty()) return;
        for (PinnedApp app : mPinned) {
            if (app.entry != null && NotificationDots.shows(true, app.packageName, mDotPackages)) {
                mArtFeed.askBead(mKit.keptAccent());
                return;
            }
        }
    }

    // ---- accessibility ---------------------------------------------------------------------------

    @Override
    protected boolean dispatchHoverEvent(@NonNull MotionEvent event) {
        if (mStaged) return super.dispatchHoverEvent(event);
        return mAccess.dispatchHoverEvent(event) || super.dispatchHoverEvent(event);
    }

    /** Virtual ids: a mark's index, then the tools from {@link #TOOL_BASE}, the apps from {@link #APP_BASE} and the badge. */
    static final int TOOL_BASE = 1000;
    static final int APP_BASE = 2000;
    /** The place badge on a Workspace, whose long click opens its menu. */
    static final int BADGE_NODE = 4000;
    /** Home's App deck with more than one app page: "App page 1 of 3", scrolled forward and back. */
    static final int DECK_NODE = 5000;
    /**
     * A mark's pane menu rows as a screen reader's custom actions (#425): action ids from here,
     * one per row, clear of the framework's own action ids.
     */
    static final int MARK_ACTION_BASE = 0x01000000;
    static final int MARK_ACTION_MAX = 256;
    /** The run's next-apps cell, read as "More apps" and tapped to turn to them. */
    static final int RUN_MORE_NODE = 6000;
    /** Another Workspace's number in the Workspaces capsule, from this id on. */
    static final int WORKSPACE_BASE = 7000;
    /** The capsule's "..." cell for Workspaces that did not fit: the Switcher's tap. */
    static final int WORKSPACES_MORE_NODE = 6001;
    /** The Assistant's icon before a Workspace's window marks. */
    static final int ASSISTANT_NODE = 6002;
    /** How many ids each of those bases spans. */
    static final int NODE_SPAN = 1000;
    /** A status item (a reading, the clock, Now playing...), from this id on, in placed order. */
    static final int ITEM_BASE = 8000;
    /** A button of the Assistant's widget, which is one of those items: this id and which {@link DockAssistant.Tap} it is. */
    static final int ASSISTANT_BASE = 8500;
    /** A Dock button of the button rows (ADR 0051), from this id on, in placed order. */
    static final int BUTTON_BASE = 9000;
    /** An app of the Frequent apps item, from this id on, in its places' order. */
    static final int FREQUENT_BASE = 10000;
    /**
     * A pin's moves as a screen reader's custom actions: Move left, Move right, Move to Home and
     * Remove from dock, from here ({@link Listener#onPinAction}'s actions added to it).
     */
    static final int PIN_ACTION_BASE = MARK_ACTION_BASE + MARK_ACTION_MAX;
    /** A mark's moves a drag makes ({@link Listener#markMoves}), one action id each from here. */
    static final int MOVE_ACTION_BASE = MARK_ACTION_BASE + 2 * MARK_ACTION_MAX;
    static final int MOVE_ACTION_MAX = 64;
    /** A Dock button's second key (its swipe up) as a screen reader's custom action. */
    static final int SECOND_KEY_ACTION = MOVE_ACTION_BASE + MOVE_ACTION_MAX;

    /** The place the badge names, as it is spoken: "Home", the Workspace's name or "Workspace N". */
    @NonNull
    String placeSpoken(@NonNull android.content.Context context) {
        ControlBarRows rows = mRows;
        if (rows == null || rows.home) return context.getString(R.string.workspace_list_home);
        int shown = rows.shownNumber();
        // The reel says where the Workspace stands among those there are; the Display says its name.
        if (mReelOn && shown > 0) {
            int last = shown;
            for (ControlBarFront.Workspace workspace : rows.workspaces) last = Math.max(last, workspace.shown);
            return context.getString(R.string.control_bar_reel_workspace, shown, last);
        }
        if (rows.placeName != null && !rows.placeName.trim().isEmpty()) return rows.placeName;
        return context.getString(R.string.workspace_list_unnamed, shown);
    }

    /** A window pip's cell along the strip, square across its band ({@link WindowPips#cellPx}). */
    private float pipCell() {
        return WindowPips.cellPx(mStripBandTo - mStripBandFrom, mKit.density);
    }

    @NonNull private final Paint.FontMetrics mMarksMoreMetrics = new Paint.FontMetrics();

    /** The "+n" after a Dock item's window marks, in the pips' idle ink. */
    private void drawMarksMore(@NonNull Canvas canvas) {
        Paint text = mKit.text;
        Paint.Align align = text.getTextAlign();
        float size = text.getTextSize();
        int colour = text.getColor();
        text.setTextAlign(Paint.Align.CENTER);
        text.setTextSize(mKit.sp(BarType.READING_SP) * 0.9f);
        text.setColor(androidx.core.graphics.ColorUtils.setAlphaComponent(mKit.ink,
            Math.round(255f * PageSegments.IDLE_INK)));
        text.getFontMetrics(mMarksMoreMetrics);
        canvas.drawText(mMarksMoreLabel, mMarksMore.centerX(),
            mMarksMore.centerY() - (mMarksMoreMetrics.ascent + mMarksMoreMetrics.descent) / 2f, text);
        text.setTextAlign(align);
        text.setTextSize(size);
        text.setColor(colour);
        if (PaneMarkLook.draws(mMarksMoreState)) {
            float side = Math.min(mMarksMore.width(), mMarksMore.height());
            float half = Math.max(0f, side / 2f - dp(PageSegments.TRACK_PAD_DP));
            mMarksMoreDisc.set(mMarksMore.centerX() - half, mMarksMore.centerY() - half,
                mMarksMore.centerX() + half, mMarksMore.centerY() + half);
            mPips.drawStateMark(canvas, mMarksMoreState, mMarksMoreDisc,
                WindowPips.scale(side, side, mKit.density));
        }
    }

    /** Mark {@code strip}'s index in the rows: a strip index plus the first pip shown; NONE stays. */
    private int markOfStrip(int strip) {
        return strip < 0 ? strip : strip + mPipFirst;
    }

    /** Whether mark {@code index}'s pip shows. */
    private boolean pipShown(int index) {
        return index >= mPipFirst && index < mPipFirst + mStrip.count();
    }

    /** How far along the strip ({@code x}, {@code y}) is from its start: x along a row, y down the rail. */
    private float alongStrip(float x, float y) {
        return (mStripRail ? y : x) - mStripStart + stripScrollPx();
    }

    /** Whether ({@code x}, {@code y}) is on what shows of the strip: its band, and its room where it scrolls. */
    private boolean onStrip(float x, float y) {
        float along = (mStripRail ? y : x) - mStripStart;
        return inStripBand(x, y) && along >= 0f && along <= stripShownPx();
    }

    /** Whether ({@code x}, {@code y}) is in the strip's band across its line. */
    private boolean inStripBand(float x, float y) {
        float across = mStripRail ? x : y;
        return across >= mStripBandFrom && across <= mStripBandTo;
    }

    /** Mark {@code index}'s cell in view coordinates: its span along the strip, the band across it. */
    private void stripCell(int index, @NonNull RectF out) {
        float from = mStripStart - stripScrollPx();
        float a = from + mStrip.cellStart(index);
        float b = from + mStrip.cellEnd(index);
        if (mStripRail) out.set(mStripBandFrom, a, mStripBandTo, b);
        else out.set(a, mStripBandFrom, b, mStripBandTo);
    }

    /** The virtual node under {@code (x, y)}, or {@link ExploreByTouchHelper#INVALID_ID}. */
    int virtualViewAt(float x, float y) {
        if (mCapsule.ellipsisAt(x, y)) return WORKSPACES_MORE_NODE;
        for (int i = 0; i < mCapsule.cells.size(); i++) {
            if (mCapsule.cells.get(i).contains(x, y)) return WORKSPACE_BASE + i;
        }
        if (mStrip.count() > 0 && onStrip(x, y)) {
            int mark = markOfStrip(mStrip.indexAt(alongStrip(x, y)));
            if (mark >= 0) return mark;
        }
        if (mAssistantMark.contains(x, y)) return ASSISTANT_NODE;
        // The capsule's own node: what is left of it once its pips and numbers have answered.
        if ((badgeHoldable() || badgeTappable()) && mBadge.contains(x, y)) return BADGE_NODE;
        if (!mStaged) {
            for (int i = 0; i < mStatusItems.count() && i < NODE_SPAN; i++) {
                StatusItemCells.Cell cell = mStatusItems.get(i);
                if (!cell.rect.contains(x, y)) continue;
                if (cell.block == com.termux.app.controlbar.dock.DockBlock.ASSISTANT) {
                    DockAssistant.Tap tap = mAssistantDrawer.tapAt(cell.drawn, cell.widthDp, cell.lines, x, y);
                    if (assistantTaps().contains(tap)) return ASSISTANT_BASE + tap.ordinal();
                }
                return ITEM_BASE + i;
            }
        }
        int button = hit(mButtonCells, x, y);
        if (button >= 0 && button < NODE_SPAN) return BUTTON_BASE + button;
        int tool = hit(mToolCells, x, y);
        if (tool >= 0) return TOOL_BASE + tool;
        int app = hit(mPinnedCells, x, y);
        if (app >= 0) return APP_BASE + app;
        int frequent = hit(mFrequent.cells, x, y);
        if (frequent >= 0) return FREQUENT_BASE + frequent;
        if (!mRunMore.isEmpty() && mRunMore.contains(x, y)) return RUN_MORE_NODE;
        if (deckNodeShown() && x >= mDeck.deckLeft && x <= mDeck.deckRight && y >= mDeck.deckTop
            && y <= mDeck.deckBottom) return DECK_NODE;
        return ExploreByTouchHelper.INVALID_ID;
    }

    private static boolean isButtonNode(int id) {
        return id >= BUTTON_BASE && id < BUTTON_BASE + NODE_SPAN;
    }

    /** Dock button {@code index} as it is spoken: its legend, a tool by its name, an app by its name. */
    @Nullable
    private CharSequence buttonLabel(int index) {
        if (index < 0 || index >= mButtonItems.size()) return null;
        com.termux.app.controlbar.dock.DockItem item = mButtonItems.get(index);
        if (item.isBlock()) return null;
        com.termux.app.controlbar.dock.DockButton button = item.button();
        int waiting = mButtonDrawer.waits(button);
        if (waiting > 0) return getResources().getQuantityString(R.plurals.assistant_chats_button_asks, waiting, waiting);
        if (button.label() != null && !button.label().isEmpty()) return button.label();
        com.termux.app.controlbar.dock.DockAct tap = button.tap();
        if (tap.kind() == com.termux.app.controlbar.dock.DockAct.Kind.TEXT_FIELD) {
            return getContext().getString(R.string.dock_button_text_field);
        }
        return nameOf(tap);
    }

    /** The icon of the app {@code act} opens ({@link DockButtonArt#elsewhere}). */
    @Nullable
    android.graphics.drawable.Drawable appIcon(@NonNull com.termux.app.controlbar.dock.DockAct act, @NonNull Runnable loaded) {
        return mButtonArt.elsewhere(act, loaded);
    }

    /** What {@code act} is called, in a hint and aloud: an app by its own name, a key in words. */
    @NonNull
    CharSequence nameOf(@NonNull com.termux.app.controlbar.dock.DockAct act) {
        if (act.kind() == com.termux.app.controlbar.dock.DockAct.Kind.APP) {
            CharSequence name = mButtonArt.label(act);
            if (name != null && name.length() > 0) return name;
        }
        if (act.kind() == com.termux.app.controlbar.dock.DockAct.Kind.KEY) {
            return DockHintText.keyWords(getContext(), act.value());
        }
        if (act.kind() == com.termux.app.controlbar.dock.DockAct.Kind.KEYS) {
            StringBuilder out = new StringBuilder();
            for (String part : act.parts()) {
                if (out.length() > 0) out.append(", ");
                out.append(DockHintText.keyWords(getContext(), part));
            }
            return out;
        }
        return spokenAct(act);
    }

    /** What {@code act} is called aloud: an action by its name, "Action" when it has none, else its legend. */
    @NonNull
    private CharSequence spokenAct(@NonNull com.termux.app.controlbar.dock.DockAct act) {
        ControlBarTool tool = DockButtonLook.toolOf(act);
        if (tool != null && act.kind() == com.termux.app.controlbar.dock.DockAct.Kind.ACTION) {
            return getContext().getString(toolLabel(tool));
        }
        if (act.kind() == com.termux.app.controlbar.dock.DockAct.Kind.ACTION) {
            String name = DockActionFace.name(getContext(), act.value());
            return name != null ? name : getContext().getString(R.string.dock_button_action);
        }
        return DockButtonLook.legend(act);
    }

    /** Tool {@code index} as the Dock button that runs it. */
    @NonNull
    private com.termux.app.controlbar.dock.DockButton toolButton(int index) {
        return com.termux.app.controlbar.dock.DockButton.of(
            com.termux.app.controlbar.dock.DockAct.action(ControlBarToolOrder.id(mToolOrder.get(index))));
    }

    /** Gives {@code node} the hint as its hold. */
    private void addHint(@NonNull AccessibilityNodeInfoCompat node) {
        if (!mHints) return;
        node.setLongClickable(true);
        node.addAction(new AccessibilityNodeInfoCompat.AccessibilityActionCompat(
            AccessibilityNodeInfoCompat.ACTION_LONG_CLICK, getContext().getString(R.string.dock_hint_see)));
    }

    /** Whether {@code action} on node {@code id} asks for its hint. */
    private boolean asksHint(int id, int action) {
        if (!mHints || action != AccessibilityNodeInfoCompat.ACTION_LONG_CLICK) return false;
        com.termux.app.controlbar.dock.DockButton button = buttonOf(id);
        return button != null && DockHold.of(button) == DockHold.EXPLAINS;
    }

    private boolean isToolNode(int id) {
        return id >= TOOL_BASE && id - TOOL_BASE < mToolCells.size() && id - TOOL_BASE < mToolOrder.size();
    }

    /** The Dock button or tool that node {@code id} stands for; null for any other node. */
    @Nullable
    private com.termux.app.controlbar.dock.DockButton buttonOf(int id) {
        if (isToolNode(id)) return toolButton(id - TOOL_BASE);
        int index = id - BUTTON_BASE;
        if (index < 0 || index >= mButtonItems.size() || mButtonItems.get(index).isBlock()) return null;
        return mButtonItems.get(index).button();
    }

    /** A screen reader asked what node {@code id} does: its hint, and the reader back on it afterwards. */
    private boolean askHint(int id) {
        com.termux.app.controlbar.dock.DockButton button = buttonOf(id);
        if (button == null) return false;
        RectF cell = isToolNode(id) ? mToolCells.get(id - TOOL_BASE) : mButtonCells.get(id - BUTTON_BASE);
        return mListener.onHintAsked(this, button, viewCell(cell), () -> {
            // Another layout may have come meanwhile, with another button here.
            com.termux.app.controlbar.dock.DockButton now = buttonOf(id);
            if (now == null || !now.tap().equals(button.tap())) return;
            mAccess.getAccessibilityNodeProvider(this)
                .performAction(id, AccessibilityNodeInfoCompat.ACTION_ACCESSIBILITY_FOCUS, null);
        });
    }

    /** Dock button {@code index}'s node: a click, its second key, what its hold does, a modifier's state. */
    @SuppressWarnings("deprecation")
    private void populateButton(int index, @NonNull AccessibilityNodeInfoCompat node) {
        if (index < 0 || index >= mButtonItems.size()) return;
        com.termux.app.controlbar.dock.DockButton button = mButtonItems.get(index).button();
        boolean dimmed = DockButtonLook.dimmed(button, mKeyTarget);
        node.setEnabled(!dimmed);
        DockHold hold = DockHold.of(button);
        if (hold == DockHold.NONE) return;
        if (hold == DockHold.EXPLAINS) addHint(node);
        if (dimmed) return;
        node.setClickable(true);
        node.addAction(AccessibilityNodeInfoCompat.ACTION_CLICK);
        com.termux.app.controlbar.dock.DockAct up = button.up();
        if (up != null) {
            node.addAction(new AccessibilityNodeInfoCompat.AccessibilityActionCompat(SECOND_KEY_ACTION,
                getContext().getString(R.string.dock_button_second_key, nameOf(up))));
        }
        Boolean on = mCues.on(button.tap());
        if (on != null) {
            node.setSelected(on);
            node.setStateDescription(getContext().getString(on ? R.string.dock_editor_on : R.string.dock_editor_off));
        }
        int mod = DockButtonLook.modifierIndex(button);
        if (mod >= 0) {
            node.setLongClickable(true);
            node.addAction(new AccessibilityNodeInfoCompat.AccessibilityActionCompat(
                AccessibilityNodeInfoCompat.ACTION_LONG_CLICK, getContext().getString(R.string.dock_button_lock)));
            DockButtonLook.State state = mod < mModifierLooks.length ? mModifierLooks[mod] : null;
            node.setStateDescription(getContext().getString(state == DockButtonLook.State.LOCKED
                ? com.termux.shared.R.string.a11y_special_key_latched_on
                : state == DockButtonLook.State.ARMED ? com.termux.shared.R.string.a11y_special_key_on
                : com.termux.shared.R.string.a11y_special_key_off));
        }
    }

    /**
     * A screen reader's act on Dock button {@code index}: its tap, its second key, or a modifier's
     * lock (a hold). A dimmed button does nothing. False when there was nothing to do.
     */
    private boolean performButton(int index, boolean second, boolean hold) {
        if (index < 0 || index >= mButtonItems.size()) return false;
        com.termux.app.controlbar.dock.DockItem item = mButtonItems.get(index);
        if (item.isBlock() || DockButtonLook.dimmed(item.button(), mKeyTarget)) return false;
        com.termux.app.controlbar.dock.DockButton button = item.button();
        DockHold kind = DockHold.of(button);
        if (kind == DockHold.NONE || (hold && kind != DockHold.LOCKS)) return false;
        com.termux.app.controlbar.dock.DockAct act = second ? button.up() : button.tap();
        if (act == null) return false;
        // A finger's hold lets go of a modifier already kept on; this one is called Lock.
        if (hold) mListener.onDockLock(this, act);
        else mListener.onDockAct(this, act, false);
        return true;
    }

    /** What a node is spoken as; null for an id with no node. */
    @Nullable
    CharSequence labelOf(int id) {
        if (isButtonNode(id)) return buttonLabel(id - BUTTON_BASE);
        ControlBarRows rows = mRows;
        if (rows == null) return null;
        Context context = getContext();
        // The badge is read as the place it names; its click and hold say what they do.
        if (id == BADGE_NODE) return badgeHoldable() || badgeTappable() ? placeSpoken(context) : null;
        if (id == DECK_NODE) {
            if (!deckNodeShown()) return null;
            return getResources().getQuantityString(R.plurals.control_bar_app_page, mDeck.pages,
                mAppPage + 1, mDeck.pages);
        }
        if (id == RUN_MORE_NODE) {
            return mRunMore.isEmpty() ? null : context.getString(R.string.control_bar_more_apps);
        }
        if (id == ASSISTANT_NODE) {
            return mAssistantMark.isEmpty() ? null : mAssistantDrawer.value().spokenOn(context, context.getString(R.string.control_bar_assistant_page));
        }
        if (id == WORKSPACES_MORE_NODE) {
            return mCapsule.hiddenNumbers <= 0 ? null : context.getResources().getQuantityString(
                R.plurals.control_bar_workspaces_hidden, mCapsule.hiddenNumbers, mCapsule.hiddenNumbers);
        }
        if (id >= WORKSPACE_BASE && id < WORKSPACE_BASE + NODE_SPAN) {
            int index = id - WORKSPACE_BASE;
            if (index >= mCapsule.cells.size()) return null;
            String name = context.getString(R.string.workspace_list_unnamed, mCapsule.shownOf(index));
            com.termux.app.terminal.WindowStateMark state = mCapsule.stateOf(index);
            if (state == com.termux.app.terminal.WindowStateMark.NONE) return name;
            return context.getString(R.string.window_state_spoken, name, context.getString(
                state == com.termux.app.terminal.WindowStateMark.FINISHED
                    ? R.string.window_state_finished : R.string.window_state_attention));
        }
        DockAssistant.Tap tap = assistantTapOf(id);
        if (tap != null) return mAssistantDrawer.nameOf(tap);
        if (isItemNode(id)) {
            StatusItemCells.Cell item = itemOfNode(id);
            if (item == null) return null;
            if (item.block == com.termux.app.controlbar.dock.DockBlock.MODEL) return mModelDrawer.model().spoken(context);
            if (item.block == com.termux.app.controlbar.dock.DockBlock.ASSISTANT) return mAssistantDrawer.value().spoken(context);
            String clock = item.block == com.termux.app.controlbar.dock.DockBlock.CLOCK ? mClock.text() : "";
            return StatusItemSpeech.of(context, item.block, mGlyphs, clock, mDotPackages.size());
        }
        if (id >= FREQUENT_BASE) {
            PinnedApp app = mFrequent.app(id - FREQUENT_BASE);
            return app == null ? null : context.getString(R.string.control_bar_most_used_app, app.label);
        }
        if (id >= APP_BASE) {
            int index = id - APP_BASE;
            if (index >= mPinnedCells.size()) return null;
            PinnedApp app = mPinned.get(mPinnedFirst + index);
            return app.label;
        }
        if (id >= TOOL_BASE) {
            int index = id - TOOL_BASE;
            return index < mToolOrder.size() ? context.getString(toolLabel(mToolOrder.get(index))) : null;
        }
        if (!pipShown(id) || id >= rows.marks.size()) return null;
        ControlBarRows.Mark mark = rows.marks.get(id);
        if (mark.isAssistant()) return mAssistantDrawer.value().spokenOn(context, context.getString(R.string.control_bar_assistant_page));
        if (mark.kind == null) {
            return context.getString(R.string.control_bar_home_page, (int) mark.target + 1, rows.homePageMarks());
        }
        String name = mark.name != null && !mark.name.isEmpty() ? mark.name : context.getString(kindLabel(mark.kind));
        String label = context.getString(mark.lit ? R.string.control_bar_window_focused : R.string.control_bar_window,
            name, id + 1, rows.marks.size());
        if (mark.state == com.termux.app.terminal.WindowStateMark.NONE) return label;
        return context.getString(R.string.window_state_spoken, label, context.getString(
            mark.state == com.termux.app.terminal.WindowStateMark.FINISHED
                ? R.string.window_state_finished : R.string.window_state_attention));
    }

    /** Runs node {@code id}'s tap; false for an id with no node. */
    boolean clickVirtualView(int id) {
        boolean opensOverview = id == BADGE_NODE || id == WORKSPACES_MORE_NODE;
        if (labelOf(id) == null || (opensOverview && !mOverviewTap) || id == DECK_NODE) return false;
        // The Workspace chip's tap: Overview, up for a choice.
        if (id == BADGE_NODE || id == WORKSPACES_MORE_NODE) {
            mListener.onOverviewAsked();
            return true;
        }
        if (id == ASSISTANT_NODE) {
            mListener.onAssistantMark();
            return true;
        }
        if (id >= WORKSPACE_BASE && id < WORKSPACE_BASE + NODE_SPAN) {
            mListener.onWorkspace(mCapsule.numberOf(id - WORKSPACE_BASE));
            return true;
        }
        if (isButtonNode(id)) return performButton(id - BUTTON_BASE, false, false);
        DockAssistant.Tap tap = assistantTapOf(id);
        if (tap != null) {
            mItemTouched = assistantCell();
            mListener.onAssistant(this, tap, mAssistantDrawer.value());
            return true;
        }
        if (isItemNode(id)) {
            StatusItemCells.Cell item = itemOfNode(id);
            if (item == null) return false;
            // The item's own tap, aimed at no part of it: Now playing plays or pauses, the
            // notifications open as a list, a reading's card stands at the item.
            mItemTouched = item;
            com.termux.app.statusbar.TopPaneMediaState playing = mGlyphs == null ? null : mGlyphs.mediaState();
            if (item.block == com.termux.app.controlbar.dock.DockBlock.MEDIA && playing != null && !scrollsTitle(item)) {
                DockMediaActs.run(DockMediaLayout.Target.ELSEWHERE, playing);
            } else if (item.block == com.termux.app.controlbar.dock.DockBlock.NOTIFICATIONS) {
                mListener.onNotifications(null);
            } else if (item.block == com.termux.app.controlbar.dock.DockBlock.ASSISTANT) {
                mListener.onAssistant(this, mAssistantDrawer.main(item.drawn, item.widthDp, item.lines), mAssistantDrawer.value());
            } else {
                tapItem(item, item.rect.centerX(), item.rect.centerY());
            }
            return true;
        }
        if (id >= FREQUENT_BASE) {
            LauncherAppEntry entry = frequentEntry(id - FREQUENT_BASE);
            if (entry == null) return false;
            mListener.onFrequentApp(entry);
            return true;
        }
        if (id == RUN_MORE_NODE) nextRunPage();
        else if (id >= APP_BASE) {
            if (mSearchShown) mListener.onSearchResult(mPinnedFirst + id - APP_BASE);
            else mListener.onPinnedApp(this, mPinnedFirst + id - APP_BASE);
        }
        else if (id >= TOOL_BASE) {
            mListener.onTool(this, mToolOrder.get(id - TOOL_BASE));
        }
        else mListener.onMark(id);
        return true;
    }

    @Nullable
    private RectF boundsOf(int id) {
        if (isButtonNode(id)) return id - BUTTON_BASE < mButtonCells.size() ? mButtonCells.get(id - BUTTON_BASE) : null;
        DockAssistant.Tap tap = assistantTapOf(id);
        if (tap != null) return mAssistantDrawer.rectOf(tap);
        if (isItemNode(id)) {
            StatusItemCells.Cell item = itemOfNode(id);
            return item == null ? null : item.rect;
        }
        if (id == BADGE_NODE) return badgeHoldable() || badgeTappable() ? mBadge : null;
        if (id == DECK_NODE) {
            return deckNodeShown() ? new RectF(mDeck.deckLeft, mDeck.deckTop, mDeck.deckRight,
                mDeck.deckBottom) : null;
        }
        if (id == RUN_MORE_NODE) return mRunMore.isEmpty() ? null : mRunMore;
        if (id == WORKSPACES_MORE_NODE) return mCapsule.hiddenNumbers > 0 ? mCapsule.ellipsis : null;
        if (id == ASSISTANT_NODE) return mAssistantMark.isEmpty() ? null : mAssistantMark;
        if (id >= WORKSPACE_BASE && id < WORKSPACE_BASE + NODE_SPAN) {
            int index = id - WORKSPACE_BASE;
            return index < mCapsule.cells.size() ? mCapsule.cells.get(index) : null;
        }
        if (id >= FREQUENT_BASE) {
            return id - FREQUENT_BASE < mFrequent.cells.size() ? mFrequent.cells.get(id - FREQUENT_BASE) : null;
        }
        if (id >= APP_BASE) return id - APP_BASE < mPinnedCells.size() ? mPinnedCells.get(id - APP_BASE) : null;
        if (id >= TOOL_BASE) return id - TOOL_BASE < mToolCells.size() ? mToolCells.get(id - TOOL_BASE) : null;
        if (!pipShown(id)) return null;
        RectF cell = new RectF();
        stripCell(id - mPipFirst, cell);
        if (!mPageScroll.scrolls()) return cell;
        // A number scrolled out of view answers at the end it is past; reaching it brings it in.
        float least = dp(PageSegments.TRACK_PAD_DP);
        float end = mStripStart + stripShownPx();
        if (mStripRail) {
            cell.top = Math.max(mStripStart, Math.min(end - least, cell.top));
            cell.bottom = Math.min(end, Math.max(mStripStart + least, cell.bottom));
        } else {
            cell.left = Math.max(mStripStart, Math.min(end - least, cell.left));
            cell.right = Math.min(end, Math.max(mStripStart + least, cell.right));
        }
        return cell;
    }

    static int toolLabel(@NonNull ControlBarTool tool) {
        switch (tool) {
            case DRAWER: return R.string.control_bar_tool_drawer;
            case KEYBOARD: return R.string.control_bar_tool_keyboard;
            case SPLIT: return R.string.control_bar_tool_split;
            case NEW_TERMINAL: return R.string.control_bar_tool_new_terminal;
            case WINDOW_MENU: return R.string.control_bar_tool_window_menu;
            case MOUSE_MODE: return R.string.control_bar_tool_mouse_mode;
            case NAVIGATION: return R.string.control_bar_tool_navigation;
            case SEARCH: return R.string.control_bar_tool_search;
            case PINNED_APPS:
            default: return R.string.control_bar_description;
        }
    }

    private static int kindLabel(@NonNull PaneKind kind) {
        switch (kind) {
            case LINUX_APP: return R.string.control_bar_kind_linux_app;
            case DISPLAY: return R.string.control_bar_kind_display;
            case ASSISTANT: return R.string.control_bar_kind_assistant;
            case SHELL:
            default: return R.string.control_bar_kind_terminal;
        }
    }

    /** Node {@code id} as a screen reader reads it, for tests. */
    void populateMarkNodeForTest(int id, @NonNull AccessibilityNodeInfoCompat node) {
        mAccess.onPopulateNodeForVirtualView(id, node);
    }

    /** Runs {@code action} on node {@code id} as a screen reader would, for tests. */
    boolean performMarkActionForTest(int id, int action) {
        return mAccess.onPerformActionForVirtualView(id, action, null);
    }

    /** The marks, tools and pinned apps as nodes TalkBack can reach and tap. */
    private final class Access extends ExploreByTouchHelper {
        Access() {
            super(ControlBarView.this);
        }

        @Override
        protected int getVirtualViewAt(float x, float y) {
            if (mStaged) return INVALID_ID;
            return virtualViewAt(x, y - contentTopPx());
        }

        @Override
        protected void getVisibleVirtualViews(List<Integer> ids) {
            // Staged for the Dock editor: its overlay stands over the bar, which has no nodes.
            if (mStaged) return;
            if (!mAssistantMark.isEmpty()) ids.add(ASSISTANT_NODE);
            for (int i = 0; i < mStrip.count(); i++) ids.add(mPipFirst + i);
            for (int i = 0; i < mCapsule.cells.size(); i++) ids.add(WORKSPACE_BASE + i);
            if (mCapsule.hiddenNumbers > 0) ids.add(WORKSPACES_MORE_NODE);
            for (int i = 0; i < mToolCells.size(); i++) ids.add(TOOL_BASE + i);
            for (int i = 0; i < mPinnedCells.size(); i++) ids.add(APP_BASE + i);
            for (int i = 0; i < mFrequent.cells.size(); i++) ids.add(FREQUENT_BASE + i);
            for (int i = 0; i < mButtonItems.size() && i < NODE_SPAN; i++) ids.add(BUTTON_BASE + i);
            for (int i = 0; i < mStatusItems.count() && i < NODE_SPAN; i++) ids.add(ITEM_BASE + i);
            for (DockAssistant.Tap each : assistantTaps()) ids.add(ASSISTANT_BASE + each.ordinal());
            if (!mRunMore.isEmpty()) ids.add(RUN_MORE_NODE);
            if (deckNodeShown()) ids.add(DECK_NODE);
            if ((badgeHoldable() || badgeTappable())) ids.add(BADGE_NODE);
        }

        @Override
        protected void onPopulateEventForVirtualView(int id, @NonNull AccessibilityEvent event) {
            int type = event.getEventType();
            if (type == AccessibilityEvent.TYPE_VIEW_ACCESSIBILITY_FOCUSED) {
                onPageNumberRead(id, true);
                RectF read = boundsOf(id);
                if (read != null) mRail.show(read.top, read.bottom);
            }
            else if (type == AccessibilityEvent.TYPE_VIEW_ACCESSIBILITY_FOCUS_CLEARED) onPageNumberRead(id, false);
        }

        @Override
        @SuppressWarnings("deprecation")
        protected void onPopulateNodeForVirtualView(int id, @NonNull AccessibilityNodeInfoCompat node) {
            CharSequence label = labelOf(id);
            RectF bounds = boundsOf(id);
            node.setContentDescription(label != null ? label : "");
            Rect rect = new Rect();
            if (bounds != null) bounds.round(rect);
            rect.offset(0, Math.round(contentTopPx()));
            if (mRail.scrolls()) {
                // What is scrolled out of view answers at the end it is past; reaching it brings it in.
                int least = Math.round(dp(SIDE_PAD_DP));
                rect.top = Math.max(0, Math.min(getHeight() - least, rect.top));
                rect.bottom = Math.min(getHeight(), Math.max(least, rect.bottom));
            }
            node.setBoundsInParent(rect);
            if (label == null) return;
            if (id == BADGE_NODE) {
                if (badgeHoldable()) {
                    node.setLongClickable(true);
                    node.addAction(new AccessibilityNodeInfoCompat.AccessibilityActionCompat(
                        AccessibilityNodeInfoCompat.ACTION_LONG_CLICK,
                        getContext().getString(R.string.control_bar_workspace_menu)));
                }
                if (badgeTappable() && mOverviewTap) {
                    node.setClickable(true);
                    node.addAction(new AccessibilityNodeInfoCompat.AccessibilityActionCompat(
                        AccessibilityNodeInfoCompat.ACTION_CLICK,
                        getContext().getString(R.string.tool_overview_toggle)));
                }
                // The steps through the places: the place above
                // (back) and below (forward), each only where there is one.
                boolean up = mListener.canStepPlace(-1);
                boolean down = mListener.canStepPlace(1);
                if (up || down) node.setScrollable(true);
                boolean sideways = mListener.placesSideways();
                if (up) node.addAction(new AccessibilityNodeInfoCompat.AccessibilityActionCompat(
                    AccessibilityNodeInfoCompat.ACTION_SCROLL_BACKWARD,
                    getContext().getString(sideways ? R.string.control_bar_place_previous
                        : R.string.control_bar_place_above)));
                if (down) node.addAction(new AccessibilityNodeInfoCompat.AccessibilityActionCompat(
                    AccessibilityNodeInfoCompat.ACTION_SCROLL_FORWARD,
                    getContext().getString(sideways ? R.string.control_bar_place_next
                        : R.string.control_bar_place_below)));
                return;
            }
            if (isButtonNode(id)) {
                populateButton(id - BUTTON_BASE, node);
                return;
            }
            if (id == DECK_NODE) {
                // Display only: no tap, but TalkBack can still change app pages.
                node.setScrollable(true);
                if (mAppPage > 0) node.addAction(AccessibilityNodeInfoCompat.ACTION_SCROLL_BACKWARD);
                if (mAppPage < mDeck.pages - 1) {
                    node.addAction(AccessibilityNodeInfoCompat.ACTION_SCROLL_FORWARD);
                }
                return;
            }
            node.setClickable(true);
            node.addAction(AccessibilityNodeInfoCompat.ACTION_CLICK);
            if (itemHolds(id)) {
                // A reading's hold opens the card of every reading; a scrolling title's plays or pauses.
                node.setLongClickable(true);
                StatusItemCells.Cell item = itemOfNode(id);
                com.termux.app.statusbar.TopPaneMediaState playing = mGlyphs == null ? null : mGlyphs.mediaState();
                if (item != null && playing != null && scrollsTitle(item)) {
                    node.addAction(new AccessibilityNodeInfoCompat.AccessibilityActionCompat(
                        AccessibilityNodeInfoCompat.ACTION_LONG_CLICK, getContext().getString(
                            playing.playing ? R.string.launcher_media_pause : R.string.launcher_media_play)));
                } else {
                    node.addAction(AccessibilityNodeInfoCompat.ACTION_LONG_CLICK);
                }
            }
            if (id >= FREQUENT_BASE) {
                // The hold's menu pins it, which is what a drag onto the pins does.
                node.setLongClickable(true);
                node.addAction(new AccessibilityNodeInfoCompat.AccessibilityActionCompat(
                    AccessibilityNodeInfoCompat.ACTION_LONG_CLICK,
                    getContext().getString(R.string.dock_frequent_menu)));
                return;
            }
            int pin = pinOfNode(id);
            if (pin >= 0 && pin < mPinned.size()) {
                // The moves a drag makes, for a screen reader.
                Context context = getContext();
                if (pin > 0) addPinAction(node, Listener.PIN_MOVE_LEFT, context.getString(R.string.deck_pin_move_left));
                if (pin < mPinned.size() - 1) {
                    addPinAction(node, Listener.PIN_MOVE_RIGHT, context.getString(R.string.deck_pin_move_right));
                }
                if (mPinned.get(pin).folderId != null || mPinned.get(pin).entry != null) {
                    addPinAction(node, Listener.PIN_MOVE_HOME, context.getString(R.string.deck_pin_move_home));
                }
                addPinAction(node, Listener.PIN_REMOVE, context.getString(R.string.deck_pin_remove));
                if (mListener.pinPickable(pin)) {
                    addPinAction(node, Listener.PIN_ADD_TO_MOVING,
                        context.getString(R.string.home_multi_pick_add));
                }
            }
            if (pin >= 0 && pin < mPinned.size() && !mSearchShown) {
                // The hold's menu, a folder's or an app's.
                node.setLongClickable(true);
                node.addAction(mPinned.get(pin).folderId != null
                    ? AccessibilityNodeInfoCompat.AccessibilityActionCompat.ACTION_LONG_CLICK
                    : new AccessibilityNodeInfoCompat.AccessibilityActionCompat(
                        AccessibilityNodeInfoCompat.ACTION_LONG_CLICK,
                        getContext().getString(R.string.dock_frequent_menu)));
            }
            if (isToolNode(id)) {
                node.setSelected(mLitTools.contains(mToolOrder.get(id - TOOL_BASE)));
                addHint(node);
            }
            ControlBarRows rows = mRows;
            if (id < TOOL_BASE && rows != null && id < rows.marks.size()) {
                node.setSelected(rows.marks.get(id).lit);
                if (!rows.home) {
                    // The hold opens the pane's menu; each of its rows is an action of its own.
                    node.setLongClickable(true);
                    node.addAction(new AccessibilityNodeInfoCompat.AccessibilityActionCompat(
                        AccessibilityNodeInfoCompat.ACTION_LONG_CLICK,
                        getContext().getString(R.string.control_bar_tool_window_menu)));
                    List<PaneMenu.Row> actions = mListener.markActions(id);
                    for (int i = 0; i < actions.size(); i++) {
                        node.addAction(new AccessibilityNodeInfoCompat.AccessibilityActionCompat(
                            MARK_ACTION_BASE + i, PaneMenuView.label(getContext(), actions.get(i), true)));
                    }
                    // The moves a drag makes, for a screen reader or Switch Access.
                    List<com.termux.app.tiling.desktop.PaneMove> moves = mListener.markMoves(id);
                    for (int i = 0; i < moves.size() && i < MOVE_ACTION_MAX; i++) {
                        node.addAction(new AccessibilityNodeInfoCompat.AccessibilityActionCompat(
                            MOVE_ACTION_BASE + i, moves.get(i).label(getResources())));
                    }
                }
            }
        }

        @Override
        protected boolean onPerformActionForVirtualView(int id, int action, @Nullable Bundle arguments) {
            // The reader went on past an open card to something else on the Dock.
            mListener.onHintLeft();
            if (asksHint(id, action)) {
                boolean shown = askHint(id);
                if (shown) sendEventForVirtualView(id, AccessibilityEvent.TYPE_VIEW_LONG_CLICKED);
                return shown;
            }
            if (isButtonNode(id)
                    && (action == SECOND_KEY_ACTION || action == AccessibilityNodeInfoCompat.ACTION_LONG_CLICK)) {
                boolean done = performButton(id - BUTTON_BASE, action == SECOND_KEY_ACTION,
                    action == AccessibilityNodeInfoCompat.ACTION_LONG_CLICK);
                if (done) sendEventForVirtualView(id, AccessibilityEvent.TYPE_VIEW_CLICKED);
                return done;
            }
            if (id >= FREQUENT_BASE && action == AccessibilityNodeInfoCompat.ACTION_LONG_CLICK) {
                LauncherAppEntry entry = frequentEntry(id - FREQUENT_BASE);
                if (entry == null) return false;
                Rect held = new Rect();
                heldRect(mFrequent.cells.get(id - FREQUENT_BASE), held);
                mListener.onFrequentAppHeld(ControlBarView.this, entry, held);
                sendEventForVirtualView(id, AccessibilityEvent.TYPE_VIEW_LONG_CLICKED);
                return true;
            }
            if (id == BADGE_NODE && action == AccessibilityNodeInfoCompat.ACTION_LONG_CLICK && badgeHoldable()) {
                mListener.onPlaceHeld(ControlBarView.this);
                sendEventForVirtualView(id, AccessibilityEvent.TYPE_VIEW_LONG_CLICKED);
                return true;
            }
            if (action == AccessibilityNodeInfoCompat.ACTION_LONG_CLICK && itemHolds(id)) {
                StatusItemCells.Cell item = itemOfNode(id);
                mItemTouched = item;
                holdItem(item, StatusItemCells.kindOf(item.block));
                sendEventForVirtualView(id, AccessibilityEvent.TYPE_VIEW_LONG_CLICKED);
                return true;
            }
            if (id == DECK_NODE && deckNodeShown()
                    && (action == AccessibilityNodeInfoCompat.ACTION_SCROLL_FORWARD
                    || action == AccessibilityNodeInfoCompat.ACTION_SCROLL_BACKWARD)) {
                int step = action == AccessibilityNodeInfoCompat.ACTION_SCROLL_FORWARD ? 1 : -1;
                int page = mAppPage + step;
                if (page < 0 || page >= mDeck.pages) return false;
                setAppPage(page, true);
                return true;
            }
            ControlBarRows rows = mRows;
            boolean mark = id >= 0 && id < TOOL_BASE && rows != null && !rows.home && pipShown(id);
            if (mark && action == AccessibilityNodeInfoCompat.ACTION_LONG_CLICK) {
                mListener.onMarkHeld(ControlBarView.this, id, markCell(id));
                sendEventForVirtualView(id, AccessibilityEvent.TYPE_VIEW_LONG_CLICKED);
                return true;
            }
            int pin = pinOfNode(id);
            if (pin >= 0 && pin < mPinned.size() && !mSearchShown
                    && action == AccessibilityNodeInfoCompat.ACTION_LONG_CLICK) {
                Rect held = new Rect();
                heldRect(mPinnedCells.get(id - APP_BASE), held);
                mListener.onPinnedAppHeld(ControlBarView.this, pin, held);
                sendEventForVirtualView(id, AccessibilityEvent.TYPE_VIEW_LONG_CLICKED);
                return true;
            }
            if (pin >= 0 && action >= PIN_ACTION_BASE
                    && action <= PIN_ACTION_BASE + Listener.PIN_ADD_TO_MOVING) {
                return mListener.onPinAction(pin, action - PIN_ACTION_BASE);
            }
            if (mark && action >= MARK_ACTION_BASE && action < MARK_ACTION_BASE + MARK_ACTION_MAX) {
                List<PaneMenu.Row> actions = mListener.markActions(id);
                int index = action - MARK_ACTION_BASE;
                if (index >= actions.size()) return false;
                PaneMenu.Row row = actions.get(index);
                // Read before it runs: the row speaks of the pane as it stood.
                String done = mListener.markActionDone(id, row);
                mListener.onMarkAction(id, row);
                if (done != null) announce(done);
                return true;
            }
            if (mark && action >= MOVE_ACTION_BASE && action < MOVE_ACTION_BASE + MOVE_ACTION_MAX) {
                List<com.termux.app.tiling.desktop.PaneMove> moves = mListener.markMoves(id);
                int index = action - MOVE_ACTION_BASE;
                if (index >= moves.size() || !mListener.onMarkMove(id, moves.get(index))) return false;
                announce(moves.get(index).done(getResources()));
                return true;
            }
            if (id == BADGE_NODE && (action == AccessibilityNodeInfoCompat.ACTION_SCROLL_FORWARD
                    || action == AccessibilityNodeInfoCompat.ACTION_SCROLL_BACKWARD)) {
                int step = action == AccessibilityNodeInfoCompat.ACTION_SCROLL_FORWARD ? 1 : -1;
                if (!mListener.canStepPlace(step)) return false;
                String landed = mListener.onStepPlace(step);
                if (landed == null) return false;
                announce(landed);
                return true;
            }
            if (action != AccessibilityNodeInfoCompat.ACTION_CLICK) return false;
            boolean done = clickVirtualView(id);
            if (done) sendEventForVirtualView(id, AccessibilityEvent.TYPE_VIEW_CLICKED);
            return done;
        }
    }

    /** Says {@code text} to a screen reader: what an action did. */
    @SuppressWarnings("deprecation")
    private void announce(@NonNull CharSequence text) {
        announceForAccessibility(text);
    }

    /** The pin node {@code id} stands for, or -1 for a node that is no pin. */
    private int pinOfNode(int id) {
        if (id < APP_BASE || id >= BADGE_NODE) return -1;
        int local = id - APP_BASE;
        int pin = mPinnedFirst + local;
        return local < mPinnedCells.size() && pin < mPinned.size() ? pin : -1;
    }

    private static void addPinAction(@NonNull AccessibilityNodeInfoCompat node, int action,
                                     @NonNull CharSequence label) {
        node.addAction(new AccessibilityNodeInfoCompat.AccessibilityActionCompat(
            PIN_ACTION_BASE + action, label));
    }

    /** Runs a screen reader's action on node {@code id}, for tests. */
    boolean performNodeActionForTest(int id, int action) {
        return mAccess.onPerformActionForVirtualView(id, action, null);
    }

    /** Whether the deck is a node of its own: shown, with more than one app page to scroll. */
    private boolean deckNodeShown() {
        return mDeckShown && mDeck.pages > 1;
    }

    /** Whether ({@code x}, {@code y}) is on the pins' run: from the first pin's start to the last pin's end. */
    private boolean onPinsRun(float x, float y) {
        if (mPinnedCells.isEmpty()) return false;
        float left = Float.MAX_VALUE, right = -Float.MAX_VALUE, top = Float.MAX_VALUE, bottom = -Float.MAX_VALUE;
        for (int i = 0; i < mPinnedCells.size(); i++) {
            RectF cell = mPinnedCells.get(i);
            if (cell.isEmpty()) continue;
            left = Math.min(left, cell.left);
            right = Math.max(right, cell.right);
            top = Math.min(top, cell.top);
            bottom = Math.max(bottom, cell.bottom);
        }
        return x >= left && x <= right && y >= top && y <= bottom;
    }

    /** The marks' row on a Workspace, beside the marks themselves: where a sideways swipe steps. */
    private boolean onMarkRow(float x, float y) {
        if (mRows == null || mRows.home || mStrip.count() == 0 || !inStripBand(x, y)) return false;
        float along = alongStrip(x, y);
        return along >= 0f && along <= mStripRoom;
    }

    /** Goes to the pane one along from the focused one, {@code direction} 1 right or -1 left. */
    private void stepMark(int direction) {
        ControlBarRows rows = mRows;
        if (rows == null || rows.home) return;
        int index = MarkSlide.step(rows.marks, direction);
        if (index < 0) return;
        com.termux.app.haptics.Haptics.tick(this, HapticFeedbackConstants.CLOCK_TICK);
        navWentPages(direction);
        mListener.onMark(index);
        mListener.onMarksSlid();
    }

    /** The mark of the window (or Home page) in front. */
    private int litMark() {
        ControlBarRows rows = mRows;
        if (rows != null) for (int i = 0; i < rows.marks.size(); i++) if (rows.marks.get(i).lit) return i;
        return 0;
    }

    private static int hit(@NonNull List<RectF> cells, float x, float y) {
        for (int i = 0; i < cells.size(); i++) if (cells.get(i).contains(x, y)) return i;
        return -1;
    }
}
