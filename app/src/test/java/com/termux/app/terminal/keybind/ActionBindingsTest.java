package com.termux.app.terminal.keybind;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import com.termux.app.leader.Leader;
import com.termux.app.leader.LeaderChord;
import com.termux.app.terminal.TerminalKeyBindingResolver.Hint;

import org.junit.Test;

import java.util.Arrays;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** The bindings page's decisions: how a binding reads, and what a captured key would do. */
public class ActionBindingsTest {

    private static final Map<String, Hint> NONE = Collections.emptyMap();

    private static Map<String, Hint> held(String stroke, String tool, String label) {
        Map<String, Hint> map = new LinkedHashMap<>();
        map.put(stroke, new Hint(tool, label));
        return map;
    }

    private static Leader custom(String spec) {
        return Leader.custom(LeaderChord.parse(spec).chord);
    }

    @Test
    public void aBindingReadsUnderTheTrmxKey() {
        assertEquals("Trmx key + P", ActionBindings.display(Leader.TRMX_KEY, "ctrl+alt+p", "Trmx key"));
        assertEquals("Trmx key + Shift+P", ActionBindings.display(Leader.TRMX_KEY, "ctrl+alt+shift+p", "Trmx key"));
    }

    @Test
    public void aBindingReadsUnderCtrlAltAndCustom() {
        assertEquals("Ctrl+Alt + V", ActionBindings.display(Leader.CTRL_ALT, "ctrl+alt+v", "Trmx key"));
        assertEquals("Ctrl+B + V", ActionBindings.display(custom("ctrl+b"), "ctrl+alt+v", "Trmx key"));
        assertEquals("Ctrl+Shift + Left", ActionBindings.display(custom("ctrl+shift"), "ctrl+alt+left", "Trmx key"));
    }

    @Test
    public void aStrokeOutsideTheLeaderReadsAsItself() {
        assertEquals("Ctrl+Z", ActionBindings.display(Leader.TRMX_KEY, "ctrl+z", "Trmx key"));
    }

    @Test
    public void aPressedKeyIsStoredAfterTheLeader() {
        assertEquals("ctrl+alt+p", ActionBindings.storedFor("p"));
        assertEquals("ctrl+alt+shift+p", ActionBindings.storedFor("shift+p"));
        assertNull(ActionBindings.storedFor("ctrl+p"));
        assertNull(ActionBindings.storedFor("alt+p"));
        assertNull(ActionBindings.storedFor(""));
        assertNull(ActionBindings.storedFor(null));
    }

    @Test
    public void aFreeKeyIsFree() {
        assertEquals(ActionBindings.Decision.Kind.FREE,
            ActionBindings.decide(Leader.TRMX_KEY, "ctrl+alt+p", "a.tool", NONE, NONE).kind);
    }

    @Test
    public void theActionsOwnKeyIsNoChange() {
        assertEquals(ActionBindings.Decision.Kind.UNCHANGED,
            ActionBindings.decide(Leader.TRMX_KEY, "ctrl+alt+p", "a.tool",
                held("ctrl+alt+p", "a.tool", null), NONE).kind);
    }

    @Test
    public void anotherActionsKeyIsAClashNamingIt() {
        ActionBindings.Decision decision = ActionBindings.decide(Leader.TRMX_KEY, "ctrl+alt+p",
            "a.tool", held("ctrl+alt+p", "b.tool", null), NONE);
        assertEquals(ActionBindings.Decision.Kind.CLASH, decision.kind);
        assertEquals("b.tool", decision.holder.toolName);
    }

    @Test
    public void aLabelledBindingOfTheSameToolIsAClash() {
        // app.launch bound to an app is not the action "Launch app" with nothing to launch.
        assertEquals(ActionBindings.Decision.Kind.CLASH, ActionBindings.decide(Leader.TRMX_KEY,
            "ctrl+alt+p", "a.tool", held("ctrl+alt+p", "a.tool", "Notes"), NONE).kind);
    }

    @Test
    public void aStrokeTheLeaderTypesAsAnotherBindingIsAClash() {
        // Under Ctrl+Shift, leader+X is typed Ctrl+Shift+X, which a plain binding may hold.
        ActionBindings.Decision decision = ActionBindings.decide(custom("ctrl+shift"),
            "ctrl+alt+x", "a.tool", NONE, held("ctrl+shift+x", "b.tool", null));
        assertEquals(ActionBindings.Decision.Kind.CLASH, decision.kind);
    }

    @Test
    public void keysAndroidTakesAreRefusedWithAReason() {
        // Ctrl+Alt+Tab is not Android's app switch; Alt+Tab, Alt the only modifier, is.
        assertEquals(ActionBindings.Decision.Kind.FREE, ActionBindings.decide(Leader.CTRL_ALT,
            "ctrl+alt+tab", "a.tool", NONE, NONE).kind);
        assertTrue(com.termux.app.leader.LeaderChord.reservationOfTyped("alt+tab").contains("Alt+Tab"));
        assertEquals(ActionBindings.Decision.Kind.REFUSED, ActionBindings.decide(Leader.TRMX_KEY,
            "ctrl+alt+space", "a.tool", NONE, NONE).kind);
        // Under a prefix leader the key is typed bare, so Space is fine.
        assertEquals(ActionBindings.Decision.Kind.FREE, ActionBindings.decide(custom("ctrl+b"),
            "ctrl+alt+space", "a.tool", NONE, NONE).kind);
    }

    @Test
    public void rowsListEveryActionWithItsChords() {
        List<ActionBindings.Action> actions = Arrays.asList(
            new ActionBindings.Action("a.tool", "Alpha"), new ActionBindings.Action("b.tool", "Beta"));
        Map<String, Hint> holders = new LinkedHashMap<>();
        holders.put("ctrl+alt+a", new Hint("a.tool", null));
        holders.put("ctrl+alt+x", new Hint("a.tool", null));
        holders.put("ctrl+alt+n", new Hint("a.tool", "Notes"));
        List<ActionBindings.Row> rows = ActionBindings.rows(actions, holders);
        assertEquals(2, rows.size());
        assertEquals(Arrays.asList("ctrl+alt+a", "ctrl+alt+x"), rows.get(0).strokes);
        assertEquals("ctrl+alt+a", rows.get(0).stroke());
        assertNull(rows.get(1).stroke());
    }

    @Test
    public void movingAnActionFreesItsOtherChords() {
        Map<String, Hint> byStored = new LinkedHashMap<>();
        byStored.put("ctrl+alt+v", new Hint("pane.split_vertical", null));
        ActionBindings.Decision decision = ActionBindings.decide(Leader.TRMX_KEY, "ctrl+alt+q",
            "pane.split_vertical", byStored, NONE);
        assertEquals(Collections.singletonList("ctrl+alt+v"), ActionBindings.strokesToFree(
            "pane.split_vertical", "ctrl+alt+q", decision, byStored));
    }

    @Test
    public void replacingATypedClashFreesTheOtherActionsTypedStroke() {
        Map<String, Hint> byTyped = held("ctrl+shift+x", "b.tool", null);
        ActionBindings.Decision decision = ActionBindings.decide(custom("ctrl+shift"),
            "ctrl+alt+x", "a.tool", NONE, byTyped);
        assertEquals("ctrl+shift+x", decision.typedStroke);
        assertEquals(Collections.singletonList("ctrl+shift+x"), ActionBindings.strokesToFree(
            "a.tool", "ctrl+alt+x", decision, NONE));
    }

    @Test
    public void everyPickerKeyIsAStrokeTokenTheResolverKnows() {
        List<ActionBindings.PickerKey> keys = ActionBindings.pickerKeys();
        assertTrue(keys.size() > 60);
        for (ActionBindings.PickerKey key : keys)
            assertTrue(key.token, com.termux.app.leader.KeyTokens.keyCodeForToken(key.token) != null);
    }
}
