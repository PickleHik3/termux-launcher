package com.termux.app.look;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

public class TrmxKeyboardLookTest {

    private final TrmxLookStore store = new StoredTrmxLookStore(new MemoryLookStore());

    {
        // These pin the floors and the raised Blur, which Thicker glass behind text turns on.
        store.setReadableGlass(true);
    }
    private final TrmxKeyboardLook look = new TrmxKeyboardLook(store);

    @Test
    public void theKeyboardWearsItsOwnValues() {
        store.setOwn(TrmxSurface.KEYBOARD, TrmxProperty.OPACITY, 80);
        store.setOwn(TrmxSurface.KEYBOARD, TrmxProperty.BLUR, 4);
        assertEquals(80, look.worn().opacityPercent);
        // Readable first: a thinner own tint is held to the floor.
        store.setOwn(TrmxSurface.KEYBOARD, TrmxProperty.OPACITY, 12);
        assertEquals(TrmxGlass.READABLE_OPACITY_FLOOR_PERCENT, look.worn().opacityPercent);
        store.setOwn(TrmxSurface.KEYBOARD, TrmxProperty.OPACITY, 80);
        // 4 dp is kept on its nearest stop, 5 dp.
        assertEquals(5, look.worn().blurDp);
    }

    @Test
    public void theGrainMovesWithTheKeyboardsBlurStop() {
        store.setOwn(TrmxSurface.KEYBOARD, TrmxProperty.BLUR, 36);
        assertEquals(TrmxBlurStops.grainPercent(36), look.worn().grainPercent);
        store.setOwn(TrmxSurface.KEYBOARD, TrmxProperty.BLUR, 0);
        assertEquals(0, look.worn().grainPercent);
        store.followGlobal(TrmxSurface.KEYBOARD, TrmxProperty.BLUR);
        assertEquals(TrmxBlurStops.grainPercent(store.global(TrmxProperty.BLUR)), look.worn().grainPercent);
    }

    @Test
    public void underPrismTheKeyboardWearsItsTransparencyEvenItsOwnThinTint() {
        store.pick(TrmxLooks.PRISM, true);
        assertEquals(TrmxLooks.PRISM_OPACITY, look.worn().opacityPercent);
        store.setOwn(TrmxSurface.KEYBOARD, TrmxProperty.OPACITY, 14);
        assertEquals(14, look.worn().opacityPercent);
    }

    /**
     * A Floating card stands over windows: under a Look with little or no Blur it still hides them,
     * with Thicker glass off too; Docked it stands beside them and wears the Look as the bar does.
     */
    @Test
    public void floatingTheKeyboardIsRaisedAndDockedItWearsTheLook() {
        boolean[] floating = {true};
        TrmxLookStore plain = new StoredTrmxLookStore(new MemoryLookStore());
        TrmxKeyboardLook keys = new TrmxKeyboardLook(() -> TrmxSurface.KEYBOARD, () -> floating[0], plain);
        for (String id : new String[] {TrmxLooks.PRISM, TrmxLooks.CLEAR}) {
            plain.pick(id, true);
            floating[0] = true;
            assertEquals(id, TrmxGlass.RAISED_BLUR_DP, keys.worn().blurDp);
            assertEquals(id, TrmxBlurStops.grainPercent(TrmxGlass.RAISED_BLUR_DP), keys.worn().grainPercent);
            floating[0] = false;
            assertEquals(id, plain.global(TrmxProperty.BLUR), keys.worn().blurDp);
        }
    }

    /** Under a CRT only the slider on its card, moved by the person, thins the keyboard's plastic: no Look, no Global. */
    @Test
    public void onlyTheOpacityOnItsCardThinsTheKeyboardsPlastic() {
        store.pick(TrmxLooks.PRISM, true);
        assertEquals("a thin Look leaves it whole", 100, look.plasticPercent());
        store.setOwn(TrmxSurface.KEYBOARD, TrmxProperty.OPACITY, 30);
        assertEquals(30, look.plasticPercent());
        TrmxKeyboardLook joined = new TrmxKeyboardLook(() -> TrmxSurface.CONTROL_BAR, () -> false, store);
        assertEquals("its card shows the bar's, not set", 100, joined.plasticPercent());
        store.setOwn(TrmxSurface.CONTROL_BAR, TrmxProperty.OPACITY, 40);
        assertEquals("one sheet, one slider", 40, joined.plasticPercent());
        assertEquals(30, look.plasticPercent());
        store.followGlobal(TrmxSurface.KEYBOARD, TrmxProperty.OPACITY);
        assertEquals("back to Follow Global, back to whole", 100, look.plasticPercent());
    }

    @Test
    public void withNoOwnValueTheKeyboardWearsGlobal() {
        assertEquals(Math.max(TrmxGlass.READABLE_OPACITY_FLOOR_PERCENT, store.global(TrmxProperty.OPACITY)),
            look.worn().opacityPercent);
        assertEquals(store.global(TrmxProperty.BLUR), look.worn().blurDp);
    }

    @Test
    public void theKeyboardWearsGlobalsTint() {
        store.setTint(TrmxLookStore.TINT_TERTIARY);
        assertEquals(TrmxLookStore.TINT_TERTIARY, look.tintHue());
        store.setTint(TrmxLookStore.TINT_AUTO);
        assertEquals("primary", look.tintHue());
    }

    @Test
    public void theKeysCornersFollowGlobalsCorners() {
        store.setCornerRadiusDp(StoredTrmxLookStore.DEFAULT_CORNER_DP);
        assertEquals("the default corners give the default keys", com.termux.shared.termux.settings
            .preferences.TermuxPreferenceConstants.TERMUX_APP.DEFAULT_IN_APP_KEYBOARD_KEY_CORNER_RADIUS_DP,
            look.keyCornerRadiusDp(), 0.01f);
        store.setCornerRadiusDp(0);
        assertEquals("square looks, square keys", 0f, look.keyCornerRadiusDp(), 0f);
        store.setCornerRadiusDp(StoredTrmxLookStore.DEFAULT_CORNER_DP / 2);
        assertEquals("half the corners, half the keys' radius", com.termux.shared.termux.settings
            .preferences.TermuxPreferenceConstants.TERMUX_APP.DEFAULT_IN_APP_KEYBOARD_KEY_CORNER_RADIUS_DP / 2f,
            look.keyCornerRadiusDp(), 0.01f);
        store.setCornerRadiusDp(48);
        assertTrue("never past the keys' ceiling", look.keyCornerRadiusDp() <= com.termux.shared
            .termux.settings.preferences.TermuxPreferenceConstants.TERMUX_APP.MAX_IN_APP_KEYBOARD_KEY_CORNER_RADIUS_DP);
    }

    @Test
    public void ownKeyCornersHoldAgainstGlobalsCornersUntilFollowingAgain() {
        store.setCornerRadiusDp(0);
        assertEquals("an own radius holds while Corners are square", 14f, look.keyCornerRadiusDp(14), 0f);
        assertEquals("own zero is square keys", 0f, look.keyCornerRadiusDp(0), 0f);
        store.setCornerRadiusDp(StoredTrmxLookStore.DEFAULT_CORNER_DP);
        assertEquals("following again reads Global's Corners", look.keyCornerRadiusDp(),
            look.keyCornerRadiusDp(com.termux.shared.termux.settings.preferences.TermuxPreferenceConstants
                .TERMUX_APP.IN_APP_KEYBOARD_KEY_CORNERS_FOLLOW_GLOBAL), 0f);
        assertTrue("never past the keys' ceiling", look.keyCornerRadiusDp(99) <= com.termux.shared
            .termux.settings.preferences.TermuxPreferenceConstants.TERMUX_APP.MAX_IN_APP_KEYBOARD_KEY_CORNER_RADIUS_DP);
    }

    @Test
    public void inDockedsSheetTheKeyboardWearsTheBarsOpacityAndBlur() {
        boolean[] docked = {true};
        TrmxKeyboardLook sheet = new TrmxKeyboardLook(
            () -> com.termux.app.controlbar.DockedSheet.keyboardLook(docked[0], false), () -> false, store);
        store.setOwn(TrmxSurface.CONTROL_BAR, TrmxProperty.OPACITY, 55);
        store.setOwn(TrmxSurface.CONTROL_BAR, TrmxProperty.BLUR, 36);
        store.setOwn(TrmxSurface.KEYBOARD, TrmxProperty.OPACITY, 80);
        store.setOwn(TrmxSurface.KEYBOARD, TrmxProperty.BLUR, 5);
        assertEquals(55, sheet.worn().opacityPercent);
        assertEquals(store.value(TrmxSurface.CONTROL_BAR, TrmxProperty.BLUR), sheet.worn().blurDp);
        assertEquals(TrmxBlurStops.grainPercent(36), sheet.worn().grainPercent);
        // Floating: the Keyboard look again.
        docked[0] = false;
        assertEquals(80, sheet.worn().opacityPercent);
        assertEquals(5, sheet.worn().blurDp);
    }
}
