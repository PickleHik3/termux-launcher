package com.termux.app.look;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

public class TerlKeyboardLookTest {

    private final TerlLookStore store = new StoredTerlLookStore(new MemoryLookStore());
    private boolean on;
    private final TerlKeyboardLook look = new TerlKeyboardLook(() -> on, store);

    @Test
    public void switchedOffV1sNumbersPassThrough() {
        store.setOwn(TerlSurface.KEYBOARD, TerlProperty.OPACITY, 33);
        store.setOwn(TerlSurface.KEYBOARD, TerlProperty.BLUR, 4);
        assertEquals(71, look.opacityPercent(71));
        assertEquals(18, look.blurDp(18));
        assertTrue(look.opacityFollowsDock(true));
        assertFalse(look.opacityFollowsDock(false));
        assertEquals(64, look.stackAlphaPercent(64));
    }

    @Test
    public void switchedOnTheKeyboardWearsItsOwnValues() {
        on = true;
        store.setOwn(TerlSurface.KEYBOARD, TerlProperty.OPACITY, 80);
        store.setOwn(TerlSurface.KEYBOARD, TerlProperty.BLUR, 4);
        assertEquals(80, look.opacityPercent(71));
        // Readable first: a thinner own tint is held to the floor.
        store.setOwn(TerlSurface.KEYBOARD, TerlProperty.OPACITY, 12);
        assertEquals(TerlGlass.READABLE_OPACITY_FLOOR_PERCENT, look.opacityPercent(71));
        store.setOwn(TerlSurface.KEYBOARD, TerlProperty.OPACITY, 80);
        // 4 dp is kept on its nearest stop, 5 dp.
        assertEquals(5, look.blurDp(18));
        assertFalse(look.opacityFollowsDock(true));
        assertEquals(100, look.stackAlphaPercent(64));
    }

    @Test
    public void theGrainMovesWithTheKeyboardsBlurStopWhileSwitchedOn() {
        store.setOwn(TerlSurface.KEYBOARD, TerlProperty.BLUR, 36);
        assertEquals(18, look.grainPercent(18));
        on = true;
        assertEquals(TerlBlurStops.grainPercent(36), look.grainPercent(18));
        store.setOwn(TerlSurface.KEYBOARD, TerlProperty.BLUR, 0);
        assertEquals(0, look.grainPercent(18));
        store.followGlobal(TerlSurface.KEYBOARD, TerlProperty.BLUR);
        assertEquals(TerlBlurStops.grainPercent(store.global(TerlProperty.BLUR)), look.grainPercent(18));
    }

    @Test
    public void underPrismTheKeyboardWearsItsTransparencyEvenItsOwnThinTint() {
        on = true;
        store.pick(TerlLooks.PRISM, true);
        assertEquals(TerlLooks.PRISM_OPACITY, look.opacityPercent(71));
        store.setOwn(TerlSurface.KEYBOARD, TerlProperty.OPACITY, 14);
        assertEquals(14, look.opacityPercent(71));
    }

    /** A Floating card stands over windows: under a Look with little or no Blur it still hides them. */
    @Test
    public void underPrismAndClearTheKeyboardIsRaisedAndKeepsTheLooksGrain() {
        on = true;
        for (String id : new String[] {TerlLooks.PRISM, TerlLooks.CLEAR}) {
            store.pick(id, true);
            assertEquals(id, TerlGlass.RAISED_BLUR_DP, look.blurDp(18));
            assertEquals(id, TerlBlurStops.grainPercent(store.global(TerlProperty.BLUR)), look.grainPercent(18));
            assertEquals(id, TerlGlass.resolve(TerlSurface.KEYBOARD, store).blurDp, look.blurDp(18));
        }
    }

    @Test
    public void switchedOnWithNoOwnValueTheKeyboardWearsGlobal() {
        on = true;
        assertEquals(Math.max(TerlGlass.READABLE_OPACITY_FLOOR_PERCENT, store.global(TerlProperty.OPACITY)),
            look.opacityPercent(71));
        assertEquals(store.global(TerlProperty.BLUR), look.blurDp(18));
    }

    @Test
    public void theKeyboardWearsGlobalsTintOnlyWhileSwitchedOn() {
        store.setTint(TerlLookStore.TINT_TERTIARY);
        assertEquals("secondary", look.tintHue("secondary"));
        on = true;
        assertEquals(TerlLookStore.TINT_TERTIARY, look.tintHue("secondary"));
    }

    @Test
    public void theKeysCornersFollowGlobalsCornersOnlyWhileSwitchedOn() {
        assertEquals(7.5f, look.keyCornerRadiusDp(7.5f), 0f);
        on = true;
        store.setCornerRadiusDp(StoredTerlLookStore.DEFAULT_CORNER_DP);
        assertEquals("the default corners give v1's default keys", com.termux.shared.termux.settings
            .preferences.TermuxPreferenceConstants.TERMUX_APP.DEFAULT_IN_APP_KEYBOARD_KEY_CORNER_RADIUS_DP,
            look.keyCornerRadiusDp(7.5f), 0.01f);
        store.setCornerRadiusDp(0);
        assertEquals("square looks, square keys", 0f, look.keyCornerRadiusDp(7.5f), 0f);
        store.setCornerRadiusDp(13);
        assertEquals("half the corners, half the keys' radius", com.termux.shared.termux.settings
            .preferences.TermuxPreferenceConstants.TERMUX_APP.DEFAULT_IN_APP_KEYBOARD_KEY_CORNER_RADIUS_DP / 2f,
            look.keyCornerRadiusDp(7.5f), 0.01f);
        store.setCornerRadiusDp(48);
        assertTrue("never past the keys' ceiling", look.keyCornerRadiusDp(7.5f) <= com.termux.shared
            .termux.settings.preferences.TermuxPreferenceConstants.TERMUX_APP.MAX_IN_APP_KEYBOARD_KEY_CORNER_RADIUS_DP);
    }

    @Test
    public void inDockedsSheetTheKeyboardWearsTheBarsOpacityAndBlur() {
        on = true;
        boolean[] docked = {true};
        TerlKeyboardLook sheet = new TerlKeyboardLook(() -> on,
            () -> com.termux.app.controlbar.DockedSheet.keyboardLook(docked[0], false), store);
        store.setOwn(TerlSurface.CONTROL_BAR, TerlProperty.OPACITY, 55);
        store.setOwn(TerlSurface.CONTROL_BAR, TerlProperty.BLUR, 36);
        store.setOwn(TerlSurface.KEYBOARD, TerlProperty.OPACITY, 80);
        store.setOwn(TerlSurface.KEYBOARD, TerlProperty.BLUR, 5);
        assertEquals(55, sheet.opacityPercent(71));
        assertEquals(store.value(TerlSurface.CONTROL_BAR, TerlProperty.BLUR), sheet.blurDp(18));
        assertEquals(TerlBlurStops.grainPercent(36), sheet.grainPercent(18));
        // Floating: the Keyboard look again.
        docked[0] = false;
        assertEquals(80, sheet.opacityPercent(71));
        assertEquals(5, sheet.blurDp(18));
    }
}
