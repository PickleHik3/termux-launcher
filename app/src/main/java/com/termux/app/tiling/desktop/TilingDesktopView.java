package com.termux.app.tiling.desktop;

import android.animation.Animator;
import android.animation.AnimatorListenerAdapter;
import android.animation.ValueAnimator;
import android.annotation.SuppressLint;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Outline;
import android.graphics.Paint;
import android.graphics.Rect;
import android.graphics.RectF;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.HapticFeedbackConstants;
import android.view.MotionEvent;
import android.view.View;
import android.view.VelocityTracker;
import android.view.ViewConfiguration;
import android.view.ViewGroup;
import android.view.ViewOutlineProvider;
import android.view.animation.PathInterpolator;
import android.widget.FrameLayout;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.termux.R;
import com.termux.app.chrome.BareGround;
import com.termux.app.chrome.GlassAnchor;
import com.termux.app.haptics.Haptics;
import com.termux.app.page.PlaceSide;
import com.termux.app.terminal.HostedFloatSlot;
import com.termux.app.terminal.WindowStateMark;
import com.termux.app.tiling.ScrollingColumns;
import com.termux.app.tiling.FloatGeometry;
import com.termux.app.tiling.Windows;
import com.termux.app.tiling.PushedEdge;
import com.termux.app.tiling.PushedEdgeFade;
import com.termux.app.tiling.LandingPlan;
import com.termux.app.tiling.navigation.StickyDrop;
import com.termux.app.tiling.SidewaysPan;
import com.termux.app.tiling.SlideFloor;
import com.termux.app.tiling.Beyond;
import com.termux.app.tiling.StackAxis;
import com.termux.app.tiling.StackStep;
import com.termux.app.tiling.PushPreview;
import com.termux.app.tiling.ScrollingLayoutPolicy;
import com.termux.app.tiling.RowSwipePolicy;
import com.termux.app.tiling.TilingInput;
import com.termux.app.tiling.TilingStack;
import com.termux.app.tiling.TilingLivePolicy;
import com.termux.app.tiling.TilingPane;
import com.termux.app.tiling.TilingWorkspace;
import com.termux.app.tiling.PaneKind;
import com.termux.app.tiling.PaneMarkLook;
import com.termux.app.tiling.PaneMarkPainter;
import com.termux.app.tiling.navigation.NavigationDrop;
import com.termux.app.tiling.navigation.NavigationEdgePan;
import com.termux.app.tiling.navigation.NavigationGesture;
import com.termux.app.tiling.navigation.NavigationSettle;
import com.termux.app.touch.OneFinger;
import com.termux.app.wall.BorderDrag;
import com.termux.app.wall.BorderGrabber;
import com.termux.app.wall.EdgeChevrons;
import com.termux.app.wall.EdgeGlow;
import com.termux.app.wall.SettleSpring;
import com.termux.app.window.AtOnce;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * The tiling desktop's Workspaces on screen: one page per live Workspace, stacked below Home, which
 * stands underneath this view. Each page holds its panes' frames on a strip that scrolls sideways;
 * a frame is a {@link HostedFloatSlot} the pane controller draws a shell in.
 *
 * <p>Motion is derived from one number, the position ({@link TilingLivePolicy#offsetPx}): moving
 * between places animates it and only sets each page's translation, so no frame lays anything out.
 * At rest on Home the view is invisible and takes no touches; while any Workspace shows, it takes
 * every touch that lands on it (panes get theirs, to their last row and column; a touch on the air
 * around them does nothing). A finger that drags on a gap between two panes (side by side or top over
 * bottom, in a strip {@link TilingInput#GAP_STRIP_DP} wide) resizes it at once, a double tap on it
 * snaps it. While it
 * drags the frames follow the finger by translation and a cut alone, with a handle on the gap; the
 * controller lays them out once when the finger lifts (ADR 0019), so nothing resizes per frame.
 *
 * <p>Floats (#421) stand above the tiles: each page has a Float layer over its strip, and the
 * pinned Floats share one layer over every page, which stays put while the Workspaces slide under
 * it and leaves with them for Home. A Home page's Floats stand in Home's own float layer ({@link
 * #setHomeFloats}), so they ride with Home's pages. A Float is moved by a drag on its name strip
 * and sized by a drag on its bottom-right corner; the drag moves only its translation (a resize
 * draws its outline), and the new box goes to the controller on lift.
 *
 * <p>Navigation mode (#433) takes every touch on the view: one finger slides the whole stack, the
 * places by the position and the page nearest the view sideways by its strip's translation, so
 * nothing is laid out while it slides; a long press on a pane carries it ({@link NavigationGesture},
 * {@link NavigationDrop}, {@link NavigationEdgePan}, {@link NavigationSettle}).
 *
 * <p>The controller ({@link TilingDesktop}) decides what is shown; this view only applies it.
 */
@SuppressLint("ViewConstructor")
public final class TilingDesktopView extends FrameLayout implements com.termux.app.chrome.LiveBackdrop.Container,
    com.termux.app.glass.GlassService.Shape, com.termux.app.terminal.RetroEffectBinder.BareRoom {

    /** What the view tells its controller. */
    public interface Listener {
        /**
         * A finger landed on pane {@code paneId}'s frame; the frame's content gets the touch too.
         * {@code downTime} is the touch's ({@link MotionEvent#getDownTime}), so the tap its content
         * reads can be told apart; {@link TilingDesktop#NO_TOUCH} when no touch reaches the content.
         */
        void onPanePressed(long paneId, long downTime);

        /**
         * Whether a finger on tile {@code paneId}'s body may become a row swipe
         * ({@link com.termux.app.tiling.RowSwipePolicy}): the pane is a terminal whose
         * program and selection give a sideways drag away. Asked as the finger lands and at the claim.
         */
        default boolean terminalGivesSwipe(long paneId) {
            return false;
        }

        /** Whether tile {@code paneId}'s program gets its sideways swipes; null while there is nothing to choose. */
        @Nullable
        default Boolean swipesToProgram(long paneId) {
            return null;
        }

        /** A row swipe on tile {@code paneId} lifted: the row steps one window {@code step} (-1 left, 1 right). */
        default boolean onTerminalSwipe(long paneId, int step) { return false; }

        /**
         * A row swipe on tile {@code paneId} sets off for {@code step} from the last window that way, and a place
         * lies past it: the screen goes there with the finger, begun already. Null where the row itself moves.
         */
        @Nullable
        default com.termux.app.touch.ScreenDrag swipePastTheRow(long paneId, int step) { return null; }

        /**
         * A held row swipe moved {@code layout}'s panes across the viewport's edge, or settled:
         * which of them show at {@code scroll} (a viewport {@code width} wide) changed, so the
         * panes are told without a relayout. Only on a crossing, never per move.
         */
        default void onRowSwipeVisibility(@NonNull ScrollingLayoutPolicy.Layout layout, float scroll, float width) {}

        /** The empty Workspace's New terminal was tapped. */
        void onNewTerminalPressed();

        /** The room the Workspaces have changed size; posted, never from inside a layout pass. */
        void onRoomChanged();

        /**
         * The room is changing size in the layout pass running now, before the panes are laid out
         * in it: they are laid out at what the last render gave them, and {@link #onRoomChanged}
         * gives them the new room in the next pass. Inside the pass: it may hold, never lay out.
         */
        default void onRoomChanging() {}

        /** A finger on gap {@code zone} (a column gap, a stack gap or a Dwindle split's) began to drag it. */
        void onGapDragBegin(@NonNull TilingInput.Zone zone);

        /** The drag has moved {@code dx}, {@code dy} px from where the finger went down. */
        void onGapDrag(@NonNull TilingInput.Zone zone, float dx, float dy);

        /** The gap drag ended (finger up or cancelled): the frames are laid out where it left them. */
        void onGapDragEnd();

        /** A double tap on gap {@code zone}: it snaps to the nearest preset. */
        void onGapSnap(@NonNull TilingInput.Zone zone);

        /** The screen a swipe on a title bar moves; null where a drag there picks the pane up at once. */
        @Nullable com.termux.app.touch.ScreenDrag titleBarDrag();

        /** A tap on pane {@code paneId}'s tab in a tabbed tile's strip: that pane shows. */
        void onTabPressed(long paneId);

        /**
         * A hold on pane {@code paneId}'s tab: navigation mode goes on, so the pane can be
         * carried out of its group. Returns whether the mode is on.
         */
        boolean onTabHeld(long paneId);

        /** A pane picked up from a tab was let go or cancelled: navigation mode goes off again. */
        void onTabCarryEnded();

        /** A pane button in pane {@code paneId}'s header was tapped; {@code anchor} is the button on screen. */
        default void onPaneButton(long paneId, @NonNull TilingTabStrip.Button button, @NonNull Rect anchor) {}

        /** A screen reader moved tab {@code paneId} one place {@code step} (-1 left, 1 right) in its group. */
        default void onTabMove(long paneId, int step) {}

        /** A screen reader took tab {@code paneId} out of its group into a pane of its own. */
        default void onTabDetach(long paneId) {}

        /** A tab slid along its row: {@code paneId} goes beside {@code besideId}, before or after it. */
        default void onTabSlid(long paneId, long besideId, boolean before) {}

        /** The moves a screen reader offers for pane {@code paneId} ({@link TilingDesktop#paneMoves}). */
        @NonNull
        default List<PaneMove> paneMoves(long paneId) {
            return java.util.Collections.emptyList();
        }

        /** A screen reader ran {@code move} on pane {@code paneId}; true when it acted. */
        default boolean onPaneMove(long paneId, @NonNull PaneMove move) {
            return false;
        }

        /**
         * Pane {@code paneId} lifted from a header (its tab, or with {@code wholeGroup} its
         * group by the grip) was let go on the place at {@code level} as {@code drop} says; a tab
         * drop with {@code slot} 0 or more goes in before that tab of the target's group (its count
         * appends), -1 appends.
         */
        default void onHeaderDrop(long paneId, boolean wholeGroup, int level, @NonNull NavigationDrop.Drop drop,
                                  int slot) {
            onNavigationDrop(paneId, level, drop);
        }

        /** A drag on Float {@code paneId}'s name strip, edge or corner ended: it stands at {@code box} now. */
        void onFloatBoxChanged(long paneId, @NonNull FloatGeometry.Box box);

        /** A move between places came to rest. */
        void onMoveSettled();

        /**
         * A navigation pan was let go and found no pane to settle on: the desktop decides at rest
         * what the pan built (live pane residency, ADR 0029 section 4).
         */
        default void onNavigationReleased() {}

        /**
         * Home has gone {@code travel} of the way out ({@link TilingLivePolicy#homeTravel}) along
         * {@code step}, 1 when none of it shows. Told as the position moves: a translation, never a
         * layout.
         */
        default void onHomeMoved(float travel, @NonNull StackStep step) {}

        /**
         * The stack's position or its ends changed: {@code position} is the one value a drag and a
         * settle both write ({@link #setPosition}), read on {@code step}, {@code firstLevel} the top of the
         * stack (Home, or Workspace 1 without it), {@code lastLevel} the lowest level a slide rests on without
         * a carried pane. Numbers only.
         */
        default void onStackMoved(float position, @NonNull StackStep step, int firstLevel, int lastLevel) {}

        /** As {@link #onStackMoved}, but the place in front only has another number: nothing on the screen moved. */
        default void onStackRenumbered(float position, @NonNull StackStep step, int firstLevel, int lastLevel) {
            onStackMoved(position, step, firstLevel, lastLevel);
        }

        /** Navigation mode (#433): the view slid (a pan or a carried pane at an edge); the live set may follow. */
        void onNavigationMoved();

        /** Navigation mode: a slide was let go; the view settles on {@code target}. */
        void onNavigationSettle(@NonNull NavigationSettle.Target target);

        /** Navigation mode: a tap on pane {@code paneId} of the place at {@code level}: it is focused and the mode ends. */
        void onNavigationTap(int level, long paneId);

        /** Navigation mode: carried pane {@code paneId} was let go on the place at {@code level} as {@code drop} says. */
        void onNavigationDrop(long paneId, int level, @NonNull NavigationDrop.Drop drop);

        /**
         * Where carried pane {@code paneId} lands if let go now as {@code drop} on the place at
         * {@code level}: the frame the drop will give it. {@code fromHeader},
         * {@code wholeGroup} and {@code slot} as {@link #onHeaderDrop} takes them. Asked once per
         * change of landing place.
         */
        @NonNull
        default LandingPlan.Landing landingOf(long paneId, boolean fromHeader, boolean wholeGroup, int level,
                                              @NonNull NavigationDrop.Drop drop, int slot) {
            return LandingPlan.Landing.HOME;
        }
    }

    /** One Float as the controller shows it. */
    static final class FloatSpec {
        final long paneId;
        @NonNull final String name;
        /** Where it stands in its layer's room, already clamped into it. */
        @NonNull final FloatGeometry.Box box;
        final boolean focused;
        final boolean pinned;
        /** What its titlebar shows: its pane's name and kind, as a tile's bar would. */
        @NonNull final TilingTabStrip.Tab tab;

        /** It stands on a Home page: its titlebar offers no Float. */
        final boolean home;

        /** Its own colour, which its titlebar pill wears ({@link TilingTabStrip#NO_HUE} for none). */
        final int hue;

        FloatSpec(long paneId, @NonNull String name, @NonNull FloatGeometry.Box box, boolean focused,
                  boolean pinned, @NonNull TilingTabStrip.Tab tab, boolean home, int hue) {
            this.home = home;
            this.hue = hue;
            this.paneId = paneId;
            this.tab = tab;
            this.name = name;
            this.box = box;
            this.focused = focused;
            this.pinned = pinned;
        }
    }

    /** The air around a Workspace's panes, in dp. */
    public static final float EDGE_DP = 8f;
    /** The square at a Float's bottom-right corner that sizes it, in dp. */
    static final float FLOAT_CORNER_DP = 32f;
    /** The band along a Float's sides and bottom that moves it, as its name strip does, in dp. */
    static final float FLOAT_EDGE_DP = 12f;
    /** A cursor's scroll whose fingers rested this long before they lifted throws nothing, in ms. */
    static final long PAN_STILL_MS = 100L;
    /** The focused pane's rim, in dp. */
    static final float RIM_DP = 2f;
    /** The band along a gap a carried pane lands in as a column of its own, in dp. */
    static final float NAVIGATION_GAP_CATCH_DP = 28f;
    /** The band along the screen's edges where a carried pane keeps the view moving, in dp. */
    static final float NAVIGATION_EDGE_DP = 48f;
    /** How often a carried pane held at an edge moves the view, in ms (it moves by the time that passed). */
    static final long NAVIGATION_EDGE_TICK_MS = 16L;
    /** How long a carried pane is held at an edge before the view moves one place that way, in ms. */
    static final long NAVIGATION_EDGE_DWELL_MS = 600L;
    /** The carried pane's own frame, faded where it stood. */
    static final float CARRIED_ALPHA = 0.35f;

    @NonNull private final Listener mListener;
    /** The pages from the top down, each of one Workspace ({@link Page#mWho}). */
    @NonNull private final List<Page> mPages = new ArrayList<>();
    /** The Workspaces from the top down by who they are ({@code TilingWorkspace#uid}), as {@link #stands} last said. */
    @NonNull private long[] mOrder = new long[0];
    /** The level of a page whose Workspace is no more: the layout that follows drops it. */
    private static final int GONE_LEVEL = -1;
    /** Each pane's state mark (#488) that draws, by pane id; a pane not here wears none. */
    @NonNull private Map<Long, WindowStateMark> mMarks = Collections.emptyMap();
    /** Draws the marks' badges on the frames; one for every frame, nothing allocated per frame. */
    @NonNull private final PaneMarkPainter mMarkPainter = new PaneMarkPainter();
    @NonNull private final float[] mBadge = new float[4];
    @NonNull private final EdgeChevrons mGlyph = new EdgeChevrons();
    @NonNull private final EdgeGlow mGlow = new EdgeGlow();
    @NonNull private final Handler mHandler = new Handler(Looper.getMainLooper());
    private final float mDensity;
    private final int mTouchSlop;
    @NonNull private PaneLook.Source mLook = PaneLook.DEFAULT;
    private boolean mHasHome;
    private float mPosition;
    /** The axis the stack moves along: every pan and throw reads it, and every placement {@link #mStep}. */
    @NonNull private StackAxis mAxis = StackAxis.BELOW;
    /** The step between Home's row and a Workspace: Home's own, but on the way to or from the Assistant beside one. */
    @NonNull private StackStep mStep = StackStep.ofHome(StackAxis.BELOW);
    /** How near a whole level the position stands for the stack to count as at rest on it. */
    private final SidewaysPan mSidewaysPan = new SidewaysPan();
    /** The pages' strips as a Beside drag reads and scrolls them. */
    private final SidewaysPan.Strips mStripsPan = new SidewaysPan.Strips() {
        @Override public float max(int level) {
            Page page = pageOn(level);
            ScrollingLayoutPolicy.Layout layout = page == null ? null : layoutOf(page);
            if (page == null || layout == null || page.mPicture.fullScreen()) return -1f;
            return Math.max(0f, layout.stripWidth - roomOf(page).width());
        }

        @Override public float scroll(int level) {
            Page page = pageOn(level);
            return page == null ? 0f : scrollOf(level, page);
        }

        @Override public void scrollTo(int level, float scroll) {
            Page page = pageOn(level);
            if (page == null) return;
            mPanScroll.put(page.mWho, scroll);
            if (page.mStrip.getTranslationX() != -scroll) page.mStrip.setTranslationX(-scroll);
        }
    };
    @Nullable private ValueAnimator mMotion;
    /** The frame whose claimed row swipe is held: a second finger anywhere cancels it. */
    @Nullable private PaneFrame mHeldSwipe;
    /** A second finger cancelled a held row swipe: the desktop takes the rest of that gesture. */
    private boolean mSwallowGesture;
    /** What a move looks like now: the slide, or the quick fade under Remove animations (#434). */
    @NonNull private StackMotion.Kind mMotionKind = StackMotion.Kind.SLIDE;
    /** Android's bars over the view's top and bottom: the edge bands stand inside them. */
    private int mInsetTop;
    private int mInsetBottom;
    /** Where the panes stand, in px as every page's viewport is laid out, the air around it. */
    @NonNull private final Rect mRoomPx = new Rect();
    /** The room a full-screen page stands in (#426): no air round it, Android's bars still clear. */
    @NonNull private final Rect mFullRoomPx = new Rect();
    /** The room a bare window fills, edge to edge (2026-12-16), as {@link #roomBounds} rounds it. */
    @NonNull private final Rect mBareRoomPx = new Rect();
    /**
     * The air over the room's top and under its bottom, px: up to the top bar's edge (or Android's
     * status bar) and down to the Dock's (or the keyboard's); and at a window's sides, out to the
     * view's or to the window beside. A pushed pane goes on into it and dissolves there
     * ({@link PushedEdge#cuts}); nothing else of a page draws in it at rest.
     */
    private int mAirTopPx;
    private int mAirBottomPx;
    private int mAirSidePx;
    /** The air of a window's side with another window beside it: half the space between, px. */
    private int mAirBetweenPx;
    /** How many windows the room shows side by side. */
    private int mWindowsShown = 1;
    /** The zone the finger went down in; CONTENT when the view is not tracking a gap. */
    @NonNull private TilingInput.Zone mZone = TilingInput.zoneNone();
    private boolean mTracking;
    private float mDownX;
    private float mDownY;
    /** A gap drag is running. */
    private boolean mGapResizing;
    private long mLastTapMs;
    /** The gap the last quick tap landed on, for its double tap; null for none. */
    @Nullable private String mLastTapGap;
    private int mGroundColor = Color.BLACK;
    /** The pinned Floats' layer: over every page, moving only as the Workspaces leave for Home. */
    @NonNull private final FrameLayout mPinnedHost;
    @NonNull private final FloatLayer mPinned;
    /** Home's own float layer's Floats, or null before the controller hands one over. */
    @Nullable private FloatLayer mHomeFloats;
    /** Navigation mode is on (#433): every touch on the view is the mode's. */
    private boolean mNavigating;
    @NonNull private final NavigationGesture mNav;
    @NonNull private final NavigationEdgePan mEdgePan;
    /** Each Workspace's strip as a slide in navigation mode left it, by who it is; none until one moves it. */
    @NonNull private final Map<Long, Float> mPanScroll = new HashMap<>();
    /** The levels the view may slide between: Home (or Workspace 1) to the last Workspace. */
    private int mFirstLevel;
    private int mLastLevel;
    /** The last level the wallpaper drifts to ({@link #setLevelBounds}); the first when no pane is open. */
    private int mTravelLevel;
    private float mNavDownX;
    private float mNavDownY;
    @NonNull private final Runnable mLongPress = this::onNavigationLongPress;
    @NonNull private final Runnable mEdgeFrame = this::onEdgeFrame;
    private boolean mEdgeFrameQueued;
    /** The pane carried, or {@link NavigationDrop#NO_PANE}; where the finger holds it, and its picture's size. */
    private long mCarried = NavigationDrop.NO_PANE;
    private float mCarryX;
    private float mCarryY;
    /** Where the carried pane would land now and on which place's page; null for nowhere. */
    @Nullable private NavigationDrop.Drop mDropAt;
    private int mDropLevel;
    @NonNull private final Paint mNavPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    @NonNull private final RectF mNavRect = new RectF();
    /** The landing frame: drawn while a pane is carried, and the pill flying home. */
    @NonNull private final LandingOverlay mLanding = new LandingOverlay(getContext(), new LandingOverlay.Host() {
        @Override public boolean stripOrigin(int level, @NonNull float[] out) {
            return TilingDesktopView.this.stripOrigin(level, out);
        }

        @Override public boolean laidFrame(int level, long id, @NonNull float[] out) {
            return TilingDesktopView.this.laidFrame(level, id, out);
        }

        @Override public void invalidate() {
            TilingDesktopView.this.invalidate();
        }
    });
    /** The landing place the frame shows: the drop, its page and its tab slot; null before the first of a carry. */
    @Nullable private NavigationDrop.Drop mLandingDrop;
    private int mLandingLevel;
    private int mLandingSlot;
    /** What the plan answered for it: where the pane lands, or home. */
    @NonNull private LandingPlan.Landing mLandingPlan = LandingPlan.Landing.HOME;
    /** The slide of a drop let go on a landing place, while it runs; see {@link LandingSlide}. */
    @NonNull private final List<LandingSlide> mSlides = new ArrayList<>();
    /** The page the carried pane slides onto. */
    @Nullable private Page mSlidePage;
    /** What waits on the slides' layout (the terminals' sizes); runs when the last one ends. */
    @Nullable private Runnable mAfterSlides;
    @NonNull private final float[] mLandingRect = new float[4];
    @NonNull private final float[] mLandingOrigin = new float[2];
    @NonNull private final RectF mTabShape = new RectF();

    public TilingDesktopView(@NonNull Context context, @NonNull Listener listener, boolean hasHome) {
        super(context);
        mListener = listener;
        mHasHome = hasHome;
        mDensity = getResources().getDisplayMetrics().density;
        mTouchSlop = ViewConfiguration.get(context).getScaledTouchSlop();
        mNav = new NavigationGesture(mTouchSlop, ViewConfiguration.getLongPressTimeout());
        mHandles = new GapHandles(mDensity);
        mEdgePan = new NavigationEdgePan(NAVIGATION_EDGE_DP * mDensity, NAVIGATION_EDGE_DWELL_MS);
        mFirstLevel = hasHome ? 0 : 1;
        mLastLevel = 1;
        mTravelLevel = mFirstLevel;
        setWillNotDraw(false);
        setClipChildren(true);
        setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
        mPosition = hasHome ? 0f : 1f;
        // Every frame on a Float's path is a container Live blur can record through, so a Float's
        // glass shows the tiles and lower places beneath it (glass on glass, live pane residency).
        mPinnedHost = new com.termux.app.chrome.LiveBackdropFrameLayout(context);
        mPinnedHost.setClipChildren(false);
        // The pinned layer slides away with Workspace 1 by translation: glass inside follows it.
        GlassAnchor.markCarrier(mPinnedHost);
        addView(mPinnedHost, new LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.MATCH_PARENT));
        mPinned = new FloatLayer(mPinnedHost);
        placePinned();
        applyVisibility();
    }

    /** Home came or went (Use as): without Home the view stands over the wallpaper at rest. */
    void setHasHome(boolean hasHome) {
        if (mHasHome == hasHome) return;
        mHasHome = hasHome;
        placePinned();
        placeHome();
        applyVisibility();
    }

    // ---- the titlebar --------------------------------------------

    /** Whether every pane's titlebar lies along its bottom edge: the one place the look's choice is read. */
    boolean titleBarAtBottom() {
        return mTitleBarAtBottom;
    }

    private boolean mTitleBarAtBottom;

    /**
     * The titlebar's side changed: every pane already standing (tiles, Workspace Floats, Home's
     * and the pinned layer's) moves its bar, swaps its content's inset and opens its controls on
     * the bar's other side. Called from {@link #setLook} with the look's choice.
     */
    void setTitleBarAtBottom(boolean atBottom) {
        if (atBottom == mTitleBarAtBottom) return;
        mTitleBarAtBottom = atBottom;
        for (Page page : mPages) {
            for (PaneFrame frame : page.mFrames.values()) frame.titleBarMoved();
            for (FloatFrame floating : page.mFloats.mFrames.values()) floating.titleBarMoved();
        }
        for (FloatFrame floating : mPinned.mFrames.values()) floating.titleBarMoved();
        if (mHomeFloats != null) for (FloatFrame floating : mHomeFloats.mFrames.values()) floating.titleBarMoved();
    }

    /** The titlebar's height, px: the rows it takes from every pane. */
    float titleBarPx() {
        float scaled = getResources().getDisplayMetrics().scaledDensity;
        return TilingTabStrip.heightPx(mDensity, mDensity > 0f ? scaled / mDensity : 1f);
    }

    @NonNull private final int[] mSpotAt = new int[2];
    @NonNull private final int[] mSpotRoot = new int[2];

    /** The colour a pane's glass is tinted with: its titlebar wears it a step stronger. */
    private int paneTint(@NonNull View view) {
        return mLook.groundColour(com.google.android.material.color.MaterialColors.getColor(view,
            com.google.android.material.R.attr.colorSurface, Color.BLACK));
    }

    // ---- what the controller sets ----------------------------------------------------------------

    /** The panes' look (#423): every frame wears it now and as it is made. */
    void setLook(@NonNull PaneLook.Source look) {
        mLook = look;
        // The bar's side first: frames that already stand move it, then restyle on the new one.
        setTitleBarAtBottom(look.titleBarAtBottom());
        for (Page page : mPages) {
            for (PaneFrame frame : page.mFrames.values()) frame.restyle();
            for (FloatFrame floating : page.mFloats.mFrames.values()) floating.restyle();
        }
        for (FloatFrame floating : mPinned.mFrames.values()) floating.restyle();
        if (mHomeFloats != null) for (FloatFrame floating : mHomeFloats.mFrames.values()) floating.restyle();
    }

    /** What the Workspaces' panes stand in cabinets of while a CRT is on; null where they keep their glass. */
    @Nullable private com.termux.app.chrome.RetroCase mRetroCase;

    @Nullable private com.termux.app.chrome.RetroCaseSkin mRetroSkin;
    /** What the skin wore when the panes last took it. */
    @Nullable private com.termux.app.chrome.RetroCase mRetroWorn;

    /** Under a CRT a shell is the screen of a set: draws the cabinet round it, into {@code kept} when there is one. */
    @Nullable
    private com.termux.app.chrome.RetroCaseSkin.Cabinet drawCabinet(@NonNull Canvas canvas,
            @Nullable com.termux.app.chrome.RetroCaseSkin.Cabinet kept, float width, float height, float top, float bottom,
            float shown) {
        if (mRetroCase == null || mRetroSkin == null) return kept;
        com.termux.app.chrome.RetroCaseSkin.Cabinet cabinet =
            kept == null ? new com.termux.app.chrome.RetroCaseSkin.Cabinet() : kept;
        mRetroSkin.drawCabinet(canvas, cabinet, width, height, top, bottom, shown);
        return cabinet;
    }

    @Nullable private com.termux.app.chrome.RetroVeilView mRetroLines;

    /** What lines a pane that is no terminal while the panes stand in cabinets; its look may have changed. */
    void setRetroLines(@Nullable com.termux.app.chrome.RetroVeilView lines) {
        mRetroLines = lines;
        for (Page page : mPages) {
            for (PaneFrame frame : page.mFrames.values()) frame.invalidate();
            for (FloatFrame floating : page.mFloats.mFrames.values()) floating.mContent.invalidate();
        }
        for (FloatFrame floating : mPinned.mFrames.values()) floating.mContent.invalidate();
        if (mHomeFloats != null) for (FloatFrame floating : mHomeFloats.mFrames.values()) floating.mContent.invalidate();
    }

    @NonNull private final int[] mScreenAt = new int[2];

    /** {@link TilingDesktop#bareScreens}. */
    int bareScreens(@NonNull float[] into) {
        if (!isShown()) return 0;
        int count = 0;
        for (Page page : mPages) {
            if (page.getVisibility() != VISIBLE) continue;
            float end = floorOnScreen(page);
            for (PaneFrame frame : page.mFrames.values()) {
                if (!frame.mBare || frame.getVisibility() != VISIBLE || count * 4 + 4 > into.length) continue;
                RectF box = frame.mCovered;
                if (!frame.linedBox(box)) continue;
                frame.getLocationOnScreen(mScreenAt);
                into[count * 4] = mScreenAt[0] + box.left;
                into[count * 4 + 1] = mScreenAt[1] + box.top;
                into[count * 4 + 2] = mScreenAt[0] + box.right;
                into[count * 4 + 3] = Math.min(mScreenAt[1] + box.bottom, end);
                if (into[count * 4 + 3] > into[count * 4 + 1]) count++;
            }
        }
        return count;
    }

    /** The panes stand in cabinets of what {@code skin} wears, their title bars a strip of it; their own glass while it wears none. */
    void setRetroCase(@NonNull com.termux.app.chrome.RetroCaseSkin skin) {
        mRetroSkin = skin;
        com.termux.app.chrome.RetroCase worn = skin.worn();
        com.termux.app.chrome.RetroCase frame = worn == null ? null : worn.frame;
        // Another control style leaves the cabinets as they are, but not a title line on the slab.
        if (java.util.Objects.equals(worn, mRetroWorn)) return;
        mRetroWorn = worn;
        mRetroCase = frame;
        setLook(mLook);
    }

    /**
     * The colour a Float stands on and a carried pane's picture wears. A Workspace's page has no
     * ground of its own: the wallpaper shows between and around its panes, whose look is the
     * only tint (round 3's grey slab).
     */
    void setGroundColor(int color) {
        mGroundColor = color;
    }

    /**
     * The room the panes stand in ({@code room}, in the view's coordinates) and how far
     * Android's bars reach over the view's top and bottom. The pages' viewports and the border
     * hold both read it, as {@link #roomBounds} rounds it. {@code airTop},
     * {@code airBottom} and {@code airSide} are the air above, below and at each side, which a pushed
     * pane goes on into ({@link #mAirTopPx}); {@code airBetween} is that beside another window, of which
     * the room shows {@code windowsShown}. {@code sideLeft} and {@code sideRight} are how far the frames
     * go on past the room under a camera at that side ({@link Windows.Metrics#withSides}).
     */
    void setRoom(@NonNull RectF room, @NonNull RectF fullRoom, @NonNull RectF bareRoom, int top, int bottom,
                 int airTop, int airBottom, int airSide, int airBetween, int windowsShown, int sideLeft, int sideRight) {
        mSideLeftPx = Math.max(0, sideLeft);
        mSideRightPx = Math.max(0, sideRight);
        mInsetTop = Math.max(0, top);
        mInsetBottom = Math.max(0, bottom);
        mAirTopPx = Math.max(0, airTop);
        mAirBottomPx = Math.max(0, airBottom);
        mAirSidePx = Math.max(0, airSide);
        mAirBetweenPx = Math.max(0, airBetween);
        mWindowsShown = windowsShown;
        trackpadAreaChanged();
        roomBounds(room, mRoomPx);
        roomBounds(fullRoom, mFullRoomPx);
        roomBounds(bareRoom, mBareRoomPx);
    }

    /** How far the frames go on past the room under a camera at that side, px ({@link #setRoom}). */
    private int mSideLeftPx;
    private int mSideRightPx;

    /** From where to where a bare pane's frame goes, under a camera at that side with it. */
    @Override
    public int roomLeftPx() {
        return clearLeft() - mSideLeftPx;
    }

    @Override
    public int roomRightPx() {
        return clearRight() + mSideRightPx;
    }

    /** The view's left and right clear of a camera at that side: where a finger, a pill or the pointer ends. */
    int clearLeft() {
        return mBareRoomPx.left;
    }

    int clearRight() {
        return mBareRoomPx.width() > 0 ? mBareRoomPx.right : getWidth();
    }

    /** The width and height a full-screen pane fills, in px (each page reads it for itself). */
    int fullRoomWidth() {
        return mFullRoomPx.width();
    }

    int fullRoomHeight() {
        return mFullRoomPx.height();
    }

    /** The room {@code page} stands in: the full one when its pane is full screen. */
    @NonNull
    private Rect roomOf(@Nullable Page page) {
        return page != null && page.mPicture.fullScreen() ? mFullRoomPx : mRoomPx;
    }


    /** {@code room} in whole px, as a page's viewport is laid out. */
    static void roomBounds(@NonNull RectF room, @NonNull Rect out) {
        int left = Math.round(room.left);
        int top = Math.round(room.top);
        out.set(left, top, left + Math.max(0, Math.round(room.width())),
            top + Math.max(0, Math.round(room.height())));
    }

    /** Whether a gap drag is running: the controller lays out without sliding the strip. */
    boolean isResizingGap() {
        return mGapResizing;
    }

    /** The page for the Workspace at {@code level}, made if it is not there. */
    @NonNull
    /**
     * Each pane's state mark (#488): {@code marks} holds the panes that wear one. Every frame
     * and folded tab whose mark changed draws again; frames made later read it as they draw.
     * {@code outside} is a layer of frames this view does not hold (Home's Floats), or null.
     */
    void setPaneMarks(@NonNull Map<Long, WindowStateMark> marks, @Nullable ViewGroup outside) {
        if (marks.equals(mMarks)) return;
        Map<Long, WindowStateMark> before = mMarks;
        mMarks = marks;
        invalidateMarked(this, before, marks);
        if (outside != null) invalidateMarked(outside, before, marks);
    }

    /** Pane {@code paneId}'s state mark. */
    @NonNull
    WindowStateMark markOf(long paneId) {
        WindowStateMark mark = mMarks.get(paneId);
        return mark == null ? WindowStateMark.NONE : mark;
    }

    private static void invalidateMarked(@NonNull ViewGroup group, @NonNull Map<Long, WindowStateMark> before,
                                         @NonNull Map<Long, WindowStateMark> after) {
        for (int i = 0; i < group.getChildCount(); i++) {
            View child = group.getChildAt(i);
            if (child instanceof PaneFrame) {
                long id = ((PaneFrame) child).mPaneId;
                if (before.get(id) != after.get(id)) child.invalidate();
            }
            if (child instanceof ViewGroup) invalidateMarked((ViewGroup) child, before, after);
        }
    }

    /** Whether the page of {@code level} is made already; {@link #pageAt} makes it. */
    boolean hasPage(int level) {
        return pageOn(level) != null;
    }

    /** The page of the Workspace at {@code level}; null for none made. */
    @Nullable
    private Page pageOn(int level) {
        for (int i = 0; i < mPages.size(); i++) if (mPages.get(i).mLevel == level) return mPages.get(i);
        return null;
    }

    Page pageAt(int level) {
        Page page = pageOn(level);
        if (page == null) {
            page = new Page(getContext(), whoAt(level, mOrder));
            page.mLevel = level;
            mPages.add(page);
            sortPages();
            addView(page, indexOfChild(mPinnedHost), new LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT));
            placePage(page);
        }
        return page;
    }

    private void sortPages() {
        mPages.sort((a, b) -> Integer.compare(a.mLevel, b.mLevel));
    }

    /** Drops every page whose level is not in {@code live}. */
    void keepPages(@NonNull Set<Integer> live) {
        for (Iterator<Page> it = mPages.iterator(); it.hasNext(); ) {
            Page page = it.next();
            if (live.contains(page.mLevel)) continue;
            it.remove();
            letGo(page);
        }
    }

    private void letGo(@NonNull Page page) {
        LandingSlide slide = slideOn(page);
        if (slide != null) slide.finish();
        removeView(page);
    }

    /**
     * Workspace {@code closed} is no more, and its last pane went to {@code heir}, which has its number, {@code level},
     * now: the pane stays where it is, so the page under it is the heir's from here on. Before {@link #stands} tells of
     * it. False where no pane of the heir is on that page, where the closed one stood at another level, or where it is
     * not the one on the screen: a carry has gone on.
     */
    boolean passOn(long closed, @NonNull TilingWorkspace heir, int level) {
        Page kept = pageOn(level);
        if (kept == null || kept.mWho != closed || frontLevel() != level) return false;
        boolean went = false;
        for (TilingPane pane : heir.panes()) went |= kept.holds(pane.id());
        if (!went) return false;
        for (Iterator<Page> it = mPages.iterator(); it.hasNext(); ) {
            Page page = it.next();
            if (page.mWho != heir.uid()) continue;
            it.remove();
            letGo(page);
        }
        kept.mWho = heir.uid();
        return true;
    }

    /** Who stands at {@code level} in {@code order}: a Workspace's own mark, or one for a level that has none. */
    private static long whoAt(int level, @NonNull long[] order) {
        return level > 0 && level <= order.length ? order[level - 1] : -level;
    }

    /** The level {@code who} stands at now; {@link #GONE_LEVEL} for nobody. */
    private int levelOf(long who) {
        for (int i = 0; i < mOrder.length; i++) if (mOrder[i] == who) return i + 1;
        return who == 0L || -who > mOrder.length ? (int) -who : GONE_LEVEL;
    }

    /** Where the Workspace that stood at {@code level} in {@code before} stands now; {@code level} where it closed. */
    private int levelNow(int level, @NonNull long[] before) {
        int now = levelOf(whoAt(level, before));
        return now == GONE_LEVEL ? level : now;
    }

    /**
     * The Workspaces stand as {@code order} says, from the top down by who they are. A Workspace that has another
     * number than it had keeps its page, its strip where a pan left it, and its place on the screen: nothing of it
     * slides. To be told before anyone asks for a page by the new numbers.
     */
    void stands(@NonNull long[] order) {
        if (java.util.Arrays.equals(order, mOrder)) return;
        long[] before = mOrder;
        boolean levels = mStep.isHomes(mAxis);
        int held = mMotion != null ? mMotionLevel : mPlaceDragging ? mPlaceDragLevel : frontLevel();
        mOrder = order;
        int by = levelNow(held, before) - held;
        for (Page page : mPages) {
            page.mLevel = levelOf(page.mWho);
            if (page.mLevel == GONE_LEVEL) page.setVisibility(INVISIBLE);
        }
        sortPages();
        mPanScroll.keySet().removeIf(who -> levelOf(who) == GONE_LEVEL);
        mMotionLevel = levelNow(mMotionLevel, before);
        mPlaceDragLevel = levelNow(mPlaceDragLevel, before);
        mDropLevel = levelNow(mDropLevel, before);
        mLandingLevel = levelNow(mLandingLevel, before);
        mLanding.standOn(levelNow(mLanding.level(), before));
        mDropIndex = null;
        // A landing was planned by the old numbers.
        layoutsChanged();
        // A step between the Assistant and a Workspace leads to that one still, and is as far along.
        if (!levels) mStep = new StackStep(mStep.side, levelNow(mStep.level, before));
        if (!levels || by == 0) {
            for (Page page : mPages) placePage(page);
            return;
        }
        mMotionShift += by;
        mRenumbered = true;
        setPosition(mPosition + by);
        mRenumbered = false;
    }

    /** The level the running move ends on, and by how much the numbers changed under it. */
    private int mMotionLevel;
    private float mMotionShift;
    /** The position changes with the numbers alone: nothing on the screen moves. */
    private boolean mRenumbered;

    /** Told once whenever the panes come to rest after moving without a layout; null for none. */
    @Nullable private Runnable mRestListener;

    /** Told when a bare pane's terminal wears another ground ({@link PaneFrame#woreGround}). */
    @Nullable private Runnable mWornGroundListener;

    void setWornGroundListener(@Nullable Runnable listener) {
        mWornGroundListener = listener;
    }

    /** Told when a bare pane's picture bends another way ({@link PaneFrame#curved}). */
    @Nullable private Runnable mCurveListener;

    void setCurveListener(@Nullable Runnable listener) {
        mCurveListener = listener;
    }

    /**
     * The bend bare pane {@code paneId}'s picture has on page {@code level}, 0 for a flat one or no
     * such pane; the rect it is worked out over, in the pane's own px, into {@code rect}: where it
     * lands, for one on its way there.
     */
    float bareCurveOf(int level, long paneId, @NonNull float[] rect) {
        PaneFrame frame = hasPage(level) ? pageAt(level).frameOf(paneId) : null;
        if (frame == null) return 0f;
        LandingSlide slide = slideOn(pageAt(level));
        if (slide == null || !slide.bareBoxAtEnd(frame, rect)) System.arraycopy(frame.mCurveRect, 0, rect, 0, 4);
        return frame.mCurve;
    }

    /** Whether a pane of page {@code level} is on its way to full screen or back. */
    boolean fullOnItsWay(int level) {
        LandingSlide slide = hasPage(level) ? slideOn(pageAt(level)) : null;
        return slide != null && slide.full();
    }

    /** Whether that pane is a Float. */
    boolean floatOnItsWay(int level) {
        LandingSlide slide = hasPage(level) ? slideOn(pageAt(level)) : null;
        return slide != null && slide.overTiles();
    }

    /** Whether a slide holds the pane that page {@code level} draws for a Float: landed, it wears a glass of its own. */
    boolean floatLands(int level) {
        if (!hasPage(level) || slideOn(pageAt(level)) == null) return false;
        PaneFrame frame = pageAt(level).mFrames.get(pageAt(level).mPicture.floatPane);
        return frame != null && frame.mBetween;
    }

    /** Whether Float {@code paneId} is shown as one, or on its way to full screen or back, on page {@code level}. */
    boolean showsFloat(int level, long paneId) {
        FloatFrame floating = floatFrameOf(paneId);
        return floating != null ? floating.isShown() && floating.getWidth() > 0
            : fullOnItsWay(level) && pageAt(level).frameOf(paneId) != null;
    }

    /** Whether a pane of page {@code level} is on its way to full screen, the page's ground still in sight round it. */
    boolean goesFull(int level) {
        if (!hasPage(level) || !pageAt(level).mPicture.fullScreen()) return false;
        LandingSlide slide = slideOn(pageAt(level));
        return slide != null && slide.full();
    }

    /**
     * What pane {@code paneId} wears on page {@code level}, which the layout makes bare there; null
     * without the pane. Asked as the layout turns it bare, before a slide lets its frame
     * take the look, so the screen around it changes with that motion rather than after it.
     */
    @Nullable
    BareGround bareGround(int level, long paneId) {
        if (!hasPage(level)) return null;
        PaneFrame frame = pageAt(level).frameOf(paneId);
        return frame != null ? frame.bareGround() : null;
    }

    /** Whether pane {@code paneId} wears its ground already: false for a shell's not dressed yet. */
    boolean groundWorn(int level, long paneId) {
        PaneFrame frame = hasPage(level) ? pageAt(level).frameOf(paneId) : null;
        return frame == null || frame.groundWorn();
    }

    /**
     * {@code listener} hears once each time the panes come to rest after a motion no layout
     * follows (a move between places, a column strip's slide or fade, a strip's jump): edit
     * mode's outlines are measured again then (round 5 review P2-3). Never per frame.
     */
    void setRestListener(@Nullable Runnable listener) {
        mRestListener = listener;
    }

    private void notifyRest() {
        Runnable listener = mRestListener;
        if (listener != null) listener.run();
    }

    /** Where a pane stands on screen, for edit mode's outlines. */
    interface PaneSpot {
        void pane(long paneId, int left, int top, int right, int bottom, float radiusPx);
    }

    /**
     * Each pane of the place in front as it stands on screen, with its corner: the Workspace's
     * panes and Floats, then the pinned Floats and Home's, wherever they show. Read once per
     * change by edit mode; nothing is held.
     */
    void forEachPaneOnScreen(@NonNull PaneSpot spot) {
        int[] at = new int[2];
        Page front = pageOn(frontLevel());
        if (front != null && front.isShown()) {
            for (Map.Entry<Long, PaneFrame> entry : front.mFrames.entrySet())
                spot(entry.getKey(), entry.getValue(), entry.getValue().radiusPx(), at, spot);
            for (Map.Entry<Long, FloatFrame> entry : front.mFloats.mFrames.entrySet())
                spot(entry.getKey(), entry.getValue(), entry.getValue().floatRadiusPx(), at, spot);
        }
        for (Map.Entry<Long, FloatFrame> entry : mPinned.mFrames.entrySet())
            spot(entry.getKey(), entry.getValue(), entry.getValue().floatRadiusPx(), at, spot);
        if (mHomeFloats != null) {
            for (Map.Entry<Long, FloatFrame> entry : mHomeFloats.mFrames.entrySet())
                spot(entry.getKey(), entry.getValue(), entry.getValue().floatRadiusPx(), at, spot);
        }
    }

    private static void spot(long paneId, @NonNull View frame, float radiusPx, @NonNull int[] at,
                             @NonNull PaneSpot spot) {
        if (!frame.isShown() || frame.getWidth() <= 0 || frame.getHeight() <= 0) return;
        frame.getLocationOnScreen(at);
        Rect shown = new Rect(0, 0, frame.getWidth(), frame.getHeight());
        if (frame instanceof PaneFrame && !((PaneFrame) frame).shownPart(shown)) return;
        spot.pane(paneId, at[0] + shown.left, at[1] + shown.top, at[0] + shown.right, at[1] + shown.bottom, radiusPx);
    }

    /** The pane whose card is open (#496): its pill wears the accent; NO_PANE for none. */
    private long mCardPane = TilingStack.NO_PANE;

    /** Pane {@code paneId}'s card opened ({@code open}) or closed: its pill wears the accent while open. */
    void setCardOpen(long paneId, boolean open) {
        long next = open ? paneId : mCardPane == paneId ? TilingStack.NO_PANE : mCardPane;
        if (next == mCardPane) return;
        PaneFrame was = mCardPane == TilingStack.NO_PANE ? null : frameOf(mCardPane);
        mCardPane = next;
        if (was != null) was.setCardOpen(false);
        PaneFrame now = next == TilingStack.NO_PANE ? null : frameOf(next);
        if (now != null) now.setCardOpen(true);
    }

    /** What the frame of pane {@code paneId} holds, under its title bar: the terminal, or what an app draws in; null for none. */
    @Nullable
    View contentOf(long paneId) {
        PaneFrame frame = frameOf(paneId);
        if (frame == null) return null;
        com.termux.view.TerminalView terminal = frame.terminalIn(frame, 0);
        if (terminal != null) return terminal;
        return frame.getChildCount() > 0 ? frame.getChildAt(0) : null;
    }

    /** Every pane that has a frame on any page, tiled or a Float: {@link #frameOf} finds each. */
    void forEachFrame(@NonNull java.util.function.LongConsumer each) {
        for (Page page : mPages) {
            for (long id : page.mFrames.keySet()) each.accept(id);
            for (long id : page.mFloats.mFrames.keySet()) each.accept(id);
        }
        for (long id : mPinned.mFrames.keySet()) each.accept(id);
        if (mHomeFloats != null) for (long id : mHomeFloats.mFrames.keySet()) each.accept(id);
    }

    /** The frame of pane {@code paneId} on any page, or null. */
    @Nullable
    PaneFrame frameOf(long paneId) {
        for (Page page : mPages) {
            PaneFrame frame = page.mFrames.get(paneId);
            if (frame != null) return frame;
            FloatFrame floating = page.mFloats.mFrames.get(paneId);
            if (floating != null) return floating.mContent;
        }
        FloatFrame floating = mPinned.mFrames.get(paneId);
        if (floating == null && mHomeFloats != null) floating = mHomeFloats.mFrames.get(paneId);
        return floating == null ? null : floating.mContent;
    }

    /** One open Float: its pane id and its frame. */
    interface FloatVisitor {
        void onFloat(long paneId, @NonNull FloatFrame frame);
    }

    /** Every open Float of every layer (Workspace pages, pinned, Home's), in no order. */
    void forEachFloat(@NonNull FloatVisitor visitor) {
        for (Page page : mPages)
            for (Map.Entry<Long, FloatFrame> e : page.mFloats.mFrames.entrySet()) visitor.onFloat(e.getKey(), e.getValue());
        for (Map.Entry<Long, FloatFrame> e : mPinned.mFrames.entrySet()) visitor.onFloat(e.getKey(), e.getValue());
        if (mHomeFloats != null)
            for (Map.Entry<Long, FloatFrame> e : mHomeFloats.mFrames.entrySet()) visitor.onFloat(e.getKey(), e.getValue());
    }

    /** The Float frame of pane {@code paneId} in any layer, or null. */
    @Nullable
    FloatFrame floatFrameOf(long paneId) {
        PaneFrame frame = frameOf(paneId);
        return frame != null && frame.getParent() instanceof FloatFrame ? (FloatFrame) frame.getParent() : null;
    }

    /** Shows the pinned Floats ({@code floats}, in {@code room}) over every page. */
    void setPinnedFloats(@NonNull List<FloatSpec> floats, @NonNull FloatGeometry.Room room) {
        mPinned.set(floats, room);
        // A pinned float is a pane on every page: each page counts it for its cue.
        for (Page page : mPages) page.applyCrowd();
        applyPinnedCrowd();
    }

    /** The pinned Floats wear the cue by what the front page holds beside them. */
    private void applyPinnedCrowd() {
        Page front = pageOn(frontLevel());
        int onPage = front == null ? 0 : front.paneCount();
        boolean crowded = FocusRim.crowded(onPage, 0, mPinned.mFrames.size());
        for (FloatFrame floating : mPinned.mFrames.values()) floating.setCrowded(crowded);
    }

    /** The pinned Floats' layer, which every page slides under. */
    @NonNull
    ViewGroup pinnedLayer() {
        return mPinnedHost;
    }

    /**
     * Shows a Home page's Floats ({@code floats}, in {@code room} in its coordinates) in Home's own
     * float layer {@code layer}, as frames of their own; none when {@code layer} is null.
     */
    void setHomeFloats(@Nullable ViewGroup layer, @NonNull List<FloatSpec> floats,
                       @NonNull FloatGeometry.Room room) {
        if (mHomeFloats != null && mHomeFloats.mHost != layer) {
            mHomeFloats.set(Collections.<FloatSpec>emptyList(), room);
            mHomeFloats = null;
        }
        if (layer == null) return;
        if (mHomeFloats == null) mHomeFloats = new FloatLayer(layer);
        mHomeFloats.set(floats, room);
        mHomeFloats.standOver(mHomeFloorPx);
    }

    /** Where the Dock on Home's keyboard is drawn, px down the window; NaN with no keyboard up. */
    private float mHomeFloorPx = Float.NaN;

    /** Home's Floats stand over what a keyboard brings up to {@code topInWindowPx}: per frame, translations only. */
    void setHomeFloor(float topInWindowPx) {
        mHomeFloorPx = topInWindowPx;
        if (mHomeFloats != null) mHomeFloats.standOver(topInWindowPx);
    }

    /** Whether a move between places is running. */
    boolean isMoving() {
        return mMotion != null;
    }

    /** Whether {@code level} alone shows: no move is under way and no finger holds the stack. */
    boolean standsOn(int level) {
        return mPosition == level && mMotion == null && !mPlaceDragging;
    }

    /** The position, a level: 0 Home, n Workspace n; a share of the way on a step of the Assistant's ({@link StackStep}). */
    float position() {
        return mPosition;
    }

    /** The level the stack stands on, or is nearest to while it moves. */
    int frontLevel() {
        return mStep.levelAt(mPosition, mAxis);
    }

    /** Values {@link #windowOutlinesOnScreen} writes per window: a hole's, as the ground strip reads them. */
    public static final int OUTLINE_STRIDE = com.termux.app.chrome.WorkspaceGround.HOLE_STRIDE;

    @NonNull private final int[] mOutlineAt = new int[2];
    @NonNull private final Outline mOutlineScratch = new Outline();
    @NonNull private final android.graphics.Rect mOutlineRect = new android.graphics.Rect();
    @NonNull private final android.graphics.Rect mOutlineClip = new android.graphics.Rect();
    @NonNull private final android.graphics.Rect mOutlineWhole = new android.graphics.Rect();

    /**
     * Writes where each window shown on the Workspaces stands on screen, tiled and floating, as
     * its rounded outline ({@link #OUTLINE_STRIDE} values each, in px), up to {@code into}'s room;
     * returns how many. The Wallpaper tint leaves these out (WorkspaceGround): a pane shows the
     * wallpaper as its own look says. Allocates nothing; asked each frame the tint is in sight.
     */
    public int windowOutlinesOnScreen(@NonNull float[] into) {
        if (getVisibility() != View.VISIBLE || !isShown()) return 0;
        // Asked before the frames on their way heard that this view moved, on the frame it did.
        if (mMovedPx != 0 && !isInLayout()) tellMoved();
        mShownLeft = Float.NEGATIVE_INFINITY;
        mShownRight = Float.POSITIVE_INFINITY;
        getLocationOnScreen(mOutlineAt);
        mShownBottom = getClipChildren() ? mOutlineAt[1] + getHeight() : Float.POSITIVE_INFINITY;
        // The app drawer cuts this view at its card's bottom: the tint is whole below, over bare wallpaper.
        if (getClipBounds(mOutlineClip)) mShownBottom = Math.min(mShownBottom, mOutlineAt[1] + mOutlineClip.bottom);
        int room = into.length / OUTLINE_STRIDE * FADE_STRIDE;
        if (mOutlineFades.length < room) mOutlineFades = new float[room];
        return outlinesUnder(this, into, 0);
    }

    /** Values {@link #windowFadesOnScreen} writes per window. */
    static final int FADE_STRIDE = com.termux.app.chrome.WorkspaceGround.FADE_STRIDE;
    /** How each window of the last walk dissolves at its sides; grown once to the asker's room. */
    @NonNull private float[] mOutlineFades = new float[0];

    /** How the first {@code count} windows of the last {@link #windowOutlinesOnScreen} dissolve at their sides. */
    public void windowFadesOnScreen(@NonNull float[] into, int count) {
        System.arraycopy(mOutlineFades, 0, into, 0, count * FADE_STRIDE);
    }

    /**
     * Window {@code i}'s dissolving sides, from its outline {@code into} at {@code at}, just read
     * ({@link #outlineOnScreen}) and not yet cut by its page. The corners it keeps are round again.
     */
    private void fadesOf(@NonNull View child, @NonNull float[] into, int at, int i) {
        int to = i * FADE_STRIDE;
        java.util.Arrays.fill(mOutlineFades, to, to + FADE_STRIDE, 0f);
        if (!(child instanceof PaneFrame) || !((PaneFrame) child).fadesCut()) return;
        PaneFrame frame = (PaneFrame) child;
        // The fades end where the frame's clip does, scaled as the frame is.
        float scaleX = (into[at + 2] - into[at]) / Math.max(1, frame.mClip.width());
        float scaleY = (into[at + 3] - into[at + 1]) / Math.max(1, frame.mClip.height());
        for (int side = 0; side < 4; side++) {
            mOutlineFades[to + side] = into[at + side];
            mOutlineFades[to + 4 + side] = frame.mCutReach[side] * (side % 2 == 0 ? scaleX : scaleY);
        }
        // A keyboard's cover cuts sides that don't dissolve: square, as before.
        if (frame.mCover == null) into[at + 4] = Math.max(0f, mOutlineScratch.getRadius()) * Math.min(scaleX, scaleY);
    }

    @NonNull private final float[] mRestOutline = new float[OUTLINE_STRIDE];

    /**
     * Where {@code paneId}'s outline on Workspace {@code level} ends, px on screen, with that
     * Workspace at rest: its slide is left out. Cut at this view's bottom, which moves up for the
     * keyboard a frame before the panes are laid out again. NaN while it shows nothing. Allocates
     * nothing.
     */
    float restingBottomOnScreen(int level, long paneId) {
        if (!hasPage(level)) return Float.NaN;
        Page page = pageAt(level);
        PaneFrame frame = page.frameOf(paneId);
        if (frame == null || !outlineOnScreen(frame, mRestOutline, 0)) return Float.NaN;
        getLocationOnScreen(mOutlineAt);
        return Math.min(mRestOutline[3] - page.getTranslationY(), mOutlineAt[1] + getHeight());
    }

    /** The sides on screen the walk's windows are cut at: their page's viewport's ({@link #narrowShown}). */
    private float mShownLeft;
    private float mShownRight;
    /**
     * This view's bottom, which cuts them too, as their page's floor does: it moves up for a keyboard a frame
     * before they are laid out again.
     */
    private float mShownBottom;

    /**
     * Narrows the shown sides to {@code group}'s clip: the window next to the one in front lies
     * out past the viewport, over the camera's strip or the Dock's rail, and shows nothing there.
     */
    private void narrowShown(@NonNull View group) {
        if (!group.getClipBounds(mOutlineClip)) return;
        float scale = 1f;
        for (View up = group; up != null; up = up.getParent() instanceof View ? (View) up.getParent() : null) {
            scale *= up.getScaleX();
        }
        group.getLocationOnScreen(mOutlineAt);
        mShownLeft = Math.max(mShownLeft, mOutlineAt[0] + mOutlineClip.left * scale);
        mShownRight = Math.min(mShownRight, mOutlineAt[0] + mOutlineClip.right * scale);
    }

    /**
     * Where the floor {@code page} draws above stands on screen, the keyboard's top on its way
     * ({@link #clipAtFloor}): nothing of the page shows below it. Infinite with none.
     */
    private float floorOnScreen(@NonNull View page) {
        float floor = floorPx(page, reachPx());
        if (Float.isNaN(floor)) return Float.POSITIVE_INFINITY;
        getLocationOnScreen(mOutlineAt);
        return mOutlineAt[1] + floor;
    }

    /** Cuts the outline at {@code at} to the shown sides and bottom; false when nothing is left of it. */
    private boolean cutToShown(@NonNull float[] into, int at) {
        into[at] = Math.max(into[at], mShownLeft);
        into[at + 2] = Math.min(into[at + 2], mShownRight);
        into[at + 3] = Math.min(into[at + 3], mShownBottom);
        return into[at + 2] > into[at] && into[at + 3] > into[at + 1];
    }

    /**
     * The screen rects of the windows whose picture may come from a surface behind the launcher's
     * own (a Linux app's, the Display's), four numbers each into {@code into}; answers how many.
     */
    int surfaceWindowsOnScreen(@NonNull float[] into) {
        if (getVisibility() != View.VISIBLE || !isShown()) return 0;
        return surfacesUnder(this, into, 0);
    }

    private int surfacesUnder(@NonNull ViewGroup group, @NonNull float[] into, int count) {
        for (int i = 0; i < group.getChildCount() && count * 4 + 4 <= into.length; i++) {
            View child = group.getChildAt(i);
            if (child.getVisibility() != View.VISIBLE || child.getAlpha() <= 0f) continue;
            if (child instanceof PaneFrame) {
                if (((PaneFrame) child).mGround == PaneFrame.GROUND_SHELL
                        || !outlineOnScreen(child, mSurfaceOutline, 0)) continue;
                System.arraycopy(mSurfaceOutline, 0, into, count * 4, 4);
                count++;
            } else if (child instanceof ViewGroup) {
                count = surfacesUnder((ViewGroup) child, into, count);
            }
        }
        return count;
    }

    @NonNull private final float[] mSurfaceOutline = new float[OUTLINE_STRIDE];

    private int outlinesUnder(@NonNull ViewGroup group, @NonNull float[] into, int count) {
        for (int i = 0; i < group.getChildCount(); i++) {
            if (count * OUTLINE_STRIDE + OUTLINE_STRIDE > into.length) return count;
            View child = group.getChildAt(i);
            if (child.getVisibility() != View.VISIBLE || child.getAlpha() <= 0f) continue;
            float ground = child instanceof PaneFrame ? ((PaneFrame) child).groundBehind() : 0f;
            if (ground >= 1f) continue;
            if (child instanceof PaneFrame || child instanceof FloatFrame) {
                int at = count * OUTLINE_STRIDE;
                if (!outlineOnScreen(child, into, at)) continue;
                fadesOf(child, into, at, count);
                if (cutToShown(into, at)) {
                    into[at + 5] = ground;
                    count++;
                }
            } else if (child instanceof ViewGroup) {
                float left = mShownLeft;
                float right = mShownRight;
                float bottom = mShownBottom;
                narrowShown(child);
                if (group == this) mShownBottom = Math.min(mShownBottom, floorOnScreen(child));
                count = outlinesUnder((ViewGroup) child, into, count);
                mShownLeft = left;
                mShownRight = right;
                mShownBottom = bottom;
            }
        }
        return count;
    }

    /** {@code frame}'s outline on screen, scaled as its parents scale it; false when it has none. */
    private boolean outlineOnScreen(@NonNull View frame, @NonNull float[] into, int at) {
        if (frame.getWidth() <= 0 || frame.getHeight() <= 0) return false;
        ViewOutlineProvider provider = frame.getOutlineProvider();
        mOutlineScratch.setEmpty();
        if (provider != null) provider.getOutline(frame, mOutlineScratch);
        float radius = 0f;
        if (mOutlineScratch.getRect(mOutlineRect)) {
            radius = Math.max(0f, mOutlineScratch.getRadius());
        } else {
            mOutlineRect.set(0, 0, frame.getWidth(), frame.getHeight());
        }
        // Only what shows is a hole: a frame folded into a capsule shows nothing, a covered or
        // pushed one only its clip. Cut square there, the clip's corner is no longer round.
        if (frame.getClipBounds(mOutlineClip)) {
            mOutlineWhole.set(mOutlineRect);
            if (!mOutlineRect.intersect(mOutlineClip) || mOutlineRect.isEmpty()) return false;
            if (!mOutlineRect.equals(mOutlineWhole)) radius = 0f;
        }
        float scaleX = 1f;
        float scaleY = 1f;
        for (View up = frame; up != null; up = up.getParent() instanceof View ? (View) up.getParent() : null) {
            scaleX *= up.getScaleX();
            scaleY *= up.getScaleY();
        }
        frame.getLocationOnScreen(mOutlineAt);
        into[at] = mOutlineAt[0] + mOutlineRect.left * scaleX;
        into[at + 1] = mOutlineAt[1] + mOutlineRect.top * scaleY;
        into[at + 2] = mOutlineAt[0] + mOutlineRect.right * scaleX;
        into[at + 3] = mOutlineAt[1] + mOutlineRect.bottom * scaleY;
        into[at + 4] = radius * Math.min(scaleX, scaleY);
        into[at + 5] = 0f;
        return true;
    }

    /** Sets what the next moves look like: {@link StackMotion#kindFor}. */
    void setMotionKind(@NonNull StackMotion.Kind kind) {
        mMotionKind = kind;
    }

    /** Fades the stack in over {@link StackMotion#FADE_MS}: the move that replaces a slide. */
    /** A fade to the destination is running: rest comes when it ends (review P3-5). */
    private boolean mFading;

    /** Whether a fade to a place is still running. */
    boolean isFading() {
        return mFading;
    }

    /** Fades the stack in at its new place; at the end it is at rest, and says so. */
    private void fadeIn() {
        animate().cancel();
        setAlpha(StackMotion.FADE_FROM);
        mFading = true;
        animate().alpha(1f).setDuration(StackMotion.fadeMs(getContext())).withEndAction(() -> {
            if (!mFading) return;
            mFading = false;
            mListener.onMoveSettled();
            notifyRest();
        }).start();
    }

    /** The stack rests on {@code level}: positions are levels again, whichever step led there. */
    private void restOn(int level) {
        mStep = StackStep.ofHome(mAxis);
        setPosition(level);
    }

    /**
     * Puts the stack on {@code step} where it stands now, or at the nearer end of the one it was on. The position is
     * the caller's to set next: nothing is placed yet.
     */
    private void takeStep(@NonNull StackStep step) {
        if (step.equals(mStep)) return;
        int front = frontLevel();
        mStep = step;
        mPosition = step.positionOf(front, mAxis);
    }

    /**
     * Moves to {@code level}: slides there when {@code animate}, fades in place when Remove
     * animations has {@link #setMotionKind} on {@link StackMotion.Kind#FADE}.
     */
    void moveTo(int level, boolean animate) {
        moveTo(level, StackStep.ofHome(mAxis), animate);
    }

    /** {@link #moveTo(int, boolean)} along {@code step}; null: no way between the two places shows, so it fades. */
    void moveTo(int level, @Nullable StackStep step, boolean animate) {
        // A carry's slide still running would go on adding to the place this sets.
        finishCarrySlide();
        // The stack is a move's now: a finger that held it from outside the panes moves it no more.
        mPlaceDragging = false;
        // The numbers changed under this very move: it goes on to where it was going.
        if (animate && mMotion != null && mMotionShift != 0f && mMotionLevel == level && mStep.equals(step)) return;
        if (mMotion != null) mMotion.cancel();
        mMotion = null;
        // A fade cut short by another move ends here (its end action does not run when cancelled).
        if (mFading) {
            mFading = false;
            animate().cancel();
            setAlpha(1f);
        }
        if (step != null) takeStep(step);
        float to = mStep.positionOf(level, mAxis);
        if (!animate || getHeight() <= 0 || mPosition == to) {
            restOn(level);
            // The pages moved by their translations alone: at rest at once.
            post(this::notifyRest);
            return;
        }
        // A jump across several places fades to the destination: the places between stay cold.
        if (step == null || StackMotion.kindForMove(mMotionKind, mPosition, to) == StackMotion.Kind.FADE) {
            restOn(level);
            // Rest is told when the fade ends, not before: rest work waits for it.
            fadeIn();
            return;
        }
        mMotionLevel = level;
        mMotionShift = 0f;
        ValueAnimator motion;
        // One place is a screen's height, but its width between Home and Workspace 1 Beside.
        int extent = extentPx(mPosition, to);
        if (!Float.isNaN(mSettlePlaceVelocity)) {
            // A navigation pan let go: the stack carries on at the finger's speed into its place on
            // the wall's page spring (critically damped, so it lands without a wobble).
            final SettleSpring spring = SettleSpring.page((mPosition - to) * extent,
                mSettlePlaceVelocity * extent, com.termux.app.AnimationSpeed.springTime(getContext()));
            mSettlePlaceVelocity = Float.NaN;
            final long duration = Math.max(1L, spring.durationMs(SettleSpring.PAGE_REST_PX));
            motion = ValueAnimator.ofFloat(0f, 1f);
            motion.setDuration(duration);
            motion.setInterpolator(null);
            motion.addUpdateListener(a -> setPosition(to + mMotionShift
                + spring.displacementAt(Math.min(duration, a.getCurrentPlayTime()) / 1000f) / extent));
        } else {
            motion = ValueAnimator.ofFloat(mPosition, to);
            motion.setDuration(StackMotion.moveMs(getContext()));
            motion.setInterpolator(new PathInterpolator(StackMotion.EASE[0], StackMotion.EASE[1],
                StackMotion.EASE[2], StackMotion.EASE[3]));
            motion.addUpdateListener(a -> setPosition(mMotionShift + (float) a.getAnimatedValue()));
        }
        motion.addListener(new AnimatorListenerAdapter() {
            @Override public void onAnimationCancel(Animator animation) {
                if (mMotion == animation) mMotion = null;
            }

            @Override public void onAnimationEnd(Animator animation) {
                boolean settled = mMotion == animation;
                if (settled) mMotion = null;
                restOn(mMotionLevel);
                if (settled) mListener.onMoveSettled();
                if (settled) notifyRest();
            }
        });
        mMotion = motion;
        // The view shows before the first frame, so the page sliding in is drawn from its start.
        setPosition(mPosition);
        motion.start();
    }

    // ---- a drag from outside the panes (ScreenDrag) ------------------------------------------------

    /** Whether a pane is being carried. */
    boolean isCarrying() {
        return mCarried != NavigationDrop.NO_PANE;
    }

    /** The most the stack gives past its last place under a finger, dp: the row swipe's own. */
    private static final float PLACE_OVERSCROLL_DP = com.termux.app.tiling.RowSwipePolicy.OVERSCROLL_DP;

    /** The stack is under a finger outside the panes; {@link #mPlaceDragLevel} is the place in front. */
    private boolean mPlaceDragging;
    private int mPlaceDragLevel;
    private float mPlaceDragStartPx;
    /** The page whose row is under a finger outside the panes; null for none. */
    @Nullable private Page mRowDragPage;

    /** How long the way {@code from} one position {@code to} another is on the step the stack is on, px. */
    private int extentPx(float from, float to) {
        int reach = Math.round(reachPx(from, to));
        if (mStep.isHomes(mAxis)) return mAxis.extentPx(from, to, acrossPx(), reach);
        return mStep.sideways() ? acrossPx() : reach;
    }

    /**
     * How far a step sideways goes, px: as far as the window is wide, as Home's column beside it does, and not only
     * across this view, which a Dock or Android's buttons at the side make narrower. The Assistant's sheet reaches
     * from one end of the window to the other, and the two keep one distance all the way.
     */
    private int acrossPx() {
        return Math.max(getWidth(), getRootView().getWidth());
    }

    /**
     * Where the place at {@code level} stands along x now: on a whole pixel, as the ground ends on one. Between two, a
     * window half covers a column of the ground beside it, which shows as a line (Omen 2, 01-01).
     */
    private float acrossAt(int level) {
        return Math.round(mStep.offsetXPx(level, mPosition, acrossPx(), mAxis));
    }

    /** How far {@code there} stands from the place at {@code level}, px, once the stack is on its step. */
    private float extentPx(int level, @NonNull Beyond there) {
        float at = there.step.positionOf(level, mAxis);
        return Math.max(1f, extentPx(at, at + (there.grows ? 1f : -1f)));
    }

    /** A finger takes the stack where it is drawn, a move still running included; {@code level} is in front. */
    void placeDragBegin(int level) {
        finishCarrySlide();
        if (mFading) {
            mFading = false;
            animate().cancel();
            setAlpha(1f);
        }
        if (mMotion != null) {
            // A cancelled move jumps to its end: it goes back to where it was drawn.
            float drawn = mPosition;
            StackStep on = mStep;
            mMotion.cancel();
            mMotion = null;
            mStep = on;
            setPosition(drawn);
        }
        mPlaceDragging = true;
        mPlaceDragLevel = level;
        mPlaceDragStep = null;
        applyVisibility();
    }

    boolean placeDragging() {
        return mPlaceDragging;
    }

    /** The step {@link #mPlaceDragStartPx} was measured on; null before the finger's first move. */
    @Nullable private StackStep mPlaceDragStep;

    /** How far the stack was off its place, toward what lies after it, when the finger caught it on a step of {@code before}'s or {@code after}'s. */
    private float dragStartPx(@Nullable Beyond before, @Nullable Beyond after) {
        float off = mPosition - mStep.positionOf(mPlaceDragLevel, mAxis);
        if (off == 0f) return 0f;
        for (Beyond there : new Beyond[] {after, before}) {
            if (there == null || !there.step.equals(mStep) || there.grows != off > 0f) continue;
            return (there == after ? 1f : -1f) * Math.abs(off) * extentPx(mPlaceDragLevel, there);
        }
        // Caught on its way along another axis: it stands in its place at once.
        return 0f;
    }

    /**
     * The finger has gone {@code travelPx} along its axis: the stack is that far off its place, one to
     * one up to what lies each side ({@code before}, {@code after}) and comes in under the finger, giving a little
     * past that; not at all toward a side the stack does not move to (null).
     */
    void placeDragTo(float travelPx, @Nullable Beyond before, @Nullable Beyond after) {
        if (!mPlaceDragging) return;
        if (mPlaceDragStep == null) {
            mPlaceDragStartPx = dragStartPx(before, after);
            mPlaceDragStep = mStep;
        }
        int level = mPlaceDragLevel;
        float off = com.termux.app.tiling.ScreenDragPolicy.placeOffPx(mPlaceDragStartPx, travelPx,
            before != null && before.follows ? stepExtentPx(level, before) : 0f,
            after != null && after.follows ? stepExtentPx(level, after) : 0f, PLACE_OVERSCROLL_DP * mDensity);
        Beyond there = off < 0f ? before : after;
        StackStep step = there == null ? StackStep.ofHome(mAxis) : there.step;
        boolean another = !step.equals(mStep);
        mStep = step;
        float position = step.positionOf(level, mAxis);
        if (there != null) position += (there.grows ? 1f : -1f) * Math.abs(off) / extentPx(level, there);
        if (another || position != mPosition) setPosition(position);
    }

    /** {@link #extentPx(int, Beyond)}, whichever step the stack is on now. */
    private float stepExtentPx(int level, @NonNull Beyond there) {
        StackStep on = mStep;
        mStep = there.step;
        float extent = extentPx(level, there);
        mStep = on;
        return extent;
    }

    /** The next {@link #moveTo} goes on {@code toward} from the finger's {@code velocityPx} px/s; {@link #disarmPlaceSettle} after it. */
    void armPlaceSettle(@NonNull Beyond toward, float velocityPx) {
        // The finger goes back (up, left) as what lies after comes in; from above it is the other way round.
        float along = toward.step.side == PlaceSide.ABOVE ? velocityPx : -velocityPx;
        mSettlePlaceVelocity = along / stepExtentPx(mPlaceDragLevel, toward);
    }

    /** The finger let the stack go short of any place at {@code velocityPx} px/s: it goes back to the one in front. */
    void placeDragBack(float velocityPx, boolean slides) {
        float along = mStep.side == PlaceSide.ABOVE ? velocityPx : -velocityPx;
        float at = mStep.positionOf(mPlaceDragLevel, mAxis);
        mSettlePlaceVelocity = along / Math.max(1f, extentPx(at, mPosition < at ? at - 1f : at + 1f));
        try {
            moveTo(mPlaceDragLevel, mStep, slides);
        } finally {
            disarmPlaceSettle();
        }
    }

    void disarmPlaceSettle() {
        mSettlePlaceVelocity = Float.NaN;
    }

    /** A finger takes the row of the page at {@code level}; false with no page there. */
    boolean rowDragBegin(int level) {
        Page page = pageOn(level);
        if (page == null) return false;
        cancelHeldSwipe(null);
        mRowDragPage = page;
        page.swipeBegin();
        return true;
    }

    boolean rowDragging() {
        return mRowDragPage != null;
    }

    void rowDragTo(float travelPx) {
        if (mRowDragPage != null) mRowDragPage.swipeTo(travelPx);
    }

    /**
     * The finger let the row go at {@code velocityPx} px/s: {@code land} steps to the window it is for and
     * the row carries on there at that speed; null, or a step that went nowhere, sends it back.
     */
    boolean rowDragEnd(float velocityPx, @Nullable java.util.function.BooleanSupplier land) {
        Page page = mRowDragPage;
        mRowDragPage = null;
        if (page == null) return false;
        page.swipeEnd();
        boolean stepped = false;
        if (land != null) {
            mSettleStripVelocity = velocityPx;
            mSettleStripPage = page;
            try {
                stepped = land.getAsBoolean();
            } finally {
                mSettleStripVelocity = Float.NaN;
            }
        }
        if (!stepped || !page.swipeRelaidOut()) page.swipeSettleBack();
        return stepped;
    }

    private void setPosition(float position) {
        float reach = reachPx();
        mPosition = position;
        // The floor is recorded with the reach: past Workspace 1 it is the view's bottom again.
        if (reachPx() != reach) invalidate();
        if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.Q && android.os.Trace.isEnabled())
            android.os.Trace.setCounter("Stack.position", Math.round(position * 1000f));
        for (Page page : mPages) placePage(page);
        placePinned();
        placeHome();
        placeStack();
        applyVisibility();
    }

    private float mToldPosition = Float.NaN;
    @Nullable private StackStep mToldStep;
    private int mToldFirstLevel = -1;
    private int mToldLastLevel = -1;

    /** Tells where the stack stands, for the wallpaper's drift: only when something changed. */
    private void placeStack() {
        if (mPosition == mToldPosition && mFirstLevel == mToldFirstLevel
            && mTravelLevel == mToldLastLevel && mStep.equals(mToldStep)) {
            return;
        }
        mToldPosition = mPosition;
        mToldStep = mStep;
        mToldFirstLevel = mFirstLevel;
        mToldLastLevel = mTravelLevel;
        if (mRenumbered) mListener.onStackRenumbered(mPosition, mStep, mFirstLevel, mTravelLevel);
        else mListener.onStackMoved(mPosition, mStep, mFirstLevel, mTravelLevel);
    }

    /**
     * The glass commit's word (ADR 0029 section 10, {@link PaneGlassAim}): each shown pane
     * whose glass wears the blurred wallpaper and whose place on screen moved since it was last
     * drawn draws again, aimed where it is now. The pages and their strips move panes by a
     * transform alone (a slide in navigation mode, a settle, a focus that scrolls the strip, the
     * move through places), which draws nothing, so without it each pane kept the wallpaper
     * from where it had stood: a blur no look draws (the developer, 11-28). Nothing moved,
     * nothing draws. Returns how many panes were drawn again.
     */
    int aimGlass() {
        // Home's Floats stand in Home's own layer: they move while this view, the Workspaces', is hidden.
        int drawn = mHomeFloats == null ? 0 : mHomeFloats.aimIfMoved();
        if (getVisibility() != VISIBLE) return drawn;
        for (Page page : mPages) {
            if (page.getVisibility() != VISIBLE) continue;
            for (PaneFrame frame : page.mFrames.values()) if (frame.aimIfMoved()) drawn++;
            drawn += page.mFloats.aimIfMoved();
        }
        drawn += mPinned.aimIfMoved();
        return drawn;
    }

    private float mHomeTravel = Float.NaN;

    /**
     * Places the desktop again on {@code axis}: every page, the pinned layer and Home's column
     * stand where the stack's position puts them on it, with no restart. At rest the stack stays
     * where it is, so the view in front is the same place on either axis.
     */
    void setStackAxis(@NonNull StackAxis axis) {
        if (axis == mAxis) return;
        mHomeTravel = Float.NaN;
        // A pan or a throw in flight was measured on the old axis: it ends where it is drawn.
        if (mMotion != null) {
            mMotion.cancel();
            mMotion = null;
        }
        int front = frontLevel();
        mAxis = axis;
        mPanScroll.clear();
        // A cursor scroll still panning the columns was measured on the old axis too: its release
        // settles nothing.
        mPointerPanning = false;
        mPointerPanVelocity = 0f;
        // A finger still down in a pan measured on the old axis lets go of it: its release is no settle.
        if (mNav.phase() == NavigationGesture.Phase.PANNING) {
            mHandler.removeCallbacks(mLongPress);
            mNav.cancel();
        }
        restOn(front);
        AtOnce.post(this, mListener::onRoomChanged);
    }

    /** Home rides above Workspace 1: told only when how far it has gone changed. */
    private void placeHome() {
        float travel = TilingLivePolicy.homeTravel(mHasHome, mPosition);
        if (travel == mHomeTravel) return;
        mHomeTravel = travel;
        mListener.onHomeMoved(travel, mStep);
    }

    /** The pinned layer stands still over the Workspaces and slides away with Workspace 1 toward Home. */
    private void placePinned() {
        showPinned();
        // With the Workspace the step leads to, and no further than its rest.
        float x = 0f;
        float y = 0f;
        if (mHasHome && mPosition < 1f) {
            x = acrossAt(mStep.level);
            y = mStep.offsetYPx(mStep.level, mPosition, reachPx(), mAxis);
        }
        if (mPinnedHost.getTranslationX() != x) mPinnedHost.setTranslationX(x);
        if (mPinnedHost.getTranslationY() != y) mPinnedHost.setTranslationY(y);
        fade(mPinnedHost, y);
    }

    /**
     * The pinned Floats show as much as the place in front shows its own ({@link Page#showFloats}): between two
     * places, one with a Float in full screen, they come or go with the swipe.
     */
    private void showPinned() {
        int from = (int) Math.floor(mPosition);
        float on = mPosition - from;
        float shown = floatsShownOn(mStep.levelAt(from, mAxis));
        if (on > 0f) shown += (floatsShownOn(mStep.levelAt(from + 1, mAxis)) - shown) * on;
        mPinned.show(shown);
    }

    private float floatsShownOn(int level) {
        Page page = pageOn(level);
        return page == null ? 1f : page.floatsShown();
    }

    /** A pane that came to rest in full screen wears a tile's glass from now on: its route is a tile's by now. */
    void landFloatGlass() {
        for (Page page : mPages) {
            PaneFrame frame = page.mFrames.get(page.mPicture.floatPane);
            if (frame != null && slideOn(page) == null) frame.landGlass();
        }
    }

    private void placePage(@NonNull Page page) {
        int level = page.mLevel;
        if (level == GONE_LEVEL) return;
        float x = acrossAt(level);
        float y = mStep.offsetYPx(level, mPosition, reachPx(), mAxis);
        if (page.getTranslationX() != x) page.setTranslationX(x);
        if (page.getTranslationY() != y) page.setTranslationY(y);
        fade(page, y);
        int visibility = mStep.shows(level, mPosition, mAxis) ? VISIBLE : INVISIBLE;
        if (page.getVisibility() != visibility) page.setVisibility(visibility);
    }

    /**
     * {@code place} shows as much as it does {@code y} from its rest, on the way to and from Home
     * ({@link SlideFloor#shown}). Two Workspaces stand edge to edge, with nothing behind them to fade to, and one above
     * the Assistant comes in at the top, where no Dock hides it.
     */
    private void fade(@NonNull View place, float y) {
        boolean behindDock = mPosition < 1f && mStep.side != PlaceSide.ABOVE;
        float shown = behindDock ? SlideFloor.shown(y, reachPx()) : 1f;
        if (place.getAlpha() != shown) place.setAlpha(shown);
    }

    /** At rest on Home nothing of it shows, so it neither draws nor takes Home's touches. */
    private void applyVisibility() {
        boolean shown = mMotion != null || mPlaceDragging || mPosition > 0f || !mHasHome || mNavigating;
        int visibility = shown ? VISIBLE : INVISIBLE;
        if (getVisibility() != visibility) setVisibility(visibility);
    }

    // ---- size ------------------------------------------------------------------------------------

    /** Where this view was laid out last, px from its parent's left, and how far it has gone since the frames were told. */
    private int mLaidLeft;
    private int mMovedPx;
    @NonNull private final com.termux.app.terminal.PreDrawHook mMoved =
        new com.termux.app.terminal.PreDrawHook(this, this::tellMoved);

    /** The frames on their way to or from full screen are told how far the view has gone, once. */
    private void tellMoved() {
        mMoved.setOn(false);
        int px = mMovedPx;
        mMovedPx = 0;
        for (int i = 0; i < mSlides.size(); i++) {
            LandingSlide slide = mSlides.get(i);
            if (slide.full()) slide.page.viewMoved(slide, px);
        }
    }

    @Override
    protected void onSizeChanged(int w, int h, int oldw, int oldh) {
        super.onSizeChanged(w, h, oldw, oldh);
        mMovedPx += getLeft() - mLaidLeft;
        mLaidLeft = getLeft();
        // Its pane is on its way to or from full screen: put right before this pass is drawn, not inside it.
        if (mMovedPx != 0) mMoved.setOn(true);
        mListener.onRoomChanging();
        for (Page page : mPages) placePage(page);
        placePinned();
        // Home's column is written after the pass, never from inside it (review of round 3).
        AtOnce.post(this, this::placeHome);
        // The pages are laid out again from the controller after this pass, never from inside it:
        // panes resized from inside the layout pass that resized the desktop kept their old size
        // (round 2, full screen's grey gap). Their new layout params lay out in the next pass.
        AtOnce.post(this, mListener::onRoomChanged);
        AtOnce.post(this, this::trackpadAreaChanged);
    }

    @Override
    protected void onLayout(boolean changed, int left, int top, int right, int bottom) {
        super.onLayout(changed, left, top, right, bottom);
        // Moved at the size it had (the Dock takes the other side), it tells no slide: the next one counts from here.
        mLaidLeft = left;
        ViewGroup.LayoutParams params = getLayoutParams();
        if (!(params instanceof ViewGroup.MarginLayoutParams)) return;
        int marginLeft = ((ViewGroup.MarginLayoutParams) params).leftMargin;
        int marginRight = ((ViewGroup.MarginLayoutParams) params).rightMargin;
        boolean turned = marginLeft != mLaidMarginLeft || marginRight != mLaidMarginRight;
        mLaidMarginLeft = marginLeft;
        mLaidMarginRight = marginRight;
        // The screen turned right over has the camera at its other side, and leaves the view its size.
        if (turned && right - left == mLaidWidth) AtOnce.post(this, mListener::onRoomChanged);
        mLaidWidth = right - left;
    }

    /** The margins and the width this view was laid out with last. */
    private int mLaidMarginLeft;
    private int mLaidMarginRight;
    private int mLaidWidth;

    /**
     * How much of the view at its left, and at its right, lies under a camera its parent keeps clear of,
     * px: the view goes on over the parent's padding there, by a margin below 0. {@code aheadPx}: how
     * much further out than it is laid out the coming pass takes it.
     */
    int underCameraLeft(int aheadPx) {
        return Math.max(0, aheadPx - mLaidMarginLeft);
    }

    int underCameraRight(int aheadPx) {
        return Math.max(0, aheadPx - mLaidMarginRight);
    }

    // ---- touch: the gaps -------------------------------------------------------------------------

    /**
     * Workspace Trackpad mode: a finger on a pane moves the cursor, to the gesture's end. Its
     * events go to the trackpad before the view tree sees them, so the tree's touch targets belong
     * to the pointer touch the cursor hands through it ({@link #pointerTouch}) alone; that one,
     * dispatched from inside the finger's, passes straight through.
     */
    /**
     * Ends a held row swipe without a step: the row settles to its rest, the children get one
     * cancel, and the desktop takes the rest of the gesture. {@code like} shapes the cancel; null
     * makes one.
     */
    private void cancelHeldSwipe(@Nullable MotionEvent like) {
        PaneFrame held = mHeldSwipe;
        if (held == null) return;
        held.abortSwipe();
        cancelChildren(like);
    }

    /** The children's gesture ends with one cancel, shaped by {@code like}, and the rest of it is nobody's. */
    private void cancelChildren(@Nullable MotionEvent like) {
        MotionEvent cancel = like != null ? MotionEvent.obtain(like)
            : MotionEvent.obtain(android.os.SystemClock.uptimeMillis(), android.os.SystemClock.uptimeMillis(),
                MotionEvent.ACTION_CANCEL, 0f, 0f, 0);
        cancel.setAction(MotionEvent.ACTION_CANCEL);
        super.dispatchTouchEvent(cancel);
        cancel.recycle();
        mSwallowGesture = true;
    }

    @Override
    public boolean dispatchTouchEvent(MotionEvent ev) {
        // Another finger anywhere (a revealed neighbour takes it, never the holding frame): the row swipe is over.
        PaneFrame held = mHeldSwipe;
        int heldAction = ev.getActionMasked();
        if (heldAction == MotionEvent.ACTION_DOWN) {
            mTouchDown = true;
            mTouchDownX = ev.getX();
            mTouchDownY = ev.getY();
        }
        try {
            return dispatchTouch(ev, held, heldAction);
        } finally {
            if (heldAction == MotionEvent.ACTION_UP || heldAction == MotionEvent.ACTION_CANCEL) mTouchDown = false;
        }
    }

    /** A finger is down on the view, and where it went down: a carry starts from there, not from where the lift was seen. */
    private boolean mTouchDown;
    private float mTouchDownX;
    private float mTouchDownY;

    private boolean dispatchTouch(MotionEvent ev, @Nullable PaneFrame held, int heldAction) {
        if (heldAction == MotionEvent.ACTION_POINTER_DOWN) {
            if (held != null) {
                cancelHeldSwipe(ev);
                return true;
            }
            if (mPlaceDragging || mRowDragPage != null) {
                // A title bar's finger moves the screen: with another beside it the screen goes back.
                cancelChildren(ev);
                return true;
            }
        }
        if (mSwallowGesture) {
            if (heldAction == MotionEvent.ACTION_DOWN) {
                mSwallowGesture = false;
            } else {
                if (heldAction == MotionEvent.ACTION_UP || heldAction == MotionEvent.ACTION_CANCEL) {
                    mSwallowGesture = false;
                }
                return true;
            }
        }
        WorkspaceTrackpad trackpad = mTrackpad;
        if (mPointerDispatching || trackpad == null) return super.dispatchTouchEvent(ev);
        int action = ev.getActionMasked();
        if (!mTrackpadTouch && action == MotionEvent.ACTION_DOWN && trackpad.isActive() && mMotion == null) {
            boolean overFloat = floatAt(ev.getX(), ev.getY());
            TilingInput.Zone.Kind kind = overFloat ? TilingInput.Zone.Kind.CONTENT : zoneAt(ev.getX(), ev.getY()).kind;
            mTrackpadTouch = TrackpadRouting.owner(true, overFloat, kind) == TrackpadRouting.Owner.TRACKPAD;
        }
        if (!mTrackpadTouch) return super.dispatchTouchEvent(ev);
        if (action == MotionEvent.ACTION_UP || action == MotionEvent.ACTION_CANCEL) mTrackpadTouch = false;
        trackpad.onTouch(ev);
        return true;
    }

    @Override
    public boolean onInterceptTouchEvent(MotionEvent ev) {
        // Navigation mode: panes take no input, every touch is the mode's.
        if (mNavigating) {
            int action = ev.getActionMasked();
            // A header's strip lifted a pane and the finger let go before another move: this event
            // is the first the desktop sees, and Android hands the child a cancel instead of passing it
            // to onTouchEvent. The desktop ends the carry here, the one owner of the drop.
            if ((action == MotionEvent.ACTION_UP || action == MotionEvent.ACTION_POINTER_UP
                || action == MotionEvent.ACTION_CANCEL) && mCarried != NavigationDrop.NO_PANE) {
                onNavigationTouch(ev);
            }
            return true;
        }
        if (ev.getActionMasked() != MotionEvent.ACTION_DOWN) return mTracking;
        if (mMotion != null || mPlaceDragging || mRowDragPage != null) return true;
        // A Float above the tiles takes its own touches: its content, its strip and its corner.
        if (floatAt(ev.getX(), ev.getY())) return false;
        TilingInput.Zone zone = zoneAt(ev.getX(), ev.getY());
        if (zone.kind == TilingInput.Zone.Kind.CONTENT) return false;
        beginGap(zone, ev.getX(), ev.getY());
        return true;
    }

    /** The top of what the person sees of the places: under Android's bar and the launcher's own. */
    private float visibleTop() {
        return Math.min(getHeight(), Math.max(mInsetTop, mRoomPx.top - mAirTopPx));
    }

    /** The bottom of what the person sees of the places: over the Dock, the keyboard and Android's bar. */
    private float visibleBottom() {
        float room = mRoomPx.height() > 0 ? mRoomPx.bottom + mAirBottomPx : getHeight();
        return Math.max(visibleTop(), Math.min(getHeight() - mInsetBottom, room));
    }

    /** Whether a Float of the place in front, or a pinned one, stands at ({@code x}, {@code y}). */
    private boolean floatAt(float x, float y) {
        if (mPinned.holds(x - mPinnedHost.getTranslationX(), y - mPinnedHost.getTranslationY())) return true;
        Page front = pageOn(frontLevel());
        return front != null && front.mFloats.holds(x - front.getTranslationX(), y - front.getTranslationY());
    }

    /** Ends a running gap drag without a word to the listener: the controller has already committed it. */
    void endGapDrag() {
        endGapPreview();
        if (!mGapResizing) return;
        mGapResizing = false;
        mZone = TilingInput.zoneNone();
        // The panes changed under the drag, and the gaps with them: none of them is the lit one.
        mHandles.forget();
    }

    /** The zone at ({@code x}, {@code y}) on the Workspace in front: its gaps, or its panes and the air round them. */
    @NonNull
    private TilingInput.Zone zoneAt(float x, float y) {
        Page front = pageOn(frontLevel());
        Rect room = roomOf(front);
        List<Windows.Edge> edges = front == null ? java.util.Collections.<Windows.Edge>emptyList() : front.mShownEdges;
        float scroll = front == null ? 0f : -front.mStrip.getTranslationX();
        int pills = front == null ? 0 : pillRectsOf(front);
        return TilingInput.edgeZoneAt(x, y, mInsetTop, getHeight() - mInsetBottom,
            room.left, room.top, room.right, room.bottom, edges, scroll, TilingInput.GAP_STRIP_DP * mDensity,
            mPillRects, pills);
    }

    /** Where the first gap of Workspace {@code level} that shows whole stands, in window px, no thicker than its handle's room. */
    boolean gapInWindow(int level, @NonNull Rect out) {
        Page page = pageOn(level);
        if (page == null || page.mPicture.fullScreen()) return false;
        Rect room = roomOf(page);
        float scroll = -page.mStrip.getTranslationX();
        float[] strip = new float[4];
        int[] at = new int[2];
        getLocationInWindow(at);
        for (Windows.Edge edge : page.mShownEdges) {
            TilingInput.edgeStrip(edge, TilingInput.GAP_STRIP_DP * mDensity, strip);
            float left = room.left + strip[0] - scroll, right = room.left + strip[2] - scroll;
            if (left < room.left || right > room.right) continue;
            out.set(Math.round(left), Math.round(room.top + strip[1]), Math.round(right), Math.round(room.top + strip[3]));
            out.offset(at[0], at[1]);
            return true;
        }
        return false;
    }

    /** The touch rectangles of {@code page}'s pills and tab bars, in strip coordinates, in {@link #mPillRects}. */
    private int pillRectsOf(@NonNull Page page) {
        int need = page.mFrames.size() * 8;
        if (mPillRects.length < need) mPillRects = new float[need];
        int n = 0;
        for (PaneFrame frame : page.mFrames.values()) {
            if (!frame.hasTabBar() || frame.getVisibility() != VISIBLE || frame.hiddenByCover()) continue;
            if (!frame.shownPart(mShownRect)) continue;
            int first = n;
            int k = frame.mTabBar.touchRects(frame.getWidth(), mPillRects, n * 4);
            for (int i = 0; i < k; i++) {
                int from = (first + i) * 4;
                // A bar cut away with its pane's end takes no press.
                if (!cutTo(mShownRect, mPillRects, from)) continue;
                int at = n++ * 4;
                mPillRects[at] = mPillRects[from] + frame.getLeft();
                mPillRects[at + 1] = mPillRects[from + 1] + frame.getTop();
                mPillRects[at + 2] = mPillRects[from + 2] + frame.getLeft();
                mPillRects[at + 3] = mPillRects[from + 3] + frame.getTop();
            }
        }
        return n;
    }

    @NonNull private float[] mPillRects = new float[0];
    /** What shows of the pane being looked at ({@link Page#shownPart}, {@link PaneFrame#shownPart}). */
    @NonNull private final float[] mShownPart = new float[4];
    @NonNull private final Rect mShownRect = new Rect();

    /** Cuts the rectangle at {@code at} of {@code rects} to {@code shown}; false when nothing is left. */
    private static boolean cutTo(@NonNull Rect shown, @NonNull float[] rects, int at) {
        rects[at] = Math.max(rects[at], shown.left);
        rects[at + 1] = Math.max(rects[at + 1], shown.top);
        rects[at + 2] = Math.min(rects[at + 2], shown.right);
        rects[at + 3] = Math.min(rects[at + 3], shown.bottom);
        return rects[at + 2] > rects[at] && rects[at + 3] > rects[at + 1];
    }

    // ---- Workspace Trackpad mode (ADR 0046) -----------------------------------------

    /** The mode's cursor and hands, made when the mode first goes on. */
    @Nullable private WorkspaceTrackpad mTrackpad;
    @Nullable private WorkspaceCursor mCursor;
    /** Whether the mode is on and not set aside by the desktop (Home, a sheet). */
    private boolean mTrackpadOn;
    /** The finger down now is the trackpad's, to its end. */
    private boolean mTrackpadTouch;
    /** A carry is being started by the cursor: navigation going on for it does not set the mode aside. */
    private boolean mTrackpadPicking;
    @NonNull private final int[] mTrackpadAt = new int[2];
    /** The cursor's pointer touch on the chrome is open: a single finger's, down at the cursor ({@link #pointerTouch}). */
    private boolean mPointerStream;
    /** The pointer touch is being handed through the views now: the trackpad leaves it alone. */
    private boolean mPointerDispatching;
    private long mPointerDownTime;
    @NonNull private final MotionEvent.PointerProperties[] mPointerProps = {new MotionEvent.PointerProperties()};
    @NonNull private final MotionEvent.PointerCoords[] mPointerCoords = {new MotionEvent.PointerCoords()};
    @NonNull private final int[] mPointerOnScreen = new int[2];
    /** A sideways scroll of the cursor's is panning the columns; its last step's speed in px/s, for the settle. */
    private boolean mPointerPanning;
    private float mPointerPanVelocity;
    private long mPointerPanAt;
    /** An edge's touch strip, in the edges' coordinates: refilled for each edge while the scene is made. */
    @NonNull private final float[] mEdgeStrip = new float[4];
    /** A frame's pill and tab bar touch rectangles, while the scene is made. */
    @NonNull private final float[] mHeaderRects = new float[8];
    @NonNull private final List<FloatFrame> mSceneFloats = new ArrayList<>();

    /** The mode is on and not set aside (the desktop decides); navigation mode sets it aside here. */
    void setTrackpad(boolean on) {
        mTrackpadOn = on;
        applyTrackpad();
    }

    /** Whether no finger is on the trackpad (a double Esc counts only then). */
    boolean trackpadIdle() {
        return mTrackpad == null || mTrackpad.idle();
    }

    /**
     * Whether the cursor is starting or running a carry, which navigation mode serves: its own, or
     * one its pointer touch started on a pill or tab (that touch carries it to its lift).
     */
    boolean trackpadCarrying() {
        return mTrackpadPicking || mPointerStream || (mTrackpad != null && mTrackpad.carrying());
    }

    /** The mode's hands, once it has been on (for tests). */
    @Nullable
    WorkspaceTrackpad trackpad() {
        return mTrackpad;
    }

    /** Whether a sideways scroll of the cursor's is panning the columns: the controller shows them where it slid. */
    boolean pointerPanning() {
        return mPointerPanning;
    }

    /**
     * One event of the cursor's pointer touch on the chrome, at desktop ({@code x}, {@code y}):
     * handed through this view as a single finger's, so a gap's drag and double tap, a pill's tap and hold, a Float's strip and corner, edit mode's tap all take it as their
     * own. Its raw position is the screen's, as a real finger's is: a frame that moves under the
     * drag (a Float) reads the same raw travel. Allocation-free past the event itself, which is
     * recycled.
     */
    private void pointerTouch(int action, float x, float y, long time) {
        if (action == MotionEvent.ACTION_DOWN) {
            mPointerStream = true;
            mPointerDownTime = time;
        } else if (!mPointerStream) {
            return;
        }
        getLocationOnScreen(mPointerOnScreen);
        float sx = mPointerOnScreen[0];
        float sy = mPointerOnScreen[1];
        MotionEvent.PointerProperties props = mPointerProps[0];
        props.clear();
        props.id = 0;
        props.toolType = MotionEvent.TOOL_TYPE_FINGER;
        MotionEvent.PointerCoords coords = mPointerCoords[0];
        coords.clear();
        coords.x = x + sx;
        coords.y = y + sy;
        coords.pressure = 1f;
        coords.size = 1f;
        MotionEvent event = MotionEvent.obtain(mPointerDownTime, time, action, 1, mPointerProps, mPointerCoords,
            0, 0, 1f, 1f, 0, 0, android.view.InputDevice.SOURCE_TOUCHSCREEN, 0);
        // Obtained on the screen and moved into this view: raw stays the screen's.
        event.offsetLocation(-sx, -sy);
        boolean nested = mPointerDispatching;
        mPointerDispatching = true;
        try {
            dispatchTouchEvent(event);
        } finally {
            mPointerDispatching = nested;
            event.recycle();
        }
        if (action == MotionEvent.ACTION_UP || action == MotionEvent.ACTION_CANCEL) mPointerStream = false;
    }

    private void applyTrackpad() {
        boolean active = mTrackpadOn && (!mNavigating || trackpadCarrying());
        if (active && mTrackpad == null) {
            mCursor = new WorkspaceCursor(getContext());
            getOverlay().add(mCursor);
            mCursor.layoutOnce();
            mTrackpad = new WorkspaceTrackpad(new TrackpadDesk(), mCursor);
        }
        if (mCursor != null) mCursor.setAccent(BorderGrabber.accent(getContext()));
        if (mTrackpad != null) mTrackpad.setActive(active);
        if (!active) mTrackpadTouch = false;
    }

    /** The room changed (the keyboard, the screen): the cursor stays inside the Workspace's area. */
    private void trackpadAreaChanged() {
        if (mTrackpad != null && mTrackpad.isActive()) mTrackpad.areaChanged();
    }

    /** What the trackpad asks of this view. */
    private final class TrackpadDesk implements WorkspaceTrackpad.Desk {
        @Override
        public void fillScene(@NonNull CursorTarget.Scene scene) {
            scene.clear();
            getLocationInWindow(mTrackpadAt);
            int dx = mTrackpadAt[0];
            int dy = mTrackpadAt[1];
            scene.floatStripPx = titleBarPx();
            scene.floatStripAtBottom = titleBarAtBottom();
            scene.floatEdgePx = FLOAT_EDGE_DP * mDensity;
            scene.floatCornerPx = FLOAT_CORNER_DP * mDensity;
            Page front = pageOn(frontLevel());
            if (front != null) {
                for (PaneFrame frame : front.mFrames.values()) addFrame(scene, frame, dx, dy);
                addEdges(scene, front);
                addFloats(scene, front.mFloats, dx, dy);
            }
            // The pinned layer is looked at first by a finger's press: it stands over the page's.
            addFloats(scene, mPinned, dx, dy);
        }

        /** A tile and where its pill or tab bar takes a press ({@link TilingTabStrip#touchRects}). */
        private void addFrame(@NonNull CursorTarget.Scene scene, @NonNull PaneFrame frame, int dx, int dy) {
            // Only what shows takes the cursor: a pushed pane's hidden end lies under the pane beyond it.
            if (!frame.isShown() || !frame.shownPart(mShownRect)) return;
            frame.getLocationInWindow(mTrackpadAt);
            float l = mTrackpadAt[0] - dx;
            float t = mTrackpadAt[1] - dy;
            scene.addPane(frame.mPaneId, l + mShownRect.left, t + mShownRect.top, l + mShownRect.right, t + mShownRect.bottom);
            if (!frame.hasTabBar()) return;
            int n = frame.mTabBar.touchRects(frame.getWidth(), mHeaderRects, 0);
            for (int i = 0; i < n; i++) {
                if (!cutTo(mShownRect, mHeaderRects, i * 4)) continue;
                scene.addHeader(frame.mPaneId, l + mHeaderRects[i * 4], t + mHeaderRects[i * 4 + 1],
                    l + mHeaderRects[i * 4 + 2], t + mHeaderRects[i * 4 + 3], l, t);
            }
        }

        /** The edges' touch strips on {@code front}, as {@link #zoneAt} finds them, inside its room. */
        private void addEdges(@NonNull CursorTarget.Scene scene, @NonNull Page front) {
            Rect room = roomOf(front);
            float scroll = -front.mStrip.getTranslationX();
            float stripPx = TilingInput.GAP_STRIP_DP * mDensity;
            float top = Math.max(room.top, mInsetTop);
            float bottom = Math.min(room.bottom, getHeight() - mInsetBottom);
            for (com.termux.app.tiling.Windows.Edge edge : front.mShownEdges) {
                TilingInput.edgeStrip(edge, stripPx, mEdgeStrip);
                float l = Math.max(room.left, room.left + mEdgeStrip[0] - scroll);
                float r = Math.min(room.right, room.left + mEdgeStrip[2] - scroll);
                float t = Math.max(top, room.top + mEdgeStrip[1]);
                float b = Math.min(bottom, room.top + mEdgeStrip[3]);
                if (r > l && b > t) scene.addGap(l, t, r, b, !edge.horizontal);
            }
        }

        /** {@code layer}'s Floats, the one a press finds first (the higher Z, then the later child) added last. */
        private void addFloats(@NonNull CursorTarget.Scene scene, @NonNull FloatLayer layer, int dx, int dy) {
            if (layer.mHost.getVisibility() != VISIBLE) return;
            mSceneFloats.clear();
            for (int i = 0; i < layer.mHost.getChildCount(); i++) {
                View child = layer.mHost.getChildAt(i);
                if (!(child instanceof FloatFrame) || child.getVisibility() != VISIBLE) continue;
                FloatFrame frame = (FloatFrame) child;
                if (layer.mFrames.get(frame.mPaneId) == frame && frame.getWidth() > 0) mSceneFloats.add(frame);
            }
            // Stable: equal Z keeps the children's order.
            java.util.Collections.sort(mSceneFloats, (a, b) -> Float.compare(a.getZ(), b.getZ()));
            for (FloatFrame frame : mSceneFloats) {
                frame.getLocationInWindow(mTrackpadAt);
                float l = mTrackpadAt[0] - dx;
                float t = mTrackpadAt[1] - dy;
                scene.addFloat(frame.mPaneId, l, t, l + frame.getWidth(), t + frame.getHeight());
            }
            mSceneFloats.clear();
        }

        @Override
        public void cursorArea(@NonNull float[] out) {
            out[0] = clearLeft();
            out[1] = mInsetTop;
            out[2] = clearRight();
            out[3] = Math.max(mInsetTop + 1, getHeight() - mInsetBottom);
        }

        @Nullable
        @Override
        public View contentOf(long paneId) {
            return TilingDesktopView.this.contentOf(paneId);
        }

        @Override
        public int headerPartAt(long paneId, float localX) {
            PaneFrame frame = frameOf(paneId);
            return frame == null || !frame.hasTabBar() ? TabStripLayout.ON_NOTHING : frame.mTabBar.partAt(localX);
        }

        @Override
        public void pointerTouch(int action, float x, float y, long time) {
            TilingDesktopView.this.pointerTouch(action, x, y, time);
        }

        @Override
        public void panColumns(float dx, long time) {
            if (!mPointerPanning) {
                mPointerPanning = true;
                mPointerPanVelocity = 0f;
                mBesideLane = LANE_NONE;
                // A slide still running stops where it is drawn, as under a navigation pan's finger.
                Page front = pageOn(frontLevel());
                if (front != null) front.stopStrip();
            } else if (time > mPointerPanAt) {
                mPointerPanVelocity = dx * 1000f / (time - mPointerPanAt);
            }
            mPointerPanAt = time;
            panBy(dx, 0f);
        }

        @Override
        public void panColumnsEnded(long time) {
            if (!mPointerPanning) return;
            mPointerPanning = false;
            // Fingers that rested before they lifted threw nothing.
            float speed = time - mPointerPanAt > PAN_STILL_MS ? 0f : mPointerPanVelocity;
            // The pan's own settle, at the fingers' speed (the content moved against them).
            settle(-speed, 0f);
        }

        @Override
        public boolean carrying() {
            return mCarried != NavigationDrop.NO_PANE;
        }

        @Override
        public boolean pickUp(long paneId, float localX, float x, float y) {
            PaneFrame frame = frameOf(paneId);
            if (frame == null || !frame.hasTabBar()) return false;
            long lifted = frame.mTabBar.holdTargetAt(localX);
            if (lifted == TilingStack.NO_PANE) return false;
            boolean whole = frame.mTabBar.partAt(localX) == TabStripLayout.ON_GRIP;
            getLocationOnScreen(mTrackpadAt);
            mTrackpadPicking = true;
            try {
                carryFromTab(lifted, x + mTrackpadAt[0], y + mTrackpadAt[1], whole);
            } finally {
                mTrackpadPicking = false;
            }
            return mCarried != NavigationDrop.NO_PANE;
        }

        @Override
        public void carryMoved(float x, float y) {
            if (mCarried == NavigationDrop.NO_PANE) return;
            carryTo(x, y);
            invalidate();
        }

        @Override
        public void carryEnded(boolean drop, float x, float y) {
            if (mCarried == NavigationDrop.NO_PANE) return;
            long now = SystemClock.uptimeMillis();
            finishNavigation(drop ? mNav.up(x, y, now) : mNav.cancel(), x, y);
        }

        @Override
        public void pressPane(long paneId) {
            mListener.onPanePressed(paneId, TilingDesktop.NO_TOUCH);
        }

        @Override
        public void locationInWindow(@NonNull int[] out) {
            getLocationInWindow(out);
        }

        @Override
        public boolean isTerminal(long paneId) {
            PaneFrame frame = frameOf(paneId);
            return frame != null && frame.terminalIn(frame, 0) != null;
        }

        @Override
        public boolean isLinux(long paneId) {
            View content = contentOf(paneId);
            return content instanceof com.termux.app.wayland.LinuxWindowPageView;
        }
    }

    @SuppressLint("ClickableViewAccessibility")
    @Override
    public boolean onTouchEvent(MotionEvent ev) {
        if (mNavigating) return onNavigationTouch(ev);
        switch (mGapFinger.read(ev)) {
            case MotionEvent.ACTION_MOVE:
                if (mZone.resizes()) {
                    float dx = mGapFinger.x() - mDownX;
                    float dy = mGapFinger.y() - mDownY;
                    if (!mGapResizing && dx * dx + dy * dy > (float) mTouchSlop * mTouchSlop) {
                        mGapResizing = true;
                        // The gap starts from where it stands: the slop the finger crossed is not travel.
                        mGapSlop = mZone.dragsSideways() ? slopTaken(dx) : slopTaken(dy);
                        mListener.onGapDragBegin(mZone);
                    }
                    if (mGapResizing) {
                        boolean sideways = mZone.dragsSideways();
                        mListener.onGapDrag(mZone, sideways ? dx - mGapSlop : dx, sideways ? dy : dy - mGapSlop);
                    }
                }
                break;
            case MotionEvent.ACTION_UP:
                finishTouch(true);
                break;
            case MotionEvent.ACTION_CANCEL:
                finishTouch(false);
                break;
            default:
                break;
        }
        // Whatever reaches the view itself (the air, the ground between panes) is the desktop's:
        // nothing passes through to Home underneath.
        return true;
    }

    /** The finger on a gap, and the one that pans navigation mode or carries a pane: another moves neither. */
    private final OneFinger mGapFinger = new OneFinger();
    private final OneFinger mNavFinger = new OneFinger();
    /** What of the finger's travel along the gap's way before its drag began is not the gap's, px, signed. */
    private float mGapSlop;

    /** The slop in {@code travel}, less the px that says which way the finger went. */
    private float slopTaken(float travel) {
        return Math.signum(travel) * Math.min(Math.max(0f, Math.abs(travel) - 1f), mTouchSlop);
    }

    /** The finger is up: a gap drag ends, or a quick tap on a gap counts toward its double tap. */
    private void finishTouch(boolean up) {
        boolean tap = up && !mGapResizing && mZone.resizes();
        TilingInput.Zone zone = mZone;
        boolean wasResizing = mGapResizing;
        mTracking = false;
        mGapResizing = false;
        mZone = TilingInput.zoneNone();
        dimHandle();
        if (wasResizing) {
            PaneFrame[] frames = mGapFrames;
            if (frames != null) for (PaneFrame frame : frames) if (frame != null) frame.aimText();
            mListener.onGapDragEnd();
            endGapPreview();
            if (frames != null) for (PaneFrame frame : frames) if (frame != null) frame.landText();
            return;
        }
        if (!tap) {
            mLastTapGap = null;
            return;
        }
        String key = zone.kind + ":" + zone.column;
        long now = SystemClock.uptimeMillis();
        if (key.equals(mLastTapGap) && now - mLastTapMs <= ViewConfiguration.getDoubleTapTimeout()) {
            mLastTapGap = null;
            mListener.onGapSnap(zone);
        } else {
            mLastTapGap = key;
            mLastTapMs = now;
        }
    }

    // ---- a gap drag's look (round 3; review: nothing allocated or laid out per move) -------------

    /** The running drag's plan, the frames it moves (found once, as it began) and their laid-out corners. */
    @Nullable private PushPreview mGapPlan;
    @Nullable private PaneFrame[] mGapFrames;
    @Nullable private float[] mGapLaidLeft;
    @Nullable private float[] mGapLaidTop;
    private float mGapDelta;
    /** The dragged page's {@link Page#edgeScaleY}: the plan's tops and heights are shown this much of their size. */
    private float mGapScaleY = 1f;

    /**
     * A gap drag began with {@code plan}: the frames it moves are found once here and dressed for
     * the drag ({@link PaneFrame#prepareDragBox}), so each move only sets numbers.
     */
    void beginGapPreview(@NonNull PushPreview plan, float scaleY) {
        Page front = pageOn(frontLevel());
        int n = plan.count();
        PaneFrame[] frames = new PaneFrame[n];
        float[] laidLeft = new float[n];
        float[] laidTop = new float[n];
        for (int i = 0; i < n; i++) {
            PaneFrame frame = front == null ? null : front.mFrames.get(plan.ids[i]);
            if (frame == null || !(frame.getLayoutParams() instanceof LayoutParams)) continue;
            LayoutParams params = (LayoutParams) frame.getLayoutParams();
            frames[i] = frame;
            laidLeft[i] = params.leftMargin;
            laidTop[i] = params.topMargin;
            frame.prepareDragBox(Math.round(plan.maxGrowth(i)), true);
            frame.prepareTextTravel(plan.maxGrowth(i));
        }
        mGapPlan = plan;
        mGapPage = front;
        mGapLeftHome = false;
        mGapScaleY = scaleY;
        mGapFrames = frames;
        mGapLaidLeft = laidLeft;
        mGapLaidTop = laidTop;
        mGapDelta = 0f;
    }

    /**
     * The gap has travelled {@code d} px: each frame the plan moves stands where it will after the
     * drag, moved by translation and cut (or grown) by its outline, each handle with its gap.
     * Allocation-free: this runs per touch move.
     */
    void previewGap(float d) {
        PushPreview plan = mGapPlan;
        PaneFrame[] frames = mGapFrames;
        float[] laidLeft = mGapLaidLeft;
        float[] laidTop = mGapLaidTop;
        if (plan == null || frames == null || laidLeft == null || laidTop == null) return;
        mGapDelta = d;
        for (int i = 0; i < frames.length; i++) {
            PaneFrame frame = frames[i];
            if (frame == null) continue;
            // The plan is laid out with the keyboard down; shortened panes show it scaled up and down.
            frame.setDragClip(plan.clipLeftAt(i, d), plan.clipTopAt(i, d) * mGapScaleY, plan.clipRightAt(i, d),
                plan.clipBottomAt(i, d) * mGapScaleY);
            frame.setDragBox(plan.leftAt(i, d) - laidLeft[i], plan.topAt(i, d) * mGapScaleY - laidTop[i],
                plan.widthAt(i, d), plan.heightAt(i, d) * mGapScaleY);
            frame.travelText();
        }
        // White says the gap is back at home; a drag that has not left home yet says nothing.
        if (Math.abs(d) > mTouchSlop) mGapLeftHome = true;
        mHandles.setColour(mGapLeftHome && plan.atHome(d) ? Color.WHITE : BorderGrabber.accent(getContext()));
        // The handles stand on the gaps: a redraw of the strip, no layout.
        Page page = mGapPage;
        if (page != null) page.mStrip.invalidate();
    }

    /** The drag is over: its frames are laid out next (or go back where they stand). */
    private void endGapPreview() {
        PaneFrame[] frames = mGapFrames;
        if (frames != null) for (PaneFrame frame : frames) {
            if (frame == null) continue;
            frame.clearDragBox();
            frame.showLinesAbove(0, 0);
        }
        Page page = mGapPage;
        mGapPlan = null;
        mGapPage = null;
        mGapScaleY = 1f;
        mGapFrames = null;
        mGapLaidLeft = null;
        mGapLaidTop = null;
        mGapDelta = 0f;
        if (page != null) page.mStrip.invalidate();
    }

    /** The page whose gap is dragged, and whether the drag has moved the gap off its home since it began. */
    @Nullable private Page mGapPage;
    private boolean mGapLeftHome;
    /** The handles on the gaps: the pages' strips draw them, the one under the finger lit. */
    @NonNull private final GapHandles mHandles;

    /** The gap under the finger lights its handle, where it stands. */
    private void lightHandle(@NonNull TilingInput.Zone zone) {
        Page front = pageOn(frontLevel());
        if (front == null || !zone.resizes()) return;
        mHandles.light(front.mStrip, zone.column, BorderGrabber.accent(getContext()), mMotionKind != StackMotion.Kind.FADE);
    }

    private void dimHandle() {
        mHandles.dim(mMotionKind != StackMotion.Kind.FADE);
    }

    /** Where the dragged gap stands now, for tests: its middle in this view, or null when no drag shows it. */
    @Nullable
    float[] gapHandleCentre() {
        PushPreview plan = mGapPlan;
        Page page = mGapPage;
        if (!mGapResizing || plan == null || page == null) return null;
        Rect room = roomOf(page);
        return new float[] {room.left + page.mStrip.getTranslationX() + plan.middleXAt(plan.dragged(), mGapDelta),
            room.top + plan.middleYAt(plan.dragged(), mGapDelta) * mGapScaleY};
    }

    /** Whether a gap drag runs now (for tests): the handle shows. */
    boolean showsGapHandle() {
        return mGapResizing;
    }

    private void beginGap(@NonNull TilingInput.Zone zone, float x, float y) {
        mZone = zone;
        mTracking = true;
        mGapResizing = false;
        mDownX = x;
        mDownY = y;
        lightHandle(zone);
    }

    @NonNull private final android.graphics.RectF mGlowRect = new android.graphics.RectF();

    /** The panes' glass aim at the glass commit ({@link PaneGlassAim}). */
    @NonNull private final PaneGlassAim mGlassAim = new PaneGlassAim(this, this::aimGlass);

    /**
     * The desktop is registered only to keep its panes' glass aimed ({@link PaneGlassAim}); each
     * pane's glass registers on its own, so the desktop itself shows none.
     */
    @Override
    public boolean showsGlassAt(float x, float y) {
        return false;
    }

    @Override
    protected void onAttachedToWindow() {
        super.onAttachedToWindow();
        mGlassAim.attach();
    }

    @Override
    protected void onDetachedFromWindow() {
        finishSlides();
        finishCarrySlide();
        mGlassAim.detach();
        mHandler.removeCallbacks(mLongPress);
        mHandler.removeCallbacks(mEdgeFrame);
        mEdgeFrameQueued = false;
        if (mMotion != null) mMotion.cancel();
        mModeLook.set(mNavigating ? 1f : 0f);
        super.onDetachedFromWindow();
    }

    @Override
    protected void dispatchDraw(Canvas canvas) {
        super.dispatchDraw(canvas);
        if (mNavigating) drawNavigation(canvas);
        else if (mLanding.drawing()) drawLanding(canvas);
    }

    // ---- navigation mode (#433) -----------------------------------------------------------------

    /**
     * Navigation mode on or off. On, the view shows even at rest on Home and takes every touch;
     * off, a carried pane goes back and any slide is forgotten (the controller has settled it).
     */
    void setNavigating(boolean on) {
        if (mNavigating == on) return;
        if (!on) finishCarrySlide();
        mNavigating = on;
        applyTrackpad();
        mHandler.removeCallbacks(mLongPress);
        mModeLook.to(on ? 1f : 0f);
        if (!on) {
            mNav.cancel();
            endCarry();
            mPanScroll.clear();
        }
        applyVisibility();
        invalidate();
    }

    /** How much every pane wears of the mode's look (dimmed, a white rim). */
    @NonNull private final Fade mModeLook = new Fade(getContext(), this::redrawPanes);

    private void redrawPanes() {
        for (Page page : mPages) {
            for (PaneFrame frame : page.mFrames.values()) frame.invalidate();
            for (FloatFrame floating : page.mFloats.mFrames.values()) floating.mContent.invalidate();
        }
        for (FloatFrame floating : mPinned.mFrames.values()) floating.mContent.invalidate();
        if (mHomeFloats != null) {
            for (FloatFrame floating : mHomeFloats.mFrames.values()) floating.mContent.invalidate();
        }
    }

    /** How far the carried pane's own frame has faded where it stood, 1 for {@link #CARRIED_ALPHA}. */
    @NonNull private final Fade mCarryLook = new Fade(getContext(), () -> {
        PaneFrame frame = mCarried == NavigationDrop.NO_PANE ? null : frameOf(mCarried);
        if (frame != null) frame.setAlpha(carriedAlpha());
    });

    private float carriedAlpha() {
        return 1f - (1f - CARRIED_ALPHA) * mCarryLook.now();
    }

    /** The levels the view may slide between: {@code first} (Home 0, else 1) to {@code last}. */
    void setLevelBounds(int first, int last, int lastOccupied) {
        mFirstLevel = first;
        mLastLevel = Math.max(first, last);
        // The wallpaper drifts to the last Workspace with panes: none, no travel.
        mTravelLevel = Math.max(first, lastOccupied);
        placeStack();
    }

    /**
     * The lowest level the view slides to: the last Workspace with panes, and for a carried
     * pane the empty one waiting below it, where a drop starts a new Workspace.
     */
    private int reachLevel() {
        return mCarried != NavigationDrop.NO_PANE ? mLastLevel + 1 : mLastLevel;
    }

    /** Where navigation mode has slid the strip of the page at {@code level}, or NaN when it has not. */
    float panScroll(int level) {
        Float scroll = mPanScroll.get(whoAt(level, mOrder));
        return scroll == null ? Float.NaN : scroll;
    }

    /** The scroll {@code page} at {@code level} shows: a slide's, else its strip's own. */
    private float scrollOf(int level, @NonNull Page page) {
        Float scroll = mPanScroll.get(whoAt(level, mOrder));
        return scroll != null ? scroll : -page.mStrip.getTranslationX();
    }

    /** What {@code page} lays out: its columns; null before its first. */
    @Nullable
    private static ScrollingLayoutPolicy.Layout layoutOf(@NonNull Page page) {
        return page.mPicture.layout;
    }

    /** The finger's speed through a navigation pan; obtained on its down, given back at its lift. */
    @Nullable private android.view.VelocityTracker mNavVelocity;
    /**
     * A settle's release speeds for the moves it starts ({@link #moveTo}, the strip's slide), so
     * the stack carries on at the finger's speed: places per second through the stack, and px per
     * second of the strip's translation on the place the pan slid ({@link #mSettleStripPage}).
     * NaN outside a settle.
     */
    private float mSettlePlaceVelocity = Float.NaN;
    private float mSettleStripVelocity = Float.NaN;
    @Nullable private Page mSettleStripPage;

    /** Feeds the pan's tracker; at the finger's lift ({@code action}) returns its {x, y} speed in px/s into {@code out}. */
    private void trackNavVelocity(@NonNull MotionEvent ev, int action, @NonNull float[] out) {
        if (action == MotionEvent.ACTION_DOWN) {
            if (mNavVelocity == null) mNavVelocity = android.view.VelocityTracker.obtain();
            else mNavVelocity.clear();
        }
        android.view.VelocityTracker tracker = mNavVelocity;
        if (tracker == null) return;
        tracker.addMovement(ev);
        if (action != MotionEvent.ACTION_UP && action != MotionEvent.ACTION_CANCEL) return;
        if (action == MotionEvent.ACTION_UP) {
            tracker.computeCurrentVelocity(1000);
            out[0] = tracker.getXVelocity(mNavFinger.id());
            out[1] = tracker.getYVelocity(mNavFinger.id());
        }
        tracker.recycle();
        mNavVelocity = null;
    }

    @NonNull private final float[] mNavRelease = new float[2];

    private boolean onNavigationTouch(@NonNull MotionEvent ev) {
        int action = mNavFinger.read(ev);
        float x = mNavFinger.x();
        float y = mNavFinger.y();
        long now = ev.getEventTime();
        mNavRelease[0] = 0f;
        mNavRelease[1] = 0f;
        trackNavVelocity(ev, action, mNavRelease);
        switch (action) {
            case MotionEvent.ACTION_DOWN:
                // A settle still sliding stops where it is drawn (a cancelled move would jump to its
                // end), and the finger takes the stack from there.
                if (mMotion != null) {
                    float drawn = mPosition;
                    boolean levels = mStep.isHomes(mAxis);
                    mMotion.cancel();
                    mMotion = null;
                    // On a step of the Assistant's there is no pan to carry on with: it lands.
                    if (levels) setPosition(drawn);
                }
                for (Page page : mPages) page.stopStrip();
                mNav.down(x, y, now);
                mBesideLane = LANE_NONE;
                mNavDownX = x;
                mNavDownY = y;
                mHandler.removeCallbacks(mLongPress);
                mHandler.postAtTime(mLongPress, mNav.longPressAt());
                break;
            case MotionEvent.ACTION_MOVE:
                if (mNav.phase() == NavigationGesture.Phase.CARRYING) {
                    carryTo(x, y);
                    invalidate();
                    break;
                }
                if (mNav.move(x, y, now) == NavigationGesture.Phase.PANNING) {
                    mHandler.removeCallbacks(mLongPress);
                    // The stack follows the finger: dragging it down shows the places above.
                    panBy(-mNav.stepX(), -mNav.stepY());
                }
                break;
            case MotionEvent.ACTION_UP:
                mHandler.removeCallbacks(mLongPress);
                finishNavigation(mNav.up(x, y, now), x, y);
                break;
            case MotionEvent.ACTION_CANCEL:
                mHandler.removeCallbacks(mLongPress);
                finishNavigation(mNav.cancel(), x, y);
                break;
            default:
                break;
        }
        return true;
    }

    private void finishNavigation(@NonNull NavigationGesture.Outcome outcome, float x, float y) {
        switch (outcome) {
            case TAP: {
                Hit hit = paneAt(x, y);
                if (hit != null) mListener.onNavigationTap(hit.level, hit.paneId);
                // A tap beside every pane leaves the view where it rests (a settle it stopped goes on).
                else settle();
                break;
            }
            case SETTLE:
                // A pan let go: where it rests, and how fast, are the finger's.
                settle(mNavRelease[0], mNavRelease[1]);
                break;
            case DROP: {
                // Where the finger lifts, not where it last moved; let go on the way, the view is there.
                finishCarrySlide();
                mCarryX = x;
                mCarryY = y;
                updateDrop();
                long carried = mCarried;
                NavigationDrop.Drop drop = mDropAt;
                int level = mDropLevel;
                boolean fromTab = mCarryFromTab;
                boolean whole = mCarryWhole;
                int slot = mDropSlot;
                LandingPlan.Landing landing = mLandingPlan;
                boolean lands = drop != null && drop.type != NavigationDrop.Type.NONE;
                // Where the plan says nothing changes (its own slot, its own tab's place), the pill flies home;
                // a drop the plan cannot show still runs, and lands at once.
                boolean goesHome = !lands || landing.isNoChange();
                float[] pill = pillRect();
                float[] home = goesHome ? homeRect(carried) : null;
                if (!goesHome && !landing.home) armSlides(landing, carried, levelHolding(carried));
                endCarry();
                if (lands) {
                    mPanScroll.clear();
                    if (fromTab) mListener.onHeaderDrop(carried, whole, level, drop, slot);
                    else mListener.onNavigationDrop(carried, level, drop);
                } else {
                    settle();
                }
                // A header's or the trackpad's carry ends the mode, which renders again: the slides
                // were armed through it and start after it, and the flight home outlives it.
                if (fromTab) mListener.onTabCarryEnded();
                startSlides(pill);
                if (goesHome) flyHome(carried, pill, home);
                break;
            }
            case CANCEL: {
                finishCarrySlide();
                boolean fromTab = mCarryFromTab;
                long carried = mCarried;
                float[] pill = pillRect();
                float[] home = homeRect(carried);
                endCarry();
                settle();
                if (fromTab) mListener.onTabCarryEnded();
                flyHome(carried, pill, home);
                break;
            }
            default:
                break;
        }
    }

    /**
     * Slides the stack: {@code dx} px along the strip of the page nearest the view (toward its
     * later columns when positive), {@code dy} px through the places (toward the lower ones).
     * Only translations change. False when it stood at the end already and nothing moved.
     */
    private boolean panBy(float dx, float dy) {
        boolean moved = false;
        int width = acrossPx();
        float height = reachPx(mPosition, mPosition + dy);
        // Beside, the step between Home and Workspace 1 runs sideways and shares the axis with
        // Workspace 1's strip: the strip takes the drag while it can scroll, and what it cannot take
        // runs on toward Home. A drag resting on Workspace 1 picks that line or the Workspaces'
        // column by its first step, and keeps it until it lets go.
        boolean homesLine = false;
        if (mAxis.sideways()) {
            if (mAxis.onHomesLine(mPosition)) {
                homesLine = true;
            } else if (Math.abs(mPosition - 1f) < SidewaysPan.REST_EPSILON) {
                if (mBesideLane == LANE_NONE && (dx != 0f || dy != 0f)) {
                    mBesideLane = Math.abs(dx) >= Math.abs(dy) ? LANE_HOMES_LINE : LANE_WORKSPACES;
                }
                homesLine = mBesideLane == LANE_HOMES_LINE;
            }
        }
        if (homesLine) {
            if (dx != 0f && width > 0) {
                mSidewaysPan.run(mPosition, mFirstLevel, Math.min(1, reachLevel()), width, dx, mStripsPan);
                if (mSidewaysPan.position != mPosition) setPosition(mSidewaysPan.position);
                moved = mSidewaysPan.moved;
            }
            if (moved) mListener.onNavigationMoved();
            return moved;
        }
        if (dy != 0f && height > 0) {
            // Down the Workspaces; Beside, Home is not above Workspace 1.
            int first = mAxis.sideways() ? Math.max(mFirstLevel, 1) : mFirstLevel;
            float position = Math.max(first, Math.min(reachLevel(), mPosition + dy / height));
            if (position != mPosition) {
                setPosition(position);
                moved = true;
            }
        }
        if (dx != 0f) {
            int level = frontLevel();
            Page page = pageOn(level);
            ScrollingLayoutPolicy.Layout layout = page == null ? null : layoutOf(page);
            if (page != null && layout != null && !page.mPicture.fullScreen()) {
                float max = Math.max(0f, layout.stripWidth - roomOf(page).width());
                float scroll = Math.max(0f, Math.min(max, scrollOf(level, page) + dx));
                if (scroll != scrollOf(level, page)) moved = true;
                mPanScroll.put(page.mWho, scroll);
                if (page.mStrip.getTranslationX() != -scroll) page.mStrip.setTranslationX(-scroll);
            }
        }
        // Clamped at the end of the stack: nothing moved, nothing to lay out or draw again.
        if (moved) mListener.onNavigationMoved();
        return moved;
    }

    /** Beside, which way a drag resting on Workspace 1 goes: not yet, along Home's line, or down the Workspaces. */
    private static final int LANE_NONE = 0;
    private static final int LANE_HOMES_LINE = 1;
    private static final int LANE_WORKSPACES = 2;
    private int mBesideLane = LANE_NONE;

    /** A slide let go with no throw in it (a tap beside the panes, a carry put back, a cancel). */
    private void settle() {
        settle(0f, 0f);
    }

    /**
     * The slide was let go with the finger moving at ({@code vx}, {@code vy}) px/s: a slow lift
     * settles on the pane nearest the view's centre, across places, a flick one step the way it
     * throws ({@link NavigationSettle#settle}); the moves it starts carry on at the finger's speed.
     */
    private void settle(float vx, float vy) {
        mBesideLane = LANE_NONE;
        Page panned = pageOn(frontLevel());
        List<NavigationSettle.Candidate> candidates = new ArrayList<>();
        int height = getHeight();
        if (mHasHome && mFirstLevel == 0) {
            float left = mAxis.offsetXPx(0, mPosition, acrossPx());
            float top = mAxis.offsetYPx(0, mPosition, reachPx());
            candidates.add(new NavigationSettle.Candidate(0, NavigationSettle.NO_PANE, left, top,
                left + getWidth(), top + height));
        }
        for (Page page : mPages) {
            int level = page.mLevel;
            if (level == GONE_LEVEL || level > reachLevel()) continue;
            Rect room = roomOf(page);
            float scroll = scrollOf(level, page);
            float top = page.getTranslationY() + room.top;
            float left = page.getTranslationX() + room.left;
            ScrollingLayoutPolicy.Layout layout = layoutOf(page);
            if (layout == null || layout.placements.isEmpty()) {
                candidates.add(new NavigationSettle.Candidate(level, NavigationSettle.NO_PANE, left, top,
                    left + room.width(), top + room.height()));
                continue;
            }
            for (ScrollingLayoutPolicy.Placement p : layout.placements) {
                if (!page.shownPart(p, mShownPart)) continue;
                NavigationSettle.Candidate window = new NavigationSettle.Candidate(level, p.paneId,
                    left + mShownPart[0] - scroll, top + mShownPart[1], left + mShownPart[2] - scroll, top + mShownPart[3]);
                // Beside, a window of Workspace 1 scrolled on its own can stand outside its viewport.
                if (mAxis.sideways() && level == 1) window = window.clippedTo(left, left + room.width());
                if (window != null) candidates.add(window);
            }
        }
        mPanScroll.clear();
        NavigationSettle.Target target = NavigationSettle.settle(candidates, mRoomPx.exactCenterX(),
            mRoomPx.exactCenterY(), vx, mAxis.settleCrossVelocity(vy, mPosition), mDensity);
        if (target == null) {
            mListener.onNavigationReleased();
            return;
        }
        // The stack follows the finger: a finger moving down moves the view toward the places above.
        mSettlePlaceVelocity = mAxis.placeVelocity(vx, vy, mPosition, acrossPx(), reachPx());
        mSettleStripVelocity = vx;
        mSettleStripPage = panned;
        try {
            mListener.onNavigationSettle(target);
        } finally {
            mSettlePlaceVelocity = Float.NaN;
            mSettleStripVelocity = Float.NaN;
        }
    }

    /** A pane under the finger: its place's level, its id, and whether it is a Float. */
    private static final class Hit {
        final int level;
        final long paneId;
        final boolean floating;

        Hit(int level, long paneId, boolean floating) {
            this.level = level;
            this.paneId = paneId;
            this.floating = floating;
        }
    }

    /**
     * The pane drawn at ({@code x}, {@code y}), top-down: the pinned Floats, Home's Floats, a
     * page's Floats, then its tiles; overlapping Floats by the order they are drawn. Null over no
     * pane.
     */
    @Nullable
    private Hit paneAt(float x, float y) {
        if (mPinnedHost.getVisibility() == VISIBLE) {
            long pinned = mPinned.idAt(x - mPinnedHost.getTranslationX(), y - mPinnedHost.getTranslationY());
            if (pinned != NavigationDrop.NO_PANE) return new Hit(frontLevel(), pinned, true);
        }
        if (mHomeFloats != null && mHasHome && mStep.shows(0, mPosition, mAxis)) {
            long home = mHomeFloats.idAtOver(this, x, y);
            if (home != NavigationDrop.NO_PANE) return new Hit(0, home, true);
        }
        for (Page page : mPages) {
            float py = y - page.getTranslationY();
            float px = x - page.getTranslationX();
            if (page.getVisibility() != VISIBLE || py < 0f || py >= getHeight() || px < 0f || px >= getWidth()) continue;
            int level = page.mLevel;
            long floating = page.mFloats.idAt(px, py);
            if (floating != NavigationDrop.NO_PANE) return new Hit(level, floating, true);
            Rect room = roomOf(page);
            ScrollingLayoutPolicy.Layout layout = layoutOf(page);
            if (layout == null) return null;
            float sx = px - room.left + scrollOf(level, page);
            float sy = py - room.top;
            for (ScrollingLayoutPolicy.Placement p : layout.placements) {
                if (sx >= p.left && sx < p.right && sy >= p.top && sy < p.bottom && page.shows(p.paneId, sx, sy)) {
                    return new Hit(level, p.paneId, false);
                }
            }
            return null;
        }
        return null;
    }

    /** The long press ran its time: a still finger on a tile picks it up; on a Float nothing (Floats are not carried). */
    private void onNavigationLongPress() {
        Hit hit = paneAt(mNavDownX, mNavDownY);
        if (!mNav.longPress(SystemClock.uptimeMillis(), hit != null && !hit.floating)) return;
        beginCarry(hit.paneId);
    }

    /**
     * A hold in a pane's header picks up that tab's pane ({@code wholeGroup} false) or, held
     * on the grip, the whole pane with every tab ({@code wholeGroup} true), as the mode's own long
     * press does. The user needs no navigation mode: it goes on for the carry alone and off again at
     * its end. The finger is at ({@code rawX}, {@code rawY}) on screen.
     */
    @androidx.annotation.VisibleForTesting
    void carryFromTab(long paneId, float rawX, float rawY, boolean wholeGroup) {
        if (mCarried != NavigationDrop.NO_PANE || !mListener.onTabHeld(paneId) || !mNavigating) return;
        getLocationOnScreen(mOnScreen);
        mNavDownX = rawX - mOnScreen[0];
        mNavDownY = rawY - mOnScreen[1];
        mNav.pickUp(mNavDownX, mNavDownY, SystemClock.uptimeMillis());
        mNavFinger.joinNext(mNavDownX, mNavDownY);
        mCarryFromTab = true;
        mCarryWhole = wholeGroup;
        beginCarry(paneId);
    }

    /**
     * A carry that began on a tab's Move button (a popup window) goes on with that touch: its moves
     * and lift, given in the popup view's coordinates, are shifted into this view's and handed to the
     * mode's touch, then shifted back. Nothing when no carry is running.
     */
    private void forwardCarryTouch(@NonNull MotionEvent ev) {
        if (mCarried == NavigationDrop.NO_PANE || !mNavigating) return;
        getLocationOnScreen(mOnScreen);
        float dx = ev.getRawX() - mOnScreen[0] - ev.getX();
        float dy = ev.getRawY() - mOnScreen[1] - ev.getY();
        ev.offsetLocation(dx, dy);
        try {
            onNavigationTouch(ev);
        } finally {
            ev.offsetLocation(-dx, -dy);
        }
    }

    @NonNull private final int[] mOnScreen = new int[2];
    /** The carry began on a header's hold: its end takes navigation mode off again. */
    private boolean mCarryFromTab;
    /** The carry is a whole pane (a group with all its tabs), lifted by its grip. */
    private boolean mCarryWhole;
    /** The carry has dwelt at the row's right end, no window beyond: it settles in a new window past it. */
    private boolean mEndWindow;
    /** Where a carried tab goes in its target's tabs ({@link TilingTabStrip#insertionAt}); -1 appends. */
    private int mDropSlot = -1;
    /** The header showing the carried tab's insertion marker, if any. */
    @Nullable private PaneFrame mHintFrame;

    private void beginCarry(long paneId) {
        mCarried = paneId;
        mCarryLook.set(0f);
        mCarryX = mNavDownX;
        mCarryY = mNavDownY;
        // A new pick-up ends a running slide at once, and a pane still un-fading is its own again.
        mUnfading = NavigationDrop.NO_PANE;
        finishSlides();
        PaneFrame frame = frameOf(mCarried);
        if (frame != null) {
            frame.animate().cancel();
            frame.setAlpha(1f);
        }
        mCarryLook.to(1f);
        mLandingDrop = null;
        mLandingShown = false;
        mHeldSpot = null;
        mEdgePan.reset();
        mGlowEdge = NavigationEdgePan.Edge.NONE;
        mEdgePan.setBars(visibleTop(), getHeight() - visibleBottom());
        // A pane is lifted where its header stands. At an edge that does not ask to leave by it: the edge
        // sleeps until the finger pushes on. A hold in navigation mode chose its place, and moves on.
        if (mCarryFromTab) {
            boolean touched = mTouchDown && !mTrackpadPicking;
            mEdgePan.pickedUpAt(touched ? mTouchDownX : mNavDownX, touched ? mTouchDownY : mNavDownY, clearLeft(),
                visibleTop(), clearRight(), visibleBottom());
        }
        mEdgePan.moved(mCarryX, mCarryY, clearLeft(), visibleTop(), clearRight(), visibleBottom());
        Haptics.tick(this, HapticFeedbackConstants.LONG_PRESS);
        updateDrop();
        // A first move that went straight to an edge dwells there without waiting for the next one.
        scheduleEdgeFrame();
        invalidate();
    }

    /** The carried pane goes back to looking as it did; nothing is carried. */
    private void endCarry() {
        mUnfading = NavigationDrop.NO_PANE;
        boolean carrying = mCarried != NavigationDrop.NO_PANE;
        if (carrying) {
            PaneFrame frame = frameOf(mCarried);
            if (frame != null) frame.setAlpha(1f);
        }
        mCarried = NavigationDrop.NO_PANE;
        mDropAt = null;
        mCarryFromTab = false;
        mCarryWhole = false;
        mEndWindow = false;
        mDropSlot = -1;
        mLandingDrop = null;
        mLandingShown = false;
        mHeldSpot = null;
        mLandingPlan = LandingPlan.Landing.HOME;
        mDropIndex = null;
        mDropIndexLayout = null;
        // The end of a carry clears its frame; a later call (the mode's exit) leaves a flight home on.
        if (carrying) mLanding.leave();
        showLandingRow(null, LandingPlan.Landing.HOME);
        showDropHint(null, -1, null);
        mEdgePan.reset();
        mGlowEdge = NavigationEdgePan.Edge.NONE;
        mHandler.removeCallbacks(mEdgeFrame);
        mEdgeFrameQueued = false;
        invalidate();
    }

    /** The finger carries the pane to ({@code x}, {@code y}). */
    private void carryTo(float x, float y) {
        mCarryX = x;
        mCarryY = y;
        mEdgePan.moved(x, y, clearLeft(), visibleTop(), clearRight(), visibleBottom());
        updateDrop();
        scheduleEdgeFrame();
    }

    /** Where the carried pane would land with the finger where it is now. */
    private void updateDrop() {
        mDropAt = null;
        if (mCarried == NavigationDrop.NO_PANE) return;
        if (mCarrySlide != null) {
            // The places are moving under the finger: nowhere to land until they stand.
            mHeldSpot = null;
            showDropHint(null, -1, null);
            updateLanding();
            return;
        }
        for (Page page : mPages) {
            float py = mCarryY - page.getTranslationY();
            float px = mCarryX - page.getTranslationX();
            if (page.getVisibility() != VISIBLE || py < 0f || py >= getHeight() || px < 0f || px >= getWidth()) continue;
            int level = page.mLevel;
            Rect room = roomOf(page);
            float scroll = scrollOf(level, page);
            ScrollingLayoutPolicy.Layout layout = layoutOf(page);
            float sx = px - room.left + scroll;
            float sy = py - room.top;
            NavigationDrop.Index index = dropIndex(level, layout, scroll, room);
            // Sticky borders: the place shown (a side, a gap, a centre or a tab row's slot) holds
            // until the finger is clearly inside the next.
            // A page laid out anew leaves the held spot's header and drop geometry stale: probe from scratch.
            if (mHeldGeneration != mLayoutGeneration) mHeldSpot = null;
            mHeldGeneration = mLayoutGeneration;
            DropSpot held = level == mDropLevel ? mHeldSpot : null;
            DropSpot spot = StickyDrop.hold(held, (x, y) -> spotAt(page, layout, index, x, y), sx, sy,
                StickyDrop.MARGIN_DP * mDensity, DROP_SPOT_SAME);
            mHeldSpot = spot;
            mDropAt = spot.drop;
            mDropLevel = level;
            if (mEndWindow) {
                // The dwell ran out at the row's end: the place is the new window past it.
                mDropAt = NavigationDrop.pastEnd(mDropTiles, mCarried, carriedLeavesNothing(),
                    NAVIGATION_GAP_CATCH_DP * mDensity, mDropSpan);
                mDropSlot = -1;
                showDropHint(null, -1, null);
                updateLanding();
                return;
            }
            applySpot(spot);
            updateLanding();
            return;
        }
        mHeldSpot = null;
        showDropHint(null, -1, null);
        updateLanding();
    }

    /** A landing place under a point: the drop, the tab slot it goes in at (-1 for none), and the header showing it. */
    private static final class DropSpot {
        @NonNull final NavigationDrop.Drop drop;
        final int slot;
        @Nullable final PaneFrame header;

        DropSpot(@NonNull NavigationDrop.Drop drop, int slot, @Nullable PaneFrame header) {
            this.drop = drop;
            this.slot = slot;
            this.header = header;
        }
    }

    private static final StickyDrop.Same<DropSpot> DROP_SPOT_SAME =
        (a, b) -> a.slot == b.slot && StickyDrop.same(a.drop, b.drop);

    /** The place shown last, header and slot included: what the sticky borders hold. */
    @Nullable private DropSpot mHeldSpot;
    /** The {@link #mLayoutGeneration} the held spot was probed at. */
    private int mHeldGeneration;

    /** The hit-test index of the page under the carry, kept while its layout, scroll and room stay. */
    @Nullable private NavigationDrop.Index mDropIndex;
    @Nullable private ScrollingLayoutPolicy.Layout mDropIndexLayout;
    private int mDropIndexLevel = -1;
    @NonNull private final List<NavigationDrop.Tile> mDropTiles = new ArrayList<>();
    @NonNull private final float[] mDropSpan = new float[4];

    /**
     * The hit-test index for page {@code level} laid out as {@code layout}: made again only when the
     * page, its layout, its scroll or its room changed, so a move and its border probes share it.
     */
    @NonNull
    private NavigationDrop.Index dropIndex(int level, @Nullable ScrollingLayoutPolicy.Layout layout, float scroll,
                                           @NonNull Rect room) {
        float catchPx = NAVIGATION_GAP_CATCH_DP * mDensity;
        mDropSpan[0] = scroll;
        mDropSpan[1] = 0f;
        mDropSpan[2] = scroll + room.width();
        mDropSpan[3] = room.height();
        NavigationDrop.Index index = mDropIndex;
        if (index != null && level == mDropIndexLevel && layout == mDropIndexLayout
            && index.isFor(mCarried, catchPx, mDropSpan)) {
            return index;
        }
        mDropTiles.clear();
        if (layout != null) {
            for (ScrollingLayoutPolicy.Placement p : layout.placements) {
                // What shows of the pane is what it can be dropped on: a pushed one is cut at its part's edge.
                Page page = pageOn(level);
                if (page == null || (!page.shownPart(p, mShownPart) && p.paneId != mCarried)) continue;
                mDropTiles.add(new NavigationDrop.Tile(p.paneId, p.column, mShownPart[0], mShownPart[1],
                    mShownPart[2], mShownPart[3]));
            }
        }
        index = NavigationDrop.index(mDropTiles, mCarried, catchPx, mDropSpan);
        mDropIndex = index;
        mDropIndexLayout = layout;
        mDropIndexLevel = level;
        return index;
    }

    /**
     * The landing place at strip point ({@code sx}, {@code sy}) of {@code page}: over a pane's
     * header a carried tab goes in among its tabs at the slot there (a header
     * outranks the body); over a pane's centre it is appended after the last tab; else the body's
     * drop. A whole pane carried by its grip joins as tabs the same way, but not its own group.
     */
    @NonNull
    private DropSpot spotAt(@NonNull Page page, @Nullable ScrollingLayoutPolicy.Layout layout,
                            @NonNull NavigationDrop.Index index, float sx, float sy) {
        if (layout != null) {
            for (ScrollingLayoutPolicy.Placement p : layout.placements) {
                PaneFrame frame = page.mFrames.get(p.paneId);
                if (frame == null || !frame.hasTabBar() || sx < p.left || sx >= p.right || !page.shows(p.paneId, sx, sy)) continue;
                float barH = frame.mTabBar.heightPx();
                float barTop = frame.mTabBar.atBottom() ? p.bottom - barH : p.top + frame.mTabBar.topOffset();
                if (sy < barTop || sy >= barTop + barH) continue;
                // The carried tab's own group: a reorder, unless the whole group is carried.
                if (mCarryWhole && frame.mTabBar.holds(mCarried)) break;
                int slot = frame.mTabBar.insertionAt(sx - p.left);
                if (slot < 0) break;
                return new DropSpot(NavigationDrop.tabOn(p.paneId, p.left, p.top, p.right, p.bottom), slot, frame);
            }
        }
        NavigationDrop.Drop body = index.at(sx, sy);
        if (body.type == NavigationDrop.Type.TAB) {
            PaneFrame frame = page.mFrames.get(body.targetId);
            if (frame != null && frame.hasTabBar()) return new DropSpot(body, frame.mTabBar.tabCount(), frame);
        }
        return new DropSpot(body, -1, null);
    }

    /** The spot shown: its slot, and its header says what letting go does (the landing frame's tab shape shows where). */
    private void applySpot(@NonNull DropSpot spot) {
        PaneFrame target = spot.header;
        mDropSlot = target == null ? -1 : spot.slot;
        if (target == null || target.mTabBar == null) {
            showDropHint(null, -1, null);
            return;
        }
        boolean reorder = !mCarryWhole && target.mTabBar.holds(mCarried);
        showDropHint(target, -1, getResources().getString(reorder
            ? R.string.tiling_header_release_reorder : R.string.tiling_header_release_group));
    }

    /**
     * The landing place may have changed: when it did, the plan says where the pane lands and
     * the frame glides there. Asks nothing while the place stays the same.
     */
    private void updateLanding() {
        if (mCarried == NavigationDrop.NO_PANE) return;
        NavigationDrop.Drop drop = mDropAt;
        if (drop != null && drop.type == NavigationDrop.Type.NONE) drop = null;
        NavigationDrop.Drop shown = mLandingDrop;
        // The same place over the same layouts: nothing to plan again.
        if (mLandingShown && mLandingGeneration == mLayoutGeneration && (drop == null ? shown == null
            : shown != null && mLandingLevel == mDropLevel && mLandingSlot == mDropSlot
            && StickyDrop.same(shown, drop))) {
            return;
        }
        mLandingShown = true;
        mLandingGeneration = mLayoutGeneration;
        mLandingDrop = drop;
        mLandingLevel = mDropLevel;
        mLandingSlot = mDropSlot;
        LandingPlan.Landing landing = drop == null ? LandingPlan.Landing.HOME
            : mListener.landingOf(mCarried, mCarryFromTab, mCarryWhole, mDropLevel, drop, mDropSlot);
        mLandingPlan = landing;
        showLanding(landing);
    }

    /** Whether the frame shows a landing place of this carry yet ({@link #mLandingDrop} null is home). */
    private boolean mLandingShown;

    /** Counts the page layouts that moved a pane; the landing plan was made at {@link #mLandingGeneration}. */
    private int mLayoutGeneration;
    private int mLandingGeneration;

    /**
     * A page laid its panes out somewhere new (the room changed, a pane came or went): a carry
     * plans its landing again once the render is done, even with the finger at rest.
     */
    private void layoutsChanged() {
        mLayoutGeneration++;
        if (mCarried == NavigationDrop.NO_PANE) return;
        removeCallbacks(mReplan);
        post(mReplan);
    }

    @NonNull private final Runnable mReplan = () -> {
        if (mCarried == NavigationDrop.NO_PANE) return;
        updateDrop();
        invalidate();
    };

    /** Whether two layouts place the same panes at the same frames. */
    static boolean sameFrames(@Nullable ScrollingLayoutPolicy.Layout a, @NonNull ScrollingLayoutPolicy.Layout b) {
        if (a == b) return true;
        if (a == null || a.placements.size() != b.placements.size()) return false;
        for (int i = 0; i < b.placements.size(); i++) {
            ScrollingLayoutPolicy.Placement p = a.placements.get(i);
            ScrollingLayoutPolicy.Placement q = b.placements.get(i);
            if (p.paneId != q.paneId || p.left != q.left || p.top != q.top || p.right != q.right
                || p.bottom != q.bottom) {
                return false;
            }
        }
        return true;
    }


    /** Shows the insertion marker before {@code slot} and {@code text} in {@code frame}'s header alone; null clears it. */
    private void showDropHint(@Nullable PaneFrame frame, int slot, @Nullable String text) {
        if (mHintFrame != null && mHintFrame != frame && mHintFrame.mTabBar != null
            && mHintFrame.mTabBar.setDropHint(-1, null)) mHintFrame.invalidate();
        mHintFrame = frame;
        if (frame != null && frame.mTabBar != null && frame.mTabBar.setDropHint(slot, text)) frame.invalidate();
    }

    private void scheduleEdgeFrame() {
        if (mEdgeFrameQueued) return;
        mEdgeFrameQueued = true;
        mHandler.postDelayed(mEdgeFrame, NAVIGATION_EDGE_TICK_MS);
    }

    /**
     * A tick while a pane is carried: held at an edge, its glow fills, and when it is full the
     * view moves one place that way. Ticks go on only while the finger is in an edge's band.
     */
    private void onEdgeFrame() {
        mEdgeFrameQueued = false;
        // While the view slides to the next place no edge fills: its end ticks again.
        if (mCarried == NavigationDrop.NO_PANE || mCarrySlide != null) return;
        long now = SystemClock.uptimeMillis();
        NavigationEdgePan.Edge before = mEdgePan.edge();
        float filled = mEdgePan.fill(now);
        mEdgePan.setBars(visibleTop(), getHeight() - visibleBottom());
        NavigationEdgePan.Edge fired = mEdgePan.step(mCarryX, mCarryY, clearLeft(), visibleTop(),
            clearRight(), visibleBottom(), edgesAllowed(), now);
        if (fired != NavigationEdgePan.Edge.NONE) letGlowGo(fired, 1f, true, now);
        else if (before != NavigationEdgePan.Edge.NONE && before != mEdgePan.edge()) letGlowGo(before, filled, false, now);
        if (fired == NavigationEdgePan.Edge.RIGHT && atRowEnd()) {
            // Nothing to the right (Workspaces stand one under another): the dwell makes the
            // destination, a new window past the end, and the pane settles in it.
            Haptics.tick(this, HapticFeedbackConstants.LONG_PRESS);
            mEndWindow = true;
            updateDrop();
            if (settleInEmpty()) return;
            mEndWindow = false;
            updateDrop();
        } else if (fired != NavigationEdgePan.Edge.NONE) {
            Haptics.tick(this, HapticFeedbackConstants.LONG_PRESS);
            movePlace(fired);
            updateDrop();
            // Without motion the view already stands at the next place.
            if (settleInEmpty()) return;
        }
        // One last redraw clears the glow when the finger leaves the band.
        invalidate();
        if (mEdgePan.edge() != NavigationEdgePan.Edge.NONE) scheduleEdgeFrame();
    }

    /**
     * The carry brought its pane to a place with nothing in it: the pane settles there full size by
     * itself, as if let go, and the rest of that finger is nobody's (developer, 12-23). Whether it did.
     */
    private boolean settleInEmpty() {
        NavigationDrop.Drop drop = mDropAt;
        if (mCarried == NavigationDrop.NO_PANE || mCarrySlide != null || drop == null
            || drop.type != NavigationDrop.Type.COLUMN || !(mEndWindow || drop.targetId == NavigationDrop.NO_PANE)) {
            return false;
        }
        boolean finger = mTouchDown && !mTrackpadTouch;
        finishNavigation(mNav.up(mCarryX, mCarryY, SystemClock.uptimeMillis()), mCarryX, mCarryY);
        if (finger) mSwallowGesture = true;
        if (mTrackpad != null) mTrackpad.carrySettled();
        return true;
    }

    /** The edges a carry may cross: the row's left end back, its right end (a new window past it), the places above (never Home) and below (a new Workspace waits there). */
    private int edgesAllowed() {
        int level = frontLevel();
        int allowed = 0;
        Page page = pageOn(level);
        ScrollingLayoutPolicy.Layout layout = page == null ? null : layoutOf(page);
        if (page != null && layout != null && !page.mPicture.fullScreen()) {
            float scroll = scrollOf(level, page);
            float max = Math.max(0f, layout.stripWidth - roomOf(page).width());
            if (scroll > 0.5f) allowed |= NavigationEdgePan.ALLOW_LEFT;
            if (scroll < max - 0.5f || endWindowOpen(layout)) allowed |= NavigationEdgePan.ALLOW_RIGHT;
        }
        // Home is never a drop target: the lowest place a carry reaches is the first Workspace.
        boolean before = level - 1 >= Math.max(mFirstLevel, 1);
        boolean after = level + 1 <= reachLevel();
        // Workspaces stand one under another either way (Home, left of Workspace 1 Beside, takes no carry).
        if (before) allowed |= NavigationEdgePan.ALLOW_TOP;
        if (after) allowed |= NavigationEdgePan.ALLOW_BOTTOM;
        return allowed;
    }

    /** Whether the page in front stands at the right end of its row. */
    private boolean atRowEnd() {
        int level = frontLevel();
        Page page = pageOn(level);
        ScrollingLayoutPolicy.Layout layout = page == null ? null : layoutOf(page);
        if (page == null || layout == null || page.mPicture.fullScreen()) return false;
        return scrollOf(level, page) >= Math.max(0f, layout.stripWidth - roomOf(page).width()) - 0.5f;
    }

    /** Whether lifting the carried pane empties its window: a whole pane or a lone tab, not one tab of a group that stays behind. */
    private boolean carriedLeavesNothing() {
        if (mCarryWhole) return true;
        PaneFrame frame = frameOf(mCarried);
        return frame == null || !frame.hasTabBar() || frame.mTabBar.tabCount() <= 1;
    }

    /** Whether letting go past the row's end would change anything: not when the carried pane is alone in the last window. */
    private boolean endWindowOpen(@NonNull ScrollingLayoutPolicy.Layout layout) {
        int last = -1;
        int inLast = 0;
        boolean carriedIn = false;
        for (ScrollingLayoutPolicy.Placement p : layout.placements) {
            if (p.column > last) {
                last = p.column;
                inLast = 0;
                carriedIn = false;
            }
            if (p.column == last) {
                inLast++;
                carriedIn |= p.paneId == mCarried;
            }
        }
        return last >= 0 && !(inLast == 1 && carriedIn && carriedLeavesNothing());
    }

    /** Whether {@code page} at {@code level} can scroll no further {@code forward} (or has no strip to scroll). */
    private boolean stripEndsAt(int level, @Nullable Page page, boolean forward) {
        ScrollingLayoutPolicy.Layout layout = page == null ? null : layoutOf(page);
        if (page == null || layout == null || page.mPicture.fullScreen()) return true;
        float scroll = scrollOf(level, page);
        float max = Math.max(0f, layout.stripWidth - roomOf(page).width());
        return forward ? scroll >= max - 0.5f : scroll <= 0.5f;
    }

    /** One place toward {@code edge}: a room's width along the strip, or the next Workspace. */
    private void movePlace(@NonNull NavigationEdgePan.Edge edge) {
        // Each dwell is a step of its own: a sideways one does not keep a later downward one on Home's line.
        mBesideLane = LANE_NONE;
        int level = frontLevel();
        Page page = pageOn(level);
        switch (edge) {
            case LEFT:
            case RIGHT:
                boolean forward = edge == NavigationEdgePan.Edge.RIGHT;
                if (mAxis.stepOf(forward ? Windows.RIGHT : Windows.LEFT, level) != 0 && stripEndsAt(level, page, forward)) {
                    // Beside, Workspace 1's start goes on to Home along its line.
                    slideBy((level + (forward ? 1 : -1) - mPosition) * acrossPx(), 0f);
                    break;
                }
                if (page == null) return;
                // One dwell is the neighbouring window, however wide it is.
                float room = roomOf(page).width();
                ScrollingLayoutPolicy.Layout layout = layoutOf(page);
                if (layout == null || layout.placements.isEmpty()) {
                    slideBy(forward ? room : -room, 0f);
                    break;
                }
                float scroll = scrollOf(level, page);
                slideBy(layout.adjacentWindowScroll(scroll, forward, room) - scroll, 0f);
                break;
            case TOP:
                slideBy(0f, (level - 1 - mPosition) * reachPx(mPosition, level - 1));
                break;
            case BOTTOM:
                slideBy(0f, (level + 1 - mPosition) * reachPx(mPosition, level + 1));
                break;
            default:
                break;
        }
    }

    /** The view on its way to the place a dwell moved it to; null while it stands. */
    @Nullable private android.animation.ValueAnimator mCarrySlide;
    private float mCarrySlideX;
    private float mCarrySlideY;
    private float mCarrySlideDone;

    /** {@link #panBy} as one motion, the pace a place moves at by any other way; at once with reduced motion. */
    private void slideBy(float dx, float dy) {
        finishCarrySlide();
        if (dx == 0f && dy == 0f) return;
        mCarrySlideX = dx;
        mCarrySlideY = dy;
        mCarrySlideDone = 0f;
        if (mMotionKind == StackMotion.Kind.FADE) {
            landCarrySlide();
            // Held still at the edge it goes on from the place that came, as after a slide.
            scheduleEdgeFrame();
            return;
        }
        android.animation.ValueAnimator slide = android.animation.ValueAnimator.ofFloat(0f, 1f);
        slide.setDuration(StackMotion.moveMs(getContext()));
        slide.setInterpolator(new android.view.animation.PathInterpolator(StackMotion.EASE[0], StackMotion.EASE[1],
            StackMotion.EASE[2], StackMotion.EASE[3]));
        slide.addUpdateListener(a -> {
            if (mCarrySlide == a) carrySlideTo((float) a.getAnimatedValue());
        });
        slide.addListener(new android.animation.AnimatorListenerAdapter() {
            @Override public void onAnimationEnd(@NonNull android.animation.Animator animation) {
                if (mCarrySlide != animation) return;
                mCarrySlide = null;
                landCarrySlide();
                if (mCarried == NavigationDrop.NO_PANE) return;
                updateDrop();
                if (settleInEmpty()) return;
                scheduleEdgeFrame();
                invalidate();
            }
        });
        mCarrySlide = slide;
        slide.start();
    }

    private void carrySlideTo(float share) {
        float step = share - mCarrySlideDone;
        mCarrySlideDone = share;
        if (step != 0f) panBy(mCarrySlideX * step, mCarrySlideY * step);
    }

    /** The slide's last step, and the place exactly where it rests, not a rounding off it. */
    private void landCarrySlide() {
        carrySlideTo(1f);
        float rest = Math.round(mPosition);
        if (mPosition != rest && Math.abs(mPosition - rest) < 0.01f) setPosition(rest);
        mBesideLane = LANE_NONE;
        // The dwell starts anew on the place that came.
        mEdgePan.restart();
    }

    /** The view stands where its slide was going, at once. */
    private void finishCarrySlide() {
        android.animation.ValueAnimator slide = mCarrySlide;
        if (slide == null) return;
        mCarrySlide = null;
        slide.cancel();
        landCarrySlide();
    }

    /** The edge whose glow is going out (the finger left it, or its dwell fired), and from what. */
    @NonNull private NavigationEdgePan.Edge mGlowEdge = NavigationEdgePan.Edge.NONE;
    private float mGlowFill;
    private boolean mGlowFired;
    private long mGlowSinceMs;
    /** How long an edge's glow takes to go out, in ms. */
    static final long NAVIGATION_GLOW_OUT_MS = 200L;
    /** The share of the dwell the glow comes in over, so a finger passing an edge lights nothing. */
    private static final float NAVIGATION_GLOW_IN = 0.2f;
    /** How far inside what the person sees the glow's line runs, in dp: half its core and a little air. */
    private static final float NAVIGATION_GLOW_INSET_DP = 2f;
    /** How far inside it the carried pill stays, in dp: clear of the glow. */
    private static final float NAVIGATION_PILL_AIR_DP = 9f;

    private void letGlowGo(@NonNull NavigationEdgePan.Edge edge, float fill, boolean fired, long now) {
        mGlowEdge = edge;
        mGlowFill = fill;
        mGlowFired = fired;
        mGlowSinceMs = now;
    }

    /**
     * The edge the dwell fills, along what the person sees and clear of the bars: its border glow and
     * chevron row, the accent, full as the view moves. The glow of an edge left goes out; one that
     * fired swells as it goes.
     */
    private void drawEdgeDwell(@NonNull Canvas canvas, int accent) {
        long now = SystemClock.uptimeMillis();
        if (mGlowEdge != NavigationEdgePan.Edge.NONE) {
            float left = 1f - (now - mGlowSinceMs) / (float) NAVIGATION_GLOW_OUT_MS;
            if (left <= 0f) {
                mGlowEdge = NavigationEdgePan.Edge.NONE;
            } else {
                float seen = Math.min(1f, mGlowFill / NAVIGATION_GLOW_IN);
                drawEdgeGlow(canvas, mGlowEdge, mGlowFill, left * seen, mGlowFired ? 1f + 0.8f * left : 1f, false, accent);
                postInvalidateOnAnimation();
            }
        }
        NavigationEdgePan.Edge edge = mEdgePan.edge();
        if (edge == NavigationEdgePan.Edge.NONE || mCarrySlide != null) return;
        float fill = mEdgePan.fill(now);
        drawEdgeGlow(canvas, edge, fill, Math.min(1f, fill / NAVIGATION_GLOW_IN), 1f, true, accent);
    }

    private void drawEdgeGlow(@NonNull Canvas canvas, @NonNull NavigationEdgePan.Edge edge, float fill, float alpha,
                              float widen, boolean row, int accent) {
        if (fill <= 0f || alpha <= 0f) return;
        boolean sideways = edge == NavigationEdgePan.Edge.LEFT || edge == NavigationEdgePan.Edge.RIGHT;
        BorderDrag.Border side = edge == NavigationEdgePan.Edge.LEFT ? BorderDrag.Border.LEFT
            : edge == NavigationEdgePan.Edge.RIGHT ? BorderDrag.Border.RIGHT
            : edge == NavigationEdgePan.Edge.TOP ? BorderDrag.Border.TOP : BorderDrag.Border.BOTTOM;
        float inset = NAVIGATION_GLOW_INSET_DP * mDensity;
        mGlowRect.set(clearLeft() + inset, visibleTop() + inset, clearRight() - inset, visibleBottom() - inset);
        if (mGlowRect.width() <= 0f || mGlowRect.height() <= 0f) return;
        float finger = sideways ? mCarryY : mCarryX;
        mGlow.draw(canvas, mGlowRect, PaneLook.cornerPx(mLook.cornerDp(), mDensity, Math.round(mGlowRect.width()),
            Math.round(mGlowRect.height())), side, finger, fill, alpha, widen, mDensity, accent);
        if (!row) return;
        float half = EdgeChevrons.ROW_PITCH_DP * mDensity * (EdgeChevrons.ROW_COUNT - 1) / 2f;
        float middle = sideways ? mGlowRect.centerY() : mGlowRect.centerX();
        float lo = (sideways ? mGlowRect.top : mGlowRect.left) + half;
        float hi = (sideways ? mGlowRect.bottom : mGlowRect.right) - half;
        float centre = EdgeChevrons.rowCentre(middle, finger, EdgeChevrons.ROW_AVOID_DP * mDensity,
            lo, Math.max(lo, hi));
        float at = edge == NavigationEdgePan.Edge.LEFT ? mGlowRect.left
            : edge == NavigationEdgePan.Edge.RIGHT ? mGlowRect.right
            : edge == NavigationEdgePan.Edge.TOP ? mGlowRect.top : mGlowRect.bottom;
        mGlyph.drawRow(canvas, side, at, centre, finger < centre, fill, mDensity, accent);
    }

    /** The mode's look while a pane is carried: the edge dwell, the landing frame, and the pane's pill at the finger. */
    private void drawNavigation(@NonNull Canvas canvas) {
        // The mode shows on the panes themselves (dimmed, a white rim each: PaneFrame), over
        // the wallpaper, as the prototype has it; no scrim over the screen and no frame round it.
        if (mCarried == NavigationDrop.NO_PANE) {
            if (mLanding.drawing()) drawLanding(canvas);
            return;
        }
        int accent = BorderGrabber.accent(getContext());
        drawEdgeDwell(canvas, accent);
        drawLanding(canvas);
        // The pane's pill rides the finger.
        pillRect(mNavRect);
        float round = mNavRect.height() / 2f;
        mNavPaint.setStyle(Paint.Style.FILL);
        mNavPaint.setColor(accent);
        canvas.drawRoundRect(mNavRect, round, round, mNavPaint);
    }

    /** The landing frame, in the accent the panes' rims use, corners from the panes' look. */
    private void drawLanding(@NonNull Canvas canvas) {
        mLanding.draw(canvas, BorderGrabber.accent(getContext()), mLook.cornerDp(), mDensity, RIM_DP * mDensity);
    }

    /** The carried pane's pill at the finger, in this view, into {@code out}: the titlebar's pill, never under a bar. */
    private void pillRect(@NonNull RectF out) {
        float w = TitleBar.PILL_WIDTH_DP * mDensity;
        float h = TitleBar.PILL_HEIGHT_DP * mDensity;
        float air = NAVIGATION_PILL_AIR_DP * mDensity;
        float x = Math.max(clearLeft() + w / 2f + air, Math.min(clearRight() - w / 2f - air, mCarryX));
        float y = Math.max(visibleTop() + h / 2f + air, Math.min(visibleBottom() - h / 2f - air, mCarryY));
        out.set(x - w / 2f, y - h / 2f, x + w / 2f, y + h / 2f);
    }

    /** {@link #pillRect(RectF)} as {left, top, right, bottom}, kept past the carry's end for the release. */
    @NonNull
    private float[] pillRect() {
        pillRect(mNavRect);
        return new float[] {mNavRect.left, mNavRect.top, mNavRect.right, mNavRect.bottom};
    }

    /** Where page {@code level}'s strip origin stands in this view, into {@code out}; false when the page is not shown. */
    private boolean stripOrigin(int level, @NonNull float[] out) {
        Page page = pageOn(level);
        if (page == null || page.getVisibility() != VISIBLE) return false;
        Rect room = roomOf(page);
        out[0] = page.getTranslationX() + room.left - scrollOf(level, page);
        out[1] = page.getTranslationY() + room.top;
        return true;
    }

    /**
     * The frame on page {@code level} that shows pane {@code id}: its own, or for a tab not shown
     * its group's (picked up without being selected, it has no frame of its own); null for none.
     */
    @Nullable
    private PaneFrame slotFrame(int level, long id) {
        Page page = pageOn(level);
        if (page == null) return null;
        PaneFrame own = page.mFrames.get(id);
        if (own != null) return own;
        for (PaneFrame frame : page.mFrames.values()) {
            if (frame.mTabBar != null && frame.mTabBar.holds(id)) return frame;
        }
        return null;
    }

    /**
     * What shows of pane {@code id}'s slot on page {@code level}, strip coordinates, into
     * {@code out}: its own frame's, or a tab's group's; false for none.
     */
    private boolean laidFrame(int level, long id, @NonNull float[] out) {
        Page page = pageOn(level);
        ScrollingLayoutPolicy.Layout layout = page == null ? null : layoutOf(page);
        if (layout == null) return false;
        long shown = id;
        if (!page.mFrames.containsKey(id)) {
            PaneFrame group = slotFrame(level, id);
            if (group != null) shown = group.mPaneId;
        }
        for (ScrollingLayoutPolicy.Placement p : layout.placements) {
            if (p.paneId != shown) continue;
            return page.shownPart(p, out);
        }
        return false;
    }

    /** The level of the page that shows pane {@code id} (its frame, or its group's), or -1. */
    private int levelHolding(long id) {
        for (Page page : mPages) if (page.mLevel != GONE_LEVEL && slotFrame(page.mLevel, id) != null) return page.mLevel;
        return -1;
    }

    /** The carried pane's own slot in this view, {left, top, right, bottom}; null when no page shows it. */
    @Nullable
    private float[] homeRect(long id) {
        int level = levelHolding(id);
        if (level < 0 || !laidFrame(level, id, mLandingRect) || !stripOrigin(level, mLandingOrigin)) return null;
        return new float[] {mLandingRect[0] + mLandingOrigin[0], mLandingRect[1] + mLandingOrigin[1],
            mLandingRect[2] + mLandingOrigin[0], mLandingRect[3] + mLandingOrigin[1]};
    }

    /**
     * The frame goes to {@code landing}: the pane's frame there and the new frames of the panes
     * that give way; a tab join shows the tab's shape in the target's tab row, which parts for it,
     * and an outline round the target. Home, the pane's own slot. Drawn on the landing
     * Workspace's page as it stands before the drop ({@link LandingPlan.Landing#page}).
     */
    private void showLanding(@NonNull LandingPlan.Landing landing) {
        boolean reduced = mMotionKind == StackMotion.Kind.FADE;
        LandingPlan.Frame frame = landing.frame;
        if (landing.home || frame == null) {
            showLandingRow(null, landing);
            int level = levelHolding(mCarried);
            if (level < 0 || !laidFrame(level, mCarried, mLandingRect)) {
                mLanding.clear();
                return;
            }
            mLanding.show(level, mLandingRect, null, new long[0], new float[0], reduced);
            return;
        }
        mLandingRect[0] = frame.left;
        mLandingRect[1] = frame.top;
        mLandingRect[2] = frame.right;
        mLandingRect[3] = frame.bottom;
        float[] outline = null;
        PaneFrame row = null;
        if (landing.isTab()) {
            outline = mLandingRect.clone();
            row = tabTarget(landing.page);
            if (row != null && row.mTabBar != null && showLandingRow(row, landing)
                && row.mTabBar.tabShape(mTabShape)) {
                // The tab row is the target's, standing where the group's tile is after the drop.
                mLandingRect[0] = frame.left + mTabShape.left;
                mLandingRect[1] = frame.top + mTabShape.top;
                mLandingRect[2] = frame.left + mTabShape.right;
                mLandingRect[3] = frame.top + mTabShape.bottom;
            }
        }
        if (!landing.isTab() || row == null) showLandingRow(null, landing);
        int n = landing.giving.size();
        long[] ids = new long[n];
        float[] rects = new float[n * 4];
        for (int i = 0; i < n; i++) {
            LandingPlan.Frame g = landing.giving.get(i);
            ids[i] = g.id;
            rects[i * 4] = g.left;
            rects[i * 4 + 1] = g.top;
            rects[i * 4 + 2] = g.right;
            rects[i * 4 + 3] = g.bottom;
        }
        mLanding.show(landing.page, mLandingRect, outline, ids, rects, reduced);
    }

    /** The tab row parted for the landing tab ({@link TilingTabStrip#setLanding}), if any. */
    @Nullable private PaneFrame mLandingRow;

    /**
     * Parts {@code row}'s tabs for {@code landing}'s tab, putting back any other row that parted
     * before; null puts every row back. True when {@code row} makes room.
     */
    private boolean showLandingRow(@Nullable PaneFrame row, @NonNull LandingPlan.Landing landing) {
        PaneFrame before = mLandingRow;
        if (before != null && before != row && before.mTabBar != null && before.mTabBar.clearLanding()) {
            before.invalidate();
        }
        mLandingRow = row;
        if (row == null || row.mTabBar == null) return false;
        if (row.mTabBar.setLanding(landing.tabIndex, landing.tabSpan, landing.tabCount, landing.tabSelected,
            mCarryWhole ? NavigationDrop.NO_PANE : mCarried)) {
            row.invalidate();
        }
        return true;
    }

    /** The frame on page {@code level} wearing the tab row a tab join goes into: the drop's target's. */
    @Nullable
    private PaneFrame tabTarget(int level) {
        NavigationDrop.Drop drop = mLandingDrop;
        return drop == null ? null : slotFrame(level, drop.targetId);
    }

    /** Whether panes slide to a new place: not with reduced motion, nor with Animation speed Off. */
    private boolean panesSlide() {
        return mMotionKind != StackMotion.Kind.FADE && StackMotion.moveMs(getContext()) > 0L;
    }

    /**
     * A drop let go on {@code landing}: the page it lands on is armed to slide its frames there
     * from where they stand, the carried pane's from the pill at the finger, and the page it left
     * ({@code source}, -1 for none) to slide the panes that close its slot. Nothing slides with
     * reduced motion, or on a page showing a full-screen pane (it stands alone over the row).
     */
    private void armSlides(@NonNull LandingPlan.Landing landing, long carried, int source) {
        finishSlides();
        if (landing.home || !panesSlide()) return;
        mSlidePage = pageOn(landing.page);
        armSlide(landing.page, carried);
        if (source >= 0 && source != landing.page) armSlide(source, carried);
    }

    /**
     * The panes of the window on page {@code level} take new places in the render that follows
     * ({@link PageShown#movesFrom}): its frames move there as one motion, {@code opened} (a new
     * pane; {@link TilingStack#NO_PANE} for none) opening beside the pane it was split off. Not with
     * reduced motion, nor while a drop slides. {@code floating}: the Float that goes full screen or back,
     * {@link TilingStack#NO_PANE} for a tile.
     */
    void armSplitSlide(int level, long opened, boolean full,
                       @Nullable Map<Long, ScrollingLayoutPolicy.Placement> covered, long floating) {
        if (!panesSlide()) return;
        Page page = pageOn(level);
        if (page == null || page.mPicture.fullScreen() && !full || !page.isShown()) return;
        Map<PaneFrame, PaneStand> from = null;
        List<PaneFrame> leaving = new ArrayList<>();
        // Picked in the palette, whose keyboard goes as it runs: full screen takes the panes further than the keyboard.
        LandingSlide ride = full && mSlides.size() == 1 && mSlides.get(0).undrawnRide() ? mSlides.get(0) : null;
        if (ride != null) {
            if (ride.page != page) return;
        } else if (!mSlides.isEmpty()) {
            // A split slide on this page turned back mid-way (the switch flipped again): the next
            // goes on from where its frames stand. Any other slide running keeps this one off.
            for (LandingSlide slide : mSlides) {
                if (!slide.split() || slide.page != page || slide.recording()) return;
            }
            from = new HashMap<>();
            for (LandingSlide slide : mSlides) {
                slide.boxesNow(from);
                slide.interrupt(leaving);
            }
            mSlides.clear();
            // Every frame stands at its place for this render, before the keyboard's covers go on;
            // the next slide boxes again, from where they stood, the frames it moves.
            for (PaneFrame frame : from.keySet()) {
                frame.clearDragBox();
                frame.restContent();
            }
        }
        LandingSlide next = new LandingSlide(page, opened, mSlideHost, true, from);
        if (covered != null) next.uncovers(covered);
        for (PaneFrame frame : leaving) next.leave(frame);
        if (full) next.turnsFull();
        next.floats(floating);
        mSlides.add(next);
        if (ride == null) return;
        // Every pane laid out where it stood, for the next slide to take from there; that one runs already
        // for whoever waits for the last to end.
        ride.handOver();
        mOffFloor = page;
        invalidate();
    }

    /** The page the keyboard's move does not cut: its pane goes full screen under it. Until the keyboard lands. */
    @Nullable private Page mOffFloor;

    /**
     * Shell pane {@code id} of page {@code level} switches off and then closes: its frame stays black for
     * as long as it is seen without its terminal ({@link PaneFrame#drawOffScreen}). True when a pane beside
     * it in its window takes its room in one slide ({@link #armSplitSlide}), its frame going with it and
     * carrying the line it is down to; the others play to the end where they stand.
     */
    boolean carriesOffLine(int level, long id) {
        Page page = pageOn(level);
        PaneFrame frame = page == null ? null : page.mFrames.get(id);
        if (frame == null) return false;
        frame.mSwitchedOff = true;
        if (page.mPicture.fullScreen() || !page.isShown() || !panesSlide() || !page.sharesWindow(id)) return false;
        frame.mOffLine = 1f;
        return true;
    }

    /** Whether panes slide to new places now: a split's, a close's or a drop's motion, not the keyboard's. */
    boolean panesSliding() {
        for (int i = 0; i < mSlides.size(); i++) {
            if (!mSlides.get(i).ended() && !mSlides.get(i).rides()) return true;
        }
        return false;
    }

    /** The frames of panes off their page that are still sliding out of sight, into {@code out}. */
    void leavingFrames(@NonNull List<PaneFrame> out) {
        for (LandingSlide slide : mSlides) if (!slide.ended()) out.addAll(slide.leaving());
    }

    /** Told when a frame held by a slide has taken its new look (bare or framed). */
    @Nullable private java.util.function.ObjLongConsumer<PaneFrame> mLookLanded;

    /** {@code landed} hears each frame (and its pane) that took its new look at the end of the motion. */
    void setLookLanded(@Nullable java.util.function.ObjLongConsumer<PaneFrame> landed) {
        mLookLanded = landed;
    }

    /** Told the level of a page whose strip moved: a swipe, its settle, a focus's scroll. */
    @Nullable private java.util.function.IntConsumer mStripMoved;

    void setStripMoved(@Nullable java.util.function.IntConsumer moved) {
        mStripMoved = moved;
    }

    /**
     * The keyboard begins to move over page {@code level}: its frames ride the move from where they
     * stand, on their way in a slide too, to where the renders from now on place them
     * ({@link #rideKeyboard}). Not with reduced motion, nor under a full-screen pane.
     */
    void armKeyboardRide(int level) {
        Page page = pageOn(level);
        boolean rides = mMotionKind != StackMotion.Kind.FADE && page != null && !page.mPicture.fullScreen() && page.isShown();
        LandingSlide before = rides ? slideOn(page) : null;
        if (before != null && !before.givesToRide()) before = null;
        Map<PaneFrame, PaneStand> from = before == null ? null : new HashMap<>();
        List<PaneFrame> leaving = before == null ? Collections.emptyList() : before.giveTo(from);
        float[] handles = before == null ? null : page.handlesNow();
        finishSlides();
        if (!rides) return;
        LandingSlide ride = LandingSlide.ride(page, mSlideHost, from);
        mSlides.add(ride);
        if (before != null) {
            ride.goOnFrom(before, leaving);
            page.rideHandles(ride, handles);
        }
        syncRideClip();
    }

    /**
     * This view ends above the keyboard's landed top from the move's first frame, while the panes
     * are still on their way there: as they ride, a page is cut at the keyboard's top as drawn
     * ({@link #setKeyboardMoveTop}), not at this view's bottom.
     */
    private void syncRideClip() {
        boolean riding = false;
        for (Page page : mPages) {
            LandingSlide slide = slideOn(page);
            // Back from full screen this view gives the Dock its room at once, and the pane is still on its way.
            page.mComesBack = slide != null && slide.keepsHeight();
            boolean rides = page.mComesBack || slide != null && slide.rides();
            page.setRiding(rides);
            riding |= rides;
        }
        if (getClipChildren() == riding) setClipChildren(!riding);
    }

    /** The keyboard has gone {@code share}, 0 to 1, of the way its move takes: the frames as far along theirs. */
    void rideKeyboard(float share) {
        for (int i = 0; i < mSlides.size(); i++) {
            if (mSlides.get(i).rides()) mSlides.get(i).rideTo(share);
        }
    }

    /** The keyboard's move landed: where it was going ({@code there}), or back where it came from. */
    void endKeyboardRide(boolean there) {
        for (LandingSlide slide : new ArrayList<>(mSlides)) {
            if (!slide.rides()) continue;
            if (there) slide.finish();
            else slide.turnBack();
        }
    }

    /** The armed split slides run: the render that placed their frames is done. */
    void startSplitSlides() {
        for (LandingSlide slide : new ArrayList<>(mSlides)) {
            // A drop's slide is started by the drop, with its pill.
            if (slide.split() && slide.recording()) slide.start(null);
        }
        syncRideClip();
    }

    private void armSlide(int level, long carried) {
        Page page = pageOn(level);
        if (page == null || page.mPicture.fullScreen()) return;
        mSlides.add(new LandingSlide(page, carried, mSlideHost));
    }

    /**
     * The drop and the mode's exit have rendered: the armed slides run, the carried pane's from
     * {@code pill} (view coordinates), put on its page's strip as it stands now.
     */
    private void startSlides(@NonNull float[] pill) {
        if (mSlides.isEmpty()) return;
        float[] strip = null;
        if (mSlidePage != null && stripOrigin(mSlidePage.mLevel, mLandingOrigin)) {
            strip = new float[] {pill[0] - mLandingOrigin[0], pill[1] - mLandingOrigin[1],
                pill[2] - mLandingOrigin[0], pill[3] - mLandingOrigin[1]};
        }
        for (LandingSlide slide : new ArrayList<>(mSlides)) {
            if (slide.recording()) slide.start(slide.page == mSlidePage ? strip : null);
        }
    }

    /** Ends every running slide at once, its frames laid out where they were going. */
    private void finishSlides() {
        for (LandingSlide slide : new ArrayList<>(mSlides)) slide.finish();
        mSlides.clear();
        syncRideClip();
    }

    /** The slide on {@code page} that has not ended, or null. */
    @Nullable
    private LandingSlide slideOn(@NonNull Page page) {
        for (int i = 0; i < mSlides.size(); i++) {
            LandingSlide slide = mSlides.get(i);
            if (slide.page == page && !slide.ended()) return slide;
        }
        return null;
    }

    @NonNull private final LandingSlide.Host mSlideHost = slide -> {
        mSlides.remove(slide);
        syncRideClip();
        // The terminals size once, after the last slide has laid its frames out.
        Runnable after = mAfterSlides;
        if (mSlides.isEmpty() && after != null) {
            mAfterSlides = null;
            removeCallbacks(after);
            post(after);
        }
    };

    /**
     * Posts {@code r}, which reads the panes' laid-out sizes: after the running drop slides have
     * laid them out, else on the next message. A repeat replaces the one waiting.
     */
    void postWhenSettled(@NonNull Runnable r) {
        removeCallbacks(r);
        if (!mSlides.isEmpty()) mAfterSlides = r;
        else AtOnce.post(this, r);
    }

    /** The pane un-fading where it stood after a carry let go with nowhere to land, or none. */
    private long mUnfading = NavigationDrop.NO_PANE;

    /** Nothing landed: the pill flies from the finger ({@code pill}) to the pane's own slot ({@code home}) and the pane un-fades. */
    private void flyHome(long carried, @NonNull float[] pill, @Nullable float[] home) {
        PaneFrame frame = frameOf(carried);
        long duration = StackMotion.durationMs(getContext(), mMotionKind);
        if (frame != null) {
            // A render while it un-fades (the mode's exit) leaves the fade running.
            mUnfading = carried;
            frame.setAlpha(carriedAlpha());
            frame.animate().alpha(1f).setDuration(duration).withEndAction(() -> {
                if (mUnfading == carried) mUnfading = NavigationDrop.NO_PANE;
                frame.haloMoved();
            }).start();
        }
        if (home != null) mLanding.flyHome(pill, home, mMotionKind == StackMotion.Kind.FADE);
    }

    // ---- a Workspace's page ----------------------------------------------------------------------

    /** One Workspace: its viewport, the strip of pane frames in it, or the empty Workspace's button; its Floats over them. */
    /** Live blur records what is beneath a glass through this view (glass on glass). */
    @Override
    public void drawChildForBackdrop(@NonNull Canvas canvas, @NonNull View child) {
        drawChild(canvas, child, getDrawingTime());
    }

    // ---- the slide floor ---------------------------------------------------------------------

    /** Whether the keyboard takes room now ({@code KeyboardRoom#takesRoom}): the floor stands. */
    private boolean mKeyboardTakesRoom;
    /** The keyboard's top while it moves, in this view's coordinates; NaN at rest. */
    private float mKeyboardMoveTopPx = Float.NaN;
    /** From where the Dock covers its whole width on this frame, in this view's coordinates; NaN before it is known. */
    private float mDockCoverPx = Float.NaN;

    /**
     * The Dock covers its whole width from {@code coverPx} of this view on this frame: between Home
     * and Workspace 1 the pages reach that line ({@link SlideFloor#reachPx}). Per frame of a slide:
     * translations and the floor's clip only, never a layout.
     */
    void setDockCover(float coverPx) {
        if (Float.compare(coverPx, mDockCoverPx) == 0) return;
        float before = reachPx();
        mDockCoverPx = coverPx;
        if (reachPx() == before) return;
        for (Page page : mPages) placePage(page);
        placePinned();
        invalidate();
    }

    /** {@link #setDockCover}'s last word; NaN before the first. */
    float dockCoverPx() {
        return mDockCoverPx;
    }

    /** How far a place reaches now ({@link SlideFloor#reachPx}). */
    private float reachPx() {
        return SlideFloor.reachPx(mPosition, getHeight(), mDockCoverPx);
    }

    /** How far one place is from the next on the way {@code from} one position {@code to} another. */
    private float reachPx(float from, float to) {
        return SlideFloor.reachPx(Math.min(from, to), getHeight(), mDockCoverPx);
    }

    /** The keyboard takes room ({@code up}) or not: the pages' floor stands or comes off. */
    void setKeyboardTakesRoom(boolean up) {
        if (mKeyboardTakesRoom == up) return;
        mKeyboardTakesRoom = up;
        invalidate();
    }

    /**
     * While the keyboard moves (#490) nothing of any page shows below its top, {@code topPx} in
     * this view's coordinates: a clip, drawn only. NaN (the move landed) takes it back to the rest's floor.
     */
    void setKeyboardMoveTop(float topPx) {
        if (Float.isNaN(topPx)) mOffFloor = null;
        if (Float.compare(topPx, mKeyboardMoveTopPx) == 0) return;
        mKeyboardMoveTopPx = topPx;
        invalidate();
    }

    /** Where page {@code level}'s panes are cut at the left now, px from this view's left. */
    @androidx.annotation.VisibleForTesting
    float cutLeftPx(int level) {
        Page page = pageAt(level);
        return page.mViewportClip.left + ((LayoutParams) page.mViewport.getLayoutParams()).leftMargin;
    }

    /** Where page {@code level}'s panes are cut now, px from this view's top. */
    float cutBelowPx(int level) {
        Page page = pageAt(level);
        float end = page.mViewportClip.bottom + ((LayoutParams) page.mViewport.getLayoutParams()).topMargin;
        if (getClipChildren()) end = Math.min(end, getHeight());
        float floor = floorPx(page, getHeight());
        return Float.isNaN(floor) ? end : Math.min(end, floor);
    }

    /**
     * Clips {@code canvas}, in this view's coordinates, at the floor {@code child} draws above
     * ({@link SlideFloor}): a page at the keyboard's or the lifted dock's top, which stays put while
     * the page's translation slides it; the pinned layer at the rest's floor only, as it rose over
     * the keyboard on its own. Nothing is clipped with the keyboard down. Recorded in this view's
     * display list, so a translation changing under it draws nothing again.
     */
    @Override
    public void clipChildForBackdrop(@NonNull Canvas canvas, @NonNull View child) {
        // What a glass records keeps the rest's floor: the Dock and the keyboard are the glass over
        // what lies below it, and their picture is not taken again as the Dock sinks.
        clipAtFloor(canvas, child, getHeight());
    }

    /** The floor {@code child} draws above, NaN for none. */
    private float floorPx(@NonNull View child, float reachPx) {
        if (child == mOffFloor || child instanceof Page && ((Page) child).mComesBack) return Float.NaN;
        return SlideFloor.bottomPx(mKeyboardTakesRoom, child == mPinnedHost ? Float.NaN : mKeyboardMoveTopPx,
            getHeight(), mInsetBottom, reachPx);
    }

    private void clipAtFloor(@NonNull Canvas canvas, @NonNull View child, float reachPx) {
        float floor = floorPx(child, reachPx);
        if (Float.isNaN(floor)) return;
        // Only the bottom is the floor: a page sliding out through the top or the sides is not cut.
        int w = getWidth();
        int h = getHeight();
        canvas.clipRect(-w, -h, 2 * w, floor);
    }

    @Override
    protected boolean drawChild(@NonNull Canvas canvas, @NonNull View child, long drawingTime) {
        int save = canvas.save();
        try {
            clipAtFloor(canvas, child, reachPx());
            return super.drawChild(canvas, child, drawingTime);
        } finally {
            canvas.restoreToCount(save);
        }
    }

    final class Page extends FrameLayout implements com.termux.app.chrome.LiveBackdrop.Container {
        @NonNull final Map<Long, PaneFrame> mFrames = new HashMap<>();
        /** What the page draws, whole, as the desktop last worked it out: the page keeps no part of it beside it. */
        @NonNull private PagePicture mPicture = PagePicture.NONE;
        @NonNull private final TilingTabStrip.Listener mTabListener = new TilingTabStrip.Listener() {
            @Override
            public void onTabPressed(long paneId) {
                mListener.onTabPressed(paneId);
            }

            @Override
            public void onTabHeld(long paneId, float rawX, float rawY) {
                carryFromTab(paneId, rawX, rawY, false);
            }

            @Override
            public void onCarryTouch(@NonNull MotionEvent ev) {
                forwardCarryTouch(ev);
            }

            @Nullable
            @Override
            public com.termux.app.touch.ScreenDrag screenDrag() {
                // The Workspace cursor's press points at the bar, as a mouse's does.
                return mPointerDispatching ? null : mListener.titleBarDrag();
            }

            @Override
            public void onGripHeld(long shownId, float rawX, float rawY) {
                carryFromTab(shownId, rawX, rawY, true);
            }

            @Override
            public void onButton(long shownId, @NonNull TilingTabStrip.Button button, @NonNull Rect anchor) {
                mListener.onPaneButton(shownId, button, anchor);
            }

            @Nullable
            @Override
            public Boolean swipesToProgram(long paneId) {
                return mListener.swipesToProgram(paneId);
            }

            @Override
            public void onTabMove(long paneId, int step) {
                mListener.onTabMove(paneId, step);
            }

            @Override
            public void onTabDetach(long paneId) {
                mListener.onTabDetach(paneId);
            }

            @Override
            public void onTabSlid(long paneId, long besideId, boolean before) {
                mListener.onTabSlid(paneId, besideId, before);
            }

            @NonNull
            @Override
            public List<PaneMove> paneMoves(long paneId) {
                return mListener.paneMoves(paneId);
            }

            @Override
            public boolean onPaneMove(long paneId, @NonNull PaneMove move) {
                return mListener.onPaneMove(paneId, move);
            }
        };
        @NonNull private final FrameLayout mViewport;
        /**
         * The focused pane's halo ({@link FocusHalo}) in a layer of its own behind the panes, standing and
         * scrolling as they do ({@link #syncHalo}): the viewport's cut, which keeps the next window out of
         * sight, would leave of it only bits in the round corners of a pane at the room's edge.
         */
        @NonNull private final FrameLayout mHaloViewport;
        @NonNull final View mHaloLayer;
        @NonNull private final Rect mHaloClip = new Rect();
        /** The panes' strip; it also draws the handles between them, so they move with it. */
        @NonNull final FrameLayout mStrip;
        /** The page's own Floats, over its tiles and its New terminal. */
        @NonNull private final FrameLayout mFloatHost;
        @NonNull final FloatLayer mFloats;
        @Nullable private TextView mNewTerminal;
        /** The Workspace this page shows ({@link #whoAt}), and the level that one stands at now. */
        long mWho;
        int mLevel;

        Page(@NonNull Context context, long who) {
            super(context);
            mWho = who;
            // The page moves through the places and its strip along the columns by translation
            // alone: a pane slab inside aims through both (GlassAnchor.place, its SlabAim).
            GlassAnchor.markCarrier(this);
            mViewport = new com.termux.app.chrome.LiveBackdropFrameLayout(context) {
                // A bare window reaches past the strip's bounds, to the room's edges, and Android gives
                // a child no touch outside its own: what lands there is handed to the strip.
                @Override
                public boolean onTouchEvent(MotionEvent ev) {
                    // Read once: a swipe moves the strip inside the call.
                    float x = mStrip.getX();
                    float y = mStrip.getY();
                    ev.offsetLocation(-x, -y);
                    boolean taken = mStrip.dispatchTouchEvent(ev);
                    ev.offsetLocation(x, y);
                    return taken;
                }

                @Override
                public boolean onGenericMotionEvent(MotionEvent ev) {
                    if (ev.getActionMasked() != MotionEvent.ACTION_SCROLL) return super.onGenericMotionEvent(ev);
                    float x = mStrip.getX();
                    float y = mStrip.getY();
                    ev.offsetLocation(-x, -y);
                    boolean taken = mStrip.dispatchGenericMotionEvent(ev);
                    ev.offsetLocation(x, y);
                    return taken;
                }
            };
            // The viewport clips its own drawing ({@link #layViewport}), to the room and the air a
            // pushed pane dissolves into, not the strip to the room: the page lets it reach that air.
            mViewport.setClipChildren(false);
            setClipChildren(false);
            mHaloViewport = new com.termux.app.chrome.LiveBackdropFrameLayout(context);
            mHaloViewport.setClipChildren(false);
            mHaloLayer = new View(context) {
                @Override
                protected void onDraw(@NonNull Canvas canvas) {
                    drawHaloRings(canvas, mStrip, FocusHalo.ringPx(mDensity), FocusHalo.reachPx(mDensity));
                }
            };
            mHaloViewport.addView(mHaloLayer, new LayoutParams(0, 0));
            addView(mHaloViewport, new LayoutParams(0, 0));
            mStrip = new Strip(context) {
                @Override
                protected void dispatchDraw(Canvas canvas) {
                    super.dispatchDraw(canvas);
                    drawHandles(canvas);
                }

                @Override
                public void setTranslationX(float x) {
                    if (x == getTranslationX()) return;
                    super.setTranslationX(x);
                    stripMoved();
                }
            };
            mViewport.addView(mStrip, new LayoutParams(0, 0));
            addView(mViewport, new LayoutParams(0, 0));
            mFloatHost = new com.termux.app.chrome.LiveBackdropFrameLayout(context);
            mFloatHost.setClipChildren(false);
            addView(mFloatHost, new LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT));
            mFloats = new FloatLayer(mFloatHost);
        }

        /** A strip of panes that scrolls by translation. */
        private class Strip extends com.termux.app.chrome.LiveBackdropFrameLayout {
            Strip(@NonNull Context context) {
                super(context);
                setClipChildren(false);
                GlassAnchor.markCarrier(this);
            }

            /** A lit pane's halo is drawn anew: it moved, or its light changed. */
            void haloMoved() {
                mHaloLayer.invalidate();
            }

            @Override
            protected void onLayout(boolean changed, int left, int top, int right, int bottom) {
                super.onLayout(changed, left, top, right, bottom);
                haloMoved();
            }

            @Override
            public void onViewRemoved(View child) {
                super.onViewRemoved(child);
                haloMoved();
            }
        }

        /** The strip over the Floats: its panes' halos are drawn in it, beneath them. */
        private class HaloStrip extends Strip {
            HaloStrip(@NonNull Context context) {
                super(context);
            }

            @Override
            void haloMoved() {
                invalidate();
            }

            @Override
            protected void dispatchDraw(Canvas canvas) {
                drawHalos(canvas, this);
                super.dispatchDraw(canvas);
            }
        }

        // ---- a Float in full screen ----

        /**
         * Where it stands: a viewport and a strip like the tiles', among the page's Floats at the place it has
         * there, so it never drops behind one it stood over. Null while no pane stands in it.
         */
        @Nullable private FrameLayout mOverViewport;
        @Nullable private FrameLayout mOverStrip;
        /** How much the other Floats show, 0 to 1. */
        private float mFloatsShown = 1f;

        float floatsShown() {
            return mFloatsShown;
        }

        /** Beside a Float in full screen no other shows. */
        float floatsAtRest() {
            return mPicture.fullScreen() && mPicture.floatPane != TilingStack.NO_PANE ? 0f : 1f;
        }

        /**
         * Shows {@code share} of the Floats beside the one that goes full screen or comes back, which looks as
         * much a Float still: its glass, its rim and its corner go over to a tile's with them.
         */
        void showFloats(float share) {
            mFloatsShown = share;
            mFloats.show(share);
            PaneFrame pane = mFrames.get(mPicture.floatPane);
            if (pane != null) pane.setAsFloat(share);
            showPinned();
        }

        /** The strip pane {@code paneId} stands in. */
        @NonNull
        private ViewGroup stripOf(long paneId) {
            if (paneId != mPicture.floatPane) return mStrip;
            if (mOverStrip == null) {
                mOverViewport = new com.termux.app.chrome.LiveBackdropFrameLayout(getContext());
                mOverViewport.setClipChildren(false);
                mOverStrip = new HaloStrip(getContext());
                mOverViewport.addView(mOverStrip, new LayoutParams(0, 0));
                FloatFrame floating = floatFrameOf(paneId);
                // Where its Float stands; {@link FloatLayer#stand} has the last word in this same render.
                mFloatHost.addView(mOverViewport, floating == null ? -1 : mFloatHost.indexOfChild(floating),
                    new LayoutParams(0, 0));
                syncOver();
            }
            return mOverStrip;
        }

        /** The halo's layer stands and scrolls as the tiles' does, cut where a halo at the room's edge ends. */
        private void syncHalo() {
            standAs(mHaloViewport, mViewport);
            standAs(mHaloLayer, mStrip);
            LayoutParams room = (LayoutParams) mViewport.getLayoutParams();
            int reach = (int) Math.ceil(FocusHalo.reachPx(mDensity));
            int left = -reach - mSideLeftPx;
            int right = room.width + reach + mSideRightPx;
            if (mHaloClip.left != left || mHaloClip.right != right || mHaloClip.bottom != room.height + reach) {
                mHaloClip.set(left, -reach, right, room.height + reach);
                mHaloViewport.setClipBounds(mHaloClip);
            }
            if (mHaloLayer.getTranslationX() != mStrip.getTranslationX()) mHaloLayer.setTranslationX(mStrip.getTranslationX());
        }

        /** The strip over the Floats stands, is cut and scrolls as the tiles' does, and so does the halo's layer. */
        private void syncOver() {
            syncHalo();
            if (mOverViewport == null || mOverStrip == null) return;
            standAs(mOverViewport, mViewport);
            standAs(mOverStrip, mStrip);
            mOverViewport.setClipBounds(mViewportClip);
            if (mOverStrip.getTranslationX() != mStrip.getTranslationX()) {
                mOverStrip.setTranslationX(mStrip.getTranslationX());
            }
        }

        private void standAs(@NonNull View view, @NonNull View other) {
            LayoutParams from = (LayoutParams) other.getLayoutParams();
            LayoutParams to = (LayoutParams) view.getLayoutParams();
            if (to.leftMargin == from.leftMargin && to.topMargin == from.topMargin && to.width == from.width
                && to.height == from.height) return;
            to.leftMargin = from.leftMargin;
            to.topMargin = from.topMargin;
            to.width = from.width;
            to.height = from.height;
            view.setLayoutParams(to);
        }

        /** Live blur records the page's tiles beneath its Floats through it. */
        @Override
        public void drawChildForBackdrop(@NonNull Canvas canvas, @NonNull View child) {
            drawChild(canvas, child, getDrawingTime());
        }

        /** Shows the page's own Floats ({@code floats}, in {@code room}), over its tiles. */
        void setFloats(@NonNull List<FloatSpec> floats, @NonNull FloatGeometry.Room room) {
            mFloats.set(floats, room, mOverViewport, mPicture.beneath);
            applyCrowd();
        }

        /** The panes the page holds: tiles and its own Floats. */
        int paneCount() {
            return mFrames.size() + mFloats.mFrames.size();
        }

        /** Tells each pane whether it shares the page: only a pane whose answer changed restyles. */
        private void applyCrowd() {
            boolean crowded = FocusRim.crowded(mFrames.size(), mFloats.mFrames.size(), mPinned.mFrames.size());
            for (PaneFrame frame : mFrames.values()) frame.setCrowded(crowded);
            for (FloatFrame floating : mFloats.mFrames.values()) floating.setCrowded(crowded);
            applyPinnedCrowd();
        }

        /** Where the panes stand: the room inside the page's air ({@link #setRoom}), in the page's coordinates. */
        /** Where the page's panes stand now: {left, top, width, height}, in the page's coordinates. */
        @NonNull
        int[] viewportBounds() {
            LayoutParams params = (LayoutParams) mViewport.getLayoutParams();
            return new int[] {params.leftMargin, params.topMargin, params.width, params.height};
        }

        /**
         * The page draws {@code picture} from now on, {@code live}'s panes with a frame each; {@code animate}:
         * the row runs to where it rests. A page that is on its way somewhere goes there with it ({@link LandingSlide}).
         */
        void show(@NonNull PagePicture picture, @NonNull Set<Long> live, boolean animate) {
            PagePicture before = mPicture;
            mPicture = picture;
            layViewport(before.fullScreen() || before.bareRoom() && !picture.bareRoom());
            layPanes(before.layout, live, animate);
            layCovers();
            endSwipeOfAnotherMode();
            layWindows();
        }

        /** What the page draws. */
        @NonNull
        PagePicture picture() {
            return mPicture;
        }

        /**
         * Lays the viewport over the room, the full room for a full-screen pane, or, while a
         * window of the page is bare, over the bare room, the screen's sides
         * included. The strip keeps its origin at the room's corner however the viewport stands, so
         * every pane's place and every touch read the same. A bare window that splits comes in from
         * the screen's edges, and a full-screen pane goes back into its place from them, so the
         * viewport narrows as that motion ends ({@link LandingSlide#holdRoom}). {@code wasWider}: it lay over a
         * wider room before.
         */
        void layViewport(boolean wasWider) {
            boolean fullScreen = mPicture.fullScreen();
            boolean bare = mPicture.bareRoom();
            boolean narrows = !fullScreen && (wasWider || mRoomHeld);
            LayoutParams params = (LayoutParams) mViewport.getLayoutParams();
            LandingSlide slide = slideOn(this);
            if (slide != null) {
                if (narrows && slide.holdRoom()) {
                    mRoomHeld = true;
                    placeStrip(params.leftMargin, params.topMargin, mRoomPx.left - params.leftMargin,
                        mRoomPx.top - params.topMargin);
                    return;
                }
                slide.roomTaken();
            }
            mRoomHeld = false;
            Rect room = fullScreen ? mFullRoomPx : bare ? mBareRoomPx : mRoomPx;
            int left = room.left;
            int top = room.top;
            int width = room.width();
            int height = room.height();
            int stripLeft = fullScreen ? 0 : mRoomPx.left - left;
            int stripTop = fullScreen ? 0 : mRoomPx.top - top;
            // The panes draw in the room; a pushed one goes on into the air round it. A
            // bare window reaches past the strip's own bounds, to the bare room's edges, and no further.
            int airTop = fullScreen || bare ? 0 : Math.min(mAirTopPx, top);
            int airBottom = fullScreen || bare ? 0 : mAirBottomPx;
            mViewportEnd = height + airBottom;
            mAired = !fullScreen && !bare;
            mViewportAirSide = mAired ? rowAir() : 0;
            mViewportWidth = width;
            clipViewport(-airTop);
            placeStrip(left, top, stripLeft, stripTop);
            if (params.leftMargin == left && params.topMargin == top && params.width == width
                && params.height == height) return;
            params.leftMargin = left;
            params.topMargin = top;
            params.width = width;
            params.height = height;
            mViewport.setLayoutParams(params);
            syncOver();
        }

        /** Whether the viewport keeps a room wider than the page's while a slide runs ({@link LandingSlide#holdRoom}). */
        private boolean mRoomHeld;
        /** How far the strip's corner has gone on the page since the panes were last placed, px. */
        private int mCornerMovedX;
        private int mCornerMovedY;

        /** The strip's corner in the viewport, which stands at ({@code viewportLeft}, {@code viewportTop}). */
        private void placeStrip(int viewportLeft, int viewportTop, int left, int top) {
            LayoutParams viewport = (LayoutParams) mViewport.getLayoutParams();
            LayoutParams strip = (LayoutParams) mStrip.getLayoutParams();
            mCornerMovedX += viewportLeft + left - viewport.leftMargin - strip.leftMargin;
            mCornerMovedY += viewportTop + top - viewport.topMargin - strip.topMargin;
            if (strip.leftMargin == left && strip.topMargin == top) return;
            strip.leftMargin = left;
            strip.topMargin = top;
            mStrip.setLayoutParams(strip);
            syncOver();
        }

        /** The viewport's clip: the room, with the air round it ({@link #mAirTopPx}). */
        @NonNull private final Rect mViewportClip = new Rect(0, 0, -1, -1);
        /** Where the viewport's drawing ends at rest, in its coordinates. */
        private int mViewportEnd;
        /** The viewport's width as last set, px: the room's. */
        private int mViewportWidth;
        /** The air the viewport draws in at each side, px. */
        private int mViewportAirSide;
        /** Whether it has air at all: a full-screen or bare pane fills the screen. */
        private boolean mAired;

        /** The air at the row's two ends: out to the view's sides, but where a window out of sight stands beside. */
        private int rowAir() {
            return mPicture.windows().size() <= mWindowsShown ? mAirSidePx : mAirBetweenPx;
        }

        /** The air of a window at its side at {@code x} in the strip. */
        private int airAt(float x) {
            return mPicture.endsRow(x) ? rowAir() : mAirBetweenPx;
        }

        /** Its pane comes back from full screen, to the Dock on its way up: past the floor the keyboard has put. */
        private boolean mComesBack;
        /** The panes ride the keyboard: on their way up they still reach below the room they go to. */
        private boolean mRiding;

        /** How far left of the page its pane still shows as it comes back from full screen beside a Dock at the left, px. */
        private int mLeftOverPx;

        /** The view went {@code px} to the right on the screen under {@code slide}. */
        private void viewMoved(@NonNull LandingSlide slide, int px) {
            slide.viewMoved(px);
            if (!mComesBack) return;
            mLeftOverPx = Math.max(0, mLeftOverPx + px);
            clipViewport(mViewportClip.top);
        }

        /** See {@link #syncRideClip}: riding, the viewport ends no higher than it did. */
        private void setRiding(boolean riding) {
            if (mRiding == riding) return;
            mRiding = riding;
            mLeftOverPx = 0;
            clipViewport(mViewportClip.top);
        }

        private void clipViewport(int top) {
            int end = mRiding ? Math.max(mViewportClip.bottom, mViewportEnd) : mViewportEnd;
            // The frames go on under a camera at a side, in a page with a bare window too.
            int left = -Math.max(mLeftOverPx, mViewportAirSide + mSideLeftPx);
            int right = mViewportWidth + mViewportAirSide + mSideRightPx;
            if (mViewportClip.left == left && mViewportClip.top == top && mViewportClip.right == right
                && mViewportClip.bottom == end) return;
            mViewportClip.set(left, top, right, end);
            mViewport.setClipBounds(mViewportClip);
            syncOver();
        }

        /**
         * Bares {@code bare}'s panes ({@link PaneFrame#setBare}), reaching {@code reachPx} under the
         * top row and, folded, {@code belowPx} under the capsules, those behind the one in front too:
         * no pane changes size as its turn comes. {@code line} is where a title line stands over a
         * bare pane, null for none; {@code clears} is what each pane under the camera keeps clear, bare or framed.
         */
        void setBare(@NonNull Set<Long> bare, int reachPx, int belowPx, boolean history,
                     @Nullable BareLine line, @NonNull Map<Long, TopClear> clears) {
            LandingSlide slide = slideOn(this);
            for (Map.Entry<Long, PaneFrame> e : mFrames.entrySet()) {
                PaneFrame frame = e.getValue();
                boolean wears = bare.contains(e.getKey());
                // A frame turning bare or framed, or with other room to keep clear of the camera, as it
                // slides keeps its look until it lands.
                long pane = e.getKey();
                frame.landsBare(wears);
                TopClear clear = clears.get(pane);
                if (slide != null && (slide.full() || frame.looksOtherwise(wears, clear))
                    && slide.holdBare(frame, new LandingSlide.EndLook() {
                        @Override public void wear() {
                            frame.setBare(wears, reachPx, belowPx, history, line, clear);
                            java.util.function.ObjLongConsumer<PaneFrame> landed = mLookLanded;
                            if (landed != null) landed.accept(frame, pane);
                        }

                        @Override public void textAt(int width, int height, @NonNull float[] out) {
                            frame.textAt(width, height, wears, wears ? Math.max(0, belowPx) : 0,
                                frame.textTopAs(frame.barStays(), wears, reachPx, line, clear), frame.barStays(), out);
                        }

                        @Override public boolean bare() {
                            return wears;
                        }

                        @Override public void roomIn(@NonNull float[] out) {
                            frame.roomIn(wears, belowPx, wears && line != null && !line.atBottom,
                                frame.textTopAs(frame.barStays(), wears, reachPx, line, clear), out);
                        }

                        @Override public boolean lined() {
                            return wears && line != null;
                        }

                        @Override public boolean history() {
                            return frame.showsHistory(wears, history, reachPx, clear);
                        }

                        @Override public void takeBar() {
                            frame.takeBarAlong(wears ? line : null, clear);
                        }
                    })) {
                    slide.takeBar(frame);
                    continue;
                }
                frame.setBare(wears, reachPx, belowPx, history, line, clear);
            }
        }

        @Nullable
        PaneFrame frameOf(long paneId) {
            return mFrames.get(paneId);
        }

        /** Whether it shows pane {@code paneId}, as a tile or as a Float. */
        boolean holds(long paneId) {
            return mFrames.containsKey(paneId) || mFloats.mFrames.containsKey(paneId);
        }

        /** The page's panes that wear a title line now, or whose bar is on its way to it or from it, in no order. */
        void linedFrames(@NonNull List<PaneFrame> out) {
            for (PaneFrame frame : mFrames.values()) {
                if (frame.lineShare() >= 0f && !frame.hiddenByCover()) out.add(frame);
            }
        }

        /** Whether a pane's bar is on its way to the title line or from it. */
        boolean barOnItsWay() {
            for (PaneFrame frame : mFrames.values()) if (frame.barOnItsWay()) return true;
            return false;
        }

        /** A pane's bar went on along its way to the title line or from it: the line shows as much. */
        void barMoved() {
            stripMoved();
        }

        /**
         * Gives each pane what it wears on its top border: a tab group's shown pane its tab
         * bar, a single pane its pane pill ({@code strips}, named by {@code tabs}; a pane in
         * {@code maximised} wears Maximize as Restore). The frame draws it over its own top edge,
         * so it takes no rows. A frame no strip names (full screen) shows none. At rest nothing is
         * rebuilt.
         */
        void setTabStrips(@NonNull List<ScrollingColumns.TabStrip> strips,
                          @NonNull Map<Long, TilingTabStrip.Tab> tabs, @NonNull Set<Long> maximised) {
            if (strips.isEmpty() && !mHasTabBars) return;
            LandingSlide slide = slideOn(this);
            boolean full = slide != null && slide.full();
            mTabBarScratch.clear();
            for (ScrollingColumns.TabStrip strip : strips) {
                PaneFrame frame = mFrames.get(strip.shown);
                if (frame == null) continue;
                List<TilingTabStrip.Tab> line = new ArrayList<>();
                for (long id : strip.panes) {
                    TilingTabStrip.Tab tab = tabs.get(id);
                    if (tab != null) line.add(tab);
                }
                boolean turns = full && slide.holds(frame) && !slide.opens(frame) && !line.isEmpty();
                if (turns) frame.turnBar(true);
                frame.setTabBar(line, strip.shown, maximised.contains(strip.shown), mTabListener);
                // Back from full screen it had no bar to take along as its look was held.
                if (turns) slide.takeBar(frame);
                mTabBarScratch.add(strip.shown);
            }
            for (Map.Entry<Long, PaneFrame> e : mFrames.entrySet()) {
                if (mTabBarScratch.contains(e.getKey())) continue;
                if (full && slide.holds(e.getValue())) e.getValue().turnBar(false);
                else e.getValue().setTabBar(null, 0L, false, mTabListener);
            }
            mHasTabBars = !mTabBarScratch.isEmpty();
        }

        /**
         * The edges between the panes where they show: {@link PagePicture#edges} with the keyboard down, shortened
         * with the panes above it, which a ride does as it goes. Their touch strips and handles.
         */
        @NonNull List<Windows.Edge> mShownEdges = java.util.Collections.emptyList();
        private boolean mHandlesShown = true;

        /** The window {@code clip} lies in: windows stand side by side, so its left edge says which. */
        @Nullable
        Windows.Box windowHolding(@NonNull List<Windows.Box> boxes, @NonNull Windows.Box clip) {
            for (int i = 0; i < boxes.size(); i++) {
                Windows.Box box = boxes.get(i);
                if (clip.left >= box.left - PushedEdge.EPS && clip.left < box.right) return box;
            }
            return null;
        }

        /**
         * What cuts a pane that may show in {@code clip} of its window among {@code boxes}, as
         * {@link PaneFrame#setSlideBox} takes it: the air past the window's edges alone.
         */
        @NonNull
        float[] cutOf(@NonNull Windows.Box clip, @Nullable Windows.Box window) {
            Windows.Box of = window == null ? clip : window;
            return new float[] {clip.left, clip.top, clip.right, clip.bottom,
                clip.left <= of.left + PushedEdge.EPS ? airAt(of.left) : 0, clip.top <= of.top + PushedEdge.EPS ? mAirTopPx : 0,
                clip.right >= of.right - PushedEdge.EPS ? airAt(of.right) : 0,
                clip.bottom >= of.bottom - PushedEdge.EPS ? mAirBottomPx : 0};
        }

        /** Whether {@code a} and {@code b} are the same gaps, wherever they stand. */
        private boolean sameGaps(@NonNull List<Windows.Edge> a, @NonNull List<Windows.Edge> b) {
            if (a.size() != b.size()) return false;
            for (int i = 0; i < a.size(); i++) if (!a.get(i).sameGap(b.get(i))) return false;
            return true;
        }

        /** What of {@code p} shows, strip coordinates (left, top, right, bottom), into {@code out}; false when nothing does. */
        boolean shownPart(@NonNull ScrollingLayoutPolicy.Placement p, @NonNull float[] out) {
            Windows.Box clip = mPicture.clips().get(p.paneId);
            out[0] = clip == null ? p.left : Math.max(p.left, clip.left);
            out[1] = clip == null ? p.top : Math.max(p.top, clip.top);
            out[2] = Math.max(out[0], clip == null ? p.right : Math.min(p.right, clip.right));
            out[3] = Math.max(out[1], clip == null ? p.bottom : Math.min(p.bottom, clip.bottom));
            return out[2] > out[0] && out[3] > out[1] && !foldedAway(p.paneId);
        }

        /** Whether pane {@code id} is folded into a capsule: whole behind the one in front, showing nothing. */
        private boolean foldedAway(long id) {
            PaneFrame frame = mFrames.get(id);
            return frame != null && frame.hiddenByCover();
        }

        /** Whether pane {@code id} may show at ({@code x}, {@code y}) in the strip: not where its part of the window cuts it. */
        boolean shows(long id, float x, float y) {
            if (foldedAway(id)) return false;
            Windows.Box clip = mPicture.clips().get(id);
            return clip == null || (x >= clip.left && x < clip.right && y >= clip.top && y < clip.bottom);
        }

        /**
         * The windows as laid out (ADR 0048 §1): each pane clipped to where it may show
         * ({@link Windows.Placed#clip}), so a pushed pane tucks under its part's edge and never shows over
         * the pane beyond; and the edges between panes, which carry the handles, shortened with the panes over the
         * keyboard.
         */
        void layWindows() {
            List<Windows.Box> boxes = mPicture.windows();
            List<Windows.Edge> edges = mPicture.edges();
            LandingSlide slide = slideOn(this);
            if (slide != null) slide.holdWindows();
            // The same gaps in other places: their handles go there with the panes. A slide may take several
            // renders to begin (a drop, then the mode's end): each is held against what stood before the first.
            // So is a ride that took a slide over (rideHandles); any other shortens the gaps as it goes.
            if (slide != null && slide.recording() && (!slide.rides() || slide.mGapsStood != null)) {
                if (slide.mGapsStood == null) {
                    slide.mGapsStood = mShownEdges;
                    slide.mHandlesStood = handlesNow();
                    mHandlesGone = 0f;
                }
                mHandlesFrom = !edges.isEmpty() && sameGaps(slide.mGapsStood, edges) ? slide.mHandlesStood : null;
            }
            for (Map.Entry<Long, PaneFrame> e : mFrames.entrySet()) {
                Windows.Box clip = mPicture.clips().get(e.getKey());
                Windows.Box window = clip == null ? null : windowHolding(boxes, clip);
                // A frame on its way to a new place takes its new window's cut on the way (LandingSlide#holdWindows).
                if (slide != null && slide.holds(e.getValue())) e.getValue().setWindow(this, window);
                else e.getValue().setWindowBox(this, clip, window);
            }
            // A handle still dimming keeps its gap through the layout its drag ends in; other gaps have none lit.
            if (!sameGaps(mShownEdges, edges)) mHandles.forget(mStrip);
            showEdgesAt(slide != null && slide.rides() && !handlesGoAlong() ? slide.edgeScaleNow() : mPicture.edgeScaleY());
        }

        /** The handles between the panes stand where edges shortened by {@code scaleY} do. */
        void showEdgesAt(float scaleY) {
            List<Windows.Edge> edges = mPicture.edges();
            if (scaleY == 1f) {
                mShownEdges = edges;
            } else {
                List<Windows.Edge> shown = new java.util.ArrayList<>(edges.size());
                for (Windows.Edge edge : edges) shown.add(edge.scaledY(scaleY));
                mShownEdges = shown;
            }
            mStrip.invalidate();
        }

        /** Where the handles were as a slide between the same gaps began, as {@link #handlesNow}; null for none. */
        @Nullable private float[] mHandlesFrom;
        /** How far along that slide is, 0 to 1. */
        private float mHandlesGone;

        /** Whether the handles go along in the slide that begins: it moves the gaps there were. */
        boolean handlesGoAlong() {
            return mHandlesFrom != null;
        }

        /**
         * The keyboard's {@code ride} took a slide over, whose handles stood at {@code stood}: they go on from
         * there with the panes. Null: that slide hid them, and they stay so until the ride lands.
         */
        void rideHandles(@NonNull LandingSlide ride, @Nullable float[] stood) {
            ride.mGapsStood = mShownEdges;
            ride.mHandlesStood = stood;
            mHandlesFrom = stood;
            mHandlesGone = 0f;
            setHandlesShown(stood != null);
        }

        /** The slide is {@code share} of its way: the handles too, where they go along. */
        void moveHandles(float share) {
            if (mHandlesFrom == null || mHandlesGone == share) return;
            mHandlesGone = share;
            mStrip.invalidate();
        }

        /** The slide has landed: the handles stand on their gaps. */
        void landHandles() {
            mHandlesFrom = null;
            mHandlesGone = 0f;
            setHandlesShown(true);
        }

        /** Each handle's middle (x, y) and the room it has, in the strip; null while they are hidden. */
        @Nullable
        float[] handlesNow() {
            if (!mHandlesShown || mPicture.fullScreen()) return null;
            float[] now = new float[3 * mShownEdges.size()];
            for (int i = 0; i < mShownEdges.size(); i++) {
                Windows.Edge e = mShownEdges.get(i);
                now[3 * i] = goneTo(3 * i, e.middleX());
                now[3 * i + 1] = goneTo(3 * i + 1, e.middleY());
                now[3 * i + 2] = goneTo(3 * i + 2, e.shownLength());
            }
            return now;
        }

        /** Number {@code at} of {@link #handlesNow}, {@code there} once the slide has landed. */
        private float goneTo(int at, float there) {
            float[] from = mHandlesFrom;
            return from == null || at >= from.length ? there : from[at] + (there - from[at]) * mHandlesGone;
        }

        /** Hides the handles while the panes slide to other gaps than there were: those are not there yet. */
        void setHandlesShown(boolean shown) {
            if (mHandlesShown == shown) return;
            mHandlesShown = shown;
            mStrip.invalidate();
        }

        // The focus halo's paint and room, reused by every draw (FocusHalo).
        @NonNull private final Paint mHaloPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        @NonNull private final android.graphics.RectF mHaloRoom = new android.graphics.RectF();
        /** Past any strip's end, px. */
        private static final float HALO_FAR_PX = 1e6f;

        /**
         * The focus halo (FocusHalo) of each lit pane in {@code strip}, beneath them all: rings
         * hugging the outline where the frame stands now (its place, translation, scale and alpha),
         * so a neighbour's glass stays over it. Drawn only when the strip or the halo's layer records,
         * which a lit frame asks for when it moves; nothing at rest.
         */
        private void drawHalos(@NonNull Canvas canvas, @NonNull ViewGroup strip) {
            float ring = FocusHalo.ringPx(mDensity);
            float reach = FocusHalo.reachPx(mDensity);
            // The rings stay in the room, as before the viewport let pushed panes into its air.
            int room = canvas.save();
            // The strip may stand inset in the viewport (a bare window's room): clip in its terms. Up and
            // down only: it slides sideways without recording again, which would take this along, and the
            // viewport's own clip ends the rings there.
            float down = strip.getTop();
            canvas.clipRect(-HALO_FAR_PX, -down, HALO_FAR_PX, mViewport.getHeight() - down);
            try {
                drawHaloRings(canvas, strip, ring, reach);
            } finally {
                canvas.restoreToCount(room);
            }
        }

        private void drawHaloRings(@NonNull Canvas canvas, @NonNull ViewGroup strip, float ring, float reach) {
            for (int i = 0, n = strip.getChildCount(); i < n; i++) {
                View child = strip.getChildAt(i);
                if (!(child instanceof PaneFrame)) continue;
                PaneFrame frame = (PaneFrame) child;
                if (!frame.drawsHalo()) continue;
                float w = frame.haloWidth();
                float h = frame.haloHeight();
                if (!(w > 0f) || !(h > 0f)) continue;
                frame.haloRoom(reach, mHaloRoom);
                if (mHaloRoom.isEmpty()) continue;
                int save = canvas.save();
                canvas.translate(frame.getLeft(), frame.getTop());
                android.graphics.Matrix matrix = frame.getMatrix();
                if (!matrix.isIdentity()) canvas.concat(matrix);
                canvas.clipRect(mHaloRoom);
                float corner = frame.haloCornerPx();
                mHaloPaint.setStyle(Paint.Style.STROKE);
                mHaloPaint.setStrokeWidth(ring);
                for (int r = 0; r < FocusHalo.RINGS; r++) {
                    int colour = FocusHalo.ringColour(frame.haloColour(), r, frame.haloNow(), frame.getAlpha());
                    if ((colour >>> 24) == 0) continue;
                    mHaloPaint.setColor(colour);
                    float out = FocusHalo.ringOutsetPx(r, ring);
                    float radius = FocusHalo.ringRadiusPx(corner, r, ring);
                    canvas.drawRoundRect(-out, -out, w + out, h + out, radius, radius, mHaloPaint);
                }
                canvas.restoreToCount(save);
            }
        }

        /**
         * The handles on the gaps, one on the middle of each, as all of a gap moves together: at rest a
         * thin pill, lit while a finger is on its gap ({@link GapHandles}). During a gap drag each stands
         * where the drag has taken its gap, and in a slide as far along as its panes.
         */
        private void drawHandles(@NonNull Canvas canvas) {
            if (!mHandlesShown || mShownEdges.isEmpty() || mPicture.fullScreen()) return;
            PushPreview plan = this == mGapPage ? mGapPlan : null;
            for (int i = 0; i < mShownEdges.size(); i++) {
                Windows.Edge e = mShownEdges.get(i);
                int gap = plan == null ? -1 : plan.gapOf(i);
                if (gap < 0) {
                    mHandles.draw(canvas, mStrip, i, goneTo(3 * i, e.middleX()), goneTo(3 * i + 1, e.middleY()),
                        e.horizontal, goneTo(3 * i + 2, e.shownLength()));
                    continue;
                }
                mHandles.draw(canvas, mStrip, i, plan.middleXAt(gap, mGapDelta), plan.middleYAt(gap, mGapDelta) * mGapScaleY,
                    e.horizontal, plan.lengthAt(gap, mGapDelta) * (e.horizontal ? 1f : mGapScaleY));
            }
        }

        /**
         * Keyboard up (ADR 0048 §6): each pane it covers is moved and clipped to its strip
         * or sliver, its real size kept; every other frame shows whole.
         */
        private void layCovers() {
            Map<Long, com.termux.app.tiling.KeyboardRoom.Shown> covers = mPicture.covers();
            // A cover moves its frame itself: a frame the drop slides stands at its end first, the others slide on.
            LandingSlide slide = slideOn(this);
            for (Map.Entry<Long, PaneFrame> e : mFrames.entrySet()) {
                com.termux.app.tiling.KeyboardRoom.Shown cover = covers.get(e.getKey());
                if (slide != null && cover != null) slide.release(e.getValue());
                e.getValue().setCover(cover);
            }
        }

        private boolean places(@NonNull ScrollingLayoutPolicy.Layout layout, long paneId) {
            for (ScrollingLayoutPolicy.Placement placement : layout.placements) {
                if (placement.paneId == paneId) return true;
            }
            return false;
        }

        /** {@code frame}, new on the strip as it stood before its corner moved, at {@code floating}'s place on the screen. */
        private void placeAsFloat(@NonNull PaneFrame frame, @NonNull FloatFrame floating, int movedX, int movedY) {
            LayoutParams viewport = (LayoutParams) mViewport.getLayoutParams();
            LayoutParams strip = (LayoutParams) mStrip.getLayoutParams();
            float left = floating.getX() - viewport.leftMargin - strip.leftMargin + movedX - mStrip.getTranslationX();
            float top = floating.getY() - viewport.topMargin - strip.topMargin + movedY;
            placeAt(frame, left, top, left + floating.getWidth(), top + floating.getHeight());
            // The slide asks for it before the render gets to the pane's content (LandingSlide#take).
            if (floating.mContent.holdsDisplay()) frame.setCardGround(true);
            // With the title bar it has there, which goes on the way as a tile's does.
            frame.wearFloatBar(floating.mBar.defaultInk(), mPicture.floatPinned);
            frame.setTabBar(new ArrayList<>(floating.mBarTab), floating.mPaneId, false, mTabListener);
            frame.syncTerminalInset();
            frame.mFloatRim = floating.mRim.strength();
            mHasTabBars = true;
        }

        /** The ink of the title bar a Float has in the box {@code placement} lays it out in, on the strip as it will stand. */
        private int floatInkAt(@NonNull ScrollingLayoutPolicy.Placement placement) {
            LayoutParams viewport = (LayoutParams) mViewport.getLayoutParams();
            LayoutParams strip = (LayoutParams) mStrip.getLayoutParams();
            int[] at = new int[2];
            mFloatHost.getLocationOnScreen(at);
            float left = at[0] + viewport.leftMargin + strip.leftMargin + mStrip.getTranslationX();
            float top = at[1] + viewport.topMargin + strip.topMargin;
            return floatInk(Math.round(left + placement.left), Math.round(top + placement.top),
                Math.round(left + placement.right), Math.round(top + placement.bottom));
        }

        /** Whether pane {@code paneId} stands in its window with another pane shown beside it. */
        private boolean sharesWindow(long paneId) {
            ScrollingLayoutPolicy.Layout layout = mPicture.layout;
            if (layout == null) return false;
            int column = -1;
            for (ScrollingLayoutPolicy.Placement p : layout.placements) if (p.paneId == paneId) column = p.column;
            if (column < 0) return false;
            for (ScrollingLayoutPolicy.Placement p : layout.placements) {
                if (p.column == column && p.paneId != paneId && mFrames.containsKey(p.paneId)) return true;
            }
            return false;
        }

        /** {@code frame}, no longer one of the page's, leaves the screen. */
        void letGo(@NonNull PaneFrame frame) {
            if (frame.getParent() != mOverStrip || mOverStrip == null) {
                mStrip.removeView(frame);
                return;
            }
            mOverStrip.removeView(frame);
            if (mOverStrip.getChildCount() > 0) return;
            mFloatHost.removeView(mOverViewport);
            mOverViewport = null;
            mOverStrip = null;
        }

        /** Whether a frame of this page wears a tab bar; the shown panes of the last strips set. */
        private boolean mHasTabBars;
        @NonNull private final Set<Long> mTabBarScratch = new java.util.HashSet<>();

        /**
         * Shows the picture's panes where the row rests, the focused one with its rim: a frame
         * per pane, kept while its pane stays, so a shell already drawn in one stays there. {@code before} is
         * what the page placed last.
         */
        private void layPanes(@Nullable ScrollingLayoutPolicy.Layout before, @NonNull Set<Long> live, boolean animate) {
            ScrollingLayoutPolicy.Layout layout = mPicture.layout;
            if (layout == null) return;
            float scroll = mPicture.scroll;
            long floatPane = mPicture.floatPane;
            // A carry over a page whose panes moved (the room changed) plans its landing again.
            boolean moved = !sameFrames(before, layout);
            mPlaced++;
            if (moved) layoutsChanged();
            // Another layout of this page while its drop slides ends the slide where it was going;
            // the same one again (the view took the room the last render had counted on) lets it run,
            // and so does the room full screen left or gave coming out another than counted on.
            LandingSlide slide = slideOn(this);
            LandingSlide running = null;
            if (slide != null && !slide.recording()) {
                if (!slide.split() || moved && !slide.aimAgain(layout)) slide.finish();
                else running = slide;
                slide = null;
            }
            if (slide != null && slide.full()) {
                slide.startAt(mStrip.getTranslationX() + scroll - mCornerMovedX, -mCornerMovedY);
            }
            int movedX = mCornerMovedX;
            int movedY = mCornerMovedY;
            mCornerMovedX = 0;
            mCornerMovedY = 0;
            Map<Long, PaneFrame> keep = new HashMap<>();
            for (ScrollingLayoutPolicy.Placement placement : layout.placements) {
                if (!live.contains(placement.paneId)) continue;
                PaneFrame frame = mFrames.remove(placement.paneId);
                if (frame == null && slide != null) frame = slide.comeBack(placement.paneId);
                if (frame != null && (frame.getParent() == mOverStrip) != (placement.paneId == floatPane)) {
                    // A tile made a Float in full screen, or a Float a tile: it stands in the other strip now.
                    letGo(frame);
                    frame = null;
                }
                boolean created = frame == null;
                if (frame == null) {
                    frame = new PaneFrame(getContext(), placement.paneId, false);
                    frame.mOfFloat = placement.paneId == floatPane;
                    stripOf(placement.paneId).addView(frame, new LayoutParams(0, 0));
                    FloatFrame floating = slide != null && slide.full() ? floatFrameOf(placement.paneId) : null;
                    if (floating != null) {
                        created = false;
                        placeAsFloat(frame, floating, movedX, movedY);
                    }
                }
                boolean onItsWay = running != null && running.holds(frame);
                // A frame made again while its pane is carried (#433) stays faded where it stood;
                // one un-fading after a carry let go keeps its fade. A slide's say comes after.
                if (placement.paneId != mUnfading && !onItsWay) frame.setAlpha(placement.paneId == mCarried ? carriedAlpha() : 1f);
                if (slide != null && slide.overTiles() && placement.paneId == floatPane) {
                    if (!mPicture.fullScreen()) frame.wearFloatBar(floatInkAt(placement), mPicture.floatPinned);
                    frame.goBetween(mPicture.fullScreen());
                }
                if (slide != null) slide.take(frame, placement.paneId, placement, created);
                else if (!onItsWay) frame.place(placement);
                frame.setFocusedRim(placement.paneId == mPicture.focused);
                keep.put(placement.paneId, frame);
            }
            for (PaneFrame frame : new ArrayList<>(mFrames.values())) {
                // A pane gone from the row closes with the slide that takes its room; one the page only
                // stopped holding is out of sight.
                if (slide != null && !places(layout, frame.mPaneId) && slide.leave(frame)) continue;
                letGo(frame);
            }
            mFrames.clear();
            mFrames.putAll(keep);
            LandingSlide moves = slideOn(this);
            showFloats(moves == null || moves.rides() ? floatsAtRest() : mFloatsShown);
            applyCrowd();
            LayoutParams strip = (LayoutParams) mStrip.getLayoutParams();
            int stripWidth = (int) Math.ceil(layout.stripWidth);
            int stripHeight = ViewGroup.LayoutParams.MATCH_PARENT;
            if (strip.width != stripWidth || strip.height != stripHeight) {
                strip.width = stripWidth;
                strip.height = stripHeight;
                mStrip.setLayoutParams(strip);
                syncOver();
            }
            // A focus that scrolls slides the strip there: only its translation moves. A held swipe
            // owns the offset: it learns the new rest and the settle goes there.
            // A row fading in where it stands goes on: only a slide, or a row that goes elsewhere, is stopped.
            boolean fadesHere = mStrip.getAlpha() < 1f && mStrip.getTranslationX() == -scroll;
            if (!mSwipeActive && !fadesHere) stopStrip();
            // A held swipe leaves the strip under the finger: what shows is what that offset shows.
            else if (mSwipeActive) mVisibleSig = visibleSig(-mStrip.getTranslationX());
            if (!mSwipeActive && mStrip.getTranslationX() != -scroll) {
                if (animate && isShown() && mMotionKind == StackMotion.Kind.FADE) {
                    mStrip.setTranslationX(-scroll);
                    mStrip.setAlpha(StackMotion.FADE_FROM);
                    mHaloLayer.setAlpha(StackMotion.FADE_FROM);
                    mHaloLayer.animate().alpha(1f).setDuration(StackMotion.fadeMs(getContext())).start();
                    mStrip.animate().alpha(1f).setDuration(StackMotion.fadeMs(getContext()))
                        .withEndAction(TilingDesktopView.this::notifyRest).start();
                } else if (animate && isShown() && !Float.isNaN(mSettleStripVelocity)
                    && mSettleStripPage == this) {
                    // A navigation pan let go along this strip: it carries on at the finger's speed.
                    float velocity = mSettleStripVelocity;
                    mSettleStripVelocity = Float.NaN;
                    springStrip(-scroll, velocity);
                } else if (animate && isShown()) {
                    mStrip.animate().translationX(-scroll).setDuration(StackMotion.moveMs(getContext()))
                        .setUpdateListener(mScrollTrack)
                        .withEndAction(TilingDesktopView.this::notifyRest).start();
                } else {
                    mStrip.setTranslationX(-scroll);
                    post(TilingDesktopView.this::notifyRest);
                }
            }
            showNewTerminal(mPicture.newTerminal);
            showDisplayPlace(mPicture.emptyDisplay);
        }

        /** The row's offset when a claimed swipe began and the most it scrolls: the drag's frame of reference. */
        private float mSwipeStartScroll;
        /** A claimed swipe holds the strip: a relayout leaves its translation to the finger. */
        private boolean mSwipeActive;
        /** The mode the row was in as the swipe began ({@link PagePicture#mode}): another ends it. */
        private int mSwipeMode;
        private float mDragFoldShift;
        private int mVisibleSig;

        /** The mode changed under a held finger: the swipe is over, settling to the new rest. */
        private void endSwipeOfAnotherMode() {
            if (!mSwipeActive || mPicture.mode() == mSwipeMode) return;
            if (mRowDragPage == this) rowDragEnd(0f, null);
            else cancelHeldSwipe(null);
        }

        /** Counts {@link #layPanes}: a step that relaid out the page has set where the strip goes. */
        int mPlaced;
        private int mSwipePlaced;

        /** A row swipe is claimed: the strip stops where it is and the finger owns its offset. */
        void swipeBegin() {
            stopStrip();
            mSwipePlaced = mPlaced;
            mSwipeActive = true;
            mSwipeMode = mPicture.mode();
            mSwipeStartScroll = -mStrip.getTranslationX();
            float rest = Float.isNaN(mPicture.scroll) ? mSwipeStartScroll : mPicture.scroll;
            mDragFoldShift = mSwipeStartScroll - rest;
            // A settle this claim cut short may have published nothing for where the strip stands.
            trackVisibility(mSwipeStartScroll, true);
        }

        /** The strip's offset while a swipe holds it, else NaN: what a render's visibility must follow. */
        float heldSwipeScroll() {
            return mSwipeActive ? -mStrip.getTranslationX() : Float.NaN;
        }

        /** Publishes the visibility of the offset the finger left the strip at, as a settle's crossings do. */
        private final ValueAnimator.AnimatorUpdateListener mSettleTrack =
            new ValueAnimator.AnimatorUpdateListener() {
                @Override public void onAnimationUpdate(@NonNull ValueAnimator a) {
                    trackVisibility(-mStrip.getTranslationX(), false);
                    stripMoved();
                }
            };

        /** A focus's scroll moves the strip by its render node, past {@code setTranslationX}: told per frame. */
        private final ValueAnimator.AnimatorUpdateListener mScrollTrack = a -> stripMoved();

        private void stripMoved() {
            syncOver();
            java.util.function.IntConsumer moved = mStripMoved;
            if (moved != null) moved.accept(mLevel);
        }

        /**
         * How much of its title-lined panes shows in the page's viewport where the strip stands
         * now, 0 to 1, each pane counted against its own width (or the viewport's, if wider): one
         * whole at rest, two halves mid-swipe between two of them. A bare window's title line shows
         * as much, and as near as a
         * splitting window's bar stands to it. None on a page with a full-screen pane, once that has landed.
         */
        float lineShare() {
            float width = mViewport.getWidth();
            if (mPicture.fullScreen() && !barOnItsWay() || width <= 0f) return 0f;
            // Where the strip is placed: full screen moves its corner, laid out only behind this.
            float x = ((LayoutParams) mStrip.getLayoutParams()).leftMargin + mStrip.getTranslationX();
            LandingSlide slide = slideOn(this);
            float share = 0f;
            for (PaneFrame frame : mFrames.values()) {
                float near = frame.lineShare();
                if (near <= 0f || frame.hiddenByCover()) continue;
                // Where it is placed: one that just came (another tab, a pane dropped here) or just
                // landed is laid out only behind this, or the line goes away and comes back. One that
                // slides there from another place counts where it is shown.
                LayoutParams placed = (LayoutParams) frame.getLayoutParams();
                boolean slides = frame.hasDragBox() && frame.getWidth() > 0 && (slide == null || !slide.opens(frame));
                float at = x + (slides ? frame.getLeft() + frame.getTranslationX() : placed.leftMargin);
                float wide = slides ? frame.shownWidth() : placed.width;
                float left = Math.max(0f, at);
                float right = Math.min(width, at + wide);
                if (right > left) share += near * (right - left) / Math.min(width, wide);
            }
            return Math.min(1f, share);
        }

        /**
         * The window in view, from 0, between two while they slide; NaN where one pane has the room to itself and
         * the row does not stand for its windows (folded, maximised, full screen).
         */
        float windowInView() {
            if (mPicture.onePane() || mPicture.stops().length == 0) return Float.NaN;
            return com.termux.app.wall.WallMap.windowAt(-mStrip.getTranslationX(), mPicture.stops());
        }

        /** The strip's top on the page, px. */
        private int stripTop() {
            return ((LayoutParams) mViewport.getLayoutParams()).topMargin + ((LayoutParams) mStrip.getLayoutParams()).topMargin;
        }

        /**
         * How far right on the page the strip's own left stands with the row at rest on window {@code window}, px.
         * Where one pane has the room to itself, any other placed out of it comes to its left as it gets it.
         */
        private int restLeft(@NonNull Rect box, int window) {
            LayoutParams viewport = (LayoutParams) mViewport.getLayoutParams();
            int left = viewport.leftMargin + ((LayoutParams) mStrip.getLayoutParams()).leftMargin;
            float[] stops = mPicture.stops();
            if (!mPicture.onePane()) return left - (window < stops.length ? Math.round(stops[window]) : 0);
            int rest = Float.isNaN(mPicture.scroll) ? 0 : Math.round(-mPicture.scroll);
            return left + (box.right + rest > 0 && box.left + rest < viewport.width ? rest : -box.left);
        }

        /** Which panes show at {@code scroll}, as one number: it changes when a pane crosses the viewport's edge. */
        private int visibleSig(float scroll) {
            ScrollingLayoutPolicy.Layout layout = mPicture.layout;
            if (layout == null) return 0;
            float width = roomOf(this).width();
            int sig = 0;
            java.util.List<ScrollingLayoutPolicy.Placement> placements = layout.placements;
            for (int i = 0, n = placements.size(); i < n; i++) {
                ScrollingLayoutPolicy.Placement p = placements.get(i);
                // A frame that goes on under a camera at a side shows there first.
                if (TilingLivePolicy.screensAway(p.left, p.right, scroll - mSideLeftPx,
                    width + mSideLeftPx + mSideRightPx) <= 0f) sig += (i + 1) * 31 + 7;
            }
            return sig;
        }

        /** Tells the desktop which panes show at {@code scroll} when that changed since the last time. */
        private void trackVisibility(float scroll, boolean force) {
            ScrollingLayoutPolicy.Layout layout = mPicture.layout;
            if (layout == null) return;
            int sig = visibleSig(scroll);
            if (!force && sig == mVisibleSig) return;
            mVisibleSig = sig;
            mListener.onRowSwipeVisibility(layout, scroll, roomOf(this).width());
        }

        /** The finger has travelled {@code dx} px: the strip's translation, the one number a focus scroll animates, follows. */
        void swipeTo(float dx) {
            // The row may show the focused window's neighbours, which are the windows that hold views.
            float rest = Float.isNaN(mPicture.scroll) ? mSwipeStartScroll : mPicture.scroll;
            float width = roomOf(this).width();
            if (mPicture.onePane()) {
                // Folded: the other panes are hidden, so the row only gives a little.
                float shifted = RowSwipePolicy.followFolded(rest, dx, RowSwipePolicy.FOLDED_MAX_DP * mDensity,
                    mDragFoldShift);
                if (mStrip.getTranslationX() != -shifted) mStrip.setTranslationX(-shifted);
                trackVisibility(shifted, false);
                return;
            }
            ScrollingLayoutPolicy.Layout layout = mPicture.layout;
            float most = layout == null ? 0f : Math.max(0f, layout.stripWidth - width);
            float low = RowSwipePolicy.lowBound(rest, mPicture.stops(), most);
            float high = RowSwipePolicy.highBound(rest, mPicture.stops(), most);
            float x = -RowSwipePolicy.follow(mSwipeStartScroll, dx, low, high, RowSwipePolicy.OVERSCROLL_DP * mDensity);
            if (mStrip.getTranslationX() != x) mStrip.setTranslationX(x);
            trackVisibility(-x, false);
        }

        /** The swipe stepped nothing, or its step found no window: the strip goes back to where the swipe found it. */
        /** Whether the page was laid out since the swipe began, so the strip is on its way to its window. */
        boolean swipeRelaidOut() {
            return mPlaced != mSwipePlaced;
        }

        /** The swipe is over: relayouts own the strip again, and only those after this count as the step's. */
        void swipeEnd() {
            mSwipeActive = false;
            mSwipePlaced = mPlaced;
        }

        /** How many times a swipe sent the strip back: one per cancelled or unstepped swipe. */
        int mSettles;

        void swipeSettleBack() {
            mSettles++;
            // Where the focused window rests now: a focus slide the swipe cut short, or a room that changed meanwhile, are in it.
            float target = -(Float.isNaN(mPicture.scroll) ? mSwipeStartScroll : mPicture.scroll);
            float from = mStrip.getTranslationX();
            if (from == target) {
                trackVisibility(-target, false);
                return;
            }
            stopStrip();
            if (!isShown() || mMotionKind == StackMotion.Kind.FADE) {
                mStrip.setTranslationX(target);
                trackVisibility(-target, false);
                return;
            }
            // Panes hear the change as the strip crosses the viewport's edges, not before it moves.
            long ms = RowSwipePolicy.settleMs(from - target, Math.max(1f, roomOf(this).width()),
                StackMotion.moveMs(getContext()));
            mStrip.animate().translationX(target).setDuration(ms).setUpdateListener(mSettleTrack)
                .withEndAction(() -> {
                    trackVisibility(-target, false);
                    notifyRest();
                }).start();
        }

        /** The strip's slide after a navigation pan, on the wall's page spring; null at rest. */
        @Nullable private ValueAnimator mStripSpring;

        /** Stops the strip's slide where it is drawn: the eased one and the spring alike. One that was fading in shows whole. */
        void stopStrip() {
            mStrip.animate().setUpdateListener(null).cancel();
            mHaloLayer.animate().cancel();
            if (mStrip.getAlpha() != 1f) mStrip.setAlpha(1f);
            if (mHaloLayer.getAlpha() != 1f) mHaloLayer.setAlpha(1f);
            ValueAnimator spring = mStripSpring;
            mStripSpring = null;
            if (spring != null) spring.cancel();
        }

        /** Slides the strip to {@code target} from where it stands, starting at {@code velocity} px/s. */
        private void springStrip(float target, float velocity) {
            final SettleSpring spring = SettleSpring.page(mStrip.getTranslationX() - target, velocity,
                com.termux.app.AnimationSpeed.springTime(getContext()));
            final long duration = Math.max(1L, spring.durationMs(SettleSpring.PAGE_REST_PX));
            ValueAnimator motion = ValueAnimator.ofFloat(0f, 1f);
            motion.setDuration(duration);
            motion.setInterpolator(null);
            motion.addUpdateListener(a -> mStrip.setTranslationX(target
                + spring.displacementAt(Math.min(duration, a.getCurrentPlayTime()) / 1000f)));
            motion.addListener(new AnimatorListenerAdapter() {
                private boolean mCancelled;
                @Override public void onAnimationCancel(Animator animation) { mCancelled = true; }
                @Override public void onAnimationEnd(Animator animation) {
                    if (mStripSpring == animation) mStripSpring = null;
                    if (mCancelled) return;
                    mStrip.setTranslationX(target);
                    notifyRest();
                }
            });
            mStripSpring = motion;
            motion.start();
        }

        /** The empty Display place's line and Linux apps, made the first time this page is the place. */
        @Nullable private DisplayPlaceEmpty mDisplayEmpty;

        private void showDisplayPlace(boolean show) {
            if (!show) {
                if (mDisplayEmpty != null && mDisplayEmpty.getVisibility() != GONE) mDisplayEmpty.setVisibility(GONE);
                return;
            }
            if (mDisplayEmpty == null) {
                mDisplayEmpty = new DisplayPlaceEmpty(getContext());
                addView(mDisplayEmpty, indexOfChild(mFloatHost), new LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.MATCH_PARENT));
            }
            mDisplayEmpty.refresh();
            if (mDisplayEmpty.getVisibility() != VISIBLE) mDisplayEmpty.setVisibility(VISIBLE);
        }

        private void showNewTerminal(boolean show) {
            if (!show) {
                if (mNewTerminal != null && mNewTerminal.getVisibility() != GONE) mNewTerminal.setVisibility(GONE);
                return;
            }
            if (mNewTerminal == null) {
                TextView button = new TextView(getContext());
                button.setText(R.string.tiling_new_terminal);
                button.setTextColor(Color.WHITE);
                button.setTextSize(TypedValue.COMPLEX_UNIT_SP, 16f);
                int pad = Math.round(16f * mDensity);
                button.setPadding(pad, pad, pad, pad);
                button.setGravity(Gravity.CENTER);
                GradientDrawable ground = new GradientDrawable();
                ground.setCornerRadius(PaneLook.cornerPx(mLook.cornerDp(), mDensity, 1 << 16, 1 << 16));
                ground.setColor(0x33FFFFFF);
                button.setBackground(ground);
                button.setOnClickListener(v -> mListener.onNewTerminalPressed());
                mNewTerminal = button;
                addView(button, indexOfChild(mFloatHost), new LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.CENTER));
            }
            if (mNewTerminal.getVisibility() != VISIBLE) mNewTerminal.setVisibility(VISIBLE);
        }
    }

    /** Places {@code view} at a rectangle of its strip, rounded as a frame is; nothing is set when it is already there. */
    static void placeAt(@NonNull View view, float l, float t, float r, float b) {
        LayoutParams params = (LayoutParams) view.getLayoutParams();
        int left = Math.round(l);
        int top = Math.round(t);
        int width = Math.max(0, Math.round(r) - left);
        int height = Math.max(0, Math.round(b) - top);
        if (params.leftMargin == left && params.topMargin == top && params.width == width
            && params.height == height) return;
        params.leftMargin = left;
        params.topMargin = top;
        params.width = width;
        params.height = height;
        view.setLayoutParams(params);
    }

    // ---- a pane's frame ------------------------------------------------------------------------

    /**
     * One pane's place on its strip, and the slot the pane controller draws its shell in. In a
     * Float it is the content under the name strip: its top corners square, its press the Float's.
     */
    /**
     * Where a bare window's title line stands over its pane,
     * in the pane's own coordinates: its top, how far in from each side its card stands, and its
     * round corners' radius. The pane's bar stands right there, so a press on the line is the bar's.
     */
    static final class BareLine {
        final int top;
        final int left;
        final int right;
        final float cornerPx;
        /** Whether it stands on the Dock, along the pane's bottom, rather than under the top row. */
        final boolean atBottom;

        BareLine(int top, int left, int right, float cornerPx, boolean atBottom) {
            this.top = Math.max(0, top);
            this.left = Math.max(0, left);
            this.right = Math.max(0, right);
            this.cornerPx = Math.max(0f, cornerPx);
            this.atBottom = atBottom;
        }

        /** This line over a pane that ends {@code leftPx} and {@code rightPx} short of the room's sides. */
        @NonNull BareLine over(float leftPx, float rightPx) {
            return new BareLine(top, Math.round(left - leftPx), Math.round(right - rightPx), cornerPx, atBottom);
        }

        @Override public boolean equals(Object o) {
            if (!(o instanceof BareLine)) return false;
            BareLine b = (BareLine) o;
            return top == b.top && left == b.left && right == b.right && cornerPx == b.cornerPx
                && atBottom == b.atBottom;
        }

        @Override public int hashCode() {
            return (((top * 31 + left) * 31 + right) * 31 + Float.floatToIntBits(cornerPx)) * 31 + (atBottom ? 1 : 0);
        }
    }

    final class PaneFrame extends FrameLayout implements HostedFloatSlot,
            com.termux.app.chrome.LivePicture.Reach, com.termux.app.wayland.LinuxLayerFrame,
            com.termux.app.chrome.TrmxPaneGlass.Edgeless, com.termux.app.controlbar.TitleLine.Content,
            com.termux.app.glass.GlassService.ShownBox {
        final long mPaneId;
        private final boolean mInFloat;
        /**
         * The focus cue: the light beneath this pane's glass ({@link FocusRim#underLight}), in
         * {@link #mUnderColour}, handed to the glass at a cue change or a re-dress, never drawn here.
         */
        private float mUnderLight;
        private int mUnderColour;
        /** The drawn rim: the cue where the light is not seen ({@link FocusRim#rimStrength}). */
        @NonNull private final FocusGlowDrawable mRim = new FocusGlowDrawable(mDensity, FocusGlowDrawable.RIM);
        private boolean mFocused;
        /** Told by the glass when a swap changes whether it shows the light: the cue is decided again. */
        @NonNull private final Runnable mOnLightsChanged = this::applyRim;

        PaneFrame(@NonNull Context context, long paneId, boolean inFloat) {
            super(context);
            mPaneId = paneId;
            mInFloat = inFloat;
            setOutlineProvider(new ViewOutlineProvider() {
                @Override public void getOutline(View view, Outline outline) {
                    // A gap drag cuts (or grows) the frame to its drag box (round 3).
                    int width = mDragWidth >= 0f ? Math.round(mDragWidth) : view.getWidth();
                    int height = mDragHeight >= 0f ? Math.round(mDragHeight) : view.getHeight();
                    outline.setRoundRect(0, 0, width, height, haloCornerPx());
                }
            });
            setClipToOutline(true);
            mRim.setCornerRadius(radiusPx());
            setForeground(mRim);
            setWillNotDraw(false);
        }

        @Nullable private TerminalNotReady mNotReady;

        /** Says the terminal is not ready, {@code explain} behind its button; null takes that away. */
        void setNotReady(@Nullable Runnable explain) {
            if ((explain != null) == (mNotReady != null)) return;
            if (explain == null) {
                removeView(mNotReady);
                mNotReady = null;
            } else {
                TerminalNotReady notReady = new TerminalNotReady(getContext(), explain);
                mNotReady = notReady;
                addView(notReady, TerminalNotReady.place(getContext()));
                // Panes are bound while the page lays out, where a request is lost.
                AtOnce.post(this, notReady::requestLayout);
            }
            offerHeaderAccess();
        }

        /**
         * The drawn header's parts for a screen reader. Android then passes over a view's real
         * children, so they stand back while the pane says it is not ready: its button is the way on.
         */
        private void offerHeaderAccess() {
            androidx.core.view.ViewCompat.setAccessibilityDelegate(this, mNotReady == null ? mHeaderAccess : null);
        }

        // The pane look (#423): the card every kind wears. Drawn once per change, never per frame.
        private int mLinuxOpacity = -1;
        @Nullable private GradientDrawable mGlass;
        private float mRadiusPx = -1f;
        @Nullable private Paint mVeil;

        /** The corner radius now: Global's, clamped for a small tile; none in a bare window. */
        private float radiusPx() {
            if (mBare) return 0f;
            return PaneLook.cornerPx(mLook.cornerDp(), mDensity, getWidth(), getHeight());
        }

        /** A bare window's pane (2026-12-16): edge to edge, no rim and no corners. */
        private boolean mBare;
        /** {@link #woreGround}: the terminal's ground as worn, 0 before it is dressed. */
        private int mWornGround;
        /** The terminal told its ground ({@link #woreGround}) at least once, clear or not. */
        private boolean mShellDressed;

        /**
         * How far a pane's ground reaches above its content, px: a bare pane's under the Workspace's
         * top row, any pane's behind the camera in Full screen ({@link #mClear}).
         */
        private int mBareReachPx;
        /** How far a bare pane folded alone reaches down under the fold's capsules, px; 0 otherwise. */
        private int mBareBelowPx;
        /** Whether a bare terminal shows the lines that scrolled away in the reach above it. */
        private boolean mBareHistory;

        /**
         * Whether this pane is a bare window's, told at each render: it reaches {@code reachPx} up
         * under the Workspace's top row, its ground behind the row, its grid and anything else below
         * it; {@code history} shows a terminal's scrolled-away lines there. Folded alone it reaches
         * {@code belowPx} down under the capsules, its grid above them, where a transcript scrolled
         * back always shows the lines below the screen. {@code clear} is what it keeps clear of the camera,
         * null for nothing. Only a change restyles.
         */
        void setBare(boolean bare, int reachPx, int belowPx, boolean history, @Nullable BareLine line,
                     @Nullable TopClear clear) {
            if (mInFloat) return;
            int reach = Math.max(bare ? Math.max(0, reachPx) : 0, clear == null ? 0 : clear.reachPx);
            int below = bare ? Math.max(0, belowPx) : 0;
            boolean shows = showsHistory(bare, history, reachPx, clear);
            BareLine spec = bare ? line : null;
            boolean restyle = mBare != bare;
            boolean tookBar = mBarLine != null;
            mBarLine = null;
            mNearLine = 0f;
            if (!restyle && !tookBar && reach == mBareReachPx && below == mBareBelowPx && shows == mBareHistory
                && java.util.Objects.equals(spec, mBareLine) && java.util.Objects.equals(clear, mClear)) return;
            mBare = bare;
            mClear = clear;
            mBareReachPx = reach;
            mBareBelowPx = below;
            mBareHistory = shows;
            mBareLine = spec;
            if (syncLine() || tookBar) {
                mTabBar.prepare();
                invalidate();
            }
            if (restyle) {
                mRim.setCornerRadius(radiusPx());
                restyle();
                invalidateOutline();
            }
            syncTerminalInset();
        }

        /** Lines that scrolled away show under a bare window's bars alone, never behind the camera below them. */
        private boolean showsHistory(boolean bare, boolean history, int reachPx, @Nullable TopClear clear) {
            return bare && history && (clear == null || clear.reachPx <= reachPx);
        }

        @Override public boolean glassWearsNoEdge() {
            return mBare;
        }

        /** Whether this pane wears a bare window's look now (a slide may hold it). */
        boolean bare() {
            return mBare;
        }

        /** The Workspaces, whose room's sides ({@link #roomLeftPx}) are a bare pane's, also while a slide holds the look. */
        @Override @Nullable public View bareRoom() {
            return mBare ? TilingDesktopView.this : null;
        }

        /** What this pane keeps clear of the camera in Full screen; null for nothing. */
        @Nullable private TopClear mClear;

        /** Whether this pane's own top bar stands beside the camera, its text starting below both. */
        private boolean barBesideCamera() {
            return mClear != null && mClear.barTopPx >= 0;
        }

        /** Where a title line stands over this bare pane; null when framed or none stands. */
        @Nullable private BareLine mBareLine;
        /** The chrome's line that draws this pane's bar while it is one ({@link #watchLine}). */
        @Nullable private View mLineView;
        @NonNull private final int[] mLineAt = new int[2];
        @NonNull private final int[] mDeskAt = new int[2];
        @NonNull private final int[] mFrameAt = new int[2];
        @NonNull private final float[] mLineBadge = new float[4];

        /** Whether {@link #setBare} with these would change how the pane looks or what stands above its text. */
        private boolean looksOtherwise(boolean bare, @Nullable TopClear clear) {
            return mBare != bare || mBarLine != null || !java.util.Objects.equals(clear, mClear);
        }

        /**
         * The title line this pane's own bar is on its way to or from while a slide holds
         * its look; null for none. How near it stands to it, 1 on it: {@link #setNearLine}.
         */
        @Nullable private BareLine mBarLine;
        private float mNearLine;
        /** Where a top bar on its way stands in the frame away from the line: its place in a framed pane, px. */
        private float mBarOffLinePx;

        /**
         * The pane's own bar goes along with it in a slide: to {@code to}, the title line it
         * lands on, or, null, from the one it wears to its place in a framed pane, which keeps
         * {@code clear} of the camera.
         */
        void takeBarAlong(@Nullable BareLine to, @Nullable TopClear clear) {
            // The line it goes to was told its place behind the render that sent it there.
            if (mBarLine != null && to != null) mBarLine = to;
            if (mBarLine != null || !hasTabBar()) return;
            boolean leaves = to == null && inLine();
            if (!leaves && (to == null || inLine() || to.atBottom != titleBarAtBottom())) return;
            mBarOffLinePx = !leaves ? mTabBar.topOffset() : clear == null ? 0f
                : clear.barTopPx >= 0 ? clear.barTopPx : clear.reachPx;
            mBarLine = leaves ? mBareLine : to;
            mNearLine = leaves ? 1f : 0f;
            if (syncLine()) mTabBar.prepare();
            invalidate();
        }

        float nearLine() {
            return mNearLine;
        }

        /** Moves the bar that is on its way; true when it moved. */
        boolean setNearLine(float near) {
            if (near == mNearLine || mBarLine == null) return false;
            mNearLine = near;
            invalidate();
            return true;
        }

        /** How much of the title line this pane's bar keeps out: all on it, as near as it stands on its way, below 0 for none. */
        float lineShare() {
            return inLine() ? 1f : barOnItsWay() ? mNearLine : -1f;
        }

        /** Whether the pane's own bar is on its way to or from the title line, at either end. */
        private boolean barOnItsWay() {
            return mBarLine != null;
        }

        /** Whether the pane's own top bar is on its way to or from the line under the top row. */
        private boolean topBarOnItsWay() {
            return mBarLine != null && !mBarLine.atBottom;
        }

        /** How far below its place the pane's own top bar is drawn on the way to or from its title line, px. */
        float barDownPx() {
            return !topBarOnItsWay() ? 0f : Math.round(
                mBarOffLinePx + (mBarLine.top - mBarOffLinePx) * mNearLine - mTabBar.topOffset());
        }

        /** Where the pane's own top bar is on its way to or from its title line, px below the frame's top. */
        private float barTopNowPx() {
            return mTabBar.topOffset() + barDownPx();
        }

        /**
         * Where the content's room starts as the pane is shown: below a top bar, wherever that is on
         * its way, and as far as it still shows where it fades.
         */
        private float roomTopPx() {
            return !topBarOnItsWay() ? mRoomTopPx >= 0f ? mRoomTopPx : getPaddingTop()
                : barTopNowPx() + Math.round(mTabBar.heightPx() * mBarShown);
        }

        /** How far above the shown bottom the content's room ends: a bottom bar's height, less as that goes. */
        private float roomBottomPx() {
            return mRoomBottomPx >= 0f ? mRoomBottomPx : getPaddingBottom();
        }

        /** Whether this pane's bar is a title line: bare, a line standing on its bar's side. */
        private boolean lineWanted() {
            return mBare && mBarLine == null && mBareLine != null && mBareLine.atBottom == titleBarAtBottom();
        }

        /**
         * Whether this pane wears a title line under the top row (not on the Dock), or still has its
         * room as its bar leaves it: its terminal is laid out once, when the pane lands.
         */
        private boolean inTopLine() {
            return inLine() && !mTabBar.atBottom() || topBarLeaves();
        }

        /** Whether the pane's own top bar is on its way from the line under the top row, its bare look held. */
        private boolean topBarLeaves() {
            return mBare && mBareLine != null && topBarOnItsWay();
        }

        /** Tells the bar whether it is a title line, and where it stands; true when anything moved. */
        private boolean syncLine() {
            if (mTabBar == null) return false;
            boolean line = lineWanted();
            // Its own bar runs under a camera at a side with the frame; the name, the tabs and the pill stay clear.
            boolean changed = mTabBar.setLine(line, mSideLeft + (line ? mBareLine.left : 0),
                mSideRight + (line ? mBareLine.right : 0));
            boolean beside = barBesideCamera();
            changed |= mTabBar.setTopOffset(line && !mBareLine.atBottom ? mBareLine.top
                : beside ? mClear.barTopPx : mBareReachPx);
            boolean gap = beside && !mTabBar.atBottom();
            // Told across the pane's place, which the frame may start before.
            changed |= mTabBar.setCameraGap(gap && mClear.gapFromPx > 0 ? mClear.gapFromPx + mSideLeft : 0f,
                !gap ? 0f : mClear.gapToPx == TopClear.END ? TopClear.END
                    : mClear.gapToPx > mClear.gapFromPx ? mClear.gapToPx + mSideLeft : 0f);
            changed |= mTabBar.setLook(barCornerPx(), mLook.glassOpacity(), paneTint(this)) | mTabBar.setCase(barCase());
            return changed;
        }

        /** What the bar is a piece of: its pane's cabinet, or, as a title line, the slab the chrome draws it on. */
        @Nullable
        private com.termux.app.chrome.RetroCase barCase() {
            return !lineWanted() ? mRetroCase : mRetroWorn;
        }

        /** The corner the bar lays its parts in from: the line's own while it is one, else the pane's. */
        private float barCornerPx() {
            if (mBarLine != null) return PaneLook.cornerPx(mLook.cornerDp(), mDensity, getWidth(), getHeight());
            return lineWanted() ? mBareLine.cornerPx : radiusPx();
        }

        /** Whether this pane wears its bar as a bare window's title line, which the chrome draws. */
        boolean inLine() {
            return hasTabBar() && mTabBar.isLine();
        }

        /** How far a bare pane reaches up under the top row and, while it wears one, its title line. */
        private int reachPx() {
            if (!inTopLine()) return mBareReachPx;
            return Math.max(mBareReachPx, mBareLine.top + Math.round(mTabBar.heightPx()));
        }

        /** How far below this frame's top edge its text or its app starts, px. */
        int textTopPx() {
            return textTopAs(barLaid(), mBare, mBareReachPx, mBareLine, mClear);
        }

        /**
         * {@link #textTopPx} with what {@link #setBare} takes: under the frame's own top bar ({@code barred}), or a
         * bare pane's reach, whose room holds only its ground and a terminal's old lines, or the
         * title line there.
         */
        int textTopAs(boolean barred, boolean bare, int reachPx, @Nullable BareLine line, @Nullable TopClear clear) {
            int reach = Math.max(bare ? Math.max(0, reachPx) : 0, clear == null ? 0 : clear.reachPx);
            if (!barred || mTabBar.atBottom()) return reach;
            int bar = Math.round(mTabBar.heightPx());
            if (bare && line != null && !line.atBottom) return Math.max(reach, line.top + bar);
            if (clear != null && clear.barTopPx >= 0) return Math.max(reach, clear.barTopPx + bar);
            return reach + bar;
        }

        /**
         * Where this pane's text starts in the frame laid out {@code width} by {@code height} in the
         * look it wears, into {@code out} (x, y): a shell's grid, clear of the round corners and
         * centred in its room; below what stands over it for anything else. Then how far down that
         * grid the rows on screen go as the shell is sized to it, px (negative for up).
         */
        void textAt(int width, int height, @NonNull float[] out) {
            textAt(width, height, mBare, mBareBelowPx, textTopPx(), barLaid(), out);
        }

        /** {@link #textAt(int, int, float[])} for a pane bare or not, with {@code belowPx} and {@code topPx} kept clear. */
        private void textAt(int width, int height, boolean bare, int belowPx, int topPx, boolean barred,
                            @NonNull float[] out) {
            com.termux.view.TerminalView terminal = mGround == GROUND_SHELL ? terminal() : null;
            View holder = terminal == null ? null : (View) terminal.getParent();
            int below = belowPx + (barred && mTabBar.atBottom() ? Math.round(mTabBar.heightPx()) : 0);
            if (holder instanceof com.termux.app.terminal.PaneContentFrame
                && ((com.termux.app.terminal.PaneContentFrame) holder).gridAt(width, height - topPx - below,
                    cornerRadiusPx(bare), out)) {
                out[1] += topPx;
                return;
            }
            out[0] = mSideLeft;
            out[1] = topPx;
            out[2] = 0f;
        }

        /** Whether a bare terminal reaches up under the top row itself: no top bar of its own over it. */
        private boolean terminalReachesUp() {
            return reachPx() > 0 && mGround == GROUND_SHELL && !(barLaid() && !mTabBar.atBottom() && !inTopLine());
        }

        /** A bare terminal's grid starts below the top row (the row never resizes the shell). */
        @Override public int textTopInsetPx() {
            return terminalReachesUp() ? reachPx() : 0;
        }

        /** Whether a bare terminal reaches down under the fold's capsules itself: no bottom bar of its own there. */
        private boolean terminalReachesDown() {
            return mBareBelowPx > 0 && mGround == GROUND_SHELL && !(barLaid() && mTabBar.atBottom());
        }

        /** A bare terminal folded alone keeps its grid above the capsules: they never resize the shell either. */
        @Override public int textBottomInsetPx() {
            return terminalReachesDown() ? mBareBelowPx : 0;
        }

        // ---- the title line: the chrome draws this pane's bar on it (TitleLine.Content) ----

        @Override public void drawLine(@NonNull Canvas canvas, @NonNull View line, int bandTopPx, int ink) {
            boolean onItsWay = barOnItsWay();
            if (!inLine() && !onItsWay) return;
            if (!onItsWay && mTabBar.setLineInk(ink)) mTabBar.prepare();
            line.getLocationInWindow(mLineAt);
            getLocationInWindow(mFrameAt);
            int saved = canvas.save();
            // Only over the Workspaces' room, as the pane itself: a window past its side shows no title
            // beside the camera.
            TilingDesktopView.this.getLocationInWindow(mDeskAt);
            int deskLeft = mDeskAt[0] - mLineAt[0];
            canvas.clipRect(deskLeft + clearLeft(), 0, deskLeft + clearRight(), line.getHeight());
            // The bar on the line's band, across wherever the pane stands now (it slides with a
            // swipe); its own place in the pane, where a press lands, is that band's at rest.
            if (onItsWay) {
                // Over the pane's own, which the line's glass covers as far as the line still shows.
                canvas.translate(mFrameAt[0] - mLineAt[0], mFrameAt[1] - mLineAt[1]);
                drawBar(canvas, ink);
                canvas.restoreToCount(saved);
                return;
            }
            canvas.translate(mFrameAt[0] - mLineAt[0], bandTopPx - mTabBar.barBox().top);
            mTabBar.draw(canvas);
            WindowStateMark mark = markOf(mPaneId);
            if (PaneMarkLook.draws(mark)) {
                TitleBar.Box pill = mTabBar.pillBox();
                TitleBar.Box bar = mTabBar.barBox();
                PaneMarkLook.lineBadge(pill.left, bar.top, bar.height(), mDensity, mLineBadge);
                mMarkPainter.draw(canvas, mark, mLineBadge[0], mLineBadge[1], mLineBadge[2], mLineBadge[3], mDensity);
            }
            canvas.restoreToCount(saved);
        }

        @Nullable private Paint mUnderLine;

        /**
         * Under a title line on the Dock, the room the pane keeps along its bottom wears the body's
         * own ground, so the line's round corners show the pane as it is above them.
         */
        private void drawUnderDockLine(@NonNull Canvas canvas) {
            if (!inLine() || !mTabBar.atBottom()) return;
            int ground = dragGroundColour();
            if ((ground >>> 24) == 0) return;
            if (mUnderLine == null) mUnderLine = new Paint();
            mUnderLine.setColor(ground);
            // From where the content stops (its padding, whole px), so the two never overlap.
            canvas.drawRect(0f, getHeight() - getPaddingBottom(), getWidth(), getHeight(), mUnderLine);
        }

        @Override public boolean wantsAttention() {
            return markOf(mPaneId) == WindowStateMark.ATTENTION;
        }

        @Override public void watchLine(@Nullable View line) {
            mLineView = line;
        }

        @Override
        public void invalidate() {
            super.invalidate();
            // The bar drawn on the chrome's line changes with whatever redraws this pane.
            View line = mLineView;
            if (line != null) line.invalidate();
        }

        @Override public boolean tiled() {
            return !mInFloat;
        }

        @Override public boolean liftedOverKeyboard() {
            return false;
        }

        @Override public boolean historyBand() {
            return mBareHistory && terminalReachesUp();
        }

        // ---- promote at rest (LinuxLayers): a Linux window's own layer under this frame ----

        /** The wall's corner arcs over a promoted pane, while the outline does not clip; null otherwise. */
        @Nullable private View mLayerMask;

        @Override public float layerCornerRadiusPx() {
            return radiusPx();
        }

        @Override public boolean layerAtRest() {
            Page page = null;
            for (android.view.ViewParent p = getParent(); p != null; p = p.getParent()) {
                if (p instanceof Page) {
                    page = (Page) p;
                    break;
                }
            }
            return mMotion == null && !mFading && !mGapResizing
                && mDragWidth < 0f && (page == null || page.mStripSpring == null);
        }

        @Nullable
        @Override public String layerCornerMaskRefusal() {
            // The Float clips everything to its own outline: arcs painted from in here would be cut
            // away, and its name strip, not the wall, stands behind the pane's top corners.
            if (mInFloat) return com.termux.app.wayland.LinuxLayerFrame.CORNERS_FLOAT;
            return null;
        }

        @Override public void setLayerCornerMask(@Nullable View mask) {
            if (mask == mLayerMask) {
                if (mask != null) syncLayerMask();
                return;
            }
            View old = mLayerMask;
            mLayerMask = mask;
            if (old != null && old.getParent() == this) removeView(old);
            if (mask != null) {
                if (mask.getParent() instanceof ViewGroup) ((ViewGroup) mask.getParent()).removeView(mask);
                addView(mask, new FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT,
                    FrameLayout.LayoutParams.MATCH_PARENT));
            }
            syncLayerMask();
            invalidate();
        }

        /**
         * The mask paints the corners the frame shows now, a gap drag's box as the frame's own: its
         * edges move with the box, nothing is laid out. Square (a bare window), there are none: a
         * mask of radius 0 would be a whole glass slab, so it hides and the outline clips again.
         */
        private void syncLayerMask() {
            View mask = mLayerMask;
            float radius = haloCornerPx();
            if (mask != null) {
                mask.setRight(Math.round(shownWidth()));
                mask.setBottom(Math.round(shownHeight()));
            }
            if (mask instanceof com.termux.app.terminal.PaneGlassBackdropView && radius > 0f)
                ((com.termux.app.terminal.PaneGlassBackdropView) mask).setCornerMaskRadius(radius);
            if (mask != null) mask.setVisibility(radius > 0f ? VISIBLE : INVISIBLE);
            setClipToOutline(mask == null || radius <= 0f);
        }

        @NonNull @Override public View layerFrameView() {
            return this;
        }

        /** The veil over the content: square under the outline's clip, rounded while the mask stands. */
        private void drawVeil(@NonNull Canvas canvas, @NonNull Paint paint) {
            if (mLayerMask == null) {
                canvas.drawRect(0, 0, shownWidth(), shownHeight(), paint);
            } else {
                float r = haloCornerPx();
                canvas.drawRoundRect(0, 0, shownWidth(), shownHeight(), r, r, paint);
            }
        }

        @Override
        protected void onSizeChanged(int w, int h, int oldw, int oldh) {
            super.onSizeChanged(w, h, oldw, oldh);
            // The rim's gradients are built here, with the foreground's own bounds, never in a draw.
            mRim.setBounds(0, 0, w, h);
            if (mBetween && mDragWidth < 0f) mDragRim.setBounds(0, 0, w, h);
            float radius = radiusPx();
            if (radius == mRadiusPx) {
                if (mTabBar != null) mTabBar.prepare();
                return;
            }
            mRadiusPx = radius;
            if (mTabBar != null && mTabBar.setLook(radius, mLook.glassOpacity(), paneTint(this)) | mTabBar.setCase(barCase())) invalidate();
            if (mTabBar != null) mTabBar.prepare();
            mRim.setCornerRadius(radius);
            if (mLayerMask != null) syncLayerMask();
            if (mGlass != null) mGlass.setCornerRadius(radius);
            else if (mGlassBlur > 0 || mGround == GROUND_SHELL) wearGround();
            invalidateOutline();
        }

        /** What this frame's ground is: a shell's (the pane draws it), a Linux app's, or a card's. */
        private static final int GROUND_SHELL = 0;
        private static final int GROUND_LINUX = 1;
        private static final int GROUND_CARD = 2;
        private int mGround = GROUND_SHELL;
        private boolean mGroundWorn;

        /**
         * A Linux window fades whole (its view's alpha) over the pane's own glass, which shows
         * through a see-through app. Other kinds (-1) draw their own ground.
         */
        void setLinuxOpacity(int percent) {
            int tintAlpha = PaneLook.glassAlpha(mLook.glassOpacity());
            if (mLinuxOpacity == percent && mGround == GROUND_LINUX && mGroundWorn
                && mGlassAlpha == tintAlpha && mGlassBlur == lookBlurDp()) return;
            mLinuxOpacity = percent;
            if (mPendingBar != null && mPendingBar.setLinuxOpacity(percent) && mJoinHost != null) {
                mPendingBar.prepare();
                mJoinHost.invalidate();
            }
            mGround = GROUND_LINUX;
            View content = getChildCount() > 0 ? getChildAt(0) : null;
            if (content != null) content.setAlpha(PaneLook.linuxAlpha(percent));
            learnGrownGround();
            wearGround();
        }

        /**
         * Whether the pane wears a glass picture (its backdrop over the wallpaper, blurred or, as
         * Clear and Prism wear it at no Blur, unblurred; or a Live picture), not a flat tint or
         * nothing: what a Float's solid ground may stand under, and what is aimed again after a move.
         */
        boolean wearsGlassPicture() {
            Drawable worn = getBackground();
            return worn != null && worn != mGlass;
        }

        /** The pane holds the Display: its picture covers the glass, and any light under it. */
        private boolean mHoldsDisplay;

        boolean holdsDisplay() {
            return mHoldsDisplay;
        }

        /**
         * The Display's surface shows as much as the frame does: it stands beneath the window, seen through a hole
         * that the alpha of what holds its view does not close.
         */
        private void fadeSurface() {
            if (!mHoldsDisplay || !SURFACES_FADE) return;
            android.view.SurfaceView surface = surfaceIn(this);
            float shown = mInFloat && getParent() instanceof View ? ((View) getParent()).getAlpha() : getAlpha();
            if (surface != null && surface.getAlpha() != shown) surface.setAlpha(shown);
        }

        @Nullable
        private android.view.SurfaceView surfaceIn(@NonNull ViewGroup group) {
            for (int i = 0; i < group.getChildCount(); i++) {
                View child = group.getChildAt(i);
                if (child instanceof android.view.SurfaceView) return (android.view.SurfaceView) child;
                android.view.SurfaceView in = child instanceof ViewGroup ? surfaceIn((ViewGroup) child) : null;
                if (in != null) return in;
            }
            return null;
        }

        /** The Display and the Assistant stand on the same glass, at the Windows Opacity and Blur. */
        void setCardGround(boolean display) {
            if (mHoldsDisplay != display) {
                mHoldsDisplay = display;
                applyRim();
            }
            fadeSurface();
            if (mGround == GROUND_CARD && mGroundWorn && mGlassAlpha == PaneLook.glassAlpha(mLook.glassOpacity())
                && mGlassBlur == lookBlurDp()) return;
            mGround = GROUND_CARD;
            wearGround();
        }

        private int mGlassAlpha = -1;
        private int mGlassBlur = -1;
        /** The flat tint {@link #mGlass} wears when no glass picture is (ARGB). */
        private int mFlatGround;

        /**
         * How much of the screen's ground stands behind this pane, 0 to 1. A bare window wears what the screen
         * round it wears, so as it fades the ground comes in and the two together stay as they were: whole
         * behind a glass picture, which covers it; by {@link PaneLook#groundBehind} behind a tint, never laid twice.
         * None behind one that is picked up: it dims to the wallpaper.
         */
        private float groundBehind() {
            float shown = getAlpha();
            if (!mBare || shown >= 1f || mPaneId == mCarried || mPaneId == mUnfading) return 0f;
            if (wearsGlassPicture()) return 1f;
            return PaneLook.groundBehind(shown, Color.alpha(mGround == GROUND_SHELL ? mWornGround : mFlatGround) / 255f);
        }

        // ---- between a Float and a full-screen pane ----

        /** How much this pane of the page looks a Float still, 1 to 0 on its way to full screen ({@link Page#showFloats}). */
        private float mAsFloat;
        /** Its pane is a Float, in full screen or on its way there or back. */
        private boolean mOfFloat;
        /** It wears a Float's glass over a tile's ({@link com.termux.app.chrome.GlassBetween}), until it has landed. */
        private boolean mBetween;
        /** The strength of the rim it has, or had, as a Float; NaN for what its cue says now. */
        private float mFloatRim = Float.NaN;
        /** The drawn rim's strength as a tile. */
        private float mTileRim;

        /** The ink of the title bar it has as a Float; 0 for a tile's own. */
        private int mBarInk;
        private boolean mBarPinned;

        /** Its title bar wears {@code ink}, a Float's, and the mark of a pinned one, from the next {@link #setTabBar} on. */
        private void wearFloatBar(int ink, boolean pinned) {
            mBarInk = ink;
            mBarPinned = pinned;
        }

        /** A slide takes it to full screen ({@code full}) or back to its box as a Float: it wears both glasses. */
        private void goBetween(boolean full) {
            // Its tiles leave the page at once on the way in: the rim stays what it was with them there.
            mFloatRim = full ? floatRim() : Float.NaN;
            if (mBetween) return;
            mBetween = true;
            // The render this comes in tells the desktop its ground at its end.
            if (mGroundWorn) wearGroundNow();
        }

        private float floatRim() {
            return !Float.isNaN(mFloatRim) ? mFloatRim
                : FocusRim.cueStrength(mFocused, mCrowded, mLook.rimOn()) * focusRimOpacity();
        }

        /** The slide has landed and the pane's glass is routed as a tile's: it wears that alone. */
        private void landGlass() {
            if (!mBetween) return;
            mBetween = false;
            mRim.setAlpha(255);
            wearGround();
        }

        private void setAsFloat(float share) {
            if (mAsFloat == share) return;
            mAsFloat = share;
            com.termux.app.chrome.GlassBetween.apply(getBackground(), share);
            shadeDragRim();
            haloMoved();
            invalidate();
        }

        /** The rim at the drag box: a tile's {@code strength}, and a Float's as much as the pane looks one. */
        private void cueDragRim(int colour, float strength) {
            mTileRim = strength;
            mDragRim.setCue(colour, mBetween ? Math.max(strength, floatRim()) : strength);
            shadeDragRim();
        }

        private void shadeDragRim() {
            float most = mDragRim.strength();
            float now = mBetween ? mTileRim + (floatRim() - mTileRim) * mAsFloat : most;
            mDragRim.setAlpha(most > 0f ? Math.round(255f * Math.min(1f, now / most)) : 255);
        }

        /** The Blur this frame's glass wears: a Float's raised, a tile's the panes' own. */
        private int lookBlurDp() {
            return mInFloat ? mLook.floatGlassBlurDp() : mLook.glassBlurDp();
        }

        /**
         * The ground as the look has it: over the shared blurred wallpaper when the Windows Blur is
         * on (no sampler of its own), else a flat tint. A shell's tint is the pane's own, so only
         * its backdrop is worn here.
         */
        private void wearGround() {
            wearGroundNow();
            // A bare window's glass runs on to the screen's edges, a split one's under the chrome:
            // the desktop hears it changed, once the frame wears what it reports.
            if (mWornGroundListener != null) mWornGroundListener.run();
        }

        private void wearGroundNow() {
            int tintPercent = mGround == GROUND_SHELL ? 0 : mLook.glassOpacity();
            mGlassAlpha = PaneLook.glassAlpha(mLook.glassOpacity());
            mGlassBlur = lookBlurDp();
            mGroundWorn = true;
            // Live through the glass service: the route the desktop set at rest picks the draw.
            // Asked at no blur too: the glass service lets the pane's entry go.
            Drawable glass = mOfFloat
                ? mLook.fullScreenGlass(radiusPx(), this, tintPercent, mPaneId, !mBetween,
                    mGround == GROUND_SHELL || !mBetween ? null : flatGround())
                : mLook.glass(radiusPx(), this, tintPercent, mPaneId, mInFloat);
            com.termux.app.chrome.GlassBetween.apply(glass, mAsFloat);
            // A Float's ground stands under a picture only: it is drawn again as the picture comes or goes.
            if (mInFloat && getParent() instanceof View) ((View) getParent()).invalidate();
            // The old glass no longer tells this frame anything; the new one tells it when a swap
            // of its picture changes whether it shows the light.
            com.termux.app.chrome.UnderLight.watch(getBackground(), null);
            if (glass != null) {
                mGlass = null;
                bend(glass);
                if (mEdgeOut >= 0f) com.termux.app.chrome.GlassEdge.apply(glass, mEdgeOut);
                setBackground(glass);
                if (!mInFloat) com.termux.app.chrome.UnderLight.watch(glass, mOnLightsChanged);
                // A new glass is out until lit: it takes the cue as it stands, or the rim stands in.
                applyRim();
                return;
            }
            if (mGround == GROUND_SHELL) {
                mGlass = null;
                setBackground(null);
                applyRim();
                return;
            }
            mGlass = flatGround();
            setBackground(mGlass);
            applyRim();
        }

        /** The flat tint a pane wears where it has no glass, in the look's colour now ({@link #mFlatGround}). */
        @NonNull
        private GradientDrawable flatGround() {
            GradientDrawable ground = mGlass != null ? mGlass : new GradientDrawable();
            ground.setCornerRadius(radiusPx());
            mFlatGround = androidx.core.graphics.ColorUtils.setAlphaComponent(
                mLook.groundColour(com.google.android.material.color.MaterialColors.getColor(this,
                    com.google.android.material.R.attr.colorSurface, Color.BLACK)), mGlassAlpha);
            ground.setColor(mFlatGround);
            return ground;
        }

        /** The titlebar's side changed: the bar, the content's inset and the outline follow. */
        void titleBarMoved() {
            if (mTabBar == null || !mTabBar.setAtBottom(titleBarAtBottom())) return;
            mTabBar.prepare();
            mTabBar.dismissButtons();
            syncTerminalInset();
            invalidateOutline();
            invalidate();
        }

        /** Takes the look again: corners, rim, dim, and the ground. */
        void restyle() {
            mRadiusPx = -1f;
            onSizeChanged(getWidth(), getHeight(), getWidth(), getHeight());
            mRimLaid = false;
            applyRim();
            if (mGround == GROUND_LINUX && mLinuxOpacity >= 0) {
                View content = getChildCount() > 0 ? getChildAt(0) : null;
                if (content != null) content.setAlpha(PaneLook.linuxAlpha(mLinuxOpacity));
            }
            wearGround();
            if (mTabBar != null) {
                mTabBar.setLook(barCornerPx(), mLook.glassOpacity(), paneTint(this));
                mTabBar.setCase(barCase());
                mTabBar.prepare();
            }
            haloMoved();
            invalidate();
        }

        private boolean mRimLaid;
        /** Two or more panes share the Workspace: the focused one's rim is the focus cue ({@link FocusRim}). */
        private boolean mCrowded;

        /** Only a change of the count restyles the rim; a focus change restyles the two panes involved. */
        void setCrowded(boolean crowded) {
            if (mCrowded == crowded) return;
            mCrowded = crowded;
            if (mFocused) applyRim();
        }

        /** The rim's colour without its alpha: the alpha is its opacity ({@link #focusRimOpacity}). */
        private int focusRimColour() {
            return RimColour.resolve(getContext(), mLook.rimColour()) | 0xFF000000;
        }

        /** The rim's opacity, 0 to 1: what the cue, the light under the glass and the halo are scaled by; 0 draws nothing. */
        private float focusRimOpacity() {
            return RimColour.opacity(RimColour.resolve(getContext(), mLook.rimColour()));
        }
        /** A Float's content has no rim of its own (the Float wears it); this is its focus, for the dim. */
        private boolean mDimFocus;

        void setDimFocus(boolean focused) {
            if (mDimFocus == focused) return;
            mDimFocus = focused;
            if (mLook.unfocusedDimPercent() > 0) invalidate();
        }

        /** The focus cue's strength now: the light beneath the glass ({@link FocusRim#underLight}). */
        float underLightNow() {
            return mUnderLight;
        }

        float dragRimCueNow() {
            return mDragRim.strength();
        }

        /** The drawn rim's strength now: the cue where the light is not seen, else 0. */
        float rimCueNow() {
            return mRim.strength();
        }

        // The halo just outside the outline (FocusHalo): its strength and colour, set at a cue
        // change; the page's strip draws it beneath the panes, where the outline cannot clip it.
        private float mHalo;
        private int mHaloColour;

        /** The halo's strength now ({@link FocusHalo#strength}), 0 when it shows nothing. */
        float haloNow() {
            return mHalo * (1f - mAsFloat);
        }

        int haloColour() {
            return mHaloColour;
        }

        /** Whether the strip draws this frame's halo: lit and shown. */
        boolean drawsHalo() {
            return haloNow() > 0f && getVisibility() == VISIBLE && getAlpha() > 0f;
        }

        /**
         * Where the halo may show, in the frame's own px, into {@code out}: everywhere ({@code reachPx}
         * past every side) for a whole frame; for one cut by its window or a keyboard cover, only past
         * the sides the cut leaves whole, so no halo rings what does not show.
         */
        void haloRoom(float reachPx, @NonNull android.graphics.RectF out) {
            float w = shownWidth();
            float h = shownHeight();
            out.set(-reachPx, -reachPx, w + reachPx, h + reachPx);
            if (!mClipped) return;
            if (mClip.isEmpty()) {
                // Nothing of the frame shows (a cover it does not meet): no halo either.
                out.setEmpty();
                return;
            }
            if (mClip.left > 0) out.left = mClip.left;
            if (mClip.top > 0) out.top = mClip.top;
            if (mClip.right < w) out.right = mClip.right;
            if (mClip.bottom < h) out.bottom = mClip.bottom;
            if (fadesCut()) {
                // A side that dissolves takes the halo's rings on its neighbours back to where the
                // fade starts, so no ring outlines what has faded to clear.
                mHaloRoomSides[0] = out.left;
                mHaloRoomSides[1] = out.top;
                mHaloRoomSides[2] = out.right;
                mHaloRoomSides[3] = out.bottom;
                if (PushedEdge.haloRoom(mHaloRoomSides, mCutReach)) {
                    out.set(mHaloRoomSides[0], mHaloRoomSides[1], mHaloRoomSides[2], mHaloRoomSides[3]);
                } else {
                    out.setEmpty();
                }
            }
        }

        /** The corner the halo and a layer's mask follow: the drag box's while a gap drags, else the frame's. */
        float haloCornerPx() {
            if (mDragWidth < 0f) return radiusPx();
            float corner = PaneLook.cornerPx(mLook.cornerDp(), mDensity, Math.round(mDragWidth), Math.round(mDragHeight));
            // A bare window's corners are square: they round, or square off, as its edge comes or goes.
            return corner * (1f - edgeOut());
        }

        float haloWidth() {
            return shownWidth();
        }

        float haloHeight() {
            return shownHeight();
        }

        /** The strip draws the halo: it records again (a property of this frame alone would not). */
        private void invalidateHalo() {
            android.view.ViewParent parent = getParent();
            if (parent instanceof Page.Strip) ((Page.Strip) parent).haloMoved();
        }

        /** The frame moved, scaled, faded or was cut: a lit halo follows it. Nothing while unlit. */
        private void haloMoved() {
            if (mHalo > 0f) invalidateHalo();
        }

        @Override public void setTranslationX(float x) {
            if (x == getTranslationX()) return;
            super.setTranslationX(x);
            haloMoved();
        }

        @Override public void setTranslationY(float y) {
            if (y == getTranslationY()) return;
            super.setTranslationY(y);
            // A lift over the keyboard, or its end, moves the frame from outside ({@link #lifted}).
            if (mBoxed && (y != mOwnDy || mClipLifted)) applyClip();
            haloMoved();
        }

        @Override public void setScaleX(float scale) {
            if (scale == getScaleX()) return;
            super.setScaleX(scale);
            haloMoved();
        }

        @Override public void setScaleY(float scale) {
            if (scale == getScaleY()) return;
            super.setScaleY(scale);
            haloMoved();
        }

        @Override public void setAlpha(float alpha) {
            if (alpha == getAlpha()) return;
            super.setAlpha(alpha);
            fadeSurface();
            haloMoved();
        }

        @Override public void setVisibility(int visibility) {
            boolean changed = visibility != getVisibility();
            super.setVisibility(visibility);
            if (changed) haloMoved();
        }

        /**
         * Also squares a pane's corners on the titlebar's edge: the frame's outline rounds the
         * pane, and the bar is the padding on its side. A shell's pane stands inside its holder,
         * a Linux window's is the child itself.
         */
        @NonNull private final Runnable mTellLine = this::tellLine;

        private void tellLine() {
            java.util.function.IntConsumer moved = mStripMoved;
            if (moved != null && inLine()) moved.accept(levelHolding(mPaneId));
        }

        @Override protected void onLayout(boolean changed, int left, int top, int right, int bottom) {
            super.onLayout(changed, left, top, right, bottom);
            // The clip and the fade were worked out before this layout, from where the frame stood
            // and its size then: a pane moved or shortened (the keyboard rising) is cut where it is now.
            if (changed && (mBoxed || mCover != null)) applyClip();
            if (changed) haloMoved();
            centreCard();
            // How much of the title line shows was worked out before this layout too: a window just
            // dropped here had no width then. Out of this pass, since the line may ask for one.
            if (changed && inLine()) AtOnce.post(this, mTellLine);
            for (int i = 0; i < getChildCount(); i++) {
                View child = getChildAt(i);
                if (child == mLayerMask) continue;
                com.termux.app.terminal.PaneContentFrame.squareEdgesOf(child,
                    getPaddingTop() > 0, getPaddingBottom() > 0);
            }
            View mask = mLayerMask;
            if (mask != null && mask.getParent() == this) {
                // The mask paints the frame's own corners, title bar band included: the whole frame,
                // not the padded content box a child is laid out in.
                int w = right - left;
                int h = bottom - top;
                if (mask.getMeasuredWidth() != w || mask.getMeasuredHeight() != h) {
                    mask.measure(MeasureSpec.makeMeasureSpec(w, MeasureSpec.EXACTLY),
                        MeasureSpec.makeMeasureSpec(h, MeasureSpec.EXACTLY));
                }
                mask.layout(0, 0, w, h);
                if (hasDragBox()) syncLayerMask();
            }
        }

        /**
         * The focus cue as it stands, in a step (nothing repaints at rest): the light beneath the
         * glass where the glass shows it, else the drawn rim ({@link FocusRim#rimStrength}). Whether
         * the glass shows it is what {@link com.termux.app.chrome.UnderLight#apply} reached: a
         * program that runs over a backdrop. A Float's content is never lit: the Float wears its own
         * rim. Run at a cue change or a re-dress, never per frame.
         */
        private void applyRim() {
            int colour = focusRimColour();
            float opacity = focusRimOpacity();
            // An opaque Linux app covers the glass, as the Display does: the lamp could not be seen through it.
            int covers = mGround == GROUND_LINUX ? mLinuxOpacity : mHoldsDisplay ? 100 : 0;
            // A bare window's pane wears no cue: it is the only one on screen.
            boolean rimOn = mLook.rimOn() && !mBare;
            boolean crowded = mCrowded && !mBare;
            float light = mInFloat ? 0f
                : FocusRim.underLight(mFocused, crowded, rimOn, mLook.glassOpacity(), covers) * opacity;
            boolean draws = com.termux.app.chrome.UnderLight.apply(getBackground(), colour, light) && !mInFloat;
            float rim = FocusRim.rimStrength(mFocused, crowded, rimOn, mLook.glassOpacity(), covers, draws)
                * opacity;
            mRimLaid = true;
            float halo = FocusHalo.strength(mInFloat, mFocused, crowded, rimOn) * opacity;
            if (halo != mHalo || (halo > 0f && colour != mHaloColour)) {
                mHalo = halo;
                mHaloColour = colour;
                invalidateHalo();
            }
            mRim.setCue(colour, rim);
            // A drag's preview wears its own rim (the laid-out one is hidden): it follows the cue too.
            if (mDragWidth >= 0f || mBetween) cueDragRim(colour, rim);
            if (light == mUnderLight && (colour == mUnderColour || light == 0f)) return;
            mUnderLight = light;
            mUnderColour = colour;
            invalidate();
        }

        // What the pane wears on its top border (TilingTabStrip): its pane pill, or a tab
        // group's tab bar, drawn over the frame's top edge inside its outline, never a view.
        @Nullable TilingTabStrip mTabBar;
        /** What a screen reader finds in the header (it is drawn, so its parts are virtual views). */
        @Nullable private PaneHeaderAccess mHeaderAccess;
        private boolean mTabBarOn;
        /** The touch went down on the tab bar: the bar takes all of it. */
        private boolean mTabTouch;

        /**
         * Shows {@code tabs} along the top, {@code shown}'s marked (null for none): a tap, swipe or
         * hold on them goes to {@code listener}. Drawn again only when what it shows changed.
         */
        void setTabBar(@Nullable List<TilingTabStrip.Tab> tabs, long shown, boolean maximised,
                       @NonNull TilingTabStrip.Listener listener) {
            if (tabs == null || tabs.isEmpty()) {
                dropTabBar();
                return;
            }
            if (mTabBar == null) {
                int ink = com.google.android.material.color.MaterialColors.getColor(this,
                    com.google.android.material.R.attr.colorOnSurface, Color.WHITE);
                mTabBar = new TilingTabStrip(this, listener, ink, BorderGrabber.accent(getContext()));
                mHeaderAccess = new PaneHeaderAccess(this, () -> hasTabBar() ? mTabBar : null);
                offerHeaderAccess();
            }
            boolean changed = mTabBar.setGround(dragGroundColour());
            if (mBarInk != 0) changed |= mTabBar.setDefaultInk(mBarInk) | mTabBar.setPinned(mBarPinned);
            changed |= mTabBar.setAtBottom(titleBarAtBottom());
            changed |= syncLine();
            changed |= mTabBar.set(tabs, shown, maximised);
            changed |= joinTopRow(mTabBar, this);
            // A carry's landing was cleared from this row: plan it again so the parted row comes back.
            if (mTabBar.takeLandingCleared() && mCarried != NavigationDrop.NO_PANE) layoutsChanged();
            changed |= mTabBar.setFocused(mFocused);
            changed |= mTabBar.setCardOpen(shown == mCardPane);
            mTabBar.prepare();
            if (changed || !mTabBarOn) {
                mTabBarOn = true;
                if (mHeaderAccess != null) mHeaderAccess.invalidateRoot();
                invalidate();
            }
        }

        private void dropTabBar() {
            if (!mTabBarOn) return;
            mTabBarOn = false;
            if (mTabBar != null) {
                mTabBar.release();
                mTabBar.setTopRow(0);
            }
            leaveTopRow();
            mPendingBar = null;
            if (mHeaderAccess != null) mHeaderAccess.invalidateRoot();
            invalidate();
        }

        @Override
        protected boolean dispatchHoverEvent(MotionEvent event) {
            if (mHeaderAccess != null && mNotReady == null && hasTabBar() && mHeaderAccess.dispatchHoverEvent(event)) return true;
            return super.dispatchHoverEvent(event);
        }

        /** Whether this frame wears a tab group's tabs as its top bar. */
        boolean hasTabBar() {
            return mTabBarOn && !mInFloat && mTabBar != null;
        }

        /** The bar goes as the slide to full screen lands. */
        private boolean mBarGoes;
        /** The bar came with a slide back from full screen: the frame is laid out without it until that lands. */
        private boolean mBarComes;
        /** How much of the bar shows, 0 to 1: it fades as the pane goes to full screen or comes back. */
        private float mBarShown = 1f;

        /** Whether the frame is laid out with its bar. */
        private boolean barLaid() {
            return hasTabBar() && !mBarComes;
        }

        /** Whether the frame has its bar once a slide has landed. */
        boolean barStays() {
            return hasTabBar() && !mBarGoes;
        }

        /** The render gives this frame its bar ({@code on}) or takes it, and a slide to full screen or back moves the frame. */
        private void turnBar(boolean on) {
            if (on && !hasTabBar()) {
                mBarComes = true;
                mBarShown = 0f;
            }
            mBarGoes = !on;
        }

        float barShown() {
            return mBarShown;
        }

        void setBarShown(float shown) {
            if (mBarShown == shown) return;
            mBarShown = shown;
            if (hasTabBar()) invalidate();
        }

        /** The slide landed: the bar is there whole and has its room, or it is gone. */
        void landBar() {
            boolean goes = mBarGoes;
            if (!goes && !mBarComes) return;
            mBarGoes = false;
            mBarComes = false;
            mBarShown = 1f;
            if (goes) dropTabBar();
            syncTerminalInset();
            invalidate();
        }

        @Override
        protected void onDetachedFromWindow() {
            leaveTopRow();
            if (mTabBar != null) mTabBar.release();
            mTabTouch = false;
            mSwipe = SWIPE_IDLE;
            if (mHeldSwipe == this) mHeldSwipe = null;
            if (mSwipePage != null) {
                mSwipePage.swipeEnd();
                mSwipePage = null;
            }
            if (mSwipeVelocity != null) {
                mSwipeVelocity.recycle();
                mSwipeVelocity = null;
            }
            super.onDetachedFromWindow();
        }

        /** Where the pane stood on screen when its glass was last drawn; MIN_VALUE until then. */
        private final int[] mAimedAt = {Integer.MIN_VALUE, Integer.MIN_VALUE};
        private final int[] mAimNow = new int[2];
        private final Rect mSight = new Rect();

        /**
         * Draws the pane again when it wears the blurred wallpaper and stands somewhere else on
         * screen than when its glass was last aimed ({@link #aimGlass}); true when it did.
         * Allocation-free.
         */
        boolean aimIfMoved() {
            // Folded away behind a tab it is not drawn (draw), so it would ask again in every frame.
            if (!wearsGlassPicture() || !isShown() || hiddenByCover()) return false;
            getLocationOnScreen(mAimNow);
            if (mAimNow[0] == mAimedAt[0] && mAimNow[1] == mAimedAt[1]) return false;
            // Out of sight it waits: it is aimed in the frame that brings it into sight. A bar of
            // it on the chrome's line shows on its own.
            if (mLineView == null && !getGlobalVisibleRect(mSight)) return false;
            invalidate();
            return true;
        }

        @Override
        public void draw(Canvas canvas) {
            // Folded away it stands whole behind the pane in front, and its empty clip does not hide it:
            // Android draws a view with a square outline (a bare pane's) in full when nothing of it is
            // left. A picture of the pane, on a software canvas, is still taken.
            if (hiddenByCover() && canvas.isHardwareAccelerated()) return;
            // The glass reads its place as it is drawn (GlassAnchor.screen): this is where it aimed.
            if (wearsGlassPicture()) getLocationOnScreen(mAimedAt);
            // A pushed pane dissolves at its window's edge: drawn whole into a layer of what shows
            // of it, then taken away towards each cut side (glass, text and rim together). The
            // layer lives for this draw only, and only while a push cuts the frame. A software
            // canvas is a picture of the whole pane (PanePictures), never the cut sliver.
            boolean fades = fadesCut() && canvas.isHardwareAccelerated();
            int layer = fades
                ? canvas.saveLayer(mClip.left, mClip.top, mClip.right, mClip.bottom, null)
                : -1;
            drawUnderLayerMask(canvas);
            drawDragBox(canvas);
            if (fades) {
                mCutFade.erase(canvas, mCutReach, mClip.left, mClip.top, mClip.right, mClip.bottom);
                canvas.restoreToCount(layer);
            }
        }

        @Override
        protected void dispatchDraw(Canvas canvas) {
            drawGrownGround(canvas);
            drawSideGround(canvas);
            drawOffScreen(canvas);
            drawUnderDockLine(canvas);
            if (mContentShifted || topBarOnItsWay() || mShaped != null) {
                int saved = canvas.save();
                // A terminal that reaches up under the top row goes on showing there, over the bar that leaves.
                boolean above = topBarLeaves() && terminalReachesUp();
                canvas.clipRect(getPaddingLeft(), above ? 0f : roomTopPx(), shownWidth() - getPaddingRight(),
                    shownHeight() - roomBottomPx());
                if (above) canvas.clipOutRect(0f, barTopNowPx(), shownWidth(), roomTopPx());
                super.dispatchDraw(canvas);
                canvas.restoreToCount(saved);
            } else {
                super.dispatchDraw(canvas);
            }
            float mode = mModeLook.now();
            int dim = PaneLook.veilAlpha(mInFloat ? mDimFocus : mFocused, mLook.unfocusedDimPercent(),
                mode);
            if (dim > 0) {
                if (mVeil == null) mVeil = new Paint();
                mVeil.setStyle(Paint.Style.FILL);
                mVeil.setColor(Color.argb(dim, 0, 0, 0));
                drawVeil(canvas, mVeil);
            }
            if (mode > 0f) {
                if (mVeil == null) mVeil = new Paint(Paint.ANTI_ALIAS_FLAG);
                float stroke = PaneLook.NAVIGATION_RIM_DP * mDensity;
                float radius = radiusPx();
                mVeil.setAntiAlias(true);
                mVeil.setStyle(Paint.Style.STROKE);
                mVeil.setStrokeWidth(stroke);
                mVeil.setColor(androidx.core.graphics.ColorUtils.setAlphaComponent(PaneLook.NAVIGATION_RIM_COLOUR,
                    Math.round(Color.alpha(PaneLook.NAVIGATION_RIM_COLOUR) * mode)));
                canvas.drawRoundRect(stroke / 2f, stroke / 2f, shownWidth() - stroke / 2f,
                    shownHeight() - stroke / 2f, radius, radius, mVeil);
                mVeil.setStyle(Paint.Style.FILL);
            }
            // A terminal draws its lines with its text.
            if (mRetroSkin != null && mRetroSkin.worn() != null && mRetroLines != null && mGround != GROUND_SHELL && linedBox(mCovered)) {
                mRetroLines.drawOver(canvas, this, mCovered);
            }
            drawCabinet(canvas);
            // A title line's bar is drawn by the chrome's line, over the row's glass.
            if (hasTabBar() && !inLine()) {
                int saved = canvas.save();
                leaveOutLine(canvas);
                drawBar(canvas, 0);
                canvas.restoreToCount(saved);
            }
            if (!mInFloat) drawBarTint(canvas);
            drawStateMark(canvas);
        }

        @Nullable private com.termux.app.chrome.RetroCaseSkin.Cabinet mCabinet;

        /**
         * A tiled shell's cabinet, in the room its text keeps from the edge. A bare pane is the whole
         * screen, and a Linux window or the Display fills its pane to the edge: those have none. A
         * Float's is its frame's ({@link FloatFrame#dispatchDraw}).
         */
        private void drawCabinet(@NonNull Canvas canvas) {
            if (mInFloat || mGround != GROUND_SHELL || !hasTabBar()) return;
            // A pane turning bare or framed carries its bar to or from the title line: its frame fades by that.
            float shown = barOnItsWay() ? 1f - mNearLine : mBare || inLine() ? 0f : 1f;
            if (shown <= 0f) return;
            boolean atBottom = mTabBar.atBottom();
            mCabinet = TilingDesktopView.this.drawCabinet(canvas, mCabinet, shownWidth(), shownHeight(),
                atBottom ? 0f : roomTopPx(), atBottom ? mTabBar.heightPx() : 0f, shown);
        }

        @NonNull private final Rect mLineClip = new Rect();

        @NonNull private final Paint mSideGround = new Paint();

        /**
         * Beside a framed Linux window that stands clear of a camera at the pane's side: the app's own ground, or
         * where none is known what the title bar wears off the app, so no strip of glass stands between them.
         * A bare or a full-screen one stands on the screen's glass there, as it does below.
         */
        private void drawSideGround(@NonNull Canvas canvas) {
            if (mInFloat || mGround != GROUND_LINUX || mSideLeft + mSideRight == 0) return;
            float shown = framedShare();
            if (shown <= 0f) return;
            int ground = grownGroundColour();
            if (ground == 0 && hasTabBar() && appFillsPane()) ground = mTabBar.rowColour();
            if (Color.alpha(ground) == 0) return;
            mSideGround.setColor(ground);
            mSideGround.setAlpha(Math.round(Color.alpha(ground) * shown));
            float top = roomTopPx();
            float bottom = shownHeight() - roomBottomPx();
            if (mSideLeft > 0) canvas.drawRect(0f, top, mSideLeft, bottom, mSideGround);
            if (mSideRight > 0) canvas.drawRect(shownWidth() - mSideRight, top, shownWidth(), bottom, mSideGround);
        }

        private boolean appFillsPane() {
            View app = getChildCount() > 0 ? getChildAt(0) : null;
            return app instanceof AppGround && ((AppGround) app).fillsPane();
        }

        /**
         * How much this pane is a framed one, 0 to 1. Turning bare or framed it carries its bar to or from the
         * title line; on its way to or from full screen its bar fades, and its frame with it.
         */
        private float framedShare() {
            if (barOnItsWay()) return 1f - mNearLine;
            if (mBarComes) return mLandsBare ? 0f : mBarShown;
            if (mBarGoes) return mBare ? 0f : mBarShown;
            return mBare || inLine() ? 0f : 1f;
        }

        /** Whether it is bare once the motion that holds its look lands; {@link #mBare} with none. */
        private boolean mLandsBare;

        void landsBare(boolean bare) {
            mLandsBare = bare;
        }

        /** Leaves out of {@code canvas} what the title line this bar goes to or leaves covers now: its glass would show it twice. */
        private void leaveOutLine(@NonNull Canvas canvas) {
            float edge = lineEdgePx();
            if (Float.isNaN(edge)) return;
            if (mBarLine.atBottom) canvas.clipRect(0f, 0f, shownWidth(), edge);
            else canvas.clipRect(0f, edge, shownWidth(), shownHeight());
        }

        /**
         * Where the title line this bar goes to or leaves ends on the pane's side, px down the frame: a top one
         * covers what is over it, a bottom one what is under it. NaN while there is none.
         */
        private float lineEdgePx() {
            View line = mLineView;
            if (line == null || !barOnItsWay() || line.getVisibility() != VISIBLE) return Float.NaN;
            if (!line.getClipBounds(mLineClip)) mLineClip.set(0, 0, line.getWidth(), line.getHeight());
            if (mLineClip.isEmpty()) return Float.NaN;
            line.getLocationInWindow(mLineAt);
            getLocationInWindow(mFrameAt);
            return mLineAt[1] - mFrameAt[1] + (mBarLine.atBottom ? mLineClip.top : mLineClip.bottom);
        }

        @Override public float lineFade() {
            return mBarShown;
        }

        /**
         * This frame's own title bar, where it stands now: on its own ground, or in a line's ink
         * ({@code lineInk}), which fades whole ({@link #lineFade}).
         */
        private void drawBar(@NonNull Canvas canvas, int lineInk) {
            float grown = shownWidth() - getWidth();
            // On its way to or from a title line its parts go to where that has them.
            BareLine line = mBarLine;
            float left = mBarInLeft + (line == null ? 0f : mTabBar.lineNameIn(line.left, line.cornerPx) * mNearLine);
            float right = mBarInRight + (line == null ? 0f : mTabBar.linePillIn(line.right, line.cornerPx) * mNearLine);
            if (mBarShown <= 0f) return;
            int saved = mBarShown >= 1f || lineInk != 0 ? canvas.save()
                // The box, not the frame's laid-out size: a pane that grows has its bar past that.
                : canvas.saveLayerAlpha(0f, 0f, shownWidth(), shownHeight(), Math.round(255f * mBarShown));
            canvas.translate(0f, titleBarShiftPx() + barDownPx());
            if (lineInk == 0) mTabBar.draw(canvas, grown, left, right);
            else mTabBar.drawOnLine(canvas, grown, left, right, lineInk);
            canvas.restoreToCount(saved);
        }

        /** True while {@link #drawUnderLayerMask} draws the layer's corner mask, after the frame's clip. */
        private boolean mDrawingLayerMask;

        /**
         * Over a Linux window's own layer the outline does not clip: the mask paints the wall into
         * the corners, outside the rounded rect. Everything else the frame draws (its ground, which
         * may be square, its content, bar, veils and rim) keeps to the rounded rect, as the outline
         * kept it; then the mask goes over all of it.
         */
        private void drawUnderLayerMask(@NonNull Canvas canvas) {
            View mask = mLayerMask;
            if (mask == null) {
                super.draw(canvas);
                return;
            }
            int unclipped = clipToCorners(canvas);
            super.draw(canvas);
            canvas.restoreToCount(unclipped);
            if (mask.getParent() != this || mask.getVisibility() != VISIBLE) return;
            mDrawingLayerMask = true;
            drawChild(canvas, mask, getDrawingTime());
            mDrawingLayerMask = false;
        }

        @Override
        protected boolean drawChild(@NonNull Canvas canvas, @NonNull View child, long drawingTime) {
            // The mask is drawn by drawUnderLayerMask, outside the clip that keeps the rest to the rounded rect.
            if (child == mLayerMask && !mDrawingLayerMask) return false;
            return super.drawChild(canvas, child, drawingTime);
        }

        /** The frame's rounded rect, while it wears a layer's corner mask; built where the radius or size changes. */
        @Nullable private android.graphics.Path mCornerClip;
        private float mCornerClipRadius = Float.NaN;
        private float mCornerClipWidth;
        private float mCornerClipHeight;

        /** Clips {@code canvas} to the frame's rounded rect; returns the count to restore to. */
        private int clipToCorners(@NonNull Canvas canvas) {
            int saved = canvas.save();
            float r = haloCornerPx();
            float w = shownWidth();
            float h = shownHeight();
            if (mCornerClip == null) mCornerClip = new android.graphics.Path();
            if (r != mCornerClipRadius || w != mCornerClipWidth || h != mCornerClipHeight) {
                mCornerClipRadius = r;
                mCornerClipWidth = w;
                mCornerClipHeight = h;
                mCornerClip.reset();
                mCornerClip.addRoundRect(0f, 0f, w, h, r, r, android.graphics.Path.Direction.CW);
            }
            canvas.clipPath(mCornerClip);
            return saved;
        }

        /**
         * The pane's state mark (#488) as a badge at its top right, below a tab bar when it wears
         * one: a bell on amber when it needs attention, a tick on green when it finished.
         */
        private void drawStateMark(@NonNull Canvas canvas) {
            WindowStateMark mark = markOf(mPaneId);
            // A title line wears the mark before its pill.
            if (!PaneMarkLook.draws(mark) || inLine()) return;
            float band = hasTabBar() && !mTabBar.atBottom()
                ? mTabBar.topOffset() + barDownPx() + mTabBar.heightPx() : mBareReachPx;
            PaneMarkLook.frameBadge(shownWidth() - mSideRight, band, mDensity, mBadge);
            mMarkPainter.draw(canvas, mark, mBadge[0], mBadge[1], mBadge[2], mBadge[3], mDensity);
        }

        /**
         * The titlebar takes its rows from the pane: the content
         * stands under it, or over it when the bar is at the bottom. Set only when it changed.
         */
        void syncTerminalInset() {
            // A Float's bar is its frame's: the Float sets this content's inset itself.
            if (mInFloat) return;
            // A line on the Dock keeps its room along the bottom: text never runs under the Dock.
            int below = barLaid() && mTabBar.atBottom() ? Math.round(mTabBar.heightPx()) : 0;
            int top = textTopPx() - textTopInsetPx();
            // Its reach under the capsules likewise: only a terminal's lines pass under them.
            if (mBareBelowPx > 0 && !terminalReachesDown()) below += mBareBelowPx;
            // A shell runs its rows' colours out to the frame's sides itself, its grid clear of them.
            int left = mGround == GROUND_SHELL ? 0 : mSideLeft;
            int right = mGround == GROUND_SHELL ? 0 : mSideRight;
            if (getPaddingTop() != top || getPaddingBottom() != below || getPaddingLeft() != left
                || getPaddingRight() != right) {
                setPadding(left, top, right, below);
            }
        }

        // The terminal whose row facing the bar the bar wears (TitleBarJoin), the bar and the view
        // that draws it; the terminal tells us when its edge rows changed, never per frame. A Linux
        // pane's rows come from the host instead ({@link #setLinuxEdgeRows}).
        private int mLinuxTopRow;
        private int mLinuxBottomRow;
        /** Whether the host has told this window's rows yet, none solid included. */
        private boolean mLinuxRowsTold;
        @Nullable private com.termux.view.TerminalView mJoinTerminal;
        @Nullable private TilingTabStrip mJoinBar;
        /** The bar last given to {@link #joinTopRow}, kept while detached so an attach joins again. */
        @Nullable private TilingTabStrip mPendingBar;
        @Nullable private View mJoinHost;
        @NonNull private final com.termux.view.TerminalView.EdgeRowListener mOnEdgeRows = this::onEdgeRows;

        /**
         * Has {@code bar} (drawn by {@code host}) wear the row of this frame's content that faces
         * it, when {@code bar}'s shown pane is a shell or a Linux window; true when the bar's look
         * changed. The terminal samples its edge rows for as long as it is watched, with the pane
         * margin fill left as it was; a Linux window's come from the host.
         */
        boolean joinTopRow(@NonNull TilingTabStrip bar, @NonNull View host) {
            mPendingBar = bar;
            mJoinHost = host;
            PaneKind kind = bar.shown();
            com.termux.view.TerminalView terminal = kind == PaneKind.SHELL ? terminalIn(this, 0) : null;
            if (terminal != mJoinTerminal) {
                if (mJoinTerminal != null) mJoinTerminal.removeEdgeRowListener(mOnEdgeRows);
                mJoinTerminal = terminal;
            }
            // Again every time: a terminal holds one listener, and another frame may have taken it.
            if (terminal != null) terminal.setEdgeRowListener(mOnEdgeRows);
            mJoinBar = terminal != null || kind == PaneKind.LINUX_APP ? bar : null;
            boolean drawn = bar.setLinuxOpacity(kind == PaneKind.LINUX_APP && mLinuxOpacity >= 0 ? mLinuxOpacity : 100);
            if (terminal != mSteadyTerminal || bar != mSteadyBar || bar.shownId() != mSteadyPane
                || kind != mSteadyKind || bar.atBottom() != mSteadyAtBottom) {
                mSteadyTerminal = terminal;
                mSteadyBar = bar;
                mSteadyPane = bar.shownId();
                mSteadyKind = kind;
                mSteadyAtBottom = bar.atBottom();
                mSteadyRow.forget();
            }
            return wearRow(bar) | drawn;
        }

        // The row the bar wears, kept from blinking (SteadyRow), and whose row it is.
        @NonNull private final SteadyRow mSteadyRow = new SteadyRow();
        @Nullable private com.termux.view.TerminalView mSteadyTerminal;
        @Nullable private TilingTabStrip mSteadyBar;
        private long mSteadyPane;
        @Nullable private PaneKind mSteadyKind;
        private boolean mSteadyAtBottom;
        @NonNull private final Runnable mAskRowAgain = this::onEdgeRows;

        /**
         * Gives {@code bar} the colour of the row facing it, as steady as {@link SteadyRow} has it;
         * a row that says nothing more is asked once again when its answer has stood long enough.
         */
        private boolean wearRow(@NonNull TilingTabStrip bar) {
            removeCallbacks(mAskRowAgain);
            if (!rowIsRead(bar)) {
                mSteadyRow.forget();
                return bar.setTopRow(0);
            }
            long now = SystemClock.uptimeMillis();
            int row = mSteadyRow.see(sampledRow(mJoinTerminal, bar), now);
            long again = mSteadyRow.askAgainInMs(now);
            if (again > 0L) postDelayed(mAskRowAgain, again);
            return bar.setTopRow(row);
        }

        /**
         * Joins again with the bar last given to {@link #joinTopRow}, for content that arrived after
         * it (a shell attached once its bar was set) or a frame that is attached again; draws what
         * changed. Does nothing before a bar was given.
         */
        void rejoinTopRow() {
            TilingTabStrip bar = mPendingBar;
            View host = mJoinHost;
            if (bar == null || host == null) return;
            if (joinTopRow(bar, host)) {
                bar.prepare();
                host.invalidate();
            }
        }

        /** The terminal this frame's bar is watching, or null (for tests). */
        @Nullable
        com.termux.view.TerminalView joinedTerminal() {
            return mJoinTerminal;
        }

        /** Stops watching the terminal and the bar: terminals outlive frames, and must not keep a dead one. */
        private void leaveTopRow() {
            if (mJoinTerminal != null) mJoinTerminal.removeEdgeRowListener(mOnEdgeRows);
            mJoinTerminal = null;
            mJoinBar = null;
            mSteadyTerminal = null;
            mSteadyBar = null;
            removeCallbacks(mAskRowAgain);
        }

        @Override
        protected void onAttachedToWindow() {
            super.onAttachedToWindow();
            rejoinTopRow();
        }

        /**
         * The solid colours of the first and the last row of the Linux window this frame shows, as
         * the host read them (0 for a row that is not one); the bar facing the row wears it. Does
         * nothing when they are the ones held, and no bar means nothing to redress.
         */
        void setLinuxEdgeRows(int top, int bottom) {
            if (mLinuxRowsTold && mLinuxTopRow == top && mLinuxBottomRow == bottom) return;
            mLinuxRowsTold = true;
            mLinuxTopRow = top;
            mLinuxBottomRow = bottom;
            if (mSideLeft + mSideRight > 0) invalidate();
            if (mJoinBar == null) rejoinTopRow();
            else onEdgeRows();
        }

        /**
         * The rows of the Linux window this frame shows, {@code {top, bottom}} as last told, or null
         * when the host has said nothing of them yet: another window's are worn as they are, at once.
         */
        void startLinuxEdgeRows(@Nullable int[] rows) {
            int top = rows == null ? 0 : rows[0], bottom = rows == null ? 0 : rows[1];
            boolean told = rows != null;
            if (mLinuxRowsTold == told && mLinuxTopRow == top && mLinuxBottomRow == bottom) return;
            mSteadyBar = null;
            mLinuxRowsTold = told;
            mLinuxTopRow = top;
            mLinuxBottomRow = bottom;
            rejoinTopRow();
        }

        /** Whether the row facing {@code bar} has been read at all: a terminal reads its rows as it first draws. */
        private boolean rowIsRead(@NonNull TilingTabStrip bar) {
            if (bar.shown() == PaneKind.LINUX_APP) return mLinuxRowsTold;
            return mJoinTerminal != null && mJoinTerminal.getEdgeRowCount() > 0;
        }

        private int sampledRow(@Nullable com.termux.view.TerminalView terminal, @NonNull TilingTabStrip bar) {
            if (bar.shown() == PaneKind.LINUX_APP) return bar.atBottom() ? mLinuxBottomRow : mLinuxTopRow;
            if (terminal == null) return 0;
            return bar.atBottom() ? terminal.getEdgeRowSolidBottom() : terminal.getEdgeRowSolidTop();
        }

        private void onEdgeRows() {
            TilingTabStrip bar = mJoinBar;
            View host = mJoinHost;
            if (bar == null || host == null) return;
            if (wearRow(bar)) {
                bar.prepare();
                host.invalidate();
            }
        }

        @Nullable
        private com.termux.view.TerminalView terminalIn(@NonNull View view, int depth) {
            if (view instanceof com.termux.view.TerminalView) return (com.termux.view.TerminalView) view;
            if (depth > 3 || !(view instanceof ViewGroup)) return null;
            ViewGroup group = (ViewGroup) view;
            for (int i = 0; i < group.getChildCount(); i++) {
                com.termux.view.TerminalView found = terminalIn(group.getChildAt(i), depth + 1);
                if (found != null) return found;
            }
            return null;
        }

        /** Its pane is gone and the frame is on its way out ({@link LandingSlide#leave}): a picture, no more. */
        private boolean mLeaving;

        /**
         * The pane is gone: no touch and no screen reader meets the frame any more. Its shell is taken
         * from it as it goes, so it draws that shell's ground itself, {@code beside}'s when it never had one.
         */
        void leaveBeside(@NonNull PaneFrame beside) {
            mLeaving = true;
            tellReaders();
            if (mGround == GROUND_SHELL) {
                if (Color.alpha(mTakenGround) == 0) mTakenGround = beside.dragGroundColour();
                if (Color.alpha(mDragGround.getColor()) == 0) mDragGround.setColor(grownGroundColour());
            }
            if (mGround == GROUND_LINUX) mDragGround.setColor(grownGroundColour());
        }

        /** The ground of the shell last taken from the frame, clear or not. */
        private int mTakenGround;

        @Override
        public void onViewRemoved(View child) {
            super.onViewRemoved(child);
            if (mGround == GROUND_SHELL && child.getBackground() != null) mTakenGround = shellGroundOf(child);
        }

        /** Its terminal switched off as its pane closed: its screen is black for as long as the frame shows. */
        private boolean mSwitchedOff;
        /** How bright the line on that screen still is. */
        private float mOffLine;
        @Nullable private Paint mOffLinePaint;
        /** Half the line's thickness, soft edge and all, as {@link com.termux.app.terminal.PaneRetroEffect} draws it. */
        private static final float OFF_LINE_DP = 2f;
        /** How much of the slide the line takes to fade. */
        private static final float OFF_LINE_FADES_BY = 0.6f;

        /** The slide that takes the frame away has run {@code share} of its time. */
        void fadeOffLine(float share) {
            if (mOffLine == 0f) return;
            // Never brighter again: another close takes the slide over from where it stood.
            mOffLine = Math.min(mOffLine, Math.max(0f, 1f - share / OFF_LINE_FADES_BY));
            invalidate();
        }

        /**
         * The black screen of a terminal that switched off as its pane closed, and the line its picture was
         * down to in the middle of it: the terminal goes as the slide starts, and its frame takes them with it.
         */
        private void drawOffScreen(@NonNull Canvas canvas) {
            if (!mLeaving || !mSwitchedOff || terminal() != null) return;
            int screen = canvas.save();
            canvas.clipRect(getPaddingLeft(), roomTopPx(), shownWidth() - getPaddingRight(),
                shownHeight() - roomBottomPx());
            canvas.drawColor(Color.BLACK);
            canvas.restoreToCount(screen);
            if (mOffLine <= 0f) return;
            if (mOffLinePaint == null) {
                float half = OFF_LINE_DP * mDensity;
                mOffLinePaint = new Paint();
                mOffLinePaint.setShader(new android.graphics.LinearGradient(0f, -half, 0f, half,
                    new int[] {0x00FFFFFF, Color.WHITE, 0x00FFFFFF}, null, android.graphics.Shader.TileMode.CLAMP));
            }
            float half = OFF_LINE_DP * mDensity;
            mOffLinePaint.setAlpha(Math.round(255f * mOffLine));
            int saved = canvas.save();
            canvas.translate(0f, (roomTopPx() + shownHeight() - getPaddingBottom()) / 2f);
            canvas.drawRect(getPaddingLeft(), -half, shownWidth() - getPaddingRight(), half, mOffLinePaint);
            canvas.restoreToCount(saved);
        }

        /** Its pane is shown again after {@link #leaveBeside}. */
        void stay() {
            mLeaving = false;
            mSwitchedOff = false;
            mOffLine = 0f;
            tellReaders();
        }

        /** The terminal the frame shows, or null. */
        @Nullable
        com.termux.view.TerminalView terminal() {
            return terminalIn(this, 0);
        }

        void place(@NonNull ScrollingLayoutPolicy.Placement placement) {
            clearDragBox();
            setSides(Math.round(placement.reachLeft), Math.round(placement.reachRight));
            placeAt(this, placement.left, placement.top, placement.right, placement.bottom);
        }

        /** The part of the frame a keyboard-up cover leaves shown, in its own coordinates; null when whole. */
        @Nullable private Rect mCover;

        /**
         * Keyboard up: moved by the cover's offset and clipped to its strip or sliver ({@code cover}),
         * or whole again (null). Nothing is laid out, so the content keeps its size.
         */
        void setCover(@Nullable com.termux.app.tiling.KeyboardRoom.Shown cover) {
            boolean hid = hiddenByCover();
            placeCover(cover);
            if (hid == hiddenByCover()) return;
            tellReaders();
            // Folded away it draws nothing (see draw).
            invalidate();
        }

        /** A screen reader finds the frame unless its pane is gone or folded away behind another. */
        private void tellReaders() {
            setImportantForAccessibility(mLeaving || hiddenByCover()
                ? IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS : IMPORTANT_FOR_ACCESSIBILITY_AUTO);
        }

        private void placeCover(@Nullable com.termux.app.tiling.KeyboardRoom.Shown cover) {
            if (cover == null) {
                if (mCover == null) return;
                mCover = null;
                mOwnDy = 0f;
                if (getTranslationX() != 0f) setTranslationX(0f);
                if (getTranslationY() != 0f) setTranslationY(0f);
                applyClip();
                return;
            }
            mCover = new Rect(Math.round(cover.clipLeft), Math.round(cover.clipTop),
                Math.round(cover.clipRight), Math.round(cover.clipBottom));
            mOwnDy = cover.dy;
            if (getTranslationX() != cover.dx) setTranslationX(cover.dx);
            if (getTranslationY() != cover.dy) setTranslationY(cover.dy);
            applyClip();
        }

        /** Whether a keyboard-up cover shows nothing of the frame (folded into a tab, #487). */
        boolean hiddenByCover() {
            return mCover != null && mCover.isEmpty();
        }

        /** What of the frame shows, in its own coordinates, into {@code out}: less what its part, its window or the keyboard cuts. False when nothing does. */
        boolean shownPart(@NonNull Rect out) {
            if (mClipped) out.set(mClip);
            else out.set(0, 0, getWidth(), getHeight());
            return !out.isEmpty();
        }

        /**
         * Where the frame may show ({@link Windows.Placed#clip}), in its parent's coordinates (the
         * strip's): left, top, right, bottom. Only while {@link #mBoxed}: a Float shows whole.
         */
        @NonNull private final float[] mBox = new float[4];
        private boolean mBoxed;
        /** The frame's window, the same way. */
        private float mWindowLeft;
        private float mWindowRight;
        private float mWindowTop;
        private float mWindowBottom;
        /**
         * The translation down the frame gives itself: a keyboard cover's move or a gap drag's. Any
         * other is a lift over the keyboard ({@link #liftTarget}, the focused pane's cursor row
         * rising clear of it), and a lifted frame rises whole: its window does not cut it.
         */
        private float mOwnDy;
        /** Whether the clip was last worked out for a lifted frame. */
        private boolean mClipLifted;

        /** Whether the frame stands lifted over the keyboard ({@link #mOwnDy}). */
        private boolean lifted() {
            return getTranslationY() != mOwnDy;
        }
        @NonNull private final Rect mClip = new Rect();
        private boolean mClipped;

        /** Which sides a push has cut under the window's edge ({@link PushedEdge}); read by the draw. */
        private int mCutSides = PushedEdge.NONE;
        /** How far past each side the push carried the frame, px ({@link PushedEdge#cuts} order). */
        @NonNull private final float[] mCuts = new float[4];
        /** Each cut side's fade reach, px, as the draw takes it ({@link PushedEdge#reaches}). */
        @NonNull private final float[] mCutReach = new float[4];
        @NonNull private final float[] mReachNow = new float[4];
        /** The air beyond each side of the window, px, 0 at a side the frame's part ends short of; the same order. */
        @NonNull private final float[] mAir = new float[4];
        /** The halo's room as {@link PushedEdge#haloRoom} takes it; reused, so a draw allocates nothing. */
        @NonNull private final float[] mHaloRoomSides = new float[4];
        private boolean mCutFades;
        /** The clip the fade was last drawn against: a push that moves the edge redraws it there. */
        @NonNull private final Rect mCutClip = new Rect();
        @NonNull private final PushedEdgeFade mCutFade = new PushedEdgeFade();

        /** Whether this draw dissolves cut sides: a push cuts the frame and some of it shows. */
        private boolean fadesCut() {
            return mCutFades && mCutSides != PushedEdge.NONE && mClipped && !mClip.isEmpty();
        }

        /** The sides this frame dissolves now ({@link PushedEdge} bits); {@link PushedEdge#NONE} for none. */
        int dissolvingSides() {
            return fadesCut() ? mCutSides : PushedEdge.NONE;
        }

        /**
         * The frame tucks under {@code box}'s edges (its window's, or its part of it), wherever a push
         * moves it; {@code window} is the whole window, which has the air beyond.
         */
        void setWindowBox(@NonNull Page page, @Nullable Windows.Box box, @Nullable Windows.Box window) {
            mBoxed = box != null;
            mSlideAir = false;
            if (box != null) keepIn(box.left, box.top, box.right, box.bottom);
            setWindow(page, window);
            applyClip();
        }

        /** The frame's window on {@code page}, which has the air beyond; null for none. */
        void setWindow(@NonNull Page page, @Nullable Windows.Box window) {
            mWindowAirLeft = window == null ? 0 : page.airAt(window.left);
            mWindowAirRight = window == null ? 0 : page.airAt(window.right);
            mWindowLeft = window == null ? 0f : window.left;
            mWindowRight = window == null ? 0f : window.right;
            mWindowTop = window == null ? 0f : window.top;
            mWindowBottom = window == null ? 0f : window.bottom;
        }

        /** The air at its window's two sides, px. */
        private int mWindowAirLeft;
        private int mWindowAirRight;

        /** On its way in a slide the air past the frame's box goes with it ({@link #setSlideBox}); else its window has it. */
        private boolean mSlideAir;

        /**
         * The box the frame tucks under where a slide has it ({@link PaneStand#cut}, its eight numbers; null
         * for none); {@link #setDragBox}, which follows, or {@link #cutAgain} cuts it there.
         */
        void setSlideBox(@Nullable float[] box) {
            mBoxed = box != null;
            mSlideAir = box != null;
            if (box == null) return;
            keepIn(box[0], box[1], box[2], box[3]);
            System.arraycopy(box, 4, mAir, 0, 4);
        }

        /** The box the frame stands in changed where it stands ({@link #setSlideBox}). */
        void cutAgain() {
            applyClip();
        }

        /** What cuts the frame now, as {@link #setSlideBox} takes it; null when nothing can. */
        @Nullable
        float[] cutNow() {
            if (!mBoxed) return null;
            return new float[] {mBox[0], mBox[1], mBox[2], mBox[3], mAir[0], mAir[1], mAir[2], mAir[3]};
        }

        /** The frame's whole window, as {@link #setSlideBox} takes it; null when it has none. */
        @Nullable
        float[] windowNow() {
            if (mWindowRight <= mWindowLeft) return null;
            return new float[] {mWindowLeft, mWindowTop, mWindowRight, mWindowBottom,
                mWindowAirLeft, mAirTopPx, mWindowAirRight, mAirBottomPx};
        }

        /** A gap drag moved the edges the frame tucks under; {@link #setDragBox}, which follows, cuts it there. */
        void setDragClip(float left, float top, float right, float bottom) {
            if (mBoxed) keepIn(left, top, right, bottom);
        }

        private void keepIn(float left, float top, float right, float bottom) {
            mBox[0] = left;
            mBox[1] = top;
            mBox[2] = right;
            mBox[3] = bottom;
        }

        /**
         * The frame's clip: its window as it stands now (laid out and translated), less a keyboard
         * cover's strip or sliver. A frame wholly inside its window with no cover is not clipped.
         * Allocation-free: a drag calls it per move.
         */
        private void applyClip() {
            // Lifted over the keyboard the focused pane shows its whole height, its cursor row clear:
            // no cut and no fade at its top or bottom. Sideways its window still cuts it.
            mClipLifted = lifted();
            // The air is round the window: a part inside it is cut at its own edge.
            if (!mSlideAir) {
                mAir[0] = mBox[0] <= mWindowLeft + PushedEdge.EPS ? mWindowAirLeft : 0;
                mAir[1] = mBox[1] <= mWindowTop + PushedEdge.EPS ? mAirTopPx : 0;
                mAir[2] = mBox[2] >= mWindowRight - PushedEdge.EPS ? mWindowAirRight : 0;
                mAir[3] = mBox[3] >= mWindowBottom - PushedEdge.EPS ? mAirBottomPx : 0;
            }
            boolean any = false;
            LayoutParams params = getLayoutParams() instanceof LayoutParams ? (LayoutParams) getLayoutParams() : null;
            // Under a gap drag the box is the pane: one made smaller that stays inside its part is not cut.
            boolean dragged = mDragWidth >= 0f;
            int w = dragged || params == null ? Math.round(shownWidth()) : Math.max(params.width, getWidth());
            int h = dragged || params == null ? Math.round(shownHeight()) : Math.max(params.height, getHeight());
            mClip.set(0, 0, Math.max(0, w), Math.max(0, h));
            int cut = PushedEdge.NONE;
            if (mBoxed && params != null) {
                float x = params.leftMargin + getTranslationX();
                float y = params.topMargin + getTranslationY();
                // A pushed pane goes on under the air and dissolves where it ends.
                float boxTop = mClipLifted ? y : mBox[1];
                float boxBottom = mClipLifted ? y + h : mBox[3];
                cut = PushedEdge.cuts(x, y, x + w, y + h, mBox[0], boxTop, mBox[2], boxBottom, mAir, mCuts);
                int l = Math.round(mBox[0] - mAir[0] - x);
                int t = Math.round(boxTop - mAir[1] - y);
                int r = Math.round(mBox[2] + mAir[2] - x);
                int b = Math.round(boxBottom + mAir[3] - y);
                if (l > 0 || t > 0 || r < w || b < h) {
                    mClip.set(Math.max(0, l), Math.max(0, t), Math.min(w, r), Math.min(h, b));
                    // Pushed wholly out of its part: nothing of it shows.
                    if (mClip.left >= mClip.right || mClip.top >= mClip.bottom) mClip.setEmpty();
                    any = true;
                }
            }
            if (mCover != null) {
                if (!mClip.intersect(mCover)) mClip.setEmpty();
                any = true;
            }
            // The fade stands at the clip's edge: redraw it when a side changes, or a push moves the
            // edge or the reach.
            boolean fades = cut != PushedEdge.NONE && PushedEdge.reaches(mCuts, mClip.width(), mClip.height(),
                PushedEdge.REACH_DP * mDensity, mAir, mReachNow);
            if (cut == PushedEdge.NONE) java.util.Arrays.fill(mReachNow, 0f);
            boolean reachMoved = !java.util.Arrays.equals(mReachNow, mCutReach);
            if (PushedEdge.redraws(mCutSides, cut, reachMoved || !mClip.equals(mCutClip))) {
                mCutSides = cut;
                mCutFades = fades;
                System.arraycopy(mReachNow, 0, mCutReach, 0, 4);
                mCutClip.set(mClip);
                invalidate();
            }
            if (!any) {
                if (mClipped) {
                    mClipped = false;
                    setClipBounds(null);
                    haloMoved();
                }
                return;
            }
            mClipped = true;
            setClipBounds(mClip);
            haloMoved();
        }

        @Override
        public boolean dispatchTouchEvent(MotionEvent ev) {
            if (mLeaving) return false;
            // A clipped frame (a keyboard cover, or pushed under its window's edge) takes touches only on
            // what shows of it: a tap on a strip or sliver gives that pane the room.
            if (mClipped && ev.getActionMasked() == MotionEvent.ACTION_DOWN
                && !mClip.contains(Math.round(ev.getX()), Math.round(ev.getY()))) return false;
            return super.dispatchTouchEvent(ev);
        }

        // A gap drag's box (round 3, ADR 0019): the frame shown moved by (dx, dy) and cut or grown to
        // width × height, while its laid-out bounds, and so its content's size, stay as they were.
        private float mDragWidth = -1f;
        private float mDragHeight = -1f;
        @NonNull private final Paint mDragGround = new Paint(Paint.ANTI_ALIAS_FLAG);
        /** The rim at the drag box, where the rim stands in for the light: the frame's own, at the box's bounds. */
        @NonNull private final FocusGlowDrawable mDragRim = new FocusGlowDrawable(mDensity, FocusGlowDrawable.RIM);

        /**
         * Dresses the frame for a drag that is beginning: its ground and rim colours are read here,
         * once, so {@link #setDragBox} and the draw allocate nothing. {@code follows}: a terminal's
         * picture under a screen effect takes the box's size on the way ({@link #shapePicture}).
         */
        void prepareDragBox(int reachPx, boolean follows) {
            stopTextLanding();
            mPictureFollows = follows;
            mDragGround.setColor(grownGroundColour());
            mLiveReach = Math.max(0, reachPx);
            // The same rim as the laid-out frame (none where the glass is lit: its light follows
            // the glass's bounds); seeded from the laid-out size, so the live moves never build.
            cueDragRim(focusRimColour(), mRim.strength());
            mDragRim.setBounds(0, 0, getWidth(), getHeight());
        }

        /**
         * What fills the room the frame grew into beyond its content (pong round 4: a dark slab was
         * drawn there). The glass under it is the frame's own, drawn at the box ({@link #setDragBox});
         * a shell's tint is its pane's ground, which ends at the content, so the same colour is laid
         * on. Other kinds carry their tint in the glass: nothing more.
         */
        private int dragGroundColour() {
            if (mGround != GROUND_SHELL) return Color.TRANSPARENT;
            return shellGroundOf(getChildCount() > 0 ? getChildAt(0) : null);
        }

        private int shellGroundOf(@Nullable View pane) {
            Drawable ground = pane == null ? null : pane.getBackground();
            if (ground instanceof android.graphics.drawable.ColorDrawable)
                return ((android.graphics.drawable.ColorDrawable) ground).getColor();
            return ground == null ? Color.TRANSPARENT : androidx.core.graphics.ColorUtils.setAlphaComponent(
                com.google.android.material.color.MaterialColors.getColor(this,
                    com.google.android.material.R.attr.colorSurface, Color.BLACK),
                PaneLook.glassAlpha(mLook.glassOpacity()));
        }

        /**
         * {@link #dragGroundColour}, and for a Linux window its app's own ({@link AppGround}), at the
         * window's opacity: the app draws the room it grew into only once it is told of it. One that
         * has closed draws nothing more. A closing pane whose shell is taken goes on in that shell's,
         * the keyboard moving on the way too.
         */
        private int grownGroundColour() {
            if (mLeaving && mGround == GROUND_SHELL && terminal() == null) return mTakenGround;
            View app = mGround == GROUND_LINUX && !mLeaving && getChildCount() > 0 ? getChildAt(0) : null;
            int ground = app instanceof AppGround ? ((AppGround) app).appGround() : 0;
            return ground == 0 ? dragGroundColour() : androidx.core.graphics.ColorUtils.setAlphaComponent(ground,
                Math.round(Color.alpha(ground) * app.getAlpha()));
        }

        /**
         * A Float's frame on the page is taken on its way before it holds anything ({@link Page#placeAsFloat}):
         * what fills the room it grows into is read as its content comes.
         */
        private void learnGrownGround() {
            if (Color.alpha(mDragGround.getColor()) == 0) mDragGround.setColor(grownGroundColour());
        }

        /**
         * How far a bottom titlebar is drawn off its laid-out place so it stays flush with the frame's
         * shown bottom edge while a gap drag changes the box without a layout; 0 at rest and for a top bar.
         */
        float titleBarShiftPx() {
            return hasTabBar() && mTabBar.atBottom() ? shownHeight() - getHeight() : 0f;
        }

        /** The width the frame is shown at: its drag box's while a gap drags, else its own. */
        float shownWidth() {
            return mDragWidth >= 0f ? mDragWidth : getWidth();
        }

        float shownHeight() {
            return mDragHeight >= 0f ? mDragHeight : getHeight();
        }

        /** How far past its bounds a running gap drag may draw this frame; its Live glass records that far. */
        private int mLiveReach;

        @Override public int liveReachPx() {
            return mLiveReach;
        }

        @Override public int shownWidthPx() {
            return hasDragBox() ? Math.round(mDragWidth) : getWidth();
        }

        @Override public int shownHeightPx() {
            return hasDragBox() ? Math.round(mDragHeight) : getHeight();
        }

        /** Whether a gap drag shows this frame at a size of its own ({@link #setDragBox}). */
        boolean hasDragBox() {
            return mDragWidth >= 0f;
        }

        float dragWidth() {
            return mDragWidth;
        }

        float dragHeight() {
            return mDragHeight;
        }

        /**
         * Shows the frame moved by ({@code dx}, {@code dy}) at {@code width} × {@code height}: its
         * translation and its outline (the cut) change, and where it grows past its bounds its
         * ground is drawn; nothing is laid out, so the terminal keeps its grid, anchored at the top
         * left, until the drag's single layout.
         */
        void setDragBox(float dx, float dy, float width, float height) {
            mOwnDy = dy;
            if (getTranslationX() != dx) setTranslationX(dx);
            if (getTranslationY() != dy) setTranslationY(dy);
            if (mDragWidth == width && mDragHeight == height) {
                centreCard();
                applyClip();
                return;
            }
            mDragWidth = width;
            mDragHeight = height;
            centreCard();
            applyClip();
            // The glass follows the box: drawn at its size, aimed where the frame stands, and its
            // light beneath with it, at the box's edge. Its bounds go back to the frame's in
            // clearDragBox (or with the size the release lays out).
            Drawable glass = getBackground();
            if (glass != null) glass.setBounds(0, 0, Math.round(width), Math.round(height));
            // Its program draws the outline the box's corner has, as the outline does.
            float dragRadius = haloCornerPx();
            com.termux.app.chrome.GlassCorner.apply(glass, dragRadius);
            shapePicture();
            if (mCurve != 0f) bend(glass);
            // The rim follows the drag box: the laid-out one would cross the pane.
            mRim.setAlpha(0);
            mDragRim.setBounds(0, 0, Math.round(width), Math.round(height));
            mDragRim.setCornerRadius(dragRadius);
            if (mLayerMask != null) syncLayerMask();
            invalidateOutline();
            invalidate();
            haloMoved();
        }

        /** How far what the frame holds is shifted now ({@link #setContentShift}), into {@code out} (x, y). */
        void contentShift(@NonNull float[] out) {
            View child = getChildCount() > 0 ? getChildAt(0) : null;
            out[0] = child == null ? 0f : child.getTranslationX();
            out[1] = child == null ? 0f : child.getTranslationY();
        }

        /** Whether a terminal's picture takes the box's size on the way ({@link #prepareDragBox}). */
        private boolean mPictureFollows;
        /** What holds the shell whose picture has the box's size now ({@link #shapePicture}), null at rest. */
        @Nullable private com.termux.app.terminal.PaneContentFrame mShaped;
        /** The room the picture fills in the box, in this frame's px, and in the shell's own. */
        @NonNull private final float[] mShapeRect = new float[4];
        @NonNull private final Rect mShapeBox = new Rect();
        /** Where that room starts and ends short of the box's top and bottom, px; the paddings at -1. */
        private float mRoomTopPx = -1f;
        private float mRoomBottomPx = -1f;

        /** {@link #roomNow} as the frame is laid out. */
        void roomLaid(@NonNull float[] out) {
            out[0] = getPaddingTop();
            out[1] = getPaddingBottom();
        }

        /** How far short of the frame's top and bottom its terminal's own frame stands, px, into {@code out}. */
        void roomNow(@NonNull float[] out) {
            out[0] = mRoomTopPx >= 0f ? mRoomTopPx : getPaddingTop();
            out[1] = roomBottomPx();
        }

        /**
         * {@link #roomNow} in the look given, laid out ({@link #syncTerminalInset}): below its own
         * top bar, {@code topPx} down, or from the top where none stands or it is a title line there.
         */
        private void roomIn(boolean bare, int belowPx, boolean topLine, int topPx, @NonNull float[] out) {
            boolean bar = barStays();
            out[0] = bar && !mTabBar.atBottom() && !topLine ? topPx : 0f;
            out[1] = bar && mTabBar.atBottom() ? Math.round(mTabBar.heightPx()) + (bare ? Math.max(0, belowPx) : 0) : 0f;
        }

        /** The room moves inside the box, as the bar beside it comes or goes. */
        void setPictureRoom(float topPx, float bottomPx) {
            if (mRoomTopPx == topPx && mRoomBottomPx == bottomPx) return;
            mRoomTopPx = topPx;
            mRoomBottomPx = bottomPx;
            shapePicture();
            centreCard();
            if (mCurve != 0f) bend(getBackground());
        }

        /**
         * A terminal's picture under a screen effect is as large as the box shows it: its bend, and
         * the glass's with it, go on from the size it had to the one it lands at, and nothing of the
         * box is left without it.
         */
        private void shapePicture() {
            com.termux.app.terminal.PaneContentFrame shell = mPictureFollows && mDragWidth >= 0f ? shellFrame() : null;
            if (mShaped != shell) {
                if (mShaped != null) mShaped.setShownBox(null);
                mShaped = shell;
                clipsContent(shell == null && mLinesOf == null, shell);
            }
            if (shell == null) return;
            float[] r = mShapeRect;
            r[0] = getPaddingLeft();
            r[1] = mRoomTopPx >= 0f ? mRoomTopPx : getPaddingTop();
            r[2] = Math.max(r[0], mDragWidth - getPaddingRight());
            r[3] = Math.max(r[1], mDragHeight - roomBottomPx());
            float x = 0f;
            float y = 0f;
            for (View v = shell; v != this; v = (View) v.getParent()) {
                x += v.getX();
                y += v.getY();
            }
            mShapeBox.set(Math.round(r[0] - x), Math.round(r[1] - y), Math.round(r[2] - x), Math.round(r[3] - y));
            shell.setShownBox(mShapeBox);
        }

        /** What holds this frame's shell, null for a frame without one. */
        @Nullable
        private com.termux.app.terminal.PaneContentFrame shellFrame() {
            View shell = mGround == GROUND_SHELL ? terminal() : null;
            android.view.ViewParent holder = shell == null ? null : shell.getParent();
            return holder instanceof com.termux.app.terminal.PaneContentFrame
                ? (com.termux.app.terminal.PaneContentFrame) holder : null;
        }

        /** What stood in the way of a shell drawn past its own frame: they clip their children again at the end. */
        @NonNull private final List<ViewGroup> mUnclipped = new ArrayList<>();

        /** Lets {@code shell} and its terminal draw past their bounds, up to this frame's own clip, or no longer. */
        private void clipsContent(boolean clips, @Nullable com.termux.app.terminal.PaneContentFrame shell) {
            if (clips) {
                for (ViewGroup unclipped : mUnclipped) unclipped.setClipChildren(true);
                mUnclipped.clear();
            } else {
                for (android.view.ViewParent up = shell; up instanceof ViewGroup; up = up.getParent()) {
                    ViewGroup group = (ViewGroup) up;
                    if (group.getClipChildren()) {
                        group.setClipChildren(false);
                        mUnclipped.add(group);
                    }
                    if (group == this) break;
                }
            }
            syncClipToPadding();
        }

        /** With what it holds off its place, or as large as the box, it is cut at the room of the box shown instead. */
        private void syncClipToPadding() {
            setClipToPadding(!mContentShifted && mShaped == null);
        }

        /** How far the edge stands outside the frame on its way ({@link com.termux.app.chrome.GlassEdge}); as the look has it at rest. */
        private float mEdgeOut = com.termux.app.chrome.GlassEdge.AS_DRESSED;

        /** Where the edge stands now, 1 for a bare window's, which has none. */
        float edgeOut() {
            return mEdgeOut >= 0f ? mEdgeOut : mBare ? 1f : 0f;
        }

        void setEdgeOut(float share) {
            if (mEdgeOut == share) return;
            mEdgeOut = share;
            com.termux.app.chrome.GlassEdge.apply(getBackground(), share);
            invalidateOutline();
        }

        /** What holds the shell whose lines above its grid {@link #showLinesAbove} shows, null at rest. */
        @Nullable private com.termux.app.terminal.PaneContentFrame mLinesOf;

        /** {@link com.termux.app.terminal.PaneContentFrame#showLinesAbove} for this frame's shell. */
        void showLinesAbove(int reachPx, int shownPx) {
            if (reachPx <= 0) {
                if (mLinesOf == null) return;
                mLinesOf.showLinesAbove(0, 0);
                mLinesOf = null;
                if (mShaped == null) clipsContent(true, null);
                return;
            }
            if (mLinesOf == null) {
                mLinesOf = shellFrame();
                if (mLinesOf == null) return;
                clipsContent(false, mLinesOf);
            }
            mLinesOf.showLinesAbove(reachPx, shownPx);
        }

        /**
         * What the frame holds is back at its place, whole, after {@link #setContentShift} and
         * {@link #showLinesAbove}, and the edge where its look has it.
         */
        void restContent() {
            setContentShift(0f, 0f);
            setBarIn(0f, 0f);
            showLinesAbove(0, 0);
            setEdgeOut(com.termux.app.chrome.GlassEdge.AS_DRESSED);
        }

        // A shell's rows under a gap drag go where its one resize, as the finger lifts, puts them: the
        // last line stays by the bottom of a pane that shrinks, one that grows brings lines back above.

        /** How far above the grid the lines that scrolled away may show in this drag, px. */
        private int mTextReach;
        /** What the rows had left to go as the finger lifted, px: never a whole line ({@link #aimText}). */
        private float mTextLeft;
        @Nullable private android.animation.ValueAnimator mTextLanding;

        /** How far down the rows stand with the frame {@code height} tall and laid out as it is, px. */
        private float rowsTravel(float height) {
            com.termux.app.terminal.PaneContentFrame shell = shellFrame();
            if (shell == null) return 0f;
            int kept = textTopPx() + mBareBelowPx
                + (barLaid() && mTabBar.atBottom() ? Math.round(mTabBar.heightPx()) : 0);
            return shell.rowsTravel(getWidth(), getHeight() - kept, height - kept, cornerRadiusPx(mBare));
        }

        /** A gap drag that may make the frame {@code growthPx} taller begins. */
        void prepareTextTravel(float growthPx) {
            stopTextLanding();
            mTextReach = Math.round(Math.max(0f, rowsTravel(getHeight() + growthPx)));
        }

        /** The rows go with the box the gap drag shows ({@link #setDragBox}). */
        void travelText() {
            int down = Math.round(rowsTravel(mDragHeight));
            setContentShift(0f, down);
            showLinesAbove(mTextReach, Math.max(0, down));
        }

        /** The finger lifts: the rows stand where they do, and land where the layout of this box has them. */
        void aimText() {
            mTextLeft = 0f;
            if (mDragHeight < 0f || shellFrame() == null) return;
            float[] now = new float[3];
            float[] end = new float[3];
            textAt(getWidth(), getHeight(), now);
            textAt(Math.round(mDragWidth), Math.round(mDragHeight), end);
            mTextLeft = now[1] + rowsTravel(mDragHeight) - end[1] - end[2];
        }

        /** The box is laid out: what the rows had left, the part of a line between, they go now. */
        void landText() {
            float left = mTextLeft;
            mTextLeft = 0f;
            if (Math.abs(left) < 1f || mMotionKind == StackMotion.Kind.FADE) return;
            setContentShift(0f, left);
            android.animation.ValueAnimator landing = android.animation.ValueAnimator.ofFloat(left, 0f);
            landing.setDuration(StackMotion.fadeMs(getContext()));
            landing.addUpdateListener(a -> setContentShift(0f, (float) a.getAnimatedValue()));
            mTextLanding = landing;
            landing.start();
        }

        private void stopTextLanding() {
            android.animation.ValueAnimator landing = mTextLanding;
            if (landing == null) return;
            mTextLanding = null;
            landing.removeAllUpdateListeners();
            landing.cancel();
            setContentShift(0f, 0f);
        }

        /** Whether {@link #setContentShift} holds what the frame holds off its place. */
        private boolean mContentShifted;

        /** Shifts what the frame holds by ({@code dx}, {@code dy}), render only, nothing laid out; 0, 0 puts it back. */
        void setContentShift(float dx, float dy) {
            boolean shifted = dx != 0f || dy != 0f;
            if (mContentShifted != shifted) {
                mContentShifted = shifted;
                syncClipToPadding();
            }
            for (int i = 0; i < getChildCount(); i++) {
                View child = getChildAt(i);
                // The corner mask is the frame's, not what it holds.
                if (child == mLayerMask) continue;
                if (child.getTranslationX() != dx) child.setTranslationX(dx);
                if (child.getTranslationY() != dy) child.setTranslationY(dy);
            }
            if (mShaped != null) shapePicture();
            centreCard();
        }

        /**
         * How far in from the frame's left and right what it holds stands, px: as far as the frame goes on
         * past its place under a camera ({@link ScrollingLayoutPolicy.Placement#reachLeft}).
         */
        private int mSideLeft;
        private int mSideRight;

        int sideLeft() {
            return mSideLeft;
        }

        int sideRight() {
            return mSideRight;
        }

        /** Said with the frame's place, so both are laid out in one pass and no shell is resized. */
        private void setSides(int left, int right) {
            if (left == mSideLeft && right == mSideRight) return;
            mSideLeft = left;
            mSideRight = right;
            com.termux.app.terminal.PaneContentFrame shell = shellFrame();
            if (shell != null) shell.setSideInsets(left, right);
            if (syncLine()) mTabBar.prepare();
            syncTerminalInset();
            invalidate();
        }

        @Override public int textLeftInsetPx() {
            return mSideLeft;
        }

        @Override public int textRightInsetPx() {
            return mSideRight;
        }

        /** How far in from their places the name and the pill stand on the frame's way to other sides, px ({@link #setBarIn}). */
        private float mBarInLeft;
        private float mBarInRight;

        /** The title bar's parts go to where the frame has them once it lands with other sides. */
        void setBarIn(float left, float right) {
            if (left == mBarInLeft && right == mBarInRight) return;
            mBarInLeft = left;
            mBarInRight = right;
            invalidate();
        }

        float barInLeft() {
            return mBarInLeft;
        }

        float barInRight() {
            return mBarInRight;
        }

        /** A card in the middle of what the frame holds stays in the middle of what the box shows of it. */
        private void centreCard() {
            View held = getChildCount() > 0 ? getChildAt(0) : null;
            if (!(held instanceof CentredCard)) return;
            if (!hasDragBox()) {
                ((CentredCard) held).setCardOffset(0f, 0f, 0f, 0f);
                return;
            }
            float top = mRoomTopPx >= 0f ? mRoomTopPx : getPaddingTop();
            float dx = (getPaddingLeft() + mDragWidth - getPaddingRight()) / 2f - held.getX() - held.getWidth() / 2f;
            float dy = (top + mDragHeight - roomBottomPx()) / 2f - held.getY() - held.getHeight() / 2f;
            ((CentredCard) held).setCardOffset(dx, dy, getTranslationX() + held.getTranslationX() + dx,
                getTranslationY() + held.getTranslationY() + dy);
        }

        void clearDragBox() {
            setContentShift(0f, 0f);
            mOwnDy = 0f;
            if (getTranslationX() != 0f) setTranslationX(0f);
            if (getTranslationY() != 0f) setTranslationY(0f);
            mLiveReach = 0;
            if (mDragWidth < 0f) {
                applyClip();
                return;
            }
            mDragWidth = -1f;
            mDragHeight = -1f;
            mPictureFollows = false;
            mRoomTopPx = -1f;
            mRoomBottomPx = -1f;
            shapePicture();
            centreCard();
            applyClip();
            Drawable glass = getBackground();
            if (glass != null) glass.setBounds(0, 0, getWidth(), getHeight());
            com.termux.app.chrome.GlassCorner.apply(glass, radiusPx());
            if (mCurve != 0f) bend(glass);
            if (mBetween) mDragRim.setBounds(0, 0, getWidth(), getHeight());
            else mRim.setAlpha(255);
            if (mLayerMask != null) syncLayerMask();
            invalidateOutline();
            invalidate();
            haloMoved();
        }

        /**
         * Where the box shows more than the content covers, grown past it or with the content off
         * its place ({@link #setContentShift}): the shell's tint over the glass the box already
         * wears. Drawn before the content, so the dim and the rims stay over it as over the pane's
         * own tint.
         */
        private void drawGrownGround(@NonNull Canvas canvas) {
            if (mDragWidth < 0f || Color.alpha(mDragGround.getColor()) == 0) return;
            // The content's room in the box: beside a title bar, not under it.
            float roomLeft = getPaddingLeft();
            float roomTop = roomTopPx();
            float roomRight = mDragWidth - getPaddingRight();
            float roomBottom = mDragHeight - roomBottomPx();
            if (hasTabBar() && roomRight > roomLeft) drawGroundUnderBar(canvas, roomLeft, roomTop, roomRight, roomBottom);
            // Over a bar on its way to or from its title line the pane reaches under the top row.
            float over = topBarOnItsWay() ? barTopNowPx() : 0f;
            if (over > 0f) {
                // Its terminal's own ground lies there while the terminal still reaches up.
                boolean above = topBarLeaves() && terminalReachesUp() && contentCovers(mCovered);
                float from = above ? mCovered.left : roomRight;
                if (from > roomLeft) canvas.drawRect(roomLeft, 0f, from, over, mDragGround);
                if (above && roomRight > mCovered.right) {
                    canvas.drawRect(mCovered.right, 0f, roomRight, over, mDragGround);
                }
            }
            if (roomRight <= roomLeft || roomBottom <= roomTop) return;
            if (!contentCovers(mCovered)) {
                canvas.drawRect(roomLeft, roomTop, roomRight, roomBottom, mDragGround);
                return;
            }
            // The four sides round what the content covers share no pixel.
            float left = mCovered.left;
            float top = mCovered.top;
            float right = mCovered.right;
            float bottom = mCovered.bottom;
            if (top > roomTop) canvas.drawRect(roomLeft, roomTop, roomRight, top, mDragGround);
            if (roomBottom > bottom) canvas.drawRect(roomLeft, bottom, roomRight, roomBottom, mDragGround);
            if (left > roomLeft) canvas.drawRect(roomLeft, top, left, bottom, mDragGround);
            if (roomRight > right) canvas.drawRect(right, top, roomRight, bottom, mDragGround);
        }

        /**
         * The shell's tint where the title bar stands, beside the content's room: as much as the bar leaves as it
         * fades, and whole under a title line, whose own glass fades and has round corners. A Linux window has only
         * its glass there at rest, so its colour comes in with the fade.
         */
        private void drawGroundUnderBar(@NonNull Canvas canvas, float left, float roomTop, float right, float roomBottom) {
            boolean atBottom = mTabBar.atBottom();
            float from = atBottom ? roomBottom : topBarOnItsWay() ? barTopNowPx() : 0f;
            float to = atBottom ? mDragHeight : roomTop;
            if (to <= from) return;
            float beside = PaneLook.groundBehind(mBarShown, mTabBar.opacity());
            float line = lineEdgePx();
            if (Float.isNaN(line)) line = atBottom ? to : from;
            line = androidx.core.math.MathUtils.clamp(line, from, to);
            float under = mGround == GROUND_SHELL ? 1f : beside;
            drawGround(canvas, left, from, right, line, atBottom ? beside : under);
            drawGround(canvas, left, line, right, to, atBottom ? under : beside);
        }

        /** The shell's tint over this rect, at {@code share} of its own opacity. */
        private void drawGround(@NonNull Canvas canvas, float left, float top, float right, float bottom, float share) {
            if (share <= 0f || bottom <= top) return;
            int ground = mDragGround.getColor();
            mDragGround.setAlpha(Math.round(Color.alpha(ground) * share));
            canvas.drawRect(left, top, right, bottom, mDragGround);
            mDragGround.setColor(ground);
        }

        @NonNull private final RectF mCovered = new RectF();

        /** Where the screen effect's lines lie on this pane: its picture, or all of a bare one's glass round a window. */
        private boolean linedBox(@NonNull RectF out) {
            if (!mBare || mGround == GROUND_SHELL) return contentCovers(out);
            out.set(0f, 0f, shownWidth(), shownHeight());
            return true;
        }

        /**
         * What the content covers of the box as it is shown, into {@code out}: its place with its
         * shift ({@link #setContentShift}), cut to its room beside the title bar. False when the
         * frame holds none.
         */
        private boolean contentCovers(@NonNull RectF out) {
            View content = mLeaving && terminal() == null || getChildCount() == 0 ? null : getChildAt(0);
            if (content == null) return false;
            float roomLeft = getPaddingLeft();
            float roomTop = roomTopPx();
            float roomRight = Math.max(roomLeft, shownWidth() - getPaddingRight());
            float roomBottom = Math.max(roomTop, shownHeight() - roomBottomPx());
            float dx = content.getTranslationX();
            float dy = content.getTranslationY();
            out.left = androidx.core.math.MathUtils.clamp(getPaddingLeft() + dx, roomLeft, roomRight);
            // From its own place, not from the bar's, which is on its way too.
            out.top = androidx.core.math.MathUtils.clamp(getPaddingTop() + dy, roomTop, roomBottom);
            out.right = androidx.core.math.MathUtils.clamp(getWidth() - getPaddingRight() + dx, out.left, roomRight);
            out.bottom = androidx.core.math.MathUtils.clamp(getHeight() - getPaddingBottom() + dy, out.top, roomBottom);
            return true;
        }

        /** A gap drag's box: the rim round the box. */
        private void drawDragBox(@NonNull Canvas canvas) {
            // Landed, a pane that is still between waits for the render that makes it a Float, or a tile.
            if (mDragWidth < 0f && !mBetween) return;
            mDragRim.draw(canvas);
            if (mBetween && mAsFloat > 0f) {
                drawGrip(canvas, shownWidth(), shownHeight() - (titleBarAtBottom() ? roomBottomPx() : 0f), mAsFloat);
            }
        }

        /** This pane's card opened or closed: its pill wears the accent while open. */
        void setCardOpen(boolean open) {
            if (mTabBar != null && mTabBar.setCardOpen(open)) invalidate();
        }

        void setFocusedRim(boolean focused) {
            if (mTabBar != null && mTabBar.setFocused(focused)) invalidate();
            if (mFocused == focused && mRimLaid) return;
            mFocused = focused;
            applyRim();
            if (mLook.unfocusedDimPercent() > 0) invalidate();
        }

        @Override
        public boolean onInterceptTouchEvent(MotionEvent ev) {
            // Every new gesture starts with no row swipe, whichever early return it takes below.
            if (ev.getActionMasked() == MotionEvent.ACTION_DOWN) mSwipe = SWIPE_IDLE;
            if (!mInFloat && ev.getActionMasked() == MotionEvent.ACTION_DOWN) {
                mListener.onPanePressed(mPaneId, ev.getDownTime());
            }
            if (ev.getActionMasked() == MotionEvent.ACTION_DOWN && hasTabBar()
                && mTabBar.takesTouch(ev.getX(), ev.getY())) {
                // A touch on the pill or the tab bar is theirs: a tap, a slide, a drag or a hold.
                mTabTouch = true;
                return true;
            }
            return !mInFloat && watchSwipe(ev);
        }

        // ---- the row swipe ----

        private static final int SWIPE_IDLE = 0;
        /** A finger on a terminal that gives sideways drags away, not yet decided. */
        private static final int SWIPE_WATCHING = 1;
        /** Claimed: the frame has the gesture, the terminal had a cancel. */
        private static final int SWIPE_CLAIMED = 2;
        /** Claimed, then a second finger: nothing steps, the frame keeps the gesture to its end. */
        private static final int SWIPE_SPENT = 3;
        private int mSwipe = SWIPE_IDLE;
        /** Where the finger landed on the screen: the frame moves with the row, so the drag is measured here. */
        private float mSwipeDownRawX;
        private float mSwipeDownRawY;
        private long mSwipeDownTime;
        /** Made on the first watched touch and kept: one per frame, cleared per gesture. */
        @Nullable private VelocityTracker mSwipeVelocity;
        /** The page whose row the claimed swipe moves; null when the frame is in no page. */
        @Nullable private Page mSwipePage;
        /** The screen, where the claimed swipe goes past the row to another place; null for the row. */
        @Nullable private com.termux.app.touch.ScreenDrag mSwipePast;

        @Nullable
        private Page swipePage() {
            for (android.view.ViewParent p = getParent(); p != null; p = p.getParent()) {
                if (p instanceof Page) return (Page) p;
            }
            return null;
        }

        /**
         * Feeds the velocity tracker the event in screen coordinates (the frame moves with the row,
         * so its own x would read the finger as still): the event is shifted and put back, nothing made.
         */
        private void addScreenMovement(@NonNull MotionEvent ev) {
            if (mSwipeVelocity == null) return;
            float dx = ev.getRawX() - ev.getX();
            float dy = ev.getRawY() - ev.getY();
            ev.offsetLocation(dx, dy);
            mSwipeVelocity.addMovement(ev);
            ev.offsetLocation(-dx, -dy);
        }

        /** A second finger came down elsewhere: nothing steps, the row goes back, the frame keeps the gesture to its end. */
        void abortSwipe() {
            if (mSwipe != SWIPE_CLAIMED) return;
            mSwipe = SWIPE_SPENT;
            if (mHeldSwipe == this) mHeldSwipe = null;
            // The settle is this one's; the cancel that follows must not start another.
            if (mSwipePast != null) mSwipePast.cancel();
            mSwipePast = null;
            Page page = mSwipePage;
            mSwipePage = null;
            if (page != null) {
                page.swipeEnd();
                page.swipeSettleBack();
            }
        }

        /** The row's own motion ends with the gesture, one way or the other. */
        private void endSwipe(int step) {
            if (mSwipePast != null) mSwipePast.cancel();
            mSwipePast = null;
            Page page = mSwipePage;
            mSwipePage = null;
            mSwipe = SWIPE_IDLE;
            if (mHeldSwipe == this) mHeldSwipe = null;
            if (page != null) page.swipeEnd();
            boolean stepped = step != 0 && mListener.onTerminalSwipe(mPaneId, step);
            // A step that never relaid the page out would leave the row where the finger let go.
            if (page != null && (!stepped || !page.swipeRelaidOut())) page.swipeSettleBack();
        }

        /**
         * Watches a touch on the body until {@link RowSwipePolicy#start} decides; true once it
         * claims, which takes the gesture from the terminal. A Float's body never pages a row.
         *
         * <p>The one owner of a sideways swipe on a tile's terminal: the desktop stands over the
         * wall as a sibling, so a gesture whose DOWN the terminal here took never reaches the
         * wall's {@code BorderDrag} body swipe, and the tile's terminal is a hosted float in this
         * frame, never the wall's pane or a {@code HomeFloatLayer} child, which those paths ask
         * about.
         */
        private boolean watchSwipe(@NonNull MotionEvent ev) {
            switch (ev.getActionMasked()) {
                case MotionEvent.ACTION_DOWN:
                    mSwipe = mListener.terminalGivesSwipe(mPaneId) ? SWIPE_WATCHING : SWIPE_IDLE;
                    if (mSwipe == SWIPE_WATCHING) {
                        mSwipeDownRawX = ev.getRawX();
                        mSwipeDownRawY = ev.getRawY();
                        mSwipeDownTime = ev.getEventTime();
                        if (mSwipeVelocity == null) mSwipeVelocity = VelocityTracker.obtain();
                        mSwipeVelocity.clear();
                        addScreenMovement(ev);
                    }
                    return false;
                case MotionEvent.ACTION_MOVE:
                case MotionEvent.ACTION_POINTER_DOWN: {
                    if (mSwipe != SWIPE_WATCHING) return false;
                    addScreenMovement(ev);
                    RowSwipePolicy.Start start = swipeStart(ev);
                    if (start == RowSwipePolicy.Start.WAIT) return false;
                    // Asked again at the claim: a selection, a hold or a program's touch reports may have begun meanwhile.
                    if (start == RowSwipePolicy.Start.YIELD || !mListener.terminalGivesSwipe(mPaneId)) {
                        mSwipe = SWIPE_IDLE;
                        return false;
                    }
                    mSwipe = SWIPE_CLAIMED;
                    mSwipePage = swipePage();
                    mHeldSwipe = this;
                    float gone = ev.getRawX() - mSwipeDownRawX;
                    mSwipePast = gone == 0f ? null : mListener.swipePastTheRow(mPaneId, gone < 0f ? 1 : -1);
                    if (mSwipePast != null) {
                        mSwipePage = null;
                        mSwipePast.follow(gone, RowSwipePolicy.COMMIT_DP * mDensity);
                    } else if (mSwipePage != null) {
                        mSwipePage.swipeBegin();
                        // The claiming move is not redelivered here: the row takes it now.
                        mSwipePage.swipeTo(ev.getRawX() - mSwipeDownRawX);
                    }
                    return true;
                }
                default:
                    mSwipe = SWIPE_IDLE;
                    return false;
            }
        }

        /**
         * What the finger has decided by now, its batched moves asked first: a busy thread gets a
         * whole swipe as one move, whose own time would read as a hold.
         */
        @NonNull
        private RowSwipePolicy.Start swipeStart(@NonNull MotionEvent ev) {
            float toRawX = ev.getRawX() - ev.getX() - mSwipeDownRawX;
            float toRawY = ev.getRawY() - ev.getY() - mSwipeDownRawY;
            long holdMs = com.termux.view.HoldTiming.holdTimeoutMs();
            for (int h = 0; h < ev.getHistorySize(); h++) {
                RowSwipePolicy.Start start = RowSwipePolicy.start(ev.getHistoricalX(h) + toRawX,
                    ev.getHistoricalY(h) + toRawY, ev.getHistoricalEventTime(h) - mSwipeDownTime,
                    ev.getPointerCount(), mTouchSlop, holdMs);
                if (start != RowSwipePolicy.Start.WAIT) return start;
            }
            return RowSwipePolicy.start(ev.getX() + toRawX, ev.getY() + toRawY,
                ev.getEventTime() - mSwipeDownTime, ev.getPointerCount(), mTouchSlop, holdMs);
        }

        /** The claimed row swipe's events, to its lift; true while it has the gesture. */
        private boolean onSwipeTouch(@NonNull MotionEvent ev) {
            if (mSwipe != SWIPE_CLAIMED && mSwipe != SWIPE_SPENT) return false;
            switch (ev.getActionMasked()) {
                case MotionEvent.ACTION_MOVE:
                    addScreenMovement(ev);
                    if (mSwipe == SWIPE_CLAIMED && mSwipePast != null)
                        mSwipePast.follow(ev.getRawX() - mSwipeDownRawX, RowSwipePolicy.COMMIT_DP * mDensity);
                    if (mSwipe == SWIPE_CLAIMED && mSwipePage != null) mSwipePage.swipeTo(ev.getRawX() - mSwipeDownRawX);
                    break;
                case MotionEvent.ACTION_POINTER_DOWN:
                    mSwipe = SWIPE_SPENT;
                    break;
                case MotionEvent.ACTION_UP: {
                    int step = 0;
                    if (mSwipe == SWIPE_CLAIMED && mSwipeVelocity != null) {
                        addScreenMovement(ev);
                        mSwipeVelocity.computeCurrentVelocity(1000);
                        if (mSwipePast != null) {
                            mSwipePast.end(ev.getRawX() - mSwipeDownRawX, mSwipeVelocity.getXVelocity(),
                                RowSwipePolicy.COMMIT_DP * mDensity);
                            mSwipePast = null;
                        } else step = RowSwipePolicy.release(ev.getRawX() - mSwipeDownRawX, mSwipeVelocity.getXVelocity(),
                            RowSwipePolicy.COMMIT_DP * mDensity, RowSwipePolicy.FLING_DP_PER_S * mDensity);
                    }
                    endSwipe(step);
                    break;
                }
                case MotionEvent.ACTION_CANCEL:
                    endSwipe(0);
                    break;
                default:
                    break;
            }
            return true;
        }

        @SuppressLint("ClickableViewAccessibility")
        @Override
        public boolean onTouchEvent(MotionEvent ev) {
            if (onSwipeTouch(ev)) return true;
            if (mTabTouch && mTabBar != null) {
                int action = ev.getActionMasked();
                if (action == MotionEvent.ACTION_UP || action == MotionEvent.ACTION_CANCEL) mTabTouch = false;
                return mTabBar.onTouch(ev);
            }
            return super.onTouchEvent(ev);
        }

        @NonNull @Override public FrameLayout paneFrame() {
            return this;
        }

        /** In a Float the whole Float rises over the keyboard, its name strip with it. */
        @NonNull @Override public View liftTarget() {
            return mInFloat && getParent() instanceof FloatFrame ? (View) getParent() : this;
        }

        /**
         * Global's radius as asked, not as clamped to a frame that has no size yet: the pane clamps it
         * against its own bounds, and a terminal is dressed before its frame is laid out.
         */
        @Override public float cornerRadiusPx() {
            return cornerRadiusPx(mBare);
        }

        private float cornerRadiusPx(boolean bare) {
            return bare ? 0f : Math.max(0, mLook.cornerDp()) * mDensity;
        }

        /** The palette's background moved by the Windows Tint, so a terminal's ground matches a Linux frame's. */
        @Override public int groundColour(int paletteBackground) {
            return mLook.shellGroundColour(paletteBackground);
        }

        /** A terminal's ground is the Panes glass, as a Linux frame's is: side by side they match. */
        @Override public int groundAlpha() {
            return PaneLook.glassAlpha(mLook.glassOpacity());
        }

        /** {@link #groundAlpha()}, darkened where pale ink is held and would not read ({@link PaneInkFloor}). */
        @Override public int groundAlpha(int paletteBackground, int paletteForeground) {
            com.termux.app.glass.WindowSpot spot = spot();
            return spot == null ? groundAlpha() : mLook.shellGroundAlpha(spot, groundAlpha(),
                groundColour(paletteBackground), paletteForeground);
        }

        @Override public int behindGround(int foreground) {
            com.termux.app.glass.WindowSpot spot = spot();
            return spot == null ? Color.TRANSPARENT : mLook.behindShell(spot, foreground);
        }

        /** The pane's place on the map: its level, and its window's number there. */
        private int mSpotLevel;
        private int mSpotColumn;

        /** The pane shows in window {@code column}, from 0, of the place at {@code level}; told as its terminal comes in. */
        void standsAt(int level, int column) {
            mSpotLevel = level;
            mSpotColumn = column;
        }

        /**
         * Where the pane stands once its place is in front and the row rests on its window, whatever slides now;
         * null before it has a box. From where it is placed or will land, not where it is laid out: its terminal
         * comes in before the layout.
         */
        @Nullable
        com.termux.app.glass.WindowSpot spot() {
            View boxed = mInFloat && getParent() instanceof FloatFrame ? (View) getParent() : this;
            if (!(boxed.getLayoutParams() instanceof LayoutParams) || !(boxed.getParent() instanceof View)) return null;
            LayoutParams laid = (LayoutParams) boxed.getLayoutParams();
            Rect box = new Rect(laid.leftMargin, laid.topMargin, laid.leftMargin + laid.width, laid.topMargin + laid.height);
            Page page = boxed == this ? pageOn(mSpotLevel) : null;
            if (boxed == this && page == null) return null;
            // On its way to another place it is laid out at the old one until it lands.
            LandingSlide slide = page == null ? null : slideOn(page);
            if (slide != null) slide.restOf(this, box);
            if (box.isEmpty()) return null;
            GlassAnchor.layoutOriginOnScreen(page == null ? (View) boxed.getParent() : TilingDesktopView.this, mSpotAt,
                mSpotRoot);
            box.offset(mSpotAt[0] + (page == null ? 0 : page.restLeft(box, mSpotColumn)),
                mSpotAt[1] + (page == null ? 0 : page.stripTop()));
            return new com.termux.app.glass.WindowSpot(box, mSpotLevel, mSpotColumn);
        }

        /** Whether {@link #bareGround} is this pane's own: a shell has none before it is dressed. */
        boolean groundWorn() {
            return mGround != GROUND_SHELL || mShellDressed;
        }

        /**
         * The front window's ground lies under the chrome, a bare one's to the screen's edges too:
         * the desktop hears when it moves.
         */
        @Override public void woreGround(int argb) {
            // Before the check: a bar made while the shell was changed was told of none.
            tellBarsItsGround();
            if (mShellDressed && mWornGround == argb) return;
            mShellDressed = true;
            mWornGround = argb;
            learnGrownGround();
            if (mWornGroundListener != null) mWornGroundListener.run();
        }

        /** The titlebar eases out into the ground the window wears: its own, and its Float's. */
        private void tellBarsItsGround() {
            int ground = dragGroundColour();
            if (mTabBar != null && mTabBar.setGround(ground)) {
                mTabBar.prepare();
                invalidate();
            }
            if (getParent() instanceof FloatFrame) ((FloatFrame) getParent()).contentGrounded(ground);
        }

        /** What a screen effect multiplies this pane's ground by, RGB; white for nothing. */
        private int mTint = 0xFFFFFFFF;

        @Override public void tinted(int tint) {
            mTint = tint;
            invalidate();
            if (mInFloat && getParent() instanceof View) ((View) getParent()).invalidate();
        }

        /** The room round the terminal, its titlebar's, takes the phosphor as the terminal's own does. */
        void drawBarTint(@NonNull Canvas canvas) {
            // The phosphor tints glass: a bar of plastic stands round the screen, not in it.
            if (mTint == 0xFFFFFFFF || mRetroCase != null) return;
            int save = canvas.save();
            if (contentCovers(mCovered)) {
                canvas.clipOutRect(mCovered);
                // Over a top bar that leaves, the terminal's own ground lies too.
                if (topBarLeaves() && terminalReachesUp()) {
                    canvas.clipOutRect(mCovered.left, 0f, mCovered.right, barTopNowPx());
                }
            }
            canvas.drawColor(mTint, android.graphics.PorterDuff.Mode.MULTIPLY);
            canvas.restoreToCount(save);
        }

        /** The bend of the terminal's picture under a screen effect, which this pane's glass takes. */
        private float mCurve;
        @NonNull private final float[] mCurveRect = new float[4];

        /** {@code glass} takes the bend over the picture's rect, the box's while it has that size ({@link #shapePicture}). */
        private void bend(@Nullable Drawable glass) {
            com.termux.app.chrome.ScreenCurve.apply(glass, mCurve, mShaped != null ? mShapeRect : mCurveRect);
        }

        @Override public void curved(float bend, @NonNull float[] rect) {
            mCurve = bend;
            if (mShaped != null) {
                // The glass round a bare window keeps the bend it has until this one lands.
                bend(getBackground());
                return;
            }
            System.arraycopy(rect, 0, mCurveRect, 0, 4);
            bend(getBackground());
            // A bare window's glass runs on round the screen, bent as one with it.
            if (mBare && mCurveListener != null) mCurveListener.run();
        }

        /**
         * What this pane wears, which the screen around it wears too while it stands bare in front: a terminal's untinted glass under its worn ground, any
         * other kind's glass tinted at the Windows Opacity, as {@link #wearGround} dresses them.
         */
        @NonNull
        BareGround bareGround() {
            if (mGround == GROUND_SHELL) return BareGround.shell(mWornGround, lookBlurDp());
            // No glass picture (no wallpaper to sample, or Opacity whole): the flat tint it wears.
            if (mGlass != null && getBackground() == mGlass) return BareGround.flat(mFlatGround);
            return BareGround.tinted(lookBlurDp(), mLook.glassOpacity(), paneTint(this));
        }
    }

    // ---- Floats (#421) ---------------------------------------------------------------------------

    /** The ink that reads on the title bar of a Float that stands in this box on the screen. */
    private int floatInk(int left, int top, int right, int bottom) {
        int bar = Math.round(titleBarPx());
        int from = titleBarAtBottom() ? bottom - bar : top;
        return mLook.floatTitleInk(new Rect(left, from, right, from + bar),
            com.google.android.material.color.MaterialColors.getColor(this,
                com.google.android.material.R.attr.colorOnSurface, Color.WHITE));
    }

    /** Whether a surface beneath the window, as the Display's is, fades with its view: from Android 14 on. */
    private static final boolean SURFACES_FADE =
        android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.UPSIDE_DOWN_CAKE;

    @Nullable private Paint mGrip;

    /** A Float's sizing corner, {@code share} of it: two short strokes in the corner of {@code w} by {@code h} px. */
    private void drawGrip(@NonNull Canvas canvas, float w, float h, float share) {
        if (mGrip == null) {
            mGrip = new Paint(Paint.ANTI_ALIAS_FLAG);
            mGrip.setStyle(Paint.Style.STROKE);
            mGrip.setStrokeWidth(Math.max(1f, 1.5f * mDensity));
            mGrip.setStrokeCap(Paint.Cap.ROUND);
            mGrip.setColor(Color.WHITE);
        }
        mGrip.setAlpha(Math.round(0x99 * share));
        float inset = 5f * mDensity;
        float a = 8f * mDensity;
        float b = 4f * mDensity;
        canvas.drawLine(w - inset - a, h - inset, w - inset, h - inset - a, mGrip);
        canvas.drawLine(w - inset - b, h - inset, w - inset, h - inset - b, mGrip);
    }

    /**
     * The Floats of one layer (a page's, the pinned one or Home's): a frame per Float, kept while
     * its pane stays in the layer, so what it shows stays in it. They stand over each other in the
     * order they are given ({@link TilingStack#stacked}), one in full screen among them.
     */
    final class FloatLayer {
        /** {@link PaneFrame#aimIfMoved} for each Float; how many were drawn again. */
        int aimIfMoved() {
            int drawn = 0;
            for (FloatFrame floating : mFrames.values()) if (floating.mContent.aimIfMoved()) drawn++;
            return drawn;
        }

        @NonNull final ViewGroup mHost;
        @NonNull final Map<Long, FloatFrame> mFrames = new HashMap<>();

        FloatLayer(@NonNull ViewGroup host) {
            mHost = host;
        }

        private float mShown = 1f;

        /** Shows {@code share}, 0 to 1, of every Float; at none they take no touch either. */
        void show(float share) {
            mShown = share;
            for (FloatFrame floating : mFrames.values()) {
                // One whose surface cannot fade would stand whole over the rest until the last frame.
                boolean fades = share >= 1f || !floating.mContent.holdsDisplay() || SURFACES_FADE;
                float shown = fades ? share : 0f;
                if (floating.getAlpha() != shown) floating.setAlpha(shown);
                int visibility = shown > 0f ? VISIBLE : INVISIBLE;
                if (floating.getVisibility() != visibility) floating.setVisibility(visibility);
            }
        }

        void set(@NonNull List<FloatSpec> floats, @NonNull FloatGeometry.Room room) {
            set(floats, room, null, Collections.emptySet());
        }

        /**
         * The Floats, the front one last, with {@code full} among them where one stands in full screen (null
         * for none here), over those of {@code beneath}.
         */
        void set(@NonNull List<FloatSpec> floats, @NonNull FloatGeometry.Room room, @Nullable View full,
                 @NonNull Set<Long> beneath) {
            Map<Long, FloatFrame> keep = new HashMap<>();
            List<View> order = new ArrayList<>(floats.size() + 1);
            int fullAt = 0;
            for (FloatSpec spec : floats) {
                FloatFrame frame = mFrames.remove(spec.paneId);
                if (frame == null) {
                    frame = new FloatFrame(getContext(), spec.paneId);
                    mHost.addView(frame, new FrameLayout.LayoutParams(0, 0));
                }
                frame.show(spec, room);
                keep.put(spec.paneId, frame);
                order.add(frame);
                if (beneath.contains(spec.paneId)) fullAt = order.size();
            }
            for (FloatFrame gone : mFrames.values()) {
                gone.endDrag();
                mHost.removeView(gone);
            }
            mFrames.clear();
            mFrames.putAll(keep);
            if (full != null) order.add(fullAt, full);
            stand(order);
            show(mShown);
        }

        /** The Floats stand over what begins {@code floorInWindowPx} down the window; NaN for nothing. */
        void standOver(float floorInWindowPx) {
            float floor = Float.isNaN(floorInWindowPx) ? Float.NaN
                : floorInWindowPx - TilingDesktop.laidOutTop(mHost);
            for (FloatFrame floating : mFrames.values()) floating.standOver(floor);
        }

        /** Stands the layer's views over each other as in {@code order}, the front one last; only those out of place move. */
        private void stand(@NonNull List<View> order) {
            int placed = 0;
            for (int i = 0; i < mHost.getChildCount() && placed < order.size(); i++) {
                if (mHost.getChildAt(i) == order.get(placed)) placed++;
            }
            for (; placed < order.size(); placed++) com.termux.app.window.WindowLayers.raiseWithin(order.get(placed));
        }

        /** Whether a Float of this layer stands at ({@code x}, {@code y}) in the layer's coordinates. */
        boolean holds(float x, float y) {
            return idAt(x, y) != NavigationDrop.NO_PANE;
        }

        /** The pane of the Float at ({@code x}, {@code y}) in the layer's coordinates, or {@link NavigationDrop#NO_PANE}. */
        long idAt(float x, float y) {
            if (mHost.getVisibility() != VISIBLE) return NavigationDrop.NO_PANE;
            // Top-down, as they are drawn: the higher Z, then the later child, is over the others.
            FloatFrame top = null;
            for (int i = mHost.getChildCount() - 1; i >= 0; i--) {
                View child = mHost.getChildAt(i);
                if (!(child instanceof FloatFrame) || child.getVisibility() != VISIBLE) continue;
                FloatFrame frame = (FloatFrame) child;
                if (mFrames.get(frame.mPaneId) != frame) continue;
                float left = frame.getLeft() + frame.getTranslationX();
                float y0 = frame.getTop() + frame.getTranslationY();
                boolean holds = x >= left && x < left + frame.getWidth() && y >= y0 && y < y0 + frame.getHeight();
                if (holds && (top == null || frame.getZ() > top.getZ())) top = frame;
            }
            return top == null ? NavigationDrop.NO_PANE : top.mPaneId;
        }

        /** {@link #idAt} for ({@code x}, {@code y}) in {@code over}'s coordinates, a layer elsewhere in the window (Home's). */
        long idAtOver(@NonNull View over, float x, float y) {
            if (!mHost.isShown()) return NavigationDrop.NO_PANE;
            int[] at = new int[2];
            over.getLocationInWindow(at);
            float ox = at[0];
            float oy = at[1];
            mHost.getLocationInWindow(at);
            return idAt(x + ox - at[0], y + oy - at[1]);
        }
    }

    /**
     * One Float: its name strip along the top and a thin band along its other edges (a drag there
     * moves it), its pane's frame under the strip, and a corner that sizes it. It stands at its
     * box by its margins; a move only translates it while the finger is down and a resize draws
     * the new outline on the layer, so either lays out once, on lift. Its own translation up is
     * the keyboard's lift: the whole Float rises, name strip and all ({@link PaneFrame#liftTarget}).
     */
    final class FloatFrame extends FrameLayout {
        /**
         * The Float's moves and sizes as a screen reader's actions on its name strip (grill 12-02):
         * the steps its strip and corner drags make, Float or back to the tiles, Send to.
         */
        private final class FloatMoves extends androidx.core.view.AccessibilityDelegateCompat {
            /** Clear of the moves' ids ({@link PaneHeaderAccess#ACTION_MOVE_BASE} + 64). */
            private static final int ACTION_CONTROLS = 0x01000480;
            private static final int ACTION_RENAME = 0x01000481;
            private static final int ACTION_CONTROL_BASE = 0x01000490;
            private static final int ACTION_CONTROL_MAX = 8;

            @Override
            public void onInitializeAccessibilityNodeInfo(@NonNull View host,
                                                          @NonNull androidx.core.view.accessibility.AccessibilityNodeInfoCompat info) {
                super.onInitializeAccessibilityNodeInfo(host, info);
                List<PaneMove> moves = mListener.paneMoves(mPaneId);
                for (int i = 0; i < moves.size() && i < PaneHeaderAccess.ACTION_MOVE_MAX; i++) {
                    info.addAction(new androidx.core.view.accessibility.AccessibilityNodeInfoCompat.AccessibilityActionCompat(
                        PaneHeaderAccess.ACTION_MOVE_BASE + i, moves.get(i).label(getResources())));
                }
                // The bar is drawn, so its pill's controls and its Rename are the Float's own actions too.
                info.addAction(new androidx.core.view.accessibility.AccessibilityNodeInfoCompat.AccessibilityActionCompat(
                    ACTION_CONTROLS, getResources().getString(R.string.tiling_header_controls)));
                info.addAction(new androidx.core.view.accessibility.AccessibilityNodeInfoCompat.AccessibilityActionCompat(
                    ACTION_RENAME, getResources().getString(R.string.tiling_header_rename)));
                for (int k = 0; k < mBar.controlCount() && k < ACTION_CONTROL_MAX; k++) {
                    info.addAction(new androidx.core.view.accessibility.AccessibilityNodeInfoCompat.AccessibilityActionCompat(
                        ACTION_CONTROL_BASE + k, getResources().getString(PaneButtons.nameOf(mBar.control(k), false, false))));
                }
            }

            @Override
            @SuppressWarnings("deprecation")
            public boolean performAccessibilityAction(@NonNull View host, int action, @Nullable android.os.Bundle args) {
                if (action == ACTION_CONTROLS) {
                    mBar.showButtons();
                    return true;
                }
                if (action == ACTION_RENAME) {
                    mBar.press(TilingTabStrip.Button.RENAME, 0);
                    return true;
                }
                int control = action - ACTION_CONTROL_BASE;
                if (control >= 0 && control < ACTION_CONTROL_MAX) {
                    if (control >= mBar.controlCount()) return false;
                    mBar.press(mBar.control(control), control);
                    return true;
                }
                int index = action - PaneHeaderAccess.ACTION_MOVE_BASE;
                if (index < 0 || index >= PaneHeaderAccess.ACTION_MOVE_MAX) {
                    return super.performAccessibilityAction(host, action, args);
                }
                List<PaneMove> moves = mListener.paneMoves(mPaneId);
                if (index >= moves.size() || !mListener.onPaneMove(mPaneId, moves.get(index))) return false;
                host.announceForAccessibility(moves.get(index).done(getResources()));
                return true;
            }
        }

        private static final int DRAG_NONE = 0;
        private static final int DRAG_MOVE = 1;
        private static final int DRAG_RESIZE = 2;

        /** The finger that holds the Float; another on it changes nothing. */
        @NonNull private final OneFinger mFinger = new OneFinger();
        final long mPaneId;
        @NonNull final PaneFrame mContent;
        /** Its titlebar: drawn over its top (or bottom) edge; a drag on it moves the Float. */
        @NonNull final TilingTabStrip mBar;
        @NonNull private final int[] mBarAt = new int[2];
        @NonNull private final List<TilingTabStrip.Tab> mBarTab = new ArrayList<>(1);
        /** The press went down on the titlebar: a tap there is the pill's, a hold renames. */
        private boolean mDownOnBar;
        /** The press went down on the titlebar's pill: a drag there carries a Workspace Float. */
        private boolean mDownOnPill;
        /** A Home page's Float: it stays local, a drag never carries it to a Workspace. */
        private boolean mHomeFloat;
        private float mDownX;
        @NonNull private final Runnable mBarHold = this::onBarHold;
        @NonNull private final FocusGlowDrawable mRim = new FocusGlowDrawable(mDensity, FocusGlowDrawable.RIM);
        @NonNull private final FocusGlowDrawable mGhost = new FocusGlowDrawable(mDensity, FocusGlowDrawable.RIM);
        @Nullable private FloatGeometry.Box mBox;
        @Nullable private FloatGeometry.Room mRoom;
        @Nullable private FloatGeometry.Box mDragged;
        private boolean mFocused;
        private boolean mPinned;
        private int mDrag = DRAG_NONE;
        private boolean mDragging;
        private float mDownRawX;
        private float mDownRawY;
        /** A committed move's offset waits for the new margins' layout to go, so nothing jumps. */
        private boolean mSettleTranslation;

        /**
         * The Float's ground: solid under its content's room while the pane wears a glass
         * picture. Its content is the whole Float (the titlebar's band is the content's inset), so
         * the pane's glass runs under the bar too and the bar adds only its step of tint on top.
         * A pane wearing no picture (a Look with no Blur, such as Prism) stands on nothing of the
         * Float's: its own ground at the Windows Opacity is all there is, as a tile's is.
         */
        private final class Backing extends Drawable {
            private final Paint mPaint = new Paint();

            @Override public void draw(@NonNull Canvas canvas) {
                if (!backingDraws()) return;
                Rect b = getBounds();
                float bar = titleBarPx();
                boolean atBottom = mBar != null && mBar.atBottom();
                mPaint.setShader(null);
                mPaint.setColor(mGroundColor);
                if (atBottom) canvas.drawRect(b.left, b.top, b.right, b.bottom - bar, mPaint);
                else canvas.drawRect(b.left, b.top + bar, b.right, b.bottom, mPaint);
                // Under the bar's fade (TitleBar.seamFade) the ground eases in toward the content, so
                // the bar meets the body with no see-through band and no step at the seam.
                float fade = Math.min(TitleBar.SEAM_FADE_DP * mDensity, bar / 2f);
                // A bar with no fade (a Linux window, a Display, a bar wearing its row) has no band to ease in.
                if (!(fade > 0f) || (mBar != null && !mBar.fades())) return;
                float edge = atBottom ? b.bottom - bar : b.top + bar;
                if (mFade == null || mFadePx != fade || mFadeBottom != atBottom || mFadeColour != mGroundColor) {
                    mFadePx = fade;
                    mFadeBottom = atBottom;
                    mFadeColour = mGroundColor;
                    int clear = mGroundColor & 0x00FFFFFF;
                    // In the band's own px, 0 at its top: clear at the bar's side, whole at the content's.
                    mFade = new android.graphics.LinearGradient(0f, 0f, 0f, fade,
                        atBottom ? mGroundColor : clear, atBottom ? clear : mGroundColor,
                        android.graphics.Shader.TileMode.CLAMP);
                }
                float top = atBottom ? edge : edge - fade;
                int save = canvas.save();
                canvas.translate(0f, top);
                mPaint.setShader(mFade);
                canvas.drawRect(b.left, 0f, b.right, fade, mPaint);
                mPaint.setShader(null);
                canvas.restoreToCount(save);
            }

            // The fade's gradient, in the band's own px: built again only when the band's depth,
            // the bar's side or the ground changes, never by a move or a resize.
            @Nullable private android.graphics.Shader mFade;
            private float mFadePx;
            private boolean mFadeBottom;
            private int mFadeColour;

            @Override public void setAlpha(int alpha) { }
            @Override public void setColorFilter(@Nullable android.graphics.ColorFilter filter) { }
            @Override public int getOpacity() { return android.graphics.PixelFormat.TRANSLUCENT; }
        }

        @NonNull private final Backing mBacking = new Backing();

        /** Whether the Float's solid ground is drawn: only under a glass picture its pane wears. */
        boolean backingDraws() {
            return mContent.wearsGlassPicture();
        }

        /** The titlebar's band is the content's inset on the bar's side; the content itself spans the Float. */
        private void insetContent(boolean atBottom) {
            int bar = Math.round(titleBarPx());
            int top = atBottom ? 0 : bar;
            int below = atBottom ? bar : 0;
            if (mContent.getPaddingTop() != top || mContent.getPaddingBottom() != below) {
                mContent.setPadding(0, top, 0, below);
            }
        }

        FloatFrame(@NonNull Context context, long paneId) {
            super(context);
            mPaneId = paneId;
            float radius = floatRadiusPx();
            setOutlineProvider(new ViewOutlineProvider() {
                @Override public void getOutline(View view, Outline outline) {
                    outline.setRoundRect(0, 0, view.getWidth(), view.getHeight(), floatRadiusPx());
                }
            });
            setClipToOutline(true);
            setBackground(mBacking);
            mRim.setCornerRadius(radius);
            setForeground(mRim);
            int bar = Math.round(titleBarPx());
            boolean atBottom = titleBarAtBottom();
            int ink = com.google.android.material.color.MaterialColors.getColor(this,
                com.google.android.material.R.attr.colorOnSurface, Color.WHITE);
            mBar = new TilingTabStrip(this, new FloatBarListener(), ink, BorderGrabber.accent(context));
            mBar.setAtBottom(atBottom);
            // Its buttons stand outside it, over what is around the Float, where its room has space.
            mBar.setOutsideRoom(out -> {
                FloatGeometry.Room room = mRoom;
                if (room == null) return false;
                float top = getTop() + getTranslationY();
                out[0] = room.top * mDensity - top;
                out[1] = (room.top + room.height) * mDensity - top;
                return true;
            });
            mBar.setLook(radius, mLook.glassOpacity(), paneTint(this));
            mBar.setCase(mRetroCase);
            // A screen reader finds the bar by the Float's name, with the moves its drags make as actions.
            androidx.core.view.ViewCompat.setAccessibilityDelegate(this, new FloatMoves());
            mContent = new PaneFrame(context, paneId, true);
            LayoutParams content = new LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT);
            addView(mContent, content);
            insetContent(atBottom);
            mGhost.setCornerRadius(radius);
            mGhost.setCue(BorderGrabber.accent(context), 1f);
            setWillNotDraw(false);
        }

        private float floatRadiusPx() {
            return PaneLook.cornerPx(mLook.cornerDp(), mDensity, getWidth() > 0 ? getWidth() : 1 << 16,
                getHeight() > 0 ? getHeight() : 1 << 16);
        }

        /** What the Float's titlebar asks: its buttons and Rename; a drag on it moves the Float itself. */
        private final class FloatBarListener implements TilingTabStrip.Listener {
            @Override public void onTabPressed(long paneId) { }
            @Override public void onTabHeld(long paneId, float rawX, float rawY) { }
            @Override public void onGripHeld(long shownId, float rawX, float rawY) { }
            @Override public void onTabMove(long paneId, int step) { }
            @Override public void onTabDetach(long paneId) { }

            @Override
            public void onButton(long paneId, @NonNull TilingTabStrip.Button button, @NonNull Rect anchor) {
                mListener.onPaneButton(paneId, button, anchor);
            }

            @NonNull
            @Override
            public List<PaneMove> paneMoves(long paneId) {
                return mListener.paneMoves(paneId);
            }

            @Override
            public boolean onPaneMove(long paneId, @NonNull PaneMove move) {
                return mListener.onPaneMove(paneId, move);
            }
        }

        @Override
        protected void onSizeChanged(int w, int h, int oldw, int oldh) {
            super.onSizeChanged(w, h, oldw, oldh);
            mRim.setBounds(0, 0, w, h);
            // A small Float clamps its corner: the bar's pill and name keep clear of it.
            if (mBar.setLook(floatRadiusPx(), mLook.glassOpacity(), paneTint(this)) | mBar.setCase(mRetroCase)) invalidate();
            contentGrounded(mContent.dragGroundColour());
            mRim.setCornerRadius(floatRadiusPx());
            mBar.prepare();
        }

        /** Its window wears {@code ground} now: the titlebar eases out into it. */
        private void contentGrounded(int ground) {
            if (!mBar.setGround(ground)) return;
            mBar.prepare();
            invalidate();
        }

        /** The titlebar's side changed: the bar and its content's margin swap sides, its controls open the other way. */
        void titleBarMoved() {
            boolean atBottom = titleBarAtBottom();
            if (!mBar.setAtBottom(atBottom)) return;
            mContent.joinTopRow(mBar, this);
            mBar.prepare();
            mBar.dismissButtons();
            insetContent(atBottom);
            mContent.invalidateOutline();
            invalidate();
        }

        /** Takes the look again: the Float's corners, rim, titlebar and its content's. */
        void restyle() {
            mRim.setCornerRadius(floatRadiusPx());
            applyFloatRim();
            invalidateOutline();
            mContent.restyle();
            mBar.setLook(floatRadiusPx(), mLook.glassOpacity(), paneTint(this));
            mBar.setCase(mRetroCase);
            mBar.prepare();
            invalidate();
        }

        private void applyFloatRim() {
            int colour = RimColour.resolve(getContext(), mLook.rimColour());
            float cue = FocusRim.cueStrength(mFocused, mCrowded, mLook.rimOn()) * RimColour.opacity(colour);
            colour |= 0xFF000000;
            // Its content's glass is not lit from beneath (PaneFrame#applyRim): a Float's Live
            // glass does not run the program yet, so the drawn rim is its cue on either route.
            mRim.setCue(colour, cue);
        }

        private boolean mCrowded;

        void setCrowded(boolean crowded) {
            if (mCrowded == crowded) return;
            mCrowded = crowded;
            if (mFocused) applyFloatRim();
        }

        /** The bar and the content description say {@code name} (and {@code tab}) at once; true when the bar changed. */
        private boolean relabelBar(@NonNull String name, @NonNull TilingTabStrip.Tab tab) {
            if (mBarTab.size() != 1 || !mBarTab.get(0).equals(tab)) {
                mBarTab.clear();
                mBarTab.add(tab);
            }
            boolean drawn = mBar.set(mBarTab, mPaneId, false);
            drawn |= mContent.joinTopRow(mBar, this);
            mBar.prepare();
            // The description says what the bar draws: the tab's own label, as headerTab resolved it.
            String said = tab.name;
            if (getContentDescription() == null || !said.contentEquals(getContentDescription()))
                setContentDescription(said);
            return drawn;
        }

        /** A rename or a new title: the open Float's bar and description follow without a render. */
        void relabel(@NonNull String name, @NonNull TilingTabStrip.Tab tab) {
            if (relabelBar(name, tab)) invalidate();
        }

        @Override public void setAlpha(float alpha) {
            if (alpha == getAlpha()) return;
            super.setAlpha(alpha);
            mContent.fadeSurface();
        }

        /** Stands at {@code spec}'s box in {@code room}; nothing is set that is already so. */
        void show(@NonNull FloatSpec spec, @NonNull FloatGeometry.Room room) {
            boolean drawn = relabelBar(spec.name, spec.tab);
            drawn |= mBar.setFocused(spec.focused);
            drawn |= mBar.setHue(spec.hue);
            drawn |= mBar.setActions(true, spec.home);
            mHomeFloat = spec.home;
            drawn |= mBar.setPinned(spec.pinned);
            mBar.prepare();
            if (drawn) invalidate();
            mPinned = spec.pinned;
            if (mFocused != spec.focused) {
                mFocused = spec.focused;
                applyFloatRim();
            }
            mContent.setDimFocus(spec.focused);
            mRoom = room;
            // A drag in hand keeps the finger's box until it lifts.
            if (mDragging) return;
            mBox = spec.box;
            applyBox(spec.box);
        }

        /** Stands at {@code box}: its margins and size, laid out only when they changed. */
        private void applyBox(@NonNull FloatGeometry.Box box) {
            FloatGeometry.Room room = mRoom;
            if (room == null || !(getLayoutParams() instanceof MarginLayoutParams)) return;
            MarginLayoutParams params = (MarginLayoutParams) getLayoutParams();
            int left = Math.round((room.left + box.left) * mDensity);
            int top = Math.round((room.top + box.top) * mDensity);
            int width = Math.max(1, Math.round(box.width * mDensity));
            int height = Math.max(1, Math.round(box.height * mDensity));
            if (params.leftMargin == left && params.topMargin == top && params.width == width
                && params.height == height) return;
            params.leftMargin = left;
            params.topMargin = top;
            params.width = width;
            params.height = height;
            setLayoutParams(params);
            // New, it draws its first frame before a post of the layout gets to its bar.
            if (getWidth() == 0 && getParent() instanceof View && ((View) getParent()).isAttachedToWindow()) {
                ((View) getParent()).getLocationOnScreen(mBarAt);
                inkBar(mBarAt[0] + left, mBarAt[1] + top, width, height);
            }
        }

        /** The top of what a keyboard brings up under the Float, px down its layer; NaN for nothing. */
        private float mFloorPx = Float.NaN;
        /** The furthest down from where it is laid out it may be drawn, to stand over {@link #mFloorPx}: below 0 it is raised. */
        private float mLowestPx = Float.POSITIVE_INFINITY;

        void standOver(float floorPx) {
            mFloorPx = floorPx;
            lift();
        }

        /** Rises as far as {@link #mFloorPx} asks, with the panes' air between them, and no higher than its room. */
        private void lift() {
            FloatGeometry.Room room = mRoom;
            float lowest = Float.POSITIVE_INFINITY;
            if (room != null && getHeight() > 0 && !Float.isNaN(mFloorPx)) {
                float most = Math.max(0f, getTop() - Math.round(room.top * mDensity));
                lowest = Math.max(-most, mFloorPx - Math.round(EDGE_DP * mDensity) - getBottom());
            }
            if (lowest == mLowestPx) return;
            mLowestPx = lowest;
            // A drag just let go sets it as its box is laid out.
            if (mSettleTranslation) return;
            FloatGeometry.Box moved = mDrag == DRAG_MOVE ? mDragged : null;
            if (moved == null) offsetBy(0f, 0f);
            else offsetBy((moved.left - mBox.left) * mDensity, (moved.top - mBox.top) * mDensity);
        }

        /** The drag's offset from where the Float is laid out, no lower than a keyboard lets it stand: a held one is not raised twice. */
        private void offsetBy(float dx, float dy) {
            float y = Math.min(dy, mLowestPx);
            if (getTranslationX() != dx) setTranslationX(dx);
            if (getTranslationY() != y) setTranslationY(y);
        }

        /**
         * The bar's words take the ink that reads on the Float's glass where its bar stands now
         * (a Float is raised, its glass clear). Posted after a layout, never per frame.
         */
        private void reinkBar() {
            if (!isAttachedToWindow() || getWidth() <= 0) return;
            getLocationOnScreen(mBarAt);
            inkBar(mBarAt[0], mBarAt[1], getWidth(), getHeight());
        }

        private void inkBar(int left, int top, int width, int height) {
            if (Math.round(titleBarPx()) <= 0) return;
            if (!mBar.setDefaultInk(floatInk(left, top, left + width, top + height))) return;
            mBar.prepare();
            invalidate();
        }

        @Override
        protected void onLayout(boolean changed, int left, int top, int right, int bottom) {
            super.onLayout(changed, left, top, right, bottom);
            if (changed) AtOnce.post(this, this::reinkBar);
            // In the pass that laid it out for the keyboard, so no frame has the one without the other.
            lift();
            // The new margins stand now: the move's offset goes in the same frame.
            if (!mSettleTranslation) return;
            mSettleTranslation = false;
            offsetBy(0f, 0f);
        }

        @Override
        public boolean onInterceptTouchEvent(MotionEvent ev) {
            if (ev.getActionMasked() != MotionEvent.ACTION_DOWN) return mDrag != DRAG_NONE;
            mListener.onPanePressed(mPaneId, ev.getDownTime());
            mDrag = dragAt(ev.getX(), ev.getY());
            if (mDrag == DRAG_NONE) return false;
            // On the titlebar a drag moves the Float; a tap on its pill shows the buttons, a hold renames.
            mDownOnBar = mBar.takesTouch(ev.getX(), ev.getY());
            mDownX = ev.getX();
            mDownOnPill = mDownOnBar && mBar.onPill(ev.getX());
            removeCallbacks(mBarHold);
            if (mDownOnBar) postDelayed(mBarHold, ViewConfiguration.getLongPressTimeout());
            mDownRawX = ev.getRawX();
            mDownRawY = ev.getRawY();
            mSettleTranslation = false;
            mDragging = false;
            // Nothing beneath (a page's swipe) takes the drag from the Float.
            getParent().requestDisallowInterceptTouchEvent(true);
            return true;
        }

        /** A hold on the titlebar that has not moved: its name is renamed. */
        private void onBarHold() {
            if (!mDownOnBar || mDragging || mDrag == DRAG_NONE) return;
            if (mBar.holdAt(mDownX)) {
                mDownOnBar = false;
                endDrag();
                offsetBy(0f, 0f);
            } else if (mBar.tapAt(mDownX)) {
                // A still press on the pill opens the controls now; the release does not reopen them
                // and a move after it does not carry.
                mDownOnBar = false;
                mDownOnPill = false;
            }
        }

        /** What a press at ({@code x}, {@code y}) drags: the corner sizes, the titlebar and the edges move. */
        private int dragAt(float x, float y) {
            if (mBar.takesTouch(x, y)) return DRAG_MOVE;
            // The rule the Workspace cursor reads too, so its shape tells what a press here does.
            switch (CursorTarget.floatPartAt(getWidth(), getHeight(), x, y, titleBarPx(),
                FLOAT_EDGE_DP * mDensity, FLOAT_CORNER_DP * mDensity, mBar.atBottom())) {
                case FLOAT_CORNER:
                    return DRAG_RESIZE;
                case FLOAT_EDGE:
                    return DRAG_MOVE;
                default:
                    return DRAG_NONE;
            }
        }

        @SuppressLint("ClickableViewAccessibility")
        @Override
        public boolean onTouchEvent(MotionEvent ev) {
            // A press on the body that no content took is still the Float's: nothing under it sees it.
            if (mDrag == DRAG_NONE) return true;
            switch (mFinger.read(ev)) {
                case MotionEvent.ACTION_MOVE:
                    drag(mFinger.rawX() - mDownRawX, mFinger.rawY() - mDownRawY);
                    return true;
                case MotionEvent.ACTION_UP: {
                    removeCallbacks(mBarHold);
                    boolean tap = mDownOnBar && !mDragging;
                    mDownOnBar = false;
                    FloatGeometry.Box box = mDragging ? mDragged : null;
                    endDrag();
                    if (tap) mBar.tapAt(mFinger.x());
                    if (box != null && !box.equals(mBox)) {
                        mBox = box;
                        // The offset stays until the new margins are laid out (onLayout).
                        mSettleTranslation = true;
                        applyBox(box);
                        mListener.onFloatBoxChanged(mPaneId, box);
                    } else {
                        offsetBy(0f, 0f);
                    }
                    return true;
                }
                case MotionEvent.ACTION_CANCEL:
                    removeCallbacks(mBarHold);
                    mDownOnBar = false;
                    endDrag();
                    offsetBy(0f, 0f);
                    return true;
                default:
                    return true;
            }
        }

        @Override
        protected void onDetachedFromWindow() {
            removeCallbacks(mBarHold);
            mBar.release();
            super.onDetachedFromWindow();
        }

        private void drag(float dxPx, float dyPx) {
            FloatGeometry.Box box = mBox;
            FloatGeometry.Room room = mRoom;
            if (box == null || room == null) return;
            if (!mDragging) {
                if (dxPx * dxPx + dyPx * dyPx <= (float) mTouchSlop * mTouchSlop) return;
                if (mDownOnPill && mDrag == DRAG_MOVE && !mHomeFloat && !mPinned && carryFromPill(dxPx, dyPx)) return;
                mDragging = true;
                if (mDrag == DRAG_RESIZE) {
                    // Seeded from the laid-out size, so the live moves never build.
                    mGhost.setBounds(0, 0, getWidth(), getHeight());
                    ((ViewGroup) getParent()).getOverlay().add(mGhost);
                }
            }
            if (mDrag == DRAG_MOVE) {
                mDragged = FloatGeometry.moved(box, dxPx / mDensity, dyPx / mDensity, room);
                offsetBy((mDragged.left - box.left) * mDensity, (mDragged.top - box.top) * mDensity);
            } else {
                mDragged = FloatGeometry.resized(box, dxPx / mDensity, dyPx / mDensity, room);
                // The outline shows the size the lift will give; nothing is laid out meanwhile.
                int gl = Math.round((room.left + mDragged.left) * mDensity);
                int gt = Math.round((room.top + mDragged.top) * mDensity);
                int gr = Math.round((room.left + mDragged.right()) * mDensity);
                int gb = Math.round((room.top + mDragged.bottom()) * mDensity);
                mGhost.setCornerRadius(PaneLook.cornerPx(mLook.cornerDp(), mDensity, gr - gl, gb - gt));
                mGhost.setBounds(gl, gt, gr, gb);
            }
        }

        /**
         * A drag on a Workspace Float's pill lifts the Float into the desktop's carry (its edge dwell
         * moves it to another Workspace); the stream goes to the desktop. False when no carry began.
         */
        private boolean carryFromPill(float dxPx, float dyPx) {
            removeCallbacks(mBarHold);
            long pane = mPaneId;
            // The desktop takes the stream at its next event: the Float's own claim on it ends here.
            getParent().requestDisallowInterceptTouchEvent(false);
            carryFromTab(pane, mDownRawX + dxPx, mDownRawY + dyPx, false);
            if (mCarried != pane) {
                getParent().requestDisallowInterceptTouchEvent(true);
                return false;
            }
            mDownOnBar = false;
            mDownOnPill = false;
            offsetBy(0f, 0f);
            return true;
        }

        /** Ends a drag in hand: the outline goes, and the frame is free to be placed again. */
        void endDrag() {
            if (mDragging && mDrag == DRAG_RESIZE && getParent() instanceof ViewGroup)
                ((ViewGroup) getParent()).getOverlay().remove(mGhost);
            mDrag = DRAG_NONE;
            mDragging = false;
            mDragged = null;
        }

        @Nullable private com.termux.app.chrome.RetroCaseSkin.Cabinet mCabinet;

        /** The corner that sizes it: two short strokes, drawn over the content. */
        @Override
        protected void dispatchDraw(Canvas canvas) {
            super.dispatchDraw(canvas);
            if (mContent.mGround == PaneFrame.GROUND_SHELL) {
                boolean atBottom = mBar.atBottom();
                mCabinet = drawCabinet(canvas, mCabinet, getWidth(), getHeight(), atBottom ? 0f : titleBarPx(),
                    atBottom ? titleBarPx() : 0f, 1f);
            }
            mBar.draw(canvas);
            mContent.drawBarTint(canvas);
            // The sizing corner stands above a bottom bar, not on it.
            drawGrip(canvas, getWidth(), getHeight() - (mBar.atBottom() ? titleBarPx() : 0f), 1f);
        }
    }
}
