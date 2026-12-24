package com.termux.app.overview;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.termux.app.tiling.Place;
import com.termux.app.tiling.PlaceMap;
import com.termux.app.tiling.ScrollingLayoutPolicy;
import com.termux.app.tiling.StackAxis;
import com.termux.app.tiling.TileGroup;
import com.termux.app.tiling.TilingStack;
import com.termux.app.tiling.TilingPane;
import com.termux.app.tiling.TilingWorkspace;
import com.termux.app.tiling.PaneKind;
import com.termux.app.tiling.WorkspaceLayout;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * Overview (#430, spec tiling-desktop-2026-11-27, "Overview"): the stack as
 * rows, one for Home and one for every Workspace, top to bottom, each pane a card drawn from its
 * Workspace's layout with its own tile lit (never a picture of it). Pure: it reads a
 * {@link TilingStack}; the view only applies it, and {@link OverviewDropPolicy#stackDrop} reads it
 * to say what a drop does.
 *
 * <p>The Home row lists Home's pages (a tap on one goes to it) and its Floats, from every Home
 * page, and stands for the Home page in
 * front (or last in front): a pane dropped on it becomes a Float of that page (#421;
 * {@link TilingStack#movePane} floats it). The last row is the waiting Workspace, empty: a pane
 * dropped on it starts a new Workspace.
 */
public final class StackOverviewModel {

    /** What runs in each shell now, as its terminal titles it. */
    public interface Titles {
        /** Pane {@code paneId}'s shell title; null or blank for none (and for other kinds). */
        @Nullable String titleOf(long paneId);
    }

    /** No titles: every card shows its pane's own name. */
    public static final Titles NO_TITLES = id -> null;

    /** The names the wall gave Home's pages. */
    public interface PageNames {
        /** Home page {@code page}'s own name (from 0); null or blank for none. */
        @Nullable String nameOf(int page);
    }

    /** No Home page is named. */
    public static final PageNames NO_PAGE_NAMES = page -> null;

    /**
     * One card: on a Workspace laid out in windows, a window and its split panes,
     * standing for the pane focused there (last); else one pane, a Float or one outside every window.
     */
    public static final class Card {
        /** The pane the card stands for: a tap focuses it, a drag carries it. */
        public final long paneId;
        @NonNull public final PaneKind kind;
        /**
         * What the card is called: a terminal's live shell title, else the pane's own short
         * name; null shows its kind's.
         */
        @Nullable public final String name;
        /** A Linux app's id, for its own icon; null for the other kinds. */
        @Nullable public final String appId;
        /** The pane is a Float of its place, not a tile. */
        public final boolean floating;
        /** It is the focused pane of the place in front: the card Overview was opened over. */
        public final boolean front;
        /**
         * The position of its tile group in its Workspace, the same for every pane of a group
         * (tabs, or a stacked column); -1 for a Float.
         */
        public final int group;
        /** Its group shows its panes as tabs. */
        public final boolean tabs;
        /** A window's own split with its pane in front lit; else the Workspace's layout with this pane lit. */
        @NonNull public final CardFacts.Workspace facts;
        /** Every pane the card holds: its window's, tabs included; else the pane alone. */
        @NonNull public final long[] panes;
        /** The window's shape, as the Switcher's map draws it; null for a card of one pane outside every window. */
        @Nullable public final com.termux.app.tiling.Windows.Shape window;

        Card(@NonNull TilingPane pane, @Nullable String title, boolean front, int group,
             boolean tabs, @NonNull CardFacts.Workspace facts) {
            this(pane, title, front, group, tabs, facts, new long[] {pane.id()}, null);
        }

        Card(@NonNull TilingPane pane, @Nullable String title, boolean front, int group,
             boolean tabs, @NonNull CardFacts.Workspace facts, @NonNull long[] panes,
             @Nullable com.termux.app.tiling.Windows.Shape window) {
            this.paneId = pane.id();
            this.kind = pane.kind();
            this.panes = panes;
            this.window = window;
            String name = window != null && window.name != null ? window.name
                : pane.kind() == PaneKind.SHELL && !blank(title) ? title.trim() : pane.name();
            this.name = blank(name) ? null : name.trim();
            this.appId = pane.appId();
            this.floating = pane.isFloat();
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
        /** The place a tap on the row's title goes to, and a drop moves a pane to; Home is its page in front. */
        @NonNull public final Place place;
        /** A Workspace's name; null for none and for Home. */
        @Nullable public final String name;
        /** A Workspace's layout; null for Home. */
        @Nullable public final WorkspaceLayout layout;
        /** The place in front. */
        public final boolean front;
        /** The waiting Workspace at the end, always empty: a pane dropped on it makes a new one. */
        public final boolean waiting;
        /** A pane can be moved here from Overview: every row, Home's as a Float (see the class). */
        public final boolean takesPanes;
        @NonNull public final List<Card> cards;
        /** Home's row: how many pages Home has, each a card a tap goes to (round 3); 0 for a Workspace. */
        public final int homePages;
        /** Home's pages' own names by index, null where a page has none; empty for a Workspace. */
        @NonNull public final List<String> pageNames;
        /**
         * A Workspace's panes laid out as they are, nothing lit: the small picture beside its
         * number (round 5, the prototype's row). Null for Home.
         */
        @Nullable public final CardFacts.Workspace layoutFacts;
        /** The kind of the Workspace's pane in focus (else its first), for the glyph by its number; null when empty or Home. */
        @Nullable public final PaneKind frontKind;
        /** The Display place's row (ADR 0055): named, not numbered, and no pane is moved to it. */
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
            @Nullable CardFacts.Workspace layoutFacts, @Nullable PaneKind frontKind) {
            this(place, name, layout, front, waiting, cards, homePages, layoutFacts, frontKind,
                Collections.<String>emptyList());
        }

        Row(@NonNull Place place, @Nullable String name, @Nullable WorkspaceLayout layout,
            boolean front, boolean waiting, @NonNull List<Card> cards, int homePages,
            @Nullable CardFacts.Workspace layoutFacts, @Nullable PaneKind frontKind,
            @NonNull List<String> pageNames) {
            this(place, name, layout, front, waiting, cards, homePages, layoutFacts, frontKind, pageNames,
                false, place.isHome() ? 0 : place.workspaceNumber());
        }

        Row(@NonNull Place place, @Nullable String name, @Nullable WorkspaceLayout layout,
            boolean front, boolean waiting, @NonNull List<Card> cards, int homePages,
            @Nullable CardFacts.Workspace layoutFacts, @Nullable PaneKind frontKind,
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
            this.takesPanes = !display;
            this.cards = Collections.unmodifiableList(cards);
        }

        public boolean isHome() {
            return place.isHome();
        }

        /** This row with {@code cards} in place of its own (the Switcher's one card per window). */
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
        long focused = stack.focusedPaneId();
        List<Row> rows = new ArrayList<>();
        if (stack.homePageCount() > 0) {
            List<Card> cards = new ArrayList<>();
            List<TilingPane> floats = new ArrayList<>();
            for (int page = 0; page < stack.homePageCount(); page++) floats.addAll(stack.homeFloats(page));
            for (TilingPane pane : floats) {
                boolean front = current.isHome() && pane.id() == focused;
                cards.add(new Card(pane, titles.titleOf(pane.id()), front, -1, false,
                    floatsOnly(floats, pane.id())));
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
                boolean tabs = group.mode() == TileGroup.Mode.TABS && group.panes().size() > 1;
                for (TilingPane pane : group.panes()) {
                    // A pane outside every window (minimised) keeps a card of its own.
                    if (held(cards, pane.id())) continue;
                    cards.add(new Card(pane, titles.titleOf(pane.id()),
                        inFront && pane.id() == focused, g, tabs, schematic(workspace, pane.id())));
                }
            }
            for (TilingPane pane : workspace.floats()) {
                cards.add(new Card(pane, titles.titleOf(pane.id()),
                    inFront && pane.id() == focused, -1, false, schematic(workspace, pane.id())));
            }
            boolean waiting = number == count && workspace.isEmpty();
            TilingPane focusedHere = workspace.focusedPane();
            PaneKind frontKind = focusedHere != null ? focusedHere.kind()
                : cards.isEmpty() ? null : cards.get(0).kind;
            boolean display = workspace.isDisplayPlace();
            rows.add(new Row(place, workspace.name(), workspace.layout(), inFront, waiting, cards, 0,
                display ? null : schematic(workspace, TilingStack.NO_PANE), frontKind,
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
     * A card for each window of {@code workspace} (ADR 0048), left to right: its
     * split as it stands, the pane focused there lit, standing for that pane (else the one focused
     * there last). Empty when the Workspace keeps no windows.
     */
    @NonNull
    private static List<Card> windowCards(@NonNull TilingWorkspace workspace, @NonNull Titles titles,
                                          boolean inFront, long focused) {
        List<Card> cards = new ArrayList<>();
        TilingPane focusedHere = workspace.focusedPane();
        if (focusedHere != null && focusedHere.isMaximised() && !focusedHere.isFloat()) return cards;
        com.termux.app.tiling.Windows.State saved = com.termux.app.tiling.Windows.decode(workspace.layoutState());
        List<long[]> tileIds = com.termux.app.tiling.Windows.tilesOf(workspace);
        if (saved == null || tileIds.isEmpty()) return cards;
        com.termux.app.tiling.Windows.State state = com.termux.app.tiling.Windows.sync(tileIds, saved,
            com.termux.app.tiling.Windows.NONE, SCHEMATIC, workspace.autoTile());
        java.util.Map<Long, long[]> tileOf = new java.util.HashMap<>();
        for (long[] tile : tileIds) tileOf.put(tile[0], tile);
        List<com.termux.app.tiling.Windows.Shape> shapes = com.termux.app.tiling.Windows.shapes(state, SCHEMATIC);
        List<TileGroup> groups = workspace.groups();
        for (int b = 0; b < shapes.size(); b++) {
            com.termux.app.tiling.Windows.Shape shape = shapes.get(b);
            List<Long> panes = new ArrayList<>();
            for (long id : shape.ids) {
                long[] tile = tileOf.get(id);
                if (tile == null) panes.add(id);
                else for (long member : tile) panes.add(member);
            }
            long lit = focusedHere != null && panes.contains(focusedHere.id()) ? focusedHere.id() : shape.lead;
            TilingPane pane = null;
            int group = -1;
            boolean tabs = false;
            for (int g = 0; g < groups.size() && pane == null; g++) {
                for (TilingPane w : groups.get(g).panes()) {
                    if (w.id() != lit) continue;
                    pane = w;
                    group = g;
                    tabs = groups.get(g).mode() == TileGroup.Mode.TABS && groups.get(g).panes().size() > 1;
                }
            }
            if (pane == null) continue;
            long[] ids = new long[panes.size()];
            for (int i = 0; i < ids.length; i++) ids[i] = panes.get(i);
            CardFacts.Node split = windowPicture(state, b, tileOf, lit);
            cards.add(new Card(pane, titles.titleOf(pane.id()), inFront && panes.contains(focused), group, tabs,
                new CardFacts.Workspace(split, Collections.<CardFacts.Floating>emptyList()), ids, shape));
        }
        return cards;
    }

    /** Window {@code window} of {@code state} as a card draws it, the tile holding {@code lit} lit. */
    @Nullable
    private static CardFacts.Node windowPicture(@NonNull com.termux.app.tiling.Windows.State state, int window,
                                                @NonNull java.util.Map<Long, long[]> tileOf, long lit) {
        List<CardFacts.Node> drawn = com.termux.app.tiling.Windows.fold(state,
            new com.termux.app.tiling.Windows.Folder<CardFacts.Node>() {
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
        return window >= 0 && window < drawn.size() ? drawn.get(window) : null;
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

    /** The row holding pane {@code paneId}, or -1. */
    public int rowOf(long paneId) {
        for (int r = 0; r < mRows.size(); r++) {
            for (Card card : mRows.get(r).cards) if (card.holds(paneId)) return r;
        }
        return -1;
    }

    /** Pane {@code paneId}'s card, or null. */
    @Nullable
    public Card card(long paneId) {
        int row = rowOf(paneId);
        if (row < 0) return null;
        for (Card card : mRows.get(row).cards) if (card.holds(paneId)) return card;
        return null;
    }

    /**
     * Row {@code row} of this model as it stands in {@code now}, a later reading of the stack:
     * found by what it holds, never by its number, since Workspaces renumber as one above them
     * empties. Home is Home and the waiting Workspace the waiting one; a Workspace is the row
     * holding most of its panes now. -1 when none of them is left (or {@code row} is none).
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
            for (Card card : was.cards) for (long pane : card.panes) if (now.rowOf(pane) == r) held++;
            if (held > most) {
                most = held;
                best = r;
            }
        }
        return best;
    }

    /** The row of {@code place} (any Home page: Home's), or -1. */
    public int rowAt(@NonNull Place place) {
        for (int r = 0; r < mRows.size(); r++) {
            Place at = mRows.get(r).place;
            if (place.isHome() ? at.isHome() : at.equals(place)) return r;
        }
        return -1;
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
     * {@code workspace}'s layout as a card draws it, pane {@code lit}'s tile (or Float) lit. Every
     * tile group is a column of equal width, a stacked column's panes one over the other. A group of tabs is one tile, lit when any of its
     * tabs is. Floats stand over the tiles, each a step down and right of the last. No text: the
     * panes are blocks. A minimised window is not drawn (its card stays, and a tap on it shows it);
     * a maximised pane in focus fills the picture.
     */
    @NonNull
    public static CardFacts.Workspace schematic(@NonNull TilingWorkspace workspace, long lit) {
        List<TilingPane> floats = new ArrayList<>();
        for (TilingPane pane : workspace.floats()) if (!pane.isMinimised()) floats.add(pane);
        // A maximised pane in focus fills the Workspace, as the desktop shows it (#425).
        TilingPane focused = workspace.focusedPane();
        if (focused != null && focused.isMaximised() && !focused.isMinimised() && !focused.isFloat()) {
            return new CardFacts.Workspace(pane(focused.id() == lit), floating(floats, lit));
        }
        // The windows (ADR 0048), each in its shape at home, side by side in their row.
        com.termux.app.tiling.Windows.State windows = com.termux.app.tiling.Windows.decode(workspace.layoutState());
        List<long[]> tileIds = com.termux.app.tiling.Windows.tilesOf(workspace);
        if (windows != null && !tileIds.isEmpty()) {
            com.termux.app.tiling.Windows.State synced = com.termux.app.tiling.Windows.sync(tileIds, windows,
                com.termux.app.tiling.Windows.NONE, SCHEMATIC,
                workspace.autoTile());
            java.util.Map<Long, long[]> tileOf = new java.util.HashMap<>();
            for (long[] tile : tileIds) tileOf.put(tile[0], tile);
            List<CardFacts.Node> windowsDrawn = com.termux.app.tiling.Windows.fold(synced,
                new com.termux.app.tiling.Windows.Folder<CardFacts.Node>() {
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
            if (!windowsDrawn.isEmpty()) return new CardFacts.Workspace(even(windowsDrawn, true), floating(floats, lit));
        }
        List<CardFacts.Node> tiles = new ArrayList<>();
        for (TileGroup group : workspace.groups()) {
            List<TilingPane> panes = group.panes();
            // A minimised pane stands alone in its group and the desktop draws no column for it.
            if (group.active().isMinimised()) continue;
            if (group.mode() == TileGroup.Mode.TABS || panes.size() < 2) {
                tiles.add(pane(contains(panes, lit)));
                continue;
            }
            List<CardFacts.Node> stacked = new ArrayList<>();
            for (TilingPane pane : panes) stacked.add(pane(pane.id() == lit));
            tiles.add(even(stacked, false));
        }
        CardFacts.Node root = tiles.isEmpty() ? null : even(tiles, true);
        return new CardFacts.Workspace(root, floating(floats, lit));
    }

    /** The room a schematic's windows are laid out in: a phone's, one window wide; its fractions are all a card uses. */
    private static final com.termux.app.tiling.Windows.Metrics SCHEMATIC =
        new com.termux.app.tiling.Windows.Metrics(400f, 800f, 0f, 1f, 0f, 0f);

    /** Only Floats (a Home row's card): {@code floats}, {@code lit}'s lit. */
    @NonNull
    private static CardFacts.Workspace floatsOnly(@NonNull List<TilingPane> floats, long lit) {
        return new CardFacts.Workspace(null, floating(floats, lit));
    }

    @NonNull
    private static List<CardFacts.Floating> floating(@NonNull List<TilingPane> floats, long lit) {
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

    private static boolean contains(@NonNull List<TilingPane> panes, long id) {
        for (TilingPane pane : panes) if (pane.id() == id) return true;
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
