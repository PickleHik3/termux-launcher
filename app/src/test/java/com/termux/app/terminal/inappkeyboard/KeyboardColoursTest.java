package com.termux.app.terminal.inappkeyboard;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import android.app.Application;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;

/** When the keyboard wears a Linux window's colours, and when a picture of one is asked for. */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 28, application = Application.class)
public class KeyboardColoursTest {

    private static final int TEAL = 0xFF013A4C;
    private static final int WINE = 0xFF4A0A14;

    private final Desk desk = new Desk();
    private final KeyboardColours colours = new KeyboardColours(desk);

    @Test
    public void aKeyboardRisesInTheColoursReadAsItsWindowTookTheFocus() {
        focus(7);
        assertEquals("one picture, not followed while the keyboard is down", "7 once", desk.followed);
        picture(7, TEAL);

        assertEquals(colours.worn().bed, desk.bed);
        assertEquals(1f, desk.share, 0f);

        desk.shown = true;
        colours.sync();
        assertEquals("followed while it is up", "7 live", desk.followed);
    }

    @Test
    public void aTerminalTakingTheFocusGivesTheKeyboardItsGlassBack() {
        desk.shown = true;
        focus(7);
        picture(7, TEAL);
        focus(0);

        assertNull(colours.worn());
        assertNull(desk.worn);
        assertEquals(0f, desk.share, 0f);
        assertEquals("nothing is read any more", "0 once", desk.followed);
    }

    @Test
    public void aWindowThatChangesColourTakesTheKeyboardWithIt() {
        desk.shown = true;
        focus(7);
        picture(7, TEAL);
        ScreenColours teal = colours.worn();
        picture(7, TEAL + 1);
        assertEquals("a change nobody sees repaints nothing", teal, colours.worn());

        picture(7, WINE);
        assertFalse(teal.looksLike(colours.worn()));
        assertEquals(colours.worn().bed, desk.bed);
    }

    @Test
    public void aLatePictureOfTheWindowLeftBehindChangesNothing() {
        desk.shown = true;
        focus(7);
        focus(0);
        picture(7, TEAL);

        assertNull(colours.worn());
        focus(7);
        assertNotNull("and is there when the focus comes back", colours.worn());
    }

    @Test
    public void aGoneWindowsNumberDoesNotLendItsColoursToTheNext() {
        focus(1);
        picture(1, TEAL);
        focus(0);
        colours.forget(1);
        focus(1);

        assertNull(colours.worn());
    }

    @Test
    public void aKeyboardTheUserColouredIsLeftAlone() {
        desk.own = true;
        desk.shown = true;
        focus(7);
        picture(7, TEAL);

        assertNull(colours.worn());
        assertEquals("no picture is asked for", "0 once", desk.followed);
    }

    @Test
    public void theScreenUnderTheWindowKeepsTheColourUntilTheKeyboardIsDown() {
        focus(7);
        picture(7, TEAL);
        assertEquals("the keyboard is down", 0f, desk.under, 0f);

        desk.moving = true;
        colours.sync();
        assertEquals("as it starts to rise", 1f, desk.under, 0f);
        desk.moving = false;
        desk.shown = true;
        colours.sync();
        desk.moving = true;
        colours.sync();
        assertEquals("on its way down", 1f, desk.under, 0f);
        assertTrue(colours.underStays());

        desk.moving = false;
        desk.shown = false;
        colours.sync();
        assertEquals(0f, desk.under, 0f);
        assertFalse(colours.underStays());
    }

    private void focus(long id) {
        desk.typed = id;
        colours.sync();
    }

    private void picture(long id, int fill) {
        int[] argb = new int[16 * 16];
        java.util.Arrays.fill(argb, fill);
        colours.pictureChanged(id, 16, 16, argb);
    }

    private final class Desk implements KeyboardColours.Host {
        long typed;
        boolean shown;
        boolean moving;
        float under;
        boolean own;
        String followed;
        @Nullable ScreenColours worn;
        int bed;
        float share;

        @Override public long typedWindow() { return typed; }
        @Override public boolean keyboardShown() { return shown; }
        @Override public boolean keyboardStands() { return shown || moving; }
        @Override public boolean ownColours() { return own; }
        @NonNull @Override public String theme() { return "system"; }
        @Override public boolean animates() { return false; }
        @Override public void follow(long id, boolean live) { followed = id + (live ? " live" : " once"); }
        @Override public void wear(@Nullable ScreenColours colours, boolean fades) { worn = colours; }
        @Override public void show(int bed, int edge, float share, float t) {
            this.bed = bed;
            this.share = share;
            showUnder();
        }
        @Override public void showUnder() { under = colours.under(); }
    }
}
