package com.termux.app.tiling;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import org.json.JSONArray;
import org.json.JSONObject;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;

/** Auto is the one layout (ADR 0045): every stored word reads as Auto; a Dwindle Workspace keeps its tabs. */
@RunWith(RobolectricTestRunner.class)
public class WorkspaceLayoutTest {

    @Test
    public void everyStoredWordReadsAsAuto() {
        assertEquals(WorkspaceLayout.AUTO, WorkspaceLayout.fromKey("scrolling"));
        assertEquals(WorkspaceLayout.AUTO, WorkspaceLayout.fromKey("dwindle"));
        assertEquals(WorkspaceLayout.AUTO, WorkspaceLayout.fromKey("auto"));
        assertEquals(WorkspaceLayout.AUTO, WorkspaceLayout.fromKey("spiral"));
        assertEquals(WorkspaceLayout.AUTO, WorkspaceLayout.fromKey(null));
        assertEquals("auto", WorkspaceLayout.AUTO.key);
    }

    @Test
    public void onlyDwindleNeedsAResync() {
        assertTrue(WorkspaceLayout.needsResync("dwindle"));
        assertFalse(WorkspaceLayout.needsResync("scrolling"));
        assertFalse(WorkspaceLayout.needsResync("auto"));
        assertFalse(WorkspaceLayout.needsResync(null));
    }

    /** A stack with a tab group (b, c) and a stack (d over e), saved under {@code word} with a layout state. */
    private static TilingStack saved(String word) throws Exception {
        TilingStack stack = TilingStack.empty(1);
        long a = stack.open(WindowSpec.shell("/home"));
        long b = stack.open(WindowSpec.shell("/home"));
        long c = stack.open(WindowSpec.shell("/home"));
        long d = stack.open(WindowSpec.shell("/home"));
        long e = stack.open(WindowSpec.shell("/home"));
        assertTrue(stack.joinTab(c, b));
        assertTrue(stack.stack(e, d));
        int number = stack.placeOf(a).workspaceNumber();
        stack.setLayoutState(number, "{\"kept\":true}");
        JSONObject json = stack.toJson();
        rename(json, word);
        return TilingStack.fromJson(json);
    }

    /** Sets every "layout" word in the saved form to {@code word}. */
    private static void rename(Object node, String word) throws Exception {
        if (node instanceof JSONObject) {
            JSONObject object = (JSONObject) node;
            if (object.opt("layout") instanceof String) object.put("layout", word);
            JSONArray names = object.names();
            for (int i = 0; names != null && i < names.length(); i++) rename(object.opt(names.getString(i)), word);
        } else if (node instanceof JSONArray) {
            JSONArray array = (JSONArray) node;
            for (int i = 0; i < array.length(); i++) rename(array.opt(i), word);
        }
    }

    private static TilingWorkspace first(TilingStack stack) {
        for (int n = 1; n <= stack.workspaceCount(); n++) if (!stack.workspace(n).isEmpty()) return stack.workspace(n);
        throw new AssertionError("no Workspace with windows");
    }

    @Test
    public void aDwindleWorkspaceKeepsItsTabGroupAndDropsItsTree() throws Exception {
        TilingWorkspace workspace = first(saved("dwindle"));
        assertEquals(WorkspaceLayout.AUTO, workspace.layout());
        assertNull(workspace.layoutState());
        assertEquals(3, workspace.groups().size());
        assertEquals(TileGroup.Mode.TABS, workspace.groups().get(1).mode());
        assertEquals(2, workspace.groups().get(1).windows().size());
        assertEquals(2, workspace.groups().get(2).windows().size());
    }

    @Test
    public void aScrollingWorkspaceLoadsUnchanged() throws Exception {
        TilingWorkspace workspace = first(saved("scrolling"));
        assertEquals("{\"kept\":true}", workspace.layoutState());
        assertEquals(3, workspace.groups().size());
        assertEquals(TileGroup.Mode.TABS, workspace.groups().get(1).mode());
        assertEquals(TileGroup.Mode.STACK, workspace.groups().get(2).mode());
    }

    @Test
    public void aTabGroupGetsAStripOverItsColumnAndItsWindowStandsBelow() throws Exception {
        TilingWorkspace workspace = first(saved("scrolling"));
        ScrollingLayoutPolicy.Viewport v = new ScrollingLayoutPolicy.Viewport(1000f, 2000f, 10f, false);
        ScrollingLayoutPolicy.Layout layout = ScrollingLayoutPolicy.layout(ScrollingColumns.sync(workspace, null, v), v);
        ScrollingColumns.Tabbed tabbed = ScrollingColumns.withTabStrips(workspace, layout, 26f);
        assertEquals(1, tabbed.strips.size());
        ScrollingColumns.TabStrip strip = tabbed.strips.get(0);
        assertEquals(2, strip.windows.length);
        long shown = workspace.groups().get(1).active().id();
        assertEquals(shown, strip.shown);
        for (ScrollingLayoutPolicy.Placement p : tabbed.layout.placements) {
            if (p.windowId == shown) assertEquals(strip.bottom, p.top, 0.01f);
        }
        assertEquals(26f, strip.bottom - strip.top, 0.01f);
    }
}
