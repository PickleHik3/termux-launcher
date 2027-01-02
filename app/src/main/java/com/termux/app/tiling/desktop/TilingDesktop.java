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
import com.termux.app.chrome.BareGround;
import com.termux.app.notice.AppNotice;
import com.termux.app.terminal.PaneRequest;
import com.termux.app.terminal.TerminalFocus;
import com.termux.app.terminal.TerminalNamePolicy;
import com.termux.app.terminal.TerminalPaneController;
import com.termux.app.terminal.WindowStateMark;
import com.termux.app.terminal.WorkspaceRestore;
import com.termux.app.tiling.Beyond;
import com.termux.app.touch.ScreenDrag;
import com.termux.app.tiling.StackAxis;
import com.termux.app.tiling.StackStep;
import com.termux.app.tiling.Windows;
import com.termux.app.tiling.PushPreview;
import com.termux.app.tiling.KeyboardFold;
import com.termux.app.tiling.FloatGeometry;
import com.termux.app.tiling.LinuxRelaunch;
import com.termux.app.tiling.LinuxWindowReturn;
import com.termux.app.tiling.ShownLayout;
import com.termux.app.tiling.PaneOutcome;
import com.termux.app.tiling.SplitOutcome;
import com.termux.app.tiling.PaneProgram;
import com.termux.app.tiling.SavedWorkspace;
import com.termux.app.tiling.HomePlacePolicy;
import com.termux.app.tiling.PaneHues;
import com.termux.app.tiling.Place;
import com.termux.app.tiling.ScrollingColumns;
import com.termux.app.tiling.ScrollingLayoutPolicy;
import com.termux.app.tiling.TilingDesktopStore;
import com.termux.app.terminal.HostedOwner;
import com.termux.app.tiling.TilingInput;
import com.termux.app.glass.GlassResidency;
import com.termux.app.page.PlaceSide;
import com.termux.app.tiling.TilingLivePolicy;
import com.termux.app.tiling.TilingStack;
import com.termux.app.tiling.TilingPane;
import com.termux.app.tiling.TilingWorkspace;
import com.termux.app.tiling.TileGroup;
import com.termux.app.tiling.PaneKind;
import com.termux.app.tiling.PaneSpec;
import com.termux.app.tiling.PaneDrop;
import com.termux.app.tiling.LandingPlan;
import com.termux.app.tiling.navigation.NavigationDrop;
import com.termux.app.tiling.navigation.NavigationSettle;
import com.termux.app.window.AtOnce;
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
 * The tiling desktop: Home, then
 * Workspaces of panes below it, each laid out by Auto (ADR 0048: a row of windows, each split
 * into panes and tab groups). It joins the stack model
 * ({@link TilingStack}), the Scrolling geometry ({@link ScrollingColumns}), the view
 * ({@link TilingDesktopView}) and the activity ({@link Host}).
 *
 * <p>Each shell pane's shell is drawn as one of the pane controller's hosted floats, the way a
 * Terminal widget's is ({@link HostedOwner} names it), so it types, selects and scrolls as any
 * pane does and takes the keyboard while focused. Only the Workspace in front and its neighbours,
 * and in each only the panes on screen and a screen either side, hold a terminal view
 * ({@link TilingLivePolicy}); the others' shells keep running with no view ("parked"), claimed
 * here so nothing else adopts them ({@link #claimsShell}).
 *
 * <p>Every other kind is a tile too (#419): a Linux app and the X11 Display open as panes after
 * the focused one, and draw through their kind's {@link TilingPaneContent}, which the activity
 * lends ({@link Host#content}). The Assistant is no pane: it is the AI page left of Home 1
 * (ADR 0043). A Linux app outlives the launcher in the Linux windows
 * host; after a restart the host replays what it runs and each app slots back into its saved
 * pane ({@link LinuxWindowReturn}); a saved pane whose app is no longer running closes (it is
 * not launched again).
 *
 * <p>A pane can float (#421): a Float stands above its place's tiles at its own box
 * ({@link FloatGeometry}, saved with the pane), a Workspace's on its page and a Home page's in
 * Home's own float layer ({@link Host#homeFloatLayer}). A pinned Float shows on every Workspace
 * (one frame, in the view's pinned layer) and stays live while any Workspace is in front; a press
 * on one owned by another place brings it into the Workspace in front.
 *
 * <p>The saved form ({@link TilingDesktopStore}) is written a second after a change and at once
 * when the launcher pauses; a restart reads it back: a shell still running reattaches by its
 * handle, and one that is gone opens again in its saved directory.
 */
public final class TilingDesktop implements TilingDesktopView.Listener, com.termux.app.tiling.DisplayPlaceEdit,
    LinuxFullScreen, com.termux.app.wall.WallMap.Windows {

    /** What the desktop needs from the activity. */
    public interface Host {
        @Nullable TerminalPaneController panes();

        /** Whether shells may be started now: the launcher's start has settled. */
        boolean shellsReady();

        /** The running shell with handle {@code handle}, or null. */
        @Nullable TerminalSession liveShell(@NonNull String handle);

        /**
         * A new shell in {@code cwd} (null: the home directory), or null when none could start; with
         * {@code welcome} its welcome's logo arrives moving.
         */
        @Nullable TerminalSession createShell(@Nullable String cwd, boolean welcome);

        /**
         * A new shell running {@code command} (a program and its arguments); with
         * {@code stayBehind} it stays behind as a shell when the command ends, else it ends with it
         * (a pane opened for one program closes with it). Null when none could start, and the
         * desktop then opens a plain one.
         */
        @Nullable default TerminalSession createCommandShell(@NonNull java.util.List<String> command,
                                                             @Nullable String cwd, @Nullable String title,
                                                             boolean stayBehind) {
            return null;
        }

        /** What runs in the shells, read and started again; null where programs are not kept. */
        @Nullable default ShellPrograms shellPrograms() {
            return null;
        }

        void killShell(@NonNull TerminalSession shell);

        /**
         * Runs {@code close} at once, or after the user agrees when {@code shell} runs a program
         * other than itself (the pane close prompt), the question standing over {@code over} (the
         * pane on screen; null: the screen's middle).
         */
        void confirmClose(@NonNull TerminalSession shell, @Nullable android.graphics.Rect over,
                          @NonNull Runnable close);

        /** Whether moves between places jump rather than slide. */
        boolean reducedMotion();

        /** What a pane of {@code kind} shows, for every kind but a shell; null when this launcher has none. */
        @Nullable TilingPaneContent content(@NonNull PaneKind kind);

        @NonNull default HomeRow homeRow() {
            return HomeRow.NONE;
        }

        /** The Linux side of saved Workspaces (#431); null where Linux apps have no panes here. */
        @Nullable default SavedLinuxApps savedLinuxApps() {
            return null;
        }
    }

    /**
     * What runs in the desktop's shells (#366, #367): read so each pane keeps its program, and
     * started again in a new shell when a saved Workspace opens or a restart took the old one.
     */
    public interface ShellPrograms {
        /**
         * What has the terminal in {@code shell} as last read: its program and arguments, empty
         * when the shell itself has it; null when that is not known.
         */
        @Nullable List<String> foregroundCommand(@NonNull TerminalSession shell);

        /**
         * A new shell in {@code cwd} that starts {@code program} again (an agent resuming its
         * conversation), or null when none could start; the desktop then opens a plain one.
         */
        @Nullable TerminalSession createRestoredShell(@NonNull PaneProgram program, @Nullable String cwd);
    }

    /** Where the panes' state marks (#488) come from; the activity lends one. */
    public interface MarkSource {
        /** {@code shell}'s state mark, as the terminal's signalling holds it. */
        @NonNull WindowStateMark shellMark(@NonNull TerminalSession shell);

        /** Linux host window {@code linuxId}'s state mark: an app asking for the user. */
        @NonNull WindowStateMark linuxMark(long linuxId);

        /**
         * The desktop rendered: the pane the user looks at may have changed, and with it what is
         * acknowledged. The source answers with {@link #refreshMarks}, coalesced.
         */
        void marksMayHaveChanged();
    }

    /**
     * Told when the place in front is committed: the stack's own place, not a slide on its way (a
     * drag toward Home that is let go back never reaches here). On every commit, the same place
     * again included. {@code fromHome}: Home was in front before it.
     */
    public interface CommitListener {
        void frontCommitted(@NonNull Place front, boolean fromHome);
    }

    /**
     * Turns Home to page {@code page} (from 0) before one of its Floats is focused from elsewhere
     * (Overview): Home owns the page it shows, and the stack follows it ({@code syncHomePage}).
     */
    public interface HomeTurner {
        void showHomePage(int page);
    }

    /** What saving and loading a saved Workspace's Linux apps needs from the Linux side (#431). */
    public interface SavedLinuxApps {
        /** The catalogue key Linux host window {@code linuxId} was launched from, or null. */
        @Nullable String launchKey(long linuxId);

        /**
         * Launches each app again as a pane of its own, finding it in the Linux app catalogue off
         * the main thread; each answer comes back through {@code answer} on the main thread.
         */
        void relaunch(@NonNull List<SavedWorkspace.Relaunch> apps, @NonNull RelaunchAnswer answer);

        /**
         * The catalogue key when Linux host window {@code linuxId} is the pane of a relaunch still
         * outstanding (and it now answers it), else null: a pane the user opens is never one.
         */
        @Nullable String claimRelaunched(long linuxId);
    }

    /** How a relaunch went (#431), by the desktop's pane id. */
    public interface RelaunchAnswer {
        void launched(long paneId, @NonNull String key);

        void notFound(long paneId);
    }

    /**
     * Told after the desktop renders, and when what it shows of the front may have changed without a render: a pane's
     * name or mark, Home's pages. The control bar reads the front through {@link #front} and friends and redraws only
     * when what it shows changed.
     */
    public interface FrontListener {
        void onFrontChanged();

        /** A Linux app's icon resolved or changed. */
        default void paneIconsChanged() { }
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
     * an app that never shows a pane must not leave an empty frame for good.
     */
    static final long LINUX_RELAUNCH_BACKSTOP_MS = 60_000L;
    /**
     * How long a pane's restarted program has to be read running before an idle shell means it is
     * gone: longer than a failed resume takes to start the agent fresh
     * ({@link WorkspaceRestore#RESUME_FAILS_WITHIN_S}), plus a Shell watch reading. A program that
     * never ran is then forgotten, so the next restart does not try it again.
     */
    static final long PROGRAM_START_MS = WorkspaceRestore.RESUME_FAILS_WITHIN_S * 1000L + 5000L;
    /**
     * How long after a pane's program is started again a launcher that dies counts as brought down
     * by it: the next process brings those panes back as plain shells, so a program that crashes
     * the home screen cannot do it on every start.
     */
    static final long RESTORE_GUARD_MS = 30_000L;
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
    @NonNull private PaneLook.Source mLook = PaneLook.DEFAULT;
    /** {@link PaneLook#fingerprint} of the look the frames wear; null before the first. */
    @Nullable private String mLookWorn;
    @NonNull private final TilingDesktopStore mStore;
    @NonNull private final Executor mWriter;
    @NonNull private final TilingDesktopView mView;
    /** The pane pictures: taken as focus leaves a pane, read by the Switcher and Overview. */
    @NonNull private final PanePictures mPictures;
    /** The window focus was last on, and its place's ordinal, for the picture taken as it leaves. */
    private long mPictureLast = TilingStack.NO_PANE;
    private int mPictureLastPlace;
    private boolean mHasHome;
    private final float mDensity;
    @NonNull private TilingStack mStack;
    /** Shell pane id to the handle of its shell. */
    @NonNull private final Map<Long, String> mShells = new HashMap<>();
    /** The folder each shell was last read to be in, for its tab: an ended shell has none to read. */
    @NonNull private final Map<Long, String> mShellFolders = new HashMap<>();
    /** Whether the store holds the mark that programs are starting. */
    private boolean mRestoreGuardArmed;
    @NonNull private final Runnable mRestoreSettled = this::restoreSettled;
    /** Linux window id to the Linux windows host's id for the window it shows. */
    @NonNull private final Map<Long, Long> mLinux = new HashMap<>();
    /**
     * Linux host window id to the solid colours of the first and last row of what it shows
     * ({@code 0xFFRRGGBB}, 0 for one that is not), as the host last read them; absent until it has. Kept here
     * rather than in a frame: a tab that is not shown has no frame yet, and the frame of a shown one
     * is rebuilt.
     */
    @NonNull private final Map<Long, int[]> mLinuxEdges = new HashMap<>();
    /**
     * Saved Linux windows waiting, after a restart, for the host's replay ({@link #linuxReplayEnded}):
     * pane id to the host id it showed, or {@link LinuxWindowReturn#NO_LINUX_ID}.
     */
    @NonNull private final Map<Long, Long> mLinuxWaiting = new HashMap<>();
    /** What the host replayed so far, matched when the replay ends. */
    @NonNull private final List<LinuxWindowReturn.Running> mReplayed = new ArrayList<>();
    /** The replay ended (or there was no host to replay): a replayed pane is a new one now. */
    private boolean mLinuxSettled;
    /** Loaded saved Workspaces' Linux windows waiting for their apps to open again (#431). */
    @NonNull private final LinuxRelaunch mRelaunch = new LinuxRelaunch();
    /** This desktop started in a new process, not as an activity recreated in the same one. */
    private final boolean mStartedCold;
    /** Start in, which names home for a cold start and the Home button ({@link HomePlacePolicy}). */
    @NonNull private HomePlacePolicy.StartIn mStartIn = HomePlacePolicy.StartIn.HOME;
    /** Panes of the other kinds whose content is in their frame now. */
    @NonNull private final Set<Long> mAttached = new HashSet<>();
    /** The pane of another kind holding the keyboard, or {@link TilingStack#NO_PANE}. */
    private long mContentFocus = TilingStack.NO_PANE;
    /**
     * The pane whose focus the desktop last carried to the terminal focus ({@link TerminalFocus});
     * a render that finds the stack still on it has no news and moves nothing, so a terminal
     * focused elsewhere since (a Terminal widget tapped) keeps it. Forgotten whenever no terminal
     * holds focus, so a pane the stack still names takes it back when its float returns.
     */
    private long mFollowedPane = TilingStack.NO_PANE;
    @Nullable private TerminalPaneController mFollowing;
    private final TerminalFocus.Listener mFocusCue = change -> {
        if (change.isRelease()) mFollowedPane = TilingStack.NO_PANE;
    };
    /** Each Workspace's windows as last laid out, by the Workspace itself (numbers move; ADR 0048). */
    @NonNull private final Map<TilingWorkspace, Windows.State> mWindows = new IdentityHashMap<>();
    /** Where a tile stood when it became a Float, by pane; it goes back there when it tiles again. */
    @NonNull private final Map<Long, Windows.Slot> mFloatSlots = new HashMap<>();
    /** The Workspace's windows as an edge drag began; the release pushes from them. */
    @Nullable private Windows.State mGapBase;
    /** The edge the running drag began on, and the drag once its first movement chose its pane. */
    @Nullable private Windows.Edge mGapEdge;
    @Nullable private Windows.Drag mGapDrag;
    /**
     * The running gap drag, worked out as it began: each move shows the frames
     * moved and cut by its travel alone, no state, no allocation, no layout (ADR 0019, round 3);
     * the release makes the change once.
     */
    @Nullable private PushPreview mGapPlan;
    /** The drag's travel so far, as the plan lets the gap follow the finger. */
    private float mGapDelta;
    /** The dragged page's edge scale ({@link TilingDesktopView.Page#edgeScaleY}): below 1 while the keyboard shortens the panes. */
    private float mGapScaleY = 1f;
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
     * desktop, which keeps the same panes waiting ({@link TilingDesktopStore.Saved#relaunch}).
     */
    @Nullable private static TilingDesktop sLive;
    /** Relaunch answers for whichever desktop is alive when they come. */
    private static final RelaunchAnswer LIVE_ANSWER = new RelaunchAnswer() {
        @Override public void launched(long paneId, @NonNull String key) {
            TilingDesktop desktop = sLive;
            if (desktop != null) desktop.relaunchLaunched(paneId, key);
        }
        @Override public void notFound(long paneId) {
            TilingDesktop desktop = sLive;
            if (desktop != null) desktop.relaunchNotFound(paneId);
        }
    };
    @Nullable private FrontListener mFrontListener;
    /** The command the next new shell pane of the focused pane runs, while {@link #newTerminalRunning} opens it. */
    @Nullable private java.util.List<String> mNextCommand;
    @Nullable private String mNextTitle;
    @NonNull private final RectF mFullRoom = new RectF();
    /**
     * The room a bare window fills (2026-12-16): the screen's sides, from under the Workspace's top
     * bar (or Android's status bar) to above the bottom one. Set with {@link #mRoom}.
     */
    @NonNull private final RectF mBareRoom = new RectF();
    /** Navigation mode is on (#433). */
    private boolean mNavigating;
    /** Navigation mode's centre with its band (live pane residency): moves only past 0.75 of a level. */
    private int mNavCentre;
    /** The rings of places and panes and the routes of their glass (live pane residency). */
    @NonNull private final PaneResidency mResidency;
    /** Levels a gesture is predicted to land on: warm ahead of it. */
    @NonNull private final Set<Integer> mLandingLevels = new HashSet<>();
    /** The levels the last render held views for. */
    @NonNull private Set<Integer> mHeldLevels = Collections.emptySet();
    /** A render is posted because the warm cap let go of a pane this one built. */
    private boolean mRerenderPosted;
    /** A rest render when a warm pane's dwell runs out. */
    @NonNull private final Runnable mResidencyRest = this::residencyRest;
    /** What the last render in navigation mode kept live around: the level, and its page's slid scroll (NaN for none). */
    private int mNavRenderedCentre = Integer.MIN_VALUE;
    private float mNavRenderedScroll = Float.NaN;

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
        mResidency = new PaneResidency(com.termux.app.chrome.LiveBlurSwitch.residencyTier(context));
        String copy = sProcessCopy;
        mStartedCold = copy == null;
        TilingDesktopStore.Saved saved = copy != null ? TilingDesktopStore.decode(copy) : store.load();
        // Home is one level of the stack; paging among its pages is the wall's own, and the stack
        // keeps a page per Home page, by its id, for their Floats. Pages not known yet keep the
        // saved ones.
        int homePages = !hasHome ? 0 : Math.max(1, saved != null ? saved.stack.homePageCount() : 1);
        if (saved != null) {
            mStack = saved.stack;
            // A fresh start (read from the file, not this process's copy) never comes back full
            // screen: the home screen returns with its bar (round 4); a recreate keeps it.
            if (copy == null) mStack.leaveAllFullScreen();
            mStack.setHomePageCount(homePages);
            mShells.putAll(saved.shells);
            // Panes of a loaded saved Workspace still waiting for their apps keep waiting (#431).
            for (long id : saved.relaunch.panes()) {
                mRelaunch.await(id, saved.relaunch.appIdOf(id), saved.relaunch.keyOf(id));
            }
            // Linux windows wait for the host's replay; until then their frames stand empty.
            for (TilingPane pane : allPanes()) {
                if (pane.kind() != PaneKind.LINUX_APP || mRelaunch.isWaiting(pane.id())) continue;
                Long linuxId = saved.linux.get(pane.id());
                mLinuxWaiting.put(pane.id(), linuxId != null ? linuxId : LinuxWindowReturn.NO_LINUX_ID);
            }
        } else {
            mStack = TilingStack.firstStart(homePages, null);
        }
        mStack.joinLog = this::logJoin;
        mStack.heir = this::heirOf;
        if (mStartedCold) holdProgramsAfterACrash(store);
        // A new process opens where Start in names home; a recreate keeps its place.
        Place coldStart = mStartedCold ? HomePlacePolicy.coldStart(mStartIn, hasHome) : null;
        // Home's Workspace is the one shown as 1, under the Display place when that stands first.
        if (coldStart != null && !coldStart.isHome()) coldStart = Place.workspace(mStack.workspaceOneNumber());
        if (coldStart != null) mStack.goTo(coldStart);
        // Nothing travels to the place a start opens on, so placeChanged never notes it.
        noteLastWorkspace();
        if (hasHome) syncHomePages();
        mView = new TilingDesktopView(context, this, hasHome);
        mView.setStripMoved(level -> {
            if (level == bareFrontPage()) tellTitleLineShare();
            // Laid out, the row may stand elsewhere at once: the render's end says so.
            if (level == currentLevel() && !mRendering) tellWindowInView(true);
        });
        mScreenDrag = new DesktopScreenDrag(new ScreenDragDesk(), mView, mDensity);
        mPictures = new PanePictures(context, mView, mView::frameOf, mView::isMoving,
            () -> pictureOrdinal(mStack.current()));
        int background = TerminalColors.COLOR_SCHEME.mDefaultColors[TextStyle.COLOR_INDEX_BACKGROUND];
        mView.setGroundColor(ColorUtils.blendARGB(background | 0xFF000000, 0xFF000000, 0.35f));
        mView.setRestListener(this::onPanesAtRest);
        mLevelInFront = currentLevel();
        mView.moveTo(mLevelInFront, false);
        mHandler.postDelayed(mReplayBackstop, LINUX_REPLAY_BACKSTOP_MS);
        if (!mRelaunch.isEmpty()) armRelaunchBackstop(mRelaunch.panes());
        sLive = this;
        Logger.logInfo(LOG_TAG, "Started " + (saved != null ? "from the saved form" : "fresh") + " on "
            + mStack.current() + " with " + mStack.workspaceCount() + " Workspaces");
    }

    /**
     * Use as changed at runtime. Terminal drops Home: its Floats move to the waiting Workspace
     * as Floats and the desktop opens on Workspace 1 when Home was in front. Home screen puts Home
     * back above Workspace 1; the Workspaces and their panes stay as they were.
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
     * The panes' look (#423): the gap, corners, rim, dim and a Linux window's opacity, as the
     * settings give them. Called when the desktop is made and whenever one of them changes.
     */
    public void setPaneLook(@NonNull PaneLook.Source look) {
        if (mDestroyed) return;
        mLook = look;
        String worn = PaneLook.fingerprint(look);
        boolean changed = !worn.equals(mLookWorn);
        mLookWorn = worn;
        if (changed) mView.setLook(look);
        applyLinuxLooks();
        if (changed && mView.getWidth() > 0) render();
    }

    /**
     * The panes are the screens of {@code retro}'s equipment, and one that is no terminal wears its
     * lines; asked again whenever the effect may have changed.
     */
    public void setRetro(@NonNull com.termux.app.chrome.RetroStage retro) {
        mView.setRetroLines(retro.lines());
        mView.setRetroCase(retro.skin());
    }

    /** Fills {@code into} with the screen rects, four numbers each, of the bare panes that draw their own lines. */
    public int bareScreens(@NonNull float[] into) {
        return mView.bareScreens(into);
    }

    /** Every attached Linux window takes its opacity (its app's own, else the global one). */
    private void applyLinuxLooks() {
        for (Long id : mAttached) {
            Long linuxId = mLinux.get(id);
            TilingDesktopView.PaneFrame frame = linuxId == null ? null : mView.frameOf(id);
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
                mView.frontLevel()));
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

    /** From where to where {@link #view} is clear of a camera at the screen's side, which it goes on under, px. */
    public int clearLeftPx() {
        return mView.clearLeft();
    }

    public int clearRightPx() {
        return mView.clearRight();
    }

    /** What the Wallpaper tint asks of the windows: where they stand, and how they dissolve. */
    @NonNull private final com.termux.app.chrome.GroundStripView.Holes mWindowHoles =
        new com.termux.app.chrome.GroundStripView.Holes() {
            @Override public int outlines(@NonNull float[] into) { return windowOutlinesOnScreen(into); }
            @Override public void fades(@NonNull float[] into, int count) { windowFadesOnScreen(into, count); }
            @Override public float loneBottom() { return loneBottomOnScreen(); }
        };

    /** The windows as the Wallpaper tint reads them; always the same one. */
    @NonNull
    public com.termux.app.chrome.GroundStripView.Holes windowHoles() {
        return mWindowHoles;
    }

    /**
     * Writes where each shown window stands on screen, as {@link TilingDesktopView#windowOutlinesOnScreen}
     * does; returns how many. The Wallpaper tint leaves them out.
     */
    int windowOutlinesOnScreen(@NonNull float[] into) {
        return mView.windowOutlinesOnScreen(into);
    }

    /** How those windows dissolve at their sides, as {@link TilingDesktopView#windowFadesOnScreen} writes it. */
    void windowFadesOnScreen(@NonNull float[] into, int count) {
        mView.windowFadesOnScreen(into, count);
    }

    /** Where the bare window in front ends at rest, px on screen, however the Workspaces slide; NaN with none. */
    float loneBottomOnScreen() {
        return mBareFront == TilingStack.NO_PANE ? Float.NaN
            : mView.restingBottomOnScreen(bareFrontPage(), mBareFront);
    }

    /** {@link TilingDesktopView#surfaceWindowsOnScreen}. */
    public int surfaceWindowsOnScreen(@NonNull float[] into) {
        return mView.surfaceWindowsOnScreen(into);
    }

    // ---- reading ---------------------------------------------------------------------------------

    @VisibleForTesting
    @NonNull
    TilingStack stack() {
        return mStack;
    }

    /** The handle of pane {@code paneId}'s shell, or null. */
    @VisibleForTesting
    @Nullable
    String handleOf(long paneId) {
        return mShells.get(paneId);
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

    /** Whether a Float shows over the Workspace in front (its own, or one pinned to every place), not minimised. */
    public boolean floatsInFront() {
        com.termux.app.tiling.Place place = mStack.current();
        if (place.isHome()) return false;
        com.termux.app.tiling.TilingWorkspace workspace = mStack.workspace(place.workspaceNumber());
        return (workspace != null && anyShown(workspace.floats())) || anyShown(mStack.pinnedFloats());
    }

    private static boolean anyShown(@NonNull List<com.termux.app.tiling.TilingPane> floats) {
        for (com.termux.app.tiling.TilingPane pane : floats) if (!pane.isMinimised()) return true;
        return false;
    }

    /** Whether the place in front is a Workspace holding no panes (the waiting Workspace). */
    public boolean isEmptyWorkspaceInFront() {
        com.termux.app.tiling.Place place = mStack.current();
        if (place.isHome()) return false;
        com.termux.app.tiling.TilingWorkspace workspace = mStack.workspace(place.workspaceNumber());
        return workspace != null && workspace.isEmpty();
    }

    /** The Workspace last in front, none before any was; never the Display place. */
    private final RememberedWorkspace mLastWorkspace = new RememberedWorkspace();
    /** A Float of Home took the focus since a Workspace was in front. */
    private boolean mHomeFloatLast;

    private void noteLastWorkspace() {
        int front = currentLevel();
        if (front > 0 && front != mStack.displayPlaceNumber()) mLastWorkspace.set(mStack, front);
        if (front > 0) mHomeFloatLast = false;
    }

    /**
     * Where the user is now, for a look at another place that leaves nothing behind ({@code app/sight}): what it gives goes
     * back there, and forgets that anything was in front meanwhile. {@code wall} puts back the page behind, which going
     * to a place turns.
     */
    @NonNull
    public Runnable stand(@NonNull Runnable wall) {
        Place front = mStack.current();
        int last = lastWorkspace(), assistantBy = mAssistantBy.number(mStack);
        int homePage = mStack.homePage();
        boolean homeFloatLast = mHomeFloatLast;
        long uid = front.isHome() ? 0L : mStack.workspace(front.workspaceNumber()).uid();
        return () -> {
            int number = uid == 0L ? 0 : numberOf(uid);
            goTo(number > 0 ? Place.workspace(number) : front);
            wall.run();
            mStack.showHomePage(homePage);
            if (last > 0) mLastWorkspace.set(mStack, last);
            else mLastWorkspace.forget();
            if (assistantBy > 0) mAssistantBy.set(mStack, assistantBy);
            else mAssistantBy.forget();
            mHomeFloatLast = homeFloatLast;
        };
    }

    /** Goes to the Workspace shown as {@code shown}, 0 for the one the user was last in; false where there is none. */
    public boolean goToShown(int shown) {
        if (mDestroyed) return false;
        if (shown == 0) return goToNamed("workspace");
        int number = mStack.numberShownAs(shown);
        return number > 0 && number <= mStack.reachableCount() && goTo(Place.workspace(number));
    }

    /** What every pane there is holds under its title bar, in sight or not, but the terminals {@code mayRead} passes. */
    @NonNull
    public List<View> contentsBut(@NonNull java.util.function.Predicate<TerminalSession> mayRead) {
        List<View> out = new ArrayList<>();
        mView.forEachFrame(paneId -> {
            TerminalSession shell = shellOf(paneId);
            View content = shell != null && mayRead.test(shell) ? null : mView.contentOf(paneId);
            if (content != null) out.add(content);
        });
        return out;
    }

    /** No terminal is told of a size until the answer is run, after the layout that gives the panes theirs back. */
    @NonNull
    public Runnable holdSizes() {
        TerminalPaneController panes = mHost.panes();
        if (panes == null) return () -> { };
        panes.holdGridForRide();
        return panes::releaseGridForRide;
    }

    /** The Workspace last in front by its number now, or 0 when none has been; it may since have gone. */
    public int lastWorkspace() {
        return mLastWorkspace.number(mStack);
    }

    /** How many Workspaces there are, the waiting one included. */
    public int workspaceCount() {
        return mStack.workspaceCount();
    }

    /** Workspace {@code number}'s panes; empty for one that does not exist. */
    @NonNull
    public List<TilingPane> workspacePanes(int number) {
        TilingWorkspace workspace = mStack.workspace(number);
        return workspace == null ? Collections.emptyList() : workspace.panes();
    }

    /** The Display place's number (its level), 0 for none ({@link TilingStack#displayPlaceNumber}). */
    public int displayPlaceNumber() {
        return mStack.displayPlaceNumber();
    }

    /** The number Workspace {@code number} is shown with ({@link TilingStack#shownNumber}): no copy of the stack. */
    public int shownNumber(int number) {
        return mStack.shownNumber(number);
    }

    /** Whether Workspace {@code number} holds a pane; with {@code terminal}, a terminal pane. */
    public boolean workspaceHolds(int number, boolean terminal) {
        TilingWorkspace workspace = mStack.workspace(number);
        if (workspace == null || workspace.isEmpty()) return false;
        if (!terminal) return true;
        for (TilingPane pane : workspace.panes()) if (pane.kind() == PaneKind.SHELL) return true;
        return false;
    }

    // ---- state marks (#488) ----------------------------------------------------------------------

    /** The panes wearing a state mark, by id, as {@link #refreshMarks} last read them. */
    @NonNull private Map<Long, WindowStateMark> mMarks = Collections.emptyMap();
    @Nullable private MarkSource mMarkSource;

    /** Where the panes' state marks come from (#488); null for none, and every pane wears none. */
    public void setMarkSource(@Nullable MarkSource source) {
        mMarkSource = source;
    }

    /** Pane {@code paneId}'s state mark (#488), as {@link #refreshMarks} last read it. */
    @NonNull
    public WindowStateMark paneMark(long paneId) {
        WindowStateMark mark = mMarks.get(paneId);
        return mark == null ? WindowStateMark.NONE : mark;
    }

    /**
     * Every shell the desktop runs, held on screen or parked with its Workspace, once each; empty
     * once destroyed. Shell watch reads them all, so a parked pane still takes its mark.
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
        mView.setPaneMarks(marks, mHost.homeRow().homeFloatLayer());
        tellFrontChanged();
    }

    /**
     * The shell of the pane the user is looking at: the focused one of the Workspace in front, a
     * shell shown (not minimised); null on Home or for another kind. Whether the launcher itself is
     * on screen is the host's to add.
     */
    @Nullable
    public TerminalSession seenShell() {
        return isWorkspaceInFront() ? frontShell() : null;
    }

    /**
     * The shell of the focused pane in the place in front, shown (not minimised): a Workspace's, or
     * the Float focused on Home's page; null where another kind or nothing is focused.
     */
    @Nullable
    public TerminalSession frontShell() {
        long id = mStack.focusedPaneId();
        TilingPane pane = id == TilingStack.NO_PANE ? null : mStack.pane(id);
        if (pane == null || pane.isMinimised()) return null;
        return paneShell(id);
    }

    /**
     * The kind of the pane in front, or null on Home and in an empty Workspace: the control bar
     * shows a kind's own tools from it.
     */
    @Nullable
    public PaneKind frontKind() {
        return isWorkspaceInFront() ? mStack.frontKind() : null;
    }

    /** The pane showing Linux host window {@code linuxId}, or {@link TilingStack#NO_PANE}. */
    @VisibleForTesting
    long paneOfLinux(long linuxId) {
        for (Map.Entry<Long, Long> entry : mLinux.entrySet()) {
            if (entry.getValue() == linuxId) return entry.getKey();
        }
        return TilingStack.NO_PANE;
    }

    // ---- Workspace Trackpad mode (ADR 0046) -----------------------------------------

    /** Off when the launcher starts: nothing of it is saved. */
    @NonNull private final TrackpadMode mTrackpadMode = new TrackpadMode();
    @NonNull private final TrackpadExit mTrackpadExit = new TrackpadExit();
    private boolean mTrackpadEscTaken;

    /**
     * The control bar's Mouse tool and {@code mouse.toggle}: Workspace Trackpad mode goes on or off
     * for every Workspace, one cursor over all their panes. False on Home, where nothing changes.
     */
    public boolean toggleFrontMouseMode() {
        if (mDestroyed || !isWorkspaceInFront()) return false;
        mTrackpadMode.toggle();
        applyTrackpadMode();
        render();
        AppNotice.readout(mView.getContext(), R.drawable.ic_rl_mouse, mView.getContext().getString(
            mTrackpadMode.isOn() ? R.string.tiling_trackpad_on : R.string.tiling_trackpad_off));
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
     * A key on its way to the pane in focus. Esc twice within {@link TrackpadExit#WINDOW_MS}, with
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
     * The control bar's Keyboard, for the focused pane of the Workspace in front when it is of a
     * kind with content of its own ({@link TilingPaneContent#toggleKeyboard}). False when the
     * pane did not take it: a shell's keyboard is the launcher's own, which the caller toggles.
     */
    public boolean toggleFrontKeyboard() {
        long id = frontFocusedPaneId();
        TilingPane pane = id == TilingStack.NO_PANE ? null : mStack.pane(id);
        TilingPaneContent content = pane == null || !mAttached.contains(id) ? null
            : mHost.content(pane.kind());
        return content != null && content.toggleKeyboard(id, contentIdOf(pane));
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

    @Nullable private HomeTurner mHomeTurner;

    /** Who turns Home's page for a Float of another page ({@link HomeTurner}); null for none. */
    public void setHomeTurner(@Nullable HomeTurner turner) {
        mHomeTurner = turner;
    }

    /** The place in front: a Home page or a Workspace. */
    @NonNull
    public Place front() {
        return mStack.current();
    }

    /**
     * Who is in front, for telling one place from another across renumbering: the Home page's
     * {@link Place}, or the Workspace's own identity (a Place names whichever Workspace stands at
     * its number now, and closing a Workspace renumbers the rest).
     */
    @NonNull
    public Object frontIdentity() {
        return mStack.frontIdentity();
    }

    /** Whether the pages are moving now, a slide, a fade or a pan under the finger, or the panes of one. */
    public boolean pagesAreMoving() {
        return inGesture() || mView.panesSliding();
    }

    /** The panes of the Workspace in front in the order they stand, Floats last; none on Home. */
    @NonNull
    public List<TilingPane> frontPanes() {
        TilingWorkspace workspace = isWorkspaceInFront() ? mStack.workspace(currentLevel()) : null;
        return workspace == null ? Collections.emptyList() : workspace.panes();
    }

    /**
     * The minimised panes of the place in front, in the order they stand: a Workspace's, or the
     * Floats of the Home page shown. Each waits as a pill above the Dock.
     */
    @NonNull
    public List<TilingPane> frontMinimised() {
        List<TilingPane> minimised = new ArrayList<>();
        for (TilingPane pane : panesAt(mStack.current())) if (pane.isMinimised()) minimised.add(pane);
        return minimised;
    }

    /**
     * Pane {@code paneId}'s own colour ({@link TilingStack#hueOf}), as a hue; -1 for no such pane.
     * A pane taking its colour for the first time is saved with it.
     */
    public int hueOf(long paneId) {
        TilingPane pane = mStack.pane(paneId);
        int before = pane != null ? pane.hue() : -1;
        int hue = mStack.hueOf(paneId);
        if (hue != before && hue >= 0) scheduleSave();
        return hue;
    }

    /**
     * The colour pane {@code paneId} wears ({@link #hueOf}): the terminal scheme's colour for its
     * hue, opaque; 0 for no such pane.
     */
    public int hueColour(long paneId) {
        int hue = hueOf(paneId);
        if (hue < 0) return 0;
        return 0xFF000000 | TerminalColors.COLOR_SCHEME.mDefaultColors[PaneHues.ansiIndex(hue)];
    }

    /** The panes of {@code place}: a Home page's Floats, or a Workspace's panes in their order. */
    @NonNull
    private List<TilingPane> panesAt(@NonNull Place place) {
        if (place.isHome()) return mStack.homeFloats(place.homePage());
        TilingWorkspace workspace = mStack.workspace(place.workspaceNumber());
        return workspace == null ? Collections.<TilingPane>emptyList() : workspace.panes();
    }

    /** The pane whose icon stands for the Workspace in front; null on Home or when it is empty. */
    @Nullable
    public TilingPane frontMainPane() {
        TilingWorkspace workspace = isWorkspaceInFront() ? mStack.workspace(currentLevel()) : null;
        return workspace == null ? null : workspace.mainPane();
    }

    /** The focused pane of the Workspace in front, or {@link TilingStack#NO_PANE}. */
    public long frontFocusedPaneId() {
        return isWorkspaceInFront() ? mStack.focusedPaneId() : TilingStack.NO_PANE;
    }

    /** The focused pane of the place in front, a Float focused on Home's page too; or {@link TilingStack#NO_PANE}. */
    public long focusedPaneId() {
        return mStack.focusedPaneId();
    }

    /**
     * The pane the user worked in last: the focused one in front, or while Home or one of its pages is, the Float they
     * used there since, else the focused one of the Workspace they came from; {@link TilingStack#NO_PANE} for none.
     */
    public long lastFocusedPaneId() {
        long front = mStack.focusedPaneId();
        if (front != TilingStack.NO_PANE && (isWorkspaceInFront() || mHomeFloatLast)) return front;
        TilingWorkspace last = mStack.workspace(lastWorkspace());
        TilingPane focused = last == null ? null : last.focusedPane();
        return focused == null ? front : focused.id();
    }

    /**
     * Focuses pane {@code paneId}, going to its place; a minimised pane is shown again (a tap
     * on its mark). False when there is no such pane.
     */
    public boolean focusPane(long paneId) {
        TilingPane pane = mStack.pane(paneId);
        if (mDestroyed || pane == null) return false;
        // A Float of another Home page: Home turns to it first, or the stack would follow Home
        // back to the page it shows and the Float would stay out of sight.
        Place at = mStack.placeOf(paneId);
        HomeTurner turner = mHomeTurner;
        if (turner != null && at != null && at.isHome() && at.homePage() != mHost.homeRow().homePageInFront()) {
            turner.showHomePage(at.homePage());
        }
        // A minimised pane in focus (the only one its Workspace had) is shown by going to it.
        if (mStack.focusedPaneId() == paneId && isWorkspaceInFront() && !pane.isMinimised()) return true;
        Place before = mStack.current();
        if (!mStack.focusPane(paneId)) return false;
        if (!before.equals(mStack.current())) placeChanged();
        else focusChanged();
        // Come to from a Workspace as well.
        if (mStack.current().isHome()) mHomeFloatLast = true;
        return true;
    }

    /** Goes to the pane showing {@code shell}, on whichever place it is; false when none shows it. */
    public boolean goToShell(@NonNull TerminalSession shell) {
        long pane = paneOfShell(shell);
        return pane != TilingStack.NO_PANE && focusPane(pane);
    }

    // ---- Overview (#430) -------------------------------------------------------------------------

    /**
     * A copy of the stack as it stands, for Overview to read its rows from; changing the copy
     * changes nothing here. Its pane ids are the desktop's own, and each Dwindle Workspace's
     * layout state is its tree as last laid out (the stack's own is written only on a save).
     */
    @NonNull
    public TilingStack snapshot() {
        // The copy carries each Workspace's windows as last laid out: Overview and the Switcher draw them.
        for (int number = 1; number <= mStack.workspaceCount(); number++) {
            TilingWorkspace workspace = mStack.workspace(number);
            Windows.State state = workspace == null ? null : mWindows.get(workspace);
            if (state != null) mStack.setLayoutState(number, Windows.encode(state));
        }
        try {
            return TilingStack.fromJson(mStack.toJson());
        } catch (TilingStack.SavedFormException e) {
            // The stack writes what it reads; a failure here is a bug, and an empty stack shows it.
            Logger.logError(LOG_TAG, "Could not copy the stack: " + e.getMessage());
            return TilingStack.empty(mHasHome ? 1 : 0);
        }
    }

    /** Pane {@code paneId}'s running shell; null for another kind or while it has none. */
    @Nullable
    public TerminalSession paneShell(long paneId) {
        TilingPane pane = mStack.pane(paneId);
        return pane == null || pane.kind() != PaneKind.SHELL ? null : shellOf(paneId);
    }

    /** What pane {@code paneId}'s shell titles itself now; null for another kind or none. */
    @Nullable
    public String shellTitle(long paneId) {
        TilingPane pane = mStack.pane(paneId);
        if (pane == null || pane.kind() != PaneKind.SHELL) return null;
        TerminalSession shell = shellOf(paneId);
        return shell == null ? null : shell.getTitle();
    }

    /**
     * Moves pane {@code paneId} to {@code place}, last in it ({@link TilingStack#movePane});
     * the place in front stays. False when nothing moved.
     */
    public boolean movePane(long paneId, @NonNull Place place) {
        if (mDestroyed) return false;
        int before = currentLevel();
        if (!mStack.movePane(paneId, place)) return false;
        afterRearrange(before);
        return true;
    }

    /**
     * Moves the whole window holding pane {@code pane} to Workspace {@code place},
     * last in it: every pane and tab of it goes, and it keeps its split and its name there (Overview,
     * a window taken by its title bar). The place in front stays. False for Home, the window's own
     * Workspace, or when nothing moved; a pane outside every window moves alone.
     */
    public boolean moveWindow(long pane, @NonNull Place place) {
        if (mDestroyed || place.isHome()) return false;
        Place from = mStack.placeOf(pane);
        if (from == null || from.isHome() || from.equals(place)) return false;
        TilingWorkspace source = mStack.workspace(from.workspaceNumber());
        if (source == null) return false;
        Windows.Metrics metrics = metrics();
        Windows.State sourceState = windowsOf(source, metrics);
        int window = sourceState.windowOf(shownTabOf(source, pane));
        if (window < 0) return movePane(pane, place);
        Windows.Window moving = sourceState.windows.get(window);
        TilingWorkspace target = mStack.workspace(place.workspaceNumber());
        Windows.State targetState = target == null ? Windows.State.EMPTY : windowsOf(target, metrics);
        // Each pane's other tabs, read before anything moves.
        long[] leaves = moving.panes();
        // Each pane's tab group in order (the pane itself, the shown tab, among them), read before anything moves.
        List<List<Long>> tabs = new ArrayList<>(leaves.length);
        for (long leaf : leaves) tabs.add(tabOrderOf(source, leaf));
        long lit = Windows.shapes(sourceState, metrics).get(window).lead;
        int before = currentLevel();
        long first = TilingStack.NO_PANE;
        for (int i = 0; i < leaves.length; i++) {
            // The Workspace is found again by the first pane moved: one emptied behind may renumber it.
            Place to = first == TilingStack.NO_PANE ? place : mStack.placeOf(first);
            if (to == null || !mStack.movePane(leaves[i], to)) continue;
            if (first == TilingStack.NO_PANE) first = leaves[i];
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
        if (first == TilingStack.NO_PANE) return false;
        // The pane the window had lit is lit there.
        if (lit != TilingStack.NO_PANE) mStack.focusInWorkspace(lit);
        Place landed = mStack.placeOf(first);
        TilingWorkspace arrived = landed == null ? null : mStack.workspace(landed.workspaceNumber());
        if (arrived != null) {
            mWindows.put(arrived, Windows.withWindow(arrived == target ? targetState : Windows.State.EMPTY, moving));
        }
        if (source.panes().isEmpty()) mWindows.remove(source);
        else mWindows.put(source, Windows.withoutWindow(sourceState, window));
        afterRearrange(before);
        return true;
    }

    /** The tab shown in front of {@code pane}'s tab group in {@code workspace}, or {@code pane} itself. */
    private static long shownTabOf(@NonNull TilingWorkspace workspace, long pane) {
        for (TileGroup group : workspace.groups()) {
            if (group.mode() != TileGroup.Mode.TABS || group.panes().size() < 2) continue;
            for (TilingPane w : group.panes()) if (w.id() == pane) return group.active().id();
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
            for (TilingPane w : group.panes()) {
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
        afterRearrange(before);
        return true;
    }

    @Override
    public int addDisplayPlace(int number) {
        if (mDestroyed) return 0;
        int before = currentLevel();
        int at = mStack.addDisplayPlace(number);
        if (at == 0) return 0;
        // The X11 display shows in the place, not as a pane (ADR 0055 §2): an open one moves in.
        TilingPane display = mStack.firstOfKind(PaneKind.DISPLAY);
        if (display != null) mStack.moveIntoDisplayPlace(display.id());
        afterRearrange(before);
        // Moving the display in may have emptied a Workspace before the place: its number now.
        return mStack.displayPlaceNumber();
    }

    @Override
    public boolean removeDisplayPlace() {
        if (mDestroyed) return false;
        int before = currentLevel();
        if (!mStack.removeDisplayPlace()) return false;
        afterRearrange(before);
        return true;
    }

    /**
     * Pane {@code paneId} joins {@code targetId}'s tile as a tab, wherever either stands
     * ({@link TilingStack#joinTab}). False when nothing changed.
     */
    public boolean joinTab(long paneId, long targetId) {
        if (mDestroyed) return false;
        int before = currentLevel();
        if (!mStack.joinTab(paneId, targetId)) return false;
        afterRearrange(before);
        return true;
    }

    // ---- a held mark's pane menu (#425) ---------------------------------------------------------

    /**
     * Pane {@code paneId} takes {@code targetId}'s slot in their Workspace's tile order (a mark
     * dragged sideways onto another): before it when it came from the right, after it from the
     * left; a pane sharing a tile leaves it. False when nothing moved (a Float, another Workspace's pane, the same slot).
     */
    public boolean reorderPane(long paneId, long targetId) {
        if (mDestroyed || paneId == targetId) return false;
        Place place = mStack.placeOf(paneId);
        if (place == null || place.isHome() || !place.equals(mStack.placeOf(targetId))) return false;
        TilingWorkspace workspace = mStack.workspace(place.workspaceNumber());
        TilingPane pane = mStack.pane(paneId);
        TilingPane target = mStack.pane(targetId);
        if (workspace == null || pane == null || target == null || pane.isFloat() || target.isFloat())
            return false;
        int from = groupIndexOf(workspace, paneId);
        int to = groupIndexOf(workspace, targetId);
        boolean alone = workspace.groups().get(from).panes().size() == 1;
        if (from == to && alone) return false;
        // Counted once the pane has left its slot: a lone pane's going shifts the later ones back.
        int index = to < from ? to : (alone ? to : to + 1);
        if (from == to) index = to + 1;
        if (!mStack.moveWithin(paneId, index)) return false;
        if (mView.isResizingGap()) endDragOnChange();
        focusChanged();
        return true;
    }

    /**
     * Stacks pane {@code paneId} below {@code targetId} in its column ({@link TilingStack#stack});
     * refused where the column is full. False when nothing changed.
     */
    public boolean stackPane(long paneId, long targetId) {
        if (mDestroyed) return false;
        int before = currentLevel();
        if (!mStack.stack(paneId, targetId)) return false;
        afterRearrange(before);
        return true;
    }

    /** Pane {@code paneId} leaves its stack or tabs as a tile of its own just after them; false when it shares none. */
    public boolean separatePane(long paneId) {
        if (mDestroyed) return false;
        Place place = mStack.placeOf(paneId);
        TilingWorkspace workspace = place == null || place.isHome() ? null : mStack.workspace(place.workspaceNumber());
        int group = workspace == null ? -1 : groupIndexOf(workspace, paneId);
        if (group < 0 || workspace.groups().get(group).panes().size() < 2) return false;
        if (!mStack.moveWithin(paneId, group + 1)) return false;
        if (mView.isResizingGap()) endDragOnChange();
        focusChanged();
        return true;
    }

    // ---- a pane's moves without a gesture (grill 12-02) ------------------------------------------

    /**
     * The moves a screen reader offers for pane {@code paneId} ({@link PaneMove}), each only
     * where it would change something now: a tile's step along the tile order, swaps and edge steps
     * (none while a pane stands over the Workspace, as a gap drag finds no edge then); a Float's
     * steps of its box; Float or back to the tiles; every other Workspace. None for a pane off the
     * Workspace in front.
     */
    @NonNull
    @Override
    public List<PaneMove> paneMoves(long paneId) {
        List<PaneMove> out = new ArrayList<>();
        TilingPane pane = mStack.pane(paneId);
        Place place = mStack.placeOf(paneId);
        if (mDestroyed || pane == null || place == null || place.isHome() || !isWorkspaceInFront()
            || place.workspaceNumber() != currentLevel()) {
            return out;
        }
        TilingWorkspace workspace = mStack.workspace(place.workspaceNumber());
        if (workspace == null) return out;
        if (pane.isFloat()) {
            FloatGeometry.Room room = floatRoom();
            FloatGeometry.Box box = pane.floatBox();
            if (box != null && room.width > 0f && room.height > 0f) {
                FloatGeometry.Box at = FloatGeometry.clamp(box, room);
                for (PaneMove.Kind kind : FLOAT_STEPS) {
                    if (!PaneMoves.sameBox(at, PaneMoves.floatBox(at, kind, room))) out.add(PaneMove.of(kind));
                }
            }
        } else {
            if (PaneMoves.reorderTarget(workspace, paneId, -1) != TilingStack.NO_PANE) {
                out.add(PaneMove.of(PaneMove.Kind.MOVE_LEFT));
            }
            if (PaneMoves.reorderTarget(workspace, paneId, 1) != TilingStack.NO_PANE) {
                out.add(PaneMove.of(PaneMove.Kind.MOVE_RIGHT));
            }
            boolean over = mStack.fullScreenPane(currentLevel()) != null
                || maximisedOf(workspace) != TilingStack.NO_PANE;
            if (!over && !pane.isMinimised()) {
                Windows.Metrics metrics = metrics(workspace);
                Windows.State state = windowsOf(workspace, metrics);
                for (PaneMove.Kind kind : TILE_STEPS) {
                    if (tileMoved(state, paneId, kind, metrics) != state) out.add(PaneMove.of(kind));
                }
            }
        }
        // The Display place's pane fills it and does not float (ADR 0055).
        if (!mStack.isDisplayPlace(place.workspaceNumber()))
            out.add(PaneMove.of(pane.isFloat() ? PaneMove.Kind.TILE : PaneMove.Kind.FLOAT));
        for (int number = 1; number <= mStack.workspaceCount(); number++) {
            // Only the place's own pane goes to the Display place (ADR 0055).
            if (number != place.workspaceNumber() && !mStack.isDisplayPlace(number))
                out.add(PaneMove.toWorkspace(number, mStack.shownNumber(number)));
        }
        return out;
    }

    /**
     * Runs {@code move} on pane {@code paneId} through the call its gesture ends in: a mark's
     * drag ({@link #reorderPane}), a gap handle's drag (the windows' edge step), a Float's drag
     * ({@link #onFloatBoxChanged}), the pane menu's Float and Send to. False when it is not
     * offered now ({@link #paneMoves}) or nothing changed.
     */
    public boolean runPaneMove(long paneId, @NonNull PaneMove move) {
        if (!paneMoves(paneId).contains(move)) return false;
        TilingPane pane = mStack.pane(paneId);
        Place place = mStack.placeOf(paneId);
        TilingWorkspace workspace = place == null || pane == null ? null : mStack.workspace(place.workspaceNumber());
        if (workspace == null) return false;
        switch (move.kind) {
            case FLOAT:
            case TILE:
                return focusPane(paneId) && toggleFrontFloat();
            case TO_WORKSPACE:
                return movePane(paneId, Place.workspace(move.workspace));
            default:
                break;
        }
        if (pane.isFloat()) {
            FloatGeometry.Room room = floatRoom();
            FloatGeometry.Box box = pane.floatBox();
            if (box == null) return false;
            onFloatBoxChanged(paneId, PaneMoves.floatBox(FloatGeometry.clamp(box, room), move.kind, room));
            return true;
        }
        if (move.kind == PaneMove.Kind.MOVE_LEFT || move.kind == PaneMove.Kind.MOVE_RIGHT) {
            int step = move.kind == PaneMove.Kind.MOVE_LEFT ? -1 : 1;
            return reorderPane(paneId, PaneMoves.reorderTarget(workspace, paneId, step));
        }
        if (mView.isResizingGap()) endDragOnChange();
        Windows.Metrics metrics = metrics(workspace);
        Windows.State state = windowsOf(workspace, metrics);
        Windows.State next = tileMoved(state, paneId, move.kind, metrics);
        if (next == state) return false;
        mWindows.put(workspace, next);
        focusChanged();
        render();
        scheduleSave();
        return true;
    }

    /** The windows after a tile's swap or edge step; {@code state} itself where it changes nothing. */
    @NonNull
    private Windows.State tileMoved(@NonNull Windows.State state, long paneId, @NonNull PaneMove.Kind kind,
                                 @NonNull Windows.Metrics metrics) {
        int direction = PaneMoves.swapDirection(kind);
        if (direction >= 0) return PaneMoves.swapped(state, paneId, direction, metrics);
        // The resize keys' step: a tenth of a window across, a tenth of the room down.
        float across = NUDGE * metrics.width / Math.max(1, Windows.windowsShown(metrics.width, mDensity, metrics.gap));
        return PaneMoves.resized(state, paneId, kind, across, NUDGE * metrics.height, metrics);
    }

    /** A tile's swaps and edge steps, in the order a screen reader lists them. */
    private static final PaneMove.Kind[] TILE_STEPS = {PaneMove.Kind.SWAP_LEFT, PaneMove.Kind.SWAP_RIGHT,
        PaneMove.Kind.SWAP_UP, PaneMove.Kind.SWAP_DOWN, PaneMove.Kind.WIDER, PaneMove.Kind.NARROWER,
        PaneMove.Kind.TALLER, PaneMove.Kind.SHORTER};
    /** A Float's steps of its box, in the order a screen reader lists them. */
    private static final PaneMove.Kind[] FLOAT_STEPS = {PaneMove.Kind.MOVE_LEFT, PaneMove.Kind.MOVE_RIGHT,
        PaneMove.Kind.MOVE_UP, PaneMove.Kind.MOVE_DOWN, PaneMove.Kind.WIDER, PaneMove.Kind.NARROWER,
        PaneMove.Kind.TALLER, PaneMove.Kind.SHORTER};

    /**
     * Minimises pane {@code paneId} or shows it again ({@link TilingStack#setMinimised}): it
     * keeps its mark, dimmed, and a tap on the mark (focusing it) shows it. Minimised, it leaves its
     * window and its neighbour takes the space; shown again, it goes where a new window would
     * ({@code WindowPlacement}). False when nothing changed.
     */
    public boolean setPaneMinimised(long paneId, boolean minimised) {
        if (mDestroyed) return false;
        if (mView.isResizingGap()) endDragOnChange();
        if (!mStack.setMinimised(paneId, minimised)) return false;
        focusChanged();
        return true;
    }

    /** Maximises tile {@code paneId}, or puts it back ({@link TilingStack#setMaximised}); false when nothing changed. */
    public boolean togglePaneMaximised(long paneId) {
        TilingPane pane = mStack.pane(paneId);
        if (mDestroyed || pane == null) return false;
        if (mView.isResizingGap()) endDragOnChange();
        if (!mStack.setMaximised(paneId, !pane.isMaximised())) return false;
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

    /** Whether pane {@code paneId}'s content takes a scale of its own (a Wayland app's window). */
    public boolean paneTakesScale(long paneId) {
        TilingPane pane = mStack.pane(paneId);
        TilingPaneContent content = pane == null ? null : mHost.content(pane.kind());
        return content != null && content.takesScale(paneId, contentIdOf(pane));
    }

    /** Puts out pane {@code paneId}'s Scale control; false when its content has none or is not shown. */
    public boolean showPaneScale(long paneId) {
        TilingPane pane = mStack.pane(paneId);
        TilingPaneContent content = pane == null || !mAttached.contains(paneId) ? null
            : mHost.content(pane.kind());
        return content != null && content.showScale(paneId, contentIdOf(pane));
    }

    /**
     * Closes pane {@code paneId} as the Close key does: it is focused first, and a shell running
     * a program asks before it goes ({@link Host#confirmClose}).
     */
    public void closePaneAsked(long paneId) {
        if (mDestroyed || !focusPane(paneId)) return;
        // A Float on Home is focused but closeFocused only looks at a Workspace in front: it closes by id.
        Place place = mStack.placeOf(paneId);
        if (place != null && place.isHome()) closeAsked(paneId);
        else closeFocused();
    }


    private static int groupIndexOf(@NonNull TilingWorkspace workspace, long paneId) {
        return PaneDrop.groupIndexOf(workspace, paneId);
    }

    /** A move under something that covers the screen: nobody would see it slide. */
    private boolean mUnseen;

    /** Runs {@code moves} behind a page that covers the launcher: the place it goes to is there at once. */
    public void unseen(@NonNull Runnable moves) {
        mUnseen = true;
        try {
            moves.run();
        } finally {
            mUnseen = false;
        }
    }

    /** Goes to {@code place}, landing on the pane it last had focused; false when it is not there. */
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
     * Panes moved between or within places: a Workspace left empty goes and the ones below it
     * renumber, so the place in front may stand at another level now.
     */
    private void afterRearrange(int levelBefore) {
        if (mView.isResizingGap()) endDragOnChange();
        // Another Workspace may be in front under the same number.
        noteLastWorkspace();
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
        long focused = workspace == null ? TilingStack.NO_PANE : mStack.focusedPaneId();
        TilingPane pane = focused == TilingStack.NO_PANE ? null : mStack.pane(focused);
        // The Display place's pane is not split: a new terminal opens as from the place (a new Workspace).
        if (workspace == null || pane == null || pane.isFloat() || pane.isMinimised()
            || workspace.isDisplayPlace()) {
            openTerminal();
            return;
        }
        if (mView.isResizingGap()) endDragOnChange();
        Windows.Metrics metrics = metrics();
        Windows.State before = windowsOf(workspace, metrics);
        splitThe(goesBeside(otherWay, before, metrics, focused), workspace, before, metrics, focused,
            () -> openShellTile(null));
    }

    /**
     * Which way {@link #split()} ({@code otherWay}: leader+Shift+J) would split the focused pane
     * now: true side by side, false one over the other. Null where it would not split at all (Home
     * in front, a Float, the Display place: a new terminal opens instead). The hint strip names
     * the key by this answer, so the two never disagree.
     */
    @Nullable
    public Boolean splitGoesBeside(boolean otherWay) {
        if (mDestroyed) return null;
        TilingWorkspace workspace = isWorkspaceInFront() ? mStack.workspace(currentLevel()) : null;
        long focused = workspace == null ? TilingStack.NO_PANE : mStack.focusedPaneId();
        TilingPane pane = focused == TilingStack.NO_PANE ? null : mStack.pane(focused);
        if (workspace == null || pane == null || pane.isFloat() || pane.isMinimised()
            || workspace.isDisplayPlace()) return null;
        Windows.Metrics metrics = metrics();
        return goesBeside(otherWay, windowsOf(workspace, metrics), metrics, focused);
    }

    /**
     * What {@link #split()} ({@code otherWay}: the other way) would do now: the way it would go, or
     * what it does where nothing splits. A hint shows this, so it shows what the key then does.
     */
    @NonNull
    public SplitOutcome splitOutcome(boolean otherWay) {
        Boolean beside = splitGoesBeside(otherWay);
        TilingWorkspace workspace = isWorkspaceInFront() ? mStack.workspace(currentLevel()) : null;
        if (beside == null) {
            return workspace == null || workspace.isDisplayPlace() || workspace.panes().isEmpty()
                ? SplitOutcome.NEW_WINDOW : SplitOutcome.NEW_TERMINAL;
        }
        Windows.Metrics metrics = metrics();
        boolean room = workspace != null
            && Windows.split(windowsOf(workspace, metrics), mStack.focusedPaneId(), SPLIT_PROBE, beside, metrics) != null;
        return !room ? SplitOutcome.NO_ROOM : beside ? SplitOutcome.BESIDE : SplitOutcome.BELOW;
    }

    /**
     * What {@code command} (Float, Pop out, Maximise or Full screen) would do now to the pane in
     * front, as the command itself reads it.
     */
    @NonNull
    public PaneOutcome paneOutcome(@NonNull TilingInput.Command command) {
        long id = mStack.focusedPaneId();
        TilingPane pane = mDestroyed || !isWorkspaceInFront() || id == TilingStack.NO_PANE ? null : mStack.pane(id);
        if (pane == null) return PaneOutcome.NO_PANE;
        TilingWorkspace workspace = mStack.workspace(currentLevel());
        // The Display place's pane fills it: it does not float.
        boolean tiled = workspace != null && workspace.isDisplayPlace();
        switch (command) {
            case FLOAT:
                return pane.isFloat() ? PaneOutcome.PUTS_BACK : tiled ? PaneOutcome.REFUSED : PaneOutcome.DOES;
            case POP_OUT:
                return pane.isFloat() && pane.isPinned() ? PaneOutcome.NO_CHANGE
                    : tiled && !pane.isFloat() ? PaneOutcome.REFUSED : PaneOutcome.DOES;
            case MAXIMISE:
                return pane.isFloat() ? PaneOutcome.REFUSED : pane.isMaximised() ? PaneOutcome.PUTS_BACK
                    : pane.isMinimised() ? PaneOutcome.NO_PANE : PaneOutcome.DOES;
            case TOGGLE_FULLSCREEN:
                return frontFullScreen() ? PaneOutcome.PUTS_BACK : PaneOutcome.DOES;
            default:
                return PaneOutcome.NO_PANE;
        }
    }

    /** Who the Workspace in front is ({@link TilingWorkspace#uid()}); 0 on Home. */
    public long frontUid() {
        TilingWorkspace workspace = isWorkspaceInFront() ? mStack.workspace(currentLevel()) : null;
        return workspace == null ? 0L : workspace.uid();
    }

    /** Along the tile's longer side, the other way when {@code otherWay}, and whichever way has room. */
    private boolean goesBeside(boolean otherWay, @NonNull Windows.State before, @NonNull Windows.Metrics metrics,
                               long focused) {
        Windows.Placed at = placedOf(before, focused, metrics);
        boolean beside = at == null || at.right - at.left >= at.bottom - at.top;
        if (otherWay) beside = !beside;
        // Split's own way where the other has no room.
        if (Windows.split(before, focused, SPLIT_PROBE, beside, metrics) == null) beside = !beside;
        return beside;
    }


    /**
     * The pane menu's Split: the focused tile splits side by side
     * ({@code beside}) or stacked with a new terminal. False when nothing tiled is focused or the
     * halves would fall under the minimum pane.
     */
    public boolean splitFocused(boolean beside) {
        if (mDestroyed) return false;
        TilingWorkspace workspace = isWorkspaceInFront() ? mStack.workspace(currentLevel()) : null;
        long focused = workspace == null ? TilingStack.NO_PANE : mStack.focusedPaneId();
        TilingPane pane = focused == TilingStack.NO_PANE ? null : mStack.pane(focused);
        if (workspace == null || pane == null || pane.isFloat() || pane.isMinimised()
            || workspace.isDisplayPlace()) return false;
        if (mView.isResizingGap()) endDragOnChange();
        Windows.Metrics metrics = metrics();
        Windows.State before = windowsOf(workspace, metrics);
        return splitThe(beside, workspace, before, metrics, focused, () -> openShellTile(null));
    }

    /** An id no pane has, to ask whether a split would fit before a terminal is opened for it. */
    private static final long SPLIT_PROBE = Long.MIN_VALUE + 1;

    /**
     * Opens a new terminal beside ({@code beside}) or under {@code focused}, in its window; refused,
     * with nothing opened, where either half would fall under the minimum pane.
     */
    private boolean splitThe(boolean beside, @NonNull TilingWorkspace workspace, @NonNull Windows.State before,
                             @NonNull Windows.Metrics metrics, long focused,
                             @NonNull java.util.function.LongSupplier open) {
        if (Windows.split(before, focused, SPLIT_PROBE, beside, metrics) == null) return false;
        long opened = open.getAsLong();
        if (opened == TilingStack.NO_PANE || opened == focused) {
            focusChanged();
            return false;
        }
        Windows.State split = Windows.split(Windows.remove(before, opened), focused, opened, beside, metrics);
        if (split != null) mWindows.put(workspace, split);
        focusChanged();
        return true;
    }

    /**
     * The windows of {@code workspace}: as last laid out, else read from its saved state, brought up to
     * the stack's tiles now.
     */
    @NonNull
    private Windows.State windowsOf(@NonNull TilingWorkspace workspace, @NonNull Windows.Metrics metrics) {
        return PaneDrop.windowsOf(workspace, mWindows, metrics);
    }

    /** {@code id}'s place in {@code state} laid out in {@code metrics}; null when it has none. */
    @Nullable
    private static Windows.Placed placedOf(@NonNull Windows.State state, long id, @NonNull Windows.Metrics metrics) {
        for (Windows.Placed p : Windows.arrange(state, metrics).placed) if (p.id == id) return p;
        return null;
    }


    /** The windows' room now: the viewport as laid out with the keyboard down, and the least pane. */
    @NonNull
    private Windows.Metrics metrics() {
        ScrollingLayoutPolicy.Viewport viewport = viewport();
        float[] cell = cellSize();
        Windows.Metrics metrics = new Windows.Metrics(viewport.width, viewport.height, viewport.gap, mDensity,
            MIN_PANE_COLUMNS * cell[0], MIN_PANE_ROWS * cell[1]).withLinuxAlone(mLook.linuxAppsAlone())
            .withPassing(laidSearchGrowthPx() - laidDockTakesPx()).withLeast(this::leastWidthOf);
        boolean terminals = mLook.frameSinglePane();
        boolean displays = mLook.frameSingleDisplay();
        // A window of one tile that keeps no frame fills the screen: it reaches past the room to the bare
        // room. With every one framed the windows stand as far apart: a pushed pane has the margin to go to.
        return metrics.withBare(mRoom.left - mBareRoom.left, mRoom.top - mBareRoom.top,
            mBareRoom.right - mRoom.right, edgePx(),
            terminals || displays ? id -> showsDisplay(id) ? displays : terminals : null)
            .withSides(mSideLeftPx, mSideRightPx);
    }

    /** The least width, in px, a Linux host window's app can be shown in, by its id, 0 when it says none; null: not known. */
    @Nullable private java.util.function.LongToDoubleFunction mLinuxLeastWidth;

    public void setLinuxLeastWidth(@Nullable java.util.function.LongToDoubleFunction leastWidth) {
        mLinuxLeastWidth = leastWidth;
    }

    /** The least width, in px, pane {@code id}'s Linux app can be shown in; 0 for any other pane. */
    private double leastWidthOf(long id) {
        Long linuxId = mLinux.get(id);
        return linuxId == null || mLinuxLeastWidth == null ? 0d : mLinuxLeastWidth.applyAsDouble(linuxId);
    }

    /** Whether pane {@code id} shows a Linux app or the X11 Display, not a terminal. */
    private boolean showsDisplay(long id) {
        TilingPane pane = mStack.pane(id);
        return pane != null && (pane.kind() == PaneKind.LINUX_APP || pane.kind() == PaneKind.DISPLAY);
    }

    /** {@link #metrics()} with {@code workspace}'s Fit panes: what every resize of its panes goes by. */
    @NonNull
    private Windows.Metrics metrics(@NonNull TilingWorkspace workspace) {
        return metrics().withFits(workspace.fitPanes());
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

    // ---- past the screen's edges (Beyond) ---------------------------------------------------------

    /**
     * The Workspace the Assistant stands beside, none for Home's row. From leaving that Workspace until Home's row
     * stands on a page of Home's own again; the Assistant stays where it is when that Workspace closes.
     */
    private final RememberedWorkspace mAssistantBy = new RememberedWorkspace();

    /** The Workspace the Assistant stands beside, by its number; 0 beside Home. Means nothing while Home's row is elsewhere. */
    public int assistantStandsBy() {
        int number = mAssistantBy.number(mStack);
        if (number > mStack.reachableCount()) {
            // It closed at the end of the row: beside the last one there is.
            number = mStack.reachableCount();
            mAssistantBy.set(mStack, number);
        }
        // Beside Home, Workspace 1 ends Home's own row.
        return mAxis.sideways() && number <= 1 ? 0 : number;
    }

    /** {@link #assistantStandsBy} while the Assistant is in front; else 0. */
    private int frontAssistantBy() {
        return isWorkspaceInFront() || !mHost.homeRow().rowOnAssistant() ? 0 : assistantStandsBy();
    }

    /** The Assistant, out of sight now, stands beside Workspace {@code number}. */
    private void standAssistantBy(int number) {
        mAssistantBy.set(mStack, number);
        mHost.homeRow().turnToAssistant();
    }

    /** The Assistant in front of an activity made anew stands beside Workspace {@code number} again. */
    public void restoreAssistantBy(int number) {
        if (!mDestroyed && number > 0 && mStack.workspace(number) != null) mAssistantBy.set(mStack, number);
    }

    /** Home's row stands on a page of Home's own: the Assistant is beside Home again. */
    public void onRowOnHome() {
        boolean wasBeside = assistantStandsBy() > 0;
        mAssistantBy.forget();
        // What is kept ready was round that Workspace.
        if (wasBeside && !mDestroyed) AtOnce.post(mView, mHomeFloorRender);
    }

    /** What lies {@code direction} ({@link Windows#LEFT} to {@link Windows#DOWN}) of the place in front. */
    @Nullable
    private Beyond beyond(int direction) {
        if (mDestroyed) return null;
        return Beyond.of(direction, currentLevel(), frontAssistantBy(), mHasHome && mHost.homeRow().assistantShows(), mAxis,
            firstLevel(), lastLevel());
    }

    /** Whether there is a place {@code direction} of the one in front. */
    private boolean leads(int direction) {
        Beyond there = beyond(direction);
        return there != null && there.exists;
    }

    /** Goes past the screen's edge to the place {@code direction} of the one in front; false where none is. */
    public boolean goBeyond(int direction) {
        Beyond there = beyond(direction);
        if (there == null || !there.exists) return false;
        if (there.assistant) return goToAssistant();
        if (there.level > 0) return goTo(Place.workspace(there.level));
        if (frontAssistantBy() == 0) return goTo(Place.home(homePageEntered()));
        mHost.homeRow().turnToHome(true);
        return true;
    }

    /** From a Workspace to the Assistant beside it; false where it stands beside Home alone, or is off. */
    public boolean goToAssistant() {
        Beyond there = beyond(Windows.LEFT);
        if (there == null || !there.assistant) return false;
        leaveNavigation();
        standAssistantBy(currentLevel());
        mToAssistant = true;
        try {
            return goTo(Place.home(mStack.homePage()));
        } finally {
            mToAssistant = false;
        }
    }

    /** Home's row comes in front for the Assistant's page, not for Home's own. */
    private boolean mToAssistant;

    /** The direction a step through the places goes ({@code -1} back, 1 on): Home, then the Workspaces. */
    private int stepDirection(int step) {
        int level = currentLevel();
        if (mAxis.sideways() && Math.min(level, level + step) <= 0 && frontAssistantBy() == 0)
            return step < 0 ? Windows.LEFT : Windows.RIGHT;
        return step < 0 ? Windows.UP : Windows.DOWN;
    }

    /** Whether there is a place {@code step} (-1 up, 1 down) from the one in front, Home at the top. */
    public boolean canStepPlace(int step) {
        return !mDestroyed && step != 0 && leads(stepDirection(step));
    }

    /** The place badge's screen-reader step; false when there is no place there. */
    public boolean stepPlaceAsked(int step) {
        return canStepPlace(step) && goBeyond(stepDirection(step));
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

    /**
     * Next and Previous window (leader+] and [): the window right or left of the focused pane's,
     * as the row swipe goes ({@link #stepWindow}); from a Float or nothing focused, nothing.
     */
    private void stepFrontPane(int step) {
        long id = mStack.focusedPaneId();
        if (id != TilingStack.NO_PANE) stepWindow(id, step);
    }

    /** The share of a window a resize key moves an edge by. */
    static final float NUDGE = 0.1f;
    /** The sizes the width keys step through: a third, a half, two thirds. */
    private static final float[] SIZE_STEPS = {1f / 3f, 0.5f, 2f / 3f};

    /**
     * The pane size actions: Increase and Decrease width and height move the focused pane's own
     * edge by a tenth of its window ({@link Windows#nudge}); Next and Previous pane size step it
     * through {@link #SIZE_STEPS}; Maximise fills its pane and back.
     */
    private void resizeFront(@NonNull TilingInput.Command command) {
        long id = mStack.focusedPaneId();
        TilingWorkspace workspace = isWorkspaceInFront() ? mStack.workspace(currentLevel()) : null;
        TilingPane pane = id == TilingStack.NO_PANE ? null : mStack.pane(id);
        if (workspace == null || pane == null || pane.isFloat()) return;
        if (mView.isResizingGap()) endDragOnChange();
        if (command == TilingInput.Command.MAXIMISE) {
            togglePaneMaximised(id);
            return;
        }
        Windows.State state = mWindows.get(workspace);
        if (state == null) return;
        Windows.Metrics metrics = metrics(workspace);
        float across = NUDGE * metrics.width / Math.max(1, Windows.windowsShown(metrics.width, mDensity, metrics.gap));
        float down = NUDGE * metrics.height;
        Windows.State next;
        switch (command) {
            case WIDTH_DECREASE: next = Windows.nudge(state, id, true, -across, metrics); break;
            case WIDTH_INCREASE: next = Windows.nudge(state, id, true, across, metrics); break;
            case HEIGHT_DECREASE: next = Windows.nudge(state, id, false, -down, metrics); break;
            case HEIGHT_INCREASE: next = Windows.nudge(state, id, false, down, metrics); break;
            case SIZE_NEXT:
            case SIZE_PREVIOUS: {
                int step = command == TilingInput.Command.SIZE_NEXT ? 1 : -1;
                int at = Math.floorMod(mSizeStep.getOrDefault(id, 1) + step, SIZE_STEPS.length);
                mSizeStep.put(id, at);
                next = Windows.withSize(state, id, SIZE_STEPS[at], metrics);
                break;
            }
            default: return;
        }
        if (next == state) return;
        mWindows.put(workspace, next);
        mResizes++;
        render();
        scheduleSave();
    }

    private int mResizes;

    /** How many times a pane was given another size by hand, dragged or by a key. */
    public int resizes() {
        return mResizes;
    }

    /** Where the first gap between two panes in front stands, in window px; false when there is none. */
    public boolean gapInWindow(@NonNull android.graphics.Rect out) {
        return isWorkspaceInFront() && mView.gapInWindow(currentLevel(), out);
    }

    /** Whether the panes of a Workspace fold into tabs, one shown at a time, with no gap between any. */
    public boolean foldsPanes() {
        return mLook.keyboardMode() == KeyboardFold.Mode.FOLD;
    }

    /** The size step each pane's width keys last took ({@link #SIZE_STEPS}), by pane. */
    @NonNull private final Map<Long, Integer> mSizeStep = new HashMap<>();



    /** Leader+O: the focused tile floats and pins to every Workspace, as the pane menu's Float and pin. */
    private void popOutFront() {
        long id = mStack.focusedPaneId();
        TilingPane pane = id == TilingStack.NO_PANE ? null : mStack.pane(id);
        if (pane == null || !isWorkspaceInFront()) return;
        if (!pane.isFloat() && !toggleFrontFloat()) return;
        if (!pane.isPinned()) toggleFrontPin();
    }

    /** Whether {@code shell} is a pane's of this desktop, shown or parked: nothing else touches it. */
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
     * Names the window of the Workspace in front that holds pane {@code pane},
     * blank to clear it; its Dock mark and Overview card say it. False when no window holds it.
     */
    public boolean renameFrontWindow(long pane, @Nullable String name) {
        TilingWorkspace workspace = !mDestroyed && isWorkspaceInFront() ? mStack.workspace(currentLevel()) : null;
        Windows.State state = workspace == null ? null : mWindows.get(workspace);
        int window = state == null ? -1 : windowHolding(Windows.shapes(state, metrics()), pane);
        if (window < 0 || window >= state.windows.size()) return false;
        Windows.State next = Windows.named(state, window, name);
        mWindows.put(workspace, next);
        focusChanged();
        scheduleSave();
        return true;
    }

    /**
     * Closes every pane and tab of the front Workspace's window holding pane {@code pane}, each as
     * its own Close does (a running program asks first). False when no window holds it.
     */
    public boolean closeFrontWindow(long pane) {
        List<Windows.Shape> windows = frontWindows();
        int window = mDestroyed ? -1 : windowHolding(windows, pane);
        if (window < 0) return false;
        // A window's leaf is its tab group's active tab: every tab of the group goes with it.
        java.util.LinkedHashSet<Long> panes = new java.util.LinkedHashSet<>();
        for (long id : windows.get(window).ids) panes.addAll(tabsOf(id));
        for (long id : panes) closePaneAsked(id);
        return true;
    }

    /** The index in {@code windows} of the window holding {@code pane}, or -1. */
    private static int windowHolding(@NonNull List<Windows.Shape> windows, long pane) {
        for (int i = 0; i < windows.size(); i++) if (windows.get(i).holds(pane)) return i;
        return -1;
    }

    // ---- Floats (#421) ---------------------------------------------------------------------------

    /**
     * The focused pane of the Workspace in front floats above its tiles, or a Float tiles again
     * (last, as a new column or split). Focus stays on it. False on Home, whose panes are all
     * Floats, or with nothing focused.
     */
    public boolean toggleFrontFloat() {
        if (mDestroyed || !isWorkspaceInFront()) return false;
        long id = mStack.focusedPaneId();
        TilingPane pane = id == TilingStack.NO_PANE ? null : mStack.pane(id);
        if (pane == null) return false;
        if (mView.isResizingGap()) endDragOnChange();
        TilingWorkspace workspace = mStack.workspace(currentLevel());
        boolean toTile = pane.isFloat();
        if (!toTile && workspace != null) {
            Windows.Metrics metrics = metrics();
            Windows.Slot slot = Windows.slotOf(windowsOf(workspace, metrics), id, metrics);
            if (slot != null) mFloatSlots.put(id, slot);
        }
        if (!mStack.setFloat(id, !pane.isFloat())) return false;
        if (toTile && workspace != null) {
            // It comes back to the place it left, unless the layout changed meanwhile.
            Windows.Slot slot = mFloatSlots.remove(id);
            if (slot != null) {
                Windows.Metrics metrics = metrics();
                mWindows.put(workspace, Windows.restore(windowsOf(workspace, metrics), id, slot, metrics));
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

    /** Whether the pane in focus of the Workspace in front is full screen; false on Home. */
    public boolean frontFullScreen() {
        return isWorkspaceInFront() && mStack.fullScreenPane(currentLevel()) != null;
    }

    /**
     * Makes the pane in focus of the Workspace in front take the whole room (the layout stays as
     * it was under it), or gives the room back. False on Home, with no pane in focus, or when it
     * already is so.
     */
    public boolean setFrontFullScreen(boolean fullScreen) {
        if (mDestroyed || !isWorkspaceInFront()) return false;
        TilingPane current = mStack.fullScreenPane(currentLevel());
        long id = fullScreen ? mStack.focusedPaneId() : current == null ? TilingStack.NO_PANE : current.id();
        if (id == TilingStack.NO_PANE || !mStack.setFullScreen(id, fullScreen)) return false;
        if (mView.isResizingGap()) endDragOnChange();
        // The Dock goes, or comes back, in the pass this asks for: the panes are laid out for its room now.
        mDockRoom.setEmpty();
        if (mFullScreenGrowth != null) mFullScreenGrowth.accept(mDockRoom);
        int wider = mView.getWidth() > 0 ? mDockRoom.left + mDockRoom.right : 0;
        int taller = 0;
        if (fullScreen) {
            mFullScreenFromWidth = plainRoom() ? mView.getWidth() : 0;
            mFullScreenFromHeight = mView.getHeight();
            if (plainRoom()) taller = mDockRoom.bottom;
        } else {
            wider = -wider;
            if (plainRoom() && mView.getWidth() == mFullScreenFromWidth) {
                taller = Math.min(0, mFullScreenFromHeight - mView.getHeight());
            }
        }
        if (wider != 0 || taller != 0) followRoomAhead(wider, taller);
        else focusChanged();
        return true;
    }

    /** The change of focus, laid out for the view {@code widerPx} wider and {@code tallerPx} taller, as the Dock's pass makes it. */
    private void followRoomAhead(int widerPx, int tallerPx) {
        onRoomChanging();
        mRoomAheadWidthPx = widerPx;
        mRoomAheadLeftPx = widerPx == 0 ? 0 : widerPx < 0 ? -mDockRoom.left : mDockRoom.left;
        mRoomAheadPx = tallerPx;
        focusChanged();
        // Behind that pass, which ends this itself where the view's size changed; a Dock that did
        // not come or go after all gives its room back.
        AtOnce.post(mView, () -> {
            if (mRoomAheadPx != 0 || mRoomAheadWidthPx != 0) onRoomChanged();
        });
    }

    /**
     * Says what the Dock gives the view at each side as a pane goes full screen, px, and for one at the side
     * what it takes again after; null or nothing: not known.
     */
    @Nullable private java.util.function.Consumer<android.graphics.Rect> mFullScreenGrowth;
    @NonNull private final android.graphics.Rect mDockRoom = new android.graphics.Rect();

    public void setFullScreenGrowth(@Nullable java.util.function.Consumer<android.graphics.Rect> growth) {
        mFullScreenGrowth = growth;
    }

    /** The view's size when a pane last went full screen; the width is 0 where it says nothing. */
    private int mFullScreenFromWidth;
    private int mFullScreenFromHeight;

    /** Whether only the Dock decides the room's height: no keyboard and no search takes a share. */
    private boolean plainRoom() {
        return mView.getWidth() > 0 && !keyboardTakesRoom() && mSearchGrowthPx == 0;
    }

    /**
     * The focused Float shows on every Workspace, or (pinned already) only on its own place again.
     * False when the focused pane is a tile, or nothing is focused.
     */
    public boolean toggleFrontPin() {
        if (mDestroyed) return false;
        long id = mStack.focusedPaneId();
        TilingPane pane = id == TilingStack.NO_PANE ? null : mStack.pane(id);
        if (pane == null || !pane.isFloat()) return false;
        if (!mStack.setPinned(id, !pane.isPinned())) return false;
        focusChanged();
        return true;
    }

    /**
     * Home's pages changed (one added or gone) or another came in front: the stack keeps a page
     * per Home page, and the Floats of the page in front show.
     *
     * @param turning the finger turned the page and it is still settling: with no Float on either
     *                page nothing the render works out is in sight, so it waits for
     *                {@link #onHomePageAtRest} rather than take the first frame of the settle
     */
    public void onHomePagesChanged(boolean turning) {
        if (!mDestroyed && !takeHomePages(turning)) tellFrontChanged();
    }

    /** {@link #onHomePagesChanged}; whether it rendered, which tells the {@link FrontListener} by itself. */
    private boolean takeHomePages(boolean turning) {
        if (!mHasHome) return false;
        boolean floats = homeFloatsShown();
        boolean pages = syncHomePages();
        if (!syncHomePage() && !pages) return false;
        if (!pages && isWorkspaceInFront()) {
            // The render that brings Home in front shows that page's Floats; a drag toward Home, until it lands, the page's before.
            scheduleSave();
            return false;
        }
        if (turning && !pages && !floats && !homeFloatsShown()) {
            mRenderAtRest = true;
            return false;
        }
        focusChanged();
        return true;
    }

    /** What the front shows may have changed with no render to say so. */
    private void tellFrontChanged() {
        FrontListener listener = mFrontListener;
        if (listener != null) listener.onFrontChanged();
    }

    /** A Linux app's name or icon may have changed: who shows the panes reads both again. */
    public void linuxAppsChanged() {
        tellFrontChanged();
        FrontListener listener = mFrontListener;
        if (listener != null) listener.paneIconsChanged();
    }

    /** The page the finger turned to stands: the render {@link #onHomePagesChanged} left for it. */
    public void onHomePageAtRest() {
        if (mDestroyed || !mRenderAtRest) return;
        focusChanged();
    }

    /** A page turn's render waits for the page to land. */
    private boolean mRenderAtRest;

    private boolean homeFloatsShown() {
        Place place = mStack.current();
        return place.isHome() && !mStack.homeFloats(place.homePage()).isEmpty();
    }

    /**
     * The stack's Home pages follow Home's by id: a page removed or moved anywhere keeps every
     * other page's Floats on their own page ({@link TilingStack#setHomePages}). True when they moved.
     */
    private boolean syncHomePages() {
        if (!mHasHome) return false;
        List<Integer> ids = mHost.homeRow().homePageIds();
        if (ids.isEmpty() || ids.equals(mStack.homePageIds())) return false;
        mStack.setHomePages(ids);
        return true;
    }

    /**
     * A tap on Home beside its Floats (Home's float layer heard it and let the focus go): the Float
     * that had it keeps none, so nothing gives it back until it is pressed again.
     */
    public void onTapBesideHomeFloats() {
        if (mDestroyed || isWorkspaceInFront()) return;
        if (mStack.clearHomeFocus()) scheduleSave();
    }

    /** The stack's Home page is the one Home shows, behind a Workspace too; true when it moved. */
    private boolean syncHomePage() {
        return mStack.showHomePage(mHost.homeRow().homePageInFront());
    }

    /** Full screen on, or off; false on Home or with no pane in focus. */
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
        return isWorkspaceInFront() ? workspaceName(currentLevel()) : null;
    }

    /** The name Workspace {@code number} goes by; null when it has none or is gone. */
    @Nullable
    public String workspaceName(int number) {
        TilingWorkspace workspace = mStack.workspace(number);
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
        for (TilingPane pane : workspace.panes()) {
            Long linuxId = mLinux.get(pane.id());
            String key = linuxId == null || apps == null ? null : apps.launchKey(linuxId);
            if (key == null) key = mRelaunch.keyOf(pane.id());
            if (key != null && !key.isEmpty()) keys.put(pane.id(), key);
        }
        return SavedWorkspace.of(mStack, number, keys);
    }

    /** Whether this desktop's activity is still alive. */
    public boolean isLive() {
        return !mDestroyed;
    }

    /**
     * The Workspace holding pane {@code paneId} was saved as {@code name}, saved Workspace
     * {@code savedId}: it takes the name and the mark. False when no Workspace holds the pane.
     */
    public boolean nameWorkspaceOf(long paneId, @NonNull String name, @Nullable String savedId) {
        Place place = mDestroyed ? null : mStack.placeOf(paneId);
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
        return numberHolding(saved, name) > 0;
    }

    /** The number of the first Workspace that is {@code saved}'s, as {@link #holdsSaved}; 0 for none. */
    private int numberHolding(@NonNull SavedWorkspace saved, @NonNull String name) {
        for (int number = 1; number <= mStack.workspaceCount(); number++) {
            TilingWorkspace workspace = mStack.workspace(number);
            if (workspace == null) continue;
            if (saved.id() != null ? saved.id().equals(workspace.savedId()) : name.equals(workspace.name())) return number;
        }
        return 0;
    }

    /**
     * Opens saved Workspace {@code saved}, named {@code name}: goes to the Workspace already holding
     * it, so its programs and agent conversations never run twice; else loads it as a new Workspace
     * and goes there. False when nothing opened.
     */
    public boolean openSaved(@NonNull SavedWorkspace saved, @NonNull String name) {
        if (mDestroyed) return false;
        int held = numberHolding(saved, name);
        if (held > 0) return goTo(Place.workspace(held));
        return loadSaved(saved, name, true);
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
     * pane they open goes into its saved pane ({@link LinuxRelaunch}); a Linux app that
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
                mRelaunch.await(app.paneId, app.appId, app.key);
                relaunched.add(app.paneId);
            } else {
                // No Linux windows here: nothing can open again in it.
                Logger.logWarn(LOG_TAG, "No Linux windows to launch " + app.appId + " again into");
                mStack.close(app.paneId);
            }
        }
        if (apps != null && !loaded.linux.isEmpty()) apps.relaunch(loaded.linux, LIVE_ANSWER);
        armRelaunchBackstop(relaunched);
        long first = TilingStack.NO_PANE;
        for (long id : loaded.ids.values()) {
            if (mStack.pane(id) != null) {
                first = id;
                break;
            }
        }
        if (first == TilingStack.NO_PANE) {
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

    /** A relaunch found its app and launched it from catalogue key {@code key}: its pane is claimed by it. */
    void relaunchLaunched(long paneId, @NonNull String key) {
        if (mDestroyed || !mRelaunch.isWaiting(paneId)) return;
        mRelaunch.await(paneId, mRelaunch.appIdOf(paneId), key);
    }

    /** A relaunch found no app to launch: its tile closes at once, saying so. */
    void relaunchNotFound(long paneId) {
        if (mDestroyed || !mRelaunch.isWaiting(paneId)) return;
        TilingPane pane = mStack.pane(paneId);
        String app = pane == null ? null : pane.name();
        if (app == null || app.trim().isEmpty()) app = pane == null || pane.appId() == null ? "" : pane.appId();
        Logger.logWarn(LOG_TAG, "No Linux app " + app + " to launch again for a saved Workspace");
        closePane(paneId);
        AppNotice.show(mView.getContext(), mView.getContext().getString(R.string.saved_workspace_app_not_found,
            app.isEmpty() ? mView.getContext().getString(R.string.control_bar_kind_linux_app) : app));
    }

    /** Pane {@code waiting} (a relaunch's, or none) shows Linux host window {@code linuxId}; false for none. */
    private boolean slotRelaunched(long waiting, long linuxId, @Nullable String name) {
        if (waiting == TilingStack.NO_PANE || mStack.pane(waiting) == null) return false;
        mLinux.put(waiting, linuxId);
        if (name != null && !name.isEmpty()) mStack.renamePane(waiting, name);
        focusChanged();
        return true;
    }

    private void armRelaunchBackstop(@NonNull List<Long> panes) {
        if (panes.isEmpty()) return;
        List<Long> copy = new ArrayList<>(panes);
        mHandler.postDelayed(() -> relaunchBackstop(copy), LINUX_RELAUNCH_BACKSTOP_MS);
    }

    /** Loaded Linux windows whose apps did not open in time close. */
    private void relaunchBackstop(@NonNull List<Long> panes) {
        if (mDestroyed) return;
        for (long id : panes) {
            if (!mRelaunch.isWaiting(id)) continue;
            Logger.logWarn(LOG_TAG, "A saved Workspace's Linux app did not open in "
                + LINUX_RELAUNCH_BACKSTOP_MS + " ms; its window closes");
            closePane(id);
        }
    }

    // ---- the activity's moments ------------------------------------------------------------------

    /** The service is there: shells still running come back into their panes. */
    public void onServiceConnected() {
        // One went to a separate terminal while no launcher was open to close its pane.
        for (Map.Entry<Long, String> entry : new ArrayList<>(mShells.entrySet()))
            if (com.termux.app.terminal.SeparateTerminals.shared().holds(entry.getValue())) closePane(entry.getKey());
        render();
    }

    /** The start has settled ({@link Host#shellsReady}): panes without a shell get one. */
    public void onShellsReady() {
        render();
    }

    // ---- the other kinds' panes (#419) ----------------------------------------------------------

    /**
     * The Linux windows host has window {@code linuxId} of app {@code appId}. A new one (the user
     * opened an app) opens as a pane after the focused one, in front; one the host
     * {@code replayed} after a restart waits for the replay's end to slot back into its saved
     * pane. A pane already shown here stays where it is.
     */
    public void linuxWindowOpened(long linuxId, @Nullable String appId, @Nullable String name, boolean replayed) {
        linuxWindowOpened(linuxId, appId, name, replayed, false, null);
    }

    /** {@code aside}: what to run once it opened out of sight, the user having gone elsewhere; null to go to it. */
    private void linuxWindowOpened(long linuxId, @Nullable String appId, @Nullable String name, boolean replayed,
                                   boolean deferred, @Nullable Runnable aside) {
        if (mDestroyed || paneOfLinux(linuxId) != TilingStack.NO_PANE) return;
        if (replayed && !mLinuxSettled) {
            mReplayed.add(new LinuxWindowReturn.Running(linuxId, appId));
            return;
        }
        // The pane of an app a loaded saved Workspace launched again goes into its saved tile
        // (#431); only a relaunch's own pane, never one the user opens.
        if (!mRelaunch.isEmpty()) {
            SavedLinuxApps apps = mHost.savedLinuxApps();
            String key = apps == null ? null : apps.claimRelaunched(linuxId);
            if (key == null && apps != null && !deferred) {
                // The runner may hear of the pane just after this does: ask again after it.
                mHandler.post(() -> linuxWindowOpened(linuxId, appId, name, replayed, true, aside));
                return;
            }
            if (key != null && slotRelaunched(mRelaunch.claim(appId, key), linuxId, name)) return;
        }
        PaneSpec spec = PaneSpec.linuxApp(appId == null ? "" : appId, name);
        if (replayed) {
            // Not asked for now: it joins the Workspace in front (else the waiting one) without moving there.
            mLinux.put(openQuietly(spec), linuxId);
            focusChanged();
            return;
        }
        if (aside != null) {
            long id = mStack.openAsWindowAside(spec);
            mLinux.put(id, linuxId);
            focusChanged();
            if (!mStack.current().equals(mStack.placeOf(id))) aside.run();
            return;
        }
        // ADR 0055 §3: an empty Display place takes the app the user opens, full size; the next
        // ones are ordinary panes.
        if (openInDisplayPlace(spec, linuxId)) return;
        openInFront(spec, linuxId);
    }

    /**
     * As {@link #linuxWindowOpened}, for a user who went elsewhere after they opened the app: its
     * pane goes where it would have gone, and the place in front stays. {@code outOfSight} runs when
     * the pane is not in it; an app of a saved Workspace fills its saved tile unannounced.
     */
    public void linuxWindowOpenedAside(long linuxId, @Nullable String appId, @Nullable String name,
                                       @NonNull Runnable outOfSight) {
        linuxWindowOpened(linuxId, appId, name, false, false, outOfSight);
    }

    /** How many times the place in front has changed ({@link TilingStack#moves}). */
    public int moves() {
        return mStack.moves();
    }

    /**
     * The host's replay ended (or there is no host, so nothing will replay): each running app
     * slots back into its saved pane, a saved pane whose app is no longer running closes, and
     * an app no saved pane takes joins as a new window.
     */
    public void linuxReplayEnded() {
        if (mDestroyed) return;
        if (mLinuxSettled && mReplayed.isEmpty()) return;
        List<LinuxWindowReturn.Saved> waiting = new ArrayList<>();
        for (Map.Entry<Long, Long> entry : mLinuxWaiting.entrySet()) {
            TilingPane pane = mStack.pane(entry.getKey());
            if (pane == null) continue;
            waiting.add(new LinuxWindowReturn.Saved(pane.id(), pane.appId(), entry.getValue()));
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
            mLinux.put(openQuietly(PaneSpec.linuxApp(window.appId, null)), window.linuxId);
        }
        int before = currentLevel();
        boolean closed = false;
        TilingWorkspace frontBefore = isWorkspaceInFront() ? mStack.workspace(before) : null;
        for (long id : result.gone) closed |= mStack.close(id);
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
     * it appears): its pane keeps them, so the saved form matches it after a restart.
     */
    public void linuxWindowChanged(long linuxId, @Nullable String appId, @Nullable String name) {
        long id = paneOfLinux(linuxId);
        TilingPane pane = id == TilingStack.NO_PANE ? null : mStack.pane(id);
        if (pane == null) return;
        String app = appId == null ? "" : appId;
        boolean changed = false;
        if (!app.equals(pane.appId() == null ? "" : pane.appId())) changed |= mStack.setAppId(id, app);
        if (name != null && !name.equals(pane.name())) changed |= mStack.renamePane(id, name);
        if (changed) scheduleSave();
    }

    /**
     * Linux host window {@code linuxId}'s first and last row are each one solid opaque colour
     * ({@code top}, {@code bottom}: {@code 0xFFRRGGBB}) or not (0): the bar facing the row wears it
     * ({@link TitleBarJoin}). Told on a change; a pane the desktop does not show is remembered
     * until it does.
     */
    public void linuxEdgeRows(long linuxId, int top, int bottom) {
        if (mDestroyed) return;
        // Two zeros are kept as well: rows read and not solid are not rows never read.
        int[] edges = mLinuxEdges.get(linuxId);
        if (edges == null) mLinuxEdges.put(linuxId, new int[] {top, bottom});
        else {
            edges[0] = top;
            edges[1] = bottom;
        }
        long id = paneOfLinux(linuxId);
        TilingDesktopView.PaneFrame frame = id == TilingStack.NO_PANE ? null : mView.frameOf(id);
        if (frame != null) frame.setLinuxEdgeRows(top, bottom);
    }

    /** The Linux host window ids this desktop's panes show. */
    @NonNull
    public java.util.Collection<Long> linuxWindowIds() {
        return new ArrayList<>(mLinux.values());
    }

    /** Linux host window {@code linuxId} is gone (its app closed it or ended): its pane closes. */
    public void linuxWindowGone(long linuxId) {
        mLinuxEdges.remove(linuxId);
        long id = paneOfLinux(linuxId);
        if (id != TilingStack.NO_PANE) closePane(id);
    }

    /**
     * Every Linux window the host showed is gone (it stopped or died): their panes close. Saved
     * panes still waiting for a replay keep waiting.
     */
    public void linuxWindowsGone() {
        mLinuxEdges.clear();
        for (long id : new ArrayList<>(mLinux.keySet())) closePane(id);
    }

    /** Goes to the pane showing Linux host window {@code linuxId}; false when none does. */
    public boolean showLinuxWindow(long linuxId) {
        long id = paneOfLinux(linuxId);
        if (id == TilingStack.NO_PANE) return false;
        goToWindow(id);
        return true;
    }

    /**
     * The app of Linux host window {@code linuxId} asks for the whole screen, or to give it back.
     * Only the pane in use gets it, so an app out of sight or beside takes nothing from the user.
     */
    @Override
    public boolean setLinuxFullScreen(long linuxId, boolean on) {
        long id = paneOfLinux(linuxId);
        if (mDestroyed || id == TilingStack.NO_PANE) return false;
        if (on) return id == frontFocusedPaneId() && setFrontFullScreen(true);
        if (id == frontFocusedPaneId()) return setFrontFullScreen(false);
        if (!mStack.setFullScreen(id, false)) return false;
        focusChanged();
        return true;
    }

    @Override
    public boolean isLinuxFullScreen(long linuxId) {
        TilingPane pane = mStack.pane(paneOfLinux(linuxId));
        return pane != null && pane.isFullScreen();
    }

    /** Whether a Linux window is open whose host window id {@code hostIds} accepts, in any place. */
    public boolean hasLinuxApp(@NonNull java.util.function.LongPredicate hostIds) {
        return linuxAppPane(hostIds) != TilingStack.NO_PANE;
    }

    /** Goes to the Linux window whose host window id {@code hostIds} accepts; false when none is open. */
    public boolean showLinuxApp(@NonNull java.util.function.LongPredicate hostIds) {
        long id = linuxAppPane(hostIds);
        if (mDestroyed || id == TilingStack.NO_PANE) return false;
        goToWindow(id);
        return true;
    }

    /** The pane showing a Linux host window {@code hostIds} accepts; the focused one when it does. */
    private long linuxAppPane(@NonNull java.util.function.LongPredicate hostIds) {
        long focused = mStack.focusedPaneId();
        Long focusedHost = mLinux.get(focused);
        if (focusedHost != null && hostIds.test(focusedHost)) return focused;
        for (Map.Entry<Long, Long> entry : mLinux.entrySet()) {
            if (hostIds.test(entry.getValue()) && mStack.pane(entry.getKey()) != null) return entry.getKey();
        }
        return TilingStack.NO_PANE;
    }

    /** Whether a terminal pane is open, in any place. */
    public boolean hasTerminal() {
        return mStack.firstOfKind(PaneKind.SHELL) != null;
    }

    /** Goes to a terminal pane (the focused one when it is one); false when none is open. */
    public boolean showTerminal() {
        if (mDestroyed) return false;
        long focused = mStack.focusedPaneId();
        TilingPane pane = focused == TilingStack.NO_PANE ? null : mStack.pane(focused);
        if (pane != null && pane.kind() == PaneKind.SHELL) {
            goToWindow(focused);
            return true;
        }
        TilingPane first = mStack.firstOfKind(PaneKind.SHELL);
        if (first == null) return false;
        goToWindow(first.id());
        return true;
    }

    /**
     * A new terminal after the focused pane that runs {@code command} (a Linux app that wants a
     * terminal) in its shell, which stays behind when it ends. The pane is the current Workspace's.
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

    /** A new terminal after the focused pane (the Terminal entry's New window here). */
    public void newTerminalHere() {
        if (!mDestroyed) openTerminal();
    }

    /** Starts a shell that is not the user's own, for a terminal whose setup or login shell is broken. */
    public interface FailsafeShells {
        /** Whether one may start now: it needs no setup, so also after one that failed. */
        boolean ready();

        /** One in {@code cwd} (null: the home directory), or null when none could start. */
        @Nullable TerminalSession create(@Nullable String cwd);
    }

    /** The panes opened for a failsafe shell that has not started yet, with what starts it: only theirs is one. */
    @NonNull private final Map<Long, FailsafeShells> mFailsafePanes = new HashMap<>();

    /**
     * {@link #newTerminalHere} with a shell of {@code shells}, also while the terminal's setup has
     * failed: that shell does not need it.
     */
    public void newFailsafeTerminalHere(@NonNull FailsafeShells shells) {
        if (mDestroyed) return;
        Place before = mStack.current();
        // Marked before the page that starts its shell is drawn.
        mFailsafePanes.put(openTiled(shellSpec(null)), shells);
        if (!before.equals(mStack.current())) placeChanged();
        else focusChanged();
    }

    /**
     * Starts one of {@code shells} in the pane of {@code ended}, whose own shell could not start: the
     * pane keeps its place, its size and the focus. False when no pane here shows it.
     */
    public boolean restartPane(@NonNull TerminalSession ended, @NonNull FailsafeShells shells) {
        long id = paneOfShell(ended);
        TerminalPaneController panes = mHost.panes();
        if (mDestroyed || id == TilingStack.NO_PANE || panes == null || !shells.ready()) return false;
        TerminalPaneController.Window hosted = panes.hostedFloatFor(HostedOwner.workspacePane(id));
        mShells.remove(id);
        mFailsafePanes.put(id, shells);
        if (hosted != null) panes.removeWindow(hosted);
        mHost.killShell(ended);
        // The same pane again, with another shell to give the keyboard to.
        if (mFollowedPane == id) mFollowedPane = TilingStack.NO_PANE;
        focusChanged();
        return true;
    }

    /**
     * Opens the terminal a program asks for ({@code launcherctl pane open} and {@code window open},
     * the Files widget's editor) and answers its shell; null, with nothing opened, when none could
     * start or the Workspace it names is gone.
     *
     * <p>It starts from the pane {@code request} names, else the focused one of the Workspace in
     * front, and stands in that pane's Workspace: a pane beside or under it, a window right of its
     * window. A pane with no room there gets a window of its own, as does one nothing can split. In a
     * Workspace named without a pane it takes half of the roomiest one. From Home, the Display place
     * and what is not the user's ({@link #keepApart}) it opens in a new Workspace. Unless the request
     * asks for the focus, the place in front, its focus and a pane in full screen stay.
     */
    @Nullable
    public TerminalSession open(@NonNull PaneRequest request) {
        if (mDestroyed || !mHost.shellsReady()) return null;
        long start = startOf(request);
        int number = numberFor(request, start);
        TilingWorkspace workspace = mStack.workspace(number);
        if (workspace == null) return null;
        String dir = request.cwd != null ? request.cwd : shellDirectory(start);
        TerminalSession shell = mHost.createCommandShell(request.command, dir, request.title, request.stays);
        if (shell == null) return null;
        if (mView.isResizingGap()) endDragOnChange();
        Windows.Metrics metrics = metrics();
        Windows.State windows = windowsOf(workspace, metrics);
        TilingPane kept = request.focus ? null : workspace.focusedPane();
        TilingPane fullScreen = kept == null ? null : mStack.fullScreenPane(number);
        Place front = mStack.current();
        long id = switchedOn(mStack.openIn(Place.workspace(number), PaneSpec.shell(dir), false));
        mShells.put(id, shell.mHandle);
        // Its command runs only once it has a size, and one out of view is never laid out.
        if (!borrowSize(shell)) shell.updateSize(80, 24, 10, 20);
        String title = TerminalNamePolicy.normalize(request.title, TerminalNamePolicy.WINDOW_MAX_CODE_POINTS);
        if (title != null) mStack.renamePane(id, title);
        if (request.newWorkspace && request.workspaceName != null) mStack.renameWorkspace(number, request.workspaceName);
        Windows.State placed = placed(request, windows, shownTabOf(start), id, metrics);
        if (kept != null && mStack.focusInWorkspace(kept.id())) {
            placed = Windows.focus(placed, kept.id());
            if (fullScreen != null) mStack.setFullScreen(fullScreen.id(), true);
        }
        mWindows.put(workspace, placed);
        if (request.focus) mStack.focusPane(id);
        if (!front.equals(mStack.current())) placeChanged();
        else focusChanged();
        return shell;
    }

    /** The pane {@code request} starts from, or {@link TilingStack#NO_PANE}. */
    private long startOf(@NonNull PaneRequest request) {
        if (request.from != PaneRequest.NONE) return mStack.pane(request.from) == null ? TilingStack.NO_PANE : request.from;
        boolean here = !request.newWorkspace && request.workspace == PaneRequest.NONE && isWorkspaceInFront();
        return here ? mStack.focusedPaneId() : TilingStack.NO_PANE;
    }

    /** The number of the Workspace {@code request} opens in; the waiting one for a new one, 0 for one that is gone. */
    private int numberFor(@NonNull PaneRequest request, long start) {
        int waiting = mStack.workspaceCount();
        int number;
        if (request.newWorkspace) return waiting;
        if (request.workspace != PaneRequest.NONE) {
            number = numberOf(request.workspace);
        } else {
            Place at = start == TilingStack.NO_PANE ? mStack.current() : mStack.placeOf(start);
            if (at == null || at.isHome()) return waiting;
            number = at.workspaceNumber();
        }
        // The Display place holds its one pane, and nothing joins what is about to close.
        return number != 0 && (mStack.isDisplayPlace(number) || number == numberOf(sApart)) ? waiting : number;
    }

    /** {@code windows} with the new pane {@code id} where {@code request} wants it, from the tile {@code start}. */
    @NonNull
    private Windows.State placed(@NonNull PaneRequest request, @NonNull Windows.State windows, long start, long id,
                                 @NonNull Windows.Metrics metrics) {
        long beside = windows.windowOf(start) >= 0 ? start : TilingStack.NO_PANE;
        if (!request.window) {
            // A Float, a minimised pane, or a Workspace named without a pane.
            long target = beside != TilingStack.NO_PANE ? beside : roomiest(windows, metrics);
            Windows.State split = target == TilingStack.NO_PANE || !sharesWindow(target) ? null
                : split(request, windows, target, id, metrics);
            if (split != null) return split;
        }
        return beside == TilingStack.NO_PANE ? Windows.newWindow(windows, id)
            : Windows.newWindowBeside(windows, beside, id, false, metrics);
    }

    /** {@code target}'s tile split as {@code request} asks; null where it has no room. */
    @Nullable
    private Windows.State split(@NonNull PaneRequest request, @NonNull Windows.State windows, long target, long id,
                                @NonNull Windows.Metrics metrics) {
        int side;
        if (request.side == null) {
            boolean across = request.columns > 0 || request.rows <= 0 && goesBeside(false, windows, metrics, target);
            side = across ? Windows.SIDE_RIGHT : Windows.SIDE_BOTTOM;
        } else {
            switch (request.side) {
                case LEFT: side = Windows.SIDE_LEFT; break;
                case UP: side = Windows.SIDE_TOP; break;
                case DOWN: side = Windows.SIDE_BOTTOM; break;
                default: side = Windows.SIDE_RIGHT;
            }
        }
        boolean across = side == Windows.SIDE_LEFT || side == Windows.SIDE_RIGHT;
        int cells = across ? request.columns : request.rows;
        float share = request.share;
        if (cells > 0) {
            float extent = Windows.extentOf(windows, target, across, metrics);
            share = pxFor(target, across, cells, extent) / Math.max(1f, extent - metrics.gap);
        }
        return Windows.splitToward(windows, target, id, side, share, metrics);
    }

    /** The largest tile of {@code windows} with room for another beside or under it, or {@link TilingStack#NO_PANE}. */
    private long roomiest(@NonNull Windows.State windows, @NonNull Windows.Metrics metrics) {
        long roomiest = TilingStack.NO_PANE;
        float most = 0f;
        for (Windows.Placed at : Windows.arrange(windows, metrics).placed) {
            float room = (at.right - at.left) * (at.bottom - at.top);
            if (room <= most || !sharesWindow(at.id)
                || Windows.split(windows, at.id, SPLIT_PROBE, goesBeside(false, windows, metrics, at.id), metrics) == null) continue;
            most = room;
            roomiest = at.id;
        }
        return roomiest;
    }

    /** Whether another pane may open beside {@code id}: not beside a Linux app, with One Linux app at a time. */
    private boolean sharesWindow(long id) {
        TilingPane pane = mStack.pane(id);
        return pane != null && (pane.kind() != PaneKind.LINUX_APP || !mLook.linuxAppsAlone());
    }

    /**
     * How wide ({@code across}) or tall a pane is that shows {@code cells} columns or rows, px: with the
     * frame, the title line and the rest of a cell that terminal {@code like}, {@code extent} px, has now.
     */
    private float pxFor(long like, boolean across, int cells, float extent) {
        float[] cell = cellSize();
        TerminalPaneController panes = mHost.panes();
        TerminalSession shell = paneShell(like);
        TerminalView view = shell == null || panes == null ? null : panes.getViewForSession(shell);
        float round = 0f;
        if (view != null && view.isLaidOut() && view.mEmulator != null && view.mRenderer != null) {
            cell = new float[] {view.mRenderer.getFontWidth(), view.mRenderer.getFontLineSpacing()};
            round = extent - (across ? view.mEmulator.mColumns * cell[0] : view.mEmulator.mRows * cell[1]);
            // The keyboard shortens a terminal, not its pane.
            if (round < 0f || round > 4 * cell[1]) round = 0f;
        }
        return cells * cell[across ? 0 : 1] + round;
    }

    /** What became of {@link #sizePane}. */
    public enum Sized {
        DONE,
        /** It is no tile: a Float, a minimised pane, the Display place's. */
        NOT_TILED,
        /** Nothing stands beside it, or above and below it, to give or take the room. */
        ALONE
    }

    /**
     * Gives tile {@code id} the part {@code share} of the room it splits with its neighbour, or with 0
     * that many {@code columns}, else {@code rows}; as far as the least pane allows. Any Workspace's;
     * the place in front stays.
     */
    @NonNull
    public Sized sizePane(long id, float share, int columns, int rows) {
        TilingPane pane = mStack.pane(id);
        Place at = mStack.placeOf(id);
        TilingWorkspace workspace = mDestroyed || pane == null || at == null || at.isHome() ? null
            : mStack.workspace(at.workspaceNumber());
        if (workspace == null || workspace.isDisplayPlace() || pane.isFloat() || pane.isMinimised()) return Sized.NOT_TILED;
        if (mView.isResizingGap()) endDragOnChange();
        Windows.Metrics metrics = metrics(workspace);
        Windows.State windows = windowsOf(workspace, metrics);
        long tile = shownTabOf(id);
        Windows.State next;
        if (share > 0f) {
            if (!Windows.hasNeighbour(windows, tile, metrics)) return Sized.ALONE;
            next = Windows.sized(windows, tile, share, metrics);
        } else {
            boolean across = columns > 0;
            if (!Windows.hasNeighbour(windows, tile, across, metrics)) return Sized.ALONE;
            float extent = Windows.extentOf(windows, tile, across, metrics);
            next = Windows.nudge(windows, tile, across, pxFor(tile, across, across ? columns : rows, extent) - extent, metrics);
        }
        mWindows.put(workspace, next);
        mResizes++;
        focusChanged();
        return Sized.DONE;
    }

    /**
     * Takes a shell that something other than the user's gesture started (a plug-in's
     * RUN_COMMAND, Tasker, a notification, a service session) into a new terminal tile: after the
     * focused pane and gone to with {@code focus} ("switch to new session"), else quietly where a
     * pane nobody asked for joins, the focus staying ("keep current session"). False, with
     * nothing opened, for a shell this desktop already has or one it cannot place.
     */
    public boolean adoptShell(@Nullable TerminalSession shell, boolean focus) {
        if (mDestroyed || shell == null || shell.mHandle == null || claimsShell(shell)) return false;
        placeShell(shell, shell.getCwd(), focus);
        // Its command runs only once it has a size, and a tile out of view (a Workspace behind, a
        // stopped launcher) is never laid out. Its view gives it its own later.
        if (!borrowSize(shell)) shell.updateSize(80, 24, 10, 20);
        return true;
    }

    /** The same, quietly, for a shell that has a name of its own: its pane is called {@code name}, null for none. */
    public boolean adoptShell(@NonNull TerminalSession shell, @Nullable String name) {
        if (!adoptShell(shell, false)) return false;
        if (name == null) return true;
        for (TilingPane pane : panes()) if (paneShell(pane.id()) == shell) mStack.renamePane(pane.id(), name);
        scheduleSave();
        refreshHeaders();
        return true;
    }

    /**
     * Gives {@code shell} the size of a terminal of the stack that already has one. True when it
     * has a size now.
     */
    public boolean borrowSize(@NonNull TerminalSession shell) {
        if (shell.getEmulator() != null) return true;
        for (TilingPane pane : panes()) {
            TerminalSession reference = paneShell(pane.id());
            com.termux.terminal.TerminalEmulator emulator =
                reference == null || reference == shell ? null : reference.getEmulator();
            if (emulator == null) continue;
            shell.updateSize(emulator.mColumns, emulator.mRows, emulator.getCellWidthPixels(),
                emulator.getCellHeightPixels());
            return true;
        }
        return false;
    }

    /** Opens a terminal tile for {@code shell} in {@code dir}: in front and focused, or quietly with the focus kept. */
    private void placeShell(@NonNull TerminalSession shell, @Nullable String dir, boolean focus) {
        long id;
        if (focus) {
            Place before = mStack.current();
            if (isApartInFront()) mStack.focusPane(id = switchedOn(openQuietly(PaneSpec.shell(dir))));
            else id = openTiled(PaneSpec.shell(dir));
            mShells.put(id, shell.mHandle);
            if (!before.equals(mStack.current())) placeChanged();
            else focusChanged();
        } else {
            long kept = mStack.focusedPaneId();
            Place keptPlace = kept == TilingStack.NO_PANE ? null : mStack.placeOf(kept);
            id = openQuietly(PaneSpec.shell(dir));
            mShells.put(id, shell.mHandle);
            // The focus stays with the pane that had it, where that pane still stands.
            if (keptPlace != null && keptPlace.equals(mStack.placeOf(id))) mStack.focusPane(kept);
            focusChanged();
        }
    }

    // ---- a Workspace made ready ----------------------------------------------------------------

    /** One terminal of {@link #openMadeUp}: what it runs, its title, and where it stands. */
    public static final class MadeUp {
        /** From the terminal named before it. */
        public enum Stands { NEW_WINDOW, BELOW, BESIDE }

        /** The program and its arguments; empty for a plain shell. */
        @NonNull final java.util.List<String> command;
        @Nullable final String title;
        @NonNull final Stands stands;

        public MadeUp(@NonNull java.util.List<String> command, @Nullable String title, @NonNull Stands stands) {
            this.command = command;
            this.title = title;
            this.stands = stands;
        }
    }

    /** What {@link #openMadeUp} opened: its Workspace, for {@link #numberOf}, and the terminals' panes in order. */
    public static final class Opened {
        public final long workspace;
        @NonNull public final long[] panes;
        /** Those that run a command of their own, not a plain shell. */
        @NonNull private final Set<Long> mCommands = new HashSet<>();

        Opened(long workspace, @NonNull long[] panes) {
            this.workspace = workspace;
            this.panes = panes;
        }
    }

    /**
     * Opens {@code terminals} as a Workspace of their own, the first one there is, laid out as they say
     * (one with no room where it wants to stand gets a window of its own). The place in front stays; a move
     * into the Workspace lands on the last terminal of its first window. Each closes with its command. Null,
     * with nothing left open, when one could not start.
     */
    @Nullable
    public Opened openMadeUp(@NonNull java.util.List<MadeUp> terminals) {
        if (mDestroyed || terminals.isEmpty() || !mHost.shellsReady()) return null;
        List<TerminalSession> shells = new ArrayList<>();
        for (MadeUp terminal : terminals) {
            TerminalSession shell = terminal.command.isEmpty() ? mHost.createShell(null, false)
                : mHost.createCommandShell(terminal.command, null, terminal.title, false);
            if (shell == null) {
                for (TerminalSession started : shells) mHost.killShell(started);
                return null;
            }
            shells.add(shell);
        }
        int before = currentLevel();
        // The waiting Workspace becomes theirs with the first of them.
        int number = mStack.workspaceCount();
        long[] ids = new long[terminals.size()];
        int lead = 0;
        while (lead + 1 < ids.length && terminals.get(lead + 1).stands != MadeUp.Stands.NEW_WINDOW) lead++;
        for (int n = 0; n < ids.length; n++) {
            // The one to land on opens last: that is where the stack goes in.
            int i = n < lead ? n : n < ids.length - 1 ? n + 1 : lead;
            ids[i] = switchedOn(mStack.openIn(Place.workspace(number), PaneSpec.shell(null), false));
            mShells.put(ids[i], shells.get(i).mHandle);
            // Its folder would name it, and it is no place of the user's.
            mStack.renamePane(ids[i], terminals.get(i).title);
        }
        TilingWorkspace workspace = mStack.workspace(number);
        if (workspace == null) return null;
        Windows.Metrics metrics = metrics();
        Windows.State state = Windows.State.EMPTY;
        for (int i = 0; i < ids.length; i++) {
            MadeUp.Stands stands = terminals.get(i).stands;
            Windows.State next = i == 0 || stands == MadeUp.Stands.NEW_WINDOW ? null
                : Windows.split(state, ids[i - 1], ids[i], stands == MadeUp.Stands.BESIDE, metrics);
            state = next != null ? next : Windows.newWindow(state, ids[i]);
        }
        mWindows.put(workspace, Windows.focus(state, ids[lead]));
        if (number > 1) mStack.moveWorkspace(number, 1);
        afterRearrange(before);
        Opened opened = new Opened(workspace.uid(), ids);
        for (int i = 0; i < ids.length; i++) if (!terminals.get(i).command.isEmpty()) opened.mCommands.add(ids[i]);
        return opened;
    }

    /**
     * Closes what {@link #openMadeUp} opened, where it stands, with the terminals opened beside it since,
     * but for what {@link #outlives} says is the user's: that stays, its Workspace with it.
     *
     * @param asked the user asked for it, knowing that they close
     */
    public void closeMadeUp(@NonNull Opened opened, boolean asked) {
        TilingWorkspace workspace = mDestroyed ? null : mStack.workspace(numberOf(opened.workspace));
        if (workspace == null) return;
        for (TilingPane pane : new ArrayList<>(workspace.panes()))
            if (!outlives(opened, pane.id(), asked)) closeShellPaneNow(pane.id());
    }

    /**
     * Whether pane {@code id} of {@code opened}'s Workspace stays when that closes: an app, whatever was
     * brought there from elsewhere, and a terminal the user typed in that runs a program or, when nobody
     * {@code asked}, stands idle.
     */
    public boolean outlives(@NonNull Opened opened, long id, boolean asked) {
        TilingPane pane = mStack.pane(id);
        if (pane == null || opened.mCommands.contains(id)) return false;
        long first = Long.MAX_VALUE;
        for (long made : opened.panes) first = Math.min(first, made);
        if (pane.kind() != PaneKind.SHELL || id < first) return true;
        TerminalSession shell = shellOf(id);
        return shell != null && shell.getLastTypedUptimeMs() > 0L && (!asked || runsProgram(shell));
    }

    /**
     * Makes {@code shell} the next pane of the Workspace {@code uid}: it takes half of the largest tile there,
     * or a window of its own where no tile has room. 0 for a new Workspace, called {@code name}. The place in
     * front stays, and the focus in that Workspace. Its uid; 0, with nothing opened, when it is gone.
     */
    public long addTo(long uid, @NonNull TerminalSession shell, @NonNull String name) {
        int number = uid == 0L ? mStack.workspaceCount() : numberOf(uid);
        TilingWorkspace workspace = mDestroyed ? null : mStack.workspace(number);
        if (workspace == null || shell.mHandle == null || claimsShell(shell)) return 0L;
        if (mView.isResizingGap()) endDragOnChange();
        Windows.Metrics metrics = metrics();
        Windows.State windows = uid == 0L ? Windows.State.EMPTY : windowsOf(workspace, metrics);
        TilingPane kept = workspace.focusedPane();
        long roomiest = roomiest(windows, metrics);
        long id = switchedOn(mStack.openIn(Place.workspace(number), PaneSpec.shell(shell.getCwd()), false));
        mShells.put(id, shell.mHandle);
        borrowSize(shell);
        Windows.State split = roomiest == TilingStack.NO_PANE ? null
            : Windows.split(windows, roomiest, id, goesBeside(false, windows, metrics, roomiest), metrics);
        if (split == null) split = Windows.newWindow(windows, id);
        if (kept != null && mStack.focusInWorkspace(kept.id())) split = Windows.focus(split, kept.id());
        mWindows.put(workspace, split);
        if (uid == 0L) mStack.renameWorkspace(number, name);
        focusChanged();
        return workspace.uid();
    }

    /** A pane the user can see now: its view, and its shell where it is a terminal. */
    public static final class InSight {
        @NonNull public final TilingPane pane;
        @NonNull public final View frame;
        @Nullable public final TerminalSession shell;

        InSight(@NonNull TilingPane pane, @NonNull View frame, @Nullable TerminalSession shell) {
            this.pane = pane;
            this.frame = frame;
            this.shell = shell;
        }
    }

    /**
     * The panes of the place in front that are in sight: not one minimised, folded or scrolled away, or behind
     * another that fills the place, nor one of which only an edge shows.
     */
    @NonNull
    public List<InSight> inSight() {
        List<InSight> out = new ArrayList<>();
        if (mDestroyed) return out;
        TilingWorkspace workspace = isWorkspaceInFront() ? mStack.workspace(currentLevel()) : null;
        TilingPane full = workspace == null ? null : mStack.fullScreenPane(currentLevel());
        long maximised = workspace == null ? TilingStack.NO_PANE : maximisedOf(workspace);
        android.graphics.Rect seen = new android.graphics.Rect();
        for (TilingPane pane : panesAt(mStack.current())) {
            if (pane.isMinimised() || mFoldedAway.contains(pane.id())) continue;
            if (full != null && pane != full || maximised != TilingStack.NO_PANE && !pane.isFloat() && pane.id() != maximised) continue;
            View frame = mView.frameOf(pane.id());
            if (frame == null || !frame.isShown() || !frame.getGlobalVisibleRect(seen)) continue;
            if (3L * seen.width() * seen.height() < (long) frame.getWidth() * frame.getHeight()) continue;
            out.add(new InSight(pane, frame, shellOf(pane.id())));
        }
        return out;
    }

    /** When the focused terminal was last typed in, on the {@code uptimeMillis} clock, or 0. */
    public long lastTypedMs() {
        TerminalSession shell = shellOf(mStack.focusedPaneId());
        return shell == null ? 0L : shell.getLastTypedUptimeMs();
    }

    /** Whether something other than the shell itself has {@code shell}'s terminal now. */
    private static boolean runsProgram(@Nullable TerminalSession shell) {
        int group = shell == null ? -1 : shell.getForegroundProcessGroup();
        return group > 0 && group != shell.getPid();
    }

    /** The number of the Workspace that is {@code uid} now, or 0 when it is gone. */
    public int numberOf(long uid) {
        return uid == 0L ? 0 : mStack.numberOfUid(uid);
    }

    /**
     * Whether the saved form stays as it is on disk while what is open is not the user's own
     * ({@link #holdSavedForm}). Of the process, as {@link #sProcessCopy} is: an activity built again
     * goes on with what is open, and a process that ends leaves the user's own places behind.
     */
    private static boolean sHoldsSavedForm;
    /** The Workspace that is not the user's while the form is held ({@link #keepApart}), or 0. */
    private static long sApart;

    /** Writes the saved form as it stands and keeps it so, or lets it follow what is open again. */
    public void holdSavedForm(boolean hold) {
        if (sHoldsSavedForm == hold) return;
        if (hold) saveNow();
        sHoldsSavedForm = hold;
        if (hold) return;
        sApart = 0L;
        saveNow();
    }

    /** A pane nobody asked for stays out of Workspace {@code uid} until the saved form is let go. */
    public void keepApart(long uid) {
        sApart = uid;
    }

    /** The focused terminal's directory, or null for the home directory. */
    @Nullable
    private String focusedShellDirectory() {
        return shellDirectory(mStack.focusedPaneId());
    }

    /** The directory of pane {@code id}'s terminal; null when it is none. */
    @Nullable
    private String shellDirectory(long id) {
        TilingPane pane = id == TilingStack.NO_PANE ? null : mStack.pane(id);
        if (pane == null || pane.kind() != PaneKind.SHELL) return null;
        TerminalSession shell = shellOf(id);
        return shell != null ? shell.getCwd() : pane.workingDirectory();
    }

    /**
     * A new terminal as a Float of the place in front (the Terminal entry's New float here): on a
     * Home page a Float of that page, on a Workspace a Float over its tiles; focused, the place
     * staying in front.
     */
    public void newFloatHere() {
        if (mDestroyed || refusedBySetup()) return;
        long id = switchedOn(mStack.openIn(mStack.current(), PaneSpec.shell(focusedShellDirectory()), true));
        mStack.focusPane(id);
        focusChanged();
    }

    /** The Floats not yet placed that open under cards, with the share of the room the cards fill. */
    @NonNull private final Map<Long, Float> mOpensUnder = new HashMap<>();

    /**
     * A new terminal as a Float of Home's {@code page}, under cards that fill the upper
     * {@code share} of it; with none (0) it opens where any Float does. It takes no focus: nothing in
     * front changes.
     */
    public void floatOnHome(int page, float share) {
        if (mDestroyed || mFailedSetup.get() != null) return;
        long pane = switchedOn(mStack.openIn(Place.home(page), PaneSpec.shell(null), true));
        if (share > 0f) mOpensUnder.put(pane, share);
        render();
        scheduleSave();
    }

    /** Every pane of the stack (each Workspace's, then each Home page's Floats), for the local API. */
    @NonNull
    public List<TilingPane> panes() {
        return allPanes();
    }

    /** Where pane {@code paneId} stands; null when there is none. */
    @Nullable
    public Place placeOfPane(long paneId) {
        return mStack.placeOf(paneId);
    }

    /**
     * {@code listener} hears once each time the panes come to rest after moving without a
     * layout (a move between places, a column strip's slide): edit mode measures its outlines
     * again (round 5 review P2-3). Null stops.
     */
    public void setRestListener(@Nullable Runnable listener) {
        mRestListener = listener;
    }

    @Nullable private Runnable mRestListener;

    private void onPanesAtRest() {
        if (mDestroyed) return;
        // A row of windows that jumps says so too, with the place it is in still on its way.
        if (mView.standsOn(currentLevel())) mHost.homeRow().atRest();
        Runnable listener = mRestListener;
        if (listener != null) listener.run();
    }

    /** A pane as it stands on screen, its name with it: edit mode's outlines (round 5). */
    public interface PaneOnScreen {
        void pane(@NonNull String name, int left, int top, int right, int bottom, float radiusPx);
    }

    /**
     * Each pane of the place in front as it stands on screen (screen px), with its corner and
     * its name: the Workspace's panes and Floats, the pinned Floats and Home's where they show.
     */
    public void forEachPaneOnScreen(@NonNull PaneOnScreen out) {
        // One pane, one outline: an id found in two of the view's maps is told once.
        java.util.Set<Long> told = new java.util.HashSet<>();
        mView.forEachPaneOnScreen((id, left, top, right, bottom, radius) -> {
            if (!told.add(id)) return;
            String name = paneName(id);
            out.pane(name == null ? "" : name, left, top, right, bottom, radius);
        });
    }

    /** What pane {@code paneId} is called on its strip (its name, its shell's title, else its kind); null when gone. */
    @Nullable
    public String paneName(long paneId) {
        TilingPane pane = mStack.pane(paneId);
        return pane == null ? null : tabName(pane);
    }

    /**
     * Go to Display: the Display place when the user added one, else the display pane visited
     * last; false, going nowhere, when there is neither. It opens nothing.
     */
    public boolean goToDisplay() {
        if (mDestroyed) return false;
        int place = mStack.displayPlaceNumber();
        if (place > 0) return goToLevel(place);
        long pane = mStack.lastDisplayPane();
        if (pane == TilingStack.NO_PANE) return false;
        goToWindow(pane);
        return true;
    }

    /**
     * The places the wall's Go to actions name, as the desktop has them: Home, and for a terminal
     * the Workspace last in front (the one in front stays). False for any other name, and when
     * there is no such place. It opens nothing.
     */
    public boolean goToNamed(@NonNull String name) {
        if (mDestroyed) return false;
        switch (name.trim().toLowerCase(java.util.Locale.ROOT)) {
            case "home":
            case "widgets":
                if (!mHasHome) return false;
                home();
                return true;
            case "workspace":
            case "terminal": {
                int display = mStack.displayPlaceNumber();
                int front = currentLevel();
                if (front > 0 && front != display) return true;
                int count = mStack.reachableCount();
                int last = lastWorkspace();
                if (last > 0 && last <= count && last != display) return goToLevel(last);
                for (int number = 1; number <= count; number++)
                    if (number != display) return goToLevel(number);
                return false;
            }
            default: return false;
        }
    }

    /** Whether Go to Display has somewhere to go: a Display place, or a display pane open. */
    public boolean hasDisplay() {
        return !mDestroyed && (mStack.displayPlaceNumber() > 0 || mStack.lastDisplayPane() != TilingStack.NO_PANE);
    }

    /**
     * Goes to the X11 Display's window, opening it when there is none: in the Display place when
     * there is one (ADR 0055 §2: the display fills it, and one open elsewhere moves in), else after
     * the focused pane.
     */
    public void openDisplay() {
        if (mDestroyed) return;
        TilingPane existing = mStack.firstOfKind(PaneKind.DISPLAY);
        if (existing != null) {
            if (mStack.moveIntoDisplayPlace(existing.id())) {
                // It moved to another place (and may have emptied the one in front): the view goes there.
                mStack.focusPane(existing.id());
                placeChanged();
                return;
            }
            goToWindow(existing.id());
            return;
        }
        if (openInDisplayPlace(PaneSpec.display(), LinuxWindowReturn.NO_LINUX_ID)) return;
        openInFront(PaneSpec.display(), LinuxWindowReturn.NO_LINUX_ID);
    }

    /**
     * Opens {@code spec} as the empty Display place's one pane and goes there; false when there
     * is no place or it holds a pane already.
     */
    private boolean openInDisplayPlace(@NonNull PaneSpec spec, long linuxId) {
        Place before = mStack.current();
        long id = mStack.openInDisplayPlace(spec);
        if (id == TilingStack.NO_PANE) return false;
        if (linuxId != LinuxWindowReturn.NO_LINUX_ID) mLinux.put(id, linuxId);
        if (!before.equals(mStack.current())) placeChanged();
        else focusChanged();
        return true;
    }

    /**
     * Opens Linux window {@code spec} as a new window after the focused one and goes there; from
     * Home, in the Workspace visited last ({@link TilingStack#openAsWindow}).
     */
    private void openInFront(@NonNull PaneSpec spec, long linuxId) {
        Place before = mStack.current();
        long id = mStack.openAsWindow(spec);
        if (linuxId != LinuxWindowReturn.NO_LINUX_ID) mLinux.put(id, linuxId);
        if (!before.equals(mStack.current())) placeChanged();
        else focusChanged();
    }

    /** Focuses pane {@code id} and goes to its place. */
    private void goToWindow(long id) {
        int before = currentLevel();
        boolean wasHome = !isWorkspaceInFront();
        if (!mStack.focusPane(id)) return;
        if (wasHome || currentLevel() != before) placeChanged();
        else focusChanged();
    }

    /** Opens {@code spec} in front as {@link TilingStack#open} does: a column right of the focused one. */
    private long openTiled(@NonNull PaneSpec spec) {
        return switchedOn(mStack.open(spec));
    }

    /** The panes just opened in front, whose terminals switch on as they come on screen; not one that comes back. */
    @NonNull private final Set<Long> mToSwitchOn = new HashSet<>();

    private long switchedOn(long id) {
        mToSwitchOn.add(id);
        return id;
    }

    /** Opens {@code spec} where a pane nobody asked for joins ({@link #quietPlace}), as {@link #openTiled} does. */
    private long openQuietly(@NonNull PaneSpec spec) {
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

    /**
     * Where a pane nobody asked for joins: the Workspace in front, else the waiting one. The
     * Display place holds its one pane (ADR 0055), so with it in front the waiting one too, as
     * {@link TilingStack#open} does; and with one in front that is not the user's ({@link #keepApart}).
     */
    @NonNull
    private Place quietPlace() {
        boolean joinable = isWorkspaceInFront() && !mStack.isDisplayPlace(currentLevel()) && !isApartInFront();
        return joinable ? mStack.current() : Place.workspace(mStack.workspaceCount());
    }

    /** Whether the Workspace in front is not the user's ({@link #keepApart}). */
    private boolean isApartInFront() {
        return sApart != 0L && isWorkspaceInFront() && mStack.current().workspaceNumber() == numberOf(sApart);
    }

    /** A kind's content changed under its panes (the display's frame was rebuilt): they draw it again. */
    public void onContentChanged() {
        render();
    }

    /** The launcher pauses or stops: the saved form is written now. */
    public void onPause() {
        // Leaving for an Android app: the pane in focus is taken at the next rest.
        pictureFront();
        saveNow();
    }

    /** The activity goes: the saved form is written; the shells keep running in the service. */
    public void onDestroy() {
        if (mDestroyed) return;
        saveNow();
        mDestroyed = true;
        mClosingWatches.clear();
        restoreSettled();
        if (mFollowing != null) mFollowing.removeFocusListener(mFocusCue);
        mFollowing = null;
        withdrawRowActions();
        mPictures.release();
        if (sLive == this) sLive = null;
        mHandler.removeCallbacksAndMessages(null);
        // The windows' routes and the area budget go with the desktop: the other glass is
        // unbounded.
        com.termux.app.glass.GlassService glass = com.termux.app.glass.GlassService.of(mView);
        if (glass != null) {
            glass.setRoutes(GLASS_OWNER, Collections.<String, com.termux.app.glass.GlassRegistry.Routing>emptyMap());
            glass.setEffectAreaBudget(Long.MAX_VALUE);
        }
    }

    /**
     * A memory signal ({@code TRIM_MEMORY_*}, live pane residency): views beyond the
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
     * under the finger, a fling's settle target): that place is warm ahead of it (live pane
     * residency). Cleared by {@link #clearExpectedLanding} or when a move settles.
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

    /** A warm pane's dwell ran out: a rest render lets it go, never mid-motion. */
    private void residencyRest() {
        if (mDestroyed) return;
        if (inGesture()) {
            mHandler.postDelayed(mResidencyRest, GlassResidency.DWELL_MS / 4);
            return;
        }
        render();
    }

    /**
     * The shell hosted in Workspace pane {@code paneId} ended on its own: the pane closes.
     */
    public void onHostedShellEnded(long paneId) {
        closePane(paneId);
    }

    /**
     * A shell ended ({@code TerminalHost.onShellFinished}, before the terminal host drops
     * anything). A parked window's shell has no pane for the terminal host's finish path to close,
     * so its window closes here; a shown pane's closes through {@link #onHostedShellEnded}. True
     * when it was a parked one.
     */
    public boolean onShellFinished(@NonNull TerminalSession shell) {
        long id = paneOfShell(shell);
        if (id == TilingStack.NO_PANE) return false;
        TerminalPaneController panes = mHost.panes();
        if (panes != null && panes.hostedFloatFor(HostedOwner.workspacePane(id)) != null) return false;
        closePane(id);
        return true;
    }

    // ---- input -----------------------------------------------------------------------------------

    /** One of the tools ({@link TilingInput#forTool}); true when the stack took it. */
    public boolean onTool(@Nullable String tool) {
        // A number past the Workspaces there are, or a send with no pane, is declined, not
        // taken silently: the caller says so (#439).
        // N is the Workspace shown as N: the Display place standing before it takes no number.
        int go = mStack.numberShownAs(TilingInput.workspaceToGo(tool));
        if (go != 0) {
            if (go > mStack.reachableCount()) return false;
            goTo(Place.workspace(go));
            return true;
        }
        int send = mStack.numberShownAs(TilingInput.workspaceToSendTo(tool));
        if (send != 0) return sendFrontPaneTo(send);
        // Pane N of the row in mark order, a hidden tab shown (2026-11-29); past the last, nothing.
        int pane = TilingInput.paneToGo(tool);
        if (pane != 0) {
            long id = isWorkspaceInFront()
                ? TilingInput.paneNumbered(mStack.workspace(currentLevel()), pane) : TilingStack.NO_PANE;
            return id != TilingStack.NO_PANE && focusPane(id);
        }
        TilingInput.Command command = frontAssistantBy() > 0 ? TilingInput.forToolBesideWorkspace(tool)
            : TilingInput.forTool(tool, isWorkspaceInFront());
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
                moveFocus(Windows.LEFT);
                return true;
            case RIGHT:
                moveFocus(Windows.RIGHT);
                return true;
            case UP:
                moveFocus(Windows.UP);
                return true;
            case DOWN:
                moveFocus(Windows.DOWN);
                return true;
            case WORKSPACE_UP:
                // Leader+PageUp / PageDown: the place above or below, Home at the top.
                stepPlaceAsked(-1);
                return true;
            case WORKSPACE_DOWN:
                stepPlaceAsked(1);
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
            case FIT:
                toggleFitPanes();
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
                openTerminalWindow();
                return true;
            case WINDOW_NEXT:
                stepFrontPane(1);
                return true;
            case WINDOW_PREVIOUS:
                stepFrontPane(-1);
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

    /** Whether navigation mode is on: panes take no input and one finger slides the stack. */
    public boolean isNavigating() {
        return mNavigating;
    }

    /** Whether it is on only while a pane is carried by its tab; nobody turned it on. */
    public boolean isNavigatingToCarry() {
        return mNavigating && mNavigatingToCarry;
    }

    private boolean mNavigatingToCarry;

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
        if (!on) mNavigatingToCarry = false;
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
        // Beside the Assistant, the Workspace it stands by and that one's neighbours are a swipe away.
        if (!mNavigating) return Math.max(currentLevel(), frontAssistantBy());
        // A band of 0.75 of a level, not rounding's half: a finger hovering between two places
        // changes nothing (live pane residency).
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
        // Laid out again only when the view nears places or columns that hold no views yet, or a
        // landing left some of the next place's for later.
        if (centre != mNavRenderedCentre || slidFar || mOpensOwed) render();
    }

    @Override
    public void onNavigationSettle(@NonNull NavigationSettle.Target target) {
        if (mDestroyed) return;
        mPanning = false;
        if (target.paneId != NavigationSettle.NO_PANE && mStack.pane(target.paneId) != null) {
            mStack.focusPane(target.paneId);
        } else if (target.level == 0) {
            mStack.goTo(Place.home(homePageEntered()));
        } else {
            mStack.goTo(Place.workspace(target.level));
        }
        // Always a move: the view may stand between places, or the strip beside its focus.
        placeChanged();
    }

    @Override
    public void onNavigationTap(int level, long paneId) {
        if (mDestroyed) return;
        mPanning = false;
        if (mStack.pane(paneId) != null) mStack.focusPane(paneId);
        mNavigating = false;
        mNavigatingToCarry = false;
        mView.setNavigating(false);
        placeChanged();
    }

    @Override
    public void onNavigationDrop(long paneId, int level, @NonNull NavigationDrop.Drop drop) {
        if (mDestroyed) return;
        mPanning = false;
        if (mView.isResizingGap()) endDragOnChange();
        dropPane(paneId, level, drop);
        // The view follows the pane to where it landed, focused.
        if (mStack.pane(paneId) != null) mStack.focusPane(paneId);
        placeChanged();
    }

    boolean dropPane(long paneId, int level, @NonNull NavigationDrop.Drop drop) {
        return PaneDrop.dropPane(mStack, mWindows, metrics(), paneId, level, drop);
    }

    @NonNull
    @Override
    public LandingPlan.Landing landingOf(long paneId, boolean fromHeader, boolean wholeGroup, int level,
                                         @NonNull NavigationDrop.Drop drop, int slot) {
        if (mDestroyed) return LandingPlan.Landing.HOME;
        // The drop's own code on a copy: the frame shown is the one the drop gives.
        return LandingPlan.plan(mStack, mWindows, metrics(), shownRoom(viewport()), paneId, fromHeader, wholeGroup,
            level, drop, slot);
    }

    // ---- the view's listener ---------------------------------------------------------------------

    /** A press with no touch for a pane's content to read ({@link #onPanePressed}). */
    public static final long NO_TOUCH = -1L;

    /** The down time of the last touch that moved focus to another pane, or {@link #NO_TOUCH}. */
    private long mFocusMovingTouch = NO_TOUCH;

    @Override
    public void onPanePressed(long paneId, long downTime) {
        if (mDestroyed) return;
        TilingPane pane = mStack.pane(paneId);
        Place place = mStack.placeOf(paneId);
        if (pane == null || place == null) return;
        // Only a move from another pane is a switch; focus given with none before is not.
        boolean switching = mStack.focusedPaneId() != TilingStack.NO_PANE;
        if (isWorkspaceInFront() && pane.isPinned() && !place.equals(mStack.current())) {
            // A pinned Float of another place, used here: it is this Workspace's now, focused.
            int before = currentLevel();
            FloatGeometry.Box here = place.isHome() && pane.floatBox() != null ? overWorkspaces(pane.floatBox()) : null;
            if (!mStack.movePane(paneId, mStack.current())) return;
            // It stays where it stands on the screen.
            if (here != null) mStack.setFloatBox(paneId, here);
            if (switching) mFocusMovingTouch = downTime;
            if (currentLevel() != before) placeChanged();
            else focusChanged();
            return;
        }
        if (mStack.focusedPaneId() == paneId) {
            // Focused already, but the keyboard may have gone back to Home meanwhile: asked again.
            mFollowedPane = TilingStack.NO_PANE;
            // A pinned Float of another Workspace may stand over it.
            if (mStack.bringToTop(paneId)) focusChanged();
            else applyFocus();
            return;
        }
        if (mStack.focusPane(paneId)) {
            if (switching) mFocusMovingTouch = downTime;
            focusChanged();
        }
    }

    /**
     * Whether the touch that went down at {@code downTime} moved focus to another pane: its tap
     * only focuses, and a keyboard put away stays away. A tap on the pane already focused is not.
     */
    public boolean touchMovedFocus(long downTime) {
        return downTime != NO_TOUCH && downTime == mFocusMovingTouch;
    }

    // ---- the row swipe ----------------------------------------

    /**
     * Whether tile {@code paneId} of the Workspace in front is a terminal that gives a sideways
     * drag away ({@link com.termux.app.terminal.TerminalBodySwipe#yieldsSideways}): no selection, no
     * held finger, no program asking for touch reports, and Settings has the swipe on. A program
     * that reads the mouse gives it away while there is a window to go to and the pane does not
     * send it the swipes ({@link #setSwipesToProgram}). A Linux app's pane, the Display and the
     * Assistant keep their own swipes.
     */
    @Override
    public boolean terminalGivesSwipe(long paneId) {
        if (mDestroyed || !isWorkspaceInFront() || !mTerminalSwipes) return false;
        TilingPane pane = mStack.pane(paneId);
        TerminalView view = tileTerminal(pane);
        if (view == null) return false;
        com.termux.terminal.TerminalEmulator emulator = view.mEmulator;
        boolean readsMouse = emulator != null && emulator.isMouseTrackingActive();
        return com.termux.app.terminal.TerminalBodySwipe.yieldsSideways(false, view.isSelectingText(),
            view.isHoldingMouse(), emulator != null && emulator.isTouchReportsMode(),
            readsMouse && (pane.sendsSwipesToProgram() || !rowStepsFrom(paneId)));
    }

    /** The view of a tile's terminal; null for a Float, another kind of pane, or one with no view. */
    @Nullable
    private TerminalView tileTerminal(@Nullable TilingPane pane) {
        if (pane == null || pane.kind() != PaneKind.SHELL || pane.isFloat()) return null;
        TerminalPaneController panes = mHost.panes();
        return panes == null ? null : panes.getViewForSession(shellOf(pane.id()));
    }

    /** Whether a sideways swipe on tile {@code paneId} has somewhere to go, either way ({@link #stepWindow}). */
    private boolean rowStepsFrom(long paneId) {
        int level = currentLevel();
        TilingWorkspace workspace = mStack.workspace(level);
        Windows.State state = workspace == null ? null : mWindows.get(workspace);
        return state != null && (rowStepLeads(state, paneId, 1) || rowStepLeads(state, paneId, -1));
    }

    private boolean rowStepLeads(@NonNull Windows.State state, long paneId, int step) {
        long to = Windows.windowStep(state, paneId, step);
        return to == Windows.EDGE ? leads(step < 0 ? Windows.LEFT : Windows.RIGHT) : to != Windows.NONE;
    }

    /**
     * Whether pane {@code paneId}'s program gets its sideways swipes, for the pill's button and the
     * pane's card; null while there is nothing to choose. There is while a tile's terminal in the
     * Workspace in front runs a program that reads the mouse, there is a window to go to and
     * Settings has the swipe on. A program that asked for touch reports always keeps its swipes.
     */
    @Nullable
    @Override
    public Boolean swipesToProgram(long paneId) {
        if (mDestroyed || !isWorkspaceInFront() || !mTerminalSwipes) return null;
        TilingPane pane = mStack.pane(paneId);
        TerminalView view = tileTerminal(pane);
        com.termux.terminal.TerminalEmulator emulator = view == null ? null : view.mEmulator;
        if (emulator == null || !emulator.isMouseTrackingActive() || emulator.isTouchReportsMode()
            || !rowStepsFrom(paneId)) return null;
        return pane.sendsSwipesToProgram();
    }

    /** Pane {@code paneId}'s program keeps sideways swipes, or gives them back to the row; a short notice says which. */
    public boolean setSwipesToProgram(long paneId, boolean toProgram) {
        if (mDestroyed || !mStack.setSwipesToProgram(paneId, toProgram)) return false;
        scheduleSave();
        AppNotice.readout(mView.getContext(), R.drawable.ic_ms_swipe, mView.getContext().getString(
            toProgram ? R.string.window_swipes_to_program : R.string.window_swipes_to_windows));
        return true;
    }

    @Override
    public void onRowSwipeVisibility(@NonNull ScrollingLayoutPolicy.Layout layout, float scroll, float width) {
        if (mDestroyed) return;
        markAway(layout, scroll, width);
        tellScreenedAway();
    }

    /**
     * {@link TilingLivePolicy#screensAway} for {@code frame} of a row ({@link ScrollingLayoutPolicy.Layout#frames})
     * in a room {@code width} wide: it shows as far past the room as the frames go on under a camera at a side.
     */
    private float screensAway(@NonNull ScrollingLayoutPolicy.Placement frame, float scroll, float width) {
        return TilingLivePolicy.screensAway(frame.left, frame.right, scroll - mSideLeftPx,
            width + mSideLeftPx + mSideRightPx);
    }

    /** Sets which of {@code layout}'s panes stand off screen, or folded away, with the row at {@code scroll}. */
    private void markAway(@NonNull ScrollingLayoutPolicy.Layout layout, float scroll, float width) {
        for (ScrollingLayoutPolicy.Placement placement : layout.placements) {
            if (mFoldedAway.contains(placement.paneId)
                || screensAway(placement, scroll, width) > 0f) {
                mAwayNow.add(placement.paneId);
            } else {
                mAwayNow.remove(placement.paneId);
            }
        }
    }

    @Override
    public boolean onTerminalSwipe(long paneId, int step) {
        return stepWindow(paneId, step);
    }

    @Nullable
    @Override
    public ScreenDrag swipePastTheRow(long paneId, int step) {
        TilingWorkspace workspace = mDestroyed || !isWorkspaceInFront() ? null : mStack.workspace(currentLevel());
        Windows.State state = workspace == null ? null : mWindows.get(workspace);
        if (state == null || Windows.windowStep(state, paneId, step) != Windows.EDGE
            || paneBeside(step) != Windows.EDGE || !leads(step < 0 ? Windows.LEFT : Windows.RIGHT)) return null;
        return mScreenDrag.begin(true, step) ? mScreenDrag : null;
    }

    /**
     * The row moves one window {@code step} (-1 left, 1 right) from tile {@code fromId}'s and the
     * pane focused last there takes focus ({@link Windows#windowStep}); the row scrolls to it as for
     * any focus. Past the first or last window it goes on to the place there ({@link Beyond}); false with
     * none, or for a pane outside the windows.
     */
    public boolean stepWindow(long fromId, int step) {
        if (mDestroyed || !isWorkspaceInFront()) return false;
        TilingWorkspace workspace = mStack.workspace(currentLevel());
        Windows.State state = workspace == null ? null : mWindows.get(workspace);
        long to = state == null ? Windows.NONE : Windows.windowStep(state, fromId, step);
        if (to == Windows.EDGE) return goBeyond(step < 0 ? Windows.LEFT : Windows.RIGHT);
        return to != Windows.NONE && focusPane(to);
    }

    /**
     * Next and Previous pane as a screen reader's actions on a tile's terminal: the row swipe
     * without a swipe. Given once per terminal view, withdrawn when its pane floats and when the
     * desktop goes. The pane is read from the view's shell when the action runs, so a view that
     * shows another shell since steps from that shell's pane.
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
        long id = shell == null ? TilingStack.NO_PANE : paneOfShell(shell);
        return id != TilingStack.NO_PANE && stepWindow(id, step);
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
    public void onHomeMoved(float travel, @NonNull StackStep step) {
        if (!mDestroyed) mHost.homeRow().moveHome(travel, step);
    }

    /** Told where the stack stands as it moves, for the wallpaper's drift. */
    public interface StackWatcher {
        /**
         * The stack stands at {@code position} (a level: 0 Home, n Workspace n; read on {@code step}) between its top,
         * {@code firstLevel} (Home, or Workspace 1 without Home), and its last Workspace with
         * panes, {@code lastLevel}. Called as the stack slides
         * or settles, and when either end changes; only numbers are written.
         */
        void moveStack(float position, @NonNull StackStep step, int firstLevel, int lastLevel);

        /** As {@link #moveStack}, but the Workspace in front only has another number: nothing on the screen moved. */
        default void renumberStack(float position, @NonNull StackStep step, int firstLevel, int lastLevel) {
            moveStack(position, step, firstLevel, lastLevel);
        }
    }

    /** Told that another window of the Workspace in front is in view, or another part of two. */
    public interface WindowsWatcher {
        /** {@code slides}: they slide on the screen now; else the one in view has another number at once. */
        void windowInView(boolean slides);
    }

    @Nullable private WindowsWatcher mWindowsWatcher;
    /** The Workspace and its window last told of. */
    private int mWindowLevelTold;
    private float mWindowTold;

    public void setWindowsWatcher(@Nullable WindowsWatcher watcher) {
        mWindowsWatcher = watcher;
        noteWindowInView();
    }

    /** What the last render showed of one Workspace: kept by who it is, so it stays right whatever number it has. */
    private static final class Drawn {
        /** Folded, its tabs, and the one in front, from 0, with its pane: every pane is a window of its own there. */
        @NonNull List<KeyboardFold.Tab> tabs = Collections.emptyList();
        int tab = NO_TAB;
        long tabPane = TilingStack.NO_PANE;
        /** What its page showed; null before the first. */
        @Nullable PageShown page;
        /** The headers its page wore, and its maximised panes: a label refresh re-reads them. */
        @NonNull List<ScrollingColumns.TabStrip> headers = Collections.emptyList();
        @NonNull Set<Long> maximised = Collections.emptySet();
        /** The focused pane of its window in front, bare or split, or its full-screen pane; none on a Display. */
        long front = TilingStack.NO_PANE;
        /** Whether {@link #front} stands bare. */
        boolean bare;
    }

    private static final int NO_TAB = -1;
    /** By {@link TilingWorkspace#uid}. */
    @NonNull private final Map<Long, Drawn> mDrawn = new HashMap<>();

    /** What was last shown of the Workspace at {@code level}; null for one never drawn. */
    @Nullable
    private Drawn drawn(int level) {
        TilingWorkspace workspace = mStack.workspace(level);
        return workspace == null ? null : mDrawn.get(workspace.uid());
    }

    /** The view hears who stands where, before anyone asks for a place by its number. */
    private void tellOrder() {
        long[] order = new long[mStack.workspaceCount()];
        for (int i = 0; i < order.length; i++) order[i] = mStack.workspace(i + 1).uid();
        passOnFront();
        mView.stands(order);
    }

    /** The Workspace in front closed as its last pane went to the one that has its number now: what was drawn stays under it. */
    private void passOnFront() {
        TilingWorkspace front = mStack.workspace(currentLevel());
        if (mDrawnFront == 0L || front == null || mStack.numberOfUid(mDrawnFront) != 0) return;
        if (!mView.passOn(mDrawnFront, front, currentLevel())) return;
        Drawn left = mDrawn.remove(mDrawnFront);
        if (left != null) mDrawn.put(front.uid(), left);
        mDrawnFront = front.uid();
    }

    private static void noteTabInView(@NonNull Drawn drawn, @NonNull ShownLayout.Shown shown) {
        List<KeyboardFold.Tab> tabs = shown.tabs();
        drawn.tabs = tabs;
        for (int i = 0; i < tabs.size(); i++) {
            if (!tabs.get(i).focused) continue;
            drawn.tab = i;
            drawn.tabPane = tabs.get(i).paneId;
            return;
        }
        // Maximised or full screen out of the fold it is still the same window, with no tabs to count.
        if (drawn.tab == NO_TAB || shown.mode != ShownLayout.ROW && drawn.tabPane == shown.front) return;
        drawn.tab = NO_TAB;
        drawn.tabPane = TilingStack.NO_PANE;
    }

    /** The window in view on the Workspace at {@code level}, from 0; between two while they slide. */
    @Override
    public float columnAt(int level) {
        Drawn drawn = drawn(level);
        if (drawn != null && drawn.tab != NO_TAB) return drawn.tab;
        float shown = mView.hasPage(level) ? mView.pageAt(level).windowInView() : Float.NaN;
        if (!Float.isNaN(shown)) return shown;
        return windowInFocus(level);
    }

    /** The window in front on the Workspace at {@code level} ({@link Windows.State#front}), from 0. */
    private int windowInFocus(int level) {
        TilingWorkspace workspace = mStack.workspace(level);
        Windows.State state = workspace == null ? null : mWindows.get(workspace);
        if (state == null) return 0;
        // Asked on frames of a slide: the room is measured only where a Float has the focus.
        return Math.max(0, state.windowOf(state.focused != Windows.NONE ? state.focused : state.front(metrics())));
    }

    /**
     * Tells {@code frame} which spot of the map ({@link com.termux.app.wall.WallMap}) its pane shows on: its
     * place's level and the number of its window there. A pinned Float shows over the place in front, and a Float
     * over the window that is in view when it is dressed.
     */
    private void placeOnMap(@NonNull TilingPane pane, @NonNull TilingDesktopView.PaneFrame frame) {
        Place own = mStack.placeOf(pane.id());
        Place place = own == null || pane.isFloat() && pane.isPinned() ? mStack.current() : own;
        if (place.isHome()) {
            frame.standsAt(0, place.homePage());
            return;
        }
        int level = place.workspaceNumber();
        frame.standsAt(level, columnOf(pane.id(), level));
    }

    private int columnOf(long pane, int level) {
        Drawn drawn = drawn(level);
        List<KeyboardFold.Tab> tabs = drawn == null ? Collections.emptyList() : drawn.tabs;
        for (int i = 0; i < tabs.size(); i++) if (tabs.get(i).paneId == pane) return i;
        boolean tabbed = drawn != null && drawn.tab != NO_TAB;
        // Full screen out of the fold, it is still the tab it was, as columnAt has it.
        if (tabbed && drawn.tabPane == pane) return drawn.tab;
        TilingWorkspace workspace = mStack.workspace(level);
        Windows.State state = workspace == null ? null : mWindows.get(workspace);
        int window = state == null ? -1 : state.windowOf(pane);
        if (window >= 0) return window;
        return tabbed ? drawn.tab : windowInFocus(level);
    }

    private void tellWindowInView(boolean slides) {
        if (mDestroyed || !noteWindowInView()) return;
        WindowsWatcher watcher = mWindowsWatcher;
        if (watcher != null) watcher.windowInView(slides);
    }

    /** Notes the window in view; whether the wallpaper is to be told. */
    private boolean noteWindowInView() {
        int level = currentLevel();
        float window = level == 0 ? 0f : columnAt(level);
        // A new place says so by the stack's move, which reads its windows on every frame. One that came in front
        // without a slide was read once, before its windows were laid out.
        boolean another = level == mWindowLevelTold ? window != mWindowTold : mView.position() == level;
        mWindowLevelTold = level;
        mWindowTold = window;
        return another;
    }

    @Nullable private StackWatcher mStackWatcher;
    private float mStackPosition;
    @NonNull private StackStep mStackStep = StackStep.ofHome(StackAxis.BELOW);
    private int mStackFirstLevel;
    private int mStackLastLevel;

    /** Sets who is told where the stack stands; told at once where it stands now. */
    public void setStackWatcher(@Nullable StackWatcher watcher) {
        mStackWatcher = watcher;
        if (watcher != null && !mDestroyed) {
            watcher.moveStack(mStackPosition, mStackStep, mStackFirstLevel, mStackLastLevel);
        }
    }

    @Override
    public void onStackMoved(float position, @NonNull StackStep step, int firstLevel, int lastLevel) {
        noteStack(position, step, firstLevel, lastLevel);
        StackWatcher watcher = mStackWatcher;
        if (!mDestroyed && watcher != null) watcher.moveStack(position, step, firstLevel, lastLevel);
    }

    @Override
    public void onStackRenumbered(float position, @NonNull StackStep step, int firstLevel, int lastLevel) {
        noteStack(position, step, firstLevel, lastLevel);
        StackWatcher watcher = mStackWatcher;
        if (!mDestroyed && watcher != null) watcher.renumberStack(position, step, firstLevel, lastLevel);
    }

    private void noteStack(float position, @NonNull StackStep step, int firstLevel, int lastLevel) {
        int ground = groundLevel();
        mStackPosition = position;
        mStackStep = step;
        mStackFirstLevel = firstLevel;
        mStackLastLevel = lastLevel;
        // A Workspace comes into sight beside Home, or its last part went.
        if (groundLevel() != ground) tellBareGround();
    }

    @Override
    public void onMoveSettled() {
        // The move landed: no landing is predicted any more.
        mLandingLevels.clear();
        // The pinned Floats rode the move to Home; at rest there they park.
        mOpensHeld = true;
        render();
        openHeldSoon();
    }

    /** The time between two terminals opened after a landing, and before the first: a frame or two each. */
    private static final long OPEN_NEXT_MS = 40L;

    /**
     * Since the last landing: the terminals of a place it made a neighbour open one at a time. All in
     * the landing's own frame, two of them held it for 70 ms (pong, 12-23). A gesture opens what is
     * left at once, so no pane comes in empty.
     */
    private boolean mOpensHeld;
    /** How many this render may open while they are held: spent by one that opens, not by one that cannot. */
    private int mOpensLeft;
    /** The last render left one out. */
    private boolean mOpensOwed;
    /** The tiles this render shows on places other than the one in front. */
    @NonNull private final Set<Long> mTilesAhead = new HashSet<>();
    @NonNull private final Runnable mOpenNext = this::openNext;

    private void openHeldSoon() {
        mHandler.removeCallbacks(mOpenNext);
        if (mDestroyed || !mOpensOwed) mOpensHeld = false;
        else mHandler.postDelayed(mOpenNext, OPEN_NEXT_MS);
    }

    private void openNext() {
        if (mDestroyed) return;
        if (inGesture()) {
            mHandler.postDelayed(mOpenNext, OPEN_NEXT_MS);
            return;
        }
        mOpensLeft = 1;
        render();
        mOpensLeft = 0;
        openHeldSoon();
    }

    /** Whether tile {@code id}'s terminal waits for its turn ({@link #mOpensHeld}). */
    private boolean opensLater(long id) {
        if (!mOpensHeld || inGesture() || !mLandingLevels.isEmpty() || !mTilesAhead.contains(id)) return false;
        if (mOpensLeft > 0) return false;
        mOpensOwed = true;
        return true;
    }

    /** How long the screen rests before terminals out of sight record their rows. */
    private static final long RECORD_AHEAD_MS = 400L;
    @NonNull private final Runnable mRecordAhead = this::recordAhead;

    private void recordAheadSoon() {
        mHandler.removeCallbacks(mRecordAhead);
        mHandler.postDelayed(mRecordAhead, RECORD_AHEAD_MS);
    }

    /** Whether a touch or a key is fresh enough that what runs now would cost it a frame. */
    private static boolean userMoving() {
        return com.termux.app.window.UserMotion.shared().underWay(android.os.SystemClock.uptimeMillis());
    }

    /** One live terminal out of sight records its rows ({@link TerminalView#recordAhead}), then the next. */
    private void recordAhead() {
        TerminalPaneController panes = mHost.panes();
        if (mDestroyed || panes == null) return;
        if (inGesture() || mOpensHeld || userMoving()) {
            recordAheadSoon();
            return;
        }
        for (long id : mLivePanes) {
            TerminalView view = panes.getViewForSession(shellOf(id));
            if (view == null || !view.recordAhead()) continue;
            mHandler.postDelayed(mRecordAhead, OPEN_NEXT_MS);
            return;
        }
    }

    @Override
    public void onFloatBoxChanged(long paneId, @NonNull FloatGeometry.Box box) {
        if (mDestroyed || !mStack.setFloatBox(paneId, keptBox(paneId, box))) return;
        render();
        scheduleSave();
    }

    @Override
    public void onTabPressed(long paneId) {
        // The tab's pane shows in its tile and takes the focus.
        focusPane(paneId);
    }

    @Override
    public boolean onTabHeld(long paneId) {
        if (mDestroyed || mStack.pane(paneId) == null) return false;
        // The hold picks the pane up as navigation mode's long press does: the mode goes on.
        mNavigatingToCarry = !mNavigating;
        setNavigating(true);
        return mNavigating;
    }

    /** Pane {@code paneId}'s card opened ({@code open}) or closed (#496): its pill wears the accent while open. */
    public void setPaneCardOpen(long paneId, boolean open) {
        if (mDestroyed) return;
        mView.setCardOpen(paneId, open);
    }

    @Override
    public void onPaneButton(long paneId, @NonNull TilingTabStrip.Button button,
                               @NonNull android.graphics.Rect anchor) {
        if (mDestroyed || mStack.pane(paneId) == null) return;
        switch (button) {
            case SETTINGS: {
                TilingPane pane = mStack.pane(paneId);
                TilingPaneContent content = pane == null ? null : mHost.content(pane.kind());
                if (content != null) content.openSettings(paneId, contentIdOf(pane));
                break;
            }
            case SWIPES: {
                Boolean toProgram = swipesToProgram(paneId);
                if (toProgram != null) setSwipesToProgram(paneId, !toProgram);
                break;
            }
            case MINIMISE:
                setPaneMinimised(paneId, true);
                break;
            case MAXIMISE:
                // Maximised is the focused pane's: it comes in front first.
                focusPane(paneId);
                togglePaneMaximised(paneId);
                break;
            case FLOAT:
            case TILE:
                // The pane floats over its tiles, or a Float tiles again; Home's panes are all Floats.
                if (focusPane(paneId)) toggleFrontFloat();
                break;
            case RENAME:
                renamePaneAsked(paneId);
                break;
            case CLOSE:
            case CLOSE_TAB:
            default:
                // A pane of the Workspace in front closes where it stands: focus, and with it
                // the keyboard, stays on the pane typed in. A running program asks first.
                if (isWorkspaceInFront() && mStack.current().equals(mStack.placeOf(paneId))) closeAsked(paneId);
                else closePaneAsked(paneId);
                break;
        }
    }

    @Override
    public void onTabSlid(long paneId, long besideId, boolean before) {
        if (mDestroyed || mStack.pane(paneId) == null || mStack.pane(besideId) == null) return;
        long shown = shownTabOf(paneId);
        int level = currentLevel();
        if (!mStack.joinTab(paneId, besideId, before)) return;
        // A reorder keeps the group's selection and focus.
        if (shown != TilingStack.NO_PANE) mStack.focusPane(shown);
        afterRearrange(level);
    }

    @Override
    public void onTabMove(long paneId, int step) {
        TilingPane pane = mStack.pane(paneId);
        if (mDestroyed || pane == null) return;
        long neighbour = tabNeighbour(paneId, step);
        if (neighbour == TilingStack.NO_PANE) return;
        long shown = shownTabOf(paneId);
        int before = currentLevel();
        if (!mStack.joinTab(paneId, neighbour, step < 0)) return;
        // A reorder keeps the group's selection and focus.
        if (shown != TilingStack.NO_PANE) mStack.focusPane(shown);
        afterRearrange(before);
    }

    @Override
    public void onTabDetach(long paneId) {
        separatePane(paneId);
    }

    @Override
    public boolean onPaneMove(long paneId, @NonNull PaneMove move) {
        return runPaneMove(paneId, move);
    }

    /** The tab {@code step} places from {@code paneId} in its group; NO_PANE past either end. */
    private long tabNeighbour(long paneId, int step) {
        List<TilingPane> group = groupOf(paneId);
        for (int i = 0; i < group.size(); i++) {
            if (group.get(i).id() != paneId) continue;
            int to = i + step;
            return to < 0 || to >= group.size() ? TilingStack.NO_PANE : group.get(to).id();
        }
        return TilingStack.NO_PANE;
    }

    /** The tab shown in {@code paneId}'s tile group; NO_PANE for a Float or a pane on Home. */
    private long shownTabOf(long paneId) {
        return PaneDrop.shownTabOf(mStack, paneId);
    }

    /** The panes of {@code paneId}'s tile group, in order; empty for a Float or a pane on Home. */
    @NonNull
    private List<TilingPane> groupOf(long paneId) {
        return PaneDrop.groupOf(mStack, paneId);
    }

    @Override
    public void onHeaderDrop(long paneId, boolean wholeGroup, int level, @NonNull NavigationDrop.Drop drop,
                             int slot) {
        if (mDestroyed) return;
        mPanning = false;
        if (mView.isResizingGap()) endDragOnChange();
        // dropFromHeader sets the focus too.
        dropFromHeader(paneId, wholeGroup, level, drop, slot);
        placeChanged();
    }

    /**
     * A tab ({@code paneId}) or a whole pane (its group, {@code wholeGroup}) let go from a
     * header on the page of Workspace {@code level}: a tab drop goes in before tab {@code slot}
     * of the target's group (its count, or -1, appends), any other drop as {@link #dropPane}.
     * A whole pane lands as its first tab does and its other tabs join it, in order. False when
     * nothing changed.
     */
    @VisibleForTesting
    boolean dropFromHeader(long paneId, boolean wholeGroup, int level, @NonNull NavigationDrop.Drop drop,
                           int slot) {
        return PaneDrop.dropFromHeader(mStack, mWindows, metrics(), paneId, wholeGroup, level, drop, slot);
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
    public void onRoomChanging() {
        mRoomBack = false;
        mRoomAheadPx = 0;
        mRoomAheadWidthPx = mRoomAheadLeftPx = 0;
        // The pass resizing the desktop lays the panes out at the last render's size, and the
        // render it posts at the new one: the shells hear only the second (full screen, 12-16).
        TerminalPaneController panes = mHost.panes();
        if (panes != null) panes.holdGridForRoom();
    }

    @Override
    public void onRoomChanged() {
        mRoomBack = false;
        mRoomAheadPx = 0;
        mRoomAheadWidthPx = mRoomAheadLeftPx = 0;
        try {
            render();
        } finally {
            TerminalPaneController panes = mHost.panes();
            if (panes != null) panes.releaseGridForRoom();
        }
    }

    @Override
    public void onGapDragBegin(@NonNull TilingInput.Zone zone) {
        clearGapDrag();
        TilingWorkspace workspace = isWorkspaceInFront() ? mStack.workspace(currentLevel()) : null;
        // A full-screen or maximised pane stands over the edges: nothing there to drag.
        if (mDestroyed || workspace == null || zone.kind != TilingInput.Zone.Kind.EDGE
            || mStack.fullScreenPane(currentLevel()) != null || maximisedOf(workspace) != TilingStack.NO_PANE) {
            return;
        }
        TilingDesktopView.Page page = mView.pageAt(currentLevel());
        Windows.State state = mWindows.get(workspace);
        if (state == null || zone.column < 0 || zone.column >= page.picture().edges().size()) return;
        mGapBase = state;
        mGapEdge = page.picture().edges().get(zone.column);
        mGapScaleY = page.picture().edgeScaleY();
        mGapWorkspace = workspace;
        mGapZone = zone;
        mGapDelta = 0f;
    }

    /**
     * The drag has moved {@code dx}, {@code dy} px from where the finger went down. Its first
     * movement chooses the pane that changes, the one behind the finger, for the whole drag
     * ({@link Windows#beginDrag}); then the frames follow ({@link TilingDesktopView#previewGap}), moved
     * and cut without a layout, so no terminal grid or Linux app resizes until the finger lifts
     * (ADR 0019). Past its first movement nothing is allocated here.
     */
    @Override
    public void onGapDrag(@NonNull TilingInput.Zone zone, float dx, float dy) {
        if (mDestroyed || mGapBase == null || mGapEdge == null || mGapWorkspace == null) return;
        if (mGapPlan == null) {
            float along = mGapEdge.horizontal ? dy : dx;
            if (along == 0f) return;
            Windows.Metrics metrics = metrics(mGapWorkspace);
            mGapDrag = Windows.beginDrag(mGapBase, mGapEdge, along > 0f ? 1 : -1, metrics);
            mGapPlan = PushPreview.of(mGapDrag, mGapBase, metrics);
            mView.beginGapPreview(mGapPlan, mGapScaleY);
        }
        // Shortened above the keyboard, a finger's travel up or down is the laid-out travel scaled.
        mGapDelta = mGapPlan.delta(dx, dy / mGapScaleY);
        mView.previewGap(mGapDelta);
    }

    /** Whether {@code workspace} no longer holds the panes the running edge drag began with. */
    private boolean panesChanged(@NonNull TilingWorkspace workspace) {
        if (mGapBase == null) return false;
        Set<Long> now = new HashSet<>();
        for (long[] tile : Windows.tilesOf(workspace)) now.add(tile[0]);
        Set<Long> then = new HashSet<>();
        for (long id : mGapBase.panes()) then.add(id);
        return !now.equals(then);
    }

    /**
     * A pane came or went mid-drag (or something else rearranged the Workspace): the drag ends
     * here and what it dragged is kept; the caller (or the next render) lays it out.
     */
    private void endDragOnChange() {
        mView.endGapDrag();
        commitGapDrag();
        scheduleSave();
    }

    /** Keeps what the running drag made: the new home, or the push. */
    private boolean commitGapDrag() {
        TilingWorkspace workspace = mGapWorkspace;
        Windows.Drag drag = mGapDrag;
        float d = mGapDelta;
        boolean committed = false;
        if (workspace != null && drag != null && d != 0f) {
            mWindows.put(workspace, drag.to(d));
            mResizes++;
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
        mGapScaleY = 1f;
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
        mGapLetGo = true;
        try {
            render();
        } finally {
            mGapLetGo = false;
        }
        scheduleSave();
    }

    /** The render that lays out a gap where the finger let it go: its panes stand there already, none slides. */
    private boolean mGapLetGo;

    /** A double tap on an edge's handle undoes its pushes; home stays where it is ({@link Windows#unpush}). */
    @Override
    public void onGapSnap(@NonNull TilingInput.Zone zone) {
        TilingWorkspace workspace = isWorkspaceInFront() ? mStack.workspace(currentLevel()) : null;
        if (mDestroyed || workspace == null || zone.kind != TilingInput.Zone.Kind.EDGE) return;
        Windows.State state = mWindows.get(workspace);
        TilingDesktopView.Page page = mView.pageAt(currentLevel());
        if (state == null || zone.column < 0 || zone.column >= page.picture().edges().size()) return;
        mWindows.put(workspace, Windows.unpush(state, page.picture().edges().get(zone.column)));
        render();
        scheduleSave();
    }

    // ---- a drag from outside the panes -------------------------------------------------------------

    /** The screen under a finger on the Dock, its top row or a title bar. */
    @NonNull
    public ScreenDrag screenDrag() {
        return mScreenDrag;
    }

    @NonNull private java.util.function.Supplier<com.termux.app.wall.PagesDrag> mHomePages = () -> null;

    /** Home's pages under a drag from outside them, once there are any; null for none. */
    public void setHomePages(@NonNull java.util.function.Supplier<com.termux.app.wall.PagesDrag> pages) {
        mHomePages = pages;
    }

    private boolean mTitleBarSwipes;

    /** Whether a swipe on a title bar moves the screen, a drag there picking up only after a rest. */
    public void setTitleBarSwipes(boolean on) {
        mTitleBarSwipes = on;
    }

    private boolean mTerminalSwipes = true;

    /** Settings' Swipe on the terminal to switch windows: off, every sideways swipe stays the terminal's. */
    public void setTerminalSwipes(boolean on) {
        mTerminalSwipes = on;
    }

    @Nullable
    @Override
    public ScreenDrag titleBarDrag() {
        return mTitleBarSwipes && !mDestroyed ? mScreenDrag : null;
    }

    /** Who shows how a {@link #screenDrag} goes, beside the screen itself. */
    public void setScreenDragWatcher(@Nullable ScreenDrag.Watcher watcher) {
        mScreenDrag.setWatcher(watcher);
    }

    @NonNull private final DesktopScreenDrag mScreenDrag;

    private final class ScreenDragDesk implements DesktopScreenDrag.Desk {
        @Override public boolean free() {
            return !mDestroyed && !mView.isCarrying() && !mView.isResizingGap();
        }

        @Override public int level() {
            return currentLevel();
        }

        @Nullable @Override public Beyond beyond(int direction) {
            return TilingDesktop.this.beyond(direction);
        }

        @Override public long paneBeside(int step) {
            return TilingDesktop.this.paneBeside(step);
        }

        @Nullable @Override public com.termux.app.wall.PagesDrag homePages() {
            return mHomePages.get();
        }

        @Override public void placeDragBegan(@NonNull Beyond toward) {
            // Under the finger renders build views and nothing is decided, as in a navigation pan.
            mPanning = true;
            if (toward.assistant) standAssistantBy(currentLevel());
            if (toward.exists && toward.level > 0 && !mHeldLevels.contains(toward.level)) expectLanding(toward.level);
            else if (mOpensOwed) render();
        }

        @Override public void landPlace(int direction, float velocityPx) {
            mPanning = false;
            Beyond there = beyond(direction);
            if (there == null || !there.follows) {
                placeDragBack(velocityPx);
                goBeyond(direction);
                return;
            }
            mView.armPlaceSettle(there, velocityPx);
            try {
                goBeyond(direction);
            } finally {
                mView.disarmPlaceSettle();
            }
        }

        @Override public void placeDragBack(float velocityPx) {
            mPanning = false;
            if (mView.placeDragging()) {
                mView.placeDragBack(velocityPx, StackMotion.kindFor(mHost.reducedMotion()) != StackMotion.Kind.FADE);
            }
            // At rest already, what the drag built is decided now; else the settle's end does it.
            if (!inGesture()) render();
        }

        @Override public boolean landWindow(int step) {
            long to = TilingDesktop.this.paneBeside(step);
            if (to == Windows.EDGE) return goBeyond(step < 0 ? Windows.LEFT : Windows.RIGHT);
            return to != Windows.NONE && focusPane(to);
        }
    }

    /**
     * The pane a sideways drag of the screen brings in: folded, the next tab's; else the one focused
     * last in the window {@code step} from the one in front ({@link Windows.State#front}), under a Float too.
     * {@link Windows#NONE} for none, {@link Windows#EDGE} where the row goes on to another place.
     */
    private long paneBeside(int step) {
        TilingWorkspace workspace = mDestroyed || !isWorkspaceInFront() ? null : mStack.workspace(currentLevel());
        Windows.State state = workspace == null ? null : mWindows.get(workspace);
        if (state == null || step == 0) return Windows.NONE;
        long tab = KeyboardFold.stepTab(frontFoldTabs(), step);
        if (tab != KeyboardFold.NO_TAB) return tab;
        return Windows.windowStep(state, state.front(metrics()), step);
    }

    // ---- moves -----------------------------------------------------------------------------------

    /**
     * Whether {@code direction} goes to the Workspace above or below because the one in front is
     * folded: up and down never focus a hidden pane.
     */
    private boolean foldedStepsPlace(int direction) {
        return (direction == Windows.UP || direction == Windows.DOWN) && !frontFoldTabs().isEmpty();
    }

    /**
     * Focus moves {@code direction} by the windows' shape ({@link Windows#neighbour}): inside the window,
     * left or right on to the next window, up or down past the window's top or bottom to the place above
     * or below (Home at the top). On Home, or on a Float, the stack's own order moves it.
     */
    private void moveFocus(int direction) {
        TilingWorkspace workspace = isWorkspaceInFront() ? mStack.workspace(currentLevel()) : null;
        long id = mStack.focusedPaneId();
        Windows.State state = workspace == null ? null : mWindows.get(workspace);
        TilingPane pane = id == TilingStack.NO_PANE ? null : mStack.pane(id);
        if (state == null || pane == null || pane.isFloat() || state.windowOf(id) < 0) {
            // The stack's own focus order first; past its end lie the places.
            boolean moved = isWorkspaceInFront() && (direction == Windows.LEFT ? mStack.focusLeft()
                : direction == Windows.RIGHT ? mStack.focusRight() : mStack.focusInTile(direction == Windows.UP ? -1 : 1));
            if (moved) focusChanged();
            else goBeyond(direction);
            return;
        }
        // Folded, left and right move between the capsules, in the Workspace's order; past the
        // first or last the windows' shape takes over. Up and down stay the Workspaces': no hidden
        // pane above or below is focused.
        List<KeyboardFold.Tab> tabs = frontFoldTabs();
        if (foldedStepsPlace(direction)) {
            goBeyond(direction);
            return;
        }
        if (direction == Windows.LEFT || direction == Windows.RIGHT) {
            long tab = KeyboardFold.stepTab(tabs, direction == Windows.LEFT ? -1 : 1);
            if (tab != KeyboardFold.NO_TAB) {
                if (mStack.focusPane(tab)) focusChanged();
                return;
            }
        }
        long to = Windows.neighbour(state, id, direction, metrics());
        if (to == Windows.EDGE) {
            goBeyond(direction);
        } else if (to != Windows.NONE && mStack.focusPane(to)) {
            focusChanged();
        }
    }

    /**
     * Leader+Shift+left or right (round 3): the focused pane trades places with its neighbour that
     * way, by the windows' shape, each keeping the other's size ({@link Windows#swap}).
     */
    private void moveFrontSideways(int step) {
        long id = mStack.focusedPaneId();
        TilingWorkspace workspace = isWorkspaceInFront() ? mStack.workspace(currentLevel()) : null;
        Windows.State state = workspace == null ? null : mWindows.get(workspace);
        if (state == null || id == TilingStack.NO_PANE) return;
        if (mView.isResizingGap()) endDragOnChange();
        long other = Windows.neighbour(state, id, step < 0 ? Windows.LEFT : Windows.RIGHT, metrics());
        // No pane goes past the first or last window: Home and the Assistant take none.
        if (other < 0) return;
        mWindows.put(workspace, Windows.swap(state, id, other));
        focusChanged();
    }

    /** The focused pane goes to the Workspace above ({@code -1}) or below and the view follows it. */
    private void moveFrontVertically(int step) {
        // Beside, Workspace 1 has nothing above it: Home stands to its left.
        if (mAxis.stepOf(step < 0 ? Windows.UP : Windows.DOWN, currentLevel()) == 0) return;
        moveFrontToAdjacentWorkspace(step);
    }

    /** The focused pane goes to the Workspace before ({@code -1}) or after it and the view follows it. */
    private void moveFrontToAdjacentWorkspace(int step) {
        long id = mStack.focusedPaneId();
        Place here = mStack.current();
        if (!isWorkspaceInFront() || id == TilingStack.NO_PANE) return;
        int target = here.workspaceNumber() + step;
        if (target < 1 || target > mStack.workspaceCount()) return;
        int before = currentLevel();
        if (!mStack.movePane(id, Place.workspace(target))) return;
        mStack.focusPane(id);
        afterRearrange(before);
    }

    /** The focused pane goes to Workspace {@code number}, the view staying where it is (#439). */
    private boolean sendFrontPaneTo(int number) {
        long id = mStack.focusedPaneId();
        if (!isWorkspaceInFront() || id == TilingStack.NO_PANE
            || number > mStack.workspaceCount()) return false;
        movePane(id, Place.workspace(number));
        return true;
    }

    /** The focused pane joins its neighbour's tab group, or leaves the one it is in (#439). */
    private void tabFrontWithNeighbour() {
        long id = mStack.focusedPaneId();
        if (!isWorkspaceInFront() || id == TilingStack.NO_PANE) return;
        int before = currentLevel();
        if (!mStack.toggleTab(id)) return;
        afterRearrange(before);
    }

    /** A new terminal after the focused pane, in its directory; from Home in a new Workspace. */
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
     * Leader+Shift+Enter: a new terminal in a new full-screen window right of the one in front
     * (ADR 0050), whatever Auto tile says; from Home a new window as ever.
     */
    private void openTerminalWindow() {
        Place before = mStack.current();
        TilingWorkspace workspace = isWorkspaceInFront() ? mStack.workspace(currentLevel()) : null;
        Windows.Metrics metrics = workspace == null ? null : metrics();
        Windows.State windows = workspace == null ? null : windowsOf(workspace, metrics);
        long opened = openShellTile(null);
        if (windows != null && opened != TilingStack.NO_PANE && mStack.workspace(currentLevel()) == workspace) {
            mWindows.put(workspace, Windows.newWindow(Windows.remove(windows, opened), opened));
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
     * on, new windows split the focused one; off, each opens a full-screen window to the right. The
     * panes already open stay where they are. False for no such Workspace or no change.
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
        AppNotice.readout(mView.getContext(),
            mView.getContext().getString(on ? R.string.tiling_auto_tile_on : R.string.tiling_auto_tile_off));
    }

    // ---- Fit panes (ADR 0069) --------------------------------------------------------------------

    /** Whether Workspace {@code number}'s Fit panes is on; true for no such Workspace (the default). */
    public boolean isFitPanes(int number) {
        TilingWorkspace workspace = mStack.workspace(number);
        return workspace == null || workspace.fitPanes();
    }

    /**
     * Turns Workspace {@code number}'s Fit panes on or off (the Workspace menu's switch, the Fit
     * panes key): on, resizing trades space and what is pushed off a window comes back inside it at
     * once; off, a window's outermost edge pushes. False for no such Workspace or no change.
     */
    public boolean setFitPanes(int number, boolean on) {
        if (mDestroyed) return false;
        TilingWorkspace workspace = mStack.workspace(number);
        if (workspace == null || workspace.fitPanes() == on) return false;
        // A drag under way ends by the rule it began with.
        if (mView.isResizingGap()) endDragOnChange();
        mStack.setFitPanes(number, on);
        render();
        scheduleSave();
        return true;
    }

    /** The Fit panes key: the Workspace in front's switch flips, with a short notice saying which. */
    private void toggleFitPanes() {
        if (!isWorkspaceInFront()) return;
        int number = currentLevel();
        boolean on = !isFitPanes(number);
        if (!setFitPanes(number, on)) return;
        AppNotice.readout(mView.getContext(),
            mView.getContext().getString(on ? R.string.tiling_fit_panes_on : R.string.tiling_fit_panes_off));
    }

    /**
     * Opens a terminal tile in {@code cwd} (null takes the focused terminal's directory) right of
     * the focused pane; nothing is laid out yet. Returns its id, or {@link TilingStack#NO_PANE}
     * while the terminal's setup has failed.
     */
    private long openShellTile(@Nullable String cwdOrNull) {
        if (refusedBySetup()) return TilingStack.NO_PANE;
        return openTiled(shellSpec(cwdOrNull));
    }

    @NonNull private java.util.function.Supplier<Runnable> mFailedSetup = () -> null;

    /**
     * {@code failed} gives what says why the terminal's setup failed and offers to try again, or
     * null while it did not. With one the desktop opens no terminal, and the terminal panes
     * already standing say so ({@link TerminalNotReady}).
     */
    public void setFailedSetup(@NonNull java.util.function.Supplier<Runnable> failed) {
        mFailedSetup = failed;
    }

    /** A terminal asked for while its setup has failed: that is explained, and nothing opens. */
    private boolean refusedBySetup() {
        Runnable explain = mFailedSetup.get();
        if (explain == null) return false;
        explain.run();
        return true;
    }

    /** A shell in {@code cwdOrNull}, else in the focused terminal's directory. */
    @NonNull
    private PaneSpec shellSpec(@Nullable String cwdOrNull) {
        String cwd = cwdOrNull;
        long focused = mStack.focusedPaneId();
        TilingPane pane = focused == TilingStack.NO_PANE ? null : mStack.pane(focused);
        if (cwd == null && pane != null && pane.kind() == PaneKind.SHELL) {
            TerminalSession shell = shellOf(focused);
            cwd = shell != null ? shell.getCwd() : pane.workingDirectory();
        }
        return PaneSpec.shell(cwd);
    }

    /**
     * Closes the focused pane and its shell, asking first when the shell runs a program ({@link
     * Host#confirmClose}); an idle or ended shell closes at once.
     */
    private void closeFocused() {
        if (!isWorkspaceInFront()) return;
        long id = mStack.focusedPaneId();
        if (id == TilingStack.NO_PANE) return;
        closeAsked(id);
    }

    /**
     * Closes pane {@code id} (of the Workspace in front, or a Float on Home) and its shell, asking first as
     * {@link #closeFocused} does; focus stays where it is unless it was on this pane.
     */
    private void closeAsked(long id) {
        closeAsked(id, null);
    }

    /**
     * {@link #closeAsked(long)}, running {@code closed} once the pane has gone, not when the user
     * keeps it: a Linux app asked to close runs it when it does ({@link #mClosingWatches}).
     */
    private void closeAsked(long id, @Nullable Runnable closed) {
        TilingPane pane = mStack.pane(id);
        if (pane != null && pane.kind() != PaneKind.SHELL) {
            TilingPaneContent content = mHost.content(pane.kind());
            long contentId = contentIdOf(pane);
            // A Linux window still waiting for its app has nothing to ask: it closes.
            boolean waiting = pane.kind() == PaneKind.LINUX_APP && contentId == LinuxWindowReturn.NO_LINUX_ID;
            if (waiting || content == null || content.close(id, contentId)) closePane(id);
            if (closed == null) return;
            if (mStack.pane(id) == null) closed.run();
            else mClosingWatches.put(id, closed);
            return;
        }
        TerminalSession shell = shellOf(id);
        if (shell == null) {
            closePane(id);
            if (closed != null) closed.run();
            return;
        }
        // Asked again while it switches off: it is the same close.
        if (mSwitchingOff.contains(id)) return;
        mHost.confirmClose(shell, paneOnScreen(id), () -> {
            // The answer may come after the pane went another way, or its shell changed.
            if (mDestroyed || mStack.pane(id) == null || shellOf(id) != shell) return;
            Runnable close = () -> {
                mSwitchingOff.remove(id);
                if (mDestroyed || mStack.pane(id) == null || shellOf(id) != shell) return;
                TerminalPaneController panes = mHost.panes();
                TerminalPaneController.Window hosted = panes == null ? null
                    : panes.hostedFloatFor(HostedOwner.workspacePane(id));
                closePane(id, hosted);
                mHost.killShell(shell);
                if (closed != null) closed.run();
            };
            // Overview, which waits to hear of it, shows a picture of the pane: that goes at once.
            TerminalPaneController panes = closed == null ? mHost.panes() : null;
            if (panes != null && panes.switchOff(shell, close)) mSwitchingOff.add(id);
            else close.run();
        });
    }

    /** The shell panes switching off, which close once they have ({@link #closeAsked}). */
    @NonNull private final Set<Long> mSwitchingOff = new HashSet<>();

    /**
     * Shell pane {@code id} switches off and closes then ({@link TerminalPaneController#switchOff}).
     * True when the panes of its window slide over it as it goes: its frame has the line to carry.
     */
    public boolean onPaneSwitchesOff(long id) {
        return !mDestroyed && mView.carriesOffLine(currentLevel(), id);
    }

    /**
     * Closes pane {@code paneId} where it stands, the place in front unchanged (Overview's trash),
     * asking first as the Close key does; with {@code whole}, every pane of the window holding it,
     * its tabs too, each asking for itself. {@code closed} runs after each pane that goes.
     */
    public void closeWhereItStands(long paneId, boolean whole, @NonNull Runnable closed) {
        if (mDestroyed || mStack.pane(paneId) == null) return;
        List<Long> going = new ArrayList<>();
        Place from = mStack.placeOf(paneId);
        TilingWorkspace source = !whole || from == null || from.isHome() ? null
            : mStack.workspace(from.workspaceNumber());
        if (source != null) {
            Windows.State state = windowsOf(source, metrics());
            int window = state.windowOf(shownTabOf(source, paneId));
            // Each pane of the window and its tabs, read before anything closes.
            if (window >= 0) {
                for (long leaf : state.windows.get(window).panes()) {
                    for (long tab : tabOrderOf(source, leaf)) if (!going.contains(tab)) going.add(tab);
                }
            }
        }
        if (going.isEmpty()) going.add(paneId);
        for (long id : going) {
            if (mStack.pane(id) != null) closeAsked(id, closed);
        }
    }

    /**
     * Closes every pane of Workspace {@code number} where they stand, their shells with them,
     * asking nothing: the caller asked for the Workspace whole (Overview's Close). {@code closed}
     * runs after each pane that goes, a Linux app's once the app has.
     */
    public void closeWorkspaceWhereItStands(int number, @NonNull Runnable closed) {
        TilingWorkspace workspace = mDestroyed ? null : mStack.workspace(number);
        if (workspace == null) return;
        for (TilingPane pane : new ArrayList<>(workspace.panes())) {
            if (mStack.pane(pane.id()) == null) continue;
            if (pane.kind() != PaneKind.SHELL) closeAsked(pane.id(), closed);
            else if (closeShellPaneNow(pane.id())) closed.run();
        }
    }

    /** Pane {@code id}'s frame on screen, or null when it is not laid out. */
    @Nullable
    private android.graphics.Rect paneOnScreen(long id) {
        View frame = mView.frameOf(id);
        if (frame == null || !frame.isLaidOut() || frame.getWidth() <= 0) return null;
        int[] at = new int[2];
        frame.getLocationOnScreen(at);
        return new android.graphics.Rect(at[0], at[1], at[0] + frame.getWidth(), at[1] + frame.getHeight());
    }

    /**
     * Closes shell pane {@code id} at once, asking nothing, its shell killed with it (the local
     * API's pane close, whose caller opened it): the pane leaves the stack whether or not its
     * shell has a process yet. True when the pane is gone.
     */
    public boolean closeShellPaneNow(long id) {
        TilingPane pane = mStack.pane(id);
        if (mDestroyed || pane == null || pane.kind() != PaneKind.SHELL) return false;
        TerminalSession shell = shellOf(id);
        TerminalPaneController panes = mHost.panes();
        TerminalPaneController.Window hosted = panes == null ? null
            : panes.hostedFloatFor(HostedOwner.workspacePane(id));
        closePane(id, hosted);
        if (shell != null) mHost.killShell(shell);
        return mStack.pane(id) == null;
    }

    /**
     * Closes the pane of {@code shell} and leaves the shell running, for one that goes on elsewhere
     * (a separate terminal). What the user called the pane, or null.
     */
    @Nullable
    public String letGoOf(@NonNull TerminalSession shell) {
        long id = mDestroyed ? TilingStack.NO_PANE : paneOfShell(shell);
        TilingPane pane = id == TilingStack.NO_PANE ? null : mStack.pane(id);
        if (pane == null) return null;
        TerminalPaneController panes = mHost.panes();
        closePane(id, panes == null ? null : panes.hostedFloatFor(HostedOwner.workspacePane(id)));
        return pane.name();
    }

    /** What the user or its program calls the pane of {@code shell}, empty for neither; null when it has none here. */
    @Nullable
    public String paneNameOf(@NonNull TerminalSession shell) {
        long id = paneOfShell(shell);
        TilingPane pane = id == TilingStack.NO_PANE ? null : mStack.pane(id);
        if (pane == null) return null;
        String name = pane.name() == null || pane.name().isEmpty() ? shell.getTitle() : pane.name();
        return name == null ? "" : name.trim();
    }

    /**
     * Takes pane {@code id} out of the stack. An emptied Workspace above the one in front goes
     * and renumbers it, so the view follows the level in front whenever it moved.
     */
    private void closePane(long id) {
        closePane(id, null);
    }

    /**
     * {@link #closePane(long)}, letting go of the pane's shell float {@code hosted} once the
     * stack has closed it: a shell that takes focus takes the float's focus first. Whatever comes
     * next (a shell, a Linux or Display pane, nothing), the float leaving is a close, never
     * focus let go: the keyboard stays as it was (the keyboard model).
     */
    private void closePane(long id, @Nullable TerminalPaneController.Window hosted) {
        mShells.remove(id);
        mShellFolders.remove(id);
        mToSwitchOn.remove(id);
        mFailsafePanes.remove(id);
        mSwitchingOff.remove(id);
        mPictures.drop(id);
        TilingPane pane = mStack.pane(id);
        if (pane != null && pane.kind() != PaneKind.SHELL) letContentGo(pane);
        Long closedLinux = mLinux.remove(id);
        if (closedLinux != null) mLinuxEdges.remove(closedLinux);
        mLinuxWaiting.remove(id);
        mRelaunch.forget(id);
        mSizeStep.remove(id);
        int before = currentLevel();
        TilingWorkspace frontBefore = isWorkspaceInFront() ? mStack.workspace(before) : null;
        boolean closed = mStack.close(id);
        if (hosted != null) letHostedGo(hosted);
        if (!closed) return;
        // A Workspace that went may leave its number to another: the view then shows a new place.
        boolean otherFront = frontBefore != null && mStack.workspace(currentLevel()) != frontBefore;
        if (currentLevel() != before || otherFront) placeChanged();
        else focusChanged();
    }

    /**
     * Removes a closed pane's shell float, handing its focus to the shell in focus now; with
     * another kind next, the pane controller hears the float's focus closed, not released.
     */
    private void letHostedGo(@NonNull TerminalPaneController.Window hosted) {
        TerminalPaneController panes = mHost.panes();
        if (panes == null) return;
        if (panes.focusedHomeFloat() == hosted) {
            long next = frontFocusedPaneId();
            TerminalPaneController.Window heir = next == TilingStack.NO_PANE ? null
                : panes.hostedFloatFor(HostedOwner.workspacePane(next));
            if (heir != null && heir != hosted && panes.isHostedFloatInSlot(heir))
                panes.focusHomeFloat(heir, TerminalFocus.Cause.HEIR);
        }
        panes.removeWindow(hosted);
    }

    /**
     * The pane that takes focus as {@code id} leaves its Workspace ({@link TilingStack.Heir}): one in
     * the same window, which stays in front, else in the window visited last
     * ({@link Windows#landingAfterClose}); for the last Float shown, the tile in front under it
     * ({@link Windows.State#front}).
     * {@link TilingStack#NO_PANE} when the stack's neighbour rule decides (another Float, a tab whose
     * group stays).
     */
    private long heirOf(long id, boolean withTabs) {
        Place place = mStack.placeOf(id);
        TilingPane pane = mStack.pane(id);
        if (place == null || place.isHome() || pane == null || pane.isMinimised()) return TilingStack.NO_PANE;
        TilingWorkspace workspace = mStack.workspace(place.workspaceNumber());
        if (workspace == null) return TilingStack.NO_PANE;
        Windows.Metrics metrics = metrics();
        if (metrics.width <= 0 || metrics.height <= 0) return TilingStack.NO_PANE;
        long heir;
        if (pane.isFloat()) {
            for (TilingPane other : workspace.floats()) {
                if (other != pane && !other.isMinimised()) return TilingStack.NO_PANE;
            }
            heir = windowsOf(workspace, metrics).front(metrics);
        } else {
            int g = groupIndexOf(workspace, id);
            if (g < 0 || !withTabs && sharesTabLeaf(workspace.groups().get(g))) return TilingStack.NO_PANE;
            heir = Windows.landingAfterClose(windowsOf(workspace, metrics), id);
        }
        return heir == Windows.NONE ? TilingStack.NO_PANE : heir;
    }

    /** A tab group with company shares one window leaf; a stack's members each hold a leaf of their own. */
    private static boolean sharesTabLeaf(@NonNull TileGroup group) {
        return group.mode() == TileGroup.Mode.TABS && group.panes().size() > 1;
    }

    private void focusChanged() {
        mRenderAtRest = false;
        if (mStack.current().isHome() && mStack.focusedPaneId() != TilingStack.NO_PANE) mHomeFloatLast = true;
        noteFocusForPictures();
        render();
        scheduleSave();
    }

    /** The place in front as {@link #placeChanged} last left it. */
    private int mLevelInFront;

    /** The step the screen goes to the place in front now, from the one at {@code from}; null where it fades. */
    @Nullable
    private StackStep wayFrom(int from) {
        int to = currentLevel();
        if (to == 0 && from > 0 && frontAssistantBy() > 0) return new StackStep(PlaceSide.RIGHT, frontAssistantBy());
        return Beyond.wayTo(to, from, to > 0 && mHost.homeRow().rowOnAssistant() ? assistantStandsBy() : 0, mAxis);
    }

    private void placeChanged() {
        android.os.Trace.beginSection("Place.changed");
        int from = mLevelInFront;
        mLevelInFront = currentLevel();
        tellOrder();
        try {
            // Home itself comes in front: a row left on the Assistant's page a moment ago turns first, out of sight.
            if (!mToAssistant && mLevelInFront == 0 && from > 0 && mHost.homeRow().rowOnAssistant()) mHost.homeRow().turnToHome(false);
            noteLastWorkspace();
            android.os.Trace.beginSection("Place.pictures");
            noteFocusForPictures();
            android.os.Trace.endSection();
            // Home sets the trackpad aside; a Workspace in front resumes it.
            android.os.Trace.beginSection("Place.trackpad");
            applyTrackpadMode();
            android.os.Trace.endSection();
            CommitListener commits = mCommitListener;
            android.os.Trace.beginSection("Place.commit");
            if (commits != null) commits.frontCommitted(mStack.current(), from == 0);
            android.os.Trace.endSection();
            android.os.Trace.beginSection("Place.moveTo");
            mView.setMotionKind(StackMotion.kindFor(mHost.reducedMotion()));
            mView.moveTo(currentLevel(), wayFrom(from), !mUnseen);
            android.os.Trace.endSection();
            android.os.Trace.beginSection("Place.render");
            render();
            android.os.Trace.endSection();
            scheduleSave();
        } finally {
            android.os.Trace.endSection();
        }
    }

    // ---- pane pictures ----------------------------------------------------------

    /** A place's ordinal for the pictures' distance from the front: Home 0, a Workspace its number. */
    private static int pictureOrdinal(@NonNull Place place) {
        return place.isHome() ? 0 : place.workspaceNumber();
    }

    /** Focus moved: the pane it left is taken at the next rest. */
    private void noteFocusForPictures() {
        long now = frontFocusedPaneId();
        if (mPictureLast != TilingStack.NO_PANE && mPictureLast != now) {
            // Taken at the next rest, off the frame that moved focus: a tile still laid out stays
            // until then, and the render that parks one first takes it before (beforeParking). A
            // Float leaving its place is taken at once, before it is parked.
            TilingPane left = mStack.pane(mPictureLast);
            if (left != null && left.isFloat() && mPictureLastPlace != pictureOrdinal(mStack.current())) {
                mPictures.takeNow(mPictureLast, mPictureLastPlace);
            } else {
                mPictures.left(mPictureLast, mPictureLastPlace);
            }
        }
        mPictureLast = now;
        mPictureLastPlace = pictureOrdinal(mStack.current());
    }

    /** Pane {@code paneId}'s picture, or null for its schematic card. */
    @Nullable
    public android.graphics.Bitmap pictureOf(long paneId) {
        return mPictures.get(paneId);
    }

    /** The Switcher or Overview opened: the panes on screen are taken, one per frame. */
    public void pictureVisible() {
        if (mDestroyed || !isWorkspaceInFront()) return;
        int place = pictureOrdinal(mStack.current());
        for (TilingPane pane : frontPanes()) {
            if (!pane.isMinimised()) mPictures.visible(pane.id(), place);
        }
    }

    /** The launcher is leaving for an Android app: the pane in focus is taken. */
    public void pictureFront() {
        if (mDestroyed) return;
        mPictures.left(frontFocusedPaneId(), pictureOrdinal(mStack.current()));
    }

    /** The system asked for memory at {@code level}: the pictures trim to it. */
    public void trimPictures(int level) {
        mPictures.trim(level);
    }

    // ---- rendering -------------------------------------------------------------------------------

    /**
     * What waits on a pane asked to close that goes in its own time (a Linux app): each runs once
     * its pane has left the stack, read on the render the leaving brings. One per pane, the latest.
     */
    private final Map<Long, Runnable> mClosingWatches = new HashMap<>();

    /** Runs the watches whose panes have gone. */
    private void runClosingWatches() {
        if (mClosingWatches.isEmpty()) return;
        List<Runnable> gone = new ArrayList<>();
        for (Iterator<Map.Entry<Long, Runnable>> it = mClosingWatches.entrySet().iterator(); it.hasNext(); ) {
            Map.Entry<Long, Runnable> watch = it.next();
            if (mStack.pane(watch.getKey()) != null) continue;
            gone.add(watch.getValue());
            it.remove();
        }
        for (Runnable closed : gone) closed.run();
    }

    /**
     * Lays the live Workspaces' panes into their pages, gives each live pane its shell and
     * parks the rest, then hands the keyboard to the focused pane of the place in front.
     */
    private void render() {
        if (mDestroyed) return;
        runClosingWatches();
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
        tellOrder();
        ScrollingLayoutPolicy.Viewport viewport = viewport();
        int current = currentLevel();
        if (!mView.fullOnItsWay(current)) mFloatLands = TilingStack.NO_PANE;
        int count = mStack.workspaceCount();
        int liveCentre = liveCentre();
        // The view slides between the Workspaces with panes: the empty one waiting at the end is out of reach.
        mView.setLevelBounds(mHasHome ? 0 : 1, mStack.reachableCount(), mStack.lastOccupiedWorkspace());
        int oneNumber = mStack.workspaceOneNumber();
        TilingWorkspace one = mStack.workspace(oneNumber);
        // Live pane residency: the places that hold views are the centre's ring with its band
        // and dwell, worked out here, at a render, never per frame.
        // The Assistant beside a Workspace is Home's row: its Floats come in with a turn of that.
        mResidency.begin(android.os.SystemClock.uptimeMillis(), liveCentre, frontAssistantBy() > 0 ? 0 : liveCentre,
            new HashSet<>(mLandingLevels));
        mAwayNow.clear();
        mFoldedAway.clear();
        Set<Integer> heldLevels = mResidency.holdLevels(mHasHome ? 0 : 1, count);
        if (mView.isMoving() && !mPanning) {
            // A step's slide shows only the places it runs between: one it makes a neighbour gets
            // its views when the slide settles (onMoveSettled renders), not in the step's frame.
            Set<Integer> before = mHeldLevels;
            heldLevels = new HashSet<>(heldLevels);
            heldLevels.removeIf(level -> level != current && !before.contains(level));
        }
        mHeldLevels = heldLevels;
        Set<Integer> liveLevels = new HashSet<>();
        Map<Long, TilingDesktopView.PaneFrame> liveFrames = new HashMap<>();
        // Each page's live tiles; their frames are looked up once every page has rendered.
        Map<Integer, Set<Long>> liveOn = new HashMap<>();
        Map<TilingWorkspace, Windows.State> states = new IdentityHashMap<>();
        Windows.Metrics metrics = metrics();
        ShownLayout.Room room = shownRoom(viewport);
        List<KeyboardFold.Tab> frontFoldTabs = Collections.emptyList();
        // Where a bare window's title line stands over its pane, and whether the window in front is bare.
        TilingDesktopView.BareLine bareLine = bareLine();
        android.os.Trace.beginSection("Render.pages");
        for (int number = 1; number <= count; number++) {
            TilingWorkspace workspace = mStack.workspace(number);
            if (workspace == null) continue;
            // If the Workspace's panes changed under a running gap drag, the drag ends, keeping what it dragged.
            if (workspace == mGapWorkspace && panesChanged(workspace)) endDragOnChange();
            Windows.State state = windowsOf(workspace, metrics);
            states.put(workspace, state);
            if (!heldLevels.contains(number)) continue;
            liveLevels.add(number);
            TilingDesktopView.Page page = mView.pageAt(number);
            TilingPane fullScreen = mStack.fullScreenPane(number);
            // The Display place's pane fills it with no header: a place, not a pane (ADR 0055).
            boolean fills = workspace.isDisplayPlace() && fullScreen == null;
            // Full screen stood at the row's start: left, the row is back where it was, with no slide there.
            boolean leftFullScreen = page.picture().fullScreen() && fullScreen == null;
            // Navigation mode slid this page's strip (#433): it shows, and holds views, where it was slid.
            float slid = (mNavigating || mView.pointerPanning()) && fullScreen == null
                ? mView.panScroll(number) : Float.NaN;
            // Full screen, maximised (#425: the focused pane alone over the room, the bar still
            // shown), the keyboard's fold and the bare windows, as the landing frame's plan reads them too.
            ShownLayout.Shown shownNow = ShownLayout.of(workspace, state,
                fullScreen != null ? fullScreen.id() : TilingStack.NO_PANE, slid, metrics, room);
            float scroll = shownNow.scroll;
            // Folding (#487, keyboard up or down), the focused pane takes the room and every pane
            // is a tab, which the bar shows as capsules above it. With the switch off and the
            // keyboard up (ADR 0048 §6: laid out for the room with it down) every pane shortens to
            // end above the keyboard (real resizes, nothing covered). Worked out per render and
            // never stored, so unfolded with the keyboard down the layout stands as laid out.
            // A bare pane goes edge to edge folded, and keeps its reach shortened over the keyboard.
            ScrollingLayoutPolicy.Layout shown = shownNow.layout;
            boolean folded = shownNow.mode == ShownLayout.FOLDED;
            Drawn drawn = mDrawn.computeIfAbsent(workspace.uid(), uid -> new Drawn());
            noteTabInView(drawn, shownNow);
            if (folded) for (ScrollingLayoutPolicy.Placement p : shownNow.row.placements) {
                if (!shownNow.shows(p.paneId)) mFoldedAway.add(p.paneId);
            }
            mAwayNow.addAll(mFoldedAway);
            Set<Long> live = fullScreen != null || shownNow.mode == ShownLayout.MAXIMISED ? heldTiles(number, shown.frames())
                : heldWindows(number, shownNow.row.frames(), scroll, viewport.width);
            mView.setMotionKind(StackMotion.kindFor(mHost.reducedMotion()));
            // The panes of the window in front move to their new places as one motion (PageShown).
            // Maximised, the one pane is the window: the others leave as closed ones do, and open again.
            PageShown now = new PageShown(shownNow, state.first, fullScreen != null ? fullScreen.id() : TilingStack.NO_PANE,
                fullScreen != null && fullScreen.isFloat(), viewport);
            PageShown before = drawn.page;
            drawn.page = now;
            boolean unsized = before != null && before.unsized();
            if (number == current && Float.isNaN(slid) && !mView.isResizingGap() && !mGapLetGo
                && before != null && (!workspace.isDisplayPlace() || now.turnsFull(before))
                && now.movesFrom(before, bareFrontPage() == current)) {
                // To full screen a pane grows over the others and the bars' room, and back into its place.
                boolean full = now.turnsFull(before);
                // A split may be what ended full screen.
                boolean split = now.front.size() > 1 && !shownNow.bare.contains(shownNow.front);
                long floats = !full ? TilingStack.NO_PANE : floatBetween(now, before);
                // One that was out of sight (minimised, on another page) is there at once.
                if (floats == TilingStack.NO_PANE || fullScreen == null || mView.showsFloat(number, floats)) {
                    mView.armSplitSlide(number, splitOpened(split, before.row.keySet(), state.focused), full,
                        floats == TilingStack.NO_PANE && now.uncovers(before) ? before.row : null, floats);
                    if (fullScreen == null && mView.fullOnItsWay(number)) mFloatLands = floats;
                }
            }
            // Back from full screen a Float goes to its box as a pane of the page, and floats from there.
            boolean lands = number == current && mFloatLands != TilingStack.NO_PANE && fullScreen == null;
            if (lands) live.add(mFloatLands);
            long floating = lands ? mFloatLands
                : fullScreen != null && fullScreen.isFloat() ? fullScreen.id() : TilingStack.NO_PANE;
            TilingPane floats = mStack.pane(floating);
            // Until it lands it shows what is behind it, as a Float does: only at rest is it a tile to its glass.
            if (floating != TilingStack.NO_PANE && mView.floatOnItsWay(number)) noteFloat(floating, number);
            ScrollingLayoutPolicy.Layout frames = (lands ? withLandingFloat(shown, scroll) : shown).frames();
            boolean noPane = frames.placements.isEmpty();
            page.show(new PagePicture(shownNow, frames, fullScreen != null ? 0f : scroll,
                    fullScreen != null ? fullScreen.id() : lands && mStack.focusedPaneId() == mFloatLands ? mFloatLands
                        : state.focused,
                    floating, floats != null && floats.isPinned(), floatsBeneath(floats, workspace),
                    TilingLivePolicy.showsNewTerminal(number, oneNumber, one != null && one.isEmpty() && noPane),
                    workspace.isDisplayPlace() && noPane),
                live, number == current && !mView.isResizingGap()
                    && fullScreen == null && !leftFullScreen && !unsized && Float.isNaN(slid));
            // A swipe holds the strip under the finger: what shows follows its offset, not the rest's. Asked once the
            // page is laid out: a pane that closed under the finger, or another mode, ended it.
            float heldScroll = page.heldSwipeScroll();
            if (!Float.isNaN(heldScroll)) markAway(shown.frames(), heldScroll, viewport.width);
            if (number == current) frontFoldTabs = shownNow.tabs();
            Set<Long> bareIds = new HashSet<>(shownNow.bare);
            // A full-screen pane is bare too: its ground runs on to the screen's edges, behind the camera.
            if (fullScreen != null) bareIds.add(fullScreen.id());
            // Folded, a bare pane reaches down under the capsules too.
            page.setBare(bareIds, fullScreen != null ? 0 : mBareReachPx,
                Math.round(shownNow.bareBelow), mTopRowShowsHistory,
                fullScreen != null || bareLine == null ? null
                    // A folded pane already ends short of the capsules' column, as the line does.
                    : folded ? bareLine.over(mFoldReserve.left, mFoldReserve.right) : bareLine,
                topClears(shown, fullScreen != null, shownNow.windows, folded ? scroll : Float.NaN, bareIds,
                    bareLine));
            // The Floating chrome stands on the front window's glass, bare or split (2026-12-18):
            // the focused tile's, or with a Float focused the tile in front under it while it is held,
            // else the held tile nearest the screen.
            // Under a focused Float too: its ground and line are what the screen shows round it.
            drawn.front = fullScreen != null ? fullScreen.id() : fills ? TilingStack.NO_PANE
                : windowInFront(shownNow.front, state.front(metrics), shown, live, scroll, viewport.width);
            drawn.bare = bareIds.contains(drawn.front);
            // Every pane wears its header (a group its tabs, a single pane its one); full screen none,
            // and none with Title bar position Off.
            List<ScrollingColumns.TabStrip> headers = fullScreen != null || fills || mLook.titleBarOff()
                ? Collections.<ScrollingColumns.TabStrip>emptyList()
                // A tab group's shown pane stands under its tab strip (ADR 0048), in the row.
                : headersOf(live, ScrollingColumns.tabStrips(workspace, shownNow.maxed, headerPx()));
            // A maximised pane shows Restore.
            Set<Long> maximisedIds = new HashSet<>();
            for (ScrollingColumns.TabStrip header : headers) {
                TilingPane shownPane = mStack.pane(header.shown);
                if (shownPane != null && shownPane.isMaximised()) maximisedIds.add(header.shown);
            }
            drawn.headers = headers;
            drawn.maximised = maximisedIds;
            page.setTabStrips(headers, tabsOf(headers), maximisedIds);
            liveOn.put(number, live);
            // A full-screen pane keeps the area it had: the Workspace's mark does not change with it.
            if (fullScreen == null) {
                for (ScrollingLayoutPolicy.Placement placement : shownNow.row.placements) {
                    mStack.reportArea(placement.paneId, (long) placement.width() * (long) placement.height());
                }
            }
        }
        android.os.Trace.endSection();
        mFrontFoldTabs = frontFoldTabs;
        mFrontFoldTabsPlace = mStack.current();
        android.os.Trace.beginSection("Render.titleLine");
        Drawn inFront = current == 0 ? null : drawn(current);
        mBareFront = inFront != null && inFront.bare ? inFront.front : TilingStack.NO_PANE;
        // Behind a Float the tile's line comes and goes with it: no bar of the pane's own stands in for it.
        tellTitleLine(current, mBareFront, mView.panesSliding() && !mView.floatOnItsWay(current));
        android.os.Trace.endSection();
        mDrawnFront = current == 0 ? 0L : mStack.workspace(current).uid();
        tellTitleLineShare();
        android.os.Trace.beginSection("Render.bareGround");
        tellBareGround();
        android.os.Trace.endSection();
        android.os.Trace.beginSection("Render.splitSlides");
        mView.startSplitSlides();
        android.os.Trace.endSection();
        mWindows.clear();
        mDrawn.keySet().removeIf(uid -> mStack.numberOfUid(uid) == 0);
        // A closed pane's slot goes; a Float's stays through rendering until it tiles again.
        if (!mFloatSlots.isEmpty()) mFloatSlots.keySet().removeIf(slotId -> mStack.pane(slotId) == null);
        mWindows.putAll(states);
        tellWindowInView(false);
        // A tile this render does not hold loses its views now (its page or its slot goes).
        Set<Long> heldTiles = new HashSet<>();
        for (Set<Long> ids : liveOn.values()) heldTiles.addAll(ids);
        mPictures.beforeParking(id -> {
            TilingPane pane = mStack.pane(id);
            return pane != null && !pane.isFloat() && !heldTiles.contains(id);
        });
        android.os.Trace.beginSection("Render.keepPages");
        mView.keepPages(liveLevels);
        android.os.Trace.endSection();
        // A frame is the one on the pane's own page: a Workspace moved to another number leaves
        // its old frame on the page it came from until that page has rendered too.
        for (Map.Entry<Integer, Set<Long>> entry : liveOn.entrySet()) {
            TilingDesktopView.Page page = mView.pageAt(entry.getKey());
            for (long id : entry.getValue()) {
                TilingDesktopView.PaneFrame frame = page.mFrames.get(id);
                if (frame != null) liveFrames.put(id, frame);
            }
        }
        mNavRenderedCentre = liveCentre;
        mNavRenderedScroll = mView.panScroll(liveCentre);
        android.os.Trace.beginSection("Render.floats");
        renderFloats(liveLevels, liveFrames);
        android.os.Trace.endSection();
        android.os.Trace.beginSection("Render.residency");
        applyResidency();
        mView.landFloatGlass();
        android.os.Trace.endSection();
        android.os.Trace.beginSection("Render.screenedAway");
        tellScreenedAway();
        android.os.Trace.endSection();
        mTilesAhead.clear();
        for (Map.Entry<Integer, Set<Long>> entry : liveOn.entrySet()) {
            if (entry.getKey() != current) mTilesAhead.addAll(entry.getValue());
        }
        android.os.Trace.beginSection("Render.bindPanes");
        keepLeaving(liveFrames);
        bindPanes(liveFrames);
        android.os.Trace.endSection();
        android.os.Trace.beginSection("Render.insets");
        for (TilingDesktopView.PaneFrame frame : liveFrames.values()) frame.syncTerminalInset();
        android.os.Trace.endSection();
        android.os.Trace.beginSection("Render.sizeSoon");
        sizeShownTerminalsSoon(liveFrames.keySet());
        recordAheadSoon();
        android.os.Trace.endSection();
        android.os.Trace.beginSection("Render.focus");
        applyFocus();
        TilingPaneContent linux = mLinux.isEmpty() ? null : mHost.content(PaneKind.LINUX_APP);
        if (linux != null) linux.panesLaidOut();
        android.os.Trace.endSection();
        MarkSource markSource = mMarkSource;
        android.os.Trace.beginSection("Render.marks");
        if (markSource != null) markSource.marksMayHaveChanged();
        android.os.Trace.endSection();
        android.os.Trace.beginSection("Render.frontChanged");
        tellFrontChanged();
        android.os.Trace.endSection();
    }

    /** The Float on its way back from full screen, drawn as a pane of the page in front; {@link TilingStack#NO_PANE} for none. */
    private long mFloatLands = TilingStack.NO_PANE;

    /** The Float that goes full screen or comes back between the two; {@link TilingStack#NO_PANE} for a tile, or one that has gone. */
    private long floatBetween(@NonNull PageShown now, @NonNull PageShown before) {
        if (now.full != TilingStack.NO_PANE) return now.fullFloats ? now.full : TilingStack.NO_PANE;
        TilingPane pane = before.fullFloats ? mStack.pane(before.full) : null;
        return pane != null && pane.isFloat() && !pane.isMinimised() ? pane.id() : TilingStack.NO_PANE;
    }

    /** {@code layout} and {@link #mFloatLands} where it will float, on a strip scrolled {@code scroll}. */
    @NonNull
    private ScrollingLayoutPolicy.Layout withLandingFloat(@NonNull ScrollingLayoutPolicy.Layout layout, float scroll) {
        TilingPane pane = mStack.pane(mFloatLands);
        FloatGeometry.Room room = floatRoom();
        if (pane == null || !pane.isFloat() || pane.isMinimised() || room.width <= 0f || room.height <= 0f) return layout;
        FloatGeometry.Box box = FloatGeometry.clamp(boxOf(pane, room), room);
        float left = Math.round((room.left + box.left) * mDensity) - Math.round(mRoom.left) + scroll;
        float top = Math.round((room.top + box.top) * mDensity) - Math.round(mRoom.top);
        return layout.with(pane.id(), left, top, left + Math.round(box.width * mDensity),
            top + Math.round(box.height * mDensity));
    }

    /** The live shell panes the next {@link #mSizeShownTerminals} pass looks at. */
    @NonNull private final Set<Long> mLivePanes = new HashSet<>();

    /**
     * After the layout this render asks for, each live terminal pane on screen checks its grid
     * against its size (review of round 2). A pane laid out at a new size while the grid was held
     * (a rotation) and hidden when the hold ended lost that size, and shown again at the same
     * pixel size it gets no resize of its own: the shell kept the old columns. A render follows a
     * room change (the rotation) and a settled move (the pane shown); updateSize is a no-op when
     * the grid fits, and only marks it owed while a hold is open.
     */
    private void sizeShownTerminalsSoon(@NonNull Set<Long> live) {
        mLivePanes.clear();
        mLivePanes.addAll(live);
        // A drop's slide keeps the old sizes until it ends: the terminals size once, after it.
        mView.postWhenSettled(mSizeShownTerminals);
    }

    /** Whether panes the last render took off their page kept their views, to slide out of sight with them. */
    private boolean mLeavingKept;

    /**
     * The pane whose window is in front on a page: {@code front}, else the one in front under a Float
     * ({@link Windows.State#front}) while it is held, else the held one nearest the screen.
     */
    private long windowInFront(long front, long under, @NonNull ScrollingLayoutPolicy.Layout shown, @NonNull Set<Long> live,
                               float scroll, float width) {
        if (front != TilingStack.NO_PANE) return front;
        if (live.contains(under)) return under;
        // The windows beside the one on screen are held too: the nearest is it.
        long found = TilingStack.NO_PANE;
        float nearest = Float.MAX_VALUE;
        for (ScrollingLayoutPolicy.Placement p : shown.frames().placements) {
            float away = screensAway(p, scroll, width);
            if (!live.contains(p.paneId) || away >= nearest) continue;
            nearest = away;
            found = p.paneId;
        }
        return found;
    }

    /** The panes a maximised one pushes out show what they show until they are gone: a closed one has nothing left. */
    private void keepLeaving(@NonNull Map<Long, TilingDesktopView.PaneFrame> liveFrames) {
        // Landed, a Float floats again, or wears a tile's glass in full screen: that takes a render too.
        mLeavingKept = mFloatLands != TilingStack.NO_PANE || mView.floatLands(currentLevel());
        List<TilingDesktopView.PaneFrame> leaving = new ArrayList<>();
        mView.leavingFrames(leaving);
        for (TilingDesktopView.PaneFrame frame : leaving) {
            if (mStack.pane(frame.mPaneId) == null) continue;
            mLeavingKept |= liveFrames.putIfAbsent(frame.mPaneId, frame) == null;
        }
    }

    @NonNull private final Runnable mSizeShownTerminals = this::sizeShownTerminals;

    private void sizeShownTerminals() {
        TerminalPaneController panes = mHost.panes();
        if (mDestroyed || panes == null) return;
        // The slide is over: this render parks them, and asks for this again.
        if (mLeavingKept) {
            render();
            return;
        }
        for (long id : mLivePanes) {
            TerminalView view = panes.getViewForSession(shellOf(id));
            if (view != null && view.isShown()) view.updateSize();
        }
    }

    /**
     * {@code workspace}'s focused pane when it is maximised (#425): it alone fills the room.
     * {@link TilingStack#NO_PANE} otherwise; a maximised pane not in focus stands in its tile.
     */
    private static long maximisedOf(@NonNull TilingWorkspace workspace) {
        return ShownLayout.maximisedOf(workspace);
    }

    /** The room the pages show their panes in now, as {@link ShownLayout} reads it (render and landing plan alike). */
    @NonNull
    private ShownLayout.Room shownRoom(@NonNull ScrollingLayoutPolicy.Viewport viewport) {
        return new ShownLayout.Room(mLook.keyboardMode(), mRoom.width(), viewport.width, viewport.height,
            mRoom.height(), viewport.gap, mDensity, mLook.titleBarAtBottom(),
            mView.fullRoomWidth(), mView.fullRoomHeight(), mFoldReserve,
            // Whether or not the line stands now: it goes for a visit Home, and a shell is not resized for that.
            mLook.titleBarAtBottom() && !mLook.titleBarOff() ? mBareRoom.bottom - mRoom.bottom : 0f)
            .withSides(mSideLeftPx, mSideRightPx);
    }

    /** The capsules' room a folded Workspace keeps; the bar's form sets it ({@link KeyboardFold.Reserve}). */
    @NonNull private KeyboardFold.Reserve mFoldReserve = KeyboardFold.Reserve.NONE;

    /**
     * The bar's capsules now take {@code reserve} when a Workspace folds: its focused pane ends
     * short of them. A Workspace that does not fold keeps its whole room, so only folded panes
     * are laid out again.
     */
    public void setFoldReserve(@NonNull KeyboardFold.Reserve reserve) {
        if (reserve.equals(mFoldReserve)) return;
        mFoldReserve = reserve;
        render();
    }

    /**
     * The Floats (#421): each live Workspace's own on its page, the pinned ones over the Workspace
     * in front (and over the Workspaces while they slide away toward Home, both ways alike; none at
     * rest on Home), and the Floats of the Home page in front in Home's float layer while Home is
     * live. Without Home, Home's layer holds none of them. A Float with no box yet gets where a
     * new one opens. Each shown Float's frame joins {@code liveFrames}.
     */
    private void renderFloats(@NonNull Set<Integer> liveLevels,
                              @NonNull Map<Long, TilingDesktopView.PaneFrame> liveFrames) {
        boolean workspaceFront = isWorkspaceInFront();
        // The pinned layer leaves with the Workspaces: its Floats stay listed until the move settles.
        boolean pinnedOver = workspaceFront || mView.isMoving();
        FloatGeometry.Room room = floatRoom();
        boolean laidOut = room.width > 0f && room.height > 0f;
        long focused = mStack.focusedPaneId();
        List<Long> shown = new ArrayList<>();
        for (int level : liveLevels) {
            TilingWorkspace workspace = mStack.workspace(level);
            if (workspace == null) continue;
            List<TilingPane> own = new ArrayList<>();
            if (laidOut) for (TilingPane pane : TilingStack.stacked(workspace.floats()))
                if (!pane.isPinned() && !pane.isMinimised() && !pane.isFullScreen() && pane.id() != mFloatLands) own.add(pane);
            long pageFocus = workspaceFront && level == currentLevel() ? focused : TilingStack.NO_PANE;
            mView.pageAt(level).setFloats(floatSpecs(own, room, pageFocus, shown, level), room);
        }
        List<TilingPane> pinned = new ArrayList<>();
        if (pinnedOver && laidOut) for (TilingPane pane : TilingStack.stacked(mStack.pinnedFloats()))
            if (!pane.isMinimised() && !pane.isFullScreen() && pane.id() != mFloatLands) pinned.add(pane);
        mView.setPinnedFloats(floatSpecs(pinned, room, focused, shown, PINNED_LEVEL), room);
        ViewGroup layer = mHasHome ? mHost.homeRow().homeFloatLayer() : null;
        watchHomeLayer(layer);
        if (layer != null) {
            FloatGeometry.Room homeRoom = homeFloatRoom(layer);
            List<TilingPane> home = new ArrayList<>();
            boolean homeLive = mHeldLevels.contains(0);
            if (homeLive && homeRoom.width > 0f && homeRoom.height > 0f) {
                // While the pinned layer shows, Home's pinned Floats stand in it instead.
                for (TilingPane pane : TilingStack.stacked(mStack.homeFloats(mStack.homePage())))
                    if ((!pinnedOver || !pane.isPinned()) && !pane.isMinimised() && !pane.isFullScreen())
                        home.add(pane);
            }
            mView.setHomeFloats(layer, floatSpecs(home, homeRoom,
                workspaceFront ? TilingStack.NO_PANE : focused, shown, 0), homeRoom);
        } else {
            // Home went (Use as Terminal only), or has no layer: none of its frames stay behind.
            mView.setHomeFloats(null, Collections.<TilingDesktopView.FloatSpec>emptyList(), room);
        }
        for (long id : shown) {
            TilingDesktopView.PaneFrame frame = mView.frameOf(id);
            if (frame != null) liveFrames.put(id, frame);
        }
    }

    /**
     * How {@code panes} show in {@code room}, {@code focused} with its rim; each id joins
     * {@code shown}, and the residency notes it as a Float of {@code level} ({@link #PINNED_LEVEL}
     * for the pinned ones, shown over the place in front). A Float the rings let go (beyond the
     * adjacent ring, past the warm cap) is left out: its views go.
     */
    @NonNull
    private List<TilingDesktopView.FloatSpec> floatSpecs(@NonNull List<TilingPane> panes,
                                                         @NonNull FloatGeometry.Room room, long focused,
                                                         @NonNull List<Long> shown, int level) {
        List<TilingDesktopView.FloatSpec> specs = new ArrayList<>();
        float distance = level == PINNED_LEVEL ? 0f : mResidency.levelDistance(level);
        int margin = floatMarginPx();
        boolean landing = level != PINNED_LEVEL && mResidency.isLanding(level);
        for (TilingPane pane : panes) {
            Place place = mStack.placeOf(pane.id());
            FloatGeometry.Box own = boxOf(pane, room);
            FloatGeometry.Box box = FloatGeometry.clamp(level == PINNED_LEVEL && place != null && place.isHome()
                ? overWorkspaces(own) : own, room);
            boolean holds = mResidency.holdsPane(pane.id(), distance, landing);
            mResidency.note(pane.id(), distance, landing, GlassResidency.Surface.FLOAT,
                PaneResidency.effectAreaPx(box.width * mDensity, box.height * mDensity, margin), level, holds);
            if (!holds) continue;
            specs.add(new TilingDesktopView.FloatSpec(pane.id(), tabName(pane), box,
                pane.id() == focused, pane.isPinned(), headerTab(pane), place != null && place.isHome(),
                // Home's Floats wear their colour: it is their pill's above the Dock once minimised.
                place != null && place.isHome() ? hueColour(pane.id()) : TilingTabStrip.NO_HUE));
            shown.add(pane.id());
        }
        return specs;
    }

    /** The Floats of {@code workspace} that Float {@code pane} stands over ({@link TilingStack#stacked}); all, for a pinned one. */
    @NonNull
    private static Set<Long> floatsBeneath(@Nullable TilingPane pane, @NonNull TilingWorkspace workspace) {
        if (pane == null) return Collections.emptySet();
        Set<Long> beneath = new HashSet<>();
        for (TilingPane other : TilingStack.stacked(workspace.floats())) {
            if (other == pane && !pane.isPinned()) break;
            beneath.add(other.id());
        }
        return beneath;
    }

    /** Float {@code id} is noted as one on {@code level} while a page draws it as a pane, at its box's area. */
    private void noteFloat(long id, int level) {
        TilingPane pane = mStack.pane(id);
        FloatGeometry.Room room = floatRoom();
        if (pane == null || room.width <= 0f || room.height <= 0f) return;
        FloatGeometry.Box box = FloatGeometry.clamp(boxOf(pane, room), room);
        mResidency.note(id, mResidency.levelDistance(level), false, GlassResidency.Surface.FLOAT,
            PaneResidency.effectAreaPx(box.width * mDensity, box.height * mDensity, floatMarginPx()), level, true);
    }

    /** The level a pinned Float is noted on: none of its own, it shows over the place in front. */
    private static final int PINNED_LEVEL = PaneResidency.PINNED_LEVEL;

    // ---- live pane residency ----------------------------------------------------------------

    /** The Windows Blur in px: the margin each side of a pane's effect layer. */
    private int paneMarginPx() {
        return Math.round(Math.max(0, mLook.glassBlurDp()) * mDensity);
    }

    /** A Float's Blur in px (raised, {@link PaneLook.Source#floatGlassBlurDp}): its effect layer's margin. */
    private int floatMarginPx() {
        return Math.round(Math.max(0, mLook.floatGlassBlurDp()) * mDensity);
    }

    /**
     * The panes of the windows at {@code level} that hold views, the row scrolled to {@code scroll}:
     * each pane's distance is the larger of its place's and its own off the screen, asked of the
     * rings with their band and dwell; every pane is noted, held or not.
     */
    @NonNull
    private Set<Long> heldWindows(int level, @NonNull ScrollingLayoutPolicy.Layout layout, float scroll, float width) {
        Set<Long> held = new HashSet<>();
        float levelDistance = mResidency.levelDistance(level);
        boolean landingLevel = mResidency.isLanding(level);
        int margin = paneMarginPx();
        for (ScrollingLayoutPolicy.Placement placement : layout.placements) {
            float across = screensAway(placement, scroll, width);
            float distance = Math.max(levelDistance, across);
            if (across > 0f) mAwayNow.add(placement.paneId);
            boolean landing = landingLevel && across <= GlassResidency.ENTER_SCREENS;
            boolean holds = mResidency.holdsPane(placement.paneId, distance, landing);
            if (holds) held.add(placement.paneId);
            mResidency.note(placement.paneId, distance, landing, GlassResidency.Surface.TILE,
                PaneResidency.effectAreaPx(placement.width(), placement.height(), margin), level, holds);
        }
        return held;
    }

    /**
     * The tiles of the place at {@code level} laid out by {@code layout}, all on its screen (a
     * Dwindle place, a full-screen or maximised pane), that hold views: as far as the place is,
     * asked of the rings like every pane, so the warm cap bounds them too. Every tile is noted.
     */
    @NonNull
    private Set<Long> heldTiles(int level, @NonNull ScrollingLayoutPolicy.Layout layout) {
        Set<Long> held = new HashSet<>();
        float distance = mResidency.levelDistance(level);
        boolean landing = mResidency.isLanding(level);
        int margin = paneMarginPx();
        for (ScrollingLayoutPolicy.Placement placement : layout.placements) {
            boolean holds = mResidency.holdsPane(placement.paneId, distance, landing);
            if (holds) held.add(placement.paneId);
            mResidency.note(placement.paneId, distance, landing, GlassResidency.Surface.TILE,
                PaneResidency.effectAreaPx(placement.width(), placement.height(), margin), level, holds);
        }
        return held;
    }

    /** Panes whose column stands wholly off the screen at this render (filled by {@link #heldWindows}). */
    @NonNull private final Set<Long> mAwayNow = new HashSet<>();
    /** The panes folded into capsules at the last render, on every page held: behind the one in front, seen nowhere. */
    @NonNull private final Set<Long> mFoldedAway = new HashSet<>();
    /** The windows whose panes were told their column is off screen, until a render says otherwise. */
    @NonNull private final Set<Long> mAwayTold = new HashSet<>();

    /**
     * A shell pane whose column is wholly off the screen cannot be seen, though its view stays
     * attached and VISIBLE in the wide row: its program is told so (TerminalView#setPaneHiddenBy).
     * Decided at a render, never per frame; the view compares before it reports, so asking again
     * costs nothing and a view built after its pane went away still hears it.
     */
    private void tellScreenedAway() {
        TerminalPaneController panes = mHost.panes();
        if (panes == null) return;
        for (Iterator<Long> it = mAwayTold.iterator(); it.hasNext(); ) {
            long id = it.next();
            if (mAwayNow.contains(id)) continue;
            it.remove();
            TerminalView view = panes.getViewForSession(shellOf(id));
            if (view != null) view.setPaneHiddenBy(TerminalView.HIDDEN_BY_TRMX_COLUMN, false);
        }
        for (long id : mAwayNow) {
            mAwayTold.add(id);
            TerminalView view = panes.getViewForSession(shellOf(id));
            if (view != null) view.setPaneHiddenBy(TerminalView.HIDDEN_BY_TRMX_COLUMN, true);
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
     * The render's end. At rest: the rings move, every pane's glass gets its route and area, and
     * the glass service takes them as one policy event (only when something moved); a dwell
     * running out books a rest render, and a pane the warm cap let go books one now. While a
     * gesture runs nothing is decided: panes the render built anew register on a provisional
     * route, no grant moves, and the move's settle renders at rest (review P2-3).
     */
    private void applyResidency() {
        com.termux.app.glass.GlassService glass = com.termux.app.glass.GlassService.of(mView);
        if (inGesture()) {
            if (glass != null) glass.setRoutes(GLASS_OWNER, mResidency.provisional(mRestRoutes));
            return;
        }
        android.util.DisplayMetrics screen = mView.getResources().getDisplayMetrics();
        PaneResidency.Commit commit = mResidency.commit(screen.widthPixels, screen.heightPixels);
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

    /** {@code pane}'s box; one where a new Float opens among its place's Floats when it has none yet. */
    @NonNull
    private FloatGeometry.Box boxOf(@NonNull TilingPane pane, @NonNull FloatGeometry.Room room) {
        FloatGeometry.Box box = pane.floatBox();
        if (box != null) return box;
        Place place = mStack.placeOf(pane.id());
        List<TilingPane> neighbours = place == null ? Collections.<TilingPane>emptyList()
            : place.isHome() ? mStack.homeFloats(place.homePage())
            : mStack.workspace(place.workspaceNumber()).floats();
        List<FloatGeometry.Box> others = new ArrayList<>();
        for (TilingPane other : neighbours) {
            if (other != pane && other.floatBox() != null) others.add(FloatGeometry.clamp(other.floatBox(), room));
        }
        Float under = mOpensUnder.remove(pane.id());
        box = under == null ? FloatGeometry.newFloat(room, others) : FloatGeometry.under(room, under);
        mStack.setFloatBox(pane.id(), box);
        scheduleSave();
        return box;
    }

    /**
     * What Float {@code paneId} keeps after the hand left it at {@code to}: what the hand did not change
     * stays as it was before the room of now, short over a keyboard say, had it fit ({@link FloatGeometry#kept}).
     */
    @NonNull
    private FloatGeometry.Box keptBox(long paneId, @NonNull FloatGeometry.Box to) {
        TilingPane pane = mStack.pane(paneId);
        Place place = mStack.placeOf(paneId);
        FloatGeometry.Box own = pane == null ? null : pane.floatBox();
        if (own == null || place == null) return to;
        ViewGroup layer = place.isHome() && !isWorkspaceInFront() ? mHost.homeRow().homeFloatLayer() : null;
        FloatGeometry.Room room = layer == null ? floatRoom() : homeFloatRoom(layer);
        if (room.width <= 0f || room.height <= 0f) return to;
        return FloatGeometry.kept(own, FloatGeometry.clamp(own, room), to);
    }

    /**
     * Where Home's box {@code box} is in the Workspaces' room: at the same place on the screen. Home's room
     * begins higher than theirs, which leave the top bar its band, and may begin further in beside a Dock at the side.
     */
    @NonNull
    private FloatGeometry.Box overWorkspaces(@NonNull FloatGeometry.Box box) {
        ViewGroup layer = mHasHome ? mHost.homeRow().homeFloatLayer() : null;
        if (layer == null || layer.getWidth() <= 0 || mRoom.isEmpty()) return box;
        FloatGeometry.Room home = homeFloatRoom(layer);
        FloatGeometry.Room theirs = floatRoom();
        return FloatGeometry.shifted(box,
            home.left - theirs.left + (laidOutLeft(layer) - laidOutLeft(mView)) / mDensity,
            home.top - theirs.top + (laidOutTop(layer) - laidOutTop(mView)) / mDensity);
    }

    /** Where the Dock on Home's keyboard stands, px down the window; NaN with no keyboard up. */
    private float mHomeFloorPx = Float.NaN;
    /** Whether that is its rest, and not a frame of its way. */
    private boolean mHomeFloorRests = true;
    @NonNull private final Runnable mHomeFloorRender = this::render;

    /**
     * The Dock on Home's keyboard is drawn from {@code topInWindowPx} down (NaN: no keyboard is up), on its
     * way or at rest. Home's Floats stand over it: on the way each is drawn as far up as it needs, and at rest
     * their room ends there, so one too tall for it is shorter until the keyboard is gone.
     */
    public void setHomeFloor(float topInWindowPx, boolean rests) {
        if (mDestroyed) return;
        if (Float.compare(topInWindowPx, mHomeFloorPx) == 0 && rests == mHomeFloorRests) return;
        boolean roomChanged = Float.compare(homeFloorAtRest(), rests ? topInWindowPx : Float.NaN) != 0;
        mHomeFloorPx = topInWindowPx;
        mHomeFloorRests = rests;
        mView.setHomeFloor(topInWindowPx);
        if (!roomChanged || !homeFloatsShown()) return;
        // Told from a layout pass or a frame's draw: the Floats are laid out after it, drawn in place meanwhile.
        mView.removeCallbacks(mHomeFloorRender);
        AtOnce.post(mView, mHomeFloorRender);
    }

    private float homeFloorAtRest() {
        return mHomeFloorRests ? mHomeFloorPx : Float.NaN;
    }

    /**
     * The room a Workspace's Floats stand in, in dp in the view: the panes' room, and clear of
     * a cutout at either side.
     */
    @NonNull
    private FloatGeometry.Room floatRoom() {
        int width = mView.getWidth();
        int height = mView.getHeight();
        if (width <= 0 || height <= 0 || mRoom.isEmpty()) return FloatGeometry.Room.of(0f, 0f, 0f, 0f, 0f, 0f);
        float clearLeft = mRoom.left;
        float clearRight = width - mRoom.right;
        // A Float keeps its whole frame under the camera, wherever it stands.
        float clearTop = mRoom.top;
        WindowInsetsCompat insets = ViewCompat.getRootWindowInsets(mView);
        if (insets != null) {
            androidx.core.graphics.Insets cutout = insets.getInsets(WindowInsetsCompat.Type.displayCutout());
            int[] at = new int[2];
            mView.getLocationOnScreen(at);
            int screenWidth = mView.getRootView().getWidth();
            if (mFullScreenTop && mCameraBoxPx != null) clearTop = Math.max(clearTop, mCameraBoxPx[3] - at[1]);
            clearLeft = Math.max(clearLeft, cutout.left - at[0]);
            clearRight = Math.max(clearRight, cutout.right - Math.max(0, screenWidth - (at[0] + width)));
        }
        float d = mDensity;
        return FloatGeometry.Room.of(width / d, height / d, clearLeft / d, clearTop / d, clearRight / d,
            (height - mRoom.bottom) / d);
    }

    /**
     * The room Home's Floats stand in, in dp in their layer {@code layer}: the layer less the air round
     * it, and under the camera in Full screen ({@link #floatRoom}). Home lays it out clear of Android's bars
     * and Home's own Dock, and no keyboard moves it; with one up the room ends above the Dock on it
     * ({@link #setHomeFloor}), but keeps the least a Float needs. The Workspaces' room is not Home's: they keep the one they had, over a keyboard too, while Home
     * is in front ({@code ControlBarLayout#workspacesHeld}).
     */
    @NonNull
    private FloatGeometry.Room homeFloatRoom(@NonNull ViewGroup layer) {
        float air = TilingDesktopView.EDGE_DP;
        float top = air;
        if (mFullScreenTop && mCameraBoxPx != null) top = Math.max(air, (mCameraBoxPx[3] - laidOutTop(layer)) / mDensity);
        float height = layer.getHeight() / mDensity;
        float foot = air;
        float floor = homeFloorAtRest();
        if (!Float.isNaN(floor)) {
            foot = Math.max(air, Math.min(height - (floor - laidOutTop(layer)) / mDensity + air,
                height - top - FloatGeometry.MIN_HEIGHT_DP));
        }
        return FloatGeometry.Room.of(layer.getWidth() / mDensity, height, air, top, air, foot);
    }

    /** Where {@code view} is laid out down the window: not where a swipe, or another page in front, has slid it. */
    static int laidOutTop(@NonNull View view) {
        int top = view.getTop();
        for (android.view.ViewParent up = view.getParent(); up instanceof View; up = up.getParent())
            top += ((View) up).getTop();
        return top;
    }

    /** {@link #laidOutTop}, across the window. */
    private static int laidOutLeft(@NonNull View view) {
        int left = view.getLeft();
        for (android.view.ViewParent up = view.getParent(); up instanceof View; up = up.getParent())
            left += ((View) up).getLeft();
        return left;
    }

    /** Home's float layer, watched for its size; null for none. */
    @Nullable private ViewGroup mHomeLayer;
    @NonNull private final View.OnLayoutChangeListener mHomeLayerSized = this::onHomeLayerLaidOut;

    private void onHomeLayerLaidOut(View layer, int left, int top, int right, int bottom,
                                    int oldLeft, int oldTop, int oldRight, int oldBottom) {
        // The pass that sized it is still running: its Floats are placed after it.
        if (right - left != oldRight - oldLeft || bottom - top != oldBottom - oldTop) AtOnce.post(mView, this::render);
    }

    /** Home's layer is sized apart from the Workspaces' view: its Floats follow it. */
    private void watchHomeLayer(@Nullable ViewGroup layer) {
        if (layer == mHomeLayer) return;
        if (mHomeLayer != null) mHomeLayer.removeOnLayoutChangeListener(mHomeLayerSized);
        mHomeLayer = layer;
        if (layer != null) layer.addOnLayoutChangeListener(mHomeLayerSized);
    }

    /** The header's height, in px: a tab group's strip and every single pane's header. */
    private float headerPx() {
        return mView.titleBarPx();
    }

    /** The headers of a page: its tab groups' {@code strips}, and one tab for each other pane in {@code live}. */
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
        for (int level = 1; level <= mStack.workspaceCount(); level++) {
            Drawn drawn = drawn(level);
            if (drawn == null || drawn.headers.isEmpty() || !mView.hasPage(level)) continue;
            mView.pageAt(level).setTabStrips(drawn.headers, tabsOf(drawn.headers), drawn.maximised);
        }
        // An open Float's bar and description are not a tile's header: they say the new name too.
        mView.forEachFloat((id, frame) -> {
            TilingPane pane = mStack.pane(id);
            if (pane != null) frame.relabel(tabName(pane), headerTab(pane));
        });
    }

    /** Each tab of {@code strips} as its header shows it: icon, label and full folder. */
    @NonNull
    private Map<Long, TilingTabStrip.Tab> tabsOf(@NonNull List<ScrollingColumns.TabStrip> strips) {
        if (strips.isEmpty()) return Collections.emptyMap();
        Map<Long, TilingTabStrip.Tab> tabs = new HashMap<>();
        for (ScrollingColumns.TabStrip strip : strips) {
            for (long id : strip.panes) {
                TilingPane pane = mStack.pane(id);
                if (pane != null) tabs.put(id, headerTab(pane));
            }
        }
        return tabs;
    }

    /** The folded panes' tabs (#487) of the Workspace in front, as the last render left them. */
    @NonNull private List<KeyboardFold.Tab> mFrontFoldTabs = Collections.emptyList();
    /** The place {@link #mFrontFoldTabs} were worked out for: tabs of another place are not the front's. */
    @Nullable private Place mFrontFoldTabsPlace;

    /**
     * Every pane's tab (#487) of the Workspace in front while Fold panes into tabs folds it, in
     * the Workspace's order, the focused pane's marked; empty otherwise. The control bar shows
     * them as capsules above it.
     */
    @NonNull
    public List<KeyboardFold.Tab> frontFoldTabs() {
        if (mDestroyed || !isWorkspaceInFront() || !mStack.current().equals(mFrontFoldTabsPlace)) {
            return Collections.<KeyboardFold.Tab>emptyList();
        }
        return mFrontFoldTabs;
    }

    /** Pane {@code paneId}'s name on its folded tab, as its header tab says it; null for none. */
    @Nullable
    public String foldTabName(long paneId) {
        TilingPane pane = mStack.pane(paneId);
        return pane == null ? null : headerTab(pane).name;
    }

    /**
     * Diag (auto-tabbing on pong): names both panes as their tabs read, the shells' raw titles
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
        TilingPane pane = mStack.pane(id);
        line.append(id);
        if (pane == null) return;
        line.append(" '").append(headerTab(pane).name).append('\'');
        TerminalSession shell = pane.kind() == PaneKind.SHELL ? shellOf(id) : null;
        if (shell != null) line.append(" title='").append(shell.getTitle()).append('\'');
    }

    /**
     * Pane {@code pane}'s tab: a terminal says its program's title while one runs, else its
     * folder ({@link TabLabels}); a pane the user named, and every other kind, says its name.
     */
    @NonNull
    private TilingTabStrip.Tab headerTab(@NonNull TilingPane pane) {
        String own = pane.name();
        if (pane.kind() != PaneKind.SHELL || (own != null && !own.trim().isEmpty())) {
            return new TilingTabStrip.Tab(pane.id(), pane.kind(), tabName(pane), null, tabIcon(pane));
        }
        TerminalSession shell = shellOf(pane.id());
        String cwd = shell != null ? shell.getCwd() : pane.workingDirectory();
        // Not started yet it opens with the name it will have, and ended it keeps the one it had.
        if (shell != null && cwd != null) mShellFolders.put(pane.id(), cwd);
        else if (shell != null) cwd = shell.getPid() == 0 ? shell.getStartDirectory() : mShellFolders.get(pane.id());
        String label = TabLabels.label(runsProgram(shell), shell == null ? null : shell.getTitle(),
            TabLabels.folder(cwd, com.termux.shared.termux.TermuxConstants.TERMUX_HOME_DIR_PATH),
            mView.getContext().getString(R.string.control_bar_kind_terminal));
        return new TilingTabStrip.Tab(pane.id(), pane.kind(), label, cwd, null);
    }

    /** Pane {@code paneId}'s own icon, as its tab wears it: a Linux app's, else null for its kind's glyph. */
    @Nullable
    public android.graphics.Bitmap paneIcon(long paneId) {
        TilingPane pane = mDestroyed ? null : mStack.pane(paneId);
        return pane == null ? null : tabIcon(pane);
    }

    /**
     * The name {@code pane} goes by on its window's mark in the Dock: a Linux app's own name (the
     * pane's, else its window's app's), so a window of the app alone reads "1:app"; any other
     * pane's own name.
     */
    @Nullable
    public String markName(@NonNull TilingPane pane) {
        String own = pane.name();
        if (pane.kind() != PaneKind.LINUX_APP || (own != null && !own.trim().isEmpty())) return own;
        TilingPaneContent content = mHost.content(pane.kind());
        return content == null ? null : content.appName(pane.id(), contentIdOf(pane));
    }

    /** A tab's own icon: a Linux app's (#419's icon lookup), else none and its kind's shows. */
    @Nullable
    private android.graphics.Bitmap tabIcon(@NonNull TilingPane pane) {
        if (pane.kind() == PaneKind.SHELL) return null;
        TilingPaneContent content = mHost.content(pane.kind());
        return content == null ? null : content.icon(pane.id(), contentIdOf(pane));
    }


    /** The windows of the Workspace in front as its miniatures draw them (ADR 0048); empty on Home. */
    @NonNull
    public List<Windows.Shape> frontWindows() {
        TilingWorkspace workspace = isWorkspaceInFront() ? mStack.workspace(currentLevel()) : null;
        Windows.State state = workspace == null ? null : mWindows.get(workspace);
        return state == null ? Collections.<Windows.Shape>emptyList() : Windows.shapes(state, metrics());
    }

    /** The windows of Workspace {@code number}, in front or not, as {@link #frontWindows} has them; empty for none. */
    @NonNull
    public List<Windows.Shape> windowsIn(int number) {
        TilingWorkspace workspace = mStack.workspace(number);
        if (workspace == null || workspace.isEmpty()) return Collections.emptyList();
        Windows.Metrics metrics = metrics(workspace);
        return Windows.shapes(windowsOf(workspace, metrics), metrics);
    }

    /** The panes that share tile {@code id}'s tabs, in order, itself among them; it alone when it has none. */
    @NonNull
    public List<Long> tabsOf(long id) {
        Place at = mStack.placeOf(id);
        TilingWorkspace workspace = at == null || at.isHome() ? null : mStack.workspace(at.workspaceNumber());
        return workspace == null ? Collections.singletonList(id) : tabOrderOf(workspace, id);
    }

    /** How many columns and rows of text a window has room for, frames and title lines counted as text. */
    @NonNull
    public int[] windowCells() {
        Windows.Metrics metrics = metrics();
        float[] cell = cellSize();
        return new int[] {(int) (metrics.windowWidth() / cell[0]), (int) (metrics.height / cell[1])};
    }

    /** Who Workspace {@code number} is ({@link TilingWorkspace#uid()}); 0 for none. */
    public long uidOf(int number) {
        TilingWorkspace workspace = mStack.workspace(number);
        return workspace == null ? 0L : workspace.uid();
    }

    /** Asks the person for a pane's name ({@link #setNameAsker}). */
    public interface NameAsker {
        /**
         * {@code current} filled in; {@code named} takes what they chose (empty to go back to the
         * pane's own title). The system keyboard serves it: the asker takes the system-IME Hold first.
         */
        void ask(@Nullable String current, @NonNull java.util.function.Consumer<String> named);
    }

    @Nullable private NameAsker mNameAsker;
    @Nullable private java.util.function.BooleanSupplier mKeyboardUp;

    /** Who asks for a pane's name when the pane menu's Rename is chosen; null for no one. */
    public void setNameAsker(@Nullable NameAsker asker) {
        mNameAsker = asker;
    }

    /**
     * Whether a keyboard (the launcher's or the phone's) is up over the Workspaces: while it is, the
     * panes stay laid out for the room with it down and the focused one takes what it leaves.
     */
    public void setKeyboardUp(@Nullable java.util.function.BooleanSupplier up) {
        mKeyboardUp = up;
    }

    /**
     * The launcher keyboard begins to move ({@code controlbar/KeyboardMove}), {@code travelPx} tall.
     * The view takes the room the keyboard lands on, or gives back, in the pass this move asks for,
     * and the panes are arranged for it now, so the first frame already has them on their way: for
     * {@code roomChangePx} more than now, which the Dock counts from its rows and its look as they are;
     * told 0, for that room as it was the last time. They are shown on that way with the
     * keyboard ({@link #keyboardMoveFrame}), each terminal resized once. Panes that fold into tabs fold at once.
     */
    public void beginKeyboardMove(boolean opening, int travelPx, int roomChangePx) {
        // The move before went back, and the view has not had its room since: the panes start from what it has.
        if (mRoomBack) onRoomChanged();
        mKeyboardMoveTravelPx = Math.max(0, travelPx);
        mKeyboardMoveOpening = opening;
        if (!mDestroyed && !mNavigating && !mView.isResizingGap()
            && mLook.keyboardMode() == KeyboardFold.Mode.SHORTEN) {
            TerminalPaneController panes = mHost.panes();
            if (panes != null) panes.holdGridForRide();
            mView.armKeyboardRide(currentLevel());
        }
        if (mDestroyed || mView.getHeight() <= 0) return;
        if (roomChangePx != 0 && mRoomAheadPx == 0) rememberRooms(opening, roomChangePx);
        float width = opening ? mKeyboardUpRoomWidth : mKeyboardDownRoomWidth;
        float bottom = opening ? keyboardUpRoomBottom() : keyboardDownRoomBottom();
        int ahead = width == mRoom.width() ? Math.round(bottom - mRoom.bottom) : roomChangePx;
        mKeyboardMoveRoomPx = ahead != 0 ? Math.abs(ahead) : mKeyboardMoveTravelPx;
        mKeyboardMoveKnowsDown = opening ? ahead < 0 : ahead > 0;
        mKeyboardMoveLandscape = screenLandscape();
        mKeyboardMoveDownBottom = opening ? mRoom.bottom : mRoom.bottom + ahead;
        // Until the view has that room, a pass or more from now, or the move ends without it.
        if (opening ? ahead < 0 : ahead > 0) renderForRoomAhead(ahead);
    }

    /** The room now and {@code changePx} more are the two of the move: one remembered may be of a Dock since changed. */
    private void rememberRooms(boolean opening, int changePx) {
        mKeyboardDownRoomHeight = mRoom.height() + (opening ? 0 : changePx);
        mKeyboardUpRoomBottom = mRoom.bottom + (opening ? changePx : 0);
        mKeyboardDownRoomWidth = mKeyboardUpRoomWidth = mRoom.width();
        mKeyboardDownSearchGrowthPx = mKeyboardUpSearchGrowthPx = mSearchGrowthPx;
        mKeyboardDownDockTakesPx = mDockTakes == null ? 0 : mDockTakes.px(!opening);
    }

    /** Whether the running move opens the keyboard. */
    private boolean mKeyboardMoveOpening;

    /** How far the room's bottom goes in the running move, px, as it was counted before the move. */
    private float mKeyboardMoveRoomPx;

    /**
     * The room's bottom with the keyboard down as it was counted before the running move, whether it was
     * known, and which way the screen stood. It holds for the whole move, over a room that turns wider or
     * narrower on the way: a Dock at the side may lose a column to the keyboard. Read while no keyboard-down
     * room of the width there is now has been seen.
     */
    private float mKeyboardMoveDownBottom;
    private boolean mKeyboardMoveKnowsDown;
    private boolean mKeyboardMoveLandscape;

    /** The keyboard's height the running move travels over, px; 0 at rest. */
    private int mKeyboardMoveTravelPx;

    /**
     * One frame of the keyboard's move, the keyboard {@code riseLeftPx} below its up rest
     * ({@code KeyboardMove#keyboardOffsetPx}): the panes' visible bottom follows the Dock's top.
     */
    public void keyboardMoveFrame(float riseLeftPx) {
        if (mDestroyed) return;
        // Every pane's visible bottom, strips and slivers included, ends on the Dock's top, on every
        // page, sliding or not: the pages' floor (SlideFloor), a clip in the view's coordinates,
        // drawn, never a layout. It goes from the one room's bottom to the other's as the Dock does
        // (KeyboardMove#roomBottomPx), and the panes with it, with the air under them a bare window's
        // ground fills.
        // With no keyboard-down room for this width (started with the keyboard up, a width change
        // while typing or on the way) it goes by what the Dock said as the move began; the view, not laid out for
        // the taller room yet, else ended short of the Dock over bare wallpaper. Not told either, the
        // Dock's top is not known: the floor stays at the view's bottom, which never cuts a pane.
        boolean seenDown = mKeyboardDownRoomWidth == mRoom.width();
        boolean knowsDown = seenDown || mKeyboardMoveKnowsDown && mKeyboardMoveLandscape == screenLandscape();
        float down = seenDown ? keyboardDownRoomBottom() : mKeyboardMoveDownBottom;
        float roomTravel = mKeyboardMoveRoomPx;
        if (seenDown && mKeyboardUpRoomWidth == mRoom.width() && keyboardUpRoomBottom() < down) {
            roomTravel = down - keyboardUpRoomBottom();
        }
        mView.setKeyboardMoveTop(!knowsDown || mKeyboardMoveTravelPx <= 0 ? Float.NaN
            : com.termux.app.controlbar.KeyboardMove.roomBottomPx(down, roomTravel, riseLeftPx,
                mKeyboardMoveTravelPx) + edgePx());
        mView.rideKeyboard(com.termux.app.controlbar.KeyboardMove.panesShare(mKeyboardMoveOpening,
            riseLeftPx, roomTravel, mKeyboardMoveTravelPx));
    }

    /** The Dock covers its whole width from {@code coverPx} of the Workspaces' view on this frame ({@link SlideFloor#reachPx}). */
    public void setDockCover(float coverPx) {
        if (!mDestroyed) mView.setDockCover(coverPx);
    }

    /** {@link #setDockCover}'s last word; NaN before the first. */
    public float dockCoverPx() {
        return mView.dockCoverPx();
    }

    /**
     * The keyboard's move landed, up ({@code open}) or down: the room the panes read is the room
     * the view has again.
     */
    public void endKeyboardMove(boolean open) {
        if (mDestroyed) return;
        // The floor goes back to the rest's: the view's bottom with the keyboard up, none with it down.
        mView.setKeyboardMoveTop(Float.NaN);
        mView.setKeyboardTakesRoom(keyboardTakesRoom());
        mKeyboardMoveTravelPx = 0;
        mView.endKeyboardRide(open == mKeyboardMoveOpening);
        boolean known = (open ? mKeyboardUpRoomWidth : mKeyboardDownRoomWidth) == mRoom.width();
        boolean back = known && open != mKeyboardMoveOpening;
        // Before the shells may hear of a new size, so they hear of one.
        boolean laid = back && renderForRoomBack(open);
        TerminalPaneController panes = mHost.panes();
        if (panes != null) panes.releaseGridForRide();
        // The first keyboard put away after a start with it up: the room it leaves is learnt here.
        boolean ahead = mRoomAheadPx != 0;
        // And so is the room of a move that turned back before the view had the other one: no size of its tells of it.
        if (!known || ahead && !back || laid && !ahead) AtOnce.post(mView, this::onRoomChanged);
        else if (ahead) {
            // The view has that room a pass or two from now, and says so (onRoomChanging).
            mRoomBack = true;
            mView.removeCallbacks(mRoomBackLate);
            mView.postDelayed(mRoomBackLate, ROOM_BACK_LATE_MS);
        }
    }

    /** A view that never had the room the panes were laid out for ({@link #renderForRoomBack}): they take the one it has. */
    private static final long ROOM_BACK_LATE_MS = 1000L;
    private final Runnable mRoomBackLate = this::roomBackLate;
    private boolean mRoomBack;

    private void roomBackLate() {
        if (!mDestroyed && mRoomBack) onRoomChanged();
    }

    /**
     * The keyboard went back where it came from: the panes are laid out for the room of there now, and the view
     * has it a pass or two from now, once the Dock stands at its rest. Told by the view's new size they came a
     * frame after it: at the height of the room they left, with the bare wallpaper between them and the Dock.
     * Whether they were not laid out for it yet.
     */
    private boolean renderForRoomBack(boolean open) {
        int more = Math.round((open ? keyboardUpRoomBottom() : keyboardDownRoomBottom()) - mRoom.bottom);
        // The view may not have had the room of the way there yet: that one is taken off again.
        if (more == 0) return false;
        renderForRoomAhead(mRoomAheadPx + more);
        return true;
    }

    /** The pane menu's Rename: asks for {@code paneId}'s name and gives it; an empty one takes its own title back. */
    public void renamePaneAsked(long paneId) {
        TilingPane pane = mStack.pane(paneId);
        if (mDestroyed || pane == null) return;
        NameAsker asker = mNameAsker;
        if (asker == null) return;
        asker.ask(pane.name(), name -> {
            if (mDestroyed || mStack.pane(paneId) == null) return;
            String trimmed = name == null ? "" : name.trim();
            if (mStack.renamePane(paneId, trimmed.isEmpty() ? null : trimmed)) {
                scheduleSave();
                refreshHeaders();
                tellFrontChanged();
            }
        });
    }

    /** A tab's short name: the pane's own, its shell's title, else its kind's. */
    @NonNull
    private String tabName(@NonNull TilingPane pane) {
        String name = pane.name();
        if (name == null || name.isEmpty()) {
            TerminalSession shell = pane.kind() == PaneKind.SHELL ? shellOf(pane.id()) : null;
            name = shell == null ? null : shell.getTitle();
        }
        if (name != null && !name.trim().isEmpty()) return name.trim();
        switch (pane.kind()) {
            case LINUX_APP: return mView.getContext().getString(R.string.control_bar_kind_linux_app);
            case DISPLAY: return mView.getContext().getString(R.string.control_bar_kind_display);
            case ASSISTANT: return mView.getContext().getString(R.string.control_bar_kind_assistant);
            case SHELL:
            default: return mView.getContext().getString(R.string.control_bar_kind_terminal);
        }
    }

    /**
     * Each live pane's content drawn in its frame (a shell started or reattached first); every
     * other pane of this desktop parked: its view goes, what it shows keeps running.
     */
    private void bindPanes(@NonNull Map<Long, TilingDesktopView.PaneFrame> liveFrames) {
        for (TilingPane pane : allPanes()) {
            if (pane.kind() != PaneKind.SHELL) bindContent(pane, liveFrames.get(pane.id()));
        }
        bindShells(liveFrames);
    }

    /** A pane of another kind: its content in {@code frame}, or parked when it has none. */
    private void bindContent(@NonNull TilingPane pane, @Nullable TilingDesktopView.PaneFrame frame) {
        long id = pane.id();
        if (frame == null) {
            if (mAttached.contains(id)) letContentGo(pane);
            return;
        }
        TilingPaneContent content = mHost.content(pane.kind());
        long contentId = contentIdOf(pane);
        // A Linux window still waiting for its app shows its empty frame until the replay ends.
        if (content == null || pane.kind() == PaneKind.LINUX_APP && contentId == LinuxWindowReturn.NO_LINUX_ID) return;
        if (content.attach(id, contentId, frame)) {
            mAttached.add(id);
            if (pane.kind() == PaneKind.LINUX_APP) {
                frame.setLinuxOpacity(mLook.linuxOpacity(mLook.appIdOf(contentId)));
                frame.startLinuxEdgeRows(mLinuxEdges.get(contentId));
            } else frame.setCardGround(pane.kind() == PaneKind.DISPLAY);
        } else if (mAttached.contains(id)) letContentGo(pane);
    }

    /** Pane {@code pane}'s content leaves its frame, and the keyboard with it. */
    private void letContentGo(@NonNull TilingPane pane) {
        long id = pane.id();
        boolean attached = mAttached.remove(id);
        TilingPaneContent content = mHost.content(pane.kind());
        if (content == null) return;
        long contentId = contentIdOf(pane);
        if (mContentFocus == id) {
            mContentFocus = TilingStack.NO_PANE;
            content.focus(id, contentId, false);
        }
        if (attached) content.park(id, contentId);
    }

    /**
     * The host's id of the Linux window focused on the desktop now, the one the launcher's keyboard and a hardware
     * keyboard type into; 0 while none is. Moved before the host hears of the focus, so the typing claim it settles
     * reads the new owner.
     */
    public long focusedLinuxWindow() {
        TilingPane pane = mContentFocus == TilingStack.NO_PANE ? null : mStack.pane(mContentFocus);
        return pane != null && pane.kind() == PaneKind.LINUX_APP ? contentIdOf(pane) : 0L;
    }

    /** What pane {@code pane} shows within its kind ({@link TilingPaneContent}). */
    private long contentIdOf(@NonNull TilingPane pane) {
        if (pane.kind() != PaneKind.LINUX_APP) return 0L;
        Long linuxId = mLinux.get(pane.id());
        return linuxId == null ? LinuxWindowReturn.NO_LINUX_ID : linuxId;
    }

    /**
     * Each live pane's shell drawn in its frame, starting or reattaching it first; every other
     * shell pane parked: its view goes, its shell keeps running.
     */
    private void bindShells(@NonNull Map<Long, TilingDesktopView.PaneFrame> liveFrames) {
        TerminalPaneController panes = mHost.panes();
        if (panes == null) return;
        boolean changed = false;
        mOpensOwed = false;
        // The focused pane first: with room for one more shell, it is the pane's just opened.
        List<TilingPane> all = new ArrayList<>(allPanes());
        TilingPane focused = mStack.pane(mStack.focusedPaneId());
        if (focused != null && all.remove(focused)) all.add(0, focused);
        for (TilingPane pane : all) {
            if (pane.kind() != PaneKind.SHELL) continue;
            long id = pane.id();
            HostedOwner owner = HostedOwner.workspacePane(id);
            TerminalPaneController.Window hosted = panes.hostedFloatFor(owner);
            TilingDesktopView.PaneFrame frame = liveFrames.get(id);
            if (frame == null) {
                mToSwitchOn.remove(id);
                if (hosted != null) {
                    rememberShell(pane);
                    panes.removeWindow(hosted);
                }
                continue;
            }
            if (hosted == null) {
                if (opensLater(id)) continue;
                TerminalSession shell = shellOf(id);
                if (shell == null) {
                    // A new window, or one whose shell is gone: a shell in its directory once
                    // the start has settled (before then the bootstrap may not be in place).
                    FailsafeShells failsafe = mFailsafePanes.get(id);
                    if (!(failsafe != null ? failsafe.ready() : mHost.shellsReady())) {
                        frame.setNotReady(mFailedSetup.get());
                        continue;
                    }
                    if (mNextCommand != null && id == mStack.focusedPaneId()) {
                        shell = mHost.createCommandShell(mNextCommand, pane.workingDirectory(), mNextTitle, true);
                        mNextCommand = null;
                    }
                    // A pane that ran a program (a saved Workspace's, or one whose shell a restart
                    // took) starts it again.
                    ShellPrograms programs = mHost.shellPrograms();
                    if (shell == null && pane.program() != null && programs != null) {
                        armRestoreGuard();
                        shell = programs.createRestoredShell(pane.program(), pane.workingDirectory());
                        if (shell != null) {
                            mStack.programStarting(id);
                            mHandler.postDelayed(() -> programStartOver(id), PROGRAM_START_MS);
                        }
                    }
                    if (shell == null) {
                        shell = failsafe != null ? failsafe.create(pane.workingDirectory())
                            : mHost.createShell(pane.workingDirectory(), playsWelcome(id));
                    }
                    if (shell == null) {
                        frame.setNotReady(mFailedSetup.get());
                        continue;
                    }
                    mFailsafePanes.remove(id);
                    mShells.put(id, shell.mHandle);
                    changed = true;
                }
                hosted = panes.openHostedFloat(shell, owner);
                if (mOpensLeft > 0) mOpensLeft--;
            }
            frame.setNotReady(null);
            placeOnMap(pane, frame);
            panes.attachHostedFloat(hosted, frame);
            if (mToSwitchOn.remove(id)) panes.switchOn(shellOf(id));
            // The bar was set before this content came: it wears the terminal's row from now on.
            frame.rejoinTopRow();
            TerminalView rowView = panes.getViewForSession(shellOf(id));
            if (pane.isFloat()) withdrawRowActions(rowView);
            else offerRowActions(rowView);
        }
        if (changed) scheduleSave();
    }

    /** The welcome's logo arrives moving in this many terminals of a window; the ones after it show it still. */
    private static final int WELCOMES_IN_A_WINDOW = 2;

    /**
     * Whether the welcome plays in terminal {@code id}: it gets its first shell, so is not one that comes
     * back, and is among the first of its window, so is no Float. With panes folded into tabs a new one is
     * often a glance away and back, so there only a Workspace's first.
     */
    private boolean playsWelcome(long id) {
        Place place = mShells.containsKey(id) ? null : mStack.placeOf(id);
        TilingWorkspace workspace = place == null || place.isHome() ? null : mStack.workspace(place.workspaceNumber());
        if (workspace == null) return false;
        Windows.State windows = windowsOf(workspace, metrics());
        List<Long> beside = windows.panesWith(id);
        if (beside.isEmpty()) return false;
        if (foldsPanes()) {
            beside.clear();
            for (long pane : windows.panes()) beside.add(pane);
        }
        int before = 0;
        for (long pane : beside) if (mShells.containsKey(pane)) before++;
        return before < (foldsPanes() ? 1 : WELCOMES_IN_A_WINDOW);
    }

    /**
     * The keyboard goes to the focused pane of the Workspace in front, whatever its kind; on
     * Home to the page's focused Float while it is shown, else it leaves.
     */
    private void applyFocus() {
        long id = mStack.focusedPaneId();
        // On Home only a Home page's Float shown now takes the keyboard; else Home keeps it.
        if (!isWorkspaceInFront() && (id == TilingStack.NO_PANE || mView.frameOf(id) == null))
            id = TilingStack.NO_PANE;
        TilingPane pane = id == TilingStack.NO_PANE ? null : mStack.pane(id);
        long contentFront = pane != null && pane.kind() != PaneKind.SHELL && mAttached.contains(id)
            ? id : TilingStack.NO_PANE;
        if (mContentFocus != TilingStack.NO_PANE && mContentFocus != contentFront) {
            TilingPane before = mStack.pane(mContentFocus);
            TilingPaneContent content = before == null ? null : mHost.content(before.kind());
            long beforeId = mContentFocus;
            mContentFocus = TilingStack.NO_PANE;
            if (content != null) content.focus(beforeId, contentIdOf(before), false);
        }
        TerminalPaneController panes = mHost.panes();
        // A render is no news: only a pane the stack newly names moves the terminal focus.
        if (panes != null && id != mFollowedPane) followFocus(panes, id, pane);
        if (contentFront != TilingStack.NO_PANE && mContentFocus != contentFront) {
            TilingPaneContent content = mHost.content(pane.kind());
            if (content != null) {
                mContentFocus = contentFront;
                content.focus(contentFront, contentIdOf(pane), true);
            }
        }
    }

    /**
     * The stack's focused pane {@code id} is new to the terminal focus: its float takes focus (once
     * its frame is shown), or the focus of another Workspace pane's float goes to the pane in
     * focus, or back to Home.
     */
    private void followFocus(@NonNull TerminalPaneController panes, long id, @Nullable TilingPane pane) {
        if (mFollowing != panes) {
            if (mFollowing != null) mFollowing.removeFocusListener(mFocusCue);
            panes.addFocusListener(mFocusCue);
            mFollowing = panes;
        }
        TerminalPaneController.Window focusedFloat = panes.focusedHomeFloat();
        boolean oursFocused = focusedFloat != null && focusedFloat.isWorkspacePaneFloat();
        TerminalPaneController.Window hosted = id == TilingStack.NO_PANE ? null
            : panes.hostedFloatFor(HostedOwner.workspacePane(id));
        if (hosted != null && panes.isHostedFloatInSlot(hosted)) {
            if (focusedFloat != hosted) panes.focusHomeFloat(hosted, TerminalFocus.Cause.WORKSPACE);
        } else if (oursFocused && pane != null) {
            // Another pane takes the focus: the keyboard stays as it is and types there.
            panes.releaseHomeFloatFocus(TerminalFocus.Cause.WORKSPACE_HANDOVER);
        } else if (oursFocused) {
            panes.releaseHomeFloatFocus(TerminalFocus.Cause.WORKSPACE_RELEASED);
        }
        // A shell whose float is not on screen yet (or not built yet) is asked for again at the
        // next render.
        boolean onScreen = hosted != null && panes.isHostedFloatInSlot(hosted);
        boolean waiting = pane != null && pane.kind() == PaneKind.SHELL && !onScreen;
        if (!waiting) mFollowedPane = id;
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
            for (TilingPane pane : mStack.homeFloats(page)) rememberShell(pane);
        }
        for (int number = 1; number <= mStack.workspaceCount(); number++) writeIntoStack(number);
        Map<Long, Long> linux = new HashMap<>(mLinuxWaiting);
        linux.putAll(mLinux);
        String encoded = TilingDesktopStore.encode(mStack, mShells, linux, mRelaunch);
        sProcessCopy = encoded;
        if (sHoldsSavedForm) return;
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
     * Workspace {@code number}'s layout as last laid out and its shells' directories and programs,
     * written into the stack, which keeps them only when asked.
     */
    private void writeIntoStack(int number) {
        TilingWorkspace workspace = mStack.workspace(number);
        if (workspace == null) return;
        for (TilingPane pane : workspace.panes()) rememberShell(pane);
        Windows.State state = mWindows.get(workspace);
        if (state != null) mStack.setLayoutState(number, Windows.encode(state));
    }

    /**
     * A running shell's directory and program, kept with its pane so a new shell can start there
     * and run it again.
     */
    private void rememberShell(@NonNull TilingPane pane) {
        if (pane.kind() != PaneKind.SHELL) return;
        TerminalSession shell = shellOf(pane.id());
        String cwd = shell == null ? null : shell.getCwd();
        if (cwd != null && !cwd.isEmpty()) mStack.setWorkingDirectory(pane.id(), cwd);
        noteProgram(pane);
    }

    /**
     * What runs in the shells may have changed (a foreground reading came, an agent reported its
     * conversation): each pane keeps what its shell runs, and the desktop saves when one changed,
     * so a restart that takes the shells starts the programs again.
     */
    public void programsMayHaveChanged() {
        if (mDestroyed) return;
        boolean changed = false;
        for (TilingPane pane : allPanes()) changed |= noteProgram(pane);
        if (changed) scheduleSave();
    }

    /**
     * A new process found the mark that programs were starting when the last one died: each pane
     * that ran a program forgets it at once, before any pane is drawn or the activity recreated,
     * and comes back as a plain shell, so a program that brings the home screen down does not do it
     * again.
     */
    private void holdProgramsAfterACrash(@NonNull TilingDesktopStore store) {
        if (!store.programsWereStarting()) return;
        int held = 0;
        for (TilingPane pane : allPanes()) {
            if (pane.kind() == PaneKind.SHELL && pane.program() != null && mStack.noteProgram(pane.id(), null)) held++;
        }
        Logger.logWarn(LOG_TAG, "The launcher closed while programs started again: "
            + held + " panes open as plain shells");
        mWriter.execute(store::clearProgramsStarting);
        if (held > 0) scheduleSave();
    }

    /** A program is being started again: the mark stays until it has run for a while. */
    private void armRestoreGuard() {
        mHandler.removeCallbacks(mRestoreSettled);
        mHandler.postDelayed(mRestoreSettled, RESTORE_GUARD_MS);
        if (mRestoreGuardArmed) return;
        mRestoreGuardArmed = true;
        TilingDesktopStore store = mStore;
        mWriter.execute(store::markProgramsStarting);
    }

    /** The restarted programs ran a while, or the desktop goes on its own: the mark goes. */
    private void restoreSettled() {
        if (!mRestoreGuardArmed) return;
        mRestoreGuardArmed = false;
        TilingDesktopStore store = mStore;
        mWriter.execute(store::clearProgramsStarting);
    }

    /** Pane {@code id}'s restarted program had its time: read it again, and save if it is gone. */
    private void programStartOver(long id) {
        if (mDestroyed) return;
        mStack.programStarted(id);
        TilingPane pane = mStack.pane(id);
        if (pane != null && noteProgram(pane)) scheduleSave();
    }

    /** Shell pane {@code pane}'s program as last read, kept with it; true when it changed. */
    private boolean noteProgram(@NonNull TilingPane pane) {
        if (pane.kind() != PaneKind.SHELL) return false;
        TerminalSession shell = shellOf(pane.id());
        ShellPrograms programs = mHost.shellPrograms();
        List<String> command = shell == null || programs == null ? null : programs.foregroundCommand(shell);
        if (command == null) return false;
        return mStack.noteProgram(pane.id(),
            PaneProgram.of(command, shell.mAgentName, shell.mAgentSessionId));
    }

    // ---- small helpers ---------------------------------------------------------------------------

    /** Every pane of the desktop: each Workspace's, tiles then Floats, then each Home page's Floats. */
    @NonNull
    private List<TilingPane> allPanes() {
        List<TilingPane> all = new ArrayList<>();
        for (int number = 1; number <= mStack.workspaceCount(); number++) {
            TilingWorkspace workspace = mStack.workspace(number);
            if (workspace != null) all.addAll(workspace.panes());
        }
        for (int page = 0; page < mStack.homePageCount(); page++) all.addAll(mStack.homeFloats(page));
        return all;
    }

    /**
     * Whether the pane showing {@code shell} is in front: a tile of the window in front, or a Float
     * over what is in front. False in another window or place, under another tab, beside the one
     * pane a folded, maximised or full-screen window shows, minimised, or with no pane.
     */
    public boolean shellInFront(@NonNull TerminalSession shell) {
        return shows(paneOfShell(shell), false);
    }

    /** As {@link #shellInFront}, of pane {@code id}, and true in every window a wide view shows. */
    public boolean paneOnView(long id) {
        return shows(id, true);
    }

    private boolean shows(long id, boolean inAnyWindow) {
        TilingPane pane = id == TilingStack.NO_PANE ? null : mStack.pane(id);
        if (pane == null || pane.isMinimised()) return false;
        com.termux.app.tiling.Place place = mStack.current();
        TilingPane fullScreen = place.isHome() ? null : mStack.fullScreenPane(currentLevel());
        if (fullScreen != null) return fullScreen.id() == id;
        if (pane.isFloat())
            return mStack.pinnedFloats().contains(pane) || panesAt(place).contains(pane);
        if (place.isHome() || !panesAt(place).contains(pane) || shownTabOf(id) != id) return false;
        TilingWorkspace workspace = mStack.workspace(place.workspaceNumber());
        Windows.State state = mWindows.get(workspace);
        if (state == null) return true;
        boolean oneShown = maximisedOf(workspace) != TilingStack.NO_PANE || !frontFoldTabs().isEmpty();
        if (oneShown) return id == state.front(metrics());
        return inAnyWindow ? state.shows(id, metrics()) : state.windowOf(id) == state.windowOf(state.focused);
    }

    /** The pane showing {@code shell}, shown or parked, or {@link TilingStack#NO_PANE}. */
    private long paneOfShell(@NonNull TerminalSession shell) {
        return shell.mHandle == null ? TilingStack.NO_PANE : paneOfHandle(shell.mHandle);
    }

    /** The pane showing the shell {@code handle} names, shown or parked, or {@link TilingStack#NO_PANE}. */
    public long paneOfHandle(@NonNull String handle) {
        for (Map.Entry<Long, String> entry : mShells.entrySet()) {
            if (handle.equals(entry.getValue())) return entry.getKey();
        }
        return TilingStack.NO_PANE;
    }

    @Nullable
    private TerminalSession shellOf(long paneId) {
        String handle = mShells.get(paneId);
        return handle == null ? null : mHost.liveShell(handle);
    }

    private int currentLevel() {
        return TilingLivePolicy.level(mStack.current());
    }





    /** Whether the keyboard takes room from the panes now ({@code KeyboardRoom#takesRoom}). */
    private boolean keyboardTakesRoom() {
        return mKeyboardUp != null && mKeyboardUp.getAsBoolean();
    }

    /**
     * Where the Workspace's own top status bar's band ends, px from the window's top
     * (ControlBarPlacement.statusTopBandPx); 0 when its top row holds nothing. It stays while a
     * keyboard is up, as the bar does: the panes' room does not move with the keyboard.
     */
    private int mTopBarBandPx;

    /**
     * Whether a bare terminal's scrolled-away lines show under the top row (2026-12-16): through its
     * Live glass while that really runs, and in a Docked row's round bottom corners. Floating with
     * stored glass shows plain ground there. The shell's size does not depend on it.
     */
    private boolean mTopRowShowsHistory;

    // ---- a bare window's ground to the screen's edges ----

    /**
     * Takes what the window in front wears ({@code ground}, null for none) and whether it stands
     * bare ({@code bare}): a bare window's runs on to the screen's edges; a split window's lies
     * under the Floating chrome only (the developer, 2026-12-18).
     */
    public interface BareGroundSink {
        void wear(@Nullable BareGround ground, boolean bare);

        /**
         * The bare window's picture is curved by {@code bend} (0 for flat) over {@code rect}, on
         * screen: its glass round the screen bends as one with it. Told as the window turns bare,
         * where it lands; nothing is told while it is framed.
         */
        default void curve(float bend, @NonNull float[] rect) {}
    }

    @Nullable private BareGroundSink mBareGroundSink;

    /**
     * The pane that opens out of an edge as a window splits: the focused one, only when
     * its window is {@code split} now and it is new to the page ({@code before}, the panes it showed
     * last). A single pane given a frame grows its margins and corners where it stands, and
     * a tab group alone in its window swaps the tab it shows: neither opens from nothing.
     */
    static long splitOpened(boolean split, @Nullable Set<Long> before, long focused) {
        return split && before != null && !before.contains(focused) ? focused : TilingStack.NO_PANE;
    }

    private long mBareFront = TilingStack.NO_PANE;
    /** The Workspace in front at the last render, by who it is; 0 for Home. */
    private long mDrawnFront;

    /** The level it stands at now; 0 for Home, and for one that closed. */
    private int bareFrontPage() {
        return mDrawnFront == 0L ? 0 : mStack.numberOfUid(mDrawnFront);
    }

    /**
     * The Workspace whose window lies on the screen's ground: the one in front or, with Home in front, the one a
     * step to or from it shows a part of; 0 for none. How much of it shows is the stack's position.
     */
    private int groundLevel() {
        int front = bareFrontPage();
        if (front > 0 || !(mStackPosition > 0f)) return front;
        return mStackPosition < 1f ? mStackStep.level : mStackStep.levelAt(mStackPosition, mAxis);
    }

    @Nullable private BareGround mBareGroundTold;
    private boolean mBareTold;

    public void setBareGroundSink(@Nullable BareGroundSink sink) {
        mBareGroundSink = sink;
        mBareGroundTold = null;
        mView.setWornGroundListener(sink == null ? null : this::tellBareGround);
        mView.setCurveListener(sink == null ? null : this::tellBareCurve);
        // A window that turned bare as it slid shows its line and ground once it lands.
        mView.setLookLanded((frame, pane) -> {
            redressShell(frame, pane);
            tellTitleLine(bareFrontPage(), mBareFront, true);
            tellTitleLineShare();
            tellBareGround();
        });
        if (sink != null) sink.wear(null, false);
        tellBareGround();
    }

    /**
     * A shell's terminal takes its slot's corner and text insets when it enters it, in a render; a
     * frame that turned bare or framed at the end of a motion, after the render, has it enter again.
     */
    private void redressShell(@NonNull TilingDesktopView.PaneFrame frame, long pane) {
        TerminalPaneController panes = mHost.panes();
        if (panes == null) return;
        TerminalPaneController.Window hosted = panes.hostedFloatFor(HostedOwner.workspacePane(pane));
        if (hosted != null) panes.attachHostedFloat(hosted, frame);
    }

    /** Tells the sink the front window's ground and whether it is bare, only when either changed. */
    private void tellBareGround() {
        BareGroundSink sink = mBareGroundSink;
        if (sink == null) return;
        int level = groundLevel();
        Drawn drawn = drawn(level);
        long front = drawn == null ? TilingStack.NO_PANE : drawn.front;
        boolean bare = drawn != null && drawn.bare;
        BareGround ground = front == TilingStack.NO_PANE ? null : mView.bareGround(level, front);
        // A pane that just opened has no ground before its shell is dressed, and tells it then:
        // until so the screen keeps the last window's, or it blinks and its fade is cut short.
        if (ground != null && mBareGroundTold != null && !mView.groundWorn(level, front)) {
            ground = mBareGroundTold;
        }
        if (ground == null) bare = false;
        if (!BareGround.same(ground, mBareGroundTold) || bare != mBareTold) {
            mBareGroundTold = ground;
            mBareTold = bare;
            sink.wear(ground, bare);
        }
        tellBareCurve();
    }

    @NonNull private final float[] mBareCurveRect = new float[4];
    @NonNull private final int[] mBareCurveAt = new int[2];

    /** The sink knows how the bare window in front bends. */
    private boolean mBareCurveTold;

    /**
     * Tells the sink how the bare window's picture bends, where the window stands at rest. A window
     * that is framed again leaves it as it was, for the screen round it to fade out of.
     */
    private void tellBareCurve() {
        BareGroundSink sink = mBareGroundSink;
        if (sink == null) return;
        int level = groundLevel();
        Drawn drawn = mBareTold ? drawn(level) : null;
        if (drawn == null) {
            mBareCurveTold = false;
            return;
        }
        // Full screen covers what stands round the window once the pane has landed there.
        if (mBareCurveTold && mView.goesFull(level)) return;
        mBareCurveTold = true;
        float[] rect = mBareCurveRect;
        float bend = mView.bareCurveOf(level, drawn.front, rect);
        if (bend > 0f) {
            // A bare pane stands at the bare room's corner, a full-screen one at the full room's, and goes
            // on under a camera at its left; a swipe moves it, not where it belongs.
            RectF room = mView.pageAt(level).picture().fullScreen() ? mFullRoom : mBareRoom;
            mView.getLocationOnScreen(mBareCurveAt);
            float x = mBareCurveAt[0] + room.left - mSideLeftPx;
            float y = mBareCurveAt[1] + room.top;
            rect[0] += x;
            rect[1] += y;
            rect[2] += x;
            rect[3] += y;
        }
        sink.curve(bend, rect);
    }

    // ---- a bare window's title line ----

    /** Takes the bare windows the chrome's title line shows, the one in front first; none hides it. */
    public interface TitleLineSink {
        void show(@NonNull List<? extends com.termux.app.controlbar.TitleLine.Content> windows, boolean atBottom,
                  boolean atOnce);
    }

    /**
     * Takes how much of the screen the bare windows cover where the row stands now, 0 to 1, on
     * every move of the row: the title line shows as much, clipped, and its parts follow their
     * windows.
     */
    public interface TitleLineShare {
        /** {@code atOnce}: a window's own bar goes to the line or leaves it, which then doesn't fade. */
        void follow(float share, boolean atOnce);
    }

    @Nullable private TitleLineSink mTitleLineSink;
    @Nullable private TitleLineShare mTitleLineShare;
    /** Where the chrome's title line stands, its band in the window; null while it stands nowhere. */
    @Nullable private android.graphics.Rect mTitleLineBand;
    private float mTitleLineCornerPx;
    /** The same for the line on the Dock's top; null while the Dock stands nowhere a line can join. */
    @Nullable private android.graphics.Rect mDockLineBand;
    private float mDockLineCornerPx;
    private boolean mTitleLineShownAtBottom;
    @NonNull private List<TilingDesktopView.PaneFrame> mTitleLineShown = Collections.emptyList();

    public void setTitleLineSink(@Nullable TitleLineSink sink) {
        mTitleLineSink = sink;
        mTitleLineShown = Collections.emptyList();
        render();
    }

    public void setTitleLineShare(@Nullable TitleLineShare share) {
        mTitleLineShare = share;
        tellTitleLineShare();
    }

    /** Tells the share the bare windows of the page in front cover now. */
    private void tellTitleLineShare() {
        TitleLineShare share = mTitleLineShare;
        if (share == null) return;
        TilingDesktopView.Page page = mTitleLineShown.isEmpty() || !mView.hasPage(bareFrontPage()) ? null
            : mView.pageAt(bareFrontPage());
        share.follow(page == null ? 0f : page.lineShare(), page != null && page.barOnItsWay());
    }

    /**
     * Where the chrome's title line stands ({@code band}, in the window; null for nowhere) and its
     * corners: a bare pane's own bar stands right under it. Laid out again only on a change.
     */
    public void setTitleLineBand(@Nullable android.graphics.Rect band, float cornerPx, boolean atBottom) {
        // Home's own top row stands elsewhere and hides the line: the Workspaces keep the band their
        // row gives, so a crossing to Home resizes no shell (the row never resizes the shell).
        // Before any Workspace was in front the band told on Home is theirs, worked out ahead.
        if (!atBottom && mTitleLineBand != null && lastWorkspace() > 0 && mStack.current().isHome()) return;
        android.graphics.Rect held = atBottom ? mDockLineBand : mTitleLineBand;
        float corner = atBottom ? mDockLineCornerPx : mTitleLineCornerPx;
        if (java.util.Objects.equals(band, held) && cornerPx == corner) return;
        android.graphics.Rect copy = band == null ? null : new android.graphics.Rect(band);
        if (atBottom) {
            mDockLineBand = copy;
            mDockLineCornerPx = cornerPx;
        } else {
            mTitleLineBand = copy;
            mTitleLineCornerPx = cornerPx;
        }
        // Only the end the title bars stand at is laid out against ({@link #bareLine}); a change of
        // ends lays out by itself. The Dock's top moves on every step into and out of Home.
        if (atBottom == mLook.titleBarAtBottom()) render();
    }

    /** A pane's title bar's height, px: the title line's too. */
    public int titleLineHeightPx() {
        android.util.DisplayMetrics metrics = mView.getResources().getDisplayMetrics();
        return Math.round(TilingTabStrip.heightPx(metrics.density,
            metrics.density > 0f ? metrics.scaledDensity / metrics.density : 1f));
    }

    /**
     * Where the title line stands over a bare pane, in the pane's coordinates (a bare pane stands
     * at the bare room's top and spans its width; a folded one less, {@link TilingDesktopView.BareLine#over}): under the top row, or on the Dock with the bar
     * at the bottom; null with no line there or the bar off.
     */
    @Nullable
    private TilingDesktopView.BareLine bareLine() {
        boolean bottom = mLook.titleBarAtBottom();
        android.graphics.Rect band = bottom ? mDockLineBand : mTitleLineBand;
        if (band == null || mLook.titleBarOff() || mLook.frameSinglePane() && mLook.frameSingleDisplay()) return null;
        int[] at = new int[2];
        mView.getLocationInWindow(at);
        return new TilingDesktopView.BareLine(Math.round(band.top - (mBareRoom.top + at[1])),
            Math.round(band.left - (mBareRoom.left + at[0])), Math.round(mBareRoom.right + at[0] - band.right),
            bottom ? mDockLineCornerPx : mTitleLineCornerPx, bottom);
    }

    /**
     * Tells the sink the panes of page {@code current} that wear a title line, {@code front} (the
     * focused pane of the window in front) first while it wears one. A split window in front still
     * gives its page's bare ones: a swipe brings their line out by its share. {@code atOnce}: a
     * pane's own bar stands where the line does and one takes over from the other.
     */
    private void tellTitleLine(int current, long front, boolean atOnce) {
        TitleLineSink sink = mTitleLineSink;
        if (sink == null) return;
        List<TilingDesktopView.PaneFrame> lined = new ArrayList<>();
        if (mView.hasPage(current)) {
            mView.pageAt(current).linedFrames(lined);
            for (int i = 0; i < lined.size(); i++) {
                if (lined.get(i).mPaneId == front) {
                    lined.add(0, lined.remove(i));
                    break;
                }
            }
        }
        boolean bottom = mLook.titleBarAtBottom();
        if (lined.equals(mTitleLineShown) && bottom == mTitleLineShownAtBottom) return;
        mTitleLineShown = lined;
        mTitleLineShownAtBottom = bottom;
        sink.show(lined, bottom, atOnce);
    }

    /** See {@link #mTopRowShowsHistory}: the panes are dressed again when it changes. */
    public void setTopRowShowsHistory(boolean shows) {
        if (shows == mTopRowShowsHistory) return;
        mTopRowShowsHistory = shows;
        render();
    }

    /** How far a bare window reaches above the room, under the top row to Android's status bar, px. */
    private int mBareReachPx;

    /** Whether the Full screen setting is on: the panes' room then starts at the screen's top. */
    private boolean mFullScreenTop;
    /** The camera's keep-out box in the window, px, in Full screen; null for none. */
    @Nullable private int[] mCameraBoxPx;
    /** The screen's larger top corner radius, px; 0 for square or unknown. */
    private float mScreenCornerPx;

    /**
     * Full screen is on or not, with the camera's box ({@link
     * com.termux.app.chrome.CameraHoleGeometry#keepOutBox}) and the screen's top corners: the panes
     * then run up to the screen's top, or to the top bar risen there, their text clear of the camera.
     */
    public void setFullScreenTop(boolean fullScreen, @Nullable int[] cameraBox, float screenCornerPx) {
        int[] box = fullScreen && cameraBox != null ? cameraBox.clone() : null;
        float corner = fullScreen ? Math.max(0f, screenCornerPx) : 0f;
        if (fullScreen == mFullScreenTop && corner == mScreenCornerPx
            && java.util.Arrays.equals(box, mCameraBoxPx)) return;
        mFullScreenTop = fullScreen;
        mCameraBoxPx = box;
        mScreenCornerPx = corner;
        AtOnce.post(mView, this::render);
    }

    /**
     * What each pane of {@code shown} keeps clear of the camera ({@link TopClear}); empty outside
     * Full screen. A pane is measured where its window rests ({@code windows}; folded, all of them
     * where the row shows, {@code foldedAt}, NaN unfolded), or over the whole room where it takes
     * that, so scrolling the row never moves its text; a bare one's bar where its title {@code line}
     * stands.
     */
    @NonNull
    private Map<Long, TopClear> topClears(@NonNull ScrollingLayoutPolicy.Layout shown, boolean fullScreen,
                                          @NonNull List<Windows.Box> windows, float foldedAt,
                                          @NonNull Set<Long> bareIds,
                                          @Nullable TilingDesktopView.BareLine line) {
        if (!mFullScreenTop || mCameraBoxPx == null && mTopBarBandPx > 0) return Collections.emptyMap();
        int[] at = new int[2];
        mView.getLocationInWindow(at);
        RectF room = fullScreen ? mFullRoom : mRoom;
        boolean manyWindows = !fullScreen
            && Windows.windowsShown(mRoom.width(), mDensity, mLook.gapDp() * mDensity) != 1;
        // A pane at the very screen's edge keeps its name out of the screen's round corner.
        int bareBarTop = Math.max(Math.round(mRoom.top - mBareRoom.top),
            com.termux.app.chrome.FullScreenCornerPolicy.cornerClearGapPx(
                Math.round(TitleBar.NAME_PAD_DP * mDensity), 0f, mScreenCornerPx));
        if (line != null && !line.atBottom) bareBarTop = line.top;
        Map<Long, TopClear> out = new HashMap<>();
        for (ScrollingLayoutPolicy.Placement p : shown.placements) {
            float width = p.right - p.left;
            boolean whole = width >= room.width() - 1f || p.column < 0 || p.column >= windows.size();
            // A bare pane reaches as far past the room on either side.
            float rest = whole ? 0f : Float.isNaN(foldedAt) ? windows.get(p.column).stop : foldedAt;
            float left = at[0] + room.left + (whole ? (room.width() - width) / 2f : p.left - rest);
            TopClear clear = TopClear.of(mCameraBoxPx, Math.round(left), Math.round(at[1] + room.top + p.top),
                Math.round(left + width), bareIds.contains(p.paneId) ? bareBarTop : 0, titleLineHeightPx(),
                manyWindows && !whole, mDensity);
            if (clear != null) out.put(p.paneId, clear);
        }
        return out;
    }

    /** See {@link #mTopBarBandPx}: the panes are laid out again when it changes. */
    public void setTopBarBandPx(int px) {
        int band = Math.max(0, px);
        if (band == mTopBarBandPx) return;
        mTopBarBandPx = band;
        render();
    }

    /** The room's bottom with the keyboard down, as the room now stands or as it was remembered ({@link SlideFloor#downRoomBottomPx}). */
    private float keyboardDownRoomBottom() {
        return downRoomBottom(searchSince(mKeyboardDownSearchGrowthPx));
    }

    private float downRoomBottom(int searchPx) {
        return com.termux.app.tiling.SlideFloor.downRoomBottomPx(mRoom.top, mRoom.bottom, mRoom.width(),
            mKeyboardDownRoomWidth, mKeyboardDownRoomHeight + searchPx);
    }

    /** The room's bottom with the keyboard up as it was remembered. */
    private float keyboardUpRoomBottom() {
        return mKeyboardUpRoomBottom + searchSince(mKeyboardUpSearchGrowthPx);
    }

    /**
     * What a search that came or went since gives a room remembered with {@code seenPx} of one, px. One open
     * then and now leaves it as it was seen: the Dock's rows, and so what a search gives, differ with the keyboard.
     */
    private int searchSince(int seenPx) {
        return seenPx != 0 && mSearchGrowthPx != 0 ? 0 : mSearchGrowthPx - seenPx;
    }

    /** The room's height and width the last time the keyboard was down; -1 before any. */
    private float mKeyboardDownRoomHeight = -1f;
    private float mKeyboardDownRoomWidth = -1f;
    /** What of that height a search had given or taken, px. */
    private int mKeyboardDownSearchGrowthPx;
    /** The room's bottom and width the last time the keyboard was up; -1 before any. */
    private float mKeyboardUpRoomBottom = -1f;
    private float mKeyboardUpRoomWidth = -1f;
    /** What of that bottom a search had given or taken, px. */
    private int mKeyboardUpSearchGrowthPx;

    /**
     * What of the height the panes are laid out for is a search's, px: the remembered room's own
     * while that is the one used. A keyboard on its way down leaves the room taller already.
     */
    private int laidSearchGrowthPx() {
        boolean remembered = roomOverKeyboard() && downRoomBottom(0) > mRoom.bottom;
        return remembered ? mKeyboardDownSearchGrowthPx : mSearchGrowthPx;
    }

    /**
     * Whether {@link #mRoom} is the one over a keyboard: one takes room now, or it was put away and the
     * Workspaces still have the room they had over it. Home keeps it for them
     * ({@code ControlBarLayout#workspacesHeld}), and back in front they have it until the next pass.
     */
    private boolean roomOverKeyboard() {
        if (keyboardTakesRoom()) return true;
        return mKeyboardUpRoomWidth == mRoom.width() && keyboardUpRoomBottom() == mRoom.bottom
            && (!isWorkspaceInFront() || keyboardDownRoomBottom() > mRoom.bottom);
    }

    /** See {@link #setSearchGrowthPx}. */
    private int mSearchGrowthPx;

    /** Says how much of the Workspaces' height the Dock has for a while only. */
    public interface DockTakes {
        /** As they are laid out, or with {@code ahead} after the pass under way, px. */
        int px(boolean ahead);
    }

    @Nullable private DockTakes mDockTakes;
    /** What it had in the room as it is, and in the room last seen with the keyboard down, px. */
    private int mDockTakesPx;
    private int mKeyboardDownDockTakesPx;

    /** The panes keep lying the way they lay while the Dock has {@code takes}' height for the Assistant's chat. */
    public void setDockTakes(@Nullable DockTakes takes) {
        mDockTakes = takes;
    }

    private int laidDockTakesPx() {
        return roomOverKeyboard() && downRoomBottom(0) > mRoom.bottom ? mKeyboardDownDockTakesPx : mDockTakesPx;
    }

    /**
     * Scrollback search now gives the Workspaces {@code px} of height, its strip being shorter than
     * the Dock it stands in for, or takes it away (negative). The panes keep lying the way they lay.
     * With {@code inNextPass} the layout pass that follows changes the view by the difference: they
     * are placed for the new room ahead of it, so no frame shows them at their old size, cut at the
     * new room's edge.
     */
    public void setSearchGrowthPx(int px, boolean inNextPass) {
        if (px == mSearchGrowthPx) return;
        if (!inNextPass) {
            mSearchGrowthPx = px;
            AtOnce.post(mView, this::render);
            return;
        }
        int ahead = mView.getHeight() > 0 ? mRoomAheadPx + px - mSearchGrowthPx : 0;
        mSearchGrowthPx = px;
        renderForRoomAhead(ahead);
        // Behind the pass this render asked for; a room that did not change after all is given back.
        AtOnce.post(mView, this::onRoomChanged);
    }

    /**
     * The layout pass that follows makes the Workspaces {@code px} taller, or shorter below 0 (Android's
     * keyboard): the panes are placed for it ahead, as in {@link #setSearchGrowthPx}.
     */
    public void roomGrowsInNextPass(int px) {
        if (mDestroyed || px == 0 || mView.getHeight() <= 0) return;
        renderForRoomAhead(mRoomAheadPx + px);
        AtOnce.post(mView, this::onRoomChanged);
    }

    /**
     * Lays the panes out now for the view {@code aheadPx} taller, as a coming pass will make it.
     * The view's change of size ends it; the caller does where none may come.
     */
    private void renderForRoomAhead(int aheadPx) {
        onRoomChanging();
        mRoomAheadPx = aheadPx;
        render();
    }

    /** How much taller the view will be after the pass under way than it is laid out now, px. */
    private int mRoomAheadPx;
    /** How much wider: a Dock at the side, gone or back with full screen. */
    private int mRoomAheadWidthPx;
    /** What of that is at its left. */
    private int mRoomAheadLeftPx;
    /**
     * How far the frames of the panes at that side go on past the room, under a camera there, px: with one
     * window shown at a time, as far as the view does ({@link TilingDesktopView#underCameraLeft}).
     */
    private int mSideLeftPx;
    private int mSideRightPx;

    /**
     * The air round the room, in whole px as the room is laid out: at half a px the room rounds one
     * way and a bare window's reach back over it the other, and the window stood a px off the screen.
     */
    private int edgePx() {
        return Math.round(TilingDesktopView.EDGE_DP * mDensity);
    }

    /**
     * The Workspaces' viewport: the view less Android's bars where it reaches under them, less
     * the air around the panes, as tall as it is with the keyboard down. {@link #mRoom} keeps the
     * room as it is now, in the view's coordinates.
     */
    @NonNull
    private ScrollingLayoutPolicy.Viewport viewport() {
        int width = Math.max(0, mView.getWidth() + mRoomAheadWidthPx);
        int height = Math.max(0, mView.getHeight() + mRoomAheadPx);
        int top = 0;
        int bottom = 0;
        WindowInsetsCompat insets = ViewCompat.getRootWindowInsets(mView);
        if (insets != null && height > 0) {
            int[] at = new int[2];
            mView.getLocationOnScreen(at);
            int screenHeight = mView.getRootView().getHeight();
            int bars = WindowInsetsCompat.Type.statusBars() | WindowInsetsCompat.Type.displayCutout();
            // In Full screen the panes run up to the screen's top: each clears the camera itself.
            if (mCameraBoxPx != null) bars = WindowInsetsCompat.Type.statusBars();
            top = Math.max(0, insets.getInsets(bars).top - at[1]);
            int below = Math.max(0, screenHeight - (at[1] + height));
            bottom = Math.max(0, insets.getInsets(WindowInsetsCompat.Type.navigationBars()).bottom - below);
        }
        float edge = edgePx();
        // Under the Workspace's own top status bar while it stands: the band already holds its gap.
        float roomTop = top + edge;
        if (mFullScreenTop && mTopBarBandPx <= 0) {
            roomTop = Math.max(roomTop, com.termux.app.chrome.FullScreenCornerPolicy.cornerClearGapPx(
                Math.round(edge), mLook.cornerDp() * mDensity, mScreenCornerPx));
        }
        // Where the air over the room ends: Android's status bar, or the top bar's bottom edge. A bare
        // window's ground reaches up to Android's status bar, behind that bar; its content starts at
        // this end, without the bar's gap (the reach).
        float airEnd = top;
        if (mTopBarBandPx > 0) {
            int[] inWindow = new int[2];
            mView.getLocationInWindow(inWindow);
            roomTop = Math.max(roomTop, mTopBarBandPx - inWindow[1]);
            airEnd = Math.max(airEnd, mTopBarBandPx - inWindow[1]
                - Math.round(com.termux.app.controlbar.StatusPlacement.TOP_GAP_DP * mDensity));
        }
        // The view goes on under a camera at its side; the rooms, and all that is read or touched, do not.
        int from = Math.min(width, mView.underCameraLeft(mRoomAheadLeftPx));
        int to = Math.max(from, width - mView.underCameraRight(mRoomAheadWidthPx - mRoomAheadLeftPx));
        mRoom.set(from + edge, roomTop, Math.max(from + edge, to - edge), Math.max(roomTop, height - bottom - edge));
        float bareTop = Math.min(top, roomTop);
        mBareRoom.set(from, bareTop, to, Math.max(roomTop, height - bottom));
        mBareReachPx = Math.max(0, Math.round(Math.min(airEnd, roomTop) - bareTop));
        // The panes are laid out for the room with the keyboard down; while it is up the focused
        // one takes what it leaves (KeyboardRoom). The down room is remembered per width.
        float laidHeight = mRoom.height();
        // While it takes room no page draws below the view's bottom, however it slides (SlideFloor).
        mView.setKeyboardTakesRoom(keyboardTakesRoom());
        mDockTakesPx = mDockTakes == null ? 0 : mDockTakes.px(mRoomAheadPx != 0);
        if (!roomOverKeyboard()) {
            mKeyboardDownDockTakesPx = mDockTakesPx;
            mKeyboardDownRoomHeight = laidHeight;
            mKeyboardDownRoomWidth = mRoom.width();
            mKeyboardDownSearchGrowthPx = mSearchGrowthPx;
        } else {
            // As it was seen: a search that opens or closes over the keyboard resizes no pane out of sight.
            laidHeight = downRoomBottom(0) - mRoom.top;
            // Not on the way down, where the room is the taller one already.
            boolean falling = mKeyboardMoveTravelPx > 0 && !mKeyboardMoveOpening;
            // Up since the start nothing taller has been seen: the Workspace in front has it at rest.
            if (keyboardTakesRoom() && !falling && (keyboardDownRoomBottom() > mRoom.bottom || isWorkspaceInFront()
                && mKeyboardMoveTravelPx == 0 && mKeyboardDownRoomWidth != mRoom.width())) {
                mKeyboardUpRoomBottom = mRoom.bottom;
                mKeyboardUpSearchGrowthPx = mSearchGrowthPx;
                mKeyboardUpRoomWidth = mRoom.width();
            }
        }
        // Portrait or landscape is the screen's: a Workspace the keyboard leaves wider than tall is
        // still a portrait one (its widths, the pane menu's presets).
        ScrollingLayoutPolicy.Viewport viewport = new ScrollingLayoutPolicy.Viewport(mRoom.width(),
            laidHeight, mLook.gapDp() * mDensity, screenLandscape());
        // A full-screen page takes the whole room: no air round it, only Android's bars stay clear. The
        // layout policies keep the viewport above, so the columns and splits under it do not move; each
        // page picks its own room.
        mFullRoom.set(from, top, to, Math.max(top, height - bottom));
        // A pushed pane goes on into the air round the room: to the bar's edge, the Dock's and the view's
        // sides, or half way to the window beside, whose own pushed pane has the other half.
        int shown = Windows.windowsShown(mRoom.width(), mDensity, viewport.gap);
        float windowGap = shown == 1 ? Math.max(viewport.gap, 2f * edge) : viewport.gap;
        // With windows side by side the row runs on at both sides, and its frames keep to the room.
        mSideLeftPx = shown == 1 ? from : 0;
        mSideRightPx = shown == 1 ? width - to : 0;
        mView.setRoom(mRoom, mFullRoom, mBareRoom, top, bottom,
            Math.round(mRoom.top - Math.min(airEnd, mRoom.top)),
            Math.round(Math.max(0f, height - bottom - mRoom.bottom)), Math.round(edge),
            (int) Math.min(edge, windowGap / 2f), shown, mSideLeftPx, mSideRightPx);
        return viewport;
    }
}
