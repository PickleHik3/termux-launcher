package com.termux.app.things;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

import java.util.Arrays;
import java.util.List;

/** The thing model: selection, hit test, path, the bar's names and the list. */
public class ThingModelTest {

    private static Thing.Box box(int l, int t, int r, int b) {
        return new Thing.Box(l, t, r, b);
    }

    // ------------------------------------------------------------ selection

    @Test public void aTapSelectsAloneAndAHoldAddsWithTheNewestPrimary() {
        Selection selection = new Selection();
        assertTrue(selection.select("a"));
        assertFalse("the same thing again changes nothing", selection.select("a"));
        assertTrue(selection.add("b"));
        assertEquals(Arrays.asList("a", "b"), selection.ids());
        assertEquals("b", selection.primary());
        assertTrue("adding an older one makes it the newest", selection.add("a"));
        assertEquals(Arrays.asList("b", "a"), selection.ids());
        assertTrue(selection.select("c"));
        assertEquals(Arrays.asList("c"), selection.ids());
        assertTrue(selection.clear());
        assertFalse(selection.clear());
        assertNull(selection.primary());
    }

    @Test public void theVersionMovesOnlyOnAChange() {
        Selection selection = new Selection();
        int before = selection.version();
        selection.select("a");
        int once = selection.version();
        selection.select("a");
        selection.remove("zz");
        assertTrue(once > before);
        assertEquals(once, selection.version());
    }

    @Test public void widgetIdsCarryTheirAppWidgetId() {
        assertEquals("widget:42", ThingIds.widget(42));
        assertEquals(42, ThingIds.widgetId("widget:42", -1));
        assertEquals(-1, ThingIds.widgetId("dock", -1));
        assertEquals(-1, ThingIds.widgetId("widget:x", -1));
    }

    // ------------------------------------------------------------ hit test

    @Test public void aPressGoesToTheSmallestThingAcrossProviders() {
        ThingRegistry registry = new ThingRegistry();
        registry.register(new FakeProvider().add("dock", null, "Dock", box(0, 800, 400, 900)));
        registry.register(new FakeProvider().add("dock:esc", "dock", "Esc", box(10, 810, 60, 860)));
        ThingRegistry.Hit hit = registry.hitTest(20, 820, new Selection());
        assertEquals("dock:esc", hit.thing.id);
        assertEquals("dock", registry.hitTest(200, 820, new Selection()).thing.id);
        assertNull("no provider answers: not edit mode's", registry.hitTest(200, 100, new Selection()));
    }

    @Test public void aSelectedThingsHandleWinsOverTheThingUnderIt() {
        FakeProvider widgets = new FakeProvider()
            .add("widget:1", "home", "Clock", box(0, 0, 200, 200))
            .handle("widget:1", "RIGHT", box(190, 80, 230, 120));
        ThingRegistry registry = new ThingRegistry();
        registry.register(widgets);
        assertNull("a handle shows only on a selected thing",
            registry.hitTest(195, 100, new Selection()).handle);
        Selection selection = new Selection();
        selection.select("widget:1");
        ThingRegistry.Hit hit = registry.hitTest(195, 100, selection);
        assertEquals("RIGHT", hit.handle.handle);
        assertEquals("widget:1", hit.thing.id);
    }

    @Test public void thePathRunsFromTheTopAndSurvivesALoop() {
        ThingRegistry registry = new ThingRegistry();
        registry.register(new FakeProvider().add("home", null, "Home 1", null)
            .add("widget:1", "home", "Clock", box(0, 0, 10, 10))
            .add("x", "y", "X", null).add("y", "x", "Y", null));
        assertEquals("[Home 1, Clock]", labels(registry.path("widget:1")));
        assertTrue(registry.path("nope").isEmpty());
        assertTrue("a loop is cut", registry.path("x").size() <= ThingRegistry.MAX_DEPTH);
    }

    // ------------------------------------------------------------ the bar's path

    private static final BarPath.Words WORDS = count -> count + " selected";

    @Test public void theBarNamesThePathAndTheLastNameOpensTheList() {
        ThingRegistry registry = new ThingRegistry();
        registry.register(new FakeProvider().add("dock", "home", "Dock", null)
            .add("dock:esc", "dock", "Esc", null).add("home", null, "Home 1", null));
        Selection selection = new Selection();
        selection.select("dock:esc");
        List<BarPath.Segment> path = BarPath.of(registry, selection, "home", "Edit", WORDS);
        assertEquals("[Home 1, Dock, Esc]", path.toString());
        assertFalse(path.get(1).last);
        assertEquals("a parent's name selects it", "dock", path.get(1).thingId);
        assertTrue(path.get(2).last);
        assertEquals("Home 1 › Dock › Esc", BarPath.spoken(path, " › "));
    }

    @Test public void withNothingSelectedTheBarNamesThePlace() {
        ThingRegistry registry = new ThingRegistry();
        registry.register(new FakeProvider().add("home", null, "Home 1", null));
        List<BarPath.Segment> path = BarPath.of(registry, new Selection(), "home", "Edit", WORDS);
        assertEquals(1, path.size());
        assertEquals("Home 1", path.get(0).label);
        assertTrue(path.get(0).last);
        assertEquals("Edit", BarPath.of(new ThingRegistry(), new Selection(), null, "Edit", WORDS)
            .get(0).label);
    }

    @Test public void severalSelectedNameTheCount() {
        ThingRegistry registry = new ThingRegistry();
        registry.register(new FakeProvider().add("home", null, "Home 1", null)
            .add("widget:1", "home", "Clock", null).add("widget:2", "home", "Note", null));
        Selection selection = new Selection();
        selection.select("widget:1");
        selection.add("widget:2");
        assertEquals("[Home 1, 2 selected]", BarPath.of(registry, selection, "home", "Edit", WORDS).toString());
    }

    // ------------------------------------------------------------ the list

    @Test public void theListPutsThisScreenFirstAndSearchesNamesAndParents() {
        List<Thing> all = Arrays.asList(
            new Thing("global", "global", null, "Global look", null),
            new Thing("home", "home", null, "Home 1", () -> box(0, 0, 10, 10)),
            new Thing("widget:1", "widget", "home", "Clock", () -> box(0, 0, 5, 5)),
            new Thing("keyboard", "keyboard", null, "Keyboard", null),
            new Thing("widget:1", "widget", "home", "Clock again", null));
        ThingList list = ThingList.of(all, null);
        assertEquals("[home, widget:1]", list.onScreen.toString());
        assertEquals("[global, keyboard]", list.everywhere.toString());
        assertEquals("[widget:1]", ThingList.of(all, " CLO ").onScreen.toString());
        ThingList byParent = ThingList.of(all, "home");
        assertEquals("a parent's name finds its things", "[home, widget:1]", byParent.onScreen.toString());
        assertTrue(ThingList.of(all, "nothing like it").isEmpty());
    }

    private static String labels(List<Thing> things) {
        StringBuilder text = new StringBuilder("[");
        for (Thing thing : things) {
            if (text.length() > 1) text.append(", ");
            text.append(thing.label);
        }
        return text.append(']').toString();
    }
}
