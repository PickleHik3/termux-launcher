package com.termux.app;

import static org.junit.Assert.assertEquals;

import androidx.core.graphics.Insets;
import androidx.core.view.WindowInsetsCompat;
import androidx.core.view.WindowInsetsCompat.Type;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;

/**
 * The inset lift stands the dock on the keyboard only for the band of it the root's fit does not
 * cover. A root that fits system windows pads itself by the keyboard when the window resizes, so
 * lifting by the inset as well stacked two keyboard heights under the dock (fullscreen on an
 * Android 10 phone; on an Android 15 Motorola g15 the lift read the root's padding before the
 * root's own listener had set it, and the extra-keys bar floated a keyboard above the keyboard).
 */
@RunWith(RobolectricTestRunner.class)
public class TermuxActivityDockImeLiftTest {

    private static final int KEYBOARD = 800;
    private static final int NAV = 60;

    private static WindowInsetsCompat hiddenBars(int imeBottom) {
        return new WindowInsetsCompat.Builder()
            .setInsets(Type.statusBars(), Insets.NONE)
            .setVisible(Type.statusBars(), false)
            .setInsets(Type.navigationBars(), Insets.NONE)
            .setVisible(Type.navigationBars(), false)
            .setInsets(Type.ime(), Insets.of(0, 0, 0, imeBottom))
            .setVisible(Type.ime(), imeBottom > 0)
            .build();
    }

    @Test
    public void fullscreenWithoutAResizeLiftsByTheKeyboard() {
        assertEquals(KEYBOARD, TermuxActivity.dockImeLiftPx(hiddenBars(KEYBOARD), 0, 0));
    }

    @Test
    public void aWindowResizedForTheKeyboardIsNotLiftedAgain() {
        assertEquals(0, TermuxActivity.dockImeLiftPx(hiddenBars(KEYBOARD), KEYBOARD, 0));
    }

    @Test
    public void aRootFitByPartOfTheKeyboardIsLiftedForTheRest() {
        assertEquals(KEYBOARD - 300, TermuxActivity.dockImeLiftPx(hiddenBars(KEYBOARD), 300, 0));
    }

    @Test
    public void noKeyboardLiftsNothing() {
        assertEquals(0, TermuxActivity.dockImeLiftPx(hiddenBars(0), 0, 0));
    }

    @Test
    public void aVisibleBarHandsTheLiftToTheRootProbe() {
        WindowInsetsCompat statusShown = new WindowInsetsCompat.Builder()
            .setInsets(Type.statusBars(), Insets.of(0, 90, 0, 0))
            .setVisible(Type.statusBars(), true)
            .setInsets(Type.navigationBars(), Insets.NONE)
            .setVisible(Type.navigationBars(), false)
            .setInsets(Type.ime(), Insets.of(0, 0, 0, KEYBOARD))
            .setVisible(Type.ime(), true)
            .build();
        assertEquals(0, TermuxActivity.dockImeLiftPx(statusShown, 0, 0));
        WindowInsetsCompat navShown = new WindowInsetsCompat.Builder()
            .setInsets(Type.navigationBars(), Insets.of(0, 0, 0, NAV))
            .setVisible(Type.navigationBars(), true)
            .setInsets(Type.ime(), Insets.of(0, 0, 0, KEYBOARD))
            .setVisible(Type.ime(), true)
            .build();
        assertEquals(0, TermuxActivity.dockImeLiftPx(navShown, NAV, NAV));
    }
}
