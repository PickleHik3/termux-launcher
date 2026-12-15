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
 * Owns the recursive split-pane layout, organised as tmux-style <b>windows</b>.
 *
 * <p>A {@link Window} is one screenful: a binary tree of panes ({@link Node}) where a leaf is a
 * shell and an internal {@link Split} arranges two children along an axis. Splitting replaces the
 * focused leaf with a Split of {oldLeaf, newLeaf}, so any number of panes / nesting depths are
 * possible. Only the active window's tree is rendered into the host; other windows keep their
 * trees (and running shells) alive off-screen.
 *
 * <p>Windows are grouped into <b>sessions</b> by the activity (a session owns an ordered list of
 * {@link Window}s). This controller is window-centric and session-agnostic: it renders/focuses
 * one active window and reports pane/window lifecycle back through {@link Host}.
 */
public class TerminalPaneController {

    public static final String LAYOUT_STACK = "stack";
    public static final String LAYOUT_GRID = "grid";
    public static final String LAYOUT_TALL = "tall";
    public static final String LAYOUT_FAT = "fat";
    public static final String LAYOUT_HORIZONTAL = "horizontal";
    public static final String LAYOUT_VERTICAL = "vertical";
    /**
     * Hyprland-style automatic tiling: a new pane asked for without an axis halves the pane it was
     * split from along that pane's longer side, and a pane dragged onto another halves the target
     * the same way. A split asked for with an axis — the horizontal and vertical split keys — takes
     * that axis, as Hyprland's preselect does; the policy decides only where nobody said. Unlike
     * the other layouts it is incremental — the tree is never rebuilt from the pane list, so the
     * shape the user grew (and every divider they dragged) survives each split and close.
     */
    public static final String LAYOUT_DWINDLE = "dwindle";

    /**
     * Cycle order for {@link #nextLayout()}. Deliberately not the documentation's listing order:
     * {@code stack} hides every unfocused pane, so it must not be where a single press from an
     * unmanaged window lands. It sits last instead.
     */
    private static final String[] LAYOUT_CYCLE = {
        LAYOUT_GRID, LAYOUT_DWINDLE, LAYOUT_TALL, LAYOUT_FAT, LAYOUT_HORIZONTAL, LAYOUT_VERTICAL,
        LAYOUT_STACK};

    public static final String EDGE_LEFT = "left";
    public static final String EDGE_RIGHT = "right";
    public static final String EDGE_UP = "up";
    public static final String EDGE_DOWN = "down";

    private static final String STATE_NODE_TYPE = "type";
    private static final String STATE_NODE_SESSION = "session";
    private static final String STATE_NODE_FONT_SIZE = "font_size";
    /** The size the font toggle returns to while the pane is Compact ({@link FontCompactPolicy}). */
    private static final String STATE_NODE_COMPACT_RETURN = "font_compact_return";
    private static final String STATE_NODE_ORIENTATION = "orientation";
    private static final String STATE_NODE_WEIGHT_A = "weight_a";
    private static final String STATE_NODE_WEIGHT_B = "weight_b";
    private static final String STATE_NODE_A = "a";
    private static final String STATE_NODE_B = "b";
    private static final String STATE_WINDOW_ROOT = "root";
    private static final String STATE_WINDOW_ACTIVE = "active";
    private static final String STATE_WINDOW_LAYOUT = "layout_policy";
    private static final String STATE_WINDOW_NAME = "window_name";
    private static final String STATE_WINDOW_FLOATS = "floats";
    private static final String STATE_WINDOW_FOCUS_SHARE_H = "focus_share_h";
    private static final String STATE_WINDOW_FOCUS_SHARE_V = "focus_share_v";
    private static final String STATE_FLOAT_LEFT = "float_left";
    private static final String STATE_FLOAT_TOP = "float_top";
    private static final String STATE_FLOAT_WIDTH = "float_width";
    private static final String STATE_FLOAT_HEIGHT = "float_height";
    private static final String STATE_FLOAT_RESTORE_LEFT = "float_restore_left";
    private static final String STATE_FLOAT_RESTORE_TOP = "float_restore_top";
    private static final String STATE_FLOAT_RESTORE_WIDTH = "float_restore_width";
    private static final String STATE_FLOAT_RESTORE_HEIGHT = "float_restore_height";
    private static final String STATE_HOME_FLOAT_PAGE = "home_float_page";
    private static final String STATE_HOME_FLOAT_MINIMISED = "home_float_minimised";
    /** The orientation a Home float's live shape was laid out in: true for landscape. */
    private static final String STATE_HOME_FLOAT_LANDSCAPE = "home_float_landscape";
    /** The shape a Home float keeps for the other orientation, when it has one. */
    private static final String STATE_HOME_FLOAT_OTHER_LEFT = "home_float_other_left";
    private static final String STATE_HOME_FLOAT_OTHER_TOP = "home_float_other_top";
    private static final String STATE_HOME_FLOAT_OTHER_WIDTH = "home_float_other_width";
    private static final String STATE_HOME_FLOAT_OTHER_HEIGHT = "home_float_other_height";
    private static final String STATE_SCRATCHPAD_LEFT = "scratchpad_left";
    private static final String STATE_SCRATCHPAD_TOP = "scratchpad_top";
    private static final String STATE_SCRATCHPAD_WIDTH = "scratchpad_width";
    private static final String STATE_SCRATCHPAD_HEIGHT = "scratchpad_height";
    private static final int NODE_LEAF = 0;
    private static final int NODE_SPLIT = 1;

    /** toggleFloatActivePane outcomes. */
    public static final int FLOAT_TOGGLE_NONE = 0;        // no active pane to act on
    public static final int FLOAT_TOGGLE_FLOATED = 1;     // tiled pane detached into a float
    public static final int FLOAT_TOGGLE_DOCKED = 2;      // float split back into the tree
    public static final int FLOAT_TOGGLE_SINGLE_PANE = 3; // refused: window's only tiled pane

    private static final int FLOAT_MIN_WIDTH_DP = 120;
    private static final int FLOAT_MIN_HEIGHT_DP = 90;
    /**
     * The least a Home float keeps above the keyboard before it rises instead of shrinking: its
     * titlebar and a few rows of text.
     */
    private static final int FLOAT_KEYBOARD_MIN_HEIGHT_DP = 160;
    /** How much of the drag handle must remain reachable after any move or host resize. */
    private static final int FLOAT_MIN_VISIBLE_DP = 48;
    /** The bottom-trailing corner a float is resized from. */
    private static final int FLOAT_GRIP_DP = 28;
    /** Above tiled panes and the interaction overlay, below the 6dp key chord overlay. */
    private static final int FLOAT_ELEVATION_DP = 4;
    /** Matches pane_active_border.xml's stroke width: the line a corner tab lines up against. */
    private static final float STOCK_PANE_BORDER_DP = PaneRim.STOCK_STROKE_DP;
    /** How far the resize glow reaches in from the pane's edge. */
    private static final float GLOW_DEPTH_DP = 12f;
    /** Peak alpha of the glow body, at the edge itself. */
    private static final int GLOW_ALPHA = 165;
    /** Steps in the hand-ramped glow's alpha falloff. */
    private static final int GLOW_RAMP_STEPS = 12;
    /** How long after the last resize keypress to commit the resize (mirrors touch drag-end). */
    private static final long RESIZE_KEY_FINISH_DELAY_MS = 220L;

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
         * The focused Home float gave focus back to Home: minimised, closed, or a press on Home
         * beside it. The keyboard it raised closes with it.
         */
        default void onHomeFloatFocusReleased() {}
        /**
         * The focused Home float closed (removed, or its shell ended), which gave focus back. A
         * close is nobody lowering the keyboard (the keyboard model, 2026-12-03): the host keeps
         * it. Hosts that do not tell the two apart hear it as a release.
         */
        default void onHomeFloatFocusClosed() { onHomeFloatFocusReleased(); }
        /**
         * Home's page turned away from the focused Home float, which gave focus back to Home. Its
         * keyboard is not closed here: it rides out with its page, and the pager's rest records it
         * for that page and gives the page in front its own.
         */
        default void onHomeFloatTurnedAway() {}
        /**
         * The focused Home float handed focus to another window of the tiling desktop (a Display
         * or Linux window): the keyboard stays as it is and types into that window.
         */
        default void onHomeFloatFocusHandedOver() {}
        /**
         * A tap on Home beside every float (not a swipe that started there): the keyboard goes
         * away and the page in front is left with it down, unless Home holds it up.
         */
        default void onTapBesideHomeFloats() {}
        /** Where {@code window}'s chip is on screen, for Minimise's flight; false when none is. */
        default boolean homeFloatChipOnScreen(@NonNull Window window, @NonNull Rect out) {
            return false;
        }
        /**
         * Dock on a Home float: {@code window} is a tiled window now and belongs in the
         * Terminal's row, right after the current window, and the Terminal slides in.
         */
        default void onHomeFloatDocked(@NonNull Window window) {}
        /**
         * Ctrl+Alt+F on {@code window}, a window of the row with one pane: float it onto the Home
         * page last shown as a Home float, taking it out of the row. False leaves it where it is.
         */
        default boolean onFloatWindowOntoHome(@NonNull Window window) { return false; }
        /**
         * The shell of the float terminal widget {@code widgetId} hosts ended on its own: the
         * float is gone, and the widget shows the way to start a new shell.
         */
        default void onHostedFloatEnded(int widgetId) {}
    }

    /** Supplies durable metadata for a pane while its tree is being snapshotted. */
    public interface WorkspacePaneCapture {
        @NonNull TerminalWorkspace.Pane capture(@NonNull TerminalSession session);
    }

    /** onSessionFinished outcomes. */
    public static final int FINISHED_UNKNOWN = 0; // shell not in any window
    public static final int FINISHED_PANE = 1;    // pane dropped, window still alive
    public static final int FINISHED_WINDOW = 2;  // window's last pane closed, window removed

    // --- Tree model ---
    abstract static class Node {
        @Nullable Split parent;
    }

    static final class Leaf extends Node {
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
        /** Window {@code id}'s Float was docked (#388): it stands in the row again and the wall pages to it. */
        default void floatDocked(long windowId) {}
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

    /**
     * Opens Linux window {@code id}'s pane corner tab, as a hold on the pane's corner does: the
     * app asked for its window menu. False when the window is not a pane of the window on screen's
     * split.
     */
    public boolean showLinuxPaneControls(long id) {
        Leaf leaf = mActiveWindow == null ? null : findLinuxLeaf(id);
        if (leaf == null || leavesOf(mActiveWindow.root).size() < 2
            || !leavesOf(mActiveWindow.root).contains(leaf)) {
            return false;
        }
        mInteractionOverlay.showControls(leaf, PaneCornerHold.corner(
            mHostView.getLayoutDirection() == View.LAYOUT_DIRECTION_RTL));
        return true;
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

    /** The tree without its Linux leaves (siblings take their places): what is saved. Null when none is left. */
    @Nullable
    static Node withoutLinux(@Nullable Node node) {
        if (node == null) return null;
        if (node instanceof Leaf) return ((Leaf) node).isLinux() ? null : node;
        Split split = (Split) node;
        Node a = withoutLinux(split.a);
        Node b = withoutLinux(split.b);
        if (a == split.a && b == split.b) return split;
        if (a == null) return b;
        if (b == null) return a;
        Split copy = new Split();
        copy.orientation = split.orientation;
        copy.weightA = split.weightA;
        copy.weightB = split.weightB;
        copy.a = a;
        copy.b = b;
        return copy;
    }

    /** The window's focused terminal pane: its active leaf, or its first terminal while a Linux pane is focused. */
    @Nullable
    static Leaf activeTerminalLeaf(@NonNull Window w) {
        if (w.active != null && !w.active.isLinux()) return w.active;
        Node tree = withoutLinux(w.root);
        if (tree == null) return null;
        Leaf first = tree instanceof Leaf ? (Leaf) tree : null;
        while (first == null) {
            Split split = (Split) tree;
            tree = split.a;
            if (tree instanceof Leaf) first = (Leaf) tree;
        }
        return first;
    }

    @Nullable
    private static TerminalSession activeSessionOf(@Nullable Window w) {
        if (w == null || w.active == null) return null;
        Leaf leaf = activeTerminalLeaf(w);
        return leaf == null ? null : leaf.session;
    }

    static final class Split extends Node {
        int orientation; // LinearLayout.HORIZONTAL (side by side) / VERTICAL (stacked)
        Node a, b;
        float weightA = 1f, weightB = 1f;
    }

    /** A window = one pane tree + which leaf is focused within it. Stable identity (object). */
    public static final class Window {
        private static final java.util.concurrent.atomic.AtomicLong NEXT_ID =
            new java.util.concurrent.atomic.AtomicLong(1L);
        /** Runtime-stable UI identity; independent from the window's mutable list index. */
        public final long id = NEXT_ID.getAndIncrement();
        Node root;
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
         * The id of the Home page this window floats over while it is a <b>Home float</b>;
         * {@link HomeFloatPolicy#NOT_HOME_FLOAT} while it is in the Terminal's row. A Home float
         * has no tiled tree: its one pane is its only float.
         */
        int homePageId = HomeFloatPolicy.NOT_HOME_FLOAT;
        /**
         * Where its page stands in the Home order (counting from 0), kept by the controller each
         * time the pages change; where it last stood while the page is set aside.
         */
        int lastHomeIndex;
        /** A Home float tucked into its chip in the status bar. */
        boolean minimised;
        /**
         * The terminal widget this Home float is drawn in, while it is a <b>hosted</b> float;
         * {@link #NOT_HOSTED} for every other window. A hosted float is in no float layer, no
         * chip, no pill and no count of Home floats: the widget is its frame, and it lives and
         * dies with the widget.
         */
        int hostedWidgetId = NOT_HOSTED;
        Window(Leaf leaf) { root = leaf; active = leaf; }

        /** {@link #hostedWidgetId} of a window no widget hosts. */
        public static final int NOT_HOSTED = Integer.MIN_VALUE;

        /**
         * Whether this window is a Home float rather than a window of the Terminal's row: a free
         * one over a Home page, or one a terminal widget hosts.
         */
        public boolean isHomeFloat() { return homePageId >= 0 || isHostedFloat(); }

        /** Whether a terminal widget hosts this float ({@link #hostedWidgetId}). */
        public boolean isHostedFloat() { return hostedWidgetId != NOT_HOSTED; }

        /** The terminal widget hosting this float, or {@link #NOT_HOSTED}. */
        public int hostedWidgetId() { return hostedWidgetId; }

        /** The id of the Home page a Home float is pinned to, or {@link HomeFloatPolicy#NOT_HOME_FLOAT}. */
        public int homePageId() { return homePageId; }

        /**
         * The position in the pager of the Home page a Home float is pinned to (counting from 0),
         * or {@link HomeFloatPolicy#NOT_HOME_FLOAT}.
         */
        public int homePage() { return homePageId < 0 ? homePageId : lastHomeIndex; }

        /** Whether a Home float is tucked into its chip. */
        public boolean isMinimised() { return minimised; }

        /** Whether this Home float holds a Linux window (#388) rather than a shell. */
        public boolean isLinuxFloat() { return homePageId >= 0 && active != null && active.isLinux(); }

        /** The Linux window a Linux Float holds, else 0. */
        public long linuxWindowId() { return isLinuxFloat() ? active.linuxWindowId : 0L; }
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
    private final Map<Split, LinearLayout> mSplitLayouts = new HashMap<>();
    /** The split a keybind resize burst is adjusting, while the finish is still debounced. */
    @Nullable private Split mPendingKeyResizeSplit;
    @Nullable private GridHold mPendingKeyResizeHold;
    @Nullable private Runnable mFinishKeyResizeRunnable;
    /** Floating chrome containers of the rendered window, rebuilt on every render. */
    private final Map<Leaf, FloatingPaneContainer> mFloatContainers = new HashMap<>();
    /**
     * Home floats, in z-order on Home (last on top), across every page. Each is also in
     * {@link #mWindows}, so a shell, the drawer and the shortcuts find it as a window; none is in
     * the Terminal's row, which the host keeps.
     */
    private final List<Window> mHomeFloats = new ArrayList<>();
    /**
     * The float each Home page had focused when the page turned away from it, by page id: it takes
     * focus back when its page is in front again. A float gone since is skipped.
     */
    private final java.util.Map<Integer, Window> mTurnedAwayFloats = new java.util.HashMap<>();
    /** Each Home float's container in the float layer; never touched by {@link #render()}. */
    private final Map<Leaf, FloatingPaneContainer> mHomeFloatContainers = new HashMap<>();
    /**
     * Home floats a terminal widget hosts, in the order they were opened. Each is also in
     * {@link #mWindows}, so a shell finds it as a window and no adoption makes a second one, but
     * none is in {@link #mHomeFloats}: everything that lists, counts or lays out Home floats
     * (the window chips, minimise, the page's floats, the birth
     * cascade, Saved sessions) reads that list and so never sees one.
     */
    private final List<Window> mHostedFloats = new ArrayList<>();
    /** Each hosted float's container, kept while its widget is off screen. */
    private final Map<Window, HostedFloatContainer> mHostedContainers = new HashMap<>();
    /** Where Home floats are drawn, over the Home pages; null until the host gives one. */
    @Nullable private HomeFloatLayer mHomeFloatLayer;
    @Nullable private FloatGlass mHomeFloatGlass;
    @Nullable private FloatGlass mWindowFloatGlass;
    /** The Home float holding focus, whose pane takes the keyboard; null while Home or a window has it. */
    @Nullable private Window mFocusedHomeFloat;
    /** What covers the float layer, on screen: the status bar's bottom, the dock's top, the keyboard's top. */
    private int mHomeRoomTopOnScreenPx = Integer.MIN_VALUE;
    private int mHomeDockTopOnScreenPx = Integer.MAX_VALUE;
    private int mHomeKeyboardTopOnScreenPx = -1;
    /**
     * Where the in-app keyboard will stand when raised, on screen, the same edge as
     * {@link #mHomeKeyboardTopOnScreenPx} (the top of the stack it raises), or -1 with no in-app
     * keyboard laid out: a system keyboard's height is not known before it shows.
     */
    private int mHomePredictedKeyboardTopOnScreenPx = -1;
    /**
     * How far the keyboard's top stood above the float layer's bottom the last time it was up,
     * and whether the layer was landscape then: where a float born with the keyboard down aims
     * its bottom. Zero until the keyboard has been up.
     */
    private int mRaisedKeyboardRisePx;
    private boolean mRaisedKeyboardLandscape;
    /** Home's Margin in px: the air the floats' room keeps inside what covers the layer. */
    private int mHomeFloatMarginPx;
    private final PaneInteractionOverlay mInteractionOverlay;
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
    /** The return hold is being given back with the rest unchanged: the panes' pending sizes go. */
    private boolean mReturnHoldDropsPending;
    /**
     * Owns the grid's pause through the transitions this controller drives (focus growth, a
     * resize-key burst, a divider or float drag), so they share one resize with whatever else is
     * moving the host. Null in tests and before the activity wires it: the pause is then direct.
     */
    @Nullable private GeometryScheduler mGeometry;

    @Nullable private Window mActiveWindow;
    @Nullable private Runnable mOnActiveWindowChanged;
    @Nullable private Leaf mMaximizedLeaf;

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
                if (mFocusedHomeFloat != null && mHomeKeyboardTopOnScreenPx >= 0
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
    /** Scratch for the frame's screen ({@link PaneContentFrame#retroScreen}). */
    private final float[] mCursorScreenScratch = new float[4];
    /** The text sizing block the cursor stands in: row, column, rows, columns. */
    private final int[] mCursorBlockScratch = new int[4];

    public TerminalPaneController(Host host, FrameLayout hostView, LayoutInflater inflater) {
        mHost = host;
        mHostView = hostView;
        mInflater = inflater;
        mInteractionOverlay = new PaneInteractionOverlay();
        mPaneAttention.setListener(id -> {
            repaintAttentionBorders();
            Runnable marks = mPaneMarkListener;
            if (marks != null) marks.run();
        });
        mMotionOverlay = new PaneMotionOverlayView(hostView.getContext());
        mMotionOverlay.setCursorTargetProvider(this::provideCursorTarget);
        // Fractional float bounds only become pixels against the live host size, so a rotation or
        // keyboard resize must re-lay every float; the clamp keeps each drag handle reachable.
        mHostView.addOnLayoutChangeListener((v, l, t, r, b, ol, ot, or, ob) -> {
            if ((r - l) != (or - ol) || (b - t) != (ob - ot)) {
                for (Map.Entry<Leaf, FloatingPaneContainer> entry : mFloatContainers.entrySet())
                    applyFloatBounds(entry.getKey(), entry.getValue());
            }
        });
    }

    /**
     * Asks the host to stand the motion overlay over the panes, wherever they are drawn. Called when
     * the host's place for it appears (the Workspaces are installed) and as a pane comes on screen
     * outside the pane host, which {@link #doRender} never reaches.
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
            // The trail stays on the screen the effect is drawn on: inside the bezel while one is
            // worn, the whole frame otherwise.
            frame.retroScreen(mCursorScreenScratch);
            float[] screen = mCursorScreenScratch;
            out.hasClip = true;
            out.clipLeft = frameX + screen[0];
            out.clipTop = frameY + screen[1];
            out.clipRight = frameX + screen[2];
            out.clipBottom = frameY + screen[3];
            clipToAncestorClips(frame, unscaleX, unscaleY, out);
            // A bent CRT card shows the cursor somewhere else than it sits; aim the trail there.
            PaneRetroStyle retro = frame.retroStyle();
            if (retro.usesCrt()) {
                PaneRetroEffect.displayedPoint(retro, screen[0], screen[1], screen[2], screen[3],
                    out.left - frameX, out.top - frameY, mCursorBentScratch);
                float left = frameX + mCursorBentScratch[0];
                float top = frameY + mCursorBentScratch[1];
                PaneRetroEffect.displayedPoint(retro, screen[0], screen[1], screen[2], screen[3],
                    out.right - frameX, out.bottom - frameY, mCursorBentScratch);
                out.left = left;
                out.top = top;
                out.right = frameX + mCursorBentScratch[0];
                out.bottom = frameY + mCursorBentScratch[1];
            }
        }
        out.hasArea = false;
        View room = roomOf(mMotionOverlay, view);
        if (room != null) {
            room.getLocationOnScreen(mCursorClipLocationScratch);
            accumulatedScale(room, mCursorClipScaleScratch);
            out.hasArea = true;
            out.areaLeft = (mCursorClipLocationScratch[0] - mCursorOverlayLocationScratch[0]) * unscaleX;
            out.areaTop = (mCursorClipLocationScratch[1] - mCursorOverlayLocationScratch[1]) * unscaleY;
            out.areaRight = out.areaLeft + room.getWidth() * mCursorClipScaleScratch[0] * unscaleX;
            out.areaBottom = out.areaTop + room.getHeight() * mCursorClipScaleScratch[1] * unscaleY;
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

    /**
     * The ancestor of {@code view} that stands beside the overlay in its parent: the Workspaces'
     * area, or the pane host. Null when the overlay has no parent or the view is not under it.
     */
    @Nullable
    private static View roomOf(@NonNull View overlay, @NonNull View view) {
        android.view.ViewParent layer = overlay.getParent();
        if (layer == null) return null;
        for (View at = view; at != null; ) {
            android.view.ViewParent up = at.getParent();
            if (up == layer) return at;
            at = up instanceof View ? (View) up : null;
        }
        return null;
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

    /**
     * What a pane's bezel is filled with under the terminal ({@link PaneBezel#fill}): the theme's
     * raised panel colour, opaque, whether or not the pane's glass shows.
     */
    private int bezelFill() {
        android.content.Context context = mHostView.getContext();
        return PaneBezel.fill(MaterialColors.getColor(context,
            com.termux.shared.R.attr.termuxColorSurfacePanelHigh,
            ContextCompat.getColor(context, R.color.termux_surface_panel_high)));
    }

    /** Sets the retro effect on every terminal pane frame (not wall widget pages), now and later. */
    public void setRetroEffectPreference(@Nullable String id) {
        mRetroEffectId = id;
        PaneRetroStyle style = PaneRetroStyle.fromId(id);
        for (PaneContentFrame frame : mPaneFrames.values()) {
            frame.setRetroStyle(style);
            // The slab's edge light goes under the bezel and comes back without it.
            PaneGlassBackdropView backdrop = frame.findViewById(R.id.terminal_pane_glass);
            if (backdrop != null && backdrop.getVisibility() == View.VISIBLE
                    && PaneGlass.isActive(mSurfaceStyle))
                PaneGlass.applyEdgeLight(mSurfaceStyle, frame, backdrop);
        }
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

    /** Create a new single-pane window around {@code shell} (not shown yet). */
    public Window newWindow(TerminalSession shell) {
        Window w = new Window(new Leaf(shell));
        // A window opened while another is focused starts at that pane's zoom level.
        ((Leaf) w.root).fontSize =
            inheritableFontSize(mActiveWindow == null ? null : mActiveWindow.active);
        w.layoutPolicy = mDefaultLayoutPolicy;
        mWindows.add(w);
        return w;
    }

    /**
     * {@link #newWindow(TerminalSession)} with the tab already named, for a window that arrives
     * with a title (the local API's {@code window.open --title}). The chip reads the window's name,
     * never the shell's session name, so a title given only to the shell would leave the tab
     * deriving its label from the idle shell's directory. Blank clears, as with a rename.
     */
    public Window newWindow(TerminalSession shell, @Nullable CharSequence name) {
        Window w = newWindow(shell);
        w.name = TerminalNamePolicy.normalizeWindowTitle(name);
        return w;
    }

    // --- Behaviour preferences ---

    /** Retained layout every new window starts under, or null for manual management. */
    @Nullable private String mDefaultLayoutPolicy;
    /**
     * focus.nvim-style growth: the focused pane takes {@link #FOCUS_GROW_SHARE} of every split on
     * its path to the root, so whichever pane the user taps (or an agent focuses) becomes the big
     * one and the rest slide aside.
     */
    private boolean mFocusGrowEnabled;
    static final float FOCUS_GROW_SHARE = 0.7f;
    @Nullable private ValueAnimator mFocusGrowAnimator;

    /**
     * The layout new windows are born under. Windows still at one unmanaged pane adopt it too, so
     * flipping the setting on takes effect in the tab you are looking at; anything the user has
     * already shaped is left alone.
     */
    public void setDefaultLayoutPolicy(@Nullable String layout) {
        mDefaultLayoutPolicy = isKnownLayout(layout) ? layout : null;
        if (mDefaultLayoutPolicy == null) return;
        for (Window w : mWindows) {
            if (w.layoutPolicy == null && w.root instanceof Leaf && w.floating.isEmpty()) {
                w.layoutPolicy = mDefaultLayoutPolicy;
            }
        }
    }

    /** Whether the active window is tiling itself: what the corner tab's tiling button shows. */
    public boolean isAutoTilingActive() {
        return isDwindleManaged(mActiveWindow);
    }

    /**
     * The corner tab's tiling button. On, the active window is re-tiled now and every new window
     * tiles itself; off, the active window keeps the shape it has and later splits are manual.
     * Either way it is the Automatic tiling setting that changes, so the two never disagree.
     * Focus growth follows the same switch: tiling on spotlights the focused pane, off equalizes.
     */
    public boolean toggleAutoTiling() {
        if (mActiveWindow == null || mActiveWindow.active == null) return false;
        boolean enable = !isDwindleManaged(mActiveWindow);
        if (enable) {
            setDefaultLayoutPolicy(LAYOUT_DWINDLE);
            applyLayout(LAYOUT_DWINDLE);
        } else {
            mDefaultLayoutPolicy = null;
            clearLayoutPolicy(mActiveWindow);
            mInteractionOverlay.applyControlActions();
            mHost.onTreesChanged();
        }
        setFocusGrowEnabled(enable);
        mHost.onAutoTilingChanged(enable);
        return enable;
    }

    /** Turn focus growth on (the focused pane grows now) or off (every divider goes back to 1:1). */
    public void setFocusGrowEnabled(boolean enabled) {
        if (mFocusGrowEnabled == enabled) return;
        mFocusGrowEnabled = enabled;
        if (mFocusGrowAnimator != null) mFocusGrowAnimator.cancel();
        if (mActiveWindow == null) return;
        if (enabled) {
            applyFocusGrowth(true);
        } else {
            for (Window w : mWindows) {
                forgetFocusShares(w);
                if (w.root != null) equalizeNode(w.root);
            }
            render();
            mHost.onTreeGeometryChanged();
        }
    }

    public boolean isFocusGrowEnabled() {
        return mFocusGrowEnabled;
    }

    /**
     * Re-weight the splits between the focused pane and the root so the focused side holds
     * {@link #focusShareFor its share}. Splits off that path keep their ratios. A float or a maximized
     * pane needs no room made for it, so those leave the tree alone. With {@code animate} the
     * dividers ease over, with PTY resizing held until they settle — one reflow, not sixty.
     */
    private void applyFocusGrowth(boolean animate) {
        if (!mFocusGrowEnabled || mActiveWindow == null || mActiveWindow.active == null) return;
        Leaf active = mActiveWindow.active;
        if (mMaximizedLeaf != null || mActiveWindow.floating.contains(active)) return;
        final List<Split> splits = new ArrayList<>();
        final List<Float> fromA = new ArrayList<>();
        final List<Float> toA = new ArrayList<>();
        Node node = active;
        for (Split parent = node.parent; parent != null; node = parent, parent = parent.parent) {
            float total = parent.weightA + parent.weightB;
            float share = focusShareFor(mActiveWindow, parent.orientation);
            float target = parent.a == node ? total * share : total * (1f - share);
            if (Math.abs(target - parent.weightA) < 0.001f) continue;
            splits.add(parent);
            fromA.add(parent.weightA);
            toA.add(target);
        }
        if (splits.isEmpty()) return;
        if (mFocusGrowAnimator != null) mFocusGrowAnimator.cancel();
        boolean live = true;
        for (Split split : splits) live &= mSplitLayouts.containsKey(split);
        if (!animate || !live || !arePaneAnimationsEnabled()) {
            for (int i = 0; i < splits.size(); i++) setSplitWeightA(splits.get(i), toA.get(i));
            if (live) {
                for (Split split : splits) applyWeightsToRenderedLayout(split);
                refreshPaneSizes();
            }
            return;
        }
        GridHold hold = new GridHold();
        ValueAnimator animator = ValueAnimator.ofFloat(0f, 1f);
        animator.setDuration(paneMoveMs(mMotionOverlay.getContext()));
        animator.setInterpolator(PaneMotionOverlayView.standardInterpolator());
        animator.addUpdateListener(animation -> {
            float t = (float) animation.getAnimatedValue();
            for (int i = 0; i < splits.size(); i++) {
                setSplitWeightA(splits.get(i), fromA.get(i) + (toA.get(i) - fromA.get(i)) * t);
                applyWeightsToRenderedLayout(splits.get(i));
            }
        });
        animator.addListener(new AnimatorListenerAdapter() {
            @Override public void onAnimationEnd(Animator animation) {
                for (int i = 0; i < splits.size(); i++) {
                    setSplitWeightA(splits.get(i), toA.get(i));
                    applyWeightsToRenderedLayout(splits.get(i));
                }
                if (mFocusGrowAnimator == animation) mFocusGrowAnimator = null;
                hold.release();
                mHost.onTreeGeometryChanged();
            }
        });
        mFocusGrowAnimator = animator;
        animator.start();
    }

    /** The share the focused pane grows to across a split of this orientation in this window. */
    static float focusShareFor(@NonNull Window window, int orientation) {
        float learned = orientation == LinearLayout.HORIZONTAL ? window.focusShareH : window.focusShareV;
        return learned > 0f ? learned : FOCUS_GROW_SHARE;
    }

    /**
     * A divider the user moved by hand becomes the size every pane in the window grows to when
     * focused, along that divider's axis. Only splits the focused pane sits inside teach it, and
     * a focused pane never grows to less than half.
     */
    private void learnFocusShare(@Nullable Window window, @Nullable Split split, @Nullable Leaf focused) {
        if (window == null || split == null || focused == null) return;
        Node node = focused;
        while (node.parent != null && node.parent != split) node = node.parent;
        if (node.parent != split) return;
        float total = split.weightA + split.weightB;
        if (total <= 0f) return;
        float share = (node == split.a ? split.weightA : split.weightB) / total;
        share = Math.max(0.5f, Math.min(0.82f, share));
        if (split.orientation == LinearLayout.HORIZONTAL) window.focusShareH = share;
        else window.focusShareV = share;
    }

    private static void forgetFocusShares(@NonNull Window window) {
        window.focusShareH = 0f;
        window.focusShareV = 0f;
    }

    private static void setSplitWeightA(@NonNull Split split, float weightA) {
        float total = split.weightA + split.weightB;
        split.weightA = weightA;
        split.weightB = total - weightA;
    }

    /**
     * The font size a pane created from {@code leaf} should start with: the leaf's pinned size,
     * or 0 (follow the app default) when it has none or is the independently sized scratchpad.
     */
    private static int inheritableFontSize(@Nullable Leaf leaf) {
        if (leaf == null || leaf.fontSize <= 0 || isScratchpadLeaf(leaf)) return 0;
        return leaf.fontSize;
    }

    /** Export one live window without coupling the pane controller to process/CWD discovery. */
    @NonNull
    public TerminalWorkspace.Window snapshotWorkspaceWindow(
        @NonNull Window window, @NonNull WorkspacePaneCapture capture) {
        if (window.isHomeFloat() && window.active != null) {
            // A Home float's one pane is saved as the window's root, so a build that knows no
            // Home floats loads it as a tiled window; homeFloat carries its page and shape.
            RectF[] shapes = HomeFloatPolicy.savedShapes(window.active.shapeMemory,
                window.active.floatFrac, isLandscapeScreen());
            return new TerminalWorkspace.Window(0, capture.capture(window.active.session), null,
                window.name, new TerminalWorkspace.HomeFloat(window.homePageId, window.minimised,
                    savedShape(shapes[0]), savedShape(shapes[1])));
        }
        List<Leaf> panes = new ArrayList<>();
        for (Leaf leaf : allLeavesOf(window)) if (!leaf.isLinux()) panes.add(leaf);
        int active = Math.max(0, panes.indexOf(activeTerminalLeaf(window)));
        List<TerminalWorkspace.FloatingPane> floats = new ArrayList<>();
        for (Leaf leaf : window.floating) {
            RectF frac = leaf.floatFrac != null ? leaf.floatFrac : defaultFloatFrac(0);
            floats.add(new TerminalWorkspace.FloatingPane(capture.capture(leaf.session),
                frac.left, frac.top, frac.width(), frac.height()));
        }
        return new TerminalWorkspace.Window(active,
            snapshotWorkspaceNode(withoutLinux(window.root), capture), floats, window.name);
    }

    /**
     * What Overview's card for {@code window} is drawn from: the pane tree with its weights, the
     * floats, and the last rows of each terminal pane's text, read from the emulators as they
     * stand (no view is read or drawn). A Linux pane carries no text. Text is charged to
     * {@code budget}, so the rows kept across every card are bounded.
     */
    @NonNull
    public com.termux.app.overview.CardFacts.Workspace overviewFacts(
        @NonNull Window window, @NonNull com.termux.app.overview.TextBudget budget) {
        com.termux.app.overview.CardFacts.Node root = window.root == null ? null
            : overviewNode(window.root, window.active, budget);
        List<com.termux.app.overview.CardFacts.Floating> floats = new ArrayList<>();
        for (Leaf leaf : window.floating) {
            RectF frac = leaf.floatFrac != null ? leaf.floatFrac : defaultFloatFrac(0);
            floats.add(new com.termux.app.overview.CardFacts.Floating(
                overviewPane(leaf, window.active, budget),
                frac.left, frac.top, frac.right, frac.bottom));
        }
        return new com.termux.app.overview.CardFacts.Workspace(root, floats);
    }

    @NonNull
    private com.termux.app.overview.CardFacts.Node overviewNode(
        @NonNull Node node, @Nullable Leaf active, @NonNull com.termux.app.overview.TextBudget budget) {
        if (node instanceof Leaf) return overviewPane((Leaf) node, active, budget);
        Split split = (Split) node;
        return new com.termux.app.overview.CardFacts.Split(
            split.orientation == LinearLayout.HORIZONTAL, split.weightA, split.weightB,
            overviewNode(split.a, active, budget), overviewNode(split.b, active, budget));
    }

    @NonNull
    private static com.termux.app.overview.CardFacts.Pane overviewPane(
        @NonNull Leaf leaf, @Nullable Leaf active, @NonNull com.termux.app.overview.TextBudget budget) {
        String[] lines = leaf.isLinux() ? null : overviewLines(leaf.session, budget);
        return new com.termux.app.overview.CardFacts.Pane(leaf.isLinux(), leaf == active, lines);
    }

    /** The last rows of a shell's screen: up to the last printing row, trimmed, capped and charged. */
    @NonNull
    private static String[] overviewLines(@Nullable TerminalSession session,
                                          @NonNull com.termux.app.overview.TextBudget budget) {
        TerminalEmulator emulator = session == null ? null : session.getEmulator();
        if (emulator == null || emulator.getScreen() == null || emulator.getRows() <= 0) {
            return new String[0];
        }
        String text = emulator.getScreen().getSelectedText(0, 0, emulator.getColumns(),
            emulator.getRows() - 1, false);
        String[] rows = text.split("\n", -1);
        int end = rows.length;
        while (end > 0 && rows[end - 1].trim().isEmpty()) end--;
        int start = Math.max(0, end - com.termux.app.overview.CardFacts.MAX_LINES);
        String[] out = new String[end - start];
        for (int i = start; i < end; i++) {
            String row = rows[i];
            if (row.length() > com.termux.app.overview.CardFacts.MAX_CHARS) {
                row = row.substring(0, com.termux.app.overview.CardFacts.MAX_CHARS);
            }
            out[i - start] = budget.charge(row);
        }
        return out;
    }

    /**
     * Rebuild a durable pane tree around newly-created sessions. Sessions must be supplied in the
     * same left-to-right leaf order as the definition, floating panes last. No views are rendered
     * until showWindow().
     */
    @NonNull
    public Window newWorkspaceWindow(@NonNull TerminalWorkspace.Window definition,
                                     @NonNull List<TerminalSession> sessions) {
        int[] position = {0};
        Node root = restoreWorkspaceNode(definition.root, sessions, position);
        List<Leaf> floats = new ArrayList<>();
        for (TerminalWorkspace.FloatingPane saved : definition.floats) {
            if (position[0] >= sessions.size())
                throw new IllegalArgumentException("Not enough sessions for terminal pane tree");
            Leaf leaf = new Leaf(sessions.get(position[0]++));
            leaf.floatFrac = sanitizedFloatFrac(saved.left, saved.top, saved.width, saved.height);
            floats.add(leaf);
        }
        if (position[0] != sessions.size())
            throw new IllegalArgumentException("Session count does not match terminal pane tree");
        root.parent = null;
        List<Leaf> panes = leavesOf(root);
        panes.addAll(floats);
        if (panes.isEmpty() || definition.activePane < 0 || definition.activePane >= panes.size())
            throw new IllegalArgumentException("Workspace active pane is outside pane tree");
        Window window = new Window(firstLeaf(root));
        window.root = root;
        window.floating.addAll(floats);
        window.active = panes.get(definition.activePane);
        window.name = TerminalNamePolicy.normalizeWindowTitle(definition.name);
        mWindows.add(window);
        return window;
    }

    /** A float's shape as Saved sessions keep it, or null when it has none they can keep. */
    @Nullable
    private static TerminalWorkspace.FloatShape savedShape(@Nullable RectF frac) {
        if (frac == null || !TerminalWorkspace.FloatShape.isValid(frac.left, frac.top,
            frac.width(), frac.height())) return null;
        return new TerminalWorkspace.FloatShape(frac.left, frac.top, frac.width(), frac.height());
    }

    /**
     * Rebuilds a saved Home float around {@code sessions}' one shell, floating over Home page
     * {@code page} (already clamped to the pages there are), minimised if it was saved so. It
     * takes its saved shape for the orientation the screen stands in, or is born there as a new
     * float is (a window inside the room, or cascaded off a float shown on that page); the other orientation's
     * shape seeds its memory, so a turn brings that one back. It is neither focused nor animated
     * in; the host announces the floats once the whole load is in.
     */
    @NonNull
    public Window newWorkspaceHomeFloat(@NonNull TerminalWorkspace.Window definition,
                                        @NonNull List<TerminalSession> sessions, int page) {
        if (sessions.size() != 1 || !(definition.root instanceof TerminalWorkspace.Pane)
            || !definition.floats.isEmpty())
            throw new IllegalArgumentException("A Home float holds exactly one pane");
        int floatPage = Math.max(0, page);
        TerminalWorkspace.HomeFloat saved = definition.homeFloat;
        boolean landscape = isLandscapeScreen();
        TerminalWorkspace.FloatShape now = saved == null ? null
            : landscape ? saved.landscape : saved.portrait;
        TerminalWorkspace.FloatShape other = saved == null ? null
            : landscape ? saved.portrait : saved.landscape;
        Leaf leaf = new Leaf(sessions.get(0));
        leaf.floatFrac = now != null ? sanitizedFloatFrac(now.left, now.top, now.width, now.height)
            : homeFloatBirthFrac(floatPage);
        if (other != null) {
            leaf.shapeMemory = new HomeFloatPolicy.ShapeMemory();
            leaf.shapeMemory.seed(!landscape,
                sanitizedFloatFrac(other.left, other.top, other.width, other.height));
        }
        Window w = new Window(leaf);
        w.root = null;
        w.floating.add(leaf);
        setHomePage(w, floatPage);
        w.minimised = saved != null && saved.minimised;
        w.name = TerminalNamePolicy.normalizeWindowTitle(definition.name);
        mWindows.add(w);
        mHomeFloats.add(w);
        attachHomeFloatContainer(w);
        return w;
    }

    @NonNull
    private TerminalWorkspace.Node snapshotWorkspaceNode(
        @NonNull Node node, @NonNull WorkspacePaneCapture capture) {
        if (node instanceof Leaf) return capture.capture(((Leaf) node).session);
        Split split = (Split) node;
        String orientation = split.orientation == LinearLayout.VERTICAL
            ? TerminalWorkspace.Split.VERTICAL : TerminalWorkspace.Split.HORIZONTAL;
        return new TerminalWorkspace.Split(orientation, split.weightA, split.weightB,
            snapshotWorkspaceNode(split.a, capture), snapshotWorkspaceNode(split.b, capture));
    }

    @NonNull
    private Node restoreWorkspaceNode(@NonNull TerminalWorkspace.Node definition,
                                      @NonNull List<TerminalSession> sessions, @NonNull int[] position) {
        if (definition instanceof TerminalWorkspace.Pane) {
            if (position[0] >= sessions.size())
                throw new IllegalArgumentException("Not enough sessions for terminal pane tree");
            return new Leaf(sessions.get(position[0]++));
        }
        TerminalWorkspace.Split saved = (TerminalWorkspace.Split) definition;
        Split split = new Split();
        split.orientation = TerminalWorkspace.Split.VERTICAL.equals(saved.orientation)
            ? LinearLayout.VERTICAL : LinearLayout.HORIZONTAL;
        split.weightA = saved.weightA;
        split.weightB = saved.weightB;
        split.a = restoreWorkspaceNode(saved.a, sessions, position);
        split.b = restoreWorkspaceNode(saved.b, sessions, position);
        split.a.parent = split;
        split.b.parent = split;
        return split;
    }

    /**
     * Serialize one window's complete pane topology. Terminal processes themselves remain owned by
     * {@code TermuxService}; their stable handles reconnect these leaves after activity recreation.
     */
    @NonNull
    public Bundle saveWindow(@NonNull Window window) {
        Bundle state = new Bundle();
        state.putBundle(STATE_WINDOW_ROOT, saveNode(withoutLinux(window.root)));
        TerminalSession active = windowActiveSession(window);
        if (active != null) state.putString(STATE_WINDOW_ACTIVE, active.mHandle);
        if (window.layoutPolicy != null) state.putString(STATE_WINDOW_LAYOUT, window.layoutPolicy);
        if (window.name != null) state.putString(STATE_WINDOW_NAME, window.name);
        if (window.focusShareH > 0f) state.putFloat(STATE_WINDOW_FOCUS_SHARE_H, window.focusShareH);
        if (window.focusShareV > 0f) state.putFloat(STATE_WINDOW_FOCUS_SHARE_V, window.focusShareV);
        if (!window.floating.isEmpty()) {
            ArrayList<Bundle> floats = new ArrayList<>();
            for (Leaf leaf : window.floating) {
                Bundle floatState = new Bundle();
                floatState.putString(STATE_NODE_SESSION, leaf.session.mHandle);
                RectF frac = leaf.floatFrac != null ? leaf.floatFrac : defaultFloatFrac(0);
                floatState.putFloat(STATE_FLOAT_LEFT, frac.left);
                floatState.putFloat(STATE_FLOAT_TOP, frac.top);
                floatState.putFloat(STATE_FLOAT_WIDTH, frac.width());
                floatState.putFloat(STATE_FLOAT_HEIGHT, frac.height());
                RectF restore = leaf.floatRestoreFrac;
                if (restore != null) {
                    floatState.putFloat(STATE_FLOAT_RESTORE_LEFT, restore.left);
                    floatState.putFloat(STATE_FLOAT_RESTORE_TOP, restore.top);
                    floatState.putFloat(STATE_FLOAT_RESTORE_WIDTH, restore.width());
                    floatState.putFloat(STATE_FLOAT_RESTORE_HEIGHT, restore.height());
                }
                if (leaf.fontSize > 0) floatState.putInt(STATE_NODE_FONT_SIZE, leaf.fontSize);
                if (FontCompactPolicy.isCompact(leaf.compactReturn))
                    floatState.putInt(STATE_NODE_COMPACT_RETURN, leaf.compactReturn);
                floats.add(floatState);
            }
            state.putParcelableArrayList(STATE_WINDOW_FLOATS, floats);
        }
        return state;
    }

    /**
     * Restore a pane window against the still-running service sessions. Missing/finished leaves are
     * pruned; a window is discarded only when none of its terminals still exist.
     */
    @Nullable
    public Window restoreWindow(@Nullable Bundle state,
                                @NonNull Map<String, TerminalSession> sessionsByHandle) {
        if (state == null) return null;
        Node root = restoreNode(state.getBundle(STATE_WINDOW_ROOT), sessionsByHandle);
        List<Leaf> floats = restoreFloatLeaves(
            state.getParcelableArrayList(STATE_WINDOW_FLOATS), root, sessionsByHandle);
        if (root == null && floats.isEmpty()) return null;
        Window window;
        if (root == null) {
            // Every tiled terminal is gone but a float survives: promote it, because a window
            // whose tree is empty cannot be rendered or split into.
            Leaf promoted = floats.remove(0);
            promoted.floatFrac = null;
            window = new Window(promoted);
        } else {
            root.parent = null;
            window = new Window(firstLeaf(root));
            window.root = root;
        }
        window.floating.addAll(floats);
        String activeHandle = state.getString(STATE_WINDOW_ACTIVE);
        TerminalSession activeSession = activeHandle == null ? null : sessionsByHandle.get(activeHandle);
        Leaf active = activeSession == null ? null : findLeafInWindow(window, activeSession);
        if (active != null) window.active = active;
        // Only accept a layout this build still knows; a stale or hand-edited name must leave the
        // window manually managed rather than wedge reapply on every later split.
        String layout = state.getString(STATE_WINDOW_LAYOUT);
        if (layout != null && isKnownLayout(layout)) window.layoutPolicy = layout;
        window.name = TerminalNamePolicy.normalizeWindowTitle(state.getString(STATE_WINDOW_NAME));
        window.focusShareH = restoredFocusShare(state.getFloat(STATE_WINDOW_FOCUS_SHARE_H, 0f));
        window.focusShareV = restoredFocusShare(state.getFloat(STATE_WINDOW_FOCUS_SHARE_V, 0f));
        mWindows.add(window);
        return window;
    }

    /**
     * A Home float's state across an activity recreate, keyed by its shell's handle: its page,
     * whether it is minimised, its name and pane zoom, and its shape in the orientation it was
     * laid out in and in the other one it remembers. The shell itself stays in the service.
     */
    @NonNull
    public Bundle saveHomeFloat(@NonNull Window window) {
        Bundle state = new Bundle();
        Leaf leaf = window.active;
        if (leaf == null) return state;
        state.putString(STATE_NODE_SESSION, leaf.session.mHandle);
        state.putInt(STATE_HOME_FLOAT_PAGE, Math.max(0, window.homePage()));
        state.putBoolean(STATE_HOME_FLOAT_MINIMISED, window.minimised);
        if (window.name != null) state.putString(STATE_WINDOW_NAME, window.name);
        if (leaf.fontSize > 0) state.putInt(STATE_NODE_FONT_SIZE, leaf.fontSize);
        if (FontCompactPolicy.isCompact(leaf.compactReturn))
            state.putInt(STATE_NODE_COMPACT_RETURN, leaf.compactReturn);
        Boolean laidOut = leaf.shapeMemory == null ? null : leaf.shapeMemory.orientation();
        boolean landscape = laidOut != null ? laidOut : isLandscapeScreen();
        state.putBoolean(STATE_HOME_FLOAT_LANDSCAPE, landscape);
        RectF frac = leaf.floatFrac;
        if (frac != null) {
            state.putFloat(STATE_FLOAT_LEFT, frac.left);
            state.putFloat(STATE_FLOAT_TOP, frac.top);
            state.putFloat(STATE_FLOAT_WIDTH, frac.width());
            state.putFloat(STATE_FLOAT_HEIGHT, frac.height());
        }
        RectF restore = leaf.floatRestoreFrac;
        if (restore != null) {
            state.putFloat(STATE_FLOAT_RESTORE_LEFT, restore.left);
            state.putFloat(STATE_FLOAT_RESTORE_TOP, restore.top);
            state.putFloat(STATE_FLOAT_RESTORE_WIDTH, restore.width());
            state.putFloat(STATE_FLOAT_RESTORE_HEIGHT, restore.height());
        }
        RectF other = leaf.shapeMemory == null ? null : leaf.shapeMemory.remembered(!landscape);
        if (other != null) {
            state.putFloat(STATE_HOME_FLOAT_OTHER_LEFT, other.left);
            state.putFloat(STATE_HOME_FLOAT_OTHER_TOP, other.top);
            state.putFloat(STATE_HOME_FLOAT_OTHER_WIDTH, other.width());
            state.putFloat(STATE_HOME_FLOAT_OTHER_HEIGHT, other.height());
        }
        return state;
    }

    /**
     * Counterpart of {@link #saveHomeFloat}: the float comes back around its still-running shell,
     * on its page (the last one if its page is gone), minimised if it was, at the shape it had.
     * A turn while the activity was away is met as a live turn meets it: the shape remembered
     * for the new orientation, else the float as it was. Built as Saved sessions build a float
     * ({@link #newWorkspaceHomeFloat}), with the shell already there. Null when the shell is gone
     * or already in a window, or there is no Home page to float over; the host then adopts the
     * shell as a window of the row.
     */
    @Nullable
    public Window restoreHomeFloat(@Nullable Bundle state,
                                   @NonNull Map<String, TerminalSession> sessionsByHandle,
                                   int homeCount) {
        if (state == null) return null;
        TerminalSession session = sessionsByHandle.get(state.getString(STATE_NODE_SESSION));
        if (session == null || windowOf(session) != null) return null;
        int page = HomeFloatPolicy.restoredPage(state.getInt(STATE_HOME_FLOAT_PAGE, 0), homeCount);
        if (page < 0) return null;
        boolean laidOutLandscape = state.getBoolean(STATE_HOME_FLOAT_LANDSCAPE, isLandscapeScreen());
        TerminalWorkspace.FloatShape live = savedShape(stateFrac(state, STATE_FLOAT_LEFT,
            STATE_FLOAT_TOP, STATE_FLOAT_WIDTH, STATE_FLOAT_HEIGHT));
        TerminalWorkspace.FloatShape other = savedShape(stateFrac(state, STATE_HOME_FLOAT_OTHER_LEFT,
            STATE_HOME_FLOAT_OTHER_TOP, STATE_HOME_FLOAT_OTHER_WIDTH, STATE_HOME_FLOAT_OTHER_HEIGHT));
        boolean turned = laidOutLandscape != isLandscapeScreen();
        // Turned with nothing remembered for the new orientation: the float keeps its shape, as a
        // live turn into an orientation it was never shaped in keeps it.
        boolean keepsLiveShape = !turned || other == null;
        TerminalWorkspace.FloatShape now = keepsLiveShape ? live : other;
        TerminalWorkspace.FloatShape left = turned ? live : other;
        boolean landscapeNow = isLandscapeScreen();
        TerminalWorkspace.Window definition = new TerminalWorkspace.Window(0,
            new TerminalWorkspace.Pane(null, session.mSessionName, null), null,
            state.getString(STATE_WINDOW_NAME), new TerminalWorkspace.HomeFloat(homePageIdAt(page),
                state.getBoolean(STATE_HOME_FLOAT_MINIMISED, false),
                landscapeNow ? left : now, landscapeNow ? now : left));
        Window window = newWorkspaceHomeFloat(definition,
            java.util.Collections.singletonList(session), page);
        Leaf leaf = window.active;
        if (leaf != null) {
            leaf.fontSize = Math.max(0, state.getInt(STATE_NODE_FONT_SIZE, 0));
            leaf.compactReturn = FontCompactPolicy.restore(
                state.getInt(STATE_NODE_COMPACT_RETURN, FontCompactPolicy.NOT_COMPACT));
            RectF restore = stateFrac(state, STATE_FLOAT_RESTORE_LEFT, STATE_FLOAT_RESTORE_TOP,
                STATE_FLOAT_RESTORE_WIDTH, STATE_FLOAT_RESTORE_HEIGHT);
            // Maximised, it stays so: its Restore returns to the shape it had before.
            if (keepsLiveShape && restore != null)
                leaf.floatRestoreFrac = sanitizedFloatFrac(restore.left, restore.top,
                    restore.width(), restore.height());
        }
        return window;
    }

    /** The fractions saved under these keys, or null when one is missing. */
    @Nullable
    private static RectF stateFrac(@NonNull Bundle state, @NonNull String left, @NonNull String top,
                                   @NonNull String width, @NonNull String height) {
        if (!state.containsKey(left) || !state.containsKey(top) || !state.containsKey(width)
            || !state.containsKey(height)) return null;
        float l = state.getFloat(left), t = state.getFloat(top);
        return new RectF(l, t, l + state.getFloat(width), t + state.getFloat(height));
    }

    private static float restoredFocusShare(float share) {
        return share >= 0.5f && share <= 0.82f ? share : 0f;
    }

    @NonNull
    private Bundle saveNode(@NonNull Node node) {
        Bundle state = new Bundle();
        if (node instanceof Leaf) {
            state.putInt(STATE_NODE_TYPE, NODE_LEAF);
            state.putString(STATE_NODE_SESSION, ((Leaf) node).session.mHandle);
            if (((Leaf) node).fontSize > 0)
                state.putInt(STATE_NODE_FONT_SIZE, ((Leaf) node).fontSize);
            if (FontCompactPolicy.isCompact(((Leaf) node).compactReturn))
                state.putInt(STATE_NODE_COMPACT_RETURN, ((Leaf) node).compactReturn);
            return state;
        }
        Split split = (Split) node;
        state.putInt(STATE_NODE_TYPE, NODE_SPLIT);
        state.putInt(STATE_NODE_ORIENTATION, split.orientation);
        state.putFloat(STATE_NODE_WEIGHT_A, split.weightA);
        state.putFloat(STATE_NODE_WEIGHT_B, split.weightB);
        state.putBundle(STATE_NODE_A, saveNode(split.a));
        state.putBundle(STATE_NODE_B, saveNode(split.b));
        return state;
    }

    @Nullable
    private Node restoreNode(@Nullable Bundle state,
                             @NonNull Map<String, TerminalSession> sessionsByHandle) {
        if (state == null) return null;
        if (state.getInt(STATE_NODE_TYPE, NODE_LEAF) == NODE_LEAF) {
            TerminalSession session = sessionsByHandle.get(state.getString(STATE_NODE_SESSION));
            // A terminal may appear only once across the restored tree set.
            if (session == null || windowOf(session) != null) return null;
            Leaf leaf = new Leaf(session);
            leaf.fontSize = Math.max(0, state.getInt(STATE_NODE_FONT_SIZE, 0));
            leaf.compactReturn = FontCompactPolicy.restore(
                state.getInt(STATE_NODE_COMPACT_RETURN, FontCompactPolicy.NOT_COMPACT));
            return leaf;
        }
        Node a = restoreNode(state.getBundle(STATE_NODE_A), sessionsByHandle);
        Node b = restoreNode(state.getBundle(STATE_NODE_B), sessionsByHandle);
        if (a == null) return b;
        if (b == null) return a;
        Split split = new Split();
        split.orientation = state.getInt(STATE_NODE_ORIENTATION, LinearLayout.HORIZONTAL);
        split.weightA = state.getFloat(STATE_NODE_WEIGHT_A, 1f);
        split.weightB = state.getFloat(STATE_NODE_WEIGHT_B, 1f);
        if (split.weightA <= 0f || split.weightB <= 0f) {
            split.weightA = 1f;
            split.weightB = 1f;
        }
        split.a = a;
        split.b = b;
        a.parent = split;
        b.parent = split;
        return split;
    }

    /** Rebuild floating leaves from saved state, dropping dead or already-claimed terminals. */
    @NonNull
    private List<Leaf> restoreFloatLeaves(@Nullable ArrayList<Bundle> floatStates,
                                          @Nullable Node root,
                                          @NonNull Map<String, TerminalSession> sessionsByHandle) {
        List<Leaf> floats = new ArrayList<>();
        if (floatStates == null) return floats;
        for (Bundle floatState : floatStates) {
            if (floatState == null) continue;
            TerminalSession session = sessionsByHandle.get(floatState.getString(STATE_NODE_SESSION));
            if (session == null || windowOf(session) != null
                || (root != null && findLeafIn(root, session) != null)) continue;
            Leaf leaf = new Leaf(session);
            leaf.floatFrac = sanitizedFloatFrac(
                floatState.getFloat(STATE_FLOAT_LEFT, Float.NaN),
                floatState.getFloat(STATE_FLOAT_TOP, Float.NaN),
                floatState.getFloat(STATE_FLOAT_WIDTH, Float.NaN),
                floatState.getFloat(STATE_FLOAT_HEIGHT, Float.NaN));
            if (floatState.containsKey(STATE_FLOAT_RESTORE_LEFT)) {
                leaf.floatRestoreFrac = sanitizedFloatFrac(
                    floatState.getFloat(STATE_FLOAT_RESTORE_LEFT, Float.NaN),
                    floatState.getFloat(STATE_FLOAT_RESTORE_TOP, Float.NaN),
                    floatState.getFloat(STATE_FLOAT_RESTORE_WIDTH, Float.NaN),
                    floatState.getFloat(STATE_FLOAT_RESTORE_HEIGHT, Float.NaN));
            }
            leaf.fontSize = Math.max(0, floatState.getInt(STATE_NODE_FONT_SIZE, 0));
            leaf.compactReturn = FontCompactPolicy.restore(
                floatState.getInt(STATE_NODE_COMPACT_RETURN, FontCompactPolicy.NOT_COMPACT));
            floats.add(leaf);
        }
        return floats;
    }

    /** Fractional bounds from persisted values, falling back to the default when corrupt. */
    @NonNull
    private RectF sanitizedFloatFrac(float left, float top, float width, float height) {
        if (!Float.isFinite(left) || !Float.isFinite(top)
            || !Float.isFinite(width) || !Float.isFinite(height)
            || width <= 0f || height <= 0f) return defaultFloatFrac(0);
        return new RectF(left, top, left + width, top + height);
    }

    /**
     * Whether a pane is maximised. Its tab stays out while it is: the tab is the way back.
     */
    private boolean isMaximized() {
        return mMaximizedLeaf != null;
    }

    /** Redraws the corner tab, whose minimal-mode glyph is read from the host as it draws. */
    public void invalidateControls() {
        mInteractionOverlay.applyControlActions();
        mInteractionOverlay.invalidate();
    }

    /** Make {@code w} the visible window and render its pane tree. */
    public void showWindow(Window w) {
        if (w == null) return;
        Trace.beginSection("Panes.showWindow");
        try {
            doShowWindow(w);
        } finally {
            Trace.endSection();
        }
    }

    /**
     * {@link #showWindow}, for a released window swipe {@code steps} away: when {@code w} stands
     * live beside the host, the slot it came from is left empty until
     * {@link #releaseHeldNeighbour}. The window beyond it would stand there one width past the
     * arriving one, off screen for the whole settle, and building and laying out its tree is
     * work the release frame does not need.
     */
    public void showWindowAfterStep(Window w, int steps) {
        if (w == null) return;
        mHeldNeighbourSlot = isLiveNeighbour(w)
            ? com.termux.app.wall.LiveNeighbourPolicy.heldSlotAfterStep(steps) : -1;
        showWindow(w);
    }

    /**
     * Builds the neighbour {@link #showWindowAfterStep} left out, once the step's settle is over.
     * Nothing to do when none is held (a drag since has rebuilt both).
     */
    public void releaseHeldNeighbour() {
        if (mHeldNeighbourSlot < 0) return;
        mHeldNeighbourSlot = -1;
        Trace.beginSection("Panes.releaseHeldNeighbour");
        try {
            syncNeighbours();
        } finally {
            Trace.endSection();
        }
    }

    /** The neighbour slot a released step left empty ({@link #showWindowAfterStep}), or -1. */
    private int mHeldNeighbourSlot = -1;

    private void doShowWindow(@NonNull Window w) {
        // A Home float is drawn over its Home page, never in the pane host: showing one is
        // focusing it there.
        if (w.isHomeFloat()) {
            focusHomeFloat(w);
            return;
        }
        // A different window is different content: a cursor flight or ghost captured against the
        // outgoing one would finish over panes it never belonged to. The focusSession() that
        // follows a window switch is also refused a flight — its geometry belongs to a tree that
        // has just been rebuilt, and the window arrival already carries the movement.
        if (mActiveWindow != w) {
            mMotionOverlay.clearMotion();
            mSuppressNextCursorFlight = true;
        }
        boolean switched = mActiveWindow != w;
        Window previous = mActiveWindow;
        setActiveWindow(w);
        if (LAYOUT_STACK.equals(w.layoutPolicy) && w.active != null) {
            // Stack lives in the foreground-presentation field, not the tree, so re-entering a
            // stacked window must re-establish it or the policy silently shows every pane.
            mMaximizedLeaf = w.active;
        } else if (mMaximizedLeaf != null && findLeafIn(w.root, mMaximizedLeaf.session) == null) {
            mMaximizedLeaf = null;
        }
        // A live neighbour is promoted: its tree, already laid out at the host's size beside
        // it, becomes the host's, and the window leaving takes its place on the other side.
        if (switched) {
            Trace.beginSection("Panes.adoptNeighbour");
            try {
                adoptNeighbourTree(w, previous);
            } finally {
                Trace.endSection();
            }
        }
        render();
        // The wall's travel cover belongs to the window in front: one taken while the window that
        // left was in front (a chip on Home starts the slide before it shows its window) stays on
        // that window's frames, and the settle's 0 reaches only this one, so the left window
        // would come back clipped by the dock it travelled from. It moves here.
        if (switched) moveTravelCoverToActiveWindow();
        // A hidden window's panes drop any resize that settled while they were off screen
        // (setAllPaneSizeUpdatesPaused), and coming back at the same pixel size raises no
        // onSizeChanged. Re-measure them so the PTY matches what is on screen. A promoted
        // neighbour stood at this size all along, so the re-measure finds its grid fitting.
        if (switched) refreshPaneSizes();
        Trace.beginSection("Panes.activePaneChanged");
        try {
            activePaneChanged();
        } finally {
            Trace.endSection();
        }
    }

    // --- Live neighbour windows (LiveNeighbourPolicy) ---

    /** The containers the adjacent windows' trees are kept in, previous then next. */
    private final FrameLayout[] mNeighbourContainers = new FrameLayout[2];
    /** The window each container holds the tree of, or null. */
    private final Window[] mNeighbourWindows = new Window[2];

    /**
     * The container for the live neighbour on {@code side}; the wall owns where it stands
     * ({@code PaneWallLayout#setInnerNeighbourViews}). It is never this host's child: the host's
     * children past the first are rebuilt by every render.
     */
    @NonNull
    public FrameLayout neighbourContainer(int side) {
        int slot = com.termux.app.wall.LiveNeighbourPolicy.slotOf(side);
        FrameLayout container = mNeighbourContainers[slot];
        if (container == null) {
            container = new FrameLayout(mHostView.getContext());
            container.setClipChildren(false);
            container.setClipToPadding(false);
            container.setVisibility(View.GONE);
            mNeighbourContainers[slot] = container;
        }
        return container;
    }

    /** Whether {@code w}'s tree stands ready in a neighbour container now. */
    public boolean isLiveNeighbour(@Nullable Window w) {
        return w != null && neighbourSlotOf(w) >= 0;
    }

    private int neighbourSlotOf(@NonNull Window w) {
        for (int slot = 0; slot < 2; slot++) {
            FrameLayout container = mNeighbourContainers[slot];
            if (mNeighbourWindows[slot] == w && container != null
                && container.getChildCount() > 0) return slot;
        }
        return -1;
    }

    /**
     * Re-choose and rebuild the windows beside the one in front from the host's row
     * ({@link Host#liveNeighbourWindow}): the wall asks as a drag begins, so a row reordered,
     * a window closed or the setting switched since is caught before anything is shown.
     */
    public void refreshNeighbourWindows() {
        mHeldNeighbourSlot = -1;
        syncNeighbours();
    }

    /** Let go of both neighbours' trees (memory pressure); the next drag builds them again. */
    public void dropNeighbourWindows() {
        mHeldNeighbourSlot = -1;
        for (int slot = 0; slot < 2; slot++) clearNeighbour(slot);
    }

    private void syncNeighbours() {
        Trace.beginSection("Panes.syncNeighbours");
        try {
            doSyncNeighbours();
        } finally {
            Trace.endSection();
        }
    }

    private void doSyncNeighbours() {
        for (int slot = 0; slot < 2; slot++) {
            if (mNeighbourContainers[slot] == null) continue;
            // Left empty by a released step until its settle is over (showWindowAfterStep).
            if (slot == mHeldNeighbourSlot) continue;
            Window w = mHost.liveNeighbourWindow(com.termux.app.wall.LiveNeighbourPolicy.sideOf(slot));
            if (w == null || w == mActiveWindow || w.isHomeFloat() || w.root == null) {
                clearNeighbour(slot);
            } else {
                buildNeighbour(slot, w);
            }
        }
    }

    /** What a window shows as its tiled tree: its focused pane alone under Stack. */
    @NonNull
    private static Node shownTreeOf(@NonNull Window w) {
        return LAYOUT_STACK.equals(w.layoutPolicy) && w.active != null ? w.active : w.root;
    }

    private void buildNeighbour(int slot, @NonNull Window w) {
        FrameLayout container = mNeighbourContainers[slot];
        int other = 1 - slot;
        // A window never stands on both sides.
        if (mNeighbourWindows[other] == w) clearNeighbour(other);
        if (mNeighbourWindows[slot] != null && mNeighbourWindows[slot] != w) clearNeighbour(slot);
        Node node = shownTreeOf(w);
        View existing = container.getChildCount() > 0 ? container.getChildAt(0) : null;
        View built = reconcile(existing, node);
        // The split containers this registered are not the host's; the host's dividers and
        // hit tests read that map.
        forgetSplitLayouts(node);
        // A neighbour's panes follow the size its container is laid out at, as the window in
        // front does: the container is GONE at rest but the wall lays it out at the
        // Terminal page's size then too, so a keyboard or chrome change resizes its shells at
        // rest and a crossing finds them fitting. Under a host resize every pane is held; its end
        // resumes these with the panes on screen (setAllPaneSizeUpdatesPaused).
        for (Leaf leaf : leavesOf(node)) {
            TerminalView view = mPaneViews.get(leaf.session);
            if (view != null && mHostSurfaceResizeDepth > 0) view.setTerminalSizeUpdatesPaused(true, false);
            PaneContentFrame frame = frameOf(leaf);
            if (frame != null) frame.setTravelBottomInsetPx(0);
        }
        if (built != existing) {
            container.removeAllViews();
            container.addView(built, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        }
        mNeighbourWindows[slot] = w;
        dressNeighbourFrames(w, container);
    }

    private void forgetSplitLayouts(@NonNull Node node) {
        if (!(node instanceof Split)) return;
        mSplitLayouts.remove(node);
        forgetSplitLayouts(((Split) node).a);
        forgetSplitLayouts(((Split) node).b);
    }

    /**
     * Empty a neighbour container. Its panes are left detached, as any window not in front
     * holds them, and take size updates again without the size the container gave them.
     */
    private void clearNeighbour(int slot) {
        FrameLayout container = mNeighbourContainers[slot];
        Window w = mNeighbourWindows[slot];
        mNeighbourWindows[slot] = null;
        if (container != null && container.getChildCount() > 0) container.removeAllViews();
        if (w == null || w == mActiveWindow) return;
        resumeNeighbourSizeUpdates(w);
    }

    private void resumeNeighbourSizeUpdates(@NonNull Window w) {
        // Under a host resize every pane is held; its end resumes them.
        if (mHostSurfaceResizeDepth > 0) return;
        for (Leaf leaf : leavesOf(w.root)) {
            TerminalView view = mPaneViews.get(leaf.session);
            if (view != null) view.resumeTerminalSizeUpdatesDiscardingPending();
        }
    }

    /** The container holding {@code view}'s pane, when it is a live neighbour's; else null. */
    @Nullable
    private FrameLayout neighbourContainerOf(@NonNull TerminalView view) {
        for (int slot = 0; slot < 2; slot++) {
            Window w = mNeighbourWindows[slot];
            if (w == null) continue;
            for (Leaf leaf : leavesOf(w.root))
                if (mPaneViews.get(leaf.session) == view) return mNeighbourContainers[slot];
        }
        return null;
    }

    /** Whether {@code frame} sits in a neighbour container. */
    private boolean isInNeighbourContainer(@NonNull View frame) {
        android.view.ViewParent parent = frame.getParent();
        while (parent instanceof View) {
            if (parent == mNeighbourContainers[0] || parent == mNeighbourContainers[1]) return true;
            if (parent == mHostView) return false;
            parent = parent.getParent();
        }
        return false;
    }

    /**
     * {@code arriving} was standing live beside the host: its tree moves into the host as it
     * is, laid out at the same size, and the host's tree ({@code leaving}'s) moves into the
     * container on the other side, where the leaving window now stands. False when
     * {@code arriving} was not live; the render then builds it as before.
     */
    private boolean adoptNeighbourTree(@NonNull Window arriving, @Nullable Window leaving) {
        int slot = neighbourSlotOf(arriving);
        if (slot < 0) return false;
        FrameLayout container = mNeighbourContainers[slot];
        View tree = container.getChildAt(0);
        container.removeView(tree);
        mNeighbourWindows[slot] = null;
        View old = mHostView.getChildCount() > 0 ? mHostView.getChildAt(0) : null;
        int other = 1 - slot;
        FrameLayout opposite = mNeighbourContainers[other];
        Window displaced = mNeighbourWindows[other];
        if (opposite != null && opposite.getChildCount() > 0) opposite.removeAllViews();
        mNeighbourWindows[other] = null;
        if (displaced != null && displaced != leaving) resumeNeighbourSizeUpdates(displaced);
        if (old != null) {
            mHostView.removeView(old);
            if (opposite != null && leaving != null && !leaving.isHomeFloat() && leaving.root != null) {
                opposite.addView(old, new FrameLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
                mNeighbourWindows[other] = leaving;
            }
        }
        mHostView.addView(tree, 0, new FrameLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        // In front now. Its panes were laid out at the host's size in their container and already
        // sent it, so showWindow's re-measure finds the grid fitting; a held size (none outside a
        // host resize) is dropped rather than sent at the landing.
        if (mHostSurfaceResizeDepth == 0) {
            for (Leaf leaf : leavesOf(arriving.root)) {
                TerminalView view = mPaneViews.get(leaf.session);
                if (view != null) view.resumeTerminalSizeUpdatesDiscardingPending();
            }
        }
        return true;
    }

    @Nullable public Window activeWindow() { return mActiveWindow; }

    /** Told after the active window changed (a window step, one opened or closed). */
    public void setOnActiveWindowChanged(@Nullable Runnable listener) {
        mOnActiveWindowChanged = listener;
    }

    private void setActiveWindow(@Nullable Window w) {
        if (mActiveWindow == w) return;
        mActiveWindow = w;
        Runnable listener = mOnActiveWindowChanged;
        if (listener != null) listener.run();
    }

    /** The window whose tree or floats contain {@code shell}, or null. */
    @Nullable public Window windowOf(@Nullable TerminalSession shell) {
        if (shell == null) return null;
        for (Window w : mWindows)
            for (Leaf leaf : allLeavesOf(w))
                if (leaf.session == shell) return w;
        return null;
    }

    /**
     * The tiled pane of the window on screen whose bottom border is at {@code x}, in the pane
     * host's own pixels ({@link com.termux.app.wall.PaneEdges}): its frame's {@code left, right,
     * bottom}, as laid out. Panes off the host (a maximised pane's siblings) are not candidates.
     */
    public boolean bottomPaneEdgeAt(float x, @NonNull float[] out) {
        if (mActiveWindow == null) return false;
        List<RectF> frames = new ArrayList<>();
        for (Leaf leaf : leavesOf(mActiveWindow.root)) {
            View frame = frameOf(leaf);
            if (frame == null || frame.getWidth() <= 0 || frame.getHeight() <= 0) continue;
            float left = frame.getLeft();
            float top = frame.getTop();
            android.view.ViewParent parent = frame.getParent();
            while (parent instanceof View && parent != mHostView) {
                View view = (View) parent;
                left += view.getLeft() - view.getScrollX();
                top += view.getTop() - view.getScrollY();
                parent = view.getParent();
            }
            if (parent != mHostView) continue;
            frames.add(new RectF(left, top, left + frame.getWidth(), top + frame.getHeight()));
        }
        return com.termux.app.wall.PaneEdges.pick(frames, x, out);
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
            removeFloatContainer(leaf);
            detachPaneView(leaf.session);
        }
        mWindows.remove(w);
        if (mHomeFloats.remove(w)) {
            if (mFocusedHomeFloat == w) {
                mFocusedHomeFloat = null;
                activePaneChanged();
                mHost.onHomeFloatFocusClosed();
            }
            mHost.onHomeFloatsChanged();
        }
        if (mHostedFloats.remove(w)) {
            // Its widget lets go of it: no lift left on the widget, no container in its slot.
            HostedFloatContainer container = mHostedContainers.remove(w);
            if (container != null) container.leaveSlot();
            if (mFocusedHomeFloat == w) {
                mFocusedHomeFloat = null;
                activePaneChanged();
                mHost.onHomeFloatFocusClosed();
            }
        }
        if (mActiveWindow == w) {
            setActiveWindow(null);
            mMaximizedLeaf = null;
        }
        return sessions;
    }

    // --- Queries ---

    @Nullable public TerminalSession getActiveSession() {
        // A focused Home float takes the keyboard: it is the pane typing reaches.
        Window focusedFloat = mFocusedHomeFloat;
        if (focusedFloat != null && focusedFloat.active != null) return focusedFloat.active.session;
        return activeSessionOf(mActiveWindow);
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

    /** Help also dismisses the maximised pane's normally persistent tab. */
    public void dismissControlsForHelp() {
        mInteractionOverlay.dismissControlsForHelp();
    }

    /**
     * The ? of the corner tab that is up, in screen coordinates, or false when no tab is showing.
     * The tab draws its buttons rather than laying them out as views, so nothing outside this
     * controller can find that one.
     */
    public boolean helpButtonRectOnScreen(@NonNull android.graphics.Rect out) {
        return mInteractionOverlay.helpButtonRectOnScreen(out);
    }

    @Nullable public TerminalView getActivePaneView() {
        TerminalSession s = getActiveSession();
        return s == null ? null : mPaneViews.get(s);
    }

    /** Every pane view that exists, shown or not (a Trmx tile that is not in focus has one too). */
    public List<TerminalView> allPaneViews() {
        return new ArrayList<>(mPaneViews.values());
    }

    /** All pane views currently rendered (tiled and floating leaves of the active window). */
    public List<TerminalView> getVisiblePaneViews() {
        List<TerminalView> out = new ArrayList<>();
        if (mActiveWindow == null) return out;
        if (mMaximizedLeaf != null) {
            TerminalView view = mPaneViews.get(mMaximizedLeaf.session);
            if (view != null) out.add(view);
            return out;
        }
        for (Leaf leaf : allLeavesOf(mActiveWindow))
            if (mPaneViews.containsKey(leaf.session)) out.add(mPaneViews.get(leaf.session));
        return out;
    }

    /**
     * Leaves of the active window's tiled tree, floats excluded; a maximized pane counts as one.
     *
     * <p>Deliberately separate from {@link #getVisiblePaneViews()}, which fans font, size and
     * keyboard changes out and must include floats. This is the count that decides who owns the
     * frame line, and a float must not change that: flipping the pane inset resizes the tiled
     * TerminalView, which reflows its PTY and resets the scroll position — the visible jump when the
     * scratchpad appears.
     *
     * <p>Never less than one, which covers the float-only window (root == null) that dropping the
     * last tiled shell can produce.
     */
    public int tiledPaneCount() {
        if (mActiveWindow == null) return 1;
        if (mMaximizedLeaf != null) return 1;
        return Math.max(1, leavesOf(mActiveWindow.root).size());
    }

    /**
     * The view of the one tiled pane, when the active window tiles exactly one (a maximized pane
     * counts): the pane whose bottom edge is the host's, so a host resize is its resize alone.
     * Null with a split, where each tile's share of the change is the tiling's to know.
     */
    @Nullable public TerminalView soleTiledPaneView() {
        if (mActiveWindow == null) return null;
        if (mMaximizedLeaf != null) return mPaneViews.get(mMaximizedLeaf.session);
        List<Leaf> leaves = leavesOf(mActiveWindow.root);
        return leaves.size() == 1 ? mPaneViews.get(leaves.get(0).session) : null;
    }

    /** Re-measure every visible pane once layout settles. Returning from another app can leave the
     *  panes measured against a stale (tiny) host size; posting updateSize after the next layout
     *  pass recomputes rows/cols against the restored full size. While any lease holds the grid
     *  (the return hold among them) the posted updateSize only marks the pane pending, and the
     *  lease's release sends the one size. */
    public void refreshPaneSizes() {
        for (TerminalView v : getVisiblePaneViews())
            v.post(v::updateSize);
        for (TerminalView v : shownHomeFloatPaneViews())
            v.post(v::updateSize);
        for (TerminalView v : shownHostedFloatPaneViews())
            v.post(v::updateSize);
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
        for (Window w : mHomeFloats) {
            Leaf leaf = w.active;
            FloatingPaneContainer container = leaf == null ? null : mHomeFloatContainers.get(leaf);
            TerminalView view = leaf == null ? null : mPaneViews.get(leaf.session);
            if (container != null && view != null && container.getVisibility() == View.VISIBLE)
                out.add(view);
        }
        return out;
    }

    /** Hands the grid's pause to {@code geometry} for the transitions this controller drives. */
    public void setGeometryScheduler(@Nullable GeometryScheduler geometry) {
        mGeometry = geometry;
    }

    /** The pane glass slabs whose veil a drag is holding; see {@link #holdPaneVeils}. */
    private final Set<PaneGlassBackdropView> mHeldVeils = new HashSet<>();

    /**
     * Hold the veil (text ink against the wallpaper) of {@code only}'s pane glass, or of every
     * pane's when {@code only} is null, so a drag that moves or resizes panes does not re-solve
     * it per move. The frost keeps tracking. Paired with {@link #releasePaneVeils}.
     */
    private void holdPaneVeils(@Nullable TerminalSession only) {
        for (Map.Entry<TerminalSession, PaneContentFrame> entry : mPaneFrames.entrySet()) {
            if (only != null && entry.getKey() != only) continue;
            View glass = entry.getValue().findViewById(R.id.terminal_pane_glass);
            if (!(glass instanceof PaneGlassBackdropView)) continue;
            PaneGlassBackdropView backdrop = (PaneGlassBackdropView) glass;
            if (mHeldVeils.add(backdrop)) backdrop.setVeilHeld(true);
        }
    }

    /** Let every held veil follow its pane again, once; idempotent. */
    private void releasePaneVeils() {
        if (mHeldVeils.isEmpty()) return;
        List<PaneGlassBackdropView> held = new ArrayList<>(mHeldVeils);
        mHeldVeils.clear();
        for (PaneGlassBackdropView backdrop : held) backdrop.setVeilHeld(false);
    }

    /**
     * The grid's pause over one transition this controller drives, released once: through the
     * scheduler, so it resizes with anything else moving the host, or directly without one.
     */
    private final class GridHold {
        @Nullable private final GeometryScheduler mOwner = mGeometry;
        @Nullable private final GeometryScheduler.Transition mTransition;
        private boolean mReleased;

        GridHold() {
            mTransition = mOwner == null ? null
                : mOwner.begin(GeometryScheduler.Reason.DIVIDER, false, false);
            if (mTransition == null) beginHostSurfaceResize();
        }

        /** Ends the transition; the panes resize once its layout lands. */
        void release() {
            if (mReleased) return;
            mReleased = true;
            if (mOwner != null) mOwner.settle(mTransition, false);
            else finishHostSurfaceResizeKeepingBottom();
        }
    }

    /**
     * The grid's pause over a finger drag that resizes panes (a split divider, a floating pane's
     * corner): held while the finger moves, resized each time it pauses ({@link DragResizePause})
     * and once more at the lift if it moved since. A pause ends the hold through the same
     * {@link GridHold#release} every hold ends with, so the pending size still lands after the
     * final layout pass; the next move opens a new one.
     */
    private final class PausedDragHold {
        @Nullable private GridHold mHold;
        @Nullable private View mHost;
        @Nullable private DragResizePause mPause;
        /** The session whose veil the drag holds; null holds every pane's. */
        @Nullable private TerminalSession mVeilOnly;
        /** Run at each pause, before the hold is released, so the resize lands on its result. */
        @Nullable private Runnable mOnPause;
        private final Runnable mPauseCheck = this::onPauseCheck;
        /**
         * The panes the read-out names: a divider's two, top/left first; a floating pane's one
         * ({@code mReadSecond} null). Their sizes are read after each layout, before the draw.
         */
        @Nullable private TerminalView mReadFirst;
        @Nullable private TerminalView mReadSecond;
        private boolean mReadoutLive;
        private boolean mReadoutShown;
        private int mFirstColumns;
        private int mFirstRows;
        private int mSecondColumns;
        private int mSecondRows;
        @Nullable private View mReadoutHost;
        @Nullable private com.termux.app.window.FirstLayout.Handle mReadoutWait;
        private final Runnable mReadoutDown = this::takeReadoutDown;

        /**
         * The drag began at ({@code x}, {@code y}) on {@code host}, which posts its timer. The
         * read-out names {@code first} and {@code second} (null for a floating pane) from the
         * first move past touch slop: at once when {@code pastSlop}, else from the first
         * {@link #move}.
         */
        void start(@NonNull View host, float x, float y, @Nullable TerminalView first,
                   @Nullable TerminalView second, boolean pastSlop,
                   @Nullable TerminalSession veilOnly) {
            start(host, x, y, first, second, pastSlop, veilOnly, null);
        }

        void start(@NonNull View host, float x, float y, @Nullable TerminalView first,
                   @Nullable TerminalView second, boolean pastSlop,
                   @Nullable TerminalSession veilOnly, @Nullable Runnable onPause) {
            end();
            mOnPause = onPause;
            mVeilOnly = veilOnly;
            mReadFirst = first;
            mReadSecond = second;
            mFirstColumns = mFirstRows = mSecondColumns = mSecondRows = -1;
            if (mReadoutHost != null) mReadoutHost.removeCallbacks(mReadoutDown);
            if (pastSlop) beginReadout(host);
            mHost = host;
            if (mPause == null) {
                mPause = new DragResizePause(
                    ViewConfiguration.get(host.getContext()).getScaledTouchSlop());
            }
            mHold = new GridHold();
            holdPaneVeils(mVeilOnly);
            mPause.start(x, y, SystemClock.uptimeMillis());
            armTimer();
        }

        /** The finger moved; call before the move changes the layout. */
        void move(float x, float y) {
            if (mPause == null || mHost == null) return;
            if (!mReadoutLive) beginReadout(mHost);
            int moved = mPause.onMove(x, y, SystemClock.uptimeMillis());
            if (moved == DragResizePause.MOVE_STILL) return;
            if (mHold == null) {
                mHold = new GridHold();
                holdPaneVeils(mVeilOnly);
            }
            armTimer();
        }

        /** The finger lifted or the drag was cancelled: the panes resize if they moved since. */
        void end() {
            if (mHost != null) mHost.removeCallbacks(mPauseCheck);
            if (mPause != null) mPause.onRelease();
            releaseHold();
            endReadout();
            mHost = null;
        }

        private void beginReadout(@NonNull View host) {
            if (mReadFirst == null) return;
            mReadoutLive = true;
            mReadoutHost = host;
            // Refreshed before each frame until the drag's read-out ends.
            mReadoutWait = com.termux.app.window.FirstLayout.beforeEachDrawUntil(host, () -> {
                updateReadout();
                return !mReadoutLive;
            });
            updateReadout();
        }

        /** Raises the read-out again only when a cell count changed. */
        private void updateReadout() {
            TerminalView first = mReadFirst;
            View host = mReadoutHost;
            if (!mReadoutLive || first == null || host == null) return;
            int firstColumns = first.getColumnsForViewSize();
            int firstRows = first.getRowsForViewSize();
            TerminalView second = mReadSecond;
            int secondColumns = second == null ? 0 : second.getColumnsForViewSize();
            int secondRows = second == null ? 0 : second.getRowsForViewSize();
            if (firstColumns <= 0 || firstRows <= 0) return;
            if (firstColumns == mFirstColumns && firstRows == mFirstRows
                && secondColumns == mSecondColumns && secondRows == mSecondRows) return;
            mFirstColumns = firstColumns;
            mFirstRows = firstRows;
            mSecondColumns = secondColumns;
            mSecondRows = secondRows;
            android.content.res.Resources res = host.getResources();
            String label = second == null
                ? DragResizePause.floatReadout(res, firstColumns, firstRows)
                : DragResizePause.splitReadout(res, firstColumns, firstRows,
                    secondColumns, secondRows);
            com.termux.app.notice.AppNotice.readout(host.getContext(), label,
                DragResizePause.READOUT_CEILING_MS, com.termux.R.drawable.ic_rl_layout);
            mReadoutShown = true;
        }

        /** The drag ended: the read-out stays {@link DragResizePause#READOUT_LINGER_MS} more. */
        private void endReadout() {
            if (mReadoutWait != null) mReadoutWait.cancel();
            mReadoutWait = null;
            if (mReadoutLive) updateReadout();
            mReadoutLive = false;
            mReadFirst = null;
            mReadSecond = null;
            if (mReadoutShown && mReadoutHost != null) {
                mReadoutHost.removeCallbacks(mReadoutDown);
                mReadoutHost.postDelayed(mReadoutDown, DragResizePause.READOUT_LINGER_MS);
            }
        }

        private void takeReadoutDown() {
            View host = mReadoutHost;
            if (!mReadoutShown || host == null || mReadoutLive) return;
            mReadoutShown = false;
            com.termux.app.notice.AppNotice.clearReadout(host.getContext());
        }

        boolean isActive() {
            return mHost != null;
        }

        private void armTimer() {
            if (mHost == null) return;
            mHost.removeCallbacks(mPauseCheck);
            mHost.postDelayed(mPauseCheck, DragResizePause.PAUSE_MS);
        }

        private void onPauseCheck() {
            if (mPause != null && mPause.onTimer(SystemClock.uptimeMillis())) {
                if (mOnPause != null) mOnPause.run();
                releaseHold();
            }
        }

        private void releaseHold() {
            GridHold hold = mHold;
            mHold = null;
            if (hold != null) hold.release();
            releasePaneVeils();
        }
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

    /** True while any host surface owns transient terminal geometry. */
    public boolean isHostSurfaceResizeInProgress() { return mHostSurfaceResizeDepth > 0; }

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
     * The layout it came back to has come: give back the return hold's lease. {@code resize}
     * false when the rest and the room are the ones it left with: the panes on screen drop what
     * the burst of the return made pending, so no PTY hears a size. A parked neighbour, a Home
     * float and a hosted float keep their rest layout behaviour either way.
     */
    public void finishReturnHold(boolean resize) {
        if (!mReturnHoldActive) return;
        mReturnHoldActive = false;
        mReturnHoldDropsPending = !resize;
        try {
            finishHostSurfaceResizeKeepingBottom();
        } finally {
            mReturnHoldDropsPending = false;
        }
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
        applyTravelBottomCover(cover);
    }

    /**
     * Takes the travel cover off every pane frame and puts the one standing now on the window in
     * front ({@link #showWindow}), so no window off screen keeps a cover the settle never clears.
     */
    private void moveTravelCoverToActiveWindow() {
        for (PaneContentFrame frame : mPaneFrames.values()) frame.setTravelBottomInsetPx(0);
        if (mTravelBottomCoverPx > 0) applyTravelBottomCover(mTravelBottomCoverPx);
    }

    /** The cover {@code cover} on the tiled panes of the window in front. */
    private void applyTravelBottomCover(int cover) {
        if (mActiveWindow == null) return;
        int hostHeight = mHostView.getHeight();
        if (mMaximizedLeaf != null) {
            coverPaneFrame(frameOf(mMaximizedLeaf), hostHeight, cover);
            return;
        }
        for (Leaf leaf : leavesOf(mActiveWindow.root))
            coverPaneFrame(frameOf(leaf), hostHeight, cover);
    }

    private void coverPaneFrame(@Nullable PaneContentFrame frame, int hostHeight, int coverPx) {
        if (frame == null) return;
        // A tile above another is that much further from the host's bottom edge, and only what
        // the cover reaches past that is its own.
        int below = Math.max(0, hostHeight - bottomInHostPx(frame));
        frame.setTravelBottomInsetPx(Math.max(0, coverPx - below));
    }

    /** A pane frame's bottom edge in the host's coordinates, through the split layouts between. */
    private int bottomInHostPx(@NonNull View frame) {
        int bottom = frame.getBottom();
        android.view.ViewParent parent = frame.getParent();
        while (parent instanceof View && parent != mHostView) {
            View view = (View) parent;
            bottom += view.getTop();
            parent = view.getParent();
        }
        return bottom;
    }

    /** The pane view showing {@code session}, if it is a leaf of the active window. */
    @Nullable public TerminalView getViewForSession(@Nullable TerminalSession session) {
        return session == null ? null : mPaneViews.get(session);
    }

    /** Focus the pane showing {@code session} within the active window. */
    public void focusSession(TerminalSession session) {
        Window homeFloat = homeFloatOf(session);
        if (homeFloat == null) homeFloat = hostedFloatOf(session);
        if (homeFloat != null) {
            focusHomeFloat(homeFloat);
            return;
        }
        if (mActiveWindow == null) return;
        Leaf leaf = findLeafInWindow(mActiveWindow, session);
        if (leaf != null) {
            // A pane of the window taken: Home's floats give the keyboard back.
            boolean floatReleased = mFocusedHomeFloat != null;
            if (floatReleased) {
                mFocusedHomeFloat = null;
                applyHomeFloatLift();
            }
            TerminalSession previous = mActiveWindow.active != null
                ? mActiveWindow.active.session : null;
            flyCursorBetweenPanes(previous, session);
            mActiveWindow.active = leaf;
            if (mMaximizedLeaf != null) mMaximizedLeaf = leaf;
            bringFloatToFront(mActiveWindow, leaf);
            updateActiveBorders();
            applyFocusGrowth(true);
            focusActiveView();
            // Every finger that lands on the terminal comes through here, the start of a page
            // swipe included: the host hears only what its bar does not already show.
            activePaneChanged(PaneFocusNotice.of(mFocusEventSession, mFocusEventWindow,
                mFocusEventView, getActiveSession(), mActiveWindow, getActivePaneView(),
                floatReleased));
        }
    }

    // --- Linux panes (#387) ---

    /** The Linux window whose pane is focused in the window on screen, 0 when a terminal is. */
    public long activeLinuxPaneId() {
        if (mFocusedHomeFloat != null) return mFocusedHomeFloat.linuxWindowId();
        Leaf active = mActiveWindow == null ? null : mActiveWindow.active;
        return active != null && active.isLinux() ? active.linuxWindowId : 0L;
    }

    /** The focused pane's page while it is a Linux window's, for the keys to follow; else null. */
    @Nullable
    public PaneContentFrame activeLinuxPaneFrame() {
        if (mFocusedHomeFloat != null) {
            return mFocusedHomeFloat.isLinuxFloat() ? frameOf(mFocusedHomeFloat.active) : null;
        }
        Leaf active = mActiveWindow == null ? null : mActiveWindow.active;
        return active != null && active.isLinux() ? frameOf(active) : null;
    }

    /** Whether Linux window {@code id} is a pane of some window's split. */
    public boolean hasLinuxPane(long id) {
        return findLinuxLeaf(id) != null;
    }

    @Nullable
    private Leaf findLinuxLeaf(long id) {
        for (Window w : mWindows) {
            for (Leaf leaf : allLeavesOf(w)) if (leaf.linuxWindowId == id && id != 0L) return leaf;
        }
        for (Window w : mHomeFloats) {
            if (w.isLinuxFloat() && w.active.linuxWindowId == id) return w.active;
        }
        return null;
    }

    private final int[] mLinuxPaneAt = new int[2];

    /** The tiled pane of the window on screen under window point ({@code x}, {@code y}), not Linux window {@code except}'s own. */
    @Nullable
    private Leaf paneAtWindowPoint(long except, float x, float y, @Nullable float[] out) {
        if (mActiveWindow == null || mActiveWindow.root == null) return null;
        for (Leaf leaf : leavesOf(mMaximizedLeaf != null ? mMaximizedLeaf : mActiveWindow.root)) {
            if (leaf.isLinux() && leaf.linuxWindowId == except) continue;
            PaneContentFrame frame = frameOf(leaf);
            if (frame == null || !frame.isShown() || frame.getWidth() <= 0) continue;
            frame.getLocationInWindow(mLinuxPaneAt);
            float l = mLinuxPaneAt[0];
            float t = mLinuxPaneAt[1];
            if (x < l || x > l + frame.getWidth() || y < t || y > t + frame.getHeight()) continue;
            if (out != null) {
                out[0] = l;
                out[1] = t;
                out[2] = l + frame.getWidth();
                out[3] = t + frame.getHeight();
            }
            return leaf;
        }
        return null;
    }

    /** The bounds in window coordinates (left, top, right, bottom) of the pane under the point, into {@code out}. */
    public boolean paneBoundsAt(long except, float x, float y, @NonNull float[] out) {
        return paneAtWindowPoint(except, x, y, out) != null;
    }

    /**
     * Linux window {@code id} takes the {@code side} half (a {@code DwindleTilingPolicy.SIDE_*})
     * of the pane under the window point ({@code x}, {@code y}) in the window on screen, as a new
     * pane, or moves there when it is already a pane of a split. The window's page must exist
     * ({@link LinuxPanes#frameOf}). False, changing nothing, when no pane is under the point.
     */
    public boolean dropLinuxPane(long id, float x, float y, int side) {
        Window window = mActiveWindow;
        Leaf target = paneAtWindowPoint(id, x, y, null);
        if (window == null || target == null || window.floating.contains(target)
            || mLinuxPanes == null || mLinuxPanes.frameOf(id) == null) return false;
        Leaf own = findLinuxLeaf(id);
        if (own != null) {
            Window from = windowHolding(own);
            if (own.parent == null || from == null) return false;
            detachLeaf(from, own);
            if (from.active == own) from.active = firstLeaf(from.root);
            if (mMaximizedLeaf == own) mMaximizedLeaf = null;
        }
        Leaf added = own != null ? own : Leaf.linux(id);
        mMaximizedLeaf = null;
        if (window.layoutPolicy != null && !isDwindleManaged(window)) clearLayoutPolicy(window);
        Split split = new Split();
        split.orientation = DwindleTilingPolicy.orientationForSide(side);
        boolean addedFirst = DwindleTilingPolicy.droppedFirst(side);
        split.a = addedFirst ? added : target;
        split.b = addedFirst ? target : added;
        split.parent = target.parent;
        if (split.parent == null) {
            window.root = split;
        } else if (split.parent.a == target) {
            split.parent.a = split;
        } else {
            split.parent.b = split;
        }
        added.parent = split;
        target.parent = split;
        window.active = added;
        render();
        activePaneChanged();
        mHost.onTreesChanged();
        return true;
    }

    @Nullable
    private Window windowHolding(@NonNull Leaf leaf) {
        for (Window w : mWindows) if (allLeavesOf(w).contains(leaf)) return w;
        for (Window w : mHomeFloats) if (w.active == leaf) return w;
        return null;
    }

    /**
     * Linux window {@code id}'s pane leaves its split, which collapses as a closed pane's does.
     * False when it is in none.
     */
    public boolean removeLinuxPane(long id) {
        Leaf leaf = findLinuxLeaf(id);
        Window owner = leaf == null ? null : windowHolding(leaf);
        if (owner != null && owner.isLinuxFloat()) {
            removeHomeFloat(owner);
            return true;
        }
        if (leaf == null || owner == null || leaf.parent == null) return false;
        if (mMaximizedLeaf == leaf) mMaximizedLeaf = null;
        detachLeaf(owner, leaf);
        mBorderStates.remove(leaf);
        if (owner.active == leaf) owner.active = firstLeaf(owner.root);
        reapplyLayoutPolicy(owner);
        if (owner == mActiveWindow) {
            render();
            activePaneChanged();
        }
        mHost.onTreesChanged();
        return true;
    }

    /** The focus moves to Linux window {@code id}'s pane in the window on screen (a finger landed on it). */
    public void focusLinuxPane(long id) {
        Leaf floated = findLinuxLeaf(id);
        Window floatOwner = floated == null ? null : windowHolding(floated);
        if (floatOwner != null && floatOwner.isLinuxFloat()) {
            if (mFocusedHomeFloat != floatOwner) focusHomeFloat(floatOwner);
            return;
        }
        if (mActiveWindow == null) return;
        Leaf leaf = findLinuxLeaf(id);
        if (leaf == null || !allLeavesOf(mActiveWindow).contains(leaf) || mActiveWindow.active == leaf) return;
        boolean floatReleased = mFocusedHomeFloat != null;
        if (floatReleased) {
            mFocusedHomeFloat = null;
            applyHomeFloatLift();
        }
        mActiveWindow.active = leaf;
        if (mMaximizedLeaf != null) mMaximizedLeaf = leaf;
        updateActiveBorders();
        activePaneChanged();
    }

    /** Collapse every window back to its focused single pane, returning dropped shells to kill.
     *  Used when compatibility mode turns split panes off. */
    public List<TerminalSession> collapseAll() {
        List<TerminalSession> dropped = new ArrayList<>();
        mMaximizedLeaf = null;
        for (Window w : mWindows) {
            // A Home float is one pane already, and floats where it is.
            if (w.isHomeFloat()) continue;
            TerminalSession keep = activeSessionOf(w);
            if (keep == null) {
                Leaf any = activeTerminalLeaf(w);
                keep = any == null ? null : any.session;
            }
            for (Leaf leaf : allLeavesOf(w)) {
                if (leaf.isLinux()) {
                    if (mLinuxPanes != null) mLinuxPanes.orphaned(leaf.linuxWindowId);
                    continue;
                }
                if (leaf.session == keep) continue;
                dropped.add(leaf.session);
                removeFloatContainer(leaf);
                detachPaneView(leaf.session);
            }
            w.floating.clear();
            Leaf single = new Leaf(keep);
            w.root = single;
            w.active = single;
        }
        render();
        activePaneChanged();
        mHost.onTreesChanged();
        return dropped;
    }

    // --- Pane operations (act on the active window) ---

    /**
     * Split the focused pane; new shell fills the new leaf. orientation = LinearLayout.*.
     *
     * @return true when a pane was actually added, so the caller can say so.
     */
    /**
     * Split the focused pane without being told an axis. This is the "new terminal" key — the user
     * asks for a pane, not for a direction. While the window tiles itself it splits along the
     * pane's longer side, the dwindle rule; with automatic tiling off it splits along the screen's
     * longer side, as {@link #addPane} does, so the spiral stops when the user turned tiling off.
     * Any other retained layout re-tiles afterwards as it always does.
     */
    public boolean splitAuto() {
        if (mActiveWindow == null || mActiveWindow.active == null) return false;
        if (!isDwindleManaged(mActiveWindow)) {
            return split(DwindleTilingPolicy.splitOrientationFor(
                mHostView.getWidth(), mHostView.getHeight()));
        }
        Leaf anchor = mActiveWindow.active;
        if (mActiveWindow.floating.contains(anchor)) anchor = firstLeaf(mActiveWindow.root);
        return split(dwindleOrientationFor(anchor));
    }

    /**
     * Split the focused pane along the axis the caller asked for. Honoured under every layout,
     * dwindle included: the two split keys exist to say a direction, and a policy that overrode
     * them made them one key with two names (both stacked in portrait, both side by side in
     * landscape). Only {@link #splitAuto} and the paths with no axis to offer ask the policy.
     */
    public boolean split(int orientation) {
        if (mActiveWindow == null || mActiveWindow.active == null) return false;
        Leaf oldLeaf = splitAnchor(mActiveWindow);
        String cwd = oldLeaf.session.getCwd();
        TerminalSession newSession;
        Trace.beginSection("Panes.createShell");
        try {
            newSession = mHost.createShell(cwd != null ? cwd : mHost.defaultCwd());
        } finally {
            Trace.endSection();
        }
        if (newSession == null) return false;
        insertPane(oldLeaf, newSession, orientation, true);
        return true;
    }

    /**
     * Show an already-created shell as a new pane of the active window, split off the focused pane
     * the way {@link #split} would. Under dwindle the axis follows the pane's longer side; otherwise
     * it follows the host's, since the caller (the local API, on behalf of an agent) has no key to
     * express a direction with. {@code focus} false leaves the user's focus where it is, so a pane
     * an agent opens to show its work does not steal the keyboard.
     */
    public boolean addPane(@NonNull TerminalSession session, boolean focus) {
        if (mActiveWindow == null || mActiveWindow.active == null) return false;
        for (Window w : mWindows) for (Leaf leaf : allLeavesOf(w)) if (leaf.session == session) return false;
        Leaf oldLeaf = splitAnchor(mActiveWindow);
        int orientation = isDwindleManaged(mActiveWindow)
            ? dwindleOrientationFor(oldLeaf)
            : DwindleTilingPolicy.splitOrientationFor(mHostView.getWidth(), mHostView.getHeight());
        insertPane(oldLeaf, session, orientation, focus);
        return true;
    }

    /**
     * Where a pane opened through the local API goes: split off {@link #from} on {@link #side}
     * ({@link PanePlacementPolicy#SIDE_UNSET} for the layout's own choice), sized by {@link #size}
     * (NaN when not given) or by {@link #columns} / {@link #rows} (0 when not given).
     */
    public static final class PlacementRequest {
        @NonNull public final TerminalSession from;
        public final int side;
        public final float size;
        public final int columns;
        public final int rows;

        public PlacementRequest(@NonNull TerminalSession from, int side, float size,
                                int columns, int rows) {
            this.from = from;
            this.side = side;
            this.size = size;
            this.columns = Math.max(0, columns);
            this.rows = Math.max(0, rows);
        }

        /** Whether the caller said anything about where or how big, beyond which pane to split. */
        public boolean isExplicit() {
            return side >= 0 || !Float.isNaN(size) || columns > 0 || rows > 0;
        }
    }

    /**
     * {@link #addPane}, split off a pane the caller names rather than the focused one, on the side
     * and at the size it asks for ({@link PanePlacementPolicy} does the arithmetic). The anchor may
     * be in a window that is not on screen; that window is changed where it is, and is shown only
     * by the caller. A window under a layout that rebuilds its tree from the pane list (grid,
     * tall, ...) would re-tile an asked-for direction or size away, so such a request turns that
     * window's layout off first; dwindle never rebuilds and keeps managing. Naming only the anchor
     * leaves the layout alone. False, changing nothing, when the shell is already shown, the
     * anchor is in no window, or it floats.
     */
    public boolean addPaneAt(@NonNull TerminalSession session, @NonNull PlacementRequest request,
                             boolean focus) {
        for (Window w : mWindows) for (Leaf leaf : allLeavesOf(w)) if (leaf.session == session) return false;
        Window window = windowOf(request.from);
        Leaf anchor = window == null ? null : findLeafInWindow(window, request.from);
        if (anchor == null || window.floating.contains(anchor)) return false;
        int side = PanePlacementPolicy.resolveSide(request.side, request.columns > 0,
            request.rows > 0, defaultSplitSide(window, anchor));
        int[] anchorCells = paneCells(window, anchor);
        PanePlacementPolicy.Placement placement = PanePlacementPolicy.place(side, request.size,
            request.columns, request.rows, anchorCells[0], anchorCells[1]);
        if (request.isExplicit() && window.layoutPolicy != null && !isDwindleManaged(window)) {
            clearLayoutPolicy(window);
        }
        if (window == mActiveWindow) mMaximizedLeaf = null;
        insertPane(window, anchor, session, placement.orientation, placement.newFirst,
            placement.newShare, focus);
        return true;
    }

    /**
     * The side a pane split off {@code anchor} takes when nobody said: after it, along the axis
     * {@link #addPane} would pick — the anchor's longer side under dwindle, the host's otherwise.
     */
    private int defaultSplitSide(@NonNull Window window, @NonNull Leaf anchor) {
        int orientation;
        if (!isDwindleManaged(window)) {
            orientation = DwindleTilingPolicy.splitOrientationFor(mHostView.getWidth(), mHostView.getHeight());
        } else if (window == mActiveWindow) {
            orientation = dwindleOrientationFor(anchor);
        } else {
            // A window off screen has no laid-out frames to measure; its tree says the same.
            float[] f = paneFraction(window, anchor);
            orientation = f == null
                ? DwindleTilingPolicy.splitOrientationFor(mHostView.getWidth(), mHostView.getHeight())
                : DwindleTilingPolicy.splitOrientationFor((f[2] - f[0]) * mHostView.getWidth(),
                    (f[3] - f[1]) * mHostView.getHeight());
        }
        return orientation == LinearLayout.HORIZONTAL
            ? DwindleTilingPolicy.SIDE_RIGHT : DwindleTilingPolicy.SIDE_BOTTOM;
    }

    /**
     * Give the pane showing {@code session} a new share of a split it sits in: {@code size} (NaN
     * when not given) of its nearest split, or {@code columns} of its nearest side-by-side split,
     * or {@code rows} of its nearest stacked one. Like a resize key, it turns off a layout that
     * would rebuild the tree; dwindle keeps managing. False, changing nothing, for a pane in no
     * window, a floating one, or one with no split of that kind to resize.
     */
    public boolean resizePane(@NonNull TerminalSession session, float size, int columns, int rows) {
        Window window = windowOf(session);
        Leaf leaf = window == null ? null : findLeafInWindow(window, session);
        if (leaf == null || window.floating.contains(leaf)) return false;
        boolean bySize = !Float.isNaN(size);
        if (!bySize && columns <= 0 && rows <= 0) return false;
        int axis = bySize ? -1 : columns > 0 ? LinearLayout.HORIZONTAL : LinearLayout.VERTICAL;
        Node node = leaf;
        Split target = null;
        while (node.parent != null) {
            if (axis < 0 || node.parent.orientation == axis) { target = node.parent; break; }
            node = node.parent;
        }
        if (target == null) return false;
        int extent = 0;
        if (!bySize) {
            // The split's length in cells, scaled up from the pane's own: the pane's terminal
            // knows its real size, gaps and padding included, better than the host does.
            float[] paneFrac = paneFraction(window, leaf);
            float[] splitFrac = fractionIn(window.root, target, new float[]{0f, 0f, 1f, 1f});
            int[] paneCells = paneCells(window, leaf);
            int i = axis == LinearLayout.HORIZONTAL ? 0 : 1;
            if (paneFrac != null && splitFrac != null) {
                float paneLength = paneFrac[i + 2] - paneFrac[i];
                float splitLength = splitFrac[i + 2] - splitFrac[i];
                if (paneLength > 0f) extent = Math.round(paneCells[i] * splitLength / paneLength);
            }
        }
        float share = PanePlacementPolicy.resizeShare(size,
            axis == LinearLayout.HORIZONTAL ? columns : rows, extent);
        float total = target.weightA + target.weightB;
        target.weightA = PanePlacementPolicy.weightAForShare(total, share, node == target.a);
        target.weightB = total - target.weightA;
        if (!isDwindleManaged(window)) clearLayoutPolicy(window);
        if (window == mActiveWindow) render();
        mHost.onTreeGeometryChanged();
        return true;
    }

    /**
     * The pane a split would take now, without splitting: the focused one, or the first tiled pane
     * while a float is focused ({@link #splitAnchor}). Null with no window on screen.
     */
    @Nullable
    public TerminalSession splitAnchorSession() {
        if (mActiveWindow == null || mActiveWindow.active == null) return null;
        Leaf leaf = mActiveWindow.active;
        if (mActiveWindow.floating.contains(leaf)) leaf = firstLeaf(mActiveWindow.root);
        return leaf == null ? null : leaf.session;
    }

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
        if (window == mActiveWindow && mMaximizedLeaf == leaf) return new float[]{0f, 0f, 1f, 1f};
        return fractionIn(window.root, leaf, new float[]{0f, 0f, 1f, 1f});
    }

    /** {@code target}'s bounds inside {@code node}, which holds {@code bounds}; null when absent. */
    @Nullable
    private static float[] fractionIn(@Nullable Node node, @NonNull Node target, @NonNull float[] bounds) {
        if (node == target) return bounds;
        if (!(node instanceof Split)) return null;
        Split split = (Split) node;
        float[] inA = fractionIn(split.a, target, PanePlacementPolicy.childFraction(
            bounds, split.orientation, split.weightA, split.weightB, true));
        if (inA != null) return inA;
        return fractionIn(split.b, target, PanePlacementPolicy.childFraction(
            bounds, split.orientation, split.weightA, split.weightB, false));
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

    /**
     * The tiled leaf a new pane splits off: the focused one, or the tree's first leaf while a float
     * is focused — a floating pane shares no divider, so splitting it would corrupt the tree with a
     * leaf that lives outside it.
     */
    @NonNull
    private Leaf splitAnchor(@NonNull Window window) {
        mMaximizedLeaf = null;
        Leaf oldLeaf = window.active;
        if (window.floating.contains(oldLeaf)) oldLeaf = firstLeaf(window.root);
        if (oldLeaf.isLinux()) {
            // A Linux pane has no shell to copy a directory from or to split off: the window's own shell does.
            Leaf terminal = activeTerminalLeaf(window);
            if (terminal != null) oldLeaf = terminal;
        }
        return oldLeaf;
    }

    private void insertPane(@NonNull Leaf oldLeaf, @NonNull TerminalSession newSession,
                            int orientation, boolean focus) {
        insertPane(mActiveWindow, oldLeaf, newSession, orientation, false,
            PanePlacementPolicy.DEFAULT_SHARE, focus);
    }

    /**
     * Split {@code oldLeaf} of {@code window} into it and a new pane for {@code newSession}: the
     * new pane first (left or above) when {@code newFirst}, holding {@code newShare} of the old
     * pane's length along {@code orientation}. Only the window on screen is rendered and animated;
     * any other is reshaped where it is and shows the result when it is next shown.
     */
    private void insertPane(@NonNull Window window, @NonNull Leaf oldLeaf,
                            @NonNull TerminalSession newSession, int orientation, boolean newFirst,
                            float newShare, boolean focus) {
        Leaf newLeaf = new Leaf(newSession);
        newLeaf.fontSize = inheritableFontSize(oldLeaf);
        // The axis is the caller's: an explicit split key says it outright, and the axis-less
        // paths (splitAuto, addPane) have already asked the dwindle rule for it.
        Split split = new Split();
        split.orientation = orientation;
        split.a = newFirst ? newLeaf : oldLeaf;
        split.b = newFirst ? oldLeaf : newLeaf;
        // Weights add up to 2 like every other split's, so an even split stays exactly 1:1.
        split.weightA = 2f * (newFirst ? newShare : 1f - newShare);
        split.weightB = 2f - split.weightA;
        split.parent = oldLeaf.parent;
        oldLeaf.parent = split;
        newLeaf.parent = split;

        if (split.parent == null) {
            window.root = split;
        } else {
            if (split.parent.a == oldLeaf) split.parent.a = split; else split.parent.b = split;
        }
        if (focus) window.active = newLeaf;
        if (window != mActiveWindow) {
            reapplyLayoutPolicy(window);
            mHost.onTreesChanged();
            return;
        }
        // Captured before the re-render detaches it: the divider reveal needs the pane's surface
        // as it looked while it still owned the whole region the split is about to share.
        PaneSnapshot revealSnapshot;
        Trace.beginSection("Panes.snapshot");
        try {
            revealSnapshot = captureSplitRevealSnapshot(oldLeaf.session);
        } finally {
            Trace.endSection();
        }
        Rect revealOrigin = revealSnapshot != null
            ? boundsInHost(frameOf(oldLeaf)) : null;
        // A managed window re-tiles around the new pane instead of keeping the binary split that
        // insertion just produced. This is what makes the layout a policy rather than a one-shot.
        reapplyLayoutPolicy(window);
        render();
        // A pane the user (or an agent) opened powers on once its picture is visible: after the
        // divider reveal, whose snapshot covers it while it runs, or on its first draw when there
        // is no reveal. Panes restored at launch are built by the workspace restore, never
        // through here, so they stay still.
        PaneContentFrame opened = mPaneFrames.get(newSession);
        Runnable powerOn = opened == null ? null : () -> {
            if (opened.isAttachedToWindow()) opened.screenEvent(PaneScreenEvent.Kind.POWER_ON);
        };
        boolean revealing = animateSplitReveal(revealSnapshot, revealOrigin, oldLeaf.session,
            newSession, powerOn);
        if (!revealing && opened != null) OneShotPreDrawListener.add(opened, powerOn);
        // Splitting resizes the old pane (fewer cols/rows), which reflows its buffer and can
        // leave the view scrolled up (prompt jumps to the top). Once the resize settles, scroll
        // the old pane back to the bottom so its prompt stays where the shell repainted it.
        final TerminalSession reflowed = oldLeaf.session;
        mHostView.postDelayed(() -> {
            TerminalView v = mPaneViews.get(reflowed);
            if (v != null) v.onScreenUpdated();
        }, 250);
        activePaneChanged();
        mHost.onTreesChanged();
    }

    /** The pane the last focus wobble looked at, and its window: a wobble needs a change. */
    @Nullable private TerminalSession mFocusEventSession;
    @Nullable private Window mFocusEventWindow;
    /** The active pane view the host was last told of, beside the session and window above. */
    @Nullable private TerminalView mFocusEventView;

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
     * a different place is a discontinuity (as a window switch is, {@link #doShowWindow}) lives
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
        TerminalSession now = getActiveSession();
        Window window = mActiveWindow;
        if (now != null && mFocusEventSession != null && now != mFocusEventSession
            && window != null && window == mFocusEventWindow && allLeavesOf(window).size() > 1)
            screenEvent(now, PaneScreenEvent.Kind.FOCUS_WOBBLE);
        mFocusEventSession = now;
        mFocusEventWindow = window;
        mFocusEventView = getActivePaneView();
        refreshPaneDims();
        if (mLinuxPanes != null) mLinuxPanes.focused(activeLinuxPaneId());
        if (notice == PaneFocusNotice.Kind.PANE) mHost.onActivePaneMoved();
        else mHost.onActivePaneChanged();
    }

    /**
     * Dims every pane of the window on screen but its focused one when it holds more than one
     * ({@link PaneDimPolicy}); panes of other windows are off screen and stay undimmed. Snaps.
     */
    private void refreshPaneDims() {
        Window window = mActiveWindow;
        List<TerminalSession> leaves = new ArrayList<>();
        TerminalSession active = null;
        if (window != null) {
            for (Leaf leaf : allLeavesOf(window)) if (!leaf.isLinux()) leaves.add(leaf.session);
            if (window.active != null) active = window.active.session;
        }
        Set<TerminalSession> dimmed = PaneDimPolicy.dimmed(active, leaves);
        for (Map.Entry<TerminalSession, PaneContentFrame> e : mPaneFrames.entrySet())
            e.getValue().setDimmed(dimmed.contains(e.getKey()));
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
        Window owner = null;
        Leaf owningLeaf = null;
        for (Window w : mWindows) {
            for (Leaf leaf : allLeavesOf(w))
                if (leaf.session == session) { owner = w; owningLeaf = leaf; break; }
            if (owningLeaf != null) break;
        }
        if (owningLeaf == null) return FINISHED_UNKNOWN;
        if (owner.isHostedFloat()) {
            // The widget stays where it is; only its shell is gone, and the widget says so.
            int widgetId = owner.hostedWidgetId;
            removeWindow(owner);
            mHost.onHostedFloatEnded(widgetId);
            return FINISHED_PANE;
        }
        if (owner.isHomeFloat()) {
            // A Home float is its one pane: it goes, and nothing in the Terminal moves.
            removeHomeFloat(owner);
            return FINISHED_PANE;
        }
        if (mMaximizedLeaf == owningLeaf) mMaximizedLeaf = null;
        // Captured before any of the branches below detach the view: the ghost needs the bounds
        // the pane still has.
        if (owner == mActiveWindow) {
            ghostRemovedPane(session);
        }

        if (owner.floating.contains(owningLeaf)) {
            // A float leaves no hole in the tree; drop it and its chrome, then refocus the tree.
            if (isScratchpadLeaf(owningLeaf)) rememberScratchpadFrac(owningLeaf);
            owner.floating.remove(owningLeaf);
            removeFloatContainer(owningLeaf);
            detachPaneView(session);
            if (owner.active == owningLeaf) owner.active = firstLeaf(owner.root);
            if (owner == mActiveWindow) {
                render();
                activePaneChanged();
            }
            mHost.onTreesChanged();
            return FINISHED_PANE;
        }

        Split parent = owningLeaf.parent;
        if (parent == null) {
            if (!owner.floating.isEmpty()) {
                // The last tiled pane died but floats survive: promote the bottom-most float into
                // the tree so the window keeps a renderable, splittable root.
                detachPaneView(session);
                owner.root = null;
                Leaf promoted = owner.floating.get(0);
                if (owner.active == owningLeaf) owner.active = promoted;
                dockLeaf(owner, promoted);
                if (owner == mActiveWindow) {
                    render();
                    activePaneChanged();
                }
                mHost.onTreesChanged();
                return FINISHED_PANE;
            }
            // Window's only pane -> remove the whole window; caller drops it from its session.
            detachPaneView(session);
            mWindows.remove(owner);
            if (mActiveWindow == owner) setActiveWindow(null);
            return FINISHED_WINDOW;
        }
        Node sibling = (parent.a == owningLeaf) ? parent.b : parent.a;
        Split grand = parent.parent;
        sibling.parent = grand;
        if (grand == null) {
            owner.root = sibling;
        } else {
            if (grand.a == parent) grand.a = sibling; else grand.b = sibling;
        }
        detachPaneView(session);
        if (owner.active == owningLeaf) owner.active = firstLeaf(sibling);
        if (owner.floating.isEmpty() && withoutLinux(owner.root) == null) {
            // Only Linux panes are left: the window has no shell, so each pane stands in the row again.
            List<Leaf> rest = leavesOf(owner.root);
            mWindows.remove(owner);
            if (mActiveWindow == owner) setActiveWindow(null);
            if (mLinuxPanes != null) {
                final LinuxPanes panes = mLinuxPanes;
                final List<Long> ids = new ArrayList<>();
                for (Leaf leaf : rest) ids.add(leaf.linuxWindowId);
                mHostView.post(() -> { for (long id : ids) panes.orphaned(id); });
            }
            return FINISHED_WINDOW;
        }
        // Re-tile the survivors. Runs for background windows too, so a window that was managed when
        // it lost a pane is still correctly tiled the next time it is shown.
        reapplyLayoutPolicy(owner);
        if (owner == mActiveWindow) {
            render();
            activePaneChanged();
        }
        mHost.onTreesChanged();
        return FINISHED_PANE;
    }

    /**
     * Focus the pane nearest to the active one in the arrow direction (KeyEvent.KEYCODE_DPAD_*).
     * Returns whether focus moved: false with a single pane or no pane in that direction, so the
     * binding can hand the stroke on to the shell instead of swallowing a key that did nothing.
     */
    public boolean focusDirection(int keyCode) {
        TerminalView active = getActivePaneView();
        if (active == null) return false;
        List<TerminalView> views = getVisiblePaneViews();
        if (views.size() < 2) return false;
        int[] a = center(active);
        TerminalView best = null;
        int bestScore = Integer.MAX_VALUE;
        for (TerminalView v : views) {
            if (v == active) continue;
            int[] c = center(v);
            int dx = c[0] - a[0], dy = c[1] - a[1];
            boolean match;
            int primary, secondary;
            switch (keyCode) {
                case android.view.KeyEvent.KEYCODE_DPAD_LEFT:  match = dx < 0; primary = -dx; secondary = Math.abs(dy); break;
                case android.view.KeyEvent.KEYCODE_DPAD_RIGHT: match = dx > 0; primary = dx;  secondary = Math.abs(dy); break;
                case android.view.KeyEvent.KEYCODE_DPAD_UP:    match = dy < 0; primary = -dy; secondary = Math.abs(dx); break;
                case android.view.KeyEvent.KEYCODE_DPAD_DOWN:  match = dy > 0; primary = dy;  secondary = Math.abs(dx); break;
                default: return false;
            }
            if (!match) continue;
            int score = primary + secondary * 2;
            if (score < bestScore) { bestScore = score; best = v; }
        }
        if (best == null) return false;
        TerminalSession s = best.getCurrentSession();
        if (s == null) return false;
        focusSession(s);
        return true;
    }

    /**
     * Slack beyond the divider gap when looking for the pane across an edge, so rounding in the
     * laid-out positions never hides a neighbour.
     */
    private static final float SWAP_EDGE_SLACK_DP = 2f;

    /**
     * Swap the active pane's shell with the pane across its edge in {@code dir}, both sliding to
     * their new places; the tree's shape and weights stay as they are, under every layout. Focus
     * follows the moved shell. Returns false, changing nothing, for a lone, maximized or floating
     * pane, or when nothing borders that edge.
     */
    public boolean swapActivePaneTowards(@NonNull PaneSwapPolicy.Direction dir) {
        Leaf target = swapNeighbourOfActive(dir);
        if (target == null) return false;
        mInteractionOverlay.dismissControls();
        swapSessions(mActiveWindow.active, target);
        activePaneChanged();
        mHost.onTreesChanged();
        return true;
    }

    /** The tiled pane across the active pane's edge in {@code dir}, or null when it cannot swap. */
    @Nullable
    private Leaf swapNeighbourOfActive(@NonNull PaneSwapPolicy.Direction dir) {
        if (mActiveWindow == null || mMaximizedLeaf != null) return null;
        Leaf source = mActiveWindow.active;
        if (source == null || mActiveWindow.floating.contains(source)) return null;
        List<Leaf> leaves = leavesOf(mActiveWindow.root);
        if (leaves.size() < 2 || !leaves.contains(source)) return null;
        RectF sourceRect = tiledPaneRect(source);
        if (sourceRect == null) return null;
        List<RectF> rects = new ArrayList<>(leaves.size());
        for (Leaf leaf : leaves) rects.add(leaf == source ? null : tiledPaneRect(leaf));
        int index = PaneSwapPolicy.neighbourAcross(sourceRect, rects, dir,
            dp(paneGapDp()) + dp(SWAP_EDGE_SLACK_DP));
        return index < 0 ? null : leaves.get(index);
    }

    /**
     * A tiled pane's frame where the layout put it, in host coordinates and without any slide
     * still carrying it there, so a flick during a swap's motion finds the settled neighbours.
     * Null when the frame is not laid out on the host.
     */
    @Nullable
    private RectF tiledPaneRect(@NonNull Leaf leaf) {
        FrameLayout frame = frameOf(leaf);
        if (frame == null || frame.getWidth() <= 0 || frame.getHeight() <= 0) return null;
        float left = frame.getLeft();
        float top = frame.getTop();
        android.view.ViewParent parent = frame.getParent();
        while (parent instanceof View && parent != mHostView) {
            View view = (View) parent;
            left += view.getLeft() - view.getScrollX();
            top += view.getTop() - view.getScrollY();
            parent = view.getParent();
        }
        if (parent != mHostView) return null;
        return new RectF(left, top, left + frame.getWidth(), top + frame.getHeight());
    }

    /**
     * Exchange two tiled panes' shells and re-render; the frames are keyed by shell, so each one
     * slides from its old cell to its new one. The moved shell keeps focus.
     */
    private void swapSessions(@NonNull Leaf source, @NonNull Leaf target) {
        long movedWindow = source.linuxWindowId;
        source.linuxWindowId = target.linuxWindowId;
        target.linuxWindowId = movedWindow;
        TerminalSession moved = source.session;
        source.session = target.session;
        target.session = moved;
        mActiveWindow.active = target;
        render();
    }

    /** Resize the split enclosing the active pane along the arrow axis. */
    public boolean resizeActive(int keyCode) {
        if (mActiveWindow == null || mActiveWindow.active == null) return true;
        boolean horizontalAxis = keyCode == android.view.KeyEvent.KEYCODE_DPAD_LEFT
            || keyCode == android.view.KeyEvent.KEYCODE_DPAD_RIGHT;
        int wantOrientation = horizontalAxis ? LinearLayout.HORIZONTAL : LinearLayout.VERTICAL;
        // Walk up to the nearest ancestor split on the matching axis.
        Node node = mActiveWindow.active;
        Split target = null;
        while (node.parent != null) {
            if (node.parent.orientation == wantOrientation) { target = node.parent; break; }
            node = node.parent;
        }
        if (target == null) return true;
        boolean growA = (node == target.a)
            == (keyCode == android.view.KeyEvent.KEYCODE_DPAD_LEFT
                || keyCode == android.view.KeyEvent.KEYCODE_DPAD_UP);
        float step = 0.12f;
        float total = target.weightA + target.weightB;
        if (growA) { target.weightA += step; target.weightB -= step; }
        else { target.weightA -= step; target.weightB += step; }
        // Clamp so neither collapses.
        float min = total * 0.18f;
        target.weightA = Math.max(min, Math.min(total - min, target.weightA));
        target.weightB = total - target.weightA;
        learnFocusShare(mActiveWindow, target, mActiveWindow.active);
        // A resized divider is hand-shaping a rebuilt layout would throw away, so those go manual.
        // Dwindle never rebuilds — it keeps every ratio — so under it a resize is just a resize.
        if (!isDwindleManaged(mActiveWindow)) clearLayoutPolicy(mActiveWindow);

        // Held-key repeat fires this far faster than render()'s full removeAllViews()/rebuild can
        // keep up with, which is what read as flashing: touch-drag stays smooth because it only
        // ever pokes the two affected LinearLayout weights. Do the same here, and coalesce the PTY
        // resize into one commit after the burst — same debounce shape as the drag's up-event.
        if (mPendingKeyResizeSplit != target) {
            finishPendingKeyResize();
            mPendingKeyResizeHold = new GridHold();
            mPendingKeyResizeSplit = target;
        } else if (mFinishKeyResizeRunnable != null) {
            mHostView.removeCallbacks(mFinishKeyResizeRunnable);
        }
        if (!applyWeightsToRenderedLayout(target)) {
            // Nothing live to poke (e.g. first resize right after a structural change) — fall back.
            finishPendingKeyResize();
            render();
            return true;
        }
        mFinishKeyResizeRunnable = this::finishPendingKeyResize;
        mHostView.postDelayed(mFinishKeyResizeRunnable, RESIZE_KEY_FINISH_DELAY_MS);
        return true;
    }

    /** Push a split's current weights into its already-rendered LinearLayout; false if not live. */
    private boolean applyWeightsToRenderedLayout(@NonNull Split split) {
        LinearLayout layout = mSplitLayouts.get(split);
        if (layout == null || layout.getChildCount() < 3) return false;
        SplitRelayout.applyWeights(layout, split.weightA, split.weightB);
        mHost.onSplitMoved();
        return true;
    }

    /** Commit a debounced keybind resize burst: resume PTY sizing and let listeners know. */
    private void finishPendingKeyResize() {
        if (mFinishKeyResizeRunnable != null) {
            mHostView.removeCallbacks(mFinishKeyResizeRunnable);
            mFinishKeyResizeRunnable = null;
        }
        if (mPendingKeyResizeSplit != null) {
            mPendingKeyResizeSplit = null;
            if (mPendingKeyResizeHold != null) mPendingKeyResizeHold.release();
            mPendingKeyResizeHold = null;
            mHost.onTreeGeometryChanged();
        }
    }

    /**
     * Apply one of the six automatic layouts to the active window without restarting any PTY, and
     * retain it as that window's layout policy so later splits and closes keep honouring it.
     */
    public boolean applyLayout(@NonNull String layout) {
        if (mActiveWindow == null || mActiveWindow.active == null) return false;
        if (!transformToLayout(mActiveWindow, layout)) return false;
        mActiveWindow.layoutPolicy = layout;
        render();
        mHost.onTreeGeometryChanged();
        return true;
    }

    /**
     * Advance the active window to the next layout in the cycle and retain it. An unmanaged window
     * adopts the first entry, so one press always produces a managed tiling rather than a no-op.
     */
    public boolean nextLayout() {
        if (mActiveWindow == null || mActiveWindow.active == null) return false;
        return applyLayout(nextLayoutAfter(mActiveWindow.layoutPolicy));
    }

    /** True for the six layout names this build accepts as a retained policy. */
    static boolean isKnownLayout(@Nullable String layout) {
        for (String candidate : LAYOUT_CYCLE) if (candidate.equals(layout)) return true;
        return false;
    }

    /** The next cycle entry after {@code current}; the first entry when unmanaged or unrecognized. */
    @NonNull
    static String nextLayoutAfter(@Nullable String current) {
        for (int i = 0; i < LAYOUT_CYCLE.length; i++) {
            if (LAYOUT_CYCLE[i].equals(current)) return LAYOUT_CYCLE[(i + 1) % LAYOUT_CYCLE.length];
        }
        return LAYOUT_CYCLE[0];
    }

    /** The active window's retained layout, or null when it is manually managed. */
    @Nullable
    public String activeLayoutPolicy() {
        return mActiveWindow == null ? null : mActiveWindow.layoutPolicy;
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

    /**
     * Rebuild {@code window}'s tree into {@code layout}. Pure topology: no render, no host
     * notification, no policy bookkeeping, so both the public entry point and the automatic reapply
     * path can share it.
     */
    private boolean transformToLayout(@NonNull Window window, @NonNull String layout) {
        List<Leaf> leaves = leavesOf(window.root);
        if (leaves.isEmpty()) return false;
        if (LAYOUT_STACK.equals(layout)) {
            // Stack reuses the existing temporary-maximize state, which is a property of the
            // foreground presentation rather than the tree, so only the active window can show it.
            if (window == mActiveWindow) mMaximizedLeaf = window.active;
            return true;
        }

        Node root;
        switch (layout) {
            case LAYOUT_DWINDLE:
                // Incremental: once a window is dwindle-managed, split() and close already leave the
                // tree in the shape this policy wants, so a reapply must not rebuild it (that would
                // throw away every divider the user dragged). Only the switch into dwindle lays the
                // existing panes out afresh, as if they had been spawned one after another.
                if (LAYOUT_DWINDLE.equals(window.layoutPolicy)) {
                    if (window == mActiveWindow) mMaximizedLeaf = null;
                    return true;
                }
                root = buildDwindle(leaves);
                break;
            case LAYOUT_GRID:
                root = buildGrid(leaves);
                break;
            case LAYOUT_TALL:
                root = buildMasterLayout(leaves, LinearLayout.HORIZONTAL, LinearLayout.VERTICAL);
                break;
            case LAYOUT_FAT:
                root = buildMasterLayout(leaves, LinearLayout.VERTICAL, LinearLayout.HORIZONTAL);
                break;
            case LAYOUT_HORIZONTAL:
                root = joinEvenly(new ArrayList<Node>(leaves), LinearLayout.HORIZONTAL);
                break;
            case LAYOUT_VERTICAL:
                root = joinEvenly(new ArrayList<Node>(leaves), LinearLayout.VERTICAL);
                break;
            default:
                return false;
        }
        if (window == mActiveWindow) mMaximizedLeaf = null;
        root.parent = null;
        window.root = root;
        return true;
    }

    /**
     * Recompute {@code window} from its retained layout after its pane set changed. No-op for a
     * manually managed window. Callers render and notify; this only reshapes the tree.
     */
    private void reapplyLayoutPolicy(@Nullable Window window) {
        if (window == null || window.layoutPolicy == null) return;
        if (!transformToLayout(window, window.layoutPolicy)) window.layoutPolicy = null;
    }

    /**
     * Drop the retained layout because the user hand-shaped the tree. Keeping it would mean the
     * next split silently discarded that shaping.
     */
    private void clearLayoutPolicy(@Nullable Window window) {
        if (window != null) window.layoutPolicy = null;
    }

    /** Reset every divider in the active window to an equal 1:1 ratio. */
    public boolean equalizeLayout() {
        if (mActiveWindow == null || mActiveWindow.root == null) return false;
        mMaximizedLeaf = null;
        forgetFocusShares(mActiveWindow);
        equalizeNode(mActiveWindow.root);
        render();
        mHost.onTreeGeometryChanged();
        return true;
    }

    /** Rotate the entire active pane tree geometrically by ninety degrees. */
    public boolean rotateLayout(boolean clockwise) {
        if (mActiveWindow == null || mActiveWindow.root == null) return false;
        mMaximizedLeaf = null;
        clearLayoutPolicy(mActiveWindow);
        rotateNode(mActiveWindow.root, clockwise);
        mActiveWindow.root.parent = null;
        render();
        mHost.onTreeGeometryChanged();
        return true;
    }

    /** Extract the focused pane and attach it as the requested outer edge of the window. */
    public boolean moveActivePaneToEdge(@NonNull String edge) {
        if (mActiveWindow == null || mActiveWindow.active == null
            || mActiveWindow.floating.contains(mActiveWindow.active)
            || !(mActiveWindow.root instanceof Split)) return false;
        final int orientation;
        final boolean activeFirst;
        switch (edge) {
            case EDGE_LEFT:
                orientation = LinearLayout.HORIZONTAL;
                activeFirst = true;
                break;
            case EDGE_RIGHT:
                orientation = LinearLayout.HORIZONTAL;
                activeFirst = false;
                break;
            case EDGE_UP:
                orientation = LinearLayout.VERTICAL;
                activeFirst = true;
                break;
            case EDGE_DOWN:
                orientation = LinearLayout.VERTICAL;
                activeFirst = false;
                break;
            default:
                return false;
        }

        mMaximizedLeaf = null;
        clearLayoutPolicy(mActiveWindow);
        Leaf active = mActiveWindow.active;
        Node remainder = detachLeaf(mActiveWindow, active);
        Split root = new Split();
        root.orientation = orientation;
        root.weightA = 1f;
        root.weightB = 1f;
        root.a = activeFirst ? active : remainder;
        root.b = activeFirst ? remainder : active;
        root.a.parent = root;
        root.b.parent = root;
        mActiveWindow.root = root;
        render();
        mHost.onTreesChanged();
        return true;
    }

    // --- Columns: consume and expel ---

    /** {@link #consumeWindow(Window, Window, boolean)} with the consumed window's panes after. */
    public boolean consumeWindow(@NonNull Window into, @NonNull Window source) {
        return consumeWindow(into, source, false);
    }

    /**
     * Consume, in Niri's sense ({@link ColumnPolicy}): {@code source}'s whole tree joins
     * {@code into} as a split beside {@code into}'s focused pane, before it when
     * {@code sourceFirst} (the window came from the left) and after it otherwise. The axis is the
     * one {@link #splitAuto} gives a split of that pane: its longer side while the window tiles
     * itself, the screen's longer side otherwise (side by side in landscape, stacked in portrait).
     * {@code source}'s floating panes float on in {@code into}, and its focused pane becomes
     * {@code into}'s. {@code source} leaves the controller; no session is closed. The caller takes
     * it out of its row. False, changing nothing, for one window twice, a Home float on either
     * side, or a window this controller does not hold.
     */
    public boolean consumeWindow(@NonNull Window into, @NonNull Window source,
                                 boolean sourceFirst) {
        if (into == source || into.isHomeFloat() || source.isHomeFloat()
            || !mWindows.contains(into) || !mWindows.contains(source)
            || into.root == null || into.active == null
            || source.root == null || source.active == null) return false;
        Leaf anchor = into.active;
        if (into.floating.contains(anchor)) anchor = firstLeaf(into.root);
        int orientation = isDwindleManaged(into) && into == mActiveWindow
            ? dwindleOrientationFor(anchor)
            : DwindleTilingPolicy.splitOrientationFor(mHostView.getWidth(), mHostView.getHeight());
        Node consumed = source.root;
        Split split = new Split();
        split.orientation = orientation;
        split.weightA = 1f;
        split.weightB = 1f;
        split.a = sourceFirst ? consumed : anchor;
        split.b = sourceFirst ? anchor : consumed;
        split.parent = anchor.parent;
        if (split.parent == null) {
            into.root = split;
        } else if (split.parent.a == anchor) {
            split.parent.a = split;
        } else {
            split.parent.b = split;
        }
        anchor.parent = split;
        consumed.parent = split;
        // The consumed window's floats keep their shape and z-order, above the floats already here.
        into.floating.addAll(source.floating);
        into.active = source.active;
        source.floating.clear();
        source.root = null;
        source.active = null;
        mWindows.remove(source);
        // A maximised pane would hide what was just pulled in; one of the consumed window's
        // was never this window's to keep.
        if (into == mActiveWindow || source == mActiveWindow) mMaximizedLeaf = null;
        if (mActiveWindow == source) setActiveWindow(null);
        // A managed window re-tiles around its new panes, as it does around a split.
        reapplyLayoutPolicy(into);
        if (into == mActiveWindow) {
            render();
            activePaneChanged();
        }
        mHost.onTreesChanged();
        return true;
    }

    /**
     * Expel, in Niri's sense ({@link ColumnPolicy}): {@code from}'s focused pane leaves it for a new
     * window of its own, whose tree is that one pane; the pane keeps its shell, its zoom and its
     * view. A focused float docks as the new window's root. {@code from} focuses the pane that
     * took the expelled one's place (or its first tiled pane), and re-tiles if it tiles itself.
     * The new window is not shown and not in any row: the caller places and shows it. Null,
     * changing nothing, for a Home float, a window this controller does not hold, a window of one
     * pane and no floats, which has nothing to expel it from, or a focused scratchpad.
     */
    @Nullable
    public Window expelPane(@NonNull Window from) {
        if (from.isHomeFloat() || !mWindows.contains(from) || from.active == null
            || from.root == null) return null;
        if (from.root instanceof Leaf && from.floating.isEmpty()) return null;
        Leaf leaf = from.active;
        // The scratchpad is its window's drop-down, summoned there by name; it never leaves.
        if (from.floating.contains(leaf) && isScratchpadLeaf(leaf)) return null;
        if (mMaximizedLeaf == leaf) mMaximizedLeaf = null;
        if (from.floating.contains(leaf)) {
            from.floating.remove(leaf);
            removeFloatContainer(leaf);
            leaf.floatFrac = null;
            leaf.floatRestoreFrac = null;
            leaf.appliedFloatFrac = null;
            from.active = firstLeaf(from.root);
        } else if (leaf.parent == null) {
            // The last tiled pane leaves while floats stay: the bottom-most float docks as the
            // tree, as when that pane's shell ends (onSessionFinished).
            from.root = null;
            dockLeaf(from, from.floating.get(0));
        } else {
            Node sibling = leaf.parent.a == leaf ? leaf.parent.b : leaf.parent.a;
            detachLeaf(from, leaf);
            from.active = firstLeaf(sibling);
        }
        leaf.parent = null;
        Window window = new Window(leaf);
        window.layoutPolicy = mDefaultLayoutPolicy;
        mWindows.add(window);
        reapplyLayoutPolicy(from);
        if (from == mActiveWindow) {
            render();
            activePaneChanged();
        }
        mHost.onTreesChanged();
        return window;
    }

    // --- Floating panes ---

    /**
     * Detach the focused tiled pane into a freely positioned float above the tree, or split a
     * focused float back into the tree. Returns one of FLOAT_TOGGLE_*. The window's last tiled
     * pane is refused: an empty tree has nothing to render behind the floats and nothing for a
     * later re-dock to split against.
     */
    public int toggleFloatActivePane() {
        // On a Home float the toggle docks it into the row, as its titlebar's Dock does. A widget's
        // terminal belongs to its widget and docks nowhere.
        if (mFocusedHomeFloat != null) {
            if (mFocusedHomeFloat.isHostedFloat()) return FLOAT_TOGGLE_NONE;
            dockHomeFloat(mFocusedHomeFloat);
            return FLOAT_TOGGLE_DOCKED;
        }
        if (mActiveWindow == null || mActiveWindow.active == null) return FLOAT_TOGGLE_NONE;
        Window window = mActiveWindow;
        Leaf leaf = window.active;
        if (window.floating.contains(leaf)) {
            dockLeaf(window, leaf);
            render();
            animateDockDepthLoss(leaf.session);
            activePaneChanged();
            mHost.onTreesChanged();
            return FLOAT_TOGGLE_DOCKED;
        }
        if (!(window.root instanceof Split)) {
            // A window of one pane floats whole, onto Home, when the host can take it out of the row.
            if (window.floating.isEmpty() && mHost.onFloatWindowOntoHome(window))
                return FLOAT_TOGGLE_FLOATED;
            return FLOAT_TOGGLE_SINGLE_PANE;
        }
        mMaximizedLeaf = null;
        detachLeaf(window, leaf);
        leaf.parent = null;
        leaf.floatFrac = defaultFloatFrac(window.floating.size());
        window.floating.add(leaf);
        // The survivors re-tile under a retained layout, exactly as if the pane had closed.
        reapplyLayoutPolicy(window);
        render();
        animateFloatDepthGain(leaf);
        activePaneChanged();
        mHost.onTreesChanged();
        return FLOAT_TOGGLE_FLOATED;
    }

    /**
     * Undock: depth is part of the transition, so the new float's shadow grows in on the same
     * clock as its FLIP move instead of popping to full elevation on the first frame. The
     * container's base elevation is constant; translationZ starts at its negative so the net
     * lift ramps 0 &#8594; FLOAT_ELEVATION_DP.
     */
    private void animateFloatDepthGain(@NonNull Leaf leaf) {
        if (!arePaneAnimationsEnabled()) return;
        FloatingPaneContainer container = mFloatContainers.get(leaf);
        if (container == null) return;
        container.setTranslationZ(-dp(FLOAT_ELEVATION_DP));
        container.setScaleX(0.99f);
        container.setScaleY(0.99f);
        container.animate()
            .translationZ(0f)
            .scaleX(1f).scaleY(1f)
            .setDuration(Motion.floatDepthMs(container.getContext()))
            .setInterpolator(PaneMotionOverlayView.standardInterpolator())
            .start();
    }

    /** Dock: the pane keeps its float lift while the FLIP move runs, then settles flat. */
    private void animateDockDepthLoss(@NonNull TerminalSession session) {
        if (!arePaneAnimationsEnabled()) return;
        FrameLayout frame = mPaneFrames.get(session);
        if (frame == null || frame.getParent() == null) return;
        frame.setTranslationZ(dp(FLOAT_ELEVATION_DP));
        frame.animate()
            .translationZ(0f)
            .setDuration(Motion.floatDepthMs(frame.getContext()))
            .setInterpolator(PaneMotionOverlayView.standardInterpolator())
            .start();
    }

    /** What a float's titlebar button does to it. */
    private void onTitlebarAction(@NonNull Leaf leaf, int action) {
        Window homeFloat = homeFloatOfLeaf(leaf);
        if (homeFloat != null) {
            switch (action) {
                case FloatTitlebarPolicy.ACTION_MINIMISE: minimiseHomeFloat(homeFloat); break;
                case FloatTitlebarPolicy.ACTION_MAXIMISE: toggleFloatMaximised(leaf); break;
                case FloatTitlebarPolicy.ACTION_DOCK: dockHomeFloat(homeFloat); break;
                case FloatTitlebarPolicy.ACTION_CLOSE:
                    // A Linux window's app is asked to close; its end removes the Float.
                    if (leaf.isLinux()) {
                        if (mLinuxPanes != null) mLinuxPanes.close(leaf.linuxWindowId);
                    } else {
                        leaf.session.finishIfRunning();
                    }
                    break;
                default: break;
            }
            return;
        }
        switch (action) {
            case FloatTitlebarPolicy.ACTION_MINIMISE: minimiseFloat(leaf); break;
            case FloatTitlebarPolicy.ACTION_MAXIMISE: toggleFloatMaximised(leaf); break;
            case FloatTitlebarPolicy.ACTION_DOCK: dockFloat(leaf); break;
            case FloatTitlebarPolicy.ACTION_CLOSE: closeFloat(leaf); break;
            default: break;
        }
    }

    /**
     * Whether {@code leaf}'s titlebar has somewhere for Minimise to go: a Home float goes into its
     * chip, and the scratchpad hides, as its toggle does. A window's floating pane has nowhere.
     */
    private boolean hasMinimiseTarget(@NonNull Leaf leaf) {
        return isScratchpadLeaf(leaf) || homeFloatOfLeaf(leaf) != null;
    }

    /** Close a float from its titlebar: its shell ends, as closing a pane's does. */
    private void closeFloat(@NonNull Leaf leaf) {
        Window window = mActiveWindow;
        if (window == null || !window.floating.contains(leaf)) return;
        leaf.session.finishIfRunning();
    }

    /** Minimise a float from its titlebar. The scratchpad hides and its shell keeps running. */
    private void minimiseFloat(@NonNull Leaf leaf) {
        Window window = mActiveWindow;
        if (window == null || !window.floating.contains(leaf) || !hasMinimiseTarget(leaf)) return;
        if (leaf != mHidingScratchpadLeaf) hideScratchpad(window, leaf);
    }

    /**
     * Maximise a float to the whole room of its host, or restore the size and spot it had. The
     * float stays a float: chrome, focus and its place in the z-order are untouched.
     */
    void toggleFloatMaximised(@NonNull Leaf leaf) {
        Window window = homeFloatOfLeaf(leaf);
        if (window == null) window = mActiveWindow;
        if (window == null || !window.floating.contains(leaf)) return;
        // From what is on screen when the float is currently clamped, as a drag would.
        RectF current = leaf.appliedFloatFrac != null ? leaf.appliedFloatFrac
            : leaf.floatFrac != null ? leaf.floatFrac : defaultFloatFrac(0);
        FloatTitlebarPolicy.Toggle toggle =
            FloatTitlebarPolicy.toggleMaximise(current, leaf.floatRestoreFrac);
        leaf.floatFrac = toggle.frac;
        leaf.floatRestoreFrac = toggle.restoreFrac;
        FloatingPaneContainer container = containerOf(leaf);
        if (container != null) {
            container.onMaximisedChanged();
            applyFloatBounds(leaf, container);
        }
        // With the keyboard up a maximised Home float shrinks above it and a restored one lifts.
        if (homeFloatOfLeaf(leaf) != null) applyHomeFloatLift();
    }

    /** The handle's menu on screen, so a second long press replaces it rather than stacking. */
    @Nullable private AnchoredMenu mHandleMenu;

    /**
     * The menu a long press on a float's drag handle opens, anchored to its titlebar: the
     * window's name, then {@link FloatTitlebarPolicy#handleMenu}'s rows.
     */
    private void showHandleMenu(@NonNull Leaf leaf, @NonNull FloatingPaneContainer container) {
        if (!container.isAttachedToWindow()) return;
        if (mHandleMenu != null) mHandleMenu.dismiss();
        android.content.Context context = container.getContext();
        int ink = M3.onSurface(context);
        AnchoredMenuTheme theme = new AnchoredMenuTheme() {
            @Override public int textColor() { return ink; }
            @Override public int selectedTextColor() { return ink; }
            @Override public int opacityPercent() { return 0; }
            @Override public boolean blurEnabled() { return false; }
            @Override public int blurRadiusDp() { return 0; }
        };
        AnchoredMenu menu = new AnchoredMenu(container, theme);
        mHandleMenu = menu;
        MenuRowFactory rows = new MenuRowFactory(context, theme);
        LinearLayout shell = rows.newShell();
        int tintBase = M3.surfaceContainer(context) & 0x00FFFFFF;
        addHandleMenuTitle(shell, handleMenuTitle(leaf));
        rows.addDivider(shell);
        for (int action : FloatTitlebarPolicy.handleMenu()) {
            if (action != FloatTitlebarPolicy.ACTION_DOCK) continue;
            rows.addActionRow(shell, context.getString(R.string.titlebar_menu_dock), tintBase, () -> {
                menu.dismiss();
                onTitlebarAction(leaf, action);
            });
        }
        menu.show(MenuSpec.of(shell, tintBase)
            .tightWrap(true)
            .minimumOpacityPercent(90)
            .verticalScrollbar(false)
            .animateEntry(arePaneAnimationsEnabled())
            .onDismiss(() -> {
                if (mHandleMenu == menu) mHandleMenu = null;
            })
            .build(), container.titlebar());
    }

    /**
     * The handle menu's header: the window's name, one line. It wraps rather than matching the
     * shell, because a vertical LinearLayout measured at most leaves a match-parent child out of
     * its own width: the menu took the Dock row's width and cut "home" to "ho…". Wrapped, the
     * name widens the menu up to the menu's cap, and only a name longer than that ellipsizes.
     */
    @NonNull
    static TextView addHandleMenuTitle(@NonNull LinearLayout shell, @NonNull String name) {
        android.content.Context context = shell.getContext();
        float density = context.getResources().getDisplayMetrics().density;
        TextView title = new TextView(context);
        title.setText(name);
        M3.textAppearance(title, com.google.android.material.R.attr.textAppearanceTitleSmall);
        title.setTextColor(M3.onSurfaceVariant(context));
        title.setSingleLine(true);
        title.setEllipsize(android.text.TextUtils.TruncateAt.END);
        title.setPadding(Math.round(8 * density), Math.round(6 * density),
            Math.round(8 * density), Math.round(2 * density));
        shell.addView(title, new LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        return title;
    }

    /**
     * The name the handle's menu carries: the window's own name when the user gave it one, the
     * shell's session name (the scratchpad's), else what its chip reads.
     */
    @NonNull
    private String handleMenuTitle(@NonNull Leaf leaf) {
        Window homeFloat = homeFloatOfLeaf(leaf);
        if (homeFloat != null && homeFloat.name != null && !homeFloat.name.isEmpty())
            return homeFloat.name;
        String session = leaf.session == null ? null : leaf.session.mSessionName;
        if (session != null && !session.isEmpty()) return session;
        if (leaf.isLinux()) return mHostView.getContext().getString(R.string.linux_window_app);
        return TerminalWindowBar.titleOf(TerminalWindowBar.itemFor(leaf.session, 0).label);
    }

    /** Send a float back into the tiled tree from its titlebar. */
    private void dockFloat(@NonNull Leaf leaf) {
        Window window = mActiveWindow;
        if (window == null || !window.floating.contains(leaf)) return;
        dockLeaf(window, leaf);
        render();
        animateDockDepthLoss(leaf.session);
        activePaneChanged();
        mHost.onTreesChanged();
    }

    /** Whether the active window's focused pane is currently floating. */
    public boolean isActivePaneFloating() {
        return mActiveWindow != null && mActiveWindow.active != null
            && mActiveWindow.floating.contains(mActiveWindow.active);
    }

    /** How many of the active window's panes are floating. */
    public int activeFloatingPaneCount() {
        return mActiveWindow == null ? 0 : mActiveWindow.floating.size();
    }

    // ------------------------------------------------------------------ Home floats

    /** How long Minimise's flight into the chip takes. */
    private static final long HOME_FLOAT_MINIMISE_MS = 240L;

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

    /** Whether Home floats wear a glass slab: under Trmx even with the terminal's own glass off. */
    private boolean homeFloatGlassActive() {
        return PaneGlass.isActive(homeFloatStyle());
    }

    private boolean isHomeFloatSession(@NonNull TerminalSession session) {
        for (Leaf leaf : mHomeFloatContainers.keySet()) if (leaf.session == session) return true;
        return false;
    }

    @Nullable
    private FloatGlass floatGlassOf(@NonNull FloatingPaneContainer container) {
        return container.mIsHomeFloat ? mHomeFloatGlass : mWindowFloatGlass;
    }

    public void setHomeFloatLayer(@Nullable HomeFloatLayer layer) {
        if (mHomeFloatLayer == layer) return;
        if (mHomeFloatLayer != null) {
            mHomeFloatLayer.setListener(null);
            for (Window w : mHomeFloats) if (w.active != null) removeFloatContainer(w.active);
        }
        mHomeFloatLayer = layer;
        if (layer == null) return;
        layer.setListener(new HomeFloatLayer.Listener() {
            @Override public void onHomePageShown(int page) {
                applyHomeFloatPage();
            }

            @Override public void onPressBesideFloats(float rawX, float rawY) {
                // A widget's terminal sits under the layer, in the grid: a tap on the focused
                // one is a tap on it, not beside it.
                if (pressIsOnFocusedHostedFloat(rawX, rawY)) return;
                releaseHomeFloatFocus();
                mHost.onTapBesideHomeFloats();
            }

            @Override public boolean floatYieldsSideways(@NonNull View child, float x, float y) {
                if (!(child instanceof FloatingPaneContainer)) return false;
                FloatingPaneContainer container = (FloatingPaneContainer) child;
                // A press just under a titlebar button is the button's too (its reach); the
                // titlebar moves the float, and the resize corner sizes it.
                boolean onChrome = y < titlebarBandPx() || container.buttonReachAt(x, y) != null
                    || container.dragModeAt(x, y) == FloatingPaneContainer.DRAG_RESIZE;
                // A swipe on a Linux window's picture is the app's; beside it and on the titlebar Home pages.
                if (container.mLeaf.isLinux()) return onChrome;
                return terminalYieldsSideways(mPaneViews.get(container.mLeaf.session), onChrome);
            }
        });
        // Fractions only become pixels against the live room: a turn or a resize re-lays them.
        layer.addOnLayoutChangeListener((v, l, t, r, b, ol, ot, or, ob) -> {
            if ((r - l) != (or - ol) || (b - t) != (ob - ot)) relayHomeFloats();
        });
        for (Window w : mHomeFloats) attachHomeFloatContainer(w);
        applyHomeFloatPage();
    }

    @Nullable
    public HomeFloatLayer homeFloatLayer() {
        return mHomeFloatLayer;
    }

    /**
     * Opens a Home float around {@code shell} on Home page {@code page}: a window of its own whose
     * one pane floats over that page, born a window inside the room
     * ({@link HomeFloatPolicy#birthFrac()}), raised and focused. It is never in the
     * Terminal's row and never keeps the Terminal alive; the host keeps the row and only hears
     * that the floats changed.
     */
    @NonNull
    public Window openHomeFloat(@NonNull TerminalSession shell, int page) {
        Leaf leaf = new Leaf(shell);
        leaf.fontSize = inheritableFontSize(mActiveWindow == null ? null : mActiveWindow.active);
        leaf.floatFrac = homeFloatBirthFrac(Math.max(0, page));
        Window w = new Window(leaf);
        w.root = null;
        w.floating.add(leaf);
        setHomePage(w, Math.max(0, page));
        mWindows.add(w);
        mHomeFloats.add(w);
        mPendingFloatEntryLeaf = leaf;
        attachHomeFloatContainer(w);
        if (mPendingFloatEntryLeaf == leaf) mPendingFloatEntryLeaf = null;
        focusHomeFloat(w);
        mHost.onTreesChanged();
        mHost.onHomeFloatsChanged();
        return w;
    }

    /**
     * Opens a Home float around Linux window {@code id} on Home page {@code page} (#388): the
     * window's page ({@link LinuxPanes#frameOf}, which the caller made with the window a pane)
     * is the float's picture. It takes the size a float is born at, centred on the finger at
     * ({@code fingerX}, {@code fingerY}) in window coordinates ({@link HomeFloatPolicy#dropFrac}),
     * raised and focused. Null, changing nothing, when the layer or the page is missing. Not in
     * {@link #mWindows}: it has no shell for the Terminal's lists to read.
     */
    @Nullable
    public Window openLinuxHomeFloat(long id, int page, float fingerX, float fingerY) {
        HomeFloatLayer layer = mHomeFloatLayer;
        if (layer == null || mLinuxPanes == null || mLinuxPanes.frameOf(id) == null
            || hasLinuxFloat(id)) return null;
        layer.getLocationInWindow(mLinuxPaneAt);
        Leaf leaf = Leaf.linux(id);
        leaf.floatFrac = linuxDropFrac(fingerX - mLinuxPaneAt[0], fingerY - mLinuxPaneAt[1]);
        Window w = new Window(leaf);
        w.root = null;
        w.floating.add(leaf);
        setHomePage(w, Math.max(0, page));
        mHomeFloats.add(w);
        mPendingFloatEntryLeaf = leaf;
        attachHomeFloatContainer(w);
        if (mPendingFloatEntryLeaf == leaf) mPendingFloatEntryLeaf = null;
        focusHomeFloat(w);
        mHost.onTreesChanged();
        mHost.onHomeFloatsChanged();
        return w;
    }

    /** The shape a Linux window dropped at ({@code layerX}, {@code layerY}) in the float layer takes, as fractions of the float room. */
    @NonNull
    private RectF linuxDropFrac(float layerX, float layerY) {
        Rect room = homeFloatRoom();
        RectF birth = HomeFloatPolicy.birthFrac(room, homeFloatEdgeTopPx(),
            raisedKeyboardTopInLayerPx(), keyboardGapPx(),
            dp(FLOAT_MIN_WIDTH_DP), dp(FLOAT_MIN_HEIGHT_DP), titlebarBandPx());
        return HomeFloatPolicy.dropFrac(birth, layerX - room.left, layerY - room.top,
            room.width(), room.height(), dp(FLOAT_MIN_WIDTH_DP), dp(FLOAT_MIN_HEIGHT_DP),
            titlebarBandPx());
    }

    /**
     * The room Linux Floats live in and the bounds one dropped at ({@code x}, {@code y}) would
     * take, in window coordinates (left, top, right, bottom), into {@code room} and {@code
     * bounds}; false while there is no float layer. Writes the arrays only.
     */
    public boolean linuxFloatBounds(float x, float y, @NonNull float[] room, @Nullable float[] bounds) {
        HomeFloatLayer layer = mHomeFloatLayer;
        if (layer == null || layer.getWidth() <= 0) return false;
        Rect r = homeFloatRoom();
        layer.getLocationInWindow(mLinuxPaneAt);
        float ox = mLinuxPaneAt[0];
        float oy = mLinuxPaneAt[1];
        room[0] = ox + r.left;
        room[1] = oy + r.top;
        room[2] = ox + r.right;
        room[3] = oy + r.bottom;
        if (bounds != null) {
            RectF frac = linuxDropFrac(x - ox, y - oy);
            bounds[0] = ox + r.left + frac.left * r.width();
            bounds[1] = oy + r.top + frac.top * r.height();
            bounds[2] = ox + r.left + frac.right * r.width();
            bounds[3] = oy + r.top + frac.bottom * r.height();
        }
        return true;
    }

    /**
     * The shape a float born on Home page {@code page} takes: a window inside the room
     * ({@link HomeFloatPolicy#birthFrac(Rect, int, int, int, int, int, int)}) on a page that shows
     * no float, else the first position of the stepping sequence no float shown there stands on
     * ({@link HomeFloatPolicy#openingFrac}), whatever order the floats were raised in, so a new
     * float never hides another's titlebar. Read before the new float joins the floats.
     */
    @NonNull
    private RectF homeFloatBirthFrac(int pageIndex) {
        int page = homePageIdAt(pageIndex);
        List<RectF> shown = new ArrayList<>();
        for (Window other : mHomeFloats) {
            if (other.active != null && other.active.floatFrac != null
                && HomeFloatPolicy.shownOn(other.homePageId, other.minimised, page))
                shown.add(other.active.floatFrac);
        }
        Rect room = homeFloatRoom();
        RectF birth = HomeFloatPolicy.birthFrac(room, homeFloatEdgeTopPx(),
            raisedKeyboardTopInLayerPx(), keyboardGapPx(),
            dp(FLOAT_MIN_WIDTH_DP), dp(FLOAT_MIN_HEIGHT_DP), titlebarBandPx());
        return HomeFloatPolicy.openingFrac(shown, birth, room.width(), room.height(),
            dp(HomeFloatPolicy.CASCADE_STEP_RIGHT_DP), titlebarBandPx());
    }

    /** How many Home floats there are, open or minimised, across every page. */
    public int homeFloatCount() {
        return mHomeFloats.size();
    }

    /** Every Home float, across all pages, in z-order (last on top). */
    @NonNull
    public List<Window> homeFloats() {
        List<Window> out = new ArrayList<>(mHomeFloats.size());
        for (Window w : mHomeFloats) if (!w.isLinuxFloat()) out.add(w);
        return out;
    }

    /** Every Home float, Linux windows' too (#388), in z-order: what Home's chips stand for. */
    @NonNull
    public List<Window> allHomeFloats() {
        return new ArrayList<>(mHomeFloats);
    }

    /** Whether any Home float holds Linux window {@code id}. */
    public boolean hasLinuxFloat(long id) {
        for (Window w : mHomeFloats) if (w.isLinuxFloat() && w.active.linuxWindowId == id) return true;
        return false;
    }

    /** The Home float with this window id, or null. */
    @Nullable
    public Window homeFloatById(long windowId) {
        for (Window w : mHomeFloats) if (w.id == windowId) return w;
        return null;
    }

    /** The Home float showing {@code session}, or null when it is a pane of the row or of nothing. */
    @Nullable
    public Window homeFloatOf(@Nullable TerminalSession session) {
        if (session == null) return null;
        for (Window w : mHomeFloats)
            if (w.active != null && w.active.session == session) return w;
        return null;
    }

    /** The Home float whose pane is {@code leaf} (a shell's or a Linux window's), or null. */
    @Nullable
    private Window homeFloatOfLeaf(@NonNull Leaf leaf) {
        for (Window w : mHomeFloats) if (w.active == leaf) return w;
        return null;
    }

    /** The Home float holding focus, or null while Home or a window has it. */
    @Nullable
    public Window focusedHomeFloat() {
        return mFocusedHomeFloat;
    }

    /**
     * Gives {@code w} focus: raised over the other floats, its pane takes the keyboard. A hosted
     * float takes it only while its widget is on screen, and is raised over nothing.
     */
    public void focusHomeFloat(@NonNull Window w) {
        boolean hosted = mHostedFloats.contains(w);
        if ((!hosted && !mHomeFloats.contains(w)) || w.active == null) return;
        if (hosted && !isHostedFloatInSlot(w)) return;
        boolean changed = mFocusedHomeFloat != w;
        mFocusedHomeFloat = w;
        if (!hosted && mHomeFloats.indexOf(w) != mHomeFloats.size() - 1) {
            mHomeFloats.remove(w);
            mHomeFloats.add(w);
        }
        FloatingPaneContainer container = mHomeFloatContainers.get(w.active);
        com.termux.app.window.WindowLayers.raiseWithin(container);
        updateActiveBorders();
        focusActiveView();
        applyHomeFloatLift();
        if (changed) activePaneChanged();
    }

    /**
     * Home takes focus back from the focused Home float, if one has it: a press beside the floats,
     * the page turned away, the wall gone to the Terminal. The host closes the keyboard it raised.
     */
    public void releaseHomeFloatFocus() {
        releaseHomeFloatFocus(false);
    }

    /**
     * The focused Home float hands focus to another window of the tiling desktop: the same
     * release, which the host hears as a hand-over (the keyboard stays) rather than as a release
     * that closes the keyboard.
     */
    public void handHomeFloatFocusToWindow() {
        releaseHomeFloatFocus(RELEASE_HANDED_OVER);
    }

    /** How the focused Home float let go: plain, its page turned away, or handed to a window. */
    private static final int RELEASE_PLAIN = 0;
    private static final int RELEASE_TURNED_AWAY = 1;
    private static final int RELEASE_HANDED_OVER = 2;

    /**
     * {@link #releaseHomeFloatFocus()}; {@code turnedAway} when Home's page turned away from the
     * float, which the host hears as a turn (its keyboard rides with the page) rather than as a
     * release that closes the keyboard.
     */
    private void releaseHomeFloatFocus(boolean turnedAway) {
        releaseHomeFloatFocus(turnedAway ? RELEASE_TURNED_AWAY : RELEASE_PLAIN);
    }

    private void releaseHomeFloatFocus(int how) {
        if (mFocusedHomeFloat == null) return;
        mFocusedHomeFloat = null;
        applyHomeFloatLift();
        updateActiveBorders();
        activePaneChanged();
        if (how == RELEASE_TURNED_AWAY) mHost.onHomeFloatTurnedAway();
        else if (how == RELEASE_HANDED_OVER) mHost.onHomeFloatFocusHandedOver();
        else mHost.onHomeFloatFocusReleased();
    }

    /** Tucks {@code w} into its chip; its shell keeps running, and Home has the focus again. */
    public void minimiseHomeFloat(@NonNull Window w) {
        if (!mHomeFloats.contains(w) || w.minimised) return;
        if (w == mFocusedHomeFloat) releaseHomeFloatFocus();
        w.minimised = true;
        FloatingPaneContainer container = w.active == null ? null : mHomeFloatContainers.get(w.active);
        if (container == null || container.getVisibility() != View.VISIBLE
            || !arePaneAnimationsEnabled() || !flyIntoChip(w, container)) {
            if (container != null) settleMinimiseFlight(container);
            applyHomeFloatPage();
        }
        mHost.onHomeFloatsChanged();
    }

    /** Minimise all floats: every Home float, on every page, into its chip. */
    public void minimiseAllHomeFloats() {
        for (Window w : new ArrayList<>(mHomeFloats)) minimiseHomeFloat(w);
    }

    /**
     * Brings {@code w} back from its chip and focuses it. The host pages Home to the float's page
     * first; a float restored onto a page not on screen waits there, unfocused.
     */
    public void restoreHomeFloat(@NonNull Window w) {
        if (!mHomeFloats.contains(w)) return;
        boolean wasMinimised = w.minimised;
        w.minimised = false;
        FloatingPaneContainer container = w.active == null ? null : mHomeFloatContainers.get(w.active);
        if (container != null) settleMinimiseFlight(container);
        applyHomeFloatPage();
        if (wasMinimised && container != null && container.getVisibility() == View.VISIBLE) {
            mPendingFloatEntryLeaf = w.active;
            maybeAnimateFloatEntry(w.active, container);
        }
        if (container == null || container.getVisibility() == View.VISIBLE) focusHomeFloat(w);
        if (wasMinimised) mHost.onHomeFloatsChanged();
    }

    /** Restore floats: every minimised Home float comes back onto its page. */
    public void restoreHomeFloats() {
        boolean any = false;
        for (Window w : mHomeFloats) {
            if (!w.minimised) continue;
            w.minimised = false;
            FloatingPaneContainer container = w.active == null ? null : mHomeFloatContainers.get(w.active);
            if (container != null) settleMinimiseFlight(container);
            any = true;
        }
        if (!any) return;
        applyHomeFloatPage();
        mHost.onHomeFloatsChanged();
    }

    /**
     * Dock on a Home float: it leaves Home and becomes a tiled window whose one pane is its tree.
     * The host puts it in the Terminal's row right after the current window and slides there.
     */
    public void dockHomeFloat(@NonNull Window w) {
        if (!mHomeFloats.contains(w) || w.active == null) return;
        Leaf leaf = w.active;
        boolean wasFocused = w == mFocusedHomeFloat;
        if (leaf.isLinux()) {
            // A Linux window has no tree of its own: it goes back to the row as its own window.
            long id = leaf.linuxWindowId;
            removeHomeFloat(w);
            if (mLinuxPanes != null) mLinuxPanes.floatDocked(id);
            return;
        }
        mHomeFloats.remove(w);
        removeFloatContainer(leaf);
        w.floating.remove(leaf);
        leaf.parent = null;
        leaf.floatFrac = null;
        leaf.floatRestoreFrac = null;
        leaf.appliedFloatFrac = null;
        w.root = leaf;
        w.active = leaf;
        w.homePageId = HomeFloatPolicy.NOT_HOME_FLOAT;
        w.minimised = false;
        w.layoutPolicy = mDefaultLayoutPolicy;
        if (wasFocused) mFocusedHomeFloat = null;
        mHost.onHomeFloatDocked(w);
        mHost.onTreesChanged();
        mHost.onHomeFloatsChanged();
    }

    /**
     * Ctrl+Alt+F on a window of the row that holds one pane: the window floats onto Home page
     * {@code page} as a Home float, born a window inside the room and focused. False for a window of several
     * panes, whose focused pane floats inside it instead ({@link #toggleFloatActivePane}). The host
     * takes it out of the row.
     */
    public boolean floatWindowOntoHome(@NonNull Window w, int page) {
        if (w.isHomeFloat() || !(w.root instanceof Leaf) || !w.floating.isEmpty()) return false;
        Leaf leaf = (Leaf) w.root;
        if (mActiveWindow == w) {
            // The pane host lets go of the pane before the float layer takes it.
            setActiveWindow(null);
            mMaximizedLeaf = null;
            render();
        }
        w.root = null;
        leaf.parent = null;
        leaf.floatFrac = homeFloatBirthFrac(Math.max(0, page));
        leaf.floatRestoreFrac = null;
        w.floating.add(leaf);
        w.active = leaf;
        setHomePage(w, Math.max(0, page));
        w.minimised = false;
        w.layoutPolicy = null;
        mHomeFloats.add(w);
        attachHomeFloatContainer(w);
        focusHomeFloat(w);
        mHost.onTreesChanged();
        mHost.onHomeFloatsChanged();
        return true;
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
        setHomeFloatObstructions(roomTopOnScreenPx, dockTopOnScreenPx, keyboardTopOnScreenPx,
            marginPx, -1);
    }

    /**
     * The same, with where the in-app keyboard will stand once raised
     * ({@code predictedKeyboardTopOnScreenPx}, -1 when unknown), which a float born with the
     * keyboard down aims its bottom at.
     */
    public void setHomeFloatObstructions(int roomTopOnScreenPx, int dockTopOnScreenPx,
                                         int keyboardTopOnScreenPx, int marginPx,
                                         int predictedKeyboardTopOnScreenPx) {
        mHomePredictedKeyboardTopOnScreenPx = predictedKeyboardTopOnScreenPx;
        int margin = Math.max(0, marginPx);
        boolean roomMoved = roomTopOnScreenPx != mHomeRoomTopOnScreenPx
            || dockTopOnScreenPx != mHomeDockTopOnScreenPx || margin != mHomeFloatMarginPx;
        boolean keyboardMoved = keyboardTopOnScreenPx != mHomeKeyboardTopOnScreenPx;
        mHomeRoomTopOnScreenPx = roomTopOnScreenPx;
        mHomeDockTopOnScreenPx = dockTopOnScreenPx;
        mHomeKeyboardTopOnScreenPx = keyboardTopOnScreenPx;
        mHomeFloatMarginPx = margin;
        rememberRaisedKeyboard();
        if (roomMoved) relayHomeFloats();
        else if (keyboardMoved) applyHomeFloatLift();
    }

    /** Notes where the keyboard stands while it is up, for floats born while it is down. */
    private void rememberRaisedKeyboard() {
        HomeFloatLayer layer = mHomeFloatLayer;
        int top = homeKeyboardTopInLayerPx();
        if (layer == null || top < 0 || layer.getHeight() <= 0) return;
        mRaisedKeyboardRisePx = Math.max(0, layer.getHeight() - top);
        mRaisedKeyboardLandscape = HomeFloatPolicy.isLandscape(layer.getWidth(), layer.getHeight());
    }

    private void attachHomeFloatContainer(@NonNull Window w) {
        HomeFloatLayer layer = mHomeFloatLayer;
        Leaf leaf = w.active;
        if (layer == null || leaf == null) return;
        FloatingPaneContainer existing = mHomeFloatContainers.get(leaf);
        if (existing != null && existing.getParent() == layer) return;
        if (existing != null) removeFloatContainer(leaf);
        FloatingPaneContainer container = new FloatingPaneContainer(leaf, w);
        mHomeFloatContainers.put(leaf, container);
        layer.addView(container, new FrameLayout.LayoutParams(0, 0));
        placeMotionOverlay();
        applyFloatBounds(leaf, container);
        container.setVisibility(HomeFloatPolicy.shownOn(w.homePageId, w.minimised,
            homePageIdAt(layer.page()))
            ? View.VISIBLE : View.GONE);
        if (container.getVisibility() == View.VISIBLE) maybeAnimateFloatEntry(leaf, container);
        updateHomeFloatBorders();
    }

    /** How many Home floats stand on Home page {@code page}, minimised ones included. */
    public int homeFloatCountOn(int page) {
        int count = 0;
        int id = homePageIdAt(page);
        for (Window w : mHomeFloats) if (w.homePageId == id) count++;
        return count;
    }

    /** The Home page ids in order, from the host; empty before it says (a position is then its id). */
    @NonNull private java.util.function.Supplier<List<Integer>> mHomePageIds =
        java.util.Collections::emptyList;

    /** Where the Home pages' ids come from: the wall's page store, in pager order. */
    public void setHomePageIds(@NonNull java.util.function.Supplier<List<Integer>> ids) {
        mHomePageIds = ids;
        onHomePagesChanged();
    }

    /** The id of the Home page at pager position {@code index} (the last page when past it). */
    private int homePageIdAt(int index) {
        List<Integer> ids = mHomePageIds.get();
        if (ids.isEmpty()) return Math.max(0, index);
        return ids.get(Math.max(0, Math.min(index, ids.size() - 1)));
    }

    private void setHomePage(@NonNull Window w, int pageIndex) {
        w.homePageId = homePageIdAt(pageIndex);
        List<Integer> ids = mHomePageIds.get();
        w.lastHomeIndex = ids.isEmpty() ? Math.max(0, pageIndex)
            : Math.max(0, Math.min(pageIndex, ids.size() - 1));
    }

    /**
     * The Home pages changed (moved, added, set aside or back): each float stays on its page by
     * id, so only the positions are read again, and the floats shown follow the page on screen.
     */
    public void onHomePagesChanged() {
        List<Integer> ids = mHomePageIds.get();
        boolean moved = false;
        if (!ids.isEmpty()) {
            for (Window w : mHomeFloats) {
                int at = ids.indexOf(w.homePageId);
                if (at >= 0 && at != w.lastHomeIndex) {
                    w.lastHomeIndex = at;
                    moved = true;
                }
            }
        }
        applyHomeFloatPage();
        if (moved) mHost.onHomeFloatsChanged();
    }

    /**
     * Home page {@code removedId} is gone for good: a float on it stands on the page now in its
     * position (the new last when that was the last), its shell kept.
     */
    public void homePageRemoved(int removedId) {
        List<Integer> ids = mHomePageIds.get();
        if (ids.isEmpty()) return;
        boolean moved = false;
        for (Window w : mHomeFloats) {
            if (w.homePageId != removedId) continue;
            setHomePage(w, w.lastHomeIndex);
            moved = true;
        }
        if (!moved) return;
        applyHomeFloatPage();
        mHost.onHomeFloatsChanged();
    }

    /** Shows the floats of the Home page on screen and hides every other page's. */
    private void applyHomeFloatPage() {
        HomeFloatLayer layer = mHomeFloatLayer;
        if (layer == null) return;
        int page = homePageIdAt(layer.page());
        Window focusedHidden = null;
        for (Window w : mHomeFloats) {
            FloatingPaneContainer container = w.active == null ? null : mHomeFloatContainers.get(w.active);
            if (container == null) continue;
            boolean shown = HomeFloatPolicy.shownOn(w.homePageId, w.minimised, page);
            int visibility = shown ? View.VISIBLE : View.GONE;
            if (container.getVisibility() != visibility) container.setVisibility(visibility);
            if (!shown && w == mFocusedHomeFloat) focusedHidden = w;
        }
        // The page's floats meet a keyboard already up; the last page's give their shape back.
        applyHomeFloatLift();
        // The page turned away from the focused float: Home has the focus again, and the float
        // takes it back when its page is in front again, as the page was left.
        if (focusedHidden != null) {
            mTurnedAwayFloats.put(focusedHidden.homePageId, focusedHidden);
            releaseHomeFloatFocus(true);
        }
        if (mFocusedHomeFloat != null || mTurnedAwayFloats.isEmpty()) return;
        Window back = mTurnedAwayFloats.remove(page);
        if (back != null && mHomeFloats.contains(back) && back.homePageId == page
            && HomeFloatPolicy.shownOn(back.homePageId, back.minimised, page))
            focusHomeFloat(back);
    }

    private void relayHomeFloats() {
        for (Map.Entry<Leaf, FloatingPaneContainer> entry : mHomeFloatContainers.entrySet()) {
            // A float on its way into its chip keeps the place its flight set out from: the room
            // the chips take from the others is measured while it flies. It is laid out on landing.
            if (entry.getValue().mFlying) continue;
            applyFloatBounds(entry.getKey(), entry.getValue());
        }
        applyHomeFloatLift();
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

    /**
     * The top of the keyboard raised, in the float layer's pixels, as far as it is known
     * ({@link HomeFloatPolicy#raisedKeyboardTopPx}): live while it is up, else as last seen in
     * this orientation, else -1.
     */
    private int raisedKeyboardTopInLayerPx() {
        HomeFloatLayer layer = mHomeFloatLayer;
        if (layer == null) return -1;
        boolean sameOrientation = mRaisedKeyboardLandscape
            == HomeFloatPolicy.isLandscape(layer.getWidth(), layer.getHeight());
        int predicted = -1;
        if (mHomePredictedKeyboardTopOnScreenPx >= 0) {
            int[] onScreen = new int[2];
            layer.getLocationOnScreen(onScreen);
            predicted = Math.max(0, mHomePredictedKeyboardTopOnScreenPx - onScreen[1]);
        }
        return HomeFloatPolicy.raisedKeyboardTopPx(homeKeyboardTopInLayerPx(), predicted,
            mRaisedKeyboardRisePx, sameOrientation, layer.getHeight());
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
     * ({@link FloatingPaneContainer#layoutRoom}). Terminal widgets are lifted by their cursor row.
     */
    private void applyHomeFloatLift() {
        for (Window w : mHomeFloats) {
            FloatingPaneContainer container = w.active == null ? null : mHomeFloatContainers.get(w.active);
            if (container == null || container.mFlying) continue;
            // Re-laid only when the room it should have changed: this runs on cursor moves too.
            Rect laidOut = container.mLaidOutRoom != null ? container.mLaidOutRoom : container.room();
            if (!laidOut.equals(container.layoutRoom())) applyFloatBounds(w.active, container);
        }
        for (Window w : mHostedFloats) {
            HostedFloatContainer container = mHostedContainers.get(w);
            if (container != null) container.applyLift(w == mFocusedHomeFloat);
        }
    }

    /** The keyboard's top in the float layer's pixels, or -1 while the keyboard is down. */
    private int homeKeyboardTopInLayerPx() {
        HomeFloatLayer layer = mHomeFloatLayer;
        if (layer == null || mHomeKeyboardTopOnScreenPx < 0) return -1;
        int[] onScreen = new int[2];
        layer.getLocationOnScreen(onScreen);
        return Math.max(0, mHomeKeyboardTopOnScreenPx - onScreen[1]);
    }

    /**
     * Minimise's flight: the float shrinks into its window chip in the bar, or, with no chip to aim
     * at, down and away toward the dock. Hidden when it lands.
     */
    private boolean flyIntoChip(@NonNull Window w, @NonNull FloatingPaneContainer container) {
        if (container.getWidth() <= 0 || container.getHeight() <= 0) return false;
        Rect chip = new Rect();
        int[] at = new int[2];
        container.getLocationOnScreen(at);
        float toX, toY, scaleX, scaleY;
        if (mHost.homeFloatChipOnScreen(w, chip) && !chip.isEmpty()) {
            scaleX = chip.width() / (float) container.getWidth();
            scaleY = chip.height() / (float) container.getHeight();
            toX = container.getTranslationX() + chip.left - at[0];
            toY = container.getTranslationY() + chip.top - at[1];
        } else {
            scaleX = .2f;
            scaleY = .2f;
            toX = container.getTranslationX() + container.getWidth() * .4f;
            toY = container.getTranslationY() + container.getHeight() * .8f;
        }
        container.mFlying = true;
        container.setPivotX(0f);
        container.setPivotY(0f);
        container.animate().cancel();
        final Runnable land = new Runnable() {
            private boolean done;
            @Override public void run() {
                if (done) return;
                done = true;
                settleMinimiseFlight(container);
                applyFloatBounds(container.mLeaf, container);
                applyHomeFloatPage();
            }
        };
        container.animate()
            .translationX(toX).translationY(toY)
            .scaleX(scaleX).scaleY(scaleY).alpha(0f)
            .setDuration(HOME_FLOAT_MINIMISE_MS)
            .setInterpolator(PaneMotionOverlayView.standardInterpolator())
            .setListener(new android.animation.AnimatorListenerAdapter() {
                @Override public void onAnimationEnd(android.animation.Animator a) {
                    land.run();
                }
            })
            .start();
        return true;
    }

    /** Puts a float's flight transforms back, so it comes back from its chip as it went. */
    private static void settleMinimiseFlight(@NonNull FloatingPaneContainer container) {
        container.animate().setListener(null);
        container.animate().cancel();
        container.mFlying = false;
        container.setAlpha(1f);
        container.setScaleX(1f);
        container.setScaleY(1f);
        container.setTranslationX(0f);
        container.setTranslationY(0f);
        container.setPivotX(container.getWidth() / 2f);
        container.setPivotY(container.getHeight() / 2f);
    }

    /** A Home float's shell ended: it goes, and nothing in the Terminal moves. */
    private void removeHomeFloat(@NonNull Window w) {
        boolean wasFocused = w == mFocusedHomeFloat;
        Leaf leaf = w.active;
        mHomeFloats.remove(w);
        mWindows.remove(w);
        if (leaf != null) {
            removeFloatContainer(leaf);
            if (leaf.isLinux()) {
                mBorderStates.remove(leaf);
                // The window's page outlives the Float (a dock or a carry reuses it): it leaves the container.
                PaneContentFrame frame = frameOf(leaf);
                if (frame != null && frame.getParent() instanceof ViewGroup)
                    ((ViewGroup) frame.getParent()).removeView(frame);
            } else {
                detachPaneView(leaf.session);
            }
        }
        w.floating.clear();
        if (wasFocused) {
            mFocusedHomeFloat = null;
            updateActiveBorders();
            activePaneChanged();
            mHost.onHomeFloatFocusClosed();
        }
        mHost.onTreesChanged();
        mHost.onHomeFloatsChanged();
    }

    /** Dresses each Home float's rim: a float always wears its own, the focused one the active rim. */
    private void updateHomeFloatBorders() {
        if (mHomeFloatContainers.isEmpty()) return;
        PaneBorderStyle.Palette palette = PaneRim.palette(mHostView.getContext());
        float density = mHostView.getResources().getDisplayMetrics().density;
        boolean glassShape = homeFloatGlassActive();
        float radiusPx = homeFloatRadiusPx();
        for (Window w : mHomeFloats) {
            Leaf leaf = w.active;
            if (leaf == null) continue;
            FloatingPaneContainer container = mHomeFloatContainers.get(leaf);
            PaneContentFrame frame = frameOf(leaf);
            if (container == null || frame == null) continue;
            boolean focused = w == mFocusedHomeFloat;
            // Counted as a split, as a window's floats are: a float is never a lone bare pane.
            Object key = leaf.isLinux() ? leaf : leaf.session;
            PaneBorderStyle.Decision border = PaneBorderStyle.decide(2, focused,
                !leaf.isLinux() && paneAsks(leaf.session.getPid()), palette);
            frame.setPaneShape(radiusPx, glassShape);
            frame.setRimStrokePx(paneBorderStrokePx(glassShape, true, density));
            frame.setBezelFill(bezelFill());
            PaneRim rim = mBorderStates.get(key);
            if (rim == null) rim = new PaneRim();
            if (rim.apply(frame, glassShape, radiusPx, border, mSurfaceStyle)) {
                mBorderStates.put(key, rim);
            } else {
                mBorderStates.remove(key);
            }
            container.titlebar().applyRim(glassShape, radiusPx, border, mSurfaceStyle, 1f, focused);
            container.invalidate();
        }
    }

    /** A float's container, a window's floating pane's or a Home float's. */
    @Nullable
    private FloatingPaneContainer containerOf(@NonNull Leaf leaf) {
        FloatingPaneContainer container = mFloatContainers.get(leaf);
        return container != null ? container : mHomeFloatContainers.get(leaf);
    }

    /** Whether the screen stands in landscape: the key a float's shape memory is kept under. */
    private boolean isLandscapeScreen() {
        return mHostView.getResources().getConfiguration().orientation
            == Configuration.ORIENTATION_LANDSCAPE;
    }

    // ------------------------------------------------------------------ hosted Home floats

    /**
     * Opens the Home float terminal widget {@code widgetId} hosts, around {@code shell}: a window
     * of its own whose one pane is drawn in the widget ({@link #attachHostedFloat}), never in the
     * float layer. It has no titlebar, no chip and no page of its own, and is neither focused nor
     * shown until its widget attaches it. The widget's existing float when it already has one.
     */
    @NonNull
    public Window openHostedFloat(@NonNull TerminalSession shell, int widgetId) {
        Window existing = hostedFloatFor(widgetId);
        if (existing != null) return existing;
        Leaf leaf = new Leaf(shell);
        Window w = new Window(leaf);
        w.root = null;
        w.floating.add(leaf);
        w.hostedWidgetId = widgetId;
        mWindows.add(w);
        mHostedFloats.add(w);
        return w;
    }

    /** The float terminal widget {@code widgetId} hosts, or null. */
    @Nullable
    public Window hostedFloatFor(int widgetId) {
        for (Window w : mHostedFloats) if (w.hostedWidgetId == widgetId) return w;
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
     * output that came while it was off screen was not.
     */
    public void attachHostedFloat(@NonNull Window w, @NonNull HostedFloatSlot slot) {
        if (!mHostedFloats.contains(w) || w.active == null) return;
        HostedFloatContainer container = mHostedContainers.get(w);
        if (container == null) {
            container = new HostedFloatContainer(w);
            mHostedContainers.put(w, container);
        }
        container.enter(slot);
        // Drawn outside the pane host: the motion overlay has to stand over it, and doRender, which
        // attaches it for the panes of this host, is never entered for a hosted pane.
        placeMotionOverlay();
        TerminalView view = mPaneViews.get(w.active.session);
        if (view != null) view.onScreenUpdated();
    }

    /**
     * {@code slot} left the screen (its page turned away, the widget built again, the widget
     * gone): the pane leaves it, focus goes back to Home if the pane had it, and the shell keeps
     * running. Nothing when the pane has already moved to another slot.
     */
    public void detachHostedFloat(@NonNull Window w, @NonNull HostedFloatSlot slot) {
        HostedFloatContainer container = mHostedContainers.get(w);
        if (container == null || container.slot() != slot) return;
        if (w == mFocusedHomeFloat) releaseHomeFloatFocus();
        container.leaveSlot();
    }

    /** Whether {@code w}'s pane is in its widget now. */
    public boolean isHostedFloatInSlot(@NonNull Window w) {
        HostedFloatContainer container = mHostedContainers.get(w);
        return container != null && container.isInSlot();
    }

    /**
     * Whether a sideways swipe that starts at this screen point pages the wall's row
     * ({@link TerminalBodySwipe}): the point is on a pane of the window in front, on its text
     * rather than on anything the panes' overlay takes for itself (a tab's button, the gap between
     * two panes), and that pane's terminal can give the drag away. Any pane of a split answers
     * alike: a swipe pages the row, never between panes. Asked once as a finger lands.
     */
    public boolean bodySwipePagesWall(float rawX, float rawY) {
        if (mActiveWindow == null || !mInteractionOverlay.isShown()) return false;
        mInteractionOverlay.getLocationOnScreen(mBodySwipeLocation);
        float x = rawX - mBodySwipeLocation[0];
        float y = rawY - mBodySwipeLocation[1];
        if (mInteractionOverlay.takesPressAt(x, y)) return false;
        Leaf leaf = mInteractionOverlay.leafAt(x, y);
        return leaf != null && terminalYieldsSideways(mPaneViews.get(leaf.session), false);
    }
    private final int[] mBodySwipeLocation = new int[2];

    /**
     * Whether {@code view}'s terminal gives a sideways swipe away ({@link
     * TerminalBodySwipe#yieldsSideways}): no selection, no program tracking the mouse or asking
     * for touch reports, not in mouse mode. A press on the pane's own chrome ({@code onChrome})
     * never does.
     */
    private static boolean terminalYieldsSideways(@Nullable TerminalView view, boolean onChrome) {
        if (view == null) return false;
        TerminalEmulator emulator = view.mEmulator;
        return TerminalBodySwipe.yieldsSideways(onChrome, view.isSelectingText(),
            emulator != null && emulator.isMouseTrackingActive(),
            emulator != null && emulator.isTouchReportsMode(), view.isTouchMouseMode());
    }

    /** Whether a press at this screen point lands on the focused hosted float's widget. */
    private boolean pressIsOnFocusedHostedFloat(float rawX, float rawY) {
        Window focused = mFocusedHomeFloat;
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
                frame.setRimStrokePx(0f);
                PaneRim rim = mBorderStates.remove(session);
                if (rim != null) rim.clear(frame);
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
            setBackgroundColor(HomeFloatPolicy.hostedGround(slot.groundColour(background),
                slot.groundAlpha(background, foreground)));
        }

        void leaveSlot() {
            putLiftBack();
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
         * without the lift already applied.
         */
        private int liftPx(@NonNull View target) {
            if (mHomeKeyboardTopOnScreenPx < 0 || mWindow.active == null || !target.isShown())
                return 0;
            TerminalView view = mPaneViews.get(mWindow.active.session);
            TerminalEmulator emulator = view == null ? null : view.mEmulator;
            if (emulator == null || emulator.mRows <= 0) return 0;
            int row = Math.max(0, Math.min(emulator.mRows - 1, emulator.getCursorRow()));
            float rowBottom = view.getRowTopPixels(row) + view.getTerminalCellHeightPixels();
            float liftedBy = mLifted == target ? target.getTranslationY() : 0f;
            int[] at = new int[2];
            view.getLocationOnScreen(at);
            int cursorBottom = Math.round(at[1] - liftedBy + rowBottom);
            target.getLocationOnScreen(at);
            int widgetTop = Math.round(at[1] - liftedBy);
            int ceiling = mHomeRoomTopOnScreenPx == Integer.MIN_VALUE ? 0
                : mHomeRoomTopOnScreenPx + mHomeFloatMarginPx;
            if (target.getParent() instanceof View) {
                View parent = (View) target.getParent();
                parent.getLocationOnScreen(at);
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

    /** toggleScratchpad outcomes. */
    public static final int SCRATCHPAD_TOGGLE_NONE = 0;
    public static final int SCRATCHPAD_TOGGLE_SHOWN = 1;
    public static final int SCRATCHPAD_TOGGLE_HIDDEN = 2;

    /** Centered, top-biased overlay: wide enough for a real shell, clear of the keyboard. */
    private static final float SCRATCHPAD_LEFT_FRAC = 0.07f;
    private static final float SCRATCHPAD_TOP_FRAC = 0.06f;
    private static final float SCRATCHPAD_RIGHT_FRAC = 0.93f;
    private static final float SCRATCHPAD_BOTTOM_FRAC = 0.58f;
    private static final long SCRATCHPAD_SHOW_DURATION_MS = 220L;
    private static final long SCRATCHPAD_HIDE_DURATION_MS = 160L;

    /** Float whose container should play the entry animation on the next render. */
    @Nullable private Leaf mPendingFloatEntryLeaf;
    /** Scratchpad float currently animating out; guards double-hide re-entry. */
    @Nullable private Leaf mHidingScratchpadLeaf;
    /** Last user-shaped scratchpad bounds; the next show reuses them instead of the default. */
    @Nullable private RectF mScratchpadFrac;

    /**
     * tmux-style scratchpad: a dedicated shell named {@link #SCRATCHPAD_SESSION_NAME} shown as a
     * floating pane over the active window and hidden again by the same toggle. Hiding removes
     * the pane but keeps the shell running; the next toggle re-adopts it wherever the user is,
     * so the scratchpad follows across windows and sessions. Appearance and disappearance are
     * animated (a short rise/fade) unless system animations are disabled.
     */
    public int toggleScratchpad() {
        if (mActiveWindow == null) return SCRATCHPAD_TOGGLE_NONE;
        Window window = mActiveWindow;
        Leaf shown = findScratchpadLeaf(window);
        if (shown != null) {
            if (shown == mHidingScratchpadLeaf) return SCRATCHPAD_TOGGLE_HIDDEN;
            hideScratchpad(window, shown);
            return SCRATCHPAD_TOGGLE_HIDDEN;
        }
        TerminalSession session = mHost.findIdleShellByName(SCRATCHPAD_SESSION_NAME);
        // A scratchpad created before the rename still answers to the old name; re-adopt it
        // instead of creating a second one alongside it.
        if (session == null)
            session = mHost.findIdleShellByName(LEGACY_SCRATCHPAD_SESSION_NAME);
        if (session == null)
            session = mHost.createNamedShell(SCRATCHPAD_SESSION_NAME, mHost.defaultCwd());
        if (session == null) return SCRATCHPAD_TOGGLE_NONE;
        Leaf leaf = new Leaf(session);
        leaf.floatFrac = mScratchpadFrac != null ? new RectF(mScratchpadFrac)
            : new RectF(SCRATCHPAD_LEFT_FRAC, SCRATCHPAD_TOP_FRAC,
                SCRATCHPAD_RIGHT_FRAC, SCRATCHPAD_BOTTOM_FRAC);
        // Captured before clearing it: un-maximizing genuinely restructures the surface, so that
        // case still needs a full render.
        boolean wasMaximized = mMaximizedLeaf != null;
        mMaximizedLeaf = null;
        window.floating.add(leaf);
        window.active = leaf;
        mPendingFloatEntryLeaf = leaf;
        if (wasMaximized || !addFloatOnly(leaf)) render();
        activePaneChanged();
        mHost.onTreesChanged();
        return SCRATCHPAD_TOGGLE_SHOWN;
    }

    /** Whether the active window currently shows the scratchpad float. */
    public boolean isScratchpadShown() {
        return mActiveWindow != null && findScratchpadLeaf(mActiveWindow) != null;
    }

    /**
     * Persist the remembered scratchpad bounds into {@code state} so a hidden scratchpad keeps
     * its user-shaped size across activity recreation. A shown scratchpad is a float and saves
     * its live bounds through {@link #saveWindow} independently of this.
     */
    public void saveScratchpadState(@NonNull Bundle state) {
        if (mScratchpadFrac == null) return;
        state.putFloat(STATE_SCRATCHPAD_LEFT, mScratchpadFrac.left);
        state.putFloat(STATE_SCRATCHPAD_TOP, mScratchpadFrac.top);
        state.putFloat(STATE_SCRATCHPAD_WIDTH, mScratchpadFrac.width());
        state.putFloat(STATE_SCRATCHPAD_HEIGHT, mScratchpadFrac.height());
    }

    /** Counterpart of {@link #saveScratchpadState}; corrupt values leave the default in place. */
    public void restoreScratchpadState(@Nullable Bundle state) {
        if (state == null || !state.containsKey(STATE_SCRATCHPAD_LEFT)) return;
        float left = state.getFloat(STATE_SCRATCHPAD_LEFT, Float.NaN);
        float top = state.getFloat(STATE_SCRATCHPAD_TOP, Float.NaN);
        float width = state.getFloat(STATE_SCRATCHPAD_WIDTH, Float.NaN);
        float height = state.getFloat(STATE_SCRATCHPAD_HEIGHT, Float.NaN);
        if (!Float.isFinite(left) || !Float.isFinite(top)
            || !Float.isFinite(width) || !Float.isFinite(height)
            || width <= 0f || height <= 0f) return;
        mScratchpadFrac = new RectF(left, top, left + width, top + height);
    }

    /** True for either spelling of the scratchpad shell's name. */
    public static boolean isScratchpadShellName(@Nullable String sessionName) {
        return SCRATCHPAD_SESSION_NAME.equals(sessionName)
            || LEGACY_SCRATCHPAD_SESSION_NAME.equals(sessionName);
    }

    /**
     * Whether a shell with this name should be adopted as a top-level window session. The
     * scratchpad is a floating leaf that follows the user across windows; adopting it mints a
     * bogus session row in the sessions panel and the drawer.
     */
    public static boolean shouldAdoptAsWindowSession(@Nullable String sessionName) {
        return !isScratchpadShellName(sessionName);
    }

    /** True when {@code leaf} hosts the dedicated scratchpad shell. */
    private static boolean isScratchpadLeaf(@NonNull Leaf leaf) {
        return leaf.session != null && isScratchpadShellName(leaf.session.mSessionName);
    }

    @Nullable
    private static Leaf findScratchpadLeaf(@NonNull Window window) {
        for (Leaf leaf : window.floating) {
            if (isScratchpadLeaf(leaf)) return leaf;
        }
        return null;
    }

    /** Remember where the user last shaped the scratchpad so the next show restores it. */
    private void rememberScratchpadFrac(@NonNull Leaf leaf) {
        // A maximised scratchpad comes back at the size it was maximised from.
        RectF shape = leaf.floatRestoreFrac != null ? leaf.floatRestoreFrac : leaf.floatFrac;
        if (shape != null) mScratchpadFrac = new RectF(shape);
    }

    /** Remove the scratchpad float after its exit animation; the shell keeps running. */
    private void hideScratchpad(@NonNull Window window, @NonNull Leaf leaf) {
        rememberScratchpadFrac(leaf);
        Runnable remove = () -> {
            if (mHidingScratchpadLeaf == leaf) mHidingScratchpadLeaf = null;
            if (!window.floating.remove(leaf)) return;
            if (window.active == leaf)
                window.active = window.root != null ? firstLeaf(window.root) : null;
            if (window == mActiveWindow) {
                // removeFloatOnly drops the container itself; only the fallback needs to be told.
                if (!removeFloatOnly(leaf)) {
                    removeFloatContainer(leaf);
                    render();
                }
                activePaneChanged();
            } else {
                removeFloatContainer(leaf);
            }
            mHost.onTreesChanged();
        };
        FloatingPaneContainer container = mFloatContainers.get(leaf);
        if (container == null || !arePaneAnimationsEnabled()) {
            remove.run();
            return;
        }
        mHidingScratchpadLeaf = leaf;
        // Removal runs from a listener rather than withEndAction, because withEndAction is skipped
        // on cancel — and render() tears this container out from under the animation. Left on
        // withEndAction, a render during the hide re-attached a fresh container at full opacity (the
        // scratchpad popped back, then vanished), and a cancel that never ran the action wedged
        // mHidingScratchpadLeaf so toggleScratchpad answered HIDDEN for the rest of the session.
        final Runnable onceOnly = new Runnable() {
            private boolean done;
            @Override public void run() {
                if (done) return;
                done = true;
                if (mHidingScratchpadLeaf == leaf) mHidingScratchpadLeaf = null;
                remove.run();
            }
        };
        container.animate().cancel();
        container.animate()
            .alpha(0f)
            .translationY(dp(10))
            .scaleX(0.97f).scaleY(0.97f)
            .setDuration(SCRATCHPAD_HIDE_DURATION_MS)
            .setInterpolator(PaneMotionOverlayView.standardInterpolator())
            .setListener(new android.animation.AnimatorListenerAdapter() {
                @Override public void onAnimationEnd(android.animation.Animator a) {
                    onceOnly.run();
                }
            })
            .start();
    }

    /**
     * Reduce-motion check. {@link ValueAnimator#areAnimatorsEnabled()} is the framework's own
     * cached read of the same setting; the previous {@code Settings.Global} lookup hit the content
     * resolver on every focus change, which is every tap on a pane.
     */
    private boolean arePaneAnimationsEnabled() {
        return PaneRim.animationsEnabled();
    }

    /** Plays the float entry animation queued by {@link #toggleScratchpad}. */
    private void maybeAnimateFloatEntry(@NonNull Leaf leaf, @NonNull View container) {
        if (leaf != mPendingFloatEntryLeaf) return;
        mPendingFloatEntryLeaf = null;
        if (!arePaneAnimationsEnabled()) return;
        container.setAlpha(0f);
        container.setTranslationY(dp(12));
        container.setScaleX(0.96f);
        container.setScaleY(0.96f);
        container.animate()
            .alpha(1f)
            .translationY(0f)
            .scaleX(1f).scaleY(1f)
            .setDuration(SCRATCHPAD_SHOW_DURATION_MS)
            .setInterpolator(PaneMotionOverlayView.standardInterpolator())
            .start();
    }

    /**
     * Split a float back into the tiled tree: next to the focused tiled leaf when there is one,
     * else next to the tree's first leaf, or as the root of an empty tree. Callers render.
     */
    private void dockLeaf(@NonNull Window window, @NonNull Leaf leaf) {
        window.floating.remove(leaf);
        leaf.floatFrac = null;
        leaf.floatRestoreFrac = null;
        removeFloatContainer(leaf);
        if (window.root == null) {
            leaf.parent = null;
            window.root = leaf;
            window.active = leaf;
            return;
        }
        Leaf anchor = window.active != null && window.active != leaf
            && findLeafIn(window.root, window.active.session) != null
            ? window.active : firstLeaf(window.root);
        Split split = new Split();
        split.orientation = isDwindleManaged(window)
            ? dwindleOrientationFor(anchor)
            : mHostView.getWidth() >= mHostView.getHeight()
                ? LinearLayout.HORIZONTAL : LinearLayout.VERTICAL;
        split.a = anchor;
        split.b = leaf;
        split.parent = anchor.parent;
        anchor.parent = split;
        leaf.parent = split;
        if (split.parent == null) {
            window.root = split;
        } else {
            if (split.parent.a == anchor) split.parent.a = split; else split.parent.b = split;
        }
        window.active = leaf;
        reapplyLayoutPolicy(window);
    }

    /** Cascaded default bounds so freshly floated panes don't stack exactly on each other. */
    @NonNull
    private static RectF defaultFloatFrac(int index) {
        float offset = .05f * (index % 4);
        float left = .14f + offset;
        float top = .1f + offset;
        return new RectF(left, top, left + .62f, top + .55f);
    }

    /**
     * Clamp fractional float bounds against a host size: no smaller than the minimum pane size, no
     * larger than the host, horizontal overhang allowed as long as {@code minVisiblePx} of the drag
     * handle stays reachable, and the whole float kept above the host's bottom edge.
     *
     * <p>The vertical rule is stricter than the horizontal one on purpose. Sideways, part of the
     * handle row remains grabbable however far the float hangs off, because the handle spans the
     * float's full width. Downward there is nothing to grab, and the float would paint into the dock
     * band: {@code applyTerminalBorderAppearance} clears clipToOutline the moment a second pane
     * appears — which is exactly what showing the scratchpad does — so an overflowing bottom is
     * visible rather than clipped.
     */
    @NonNull
    static RectF clampFloatFractions(@NonNull RectF candidate, float hostWidth, float hostHeight,
                                     float minWidthPx, float minHeightPx, float minVisiblePx) {
        if (hostWidth <= 0f || hostHeight <= 0f) return new RectF(candidate);
        float width = Math.min(1f, Math.max(Math.min(minWidthPx / hostWidth, 1f), candidate.width()));
        float height = Math.min(1f, Math.max(Math.min(minHeightPx / hostHeight, 1f), candidate.height()));
        float minVisibleX = Math.min(minVisiblePx / hostWidth, width);
        float left = Math.max(minVisibleX - width, Math.min(1f - minVisibleX, candidate.left));
        // The handle is the top edge, so the top may never leave the host upward at all — and
        // bottom <= 1 keeps the float clear of the dock, whether the host shrank under it or the
        // user dragged it down by hand.
        float top = Math.max(0f, Math.min(1f - height, candidate.top));
        return new RectF(left, top, left + width, top + height);
    }

    /** Re-clamp {@code leaf}'s fractions against the live host size and lay its container out. */
    private void applyFloatBounds(@NonNull Leaf leaf, @NonNull FloatingPaneContainer container) {
        android.os.Trace.beginSection("Pane.floatBounds");
        try {
            applyFloatBoundsImpl(leaf, container);
        } finally {
            android.os.Trace.endSection();
        }
    }

    private void applyFloatBoundsImpl(@NonNull Leaf leaf, @NonNull FloatingPaneContainer container) {
        Rect fullRoom = container.room();
        if (fullRoom.width() > 0 && fullRoom.height() > 0) {
            // A turn of the screen: the float takes the shape it last had in this orientation.
            if (leaf.shapeMemory == null) leaf.shapeMemory = new HomeFloatPolicy.ShapeMemory();
            HomeFloatPolicy.Shape remembered = leaf.shapeMemory.turn(isLandscapeScreen(),
                leaf.floatFrac, leaf.floatRestoreFrac);
            if (remembered != null && remembered.frac != null) {
                leaf.floatFrac = remembered.frac;
                leaf.floatRestoreFrac = remembered.restoreFrac;
                container.onMaximisedChanged();
            }
        }
        // Decided after the turn, which may hand back a shape that does or does not fill the room.
        Rect room = container.layoutRoom();
        container.mLaidOutRoom = room.equals(fullRoom) ? null : room;
        float hostWidth = room.width();
        float hostHeight = room.height();
        RectF frac = leaf.floatFrac != null ? leaf.floatFrac : defaultFloatFrac(0);
        if (hostWidth > 0f && hostHeight > 0f) {
            // A Home float stays inside its room on every side (HomeFloatPolicy.clampInRoom); a
            // window's floating pane may still hang off sideways by all but its handle.
            frac = container.mHomeFloat != null
                ? HomeFloatPolicy.clampInRoom(frac, hostWidth, hostHeight,
                    dp(FLOAT_MIN_WIDTH_DP), dp(FLOAT_MIN_HEIGHT_DP), false)
                : clampFloatFractions(frac, hostWidth, hostHeight,
                    dp(FLOAT_MIN_WIDTH_DP), dp(FLOAT_MIN_HEIGHT_DP), dp(FLOAT_MIN_VISIBLE_DP));
            // Deliberately NOT written back into leaf.floatFrac. The clamp is a projection of the
            // user's shape onto the current host, not new intent from the user — writing it back is
            // what ratcheted the scratchpad smaller every time the keyboard opened and closed.
            leaf.appliedFloatFrac = new RectF(frac);
        }
        // The frost is positioned in screen space and a float moves by its container's params, so
        // the pane frame's own layout coordinates never change — nothing would tell its glass that
        // it is now sampling a different part of the wallpaper.
        FrameLayout movedFrame = frameOf(leaf);
        PaneGlassBackdropView movedGlass = movedFrame == null
            ? null : movedFrame.findViewById(R.id.terminal_pane_glass);
        if (movedGlass != null) movedGlass.invalidateGlassPosition();
        container.titlebar().invalidateGlassPosition();
        FrameLayout.LayoutParams params = container.getLayoutParams() instanceof FrameLayout.LayoutParams
            ? (FrameLayout.LayoutParams) container.getLayoutParams()
            : new FrameLayout.LayoutParams(0, 0);
        int width = Math.round(frac.width() * hostWidth);
        int height = Math.round(frac.height() * hostHeight);
        int leftMargin = room.left + Math.round(frac.left * hostWidth);
        int topMargin = room.top + Math.round(frac.top * hostHeight);
        // Skip the no-op relayout: repeated host layout passes (keyboard settle, accessory band
        // churn) would otherwise re-trigger a full measure of the float — and a PTY resize under a
        // busy TUI — for bounds that did not actually change.
        if (container.getLayoutParams() == params && params.width == width && params.height == height
            && params.leftMargin == leftMargin && params.topMargin == topMargin) {
            return;
        }
        params.width = width;
        params.height = height;
        params.leftMargin = leftMargin;
        params.topMargin = topMargin;
        container.setLayoutParams(params);
    }

    /** Raise a floating leaf above its sibling floats, both in the view tree and in z-order. */
    private void bringFloatToFront(@NonNull Window window, @NonNull Leaf leaf) {
        if (!window.floating.contains(leaf)) return;
        if (window.floating.indexOf(leaf) != window.floating.size() - 1) {
            window.floating.remove(leaf);
            window.floating.add(leaf);
        }
        FloatingPaneContainer container = mFloatContainers.get(leaf);
        com.termux.app.window.WindowLayers.raiseWithin(container);
    }

    private void removeFloatContainer(@NonNull Leaf leaf) {
        FloatingPaneContainer container = mFloatContainers.remove(leaf);
        if (container == null) container = mHomeFloatContainers.remove(leaf);
        if (container != null && container.getParent() instanceof ViewGroup)
            ((ViewGroup) container.getParent()).removeView(container);
    }

    @NonNull
    private Node buildGrid(@NonNull List<Leaf> leaves) {
        int columns = (int) Math.ceil(Math.sqrt(leaves.size()));
        int rows = (int) Math.ceil(leaves.size() / (double) columns);
        List<Node> rowNodes = new ArrayList<>();
        int position = 0;
        for (int row = 0; row < rows; row++) {
            int remaining = leaves.size() - position;
            int rowsLeft = rows - row;
            int inRow = (int) Math.ceil(remaining / (double) rowsLeft);
            List<Node> rowLeaves = new ArrayList<>();
            for (int i = 0; i < inRow; i++) rowLeaves.add(leaves.get(position++));
            rowNodes.add(joinEvenly(rowLeaves, LinearLayout.HORIZONTAL));
        }
        return joinEvenly(rowNodes, LinearLayout.VERTICAL);
    }

    /**
     * Lay {@code leaves} out as dwindle would have grown them: pane {@code i+1} halves pane
     * {@code i} along the longer side of the region pane {@code i} holds at that point. Regions are
     * simulated from the host's size, so switching a portrait window into dwindle stacks first and
     * a landscape one splits side by side first.
     */
    @NonNull
    private Node buildDwindle(@NonNull List<Leaf> leaves) {
        Leaf first = leaves.get(0);
        first.parent = null;
        if (leaves.size() == 1) return first;
        int[] orientations = DwindleTilingPolicy.spiralOrientations(
            leaves.size(), mHostView.getWidth(), mHostView.getHeight());
        Node root = first;
        Leaf tail = first;
        for (int i = 1; i < leaves.size(); i++) {
            Leaf next = leaves.get(i);
            Split split = new Split();
            split.orientation = orientations[i - 1];
            split.a = tail;
            split.b = next;
            split.parent = tail.parent;
            if (split.parent == null) root = split;
            else if (split.parent.a == tail) split.parent.a = split;
            else split.parent.b = split;
            tail.parent = split;
            next.parent = split;
            tail = next;
        }
        return root;
    }

    private static boolean isDwindleManaged(@Nullable Window window) {
        return window != null && LAYOUT_DWINDLE.equals(window.layoutPolicy);
    }

    /**
     * The axis dwindle splits {@code leaf} on: its longer side as currently laid out, or the
     * host's when the pane has no frame yet (a freshly restored window before its first layout).
     */
    private int dwindleOrientationFor(@NonNull Leaf leaf) {
        Rect bounds = boundsInHost(frameOf(leaf));
        if (bounds == null || bounds.isEmpty()) {
            return DwindleTilingPolicy.splitOrientationFor(mHostView.getWidth(), mHostView.getHeight());
        }
        return DwindleTilingPolicy.splitOrientationFor(bounds.width(), bounds.height());
    }

    /**
     * Re-tile {@code source} into the half of {@code target} the finger let go over, instead of
     * swapping the two shells. The target is halved along its longer side (the same rule a split
     * follows), so dragging is just another way of growing the dwindle tree. Both panes must be
     * tiled leaves of the active window; the moved pane keeps focus, as in Hyprland.
     */
    private boolean retileDroppedPane(@NonNull Leaf source, @NonNull Leaf target,
                                      @NonNull RectF targetRect, float x, float y) {
        if (mActiveWindow == null || source == target || source.parent == null
            || mActiveWindow.floating.contains(source) || mActiveWindow.floating.contains(target)) {
            return false;
        }
        int side = DwindleTilingPolicy.dropSideFor(targetRect, x, y);
        // Detach first: when source and target are siblings the detach promotes target upward,
        // and the new split must attach where target ends up, not where it was.
        detachLeaf(mActiveWindow, source);
        Split split = new Split();
        split.orientation = DwindleTilingPolicy.orientationForSide(side);
        boolean sourceFirst = DwindleTilingPolicy.droppedFirst(side);
        split.a = sourceFirst ? source : target;
        split.b = sourceFirst ? target : source;
        split.parent = target.parent;
        if (split.parent == null) {
            mActiveWindow.root = split;
        } else if (split.parent.a == target) {
            split.parent.a = split;
        } else {
            split.parent.b = split;
        }
        source.parent = split;
        target.parent = split;
        mActiveWindow.active = source;
        return true;
    }

    @NonNull
    private Node buildMasterLayout(@NonNull List<Leaf> leaves, int masterOrientation,
                                   int remainderOrientation) {
        if (leaves.size() == 1) {
            leaves.get(0).parent = null;
            return leaves.get(0);
        }
        Leaf master = leaves.get(0);
        List<Node> remainderLeaves = new ArrayList<>();
        for (int i = 1; i < leaves.size(); i++) remainderLeaves.add(leaves.get(i));
        Node remainder = joinEvenly(remainderLeaves, remainderOrientation);
        Split root = new Split();
        root.orientation = masterOrientation;
        root.weightA = 1f;
        root.weightB = 1f;
        root.a = master;
        root.b = remainder;
        master.parent = root;
        remainder.parent = root;
        return root;
    }

    /** Join ordered groups so each receives the same final width/height despite a chain tree. */
    @NonNull
    private Node joinEvenly(@NonNull List<Node> nodes, int orientation) {
        if (nodes.isEmpty()) throw new IllegalArgumentException("Cannot layout zero panes");
        Node root = nodes.get(0);
        root.parent = null;
        int groups = 1;
        for (int i = 1; i < nodes.size(); i++) {
            Node next = nodes.get(i);
            Split split = new Split();
            split.orientation = orientation;
            split.weightA = groups;
            split.weightB = 1f;
            split.a = root;
            split.b = next;
            root.parent = split;
            next.parent = split;
            root = split;
            groups++;
        }
        return root;
    }

    private void equalizeNode(@NonNull Node node) {
        if (!(node instanceof Split)) return;
        Split split = (Split) node;
        split.weightA = 1f;
        split.weightB = 1f;
        equalizeNode(split.a);
        equalizeNode(split.b);
    }

    private void rotateNode(@NonNull Node node, boolean clockwise) {
        if (!(node instanceof Split)) return;
        Split split = (Split) node;
        rotateNode(split.a, clockwise);
        rotateNode(split.b, clockwise);
        boolean wasHorizontal = split.orientation == LinearLayout.HORIZONTAL;
        split.orientation = wasHorizontal ? LinearLayout.VERTICAL : LinearLayout.HORIZONTAL;
        boolean swap = (clockwise && !wasHorizontal) || (!clockwise && wasHorizontal);
        if (swap) {
            Node child = split.a;
            split.a = split.b;
            split.b = child;
            float weight = split.weightA;
            split.weightA = split.weightB;
            split.weightB = weight;
        }
        split.a.parent = split;
        split.b.parent = split;
    }

    /** Remove a leaf but keep every remaining node and session alive. */
    @NonNull
    private Node detachLeaf(@NonNull Window window, @NonNull Leaf leaf) {
        Split parent = leaf.parent;
        if (parent == null) throw new IllegalArgumentException("Cannot detach the only pane");
        Node sibling = parent.a == leaf ? parent.b : parent.a;
        Split grand = parent.parent;
        sibling.parent = grand;
        if (grand == null) {
            window.root = sibling;
        } else if (grand.a == parent) {
            grand.a = sibling;
        } else {
            grand.b = sibling;
        }
        leaf.parent = null;
        return window.root;
    }

    // --- Rendering ---

    private void render() {
        Trace.beginSection("Panes.render");
        try {
            doRender();
            refreshPaneDims();
        } finally {
            Trace.endSection();
        }
    }

    private void doRender() {
        // A re-render invalidates the geometry a running divider reveal was easing toward.
        cancelSplitReveal();
        // Weights first, so the tree is built already grown; the pane-move animation carries the
        // frames from where they were.
        if (mFocusGrowAnimator != null) mFocusGrowAnimator.cancel();
        applyFocusGrowth(false);
        captureMoveOrigins();
        // The tiled tree is the host's first child; everything above it (interaction overlay,
        // floats, motion overlay) is rebuilt below, the tree itself is reconciled in place.
        View previousTree = mHostView.getChildCount() > 0 ? mHostView.getChildAt(0) : null;
        for (int i = mHostView.getChildCount() - 1; i >= 1; i--) mHostView.removeViewAt(i);
        mSplitLayouts.clear();
        mFloatContainers.clear();
        // Whatever the scratchpad's hide animation was holding has just been detached; its guard
        // must not outlive it or the scratchpad can never be shown again.
        mHidingScratchpadLeaf = null;
        if (mActiveWindow == null) {
            mHostView.removeAllViews();
            mHost.onPanesRendered();
            return;
        }
        View built = reconcile(previousTree,
            mMaximizedLeaf != null ? mMaximizedLeaf : mActiveWindow.root);
        if (built != previousTree) {
            mHostView.removeAllViews();
            mHostView.addView(built, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        }
        if (mInteractionOverlay.getParent() instanceof ViewGroup) {
            ((ViewGroup) mInteractionOverlay.getParent()).removeView(mInteractionOverlay);
        }
        View controls = mInteractionOverlay.controlsView();
        if (controls.getParent() instanceof ViewGroup) {
            ((ViewGroup) controls.getParent()).removeView(controls);
        }
        int paneCount = leavesOf(mActiveWindow.root).size();
        if (shouldShowInteractionOverlay(paneCount, mMaximizedLeaf != null)) {
            mHostView.addView(mInteractionOverlay, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
            // Straight above the overlay, where the tab has always been drawn: over the panes and
            // under the floats. It is never clickable, so the overlay below still gets every
            // touch and remains the one thing deciding what a finger on a pane meant.
            mHostView.addView(controls, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
            mInteractionOverlay.onTreeRendered();
        }
        // Floats are added last so they sit above both the tree and the interaction overlay;
        // list order is z-order. A maximized pane owns the whole surface, floats included.
        if (mMaximizedLeaf == null) {
            for (Leaf leaf : mActiveWindow.floating) attachFloatContainer(leaf);
        }
        // A host that stands the overlay over every place a pane can be (the Workspaces' and
        // Home's panes are drawn outside this host) keeps it there; otherwise it is the last
        // child: a ghost or a cursor flight has to draw over the panes and the floats both.
        if (!mHost.placeMotionOverlay(mMotionOverlay)) {
            if (mMotionOverlay.getParent() instanceof ViewGroup)
                ((ViewGroup) mMotionOverlay.getParent()).removeView(mMotionOverlay);
            mHostView.addView(mMotionOverlay, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        }
        updateActiveBorders();
        // A window's panes hear the wall's off-screen state only while they are in front, so a
        // window shown now may carry a stale one from when it last was: they take the current one
        // before asking for the keys, which they refuse while their page is off screen.
        if (mWallPoseTold) {
            for (TerminalView view : getVisiblePaneViews()) view.setWallPageOffScreen(mTerminalOffScreen);
        }
        focusActiveView();
        animateMoveFromOrigins();
        // The windows beside the one in front follow every render: a switch, a re-tile or a
        // pane taken from them changes what stands there.
        syncNeighbours();
        mHost.onPanesRendered();
    }

    /** Build, place and (if pending) animate one float's container. One path, two callers. */
    private void attachFloatContainer(@NonNull Leaf leaf) {
        FloatingPaneContainer container = new FloatingPaneContainer(leaf);
        mFloatContainers.put(leaf, container);
        mHostView.addView(container, new FrameLayout.LayoutParams(0, 0));
        // render() puts the motion overlay last on purpose; a float attached afterwards (the cheap
        // addFloatOnly path) would otherwise draw over the ghosts and smears it must sit under.
        if (mMotionOverlay.getParent() == mHostView) com.termux.app.window.WindowLayers.raiseWithin(mMotionOverlay);
        applyFloatBounds(leaf, container);
        maybeAnimateFloatEntry(leaf, container);
    }

    /**
     * Add one float without rebuilding the tiled tree, so the pane behind it is never detached and
     * re-attached. Falls back to {@link #render()} whenever the cheap path does not apply.
     *
     * <p>Skipping {@code mHost.onPanesRendered()} is safe: that callback only re-applies the terminal
     * border appearance, and a float no longer changes who owns the frame line.
     */
    private boolean addFloatOnly(@NonNull Leaf leaf) {
        if (mActiveWindow == null || mActiveWindow.root == null || mMaximizedLeaf != null
            || mHostView.getChildCount() == 0) return false;
        attachFloatContainer(leaf);
        updateActiveBorders();
        focusActiveView();
        return true;
    }

    /** Counterpart of {@link #addFloatOnly}: drop one float's container and nothing else. */
    private boolean removeFloatOnly(@NonNull Leaf leaf) {
        if (mActiveWindow == null || mActiveWindow.root == null || mMaximizedLeaf != null
            || mHostView.getChildCount() == 0) return false;
        removeFloatContainer(leaf);
        updateActiveBorders();
        focusActiveView();
        return true;
    }

    // --- Movement: niri's render-offset model, as FLIP ---

    /** How long a pane takes to slide from where it was to where the layout put it. */
    private static final long PANE_MOVE_MS = 340L;

    /**
     * {@link #PANE_MOVE_MS} at General › Animation speed, so a float's move and its depth ramp
     * ({@link Motion#floatDepthMs}) stay in step; Off makes both instant.
     */
    private static long paneMoveMs(@NonNull android.content.Context context) {
        return com.termux.app.AnimationSpeed.scale(context, PANE_MOVE_MS);
    }

    /** Screen bounds of every live pane frame, captured just before a re-render replaces them. */
    private final Map<TerminalSession, Rect> mMoveOrigins = new HashMap<>();

    /**
     * Remember where every pane is, so the next layout can be animated from here.
     *
     * <p>niri's model: layout is always final, and motion is a render offset that decays to zero —
     * never a series of layouts. On Android that is FLIP: read the old bounds, let layout happen
     * once, then set {@code translationX/Y} to the difference and animate it away. Because layout
     * runs exactly once, a moving pane reflows its PTY once, which is the whole reason not to
     * animate this by re-laying out repeatedly.
     */
    private void captureMoveOrigins() {
        mMoveOrigins.clear();
        if (!arePaneAnimationsEnabled()) return;
        int[] location = new int[2];
        for (Map.Entry<TerminalSession, PaneContentFrame> entry : mPaneFrames.entrySet()) {
            FrameLayout frame = entry.getValue();
            if (!canAnimateView(frame)) continue;
            // A promoted neighbour arrives where the wall's nudge carries it from, not by a FLIP.
            if (isInNeighbourContainer(frame)) continue;
            frame.getLocationOnScreen(location);
            mMoveOrigins.put(entry.getKey(), new Rect(location[0], location[1],
                location[0] + frame.getWidth(), location[1] + frame.getHeight()));
        }
    }

    /**
     * Slide each surviving pane from where it used to be to where it now is.
     *
     * <p>Position only. A size change would need niri's two-texture crossfade, and this code has
     * already — correctly — refused to hold full-pane bitmaps, so a pane that resizes simply
     * arrives at its new size while it travels.
     */
    private void animateMoveFromOrigins() {
        if (mMoveOrigins.isEmpty()) return;
        final Map<TerminalSession, Rect> origins = new HashMap<>(mMoveOrigins);
        mMoveOrigins.clear();
        OneShotPreDrawListener.add(mHostView, () -> {
            int[] location = new int[2];
            for (Map.Entry<TerminalSession, Rect> entry : origins.entrySet()) {
                FrameLayout frame = mPaneFrames.get(entry.getKey());
                if (!canAnimateView(frame)) continue;
                // The plank owns this frame's translation while a finger is on it; two owners of
                // one property is a fight the user can see.
                if (mPressedPlank != null && mPanePlanks.get(frame) == mPressedPlank) continue;
                frame.getLocationOnScreen(location);
                float dx = entry.getValue().left - location[0];
                float dy = entry.getValue().top - location[1];
                // Sub-pixel moves are layout noise, not movement. niri refuses anything under
                // 10px for the same reason.
                if (Math.abs(dx) < 1f && Math.abs(dy) < 1f) continue;
                frame.animate().cancel();
                frame.setTranslationX(dx);
                frame.setTranslationY(dy);
                ViewPropertyAnimator move = frame.animate()
                    .translationX(0f)
                    .translationY(0f)
                    .setDuration(paneMoveMs(frame.getContext()))
                    .setInterpolator(PaneMotionOverlayView.standardInterpolator());
                PaneGlassMotion.follow(frame, move);
                move.start();
            }
        });
    }

    // --- Pane appearance / disappearance / cursor travel ---

    /** Hyprland-ish open: the pane pops in from slightly small rather than blinking into place. */
    /**
     * Entry and split-reveal motion. 280 ms read as a wait: on Pong a Ctrl+Alt+H had its new pane
     * on screen ~126 ms after the key and then spent 280 ms easing the divider — three quarters of
     * the time between the key and the pane "landing" was this animation (2026-09-09).
     */
    private static final long PANE_ENTER_MS = 170L;
    private static final float PANE_ENTER_SCALE = 0.92f;

    /**
     * Play the entry animation on one pane frame. Runs after layout, because a freshly rendered
     * frame has no size yet and a scale about an unmeasured centre lands in the wrong place.
     */
    private void animatePaneEntry(@Nullable TerminalSession session) {
        if (session == null || !arePaneAnimationsEnabled()) return;
        FrameLayout frame = mPaneFrames.get(session);
        if (frame == null) return;
        // The start state is set now, not inside the posted runnable. render() has only just added
        // the frame and asked for a traversal, so a post runs BEFORE layout: the old version read a
        // width of 0 and dropped the animation, and in the other ordering it flashed the pane at
        // full opacity for a frame first. The float path (attachFloatContainer) always did this
        // correctly; this is the same discipline.
        frame.setAlpha(0f);
        frame.setScaleX(PANE_ENTER_SCALE);
        frame.setScaleY(PANE_ENTER_SCALE);
        OneShotPreDrawListener.add(frame, () -> {
            frame.animate().cancel();
            ViewPropertyAnimator enter = frame.animate()
                .alpha(1f)
                .scaleX(1f)
                .scaleY(1f)
                .setDuration(PANE_ENTER_MS)
                .setInterpolator(PaneMotionOverlayView.standardInterpolator())
                .withEndAction(() -> resetFrameTransform(frame));
            PaneGlassMotion.follow(frame, enter);
            enter.start();
        });
    }

    // --- Split reveal: the divider slides from the edge to its resting place ---

    /**
     * How long the divider takes to sweep in. Long enough to read as geometry forming, short
     * enough that the ~300 ms shell start after it feels like part of the same gesture.
     */
    private static final long SPLIT_REVEAL_MS = PANE_ENTER_MS;
    /** Bounds agreement below this is layout noise, not a moved edge. */
    private static final int SPLIT_REVEAL_SLACK_PX = 2;

    @Nullable private ValueAnimator mSplitRevealAnimator;

    /**
     * The pre-split pane, frozen as a bitmap and clipped away as the divider sweeps: the live
     * layout underneath is already final (one layout pass, one PTY reflow), and the reveal is a
     * pure overlay — exactly the window-switch snapshot discipline, applied to a split.
     */
    private static final class SplitRevealDrawable extends Drawable {
        final PaneSnapshot snapshot;
        final Rect clip = new Rect();

        SplitRevealDrawable(@NonNull PaneSnapshot snapshot) {
            this.snapshot = snapshot;
        }

        @Override
        public void draw(@NonNull Canvas canvas) {
            canvas.save();
            canvas.clipRect(clip);
            canvas.translate(getBounds().left, getBounds().top);
            snapshot.draw(canvas);
            canvas.restore();
        }

        @Override public void setAlpha(int alpha) { }
        @Override public void setColorFilter(@Nullable ColorFilter colorFilter) { }
        @Override public int getOpacity() { return PixelFormat.TRANSLUCENT; }
    }

    /**
     * The old pane's surface as drawn right now, or null when the reveal cannot run. A hardware
     * window records a display list (refraction survives), anything else takes a bitmap; both are
     * cut to the pane's rounded outline ({@link PaneSnapshot}).
     */
    @Nullable
    private PaneSnapshot captureSplitRevealSnapshot(@NonNull TerminalSession session) {
        if (!arePaneAnimationsEnabled()) return null;
        FrameLayout frame = mPaneFrames.get(session);
        if (frame == null) return null;
        return PaneSnapshot.capture(frame, paneRadiusPx(), mPaneViews.get(session));
    }

    /** A view's bounds in the pane host's coordinates, translations included. */
    @Nullable
    private Rect boundsInHost(@Nullable View view) {
        if (view == null) return null;
        int[] viewLocation = new int[2];
        int[] hostLocation = new int[2];
        view.getLocationOnScreen(viewLocation);
        mHostView.getLocationOnScreen(hostLocation);
        int left = viewLocation[0] - hostLocation[0];
        int top = viewLocation[1] - hostLocation[1];
        return new Rect(left, top, left + view.getWidth(), top + view.getHeight());
    }

    /**
     * Sweep the divider in over the finished layout: the pre-split snapshot covers the whole
     * region the old pane held, and its clip eases toward the old pane's final bounds, revealing
     * the new pane from the shared edge outward. Falls back to the plain entry pop whenever the
     * layout policy re-tiled the old pane somewhere the sweep cannot explain.
     *
     * @param shown run once the new pane's picture is no longer covered: when the reveal ends
     *              (or is cancelled), or on the first draw when it falls back to the entry pop
     *              there; never run when this returns false
     * @return false when it fell back to the entry pop at once (no snapshot or origin), so the
     *         caller shows the pane on its own first draw
     */
    private boolean animateSplitReveal(@Nullable PaneSnapshot snapshot, @Nullable Rect origin,
                                       @NonNull TerminalSession oldSession,
                                       @Nullable TerminalSession newSession,
                                       @Nullable Runnable shown) {
        if (snapshot == null || origin == null) {
            animatePaneEntry(newSession);
            return false;
        }
        OneShotPreDrawListener.add(mHostView, () -> {
            Rect settled = boundsInHost(mPaneFrames.get(oldSession));
            int movedEdge = splitRevealMovedEdge(origin, settled);
            if (settled == null || movedEdge == 0) {
                snapshot.release();
                animatePaneEntry(newSession);
                if (shown != null) shown.run();
                return;
            }
            SplitRevealDrawable reveal = new SplitRevealDrawable(snapshot);
            reveal.setBounds(origin);
            reveal.clip.set(origin);
            mHostView.getOverlay().add(reveal);
            ValueAnimator animator = ValueAnimator.ofFloat(0f, 1f);
            animator.setDuration(SPLIT_REVEAL_MS);
            animator.setInterpolator(PaneMotionOverlayView.standardInterpolator());
            animator.addUpdateListener(a -> {
                float fraction = (float) a.getAnimatedValue();
                reveal.clip.set(origin);
                if (movedEdge == Gravity.LEFT)
                    reveal.clip.left = Math.round(origin.left + (settled.left - origin.left) * fraction);
                else if (movedEdge == Gravity.TOP)
                    reveal.clip.top = Math.round(origin.top + (settled.top - origin.top) * fraction);
                else if (movedEdge == Gravity.RIGHT)
                    reveal.clip.right = Math.round(origin.right + (settled.right - origin.right) * fraction);
                else
                    reveal.clip.bottom = Math.round(origin.bottom + (settled.bottom - origin.bottom) * fraction);
                reveal.invalidateSelf();
            });
            // A listener, not withEndAction: cleanup has to run on cancel too, or a cancelled
            // reveal leaves a frozen pane painted over the live layout forever.
            animator.addListener(new AnimatorListenerAdapter() {
                @Override public void onAnimationEnd(Animator a) {
                    mHostView.getOverlay().remove(reveal);
                    snapshot.release();
                    if (mSplitRevealAnimator == a) mSplitRevealAnimator = null;
                    if (shown != null) shown.run();
                }
            });
            mSplitRevealAnimator = animator;
            animator.start();
        });
        return true;
    }

    /**
     * Which single edge of the old pane's region moved inward, as a {@link Gravity} constant, or
     * 0 when the settled bounds are not "the origin minus one edge" — the only shape a divider
     * sweep can honestly narrate.
     */
    private static int splitRevealMovedEdge(@NonNull Rect origin, @Nullable Rect settled) {
        if (settled == null || settled.isEmpty()) return 0;
        boolean leftMoved = settled.left - origin.left > SPLIT_REVEAL_SLACK_PX;
        boolean topMoved = settled.top - origin.top > SPLIT_REVEAL_SLACK_PX;
        boolean rightMoved = origin.right - settled.right > SPLIT_REVEAL_SLACK_PX;
        boolean bottomMoved = origin.bottom - settled.bottom > SPLIT_REVEAL_SLACK_PX;
        // The settled pane must still sit inside where it came from; anything else was a re-tile.
        if (settled.left < origin.left - SPLIT_REVEAL_SLACK_PX
            || settled.top < origin.top - SPLIT_REVEAL_SLACK_PX
            || settled.right > origin.right + SPLIT_REVEAL_SLACK_PX
            || settled.bottom > origin.bottom + SPLIT_REVEAL_SLACK_PX) return 0;
        int moved = (leftMoved ? 1 : 0) + (topMoved ? 1 : 0)
            + (rightMoved ? 1 : 0) + (bottomMoved ? 1 : 0);
        if (moved != 1) return 0;
        if (leftMoved) return Gravity.LEFT;
        if (topMoved) return Gravity.TOP;
        if (rightMoved) return Gravity.RIGHT;
        return Gravity.BOTTOM;
    }

    private void cancelSplitReveal() {
        if (mSplitRevealAnimator != null) {
            ValueAnimator animator = mSplitRevealAnimator;
            mSplitRevealAnimator = null;
            animator.cancel();
        }
    }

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
     * Leave a shrinking ghost where a pane was, before the tree closes over its space.
     *
     * <p>Captured as a rect rather than as a bitmap of the pane: a full-pane bitmap is several
     * megabytes on a phone panel, allocated at the one moment the layout is already busy, and at
     * this duration the frame's own outline is what the eye follows anyway.
     */
    private void ghostRemovedPane(@Nullable TerminalSession session) {
        if (session == null || !arePaneAnimationsEnabled()) return;
        FrameLayout frame = mPaneFrames.get(session);
        // A pane nobody could see leaves no hole to fill: in stack or maximized layout every
        // unfocused pane is off screen, and ghosting one paints a shrinking rectangle over content
        // that never held it. niri skips closing an inactive tab for exactly this reason.
        if (!canAnimateView(frame) || !canAnimateView(mMotionOverlay)) return;
        int[] frameLocation = new int[2];
        int[] overlayLocation = new int[2];
        frame.getLocationOnScreen(frameLocation);
        mMotionOverlay.getLocationOnScreen(overlayLocation);
        RectF bounds = new RectF(frameLocation[0] - overlayLocation[0],
            frameLocation[1] - overlayLocation[1],
            frameLocation[0] - overlayLocation[0] + frame.getWidth(),
            frameLocation[1] - overlayLocation[1] + frame.getHeight());
        int fill = paneGlassActive() && mSurfaceStyle != null
            ? mSurfaceStyle.paneGlassTintColor() : 0;
        int rim = MaterialColors.getColor(mHostView.getContext(),
            com.google.android.material.R.attr.colorOutlineVariant,
            ContextCompat.getColor(mHostView.getContext(), R.color.termux_outline_variant));
        // The radius the slab itself wears at this size, not the window's: a short pane's slab is
        // capped, and a ghost with the larger arc read as a different shape leaving.
        mMotionOverlay.ghostPane(bounds,
            PaneShape.radiusForBounds(paneRadiusPx(), frame.getWidth(), frame.getHeight()),
            fill, rim);
    }

    /**
     * The cursor trail's flight between panes: to {@code com.termux.view.KittyCursorTrail} a pane switch is no
     * different from a cursor jumping across one pane, since both are just its target rect changing
     * — see {@link PaneMotionOverlayView}'s class doc. This only decides whether that change should
     * animate at all, and hands ownership of the live (non-trail) cursor to the new pane right away
     * rather than waiting for the trail to settle, since nothing suppresses it for the flight any
     * more; the trail masks the live cursor cell it is currently over instead (kitty does the same).
     */
    private void flyCursorBetweenPanes(@Nullable TerminalSession from, @Nullable TerminalSession to) {
        // Not applyCursorOwnership(): this runs before the caller (focusSession) assigns the new
        // leaf, so getActiveSession() would still answer with the pane being left. "to" is what
        // the caller is committed to making active the instant this call returns.
        applyCursorOwnership(to);
        if (from == null || to == null || from == to) return;
        if (mSuppressNextCursorFlight) {
            mSuppressNextCursorFlight = false;
            // A window switch is a discontinuity, not a cursor move: snap rather than smear across
            // it, the same way a resize or a scroll jump already resets the in-pane trail.
            mMotionOverlay.snapCursorTrailOnNextFrame();
            return;
        }
        if (!arePaneAnimationsEnabled() || !canAnimateView(mMotionOverlay)) return;
        mMotionOverlay.requestCursorTrailFrame();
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
    @Nullable private DockPlankController mPressedPlank;
    /** Set by a window switch so the focus change it triggers does not smear across the rebuild. */
    private boolean mSuppressNextCursorFlight;
    private float mPlankLeft;
    private float mPlankTop;
    private float mPlankWidth;
    private float mPlankHeight;
    /**
     * The slab under the finger (living glass), held from down to up, cancel, or the finger
     * setting off on a drag, so it follows its press rig's tilt both ways; null when none is.
     */
    @Nullable private PaneGlassBackdropView mPressedGlass;
    /** Where the finger came down on {@link #mPressedGlass}, raw px, and how far it may wander. */
    private float mPressGlassDownX, mPressGlassDownY, mPressGlassSlop;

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
                // Living glass: the slab follows the rig's tilt until the finger lifts. It does
                // not dent: a rigid slab does not deform under a finger.
                View glass = frame.findViewById(R.id.terminal_pane_glass);
                if (glass instanceof PaneGlassBackdropView && glass.getVisibility() == View.VISIBLE) {
                    PaneGlassBackdropView slab = (PaneGlassBackdropView) glass;
                    slab.pressGlass();
                    mPressedGlass = slab;
                    mPressGlassDownX = ev.getRawX();
                    mPressGlassDownY = ev.getRawY();
                    mPressGlassSlop = ViewConfiguration.get(slab.getContext()).getScaledTouchSlop();
                }
                break;
            }
            case MotionEvent.ACTION_MOVE:
                if (mPressedPlank != null && mPlankWidth > 0f && mPlankHeight > 0f) {
                    mPressedPlank.onPointerMove((ev.getRawX() - mPlankLeft) / mPlankWidth,
                        (ev.getRawY() - mPlankTop) / mPlankHeight);
                }
                // A finger that sets off is a scroll, a swipe or a border drag, not a press: the
                // slab lets go. Those gestures are claimed below the window, where no cancel
                // reaches this feed.
                if (mPressedGlass != null && Math.hypot(ev.getRawX() - mPressGlassDownX,
                        ev.getRawY() - mPressGlassDownY) > mPressGlassSlop) {
                    releasePressedGlass();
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
            if (frame.getVisibility() != View.VISIBLE || frame.getWindowToken() == null
                || frame.getWidth() <= 0 || frame.getHeight() <= 0) continue;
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

    /**
     * Re-lay the tiled tree, for a change only layout can express — the inner padding between
     * panes. The pane frames and their shells are reused, so nothing reflows a PTY that did not
     * change size.
     */
    public void refreshPaneLayout() {
        if (mActiveWindow == null) return;
        render();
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

    /** A Home float's radius: under Trmx the windows' Corners ({@link HomeFloatStyle}), else the terminal's. */
    private float homeFloatRadiusPx() {
        PaneSurfaceStyle style = homeFloatStyle();
        return paneRadiusPx(style == null ? mSurfaceStyle : style);
    }

    /** The radius the pane of {@code session} (a TerminalSession or a Leaf) wears: a Home float's own, else the pane radius. */
    private float paneRadiusPxFor(@NonNull Object session) {
        boolean home = session instanceof Leaf ? mHomeFloatContainers.containsKey((Leaf) session)
            : session instanceof TerminalSession && isHomeFloatSession((TerminalSession) session);
        return home ? homeFloatRadiusPx() : paneRadiusPx();
    }

    private boolean paneGlassActive() {
        return PaneGlass.isActive(mSurfaceStyle);
    }

    /** What the last {@link #applyPaneGlass()} shaped the panes for; a repeat re-shapes nothing. */
    private boolean mDressedGlassActive;
    private boolean mDressedHomeGlassActive;
    private float mDressedGlassRadiusPx = Float.NaN;
    private int mDressedGlassPaneCount = -1;
    private boolean mDressedOpeningLine;

    /**
     * Draws the panes' slabs onto {@code canvas} as the window-switch card: see
     * {@link DepartureCard#draw}. False, drawing nothing, while no pane wears a slab.
     */
    public boolean drawDepartureSlabs(@NonNull android.graphics.Canvas canvas, @NonNull View origin,
                                      @NonNull DepartureCard.Ground ground) {
        Window leaving = mActiveWindow;
        if (leaving == null) return false;
        List<Leaf> leaves = leavesOf(shownTreeOf(leaving));
        List<TerminalSession> sessions = new ArrayList<>(leaves.size());
        for (Leaf leaf : leaves) if (!leaf.isLinux()) sessions.add(leaf.session);
        return DepartureCard.draw(canvas, origin, framesOf(sessions, mPaneFrames), paneRadiusPx(), ground);
    }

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

    /**
     * Dress (or undress) every live pane frame as a glass slab. Idempotent and cheap: the backdrop
     * view is created once per pane and only re-fed here, so this can run on every editor slider
     * tick and on every frost refresh.
     */
    /**
     * A float's glass slab asks for Live blur's picture of what is beneath it while the slab is its
     * own and shown ({@link FloatLiveGlass#wants}), and draws the kind the glass service grants;
     * otherwise it gives the picture back and draws the stored frame. A pane docked back into the
     * tiled tree is no longer inside the float, so it gives its picture back too. Whether the float
     * can be seen (minimised, another Home page, a swipe) never changes it: a hidden float holds no
     * layer, and its first frame back is recorded before it draws.
     */
    private void syncFloatLiveGlass(@NonNull FloatingPaneContainer container) {
        PaneGlassBackdropView slab = mPaneGlassViews.get(container.mLeaf.session);
        if (slab == null) return;
        if (FloatLiveGlass.wants(FloatLiveGlass.inside(slab, container),
                slab.getVisibility() == View.VISIBLE)) {
            FloatGlass glass = floatGlassOf(container);
            slab.setLivePicture(glass == null ? null : glass.wear(slab, container.mGlassRedress));
        } else {
            if (slab.livePicture() != null) slab.setLivePicture(null);
            FloatGlass glass = floatGlassOf(container);
            if (glass != null) glass.drop(slab);
        }
        // The titlebar shows the same picture, so glass on glass reaches it too, at no slot of
        // its own: the recording reaches up over the strip.
        container.titlebar().setLiveGlass(slab.livePicture());
        container.aimLiveGlass(slab);
    }

    /** The windows' Corners changed: open Home floats re-cut their glass, outline, titlebar and rim at the new radius. */
    public void onWindowCornersChanged() {
        if (mHomeFloatContainers.isEmpty()) return;
        applyPaneGlass();
        updateHomeFloatBorders();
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
            PaneSurfaceStyle style = isHomeFloatSession(entry.getKey()) ? homeFloatStyle() : mSurfaceStyle;
            float paneRadius = isHomeFloatSession(entry.getKey()) ? homeFloatRadiusPx() : radiusPx;
            if (!PaneGlass.apply(style, frame, backdrop, paneRadius, true))
                releasePanePlank(frame);
        }
        // A float's titlebar is cut from the same glass as its pane, in the same pass; and its
        // slab takes Live blur's picture or the stored frame, as Live and the slab now stand.
        for (FloatingPaneContainer container : mFloatContainers.values()) {
            container.titlebar().dress(mSurfaceStyle, radiusPx);
            container.reshapeContent();
            syncFloatLiveGlass(container);
        }
        // Asked only with floats to dress: it reads the settings when Trmx is off.
        boolean homeGlass = !mHomeFloatContainers.isEmpty() && homeFloatGlassActive();
        for (FloatingPaneContainer container : mHomeFloatContainers.values()) {
            container.titlebar().dress(homeFloatStyle(), homeFloatRadiusPx());
            container.dressFill(homeGlass);
            container.reshapeContent();
            syncFloatLiveGlass(container);
        }
        // The corner tab is cut from the same glass as the pane it grows out of, and re-dressed
        // in the same pass, so a new frost frame reaches the tab as it reaches the slabs.
        if (mInteractionOverlay != null)
            PaneGlass.dressTab(mSurfaceStyle, mInteractionOverlay.controlsView(), com.termux.shared.termux.settings.preferences.TermuxAppSharedPreferences.terminalPageId());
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
            || openingLine != mDressedOpeningLine
            || homeGlass != mDressedHomeGlassActive;
        mDressedHomeGlassActive = homeGlass;
        mDressedOpeningLine = openingLine;
        mDressedGlassActive = active;
        mDressedGlassRadiusPx = radiusPx;
        mDressedGlassPaneCount = mPaneFrames.size();
        if (shapeMoved) updateActiveBorders();
    }

    /**
     * Brings the view tree for {@code node} into being, reusing {@code existing} wherever its shape
     * already matches: a pane frame that is already in its slot stays there, a split container
     * keeps its children and only takes new weights and orientation, and only the branch a split,
     * a close or a re-tile actually changed is built afresh. The old render detached every pane on
     * every call — 27 ms of the 82 ms a Ctrl+Alt+H spent before its first frame on Pong
     * (2026-09-09), for panes that had not moved — and each re-attach cost the view its layout.
     */
    private View reconcile(@Nullable View existing, @NonNull Node node) {
        if (node instanceof Leaf && ((Leaf) node).isLinux()) {
            PaneContentFrame linux = frameOf((Leaf) node);
            if (linux == null) return new FrameLayout(mHostView.getContext());
            if (linux != existing && linux.getParent() instanceof ViewGroup)
                ((ViewGroup) linux.getParent()).removeView(linux);
            resetFrameTransform(linux);
            return linux;
        }
        if (node instanceof Leaf) {
            TerminalSession session = ((Leaf) node).session;
            PaneContentFrame frame = mPaneFrames.get(session);
            if (frame != null && existing == frame) {
                // A cached frame may still carry a half-finished entry animation's alpha/scale.
                resetFrameTransform(frame);
                refreshAttachedPaneView(session);
                return frame;
            }
            return paneFrameFor(session);
        }
        Split split = (Split) node;
        boolean vertical = split.orientation == LinearLayout.VERTICAL;
        int match = LinearLayout.LayoutParams.MATCH_PARENT;
        int gapPx = dp(paneGapDp());
        LinearLayout ll = existing instanceof LinearLayout
            && ((LinearLayout) existing).getChildCount() == 3
            && ((LinearLayout) existing).getOrientation() == split.orientation
            ? (LinearLayout) existing : null;
        if (ll == null) {
            ll = new LinearLayout(mHostView.getContext());
            ll.setOrientation(split.orientation);
            ll.setClipChildren(false);
            ll.setClipToPadding(false);
            View divider = new View(mHostView.getContext());
            divider.setTag(com.termux.R.id.help_split_divider, Boolean.TRUE);
            divider.setBackground(ContextCompat.getDrawable(mHostView.getContext(),
                R.drawable.pane_divider));
            ll.addView(reconcile(null, split.a), new LinearLayout.LayoutParams(
                vertical ? match : 0, vertical ? 0 : match, split.weightA));
            // Inner padding: the gap is what turns two panes into two slabs rather than one sheet
            // with a line through it, so it is user-tunable rather than the old fixed hairline.
            ll.addView(divider, new LinearLayout.LayoutParams(
                vertical ? match : gapPx, vertical ? gapPx : match));
            ll.addView(reconcile(null, split.b), new LinearLayout.LayoutParams(
                vertical ? match : 0, vertical ? 0 : match, split.weightB));
        } else {
            View oldA = ll.getChildAt(0);
            View divider = ll.getChildAt(1);
            View oldB = ll.getChildAt(2);
            // Reconciling a child may pull a frame out of this container — into a new nested one,
            // or into this container's other slot when two siblings trade shells — so both are
            // resolved before either slot is touched, and the slots are then set by identity.
            View newA = reconcile(oldA, split.a);
            View newB = reconcile(oldB, split.b);
            arrangeSplitChildren(ll, newA, divider, newB);
            ll.getChildAt(0).setLayoutParams(new LinearLayout.LayoutParams(
                vertical ? match : 0, vertical ? 0 : match, split.weightA));
            ll.getChildAt(2).setLayoutParams(new LinearLayout.LayoutParams(
                vertical ? match : 0, vertical ? 0 : match, split.weightB));
            ViewGroup.LayoutParams dividerParams = divider.getLayoutParams();
            dividerParams.width = vertical ? match : gapPx;
            dividerParams.height = vertical ? gapPx : match;
            divider.setLayoutParams(dividerParams);
        }
        mSplitLayouts.put(split, ll);
        return ll;
    }

    /**
     * Makes a reused split container hold exactly {@code [a, divider, b]}, wherever each of them
     * currently is: a view already in its slot stays attached, one sitting elsewhere (another
     * container, or this one's other slot) is moved in, and anything left over is dropped.
     */
    private static void arrangeSplitChildren(@NonNull LinearLayout ll, @NonNull View a,
                                             @NonNull View divider, @NonNull View b) {
        View[] slots = {a, divider, b};
        for (int i = 0; i < slots.length; i++) {
            View child = slots[i];
            if (i < ll.getChildCount() && ll.getChildAt(i) == child) continue;
            if (child.getParent() instanceof ViewGroup)
                ((ViewGroup) child.getParent()).removeView(child);
            ll.addView(child, i);
        }
        while (ll.getChildCount() > slots.length) ll.removeViewAt(slots.length);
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
            PaneFlick flick = new PaneFlick(new PaneSwapPolicy.TwoFingerSwipe(
                view.getResources().getDisplayMetrics().density,
                ViewConfiguration.get(view.getContext()).getScaledTouchSlop()));
            view.setOnTouchListener((v, ev) -> {
                if (ev.getActionMasked() == MotionEvent.ACTION_DOWN) {
                    TerminalSession s = ((TerminalView) v).getCurrentSession();
                    if (s != null) focusSession(s);
                }
                return onPaneTouchForSwap((TerminalView) v, ev, flick);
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

    /** One pane view's two-finger flick watch: the classifier, and whether its stream is taken. */
    private static final class PaneFlick {
        final PaneSwapPolicy.TwoFingerSwipe swipe;
        /** A flick swapped the pane: the rest of this stream is no longer the terminal's. */
        boolean swallowing;

        PaneFlick(@NonNull PaneSwapPolicy.TwoFingerSwipe swipe) { this.swipe = swipe; }
    }

    /**
     * Watches a pane's touches for a brisk two-finger flick and swaps the pane with its neighbour
     * across that edge the moment one is seen. Until then every event stays the terminal's, so its
     * pinch and two-finger scroll are untouched; once it swaps, the terminal is told its gesture is
     * over and the rest of the stream is swallowed. Returns whether {@code ev} was consumed.
     */
    private boolean onPaneTouchForSwap(@NonNull TerminalView view, @NonNull MotionEvent ev,
                                       @NonNull PaneFlick flick) {
        int action = ev.getActionMasked();
        if (action == MotionEvent.ACTION_DOWN) {
            flick.swallowing = false;
            flick.swipe.reset();
            return false;
        }
        boolean ending = action == MotionEvent.ACTION_UP || action == MotionEvent.ACTION_CANCEL;
        if (flick.swallowing) {
            if (ending) flick.swallowing = false;
            return true;
        }
        if (ending) {
            flick.swipe.reset();
            return false;
        }
        int lifting = action == MotionEvent.ACTION_POINTER_UP ? ev.getActionIndex() : -1;
        int down = ev.getPointerCount() - (lifting >= 0 ? 1 : 0);
        float sumX = 0f, sumY = 0f;
        float firstX = 0f, firstY = 0f, spread = 0f;
        int counted = 0;
        for (int i = 0; i < ev.getPointerCount(); i++) {
            if (i == lifting) continue;
            float x = ev.getX(i), y = ev.getY(i);
            sumX += x;
            sumY += y;
            if (counted == 0) {
                firstX = x;
                firstY = y;
            } else if (counted == 1) {
                spread = (float) Math.hypot(x - firstX, y - firstY);
            }
            counted++;
        }
        if (counted == 0) return false;
        PaneSwapPolicy.TwoFingerSwipe.State state =
            flick.swipe.update(down, sumX / counted, sumY / counted, spread, ev.getEventTime());
        if (state != PaneSwapPolicy.TwoFingerSwipe.State.SWIPED) return false;
        PaneSwapPolicy.Direction direction = flick.swipe.direction();
        TerminalSession session = view.getCurrentSession();
        if (direction == null || session == null || session != getActiveSession()
            || view.isSelectingText() || swapNeighbourOfActive(direction) == null) {
            return false;
        }
        // The cancel passes back through this listener before the stream is marked taken, so it
        // reaches the terminal: no scroll fling, no zoom and no mouse report survives the swap.
        long now = SystemClock.uptimeMillis();
        MotionEvent cancel = MotionEvent.obtain(now, now, MotionEvent.ACTION_CANCEL, 0f, 0f, 0);
        view.dispatchTouchEvent(cancel);
        cancel.recycle();
        flick.swallowing = true;
        swapActivePaneTowards(direction);
        return true;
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
        Window floatWindow = mFocusedHomeFloat;
        if (floatWindow != null && floatWindow.active != null && floatWindow.active.session != null)
            return floatWindow.active;
        return mActiveWindow == null ? null : mActiveWindow.active;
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
        List<TerminalView> views = getVisiblePaneViews();
        boolean split = tiledPaneCount() > 1;
        TerminalSession activeSession = getActiveSession();
        // Focusing a pane on screen acknowledges whatever it was asking for.
        if (activeSession != null && mHost.isTerminalPlaceOnScreen())
            mPaneAttention.clear(activeSession.getPid());
        java.util.Set<TerminalSession> floatingSessions = new java.util.HashSet<>();
        if (mActiveWindow != null) {
            for (Leaf leaf : mActiveWindow.floating) floatingSessions.add(leaf.session);
        }
        // A float always carries its own focus-keyed border, so a window with one counts as split
        // for the border's decision (PaneBorderStyle).
        int paneCount = tiledPaneCount() + floatingSessions.size();
        PaneBorderStyle.Palette palette = PaneRim.palette(mHostView.getContext());
        float density = mHostView.getResources().getDisplayMetrics().density;
        mAlongTop.clear();
        StatusRowPane.collectAlongTop(statusRowTree(), mAlongTop);
        for (TerminalView v : views) {
            TerminalSession paneSession = v.getCurrentSession();
            PaneContentFrame frame = mPaneFrames.get(paneSession);
            if (frame == null) continue;
            boolean floating = floatingSessions.contains(paneSession);
            boolean glassShape = paneGlassActive();
            PaneBorderStyle.Decision border = PaneBorderStyle.decide(paneCount,
                paneSession == activeSession, paneAsks(paneSession.getPid()), palette);
            // A lone plain pane wearing the shared rim carries no border and no clip of its own:
            // the terminal host draws the same rim around this one frame and rounds the corners,
            // and pads the arc's clearance itself (TermuxActivity.applyPaneHostCornerPadding). So
            // the frame is told it is square — handing it the radius as well made the terminal pay
            // that clearance twice, for an arc the frame never draws. A pane that asks for
            // attention takes the frame's own border instead, so the glow can show.
            boolean bare = !split && mMaximizedLeaf == null && !floating && !glassShape
                && border.kind == PaneBorderStyle.Kind.RIM;
            dressPaneFrame(frame, paneSession, border, bare, glassShape, density);
            boolean top = !floating && holdsStatusRow(frame);
            frame.setStatusRowPx(top ? mStatusRowPx : 0);
            frame.setCardTopPx(com.termux.app.statusbar.PaneRowPolicy.cardTopPx(mStatusRowPx > 0,
                mAlongTop.size(), top, mStatusRowPx));
            if (bare) continue;
            // A float's titlebar wears the border its pane wears: the focused float's strip
            // carries the active rim with it.
            if (floating) {
                FloatingPaneContainer container = floatContainerFor(paneSession);
                if (container != null) {
                    container.titlebar().applyRim(glassShape, paneRadiusPx(), border,
                        mSurfaceStyle, mRimTravelAlpha, paneSession == activeSession);
                }
            }
        }
        if (mActiveWindow != null) {
            boolean glassShape = paneGlassActive();
            dressLinuxLeaves(leavesOf(mMaximizedLeaf != null ? mMaximizedLeaf : mActiveWindow.root),
                mActiveWindow.active, paneCount, glassShape, palette, density);
        }
        applyCursorOwnership();
        // A glow made while the page is parked off screen starts held, not pulsing unseen.
        applyAttentionHold();
        // The resize chevrons dim with focus like the pane borders do.
        for (FloatingPaneContainer container : mFloatContainers.values()) container.invalidate();
        updateHomeFloatBorders();
    }

    /**
     * The Linux panes among {@code leaves} wear the shape and rim a terminal pane does: only the
     * focused one the active colour, every other the shared rim.
     */
    private void dressLinuxLeaves(@NonNull List<Leaf> leaves, @Nullable Leaf active, int paneCount,
                                  boolean glassShape, @NonNull PaneBorderStyle.Palette palette,
                                  float density) {
        for (Leaf leaf : leaves) {
            if (!leaf.isLinux()) continue;
            PaneContentFrame frame = frameOf(leaf);
            if (frame == null) continue;
            PaneBorderStyle.Decision border = PaneBorderStyle.decide(paneCount, leaf == active,
                mLinuxPanes != null && mLinuxPanes.asking(leaf.linuxWindowId), palette);
            dressPaneFrame(frame, leaf, border, false, glassShape, density);
        }
    }

    /**
     * One tiled pane's shape and rim, as {@link PaneBorderStyle} decided them. {@code bare}: a
     * lone plain pane wearing the shared rim carries no border and no clip of its own — the
     * terminal host draws the same rim around this one frame and rounds the corners, and pads the
     * arc's clearance itself (TermuxActivity.applyPaneHostCornerPadding). So the frame is told it
     * is square; handing it the radius as well made the terminal pay that clearance twice.
     */
    private void dressPaneFrame(@NonNull PaneContentFrame frame, @NonNull Object session,
                                @NonNull PaneBorderStyle.Decision border, boolean bare,
                                boolean glassShape, float density) {
        // Otherwise the pane's shape, and with it the clearance the terminal is laid out
        // inside. One radius for every pane, whatever is edging it — the glass slab, the
        // float's card, the border's own arc — since all of them round the same corners over
        // the same cells. Only glass clips here: a float clips on its own wrapper and a
        // stroke does not clip at all. The frame also learns how wide the border it is about
        // to wear is, so the band it fills behind the grid stops at the border's inner edge.
        frame.setPaneShape(bare ? 0f : paneRadiusPxFor(session), glassShape);
        frame.setRimStrokePx(bare ? 0f : paneBorderStrokePx(glassShape, true, density));
        frame.setBezelFill(bezelFill());
        if (bare) {
            PaneRim gone = mBorderStates.remove(session);
            if (gone != null) gone.clear(frame);
            else frame.setForeground(null);
            return;
        }
        // The decision is PaneBorderStyle's; this only renders it. A lone pane and every
        // unfocused pane wear the shared rim, the focused pane of a split the Material active
        // colour, and a pane asking for the user the attention glow.
        PaneRim rim = mBorderStates.get(session);
        if (rim == null) rim = new PaneRim();
        if (rim.apply(frame, glassShape, paneRadiusPxFor(session), border, mSurfaceStyle)) {
            // A rim built mid-slide (a split made while the wall moves) fades like the rest.
            rim.setTravelAlpha(mRimTravelAlpha);
            mBorderStates.put(session, rim);
        } else {
            mBorderStates.remove(session);
        }
    }

    /**
     * A live neighbour's panes dressed as {@link #updateActiveBordersLocked} dresses them when
     * that window is in front: the same shape (and with it the same clearance the terminal is
     * laid out inside), the same rim and the same glass clip, so the window that slides in is the
     * window that lands. Its container takes the host's padding for the same reason.
     */
    private void dressNeighbourFrames(@NonNull Window w, @NonNull FrameLayout container) {
        if (container.getPaddingLeft() != mHostView.getPaddingLeft()
            || container.getPaddingTop() != mHostView.getPaddingTop()
            || container.getPaddingRight() != mHostView.getPaddingRight()
            || container.getPaddingBottom() != mHostView.getPaddingBottom()) {
            container.setPadding(mHostView.getPaddingLeft(), mHostView.getPaddingTop(),
                mHostView.getPaddingRight(), mHostView.getPaddingBottom());
        }
        boolean stacked = LAYOUT_STACK.equals(w.layoutPolicy) && w.active != null;
        List<Leaf> tiled = leavesOf(w.root);
        boolean split = tiled.size() > 1;
        int paneCount = tiled.size() + w.floating.size();
        PaneBorderStyle.Palette palette = PaneRim.palette(mHostView.getContext());
        float density = mHostView.getResources().getDisplayMetrics().density;
        boolean glassShape = paneGlassActive();
        Node shown = shownTreeOf(w);
        int alongTop = StatusRowPane.panesAlongTop(shown);
        for (Leaf leaf : stacked ? java.util.Collections.singletonList(w.active) : tiled) {
            if (leaf.isLinux()) continue;
            PaneContentFrame frame = frameOf(leaf);
            if (frame == null) continue;
            PaneBorderStyle.Decision border = PaneBorderStyle.decide(paneCount, leaf == w.active,
                paneAsks(leaf.session.getPid()), palette);
            boolean bare = !split && !stacked && !glassShape
                && border.kind == PaneBorderStyle.Kind.RIM;
            dressPaneFrame(frame, leaf.session, border, bare, glassShape, density);
            boolean top = StatusRowPane.alongTop(leaf, shown);
            frame.setStatusRowPx(top ? mStatusRowPx : 0);
            frame.setCardTopPx(com.termux.app.statusbar.PaneRowPolicy.cardTopPx(mStatusRowPx > 0,
                alongTop, top, mStatusRowPx));
        }
        dressLinuxLeaves(tiled, w.active, paneCount, glassShape, palette, density);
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
        for (int slot = 0; slot < mNeighbourWindows.length; slot++) {
            Window w = mNeighbourWindows[slot];
            if (w != null && mNeighbourContainers[slot] != null)
                dressNeighbourFrames(w, mNeighbourContainers[slot]);
        }
    }

    /**
     * The frame that holds the status bar's thin row in the window in front, the one the row is
     * laid over; null when no pane holds it.
     */
    @Nullable
    public PaneContentFrame statusRowFrame() {
        if (mStatusRowPx <= 0 || mActiveWindow == null) return null;
        Leaf top = topLeftLeaf(statusRowTree());
        return top == null ? null : frameOf(top);
    }

    /**
     * The frame at the other end of the status bar's thin row in the window in front: the pane on
     * screen at the top-right, the same frame as {@link #statusRowFrame} when one pane holds the
     * top; null when no pane holds the row.
     */
    @Nullable
    public PaneContentFrame statusRowEndFrame() {
        if (mStatusRowPx <= 0 || mActiveWindow == null) return null;
        Leaf end = StatusRowPane.endAlongTop(statusRowTree(), true,
            mHostView.getLayoutDirection() == View.LAYOUT_DIRECTION_RTL);
        return end == null ? null : frameOf(end);
    }

    /** The tree on screen in the window in front: the maximized pane alone, else its shown tree. */
    @Nullable
    private Node statusRowTree() {
        if (mActiveWindow == null) return null;
        return mMaximizedLeaf != null ? mMaximizedLeaf : shownTreeOf(mActiveWindow);
    }

    /** The panes along the top of {@link #statusRowTree}, refilled per dress; never kept. */
    private final List<Leaf> mAlongTop = new ArrayList<>();

    /** Whether {@code frame} is one of {@link #mAlongTop}'s, the panes that hold the row's room. */
    private boolean holdsStatusRow(@NonNull PaneContentFrame frame) {
        for (int i = 0; i < mAlongTop.size(); i++)
            if (frameOf(mAlongTop.get(i)) == frame) return true;
        return false;
    }

    /**
     * The leaf on screen at the top-left of {@code node}: the first child of every split but a
     * side-by-side one in a right-to-left layout, which lays its first child on the right
     * ({@link StatusRowPane#takesFirst}).
     */
    @Nullable
    private Leaf topLeftLeaf(@Nullable Node node) {
        boolean rtl = mHostView.getLayoutDirection() == View.LAYOUT_DIRECTION_RTL;
        while (node instanceof Split) {
            Split split = (Split) node;
            node = StatusRowPane.takesFirst(split.orientation == LinearLayout.HORIZONTAL, rtl)
                ? split.a : split.b;
        }
        return (Leaf) node;
    }

    @Nullable
    private FloatingPaneContainer floatContainerFor(@NonNull TerminalSession session) {
        for (Map.Entry<Leaf, FloatingPaneContainer> entry : mFloatContainers.entrySet())
            if (entry.getKey().session == session) return entry.getValue();
        return null;
    }

    /**
     * The one door for "this pane asks for the user": the bell (and the OSC 9, 777, 99 and
     * {@code launcherctl notify} messages that ring it), an agent that is blocked, a progress
     * report in error. A pane already focused on screen is not asking, so raising it is ignored.
     */
    public void setPaneAttention(@NonNull TerminalSession pane, @NonNull PaneAttention.Cause cause,
                                 boolean on) {
        int id = pane.getPid();
        if (id < 1) return;
        if (on && pane == getActiveSession() && mHost.isTerminalPlaceOnScreen()) return;
        mPaneAttention.set(id, cause, on);
    }

    /**
     * Mark {@code pane} finished, or not (#488): its program reported done, or its command ended
     * while unseen; running again unfinishes it. A pane already focused on screen has nothing to
     * report, so finishing it is ignored, as {@link #setPaneAttention} ignores a request.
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

    /** A shell's mark moved in {@link ShellMarks}: the rims are dressed again. */
    public void repaintShellMarks() {
        repaintAttentionBorders();
    }

    /** Whether {@code pid}'s pane asks for the user, wherever its mark lives. */
    private boolean paneAsks(int pid) {
        WindowStateMark owned = mShellMarks == null ? null : mShellMarks.markOf(pid);
        return owned != null ? owned == WindowStateMark.ATTENTION : mPaneAttention.isSet(pid);
    }

    /** Told after any pane's state mark changed (#488); null for none. Main thread. */
    @Nullable private Runnable mPaneMarkListener;

    public void setPaneMarkListener(@Nullable Runnable listener) {
        mPaneMarkListener = listener;
    }

    /** Forget attention for panes that no longer exist. */
    public void retainPaneAttention(@NonNull java.util.Set<Integer> livePaneIds) {
        mPaneAttention.retain(livePaneIds);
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
            for (TerminalView view : getVisiblePaneViews()) {
                view.setWallPageOffScreen(offScreen);
            }
            // The one frame of a slide the borders are re-dressed in: the page's first frame
            // back on screen.
            if (!offScreen) onTerminalPlaceShown();
        }
        if ((changed & com.termux.app.wall.WallPose.COVERED) != 0) {
            // A Linux window over the Terminal page: its panes cannot be seen, the same boolean
            // that pauses their kitty animation (TerminalView#setPaneHiddenBy).
            boolean covered = pose.terminalCovered();
            for (TerminalView view : getVisiblePaneViews()) {
                view.setPaneHiddenBy(TerminalView.HIDDEN_BY_LINUX_WINDOW, covered);
            }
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

    /** A Linux window started or stopped asking for the user: the panes re-dress their rims. */
    public void repaintLinuxPaneBorders() {
        repaintAttentionBorders();
    }

    private void repaintAttentionBorders() {
        if (!mUpdatingBorders && mActiveWindow != null) updateActiveBorders();
    }

    /**
     * How much of every pane's rim the wall's slide leaves showing (PaneWallPolicy#outlineAlpha):
     * the terminal page's outline is its panes' rims, and they fade with the other pages' so one
     * edge shows while the wall moves. A rim applied after this call takes the same share.
     */
    public void setRimTravelAlpha(float alpha) {
        mRimTravelAlpha = alpha;
        for (PaneRim rim : mBorderStates.values()) rim.setTravelAlpha(alpha);
        for (FloatingPaneContainer container : mFloatContainers.values())
            container.titlebar().setRimTravelAlpha(alpha);
    }


    private void focusActiveView() {
        if (!mHost.shouldTerminalTakeFocus()) return;
        // The same rule as the activity's hand-back: a stale claim on the pane does not count as
        // holding the keys. Not quiet, as before: the pane's own focus listener still hears it.
        PaneKeys.handTo(getActivePaneView(), false);
    }

    static float clampFirstWeight(float total, float candidate) {
        float min = total * 0.18f;
        return Math.max(min, Math.min(total - min, candidate));
    }

    /**
     * Whether the pane tree answers touches at its corners at all. A split does, for its seams
     * and each pane's move/maximize/close tab; a maximized pane does, for its own tab; and a
     * lone pane does too, for the one thing its corner offers — the surface editor.
     */
    static boolean shouldShowInteractionOverlay(int paneCount, boolean maximized) {
        return maximized || paneCount >= 1;
    }

    /**
     * Whether the window is a single, unsplit pane. Its corner tab is a shortcut to the surface
     * editor rather than the pane controls, which only mean something once there is a second pane
     * to move against, cover or leave behind.
     */
    static boolean isLonePane(int paneCount, boolean maximized) {
        return !maximized && paneCount == 1;
    }

    /**
     * The buttons of a split pane's corner tab, in the order they are drawn: close, move and
     * maximise, and nothing else (More is the Terminal long-press menu's). The grip needs a neighbour to move onto, so a maximised pane
     * has none. Minimal mode is a layout, not a pane state, so a split's tab is the same in it.
     *
     * @param rtl whether the tab is at the bottom-left corner, which flips the order
     * @return the overlay's action ids
     */
    @NonNull
    static int[] splitTabActions(boolean maximised, boolean rtl) {
        return splitTabActions(maximised, rtl, false, false);
    }

    /**
     * {@link #splitTabActions(boolean, boolean)}, for a Linux window's pane when {@code linux}: the
     * window's controls in the order its mark shows them, Minimise, Maximise, Move, Scale and
     * Close last ({@code scales} false drops Scale: an X window shares the server's).
     */
    @NonNull
    static int[] splitTabActions(boolean maximised, boolean rtl, boolean linux, boolean scales) {
        int count = 1 + (maximised ? 0 : 1) + 1 + (linux ? 1 : 0) + (linux && scales ? 1 : 0);
        int[] ids = new int[count];
        int at = 0;
        ids[at++] = PaneInteractionOverlay.ACTION_CLOSE;
        if (linux && scales) ids[at++] = PaneInteractionOverlay.ACTION_SCALE;
        if (!maximised) ids[at++] = PaneInteractionOverlay.ACTION_MOVE_PANE;
        ids[at++] = PaneInteractionOverlay.ACTION_MAXIMIZE;
        if (linux) ids[at++] = PaneInteractionOverlay.ACTION_MINIMISE;
        // The view lays buttons out left to right; the tab is at the bottom-end corner, so Close
        // goes to the far end: last in left-to-right, first in right-to-left.
        if (!rtl) {
            for (int a = 0, b = count - 1; a < b; a++, b--) {
                int t = ids[a];
                ids[a] = ids[b];
                ids[b] = t;
            }
        }
        return ids;
    }

    static float snapFirstWeightToCell(float total, float availablePixels,
                                       float currentWeight, float cellPixels) {
        if (total <= 0f || availablePixels <= 0f || cellPixels <= 0f) {
            return clampFirstWeight(total, currentWeight);
        }
        float currentPixels = availablePixels * currentWeight / total;
        float snappedPixels = Math.round(currentPixels / cellPixels) * cellPixels;
        return clampFirstWeight(total, total * snappedPixels / availablePixels);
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

    /**
     * The corner of {@code pane} a point belongs to: the nearer half in each axis. A touch on a
     * divider raises the tab out of this corner, so it hangs off the pane edge the finger is
     * actually on and never reaches back across the seam onto the neighbour.
     *
     * <p>The point may lie outside the pane — the empty pixels of a divider belong to the panes on
     * either side of it — which is why this compares against the pane's middle rather than asking
     * whether the pane contains it.
     */
    static int cornerNearestPoint(@NonNull RectF pane, float x, float y) {
        boolean left = x <= pane.centerX();
        if (y <= pane.centerY()) return left ? CornerZones.TOP_LEFT : CornerZones.TOP_RIGHT;
        return left ? CornerZones.BOTTOM_LEFT : CornerZones.BOTTOM_RIGHT;
    }

    /**
     * Where the tab goes on a pane nobody took by the corner — one dropped somewhere new, or
     * swapped with its neighbour. It comes out of the top corner nearest the point the finger let
     * go at, so it lands on the side of the pane the hand is already on, and falls back to
     * {@code fallback} when the pane has no frame to measure.
     */
    static int dropCorner(@Nullable RectF pane, float x, float y, int fallback) {
        if (pane == null || pane.width() <= 0f) return fallback;
        return x <= pane.centerX() ? CornerZones.TOP_LEFT : CornerZones.TOP_RIGHT;
    }

    private void setAllPaneSizeUpdatesPaused(boolean paused, boolean allowZeroHeight) {
        if (paused) {
            for (TerminalView view : mPaneViews.values())
                view.setTerminalSizeUpdatesPaused(true, false);
            return;
        }
        String cause = mReturnHoldInSpan ? TerminalView.CAUSE_RETURN_HOLD : "resume";
        mReturnHoldInSpan = false;
        java.util.HashSet<TerminalView> tiled = new java.util.HashSet<>(getVisiblePaneViews());
        java.util.HashSet<TerminalView> visible = new java.util.HashSet<>(tiled);
        // A Home float laid out during the hold is owed that size: discarded, its shell never gets
        // an emulator and the pane draws nothing but black.
        visible.addAll(shownHomeFloatPaneViews());
        // So is a terminal widget whose cell moved during the hold: discarded, its shell kept the
        // old rows in a shorter cell and the rows past the cell, the prompt among them, were cut.
        visible.addAll(shownHostedFloatPaneViews());
        for (TerminalView view : mPaneViews.values()) {
            // A live neighbour is owed its size like a pane on screen when its container is laid
            // out (the wall lays a filled one out at the Terminal page's size at rest too); one
            // that never was holds the size it had, as a hidden window does.
            FrameLayout neighbour = neighbourContainerOf(view);
            if (neighbour != null) {
                if (neighbour.getVisibility() != View.GONE || neighbour.isLaidOut()) {
                    view.setTerminalSizeUpdatesPaused(false, allowZeroHeight, cause);
                } else {
                    view.resumeTerminalSizeUpdatesDiscardingPending();
                }
                continue;
            }
            if (visible.contains(view)) {
                if (mReturnHoldDropsPending && tiled.contains(view)) {
                    view.resumeTerminalSizeUpdatesDiscardingPending();
                } else {
                    view.setTerminalSizeUpdatesPaused(false, allowZeroHeight, cause);
                }
            } else view.resumeTerminalSizeUpdatesDiscardingPending();
        }
    }

    /**
     * Transparent interaction layer: generous border hit targets without thick layout dividers.
     *
     * <p>A corner square here is <em>held</em>, not tapped. The terminal is the one surface whose
     * own program draws into its corners, so a touch that lands in a square is handed straight to
     * the pane's {@link TerminalView} and only becomes this overlay's once the finger has rested
     * for {@link HoldTiming#holdTimeoutMs()}; see {@link CornerHold}. The Widgets and Display
     * frames hold their corners the same way, on squares of the same
     * {@link CornerZones#PANE_SIZE_DP}.
     *
     * <p>The corner tab itself is not drawn here. It is a {@link PaneControlsView}, the same view
     * the Widgets page and the display window carry, told where the held pane is by a frame source; this
     * overlay keeps the touches, as those pages keep theirs, and asks the view which button a
     * finger landed on. That is what lets the tab hold a list of buttons of any length instead of
     * the four slots it used to have, and scale them down on a narrow pane the way the pages' do.
     */
    private final class PaneInteractionOverlay extends View {

        private static final int ACTION_NONE = PaneControlsView.ACTION_NONE;
        private static final int ACTION_MOVE_PANE = 0;
        private static final int ACTION_MAXIMIZE = 1;
        private static final int ACTION_CLOSE = 2;
        private static final int ACTION_HELP = 4;
        private static final int ACTION_SETTINGS = 6;
        /** Turn automatic tiling on or off. */
        private static final int ACTION_AUTO_TILING = 7;
        /** Open the Appearance editor on the terminal's card. */
        private static final int ACTION_APPEARANCE = 8;
        /** Minimal mode on or off for the terminal place; the glyph shows which. */
        private static final int ACTION_MINIMAL = 9;
        /** The terminal's More sheet, for this pane; always the last button. */
        private static final int ACTION_MORE = 10;
        /** A Linux window's pane leaves the split and waits as a chip. */
        private static final int ACTION_MINIMISE = 11;
        /** A Linux window's pane brings out its scale rail. */
        private static final int ACTION_SCALE = 12;

        private final Paint mPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        /** Scratch for the handle pips, so a drag does not allocate a rect per frame. */
        private final RectF mHandleRect = new RectF();
        /** Scratch for pane rects read while drawing. */
        private final RectF mDrawPaneRect = new RectF();
        private final RectF mDrawDropHalfRect = new RectF();
        private final RectF mGlowClipRect = new RectF();
        private final RectF mGlowBorderRect = new RectF();
        /** Scratch for the pane rect the tab's frame source answers with. */
        private final RectF mGeometryPaneRect = new RectF();
        /** Scratch for pane rects read while hit-testing a touch stream. */
        private final RectF mHitPaneRect = new RectF();
        /** {@link #dividerGapsAt}'s scratch for each divider's frame. */
        private final RectF mHitDividerRect = new RectF();
        /** The tab itself, laid over the whole host and pointed at whichever pane was tapped. */
        private final PaneControlsView mControls;

        @Nullable private Split mXSplit;
        @Nullable private Split mYSplit;
        @Nullable private Leaf mCornerTapLeaf;
        /** Which of that leaf's corners the finger is on, or {@link CornerZones#NONE}. */
        private int mPressedCorner = CornerZones.NONE;
        @Nullable private Leaf mControlLeaf;
        @Nullable private Leaf mMovingLeaf;
        @Nullable private Leaf mMoveTarget;
        private float mDownX;
        private float mDownY;
        private float mHandleX;
        private float mHandleY;
        private float mXWeightA;
        private float mXWeightB;
        private float mYWeightA;
        private float mYWeightB;
        private boolean mDraggingDivider;
        /** The grid's pause for the divider drag under way: resized at each pause and the lift. */
        private final PausedDragHold mDividerDrag = new PausedDragHold();
        /** A finger went down in a divider's gap: the gesture is the divider's, not a corner's. */
        private boolean mGapGesture;
        /** The splits whose gap held that finger, until its first movement says which it drags. */
        @Nullable private List<SplitDividerHit.Gap> mGapCandidates;
        private boolean mCornerPressed;
        private boolean mTouchMoved;
        private int mPressedControlAction = ACTION_NONE;
        /** Who owns a finger down in a corner square: the program under it, or this corner. */
        private final CornerHold mHold = new CornerHold();
        /**
         * The pane's terminal while the corner has not claimed the gesture. A sibling view that
         * returns false on the down never sees the rest of the stream, so the square cannot let a
         * touch fall through — it keeps it and hands the terminal a copy of every event instead.
         */
        @Nullable private TerminalView mForwardTarget;
        /**
         * Its own handler rather than {@link View#postDelayed}: a detached view queues those until
         * it is attached, and the hold has to fire whether or not this overlay is on screen yet.
         */
        private final Handler mHoldHandler = new Handler(Looper.getMainLooper());
        private final Runnable mHoldElapsed = this::onHoldElapsed;

        PaneInteractionOverlay() {
            super(mHostView.getContext());
            setWillNotDraw(false);
            setClickable(true);
            setFocusable(false);
            setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_YES);
            setContentDescription("Pane resize and controls");
            mControls = new PaneControlsView(mHostView.getContext());
            mControls.setListener(this::runControlAction);
            // The tab hangs off the pane the finger asked at, not off this overlay, and the pane
            // may move or be shaped again under a tab already out — so it is read afresh rather
            // than pushed in.
            mControls.setFrameSource(frame -> {
                RectF pane = mControlLeaf == null ? null : paneRect(mControlLeaf, mGeometryPaneRect);
                if (pane == null) return false;
                frame.bounds.set(pane);
                frame.radiusPx = controlCornerRadiusPx();
                frame.borderPx = controlBorderStrokePx();
                return true;
            });
            applyControlActions();
        }

        /** The tab, so the controller can hang it off the host beside this overlay. */
        @NonNull
        PaneControlsView controlsView() {
            return mControls;
        }

        /**
         * A pane's own tab always redraws with the overlay: the two are one picture, and the pane
         * under the tab moves while this overlay is the thing being dragged.
         */
        @Override
        public void invalidate() {
            super.invalidate();
            if (mControls != null) mControls.invalidate();
        }

        /**
         * What the tab carries, for the pane it is out on. Alone, a pane has nothing to move,
         * maximise or close, so it offers the one "Appearance" door instead — the Appearance
         * editor on the terminal's card, as every place on the wall opens it on its own object —
         * with minimal mode, the tiling switch, settings and help. In a split it is the three things a pane can do to itself
         * and nothing else ({@link #splitTabActions}); the editors are reached from a lone pane's
         * corner, the other places and the terminal long-press menu, not from here.
         */
        private void applyControlActions() {
            List<PaneControlsView.Action> actions = new ArrayList<>(5);
            android.content.Context context = mHostView.getContext();
            if (isLonePane()) {
                actions.add(PaneControlsView.Action.glyph(ACTION_APPEARANCE,
                    CornerTabGlyphs.APPEARANCE,
                    context.getString(R.string.pane_controls_wallpaper_style)));
                actions.add(PaneControlsView.Action.drawn(ACTION_MINIMAL, mMinimalMark,
                    PaneControlsView.TINT_PRIMARY, () -> context.getString(
                        mHost.isMinimalMode() ? R.string.pane_controls_leave_minimal_mode
                            : R.string.pane_controls_enter_minimal_mode)));
                actions.add(PaneControlsView.Action.drawn(ACTION_AUTO_TILING,
                    this::drawAutoTilingMark, PaneControlsView.TINT_PRIMARY,
                    () -> context.getString(isAutoTilingActive()
                        ? R.string.pane_controls_turn_off_auto_tiling
                        : R.string.pane_controls_turn_on_auto_tiling)));
                // The launcher's settings, one tap from the tab on every place, as the display's
                // tab already offers them.
                actions.add(PaneControlsView.Action.glyph(ACTION_SETTINGS,
                    CornerTabGlyphs.SETTINGS,
                    context.getString(R.string.pane_controls_open_settings)));
                actions.add(PaneControlsView.Action.label(ACTION_HELP,
                    CornerTabGlyphs.help(getContext()),
                    context.getString(R.string.pane_controls_help)));
                actions.add(moreAction(context));
            } else {
                Leaf held = mControlLeaf;
                boolean linux = held != null && held.isLinux();
                boolean scales = linux && mLinuxPanes != null
                    && mLinuxPanes.scales(held.linuxWindowId);
                boolean desktop = linux && mLinuxPanes != null
                    && mLinuxPanes.isDesktop(held.linuxWindowId);
                for (int id : splitTabActions(mMaximizedLeaf != null,
                    getLayoutDirection() == LAYOUT_DIRECTION_RTL, linux, scales)) {
                    if (id == ACTION_MINIMISE) {
                        actions.add(PaneControlsView.Action.drawn(ACTION_MINIMISE,
                            this::drawMinimiseMark, PaneControlsView.TINT_PRIMARY,
                            context.getString(R.string.linux_window_minimise)));
                    } else if (id == ACTION_SCALE) {
                        actions.add(PaneControlsView.Action.drawn(ACTION_SCALE,
                            this::drawScaleMark, PaneControlsView.TINT_PRIMARY,
                            context.getString(R.string.linux_window_scale)));
                    } else if (id == ACTION_CLOSE) {
                        actions.add(PaneControlsView.Action.drawn(ACTION_CLOSE,
                            this::drawCloseMark, PaneControlsView.TINT_ERROR,
                            context.getString(R.string.pane_corner_tab_close_description)));
                    } else if (id == ACTION_MOVE_PANE) {
                        actions.add(PaneControlsView.Action.drawn(ACTION_MOVE_PANE,
                            this::drawMoveMark, PaneControlsView.TINT_TERTIARY,
                            context.getString(R.string.pane_corner_tab_move_description)));
                    } else if (id == ACTION_MAXIMIZE) {
                        actions.add(PaneControlsView.Action.drawn(ACTION_MAXIMIZE,
                            this::drawMaximizeMark, PaneControlsView.TINT_PRIMARY,
                            () -> context.getString(desktop ? R.string.linux_window_full_screen
                                : mMaximizedLeaf != null ? R.string.pane_controls_restore_pane
                                : R.string.pane_corner_tab_maximise_description)));
                    }
                }
            }
            mControls.setActions(actions);
        }

        private PaneControlsView.Action moreAction(@NonNull android.content.Context context) {
            return PaneControlsView.Action.drawn(ACTION_MORE, this::drawMoreMark,
                PaneControlsView.TINT_PRIMARY, context.getString(R.string.pane_controls_more));
        }

        /** Three dots, in the tab's tint. */
        private void drawMoreMark(@NonNull Canvas canvas, @NonNull RectF button,
                                  @NonNull Paint paint, float density) {
            if (mMoreIcon == null) {
                Drawable icon = ContextCompat.getDrawable(getContext(), R.drawable.ic_pane_more);
                if (icon == null) return;
                mMoreIcon = icon.mutate();
            }
            int half = Math.round(dp(8));
            int cx = Math.round(button.centerX());
            int cy = Math.round(button.centerY());
            mMoreIcon.setBounds(cx - half, cy - half, cx + half, cy + half);
            mMoreIcon.setTint(paint.getColor());
            mMoreIcon.draw(canvas);
        }
        @Nullable private Drawable mMoreIcon;

        /** The minimal-mode glyph: out to minimal, or back in once the place is minimal. */
        private final PaneControlsView.Mark mMinimalMark =
            com.termux.app.chrome.MinimalModeGlyph.mark(getContext(), () -> mHost.isMinimalMode());

        /** The tiling icon, crossed out while the window is laid out by hand, in the tab's tint. */
        private void drawAutoTilingMark(@NonNull Canvas canvas, @NonNull RectF button,
                                        @NonNull Paint paint, float density) {
            boolean on = isAutoTilingActive();
            Drawable icon = on ? mAutoTilingOnIcon : mAutoTilingOffIcon;
            if (icon == null) {
                icon = ContextCompat.getDrawable(getContext(),
                    on ? R.drawable.ic_pane_auto_tiling_on : R.drawable.ic_pane_auto_tiling_off);
                if (icon == null) return;
                icon = icon.mutate();
                if (on) mAutoTilingOnIcon = icon;
                else mAutoTilingOffIcon = icon;
            }
            int half = Math.round(dp(8));
            int cx = Math.round(button.centerX());
            int cy = Math.round(button.centerY());
            icon.setBounds(cx - half, cy - half, cx + half, cy + half);
            icon.setTint(paint.getColor());
            icon.draw(canvas);
        }
        @Nullable private Drawable mAutoTilingOnIcon;
        @Nullable private Drawable mAutoTilingOffIcon;

        /** The grip: two rules, the handle a pane is dragged onto another by. */
        private void drawMoveMark(@NonNull Canvas canvas, @NonNull RectF button,
                                  @NonNull Paint paint, float density) {
            float cx = button.centerX();
            float cy = button.centerY();
            canvas.drawLine(cx - dp(4), cy - dp(2.5f), cx + dp(4), cy - dp(2.5f), paint);
            canvas.drawLine(cx - dp(4), cy + dp(2.5f), cx + dp(4), cy + dp(2.5f), paint);
        }

        /** The box, with the two arrows folding it back in once the pane is maximised. */
        private void drawMaximizeMark(@NonNull Canvas canvas, @NonNull RectF button,
                                      @NonNull Paint paint, float density) {
            float cx = button.centerX();
            float cy = button.centerY();
            float inset = mMaximizedLeaf == null ? dp(4) : dp(3.5f);
            canvas.drawRect(cx - inset, cy - inset, cx + inset, cy + inset, paint);
            if (mMaximizedLeaf != null) {
                canvas.drawLine(cx - dp(5), cy + dp(2), cx - dp(2), cy + dp(5), paint);
                canvas.drawLine(cx + dp(5), cy - dp(2), cx + dp(2), cy - dp(5), paint);
            }
        }

        /** The rule along the bottom: the window goes down to its chip. */
        private void drawMinimiseMark(@NonNull Canvas canvas, @NonNull RectF button,
                                      @NonNull Paint paint, float density) {
            float cx = button.centerX();
            float cy = button.centerY();
            canvas.drawLine(cx - dp(4), cy + dp(3), cx + dp(4), cy + dp(3), paint);
        }

        /** The scale glyph, in the tab's tint. */
        private void drawScaleMark(@NonNull Canvas canvas, @NonNull RectF button,
                                   @NonNull Paint paint, float density) {
            if (mScaleIcon == null) {
                Drawable icon = ContextCompat.getDrawable(getContext(), R.drawable.ic_rl_zoom_in);
                if (icon == null) return;
                mScaleIcon = icon.mutate();
            }
            int half = Math.round(dp(8));
            int cx = Math.round(button.centerX());
            int cy = Math.round(button.centerY());
            mScaleIcon.setBounds(cx - half, cy - half, cx + half, cy + half);
            mScaleIcon.setTint(paint.getColor());
            mScaleIcon.draw(canvas);
        }
        @Nullable private Drawable mScaleIcon;

        private void drawCloseMark(@NonNull Canvas canvas, @NonNull RectF button,
                                   @NonNull Paint paint, float density) {
            float cx = button.centerX();
            float cy = button.centerY();
            canvas.drawLine(cx - dp(4), cy - dp(4), cx + dp(4), cy + dp(4), paint);
            canvas.drawLine(cx + dp(4), cy - dp(4), cx - dp(4), cy + dp(4), paint);
        }

        void onTreeRendered() {
            resetTouchState();
            // What the tab carries follows the tree: a pane that has just been split has a
            // neighbour to move onto, and a maximized one has none.
            applyControlActions();
            if (isMaximized()) {
                mControlLeaf = mMaximizedLeaf;
                // A dismiss still in flight would fade the tab off a pane that has just been
                // maximized, so this is the state asserted rather than animated towards.
                mControls.showNow(mControls.corner());
            } else if (mControlLeaf != null
                && (mActiveWindow == null || findLeafIn(mActiveWindow.root,
                    mControlLeaf.session) == null
                    || paneRect(mControlLeaf, mHitPaneRect) == null)) {
                // Gone from the tree, or still in it but off the host — the sibling a maximised
                // render put away: a tab on a pane that is not on screen is no tab.
                mControlLeaf = null;
                mControls.dismissNow();
            }
            invalidate();
        }

        @Override
        public boolean onTouchEvent(MotionEvent event) {
            float x = event.getX();
            float y = event.getY();
            switch (event.getActionMasked()) {
                case MotionEvent.ACTION_DOWN:
                    mDownX = mHandleX = x;
                    mDownY = mHandleY = y;
                    mTouchMoved = false;
                    mPressedControlAction = controlActionAt(x, y);
                    if (mPressedControlAction != ACTION_NONE) {
                        if (mPressedControlAction == ACTION_MOVE_PANE) {
                            mMovingLeaf = mControlLeaf;
                            mMoveTarget = mControlLeaf;
                        }
                        getParent().requestDisallowInterceptTouchEvent(true);
                        invalidate();
                        return true;
                    }

                    if (mControls.isControlsShown() && !isMaximized()) dismissControls();
                    // The gap between two panes is the divider's: a finger down in it drags the
                    // split at once, with no hold. Over a pane's content it reaches only as far as
                    // its least touch strip, centred on the seam.
                    List<SplitDividerHit.Gap> gaps = dividerGapsAt(x, y);
                    if (!gaps.isEmpty()) {
                        mGapGesture = true;
                        mGapCandidates = gaps;
                        getParent().requestDisallowInterceptTouchEvent(true);
                        return true;
                    }
                    // A pane is taken hold of by its corners, never by an edge: the edges are the
                    // terminal's own, down to the last column. Ownership is resolved from the
                    // corner the finger is actually in, which matters for the original pane —
                    // the empty pixels in a shared divider otherwise tend to resolve to the
                    // neighbour created after it.
                    mPressedCorner = findTouchedCorner(x, y);
                    if (mPressedCorner == CornerZones.NONE) return false;
                    // The corner claims nothing yet. Until the hold fires the program under the
                    // square gets every event, so a tap on tmux's clock or vim's ruler reaches
                    // the thing that drew it.
                    mHold.down(x, y, ViewConfiguration.get(getContext()).getScaledTouchSlop(),
                        dp(3));
                    // Armed before the terminal sees anything: the pane focuses itself off the
                    // forwarded down, and whatever that stirs up must not find half a gesture.
                    aimForwardingAtTerminal();
                    mHoldHandler.postDelayed(mHoldElapsed, HoldTiming.holdTimeoutMs());
                    getParent().requestDisallowInterceptTouchEvent(true);
                    forwardToTerminal(event);
                    return true;

                case MotionEvent.ACTION_MOVE:
                    if (mMovingLeaf != null) {
                        mHandleX = x;
                        mHandleY = y;
                        mMoveTarget = leafAtOrNearest(x, y);
                        mTouchMoved = true;
                        invalidate();
                        return true;
                    }
                    if (mPressedControlAction != ACTION_NONE) {
                        mTouchMoved |= distance(x, y, mDownX, mDownY) > dp(8);
                        return true;
                    }
                    if (mGapGesture && !mDraggingDivider) {
                        // A tap on the gap is not a drag: the seam is taken once the finger has
                        // travelled the touch slop, and the drag counts from where it is then.
                        if (distance(x, y, mDownX, mDownY)
                            <= ViewConfiguration.get(getContext()).getScaledTouchSlop()) {
                            return true;
                        }
                        beginDividerDrag(SplitDividerHit.pick(mGapCandidates,
                            x - mDownX, y - mDownY));
                        mDownX = x;
                        mDownY = y;
                        if (mDraggingDivider) {
                            mDividerDrag.start(this, x, y, dividerReadoutPane(true),
                                dividerReadoutPane(false), true, null, this::settleDividerAtPause);
                        }
                        mHandleX = x;
                        mHandleY = y;
                        mTouchMoved = true;
                        invalidate();
                        return true;
                    }
                    if (mDraggingDivider) {
                        mHandleX = x;
                        mHandleY = y;
                        mTouchMoved |= distance(x, y, mDownX, mDownY) > dp(3);
                        // Held while the finger travels, resized when it pauses (ADR 0019).
                        mDividerDrag.move(x, y);
                        applySplitDrag(mXSplit, x - mDownX, mXWeightA, mXWeightB);
                        applySplitDrag(mYSplit, y - mDownY, mYWeightA, mYWeightB);
                        invalidate();
                        return true;
                    }
                    if (mHold.isTracking()) {
                        CornerHold.Move moved = mHold.move(x, y);
                        if (moved == CornerHold.Move.ABANDONED) releaseHoldToTerminal();
                        if (mHold.forwardsToTerminal()) {
                            forwardToTerminal(event);
                            return true;
                        }
                        mHandleX = x;
                        mHandleY = y;
                        mTouchMoved |= moved == CornerHold.Move.COMMITTED
                            || moved == CornerHold.Move.DRAGGING;
                        invalidate();
                        return true;
                    }
                    return false;

                case MotionEvent.ACTION_UP:
                    if (mMovingLeaf != null) {
                        Leaf source = mMovingLeaf;
                        Leaf target = mMoveTarget;
                        resetTouchState();
                        if (source != null && target != null && source != target) {
                            RectF targetRect = isDwindleManaged(mActiveWindow)
                                ? paneRect(target) : null;
                            if (targetRect != null
                                && retileDroppedPane(source, target, targetRect, x, y)) {
                                mControlLeaf = source;
                                render();
                                showControls(source, x, y);
                                activePaneChanged();
                                mHost.onTreesChanged();
                            } else {
                                swapPanePositions(source, target, x, y);
                            }
                        } else {
                            showControls(source, x, y);
                        }
                        return true;
                    }
                    if (mPressedControlAction != ACTION_NONE) {
                        int action = mPressedControlAction;
                        boolean activate = !mTouchMoved && controlActionAt(x, y) == action;
                        resetTouchState();
                        if (activate) {
                            // The same tick the Widgets and Display tabs give their buttons.
                            Haptics.tick(this, HapticFeedbackConstants.CONTEXT_CLICK);
                            mControls.activate(action);
                        }
                        return true;
                    }
                    if (mGapGesture) {
                        boolean resized = mDraggingDivider;
                        if (resized) {
                            Split first = mXSplit;
                            Split second = mYSplit;
                            android.os.Trace.beginSection("Pane.lift.snap");
                            snapSplitToCellGrid(first);
                            snapSplitToCellGrid(second);
                            android.os.Trace.endSection();
                            android.os.Trace.beginSection("Pane.lift.learnShare");
                            Leaf focused = mActiveWindow == null ? null : mActiveWindow.active;
                            Window window = windowOf(focused == null ? null : focused.session);
                            learnFocusShare(window, first, focused);
                            learnFocusShare(window, second, focused);
                            android.os.Trace.endSection();
                            android.os.Trace.beginSection("Pane.lift.release");
                            releaseDividerHold();
                            android.os.Trace.endSection();
                            android.os.Trace.beginSection("Pane.lift.haptic");
                            Haptics.tick(this, HapticFeedbackConstants.CONTEXT_CLICK);
                            android.os.Trace.endSection();
                        }
                        resetTouchState();
                        invalidate();
                        if (resized) {
                            android.os.Trace.beginSection("Pane.lift.treesChanged");
                            mHost.onTreeGeometryChanged();
                            android.os.Trace.endSection();
                        }
                        return true;
                    }
                    if (mHold.isTracking()) {
                        CornerHold.Lift lift = mHold.lift();
                        if (lift == CornerHold.Lift.NOTHING) {
                            // The program kept this one. Let it finish its own gesture.
                            forwardToTerminal(event);
                            resetTouchState();
                            return true;
                        }
                        Leaf leaf = mCornerTapLeaf;
                        // Read before the reset clears it: the tab comes out of the corner the
                        // finger actually asked at.
                        int corner = mPressedCorner;
                        resetTouchState();
                        if (corner == CornerZones.NONE && leaf != null) {
                            RectF touched = paneRect(leaf, mHitPaneRect);
                            if (touched != null) corner = cornerNearestPoint(touched, x, y);
                        }
                        showControls(leaf, corner);
                        return true;
                    }
                    return false;

                case MotionEvent.ACTION_POINTER_DOWN:
                    // Two fingers on a terminal are a scroll or a pinch, never a hold: the corner
                    // lets go and the program gets both of them.
                    if (mHold.secondFinger()) releaseHoldToTerminal();
                    if (mHold.forwardsToTerminal()) forwardToTerminal(event);
                    return mHold.isTracking() || mGapGesture;

                case MotionEvent.ACTION_POINTER_UP:
                    if (mHold.forwardsToTerminal()) forwardToTerminal(event);
                    return mHold.isTracking() || mGapGesture;

                case MotionEvent.ACTION_CANCEL:
                    if (mHold.forwardsToTerminal()) forwardToTerminal(event);
                    if (mDraggingDivider) releaseDividerHold();
                    resetTouchState();
                    invalidate();
                    return true;
                default:
                    return false;
            }
        }

        /** One button run, told to us by the tab the way every page on the wall is told. */
        private void runControlAction(int action) {
            Leaf leaf = mControlLeaf;
            if (leaf == null) return;
            if (action == ACTION_HELP) {
                // Help first, the tab second: help reads the ? to hang its own buttons beside it,
                // and dismisses every tab on the wall on its way up.
                mHost.showHelpOverlay();
                dismissControlsForHelp();
            } else if (action == ACTION_MAXIMIZE && leaf.isLinux() && mLinuxPanes != null
                && mLinuxPanes.isDesktop(leaf.linuxWindowId)) {
                dismissControls();
                mLinuxPanes.fullScreen(leaf.linuxWindowId);
            } else if (action == ACTION_MAXIMIZE) {
                mMaximizedLeaf = mMaximizedLeaf == null ? leaf : null;
                mActiveWindow.active = leaf;
                render();
                activePaneChanged();
            } else if (action == ACTION_CLOSE) {
                dismissControls();
                if (leaf.isLinux()) {
                    if (mLinuxPanes != null) mLinuxPanes.close(leaf.linuxWindowId);
                } else {
                    TerminalSession closing = leaf.session;
                    mHost.confirmClosePane(closing, closing::finishIfRunning);
                }
            } else if (action == ACTION_MINIMISE) {
                dismissControls();
                if (leaf.isLinux() && mLinuxPanes != null) mLinuxPanes.minimise(leaf.linuxWindowId);
            } else if (action == ACTION_SCALE) {
                dismissControls();
                if (leaf.isLinux() && mLinuxPanes != null) mLinuxPanes.showScale(leaf.linuxWindowId);
            } else if (action == ACTION_MINIMAL) {
                // The whole place re-lays out around the pane, so the tab goes first; opened again
                // it shows the glyph for the way back.
                dismissControls();
                mHost.toggleMinimalMode();
            } else if (action == ACTION_AUTO_TILING) {
                // The tab stays up, so the icon flipping is the answer, and a second tap undoes it.
                toggleAutoTiling();
            } else if (action == ACTION_SETTINGS) {
                dismissControls();
                mHost.openSettings();
            } else if (action == ACTION_APPEARANCE) {
                dismissControls();
                mHost.openSurfaceEditor();
            } else if (action == ACTION_MORE) {
                // The sheet acts on the active pane's session, so make it the corner's pane first.
                focusLeaf(leaf);
                dismissControls();
                mHost.showMoreSheet();
            }
        }

        private void swapPanePositions(@NonNull Leaf source, @NonNull Leaf target,
                                       float dropX, float dropY) {
            mControlLeaf = target;
            swapSessions(source, target);
            showControls(target, dropX, dropY);
            activePaneChanged();
            mHost.onTreesChanged();
        }

        private void focusLeaf(@Nullable Leaf leaf) {
            if (leaf == null || mActiveWindow == null || mActiveWindow.active == leaf) return;
            mActiveWindow.active = leaf;
            updateActiveBorders();
            applyFocusGrowth(true);
            focusActiveView();
            activePaneChanged();
        }

        /**
         * The hold time passed with the finger still where it landed. The corner takes the gesture
         * from here: the program is told its touch is over, the hand is told the hold was heard,
         * and the rest of the stream stays in this overlay. What follows is the pane's tab: a
         * hold never resizes a split.
         */
        private void onHoldElapsed() {
            if (!mHold.holdElapsed()) return;
            cancelTerminalGesture();
            Haptics.tick(this, HapticFeedbackConstants.LONG_PRESS);
            focusLeaf(mCornerTapLeaf);
            // The hold shows the tab and nothing else: a split is resized by its divider.
            mCornerPressed = true;
            invalidate();
        }

        /** The terminal behind the corner square the finger landed in, if it has one. */
        @Nullable
        private TerminalView cornerTerminalView() {
            return mCornerTapLeaf == null ? null : mPaneViews.get(mCornerTapLeaf.session);
        }

        /**
         * Point the forwarding at the touched pane. The view is told the finger is exempt as it is
         * aimed, so it never starts a hold of its own for a touch this corner may take at
         * {@link HoldTiming#holdTimeoutMs()}.
         */
        private void aimForwardingAtTerminal() {
            mForwardTarget = cornerTerminalView();
            if (mForwardTarget != null) mForwardTarget.setHoldExempt(true);
        }

        /**
         * A copy of one event in the terminal's own coordinates. Both views are read off the
         * screen rather than off the layout, so a pane the motion overlay has moved out from under
         * its frame still gets the touch where the finger actually is.
         */
        private void forwardToTerminal(@NonNull MotionEvent event) {
            TerminalView view = mForwardTarget;
            if (view == null) return;
            int[] overlay = location(this);
            int[] target = location(view);
            MotionEvent copy = MotionEvent.obtainNoHistory(event);
            copy.offsetLocation(overlay[0] - target[0], overlay[1] - target[1]);
            view.dispatchTouchEvent(copy);
            copy.recycle();
        }

        /**
         * Tell the terminal the touch it has been tracking is over. A cancel is the one ending
         * that leaves nothing behind — no click, no selection, no reported button — which is what
         * a finger that turned out to be a corner hold owes the program.
         */
        private void cancelTerminalGesture() {
            TerminalView view = mForwardTarget;
            if (view == null) return;
            long now = SystemClock.uptimeMillis();
            MotionEvent cancel =
                MotionEvent.obtain(now, now, MotionEvent.ACTION_CANCEL, 0f, 0f, 0);
            view.dispatchTouchEvent(cancel);
            cancel.recycle();
            endForwardingToTerminal();
        }

        /**
         * The finger travelled, or a second one landed, before the hold could fire. The gesture is
         * the program's: keep handing it every event — it has had them all along — and let its own
         * holds run again.
         */
        private void releaseHoldToTerminal() {
            mHoldHandler.removeCallbacks(mHoldElapsed);
            if (mForwardTarget != null) mForwardTarget.setHoldExempt(false);
        }

        private void endForwardingToTerminal() {
            if (mForwardTarget == null) return;
            mForwardTarget.setHoldExempt(false);
            mForwardTarget = null;
        }

        /**
         * The splits whose gap holds a point, in host coordinates. A gap is the divider view's own
         * frame: the whole shared edge, as thick as the gutter between the two panes (0 when they
         * touch); {@link SplitDividerHit} gives it its minimum touch strip.
         */
        @NonNull
        private List<SplitDividerHit.Gap> dividerGapsAt(float x, float y) {
            List<SplitDividerHit.Gap> gaps = new ArrayList<>(mSplitLayouts.size());
            RectF at = mHitDividerRect;
            for (Map.Entry<Split, LinearLayout> entry : mSplitLayouts.entrySet()) {
                LinearLayout layout = entry.getValue();
                if (layout.getChildCount() < 3) continue;
                View divider = layout.getChildAt(1);
                boolean dragsX = entry.getKey().orientation == LinearLayout.HORIZONTAL;
                // A gap of 0 is a divider with no thickness, but it still runs the seam's length.
                if (!isOnHost(divider)
                    || (dragsX ? divider.getHeight() : divider.getWidth()) <= 0) {
                    continue;
                }
                laidOutRect(divider, at);
                gaps.add(new SplitDividerHit.Gap(entry.getKey(), dragsX,
                    at.left, at.top, at.right, at.bottom));
            }
            if (gaps.isEmpty() || mActiveWindow == null) return gaps;
            List<SplitDividerHit.Pane> panes = new ArrayList<>();
            for (Leaf leaf : leavesOf(mActiveWindow.root)) {
                RectF rect = paneRect(leaf, mHitPaneRect);
                if (rect != null) {
                    panes.add(new SplitDividerHit.Pane(rect.left, rect.top, rect.right, rect.bottom));
                }
            }
            return SplitDividerHit.gapsAt(gaps, panes, x, y, dp(SplitDividerHit.MIN_TOUCH_DP));
        }

        /** The drag starts on the split whose gap the finger took, from the weights it has now. */
        private void beginDividerDrag(@Nullable SplitDividerHit.Gap gap) {
            if (gap == null || !(gap.token instanceof Split)) return;
            Split split = (Split) gap.token;
            // Settle the focus growth first: left running, it would keep rewriting the very
            // weights the drag starts from.
            if (mFocusGrowAnimator != null) mFocusGrowAnimator.end();
            mXSplit = gap.dragsX ? split : null;
            mYSplit = gap.dragsX ? null : split;
            mXWeightA = split.weightA;
            mXWeightB = split.weightB;
            mYWeightA = split.weightA;
            mYWeightB = split.weightB;
            mDraggingDivider = true;
            releaseDividerHold();
        }

        private void releaseDividerHold() {
            mDividerDrag.end();
        }

        /**
         * The pane the read-out names on one side of the divider being dragged: the side's pane
         * nearest the divider in layout order (the last of the top/left side, the first of the
         * bottom/right one).
         */
        @Nullable
        private TerminalView dividerReadoutPane(boolean firstSide) {
            Split split = mXSplit != null ? mXSplit : mYSplit;
            if (split == null) return null;
            List<Leaf> leaves = leavesOf(firstSide ? split.a : split.b);
            if (leaves.isEmpty()) return null;
            Leaf leaf = firstSide ? leaves.get(leaves.size() - 1) : leaves.get(0);
            return leaf.session == null ? null : mPaneViews.get(leaf.session);
        }

        private void applySplitDrag(@Nullable Split split, float delta,
                                    float startA, float startB) {
            if (split == null) return;
            LinearLayout layout = mSplitLayouts.get(split);
            if (layout == null || layout.getChildCount() < 3) return;
            View divider = layout.getChildAt(1);
            float available = split.orientation == LinearLayout.HORIZONTAL
                ? layout.getWidth() - divider.getWidth()
                : layout.getHeight() - divider.getHeight();
            if (available <= 0f) return;
            float total = startA + startB;
            float startPixels = available * startA / total;
            float candidate = total * (startPixels + delta) / available;
            split.weightA = clampFirstWeight(total, candidate);
            split.weightB = total - split.weightA;
            applyWeightsToRenderedLayout(split);
        }

        /**
         * The finger paused mid-drag: the split settles on the cell grid under it, in the same
         * pass as the held panes' resize, and the drag carries on from the settled weights and
         * the finger's place, so the next move neither jumps nor re-adds the snap.
         */
        private void settleDividerAtPause() {
            if (!mDraggingDivider) return;
            snapSplitToCellGrid(mXSplit);
            snapSplitToCellGrid(mYSplit);
            if (mXSplit != null) {
                mXWeightA = mXSplit.weightA;
                mXWeightB = mXSplit.weightB;
            }
            if (mYSplit != null) {
                mYWeightA = mYSplit.weightA;
                mYWeightB = mYSplit.weightB;
            }
            mDownX = mHandleX;
            mDownY = mHandleY;
        }

        private void snapSplitToCellGrid(@Nullable Split split) {
            if (split == null) return;
            LinearLayout layout = mSplitLayouts.get(split);
            if (layout == null || layout.getChildCount() < 3) return;
            View divider = layout.getChildAt(1);
            float available = split.orientation == LinearLayout.HORIZONTAL
                ? layout.getWidth() - divider.getWidth()
                : layout.getHeight() - divider.getHeight();
            TerminalView reference = getActivePaneView();
            if (reference == null || available <= 0f) return;
            float cell = split.orientation == LinearLayout.HORIZONTAL
                ? reference.getTerminalCellWidthPixels()
                : reference.getTerminalCellHeightPixels();
            float total = split.weightA + split.weightB;
            split.weightA = snapFirstWeightToCell(total, available, split.weightA, cell);
            split.weightB = total - split.weightA;
            applyWeightsToRenderedLayout(split);
        }

        /**
         * Takes note of the pane whose corner was touched, and returns which corner it was. A
         * point inside a pane wins over an equally-near pane across the divider; for the
         * divider's own empty pixels, the focused pane wins. This makes the first pane of a split
         * as reachable as every pane created after it.
         */
        private int findTouchedCorner(float x, float y) {
            mCornerTapLeaf = null;
            if (mActiveWindow == null) return CornerZones.NONE;
            List<Leaf> leaves = new ArrayList<>();
            List<RectF> panes = new ArrayList<>();
            int activeIndex = -1;
            for (Leaf leaf : leavesOf(mActiveWindow.root)) {
                RectF rect = paneRect(leaf);
                if (rect == null) continue;
                if (mActiveWindow.active == leaf) activeIndex = leaves.size();
                leaves.add(leaf);
                panes.add(rect);
            }
            // A lone pane keeps its tab on every corner. A split's only hold is its bottom-end
            // arc: the corner is held rather than tapped, and a touch that does not rest costs
            // the program nothing.
            if (leavesOf(mActiveWindow.root).size() == 1) {
                CornerZones.Hit hit = CornerZones.pick(panes, activeIndex, x, y,
                    CornerZones.paneSizePx(getResources().getDisplayMetrics().density), dp(6));
                if (hit == null) return CornerZones.NONE;
                mCornerTapLeaf = leaves.get(hit.index);
                return hit.corner;
            }
            boolean rtl = getLayoutDirection() == LAYOUT_DIRECTION_RTL;
            int hit = PaneCornerHold.pick(panes, leavesOf(mActiveWindow.root).size(), activeIndex,
                x, y, getResources().getDisplayMetrics().density, rtl, dp(6));
            if (hit < 0) return CornerZones.NONE;
            mCornerTapLeaf = leaves.get(hit);
            return PaneCornerHold.corner(rtl);
        }

        /**
         * Whether a press at {@code (x, y)} is the overlay's own from the DOWN: a button of the
         * tab that is up, or the gap between two panes. A corner square is not: until its hold
         * fires every event goes to the terminal under it.
         */
        boolean takesPressAt(float x, float y) {
            return controlActionAt(x, y) != ACTION_NONE || !dividerGapsAt(x, y).isEmpty();
        }

        /** The pane of the window in front whose frame holds {@code (x, y)}, or null. */
        @Nullable
        Leaf leafAt(float x, float y) {
            if (mActiveWindow == null) return null;
            for (Leaf leaf : leavesOf(mActiveWindow.root)) {
                RectF rect = paneRect(leaf, mHitPaneRect);
                if (rect != null && rect.contains(x, y)) return leaf;
            }
            return null;
        }

        @Nullable
        private Leaf leafAtOrNearest(float x, float y) {
            if (mActiveWindow == null) return null;
            Leaf best = null;
            float bestDistance = Float.MAX_VALUE;
            for (Leaf leaf : leavesOf(mActiveWindow.root)) {
                RectF rect = paneRect(leaf, mHitPaneRect);
                if (rect == null) continue;
                if (rect.contains(x, y)) return leaf;
                float dx = Math.max(rect.left - x, Math.max(0f, x - rect.right));
                float dy = Math.max(rect.top - y, Math.max(0f, y - rect.bottom));
                float d = dx * dx + dy * dy;
                if (d < bestDistance) {
                    bestDistance = d;
                    best = leaf;
                }
            }
            return best;
        }

        /** Allocating form, for callers that keep several pane rects alive at once. */
        @Nullable
        private RectF paneRect(@NonNull Leaf leaf) {
            return paneRect(leaf, new RectF());
        }

        /**
         * Fills {@code out} with the leaf's frame in host coordinates and returns it, or null when the
         * leaf has no frame on the host. Every per-frame and per-touch caller passes its own scratch:
         * these run inside draw and move handling, where one rect per call is one rect per frame.
         *
         * <p>On the host, not merely parented: a split's sibling keeps its frame inside the split
         * container the maximised render took off the host, and a view off the window answers
         * {@code getLocationOnScreen} with the screen's origin. Read as a frame, that put a pane the
         * size of the sibling at the host's top-left, less the host's own offset — a corner square
         * for the finger to find and a rect for the tab to hang off, both belonging to a pane that
         * is not on screen.
         */
        @Nullable
        private RectF paneRect(@NonNull Leaf leaf, @NonNull RectF out) {
            FrameLayout frame = frameOf(leaf);
            if (frame == null || !isOnHost(frame)) return null;
            return laidOutRect(frame, out);
        }

        /** {@code view}'s laid-out frame in this overlay's space; see {@link #paneRect}. */
        @NonNull
        private RectF laidOutRect(@NonNull View frame, @NonNull RectF out) {
            // Laid-out positions up to the host, not getLocationOnScreen: that maps the corner
            // through the frame's tilt and scale (the glass plank's press, still springing back
            // when the tab comes out) while the size stays unscaled, which hung the tab off a
            // shrunk, shifted pane until the next redraw (by tens of px on a tablet-sized pane).
            // The frame's own translation is kept, so a pane sliding to its new place is followed.
            float left = frame.getLeft() + frame.getTranslationX();
            float top = frame.getTop() + frame.getTranslationY();
            android.view.ViewParent parent = frame.getParent();
            while (parent instanceof View && parent != mHostView) {
                View view = (View) parent;
                left += view.getLeft() - view.getScrollX();
                top += view.getTop() - view.getScrollY();
                parent = view.getParent();
            }
            // In this overlay's space, which (MATCH_PARENT on the host) starts inside the host's
            // padding: the lone bordered pane pads the host for its rounded corners.
            left -= mHostView.getPaddingLeft();
            top -= mHostView.getPaddingTop();
            out.set(left, top, left + frame.getWidth(), top + frame.getHeight());
            return out;
        }

        private int[] location(@NonNull View view) {
            int[] location = new int[2];
            view.getLocationOnScreen(location);
            return location;
        }

        /** Whether the host is an ancestor of {@code view}: a frame laid out on the wall. */
        private boolean isOnHost(@NonNull View view) {
            android.view.ViewParent parent = view.getParent();
            while (parent instanceof View) {
                if (parent == mHostView) return true;
                parent = ((View) parent).getParent();
            }
            return false;
        }

        /**
         * The tab on a pane nobody took by the corner — one dropped somewhere new, or swapped with
         * its neighbour. There is no touched corner to answer, so it comes out of the top corner
         * nearest where the finger let go: the same {@link CornerTabGeometry} rule as every other
         * tab, aimed at the side of the pane the hand is already on.
         */
        private void showControls(@Nullable Leaf leaf, float dropX, float dropY) {
            RectF pane = leaf == null ? null : paneRect(leaf, mHitPaneRect);
            showControls(leaf, dropCorner(pane, dropX, dropY, defaultControlCorner()));
        }

        /** Where a tab nobody aimed goes, the same corner every page on the wall defaults to. */
        private int defaultControlCorner() {
            return CornerZones.corner(true, false,
                getLayoutDirection() == LAYOUT_DIRECTION_RTL);
        }

        /**
         * The tab out of one corner. It comes out of the corner the finger asked at, as the
         * Widgets page and the display window' do, and one already out at another corner starts again from
         * the new one rather than sliding across.
         */
        private void showControls(@Nullable Leaf leaf, int corner) {
            if (leaf == null || !shouldShowInteractionOverlay(
                mActiveWindow == null ? 0 : leavesOf(mActiveWindow.root).size(),
                mMaximizedLeaf != null)) return;
            mControlLeaf = leaf;
            applyControlActions();
            mControls.show(corner == CornerZones.NONE ? defaultControlCorner() : corner);
            mHost.onPaneControlsShown();
        }

        private void dismissControlsForHelp() {
            if (mControls.isControlsShown()) mHost.onPaneControlsDismissed();
            mControlLeaf = null;
            mControls.dismissNow();
            invalidate();
        }

        private void dismissControls() {
            if (isMaximized()) return;
            if (mControls.isControlsShown()) mHost.onPaneControlsDismissed();
            mControls.dismiss();
        }

        private int controlActionAt(float x, float y) {
            if (mControlLeaf == null) return ACTION_NONE;
            return mControls.actionAt(x, y);
        }

        /** The trailing button of the tab that is up — always the ? — in screen coordinates. */
        boolean helpButtonRectOnScreen(@NonNull android.graphics.Rect out) {
            if (mControlLeaf == null || !mControls.actionBounds(ACTION_HELP, mHelpButtonBounds)) {
                return false;
            }
            int[] host = location(mControls);
            out.set(Math.round(mHelpButtonBounds.left) + host[0],
                Math.round(mHelpButtonBounds.top) + host[1],
                Math.round(mHelpButtonBounds.right) + host[0],
                Math.round(mHelpButtonBounds.bottom) + host[1]);
            return !out.isEmpty();
        }
        private final RectF mHelpButtonBounds = new RectF();

        private boolean isLonePane() {
            return TerminalPaneController.isLonePane(
                mActiveWindow == null ? 0 : leavesOf(mActiveWindow.root).size(),
                mMaximizedLeaf != null);
        }

        /** Whether this pane paints a rounded border at all — a split, a maximized pane, a float. */
        private boolean controlPaneRounded() {
            return tiledPaneCount() > 1 || mMaximizedLeaf != null
                || (mActiveWindow != null && mControlLeaf != null
                    && mActiveWindow.floating.contains(mControlLeaf));
        }

        /** The pane's own corner radius under the tab — the one radius every pane wears. */
        private float controlCornerRadiusPx() {
            return paneRadiusPx();
        }

        /** The border the pane paints, which is the line the tab lines up inside. */
        private float controlBorderStrokePx() {
            return paneBorderStrokePx(paneGlassActive(), controlPaneRounded(),
                getResources().getDisplayMetrics().density);
        }

        /**
         * The tint the pane's own slab wears, which the tab fills itself with so it reads as the
         * pane's frame grown rather than a panel laid over it. A pane with no slab answers nothing
         * and the tab keeps the theme's panel colour, which is what holds the buttons off the
         * terminal underneath.
         */

        @Override
        protected void onDraw(Canvas canvas) {
            super.onDraw(canvas);
            if (!mDraggingDivider && !mCornerPressed && mMovingLeaf == null) {
                // Nothing of ours to draw. Resolving theme colours before this check meant an overlay
                // that draws nothing still did two theme lookups on every pass.
                return;
            }
            int primary = MaterialColors.getColor(getContext(),
                com.termux.shared.R.attr.termuxColorPrimary,
                ContextCompat.getColor(getContext(), R.color.termux_primary));
            int tertiary = MaterialColors.getColor(getContext(),
                com.google.android.material.R.attr.colorTertiary, primary);
            if (mDraggingDivider) {
                // The edge being dragged glows on the focused pane instead of drawing a slab down
                // the divider: a resize is a change to *this* pane's edge, and a 3dp accent line
                // over the seam read as a second, thicker border appearing out of nowhere.
                Leaf glowLeaf = mCornerTapLeaf != null ? mCornerTapLeaf
                    : mActiveWindow == null ? null : mActiveWindow.active;
                RectF focused = glowLeaf == null ? null : paneRect(glowLeaf, mDrawPaneRect);
                if (focused != null) {
                    drawEdgeGlow(canvas, focused, primary, edgeBandFor(focused, mXSplit, true));
                    drawEdgeGlow(canvas, focused, primary, edgeBandFor(focused, mYSplit, false));
                }
                mPaint.setStyle(Paint.Style.FILL);
                mPaint.setColor(tertiary);
                mHandleRect.set(mHandleX - dp(5), mHandleY - dp(2),
                    mHandleX + dp(5), mHandleY + dp(2));
                canvas.drawRoundRect(mHandleRect, dp(2), dp(2), mPaint);
                if (mXSplit != null && mYSplit != null) {
                    mHandleRect.set(mHandleX - dp(2), mHandleY - dp(5),
                        mHandleX + dp(2), mHandleY + dp(5));
                    canvas.drawRoundRect(mHandleRect, dp(2), dp(2), mPaint);
                }
            }
            // A held corner draws nothing of its own: the buzz says the hold took, and the tab that
            // follows says which corner. A bracket here outlived the touch and read as a smudge.
            if (mMovingLeaf != null && mMoveTarget != null && mMoveTarget != mMovingLeaf) {
                RectF target = paneRect(mMoveTarget, mDrawPaneRect);
                if (target != null) {
                    if (isDwindleManaged(mActiveWindow)) {
                        // Under dwindle the drop does not swap, it takes half the target: show
                        // which half, so the finger can steer it before letting go.
                        int side = DwindleTilingPolicy.dropSideFor(target, mHandleX, mHandleY);
                        DwindleTilingPolicy.halfFor(target, side, mDrawDropHalfRect);
                        mPaint.setStyle(Paint.Style.FILL);
                        mPaint.setColor(ColorUtils.setAlphaComponent(tertiary, 56));
                        canvas.drawRect(mDrawDropHalfRect, mPaint);
                        mPaint.setStyle(Paint.Style.STROKE);
                        mPaint.setStrokeWidth(dp(3));
                        mPaint.setColor(ColorUtils.setAlphaComponent(tertiary, 220));
                        canvas.drawRect(mDrawDropHalfRect, mPaint);
                    } else {
                        mPaint.setStyle(Paint.Style.STROKE);
                        mPaint.setStrokeWidth(dp(3));
                        mPaint.setColor(ColorUtils.setAlphaComponent(tertiary, 220));
                        canvas.drawRect(target, mPaint);
                    }
                }
            }
        }

        /**
         * The band to clip a glow to so it lands on the one edge of {@code pane} that {@code split}
         * moves, or null when this split does not touch the pane (or is not being dragged).
         *
         * <p>Which side it is comes from the divider's own position: the pane sits on whichever
         * side of the seam is nearer, and that is the edge whose length is about to change.
         */
        @Nullable
        private RectF edgeBandFor(@NonNull RectF pane, @Nullable Split split, boolean vertical) {
            if (split == null) return null;
            LinearLayout layout = mSplitLayouts.get(split);
            if (layout == null || layout.getChildCount() < 3) return null;
            View divider = layout.getChildAt(1);
            int[] host = location(mHostView);
            int[] dividerLocation = location(divider);
            float reach = dp(GLOW_DEPTH_DP) + dp(2);
            if (vertical) {
                float seam = dividerLocation[0] - host[0] + divider.getWidth() / 2f;
                boolean rightEdge = Math.abs(pane.right - seam) <= Math.abs(pane.left - seam);
                float edge = rightEdge ? pane.right : pane.left;
                mGlowClipRect.set(edge - reach, pane.top - reach, edge + reach, pane.bottom + reach);
            } else {
                float seam = dividerLocation[1] - host[1] + divider.getHeight() / 2f;
                boolean bottomEdge = Math.abs(pane.bottom - seam) <= Math.abs(pane.top - seam);
                float edge = bottomEdge ? pane.bottom : pane.top;
                mGlowClipRect.set(pane.left - reach, edge - reach, pane.right + reach, edge + reach);
            }
            return mGlowClipRect;
        }

        /**
         * Lays a glow inside the pane's border: three concentric rounded strokes, widest and
         * faintest first. Stroking the same rounded rect keeps the light on the 6dp corners instead
         * of squaring them off the way an axis-aligned gradient band would, and it costs no
         * shader allocation per frame during a drag.
         *
         * @param clip band to keep the glow inside, for a single edge; null glows the whole border.
         */
        private void drawEdgeGlow(Canvas canvas, @NonNull RectF pane, int color,
                                  @Nullable RectF clip) {
            float depth = dp(GLOW_DEPTH_DP);
            // The glow must trace the ring the pane already draws: drawing it at a radius of its
            // own put a second arc inside every corner — a visible double border for the whole
            // grab and drag.
            float radius = paneRadiusPx();
            int saved = canvas.save();
            // Clip to the pane so the blur falls off inward only: light spilling across the seam
            // would read as the neighbour lighting up too.
            canvas.clipRect(pane);
            if (clip != null) canvas.clipRect(clip);
            mPaint.setStyle(Paint.Style.STROKE);
            // BlurMaskFilter is a no-op on a hardware-accelerated canvas — every View draws on one
            // by default regardless of API level, so gating this on Build.VERSION_CODES.P (as this
            // used to) picked the masked path on every real device and rendered one flat, full-alpha
            // stroke: a hard pink rectangle, not a glow. The ramp below fades through plain alpha,
            // which hardware acceleration does support, so it is the only path that actually glows.
            for (int step = GLOW_RAMP_STEPS; step >= 1; step--) {
                float t = step / (float) GLOW_RAMP_STEPS;
                float width = depth * t;
                float fade = 1f - t;
                mGlowBorderRect.set(pane);
                mGlowBorderRect.inset(width / 2f, width / 2f);
                if (mGlowBorderRect.width() <= 0f || mGlowBorderRect.height() <= 0f) continue;
                mPaint.setStrokeWidth(depth / GLOW_RAMP_STEPS + dp(0.5f));
                mPaint.setColor(ColorUtils.setAlphaComponent(color,
                    Math.round(GLOW_ALPHA * fade * fade)));
                canvas.drawRoundRect(mGlowBorderRect, radius, radius, mPaint);
            }
            // The edge itself stays crisp; without it the glow reads as a smudge rather than a lit
            // border, and the pane's own 1dp focus ring is what the light is supposed to be on.
            mGlowBorderRect.set(pane);
            mGlowBorderRect.inset(dp(0.75f), dp(0.75f));
            mPaint.setStrokeWidth(dp(1.5f));
            mPaint.setColor(ColorUtils.setAlphaComponent(color, 235));
            canvas.drawRoundRect(mGlowBorderRect, radius, radius, mPaint);
            canvas.restoreToCount(saved);
        }

        private void resetTouchState() {
            mHoldHandler.removeCallbacks(mHoldElapsed);
            mHold.reset();
            endForwardingToTerminal();
            mXSplit = null;
            mYSplit = null;
            mCornerTapLeaf = null;
            mPressedCorner = CornerZones.NONE;
            mMovingLeaf = null;
            mMoveTarget = null;
            mDraggingDivider = false;
            mGapGesture = false;
            mGapCandidates = null;
            mCornerPressed = false;
            mTouchMoved = false;
            mPressedControlAction = ACTION_NONE;
        }

        private float distance(float x1, float y1, float x2, float y2) {
            return (float) Math.hypot(x1 - x2, y1 - y2);
        }
    }

    /**
     * Chrome around one floating pane: the {@link FloatTitlebarView titlebar} along its top, which
     * moves it and carries its buttons, and a bottom-trailing corner it is resized from. The
     * pane's slab starts below the titlebar, so the strip never covers the terminal's first row.
     *
     * <p>Move and resize deliberately never start from the terminal content itself — long-press
     * plus drag there is mouse-drag reporting (TerminalView.armTouchMouseDragFromLongPress) and
     * must keep reaching the shell — so only these chrome regions ever intercept.
     */
    private final class FloatingPaneContainer extends FrameLayout
            implements com.termux.app.chrome.LiveBackdrop.Container {

        private static final int DRAG_NONE = 0;
        private static final int DRAG_MOVE = 1;
        private static final int DRAG_RESIZE = 2;

        private final Leaf mLeaf;
        /** The Home float this container draws, or null for a window's floating pane. */
        @Nullable private final Window mHomeFloat;
        /** Whether this is a Home float: its glass goes through the Home page's. */
        final boolean mIsHomeFloat;
        private final FloatTitlebarView mTitlebar;
        private final Paint mChromePaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private int mDragMode = DRAG_NONE;
        /** Minimise's flight is carrying this float into its chip; nothing else moves it meanwhile. */
        boolean mFlying;
        private float mDownRawX;
        private float mDownRawY;
        private boolean mDragMoved;
        @Nullable private RectF mDownFrac;

        FloatingPaneContainer(@NonNull Leaf leaf) {
            this(leaf, null);
        }

        FloatingPaneContainer(@NonNull Leaf leaf, @Nullable Window homeFloat) {
            super(mHostView.getContext());
            mLeaf = leaf;
            mHomeFloat = homeFloat;
            mIsHomeFloat = homeFloat != null;
            mOutlineRadiusPx = mIsHomeFloat ? homeFloatRadiusPx() : paneRadiusPx();
            setElevation(dp(FLOAT_ELEVATION_DP));
            // The container itself stays transparent so the gap between the titlebar and the
            // pane shows what is behind; the surface color lives on a wrapper rather than the
            // shared pane frame, which must stay unstyled for tiled rendering.
            // On the slab's path to the root, so Live blur can record what is beneath the slab.
            FrameLayout content = new com.termux.app.chrome.LiveBackdropFrameLayout(getContext());
            // On glass the float's fill would sit between the frost and the text and flatten the
            // slab back to a panel; the pane's own glass is the float's surface instead.
            mContent = content;
            dressFill(mIsHomeFloat ? homeFloatGlassActive() : paneGlassActive());
            // pane_active_border is a foreground stroke, not a clip — without this the terminal's
            // own rectangular cell-background fill pokes a black triangle past each rounded corner.
            content.setClipToOutline(true);
            content.setOutlineProvider(new ViewOutlineProvider() {
                @Override public void getOutline(View view, Outline outline) {
                    outline.setRoundRect(0, 0, view.getWidth(), view.getHeight(), mOutlineRadiusPx);
                }
            });
            FrameLayout held = leaf.isLinux() ? frameOf(leaf) : paneFrameFor(leaf.session);
            // A Linux window's page may still hang in the split it was carried out of.
            if (held.getParent() instanceof ViewGroup) ((ViewGroup) held.getParent()).removeView(held);
            content.addView(held, new LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
            LayoutParams contentParams = new LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT);
            contentParams.topMargin = titlebarBandPx();
            addView(content, contentParams);
            mTitlebar = new FloatTitlebarView(getContext(), hasMinimiseTarget(leaf),
                new FloatTitlebarView.Listener() {
                    @Override public void onTitlebarAction(int action) {
                        TerminalPaneController.this.onTitlebarAction(mLeaf, action);
                    }

                    @Override public void onHandleMenu() {
                        showHandleMenu(mLeaf, FloatingPaneContainer.this);
                    }
                });
            mTitlebar.setMaximised(FloatTitlebarPolicy.isMaximised(leaf.floatRestoreFrac));
            mTitlebar.dress(mIsHomeFloat ? homeFloatStyle() : mSurfaceStyle,
                mIsHomeFloat ? homeFloatRadiusPx() : paneRadiusPx());
            addView(mTitlebar, new LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                dp(FloatTitlebarPolicy.HEIGHT_DP)));
        }

        @Nullable private FrameLayout mContent;
        private int mFillGlass = -1;
        /** The radius the content's outline cuts at; read live, so a Corners change reshapes an open float. */
        private float mOutlineRadiusPx;

        /** Cuts the content at the float's current radius; touches the outline only on a change. */
        void reshapeContent() {
            float radius = mIsHomeFloat ? homeFloatRadiusPx() : paneRadiusPx();
            if (radius == mOutlineRadiusPx) return;
            mOutlineRadiusPx = radius;
            if (mContent != null) mContent.invalidateOutline();
        }

        /** The float's fill: the panel colour, or none while a glass slab is the surface. Sets only on a change. */
        void dressFill(boolean glass) {
            int now = glass ? 1 : 0;
            if (mContent == null || mFillGlass == now) return;
            mFillGlass = now;
            if (glass) {
                mContent.setBackground(null);
            } else {
                mContent.setBackgroundColor(MaterialColors.getColor(getContext(),
                    com.termux.shared.R.attr.termuxColorSurfacePanel,
                    ContextCompat.getColor(getContext(), R.color.termux_surface_panel)));
            }
        }

        @NonNull FloatTitlebarView titlebar() {
            return mTitlebar;
        }

        private final int[] mSlabAt = new int[2];

        /**
         * Aims the float's one Live picture at its titlebar: the recording reaches up to the
         * strip's top and the strip's glass draws it from where it stands. Compares before it
         * sets, so a layout that moved nothing records nothing.
         */
        void aimLiveGlass(@NonNull PaneGlassBackdropView slab) {
            com.termux.app.chrome.LivePicture picture = slab.livePicture();
            if (picture == null || !FloatLiveGlass.offsetIn(slab, this, mSlabAt)) return;
            int originX = mTitlebar.getLeft() - mSlabAt[0];
            int originY = mTitlebar.getTop() - mSlabAt[1];
            picture.setReachTop(FloatLiveGlass.reachAbove(mSlabAt[1], mTitlebar.getTop()));
            picture.aimAt(originX, originY);
        }

        @Override
        protected void onLayout(boolean changed, int left, int top, int right, int bottom) {
            super.onLayout(changed, left, top, right, bottom);
            PaneGlassBackdropView slab = mPaneGlassViews.get(mLeaf.session);
            if (slab != null) aimLiveGlass(slab);
        }

        @Override
        public void drawChildForBackdrop(@NonNull Canvas canvas, @NonNull View child) {
            drawChild(canvas, child, getDrawingTime());
        }

        /**
         * Whether this float can be seen changed: attached or detached (opened, closed, docked
         * back), shown or hidden (minimised, another Home page, the Home layer away). Its glass
         * keeps its kind; only a slab that left the float gives its picture back.
         */
        @Override
        public void onVisibilityAggregated(boolean isVisible) {
            super.onVisibilityAggregated(isVisible);
            syncFloatLiveGlass(this);
        }

        /** The glass service moved this float's kind: its slab puts up the new one. */
        final Runnable mGlassRedress = () -> syncFloatLiveGlass(this);

        /** The float closed or was docked away: its glass entry, picture and layer go. */
        @Override
        protected void onDetachedFromWindow() {
            super.onDetachedFromWindow();
            PaneGlassBackdropView slab = mPaneGlassViews.get(mLeaf.session);
            if (slab == null) return;
            if (slab.livePicture() != null) slab.setLivePicture(null);
            FloatGlass glass = floatGlassOf(this);
            if (glass != null) glass.drop(slab);
            titlebar().setLiveGlass(null);
        }

        /**
         * The room this float is laid out in, in its parent's pixels: the pane host for a window's
         * floating pane, the float layer between the status bar and the dock for a Home float.
         */
        @NonNull Rect room() {
            if (mHomeFloat != null) return homeFloatRoom();
            return new Rect(0, 0, mHostView.getWidth(), mHostView.getHeight());
        }

        /**
         * The room this float is laid out in now: {@link #room()}, except that the focused Home
         * float reaching below the keyboard's gap takes its shape above the keyboard while it is up
         * ({@link HomeFloatPolicy#keyboardRoom}). Its fractions stay those of the whole room, so
         * the keyboard is no resize and nothing of it is saved.
         */
        @NonNull Rect layoutRoom() {
            Rect room = room();
            if (mHomeFloat == null || mFlying || getVisibility() != View.VISIBLE) return room;
            int keyboardTop = homeKeyboardTopInLayerPx();
            return HomeFloatPolicy.keyboardRoom(room, mLeaf.floatFrac, keyboardTop >= 0,
                isFocusedFloat(), keyboardTop, keyboardGapPx(),
                dp(FLOAT_KEYBOARD_MIN_HEIGHT_DP));
        }

        /** The room {@link #applyFloatBounds} last laid this float out in, when it was not {@link #room()}. */
        @Nullable Rect mLaidOutRoom;

        /** Whether this float holds focus: its window's focused pane, or the focused Home float. */
        boolean isFocusedFloat() {
            if (mHomeFloat != null) return mFocusedHomeFloat == mHomeFloat;
            return mFocusedHomeFloat == null && mActiveWindow != null && mActiveWindow.active == mLeaf;
        }

        /** Maximise was tapped, or a hand move ended the maximised state. */
        void onMaximisedChanged() {
            mTitlebar.setMaximised(FloatTitlebarPolicy.isMaximised(mLeaf.floatRestoreFrac));
        }

        @Override
        public boolean onInterceptTouchEvent(MotionEvent event) {
            if (event.getActionMasked() == MotionEvent.ACTION_DOWN) {
                // Any touch raises and focuses the float, including ones the terminal keeps.
                // Posted because raising reorders the host's children mid-dispatch otherwise.
                // Skipped while already the focused top-most float, so typing taps don't re-run
                // border/focus work on every DOWN.
                if (mHomeFloat != null) {
                    if (mFocusedHomeFloat != mHomeFloat
                        || mHomeFloats.indexOf(mHomeFloat) != mHomeFloats.size() - 1)
                        post(() -> focusHomeFloat(mHomeFloat));
                } else if (mActiveWindow == null || mActiveWindow.active != mLeaf
                    || mActiveWindow.floating.indexOf(mLeaf) != mActiveWindow.floating.size() - 1)
                    post(() -> focusSession(mLeaf.session));
                // A press just under a titlebar button is still the button's (its reach).
                mButtonReach = buttonReachAt(event.getX(), event.getY());
                if (mButtonReach != null) return true;
                // A press on a titlebar button is the button's; the rest of the strip moves.
                mDragMode = dragModeAt(event.getX(), event.getY());
                if (mDragMode != DRAG_NONE) {
                    startDrag(event);
                    return true;
                }
            }
            return false;
        }

        /** The titlebar button a press below the strip went to, for the rest of that press. */
        @Nullable private TouchDelegate mButtonReach;

        /**
         * The button whose reach ({@link FloatTitlebarPolicy#BUTTON_REACH_DP}) holds a press below
         * the strip, as a delegate that hands the press on; null over the strip itself, whose
         * buttons take their own presses, and outside every button's column.
         */
        @Nullable private TouchDelegate buttonReachAt(float x, float y) {
            float stripY = y - mTitlebar.getTop();
            if (stripY < mTitlebar.getHeight()) return null;
            ImageButton button = mTitlebar.buttonFor(
                mTitlebar.actionInReach(x - mTitlebar.getLeft(), stripY));
            if (button == null) return null;
            int left = mTitlebar.getLeft();
            int top = mTitlebar.getTop();
            return new TouchDelegate(new Rect(left + button.getLeft(), top,
                left + button.getRight(), top + dp(FloatTitlebarPolicy.BUTTON_REACH_DP)), button);
        }

        @Override
        public boolean onTouchEvent(MotionEvent event) {
            TouchDelegate reach = mButtonReach;
            if (reach != null) {
                int action = event.getActionMasked();
                if (action == MotionEvent.ACTION_UP || action == MotionEvent.ACTION_CANCEL)
                    mButtonReach = null;
                reach.onTouchEvent(event);
                return true;
            }
            switch (event.getActionMasked()) {
                case MotionEvent.ACTION_DOWN:
                    // Down lands here directly on the gap between strip and pane (no child).
                    if (mDragMode == DRAG_NONE) {
                        mDragMode = dragModeAt(event.getX(), event.getY());
                        if (mDragMode == DRAG_NONE) return false;
                        startDrag(event);
                    }
                    return true;
                case MotionEvent.ACTION_MOVE: {
                    if (mDragMode == DRAG_NONE || mDownFrac == null) return false;
                    Rect room = room();
                    float hostWidth = room.width();
                    float hostHeight = room.height();
                    if (hostWidth <= 0f || hostHeight <= 0f) return true;
                    // Raw coordinates: the container moves under the pointer, so view-local
                    // deltas would feed back into themselves.
                    float dxRaw = event.getRawX() - mDownRawX;
                    float dyRaw = event.getRawY() - mDownRawY;
                    // A slop gate keeps a tap on the strip from nudging the float a few pixels.
                    if (!mDragMoved && Math.hypot(dxRaw, dyRaw) < dp(6)) return true;
                    // Past the slop the press is a drag, never the handle's long press.
                    if (!mDragMoved) removeCallbacks(mHandleLongPress);
                    mDragMoved = true;
                    float dx = dxRaw / hostWidth;
                    float dy = dyRaw / hostHeight;
                    RectF candidate = new RectF(mDownFrac);
                    if (mDragMode == DRAG_MOVE) {
                        candidate.offset(dx, dy);
                    } else {
                        candidate.right += dx;
                        candidate.bottom += dy;
                    }
                    // Held while the corner travels, resized when it pauses (ADR 0019).
                    if (mDragMode == DRAG_RESIZE) {
                        mResizeDrag.move(event.getRawX(), event.getRawY());
                    }
                    mLeaf.floatFrac = mHomeFloat != null
                        ? HomeFloatPolicy.clampInRoom(candidate, hostWidth, hostHeight,
                            dp(FLOAT_MIN_WIDTH_DP), dp(FLOAT_MIN_HEIGHT_DP),
                            mDragMode == DRAG_RESIZE)
                        : clampFloatFractions(candidate, hostWidth, hostHeight,
                            dp(FLOAT_MIN_WIDTH_DP), dp(FLOAT_MIN_HEIGHT_DP),
                            dp(FLOAT_MIN_VISIBLE_DP));
                    // Moved or resized off the full room by hand, the float is no longer
                    // maximised: Maximise starts over from this shape rather than jumping back.
                    if (mLeaf.floatRestoreFrac != null
                        && !FloatTitlebarPolicy.fullRoom().equals(mLeaf.floatFrac)) {
                        mLeaf.floatRestoreFrac = null;
                        onMaximisedChanged();
                    }
                    applyFloatBounds(mLeaf, this);
                    return true;
                }
                case MotionEvent.ACTION_UP:
                case MotionEvent.ACTION_CANCEL:
                    endDrag();
                    return true;
                default:
                    return false;
            }
        }

        private void startDrag(@NonNull MotionEvent event) {
            mDownRawX = event.getRawX();
            mDownRawY = event.getRawY();
            mDragMoved = false;
            // Seed from what is on screen when the float is currently clamped, so a drag that
            // starts while the host is short does not teleport back to the remembered shape. The
            // MOVE branch still writes floatFrac: a deliberate gesture IS new intent.
            RectF seed = mLeaf.appliedFloatFrac != null ? mLeaf.appliedFloatFrac : mLeaf.floatFrac;
            mDownFrac = seed != null ? new RectF(seed) : defaultFloatFrac(0);
            // A float shrunk above the keyboard is laid out in less than its room; the hand
            // shapes it in the room itself, from the shape it shows.
            if (mLaidOutRoom != null) {
                mDownFrac = HomeFloatPolicy.reframe(mDownFrac, mLaidOutRoom, room());
            }
            if (mDragMode == DRAG_RESIZE) {
                mResizeDrag.start(this, mDownRawX, mDownRawY,
                    mLeaf.session == null ? null : mPaneViews.get(mLeaf.session), null, false, mLeaf.session);
            }
            // Held still on the handle, the press opens the handle's menu instead of moving.
            if (mDragMode == DRAG_MOVE) {
                if (mLeaf.session != null) holdPaneVeils(mLeaf.session);
                postDelayed(mHandleLongPress, ViewConfiguration.getLongPressTimeout());
            }
            getParent().requestDisallowInterceptTouchEvent(true);
        }

        /** The handle's long press: the press ends as a drag and the handle's menu opens. */
        private final Runnable mHandleLongPress = this::onHandleLongPress;

        private void onHandleLongPress() {
            if (mDragMode != DRAG_MOVE || mDragMoved) return;
            endDrag();
            Haptics.tick(this, HapticFeedbackConstants.LONG_PRESS);
            showHandleMenu(mLeaf, this);
        }

        private void endDrag() {
            removeCallbacks(mHandleLongPress);
            if (mDragMode == DRAG_RESIZE) mResizeDrag.end();
            releasePaneVeils();
            boolean shaped = mDragMoved;
            mDragMode = DRAG_NONE;
            mDragMoved = false;
            mDownFrac = null;
            // Shaped by hand with the keyboard up, a Home float may now fill its room or no
            // longer: it shrinks or lifts by what it is now.
            if (shaped && mHomeFloat != null) applyHomeFloatLift();
        }

        /** The grid's pause for the resize drag under way: resized at each pause and the lift. */
        private final PausedDragHold mResizeDrag = new PausedDragHold();

        /**
         * Resize from the bottom-trailing corner and move from the titlebar, except where a
         * titlebar button takes the press. Everything below the titlebar is the terminal's.
         */
        private int dragModeAt(float x, float y) {
            float grip = dp(FLOAT_GRIP_DP);
            boolean rtl = getLayoutDirection() == LAYOUT_DIRECTION_RTL;
            if (y >= getHeight() - grip
                && (rtl ? x <= grip : x >= getWidth() - grip)) return DRAG_RESIZE;
            if (y < titlebarBandPx()) {
                return mTitlebar.actionAt(x - mTitlebar.getLeft(), y - mTitlebar.getTop())
                    == FloatTitlebarPolicy.ACTION_NONE ? DRAG_MOVE : DRAG_NONE;
            }
            return DRAG_NONE;
        }

        @Override
        protected void dispatchDraw(Canvas canvas) {
            super.dispatchDraw(canvas);
            int primary = MaterialColors.getColor(getContext(),
                com.termux.shared.R.attr.termuxColorPrimary,
                ContextCompat.getColor(getContext(), R.color.termux_primary));
            boolean active = isFocusedFloat();
            int chromeAlpha = active ? 200 : 90;
            mChromePaint.setStyle(Paint.Style.STROKE);
            mChromePaint.setStrokeWidth(dp(1.5f));
            mChromePaint.setStrokeCap(Paint.Cap.ROUND);
            mChromePaint.setColor(ColorUtils.setAlphaComponent(primary, chromeAlpha));
            float right = getWidth() - dp(4);
            float bottom = getHeight() - dp(4);
            canvas.drawLine(right - dp(10), bottom, right, bottom - dp(10), mChromePaint);
            canvas.drawLine(right - dp(5), bottom, right, bottom - dp(5), mChromePaint);
            mChromePaint.setStrokeCap(Paint.Cap.BUTT);
        }
    }

    /** The band a float's titlebar claims above its pane: the strip and the air under it. */
    private int titlebarBandPx() {
        return dp(FloatTitlebarPolicy.HEIGHT_DP + FloatTitlebarPolicy.GAP_DP);
    }

    // --- Tree helpers ---

    @Nullable private Leaf findLeafIn(@Nullable Node root, TerminalSession session) {
        for (Leaf leaf : leavesOf(root))
            if (leaf.session == session) return leaf;
        return null;
    }

    /** Every leaf of {@code w}: tiled tree leaves in order, then floats in z-order. */
    @NonNull private List<Leaf> allLeavesOf(@NonNull Window w) {
        List<Leaf> out = leavesOf(w.root);
        out.addAll(w.floating);
        return out;
    }

    @Nullable private Leaf findLeafInWindow(@NonNull Window w, TerminalSession session) {
        for (Leaf leaf : allLeavesOf(w))
            if (leaf.session == session) return leaf;
        return null;
    }

    private Leaf firstLeaf(Node node) {
        while (node instanceof Split) node = ((Split) node).a;
        return (Leaf) node;
    }

    private List<Leaf> leavesOf(@Nullable Node node) {
        List<Leaf> out = new ArrayList<>();
        collectLeaves(node, out);
        return out;
    }

    private void collectLeaves(@Nullable Node node, List<Leaf> out) {
        if (node == null) return;
        if (node instanceof Leaf) out.add((Leaf) node);
        else { collectLeaves(((Split) node).a, out); collectLeaves(((Split) node).b, out); }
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
