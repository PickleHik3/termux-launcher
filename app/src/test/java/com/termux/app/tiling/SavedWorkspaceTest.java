package com.termux.app.tiling;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

import java.util.Arrays;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/** A saved Workspace (#431): taken from a stack, written, read back and loaded into another stack. */
public class SavedWorkspaceTest {

    private static final ScrollingLayoutPolicy.Viewport VIEWPORT =
        new ScrollingLayoutPolicy.Viewport(1000f, 2000f, 8f, false);

    @Test
    public void aWorkspaceRoundTripsThroughItsTextIntoAnotherStack() {
        TilingStack source = TilingStack.empty(1);
        long shell = source.openIn(Place.workspace(1), PaneSpec.shell("/proj"), false);
        long app = source.openIn(Place.workspace(1), PaneSpec.linuxApp("org.gimp", "GIMP"), false);
        long floating = source.openIn(Place.workspace(1), PaneSpec.shell("/tmp"), true);
        Map<Long, String> keys = new HashMap<>();
        keys.put(app, "gimp");
        keys.put(shell, "not a Linux window");

        SavedWorkspace saved = SavedWorkspace.decode(SavedWorkspace.of(source, 1, keys).encode());
        assertNotNull(saved);
        assertFalse(saved.openAtStart());
        assertEquals(3, saved.paneCount());

        TilingStack target = TilingStack.firstStart(1, "/home");
        SavedWorkspace.Loaded loaded = saved.loadInto(target, "dev");

        assertNotNull(loaded);
        assertEquals(2, loaded.number);
        TilingWorkspace workspace = target.workspace(2);
        assertEquals("dev", workspace.name());
        assertEquals(3, workspace.panes().size());
        TilingPane newShell = target.pane(loaded.ids.get(shell));
        assertEquals(PaneKind.SHELL, newShell.kind());
        assertEquals("/proj", newShell.workingDirectory());
        assertTrue(target.pane(loaded.ids.get(floating)).isFloat());
        assertEquals(1, loaded.linux.size());
        SavedWorkspace.Relaunch relaunch = loaded.linux.get(0);
        assertEquals((long) loaded.ids.get(app), relaunch.paneId);
        assertEquals("org.gimp", relaunch.appId);
        assertEquals("gimp", relaunch.key);
        assertEquals("the front stays", Place.home(0), target.current());
    }

    @Test
    public void anEmptyOrMissingWorkspaceIsNothingToSave() {
        TilingStack stack = TilingStack.empty(1);
        assertNull(SavedWorkspace.of(stack, 1, Collections.emptyMap()));
        assertNull(SavedWorkspace.of(stack, 4, Collections.emptyMap()));
    }

    @Test
    public void openAtStartIsKeptWithTheDocument() {
        SavedWorkspace saved = SavedWorkspace.of(oneShell(), 1, Collections.emptyMap()).withOpenAtStart(true);

        assertTrue(SavedWorkspace.decode(saved.encode()).openAtStart());
        assertFalse(saved.withOpenAtStart(false).openAtStart());
    }

    @Test
    public void eachSaveHasItsOwnIdAndALoadMarksItsWorkspaceWithIt() {
        TilingStack source = oneShell();
        SavedWorkspace first = SavedWorkspace.of(source, 1, Collections.emptyMap());
        SavedWorkspace second = SavedWorkspace.of(source, 1, Collections.emptyMap());
        assertNotNull(first.id());
        assertFalse(first.id().equals(second.id()));
        assertEquals(first.id(), SavedWorkspace.decode(first.encode()).id());
        assertEquals("Open at start keeps the id", first.id(), first.withOpenAtStart(true).id());

        TilingStack target = TilingStack.firstStart(1, "/home");
        SavedWorkspace.Loaded loaded = first.loadInto(target, "dev");

        assertEquals(first.id(), target.workspace(loaded.number).savedId());
        SavedWorkspace again = SavedWorkspace.of(target, loaded.number, Collections.emptyMap());
        assertFalse("a save of a loaded Workspace is a new one", first.id().equals(again.id()));
        assertFalse("the Workspace's own mark is not saved", again.encode().contains("savedId"));
    }

    @Test
    public void unknownFieldsSurviveAndANewerVersionIsNotRead() throws Exception {
        org.json.JSONObject json = new org.json.JSONObject(
            SavedWorkspace.of(oneShell(), 1, Collections.emptyMap()).encode());
        json.put("later", "kept");
        SavedWorkspace read = SavedWorkspace.decode(json.toString());

        assertEquals("kept", new org.json.JSONObject(read.withOpenAtStart(true).encode()).getString("later"));

        json.put("version", 2);
        assertNull("a newer form is not read, so it is never written back older",
            SavedWorkspace.decode(json.toString()));
    }

    @Test
    public void unreadableTextIsNull() {
        assertNull(SavedWorkspace.decode(null));
        assertNull(SavedWorkspace.decode(""));
        assertNull(SavedWorkspace.decode("not json"));
        assertNull(SavedWorkspace.decode("{\"version\":1}"));
        assertNull("a Workspace with no window it can read",
            SavedWorkspace.decode("{\"workspace\":{\"groups\":[{\"windows\":[{\"id\":1,\"kind\":\"what\"}]}]}}"));
    }

    @Test
    public void windowsFollowTheirPanesToTheirNewIds() {
        TilingStack source = TilingStack.empty(0);
        long a = source.openIn(Place.workspace(1), PaneSpec.shell("/a"), false);
        long b = source.openIn(Place.workspace(1), PaneSpec.shell("/b"), false);
        Windows.Metrics m = new Windows.Metrics(VIEWPORT.width, VIEWPORT.height, VIEWPORT.gap, 1f, 0f, 0f);
        Windows.State state = Windows.sync(Windows.tilesOf(source.workspace(1)), null, b, m);
        state = Windows.withSize(state, a, 1f / 3f, m);
        source.setLayoutState(1, Windows.encode(state));

        TilingStack target = TilingStack.firstStart(0, "/home");
        SavedWorkspace.Loaded loaded = SavedWorkspace.of(source, 1, Collections.emptyMap()).loadInto(target, null);

        Windows.State restored = Windows.decode(target.workspace(loaded.number).layoutState());
        assertNotNull(restored);
        assertEquals(1, restored.windows.size());
        long[] panes = restored.windows.get(0).panes();
        assertEquals((long) loaded.ids.get(a), panes[0]);
        assertEquals((long) loaded.ids.get(b), panes[1]);
        Windows.Arranged arranged = Windows.arrange(restored, m);
        assertEquals((VIEWPORT.height - VIEWPORT.gap) / 3f, arranged.placed.get(0).bottom, 0.01f);
    }

    @Test
    public void aDisplayTheStackHasAlreadyAndAnyAssistantAreLeftOut() {
        TilingStack source = TilingStack.empty(0);
        source.openIn(Place.workspace(1), PaneSpec.shell("/a"), false);
        long display = source.openIn(Place.workspace(1), PaneSpec.display(), false);
        long assistant = source.openIn(Place.workspace(1), PaneSpec.assistant(), false);
        SavedWorkspace saved = SavedWorkspace.of(source, 1, Collections.emptyMap());

        TilingStack withDisplay = TilingStack.firstStart(0, "/home");
        withDisplay.openIn(Place.workspace(1), PaneSpec.display(), false);
        SavedWorkspace.Loaded loaded = saved.loadInto(withDisplay, null);

        List<TilingPane> panes = withDisplay.workspace(loaded.number).panes();
        assertEquals(1, panes.size());
        assertFalse(loaded.ids.containsKey(display));
        // The Assistant is the AI page now (ADR 0043), never a window of a Workspace.
        assertFalse(loaded.ids.containsKey(assistant));
        assertNull(withDisplay.firstOfKind(PaneKind.ASSISTANT));
    }

    @Test
    public void aWorkspaceOfOnlyPanesTheStackHasLoadsNothing() {
        TilingStack source = TilingStack.empty(0);
        source.openIn(Place.workspace(1), PaneSpec.display(), false);
        SavedWorkspace saved = SavedWorkspace.of(source, 1, Collections.emptyMap());
        TilingStack target = TilingStack.empty(0);
        target.openIn(Place.workspace(1), PaneSpec.display(), false);

        assertNull(saved.loadInto(target, "x"));
        assertEquals(2, target.workspaceCount());
    }

    @Test
    public void itsPreviewIsTheWorkspaceAlone() {
        SavedWorkspace saved = SavedWorkspace.of(oneShell(), 1, Collections.emptyMap());

        TilingWorkspace preview = saved.preview();

        assertNotNull(preview);
        assertEquals(1, preview.panes().size());
    }

    private static TilingStack oneShell() {
        TilingStack stack = TilingStack.empty(0);
        stack.openIn(Place.workspace(1), PaneSpec.shell("/x"), false);
        return stack;
    }
}
