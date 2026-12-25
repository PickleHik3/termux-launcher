package com.termux.app.setup.practice;

import android.app.Activity;
import android.content.Context;
import android.graphics.Rect;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.view.View;
import android.view.ViewGroup;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.annotation.StringRes;

import com.termux.R;
import com.termux.app.controlbar.ControlBar;
import com.termux.app.controlbar.ControlBarTool;
import com.termux.app.controlbar.ControlBarToolOrder;
import com.termux.app.controlbar.DockSwipePolicy;
import com.termux.app.controlbar.JoystickSteps.Dir;
import com.termux.app.controlbar.dock.DockAct;
import com.termux.app.overview.StackOverview;
import com.termux.app.setup.LandingWatch;
import com.termux.app.setup.TerminalState;
import com.termux.app.setup.practice.PracticeView.Way;
import com.termux.app.tiling.PaneKind;
import com.termux.app.tiling.Place;
import com.termux.app.tiling.TilingInput;
import com.termux.app.tiling.TilingPane;
import com.termux.app.tiling.TilingStack;
import com.termux.app.tiling.Windows;
import com.termux.app.tiling.desktop.TilingDesktop;
import com.termux.app.window.WindowLayer;
import com.termux.app.window.WindowLayers;
import com.termux.shared.logger.Logger;

import java.io.IOException;
import java.util.Collections;
import java.util.List;

/**
 * Runs {@link Practice} on the launcher that is up: it opens the practice windows in a Workspace of
 * their own under Home, says the next move on a card at the top, and at the end closes them and opens
 * the user's own place. What the user has is never touched, and is what the next start of the process
 * finds if this one ends in the middle.
 *
 * <p>A run belongs to the process: an activity built again goes on with it ({@link #setInFront}). The
 * launcher is read a few times a second while the card is up and the launcher in front, and not at all
 * otherwise.
 */
public final class PracticeCoach {

    /** The launcher practice runs on. */
    public interface Launcher {
        @NonNull Activity activity();

        @Nullable TilingDesktop desktop();

        @Nullable ControlBar dock();

        @NonNull StackOverview overview();

        /** Whether the terminal's setup is done, under way or will not come. */
        @NonNull TerminalState terminal();

        boolean hasHome();

        /** Whether swiping on the Dock moves, and whether the screen follows the finger then. */
        boolean swipes();

        boolean swipesFollow();

        /** The keyboard goes down, so the windows are seen whole. */
        void putKeyboardAway();

        /** Practice is over and the user's own place is in front. */
        void landed();
    }

    private static final String LOG_TAG = "PracticeCoach";
    private static final long LOOK_MS = 100L;
    /** How long a move is left to the user before the finger shows it. */
    private static final long HINT_MS = 1600L;
    private static final DockAct NEW_TERMINAL = DockAct.action(ControlBarToolOrder.id(ControlBarTool.NEW_TERMINAL));
    private static final DockAct OVERVIEW = DockAct.action("overview.toggle");

    private static final class Run {
        /** Made with the windows, when the Dock can be asked what it holds. */
        @Nullable Practice practice;
        /** The practice windows, or null until they are open. */
        @Nullable TilingDesktop.Opened windows;
        /** Where the user goes after it: Home, else the pane that was in front, else a terminal of theirs. */
        boolean toHome;
        long toPane;
        /** Since when nothing happened: no touch, no key, no new card and no coming back to it. */
        long stillSinceMs;
        /** Whether the user did something of their own since the card last said something new. */
        boolean moved;
        /** Being left: an activity built again in the middle of that leaves too, with no card. */
        boolean ending;
        /** Left with the card's own button, which says that the practice windows close. */
        boolean asked;
    }

    @Nullable private static Run sRun;

    /** Whether practice is under way: everything else that speaks by itself waits. */
    public static boolean isOn() {
        return sRun != null;
    }

    @NonNull private final Launcher mLauncher;
    private final Handler mHandler = new Handler(Looper.getMainLooper());
    private final Practice.Now mNow = new Practice.Now();
    private final Rect mAim = new Rect();
    @Nullable private PracticeView mView;
    private boolean mInFront = true;
    /** On its way out: the user's own place is coming up. */
    private boolean mEnding;
    /** The activity is gone: the run is the next one's. */
    private boolean mReleased;
    /** What waits for practice to be left ({@link #leave}). */
    @Nullable private Runnable mLeft;
    /** Begun here behind a page that is still up: the card waits for {@link #show}. */
    private boolean mLanding;
    private final Runnable mLook = this::look;
    private final Runnable mHint = this::hint;

    public PracticeCoach(@NonNull Launcher launcher) {
        mLauncher = launcher;
    }

    // ---- start and end ---------------------------------------------------------------------------

    /**
     * Starts practice behind whatever covers the launcher; {@link #show} brings its card up. False when
     * there can be none, with nothing changed: no terminal will come, or the windows did not open.
     *
     * @param home the user's own place, for after it, is Home; else their terminals
     */
    public boolean begin(boolean home) {
        TilingDesktop desktop = mLauncher.desktop();
        TerminalState terminal = mLauncher.terminal();
        if (!canBegin() || desktop == null) return false;
        Run run = new Run();
        run.toHome = home;
        run.toPane = desktop.front().isHome() ? TilingStack.NO_PANE : desktop.frontFocusedPaneId();
        sRun = run;
        mLanding = true;
        desktop.holdSavedForm(true);
        mLauncher.putKeyboardAway();
        if (terminal == TerminalState.READY && !open(desktop, true)) {
            sRun = null;
            mLanding = false;
            desktop.holdSavedForm(false);
            return false;
        }
        // Until its terminals can run it waits on Home, which is there already.
        if (run.practice == null && mLauncher.hasHome()) desktop.unseen(desktop::home);
        return true;
    }

    /** Whether {@link #begin} has what it needs. */
    public boolean canBegin() {
        TerminalState terminal = mLauncher.terminal();
        TilingDesktop desktop = mLauncher.desktop();
        return sRun == null && desktop != null && mLauncher.dock() != null
            && (terminal == TerminalState.READY || terminal == TerminalState.PREPARING) && practice(desktop).count() > 0;
    }

    /** The moves this launcher has, as it is set. */
    @NonNull
    private Practice practice(@NonNull TilingDesktop desktop) {
        return new Practice(mLauncher.hasHome(), mLauncher.swipes(), shows(OVERVIEW), shows(NEW_TERMINAL),
            !desktop.foldsPanes());
    }

    /** Opens the practice windows and goes where practice starts. */
    private boolean open(@NonNull TilingDesktop desktop, boolean unseen) {
        Run run = sRun;
        if (run == null) return false;
        try {
            run.windows = desktop.openMadeUp(PracticePrograms.windows(mLauncher.activity()));
        } catch (IOException e) {
            Logger.logStackTraceWithMessage(LOG_TAG, "Could not read the practice programs", e);
        }
        TilingDesktop.Opened windows = run.windows;
        if (windows == null) return false;
        Practice practice = practice(desktop);
        run.practice = practice;
        desktop.keepApart(windows.workspace);
        Runnable go = () -> {
            if (practice.startsAtHome()) desktop.home();
            else desktop.focusPane(practice.startsAtSecondWindow() ? windows.panes[PracticePrograms.PLAIN]
                : windows.panes[PracticePrograms.CALENDAR]);
        };
        if (unseen) desktop.unseen(go);
        else go.run();
        return true;
    }

    /** Whether the terminals' Dock has a button for {@code act}. */
    private boolean shows(@NonNull DockAct act) {
        return com.termux.app.controlbar.dock.DockLayoutStore.shared(mLauncher.activity()).current()
            .of(com.termux.app.controlbar.dock.DockLayoutKind.TERMINAL).taps(act, false);
    }

    /** The card comes up, on a launcher that shows now. */
    public void show() {
        mLanding = false;
        if (sRun == null || mView != null) return;
        PracticeView view = new PracticeView(mLauncher.activity(), new PracticeView.Listener() {
            @Override public void onLeave() { end(true); }
            @Override public void onShowMe() { showMe(); }
        });
        if (!WindowLayers.add(mLauncher.activity(), WindowLayer.NOTICES, view, new ViewGroup.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))) {
            end(false);
            return;
        }
        mView = view;
        Run run = sRun;
        TilingDesktop desktop = mLauncher.desktop();
        if (run.practice != null && desktop != null) run.practice.see(read(desktop, numberOf(desktop, run)));
        say();
        view.arrive();
        look();
    }

    /** The launcher came to the front, or left it. One built again while practice is on goes on with it. */
    public void setInFront(boolean inFront) {
        mInFront = inFront;
        mHandler.removeCallbacksAndMessages(null);
        // Time away is not time left alone.
        if (inFront && sRun != null) sRun.stillSinceMs = SystemClock.uptimeMillis();
        if (mView == null) {
            if (!inFront || mLanding || mEnding || sRun == null) return;
            if (sRun.ending) end(false);
            else show();
        } else if (inFront) look();
        else mView.stop();
    }

    /** A touch or a key, anywhere on the launcher. */
    public void touched() {
        touchedAt(SystemClock.uptimeMillis());
    }

    private static void touchedAt(long ms) {
        Run run = sRun;
        if (run == null || ms <= run.stillSinceMs) return;
        run.stillSinceMs = ms;
        run.moved = true;
    }

    /** The activity goes; the run stays for the next one. */
    public void release() {
        mReleased = true;
        mHandler.removeCallbacksAndMessages(null);
        PracticeView view = mView;
        mView = null;
        if (view != null) view.remove();
    }

    /** Leaves practice when it is on, and runs {@code then} once the user's own place stands. */
    public void leave(@NonNull Runnable then) {
        if (sRun == null) {
            then.run();
            return;
        }
        mLeft = then;
        end(false);
    }

    /**
     * Practice is over: the user's own place comes up and the practice windows close behind it. Unless
     * it was {@code asked} for on the card, whoever is busy with something of their own stays there, and
     * so does a terminal they used.
     */
    private void end(boolean asked) {
        Run run = sRun;
        if (run == null || mEnding) return;
        run.ending = true;
        run.asked |= asked;
        mHandler.removeCallbacksAndMessages(null);
        PracticeView view = mView;
        mView = null;
        if (view != null) view.leave();
        TilingDesktop desktop = mLauncher.desktop();
        View root = mLauncher.activity().findViewById(android.R.id.content);
        // With no launcher to end it on, the next one to come to the front does.
        if (desktop == null || root == null) return;
        mEnding = true;
        if (!staysHere(desktop, run)) {
            if (mLauncher.overview().isOpen()) mLauncher.overview().close();
            if (run.toHome) desktop.home();
            else if (!desktop.focusPane(run.toPane)) ownTerminal(desktop, numberOf(desktop, run));
        }
        LandingWatch.await(root, desktop::pagesAreMoving, () -> {
            if (mReleased) return;
            if (run.windows != null) desktop.closeMadeUp(run.windows, run.asked);
            desktop.holdSavedForm(false);
            ended();
            mLauncher.landed();
        });
    }

    /** Whether the user is at something of their own, which practice ending by itself must not take them from. */
    private static boolean staysHere(@NonNull TilingDesktop desktop, @NonNull Run run) {
        int number = numberOf(desktop, run);
        // With its windows closed by hand, where the user stands now is only where that left them.
        if (run.asked || !run.moved || run.windows != null && number == 0) return false;
        Place front = desktop.front();
        return front.isHome() || run.windows == null || front.workspaceNumber() != number
            || desktop.outlives(run.windows, desktop.frontFocusedPaneId(), false);
    }

    private void ended() {
        sRun = null;
        mEnding = false;
        Runnable then = mLeft;
        mLeft = null;
        if (then != null) then.run();
    }

    /** Goes to a terminal of the user's own, opening one when there is none. */
    private static void ownTerminal(@NonNull TilingDesktop desktop, int number) {
        for (TilingPane pane : desktop.panes()) {
            Place place = pane.kind() == PaneKind.SHELL ? desktop.placeOfPane(pane.id()) : null;
            if (place != null && !place.isHome() && place.workspaceNumber() != number) {
                desktop.focusPane(pane.id());
                return;
            }
        }
        TilingDesktop.Opened own = desktop.openMadeUp(Collections.singletonList(new TilingDesktop.MadeUp(Collections.emptyList(),
            null, TilingDesktop.MadeUp.Stands.NEW_WINDOW)));
        if (own != null) desktop.focusPane(own.panes[0]);
    }

    /** The practice windows' Workspace as it is numbered now, 0 when it is gone or not open yet. */
    private static int numberOf(@NonNull TilingDesktop desktop, @NonNull Run run) {
        return run.windows == null ? 0 : desktop.numberOf(run.windows.workspace);
    }

    // ---- while it runs ---------------------------------------------------------------------------

    private void look() {
        mHandler.removeCallbacks(mLook);
        Run run = sRun;
        TilingDesktop desktop = mLauncher.desktop();
        if (run == null || desktop == null || mView == null || !mInFront) return;
        if (run.practice == null) {
            TerminalState terminal = mLauncher.terminal();
            if (terminal == TerminalState.FAILED || terminal == TerminalState.UNSUPPORTED
                || terminal == TerminalState.READY && !open(desktop, false)) {
                end(false);
                return;
            }
        } else if (numberOf(desktop, run) == 0) {
            // Every practice window was closed by hand: enough was learnt.
            end(false);
            return;
        }
        Practice practice = run.practice;
        if (practice != null) {
            touchedAt(desktop.lastTypedMs());
            int at = practice.at();
            if (practice.see(read(desktop, numberOf(desktop, run)))) {
                if (practice.at() != at) mView.praise();
                say();
            } else if (practice.endsAfter(SystemClock.uptimeMillis() - run.stillSinceMs)) {
                end(false);
                return;
            } else if (mView.isShowing() && where(practice.say(), mAim)) mView.aim(mAim);
        }
        mHandler.postDelayed(mLook, LOOK_MS);
    }

    @NonNull
    private Practice.Now read(@NonNull TilingDesktop desktop, int number) {
        Practice.Now now = mNow;
        Place front = desktop.front();
        now.open = true;
        now.moving = desktop.pagesAreMoving();
        now.home = front.isHome();
        now.below = now.home ? 0 : front.workspaceNumber() - number;
        now.overview = mLauncher.overview().isOpen();
        now.resizes = desktop.resizes();
        now.panes = desktop.workspacePanes(number).size();
        now.window = windowInFront(desktop);
        now.gap = desktop.gapInWindow(mAim);
        return now;
    }

    private static int windowInFront(@NonNull TilingDesktop desktop) {
        List<Windows.Shape> windows = desktop.frontWindows();
        long focused = desktop.frontFocusedPaneId();
        for (int i = 0; i < windows.size(); i++)
            for (long id : windows.get(i).ids) if (id == focused) return i;
        return 0;
    }

    /** Puts what to do now on the card, and after a moment shows it once. */
    private void say() {
        PracticeView view = mView;
        Run run = sRun;
        if (view == null || run == null) return;
        Context context = mLauncher.activity();
        Practice practice = run.practice;
        Practice.Say say = practice == null ? Practice.Say.WAIT : practice.say();
        run.stillSinceMs = SystemClock.uptimeMillis();
        run.moved = false;
        view.stop();
        mHandler.removeCallbacks(mHint);
        boolean done = say == Practice.Say.DONE;
        boolean waits = say == Practice.Say.WAIT;
        view.say(context.getString(titleOf(say)), context.getString(lineOf(say)),
            done || waits ? null : context.getString(R.string.practice_count, practice.at() + 1, practice.count()),
            context.getString(done ? R.string.first_launch_done : R.string.setup_skip),
            done || waits ? null : context.getString(R.string.practice_show_me));
        if (!done && !waits) mHandler.postDelayed(mHint, HINT_MS);
    }

    @StringRes
    private int titleOf(@NonNull Practice.Say say) {
        switch (say) {
            case TERMINALS:
            case BACK_UP:
            case HOME:
            case NEXT_WINDOW: return swipeTitle(wayOf(say));
            case OVERVIEW: return R.string.practice_overview;
            case PICK_WINDOW: return R.string.practice_pick;
            case NEW_TERMINAL: return R.string.practice_terminal;
            case DRAG_GAP: return R.string.practice_gap;
            case DONE: return R.string.practice_done;
            default: return R.string.practice_wait;
        }
    }

    @StringRes
    private int lineOf(@NonNull Practice.Say say) {
        switch (say) {
            case TERMINALS: return beside() ? R.string.practice_terminals_line_beside
                : R.string.practice_terminals_line;
            case BACK_UP: return R.string.practice_back_line;
            case HOME: return R.string.practice_home_line;
            case NEXT_WINDOW: return R.string.practice_window_line;
            case OVERVIEW: return R.string.practice_overview_line;
            case PICK_WINDOW: return R.string.practice_pick_line;
            case NEW_TERMINAL: return R.string.practice_terminal_line;
            case DRAG_GAP: return R.string.practice_gap_line;
            case DONE: return R.string.practice_done_line;
            default: return R.string.practice_wait_line;
        }
    }

    @StringRes
    private static int swipeTitle(@NonNull Way way) {
        switch (way) {
            case UP: return R.string.practice_swipe_up;
            case DOWN: return R.string.practice_swipe_down;
            case LEFT: return R.string.practice_swipe_left;
            default: return R.string.practice_swipe_right;
        }
    }

    /** The way a finger goes for {@code say}, as this launcher's swipes are set. */
    @NonNull
    private Way wayOf(@NonNull Practice.Say say) {
        TilingDesktop desktop = mLauncher.desktop();
        boolean beside = beside();
        Dir step;
        switch (say) {
            case TERMINALS: step = beside ? Dir.RIGHT : Dir.DOWN; break;
            case HOME: step = beside ? Dir.LEFT : Dir.UP; break;
            case BACK_UP: step = Dir.UP; break;
            case NEXT_WINDOW: step = desktop != null && windowInFront(desktop) > 0 ? Dir.LEFT : Dir.RIGHT; break;
            case DRAG_GAP: return mAim.width() > mAim.height() ? Way.DOWN : Way.RIGHT;
            default: return Way.NONE;
        }
        for (Dir way : Dir.values())
            if (way != Dir.NONE && DockSwipePolicy.step(way, mLauncher.swipesFollow()) == step) return Way.valueOf(way.name());
        return Way.NONE;
    }

    /** Whether the Workspaces stand beside Home here, not under it. */
    private boolean beside() {
        TilingDesktop desktop = mLauncher.desktop();
        return desktop != null && desktop.stackAxis().sideways();
    }

    /** Where on the screen {@code say} is done; false when that is not in view. */
    private boolean where(@NonNull Practice.Say say, @NonNull Rect out) {
        TilingDesktop desktop = mLauncher.desktop();
        ControlBar dock = mLauncher.dock();
        Run run = sRun;
        if (desktop == null || dock == null || run == null) return false;
        switch (say) {
            case OVERVIEW: return dock.buttonInWindow(OVERVIEW, out);
            case NEW_TERMINAL: return dock.buttonInWindow(NEW_TERMINAL, out);
            case PICK_WINDOW:
                return run.windows != null
                    && mLauncher.overview().cardInWindow(run.windows.panes[PracticePrograms.CALENDAR], out);
            case DRAG_GAP: return desktop.gapInWindow(out);
            case WAIT:
            case DONE: return false;
            default: {
                View bar = dock.view();
                if (!bar.isShown() || bar.getWidth() == 0) return false;
                int[] at = new int[2];
                bar.getLocationInWindow(at);
                out.set(at[0], at[1], at[0] + bar.getWidth(), at[1] + bar.getHeight());
                return true;
            }
        }
    }

    private void hint() {
        PracticeView view = mView;
        Run run = sRun;
        if (view == null || run == null || run.practice == null || view.isShowing()) return;
        Practice.Say say = run.practice.say();
        if (where(say, mAim)) view.show(mAim, wayOf(say), 2, null);
    }

    /** Show me: the finger makes the move, and the launcher makes it with it. */
    private void showMe() {
        PracticeView view = mView;
        Run run = sRun;
        if (view == null || run == null || run.practice == null) return;
        mHandler.removeCallbacks(mHint);
        Practice practice = run.practice;
        Practice.Say say = practice.say();
        Runnable move = () -> {
            if (sRun == run && practice.say() == say) make(practice, say);
        };
        if (where(say, mAim)) view.show(mAim, wayOf(say), 1, move);
        else move.run();
    }

    private void make(@NonNull Practice practice, @NonNull Practice.Say say) {
        TilingDesktop desktop = mLauncher.desktop();
        Run run = sRun;
        if (desktop == null || run == null) return;
        switch (say) {
            case TERMINALS:
            case BACK_UP: desktop.goTo(Place.workspace(numberOf(desktop, run))); break;
            case NEXT_WINDOW:
                desktop.run(windowInFront(desktop) > 0 ? TilingInput.Command.WINDOW_PREVIOUS : TilingInput.Command.WINDOW_NEXT);
                break;
            case OVERVIEW: mLauncher.overview().open(); break;
            case PICK_WINDOW:
                mLauncher.overview().close();
                if (run.windows != null) desktop.focusPane(run.windows.panes[PracticePrograms.CALENDAR]);
                break;
            case NEW_TERMINAL: desktop.run(TilingInput.Command.NEW_PANE); break;
            case DRAG_GAP:
                desktop.run(mAim.width() > mAim.height() ? TilingInput.Command.HEIGHT_INCREASE
                    : TilingInput.Command.WIDTH_INCREASE);
                practice.shown();
                break;
            case HOME: desktop.home(); break;
            default: break;
        }
    }
}
