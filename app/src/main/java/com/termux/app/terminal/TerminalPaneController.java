package com.termux.app.terminal;

import android.animation.Animator;
import android.animation.AnimatorListenerAdapter;
import android.animation.ValueAnimator;
import android.graphics.Canvas;
import android.graphics.ColorFilter;
import android.graphics.PixelFormat;
import android.graphics.drawable.Drawable;
import android.graphics.Color;
import android.graphics.Outline;
import android.graphics.Paint;
import android.content.res.Configuration;
import android.graphics.Rect;
import android.graphics.RectF;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.os.Trace;
import android.view.Gravity;
import android.view.HapticFeedbackConstants;
import android.view.LayoutInflater;
import android.view.MotionEvent;
import android.view.TouchDelegate;
import android.view.View;
import android.view.ViewPropertyAnimator;
import android.view.ViewConfiguration;
import android.view.ViewGroup;
import android.view.ViewOutlineProvider;
import android.view.animation.PathInterpolator;
import android.widget.FrameLayout;
import android.widget.ImageButton;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.core.content.ContextCompat;
import androidx.core.graphics.ColorUtils;
import androidx.core.view.OneShotPreDrawListener;

import com.google.android.material.color.MaterialColors;
import com.termux.R;
import com.termux.app.DockPlankController;
import com.termux.app.chrome.CornerHold;
import com.termux.app.chrome.CornerTabGeometry;
import com.termux.app.chrome.CornerTabGlyphs;
import com.termux.app.chrome.CornerZones;
import com.termux.app.chrome.PaneCornerHold;
import com.termux.app.chrome.LiveChromeShape;
import com.termux.app.haptics.Haptics;
import com.termux.app.launcher.popup.AnchoredMenu;
import com.termux.app.launcher.popup.AnchoredMenuTheme;
import com.termux.app.launcher.popup.MenuRowFactory;
import com.termux.app.launcher.popup.MenuSpec;
import com.termux.app.material.M3;
import com.termux.app.wall.PaneControlsView;
import com.termux.terminal.TerminalSession;
import com.termux.terminal.TerminalEmulator;
import com.termux.terminal.TextStyle;
import com.termux.view.HoldTiming;
import com.termux.view.KittyCursorTrail;
import com.termux.view.TerminalView;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Owns the terminals that Terminal widgets and Workspace panes host.
 *
 * <p>A {@link Window} is one hosted float: one shell whose pane is drawn in its owner's frame
 * ({@link HostedOwner}). The desktop (Trmx) owns every other terminal. This controller keeps the
 * pane frames and views of the hosted shells, their focus ({@link TerminalFocus}) and their
 * size holds, and reports lifecycle back through {@link Host}.
 */
public class TerminalPaneController {

    public static final String EDGE_LEFT = "left";
    public static final String EDGE_RIGHT = "right";

    /** Matches pane_active_border.xml's stroke width: the line a corner tab lines up against. */
    private static final float STOCK_PANE_BORDER_DP = PaneRim.STOCK_STROKE_DP;
    /** Peak alpha of the glow body, at the edge itself. */
    private static final int GLOW_ALPHA = 165;

    /** Callbacks into the hosting activity. */
    public interface Host {
        /**
         * Stands {@code overlay} (the cursor trail and the pane ghosts) above every place a pane
         * can be drawn, in the window's pages layer, sized to it; true when the host owns that
         * place now. False when it has none (the panes are the pane host's own): the controller
         * then keeps the overlay as the last child of the pane host. Idempotent: asked after every
         * render and every hosted attach, it moves nothing that already stands right.
         */
        default boolean placeMotionOverlay(@NonNull View overlay) { return false; }
        /**
         * Who is in front (a Workspace by its own identity, or a Home page), compared with
         * equals: the cursor trail flies between panes of one Workspace and snaps when another
         * comes to the front, whatever number each carries. Null when the host has no places.
         */
        @Nullable default Object placeInFront() { return null; }
        /**
         * Whether the pages are moving now (a slide between places, a fade, a pan under the
         * finger): a pane's place on screen is not yet where it will rest, so the cursor trail
         * follows no target until they settle.
         */
        default boolean pagesAreMoving() { return false; }
        /**
         * The window to keep live on {@code side} (-1 before, +1 after) of the window in front
         * ({@link com.termux.app.wall.LiveNeighbourPolicy}), or null: none there, or Live windows
         * while swiping is off.
         */
        @Nullable default Window liveNeighbourWindow(int side) { return null; }
        /** Spawn a new shell rooted at {@code cwd} (or default cwd if null); null on failure. */
        @Nullable TerminalSession createShell(@Nullable String cwd);
        /** Wire client + font + text size + keep-screen-on onto a freshly created pane view. */
        void configurePaneView(TerminalView view);
        /**
         * Called after the shell is attached, when per-session view preferences can be selected.
         * {@code pinnedFontSize} is the pane's own zoom, or 0 while it follows the default; the
         * host sets the text size once, so a pinned pane never passes through the default size
         * (each size change is a resize the shell hears).
         */
        default void configureAttachedPaneView(TerminalView view, TerminalSession session,
                                               int pinnedFontSize) {}
        /** Kill/remove a shell session from the service. */
        void removeShell(TerminalSession session);
        /** The active pane changed; activity should refresh anything keyed off the current view. */
        void onActivePaneChanged();
        /**
         * A touch moved focus to another pane of the window already shown ({@link
         * PaneFocusNotice.Kind#PANE}): what is keyed off the active view, and the window chips.
         */
        default void onActivePaneMoved() { onActivePaneChanged(); }
        /** The set of windows/panes changed; activity should rebuild the drawer. */
        void onTreesChanged();
        /**
         * Only pane sizes or split weights changed: no window, pane or session came or went. The
         * arrangement still has to be saved; the drawer, wall and overview rebuild is not needed.
         */
        default void onTreeGeometryChanged() { onTreesChanged(); }
        /**
         * The pane tree was just laid into the host view. Fires for every structural change —
         * split, close, maximize, layout change, window switch — so anything keyed off how many
         * panes are on screen can refresh from one place.
         */
        default void onPanesRendered() {}
        /** A pane's corner controls — move, maximize, close — are now on screen. */
        default void onPaneControlsShown() {}
        default void showHelpOverlay() {}
        /** Those controls are going away again, however the user asked for that. */
        default void onPaneControlsDismissed() {}
        /** The lone pane's corner asked for "Appearance": the editor on the terminal's card. */
        default void openSurfaceEditor() {}
        /** The launcher's settings, asked for from the pane corner's tab. */
        default void openSettings() {}
        /** The pane corner's "More": the sheet a long press on the Terminal opens, for the active pane. */
        default void showMoreSheet() {}

        /**
         * Closes a pane's shell through {@code close}, asking first when the shell runs a
         * foreground program other than itself; with no way to tell, it closes at once.
         */
        default void confirmClosePane(@NonNull TerminalSession session, @NonNull Runnable close) {
            close.run();
        }
        /** The corner tab turned automatic tiling (and focus growth with it) on or off; the host keeps both settings. */
        default void onAutoTilingChanged(boolean enabled) {}
        /**
         * A split's divider moved and only that split was laid out again, so no window-wide
         * layout pass followed; whatever follows pane bounds through one should re-read now.
         */
        default void onSplitMoved() {}
        /** Whether the terminal place is in minimal mode, which the corner tab's glyph shows. */
        default boolean isMinimalMode() { return false; }
        /** Whether the terminal place's pixels can be on screen (false while Widgets or Display rests in front). */
        default boolean isTerminalPlaceOnScreen() { return true; }
        /** The corner tab asked to turn the terminal place's minimal mode on or off. */
        default void toggleMinimalMode() {}
        /** Default working directory when a cwd can't be derived. */
        String defaultCwd();
        /** Spawn a new shell carrying a session name; defaults to an unnamed shell. */
        @Nullable default TerminalSession createNamedShell(@NonNull String name,
                                                           @Nullable String cwd) {
            return createShell(cwd);
        }
        /** An existing, not-currently-displayed shell with this session name, or null. */
        @Nullable default TerminalSession findIdleShellByName(@NonNull String name) {
            return null;
        }
        /**
         * Whether a render/focus pass may move keyboard focus onto the terminal view. False while
         * a launcher-owned text field owns the system IME: stealing its focus mid-lifecycle is what
         * used to strand the system keyboard on screen after the screen turned off and on.
         */
        default boolean shouldTerminalTakeFocus() {
            return true;
        }
        /**
         * Home floats came or went, were minimised or restored: the status bar on Home, its chips
         * and the drawer follow.
         */
        default void onHomeFloatsChanged() {}
        /**
         * The focused terminal gave focus up ({@link TerminalFocus.Change#cause} says why; only the
         * causes that {@link TerminalFocus.Cause#tellsHost tell the host} arrive here). The keyboard
         * follows {@link com.termux.app.terminal.inappkeyboard.KeyboardOwner#eventFor}: lowered (unless Home holds it up), riding
         * out with Home's page, or left as it is.
         */
        default void onTerminalFocusGivenUp(@NonNull TerminalFocus.Change change) {}
        /**
         * A tap on Home beside every float (not a swipe that started there): the keyboard goes
         * away and the page in front is left with it down, unless Home holds it up.
         */
        default void onTapBesideHomeFloats() {}
        /**
         * The shell of the float {@code owner} hosts ended on its own: the float is gone. The
         * owner is a Workspace pane (its Pane closes) or a Terminal widget (it shows the way to
         * start a new shell).
         */
        default void onHostedFloatEnded(@NonNull HostedOwner owner) {}
    }

    /** onSessionFinished outcomes. */
    public static final int FINISHED_UNKNOWN = 0; // shell not in any window
    public static final int FINISHED_PANE = 1;    // pane dropped, window still alive
    public static final int FINISHED_WINDOW = 2;  // window's last pane closed, window removed

    // --- Tree model ---
    static final class Leaf {
        TerminalSession session;
        /**
         * Host-relative fractional bounds (0..1 left/top/right/bottom) while this leaf floats,
         * null while it is tiled. Fractions rather than pixels so rotation and host resizes keep
         * the pane proportionally where the user left it.
         */
        @Nullable RectF floatFrac;
        /**
         * What {@link #floatFrac} was clamped to for the host size it was last laid out against —
         * a projection onto the current host, not user intent. Transient: never saved or restored,
         * because remembering a shape the user did not ask for is the ratchet this replaced.
         */
        @Nullable transient RectF appliedFloatFrac;
        /**
         * The shape the titlebar's Maximise restores, non-null exactly while the float is
         * maximised ({@link FloatTitlebarPolicy#toggleMaximise}). A move or resize by hand ends
         * the maximised state, so a float is never left full-size with a Restore that jumps.
         */
        @Nullable RectF floatRestoreFrac;
        /**
         * This pane's pinned font size, or 0 while it follows the app-wide default. Set the first
         * time the pane is zoomed (and inherited by panes split off it), never by the default
         * changing — so zooming one pane can't move any other.
         */
        int fontSize;
        /**
         * What the font toggle restores while this pane is Compact: 0 for following the default,
         * else the pinned size it had; {@link FontCompactPolicy#NOT_COMPACT} otherwise.
         */
        int compactReturn = FontCompactPolicy.NOT_COMPACT;
        /** This float's size and spot in each orientation, while the process lives. */
        @Nullable HomeFloatPolicy.ShapeMemory shapeMemory;
        /**
         * The Linux window this leaf holds (#387), 0 for a terminal leaf: such a leaf has no
         * {@link #session}; its frame is the window's own page ({@link LinuxPanes}). Floats are
         * leaves too, so a Linux float (#388) is this leaf in {@link Window#floating}.
         */
        long linuxWindowId;
        Leaf(TerminalSession session) { this.session = session; }

        /** A leaf holding Linux window {@code id}. */
        static Leaf linux(long id) {
            Leaf leaf = new Leaf(null);
            leaf.linuxWindowId = id;
            return leaf;
        }

        boolean isLinux() { return linuxWindowId != 0L; }
    }

    /**
     * The Linux windows' side of a split (#387): the frame a Linux leaf shows, and what the split
     * tells the app. Implemented by the Linux windows' controller; none where Wayland is off.
     */
    public interface LinuxPanes {
        /** The page window {@code id}'s pane shows, or null when the window is gone. */
        @Nullable PaneContentFrame frameOf(long windowId);
        /** The split's focus is on Linux window {@code id}'s pane, or on a terminal (0). */
        void focused(long windowId);
        /** Window {@code id} has no split left to stand in: it stands in the row again. */
        void orphaned(long windowId);
        /** Close window {@code id}'s app. */
        void close(long windowId);
        /** Whether window {@code id}'s app asks for the user (its pane wears the attention glow). */
        default boolean asking(long windowId) { return false; }
        /** Whether window {@code id} takes a scale of its own, so its pane's tab offers Scale. */
        default boolean scales(long windowId) { return false; }
        /** Minimise window {@code id}'s pane: it leaves the split and waits as a chip. */
        default void minimise(long windowId) {}
        /** Window {@code id}'s Scale control: its scale rail comes out on the pane. */
        default void showScale(long windowId) {}
        /**
         * Whether window {@code id} is a desktop's (spec #394): its pane tab's Maximise takes the
         * whole screen ({@link #fullScreen}) instead of maximising the pane in the split.
         */
        default boolean isDesktop(long windowId) { return false; }
        /** A desktop window {@code id}'s Maximise: it takes the whole screen. */
        default void fullScreen(long windowId) {}
    }

    @Nullable private LinuxPanes mLinuxPanes;

    public void setLinuxPanes(@Nullable LinuxPanes panes) {
        mLinuxPanes = panes;
    }

    /** The frame {@code leaf} shows: a terminal's pane frame, or the Linux window's page. */
    @Nullable
    private PaneContentFrame frameOf(@NonNull Leaf leaf) {
        if (!leaf.isLinux()) return mPaneFrames.get(leaf.session);
        return mLinuxPanes == null ? null : mLinuxPanes.frameOf(leaf.linuxWindowId);
    }

    @Nullable
    private static TerminalSession activeSessionOf(@Nullable Window w) {
        return w == null || w.active == null || w.active.isLinux() ? null : w.active.session;
    }

    /** A hosted float: its one pane. Stable identity (object). */
    public static final class Window {
        private static final java.util.concurrent.atomic.AtomicLong NEXT_ID =
            new java.util.concurrent.atomic.AtomicLong(1L);
        /** Runtime-stable UI identity; independent from the window's mutable list index. */
        public final long id = NEXT_ID.getAndIncrement();
        Leaf active;
        /**
         * Retained automatic layout, or null when the window is manually managed. While set, the
         * layout keeps managing the window: adding or removing a pane recomputes the tree from it.
         * Any hand-shaping operation clears it, because otherwise the next split would silently
         * throw that shaping away.
         */
        @Nullable String layoutPolicy;
        /**
         * User-given tab name, or null while the tab derives its label from the window's foreground
         * process. Held per window rather than per shell so the label survives every pane change
         * inside it — splitting, closing and refocusing panes all leave the name alone.
         */
        @Nullable String name;
        /**
         * Panes detached from the tiled tree into freely positioned floats. List order is z-order
         * (last on top). A float always coexists with a non-empty tiled tree: the last tiled pane
         * can never float, and a dying tiled root promotes a float back into the tree.
         */
        final List<Leaf> floating = new ArrayList<>();
        /**
         * The share a focused pane grows to along each axis, learned from the last divider the
         * user dragged in this window; 0 until then, meaning {@link #FOCUS_GROW_SHARE}.
         */
        float focusShareH, focusShareV;
        /**
         * Whose terminal this is: a Terminal widget's or a Workspace pane's. A hosted float is in
         * no float layer, no chip, no pill and no count: its owner's frame is its frame, and it
         * lives and dies with the owner.
         */
        @NonNull final HostedOwner hostedOwner;
        Window(@NonNull Leaf leaf, @NonNull HostedOwner owner) {
            active = leaf;
            hostedOwner = owner;
        }

        /** Whether this float is a hosted terminal; every window is. */
        public boolean isHostedFloat() { return true; }

        /** Whether a Terminal widget hosts this float. */
        public boolean isTerminalWidgetFloat() { return hostedOwner.isTerminalWidget(); }

        /** Whether a Workspace pane hosts this float. */
        public boolean isWorkspacePaneFloat() { return hostedOwner.isWorkspacePane(); }

        /** Whose terminal this is. */
        @NonNull public HostedOwner hostedOwner() { return hostedOwner; }
    }

    private final Host mHost;
    @Nullable private PaneSurfaceStyle mSurfaceStyle;
    private final FrameLayout mHostView;
    private final LayoutInflater mInflater;

    /** All live windows (across every session). */
    private final List<Window> mWindows = new ArrayList<>();
    /** Cached pane frames + terminal views, keyed by shell session (reused across re-renders). */
    private final Map<TerminalSession, PaneContentFrame> mPaneFrames = new HashMap<>();
    /**
     * Each frame's glass view, kept beside {@link #mPaneFrames} (and with the same keys) so the
     * per-frame re-aim of a slide does not look it up in every pane.
     */
    private final Map<TerminalSession, PaneGlassBackdropView> mPaneGlassViews = new HashMap<>();
    private final Map<TerminalSession, TerminalView> mPaneViews = new HashMap<>();
    /** Live border drawable + focus state per pane, so a focus flip can crossfade and a
     *  redundant re-render can leave a mid-flight crossfade untouched instead of snapping it. */
    private final Map<Object, PaneRim> mBorderStates = new HashMap<>();
    /** Which panes are asking for the user; the border reads it (updateActiveBorders). */
    private final PaneAttention mPaneAttention = new PaneAttention();
    private boolean mUpdatingBorders;
    /** How much of every rim the wall's slide leaves showing; 1 at rest (setRimTravelAlpha). */
    private float mRimTravelAlpha = 1f;
    /**
     * Home floats a terminal widget hosts, in the order they were opened. Each is also in
     * {@link #mWindows}, so a shell finds it as a window and no adoption makes a second one, but
     * none is a free Home float of its own: there are none any more, so the lists and counts of
     * Home floats below are always empty.
     */
    private final List<Window> mHostedFloats = new ArrayList<>();
    /** Each hosted float's container, kept while its widget is off screen. */
    private final Map<Window, HostedFloatContainer> mHostedContainers = new HashMap<>();
    /** Where Home floats are drawn, over the Home pages; null until the host gives one. */
    @Nullable private HomeFloatLayer mHomeFloatLayer;
    @Nullable private FloatGlass mHomeFloatGlass;
    @Nullable private FloatGlass mWindowFloatGlass;
    /**
     * The one record of which Home terminal holds focus, whose pane takes the keyboard; none while
     * Home or a window has it. Written only through {@link #mFocus}, with a cause.
     */
    private final TerminalFocus mFocus = new TerminalFocus();
    { mFocus.addListener(this::onTerminalFocusChanged); }
    /** What covers the float layer, on screen: the status bar's bottom, the dock's top, the keyboard's top. */
    private int mHomeRoomTopOnScreenPx = Integer.MIN_VALUE;
    private int mHomeDockTopOnScreenPx = Integer.MAX_VALUE;
    private int mHomeKeyboardTopOnScreenPx = -1;
    /** Home's Margin in px: the air the floats' room keeps inside what covers the layer. */
    private int mHomeFloatMarginPx;
    /** Ghosts of closed panes and the cursor's flight between panes; above everything. */
    private final PaneMotionOverlayView mMotionOverlay;

    /** Nested controller-wide lease covering every source of transient host geometry. */
    private int mHostSurfaceResizeDepth;
    /**
     * The activity's return hold ({@link ReturnResizeHold}) is one of the leases above: one count
     * of {@link #mHostSurfaceResizeDepth}, taken when the launcher stops and given back once the
     * layout it returns to has settled, so it composes with the scheduler's holds rather than one
     * ending the other's pause early.
     */
    private boolean mReturnHoldActive;
    /**
     * A return hold covered the pause span now open: the resume that ends the span (whichever
     * lease is last to go) is logged as {@link TerminalView#CAUSE_RETURN_HOLD}.
     */
    private boolean mReturnHoldInSpan;
    /**
     * Owns the grid's pause through the transitions this controller drives (focus growth, a
     * resize-key burst, a divider or float drag), so they share one resize with whatever else is
     * moving the host. Null in tests and before the activity wires it: the pause is then direct.
     */
    @Nullable private GeometryScheduler mGeometry;
    /** The hold a change of the Workspaces' room keeps on the grid until its render's layout. */
    @Nullable private GeometryScheduler.Transition mRoomHold;
    /**
     * A room hold not let go by the render the desktop posts for its new room is let go after
     * this long. That render always runs first today: a fail-safe, so the grid never stays held.
     */
    private static final long ROOM_HOLD_BACKSTOP_MS = 1000L;
    /**
     * A room hold took part in the grid's hold now open: its resume gives every pane laid out in
     * its slot its size, the hidden ones too (a neighbouring Workspace kept warm one swipe away),
     * as the render after a room change did before it was held.
     */
    private boolean mRoomHoldInSpan;
    private final Runnable mRoomHoldBackstop = this::releaseGridForRoom;
    private final Handler mRoomHoldHandler = new Handler(Looper.getMainLooper());

    @Nullable private Runnable mOnActiveWindowChanged;

    /** Fallback gap between tiled panes when no surface style is attached. */
    private static final int DIVIDER_DP = 1;

    /**
     * The one cursor-trail listener every pane view is given; see {@link TerminalView.CursorTrailListener}.
     * Shared rather than one per view since only the focused pane's cursor is ever the trail's
     * target — the listener's job is just telling the overlay when to re-check that.
     */
    private final TerminalView.CursorTrailListener mCursorTrailListener =
        new TerminalView.CursorTrailListener() {
            @Override public void onCursorMayHaveMoved(@NonNull TerminalView view) {
                if (view == getActivePaneView()) mMotionOverlay.requestCursorTrailFrame();
                // The focused Home float rides above the keyboard with its cursor's row.
                if (mFocus.focused() != null && mHomeKeyboardTopOnScreenPx >= 0
                    && view == getActivePaneView()) applyHomeFloatLift();
            }

            @Override public void onCursorTrailSnap(@NonNull TerminalView view) {
                if (view == getActivePaneView()) mMotionOverlay.snapCursorTrailOnNextFrame();
            }

            @Override public void onCursorTrailEnabledChanged(@NonNull TerminalView view, boolean enabled) {
                mMotionOverlay.setCursorTrailEnabled(enabled && arePaneAnimationsEnabled());
            }
        };

    /** Reused by {@link #provideCursorTarget}, so the animated pull runs no arrays of its own. */
    private final int[] mCursorViewLocationScratch = new int[2];
    private final int[] mCursorOverlayLocationScratch = new int[2];
    private final float[] mCursorBentScratch = new float[2];
    /** Scratch for the rect the frame's picture bends over ({@link PaneContentFrame#retroBend}). */
    private final float[] mCursorBendRectScratch = new float[4];
    /** The text sizing block the cursor stands in: row, column, rows, columns. */
    private final int[] mCursorBlockScratch = new int[4];

    public TerminalPaneController(Host host, FrameLayout hostView, LayoutInflater inflater) {
        mHost = host;
        mHostView = hostView;
        mInflater = inflater;
        mPaneAttention.setListener(id -> {
            Runnable marks = mPaneMarkListener;
            if (marks != null) marks.run();
        });
        mMotionOverlay = new PaneMotionOverlayView(hostView.getContext());
        mMotionOverlay.setCursorTargetProvider(this::provideCursorTarget);
    }

    /**
     * Asks the host to stand the motion overlay over the panes, wherever they are drawn. Called when
     * the host's place for it appears (the Workspaces are installed) and as a pane comes on screen
     * outside the pane host, which the pane host never reaches.
     */
    public void placeMotionOverlay() {
        mHost.placeMotionOverlay(mMotionOverlay);
    }

    /** The product of {@code view}'s and its ancestors' scales: what the screen sees of its units. */
    private static void accumulatedScale(@NonNull View view, @NonNull float[] out) {
        float x = 1f;
        float y = 1f;
        for (View at = view; at != null; ) {
            x *= at.getScaleX();
            y *= at.getScaleY();
            at = at.getParent() instanceof View ? (View) at.getParent() : null;
        }
        out[0] = x == 0f ? 1f : x;
        out[1] = y == 0f ? 1f : y;
    }
    private final float[] mCursorOverlayScaleScratch = new float[2];

    /**
     * {@link PaneMotionOverlayView.CursorTargetProvider}: the focused pane's cursor shape rect, in
     * the overlay's own pixel coordinates, pulled fresh on every animated frame. The shape rect
     * matches what {@code TerminalRenderer} actually draws for each cursor style — see
     * {@code TextBlockGeometry#cursorRect} — so the trail's target is exactly the pixels the live
     * cursor occupies, not just its cell. Inside a kitty text sizing block (OSC 66, a heading
     * drawn big) the renderer grows the cursor over the whole block, and the target grows with it.
     */
    private boolean provideCursorTarget(@NonNull PaneMotionOverlayView.CursorTarget out) {
        TerminalView view = getActivePaneView();
        if (!canAnimateView(view)) return false;
        // The pane is still sliding to where it rests: a target taken now is a point on the way.
        if (mHost.pagesAreMoving()) return false;
        TerminalEmulator emulator = view.mEmulator;
        if (emulator == null) return false;
        // Scrolled back, kitty draws no cursor (collect_cursor_info) and scrolling never moves its
        // trail's target; with no target here, a scroll can never smear a trail across the pane.
        if (view.getTopRow() != 0) return false;
        int row = emulator.getCursorRow();
        if (row < 0 || row >= emulator.mRows) return false;
        float cellWidth = view.getTerminalCellWidthPixels();
        float cellHeight = view.getTerminalCellHeightPixels();
        if (cellWidth <= 0f || cellHeight <= 0f) return false;
        view.getLocationOnScreen(mCursorViewLocationScratch);
        mMotionOverlay.getLocationOnScreen(mCursorOverlayLocationScratch);
        int column = emulator.getCursorCol();
        int columns = 1;
        int rows = 1;
        // The block the renderer last drew the cursor over; its top row is negative once it has
        // scrolled partly into the transcript, which the row-top mapping below carries as is.
        int[] block = mCursorBlockScratch;
        if (view.mRenderer != null
            && view.mRenderer.copyCursorBlock(emulator.getContent(), row, column, block)) {
            row = block[0];
            column = block[1];
            rows = block[2];
            columns = block[3];
        }
        // The overlay stands in the same scaled frame as the panes (Edit mode shrinks the whole
        // shell): a screen distance is that many overlay units times the frame's scale, while a
        // view's own offsets are already in the frame's units.
        accumulatedScale(mMotionOverlay, mCursorOverlayScaleScratch);
        float unscaleX = 1f / mCursorOverlayScaleScratch[0];
        float unscaleY = 1f / mCursorOverlayScaleScratch[1];
        float cellLeft = (mCursorViewLocationScratch[0] - mCursorOverlayLocationScratch[0]) * unscaleX
            + view.getPointX(column);
        // The row's painted top, not row * height: the grid is drawn offset (anchored to the
        // bottom, travelling, smooth-scrolled) and starts its rows an ascent's slack down.
        float cellTop = (mCursorViewLocationScratch[1] - mCursorOverlayLocationScratch[1]) * unscaleY
            + view.getRowTopPixels(row);
        cursorShapeRect(emulator.getCursorStyle(), cellLeft, cellTop, cellWidth * columns,
            cellHeight * rows, cellWidth, cellHeight, out);
        out.hasClip = false;
        if (view.getParent() instanceof PaneContentFrame) {
            PaneContentFrame frame = (PaneContentFrame) view.getParent();
            frame.getLocationOnScreen(mCursorViewLocationScratch);
            float frameX = (mCursorViewLocationScratch[0] - mCursorOverlayLocationScratch[0]) * unscaleX;
            float frameY = (mCursorViewLocationScratch[1] - mCursorOverlayLocationScratch[1]) * unscaleY;
            float bend = frame.retroBend(mCursorBendRectScratch);
            float[] card = mCursorBendRectScratch;
            out.hasClip = true;
            out.clipLeft = frameX + card[0];
            out.clipTop = frameY + card[1];
            out.clipRight = frameX + card[2];
            out.clipBottom = frameY + card[3];
            clipToAncestorClips(frame, unscaleX, unscaleY, out);
            // A bent CRT card shows the cursor somewhere else than it sits; aim the trail there.
            if (bend > 0f) {
                ScreenBend.shown(bend, card, out.left - frameX, out.top - frameY, mCursorBentScratch);
                float left = frameX + mCursorBentScratch[0];
                float top = frameY + mCursorBentScratch[1];
                ScreenBend.shown(bend, card, out.right - frameX, out.bottom - frameY,
                    mCursorBentScratch);
                out.left = left;
                out.top = top;
                out.right = frameX + mCursorBentScratch[0];
                out.bottom = frameY + mCursorBentScratch[1];
            }
        }
        // One cell even over a block: kitty's start threshold counts cells of the grid, and a move
        // that stays inside one block leaves the target where it was, so it never trails anyway.
        out.cellWidthPx = cellWidth;
        out.cellHeightPx = cellHeight;
        out.dectcemOn = emulator.isCursorEnabled();
        out.positionChangedAtMillis = emulator.getCursorPositionChangedAtMillis();
        // Any stable non-zero identity will do: it only has to tell one pane from another.
        out.ownerId = System.identityHashCode(view) | (1L << 32);
        out.color = cursorColorOf(view);
        return true;
    }

    private final android.graphics.Rect mCursorClipBoundsScratch = new android.graphics.Rect();
    private final int[] mCursorClipLocationScratch = new int[2];
    private final float[] mCursorClipScaleScratch = new float[2];

    /**
     * Cuts the target's clip to what is visible of the pane: the clip bounds an ancestor puts on
     * it (a hosted pane's slot, cut by the keyboard-up cover and by its window's edge), which the
     * overlay, a sibling of the desktop, does not inherit. Allocation-free.
     */
    private void clipToAncestorClips(@NonNull View from, float unscaleX, float unscaleY,
                                     @NonNull PaneMotionOverlayView.CursorTarget out) {
        for (android.view.ViewParent at = from.getParent(); at instanceof View;
             at = at.getParent()) {
            View ancestor = (View) at;
            if (!ancestor.getClipBounds(mCursorClipBoundsScratch)) continue;
            ancestor.getLocationOnScreen(mCursorClipLocationScratch);
            accumulatedScale(ancestor, mCursorClipScaleScratch);
            android.graphics.Rect bounds = mCursorClipBoundsScratch;
            float left = (mCursorClipLocationScratch[0] - mCursorOverlayLocationScratch[0]) * unscaleX
                + bounds.left * mCursorClipScaleScratch[0] * unscaleX;
            float top = (mCursorClipLocationScratch[1] - mCursorOverlayLocationScratch[1]) * unscaleY
                + bounds.top * mCursorClipScaleScratch[1] * unscaleY;
            float right = left + bounds.width() * mCursorClipScaleScratch[0] * unscaleX;
            float bottom = top + bounds.height() * mCursorClipScaleScratch[1] * unscaleY;
            out.clipLeft = Math.max(out.clipLeft, left);
            out.clipTop = Math.max(out.clipTop, top);
            out.clipRight = Math.min(out.clipRight, right);
            out.clipBottom = Math.min(out.clipBottom, bottom);
        }
        // Nothing of the pane shows: an empty clip, never an inverted one.
        if (out.clipRight < out.clipLeft) out.clipRight = out.clipLeft;
        if (out.clipBottom < out.clipTop) out.clipBottom = out.clipTop;
    }

    /**
     * The cursor's shape rect over what it covers — one cell, or a whole text sizing block — as
     * {@code TextBlockGeometry#cursorRect} paints it: a block cursor fills it, a bar stands at its
     * left edge down its full height a quarter of a cell wide, and an underline a quarter of a
     * cell thick runs along its bottom.
     */
    static void cursorShapeRect(int shape, float left, float top, float width, float height,
                                float cellWidth, float cellHeight,
                                @NonNull PaneMotionOverlayView.CursorTarget out) {
        out.left = left;
        out.top = top;
        out.right = left + width;
        out.bottom = top + height;
        if (shape == TerminalEmulator.TERMINAL_CURSOR_STYLE_BAR) {
            out.right = left + cellWidth / 4f;
        } else if (shape == TerminalEmulator.TERMINAL_CURSOR_STYLE_UNDERLINE) {
            out.top = out.bottom - cellHeight / 4f;
        }
    }

    /** App defaults for the tunables {@code kitty.conf} may override; see the class's design brief. */
    private static final long DEFAULT_CURSOR_TRAIL_DELAY_MS = 10L;
    // kitty's own defaults: the halo makes the trail visible, the decays need not. Longer ones
    // (0.15/0.60 s, tried 2026-11-02) left a newline's streak lingering over a slow ssh echo.
    private static final float DEFAULT_CURSOR_TRAIL_DECAY_FAST = 0.10f;
    private static final float DEFAULT_CURSOR_TRAIL_DECAY_SLOW = 0.40f;
    private static final int DEFAULT_CURSOR_TRAIL_THRESHOLD = 2;

    /** Trail style id from kitty.conf {@code custom_shaders}; null when it names none. */
    @Nullable private String mKittyCursorTrailStyleId;
    /** Trail style id from the Settings preference. */
    @Nullable private String mPrefCursorTrailStyleId;
    /** Retro effect id from the Settings preference; one global setting for every terminal pane. */
    @Nullable private String mRetroEffectId;

    /** Records the Settings choice; kitty.conf still wins when it names a style. */
    public void setCursorTrailStylePreference(@Nullable String id) {
        mPrefCursorTrailStyleId = id;
        applyEffectiveCursorTrailStyle();
    }

    private void applyEffectiveCursorTrailStyle() {
        mMotionOverlay.setCursorTrailStyle(
            CursorTrailStyle.effective(mKittyCursorTrailStyleId, mPrefCursorTrailStyleId));
    }

    /** Sets the retro effect on every terminal pane frame (not wall widget pages), now and later. */
    public void setRetroEffectPreference(@Nullable String id) {
        mRetroEffectId = id;
        PaneRetroStyle style = PaneRetroStyle.fromId(id);
        for (Map.Entry<TerminalSession, PaneContentFrame> entry : mPaneFrames.entrySet()) {
            PaneRetroStyle own = ownScreenEffectOf(entry.getKey());
            entry.getValue().setRetroStyle(own != null ? own : style);
        }
    }

    /** The screen effect of the slot showing {@code session}, when it has one of its own; else null. */
    @Nullable
    private PaneRetroStyle ownScreenEffectOf(@NonNull TerminalSession session) {
        Window hosted = hostedFloatOf(session);
        HostedFloatContainer container = hosted == null ? null : mHostedContainers.get(hosted);
        HostedFloatSlot slot = container == null ? null : container.slot();
        return slot == null ? null : slot.ownScreenEffect();
    }

    /**
     * Feeds the trail's tunables from a freshly (re)loaded {@code kitty.conf}: {@code cursor_trail}
     * (a positive value only — kitty's own on/off use of 0 is not this app's switch, which stays the
     * separate {@code terminal_cursor_trail} preference {@link TerminalView.CursorTrailListener}
     * carries in), {@code cursor_trail_decay}, {@code cursor_trail_start_threshold} and
     * {@code cursor_trail_color}. Called wherever the font config is (re)loaded, since kitty.conf is
     * read once for both.
     */
    public void applyCursorTrailKittyConfig(@NonNull TerminalFontConfig.Result config) {
        mKittyCursorTrailStyleId = config.cursorTrailStyleId;
        applyEffectiveCursorTrailStyle();
        long delayMs = config.cursorTrailDelayMs > 0
            ? config.cursorTrailDelayMs : DEFAULT_CURSOR_TRAIL_DELAY_MS;
        float decayFast = config.cursorTrailDecayFast != null
            ? config.cursorTrailDecayFast : DEFAULT_CURSOR_TRAIL_DECAY_FAST;
        float decaySlow = config.cursorTrailDecaySlow != null
            ? config.cursorTrailDecaySlow : DEFAULT_CURSOR_TRAIL_DECAY_SLOW;
        int thresholdX = config.cursorTrailThresholdX != null
            ? config.cursorTrailThresholdX : DEFAULT_CURSOR_TRAIL_THRESHOLD;
        int thresholdY = config.cursorTrailThresholdY != null
            ? config.cursorTrailThresholdY : DEFAULT_CURSOR_TRAIL_THRESHOLD;
        boolean hasColor = config.cursorTrailColor != null;
        int color = hasColor ? config.cursorTrailColor : 0;
        mMotionOverlay.setCursorTrailConfig(new KittyCursorTrail.Config(
            delayMs, decayFast, decaySlow, thresholdX, thresholdY, hasColor, color));
    }

    /**
     * Create and show a single sessionless pane view so the activity has a non-null active view
     * during onCreate (before any window exists). Discarded on the first {@link #showWindow}.
     */
    public TerminalView createBootstrapView() {
        FrameLayout frame = (FrameLayout) mInflater.inflate(R.layout.view_terminal_pane, mHostView, false);
        TerminalView view = frame.findViewById(R.id.terminal_view);
        mHost.configurePaneView(view);
        mHostView.removeAllViews();
        mHostView.addView(frame, new FrameLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        return view;
    }

    // --- Window lifecycle ---

    // --- Behaviour preferences ---

    /** Bring {@code w} to the front: a hosted float is focused where its owner draws it. */
    public void showWindow(Window w) {
        if (w == null) return;
        focusHomeFloat(w, TerminalFocus.Cause.TAP);
    }

    // --- Live neighbour windows (LiveNeighbourPolicy) ---

    /** Told after the active window changed (a window step, one opened or closed). */
    public void setOnActiveWindowChanged(@Nullable Runnable listener) {
        mOnActiveWindowChanged = listener;
    }

    /** The window whose tree or floats contain {@code shell}, or null. */
    @Nullable public Window windowOf(@Nullable TerminalSession shell) {
        if (shell == null) return null;
        for (Window w : mWindows)
            for (Leaf leaf : allLeavesOf(w))
                if (leaf.session == shell) return w;
        return null;
    }

    /** All shells of {@code w}: tiled leaves first, then floating panes. */
    public List<TerminalSession> shellsOf(Window w) {
        List<TerminalSession> out = new ArrayList<>();
        if (w != null) for (Leaf leaf : allLeavesOf(w)) if (!leaf.isLinux()) out.add(leaf.session);
        return out;
    }

    /** The focused shell of {@code w} (its representative for the drawer). */
    @Nullable public TerminalSession windowActiveSession(@Nullable Window w) {
        return activeSessionOf(w);
    }

    /** Remove a whole window (all panes, floating included). Returns its shells to kill. */
    public List<TerminalSession> removeWindow(Window w) {
        List<TerminalSession> sessions = new ArrayList<>();
        if (w == null) return sessions;
        for (Leaf leaf : allLeavesOf(w)) {
            if (leaf.isLinux()) {
                if (mLinuxPanes != null) mLinuxPanes.orphaned(leaf.linuxWindowId);
                continue;
            }
            sessions.add(leaf.session);
            detachPaneView(leaf.session);
        }
        mWindows.remove(w);
        if (mHostedFloats.remove(w)) {
            // Its widget lets go of it: no lift left on the widget, no container in its slot.
            HostedFloatContainer container = mHostedContainers.remove(w);
            if (container != null) container.leaveSlot();
            if (mFocus.isFocused(targetOf(w))) mFocus.release(TerminalFocus.Cause.CLOSED);
        }
        return sessions;
    }

    // --- Queries ---

    @Nullable public TerminalSession getActiveSession() {
        // A focused hosted float takes the keyboard: it is the pane typing reaches.
        Window focusedFloat = focusedFloat();
        return focusedFloat != null && focusedFloat.active != null
            ? focusedFloat.active.session : null;
    }

    /** Whether every pane treats touch as the mouse; see {@link TerminalView#setTouchMouseMode}. */
    private boolean mTouchMouseMode;

    /** Turn mouse mode on or off for every pane there is and every pane to come. */
    public void setTouchMouseMode(boolean enabled) {
        mTouchMouseMode = enabled;
        for (TerminalView view : mPaneViews.values()) view.setTouchMouseMode(enabled);
    }

    public boolean isTouchMouseMode() {
        return mTouchMouseMode;
    }

    @Nullable public TerminalView getActivePaneView() {
        TerminalSession s = getActiveSession();
        return s == null ? null : mPaneViews.get(s);
    }

    /** Every pane view that exists, shown or not (a Trmx tile that is not in focus has one too). */
    public List<TerminalView> allPaneViews() {
        return new ArrayList<>(mPaneViews.values());
    }

    /** Re-measure every visible pane once layout settles. Returning from another app can leave the
     *  panes measured against a stale (tiny) host size; posting updateSize after the next layout
     *  pass recomputes rows/cols against the restored full size. While any lease holds the grid
     *  (the return hold among them) the posted updateSize only marks the pane pending, and the
     *  lease's release sends the one size. */
    public void refreshPaneSizes() {
        for (TerminalView v : shownHomeFloatPaneViews())
            v.post(v::updateSize);
        for (TerminalView v : shownHostedFloatPaneViews())
            v.post(v::updateSize);
    }

    /** The pane views of the hosted floats laid out in their slots now, shown or not. */
    @NonNull
    private List<TerminalView> inSlotHostedFloatPaneViews() {
        List<TerminalView> out = new ArrayList<>();
        for (Window w : mHostedFloats) {
            HostedFloatContainer container = mHostedContainers.get(w);
            TerminalView view = w.active == null ? null : mPaneViews.get(w.active.session);
            if (container != null && container.isInSlot() && view != null && view.getWidth() > 0
                && view.getHeight() > 0) out.add(view);
        }
        return out;
    }

    /** The pane views of the hosted floats whose widget is on screen now. */
    @NonNull
    private List<TerminalView> shownHostedFloatPaneViews() {
        List<TerminalView> out = new ArrayList<>();
        for (Window w : mHostedFloats) {
            HostedFloatContainer container = mHostedContainers.get(w);
            TerminalView view = w.active == null ? null : mPaneViews.get(w.active.session);
            if (container != null && container.isInSlot() && view != null && view.isShown())
                out.add(view);
        }
        return out;
    }

    /**
     * The pane views of the Home floats laid out in the float layer now: not minimised and on the
     * Home page shown. They are never the pane host's, so {@link #getVisiblePaneViews()} leaves
     * them out, but a grid hold pauses them with every other pane and they are owed its size.
     */
    @NonNull
    private List<TerminalView> shownHomeFloatPaneViews() {
        List<TerminalView> out = new ArrayList<>();
        return out;
    }

    /** Hands the grid's pause to {@code geometry} for the transitions this controller drives. */
    public void setGeometryScheduler(@Nullable GeometryScheduler geometry) {
        mGeometry = geometry;
        mRoomHoldHandler.removeCallbacks(mRoomHoldBackstop);
        mRoomHold = null;
    }

    /**
     * The Workspaces' room is changing size in the layout pass running now, which lays the panes
     * out at the last render's size: their grid holds from here, so no shell hears that size, until
     * {@link #releaseGridForRoom}. Without a scheduler (tests) nothing holds.
     */
    public void holdGridForRoom() {
        GeometryScheduler geometry = mGeometry;
        if (geometry == null || mRoomHold != null) return;
        mRoomHoldInSpan = true;
        mRoomHold = geometry.begin(GeometryScheduler.Reason.LAYOUT, false, false);
        mRoomHoldHandler.postDelayed(mRoomHoldBackstop, ROOM_HOLD_BACKSTOP_MS);
    }

    /** The render for the new room has run: the grid takes its one size after that render's layout. */
    public void releaseGridForRoom() {
        mRoomHoldHandler.removeCallbacks(mRoomHoldBackstop);
        GeometryScheduler.Transition hold = mRoomHold;
        mRoomHold = null;
        GeometryScheduler geometry = mGeometry;
        if (geometry != null) geometry.settle(hold, false);
    }

    /** Coalesce a host-surface animation into one final PTY resize. */
    public void beginHostSurfaceResize() {
        mHostSurfaceResizeDepth++;
        if (mHostSurfaceResizeDepth == 1) setAllPaneSizeUpdatesPaused(true, false);
    }

    /** Finish a host resize; the settled takeover may size to zero height. */
    public void finishHostSurfaceResizeKeepingBottom() {
        if (mHostSurfaceResizeDepth == 0) return;
        mHostSurfaceResizeDepth--;
        if (mHostSurfaceResizeDepth == 0) setAllPaneSizeUpdatesPaused(false, true);
    }

    /**
     * The launcher left the screen: hold the grid until {@link #finishReturnHold}. False when a
     * return hold was already open.
     */
    public boolean beginReturnHold() {
        if (mReturnHoldActive) return false;
        mReturnHoldActive = true;
        mReturnHoldInSpan = true;
        beginHostSurfaceResize();
        return true;
    }

    /**
     * The layout it came back to has come: give back the return hold's lease. Every pane is a
     * hosted float, which keeps its rest layout behaviour: a pane on screen hears its size if it
     * changed, a hidden one drops what the return made pending, unless the room changed under the
     * hold (a room hold shares the span), when the next Workspace's hidden panes take it too.
     */
    public void finishReturnHold() {
        if (!mReturnHoldActive) return;
        mReturnHoldActive = false;
        finishHostSurfaceResizeKeepingBottom();
    }

    /** The cover last applied, so a frame that repeats it touches no pane. */
    private int mTravelBottomCoverPx;

    /**
     * The wall's travel has the chrome's live top edge {@code coverPx} up from this host's bottom
     * edge, over room the panes still hold: every tiled pane reaching into that band is clipped at
     * it ({@link PaneContentFrame#setTravelBottomInsetPx}), so its slab ends where the rising
     * keyboard or dock begins rather than under it, and a chrome sliding away uncovers it. 0 at
     * settle puts every pane back to its laid-out bottom. Floats are frames of their own over the
     * place and are left alone; a maximized pane is the one tile.
     */
    public void setTravelBottomCoverPx(int coverPx) {
        int cover = Math.max(0, coverPx);
        if (cover == mTravelBottomCoverPx) return;
        mTravelBottomCoverPx = cover;
    }

    /** The pane view showing {@code session}, if it is a leaf of the active window. */
    @Nullable public TerminalView getViewForSession(@Nullable TerminalSession session) {
        return session == null ? null : mPaneViews.get(session);
    }

    /** Focus the pane showing {@code session} when a hosted float holds it. */
    public void focusSession(TerminalSession session) {
        Window hosted = hostedFloatOf(session);
        if (hosted != null) focusHomeFloat(hosted, TerminalFocus.Cause.TAP);
    }

    // --- Linux panes (#387) ---

    @Nullable
    private Window windowHolding(@NonNull Leaf leaf) {
        for (Window w : mWindows) if (allLeavesOf(w).contains(leaf)) return w;
        return null;
    }

    // --- Pane operations (act on the active window) ---

    /** Whether the pane showing {@code session} floats above its window's tiled tree. */
    public boolean isFloating(@Nullable TerminalSession session) {
        Window window = windowOf(session);
        if (window == null) return false;
        for (Leaf leaf : window.floating) if (leaf.session == session) return true;
        return false;
    }

    /** A window's retained layout, or null while it is managed by hand. */
    @Nullable
    public String layoutPolicyOf(@Nullable Window window) {
        return window == null ? null : window.layoutPolicy;
    }

    /**
     * Where the pane showing {@code session} sits in its window, in cells: {left, top, columns,
     * rows}, relative to the window's pane area and measured in the cells of the window's first
     * sized pane. Derived from the tree (or a float's bounds), so it is answered for windows off
     * screen too and neighbours agree on the divider between them. Null when the pane is in no
     * window or nothing in its window has been given a size yet.
     */
    @Nullable
    public int[] paneCellGeometry(@Nullable TerminalSession session) {
        Window window = windowOf(session);
        Leaf leaf = window == null ? null : findLeafInWindow(window, session);
        if (leaf == null) return null;
        float[] fraction = paneFraction(window, leaf);
        if (fraction == null) return null;
        int[] area = areaCells(window);
        return PanePlacementPolicy.cellGeometry(fraction, area[0], area[1]);
    }

    /** A leaf's bounds as fractions of its window's pane area (left, top, right, bottom). */
    @Nullable
    private float[] paneFraction(@NonNull Window window, @NonNull Leaf leaf) {
        if (window.floating.contains(leaf)) {
            RectF f = leaf.appliedFloatFrac != null ? leaf.appliedFloatFrac : leaf.floatFrac;
            return f == null ? null : new float[]{f.left, f.top, f.right, f.bottom};
        }
        return null;
    }

    /**
     * The window's pane area in cells, columns by rows: the host's size over the cell size of the
     * window's first pane whose terminal has one. {0, 0} until any has.
     */
    @NonNull
    private int[] areaCells(@NonNull Window window) {
        for (Leaf leaf : allLeavesOf(window)) {
            TerminalEmulator emulator = leaf.session == null ? null : leaf.session.getEmulator();
            if (emulator == null || emulator.getCellWidthPixels() <= 0
                || emulator.getCellHeightPixels() <= 0) continue;
            return new int[]{
                PanePlacementPolicy.cellsIn(mHostView.getWidth(), emulator.getCellWidthPixels()),
                PanePlacementPolicy.cellsIn(mHostView.getHeight(), emulator.getCellHeightPixels())};
        }
        return new int[]{0, 0};
    }

    /**
     * A pane's size in cells, columns by rows: its terminal's own when it has one, else what the
     * tree gives it of the window's area; {0, 0} when neither is known.
     */
    @NonNull
    private int[] paneCells(@NonNull Window window, @NonNull Leaf leaf) {
        TerminalEmulator emulator = leaf.session == null ? null : leaf.session.getEmulator();
        if (emulator != null && emulator.mColumns > 0 && emulator.mRows > 0) {
            return new int[]{emulator.mColumns, emulator.mRows};
        }
        float[] fraction = paneFraction(window, leaf);
        int[] area = areaCells(window);
        int[] geometry = fraction == null ? null
            : PanePlacementPolicy.cellGeometry(fraction, area[0], area[1]);
        return geometry == null ? new int[]{0, 0} : new int[]{geometry[2], geometry[3]};
    }

    /** The pane the last focus wobble looked at, and its window: a wobble needs a change. */

    /**
     * Tells the host the active pane may have changed, and plays the focus wobble on the newly
     * focused pane when focus moved between panes of one window that holds more than one.
     */
    private void activePaneChanged() {
        activePaneChanged(PaneFocusNotice.Kind.FULL);
    }

    /** The place in front when the active pane last changed, for {@link #snapTrailOnPlaceChange}. */
    @Nullable private Object mTrailPlace;

    /**
     * Every change of the pane in front passes through {@link #activePaneChanged}, so the rule that
     * a different place is a discontinuity (as a window switch is) lives
     * here: the trail snaps rather than streaking from the Workspace or Home page left to the one
     * arrived at, while a move between the panes of one place still flies.
     */
    private void snapTrailOnPlaceChange() {
        Object place = mHost.placeInFront();
        boolean changed = place != null && mTrailPlace != null && !place.equals(mTrailPlace);
        mTrailPlace = place;
        if (changed) mMotionOverlay.snapCursorTrailOnNextFrame();
    }

    /**
     * {@link #activePaneChanged()} told only as much as {@code notice} says changed: nothing for
     * a finger on the pane the host already shows, the chips alone for another pane of its window.
     */
    private void activePaneChanged(@NonNull PaneFocusNotice.Kind notice) {
        if (notice == PaneFocusNotice.Kind.NONE) return;
        snapTrailOnPlaceChange();
        refreshPaneDims();
        if (mLinuxPanes != null) mLinuxPanes.focused(0L);
        if (notice == PaneFocusNotice.Kind.PANE) mHost.onActivePaneMoved();
        else mHost.onActivePaneChanged();
    }

    /**
     * Dims every pane of the window on screen but its focused one when it holds more than one
     * ({@link PaneDimPolicy}); panes of other windows are off screen and stay undimmed. Snaps.
     */
    private void refreshPaneDims() {
        for (PaneContentFrame frame : mPaneFrames.values()) frame.setDimmed(false);
    }

    /**
     * Runs {@code r} after {@code delayMs} on the pane host's thread: for a pane held on screen
     * while its closing event plays. Returns false, posting nothing, when the host is not in a
     * window, so the caller runs it at once instead of leaving it queued until a re-attach.
     */
    public boolean postOnHost(@NonNull Runnable r, long delayMs) {
        if (!mHostView.isAttachedToWindow()) return false;
        return mHostView.postDelayed(r, delayMs);
    }

    /**
     * Plays {@code kind} on {@code session}'s pane, if it has one ({@link PaneContentFrame#screenEvent}).
     *
     * @return whether the event started
     */
    public boolean screenEvent(@Nullable TerminalSession session, @NonNull PaneScreenEvent.Kind kind) {
        PaneContentFrame frame = session == null ? null : mPaneFrames.get(session);
        return frame != null && frame.screenEvent(kind);
    }

    /** Drop a finished shell's pane. Returns one of FINISHED_*. */
    public int onSessionFinished(TerminalSession session) {
        Window owner = windowOf(session);
        if (owner == null) return FINISHED_UNKNOWN;
        // The widget stays where it is; only its shell is gone, and the widget says so.
        HostedOwner hostedOwner = owner.hostedOwner;
        removeWindow(owner);
        mHost.onHostedFloatEnded(hostedOwner);
        return FINISHED_PANE;
    }

    /** A window's user-given tab name, or null while its tab labels itself from its panes. */
    @Nullable
    public String windowName(@Nullable Window window) {
        return window == null ? null : window.name;
    }

    /**
     * Set or clear a window's tab name. An empty or blank name clears it, which puts the tab back on
     * the derived process/directory label rather than leaving it blank.
     */
    public void setWindowName(@Nullable Window window, @Nullable CharSequence name) {
        if (window == null) return;
        window.name = TerminalNamePolicy.normalizeWindow(name);
    }

    // --- Columns: consume and expel ---

    // --- Floating panes ---

    /**
     * Whether {@code leaf}'s titlebar has somewhere for Minimise to go: the scratchpad hides, as
     * its toggle does. A window's floating pane has nowhere.
     */
    private boolean hasMinimiseTarget(@NonNull Leaf leaf) {
        return isScratchpadLeaf(leaf);
    }

    // ------------------------------------------------------------------ Home floats

    /**
     * Where Home floats are drawn: a layer the host pins to the Home pages, so a float is carried
     * with its page and slides with Home across the seam. Floats opened before it existed are put
     * in it now.
     */
    /** Where a float's glass is worn and given back; the glass of the page the float is on. */
    public interface FloatGlass {
        /** The slab's live picture; null while another kind is granted. */
        @Nullable
        com.termux.app.chrome.LivePicture wear(@NonNull View slab, @Nullable Runnable redress);

        /** The slab gave its glass back. */
        void drop(@NonNull View slab);
    }

    public void setHomeFloatGlass(@Nullable FloatGlass glass) {
        mHomeFloatGlass = glass;
    }

    /** Where a window float's glass is worn and given back; the Terminal page's glass. */
    public void setWindowFloatGlass(@Nullable FloatGlass glass) {
        mWindowFloatGlass = glass;
    }

    /** The style a Home float is dressed with: Trmx's Windows look under Trmx, else the terminal's. */
    @Nullable
    private PaneSurfaceStyle homeFloatStyle() {
        return mSurfaceStyle == null ? null : mSurfaceStyle.forHomeFloat();
    }

    public void setHomeFloatLayer(@Nullable HomeFloatLayer layer) {
        if (mHomeFloatLayer == layer) return;
        if (mHomeFloatLayer != null) {
            mHomeFloatLayer.setListener(null);
        }
        mHomeFloatLayer = layer;
        if (layer == null) return;
        layer.setListener(new HomeFloatLayer.Listener() {
            @Override public void onHomePageShown(int page) {
                applyHomeFloatLift();
            }

            @Override public void onPressBesideFloats(float rawX, float rawY) {
                // A widget's terminal sits under the layer, in the grid: a tap on the focused
                // one is a tap on it, not beside it.
                if (pressIsOnFocusedHostedFloat(rawX, rawY)) return;
                releaseHomeFloatFocus(TerminalFocus.Cause.TAPPED_BESIDE);
                mHost.onTapBesideHomeFloats();
            }

            @Override public boolean floatYieldsSideways(@NonNull View child, float x, float y) {
                return false;
            }
        });
        // Fractions only become pixels against the live room: a turn or a resize re-lays them.
        layer.addOnLayoutChangeListener((v, l, t, r, b, ol, ot, or, ob) -> {
            if ((r - l) != (or - ol) || (b - t) != (ob - ot)) applyHomeFloatLift();
        });
        applyHomeFloatLift();
    }

    @Nullable
    public HomeFloatLayer homeFloatLayer() {
        return mHomeFloatLayer;
    }

    /** The Home float holding focus, or null while Home or a window has it. */
    @Nullable
    public Window focusedHomeFloat() {
        return focusedFloat();
    }

    /** The window the focus record names, or null. A hosted terminal is found by its owner. */
    @Nullable
    private Window focusedFloat() {
        TerminalFocus.Target target = mFocus.focused();
        if (target == null) return null;
        return hostedFloatFor(target.owner());
    }

    @NonNull
    private static TerminalFocus.Target targetOf(@NonNull Window w) {
        return TerminalFocus.Target.hosted(w.hostedOwner);
    }

    /**
     * The one reaction to a move of focus: the rims, the lift and the host follow, in the order
     * the writers used to run them.
     */
    private void onTerminalFocusChanged(@NonNull TerminalFocus.Change change) {
        TerminalFocus.Cause cause = change.cause;
        if (!change.isRelease()) {
            updateActiveBorders();
            focusActiveView();
            applyHomeFloatLift();
            activePaneChanged();
            return;
        }
        applyHomeFloatLift();
        updateActiveBorders();
        activePaneChanged();
        if (cause.tellsHost()) mHost.onTerminalFocusGivenUp(change);
    }

    /**
     * Gives {@code w} focus: raised over the other floats, its pane takes the keyboard. A hosted
     * float takes it only while its widget is on screen, and is raised over nothing.
     */
    public boolean focusHomeFloat(@NonNull Window w, @NonNull TerminalFocus.Cause cause) {
        if (!mHostedFloats.contains(w) || w.active == null) return false;
        if (!isHostedFloatInSlot(w)) return false;
        // A move of focus dresses the rims, lifts the float and tells the host
        // ({@link #onTerminalFocusChanged}); asking for what it already has only refreshes them.
        if (!mFocus.focus(targetOf(w), cause)) {
            updateActiveBorders();
            focusActiveView();
            applyHomeFloatLift();
        }
        return true;
    }

    /**
     * Home takes focus back from the focused Home float, if one has it, for {@code cause}: a press
     * beside the floats, the page turned away, the wall gone to the Terminal. What the keyboard
     * does with it is the cause's ({@link com.termux.app.terminal.inappkeyboard.KeyboardOwner#eventFor}).
     */
    public void releaseHomeFloatFocus(@NonNull TerminalFocus.Cause cause) {
        mFocus.release(cause);
    }

    /** Hears every move of terminal focus, after the pane controller has dressed it. */
    public void addFocusListener(@NonNull TerminalFocus.Listener listener) {
        mFocus.addListener(listener);
    }

    public void removeFocusListener(@NonNull TerminalFocus.Listener listener) {
        mFocus.removeListener(listener);
    }

    /**
     * What covers the float layer, in screen pixels: the bottom of the status bar (or of the
     * system bar) above it, the top of the dock below it with the keyboard down, and the top of the
     * keyboard, with the dock riding on it, while it is up (-1 while it is down). Floats are laid
     * out between the first two. While the keyboard is up every float on the page that reaches
     * below its top takes its shape above it ({@link HomeFloatPolicy#keyboardRoom}).
     */
    public void setHomeFloatObstructions(int roomTopOnScreenPx, int dockTopOnScreenPx,
                                         int keyboardTopOnScreenPx) {
        setHomeFloatObstructions(roomTopOnScreenPx, dockTopOnScreenPx, keyboardTopOnScreenPx,
            mHomeFloatMarginPx);
    }

    /**
     * The same, with Home's Margin in px ({@code marginPx}): the air the room keeps inside the
     * layer's sides, below the status bar and above the dock ({@link HomeFloatPolicy#room}). A
     * float's shape is fractions of the room, so a new Margin re-lays every float at once.
     */
    public void setHomeFloatObstructions(int roomTopOnScreenPx, int dockTopOnScreenPx,
                                         int keyboardTopOnScreenPx, int marginPx) {
        int margin = Math.max(0, marginPx);
        boolean roomMoved = roomTopOnScreenPx != mHomeRoomTopOnScreenPx
            || dockTopOnScreenPx != mHomeDockTopOnScreenPx || margin != mHomeFloatMarginPx;
        boolean keyboardMoved = keyboardTopOnScreenPx != mHomeKeyboardTopOnScreenPx;
        mHomeRoomTopOnScreenPx = roomTopOnScreenPx;
        mHomeDockTopOnScreenPx = dockTopOnScreenPx;
        mHomeKeyboardTopOnScreenPx = keyboardTopOnScreenPx;
        mHomeFloatMarginPx = margin;
        if (roomMoved || keyboardMoved) applyHomeFloatLift();
    }

    /**
     * The lower edge of what covers the layer's top (the status bar), in the layer's pixels, before
     * Home's Margin; zero where nothing does.
     */
    private int homeFloatEdgeTopPx() {
        HomeFloatLayer layer = mHomeFloatLayer;
        if (layer == null || mHomeRoomTopOnScreenPx == Integer.MIN_VALUE) return 0;
        int[] onScreen = new int[2];
        layer.getLocationOnScreen(onScreen);
        return mHomeRoomTopOnScreenPx - onScreen[1];
    }

    /** The room Home floats are laid out in, in the float layer's pixels. */
    @NonNull
    private Rect homeFloatRoom() {
        HomeFloatLayer layer = mHomeFloatLayer;
        if (layer == null) return new Rect();
        int[] onScreen = new int[2];
        layer.getLocationOnScreen(onScreen);
        int height = layer.getHeight();
        int top = homeFloatEdgeTopPx();
        int bottom = mHomeDockTopOnScreenPx == Integer.MAX_VALUE ? 0
            : onScreen[1] + height - mHomeDockTopOnScreenPx;
        return HomeFloatPolicy.room(layer.getWidth(), height, top, bottom, mHomeFloatMarginPx);
    }

    /**
     * Meets the keyboard with every Home float on the page: one reaching below the keyboard's top
     * keeps its top and ends at the keyboard, or rises to stand on it when too little would be
     * left, and takes its own shape back when the keyboard closes
     * (its room, then its own shape). Terminal widgets are lifted by their cursor row.
     */
    private void applyHomeFloatLift() {
        for (Window w : mHostedFloats) {
            HostedFloatContainer container = mHostedContainers.get(w);
            if (container != null) container.applyLift(mFocus.isFocused(targetOf(w)));
        }
    }

    // ------------------------------------------------------------------ hosted Home floats

    /**
     * Opens the terminal {@code owner} hosts, around {@code shell}: a window of its own whose one
     * pane is drawn in the owner's frame ({@link #attachHostedFloat}), never in the float layer.
     * It has no titlebar, no chip and no page of its own, and is neither focused nor shown until
     * its owner attaches it. The owner's existing float when it already has one.
     */
    @NonNull
    public Window openHostedFloat(@NonNull TerminalSession shell, @NonNull HostedOwner owner) {
        Window existing = hostedFloatFor(owner);
        if (existing != null) return existing;
        Leaf leaf = new Leaf(shell);
        Window w = new Window(leaf, owner);
        w.floating.add(leaf);
        mWindows.add(w);
        mHostedFloats.add(w);
        return w;
    }

    /** The terminal {@code owner} hosts, or null. */
    @Nullable
    public Window hostedFloatFor(@NonNull HostedOwner owner) {
        for (Window w : mHostedFloats) if (owner.equals(w.hostedOwner)) return w;
        return null;
    }

    /** The hosted float showing {@code session}, or null. */
    @Nullable
    public Window hostedFloatOf(@Nullable TerminalSession session) {
        if (session == null) return null;
        for (Window w : mHostedFloats)
            if (w.active != null && w.active.session == session) return w;
        return null;
    }

    /** Every hosted float, in the order they were opened. */
    @NonNull
    public List<Window> hostedFloats() {
        return new ArrayList<>(mHostedFloats);
    }

    /**
     * Draws {@code w}'s pane in {@code slot}, filling it: the widget came on screen, or was built
     * again at a new size. Moved there from any slot it was in before, and drawn once, since
     * output that came while it was off screen was not. A pane already standing there is drawn
     * again only when it missed output: a Workspace attaches its panes at every pass, four of them
     * in one slide, and each drew the text and the screen effect whole.
     */
    public void attachHostedFloat(@NonNull Window w, @NonNull HostedFloatSlot slot) {
        if (!mHostedFloats.contains(w) || w.active == null) return;
        HostedFloatContainer container = mHostedContainers.get(w);
        if (container == null) {
            container = new HostedFloatContainer(w);
            mHostedContainers.put(w, container);
        }
        boolean moves = container.slot() != slot || !container.isInSlot();
        container.enter(slot);
        // Drawn outside the pane host: the motion overlay has to stand over it, and doRender, which
        // attaches it for the panes of this host, is never entered for a hosted pane.
        placeMotionOverlay();
        TerminalView view = mPaneViews.get(w.active.session);
        if (view != null && (moves || view.isScreenMissed())) view.onScreenUpdated();
        if (moves && view != null && mFocus.isFocused(targetOf(w))) keepKeysOf(view);
    }

    /**
     * The focused pane's view changed frames (floated, tiled again). Android took the keys from it
     * as it left and gave them to the next view it found, a pane out of sight, while the focus never
     * moved: they come back, unless a text field or a display holds them.
     */
    private void keepKeysOf(@NonNull TerminalView view) {
        // Out of the window it cannot be seen who holds them, and it would take them as it came in.
        if (!view.isAttachedToWindow()) return;
        View holder = view.getRootView().findFocus();
        if (holder != null && !(holder instanceof TerminalView)
            && (holder.onCheckIsTextEditor() || holder instanceof android.view.SurfaceView)) return;
        if (mHost.shouldTerminalTakeFocus()) PaneKeys.handTo(view, true);
    }

    /**
     * {@code slot} left the screen (its page turned away, the widget built again, the widget
     * gone): the pane leaves it, focus goes back to Home if the pane had it, and the shell keeps
     * running. Nothing when the pane has already moved to another slot.
     */
    public void detachHostedFloat(@NonNull Window w, @NonNull HostedFloatSlot slot) {
        HostedFloatContainer container = mHostedContainers.get(w);
        if (container == null || container.slot() != slot) return;
        if (mFocus.isFocused(targetOf(w))) mFocus.release(TerminalFocus.Cause.LEFT_SLOT);
        container.leaveSlot();
    }

    /** Whether {@code w}'s pane is in its widget now. */
    public boolean isHostedFloatInSlot(@NonNull Window w) {
        HostedFloatContainer container = mHostedContainers.get(w);
        return container != null && container.isInSlot();
    }

    /** Whether a press at this screen point lands on the focused hosted float's widget. */
    private boolean pressIsOnFocusedHostedFloat(float rawX, float rawY) {
        Window focused = focusedFloat();
        HostedFloatContainer container = focused == null ? null : mHostedContainers.get(focused);
        HostedFloatSlot slot = container == null ? null : container.slot();
        if (slot == null || !container.isInSlot()) return false;
        View widget = slot.liftTarget();
        int[] at = new int[2];
        widget.getLocationOnScreen(at);
        return rawX >= at[0] && rawX < at[0] + widget.getWidth()
            && rawY >= at[1] && rawY < at[1] + widget.getHeight();
    }

    /**
     * A hosted float's pane, as its widget holds it: the pane frame on the terminal's own ground,
     * so the ink reads as it does in the Terminal whatever the widget's card is. While the
     * focused float's cursor row is under the keyboard the widget is lifted over it.
     */
    private final class HostedFloatContainer extends FrameLayout {
        private final Window mWindow;
        @Nullable private HostedFloatSlot mSlot;
        /** The view this float last lifted over the keyboard, put back before any other is. */
        @Nullable private View mLifted;

        HostedFloatContainer(@NonNull Window window) {
            super(mHostView.getContext());
            mWindow = window;
            addView(paneFrameFor(window.active.session), new LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        }

        @Nullable HostedFloatSlot slot() {
            return mSlot;
        }

        boolean isInSlot() {
            return mSlot != null && getParent() == mSlot.paneFrame();
        }

        void enter(@NonNull HostedFloatSlot slot) {
            if (mSlot != null && mSlot != slot) leaveSlot();
            mSlot = slot;
            FrameLayout target = slot.paneFrame();
            if (getParent() != target) {
                if (getParent() instanceof ViewGroup) ((ViewGroup) getParent()).removeView(this);
                // The slot it left may have had a titlebar; the new one's layout squares its own.
                PaneContentFrame.squareEdgesOf(this, false, false);
                target.addView(this, new FrameLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
            }
            dress(slot);
        }

        /** The widget's corner is the pane's: the text keeps clear of it, and no rim is drawn. */
        private void dress(@NonNull HostedFloatSlot slot) {
            TerminalSession session = mWindow.active == null ? null : mWindow.active.session;
            PaneContentFrame frame = session == null ? null : mPaneFrames.get(session);
            if (frame != null) {
                frame.setPaneShape(slot.cornerRadiusPx(), false);
                frame.setBareRoom(slot.bareRoom());
                frame.setTiled(slot.tiled());
                frame.setRimStrokePx(0f);
                PaneRim rim = mBorderStates.remove(session);
                if (rim != null) rim.clear(frame);
                PaneRetroStyle own = slot.ownScreenEffect();
                frame.setRetroStyle(own != null ? own : PaneRetroStyle.fromId(mRetroEffectId));
                frame.setGlassListener((bend, rect, tint, groundTint) -> {
                    tellSlotCurve(slot, frame, bend, rect);
                    setTint(slot, tint, groundTint);
                });
            }
            // A bare Workspace pane reaches under the top bar: its grid starts below it.
            TerminalView view = session == null ? null : mPaneViews.get(session);
            if (view != null) {
                view.setTextTopInsetPx(slot.textTopInsetPx());
                view.setTextBottomInsetPx(slot.textBottomInsetPx());
                view.setHistoryBand(slot.historyBand());
            }
            TerminalEmulator emulator = session == null ? null : session.getEmulator();
            int background = emulator != null
                ? emulator.mColors.mCurrentColors[com.termux.terminal.TextStyle.COLOR_INDEX_BACKGROUND]
                : com.termux.terminal.TerminalColors.COLOR_SCHEME
                    .mDefaultColors[com.termux.terminal.TextStyle.COLOR_INDEX_BACKGROUND];
            int foreground = emulator != null
                ? emulator.mColors.mCurrentColors[com.termux.terminal.TextStyle.COLOR_INDEX_FOREGROUND]
                : com.termux.terminal.TerminalColors.COLOR_SCHEME
                    .mDefaultColors[com.termux.terminal.TextStyle.COLOR_INDEX_FOREGROUND];
            int worn = HomeFloatPolicy.hostedGround(slot.groundColour(background),
                slot.groundAlpha(background, foreground));
            setBackgroundColor(worn);
            slot.woreGround(worn);
        }

        @NonNull private final float[] mCurveInSlot = new float[4];

        /** The slot's glass takes the picture's bend, over its rect moved into the slot's own px. */
        private void tellSlotCurve(@NonNull HostedFloatSlot slot, @NonNull PaneContentFrame frame,
                                   float bend, @NonNull float[] rect) {
            float x = 0f;
            float y = 0f;
            View stop = slot.paneFrame();
            for (View v = frame; v != stop; v = (View) v.getParent()) {
                x += v.getLeft();
                y += v.getTop();
                if (!(v.getParent() instanceof View)) return;
            }
            for (int i = 0; i < 4; i++) mCurveInSlot[i] = rect[i] + ((i & 1) == 0 ? x : y);
            slot.curved(bend, mCurveInSlot);
        }

        private int mTint = 0xFFFFFFFF;
        private int mGroundTint = 0xFFFFFFFF;

        /** The ground under the picture, here ({@code tint}) and round it, takes the phosphor's colour. */
        private void setTint(@NonNull HostedFloatSlot slot, int tint, int groundTint) {
            if (groundTint != mGroundTint) {
                mGroundTint = groundTint;
                slot.tinted(groundTint);
            }
            if (tint == mTint) return;
            mTint = tint;
            invalidate();
        }

        @Override
        protected void dispatchDraw(@NonNull android.graphics.Canvas canvas) {
            // Over the slot's glass and this ground, under the picture, which has its own.
            if (mTint != 0xFFFFFFFF) canvas.drawColor(mTint, android.graphics.PorterDuff.Mode.MULTIPLY);
            super.dispatchDraw(canvas);
        }

        void leaveSlot() {
            putLiftBack();
            PaneContentFrame worn = mWindow.active == null ? null : mPaneFrames.get(mWindow.active.session);
            if (worn != null) worn.setGlassListener(null);
            if (mSlot != null) {
                mSlot.curved(0f, mCurveInSlot);
                setTint(mSlot, 0xFFFFFFFF, 0xFFFFFFFF);
            }
            // The band under a Workspace's top bar was the slot's: the view leaves it behind.
            TerminalSession session = mWindow.active == null ? null : mWindow.active.session;
            TerminalView view = session == null ? null : mPaneViews.get(session);
            if (view != null) {
                view.setTextTopInsetPx(0);
                view.setTextBottomInsetPx(0);
                view.setHistoryBand(false, false);
            }
            if (getParent() instanceof ViewGroup) ((ViewGroup) getParent()).removeView(this);
            mSlot = null;
        }

        /** Lifts the widget so the focused float's cursor row clears the keyboard, or puts it back. */
        void applyLift(boolean focused) {
            View target = mSlot != null && isInSlot() ? mSlot.liftTarget() : null;
            if (mLifted != null && mLifted != target) putLiftBack();
            if (target == null) return;
            int lift = focused ? liftPx(target) : 0;
            if (lift == 0) {
                // Only a lift of this float's own is undone: the grid moves its cells too.
                if (mLifted == target) putLiftBack();
                return;
            }
            if (target.getTranslationY() != -lift) target.setTranslationY(-lift);
            mLifted = target;
        }

        private void putLiftBack() {
            if (mLifted == null) return;
            mLifted.setTranslationY(0f);
            mLifted = null;
        }

        /**
         * How far the widget rises: what the cursor row's bottom past the keyboard's top asks, but
         * never above the room's top nor the top of the grid that clips it. In screen pixels, read
         * where all of it is laid out: without the lift already applied, and without the slide that
         * is carrying its page, whose end is where it meets the keyboard.
         */
        private int liftPx(@NonNull View target) {
            if (mHomeKeyboardTopOnScreenPx < 0 || mWindow.active == null || !target.isShown())
                return 0;
            TerminalView view = mPaneViews.get(mWindow.active.session);
            TerminalEmulator emulator = view == null ? null : view.mEmulator;
            if (emulator == null || emulator.mRows <= 0) return 0;
            int row = Math.max(0, Math.min(emulator.mRows - 1, emulator.getCursorRow()));
            float rowBottom = view.getRowTopPixels(row) + view.getTerminalCellHeightPixels();
            int[] at = new int[2];
            int[] root = new int[2];
            com.termux.app.chrome.GlassAnchor.layoutOriginOnScreen(view, at, root);
            int cursorBottom = Math.round(at[1] + rowBottom);
            com.termux.app.chrome.GlassAnchor.layoutOriginOnScreen(target, at, root);
            int widgetTop = at[1];
            int ceiling = mHomeRoomTopOnScreenPx == Integer.MIN_VALUE ? 0
                : mHomeRoomTopOnScreenPx + mHomeFloatMarginPx;
            if (target.getParent() instanceof View) {
                View parent = (View) target.getParent();
                com.termux.app.chrome.GlassAnchor.layoutOriginOnScreen(parent, at, root);
                ceiling = Math.max(ceiling, at[1] + parent.getPaddingTop());
            }
            return HomeFloatPolicy.hostedLiftPx(true, cursorBottom, mHomeKeyboardTopOnScreenPx,
                widgetTop, ceiling);
        }
    }

    // ------------------------------------------------------------------ scratchpad

    /** Session name that marks the scratchpad shell; it survives hides and activity restarts. */
    public static final String SCRATCHPAD_SESSION_NAME = "scratch";

    /**
     * What the scratchpad shell was called before the name was shortened to fit
     * {@link TerminalNamePolicy#SESSION_MAX_CODE_POINTS}. Existing shells keep this name for the life of
     * the process, so every recognition path has to accept both spellings.
     */
    public static final String LEGACY_SCRATCHPAD_SESSION_NAME = "scratchpad";

    /** True for either spelling of the scratchpad shell's name. */
    public static boolean isScratchpadShellName(@Nullable String sessionName) {
        return SCRATCHPAD_SESSION_NAME.equals(sessionName)
            || LEGACY_SCRATCHPAD_SESSION_NAME.equals(sessionName);
    }

    /** True when {@code leaf} hosts the dedicated scratchpad shell. */
    private static boolean isScratchpadLeaf(@NonNull Leaf leaf) {
        return leaf.session != null && isScratchpadShellName(leaf.session.mSessionName);
    }

    /**
     * Reduce-motion check. {@link ValueAnimator#areAnimatorsEnabled()} is the framework's own
     * cached read of the same setting; the previous {@code Settings.Global} lookup hit the content
     * resolver on every focus change, which is every tap on a pane.
     */
    private boolean arePaneAnimationsEnabled() {
        return PaneRim.animationsEnabled();
    }

    // --- Movement: niri's render-offset model, as FLIP ---

    // --- Pane appearance / disappearance / cursor travel ---

    /**
     * Neutralise a frame's animated state. Frames are cached per session and re-attached by later
     * renders, so an interrupted entry would otherwise hand back a permanently dimmed pane; this
     * runs where frames are handed out, not only when an animation completes on its own.
     */
    private static void resetFrameTransform(@NonNull View frame) {
        frame.animate().cancel();
        frame.setAlpha(1f);
        frame.setScaleX(1f);
        frame.setScaleY(1f);
        frame.setTranslationX(0f);
        frame.setTranslationY(0f);
        frame.setTranslationZ(0f);
    }

    /**
     * Only the focused pane paints a cursor.
     *
     * <p>{@code TerminalEmulator.shouldCursorBeVisible} has no focus term, so without this every
     * visible pane carries its own lit block and nothing on screen says which one the keyboard is
     * talking to. Suppression is per view, so two panes showing the same session still resolve
     * independently.
     */
    private void applyCursorOwnership() {
        applyCursorOwnership(getActiveSession());
    }

    /** As {@link #applyCursorOwnership()}, against an explicit session rather than the read of it. */
    private void applyCursorOwnership(@Nullable TerminalSession active) {
        for (Map.Entry<TerminalSession, TerminalView> entry : mPaneViews.entrySet()) {
            TerminalView view = entry.getValue();
            if (view == null) continue;
            view.setCursorSuppressed(entry.getKey() != active);
        }
    }

    /**
     * Whether this view may take part in an animation at all: attached, on screen, and measured.
     *
     * <p>The size test alone is the trap — a detached pane keeps its last measured width and
     * height, so it passes, while {@code getLocationOnScreen} returns {@code 0,0} and every rect
     * derived from it lands at the top-left corner of the screen. Maximized and stack layouts keep
     * every unfocused pane detached, so that was not a corner case.
     */
    private boolean canAnimateView(@Nullable View view) {
        return view != null && PaneMotionMath.canAnimate(view.isAttachedToWindow(), view.isShown(),
            view.getWidth(), view.getHeight());
    }

    private int cursorColorOf(@Nullable TerminalView view) {
        TerminalEmulator emulator = view == null ? null : view.mEmulator;
        if (emulator != null) {
            int color = emulator.mColors.mCurrentColors[TextStyle.COLOR_INDEX_CURSOR];
            if (android.graphics.Color.alpha(color) > 0) return color;
        }
        return MaterialColors.getColor(mHostView.getContext(),
            androidx.appcompat.R.attr.colorPrimary,
            ContextCompat.getColor(mHostView.getContext(), R.color.termux_primary));
    }

    /**
     * Per-pane glass physics. Each pane frame gets its own spring rig, so touching one slab tips
     * that slab — frost, text and rim together, since the transform sits on their common frame —
     * and the others stay put. One shared rig would tilt the whole split as a sheet, which is the
     * reading the separate slabs exist to break.
     *
     * <p>Tuned far gentler than the dock's: a pane is tall, and the dock's 3° on this surface reads
     * as the screen keeling over.
     */
    private static final float PANE_TILT_DEG = 1.1f;
    // The slide has to stay inside the pane gap: at the dock's 2dp a pressed slab crossed the
    // default 1dp gap and rode over its neighbour's rim, which read as a detached border.
    private static final float PANE_SHIFT_DP = 0.5f;
    private static final float PANE_PRESS_DIP = 0.006f;
    /**
     * How far the press dip may pull a pane's edge in, whatever the pane's size. A pane is most of
     * the screen, so the dock's proportional dip moved each edge more than a dozen pixels here: the
     * slab shrank away from the terminal's own edge and its lit rim went with it, which read as the
     * border detaching from the terminal rather than as the terminal being pressed.
     */
    private static final float PANE_DIP_TRAVEL_DP = 1f;
    /**
     * Room a pressed pane needs outside its own bounds: the plank's slide plus the perspective
     * growth of whichever edge tilts toward the finger.
     *
     * <p>The pane host clips its children to keep a dragged float inside the terminal, and its
     * bounds are the pane area — margin and frame inset already taken off. So the very travel this
     * gesture is made of was being clipped away: the pressed slab, and with it the lit rim that is
     * the pane's edge, was cut off abruptly along the margin the moment it moved. The clip needs
     * this much slack to contain a float and still let a press happen.
     */
    public static final float PANE_PRESS_SLACK_DP = 4f;

    private final Map<FrameLayout, DockPlankController> mPanePlanks = new HashMap<>();
    @NonNull private final android.graphics.Rect mPaneInSight = new android.graphics.Rect();
    @Nullable private DockPlankController mPressedPlank;
    private float mPlankLeft;
    private float mPlankTop;
    private float mPlankWidth;
    private float mPlankHeight;
    /**
     * The slab under the finger (living glass), held from down to up, cancel, or the finger
     * setting off on a drag, so it follows its press rig's tilt both ways; null when none is.
     */
    @Nullable private PaneGlassBackdropView mPressedGlass;
    /** Where the finger came down on the pressed pane, raw px, and how far it may wander. */
    private float mPressDownX, mPressDownY, mPressSlop;

    /**
     * Feed one touch to whichever pane it landed on. Observes only — the event is never consumed,
     * so terminal scrolling, selection and the float drags all still see it.
     */
    public void dispatchPaneGlassTouch(@NonNull MotionEvent ev, boolean reducedMotion) {
        if (!paneGlassActive()) {
            releasePressedPlank();
            return;
        }
        switch (ev.getActionMasked()) {
            case MotionEvent.ACTION_DOWN: {
                releasePressedPlank();
                FrameLayout frame = paneFrameAt(ev.getRawX(), ev.getRawY());
                if (frame == null) return;
                DockPlankController plank = mPanePlanks.get(frame);
                if (plank == null) {
                    plank = new DockPlankController(frame, null, null,
                        PANE_TILT_DEG, PANE_SHIFT_DP, PANE_PRESS_DIP);
                    plank.setHingeMode(false);
                    plank.setMotionEnabled(true);
                    plank.setMaxDipTravelDp(PANE_DIP_TRAVEL_DP);
                    mPanePlanks.put(frame, plank);
                }
                plank.setReducedMotion(reducedMotion);
                plank.setEnabled(true);
                mPressedPlank = plank;
                plank.onPointerDown((ev.getRawX() - mPlankLeft) / mPlankWidth,
                    (ev.getRawY() - mPlankTop) / mPlankHeight);
                mPressDownX = ev.getRawX();
                mPressDownY = ev.getRawY();
                mPressSlop = ViewConfiguration.get(frame.getContext()).getScaledTouchSlop();
                // Living glass: the slab follows the rig's tilt until the finger lifts or sets
                // off. It does not dent: a rigid slab does not deform under a finger.
                View glass = frame.findViewById(R.id.terminal_pane_glass);
                if (glass instanceof PaneGlassBackdropView && glass.getVisibility() == View.VISIBLE) {
                    PaneGlassBackdropView slab = (PaneGlassBackdropView) glass;
                    slab.pressGlass();
                    mPressedGlass = slab;
                }
                break;
            }
            case MotionEvent.ACTION_MOVE:
                // The rig keeps the lean it took where the finger landed: re-aimed at every move,
                // a resting finger's tremor tipped the pane, and its text with it, a pixel or
                // three each way, which read as the terminal shaking under the finger. A finger
                // that sets off is a scroll, a swipe or a border drag, not a press, so the pane
                // lets go and the text it carries moves only as the scroll moves it. Those
                // gestures are claimed below the window, where no cancel reaches this feed.
                if (mPressedPlank != null && Math.hypot(ev.getRawX() - mPressDownX,
                        ev.getRawY() - mPressDownY) > mPressSlop) {
                    releasePressedPlank();
                }
                break;
            case MotionEvent.ACTION_UP:
            case MotionEvent.ACTION_CANCEL:
                releasePressedPlank();
                break;
            default:
                break;
        }
    }

    /** Let go of whatever slab is pressed, for a gesture another surface has taken over. */
    public void cancelPaneGlassTouch() {
        releasePressedPlank();
    }

    private void releasePressedPlank() {
        releasePressedGlass();
        if (mPressedPlank == null) return;
        mPressedPlank.onPointerUp();
        mPressedPlank = null;
    }

    /** Let the pressed slab go, if one is pressed. */
    private void releasePressedGlass() {
        PaneGlassBackdropView glass = mPressedGlass;
        if (glass == null) return;
        mPressedGlass = null;
        glass.releaseGlass();
    }

    /**
     * The visible pane frame under a screen point. Later frames win, which puts the topmost float
     * ahead of the tiled pane it covers — the same z-order the touch itself follows.
     */
    @Nullable
    private FrameLayout paneFrameAt(float rawX, float rawY) {
        FrameLayout hit = null;
        int[] location = new int[2];
        for (FrameLayout frame : mPaneFrames.values()) {
            // The places above and below the one in front stand laid out past its edges, under the
            // Dock and the keyboard: a pane there is not under the finger.
            if (!frame.isShown() || frame.getWindowToken() == null
                || frame.getWidth() <= 0 || frame.getHeight() <= 0
                || !frame.getGlobalVisibleRect(mPaneInSight)) continue;
            frame.getLocationOnScreen(location);
            if (rawX < location[0] || rawX > location[0] + frame.getWidth()
                || rawY < location[1] || rawY > location[1] + frame.getHeight()) continue;
            hit = frame;
            mPlankLeft = location[0];
            mPlankTop = location[1];
            mPlankWidth = frame.getWidth();
            mPlankHeight = frame.getHeight();
        }
        return hit;
    }

    /** Drop the rig of a pane that is going away, and neutralise a slab left mid-tilt. */
    private void releasePanePlank(@Nullable FrameLayout frame) {
        if (frame == null) return;
        if (mPressedGlass != null && frame.findViewById(R.id.terminal_pane_glass) == mPressedGlass)
            releasePressedGlass();
        DockPlankController plank = mPanePlanks.remove(frame);
        if (plank == null) return;
        if (mPressedPlank == plank) mPressedPlank = null;
        plank.setEnabled(false);
        plank.reset();
    }

    /**
     * Attach the activity's glass supplier. Panes are re-dressed immediately, so a slider drag in
     * the surface editor lands on every pane without rebuilding the tree.
     */
    public void setSurfaceStyle(@Nullable PaneSurfaceStyle style) {
        mSurfaceStyle = style;
        applyPaneGlass();
    }

    /** The configured gap between tiled panes, in dp. */
    private int paneGapDp() {
        return PaneGlass.gapDp(mSurfaceStyle, DIVIDER_DP);
    }

    /**
     * The radius every pane in this window wears: the terminal's own corner radius, glass or not,
     * floating or docked, alone or split (see {@link PaneCornerRadius}). One number, so the slab,
     * the frame's clip, the rim, the drag glow and the corner tab cannot round differently.
     */
    private float paneRadiusPx() {
        return paneRadiusPx(mSurfaceStyle);
    }

    private float paneRadiusPx(@Nullable PaneSurfaceStyle style) {
        float density = mHostView.getResources().getDisplayMetrics().density;
        if (style == null)
            return PaneGlass.radiusPx(null, density);
        return PaneCornerRadius.radiusPx(style.paneCornerRadiusDp(),
            style.paneGlassCornerRadiusPx(), density);
    }

    private boolean paneGlassActive() {
        return PaneGlass.isActive(mSurfaceStyle);
    }

    /** What the last {@link #applyPaneGlass()} shaped the panes for; a repeat re-shapes nothing. */
    private boolean mDressedGlassActive;
    private float mDressedGlassRadiusPx = Float.NaN;
    private int mDressedGlassPaneCount = -1;
    private boolean mDressedOpeningLine;

    /**
     * The frames of {@code keys} in their order, skipping keys with none: the departure card
     * pictures only the window leaving, not the panes of other windows or detached ones.
     */
    static <K, V> List<V> framesOf(@NonNull List<K> keys, @NonNull Map<K, V> lookup) {
        List<V> out = new ArrayList<>(keys.size());
        for (K key : keys) {
            V frame = lookup.get(key);
            if (frame != null) out.add(frame);
        }
        return out;
    }

    public void applyPaneGlass() {
        float radiusPx = paneRadiusPx();
        boolean active = paneGlassActive();
        // NaN and -1: the first pass always shapes the panes, whatever the style turns out to be.
        for (Map.Entry<TerminalSession, PaneContentFrame> entry : mPaneFrames.entrySet()) {
            PaneContentFrame frame = entry.getValue();
            PaneGlassBackdropView backdrop = frame.findViewById(R.id.terminal_pane_glass);
            if (backdrop == null) continue;
            // A widget's terminal stands on its widget's card, glass or not: the widget is its
            // frame and wears the widget's own Glass switch.
            if (hostedFloatOf(entry.getKey()) != null) {
                if (backdrop.getVisibility() != View.GONE) backdrop.setVisibility(View.GONE);
                continue;
            }
            if (!PaneGlass.apply(mSurfaceStyle, frame, backdrop, radiusPx, true))
                releasePanePlank(frame);
        }
        // The clip that keeps the terminal's rectangular cell backgrounds from poking past the
        // slab's corners is part of the pane's shape, which updateActiveBorders owns for every
        // pane, glass or not — it runs on every render, and this does not.
        //
        // Only when the shape moved, though: this pass runs twice a frame behind every chrome
        // apply, and a new wallpaper frame (the usual reason it runs) re-paints the slabs without
        // moving one corner. Everything else that pass reads — focus, the float set, a maximized
        // pane — reaches it from render() and the focus paths, which call it themselves.
        // A Style flip at the same Corners moves no corner but changes which line the panes wear.
        boolean openingLine = mSurfaceStyle != null && mSurfaceStyle.paneOpeningLine();
        boolean shapeMoved = active != mDressedGlassActive || radiusPx != mDressedGlassRadiusPx
            || mPaneFrames.size() != mDressedGlassPaneCount
            || openingLine != mDressedOpeningLine;
        mDressedOpeningLine = openingLine;
        mDressedGlassActive = active;
        mDressedGlassRadiusPx = radiusPx;
        mDressedGlassPaneCount = mPaneFrames.size();
        if (shapeMoved) updateActiveBorders();
    }

    private FrameLayout paneFrameFor(TerminalSession session) {
        PaneContentFrame frame = mPaneFrames.get(session);
        if (frame == null) {
            frame = (PaneContentFrame) mInflater.inflate(R.layout.view_terminal_pane, mHostView, false);
            TerminalView view = frame.findViewById(R.id.terminal_view);
            if (mHostSurfaceResizeDepth > 0) view.setTerminalSizeUpdatesPaused(true);
            // A pane beside this one already measured these fonts at this size; start from it.
            view.adoptFontFrom(anyFontInitializedPaneView());
            mHost.configurePaneView(view);
            frame.setRetroStyle(PaneRetroStyle.fromId(mRetroEffectId));
            view.setOnTouchListener((v, ev) -> {
                if (ev.getActionMasked() == MotionEvent.ACTION_DOWN) {
                    TerminalSession s = ((TerminalView) v).getCurrentSession();
                    if (s != null) focusSession(s);
                }
                return false;
            });
            view.attachSession(session);
            view.setCursorTrailListener(mCursorTrailListener);
            mHost.configureAttachedPaneView(view, session, pinnedFontSizeOf(session));
            mPaneFrames.put(session, frame);
            mPaneViews.put(session, view);
            PaneGlassBackdropView glass = frame.findViewById(R.id.terminal_pane_glass);
            if (glass != null) mPaneGlassViews.put(session, glass);
            (view).setTouchMouseMode(mTouchMouseMode);
            PaneGlass.followLayout(glass);
            applyPaneGlass();
        } else {
            // A cached frame may still carry a half-finished entry animation's alpha/scale.
            resetFrameTransform(frame);
            if (frame.getParent() instanceof ViewGroup)
                ((ViewGroup) frame.getParent()).removeView(frame);
        }
        refreshAttachedPaneView(session);
        return frame;
    }

    /** Any live pane view whose fonts are set, to seed a new pane's renderer from; null if none. */
    @Nullable
    private TerminalView anyFontInitializedPaneView() {
        for (TerminalView candidate : mPaneViews.values()) {
            if (candidate != null && candidate.isFontInitialized()) return candidate;
        }
        return null;
    }

    /**
     * The per-render re-stamp of a pane's view: the host's defaults, with the pane's own zoom in
     * place of the default size, so re-showing a window (or any re-render) can't fold every pane
     * back to the app-wide size. One size, not the default then the zoom: stamping both resized
     * the shell twice on every render (78x38 -> 53x25 -> 78x38 within one message).
     */
    private void refreshAttachedPaneView(TerminalSession session) {
        TerminalView attachedView = mPaneViews.get(session);
        if (attachedView == null) return;
        mHost.configureAttachedPaneView(attachedView, session, pinnedFontSizeOf(session));
    }

    /** Re-stamps every attached pane, so panes that follow the default pick up a changed one. */
    public void refreshAttachedPaneFontSizes() {
        for (TerminalSession session : new java.util.ArrayList<>(mPaneViews.keySet()))
            refreshAttachedPaneView(session);
    }

    /** The pane's pinned font size, or 0 while it follows the app-wide default. */
    private int pinnedFontSizeOf(TerminalSession session) {
        Window owner = windowOf(session);
        Leaf leaf = owner == null ? null : findLeafInWindow(owner, session);
        return leaf != null && leaf.fontSize > 0 ? leaf.fontSize : 0;
    }

    /**
     * The pane a pinch sizes: the focused Home float's (a Trmx window's shell, a widget's) while
     * one has the keys, else the Terminal window's focused pane; null when there is none.
     */
    @Nullable
    private Leaf fontSizeLeaf() {
        Window floatWindow = focusedFloat();
        if (floatWindow != null && floatWindow.active != null && floatWindow.active.session != null)
            return floatWindow.active;
        return null;
    }

    /** The focused pane's pinned font size, or 0 while it follows the app-wide default. */
    public int getActivePaneFontSize() {
        Leaf leaf = fontSizeLeaf();
        return leaf == null ? 0 : leaf.fontSize;
    }

    /**
     * Pin the focused pane's font size and apply it to its view. From then on the pane keeps this
     * size across window switches and re-renders, independent of the app-wide default. A focused
     * Home float's pane is the one sized, so a pinch in a Trmx window sizes that window alone.
     */
    public boolean setActivePaneFontSize(int size) {
        Leaf leaf = fontSizeLeaf();
        if (leaf == null || size <= 0) return false;
        leaf.fontSize = size;
        // A size set by hand is the pane's own, so it leaves Compact.
        leaf.compactReturn = FontCompactPolicy.afterManualChange(leaf.compactReturn);
        // Through the host, which draws the pane's own size at the shared Text size.
        refreshAttachedPaneView(leaf.session);
        return true;
    }

    /** Whether the font toggle has a pane to act on: a focused pane that is not the scratchpad. */
    public boolean canToggleActivePaneCompact() {
        Leaf leaf = fontSizeLeaf();
        return leaf != null && !isScratchpadLeaf(leaf);
    }

    /** Whether the focused pane is at the Compact size the font toggle gave it. */
    public boolean isActivePaneCompact() {
        Leaf leaf = fontSizeLeaf();
        return leaf != null && FontCompactPolicy.isCompact(leaf.compactReturn);
    }

    /**
     * The font toggle on the focused pane: its own size and Compact, back and forth, through the
     * same per-pane size the zoom pins, so the shell restarts nothing and a TUI gets the normal
     * resize. The scratchpad keeps its own size and is left alone. A focused Home float's pane (a
     * Trmx window's shell) is the one toggled, as a pinch sizes it ({@link #fontSizeLeaf}).
     */
    public boolean toggleActivePaneCompact(int compactSize) {
        Leaf leaf = fontSizeLeaf();
        if (leaf == null || compactSize <= 0 || isScratchpadLeaf(leaf)) return false;
        FontCompactPolicy.Next next =
            FontCompactPolicy.toggle(leaf.fontSize, leaf.compactReturn, compactSize);
        leaf.fontSize = next.pinnedSize;
        leaf.compactReturn = next.returnSize;
        refreshAttachedPaneView(leaf.session);
        return true;
    }

    private void detachPaneView(TerminalSession session) {
        PaneRim rim = mBorderStates.remove(session);
        FrameLayout frame = mPaneFrames.remove(session);
        PaneGlassBackdropView glass = mPaneGlassViews.remove(session);
        // The pane is closed or rebuilt: its slab and frame keys are never asked again.
        if (mSurfaceStyle != null) {
            if (glass != null) mSurfaceStyle.paneGlassForget(glass);
            if (frame != null) mSurfaceStyle.paneGlassForget(frame);
        }
        if (rim != null && frame != null) rim.clear(frame);
        else if (rim != null) rim.cancel();
        releasePanePlank(frame);
        mPaneViews.remove(session);
        if (frame != null && frame.getParent() instanceof ViewGroup)
            ((ViewGroup) frame.getParent()).removeView(frame);
    }

    private void updateActiveBorders() {
        mUpdatingBorders = true;
        try {
            updateActiveBordersLocked();
        } finally {
            mUpdatingBorders = false;
        }
    }

    private void updateActiveBordersLocked() {
        TerminalSession activeSession = getActiveSession();
        // Focusing a pane on screen acknowledges whatever it was asking for.
        if (activeSession != null && mHost.isTerminalPlaceOnScreen())
            mPaneAttention.clear(activeSession.getPid());
        applyCursorOwnership();
        // A glow made while the page is parked off screen starts held, not pulsing unseen.
        applyAttentionHold();
    }

    /** The status bar's thin row the top pane of every window holds ({@link #setStatusRowPx}). */
    private int mStatusRowPx;

    /**
     * Gives every pane along the top of every window (StatusRowPane.alongTop: the columns along
     * its tiled tree's top, or the maximized or stacked pane alone) the status bar's thin row above
     * its content, and every other pane none (PaneRowPolicy.paneTopInsetPx), so the first lines of
     * text along the top line up. Under three or more columns their cards also start below the row,
     * which stands above them as a band (PaneRowPolicy.cardTopPx). Floats never hold it.
     * Neighbour windows hold it too, so the window a slide brings in is the window that lands.
     * Only a change re-dresses, so the terminals take their rows once per change of place.
     */
    public void setStatusRowPx(int rowPx) {
        int row = Math.max(0, rowPx);
        if (row == mStatusRowPx) return;
        mStatusRowPx = row;
        updateActiveBorders();
    }

    /**
     * Mark {@code pane} finished, or not (#488): its program reported done, or its command ended
     * while unseen; running again unfinishes it. A pane already focused on screen has nothing to
     * report, so finishing it is ignored, as a request for attention is ignored there.
     */
    public void setPaneFinished(@NonNull TerminalSession pane, boolean on) {
        int id = pane.getPid();
        if (id < 1) return;
        if (mShellMarks != null && mShellMarks.programReported(id, on)) return;
        if (on && pane == getActiveSession() && mHost.isTerminalPlaceOnScreen()) return;
        mPaneAttention.setFinished(id, on);
    }

    /** {@code pane}'s state mark (#488): needs attention, finished, or none. */
    @NonNull
    public WindowStateMark paneMark(@NonNull TerminalSession pane) {
        int id = pane.getPid();
        if (id < 1) return WindowStateMark.NONE;
        WindowStateMark owned = mShellMarks == null ? null : mShellMarks.markOf(id);
        return owned != null ? owned : mPaneAttention.mark(id);
    }

    /**
     * Where a desktop shell's mark lives (Shell watch). The panes' own store keeps v1 windows'
     * marks until v1 retires (#444); a shell the port does not own falls back to it.
     */
    public interface ShellMarks {
        /** {@code pid}'s mark when the port owns the shell, else null. */
        @Nullable WindowStateMark markOf(int pid);

        /** Takes a program's own report for a shell it owns; false leaves it to the panes. */
        boolean programReported(int pid, boolean finished);
    }

    @Nullable private ShellMarks mShellMarks;

    public void setShellMarks(@Nullable ShellMarks shellMarks) {
        mShellMarks = shellMarks;
    }

    /** Told after any pane's state mark changed (#488); null for none. Main thread. */
    @Nullable private Runnable mPaneMarkListener;

    public void setPaneMarkListener(@Nullable Runnable listener) {
        mPaneMarkListener = listener;
    }

    /** Whether the terminal's page is parked off screen; see {@link #setTerminalOffScreen}. */
    private boolean mTerminalOffScreen;
    /** Whether the wall has told {@link #onWallPose} where the page is; until then nobody knows. */
    private boolean mWallPoseTold;

    /**
     * The wall parked the terminal's page off screen, or brought it back. The page stays VISIBLE at
     * alpha 0 while parked, so an attention glow's pulse would keep running unseen: it is held
     * until the page is back.
     */
    public void setTerminalOffScreen(boolean offScreen) {
        if (mTerminalOffScreen == offScreen) return;
        mTerminalOffScreen = offScreen;
        applyAttentionHold();
    }

    /**
     * The wall's pose moved ({@link com.termux.app.wall.WallPose.Reader}): the terminal's rims
     * fade with the slide, or with their own page while the transition fades it; and when the page
     * parks off screen or returns, every pane it holds, tiled and floating alike, is told by hand
     * (none go INVISIBLE with their page any more) to pause what INVISIBLE used to pause for free.
     */
    public void onWallPose(@NonNull com.termux.app.wall.WallPose pose, int changed) {
        if ((changed & com.termux.app.wall.WallPose.RIMS) != 0) {
            setRimTravelAlpha(pose.terminalRimAlpha());
        }
        if ((changed & com.termux.app.wall.WallPose.OFF_SCREEN) != 0) {
            boolean offScreen = pose.terminalOffScreen();
            mWallPoseTold = true;
            // The attention glow's endless pulse is held while away.
            setTerminalOffScreen(offScreen);
            // The one frame of a slide the borders are re-dressed in: the page's first frame
            // back on screen.
            if (!offScreen) onTerminalPlaceShown();
        }
        if ((changed & com.termux.app.wall.WallPose.COVERED) != 0) {
            // A Linux window over the Terminal page: its panes cannot be seen, the same boolean
            // that pauses their kitty animation (TerminalView#setPaneHiddenBy).
        }
    }

    /**
     * Overview is fully open over the pages (they are alpha 0 under it), or starts closing or is
     * part way in. Every pane the launcher holds is told, a Trmx window's too.
     */
    public void setOverviewCoversPages(boolean covers) {
        for (TerminalView view : mPaneViews.values()) {
            view.setPaneHiddenBy(TerminalView.HIDDEN_BY_OVERVIEW, covers);
        }
    }

    private void applyAttentionHold() {
        for (PaneContentFrame frame : mPaneFrames.values()) {
            android.graphics.drawable.Drawable foreground = frame.getForeground();
            if (foreground instanceof PaneAttentionGlow)
                ((PaneAttentionGlow) foreground).setHeld(mTerminalOffScreen);
        }
    }

    /** The terminal place came back into view: a pane that asked while it was away is now focused. */
    public void onTerminalPlaceShown() {
        updateActiveBorders();
    }

    /**
     * The per-frame half of {@link #onTerminalPlaceShown}, for a wall in motion: the focused pane's
     * request is acknowledged under the same rule {@link #updateActiveBorders} applies, and the
     * attention listener re-dresses the borders when that drops one. Nothing is allocated and no
     * border is touched while nothing was asked.
     */
    public void acknowledgeActivePaneAttention() {
        TerminalSession activeSession = getActiveSession();
        if (activeSession != null && mHost.isTerminalPlaceOnScreen())
            mPaneAttention.clear(activeSession.getPid());
    }

    /**
     * How much of every pane's rim the wall's slide leaves showing (PaneWallPolicy#outlineAlpha):
     * the terminal page's outline is its panes' rims, and they fade with the other pages' so one
     * edge shows while the wall moves. A rim applied after this call takes the same share.
     */
    public void setRimTravelAlpha(float alpha) {
        mRimTravelAlpha = alpha;
        for (PaneRim rim : mBorderStates.values()) rim.setTravelAlpha(alpha);
    }

    private void focusActiveView() {
        if (!mHost.shouldTerminalTakeFocus()) return;
        // The same rule as the activity's hand-back: a stale claim on the pane does not count as
        // holding the keys. Not quiet, as before: the pane's own focus listener still hears it.
        PaneKeys.handTo(getActivePaneView(), false);
    }

    /**
     * How wide the border a pane paints is — the line a corner tab lines up against, not the
     * bounding box behind it. Glass wears {@link com.termux.app.GlassRimRenderer}'s rim; a plain
     * pane that shares the wall wears {@code R.drawable.pane_active_border}, a 1dp stroke; a lone
     * plain pane paints no border at all and there is nothing to line up against.
     */
    public static float paneBorderStrokePx(boolean glass, boolean rounded, float density) {
        if (glass) return com.termux.app.GlassRimRenderer.strokePx(density);
        return rounded ? density * STOCK_PANE_BORDER_DP : 0f;
    }

    private void setAllPaneSizeUpdatesPaused(boolean paused, boolean allowZeroHeight) {
        if (paused) {
            for (TerminalView view : mPaneViews.values())
                view.setTerminalSizeUpdatesPaused(true, false);
            return;
        }
        String cause = mReturnHoldInSpan ? TerminalView.CAUSE_RETURN_HOLD : "resume";
        mReturnHoldInSpan = false;
        boolean roomChanged = mRoomHoldInSpan;
        mRoomHoldInSpan = false;
        java.util.HashSet<TerminalView> visible = new java.util.HashSet<>();
        // A Home float laid out during the hold is owed that size: discarded, its shell never gets
        // an emulator and the pane draws nothing but black.
        visible.addAll(shownHomeFloatPaneViews());
        // So is a terminal widget whose cell moved during the hold: discarded, its shell kept the
        // old rows in a shorter cell and the rows past the cell, the prompt among them, were cut.
        visible.addAll(shownHostedFloatPaneViews());
        // The room changed under the hold: a Workspace pane laid out in its slot but not shown (the
        // next Workspace, kept warm) is owed the new room too, or it slides in on the old grid.
        if (roomChanged) visible.addAll(inSlotHostedFloatPaneViews());
        for (TerminalView view : mPaneViews.values()) {
            if (visible.contains(view)) {
                view.setTerminalSizeUpdatesPaused(false, allowZeroHeight, cause);
            } else view.resumeTerminalSizeUpdatesDiscardingPending();
        }
    }

    // --- Tree helpers ---

    /** Every leaf of {@code w}: tiled tree leaves in order, then floats in z-order. */
    @NonNull private List<Leaf> allLeavesOf(@NonNull Window w) {
        return new ArrayList<>(w.floating);
    }

    @Nullable private Leaf findLeafInWindow(@NonNull Window w, TerminalSession session) {
        for (Leaf leaf : allLeavesOf(w))
            if (leaf.session == session) return leaf;
        return null;
    }

    private int[] center(View v) {
        int[] loc = new int[2];
        v.getLocationOnScreen(loc);
        return new int[]{ loc[0] + v.getWidth() / 2, loc[1] + v.getHeight() / 2 };
    }

    /** The small gap a float keeps above the keyboard, in px: the air the Terminal keeps from it. */
    private int keyboardGapPx() {
        return Math.round(dp(LiveChromeShape.TERMINAL_VERTICAL_GAP_DP));
    }

    private int dp(int dp) {
        return Math.round(mHostView.getResources().getDisplayMetrics().density * dp);
    }

    private float dp(float dp) {
        return mHostView.getResources().getDisplayMetrics().density * dp;
    }
}
