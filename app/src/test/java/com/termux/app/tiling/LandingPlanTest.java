package com.termux.app.tiling;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;

import com.termux.app.tiling.navigation.NavigationDrop;

import org.junit.Test;

import java.util.ArrayList;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;

/**
 * The landing frame's parity (spec landing-frame "Carry: what the frame shows"): for every kind of
 * drop the frame {@link LandingPlan} predicts is the frame the real drop ({@link PaneDrop}) lays
 * out, and the panes it says give way stand where the drop puts them. The prediction changes
 * neither the stack nor its windows.
 */
public class LandingPlanTest {

    private static final PaneSpec SHELL = PaneSpec.shell("/home");
    private static final Windows.Metrics PHONE = new Windows.Metrics(400f, 800f, 8f, 1f, 0f, 0f);
    private static final Windows.Metrics WIDE = new Windows.Metrics(1600f, 700f, 8f, 1f, 0f, 0f);
    private static final float CATCH = 28f;

    /** A desktop of Workspace 1 with {@code panes} shells, the first {@code tabbed} of them one tab group. */
    private static final class Desk {
        final TilingStack stack = TilingStack.empty(1);
        final Map<TilingWorkspace, Windows.State> book = new IdentityHashMap<>();
        final long[] ids;
        final Windows.Metrics metrics;

        Desk(int panes, int tabbed, Windows.Metrics metrics) {
            this.metrics = metrics;
            stack.goTo(Place.workspace(1));
            ids = new long[panes];
            for (int i = 0; i < panes; i++) {
                ids[i] = stack.open(SHELL);
                layOut();
            }
            for (int i = 1; i < tabbed; i++) stack.joinTab(ids[i], ids[0]);
            stack.focusPane(ids[panes - 1]);
            layOut();
        }

        /** As the desktop renders: every Workspace's windows brought up to its tiles and kept. */
        void layOut() {
            Map<TilingWorkspace, Windows.State> next = new IdentityHashMap<>();
            for (int n = 1; n <= stack.workspaceCount(); n++) {
                TilingWorkspace workspace = stack.workspace(n);
                if (workspace != null) next.put(workspace, PaneDrop.windowsOf(workspace, book, metrics));
            }
            book.clear();
            book.putAll(next);
        }

        List<NavigationDrop.Tile> tiles(int level) {
            List<NavigationDrop.Tile> out = new ArrayList<>();
            TilingWorkspace workspace = stack.workspace(level);
            for (Windows.Placed p : Windows.arrange(PaneDrop.windowsOf(workspace, book, metrics), metrics).placed) {
                out.add(new NavigationDrop.Tile(p.id, p.window, p.left, p.top, p.right, p.bottom));
            }
            return out;
        }

        NavigationDrop.Tile tile(long id) {
            for (NavigationDrop.Tile t : tiles(1)) if (t.paneId == id) return t;
            throw new AssertionError("no tile " + id);
        }

        NavigationDrop.Drop at(long carried, float x, float y) {
            return NavigationDrop.at(tiles(1), carried, x, y, CATCH, new float[] {0f, 0f, metrics.width, metrics.height});
        }
    }

    /** The real drop on {@code real}, the plan on {@code twin} (built the same): the frames agree. */
    private static LandingPlan.Landing assertParity(Desk real, Desk twin, long carried, boolean fromHeader,
                                                    boolean whole, int level, NavigationDrop.Drop drop, int slot) {
        return assertParity(real, twin, ShownLayout.Room.down(real.metrics), carried, fromHeader, whole, level, drop,
            slot);
    }

    /** As above, the pages shown in {@code room}: the frame is the one the page shows after the drop. */
    private static LandingPlan.Landing assertParity(Desk real, Desk twin, ShownLayout.Room room, long carried,
                                                    boolean fromHeader, boolean whole, int level,
                                                    NavigationDrop.Drop drop, int slot) {
        String before = twin.stack.toJson().toString();
        Map<TilingWorkspace, Windows.State> bookBefore = new IdentityHashMap<>(twin.book);
        LandingPlan.Landing landing = LandingPlan.plan(twin.stack, twin.book, twin.metrics, room, carried, fromHeader,
            whole, level, drop, slot);
        assertEquals("the plan leaves the stack as it was", before, twin.stack.toJson().toString());
        assertEquals("the plan leaves the bays as they were", bookBefore, twin.book);

        boolean changed = fromHeader
            ? PaneDrop.dropFromHeader(real.stack, real.book, real.metrics, carried, whole, level, drop, slot)
            : PaneDrop.dropPane(real.stack, real.book, real.metrics, carried, level, drop);
        if (!changed) {
            assertTrue("no change is home", landing.home);
            return landing;
        }
        if (!fromHeader) real.stack.focusPane(carried);
        real.layOut();
        assertFalse(landing.home);
        Place place = real.stack.placeOf(carried);
        assertEquals(place.workspaceNumber(), landing.level);
        List<LandingPlan.Frame> laid = LandingPlan.frames(real.stack, landing.level, real.book, real.metrics, room);
        long tile = PaneDrop.shownTabOf(real.stack, carried);
        assertNotNull(landing.frame);
        assertFrame(find(laid, tile), landing.frame);
        for (LandingPlan.Frame giving : landing.giving) assertFrame(find(laid, giving.id), giving);
        return landing;
    }

    private static LandingPlan.Frame find(List<LandingPlan.Frame> frames, long id) {
        for (LandingPlan.Frame f : frames) if (f.id == id) return f;
        throw new AssertionError("not laid out: " + id);
    }

    private static void assertFrame(LandingPlan.Frame expected, LandingPlan.Frame actual) {
        assertEquals(expected.id, actual.id);
        assertEquals(expected.left, actual.left, 0.001f);
        assertEquals(expected.top, actual.top, 0.001f);
        assertEquals(expected.right, actual.right, 0.001f);
        assertEquals(expected.bottom, actual.bottom, 0.001f);
    }

    @Test
    public void everySideOfAWindowLandsWhereTheDropLaysItOut() {
        for (NavigationDrop.Side side : NavigationDrop.Side.values()) {
            for (Windows.Metrics metrics : new Windows.Metrics[] {PHONE, WIDE}) {
                Desk real = new Desk(3, 0, metrics);
                Desk twin = new Desk(3, 0, metrics);
                long carried = real.ids[2];
                long target = real.ids[0];
                NavigationDrop.Tile t = real.tile(target);
                float cx = (t.left + t.right) / 2f;
                float cy = (t.top + t.bottom) / 2f;
                float x = side == NavigationDrop.Side.LEFT ? t.left + 40f : side == NavigationDrop.Side.RIGHT ? t.right - 40f : cx;
                float y = side == NavigationDrop.Side.TOP ? t.top + 2f : side == NavigationDrop.Side.BOTTOM ? t.bottom - 2f : cy;
                NavigationDrop.Drop drop = real.at(carried, x, y);
                assertEquals(NavigationDrop.Type.SIDE, drop.type);
                assertEquals(side, drop.side);
                LandingPlan.Landing landing = assertParity(real, twin, carried, false, false, 1, drop, -1);
                assertFalse(landing.isTab());
                assertFalse("the target gives way", landing.giving.isEmpty());
            }
        }
    }

    @Test
    public void aGapAndTheRowsEndLandAsTheNewWindow() {
        Desk real = new Desk(4, 0, PHONE);
        Desk twin = new Desk(4, 0, PHONE);
        long carried = real.ids[0];
        NavigationDrop.Drop end = NavigationDrop.pastEnd(real.tiles(1), carried, true, CATCH,
            new float[] {0f, 0f, PHONE.width, PHONE.height});
        assertEquals(NavigationDrop.Type.COLUMN, end.type);
        assertParity(real, twin, carried, false, false, 1, end, -1);

        Desk realGap = new Desk(5, 0, WIDE);
        Desk twinGap = new Desk(5, 0, WIDE);
        float gapX = -1f;
        for (NavigationDrop.Tile t : realGap.tiles(1)) if (t.column == 0) gapX = Math.max(gapX, t.right + WIDE.gap / 2f);
        NavigationDrop.Drop gap = realGap.at(realGap.ids[0], gapX, WIDE.height / 2f);
        assertEquals(NavigationDrop.Type.COLUMN, gap.type);
        assertParity(realGap, twinGap, realGap.ids[0], false, false, 1, gap, -1);
    }

    @Test
    public void aCentreJoinsAsATabInTheTargetsTile() {
        Desk real = new Desk(3, 0, PHONE);
        Desk twin = new Desk(3, 0, PHONE);
        long carried = real.ids[2];
        NavigationDrop.Tile t = real.tile(real.ids[0]);
        NavigationDrop.Drop drop = real.at(carried, (t.left + t.right) / 2f, (t.top + t.bottom) / 2f);
        assertEquals(NavigationDrop.Type.TAB, drop.type);
        LandingPlan.Landing landing = assertParity(real, twin, carried, false, false, 1, drop, -1);
        assertTrue(landing.isTab());
        assertEquals(2, landing.tabCount);
    }

    @Test
    public void aTabRowDropGoesInAtItsSlot() {
        Desk real = new Desk(4, 3, PHONE);
        Desk twin = new Desk(4, 3, PHONE);
        long group = real.ids[0];
        // The group's last tab moved before its first: a reorder.
        List<TilingPane> tabs = PaneDrop.groupOf(real.stack, group);
        assertEquals(3, tabs.size());
        long carried = tabs.get(tabs.size() - 1).id();
        NavigationDrop.Tile t = real.tile(PaneDrop.shownTabOf(real.stack, group));
        NavigationDrop.Drop drop = NavigationDrop.tabOn(t.paneId, t.left, t.top, t.right, t.bottom);
        LandingPlan.Landing landing = assertParity(real, twin, carried, true, false, 1, drop, 0);
        assertTrue(landing.isTab());
        assertEquals(0, landing.tabIndex);
        assertEquals(3, landing.tabCount);
    }

    @Test
    public void aTabLeavingItsGroupForASideLandsAsAWindowOfItsOwn() {
        Desk real = new Desk(3, 2, PHONE);
        Desk twin = new Desk(3, 2, PHONE);
        long carried = real.ids[1];
        NavigationDrop.Tile t = real.tile(real.ids[2]);
        NavigationDrop.Drop drop = real.at(carried, (t.left + t.right) / 2f, t.bottom - 2f);
        assertEquals(NavigationDrop.Type.SIDE, drop.type);
        LandingPlan.Landing landing = assertParity(real, twin, carried, false, false, 1, drop, -1);
        assertFalse(landing.isTab());
    }

    @Test
    public void anEmptyPlaceTakesItAsItsFirst() {
        Desk real = new Desk(2, 0, PHONE);
        Desk twin = new Desk(2, 0, PHONE);
        int empty = real.stack.workspaceCount();
        NavigationDrop.Drop drop = NavigationDrop.at(new ArrayList<NavigationDrop.Tile>(), real.ids[0], 10f, 10f, CATCH,
            new float[] {0f, 0f, PHONE.width, PHONE.height});
        LandingPlan.Landing landing = assertParity(real, twin, real.ids[0], false, false, empty, drop, -1);
        assertEquals(empty, landing.level);
    }

    @Test
    public void nowhereToLandIsHome() {
        Desk desk = new Desk(2, 0, PHONE);
        long carried = desk.ids[1];
        NavigationDrop.Tile own = desk.tile(carried);
        NavigationDrop.Drop drop = desk.at(carried, (own.left + own.right) / 2f, (own.top + own.bottom) / 2f);
        assertEquals(NavigationDrop.Type.NONE, drop.type);
        assertTrue(LandingPlan.plan(desk.stack, desk.book, PHONE, carried, false, false, 1, drop, -1).home);
        assertTrue(LandingPlan.plan(desk.stack, desk.book, PHONE, carried, false, false, 1, null, -1).home);
    }

    @Test
    public void emptyingSourceKeepsPreviewOnDestinationPage() {
        Desk real = new Desk(3, 0, PHONE);
        Desk twin = new Desk(3, 0, PHONE);
        // Workspace 1 keeps one pane; the other two stand on Workspace 2.
        for (Desk desk : new Desk[] {real, twin}) {
            assertTrue(desk.stack.movePane(desk.ids[1], Place.workspace(2)));
            assertTrue(desk.stack.movePane(desk.ids[2], Place.workspace(2)));
            desk.layOut();
        }
        long carried = real.ids[0];
        assertEquals(Place.workspace(1), real.stack.placeOf(carried));
        List<NavigationDrop.Tile> two = real.tiles(2);
        NavigationDrop.Tile target = null;
        for (NavigationDrop.Tile t : two) if (t.paneId == real.ids[1]) target = t;
        assertNotNull(target);
        NavigationDrop.Drop drop = NavigationDrop.at(two, carried, (target.left + target.right) / 2f,
            target.bottom - 2f, CATCH, new float[] {0f, 0f, PHONE.width, PHONE.height});
        assertEquals(NavigationDrop.Type.SIDE, drop.type);

        LandingPlan.Landing landing = assertParity(real, twin, carried, false, false, 2, drop, -1);
        assertEquals("drawn on the destination's page as it stands now", 2, landing.page);
        assertEquals("the emptied Workspace went: the destination is Workspace 1 after", 1, landing.level);
        // Given against the destination before the drop: the target shrinks, the pane beside it keeps its frame.
        List<LandingPlan.Frame> was = LandingPlan.frames(twin.stack, 2, twin.book, PHONE,
            ShownLayout.Room.down(PHONE));
        boolean targetGives = false;
        for (LandingPlan.Frame g : landing.giving) {
            if (g.id == real.ids[1]) targetGives = true;
            boolean moved = true;
            for (LandingPlan.Frame w : was) if (w.id == g.id && w.sameBox(g)) moved = false;
            assertTrue("only windows that move are giving", moved);
        }
        assertTrue(targetGives);
    }

    @Test
    public void wholeGroupSideAndWindowDropsPreviewTile() {
        for (boolean window : new boolean[] {false, true}) {
            Desk real = new Desk(3, 2, WIDE);
            Desk twin = new Desk(3, 2, WIDE);
            long carried = real.ids[0];
            assertEquals(2, PaneDrop.groupOf(real.stack, carried).size());
            NavigationDrop.Tile t = real.tile(real.ids[2]);
            NavigationDrop.Drop drop = window
                ? NavigationDrop.pastEnd(real.tiles(1), carried, true, CATCH, new float[] {0f, 0f, WIDE.width, WIDE.height})
                : real.at(carried, (t.left + t.right) / 2f, t.bottom - 2f);
            assertEquals(window ? NavigationDrop.Type.COLUMN : NavigationDrop.Type.SIDE, drop.type);
            LandingPlan.Landing landing = assertParity(real, twin, carried, true, true, 1, drop, -1);
            assertFalse("a group let go beside a tile lands as a tile", landing.isTab());
            assertEquals("every tab kept", 2, PaneDrop.groupOf(real.stack, carried).size());
        }
    }

    @Test
    public void theKeyboardsShortenAndFoldAndAMaximisedPaneGiveTheShownFrame() {
        float visible = PHONE.height / 2f;
        ShownLayout.Room shorten = new ShownLayout.Room(KeyboardFold.Mode.SHORTEN, PHONE.width, PHONE.width,
            PHONE.height, visible, PHONE.gap, 1f, false, PHONE.width, PHONE.height);
        ShownLayout.Room fold = new ShownLayout.Room(KeyboardFold.Mode.FOLD, PHONE.width, PHONE.width,
            PHONE.height, visible, PHONE.gap, 1f, false, PHONE.width, PHONE.height);
        for (ShownLayout.Room room : new ShownLayout.Room[] {shorten, fold}) {
            Desk real = new Desk(3, 0, PHONE);
            Desk twin = new Desk(3, 0, PHONE);
            long carried = real.ids[2];
            NavigationDrop.Tile t = real.tile(real.ids[0]);
            NavigationDrop.Drop drop = real.at(carried, (t.left + t.right) / 2f, t.bottom - 2f);
            LandingPlan.Landing landing = assertParity(real, twin, room, carried, false, false, 1, drop, -1);
            assertNotNull(landing.frame);
            assertTrue("the frame ends above the keyboard", landing.frame.bottom <= visible + 0.5f);
            if (room == fold) {
                // Folded, the focused (dropped) pane takes the whole room above the keyboard.
                assertEquals(0f, landing.frame.top, 0.5f);
                assertEquals(PHONE.width, landing.frame.right - landing.frame.left, 0.5f);
                assertTrue("the others fold away: nothing gives way on screen", landing.giving.isEmpty());
            }
        }

        Desk real = new Desk(3, 0, PHONE);
        Desk twin = new Desk(3, 0, PHONE);
        long carried = real.ids[2];
        for (Desk desk : new Desk[] {real, twin}) assertTrue(desk.stack.setMaximised(carried, true));
        NavigationDrop.Tile t = real.tile(real.ids[0]);
        NavigationDrop.Drop drop = real.at(carried, (t.left + t.right) / 2f, t.bottom - 2f);
        LandingPlan.Landing landing = assertParity(real, twin, carried, false, false, 1, drop, -1);
        assertNotNull(landing.frame);
        assertEquals("maximised, it fills the room", PHONE.width, landing.frame.right - landing.frame.left, 0.5f);
        assertEquals(PHONE.height, landing.frame.bottom - landing.frame.top, 0.5f);
    }

    /**
     * 12-17: the landing frame stopped at the keyboard's fold or shortening; the page then stood a
     * bare window's pane edge to edge (folded) or kept its reach under the top row (shortened), so a
     * drop into a bare window with the keyboard up flew to a frame the page did not draw.
     */
    @Test
    public void aBareWindowOverTheKeyboardLandsWhereThePageDrawsIt() {
        Windows.Metrics bare = PHONE.withBare(8f, 40f, 8f, 8f);
        float visible = PHONE.height / 2f;
        ShownLayout.Room shorten = new ShownLayout.Room(KeyboardFold.Mode.SHORTEN, PHONE.width, PHONE.width,
            PHONE.height, visible, PHONE.gap, 1f, false, PHONE.width, PHONE.height);
        ShownLayout.Room fold = new ShownLayout.Room(KeyboardFold.Mode.FOLD, PHONE.width, PHONE.width,
            PHONE.height, visible, PHONE.gap, 1f, false, PHONE.width, PHONE.height);
        Desk desk = new Desk(2, 0, bare);
        long focused = desk.ids[1];
        // Each pane a window of its own: both bare.
        TilingWorkspace workspace = desk.stack.workspace(1);
        desk.book.put(workspace, Windows.newWindowBeside(desk.book.get(workspace), desk.ids[0], focused, false, bare));
        assertEquals(2, PaneDrop.windowsOf(workspace, desk.book, bare).windows.size());
        for (ShownLayout.Room room : new ShownLayout.Room[] {shorten, fold}) {
            LandingPlan.Frame f = find(LandingPlan.frames(desk.stack, 1, desk.book, bare, room), focused);
            assertEquals(room.keyboardMode + ": under the top row", -40f, f.top, 0.5f);
            assertTrue(room.keyboardMode + ": above the keyboard", f.bottom <= visible + 0.5f);
        }
        LandingPlan.Frame folded = find(LandingPlan.frames(desk.stack, 1, desk.book, bare, fold), focused);
        assertEquals("folded, edge to edge", PHONE.width + 16f, folded.right - folded.left, 0.5f);
    }

    /** 12-26: folded, a pane split with others stands as bare as one alone. */
    @Test
    public void aSplitPaneFoldedLandsEdgeToEdge() {
        Windows.Metrics bare = PHONE.withBare(8f, 40f, 8f, 8f);
        ShownLayout.Room fold = new ShownLayout.Room(KeyboardFold.Mode.FOLD, PHONE.width, PHONE.width,
            PHONE.height, PHONE.height, PHONE.gap, 1f, false, PHONE.width, PHONE.height,
            new KeyboardFold.Reserve(0f, 0f, 30f), 0f);
        Desk desk = new Desk(2, 0, bare);
        assertEquals("one window", 1, PaneDrop.windowsOf(desk.stack.workspace(1), desk.book, bare).windows.size());
        long front = PaneDrop.windowsOf(desk.stack.workspace(1), desk.book, bare).focused;
        LandingPlan.Frame f = find(LandingPlan.frames(desk.stack, 1, desk.book, bare, fold), front);
        assertEquals("edge to edge", PHONE.width + 16f, f.right - f.left, 0.5f);
        assertEquals("under the top row", -40f, f.top, 0.5f);
        assertEquals("under the capsules", PHONE.height, f.bottom, 0.5f);
        Windows.Metrics framed = PHONE.withBare(8f, 40f, 8f, 8f, id -> id == front);
        f = find(LandingPlan.frames(desk.stack, 1, desk.book, framed, fold), front);
        assertEquals("one that keeps its frame ends above them", PHONE.height - 30f, f.bottom, 0.5f);
    }

    @Test
    public void aTabJoinSaysWhichTabIsShownAfter() {
        Desk real = new Desk(4, 3, PHONE);
        Desk twin = new Desk(4, 3, PHONE);
        long group = real.ids[0];
        long shown = PaneDrop.shownTabOf(real.stack, group);
        List<TilingPane> tabs = PaneDrop.groupOf(real.stack, group);
        // An inactive tab reordered to the front: the shown tab stays shown.
        long carried = tabs.get(0).id() == shown ? tabs.get(1).id() : tabs.get(0).id();
        NavigationDrop.Tile t = real.tile(shown);
        NavigationDrop.Drop drop = NavigationDrop.tabOn(t.paneId, t.left, t.top, t.right, t.bottom);
        LandingPlan.Landing landing = assertParity(real, twin, carried, true, false, 1, drop, 3);
        assertTrue(landing.isTab());
        assertEquals(1, landing.tabSpan);
        List<TilingPane> after = PaneDrop.groupOf(real.stack, group);
        assertEquals(after.get(landing.tabIndex).id(), carried);
        assertEquals(PaneDrop.shownTabOf(real.stack, group), after.get(landing.tabSelected).id());
    }

    @Test
    public void noChangeAndCannotShowAreToldApart() {
        Desk desk = new Desk(3, 0, PHONE);
        long carried = desk.ids[2];
        NavigationDrop.Tile t = desk.tile(desk.ids[0]);
        NavigationDrop.Drop side = desk.at(carried, t.left + 40f, (t.top + t.bottom) / 2f);
        assertEquals(NavigationDrop.Type.SIDE, side.type);

        // A drop that lands and can be shown has a frame.
        LandingPlan.Landing shown = LandingPlan.plan(desk.stack, desk.book, desk.metrics, carried, false, false, 1,
            side, -1);
        assertFalse(shown.home);
        assertFalse(shown.isNoChange());

        // No drop at all: nothing changes, the pill flies home.
        LandingPlan.Landing none = LandingPlan.plan(desk.stack, desk.book, desk.metrics, carried, false, false, 1,
            null, -1);
        assertTrue(none.home);
        assertTrue(none.isNoChange());

        // The plan that cannot show a drop that still runs is home for the frame, not for the pill.
        assertTrue(LandingPlan.Landing.UNSHOWN.home);
        assertFalse(LandingPlan.Landing.UNSHOWN.isNoChange());
        assertTrue(LandingPlan.Landing.HOME.isNoChange());
    }
}
