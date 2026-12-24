package com.termux.app.launcher.drawer;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import com.termux.app.launcher.drawer.AppDrawerKeyboardChoreography.Band;
import com.termux.app.launcher.drawer.AppDrawerKeyboardChoreography.Result;

import org.junit.Test;

/**
 * How the keyboard leaves under the drawer in each Dock style. The geometry is a 1080x2400 screen
 * at 3x, the keyboard's card 12px (4dp) below the Dock.
 */
public class AppDrawerKeyboardChoreographyTest {

    private static final float EPS = 1e-4f;

    private static final float DOCK_BOTTOM = 1788f;
    private static final float SCREEN_BOTTOM = 2340f;
    private static final float CAPTURED_GAP = 12f;
    private static final Band KEYBOARD = new Band(1800f, 560f);

    private static Result at(boolean floating, float p) {
        return AppDrawerKeyboardChoreography.resolve(floating, p, KEYBOARD, CAPTURED_GAP, planeBottom(p));
    }

    /** The plane's bottom edge over the transition; at p = 0 it is the Dock's own bottom. */
    private static float planeBottom(float p) {
        return AppDrawerTransitionGeometry.lerp(DOCK_BOTTOM, SCREEN_BOTTOM, p);
    }

    @Test
    public void floatingKeepsTheGapUnderThePlaneIdenticalAtEveryProgress() {
        for (float p : new float[] {0f, 0.25f, 0.5f, 0.75f, 1f}) {
            Result r = at(true, p);
            assertEquals("p=" + p, CAPTURED_GAP, KEYBOARD.topPx + r.clipTopPx - planeBottom(p), 0f);
            assertEquals("p=" + p, 0f, r.translationY, 0f);
        }
    }

    @Test
    public void dockedSlidesTheWholeKeyboardAwayAndFadesIt() {
        float previous = 0f;
        for (int i = 0; i <= 100; i++) {
            Result r = at(false, i / 100f);
            assertEquals(0f, r.clipTopPx, 0f);
            assertTrue(r.translationY >= previous && r.translationY <= KEYBOARD.heightPx);
            previous = r.translationY;
        }
        assertEquals(KEYBOARD.heightPx, at(false, 1f).translationY, EPS);
        assertEquals(0f, at(false, 1f).alpha, EPS);
    }

    @Test
    public void neitherStyleTouchesTheKeyboardAtZeroProgress() {
        for (boolean floating : new boolean[] {true, false}) {
            assertUntouched(at(floating, 0f));
        }
    }

    @Test
    public void theSearchRevealBringsTheKeyboardBackWholeAndNeverTakesAnyBack() {
        for (boolean floating : new boolean[] {true, false}) {
            Result open = at(floating, 1f);
            Result previous = AppDrawerKeyboardChoreography.blendTowardIdentity(open, 0f);
            // Every frame goes through the blend, search keyboard or not: a zero reveal is the input.
            assertEquals(open.translationY, previous.translationY, 0f);
            assertEquals(open.clipTopPx, previous.clipTopPx, 0f);
            assertEquals(open.alpha, previous.alpha, 0f);
            for (int i = 1; i <= 100; i++) {
                Result r = AppDrawerKeyboardChoreography.blendTowardIdentity(open, i / 100f);
                assertTrue(r.translationY <= previous.translationY);
                assertTrue(r.clipTopPx <= previous.clipTopPx);
                assertTrue(r.alpha >= previous.alpha && r.alpha <= 1f);
                previous = r;
            }
            assertUntouched(previous);
            // A spring overshoots: a reveal outside 0..1 is held to it.
            assertUntouched(AppDrawerKeyboardChoreography.blendTowardIdentity(open, 4f));
        }
    }

    private static void assertUntouched(Result r) {
        assertEquals(0f, r.translationY, 0f);
        assertEquals(0f, r.clipTopPx, 0f);
        assertEquals(1f, r.alpha, 0f);
    }
}
