package com.termux.app.tiling;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * The tiling desktop's stack (spec "Windows and places", "Moving around"; ADR 0037): Home's pages,
 * then Workspaces 1…n, each window owned by one of them, and where focus is.
 *
 * <p>The rules it keeps: exactly one empty Workspace waits at the end, so an empty Workspace
 * anywhere else goes at once and the ones below it take its number; a closed window hands focus
 * to the next window in its group, else the group to its right, else to its left; a Workspace
 * that goes while in front leaves the one that takes its number in front. A Home page holds only
 * Floats. Geometry is the layout policies': they report each window's area for the main icon and
 * keep their own state in {@link TilingWorkspace#layoutState()}.
 *
 * <p>Pure: no Android views. Not thread-safe; the UI thread owns it.
 */
public final class TilingStack {

    /** {@link #focusedWindowId()} when nothing is focused. */
    public static final long NO_WINDOW = -1;
    /** A Home page's id before the launcher has named it ({@link #setHomePages}). */
    public static final int NO_PAGE_ID = -1;

    /** Thrown by {@link #fromJson} for a saved form it cannot read; the caller starts fresh. */
    public static final class SavedFormException extends Exception {
        SavedFormException(String message, Throwable cause) {
            super(message, cause);
        }
    }

    private static final int VERSION = 1;

    /** The most Home pages a saved form may name. */
    public static final int MAX_HOME_PAGES = 64;
    /** The most Workspaces a saved form may hold. */
    public static final int MAX_WORKSPACES = 256;
    /** A stacked column holds one window over another, never more. */
    public static final int MAX_STACKED = 2;

    private final List<TilingWorkspace> workspaces = new ArrayList<>();
    private final List<List<TilingWindow>> homeFloats = new ArrayList<>();
    private final List<TilingWindow> homeFocus = new ArrayList<>();
    /** Each Home page's own id (v1's page id), or {@link #NO_PAGE_ID} until one is known. */
    private final List<Integer> homePageIds = new ArrayList<>();
    private int homePage;
    /** The Workspace in front by index, or -1 for Home. */
    private int current = -1;
    /**
     * The Workspaces the user left, the one left last first, by identity: numbers shift when a
     * Workspace goes. Closing the front Workspace's last window lands on the first that still holds
     * windows ({@link #normalize}).
     */
    private final List<TilingWorkspace> visited = new ArrayList<>();
    private static final int MAX_VISITED = 32;
    private long nextId = 1;

    private TilingStack(int homePageCount) {
        for (int i = 0; i < Math.max(0, homePageCount); i++) {
            homeFloats.add(new ArrayList<>());
            homeFocus.add(null);
            homePageIds.add(NO_PAGE_ID);
        }
        if (homePageCount <= 0) current = 0;
        normalize();
    }

    /** Home's pages and only the waiting Workspace. With no Home pages the stack starts at 1. */
    @NonNull
    public static TilingStack empty(int homePageCount) {
        return new TilingStack(homePageCount);
    }

    /**
     * What a fresh install and an upgrade from v1 open on: Home, then Workspace 1 holding one
     * terminal in {@code shellDirectory}; Home is in front when there is one.
     */
    @NonNull
    public static TilingStack firstStart(int homePageCount, @Nullable String shellDirectory) {
        TilingStack stack = new TilingStack(homePageCount);
        stack.openIn(Place.workspace(1), WindowSpec.shell(shellDirectory), false);
        return stack;
    }

    // ---- reading ---------------------------------------------------------------------------------

    public int homePageCount() {
        return homeFloats.size();
    }

    /** Each Home page's id in order, {@link #NO_PAGE_ID} for one not named yet. */
    @NonNull
    public List<Integer> homePageIds() {
        return Collections.unmodifiableList(new ArrayList<>(homePageIds));
    }

    /** Every Workspace, the waiting one included. */
    public int workspaceCount() {
        return workspaces.size();
    }

    /** How many Workspaces {@link #moveWorkspace} can move or take as a destination: all but the waiting one. */
    public int movableWorkspaceCount() {
        return Math.max(0, workspaces.size() - 1);
    }

    /** The number of the Workspace whose {@link TilingWorkspace#uid()} is {@code uid}; 0 when it is gone. */
    public int numberOfUid(long uid) {
        for (int i = 0; i < workspaces.size(); i++) {
            if (workspaces.get(i).uid == uid) return i + 1;
        }
        return 0;
    }

    /**
     * How many Workspaces the user can move between, the Display place counted among them: those
     * holding windows. The empty one waiting at the end is not among them (a window opened into it
     * makes it one) unless none holds windows: then it is Workspace 1, empty, with the add button.
     */
    public int reachableCount() {
        int beforeWaiting = workspaces.size() - 1;
        for (int i = 0; i < beforeWaiting; i++) if (!workspaces.get(i).isEmpty()) return beforeWaiting;
        return beforeWaiting + 1;
    }

    // ---- the Display place (ADR 0055) ------------------------------------------------------------

    /** The Display place's number (its level), or 0 when there is none: none until the user adds it. */
    public int displayPlaceNumber() {
        for (int i = 0; i < workspaces.size(); i++) if (workspaces.get(i).display) return i + 1;
        return 0;
    }

    /** Whether {@code number} is the Display place. */
    public boolean isDisplayPlace(int number) {
        TilingWorkspace workspace = workspace(number);
        return workspace != null && workspace.display;
    }

    /**
     * The number Workspace {@code number} is shown with: the Display place takes none, so the
     * Workspaces after it keep theirs. 0 for the Display place itself.
     */
    public int shownNumber(int number) {
        int display = displayPlaceNumber();
        if (display == 0 || number < display) return number;
        return number == display ? 0 : number - 1;
    }

    /** The number (level) of the Workspace shown as {@code shown}; the inverse of {@link #shownNumber}. 0 for none below 1. */
    public int numberShownAs(int shown) {
        if (shown < 1) return 0;
        int display = displayPlaceNumber();
        return display == 0 || shown < display ? shown : shown + 1;
    }

    /** The number of the Workspace shown as 1 (the first that is not the Display place): home's Workspace. */
    public int workspaceOneNumber() {
        return displayPlaceNumber() == 1 ? 2 : 1;
    }

    /**
     * Adds the Display place at {@code number}, the Workspaces from there on moving one down;
     * a number past the last Workspace puts it just before the waiting one. The place in front
     * stays. Its number, or 0 when there is one already.
     */
    public int addDisplayPlace(int number) {
        if (displayPlaceNumber() != 0) return 0;
        int at = Math.max(1, Math.min(number, workspaces.size()));
        TilingWorkspace front = current >= 0 && current < workspaces.size() ? workspaces.get(current) : null;
        TilingWorkspace place = new TilingWorkspace();
        place.display = true;
        workspaces.add(at - 1, place);
        if (front != null) current = workspaces.indexOf(front);
        normalize();
        return displayPlaceNumber();
    }

    /**
     * Takes the Display place away; nothing closes: the window it holds goes, as an ordinary
     * window, to the Workspace in front (with the place or Home in front, the one last in front;
     * else Workspace 1), and the view goes with it when the place was in front. False when there
     * is none.
     */
    public boolean removeDisplayPlace() {
        int number = displayPlaceNumber();
        if (number == 0) return false;
        TilingWorkspace place = workspaces.get(number - 1);
        boolean inFront = current == number - 1;
        // The Workspace in front, else (the place in front, or Home) the one last in front.
        TilingWorkspace home = current >= 0 && !inFront ? workspaces.get(current) : null;
        for (TilingWorkspace workspace : home != null ? Collections.<TilingWorkspace>emptyList() : visited) {
            if (workspace != place && workspaces.contains(workspace)) {
                home = workspace;
                break;
            }
        }
        place.display = false;
        if (!place.isEmpty()) {
            if (home == null) home = workspaces.get(number == 1 ? 1 : 0);
            for (TilingWindow window : new ArrayList<>(place.windows())) {
                removeFrom(place, window);
                window.fullScreen = false;
                attachTo(home, window, window.floating, LAST);
            }
        }
        if (inFront && home != null) current = workspaces.indexOf(home);
        normalize();
        return true;
    }

    /** The Display place's window (it holds one at most), or null when it is empty or there is none. */
    @Nullable
    public TilingWindow displayPlaceWindow() {
        TilingWorkspace place = workspace(displayPlaceNumber());
        if (place == null) return null;
        for (TilingWindow window : place.windows()) return window;
        return null;
    }

    /**
     * Opens {@code spec} as the Display place's one window, filling it, and goes there. Only into an
     * empty place: {@link #NO_WINDOW} when there is none or it holds a window already.
     */
    public long openInDisplayPlace(@NonNull WindowSpec spec) {
        int number = displayPlaceNumber();
        TilingWorkspace place = workspace(number);
        if (place == null || !place.isEmpty()) return NO_WINDOW;
        TilingWindow window = new TilingWindow(nextId++, spec.kind, spec.name, spec.workingDirectory,
            spec.appId);
        attachTo(place, window, false, LAST);
        setCurrent(number - 1);
        normalize();
        return window.id();
    }

    /**
     * Moves window {@code id} into the empty Display place, as its one window; the place in front
     * does not change. False when there is no empty place or no such window.
     */
    public boolean moveIntoDisplayPlace(long id) {
        TilingWorkspace place = workspace(displayPlaceNumber());
        TilingWindow window = window(id);
        if (place == null || window == null || !place.isEmpty()) return false;
        detach(window);
        window.minimised = false;
        window.maximised = false;
        window.fullScreen = false;
        attachTo(place, window, false, LAST);
        normalize();
        return true;
    }

    /**
     * The last Workspace that holds a window (its number), or 0 when none does: how far the
     * wallpaper may drift down the stack. An empty stack has nowhere to drift to.
     */
    public int lastOccupiedWorkspace() {
        for (int i = workspaces.size() - 1; i >= 0; i--) {
            if (!workspaces.get(i).isEmpty()) return i + 1;
        }
        return 0;
    }

    /** Home's pages, then the Workspaces, top to bottom. */
    @NonNull
    public List<Place> places() {
        List<Place> places = new ArrayList<>();
        for (int i = 0; i < homeFloats.size(); i++) places.add(Place.home(i));
        for (int i = 0; i < workspaces.size(); i++) places.add(Place.workspace(i + 1));
        return places;
    }

    /** The place in front. */
    @NonNull
    public Place current() {
        return current < 0 ? Place.home(homePage) : Place.workspace(current + 1);
    }

    /** The Home page in front, or the one last in front while a Workspace is; 0 without Home. */
    public int homePage() {
        return homePage;
    }

    /** Workspace {@code number}, or null when there is none. */
    @Nullable
    public TilingWorkspace workspace(int number) {
        return number >= 1 && number <= workspaces.size() ? workspaces.get(number - 1) : null;
    }

    /** The Floats on Home page {@code page}; empty for a page that does not exist. */
    @NonNull
    public List<TilingWindow> homeFloats(int page) {
        if (page < 0 || page >= homeFloats.size()) return Collections.emptyList();
        return Collections.unmodifiableList(homeFloats.get(page));
    }

    /** Every pinned Float: Home page by Home page, then Workspace by Workspace. */
    @NonNull
    public List<TilingWindow> pinnedFloats() {
        List<TilingWindow> pinned = new ArrayList<>();
        for (List<TilingWindow> page : homeFloats)
            for (TilingWindow window : page) if (window.pinned) pinned.add(window);
        for (TilingWorkspace workspace : workspaces)
            for (TilingWindow window : workspace.floats) if (window.pinned) pinned.add(window);
        return pinned;
    }

    @Nullable
    /** The highest window id handed out so far (ids only grow); 0 before any. */
    public long newestWindowId() {
        return nextId - 1;
    }

    public TilingWindow window(long id) {
        for (TilingWorkspace workspace : workspaces)
            for (TilingWindow window : workspace.windows()) if (window.id() == id) return window;
        for (List<TilingWindow> page : homeFloats)
            for (TilingWindow window : page) if (window.id() == id) return window;
        return null;
    }

    /** The place that owns window {@code id}, or null when there is no such window. */
    @Nullable
    public Place placeOf(long id) {
        for (int i = 0; i < workspaces.size(); i++)
            for (TilingWindow window : workspaces.get(i).windows())
                if (window.id() == id) return Place.workspace(i + 1);
        for (int i = 0; i < homeFloats.size(); i++)
            for (TilingWindow window : homeFloats.get(i))
                if (window.id() == id) return Place.home(i);
        return null;
    }

    /** The focused window of the place in front, or {@link #NO_WINDOW}. */
    public long focusedWindowId() {
        TilingWindow focused = current < 0 ? homeFocus.get(homePage) : workspaces.get(current).focused;
        return focused == null ? NO_WINDOW : focused.id();
    }

    /**
     * The kind of the window in front (the focused window of the place in front), or null when
     * that place has none. The control bar reads it to show a kind's own tools.
     */
    @Nullable
    public WindowKind frontKind() {
        long id = focusedWindowId();
        TilingWindow window = id == NO_WINDOW ? null : window(id);
        return window == null ? null : window.kind();
    }

    /** The first window of {@code kind}, Workspace by Workspace, then Home's Floats; or null. */
    @Nullable
    public TilingWindow firstOfKind(@NonNull WindowKind kind) {
        for (TilingWorkspace workspace : workspaces)
            for (TilingWindow window : workspace.windows()) if (window.kind() == kind) return window;
        for (List<TilingWindow> page : homeFloats)
            for (TilingWindow window : page) if (window.kind() == kind) return window;
        return null;
    }

    /**
     * The display window Go to Display brings in front when there is no Display place: an X11
     * Display or a Linux app window, the one in the place visited last (the one in front first,
     * its focused window first), else Home's Floats; {@link #NO_WINDOW} when no display is open.
     */
    public long lastDisplayWindow() {
        if (current < 0 && homePage >= 0 && homePage < homeFloats.size()) {
            TilingWindow focused = homeFocus.get(homePage);
            if (focused != null && showsDisplay(focused)) return focused.id();
            for (TilingWindow window : homeFloats.get(homePage)) if (showsDisplay(window)) return window.id();
        }
        List<TilingWorkspace> order = new ArrayList<>();
        if (current >= 0 && current < workspaces.size()) order.add(workspaces.get(current));
        for (TilingWorkspace workspace : visited) {
            if (!order.contains(workspace) && workspaces.contains(workspace)) order.add(workspace);
        }
        for (TilingWorkspace workspace : workspaces) if (!order.contains(workspace)) order.add(workspace);
        for (TilingWorkspace workspace : order) {
            if (workspace.focused != null && showsDisplay(workspace.focused)) return workspace.focused.id();
            for (TilingWindow window : workspace.windows()) if (showsDisplay(window)) return window.id();
        }
        for (List<TilingWindow> page : homeFloats)
            for (TilingWindow window : page) if (showsDisplay(window)) return window.id();
        return NO_WINDOW;
    }

    private static boolean showsDisplay(@NonNull TilingWindow window) {
        return window.kind() == WindowKind.DISPLAY || window.kind() == WindowKind.LINUX_APP;
    }

    // ---- opening, closing, moving ----------------------------------------------------------------

    /**
     * Opens a window in the Workspace in front, after its focused window, and focuses it. From
     * Home it opens in the waiting Workspace and goes there.
     */
    public long open(@NonNull WindowSpec spec) {
        if (current < 0) current = workspaces.size() - 1;
        // The Display place holds its one window: another opened there starts a Workspace.
        else if (workspaces.get(current).display) setCurrent(workspaces.size() - 1);
        return openIn(current(), spec, false);
    }

    /**
     * Opens a window in the empty Workspace waiting at the end, which becomes a Workspace, and
     * goes there; from Home or from any Workspace alike (the Switcher's New Workspace).
     */
    public long openInNewWorkspace(@NonNull WindowSpec spec) {
        setCurrent(workspaces.size() - 1);
        return openIn(current(), spec, false);
    }

    /**
     * Opens a window in {@code place} without going there; it becomes that place's focused
     * window. On a Workspace it tiles after the focused window unless {@code asFloat}; on a Home
     * page it is always a Float. A Workspace past the end means the waiting one.
     */
    public long openIn(@NonNull Place place, @NonNull WindowSpec spec, boolean asFloat) {
        TilingWindow window = new TilingWindow(nextId++, spec.kind, spec.name, spec.workingDirectory,
            spec.appId);
        attach(window, place, asFloat, AFTER_FOCUSED);
        normalize();
        return window.id();
    }

    /** Closes window {@code id}; focus falls to its neighbour. False when there is none. */
    public boolean close(long id) {
        return close(id, NO_WINDOW);
    }

    /**
     * Closes window {@code id}. When it had its Workspace's focus and {@code landOn} is another
     * window of that Workspace, focus goes there instead of to the neighbour: the window the bays
     * name when a bay's last window goes ({@code Bays.landingAfterClose}).
     */
    public boolean close(long id, long landOn) {
        TilingWindow window = window(id);
        if (window == null) return false;
        Place at = placeOf(id);
        TilingWindow land = landOn == NO_WINDOW || landOn == id ? null : window(landOn);
        TilingWorkspace workspace = at == null || at.isHome() ? null : workspaces.get(at.workspaceNumber() - 1);
        boolean hadFocus = workspace != null && workspace.focused == window;
        detach(window);
        if (hadFocus && land != null && !land.minimised && workspace.windows().contains(land)) {
            focusIn(workspace, land);
        }
        normalize();
        return true;
    }

    /**
     * Moves window {@code id} to {@code place}: a tile goes last in a Workspace, a Float stays a
     * Float, and on a Home page it becomes one. The place in front does not change.
     */
    public boolean moveWindow(long id, @NonNull Place place) {
        TilingWindow window = window(id);
        if (window == null || (!place.isHome() && isDisplayPlace(place.workspaceNumber()))) return false;
        TilingWorkspace target = place.isHome() ? null : workspaceOrWaiting(place.workspaceNumber());
        if (target != null && target.windows().contains(window)) return false;
        detach(window);
        window.minimised = false;
        if (target != null) attachTo(target, window, window.floating, LAST);
        else attach(window, place, true, LAST);
        normalize();
        return true;
    }

    /** Makes window {@code id} a Float of its place, or tiles it last again. */
    public boolean setFloat(long id, boolean floating) {
        TilingWindow window = window(id);
        Place place = placeOf(id);
        if (window == null || place == null || place.isHome() || window.floating == floating)
            return false;
        TilingWorkspace workspace = workspaces.get(place.workspaceNumber() - 1);
        // The Display place's window fills it: it does not float.
        if (workspace.display) return false;
        TilingWindow focused = workspace.focused;
        removeFrom(workspace, window);
        window.minimised = false;
        window.maximised = false;
        attachTo(workspace, window, floating, LAST);
        if (focused != null && focused != window) focusIn(workspace, focused);
        return true;
    }

    /**
     * Ends every window's full screen: a fresh start of the launcher (a home screen comes back with
     * its bar, round 4). True when one was full screen.
     */
    public boolean leaveAllFullScreen() {
        boolean any = false;
        for (TilingWorkspace workspace : workspaces) {
            for (TilingWindow window : workspace.windows()) {
                any |= window.fullScreen;
                window.fullScreen = false;
            }
        }
        return any;
    }

    /**
     * Makes window {@code id} full screen on its Workspace (focusing it, and ending any other's), or
     * ends it (#426). False on Home, for an unknown window or when nothing changed.
     */
    public boolean setFullScreen(long id, boolean fullScreen) {
        TilingWindow window = window(id);
        Place place = placeOf(id);
        if (window == null || place == null || place.isHome() || window.fullScreen == fullScreen)
            return false;
        TilingWorkspace workspace = workspaces.get(place.workspaceNumber() - 1);
        if (fullScreen) {
            for (TilingWindow other : workspace.windows()) other.fullScreen = false;
            focusIn(workspace, window);
        }
        window.fullScreen = fullScreen;
        return true;
    }

    /**
     * Window {@code id} stands as a tile of its own at slot {@code index} of its Workspace's tile
     * order, counted once it has left its own (an index past the end is the last slot); the other
     * tiles keep their order and focus stays where it was. A window sharing a tile (stacked or a
     * tab) leaves it. False for a Float, a Home page's window, or when nothing changes.
     */
    public boolean moveWithin(long id, int index) {
        TilingWindow window = window(id);
        Place place = placeOf(id);
        if (window == null || place == null || place.isHome() || window.floating) return false;
        TilingWorkspace workspace = workspaces.get(place.workspaceNumber() - 1);
        int g = groupIndexOf(workspace, window);
        TileGroup group = workspace.groups.get(g);
        boolean alone = group.windows.size() == 1;
        int slots = alone ? workspace.groups.size() - 1 : workspace.groups.size();
        int at = Math.max(0, Math.min(index, slots));
        if (alone && at == g) return false;
        TilingWindow focused = workspace.focused;
        if (alone) {
            workspace.groups.remove(g);
            workspace.groups.add(at, group);
        } else {
            int was = group.windows.indexOf(window);
            group.windows.remove(was);
            if (group.active > was || group.active >= group.windows.size()) group.active--;
            group.active = Math.max(0, group.active);
            if (group.windows.size() == 1) group.mode = TileGroup.Mode.STACK;
            workspace.groups.add(at, new TileGroup(window));
        }
        if (focused != null) focusIn(workspace, focused);
        return true;
    }

    /**
     * The window of Workspace {@code number} that is full screen: the flagged window, while it holds
     * focus; null when none is or the Workspace does not exist.
     */
    @Nullable
    public TilingWindow fullScreenWindow(int number) {
        if (number < 1 || number > workspaces.size()) return null;
        TilingWorkspace workspace = workspaces.get(number - 1);
        TilingWindow focused = workspace.focused;
        return focused != null && focused.fullScreen ? focused : null;
    }

    /**
     * Minimises window {@code id} or shows it again (#425). A minimised window keeps its place,
     * as a tile of its own (it leaves a stacked column first), a Float, or with its whole tab group:
     * a group minimises and comes back as one, its tabs, their order and the shown one kept. No
     * layout shows it and no sideways step lands on it; its Workspace's focus goes to the next
     * shown window, staying on it when there is none. Its maximise ends. False when nothing changes.
     */
    public boolean setMinimised(long id, boolean minimised) {
        TilingWindow window = window(id);
        Place place = placeOf(id);
        if (window == null || place == null || window.minimised == minimised) return false;
        // The Display place's window is the place: it is not put away.
        if (minimised && !place.isHome() && isDisplayPlace(place.workspaceNumber())) return false;
        if (!minimised) {
            window.minimised = false;
            TileGroup tabs = tabGroupOf(place, window);
            if (tabs != null) for (TilingWindow tab : tabs.windows) tab.minimised = false;
            return true;
        }
        if (place.isHome()) {
            window.minimised = true;
            window.maximised = false;
            return true;
        }
        TilingWorkspace workspace = workspaces.get(place.workspaceNumber() - 1);
        int g = groupIndexOf(workspace, window);
        TileGroup tabs = tabGroupOf(place, window);
        if (tabs == null && g >= 0 && workspace.groups.get(g).windows.size() > 1) moveWithin(id, g + 1);
        List<TilingWindow> before = units(workspace);
        int at = before.indexOf(tabs != null ? tabs.active() : window);
        List<TilingWindow> going = tabs != null ? tabs.windows : Collections.singletonList(window);
        for (TilingWindow each : going) {
            each.minimised = true;
            each.maximised = false;
            each.fullScreen = false;
        }
        if (going.contains(workspace.focused)) {
            List<TilingWindow> shown = units(workspace);
            if (!shown.isEmpty()) {
                // The next shown unit after it, else the one before.
                int next = at < 0 ? 0 : Math.min(at, shown.size() - 1);
                focusIn(workspace, shown.get(next));
            }
        }
        return true;
    }

    /**
     * Maximises tile {@code id} or puts it back (#425): while it is its Workspace's focused window
     * it fills the Workspace's room. A Float, a minimised window or a Home page's has no maximise.
     * False when nothing changes.
     */
    public boolean setMaximised(long id, boolean maximised) {
        TilingWindow window = window(id);
        Place place = placeOf(id);
        if (window == null || place == null || window.maximised == maximised) return false;
        if (maximised && (place.isHome() || window.floating || window.minimised)) return false;
        window.maximised = maximised;
        return true;
    }

    /** Pins or unpins a Float, on a Workspace or a Home page: a pinned Float shows on every Workspace. */
    public boolean setPinned(long id, boolean pinned) {
        TilingWindow window = window(id);
        if (window == null || !window.floating) return false;
        window.pinned = pinned;
        return true;
    }

    /**
     * Where window {@code id} stands as a Float, in dp in its room ({@link FloatGeometry}); kept
     * while it is a tile too. False when there is no such window.
     */
    public boolean setFloatBox(long id, @Nullable FloatGeometry.Box box) {
        TilingWindow window = window(id);
        if (window == null) return false;
        window.floatBox = box;
        return true;
    }

    /** Puts window {@code id} into {@code targetId}'s group as a tab, just after it. */
    public boolean joinTab(long id, long targetId) {
        return join(id, targetId, TileGroup.Mode.TABS, false);
    }

    /**
     * Window {@code id} joins {@code targetId}'s tile as a tab just before it ({@code before}) or
     * just after it: a tab dropped at a header's insertion marker, or moved one place by a screen
     * reader within its own group.
     */
    public boolean joinTab(long id, long targetId, boolean before) {
        return join(id, targetId, TileGroup.Mode.TABS, before);
    }

    /** Stacks window {@code id} into {@code targetId}'s column, just below it. */
    public boolean stack(long id, long targetId) {
        return join(id, targetId, TileGroup.Mode.STACK, false);
    }

    /** Stacks window {@code id} into {@code targetId}'s column just above it, as {@link #stack} below (#433). */
    public boolean stackAbove(long id, long targetId) {
        return join(id, targetId, TileGroup.Mode.STACK, true);
    }

    // ---- focus -----------------------------------------------------------------------------------

    /**
     * Puts window {@code id}'s tile group {@code step} places along its Workspace's row (-1 left,
     * 1 right), swapping with the group there. False for a Float, a window on Home, or the end.
     */
    public boolean reorder(long id, int step) {
        Place place = placeOf(id);
        TilingWindow window = window(id);
        if (window == null || place == null || place.isHome() || window.floating
            || (step != -1 && step != 1)) return false;
        TilingWorkspace workspace = workspaces.get(place.workspaceNumber() - 1);
        int at = groupIndexOf(workspace, window);
        int to = at + step;
        if (at < 0 || to < 0 || to >= workspace.groups.size()) return false;
        Collections.swap(workspace.groups, at, to);
        return true;
    }

    /**
     * Leader+Shift+left or right (round 3, decision 7): window {@code id} stacked in a column with
     * another joins the column on that side when that column has room for it (under its window
     * going left, over it going right), else leaves its own as a column of its own on that side
     * ({@link #moveWithin}); any other tile (alone, or a tab group as one) swaps with the tile
     * beside it ({@link #reorder}). False for a Float, a window on Home, or a swap past the end.
     */
    public boolean moveSideways(long id, int step) {
        Place place = placeOf(id);
        TilingWindow window = window(id);
        if (window == null || place == null || place.isHome() || window.floating
            || (step != -1 && step != 1)) return false;
        TilingWorkspace workspace = workspaces.get(place.workspaceNumber() - 1);
        int at = groupIndexOf(workspace, window);
        if (at < 0) return false;
        TileGroup group = workspace.groups.get(at);
        if (group.mode == TileGroup.Mode.STACK && group.windows.size() > 1) {
            int to = at + step;
            TileGroup beside = to >= 0 && to < workspace.groups.size() ? workspace.groups.get(to) : null;
            if (beside != null && beside.mode == TileGroup.Mode.STACK
                && beside.windows.size() < MAX_STACKED && !beside.active().minimised) {
                return step < 0 ? stack(id, beside.windows.get(beside.windows.size() - 1).id())
                    : stackAbove(id, beside.windows.get(0).id());
            }
            return moveWithin(id, step < 0 ? at : at + 1);
        }
        return reorder(id, step);
    }

    /** Leader+Home and leader+End (K9): the first or last shown tile of the Workspace in front takes the focus. */
    public boolean focusEnd(boolean last) {
        if (current < 0) return false;
        TilingWorkspace workspace = workspaces.get(current);
        List<TilingWindow> units = new ArrayList<>();
        for (TileGroup group : workspace.groups) if (!group.active().minimised) units.add(group.active());
        if (units.isEmpty()) return false;
        TilingWindow target = units.get(last ? units.size() - 1 : 0);
        if (workspace.focused == target) return false;
        focusIn(workspace, target);
        return true;
    }

    /**
     * Puts window {@code id} in the tab group of its neighbour in the row: the group before it,
     * else the one after. A column of stacked windows is not turned into tabs, so it is passed
     * over. False for a Float, a window on Home, or a Workspace with no group to join.
     */
    public boolean tabWithNeighbour(long id) {
        Place place = placeOf(id);
        TilingWindow window = window(id);
        if (window == null || place == null || place.isHome() || window.floating) return false;
        TilingWorkspace workspace = workspaces.get(place.workspaceNumber() - 1);
        int at = groupIndexOf(workspace, window);
        if (at < 0) return false;
        int next = tabbable(workspace, at - 1) ? at - 1 : tabbable(workspace, at + 1) ? at + 1 : -1;
        if (next < 0) return false;
        return joinTab(id, workspace.groups.get(next).active().id());
    }

    private static boolean tabbable(@NonNull TilingWorkspace workspace, int index) {
        if (index < 0 || index >= workspace.groups.size()) return false;
        TileGroup group = workspace.groups.get(index);
        return group.windows.size() < 2 || group.mode == TileGroup.Mode.TABS;
    }

    /**
     * The tab group key: a window in a tab group leaves it as a tile of its own just after, any
     * other joins its neighbour's tabs ({@link #tabWithNeighbour}). False when nothing changes.
     */
    public boolean toggleTab(long id) {
        Place place = placeOf(id);
        TilingWindow window = window(id);
        if (window == null || place == null || place.isHome() || window.floating) return false;
        TilingWorkspace workspace = workspaces.get(place.workspaceNumber() - 1);
        int at = groupIndexOf(workspace, window);
        if (at >= 0 && workspace.groups.get(at).windows.size() > 1
            && workspace.groups.get(at).mode == TileGroup.Mode.TABS) return moveWithin(id, at + 1);
        return tabWithNeighbour(id);
    }

    /** Goes to {@code place}, landing on the window it last had focused. */
    public boolean goTo(@NonNull Place place) {
        if (place.isHome()) {
            if (place.homePage() >= homeFloats.size()) return false;
            homePage = place.homePage();
            setCurrent(-1);
            return true;
        }
        // The empty Workspace waiting at the end is not a place to go to; opening a window there starts it.
        if (place.workspaceNumber() > reachableCount()) return false;
        setCurrent(place.workspaceNumber() - 1);
        return true;
    }

    /** Focuses window {@code id} and goes to its place. */
    public boolean focusWindow(long id) {
        TilingWindow window = window(id);
        Place place = placeOf(id);
        if (window == null || place == null) return false;
        goTo(place);
        // A minimised window is shown again by going to it (a tap on its mark); a minimised tab
        // group comes back whole, with the tab it showed.
        TileGroup tabs = window.minimised ? tabGroupOf(place, window) : null;
        if (tabs != null) {
            for (TilingWindow tab : tabs.windows) tab.minimised = false;
            window = tabs.active();
        }
        window.minimised = false;
        if (place.isHome()) homeFocus.set(place.homePage(), window);
        else focusIn(workspaces.get(current), window);
        return true;
    }

    /** {@code window}'s tab group when it is one of two or more tabs on a Workspace; null otherwise. */
    @Nullable
    private TileGroup tabGroupOf(@NonNull Place place, @NonNull TilingWindow window) {
        if (place.isHome() || window.floating) return null;
        TilingWorkspace workspace = workspaces.get(place.workspaceNumber() - 1);
        int g = groupIndexOf(workspace, window);
        if (g < 0) return null;
        TileGroup group = workspace.groups.get(g);
        return group.mode == TileGroup.Mode.TABS && group.windows.size() > 1 ? group : null;
    }

    /**
     * The Home page in front keeps no focused Float (the user tapped beside them). True when one
     * had the focus; false on a Workspace.
     */
    public boolean clearHomeFocus() {
        if (current >= 0 || homePage >= homeFocus.size() || homeFocus.get(homePage) == null) return false;
        homeFocus.set(homePage, null);
        return true;
    }

    /** The home press: goes to Home, or to Workspace 1 when there is no Home. */
    public boolean home() {
        if (homeFloats.isEmpty()) {
            int one = workspaceOneNumber() - 1;
            if (current == one) return false;
            setCurrent(one);
            return true;
        }
        if (current < 0) return false;
        setCurrent(-1);
        return true;
    }

    /**
     * The Home button under Start in {@code startIn}: to what {@link HomePlacePolicy} names as
     * home, the Home page or Workspace 1. False when that is already in front.
     */
    public boolean homePress(@Nullable HomePlacePolicy.StartIn startIn) {
        Place target = HomePlacePolicy.homePress(startIn, !homeFloats.isEmpty(), homePage);
        if (!target.isHome()) target = Place.workspace(workspaceOneNumber());
        return !target.equals(current()) && goTo(target);
    }

    /** One step left: the window before in the Workspace, or the Home page before. */
    public boolean focusLeft() {
        return sideways(-1);
    }

    /** One step right: the window after in the Workspace, or the Home page after. */
    public boolean focusRight() {
        return sideways(1);
    }

    /** One step up: the window above in a stacked column, else the place above. */
    public boolean focusUp() {
        return vertical(-1);
    }

    /** One step down: the window below in a stacked column, else the place below. */
    public boolean focusDown() {
        return vertical(1);
    }

    // ---- ordering Workspaces ---------------------------------------------------------------------

    /**
     * Moves Workspace {@code from} to number {@code to}; those between shift one step toward the
     * gap. Only Workspaces holding windows move: the waiting one stays last and nothing goes after
     * it. Everything a Workspace owns (windows, name, saved id, layout, Auto tile, focus) travels
     * with it; its number follows its place. The place in front stays the same Workspace (or Home).
     * Undo is {@code moveWorkspace(to, from)}. False, with nothing changed, for a number out of
     * range, the waiting Workspace, or {@code from == to}.
     */
    public boolean moveWorkspace(int from, int to) {
        int movable = workspaces.size() - 1;
        if (from < 1 || to < 1 || from > movable || to > movable || from == to) return false;
        TilingWorkspace front = current >= 0 && current < workspaces.size() ? workspaces.get(current) : null;
        TilingWorkspace moved = workspaces.remove(from - 1);
        workspaces.add(to - 1, moved);
        for (int i = 0; i < workspaces.size(); i++) workspaces.get(i).number = i + 1;
        if (front != null) current = workspaces.indexOf(front);
        return true;
    }

    // ---- naming and what layouts report ----------------------------------------------------------

    /** Names Workspace {@code number}; a blank name clears it. The name stays as numbers change. */
    public boolean renameWorkspace(int number, @Nullable String name) {
        TilingWorkspace workspace = workspace(number);
        if (workspace == null || workspace.display) return false;
        String trimmed = name == null ? "" : name.trim();
        workspace.name = trimmed.isEmpty() ? null : trimmed;
        return true;
    }

    /**
     * Marks Workspace {@code number} as saved Workspace {@code id}'s (#431): the one it was saved as
     * or loaded from; null clears it. False when there is no such Workspace.
     */
    public boolean setSavedId(int number, @Nullable String id) {
        TilingWorkspace workspace = workspace(number);
        if (workspace == null || workspace.display) return false;
        workspace.savedId = id;
        return true;
    }

    /** Turns Workspace {@code number}'s Auto tile on or off ({@link TilingWorkspace#autoTile()}); false for no such Workspace. */
    public boolean setAutoTile(int number, boolean on) {
        TilingWorkspace workspace = workspace(number);
        if (workspace == null) return false;
        workspace.autoTile = on;
        return true;
    }

    /** Keeps the layout policy's own state for Workspace {@code number}; see {@link TilingWorkspace#layoutState()}. */
    public boolean setLayoutState(int number, @Nullable String state) {
        TilingWorkspace workspace = workspace(number);
        if (workspace == null) return false;
        workspace.layoutState = state;
        return true;
    }

    /** The area the layout gave window {@code id}; the biggest window is its Workspace's main one. */
    public boolean reportArea(long id, long area) {
        TilingWindow window = window(id);
        if (window == null) return false;
        window.area = Math.max(0, area);
        return true;
    }

    /** A shell's working directory as it changes; restored with it. */
    public boolean setWorkingDirectory(long id, @Nullable String directory) {
        TilingWindow window = window(id);
        if (window == null || window.kind() != WindowKind.SHELL) return false;
        window.workingDirectory = directory;
        return true;
    }

    /** Sets a Linux window's app id, learnt after it opened; false for another kind or no window. */
    public boolean setAppId(long id, @Nullable String appId) {
        TilingWindow window = window(id);
        if (window == null || window.kind() != WindowKind.LINUX_APP) return false;
        window.appId = appId;
        return true;
    }

    public boolean renameWindow(long id, @Nullable String name) {
        TilingWindow window = window(id);
        if (window == null) return false;
        window.name = name;
        return true;
    }

    /** Changes how many Home pages there are; Floats on a page that goes move to the last one left. */
    public void setHomePageCount(int count) {
        count = Math.max(0, count);
        while (homeFloats.size() < count) {
            homeFloats.add(new ArrayList<>());
            homeFocus.add(null);
            homePageIds.add(NO_PAGE_ID);
        }
        List<TilingWindow> orphans = new ArrayList<>();
        TilingWindow shownFocus = null;
        TilingWindow anyFocus = null;
        while (homeFloats.size() > count) {
            int page = homeFloats.size() - 1;
            orphans.addAll(0, homeFloats.remove(page));
            homePageIds.remove(page);
            TilingWindow focused = homeFocus.remove(page);
            if (focused != null) {
                if (anyFocus == null) anyFocus = focused;
                if (current < 0 && homePage == page) shownFocus = focused;
            }
        }
        for (TilingWindow window : orphans) {
            if (count > 0) homeFloats.get(count - 1).add(window);
            else attachTo(workspaces.get(workspaces.size() - 1), window, true, LAST);
        }
        if (count > 0) {
            // A focused Float that moves keeps focus: always when its page was in front, else
            // when the page it lands on had nothing focused.
            if (shownFocus != null) homeFocus.set(count - 1, shownFocus);
            else if (homeFocus.get(count - 1) == null && anyFocus != null) homeFocus.set(count - 1, anyFocus);
        }
        homePage = Math.min(homePage, Math.max(0, count - 1));
        if (count == 0 && current < 0) current = 0;
        normalize();
    }

    /**
     * Home's pages are now {@code ids}, in order (v1's page ids): each page keeps its Floats by
     * its id, wherever it now stands, and the page in front stays in front. A page with no id yet
     * (an older saved form) takes the id standing at its index. A new id is an empty page; the
     * Floats of a page that went move to the last page left, or to the waiting Workspace as
     * Floats when no page is left, as {@link #setHomePageCount} moves them.
     */
    public void setHomePages(@NonNull List<Integer> ids) {
        if (ids.isEmpty()) {
            setHomePageCount(0);
            return;
        }
        int oldCount = homeFloats.size();
        boolean[] used = new boolean[oldCount];
        int[] from = new int[ids.size()];
        for (int i = 0; i < ids.size(); i++) {
            from[i] = -1;
            int id = ids.get(i) == null ? NO_PAGE_ID : ids.get(i);
            for (int j = 0; j < oldCount && id != NO_PAGE_ID; j++) {
                if (!used[j] && homePageIds.get(j) == id) {
                    from[i] = j;
                    used[j] = true;
                    break;
                }
            }
        }
        for (int i = 0; i < ids.size(); i++) {
            if (from[i] < 0 && i < oldCount && !used[i] && homePageIds.get(i) == NO_PAGE_ID) {
                from[i] = i;
                used[i] = true;
            }
        }
        List<List<TilingWindow>> pages = new ArrayList<>();
        List<TilingWindow> focus = new ArrayList<>();
        int front = -1;
        for (int i = 0; i < ids.size(); i++) {
            pages.add(from[i] >= 0 ? homeFloats.get(from[i]) : new ArrayList<>());
            focus.add(from[i] >= 0 ? homeFocus.get(from[i]) : null);
            if (from[i] >= 0 && from[i] == homePage) front = i;
        }
        List<TilingWindow> orphans = new ArrayList<>();
        TilingWindow shownFocus = null;
        TilingWindow anyFocus = null;
        for (int j = 0; j < oldCount; j++) {
            if (used[j]) continue;
            orphans.addAll(homeFloats.get(j));
            TilingWindow focused = homeFocus.get(j);
            if (focused != null) {
                if (anyFocus == null) anyFocus = focused;
                if (current < 0 && homePage == j) shownFocus = focused;
            }
        }
        int last = ids.size() - 1;
        pages.get(last).addAll(orphans);
        if (shownFocus != null) focus.set(last, shownFocus);
        else if (focus.get(last) == null && anyFocus != null) focus.set(last, anyFocus);
        homeFloats.clear();
        homeFloats.addAll(pages);
        homeFocus.clear();
        homeFocus.addAll(focus);
        homePageIds.clear();
        for (Integer id : ids) homePageIds.add(id == null ? NO_PAGE_ID : id);
        homePage = front >= 0 ? front : Math.min(homePage, last);
    }

    // ---- saved form ------------------------------------------------------------------------------

    /** The saved form: everything that comes back after a launcher restart. */
    @NonNull
    public JSONObject toJson() {
        try {
            JSONObject json = new JSONObject();
            json.put("version", VERSION);
            json.put("nextId", nextId);
            json.put("homePages", homeFloats.size());
            JSONObject at = new JSONObject();
            if (current < 0) at.put("home", homePage);
            else at.put("workspace", current + 1);
            json.put("current", at);
            json.put("homePage", homePage);
            JSONArray workspaceArray = new JSONArray();
            for (TilingWorkspace workspace : workspaces) workspaceArray.put(workspaceJson(workspace));
            json.put("workspaces", workspaceArray);
            JSONArray pages = new JSONArray();
            for (int i = 0; i < homeFloats.size(); i++) {
                JSONObject page = new JSONObject();
                page.put("floats", windowsJson(homeFloats.get(i)));
                if (homePageIds.get(i) != NO_PAGE_ID) page.put("id", homePageIds.get(i).intValue());
                TilingWindow focused = homeFocus.get(i);
                if (focused != null) page.put("focused", focused.id());
                pages.put(page);
            }
            json.put("home", pages);
            return json;
        } catch (JSONException e) {
            throw new IllegalStateException(e);
        }
    }

    /**
     * Reads a saved form back. Windows it cannot read (an unknown kind, a repeated id) are left
     * out, and the stack's rules are applied again.
     */
    @NonNull
    public static TilingStack fromJson(@NonNull JSONObject json) throws SavedFormException {
        try {
            JSONArray workspaceArray = json.getJSONArray("workspaces");
            int homePages = json.optInt("homePages", 0);
            if (homePages < 0 || homePages > MAX_HOME_PAGES)
                throw new SavedFormException("Home pages out of range: " + homePages, null);
            if (workspaceArray.length() > MAX_WORKSPACES)
                throw new SavedFormException("Too many Workspaces: " + workspaceArray.length(), null);
            TilingStack stack = new TilingStack(homePages);
            stack.workspaces.clear();
            Set<Long> seen = new HashSet<>();
            long maxId = 0;
            for (int i = 0; i < workspaceArray.length(); i++) {
                JSONObject object = workspaceArray.optJSONObject(i);
                if (object == null) continue;
                stack.workspaces.add(readWorkspace(object, seen, savedId -> savedId));
            }
            JSONArray pages = json.optJSONArray("home");
            for (int i = 0; pages != null && i < pages.length() && i < stack.homeFloats.size(); i++) {
                JSONObject page = pages.optJSONObject(i);
                if (page == null) continue;
                stack.homeFloats.get(i).addAll(readWindows(page.optJSONArray("floats"), seen, true,
                    savedId -> savedId, new HashMap<>()));
                stack.homeFocus.set(i, findIn(stack.homeFloats.get(i), page.optLong("focused", NO_WINDOW)));
                stack.homePageIds.set(i, page.optInt("id", NO_PAGE_ID));
            }
            for (long id : seen) maxId = Math.max(maxId, id);
            stack.nextId = Math.max(json.optLong("nextId", 1), maxId + 1);
            JSONObject at = json.optJSONObject("current");
            int lastPage = Math.max(0, stack.homeFloats.size() - 1);
            stack.homePage = Math.max(0, Math.min(json.optInt("homePage", 0), lastPage));
            if (at != null && at.has("home") && !stack.homeFloats.isEmpty()) {
                stack.current = -1;
                stack.homePage = Math.max(0, Math.min(at.optInt("home", 0), lastPage));
            } else {
                int number = at == null ? 1 : at.optInt("workspace", 1);
                stack.current = Math.max(0, number - 1);
            }
            stack.normalize();
            // A save that left the empty Workspace at the end in front comes back on the last place reachable.
            if (stack.current >= stack.reachableCount()) stack.current = stack.reachableCount() - 1;
            return stack;
        } catch (SavedFormException e) {
            throw e;
        } catch (JSONException | RuntimeException e) {
            throw new SavedFormException("Not a saved tiling stack", e);
        }
    }

    /**
     * Workspace {@code number} in the saved form (#431): its name, layout and layout state, tile
     * groups, Floats and focus, its windows under their ids here. Null for no such Workspace and
     * for an empty one.
     */
    @Nullable
    public JSONObject workspaceToJson(int number) {
        TilingWorkspace workspace = workspace(number);
        if (workspace == null || workspace.isEmpty() || workspace.display) return null;
        try {
            return workspaceJson(workspace);
        } catch (JSONException e) {
            throw new IllegalStateException(e);
        }
    }

    /**
     * Adds a Workspace read from {@link #workspaceToJson}'s form as the last one before the
     * waiting Workspace, each window under a new id; the place in front stays. The layout state
     * is kept as given, naming the saved ids: the caller renumbers it. Returns each saved id to
     * its new one in the saved order, tiles before Floats; empty, with nothing added, when no
     * window could be read.
     */
    @NonNull
    public Map<Long, Long> addWorkspace(@NonNull JSONObject json) {
        Map<Long, Long> ids = new LinkedHashMap<>();
        TilingWorkspace workspace;
        try {
            workspace = readWorkspace(json, new HashSet<>(), savedId -> {
                long id = nextId++;
                ids.put(savedId, id);
                return id;
            });
        } catch (RuntimeException e) {
            ids.clear();
            return ids;
        }
        if (workspace.isEmpty()) return ids;
        // A copy of a Workspace is a Workspace of its own, whatever the saved form named.
        workspace.uid = TilingWorkspace.nextUid();
        workspace.display = false;
        int at = workspaces.size() - 1;
        workspaces.add(at, workspace);
        // The waiting Workspace in front is now the added one's place: the copy is in front.
        normalize();
        return ids;
    }

    // ---- the rules -------------------------------------------------------------------------------

    /**
     * Drops every empty Workspace and leaves one waiting at the end, renumbering the rest. When
     * the Workspace in front goes (or is the waiting one) the view lands by {@link #landingAfterFront}.
     */
    private void normalize() {
        TilingWorkspace front = current >= 0 && current < workspaces.size() ? workspaces.get(current) : null;
        int frontIndex = current;
        List<TilingWorkspace> old = new ArrayList<>(workspaces);
        TilingWorkspace last = workspaces.isEmpty() ? null : workspaces.get(workspaces.size() - 1);
        TilingWorkspace waiting = last != null && last.isEmpty() && !last.display ? last : new TilingWorkspace();
        List<TilingWorkspace> kept = new ArrayList<>();
        boolean displayKept = false;
        for (int i = 0; i < workspaces.size(); i++) {
            TilingWorkspace workspace = workspaces.get(i);
            // One Display place at most, kept while empty; a second is an ordinary Workspace.
            if (workspace.display && displayKept) workspace.display = false;
            if (workspace.display) {
                displayKept = true;
                kept.add(workspace);
                continue;
            }
            if (workspace.isEmpty()) continue;
            kept.add(workspace);
        }
        kept.add(waiting);
        workspaces.clear();
        workspaces.addAll(kept);
        for (int i = 0; i < workspaces.size(); i++) workspaces.get(i).number = i + 1;
        for (TilingWorkspace workspace : workspaces) {
            // At most the focused window is full screen.
            for (TilingWindow window : workspace.windows()) {
                if (window != workspace.focused) window.fullScreen = false;
            }
        }
        for (List<TilingWindow> page : homeFloats) for (TilingWindow window : page) window.fullScreen = false;
        visited.retainAll(workspaces);
        if (current >= 0 || homeFloats.isEmpty()) {
            int index = workspaces.indexOf(front);
            current = index >= 0 ? index : landingAfterFront(old, frontIndex);
        }
    }

    /**
     * Where the view lands when the Workspace in front is gone: the one visited last that still
     * holds windows, else the nearest above, else the nearest below; Workspace 1 when none does.
     * {@code old} is the stack as it stood, {@code frontIndex} the front's place in it.
     */
    private int landingAfterFront(@NonNull List<TilingWorkspace> old, int frontIndex) {
        for (TilingWorkspace workspace : visited) {
            int at = workspaces.indexOf(workspace);
            if (at >= 0 && !workspace.isEmpty()) return at;
        }
        for (int i = Math.min(frontIndex, old.size()) - 1; i >= 0; i--) {
            int at = workspaces.indexOf(old.get(i));
            if (at >= 0 && !old.get(i).isEmpty()) return at;
        }
        for (int i = Math.max(0, frontIndex + 1); i < old.size(); i++) {
            int at = workspaces.indexOf(old.get(i));
            if (at >= 0 && !old.get(i).isEmpty()) return at;
        }
        // No window anywhere: Workspace 1 with its add button, never the Display place.
        return workspaceOneNumber() - 1;
    }

    @NonNull
    private TilingWorkspace workspaceOrWaiting(int number) {
        TilingWorkspace workspace = workspace(number);
        // Only openInDisplayPlace puts a window in the Display place: others go to the waiting Workspace.
        return workspace != null && !workspace.display ? workspace : workspaces.get(workspaces.size() - 1);
    }

    /** Where {@link #attachTo} puts a tile: last, or just after the focused window's tile. */
    private static final int LAST = 0;
    private static final int AFTER_FOCUSED = 1;

    private void attach(@NonNull TilingWindow window, @NonNull Place place, boolean asFloat,
                        int where) {
        if (place.isHome() && place.homePage() < homeFloats.size()) {
            window.floating = true;
            window.pinned = false;
            homeFloats.get(place.homePage()).add(window);
            homeFocus.set(place.homePage(), window);
            return;
        }
        int number = place.isHome() ? workspaces.size() : place.workspaceNumber();
        attachTo(workspaceOrWaiting(number), window, asFloat, where);
    }

    /** Adds a window to {@code workspace} and makes it that Workspace's focused window. */
    private void attachTo(@NonNull TilingWorkspace workspace, @NonNull TilingWindow window,
                          boolean asFloat, int where) {
        window.floating = asFloat;
        if (!asFloat) window.pinned = false;
        if (asFloat) {
            workspace.floats.add(window);
        } else {
            int at = workspace.groups.size();
            if (where != LAST && workspace.focused != null && !workspace.focused.floating) {
                int focusedGroup = groupIndexOf(workspace, workspace.focused);
                if (focusedGroup >= 0) at = focusedGroup + 1;
            }
            workspace.groups.add(at, new TileGroup(window));
        }
        focusIn(workspace, window);
    }

    /** Takes a window out of wherever it is, handing its place's focus to a neighbour. */
    private void detach(@NonNull TilingWindow window) {
        for (int i = 0; i < homeFloats.size(); i++) {
            List<TilingWindow> page = homeFloats.get(i);
            int index = page.indexOf(window);
            if (index < 0) continue;
            page.remove(index);
            if (homeFocus.get(i) == window)
                homeFocus.set(i, page.isEmpty() ? null : page.get(Math.min(index, page.size() - 1)));
            return;
        }
        for (TilingWorkspace workspace : workspaces) {
            if (workspace.windows().contains(window)) {
                removeFrom(workspace, window);
                return;
            }
        }
    }

    /** Removes a window from a Workspace; if it had focus, focus goes to its neighbour. */
    private void removeFrom(@NonNull TilingWorkspace workspace, @NonNull TilingWindow window) {
        boolean hadFocus = workspace.focused == window;
        int unit = unitIndexOf(workspace, window);
        TilingWindow next = null;
        int floatIndex = workspace.floats.indexOf(window);
        if (floatIndex >= 0) {
            workspace.floats.remove(floatIndex);
        } else {
            int g = groupIndexOf(workspace, window);
            TileGroup group = workspace.groups.get(g);
            int index = group.windows.indexOf(window);
            group.windows.remove(index);
            if (group.windows.isEmpty()) {
                workspace.groups.remove(g);
            } else {
                if (group.active > index || group.active >= group.windows.size()) group.active--;
                group.active = Math.max(0, group.active);
                if (group.windows.size() == 1) group.mode = TileGroup.Mode.STACK;
                next = group.windows.get(Math.min(index, group.windows.size() - 1));
            }
        }
        window.pinned = window.pinned && window.floating;
        if (!hadFocus) return;
        if (next == null) {
            List<TilingWindow> unitsAfter = units(workspace);
            if (!unitsAfter.isEmpty() && unit >= 0)
                next = unitsAfter.get(Math.min(unit, unitsAfter.size() - 1));
            else if (!unitsAfter.isEmpty()) next = unitsAfter.get(0);
        }
        workspace.focused = null;
        if (next != null) focusIn(workspace, next);
    }

    /** Told of each window that joins another's group, for the desktop's log (diag: auto-tabbing). */
    public interface JoinLog {
        void joined(long id, long targetId, @NonNull String mode);
    }

    /** The desktop's {@link JoinLog}; null on copies (a landing preview never logs). */
    @Nullable public JoinLog joinLog;

    private boolean join(long id, long targetId, @NonNull TileGroup.Mode mode, boolean before) {
        if (id == targetId) return false;
        TilingWindow window = window(id);
        TilingWindow target = window(targetId);
        Place targetPlace = placeOf(targetId);
        if (window == null || target == null || targetPlace == null || targetPlace.isHome()
            || target.floating || target.minimised) return false;
        TilingWorkspace workspace = workspaces.get(targetPlace.workspaceNumber() - 1);
        // The Display place holds one window: nothing joins it.
        if (workspace.display) return false;
        TileGroup group = workspace.groups.get(groupIndexOf(workspace, target));
        int joined = group.windows.size() + (group.windows.contains(window) ? 0 : 1);
        if (mode == TileGroup.Mode.STACK && joined > MAX_STACKED) return false;
        Place from = placeOf(id);
        TilingWorkspace source = from == null || from.isHome() ? null : workspaces.get(from.workspaceNumber() - 1);
        boolean wasFocused = source != null && source.focused == window;
        // A tab that joins the group in focus is shown, so focus follows it.
        boolean groupHadFocus = workspace.focused != null && group.windows.contains(workspace.focused);
        detach(window);
        window.floating = false;
        window.pinned = false;
        window.minimised = false;
        group.windows.add(group.windows.indexOf(target) + (before ? 0 : 1), window);
        group.mode = mode;
        if (wasFocused || workspace.focused == null
            || (mode == TileGroup.Mode.TABS && groupHadFocus)) focusIn(workspace, window);
        else if (mode == TileGroup.Mode.TABS) group.active = group.windows.indexOf(window);
        normalize();
        if (joinLog != null) joinLog.joined(id, targetId, mode.key);
        return true;
    }

    /**
     * Focuses window {@code id} within its own Workspace, its tab shown, without going there: the
     * place in front stays. False on Home or for no such window.
     */
    public boolean focusInWorkspace(long id) {
        TilingWindow window = window(id);
        Place place = placeOf(id);
        if (window == null || place == null || place.isHome()) return false;
        focusIn(workspaces.get(place.workspaceNumber() - 1), window);
        return true;
    }

    private static void focusIn(@NonNull TilingWorkspace workspace, @NonNull TilingWindow window) {
        // Full screen belongs to the window in focus: focus moving on ends it.
        if (workspace.focused != null && workspace.focused != window) workspace.focused.fullScreen = false;
        workspace.focused = window;
        int g = groupIndexOf(workspace, window);
        if (g >= 0) {
            TileGroup group = workspace.groups.get(g);
            group.active = group.windows.indexOf(window);
        }
    }

    /** Puts Workspace index {@code next} (-1 for Home) in front, noting the Workspace it leaves. */
    private void setCurrent(int next) {
        if (next == current) return;
        if (current >= 0 && current < workspaces.size()) {
            TilingWorkspace left = workspaces.get(current);
            visited.remove(left);
            visited.add(0, left);
            if (visited.size() > MAX_VISITED) visited.remove(visited.size() - 1);
        }
        current = next;
    }

    private boolean sideways(int step) {
        if (current < 0) {
            int page = homePage + step;
            if (page < 0 || page >= homeFloats.size()) return false;
            homePage = page;
            return true;
        }
        TilingWorkspace workspace = workspaces.get(current);
        List<TilingWindow> units = units(workspace);
        if (units.isEmpty()) return false;
        int at = workspace.focused == null ? -1 : shownUnitIndexOf(workspace, units, workspace.focused);
        int next = at < 0 ? (step > 0 ? 0 : units.size() - 1) : at + step;
        if (next < 0 || next >= units.size()) return false;
        focusIn(workspace, units.get(next));
        return true;
    }

    private boolean vertical(int step) {
        if (current >= 0) {
            TilingWorkspace workspace = workspaces.get(current);
            TilingWindow focused = workspace.focused;
            int g = focused == null ? -1 : groupIndexOf(workspace, focused);
            // A stacked column's other window, or a tab group's next tab (leader+Up/Down): the
            // other window in this tile; past the first or last, the place above or below.
            if (g >= 0) {
                TileGroup group = workspace.groups.get(g);
                int index = group.windows.indexOf(focused) + step;
                if (index >= 0 && index < group.windows.size()) {
                    focusIn(workspace, group.windows.get(index));
                    return true;
                }
            }
        }
        int top = homeFloats.isEmpty() ? 0 : -1;
        int next = current + step;
        if (next < top || next >= reachableCount()) return false;
        setCurrent(next);
        return true;
    }

    /**
     * What a sideways step walks: each tile group (landing on its active window), then each Float;
     * minimised windows are not walked.
     */
    @NonNull
    private static List<TilingWindow> units(@NonNull TilingWorkspace workspace) {
        List<TilingWindow> units = new ArrayList<>();
        for (TileGroup group : workspace.groups) if (!group.active().minimised) units.add(group.active());
        for (TilingWindow window : workspace.floats) if (!window.minimised) units.add(window);
        return units;
    }

    /** Where {@code window} stands among the walked {@code units}: its group's, or -1 when it is not walked. */
    private static int shownUnitIndexOf(@NonNull TilingWorkspace workspace, @NonNull List<TilingWindow> units,
                                        @NonNull TilingWindow window) {
        int g = groupIndexOf(workspace, window);
        return units.indexOf(g >= 0 ? workspace.groups.get(g).active() : window);
    }

    private static int unitIndexOf(@NonNull TilingWorkspace workspace, @NonNull TilingWindow window) {
        int g = groupIndexOf(workspace, window);
        if (g >= 0) return g;
        int f = workspace.floats.indexOf(window);
        return f < 0 ? -1 : workspace.groups.size() + f;
    }

    private static int groupIndexOf(@NonNull TilingWorkspace workspace, @NonNull TilingWindow window) {
        for (int i = 0; i < workspace.groups.size(); i++)
            if (workspace.groups.get(i).windows.contains(window)) return i;
        return -1;
    }

    @Nullable
    private static TilingWindow findIn(@NonNull List<TilingWindow> windows, long id) {
        for (TilingWindow window : windows) if (window.id() == id) return window;
        return null;
    }

    // ---- saved form helpers ----------------------------------------------------------------------

    @NonNull
    private static JSONObject workspaceJson(@NonNull TilingWorkspace workspace) throws JSONException {
        JSONObject json = new JSONObject();
        json.put("uid", workspace.uid);
        if (workspace.display) json.put("display", true);
        if (workspace.name != null) json.put("name", workspace.name);
        if (workspace.savedId != null) json.put("savedId", workspace.savedId);
        json.put("layout", workspace.layout.key);
        if (workspace.layoutState != null) json.put("layoutState", workspace.layoutState);
        if (!workspace.autoTile) json.put("autoTile", false);
        if (workspace.focused != null) json.put("focused", workspace.focused.id());
        JSONArray groups = new JSONArray();
        for (TileGroup group : workspace.groups) {
            JSONObject groupJson = new JSONObject();
            groupJson.put("mode", group.mode.key);
            groupJson.put("active", group.active);
            groupJson.put("windows", windowsJson(group.windows));
            groups.put(groupJson);
        }
        json.put("groups", groups);
        json.put("floats", windowsJson(workspace.floats));
        return json;
    }

    @NonNull
    private static JSONArray windowsJson(@NonNull List<TilingWindow> windows) throws JSONException {
        JSONArray array = new JSONArray();
        for (TilingWindow window : windows) {
            JSONObject json = new JSONObject();
            json.put("id", window.id());
            json.put("kind", window.kind().key);
            if (window.name != null) json.put("name", window.name);
            if (window.workingDirectory != null) json.put("dir", window.workingDirectory);
            if (window.appId != null) json.put("appId", window.appId);
            if (window.area > 0) json.put("area", window.area);
            if (window.pinned) json.put("pinned", true);
            if (window.minimised) json.put("minimised", true);
            if (window.maximised) json.put("maximised", true);
            if (window.floatBox != null) json.put("box", window.floatBox.toJson());
            if (window.fullScreen) json.put("fullScreen", true);
            array.put(json);
        }
        return array;
    }

    /** The id a read window takes for the id it was saved under. */
    private interface IdSource {
        long idFor(long savedId);
    }

    /** One Workspace of the saved form; windows already {@code seen} or unreadable are left out. */
    @NonNull
    private static TilingWorkspace readWorkspace(@NonNull JSONObject object, @NonNull Set<Long> seen,
                                                 @NonNull IdSource ids) {
        TilingWorkspace workspace = new TilingWorkspace();
        long uid = object.optLong("uid", 0);
        if (uid > 0) {
            workspace.uid = uid;
            TilingWorkspace.noteUid(uid);
        }
        workspace.display = object.optBoolean("display", false);
        workspace.name = object.has("name") ? object.optString("name", null) : null;
        workspace.savedId = object.has("savedId") ? object.optString("savedId", null) : null;
        String layoutKey = object.optString("layout", null);
        workspace.layout = WorkspaceLayout.fromKey(layoutKey);
        // ADR 0045: a Dwindle Workspace keeps its tiles and tab groups, and lays them out afresh
        // as Auto columns; its split tree belonged to the layout it was kept for.
        workspace.layoutState = object.has("layoutState") && !WorkspaceLayout.needsResync(layoutKey)
            ? object.optString("layoutState", null) : null;
        workspace.autoTile = object.optBoolean("autoTile", true);
        Map<Long, TilingWindow> bySavedId = new HashMap<>();
        JSONArray groupArray = object.optJSONArray("groups");
        for (int g = 0; groupArray != null && g < groupArray.length(); g++) {
            JSONObject groupJson = groupArray.optJSONObject(g);
            if (groupJson == null) continue;
            TileGroup.Mode mode = TileGroup.Mode.fromKey(groupJson.optString("mode", null));
            List<TilingWindow> windows = readWindows(groupJson.optJSONArray("windows"), seen, false, ids, bySavedId);
            // A stack holds two at most: an over-full one is split into columns of two.
            int size = mode == TileGroup.Mode.STACK ? MAX_STACKED : Math.max(1, windows.size());
            for (int from = 0; from < windows.size(); from += size) {
                TileGroup group = new TileGroup();
                group.mode = mode;
                group.windows.addAll(windows.subList(from, Math.min(windows.size(), from + size)));
                int active = groupJson.optInt("active", 0) - from;
                group.active = Math.max(0, Math.min(active, group.windows.size() - 1));
                if (group.windows.size() == 1) group.mode = TileGroup.Mode.STACK;
                workspace.groups.add(group);
            }
        }
        workspace.floats.addAll(readWindows(object.optJSONArray("floats"), seen, true, ids, bySavedId));
        workspace.focused = bySavedId.get(object.optLong("focused", NO_WINDOW));
        if (workspace.focused == null && !workspace.groups.isEmpty())
            workspace.focused = workspace.groups.get(0).active();
        return workspace;
    }

    @NonNull
    private static List<TilingWindow> readWindows(@Nullable JSONArray array, @NonNull Set<Long> seen,
                                                  boolean floating, @NonNull IdSource ids,
                                                  @NonNull Map<Long, TilingWindow> bySavedId) {
        List<TilingWindow> windows = new ArrayList<>();
        for (int i = 0; array != null && i < array.length(); i++) {
            JSONObject json = array.optJSONObject(i);
            if (json == null) continue;
            long savedId = json.optLong("id", NO_WINDOW);
            WindowKind kind = WindowKind.fromKey(json.optString("kind", null));
            if (savedId <= 0 || kind == null || seen.contains(savedId)) continue;
            String appId = json.has("appId") ? json.optString("appId", null) : null;
            if (kind == WindowKind.LINUX_APP && appId == null) continue;
            seen.add(savedId);
            TilingWindow window = new TilingWindow(ids.idFor(savedId), kind,
                json.has("name") ? json.optString("name", null) : null,
                json.has("dir") ? json.optString("dir", null) : null, appId);
            window.area = Math.max(0, json.optLong("area", 0));
            window.floating = floating;
            window.pinned = floating && json.optBoolean("pinned", false);
            window.minimised = json.optBoolean("minimised", false);
            window.maximised = !floating && !window.minimised && json.optBoolean("maximised", false);
            window.floatBox = FloatGeometry.Box.fromJson(json.optJSONArray("box"));
            window.fullScreen = json.optBoolean("fullScreen", false);
            windows.add(window);
            bySavedId.put(savedId, window);
        }
        return windows;
    }
}
