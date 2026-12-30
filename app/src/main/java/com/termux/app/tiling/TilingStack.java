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
 * The tiling desktop's stack (spec "Panes and places", "Moving around"; ADR 0037): Home's pages,
 * then Workspaces 1…n, each pane owned by one of them, and where focus is.
 *
 * <p>The rules it keeps: exactly one empty Workspace waits at the end, so an empty Workspace
 * anywhere else goes at once and the ones below it take its number; a closed pane hands focus
 * to the next pane in its group, else the group to its right, else to its left; a Workspace
 * that goes while in front leaves the one that takes its number in front. A Home page holds only
 * Floats. Geometry is the layout policies': they report each pane's area for the main icon and
 * keep their own state in {@link TilingWorkspace#layoutState()}.
 *
 * <p>Pure: no Android views. Not thread-safe; the UI thread owns it.
 */
public final class TilingStack {

    /** {@link #focusedPaneId()} when nothing is focused. */
    public static final long NO_PANE = -1;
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
    /** A stacked column holds one pane over another, never more. */
    public static final int MAX_STACKED = 2;

    private final List<TilingWorkspace> workspaces = new ArrayList<>();
    private final List<List<TilingPane>> homeFloats = new ArrayList<>();
    private final List<TilingPane> homeFocus = new ArrayList<>();
    /** Each Home page's own id (v1's page id), or {@link #NO_PAGE_ID} until one is known. */
    private final List<Integer> homePageIds = new ArrayList<>();
    private int homePage;
    /** The Workspace in front by index, or -1 for Home. */
    private int current = -1;
    /**
     * The Workspaces the user left, the one left last first, by identity: numbers shift when a
     * Workspace goes. Closing the front Workspace's last pane lands on the first that still holds
     * panes ({@link #normalize}).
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
        stack.openIn(Place.workspace(1), PaneSpec.shell(shellDirectory), false);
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
     * holding panes. The empty one waiting at the end is not among them (a pane opened into it
     * makes it one) unless none holds panes: then it is Workspace 1, empty, with the add button.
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
     * Takes the Display place away; nothing closes: the pane it holds goes, as an ordinary
     * pane, to the Workspace in front (with the place or Home in front, the one last in front;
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
            for (TilingPane pane : new ArrayList<>(place.panes())) {
                removeFrom(place, pane);
                pane.fullScreen = false;
                attachTo(home, pane, pane.floating, LAST);
            }
        }
        if (inFront && home != null) current = workspaces.indexOf(home);
        normalize();
        return true;
    }

    /** The Display place's pane (it holds one at most), or null when it is empty or there is none. */
    @Nullable
    public TilingPane displayPlacePane() {
        TilingWorkspace place = workspace(displayPlaceNumber());
        if (place == null) return null;
        for (TilingPane pane : place.panes()) return pane;
        return null;
    }

    /**
     * Opens {@code spec} as the Display place's one pane, filling it, and goes there. Only into an
     * empty place: {@link #NO_PANE} when there is none or it holds a pane already.
     */
    public long openInDisplayPlace(@NonNull PaneSpec spec) {
        int number = displayPlaceNumber();
        TilingWorkspace place = workspace(number);
        if (place == null || !place.isEmpty()) return NO_PANE;
        TilingPane pane = new TilingPane(nextId++, spec.kind, spec.name, spec.workingDirectory,
            spec.appId);
        attachTo(place, pane, false, LAST);
        setCurrent(number - 1);
        normalize();
        return pane.id();
    }

    /**
     * Moves pane {@code id} into the empty Display place, as its one pane; the place in front
     * does not change. False when there is no empty place or no such pane.
     */
    public boolean moveIntoDisplayPlace(long id) {
        TilingWorkspace place = workspace(displayPlaceNumber());
        TilingPane pane = pane(id);
        if (place == null || pane == null || !place.isEmpty()) return false;
        detach(pane);
        pane.minimised = false;
        pane.maximised = false;
        pane.fullScreen = false;
        attachTo(place, pane, false, LAST);
        normalize();
        return true;
    }

    /**
     * The last Workspace that holds a pane (its number), or 0 when none does: how far the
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

    /**
     * Who stands in front, as an identity that survives renumbering: the Home page's
     * {@link Place}, or the Workspace's {@link TilingWorkspace#uid()}.
     */
    @NonNull
    public Object frontIdentity() {
        Place place = current();
        TilingWorkspace workspace = place.isHome() ? null : workspace(place.workspaceNumber());
        return workspace == null ? place : (Object) Long.valueOf(workspace.uid());
    }

    /** Workspace {@code number}, or null when there is none. */
    @Nullable
    public TilingWorkspace workspace(int number) {
        return number >= 1 && number <= workspaces.size() ? workspaces.get(number - 1) : null;
    }

    /** The Floats on Home page {@code page}; empty for a page that does not exist. */
    @NonNull
    public List<TilingPane> homeFloats(int page) {
        if (page < 0 || page >= homeFloats.size()) return Collections.emptyList();
        return Collections.unmodifiableList(homeFloats.get(page));
    }

    /**
     * Pane {@code id}'s own colour ({@link PaneHues}): the one it took, or, the first time, one no
     * other pane of its place holds, which it keeps from then on. -1 for no such pane.
     */
    public int hueOf(long id) {
        TilingPane pane = pane(id);
        Place place = placeOf(id);
        if (pane == null || place == null) return -1;
        List<TilingPane> others = place.isHome() ? homeFloats(place.homePage())
            : workspace(place.workspaceNumber()) == null ? Collections.<TilingPane>emptyList()
            : workspace(place.workspaceNumber()).panes();
        boolean[] taken = new boolean[PaneHues.COUNT];
        boolean clash = false;
        for (TilingPane other : others) {
            if (other == pane || other.hue < 0) continue;
            taken[other.hue] = true;
            // A pane moved onto a place where its hue is held: the later id gives way.
            if (other.hue == pane.hue && other.id() < pane.id()) clash = true;
        }
        if (pane.hue >= 0 && !(clash && anyFree(taken))) return pane.hue;
        pane.hue = PaneHues.pick(id, taken);
        return pane.hue;
    }

    private static boolean anyFree(@NonNull boolean[] taken) {
        for (boolean held : taken) if (!held) return true;
        return false;
    }

    /** The last {@link TilingPane#raised} given out. */
    private long lastRaised;

    /** Makes {@code pane}, which takes the focus, the front one of its place's Floats when it is one. */
    private void raise(@Nullable TilingPane pane) {
        if (pane != null && pane.floating) pane.raised = ++lastRaised;
    }

    /** Brings Float {@code id}, pressed where it has the focus already, over the others; false when it is in front. */
    public boolean bringToTop(long id) {
        TilingPane pane = pane(id);
        if (pane == null || !pane.floating || (pane.raised > 0 && pane.raised == lastRaised)) return false;
        raise(pane);
        return true;
    }

    /** The Floats {@code floats} as they stand over each other, the front one last: each came over the others as it took the focus. */
    @NonNull
    public static List<TilingPane> stacked(@NonNull List<TilingPane> floats) {
        List<TilingPane> stacked = new ArrayList<>(floats);
        // Stable: those never raised keep the order they opened in.
        Collections.sort(stacked, (a, b) -> Long.compare(a.raised, b.raised));
        return stacked;
    }

    /** The front one of {@code floats} that shows, or null: what is seen next as the Float over it goes. */
    @Nullable
    private static TilingPane frontOf(@NonNull List<TilingPane> floats) {
        List<TilingPane> stacked = stacked(floats);
        for (int i = stacked.size() - 1; i >= 0; i--) if (!stacked.get(i).minimised) return stacked.get(i);
        return null;
    }

    /** Every pinned Float: Home page by Home page, then Workspace by Workspace. */
    @NonNull
    public List<TilingPane> pinnedFloats() {
        List<TilingPane> pinned = new ArrayList<>();
        for (List<TilingPane> page : homeFloats)
            for (TilingPane pane : page) if (pane.pinned) pinned.add(pane);
        for (TilingWorkspace workspace : workspaces)
            for (TilingPane pane : workspace.floats) if (pane.pinned) pinned.add(pane);
        return pinned;
    }

    @Nullable
    /** The highest pane id handed out so far (ids only grow); 0 before any. */
    public long newestPaneId() {
        return nextId - 1;
    }

    public TilingPane pane(long id) {
        for (TilingWorkspace workspace : workspaces)
            for (TilingPane pane : workspace.panes()) if (pane.id() == id) return pane;
        for (List<TilingPane> page : homeFloats)
            for (TilingPane pane : page) if (pane.id() == id) return pane;
        return null;
    }

    /** The place that owns pane {@code id}, or null when there is no such pane. */
    @Nullable
    public Place placeOf(long id) {
        for (int i = 0; i < workspaces.size(); i++)
            for (TilingPane pane : workspaces.get(i).panes())
                if (pane.id() == id) return Place.workspace(i + 1);
        for (int i = 0; i < homeFloats.size(); i++)
            for (TilingPane pane : homeFloats.get(i))
                if (pane.id() == id) return Place.home(i);
        return null;
    }

    /** The focused pane of the place in front, or {@link #NO_PANE}. */
    public long focusedPaneId() {
        TilingPane focused = current < 0 ? homeFocus.get(homePage) : workspaces.get(current).focused;
        return focused == null ? NO_PANE : focused.id();
    }

    /**
     * The kind of the pane in front (the focused pane of the place in front), or null when
     * that place has none. The control bar reads it to show a kind's own tools.
     */
    @Nullable
    public PaneKind frontKind() {
        long id = focusedPaneId();
        TilingPane pane = id == NO_PANE ? null : pane(id);
        return pane == null ? null : pane.kind();
    }

    /** The first pane of {@code kind}, Workspace by Workspace, then Home's Floats; or null. */
    @Nullable
    public TilingPane firstOfKind(@NonNull PaneKind kind) {
        for (TilingWorkspace workspace : workspaces)
            for (TilingPane pane : workspace.panes()) if (pane.kind() == kind) return pane;
        for (List<TilingPane> page : homeFloats)
            for (TilingPane pane : page) if (pane.kind() == kind) return pane;
        return null;
    }

    /**
     * The display pane Go to Display brings in front when there is no Display place: an X11
     * Display or a Linux app window, the one in the place visited last (the one in front first,
     * its focused pane first), else Home's Floats; {@link #NO_PANE} when no display is open.
     */
    public long lastDisplayPane() {
        if (current < 0 && homePage >= 0 && homePage < homeFloats.size()) {
            TilingPane focused = homeFocus.get(homePage);
            if (focused != null && showsDisplay(focused)) return focused.id();
            for (TilingPane pane : homeFloats.get(homePage)) if (showsDisplay(pane)) return pane.id();
        }
        List<TilingWorkspace> order = new ArrayList<>();
        if (current >= 0 && current < workspaces.size()) order.add(workspaces.get(current));
        for (TilingWorkspace workspace : visited) {
            if (!order.contains(workspace) && workspaces.contains(workspace)) order.add(workspace);
        }
        for (TilingWorkspace workspace : workspaces) if (!order.contains(workspace)) order.add(workspace);
        for (TilingWorkspace workspace : order) {
            if (workspace.focused != null && showsDisplay(workspace.focused)) return workspace.focused.id();
            for (TilingPane pane : workspace.panes()) if (showsDisplay(pane)) return pane.id();
        }
        for (List<TilingPane> page : homeFloats)
            for (TilingPane pane : page) if (showsDisplay(pane)) return pane.id();
        return NO_PANE;
    }

    private static boolean showsDisplay(@NonNull TilingPane pane) {
        return pane.kind() == PaneKind.DISPLAY || pane.kind() == PaneKind.LINUX_APP;
    }

    // ---- opening, closing, moving ----------------------------------------------------------------

    /**
     * Opens a pane in the Workspace in front, after its focused pane, and focuses it. From
     * Home it opens in the waiting Workspace and goes there.
     */
    public long open(@NonNull PaneSpec spec) {
        if (current < 0) setCurrent(workspaces.size() - 1);
        // The Display place holds its one pane: another opened there starts a Workspace.
        else if (workspaces.get(current).display) setCurrent(workspaces.size() - 1);
        return openIn(current(), spec, false);
    }

    /**
     * Opens a Linux window (the X11 Display, a Wayland app or desktop) as a new window: in the
     * Workspace in front as {@link #open} does; from Home in the Workspace visited last that holds
     * windows (else the first that does), and goes there. Only with no window open anywhere does it
     * start a Workspace.
     */
    public long openAsWindow(@NonNull PaneSpec spec) {
        if (current < 0) {
            int to = lastWorkspaceWithWindows();
            if (to >= 0) setCurrent(to);
        }
        return open(spec);
    }

    /**
     * Opens a Linux window in the tile {@link #openInDisplayPlace} or {@link #openAsWindow} would
     * give it, without going there: the place in front stays.
     */
    public long openAsWindowAside(@NonNull PaneSpec spec) {
        TilingWorkspace display = workspace(displayPlaceNumber());
        if (display != null && display.isEmpty()) {
            TilingPane pane = new TilingPane(nextId++, spec.kind, spec.name, spec.workingDirectory, spec.appId);
            attachTo(display, pane, false, LAST);
            normalize();
            return pane.id();
        }
        int to = current >= 0 && !workspaces.get(current).display ? current : lastWorkspaceWithWindows();
        return openIn(Place.workspace((to >= 0 ? to : workspaces.size() - 1) + 1), spec, false);
    }

    /** The index of the Workspace visited last that holds windows, else the first that does; -1 for none. */
    private int lastWorkspaceWithWindows() {
        for (TilingWorkspace workspace : visited) {
            int index = workspaces.indexOf(workspace);
            if (index >= 0 && !workspace.display && !workspace.isEmpty()) return index;
        }
        for (int i = 0; i < workspaces.size(); i++) {
            TilingWorkspace workspace = workspaces.get(i);
            if (!workspace.display && !workspace.isEmpty()) return i;
        }
        return -1;
    }

    /**
     * Opens a pane in the empty Workspace waiting at the end, which becomes a Workspace, and
     * goes there; from Home or from any Workspace alike (the Switcher's New Workspace).
     */
    public long openInNewWorkspace(@NonNull PaneSpec spec) {
        setCurrent(workspaces.size() - 1);
        return openIn(current(), spec, false);
    }

    /**
     * Opens a pane in {@code place} without going there; it becomes that place's focused
     * pane. On a Workspace it tiles after the focused pane unless {@code asFloat}; on a Home
     * page it is always a Float. A Workspace past the end means the waiting one.
     */
    public long openIn(@NonNull Place place, @NonNull PaneSpec spec, boolean asFloat) {
        TilingPane pane = new TilingPane(nextId++, spec.kind, spec.name, spec.workingDirectory,
            spec.appId);
        attach(pane, place, asFloat, AFTER_FOCUSED);
        normalize();
        return pane.id();
    }

    /** Closes pane {@code id}; focus falls to its {@link #heir}, else its neighbour. False when there is none. */
    public boolean close(long id) {
        TilingPane pane = pane(id);
        if (pane == null) return false;
        detach(pane);
        normalize();
        return true;
    }

    /**
     * Moves pane {@code id} to {@code place}: a tile goes last in a Workspace, a Float stays a
     * Float, and on a Home page it becomes one. The place in front does not change.
     */
    public boolean movePane(long id, @NonNull Place place) {
        TilingPane pane = pane(id);
        if (pane == null || (!place.isHome() && isDisplayPlace(place.workspaceNumber()))) return false;
        TilingWorkspace target = place.isHome() ? null : workspaceOrWaiting(place.workspaceNumber());
        if (target != null && target.panes().contains(pane)) return false;
        detach(pane);
        pane.minimised = false;
        if (target != null) attachTo(target, pane, pane.floating, LAST);
        else attach(pane, place, true, LAST);
        normalize();
        return true;
    }

    /** Makes pane {@code id} a Float of its place, or tiles it last again. */
    public boolean setFloat(long id, boolean floating) {
        TilingPane pane = pane(id);
        Place place = placeOf(id);
        if (pane == null || place == null || place.isHome() || pane.floating == floating)
            return false;
        TilingWorkspace workspace = workspaces.get(place.workspaceNumber() - 1);
        // The Display place's pane fills it: it does not float.
        if (workspace.display) return false;
        TilingPane focused = workspace.focused;
        removeFrom(workspace, pane);
        pane.minimised = false;
        pane.maximised = false;
        attachTo(workspace, pane, floating, LAST);
        if (focused != null && focused != pane) focusIn(workspace, focused);
        return true;
    }

    /**
     * Ends every pane's full screen: a fresh start of the launcher (a home screen comes back with
     * its bar, round 4). True when one was full screen.
     */
    public boolean leaveAllFullScreen() {
        boolean any = false;
        for (TilingWorkspace workspace : workspaces) {
            for (TilingPane pane : workspace.panes()) {
                any |= pane.fullScreen;
                pane.fullScreen = false;
            }
        }
        return any;
    }

    /**
     * Makes pane {@code id} full screen on its Workspace (focusing it, and ending any other's), or
     * ends it (#426). False on Home, for an unknown pane or when nothing changed.
     */
    public boolean setFullScreen(long id, boolean fullScreen) {
        TilingPane pane = pane(id);
        Place place = placeOf(id);
        if (pane == null || place == null || place.isHome() || pane.fullScreen == fullScreen)
            return false;
        TilingWorkspace workspace = workspaces.get(place.workspaceNumber() - 1);
        if (fullScreen) {
            for (TilingPane other : workspace.panes()) other.fullScreen = false;
            focusIn(workspace, pane);
        }
        pane.fullScreen = fullScreen;
        return true;
    }

    /**
     * Pane {@code id} stands as a tile of its own at slot {@code index} of its Workspace's tile
     * order, counted once it has left its own (an index past the end is the last slot); the other
     * tiles keep their order and focus stays where it was. A pane sharing a tile (stacked or a
     * tab) leaves it. False for a Float, a Home page's pane, or when nothing changes.
     */
    public boolean moveWithin(long id, int index) {
        TilingPane pane = pane(id);
        Place place = placeOf(id);
        if (pane == null || place == null || place.isHome() || pane.floating) return false;
        TilingWorkspace workspace = workspaces.get(place.workspaceNumber() - 1);
        int g = groupIndexOf(workspace, pane);
        TileGroup group = workspace.groups.get(g);
        boolean alone = group.panes.size() == 1;
        int slots = alone ? workspace.groups.size() - 1 : workspace.groups.size();
        int at = Math.max(0, Math.min(index, slots));
        if (alone && at == g) return false;
        TilingPane focused = workspace.focused;
        if (alone) {
            workspace.groups.remove(g);
            workspace.groups.add(at, group);
        } else {
            int was = group.panes.indexOf(pane);
            group.panes.remove(was);
            if (group.active > was || group.active >= group.panes.size()) group.active--;
            group.active = Math.max(0, group.active);
            if (group.panes.size() == 1) group.mode = TileGroup.Mode.STACK;
            workspace.groups.add(at, new TileGroup(pane));
        }
        if (focused != null) focusIn(workspace, focused);
        return true;
    }

    /**
     * The pane of Workspace {@code number} that is full screen: the flagged pane, while it holds
     * focus; null when none is or the Workspace does not exist.
     */
    @Nullable
    public TilingPane fullScreenPane(int number) {
        if (number < 1 || number > workspaces.size()) return null;
        TilingWorkspace workspace = workspaces.get(number - 1);
        TilingPane focused = workspace.focused;
        return focused != null && focused.fullScreen ? focused : null;
    }

    /**
     * Minimises pane {@code id} or shows it again (#425). A minimised pane keeps its place,
     * as a tile of its own (it leaves a stacked column first), a Float, or with its whole tab group:
     * a group minimises and comes back as one, its tabs, their order and the shown one kept. No
     * layout shows it and no sideways step lands on it; its Workspace's focus goes to its
     * {@link #heir}, else the next shown pane, staying on it when there is none. Its maximise ends.
     * False when nothing changes.
     */
    public boolean setMinimised(long id, boolean minimised) {
        TilingPane pane = pane(id);
        Place place = placeOf(id);
        if (pane == null || place == null || pane.minimised == minimised) return false;
        // The Display place's pane is the place: it is not put away.
        if (minimised && !place.isHome() && isDisplayPlace(place.workspaceNumber())) return false;
        if (!minimised) {
            pane.minimised = false;
            TileGroup tabs = tabGroupOf(place, pane);
            if (tabs != null) for (TilingPane tab : tabs.panes) tab.minimised = false;
            return true;
        }
        if (place.isHome()) {
            pane.minimised = true;
            pane.maximised = false;
            return true;
        }
        TilingWorkspace workspace = workspaces.get(place.workspaceNumber() - 1);
        int g = groupIndexOf(workspace, pane);
        TileGroup tabs = tabGroupOf(place, pane);
        if (tabs == null && g >= 0 && workspace.groups.get(g).panes.size() > 1) moveWithin(id, g + 1);
        List<TilingPane> before = units(workspace);
        int at = before.indexOf(tabs != null ? tabs.active() : pane);
        List<TilingPane> going = tabs != null ? tabs.panes : Collections.singletonList(pane);
        TilingPane named = going.contains(workspace.focused)
            ? heirIn(workspace, workspace.focused, tabs != null) : null;
        for (TilingPane each : going) {
            each.minimised = true;
            each.maximised = false;
            each.fullScreen = false;
        }
        if (going.contains(workspace.focused)) {
            List<TilingPane> shown = units(workspace);
            TilingPane front = named == null && pane.floating ? frontOf(workspace.floats) : named;
            if (front != null) {
                focusIn(workspace, front);
            } else if (!shown.isEmpty()) {
                // The next shown unit after it, else the one before.
                int next = at < 0 ? 0 : Math.min(at, shown.size() - 1);
                focusIn(workspace, shown.get(next));
            }
        }
        return true;
    }

    /**
     * Maximises tile {@code id} or puts it back (#425): while it is its Workspace's focused pane
     * it fills the Workspace's room. A Float, a minimised pane or a Home page's has no maximise.
     * False when nothing changes.
     */
    public boolean setMaximised(long id, boolean maximised) {
        TilingPane pane = pane(id);
        Place place = placeOf(id);
        if (pane == null || place == null || pane.maximised == maximised) return false;
        if (maximised && (place.isHome() || pane.floating || pane.minimised)) return false;
        pane.maximised = maximised;
        return true;
    }

    /** Pins or unpins a Float, on a Workspace or a Home page: a pinned Float shows on every Workspace. */
    public boolean setPinned(long id, boolean pinned) {
        TilingPane pane = pane(id);
        if (pane == null || !pane.floating) return false;
        pane.pinned = pinned;
        return true;
    }

    /** Sends a terminal's sideways swipes to its program, or back to the row; false for another kind of pane. */
    public boolean setSwipesToProgram(long id, boolean toProgram) {
        TilingPane pane = pane(id);
        if (pane == null || pane.kind() != PaneKind.SHELL) return false;
        pane.swipesToProgram = toProgram;
        return true;
    }

    /**
     * Where pane {@code id} stands as a Float, in dp in its room ({@link FloatGeometry}); kept
     * while it is a tile too. False when there is no such pane.
     */
    public boolean setFloatBox(long id, @Nullable FloatGeometry.Box box) {
        TilingPane pane = pane(id);
        if (pane == null) return false;
        pane.floatBox = box;
        return true;
    }

    /** Puts pane {@code id} into {@code targetId}'s group as a tab, just after it. */
    public boolean joinTab(long id, long targetId) {
        return join(id, targetId, TileGroup.Mode.TABS, false);
    }

    /**
     * Pane {@code id} joins {@code targetId}'s tile as a tab just before it ({@code before}) or
     * just after it: a tab dropped at a header's insertion marker, or moved one place by a screen
     * reader within its own group.
     */
    public boolean joinTab(long id, long targetId, boolean before) {
        return join(id, targetId, TileGroup.Mode.TABS, before);
    }

    /** Stacks pane {@code id} into {@code targetId}'s column, just below it. */
    public boolean stack(long id, long targetId) {
        return join(id, targetId, TileGroup.Mode.STACK, false);
    }

    /** Stacks pane {@code id} into {@code targetId}'s column just above it, as {@link #stack} below (#433). */
    public boolean stackAbove(long id, long targetId) {
        return join(id, targetId, TileGroup.Mode.STACK, true);
    }

    // ---- focus -----------------------------------------------------------------------------------

    /** Leader+Home and leader+End (K9): the first or last shown tile of the Workspace in front takes the focus. */
    public boolean focusEnd(boolean last) {
        if (current < 0) return false;
        TilingWorkspace workspace = workspaces.get(current);
        List<TilingPane> units = new ArrayList<>();
        for (TileGroup group : workspace.groups) if (!group.active().minimised) units.add(group.active());
        if (units.isEmpty()) return false;
        TilingPane target = units.get(last ? units.size() - 1 : 0);
        if (workspace.focused == target) return false;
        focusIn(workspace, target);
        return true;
    }

    /**
     * Puts pane {@code id} in the tab group of its neighbour in the row: the group before it,
     * else the one after. A column of stacked panes is not turned into tabs, so it is passed
     * over. False for a Float, a pane on Home, or a Workspace with no group to join.
     */
    public boolean tabWithNeighbour(long id) {
        Place place = placeOf(id);
        TilingPane pane = pane(id);
        if (pane == null || place == null || place.isHome() || pane.floating) return false;
        TilingWorkspace workspace = workspaces.get(place.workspaceNumber() - 1);
        int at = groupIndexOf(workspace, pane);
        if (at < 0) return false;
        int next = tabbable(workspace, at - 1) ? at - 1 : tabbable(workspace, at + 1) ? at + 1 : -1;
        if (next < 0) return false;
        return joinTab(id, workspace.groups.get(next).active().id());
    }

    private static boolean tabbable(@NonNull TilingWorkspace workspace, int index) {
        if (index < 0 || index >= workspace.groups.size()) return false;
        TileGroup group = workspace.groups.get(index);
        return group.panes.size() < 2 || group.mode == TileGroup.Mode.TABS;
    }

    /**
     * The tab group key: a pane in a tab group leaves it as a tile of its own just after, any
     * other joins its neighbour's tabs ({@link #tabWithNeighbour}). False when nothing changes.
     */
    public boolean toggleTab(long id) {
        Place place = placeOf(id);
        TilingPane pane = pane(id);
        if (pane == null || place == null || place.isHome() || pane.floating) return false;
        TilingWorkspace workspace = workspaces.get(place.workspaceNumber() - 1);
        int at = groupIndexOf(workspace, pane);
        if (at >= 0 && workspace.groups.get(at).panes.size() > 1
            && workspace.groups.get(at).mode == TileGroup.Mode.TABS) return moveWithin(id, at + 1);
        return tabWithNeighbour(id);
    }

    /** Goes to {@code place}, landing on the pane it last had focused. */
    public boolean goTo(@NonNull Place place) {
        if (place.isHome()) {
            if (place.homePage() >= homeFloats.size()) return false;
            homePage = place.homePage();
            setCurrent(-1);
            return true;
        }
        // The empty Workspace waiting at the end is not a place to go to; opening a pane there starts it.
        if (place.workspaceNumber() > reachableCount()) return false;
        setCurrent(place.workspaceNumber() - 1);
        return true;
    }

    /** Focuses pane {@code id} and goes to its place. */
    public boolean focusPane(long id) {
        TilingPane pane = pane(id);
        Place place = placeOf(id);
        if (pane == null || place == null) return false;
        goTo(place);
        // A minimised pane is shown again by going to it (a tap on its mark); a minimised tab
        // group comes back whole, with the tab it showed.
        TileGroup tabs = pane.minimised ? tabGroupOf(place, pane) : null;
        if (tabs != null) {
            for (TilingPane tab : tabs.panes) tab.minimised = false;
            pane = tabs.active();
        }
        pane.minimised = false;
        if (place.isHome()) focusOnHome(place.homePage(), pane);
        else focusIn(workspaces.get(current), pane);
        return true;
    }

    /** {@code pane}'s tab group when it is one of two or more tabs on a Workspace; null otherwise. */
    @Nullable
    private TileGroup tabGroupOf(@NonNull Place place, @NonNull TilingPane pane) {
        if (place.isHome() || pane.floating) return null;
        TilingWorkspace workspace = workspaces.get(place.workspaceNumber() - 1);
        int g = groupIndexOf(workspace, pane);
        if (g < 0) return null;
        TileGroup group = workspace.groups.get(g);
        return group.mode == TileGroup.Mode.TABS && group.panes.size() > 1 ? group : null;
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

    /** One step left: the pane before in the Workspace, or the Home page before. */
    public boolean focusLeft() {
        return sideways(-1);
    }

    /** One step right: the pane after in the Workspace, or the Home page after. */
    public boolean focusRight() {
        return sideways(1);
    }

    /** One step up: the pane above in a stacked column, else the place above. */
    public boolean focusUp() {
        return vertical(-1);
    }

    /** One step down: the pane below in a stacked column, else the place below. */
    public boolean focusDown() {
        return vertical(1);
    }

    // ---- ordering Workspaces ---------------------------------------------------------------------

    /**
     * Moves Workspace {@code from} to number {@code to}; those between shift one step toward the
     * gap. Only Workspaces holding panes move: the waiting one stays last and nothing goes after
     * it. Everything a Workspace owns (panes, name, saved id, layout, Auto tile, focus) travels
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

    /** Turns Workspace {@code number}'s Fit panes on or off ({@link TilingWorkspace#fitPanes()}); false for no such Workspace. */
    public boolean setFitPanes(int number, boolean on) {
        TilingWorkspace workspace = workspace(number);
        if (workspace == null) return false;
        workspace.fitPanes = on;
        return true;
    }

    /** Keeps the layout policy's own state for Workspace {@code number}; see {@link TilingWorkspace#layoutState()}. */
    public boolean setLayoutState(int number, @Nullable String state) {
        TilingWorkspace workspace = workspace(number);
        if (workspace == null) return false;
        workspace.layoutState = state;
        return true;
    }

    /** The area the layout gave pane {@code id}; the biggest pane is its Workspace's main one. */
    public boolean reportArea(long id, long area) {
        TilingPane pane = pane(id);
        if (pane == null) return false;
        pane.area = Math.max(0, area);
        return true;
    }

    /** A shell's working directory as it changes; restored with it. */
    public boolean setWorkingDirectory(long id, @Nullable String directory) {
        TilingPane pane = pane(id);
        if (pane == null || pane.kind() != PaneKind.SHELL) return false;
        pane.workingDirectory = directory;
        return true;
    }

    /**
     * A reading of what runs in shell pane {@code id}: {@code running}, or null when the shell
     * itself has the terminal. A program just started again ({@link #programStarting}) stays
     * until the shell is first read running something, or its start is over
     * ({@link #programStarted}). True when the pane's program changed.
     */
    public boolean noteProgram(long id, @Nullable PaneProgram running) {
        TilingPane pane = pane(id);
        if (pane == null || pane.kind() != PaneKind.SHELL) return false;
        if (running == null && pane.programStarting) return false;
        pane.programStarting = false;
        if (running == null ? pane.program == null : running.equals(pane.program)) return false;
        pane.program = running;
        return true;
    }

    /** Shell pane {@code id}'s program is being started again in a new shell. */
    public void programStarting(long id) {
        TilingPane pane = pane(id);
        if (pane != null && pane.program != null) pane.programStarting = true;
    }

    /**
     * Shell pane {@code id}'s program has had its time to start: from now on an idle reading means
     * it quit, or never ran (its folder or program was gone), and the pane forgets it.
     */
    public void programStarted(long id) {
        TilingPane pane = pane(id);
        if (pane != null) pane.programStarting = false;
    }

    /** Sets a Linux window's app id, learnt after it opened; false for another kind or no pane. */
    public boolean setAppId(long id, @Nullable String appId) {
        TilingPane pane = pane(id);
        if (pane == null || pane.kind() != PaneKind.LINUX_APP) return false;
        pane.appId = appId;
        return true;
    }

    public boolean renamePane(long id, @Nullable String name) {
        TilingPane pane = pane(id);
        if (pane == null) return false;
        pane.name = name;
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
        List<TilingPane> orphans = new ArrayList<>();
        TilingPane shownFocus = null;
        TilingPane anyFocus = null;
        while (homeFloats.size() > count) {
            int page = homeFloats.size() - 1;
            orphans.addAll(0, homeFloats.remove(page));
            homePageIds.remove(page);
            TilingPane focused = homeFocus.remove(page);
            if (focused != null) {
                if (anyFocus == null) anyFocus = focused;
                if (current < 0 && homePage == page) shownFocus = focused;
            }
        }
        for (TilingPane pane : orphans) {
            if (count > 0) homeFloats.get(count - 1).add(pane);
            else attachTo(workspaces.get(workspaces.size() - 1), pane, true, LAST);
        }
        if (count > 0) {
            // A focused Float that moves keeps focus: always when its page was in front, else
            // when the page it lands on had nothing focused.
            if (shownFocus != null) focusOnHome(count - 1, shownFocus);
            else if (homeFocus.get(count - 1) == null && anyFocus != null) focusOnHome(count - 1, anyFocus);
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
        List<List<TilingPane>> pages = new ArrayList<>();
        List<TilingPane> focus = new ArrayList<>();
        int front = -1;
        for (int i = 0; i < ids.size(); i++) {
            pages.add(from[i] >= 0 ? homeFloats.get(from[i]) : new ArrayList<>());
            focus.add(from[i] >= 0 ? homeFocus.get(from[i]) : null);
            if (from[i] >= 0 && from[i] == homePage) front = i;
        }
        List<TilingPane> orphans = new ArrayList<>();
        TilingPane shownFocus = null;
        TilingPane anyFocus = null;
        for (int j = 0; j < oldCount; j++) {
            if (used[j]) continue;
            orphans.addAll(homeFloats.get(j));
            TilingPane focused = homeFocus.get(j);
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
        if (!orphans.isEmpty()) raise(focus.get(last));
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
                page.put("floats", panesJson(homeFloats.get(i)));
                if (homePageIds.get(i) != NO_PAGE_ID) page.put("id", homePageIds.get(i).intValue());
                TilingPane focused = homeFocus.get(i);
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
     * Reads a saved form back. Panes it cannot read (an unknown kind, a repeated id) are left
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
                stack.homeFloats.get(i).addAll(readPanes(page.optJSONArray("floats"), seen, true,
                    savedId -> savedId, new HashMap<>()));
                stack.homeFocus.set(i, findIn(stack.homeFloats.get(i), page.optLong("focused", NO_PANE)));
                stack.homePageIds.set(i, page.optInt("id", NO_PAGE_ID));
            }
            for (long id : seen) {
                maxId = Math.max(maxId, id);
                TilingPane pane = stack.pane(id);
                if (pane != null) stack.lastRaised = Math.max(stack.lastRaised, pane.raised);
            }
            // Saved before the order was kept: a focused Float comes over the others here as well.
            for (TilingPane pane : stack.homeFocus) if (pane != null && pane.raised == 0) stack.raise(pane);
            for (TilingWorkspace workspace : stack.workspaces)
                if (workspace.focused != null && workspace.focused.raised == 0) stack.raise(workspace.focused);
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
     * groups, Floats and focus, its panes under their ids here. Null for no such Workspace and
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
     * waiting Workspace, each pane under a new id; the place in front stays. The layout state
     * is kept as given, naming the saved ids: the caller renumbers it. Returns each saved id to
     * its new one in the saved order, tiles before Floats; empty, with nothing added, when no
     * pane could be read.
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
        for (TilingPane pane : workspace.floats) lastRaised = Math.max(lastRaised, pane.raised);
        if (workspace.focused != null && workspace.focused.raised == 0) raise(workspace.focused);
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
            // At most the focused pane is full screen.
            for (TilingPane pane : workspace.panes()) {
                if (pane != workspace.focused) pane.fullScreen = false;
            }
        }
        for (List<TilingPane> page : homeFloats) for (TilingPane pane : page) pane.fullScreen = false;
        visited.retainAll(workspaces);
        if (current >= 0 || homeFloats.isEmpty()) {
            int index = workspaces.indexOf(front);
            current = index >= 0 ? index : landingAfterFront(old, frontIndex);
        }
    }

    /**
     * Where the view lands when the Workspace in front is gone: the one visited last that still
     * holds panes, else the nearest above, else the nearest below; Workspace 1 when none does.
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
        // No pane anywhere: Workspace 1 with its add button, never the Display place.
        return workspaceOneNumber() - 1;
    }

    @NonNull
    private TilingWorkspace workspaceOrWaiting(int number) {
        TilingWorkspace workspace = workspace(number);
        // Only openInDisplayPlace puts a pane in the Display place: others go to the waiting Workspace.
        return workspace != null && !workspace.display ? workspace : workspaces.get(workspaces.size() - 1);
    }

    /** Where {@link #attachTo} puts a tile: last, or just after the focused pane's tile. */
    private static final int LAST = 0;
    private static final int AFTER_FOCUSED = 1;

    private void attach(@NonNull TilingPane pane, @NonNull Place place, boolean asFloat,
                        int where) {
        if (place.isHome() && place.homePage() < homeFloats.size()) {
            pane.floating = true;
            pane.pinned = false;
            homeFloats.get(place.homePage()).add(pane);
            focusOnHome(place.homePage(), pane);
            return;
        }
        int number = place.isHome() ? workspaces.size() : place.workspaceNumber();
        attachTo(workspaceOrWaiting(number), pane, asFloat, where);
    }

    /** Adds a pane to {@code workspace} and makes it that Workspace's focused pane. */
    private void attachTo(@NonNull TilingWorkspace workspace, @NonNull TilingPane pane,
                          boolean asFloat, int where) {
        pane.floating = asFloat;
        if (!asFloat) pane.pinned = false;
        if (asFloat) {
            workspace.floats.add(pane);
        } else {
            int at = workspace.groups.size();
            if (where != LAST && workspace.focused != null && !workspace.focused.floating) {
                int focusedGroup = groupIndexOf(workspace, workspace.focused);
                if (focusedGroup >= 0) at = focusedGroup + 1;
            }
            workspace.groups.add(at, new TileGroup(pane));
        }
        focusIn(workspace, pane);
    }

    /** Takes a pane out of wherever it is, handing its place's focus to a neighbour. */
    private void detach(@NonNull TilingPane pane) {
        for (int i = 0; i < homeFloats.size(); i++) {
            List<TilingPane> page = homeFloats.get(i);
            int index = page.indexOf(pane);
            if (index < 0) continue;
            page.remove(index);
            if (homeFocus.get(i) == pane) {
                TilingPane front = frontOf(page);
                focusOnHome(i, front != null || page.isEmpty() ? front : page.get(Math.min(index, page.size() - 1)));
            }
            return;
        }
        for (TilingWorkspace workspace : workspaces) {
            if (workspace.panes().contains(pane)) {
                removeFrom(workspace, pane);
                return;
            }
        }
    }

    /**
     * Names the pane that takes the focus as the focused one leaves its place (closed, minimised or
     * moved away): the windows know which pane stands beside it, the stack only knows an order.
     */
    public interface Heir {
        /**
         * The heir of pane {@code id}, which leaves with its tab group when {@code withTabs};
         * {@link #NO_PANE} for its neighbour in the stack's order. Asked before it leaves.
         */
        long of(long id, boolean withTabs);
    }

    /** The desktop's {@link Heir}; null on copies, where the neighbour takes the focus. */
    @Nullable public Heir heir;

    /** {@link #heir}'s answer when it is a shown pane that stays in {@code workspace}; else null. */
    @Nullable
    private TilingPane heirIn(@NonNull TilingWorkspace workspace, @NonNull TilingPane leaving, boolean withTabs) {
        long id = heir == null ? NO_PANE : heir.of(leaving.id(), withTabs);
        TilingPane next = id == NO_PANE || id == leaving.id() ? null : pane(id);
        return next == null || next.minimised || !workspace.panes().contains(next) ? null : next;
    }

    /** Removes a pane from a Workspace; if it had focus, focus goes to its {@link #heir}, else its neighbour. */
    private void removeFrom(@NonNull TilingWorkspace workspace, @NonNull TilingPane pane) {
        boolean hadFocus = workspace.focused == pane;
        TilingPane named = hadFocus ? heirIn(workspace, pane, false) : null;
        int unit = unitIndexOf(workspace, pane);
        TilingPane next = null;
        int floatIndex = workspace.floats.indexOf(pane);
        if (floatIndex >= 0) {
            workspace.floats.remove(floatIndex);
        } else {
            int g = groupIndexOf(workspace, pane);
            TileGroup group = workspace.groups.get(g);
            int index = group.panes.indexOf(pane);
            group.panes.remove(index);
            if (group.panes.isEmpty()) {
                workspace.groups.remove(g);
            } else {
                if (group.active > index || group.active >= group.panes.size()) group.active--;
                group.active = Math.max(0, group.active);
                if (group.panes.size() == 1) group.mode = TileGroup.Mode.STACK;
                next = group.panes.get(Math.min(index, group.panes.size() - 1));
            }
        }
        pane.pinned = pane.pinned && pane.floating;
        if (!hadFocus) return;
        if (named != null) next = named;
        if (next == null && floatIndex >= 0) next = frontOf(workspace.floats);
        if (next == null) {
            List<TilingPane> unitsAfter = units(workspace);
            if (!unitsAfter.isEmpty() && unit >= 0)
                next = unitsAfter.get(Math.min(unit, unitsAfter.size() - 1));
            else if (!unitsAfter.isEmpty()) next = unitsAfter.get(0);
        }
        workspace.focused = null;
        if (next != null) focusIn(workspace, next);
    }

    /** Told of each pane that joins another's group, for the desktop's log (diag: auto-tabbing). */
    public interface JoinLog {
        void joined(long id, long targetId, @NonNull String mode);
    }

    /** The desktop's {@link JoinLog}; null on copies (a landing preview never logs). */
    @Nullable public JoinLog joinLog;

    private boolean join(long id, long targetId, @NonNull TileGroup.Mode mode, boolean before) {
        if (id == targetId) return false;
        TilingPane pane = pane(id);
        TilingPane target = pane(targetId);
        Place targetPlace = placeOf(targetId);
        if (pane == null || target == null || targetPlace == null || targetPlace.isHome()
            || target.floating || target.minimised) return false;
        TilingWorkspace workspace = workspaces.get(targetPlace.workspaceNumber() - 1);
        // The Display place holds one pane: nothing joins it.
        if (workspace.display) return false;
        TileGroup group = workspace.groups.get(groupIndexOf(workspace, target));
        int joined = group.panes.size() + (group.panes.contains(pane) ? 0 : 1);
        if (mode == TileGroup.Mode.STACK && joined > MAX_STACKED) return false;
        Place from = placeOf(id);
        TilingWorkspace source = from == null || from.isHome() ? null : workspaces.get(from.workspaceNumber() - 1);
        boolean wasFocused = source != null && source.focused == pane;
        // A tab that joins the group in focus is shown, so focus follows it.
        boolean groupHadFocus = workspace.focused != null && group.panes.contains(workspace.focused);
        detach(pane);
        pane.floating = false;
        pane.pinned = false;
        pane.minimised = false;
        group.panes.add(group.panes.indexOf(target) + (before ? 0 : 1), pane);
        group.mode = mode;
        if (wasFocused || workspace.focused == null
            || (mode == TileGroup.Mode.TABS && groupHadFocus)) focusIn(workspace, pane);
        else if (mode == TileGroup.Mode.TABS) group.active = group.panes.indexOf(pane);
        normalize();
        if (joinLog != null) joinLog.joined(id, targetId, mode.key);
        return true;
    }

    /**
     * Focuses pane {@code id} within its own Workspace, its tab shown, without going there: the
     * place in front stays. False on Home or for no such pane.
     */
    public boolean focusInWorkspace(long id) {
        TilingPane pane = pane(id);
        Place place = placeOf(id);
        if (pane == null || place == null || place.isHome()) return false;
        focusIn(workspaces.get(place.workspaceNumber() - 1), pane);
        return true;
    }

    /** Gives Home page {@code page}'s focus to its Float {@code pane}, over its others; null for none. */
    private void focusOnHome(int page, @Nullable TilingPane pane) {
        homeFocus.set(page, pane);
        raise(pane);
    }

    private void focusIn(@NonNull TilingWorkspace workspace, @NonNull TilingPane pane) {
        // Full screen belongs to the pane in focus: focus moving on ends it.
        if (workspace.focused != null && workspace.focused != pane) workspace.focused.fullScreen = false;
        workspace.focused = pane;
        raise(pane);
        int g = groupIndexOf(workspace, pane);
        if (g >= 0) {
            TileGroup group = workspace.groups.get(g);
            group.active = group.panes.indexOf(pane);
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
        moves++;
    }

    /** How often the place in front has changed: going away and coming back counts as two. */
    private int moves;

    public int moves() {
        return moves;
    }

    private boolean sideways(int step) {
        if (current < 0) {
            int page = homePage + step;
            if (page < 0 || page >= homeFloats.size()) return false;
            homePage = page;
            return true;
        }
        TilingWorkspace workspace = workspaces.get(current);
        List<TilingPane> units = units(workspace);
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
            TilingPane focused = workspace.focused;
            int g = focused == null ? -1 : groupIndexOf(workspace, focused);
            // A stacked column's other pane, or a tab group's next tab (leader+Up/Down): the
            // other pane in this tile; past the first or last, the place above or below.
            if (g >= 0) {
                TileGroup group = workspace.groups.get(g);
                int index = group.panes.indexOf(focused) + step;
                if (index >= 0 && index < group.panes.size()) {
                    focusIn(workspace, group.panes.get(index));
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
     * What a sideways step walks: each tile group (landing on its active pane), then each Float;
     * minimised panes are not walked.
     */
    @NonNull
    private static List<TilingPane> units(@NonNull TilingWorkspace workspace) {
        List<TilingPane> units = new ArrayList<>();
        for (TileGroup group : workspace.groups) if (!group.active().minimised) units.add(group.active());
        for (TilingPane pane : workspace.floats) if (!pane.minimised) units.add(pane);
        return units;
    }

    /** Where {@code pane} stands among the walked {@code units}: its group's, or -1 when it is not walked. */
    private static int shownUnitIndexOf(@NonNull TilingWorkspace workspace, @NonNull List<TilingPane> units,
                                        @NonNull TilingPane pane) {
        int g = groupIndexOf(workspace, pane);
        return units.indexOf(g >= 0 ? workspace.groups.get(g).active() : pane);
    }

    private static int unitIndexOf(@NonNull TilingWorkspace workspace, @NonNull TilingPane pane) {
        int g = groupIndexOf(workspace, pane);
        if (g >= 0) return g;
        int f = workspace.floats.indexOf(pane);
        return f < 0 ? -1 : workspace.groups.size() + f;
    }

    private static int groupIndexOf(@NonNull TilingWorkspace workspace, @NonNull TilingPane pane) {
        for (int i = 0; i < workspace.groups.size(); i++)
            if (workspace.groups.get(i).panes.contains(pane)) return i;
        return -1;
    }

    @Nullable
    private static TilingPane findIn(@NonNull List<TilingPane> panes, long id) {
        for (TilingPane pane : panes) if (pane.id() == id) return pane;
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
        if (!workspace.fitPanes) json.put("fitPanes", false);
        if (workspace.focused != null) json.put("focused", workspace.focused.id());
        JSONArray groups = new JSONArray();
        for (TileGroup group : workspace.groups) {
            JSONObject groupJson = new JSONObject();
            groupJson.put("mode", group.mode.key);
            groupJson.put("active", group.active);
            groupJson.put("windows", panesJson(group.panes));
            groups.put(groupJson);
        }
        json.put("groups", groups);
        json.put("floats", panesJson(workspace.floats));
        return json;
    }

    @NonNull
    private static JSONArray panesJson(@NonNull List<TilingPane> panes) throws JSONException {
        JSONArray array = new JSONArray();
        for (TilingPane pane : panes) {
            JSONObject json = new JSONObject();
            json.put("id", pane.id());
            json.put("kind", pane.kind().key);
            if (pane.name != null) json.put("name", pane.name);
            if (pane.workingDirectory != null) json.put("dir", pane.workingDirectory);
            if (pane.appId != null) json.put("appId", pane.appId);
            if (pane.area > 0) json.put("area", pane.area);
            if (pane.pinned) json.put("pinned", true);
            if (pane.minimised) json.put("minimised", true);
            if (pane.maximised) json.put("maximised", true);
            if (pane.floatBox != null) json.put("box", pane.floatBox.toJson());
            if (pane.fullScreen) json.put("fullScreen", true);
            if (pane.swipesToProgram) json.put("swipesToProgram", true);
            if (pane.raised > 0) json.put("raised", pane.raised);
            if (pane.hue >= 0) json.put("hue", pane.hue);
            if (pane.program != null) json.put("program", pane.program.toJson());
            array.put(json);
        }
        return array;
    }

    /** The id a read pane takes for the id it was saved under. */
    private interface IdSource {
        long idFor(long savedId);
    }

    /** One Workspace of the saved form; panes already {@code seen} or unreadable are left out. */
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
        workspace.fitPanes = object.optBoolean("fitPanes", true);
        Map<Long, TilingPane> bySavedId = new HashMap<>();
        JSONArray groupArray = object.optJSONArray("groups");
        for (int g = 0; groupArray != null && g < groupArray.length(); g++) {
            JSONObject groupJson = groupArray.optJSONObject(g);
            if (groupJson == null) continue;
            TileGroup.Mode mode = TileGroup.Mode.fromKey(groupJson.optString("mode", null));
            List<TilingPane> panes = readPanes(groupJson.optJSONArray("windows"), seen, false, ids, bySavedId);
            // A stack holds two at most: an over-full one is split into columns of two.
            int size = mode == TileGroup.Mode.STACK ? MAX_STACKED : Math.max(1, panes.size());
            for (int from = 0; from < panes.size(); from += size) {
                TileGroup group = new TileGroup();
                group.mode = mode;
                group.panes.addAll(panes.subList(from, Math.min(panes.size(), from + size)));
                int active = groupJson.optInt("active", 0) - from;
                group.active = Math.max(0, Math.min(active, group.panes.size() - 1));
                if (group.panes.size() == 1) group.mode = TileGroup.Mode.STACK;
                workspace.groups.add(group);
            }
        }
        workspace.floats.addAll(readPanes(object.optJSONArray("floats"), seen, true, ids, bySavedId));
        workspace.focused = bySavedId.get(object.optLong("focused", NO_PANE));
        if (workspace.focused == null && !workspace.groups.isEmpty())
            workspace.focused = workspace.groups.get(0).active();
        return workspace;
    }

    @NonNull
    private static List<TilingPane> readPanes(@Nullable JSONArray array, @NonNull Set<Long> seen,
                                                  boolean floating, @NonNull IdSource ids,
                                                  @NonNull Map<Long, TilingPane> bySavedId) {
        List<TilingPane> panes = new ArrayList<>();
        for (int i = 0; array != null && i < array.length(); i++) {
            JSONObject json = array.optJSONObject(i);
            if (json == null) continue;
            long savedId = json.optLong("id", NO_PANE);
            PaneKind kind = PaneKind.fromKey(json.optString("kind", null));
            if (savedId <= 0 || kind == null || seen.contains(savedId)) continue;
            String appId = json.has("appId") ? json.optString("appId", null) : null;
            if (kind == PaneKind.LINUX_APP && appId == null) continue;
            seen.add(savedId);
            TilingPane pane = new TilingPane(ids.idFor(savedId), kind,
                json.has("name") ? json.optString("name", null) : null,
                json.has("dir") ? json.optString("dir", null) : null, appId);
            pane.area = Math.max(0, json.optLong("area", 0));
            pane.floating = floating;
            pane.pinned = floating && json.optBoolean("pinned", false);
            pane.minimised = json.optBoolean("minimised", false);
            pane.maximised = !floating && !pane.minimised && json.optBoolean("maximised", false);
            pane.floatBox = FloatGeometry.Box.fromJson(json.optJSONArray("box"));
            pane.fullScreen = json.optBoolean("fullScreen", false);
            pane.swipesToProgram = kind == PaneKind.SHELL && json.optBoolean("swipesToProgram", false);
            pane.raised = floating ? Math.max(0, json.optLong("raised", 0)) : 0;
            int hue = json.optInt("hue", -1);
            pane.hue = hue >= 0 && hue < PaneHues.COUNT ? hue : -1;
            if (kind == PaneKind.SHELL) pane.program = PaneProgram.fromJson(json.optJSONObject("program"));
            panes.add(pane);
            bySavedId.put(savedId, pane);
        }
        return panes;
    }
}
