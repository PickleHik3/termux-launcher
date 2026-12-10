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
import android.graphics.Typeface;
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

import com.termux.app.terminal.WindowStateMark;
import com.termux.app.tiling.WindowMarkLook;
import com.termux.R;
import com.termux.app.ReducedMotion;
import com.termux.app.chrome.ConcentricCorner;
import com.termux.app.launcher.icon.AppDeckArt;
import com.termux.app.launcher.icon.AppDeckBead;
import com.termux.app.launcher.notifications.NotificationDots;
import com.termux.app.launcher.widget.builtin.BuiltinWidgetGlass;
import com.termux.app.launcher.items.ItemTarget;
import com.termux.app.launcher.items.ItemTargets;
import com.termux.app.launcher.items.Payload;
import com.termux.app.dock.DockDropPolicy;
import com.termux.app.launcher.model.AppRef;
import com.termux.app.launcher.model.PinnedFolderItem;
import com.termux.app.launcher.model.LauncherAppEntry;
import com.termux.app.tiling.WindowKind;

import java.util.ArrayList;
import java.util.Collections;
import java.util.EnumMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * The control bar on screen (#424, #427): one glass card, drawn by hand so a change of front
 * redraws it without laying anything out. In its {@link ControlBarForm#TWO_ROWS} form the top row
 * holds the place badge, the marks ({@link MarkStrip}) and the reading slot (a placeholder until
 * #428), the bottom row the tools for what is in front (on Home the pinned apps, as many as fit),
 * then navigation mode and search. {@link ControlBarForm#ONE_ROW} holds the badge, the tools,
 * navigation and search in one row; {@link ControlBarForm#RAIL} the same zones top to bottom
 * ({@link ControlBarRows#lines}).
 *
 * <p>The cells are placed when the form, the rows, the pinned apps or the size change
 * ({@link #place}), never in {@link #onDraw}. The controller ({@link ControlBar}) decides what is shown and what a
 * touch does; this view only draws and reports.
 */
@SuppressLint("ViewConstructor")
public final class ControlBarView extends View {

    /** What a touch on the bar asks for. */
    public interface Listener {
        /** A tap on mark {@code index}, or a slide reaching it. */
        void onMark(int index);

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

        /**
         * A tap on the reading slot: the next reading, or the status popover on {@code glyph}'s tab
         * when the status group's glyphs are shown ({@code glyph} is null where none was touched).
         */
        /** The Notifications item was tapped: on the line of notification {@code key}, or elsewhere (null). */
        default void onNotifications(@Nullable String key) {
        }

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

        /** A tap on a folded window's tab (#487): that window swaps in. */
        default void onFoldTab(long windowId) {
        }

        /**
         * A hold anywhere else on the bar (its free room, a tool, the four-arrow button among them,
         * Home's badge): Overview (#430).
         * Marks, pinned apps, the reading slot and a Workspace's badge keep holds of their own.
         */
        default void onBarHeld() {
        }

        /**
         * A quick flick on the four-arrow button, whose centre is at ({@code centerRawX},
         * {@code centerRawY}): one step {@code dir} at once, no UI but a passing hint.
         */
        default void onThumbFlick(@NonNull JoystickSteps.Dir dir, float centerRawX, float centerRawY) {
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

        /** A tap on the place badge, or the bar's Switcher action: the Switcher opens and stays. */
        default void onListHeldOpen() {
        }

        /** A hold on mark {@code index} of a Workspace, whose cell is {@code cell} in the bar: its window's menu (#425). */
        default void onMarkHeld(int index, @NonNull Rect cell) {
        }

        /** What a screen reader offers on mark {@code index}: its window's menu, lists flattened. */
        @NonNull
        default List<WindowMenu.Row> markActions(int index) {
            return Collections.emptyList();
        }

        /** A screen reader ran {@code row} of mark {@code index}'s window menu. */
        default void onMarkAction(int index, @NonNull WindowMenu.Row row) {
        }

        /**
         * The moves a drag makes that mark {@code index}'s menu does not hold (grill 12-02): along
         * the tile order as a mark's drag, swaps and sizes as the gap handles; each only where it acts.
         */
        @NonNull
        default List<com.termux.app.tiling.desktop.WindowMove> markMoves(int index) {
            return Collections.emptyList();
        }

        /** A screen reader ran {@code move} on mark {@code index}'s window; true when it acted. */
        default boolean onMarkMove(int index, @NonNull com.termux.app.tiling.desktop.WindowMove move) {
            return false;
        }

        /**
         * What a screen reader is told once mark {@code index}'s menu row {@code row} ran ("Floating",
         * "Moved to Workspace 2"); null to say nothing, as for a row that asks first or opens something.
         */
        @Nullable
        default String markActionDone(int index, @NonNull WindowMenu.Row row) {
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

        /** The carried mark, now mark {@code index}, reached mark {@code onto}: its window takes that slot. */
        default void onMarkReorder(int index, int onto) {
        }

        /** The carried mark is up off the bar, the finger at ({@code rawX}, {@code rawY}) on screen. */
        default void onMarkLifted(float rawX, float rawY) {
        }

        /** The carried mark, now mark {@code index}, was let go up off the bar at ({@code rawX}, {@code rawY}). */
        default void onMarkDropped(int index, float rawX, float rawY) {
        }

        /** The carry ended with no drop (lifted on the bar, or cancelled). */
        default void onMarkDragCancelled() {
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
        /**
         * An app of the Most-used apps page rather than a pin: it stands after every pin, opens and
         * holds as an app, and is never carried, reordered or dropped into.
         */
        public final boolean mostUsed;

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
            this(icon, label, packageName, entry, folderId, false);
        }

        public PinnedApp(@Nullable Drawable icon, @NonNull CharSequence label,
                         @Nullable String packageName, @Nullable LauncherAppEntry entry,
                         @Nullable String folderId, boolean mostUsed) {
            this.mostUsed = mostUsed;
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
    /** How far a lit tool's disc stands in from its target in a Workspace's capsule, in dp. */
    static final float WORKSPACE_LIT_INSET_DP = 4f;
    static final float TOOL_DP = 40f;
    /** The reading slot's width in the two rows (an icon and a number with its unit). */
    static final float READING_WIDTH_DP = 72f;
    /** Its width in the one row (an icon and a number), and its length down the rail. */
    static final float READING_COMPACT_DP = 60f;
    static final float READING_RAIL_DP = 52f;
    static final float READING_ICON_DP = 16f;
    /** The least a rail shrinks the reading to fit its width. */
    static final float READING_MIN_SCALE = 0.6f;
    static final float INNER_GAP_DP = 6f;
    public static final float SIDE_PAD_DP = 6f;

    @NonNull private final Listener mListener;
    @NonNull private final BarDrawKit mKit;
    @NonNull private final ToolDrawer mTools;
    /** The Dock layout's button rows (ADR 0051), drawn beside the shipped rows. */
    @NonNull final DockButtonDrawer mButtonDrawer;
    @NonNull private final MarkDrawer mMarks;
    /** A Workspace's window pips (#486). */
    @NonNull private final WindowPipDrawer mPips;
    @androidx.annotation.VisibleForTesting
    @NonNull final PlaceDrawer mPlace;
    @androidx.annotation.VisibleForTesting
    @NonNull final ReadingDrawer mReadingDrawer;
    /** The reading pill's text for the form and width, which the drawer draws and layout measures. */
    @NonNull private final ReadingDrawer.Text mReadingText = new ReadingDrawer.Text() {
        @NonNull @Override public String shown() {
            return readingTextShown();
        }

        @Override public float scale(@NonNull String text) {
            return readingTextScale(text);
        }

        @Override public float width(@NonNull String text) {
            return readingTextWidth(text);
        }
    };
    private final int mTouchSlop;
    @NonNull private final MarkSlide mSlide;
    @NonNull private final BarGesture mGesture;
    /** Whether the bar has a Switcher: the badge's tap and the bar's action open it. */
    private boolean mListEnabled;
    /** The press began on the four-arrow button: a tap or a flick ({@link ThumbGesture}); its hold is the bar's. */
    private boolean mDownOnNav;
    private float mNavDownRawX;
    private float mNavDownRawY;
    private float mNavRawX;
    private float mNavRawY;
    /** The four-arrow button's centre on screen, where a flick's hint stands. */
    private float mNavCenterRawX;
    private float mNavCenterRawY;
    /** Whether a slide up from Search raises the A–Z rail (the bar has one to raise). */
    private boolean mAzEnabled;
    /** Swipe on the Dock to move is on. */
    private boolean mSwipeNavigates;
    /** Where the press went down, for {@link DockSwipePolicy}; and whether its key has a swipe-up. */
    @NonNull private DockSwipePolicy.Start mDownStart = DockSwipePolicy.Start.OPEN;
    private boolean mDownKeyUp;
    /** The press ran its hold (a repeat, a lock, a menu): a move after it never navigates. */
    private boolean mDownHeld;
    /** Whether a slide up from a dotted pinned icon opens the quick reply. */
    private boolean mReplyEnabled;
    /** A slide up past the slop that may still open the quick reply once it travels far enough. */
    private boolean mReplyArmed;
    /** A slide up from Search has raised the A–Z rail, and the finger now belongs to it. */
    private boolean mAzUp;
    /** Whether the slide's claim by the quick reply was asked this press, and its answer. */
    private boolean mReplyChecked;
    private boolean mReplyClaimed;
    /**
     * The pinned app the press landed on when its icon showed a notification dot at that moment;
     * null off the icons, on an icon without a dot and on a search match. Read at the down, so a
     * dot or a pin that arrives under a resting finger starts no Quick reply.
     */
    @Nullable private String mDownPackage;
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
        return mDockDots;
    }

    /** Whether this press's slide up is the quick reply's: asked once per press. */
    private boolean replyClaims() {
        if (!mReplyChecked) {
            mReplyChecked = true;
            mReplyClaimed = mListener.onQuickReplyClaims(dockDots(), mDownPackage);
        }
        return mReplyClaimed;
    }

    /** Whether the press landed on the Search tool. */
    private boolean mDownOnSearch;
    private float mDownRawX;
    @NonNull private final Map<ControlBarTool, Drawable> mToolIcons = new EnumMap<>(ControlBarTool.class);
    @NonNull private final Map<WindowKind, Drawable> mKindIcons = new EnumMap<>(WindowKind.class);
    @NonNull private final Map<ReadingKind, Drawable> mReadingIcons = new EnumMap<>(ReadingKind.class);
    /** Whether the form holds the reading slot ({@code bar.reading}); the controller sets it. */
    private boolean mReadingShown = true;
    @Nullable private ReadingValue mReadingValue;
    /** The glyph cluster's numbers: the slot's one object, read at draw; null until it tells. */
    @Nullable private ReadingGlyphs mGlyphs;
    /** Whether the indicators want their values beside them ({@code bar.reading_detail}, #493). */
    private boolean mValuesWanted;
    /** Whether the values stand now: wanted, and the pill holding them fits its line ({@link ReadingDetail}). */
    private boolean mValuesShown;
    /** The widest value's width in tabular figures at the reading's size; measured when placed. */
    private float mValueTextPx;
    /** The temperature's width at the reading's size, measured when its text changes. */
    private float mWeatherTextPx;
    /** What the grid's readings span has room for ({@link ReadingFit}); everything on the fixed rows. */
    private final ReadingFit mReadingFit = new ReadingFit();
    @NonNull private String mWeatherMeasured = "";
    /**
     * The reading pill's row length its cell was last placed with, px; NaN until placed. The one
     * glyphs object changes in place (a reading switched off or on), so a glyph change compares
     * against this rather than a length read before it arrived.
     */
    private float mReadingPlacedPx = Float.NaN;
    @Nullable private ControlBarRows mRows;
    @NonNull private List<PinnedApp> mPinned = Collections.emptyList();
    /** How many of {@link #mPinned} are pins, which stand first; the rest are Most-used apps. */
    private int mPinCount;
    @NonNull private final Access mAccess;
    /** The place badge's backing for the ink ({@link PlacePill}), worked out as the ink changes. */
    private int mPlaceBacking = PlacePill.backingColor(0xFFE6E1E5, 0xFFE6E1E5, PLACE_TARGET);
    /** The contrast the badge's words hold over any ground: body text's (OnGlass.TARGET_BODY_TEXT). */
    static final double PLACE_TARGET = 4.5d;
    /** The tool drawn lit (navigation mode's while it is on, #433), or null. */
    @Nullable private ControlBarTool mLitTool;
    private float mCornerPx;
    /** The gap the top row's pills keep from the card's top and sides, px; 0 on the rail. */
    private float mPillGapPx;
    /** The room of the line holding the reading, between its ends' gaps, px; 0 before a placement. */
    private float mReadingLineRoomPx;
    /** A Workspace's capsules: the gap they keep from the card's edge, their height, their corner (-1: a pill). */
    private float mCapsuleGapPx;
    private float mCapsuleHeightPx;
    private float mCapsuleRadiusPx = -1f;
    /** The badge's and the reading's corner (-1: a pill). */
    private float mPillRadiusPx = -1f;
    /** Standing flush with the screen's bottom (margin 0): the bottom corners are square. */
    private boolean mFlush;
    /** Edit mode's hand on the bar: while set, a tap on the bar calls it and nothing else answers. */
    @Nullable private Runnable mEditTap;

    // Placed by place(): the cells in view coordinates.
    @androidx.annotation.VisibleForTesting
    @NonNull final RectF mBadge = new RectF();
    @androidx.annotation.VisibleForTesting
    @NonNull final RectF mReading = new RectF();
    /** The status items the grid draws each in its own cell (a reading, the notifications mark, the text size, the clock). */
    @NonNull final StatusItemCells mStatusItems = new StatusItemCells();
    @NonNull private final StatusClock mClock = new StatusClock(this);
    /** The status item the finger went down on; null for the cluster or none. */
    @Nullable private StatusItemCells.Cell mItemTouched;
    /** A Workspace's bottom row's two capsules ({@link WorkspaceRow}); empty where it has none. */
    @NonNull private final RectF mWorkspaceLeft = new RectF();
    /** The Workspaces capsule (decision 6): the front's plate, its pips' plate, the other numbers. */
    @NonNull private final WorkspaceCapsuleDrawer mCapsule;
    /** A row's folded tabs float above the bar as glass pills ({@link FoldTabRow}); a rail's float beside it. */
    @NonNull private final FoldTabRowView mFoldRow;
    @Nullable private Runnable mFoldRowListener;
    @Nullable private Runnable mFoldPillsMoved;
    private int mFoldRowPx;
    /** The first window whose pip shows ({@link ControlBarRows#pipFirst}): a strip index plus it is a mark's. */
    private int mPipFirst;
    /** A Dock item's window marks that did not fit: the "+n" after the pips, and how many it stands for. */
    @NonNull private final RectF mMarksMore = new RectF();
    private int mMarksHidden;
    /** The "+n" as written for {@link #mMarksHidden}, kept so a draw builds no string. */
    @NonNull private String mMarksMoreLabel = "";
    /** The folded windows' state, shown on the "+n". */
    @NonNull private WindowStateMark mMarksMoreState = WindowStateMark.NONE;
    @NonNull private final RectF mMarksMoreDisc = new RectF();
    @NonNull private final RectF mWorkspaceRight = new RectF();
    @NonNull private MarkStrip mStrip = new MarkStrip(0, 0f, 0f, 0f);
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
    /** The Label a tool's button draws in its cell in place of the glyph, laid out when placed. */
    @NonNull private final java.util.Map<ControlBarTool, android.text.Layout> mToolLabels = new java.util.EnumMap<>(ControlBarTool.class);
    @NonNull private final List<RectF> mPinnedCells = new ArrayList<>();
    @NonNull private Set<String> mDotPackages = Collections.emptySet();
    @NonNull private final Runnable mHold = this::fireHold;

    // Home's App deck (control bar refinement): placed by place(), drawn by mDeckDrawer.
    @androidx.annotation.VisibleForTesting
    @NonNull final AppDeckLayout.Geometry mDeck = new AppDeckLayout.Geometry();
    /** The status row's items laid by content in the grid, as the top bar lays them. */
    @NonNull private final StatusRun mStatusRun = new StatusRun();
    /** An app carried in from outside is over the deck: a short deck spreads one more cell for it. */
    private boolean mDeckOpenCell;
    /** The bottom row is Home's App deck and tools pill (two rows, on Home, with pinned apps). */
    private boolean mDeckShown;
    @NonNull private final DeckDrawer mDeckDrawer;
    /** Apps a deck page holds as the Dock card chose (#501); 0 is as many as fit. */
    private int mAppsPerPage;
    @NonNull private final DeckArtFeed mArtFeed;
    /** The app page in front, kept across every way back to Home but a home press. */
    private int mAppPage;
    /** The apps area shows the terminal's app search matches; the pins and the pages wait here. */
    private boolean mSearchShown;
    @NonNull private List<PinnedApp> mBasePinned = Collections.emptyList();
    private int mSavedAppPage;
    private int mSavedRunPage;
    /** The match Enter opens, lit; -1 for none. */
    private int mSearchFocus = -1;
    /** The rows a Workspace front really has while its tools row shows search matches instead. */
    @Nullable private ControlBarRows mSearchBaseRows;
    /** How many pins the apps run of the last placement fitted; 0 until one has been placed. */
    private int mPinFit;
    /** The matches the rail's run holds at once (a rail has no page to turn). */
    private static final int SEARCH_RAIL_CAPACITY = 6;
    /** The page a carry's hidden Most-used page left, and the page it clamped to; -1 when none. */
    private int mCarryPageBefore = -1;
    private int mCarryClampedTo = -1;
    /** Where the deck stands now, in pages: mid-swipe or settling it is between two. */
    private float mPagePos;
    /** The first pinned app on the page in front: {@link #mPinnedCells}' index 0. */
    private int mPinnedFirst;
    /** The press landed on the deck; a sideways swipe now flips its pages ({@link BarGesture#ownerFor}). */
    private boolean mDownOnDeck;
    /** A swipe on the deck owns the finger. */
    private boolean mPaging;
    private float mPageStartX;
    private long mDownTime;
    // An app carried over the deck (Terl's dock): one from Home or the drawer, or a lifted pin.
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
    private int mHeldPin = -1;
    /** The lifted pin (absolute index), hidden in its slot while it is carried; -1 for none. */
    private int mLiftSource = -1;
    /** The carried icon is over the deck now, its gap open. */
    private boolean mDropOver;
    @NonNull private final int[] mDropAt = new int[2];
    @NonNull private final int[] mPlaceAt = new int[2];
    /** Pins picked into Home's carry, by key, and the deck's mask of them by index (grown, never shrunk). */
    @NonNull private final java.util.Set<String> mPickedPins = new java.util.HashSet<>();
    @NonNull private boolean[] mPickedMask = new boolean[0];
    /** Each pin's sideways shift around the gap, in px: now, and the slide's ends. Grown, never shrunk. */
    @NonNull private float[] mShift = new float[0];
    @NonNull private float[] mShiftFrom = new float[0];
    @NonNull private float[] mShiftTo = new float[0];
    @Nullable private ValueAnimator mShiftAnimator;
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
            return deckAppCount();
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
            return mReflections;
        }
    };

    // The finger.
    private static final int TOUCH_NONE = 0;
    private static final int TOUCH_MARKS = 1;
    private static final int TOUCH_TOOL = 2;
    private static final int TOUCH_PINNED = 3;
    private static final int TOUCH_READING = 4;
    /** What a tap on the Text size item runs. */
    private static final String TEXT_SIZE_ACTION = "terminal.font_size_toggle_compact";
    /** The status glyph the touch on the reading slot went down on; null for none (#494). */
    @Nullable private ReadingKind mReadingGlyph;
    private static final int TOUCH_BADGE = 5;
    /** The press began on the place badge. */
    private boolean mDownOnBadge;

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
    /** The bar's free room: a tap does nothing, a hold opens Overview. */
    private static final int TOUCH_BAR = 6;
    /**
     * The marks' row beside the marks: a sideways swipe goes to the window before or after the
     * focused one (developer decision, pong round 4); a tap does nothing, a hold opens Overview.
     */
    private static final int TOUCH_MARK_ROW = 7;
    /** The run's next-apps cell (one row or the rail, with more pins than fit). */
    private static final int TOUCH_RUN_MORE = 8;
    /** Another Workspace's number in the Workspaces capsule: a tap goes there. */
    private static final int TOUCH_WORKSPACE = 9;
    /** The "+n" after a Dock item's window marks. */
    private static final int TOUCH_MARKS_MORE = 10;
    /** The Workspace {@link #TOUCH_WORKSPACE} went down on. */
    private long mTouchTarget = -1L;
    private int mTouch = TOUCH_NONE;
    private int mTouchIndex = -1;
    /** A mark's hold ran (#425): its menu opened, and a move now carries the mark. */
    private boolean mMarkHeld;
    /** The carried mark's window, and the mark it stands at now; -1 while nothing is carried. */
    private long mCarried = -1L;
    private int mCarriedIndex = -1;
    /** The last mark a reorder was asked onto, so a refused one is not asked again on every move. */
    private int mReorderAsked = -1;
    /** The carried mark went up off the bar, toward the Workspace list. */
    private boolean mLifted;
    private float mDownX;
    private float mDownY;
    private boolean mEditTapLive;
    /** A finger rested on Search (the A–Z rail's door): its tap is spent, a slide up still raises the rail. */
    private boolean mSearchHeld;
    private int mListActionId = View.NO_ID;

    public ControlBarView(@NonNull Context context, @NonNull Listener listener) {
        super(context);
        mListener = listener;
        mKit = new BarDrawKit(getResources().getDisplayMetrics().density);
        mTouchSlop = ViewConfiguration.get(context).getScaledTouchSlop();
        mSlide = new MarkSlide(mTouchSlop);
        mGesture = new BarGesture(mTouchSlop);
        mKit.text.setTextAlign(Paint.Align.LEFT);
        mKit.fontScale = getResources().getConfiguration().fontScale;
        mKit.text.setTypeface(mKit.labelFace);
        mKit.text.setTextSize(mKit.sp(BarType.LABEL_SP));
        for (ControlBarTool tool : ControlBarTool.values()) {
            int glyph = toolGlyphRes(tool);
            if (glyph != 0) mToolIcons.put(tool, icon(glyph));
        }
        mRunMoreIcon = icon(R.drawable.ic_editor_chevron_right);
        mKindIcons.put(WindowKind.SHELL, icon(R.drawable.ic_ms_terminal));
        mKindIcons.put(WindowKind.LINUX_APP, icon(R.drawable.ic_distro_linux));
        mKindIcons.put(WindowKind.DISPLAY, icon(R.drawable.ic_ms_desktop_windows));
        mKindIcons.put(WindowKind.ASSISTANT, icon(R.drawable.ic_ms_auto_awesome));
        mReadingIcons.put(ReadingKind.CPU, icon(R.drawable.ic_ms_speed));
        mReadingIcons.put(ReadingKind.RAM, icon(R.drawable.ic_ms_memory));
        mReadingIcons.put(ReadingKind.BATTERY, icon(R.drawable.ic_ms_battery_full));
        mReadingIcons.put(ReadingKind.WEATHER, icon(R.drawable.ic_reading_cloud));
        mReadingIcons.put(ReadingKind.MEDIA, icon(R.drawable.ic_ms_music_note));
        mTools = new ToolDrawer(mKit, mToolIcons, mToolCells, mToolOrder, mToolLabels, mPinnedCells);
        mButtonDrawer = new DockButtonDrawer(context, mKit, mTools, mToolIcons);
        mTurnDrawer = new DockButtonDrawer(context, mKit, mTools, mToolIcons);
        mMarks = new MarkDrawer(mKit, mKindIcons, mTools, mPillThumb);
        mPips = new WindowPipDrawer(mKit, mKindIcons, mTools);
        mCapsule = new WorkspaceCapsuleDrawer(mKit, mPips);
        mFoldRow = new FoldTabRowView(context, mKit, mKindIcons, mTools, new FoldTabRowView.Listener() {
            @Override public void onTab(long windowId) {
                if (mEditTap != null) mEditTap.run();
                else mListener.onFoldTab(windowId);
            }

            @Override public void onMore() {
                if (mEditTap != null) mEditTap.run();
                else if (mListEnabled) mListener.onListHeldOpen();
            }
        }, () -> {
            if (mFoldPillsMoved != null) mFoldPillsMoved.run();
        });
        mPlace = new PlaceDrawer(context, mKit, mBadge, icon(R.drawable.ic_ms_home), mKindIcons, mTools);
        mReelDrawer = new WorkspaceReelDrawer(mKit);
        mReadingDrawer = new ReadingDrawer(mKit, mReading, mReadingIcons, mReadingText, mTools,
            icon(R.drawable.ic_reading_cpu_outline), icon(R.drawable.ic_reading_cpu_body),
            icon(R.drawable.ic_reading_ram_outline), icon(R.drawable.ic_reading_ram_body),
            icon(R.drawable.ic_reading_battery_outline), icon(R.drawable.ic_reading_battery_body),
            icon(R.drawable.ic_reading_battery_bolt));
        mReadingDrawer.setSkyDrawable(new com.termux.app.statusbar.WeatherIconDrawable(context));
        mReadingDrawer.setItemArt(icon(R.drawable.ic_rl_bell), icon(R.drawable.ic_dk_font_size_toggle),
            icon(R.drawable.ic_ms_speed),
            context.getString(R.string.control_bar_minimal_gpu));
        mReadingDrawer.setMediaArt(icon(R.drawable.ic_rl_play), icon(R.drawable.ic_rl_pause),
            icon(R.drawable.ic_rl_skip_previous), icon(R.drawable.ic_rl_skip_next));
        mDeckDrawer = new DeckDrawer(mKit);
        mArtFeed = new DeckArtFeed(context, mKit.density, () -> {
            mDeckDrawer.invalidateContent();
            invalidate();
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
        // TalkBack's long press on the bar is the hold that opens Overview; touch holds are
        // onTouchEvent's own, which never reaches View's long-press detection.
        setOnLongClickListener(v -> {
            mListener.onBarHeld();
            return true;
        });
        ViewCompat.replaceAccessibilityAction(this, AccessibilityNodeInfoCompat.AccessibilityActionCompat.ACTION_LONG_CLICK,
            context.getString(R.string.overview_title), null);
        setClipToOutline(true);
        setOutlineProvider(new ViewOutlineProvider() {
            @Override public void getOutline(View view, Outline outline) {
                // The morph's outline (ControlBarMorph), bottom-anchored inside the bounds: the
                // glass is laid at the bounds and this clip is all that moves on a morph's frame.
                float height = outlineHeightPx();
                ControlBarMorph.outline(mOutlineRect, view.getWidth(), view.getHeight(), height);
                float drawn = mOutlineRect[3] - mOutlineRect[1];
                float top = ControlBarMorph.topCornerPx(mCornerPx, drawn);
                if (mFlush) {
                    // Flush with the screen's bottom: the top corners round, the bottom ones are square.
                    float[] radii = mOutlineRadii;
                    radii[0] = top;
                    radii[1] = top;
                    radii[2] = top;
                    radii[3] = top;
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
            // Placeholder until the four-arrow navigation glyph is drawn.
            case NAVIGATION: return R.drawable.ic_ms_open_with;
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

    /** The rows to show; nothing happens when they are the ones shown. */
    public void setRows(@NonNull ControlBarRows rows) {
        if (rows.equals(mRows)) return;
        // Home and a Workspace are two states: the parts fade over the morph between them.
        boolean placeChanged = mRows == null || mRows.home != rows.home;
        if (placeChanged) beginPlaceMove();
        moveThumb(mRows, rows);
        mRows = rows;
        mKit.form = placedForm(mForm);
        if (placeChanged) retargetMorph(true);
        place();
        invalidate();
        syncFoldRow();
    }

    @Nullable
    ControlBarRows rows() {
        return mRows;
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
        if (!samePill || !isAttachedToWindow() || getHeight() <= 0) {
            mPillThumb.snap(lit);
            return;
        }
        Context context = getContext();
        boolean fade = PillThumb.fades(com.termux.app.AnimationSpeed.isOff(context),
            ReducedMotion.isEnabled(context) || !ValueAnimator.areAnimatorsEnabled());
        long duration = PillThumb.durationMs(fade, com.termux.app.AnimationSpeed.multiplier(context));
        if (mPillThumb.retarget(lit, android.view.animation.AnimationUtils.currentAnimationTimeMillis(),
                fade, duration)) {
            postInvalidateOnAnimation();
        }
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
        mForm = form;
        mKit.form = placed;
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

    /** Runs when {@link #foldRowPx} changed: the Workspaces' room above the bar follows. */
    void setFoldRowListener(@Nullable Runnable listener) {
        mFoldRowListener = listener;
    }

    /** Runs when a pill took a new size: its glass is cut for it again. */
    void setFoldPillsListener(@Nullable Runnable listener) {
        mFoldPillsMoved = listener;
    }

    /** Whether the folded tabs float next to the bar now (above a row, beside a rail): a Workspace's, shown. */
    private boolean foldFloats() {
        return mRows != null && mRows.folded() && getVisibility() != GONE;
    }

    /** Shows the pills' row for the folded tabs, or hides it; tells the layout when its room changed. */
    private void syncFoldRow() {
        if (mFoldRow == null) return;
        boolean on = foldFloats();
        // Hidden behind the drawer (INVISIBLE) the pills stop drawing but keep their room, so the
        // Workspaces' bottom does not move.
        boolean shown = on && getVisibility() == VISIBLE;
        float height = FoldTabRow.heightPx(dp(TOOL_DP));
        float gap = dp(FoldTabRow.GAP_DP);
        boolean column = mKit.form.isRail();
        mFoldRow.setTabs(on && mRows != null ? mRows.foldTabs : java.util.Collections.<ControlBarFront.FoldTab>emptyList(),
            height, gap, column);
        int visibility = shown ? VISIBLE : on ? INVISIBLE : GONE;
        if (mFoldRow.getVisibility() != visibility) mFoldRow.setVisibility(visibility);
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
        if (mFoldRow != null) mFoldRow.setTranslationY(translationY);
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
     * The reading slot: {@code value} is what it shows, null while it has nothing yet; {@code shown}
     * false takes the slot out of every form ({@code bar.reading} off). Nothing happens when both
     * are the ones set.
     */
    public void setReading(boolean shown, @Nullable ReadingValue value) {
        boolean placeAgain = shown != mReadingShown;
        if (!placeAgain && java.util.Objects.equals(value, mReadingValue)) return;
        mReadingShown = shown;
        ReadingValue before = mReadingValue;
        mReadingValue = value;
        // Between glyph readings the pill looks the same: the glyphs' own update draws what moved.
        if (!placeAgain && before != null && value != null && before.kind.isGlyph()
            && value.kind.isGlyph() && mGlyphs != null) return;
        // A new number changes no cell unless the pill must grow to hold it (ReadingPill: "100%"
        // after "87%"); a kind that has none, or the slot coming or going, places again too.
        if (placeAgain || (before == null) != (value == null)
            || readingRowLength(before) != readingRowLength(value)) place();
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
            mClockArt.setInk(mKit.ink);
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
        mReadingDrawer.setDockWeather(weather, mHourSkies);
        invalidate();
    }

    /**
     * What the glyph cluster draws changed ({@link ReadingSlot.Sink#onGlyphs}). Redraws; the pill
     * is placed again only when its length moved (the temperature, a reading switched off or on).
     */
    void setReadingGlyphs(@NonNull ReadingGlyphs glyphs) {
        boolean first = mGlyphs == null;
        mGlyphs = glyphs;
        mReadingDrawer.prepareSky(glyphs);
        // The one glyphs object is shared with the top status bar (#492): only the bar showing it sets its values.
        if (mReadingShown) glyphs.setValues(mValuesShown || mReadingDrawer.calm());
        if (first && mValuesWanted) place();
        String weather = glyphs.weather();
        boolean weatherMoved = !weather.equals(mWeatherMeasured);
        if (weatherMoved) {
            mWeatherMeasured = weather;
            mWeatherTextPx = weather.isEmpty() ? 0f : readingTextWidth(weather);
        }
        // The fit has the weather out (it had no width when the grid was placed): a text arriving
        // is room to decide again, which the pill's length measured through that fit cannot see.
        if (weatherMoved && !mReadingFit.weather && !Float.isNaN(mReadingPlacedPx)) place();
        // Placed again once when the pill's length moved: the temperature's text, or a reading
        // switched off or back on (Calm's line holds only the readings that are on).
        // The set of readings on changing is room to decide again whatever the width says: the old fit
        // mask or the pill's minimum can hide the change (RAM off lets the battery in).
        int shape = (glyphs.cpuOn() ? 1 : 0) | (glyphs.ramOn() ? 2 : 0) | (glyphs.batteryOn() ? 4 : 0);
        boolean shapeMoved = shape != mReadingShape;
        mReadingShape = shape;
        if (shapeMoved && !Float.isNaN(mReadingPlacedPx)) {
            place();
        } else if (!Float.isNaN(mReadingPlacedPx) && readingRowLength(mReadingValue) != mReadingPlacedPx) {
            place();
        }
        invalidate();
    }

    /** Which readings were on when the grid was last placed: bits of cpu, ram, battery; -1 before any. */
    private int mReadingShape = -1;

    /**
     * Whether the indicators want their values beside them (#493). A wish: the bar places again and
     * shows them only where the pill holding them fits its line; the bar's height never moves.
     */
    void setStatusStyle(boolean calm) {
        if (calm == mReadingDrawer.calm()) return;
        mReadingDrawer.setCalm(calm, getContext().getString(R.string.control_bar_calm_cpu),
            getContext().getString(R.string.control_bar_calm_memory));
        mReadingDrawer.prepareSky(mGlyphs);
        place();
        invalidate();
    }

    /**
     * Whether the indicators want their values beside them (#493). A wish: the bar places again and
     * shows them only where the pill holding them fits its line; the bar's height never moves. Expressive
     * draws them beside its glyphs; Calm reads them over its meters.
     */
    void setReadingDetail(boolean values) {
        if (values == mValuesWanted) return;
        mValuesWanted = values;
        mReadingDrawer.setCalmValues(values);
        place();
        invalidate();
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
        if (!mReading.isEmpty()) any = grow(out, mReading, any);
        // The marks (pips, page segments) are status too: a Marks-only status is only these.
        if (mStrip.count() > 0 && mStripBandTo > mStripBandFrom) {
            float end = mStripStart + mStrip.packedLength();
            if (mStripRail) mStatusMarks.set(mStripBandFrom, mStripStart, mStripBandTo, end);
            else mStatusMarks.set(mStripStart, mStripBandFrom, end, mStripBandTo);
            any = grow(out, mStatusMarks, any);
        }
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
    /** The bands the button rows stand in, above and under the shipped rows, px; empty when none. */
    @NonNull final RectF mButtonsAbove = new RectF();
    @NonNull final RectF mButtonsBelow = new RectF();
    /** Where Home's top row's band starts (its padding included), px: under the rows above it, or 0. */
    private float mTopRowTopPx;
    /** The press went down on a button row: the gesture is the rows' (nothing yet), no one else's. */
    private boolean mDownOnButtons;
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
        if (rows.equals(mButtonRows)) return;
        // What is under a finger may be gone or another: every gesture ends with nothing run.
        cancelGestures();
        mButtonRows = rows;
        stopTurn();
        mDockPages = rows.pages(mTyping);
        // A layout that lost the page in front shows its first.
        mDockPage = DockPages.pageOf(mDockPage, mDockPages);
        retargetMorph(false);
        place();
        invalidate();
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

    /** What the button rows add to the bar's thickness while {@code typing}, dp. */
    float buttonRowsDp(boolean typing) {
        return mButtonRows.heightDp(typing);
    }

    /** The layout's whole thickness on its grid or empty, dp; NaN for the fixed rows ({@link DockButtonRows#layoutDp}). */
    float layoutDp(boolean typing) {
        return mButtonRows.layoutDp(typing);
    }

    /** How the layout in front is placed in the keyboard state shown. */
    @NonNull
    DockPlacement.Case placement() {
        return placement(placedTyping());
    }

    /** {@link #placement()} with a keyboard up or down ({@code typing}). */
    DockPlacement.Case placement(boolean typing) {
        return mButtonRows.placement(typing);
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
        return mTyping;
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

    /** Whether the Dock stands in a layout for the Dock editor. */
    boolean staged() {
        return mStaged;
    }

    /**
     * Staged, the status blocks hold their cells but draw nothing: the row is drawn by another bar
     * (its outline is that bar's, edit mode's) or hidden.
     */
    private boolean mStatusReserved;

    /**
     * Whether the staged layout's status blocks hold their cells without drawing (their places kept, no
     * outline, no live content) because the Dock does not hold the status row; read only while staged.
     */
    void setStatusReserved(boolean reserved) {
        if (reserved == mStatusReserved) return;
        mStatusReserved = reserved;
        if (!mStaged) return;
        place();
        invalidate();
        // The stage keeps its bounds and cells, so the geometry pass hears nothing: tell the
        // listener here, or the editor's outlines keep the old status cells.
        com.termux.app.controlbar.dock.editor.DockEditorStage.Listener listener = mStageListener;
        if (listener != null) listener.onGeometryChanged();
    }

    /** Who hears that {@link #stageGeometry} changed; null for none. */
    @Nullable private com.termux.app.controlbar.dock.editor.DockEditorStage.Listener mStageListener;
    /** Where the staged layout stands, as last built after a placing or a layout pass. */
    @NonNull private com.termux.app.controlbar.dock.editor.DockEditorStage.Geometry mStageGeometry =
        com.termux.app.controlbar.dock.editor.DockEditorStage.Geometry.EMPTY;
    /** Each staged grid row's rectangle as placed, room coordinates, beside {@code gridRows}. */
    @NonNull private final List<RectF> mStageRowRects = new ArrayList<>();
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
        com.termux.app.controlbar.dock.editor.DockEditorStage.Geometry next = stageGeometryNow();
        if (sameGeometry(next, mStageGeometry)) return;
        mStageGeometry = next;
        com.termux.app.controlbar.dock.editor.DockEditorStage.Listener listener = mStageListener;
        if (listener != null) listener.onGeometryChanged();
    }

    @NonNull
    private com.termux.app.controlbar.dock.editor.DockEditorStage.Geometry stageGeometryNow() {
        com.termux.app.controlbar.dock.editor.DockEditorStage.Geometry empty =
            com.termux.app.controlbar.dock.editor.DockEditorStage.Geometry.EMPTY;
        if (!mStaged || mKit.form.isRail() || placement() != DockPlacement.Case.CHANGED || getWidth() <= 0) {
            return empty;
        }
        int height = contentHeightPx();
        boolean typing = placedTyping();
        List<com.termux.app.controlbar.dock.DockRow> grid = mButtonRows.gridRows(typing);
        if (height <= 0 || mStageRowRects.size() != grid.size()) return empty;
        // The room's coordinates to the window root's: the bar's place in it, and its row's top.
        getLocationInWindow(mStageAt);
        android.view.ViewGroup root = com.termux.app.window.WindowLayers.windowRoot(getRootView()::findViewById);
        if (root != null) {
            root.getLocationInWindow(mStageRootAt);
            mStageAt[0] -= mStageRootAt[0];
            mStageAt[1] -= mStageRootAt[1];
        }
        float dx = mStageAt[0];
        float dy = mStageAt[1] + contentTopPx();
        mStageViewX = mStageAt[0];
        mStageViewY = mStageAt[1];
        int cells = mButtonRows.cells();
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
            List<com.termux.app.controlbar.dock.editor.DockEditorStage.Box> boxes = new ArrayList<>(cells);
            for (int c = 0; c < cells; c++) {
                com.termux.app.controlbar.dock.DockGrid.Span span = cellsGrid.span(c, 1);
                boxes.add(stageBox(span.from, band.top, span.to, band.bottom, dx, dy));
            }
            List<com.termux.app.controlbar.dock.editor.DockEditorStage.Item> items = new ArrayList<>();
            // The band's lines, as placeGrid placed them: an item stands in its own lines.
            com.termux.app.controlbar.dock.DockGrid linesGrid = DockButtonRows.lines(row, band.top, band.bottom, gap);
            for (com.termux.app.controlbar.dock.DockItem item : row.itemsOf(page)) {
                if (item.first() < 0 || item.end() > cells || item.lineEnd() > row.lines()) continue;
                com.termux.app.controlbar.dock.DockGrid.Span span = cellsGrid.span(item);
                com.termux.app.controlbar.dock.editor.DockEditorStage.Box bounds = stageBox(span.from,
                    linesGrid.from(item.line()), span.to, linesGrid.to(item.line(), item.height()), dx, dy);
                // What the Dock draws for it at rest: the ring the editor puts on it is exactly that.
                float radius = drawnShape(item, span.from, span.to, mStageShape);
                com.termux.app.controlbar.dock.editor.DockEditorStage.Box drawn = radius < 0f ? bounds
                    : stageBox(mStageShape.left, mStageShape.top, mStageShape.right, mStageShape.bottom, dx, dy);
                items.add(new com.termux.app.controlbar.dock.editor.DockEditorStage.Item(
                    com.termux.app.controlbar.dock.edit.DockEdit.Spot.of(index, page, item.first(), item.line()),
                    bounds, item.width(), item.height(), drawn, radius));
            }
            rows.add(new com.termux.app.controlbar.dock.editor.DockEditorStage.Row(index,
                stageBox(band.left, band.top, band.right, band.bottom, dx, dy), page, pageCount, boxes, items,
                row.lines()));
        }
        return new com.termux.app.controlbar.dock.editor.DockEditorStage.Geometry(
            stageBox(0f, 0f, getWidth(), height, dx, dy), rows);
    }

    /** Scratch for an item's drawn shape while the editor's geometry is built. */
    private final RectF mStageShape = new RectF();
    /** Scratch for one piece of a Status item's drawn shape. */
    private final RectF mStagePiece = new RectF();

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
            return part >= 0f ? part : mTools.litShape(cell, out);
        }
        return -1f;
    }

    /** {@link #drawnShape} for a block. */
    private float blockShape(@NonNull com.termux.app.controlbar.dock.DockItem item, @NonNull RectF out) {
        com.termux.app.controlbar.dock.DockBlock block = item.block();
        if (block.isStatus() && mStatusReserved) return -1f;
        if (block != com.termux.app.controlbar.dock.DockBlock.STATUS) {
            return pieceShape(block, block == com.termux.app.controlbar.dock.DockBlock.PLACE, out);
        }
        float corner = -1f;
        for (com.termux.app.controlbar.dock.DockItem piece : com.termux.app.controlbar.dock.StatusPieces.expand(item)) {
            float r = pieceShape(piece.block(), false, mStagePiece);
            if (r < 0f) continue;
            if (corner < 0f) {
                out.set(mStagePiece);
                corner = r;
            } else {
                out.union(mStagePiece);
                corner = Math.min(corner, r);
            }
        }
        return corner;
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
            case READINGS:
                out.set(mReading);
                corner = mReadingDrawer.pillCornerPx(mReading);
                break;
            case MARKS:
                if (home && mStrip.count() > 0) {
                    // Home's pages track, as PagePill draws it.
                    float height = PageSegments.heightPx(mStripBandTo - mStripBandFrom, mKit.density);
                    float top = PageSegments.top((mStripBandFrom + mStripBandTo) / 2f, height);
                    PageSegments.track(mStripStart + mStrip.cellStart(0), mStripStart + mStrip.cellEnd(mStrip.count() - 1),
                        top, height, mStageEdges);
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
        canvas.translate(mStageViewX - left, mStageViewY - top + contentTopPx());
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

    /** Whether two geometries answer alike: the card, and every row, cell and item. */
    static boolean sameGeometry(@NonNull com.termux.app.controlbar.dock.editor.DockEditorStage.Geometry a,
                                @NonNull com.termux.app.controlbar.dock.editor.DockEditorStage.Geometry b) {
        if (a == b) return true;
        if (!a.card.equals(b.card) || a.rows.size() != b.rows.size()) return false;
        for (int i = 0; i < a.rows.size(); i++) {
            com.termux.app.controlbar.dock.editor.DockEditorStage.Row x = a.rows.get(i);
            com.termux.app.controlbar.dock.editor.DockEditorStage.Row y = b.rows.get(i);
            if (x.index != y.index || x.page != y.page || x.pageCount != y.pageCount || !x.bounds.equals(y.bounds)
                || !x.cells.equals(y.cells) || x.items.size() != y.items.size()) {
                return false;
            }
            for (int k = 0; k < x.items.size(); k++) {
                com.termux.app.controlbar.dock.editor.DockEditorStage.Item p = x.items.get(k);
                com.termux.app.controlbar.dock.editor.DockEditorStage.Item q = y.items.get(k);
                if (!p.spot.equals(q.spot) || !p.bounds.equals(q.bounds) || p.width != q.width
                    || !p.drawn.equals(q.drawn) || p.drawnRadius != q.drawnRadius) return false;
            }
        }
        return true;
    }

    /**
     * The rows whose blocks are placed and drawn: the staged place's while the editor stages a
     * layout on the grid, else the front's. A rail keeps today's rail and the front's rows.
     */
    @Nullable
    private ControlBarRows placedRows() {
        return mStaged && mStageRows != null && !mKit.form.isRail() ? mStageRows : mRows;
    }

    /** What the button rows shown add to the room, dp ({@link #placedTyping}). */
    private float shownButtonRowsDp() {
        return buttonRowsDp(placedTyping());
    }

    /**
     * Whether Home's top row stands folded away in this form (the keyboard, the phone's keyboard or
     * the palette): the rows above the shipped band then stand under it, over the app row, so they
     * are inside the folded room and the app row keeps its place.
     */
    private boolean homeTopRowFolded() {
        return homePlaced() && mForm != ControlBarForm.TWO_ROWS;
    }

    /**
     * Places a changed layout on its grid (ADR 0051, {@link DockPlacement.Case#CHANGED}): every row
     * shown, top to bottom from the card's padding, each at the height {@link DockButtonRows}
     * gives it; buttons at their cells as button rows place them (a tool's button as the tool's
     * own cell), and each block in the rectangle of its cells at its own size there, as the fixed
     * rows draw it: Home's place chip from the span's start, a Workspace's capsule from its start
     * at most the span long, the marks along the span, the readings at its end, the app deck
     * filling it. The A–Z row stands under every other row, where the letters' own view is laid
     * out over the card ({@link #setAzBandPx}). The rows' band is where buttons take a press; a
     * press beside them falls through to the blocks.
     */
    private void placeGrid(@NonNull ControlBarRows rows, int width) {
        boolean typing = placedTyping();
        List<com.termux.app.controlbar.dock.DockRow> grid = mButtonRows.gridRows(typing);
        float cardPad = dp(ControlBarPlacement.PAD_DP);
        float side = dp(SIDE_PAD_DP);
        float left = side;
        float right = width - side;
        float gap = dp(DockButtonRows.CELL_GAP_DP);
        float tool = dp(TOOL_DP);
        com.termux.app.controlbar.dock.DockGrid cellsGrid =
            new com.termux.app.controlbar.dock.DockGrid(left, right, gap, mButtonRows.cells());
        // A Workspace's window pips stand in its capsule when the layout shows one (decision 6).
        // The Place block on its own is the Workspaces reel, which carries no pips: the marks draw theirs.
        boolean capsule = !rows.home && gridHolds(grid, com.termux.app.controlbar.dock.DockBlock.PLACE)
            && !gridHoldsOwnPlace(grid);
        float y = cardPad;
        boolean staged = mButtonRows.staged();
        for (int i = 0; i < grid.size(); i++) {
            com.termux.app.controlbar.dock.DockRow row = grid.get(i);
            // The A–Z row is the letters' own view at the card's bottom: its height stays there.
            // Staged for the editor it stands in its order, its band empty (the letters are the
            // activity's view, not the bar's).
            if (!mButtonRows.staged() && holdsBlock(row, com.termux.app.controlbar.dock.DockBlock.AZ)) continue;
            float bottom = y + dp(mButtonRows.gridRowDp(typing, i));
            if (staged) mStageRowRects.add(new RectF(left, y, right, bottom));
            int placed = mButtonItems.size();
            placeRow(row, left, right, y, bottom, gap);
            // A tool's button is the tool itself, with every gesture it has (Search's slide up to
            // A–Z, Navigation's hold and flick): it joins the tool cells, not the button cells.
            takeToolButtons(placed, mToolCells, mToolOrder);
            com.termux.app.controlbar.dock.DockGrid linesGrid = DockButtonRows.lines(row, y, bottom, gap);
            mStatusRun.reset();
            // A Status item is drawn as its pieces in its cells (the stage keeps it one item); a list
            // is made only for a row holding one, once per placing.
            List<com.termux.app.controlbar.dock.DockItem> own = row.itemsOf(0);
            for (com.termux.app.controlbar.dock.DockItem item
                    : com.termux.app.controlbar.dock.StatusPieces.expandAll(own)) {
                if (!item.isBlock() || item.first() < 0 || item.end() > mButtonRows.cells()
                    || item.lineEnd() > row.lines()) {
                    continue;
                }
                com.termux.app.controlbar.dock.DockGrid.Span span = cellsGrid.span(item);
                // A block stands in its own lines of the band; one line is the whole band.
                float blockTop = linesGrid.from(item.line());
                float blockBottom = linesGrid.to(item.line(), item.height());
                if (staged && mStatusReserved && item.block().isStatus()) {
                    // Held for the status row while another bar draws it: the cells keep their room
                    // (the stage's rows and drops follow the layout), nothing is drawn in them.
                    mStatusRun.drew(item.line(), item.first(), item.end(), Float.NaN);
                    continue;
                }
                float scale = DockBands.appsScale(item.height(), (blockBottom - blockTop) / mKit.density);
                // The status row's items stand by their content, one gap apart, as the top bar
                // lays them (StatusRun): the marks and the readings start after what came before.
                // The badge and the chip stand from their span's start, as in the top bar.
                boolean packs = item.block() == com.termux.app.controlbar.dock.DockBlock.MARKS
                    || item.block() == com.termux.app.controlbar.dock.DockBlock.READINGS;
                float from = packs
                    ? mStatusRun.startPx(item.line(), item.first(), span.from, dp(StatusRun.GAP_DP))
                    : span.from;
                // Only a Place block of its own is the reel: a Status's chip piece keeps its pill (the
                // pieces come back from expandAll as new items, the rest as the very items of the row).
                boolean reel = item.block() == com.termux.app.controlbar.dock.DockBlock.PLACE
                    && containsItem(own, item);
                if (reel) {
                    placeReel(rows, item, from, span.to, blockTop, blockBottom);
                } else {
                    placeBlock(rows, item.block(), from, span.to, blockTop, blockBottom, cardPad, tool,
                        capsule, scale);
                    if (StatusItemCells.holds(item.block())) mStatusItems.sizeLast(item.block(), item.width(), item.height());
                }
                if (item.block().isStatus()) {
                    // An item of its own fills its cells; the chip, the marks and the cluster end where they drew.
                    mStatusRun.drew(item.line(), item.first(), item.end(),
                        StatusItemCells.holds(item.block()) ? span.to : statusDrawnEnd(item.block(), capsule));
                }
            }
            y = bottom;
        }
        if (!grid.isEmpty()) mButtonsAbove.set(left, cardPad, right, y);
        updateCapsuleRadii();
        if (!mButtonItems.isEmpty()) mButtonDrawer.prepare(mButtonItems, mButtonCells);
    }

    /**
     * Places the layout in front down the rail (landscape): each row shown is a column as thick as
     * its band on the grid, the first row the furthest from the rail's outer side, and its cells run
     * from the rail's top to its bottom. Buttons stand at their cells as on the grid; the place, the
     * marks, the pinned apps and an older readings cluster stand in their span as the rail draws them
     * (along its length); a status item fills its cell. The rail carries no A-Z letters and its rows
     * do not turn pages: each shows the page in front.
     */
    private void placeGridRail(@NonNull ControlBarRows rows, int width, int height) {
        boolean typing = placedTyping();
        List<com.termux.app.controlbar.dock.DockRow> grid = mButtonRows.gridRows(typing);
        float cardPad = dp(ControlBarPlacement.PAD_DP);
        float side = dp(SIDE_PAD_DP);
        float top = side;
        float bottom = height - side;
        float gap = dp(DockButtonRows.CELL_GAP_DP);
        com.termux.app.controlbar.dock.DockGrid along =
            new com.termux.app.controlbar.dock.DockGrid(top, bottom, gap, mButtonRows.cells());
        boolean capsule = !rows.home && gridHolds(grid, com.termux.app.controlbar.dock.DockBlock.PLACE)
            && !gridHoldsOwnPlace(grid);
        float x = cardPad;
        for (int i = 0; i < grid.size(); i++) {
            com.termux.app.controlbar.dock.DockRow row = grid.get(i);
            if (holdsBlock(row, com.termux.app.controlbar.dock.DockBlock.AZ)) continue;
            float right = Math.min(width - cardPad, x + dp(mButtonRows.gridRowDp(typing, i)));
            float centre = (x + right) / 2f;
            float tool = Math.min(dp(TOOL_DP), right - x);
            int placed = mButtonItems.size();
            mButtonRows.placeDown(row, DockPages.rowPage(row, mDockPage), x, right, top, bottom, gap,
                mButtonItems, mButtonCells, mButtonPills);
            takeToolButtons(placed, mToolCells, mToolOrder);
            for (com.termux.app.controlbar.dock.DockItem item
                    : com.termux.app.controlbar.dock.StatusPieces.expandAll(row.itemsOf(0))) {
                if (!item.isBlock() || item.first() < 0 || item.end() > mButtonRows.cells()) continue;
                com.termux.app.controlbar.dock.DockGrid.Span span = along.span(item);
                switch (item.block()) {
                    case PLACE:
                        placeLine(rows, RAIL_PLACE, true, centre, tool, span.from, span.to);
                        break;
                    case MARKS:
                        // Beside a Workspace's capsule its pips stand there.
                        if (capsule) break;
                        mStripBandFrom = centre - tool / 2f;
                        mStripBandTo = centre + tool / 2f;
                        placeLine(rows, RAIL_MARKS, true, centre, tool, span.from, span.to);
                        break;
                    case PINNED_APPS:
                        placeLine(rows.withToolsOnly(ControlBarTool.PINNED_APPS), RAIL_TOOLS, true, centre, tool,
                            span.from, span.to);
                        break;
                    case READINGS:
                        placeLine(rows, RAIL_READING, true, centre, tool, span.from, span.to);
                        break;
                    case AZ:
                        break;
                    default:
                        placeBlock(rows, item.block(), x, right, span.from, span.to, cardPad, tool, capsule, 1f);
                        if (StatusItemCells.holds(item.block())) {
                            mStatusItems.sizeLast(item.block(), item.width(), item.height());
                        }
                        break;
                }
            }
            x = right;
        }
        // The columns' band is where buttons take a press, all along the rail.
        if (x > cardPad) mButtonsAbove.set(cardPad, top, x, bottom);
        updateCapsuleRadii();
        if (!mButtonItems.isEmpty()) mButtonDrawer.prepare(mButtonItems, mButtonCells);
    }

    /** The one-zone lines a rail column places a block as ({@link #placeLine}). */
    private static final List<ControlBarRows.Zone> RAIL_PLACE = Collections.singletonList(ControlBarRows.Zone.PLACE);
    private static final List<ControlBarRows.Zone> RAIL_MARKS = Collections.singletonList(ControlBarRows.Zone.MARKS);
    private static final List<ControlBarRows.Zone> RAIL_TOOLS = Collections.singletonList(ControlBarRows.Zone.TOOLS);
    private static final List<ControlBarRows.Zone> RAIL_READING = Collections.singletonList(ControlBarRows.Zone.READING);

    /** Where the status block just placed ends as drawn, px; NaN when it drew nothing. */
    private float statusDrawnEnd(@NonNull com.termux.app.controlbar.dock.DockBlock block, boolean capsule) {
        switch (block) {
            case PLACE:
                return mBadge.isEmpty() ? Float.NaN : mBadge.right;
            case MARKS:
                // Beside a Workspace's capsule the pips stand in it: the marks' span draws nothing.
                if (capsule || mStrip.count() <= 0) return Float.NaN;
                // A folded item ends at its "+n".
                return mMarksMore.isEmpty() ? mStripStart + mStrip.packedLength() : mMarksMore.right;
            case READINGS:
                return mReading.isEmpty() ? Float.NaN : mReading.right;
            default:
                return Float.NaN;
        }
    }

    /**
     * One block of a grid row in its span: {@code from} to {@code to} along the row, {@code top}
     * to {@code bottom} across it.
     */
    private void placeBlock(@NonNull ControlBarRows rows, @NonNull com.termux.app.controlbar.dock.DockBlock block,
                            float from, float to, float top, float bottom, float cardPad, float tool,
                            boolean capsule, float appsScale) {
        float centre = (top + bottom) / 2f;
        float room = Math.max(0f, to - from);
        float badge = dp(BADGE_HEIGHT_DP);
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
            case READINGS: {
                mReadingLineRoomPx = room;
                // The span is the readings' whole room: what does not fit it whole gives way (ReadingFit).
                boolean wantValues = valuesWantedIn();
                if (wantValues) mValueTextPx = valueTextWidth();
                float density = dp(1f);
                mReadingFit.decide(room, density, ReadingGlyphLayout.weatherWidthPx(density, mWeatherTextPx),
                    wantValues ? ReadingDetail.valuePx(true, density, mValueTextPx) : 0f,
                    dp(ReadingPill.END_PAD_DP), mGlyphs == null || mGlyphs.cpuOn(),
                    mGlyphs == null || mGlyphs.ramOn(), mGlyphs == null || mGlyphs.batteryOn());
                mReadingDrawer.setFit(mReadingFit.cpu, mReadingFit.ram, mReadingFit.battery);
                // Calm draws its own line, so it is fitted by its own widths, not the glyphs'.
                if (mGlyphs != null && mReadingDrawer.calm() && !mKit.form.isRail()) {
                    mReadingDrawer.fitCalm(mGlyphs, mWeatherTextPx, room, dp(ReadingPill.END_PAD_DP));
                }
                mValuesShown = wantValues && mReadingFit.values;
                mReadingDrawer.setValuePx(valuePx());
                if (mGlyphs != null && mReadingShown) mGlyphs.setValues(mValuesShown || mReadingDrawer.calm());
                mReadingPlacedPx = readingRowLength(mReadingValue);
                float length = Math.min(room, mReadingPlacedPx);
                mReading.set(to - length, centre - badge / 2f, to, centre + badge / 2f);
                mPillGapPx = ControlBarPlacement.edgeGapPx(cardPad, bottom - top, badge);
                break;
            }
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
                float cell = rows.home ? mMarks.segmentCellPx(rows.homePageMarks()) : pipCell();
                float markGap = dp(MARK_GAP_DP);
                if (!rows.home) {
                    // A Workspace's window marks: as many as the item holds, the rest a "+n" after them.
                    WindowPips.Fold fold = WindowPips.fold(shown, rows.litIndex(), room, cell, markGap);
                    mPipFirst = fold.first;
                    shown = fold.shown;
                    if (fold.hidden != mMarksHidden || mMarksMoreLabel.isEmpty()) {
                        mMarksMoreLabel = fold.hidden > 0 ? WorkspaceCapsuleDrawer.moreLabel(fold.hidden) : "";
                    }
                    mMarksHidden = fold.hidden;
                    // The folded windows' state shows on the "+n", as on the capsule's.
                    WindowStateMark hiddenState = WindowStateMark.NONE;
                    for (int i = 0; i < rows.marks.size(); i++) {
                        if (i >= fold.first && i < fold.first + fold.shown) continue;
                        hiddenState = WindowStateMark.fold(hiddenState, rows.marks.get(i).state);
                    }
                    mMarksMoreState = hiddenState;
                    if (fold.hidden > 0) {
                        float at = from + fold.shown * (cell + markGap);
                        mMarksMore.set(at, top, Math.min(to, at + cell), bottom);
                        mStripRoom = Math.max(0f, at - markGap - from);
                    }
                }
                mStrip = new MarkStrip(shown, cell, markGap, mStripRoom);
                break;
            }
            case PINNED_APPS:
                // The deck fills its span: no leading tools and no tools pill of its own (the
                // layout's buttons beside it are those).
                // The Most-used page stays in place when the block's capacity changes (spec "Rows × columns").
                boolean onMostUsed = mDeck.isMostUsedPage(mAppPage);
                mDeck.place(from, to, top, bottom, tool, dp(INNER_GAP_DP), 0, 0, mPinCount,
                    mKit.density, mAppsPerPage, carryHoldsDeck() ? 0 : mPinned.size() - mPinCount,
                    appsScale);
                followDeckPage(onMostUsed);
                followDeckCorner();
                if (mDeckOpenCell) mDeck.spread(mPinCount + 1);
                settleDeck();
                break;
            default:
                // A status item of its own stands in its cells; anything else has no place here.
                if (StatusItemCells.holds(block)) mStatusItems.add(block, from, top, to, bottom);
                break;
        }
    }

    /**
     * Moves the tool actions among the button items from {@code from} on into {@code cells} and
     * {@code order}, left to right: a tool's button is the tool's own cell, with every gesture it has.
     */
    private void takeToolButtons(int from, @NonNull List<RectF> cells, @NonNull List<ControlBarTool> order) {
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
            // As tall as a tool across its row, as the fixed rows' tools are; its cells along it.
            RectF cell = mButtonCells.remove(k);
            float half = Math.min(dp(TOOL_DP), cell.height()) / 2f;
            float centre = cell.centerY();
            cell.top = centre - half;
            cell.bottom = centre + half;
            cells.add(cell);
            order.add(each);
            // A Label is the tool cell's face; the gestures stay the tool's.
            String label = DockButtonLook.toolCellLabel(button);
            if (label != null) {
                mToolLabels.put(each, mButtonDrawer.toolLabel(button, label,
                    Math.max(1, Math.round(cell.width() - dp(INNER_GAP_DP)))));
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

    private static boolean containsItem(@NonNull List<com.termux.app.controlbar.dock.DockItem> items,
                                        @NonNull com.termux.app.controlbar.dock.DockItem item) {
        for (int i = 0; i < items.size(); i++) if (items.get(i) == item) return true;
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
        // The square reel turns the way the places stand: up and down under Below Home, sideways
        // under Beside Home (and down the landscape rail).
        mReelDrawer.place(mReelBlock, item.width(), item.height(),
            mKit.form.isRail() || mListener.placesSideways(), getLayoutDirection() == LAYOUT_DIRECTION_RTL);
        mBadge.set(mReelDrawer.rect());
        mPlace.unfitBadge();
        int first = mListener.placeFirst();
        int count = Math.max(1, Math.max(first, mListener.placeLast()) - first + 1);
        mReelDrawer.setStations(first, count);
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

    /** Whether the reel may travel to a new place: animations are on and the bar is on screen. */
    private boolean reelMayTravel() {
        Context context = getContext();
        return isAttachedToWindow() && getHeight() > 0 && ValueAnimator.areAnimatorsEnabled()
            && !com.termux.app.AnimationSpeed.isOff(context) && !ReducedMotion.isEnabled(context);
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
        RectF reel = mReelDrawer.rect();
        if (reel.isEmpty()) return;
        int pad = Math.round(dp(2f));
        int top = Math.round(contentTopPx());
        int left = (int) reel.left - pad;
        int upper = (int) reel.top + top - pad;
        int right = (int) Math.ceil(reel.right) + pad;
        int lower = (int) Math.ceil(reel.bottom) + top + pad;
        if (onAnimation) postInvalidateOnAnimation(left, upper, right, lower);
        else invalidate(left, upper, right, lower);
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
        if (mReelDrawer.flat()) {
            // Every place in a row or column is there to tap: nothing turns, and a finger that
            // slid is no tap and no hold.
            if (!mReelDragged && Math.abs(along) >= Math.max(mTouchSlop, dp(WorkspaceReelGeometry.TAP_SLOP))) {
                mReelDragged = true;
                removeCallbacks(mHold);
            }
            return;
        }
        if (!mReelDragged) {
            if (Math.abs(along) < Math.max(mTouchSlop, dp(WorkspaceReelGeometry.TAP_SLOP))) return;
            mReelDragged = true;
            removeCallbacks(mHold);
            mReel.dragStart();
        }
        mReel.dragTo(along / mReelDrawer.unit(), mReelDrawer.dir());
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
            goToStation(station);
            return true;
        }
        return false;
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
        if (station != reelFrontStation() && !mListener.onPlaceLevel(mListener.placeFirst() + station)) {
            mReel.cancel(reelFrontStation());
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
        // A Status stands for each piece it shows: the bar draws them (placeGrid).
        int piece = com.termux.app.controlbar.dock.StatusPieces.pieceOf(block);
        if (piece != 0) {
            for (java.util.List<com.termux.app.controlbar.dock.DockItem> page : row.pages()) {
                for (com.termux.app.controlbar.dock.DockItem item : page) {
                    if (item.block() == com.termux.app.controlbar.dock.DockBlock.STATUS
                        && com.termux.app.controlbar.dock.StatusPieces.has(item.pieces(), piece)) {
                        return true;
                    }
                }
            }
        }
        for (com.termux.app.controlbar.dock.DockItem item : row.itemsOf(0)) {
            if (item.isBlock() && item.block() == block) return true;
        }
        return false;
    }

    /** Whether the layout in front says where Home's letters stand ({@link DockButtonRows#azOwned}). */
    boolean layoutOwnsAz() {
        return !mButtonRows.staged() && mButtonRows.azOwned();
    }

    /** Whether the layout in front shows its A–Z strip while {@code typing}. */
    boolean layoutShowsAz(boolean typing) {
        return mButtonRows.azStripShown(typing);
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
        mDownStart = DockSwipePolicy.Start.KEY;
        mDownKeyUp = item.button().up() != null;
        DockButtonPress press = new DockButtonPress(item.button(),
            !DockButtonLook.dimmed(item.button(), mKeyTarget));
        // A dimmed button (nothing to act on) does nothing at all: no plate, no haptic.
        if (!press.usable()) return;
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
        if (press == null) return;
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
                return;
            }
        }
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
        boolean shown = mButtonPressed >= 0;
        mButtonPress = null;
        mButtonPressed = -1;
        if (shown) invalidate();
    }

    private void onButtonHold() {
        DockButtonPress press = mButtonPress;
        if (press == null) return;
        mDownHeld = true;
        DockButtonPress.Fire fire = press.hold();
        fireButton(press, fire);
        if (fire == DockButtonPress.Fire.TAP && press.repeating()) {
            performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK);
            mMainHandler.postDelayed(mButtonRepeat,
                com.termux.app.terminal.extrakeys.ExtraKeyPressPolicy.REPEAT_INTERVAL_MS);
        }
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
        if (act != null) mListener.onDockAct(act, fire == DockButtonPress.Fire.LOCK);
    }

    /**
     * Places one button row from {@code top} to {@code bottom}: the page in front of a row that
     * turns ({@link DockPages}), a row that stays its first. While a swipe turns the pages, a
     * turning row's page in front and its neighbours go to the turning lists instead, each a
     * row's span along from the next, so the swipe only translates them.
     */
    private void placeRow(@NonNull com.termux.app.controlbar.dock.DockRow row, float left, float right,
                          float top, float bottom, float gap) {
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
                mButtonRows.place(row, page, left + off, right + off, top, bottom, gap, mTurnItems, mTurnCells,
                    mTurnPills);
                mButtonRows.placeDividers(row, page, left + off, right + off, top, bottom, gap,
                    dp(DockButtonLook.DIVIDER_WIDTH_DP), dp(DockButtonLook.DIVIDER_INSET_DP), mTurnDividers);
            }
            return;
        }
        mButtonRows.place(row, DockPages.rowPage(row, mDockPage), left, right, top, bottom, gap, mButtonItems,
            mButtonCells, mButtonPills);
        mButtonRows.placeDividers(row, DockPages.rowPage(row, mDockPage), left, right, top, bottom, gap,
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
    /** The press went down on a turning row: a sideways move past the slop turns the pages. */
    private boolean mDownOnTurning;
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
        mTurnDrawer.prepare(mTurnItems, mTurnCells);
        invalidate();
    }

    private void trackTurn(float x) {
        mTurnPos = DockPages.dragPosition(mDockPage, x - mTurnStartX, mTurnSpanPx, mDockPages);
        invalidate();
    }

    /** The finger let go at {@code x}: the rows settle on the nearer page, or one along on a fling. */
    private void endTurn(float x, long eventTime) {
        settleTurn(DockPages.settle(mDockPage, x - mTurnStartX, mTurnSpanPx, eventTime - mRowsDownTime,
            mTouchSlop, mDockPages));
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
            mButtonDrawer.drawPills(canvas, mTurnPills);
            mButtonDrawer.drawDividers(canvas, mTurnDividers);
            mTurnDrawer.draw(canvas, mTurnItems, mTurnCells, mTurnPills, mModifierLooks, mKeyTarget, mButtonArt, -1);
            canvas.restoreToCount(save);
        }
        if (mTurnDotsAlpha > 0f && mDockPages > 1 && !mTurnBands.isEmpty()) {
            mButtonDrawer.drawPageDots(canvas, (mTurnLeft + mTurnRight) / 2f, mTurnDotsY, mDockPages,
                mTurning ? mTurnPos : mDockPage, mTurnDotsAlpha);
        }
    }

    private boolean onButtonRows(float y) {
        return (!mButtonsAbove.isEmpty() && y >= mButtonsAbove.top && y < mButtonsAbove.bottom)
            || (!mButtonsBelow.isEmpty() && y >= mButtonsBelow.top && y < mButtonsBelow.bottom);
    }

    /**
     * Places the button rows of one band from {@code top} down, between the card's sides, and
     * returns where the band ends.
     */
    private float placeButtonBand(@NonNull List<com.termux.app.controlbar.dock.DockRow> rows, float top,
                                  float left, float right, @NonNull RectF band) {
        if (rows.isEmpty()) return top;
        float gap = dp(DockButtonRows.ROW_GAP_DP);
        float y = top;
        for (com.termux.app.controlbar.dock.DockRow r : rows) {
            // A band of buttons is its lines tall (DockBands), as the measure pass counts it.
            float row = dp(mButtonRows.buttonRowDp(r));
            placeRow(r, left, right, y, y + row, dp(DockButtonRows.CELL_GAP_DP));
            y += row + gap;
        }
        band.set(left, top, right, y);
        return y;
    }

    /** The reflections' strength under the deck's apps, 0 (off) to 100 (#501); never moves a bound. */
    void setReflection(int strength) {
        mDeckDrawer.setReflectionStrength(strength);
        invalidate();
    }

    /** The most apps a deck page holds here as last placed; 0 before the deck was placed. */
    int appsPerPageCapacity() {
        return mDeck.capacity;
    }

    /** Whether the values stand beside the glyphs now. */
    boolean valuesShown() {
        return mValuesShown;
    }

    /** How far each glyph's cell grows for its value now; 0 while the glyphs stand alone. */
    private float valuePx() {
        return ReadingDetail.valuePx(mValuesShown, dp(1f), mValueTextPx);
    }

    /** Whether values are wanted and could stand along a grid span's row (the span's room decides in {@link ReadingFit}). */
    private boolean valuesWantedIn() {
        return mValuesWanted && !mKit.form.isRail() && mReadingShown && glyphsShown() && !mReadingDrawer.calm();
    }

    /**
     * Decides whether the values stand ({@link ReadingDetail#showValues}): along a row, on the line
     * holding the reading, when the pill with values at its compact spread fits what the line's
     * other zones and its filling zone's wanted length leave.
     */
    private boolean valuesFit(@NonNull ControlBarRows rows, @NonNull List<List<ControlBarRows.Zone>> lines,
                              float linePx) {
        if (!mValuesWanted || mKit.form.isRail() || !mReadingShown || !glyphsShown()
            || mReadingDrawer.calm()) return false;
        mValueTextPx = valueTextWidth();
        float density = dp(1f);
        float design = dp(mKit.form == ControlBarForm.TWO_ROWS ? READING_WIDTH_DP : READING_COMPACT_DP);
        float pill = ReadingSpread.pillWidthPx(design, density,
            ReadingGlyphLayout.weatherWidthPx(density, mWeatherTextPx), 1f, dp(ReadingPill.END_PAD_DP),
            ReadingDetail.valuePx(true, density, mValueTextPx), mGlyphs);
        float tool = dp(TOOL_DP);
        for (List<ControlBarRows.Zone> line : lines) {
            if (!line.contains(ControlBarRows.Zone.READING)) continue;
            int fill = line.lastIndexOf(ControlBarRows.Zone.TOOLS);
            if (fill < 0) fill = line.lastIndexOf(ControlBarRows.Zone.MARKS);
            float others = 0f;
            float fillWant = 0f;
            for (int i = 0; i < line.size(); i++) {
                ControlBarRows.Zone zone = line.get(i);
                if (zone == ControlBarRows.Zone.READING) continue;
                if (i == fill) fillWant = fillWantPx(rows, zone, tool);
                else others += zoneLength(rows, zone, false, tool);
            }
            return ReadingDetail.showValues(true, false, pill,
                ReadingDetail.roomPx(linePx, others, fillWant, line.size(), dp(INNER_GAP_DP)));
        }
        return false;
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

    /** The widest value ({@link ReadingDetail#WIDEST}) at the reading's size, in tabular figures. */
    private float valueTextWidth() {
        String was = mKit.text.getFontFeatureSettings();
        mKit.text.setFontFeatureSettings(ReadingDetail.TABULAR);
        float width = readingTextWidth(ReadingDetail.WIDEST);
        mKit.text.setFontFeatureSettings(was);
        return width;
    }

    /** Whether the pill shows the glyph cluster now. */
    private boolean glyphsShown() {
        return ReadingDrawer.glyphsShown(mReadingValue, mGlyphs);
    }

    boolean readingShown() {
        return mReadingShown;
    }

    @Nullable
    ReadingValue readingValue() {
        return mReadingValue;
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
        mPinned = new ArrayList<>(apps);
        mPinCount = 0;
        while (mPinCount < mPinned.size() && !mPinned.get(mPinCount).mostUsed) mPinCount++;
        mArtFeed.setApps(mPinned);
        // Pins picked into Home's carry stay empty in the places they now stand.
        if (!mPickedPins.isEmpty()) syncPickedPins();
        askBead();
        mDeckDrawer.invalidateContent();
        place();
        invalidate();
    }

    /** Whether the apps area can show the terminal's app search matches: the pins' place is on this bar. */
    boolean canShowSearchResults() {
        // On its grid the pins' place is the app deck, wherever the layout put it, or nowhere.
        if (placement() == DockPlacement.Case.CHANGED) {
            return gridShows(com.termux.app.controlbar.dock.DockBlock.PINNED_APPS);
        }
        return mSearchBaseRows != null || (mRows != null
            && (mRows.tools.contains(ControlBarTool.PINNED_APPS) || terminalFront(mRows)));
    }

    /**
     * A Workspace whose focused window is a terminal: there the typed word is a shell's, and the
     * tools row can give way to the matches. A Linux window takes the keys itself.
     */
    private static boolean terminalFront(@NonNull ControlBarRows rows) {
        return !rows.home && !rows.folded() && !rows.tools.contains(ControlBarTool.MOUSE_MODE);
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
                // A Workspace's tools row is replaced by the apps row: the same row, other cells.
                if (mRows != null && !mRows.tools.contains(ControlBarTool.PINNED_APPS)) {
                    mSearchBaseRows = mRows;
                    mRows = mRows.withToolsOnly(ControlBarTool.PINNED_APPS);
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
        if (mSearchBaseRows != null) {
            mRows = mSearchBaseRows;
            mSearchBaseRows = null;
            mPinFit = 0;
        }
        mAppPage = mSavedAppPage;
        mRunPage = mSavedRunPage;
        stopPageAnimation();
        applyPinnedApps(base);
        return 0;
    }

    /** Whether the terminal's app search matches stand in the pins' place, for tests. */
    boolean searchShown() {
        return mSearchShown;
    }

    /** How many pins the bar holds, apps and folders; the Most-used apps are not counted. */
    int pinnedAppCount() {
        return mPinCount;
    }

    /** How many apps the deck draws: the pins and the Most-used apps one page holds. */
    private int deckAppCount() {
        return mDeckShown ? mPinCount + mDeck.trailing : mPinned.size();
    }

    /** The packages whose pinned icons carry a notification dot; empty while dots are off. */
    public void setDotPackages(@NonNull Set<String> packages) {
        if (mDotPackages.equals(packages)) return;
        mDotPackages = packages.isEmpty() ? Collections.emptySet() : new HashSet<>(packages);
        askBead();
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

    /** The layer now, for tests. */
    int tint() {
        return mTint;
    }

    /** The bar's inks: {@code ink} for marks and tools, {@code accent} for what is lit. */
    /** The ink alone, the accent kept: a crossing's blend, set on its frames, allocating nothing. */
    public void setInk(int ink) {
        if (mKit.ink == ink) return;
        mKit.ink = ink;
        mKit.capsuleBacking = ReadingPill.backingColor(ink);
        mPlaceBacking = PlacePill.backingColor(mKit.ink, mKit.accent, PLACE_TARGET);
        invalidate();
    }

    public void setInks(int ink, int accent) {
        refreshSchemeRoles();
        // The clock's face takes the ink at rest only: a crossing's blended inks would remake it each frame.
        if (mClockArt != null && mClockArt.setInk(ink)) invalidate();
        if (mKit.ink == ink && mKit.accent == accent) return;
        boolean accentChanged = mKit.accent != accent;
        mKit.ink = ink;
        mKit.accent = accent;
        // The pills draw their content in this ink from the row, a sibling of the bar.
        if (mFoldRow != null) mFoldRow.invalidate();
        mKit.capsuleBacking = ReadingPill.backingColor(ink);
        mPlaceBacking = PlacePill.backingColor(mKit.ink, mKit.accent, PLACE_TARGET);
        if (accentChanged) {
            // The bead and the plain dot wear the accent: the deck is recorded again.
            askBead();
            mDeckDrawer.invalidateContent();
        }
        invalidate();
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

    /** Lights {@code tool} (null for none): its icon wears the accent over a faint accent cell. */
    public void setLitTool(@Nullable ControlBarTool tool) {
        if (mLitTool == tool) return;
        mLitTool = tool;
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

    /** Whether the bar stands flush with the screen's bottom: its bottom corners are square. */
    public void setFlush(boolean flush) {
        if (mFlush == flush) return;
        mFlush = flush;
        updateCapsuleRadii();
        invalidateOutline();
    }

    /** Whether the bar has a Switcher: the badge's tap and the bar's "Workspace list" action open it. */
    public void setListEnabled(boolean enabled) {
        if (mListEnabled == enabled) return;
        mListEnabled = enabled;
        if (enabled) {
            mListActionId = ViewCompat.addAccessibilityAction(this,
                getContext().getString(R.string.control_bar_workspace_list), (v, args) -> {
                    mListener.onListHeldOpen();
                    return true;
                });
        } else if (mListActionId != View.NO_ID) {
            ViewCompat.removeAccessibilityAction(this, mListActionId);
            mListActionId = View.NO_ID;
        }
    }

    /**
     * Edit mode's tap: while {@code tap} is set, a tap on the bar calls it and no mark, tool,
     * pinned app or reading answers (they would act while the bar is being edited); null stops.
     */
    /** A tap on the staged Dock while edit mode listens ({@link #setEditTap}): it runs the edit tap. */
    private void stagedEditTap(@NonNull MotionEvent event) {
        Runnable tap = mEditTap;
        if (tap == null) return;
        switch (event.getActionMasked()) {
            case MotionEvent.ACTION_DOWN:
                mDownX = event.getX();
                mDownY = event.getY();
                mEditTapLive = true;
                break;
            case MotionEvent.ACTION_MOVE:
                if (Math.hypot(event.getX() - mDownX, event.getY() - mDownY) > mTouchSlop) mEditTapLive = false;
                break;
            case MotionEvent.ACTION_UP:
                if (mEditTapLive) tap.run();
                mEditTapLive = false;
                break;
            default:
                mEditTapLive = false;
                break;
        }
    }

    public void setEditTap(@Nullable Runnable tap) {
        mEditTap = tap;
        mTouch = TOUCH_NONE;
        removeCallbacks(mHold);
    }

    /** The card's corner radius; its glass is the background the controller sets. */
    public void setCornerRadiusPx(float radiusPx) {
        if (mCornerPx == radiusPx) return;
        mCornerPx = radiusPx;
        updateCapsuleRadii();
        invalidateOutline();
        // The Workspaces capsule and the folded tabs nest their corners in the card's.
        invalidate();
    }

    /** The band at the card's bottom Home's A–Z letters stand in (a row of the card), px; 0 for none. */
    private int mAzBandPx;

    /**
     * Keeps {@code px} at the card's bottom, above its padding, for Home's A–Z letters (their own
     * view, laid out over it); the rows share what is left. 0 gives it back.
     */
    public void setAzBandPx(int px) {
        int band = Math.max(0, px);
        if (band == mAzBandPx) return;
        // Home's A–Z row comes and goes with Home: part of the place move, whose record stands.
        if (!placeMoving(android.view.animation.AnimationUtils.currentAnimationTimeMillis())) snapshotForMorph();
        mAzBandPx = band;
        retargetMorph(true);
        place();
        invalidate();
    }

    /** The band kept for Home's A–Z letters, px. */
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
            return;
        }
        ControlBarRows rows = mRows;
        ControlBarPlacement.Place place = ControlBarPlacement.Place.of(rows == null || rows.home);
        boolean az = mAzBandPx > 0;
        ControlBarMorph.State before = mMorphState;
        mMorphState = state;
        mRoomPx = Math.round(ControlBarMorph.roomDp(state, place, az, mStatusInDock,
            shownButtonRowsDp(), layoutDp(placedTyping())) * mKit.density);
        // The palette's px stand above the room as they are: the palette's own number.
        int target = mRoomPx + (state.holdsPalette() && mPalettePx > 0f
            ? Math.round(mPalettePx) + paletteClearPx() : 0);
        if (target == mTargetPx && mMorph != null) {
            if (before != state) notifyMorphBounds();
            return;
        }
        mTargetPx = target;
        long now = android.view.animation.AnimationUtils.currentAnimationTimeMillis();
        if (mMorph == null) {
            mMorph = new ControlBarMorph.Run(target);
        } else {
            // Home's two rows and its keyboard row are the fold's, which rides the keyboard: the
            // morph lands at once. A morph out of the fold (the palette) starts where it is drawn.
            boolean fold = foldState(before) && foldState(state);
            if (!fold && foldState(before) && mMorph.doneAt(now)) {
                mMorph = new ControlBarMorph.Run(ControlBarFold.heightPx(twoRowsRoomPx(),
                    appRowRoomPx(), mFold));
            }
            // The fail-safe: no frames to run on (animators off, not in a window), it lands now.
            boolean moving = placeMoving(now);
            boolean jump = fold || !isAttachedToWindow() || getHeight() <= 0
                || !ValueAnimator.areAnimatorsEnabled() || ReducedMotion.isEnabled(getContext())
                || (moving && mPlaceFade);
            // Between Home and a Workspace the dock's height runs on the emphasized curve (#489).
            mMorph.retarget(target, now, jump, moving ? PlaceMorph.CURVE : null);
            if (jump) endMorphDrawing();
            if (!mMorph.doneAt(now)) postMorphFrame();
        }
        invalidateOutline();
        notifyMorphBounds();
    }

    /**
     * The bounds the layout gives the bar's row now, px: the larger of the morph's two ends
     * while it runs, its target at rest; -1 for a rail (the layout's own thickness).
     */
    public int morphBoundsPx() {
        if (mMorph == null) return -1;
        long now = android.view.animation.AnimationUtils.currentAnimationTimeMillis();
        if (folding(now)) {
            return (int) Math.ceil(ControlBarFold.boundsPx(twoRowsRoomPx(), mTargetPx, mFold,
                mForm == ControlBarForm.ONE_ROW));
        }
        return (int) Math.ceil(mMorph.boundsPx(now));
    }

    /** The outline's drawn height now, px: the view's height at rest or for a rail. */
    private float outlineHeightPx() {
        if (mMorph == null) return getHeight();
        long now = android.view.animation.AnimationUtils.currentAnimationTimeMillis();
        if (folding(now)) return ControlBarFold.heightPx(twoRowsRoomPx(), appRowRoomPx(), mFold);
        return mMorph.heightAt(now);
    }

    // ---- the keyboard fold (ControlBarFold) -----------------------------------------------------

    /** The state the morph last stood for; null before the first. */
    @Nullable private ControlBarMorph.State mMorphState;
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

    /** The fold as last ridden, for tests. */
    float fold() {
        return mFold;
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
            ControlBarPlacement.Place.HOME, mAzBandPx > 0, mStatusInDock, shownButtonRowsDp(),
            layoutDp(placedTyping())) * mKit.density);
    }

    /** The app row's room on Home, px: the fold's folded end. */
    private int appRowRoomPx() {
        return Math.round(ControlBarMorph.roomDp(ControlBarMorph.State.KEYBOARD_UP,
            ControlBarPlacement.Place.HOME, mAzBandPx > 0, mStatusInDock, shownButtonRowsDp(),
            layoutDp(placedTyping())) * mKit.density);
    }

    /** Whether the cells stand in Home's two rows (the top row there, or folded away). */
    private boolean homePlaced() {
        return mRows != null && mRows.home && mKit.form == ControlBarForm.TWO_ROWS;
    }

    /**
     * How far the top row is folded as drawn: the fold on Home's rows; folded under the palette,
     * which stands in the keyboard's row; 0 anywhere else (a Workspace has no fold).
     */
    private float drawnFold() {
        // A layout on its grid has no fold: its blocks stand in any row, and the room morphs.
        if (!homePlaced() || placement() == DockPlacement.Case.CHANGED) return 0f;
        if (mMorphState == ControlBarMorph.State.PALETTE_OPEN) return 1f;
        return mFold;
    }

    /**
     * Whether the top row takes touches: everywhere but Home's keyboard row, where it has folded
     * away. Touches read the settled form, never a fold mid-way.
     */
    private boolean topRowLive() {
        if (!homePlaced() || placement() == DockPlacement.Case.CHANGED) return true;
        return mForm == ControlBarForm.TWO_ROWS && mMorphState != ControlBarMorph.State.PALETTE_OPEN;
    }

    /** The palette's part of the outline drawn now, above the row, px: what the palette fills. */
    public float paletteDrawnPx() {
        if (mMorph == null) return 0f;
        return ControlBarMorph.paletteDrawnPx(outlineHeightPx(), mRoomPx, paletteClearPx());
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

    /** The row's top in the view, px: the cells stand bottom-anchored in the state's room. */
    float contentTopPx() {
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
        if (shrinks) notifyMorphBounds();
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
    }

    private void endMorphDrawing() {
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
    @NonNull private final Paint mPlaceThumbPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    /** What drawContent's pill draws: its own track and thumb, and its lit pip's share of the on-accent ink. */
    private boolean mPillChrome = true;
    private float mPillLitInk = 1f;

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
            return PlaceMorph.pagesPill(mStrip, mStripStart, mStripBandFrom, mStripBandTo,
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
        mPlaceThumbPaint.setColor(mKit.accent);
        canvas.drawRoundRect(mPillRect, corner, corner, mPlaceThumbPaint);
    }

    /**
     * Records what the bar shows now, once, so the next state's parts fade in over it. A software
     * build (below Android 10) has no node to record into: the arriving parts show at once.
     */
    private void snapshotForMorph() {
        if (android.os.Build.VERSION.SDK_INT < android.os.Build.VERSION_CODES.Q || mRows == null
            || getWidth() <= 0 || getHeight() <= 0 || !isAttachedToWindow()) {
            mSnapShown = false;
            return;
        }
        if (mSnapNode == null) mSnapNode = new android.graphics.RenderNode("control-bar-leaving");
        android.graphics.RenderNode node = (android.graphics.RenderNode) mSnapNode;
        int room = contentHeightPx();
        node.setPosition(0, 0, getWidth(), room);
        android.graphics.RecordingCanvas canvas = node.beginRecording(getWidth(), room);
        try {
            drawContent(canvas);
        } finally {
            node.endRecording();
        }
        mSnapRoomPx = room;
        mSnapShown = true;
    }

    // ---- placing ---------------------------------------------------------------------------------

    @Override
    protected void onSizeChanged(int w, int h, int oldw, int oldh) {
        super.onSizeChanged(w, h, oldw, oldh);
        place();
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
    }

    private void placeCells() {
        int width = getWidth();
        int height = contentHeightPx();
        mToolCells.clear();
        mToolOrder.clear();
        mToolLabels.clear();
        mPinnedCells.clear();
        mRunMore.setEmpty();
        mRunPages = 1;
        mPlace.clearBadge();
        mReelSeen = mReelOn;
        mReelOn = false;
        mReelDrawer.rect().setEmpty();
        mReading.setEmpty();
        mStatusItems.clear();
        mStrip = new MarkStrip(0, 0f, 0f, 0f);
        mStripRoom = 0f;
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
        mMarksHidden = 0;
        mMarksMoreState = WindowStateMark.NONE;
        mCapsuleGapPx = 0f;
        mCapsuleRadiusPx = -1f;
        mPillGapPx = 0f;
        mReadingLineRoomPx = 0f;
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
        mButtonsAbove.setEmpty();
        mButtonsBelow.setEmpty();
        mStageRowRects.clear();
        mTopRowTopPx = 0f;
        ControlBarRows rows = placedRows();
        if (rows == null || width <= 0 || height <= 0) return;
        // A layout the user changed stands on its grid; an empty one places nothing (no room).
        DockPlacement.Case placement = placement();
        if (placement == DockPlacement.Case.EMPTY) return;
        if (placement == DockPlacement.Case.CHANGED) {
            if (mKit.form.isRail()) placeGridRail(rows, width, height);
            else placeGrid(rows, width);
            return;
        }
        List<List<ControlBarRows.Zone>> lines = ControlBarRows.lines(rows, mKit.form, mReadingShown,
            mStatusInDock);
        // Rows share the height between the card's padding, each zone on its row's centre; Home's
        // A–Z letters, when they are a row of the card, take the band above the bottom padding.
        float cardPad = dp(ControlBarPlacement.PAD_DP);
        float side = dp(SIDE_PAD_DP);
        // Two rows are Placement's own heights (the bar is laid out to their sum), Home's app row
        // alone among them (status out of the dock); one row is the room.
        boolean tall = mKit.form == ControlBarForm.TWO_ROWS;
        ControlBarPlacement.Place place = ControlBarPlacement.Place.of(rows.home);
        // The layout's button rows stand above and under the shipped rows (none on a rail yet);
        // the shipped rows keep their own heights between them.
        boolean buttons = !mKit.form.isRail();
        float aboveButtons = buttons ? dp(mButtonRows.aboveDp(placedTyping())) : 0f;
        float belowButtons = buttons ? dp(mButtonRows.belowDp(placedTyping())) : 0f;
        float shared = Math.max(0f, height - mAzBandPx - 2 * cardPad - aboveButtons - belowButtons)
            / lines.size();
        if (!mKit.form.isRail()) {
            // Only the top row holds the badge and the reading (one line in every form), so one gap.
            for (List<ControlBarRows.Zone> line : lines) {
                if (!lineHasPills(line)) continue;
                float row = lineRowPx(line, tall, place, shared);
                mPillGapPx = ControlBarPlacement.edgeGapPx(cardPad, row, dp(BADGE_HEIGHT_DP));
                if (line.contains(ControlBarRows.Zone.READING)) {
                    mReadingLineRoomPx = width - endGapPx(rows, line, false, cardPad, row)
                        - endGapPx(rows, line, true, cardPad, row);
                }
            }
        }
        updateCapsuleRadii();
        mReadingFit.reset();
        mReadingDrawer.setFit(true, true, true);
        // Values or glyphs, decided before the reading's cell is measured: values only where they fit.
        mValuesShown = valuesFit(rows, lines, mReadingLineRoomPx > 0f ? mReadingLineRoomPx
            : width - 2f * side);
        mReadingDrawer.setValuePx(valuePx());
        if (mGlyphs != null && mReadingShown) mGlyphs.setValues(mValuesShown || mReadingDrawer.calm());
        mReadingPlacedPx = readingRowLength(mReadingValue);
        if (mKit.form.isRail()) {
            // One line down the rail, from its top to its bottom.
            float pad = dp(SIDE_PAD_DP);
            // The rail's inner breadth, between its padding: the band its window pips stand in.
            float inner = Math.max(0f, width - 2 * dp(ControlBarPlacement.PAD_DP));
            float tool = Math.min(dp(TOOL_DP), inner);
            mStripBandFrom = (width - inner) / 2f;
            mStripBandTo = mStripBandFrom + inner;
            for (List<ControlBarRows.Zone> line : lines) {
                placeLine(rows, line, true, width / 2f, tool, pad, height - pad);
            }
            return;
        }
        // Home's folded top row keeps the top of its two rows; the rows above the shipped band
        // stand under it then, so they show inside the folded room (homeTopRowFolded).
        boolean aboveUnderTopRow = homeTopRowFolded();
        float top = aboveUnderTopRow ? cardPad : placeButtonBand(mButtonRows.above(placedTyping()),
            cardPad, side, width - side, mButtonsAbove);
        mTopRowTopPx = top - cardPad;
        for (int i = 0; i < lines.size(); i++) {
            boolean bottomRow = tall && lines.get(i).contains(ControlBarRows.Zone.TOOLS);
            if (bottomRow && aboveUnderTopRow) {
                top = placeButtonBand(mButtonRows.above(placedTyping()), top, side, width - side,
                    mButtonsAbove);
                aboveUnderTopRow = false;
            }
            float row = lineRowPx(lines.get(i), tall, place, shared);
            if (lines.get(i).contains(ControlBarRows.Zone.MARKS)) {
                mStripBandFrom = top;
                mStripBandTo = top + row;
            }
            if (bottomRow && deckForm(rows)) {
                placeDeckLine(rows, lines.get(i), top, top + row, side, width - side);
            } else if (bottomRow) {
                placeCapsuleLine(rows, lines.get(i), top + row / 2f, side, width - side, row, cardPad);
            } else {
                // Each end stands as far from the card's side as its zone does from the top.
                placeLine(rows, lines.get(i), false, top + row / 2f, dp(TOOL_DP),
                    endGapPx(rows, lines.get(i), false, cardPad, row), width - endGapPx(rows, lines.get(i), true, cardPad, row));
            }
            top += row;
        }
        if (buttons) placeButtonBand(mButtonRows.below(placedTyping()), top, side, width - side, mButtonsBelow);
        // A tool's button in a row beside the fixed rows is the tool's own cell too, after the
        // fixed rows' tools, so theirs keep their order.
        takeToolButtons(0, mToolCells, mToolOrder);
        if (!mButtonItems.isEmpty()) mButtonDrawer.prepare(mButtonItems, mButtonCells);
    }

    /**
     * Places a Workspace's bottom row as two matched capsules on one centre line ({@link
     * WorkspaceRow}): the window's tools in the left one, in their stored order, and move and
     * search in the right one. Tools the row has no room for are left out, the window's menu last.
     */
    private void placeCapsuleLine(@NonNull ControlBarRows rows, @NonNull List<ControlBarRows.Zone> zones,
                                  float centre, float start, float end, float rowPx, float cardPadPx) {
        List<ControlBarTool> left = new ArrayList<>(rows.tools.size());
        for (ControlBarTool each : rows.tools) if (each != ControlBarTool.PINNED_APPS) left.add(each);
        int right = 0;
        for (ControlBarRows.Zone zone : zones) {
            if (zone == ControlBarRows.Zone.NAVIGATION || zone == ControlBarRows.Zone.SEARCH) right++;
        }
        WorkspaceRow.Plan plan = WorkspaceRow.plan(start, end, left.size(), right, mKit.density);
        while (left.size() > plan.leftCount) {
            int drop = left.size() - 1;
            while (drop > 0 && left.get(drop) == ControlBarTool.WINDOW_MENU) drop--;
            left.remove(drop);
        }
        float half = plan.targetPx / 2f;
        for (int i = 0; i < left.size(); i++) {
            float x = plan.leftCellStart(i);
            mToolCells.add(new RectF(x, centre - half, x + plan.targetPx, centre + half));
            mToolOrder.add(left.get(i));
        }
        int slot = 0;
        for (ControlBarRows.Zone zone : zones) {
            if (zone != ControlBarRows.Zone.NAVIGATION && zone != ControlBarRows.Zone.SEARCH) continue;
            float x = plan.rightCellStart(slot++);
            mToolCells.add(new RectF(x, centre - half, x + plan.targetPx, centre + half));
            mToolOrder.add(zone == ControlBarRows.Zone.NAVIGATION ? ControlBarTool.NAVIGATION
                : ControlBarTool.SEARCH);
        }
        if (plan.leftCount > 0) mWorkspaceLeft.set(plan.leftStart, centre - half, plan.leftEnd, centre + half);
        if (plan.rightCount > 0) mWorkspaceRight.set(plan.rightStart, centre - half, plan.rightEnd, centre + half);
        mTools.setLitInset(dp(WORKSPACE_LIT_INSET_DP));
        mCapsuleGapPx = ControlBarPlacement.edgeGapPx(cardPadPx, rowPx, plan.targetPx);
        mCapsuleHeightPx = plan.targetPx;
        updateCapsuleRadii();
    }

    /** The height of {@code line}'s row: Placement's own in two rows, else the shared room. */
    private float lineRowPx(@NonNull List<ControlBarRows.Zone> line, boolean tall,
                            @NonNull ControlBarPlacement.Place place, float sharedPx) {
        if (!tall) return sharedPx;
        return dp(line.contains(ControlBarRows.Zone.TOOLS) ? ControlBarPlacement.bottomRowDp(place)
            : ControlBarPlacement.topRowDp(place));
    }

    private static boolean lineHasPills(@NonNull List<ControlBarRows.Zone> line) {
        return line.contains(ControlBarRows.Zone.PLACE) || line.contains(ControlBarRows.Zone.READING);
    }

    /**
     * How far {@code line}'s first (or last) zone stands from the card's edge, px: its side's inset
     * and, for a pill, its top's: a part centred in its row keeps one gap to both. A tools row
     * ({@link ControlBarRows.Zone#TOOLS} in two rows) has its own deck or capsules, and any other
     * zone keeps the side pad.
     */
    private float endGapPx(@NonNull ControlBarRows rows, @NonNull List<ControlBarRows.Zone> line,
                           boolean last, float cardPadPx, float rowPx) {
        ControlBarRows.Zone zone = line.get(last ? line.size() - 1 : 0);
        if (zone != ControlBarRows.Zone.PLACE && zone != ControlBarRows.Zone.READING) return dp(SIDE_PAD_DP);
        // A Workspace's place zone is its capsule, as tall as a tool, not the badge.
        float across = zone == ControlBarRows.Zone.PLACE && !rows.home ? dp(TOOL_DP)
            : zoneAcrossPx(zone, dp(TOOL_DP));
        return ControlBarPlacement.edgeGapPx(cardPadPx, rowPx, across);
    }

    /** The corner the card's top is drawn with at rest, px. */
    private float topCornerPx() {
        return ControlBarMorph.topCornerPx(mCornerPx, getHeight());
    }

    /** The corner the card's bottom is drawn with at rest, px: square while the bar is flush. */
    private float bottomCornerPx() {
        return ControlBarMorph.bottomCornerPx(mFlush, mCornerPx, getHeight());
    }

    /**
     * Sets the badge's, the reading's and a Workspace's capsules' corner from the card's: each is
     * concentric with it at the gap it keeps from the card's edge. Worked out when the bar is
     * placed or its corner set, never per frame.
     */
    private void updateCapsuleRadii() {
        float density = dp(1f);
        // The pills stand in the top corners; the capsules and the deck in the bottom ones.
        float pill = mPillGapPx <= 0f ? -1f
            : ConcentricCorner.radiusPx(topCornerPx(), mPillGapPx, dp(BADGE_HEIGHT_DP), density);
        float capsule = mCapsuleGapPx <= 0f ? -1f
            : ConcentricCorner.radiusPx(bottomCornerPx(), mCapsuleGapPx, mCapsuleHeightPx, density);
        boolean changed = pill != mPillRadiusPx || capsule != mCapsuleRadiusPx;
        mPillRadiusPx = pill;
        mCapsuleRadiusPx = capsule;
        mPlace.setCornerPx(pill);
        mReadingDrawer.setCornerPx(pill);
        // The Workspaces capsule stands in the top corner, like the badge.
        changed |= mCapsule.followCorner(topCornerPx(), density);
        if (mDeckShown) {
            float was = mDeck.radiusPx;
            followDeckCorner();
            if (mDeck.radiusPx != was) {
                mDeckDrawer.setGeometry(mDeck);
                changed = true;
            }
        }
        if (changed) invalidate();
    }

    /** The Workspaces capsule's and its plate's corners, px (tests). */
    float[] capsuleCornersPx() {
        return new float[] {mCapsule.capsuleCornerPx(), mCapsule.plateCornerPx()};
    }

    /** The deck's and the tools pill's corner, concentric with the card's bottom corner. */
    private void followDeckCorner() {
        mDeck.followCorner(bottomCornerPx(), dp(ControlBarPlacement.PAD_DP), mKit.density);
    }

    /** Whether the two rows' bottom row is Home's App deck: on Home, holding the pinned apps. */
    private static boolean deckForm(@NonNull ControlBarRows rows) {
        return rows.home && rows.tools.contains(ControlBarTool.PINNED_APPS);
    }

    /**
     * Places Home's bottom row as the App deck ({@link AppDeckLayout}): Home's other tools from
     * the start, the tools pill (move, search) at the end, the deck between. Every glyph stands on
     * the icons' centre line, above the rail's band.
     */
    private void placeDeckLine(@NonNull ControlBarRows rows, @NonNull List<ControlBarRows.Zone> zones,
                               float rowTop, float rowBottom, float start, float end) {
        float tool = dp(TOOL_DP);
        float gap = dp(INNER_GAP_DP);
        int leading = 0;
        for (ControlBarTool each : rows.tools) if (each != ControlBarTool.PINNED_APPS) leading++;
        int pillCells = 0;
        for (ControlBarRows.Zone zone : zones) {
            if (zone == ControlBarRows.Zone.NAVIGATION || zone == ControlBarRows.Zone.SEARCH) pillCells++;
        }
        boolean onMostUsed = mDeck.isMostUsedPage(mAppPage);
        mDeck.place(start, end, rowTop, rowBottom, tool, gap, pillCells, leading, mPinCount,
            mKit.density, mAppsPerPage, carryHoldsDeck() ? 0 : mPinned.size() - mPinCount);
        followDeckPage(onMostUsed);
        followDeckCorner();
        // An app carried in from outside over a short deck opens one more cell to land in.
        if (mDeckOpenCell) mDeck.spread(mPinCount + 1);
        float cy = mDeck.iconCentreY;
        placeDeckTools(rows, zones, cy, tool);
        settleDeck();
    }

    /**
     * The page in front after the deck was placed again ({@link AppDeckLayout.Geometry#followPage}):
     * the Most-used page keeps its place when capacity moves it. {@link #mAppPage} is the one page
     * the drawing settles to (the page animator reads it each frame), the hit targets are placed for
     * and TalkBack reads, so all of them follow it here.
     */
    private void followDeckPage(boolean onMostUsed) {
        int followed = mDeck.followPage(mAppPage, onMostUsed);
        if (followed == mAppPage) return;
        mAppPage = followed;
        // TalkBack is told after the layout pass, once however many pages followed in it.
        if (!mFollowAnnouncePending) {
            mFollowAnnouncePending = true;
            mMainHandler.post(mFollowAnnounce);
        }
    }

    private boolean mFollowAnnouncePending;

    /** Whether TalkBack is yet to be told, after the layout pass, that the deck's page followed. */
    @androidx.annotation.VisibleForTesting
    boolean followAnnouncePending() {
        return mFollowAnnouncePending;
    }
    private final Runnable mFollowAnnounce = new Runnable() {
        @Override public void run() {
            mFollowAnnouncePending = false;
            mAccess.invalidateRoot();
        }
    };

    /** Home's leading tools and the tools pill's glyphs in the deck just placed. */
    private void placeDeckTools(@NonNull ControlBarRows rows, @NonNull List<ControlBarRows.Zone> zones,
                                float cy, float tool) {
        // Home's other tools (the drawer) stand in the spread's first cells, centred in them.
        int leadingCell = 0;
        for (ControlBarTool each : rows.tools) {
            if (each == ControlBarTool.PINNED_APPS) continue;
            float at = mDeck.leadingLeft(leadingCell++) + (mDeck.targetPx - tool) / 2f;
            mToolCells.add(new RectF(at, cy - tool / 2f, at + tool, cy + tool / 2f));
            mToolOrder.add(each);
        }
        float cell = mDeck.pillLeft + dp(AppDeckLayout.PILL_PAD_DP);
        // The pill's glyphs stand on the capsule's own centre, not the deck icons' line above the rail.
        float pillCy = mDeck.pillCentreY();
        for (ControlBarRows.Zone zone : zones) {
            if (zone != ControlBarRows.Zone.NAVIGATION && zone != ControlBarRows.Zone.SEARCH) continue;
            mToolCells.add(new RectF(cell, pillCy - tool / 2f, cell + tool, pillCy + tool / 2f));
            mToolOrder.add(zone == ControlBarRows.Zone.NAVIGATION ? ControlBarTool.NAVIGATION
                : ControlBarTool.SEARCH);
            cell += tool;
        }
    }

    /**
     * The deck just placed is shown: its page held to its pages (a carry's Most-used page aside),
     * its drawer given the geometry and the page in front's pins their cells.
     */
    private void settleDeck() {
        mDeckShown = true;
        int last = mDeck.pages - 1;
        if (carryHoldsDeck()) {
            // The Most-used page steps aside for a carry: the page the user was on comes back after it.
            if (mAppPage > last && mCarryClampedTo < 0) {
                mCarryPageBefore = mAppPage;
                mCarryClampedTo = last;
            }
        } else if (mCarryClampedTo >= 0) {
            if (mAppPage == mCarryClampedTo && mCarryPageBefore <= last) mAppPage = mCarryPageBefore;
            mCarryClampedTo = -1;
            mCarryPageBefore = -1;
        }
        if (mAppPage > last) {
            mAppPage = last;
            stopPageAnimation();
            mPagePos = mAppPage;
        } else if (!mPaging && !pageSettling()) {
            mPagePos = mAppPage;
        }
        mPagePos = Math.max(0f, Math.min(last, mPagePos));
        mDeckDrawer.setGeometry(mDeck);
        // A tall apps block draws bigger icons: their art is rendered at the deck's icon density.
        mArtFeed.setDensity(mDeck.iconDensity(mKit.density));
        placeVisiblePinned();
    }

    /** The page in front's pinned apps as cells, for touch and TalkBack. */
    private void placeVisiblePinned() {
        mPinnedCells.clear();
        if (!mDeckShown) return;
        mPinnedFirst = mDeck.firstOf(mAppPage);
        int shown = mDeck.shownOn(mAppPage);
        float cy = mDeck.iconCentreY;
        // A wide spread's cell owns its share of the row across, never more than a target down.
        float half = Math.min(mDeck.targetPx, AppDeckLayout.TARGET_DP * mDeck.iconDensity(mKit.density)) / 2f;
        for (int slot = 0; slot < shown; slot++) {
            float left = mDeck.slotLeft(slot);
            mPinnedCells.add(new RectF(left, cy - half, left + mDeck.targetPx, cy + half));
        }
    }

    /** Where {@code zone} is drawn (its first cell); empty when the form has none. */
    @NonNull
    RectF zoneBounds(@NonNull ControlBarRows.Zone zone) {
        switch (zone) {
            case PLACE: return new RectF(mBadge);
            case READING: return new RectF(mReading);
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

    /**
     * The reading pill's length along a row: the form's design length, longer when the whole
     * reading ({@code value}'s number and unit) needs it (ReadingPill, round 5).
     */
    private float readingRowLength(@Nullable ReadingValue value) {
        float design = dp(mKit.form == ControlBarForm.TWO_ROWS ? READING_WIDTH_DP : READING_COMPACT_DP);
        if (value == null) return design;
        if (mGlyphs != null && value.kind.isGlyph()) {
            if (mReadingDrawer.calm() && !mKit.form.isRail()) {
                // Calm keeps one length: its parts stand at their own gaps, never spread.
                return Math.max(dp(READING_COMPACT_DP), mReadingDrawer.calmWidthPx(mGlyphs, mWeatherTextPx)
                    + 2f * dp(ReadingPill.END_PAD_DP));
            }
            return readingPillWidthPx(design, readingRestT(design));
        }
        String text = value.full();
        return ReadingPill.rowLengthPx(design, dp(READING_ICON_DP), dp(3f),
            text.isEmpty() ? 0f : readingTextWidth(text), dp(ReadingPill.END_PAD_DP));
    }

    /** The glyph pill's length at spread {@code t} ({@link ReadingSpread}), px. */
    private float readingPillWidthPx(float designPx, float t) {
        float density = dp(1f);
        return ReadingSpread.pillWidthPx(designPx, density,
            ReadingGlyphLayout.weatherWidthPx(density, fitWeatherPx()), t, dp(ReadingPill.END_PAD_DP),
            valuePx(), mGlyphs == null || (mGlyphs.cpuOn() && mReadingFit.cpu),
            mGlyphs == null || (mGlyphs.ramOn() && mReadingFit.ram),
            mGlyphs == null || (mGlyphs.batteryOn() && mReadingFit.battery));
    }

    /** The weather text's width as the placed span shows it: 0 when the span has no room for it. */
    private float fitWeatherPx() {
        return mReadingFit.weather ? mWeatherTextPx : 0f;
    }

    /**
     * Where the readings stand at rest: spread out (0) on Home when its pill takes no more than its
     * share of the row, compact (1) on a Workspace and in every other form.
     */
    private float readingRestT(float designPx) {
        ControlBarRows rows = mRows;
        boolean home = rows != null && rows.home && mKit.form == ControlBarForm.TWO_ROWS;
        if (!home) return 1f;
        return ReadingSpread.restT(true, readingPillWidthPx(designPx, 0f),
            mReadingLineRoomPx > 0f ? mReadingLineRoomPx : getWidth() - 2f * dp(SIDE_PAD_DP));
    }

    private float readingRestT() {
        return readingRestT(dp(mKit.form == ControlBarForm.TWO_ROWS ? READING_WIDTH_DP : READING_COMPACT_DP));
    }

    /** The rail's room for the reading's text across it. */
    private float railTextRoom() {
        return mReading.width() - 2f * dp(2f);
    }

    /**
     * The text the reading's pill draws now: the reading whole in every form; down a rail too
     * narrow for it even at the least scale, the number alone, never clipped (review P3-6).
     */
    @NonNull
    String readingTextShown() {
        ReadingValue value = mReadingValue;
        if (value == null) return "";
        String full = value.full();
        if (!mKit.form.isRail() || full.isEmpty()) return full;
        return ReadingPill.wholeFits(readingTextWidth(full), railTextRoom(), READING_MIN_SCALE)
            ? full : value.compact();
    }

    /** The scale {@code text} is drawn at in the pill: below 1 only down a rail too narrow for it. */
    float readingTextScale(@NonNull String text) {
        if (!mKit.form.isRail() || text.isEmpty()) return 1f;
        return ReadingPill.fitScale(readingTextWidth(text), railTextRoom(), READING_MIN_SCALE);
    }

    /** {@code text}'s width at the reading's own type ({@link BarType#READING_SP}). */
    float readingTextWidth(@NonNull String text) {
        float size = mKit.text.getTextSize();
        Typeface face = mKit.text.getTypeface();
        mKit.text.setTypeface(mKit.readingFace);
        mKit.text.setTextSize(mKit.sp(BarType.READING_SP));
        float width = mKit.text.measureText(text);
        mKit.text.setTypeface(face);
        mKit.text.setTextSize(size);
        return width;
    }

    /** How long a fixed zone runs along its line. */
    private float zoneLength(@NonNull ControlBarRows rows, @NonNull ControlBarRows.Zone zone,
                             boolean vertical, float tool) {
        switch (zone) {
            case PLACE: return vertical ? badgeRailLength(rows) : badgeRowWidth(rows);
            case READING:
                if (vertical) return dp(READING_RAIL_DP);
                return readingRowLength(mReadingValue);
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
     * Places one line's zones in their order ({@link ControlBarRows#lines}) from {@code start} to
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
                case READING:
                    mReading.set(cells[i]);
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
                    // A Workspace's pips already stand in its capsule (decision 6); the room this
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
                    // Home's numbered segments show only with more than one Home page.
                    int shown = rows.home && !PageSegments.shown(rows.marks.size()) ? 0 : rows.marks.size();
                    // A Workspace's window pips are round, as tall as the Home pages' track (#486).
                    float cell = rows.home ? mMarks.segmentCellPx(rows.homePageMarks()) : pipCell();
                    mStrip = new MarkStrip(shown, cell, dp(MARK_GAP_DP), mStripRoom);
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
            numbers = new float[] {numberLength(rows.workspaceNumber, vertical)};
            front = 0;
        } else {
            numbers = new float[count];
            for (int i = 0; i < count; i++) numbers[i] = numberLength(rows.workspaces.get(i).number, vertical);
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
                for (float probe = at; fit < mPinCount && probe + tool <= limit + gap / 2f;
                     probe += tool + gap) {
                    fit++;
                }
                // More pins than fit: the last cell turns to the next apps, so none is out of reach.
                mPinFit = fit;
                int perRun = RunPages.perPage(fit, mPinCount);
                mRunPages = RunPages.pageCount(fit, mPinCount);
                if (mRunPage >= mRunPages) mRunPage = 0;
                mPinnedFirst = mRunPage * perRun;
                int shown = Math.min(perRun, mPinCount - mPinnedFirst);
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
            // The window's menu keeps its room (pong round 4: the one row on the keyboard had none):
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

    /** A zone's size across a row: the badge and the reading slot are pills, a tool a square cell. */
    private float zoneAcrossPx(@NonNull ControlBarRows.Zone zone, float tool) {
        return zone == ControlBarRows.Zone.PLACE || zone == ControlBarRows.Zone.READING
            ? dp(BADGE_HEIGHT_DP) : tool;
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
        boolean palette = DockedSheet.paletteSeam(mSheet, mForm.isRail(), paletteDrawnPx() > 0f);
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
        // The tint correction layer: one fill over the glass, under the parts, inside the outline
        // the view clips to (the morph's, flush or floating).
        if ((mTint >>> 24) != 0) {
            mTintPaint.setColor(mTint);
            canvas.drawRect(0f, 0f, getWidth(), getHeight(), mTintPaint);
        }
        drawSheetSeams(canvas);
        if (mRows == null) return;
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
        float top = contentTopPx();
        if (mSnapShown && morphing() && android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.Q
                && canvas instanceof android.graphics.RecordingCanvas) {
            drawCrossfade((android.graphics.RecordingCanvas) canvas, top);
            return;
        }
        int save = canvas.save();
        canvas.translate(0f, top);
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

    /** The parts of the state the bar shows, in its room's coordinates (bottom-anchored by the caller). */
    private void drawContent(@NonNull Canvas canvas) {
        ControlBarRows rows = placedRows();
        if (rows == null) return;
        // The rows' pills stand behind everything they group: buttons, tools and blocks alike.
        mButtonDrawer.drawPills(canvas, mButtonPills);
        mButtonDrawer.drawDividers(canvas, mButtonDividers);
        // Home's top row folds away over the keyboard: it fades as its height collapses, by its
        // alpha alone, and is not drawn once folded.
        float alpha = ControlBarFold.topRowAlpha(drawnFold());
        if (alpha > 0f) {
            int layer = -1;
            if (alpha < 1f) {
                float above = mTopRowTopPx;
                layer = canvas.saveLayerAlpha(0f, above, getWidth(),
                    above + dp(ControlBarPlacement.PAD_DP
                        + ControlBarPlacement.topRowDp(ControlBarPlacement.Place.of(rows.home))),
                    Math.round(alpha * 255f));
            }
            drawTopRow(canvas, rows);
            if (layer >= 0) canvas.restoreToCount(layer);
        }
        if (mDeckShown) {
            mDeckDrawer.drawPlanes(canvas, mDeck);
            int armed = mDrop.armed();
            if (armed >= 0) {
                // A pin armed to take the carried app as a folder grows, as Home's icon does.
                mDeckDrawer.drawContent(canvas, mDeck, mDeckSource, mPagePos, armed, ARMED_SCALE);
            } else {
                mDeckDrawer.drawContent(canvas, mDeck, mDeckSource, mPagePos, mPressIndex, mPressScale);
            }
        }
        drawWorkspaceCapsule(canvas, mWorkspaceLeft);
        drawWorkspaceCapsule(canvas, mWorkspaceRight);
        mTools.draw(canvas, mLitTool, mPinned, mPinnedFirst, mDotPackages, !mDeckShown);
        if (!mRunMore.isEmpty()) {
            mTools.drawIcon(canvas, mRunMoreIcon, mRunMore, dp(ToolDrawer.TOOL_ICON_DP),
                androidx.core.graphics.ColorUtils.setAlphaComponent(mKit.ink, 220));
        }
        if (mDeckShown) mDeckDrawer.drawRail(canvas, mDeck, mPagePos);
        drawSearchFocus(canvas);
        mButtonDrawer.draw(canvas, mButtonItems, mButtonCells, mButtonPills, mModifierLooks,
            mKeyTarget, mButtonArt, mButtonPressed);
        drawTurning(canvas);
    }

    private final Paint mSearchFocusPaint = new Paint(Paint.ANTI_ALIAS_FLAG);

    /** The match Enter opens is ringed in the accent, over its icon. */
    private void drawSearchFocus(@NonNull Canvas canvas) {
        int local = mSearchFocus - mPinnedFirst;
        if (!mSearchShown || local < 0 || local >= mPinnedCells.size()) return;
        RectF cell = mPinnedCells.get(local);
        float half = Math.min(Math.min(cell.width(), cell.height()),
            AppDeckLayout.TARGET_DP * mDeck.iconDensity(mKit.density)) / 2f;
        mSearchFocusPaint.setStyle(Paint.Style.STROKE);
        mSearchFocusPaint.setStrokeWidth(dp(2f));
        mSearchFocusPaint.setColor(mKit.accent);
        canvas.drawRoundRect(cell.centerX() - half, cell.centerY() - half, cell.centerX() + half,
            cell.centerY() + half, half * 0.45f, half * 0.45f, mSearchFocusPaint);
    }

    /** The top row's parts: the place chip, the marks (Home's page dots), the reading slot. */
    private void drawTopRow(@NonNull Canvas canvas, @NonNull ControlBarRows rows) {
        if (mReelOn) drawReel(canvas);
        else if (rows.home) mPlace.drawBadge(canvas, rows, mPlaceBacking);
        else mCapsule.draw(canvas, mPlaceBacking);
        long now = android.view.animation.AnimationUtils.currentAnimationTimeMillis();
        if (rows.home) {
            mMarks.drawMarks(canvas, rows, mStrip, mStripStart, mStripBandFrom, mStripBandTo, now,
                mPillChrome, mPillLitInk);
            // Home's thumb is travelling: the next frame draws it further; at rest nothing is asked.
            if (mPillThumb.movingAt(now)) postInvalidateOnAnimation();
        } else {
            mPips.draw(canvas, rows, mStrip, mPipFirst, mStripStart, mStripBandFrom, mStripBandTo, mStripRail,
                mCarried, mPillChrome, mPillLitInk);
            if (!mMarksMore.isEmpty()) drawMarksMore(canvas);
        }
        mReadingDrawer.drawReading(canvas, mReadingValue, mGlyphs, fitWeatherPx(), mReading,
            readingRestT());
        int items = mStatusItems.count();
        if (items > 0) {
            boolean clock = mStatusItems.has(com.termux.app.controlbar.dock.DockBlock.CLOCK);
            String time = clock ? mClock.text() : "";
            mReadingDrawer.beginItems();
            for (int i = 0; i < items; i++) {
                StatusItemCells.Cell cell = mStatusItems.get(i);
                mReadingDrawer.drawItem(canvas, cell.block, cell.rect, cell.cells, cell.lines, mGlyphs, time,
                    mDotPackages.size());
                if (cell.block == com.termux.app.controlbar.dock.DockBlock.MEDIA) tickMedia(cell);
            }
            mReadingDrawer.endItems();
        } else {
            mReadingDrawer.releaseCover();
        }
        mClock.setRunning(items > 0 && isAttachedToWindow() && getVisibility() == VISIBLE
            && mStatusItems.has(com.termux.app.controlbar.dock.DockBlock.CLOCK));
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
        if (state == null || !ReadingDrawer.mediaShowsProgress(cell.cells, cell.lines) || !isAttachedToWindow()) return;
        long delay = DockMediaProgress.nextTickMs(state,
            mReadingDrawer.mediaProgressPx(cell.rect, cell.cells, cell.lines), android.os.SystemClock.elapsedRealtime());
        if (delay <= 0L) return;
        int top = Math.round(contentTopPx());
        mMediaTickRect.set((int) cell.rect.left, (int) cell.rect.top + top, (int) Math.ceil(cell.rect.right),
            (int) Math.ceil(cell.rect.bottom) + top);
        postDelayed(mMediaTick, delay);
    }

    /**
     * For tests: the room's height in {@code out[0]}, then in the room's coordinates the reading
     * pill's rect followed by every other part drawContent draws (tools, pinned apps, badge,
     * Workspace capsules, Home's deck and tools pill), 4 floats each; the count of rects written.
     * Empty ones are skipped.
     */
    @androidx.annotation.VisibleForTesting
    int stateRects(@NonNull float[] out) {
        out[0] = contentHeightPx();
        int n = putRect(out, 0, mReading);
        for (int i = 0; i < mToolCells.size(); i++) n = putRect(out, n, mToolCells.get(i));
        for (int i = 0; i < mPinnedCells.size(); i++) n = putRect(out, n, mPinnedCells.get(i));
        n = putRect(out, n, mBadge);
        n = putRect(out, n, mWorkspaceLeft);
        n = putRect(out, n, mWorkspaceRight);
        if (mDeckShown) {
            n = putRect(out, n, mDeck.plateLeft, mDeck.deckTop, mDeck.deckRight, mDeck.deckBottom);
            n = putRect(out, n, mDeck.pillLeft, mDeck.deckTop, mDeck.pillRight, mDeck.deckBottom);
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
        float radius = mCapsuleRadiusPx < 0f ? capsule.height() / 2f
            : Math.min(mCapsuleRadiusPx, capsule.height() / 2f);
        mKit.capsule.draw(canvas, capsule, radius, mKit.capsuleBacking, mKit.ink,
            CapsuleLook.Role.TOOLS);
    }

    // ---- touch -----------------------------------------------------------------------------------

    /** Touches reach the cells in their room's coordinates: the row stands at the bottom. */
    @Override
    public boolean dispatchTouchEvent(@NonNull MotionEvent event) {
        // Staged for the Dock editor: its overlay takes the touches; nothing here acts on one, except
        // that under edit mode a tap on the Dock's bare places selects the Dock.
        if (mStaged) {
            stagedEditTap(event);
            return true;
        }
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
        mLastRawX = event.getRawX();
        mLastRawY = event.getRawY();
        // A stream whose gestures the placement ended ({@link #cancelGestures}) is swallowed to its end.
        if (event.getActionMasked() == MotionEvent.ACTION_DOWN) {
            mTouchSpent = false;
            mDownHeld = false;
            mDownStart = DockSwipePolicy.Start.OPEN;
            mDownKeyUp = false;
        } else if (mTouchSpent) return true;
        // An empty Dock takes no touch.
        if (placement() == DockPlacement.Case.EMPTY) return false;
        float x = event.getX();
        float y = event.getY();
        Runnable editTap = mEditTap;
        if (editTap != null) {
            switch (event.getActionMasked()) {
                case MotionEvent.ACTION_DOWN:
                    mDownX = x;
                    mDownY = y;
                    mEditTapLive = true;
                    break;
                case MotionEvent.ACTION_MOVE:
                    if (Math.hypot(x - mDownX, y - mDownY) > mTouchSlop) mEditTapLive = false;
                    break;
                case MotionEvent.ACTION_UP:
                    if (mEditTapLive) {
                        performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY);
                        editTap.run();
                    }
                    mEditTapLive = false;
                    break;
                default:
                    mEditTapLive = false;
                    break;
            }
            return true;
        }
        // A press on a button row is the rows' alone (the button under it, or nothing between
        // buttons) and never falls through to the bar's other gestures; one on the old band is not.
        if (event.getActionMasked() == MotionEvent.ACTION_DOWN) {
            // On a changed layout's grid the band holds blocks too: only a button takes the press.
            // A tool's cell there is the tool's, with its gestures, in either placement.
            // A turning row's empty cells are the rows' too, so a swipe can start anywhere on it
            // but on a tool, which keeps its own gestures.
            // A swipe still settling is caught where it is, as the deck's is, before the press is
            // tested: a tool of a turning row rejoins the cells only once the settle is placed.
            if (mTurning) settleNow();
            mDownOnTurning = onTurningRow(x, y) && hit(mToolCells, x, y) < 0;
            mDownOnButtons = mDownOnTurning || onButtonRows(y) && (hit(mButtonCells, x, y) >= 0
                || (placement() != DockPlacement.Case.CHANGED && hit(mToolCells, x, y) < 0));
            if (mDownOnButtons) {
                mDownX = x;
                mDownY = y;
                mDownTime = event.getEventTime();
                beginButton(x, y);
            }
        }
        if (mDownOnButtons) {
            switch (event.getActionMasked()) {
                case MotionEvent.ACTION_MOVE:
                    if (mTurning) {
                        trackTurn(x);
                    } else if (swipeNavigates(x, y, event.getRawX(), event.getRawY())) {
                        // The swipe stepped between places; the rest of the stream is spent.
                    } else if (mDownOnTurning && Math.abs(x - mDownX) > mTouchSlop
                            && Math.abs(x - mDownX) >= Math.abs(y - mDownY)) {
                        // Sideways past the slop on a turning row: the press ends, the rows turn.
                        startTurn(mDownX, mDownTime);
                        trackTurn(x);
                    } else {
                        moveButton(x, y);
                    }
                    break;
                case MotionEvent.ACTION_UP:
                    mDownOnButtons = false;
                    if (mTurning) endTurn(x, event.getEventTime());
                    else endButton();
                    break;
                case MotionEvent.ACTION_CANCEL:
                    mDownOnButtons = false;
                    cancelButton();
                    // A cancelled swipe goes back to the page it left.
                    if (mTurning) settleTurn(mDockPage);
                    break;
                default:
                    break;
            }
            return true;
        }
        if (event.getActionMasked() != MotionEvent.ACTION_DOWN) {
            if (mPinCarry.swallowing()) {
                int action = event.getActionMasked();
                if (action == MotionEvent.ACTION_UP || action == MotionEvent.ACTION_CANCEL) {
                    mPinCarry.streamEnded();
                }
                return true;
            }
            if (mPinCarry.lifted() && carryPointers(event)) return true;
        }
        switch (event.getActionMasked()) {
            case MotionEvent.ACTION_DOWN:
                mDownX = x;
                mDownY = y;
                mTouch = TOUCH_NONE;
                mTouchIndex = -1;
                mGesture.down(x, y);
                mMarkHeld = false;
                endCarry();
                // A carry whose stream was lost goes back before the new press starts.
                if (mPinCarry.lifted()) mListener.onPinnedAppCarryEnd(event.getRawX(), event.getRawY(), true);
                mPinCarry.ended();
                mPinCarry.down(event.getPointerId(0), false, false, true);
                mHeldPin = -1;
                mAzUp = false;
                mReplyArmed = false;
                mReplyChecked = false;
                mDownPackage = null;
                mDownRawX = event.getRawX();
                mDownOnSearch = false;
                mDownOnBadge = false;
                mReelTouch = false;
                mDownOnNav = false;
                mSearchHeld = false;
                mPaging = false;
                mDownTime = event.getEventTime();
                mDownOnDeck = mDeckShown && x >= mDeck.deckLeft && x <= mDeck.deckRight
                    && y >= mDeck.deckTop && y <= mDeck.deckBottom;
                boolean topRow = topRowLive();
                if (topRow && mStrip.count() > 0 && inStripBand(x, y)
                        && mSlide.down(mStrip, alongStrip(x, y))) {
                    mTouch = TOUCH_MARKS;
                    mTouchIndex = markOfStrip(mStrip.indexAt(alongStrip(x, y)));
                    // A Workspace's mark holds for its window's menu; Home's dots have no hold.
                    if (mRows != null && !mRows.home) postDelayed(mHold, ViewConfiguration.getLongPressTimeout());
                } else if (topRow && !mMarksMore.isEmpty() && mMarksMore.contains(x, y)) {
                    // The "+n" after a Dock item's window marks: the Switcher lists them all.
                    mTouch = TOUCH_MARKS_MORE;
                } else if (topRow && onMarkRow(x, y)) {
                    mTouch = TOUCH_MARK_ROW;
                    postDelayed(mHold, ViewConfiguration.getLongPressTimeout());
                } else if (topRow && (mTouchTarget = mCapsule.numberAt(x, y)) >= 0L) {
                    mTouch = TOUCH_WORKSPACE;
                    postDelayed(mHold, ViewConfiguration.getLongPressTimeout());
                } else if ((mTouchIndex = hit(mToolCells, x, y)) >= 0) {
                    mTouch = TOUCH_TOOL;
                    mDownOnSearch = mTouchIndex < mToolOrder.size()
                        && mToolOrder.get(mTouchIndex) == ControlBarTool.SEARCH;
                    // Search's swipe-up is the rail's only when the rail can rise (DockSwipePolicy).
                    mDownKeyUp = mDownOnSearch && mAzEnabled && mSwipeNavigates && mListener.onAzCanRaise();
                    mDownOnNav = mTouchIndex < mToolOrder.size()
                        && mToolOrder.get(mTouchIndex) == ControlBarTool.NAVIGATION;
                    if (mDownOnNav) {
                        RectF cell = mToolCells.get(mTouchIndex);
                        mNavCenterRawX = event.getRawX() - x + cell.centerX();
                        mNavCenterRawY = event.getRawY() - y + cell.centerY();
                        mNavDownRawX = mNavRawX = event.getRawX();
                        mNavDownRawY = mNavRawY = event.getRawY();
                    }
                    // The four-arrow button's hold is the bar's too: Overview.
                    postDelayed(mHold, ViewConfiguration.getLongPressTimeout());
                } else if (!mRunMore.isEmpty() && mRunMore.contains(x, y)) {
                    mTouch = TOUCH_RUN_MORE;
                } else if ((mTouchIndex = hit(mPinnedCells, x, y)) >= 0) {
                    mTouch = TOUCH_PINNED;
                    mPinCarry.down(event.getPointerId(0), true, false, true);
                    int pinned = mPinnedFirst + mTouchIndex;
                    if (pinned < mPinned.size()) {
                        String pkg = mPinned.get(pinned).packageName;
                        if (dockDots().contains(pkg)) mDownPackage = pkg;
                    }
                    if (mDeckShown) pressIn(mPinnedFirst + mTouchIndex);
                    postDelayed(mHold, ViewConfiguration.getLongPressTimeout());
                } else if (!mStaged && mStatusItems.at(x, y) != null) {
                    // A status item of its own: a reading's tap opens its page of the popover.
                    mItemTouched = mStatusItems.at(x, y);
                    mTouch = TOUCH_READING;
                    mReadingGlyph = StatusItemCells.kindOf(mItemTouched.block);
                    postDelayed(mHold, ViewConfiguration.getLongPressTimeout());
                } else if (topRow && !mReading.isEmpty() && mReading.contains(x, y)) {
                    mItemTouched = null;
                    mTouch = TOUCH_READING;
                    // The glyph under the finger is the popover's tab (#494).
                    mReadingGlyph = ReadingDrawer.glyphsShown(mReadingValue, mGlyphs)
                        ? mReadingDrawer.glyphAt(x, y) : null;
                    postDelayed(mHold, ViewConfiguration.getLongPressTimeout());
                } else if (topRow && (badgeHoldable() || badgeTappable()) && mBadge.contains(x, y)) {
                    // Home's badge too: its tap opens the Workspace list (review of round 3). The
                    // Workspaces reel is the badge's rectangle: its drag and neighbour taps are its
                    // own, its hold and its tap on the front station are the badge's.
                    mTouch = TOUCH_BADGE;
                    mDownOnBadge = true;
                    if (mReelOn) reelDown(x, y);
                    postDelayed(mHold, ViewConfiguration.getLongPressTimeout());
                } else {
                    mTouch = TOUCH_BAR;
                    postDelayed(mHold, ViewConfiguration.getLongPressTimeout());
                }
                mDownStart = DockSwipePolicy.inAppsRow(swipeStartOf(mTouch), mDownOnDeck);
                // The bar keeps every touch that lands on it, so nothing under it moves.
                return true;
            case MotionEvent.ACTION_MOVE:
                // A held pinned app's finger lifts it past the lift distance, then carries it.
                if (mPinCarry.held() || mPinCarry.lifted()) {
                    pinHeldMove(event, x, y);
                    return true;
                }
                // The four-arrow button keeps its finger until it lifts (tap or flick) or holds.
                if (mDownOnNav && mTouch == TOUCH_TOOL) {
                    mNavRawX = event.getRawX();
                    mNavRawY = event.getRawY();
                    // A finger that has travelled a flick's length before the hold is a flick, now:
                    // its way is where the finger went, whatever it crosses, and a slow flick
                    // never becomes a hold.
                    float flickDx = mNavRawX - mNavDownRawX;
                    float flickDy = mNavRawY - mNavDownRawY;
                    if (ThumbGesture.flicks(flickDx, flickDy,
                            ThumbGesture.FLICK_DP * getResources().getDisplayMetrics().density)) {
                        removeCallbacks(mHold);
                        mTouch = TOUCH_NONE;
                        pressOut();
                        mListener.onThumbFlick(ThumbGesture.direction(flickDx, flickDy),
                            mNavCenterRawX, mNavCenterRawY);
                    }
                    return true;
                }
                // A held mark's finger carries the mark (#425): up is toward the list as a drop.
                if (mTouch == TOUCH_MARKS && mMarkHeld) {
                    carry(event, x, y);
                    return true;
                }
                if (mAzUp) {
                    mListener.onAzTrack(event.getRawX(), event.getRawY());
                    return true;
                }
                if (mPaging) {
                    trackPages(x);
                    return true;
                }
                // A finger on the Workspaces reel is the reel's alone: its drag is not a swipe between places.
                if (mReelTouch && mTouch == TOUCH_BADGE) {
                    reelMove(x, y);
                    return true;
                }
                // The first movement past the slop says which it is: up from Search raises the A–Z
                // rail, sideways is the marks' slide, so a finger is never both.
                if (swipeNavigates(x, y, event.getRawX(), event.getRawY())) return true;
                BarGesture.Kind kind = mGesture.move(x, y);
                // A slide up that started on Search raises the A–Z rail, and only it: when the rail
                // cannot rise the slide raises nothing (review of round 2). Elsewhere a slide up
                // raises nothing: the Switcher lives on the four-arrow button (Terl spec B).
                if (mAzEnabled && kind == BarGesture.Kind.SLIDE_UP && mTouch != TOUCH_NONE
                        && BarGesture.targetFor(mDownOnSearch) == BarGesture.Target.AZ_RAIL
                        && mListener.onAzRaise(mDownRawX)) {
                    removeCallbacks(mHold);
                    mSlide.cancel();
                    mTouch = TOUCH_NONE;
                    pressOut();
                    mAzUp = true;
                    com.termux.app.haptics.Haptics.tick(this, HapticFeedbackConstants.CLOCK_TICK);
                    mListener.onAzTrack(event.getRawX(), event.getRawY());
                    return true;
                }
                // A slide up that began on a pinned icon showing a notification dot is the quick
                // reply's: armed past the slop, it opens once it has travelled far enough up. From
                // anywhere else on the bar it is not claimed. Search's slide is the A-Z rail's alone.
                // Down the rail a slide up the window pips is their own slide, never the quick reply's.
                boolean railStrip = mStripRail && (mTouch == TOUCH_MARKS || mTouch == TOUCH_MARK_ROW);
                if (mReplyEnabled && !mReplyArmed && kind == BarGesture.Kind.SLIDE_UP
                        && mTouch != TOUCH_NONE && !mDownOnSearch && !railStrip
                        && QuickReplyGesture.startsOn(mDownPackage, dockDots()) && replyClaims()) {
                    removeCallbacks(mHold);
                    mSlide.cancel();
                    mTouch = TOUCH_NONE;
                    pressOut();
                    mReplyArmed = true;
                }
                if (mReplyArmed) {
                    if (QuickReplyGesture.opens(x - mDownX, y - mDownY,
                            getResources().getDisplayMetrics().density)) {
                        mReplyArmed = false;
                        if (mListener.onQuickReplyOpen(dockDots(), mDownPackage)) {
                            com.termux.app.haptics.Haptics.tick(this, HapticFeedbackConstants.CLOCK_TICK);
                        }
                    }
                    return true;
                }
                // A sideways swipe that began on the deck flips app pages; off it, the bar's own.
                if (mTouch != TOUCH_NONE && BarGesture.ownerFor(kind, x - mDownX, y - mDownY,
                        mDownOnDeck, mDeckShown ? mDeck.pages : 1) == BarGesture.Owner.APP_PAGES) {
                    removeCallbacks(mHold);
                    mTouch = TOUCH_NONE;
                    pressOut();
                    startPaging(x);
                    return true;
                }
                if (mTouch == TOUCH_MARK_ROW && (kind == BarGesture.Kind.OTHER
                        || railStrip && kind == BarGesture.Kind.SLIDE_UP)) {
                    // Along the strip past the slop (sideways on a row, up or down the rail): one
                    // window along, once; the finger is spent.
                    removeCallbacks(mHold);
                    mTouch = TOUCH_NONE;
                    float along = mStripRail ? y - mDownY : x - mDownX;
                    float across = mStripRail ? x - mDownX : y - mDownY;
                    if (Math.abs(along) >= Math.abs(across)) stepMark(along > 0f ? 1 : -1);
                    return true;
                }
                if (mTouch == TOUCH_MARKS) {
                    int index = markOfStrip(mSlide.move(alongStrip(x, y)));
                    // A slide along the marks is no hold.
                    if (mSlide.sliding()) removeCallbacks(mHold);
                    // A minimised window's mark is passed over: only a tap shows it again (#425).
                    if (index >= 0 && !markDim(index)) {
                        com.termux.app.haptics.Haptics.tick(this, HapticFeedbackConstants.CLOCK_TICK);
                        mListener.onMark(index);
                        mListener.onMarksSlid();
                    }
                } else if (mTouch != TOUCH_NONE
                    && Math.hypot(x - mDownX, y - mDownY) > mTouchSlop) {
                    mTouch = TOUCH_NONE;
                    removeCallbacks(mHold);
                    pressOut();
                }
                return true;
            case MotionEvent.ACTION_UP: {
                removeCallbacks(mHold);
                pressOut();
                mReplyArmed = false;
                if (mPinCarry.held() || mPinCarry.lifted()) {
                    // A hold without a move leaves the menu up; a lifted app goes where it is let go
                    // (the carry it rides decides where: IconCarry's targets, the deck, Home).
                    boolean lifted = mPinCarry.lifted();
                    mPinCarry.ended();
                    mTouch = TOUCH_NONE;
                    if (lifted) mListener.onPinnedAppCarryEnd(event.getRawX(), event.getRawY(), false);
                    return true;
                }
                mPinCarry.ended();
                if (mPaging) {
                    mPaging = false;
                    mTouch = TOUCH_NONE;
                    setAppPage(AppDeckLayout.settlePage(mAppPage, x - mPageStartX, mDeck.pageWidth(),
                        event.getEventTime() - mDownTime, mTouchSlop, mDeck.pages), true);
                    return true;
                }
                if (mDownOnNav && mTouch == TOUCH_TOOL) {
                    // Lifted before the hold: a tap toggles navigation mode, a flick steps.
                    mTouch = TOUCH_NONE;
                    float density = getResources().getDisplayMetrics().density;
                    float dx = event.getRawX() - mNavDownRawX;
                    float dy = event.getRawY() - mNavDownRawY;
                    ThumbGesture.Kind press = ThumbGesture.onLift(dx, dy,
                        ThumbGesture.TAP_SLOP_DP * density, ThumbGesture.FLICK_DP * density);
                    if (press == ThumbGesture.Kind.TAP) {
                        performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY);
                        mListener.onTool(ControlBarTool.NAVIGATION);
                    } else if (press == ThumbGesture.Kind.FLICK) {
                        mListener.onThumbFlick(ThumbGesture.direction(dx, dy), mNavCenterRawX, mNavCenterRawY);
                    }
                    return true;
                }
                if (mAzUp) {
                    mAzUp = false;
                    mTouch = TOUCH_NONE;
                    mListener.onAzRelease(event.getRawX(), event.getRawY());
                    return true;
                }
                int touch = mTouch;
                int index = mTouchIndex;
                mTouch = TOUCH_NONE;
                if (touch == TOUCH_MARKS && mMarkHeld) {
                    mMarkHeld = false;
                    if (mCarried >= 0) {
                        if (mLifted) mListener.onMarkDropped(mCarriedIndex, event.getRawX(), event.getRawY());
                        else mListener.onMarkDragCancelled();
                    }
                    endCarry();
                } else if (touch == TOUCH_MARKS) {
                    // A swipe that reached no other mark (from the row's last one outward, say)
                    // still goes one window along its way.
                    int swipe = mSlide.swipe(alongStrip(x, y));
                    int tap = markOfStrip(mSlide.up());
                    if (tap >= 0) mListener.onMark(tap);
                    else if (swipe != 0) stepMark(swipe);
                } else if (touch == TOUCH_TOOL && index < mToolOrder.size() && !mSearchHeld) {
                    performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY);
                    mListener.onTool(mToolOrder.get(index));
                } else if (touch == TOUCH_MARKS_MORE) {
                    performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY);
                    mListener.onListHeldOpen();
                } else if (touch == TOUCH_RUN_MORE) {
                    performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY);
                    nextRunPage();
                } else if (touch == TOUCH_WORKSPACE && mTouchTarget >= 0L) {
                    performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY);
                    mListener.onWorkspace((int) mTouchTarget);
                } else if (touch == TOUCH_PINNED) {
                    performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY);
                    if (mSearchShown) mListener.onSearchResult(mPinnedFirst + index);
                    else mListener.onPinnedApp(mPinnedFirst + index);
                } else if (touch == TOUCH_READING) {
                    performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY);
                    StatusItemCells.Cell item = mItemTouched;
                    com.termux.app.statusbar.TopPaneMediaState playing = mGlyphs == null ? null : mGlyphs.mediaState();
                    if (item != null && item.block == com.termux.app.controlbar.dock.DockBlock.MEDIA && playing != null) {
                        // Now playing: each button acts, anywhere else plays or pauses.
                        DockMediaActs.run(mReadingDrawer.mediaTargetAt(item.rect, item.cells, item.lines, x, y), playing);
                    } else if (item != null && item.block == com.termux.app.controlbar.dock.DockBlock.NOTIFICATIONS) {
                        // A line opens its notification; anywhere else opens the notifications.
                        mListener.onNotifications(mReadingDrawer.notesKeyAt(item.rect, item.cells, item.lines, x, y));
                    } else if (item != null && item.block == com.termux.app.controlbar.dock.DockBlock.TEXT_SIZE) {
                        mListener.onDockAct(com.termux.app.controlbar.dock.DockAct.action(TEXT_SIZE_ACTION), false);
                    } else if (item == null || mReadingGlyph != null) {
                        mListener.onReading(mReadingGlyph);
                    }
                } else if (touch == TOUCH_BADGE && mReelTouch && reelUp()) {
                    // The Workspaces reel took the finger: a drag it snapped, or a tap on a neighbour.
                } else if (touch == TOUCH_BADGE && mListEnabled) {
                    // A tap on the Workspace chip opens the Workspace list, which stays for a tap.
                    performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY);
                    mListener.onListHeldOpen();
                }
                return true;
            }
            case MotionEvent.ACTION_CANCEL:
                endGestures();
                return true;
            default:
                return true;
        }
    }

    /** Where a press that landed as {@code touch} started, for {@link DockSwipePolicy}. */
    @NonNull
    private DockSwipePolicy.Start swipeStartOf(int touch) {
        switch (touch) {
            case TOUCH_PINNED:
            case TOUCH_RUN_MORE:
                return DockSwipePolicy.Start.APPS_ROW;
            case TOUCH_TOOL:
                return mDownOnNav ? DockSwipePolicy.Start.OWN_TOUCH
                    : mDownOnSearch ? DockSwipePolicy.Start.SEARCH : DockSwipePolicy.Start.OPEN;
            case TOUCH_BAR:
            case TOUCH_READING:
            case TOUCH_BADGE:
                return DockSwipePolicy.Start.OPEN;
            default:
                return DockSwipePolicy.Start.OWN_TOUCH;
        }
    }

    /**
     * Whether the finger, moving to ({@code x}, {@code y}), has swiped far enough for {@link
     * DockSwipePolicy} to step between places: it does that once, as the four-arrow button's flick
     * does, and the rest of the finger's stream is spent. False leaves the move to today's code.
     */
    private boolean swipeNavigates(float x, float y, float rawX, float rawY) {
        if (!mSwipeNavigates || mDownHeld) return false;
        JoystickSteps.Dir way = DockSwipePolicy.wayOf(x - mDownX, y - mDownY, dp(DockSwipePolicy.FIRE_DP));
        if (DockSwipePolicy.decide(true, mEditTap != null, mDownStart, mDownKeyUp, mDownOnTurning, way)
                != DockSwipePolicy.Answer.NAVIGATE) {
            return false;
        }
        cancelGestures();
        mTouchSpent = true;
        mListener.onThumbFlick(way, rawX, rawY);
        return true;
    }

    /** The last touch's raw position, for a carry that flies back when the placement ends it. */
    private float mLastRawX;
    private float mLastRawY;
    /** The placement changed under the finger: the rest of its stream is swallowed. */
    private boolean mTouchSpent;

    /**
     * The placement changed (another layout, another keyboard state, an empty Dock): every gesture
     * in flight on the bar ends with nothing run (a button's press, a tool, a pin, a mark, a
     * reading, their pending holds) and the rest of the finger's stream is swallowed.
     */
    private void cancelGestures() {
        cancelButton();
        boolean live = mDownOnButtons || mTurning || mTouch != TOUCH_NONE || mPaging || mAzUp
            || mMarkHeld || mPinCarry.held() || mPinCarry.lifted();
        mDownOnButtons = false;
        endGestures();
        if (live) mTouchSpent = true;
    }

    /** Ends every gesture of the bar's own touch: a cancelled stream, or a placement that changed. */
    private void endGestures() {
        removeCallbacks(mHold);
        mReplyArmed = false;
        if (mPinCarry.cancel() == com.termux.app.launcher.items.carry.Carry.Effect.FLY_BACK) {
            mListener.onPinnedAppCarryEnd(mLastRawX, mLastRawY, true);
        }
        mPinCarry.ended();
        mSlide.cancel();
        mTouch = TOUCH_NONE;
        reelCancel();
        pressOut();
        if (mPaging) {
            // A cancelled swipe goes back to the page it left.
            mPaging = false;
            setAppPage(mAppPage, true);
        }
        if (mCarried >= 0) mListener.onMarkDragCancelled();
        mMarkHeld = false;
        endCarry();
        if (mAzUp) {
            mAzUp = false;
            mListener.onAzCancel();
        }
    }

    /**
     * The finger stayed on a pinned app, the reading slot, the badge or anywhere else on the bar:
     * hold it, and the tap that would follow is spent.
     */
    private void fireHold() {
        mDownHeld = true;
        if (mTouch == TOUCH_MARKS) {
            int index = mTouchIndex;
            if (!pipShown(index) || mSlide.sliding()) return;
            mMarkHeld = true;
            // The tap that would follow is spent; the finger now carries the mark if it moves.
            mSlide.cancel();
            performHapticFeedback(HapticFeedbackConstants.LONG_PRESS);
            mListener.onMarkHeld(index, markCell(index));
            return;
        }
        // Pressing Search is the A–Z rail's door: a finger that rests there before it slides up
        // still raises the rail. The hold spends the tap and opens nothing of its own.
        if (mTouch == TOUCH_TOOL && mDownOnSearch && mAzEnabled) {
            mSearchHeld = true;
            return;
        }
        if (mTouch == TOUCH_BAR || mTouch == TOUCH_TOOL || mTouch == TOUCH_MARK_ROW
            || mTouch == TOUCH_WORKSPACE) {
            mTouch = TOUCH_NONE;
            performHapticFeedback(HapticFeedbackConstants.LONG_PRESS);
            mListener.onBarHeld();
            return;
        }
        if (mTouch == TOUCH_BADGE) {
            mTouch = TOUCH_NONE;
            mReelTouch = false;
            performHapticFeedback(HapticFeedbackConstants.LONG_PRESS);
            // Home's badge has no menu: its hold is the bar's, Overview.
            if (badgeHoldable()) mListener.onPlaceHeld();
            else mListener.onBarHeld();
            return;
        }
        if (mTouch == TOUCH_READING) {
            mTouch = TOUCH_NONE;
            // The clock, the notifications mark and the text size have no popover.
            if (mItemTouched != null && mReadingGlyph == null) return;
            performHapticFeedback(HapticFeedbackConstants.LONG_PRESS);
            mListener.onReadingHeld(readingCell(), mReadingGlyph);
            return;
        }
        if (mTouch != TOUCH_PINNED || mTouchIndex < 0) return;
        // A match is not a pin: its hold has no card, and it is never lifted.
        if (mSearchShown) return;
        int index = mTouchIndex;
        mTouch = TOUCH_NONE;
        performHapticFeedback(HapticFeedbackConstants.LONG_PRESS);
        // On the deck the finger stays the icon's: a move past the lift distance lifts it.
        if (mDeckShown && mPinnedFirst + index < mPinCount) mPinCarry.longPress();
        else mPinCarry.cancel();
        mHeldPin = mPinnedFirst + index;
        Rect held = new Rect();
        heldRect(mPinnedCells.get(index), held);
        mListener.onPinnedAppHeld(mPinnedFirst + index, held);
    }

    /**
     * The finger moved with a held mark: past the slop it carries the mark. Sideways the window
     * takes the slot of each mark it reaches; up off the bar it goes toward the Workspace list.
     */
    private void carry(@NonNull MotionEvent event, float x, float y) {
        if (mCarried < 0) {
            if (Math.hypot(x - mDownX, y - mDownY) <= mTouchSlop) return;
            ControlBarRows rows = mRows;
            if (rows == null || mTouchIndex < 0 || mTouchIndex >= rows.marks.size()) return;
            mCarried = rows.marks.get(mTouchIndex).target;
            mCarriedIndex = mTouchIndex;
            mReorderAsked = mTouchIndex;
            mListener.onMarkDragStart(mCarriedIndex);
            invalidate();
        }
        // Off the bar toward the windows: up from a row, out either side of the rail.
        boolean off = mStripRail ? x < -mTouchSlop || x > getWidth() + mTouchSlop : y < -mTouchSlop;
        if (mLifted || off) {
            mLifted = true;
            mListener.onMarkLifted(event.getRawX(), event.getRawY());
            return;
        }
        int onto = markOfStrip(mStrip.nearestIndex(alongStrip(x, y)));
        if (onto < 0 || onto == mCarriedIndex || onto == mReorderAsked) return;
        mReorderAsked = onto;
        mListener.onMarkReorder(mCarriedIndex, onto);
        // The rows came back with the window in its new slot (or unmoved, when refused).
        int now = carriedIndex();
        if (now >= 0 && now != mCarriedIndex) {
            mCarriedIndex = now;
            com.termux.app.haptics.Haptics.tick(this, HapticFeedbackConstants.CLOCK_TICK);
        }
    }

    /** Whether mark {@code index} is a minimised window's, drawn dimmed. */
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
        mLifted = false;
        if (was) invalidate();
    }

    /** Mark {@code index}'s cell in view coordinates, whole pixels. */
    @NonNull
    Rect markCell(int index) {
        RectF cell = new RectF();
        stripCell(index - mPipFirst, cell);
        return new Rect(Math.round(cell.left), Math.round(cell.top), Math.round(cell.right), Math.round(cell.bottom));
    }

    /** Tool {@code tool}'s cell in view coordinates, whole pixels; null when the bar does not show it. */
    @Nullable
    Rect toolCell(@NonNull ControlBarTool tool) {
        int index = mToolOrder.indexOf(tool);
        if (index < 0) return null;
        RectF cell = mToolCells.get(index);
        return new Rect(Math.round(cell.left), Math.round(cell.top), Math.round(cell.right), Math.round(cell.bottom));
    }

    /** The reading slot's pill in view coordinates, whole pixels. */
    @NonNull
    Rect readingCell() {
        int top = Math.round(contentTopPx());
        StatusItemCells.Cell item = mItemTouched;
        if (item != null) {
            return new Rect(Math.round(item.rect.left), Math.round(item.rect.top) + top,
                Math.round(item.rect.right), Math.round(item.rect.bottom) + top);
        }
        return new Rect(Math.round(mReading.left), Math.round(mReading.top) + top,
            Math.round(mReading.right), Math.round(mReading.bottom) + top);
    }

    /** Whether the badge stands for a Workspace, whose menu a hold opens (Home's has none yet). */
    /** Whether a tap on the badge opens the Workspace list: on Home and on a Workspace alike. */
    private boolean badgeTappable() {
        return mRows != null && !mBadge.isEmpty() && (mListEnabled || mReelOn);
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
        mMainHandler.post(mResolveButtonArt);
    }

    private void resolveButtonArt() {
        mButtonArt.resolve();
    }

    @Override
    protected void onWindowVisibilityChanged(int visibility) {
        super.onWindowVisibilityChanged(visibility);
        // Icons given back on a trim while the launcher was away are read again on its return.
        if (visibility == VISIBLE) mButtonArt.shown();
    }

    @Override
    protected void onAttachedToWindow() {
        super.onAttachedToWindow();
        mSystemWatch.start();
        readSystemAsks();
    }

    @Override
    protected void onDetachedFromWindow() {
        landMorph();
        removeCallbacks(mHold);
        removeCallbacks(mMediaTick);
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
        mDeckDrawer.invalidateContent();
        invalidate();
    }

    /** Whether the capsules' sheen is drawn now, for tests. */
    boolean sheenShown() {
        return mKit.capsule.sheen();
    }

    /** Whether reflections are drawn now, for tests. */
    boolean reflectionsShown() {
        return mDeckShown && mReflections;
    }

    // ---- an app carried over the deck (Terl's dock) ------------------------------------------------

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

        @Override public boolean accepts(@NonNull Payload p) {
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
        return !mStaged && mDeckShown && !mSearchShown && mEditTap == null && mDeck.perPage > 0 && getWidth() > 0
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
        // On a changed layout's grid the deck may share its row with keys or blocks: only its own
        // span along the row takes the app. The fixed rows' deck spans the row, beside it included.
        if (placement() == DockPlacement.Case.CHANGED) {
            float x = rawX - mDropAt[0];
            if (x < mDeck.deckLeft || x > mDeck.deckRight) return false;
        }
        return DockDropPolicy.carriedOverRow(y, mDeck.deckTop, mDeck.deckBottom, mKit.density);
    }

    /** Whether a pin lifted off the deck, now at ({@code rawX}, {@code rawY}), has left it for Home. */
    boolean handsOverToHome(float rawX, float rawY) {
        getLocationOnScreen(mDropAt);
        float top = mDropAt[1] + contentTopPx();
        return DockDropPolicy.handsOverToHome(rawX, rawY, mDropAt[0], top + mDeck.deckTop,
            mDropAt[0] + getWidth(), top + mDeck.deckBottom, mKit.density);
    }

    /**
     * The carried icon is at ({@code rawX}, {@code rawY}): the row parts under it. A carried
     * {@code folder} arms no pin, since a folder never goes into a folder.
     */
    private boolean deckHover(float rawX, float rawY, boolean folder) {
        if (!overDeck(rawX, rawY)) {
            deckLeave();
            return false;
        }
        // Beside the deck is still the deck: its end slot, and the end that turns the page.
        float x = Math.max(mDeck.deckLeft, Math.min(mDeck.deckRight - 1f, rawX - mDropAt[0]));
        if (!mDrop.active()) {
            if (mLiftSource < 0) {
                openDeckCell(true);
                x = Math.max(mDeck.deckLeft, Math.min(mDeck.deckRight - 1f, rawX - mDropAt[0]));
            }
            mDrop.begin(mPinCount, mDeck.perPage, mAppPage, -1, folder ? null : mergeable(-1));
        }
        mDropOver = true;
        long now = android.os.SystemClock.uptimeMillis();
        if (mDrop.hover(x, mDeck.firstSlotLeft, mDeck.targetPx, now)) applyShifts(true);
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
            openDeckCell(false);
            applyShifts(true);
        }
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

    /** Pin {@code index} was lifted off the deck: its slot stays empty while it is carried. */
    void beginLift(int index) {
        if (!mDeckShown || index < 0 || index >= mPinCount) return;
        mLiftSource = index;
        // The Most-used page steps aside for the carry, which counts the pins alone.
        if (mDeck.trailing > 0) place();
        mDrop.begin(mPinCount, mDeck.perPage, mAppPage, index, mergeable(index));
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
            int top = Math.round(mPlaceAt[1] + mDeck.iconCentreY - size / 2f);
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
        int n = mPinCount;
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
        endDrop();
    }

    /** Whether a carry is under way, which hides the Most-used page: the drop counts pins alone. */
    private boolean carryHoldsDeck() {
        return mLiftSource >= 0 || mDeckOpenCell;
    }

    private void endDrop() {
        removeCallbacks(mEdgeTurn);
        removeCallbacks(mPartTick);
        mEdgeDir = 0;
        mDropOver = false;
        mDrop.end();
        openDeckCell(false);
        // However a carry ended, the Most-used page comes back once nothing is carried.
        if (mDeckShown && !carryHoldsDeck() && mPinned.size() > mPinCount && mDeck.trailing == 0) {
            place();
        }
        if (mShiftAnimator != null) mShiftAnimator.cancel();
        java.util.Arrays.fill(mShift, 0f);
        java.util.Arrays.fill(mShiftTo, 0f);
        mDeckDrawer.setCarry(null, 0, -1);
        invalidate();
    }

    /** Whether each pin takes the app carried (pin {@code lifted}, or -1 from outside) as a folder; reused. */
    @NonNull
    private boolean[] mergeable(int lifted) {
        int n = mPinCount;
        if (mMergeable.length < n) mMergeable = new boolean[n];
        // A folder carried takes no folder; an app may go into any other pin (the store says no
        // to a folder that is full or holds it already).
        boolean app = lifted < 0 || mPinned.get(lifted).folderId == null;
        for (int i = 0; i < n; i++) mMergeable[i] = app && i != lifted;
        return mMergeable;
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
        AppDeckArt art = mArtFeed.art(index);
        if (art != null) return new android.graphics.drawable.BitmapDrawable(getResources(), art.icon);
        return mPinned.get(index).icon;
    }

    /**
     * The fingers while a lifted pin is carried (ADR 0015 §5's carry rule, as v1's dock had it): a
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
                mDeck.pageWidth(), event.getEventTime() - mTurnDownTime, mTouchSlop, mDeck.pages);
            if (mPinCarry.pointerUp(id, false, false, false, page != mAppPage)
                    == com.termux.app.launcher.items.carry.Carry.Effect.TURN) {
                turnCarriedTo(page);
            }
        } else if (id == mPinCarry.carrier()) {
            // The carrying finger lifted first: the pin goes where it is, the rest is swallowed.
            mPinCarry.release(com.termux.app.launcher.items.carry.Carry.Release.NOWHERE, true);
            mPinCarry.ended();
            mTouch = TOUCH_NONE;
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
        boolean past = com.termux.app.launcher.widget.HomeIconLift.pastLiftDistance(x - mDownX,
            y - mDownY, distance);
        if (mPinCarry.move(true, past) != com.termux.app.launcher.items.carry.Carry.Effect.LIFT) {
            return;
        }
        int local = mHeldPin - mPinnedFirst;
        Drawable picture = local >= 0 && local < mPinnedCells.size() && mHeldPin < mPinned.size()
            ? liftPicture(mHeldPin) : null;
        if (picture == null) {
            mPinCarry.liftFailed();
            return;
        }
        RectF cell = mPinnedCells.get(local);
        int size = com.termux.app.launcher.icon.AppDeckGeometry.diameterPx(mDeck.iconDensity(mKit.density));
        // The picture leaves from where the icon stands: its corner, from the finger.
        float dx = cell.centerX() - size / 2f - x;
        float dy = mDeck.iconCentreY - size / 2f - y;
        pressOut();
        if (getParent() != null) getParent().requestDisallowInterceptTouchEvent(true);
        if (!mListener.onPinnedAppLift(mHeldPin, picture, size, dx, dy, event.getRawX(),
                event.getRawY())) {
            mPinCarry.liftFailed();
        }
    }

    /** Each pin's place around the gap, sliding there ({@link DockReorderPolicy#SLIDE_MS}) or at once. */
    private void applyShifts(boolean animate) {
        int n = mPinCount;
        if (mShift.length < n) {
            mShift = java.util.Arrays.copyOf(mShift, n);
            mShiftFrom = java.util.Arrays.copyOf(mShiftFrom, n);
            mShiftTo = java.util.Arrays.copyOf(mShiftTo, n);
        }
        boolean moved = false;
        for (int i = 0; i < n; i++) {
            float to = mDrop.shift(i) * mDeck.targetPx;
            if (to != mShiftTo[i]) moved = true;
            mShiftTo[i] = to;
        }
        mDeckDrawer.setCarry(mShift, n, mDrop.active() ? mLiftSource : -1);
        if (moved && animate && !ReducedMotion.isEnabled(getContext())
                && ValueAnimator.areAnimatorsEnabled()) {
            System.arraycopy(mShift, 0, mShiftFrom, 0, n);
            ValueAnimator animator = mShiftAnimator;
            if (animator == null) {
                animator = ValueAnimator.ofFloat(0f, 1f);
                animator.setDuration(com.termux.app.dock.DockReorderPolicy.SLIDE_MS);
                animator.setInterpolator(mEase);
                animator.addUpdateListener(a -> {
                    float f = (float) a.getAnimatedValue();
                    int count = Math.min(mPinCount, mShift.length);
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
            System.arraycopy(mShiftTo, 0, mShift, 0, n);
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
        return index >= 0 && index < mShift.length ? mShift[index] : 0f;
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
        mRunPage = RunPages.next(mRunPage, mRunPages);
        place();
        invalidate();
    }

    /** The run's page in front and how many it has, for tests. */
    int runPage() {
        return mRunPage;
    }

    int runPageCount() {
        return mRunPages;
    }

    /** The run's next-apps cell, empty when every pin fits, for tests. */
    @NonNull
    RectF runMoreCell() {
        return new RectF(mRunMore);
    }

    /** The app page in front, for tests. */
    int appPage() {
        return mAppPage;
    }

    /** The page position the deck is drawn at now (between two pages while it settles), for tests. */
    float drawnAppPage() {
        return mPagePos;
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

    /** The pressed app's scale now, for tests. */
    float pressScale() {
        return mPressScale;
    }

    /** Brings app page {@code page} in front: settling over the swipe's time, or at once. */
    void setAppPage(int page, boolean animate) {
        if (!mDeckShown) {
            mAppPage = Math.max(0, page);
            mPagePos = mAppPage;
            return;
        }
        int target = Math.max(0, Math.min(mDeck.pages - 1, page));
        boolean changed = target != mAppPage;
        mAppPage = target;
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
        mPaging = true;
        mPageStartX = x;
        if (getParent() != null) getParent().requestDisallowInterceptTouchEvent(true);
    }

    private void trackPages(float x) {
        mPagePos = AppDeckLayout.dragPosition(mAppPage, x - mPageStartX, mDeck.pageWidth(), mDeck.pages);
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
            invalidate();
        });
        mPageAnimator = animator;
        return animator;
    }

    /** App {@code app} is pressed: it sinks to the press scale, its reflection with it. */
    private void pressIn(int app) {
        if (mPressAnimator != null) mPressAnimator.cancel();
        mPressIndex = app;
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
                mArtFeed.askBead(mKit.accent);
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

    /** Virtual ids: a mark's index, then the tools from {@link #TOOL_BASE}, the apps from {@link #APP_BASE}, the reading slot and the badge. */
    static final int TOOL_BASE = 1000;
    static final int APP_BASE = 2000;
    /** The reading slot's node. */
    static final int READING_NODE = 3000;
    /** The place badge on a Workspace, whose long click opens its menu. */
    static final int BADGE_NODE = 4000;
    /** Home's App deck with more than one app page: "App page 1 of 3", scrolled forward and back. */
    static final int DECK_NODE = 5000;
    /**
     * A mark's window menu rows as a screen reader's custom actions (#425): action ids from here,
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
    /** How many ids each of those bases spans. */
    static final int NODE_SPAN = 1000;
    /** A Dock button of the button rows (ADR 0051), from this id on, in placed order. */
    static final int BUTTON_BASE = 9000;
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
        // The reel says where the Workspace stands among those there are.
        if (mReelOn) {
            return context.getString(R.string.control_bar_reel_workspace, rows.workspaceNumber,
                Math.max(rows.workspaceNumber, mListener.placeLast()));
        }
        if (rows.placeName != null && !rows.placeName.trim().isEmpty()) return rows.placeName;
        return context.getString(R.string.workspace_list_unnamed, rows.workspaceNumber);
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
        if (WindowMarkLook.draws(mMarksMoreState)) {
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
        return (mStripRail ? y : x) - mStripStart;
    }

    /** Whether ({@code x}, {@code y}) is in the strip's band across its line. */
    private boolean inStripBand(float x, float y) {
        float across = mStripRail ? x : y;
        return across >= mStripBandFrom && across <= mStripBandTo;
    }

    /** Mark {@code index}'s cell in view coordinates: its span along the strip, the band across it. */
    private void stripCell(int index, @NonNull RectF out) {
        float a = mStripStart + mStrip.cellStart(index);
        float b = mStripStart + mStrip.cellEnd(index);
        if (mStripRail) out.set(mStripBandFrom, a, mStripBandTo, b);
        else out.set(a, mStripBandFrom, b, mStripBandTo);
    }

    /** The virtual node under {@code (x, y)}, or {@link ExploreByTouchHelper#INVALID_ID}. */
    int virtualViewAt(float x, float y) {
        boolean topRow = topRowLive();
        if (topRow) {
            if (mCapsule.ellipsisAt(x, y)) return WORKSPACES_MORE_NODE;
            for (int i = 0; i < mCapsule.cells.size(); i++) {
                if (mCapsule.cells.get(i).contains(x, y)) return WORKSPACE_BASE + i;
            }
        }
        if (topRow && mStrip.count() > 0 && inStripBand(x, y)) {
            int mark = markOfStrip(mStrip.indexAt(alongStrip(x, y)));
            if (mark >= 0) return mark;
        }
        // The capsule's own node: what is left of it once its pips and numbers have answered.
        if (topRow && (badgeHoldable() || badgeTappable()) && mBadge.contains(x, y)) return BADGE_NODE;
        if (topRow && !mReading.isEmpty() && mReading.contains(x, y)) return READING_NODE;
        int button = hit(mButtonCells, x, y);
        if (button >= 0 && button < NODE_SPAN) return BUTTON_BASE + button;
        int tool = hit(mToolCells, x, y);
        if (tool >= 0) return TOOL_BASE + tool;
        int app = hit(mPinnedCells, x, y);
        if (app >= 0) return APP_BASE + app;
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
        if (button.label() != null && !button.label().isEmpty()) return button.label();
        com.termux.app.controlbar.dock.DockAct tap = button.tap();
        if (tap.kind() == com.termux.app.controlbar.dock.DockAct.Kind.TEXT_FIELD) {
            return getContext().getString(R.string.dock_button_text_field);
        }
        if (tap.kind() == com.termux.app.controlbar.dock.DockAct.Kind.APP) {
            CharSequence name = mButtonArt.label(tap);
            if (name != null && name.length() > 0) return name;
        }
        ControlBarTool tool = DockButtonLook.toolOf(tap);
        if (tool != null) return getContext().getString(toolLabel(tool));
        return spokenAct(tap);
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

    /** Dock button {@code index}'s node: a click, its second key, a modifier's lock and state. */
    @SuppressWarnings("deprecation")
    private void populateButton(int index, @NonNull AccessibilityNodeInfoCompat node) {
        if (index < 0 || index >= mButtonItems.size()) return;
        com.termux.app.controlbar.dock.DockButton button = mButtonItems.get(index).button();
        boolean dimmed = DockButtonLook.dimmed(button, mKeyTarget);
        node.setEnabled(!dimmed);
        if (dimmed || button.tap().kind() == com.termux.app.controlbar.dock.DockAct.Kind.TEXT_FIELD) return;
        node.setClickable(true);
        node.addAction(AccessibilityNodeInfoCompat.ACTION_CLICK);
        if (mEditTap != null) return;
        com.termux.app.controlbar.dock.DockAct up = button.up();
        if (up != null) {
            node.addAction(new AccessibilityNodeInfoCompat.AccessibilityActionCompat(SECOND_KEY_ACTION,
                getContext().getString(R.string.dock_button_second_key, spokenAct(up))));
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
        if (button.tap().kind() == com.termux.app.controlbar.dock.DockAct.Kind.TEXT_FIELD) return false;
        if (hold && DockButtonLook.modifierIndex(button) < 0) return false;
        com.termux.app.controlbar.dock.DockAct act = second ? button.up() : button.tap();
        if (act == null) return false;
        mListener.onDockAct(act, hold);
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
        if (id == WORKSPACES_MORE_NODE) {
            return mCapsule.hiddenNumbers <= 0 ? null : context.getResources().getQuantityString(
                R.plurals.control_bar_workspaces_hidden, mCapsule.hiddenNumbers, mCapsule.hiddenNumbers);
        }
        if (id >= WORKSPACE_BASE && id < WORKSPACE_BASE + NODE_SPAN) {
            int index = id - WORKSPACE_BASE;
            if (index >= mCapsule.cells.size()) return null;
            String name = context.getString(R.string.workspace_list_unnamed, mCapsule.numberOf(index));
            com.termux.app.terminal.WindowStateMark state = mCapsule.stateOf(index);
            if (state == com.termux.app.terminal.WindowStateMark.NONE) return name;
            return context.getString(R.string.window_state_spoken, name, context.getString(
                state == com.termux.app.terminal.WindowStateMark.FINISHED
                    ? R.string.window_state_finished : R.string.window_state_attention));
        }
        if (id == READING_NODE) {
            if (mReading.isEmpty()) return null;
            ReadingValue value = mReadingValue;
            if (value == null) return context.getString(R.string.control_bar_reading_none);
            if (glyphsShown()) return glyphsSpoken(context, mGlyphs);
            String name = context.getString(readingLabel(value.kind));
            return value.number.isEmpty() ? name
                : context.getString(R.string.control_bar_reading, name, value.full());
        }
        if (id >= APP_BASE) {
            int index = id - APP_BASE;
            if (index >= mPinnedCells.size()) return null;
            PinnedApp app = mPinned.get(mPinnedFirst + index);
            // A Most-used app is not a pin: say so, so it is not taken for one.
            return app.mostUsed ? context.getString(R.string.control_bar_most_used_app, app.label) : app.label;
        }
        if (id >= TOOL_BASE) {
            int index = id - TOOL_BASE;
            return index < mToolOrder.size() ? context.getString(toolLabel(mToolOrder.get(index))) : null;
        }
        if (!pipShown(id) || id >= rows.marks.size()) return null;
        ControlBarRows.Mark mark = rows.marks.get(id);
        if (mark.isAssistant()) return context.getString(R.string.control_bar_assistant_page);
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
        boolean opensList = id == BADGE_NODE || id == WORKSPACES_MORE_NODE;
        if (labelOf(id) == null || (opensList && !mListEnabled) || id == DECK_NODE) return false;
        // In edit mode a node's click is the bar's tap: it opens the card and launches nothing.
        if (mEditTap != null) {
            mEditTap.run();
            return true;
        }
        // The Workspace chip's tap: the Workspace list, up for a choice.
        if (id == BADGE_NODE || id == WORKSPACES_MORE_NODE) {
            mListener.onListHeldOpen();
            return true;
        }
        if (id >= WORKSPACE_BASE && id < WORKSPACE_BASE + NODE_SPAN) {
            mListener.onWorkspace(mCapsule.numberOf(id - WORKSPACE_BASE));
            return true;
        }
        if (isButtonNode(id)) return performButton(id - BUTTON_BASE, false, false);
        if (id == RUN_MORE_NODE) nextRunPage();
        else if (id == READING_NODE) mListener.onReading(null);
        else if (id >= APP_BASE) {
            if (mSearchShown) mListener.onSearchResult(mPinnedFirst + id - APP_BASE);
            else mListener.onPinnedApp(mPinnedFirst + id - APP_BASE);
        }
        else if (id >= TOOL_BASE) mListener.onTool(mToolOrder.get(id - TOOL_BASE));
        else mListener.onMark(id);
        return true;
    }

    @Nullable
    private RectF boundsOf(int id) {
        if (isButtonNode(id)) return id - BUTTON_BASE < mButtonCells.size() ? mButtonCells.get(id - BUTTON_BASE) : null;
        if (id == BADGE_NODE) return badgeHoldable() || badgeTappable() ? mBadge : null;
        if (id == DECK_NODE) {
            return deckNodeShown() ? new RectF(mDeck.deckLeft, mDeck.deckTop, mDeck.deckRight,
                mDeck.deckBottom) : null;
        }
        if (id == RUN_MORE_NODE) return mRunMore.isEmpty() ? null : mRunMore;
        if (id == WORKSPACES_MORE_NODE) return mCapsule.hiddenNumbers > 0 ? mCapsule.ellipsis : null;
        if (id >= WORKSPACE_BASE && id < WORKSPACE_BASE + NODE_SPAN) {
            int index = id - WORKSPACE_BASE;
            return index < mCapsule.cells.size() ? mCapsule.cells.get(index) : null;
        }
        if (id == READING_NODE) return mReading.isEmpty() ? null : mReading;
        if (id >= APP_BASE) return id - APP_BASE < mPinnedCells.size() ? mPinnedCells.get(id - APP_BASE) : null;
        if (id >= TOOL_BASE) return id - TOOL_BASE < mToolCells.size() ? mToolCells.get(id - TOOL_BASE) : null;
        if (!pipShown(id)) return null;
        RectF cell = new RectF();
        stripCell(id - mPipFirst, cell);
        return cell;
    }

    /**
     * The glyphs, spoken with the exact numbers they do not draw: "Processor 42%, Memory 61%,
     * Battery 87%, charging, Weather 21°". A reading with no number yet is left out.
     */
    @NonNull
    private static String glyphsSpoken(@NonNull Context context, @NonNull ReadingGlyphs glyphs) {
        StringBuilder out = new StringBuilder();
        spokenPercent(context, out, ReadingKind.CPU, glyphs.cpu());
        spokenPercent(context, out, ReadingKind.RAM, glyphs.ram());
        spokenPercent(context, out, ReadingKind.BATTERY, glyphs.battery());
        if (glyphs.charging() && glyphs.battery() >= 0) {
            out.append(", ").append(context.getString(R.string.control_bar_reading_charging));
        }
        if (!glyphs.weather().isEmpty()) {
            if (out.length() > 0) out.append(", ");
            out.append(context.getString(R.string.control_bar_reading,
                context.getString(readingLabel(ReadingKind.WEATHER)), glyphs.weather()));
        }
        return out.length() == 0 ? context.getString(R.string.control_bar_reading_none) : out.toString();
    }

    private static void spokenPercent(@NonNull Context context, @NonNull StringBuilder out,
                                      @NonNull ReadingKind kind, int percent) {
        if (percent < 0) return;
        if (out.length() > 0) out.append(", ");
        out.append(context.getString(R.string.control_bar_reading,
            context.getString(readingLabel(kind)), percent + "%"));
    }

    private static int readingLabel(@NonNull ReadingKind kind) {
        switch (kind) {
            case CPU: return R.string.control_bar_reading_cpu;
            case RAM: return R.string.control_bar_reading_ram;
            case WEATHER: return R.string.control_bar_reading_weather;
            case MEDIA: return R.string.control_bar_reading_media;
            case BATTERY:
            default: return R.string.control_bar_reading_battery;
        }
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

    private static int kindLabel(@NonNull WindowKind kind) {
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
            // Home's top row folded away over the keyboard has no nodes.
            boolean topRow = topRowLive();
            if (topRow) for (int i = 0; i < mStrip.count(); i++) ids.add(mPipFirst + i);
            if (topRow) for (int i = 0; i < mCapsule.cells.size(); i++) ids.add(WORKSPACE_BASE + i);
            if (topRow && mCapsule.hiddenNumbers > 0) ids.add(WORKSPACES_MORE_NODE);
            for (int i = 0; i < mToolCells.size(); i++) ids.add(TOOL_BASE + i);
            for (int i = 0; i < mPinnedCells.size(); i++) ids.add(APP_BASE + i);
            for (int i = 0; i < mButtonItems.size() && i < NODE_SPAN; i++) ids.add(BUTTON_BASE + i);
            if (!mRunMore.isEmpty()) ids.add(RUN_MORE_NODE);
            if (deckNodeShown()) ids.add(DECK_NODE);
            if (topRow && !mReading.isEmpty()) ids.add(READING_NODE);
            if (topRow && (badgeHoldable() || badgeTappable())) ids.add(BADGE_NODE);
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
            node.setBoundsInParent(rect);
            if (label == null) return;
            if (id == BADGE_NODE) {
                if (badgeHoldable()) {
                    node.setLongClickable(true);
                    node.addAction(new AccessibilityNodeInfoCompat.AccessibilityActionCompat(
                        AccessibilityNodeInfoCompat.ACTION_LONG_CLICK,
                        getContext().getString(R.string.control_bar_workspace_menu)));
                }
                if (badgeTappable() && mListEnabled) {
                    node.setClickable(true);
                    node.addAction(new AccessibilityNodeInfoCompat.AccessibilityActionCompat(
                        AccessibilityNodeInfoCompat.ACTION_CLICK,
                        getContext().getString(R.string.control_bar_workspace_list)));
                }
                // The steps through the places: the place above
                // (back) and below (forward), each only where there is one.
                if (mEditTap == null) {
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
                }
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
            if (id == READING_NODE) {
                // The tap is the next reading; the card of every reading is the long-press action.
                node.setLongClickable(true);
                node.addAction(AccessibilityNodeInfoCompat.ACTION_LONG_CLICK);
            }
            int pin = pinOfNode(id);
            if (pin >= 0 && pin < mPinCount && mEditTap == null) {
                // The moves a drag makes, for a screen reader.
                Context context = getContext();
                if (pin > 0) addPinAction(node, Listener.PIN_MOVE_LEFT, context.getString(R.string.deck_pin_move_left));
                if (pin < mPinCount - 1) {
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
            if (id >= TOOL_BASE && id - TOOL_BASE < mToolOrder.size() && mLitTool != null) {
                node.setSelected(mToolOrder.get(id - TOOL_BASE) == mLitTool);
            }
            ControlBarRows rows = mRows;
            if (id < TOOL_BASE && rows != null && id < rows.marks.size()) {
                node.setSelected(rows.marks.get(id).lit);
                if (!rows.home) {
                    // The hold opens the window's menu; each of its rows is an action of its own.
                    node.setLongClickable(true);
                    node.addAction(new AccessibilityNodeInfoCompat.AccessibilityActionCompat(
                        AccessibilityNodeInfoCompat.ACTION_LONG_CLICK,
                        getContext().getString(R.string.control_bar_tool_window_menu)));
                    List<WindowMenu.Row> actions = mListener.markActions(id);
                    for (int i = 0; i < actions.size(); i++) {
                        node.addAction(new AccessibilityNodeInfoCompat.AccessibilityActionCompat(
                            MARK_ACTION_BASE + i, WindowMenuView.label(getContext(), actions.get(i), true)));
                    }
                    // The moves a drag makes, for a screen reader or Switch Access.
                    List<com.termux.app.tiling.desktop.WindowMove> moves = mListener.markMoves(id);
                    for (int i = 0; i < moves.size() && i < MOVE_ACTION_MAX; i++) {
                        node.addAction(new AccessibilityNodeInfoCompat.AccessibilityActionCompat(
                            MOVE_ACTION_BASE + i, moves.get(i).label(getResources())));
                    }
                }
            }
        }

        @Override
        protected boolean onPerformActionForVirtualView(int id, int action, @Nullable Bundle arguments) {
            if (mEditTap != null && action == AccessibilityNodeInfoCompat.ACTION_LONG_CLICK
                    && labelOf(id) != null) {
                // A hold is no menu while the bar is edited: it opens the card like a tap.
                mEditTap.run();
                return true;
            }
            if (isButtonNode(id) && mEditTap == null
                    && (action == SECOND_KEY_ACTION || action == AccessibilityNodeInfoCompat.ACTION_LONG_CLICK)) {
                boolean done = performButton(id - BUTTON_BASE, action == SECOND_KEY_ACTION,
                    action == AccessibilityNodeInfoCompat.ACTION_LONG_CLICK);
                if (done) sendEventForVirtualView(id, AccessibilityEvent.TYPE_VIEW_CLICKED);
                return done;
            }
            if (id == BADGE_NODE && action == AccessibilityNodeInfoCompat.ACTION_LONG_CLICK && badgeHoldable()) {
                mListener.onPlaceHeld();
                sendEventForVirtualView(id, AccessibilityEvent.TYPE_VIEW_LONG_CLICKED);
                return true;
            }
            if (action == AccessibilityNodeInfoCompat.ACTION_LONG_CLICK && id == READING_NODE
                    && !mReading.isEmpty()) {
                mListener.onReadingHeld(readingCell(), null);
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
                mListener.onMarkHeld(id, markCell(id));
                sendEventForVirtualView(id, AccessibilityEvent.TYPE_VIEW_LONG_CLICKED);
                return true;
            }
            int pin = pinOfNode(id);
            if (pin >= 0 && mEditTap == null && action >= PIN_ACTION_BASE
                    && action <= PIN_ACTION_BASE + Listener.PIN_ADD_TO_MOVING) {
                return mListener.onPinAction(pin, action - PIN_ACTION_BASE);
            }
            if (mark && action >= MARK_ACTION_BASE && action < MARK_ACTION_BASE + MARK_ACTION_MAX) {
                List<WindowMenu.Row> actions = mListener.markActions(id);
                int index = action - MARK_ACTION_BASE;
                if (index >= actions.size()) return false;
                WindowMenu.Row row = actions.get(index);
                // Read before it runs: the row speaks of the window as it stood.
                String done = mListener.markActionDone(id, row);
                mListener.onMarkAction(id, row);
                if (done != null) announce(done);
                return true;
            }
            if (mark && action >= MOVE_ACTION_BASE && action < MOVE_ACTION_BASE + MOVE_ACTION_MAX) {
                List<com.termux.app.tiling.desktop.WindowMove> moves = mListener.markMoves(id);
                int index = action - MOVE_ACTION_BASE;
                if (index >= moves.size() || !mListener.onMarkMove(id, moves.get(index))) return false;
                announce(moves.get(index).done(getResources()));
                return true;
            }
            if (id == BADGE_NODE && (action == AccessibilityNodeInfoCompat.ACTION_SCROLL_FORWARD
                    || action == AccessibilityNodeInfoCompat.ACTION_SCROLL_BACKWARD)) {
                int step = action == AccessibilityNodeInfoCompat.ACTION_SCROLL_FORWARD ? 1 : -1;
                if (mEditTap != null || !mListener.canStepPlace(step)) return false;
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
        if (id < APP_BASE || id >= READING_NODE) return -1;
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

    /** The marks' row on a Workspace, beside the marks themselves: where a sideways swipe steps. */
    private boolean onMarkRow(float x, float y) {
        if (mRows == null || mRows.home || mStrip.count() == 0 || !inStripBand(x, y)) return false;
        float along = alongStrip(x, y);
        return along >= 0f && along <= mStripRoom;
    }

    /** Goes to the window one along from the focused one, {@code direction} 1 right or -1 left. */
    private void stepMark(int direction) {
        ControlBarRows rows = mRows;
        if (rows == null || rows.home) return;
        int index = MarkSlide.step(rows.marks, direction);
        if (index < 0) return;
        com.termux.app.haptics.Haptics.tick(this, HapticFeedbackConstants.CLOCK_TICK);
        mListener.onMark(index);
        mListener.onMarksSlid();
    }

    private static int hit(@NonNull List<RectF> cells, float x, float y) {
        for (int i = 0; i < cells.size(); i++) if (cells.get(i).contains(x, y)) return i;
        return -1;
    }
}
