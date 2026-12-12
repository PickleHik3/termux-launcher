package com.termux.app.look;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

public class TerlKeyboardLookTest {

    private final TerlLookStore store = new StoredTerlLookStore(new MemoryLookStore());
    private final TerlKeyboardLook look = new TerlKeyboardLook(store);

    @Test
    public void theKeyboardWearsItsOwnValues() {
        store.setOwn(TerlSurface.KEYBOARD, TerlProperty.OPACITY, 80);
        store.setOwn(TerlSurface.KEYBOARD, TerlProperty.BLUR, 4);
        assertEquals(80, look.opacityPercent());
        // Readable first: a thinner own tint is held to the floor.
        store.setOwn(TerlSurface.KEYBOARD, TerlProperty.OPACITY, 12);
        assertEquals(TerlGlass.READABLE_OPACITY_FLOOR_PERCENT, look.opacityPercent());
        store.setOwn(TerlSurface.KEYBOARD, TerlProperty.OPACITY, 80);
        // 4 dp is kept on its nearest stop, 5 dp.
        assertEquals(5, look.blurDp());
    }

    @Test
    public void theGrainMovesWithTheKeyboardsBlurStop() {
        store.setOwn(TerlSurface.KEYBOARD, TerlProperty.BLUR, 36);
        assertEquals(TerlBlurStops.grainPercent(36), look.grainPercent());
        store.setOwn(TerlSurface.KEYBOARD, TerlProperty.BLUR, 0);
        assertEquals(0, look.grainPercent());
        store.followGlobal(TerlSurface.KEYBOARD, TerlProperty.BLUR);
        assertEquals(TerlBlurStops.grainPercent(store.global(TerlProperty.BLUR)), look.grainPercent());
    }

    @Test
    public void underPrismTheKeyboardWearsItsTransparencyEvenItsOwnThinTint() {
        store.pick(TerlLooks.PRISM, true);
        assertEquals(TerlLooks.PRISM_OPACITY, look.opacityPercent());
        store.setOwn(TerlSurface.KEYBOARD, TerlProperty.OPACITY, 14);
        assertEquals(14, look.opacityPercent());
    }

    /** A Floating card stands over windows: under a Look with little or no Blur it still hides them. */
    @Test
    public void underPrismAndClearTheKeyboardIsRaisedAndKeepsTheLooksGrain() {
        for (String id : new String[] {TerlLooks.PRISM, TerlLooks.CLEAR}) {
            store.pick(id, true);
            assertEquals(id, TerlGlass.RAISED_BLUR_DP, look.blurDp());
            assertEquals(id, TerlBlurStops.grainPercent(store.global(TerlProperty.BLUR)), look.grainPercent());
            assertEquals(id, TerlGlass.resolve(TerlSurface.KEYBOARD, store).blurDp, look.blurDp());
        }
    }

    @Test
    public void withNoOwnValueTheKeyboardWearsGlobal() {
        assertEquals(Math.max(TerlGlass.READABLE_OPACITY_FLOOR_PERCENT, store.global(TerlProperty.OPACITY)),
            look.opacityPercent());
        assertEquals(store.global(TerlProperty.BLUR), look.blurDp());
    }

    @Test
    public void theKeyboardWearsGlobalsTint() {
        store.setTint(TerlLookStore.TINT_TERTIARY);
        assertEquals(TerlLookStore.TINT_TERTIARY, look.tintHue("secondary"));
    }

    @Test
    public void theKeysCornersFollowGlobalsCorners() {
        store.setCornerRadiusDp(StoredTerlLookStore.DEFAULT_CORNER_DP);
        assertEquals("the default corners give the default keys", com.termux.shared.termux.settings
            .preferences.TermuxPreferenceConstants.TERMUX_APP.DEFAULT_IN_APP_KEYBOARD_KEY_CORNER_RADIUS_DP,
            look.keyCornerRadiusDp(), 0.01f);
        store.setCornerRadiusDp(0);
        assertEquals("square looks, square keys", 0f, look.keyCornerRadiusDp(), 0f);
        store.setCornerRadiusDp(13);
        assertEquals("half the corners, half the keys' radius", com.termux.shared.termux.settings
            .preferences.TermuxPreferenceConstants.TERMUX_APP.DEFAULT_IN_APP_KEYBOARD_KEY_CORNER_RADIUS_DP / 2f,
            look.keyCornerRadiusDp(), 0.01f);
        store.setCornerRadiusDp(48);
        assertTrue("never past the keys' ceiling", look.keyCornerRadiusDp() <= com.termux.shared
            .termux.settings.preferences.TermuxPreferenceConstants.TERMUX_APP.MAX_IN_APP_KEYBOARD_KEY_CORNER_RADIUS_DP);
    }

    @Test
    public void inDockedsSheetTheKeyboardWearsTheBarsOpacityAndBlur() {
        boolean[] docked = {true};
        TerlKeyboardLook sheet = new TerlKeyboardLook(
            () -> com.termux.app.controlbar.DockedSheet.keyboardLook(docked[0], false), store);
        store.setOwn(TerlSurface.CONTROL_BAR, TerlProperty.OPACITY, 55);
        store.setOwn(TerlSurface.CONTROL_BAR, TerlProperty.BLUR, 36);
        store.setOwn(TerlSurface.KEYBOARD, TerlProperty.OPACITY, 80);
        store.setOwn(TerlSurface.KEYBOARD, TerlProperty.BLUR, 5);
        assertEquals(55, sheet.opacityPercent());
        assertEquals(store.value(TerlSurface.CONTROL_BAR, TerlProperty.BLUR), sheet.blurDp());
        assertEquals(TerlBlurStops.grainPercent(36), sheet.grainPercent());
        // Floating: the Keyboard look again.
        docked[0] = false;
        assertEquals(80, sheet.opacityPercent());
        assertEquals(5, sheet.blurDp());
    }
}
