package com.termux.app.tiling.desktop;

import android.content.Context;
import android.graphics.RectF;
import android.os.Handler;
import android.os.Looper;
import android.view.View;
import android.view.ViewGroup;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.annotation.VisibleForTesting;
import androidx.core.graphics.ColorUtils;
import androidx.core.view.ViewCompat;
import androidx.core.view.WindowInsetsCompat;

import com.termux.R;
import com.termux.app.notice.AppNotice;
import com.termux.app.terminal.TerminalPaneController;
import com.termux.app.terminal.WindowStateMark;
import com.termux.app.tiling.StackAxis;
import com.termux.app.tiling.Bays;
import com.termux.app.tiling.PushPreview;
import com.termux.app.tiling.KeyboardFold;
import com.termux.app.tiling.KeyboardRoom;
import com.termux.app.tiling.FloatGeometry;
import com.termux.app.tiling.LinuxRelaunch;
import com.termux.app.tiling.LinuxWindowReturn;
import com.termux.app.tiling.MaximisedLayout;
import com.termux.app.tiling.ShownLayout;
import com.termux.app.tiling.SavedWorkspace;
import com.termux.app.tiling.HomePlacePolicy;
import com.termux.app.tiling.Place;
import com.termux.app.tiling.ScrollingColumns;
import com.termux.app.tiling.ScrollingLayoutPolicy;
import com.termux.app.tiling.TilingDesktopStore;
import com.termux.app.tiling.TilingHostedIds;
import com.termux.app.tiling.TilingInput;
import com.termux.app.glass.GlassResidency;
import com.termux.app.tiling.TilingLivePolicy;
import com.termux.app.tiling.TilingStack;
import com.termux.app.tiling.TilingWindow;
import com.termux.app.tiling.TilingWorkspace;
import com.termux.app.tiling.TileGroup;
import com.termux.app.tiling.WindowKind;
import com.termux.app.tiling.WindowSpec;
import com.termux.app.tiling.WindowDrop;
import com.termux.app.tiling.LandingPlan;
import com.termux.app.tiling.navigation.NavigationDrop;
import com.termux.app.tiling.navigation.NavigationSettle;
import com.termux.app.wall.BorderDrag;
import com.termux.shared.logger.Logger;
import com.termux.terminal.TerminalColors;
import com.termux.terminal.TerminalSession;
import com.termux.terminal.TextStyle;
import com.termux.view.TerminalView;

import java.io.IOException;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.IdentityHashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.Executor;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * The tiling desktop's tracer (#418, behind the Terl switch): Home, which is v1's Home, then
 * Workspaces of terminal windows below it, each laid out by Auto (ADR 0045: a row of columns, a
 * column one window, two stacked or a tab group). It joins the stack model
 * ({@link TilingStack}), the Scrolling geometry ({@link ScrollingColumns}), the view
 * ({@link TilingDesktopView}) and the activity ({@link Host}).
 *
 * <p>Each shell window's shell is drawn as one of the pane controller's hosted floats, the way a
 * Terminal widget's is ({@link TilingHostedIds} names it), so it types, selects and scrolls as any
 * pane does and takes the keyboard while focused. Only the Workspace in front and its neighbours,
 * and in each only the windows on screen and a screen either side, hold a terminal view
 * ({@link TilingLivePolicy}); the others' shells keep running with no view ("parked"), claimed
 * here so v1's Terminal never adopts them ({@link #claimsShell}).
 *
 * <p>Every other kind is a tile too (#419): a Linux app and the X11 Display open as windows after
 * the focused one, and draw through their kind's {@link TilingWindowContent}, which the activity
 * lends ({@link Host#content}). The Assistant is no window: it is the AI page left of Home 1
 * (ADR 0043). A Linux app outlives the launcher in the Linux windows
 * host; after a restart the host replays what it runs and each app slots back into its saved
 * window ({@link LinuxWindowReturn}); a saved window whose app is no longer running closes (it is
 * not launched again).
 *
 * <p>A window can float (#421): a Float stands above its place's tiles at its own box
 * ({@link FloatGeometry}, saved with the window), a Workspace's on its page and a Home page's in
 * Home's own float layer ({@link Host#homeFloatLayer}). A pinned Float shows on every Workspace
 * (one frame, in the view's pinned layer) and stays live while any Workspace is in front; a press
 * on one owned by another place brings it into the Workspace in front.
 *
 * <p>The saved form ({@link TilingDesktopStore}) is written a second after a change and at once
 * when the launcher pauses; a restart reads it back: a shell still running reattaches by its
 * handle, and one that is gone opens again in its saved directory.
 */
public final class TilingDesktop implements TilingDesktopView.Listener, com.termux.app.tiling.DisplayPlaceEdit {

    /** What the desktop needs from the activity. */
    public interface Host {
        @Nullable TerminalPaneController panes();

        /** Whether shells may be started now: the launcher's start has settled. */
        boolean shellsReady();

        /** The running shell with handle {@code handle}, or null. */
        @Nullable TerminalSession liveShell(@NonNull String handle);

        /** A new shell in {@code cwd} (null: the home directory), or null when none could start. */
        @Nullable TerminalSession createShell(@Nullable String cwd);

        /**
         * A new shell running {@code command} (a program and its arguments) that stays behind as a
         * shell when it ends; null when none could start, and the desktop then opens a plain one.
         */
        @Nullable default TerminalSession createCommandShell(@NonNull java.util.List<String> command,
                                                             @Nullable String cwd, @Nullable String title) {
            return null;
        }

        /**
         * As {@link #createCommandShell(java.util.List, String, String)}; with {@code stayBehind}
         * false the shell ends with its command (a window opened for one program closes with it).
         */
        @Nullable default TerminalSession createCommandShell(@NonNull java.util.List<String> command,
                                                             @Nullable String cwd, @Nullable String title,
                                                             boolean stayBehind) {
            return createCommandShell(command, cwd, title);
        }

        void killShell(@NonNull TerminalSession shell);

        /**
         * Runs {@code close} at once, or after the user agrees when {@code shell} runs a program
         * other than itself (v1's pane close prompt).
         */
        void confirmClose(@NonNull TerminalSession shell, @NonNull Runnable close);

        /** Whether moves between places jump rather than slide. */
        boolean reducedMotion();

        /** What a window of {@code kind} shows, for every kind but a shell; null when this launcher has none. */
        @Nullable TilingWindowContent content(@NonNull WindowKind kind);

        /**
         * Home's own float layer, pinned to Home's pages over their grid, where a Home page's
         * Floats stand (#421); null when there is none.
         */
        @Nullable
        default ViewGroup homeFloatLayer() {
            return null;
        }

        /**
         * Home's pages by their own ids, in order (v1's page ids, as v1's floats keep them); empty
         * when that is not known yet. A Home page's Floats follow its id wherever it moves.
         */
        @NonNull
        default List<Integer> homePageIds() {
            return Collections.emptyList();
        }

        /** The Home page in front (or last in front), counting from 0. */
        default int homePageInFront() {
            return 0;
        }

        /**
         * v1's Home (its pages and whatever stands with them) rides above Workspace 1: it has gone
         * {@code travel} of its own height up (0 at rest, 1 wholly off the screen). A Workspace's
         * air is see-through, so Home must never stand behind it. Called as the stack slides, so
         * only a translation is set, and the visibility once it is away or back.
         */
        default void moveHome(float travel) {}

        /** The Linux side of saved Workspaces (#431); null where Linux apps have no windows here. */
        @Nullable default SavedLinuxApps savedLinuxApps() {
            return null;
        }
    }

    /** Where the windows' state marks (#488) come from; the activity lends one. */
    public interface MarkSource {
        /** {@code shell}'s state mark, as the terminal's signalling holds it. */
        @NonNull WindowStateMark shellMark(@NonNull TerminalSession shell);

        /** Linux host window {@code linuxId}'s state mark: an app asking for the user. */
        @NonNull WindowStateMark linuxMark(long linuxId);

        /**
         * The desktop rendered: the window the user looks at may have changed, and with it what is
         * acknowledged. The source answers with {@link #refreshMarks}, coalesced.
         */
        void marksMayHaveChanged();
    }

    /**
     * Told when the place in front is committed: the stack's own place, not a slide on its way (a
     * drag toward Home that is let go back never reaches here). On every commit, the same place
     * again included.
     */
    public interface CommitListener {
        void frontCommitted(@NonNull Place front);
    }

    /** What saving and loading a saved Workspace's Linux apps needs from the Linux side (#431). */
    public interface SavedLinuxApps {
        /** The catalogue key Linux host window {@code linuxId} was launched from, or null. */
        @Nullable String launchKey(long linuxId);

        /**
         * Launches each app again as a window of its own, finding it in the Linux app catalogue off
         * the main thread; each answer comes back through {@code answer} on the main thread.
         */
        void relaunch(@NonNull List<SavedWorkspace.Relaunch> apps, @NonNull RelaunchAnswer answer);

        /**
         * The catalogue key when Linux host window {@code linuxId} is the window of a relaunch still
         * outstanding (and it now answers it), else null: a window the user opens is never one.
         */
        @Nullable String claimRelaunched(long linuxId);
    }

    /** How a relaunch went (#431), by the desktop's window id. */
    public interface RelaunchAnswer {
        void launched(long windowId, @NonNull String key);

        void notFound(long windowId);
    }

    /**
     * Told after the desktop renders: the place in front, its windows or the focus may have
     * changed. The control bar reads the front through {@link #front} and friends and redraws
     * only when what it shows changed.
     */
    public interface FrontListener {
        void onFrontChanged();
    }

    private static final String LOG_TAG = "TilingDesktop";
    /** A terminal cell when no terminal is shown to measure, in dp (the default font's). */
    private static final float DEFAULT_CELL_WIDTH_DP = 7.2f;
    private static final float DEFAULT_CELL_HEIGHT_DP = 15f;
    /** How long after the last change the saved form is written. */
    static final long SAVE_DEBOUNCE_MS = 1000L;
    /**
     * The longest saved Linux windows wait for the host's replay after the desktop starts: a host
     * that runs but never replays must not leave them as empty frames for good.
     */
    static final long LINUX_REPLAY_BACKSTOP_MS = 5000L;
    /**
     * The longest a loaded saved Workspace's Linux window waits for its app to open again (#431):
     * an app that never shows a window must not leave an empty frame for good.
     */
    static final long LINUX_RELAUNCH_BACKSTOP_MS = 60_000L;
    private static final ExecutorService WRITER = Executors.newSingleThreadExecutor(runnable -> {
        Thread thread = new Thread(runnable, "tiling-desktop-save");
        thread.setDaemon(true);
        return thread;
    });
    /**
     * The saved form as last written in this process: an activity that comes back in the same
     * process reads it rather than the file, which may still be on its way to disk.
     */
    @Nullable private static volatile String sProcessCopy;

    @NonNull private final Host mHost;
    @NonNull private WindowLook.Source mLook = WindowLook.DEFAULT;
    /** {@link WindowLook#fingerprint} of the look the frames wear; null before the first. */
    @Nullable private String mLookWorn;
    @NonNull private final TilingDesktopStore mStore;
    @NonNull private final Executor mWriter;
    @NonNull private final TilingDesktopView mView;
    /** The window pictures (Terl spec B): taken as focus leaves a window, read by the Switcher and Overview. */
    @NonNull private final WindowPictures mPictures;
    /** The window focus was last on, and its place's ordinal, for the picture taken as it leaves. */
    private long mPictureLast = TilingStack.NO_WINDOW;
    private int mPictureLastPlace;
    private boolean mHasHome;
    private final float mDensity;
    @NonNull private TilingStack mStack;
    /** Shell window id to the handle of its shell. */
    @NonNull private final Map<Long, String> mShells = new HashMap<>();
    /** Linux window id to the Linux windows host's id for the window it shows. */
    @NonNull private final Map<Long, Long> mLinux = new HashMap<>();
    /**
     * Linux host window id to the solid colours of the first and last row of what it shows
     * ({@code 0xFFRRGGBB}), as the host last read them; absent for a window with none. Kept here
     * rather than in a frame: a tab that is not shown has no frame yet, and the frame of a shown one
     * is rebuilt.
     */
    @NonNull private final Map<Long, int[]> mLinuxEdges = new HashMap<>();
    /**
     * Saved Linux windows waiting, after a restart, for the host's replay ({@link #linuxReplayEnded}):
     * window id to the host id it showed, or {@link LinuxWindowReturn#NO_LINUX_ID}.
     */
    @NonNull private final Map<Long, Long> mLinuxWaiting = new HashMap<>();
    /** What the host replayed so far, matched when the replay ends. */
    @NonNull private final List<LinuxWindowReturn.Running> mReplayed = new ArrayList<>();
    /** The replay ended (or there was no host to replay): a replayed window is a new one now. */
    private boolean mLinuxSettled;
    /** Loaded saved Workspaces' Linux windows waiting for their apps to open again (#431). */
    @NonNull private final LinuxRelaunch mRelaunch = new LinuxRelaunch();
    /** This desktop started in a new process, not as an activity recreated in the same one. */
    private final boolean mStartedCold;
    /** Start in, which names home for a cold start and the Home button ({@link HomePlacePolicy}). */
    @NonNull private HomePlacePolicy.StartIn mStartIn = HomePlacePolicy.StartIn.HOME;
    /** Windows of the other kinds whose content is in their frame now. */
    @NonNull private final Set<Long> mAttached = new HashSet<>();
    /** The window of another kind holding the keyboard, or {@link TilingStack#NO_WINDOW}. */
    private long mContentFocus = TilingStack.NO_WINDOW;
    /** Each Workspace's bays as last laid out, by the Workspace itself (numbers move; ADR 0048). */
    @NonNull private final Map<TilingWorkspace, Bays.State> mBays = new IdentityHashMap<>();
    /** Where a tile stood when it became a Float, by window; it goes back there when it tiles again. */
    @NonNull private final Map<Long, Bays.Slot> mFloatSlots = new HashMap<>();
    /** The Workspace's bays as an edge drag began; the release pushes from them. */
    @Nullable private Bays.State mGapBase;
    /** The edge the running drag began on, and the drag once its first movement chose its window. */
    @Nullable private Bays.Edge mGapEdge;
    @Nullable private Bays.Drag mGapDrag;
    /**
     * The running gap drag, worked out as it began ({@link GapPreview}): each move shows the frames
     * moved and cut by its travel alone, no state, no allocation, no layout (ADR 0019, round 3);
     * the release makes the change once.
     */
    @Nullable private PushPreview mGapPlan;
    /** The drag's travel so far, as the plan lets the gap follow the finger. */
    private float mGapDelta;
    /** Which gap: the zone it began on. */
    @Nullable private TilingInput.Zone mGapZone;
    /** The Workspace the running gap drag resizes. */
    @Nullable private TilingWorkspace mGapWorkspace;
    @NonNull private final Handler mHandler = new Handler(Looper.getMainLooper());
    @NonNull private final Runnable mSaveNow = this::saveNow;
    @NonNull private final Runnable mReplayBackstop = this::linuxReplayBackstop;
    @NonNull private final RectF mRoom = new RectF();
    private boolean mDestroyed;
    /**
     * The desktop of the activity alive now: a relaunch answered after a recreate reaches the new
     * desktop, which keeps the same windows waiting ({@link TilingDesktopStore.Saved#relaunch}).
     */
    @Nullable private static TilingDesktop sLive;
    /** Relaunch answers for whichever desktop is alive when they come. */
    private static final RelaunchAnswer LIVE_ANSWER = new RelaunchAnswer() {
        @Override public void launched(long windowId, @NonNull String key) {
            TilingDesktop desktop = sLive;
            if (desktop != null) desktop.relaunchLaunched(windowId, key);
        }
        @Override public void notFound(long windowId) {
            TilingDesktop desktop = sLive;
            if (desktop != null) desktop.relaunchNotFound(windowId);
        }
    };
    @Nullable private FrontListener mFrontListener;
    /** The command the next new shell window of the focused window runs, while {@link #newTerminalRunning} opens it. */
    @Nullable private java.util.List<String> mNextCommand;
    @Nullable private String mNextTitle;
    @NonNull private final RectF mFullRoom = new RectF();
    /** Navigation mode is on (#433). */
    private boolean mNavigating;
    /** Navigation mode's centre with its band (live window residency): moves only past 0.75 of a level. */
    private int mNavCentre;
    /** The rings of places and windows and the routes of their glass (live window residency). */
    @NonNull private final WindowResidency mResidency;
    /** Levels a gesture is predicted to land on: warm ahead of it. */
    @NonNull private final Set<Integer> mLandingLevels = new HashSet<>();
    /** The levels the last render held views for. */
    @NonNull private Set<Integer> mHeldLevels = Collections.emptySet();
    /** A render is posted because the warm cap let go of a window this one built. */
    private boolean mRerenderPosted;
    /** A rest render when a warm window's dwell runs out. */
    @NonNull private final Runnable mResidencyRest = this::residencyRest;
    /** What the last render in navigation mode kept live around: the level, and its page's slid scroll (NaN for none). */
    private int mNavRenderedCentre = Integer.MIN_VALUE;
    private float mNavRenderedScroll = Float.NaN;

    /**
     * The desktop as it was left, or a first start: Home (when {@code hasHome}; without Home the
     * stack starts at 1), then Workspace 1 with one terminal. Its view is {@link #view()}, for the
     * activity to place.
     */
    public TilingDesktop(@NonNull Context context, @NonNull Host host, @NonNull TilingDesktopStore store,
                         boolean hasHome) {
        this(context, host, store, hasHome, HomePlacePolicy.StartIn.HOME, WRITER);
    }

    /** As above, a cold start landing where Start in {@code startIn} names home. */
    public TilingDesktop(@NonNull Context context, @NonNull Host host, @NonNull TilingDesktopStore store,
                         boolean hasHome, @Nullable HomePlacePolicy.StartIn startIn) {
        this(context, host, store, hasHome, startIn, WRITER);
    }

    /** {@link #TilingDesktop(Context, Host, TilingDesktopStore, boolean)} writing through {@code writer}. */
    @VisibleForTesting
    TilingDesktop(@NonNull Context context, @NonNull Host host, @NonNull TilingDesktopStore store,
                  boolean hasHome, @NonNull Executor writer) {
        this(context, host, store, hasHome, HomePlacePolicy.StartIn.HOME, writer);
    }

    @VisibleForTesting
    TilingDesktop(@NonNull Context context, @NonNull Host host, @NonNull TilingDesktopStore store,
                  boolean hasHome, @Nullable HomePlacePolicy.StartIn startIn, @NonNull Executor writer) {
        if (startIn != null) mStartIn = startIn;
        mHost = host;
        mWriter = writer;
        mStore = store;
        mHasHome = hasHome;
        mDensity = context.getResources().getDisplayMetrics().density;
        mResidency = new WindowResidency(com.termux.app.chrome.LiveBlurSwitch.residencyTier(context));
        String copy = sProcessCopy;
        mStartedCold = copy == null;
        TilingDesktopStore.Saved saved = copy != null ? TilingDesktopStore.decode(copy) : store.load();
        // Home is one level of the stack; paging among its pages stays v1's Home's own, and the
        // stack keeps a page per Home page, by its id, for their Floats. Pages not known yet keep
        // the saved ones.
        int homePages = !hasHome ? 0 : Math.max(1, saved != null ? saved.stack.homePageCount() : 1);
        if (saved != null) {
            mStack = saved.stack;
            // A fresh start (read from the file, not this process's copy) never comes back full
            // screen: the home screen returns with its bar (round 4); a recreate keeps it.
            if (copy == null) mStack.leaveAllFullScreen();
            mStack.setHomePageCount(homePages);
            mShells.putAll(saved.shells);
            // Windows of a loaded saved Workspace still waiting for their apps keep waiting (#431).
            for (long id : saved.relaunch.windows()) {
                mRelaunch.await(id, saved.relaunch.appIdOf(id), saved.relaunch.keyOf(id));
            }
            // Linux windows wait for the host's replay; until then their frames stand empty.
            for (TilingWindow window : allWindows()) {
                if (window.kind() != WindowKind.LINUX_APP || mRelaunch.isWaiting(window.id())) continue;
                Long linuxId = saved.linux.get(window.id());
                mLinuxWaiting.put(window.id(), linuxId != null ? linuxId : LinuxWindowReturn.NO_LINUX_ID);
            }
        } else {
            mStack = TilingStack.firstStart(homePages, null);
        }
        mStack.joinLog = this::logJoin;
        // A new process opens where Start in names home; a recreate keeps its place.
        Place coldStart = mStartedCold ? HomePlacePolicy.coldStart(mStartIn, hasHome) : null;
        // Home's Workspace is the one shown as 1, under the Display place when that stands first.
        if (coldStart != null && !coldStart.isHome()) coldStart = Place.workspace(mStack.workspaceOneNumber());
        if (coldStart != null) mStack.goTo(coldStart);
        if (hasHome) syncHomePages();
        mView = new TilingDesktopView(context, this, hasHome);
        mPictures = new WindowPictures(context, mView, mView::frameOf, mView::isMoving,
            () -> pictureOrdinal(mStack.current()));
        int background = TerminalColors.COLOR_SCHEME.mDefaultColors[TextStyle.COLOR_INDEX_BACKGROUND];
        mView.setGroundColor(ColorUtils.blendARGB(background | 0xFF000000, 0xFF000000, 0.35f));
        mView.moveTo(currentLevel(), false);
        mHandler.postDelayed(mReplayBackstop, LINUX_REPLAY_BACKSTOP_MS);
        if (!mRelaunch.isEmpty()) armRelaunchBackstop(mRelaunch.windows());
        sLive = this;
        Logger.logInfo(LOG_TAG, "Started " + (saved != null ? "from the saved form" : "fresh") + " on "
            + mStack.current() + " with " + mStack.workspaceCount() + " Workspaces");
    }

    /**
     * Use Terl as changed at runtime. Terminal drops Home: its Floats move to the waiting Workspace
     * as Floats and the desktop opens on Workspace 1 when Home was in front. Home screen puts Home
     * back above Workspace 1; the Workspaces and their windows stay as they were.
     */
    public void setHasHome(boolean hasHome) {
        if (mDestroyed || mHasHome == hasHome) return;
        mHasHome = hasHome;
        mStack.setHomePageCount(hasHome ? 1 : 0);
        if (hasHome) syncHomePages();
        mView.setHasHome(hasHome);
        placeChanged();
    }

    /**
     * The windows' look (#423): the gap, corners, rim, dim and a Linux window's opacity, as the
     * settings give them. Called when the desktop is made and whenever one of them changes.
     */
    public void setWindowLook(@NonNull WindowLook.Source look) {
        if (mDestroyed) return;
        mLook = look;
        String worn = WindowLook.fingerprint(look);
        boolean changed = !worn.equals(mLookWorn);
        mLookWorn = worn;
        if (changed) mView.setLook(look);
        applyLinuxLooks();
        if (changed && mView.getWidth() > 0) render();
    }

    /** Every attached Linux window takes its opacity (its app's own, else the global one). */
    private void applyLinuxLooks() {
        for (Long id : mAttached) {
            Long linuxId = mLinux.get(id);
            TilingDesktopView.WindowFrame frame = linuxId == null ? null : mView.frameOf(id);
            if (frame != null) frame.setLinuxOpacity(mLook.linuxOpacity(mLook.appIdOf(linuxId)));
        }
    }

    /** Where the Workspaces stand against Home: the one axis every move, pan and placement reads. */
    @NonNull private StackAxis mAxis = StackAxis.BELOW;

    /** The axis the stack moves along now ({@code workspaces.place}). */
    @NonNull
    public StackAxis stackAxis() {
        return mAxis;
    }

    /**
     * Sets where the Workspaces stand against Home; the desktop is placed again on the new axis at
     * once, with no restart. A no-op when it is the axis already.
     */
    public void setStackAxis(@NonNull StackAxis axis) {
        if (mDestroyed || axis == mAxis) return;
        mAxis = axis;
        boolean panned = mPanning;
        mView.setStackAxis(axis);
        if (panned) {
            // The view rounded to the place it shows: that place is committed, so view, stack
            // selection and control-bar target agree and the pan is over.
            mPanning = false;
            int level = Math.max(mHasHome ? 0 : 1, Math.min(mStack.reachableCount(),
                Math.round(mView.position())));
            if (level != currentLevel()) {
                goTo(level == 0 ? Place.home(mStack.homePage()) : Place.workspace(level));
            } else {
                placeChanged();
            }
        }
    }

    /** Whether the stack has a Home now. */
    public boolean hasHome() {
        return mHasHome;
    }

    @NonNull
    public View view() {
        return mView;
    }

    // ---- reading ---------------------------------------------------------------------------------

    @VisibleForTesting
    @NonNull
    TilingStack stack() {
        return mStack;
    }

    /** The handle of window {@code windowId}'s shell, or null. */
    @VisibleForTesting
    @Nullable
    String handleOf(long windowId) {
        return mShells.get(windowId);
    }

    /** Forgets this process's copy of the saved form, as a new process starts without one. */
    @VisibleForTesting
    static void forgetProcessCopy() {
        sProcessCopy = null;
    }

    /** Whether a Workspace, not Home, is the place in front. */
    public boolean isWorkspaceInFront() {
        return !mStack.current().isHome();
    }

    /** Whether the place in front is a Workspace holding no windows (the waiting Workspace). */
    public boolean isEmptyWorkspaceInFront() {
        com.termux.app.tiling.Place place = mStack.current();
        if (place.isHome()) return false;
        com.termux.app.tiling.TilingWorkspace workspace = mStack.workspace(place.workspaceNumber());
        return workspace != null && workspace.isEmpty();
    }

    /** The Workspace last in front (by number, as it stood then), 0 before any was. */
    private int mLastWorkspace;

    /** The Workspace last in front, or 0 when none has been; it may since have gone or renumbered. */
    public int lastWorkspace() {
        return mLastWorkspace;
    }

    /** How many Workspaces there are, the waiting one included. */
    public int workspaceCount() {
        return mStack.workspaceCount();
    }

    /** The Display place's number (its level), 0 for none ({@link TilingStack#displayPlaceNumber}). */
    public int displayPlaceNumber() {
        return mStack.displayPlaceNumber();
    }

    /** The number Workspace {@code number} is shown with ({@link TilingStack#shownNumber}): no copy of the stack. */
    public int shownNumber(int number) {
        return mStack.shownNumber(number);
    }

    /** Whether Workspace {@code number} holds a window; with {@code terminal}, a terminal window. */
    public boolean workspaceHolds(int number, boolean terminal) {
        TilingWorkspace workspace = mStack.workspace(number);
        if (workspace == null || workspace.isEmpty()) return false;
        if (!terminal) return true;
        for (TilingWindow window : workspace.windows()) if (window.kind() == WindowKind.SHELL) return true;
        return false;
    }

    // ---- state marks (#488) ----------------------------------------------------------------------

    /** The windows wearing a state mark, by id, as {@link #refreshMarks} last read them. */
    @NonNull private Map<Long, WindowStateMark> mMarks = Collections.emptyMap();
    @Nullable private MarkSource mMarkSource;

    /** Where the windows' state marks come from (#488); null for none, and every window wears none. */
    public void setMarkSource(@Nullable MarkSource source) {
        mMarkSource = source;
    }

    /** Window {@code windowId}'s state mark (#488), as {@link #refreshMarks} last read it. */
    @NonNull
    public WindowStateMark windowMark(long windowId) {
        WindowStateMark mark = mMarks.get(windowId);
        return mark == null ? WindowStateMark.NONE : mark;
    }

    /**
     * Every shell the desktop runs, held on screen or parked with its Workspace, once each; empty
     * once destroyed. Shell watch reads them all, so a parked window still takes its mark.
     */
    @NonNull
    public List<TerminalSession> liveShells() {
        List<TerminalSession> shells = new ArrayList<>();
        if (mDestroyed) return shells;
        for (String handle : mShells.values()) {
            TerminalSession shell = mHost.liveShell(handle);
            if (shell != null && !shells.contains(shell)) shells.add(shell);
        }
        return shells;
    }

    /**
     * Reads every window's state mark again from the host (a shell's from its pane, a Linux app's
     * from its host window): the frames and folded tabs that changed draw again, and the control
     * bar is told, so its pips follow. Nothing happens when no mark changed.
     */
    public void refreshMarks() {
        if (mDestroyed) return;
        MarkSource source = mMarkSource;
        Map<Long, WindowStateMark> marks = new HashMap<>();
        if (source != null) {
            for (Map.Entry<Long, String> e : mShells.entrySet()) {
                TerminalSession shell = mHost.liveShell(e.getValue());
                WindowStateMark mark = shell == null ? WindowStateMark.NONE : source.shellMark(shell);
                if (mark != WindowStateMark.NONE) marks.put(e.getKey(), mark);
            }
        }
        for (Map.Entry<Long, Long> e : source == null ? Collections.<Map.Entry<Long, Long>>emptySet()
                : mLinux.entrySet()) {
            WindowStateMark mark = source.linuxMark(e.getValue());
            if (mark != WindowStateMark.NONE) marks.put(e.getKey(), mark);
        }
        if (marks.equals(mMarks)) return;
        mMarks = marks;
        mView.setWindowMarks(marks, mHost.homeFloatLayer());
        FrontListener listener = mFrontListener;
        if (listener != null) listener.onFrontChanged();
    }

    /**
     * The shell of the window the user is looking at: the focused one of the Workspace in front, a
     * shell shown (not minimised); null on Home or for another kind. Whether the launcher itself is
     * on screen is the host's to add.
     */
    @Nullable
    public TerminalSession seenShell() {
        if (!isWorkspaceInFront()) return null;
        long id = mStack.focusedWindowId();
        TilingWindow window = id == TilingStack.NO_WINDOW ? null : mStack.window(id);
        if (window == null || window.isMinimised()) return null;
        return windowShell(id);
    }

    /**
     * The kind of the window in front, or null on Home and in an empty Workspace: the control bar
     * shows a kind's own tools from it.
     */
    @Nullable
    public WindowKind frontKind() {
        return isWorkspaceInFront() ? mStack.frontKind() : null;
    }

    /** The window showing Linux host window {@code linuxId}, or {@link TilingStack#NO_WINDOW}. */
    @VisibleForTesting
    long windowOfLinux(long linuxId) {
        for (Map.Entry<Long, Long> entry : mLinux.entrySet()) {
            if (entry.getValue() == linuxId) return entry.getKey();
        }
        return TilingStack.NO_WINDOW;
    }

    // ---- Workspace Trackpad mode (Terl spec C, ADR 0046) -----------------------------------------

    /** Off when the launcher starts: nothing of it is saved. */
    @NonNull private final TrackpadMode mTrackpadMode = new TrackpadMode();
    @NonNull private final TrackpadExit mTrackpadExit = new TrackpadExit();
    private boolean mTrackpadEscTaken;

    /**
     * The control bar's Mouse tool and {@code mouse.toggle}: Workspace Trackpad mode goes on or off
     * for every Workspace, one cursor over all their windows. False on Home, where nothing changes.
     */
    public boolean toggleFrontMouseMode() {
        if (mDestroyed || !isWorkspaceInFront()) return false;
        mTrackpadMode.toggle();
        applyTrackpadMode();
        render();
        if (mTrackpadMode.isOn()) AppNotice.show(mView.getContext(), R.string.tiling_trackpad_on);
        return true;
    }

    /** Whether Workspace Trackpad mode is on (the bar's Mouse tool is lit), set aside or not. */
    public boolean isTrackpadOn() {
        return mTrackpadMode.isOn();
    }

    /** A sheet, menu, the Switcher or Overview opened or closed: the cursor hides while one is open. */
    public void setSheetOpen(boolean open) {
        mTrackpadMode.setSheet(open);
        applyTrackpadMode();
    }

    /**
     * A key on its way to the window in focus. Esc twice within {@link TrackpadExit#WINDOW_MS}, with
     * no finger on the cursor, turns the mode off and the second Esc is taken; a single Esc goes to
     * the app. True when the key was taken.
     */
    public boolean onTrackpadKey(@NonNull android.view.KeyEvent event) {
        if (mTrackpadEscTaken && event.getKeyCode() == android.view.KeyEvent.KEYCODE_ESCAPE
            && event.getAction() == android.view.KeyEvent.ACTION_UP) {
            // The release of the Esc that left the mode is the mode's too.
            mTrackpadEscTaken = false;
            return true;
        }
        if (!mTrackpadMode.isOn() || event.getAction() != android.view.KeyEvent.ACTION_DOWN) return false;
        if (event.getKeyCode() != android.view.KeyEvent.KEYCODE_ESCAPE) {
            mTrackpadExit.otherKey();
            return false;
        }
        if (event.getRepeatCount() != 0) return false;
        if (!mTrackpadExit.esc(event.getEventTime(), mView.trackpadIdle())) return false;
        mTrackpadMode.turnOff();
        mTrackpadEscTaken = true;
        applyTrackpadMode();
        render();
        return true;
    }

    private void applyTrackpadMode() {
        if (mDestroyed) return;
        mTrackpadMode.setHome(!isWorkspaceInFront());
        mView.setTrackpad(mTrackpadMode.isActive());
    }

    /**
     * The control bar's Keyboard, for the focused window of the Workspace in front when it is of a
     * kind with content of its own ({@link TilingWindowContent#toggleKeyboard}). False when the
     * window did not take it: a shell's keyboard is the launcher's own, which the caller toggles.
     */
    public boolean toggleFrontKeyboard() {
        long id = frontFocusedWindowId();
        TilingWindow window = id == TilingStack.NO_WINDOW ? null : mStack.window(id);
        TilingWindowContent content = window == null || !mAttached.contains(id) ? null
            : mHost.content(window.kind());
        return content != null && content.toggleKeyboard(id, contentIdOf(window));
    }

    /** Whoever reads the place in front ({@link FrontListener}); null for none. */
    public void setFrontListener(@Nullable FrontListener listener) {
        mFrontListener = listener;
    }

    @Nullable private CommitListener mCommitListener;

    /** Who hears the place in front committed ({@link CommitListener}); null for none. */
    public void setCommitListener(@Nullable CommitListener listener) {
        mCommitListener = listener;
    }

    /** The place in front: a Home page or a Workspace. */
    @NonNull
    public Place front() {
        return mStack.current();
    }

    /** The windows of the Workspace in front in the order they stand, Floats last; none on Home. */
    @NonNull
    public List<TilingWindow> frontWindows() {
        TilingWorkspace workspace = isWorkspaceInFront() ? mStack.workspace(currentLevel()) : null;
        return workspace == null ? Collections.emptyList() : workspace.windows();
    }

    /** The window whose icon stands for the Workspace in front; null on Home or when it is empty. */
    @Nullable
    public TilingWindow frontMainWindow() {
        TilingWorkspace workspace = isWorkspaceInFront() ? mStack.workspace(currentLevel()) : null;
        return workspace == null ? null : workspace.mainWindow();
    }

    /** The focused window of the Workspace in front, or {@link TilingStack#NO_WINDOW}. */
    public long frontFocusedWindowId() {
        return isWorkspaceInFront() ? mStack.focusedWindowId() : TilingStack.NO_WINDOW;
    }

    /**
     * Focuses window {@code windowId}, going to its place; a minimised window is shown again (a tap
     * on its mark). False when there is no such window.
     */
    public boolean focusWindow(long windowId) {
        TilingWindow window = mStack.window(windowId);
        if (mDestroyed || window == null) return false;
        // A minimised window in focus (the only one its Workspace had) is shown by going to it.
        if (mStack.focusedWindowId() == windowId && isWorkspaceInFront() && !window.isMinimised()) return true;
        Place before = mStack.current();
        if (!mStack.focusWindow(windowId)) return false;
        if (!before.equals(mStack.current())) placeChanged();
        else focusChanged();
        return true;
    }

    // ---- Overview (#430) -------------------------------------------------------------------------

    /**
     * A copy of the stack as it stands, for Overview to read its rows from; changing the copy
     * changes nothing here. Its window ids are the desktop's own, and each Dwindle Workspace's
     * layout state is its tree as last laid out (the stack's own is written only on a save).
     */
    @NonNull
    public TilingStack snapshot() {
        // The copy carries each Workspace's bays as last laid out: Overview and the Switcher draw them.
        for (int number = 1; number <= mStack.workspaceCount(); number++) {
            TilingWorkspace workspace = mStack.workspace(number);
            Bays.State state = workspace == null ? null : mBays.get(workspace);
            if (state != null) mStack.setLayoutState(number, Bays.encode(state));
        }
        try {
            return TilingStack.fromJson(mStack.toJson());
        } catch (TilingStack.SavedFormException e) {
            // The stack writes what it reads; a failure here is a bug, and an empty stack shows it.
            Logger.logError(LOG_TAG, "Could not copy the stack: " + e.getMessage());
            return TilingStack.empty(mHasHome ? 1 : 0);
        }
    }

    /** Window {@code windowId}'s running shell; null for another kind or while it has none. */
    @Nullable
    public TerminalSession windowShell(long windowId) {
        TilingWindow window = mStack.window(windowId);
        return window == null || window.kind() != WindowKind.SHELL ? null : shellOf(windowId);
    }

    /** What window {@code windowId}'s shell titles itself now; null for another kind or none. */
    @Nullable
    public String shellTitle(long windowId) {
        TilingWindow window = mStack.window(windowId);
        if (window == null || window.kind() != WindowKind.SHELL) return null;
        TerminalSession shell = shellOf(windowId);
        return shell == null ? null : shell.getTitle();
    }

    /**
     * Moves window {@code windowId} to {@code place}, last in it ({@link TilingStack#moveWindow});
     * the place in front stays. False when nothing moved.
     */
    public boolean moveWindow(long windowId, @NonNull Place place) {
        if (mDestroyed) return false;
        int before = currentLevel();
        if (!mStack.moveWindow(windowId, place)) return false;
        afterRearrange(before);
        return true;
    }

    /**
     * Moves the whole window (the code's bay) holding pane {@code pane} to Workspace {@code place},
     * last in it: every pane and tab of it goes, and it keeps its split and its name there (Overview,
     * a window taken by its title bar). The place in front stays. False for Home, the window's own
     * Workspace, or when nothing moved; a pane outside every window moves alone.
     */
    public boolean moveBay(long pane, @NonNull Place place) {
        if (mDestroyed || place.isHome()) return false;
        Place from = mStack.placeOf(pane);
        if (from == null || from.isHome() || from.equals(place)) return false;
        TilingWorkspace source = mStack.workspace(from.workspaceNumber());
        if (source == null) return false;
        Bays.Metrics metrics = metrics();
        Bays.State sourceState = baysOf(source, metrics);
        int bay = sourceState.bayOf(shownTabOf(source, pane));
        if (bay < 0) return moveWindow(pane, place);
        Bays.Bay moving = sourceState.bays.get(bay);
        TilingWorkspace target = mStack.workspace(place.workspaceNumber());
        Bays.State targetState = target == null ? Bays.State.EMPTY : baysOf(target, metrics);
        // Each pane's other tabs, read before anything moves.
        long[] leaves = moving.windows();
        // Each pane's tab group in order (the pane itself, the shown tab, among them), read before anything moves.
        List<List<Long>> tabs = new ArrayList<>(leaves.length);
        for (long leaf : leaves) tabs.add(tabOrderOf(source, leaf));
        long lit = Bays.shapes(sourceState, metrics).get(bay).lead;
        int before = currentLevel();
        long first = TilingStack.NO_WINDOW;
        for (int i = 0; i < leaves.length; i++) {
            // The Workspace is found again by the first pane moved: one emptied behind may renumber it.
            Place to = first == TilingStack.NO_WINDOW ? place : mStack.placeOf(first);
            if (to == null || !mStack.moveWindow(leaves[i], to)) continue;
            if (first == TilingStack.NO_WINDOW) first = leaves[i];
            // Its tabs join it in their order: those before it each just before it, those after in a chain.
            List<Long> order = tabs.get(i);
            int at = order.indexOf(leaves[i]);
            for (int t = 0; t < at; t++) mStack.joinTab(order.get(t), leaves[i], true);
            long previous = leaves[i];
            for (int t = at + 1; t < order.size(); t++) {
                if (mStack.joinTab(order.get(t), previous, false)) previous = order.get(t);
            }
            // The tab it showed is shown again.
            mStack.focusInWorkspace(leaves[i]);
        }
        if (first == TilingStack.NO_WINDOW) return false;
        // The pane the window had lit is lit there.
        if (lit != TilingStack.NO_WINDOW) mStack.focusInWorkspace(lit);
        Place landed = mStack.placeOf(first);
        TilingWorkspace arrived = landed == null ? null : mStack.workspace(landed.workspaceNumber());
        if (arrived != null) {
            mBays.put(arrived, Bays.withBay(arrived == target ? targetState : Bays.State.EMPTY, moving));
        }
        if (source.windows().isEmpty()) mBays.remove(source);
        else mBays.put(source, Bays.withoutBay(sourceState, bay));
        afterRearrange(before);
        return true;
    }

    /** The tab shown in front of {@code pane}'s tab group in {@code workspace}, or {@code pane} itself. */
    private static long shownTabOf(@NonNull TilingWorkspace workspace, long pane) {
        for (TileGroup group : workspace.groups()) {
            if (group.mode() != TileGroup.Mode.TABS || group.windows().size() < 2) continue;
            for (TilingWindow w : group.windows()) if (w.id() == pane) return group.active().id();
        }
        return pane;
    }

    /** {@code pane}'s tab group in {@code workspace} in order, {@code pane} among them; {@code pane} alone without tabs. */
    @NonNull
    private static List<Long> tabOrderOf(@NonNull TilingWorkspace workspace, long pane) {
        for (TileGroup group : workspace.groups()) {
            if (group.mode() != TileGroup.Mode.TABS) continue;
            List<Long> order = new ArrayList<>();
            boolean holds = false;
            for (TilingWindow w : group.windows()) {
                order.add(w.id());
                holds |= w.id() == pane;
            }
            if (holds) return order;
        }
        List<Long> alone = new ArrayList<>(1);
        alone.add(pane);
        return alone;
    }

    /**
     * Moves Workspace {@code from} to number {@code to} ({@link TilingStack#moveWorkspace}) and
     * re-places the Workspaces. False when nothing moved.
     */
    public boolean moveWorkspace(int from, int to) {
        if (mDestroyed) return false;
        int before = currentLevel();
        if (!mStack.moveWorkspace(from, to)) return false;
        // The Workspace the user was last in before Home keeps its identity, not its number.
        if (mLastWorkspace == from) mLastWorkspace = to;
        else if (from < to && mLastWorkspace > from && mLastWorkspace <= to) mLastWorkspace--;
        else if (from > to && mLastWorkspace >= to && mLastWorkspace < from) mLastWorkspace++;
        mView.workspaceMoved(from, to);
        afterRearrange(before);
        return true;
    }

    @Override
    public int addDisplayPlace(int number) {
        if (mDestroyed) return 0;
        int before = currentLevel();
        long last = lastWorkspaceUid();
        int at = mStack.addDisplayPlace(number);
        if (at == 0) return 0;
        // The X11 display shows in the place, not as a window (ADR 0055 §2): an open one moves in.
        TilingWindow display = mStack.firstOfKind(WindowKind.DISPLAY);
        if (display != null) mStack.moveIntoDisplayPlace(display.id());
        followLastWorkspace(last);
        afterRearrange(before);
        // Moving the display in may have emptied a Workspace before the place: its number now.
        return mStack.displayPlaceNumber();
    }

    @Override
    public boolean removeDisplayPlace() {
        if (mDestroyed) return false;
        int before = currentLevel();
        long last = lastWorkspaceUid();
        if (!mStack.removeDisplayPlace()) return false;
        followLastWorkspace(last);
        afterRearrange(before);
        return true;
    }

    /** Who {@link #mLastWorkspace} names, so it follows that Workspace as places come and go; 0 for none. */
    private long lastWorkspaceUid() {
        TilingWorkspace last = mStack.workspace(mLastWorkspace);
        return last == null ? 0 : last.uid();
    }

    private void followLastWorkspace(long uid) {
        int now = uid == 0 ? 0 : mStack.numberOfUid(uid);
        if (now > 0) mLastWorkspace = now;
    }

    /**
     * Window {@code windowId} joins {@code targetId}'s tile as a tab, wherever either stands
     * ({@link TilingStack#joinTab}). False when nothing changed.
     */
    public boolean joinTab(long windowId, long targetId) {
        if (mDestroyed) return false;
        int before = currentLevel();
        if (!mStack.joinTab(windowId, targetId)) return false;
        afterRearrange(before);
        return true;
    }

    // ---- a held mark's window menu (#425) ---------------------------------------------------------

    /**
     * Window {@code windowId} takes {@code targetId}'s slot in their Workspace's tile order (a mark
     * dragged sideways onto another): before it when it came from the right, after it from the
     * left; a window sharing a tile leaves it. False when nothing moved (a Float, another Workspace's window, the same slot).
     */
    public boolean reorderWindow(long windowId, long targetId) {
        if (mDestroyed || windowId == targetId) return false;
        Place place = mStack.placeOf(windowId);
        if (place == null || place.isHome() || !place.equals(mStack.placeOf(targetId))) return false;
        TilingWorkspace workspace = mStack.workspace(place.workspaceNumber());
        TilingWindow window = mStack.window(windowId);
        TilingWindow target = mStack.window(targetId);
        if (workspace == null || window == null || target == null || window.isFloat() || target.isFloat())
            return false;
        int from = groupIndexOf(workspace, windowId);
        int to = groupIndexOf(workspace, targetId);
        boolean alone = workspace.groups().get(from).windows().size() == 1;
        if (from == to && alone) return false;
        // Counted once the window has left its slot: a lone window's going shifts the later ones back.
        int index = to < from ? to : (alone ? to : to + 1);
        if (from == to) index = to + 1;
        if (!mStack.moveWithin(windowId, index)) return false;
        if (mView.isResizingGap()) endDragOnChange();
        focusChanged();
        return true;
    }

    /**
     * Stacks window {@code windowId} below {@code targetId} in its column ({@link TilingStack#stack});
     * refused where the column is full. False when nothing changed.
     */
    public boolean stackWindow(long windowId, long targetId) {
        if (mDestroyed) return false;
        int before = currentLevel();
        if (!mStack.stack(windowId, targetId)) return false;
        afterRearrange(before);
        return true;
    }

    /** Window {@code windowId} leaves its stack or tabs as a tile of its own just after them; false when it shares none. */
    public boolean separateWindow(long windowId) {
        if (mDestroyed) return false;
        Place place = mStack.placeOf(windowId);
        TilingWorkspace workspace = place == null || place.isHome() ? null : mStack.workspace(place.workspaceNumber());
        int group = workspace == null ? -1 : groupIndexOf(workspace, windowId);
        if (group < 0 || workspace.groups().get(group).windows().size() < 2) return false;
        if (!mStack.moveWithin(windowId, group + 1)) return false;
        if (mView.isResizingGap()) endDragOnChange();
        focusChanged();
        return true;
    }

    // ---- a window's moves without a gesture (grill 12-02) ------------------------------------------

    /**
     * The moves a screen reader offers for window {@code windowId} ({@link WindowMove}), each only
     * where it would change something now: a tile's step along the tile order, swaps and edge steps
     * (none while a window stands over the Workspace, as a gap drag finds no edge then); a Float's
     * steps of its box; Float or back to the tiles; every other Workspace. None for a window off the
     * Workspace in front.
     */
    @NonNull
    @Override
    public List<WindowMove> windowMoves(long windowId) {
        List<WindowMove> out = new ArrayList<>();
        TilingWindow window = mStack.window(windowId);
        Place place = mStack.placeOf(windowId);
        if (mDestroyed || window == null || place == null || place.isHome() || !isWorkspaceInFront()
            || place.workspaceNumber() != currentLevel()) {
            return out;
        }
        TilingWorkspace workspace = mStack.workspace(place.workspaceNumber());
        if (workspace == null) return out;
        if (window.isFloat()) {
            FloatGeometry.Room room = floatRoom();
            FloatGeometry.Box box = window.floatBox();
            if (box != null && room.width > 0f && room.height > 0f) {
                FloatGeometry.Box at = FloatGeometry.clamp(box, room);
                for (WindowMove.Kind kind : FLOAT_STEPS) {
                    if (!WindowMoves.sameBox(at, WindowMoves.floatBox(at, kind, room))) out.add(WindowMove.of(kind));
                }
            }
        } else {
            if (WindowMoves.reorderTarget(workspace, windowId, -1) != TilingStack.NO_WINDOW) {
                out.add(WindowMove.of(WindowMove.Kind.MOVE_LEFT));
            }
            if (WindowMoves.reorderTarget(workspace, windowId, 1) != TilingStack.NO_WINDOW) {
                out.add(WindowMove.of(WindowMove.Kind.MOVE_RIGHT));
            }
            boolean over = mStack.fullScreenWindow(currentLevel()) != null
                || maximisedOf(workspace) != TilingStack.NO_WINDOW;
            if (!over && !window.isMinimised()) {
                Bays.Metrics metrics = metrics();
                Bays.State state = baysOf(workspace, metrics);
                for (WindowMove.Kind kind : TILE_STEPS) {
                    if (tileMoved(state, windowId, kind, metrics) != state) out.add(WindowMove.of(kind));
                }
            }
        }
        // The Display place's window fills it and does not float (ADR 0055).
        if (!mStack.isDisplayPlace(place.workspaceNumber()))
            out.add(WindowMove.of(window.isFloat() ? WindowMove.Kind.TILE : WindowMove.Kind.FLOAT));
        for (int number = 1; number <= mStack.workspaceCount(); number++) {
            // Only the place's own window goes to the Display place (ADR 0055).
            if (number != place.workspaceNumber() && !mStack.isDisplayPlace(number))
                out.add(WindowMove.toWorkspace(number, mStack.shownNumber(number)));
        }
        return out;
    }

    /**
     * Runs {@code move} on window {@code windowId} through the call its gesture ends in: a mark's
     * drag ({@link #reorderWindow}), a gap handle's drag (the bays' edge step), a Float's drag
     * ({@link #onFloatBoxChanged}), the window menu's Float and Send to. False when it is not
     * offered now ({@link #windowMoves}) or nothing changed.
     */
    public boolean runWindowMove(long windowId, @NonNull WindowMove move) {
        if (!windowMoves(windowId).contains(move)) return false;
        TilingWindow window = mStack.window(windowId);
        Place place = mStack.placeOf(windowId);
        TilingWorkspace workspace = place == null || window == null ? null : mStack.workspace(place.workspaceNumber());
        if (workspace == null) return false;
        switch (move.kind) {
            case FLOAT:
            case TILE:
                return focusWindow(windowId) && toggleFrontFloat();
            case TO_WORKSPACE:
                return moveWindow(windowId, Place.workspace(move.workspace));
            default:
                break;
        }
        if (window.isFloat()) {
            FloatGeometry.Room room = floatRoom();
            FloatGeometry.Box box = window.floatBox();
            if (box == null) return false;
            onFloatBoxChanged(windowId, WindowMoves.floatBox(FloatGeometry.clamp(box, room), move.kind, room));
            return true;
        }
        if (move.kind == WindowMove.Kind.MOVE_LEFT || move.kind == WindowMove.Kind.MOVE_RIGHT) {
            int step = move.kind == WindowMove.Kind.MOVE_LEFT ? -1 : 1;
            return reorderWindow(windowId, WindowMoves.reorderTarget(workspace, windowId, step));
        }
        if (mView.isResizingGap()) endDragOnChange();
        Bays.Metrics metrics = metrics();
        Bays.State state = baysOf(workspace, metrics);
        Bays.State next = tileMoved(state, windowId, move.kind, metrics);
        if (next == state) return false;
        mBays.put(workspace, next);
        focusChanged();
        render();
        scheduleSave();
        return true;
    }

    /** The bays after a tile's swap or edge step; {@code state} itself where it changes nothing. */
    @NonNull
    private Bays.State tileMoved(@NonNull Bays.State state, long windowId, @NonNull WindowMove.Kind kind,
                                 @NonNull Bays.Metrics metrics) {
        int direction = WindowMoves.swapDirection(kind);
        if (direction >= 0) return WindowMoves.swapped(state, windowId, direction, metrics);
        // The resize keys' step: a tenth of a bay across, a tenth of the room down.
        float across = NUDGE * metrics.width / Math.max(1, Bays.baysShown(metrics.width, mDensity, metrics.gap));
        return WindowMoves.resized(state, windowId, kind, across, NUDGE * metrics.height, metrics);
    }

    /** A tile's swaps and edge steps, in the order a screen reader lists them. */
    private static final WindowMove.Kind[] TILE_STEPS = {WindowMove.Kind.SWAP_LEFT, WindowMove.Kind.SWAP_RIGHT,
        WindowMove.Kind.SWAP_UP, WindowMove.Kind.SWAP_DOWN, WindowMove.Kind.WIDER, WindowMove.Kind.NARROWER,
        WindowMove.Kind.TALLER, WindowMove.Kind.SHORTER};
    /** A Float's steps of its box, in the order a screen reader lists them. */
    private static final WindowMove.Kind[] FLOAT_STEPS = {WindowMove.Kind.MOVE_LEFT, WindowMove.Kind.MOVE_RIGHT,
        WindowMove.Kind.MOVE_UP, WindowMove.Kind.MOVE_DOWN, WindowMove.Kind.WIDER, WindowMove.Kind.NARROWER,
        WindowMove.Kind.TALLER, WindowMove.Kind.SHORTER};

    /**
     * Minimises window {@code windowId} or shows it again ({@link TilingStack#setMinimised}): it
     * keeps its mark, dimmed, and a tap on the mark (focusing it) shows it. Minimised, it leaves its
     * bay and its neighbour takes the space; shown again, it goes where a new window would
     * ({@code BayPlacement}). False when nothing changed.
     */
    public boolean setWindowMinimised(long windowId, boolean minimised) {
        if (mDestroyed) return false;
        if (mView.isResizingGap()) endDragOnChange();
        if (!mStack.setMinimised(windowId, minimised)) return false;
        focusChanged();
        return true;
    }

    /** Maximises tile {@code windowId}, or puts it back ({@link TilingStack#setMaximised}); false when nothing changed. */
    public boolean toggleWindowMaximised(long windowId) {
        TilingWindow window = mStack.window(windowId);
        if (mDestroyed || window == null) return false;
        if (mView.isResizingGap()) endDragOnChange();
        if (!mStack.setMaximised(windowId, !window.isMaximised())) return false;
        focusChanged();
        return true;
    }

    /** Whether the screen is in landscape: the width a new window opens at. */
    public boolean landscapeNow() {
        return screenLandscape();
    }

    private boolean screenLandscape() {
        return mView.getResources().getConfiguration().orientation
            == android.content.res.Configuration.ORIENTATION_LANDSCAPE;
    }

    /** Whether window {@code windowId}'s content takes a scale of its own (a Wayland app's window). */
    public boolean windowTakesScale(long windowId) {
        TilingWindow window = mStack.window(windowId);
        TilingWindowContent content = window == null ? null : mHost.content(window.kind());
        return content != null && content.takesScale(windowId, contentIdOf(window));
    }

    /** Puts out window {@code windowId}'s Scale control; false when its content has none or is not shown. */
    public boolean showWindowScale(long windowId) {
        TilingWindow window = mStack.window(windowId);
        TilingWindowContent content = window == null || !mAttached.contains(windowId) ? null
            : mHost.content(window.kind());
        return content != null && content.showScale(windowId, contentIdOf(window));
    }

    /**
     * Closes window {@code windowId} as the Close key does: it is focused first, and a shell running
     * a program asks before it goes ({@link Host#confirmClose}).
     */
    public void closeWindowAsked(long windowId) {
        if (mDestroyed || !focusWindow(windowId)) return;
        // A Float on Home is focused but closeFocused only looks at a Workspace in front: it closes by id.
        Place place = mStack.placeOf(windowId);
        if (place != null && place.isHome()) closeAsked(windowId);
        else closeFocused();
    }


    private static int groupIndexOf(@NonNull TilingWorkspace workspace, long windowId) {
        return WindowDrop.groupIndexOf(workspace, windowId);
    }

    /** Goes to {@code place}, landing on the window it last had focused; false when it is not there. */
    public boolean goTo(@NonNull Place place) {
        if (mDestroyed) return false;
        if (place.equals(mStack.current())) return true;
        // The empty Workspace waiting at the end is not a place to go to.
        if (!place.isHome() && place.workspaceNumber() > mStack.reachableCount()) return false;
        if (!mStack.goTo(place)) return false;
        placeChanged();
        return true;
    }

    /**
     * Windows moved between or within places: a Workspace left empty goes and the ones below it
     * renumber, so the place in front may stand at another level now.
     */
    private void afterRearrange(int levelBefore) {
        if (mView.isResizingGap()) endDragOnChange();
        if (currentLevel() != levelBefore) placeChanged();
        else focusChanged();
    }

    /**
     * Split (leader+J): the focused tile splits with a new terminal in its directory, side by side
     * where it is wider than tall, else stacked; refused where either half would fall under the
     * minimum pane (ADR 0048 §2). From Home, on a Float or with nothing focused it is a new window.
     */
    public void split() {
        split(false);
    }

    /** {@link #split()} along the tile's longer side, or the other way when {@code otherWay} (leader+Shift+J). */
    private void split(boolean otherWay) {
        if (mDestroyed) return;
        TilingWorkspace workspace = isWorkspaceInFront() ? mStack.workspace(currentLevel()) : null;
        long focused = workspace == null ? TilingStack.NO_WINDOW : mStack.focusedWindowId();
        TilingWindow window = focused == TilingStack.NO_WINDOW ? null : mStack.window(focused);
        // The Display place's window is not split: a new terminal opens as from the place (a new Workspace).
        if (workspace == null || window == null || window.isFloat() || window.isMinimised()
            || workspace.isDisplayPlace()) {
            openTerminal();
            return;
        }
        if (mView.isResizingGap()) endDragOnChange();
        Bays.Metrics metrics = metrics();
        Bays.State before = baysOf(workspace, metrics);
        Bays.Placed at = placedOf(before, focused, metrics);
        boolean beside = at == null || at.right - at.left >= at.bottom - at.top;
        if (otherWay) beside = !beside;
        // Split's own way where the other has no room.
        if (Bays.split(before, focused, SPLIT_PROBE, beside, metrics) == null) beside = !beside;
        splitThe(beside, workspace, before, metrics, focused);
    }


    /**
     * The window menu's Split (spec "The tiling wall"): the focused tile splits side by side
     * ({@code beside}) or stacked with a new terminal. False when nothing tiled is focused or the
     * halves would fall under the minimum pane.
     */
    public boolean splitFocused(boolean beside) {
        if (mDestroyed) return false;
        TilingWorkspace workspace = isWorkspaceInFront() ? mStack.workspace(currentLevel()) : null;
        long focused = workspace == null ? TilingStack.NO_WINDOW : mStack.focusedWindowId();
        TilingWindow window = focused == TilingStack.NO_WINDOW ? null : mStack.window(focused);
        if (workspace == null || window == null || window.isFloat() || window.isMinimised()
            || workspace.isDisplayPlace()) return false;
        if (mView.isResizingGap()) endDragOnChange();
        Bays.Metrics metrics = metrics();
        Bays.State before = baysOf(workspace, metrics);
        return splitThe(beside, workspace, before, metrics, focused);
    }

    /** An id no window has, to ask whether a split would fit before a terminal is opened for it. */
    private static final long SPLIT_PROBE = Long.MIN_VALUE + 1;

    /**
     * Opens a new terminal beside ({@code beside}) or under {@code focused}, in its bay; refused,
     * with nothing opened, where either half would fall under the minimum pane.
     */
    private boolean splitThe(boolean beside, @NonNull TilingWorkspace workspace, @NonNull Bays.State before,
                             @NonNull Bays.Metrics metrics, long focused) {
        if (Bays.split(before, focused, SPLIT_PROBE, beside, metrics) == null) return false;
        long opened = openShellTile(null);
        if (opened == TilingStack.NO_WINDOW || opened == focused) {
            focusChanged();
            return false;
        }
        Bays.State split = Bays.split(Bays.remove(before, opened), focused, opened, beside, metrics);
        if (split != null) mBays.put(workspace, split);
        focusChanged();
        return true;
    }

    /**
     * The bays of {@code workspace}: as last laid out, else read from its saved state, brought up to
     * the stack's tiles now.
     */
    @NonNull
    private Bays.State baysOf(@NonNull TilingWorkspace workspace, @NonNull Bays.Metrics metrics) {
        return WindowDrop.baysOf(workspace, mBays, metrics);
    }

    /** {@code id}'s place in {@code state} laid out in {@code metrics}; null when it has none. */
    @Nullable
    private static Bays.Placed placedOf(@NonNull Bays.State state, long id, @NonNull Bays.Metrics metrics) {
        for (Bays.Placed p : Bays.arrange(state, metrics).placed) if (p.id == id) return p;
        return null;
    }


    /** The bays' room now: the viewport as laid out with the keyboard down, and the least pane. */
    @NonNull
    private Bays.Metrics metrics() {
        ScrollingLayoutPolicy.Viewport viewport = viewport();
        float[] cell = cellSize();
        return new Bays.Metrics(viewport.width, viewport.height, viewport.gap, mDensity,
            MIN_PANE_COLUMNS * cell[0], MIN_PANE_ROWS * cell[1]);
    }

    /** The least pane a manual split leaves (Proposed): about 20 columns by 6 rows. */
    private static final int MIN_PANE_COLUMNS = 20;
    private static final int MIN_PANE_ROWS = 6;


    // ---- the chord table's moves (round 3, K1-K10) -----------------------------------------------

    /** The first level the places list (Home is 0), or 1 when there is no Home. */
    public int firstLevel() {
        return mHasHome ? 0 : 1;
    }

    /** The last level to go to: the last Workspace that exists, the empty one waiting after it not counted. */
    public int lastLevel() {
        return mStack.reachableCount();
    }

    /** Goes to {@code level}: Home is 0, else a Workspace by its number; false when there is no such place. */
    public boolean goToLevel(int level) {
        if (mDestroyed || level < firstLevel() || level > lastLevel()) return false;
        if (level == 0) return goTo(Place.home(level < currentLevel() ? homePageEntered() : mStack.homePage()));
        return goTo(Place.workspace(level));
    }

    /** Whether there is a place {@code step} (-1 up, 1 down) from the one in front, Home at the top. */
    public boolean canStepPlace(int step) {
        int target = currentLevel() + step;
        return !mDestroyed && step != 0 && target >= (mHasHome ? 0 : 1) && target <= mStack.reachableCount();
    }

    /** The place badge's screen-reader step; false when there is no place there. */
    public boolean stepPlaceAsked(int step) {
        if (!canStepPlace(step)) return false;
        stepPlace(step);
        return true;
    }

    /**
     * The Home page a move onto Home lands on: Beside, coming from a Workspace it is Home's last
     * page, the one bordering the Workspaces on the strip; Below, and from Home itself, the one
     * remembered.
     */
    private int homePageEntered() {
        return mAxis.sideways() && currentLevel() != 0
            ? Math.max(0, mStack.homePageCount() - 1) : mStack.homePage();
    }

    /** Leader+PageUp / PageDown (K6): the place above or below, Home at the top. */
    private void stepPlace(int step) {
        int target = currentLevel() + step;
        if (target < (mHasHome ? 0 : 1) || target > mStack.reachableCount()) return;
        // Beside, back from Workspace 1 lands on Home's last page: the strip's order.
        int homePage = step < 0 ? homePageEntered() : mStack.homePage();
        goTo(target == 0 ? Place.home(homePage) : Place.workspace(target));
    }

    /**
     * Next and Previous window (leader+] and [): the window right or left of the focused pane's,
     * as the row swipe goes ({@link #stepBay}); from a Float or nothing focused, nothing.
     */
    private void stepFrontWindow(int step) {
        long id = mStack.focusedWindowId();
        if (id != TilingStack.NO_WINDOW) stepBay(id, step);
    }

    /** The share of a bay a resize key moves an edge by. */
    static final float NUDGE = 0.1f;
    /** The sizes the width keys step through: a third, a half, two thirds. */
    private static final float[] SIZE_STEPS = {1f / 3f, 0.5f, 2f / 3f};

    /**
     * The pane size actions: Increase and Decrease width and height push the focused pane's own
     * edge by a tenth of its window ({@link Bays#nudge}); Next and Previous pane size step it
     * through {@link #SIZE_STEPS}; Maximise fills its window and back.
     */
    private void resizeFront(@NonNull TilingInput.Command command) {
        long id = mStack.focusedWindowId();
        TilingWorkspace workspace = isWorkspaceInFront() ? mStack.workspace(currentLevel()) : null;
        TilingWindow window = id == TilingStack.NO_WINDOW ? null : mStack.window(id);
        if (workspace == null || window == null || window.isFloat()) return;
        if (mView.isResizingGap()) endDragOnChange();
        if (command == TilingInput.Command.MAXIMISE) {
            toggleWindowMaximised(id);
            return;
        }
        Bays.State state = mBays.get(workspace);
        if (state == null) return;
        Bays.Metrics metrics = metrics();
        float across = NUDGE * metrics.width / Math.max(1, Bays.baysShown(metrics.width, mDensity, metrics.gap));
        float down = NUDGE * metrics.height;
        Bays.State next;
        switch (command) {
            case WIDTH_DECREASE: next = Bays.nudge(state, id, true, -across, metrics); break;
            case WIDTH_INCREASE: next = Bays.nudge(state, id, true, across, metrics); break;
            case HEIGHT_DECREASE: next = Bays.nudge(state, id, false, -down, metrics); break;
            case HEIGHT_INCREASE: next = Bays.nudge(state, id, false, down, metrics); break;
            case SIZE_NEXT:
            case SIZE_PREVIOUS: {
                int step = command == TilingInput.Command.SIZE_NEXT ? 1 : -1;
                int at = Math.floorMod(mSizeStep.getOrDefault(id, 1) + step, SIZE_STEPS.length);
                mSizeStep.put(id, at);
                next = Bays.withSize(state, id, SIZE_STEPS[at], metrics);
                break;
            }
            default: return;
        }
        if (next == state) return;
        mBays.put(workspace, next);
        render();
        scheduleSave();
    }

    /** The size step each window's width keys last took ({@link #SIZE_STEPS}), by window. */
    @NonNull private final Map<Long, Integer> mSizeStep = new HashMap<>();



    /** Leader+O (K7): the focused tile floats and pins to every Workspace, as the window menu's Float and pin. */
    private void popOutFront() {
        long id = mStack.focusedWindowId();
        TilingWindow window = id == TilingStack.NO_WINDOW ? null : mStack.window(id);
        if (window == null || !isWorkspaceInFront()) return;
        if (!window.isFloat() && !toggleFrontFloat()) return;
        if (!window.isPinned()) toggleFrontPin();
    }

    /** Whether {@code shell} is a window's of this desktop, shown or parked: v1 leaves it alone. */
    public boolean claimsShell(@Nullable TerminalSession shell) {
        return shell != null && shell.mHandle != null && mShells.containsValue(shell.mHandle);
    }

    // ---- the Workspace's layout (#420) -----------------------------------------------------------

    /** Names Workspace {@code number} (blank clears it); false when there is no such Workspace. */
    public boolean renameWorkspace(int number, @Nullable String name) {
        if (mDestroyed || !mStack.renameWorkspace(number, name)) return false;
        focusChanged();
        return true;
    }

    /**
     * Names the window (the code's bay) of the Workspace in front that holds pane {@code pane},
     * blank to clear it; its Dock mark and Overview card say it. False when no window holds it.
     */
    public boolean renameFrontBay(long pane, @Nullable String name) {
        TilingWorkspace workspace = !mDestroyed && isWorkspaceInFront() ? mStack.workspace(currentLevel()) : null;
        Bays.State state = workspace == null ? null : mBays.get(workspace);
        int bay = state == null ? -1 : bayHolding(Bays.shapes(state, metrics()), pane);
        if (bay < 0 || bay >= state.bays.size()) return false;
        Bays.State next = Bays.named(state, bay, name);
        mBays.put(workspace, next);
        focusChanged();
        scheduleSave();
        return true;
    }

    /**
     * Closes every pane and tab of the front Workspace's window holding pane {@code pane}, each as
     * its own Close does (a running program asks first). False when no window holds it.
     */
    public boolean closeFrontBay(long pane) {
        List<Bays.Shape> bays = frontBays();
        int bay = mDestroyed ? -1 : bayHolding(bays, pane);
        if (bay < 0) return false;
        // A window's leaf is its tab group's active tab: every tab of the group goes with it.
        TilingWorkspace workspace = mStack.workspace(currentLevel());
        java.util.LinkedHashSet<Long> panes = new java.util.LinkedHashSet<>();
        for (long id : bays.get(bay).ids) {
            panes.add(id);
            if (workspace == null) continue;
            for (TileGroup group : workspace.groups()) {
                // Only tabs hide behind a leaf: a stack's members are panes of their own, maybe of another window.
                if (group.mode() != TileGroup.Mode.TABS) continue;
                boolean holds = false;
                for (TilingWindow w : group.windows()) holds |= w.id() == id;
                if (holds) for (TilingWindow w : group.windows()) panes.add(w.id());
            }
        }
        for (long id : panes) closeWindowAsked(id);
        return true;
    }

    /** The index in {@code bays} of the window holding {@code pane}, or -1. */
    private static int bayHolding(@NonNull List<Bays.Shape> bays, long pane) {
        for (int i = 0; i < bays.size(); i++) if (bays.get(i).holds(pane)) return i;
        return -1;
    }

    // ---- Floats (#421) ---------------------------------------------------------------------------

    /**
     * The focused window of the Workspace in front floats above its tiles, or a Float tiles again
     * (last, as a new column or split). Focus stays on it. False on Home, whose windows are all
     * Floats, or with nothing focused.
     */
    public boolean toggleFrontFloat() {
        if (mDestroyed || !isWorkspaceInFront()) return false;
        long id = mStack.focusedWindowId();
        TilingWindow window = id == TilingStack.NO_WINDOW ? null : mStack.window(id);
        if (window == null) return false;
        if (mView.isResizingGap()) endDragOnChange();
        TilingWorkspace workspace = mStack.workspace(currentLevel());
        boolean toTile = window.isFloat();
        if (!toTile && workspace != null) {
            Bays.Metrics metrics = metrics();
            Bays.Slot slot = Bays.slotOf(baysOf(workspace, metrics), id, metrics);
            if (slot != null) mFloatSlots.put(id, slot);
        }
        if (!mStack.setFloat(id, !window.isFloat())) return false;
        if (toTile && workspace != null) {
            // It comes back to the place it left, unless the layout changed meanwhile.
            Bays.Slot slot = mFloatSlots.remove(id);
            if (slot != null) {
                Bays.Metrics metrics = metrics();
                mBays.put(workspace, Bays.restore(baysOf(workspace, metrics), id, slot, metrics));
            }
        }
        focusChanged();
        return true;
    }

    // ---- full screen (#426) ----------------------------------------------------------------------

    /** Whether moves jump rather than slide, as the host says. */
    public boolean reducedMotionNow() {
        return mHost.reducedMotion();
    }

    /** Whether the window in focus of the Workspace in front is full screen; false on Home. */
    public boolean frontFullScreen() {
        return isWorkspaceInFront() && mStack.fullScreenWindow(currentLevel()) != null;
    }

    /**
     * Makes the window in focus of the Workspace in front take the whole room (the layout stays as
     * it was under it), or gives the room back. False on Home, with no window in focus, or when it
     * already is so.
     */
    public boolean setFrontFullScreen(boolean fullScreen) {
        if (mDestroyed || !isWorkspaceInFront()) return false;
        TilingWindow current = mStack.fullScreenWindow(currentLevel());
        long id = fullScreen ? mStack.focusedWindowId() : current == null ? TilingStack.NO_WINDOW : current.id();
        if (id == TilingStack.NO_WINDOW || !mStack.setFullScreen(id, fullScreen)) return false;
        if (mView.isResizingGap()) endDragOnChange();
        focusChanged();
        return true;
    }

    /**
     * The focused Float shows on every Workspace, or (pinned already) only on its own place again.
     * False when the focused window is a tile, or nothing is focused.
     */
    public boolean toggleFrontPin() {
        if (mDestroyed) return false;
        long id = mStack.focusedWindowId();
        TilingWindow window = id == TilingStack.NO_WINDOW ? null : mStack.window(id);
        if (window == null || !window.isFloat()) return false;
        if (!mStack.setPinned(id, !window.isPinned())) return false;
        focusChanged();
        return true;
    }

    /**
     * Home's pages changed (one added or gone) or another came to rest in front: the stack keeps
     * a page per Home page, and the Floats of the page in front show.
     */
    public void onHomePagesChanged() {
        if (mDestroyed || !mHasHome) return;
        boolean changed = syncHomePages();
        changed |= syncHomePage();
        if (changed) focusChanged();
    }

    /**
     * The stack's Home pages follow Home's by id: a page removed or moved anywhere keeps every
     * other page's Floats on their own page ({@link TilingStack#setHomePages}). True when they moved.
     */
    private boolean syncHomePages() {
        if (!mHasHome) return false;
        List<Integer> ids = mHost.homePageIds();
        if (ids.isEmpty() || ids.equals(mStack.homePageIds())) return false;
        mStack.setHomePages(ids);
        return true;
    }

    /**
     * A tap on Home beside its Floats (v1's float layer heard it and let the focus go): the
     * Float that had it keeps none, so nothing gives it back until it is pressed again.
     */
    public void onTapBesideHomeFloats() {
        if (mDestroyed || isWorkspaceInFront()) return;
        if (mStack.clearHomeFocus()) scheduleSave();
    }

    /** On Home, the stack's Home page follows the one Home shows; true when it moved. */
    private boolean syncHomePage() {
        if (isWorkspaceInFront() || mStack.homePageCount() == 0) return false;
        int page = Math.max(0, Math.min(mHost.homePageInFront(), mStack.homePageCount() - 1));
        if (mStack.current().homePage() == page) return false;
        return mStack.goTo(Place.home(page));
    }

    /** Full screen on, or off; false on Home or with no window in focus. */
    public boolean toggleFrontFullScreen() {
        return setFrontFullScreen(!frontFullScreen());
    }

    // ---- saved Workspaces (#431) ------------------------------------------------------------------

    /**
     * Whether this desktop started in a new process (the launcher's start after a reboot, an update
     * or a crash), not as an activity recreated in the same one: saved Workspaces marked Open at
     * start load only then.
     */
    public boolean startedCold() {
        return mStartedCold;
    }

    /** The name of the Workspace in front; null on Home or when it has none. */
    @Nullable
    public String frontName() {
        TilingWorkspace workspace = isWorkspaceInFront() ? mStack.workspace(currentLevel()) : null;
        if (workspace != null && workspace.isDisplayPlace())
            return mView.getContext().getString(com.termux.R.string.display_place_name);
        return workspace == null ? null : workspace.name();
    }

    /**
     * The Workspace in front as a saved Workspace, as it stands: its layout as laid out, its
     * shells' directories now and the catalogue key of each Linux app the launcher launched.
     * Null on Home and for an empty Workspace.
     */
    @Nullable
    public SavedWorkspace frontAsSaved() {
        if (mDestroyed || !isWorkspaceInFront()) return null;
        int number = currentLevel();
        writeIntoStack(number);
        TilingWorkspace workspace = mStack.workspace(number);
        if (workspace == null) return null;
        Map<Long, String> keys = new HashMap<>();
        SavedLinuxApps apps = mHost.savedLinuxApps();
        for (TilingWindow window : workspace.windows()) {
            Long linuxId = mLinux.get(window.id());
            String key = linuxId == null || apps == null ? null : apps.launchKey(linuxId);
            if (key == null) key = mRelaunch.keyOf(window.id());
            if (key != null && !key.isEmpty()) keys.put(window.id(), key);
        }
        return SavedWorkspace.of(mStack, number, keys);
    }

    /** Whether this desktop's activity is still alive. */
    public boolean isLive() {
        return !mDestroyed;
    }

    /**
     * The Workspace holding window {@code windowId} was saved as {@code name}, saved Workspace
     * {@code savedId}: it takes the name and the mark. False when no Workspace holds the window.
     */
    public boolean nameWorkspaceOf(long windowId, @NonNull String name, @Nullable String savedId) {
        Place place = mDestroyed ? null : mStack.placeOf(windowId);
        if (place == null || place.isHome() || !mStack.renameWorkspace(place.workspaceNumber(), name)) return false;
        mStack.setSavedId(place.workspaceNumber(), savedId);
        focusChanged();
        return true;
    }

    /**
     * Whether a Workspace of the stack is {@code saved}'s (saved as it or loaded from it); a saved
     * Workspace written without an id is known by its name {@code name}.
     */
    public boolean holdsSaved(@NonNull SavedWorkspace saved, @NonNull String name) {
        for (int number = 1; number <= mStack.workspaceCount(); number++) {
            TilingWorkspace workspace = mStack.workspace(number);
            if (workspace == null) continue;
            if (saved.id() != null ? saved.id().equals(workspace.savedId()) : name.equals(workspace.name())) return true;
        }
        return false;
    }

    /**
     * Saved Workspace {@code savedId} was renamed from {@code from} to {@code to}: each Workspace of
     * it that still carries the old name takes the new one. A Workspace the user renamed keeps its own.
     */
    public void savedRenamed(@Nullable String savedId, @NonNull String from, @NonNull String to) {
        if (mDestroyed || savedId == null) return;
        boolean changed = false;
        for (int number = 1; number <= mStack.workspaceCount(); number++) {
            TilingWorkspace workspace = mStack.workspace(number);
            if (workspace != null && savedId.equals(workspace.savedId()) && from.equals(workspace.name())) {
                changed |= mStack.renameWorkspace(number, to);
            }
        }
        if (changed) focusChanged();
    }

    /**
     * Loads {@code saved} as a new Workspace named {@code name}, before the waiting one: its shells
     * start in their directories as they are drawn, its Linux apps are launched again and each
     * window they open goes into its saved window ({@link LinuxRelaunch}); a Linux app that
     * cannot be launched, or never opens a window, leaves its window closed. With {@code goThere}
     * the desktop goes to it, else the place in front stays. False when nothing was loaded.
     */
    public boolean loadSaved(@NonNull SavedWorkspace saved, @Nullable String name, boolean goThere) {
        if (mDestroyed) return false;
        if (mView.isResizingGap()) endDragOnChange();
        int before = currentLevel();
        SavedWorkspace.Loaded loaded = saved.loadInto(mStack, name);
        if (loaded == null) return false;
        SavedLinuxApps apps = mHost.savedLinuxApps();
        List<Long> relaunched = new ArrayList<>();
        for (SavedWorkspace.Relaunch app : loaded.linux) {
            if (apps != null) {
                mRelaunch.await(app.windowId, app.appId, app.key);
                relaunched.add(app.windowId);
            } else {
                // No Linux windows here: nothing can open again in it.
                Logger.logWarn(LOG_TAG, "No Linux windows to launch " + app.appId + " again into");
                mStack.close(app.windowId, landingOnClose(app.windowId));
            }
        }
        if (apps != null && !loaded.linux.isEmpty()) apps.relaunch(loaded.linux, LIVE_ANSWER);
        armRelaunchBackstop(relaunched);
        long first = TilingStack.NO_WINDOW;
        for (long id : loaded.ids.values()) {
            if (mStack.window(id) != null) {
                first = id;
                break;
            }
        }
        if (first == TilingStack.NO_WINDOW) {
            if (currentLevel() != before) placeChanged();
            return false;
        }
        if (goThere) {
            Place place = mStack.placeOf(first);
            if (place != null) mStack.goTo(place);
        }
        Logger.logInfo(LOG_TAG, "Loaded a saved Workspace as " + mStack.placeOf(first) + " with "
            + loaded.ids.size() + " windows, " + relaunched.size() + " Linux apps to launch again");
        if (goThere || currentLevel() != before) placeChanged();
        else focusChanged();
        return true;
    }

    /** A relaunch found its app and launched it from catalogue key {@code key}: its window is claimed by it. */
    void relaunchLaunched(long windowId, @NonNull String key) {
        if (mDestroyed || !mRelaunch.isWaiting(windowId)) return;
        mRelaunch.await(windowId, mRelaunch.appIdOf(windowId), key);
    }

    /** A relaunch found no app to launch: its tile closes at once, saying so. */
    void relaunchNotFound(long windowId) {
        if (mDestroyed || !mRelaunch.isWaiting(windowId)) return;
        TilingWindow window = mStack.window(windowId);
        String app = window == null ? null : window.name();
        if (app == null || app.trim().isEmpty()) app = window == null || window.appId() == null ? "" : window.appId();
        Logger.logWarn(LOG_TAG, "No Linux app " + app + " to launch again for a saved Workspace");
        closeWindow(windowId);
        AppNotice.show(mView.getContext(), mView.getContext().getString(R.string.saved_workspace_app_not_found,
            app.isEmpty() ? mView.getContext().getString(R.string.control_bar_kind_linux_app) : app));
    }

    /** Window {@code waiting} (a relaunch's, or none) shows Linux host window {@code linuxId}; false for none. */
    private boolean slotRelaunched(long waiting, long linuxId, @Nullable String name) {
        if (waiting == TilingStack.NO_WINDOW || mStack.window(waiting) == null) return false;
        mLinux.put(waiting, linuxId);
        if (name != null && !name.isEmpty()) mStack.renameWindow(waiting, name);
        focusChanged();
        return true;
    }

    private void armRelaunchBackstop(@NonNull List<Long> windows) {
        if (windows.isEmpty()) return;
        List<Long> copy = new ArrayList<>(windows);
        mHandler.postDelayed(() -> relaunchBackstop(copy), LINUX_RELAUNCH_BACKSTOP_MS);
    }

    /** Loaded Linux windows whose apps did not open in time close. */
    private void relaunchBackstop(@NonNull List<Long> windows) {
        if (mDestroyed) return;
        for (long id : windows) {
            if (!mRelaunch.isWaiting(id)) continue;
            Logger.logWarn(LOG_TAG, "A saved Workspace's Linux app did not open in "
                + LINUX_RELAUNCH_BACKSTOP_MS + " ms; its window closes");
            closeWindow(id);
        }
    }

    // ---- the activity's moments ------------------------------------------------------------------

    /** The service is there: shells still running come back into their windows. */
    public void onServiceConnected() {
        render();
    }

    /** The start has settled ({@link Host#shellsReady}): windows without a shell get one. */
    public void onShellsReady() {
        render();
    }

    // ---- the other kinds' windows (#419) ----------------------------------------------------------

    /**
     * The Linux windows host has window {@code linuxId} of app {@code appId}. A new one (the user
     * opened an app) opens as a window after the focused one, in front; one the host
     * {@code replayed} after a restart waits for the replay's end to slot back into its saved
     * window. A window already shown here stays where it is.
     */
    public void linuxWindowOpened(long linuxId, @Nullable String appId, @Nullable String name, boolean replayed) {
        linuxWindowOpened(linuxId, appId, name, replayed, false);
    }

    private void linuxWindowOpened(long linuxId, @Nullable String appId, @Nullable String name, boolean replayed,
                                   boolean deferred) {
        if (mDestroyed || windowOfLinux(linuxId) != TilingStack.NO_WINDOW) return;
        if (replayed && !mLinuxSettled) {
            mReplayed.add(new LinuxWindowReturn.Running(linuxId, appId));
            return;
        }
        // The window of an app a loaded saved Workspace launched again goes into its saved tile
        // (#431); only a relaunch's own window, never one the user opens.
        if (!mRelaunch.isEmpty()) {
            SavedLinuxApps apps = mHost.savedLinuxApps();
            String key = apps == null ? null : apps.claimRelaunched(linuxId);
            if (key == null && apps != null && !deferred) {
                // The runner may hear of the window just after this does: ask again after it.
                mHandler.post(() -> linuxWindowOpened(linuxId, appId, name, replayed, true));
                return;
            }
            if (key != null && slotRelaunched(mRelaunch.claim(appId, key), linuxId, name)) return;
        }
        WindowSpec spec = WindowSpec.linuxApp(appId == null ? "" : appId, name);
        if (replayed) {
            // Not asked for now: it joins the Workspace in front (else the waiting one) without moving there.
            mLinux.put(openQuietly(spec), linuxId);
            focusChanged();
            return;
        }
        // ADR 0055 §3: an empty Display place takes the app the user opens, full size; the next
        // ones are ordinary windows.
        if (openInDisplayPlace(spec, linuxId)) return;
        openInFront(spec, linuxId);
    }

    /**
     * The host's replay ended (or there is no host, so nothing will replay): each running app
     * slots back into its saved window, a saved window whose app is no longer running closes, and
     * an app no saved window takes joins as a new window.
     */
    public void linuxReplayEnded() {
        if (mDestroyed) return;
        if (mLinuxSettled && mReplayed.isEmpty()) return;
        List<LinuxWindowReturn.Saved> waiting = new ArrayList<>();
        for (Map.Entry<Long, Long> entry : mLinuxWaiting.entrySet()) {
            TilingWindow window = mStack.window(entry.getKey());
            if (window == null) continue;
            waiting.add(new LinuxWindowReturn.Saved(window.id(), window.appId(), entry.getValue()));
        }
        LinuxWindowReturn.Result result = LinuxWindowReturn.match(waiting, mReplayed);
        mLinuxWaiting.clear();
        mReplayed.clear();
        mLinuxSettled = true;
        for (Map.Entry<Long, Long> entry : result.returned.entrySet()) mLinux.put(entry.getValue(), entry.getKey());
        SavedLinuxApps apps = mHost.savedLinuxApps();
        for (LinuxWindowReturn.Running window : result.unclaimed) {
            // A relaunched app that came up while the launcher was away goes into its saved tile.
            String key = apps == null ? null : apps.claimRelaunched(window.linuxId);
            if (key == null && apps != null) key = apps.launchKey(window.linuxId);
            if (!mRelaunch.isEmpty() && slotRelaunched(mRelaunch.claim(window.appId, key), window.linuxId, null)) {
                continue;
            }
            mLinux.put(openQuietly(WindowSpec.linuxApp(window.appId, null)), window.linuxId);
        }
        int before = currentLevel();
        boolean closed = false;
        TilingWorkspace frontBefore = isWorkspaceInFront() ? mStack.workspace(before) : null;
        for (long id : result.gone) closed |= mStack.close(id, landingOnClose(id));
        boolean otherFront = frontBefore != null && mStack.workspace(currentLevel()) != frontBefore;
        if (closed && (currentLevel() != before || otherFront)) placeChanged();
        else focusChanged();
        Logger.logInfo(LOG_TAG, "Linux windows back: " + result.returned.size() + " returned, "
            + result.gone.size() + " gone, " + result.unclaimed.size() + " new");
    }

    /** The replay did not come in time ({@link #LINUX_REPLAY_BACKSTOP_MS}): the saved Linux windows stop waiting. */
    private void linuxReplayBackstop() {
        if (mLinuxSettled) return;
        Logger.logWarn(LOG_TAG, "No Linux windows replay in " + LINUX_REPLAY_BACKSTOP_MS + " ms; saved Linux windows close");
        linuxReplayEnded();
    }

    /**
     * Linux host window {@code linuxId}'s app id or name changed (an app that names itself after
     * it appears): its window keeps them, so the saved form matches it after a restart.
     */
    public void linuxWindowChanged(long linuxId, @Nullable String appId, @Nullable String name) {
        long id = windowOfLinux(linuxId);
        TilingWindow window = id == TilingStack.NO_WINDOW ? null : mStack.window(id);
        if (window == null) return;
        String app = appId == null ? "" : appId;
        boolean changed = false;
        if (!app.equals(window.appId() == null ? "" : window.appId())) changed |= mStack.setAppId(id, app);
        if (name != null && !name.equals(window.name())) changed |= mStack.renameWindow(id, name);
        if (changed) scheduleSave();
    }

    /**
     * Linux host window {@code linuxId}'s first and last row are each one solid opaque colour
     * ({@code top}, {@code bottom}: {@code 0xFFRRGGBB}) or not (0): the bar facing the row wears it
     * ({@link TitleBarJoin}). Told on a change; a window the desktop does not show is remembered
     * until it does.
     */
    public void linuxEdgeRows(long linuxId, int top, int bottom) {
        if (mDestroyed) return;
        if (top == 0 && bottom == 0) {
            mLinuxEdges.remove(linuxId);
        } else {
            int[] edges = mLinuxEdges.get(linuxId);
            if (edges == null) mLinuxEdges.put(linuxId, new int[] {top, bottom});
            else {
                edges[0] = top;
                edges[1] = bottom;
            }
        }
        long id = windowOfLinux(linuxId);
        TilingDesktopView.WindowFrame frame = id == TilingStack.NO_WINDOW ? null : mView.frameOf(id);
        if (frame != null) frame.setLinuxEdgeRows(top, bottom);
    }

    /** The Linux host window ids this desktop's windows show. */
    @NonNull
    public java.util.Collection<Long> linuxWindowIds() {
        return new ArrayList<>(mLinux.values());
    }

    /** Linux host window {@code linuxId} is gone (its app closed it or ended): its window closes. */
    public void linuxWindowGone(long linuxId) {
        mLinuxEdges.remove(linuxId);
        long id = windowOfLinux(linuxId);
        if (id != TilingStack.NO_WINDOW) closeWindow(id);
    }

    /**
     * Every Linux window the host showed is gone (it stopped or died): their windows close. Saved
     * windows still waiting for a replay keep waiting.
     */
    public void linuxWindowsGone() {
        mLinuxEdges.clear();
        for (long id : new ArrayList<>(mLinux.keySet())) closeWindow(id);
    }

    /** Goes to the window showing Linux host window {@code linuxId}; false when none does. */
    public boolean showLinuxWindow(long linuxId) {
        long id = windowOfLinux(linuxId);
        if (id == TilingStack.NO_WINDOW) return false;
        goToWindow(id);
        return true;
    }

    /** Whether a Linux window is open whose host window id {@code hostIds} accepts, in any place. */
    public boolean hasLinuxApp(@NonNull java.util.function.LongPredicate hostIds) {
        return linuxAppWindow(hostIds) != TilingStack.NO_WINDOW;
    }

    /** Goes to the Linux window whose host window id {@code hostIds} accepts; false when none is open. */
    public boolean showLinuxApp(@NonNull java.util.function.LongPredicate hostIds) {
        long id = linuxAppWindow(hostIds);
        if (mDestroyed || id == TilingStack.NO_WINDOW) return false;
        goToWindow(id);
        return true;
    }

    /** The window showing a Linux host window {@code hostIds} accepts; the focused one when it does. */
    private long linuxAppWindow(@NonNull java.util.function.LongPredicate hostIds) {
        long focused = mStack.focusedWindowId();
        Long focusedHost = mLinux.get(focused);
        if (focusedHost != null && hostIds.test(focusedHost)) return focused;
        for (Map.Entry<Long, Long> entry : mLinux.entrySet()) {
            if (hostIds.test(entry.getValue()) && mStack.window(entry.getKey()) != null) return entry.getKey();
        }
        return TilingStack.NO_WINDOW;
    }

    /** Whether a terminal window is open, in any place. */
    public boolean hasTerminal() {
        return mStack.firstOfKind(WindowKind.SHELL) != null;
    }

    /** Goes to a terminal window (the focused one when it is one); false when none is open. */
    public boolean showTerminal() {
        if (mDestroyed) return false;
        long focused = mStack.focusedWindowId();
        TilingWindow window = focused == TilingStack.NO_WINDOW ? null : mStack.window(focused);
        if (window != null && window.kind() == WindowKind.SHELL) {
            goToWindow(focused);
            return true;
        }
        TilingWindow first = mStack.firstOfKind(WindowKind.SHELL);
        if (first == null) return false;
        goToWindow(first.id());
        return true;
    }

    /**
     * A new terminal after the focused window that runs {@code command} (a Linux app that wants a
     * terminal) in its shell, which stays behind when it ends. The window is the current Workspace's.
     */
    public void newTerminalRunning(@NonNull java.util.List<String> command, @Nullable String title) {
        if (mDestroyed) return;
        mNextCommand = command;
        mNextTitle = title;
        try {
            openTerminal();
        } finally {
            mNextCommand = null;
            mNextTitle = null;
        }
    }

    /** A new terminal after the focused window (the Terminal entry's New window here). */
    public void newTerminalHere() {
        if (!mDestroyed) openTerminal();
    }

    /** A new terminal in the waiting Workspace, gone to (the Switcher's New Workspace pill). */
    public void openNewWorkspace() {
        if (mDestroyed) return;
        Place before = mStack.current();
        mStack.openInNewWorkspace(shellSpec(null));
        if (!before.equals(mStack.current())) placeChanged();
        else focusChanged();
    }

    /**
     * A new terminal running {@code command} in {@code cwd} (null: the focused terminal's
     * directory), titled {@code title} ({@code launcherctl window open} under Terl). Its shell is
     * started first, so a refusal (the terminal limit, shells not ready yet) inserts nothing and
     * answers null. With {@code focus} the window opens as a new terminal does (from Home in the
     * waiting Workspace, on a Workspace after the focused window) and is gone to; without it, it
     * opens where a window nobody asked for joins ({@link #quietPlace}) and the focus stays where it
     * was. With {@code stayBehind} false the window closes when the command exits.
     */
    @Nullable
    public TerminalSession openCommandTerminal(@NonNull java.util.List<String> command, @Nullable String cwd,
                                               @Nullable String title, boolean focus, boolean stayBehind) {
        if (mDestroyed || !mHost.shellsReady()) return null;
        String dir = cwd != null ? cwd : focusedShellDirectory();
        TerminalSession shell = mHost.createCommandShell(command, dir, title, stayBehind);
        if (shell == null) return null;
        long id;
        if (focus) {
            Place before = mStack.current();
            id = openTiled(WindowSpec.shell(dir));
            mShells.put(id, shell.mHandle);
            if (!before.equals(mStack.current())) placeChanged();
            else focusChanged();
        } else {
            long kept = mStack.focusedWindowId();
            Place keptPlace = kept == TilingStack.NO_WINDOW ? null : mStack.placeOf(kept);
            id = openQuietly(WindowSpec.shell(dir));
            mShells.put(id, shell.mHandle);
            // The focus stays with the window that had it, where that window still stands.
            if (keptPlace != null && keptPlace.equals(mStack.placeOf(id))) mStack.focusWindow(kept);
            focusChanged();
        }
        return shell;
    }

    /** The focused terminal's directory, or null for the home directory. */
    @Nullable
    private String focusedShellDirectory() {
        long focused = mStack.focusedWindowId();
        TilingWindow window = focused == TilingStack.NO_WINDOW ? null : mStack.window(focused);
        if (window == null || window.kind() != WindowKind.SHELL) return null;
        TerminalSession shell = shellOf(focused);
        return shell != null ? shell.getCwd() : window.workingDirectory();
    }

    /**
     * A new terminal as a Float of the place in front (the Terminal entry's New float here): on a
     * Home page a Float of that page, on a Workspace a Float over its tiles; focused, the place
     * staying in front.
     */
    public void newFloatHere() {
        if (mDestroyed) return;
        long id = mStack.openIn(mStack.current(), WindowSpec.shell(focusedShellDirectory()), true);
        mStack.focusWindow(id);
        focusChanged();
    }

    /** Every window of the stack (each Workspace's, then each Home page's Floats), for the local API. */
    @NonNull
    public List<TilingWindow> windows() {
        return allWindows();
    }

    /** Where window {@code windowId} stands; null when there is none. */
    @Nullable
    public Place placeOfWindow(long windowId) {
        return mStack.placeOf(windowId);
    }

    /**
     * {@code listener} hears once each time the windows come to rest after moving without a
     * layout (a move between places, a column strip's slide): edit mode measures its outlines
     * again (round 5 review P2-3). Null stops.
     */
    public void setRestListener(@Nullable Runnable listener) {
        mView.setRestListener(listener);
    }

    /** A window as it stands on screen, its name with it: edit mode's outlines (round 5). */
    public interface WindowOnScreen {
        void window(@NonNull String name, int left, int top, int right, int bottom, float radiusPx);
    }

    /**
     * Each window of the place in front as it stands on screen (screen px), with its corner and
     * its name: the Workspace's windows and Floats, the pinned Floats and Home's where they show.
     */
    public void forEachWindowOnScreen(@NonNull WindowOnScreen out) {
        // One window, one outline: an id found in two of the view's maps is told once.
        java.util.Set<Long> told = new java.util.HashSet<>();
        mView.forEachWindowOnScreen((id, left, top, right, bottom, radius) -> {
            if (!told.add(id)) return;
            String name = windowName(id);
            out.window(name == null ? "" : name, left, top, right, bottom, radius);
        });
    }

    /** What window {@code windowId} is called on its strip (its name, its shell's title, else its kind); null when gone. */
    @Nullable
    public String windowName(long windowId) {
        TilingWindow window = mStack.window(windowId);
        return window == null ? null : tabName(window);
    }

    /**
     * Go to Display: the Display place when the user added one, else the display window visited
     * last; false, going nowhere, when there is neither. It opens nothing.
     */
    public boolean goToDisplay() {
        if (mDestroyed) return false;
        int place = mStack.displayPlaceNumber();
        if (place > 0) return goToLevel(place);
        long window = mStack.lastDisplayWindow();
        if (window == TilingStack.NO_WINDOW) return false;
        goToWindow(window);
        return true;
    }

    /** Whether Go to Display has somewhere to go: a Display place, or a display window open. */
    public boolean hasDisplay() {
        return !mDestroyed && (mStack.displayPlaceNumber() > 0 || mStack.lastDisplayWindow() != TilingStack.NO_WINDOW);
    }

    /**
     * Goes to the X11 Display's window, opening it when there is none: in the Display place when
     * there is one (ADR 0055 §2: the display fills it, and one open elsewhere moves in), else after
     * the focused window.
     */
    public void openDisplay() {
        if (mDestroyed) return;
        TilingWindow existing = mStack.firstOfKind(WindowKind.DISPLAY);
        if (existing != null) {
            if (mStack.moveIntoDisplayPlace(existing.id())) {
                // It moved to another place (and may have emptied the one in front): the view goes there.
                mStack.focusWindow(existing.id());
                placeChanged();
                return;
            }
            goToWindow(existing.id());
            return;
        }
        if (openInDisplayPlace(WindowSpec.display(), LinuxWindowReturn.NO_LINUX_ID)) return;
        openInFront(WindowSpec.display(), LinuxWindowReturn.NO_LINUX_ID);
    }

    /**
     * Opens {@code spec} as the empty Display place's one window and goes there; false when there
     * is no place or it holds a window already.
     */
    private boolean openInDisplayPlace(@NonNull WindowSpec spec, long linuxId) {
        Place before = mStack.current();
        long id = mStack.openInDisplayPlace(spec);
        if (id == TilingStack.NO_WINDOW) return false;
        if (linuxId != LinuxWindowReturn.NO_LINUX_ID) mLinux.put(id, linuxId);
        if (!before.equals(mStack.current())) placeChanged();
        else focusChanged();
        return true;
    }

    /** Opens {@code spec} after the focused window and goes there (from Home: the waiting Workspace). */
    private void openInFront(@NonNull WindowSpec spec, long linuxId) {
        Place before = mStack.current();
        long id = openTiled(spec);
        if (linuxId != LinuxWindowReturn.NO_LINUX_ID) mLinux.put(id, linuxId);
        if (!before.equals(mStack.current())) placeChanged();
        else focusChanged();
    }

    /** Focuses window {@code id} and goes to its place. */
    private void goToWindow(long id) {
        int before = currentLevel();
        boolean wasHome = !isWorkspaceInFront();
        if (!mStack.focusWindow(id)) return;
        if (wasHome || currentLevel() != before) placeChanged();
        else focusChanged();
    }

    /** Opens {@code spec} in front as {@link TilingStack#open} does: a column right of the focused one. */
    private long openTiled(@NonNull WindowSpec spec) {
        return mStack.open(spec);
    }

    /** Opens {@code spec} where a window nobody asked for joins ({@link #quietPlace}), as {@link #openTiled} does. */
    private long openQuietly(@NonNull WindowSpec spec) {
        Place place = quietPlace();
        return mStack.openIn(place, spec, false);
    }

    /** A terminal cell's width and height in px, from a shown terminal, else the default font's. */
    @NonNull
    private float[] cellSize() {
        TerminalPaneController panes = mHost.panes();
        TerminalView view = panes == null ? null : panes.getActivePaneView();
        if (view != null && view.mRenderer != null && view.mRenderer.getFontWidth() > 0f) {
            return new float[] {view.mRenderer.getFontWidth(), view.mRenderer.getFontLineSpacing()};
        }
        return new float[] {DEFAULT_CELL_WIDTH_DP * mDensity, DEFAULT_CELL_HEIGHT_DP * mDensity};
    }

    /** Where a window nobody asked for joins: the Workspace in front, else the waiting one. */
    @NonNull
    private Place quietPlace() {
        return isWorkspaceInFront() ? mStack.current() : Place.workspace(mStack.workspaceCount());
    }

    /** A kind's content changed under its windows (the display's frame was rebuilt): they draw it again. */
    public void onContentChanged() {
        render();
    }

    /** The launcher pauses or stops: the saved form is written now. */
    public void onPause() {
        // Leaving for an Android app: the window in focus is taken at the next rest.
        pictureFront();
        saveNow();
    }

    /** The activity goes: the saved form is written; the shells keep running in the service. */
    public void onDestroy() {
        if (mDestroyed) return;
        saveNow();
        mDestroyed = true;
        withdrawRowActions();
        mPictures.release();
        if (sLive == this) sLive = null;
        mHandler.removeCallbacksAndMessages(null);
        // The windows' routes and the area budget go with the desktop: v1's glass is unbounded.
        com.termux.app.glass.GlassService glass = com.termux.app.glass.GlassService.of(mView);
        if (glass != null) {
            glass.setRoutes(GLASS_OWNER, Collections.<String, com.termux.app.glass.GlassRegistry.Routing>emptyMap());
            glass.setEffectAreaBudget(Long.MAX_VALUE);
        }
    }

    /**
     * A memory signal ({@code TRIM_MEMORY_*}, live window residency section 4.8): views beyond the
     * adjacent ring go, the warm count halves, and from RUNNING_LOW (and when the UI hides) every
     * place but the one in front lets its views go. Shells keep running.
     */
    public void onTrimMemory(int level) {
        if (mDestroyed || !GlassResidency.trim(level).any()) return;
        mResidency.trim(level);
        render();
    }

    /** The window is back in front after a trim: the rings are rebuilt around the place in front. */
    public void onResume() {
        if (mDestroyed) return;
        if (mResidency.resumed()) render();
    }

    /**
     * A gesture is predicted to land on {@code level} (a Workspace list row or an Overview row
     * under the finger, a fling's settle target): that place is warm ahead of it (live window
     * residency section 4.4). Cleared by {@link #clearExpectedLanding} or when a move settles.
     */
    public void expectLanding(int level) {
        if (mDestroyed || !mLandingLevels.add(level)) return;
        render();
    }

    /** No landing is predicted any more; places beyond the adjacent ring leave after their dwell. */
    public void clearExpectedLanding() {
        if (mDestroyed || mLandingLevels.isEmpty()) return;
        mLandingLevels.clear();
        render();
    }

    /** A navigation pan was let go with nowhere to settle: what it built is decided now, at rest. */
    @Override
    public void onNavigationReleased() {
        if (mDestroyed || !mPanning) return;
        mPanning = false;
        render();
    }

    /** A warm window's dwell ran out: a rest render lets it go, never mid-motion. */
    private void residencyRest() {
        if (mDestroyed) return;
        if (inGesture()) {
            mHandler.postDelayed(mResidencyRest, GlassResidency.DWELL_MS / 4);
            return;
        }
        render();
    }

    /**
     * A hosted float's shell ended on its own; true when it was one of this desktop's windows,
     * which then closes.
     */
    public boolean onHostedShellEnded(int hostedId) {
        if (!TilingHostedIds.isTilingWindow(hostedId)) return false;
        closeWindow(TilingHostedIds.windowId(hostedId));
        return true;
    }

    /**
     * A shell ended ({@code TerminalHost.onShellFinished}, before v1 drops anything). A parked
     * window's shell has no pane for v1's finish path to close, so its window closes here; a
     * shown window's closes through {@link #onHostedShellEnded}. True when it was a parked one.
     */
    public boolean onShellFinished(@NonNull TerminalSession shell) {
        long id = windowOfShell(shell);
        if (id == TilingStack.NO_WINDOW) return false;
        TerminalPaneController panes = mHost.panes();
        if (panes != null && panes.hostedFloatFor(TilingHostedIds.hostedId(id)) != null) return false;
        closeWindow(id);
        return true;
    }

    // ---- input -----------------------------------------------------------------------------------

    /** One of v1's tools ({@link TilingInput#forTool}); true when the stack took it. */
    public boolean onTool(@Nullable String tool) {
        // A number past the Workspaces there are, or a send with no window, is declined, not
        // taken silently: the caller says so (#439).
        // N is the Workspace shown as N: the Display place standing before it takes no number.
        int go = mStack.numberShownAs(TilingInput.workspaceToGo(tool));
        if (go != 0) {
            if (go > mStack.reachableCount()) return false;
            goTo(Place.workspace(go));
            return true;
        }
        int send = mStack.numberShownAs(TilingInput.workspaceToSendTo(tool));
        if (send != 0) return sendFrontWindowTo(send);
        // Pane N of the row in mark order, a hidden tab shown (2026-11-29); past the last, nothing.
        int pane = TilingInput.paneToGo(tool);
        if (pane != 0) {
            long id = isWorkspaceInFront()
                ? TilingInput.windowNumbered(mStack.workspace(currentLevel()), pane) : TilingStack.NO_WINDOW;
            return id != TilingStack.NO_WINDOW && focusWindow(id);
        }
        TilingInput.Command command = TilingInput.forTool(tool, isWorkspaceInFront());
        if (command == TilingInput.Command.NONE) return false;
        // Float and Pin say when they changed nothing, so a caller can tell (launcherctl, a binding).
        if (command == TilingInput.Command.FLOAT) return toggleFrontFloat();
        if (command == TilingInput.Command.PIN) return toggleFrontPin();
        run(command);
        return true;
    }

    /** The home press: Home in front. */
    public void home() {
        leaveNavigation();
        if (mStack.home()) placeChanged();
    }

    /** Start in changed: the next Home button press obeys it. */
    public void setStartIn(@Nullable HomePlacePolicy.StartIn startIn) {
        mStartIn = startIn != null ? startIn : HomePlacePolicy.StartIn.HOME;
    }

    /**
     * The Home button: to what Start in names home ({@link HomePlacePolicy}). {@code fromApp}, a
     * press coming back from another app, returns to the place left unless Workspace 1 is home.
     */
    public void homePress(boolean fromApp) {
        if (mDestroyed || (fromApp && !HomePlacePolicy.homeOnReturn(mStartIn, mHasHome))) return;
        leaveNavigation();
        if (mStack.homePress(mStartIn)) placeChanged();
    }

    /**
     * A Home press that closed an overlay: on to Workspace 1 when Start in = Workspace makes it
     * home ({@link HomePlacePolicy#homeAfterClose}); otherwise the place underneath stays.
     */
    public void homeAfterClose() {
        if (mDestroyed || !HomePlacePolicy.homeAfterClose(mStartIn, mHasHome)) return;
        leaveNavigation();
        if (mStack.homePress(mStartIn)) placeChanged();
    }

    /** Runs {@code command}; always true for a command the stack owns, moved or not. */
    public boolean run(@NonNull TilingInput.Command command) {
        if (mDestroyed) return false;
        switch (command) {
            case LEFT:
                moveFocus(Bays.LEFT);
                return true;
            case RIGHT:
                moveFocus(Bays.RIGHT);
                return true;
            case UP:
                moveFocus(Bays.UP);
                return true;
            case DOWN:
                moveFocus(Bays.DOWN);
                return true;
            case WORKSPACE_UP:
                stepPlace(-1);
                return true;
            case WORKSPACE_DOWN:
                stepPlace(1);
                return true;
            case SPLIT_OTHER:
                split(true);
                return true;
            case WIDTH_INCREASE:
            case WIDTH_DECREASE:
            case HEIGHT_INCREASE:
            case HEIGHT_DECREASE:
            case SIZE_NEXT:
            case SIZE_PREVIOUS:
            case MAXIMISE:
                resizeFront(command);
                return true;
            case FOCUS_FIRST:
            case FOCUS_LAST:
                if (isWorkspaceInFront() && mStack.focusEnd(command == TilingInput.Command.FOCUS_LAST)) focusChanged();
                return true;
            case POP_OUT:
                popOutFront();
                return true;
            case NEW_PANE:
                openTerminal();
                return true;
            case NEW_WINDOW:
                openTerminalBay();
                return true;
            case WINDOW_NEXT:
                stepFrontWindow(1);
                return true;
            case WINDOW_PREVIOUS:
                stepFrontWindow(-1);
                return true;
            case AUTO_TILE:
                toggleAutoTile();
                return true;
            case SPLIT:
                split();
                return true;
            case CLOSE:
                closeFocused();
                return true;
            case FLOAT:
                toggleFrontFloat();
                return true;
            case PIN:
                toggleFrontPin();
                return true;
            case TOGGLE_FULLSCREEN:
                toggleFrontFullScreen();
                return true;
            case MOVE_LEFT:
                moveFrontSideways(-1);
                return true;
            case MOVE_RIGHT:
                moveFrontSideways(1);
                return true;
            case MOVE_UP:
                moveFrontVertically(-1);
                return true;
            case MOVE_DOWN:
                moveFrontVertically(1);
                return true;
            case TAB:
                tabFrontWithNeighbour();
                return true;
            default:
                return false;
        }
    }

    // ---- navigation mode (#433) -----------------------------------------------------------------

    /** Whether navigation mode is on: windows take no input and one finger slides the stack. */
    public boolean isNavigating() {
        return mNavigating;
    }

    /** The bar's four-arrow button: navigation mode on, or off again. */
    public void toggleNavigation() {
        setNavigating(!mNavigating);
    }

    /** Leaves navigation mode (Back, the home press); false when it was not on. */
    public boolean leaveNavigation() {
        if (!mNavigating) return false;
        setNavigating(false);
        return true;
    }

    private void setNavigating(boolean on) {
        if (mDestroyed || mNavigating == on) return;
        mNavigating = on;
        mNavCentre = currentLevel();
        mPanning = false;
        mView.setNavigating(on);
        if (!on) {
            // Whatever the finger left mid-slide goes back to the place in front.
            mView.setMotionKind(StackMotion.kindFor(mHost.reducedMotion()));
            mView.moveTo(currentLevel(), true);
        }
        render();
    }

    /**
     * The level the live set follows: the place in front, or in navigation mode the place nearest
     * the view, so the places on either side of where it slides are ready.
     */
    private int liveCentre() {
        if (!mNavigating) return currentLevel();
        // A band of 0.75 of a level, not rounding's half: a finger hovering between two places
        // changes nothing (live window residency section 4.5).
        mNavCentre = GlassResidency.navigationCentre(mNavCentre, mView.position(), mHasHome ? 0 : 1,
            Math.max(mHasHome ? 0 : 1, mStack.reachableCount()));
        return mNavCentre;
    }

    @Override
    public void onNavigationMoved() {
        // Navigation mode's pan, or the Workspace cursor's sideways scroll over the chrome (its same pan).
        if (mDestroyed || !(mNavigating || mView.pointerPanning())) return;
        // A pan under the finger: renders build views, nothing is decided until it settles.
        mPanning = true;
        int centre = liveCentre();
        float scroll = mView.panScroll(centre);
        float half = viewport().width / 2f;
        boolean slidFar = !Float.isNaN(scroll)
            && (Float.isNaN(mNavRenderedScroll) || Math.abs(scroll - mNavRenderedScroll) > half);
        // Laid out again only when the view nears places or columns that hold no views yet.
        if (centre != mNavRenderedCentre || slidFar) render();
    }

    @Override
    public void onNavigationSettle(@NonNull NavigationSettle.Target target) {
        if (mDestroyed) return;
        mPanning = false;
        if (target.windowId != NavigationSettle.NO_WINDOW && mStack.window(target.windowId) != null) {
            mStack.focusWindow(target.windowId);
        } else if (target.level == 0) {
            mStack.goTo(Place.home(homePageEntered()));
        } else {
            mStack.goTo(Place.workspace(target.level));
        }
        // Always a move: the view may stand between places, or the strip beside its focus.
        placeChanged();
    }

    @Override
    public void onNavigationTap(int level, long windowId) {
        if (mDestroyed) return;
        mPanning = false;
        if (mStack.window(windowId) != null) mStack.focusWindow(windowId);
        mNavigating = false;
        mView.setNavigating(false);
        placeChanged();
    }

    @Override
    public void onNavigationDrop(long windowId, int level, @NonNull NavigationDrop.Drop drop) {
        if (mDestroyed) return;
        mPanning = false;
        if (mView.isResizingGap()) endDragOnChange();
        dropWindow(windowId, level, drop);
        // The view follows the window to where it landed, focused.
        if (mStack.window(windowId) != null) mStack.focusWindow(windowId);
        placeChanged();
    }

    boolean dropWindow(long windowId, int level, @NonNull NavigationDrop.Drop drop) {
        return WindowDrop.dropWindow(mStack, mBays, metrics(), windowId, level, drop);
    }

    @NonNull
    @Override
    public LandingPlan.Landing landingOf(long windowId, boolean fromHeader, boolean wholeGroup, int level,
                                         @NonNull NavigationDrop.Drop drop, int slot) {
        if (mDestroyed) return LandingPlan.Landing.HOME;
        // The drop's own code on a copy: the frame shown is the one the drop gives.
        return LandingPlan.plan(mStack, mBays, metrics(), shownRoom(viewport()), windowId, fromHeader, wholeGroup,
            level, drop, slot);
    }

    // ---- the view's listener ---------------------------------------------------------------------

    @Override
    public void onEdgeHold(@NonNull TilingInput.Zone zone) {
        if (zone.kind == TilingInput.Zone.Kind.EDGE) {
            holdOnGap(zone);
            return;
        }
        stepToward(zone.side);
    }

    private void stepToward(@NonNull BorderDrag.Border side) {
        switch (side) {
            case LEFT: run(TilingInput.Command.LEFT); break;
            case RIGHT: run(TilingInput.Command.RIGHT); break;
            case TOP: run(TilingInput.Command.UP); break;
            case BOTTOM: run(TilingInput.Command.DOWN); break;
            default: break;
        }
    }

    /**
     * A hold on an edge acts on it: the window beside it on the held side takes the focus; once it
     * has it, the hold goes on stepping that way.
     */
    private void holdOnGap(@NonNull TilingInput.Zone zone) {
        long target = edgeTarget(zone);
        if (target == Bays.NONE) return;
        if (target != mStack.focusedWindowId()) {
            if (mStack.focusWindow(target)) focusChanged();
        } else {
            stepToward(zone.side);
        }
    }

    /** The window on the held side of edge {@code zone} that touches it, or {@link Bays#NONE}. */
    private long edgeTarget(@NonNull TilingInput.Zone zone) {
        if (zone.kind != TilingInput.Zone.Kind.EDGE) return Bays.NONE;
        TilingDesktopView.Page page = isWorkspaceInFront() ? mView.pageAt(currentLevel()) : null;
        if (page == null || zone.column < 0 || zone.column >= page.mEdges.size()) return Bays.NONE;
        Bays.Edge edge = page.mEdges.get(zone.column);
        boolean firstSide = zone.side == BorderDrag.Border.LEFT || zone.side == BorderDrag.Border.TOP;
        long focused = mStack.focusedWindowId();
        if (edge.touches(focused) && edge.onFirstSide(focused) == firstSide) return focused;
        Bays.State state = mBays.get(mStack.workspace(currentLevel()));
        if (state == null) return Bays.NONE;
        long[] ids = state.bays.get(edge.bay).windows();
        // The nearest of that side: the last of the first side, the first of the second.
        long pick = Bays.NONE;
        for (long id : ids) {
            if (!edge.touches(id) || edge.onFirstSide(id) != firstSide) continue;
            pick = id;
            if (!firstSide) break;
        }
        return pick;
    }

    @Override
    public boolean canStep(@NonNull TilingInput.Zone zone) {
        if (zone.kind == TilingInput.Zone.Kind.EDGE) {
            long target = edgeTarget(zone);
            if (target == Bays.NONE) return false;
            return target != mStack.focusedWindowId() || canStep(zone.side);
        }
        return canStep(zone.side);
    }

    private boolean canStep(@NonNull BorderDrag.Border side) {
        TilingWorkspace workspace = isWorkspaceInFront() ? mStack.workspace(currentLevel()) : null;
        Bays.State state = workspace == null ? null : mBays.get(workspace);
        long id = mStack.focusedWindowId();
        int level = currentLevel();
        int direction;
        switch (side) {
            case TOP: direction = Bays.UP; break;
            case BOTTOM: direction = Bays.DOWN; break;
            case LEFT: direction = Bays.LEFT; break;
            case RIGHT: direction = Bays.RIGHT; break;
            default: return false;
        }
        long to = state == null || state.bayOf(id) < 0 ? Bays.EDGE
            : Bays.neighbour(state, id, direction, metrics(), mAxis, level);
        if (to == Bays.EDGE) {
            int step = mAxis.stepOf(direction, level);
            return step != 0 && canStepPlace(step);
        }
        return to != Bays.NONE;
    }

    @Override
    public void onWindowPressed(long windowId) {
        if (mDestroyed) return;
        TilingWindow window = mStack.window(windowId);
        Place place = mStack.placeOf(windowId);
        if (window == null || place == null) return;
        if (isWorkspaceInFront() && window.isPinned() && !place.equals(mStack.current())) {
            // A pinned Float of another place, used here: it is this Workspace's now, focused.
            int before = currentLevel();
            if (!mStack.moveWindow(windowId, mStack.current())) return;
            if (currentLevel() != before) placeChanged();
            else focusChanged();
            return;
        }
        if (mStack.focusedWindowId() == windowId) {
            // Focused already, but the keyboard may have gone back to Home meanwhile.
            applyFocus();
            return;
        }
        if (mStack.focusWindow(windowId)) focusChanged();
    }

    // ---- the row swipe (spec terl-tiling-rework decision 5) ----------------------------------------

    /**
     * Whether tile {@code windowId} of the Workspace in front is a terminal that gives a sideways
     * drag away ({@link com.termux.app.terminal.TerminalBodySwipe#yieldsSideways}): no selection, no
     * program tracking the mouse or asking for touch reports, not in mouse mode. A Linux app's
     * window, the Display and the Assistant keep their own swipes.
     */
    @Override
    public boolean terminalGivesSwipe(long windowId) {
        if (mDestroyed || !isWorkspaceInFront()) return false;
        TilingWindow window = mStack.window(windowId);
        if (window == null || window.kind() != WindowKind.SHELL || window.isFloat()) return false;
        TerminalPaneController panes = mHost.panes();
        TerminalView view = panes == null ? null : panes.getViewForSession(shellOf(windowId));
        if (view == null) return false;
        com.termux.terminal.TerminalEmulator emulator = view.mEmulator;
        return com.termux.app.terminal.TerminalBodySwipe.yieldsSideways(false, view.isSelectingText(),
            emulator != null && emulator.isMouseTrackingActive(),
            emulator != null && emulator.isTouchReportsMode(), view.isTouchMouseMode());
    }

    @Override
    public void onRowSwipeVisibility(@NonNull ScrollingLayoutPolicy.Layout layout, float scroll, float width) {
        if (mDestroyed) return;
        markAway(layout, scroll, width);
        tellScreenedAway();
    }

    /** Sets which of {@code layout}'s windows stand off screen with the row at {@code scroll}. */
    private void markAway(@NonNull ScrollingLayoutPolicy.Layout layout, float scroll, float width) {
        for (ScrollingLayoutPolicy.Placement placement : layout.placements) {
            if (TilingLivePolicy.screensAway(placement.left, placement.right, scroll, width) > 0f) {
                mAwayNow.add(placement.windowId);
            } else {
                mAwayNow.remove(placement.windowId);
            }
        }
    }

    @Override
    public boolean onTerminalSwipe(long windowId, int step) {
        return stepBay(windowId, step);
    }

    /**
     * The row moves one bay {@code step} (-1 left, 1 right) from tile {@code fromId}'s and the
     * window focused last there takes focus ({@link Bays#bayStep}); the row scrolls to it as for
     * any focus. False past the first or last bay, or for a window outside the bays.
     */
    public boolean stepBay(long fromId, int step) {
        if (mDestroyed || !isWorkspaceInFront()) return false;
        TilingWorkspace workspace = mStack.workspace(currentLevel());
        Bays.State state = workspace == null ? null : mBays.get(workspace);
        int level = currentLevel();
        long to = state == null ? Bays.NONE : Bays.bayStep(state, fromId, step, mAxis, level);
        // Beside, the swipe past Workspace 1's first window goes on to Home's last page.
        if (to == Bays.EDGE) return stepPlaceAsked(mAxis.stepOf(step < 0 ? Bays.LEFT : Bays.RIGHT, level));
        return to != Bays.NONE && focusWindow(to);
    }

    /**
     * Next and Previous window as a screen reader's actions on a tile's terminal: the row swipe
     * without a swipe. Given once per terminal view, withdrawn when its window floats and when the
     * desktop goes. The window is read from the view's shell when the action runs, so a view that
     * shows another shell since steps from that shell's window.
     */
    private void offerRowActions(@Nullable TerminalView view) {
        if (view == null || mRowActionViews.containsKey(view)) return;
        int next = ViewCompat.addAccessibilityAction(view,
            view.getContext().getString(R.string.tool_window_next), (v, args) -> rowActionStep(v, 1));
        int previous = ViewCompat.addAccessibilityAction(view,
            view.getContext().getString(R.string.tool_window_previous), (v, args) -> rowActionStep(v, -1));
        mRowActionViews.put(view, new int[] {next, previous});
    }

    private boolean rowActionStep(@NonNull View view, int step) {
        TerminalSession shell = view instanceof TerminalView ? ((TerminalView) view).getCurrentSession() : null;
        long id = shell == null ? TilingStack.NO_WINDOW : windowOfShell(shell);
        return id != TilingStack.NO_WINDOW && stepBay(id, step);
    }

    /** The terminal views given row actions, and the actions' ids. */
    @NonNull private final java.util.WeakHashMap<TerminalView, int[]> mRowActionViews = new java.util.WeakHashMap<>();

    private void withdrawRowActions(@Nullable TerminalView view) {
        int[] ids = view == null ? null : mRowActionViews.remove(view);
        if (ids == null) return;
        for (int id : ids) if (id != View.NO_ID) ViewCompat.removeAccessibilityAction(view, id);
    }

    private void withdrawRowActions() {
        for (Map.Entry<TerminalView, int[]> entry : mRowActionViews.entrySet()) {
            for (int id : entry.getValue()) if (id != View.NO_ID) ViewCompat.removeAccessibilityAction(entry.getKey(), id);
        }
        mRowActionViews.clear();
    }

    @Override
    public void onHomeMoved(float travel) {
        if (!mDestroyed) mHost.moveHome(travel);
    }

    /** Told where the stack stands as it moves, for the wallpaper's drift. */
    public interface StackWatcher {
        /**
         * The stack stands at {@code position} (a level: 0 Home, n Workspace n) between its top,
         * {@code firstLevel} (Home, or Workspace 1 without Home), and its last Workspace with
         * windows, {@code lastLevel} ({@code WallCanvas#stackPanPx}). Called as the stack slides
         * or settles, and when either end changes; only numbers are written.
         */
        void moveStack(float position, int firstLevel, int lastLevel);
    }

    @Nullable private StackWatcher mStackWatcher;
    private float mStackPosition;
    private int mStackFirstLevel;
    private int mStackLastLevel;

    /** Sets who is told where the stack stands; told at once where it stands now. */
    public void setStackWatcher(@Nullable StackWatcher watcher) {
        mStackWatcher = watcher;
        if (watcher != null && !mDestroyed) {
            watcher.moveStack(mStackPosition, mStackFirstLevel, mStackLastLevel);
        }
    }

    @Override
    public void onStackMoved(float position, int firstLevel, int lastLevel) {
        mStackPosition = position;
        mStackFirstLevel = firstLevel;
        mStackLastLevel = lastLevel;
        StackWatcher watcher = mStackWatcher;
        if (!mDestroyed && watcher != null) watcher.moveStack(position, firstLevel, lastLevel);
    }

    @Override
    public void onMoveSettled() {
        // The move landed: no landing is predicted any more.
        mLandingLevels.clear();
        // The pinned Floats rode the move to Home; at rest there they park.
        render();
    }

    @Override
    public void onFloatBoxChanged(long windowId, @NonNull FloatGeometry.Box box) {
        if (mDestroyed || !mStack.setFloatBox(windowId, box)) return;
        render();
        scheduleSave();
    }

    @Override
    public void onTabPressed(long windowId) {
        // The tab's window shows in its tile and takes the focus.
        focusWindow(windowId);
    }

    @Override
    public boolean onTabHeld(long windowId) {
        if (mDestroyed || mStack.window(windowId) == null) return false;
        // The hold picks the window up as navigation mode's long press does: the mode goes on.
        setNavigating(true);
        return mNavigating;
    }

    /** Window {@code windowId}'s card opened ({@code open}) or closed (#496): its pill wears the accent while open. */
    public void setWindowCardOpen(long windowId, boolean open) {
        if (mDestroyed) return;
        mView.setCardOpen(windowId, open);
    }

    @Override
    public void onWindowButton(long windowId, @NonNull TilingTabStrip.Button button,
                               @NonNull android.graphics.Rect anchor) {
        if (mDestroyed || mStack.window(windowId) == null) return;
        switch (button) {
            case MINIMISE:
                setWindowMinimised(windowId, true);
                break;
            case MAXIMISE:
                // Maximised is the focused window's: it comes in front first.
                focusWindow(windowId);
                toggleWindowMaximised(windowId);
                break;
            case FLOAT:
            case TILE:
                // The window floats over its tiles, or a Float tiles again; Home's windows are all Floats.
                if (focusWindow(windowId)) toggleFrontFloat();
                break;
            case RENAME:
                renameWindowAsked(windowId);
                break;
            case CLOSE:
            case CLOSE_TAB:
            default:
                // A window of the Workspace in front closes where it stands: focus, and with it
                // the keyboard, stays on the window typed in. A running program asks first.
                if (isWorkspaceInFront() && mStack.current().equals(mStack.placeOf(windowId))) closeAsked(windowId);
                else closeWindowAsked(windowId);
                break;
        }
    }

    @Override
    public void onTabSlid(long windowId, long besideId, boolean before) {
        if (mDestroyed || mStack.window(windowId) == null || mStack.window(besideId) == null) return;
        long shown = shownTabOf(windowId);
        int level = currentLevel();
        if (!mStack.joinTab(windowId, besideId, before)) return;
        // A reorder keeps the group's selection and focus (spec section 05).
        if (shown != TilingStack.NO_WINDOW) mStack.focusWindow(shown);
        afterRearrange(level);
    }

    @Override
    public void onTabMove(long windowId, int step) {
        TilingWindow window = mStack.window(windowId);
        if (mDestroyed || window == null) return;
        long neighbour = tabNeighbour(windowId, step);
        if (neighbour == TilingStack.NO_WINDOW) return;
        long shown = shownTabOf(windowId);
        int before = currentLevel();
        if (!mStack.joinTab(windowId, neighbour, step < 0)) return;
        // A reorder keeps the group's selection and focus (spec section 05).
        if (shown != TilingStack.NO_WINDOW) mStack.focusWindow(shown);
        afterRearrange(before);
    }

    @Override
    public void onTabDetach(long windowId) {
        separateWindow(windowId);
    }

    @Override
    public boolean onWindowMove(long windowId, @NonNull WindowMove move) {
        return runWindowMove(windowId, move);
    }

    /** The tab {@code step} places from {@code windowId} in its group; NO_WINDOW past either end. */
    private long tabNeighbour(long windowId, int step) {
        List<TilingWindow> group = groupOf(windowId);
        for (int i = 0; i < group.size(); i++) {
            if (group.get(i).id() != windowId) continue;
            int to = i + step;
            return to < 0 || to >= group.size() ? TilingStack.NO_WINDOW : group.get(to).id();
        }
        return TilingStack.NO_WINDOW;
    }

    /** The tab shown in {@code windowId}'s tile group; NO_WINDOW for a Float or a window on Home. */
    private long shownTabOf(long windowId) {
        return WindowDrop.shownTabOf(mStack, windowId);
    }

    /** The windows of {@code windowId}'s tile group, in order; empty for a Float or a window on Home. */
    @NonNull
    private List<TilingWindow> groupOf(long windowId) {
        return WindowDrop.groupOf(mStack, windowId);
    }

    @Override
    public void onHeaderDrop(long windowId, boolean wholeGroup, int level, @NonNull NavigationDrop.Drop drop,
                             int slot) {
        if (mDestroyed) return;
        mPanning = false;
        if (mView.isResizingGap()) endDragOnChange();
        // dropFromHeader leaves the focus where the spec puts it.
        dropFromHeader(windowId, wholeGroup, level, drop, slot);
        placeChanged();
    }

    /**
     * A tab ({@code windowId}) or a whole window (its group, {@code wholeGroup}) let go from a
     * header on the page of Workspace {@code level}: a tab drop goes in before tab {@code slot}
     * of the target's group (its count, or -1, appends), any other drop as {@link #dropWindow}.
     * A whole window lands as its first tab does and its other tabs join it, in order. False when
     * nothing changed.
     */
    @VisibleForTesting
    boolean dropFromHeader(long windowId, boolean wholeGroup, int level, @NonNull NavigationDrop.Drop drop,
                           int slot) {
        return WindowDrop.dropFromHeader(mStack, mBays, metrics(), windowId, wholeGroup, level, drop, slot);
    }

    @Override
    public void onTabCarryEnded() {
        // A carry begun from a tab ends back in the desktop's rest, not in the mode.
        if (mNavigating) setNavigating(false);
    }

    @Override
    public void onNewTerminalPressed() {
        openTerminal();
    }

    @Override
    public void onRoomChanged() {
        render();
    }

    @Override
    public void onGapDragBegin(@NonNull TilingInput.Zone zone) {
        clearGapDrag();
        TilingWorkspace workspace = isWorkspaceInFront() ? mStack.workspace(currentLevel()) : null;
        // A full-screen or maximised window stands over the edges: nothing there to drag.
        if (mDestroyed || workspace == null || zone.kind != TilingInput.Zone.Kind.EDGE
            || mStack.fullScreenWindow(currentLevel()) != null || maximisedOf(workspace) != TilingStack.NO_WINDOW) {
            return;
        }
        TilingDesktopView.Page page = mView.pageAt(currentLevel());
        Bays.State state = mBays.get(workspace);
        if (state == null || zone.column < 0 || zone.column >= page.mEdges.size()) return;
        mGapBase = state;
        mGapEdge = page.mEdges.get(zone.column);
        mGapWorkspace = workspace;
        mGapZone = zone;
        mGapDelta = 0f;
    }

    /**
     * The drag has moved {@code dx}, {@code dy} px from where the finger went down. Its first
     * movement chooses the window that changes, the one behind the finger, for the whole drag
     * ({@link Bays#beginDrag}); then the frames follow ({@link TilingDesktopView#previewGap}), moved
     * and cut without a layout, so no terminal grid or Linux app resizes until the finger lifts
     * (ADR 0019). Past its first movement nothing is allocated here.
     */
    @Override
    public void onGapDrag(@NonNull TilingInput.Zone zone, float dx, float dy) {
        if (mDestroyed || mGapBase == null || mGapEdge == null) return;
        if (mGapPlan == null) {
            float along = mGapEdge.horizontal ? dy : dx;
            if (along == 0f) return;
            Bays.Metrics metrics = metrics();
            mGapDrag = Bays.beginDrag(mGapBase, mGapEdge, along > 0f ? 1 : -1, metrics);
            mGapPlan = PushPreview.of(mGapDrag, mGapBase, metrics);
            mView.beginGapPreview(mGapPlan);
        }
        mGapDelta = mGapPlan.delta(dx, dy);
        mView.previewGap(mGapDelta);
    }

    /** Whether {@code workspace} no longer holds the windows the running edge drag began with. */
    private boolean windowsChanged(@NonNull TilingWorkspace workspace) {
        if (mGapBase == null) return false;
        Set<Long> now = new HashSet<>();
        for (long[] tile : Bays.tilesOf(workspace)) now.add(tile[0]);
        Set<Long> then = new HashSet<>();
        for (long id : mGapBase.windows()) then.add(id);
        return !now.equals(then);
    }

    /**
     * A window came or went mid-drag (or something else rearranged the Workspace): the drag ends
     * here and what it dragged is kept; the caller (or the next render) lays it out.
     */
    private void endDragOnChange() {
        mView.endGapDrag();
        commitGapDrag();
        scheduleSave();
    }

    /** Keeps what the running drag made: the push, or the new home. */
    private boolean commitGapDrag() {
        TilingWorkspace workspace = mGapWorkspace;
        Bays.Drag drag = mGapDrag;
        float d = mGapDelta;
        boolean committed = false;
        if (workspace != null && drag != null && d != 0f) {
            mBays.put(workspace, drag.to(d));
            committed = true;
        }
        clearGapDrag();
        return committed;
    }

    private void clearGapDrag() {
        mGapBase = null;
        mGapEdge = null;
        mGapDrag = null;
        mGapPlan = null;
        mGapZone = null;
        mGapDelta = 0f;
        mGapWorkspace = null;
    }

    /** The finger lifted: one layout lays the dragged frames out at their new sizes, and each resizes once. */
    @Override
    public void onGapDragEnd() {
        if (mGapPlan == null) {
            clearGapDrag();
            return;
        }
        if (!commitGapDrag()) {
            // Nothing moved: the frames go back where they stand.
            render();
            return;
        }
        render();
        scheduleSave();
    }

    /** A double tap on an edge's handle undoes its pushes; home stays where it is ({@link Bays#unpush}). */
    @Override
    public void onGapSnap(@NonNull TilingInput.Zone zone) {
        TilingWorkspace workspace = isWorkspaceInFront() ? mStack.workspace(currentLevel()) : null;
        if (mDestroyed || workspace == null || zone.kind != TilingInput.Zone.Kind.EDGE) return;
        Bays.State state = mBays.get(workspace);
        TilingDesktopView.Page page = mView.pageAt(currentLevel());
        if (state == null || zone.column < 0 || zone.column >= page.mEdges.size()) return;
        mBays.put(workspace, Bays.unpush(state, page.mEdges.get(zone.column)));
        render();
        scheduleSave();
    }

    // ---- moves -----------------------------------------------------------------------------------

    /**
     * Focus moves {@code direction} by the bays' shape ({@link Bays#neighbour}): inside the bay,
     * left or right on to the next bay, up or down past the bay's top or bottom to the place above
     * or below (Home at the top). On Home, or on a Float, the stack's own order moves it.
     */
    private void moveFocus(int direction) {
        TilingWorkspace workspace = isWorkspaceInFront() ? mStack.workspace(currentLevel()) : null;
        long id = mStack.focusedWindowId();
        Bays.State state = workspace == null ? null : mBays.get(workspace);
        TilingWindow window = id == TilingStack.NO_WINDOW ? null : mStack.window(id);
        if (state == null || window == null || window.isFloat() || state.bayOf(id) < 0) {
            if (mAxis.sideways()) {
                // Beside, sideways walks the stack's own focus order and, past its end, goes on
                // between Home and Workspace 1; up and down go between Workspaces: exactly what
                // canStep promises.
                int step = mAxis.stepOf(direction, currentLevel());
                boolean across = direction == Bays.LEFT || direction == Bays.RIGHT;
                if (across && isWorkspaceInFront()
                        && (direction == Bays.LEFT ? mStack.focusLeft() : mStack.focusRight())) {
                    focusChanged();
                } else if (step != 0) {
                    stepPlaceAsked(step);
                }
            } else if (direction == Bays.UP) {
                if (mStack.focusUp()) placeChanged();
            } else if (direction == Bays.DOWN) {
                if (mStack.focusDown()) placeChanged();
            } else if (isWorkspaceInFront() && (direction == Bays.LEFT ? mStack.focusLeft() : mStack.focusRight())) {
                focusChanged();
            }
            return;
        }
        long to = Bays.neighbour(state, id, direction, metrics(), mAxis, currentLevel());
        if (to == Bays.EDGE) {
            stepPlaceAsked(mAxis.stepOf(direction, currentLevel()));
        } else if (to != Bays.NONE && mStack.focusWindow(to)) {
            focusChanged();
        }
    }

    /**
     * Leader+Shift+left or right (round 3): the focused window trades places with its neighbour that
     * way, by the bays' shape, each keeping the other's size ({@link Bays#swap}).
     */
    private void moveFrontSideways(int step) {
        long id = mStack.focusedWindowId();
        TilingWorkspace workspace = isWorkspaceInFront() ? mStack.workspace(currentLevel()) : null;
        Bays.State state = workspace == null ? null : mBays.get(workspace);
        if (state == null || id == TilingStack.NO_WINDOW) return;
        if (mView.isResizingGap()) endDragOnChange();
        long other = Bays.neighbour(state, id, step < 0 ? Bays.LEFT : Bays.RIGHT, metrics(), mAxis, currentLevel());
        // Beside, the move past Workspace 1's first window is the move to Home.
        if (other == Bays.EDGE) {
            moveFrontToAdjacentWorkspace(step);
            return;
        }
        if (other < 0) return;
        mBays.put(workspace, Bays.swap(state, id, other));
        focusChanged();
    }

    private static int groupSize(@NonNull TilingWorkspace workspace, long windowId) {
        int g = groupIndexOf(workspace, windowId);
        return g < 0 ? 0 : workspace.groups().get(g).windows().size();
    }

    /** The focused window goes to the Workspace above ({@code -1}) or below and the view follows it. */
    private void moveFrontVertically(int step) {
        // Beside, Workspace 1 has nothing above it: Home stands to its left.
        if (mAxis.stepOf(step < 0 ? Bays.UP : Bays.DOWN, currentLevel()) == 0) return;
        moveFrontToAdjacentWorkspace(step);
    }

    /** The focused window goes to the Workspace before ({@code -1}) or after it and the view follows it. */
    private void moveFrontToAdjacentWorkspace(int step) {
        long id = mStack.focusedWindowId();
        Place here = mStack.current();
        if (!isWorkspaceInFront() || id == TilingStack.NO_WINDOW) return;
        int target = here.workspaceNumber() + step;
        if (target < 1 || target > mStack.workspaceCount()) return;
        int before = currentLevel();
        if (!mStack.moveWindow(id, Place.workspace(target))) return;
        mStack.focusWindow(id);
        afterRearrange(before);
    }

    /** The focused window goes to Workspace {@code number}, the view staying where it is (#439). */
    private boolean sendFrontWindowTo(int number) {
        long id = mStack.focusedWindowId();
        if (!isWorkspaceInFront() || id == TilingStack.NO_WINDOW
            || number > mStack.workspaceCount()) return false;
        moveWindow(id, Place.workspace(number));
        return true;
    }

    /** The focused window joins its neighbour's tab group, or leaves the one it is in (#439). */
    private void tabFrontWithNeighbour() {
        long id = mStack.focusedWindowId();
        if (!isWorkspaceInFront() || id == TilingStack.NO_WINDOW) return;
        int before = currentLevel();
        if (!mStack.toggleTab(id)) return;
        afterRearrange(before);
    }

    /** A new terminal after the focused window, in its directory; from Home in a new Workspace. */
    private void openTerminal() {
        openTerminal(null);
    }

    /** {@link #openTerminal()} in {@code cwd}; null takes the focused terminal's directory. */
    private void openTerminal(@Nullable String cwdOrNull) {
        Place before = mStack.current();
        openShellTile(cwdOrNull);
        if (!before.equals(mStack.current())) placeChanged();
        else focusChanged();
    }

    /**
     * Leader+Shift+Enter: a new terminal in a new full-screen bay right of the one in front
     * (ADR 0050), whatever Auto tile says; from Home a new window as ever.
     */
    private void openTerminalBay() {
        Place before = mStack.current();
        TilingWorkspace workspace = isWorkspaceInFront() ? mStack.workspace(currentLevel()) : null;
        Bays.Metrics metrics = workspace == null ? null : metrics();
        Bays.State bays = workspace == null ? null : baysOf(workspace, metrics);
        long opened = openShellTile(null);
        if (bays != null && opened != TilingStack.NO_WINDOW && mStack.workspace(currentLevel()) == workspace) {
            mBays.put(workspace, Bays.newBay(Bays.remove(bays, opened), opened));
        }
        if (!before.equals(mStack.current())) placeChanged();
        else focusChanged();
    }

    // ---- Auto tile (ADR 0050) --------------------------------------------------------------------

    /** Whether Workspace {@code number}'s Auto tile is on; true for no such Workspace (the default). */
    public boolean isAutoTile(int number) {
        TilingWorkspace workspace = mStack.workspace(number);
        return workspace == null || workspace.autoTile();
    }

    /**
     * Turns Workspace {@code number}'s Auto tile on or off (the Workspace menu's switch, leader+T):
     * on, new windows split the focused one; off, each opens a full-screen bay to the right. The
     * windows already open stay where they are. False for no such Workspace or no change.
     */
    public boolean setAutoTile(int number, boolean on) {
        if (mDestroyed) return false;
        TilingWorkspace workspace = mStack.workspace(number);
        if (workspace == null || workspace.autoTile() == on || !mStack.setAutoTile(number, on)) return false;
        focusChanged();
        return true;
    }

    /** Leader+T: the Workspace in front's Auto tile flips, with a short notice saying which. */
    private void toggleAutoTile() {
        if (!isWorkspaceInFront()) return;
        int number = currentLevel();
        boolean on = !isAutoTile(number);
        if (!setAutoTile(number, on)) return;
        AppNotice.show(mView.getContext(), on ? R.string.tiling_auto_tile_on : R.string.tiling_auto_tile_off);
    }

    /**
     * Opens a terminal tile in {@code cwd} (null takes the focused terminal's directory) right of
     * the focused window; nothing is laid out yet. Returns its id.
     */
    private long openShellTile(@Nullable String cwdOrNull) {
        return openTiled(shellSpec(cwdOrNull));
    }

    /** A shell in {@code cwdOrNull}, else in the focused terminal's directory. */
    @NonNull
    private WindowSpec shellSpec(@Nullable String cwdOrNull) {
        String cwd = cwdOrNull;
        long focused = mStack.focusedWindowId();
        TilingWindow window = focused == TilingStack.NO_WINDOW ? null : mStack.window(focused);
        if (cwd == null && window != null && window.kind() == WindowKind.SHELL) {
            TerminalSession shell = shellOf(focused);
            cwd = shell != null ? shell.getCwd() : window.workingDirectory();
        }
        return WindowSpec.shell(cwd);
    }

    /**
     * Closes the focused window and its shell, asking first as v1's pane close does when the
     * shell runs a program ({@link Host#confirmClose}); an idle or ended shell closes at once.
     */
    private void closeFocused() {
        if (!isWorkspaceInFront()) return;
        long id = mStack.focusedWindowId();
        if (id == TilingStack.NO_WINDOW) return;
        closeAsked(id);
    }

    /**
     * Closes window {@code id} (of the Workspace in front, or a Float on Home) and its shell, asking first as
     * {@link #closeFocused} does; focus stays where it is unless it was on this window.
     */
    private void closeAsked(long id) {
        TilingWindow window = mStack.window(id);
        if (window != null && window.kind() != WindowKind.SHELL) {
            TilingWindowContent content = mHost.content(window.kind());
            long contentId = contentIdOf(window);
            // A Linux window still waiting for its app has nothing to ask: it closes.
            boolean waiting = window.kind() == WindowKind.LINUX_APP && contentId == LinuxWindowReturn.NO_LINUX_ID;
            if (waiting || content == null || content.close(id, contentId)) closeWindow(id);
            return;
        }
        TerminalSession shell = shellOf(id);
        if (shell == null) {
            closeWindow(id);
            return;
        }
        mHost.confirmClose(shell, () -> {
            // The answer may come after the window went another way, or its shell changed.
            if (mDestroyed || mStack.window(id) == null || shellOf(id) != shell) return;
            TerminalPaneController panes = mHost.panes();
            TerminalPaneController.Window hosted = panes == null ? null
                : panes.hostedFloatFor(TilingHostedIds.hostedId(id));
            closeWindow(id, hosted);
            mHost.killShell(shell);
        });
    }

    /**
     * Closes shell window {@code id} at once, asking nothing, its shell killed with it (the local
     * API's window close, whose caller opened it): the window leaves the stack whether or not its
     * shell has a process yet. True when the window is gone.
     */
    public boolean closeShellWindowNow(long id) {
        TilingWindow window = mStack.window(id);
        if (mDestroyed || window == null || window.kind() != WindowKind.SHELL) return false;
        TerminalSession shell = shellOf(id);
        TerminalPaneController panes = mHost.panes();
        TerminalPaneController.Window hosted = panes == null ? null
            : panes.hostedFloatFor(TilingHostedIds.hostedId(id));
        closeWindow(id, hosted);
        if (shell != null) mHost.killShell(shell);
        return mStack.window(id) == null;
    }

    /**
     * Takes window {@code id} out of the stack. An emptied Workspace above the one in front goes
     * and renumbers it, so the view follows the level in front whenever it moved.
     */
    private void closeWindow(long id) {
        closeWindow(id, null);
    }

    /**
     * {@link #closeWindow(long)}, letting go of the window's shell float {@code hosted} once the
     * stack has closed it: a shell that takes focus takes the float's focus first. Whatever comes
     * next (a shell, a Linux or Display window, nothing), the float leaving is a close, never
     * focus let go: the keyboard stays as it was (the keyboard model, 2026-12-03).
     */
    private void closeWindow(long id, @Nullable TerminalPaneController.Window hosted) {
        mShells.remove(id);
        mPictures.drop(id);
        TilingWindow window = mStack.window(id);
        if (window != null && window.kind() != WindowKind.SHELL) letContentGo(window);
        Long closedLinux = mLinux.remove(id);
        if (closedLinux != null) mLinuxEdges.remove(closedLinux);
        mLinuxWaiting.remove(id);
        mRelaunch.forget(id);
        mSizeStep.remove(id);
        int before = currentLevel();
        TilingWorkspace frontBefore = isWorkspaceInFront() ? mStack.workspace(before) : null;
        boolean closed = mStack.close(id, landingOnClose(id));
        if (hosted != null) letHostedGo(hosted);
        if (!closed) return;
        // A Workspace that went may leave its number to another: the view then shows a new place.
        boolean otherFront = frontBefore != null && mStack.workspace(currentLevel()) != frontBefore;
        if (currentLevel() != before || otherFront) placeChanged();
        else focusChanged();
    }

    /**
     * Removes a closed window's shell float, handing its focus to the shell in focus now; with
     * another kind next, the pane controller hears the float's focus closed, not released.
     */
    private void letHostedGo(@NonNull TerminalPaneController.Window hosted) {
        TerminalPaneController panes = mHost.panes();
        if (panes == null) return;
        if (panes.focusedHomeFloat() == hosted) {
            long next = frontFocusedWindowId();
            TerminalPaneController.Window heir = next == TilingStack.NO_WINDOW ? null
                : panes.hostedFloatFor(TilingHostedIds.hostedId(next));
            if (heir != null && heir != hosted && panes.isHostedFloatInSlot(heir)) panes.focusHomeFloat(heir);
        }
        panes.removeWindow(hosted);
    }

    /**
     * The window that takes focus when {@code id}, the only window of its bay, closes: the bay
     * visited last, else the one beside it ({@link Bays#landingAfterClose}); {@link TilingStack#NO_WINDOW}
     * when the stack's neighbour rule decides (the bay holds others, a Float, a tab with company).
     */
    private long landingOnClose(long id) {
        Place place = mStack.placeOf(id);
        TilingWindow window = mStack.window(id);
        if (place == null || place.isHome() || window == null || window.isFloat() || window.isMinimised())
            return TilingStack.NO_WINDOW;
        TilingWorkspace workspace = mStack.workspace(place.workspaceNumber());
        int g = workspace == null ? -1 : groupIndexOf(workspace, id);
        if (g < 0 || sharesTabLeaf(workspace.groups().get(g))) return TilingStack.NO_WINDOW;
        Bays.Metrics metrics = metrics();
        if (metrics.width <= 0 || metrics.height <= 0) return TilingStack.NO_WINDOW;
        Bays.State state = baysOf(workspace, metrics);
        mBays.put(workspace, state);
        long landing = Bays.landingAfterClose(state, id);
        return landing == Bays.NONE ? TilingStack.NO_WINDOW : landing;
    }

    /** A tab group with company shares one bay leaf; a stack's members each hold a leaf of their own. */
    private static boolean sharesTabLeaf(@NonNull TileGroup group) {
        return group.mode() == TileGroup.Mode.TABS && group.windows().size() > 1;
    }

    private void focusChanged() {
        noteFocusForPictures();
        render();
        scheduleSave();
    }

    private void placeChanged() {
        Place front = mStack.current();
        if (!front.isHome()) mLastWorkspace = front.workspaceNumber();
        noteFocusForPictures();
        // Home sets the trackpad aside; a Workspace in front resumes it.
        applyTrackpadMode();
        CommitListener commits = mCommitListener;
        if (commits != null) commits.frontCommitted(mStack.current());
        mView.setMotionKind(StackMotion.kindFor(mHost.reducedMotion()));
        mView.moveTo(currentLevel(), true);
        render();
        scheduleSave();
    }

    // ---- window pictures (Terl spec B) ----------------------------------------------------------

    /** A place's ordinal for the pictures' distance from the front: Home 0, a Workspace its number. */
    private static int pictureOrdinal(@NonNull Place place) {
        return place.isHome() ? 0 : place.workspaceNumber();
    }

    /** Focus moved: the window it left is taken at the next rest. */
    private void noteFocusForPictures() {
        long now = frontFocusedWindowId();
        if (mPictureLast != TilingStack.NO_WINDOW && mPictureLast != now) {
            // Leaving its place, the window is taken at once, before it is parked; moving focus
            // within a place leaves it on screen, so it waits for a rest.
            if (mPictureLastPlace != pictureOrdinal(mStack.current())) {
                mPictures.leaving(mPictureLast, mPictureLastPlace);
            } else {
                mPictures.left(mPictureLast, mPictureLastPlace);
            }
        }
        mPictureLast = now;
        mPictureLastPlace = pictureOrdinal(mStack.current());
    }

    /** Window {@code windowId}'s picture, or null for its schematic card. */
    @Nullable
    public android.graphics.Bitmap pictureOf(long windowId) {
        return mPictures.get(windowId);
    }

    /** The Switcher or Overview opened: the windows on screen are taken, one per frame. */
    public void pictureVisible() {
        if (mDestroyed || !isWorkspaceInFront()) return;
        int place = pictureOrdinal(mStack.current());
        for (TilingWindow window : frontWindows()) {
            if (!window.isMinimised()) mPictures.visible(window.id(), place);
        }
    }

    /** The launcher is leaving for an Android app: the window in focus is taken. */
    public void pictureFront() {
        if (mDestroyed) return;
        mPictures.left(frontFocusedWindowId(), pictureOrdinal(mStack.current()));
    }

    /** The system asked for memory at {@code level}: the pictures trim to it. */
    public void trimPictures(int level) {
        mPictures.trim(level);
    }

    // ---- rendering -------------------------------------------------------------------------------

    /**
     * Lays the live Workspaces' windows into their pages, gives each live window its shell and
     * parks the rest, then hands the keyboard to the focused window of the place in front.
     */
    private void render() {
        if (mDestroyed) return;
        // A listener the pass calls can ask for another (the top bar's band): it runs after this one.
        if (mRendering) {
            mRenderAgain = true;
            return;
        }
        mRendering = true;
        try {
            do {
                mRenderAgain = false;
                renderOnce();
            } while (mRenderAgain && !mDestroyed);
        } finally {
            mRendering = false;
        }
        tellDisplayOpen();
    }

    @Nullable private java.util.function.Consumer<Boolean> mDisplayOpenListener;
    @Nullable private Boolean mDisplayOpenTold;

    /** Who hears whether Go to Display has somewhere to go ({@link #hasDisplay}), told now and on each change. */
    public void setDisplayOpenListener(@Nullable java.util.function.Consumer<Boolean> listener) {
        mDisplayOpenListener = listener;
        mDisplayOpenTold = null;
        tellDisplayOpen();
    }

    private void tellDisplayOpen() {
        java.util.function.Consumer<Boolean> listener = mDisplayOpenListener;
        if (listener == null) return;
        boolean open = hasDisplay();
        if (mDisplayOpenTold != null && mDisplayOpenTold == open) return;
        mDisplayOpenTold = open;
        listener.accept(open);
    }

    private boolean mRendering;
    private boolean mRenderAgain;

    private void renderOnce() {
        // A page moved on Home tells no one: its Floats follow it here.
        syncHomePages();
        syncHomePage();
        ScrollingLayoutPolicy.Viewport viewport = viewport();
        int current = currentLevel();
        int count = mStack.workspaceCount();
        int liveCentre = liveCentre();
        // The view slides between the Workspaces with windows: the empty one waiting at the end is out of reach.
        mView.setLevelBounds(mHasHome ? 0 : 1, mStack.reachableCount(), mStack.lastOccupiedWorkspace());
        int oneNumber = mStack.workspaceOneNumber();
        TilingWorkspace one = mStack.workspace(oneNumber);
        mView.setWorkspaceOne(oneNumber, one != null && one.isEmpty());
        mView.setDisplayLevel(mStack.displayPlaceNumber());
        // Live window residency: the places that hold views are the centre's ring with its band
        // and dwell, worked out here, at a render, never per frame.
        mResidency.begin(android.os.SystemClock.uptimeMillis(), liveCentre, new HashSet<>(mLandingLevels));
        mAwayNow.clear();
        Set<Integer> heldLevels = mResidency.holdLevels(mHasHome ? 0 : 1, count);
        mHeldLevels = heldLevels;
        Set<Integer> liveLevels = new HashSet<>();
        Map<Long, TilingDesktopView.WindowFrame> liveFrames = new HashMap<>();
        // Each page's live tiles; their frames are looked up once every page has rendered.
        Map<Integer, Set<Long>> liveOn = new HashMap<>();
        Map<TilingWorkspace, Bays.State> states = new IdentityHashMap<>();
        Bays.Metrics metrics = metrics();
        ShownLayout.Room room = shownRoom(viewport);
        List<KeyboardFold.Tab> frontFoldTabs = Collections.emptyList();
        for (int number = 1; number <= count; number++) {
            TilingWorkspace workspace = mStack.workspace(number);
            if (workspace == null) continue;
            // If the Workspace's windows changed under a running gap drag, the drag ends, keeping what it dragged.
            if (workspace == mGapWorkspace && windowsChanged(workspace)) endDragOnChange();
            Bays.State state = baysOf(workspace, metrics);
            states.put(workspace, state);
            if (!heldLevels.contains(number)) continue;
            liveLevels.add(number);
            TilingDesktopView.Page page = mView.pageAt(number);
            TilingWindow fullScreen = mStack.fullScreenWindow(number);
            // The Display place's window fills it with no header: a place, not a window (ADR 0055).
            boolean fills = workspace.isDisplayPlace() && fullScreen == null;
            page.setViewport(fullScreen != null);
            // Navigation mode slid this page's strip (#433): it shows, and holds views, where it was slid.
            float slid = (mNavigating || mView.pointerPanning()) && fullScreen == null
                ? mView.panScroll(number) : Float.NaN;
            Bays.Arranged arranged = Bays.arrange(state, metrics);
            float scroll = Float.isNaN(slid) ? arranged.scroll : slid;
            // Full screen, maximised (#425: the focused window alone over the room, the bar still
            // shown) and the keyboard's fold, as the landing frame's plan reads them too.
            ShownLayout.Shown shownNow = ShownLayout.of(arranged, scroll, state.focused, maximisedOf(workspace),
                fullScreen != null ? fullScreen.id() : TilingStack.NO_WINDOW, room);
            ScrollingLayoutPolicy.Layout layout = shownNow.row;
            ScrollingLayoutPolicy.Layout maxed = shownNow.maxed;
            // A tab group's shown window stands under its tab strip (ADR 0045), in the row.
            // A maximised group keeps its whole header, every tab.
            ScrollingColumns.Tabbed tabbed = fullScreen != null || fills
                ? ScrollingColumns.Tabbed.none(maxed)
                : ScrollingColumns.withTabStrips(workspace, maxed, headerPx());
            ScrollingLayoutPolicy.Layout shown = tabbed.layout;
            // Keyboard up (ADR 0048 §6): laid out for the room with it down. Folding (#487), the
            // focused window takes the room above it and the others fold into tabs, which the bar
            // shows in its row; with the switch off every window shortens to end above the keyboard
            // (real resizes, nothing covered). Worked out per render and never stored, so keyboard
            // down gives back the layout as laid out.
            KeyboardFold.Arranged covered = shownNow.covered;
            if (covered != null) shown = covered.layout;
            Set<Long> live = fullScreen != null || maxed != layout ? heldTiles(number, shown)
                : heldBays(number, layout, scroll, viewport.width);
            mView.setMotionKind(StackMotion.kindFor(mHost.reducedMotion()));
            page.setWindows(shown, fullScreen != null ? 0f : scroll,
                fullScreen != null ? fullScreen.id() : state.focused, live,
                number == current && !mView.isResizingGap()
                    && fullScreen == null && Float.isNaN(slid));
            // A swipe holds the strip under the finger: what shows follows its offset, not the rest's.
            float heldScroll = page.heldSwipeScroll();
            if (!Float.isNaN(heldScroll)) markAway(shown, heldScroll, viewport.width);
            page.setCovers(covered == null ? Collections.<Long, KeyboardRoom.Shown>emptyMap() : covered.covers);
            if (number == current) {
                frontFoldTabs = covered == null ? Collections.<KeyboardFold.Tab>emptyList() : covered.tabs;
            }
            // Each bay clips its own windows; the edges between them carry the handles (ADR 0048).
            // Folded, the focused window stands over every bay.
            boolean bayed = fullScreen == null && maxed == layout && (covered == null || !covered.folded());
            Map<Long, Integer> bayOf = new HashMap<>();
            if (bayed) for (Bays.Placed p : arranged.placed) bayOf.put(p.id, p.bay);
            // A row that hides its neighbours (folded, maximised, full screen) has none to drag into.
            page.setRowMode(fullScreen != null ? 3 : maxed != layout ? 2 : covered != null && covered.folded() ? 1 : 0);
            page.setBays(arranged.bays, bayOf, bayed && covered == null ? arranged.edges
                : Collections.<Bays.Edge>emptyList());
            // Every window wears its header (a group its tabs, a single window its one); full screen none.
            List<ScrollingColumns.TabStrip> headers = fullScreen != null || fills
                ? Collections.<ScrollingColumns.TabStrip>emptyList() : headersOf(live, tabbed.strips);
            mHeaders.put(number, headers);
            // Maximize shows only where it would change the window's bounds by more than the
            // window gap (the room is the same viewport over() fills); a maximised window shows Restore.
            Set<Long> maximisedIds = new HashSet<>();
            Set<Long> filling = new HashSet<>();
            for (ScrollingColumns.TabStrip header : headers) {
                TilingWindow shownWindow = mStack.window(header.shown);
                if (shownWindow != null && shownWindow.isMaximised()) maximisedIds.add(header.shown);
                if (MaximisedLayout.fills(layout, header.shown, scroll, viewport.width, viewport.height,
                    viewport.gap)) {
                    for (long id : header.windows) filling.add(id);
                }
            }
            mHeaderMaximised.put(number, maximisedIds);
            mHeaderFilling.put(number, filling);
            page.setTabStrips(headers, tabsOf(headers), maximisedIds);
            liveOn.put(number, live);
            // A full-screen window keeps the area it had: the Workspace's mark does not change with it.
            if (fullScreen == null) {
                for (ScrollingLayoutPolicy.Placement placement : layout.placements) {
                    mStack.reportArea(placement.windowId, (long) placement.width() * (long) placement.height());
                }
            }
        }
        mFrontFoldTabs = frontFoldTabs;
        mFrontFoldTabsPlace = mStack.current();
        mBays.clear();
        // A closed window's slot goes; a Float's stays through rendering until it tiles again.
        if (!mFloatSlots.isEmpty()) mFloatSlots.keySet().removeIf(slotId -> mStack.window(slotId) == null);
        mBays.putAll(states);
        mView.keepPages(liveLevels);
        // A frame is the one on the window's own page: a Workspace moved to another number leaves
        // its old frame on the page it came from until that page has rendered too.
        for (Map.Entry<Integer, Set<Long>> entry : liveOn.entrySet()) {
            TilingDesktopView.Page page = mView.pageAt(entry.getKey());
            for (long id : entry.getValue()) {
                TilingDesktopView.WindowFrame frame = page.mFrames.get(id);
                if (frame != null) liveFrames.put(id, frame);
            }
        }
        mNavRenderedCentre = liveCentre;
        mNavRenderedScroll = mView.panScroll(liveCentre);
        renderFloats(liveLevels, liveFrames);
        applyResidency();
        tellScreenedAway();
        bindWindows(liveFrames);
        for (TilingDesktopView.WindowFrame frame : liveFrames.values()) frame.syncTerminalInset();
        sizeShownTerminalsSoon(liveFrames.keySet());
        applyFocus();
        MarkSource markSource = mMarkSource;
        if (markSource != null) markSource.marksMayHaveChanged();
        FrontListener listener = mFrontListener;
        if (listener != null) listener.onFrontChanged();
    }

    /** The live shell windows the next {@link #mSizeShownTerminals} pass looks at. */
    @NonNull private final Set<Long> mLiveWindows = new HashSet<>();

    /**
     * After the layout this render asks for, each live terminal window on screen checks its grid
     * against its size (review of round 2). A window laid out at a new size while the grid was held
     * (a rotation) and hidden when the hold ended lost that size, and shown again at the same
     * pixel size it gets no resize of its own: the shell kept the old columns. A render follows a
     * room change (the rotation) and a settled move (the window shown); updateSize is a no-op when
     * the grid fits, and only marks it owed while a hold is open.
     */
    private void sizeShownTerminalsSoon(@NonNull Set<Long> live) {
        mLiveWindows.clear();
        mLiveWindows.addAll(live);
        // A drop's slide keeps the old sizes until it ends (spec landing-frame): the terminals size once, after it.
        mView.postWhenSettled(mSizeShownTerminals);
    }

    @NonNull private final Runnable mSizeShownTerminals = this::sizeShownTerminals;

    private void sizeShownTerminals() {
        TerminalPaneController panes = mHost.panes();
        if (mDestroyed || panes == null) return;
        for (long id : mLiveWindows) {
            TerminalView view = panes.getViewForSession(shellOf(id));
            if (view != null && view.isShown()) view.updateSize();
        }
    }

    /**
     * {@code workspace}'s focused window when it is maximised (#425): it alone fills the room.
     * {@link TilingStack#NO_WINDOW} otherwise; a maximised window not in focus stands in its tile.
     */
    private static long maximisedOf(@NonNull TilingWorkspace workspace) {
        return ShownLayout.maximisedOf(workspace);
    }

    /** The room the pages show their windows in now, as {@link ShownLayout} reads it (render and landing plan alike). */
    @NonNull
    private ShownLayout.Room shownRoom(@NonNull ScrollingLayoutPolicy.Viewport viewport) {
        return new ShownLayout.Room(mLook.keyboardMode(), mRoom.width(), viewport.width, viewport.height,
            mRoom.height() - mKeyboardMoveRisePx, viewport.gap, mDensity, mLook.titleBarAtBottom(),
            mView.fullRoomWidth(), mView.fullRoomHeight());
    }

    /**
     * The Floats (#421): each live Workspace's own on its page, the pinned ones over the Workspace
     * in front (and over the Workspaces while they slide away toward Home, both ways alike; none at
     * rest on Home), and the Floats of the Home page in front in Home's float layer while Home is
     * live. Without Home, Home's layer holds none of them. A Float with no box yet gets where a
     * new one opens. Each shown Float's frame joins {@code liveFrames}.
     */
    private void renderFloats(@NonNull Set<Integer> liveLevels,
                              @NonNull Map<Long, TilingDesktopView.WindowFrame> liveFrames) {
        boolean workspaceFront = isWorkspaceInFront();
        // The pinned layer leaves with the Workspaces: its Floats stay listed until the move settles.
        boolean pinnedOver = workspaceFront || mView.isMoving();
        FloatGeometry.Room room = floatRoom();
        boolean laidOut = room.width > 0f && room.height > 0f;
        long focused = mStack.focusedWindowId();
        List<Long> shown = new ArrayList<>();
        for (int level : liveLevels) {
            TilingWorkspace workspace = mStack.workspace(level);
            if (workspace == null) continue;
            List<TilingWindow> own = new ArrayList<>();
            if (laidOut) for (TilingWindow window : workspace.floats())
                if (!window.isPinned() && !window.isMinimised() && !window.isFullScreen()) own.add(window);
            long pageFocus = workspaceFront && level == currentLevel() ? focused : TilingStack.NO_WINDOW;
            mView.pageAt(level).setFloats(floatSpecs(own, room, pageFocus, shown, level), room);
        }
        List<TilingWindow> pinned = new ArrayList<>();
        if (pinnedOver && laidOut) for (TilingWindow window : mStack.pinnedFloats())
            if (!window.isMinimised() && !window.isFullScreen()) pinned.add(window);
        mView.setPinnedFloats(floatSpecs(pinned, room, focused, shown, PINNED_LEVEL), room);
        ViewGroup layer = mHasHome ? mHost.homeFloatLayer() : null;
        if (layer != null) {
            FloatGeometry.Room homeRoom = homeFloatRoom(layer, room);
            List<TilingWindow> home = new ArrayList<>();
            boolean homeLive = mHeldLevels.contains(0);
            if (homeLive && homeRoom.width > 0f && homeRoom.height > 0f) {
                int page = workspaceFront
                    ? Math.max(0, Math.min(mHost.homePageInFront(), mStack.homePageCount() - 1))
                    : mStack.current().homePage();
                // While the pinned layer shows, Home's pinned Floats stand in it instead.
                for (TilingWindow window : mStack.homeFloats(page))
                    if ((!pinnedOver || !window.isPinned()) && !window.isMinimised() && !window.isFullScreen())
                        home.add(window);
            }
            mView.setHomeFloats(layer, floatSpecs(home, homeRoom,
                workspaceFront ? TilingStack.NO_WINDOW : focused, shown, 0), homeRoom);
        } else {
            // Home went (Use Terl as Terminal), or has no layer: none of its frames stay behind.
            mView.setHomeFloats(null, Collections.<TilingDesktopView.FloatSpec>emptyList(), room);
        }
        for (long id : shown) {
            TilingDesktopView.WindowFrame frame = mView.frameOf(id);
            if (frame != null) liveFrames.put(id, frame);
        }
    }

    /**
     * How {@code windows} show in {@code room}, {@code focused} with its rim; each id joins
     * {@code shown}, and the residency notes it as a Float of {@code level} ({@link #PINNED_LEVEL}
     * for the pinned ones, shown over the place in front). A Float the rings let go (beyond the
     * adjacent ring, past the warm cap) is left out: its views go.
     */
    @NonNull
    private List<TilingDesktopView.FloatSpec> floatSpecs(@NonNull List<TilingWindow> windows,
                                                         @NonNull FloatGeometry.Room room, long focused,
                                                         @NonNull List<Long> shown, int level) {
        List<TilingDesktopView.FloatSpec> specs = new ArrayList<>();
        float distance = level == PINNED_LEVEL ? 0f : mResidency.levelDistance(level);
        int margin = floatMarginPx();
        boolean landing = level != PINNED_LEVEL && mResidency.isLanding(level);
        for (TilingWindow window : windows) {
            FloatGeometry.Box box = FloatGeometry.clamp(boxOf(window, room), room);
            Place place = mStack.placeOf(window.id());
            boolean holds = mResidency.holdsWindow(window.id(), distance, landing);
            mResidency.note(window.id(), distance, landing, GlassResidency.Surface.FLOAT,
                WindowResidency.effectAreaPx(box.width * mDensity, box.height * mDensity, margin), level, holds);
            if (!holds) continue;
            specs.add(new TilingDesktopView.FloatSpec(window.id(), tabName(window), box,
                window.id() == focused, window.isPinned(), headerTab(window), place != null && place.isHome()));
            shown.add(window.id());
        }
        return specs;
    }

    /** The level a pinned Float is noted on: none of its own, it shows over the place in front. */
    private static final int PINNED_LEVEL = WindowResidency.PINNED_LEVEL;

    // ---- live window residency ----------------------------------------------------------------

    /** The Windows Blur in px: the margin each side of a window's effect layer. */
    private int windowMarginPx() {
        return Math.round(Math.max(0, mLook.glassBlurDp()) * mDensity);
    }

    /** A Float's Blur in px (raised, {@link WindowLook.Source#floatGlassBlurDp}): its effect layer's margin. */
    private int floatMarginPx() {
        return Math.round(Math.max(0, mLook.floatGlassBlurDp()) * mDensity);
    }

    /**
     * The windows of the bays at {@code level} that hold views, the row scrolled to {@code scroll}:
     * each window's distance is the larger of its place's and its own off the screen, asked of the
     * rings with their band and dwell; every window is noted, held or not.
     */
    @NonNull
    private Set<Long> heldBays(int level, @NonNull ScrollingLayoutPolicy.Layout layout, float scroll, float width) {
        Set<Long> held = new HashSet<>();
        float levelDistance = mResidency.levelDistance(level);
        boolean landingLevel = mResidency.isLanding(level);
        int margin = windowMarginPx();
        for (ScrollingLayoutPolicy.Placement placement : layout.placements) {
            float across = TilingLivePolicy.screensAway(placement.left, placement.right, scroll, width);
            float distance = Math.max(levelDistance, across);
            if (across > 0f) mAwayNow.add(placement.windowId);
            boolean landing = landingLevel && across <= GlassResidency.ENTER_SCREENS;
            boolean holds = mResidency.holdsWindow(placement.windowId, distance, landing);
            if (holds) held.add(placement.windowId);
            mResidency.note(placement.windowId, distance, landing, GlassResidency.Surface.TILE,
                WindowResidency.effectAreaPx(placement.width(), placement.height(), margin), level, holds);
        }
        return held;
    }

    /**
     * The tiles of the place at {@code level} laid out by {@code layout}, all on its screen (a
     * Dwindle place, a full-screen or maximised window), that hold views: as far as the place is,
     * asked of the rings like every window, so the warm cap bounds them too. Every tile is noted.
     */
    @NonNull
    private Set<Long> heldTiles(int level, @NonNull ScrollingLayoutPolicy.Layout layout) {
        Set<Long> held = new HashSet<>();
        float distance = mResidency.levelDistance(level);
        boolean landing = mResidency.isLanding(level);
        int margin = windowMarginPx();
        for (ScrollingLayoutPolicy.Placement placement : layout.placements) {
            boolean holds = mResidency.holdsWindow(placement.windowId, distance, landing);
            if (holds) held.add(placement.windowId);
            mResidency.note(placement.windowId, distance, landing, GlassResidency.Surface.TILE,
                WindowResidency.effectAreaPx(placement.width(), placement.height(), margin), level, holds);
        }
        return held;
    }

    /** Windows whose column stands wholly off the screen at this render (filled by {@link #heldBays}). */
    @NonNull private final Set<Long> mAwayNow = new HashSet<>();
    /** The windows whose panes were told their column is off screen, until a render says otherwise. */
    @NonNull private final Set<Long> mAwayTold = new HashSet<>();

    /**
     * A shell window whose column is wholly off the screen cannot be seen, though its view stays
     * attached and VISIBLE in the wide row: its program is told so (TerminalView#setPaneHiddenBy).
     * Decided at a render, never per frame; the view compares before it reports, so asking again
     * costs nothing and a view built after its window went away still hears it.
     */
    private void tellScreenedAway() {
        TerminalPaneController panes = mHost.panes();
        if (panes == null) return;
        for (Iterator<Long> it = mAwayTold.iterator(); it.hasNext(); ) {
            long id = it.next();
            if (mAwayNow.contains(id)) continue;
            it.remove();
            TerminalView view = panes.getViewForSession(shellOf(id));
            if (view != null) view.setPaneHiddenBy(TerminalView.HIDDEN_BY_TERL_COLUMN, false);
        }
        for (long id : mAwayNow) {
            mAwayTold.add(id);
            TerminalView view = panes.getViewForSession(shellOf(id));
            if (view != null) view.setPaneHiddenBy(TerminalView.HIDDEN_BY_TERL_COLUMN, true);
        }
    }

    /** The glass service's owner of the windows' routes. */
    static final String GLASS_OWNER = "terl-windows";
    /** The routes given at the last rest. */
    @NonNull private Map<String, com.termux.app.glass.GlassRegistry.Routing> mRestRoutes = Collections.emptyMap();
    /** A navigation pan is under the finger: nothing is decided until it settles. */
    private boolean mPanning;

    /** Whether a gesture runs now: a slide between places or a navigation pan (ADR 0029 section 4). */
    private boolean inGesture() {
        return mPanning || mView.isMoving() || mView.isFading();
    }

    /**
     * The render's end. At rest: the rings move, every window's glass gets its route and area, and
     * the glass service takes them as one policy event (only when something moved); a dwell
     * running out books a rest render, and a window the warm cap let go books one now. While a
     * gesture runs nothing is decided: windows the render built anew register on a provisional
     * route, no grant moves, and the move's settle renders at rest (review P2-3).
     */
    private void applyResidency() {
        com.termux.app.glass.GlassService glass = com.termux.app.glass.GlassService.of(mView);
        if (inGesture()) {
            if (glass != null) glass.setRoutes(GLASS_OWNER, mResidency.provisional(mRestRoutes));
            return;
        }
        android.util.DisplayMetrics screen = mView.getResources().getDisplayMetrics();
        WindowResidency.Commit commit = mResidency.commit(screen.widthPixels, screen.heightPixels);
        mRestRoutes = commit.routes;
        if (glass != null) {
            glass.setEffectAreaBudget(commit.effectAreaBudgetPx);
            glass.setRoutes(GLASS_OWNER, commit.routes);
        }
        mHandler.removeCallbacks(mResidencyRest);
        if (commit.nextChangeMs != Long.MAX_VALUE) mHandler.postAtTime(mResidencyRest, commit.nextChangeMs);
        if (commit.rerender && !mRerenderPosted) {
            mRerenderPosted = true;
            mHandler.post(() -> {
                mRerenderPosted = false;
                render();
            });
        }
    }

    /** {@code window}'s box; one where a new Float opens among its place's Floats when it has none yet. */
    @NonNull
    private FloatGeometry.Box boxOf(@NonNull TilingWindow window, @NonNull FloatGeometry.Room room) {
        FloatGeometry.Box box = window.floatBox();
        if (box != null) return box;
        Place place = mStack.placeOf(window.id());
        List<TilingWindow> neighbours = place == null ? Collections.<TilingWindow>emptyList()
            : place.isHome() ? mStack.homeFloats(place.homePage())
            : mStack.workspace(place.workspaceNumber()).floats();
        List<FloatGeometry.Box> others = new ArrayList<>();
        for (TilingWindow other : neighbours) {
            if (other != window && other.floatBox() != null) others.add(FloatGeometry.clamp(other.floatBox(), room));
        }
        box = FloatGeometry.newFloat(room, others);
        mStack.setFloatBox(window.id(), box);
        scheduleSave();
        return box;
    }

    /**
     * The room a Workspace's Floats stand in, in dp in the view: the windows' room, and clear of
     * a cutout at either side.
     */
    @NonNull
    private FloatGeometry.Room floatRoom() {
        int width = mView.getWidth();
        int height = mView.getHeight();
        if (width <= 0 || height <= 0 || mRoom.isEmpty()) return FloatGeometry.Room.of(0f, 0f, 0f, 0f, 0f, 0f);
        float clearLeft = mRoom.left;
        float clearRight = width - mRoom.right;
        WindowInsetsCompat insets = ViewCompat.getRootWindowInsets(mView);
        if (insets != null) {
            androidx.core.graphics.Insets cutout = insets.getInsets(WindowInsetsCompat.Type.displayCutout());
            int[] at = new int[2];
            mView.getLocationOnScreen(at);
            int screenWidth = mView.getRootView().getWidth();
            clearLeft = Math.max(clearLeft, cutout.left - at[0]);
            clearRight = Math.max(clearRight, cutout.right - Math.max(0, screenWidth - (at[0] + width)));
        }
        float d = mDensity;
        return FloatGeometry.Room.of(width / d, height / d, clearLeft / d, mRoom.top / d, clearRight / d,
            (height - mRoom.bottom) / d);
    }

    /**
     * {@code room} (the Workspaces') as it stands in Home's float layer {@code layer}: the same
     * place on screen in the layer's own coordinates, as Home rests.
     */
    @NonNull
    private FloatGeometry.Room homeFloatRoom(@NonNull ViewGroup layer, @NonNull FloatGeometry.Room room) {
        int width = layer.getWidth();
        int height = layer.getHeight();
        if (width <= 0 || height <= 0 || room.width <= 0f || room.height <= 0f)
            return FloatGeometry.Room.of(0f, 0f, 0f, 0f, 0f, 0f);
        int[] view = new int[2];
        mView.getLocationInWindow(view);
        int[] at = new int[2];
        layer.getLocationInWindow(at);
        float d = mDensity;
        // The layer rides with Home's swipe; its resting place is where its Floats are measured from.
        float left = (view[0] - (at[0] - layer.getTranslationX())) / d + room.left;
        float top = (view[1] - (at[1] - layer.getTranslationY())) / d + room.top;
        return FloatGeometry.Room.of(width / d, height / d, left, top,
            width / d - left - room.width, height / d - top - room.height);
    }

    /**
     * The headers each live page wore at the last render, its maximised windows, and the windows
     * that already fill its room (maximising them changes nothing): a label refresh re-reads them.
     */
    @NonNull private final Map<Integer, List<ScrollingColumns.TabStrip>> mHeaders = new HashMap<>();
    @NonNull private final Map<Integer, Set<Long>> mHeaderMaximised = new HashMap<>();
    @NonNull private final Map<Integer, Set<Long>> mHeaderFilling = new HashMap<>();

    /**
     * Whether maximising window {@code windowId} would change its bounds: false while it already
     * fills its Workspace's room as last laid out. The window menu offers Maximize only then.
     */
    public boolean wouldMaximiseChange(long windowId) {
        for (Set<Long> filling : mHeaderFilling.values()) if (filling.contains(windowId)) return false;
        return true;
    }

    /** The header's height, in px: a tab group's strip and every single window's header. */
    private float headerPx() {
        return mView.titleBarPx();
    }

    /** The headers of a page: its tab groups' {@code strips}, and one tab for each other window in {@code live}. */
    @NonNull
    private static List<ScrollingColumns.TabStrip> headersOf(@NonNull Collection<Long> live,
                                                             @NonNull List<ScrollingColumns.TabStrip> strips) {
        List<ScrollingColumns.TabStrip> headers = new ArrayList<>(strips);
        for (long id : NameStripPolicy.named(live, strips)) {
            headers.add(new ScrollingColumns.TabStrip(new long[] {id}, id, 0f, 0f, 0f, 0f));
        }
        return headers;
    }

    /**
     * The headers' labels again (a shell's title or folder changed): each live page's headers as
     * the last render left them, named afresh. A header redraws only when what it says changed.
     */
    public void refreshHeaders() {
        if (mDestroyed) return;
        for (Map.Entry<Integer, List<ScrollingColumns.TabStrip>> e : mHeaders.entrySet()) {
            if (e.getValue().isEmpty() || !mView.hasPage(e.getKey())) continue;
            Set<Long> maximised = mHeaderMaximised.get(e.getKey());
            mView.pageAt(e.getKey()).setTabStrips(e.getValue(), tabsOf(e.getValue()),
                maximised == null ? Collections.<Long>emptySet() : maximised);
        }
        // An open Float's bar and description are not a tile's header: they say the new name too.
        mView.forEachFloat((id, frame) -> {
            TilingWindow window = mStack.window(id);
            if (window != null) frame.relabel(tabName(window), headerTab(window));
        });
    }

    /** Each tab of {@code strips} as its header shows it: icon, label and full folder. */
    @NonNull
    private Map<Long, TilingTabStrip.Tab> tabsOf(@NonNull List<ScrollingColumns.TabStrip> strips) {
        if (strips.isEmpty()) return Collections.emptyMap();
        Map<Long, TilingTabStrip.Tab> tabs = new HashMap<>();
        for (ScrollingColumns.TabStrip strip : strips) {
            for (long id : strip.windows) {
                TilingWindow window = mStack.window(id);
                if (window != null) tabs.put(id, headerTab(window));
            }
        }
        return tabs;
    }

    /** The folded windows' tabs (#487) of the Workspace in front, as the last render left them. */
    @NonNull private List<KeyboardFold.Tab> mFrontFoldTabs = Collections.emptyList();
    /** The place {@link #mFrontFoldTabs} were worked out for: tabs of another place are not the front's. */
    @Nullable private Place mFrontFoldTabsPlace;

    /**
     * The folded windows' tabs (#487) of the Workspace in front while the keyboard is up with Fold
     * into tabs, in the Workspace's order; empty otherwise. The control bar shows them in its row.
     */
    @NonNull
    public List<KeyboardFold.Tab> frontFoldTabs() {
        if (mDestroyed || !isWorkspaceInFront() || !mStack.current().equals(mFrontFoldTabsPlace)) {
            return Collections.<KeyboardFold.Tab>emptyList();
        }
        return mFrontFoldTabs;
    }

    /** Window {@code windowId}'s name on its folded tab, as its header tab says it; null for none. */
    @Nullable
    public String foldTabName(long windowId) {
        TilingWindow window = mStack.window(windowId);
        return window == null ? null : headerTab(window).name;
    }

    /**
     * Diag (auto-tabbing on pong): names both windows as their tabs read, the shells' raw titles
     * and the calls that led here, so the next unasked merge says which path made it.
     */
    private void logJoin(long id, long targetId, @NonNull String mode) {
        StringBuilder line = new StringBuilder("Joined (").append(mode).append(") ");
        describeForLog(line, id);
        line.append(" into ");
        describeForLog(line, targetId);
        line.append(" via");
        int shown = 0;
        for (StackTraceElement frame : Thread.currentThread().getStackTrace()) {
            String cls = frame.getClassName();
            if (!cls.startsWith("com.termux.") || cls.endsWith("TilingStack") || frame.getMethodName().equals("logJoin"))
                continue;
            line.append(' ').append(cls.substring(cls.lastIndexOf('.') + 1)).append('.')
                .append(frame.getMethodName()).append(':').append(frame.getLineNumber());
            if (++shown == 10) break;
        }
        Logger.logInfo(LOG_TAG, line.toString());
    }

    private void describeForLog(@NonNull StringBuilder line, long id) {
        TilingWindow window = mStack.window(id);
        line.append(id);
        if (window == null) return;
        line.append(" '").append(headerTab(window).name).append('\'');
        TerminalSession shell = window.kind() == WindowKind.SHELL ? shellOf(id) : null;
        if (shell != null) line.append(" title='").append(shell.getTitle()).append('\'');
    }

    /**
     * Window {@code window}'s tab: a terminal says its program's title while one runs, else its
     * folder ({@link TabLabels}); a window the user named, and every other kind, says its name.
     */
    @NonNull
    private TilingTabStrip.Tab headerTab(@NonNull TilingWindow window) {
        String own = window.name();
        if (window.kind() != WindowKind.SHELL || (own != null && !own.trim().isEmpty())) {
            return new TilingTabStrip.Tab(window.id(), window.kind(), tabName(window), null, tabIcon(window));
        }
        TerminalSession shell = shellOf(window.id());
        String cwd = shell != null ? shell.getCwd() : window.workingDirectory();
        int group = shell == null ? -1 : shell.getForegroundProcessGroup();
        boolean running = shell != null && group > 0 && group != shell.getPid();
        String label = TabLabels.label(running, shell == null ? null : shell.getTitle(),
            TabLabels.folder(cwd, com.termux.shared.termux.TermuxConstants.TERMUX_HOME_DIR_PATH),
            mView.getContext().getString(R.string.control_bar_kind_terminal));
        return new TilingTabStrip.Tab(window.id(), window.kind(), label, cwd, null);
    }

    /** A tab's own icon: a Linux app's (#419's icon lookup), else none and its kind's shows. */
    @Nullable
    private android.graphics.Bitmap tabIcon(@NonNull TilingWindow window) {
        if (window.kind() == WindowKind.SHELL) return null;
        TilingWindowContent content = mHost.content(window.kind());
        return content == null ? null : content.icon(window.id(), contentIdOf(window));
    }


    /** The bays of the Workspace in front as its miniatures draw them (ADR 0048); empty on Home. */
    @NonNull
    public List<Bays.Shape> frontBays() {
        TilingWorkspace workspace = isWorkspaceInFront() ? mStack.workspace(currentLevel()) : null;
        Bays.State state = workspace == null ? null : mBays.get(workspace);
        return state == null ? Collections.<Bays.Shape>emptyList() : Bays.shapes(state, metrics());
    }

    /** Asks the person for a window's name ({@link #setNameAsker}). */
    public interface NameAsker {
        /**
         * {@code current} filled in; {@code named} takes what they chose (empty to go back to the
         * window's own title). The system keyboard serves it: the asker takes the system-IME Hold first.
         */
        void ask(@Nullable String current, @NonNull java.util.function.Consumer<String> named);
    }

    @Nullable private NameAsker mNameAsker;
    @Nullable private java.util.function.BooleanSupplier mKeyboardUp;

    /** Who asks for a window's name when the window menu's Rename is chosen; null for no one. */
    public void setNameAsker(@Nullable NameAsker asker) {
        mNameAsker = asker;
    }

    /**
     * Whether a keyboard (the launcher's or the phone's) is up over the Workspaces: while it is, the
     * windows stay laid out for the room with it down and the focused one takes what it leaves.
     */
    public void setKeyboardUp(@Nullable java.util.function.BooleanSupplier up) {
        mKeyboardUp = up;
    }

    /**
     * How much of the room the keyboard's move (#490) is taking before the room itself changes:
     * while the launcher keyboard opens the windows are arranged for the room it lands on from the
     * move's first frame, so windows that fold into tabs fold during the rise, not after it. 0 at
     * rest and while it closes.
     */
    private float mKeyboardMoveRisePx;

    /**
     * The launcher keyboard begins to move ({@code controlbar/KeyboardMove}): opening, the windows are
     * arranged now for the room {@code risePx} shorter that it lands on, the focused one resized
     * once; closing ({@code risePx} 0) they keep what they have until the room gives it back.
     */
    public void beginKeyboardMove(float risePx, int travelPx) {
        mKeyboardMoveTravelPx = Math.max(0, travelPx);
        float rise = Math.max(0f, risePx);
        if (mKeyboardMoveRisePx == rise) return;
        mKeyboardMoveRisePx = rise;
        if (!mDestroyed) render();
    }

    /** The keyboard's height the running move travels over, px; 0 at rest. */
    private int mKeyboardMoveTravelPx;

    /**
     * One frame of the keyboard's move ({@code KeyboardMove#riseLeftPx}): the windows' visible
     * bottom follows the keyboard's top.
     */
    public void keyboardMoveFrame(float riseLeftPx) {
        if (mDestroyed) return;
        // Every window's visible bottom, strips and slivers included, ends on the keyboard's top,
        // on every page, sliding or not: the pages' floor (SlideFloor), a clip in the view's
        // coordinates, drawn, never a layout (KeyboardMove#keyboardTopPx over the held room).
        // With no keyboard-down room for this width (started with the keyboard up, a width change
        // while typing) the keyboard's top is not known: the floor stays at the view's bottom,
        // which never cuts a window.
        mView.setKeyboardMoveTop(mKeyboardDownRoomWidth != mRoom.width() ? Float.NaN
            : com.termux.app.controlbar.KeyboardMove.keyboardTopPx(keyboardDownRoomBottom(),
                mKeyboardMoveTravelPx, riseLeftPx));
    }

    /** The keyboard's move landed: the room the windows read is the room the view has again. */
    public void endKeyboardMove() {
        if (mDestroyed) return;
        // The floor goes back to the rest's: the view's bottom with the keyboard up, none with it down.
        mView.setKeyboardMoveTop(Float.NaN);
        mView.setKeyboardTakesRoom(keyboardTakesRoom());
        mKeyboardMoveTravelPx = 0;
        if (mKeyboardMoveRisePx == 0f) return;
        mKeyboardMoveRisePx = 0f;
        render();
    }

    /** The window menu's Rename: asks for {@code windowId}'s name and gives it; an empty one takes its own title back. */
    public void renameWindowAsked(long windowId) {
        TilingWindow window = mStack.window(windowId);
        if (mDestroyed || window == null) return;
        NameAsker asker = mNameAsker;
        if (asker == null) return;
        asker.ask(window.name(), name -> {
            if (mDestroyed || mStack.window(windowId) == null) return;
            String trimmed = name == null ? "" : name.trim();
            if (mStack.renameWindow(windowId, trimmed.isEmpty() ? null : trimmed)) {
                scheduleSave();
                refreshHeaders();
                FrontListener listener = mFrontListener;
                if (listener != null) listener.onFrontChanged();
            }
        });
    }

    /** A tab's short name: the window's own, its shell's title, else its kind's. */
    @NonNull
    private String tabName(@NonNull TilingWindow window) {
        String name = window.name();
        if (name == null || name.isEmpty()) {
            TerminalSession shell = window.kind() == WindowKind.SHELL ? shellOf(window.id()) : null;
            name = shell == null ? null : shell.getTitle();
        }
        if (name != null && !name.trim().isEmpty()) return name.trim();
        switch (window.kind()) {
            case LINUX_APP: return mView.getContext().getString(R.string.control_bar_kind_linux_app);
            case DISPLAY: return mView.getContext().getString(R.string.control_bar_kind_display);
            case ASSISTANT: return mView.getContext().getString(R.string.control_bar_kind_assistant);
            case SHELL:
            default: return mView.getContext().getString(R.string.control_bar_kind_terminal);
        }
    }

    /**
     * Each live window's content drawn in its frame (a shell started or reattached first); every
     * other window of this desktop parked: its view goes, what it shows keeps running.
     */
    private void bindWindows(@NonNull Map<Long, TilingDesktopView.WindowFrame> liveFrames) {
        for (TilingWindow window : allWindows()) {
            if (window.kind() != WindowKind.SHELL) bindContent(window, liveFrames.get(window.id()));
        }
        bindShells(liveFrames);
    }

    /** A window of another kind: its content in {@code frame}, or parked when it has none. */
    private void bindContent(@NonNull TilingWindow window, @Nullable TilingDesktopView.WindowFrame frame) {
        long id = window.id();
        if (frame == null) {
            if (mAttached.contains(id)) letContentGo(window);
            return;
        }
        TilingWindowContent content = mHost.content(window.kind());
        long contentId = contentIdOf(window);
        // A Linux window still waiting for its app shows its empty frame until the replay ends.
        if (content == null || window.kind() == WindowKind.LINUX_APP && contentId == LinuxWindowReturn.NO_LINUX_ID) return;
        if (content.attach(id, contentId, frame)) {
            mAttached.add(id);
            if (window.kind() == WindowKind.LINUX_APP) {
                frame.setLinuxOpacity(mLook.linuxOpacity(mLook.appIdOf(contentId)));
                int[] edges = mLinuxEdges.get(contentId);
                frame.setLinuxEdgeRows(edges == null ? 0 : edges[0], edges == null ? 0 : edges[1]);
            } else frame.setCardGround();
        } else if (mAttached.contains(id)) letContentGo(window);
    }

    /** Window {@code window}'s content leaves its frame, and the keyboard with it. */
    private void letContentGo(@NonNull TilingWindow window) {
        long id = window.id();
        boolean attached = mAttached.remove(id);
        TilingWindowContent content = mHost.content(window.kind());
        if (content == null) return;
        long contentId = contentIdOf(window);
        if (mContentFocus == id) {
            mContentFocus = TilingStack.NO_WINDOW;
            content.focus(id, contentId, false);
        }
        if (attached) content.park(id, contentId);
    }

    /** What window {@code window} shows within its kind ({@link TilingWindowContent}). */
    private long contentIdOf(@NonNull TilingWindow window) {
        if (window.kind() != WindowKind.LINUX_APP) return 0L;
        Long linuxId = mLinux.get(window.id());
        return linuxId == null ? LinuxWindowReturn.NO_LINUX_ID : linuxId;
    }

    /**
     * Each live window's shell drawn in its frame, starting or reattaching it first; every other
     * shell window parked: its view goes, its shell keeps running.
     */
    private void bindShells(@NonNull Map<Long, TilingDesktopView.WindowFrame> liveFrames) {
        TerminalPaneController panes = mHost.panes();
        if (panes == null) return;
        boolean changed = false;
        for (TilingWindow window : allWindows()) {
            if (window.kind() != WindowKind.SHELL) continue;
            long id = window.id();
            int hostedId = TilingHostedIds.hostedId(id);
            if (hostedId == TilingHostedIds.NONE) continue;
            TerminalPaneController.Window hosted = panes.hostedFloatFor(hostedId);
            TilingDesktopView.WindowFrame frame = liveFrames.get(id);
            if (frame == null) {
                if (hosted != null) {
                    rememberDirectory(window);
                    panes.removeWindow(hosted);
                }
                continue;
            }
            if (hosted == null) {
                TerminalSession shell = shellOf(id);
                if (shell == null) {
                    // A new window, or one whose shell is gone: a shell in its directory once
                    // the start has settled (before then the bootstrap may not be in place).
                    if (!mHost.shellsReady()) continue;
                    if (mNextCommand != null && id == mStack.focusedWindowId()) {
                        shell = mHost.createCommandShell(mNextCommand, window.workingDirectory(), mNextTitle);
                        mNextCommand = null;
                    }
                    if (shell == null) shell = mHost.createShell(window.workingDirectory());
                    if (shell == null) continue;
                    mShells.put(id, shell.mHandle);
                    changed = true;
                }
                hosted = panes.openHostedFloat(shell, hostedId);
            }
            panes.attachHostedFloat(hosted, frame);
            // The bar was set before this content came: it wears the terminal's row from now on.
            frame.rejoinTopRow();
            TerminalView rowView = panes.getViewForSession(shellOf(id));
            if (window.isFloat()) withdrawRowActions(rowView);
            else offerRowActions(rowView);
        }
        if (changed) scheduleSave();
    }

    /**
     * The keyboard goes to the focused window of the Workspace in front, whatever its kind; on
     * Home to the page's focused Float while it is shown, else it leaves.
     */
    private void applyFocus() {
        long id = mStack.focusedWindowId();
        // On Home only a Home page's Float shown now takes the keyboard; else Home keeps it.
        if (!isWorkspaceInFront() && (id == TilingStack.NO_WINDOW || mView.frameOf(id) == null))
            id = TilingStack.NO_WINDOW;
        TilingWindow window = id == TilingStack.NO_WINDOW ? null : mStack.window(id);
        long contentFront = window != null && window.kind() != WindowKind.SHELL && mAttached.contains(id)
            ? id : TilingStack.NO_WINDOW;
        if (mContentFocus != TilingStack.NO_WINDOW && mContentFocus != contentFront) {
            TilingWindow before = mStack.window(mContentFocus);
            TilingWindowContent content = before == null ? null : mHost.content(before.kind());
            long beforeId = mContentFocus;
            mContentFocus = TilingStack.NO_WINDOW;
            if (content != null) content.focus(beforeId, contentIdOf(before), false);
        }
        TerminalPaneController panes = mHost.panes();
        if (panes != null) {
            TerminalPaneController.Window focusedFloat = panes.focusedHomeFloat();
            boolean oursFocused = focusedFloat != null
                && TilingHostedIds.isTilingWindow(focusedFloat.hostedWidgetId());
            TerminalPaneController.Window hosted = id == TilingStack.NO_WINDOW ? null
                : panes.hostedFloatFor(TilingHostedIds.hostedId(id));
            if (hosted != null && panes.isHostedFloatInSlot(hosted)) {
                if (focusedFloat != hosted) panes.focusHomeFloat(hosted);
            } else if (oursFocused && window != null) {
                // Another window takes the focus: the keyboard stays as it is and types there.
                panes.handHomeFloatFocusToWindow();
            } else if (oursFocused) {
                panes.releaseHomeFloatFocus();
            }
        }
        if (contentFront != TilingStack.NO_WINDOW && mContentFocus != contentFront) {
            TilingWindowContent content = mHost.content(window.kind());
            if (content != null) {
                mContentFocus = contentFront;
                content.focus(contentFront, contentIdOf(window), true);
            }
        }
    }

    // ---- saving ----------------------------------------------------------------------------------

    private void scheduleSave() {
        if (mDestroyed) return;
        mHandler.removeCallbacks(mSaveNow);
        mHandler.postDelayed(mSaveNow, SAVE_DEBOUNCE_MS);
    }

    /** Writes the saved form now: the stack, each Workspace's columns, each shell's directory. */
    private void saveNow() {
        if (mDestroyed) return;
        mHandler.removeCallbacks(mSaveNow);
        // Home pages' Floats keep their directories too; each Workspace writes its own.
        for (int page = 0; page < mStack.homePageCount(); page++) {
            for (TilingWindow window : mStack.homeFloats(page)) rememberDirectory(window);
        }
        for (int number = 1; number <= mStack.workspaceCount(); number++) writeIntoStack(number);
        Map<Long, Long> linux = new HashMap<>(mLinuxWaiting);
        linux.putAll(mLinux);
        String encoded = TilingDesktopStore.encode(mStack, mShells, linux, mRelaunch);
        sProcessCopy = encoded;
        TilingDesktopStore store = mStore;
        mWriter.execute(() -> {
            try {
                store.save(encoded);
            } catch (IOException e) {
                Logger.logWarn(LOG_TAG, "Could not save the tiling desktop: " + e.getMessage());
            }
        });
    }

    /**
     * Workspace {@code number}'s layout as last laid out and its shells' directories, written into
     * the stack, which keeps them only when asked.
     */
    private void writeIntoStack(int number) {
        TilingWorkspace workspace = mStack.workspace(number);
        if (workspace == null) return;
        for (TilingWindow window : workspace.windows()) rememberDirectory(window);
        Bays.State state = mBays.get(workspace);
        if (state != null) mStack.setLayoutState(number, Bays.encode(state));
    }

    /** A running shell's directory, kept with its window so a new shell can start there. */
    private void rememberDirectory(@NonNull TilingWindow window) {
        if (window.kind() != WindowKind.SHELL) return;
        TerminalSession shell = shellOf(window.id());
        String cwd = shell == null ? null : shell.getCwd();
        if (cwd != null && !cwd.isEmpty()) mStack.setWorkingDirectory(window.id(), cwd);
    }

    // ---- small helpers ---------------------------------------------------------------------------

    /** Every window of the desktop: each Workspace's, tiles then Floats, then each Home page's Floats. */
    @NonNull
    private List<TilingWindow> allWindows() {
        List<TilingWindow> all = new ArrayList<>();
        for (int number = 1; number <= mStack.workspaceCount(); number++) {
            TilingWorkspace workspace = mStack.workspace(number);
            if (workspace != null) all.addAll(workspace.windows());
        }
        for (int page = 0; page < mStack.homePageCount(); page++) all.addAll(mStack.homeFloats(page));
        return all;
    }

    /** Whether the window showing {@code shell} is a Float (a tile is not); null when no window shows it. */
    @Nullable
    public Boolean shellWindowFloats(@NonNull TerminalSession shell) {
        long id = windowOfShell(shell);
        TilingWindow window = id == TilingStack.NO_WINDOW ? null : mStack.window(id);
        return window == null ? null : window.isFloat();
    }

    /** The window showing {@code shell}, shown or parked, or {@link TilingStack#NO_WINDOW}. */
    private long windowOfShell(@NonNull TerminalSession shell) {
        if (shell.mHandle == null) return TilingStack.NO_WINDOW;
        for (Map.Entry<Long, String> entry : mShells.entrySet()) {
            if (shell.mHandle.equals(entry.getValue())) return entry.getKey();
        }
        return TilingStack.NO_WINDOW;
    }

    @Nullable
    private TerminalSession shellOf(long windowId) {
        String handle = mShells.get(windowId);
        return handle == null ? null : mHost.liveShell(handle);
    }

    private int currentLevel() {
        return TilingLivePolicy.level(mStack.current());
    }





    /** Whether the keyboard takes room from the windows now ({@code KeyboardRoom#takesRoom}). */
    private boolean keyboardTakesRoom() {
        return mKeyboardUp != null && mKeyboardUp.getAsBoolean();
    }

    /**
     * Where the Workspace's own top status bar's band ends, px from the window's top
     * (ControlBarPlacement.statusTopBandPx); 0 when its top row holds nothing. It stays while a
     * keyboard is up, as the bar does: the windows' room does not move with the keyboard.
     */
    private int mTopBarBandPx;

    /** See {@link #mTopBarBandPx}: the windows are laid out again when it changes. */
    public void setTopBarBandPx(int px) {
        int band = Math.max(0, px);
        if (band == mTopBarBandPx) return;
        mTopBarBandPx = band;
        render();
    }

    /** The room's bottom with the keyboard down, as the room now stands or as it was remembered ({@link SlideFloor#downRoomBottomPx}). */
    private float keyboardDownRoomBottom() {
        return com.termux.app.tiling.SlideFloor.downRoomBottomPx(mRoom.top, mRoom.bottom, mRoom.width(),
            mKeyboardDownRoomWidth, mKeyboardDownRoomHeight);
    }

    /** The room's height and width the last time the keyboard was down; -1 before any. */
    private float mKeyboardDownRoomHeight = -1f;
    private float mKeyboardDownRoomWidth = -1f;

    /**
     * The Workspaces' viewport: the view less Android's bars where it reaches under them, less
     * the air around the windows, as tall as it is with the keyboard down. {@link #mRoom} keeps the
     * room as it is now, in the view's coordinates.
     */
    @NonNull
    private ScrollingLayoutPolicy.Viewport viewport() {
        int width = mView.getWidth();
        int height = mView.getHeight();
        int top = 0;
        int bottom = 0;
        WindowInsetsCompat insets = ViewCompat.getRootWindowInsets(mView);
        if (insets != null && height > 0) {
            int[] at = new int[2];
            mView.getLocationOnScreen(at);
            int screenHeight = mView.getRootView().getHeight();
            int bars = WindowInsetsCompat.Type.statusBars() | WindowInsetsCompat.Type.displayCutout();
            top = Math.max(0, insets.getInsets(bars).top - at[1]);
            int below = Math.max(0, screenHeight - (at[1] + height));
            bottom = Math.max(0, insets.getInsets(WindowInsetsCompat.Type.navigationBars()).bottom - below);
        }
        float edge = TilingDesktopView.EDGE_DP * mDensity;
        // Under the Workspace's own top status bar while it stands: the band already holds its gap.
        float roomTop = top + edge;
        if (mTopBarBandPx > 0) {
            int[] inWindow = new int[2];
            mView.getLocationInWindow(inWindow);
            roomTop = Math.max(roomTop, mTopBarBandPx - inWindow[1]);
        }
        mRoom.set(edge, roomTop, Math.max(edge, width - edge), Math.max(roomTop, height - bottom - edge));
        // The windows are laid out for the room with the keyboard down; while it is up the focused
        // one takes what it leaves (KeyboardRoom). The down room is remembered per width.
        float laidHeight = mRoom.height();
        boolean keyboardUp = keyboardTakesRoom();
        // While it takes room no page draws below the view's bottom, however it slides (SlideFloor).
        mView.setKeyboardTakesRoom(keyboardUp);
        if (!keyboardUp) {
            mKeyboardDownRoomHeight = laidHeight;
            mKeyboardDownRoomWidth = mRoom.width();
        } else {
            laidHeight = keyboardDownRoomBottom() - mRoom.top;
        }
        // Portrait or landscape is the screen's: a Workspace the keyboard leaves wider than tall is
        // still a portrait one (its widths, the window menu's presets).
        ScrollingLayoutPolicy.Viewport viewport = new ScrollingLayoutPolicy.Viewport(mRoom.width(),
            laidHeight, mLook.gapDp() * mDensity, screenLandscape());
        // A full-screen page takes the whole room: no air round it, only Android's bars stay clear. The
        // layout policies keep the viewport above, so the columns and splits under it do not move; each
        // page picks its own room.
        mFullRoom.set(0f, top, width, Math.max(top, height - bottom));
        mView.setRoom(mRoom, mFullRoom, top, bottom);
        return viewport;
    }
}
