package com.termux.app.controlbar;

import android.content.Context;
import android.graphics.RectF;
import android.graphics.drawable.Drawable;
import android.view.View;
import android.view.ViewGroup;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.termux.R;
import com.termux.app.tiling.Place;
import com.termux.app.tiling.TilingInput;
import com.termux.app.tiling.TilingPane;
import com.termux.app.tiling.desktop.TilingDesktop;

import com.termux.app.controlbar.dock.DockAct;
import com.termux.app.controlbar.dock.DockItem;
import com.termux.app.controlbar.dock.DockLayout;
import com.termux.app.controlbar.dock.PinnedLook;
import com.termux.app.controlbar.dock.DockLayoutKind;
import com.termux.app.controlbar.dock.DockLayouts;
import com.termux.app.controlbar.dock.DockRow;
import com.termux.app.controlbar.dock.editor.DockEditorStage;
import com.termux.app.terminal.extrakeys.ExtraKeyModifiers;
import com.termux.app.launcher.model.LauncherAppEntry;
import com.termux.app.window.AtOnce;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * The control bar (#424, ADR 0038): one glass card at the bottom of every
 * place. It reads the place in front from the tiling desktop ({@link TilingDesktop.FrontListener})
 * and Home's pages from the activity, turns them into rows ({@link ControlBarRows}) and hands them
 * to its view; a touch on the view comes back here and goes to the desktop or the activity.
 *
 * <p>The reading slot ({@link ReadingSlot}) is wired by {@link #attachReadings}: a tap or a hold on a
 * reading opens {@link ReadingCardView}.
 *
 * <p>A hold on the place badge opens the Workspace's menu ({@link WorkspaceMenu}, #420); a held
 * button says what it does ({@link DockHintCard}); a hold on the bar's empty room opens Overview.
 *
 * <p>A held mark opens that pane's menu ({@link PaneMenu}, {@link PaneMenuView}, #425), as
 * the Pane menu tool does for the focused pane; the pane is focused first, so the menu is
 * about the pane in front. Dragging a held mark along the bar reorders the panes; Overview moves
 * a pane to another Workspace.
 *
 * <p>Not here yet: navigation mode (#433), search's own sheet (#435). The navigation tool does
 * nothing until then; search opens the command palette. A Linux app has no touchpad yet, so its
 * Mouse mode changes nothing.
 */
public final class ControlBar implements TilingDesktop.FrontListener, ControlBarView.Listener {

    /** What the bar reads of and asks of the tiling desktop ({@link #of(TilingDesktop)}). */
    public interface Desktop {
        void setFrontListener(@Nullable TilingDesktop.FrontListener listener);

        @NonNull Place front();

        @NonNull List<TilingPane> frontPanes();

        @Nullable TilingPane frontMainPane();

        long frontFocusedPaneId();


        /** The windows of the Workspace in front, as its miniatures draw them; empty on Home. */
        @NonNull default List<com.termux.app.tiling.Windows.Shape> frontWindows() {
            return java.util.Collections.emptyList();
        }

        /** The minimised panes of the place in front, Home's page shown included: each waits as a pill. */
        @NonNull default List<TilingPane> frontMinimised() {
            return java.util.Collections.emptyList();
        }

        /** The colour pane {@code paneId} wears, its titlebar pill's ({@link com.termux.app.tiling.PaneHues}). */
        default int hueColour(long paneId) {
            return 0;
        }

        /**
         * Names the window of the Workspace in front that holds pane {@code pane},
         * blank to clear; false when no window holds it any more.
         */
        default boolean renameFrontWindow(long pane, @Nullable String name) {
            return false;
        }

        /** Closes every pane and tab of the front Workspace's window holding {@code pane}; false when none does. */
        default boolean closeFrontWindow(long pane) {
            return false;
        }

        /** Pane {@code paneId}'s own icon (a Linux app's), white on clear for tinting; null for its kind's glyph. */
        @Nullable
        default android.graphics.Bitmap paneIcon(long paneId) {
            return null;
        }

        /** The name {@code pane} goes by on its window's mark: a Linux app's name; its own name otherwise. */
        @Nullable
        default String markName(@NonNull TilingPane pane) {
            return pane.name();
        }

        /** The Display place's level (ADR 0055), 0 for none: the bar names the Workspaces around it. */
        default int displayLevel() {
            return 0;
        }

        /** The name of the Workspace in front; null on Home or while it has none. */
        @Nullable default String frontName() {
            return null;
        }

        /** Pane {@code paneId}'s state (#488), which its pip wears. */
        @NonNull default com.termux.app.terminal.WindowStateMark paneMark(long paneId) {
            return com.termux.app.terminal.WindowStateMark.NONE;
        }

        /**
         * Every Workspace that exists, the one in front included, in number order, each with the
         * most urgent state its panes wear: the Workspaces capsule's numbers. Empty for none.
         */
        @NonNull default List<ControlBarFront.Workspace> workspaces() {
            return java.util.Collections.emptyList();
        }

        /** Goes to Workspace {@code number}; false when there is none. */
        default boolean goToWorkspace(int number) {
            return false;
        }

        /**
         * Every pane's tab (#487) of the Workspace in front while Fold panes into tabs folds it,
         * the focused pane's marked; empty otherwise.
         */
        @NonNull default List<ControlBarFront.FoldTab> frontFoldTabs() {
            return java.util.Collections.emptyList();
        }

        boolean focusPane(long paneId);

        void split();

        void newTerminal();

        /** The pane in front's own keyboard; false when it has none (a shell, Home). */
        boolean toggleFrontKeyboard();

        /** The pane in front's mouse mode; false when it has none. */
        boolean toggleFrontMouseMode();

        /** Whether the pane in focus of the Workspace in front is full screen (#426). */
        boolean frontFullScreen();

        /** Ends or starts full screen for the pane in focus of the Workspace in front; false when nothing changed. */
        boolean setFrontFullScreen(boolean fullScreen);

        /** Whether the Workspace in front tiles automatically (ADR 0050); true on Home. */
        default boolean frontAutoTile() {
            return true;
        }

        /** Turns the Workspace in front's Auto tile on or off; false when nothing changed. */
        default boolean setFrontAutoTile(boolean on) {
            return false;
        }

        /** Whether the panes of the Workspace in front always fit (ADR 0069); true on Home. */
        default boolean frontFitPanes() {
            return true;
        }

        /** Turns the Workspace in front's Fit panes on or off; false when nothing changed. */
        default boolean setFrontFitPanes(boolean on) {
            return false;
        }

        /** Who the Workspace in front is, across renumbering; 0 on Home. */
        default long frontUid() {
            return Math.max(0, front().workspaceNumber());
        }

        /** What Split ({@code otherWay}: Split the other way) would do now. */
        @NonNull default com.termux.app.tiling.SplitOutcome splitOutcome(boolean otherWay) {
            return com.termux.app.tiling.SplitOutcome.BESIDE;
        }

        /** What Float, Pop out, Maximise or Full screen would do now to the pane in front. */
        @NonNull default com.termux.app.tiling.PaneOutcome paneOutcome(
            @NonNull com.termux.app.tiling.TilingInput.Command command) {
            return com.termux.app.tiling.PaneOutcome.DOES;
        }

        /** Whether navigation mode is on only while a pane is carried by its tab. */
        default boolean isNavigatingToCarry() {
            return false;
        }

        /** Asks for a name and saves the Workspace in front (#431). */
        default void saveFront() {
        }

        /** What a held mark's pane menu does to a pane (#425); null for none. */
        @Nullable
        default PaneActions paneActions() {
            return null;
        }

        /** Whether navigation mode is on (#433): the four-arrow button is lit while it is. */
        default boolean isNavigating() {
            return false;
        }

        /** Whether Workspace Trackpad mode is on: the Mouse tool is lit while it is. */
        default boolean isTrackpadOn() {
            return false;
        }

        /** The four-arrow button: navigation mode on, or off again. */
        default void toggleNavigation() {
        }

        /** Whether there is a place {@code step} (-1 up, 1 down) from the one in front. */
        default boolean canStepPlace(int step) {
            return false;
        }

        /** Whether the places stand side by side (Workspaces beside Home). */
        default boolean placesSideways() {
            return false;
        }

        /** The first level of the places (Home is 0), 1 without a Home; what the Workspaces reel lists first. */
        default int placeFirst() {
            return 0;
        }

        /** The last level of the places: the last Workspace there is to go to. */
        default int placeLast() {
            return 0;
        }

        /** Goes to {@code level} (Home is 0, else a Workspace by number); false when there is no such place. */
        default boolean goToLevel(int level) {
            return false;
        }

        /** Goes to the place {@code step} from the one in front; false when there is none. */
        default boolean stepPlace(int step) {
            return false;
        }
    }

    /** What a held mark's pane menu and drag do to pane {@code paneId} (#425). */
    public interface PaneActions {
        /** The pane's menu as the stack stands; null when there is no such pane. */
        @Nullable PaneMenu.Subject menuOf(long paneId);

        /** Floats a tile or tiles a Float (the pane is focused first). */
        boolean toggleFloat(long paneId);

        /** Pins a Float to every Workspace, or unpins it (the pane is focused first). */
        boolean togglePin(long paneId);

        /** Full screen for the pane (focused first), or back. */
        boolean setFullScreen(long paneId, boolean fullScreen);

        boolean setMinimised(long paneId, boolean minimised);

        boolean toggleMaximised(long paneId);

        /** Puts out the pane's Scale control. */
        boolean showScale(long paneId);

        boolean moveTo(long paneId, @NonNull Place place);

        /** Closes the pane as the Close key does, asking first when its shell runs a program. */
        void close(long paneId);

        /** The pane takes {@code targetId}'s slot in its Workspace (a mark dragged onto another's). */
        boolean reorder(long paneId, long targetId);

        /** Splits the pane with a new terminal, side by side or stacked (the pane is focused first). */
        default boolean split(long paneId, boolean beside) {
            return false;
        }

        /** The pane's program keeps sideways swipes, or gives them back to the row. */
        default void setSwipesToProgram(long paneId, boolean toProgram) {}

        /** Asks for the pane's name and gives it. */
        default void rename(long paneId) {}

        /** Pane {@code paneId}'s card opened ({@code open}) or closed: its pill wears the accent while it is open. */
        default void cardShown(long paneId, boolean open) {}

        /** The moves a drag makes for pane {@code paneId}, each only where it acts ({@link TilingDesktop#paneMoves}). */
        @NonNull
        default List<com.termux.app.tiling.desktop.PaneMove> moves(long paneId) {
            return java.util.Collections.emptyList();
        }

        /** Runs {@code move} on pane {@code paneId} ({@link TilingDesktop#runPaneMove}); true when it acted. */
        default boolean runMove(long paneId, @NonNull com.termux.app.tiling.desktop.PaneMove move) {
            return false;
        }
    }

    /** The tiling desktop's own answers for a pane's card. */
    @NonNull
    public static PaneActions paneActionsOf(@NonNull TilingDesktop desktop) {
        return new PaneActions() {
            @Nullable @Override public PaneMenu.Subject menuOf(long paneId) {
                return PaneMenu.subjectOf(desktop.snapshot(), paneId, desktop.paneTakesScale(paneId),
                    desktop.swipesToProgram(paneId) != null);
            }
            @Override public boolean toggleFloat(long paneId) {
                return desktop.focusPane(paneId) && desktop.toggleFrontFloat();
            }
            @Override public boolean togglePin(long paneId) {
                return desktop.focusPane(paneId) && desktop.toggleFrontPin();
            }
            @Override public boolean setFullScreen(long paneId, boolean fullScreen) {
                return desktop.focusPane(paneId) && desktop.setFrontFullScreen(fullScreen);
            }
            @Override public boolean setMinimised(long paneId, boolean minimised) {
                return desktop.setPaneMinimised(paneId, minimised);
            }
            @Override public boolean toggleMaximised(long paneId) {
                return desktop.focusPane(paneId) && desktop.togglePaneMaximised(paneId);
            }
            @Override public boolean showScale(long paneId) {
                return desktop.focusPane(paneId) && desktop.showPaneScale(paneId);
            }
            @Override public boolean moveTo(long paneId, @NonNull Place place) {
                return desktop.movePane(paneId, place);
            }
            @Override public void close(long paneId) {
                desktop.closePaneAsked(paneId);
            }
            @Override public boolean reorder(long paneId, long targetId) {
                return desktop.reorderPane(paneId, targetId);
            }
            @Override public boolean split(long paneId, boolean beside) {
                return desktop.focusPane(paneId) && desktop.splitFocused(beside);
            }
            @Override public void setSwipesToProgram(long paneId, boolean toProgram) {
                desktop.setSwipesToProgram(paneId, toProgram);
            }
            @Override public void rename(long paneId) {
                desktop.renamePaneAsked(paneId);
            }
            @Override public void cardShown(long paneId, boolean open) {
                desktop.setPaneCardOpen(paneId, open);
            }
            @NonNull @Override public List<com.termux.app.tiling.desktop.PaneMove> moves(long paneId) {
                return desktop.paneMoves(paneId);
            }
            @Override public boolean runMove(long paneId, @NonNull com.termux.app.tiling.desktop.PaneMove move) {
                return desktop.runPaneMove(paneId, move);
            }
        };
    }

    /** The tiling desktop as the bar reads it; the Workspace menu's Save runs {@code saveFront}. */
    @NonNull
    public static Desktop of(@NonNull TilingDesktop desktop, @NonNull Runnable saveFront) {
        return new Desktop() {
            @Override public void setFrontListener(@Nullable TilingDesktop.FrontListener listener) {
                desktop.setFrontListener(listener);
            }
            @NonNull @Override public Place front() { return desktop.front(); }
            @NonNull @Override public List<TilingPane> frontPanes() { return desktop.frontPanes(); }
            @Nullable @Override public TilingPane frontMainPane() { return desktop.frontMainPane(); }
            @Override public long frontFocusedPaneId() { return desktop.frontFocusedPaneId(); }
            @Nullable @Override public String frontName() { return desktop.frontName(); }
            @Override public int displayLevel() { return desktop.displayPlaceNumber(); }
            @NonNull @Override public List<com.termux.app.tiling.Windows.Shape> frontWindows() { return desktop.frontWindows(); }
            @NonNull @Override public List<TilingPane> frontMinimised() { return desktop.frontMinimised(); }
            @Override public int hueColour(long paneId) { return desktop.hueColour(paneId); }
            @Override public boolean renameFrontWindow(long pane, @Nullable String name) { return desktop.renameFrontWindow(pane, name); }
            @Override public boolean closeFrontWindow(long pane) { return desktop.closeFrontWindow(pane); }
            @Nullable @Override public android.graphics.Bitmap paneIcon(long paneId) { return desktop.paneIcon(paneId); }
            @Nullable @Override public String markName(@NonNull TilingPane pane) { return desktop.markName(pane); }
            @NonNull @Override public com.termux.app.terminal.WindowStateMark paneMark(long paneId) {
                return desktop.paneMark(paneId);
            }
            @NonNull @Override public List<ControlBarFront.Workspace> workspaces() { return workspacesOf(desktop); }
            @Override public boolean goToWorkspace(int number) {
                return number >= 1 && desktop.goTo(Place.workspace(number));
            }
            @NonNull @Override public List<ControlBarFront.FoldTab> frontFoldTabs() {
                List<com.termux.app.tiling.KeyboardFold.Tab> tabs = desktop.frontFoldTabs();
                if (tabs.isEmpty()) return java.util.Collections.emptyList();
                java.util.Map<Long, TilingPane> byId = new java.util.HashMap<>();
                for (TilingPane pane : desktop.frontPanes()) byId.put(pane.id(), pane);
                List<ControlBarFront.FoldTab> out = new ArrayList<>(tabs.size());
                for (com.termux.app.tiling.KeyboardFold.Tab tab : tabs) {
                    TilingPane pane = byId.get(tab.paneId);
                    if (pane == null) continue;
                    out.add(new ControlBarFront.FoldTab(tab.paneId, tab.number, pane.kind(),
                        desktop.foldTabName(tab.paneId), desktop.paneMark(tab.paneId), tab.focused));
                }
                return out;
            }
            @Override public boolean focusPane(long paneId) { return desktop.focusPane(paneId); }
            @Override public void split() { desktop.split(); }
            @Override public void newTerminal() { desktop.run(TilingInput.Command.NEW_PANE); }
            @Override public boolean toggleFrontKeyboard() { return desktop.toggleFrontKeyboard(); }
            @Override public boolean toggleFrontMouseMode() { return desktop.toggleFrontMouseMode(); }
            @Override public boolean frontFullScreen() { return desktop.frontFullScreen(); }
            @Override public boolean setFrontFullScreen(boolean fullScreen) {
                return desktop.setFrontFullScreen(fullScreen);
            }

            @Override public boolean frontAutoTile() {
                int number = desktop.front().workspaceNumber();
                return number < 1 || desktop.isAutoTile(number);
            }
            @Override public boolean setFrontAutoTile(boolean on) {
                int number = desktop.front().workspaceNumber();
                return number >= 1 && desktop.setAutoTile(number, on);
            }
            @Override public boolean frontFitPanes() {
                int number = desktop.front().workspaceNumber();
                return number < 1 || desktop.isFitPanes(number);
            }
            @Override public boolean setFrontFitPanes(boolean on) {
                int number = desktop.front().workspaceNumber();
                return number >= 1 && desktop.setFitPanes(number, on);
            }
            @Override public long frontUid() { return desktop.frontUid(); }
            @NonNull @Override public com.termux.app.tiling.SplitOutcome splitOutcome(boolean otherWay) {
                return desktop.splitOutcome(otherWay);
            }
            @NonNull @Override public com.termux.app.tiling.PaneOutcome paneOutcome(
                @NonNull com.termux.app.tiling.TilingInput.Command command) {
                return desktop.paneOutcome(command);
            }
            @Override public boolean isNavigatingToCarry() { return desktop.isNavigatingToCarry(); }
            @Override public void saveFront() { saveFront.run(); }
            @Override public boolean isNavigating() { return desktop.isNavigating(); }
            @Override public boolean isTrackpadOn() { return desktop.isTrackpadOn(); }
            @Override public void toggleNavigation() { desktop.toggleNavigation(); }
            @Override public boolean canStepPlace(int step) { return desktop.canStepPlace(step); }
            @Override public boolean placesSideways() { return desktop.stackAxis().sideways(); }
            @Override public boolean stepPlace(int step) { return desktop.stepPlaceAsked(step); }
            @Override public int placeFirst() { return desktop.firstLevel(); }
            @Override public int placeLast() { return desktop.lastLevel(); }
            @Override public boolean goToLevel(int level) { return desktop.goToLevel(level); }

            @NonNull private final PaneActions mActions = paneActionsOf(desktop);
            @NonNull @Override public PaneActions paneActions() { return mActions; }
        };
    }

    /**
     * Every Workspace of {@code desktop} that holds a pane, and the one in front, in number order,
     * each with the most urgent state its panes wear (#488).
     */
    @NonNull
    static List<ControlBarFront.Workspace> workspacesOf(@NonNull TilingDesktop desktop) {
        int count = desktop.workspaceCount();
        Place front = desktop.front();
        int frontNumber = front.isHome() ? 0 : front.workspaceNumber();
        com.termux.app.terminal.WindowStateMark[] states = new com.termux.app.terminal.WindowStateMark[count + 1];
        for (TilingPane pane : desktop.panes()) {
            com.termux.app.terminal.WindowStateMark mark = desktop.paneMark(pane.id());
            if (mark == com.termux.app.terminal.WindowStateMark.NONE) continue;
            Place place = desktop.placeOfPane(pane.id());
            if (place == null || place.isHome()) continue;
            int number = place.workspaceNumber();
            if (number < 1 || number > count) continue;
            states[number] = states[number] == null ? mark
                : com.termux.app.terminal.WindowStateMark.fold(states[number], mark);
        }
        List<ControlBarFront.Workspace> out = new ArrayList<>(count);
        for (int number = 1; number <= count; number++) {
            // The waiting (empty) Workspace shows only while it is the one in front; the Display
            // place is no Workspace and never shows.
            if (number != frontNumber && !desktop.workspaceHolds(number, false)) continue;
            int shown = desktop.shownNumber(number);
            if (shown <= 0) continue;
            out.add(new ControlBarFront.Workspace(number, states[number] == null
                ? com.termux.app.terminal.WindowStateMark.NONE : states[number], shown));
        }
        return out;
    }

    /** What the bar needs from the activity; at most a handful of methods. */
    public interface Host {
        /** How many Home pages there are. */
        int homePageCount();

        /** Which Home page is in front, from 0. */
        int homePageInFront();

        /** Turns Home to page {@code page}. */
        void showHomePage(int page);

        /**
         * Home's pinned apps, in order, for the bar's own drawing and spoken labels; they open and
         * hold by their index here.
         */
        @NonNull List<ControlBarView.PinnedApp> pinnedApps();

        /** Opens pinned app {@code index}. */
        void openPinnedApp(int index);

        /** Holds pinned app {@code index}: its notifications and actions, anchored to the held icon, {@code anchor}. */
        void holdPinnedApp(int index, @NonNull View anchor);

        /**
         * Who hears the keyboard's handle and peek card ({@link KeyboardHandle}): up shows the
         * launcher's keyboard, down puts it away and keeps it down; a drag moves it with the
         * finger where it can (#490). Asked on each touch.
         */
        @NonNull default KeyboardHandle.Listener keyboardHandle() { return KeyboardHandle.Listener.NONE; }

        /** Opens search. */
        void openSearch();

        /** Opens the drawer sheet. */
        void openDrawer();

        /** Whether Home's row holds the Drawer item. */
        boolean drawerToolShown();

        /** The bar's glass at {@code radiusPx} for {@code anchor}: Trmx's control-bar look. */
        @Nullable Drawable glass(float radiusPx, @NonNull View anchor);
        /** Trmx's corner radius, in px. */
        float cornerRadiusPx();

        /** The ink for marks and tools on the bar's glass. */
        int ink();

        /** The scheme's accent, for what is lit. */
        int accent();

        /** Opens Overview (#430). */
        void openOverview();
    }

    /** Makes Overview ready: run as a finger comes down where a tap opens it. */
    @NonNull private Runnable mOverviewAhead = () -> { };

    public void setOverviewAhead(@NonNull Runnable prepare) {
        mOverviewAhead = prepare;
    }

    /** Whether the weather waits for the phone's location to be allowed, and what asks for it. */
    @NonNull private java.util.function.BooleanSupplier mWeatherNeedsLocation = () -> false;
    @NonNull private Runnable mWeatherLocationAsk = () -> { };

    /** The Weather tab offers the location while {@code needed}; its button runs {@code ask}. */
    public void setWeatherLocation(@NonNull java.util.function.BooleanSupplier needed, @NonNull Runnable ask) {
        mWeatherNeedsLocation = needed;
        mWeatherLocationAsk = ask;
    }

    /**
     * Who opens what the Dock's Notifications item was tapped on: the notification's key, or null
     * for the notifications themselves. Null: a tap does nothing.
     */
    @Nullable private java.util.function.Consumer<String> mNotificationsOpener;

    public void setNotificationsOpener(@Nullable java.util.function.Consumer<String> opener) {
        mNotificationsOpener = opener;
    }

    /**
     * The keyboard key's own toggle (the terminal's: the launcher's keyboard, or the phone's own
     * when that is chosen), for the Dock's Keyboard when the pane in front does not take it.
     * Null: such a tap does nothing.
     */
    @Nullable private Runnable mKeyboardToggle;

    public void setKeyboardToggle(@Nullable Runnable toggle) {
        mKeyboardToggle = toggle;
    }

    private void openNotifications(@Nullable String key) {
        if (mNotificationsOpener != null) mNotificationsOpener.accept(key);
    }

    /** What the bar tells the activity about full screen (#426), and asks of it. */
    public interface FullScreenHost {
        /** The bar's full-screen state changed: the Workspaces are laid out against it again. */
        void onFullScreenChanged(boolean fullScreen);

        /** Whether moves jump rather than slide. */
        boolean reducedMotion();

        /** The gap between the bar's place and the launcher's keyboard under it, px; -1: no keyboard hides the bar. */
        default int keyboardGapPx() {
            return -1;
        }

        /** The bar has come out from under the launcher's keyboard, or gone under it: the keys are dressed for what stands on them. */
        default void onKeyboardPassed() {
        }

        /** How far a rail goes from its place to be off the screen, px; to the left below 0, 0 for none. */
        default int railAwayPx() {
            return 0;
        }

        /** Whether a surface the bar opened that the bar does not know to close is up (the pinned app's menu). */
        boolean surfaceOpen();
    }

    /** What a first-run hint (#443) learns from the bar; set only under the Trmx desktop. */
    public interface GestureWatch {
        /** A Dock button was held and said what it does. */
        void onButtonHint();

        /** A finger slid along the marks to another one. */
        void onMarksSlid();

        /** The place in front, or the pages, changed. */
        void onFrontChanged();

        /** A tap on a Workspace's number did what a swipe on the Dock does, {@code up} the way it goes. */
        default void onPlaceTapped(boolean up) {
        }

        /** A swipe went up or down through the places. */
        default void onPlaceSwiped() {
        }

        /** A sheet of the bar (quick reply, a pane's menu, a reading's card) came up. */
        default void onSheetOpened() {
        }

        /** {@link ControlBar#isRoomAboveTaken} changed. */
        default void onRoomAboveChanged() {
        }
    }

    private void sheetOpened() {
        if (mWatch != null) mWatch.onSheetOpened();
    }

    @Nullable private GestureWatch mWatch;
    /** Navigation mode as the bar last saw it, so its hint hears when it comes or goes. */
    private boolean mNavigatingSeen;
    private boolean mTrackpadSeen;

    /** Whoever learns the bar's gestures for the hints; null for none. */
    public void setGestureWatch(@Nullable GestureWatch watch) {
        mWatch = watch;
    }

    /**
     * Asks for a name in the launcher's own rename field, typed with the in-app keyboard, clear of
     * the bar ({@code inWindow}, window coordinates), starting from {@code current}; {@code named}
     * takes what was chosen (blank to clear). False when no in-app keyboard can serve it.
     */
    public interface NameAsker {
        boolean ask(@Nullable String current, @NonNull java.util.function.Supplier<android.graphics.Rect> inWindow,
                    @NonNull java.util.function.Consumer<String> named);
    }

    /** The rename field a window's Rename uses; null offers no rename. */
    public void setNameAsker(@Nullable NameAsker asker) {
        mNameAsker = asker;
    }

    @Nullable private NameAsker mNameAsker;

    /**
     * The AI page left of Home 1 (ADR 0043) as Home's pages pill shows it: the Assistant mark
     * before 1 while it shows, lit while it is in front (#485). The next front change shows it.
     */
    public void setAiPage(@NonNull com.termux.app.page.AiPageReach aiPage) {
        mAiPage = aiPage;
    }

    @NonNull private com.termux.app.page.AiPageReach mAiPage = com.termux.app.page.AiPageReach.NONE;

    /** How many marks the bar shows now. */
    public int markCount() {
        ControlBarRows rows = mRows;
        return rows == null ? 0 : rows.marks.size();
    }

    /** Whether Home is the place in front. */
    public boolean homeInFront() {
        ControlBarRows rows = mRows;
        return rows != null && rows.home;
    }

    /**
     * Whether the desktop has Home in front, which it says before the bar's rows do: a front
     * change leaves or enters full screen ({@link #onFrontChanged}) before the rows follow.
     */
    public boolean desktopHomeInFront() {
        return mDesktop.front().isHome();
    }

    /** The place whose thickness the bar stands in: Home's, or a Workspace's. */
    @NonNull
    public ControlBarPlacement.Place place() {
        return ControlBarPlacement.Place.of(homeInFront());
    }

    /** How long the raising bar takes to come up, in ms (no repainting beyond it). */
    static final long RAISE_MS = 160L;

    @NonNull private final Host mHost;
    @NonNull private final Desktop mDesktop;
    @NonNull private final ControlBarView mView;
    /** The App deck as the dock: apps carried onto it, and its pins lifted off it. */
    @NonNull private final DeckCarry mDeckCarry;
    @Nullable private ControlBarRows mRows;
    /** The tools each place has stored (#452); null leaves the bar's own lists. */
    @Nullable private ControlBarRows.StoredTools mStoredTools;
    /** Whether the bar is out of sight (full screen, #426) and whether edit mode brought it up. */
    @NonNull private ControlBarPlacement.FlushEdge mFlush = ControlBarPlacement.FlushEdge.NONE;
    /** The most the card runs on below the bar ({@link #setFoot}): how far its glass is laid past. */
    private int mFootReachPx;
    /** Full screen (#426): the bar, a handle, or the bar raised over the pane. */
    @NonNull private final FullScreenBar mFull = new FullScreenBar();
    /** Edit mode brought a hidden bar up for as long as its card is open (#452). */
    private boolean mRaised;
    @NonNull private final FullScreenHandleView mHandle;
    /** The minimised panes' pills above the bar ({@link MinimisedPills}), added to the pages host. */
    @NonNull private final MinimisedPillsView mPills;
    /** Runs when the pills came or went: the row takes its place over the bar. */
    @Nullable private Runnable mPillsListener;
    /** The keyboard's peek card: on a Workspace with the keyboard down. */
    @NonNull private final KeyboardPeekView mKeyboardPeek;
    /** Whether the keyboard's handle stands here: a Workspace under a bar that rides the keyboard. */
    private boolean mKeyboardHandleShown;
    /** Whether Home is in front, whose keyboard wears the handle while it is up and leaves no card. */
    private boolean mHomeKeyboardHandle;
    /** Whether the peek card owns the strip on the stack's ride ({@link KeyboardHandle#peekOwnsStrip}). */
    private boolean mPeekOwns = true;
    /** Whether the keyboard is down or moving, so the card may own the strip on a frame: it keeps its glass. */
    private boolean mPeekRides = true;
    /** Whether the card wears its glass now (its glass service entry held). */
    private boolean mPeekGlassWorn;
    /** The card's size its glass was cut for: a new size cuts it again, the same size does not. */
    private int mPeekWornWidth;
    private int mPeekWornHeight;
    /** The keyboard's glass top the card stands for while it owns the strip, px ({@link KeyboardHandle#glassCutPx}). */
    private int mPeekGlassCutPx;
    /** How much of the card's foot draws on this frame, px up from the screen's edge ({@link KeyboardHandle#peekFootDrawnPx}). */
    private int mPeekFootDrawnPx;
    /** The handle in the keyboard's own glass, paired with the card: one press, one cut. */
    @Nullable private KeyboardGrip mGrip;
    @Nullable private FullScreenHost mFullScreenHost;
    @Nullable private android.animation.ValueAnimator mRaiseAnimation;
    /** How far below its place the raising bar stands now, in px. */
    private float mRaiseOffsetPx;
    private float mRideTyPx;
    @NonNull private final android.os.Handler mHandler = new android.os.Handler(android.os.Looper.getMainLooper());
    /** The Workspace menu, opened from the raised bar, is up. */
    private boolean mMenuOpen;
    @NonNull private final Runnable mIdle = () -> {
        // What the raised bar opened keeps it up; the time starts again when that closes.
        if (keepsRaised()) {
            scheduleIdle();
            return;
        }
        dropRaised(mFull.idle());
    };
    @Nullable private ReadingSlot mReadings;
    @Nullable private ReadingCardView mReadingCard;
    /** The top status bar (#492), once {@link #attachTopBar} gave it a layer; status stands there in Top. */
    /**
     * The top spot: a second view of this Dock showing the layout's top row under Android's status
     * bar ({@link ControlBarView#topSpot}); null before {@link #attachTopBar}.
     */
    @Nullable private ControlBarView mTopBar;
    /**
     * What both views read, written once here: a value for the Dock and the top spot is a slot of
     * the feed, and a top spot attached late takes every slot as it stands now.
     */
    @NonNull private final DockFeed mFeed;
    /** Where status stands ({@link StatusPlacement}); the slot's answers go to the dock or the top bar by it. */
    /** The reading slot's last answer, handed again to whichever bar shows status after a move. */
    private boolean mSlotShown;
    @Nullable private Switcher mSwitcher;
    @Nullable private QuickReply mQuickReply;
    /** The mark last held, whose pane a carry up moves; -1 for none. */
    private int mHeldMark = -1;
    @Nullable private PaneMenuView mPaneMenu;
    /** A window's card (Rename, Close), from a hold on its Dock mark. */
    @NonNull private final PillCapsule mWindowCard = new PillCapsule();
    /** The pane the open menu is for, or -1. */
    private long mMenuPane = -1L;
    @Nullable private com.termux.app.azrail.AzRail mAzRail;

    public ControlBar(@NonNull Context context, @NonNull Host host, @NonNull Desktop desktop) {
        mHost = host;
        mDesktop = desktop;
        mView = new ControlBarView(context, this);
        // An item's room follows the screen's width: a rotation or a fold re-reads which sources its form needs.
        mView.setOnConfiguration(this::syncStatusItems);
        mFolderBar = mView;
        mTopInkSource = host::ink;
        mFeed = new DockFeed(() -> new DockFeed.Inks(mHost.ink(), mTopInkSource.getAsInt(), mHost.accent()),
            () -> new DockFeed.Tints(mTintSource.getAsInt(), mTopTintSource.getAsInt()),
            this::keysHaveTarget, this::litTools, this::modes);
        mFeed.add(mView);
        // A Linux app's window mark wears the app's own icon, as its pane's tab does.
        mFeed.paneIcons.set(mDesktop::paneIcon);
        // What the views read before anything is written: the Dock's own defaults.
        mFeed.displayOpen.keep(true);
        mFeed.clockFace.keep(com.termux.shared.termux.settings.preferences.TermuxPreferenceConstants.TERMUX_APP.DEFAULT_VALUE_TRMX_DOCK_CLOCK_FACE);
        mFeed.navigationLook.keep(com.termux.shared.termux.settings.preferences.TermuxPreferenceConstants.TERMUX_APP.DEFAULT_VALUE_TRMX_DOCK_NAVIGATION_LOOK);
        mFeed.notes.keep(DockNotes.EMPTY);
        mFeed.dockWeather.keep(DockWeather.NONE);
        mDeckCarry = new DeckCarry(mView, this::refreshPinnedApps, mDropTargetPlace);
        mView.setFrequentTiles(this::frequentTile);
        mHandle = new FullScreenHandleView(context, this::onHandleRaise);
        // A pill brings its pane back: focusing a minimised pane shows it, on Home's page too.
        mPills = new MinimisedPillsView(context, mDesktop::focusPane);
        mKeyboardPeek = new KeyboardPeekView(context, new KeyboardHandle.Listener() {
            @Override public void onSwiped(@NonNull KeyboardHandle.Swipe swipe) {
                mHost.keyboardHandle().onSwiped(swipe);
            }
            @Override public int onDragBegin(boolean opening) {
                return mHost.keyboardHandle().onDragBegin(opening);
            }
            @Override public void onDrag(float dyPx) {
                mHost.keyboardHandle().onDrag(dyPx);
            }
            @Override public void onDragEnd(float dyPx, float vyPxPerSec) {
                mHost.keyboardHandle().onDragEnd(dyPx, vyPxPerSec);
            }
        });
        // The card wears the keyboard's glass as soon as it has a size.
        mKeyboardPeek.addOnLayoutChangeListener((v, l, t, r, b, ol, ot, or, ob) -> {
            if (r - l != or - ol || b - t != ob - ot) AtOnce.post(v, this::restyleSized);
        });
        // The pill is dressed as soon as it has a size, the first time the handle shows.
        mHandle.pill().addOnLayoutChangeListener((v, l, t, r, b, ol, ot, or, ob) -> {
            if (r - l != or - ol || b - t != ob - ot) AtOnce.post(v, this::restyleSized);
        });
        // The folded tabs' pills wear the bar's glass, cut for each once it has a size.
        mView.setFoldPillsListener(() -> AtOnce.post(mView, this::restylePills));
        // A touch on the raised bar keeps it up another idle time; the bar still takes it.
        mView.setOnTouchListener((v, event) -> {
            if (mFull.mode() == FullScreenBar.Mode.RAISED) scheduleIdle();
            return false;
        });
        mView.addOnLayoutChangeListener((v, l, t, r, b, ol, ot, or, ob) -> {
            // A new size needs glass cut for it; posted, never from inside the layout pass.
            if (r - l != or - ol || b - t != ob - ot) AtOnce.post(v, this::restyleSized);
            // An open folder popup follows its tile to where the bar is laid out now.
            if ((t != ot || b != ob || l != ol || r != or) && mFolderAnchor != null) {
                v.post(this::followFolder);
            }
        });
        desktop.setFrontListener(this);
    }

    @NonNull
    public View view() {
        return mView;
    }

    /** Where the Dock's button for {@code act} stands, in window px; false when it shows none. */
    public boolean buttonInWindow(@NonNull com.termux.app.controlbar.dock.DockAct act, @NonNull android.graphics.Rect out) {
        return mView.buttonInWindow(act, out);
    }

    /** The top status bar, or null before {@link #attachTopBar}; edit mode asks whether it shows. */
    @Nullable
    public View topBarView() {
        return mTopBar;
    }

    /** The full-screen handle (#426), added to the pages host beside the bar. */
    @NonNull
    public View handleView() {
        return mHandle;
    }

    /** The minimised panes' pills, added to the pages host along its bottom; the bar's ride moves them. */
    @NonNull
    public View pillsView() {
        return mPills;
    }

    /**
     * The widest free room in the top bar as it stands, in window px; false (and {@code out} empty)
     * when no top bar shows. {@code changed} runs whenever its items are placed anew.
     */
    public boolean topBarRoom(@NonNull android.graphics.Rect out, @Nullable Runnable changed) {
        ControlBarView bar = mTopBar;
        out.setEmpty();
        if (bar == null) return false;
        bar.setPlacedListener(changed);
        if (!bar.standsOnTop() || bar.getWidth() <= 0) return false;
        bar.widestFree(out);
        int[] at = new int[2];
        bar.getLocationInWindow(at);
        out.offset(at[0], at[1]);
        return true;
    }

    /** How strongly the top bar is drawn: less than 1 on its way in or out, 0 where there is none. */
    public float topBarAlpha() {
        TopSpot spot = mTopBar == null ? null : mTopBar.topSpot();
        return spot != null && (spot.stands() || spot.leaving()) ? mTopBar.getAlpha() : 0f;
    }

    /** Whether the top bar is on its way out: still drawn, though it stands no longer. */
    public boolean topBarLeaving() {
        TopSpot spot = mTopBar == null ? null : mTopBar.topSpot();
        return spot != null && spot.leaving();
    }

    @Nullable private Runnable mTopBarFades;

    /** Runs at each step of the top bar's fade, and when it has gone: what stands in it fades with it. */
    public void setTopBarFadeListener(@Nullable Runnable listener) {
        mTopBarFades = listener;
    }

    private void topBarFades() {
        // Its readings run until the last of it.
        if (topBarAlpha() == 0f) syncStatusOnScreen();
        if (mTopBarFades != null) mTopBarFades.run();
        syncBehindStatusBar();
    }

    @NonNull private java.util.function.IntSupplier mGlassCoat = () -> 0;
    @Nullable private java.util.function.IntConsumer mBehindStatusBar;
    /** What the top bar lays over the wallpaper ({@link #recoat}). */
    private int mTopCoat;

    /**
     * {@code listener} hears what the top bar lays over the wallpaper while it stands Docked behind Android's status
     * bar, and 0 while none does; {@code glass} is what the Dock's glass alone lays there.
     */
    public void setBehindStatusBar(@NonNull java.util.function.IntSupplier glass,
                                   @NonNull java.util.function.IntConsumer listener) {
        mGlassCoat = glass;
        mBehindStatusBar = listener;
        recoat();
    }

    /** The top bar's glass, its tint layer or its plastic may be another: read again, at rest. */
    private void recoat() {
        com.termux.app.chrome.RetroCase plastic = mRetroCase == null ? null : mRetroCase.inFront();
        mTopCoat = plastic != null ? mRetroCase.slabSeenAtTop() | 0xFF000000 : mTopBar == null ? 0
            : androidx.core.graphics.ColorUtils.compositeColors(mTopBar.tint(), mGlassCoat.getAsInt());
        syncBehindStatusBar();
    }

    /** Midway through its fade the bar is what the icons stand on; per frame of one, allocating nothing. */
    private void syncBehindStatusBar() {
        if (mBehindStatusBar == null) return;
        mBehindStatusBar.accept(mTopBarDocked && topBarAlpha() >= 0.5f ? mTopCoat : 0);
    }

    /** Whether a minimised pane's pill is waiting above the bar. */
    public boolean pillsShown() {
        return mPills.hasPills();
    }

    /**
     * Where an icon's Remove and Uninstall stand: just above the Dock as it is drawn now, and the
     * minimised panes' pills over it.
     */
    private final com.termux.app.launcher.widget.LiftOverlay.Place mDropTargetPlace =
        new com.termux.app.launcher.widget.LiftOverlay.Place() {
            @Nullable @Override public android.graphics.Rect onScreen() {
                android.graphics.Rect box = mView.drawnOnScreen();
                if (box == null || !mPills.isShown() || mView.form().isRail()) return box;
                int[] at = new int[2];
                mPills.getLocationOnScreen(at);
                box.top = Math.min(box.top, at[1]);
                return box;
            }

            @Override public void onTargets(boolean up) {
                if (mDropTargetsUp == up) return;
                mDropTargetsUp = up;
                if (mWatch != null) mWatch.onRoomAboveChanged();
            }
        };

    private boolean mDropTargetsUp;

    @NonNull
    public com.termux.app.launcher.widget.LiftOverlay.Place dropTargetPlace() {
        return mDropTargetPlace;
    }

    private boolean mWidgetEditing;

    /** A Home widget is being edited: the Dock stays, dimmed, as the widgets are the subject. */
    public void setWidgetEditing(boolean editing) {
        mView.setAlpha(mFreed ? 0f : editing ? com.termux.app.launcher.widget.WidgetEditChrome.DOCK_ALPHA : 1f);
        if (mWidgetEditing == editing) return;
        mWidgetEditing = editing;
        if (mWatch != null) mWatch.onRoomAboveChanged();
    }

    /**
     * Whether an icon or a widget is being carried where a hint would stand over the Dock: Remove
     * and Uninstall are up there, or a widget is on its way to the edit bar's bin.
     */
    public boolean isRoomAboveTaken() {
        return mDropTargetsUp || mWidgetEditing;
    }

    /** Runs when {@link #pillsShown} changed. */
    public void setPillsListener(@Nullable Runnable listener) {
        mPillsListener = listener;
    }

    /**
     * Stands the pills' band with its bottom {@code bottomAbovePx} above the host's bottom
     * ({@link MinimisedPills#bottomAbovePx}): a translation, written only when it changed.
     */
    public void ridePills(float bottomAbovePx) {
        float ty = -bottomAbovePx;
        if (mPills.getTranslationY() != ty) mPills.setTranslationY(ty);
    }

    /** The pills hide with the Dock under the drawer's sheet, and under the palette above it. */
    private void syncPillsHidden() {
        mPills.setHidden(mUnderSheet || mPaletteShown || mSearchShown || mView.paletteOpen());
    }

    /** Whether the command palette is open ({@link #setPaletteShown}). */
    private boolean mPaletteShown;

    /** How long the Dock takes to step aside for the palette or a search, and to come back from a search. */
    static final long PALETTE_ASIDE_MS = 150L;
    /**
     * How long it takes to come back as the palette shuts, at the Normal animation speed: it stands
     * whole under the card by the time that starts to fade ({@code CommandPaletteShape#shownAt}), or
     * bare wallpaper shows through the two.
     */
    public static final long PALETTE_BACK_MS = 66L;

    /**
     * The command palette opened, or began to shut. A Dock in a row steps aside while it is open
     * (fades out, keeping its place), so the palette's card stands where it stood, on the keys,
     * not stacked on it; it comes back as the palette shuts. The letters' row joined to it goes
     * with it. A rail keeps its side, the palette beside it: its search tool is lit. The pills
     * hide while it is open either way. The keyboard reads {@link #steppedAside} and dresses as
     * if no Dock stood on it (its own glass, its own corners): the caller dresses it again.
     */
    public void setPaletteShown(boolean shown) {
        setPaletteShown(shown, null);
    }

    /**
     * {@link #setPaletteShown(boolean)}; {@code back} runs once the Dock stands whole again (at
     * once when it never left), so what it stands for comes back as it does, not under it.
     */
    public void setPaletteShown(boolean shown, @Nullable Runnable back) {
        if (mPaletteShown == shown) return;
        boolean wasAside = steppedAside();
        mPaletteShown = shown;
        mFeed.litTools.refresh();
        stepAside(wasAside, back, shown || mSearchShown ? PALETTE_ASIDE_MS
            : com.termux.app.AnimationSpeed.scale(mView.getContext(), PALETTE_BACK_MS));
    }

    /** Scrollback search is open: its strip stands in the Dock's place ({@link #setSearchShown}). */
    private boolean mSearchShown;
    /** Faded out for a search: gone to touches too, since the panes grow into its place. */
    private boolean mHiddenForSearch;

    /**
     * Scrollback search opened, or ended. A Dock in a row steps aside for its strip as it does for
     * the palette ({@link #setPaletteShown}), and takes no touch meanwhile; a rail keeps its side.
     */
    public void setSearchShown(boolean shown, @Nullable Runnable back) {
        if (mSearchShown == shown) return;
        boolean wasAside = steppedAside();
        mSearchShown = shown;
        stepAside(wasAside, back, PALETTE_ASIDE_MS);
        // Full screen's handle stands where the strip does.
        showForState();
    }

    /** Hears of each front change while a search is open: its pane may have left. */
    @Nullable private Runnable mSearchFront;

    public void setSearchFrontListener(@Nullable Runnable listener) {
        mSearchFront = listener;
    }

    /** Whether something stands in a row Dock's place now. */
    private boolean asideAsked() {
        return (mPaletteShown || mSearchShown) && !mView.form().isRail();
    }

    private void stepAside(boolean wasAside, @Nullable Runnable back, long fadeMs) {
        boolean aside = asideAsked(), gone = aside || mFreed;
        mComingBack = !gone && wasAside;
        syncPillsHidden();
        if (mHiddenForSearch && !(aside && mSearchShown)) {
            mHiddenForSearch = false;
            showForState();
        }
        Runnable whole = aside ? () -> {
            if (!mSearchShown || !asideAsked() || mHiddenForSearch) return;
            mHiddenForSearch = true;
            showForState();
        } : gone ? back : () -> {
            mComingBack = false;
            if (back != null) back.run();
        };
        fadeAside(mView, gone ? 0f : 1f, whole, fadeMs);
        if (mAzRow != null) fadeAside(mAzRow, gone ? 0f : azRestingAlpha(mAzRow), null, fadeMs);
        if (mField != null) mField.stepAside(aside, fadeMs);
        if (mPlaceLine != null) mPlaceLine.stepAside(aside, fadeMs);
    }

    /**
     * The Dock is fading back in after the palette shut. It still counts as aside, so the keys keep
     * their own glass under it until it stands whole and its sheet takes them on: handed over
     * early, the keys would stand bare while it is still faint.
     */
    private boolean mComingBack;

    /** The letters' row's own opacity at rest (Faint keeps it low): what it comes back to. */
    private static float azRestingAlpha(@NonNull View row) {
        return row instanceof com.termux.app.AzScrubRowView
            ? ((com.termux.app.AzScrubRowView) row).restingAlpha() : 1f;
    }

    /**
     * Whether the Dock stepped aside for the palette or a search: a row with one open, or fading back
     * in after it shut. It is still laid out, so the palette reads its place; what stood on it reads
     * it as gone until it stands whole. So it is on the Assistant's page while the field stands free ({@link FreeField}).
     */
    public boolean steppedAside() {
        return asideAsked() || (mFreed || mComingBack || mPassesKeyboard) && !mView.form().isRail();
    }

    /**
     * The bar goes under the launcher's keyboard for full screen, or comes out from there: the keys
     * have their own glass until it stands in its place, or its sheet would slide off them with it.
     */
    private boolean mPassesKeyboard;

    private void passKeyboard(boolean passes) {
        if (mPassesKeyboard == passes) return;
        mPassesKeyboard = passes;
        if (mShownChanged != null) mShownChanged.run();
        if (!passes && mFullScreenHost != null) mFullScreenHost.onKeyboardPassed();
    }

    /** Whether the bar stands on the launcher's keyboard, and goes under it. */
    private boolean onKeyboard() {
        return mFullScreenHost != null && mView.getHeight() > 0 && mFullScreenHost.keyboardGapPx() >= 0;
    }

    private static void fadeAside(@NonNull View view, float alpha, @Nullable Runnable then, long fadeMs) {
        view.animate().cancel();
        if (AtOnce.on()) view.setAlpha(alpha);
        if (view.getAlpha() == alpha) {
            if (then != null) then.run();
            return;
        }
        android.view.ViewPropertyAnimator fade = view.animate().alpha(alpha)
            .setDuration(fadeMs);
        if (then != null) fade.withEndAction(then);
        fade.start();
    }


    /** The pills of Home's page shown: its minimised Floats, each in its colour ({@link MinimisedPills}). */
    private void syncPills(@NonNull ControlBarFront front) {
        List<TilingPane> minimised = !mFull.fullScreen() && MinimisedPills.shownFor(front)
            ? mDesktop.frontMinimised() : java.util.Collections.<TilingPane>emptyList();
        long[] ids = new long[minimised.size()];
        int[] colours = new int[ids.length];
        String[] names = new String[ids.length];
        for (int i = 0; i < ids.length; i++) {
            TilingPane pane = minimised.get(i);
            ids[i] = pane.id();
            colours[i] = mDesktop.hueColour(ids[i]);
            String name = pane.name();
            names[i] = name == null || name.trim().isEmpty()
                ? mView.getContext().getString(R.string.minimised_pill_unnamed) : name;
        }
        boolean before = mPills.hasPills();
        mPills.setPills(ids, colours, names);
        if (before != mPills.hasPills() && mPillsListener != null) mPillsListener.run();
    }

    /** The folded tabs' floating pills (the row-form bar's), added to the pages host above the bar. */
    @NonNull
    public View foldRowView() {
        return mView.foldRow();
    }

    /** The air between the bar and the folded tabs' pills, px. */
    int foldGapPx() {
        return mView.foldGapPx();
    }

    /** What the folded tabs' pills take above the bar, px: 0 when none float. */
    public int foldRowPx() {
        return mView.foldRowPx();
    }

    /** The capsules' room a folded Workspace keeps under the bar's form ({@link FoldTabRow#reserve}). */
    @NonNull
    public com.termux.app.tiling.KeyboardFold.Reserve foldReserve(boolean rail, boolean railOnLeft) {
        return mView.foldReserve(rail, railOnLeft);
    }

    /** Runs when {@link #foldRowPx} changed. */
    public void setFoldRowListener(@Nullable Runnable listener) {
        mView.setFoldRowListener(listener);
    }

    /** Whether the bar is on its way between Home and a Workspace ({@link ControlBarView#placeGlides}). */
    boolean placeGlides(long now) {
        return mView.placeGlides(now);
    }

    /** The keyboard's peek card, added to the pages host over the stack. */
    @NonNull
    public View keyboardPeekView() {
        return mKeyboardPeek;
    }

    /**
     * Whether the keyboard's handle stands here: on a Workspace under a bottom bar that rides the
     * keyboard, with a launcher keyboard that can stand for it ({@link KeyboardHandle.Listener#applies}).
     * The keyboard's grip in its glass and the peek card both read it.
     */
    public boolean keyboardHandleShown() {
        return mKeyboardHandleShown && mHost.keyboardHandle().applies();
    }

    /** Whether its strip stands under the bar: where the handle does, and as the two go down for full screen. */
    public boolean keyboardStripStands() {
        return keyboardHandleShown() || mPeekGoesDown;
    }

    /**
     * Whether the handle in the keyboard's own glass draws: on a Workspace where the handle stands
     * and the peek card is not the strip's owner ({@link KeyboardHandle#peekOwnsStrip}), and on
     * Home, which has no card.
     */
    public boolean keyboardGripShown() {
        KeyboardHandle.Listener keyboard = mHost.keyboardHandle();
        if (mHomeKeyboardHandle) return keyboard.applies();
        return keyboardHandleShown() && !mPeekOwns;
    }

    /**
     * Pairs the handle in the keyboard's own glass with the card: a press on either lights both
     * handles, so a drag that passes the strip from one to the other keeps its glow, and the card
     * cuts the keyboard's glass top while it owns the strip ({@link KeyboardHandle#glassCutPx}).
     */
    public void pairKeyboardGrip(@NonNull KeyboardGrip grip) {
        if (mGrip == grip) return;
        mGrip = grip;
        mKeyboardPeek.pressTogether(grip.handle());
        grip.pressTogether(mKeyboardPeek.handle());
        syncGlassCut();
    }

    /**
     * The stack's ride for the peek card: its band drawn while it owns the strip ({@code owns}),
     * its glass kept while the keyboard is down or moving ({@code rides}), {@code tyPx} up from its
     * rest on the keyboard's top while it owns, the keyboard's glass top {@code glassCutPx} not
     * drawn under it, and which of its rows draw ({@code footDrawnPx} up from the screen's edge,
     * then from {@code bandFromPx} to its top: {@link KeyboardHandle#peekFootDrawnPx},
     * {@link KeyboardHandle#peekBandFromPx}). Visibility between VISIBLE and INVISIBLE, a
     * translation and a clip only: nothing is laid out per frame, and the card's glass entry
     * changes only when the keyboard comes to rest up or leaves it.
     */
    public void ridePeek(boolean owns, boolean rides, float tyPx, int glassCutPx, int footDrawnPx,
                         int bandFromPx) {
        boolean changed = mPeekOwns != owns;
        mPeekOwns = owns;
        mPeekRides = rides;
        mPeekGlassCutPx = owns ? Math.max(0, glassCutPx) : 0;
        mPeekFootDrawnPx = Math.max(0, footDrawnPx);
        mKeyboardPeek.setDrawnRows(mPeekFootDrawnPx, Math.max(0, bandFromPx), owns);
        syncPeek();
        // The keyboard's grip is the strip's other owner: it follows at once.
        if (changed) mHost.keyboardHandle().shownChanged();
        // The foot stands on the screen's edge: only a card that owns the strip rides.
        mPeekRideTyPx = owns ? tyPx : 0f;
        placePeek();
    }

    /** What the keyboard's ride moves the card by, px. */
    private float mPeekRideTyPx;

    /** The card where its ride has it, and as far below that as the bar is on its way to or from full screen. */
    private void placePeek() {
        float ty = mPeekRideTyPx + mPeekDropPx + raiseDownPx();
        if (mKeyboardPeek.getTranslationY() == ty) return;
        mKeyboardPeek.setTranslationY(ty);
        // Its glass samples the wallpaper where it is drawn; a transform alone redraws nothing.
        mKeyboardPeek.invalidate();
    }

    /** How much of the hairline the card shows in its mark's place on this frame ({@link KeyboardHandle#lineShare}), beside {@link #ridePeek}. */
    void ridePeekLine(float share) {
        mKeyboardPeek.setLineShare(share);
    }

    /** The keyboard's top corners the peek card fills on this frame ({@link KeyboardHandle#peekCornersTopPx}), beside {@link #ridePeek}. */
    void ridePeekCorners(int topPx, float cornerPx) {
        mKeyboardPeek.setKeyboardCorners(topPx, cornerPx);
    }

    /** The card stands on though no handle does: it goes with a Workspace's bar ({@link #glidePeek}). */
    private boolean mPeekLeaves;
    /** How far down from its place the card is drawn on its way, px. */
    private float mPeekDropPx;

    /**
     * The card on its way with the bar's floor: {@code dropPx} below its place and {@code shown} of
     * it there; {@code leaves} while it goes with a Workspace, whose handle is already away. Before
     * {@link #ridePeek}, on the same frame.
     */
    void glidePeek(boolean leaves, float dropPx, float shown) {
        mPeekLeaves = leaves;
        mPeekDropPx = Math.max(0f, dropPx);
        if (mKeyboardPeek.getAlpha() != shown) mKeyboardPeek.setAlpha(shown);
    }

    /**
     * The peek card's foot, laid out: {@code footPx} of it, up from the screen's edge, under
     * Android's navigation ({@link KeyboardHandle#peekBottomPx}), and its band {@code bandPx} above
     * that. Read at a layout, never per frame.
     */
    public void setKeyboardPeekFoot(int footPx, int bandPx, int androidPx, int androidDrawnPx) {
        mKeyboardPeek.setFoot(footPx, bandPx, androidPx, androidDrawnPx);
    }

    /**
     * The peek card's visibility: GONE until a handle stands, then whether it draws any row (its
     * band while it owns the strip, its foot under the keyboard's drawn bottom). Its glass is worn
     * before it shows and let go once it cannot show on any frame of the ride; the keyboard's
     * glass cut follows on the same frame.
     */
    private void syncPeek() {
        boolean handle = keyboardStripStands() || mPeekLeaves;
        syncPeekGlass(handle && mPeekRides && !mSheetBehind);
        syncGlassCut();
        boolean draws = mPeekOwns || (mPeekRides && mPeekFootDrawnPx > 0);
        // Once it has stood it is never gone again: that is a layout of the window, in the middle of a slide.
        int peek = handle && draws ? View.VISIBLE
            : !handle && mKeyboardPeek.getVisibility() == View.GONE ? View.GONE : View.INVISIBLE;
        if (mKeyboardPeek.getVisibility() == peek) return;
        if (peek == View.VISIBLE) inkKeyboardPeek();
        mKeyboardPeek.setVisibility(peek);
    }

    /**
     * Wears the card's glass ({@code wears}) or lets its entry go, on a change only: a hidden card
     * holds no Live slot an on-screen surface could have (the Live budget). The
     * let-go drawable stays as the background, undrawn while the card is hidden (a null background
     * would lay the card out again), and is replaced before the card can show.
     */
    private void syncPeekGlass(boolean wears) {
        if (wears == mPeekGlassWorn) return;
        if (wears) {
            // Not sized yet: its first layout dresses it (restyle).
            if (mKeyboardPeek.getWidth() <= 0 || mKeyboardPeek.getHeight() <= 0) return;
            mPeekGlassWorn = true;
            mPeekWornWidth = mKeyboardPeek.getWidth();
            mPeekWornHeight = mKeyboardPeek.getHeight();
            mKeyboardPeek.setGlass(mHost.keyboardHandle().glass(mKeyboardPeek));
        } else {
            mPeekGlassWorn = false;
            mHost.keyboardHandle().letGlassGo(mKeyboardPeek);
            // On the sheet the card shows with nothing of its own: the bar's glass is behind it.
            if (mSheetBehind) mKeyboardPeek.setGlass(null);
        }
    }

    /**
     * {@link KeyboardHandle.Listener#applies} flipped (Floating, the keyboard on or off, a
     * hardware or the phone's keyboard): the card and the keyboard's grip follow at once.
     */
    public void keyboardHandleAppliesChanged() {
        syncPeek();
        mHost.keyboardHandle().shownChanged();
    }

    /** The keyboard's glass top cut under the card while it owns the strip; none where no handle stands. */
    private void syncGlassCut() {
        KeyboardGrip grip = mGrip;
        if (grip == null) return;
        grip.cutGlassTop(keyboardHandleShown() && mPeekOwns ? mPeekGlassCutPx : 0);
    }

    /** Where the activity hears of full screen and asks about motion. */
    public void setFullScreenHost(@Nullable FullScreenHost host) {
        mFullScreenHost = host;
        // A bar built over a pane that is full screen already (a switch to dark) read so before this.
        if (host != null && mFull.fullScreen()) host.onFullScreenChanged(true);
    }

    // ---- what the activity tells it --------------------------------------------------------------

    /** The bar's shape (#427); the activity lays the bar out for it. */
    public void setForm(@NonNull ControlBarForm form) {
        boolean rail = mView.form().isRail();
        boolean wasAside = steppedAside();
        mView.setForm(form);
        // A search stays open as the screen turns: a rail comes back, a row steps aside again.
        if (mSearchShown && rail != form.isRail()) stepAside(wasAside, null, PALETTE_ASIDE_MS);
        // An item's room, and so the form it wears and the sources that form reads, turns with the rail.
        if (rail != form.isRail()) syncStatusItems();
        // The editor's board is for a Dock that lies; at the side it shows the Dock in use.
        if (rail != form.isRail()) syncStage();
        if (rail != form.isRail() && mFieldForm != null) mFieldForm.run();
        if (rail != form.isRail() && mPlaceLineForm != null) mPlaceLineForm.run();
        syncAzRow();
        // Whether the keyboard's handle stands follows the form (a rail does not ride it).
        showForState();
    }

    @NonNull
    public ControlBarForm form() {
        return mView.form();
    }

    // ---- Home's A–Z as a row of the card ----------------------------

    /** The letters' row the activity lends the bar, laid out over its bottom band; null for none. */
    @Nullable private View mAzRow;
    /** {@link #azRowAsked} as last told, so the layout hears only a change. */
    private boolean mAzRowAskedSeen;
    /** The place as last told: a change of place is a change of thickness, which the layout hears. */
    private ControlBarPlacement.Place mPlaceSeen = ControlBarPlacement.Place.HOME;
    @Nullable private Runnable mAzRowListener;
    /** {@link #azFollowsGrid} as last told, and who hears it change. */
    private boolean mAzFollowsGridSeen;
    /** The layout in front as last told while the letters followed it: another one moves their owner too. */
    @Nullable private DockLayoutKind mAzOwnerKindSeen;
    @Nullable private Runnable mAzOwnerListener;

    /**
     * The view the letters are drawn and scrubbed in while they are a row of the bar's card: the
     * activity's A–Z row, laid out over the bar's bottom band. The bar shows it, hides it and moves
     * it with itself, as it does its handle.
     */
    public void setAzRow(@Nullable View row) {
        if (mAzRow != null && mAzRow != row) {
            mAzRow.setAlpha(azRestingAlpha(mAzRow));
            mAzRow.setClipBounds(null);
        }
        mAzRow = row;
        if (row != null) row.setAlpha(asideAsked() ? 0f : azRestingAlpha(row));
        mView.setAzPlacedListener(row == null ? null : this::syncAzRowPosition);
        mView.setAzLetters(row instanceof com.termux.app.AzScrubRowView
            ? ((com.termux.app.AzScrubRowView) row)::shownLetters : null);
        syncAzRow();
    }

    /** Whether the letters' view stands over the item's cells: asked, placed, and the bar showing. */
    private int azRowVisibility() {
        if (!azRowAsked() || mView.azItem().isEmpty()) return View.GONE;
        return mView.getVisibility() == View.VISIBLE ? View.VISIBLE
            : (mUnderSheet || mHiddenForSearch) && mView.getVisibility() == View.INVISIBLE ? View.INVISIBLE : View.GONE;
    }

    /**
     * The item was placed: the letters' view stands over its cells, shows or hides with the bar,
     * and moves with it. The size is written into its LayoutParams without asking for a layout
     * (this runs inside the bar's own layout pass) and the view is measured and laid out at that
     * size at once, so the pass that placed the item also draws the letters at it. A later pass of
     * its parent reads the same params and lands on the same size.
     */
    private void syncAzRowPosition() {
        final View row = mAzRow;
        if (row == null) return;
        int visibility = azRowVisibility();
        if (row.getVisibility() != visibility) row.setVisibility(visibility);
        RectF item = mView.azItem();
        if (item.isEmpty()) {
            // Not placed (or giving way): the view rides with the bar, hidden.
            if (row.getTranslationY() != mView.getTranslationY()) row.setTranslationY(mView.getTranslationY());
            return;
        }
        if (row instanceof com.termux.app.AzScrubRowView) {
            ((com.termux.app.AzScrubRowView) row).setLetterScale(
                RailSize.letterScale(mView.drawnScale()), mView.drawnScale());
        }
        int w = Math.round(item.width());
        int h = Math.round(item.height());
        ViewGroup.LayoutParams params = row.getLayoutParams();
        if (params != null && (params.width != w || params.height != h || row.getWidth() != w
            || row.getHeight() != h)) {
            params.width = w;
            params.height = h;
            row.measure(View.MeasureSpec.makeMeasureSpec(w, View.MeasureSpec.EXACTLY),
                View.MeasureSpec.makeMeasureSpec(h, View.MeasureSpec.EXACTLY));
            // Its parent stands it on the bar's foot: a new height grows up from there.
            row.layout(row.getLeft(), row.getBottom() - h, row.getLeft() + w, row.getBottom());
        }
        float density = mView.getResources().getDisplayMetrics().density;
        float foot = mView.getHeight() - ControlBarPlacement.PAD_DP * density - h;
        float ty = mView.getTranslationY() + mView.azTopPx() - foot;
        if (row.getTranslationY() != ty) row.setTranslationY(ty);
        float tx = mView.getTranslationX() + item.left;
        if (row.getTranslationX() != tx) row.setTranslationX(tx);
        cutAzRow(row);
    }

    @NonNull private final android.graphics.Rect mAzCut = new android.graphics.Rect();

    /** The letters show inside the bar alone: a raised bar's go under the keyboard with it, and a side Dock's scroll. */
    private void cutAzRow(@NonNull View row) {
        float top = mView.azTopPx();
        cutAtKeyboard(row, top);
        if (!mView.railScrolls()) return;
        if (!row.getClipBounds(mAzCut)) mAzCut.set(0, 0, row.getWidth(), row.getHeight());
        mAzCut.top = Math.max(mAzCut.top, Math.round(-top));
        mAzCut.bottom = Math.max(mAzCut.top, Math.min(mAzCut.bottom, Math.round(mView.getHeight() - top)));
        row.setClipBounds(mAzCut);
    }

    /** Who lays the bar out again when it takes the letters' row or gives it back. */
    void setAzRowListener(@Nullable Runnable listener) {
        mAzRowListener = listener;
    }

    // ---- the command palette in the bar's glass ---------------

    /** Who lays the bar out again when the morph's bounds change (once per morph). */
    void setMorphListener(@Nullable Runnable listener) {
        mView.setMorphListener(listener);
    }

    /**
     * The control bar's search opened the palette in the bar's glass, {@code heightPx} tall above
     * its row, or shut it (0): the outline morphs to it, the bar stands in its one row while it is
     * open, and the search tool is lit. A rail holds no palette: the palette stands beside it in
     * its own glass ({@link #holdsPalette}).
     */
    public void setPalette(float heightPx) {
        boolean wasOpen = mView.paletteOpen();
        mView.setPaletteHeightPx(holdsPalette() ? heightPx : 0f);
        if (wasOpen != mView.paletteOpen()) {
            syncPillsHidden();
            mFeed.litTools.refresh();
            // The form follows: one row while the palette is open.
            if (mAzRowListener != null) mAzRowListener.run();
        }
    }

    /** The bar's corner radius, px. */
    public float cornerRadiusPx() {
        return mHost.cornerRadiusPx();
    }

    /** Whether the bar can hold the palette in its glass: a row can, a rail cannot. */
    public boolean holdsPalette() {
        return !mView.form().isRail();
    }

    /** Whether the palette stands in the bar's glass. */
    public boolean paletteOpen() {
        return mView.paletteOpen();
    }

    /** The bounds the morph asks the layout for, px; -1 for a rail. */
    int morphBoundsPx() {
        return mView.morphBoundsPx();
    }

    /** The bar's row (its room, without the palette's part) in the view, px from its top. */
    public float rowTopPx() {
        // The palette stands above the folded tabs' pills, which stand on the row; the row is the
        // morph's room, the one the palette's drawn part is measured from.
        return mView.paletteRowTopPx();
    }

    /**
     * Whether the bar is asked to carry the A–Z as a row of its card: the layout in front, Home's
     * or a Workspace's, shows the A–Z item, where the letters stand (a rail too: they run down its
     * column).
     */
    public boolean azRowAsked() {
        return azRowAsked(mView.placedTyping());
    }

    /**
     * {@link #azRowAsked()} with a keyboard up or down ({@code typing}): the layout's strip may show
     * in one state only, so a thickness predicted for the other state reads that state's answer.
     */
    public boolean azRowAsked(boolean typing) {
        if (mAzRow == null) return false;
        // Staged for the Dock editor: the A–Z row is a band of the card, the letters not shown.
        if (mStageKind != null) return false;
        // The layout carries the letters exactly where it shows its strip, whatever the A–Z
        // setting says; an empty one none.
        return mView.placement(typing) == DockPlacement.Case.CHANGED
            && mView.gridShows(com.termux.app.controlbar.dock.DockBlock.AZ, typing);
    }

    /**
     * Whether the letters follow the Dock layout in front rather than the A–Z setting: whenever
     * Home is in front (its layout is placed on its grid), and on a Workspace whose layout holds
     * the A–Z item. The activity then joins the letters to the bar and stands the setting's own
     * bars aside ({@link #setAzOwnerListener}).
     */
    public boolean azFollowsGrid() {
        // A preview for the Dock editor does not move the letters' owner: Home's arrangement stays.
        if (mStageKind != null) return mAzFollowsGridSeen;
        return homeInFront() || frontHoldsAz();
    }

    /** Whether the layout in front holds the A–Z item anywhere. */
    private boolean frontHoldsAz() {
        DockLayout front = dockLayout(mDockKind);
        return front != null && !com.termux.app.controlbar.dock.AzEdgeMigration.OFF.equals(
            com.termux.app.controlbar.dock.AzEdgeMigration.placeOf(front));
    }

    @Nullable private Runnable mAzInkListener;

    /** Who inks the joined letters: they stand on the Dock's glass, and hear whenever its ink may be another. */
    public void setAzInkListener(@Nullable Runnable listener) {
        mAzInkListener = listener;
    }

    /** Who hears that {@link #azFollowsGrid} changed, posted after the change. */
    public void setAzOwnerListener(@Nullable Runnable listener) {
        mAzOwnerListener = listener;
    }

    /** Whether the letters' row is a row of the card now: asked, and the bar a row, not a rail. */
    public boolean carriesAzRow() {
        return ControlBarPlacement.carriesAzRow(mView.form(), azRowAsked());
    }

    /** The card's band and the row's place, visibility and ride follow the bar; the layout hears a change. */
    private void syncAzRow() {
        boolean carried = carriesAzRow();
        float density = mView.getResources().getDisplayMetrics().density;
        mView.setAzBandPx(carried ? Math.round(ControlBarPlacement.AZ_ROW_DP * density) : 0);
        syncAzRowPosition();
        boolean follows = azFollowsGrid();
        // Staged, the owner stays where it was, as azFollowsGrid does.
        DockLayoutKind ownerKind = mStageKind != null ? mAzOwnerKindSeen : follows ? mDockKind : null;
        if (follows != mAzFollowsGridSeen || ownerKind != mAzOwnerKindSeen) {
            mAzFollowsGridSeen = follows;
            mAzOwnerKindSeen = ownerKind;
            Runnable owner = mAzOwnerListener;
            // After this pass: the activity chooses the letters' row again for the layout in front.
            if (owner != null) mView.post(owner);
        }
        boolean asked = azRowAsked();
        // Before the first front is read there is no place to be thick for.
        ControlBarPlacement.Place place = mRows == null ? mPlaceSeen : place();
        if (asked != mAzRowAskedSeen || place != mPlaceSeen) {
            mAzRowAskedSeen = asked;
            mPlaceSeen = place;
            if (mAzRowListener != null) mAzRowListener.run();
        }
    }

    /** Moves the full-screen handle {@code tyPx} from where it is laid out ({@link FullScreenHandle#rideTyPx}). */
    void rideHandle(float tyPx) {
        if (mHandle.getTranslationY() == tyPx) return;
        mHandle.setTranslationY(tyPx);
        // Its glass shows what is behind it, read as it draws.
        mHandle.pill().invalidate();
    }

    /**
     * Moves the bar {@code tyPx} from where it is laid out: riding the stack on a frame the stack
     * is drawn ({@link ControlBarPlacement#rideTyPx}). Written only when it changed.
     */
    public void ride(float tyPx) {
        mRideTyPx = tyPx;
        float ty = ControlBarPlacement.drawnTyPx(tyPx, raiseDownPx(), mEditLiftPx);
        float tx = raiseAsidePx();
        if (mView.getTranslationY() == ty && mView.getTranslationX() == tx) return;
        mView.setTranslationY(ty);
        mView.setTranslationX(tx);
        // What is drawn over the bar where it stands (the Dock editor's stage, edit mode's
        // outlines) reads its place again from this translation, once after the frame.
        mView.translationMoved();
        if (mDrawnListener != null) mDrawnListener.run();
        // The keyboard raised or lowered the bar under an open folder popup: it stays over the bar.
        followFolder();
        // Home's letters, a row of the card, move with it.
        syncAzRowPosition();
        placeFields();
        // Its glass samples the wallpaper where it is drawn; a transform alone redraws nothing.
        mView.invalidate();
    }

    /**
     * The rows that come and go with the keyboard stand {@code heightPx} tall in all on this frame, of
     * {@code tallestPx} at the taller end; NaN at rest.
     */
    void rideRows(float heightPx, int tallestPx) {
        mView.rideRows(heightPx, tallestPx);
        // The bar may be drawn where it was: its field hangs from the edge that moved.
        placeFields();
    }

    /** Stands the folded tabs' row {@code offPx} below where it is laid out over the bar. */
    void rideFoldRow(float offPx) {
        mView.rideFoldRow(offPx);
    }

    /**
     * How far Home's top row has folded away over the keyboard, 0 to 1: the keyboard's reveal on
     * the frame the bar rides ({@link ControlBarFold#fraction}).
     */
    public void fold(float fold) {
        mView.setFold(fold);
    }

    /**
     * The outline's drawn height, px, from the view's bottom up: its rows as this frame draws them
     * (a fold or a morph under way), the view's height at rest. Allocates nothing.
     */
    public int outlineHeightPx() {
        return Math.max(0, mView.getHeight() - mView.drawnTopPx());
    }

    /** The outline's top corners as this frame draws them, px: below them it covers its whole width. */
    public float outlineCornerPx() {
        return mView.outlineCornerPx();
    }

    /** How far edit mode lifts the bar above its strip, in px. */
    private float mEditLiftPx;

    /** Hears every write of the bar's translation ({@link #ride}); null for none. */
    @Nullable private Runnable mDrawnListener;

    /** Calls {@code moved} after each write of the bar's translation; null stops. */
    public void setDrawnListener(@Nullable Runnable moved) {
        mDrawnListener = moved;
    }

    /** Edit mode lifts the bar {@code px} so it stands above the strip (round 3); 0 puts it back. */
    public void setEditLift(float px) {
        if (mEditLiftPx == px) return;
        mEditLiftPx = px;
        ride(mRideTyPx);
    }

    // ---- the Dock layouts (ADR 0051) --------------------------------------------------------------

    /**
     * Where App buttons' icons come from: the launcher's icon store. A button names a package and,
     * optionally, one of its activities ({@code activity} null for the package's default entry);
     * each entry has its own icon and name, as its tap opens it.
     */
    public interface AppIcons {
        /** The entry's launcher icon, loading it on a miss; called off the main thread. Null for none. */
        @Nullable Drawable icon(@NonNull String packageName, @Nullable String activity);

        /** The entry's icon if the store holds it now, never loading; called on the main thread. */
        @Nullable
        default Drawable held(@NonNull String packageName, @Nullable String activity) {
            return null;
        }

        /** The app's name, as a screen reader says an App button; null when not known. */
        @Nullable
        default CharSequence label(@NonNull String packageName, @Nullable String activity) {
            return null;
        }
    }

    /**
     * Where App buttons' icons come from, and the apps' catalogue they resolve against: an icon
     * that does not resolve yet (a cold start with no pins has not loaded it) is read again once
     * {@code catalogue} has loaded. The icons are read again now.
     */
    public void setAppIcons(@Nullable AppIcons icons, @Nullable CatalogueLoad catalogue) {
        DockButtonArt.Source artSource = icons == null ? null : new DockButtonArt.Source() {
                @Nullable @Override public Drawable icon(@NonNull String packageName, @Nullable String activity) {
                    return icons.icon(packageName, activity);
                }

                @Nullable @Override public Drawable held(@NonNull String packageName, @Nullable String activity) {
                    return icons.held(packageName, activity);
                }

                @Nullable @Override public CharSequence label(@NonNull String packageName, @Nullable String activity) {
                    return icons.label(packageName, activity);
                }
            };
        mFeed.art.set(new DockFeed.Art(artSource, catalogue == null ? null : catalogue::whenLoaded));
    }

    /** The launcher's icon artwork changed (an icon pack, an app updated): App buttons and the Notifications item read theirs again. */
    public void refreshButtonIcons() {
        mFeed.each(ControlBarView::refreshButtonArt);
        if (mNotesFeed != null) mNotesFeed.refresh(mView.notesIconPx());
    }

    /**
     * Memory is short at {@code level} ({@code ComponentCallbacks2}): the App buttons' icons are
     * given back from the UI hidden on, leaving their pixels to the icon store's budget, and read
     * again when the Dock is shown.
     */
    public void onTrimMemory(int level) {
        mFeed.each(view -> view.trimButtonArt(level));
    }

    /**
     * Where a Dock key goes on Home (ADR 0051): whether a floating terminal holds the focus there.
     * A Workspace's target is its focused pane, which the desktop already tells.
     */
    public interface HomeKeyTarget {
        boolean floatFocused();
    }

    @Nullable private HomeKeyTarget mHomeKeyTarget;
    /** The place in front as last read, for the key target; null before the first read. */
    @Nullable private ControlBarFront mKeyFront;

    /**
     * Where Dock buttons' keys and apps go (ADR 0051): the old extra-keys strip's own sender and a
     * pinned icon's way of opening an app, so a Dock key does what the strip's key of that name
     * does and shares its modifiers with every keyboard.
     */
    public interface DockSender {
        /**
         * Sends one key as the strip's button of that name sends it: to the focused terminal, or
         * to the Linux window in front when its keys go there. A sequence is several calls in turn.
         */
        void sendKey(@NonNull com.termux.shared.termux.extrakeys.ExtraKeyButton key);

        /** Opens the app as a pinned icon's tap opens it; {@code activity} null for its launcher one. */
        void openApp(@NonNull String packageName, @Nullable String activity);

        /**
         * The Dock's Close pane: the focused pane closes, asking first while a program runs in it.
         * False when the sender leaves it to the action as any caller runs it.
         */
        default boolean closeFocusedPaneAsking() {
            return false;
        }
    }

    @Nullable private DockSender mDockSender;

    /** Where Dock buttons send their keys and open their apps; null: they do nothing. */
    public void setDockSender(@Nullable DockSender sender) {
        mDockSender = sender;
    }

    /**
     * The focused terminal may have changed with nothing else the bar hears (a floating terminal
     * on Home taking or giving back the focus): the keys' target is read again.
     */
    public void onKeyTargetMaybeChanged() {
        // Another terminal may hold the focus now: a press under way never types into it.
        mFeed.each(ControlBarView::cancelButtonPress);
        syncKeyTarget();
    }

    @Override
    public void onDockPage(int page) {
        sDockPages[mDockKind.ordinal()] = page;
    }

    @Override
    public void onDockAct(@NonNull DockAct act, boolean hold) {
        onDockAct(mView, act, hold);
    }

    @Override
    public void onDockAct(@NonNull ControlBarView from, @NonNull DockAct act, boolean hold) {
        DockSender sender = mDockSender;
        switch (act.kind()) {
            case MODIFIER: {
                // One state with the launcher keyboard and a hardware keyboard: the next key spends it.
                ExtraKeyModifiers modifiers = mModifiers;
                com.termux.shared.termux.extrakeys.SpecialButton button =
                    com.termux.shared.termux.extrakeys.SpecialButton.valueOf(DockKeys.name(act.value()));
                if (modifiers == null || button == null || !keysHaveTarget()) return;
                if (!hold) {
                    modifiers.tap(button);
                    return;
                }
                modifiers.hold(button);
                return;
            }
            case ACTION: {
                // One of the bar's tools does what its tap in the tools row does.
                ControlBarTool tool = ControlBarToolOrder.tool(act.value());
                if (tool != null) {
                    onTool(from, tool);
                    return;
                }
                runAction(act);
                used();
                return;
            }
            case APP:
                if (sender != null) sender.openApp(act.packageName(), act.activity());
                used();
                return;
            case TEXT_FIELD:
                // Drawn, not yet used: nothing is sent.
                return;
            default: {
                // Keys and text: only to a pane that takes them, each key in turn.
                if (sender == null || !keysHaveTarget()) return;
                java.util.List<com.termux.shared.termux.extrakeys.ExtraKeyButton> keys = DockKeys.of(act);
                for (int i = 0; i < keys.size(); i++) sender.sendKey(keys.get(i));
                used();
                return;
            }
        }
    }

    /** Any launcher action that is not one of the bar's tools, as the strip's tool keys run it. */
    private void runAction(@NonNull DockAct act) {
        DockSender sender = mDockSender;
        if (sender == null) return;
        // Close pane asks first while a program runs; launcherctl and the palette ask their own way.
        if (com.termux.launcherctl.LauncherToolRegistry.TOOL_PANE_CLOSE_FOCUSED.equals(
            com.termux.shared.termux.tools.ToolAliases.canonical(act.value()))
            && sender.closeFocusedPaneAsking()) {
            return;
        }
        com.termux.shared.termux.extrakeys.ExtraKeyButton key =
            DockKeys.button(DockKeys.TOOL_KEY_PREFIX + act.value(), false);
        if (key != null) sender.sendKey(key);
    }

    /** Where a Dock key goes on Home; null: nowhere (keys there are dimmed). */
    public void setHomeKeyTarget(@Nullable HomeKeyTarget target) {
        mHomeKeyTarget = target;
        syncKeyTarget();
    }

    /**
     * Whether a Dock key has somewhere to go now ({@link DockButtonRows#keysHaveTarget}): the one
     * answer the keys' dimming reads, and the one a key sent must read.
     */
    public boolean keysHaveTarget() {
        ControlBarFront front = mKeyFront;
        return front != null && DockButtonRows.keysHaveTarget(front, homeFloatFocused());
    }

    /** Whether the keys' pane differs between {@code before} and {@code now}: place or focus. */
    static boolean keyTargetMoved(@Nullable ControlBarFront before, @NonNull ControlBarFront now) {
        return before != null && (before.home != now.home || before.workspaceNumber != now.workspaceNumber
            || before.focusedId != now.focusedId);
    }

    private boolean homeFloatFocused() {
        HomeKeyTarget target = mHomeKeyTarget;
        try {
            return target != null && target.floatFocused();
        } catch (RuntimeException e) {
            return false;
        }
    }

    private void syncKeyTarget() {
        mFeed.keyTarget.refresh();
    }

    /** The Dock layouts as last fed; null until the store is read (no Dock stands). */
    @Nullable private DockLayouts mDockLayouts;
    /** Which layout the pane in front takes. */
    @NonNull private DockLayoutKind mDockKind = DockLayoutKind.HOME;
    /** The modifiers' shared state the button rows draw (read only). */
    @Nullable private ExtraKeyModifiers mModifiers;
    @NonNull private final ExtraKeyModifiers.Listener mModifierListener = (button, state) -> syncModifiers();

    /**
     * The Dock layouts changed (or were read): the button rows of the layout in front are drawn and
     * counted in the bar's height. Null is no Dock until they are read.
     */
    public void setDockLayouts(@Nullable DockLayouts layouts) {
        mDockLayouts = layouts;
        mPlayerPresence.setWanted(aPlayerGoesAway());
        syncButtonRows();
        syncLargeAssistant();
        syncSaidBelow();
    }

    private boolean mTyping;

    /** The launcher's keyboard is on its way down. */
    void onKeyboardLeaving() {
        closeHint();
    }

    /** The Dock moves or changes: a hint's card would be left by no button. */
    private void closeHint() {
        if (mHintCard != null) mHintCard.dismiss();
    }

    /** A keyboard is up (the launcher's or the phone's own), or none is: which rows show. */
    public void setTyping(boolean typing) {
        if (typing != mTyping) closeHint();
        mTyping = typing;
        mView.setTyping(typing);
        syncLine();
        mFeed.litTools.refresh();
        syncStatusOnScreen();
        // A layout on its grid may hold the letters in one keyboard state only.
        syncAzRow();
        // A float taking or giving back Home's focus raises or lowers the keyboard: read it again.
        syncKeyTarget();
    }

    /** Whether the bar was last told a keyboard is up. */
    public boolean typing() {
        return mView.typing();
    }

    /**
     * The layout in front's whole thickness on its grid while {@code typing}, dp (0: no Dock)
     * ({@link DockButtonRows#layoutDp}).
     */
    public float layoutDp(boolean typing) {
        return mView.layoutDp(typing);
    }

    /**
     * How thick the layout in front stands in {@code form} while {@code typing}, dp: {@link #layoutDp},
     * or as wide as the side Dock is at its size ({@link RailSize}).
     */
    public float thicknessDp(@NonNull ControlBarForm form, boolean typing) {
        return form.isRail() ? mView.railDp(typing) : mView.layoutDp(typing);
    }

    /** The side Dock's size, 1 for full ({@link RailSize}). */
    private float mRailScale = 1f;

    /**
     * Draws the side Dock at {@code percent} of its size ({@code bar.rail_size}); the caller lays it
     * out ({@link ControlBarLayout#sync}).
     */
    public void setRailSize(int percent) {
        float scale = RailSize.scale(percent);
        if (scale == mRailScale) return;
        mRailScale = scale;
        mView.setRailScale(scale);
    }

    /**
     * How thick a Workspace's Dock stands while {@code typing}, dp, whichever place is in front: the
     * Terminal layout's own thickness on its grid ({@link DockButtonRows#layoutDp}). A start on Home
     * lays the Workspaces out against it before any has been in front.
     */
    float workspaceLayoutDp(boolean typing) {
        return restRows(DockLayoutKind.TERMINAL, false, typing).layoutDp(typing);
    }

    /** {@link #workspaceLayoutDp} with nothing of the Assistant's in it: the rows as the user left them. */
    float workspaceRestDp(boolean typing) {
        DockLayout layout = drawnLayout(DockLayoutKind.TERMINAL);
        return DockButtonRows.of(layout == null ? null : layout.atRest(), ControlBarPlacement.Place.WORKSPACE).layoutDp(typing);
    }

    /** {@link #workspaceLayoutDp}, beside the Workspaces in landscape: the side Dock's width at its size. */
    float workspaceRailDp(boolean typing) {
        return restRows(DockLayoutKind.TERMINAL, true, typing).railDp(typing, mRailScale);
    }

    /** How thick the Dock of {@code kind} stands while {@code typing}, dp, whichever is in front: a row, or beside the pages. */
    float restDp(@NonNull DockLayoutKind kind, boolean rail, boolean typing) {
        DockButtonRows rows = restRows(kind, rail, typing);
        return rail ? rows.railDp(typing, mRailScale) : rows.layoutDp(typing);
    }

    /** Whether a chat is open in {@code kind}'s Dock and stands over that place, which keeps the room it had. */
    boolean isOver(@NonNull DockLayoutKind kind) {
        return kind.onHome() && kind != DockLayoutKind.ASSISTANT && foldsRows(kind);
    }

    /** The layout in front. */
    @NonNull
    DockLayoutKind dockKind() {
        return mDockKind;
    }

    // ---- a page's field over the rows (PageDock) --------------------------------------------------

    @Nullable private DockFieldHolder mField;
    @Nullable private Runnable mFieldForm;

    /** Runs when the card's edge moved by itself while a page's field stands in it; the layout's. */
    @Nullable private Runnable mEdgeMoved;

    void setEdgeListener(@NonNull Runnable moved) {
        mEdgeMoved = moved;
    }

    /** What the field was told last; null for nothing yet. */
    @Nullable private Boolean mFieldAlone;
    @Nullable private java.util.function.Consumer<Boolean> mFieldAloneTold;

    /**
     * {@code form} runs when the field's place may be another: a side Dock has none ({@link #takesField});
     * {@code alone} hears whether the Dock shows no button under it.
     */
    void setField(@NonNull DockFieldHolder field, @NonNull Runnable form, @NonNull java.util.function.Consumer<Boolean> alone) {
        mField = field;
        mFieldForm = form;
        mFieldAlone = null;
        mFieldAloneTold = alone;
        giveFields();
        syncField();
    }

    /** What the Assistant does, over the rows of every place but its own page ({@link com.termux.app.page.PlaceLine}). */
    @Nullable private DockFieldHolder mPlaceLine;
    @Nullable private Runnable mPlaceLineForm;

    /** {@code form} runs when a side Dock came or went, which has no room for it. */
    void setPlaceLine(@NonNull DockFieldHolder line, @NonNull Runnable form) {
        mPlaceLine = line;
        mPlaceLineForm = form;
        giveFields();
        syncField();
    }

    /** What stands over the rows of {@code kind}'s Dock: the page's field on its own page, else the line. */
    @Nullable
    private DockFieldHolder fieldOf(@NonNull DockLayoutKind kind) {
        return kind == DockLayoutKind.ASSISTANT ? mField : mLineAway ? null : mPlaceLine;
    }

    /** The place in front is being pictured ({@code app/sight}): it is seen without the chat or line that is there only now. */
    private boolean mLineAway;

    /** Takes what stands over the rows of a place's Dock away and lays the card out without it; gives its way back, null with none. */
    @Nullable
    public Runnable standLineAside() {
        if (mPlaceLine == null || !mPlaceLine.isLent() || mLineAway) return null;
        lineStands(false);
        return () -> lineStands(true);
    }

    private void lineStands(boolean stands) {
        mLineAway = !stands;
        syncButtonRows();
        syncField();
    }

    @NonNull
    private DockLayoutKind shownKind() {
        return mStageKind == null ? mDockKind : mStageKind;
    }

    private void placeFields() {
        if (mField != null) mField.place();
        if (mPlaceLine != null) mPlaceLine.place();
    }

    private void giveFields() {
        mView.setField(new ControlBarView.FieldOver() {
            @Override public void edgeMoved() {
                if (mField != null) mField.edgeMoved();
                if (mPlaceLine != null) mPlaceLine.edgeMoved();
                // The page over the bar ends on that edge.
                if (mEdgeMoved != null && mField != null && mField.shown() > 0f) mEdgeMoved.run();
            }

            @Override public int heightPx() {
                DockFieldHolder here = fieldOf(shownKind());
                return here == null ? 0 : here.heightPx();
            }

            // The line stands on the Dock's own glass.
            @Override public float plate() { return shownKind() != DockLayoutKind.ASSISTANT || mField == null ? 0f : mField.shown(); }
        });
    }

    @NonNull
    ControlBarView barView() {
        return mView;
    }

    boolean takesField() {
        return !mView.form().isRail();
    }

    /** The field came, went or asks for another height. */
    void fieldSized() {
        mLineTakesRows = mLineAsksRows;
        syncButtonRows();
        syncField();
    }

    /** The page in front wants the rows' room ({@link com.termux.app.page.PageDock#fold}). */
    private boolean mFieldFolds;

    /** The rows under a page's field go, or come back; the card's edge moves there with the page on it. */
    void foldField(boolean folds) {
        if (mFieldFolds == folds) return;
        mFieldFolds = folds;
        if (mDockKind != DockLayoutKind.ASSISTANT) return;
        mFieldMoves = true;
        try {
            syncButtonRows();
        } finally {
            mFieldMoves = false;
        }
        syncField();
    }

    private boolean mFieldMoves;

    /**
     * The line has the rows' room too: a chat is open in the Dock ({@link com.termux.app.page.PlaceLine#setLine}). Asked
     * for as the view changes, and so from when that is measured on: the card goes from one height to the next once.
     */
    private boolean mLineAsksRows, mLineTakesRows;

    void lineTakesRows(boolean takes) {
        if (takes && !mLineAsksRows) {
            mOpenedFromDp[0] = fieldDp(DockLayoutKind.HOME, false);
            mOpenedFromDp[1] = fieldDp(DockLayoutKind.HOME, true);
        }
        mLineAsksRows = takes;
    }

    /** The room Home gave the line as the chat opened out of it, dp, without and with the keyboard; 0 where there was none. */
    @NonNull private final float[] mOpenedFromDp = new float[2];

    private float fieldDp(@NonNull DockLayoutKind kind, boolean typing) {
        DockFieldHolder field = fieldOf(kind);
        return field == null || isSaidBelow(kind, typing) ? 0f : field.roomDp();
    }

    /** The Assistant's widget in {@code kind}'s Dock says itself what the line would say over it. */
    private boolean isSaidBelow(@NonNull DockLayoutKind kind, boolean typing) {
        DockAssistant now = mFeed.assistant.value();
        DockLayout layout = now == null || kind == DockLayoutKind.ASSISTANT || foldsRows(kind) ? null : drawnLayout(kind);
        if (layout == null) return false;
        for (com.termux.app.controlbar.dock.DockRow row : layout.atRest().rows()) {
            if (row.isTop() || !row.shows(typing)) continue;
            for (DockItem item : row.itemsOf(0)) {
                if (item.isBlock() && item.block() == com.termux.app.controlbar.dock.DockBlock.ASSISTANT) return mView.assistantSays(row, item, now);
            }
        }
        return false;
    }

    /** {@link #isSaidBelow} of every Dock and both ways of the keyboard, a bit each. */
    private int mSaidBelow;

    private int saidBelow() {
        int said = 0;
        for (DockLayoutKind kind : DockLayoutKind.values()) {
            if (isSaidBelow(kind, false)) said |= 1 << 2 * kind.ordinal();
            if (isSaidBelow(kind, true)) said |= 2 << 2 * kind.ordinal();
        }
        return said;
    }

    /** The widget may say more or less by itself than it did: the line over the rows comes or goes with that. */
    private void syncSaidBelow() {
        int said = saidBelow();
        if (said == mSaidBelow) return;
        mSaidBelow = said;
        if (mPlaceLine == null || !mPlaceLine.isLent()) return;
        if (isSaidBelow(mDockKind, mTyping)) mPlaceLine.cut();
        // Once the line is as tall as what it says now: the card goes from one height to the next once.
        AtOnce.post(mView, this::fieldSized);
    }

    private void syncLine() {
        // In the editor the board is the Dock as it is with nothing going on.
        if (mPlaceLine != null) mPlaceLine.show(mStageKind == null && mDockKind != DockLayoutKind.ASSISTANT && takesField() && !mLineAway
            && !isSaidBelow(mDockKind, mTyping), mView.getVisibility(), asideAsked());
    }

    @Override
    public void onDockWidth() {
        syncSaidBelow();
    }

    @Override
    public boolean assistantLineSays() {
        return mPlaceLine != null && mPlaceLine.isLent() && !mLineAway && !isSaidBelow(mDockKind, mTyping);
    }

    private boolean foldsRows(@NonNull DockLayoutKind kind) {
        return foldsRows(kind, mTyping);
    }

    /** Whether {@code kind}'s Dock has no rows of its own under what stands in it, in front or not, while {@code typing}. */
    private boolean foldsRows(@NonNull DockLayoutKind kind, boolean typing) {
        if (kind != DockLayoutKind.ASSISTANT) return mLineTakesRows && !mLineAway && takesField();
        return mField != null && takesField() && (mFieldFolds && !typing || standsFree());
    }

    /** The page's field stands free of the bar, which draws nothing and still hears every swipe. */
    private boolean mFreed;
    @Nullable private java.util.function.Consumer<com.termux.app.page.PageDock.Free> mFreeTold;
    /** What the field was told it carries last. */
    @Nullable private List<com.termux.app.controlbar.dock.DockButton> mFreeOwn;
    private boolean mFreeChats;
    private int mWaiting, mFreeWaiting;

    /** {@code told} hears what the page's field carries of its Dock while it stands free; null on the bar's plate. */
    void setFreeField(@NonNull java.util.function.Consumer<com.termux.app.page.PageDock.Free> told) {
        mFreeTold = told;
        mFreeOwn = null;
        told.accept(null);
        syncField();
    }

    private boolean standsFree() {
        return mStageKind == null && mField != null && mField.isLent() && takesField() && FreeField.carries(drawnLayout(DockLayoutKind.ASSISTANT));
    }

    private void syncFree() {
        boolean stands = mFreeTold != null && standsFree(), here = stands && mDockKind == DockLayoutKind.ASSISTANT;
        DockLayout layout = stands ? drawnLayout(DockLayoutKind.ASSISTANT) : null;
        List<com.termux.app.controlbar.dock.DockButton> own = stands ? FreeField.own(layout) : null;
        boolean chats = stands && FreeField.leadsToChats(layout);
        if (mFreeTold != null && (own == null ? mFreeOwn != null : !own.equals(mFreeOwn) || chats != mFreeChats || mWaiting != mFreeWaiting)) {
            mFreeOwn = own;
            mFreeChats = chats;
            mFreeWaiting = mWaiting;
            mFreeTold.accept(own == null ? null : new com.termux.app.page.PageDock.Free(chats, mWaiting, ownButtons(own)));
        }
        if (here == mFreed) return;
        boolean wasAside = steppedAside();
        mFreed = here;
        stepAside(wasAside, mShownChanged, here ? PlaceMorph.OUT_MS : PlaceMorph.IN_MS);
        if (here && mShownChanged != null) mShownChanged.run();
    }

    @NonNull
    private List<com.termux.app.page.PageDock.Own> ownButtons(@NonNull List<com.termux.app.controlbar.dock.DockButton> own) {
        List<com.termux.app.page.PageDock.Own> out = new java.util.ArrayList<>();
        for (com.termux.app.controlbar.dock.DockButton button : own) out.add(new com.termux.app.page.PageDock.Own() {
            @Nullable @Override public Drawable icon() {
                return button.label() != null ? null : takesInk() ? toolGlyph(mView.getContext(), button.tap()) : mView.appIcon(button.tap(), () -> {
                    // Told again, with its icon.
                    mFreeOwn = null;
                    syncFree();
                });
            }
            @Override public boolean takesInk() { return button.tap().kind() != DockAct.Kind.APP; }
            @NonNull @Override public CharSequence words() {
                String legend = DockButtonLook.legend(mView.getContext(), button);
                return legend.isEmpty() ? name() : legend;
            }
            @NonNull @Override public CharSequence name() { return mView.nameOf(button.tap()); }
            @Override public void tap() { onDockAct(button.tap(), false); }
            @Override public boolean hasUp() { return button.up() != null; }
            @Override public void up() { if (button.up() != null) onDockAct(button.up(), false); }
        });
        return out;
    }

    private void syncField() {
        syncLine();
        if (mField == null) return;
        boolean here = (mStageKind == null ? mDockKind : mStageKind) == DockLayoutKind.ASSISTANT;
        // In the editor it only shows its place: a finger there is the board's.
        mField.setStaged(mStageKind != null);
        mField.show(here && takesField(), mView.getVisibility(), asideAsked());
        syncFree();
        // In another place's Dock it keeps the dress it left in, while it fades.
        if (!here || mFieldAloneTold == null) return;
        // Folded away the rows are a scroll off: the field says nothing for them.
        boolean alone = mFreed || mView.fieldAlone() && !foldsRows(mDockKind);
        if (mFieldAlone != null && mFieldAlone == alone) return;
        mFieldAlone = alone;
        mFieldAloneTold.accept(alone);
    }

    void setDockModel(@NonNull DockModel model) {
        mFeed.dockModel.set(model);
    }

    /** So many chats and agents wait for the user's answer: the Chats button says so. */
    public void setChatsWait(int waiting) {
        mFeed.chatsWait.set(waiting);
        mWaiting = waiting;
        syncFree();
    }

    /** Who gives the Assistant's widget its sign, and answers a tap on it. */
    public interface AssistantDoor {
        /** A sign of its own for each place that draws one. */
        @NonNull DockAssistantSign sign();

        /** What it writes a title in. */
        @NonNull android.graphics.Typeface serif();

        /** A widget with room for more than its state stands in some Dock, or none does. */
        void large(boolean stands);

        /**
         * A tap on {@code tap} of the widget, which showed {@code shown}. {@code at} says where it stands in the window now;
         * {@code beside}: down the screen's side.
         */
        void tapped(@NonNull DockAssistant.Tap tap, @NonNull DockAssistant shown, @NonNull java.util.function.Predicate<android.graphics.Rect> at, boolean beside);
    }

    @Nullable private AssistantDoor mAssistantDoor;

    public void setAssistantDoor(@Nullable AssistantDoor door) {
        mAssistantDoor = door;
        if (door != null) door.large(mLargeAssistant);
    }

    @Override
    @NonNull
    public android.graphics.Typeface assistantSerif() {
        return mAssistantDoor == null ? android.graphics.Typeface.SERIF : mAssistantDoor.serif();
    }

    /** Some Dock has a widget of the Assistant's more than a line tall. */
    private boolean mLargeAssistant;

    private void syncLargeAssistant() {
        boolean large = false;
        for (DockLayoutKind kind : DockLayoutKind.values()) {
            DockLayout layout = drawnLayout(kind);
            if (layout == null) continue;
            for (com.termux.app.controlbar.dock.DockRow row : layout.rows()) {
                if (row.isTop()) continue;
                for (DockItem item : row.itemsOf(0)) large |= item.isBlock() && item.block() == com.termux.app.controlbar.dock.DockBlock.ASSISTANT && item.height() > 1;
            }
        }
        if (large == mLargeAssistant) return;
        mLargeAssistant = large;
        if (mAssistantDoor != null) mAssistantDoor.large(large);
    }

    /** What the Assistant's widget shows, on the Dock and in the top row. */
    public void setAssistant(@NonNull DockAssistant now) {
        mFeed.assistant.set(now);
        syncSaidBelow();
    }

    @Override
    @Nullable
    public DockAssistantSign assistantSign() {
        return mAssistantDoor == null ? null : mAssistantDoor.sign();
    }

    @Override
    public void onAssistant(@NonNull ControlBarView from, @NonNull DockAssistant.Tap tap, @NonNull DockAssistant shown) {
        if (mAssistantDoor == null) return;
        mAssistantDoor.tapped(tap, shown, out -> from.isShown() && from.itemInWindow(com.termux.app.controlbar.dock.DockBlock.ASSISTANT, out),
            isRail(from));
    }

    /** Where the button, tool or item of {@code action} stands in the window; false when the Dock has none. */
    boolean actionInWindow(@NonNull String action, @NonNull android.graphics.Rect out) {
        return ControlBarView.MODEL_ACTION.equals(action) && mView.itemInWindow(com.termux.app.controlbar.dock.DockBlock.MODEL, out)
            || mView.buttonInWindow(DockAct.action(action), out);
    }

    /**
     * {@code kind}'s layout as {@link #syncButtonRows} would give it to the view, measured without it. A side Dock
     * ({@code rail}) has its rows whatever the one in front does: nothing stands in it in their place.
     */
    @NonNull
    private DockButtonRows restRows(@NonNull DockLayoutKind kind, boolean rail, boolean typing) {
        DockLayout layout = drawnLayout(kind);
        boolean open = !rail && foldsRows(kind, typing);
        // A chat open in the Dock takes its room from the Workspaces. Over Home it stands: the widgets, which made room for
        // the line, stay where they are as that opens.
        boolean over = isOver(kind);
        return DockButtonRows.of(layout == null || open && !over ? null : layout.atRest(), ControlBarPlacement.Place.of(kind.onHome()))
            .withField(over ? mOpenedFromDp[0] : fieldDp(kind, false), over ? mOpenedFromDp[1] : fieldDp(kind, true));
    }

    /** Whether a Workspace's Dock in {@code form} has the keyboard's handle under it, Home in front or not. */
    boolean workspaceHasKeyboardHandle(@NonNull ControlBarForm form) {
        return form.ridesKeyboard() && mHost.keyboardHandle().applies();
    }

    /** Ctrl, Alt, Shift and Fn's shared state, which armed and locked modifier buttons show. */
    public void setModifiers(@Nullable ExtraKeyModifiers modifiers) {
        if (mModifiers == modifiers) return;
        if (mModifiers != null) mModifiers.removeListener(mModifierListener);
        mModifiers = modifiers;
        if (modifiers != null) modifiers.addListener(mModifierListener);
        syncModifiers();
    }

    private void syncModifiers() {
        ExtraKeyModifiers modifiers = mModifiers;
        DockButtonLook.State[] looks = new DockButtonLook.State[DockAct.MODIFIERS.size()];
        for (int i = 0; i < looks.length; i++) {
            ExtraKeyModifiers.State state = modifiers == null ? ExtraKeyModifiers.State.OFF
                : modifiers.state(com.termux.shared.termux.extrakeys.SpecialButton.valueOf(
                    DockAct.MODIFIERS.get(i).toUpperCase(java.util.Locale.ROOT)));
            looks[i] = state == ExtraKeyModifiers.State.ARMED ? DockButtonLook.State.ARMED
                : state == ExtraKeyModifiers.State.LOCKED ? DockButtonLook.State.LOCKED : null;
        }
        mFeed.modifierLooks.set(looks);
    }

    /** The kind the rows were last set for. */
    @Nullable private DockLayoutKind mStoodKind;

    /** The layout in front's button rows to the view, and its App buttons' icons. */
    private void syncButtonRows() {
        syncFrequentApps(false);
        syncStatusItems();
        if (mStageKind != null) {
            syncStage();
            return;
        }
        // A layout that cannot be read leaves no Dock. A steady layout keeps its keyboard-down rows
        // while typing (DockLayout#atRest).
        DockLayout layout = drawnLayout(mDockKind);
        if (layout != null) layout = layout.atRest();
        syncStatusItems();
        mView.setPinnedLook(layout == null ? PinnedLook.DEFAULT : layout.look());
        mView.setFrequentKind(mDockKind);
        boolean folds = foldsRows(mDockKind);
        DockButtonRows rows = DockButtonRows.of(folds ? null : layout,
            ControlBarPlacement.Place.of(mDockKind.onHome())).withField(fieldDp(mDockKind, false), fieldDp(mDockKind, true));
        syncLine();
        if (mItemMove != null) {
            // Asked again with nothing changed (a window's mark, another front): the carry goes on.
            if (mDockKind == mMoveKind && mItemMove.before().equals(mDockLayouts) && rows.equals(mMoveRows)) return;
            mView.cancelItemCarry();
        }
        // A shell's Dock with no app deck gives its row to the typed app search's matches.
        mView.setMatchesMayGiveWay(mDockKind == DockLayoutKind.TERMINAL);
        // The kind's kept page, unless the layout no longer has it (then its first, kept so).
        int page = DockPages.pageOf(sDockPages[mDockKind.ordinal()], rows.pages());
        // A Dock that is only drawn for a picture may have fewer: the user's stays on its page.
        if (!folds && !AtOnce.on()) sDockPages[mDockKind.ordinal()] = page;
        DockLayoutKind stood = mStoodKind;
        mStoodKind = mDockKind;
        // From Home's Dock to the Assistant's and back; with a Workspace the whole place changes.
        if (stood != null && stood != mDockKind && stood.onHome() && mDockKind.onHome()) mView.changeHomeLayout();
        if (!rows.equals(mView.buttonRows())) {
            // The App buttons' icons follow what the view places (DockButtonArt).
            if (mPlayerMoves) mView.moveButtonRows(rows);
            else if (mFieldMoves) mView.foldButtonRows(rows);
            else mView.setButtonRows(rows, mLandsItem);
            syncAzRow();
        }
        mView.syncFrequentKind();
        mView.setDockPage(page);
    }

    /** Whether a placed item's form reads the last minute, as last worked out ({@link #syncStatusItems}). */
    private boolean mWantsHistory;

    @androidx.annotation.VisibleForTesting
    boolean wantsHistoryForTest() {
        return mWantsHistory;
    }

    /** Whether the Dock in front, and Home's top row while Home is in front, hold a reading. */
    private boolean mDockReadings;
    private boolean mTopReadings;
    /** Whether Home's top row holds anything. */
    private boolean mTopHeld;
    /** Whether a Workspace's top row holds anything (the layout in front off Home, else Terminal's). */
    private boolean mWorkspaceTopHeld;
    /** Whether the top row of the layout in front holds anything, so the top bar may stand. */
    private boolean mFrontTopHeld;

    /**
     * Which status items stand where, read from the layouts: the readings the Dock in front and
     * Home's top row hold are the ones whose sources run, and Home's Dock is as thick as its rows.
     */
    private void syncStatusItems() {
        DockLayout front = drawnLayout(mDockKind);
        DockLayout home = mDockKind == DockLayoutKind.HOME ? front : drawnLayout(DockLayoutKind.HOME);
        java.util.Set<com.termux.app.controlbar.dock.DockBlock> dock =
            java.util.EnumSet.noneOf(com.termux.app.controlbar.dock.DockBlock.class);
        boolean homeStatus = false;
        boolean richHistory = false;
        boolean richHardware = false;
        if (front != null) {
            for (com.termux.app.controlbar.dock.DockRow row : front.rows()) {
                if (row.isTop()) continue;
                for (List<DockItem> page : row.pages()) {
                    for (DockItem item : page) {
                        if (!item.isBlock()) continue;
                        dock.add(item.block());
                        richHistory |= DockItemForm.readsHistory(item.block(), itemDp(item, row), item.height());
                        richHardware |= DockItemForm.readsHardware(item.block(), itemDp(item, row), item.height());
                    }
                }
            }
        }
        if (home != null) {
            for (com.termux.app.controlbar.dock.DockRow row : home.rows()) {
                if (row.isTop()) continue;
                for (DockItem item : row.itemsOf(0)) homeStatus |= item.isBlock() && item.block().isStatus();
            }
        }
        // The top bar draws the top row of the layout in front: Home's over Home, a Workspace's over
        // its panes.
        DockLayout above = mDockKind.hasTop() ? front : home;
        List<DockItem> top = com.termux.app.controlbar.dock.StatusItems.top(above);
        java.util.Set<com.termux.app.controlbar.dock.DockBlock> placed = java.util.EnumSet.copyOf(dock);
        boolean topReadings = false;
        for (DockItem item : top) {
            if (!item.isBlock()) continue;
            placed.add(item.block());
            topReadings |= item.block().isReading();
            // A wide reading there still draws its bars.
            richHistory |= DockItemForm.readsHistory(item.block(), itemDp(item, null), item.height());
            richHardware |= DockItemForm.readsHardware(item.block(), itemDp(item, null), item.height());
        }
        syncNotes(front, top);
        // A player gone while nothing plays is still read, so it comes back with what plays.
        DockLayout stored = dockLayout(mDockKind);
        if (stored != front && stored != null) {
            for (com.termux.app.controlbar.dock.DockRow row : stored.rows()) {
                if (!row.holds(com.termux.app.controlbar.dock.DockBlock.MEDIA)) continue;
                placed.add(com.termux.app.controlbar.dock.DockBlock.MEDIA);
                if (row.isTop()) topReadings = true;
                else dock.add(com.termux.app.controlbar.dock.DockBlock.MEDIA);
            }
        }
        boolean dockReadings = false;
        for (com.termux.app.controlbar.dock.DockBlock block : dock) dockReadings |= block.isReading();
        // The editor's sheet offers each reading with its value. The weather and the graphics processor
        // are read only where they stand: one asks a server, the other needs Shizuku or root.
        if (mStageBoard) {
            dockReadings = true;
            java.util.Collections.addAll(placed, com.termux.app.controlbar.dock.DockBlock.CPU,
                com.termux.app.controlbar.dock.DockBlock.MEMORY, com.termux.app.controlbar.dock.DockBlock.BATTERY,
                com.termux.app.controlbar.dock.DockBlock.MEDIA);
        }
        mDockReadings = dockReadings;
        mTopReadings = topReadings;
        boolean topHeld = !com.termux.app.controlbar.dock.StatusItems.top(home).isEmpty();
        // A Workspace's panes start under its bar: the layout in front off Home, else Terminal's.
        DockLayout workspace = mDockKind.onHome() ? drawnLayout(DockLayoutKind.TERMINAL) : front;
        boolean workspaceHeld = !com.termux.app.controlbar.dock.StatusItems.top(workspace).isEmpty();
        // Turned on its side the phone is wide and low: its rows on top share their lines, two to each.
        boolean sideways = mView.form().isRail();
        float homeDp = StatusPlacement.topBarDp(com.termux.app.controlbar.dock.StatusItems.topRows(home, sideways));
        float workspaceDp = StatusPlacement.topBarDp(com.termux.app.controlbar.dock.StatusItems.topRows(workspace, sideways));
        boolean topMoved = topHeld != mTopHeld || workspaceHeld != mWorkspaceTopHeld
            || homeDp != mHomeTopDp || workspaceDp != mWorkspaceTopDp;
        mTopHeld = topHeld;
        mWorkspaceTopHeld = workspaceHeld;
        mHomeTopDp = homeDp;
        mWorkspaceTopDp = workspaceDp;
        mWorkspaceTopEndDp = StatusPlacement.topEndRowDp(com.termux.app.controlbar.dock.StatusItems.topRows(workspace, sideways));
        int sheetBefore = topSheetBottomPx();
        mFrontTopHeld = !top.isEmpty();
        // With no top row in front the bar leaves as it stands: a new height would be a layout for nothing.
        if (mFrontTopHeld) sizeTopBar(StatusPlacement.topBarDp(com.termux.app.controlbar.dock.StatusItems.topRows(above, sideways)));
        // A rail starts under it.
        if (sheetBefore != topSheetBottomPx() && mAzRowListener != null) mAzRowListener.run();
        mReadingsOff.clear();
        for (ReadingKind kind : ReadingKind.values()) {
            if (!placed.contains(com.termux.app.controlbar.dock.StatusItems.blockOf(kind))) mReadingsOff.add(kind);
        }
        mWantsHistory = richHistory;
        if (mReadings != null) {
            mReadings.setOff(mReadingsOff);
            mReadings.setGpu(placed.contains(com.termux.app.controlbar.dock.DockBlock.GPU));
            mReadings.setRich(richHistory, richHardware);
            mReadings.setItems(dockReadings || topReadings);
        }
        // With no layout read there is no Dock: status reads as in the Dock, so the top bar asks nothing.
        setStatusInDock(home == null || homeStatus);
        // The top spot draws the top row as the Dock draws any row.
        if (mTopBar != null) mTopBar.setFrequentKind(mDockKind.hasTop() ? mDockKind : DockLayoutKind.HOME);
        mFeed.topPinnedLook.set(above == null ? PinnedLook.DEFAULT : above.look());
        mFeed.topButtonRows.set(DockButtonRows.ofTop(com.termux.app.controlbar.dock.StatusItems.topAsDock(above, sideways),
            ControlBarPlacement.Place.of(mDockKind.onHome())));
        if (mTopBar != null) mTopBar.syncFrequentKind();
        // The top bar came or went: Home's pages start under it.
        if (topMoved && mTopHeldListener != null) mTopHeldListener.run();
        pushReading();
        syncStatusOnScreen();
        if (!dockReadings && !topReadings) closeReadingCard();
    }

    // ---- the Dock editor's stage (ADR 0051) -------------------------------------------------------

    /** The layout kind the Dock editor stages, or null while nothing is staged. */
    @Nullable private DockLayoutKind mStageKind;
    /** The keyboard state and the page the editor stages it in. */
    private boolean mStageTyping;
    private int mStagePage;
    /** The stage brought a hidden Dock up ({@link #raise}); {@link #clearStage} lowers it again. */
    private boolean mStageRaised;
    /** Whether the stage stands as the editor's board (every row, the page line): only while Arrange says so; else the miniature's Dock in use. */
    private boolean mStageBoard;
    /** Whether the Dock is the Dock editor's stage now. */
    public boolean isStaged() {
        return mStageKind != null;
    }
    @Nullable private EditorStage mEditorStage;
    /** Edit mode's ear for the layout in front changing while staged ({@link DockEditorStage#setFrontListener}). */
    @Nullable private Runnable mStageFrontListener;

    /**
     * The Dock as the Dock editor uses it ({@link DockEditorStage}): it stands in the layout being
     * arranged, from the store, and answers where everything stands.
     */
    @NonNull
    public DockEditorStage editorStage() {
        if (mEditorStage == null) mEditorStage = new EditorStage();
        return mEditorStage;
    }

    /** The glyph {@code act} wears on the Dock, as a drawable resource; 0 for none. */
    @androidx.annotation.DrawableRes
    public static int toolGlyphRes(@NonNull DockAct act) {
        return DockActionFace.icon(act);
    }

    /**
     * The icon the Dock draws for {@code act}: a bar tool's glyph (Search, Navigation, the Text
     * field's keyboard...) or the icon of any other launcher action that has one; null for an act
     * with none. A fresh drawable each
     * call for the caller to keep (a chip's icon): it draws it into its own rectangle with
     * {@code setBounds} and tints it with {@code setTint}, as the Dock tints it with its ink.
     */
    @Nullable
    public static Drawable toolGlyph(@NonNull Context context, @NonNull DockAct act) {
        int glyph = DockActionFace.icon(act);
        if (glyph == 0) return null;
        Drawable drawable = androidx.core.content.ContextCompat.getDrawable(context, glyph);
        return drawable == null ? null : drawable.mutate();
    }

    /** The name of launcher action {@code id}, or null when it has none: the editor's chips say it. */
    @Nullable
    public static String actionName(@NonNull Context context, @NonNull String id) {
        return DockActionFace.name(context, id);
    }

    /** A valued button's value as its card says it ({@link DockActionFace#valueName}). */
    @NonNull
    public static String actionValueName(@NonNull Context context,
                                         @NonNull com.termux.app.controlbar.dock.DockCatalogue.Button listed,
                                         @NonNull String chosen) {
        return DockActionFace.valueName(context, listed, chosen);
    }

    /** The layout kind of the pane in front ({@link DockButtonRows#kindOf}). */
    @NonNull
    public DockLayoutKind frontLayoutKind() {
        return mDockKind;
    }

    /**
     * Stands {@code kind}'s layout on the grid in the keyboard state {@code typing} with
     * {@code page} in front, clamped to its pages; the kept page of the kind is left as it is.
     */
    private void showStage(@NonNull DockLayoutKind kind, boolean typing, int page) {
        mStageKind = kind;
        mStageTyping = typing;
        mStagePage = page;
        // Every item stands while the Dock is edited, a player with nothing playing too.
        if (com.termux.app.controlbar.dock.PlayerAway.asked(dockLayout(mDockKind))) syncStatusItems();
        // The Dock is the editor's stage: a hidden one is brought up as edit mode brings it (raise),
        // and clear() puts it back as it was.
        if (!mStageRaised) mStageRaised = raise();
        syncStage();
        syncField();
        // On the grid the letters are not the bar's: the joined row goes while staged.
        syncAzRow();
    }

    /** Back to the layout of the pane in front, its page, touch and nodes; nothing when not staged. */
    private void clearStage() {
        if (mStageKind == null) return;
        mStageKind = null;
        if (mStageBoard) {
            mStageBoard = false;
            syncStatusItems();
            syncStatusOnScreen();
        }
        mStagePreview = null;
        mView.holdStageGeometry(false);
        if (mStageRaised) {
            mStageRaised = false;
            lower();
        }
        mView.setStaged(false, null);
        syncButtonRows();
        syncField();
        syncAzRow();
    }

    /** The staged Dock with a drop tried out ({@link DockEditorStage#preview}); null for the stored one. */
    @Nullable private DockLayout mStagePreview;
    /** The next staged rows slide to their places. */
    private boolean mStageGlides;

    /** The staged layout to the view, read from the store again (each editor step saves through it). */
    private void syncStage() {
        DockLayoutKind kind = mStageKind;
        if (kind == null) return;
        DockLayout staged = mStagePreview != null ? mStagePreview : dockLayout(kind);
        ControlBarPlacement.Place place = ControlBarPlacement.Place.of(kind.onHome());
        // A steady layout stands keyboard-down: the rows it shows at rest, at their stored indices
        // (the editor's spots name the stored rows, so the miniature is not built from atRest()).
        boolean typing = mStageTyping && (staged == null || !staged.steady());
        DockButtonRows rows = stagedRows(staged, typing, place);
        // The Dock stands still under a carry: a row does not shrink because its tallest item is held.
        if (mStagePreview != null) rows.takeHeights(stagedRows(dockLayout(kind), typing, place));
        mView.setStaged(true, stageRows(kind));
        mView.setPinnedLook(staged == null ? PinnedLook.DEFAULT : staged.look());
        syncFrequentApps(false);
        mView.setFrequentKind(kind);
        mView.setButtonRows(rows, mStageGlides);
        mView.syncFrequentKind();
        mView.setDockPage(Math.max(0, Math.min(mStagePage, rows.pages(typing) - 1)));
    }

    @NonNull
    private DockButtonRows stagedRows(@Nullable DockLayout layout, boolean typing,
                                      @NonNull ControlBarPlacement.Place place) {
        // At the side nothing is arranged, so the Dock has no top row, empty rows or new places there.
        return (mStageBoard && !mView.form().isRail() || layout == null ? DockButtonRows.staged(layout, typing, place)
            : DockButtonRows.stagedInUse(layout, layout, typing, place)).withField(mStageKind != DockLayoutKind.ASSISTANT ? 0f : fieldDp(mStageKind, false));
    }

    /**
     * The place whose blocks {@code kind}'s layout draws when that place is not in front: Home's
     * own rows (its chip, its pages' marks) for Home's layout on a Workspace page; for a Terminal
     * or Linux apps layout on Home, the first Workspace the desktop lists (else Workspace 1) with
     * no panes, so its capsule lists the real Workspaces and no pips. Null: the front's own.
     */
    @Nullable
    private ControlBarRows stageRows(@NonNull DockLayoutKind kind) {
        boolean home = kind.onHome();
        if (mRows == null || mRows.home == home) return null;
        ControlBarFront front;
        if (home) {
            front = homeFront();
        } else {
            List<ControlBarFront.Workspace> workspaces = mDesktop.workspaces();
            int number = workspaces.isEmpty() ? 1 : workspaces.get(0).number;
            front = ControlBarFront.workspace(number, null, Collections.<ControlBarFront.Pane>emptyList(), -1L)
                .withWorkspaces(workspaces).withDisplayLevel(mDesktop.displayLevel()).withAiPage(mAiPage.shows());
        }
        return ControlBarRows.of(front, mHost.drawerToolShown(), mStoredTools);
    }

    /** The bar as {@link DockEditorStage}: every call on the main thread, as the editor makes them. */
    private final class EditorStage implements DockEditorStage, View.OnAttachStateChangeListener {

        EditorStage() {
            // A way out that cannot hang: the preview ends with the bar's view.
            mView.addOnAttachStateChangeListener(this);
        }

        @Override
        public void show(@NonNull DockLayoutKind kind, boolean typing, int page) {
            showStage(kind, typing, page);
        }

        @Override
        public void clear() {
            clearStage();
        }

        @Override
        public void setBoard(boolean board) {
            if (mStageBoard == board) return;
            mStageBoard = board;
            syncStatusItems();
            syncStatusOnScreen();
            syncStage();
        }

        @Override
        public void landFrom(@NonNull com.termux.app.controlbar.dock.DockItem item, float left, float top,
                             float right, float bottom) {
            mView.landFrom(item, new android.graphics.RectF(left, top, right, bottom));
        }

        @Override
        public void preview(@Nullable DockLayout layout) {
            if (mStageKind == null || java.util.Objects.equals(layout, mStagePreview)) return;
            if (layout != null) mView.holdStageGeometry(true);
            mStagePreview = layout;
            mStageGlides = true;
            try {
                syncStage();
            } finally {
                mStageGlides = false;
            }
            if (layout == null) mView.holdStageGeometry(false);
        }

        @NonNull
        @Override
        public Geometry geometry() {
            return mView.stageGeometry();
        }

        @Override
        public boolean drawPart(@NonNull Box box, @NonNull android.graphics.Canvas canvas) {
            return mView.drawStagedPart(box.left, box.top, canvas);
        }

        @Nullable
        @Override
        public android.graphics.Picture picture(@NonNull com.termux.app.controlbar.dock.DockBlock block, int width) {
            return mView.blockPicture(block, width);
        }

        @Nullable
        @Override
        public android.graphics.Picture pictureWide(@NonNull com.termux.app.controlbar.dock.DockBlock block,
                                                    int widthPx) {
            return mView.blockPictureWide(block, widthPx);
        }

        @Override
        public void setListener(@Nullable Listener listener) {
            mView.setStageListener(listener);
        }

        @Override
        public void setFrontListener(@Nullable Runnable listener) {
            mStageFrontListener = listener;
        }

        @Override
        public void onViewAttachedToWindow(@NonNull View view) { }

        @Override
        public void onViewDetachedFromWindow(@NonNull View view) {
            clearStage();
        }
    }

    // ---- the Dock's pages (ADR 0051) -------------------------------------------------------------

    /**
     * The page in front of each layout kind's turning rows (0-based), kept while the process lives:
     * the Dock comes back on the page it was left on, unless that page is gone.
     */
    private static final int[] sDockPages = new int[DockLayoutKind.values().length];

    /** Forgets every kept page, for tests. */
    static void resetDockPages() {
        java.util.Arrays.fill(sDockPages, 0);
    }

    /** The page in front of {@code kind}'s turning rows (0-based). */
    public int dockPage(@NonNull DockLayoutKind kind) {
        return DockPages.pageOf(sDockPages[kind.ordinal()], dockPageCount(kind));
    }

    /** How many pages {@code kind}'s layout turns through; 1 with no layout. */
    public int dockPageCount(@NonNull DockLayoutKind kind) {
        return DockPages.pageCount(dockLayout(kind));
    }

    /** How many pages row {@code row} of {@code kind}'s layout has ({@link DockRow#pageCount}); 0 for no such row. */
    public int dockRowPageCount(@NonNull DockLayoutKind kind, int row) {
        DockLayout layout = dockLayout(kind);
        if (layout == null || row < 0 || row >= layout.rows().size()) return 0;
        return layout.rows().get(row).pageCount();
    }

    /**
     * Brings page {@code page} (0-based) of {@code kind}'s turning rows in front: at once when that
     * layout is in front, else when it next is. A page the layout does not have is its first.
     */
    public void setDockPage(@NonNull DockLayoutKind kind, int page) {
        sDockPages[kind.ordinal()] = DockPages.pageOf(page, dockPageCount(kind));
        if (kind == mDockKind) mView.setDockPage(sDockPages[kind.ordinal()]);
    }

    @Nullable
    private DockLayout dockLayout(@NonNull DockLayoutKind kind) {
        DockLayouts layouts = mDockLayouts;
        try {
            return layouts == null ? null : layouts.of(kind);
        } catch (RuntimeException e) {
            return null;
        }
    }

    /** Whether a Now playing item that goes away while nothing plays stands now. */
    @NonNull private final PlayerPresence mPlayerPresence =
        new PlayerPresence(this::onPlayerCameOrWent, () -> this.mMediaCardShown);
    /** The status card is open on what plays: its item stays until it closes. */
    private boolean mMediaCardShown;
    /** The next rows differ by a player that came or went ({@link ControlBarView#moveButtonRows}). */
    private boolean mPlayerMoves;

    /**
     * {@code kind}'s layout as it is drawn outside the editor, which shows and edits what is stored:
     * without a player that goes away while nothing plays ({@link com.termux.app.controlbar.dock.PlayerAway}).
     */
    @Nullable
    private DockLayout drawnLayout(@NonNull DockLayoutKind kind) {
        return drawn(dockLayout(kind));
    }

    @Nullable
    private DockLayout drawn(@Nullable DockLayout layout) {
        return layout == null || mStageKind != null || mPlayerPresence.here() ? layout
            : com.termux.app.controlbar.dock.PlayerAway.without(layout);
    }

    private boolean aPlayerGoesAway() {
        for (DockLayoutKind kind : DockLayoutKind.values()) {
            if (com.termux.app.controlbar.dock.PlayerAway.asked(dockLayout(kind))) return true;
        }
        return false;
    }

    private void onPlayerCameOrWent() {
        mPlayerMoves = true;
        mFeed.topMoves = true;
        try {
            syncButtonRows();
        } finally {
            mPlayerMoves = false;
            mFeed.topMoves = false;
        }
    }

    /** The tools each place holds changed (or were read): the rows are read again. */
    public void setStoredTools(@Nullable ControlBarRows.StoredTools stored) {
        mStoredTools = stored;
        onFrontChanged();
    }

    /**
     * Docked's one sheet ({@link DockedSheet}): {@code joins} while the bar is part of it (a hairline
     * where the palette meets its row), {@code keyboardSeam} while the launcher's keyboard stands
     * under it (a hairline along its bottom).
     */
    public void setSheet(boolean joins, boolean keyboardSeam) {
        mView.setSheet(joins, keyboardSeam);
    }

    /**
     * Whether the bar's glass is the sheet behind the launcher's keyboard
     * ({@link DockedSheet#sheetBehindKeyboard}, read by {@link ControlBarLayout}): the keyboard and
     * the peek card then paint no glass of their own.
     */
    public boolean sheetBehindKeyboard() {
        return mSheetBehind;
    }

    private boolean mSheetBehind;

    /** How much of the sheet behind it the launcher's keyboard covers on this frame, 0 to 1. */
    public void setSheetCovered(float covered) {
        mView.setFootCovered(covered);
    }

    /** Told when the bar shows or hides ({@link #setOnShownChanged}). */
    @Nullable private Runnable mShownChanged;

    /** What hears the bar show, hide or go under the drawer's sheet: the layout, for the sheet. */
    public void setOnShownChanged(@Nullable Runnable shownChanged) {
        mShownChanged = shownChanged;
    }

    /** Told when the bar's glass becomes, or stops being, the sheet behind the keyboard. */
    @Nullable private Runnable mSheetBehindChanged;

    /**
     * What hears the bar's glass become, or stop being, the sheet behind the launcher's keyboard
     * ({@link #sheetBehindKeyboard}): the keyboard, which dresses its host again.
     */
    public void setOnSheetBehindKeyboardChanged(@Nullable Runnable sheetBehindChanged) {
        mSheetBehindChanged = sheetBehindChanged;
    }

    /** {@link #sheetBehindKeyboard}, set on a change only. */
    public void setSheetBehindKeyboard(boolean behind) {
        if (mSheetBehind == behind) return;
        mSheetBehind = behind;
        // The peek card stands on the sheet, or on its own glass again.
        if (behind) {
            syncPeekGlass(false);
            mKeyboardPeek.setGlass(null);
            inkKeyboardPeek();
        } else {
            restyle(false);
        }
        if (mSheetBehindChanged != null) mSheetBehindChanged.run();
    }

    /** The edge the bar stands flush against now ({@link #setFlush}); its glass is rimmed elsewhere. */
    @NonNull
    public ControlBarPlacement.FlushEdge flushEdge() {
        return mFlush;
    }

    /** The bar's corners on {@code edge} are square while it stands flush there (Docked). */
    public void setFlush(@NonNull ControlBarPlacement.FlushEdge edge) {
        if (mFlush == edge) return;
        mFlush = edge;
        mView.setFlush(edge);
        // Its glass is cut again: square on the flush edge, or round all round.
        restyle();
    }

    /**
     * How far the card runs on past the bar's flush edge on this frame ({@code footPx}) and the most it
     * ever does ({@code reachPx}), px: below a row ({@link ControlBarPlacement#footPx}), out to the
     * screen's side from a rail ({@link ControlBarPlacement#sideFootPx}). The glass is laid the whole
     * reach once, so a frame moves only the outline; a new reach dresses the glass again.
     */
    public void setFoot(int footPx, int reachPx) {
        int reach = Math.max(0, reachPx);
        mView.setFootPx(Math.min(footPx, reach));
        if (mFootReachPx == reach) return;
        mFootReachPx = reach;
        mView.setFootReachPx(reach);
        restyle(false);
    }

    /** How far a rail's card runs on past the bar to the screen's side, under a camera there, px. */
    public int sideFootPx() {
        return mView.form().isRail() ? mView.footPx() : 0;
    }

    /**
     * The status row's pieces in the Dock as a screen box ({left, top, right, bottom} into
     * {@code out}); false when status stands elsewhere or draws nothing there.
     */
    public boolean statusOnScreen(@NonNull int[] out) {
        android.graphics.RectF box = new android.graphics.RectF();
        if (!mView.statusBounds(box)) return false;
        mView.getLocationOnScreen(out);
        int x = out[0];
        int y = out[1];
        out[0] = x + Math.round(box.left);
        out[1] = y + Math.round(box.top);
        out[2] = x + Math.round(box.right);
        out[3] = y + Math.round(box.bottom);
        return true;
    }

    /** Edit mode is open, or gone ({@link ControlBarView#setEditing}). */
    public void setEditing(boolean editing) {
        mView.setEditing(editing);
    }

    /** Whether the pane in front is full screen: the bar is a handle or raised over it. */
    public boolean isFullScreen() {
        return mFull.fullScreen();
    }

    /** Where the bar stands in full screen. */
    @NonNull
    public FullScreenBar.Mode fullScreenMode() {
        return mFull.mode();
    }

    /**
     * The pane in front went full screen, or came back: the bar goes down to the handle, or is
     * in its place again.
     */
    void setFullScreen(boolean fullScreen) {
        boolean changed = fullScreen ? mFull.enter() : mFull.leave();
        if (!changed) return;
        // The bar goes down as the pane grows over its place, and comes up as the pane goes back.
        float from = mRaiseOffsetPx;
        boolean shown = mView.getVisibility() == View.VISIBLE;
        cancelRaise();
        mHandler.removeCallbacks(mIdle);
        boolean moves = slides() && (fullScreen ? shown && !mRaised : from > 0f || !shown);
        mGoingDown = fullScreen && moves;
        mPeekGoesDown = mGoingDown && keyboardHandleShown();
        passKeyboard(moves && onKeyboard());
        showForState();
        if (mFullScreenHost != null) mFullScreenHost.onFullScreenChanged(mFull.fullScreen());
        if (!moves) return;
        float below = belowPx();
        slideBar(fullScreen || shown ? from : below, fullScreen ? below : 0f,
            com.termux.app.tiling.desktop.StackMotion.moveMs(mView.getContext()), moveEase());
    }

    /** The bar goes down, or a rail aside, out of sight as its pane goes full screen: drawn until it is there. */
    private boolean mGoingDown;
    /** The keyboard's peek card stood under it, and goes with it. */
    private boolean mPeekGoesDown;

    /** The clock of the panes' moves ({@code StackMotion}): the bar and the pane go together. */
    @NonNull
    private static android.animation.TimeInterpolator moveEase() {
        float[] ease = com.termux.app.tiling.desktop.StackMotion.EASE;
        return new android.view.animation.PathInterpolator(ease[0], ease[1], ease[2], ease[3]);
    }

    /** Whether the bar slides to its place; before the activity listens it is not on screen yet, and stands there. */
    private boolean slides() {
        return mFullScreenHost != null && !mFullScreenHost.reducedMotion()
            && android.animation.ValueAnimator.areAnimatorsEnabled()
            && com.termux.app.tiling.desktop.StackMotion.moveMs(mView.getContext()) > 0L;
    }

    /** Where the keyboard under the bar begins, px from the top of the bar's place; -1: none is up. */
    private float mKeyboardEdgePx = -1f;

    /** Whether {@link #mRaiseOffsetPx} is sideways: a rail leaves through the side it stands at. */
    private boolean goesAside() {
        return mView.form().isRail();
    }

    /** How far below its place the bar is drawn on its way to or from full screen, px. */
    private float raiseDownPx() {
        return goesAside() ? 0f : mRaiseOffsetPx;
    }

    /** How far beside its place, px, to the left below 0. */
    private float raiseAsidePx() {
        return !goesAside() || mRaiseOffsetPx == 0f ? 0f : mRailLeft ? -mRaiseOffsetPx : mRaiseOffsetPx;
    }

    /** Whether the rail stands at the screen's left, as it last set off. */
    private boolean mRailLeft;

    /** How far aside the rail is out of sight. */
    private float asidePx() {
        mKeyboardEdgePx = -1f;
        int away = mFullScreenHost == null ? 0 : mFullScreenHost.railAwayPx();
        mRailLeft = away < 0;
        return Math.abs(away);
    }

    /**
     * How far down the bar is out of sight: its height, and what it stands on. It goes no further than the
     * keyboard. A rail: how far aside.
     */
    private float belowPx() {
        if (goesAside()) return asidePx();
        int gap = mFullScreenHost == null || mView.getHeight() <= 0 ? -1 : mFullScreenHost.keyboardGapPx();
        mKeyboardEdgePx = gap < 0 ? -1f : mView.getHeight() + gap;
        if (mKeyboardEdgePx >= 0f) return mKeyboardEdgePx;
        float height = mView.getHeight() > 0 ? mView.getHeight()
            : ControlBarPlacement.thicknessDp(mView.form(), place(), false, mView.statusInDock(),
                thicknessDp(mView.form(), mView.typing()))
                * mView.getResources().getDisplayMetrics().density;
        View root = mView.getRootView();
        if (mView.getHeight() <= 0 || root == null || root.getHeight() <= 0) return height;
        int[] at = new int[2];
        mView.getLocationInWindow(at);
        return Math.max(height, root.getHeight() - (at[1] - mView.getTranslationY()));
    }

    /** Moves the bar from {@code from} to {@code to} px below its place. */
    private void slideBar(float from, float to, long durationMs, @NonNull android.animation.TimeInterpolator ease) {
        setRaiseOffset(from);
        android.animation.ValueAnimator animation = android.animation.ValueAnimator.ofFloat(from, to);
        animation.setDuration(durationMs);
        animation.setInterpolator(ease);
        animation.addUpdateListener(a -> setRaiseOffset((float) a.getAnimatedValue()));
        animation.addListener(new android.animation.AnimatorListenerAdapter() {
            @Override public void onAnimationEnd(android.animation.Animator ended) {
                if (mRaiseAnimation != ended) return;
                mRaiseAnimation = null;
                if (mGoingDown) {
                    mGoingDown = false;
                    mPeekGoesDown = false;
                    showForState();
                    setRaiseOffset(0f);
                }
                passKeyboard(false);
            }
        });
        mRaiseAnimation = animation;
        animation.start();
    }

    /** Back: ends full screen; false when no pane is full screen. */
    public boolean leaveFullScreen() {
        return mFull.fullScreen() && mDesktop.setFrontFullScreen(false);
    }

    /**
     * Whether a finger down at screen point ({@code rawX}, {@code rawY}) lands on the full-screen
     * handle while it shows: that stream is the handle's whole, ahead of the page's own swipes
     * (round 4: the keyboard's swipe off the page's bottom took the handle's slide).
     */
    public boolean handleClaims(float rawX, float rawY) {
        if (mHandle.getVisibility() != View.VISIBLE || !mHandle.isAttachedToWindow()) return false;
        int[] at = new int[2];
        mHandle.getLocationOnScreen(at);
        return FullScreenHandle.bandContains(rawX - at[0], rawY - at[1], mHandle.getWidth(), mHandle.getHeight());
    }

    /** A slide up on the handle: the bar rises over the pane and drops back after use or idle time. */
    private void onHandleRaise() {
        if (!mFull.slideUp()) return;
        passKeyboard(slides() && onKeyboard());
        showForState();
        startRaise();
        scheduleIdle();
    }

    /** Whether screen point ({@code rawX}, {@code rawY}) is on the bar as it stands now, raised or not. */
    private boolean onBar(float rawX, float rawY) {
        if (mView.getVisibility() != View.VISIBLE || !mView.isAttachedToWindow()) return false;
        int[] at = new int[2];
        mView.getLocationOnScreen(at);
        return rawX >= at[0] && rawX < at[0] + mView.getWidth()
            && rawY >= at[1] && rawY < at[1] + mView.getHeight();
    }

    /**
     * Whether a finger down at screen point ({@code rawX}, {@code rawY}) lands on the raised bar:
     * that stream is the bar's whole, ahead of the pane's own claims and the terminal under it.
     */
    public boolean raisedBarClaims(float rawX, float rawY) {
        return mFull.claimsTouch(onBar(rawX, rawY));
    }

    private final RaisedBarStream mRaisedStream = new RaisedBarStream();

    /**
     * Whether this pane touch event belongs to the raised bar's stream: decided on the down, held
     * to the lift. Asked first by the pane, ahead of every other claim.
     */
    public boolean raisedBarStream(@NonNull android.view.MotionEvent ev) {
        int action = ev.getActionMasked();
        return mRaisedStream.claims(action,
            action == android.view.MotionEvent.ACTION_DOWN && raisedBarClaims(ev.getRawX(), ev.getRawY()));
    }

    /** A touch began at screen point ({@code rawX}, {@code rawY}): outside a raised bar it drops back, on it the idle time starts again. */
    public void onWindowTouchDown(float rawX, float rawY) {
        if (mFull.mode() != FullScreenBar.Mode.RAISED) return;
        // A bar that is not on screen has no extent to decide against: no decision.
        if (mView.getVisibility() != View.VISIBLE || !mView.isAttachedToWindow()) return;
        if (onBar(rawX, rawY)) {
            scheduleIdle();
            return;
        }
        if (!keepsRaised()) dropRaised(mFull.tapOutside());
    }

    private void scheduleIdle() {
        mHandler.removeCallbacks(mIdle);
        mHandler.postDelayed(mIdle, FullScreenBar.IDLE_MS);
    }

    private void dropRaised(boolean changed) {
        if (!changed) return;
        float from = mRaiseOffsetPx;
        boolean moves = slides() && mView.getVisibility() == View.VISIBLE;
        boolean peek = keyboardHandleShown();
        cancelRaise();
        mHandler.removeCallbacks(mIdle);
        closeReadingCard();
        mGoingDown = moves;
        mPeekGoesDown = moves && peek;
        passKeyboard(moves && onKeyboard());
        showForState();
        if (moves) slideBar(from, belowPx(), RAISE_MS, new android.view.animation.AccelerateInterpolator());
    }

    /** The raised bar rises from out of sight below; one short move, jumping with reduced motion. */
    private void startRaise() {
        float from = mGoingDown ? mRaiseOffsetPx : belowPx();
        cancelRaise();
        if (slides()) slideBar(from, 0f, RAISE_MS, new android.view.animation.DecelerateInterpolator());
    }

    private void cancelRaise() {
        if (mRaiseAnimation != null) {
            android.animation.ValueAnimator running = mRaiseAnimation;
            mRaiseAnimation = null;
            running.removeAllUpdateListeners();
            running.cancel();
        }
        mGoingDown = false;
        mPeekGoesDown = false;
        setRaiseOffset(0f);
    }

    /** Cuts {@code view}, {@code topPx} below the bar's top and moving with it, where the keyboard under the bar begins. */
    private void cutAtKeyboard(@NonNull View view, float topPx) {
        view.setClipBounds(mKeyboardEdgePx < 0f || mRaiseOffsetPx <= 0f ? null : new android.graphics.Rect(0, 0,
            view.getWidth(), Math.max(0, Math.round(mKeyboardEdgePx - mRaiseOffsetPx - topPx))));
    }

    private void setRaiseOffset(float offsetPx) {
        mRaiseOffsetPx = offsetPx;
        // It goes under the keyboard, whose glass shows what is behind it, and its letters with it.
        cutAtKeyboard(mView, 0f);
        if (mAzRow != null) cutAzRow(mAzRow);
        // The title line stands on it, behind it, and goes along.
        if (mDockLine != null && mDockLine.place() != null) mDockLine.setTranslationY(mDockLine.place().top + raiseDownPx());
        ride(mRideTyPx);
        placePeek();
    }

    /** After a tool, a mark or an app of the raised bar was used it drops back to the handle. */
    private void used() {
        dropRaised(mFull.used());
    }

    /**
     * Brings a hidden bar up for as long as its card is open; false when it is already showing.
     * {@link #lower} puts it back.
     */
    public boolean raise() {
        if (mRaised) return false;
        if (mFull.mode() == FullScreenBar.Mode.RAISED) {
            // Raised by a slide already: the card keeps it up, the idle drop waits for lower().
            mHandler.removeCallbacks(mIdle);
            mRaised = true;
            return true;
        }
        if (mFull.barShown()) return false;
        mRaised = true;
        showForState();
        return true;
    }

    /** Puts a bar {@link #raise} brought up back out of sight. */
    public void lower() {
        if (!mRaised) return;
        mRaised = false;
        showForState();
        // A bar the slide had raised goes on from here with its idle time.
        if (mFull.mode() == FullScreenBar.Mode.RAISED) scheduleIdle();
    }

    /** Whether the raised bar stays up: a surface it opened is up, or edit mode brought it up. */
    private boolean keepsRaised() {
        return mRaised || mMenuOpen || isReadingCardOpen() || isPaneMenuOpen()
            || (mHintCard != null && mHintCard.isShowing())
            || (mFullScreenHost != null && mFullScreenHost.surfaceOpen());
    }

    /** The open drawer's sheet stands over the bar's place. */
    private boolean mUnderSheet;

    /**
     * The app drawer's sheet stands over the bar ({@code under}), or no longer does: the bar keeps
     * its layout (the sheet grows from its place, the keyboard's ride goes on) and draws nothing,
     * Home's letters with it; then it is back as it was.
     */
    public void setUnderSheet(boolean under) {
        if (mUnderSheet == under) return;
        mUnderSheet = under;
        showForState();
    }

    /**
     * The bar is out of sight under the drawer's sheet once that is whole ({@code sheetShown} 1).
     * While the sheet fades in, or out, the bar shows through it: taken away for all of the pull
     * there was no Dock under a sheet still clear, and it came back in one frame at the end.
     */
    public static boolean underSheetAt(float sheetShown) {
        return sheetShown >= 1f;
    }

    private void showForState() {
        int visibility = mFull.barShown() || mRaised || mGoingDown
            ? (mUnderSheet || mHiddenForSearch ? View.INVISIBLE : View.VISIBLE) : View.GONE;
        if (mView.getVisibility() != visibility) {
            mView.setVisibility(visibility);
            if (mShownChanged != null) mShownChanged.run();
        }
        syncPillsHidden();
        syncStatusOnScreen();
        syncAzRow();
        syncField();
        // The keyboard's handle stands on a Workspace under a bottom bar that rides the keyboard.
        boolean workspace = mRows != null && !mRows.home;
        boolean handle = workspace && mFull.barShown() && !mUnderSheet && mView.form().ridesKeyboard();
        // Home's keyboard has it wherever the Dock stands: nothing of it is left under the bar.
        boolean homeHandle = mRows != null && mRows.home && !mUnderSheet;
        if (mKeyboardHandleShown != handle || mHomeKeyboardHandle != homeHandle) {
            // Home came and the bar glides: its strip goes with it from this frame on, not from the layout's next pass.
            if (mKeyboardHandleShown && homeHandle
                && placeGlides(android.view.animation.AnimationUtils.currentAnimationTimeMillis())) mPeekLeaves = true;
            mKeyboardHandleShown = handle;
            mHomeKeyboardHandle = homeHandle;
            mHost.keyboardHandle().shownChanged();
        }
        syncPeek();
        int fullHandle = mFull.handleShown() && !mRaised && !mGoingDown && !mSearchShown ? View.VISIBLE : View.GONE;
        if (mHandle.getVisibility() != fullHandle) {
            // Dressed before it first shows: the scheme's ink now, the look's glass once it has a size.
            if (fullHandle == View.VISIBLE) mHandle.setPillInk(partInk());
            mHandle.setVisibility(fullHandle);
        }
    }

    /** The tools drawn lit: each one whose mode or surface is on now, side by side. */
    @NonNull private java.util.Set<ControlBarTool> litTools() {
        java.util.Set<ControlBarTool> lit = java.util.EnumSet.noneOf(ControlBarTool.class);
        if (mPaletteShown || mView.paletteOpen()) lit.add(ControlBarTool.SEARCH);
        if (mNavigatingSeen) lit.add(ControlBarTool.NAVIGATION);
        if (mTrackpadSeen) lit.add(ControlBarTool.MOUSE_MODE);
        if (mView.typing()) lit.add(ControlBarTool.KEYBOARD);
        return lit;
    }

    /** The modes the Dock's buttons turn on and off, as the desktop has them now. */
    @NonNull private DockModes modes() {
        long place = mDesktop.frontUid();
        return new DockModes(place, place == 0L ? null : mDesktop.frontFitPanes(),
            place == 0L ? null : mDesktop.frontAutoTile(), mNavigatingSeen, mTrackpadSeen);
    }

    /** Where the cues already shown are kept; null: none plays. */
    @Nullable private DockCue.Store mCueStore;

    /** Lets a mode's button show, the first time, what turning it that way does. */
    public void setCueStore(@Nullable DockCue.Store store) {
        mCueStore = store;
    }

    @Override
    public boolean onCue(@NonNull DockCue cue) {
        // A pane carried by its tab turns the mode on for the carry: the button's cue waits for the button's use.
        if (cue == DockCue.NAVIGATION && mDesktop.isNavigatingToCarry()) return false;
        return mCueStore != null && cue.take(mCueStore);
    }

    @Override
    public boolean joinsBeside() {
        return mDesktop.splitOutcome(false) != com.termux.app.tiling.SplitOutcome.BELOW;
    }

    /** The window marks wear what the desktop now answers. */
    @Override
    public void paneIconsChanged() {
        mFeed.each(ControlBarView::paneIconsChanged);
    }

    /**
     * Runs {@code change}, in which Home's page changes without travelling: the pages pill's thumb
     * lands with it.
     */
    public void landPagesAtOnce(@NonNull Runnable change) {
        mView.setThumbLandsAtOnce(true);
        try {
            change.run();
        } finally {
            mView.setThumbLandsAtOnce(false);
        }
    }

    /** The place in front, its panes or Home's page may have changed: the rows are read again. */
    @Override
    public void onFrontChanged() {
        if (mSearchShown && mSearchFront != null) mSearchFront.run();
        boolean wasFull = mFull.fullScreen();
        boolean wasNavigating = mNavigatingSeen;
        mFrontSettling = true;
        setFullScreen(mDesktop.frontFullScreen());
        mNavigatingSeen = mDesktop.isNavigating();
        mTrackpadSeen = mDesktop.isTrackpadOn();
        mFeed.litTools.refresh();
        mFeed.modes.refresh();
        ControlBarFront front = front();
        syncPills(front);
        ControlBarRows rows = ControlBarRows.of(front, mHost.drawerToolShown(), mStoredTools);
        // Full screen: the pane's menu (with Leave full screen) first, whatever the form keeps.
        if (mFull.fullScreen()) rows = rows.withToolFirst(ControlBarTool.WINDOW_MENU);
        DockLayoutKind kind = DockButtonRows.kindOf(front);
        // Another layout in front, or another pane taking the keys: a press under way ends.
        if (kind != mDockKind || keyTargetMoved(mKeyFront, front)) {
            mView.cancelButtonPress();
            // Its card says what the button does here, and the button may not be in the next layout.
            closeHint();
        }
        boolean frontKindChanged = kind != mDockKind;
        mDockKind = kind;
        // Home shows no handle: it keeps what it wore.
        if (frontKindChanged && !kind.onHome()) dressHandle();
        if (frontKindChanged) syncField();
        if (frontKindChanged && mStageFrontListener != null && isStaged()) mStageFrontListener.run();
        mKeyFront = front;
        syncKeyTarget();
        // The reel's stations (the places there are, the Display place among them) change on Home too,
        // where the rows hold none of them: the bar places them again when they do.
        boolean stationsMoved = stationsMoved();
        if (rows.equals(mRows)) {
            if (stationsMoved) mView.placesChanged();
            // Focus moved between a terminal and a Linux app: the layout in front may change.
            syncButtonRows();
            frontSettled();
            // Full screen or navigation mode came or went: their hints may come or go (round 3).
            if (mWatch != null && (wasFull != mFull.fullScreen() || wasNavigating != mNavigatingSeen)) {
                mWatch.onFrontChanged();
            }
            // Home in front: no window's title line.
            if (frontKindChanged) placeTitleLine();
            return;
        }
        // The open menu's pane left the Workspace in front (moved, closed, or another place came
        // in front): its card goes.
        if (isPaneMenuOpen() && !hasMark(rows, mMenuPane)) closePaneMenu();
        boolean homeChanged = mRows == null || mRows.home != rows.home;
        mRows = rows;
        // The front changed under the typed search: it ends, the tools return with the new rows.
        if (mView.searchShown()) {
            mView.setSearchResults(null, -1);
            mAzMatches = null;
            if (mSearchEnded != null) mSearchEnded.run();
        }
        final ControlBarRows shown = rows;
        mFeed.rows.set(shown);
        syncButtonRows();
        frontSettled();
        if (homeChanged) {
            syncAzRow();
            showForState();
        }
        if (homeChanged && rows.home) refreshPinnedApps();
        if (mWatch != null) mWatch.onFrontChanged();
        // Home in front: no window's title line. Placed once the new rows are set, so a row about
        // to be laid out again is read after its layout (placeTitleLine).
        if (frontKindChanged) placeTitleLine();
    }

    /** The front changes: whether it has a top row is only known once its layout is read. */
    private boolean mFrontSettling;

    private void frontSettled() {
        mFrontSettling = false;
        syncStatusOnScreen();
    }

    /** Runs work once the apps' catalogue has loaded (at once, later, when it already has). */
    public interface CatalogueLoad {
        void whenLoaded(@NonNull Runnable work);
    }

    /**
     * Reads Home's pinned apps now, and again once {@code catalogue} has loaded when a pin waits for
     * it ({@code pinsAwaitCatalogue}): a pin resolves only against a loaded catalogue, so a bar
     * built before the first scan drew none, on every Home page, until something else read them
     * again (pong, 11-28). With no such pin the catalogue keeps loading lazily, as before.
     */
    public void refreshPinnedAppsWhenLoaded(boolean pinsAwaitCatalogue,
                                            @NonNull CatalogueLoad catalogue) {
        refreshPinnedApps();
        if (pinsAwaitCatalogue) catalogue.whenLoaded(this::refreshPinnedApps);
    }

    /** Reads a tap on a match of the terminal's app search; set by the activity. */
    @Nullable private java.util.function.IntConsumer mSearchResultTap;

    /** Told when the front changed and ended the terminal's app search; set by the activity. */
    @Nullable private Runnable mSearchEnded;

    public void setSearchEnded(@Nullable Runnable ended) {
        mSearchEnded = ended;
    }

    public void setSearchResultTap(@Nullable java.util.function.IntConsumer tap) {
        mSearchResultTap = tap;
    }

    @Override
    public void onSearchResult(int index) {
        // The A-Z scrub's apps stand in the pins' place: a tap opens the one tapped.
        if (mAzMatches != null) {
            List<LauncherAppEntry> shown = mAzMatches;
            LauncherAppEntry tapped = index >= 0 && index < shown.size() ? shown.get(index) : null;
            if (tapped == null) return;
            endAzMatches();
            if (mAzMatchTap != null) mAzMatchTap.accept(tapped);
            return;
        }
        if (mSearchResultTap != null) mSearchResultTap.accept(index);
    }

    /** The A-Z scrub's apps standing in the pins' place, in slot order; null while they are not. */
    @Nullable private List<LauncherAppEntry> mAzMatches;
    /** Opens an app tapped among {@link #mAzMatches}; set by the activity. */
    @Nullable private java.util.function.Consumer<LauncherAppEntry> mAzMatchTap;

    /**
     * The Dock's Pinned apps row lent to the A-Z scrub when the letters ride it: the Dock in front
     * shows both the A-Z and the App deck. Null when the letters stand alone (on a side of Home, or
     * a Dock without Pinned apps), which fan their own strip.
     *
     * @param icons the art each app's tile wears in the deck
     * @param tap   opens an app tapped while the letter's apps stand in the row
     */
    @Nullable
    public com.termux.app.launcher.az.AzPinnedRow azPinnedRow(
            @NonNull java.util.function.Function<LauncherAppEntry, ControlBarView.PinnedApp> icons,
            @NonNull java.util.function.Consumer<LauncherAppEntry> tap) {
        if (!mView.deckShown() || !mView.gridShows(com.termux.app.controlbar.dock.DockBlock.AZ)) return null;
        mAzTiles = icons;
        mAzMatchTap = tap;
        return mAzPinnedRow;
    }

    /** The art each of the A-Z scrub's apps wears in the deck; set with {@link #azPinnedRow}. */
    @Nullable private java.util.function.Function<LauncherAppEntry, ControlBarView.PinnedApp> mAzTiles;

    /** Puts the pins back if the A-Z scrub's apps stand in their place; matches of the terminal's search stay. */
    private void endAzMatches() {
        if (mAzMatches == null) return;
        mAzMatches = null;
        mView.setSearchResults(null, -1);
    }

    /** One for the bar, so a second scrub over the first one's apps replaces them without the pins between. */
    @NonNull private final com.termux.app.launcher.az.AzPinnedRow mAzPinnedRow =
        new com.termux.app.launcher.az.AzPinnedRow() {
            @Override public boolean boundsOnScreen(@NonNull android.graphics.RectF out) {
                return mView.deckBoundsOnScreen(out);
            }

            @Override public int capacity() {
                return mView.searchCapacity();
            }

            @Override public void show(@NonNull List<LauncherAppEntry> apps) {
                java.util.function.Function<LauncherAppEntry, ControlBarView.PinnedApp> icons = mAzTiles;
                if (apps.isEmpty() || icons == null) {
                    endAzMatches();
                    return;
                }
                List<ControlBarView.PinnedApp> tiles = new ArrayList<>(apps.size());
                for (LauncherAppEntry entry : apps) tiles.add(icons.apply(entry));
                int shown = mView.setSearchResults(tiles, -1);
                mAzMatches = shown > 0 ? new ArrayList<>(apps.subList(0, Math.min(shown, apps.size()))) : null;
            }

            @Override public int slotAt(float screenX, float screenY, @NonNull android.graphics.RectF iconOut) {
                return mAzMatches == null ? -1 : mView.deckSlotAt(screenX, screenY, iconOut);
            }

            @Override public boolean holdsApps() {
                return mAzMatches != null;
            }
        };

    /** Whether the bar in front has an apps area to show the terminal's app search matches in. */
    public boolean canShowSearchResults() {
        return mView.canShowSearchResults();
    }

    /** How many matches the apps area holds at once. */
    public int searchCapacity() {
        return mView.searchCapacity();
    }

    /**
     * The terminal's app search matches in the pins' place, {@code focus} lit; null or empty puts
     * the pins back where the user was. Returns how many matches are drawn.
     */
    public int showSearchResults(@Nullable List<ControlBarView.PinnedApp> results, int focus) {
        // The terminal's search takes the apps area: the A-Z scrub's apps, if standing, give way.
        mAzMatches = null;
        if (results == null || results.isEmpty()) {
            mView.setSearchResults(null, -1);
            return 0;
        }
        List<ControlBarView.PinnedApp> own = new ArrayList<>(results.size());
        for (ControlBarView.PinnedApp app : results) {
            Drawable icon = app.icon;
            Drawable.ConstantState state = icon == null ? null : icon.getConstantState();
            own.add(new ControlBarView.PinnedApp(
                state != null ? state.newDrawable(mView.getResources()) : icon, app.label,
                app.packageName, app.entry, null));
        }
        return mView.setSearchResults(own, focus);
    }

    /**
     * The app or folder keyed {@code key} (a catalogue entry's stable id, or {@code folder:} and
     * its id) is about to be pinned from elsewhere: when the pins next come with it, it grows into
     * its place on the App deck as the others make room.
     */
    public void expectPinArrival(@NonNull String key) {
        mView.expectArrival(key);
        if (mTopBar != null) mTopBar.expectArrival(key);
    }

    /** Home's pinned apps or their icons changed. */
    public void refreshPinnedApps() {
        mView.setPinnedApps(pinnedCopies());
        // The pins on the top row, when the layout puts them there: the same pins, their own icons.
        if (mTopBar != null) mTopBar.setPinnedApps(pinnedCopies());
        // A pin leaves the Frequent apps beside it, and an icon that changed is drawn there too.
        mFrequentRanks.clear();
        syncFrequentApps(true);
    }

    /** The Frequent apps item's side of the launcher; without one the item stays empty. */
    public interface FrequentHost {
        /** The apps {@code show} takes, the most used first; {@code besidePins} leaves out the pinned ones. */
        @NonNull List<LauncherAppEntry> apps(@NonNull com.termux.app.controlbar.dock.FrequentShow show, boolean besidePins);

        /** {@code entry} as the Dock draws it. */
        @NonNull ControlBarView.PinnedApp tile(@NonNull LauncherAppEntry entry);

        /** Opens {@code entry}, as a pinned app opens. */
        void open(@NonNull LauncherAppEntry entry);

        /** Holds {@code entry}: its menu, anchored to the held icon, {@code anchor}. */
        void hold(@NonNull LauncherAppEntry entry, @NonNull View anchor);
    }

    @Nullable private FrequentHost mFrequentHost;

    public void setFrequentHost(@NonNull FrequentHost host) {
        mFrequentHost = host;
        refreshFrequentApps();
    }

    /** What the Frequent apps items show, by their choice and whether pins stand beside them; read again on demand. */
    @NonNull private final java.util.Map<String, List<LauncherAppEntry>> mFrequentRanks = new java.util.HashMap<>();

    /** An app was opened, hidden or shown again, or the catalogue changed: the Frequent apps are ranked again. */
    public void refreshFrequentApps() {
        mFrequentRanks.clear();
        syncFrequentApps(false);
    }

    /**
     * The apps ({@code AppRef#stableId}) the Dock in front and the top bar offer by a tap: the
     * pinned ones, folders' included, where its layout holds them, and the Frequent apps shown.
     */
    @NonNull
    public java.util.Set<String> appsInFront() {
        java.util.Set<String> ids = new java.util.HashSet<>();
        DockLayout front = dockLayout(mDockKind);
        if (front != null && front.holds(com.termux.app.controlbar.dock.DockBlock.PINNED_APPS))
            ids.addAll(FrequentAppsSource.pinnedIds(mView.getContext()));
        mView.addFrequentShown(ids);
        if (mTopBar != null) mTopBar.addFrequentShown(ids);
        return ids;
    }

    /** The Frequent apps to the views whose rows hold them; {@code fresh}: their icons are made again. */
    private void syncFrequentApps(boolean fresh) {
        mView.setFrequentApps(frequentApps(false), fresh);
        if (mTopBar != null) mTopBar.setFrequentApps(frequentApps(true), fresh);
    }

    /**
     * The ranked apps of every layout whose rows hold the item: in the top row ({@code top}), or in
     * the Dock's own. The Dock editor's board stands the staged layout's top row in the Dock too.
     */
    @NonNull
    private java.util.Map<DockLayoutKind, List<LauncherAppEntry>> frequentApps(boolean top) {
        java.util.Map<DockLayoutKind, List<LauncherAppEntry>> ranked = new java.util.EnumMap<>(DockLayoutKind.class);
        if (mFrequentHost == null) return ranked;
        for (DockLayoutKind kind : DockLayoutKind.values()) {
            DockLayout layout = dockLayout(kind);
            if (layout == null) continue;
            boolean holds = false;
            for (com.termux.app.controlbar.dock.DockRow row : layout.rows()) {
                holds |= (row.isTop() == top || (!top && kind == mStageKind))
                    && (row.holds(com.termux.app.controlbar.dock.DockBlock.FREQUENT_APPS) || row.frequentPage());
            }
            // The editor's sheet shows the item with its apps before it is added.
            holds |= !top && mStageBoard && kind == mStageKind;
            if (!holds) continue;
            com.termux.app.controlbar.dock.FrequentShow show =
                com.termux.app.controlbar.dock.FrequentShow.of(layout.frequent(), kind);
            boolean besidePins = layout.holds(com.termux.app.controlbar.dock.DockBlock.PINNED_APPS);
            ranked.put(kind, mFrequentRanks.computeIfAbsent(show.id() + besidePins,
                key -> mFrequentHost.apps(show, besidePins)));
        }
        return ranked;
    }

    /** {@code entry}'s tile with an icon of its own, as the pins have ({@link #ownCopy}). */
    @NonNull
    private ControlBarView.PinnedApp frequentTile(@NonNull LauncherAppEntry entry) {
        return ownCopy(mFrequentHost != null ? mFrequentHost.tile(entry) : new ControlBarView.PinnedApp(null,
            entry.label == null ? "" : entry.label, entry.appRef.packageName, entry));
    }

    /** The pinned apps with icons of their own: a view sets bounds on them, so no two views share one. */
    @NonNull
    private List<ControlBarView.PinnedApp> pinnedCopies() {
        List<ControlBarView.PinnedApp> apps = new ArrayList<>();
        for (ControlBarView.PinnedApp app : mHost.pinnedApps()) apps.add(ownCopy(app));
        return apps;
    }

    /** {@code app} with an icon instance of its own: a bar sets bounds on it, and the drawer may draw the same one. */
    @NonNull
    private ControlBarView.PinnedApp ownCopy(@NonNull ControlBarView.PinnedApp app) {
        Drawable icon = app.icon;
        Drawable.ConstantState state = icon == null ? null : icon.getConstantState();
        return new ControlBarView.PinnedApp(state != null ? state.newDrawable(mView.getResources()) : icon,
            app.label, app.packageName, app.entry, app.folderId);
    }

    /**
     * The page under the bar came to rest, or its wallpaper was read: the bar's ink is chosen
     * again on that page's face (ADR 0029 section 9), its glass left as it is.
     */
    public void reink() {
        mFeed.inks.refresh();
        mFeed.tint.refresh();
        // After them: they end a crossing, in which nothing is read.
        if (mRetroCase != null) mRetroCase.readGround();
        recoat();
        inkAzLetters();
    }

    private void inkAzLetters() {
        if (mAzInkListener != null) mAzInkListener.run();
    }

    /** The ink of the bar's parts that are views of their own and blend nothing. */
    private int partInk() {
        return mRetroCase == null ? mHost.ink() : mRetroCase.inkOn(mHost.ink());
    }

    private void inkKeyboardPeek() {
        // The card is the keyboard's slab, which can be more or less see-through than the bar; on Docked's one sheet
        // it is the bar's.
        com.termux.app.chrome.RetroCase worn = mRetroCase == null ? null
            : mSheetBehind ? mRetroCase.inFront() : mRetroCase.keyboardInFront();
        mKeyboardPeek.setInks(worn == null ? mHost.ink() : worn.ink, lampAccent(), worn);
    }

    /** What they light in: the lamp of the equipment the bar is dressed as, else the accent. */
    private int lampAccent() {
        return mRetroCase == null ? mHost.accent() : mRetroCase.lampOn(mHost.accent());
    }

    @Nullable private com.termux.app.chrome.RetroCaseSkin mRetroCase;

    /** The equipment the bar is dressed as while a CRT is on. Not on the Host: the host sets it once. */
    public void setRetroCase(@NonNull com.termux.app.chrome.RetroCaseSkin skin) {
        mRetroCase = skin;
        mView.setRetroCase(skin);
        if (mTopBar != null) mTopBar.setRetroCase(skin);
    }

    /** What {@link #setRetroCase} gave put on or took off its case. */
    public void retroCaseChanged() {
        mView.retroCaseChanged();
        if (mTopBar != null) mTopBar.retroCaseChanged();
        reink();
        retroCaseTurned();
    }

    /** The case came to the front of a slide or left it: the parts that blend nothing change over ({@link #partInk}). */
    public void retroCaseTurned() {
        inkKeyboardPeek();
        mHandle.setPillInk(partInk());
        if (mTitleLine != null && mTopBar != null) mTitleLine.setInk(mTopBar.inkColour());
        if (mDockLine != null) mDockLine.setInk(partInk());
        recoat();
        inkAzLetters();
    }

    /**
     * Where the tint correction layer over the glass is read at rest (the page under the bar's;
     * alpha 0 for none). Not on the Host: a source the host sets once, none until then.
     */
    public void setTintSource(@NonNull java.util.function.IntSupplier source) {
        mTintSource = source;
    }

    /**
     * The same for the bar's row at the top of the screen, with its ink: what lies under the Dock
     * alone does not reach it. The Dock's own until set.
     */
    public void setTopRowSources(@NonNull java.util.function.IntSupplier ink,
                                 @NonNull java.util.function.IntSupplier tint) {
        mTopInkSource = ink;
        mTopTintSource = tint;
    }

    @NonNull private java.util.function.IntSupplier mTintSource = () -> 0;
    @NonNull private java.util.function.IntSupplier mTopInkSource;
    @NonNull private java.util.function.IntSupplier mTopTintSource = () -> mTintSource.getAsInt();

    /** A crossing's frame: the ink {@code ink}, blended between the two pages' (ADR 0029 section 8). */
    public void showInk(int ink) {
        mFeed.showInk(ink);
    }

    /** A crossing's frame: the tint layer {@code tint} over the glass, blended on the ink's share. */
    public void showTint(int tint) {
        mFeed.showTint(tint);
    }

    /** A view's size changed: dressed again, the peek card's glass only if its own size is new. */
    private void restyleSized() {
        restyle(false);
    }

    /**
     * The Dock's glass at {@code radius}. Flush, it reaches a radius past that edge and the outline
     * clips it square; with a title line on its top, past the top as well, in the corner the two
     * show as one card.
     */
    private void dressDockGlass(float radius) {
        if (mView.getWidth() <= 0 || mView.getHeight() <= 0) return;
        boolean above = mView.lineAbove();
        if (above) radius = Math.min(radius, mView.outlineCornerPx());
        Drawable glass = mHost.glass(radius, mView);
        if (glass == null || (mFlush == ControlBarPlacement.FlushEdge.NONE && !above)) {
            mView.setBackground(glass);
            return;
        }
        int extra = Math.round(radius) + 1;
        mDockGlassOverPx = extra;
        int flush = extra + mFootReachPx;
        mView.setBackground(new FlushGlass(glass,
            mFlush == ControlBarPlacement.FlushEdge.LEFT ? flush : 0,
            above || mFlush == ControlBarPlacement.FlushEdge.TOP ? extra : 0,
            mFlush == ControlBarPlacement.FlushEdge.RIGHT ? flush : 0,
            mFlush == ControlBarPlacement.FlushEdge.BOTTOM ? flush : 0));
        joinDock();
    }

    /** How far past its top the Dock's glass is laid under a title line, px. */
    private int mDockGlassOverPx;

    /** The Dock meets as much of the line on it as shows: its glass goes on that far, or past its corner. */
    private void joinDock() {
        TitleLineView line = mDockLine;
        if (line == null || !mView.lineAbove()) return;
        mView.setLineAbove(true, line.shownPx());
        if (!(mView.getBackground() instanceof FlushGlass)) return;
        ((FlushGlass) mView.getBackground()).cut(
            Math.max(0, mDockGlassOverPx - line.shownPx()), 0);
    }

    /** The pills took a new size: only those are dressed again. */
    private void restylePills() {
        mView.foldRow().dressPills(mHost::glass, false);
    }

    /**
     * The corner radius the Workspace's panes wear, px: the windows' Corners, Global's until they
     * hold their own. The folded tabs' capsules follow it.
     */
    public void setPaneCornerPx(float radiusPx) {
        mView.foldRow().setPaneCornerPx(radiusPx);
    }

    /** The look, the scheme or the glass's frame changed: the card is dressed again. */
    public void restyle() {
        restyle(true);
    }

    /**
     * Full screen's handle wears the look's glass, but a plain pill over a Linux window or a desktop:
     * glass that shows what is beneath it would keep the window off its own layer, and the launcher
     * would draw it again for every frame (ADR 0058).
     */
    private void dressHandle() {
        View pill = mHandle.pill();
        if (mDockKind == DockLayoutKind.LINUX_APPS) {
            mHost.keyboardHandle().letGlassGo(pill);
            mHandle.setPillPlain();
        } else if (pill.getWidth() > 0 && pill.getHeight() > 0) {
            mHandle.setPillGlass(mHost.glass(pill.getHeight() / 2f, pill));
        } else {
            // Not laid out yet: its first layout cuts the glass, and it shows in ink until then.
            mHandle.undressPill(partInk());
        }
    }

    private void restyle(boolean lookChanged) {
        float radius = mHost.cornerRadiusPx();
        mView.setCornerRadiusPx(radius);
        reink();
        if (mTopBar != null) {
            // The top bar wears Global's Corners as the Dock does.
            mTopBar.setCornerRadiusPx(radius);
            if (mTopBar.topSpot() != null) mTopBar.topSpot().dressGlass();
        }
        dressDockGlass(radius);
        // The lines joined to the bars are cards of their own: left out, they would keep the last look's glass.
        if (mTitleLine != null) mTitleLine.restyle();
        if (mDockLine != null) mDockLine.restyle();
        mView.foldRow().dressPills(mHost::glass, true);
        dressHandle();
        inkKeyboardPeek();
        if (mKeyboardPeek.getWidth() > 0 && mKeyboardPeek.getHeight() > 0) {
            // Only a card that can show wears glass; a hidden one keeps no entry.
            if (keyboardHandleShown() && mPeekRides && !mSheetBehind) {
                // Worn already and the look the same (a size change alone): nothing to dress.
                int w = mKeyboardPeek.getWidth();
                int h = mKeyboardPeek.getHeight();
                if (!mPeekGlassWorn || lookChanged || w != mPeekWornWidth || h != mPeekWornHeight) {
                    mPeekGlassWorn = true;
                    mPeekWornWidth = w;
                    mPeekWornHeight = h;
                    mKeyboardPeek.setGlass(mHost.keyboardHandle().glass(mKeyboardPeek));
                }
            } else {
                syncPeekGlass(false);
            }
        }
    }

    @NonNull
    private ControlBarFront front() {
        Place place = mDesktop.front();
        if (place.isHome()) return homeFront();
        List<ControlBarFront.Pane> panes = new ArrayList<>();
        for (TilingPane pane : mDesktop.frontPanes()) {
            panes.add(new ControlBarFront.Pane(pane.id(), pane.kind(), mDesktop.markName(pane), pane.isMinimised(),
                mDesktop.paneMark(pane.id())));
        }
        TilingPane main = mDesktop.frontMainPane();
        int displayLevel = mDesktop.displayLevel();
        // The Display place's badge wears the Display's glyph.
        boolean display = displayLevel > 0 && place.workspaceNumber() == displayLevel;
        com.termux.app.tiling.PaneKind badge = main != null ? main.kind()
            : display ? com.termux.app.tiling.PaneKind.DISPLAY : null;
        return ControlBarFront.workspace(place.workspaceNumber(), badge,
            panes, mDesktop.frontFocusedPaneId()).named(mDesktop.frontName()).withWindows(mDesktop.frontWindows())
            .withWorkspaces(mDesktop.workspaces()).withFoldTabs(mDesktop.frontFoldTabs())
            .withDisplayLevel(displayLevel).withAiPage(mAiPage.shows());
    }

    /** Home as it stands, in front or not: its pages and the page in front. */
    @NonNull
    private ControlBarFront homeFront() {
        boolean ai = mAiPage.shows();
        return ControlBarFront.home(mHost.homePageCount(), mHost.homePageInFront(), ai, ai && mAiPage.behind());
    }

    // ---- what a touch on the view asks -----------------------------------------------------------

    /** A Workspace's number in the Workspaces capsule was tapped: that Workspace comes in front. */
    @Override
    public void onWorkspace(int number) {
        mDesktop.goToWorkspace(number);
    }

    /** A folded pane's tab in the bar was tapped (#487): its pane swaps in. */
    @Override
    public void onFoldTab(long paneId) {
        mDesktop.focusPane(paneId);
    }

    @Override
    public void onMark(int index) {
        ControlBarRows rows = mRows;
        if (rows == null || index < 0 || index >= rows.marks.size()) return;
        long target = rows.marks.get(index).target;
        if (rows.home && rows.marks.get(index).isAssistant()) {
            onAssistantMark();
            return;
        }
        if (rows.home) {
            mHost.showHomePage((int) target);
        } else {
            mDesktop.focusPane(target);
        }
        used();
    }

    /** The Assistant's page comes: from Home's pill, or from the icon before a Workspace's windows. */
    @Override
    public void onAssistantMark() {
        mAiPage.show();
        used();
    }

    @Override
    public void onMarksSlid() {
        if (mWatch != null) mWatch.onMarksSlid();
    }

    @Override
    public void onTool(@NonNull ControlBarTool tool) {
        onTool(mView, tool);
    }

    @Override
    public void onTool(@NonNull ControlBarView from, @NonNull ControlBarTool tool) {
        runTool(from, tool);
        // A tool that opened a card (the pane's menu) keeps a raised bar up under it, as a touch
        // outside does; the idle time drops it once the card is closed (pong round 4).
        if (tool == ControlBarTool.WINDOW_MENU && isPaneMenuOpen()) {
            if (mFull.mode() == FullScreenBar.Mode.RAISED) scheduleIdle();
            return;
        }
        used();
    }

    private void runTool(@NonNull ControlBarView from, @NonNull ControlBarTool tool) {
        switch (tool) {
            case SPLIT:
                mDesktop.split();
                break;
            case NEW_TERMINAL:
                mDesktop.newTerminal();
                break;
            case KEYBOARD:
                // A Linux app, the Display or the Assistant takes it as its own; a shell, and Home,
                // get the keyboard key's toggle.
                if (!mDesktop.toggleFrontKeyboard() && mKeyboardToggle != null) mKeyboardToggle.run();
                break;
            case MOUSE_MODE:
                // Workspace Trackpad mode, for every Workspace: the Display's own touchpad is not
                // touched.
                mDesktop.toggleFrontMouseMode();
                break;
            case SEARCH:
                mHost.openSearch();
                break;
            case DRAWER:
                mHost.openDrawer();
                break;
            case WINDOW_MENU: {
                // The focused pane's menu, over the tool's own cell.
                long focused = mDesktop.frontFocusedPaneId();
                android.graphics.Rect cell = from.toolCell(ControlBarTool.WINDOW_MENU);
                if (focused >= 0 && cell != null) openPaneMenu(from, focused, cell);
                break;
            }
            case NAVIGATION:
                mDesktop.toggleNavigation();
                com.termux.app.notice.AppNotice.readout(from.getContext(), ControlBarView.toolGlyphRes(tool),
                    from.getContext().getString(mDesktop.isNavigating()
                        ? com.termux.R.string.dock_said_navigation_on : com.termux.R.string.dock_said_navigation_off));
                break;
            case PINNED_APPS:
            default:
                break;
        }
    }

    @Override
    public void onPinnedApp(int index) {
        onPinnedApp(mView, index);
    }

    @Override
    public void onPinnedApp(@NonNull ControlBarView from, int index) {
        // A second finger's tap while an icon is carried on Home: the pin joins the carry.
        if (mDeckCarry.pickIntoHome(index)) return;
        ControlBarView bar = from;
        String folder = bar.pinnedFolderId(index);
        if (folder != null) {
            // A dock folder's tile: its apps in a popup above the bar over the tile, clear of the
            // bar's chips (the anchor reaches up to the bar's drawn top).
            android.graphics.Rect cell = new android.graphics.Rect();
            if (bar.pinnedCell(index, cell)) {
                cell.top = Math.min(cell.top, bar.drawnTopPx());
                PinnedCellAnchor anchor = new PinnedCellAnchor(bar.getContext(), bar, cell);
                mFolderAnchor = anchor;
                mFolderAnchorId = folder;
                mFolderBar = bar;
                mDeckHost.openFolder(folder, anchor, mDeckCarry);
            }
            return;
        }
        mHost.openPinnedApp(index);
        used();
    }

    @Override
    public void onPinnedAppHeld(int index, @NonNull android.graphics.Rect cell) {
        onPinnedAppHeld(mView, index, cell);
    }

    @Override
    public void onPinnedAppHeld(@NonNull ControlBarView from, int index, @NonNull android.graphics.Rect cell) {
        ControlBarView bar = from;
        String folder = bar.pinnedFolderId(index);
        if (folder != null) {
            mDeckHost.holdFolder(folder, new PinnedCellAnchor(bar.getContext(), bar, cell), mDeckCarry);
            return;
        }
        mHost.holdPinnedApp(index, new PinnedCellAnchor(bar.getContext(), bar, cell));
    }

    @Override
    public void onFrequentApp(@NonNull LauncherAppEntry app) {
        if (mFrequentHost != null) mFrequentHost.open(app);
        used();
    }

    @Override
    public void onFrequentAppHeld(@NonNull ControlBarView from, @NonNull LauncherAppEntry app,
                                  @NonNull android.graphics.Rect cell) {
        if (mFrequentHost != null) mFrequentHost.hold(app, new PinnedCellAnchor(from.getContext(), from, cell));
    }

    @Override
    public boolean onFrequentAppLift(int index, @NonNull Drawable picture, int sizePx, float dx,
                                     float dy, float rawX, float rawY) {
        return mDeckCarry.liftFrequent(index, picture, sizePx, dx, dy, rawX, rawY);
    }

    @Override
    public boolean onPinnedAppLift(int index, @NonNull Drawable picture, int sizePx, float dx,
                                   float dy, float rawX, float rawY) {
        return mDeckCarry.lift(index, picture, sizePx, dx, dy, rawX, rawY);
    }

    @Override
    public void onPinnedAppCarry(float rawX, float rawY) {
        mDeckCarry.move(rawX, rawY);
    }

    @Override
    public void onPinnedAppCarryEnd(float rawX, float rawY, boolean canceled) {
        mDeckCarry.end(rawX, rawY, canceled);
    }

    @NonNull
    @Override
    public com.termux.app.launcher.items.ItemTarget.Dropped onDeckDrop(
            @NonNull com.termux.app.launcher.items.Payload p,
            @NonNull com.termux.app.launcher.items.ItemTarget.Landing landing) {
        return mDeckCarry.drop(p, landing);
    }

    @Override
    public boolean onPinAction(int index, int action) {
        return mDeckCarry.pinAction(index, action);
    }

    @Override
    public boolean pinPickable(int index) {
        return mDeckCarry.canPickIntoHome(index);
    }

    /** Gives the App deck what a pinned app lifted off it needs: Home, the drop targets, the menu. */
    public void setDeckHost(@NonNull DeckHost host) {
        mDeckHost = host;
        mDeckCarry.setHost(host);
    }

    /**
     * The tile of the dock folder whose popup is open ({@link #mFolderAnchorId}), as the popup was
     * placed against it; null when none was opened from the deck or it has closed.
     */
    @Nullable private PinnedCellAnchor mFolderAnchor;
    @Nullable private String mFolderAnchorId;
    /** The view whose deck holds that tile: the Dock, or the top spot when the pins stand on top. */
    @NonNull private ControlBarView mFolderBar;
    /** The tile's cell as {@link #followFolder} reads it, kept so a ride allocates nothing. */
    private final android.graphics.Rect mFolderCell = new android.graphics.Rect();

    /**
     * The bar moved (a ride with the keyboard, or a new layout) while a folder popup opened from
     * its deck may be open: the popup is placed again over the tile, above the bar's drawn top and
     * clear of the keyboard, as it was opened. A tile no longer on the bar closes it, unless an app
     * is being dragged out of it.
     */
    void followFolder() {
        PinnedCellAnchor anchor = mFolderAnchor;
        String id = mFolderAnchorId;
        if (anchor == null || id == null) return;
        if (!mDeckHost.isFolderOpen(id)) {
            mFolderAnchor = null;
            mFolderAnchorId = null;
            return;
        }
        ControlBarView bar = mFolderBar;
        int index = -1;
        for (int i = 0, n = bar.pinnedAppCount(); i < n; i++) {
            if (id.equals(bar.pinnedFolderId(i))) {
                index = i;
                break;
            }
        }
        if (index < 0 || !bar.pinnedCell(index, mFolderCell)) {
            mFolderAnchor = null;
            mFolderAnchorId = null;
            mDeckHost.closeFolder();
            return;
        }
        mFolderCell.top = Math.min(mFolderCell.top, bar.drawnTopPx());
        anchor.setCell(mFolderCell);
        mDeckHost.folderMoved(anchor);
    }

    /** What the App deck asks of the activity: a dock folder's popup and menu among it. */
    @NonNull private DeckHost mDeckHost = DeckHost.NONE;

    /**
     * The App deck as a place to put down an app, a folder or a stack carried in from Home or the
     * drawer (Trmx's dock); it takes one only while it is shown.
     */
    @NonNull
    public com.termux.app.launcher.items.ItemTarget dockTarget() {
        return mView.deckTarget();
    }

    /** Whether the App deck takes an app put on it now: shown, on screen and not being edited. */
    public boolean deckTakes() {
        return mView.deckTakes();
    }

    /** Whether a finger at ({@code rawX}, {@code rawY}) on screen is on the Dock as it is drawn now. */
    public boolean isUnder(float rawX, float rawY) {
        return mView.isUnder(rawX, rawY);
    }

    /** Whether ({@code rawX}, {@code rawY}) on screen is over the App deck while it takes drops. */
    public boolean isOverDeck(float rawX, float rawY) {
        return mView.overDeck(rawX, rawY);
    }

    // ---- the reading slot (#428) -----------------------------------------------------------------

    /**
     * Gives the bar its reading slot, reading and asking through {@code host}. Until this, the slot
     * is drawn empty. Calls {@link ReadingSlot#refresh()}.
     */
    public void attachReadings(@NonNull ReadingSlot.Host host) {
        if (mReadings != null) return;
        mReadings = new ReadingSlot(mView.getContext(), host, new ReadingSlot.Sink() {
            @Override public void onSlot(boolean shown) {
                mSlotShown = shown;
                pushReading();
            }

            @Override public void onAll() {
                if (mReadingCard != null && mReadingCard.isOpen() && mReadings != null) {
                    mReadingCard.bind(mReadings.details(), mReadings.fahrenheit());
                }
            }

            @Override public void onGlyphs(@NonNull ReadingGlyphs glyphs) {
                mFeed.glyphs.set(glyphs);
            }

            @Override public void onDetails() {
                // The unit with each sample: a change in Settings shows at the next one.
                boolean fahrenheit = mReadings != null && mReadings.fahrenheit();
                mFeed.fahrenheit.set(fahrenheit);
            }
        });
        // The Dock's larger reading forms read the same history and facts the popover does.
        mFeed.readingDetails.set(mReadings.details());
        syncStatusOnScreen();
        mReadings.setOff(mReadingsOff);
        mReadings.refresh();
    }

    /** The slot's last answer to the bar that shows status: the dock in Dock, the top bar in Top. */
    private void pushReading() {
        mFeed.reading.set(new DockFeed.Reading(mSlotShown, mDockReadings, mTopReadings));
    }

    /**
     * Shows the top bar while the layout in front has a top row and the dock is shown, and tells
     * the slot whether the bar showing status is on screen: off screen it samples nothing (#494).
     */
    private void syncStatusOnScreen() {
        // On its way down for full screen it has gone already: the top bar goes with it, not after it.
        boolean dockShown = mView.getVisibility() == View.VISIBLE && !mGoingDown;
        // Aside for a search the Dock is only out of the way: the top bar stays. Home from full screen
        // brings the Dock back, and not the Workspace's top bar with it.
        if (!mFrontSettling) mFeed.topShown.set(TopStatusBar.shown(mFrontTopHeld, dockShown
            || mHiddenForSearch && !mUnderSheet && mView.getVisibility() == View.INVISIBLE));
        // The readings sample only while a bar that holds one is drawn, on its way out too.
        boolean onScreen = (mDockReadings && mView.getVisibility() == View.VISIBLE)
            || (mTopReadings && mTopBar != null && (mTopBar.standsOnTop() || topBarLeaving()));
        if (mReadings != null) mReadings.setOnScreen(onScreen);
    }

    /**
     * Gives status its top bar (#492) in {@code chromeLayer}, the chrome window layer's host: one
     * capsule across the top, placed under Android's status bar by itself, shown only in Top.
     */
    public void attachTopBar(@NonNull android.view.ViewGroup chromeLayer) {
        if (mTopBar != null) return;
        // The same Dock, standing in the top spot: its taps run what the Dock's run.
        ControlBarView bar = ControlBarView.topSpot(mView.getContext(), this);
        bar.setRetroCase(mRetroCase);
        float density = mView.getResources().getDisplayMetrics().density;
        android.widget.FrameLayout.LayoutParams params = new android.widget.FrameLayout.LayoutParams(
            android.view.ViewGroup.LayoutParams.MATCH_PARENT, StatusPlacement.topBarHeightPx(mFrontTopDp, density),
            android.view.Gravity.TOP);
        params.leftMargin = mTopBarSidePx + mTopBarLeftClearPx;
        params.rightMargin = mTopBarSidePx + mTopBarRightClearPx;
        bar.setVisibility(View.GONE);
        bar.setCornerRadiusPx(mHost.cornerRadiusPx());
        // Behind it, the view that wears the far card's glass while it splits round the camera.
        View far = new View(mView.getContext());
        android.widget.FrameLayout.LayoutParams farParams = new android.widget.FrameLayout.LayoutParams(
            params.width, params.height, params.gravity);
        farParams.leftMargin = params.leftMargin;
        farParams.rightMargin = params.rightMargin;
        // Behind both, a bare window's title line, joined under the bar.
        TitleLineView line = new TitleLineView(mView.getContext());
        chromeLayer.addView(line, new android.widget.FrameLayout.LayoutParams(0, 0,
            android.view.Gravity.TOP | android.view.Gravity.LEFT));
        chromeLayer.addView(far, farParams);
        chromeLayer.addView(bar, params);
        mTopBar = bar;
        if (bar.topSpot() != null) bar.topSpot().setFadeListener(this::topBarFades);
        mTitleLine = line;
        line.setShare(mTitleLineShare);
        line.setGlassSource(new TopSpot.GlassSource() {
            @Nullable @Override public Drawable glass(float radiusPx, @NonNull View anchor) {
                return mHost.glass(radiusPx, anchor);
            }

            @Override public void letGo(@NonNull View anchor) {
                mHost.keyboardHandle().letGlassGo(anchor);
            }
        });
        // Android's status bar over a Docked one came or changed: a rail starts under it.
        bar.addOnLayoutChangeListener((v, l, t, r, b, ol, ot, or, ob) -> {
            if (mTopBarDocked && b - t != ob - ot && mAzRowListener != null) mAzRowListener.run();
        });
        // Wherever the bar stands after a layout pass, the line stands under it, or in its place.
        com.termux.app.window.LayoutWatch.follow(chromeLayer, this::placeTitleLine);
        bar.setPinnedApps(pinnedCopies());
        bar.setFrequentTiles(this::frequentTile);
        bar.setFrequentApps(frequentApps(true), false);
        // The top spot wears the Dock's glass through the same service, one entry while it stands.
        TopSpot spot = bar.topSpot();
        if (spot != null) {
            spot.setGlassSource(new TopSpot.GlassSource() {
                @Nullable @Override public Drawable glass(float radiusPx, @NonNull View anchor) {
                    return mHost.glass(radiusPx, anchor);
                }
                @Override public void letGo(@NonNull View anchor) {
                    mHost.keyboardHandle().letGlassGo(anchor);
                }
            });
            spot.setFarCard(far);
            spot.setCameraBox(mTopBarCameraBox);
            bar.setScreenCornerPx(mScreenCornerPx);
            // Risen past the camera, or back under it: Home's pages and the panes follow its band.
            spot.setRiseListener(() -> {
                if (mTopHeldListener != null) mTopHeldListener.run();
            });
        }
        // Global's Form as it stands: Docked runs it from the screen's top.
        bar.setFlush(ControlBarPlacement.FlushEdge.ofTopBar(mTopBarDocked));
        if (spot != null) spot.setDocked(mTopBarDocked);
        // Every value the views read is handed to it as it stands; the top row's own rows come of the layouts.
        mFeed.attach(bar);
        syncStatusItems();
        syncStatusOnScreen();
    }

    // ---- a bare window's title line ----------------------------

    /** Hears where a title line would stand: the desktop lays the window's own bar right under it. */
    public interface TitleLineListener {
        /**
         * The band (where its parts stand) of the line under the top row ({@code atBottom} false)
         * or on the Dock, in the window, px, and its round corners' radius; null where none stands.
         */
        void onTitleLine(@Nullable android.graphics.Rect band, float cornerPx, boolean atBottom);
    }

    @Nullable private TitleLineView mTitleLine;
    /** The line on the Dock's top, behind the Dock in its parent; made once the Dock has one. */
    @Nullable private TitleLineView mDockLine;
    @Nullable private TitleLineListener mTitleLineListener;
    private int mTitleLineHeightPx;
    @NonNull private List<? extends TitleLine.Content> mTitleLineContents = Collections.emptyList();
    private boolean mTitleLineAtBottom;
    /** The line comes or goes with no fade, from {@link #setTitleLine} until its share is told and it is placed. */
    private boolean mTitleLineAtOnce;
    @Nullable private android.graphics.Rect mTitleLineBand;
    private float mTitleLineCorner = -1f;
    @Nullable private android.graphics.Rect mDockLineBand;
    private float mDockLineCorner = -1f;
    private boolean mDockLineToldNone;
    @NonNull private final int[] mTitleLineLayerAt = new int[2];
    private boolean mTitleLineSizePosted;
    /** A read of the row waits for its layout; {@link #mTitleLineAfterLayout} while it runs. */
    private boolean mTitleLinePosted;
    private boolean mTitleLineAfterLayout;
    /** The band told was read off a Workspace's own row, not worked out ahead of the first visit. */
    private boolean mTitleLineSeen;
    /** How much of the screen the line's windows cover where the row stands now: the line shows as much. */
    private float mTitleLineShare = 1f;

    public void setTitleLineListener(@Nullable TitleLineListener listener) {
        mTitleLineListener = listener;
        mTitleLineSeen = false;
        mTitleLineBand = null;
        mDockLineBand = null;
        mDockLineToldNone = false;
        placeTitleLine();
    }

    /** The line's height, px: a pane's title bar's. */
    public void setTitleLineHeightPx(int px) {
        int height = Math.max(0, px);
        if (height == mTitleLineHeightPx) return;
        mTitleLineHeightPx = height;
        placeTitleLine();
    }

    /**
     * How much of the screen the line's windows cover, 0 to 1, told on every move of the row, and as
     * a window's title comes to it or leaves it: the line draws in to as much of its height, towards
     * the bar it joins, and draws its parts where their windows stand now. None hides it, with no
     * fade when {@code atOnce}: a window's title goes with it. Nothing is laid out.
     */
    public void followTitleLine(float share, boolean atOnce) {
        float now = Math.max(0f, Math.min(1f, share));
        boolean crossed = (now > 0f) != (mTitleLineShare > 0f);
        mTitleLineShare = now;
        if (mTitleLine != null) mTitleLine.setShare(now);
        if (mDockLine != null) mDockLine.setShare(now);
        if (crossed) mTitleLineAtOnce |= atOnce;
        if (crossed) placeTitleLine();
        else {
            joinRow(mTitleLine, mTopBar);
            joinDock();
        }
        TitleLineView line = mTitleLineAtBottom ? mDockLine : mTitleLine;
        if (line != null && line.getVisibility() == View.VISIBLE) line.invalidate();
        if (!mTitleLinePosted) mTitleLineAtOnce = false;
    }

    /**
     * The bare windows the line shows, the one in front first; none hides it. Its glass is let go
     * while hidden. It fades, or, {@code atOnce}, is there or gone in this frame: the window's own
     * title stands in its place.
     */
    public void setTitleLine(@NonNull List<? extends TitleLine.Content> contents, boolean atBottom, boolean atOnce) {
        mTitleLineAtOnce = atOnce;
        mTitleLineContents = contents;
        mTitleLineAtBottom = atBottom;
        List<TitleLine.Content> none = Collections.emptyList();
        if (mTitleLine != null) mTitleLine.setContents(atBottom ? none : contents);
        if (mDockLine != null) mDockLine.setContents(atBottom ? contents : none);
        placeTitleLine();
    }

    /**
     * Stands the line under the top bar while that shows, else in its place under Android's status
     * bar; shows it while a window is given; tells the listener where it stands. Called after every
     * layout pass: it moves the line by translation, and posts a change of size.
     */
    private void placeTitleLine() {
        placeDockLine();
        TitleLineView line = mTitleLine;
        ControlBarView bar = mTopBar;
        if (line == null || bar == null || !(line.getParent() instanceof View) || mTitleLineHeightPx <= 0) return;
        if (mFull.fullScreen() && line.place() != null) {
            // Neither row nor line there: one on its way out draws in where it stood, and the band
            // told stays the Workspaces', where the line comes back.
            boolean on = !mTitleLineContents.isEmpty() && mTitleLineShare > 0f && !mTitleLineAtBottom;
            line.show(on, mTitleLineAtOnce);
            mLineUnderLeft &= on;
            mLineUnderRight &= on;
            joinRow(line, bar);
            return;
        }
        View layer = (View) line.getParent();
        float density = layer.getResources().getDisplayMetrics().density;
        TitleLine.Place place;
        if (bar.standsOnTop() && bar.isLayoutRequested() && bar.isAttachedToWindow()
                && !mTitleLineAfterLayout) {
            // The row is about to be laid out again (another front's rows, or its first show after a
            // Home without one): where it stands now is the old front's. Read it once the layout is
            // done, or the old row's band is told and every bare shell is resized there and back.
            if (!mTitleLinePosted) {
                mTitleLinePosted = true;
                AtOnce.post(bar, () -> {
                    mTitleLinePosted = false;
                    mTitleLineAfterLayout = true;
                    try {
                        placeTitleLine();
                    } finally {
                        mTitleLineAfterLayout = false;
                        mTitleLineAtOnce = false;
                    }
                });
            }
            return;
        }
        if (bar.standsOnTop() && bar.getWidth() > 0) {
            place = TitleLine.underRow(bar.getLeft(), bar.getRight(),
                Math.round(bar.getBottom() + bar.getTranslationY()), mTitleLineHeightPx, bar.shownCornerPx());
        } else {
            place = titleLineAloneAtTop(layer, density, false);
            if (place == null) return;
        }
        int rowLeft = place.left;
        int rowRight = place.right;
        place = TitleLine.besideDock(place, mLineLeftClearPx, mLineRightClearPx, layer.getWidth());
        // Only over a Workspace: Home in front hides a window's line, which the desktop still holds.
        boolean shown = !mTitleLineContents.isEmpty() && mTitleLineShare > 0f && !mTitleLineAtBottom
            && !mDockKind.onHome();
        // On its way out it stays where it stood, whatever stands there next.
        if (shown || !line.leaving()) standTitleLine(line, bar.inkColour(), place);
        line.show(shown, mTitleLineAtOnce);
        boolean below = shown && place.joined && bar.standsOnTop();
        mLineUnderLeft = below && place.left == rowLeft;
        mLineUnderRight = below && place.right == rowRight;
        joinRow(line, bar);
        // Home's own row is not where a Workspace's line stands: the band told last stays the
        // Workspaces', so the one their row gives on the way back is told whenever it differs. Before
        // any was in front it is worked out for the row they will have, or a lone pane is laid out
        // without its line and takes it, two rows shorter, in the middle of the first slide.
        if (mDockKind.onHome()) {
            if (mTitleLineSeen) return;
            place = workspaceLineAhead(bar, layer, density);
            if (place == null) return;
            place = TitleLine.besideDock(place, mWorkspaceLineLeftClearPx, mWorkspaceLineRightClearPx,
                layer.getWidth());
        } else if (mDockKind != null) {
            mTitleLineSeen = true;
        }
        layer.getLocationInWindow(mTitleLineLayerAt);
        android.graphics.Rect band = new android.graphics.Rect(place.left + mTitleLineLayerAt[0],
            place.bandTop + mTitleLineLayerAt[1], place.right + mTitleLineLayerAt[0],
            place.bottom + mTitleLineLayerAt[1]);
        float corner = TitleLine.cornerPx(place.cornerPx, mTitleLineHeightPx);
        if (band.equals(mTitleLineBand) && corner == mTitleLineCorner) return;
        mTitleLineBand = band;
        mTitleLineCorner = corner;
        TitleLineListener listener = mTitleLineListener;
        if (listener != null) listener.onTitleLine(band, corner, false);
    }

    /** Whether the line is still to be placed, or sized, in a step of its own after the layout. */
    public boolean titleLineToCome() {
        return mTitleLinePosted || mTitleLineSizePosted;
    }

    /** Whether the line shown is joined under the top bar's left end and its right one. */
    private boolean mLineUnderLeft;
    private boolean mLineUnderRight;

    /** The top bar meets as much of the line as shows. */
    private void joinRow(@Nullable TitleLineView line, @Nullable ControlBarView bar) {
        if (line != null && bar != null) bar.setLineBelow(mLineUnderLeft, mLineUnderRight, line.shownPx());
    }

    /** Puts {@code line} at {@code place}, at its size in this frame already. */
    private void standTitleLine(@NonNull TitleLineView line, int ink, @NonNull TitleLine.Place place) {
        line.setPlace(place);
        line.setInk(ink);
        if (line.getTranslationX() != place.left) line.setTranslationX(place.left);
        if (line.getTranslationY() != place.top) line.setTranslationY(place.top);
        // It draws at its new size in this frame already, and again after any pass its old params
        // had a say in: taller than its place, it stood over the first lines of text. A leaf, so
        // nothing else is laid out by this.
        if (!line.isInLayout() && (line.getWidth() != place.width() || line.getHeight() != place.height())) {
            line.layout(line.getLeft(), line.getTop(), line.getLeft() + place.width(),
                line.getTop() + place.height());
        }
        android.view.ViewGroup.LayoutParams params = line.getLayoutParams();
        if (params != null && (params.width != place.width() || params.height != place.height())
            && !mTitleLineSizePosted) {
            // Its layout params ask for a pass, so they follow in the next step.
            mTitleLineSizePosted = true;
            AtOnce.post(line, () -> {
                mTitleLineSizePosted = false;
                TitleLine.Place now = line.place();
                android.view.ViewGroup.LayoutParams p = line.getLayoutParams();
                if (now == null || p == null || (p.width == now.width() && p.height == now.height())) return;
                p.width = now.width();
                p.height = now.height();
                line.setLayoutParams(p);
            });
        }
    }

    /**
     * The line in the top row's place, the row holding nothing; null before the window's insets are
     * known. {@code forRow} says a row will stand there: it meets the camera as the top bar does.
     */
    @Nullable
    private TitleLine.Place titleLineAloneAtTop(@NonNull View layer, float density, boolean forRow) {
        android.view.WindowInsets insets = layer.getRootWindowInsets();
        if (insets == null || layer.getWidth() <= 0) return null;
        int status = androidx.core.view.WindowInsetsCompat.toWindowInsetsCompat(insets, layer)
            .getInsets(androidx.core.view.WindowInsetsCompat.Type.statusBars()).top;
        int cutout = android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.P
            && insets.getDisplayCutout() != null ? insets.getDisplayCutout().getSafeInsetTop() : 0;
        layer.getLocationInWindow(mTitleLineLayerAt);
        cutout = forRow ? rowCutoutPx(workspaceRowRises(layer.getWidth(), status, density), status, cutout, density)
            : TitleLine.cutoutOverPx(mTopBarCameraBox, mTopBarDocked, layer.getWidth(), mTopBarSidePx,
                mTitleLineHeightPx, cutout, mScreenCornerPx, density);
        return TitleLine.aloneAtTop(mTopBarDocked, layer.getWidth(), mTopBarSidePx, status, cutout,
            mTitleLineLayerAt[1], mTitleLineHeightPx, mHost.cornerRadiusPx(), density);
    }

    /** The room a Workspace's top row will keep over itself for the camera, px ({@link TopSpot} follows the same). */
    private int rowCutoutPx(boolean rises, int statusPx, int cutoutPx, float density) {
        return mTopBarDocked ? TopStatusBar.dockedInsetPx(statusPx, cutoutPx, rises, density)
            : TopBarCamera.cutoutUnderPx(rises, cutoutPx);
    }

    /** Whether a Workspace's top row will rise past the camera, by the rule the bar in front follows ({@link TopSpot}). */
    private boolean workspaceRowRises(int layerWidth, int statusPx, float density) {
        int top = StatusPlacement.topBarTopPx(statusPx, 0, density);
        return TopBarCamera.answer(mTopBarCameraBox, mTopBarSidePx, layerWidth - mTopBarSidePx, top,
            top + StatusPlacement.topBarHeightPx(mWorkspaceTopDp, density),
            com.termux.app.chrome.CameraHoleGeometry.minSidePx(mHost.cornerRadiusPx(), density)).rises;
    }

    /**
     * Where a Workspace's title line will stand while Home is in front and none has been: under the
     * row its layout gives the top bar, or alone where it gives none. Home's row starts where a
     * Workspace's does; its height and the rail it ends beside are its own.
     */
    @Nullable
    private TitleLine.Place workspaceLineAhead(@NonNull ControlBarView bar, @NonNull View layer, float density) {
        TitleLine.Place alone = titleLineAloneAtTop(layer, density, mWorkspaceTopHeld);
        if (alone == null || !mWorkspaceTopHeld) return alone;
        int row = StatusPlacement.topBarHeightPx(mWorkspaceTopDp, density);
        boolean stands = bar.standsOnTop() && bar.getWidth() > 0;
        int bottom = stands ? Math.round(bar.getTop() + bar.getTranslationY()) + bar.topInsetPx() + row
            : alone.bandTop + row;
        float corner = ControlBarMorph.topCornerPx(mHost.cornerRadiusPx(),
            StatusPlacement.topBarHeightPx(mWorkspaceTopEndDp, density));
        if (mTopBarDocked) corner = ControlBarMorph.dockedRowCornerPx(mHost.cornerRadiusPx(), corner, density);
        int left = stands ? bar.getLeft() - mTopBarLeftClearPx : alone.left;
        int right = stands ? bar.getRight() + mTopBarRightClearPx : alone.right;
        return TitleLine.underRow(left + mWorkspaceLeftClearPx, right - mWorkspaceRightClearPx,
            bottom, mTitleLineHeightPx, corner);
    }

    /**
     * Stands the Dock's line on the Dock's outline at rest while the Dock shows over a Workspace
     * and its palette is shut; tells the listener where it stands, or that none does (the pane
     * then wears its own bar). None stands on a side Dock, which has no top edge along the panes, nor
     * under the folded tabs, which stand on that edge. The line is made behind the Dock, in its
     * parent, on first need.
     */
    private void placeDockLine() {
        View dock = mView;
        if (mTitleLineHeightPx <= 0 || !(dock.getParent() instanceof ViewGroup)) return;
        ViewGroup parent = (ViewGroup) dock.getParent();
        TitleLineView line = mDockLine;
        if (line == null || line.getParent() != parent) {
            if (line == null) {
                line = new TitleLineView(dock.getContext());
                line.setGlassSource(new TopSpot.GlassSource() {
                    @Nullable @Override public Drawable glass(float radiusPx, @NonNull View anchor) {
                        return mHost.glass(radiusPx, anchor);
                    }

                    @Override public void letGo(@NonNull View anchor) {
                        mHost.keyboardHandle().letGlassGo(anchor);
                    }
                });
                if (mTitleLineAtBottom) line.setContents(mTitleLineContents);
                line.setShare(mTitleLineShare);
                mDockLine = line;
            }
            TitleLineView made = line;
            // Out of this layout pass: adding a child asks for one.
            AtOnce.post(dock, () -> {
                if (made.getParent() != null || !(mView.getParent() instanceof ViewGroup)) return;
                ViewGroup host = (ViewGroup) mView.getParent();
                host.addView(made, host.indexOfChild(mView), new ViewGroup.LayoutParams(0, 0));
            });
            return;
        }
        boolean stands = dock.getVisibility() == View.VISIBLE && dock.getWidth() > 0
            && !mDockKind.onHome() && !mView.paletteOpen() && !isStaged()
            && !mView.form().isRail() && !mView.foldRowStands();
        TitleLine.Place place = !stands ? null : TitleLine.onDock(dock.getLeft(),
            dock.getRight(), Math.round(dock.getTop() + dock.getTranslationY() - raiseDownPx() + mView.outlineTopPx()),
            mTitleLineHeightPx, mView.outlineCornerPx());
        boolean shown = place != null && mTitleLineAtBottom && !mTitleLineContents.isEmpty() && mTitleLineShare > 0f;
        if (place != null) {
            line.setPlace(place);
            line.setInk(partInk());
            if (line.getTranslationX() != place.left) line.setTranslationX(place.left);
            line.setTranslationY(place.top + raiseDownPx());
            sizeLine(line, place);
        }
        line.show(shown, mTitleLineAtOnce);
        boolean was = mView.lineAbove();
        mView.setLineAbove(shown, line.shownPx());
        if (was != shown) dressDockGlass(mHost.cornerRadiusPx());
        else joinDock();
        // In full screen no pane wears a line: the band told stays where it comes back.
        if (mFull.fullScreen()) return;
        TitleLineListener listener = mTitleLineListener;
        if (place == null) {
            if (mDockLineToldNone) return;
            mDockLineToldNone = true;
            mDockLineBand = null;
            if (listener != null) listener.onTitleLine(null, 0f, true);
            return;
        }
        parent.getLocationInWindow(mTitleLineLayerAt);
        android.graphics.Rect band = new android.graphics.Rect(place.left + mTitleLineLayerAt[0],
            place.bandTop + mTitleLineLayerAt[1], place.right + mTitleLineLayerAt[0],
            place.bottom + mTitleLineLayerAt[1]);
        float corner = TitleLine.cornerPx(place.cornerPx, mTitleLineHeightPx);
        if (!mDockLineToldNone && band.equals(mDockLineBand) && corner == mDockLineCorner) return;
        mDockLineToldNone = false;
        mDockLineBand = band;
        mDockLineCorner = corner;
        if (listener != null) listener.onTitleLine(band, corner, true);
    }

    /** Gives {@code line} {@code place}'s size in a posted step, outside the layout pass that placed it. */
    private void sizeLine(@NonNull TitleLineView line, @NonNull TitleLine.Place place) {
        ViewGroup.LayoutParams params = line.getLayoutParams();
        if (params == null || (params.width == place.width() && params.height == place.height())) return;
        AtOnce.post(line, () -> {
            TitleLine.Place now = line.place();
            ViewGroup.LayoutParams p = line.getLayoutParams();
            if (now == null || p == null || (p.width == now.width() && p.height == now.height())) return;
            p.width = now.width();
            p.height = now.height();
            line.setLayoutParams(p);
        });
    }

    /** The top status bar, for tests; null before {@link #attachTopBar}. */
    @Nullable
    ControlBarView topBar() {
        return mTopBar;
    }

    /** The face the clock wears from two lines tall; the date beside it at one line uses the same words. */
    public void setClockFace(@NonNull String face) {
        mFeed.clockFace.set(face);
    }

    /** How the navigation item looks: four arrows, or a line. */
    public void setNavigationLook(@NonNull String look) {
        mFeed.navigationLook.set(look);
    }

    @NonNull private final java.util.Set<ReadingKind> mReadingsOff = java.util.EnumSet.noneOf(ReadingKind.class);

    /** Apps a page of Home's deck holds (#501): 0 is as many as fit, and never more than fit. */
    public void setAppsPerPage(int apps) {
        mView.setAppsPerPage(apps);
    }

    /**
     * The Pinned apps' Icon size in percent of the deck's own icon, and their Spacing in dp
     * ({@link AppDeckLayout#GAP_AUTO}: spread evenly).
     */
    public void setAppIconLook(int sizePercent, int gapDp) {
        mFeed.appIconLook.set(new DockFeed.AppIconLook(sizePercent / 100f, gapDp));
    }

    /** Swipe on the Dock to move: a swipe on the Dock or its top row moves the screen ({@link #setSwipeFollows} sets how). */
    public void setSwipeNavigates(boolean on) {
        mFeed.swipeNavigates.set(on);
    }

    /** Whether a swipe on the Dock moves the screen with the finger ({@link DockSwipePolicy#step}). */
    public void setSwipeFollows(boolean follows) {
        mFeed.swipeFollows.set(follows);
    }

    /**
     * Whether status stands in the dock (#492). Without it Home's dock is its app row alone and
     * stands lower; the pages read the bar's top again through the layout.
     */
    public void setStatusInDock(boolean inDock) {
        if (inDock == mView.statusInDock()) return;
        mView.setStatusInDock(inDock);
        // A change of thickness, which the layout hears as it hears the letters' row.
        if (mAzRowListener != null) mAzRowListener.run();
    }

    /** How far the top status bar keeps off each side beyond its own margin: a rail's room there. */
    private int mTopBarLeftClearPx;
    private int mTopBarRightClearPx;

    /**
     * The top status bar ends beside the rail ({@code leftPx}, {@code rightPx}: the rail's room on
     * that side, 0 elsewhere), not over it. Compares first: a layout only on a change.
     */
    public void setTopBarBeside(int leftPx, int rightPx) {
        int left = Math.max(0, leftPx);
        int right = Math.max(0, rightPx);
        if (left == mTopBarLeftClearPx && right == mTopBarRightClearPx) return;
        mTopBarLeftClearPx = left;
        mTopBarRightClearPx = right;
        ControlBarView bar = mTopBar;
        if (bar == null || !(bar.getLayoutParams() instanceof android.view.ViewGroup.MarginLayoutParams)) return;
        android.view.ViewGroup.MarginLayoutParams params =
            (android.view.ViewGroup.MarginLayoutParams) bar.getLayoutParams();
        params.leftMargin = mTopBarSidePx + left;
        params.rightMargin = mTopBarSidePx + right;
        bar.setLayoutParams(params);
    }

    /** How far in from each side of its layer a title line under the top row ends: a rail's room there. */
    private int mLineLeftClearPx;
    private int mLineRightClearPx;
    /** The same as a Workspace's own rail will have it, while Home is in front. */
    private int mWorkspaceLineLeftClearPx;
    private int mWorkspaceLineRightClearPx;

    /**
     * A title line ends beside the rail in front ({@code leftPx}, {@code rightPx}: its room on that
     * side, 0 elsewhere), and beside a Workspace's ({@code workspaceLeftPx}, {@code workspaceRightPx}).
     * Compares first.
     */
    void setTitleLineBeside(int leftPx, int rightPx, int workspaceLeftPx, int workspaceRightPx) {
        if (leftPx == mLineLeftClearPx && rightPx == mLineRightClearPx
            && workspaceLeftPx == mWorkspaceLineLeftClearPx && workspaceRightPx == mWorkspaceLineRightClearPx) return;
        mLineLeftClearPx = leftPx;
        mLineRightClearPx = rightPx;
        mWorkspaceLineLeftClearPx = workspaceLeftPx;
        mWorkspaceLineRightClearPx = workspaceRightPx;
        placeTitleLine();
    }

    /** {@link #mTopBarLeftClearPx} and the right one as a Workspace's own rail will have them. */
    private int mWorkspaceLeftClearPx;
    private int mWorkspaceRightClearPx;

    /** What {@link #setTopBarBeside} will be told on a Workspace, while Home is in front. */
    void setWorkspaceTopBarBeside(int leftPx, int rightPx) {
        mWorkspaceLeftClearPx = Math.max(0, leftPx);
        mWorkspaceRightClearPx = Math.max(0, rightPx);
    }

    /** Whether a Workspace's top bar is a sheet across the screen, which a rail starts under. */
    boolean workspaceTopIsSheet() {
        return mTopBarDocked && mWorkspaceTopHeld;
    }

    /** How far down the window a Docked top bar reaches in the place in front, px; 0 with none, or Floating. */
    int topSheetBottomPx() {
        ControlBarView bar = mTopBar;
        if (bar == null || !mTopBarDocked || !mFrontTopHeld) return 0;
        return StatusPlacement.topBarHeightPx(mFrontTopDp, bar.getResources().getDisplayMetrics().density)
            + bar.topInsetPx();
    }

    /** The top bar's air from each side, px: Margin Floating, none Docked ({@link #setTopBarForm}). */
    private int mTopBarSidePx;
    /** Whether the top bar is Docked: full width from the screen's top, square there. */
    private boolean mTopBarDocked;

    /**
     * Shapes the top bar as Global's Form says: Docked runs it
     * from the screen's top, full width, square there; Floating stands it {@code sidePx} (Margin)
     * in from each side under Android's status bar. Compares first: a layout only on a change.
     */
    public void setTopBarForm(boolean docked, int sidePx) {
        int side = docked ? 0 : Math.max(0, sidePx);
        if (docked == mTopBarDocked && side == mTopBarSidePx) return;
        mTopBarDocked = docked;
        mTopBarSidePx = side;
        syncBehindStatusBar();
        ControlBarView bar = mTopBar;
        if (bar == null) return;
        bar.setFlush(ControlBarPlacement.FlushEdge.ofTopBar(docked));
        TopSpot spot = bar.topSpot();
        if (spot != null) spot.setDocked(docked);
        if (bar.getLayoutParams() instanceof android.view.ViewGroup.MarginLayoutParams) {
            android.view.ViewGroup.MarginLayoutParams params =
                (android.view.ViewGroup.MarginLayoutParams) bar.getLayoutParams();
            params.leftMargin = side + mTopBarLeftClearPx;
            params.rightMargin = side + mTopBarRightClearPx;
            bar.setLayoutParams(params);
        }
    }

    @Nullable private Runnable mTopHeldListener;
    /** The camera's keep-out box in window px while Full screen hides Android's bars; null else. */
    @Nullable private int[] mTopBarCameraBox;
    private float mScreenCornerPx;

    /**
     * The camera's keep-out box, window px, while Full screen hides Android's bars (null otherwise):
     * the top bar's items, or with none a lone window's title line, rise to the screen's top past
     * it where it can ({@link TopBarCamera}). {@code screenCornerPx} is the screen's top corner radius.
     */
    public void setTopBarCameraBox(@Nullable int[] box, float screenCornerPx) {
        mScreenCornerPx = Math.max(0f, screenCornerPx);
        mTopBarCameraBox = box == null ? null : box.clone();
        TopSpot spot = mTopBar == null ? null : mTopBar.topSpot();
        if (spot != null) spot.setCameraBox(mTopBarCameraBox);
        if (mTopBar != null) mTopBar.setScreenCornerPx(mScreenCornerPx);
        placeTitleLine();
    }

    /** Whether the top bar stands at the screen's top past the camera rather than under it. */
    public boolean topBarRises() {
        TopSpot spot = mTopBar == null ? null : mTopBar.topSpot();
        return spot != null && spot.rises();
    }
    /** The top bars' heights, dp ({@link StatusPlacement#topBarDp}): Home's, a Workspace's and the one in front. */
    private float mHomeTopDp = StatusPlacement.MIN_TOP_BAR_DP;
    private float mWorkspaceTopDp = StatusPlacement.MIN_TOP_BAR_DP;
    private float mFrontTopDp = StatusPlacement.MIN_TOP_BAR_DP;
    /** The height a Workspace's top bar's corners round, dp ({@link StatusPlacement#topEndRowDp}). */
    private float mWorkspaceTopEndDp = StatusPlacement.MIN_TOP_BAR_DP;

    /** The top bar stands {@code dp} tall: the front layout's top row's height; set only when it changes. */
    private void sizeTopBar(float dp) {
        mFrontTopDp = dp;
        ControlBarView bar = mTopBar;
        if (bar == null) return;
        android.view.ViewGroup.LayoutParams params = bar.getLayoutParams();
        // Docked, it also reaches up behind Android's status bar (TopSpot).
        int px = StatusPlacement.topBarHeightPx(dp, bar.getResources().getDisplayMetrics().density)
            + bar.topInsetPx();
        if (params == null || params.height == px) return;
        params.height = px;
        bar.setLayoutParams(params);
    }

    /**
     * How tall the top bar stands over Home's pages ({@code home}) or a Workspace's panes, dp
     * ({@link StatusPlacement#topBarDp}).
     */
    public float topBarDp(boolean home) {
        return home ? mHomeTopDp : mWorkspaceTopDp;
    }

    /**
     * Whether a Workspace's panes start under the top bar: its top row holds anything. The bar
     * stays while typing, so the panes' top never moves with the keyboard.
     */
    public boolean workspaceTopHeld() {
        return mWorkspaceTopHeld;
    }

    /**
     * Told when Home's top row starts or stops holding anything ({@link #topHeld}), or a
     * Workspace's does ({@link #workspaceTopHeld}), or either's height changes ({@link #topBarDp}),
     * or the bar rises past the camera or stops ({@link #topBarRises}).
     */
    public void setTopHeldListener(@Nullable Runnable listener) {
        mTopHeldListener = listener;
    }

    /** Whether Home's top row holds anything, so the top status bar stands on Home. */
    public boolean topHeld() {
        return mTopHeld;
    }

    /** Whether status stands in the dock (#492). */
    public boolean statusInDock() {
        return mView.statusInDock();
    }

    /** The most apps a page of Home's deck holds on this screen; 0 before the deck was placed. */
    public int appsPerPageCapacity() {
        return mView.appsPerPageCapacity();
    }

    /** The largest Icon size, in percent, the deck's rows hold on this screen; 100 before it was placed. */
    public int largestAppIconSize() {
        // The most of the decks shown, the Dock's and the top spot's: each holds the size to its own.
        float largest = 0f;
        if (mView.deckShown()) largest = mView.largestAppIconScale();
        if (mTopBar != null && mTopBar.deckShown()) largest = Math.max(largest, mTopBar.largestAppIconScale());
        if (largest <= 0f) largest = mView.largestAppIconScale();
        return (int) Math.floor(largest * 100f + 1e-3f);
    }

    /** {@code bar.reading} changed: the slot is read again. */
    public void onReadingSettingChanged() {
        if (mReadings == null) return;
        mReadings.refresh();
        if (!isReadingShown()) closeReadingCard();
    }

    private boolean isReadingShown() {
        // Shown somewhere: in the dock, or in the top bar (#492).
        return mReadings != null ? mSlotShown : mView.readingShown();
    }

    /** One system sample, from the activity's sampler. */
    public void onStats(@NonNull com.termux.app.statusbar.SystemStatsController.Stats stats, long nowMs) {
        if (mReadings != null) mReadings.onStats(stats, nowMs);
    }

    /** The last answer and the hour its next hours were read at: a later hour reads them again. */
    @Nullable private com.termux.app.statusbar.WeatherController.Weather mWeather;
    private int mWeatherHour = -1;

    /** The next hours read from the last answer again when the hour has turned since. */
    private void readDockWeather(boolean always) {
        com.termux.app.statusbar.WeatherController.Weather weather = mWeather;
        if (weather == null) return;
        java.util.Calendar now = java.util.Calendar.getInstance();
        int hour = now.get(java.util.Calendar.DAY_OF_YEAR) * 24 + now.get(java.util.Calendar.HOUR_OF_DAY);
        if (!always && hour == mWeatherHour) return;
        mWeatherHour = hour;
        mFeed.dockWeather.set(DockWeather.of(mView.getContext(), weather, mReadings != null && mReadings.fahrenheit(), now));
    }

    /** The weather controller answered. */
    public void onWeather(@NonNull com.termux.app.statusbar.WeatherController.Weather weather) {
        if (mReadings != null) mReadings.onWeather(weather);
        // The Dock's larger weather forms: the condition, the day's high and low, the next hours.
        mWeather = weather;
        readDockWeather(true);
    }

    /** The launcher is in front, or is not. */
    public void setInFront(boolean front) {
        if (mReadings != null) mReadings.setInFront(front);
        // A player whose minute passed while the phone slept is gone before the Dock is seen.
        if (front) mPlayerPresence.recheck();
        // Back in front an hour or more after the answer: the first hour listed is not a past one.
        if (front) readDockWeather(false);
    }

    /** Whether the slot wants the system sampler now. */
    public boolean readingWantsSampler() {
        return mReadings != null && mReadings.wantsSampler();
    }

    /** Whether the slot wants the weather now. */
    public boolean readingWantsWeather() {
        return mReadings != null && mReadings.wantsWeather();
    }

    /** Whether the status popover is open. */
    public boolean isReadingCardOpen() {
        return mReadingCard != null && mReadingCard.isOpen();
    }

    /** Closes the status popover; false when it was not open (Back's answer). */
    public boolean closeReadingCard() {
        if (!isReadingCardOpen()) return false;
        mReadingCard.close();
        if (mReadings != null) mReadings.setCardOpen(false);
        return true;
    }

    /** The bar is going away: the readings' sources stop and the card goes. */
    public void releaseReadings() {
        closeReadingCard();
        mPlayerPresence.release();
        if (mReadings != null) mReadings.release();
    }

    @Override
    public void onReading(@Nullable ReadingKind glyph) {
        onReading(mView, glyph);
    }

    @Override
    public void onReading(@NonNull ControlBarView from, @Nullable ReadingKind glyph) {
        if (glyph == ReadingKind.MEDIA && com.termux.app.statusbar.TopPaneFeed.getMedia() == null
            && !com.termux.app.launcher.notifications.LauncherNotificationAccess.isEnabled(from.getContext())) {
            // Nothing can show as playing without access: the setting that grants it, as Notifications does.
            onNotifications(null);
            return;
        }
        if (mReadings == null) return;
        // The glyphs carry no numbers, so a tap on them opens the status popover (#494) on the glyph
        // tapped, which has the exact ones.
        onReadingHeld(from, from.readingCell(), glyph);
    }

    @Override
    public void onReadingHeld(@NonNull android.graphics.Rect cell, @Nullable ReadingKind glyph) {
        onReadingHeld(mView, cell, glyph);
    }

    @Override
    public void onReadingHeld(@NonNull ControlBarView from, @NonNull android.graphics.Rect cell,
                              @Nullable ReadingKind glyph) {
        openStatusCard(from, cell, glyph);
    }

    /**
     * Opens the status popover (#494) from {@code bar}'s {@code cell}, on {@code glyph}'s tab: up
     * from the dock, down from the top bar (it opens away from the half of the screen it is in).
     */
    private void openStatusCard(@NonNull View bar, @NonNull android.graphics.Rect cell,
                                @Nullable ReadingKind glyph) {
        if (mReadings == null || isReadingCardOpen()) return;
        if (mReadingCard == null) {
            mReadingCard = new ReadingCardView(mView.getContext(), new ReadingCardView.Listener() {
                @Override public void onDismiss() {
                    closeReadingCard();
                }

                @Override public void onProcesses(boolean open) {
                    if (mReadings != null) mReadings.setProcessesOpen(open);
                }

                @Override public void onMediaShown(boolean shown) {
                    mMediaCardShown = shown;
                    mView.setMediaCardOpen(shown);
                    if (mTopBar != null) mTopBar.setMediaCardOpen(shown);
                    if (!shown) mView.post(mPlayerPresence::recheck);
                }

                @Override public boolean weatherNeedsLocation() {
                    return mWeatherNeedsLocation.getAsBoolean();
                }

                @Override public void onAllowLocation() {
                    mWeatherLocationAsk.run();
                }
            });
        }
        // One popover at a time: it opens fresh on the tab of what was touched.
        mReadingCard.bind(mReadings.details(), mReadings.fahrenheit());
        ReadingKind tab = StatusPopoverPage.openingTab(glyph,
            com.termux.app.statusbar.TopPaneFeed.getMedia() != null);
        // The dock stands above its reading cell by its padding: the gap is kept from the dock's
        // drawn top, not the cell's.
        android.graphics.Rect anchor = new android.graphics.Rect(cell);
        if (bar == mView) {
            anchor.top = StatusPopoverPlacement.anchorTop(cell.top, mView.drawnTopPx(), mView.form().isRail());
        }
        if (!mReadingCard.show(bar, anchor, tab)) return;
        mReadings.setCardOpen(true);
        sheetOpened();
    }

    // ---- the Switcher ----------------------------------------------------------------

    /**
     * Gives the bar its Switcher ({@link Switcher}): a flick on the four-arrow button steps at
     * once. The button's hold is its hint, and a tap on the place badge is Overview's.
     */
    public void attachSwitcher(@NonNull android.app.Activity activity, @NonNull Switcher.Host host) {
        if (mSwitcher != null) return;
        mSwitcher = new Switcher(activity, host);
        mScreenDrag = host.screenDrag(new ScreenDragShown());
        mFeed.overviewTap.set(true);
    }

    /** The screen a swipe on the Dock or its top row moves; null before there is one. */
    @Nullable private com.termux.app.touch.ScreenDrag mScreenDrag;

    @Nullable
    @Override
    public com.termux.app.touch.ScreenDrag screenDrag() {
        return mScreenDrag;
    }

    /** The Dock and its top row follow the screen under a finger, wherever that finger is. */
    private final class ScreenDragShown implements com.termux.app.touch.ScreenDrag.Watcher {
        @Override public void onScreenDragged(boolean sideways, int step, float share) {
            mView.screenDragged(sideways, step, share);
            if (mTopBar != null) mTopBar.screenDragged(sideways, step, share);
        }

        @Override public void onScreenDragEnded(boolean sideways, int step) {
            mView.screenDragEnded(sideways, step);
            if (mTopBar != null) mTopBar.screenDragEnded(sideways, step);
            if (step == 0) return;
            if (!sideways) onPlaceSwiped();
            // Once the place it went to is the one in front.
            mView.post(() -> { if (mSwitcher != null) mSwitcher.sayFront(mView); });
        }
    }

    /** Whether Go to Display has somewhere to go; its Dock buttons dim while it has not. */
    public void setDisplayOpen(boolean open) {
        mFeed.displayOpen.set(open);
    }

    /**
     * Gives the bar's search its A–Z rail (#437): pressing Search and sliding up raises
     * {@link com.termux.app.azrail.AzRail}; letting go on an app opens it.
     */
    public void attachAzRail(@NonNull android.app.Activity activity, @NonNull com.termux.app.azrail.AzRail.Host host) {
        if (mAzRail != null) return;
        mAzRail = new com.termux.app.azrail.AzRail(activity, host);
        mView.setAzEnabled(true);
    }

    @Override
    public boolean onAzCanRaise() {
        return mAzRail != null && mAzRail.canRaise();
    }

    @Override
    public boolean onAzRaise(float downRawX) {
        return mAzRail != null && mAzRail.raise(mView, mView.form().isRail(), downRawX);
    }

    @Override
    public void onAzTrack(float rawX, float rawY) {
        if (mAzRail != null) mAzRail.track(rawX, rawY);
    }

    @Override
    public void onAzRelease(float rawX, float rawY) {
        if (mAzRail != null) mAzRail.release(rawX, rawY);
    }

    @Override
    public void onAzCancel() {
        if (mAzRail != null) mAzRail.cancel();
    }

    /**
     * A tap on the place badge or its More, a hold where nothing has one of its own, or the bar's
     * Overview action: Overview, to stay (2026-12-09).
     */
    @Override
    public void onOverviewAsked() {
        mHost.openOverview();
    }

    @Override
    public void onOverviewPressed() {
        mOverviewAhead.run();
    }

    @Override
    public boolean onThumbFlick(@NonNull JoystickSteps.Dir dir) {
        return mSwitcher != null && mSwitcher.flick(mView, dir);
    }

    @Override
    public void onPlaceTapped(boolean up) {
        if (mWatch != null) mWatch.onPlaceTapped(up);
    }

    @Override
    public void onPlaceSwiped() {
        if (mWatch != null) mWatch.onPlaceSwiped();
    }

    // ---- the quick reply ------------------------------------------------------------------------

    /**
     * Gives the bar its quick reply ({@link QuickReply}): a slide up from a pinned app icon showing a
     * notification dot opens a card to answer that app's conversation.
     */
    public void attachQuickReply(@NonNull android.app.Activity activity, @NonNull QuickReply.Host host) {
        if (mQuickReply != null) return;
        mQuickReply = new QuickReply(activity, host);
        mFeed.quickReplyEnabled.set(true);
    }

    @Override
    public boolean onQuickReplyClaims(@NonNull java.util.Set<String> dotted, @Nullable String start) {
        if (mQuickReply == null) return false;
        java.util.List<QuickReplyPicks.Conversation> picks = mQuickReply.dockPicks(dotted, start);
        // The pressed app's own conversation leads the picks; none of it, no card.
        return startsTheCard(picks, start);
    }

    private static boolean startsTheCard(@NonNull java.util.List<QuickReplyPicks.Conversation> picks,
                                         @Nullable String start) {
        return QuickReplyPicks.leadsWith(picks, start);
    }

    @Override
    public boolean onQuickReplyOpen(@NonNull java.util.Set<String> dotted, @Nullable String start) {
        if (mQuickReply == null) return false;
        java.util.List<QuickReplyPicks.Conversation> picks = mQuickReply.dockPicks(dotted, start);
        // The notifications may have changed since the claim: open only on the pressed app's own.
        if (!startsTheCard(picks, start)) return false;
        boolean opened = mQuickReply.open(mView, picks);
        if (opened) sheetOpened();
        return opened;
    }

    /** Whether the quick reply's card is up. */
    public boolean isQuickReplyOpen() {
        return mQuickReply != null && mQuickReply.isOpen();
    }

    /** Back or Esc closes the quick reply; false when it was not up. */
    public boolean closeQuickReply() {
        return mQuickReply != null && mQuickReply.onBack();
    }

    /** The open quick reply's field, which the launcher keyboard types into; null when none. */
    @Nullable
    public android.widget.EditText quickReplyField() {
        return mQuickReply == null ? null : mQuickReply.field();
    }

    /** A home press: Home's App deck goes back to its first app page, as the wall to its Home page. */
    public void resetAppPage() {
        mView.resetAppPage();
    }

    /** The packages whose pinned icons carry a notification dot (none while dots are off). */
    public void setDotPackages(@NonNull java.util.Set<String> packages) {
        mFeed.dotPackages.set(packages);
        // The notifications changed: an item that lists them reads them again.
        if (mNotesFeed != null) mNotesFeed.refresh(mView.notesIconPx());
    }

    /** Reads what the Notifications item lists; null while no item shows more than the bell. */
    @Nullable private DockNotesFeed mNotesFeed;

    /**
     * Whether a Notifications item in the Dock in front or in Home's top row shows more than the
     * bell: the feed then reads the shade, and stops when none does.
     */
    private void syncNotes(@Nullable DockLayout front, @NonNull List<DockItem> top) {
        boolean wanted = false;
        if (front != null) {
            for (com.termux.app.controlbar.dock.DockRow row : front.rows()) {
                if (row.isTop()) continue;
                for (List<DockItem> page : row.pages()) {
                    for (DockItem item : page) wanted |= listsNotes(item, row, item.height());
                }
            }
        }
        if (mDockKind.onHome()) for (DockItem item : top) wanted |= listsNotes(item, null, 1);
        if (wanted && mNotesFeed == null) {
            mNotesFeed = new DockNotesFeed(mView.getContext(), notes -> {
                DockNotes last = mFeed.notes.value();
                if (last != null && notes.sameAs(last)) return;
                mFeed.notes.set(notes);
            });
            com.termux.app.launcher.icon.PackageIcons.readAgainOnceListed(mView.getContext(), () -> {
                if (mNotesFeed != null) mNotesFeed.refresh(mView.notesIconPx());
            });
            mNotesFeed.refresh(mView.notesIconPx());
        } else if (!wanted && mNotesFeed != null) {
            mNotesFeed.release();
            mNotesFeed = null;
            mFeed.notes.set(DockNotes.EMPTY);
        }
    }

    /** Whether {@code item}, {@code lines} tall, is a Notifications item that shows the apps or the notifications. */
    private boolean listsNotes(@NonNull DockItem item, @Nullable com.termux.app.controlbar.dock.DockRow row, int lines) {
        return item.isBlock() && item.block() == com.termux.app.controlbar.dock.DockBlock.NOTIFICATIONS
            && DockItemForm.listsNotes(itemDp(item, row), lines);
    }

    /**
     * The most room {@code item} can stand in, dp: its share of a line as wide as the screen. The
     * view picks an item's form from the room it really placed it in, which margins only make
     * smaller; so a source this starts is one the drawn form may read, never one it lacks.
     * {@code row} is the Dock row holding it, null on the top bar.
     */
    private float itemDp(@NonNull DockItem item, @Nullable com.termux.app.controlbar.dock.DockRow row) {
        // Down the rail a row is a column: an item there is as wide as its column is thick, the
        // band height the view places columns by (a one-line column is as thick as its tallest item).
        DockLayout front = dockLayout(mDockKind);
        if (row != null && front != null && mView.form().isRail()) {
            return DockBands.bandDp(row, front, ControlBarPlacement.Place.of(mDockKind.onHome()));
        }
        return DockItemForm.widthDp(item.width(), mView.getResources().getConfiguration().screenWidthDp);
    }

    @Override
    public void onNotifications(@Nullable String key) {
        openNotifications(key);
    }

    // ---- the held mark's pane menu and drag (#425) --------------------------------------------

    /** Whether a sheet of the bar is open: the card of every reading or a pane's menu. */
    public boolean isSheetOpen() {
        return isReadingCardOpen() || isPaneMenuOpen();
    }

    /** Closes the bar's open sheet; false when none was open (Back's answer). */
    public boolean closeSheet() {
        boolean menu = closePaneMenu();
        return closeReadingCard() || menu;
    }

    /** Whether the matches of a search typed in a terminal stand in the bar. */
    public boolean showsSearch() {
        return mView.searchShown();
    }

    /** Whether a pane's menu is open. */
    public boolean isPaneMenuOpen() {
        return mPaneMenu != null && mPaneMenu.isOpen();
    }

    /** Closes the pane menu; false when it was not open. */
    public boolean closePaneMenu() {
        long pane = mMenuPane;
        mMenuPane = -1L;
        if (pane >= 0) cardShown(pane, false);
        if (!isPaneMenuOpen()) return false;
        mPaneMenu.close();
        return true;
    }

    /** Tells the desktop pane {@code pane}'s card opened or closed: its pill wears the accent while open. */
    private void cardShown(long pane, boolean open) {
        PaneActions actions = mDesktop.paneActions();
        if (actions != null) actions.cardShown(pane, open);
    }

    /** The window a Workspace's mark stands for, or -1 for a pane's mark, a dot or no mark. */
    private int windowOfMark(int index) {
        ControlBarRows rows = mRows;
        if (rows == null || rows.home || index < 0 || index >= rows.marks.size()) return -1;
        return rows.marks.get(index).window;
    }

    /** Mark {@code index}'s cell in the bar, or the bar itself while it is not laid out. */
    @NonNull
    private android.graphics.Rect markCellOf(int index) {
        android.graphics.Rect cell = mView.markCell(index);
        return cell.isEmpty() ? new android.graphics.Rect(0, 0, mView.getWidth(), mView.getHeight()) : cell;
    }

    /** The pane a mark stands for, or -1 for a Home page's dot or no mark. */
    private long paneOfMark(int index) {
        ControlBarRows rows = mRows;
        if (rows == null || rows.home || index < 0 || index >= rows.marks.size()) return -1L;
        return rows.marks.get(index).target;
    }

    @Override
    public void onMarkHeld(int index, @NonNull android.graphics.Rect cell) {
        onMarkHeld(mView, index, cell);
    }

    @Override
    public boolean markCarries(int index) {
        return windowOfMark(index) < 0;
    }

    @Override
    public void onMarkHeld(@NonNull ControlBarView from, int index, @NonNull android.graphics.Rect cell) {
        int window = windowOfMark(index);
        if (window >= 0) {
            openWindowCard(from, window, cell);
            return;
        }
        long pane = paneOfMark(index);
        if (pane < 0) return;
        mHeldMark = index;
        // The menu is about the pane in front: the held one comes in front first. A minimised
        // one stays minimised (focusing it would show it); its menu offers Restore.
        ControlBarRows rows = mRows;
        if (rows != null && !rows.marks.get(index).dim) mDesktop.focusPane(pane);
        openPaneMenu(from, pane, cell);
    }

    /**
     * A window's card, from a hold on its Dock mark: two pills just above the mark,
     * Rename and Close (the developer, 2026-12-12). Rename types into the launcher's own field with
     * the in-app keyboard, above the mark; Close closes the window's panes, each asking first when a
     * program runs.
     */
    private void openWindowCard(@NonNull ControlBarView from, int window, @NonNull android.graphics.Rect cell) {
        closePaneMenu();
        // The window is named by its lead pane, not its place in the row: a row that changes under
        // the open card cannot turn Rename or Close onto another window.
        long pane = leadOfWindow(window);
        if (pane < 0) return;
        List<PillCapsule.Pill> pills = new ArrayList<>(2);
        pills.add(new PillCapsule.Pill(R.string.dock_window_rename, R.drawable.ic_ms_edit, () -> renameWindow(from, pane, cell)));
        pills.add(new PillCapsule.Pill(R.string.dock_window_close, R.drawable.ic_rl_close, () -> mDesktop.closeFrontWindow(pane)));
        mWindowCard.show(from, cell.left, cell.top, cell.width(), cell.height(), pills);
    }

    /** Window {@code window}'s lead pane, or -1 when the front Workspace has no such window. */
    private long leadOfWindow(int window) {
        List<com.termux.app.tiling.Windows.Shape> windows = mDesktop.frontWindows();
        return window < 0 || window >= windows.size() ? -1 : windows.get(window).lead;
    }

    /** The name of the window holding {@code pane}, asked for clear of its mark at {@code cell} (in {@code from}). */
    private void renameWindow(@NonNull ControlBarView from, long pane, @NonNull android.graphics.Rect cell) {
        com.termux.app.tiling.Windows.Shape shape = null;
        for (com.termux.app.tiling.Windows.Shape s : mDesktop.frontWindows()) if (s.holds(pane)) shape = s;
        if (shape == null) return;
        // The mark across, the whole bar up and down: the field stands clear of the bar, not on it,
        // read where the bar stands now (it rides the keyboard up as the field opens).
        android.graphics.Rect cellAcross = new android.graphics.Rect(cell);
        java.util.function.Supplier<android.graphics.Rect> inWindow = () -> {
            if (!from.isShown()) return null;
            int[] at = new int[2];
            from.getLocationInWindow(at);
            android.graphics.Rect rect = new android.graphics.Rect(cellAcross.left, 0, cellAcross.right, from.getHeight());
            rect.offset(at[0], at[1]);
            return rect;
        };
        NameAsker asker = mNameAsker;
        if (asker != null) asker.ask(shape.name, inWindow, name -> mDesktop.renameFrontWindow(pane, name));
    }

    /** Opens pane {@code pane}'s menu over {@code cell} (bar coordinates). */
    void openPaneMenu(@NonNull ControlBarView from, long pane, @NonNull android.graphics.Rect cell) {
        openPaneMenu(from, pane, cell, false);
    }

    /** Opens pane {@code pane}'s menu over {@code rect}: a held mark's cell, or with {@code below} a rect on screen it hangs under. */
    private void openPaneMenu(@NonNull ControlBarView from, long pane, @NonNull android.graphics.Rect rect,
                                boolean below) {
        PaneActions actions = mDesktop.paneActions();
        PaneMenu.Subject subject = actions == null ? null : actions.menuOf(pane);
        if (subject == null) return;
        if (mPaneMenu == null) {
            mPaneMenu = new PaneMenuView(mView.getContext(), style(), new PaneMenuView.Listener() {
                @Override public void onRow(@NonNull PaneMenu.Row row) {
                    PaneMenuView card = mPaneMenu;
                    PaneMenu.Subject shown = card == null ? null : card.subject();
                    if (mMenuPane < 0 || shown == null) return;
                    chooseFromMenu(mMenuPane, shown, row);
                }
                @Override public void onDismiss() {
                    closePaneMenu();
                }
            });
        }
        closeReadingCard();
        long before = mMenuPane;
        if (before >= 0 && before != pane) cardShown(before, false);
        mMenuPane = pane;
        if (!below && from != mView) {
            // Nothing stands above the top spot: the menu hangs under the cell, on screen.
            int[] at = new int[2];
            from.getLocationOnScreen(at);
            rect = new android.graphics.Rect(rect);
            rect.offset(at[0], at[1]);
            below = true;
        }
        boolean shown = below ? mPaneMenu.showBelow(mView, rect, subject, nameOf(pane))
            : mPaneMenu.show(from, rect, from.form().isRail(), subject, nameOf(pane));
        if (!shown) {
            mMenuPane = -1L;
            return;
        }
        cardShown(pane, true);
        sheetOpened();
    }

    @NonNull
    private String nameOf(long pane) {
        for (TilingPane each : mDesktop.frontPanes()) {
            if (each.id() == pane) return PaneMenuView.paneName(mView.getContext(), each.name(), each.kind());
        }
        return PaneMenuView.paneName(mView.getContext(), null, null);
    }

    @NonNull
    private ReadingCardView.Style style() {
        return new ReadingCardView.Style() {
            @Override public float cornerRadiusPx() { return mHost.cornerRadiusPx(); }
            @Override public int ink() { return mHost.ink(); }
            @Override public int accent() { return mHost.accent(); }
        };
    }

    /**
     * Row {@code row} was chosen on a card showing {@code shown} for pane {@code pane}. When the
     * stack has changed under the card (a Workspace came or went, so its numbers are not true), the
     * card is drawn again from the stack as it is and the tap is spent: false. Else the row runs and
     * the card closes: true.
     */
    boolean chooseFromMenu(long pane, @NonNull PaneMenu.Subject shown, @NonNull PaneMenu.Row row) {
        PaneActions actions = mDesktop.paneActions();
        PaneMenu.Subject now = actions == null ? null : actions.menuOf(pane);
        if (now == null) {
            closePaneMenu();
            return false;
        }
        if (!now.sameAs(shown)) {
            if (isPaneMenuOpen()) mPaneMenu.rebind(now);
            return false;
        }
        closePaneMenu();
        onPaneMenuRow(pane, row);
        return true;
    }

    private static boolean hasMark(@NonNull ControlBarRows rows, long pane) {
        if (rows.home) return false;
        for (ControlBarRows.Mark mark : rows.marks) if (mark.target == pane) return true;
        return false;
    }

    /** Part {@code row} of pane {@code pane}'s card was chosen (from the card or a screen reader). */
    void onPaneMenuRow(long pane, @NonNull PaneMenu.Row row) {
        PaneActions actions = mDesktop.paneActions();
        if (actions == null) return;
        if (row.action == PaneMenu.Action.STATE) {
            // A state tile: the steps from where the pane stands now, each as its own part.
            PaneMenu.Subject now = row.state == null ? null : actions.menuOf(pane);
            if (now == null) return;
            for (PaneMenu.Action step : now.stepsTo(row.state)) runStep(actions, pane, step, row);
            return;
        }
        runStep(actions, pane, row.action, row);
    }

    private void runStep(@NonNull PaneActions actions, long pane, @NonNull PaneMenu.Action action,
                         @NonNull PaneMenu.Row row) {
        switch (action) {
            case FLOAT:
            case TILE:
                actions.toggleFloat(pane);
                break;
            case PIN:
            case UNPIN:
                actions.togglePin(pane);
                break;
            case FLOAT_AND_PIN:
                if (actions.toggleFloat(pane)) actions.togglePin(pane);
                break;
            case SPLIT_BESIDE:
            case SPLIT_STACKED:
                actions.split(pane, action == PaneMenu.Action.SPLIT_BESIDE);
                break;
            case RENAME:
                actions.rename(pane);
                break;
            case FULL_SCREEN:
                actions.setFullScreen(pane, true);
                break;
            case LEAVE_FULL_SCREEN:
                actions.setFullScreen(pane, false);
                break;
            case MINIMISE:
                actions.setMinimised(pane, true);
                break;
            case RESTORE:
                // As a tap on its mark: the pane is shown, focused and scrolled into view.
                mDesktop.focusPane(pane);
                break;
            case MAXIMISE:
            case UNMAXIMISE:
                actions.toggleMaximised(pane);
                break;
            case SCALE:
                actions.showScale(pane);
                break;
            case SWIPES_TO_PROGRAM:
            case SWIPES_TO_WINDOWS:
                actions.setSwipesToProgram(pane, action == PaneMenu.Action.SWIPES_TO_PROGRAM);
                break;
            case MOVE:
                if (row.place != null) actions.moveTo(pane, row.place);
                break;
            case CLOSE:
                actions.close(pane);
                break;
            case STATE:
            default:
                break;
        }
    }

    /** The rows a screen reader offers on mark {@code index} (its pane's menu, lists flattened). */
    @NonNull
    @Override
    public List<PaneMenu.Row> markActions(int index) {
        // A window's mark offers its card's two: Rename and Close.
        if (windowOfMark(index) >= 0) return java.util.Arrays.asList(PaneMenu.Row.of(PaneMenu.Action.RENAME),
            PaneMenu.Row.of(PaneMenu.Action.CLOSE));
        long pane = paneOfMark(index);
        PaneActions actions = pane < 0 ? null : mDesktop.paneActions();
        PaneMenu.Subject subject = actions == null ? null : actions.menuOf(pane);
        return subject == null ? java.util.Collections.<PaneMenu.Row>emptyList() : subject.flat();
    }

    @Override
    public void onMarkAction(int index, @NonNull PaneMenu.Row row) {
        int window = windowOfMark(index);
        if (window >= 0) {
            long pane = leadOfWindow(window);
            if (pane < 0) return;
            if (row.action == PaneMenu.Action.CLOSE) mDesktop.closeFrontWindow(pane);
            else if (row.action == PaneMenu.Action.RENAME) renameWindow(mView, pane, markCellOf(index));
            return;
        }
        long pane = paneOfMark(index);
        if (pane >= 0) onPaneMenuRow(pane, row);
    }

    /** The pane's moves the menu does not already hold (Float and Send to are its rows). */
    @NonNull
    @Override
    public List<com.termux.app.tiling.desktop.PaneMove> markMoves(int index) {
        long pane = paneOfMark(index);
        PaneActions actions = pane < 0 ? null : mDesktop.paneActions();
        if (actions == null) return java.util.Collections.emptyList();
        List<com.termux.app.tiling.desktop.PaneMove> out = new java.util.ArrayList<>();
        for (com.termux.app.tiling.desktop.PaneMove move : actions.moves(pane)) {
            if (!MarkMoves.inMenu(move.kind)) out.add(move);
        }
        return out;
    }

    @Override
    public boolean onMarkMove(int index, @NonNull com.termux.app.tiling.desktop.PaneMove move) {
        long pane = paneOfMark(index);
        PaneActions actions = pane < 0 ? null : mDesktop.paneActions();
        return actions != null && actions.runMove(pane, move);
    }

    @Nullable
    @Override
    public String markActionDone(int index, @NonNull PaneMenu.Row row) {
        return MarkMoves.spoken(mView.getContext(), row);
    }

    @Override
    public boolean canStepPlace(int step) {
        return mDesktop.canStepPlace(step);
    }

    @Override
    public boolean placesSideways() {
        return mDesktop.placesSideways();
    }

    @Override
    public int placeFirst() {
        return mDesktop.placeFirst();
    }

    @Override
    public int placeLast() {
        return mDesktop.placeLast();
    }

    @Override
    public int placeDisplay() {
        return mDesktop.displayLevel();
    }

    /** The Workspaces reel chose {@code level}: go there, as a tap on that Workspace's number does. */
    @Override
    public boolean onPlaceLevel(int level) {
        return mDesktop.goToLevel(level);
    }

    @Nullable
    @Override
    public String onStepPlace(int step) {
        if (!mDesktop.stepPlace(step)) return null;
        Place front = mDesktop.front();
        android.content.Context context = mView.getContext();
        if (front.isHome()) return context.getString(com.termux.R.string.workspace_list_home);
        String name = mDesktop.frontName();
        if (name != null && !name.trim().isEmpty()) return name;
        return context.getString(com.termux.R.string.workspace_list_unnamed,
            ControlBarRows.shown(front.workspaceNumber(), mDesktop.displayLevel()));
    }

    @Override
    public void onMarkDragStart(int index) {
        // A held mark that moves is carried: its menu goes.
        closePaneMenu();
    }

    @Override
    public void onMarkReorder(int index, int onto) {
        long pane = paneOfMark(index);
        long target = paneOfMark(onto);
        PaneActions actions = mDesktop.paneActions();
        if (pane < 0 || target < 0 || pane == target || actions == null) return;
        actions.reorder(pane, target);
    }

    /** A hold on the place badge: on a Workspace, its menu ({@link WorkspaceMenu}). */
    @Override
    public void onPlaceHeld() {
        onPlaceHeld(mView);
    }

    @Override
    public void onPlaceHeld(@NonNull ControlBarView from) {
        if (mDesktop.front().isHome()) return;
        mMenuOpen = true;
        WorkspaceMenu.show(from, !mDesktop.frontPanes().isEmpty(), mDesktop.frontAutoTile(),
            mDesktop.frontFitPanes(), new WorkspaceMenu.Choice() {
                @Override public void onAutoTileChosen(boolean on) { mDesktop.setFrontAutoTile(on); }
                @Override public void onFitPanesChosen(boolean on) { mDesktop.setFrontFitPanes(on); }
                @Override public void onSaveChosen() { ControlBar.this.onSaveChosen(); }
            }, () -> {
            mMenuOpen = false;
            if (mFull.mode() == FullScreenBar.Mode.RAISED) scheduleIdle();
        });
    }

    /** The reel's stations as last placed. */
    @NonNull private final ReelStations mStations = new ReelStations();

    /** Whether the places the reel lists changed since this was last asked. */
    private boolean stationsMoved() {
        return mStations.moved(mDesktop.placeFirst(), mDesktop.placeLast(), mDesktop.displayLevel());
    }

    // ---- a held button's hint, and what a press did ------------------------------------------------

    @Nullable private DockHintCard mHintCard;

    /** Button hints: holding one of the launcher's own buttons says what it does. */
    public void setHints(boolean on) {
        mFeed.hints.set(on);
        if (!on && mHintCard != null) mHintCard.dismiss();
    }

    /** Button names: a small name under each of the Dock's icon buttons. */
    public void setNames(boolean on) {
        mFeed.names.set(on);
    }

    @Override
    public boolean onHint(@NonNull ControlBarView from, @NonNull com.termux.app.controlbar.dock.DockButton button,
                          @NonNull android.graphics.Rect cell) {
        return showHint(from, button, cell, null);
    }

    @Override
    public boolean onHintAsked(@NonNull ControlBarView from, @NonNull com.termux.app.controlbar.dock.DockButton button,
                               @NonNull android.graphics.Rect cell, @NonNull Runnable gone) {
        if (!showHint(from, button, cell, gone)) return false;
        // As once a finger has lifted: a bar raised in full screen stays under the card.
        scheduleIdle();
        return true;
    }

    private boolean showHint(@NonNull ControlBarView from, @NonNull com.termux.app.controlbar.dock.DockButton button,
                             @NonNull android.graphics.Rect cell, @Nullable Runnable gone) {
        if (mHintCard == null) mHintCard = new DockHintCard(mView);
        int[] at = new int[2];
        from.getLocationOnScreen(at);
        cell.offset(at[0], at[1]);
        com.termux.app.controlbar.dock.DockAct up = button.up();
        DockHintText words = DockHintText.of(from.getContext(), button, from.nameOf(button.tap()),
            up == null ? null : from.nameOf(up),
            DockPreview.of(button.tap(), modes(), mDesktop::splitOutcome, mDesktop::paneOutcome, joinsBeside()));
        if (!mHintCard.show(words, cell, isRail(from), gone)) return false;
        if (mWatch != null) mWatch.onButtonHint();
        return true;
    }

    // ---- a button moved along the live Dock ------------------------------------------------------

    /** Who stores a move made on the Dock itself and offers its Undo. */
    public interface ItemMoves {
        /** A button was moved: {@code after} replaces {@code before}. False when it could not be stored. */
        boolean moved(@NonNull DockLayouts before, @NonNull DockLayouts after);

        /** The drop was refused, in the Dock's words. */
        void refused(@NonNull com.termux.app.controlbar.dock.edit.DockEdit.Result why);
    }

    @Nullable private ItemMoves mItemMoves;
    @Nullable private DockItemMove mItemMove;
    @Nullable private DockEditorStage.Item mMovedItem;
    /** The layout in front and its rows when the button was lifted. */
    @Nullable private DockLayoutKind mMoveKind;
    @Nullable private DockButtonRows mMoveRows;

    /** Lets a held button be slid along the Dock; null: it stays where Edit Dock put it. */
    public void setItemMoves(@Nullable ItemMoves moves) {
        mItemMoves = moves;
    }

    @Override
    public boolean onItemLift(@NonNull ControlBarView from, @NonNull DockEditorStage.Geometry geometry,
                              @NonNull DockEditorStage.Item item, float x, float y) {
        DockLayouts layouts = mDockLayouts;
        DockLayout shown = dockLayout(mDockKind);
        if (from != mView || mItemMoves == null || mStageKind != null || layouts == null || shown == null) return false;
        DockLayout drawn = drawn(shown);
        mItemMove = DockItemMove.lift(layouts, mDockKind, shown.atRest(), drawn.atRest(), geometry, item, x);
        mMovedItem = item;
        mMoveKind = mDockKind;
        mMoveRows = DockButtonRows.of(drawn.atRest(), ControlBarPlacement.Place.of(mDockKind.onHome())).withField(fieldDp(mDockKind, false), fieldDp(mDockKind, true));
        return mItemMove != null;
    }

    @Override
    public void onItemCarry(float x, float y) {
        if (mItemMove != null && mItemMove.to(x, y)) showItemMove(mItemMove);
    }

    /** The Dock parted for the carried button; as it stands, with a hole, where it would change its rows. */
    private void showItemMove(@NonNull DockItemMove move) {
        DockButtonRows stored = mMoveRows;
        if (stored == null) return;
        DockButtonRows rows = DockButtonRows.within(stored, drawn(move.shown()).atRest(),
            ControlBarPlacement.Place.of(mMoveKind.onHome()));
        mView.setCarriedRows(rows != null ? rows : stored);
        mView.setItemHole(rows != null || mMovedItem == null ? null : mMovedItem.bounds);
    }

    @Override
    public void onItemDrop(boolean canceled) {
        DockItemMove move = mItemMove;
        DockEditorStage.Item item = mMovedItem;
        DockLayoutKind kind = mMoveKind;
        mItemMove = null;
        mMovedItem = null;
        mMoveRows = null;
        if (move == null) return;
        com.termux.app.controlbar.dock.edit.DockEdit.Result result = canceled ? null : move.result();
        com.termux.app.controlbar.dock.DockItem carried = item == null || kind != mDockKind ? null
            : com.termux.app.controlbar.dock.edit.DockEdit.itemAt(move.before().of(kind), move.spot());
        if (carried != null) mView.landFrom(carried, mView.itemBox());
        boolean moves = result != null && result.isOk() && !result.layouts().equals(move.before());
        // Its new place is shown at once; the store's own word on it follows.
        if (moves) mDockLayouts = result.layouts();
        mLandsItem = true;
        try {
            syncButtonRows();
        } finally {
            mLandsItem = false;
        }
        if (mItemMoves == null) return;
        if (moves) {
            if (!mItemMoves.moved(move.before(), result.layouts())) setDockLayouts(move.before());
        } else if (result != null && !result.isOk()) mItemMoves.refused(result);
    }

    /** The next rows are a drop's: the button slides in from the finger, the rest to their places. */
    private boolean mLandsItem;

    /** The hint on screen, or null. */
    @androidx.annotation.VisibleForTesting
    @Nullable
    DockHintText hintForTest() {
        return mHintCard == null ? null : mHintCard.hint();
    }

    @Override
    public boolean onHintMove(float rawX, float rawY) {
        return mHintCard != null && mHintCard.move(rawX, rawY);
    }

    @Override
    public void onHintLift() {
        if (mHintCard != null) mHintCard.lift();
        // A bar raised in full screen stays under its card; the idle drop takes it once that is gone.
        if (mHintCard != null && mHintCard.isShowing()) scheduleIdle();
        else used();
    }

    @Override
    public void onHintGone() {
        if (mHintCard != null) mHintCard.dismiss();
    }

    @Override
    public void onHintLeft() {
        if (mHintCard != null) mHintCard.leave();
    }

    @Override
    public void onDockLock(@NonNull ControlBarView from, @NonNull DockAct modifier) {
        if (mModifiers == null || !keysHaveTarget()) return;
        com.termux.shared.termux.extrakeys.SpecialButton button =
            com.termux.shared.termux.extrakeys.SpecialButton.valueOf(DockKeys.name(modifier.value()));
        if (button == null) return;
        mModifiers.lock(button);
        com.termux.app.notice.AppNotice.readout(from.getContext(), from.getContext().getString(
            com.termux.R.string.dock_hint_locked, from.nameOf(modifier)));
    }

    private boolean isRail(@NonNull ControlBarView from) {
        return from == mView && mView.form().isRail();
    }

    /** The Workspace menu's Save Workspace was chosen (#431). */
    void onSaveChosen() {
        mDesktop.saveFront();
    }
}
