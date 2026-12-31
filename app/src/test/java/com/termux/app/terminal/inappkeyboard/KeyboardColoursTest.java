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
    public void aWindowThatCannotBeReadDoesNotWearTheLastOnesColours() {
        desk.shown = true;
        focus(7);
        picture(7, TEAL);
        focus(8);
        assertNotNull("its picture is awaited", colours.worn());
        colours.pictureChanged(8, 0, 0, new int[0]);

        assertNull(colours.worn());
        assertEquals(0f, desk.share, 0f);

        focus(7);
        colours.pictureChanged(7, 0, 0, new int[0]);
        assertNotNull("a window read before keeps what it had", colours.worn());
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
    public void aKeyboardThatIsEquipmentLeavesTheWindowsColoursAloneUntilItIsGlassAgain() {
        ScreenColours crt = ScreenColours.of(com.termux.app.chrome.RetroCase.of(
            com.termux.app.terminal.PaneRetroStyle.CRT, com.termux.app.chrome.RetroCase.Finish.GRAPHITE, 0), 100);
        desk.shown = true;
        focus(7);
        picture(7, TEAL);
        desk.plastic = crt;
        colours.sync();

        assertEquals(crt, desk.worn);
        assertEquals("nothing of it shows under the window", 0f, colours.under(), 0f);
        assertEquals("the window is not read", "0 once", desk.followed);

        desk.plastic = null;
        colours.sync();
        picture(7, TEAL);
        assertFalse(crt.looksLike(colours.worn()));
        assertEquals(colours.worn().bed, desk.bed);
    }

    @Test
    public void theKeyboardsOwnOpacityThinsItsPlasticAndNeverPastReading() {
        com.termux.app.chrome.RetroCase set = com.termux.app.chrome.RetroCase.of(
            com.termux.app.terminal.PaneRetroStyle.CRT, com.termux.app.chrome.RetroCase.Finish.GRAPHITE, 0);
        desk.shown = true;
        desk.plastic = ScreenColours.of(set, 100);
        colours.sync();
        assertEquals("whole", set.bed, desk.bed);
        assertEquals(100, desk.worn.inputs(20, 1f, InAppKeyboardPaletteFactory.TEXT_CONTRAST).keyOpacityPercent);

        desk.plastic = ScreenColours.of(set, 0);
        colours.sync();
        assertEquals("the same plastic", set.bed & 0xFFFFFF, desk.bed & 0xFFFFFF);
        int bed = desk.bed >>> 24;
        assertTrue("some of it stays at the slider's end: " + bed, bed >= 90 && bed < 200);
        int keys = desk.worn.inputs(20, 1f, InAppKeyboardPaletteFactory.TEXT_CONTRAST).keyOpacityPercent;
        assertTrue("its keys keep more: " + keys, keys * 255 / 100 > bed && keys < 100);
        juloo.keyboard2.Theme.Palette drawn = InAppKeyboardPaletteFactory.createGlass(desk.worn.inputs(20, 1f, InAppKeyboardPaletteFactory.TEXT_CONTRAST));
        int[] caps = {drawn.keyBackground, drawn.spaceBarBackground, drawn.actionKeyBackground,
            drawn.functionKeyBackground};
        for (int cap : caps) assertEquals("every key alike", Math.round(2.55f * keys), cap >>> 24, 1);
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
        assertEquals(desk.bed, colours.underInk());

        desk.moving = false;
        desk.shown = false;
        colours.sync();
        assertEquals(0f, desk.under, 0f);
        assertEquals(0, colours.underInk());
    }

    @Test
    public void theInkOnTheColourTurnsHalfwayThroughAFadeAndAFadeTurnedBackGoesOnFromWhereItWas() {
        org.robolectric.shadows.ShadowChoreographer.setPaused(true);
        org.robolectric.shadows.ShadowChoreographer.setFrameDelay(java.time.Duration.ofMillis(16L));
        try {
            desk.shown = true;
            desk.animates = true;
            focus(7);
            picture(7, TEAL);
            until(() -> desk.share > 0f);
            assertEquals("the wallpaper still shows most", 0, colours.underInk());
            until(() -> desk.share >= 0.5f);
            assertEquals(desk.bed, colours.underInk());
            until(() -> desk.share == 1f);

            focus(0);
            until(() -> desk.share < 1f);
            assertEquals("on its way out", desk.bed, colours.underInk());
            until(() -> desk.share < 0.5f);
            assertEquals(0, colours.underInk());
            assertEquals("where the window stood it goes with the rest", desk.share, colours.underLeft(), 0f);
            float left = desk.share;
            assertTrue(left > 0f);

            focus(7);
            until(() -> desk.share != left);
            assertTrue("from where it was, not from nothing", desk.share > left);
            until(() -> desk.share == 1f);
            assertEquals(colours.worn().bed, desk.bed);
            assertEquals(desk.bed, colours.underInk());

            desk.shown = false;
            colours.sync();
            until(() -> desk.under < 1f);
            assertEquals("the keyboard starts down", desk.bed, colours.underInk());
            assertEquals("the window grows back over a whole colour", 1f, colours.underLeft(), 0f);
            until(() -> desk.under < 0.5f);
            assertEquals(0, colours.underInk());
            until(() -> desk.under == 0f);
            assertFalse("the window covers it all", colours.underShows());

            desk.shown = true;
            colours.sync();
            assertTrue("from the first frame up", colours.underShows());
        } finally {
            org.robolectric.shadows.ShadowChoreographer.setPaused(false);
        }
    }

    /** Every colour in between would choose the Dock's ink again, each frame of the fade. */
    @Test
    public void theInkTurnsOnceOnTheWayFromOneWindowsColourToAnothers() {
        org.robolectric.shadows.ShadowChoreographer.setPaused(true);
        org.robolectric.shadows.ShadowChoreographer.setFrameDelay(java.time.Duration.ofMillis(16L));
        try {
            desk.shown = true;
            focus(7);
            picture(7, TEAL);
            int teal = desk.bed;
            desk.animates = true;
            java.util.Set<Integer> inks = new java.util.LinkedHashSet<>();
            java.util.Set<Integer> beds = new java.util.LinkedHashSet<>();
            focus(8);
            picture(8, 0xFFF4F4F4);
            until(() -> {
                inks.add(colours.underInk());
                beds.add(desk.bed);
                return desk.bed == colours.worn().bed;
            });
            assertTrue("the colour itself goes evenly", beds.size() > 4);
            assertEquals(java.util.Arrays.asList(teal, desk.bed), new java.util.ArrayList<>(inks));
        } finally {
            org.robolectric.shadows.ShadowChoreographer.setPaused(false);
        }
    }

    /** Runs the fade a frame at a time until {@code there}. */
    private static void until(java.util.function.BooleanSupplier there) {
        for (int i = 0; i < 100 && !there.getAsBoolean(); i++)
            org.robolectric.Shadows.shadowOf(android.os.Looper.getMainLooper())
                .idleFor(java.time.Duration.ofMillis(16));
        assertTrue("the fade ran", there.getAsBoolean());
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
        boolean animates;
        @Nullable ScreenColours plastic;
        String followed;
        @Nullable ScreenColours worn;
        int bed;
        float share;

        @Override public long typedWindow() { return typed; }
        @Override public boolean keyboardShown() { return shown; }
        @Override public boolean keyboardStands() { return shown || moving; }
        @Override public boolean ownColours() { return own; }
        @Nullable @Override public ScreenColours plastic() { return plastic; }
        @NonNull @Override public String theme() { return "system"; }
        @Override public boolean animates() { return animates; }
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
