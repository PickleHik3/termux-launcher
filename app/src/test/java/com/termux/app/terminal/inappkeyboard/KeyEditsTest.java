package com.termux.app.terminal.inappkeyboard;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertSame;
import static org.junit.Assert.assertTrue;

import android.app.Application;
import android.content.res.Resources;

import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;

import juloo.keyboard2.KeyValue;
import juloo.keyboard2.KeyboardData;

/**
 * The user's edits to keys, as the keyboard shows them: an edit follows its key into every
 * layout, a cleared slot is empty, and a stored edit reads back the same.
 */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 28, application = Application.class)
public class KeyEditsTest {

    @Rule public TemporaryFolder home = new TemporaryFolder();

    private final Resources resources = RuntimeEnvironment.getApplication().getResources();

    private KeyboardData layout(String choice, KeyEdits edits) {
        KeyboardData data = InAppKeyboardLayoutSource.load(resources, home.getRoot(), null,
            InAppKeyboardLayoutSource.textLayoutOptions("", edits.stored()), choice, null);
        assertNotNull(choice, data);
        return data;
    }

    private static KeyboardData.Key keyNamed(KeyboardData data, String identity) {
        for (KeyboardData.Row row : data.rows)
            for (KeyboardData.Key key : row.keys)
                if (identity.equals(KeyEdits.identityOf(key))) return key;
        throw new AssertionError("no key " + identity);
    }

    private static String identity(KeyboardData data, String letter) {
        for (KeyboardData.Row row : data.rows)
            for (KeyboardData.Key key : row.keys)
                if (key.keys[0] != null && letter.equals(key.keys[0].getString()))
                    return KeyEdits.identityOf(key);
        throw new AssertionError("no key " + letter);
    }

    @Test
    public void anEditFollowsItsKeyIntoEveryLayout() {
        String r = identity(layout("qwerty", KeyEdits.NONE), "r");
        KeyEdits edits = KeyEdits.NONE.with(r, 7, KeyEdits.toolKey("pane.split"));
        for (String choice : new String[] {"qwerty", "dvorak", "colemak"}) {
            KeyValue swipe = keyNamed(layout(choice, edits), r).keys[7];
            assertNotNull(choice, swipe);
            assertEquals(choice, KeyValue.Kind.Launcher_tool, swipe.getKind());
            assertEquals(choice, "pane.split", swipe.getLauncherTool().toolId);
        }
    }

    @Test
    public void theTapCanBeEditedAndTheKeyIsStillFoundByWhatItWas() {
        KeyboardData shipped = layout("qwerty", KeyEdits.NONE);
        String q = identity(shipped, "q");
        KeyboardData edited = layout("qwerty", KeyEdits.NONE.with(q, 0, "esc"));
        KeyboardData.Key key = keyNamed(edited, q);
        assertEquals(KeyValue.getKeyByName("esc"), key.keys[0]);
    }

    @Test
    public void aKeyWithAnEditedTapIsStillFoundInTheSplitKeyboard() {
        KeyboardData shipped = layout("qwerty", KeyEdits.NONE);
        String q = identity(shipped, "q");
        String r = identity(shipped, "r");
        KeyEdits edits = KeyEdits.NONE.with(q, 0, "esc").with(r, 0, KeyEdits.NOTHING);
        KeyboardData split = juloo.keyboard2.LayoutModifier.split(layout("qwerty", edits), 2f);
        assertEquals(KeyValue.getKeyByName("esc"), keyNamed(split, q).keys[0]);
        assertNull(keyNamed(split, r).keys[0]);
    }

    @Test
    public void aClearedSlotIsEmptyAndAResetKeyIsAsShipped() {
        KeyboardData shipped = layout("qwerty", KeyEdits.NONE);
        String q = identity(shipped, "q");
        int swiped = -1;
        KeyboardData.Key before = keyNamed(shipped, q);
        for (int slot = 1; slot < KeyEdits.SLOTS && swiped < 0; slot++)
            if (before.keys[slot] != null) swiped = slot;
        assertTrue("q has a swipe to clear", swiped > 0);

        KeyEdits cleared = KeyEdits.NONE.with(q, swiped, KeyEdits.NOTHING);
        assertNull(keyNamed(layout("qwerty", cleared), q).keys[swiped]);

        KeyEdits reset = cleared.reset(q);
        assertSame(KeyEdits.NONE, reset);
        assertEquals(before.keys[swiped], keyNamed(layout("qwerty", reset), q).keys[swiped]);
    }

    @Test
    public void storedEditsReadBackTheSame() {
        KeyEdits edits = KeyEdits.NONE
            .with("Char:a", 0, "esc")
            .with("Char:a", 3, KeyEdits.NOTHING)
            .with("Keyevent:Esc", 8, KeyEdits.toolKey("keyboard.set_form:form=split"));
        assertEquals(edits, KeyEdits.parse(edits.stored()));
        assertEquals(KeyEdits.NONE, KeyEdits.parse("garbage line\n1 2"));
    }

    @Test
    public void anActionsArgumentsRideOnItsToolKey() {
        String key = KeyEdits.toolKey("keyboard.set_form:form=split");
        KeyValue value = KeyValue.getKeyByName(key);
        assertEquals(KeyValue.Kind.Launcher_tool, value.getKind());
        assertEquals("keyboard.set_form:form=split",
            KeyEdits.dockAction(value.getLauncherTool().toolId));
        assertEquals("pane.split", KeyEdits.dockAction(
            KeyValue.getKeyByName(KeyEdits.toolKey("pane.split")).getLauncherTool().toolId));
        // What the tool itself is handed when the key runs.
        String toolId = value.getLauncherTool().toolId;
        assertEquals("keyboard.set_form", KeyEdits.toolIdOf(toolId));
        assertEquals(java.util.Collections.singletonMap("form", "split"), KeyEdits.toolArguments(toolId));
    }
}
