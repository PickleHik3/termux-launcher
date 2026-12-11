package com.termux.app.overview;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.termux.app.tiling.Place;
import com.termux.app.tiling.PlaceMap;
import com.termux.app.tiling.ScrollingLayoutPolicy;
import com.termux.app.tiling.StackAxis;
import com.termux.app.tiling.TileGroup;
import com.termux.app.tiling.TilingStack;
import com.termux.app.tiling.TilingWindow;
import com.termux.app.tiling.TilingWorkspace;
import com.termux.app.tiling.WindowKind;
import com.termux.app.tiling.WorkspaceLayout;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * Overview under the Terl switch (#430, spec tiling-desktop-2026-11-27, "Overview"): the stack as
 * rows, one for Home and one for every Workspace, top to bottom, each window a card drawn from its
 * Workspace's layout with its own tile lit (never a picture of it). Pure: it reads a
 * {@link TilingStack}; the view only applies it, and {@link OverviewDropPolicy#stackDrop} reads it
 * to say what a drop does.
 *
 * <p>The Home row lists Home's pages (a tap on one goes to it) and its Floats, from every Home
 * page, and stands for the Home page in
 * front (or last in front): a window dropped on it becomes a Float of that page (#421;
 * {@link TilingStack#moveWindow} floats it). The last row is the waiting Workspace, empty: a window
 * dropped on it starts a new Workspace.
 */
public final class StackOverviewModel {

    /** What runs in each shell now, as its terminal titles it. */
    public interface Titles {
        /** Window {@code windowId}'s shell title; null or blank for none (and for other kinds). */
        @Nullable String titleOf(long windowId);
    }

    /** No titles: every card shows its window's own name. */
    public static final Titles NO_TITLES = id -> null;

    /** The names the wall gave Home's pages. */
    public interface PageNames {
        /** Home page {@code page}'s own name (from 0); null or blank for none. */
        @Nullable String nameOf(int page);
    }

    /** No Home page is named. */
    public static final PageNames NO_PAGE_NAMES = page -> null;

    /**
     * One card: on a Workspace laid out in windows (the code's bays), a window and its split panes,
     * standing for the pane focused there (last); else one pane, a Float or one outside every window.
     */
    public static final class Card {
        /** The pane the card stands for: a tap focuses it, a drag carries it. */
        public final long windowId;
        @NonNull public final WindowKind kind;
        /**
         * What the card is called: a terminal's live shell title, else the window's own short
         * name; null shows its kind's.
         */
        @Nullable public final String name;
        /** A Linux app's id, for its own icon; null for the other kinds. */
        @Nullable public final String appId;
        /** The window is a Float of its place, not a tile. */
        public final boolean floating;
        /** It is the focused window of the place in front: the card Overview was opened over. */
        public final boolean front;
        /**
         * The position of its tile group in its Workspace, the same for every window of a group
         * (tabs, or a stacked column); -1 for a Float.
         */
        public final int group;
        /** Its group shows its windows as tabs. */
        public final boolean tabs;
        /** A window's own split with its pane in front lit; else the Workspace's layout with this pane lit. */
        @NonNull public final CardFacts.Workspace facts;
        /** Every pane the card holds: its window's, tabs included; else the pane alone. */
        @NonNull public final long[] panes;
        /** The window's shape, as the Switcher's map draws it; null for a card of one pane outside every window. */
        @Nullable public final com.termux.app.tiling.Bays.Shape bay;

        Card(@NonNull TilingWindow window, @Nullable String title, boolean front, int group,
             boolean tabs, @NonNull CardFacts.Workspace facts) {
            this(window, title, front, group, tabs, facts, new long[] {window.id()}, null);
        }

        Card(@NonNull TilingWindow window, @Nullable String title, boolean front, int group,
             boolean tabs, @NonNull CardFacts.Workspace facts, @NonNull long[] panes,
             @Nullable com.termux.app.tiling.Bays.Shape bay) {
            this.windowId = window.id();
            this.kind = window.kind();
            this.panes = panes;
            this.bay = bay;
            String name = bay != null && bay.name != null ? bay.name
                : window.kind() == WindowKind.SHELL && !blank(title) ? title.trim() : window.name();
            this.name = blank(name) ? null : name.trim();
            this.appId = window.appId();
            this.floating = window.isFloat();
            this.front = front;
            this.group = group;
            this.tabs = tabs;
            this.facts = facts;
        }

        /** Whether pane {@code id} is one of the card's. */
        public boolean holds(long id) {
            for (long pane : panes) if (pane == id) return true;
            return false;
        }
    }

    /** One place: Home or a Workspace. */
    public static final class Row {
        /** The place a tap on the row's title goes to, and a drop moves a window to; Home is its page in front. */
        @NonNull public final Place place;
        /** A Workspace's name; null for none and for Home. */
        @Nullable public final String name;
        /** A Workspace's layout; null for Home. */
        @Nullable public final WorkspaceLayout layout;
        /** The place in front. */
        public final boolean front;
        /** The waiting Workspace at the end, always empty: a window dropped on it makes a new one. */
        public final boolean waiting;
        /** A window can be moved here from Overview: every row, Home's as a Float (see the class). */
        public final boolean takesWindows;
        @NonNull public final List<Card> cards;
        /** Home's row: how many pages Home has, each a card a tap goes to (round 3); 0 for a Workspace. */
        public final int homePages;
        /** Home's pages' own names by index, null where a page has none; empty for a Workspace. */
        @NonNull public final List<String> pageNames;
        /**
         * A Workspace's windows laid out as they are, nothing lit: the small picture beside its
         * number (round 5, the prototype's row). Null for Home.
         */
        @Nullable public final CardFacts.Workspace layoutFacts;
        /** The kind of the Workspace's window in focus (else its first), for the glyph by its number; null when empty or Home. */
        @Nullable public final WindowKind frontKind;
        /** The Display place's row (ADR 0055): named, not numbered, and no window is moved to it. */
        public final boolean display;
        /** The number a Workspace is shown with ({@link TilingStack#shownNumber}); 0 for Home and the Display place. */
        public final int shownNumber;

        Row(@NonNull Place place, @Nullable String name, @Nullable WorkspaceLayout layout,
            boolean front, boolean waiting, @NonNull List<Card> cards) {
            this(place, name, layout, front, waiting, cards, 0, null, null);
        }

        Row(@NonNull Place place, @Nullable String name, @Nullable WorkspaceLayout layout,
            boolean front, boolean waiting, @NonNull List<Card> cards, int homePages) {
            this(place, name, layout, front, waiting, cards, homePages, null, null);
        }

        Row(@NonNull Place place, @Nullable String name, @Nullable WorkspaceLayout layout,
            boolean front, boolean waiting, @NonNull List<Card> cards, int homePages,
            @Nullable CardFacts.Workspace layoutFacts, @Nullable WindowKind frontKind) {
            this(place, name, layout, front, waiting, cards, homePages, layoutFacts, frontKind,
                Collections.<String>emptyList());
        }

        Row(@NonNull Place place, @Nullable String name, @Nullable WorkspaceLayout layout,
            boolean front, boolean waiting, @NonNull List<Card> cards, int homePages,
            @Nullable CardFacts.Workspace layoutFacts, @Nullable WindowKind frontKind,
            @NonNull List<String> pageNames) {
            this(place, name, layout, front, waiting, cards, homePages, layoutFacts, frontKind, pageNames,
                false, place.isHome() ? 0 : place.workspaceNumber());
        }

        Row(@NonNull Place place, @Nullable String name, @Nullable WorkspaceLayout layout,
            boolean front, boolean waiting, @NonNull List<Card> cards, int homePages,
            @Nullable CardFacts.Workspace layoutFacts, @Nullable WindowKind frontKind,
            @NonNull List<String> pageNames, boolean display, int shownNumber) {
            this.display = display;
            this.shownNumber = shownNumber;
            this.pageNames = Collections.unmodifiableList(pageNames);
            this.layoutFacts = layoutFacts;
            this.frontKind = frontKind;
            this.homePages = Math.max(0, homePages);
            this.place = place;
            this.name = name;
            this.layout = layout;
            this.front = front;
            this.waiting = waiting;
            this.takesWindows = !display;
            this.cards = Collections.unmodifiableList(cards);
        }

        public boolean isHome() {
            return place.isHome();
        }

        /** This row with {@code cards} in place of its own (the Switcher's one card per bay). */
        @NonNull
        public Row withCards(@NonNull List<Card> cards) {
            return new Row(place, name, layout, front, waiting, cards, homePages, layoutFacts, frontKind,
                pageNames, display, shownNumber);
        }
    }

    /** How far each Float of a card stands from the last, as a fraction of the card. */
    static final float FLOAT_STEP = 0.08f;
    /** Where the first Float of a card stands and how big each is, as fractions of the card. */
    static final float FLOAT_START = 0.18f;
    static final float FLOAT_SIZE = 0.5f;

    @NonNull private final List<Row> mRows;
    /** The rows standing on each line, top to bottom ({@link PlaceMap}). */
    @NonNull private final List<List<Integer>> mLines;
    private final boolean mAiPage;
    private final boolean mAiFront;

    private StackOverviewModel(@NonNull List<Row> rows, @NonNull List<List<Integer>> lines, boolean aiPage,
                               boolean aiFront) {
        mRows = Collections.unmodifiableList(rows);
        mLines = Collections.unmodifiableList(lines);
        mAiPage = aiPage;
        mAiFront = aiFront;
    }

    /** The rows of {@code stack}: Home (when it has Home), then every Workspace, top to bottom. */
    @NonNull
    public static StackOverviewModel of(@NonNull TilingStack stack) {
        return of(stack, NO_TITLES);
    }

    /** {@link #of(TilingStack)}, a terminal's card called by its shell's title from {@code titles}. */
    @NonNull
    public static StackOverviewModel of(@NonNull TilingStack stack, @NonNull Titles titles) {
        return of(stack, titles, NO_PAGE_NAMES);
    }

    /** {@link #of(TilingStack, Titles)}, Home's pages called by their own names from {@code pageNames}. */
    @NonNull
    public static StackOverviewModel of(@NonNull TilingStack stack, @NonNull Titles titles,
            @NonNull PageNames pageNames) {
        return of(stack, titles, pageNames, StackAxis.BELOW, false, false);
    }

    /**
     * {@link #of(TilingStack, Titles, PageNames)} laid out as the stack stands ({@link PlaceMap}):
     * by {@code axis}, with the AI page before Home's pages when {@code aiPage} ({@code aiFront}
     * when it is the page in front).
     */
    @NonNull
    public static StackOverviewModel of(@NonNull TilingStack stack, @NonNull Titles titles,
            @NonNull PageNames pageNames, @NonNull StackAxis axis, boolean aiPage, boolean aiFront) {
        Place current = stack.current();
        long focused = stack.focusedWindowId();
        List<Row> rows = new ArrayList<>();
        if (stack.homePageCount() > 0) {
            List<Card> cards = new ArrayList<>();
            List<TilingWindow> floats = new ArrayList<>();
            for (int page = 0; page < stack.homePageCount(); page++) floats.addAll(stack.homeFloats(page));
            for (TilingWindow window : floats) {
                boolean front = current.isHome() && window.id() == focused;
                cards.add(new Card(window, titles.titleOf(window.id()), front, -1, false,
                    floatsOnly(floats, window.id())));
            }
            int page = Math.max(0, Math.min(stack.homePage(), stack.homePageCount() - 1));
            List<String> names = new ArrayList<>();
            for (int i = 0; i < stack.homePageCount(); i++) {
                String named = pageNames.nameOf(i);
                names.add(named == null || named.trim().isEmpty() ? null : named);
            }
            rows.add(new Row(Place.home(page), null, null, current.isHome(), false, cards,
                stack.homePageCount(), null, null, names));
        }
        int count = stack.workspaceCount();
        for (int number = 1; number <= count; number++) {
            TilingWorkspace workspace = stack.workspace(number);
            if (workspace == null) continue;
            Place place = Place.workspace(number);
            boolean inFront = place.equals(current);
            List<Card> cards = windowCards(workspace, titles, inFront, focused);
            List<TileGroup> groups = workspace.groups();
            for (int g = 0; g < groups.size(); g++) {
                TileGroup group = groups.get(g);
                boolean tabs = group.mode() == TileGroup.Mode.TABS && group.windows().size() > 1;
                for (TilingWindow window : group.windows()) {
                    // A pane outside every window (minimised) keeps a card of its own.
                    if (held(cards, window.id())) continue;
                    cards.add(new Card(window, titles.titleOf(window.id()),
                        inFront && window.id() == focused, g, tabs, schematic(workspace, window.id())));
                }
            }
            for (TilingWindow window : workspace.floats()) {
                cards.add(new Card(window, titles.titleOf(window.id()),
                    inFront && window.id() == focused, -1, false, schematic(workspace, window.id())));
            }
            boolean waiting = number == count && workspace.isEmpty();
            TilingWindow focusedHere = workspace.focusedWindow();
            WindowKind frontKind = focusedHere != null ? focusedHere.kind()
                : cards.isEmpty() ? null : cards.get(0).kind;
            boolean display = workspace.isDisplayPlace();
            rows.add(new Row(place, workspace.name(), workspace.layout(), inFront, waiting, cards, 0,
                display ? null : schematic(workspace, TilingStack.NO_WINDOW), frontKind,
                Collections.<String>emptyList(), display, stack.shownNumber(number)));
        }
        boolean hasHome = stack.homePageCount() > 0;
        PlaceMap map = PlaceMap.of(stack.homePageCount(), count, aiPage, axis);
        List<List<Integer>> lines = new ArrayList<>();
        for (List<PlaceMap.Stop> line : map.lines()) {
            List<Integer> held = new ArrayList<>();
            for (PlaceMap.Stop stop : line) {
                int row = stop.kind == PlaceMap.Kind.WORKSPACE ? stop.number - 1 + (hasHome ? 1 : 0)
                    : hasHome ? 0 : -1;
                if (row >= 0 && row < rows.size() && !held.contains(row)) held.add(row);
            }
            if (!held.isEmpty()) lines.add(Collections.unmodifiableList(held));
        }
        boolean ai = aiPage && hasHome;
        return new StackOverviewModel(rows, lines, ai, ai && aiFront && current.isHome());
    }

    /**
     * A card for each window of {@code workspace} (ADR 0048, the code's bays), left to right: its
     * split as it stands, the pane focused there lit, standing for that pane (else the one focused
     * there last). Empty when the Workspace keeps no windows.
     */
    @NonNull
    private static List<Card> windowCards(@NonNull TilingWorkspace workspace, @NonNull Titles titles,
                                          boolean inFront, long focused) {
        List<Card> cards = new ArrayList<>();
        TilingWindow focusedHere = workspace.focusedWindow();
        if (focusedHere != null && focusedHere.isMaximised() && !focusedHere.isFloat()) return cards;
        com.termux.app.tiling.Bays.State saved = com.termux.app.tiling.Bays.decode(workspace.layoutState());
        List<long[]> tileIds = com.termux.app.tiling.Bays.tilesOf(workspace);
        if (saved == null || tileIds.isEmpty()) return cards;
        com.termux.app.tiling.Bays.State state = com.termux.app.tiling.Bays.sync(tileIds, saved,
            com.termux.app.tiling.Bays.NONE, SCHEMATIC, workspace.autoTile());
        java.util.Map<Long, long[]> tileOf = new java.util.HashMap<>();
        for (long[] tile : tileIds) tileOf.put(tile[0], tile);
        List<com.termux.app.tiling.Bays.Shape> shapes = com.termux.app.tiling.Bays.shapes(state, SCHEMATIC);
        List<TileGroup> groups = workspace.groups();
        for (int b = 0; b < shapes.size(); b++) {
            com.termux.app.tiling.Bays.Shape shape = shapes.get(b);
            List<Long> panes = new ArrayList<>();
            for (long id : shape.ids) {
                long[] tile = tileOf.get(id);
                if (tile == null) panes.add(id);
                else for (long member : tile) panes.add(member);
            }
            long lit = focusedHere != null && panes.contains(focusedHere.id()) ? focusedHere.id() : shape.lead;
            TilingWindow window = null;
            int group = -1;
            boolean tabs = false;
            for (int g = 0; g < groups.size() && window == null; g++) {
                for (TilingWindow w : groups.get(g).windows()) {
                    if (w.id() != lit) continue;
                    window = w;
                    group = g;
                    tabs = groups.get(g).mode() == TileGroup.Mode.TABS && groups.get(g).windows().size() > 1;
                }
            }
            if (window == null) continue;
            long[] ids = new long[panes.size()];
            for (int i = 0; i < ids.length; i++) ids[i] = panes.get(i);
            CardFacts.Node split = windowPicture(state, b, tileOf, lit);
            cards.add(new Card(window, titles.titleOf(window.id()), inFront && panes.contains(focused), group, tabs,
                new CardFacts.Workspace(split, Collections.<CardFacts.Floating>emptyList()), ids, shape));
        }
        return cards;
    }

    /** Window {@code bay} of {@code state} as a card draws it, the tile holding {@code lit} lit. */
    @Nullable
    private static CardFacts.Node windowPicture(@NonNull com.termux.app.tiling.Bays.State state, int bay,
                                                @NonNull java.util.Map<Long, long[]> tileOf, long lit) {
        List<CardFacts.Node> drawn = com.termux.app.tiling.Bays.fold(state,
            new com.termux.app.tiling.Bays.Folder<CardFacts.Node>() {
                @NonNull @Override public CardFacts.Node leaf(long id) {
                    long[] tile = tileOf.get(id);
                    boolean on = id == lit;
                    if (tile != null) for (long member : tile) on |= member == lit;
                    return pane(on);
                }
                @NonNull @Override public CardFacts.Node split(boolean sideBySide, float share,
                                                              @NonNull CardFacts.Node first,
                                                              @NonNull CardFacts.Node second) {
                    return new CardFacts.Split(sideBySide, share, 1f - share, first, second);
                }
            });
        return bay >= 0 && bay < drawn.size() ? drawn.get(bay) : null;
    }

    private static boolean held(@NonNull List<Card> cards, long id) {
        for (Card card : cards) if (card.holds(id)) return true;
        return false;
    }

    /**
     * The rows standing on each line, top to bottom ({@link PlaceMap}): one row a line, but Beside
     * Home, where Workspace 1 shares Home's.
     */
    @NonNull
    public List<List<Integer>> lines() {
        return mLines;
    }

    /** Whether the AI page stands before Home's pages. */
    public boolean aiPage() {
        return mAiPage;
    }

    /** Whether the AI page is the page in front. */
    public boolean aiFront() {
        return mAiFront;
    }

    /** The rows, top to bottom. */
    @NonNull
    public List<Row> rows() {
        return mRows;
    }

    /** The row holding window {@code windowId}, or -1. */
    public int rowOf(long windowId) {
        for (int r = 0; r < mRows.size(); r++) {
            for (Card card : mRows.get(r).cards) if (card.holds(windowId)) return r;
        }
        return -1;
    }

    /** Window {@code windowId}'s card, or null. */
    @Nullable
    public Card card(long windowId) {
        int row = rowOf(windowId);
        if (row < 0) return null;
        for (Card card : mRows.get(row).cards) if (card.holds(windowId)) return card;
        return null;
    }

    /**
     * Row {@code row} of this model as it stands in {@code now}, a later reading of the stack:
     * found by what it holds, never by its number, since Workspaces renumber as one above them
     * empties. Home is Home and the waiting Workspace the waiting one; a Workspace is the row
     * holding most of its windows now. -1 when none of them is left (or {@code row} is none).
     */
    public int rowIn(@NonNull StackOverviewModel now, int row) {
        if (row < 0 || row >= mRows.size()) return -1;
        Row was = mRows.get(row);
        List<Row> rows = now.rows();
        for (int r = 0; r < rows.size(); r++) {
            if (was.isHome() && rows.get(r).isHome()) return r;
            if (was.waiting && rows.get(r).waiting) return r;
            if (was.display && rows.get(r).display) return r;
        }
        int best = -1;
        int most = 0;
        for (int r = 0; r < rows.size(); r++) {
            if (rows.get(r).isHome()) continue;
            int held = 0;
            for (Card card : was.cards) if (now.rowOf(card.windowId) == r) held++;
            if (held > most) {
                most = held;
                best = r;
            }
        }
        return best;
    }

    /** The row of the place in front, or -1. */
    public int frontRow() {
        for (int r = 0; r < mRows.size(); r++) if (mRows.get(r).front) return r;
        return -1;
    }

    // ---- the card's picture ----------------------------------------------------------------------

    /** The room a Dwindle tree is laid out in for a card: a portrait phone's shape, any unit. */
    static final float ROOM_WIDTH = 1000f;
    static final float ROOM_HEIGHT = 1600f;

    /**
     * {@code workspace}'s layout as a card draws it, window {@code lit}'s tile (or Float) lit. Every
     * tile group is a column of equal width, a stacked column's windows one over the other. A group of tabs is one tile, lit when any of its
     * tabs is. Floats stand over the tiles, each a step down and right of the last. No text: the
     * panes are blocks. A minimised window is not drawn (its card stays, and a tap on it shows it);
     * a maximised window in focus fills the picture.
     */
    @NonNull
    public static CardFacts.Workspace schematic(@NonNull TilingWorkspace workspace, long lit) {
        List<TilingWindow> floats = new ArrayList<>();
        for (TilingWindow window : workspace.floats()) if (!window.isMinimised()) floats.add(window);
        // A maximised window in focus fills the Workspace, as the desktop shows it (#425).
        TilingWindow focused = workspace.focusedWindow();
        if (focused != null && focused.isMaximised() && !focused.isMinimised() && !focused.isFloat()) {
            return new CardFacts.Workspace(pane(focused.id() == lit), floating(floats, lit));
        }
        // The bays (ADR 0048), each in its shape at home, side by side in their row.
        com.termux.app.tiling.Bays.State bays = com.termux.app.tiling.Bays.decode(workspace.layoutState());
        List<long[]> tileIds = com.termux.app.tiling.Bays.tilesOf(workspace);
        if (bays != null && !tileIds.isEmpty()) {
            com.termux.app.tiling.Bays.State synced = com.termux.app.tiling.Bays.sync(tileIds, bays,
                com.termux.app.tiling.Bays.NONE, SCHEMATIC,
                workspace.autoTile());
            java.util.Map<Long, long[]> tileOf = new java.util.HashMap<>();
            for (long[] tile : tileIds) tileOf.put(tile[0], tile);
            List<CardFacts.Node> baysDrawn = com.termux.app.tiling.Bays.fold(synced,
                new com.termux.app.tiling.Bays.Folder<CardFacts.Node>() {
                    @NonNull @Override public CardFacts.Node leaf(long id) {
                        long[] tile = tileOf.get(id);
                        boolean on = false;
                        if (tile != null) for (long member : tile) on |= member == lit;
                        return pane(on);
                    }
                    @NonNull @Override public CardFacts.Node split(boolean sideBySide, float share,
                                                                  @NonNull CardFacts.Node first,
                                                                  @NonNull CardFacts.Node second) {
                        return new CardFacts.Split(sideBySide, share, 1f - share, first, second);
                    }
                });
            if (!baysDrawn.isEmpty()) return new CardFacts.Workspace(even(baysDrawn, true), floating(floats, lit));
        }
        List<CardFacts.Node> tiles = new ArrayList<>();
        for (TileGroup group : workspace.groups()) {
            List<TilingWindow> windows = group.windows();
            // A minimised window stands alone in its group and the desktop draws no column for it.
            if (group.active().isMinimised()) continue;
            if (group.mode() == TileGroup.Mode.TABS || windows.size() < 2) {
                tiles.add(pane(contains(windows, lit)));
                continue;
            }
            List<CardFacts.Node> stacked = new ArrayList<>();
            for (TilingWindow window : windows) stacked.add(pane(window.id() == lit));
            tiles.add(even(stacked, false));
        }
        CardFacts.Node root = tiles.isEmpty() ? null : even(tiles, true);
        return new CardFacts.Workspace(root, floating(floats, lit));
    }

    /** The room a schematic's bays are laid out in: a phone's, one bay wide; its fractions are all a card uses. */
    private static final com.termux.app.tiling.Bays.Metrics SCHEMATIC =
        new com.termux.app.tiling.Bays.Metrics(400f, 800f, 0f, 1f, 0f, 0f);

    /** Only Floats (a Home row's card): {@code floats}, {@code lit}'s lit. */
    @NonNull
    private static CardFacts.Workspace floatsOnly(@NonNull List<TilingWindow> floats, long lit) {
        return new CardFacts.Workspace(null, floating(floats, lit));
    }

    @NonNull
    private static List<CardFacts.Floating> floating(@NonNull List<TilingWindow> floats, long lit) {
        List<CardFacts.Floating> out = new ArrayList<>(floats.size());
        for (int i = 0; i < floats.size(); i++) {
            // A cascade that stays on the card however many there are.
            float at = FLOAT_START + FLOAT_STEP * (i % 4);
            out.add(new CardFacts.Floating(pane(floats.get(i).id() == lit), at, at,
                at + FLOAT_SIZE, at + FLOAT_SIZE));
        }
        return out;
    }

    @NonNull
    private static CardFacts.Pane pane(boolean lit) {
        return new CardFacts.Pane(false, lit, null);
    }

    private static boolean contains(@NonNull List<TilingWindow> windows, long id) {
        for (TilingWindow window : windows) if (window.id() == id) return true;
        return false;
    }

    /** {@code nodes} sharing the room evenly, side by side or stacked. */
    @NonNull
    private static CardFacts.Node even(@NonNull List<CardFacts.Node> nodes, boolean sideBySide) {
        CardFacts.Node node = nodes.get(nodes.size() - 1);
        for (int i = nodes.size() - 2; i >= 0; i--) {
            int after = nodes.size() - 1 - i;
            node = new CardFacts.Split(sideBySide, 1f, after, nodes.get(i), node);
        }
        return node;
    }

    private static boolean blank(@Nullable String text) {
        return text == null || text.trim().isEmpty();
    }
}
