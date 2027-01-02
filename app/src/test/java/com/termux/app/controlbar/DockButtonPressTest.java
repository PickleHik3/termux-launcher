package com.termux.app.controlbar;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertSame;
import static org.junit.Assert.assertTrue;

import com.termux.app.controlbar.dock.model.DockAct;
import com.termux.app.controlbar.dock.model.DockButton;
import com.termux.app.terminal.extrakeys.ExtraKeyPressPolicy;
import com.termux.shared.termux.extrakeys.ExtraKeyButton;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;

import java.util.List;

/** A press on a Dock button decides as the old strip's key does, and what each key sends. */
@RunWith(RobolectricTestRunner.class)
public class DockButtonPressTest {

    private static final float SLOP = 8f;
    private static final float FIRE = 24f;

    private static DockButton key(String name) {
        return DockButton.of(DockAct.key(name));
    }

    @Test
    public void tapSendsTheTap() {
        DockButtonPress press = new DockButtonPress(key("esc"), true, false);
        assertTrue(press.usable());
        assertEquals(DockButtonPress.Fire.TAP, press.up());
        assertEquals(DockAct.key("esc"), press.actOf(DockButtonPress.Fire.TAP));
    }

    @Test
    public void swipeUpSendsTheSecondKeyAndAShortOneTheTap() {
        DockButton button = key("esc").withUp(DockAct.key("tab"));
        DockButtonPress full = new DockButtonPress(button, true, false);
        assertTrue(full.move(0f, -FIRE - 1f, SLOP, FIRE));
        assertTrue(full.swiping());
        assertEquals(DockButtonPress.Fire.SECOND, full.up());
        assertEquals(DockAct.key("tab"), full.actOf(DockButtonPress.Fire.SECOND));

        // Short of the firing distance the strip sends the tap.
        DockButtonPress shortSwipe = new DockButtonPress(button, true, false);
        assertTrue(shortSwipe.move(0f, -(SLOP + 2f), SLOP, FIRE));
        assertEquals(DockButtonPress.Fire.TAP, shortSwipe.up());

        // No second key: a slide up is still the tap, as on the strip.
        DockButtonPress none = new DockButtonPress(key("esc"), true, false);
        assertTrue(none.move(0f, -FIRE * 2f, SLOP, FIRE));
        assertFalse(none.swiping());
        assertEquals(DockButtonPress.Fire.TAP, none.up());
    }

    @Test
    public void sidewaysPastTheSlopEndsThePress() {
        DockButtonPress press = new DockButtonPress(key("esc"), true, false);
        assertFalse(press.move(SLOP + 1f, 0f, SLOP, FIRE));
        assertEquals(DockButtonPress.Fire.NONE, press.up());
    }

    @Test
    public void holdRepeatsTheKeysThatRepeat() {
        DockButtonPress arrow = new DockButtonPress(key("left"), true, false);
        assertEquals(DockButtonPress.Fire.TAP, arrow.hold());
        assertTrue(arrow.repeating());
        assertEquals(DockButtonPress.Fire.TAP, arrow.repeat());
        // Letting go after a repeat sends nothing more.
        assertEquals(DockButtonPress.Fire.NONE, arrow.up());

        DockButtonPress esc = new DockButtonPress(key("esc"), true, false);
        assertEquals(DockButtonPress.Fire.NONE, esc.hold());
        assertEquals(DockButtonPress.Fire.TAP, esc.up());
        assertEquals(ExtraKeyPressPolicy.Kind.REPEAT, DockButtonPress.kindOf(key("bksp"), true));
        assertEquals(ExtraKeyPressPolicy.Kind.REPEAT, DockButtonPress.kindOf(key("pageup"), true));
        assertEquals(ExtraKeyPressPolicy.Kind.PLAIN, DockButtonPress.kindOf(key("ctrl+left"), true));
    }

    @Test
    public void aModifierTapsAndLocksOnAHold() {
        DockButton ctrl = DockButton.of(DockAct.modifier("ctrl"));
        DockButtonPress tap = new DockButtonPress(ctrl, true, false);
        assertEquals(DockButtonPress.Fire.TAP, tap.up());
        DockButtonPress hold = new DockButtonPress(ctrl, true, false);
        assertEquals(DockButtonPress.Fire.LOCK, hold.hold());
        assertSame(ctrl.tap(), hold.actOf(DockButtonPress.Fire.LOCK));
        assertEquals(DockButtonPress.Fire.NONE, hold.up());
    }

    @Test
    public void aDimmedButtonAndTheTextFieldDoNothing() {
        DockButtonPress dimmed = new DockButtonPress(key("esc"), false, false);
        assertFalse(dimmed.usable());
        assertEquals(DockButtonPress.Fire.NONE, dimmed.hold());
        assertEquals(DockButtonPress.Fire.NONE, dimmed.up());
        DockButtonPress field = new DockButtonPress(DockButton.of(DockAct.textField()), true, false);
        assertFalse(field.usable());
        assertEquals(DockButtonPress.Fire.NONE, field.up());
        assertNull(field.actOf(DockButtonPress.Fire.NONE));
    }

    @Test
    public void keysTakeTheStripsNames() {
        assertEquals("ESC", DockKeys.spec("escape"));
        assertEquals("PGUP", DockKeys.spec("pgup"));
        assertEquals("PASTE", DockKeys.spec("paste"));
        assertEquals("SCROLL", DockKeys.spec("scroll"));
        assertEquals("CTRL c", DockKeys.spec("ctrl+c"));
        assertEquals("/", DockKeys.spec("/"));
        assertEquals("+", DockKeys.spec("+"));

        List<ExtraKeyButton> combo = DockKeys.of(DockAct.key("ctrl+c"));
        assertEquals(1, combo.size());
        assertTrue(combo.get(0).isMacro());
        assertEquals("CTRL c", combo.get(0).getKey());
        List<ExtraKeyButton> esc = DockKeys.of(DockAct.key("esc"));
        assertFalse(esc.get(0).isMacro());
        assertEquals("ESC", esc.get(0).getKey());
    }

    @Test
    public void textIsEachCharacterInTurnThenEnter() {
        List<ExtraKeyButton> keys = DockKeys.of(DockAct.text("ls -a", true));
        assertEquals(6, keys.size());
        assertEquals("l", keys.get(0).getKey());
        assertEquals(" ", keys.get(2).getKey());
        assertEquals("ENTER", keys.get(5).getKey());
        // A word that names a key is typed, never sent as that key.
        List<ExtraKeyButton> up = DockKeys.of(DockAct.text("UP", false));
        assertEquals(2, up.size());
        assertEquals("U", up.get(0).getKey());
        assertTrue(DockKeys.of(DockAct.action("search")).isEmpty());
    }

    @Test
    public void aKeySequenceSendsEachPartInTurnAndDoesNotRepeat() {
        DockAct act = DockAct.keys(java.util.Arrays.asList("ctrl+b", "d"));
        List<ExtraKeyButton> keys = DockKeys.of(act);
        assertEquals(2, keys.size());
        assertEquals("CTRL b", keys.get(0).getKey());
        assertTrue(keys.get(0).isMacro());
        assertEquals("d", keys.get(1).getKey());
        assertEquals(ExtraKeyPressPolicy.Kind.PLAIN, DockButtonPress.kindOf(DockButton.of(act), true));
    }
}
