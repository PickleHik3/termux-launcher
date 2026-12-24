package com.termux.app.controlbar;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import com.termux.app.place.KeyboardScene;
import com.termux.app.place.SeamFade;

import org.junit.Test;

/**
 * The bar riding on the keyboard is a two-phase number (#427; motion invariants, "one owner per
 * two-phase number"): the bar is laid out at its rest's answer ({@link
 * ControlBarPlacement#settledBottomPx}) and moved frame by frame from the keyboard's own
 * translation. Both read its one number ({@link KeyboardScene#keyboardTranslationPx}); at each rest the ride is zero, on every frame
 * between the bar stands its gap above the keyboard's drawn top, and the frame the new rest is laid
 * out draws the bar where the last frame of the reveal did.
 */
public class ControlBarRideParityTest {

    private static final int STEPS = 32;
    private static final int GAP = 18;
    /** Keys, gesture navigation, three-button navigation; a keyboard shorter than the navigation. */
    private static final int[][] CASES = {{720, 48}, {720, 126}, {900, 0}, {40, 126}};

    @Test
    public void atEachRestTheBarIsWhereItIsLaidOut() {
        for (int[] c : CASES) {
            int kb = c[0];
            int nav = c[1];
            for (boolean up : new boolean[] {false, true}) {
                float rest = KeyboardScene.keyboardTranslationPx(up ? 1f : 0f, kb);
                int settled = ControlBarPlacement.settledBottomPx(nav, kb, rest, GAP);
                assertEquals(0f, ControlBarPlacement.rideTyPx(settled, nav, kb, rest, GAP), 0f);
            }
        }
    }

    @Test
    public void onEveryFrameOfTheRevealTheBarStandsOnTheKeyboard() {
        for (int[] c : CASES) {
            int kb = c[0];
            int nav = c[1];
            int laidOut = ControlBarPlacement.settledBottomPx(nav, kb,
                KeyboardScene.keyboardTranslationPx(0f, kb), GAP);
            float last = -1f;
            for (int i = 0; i <= STEPS; i++) {
                float reveal = SeamFade.share(i / (float) STEPS);
                float ty = KeyboardScene.keyboardTranslationPx(reveal, kb);
                float barBottom = laidOut - ControlBarPlacement.rideTyPx(laidOut, nav, kb, ty, GAP);
                float keyboardTop = kb - ty;
                // Its gap above the keys, and never into Android's navigation.
                assertEquals("kb " + kb + " nav " + nav + " reveal " + reveal,
                    Math.max(keyboardTop, nav) + GAP, barBottom, 0.01f);
                assertTrue(barBottom >= last);
                last = barBottom;
            }
        }
    }

    @Test
    public void theNewRestsLayoutDrawsTheBarWhereTheRevealsLastFrameDid() {
        for (int[] c : CASES) {
            int kb = c[0];
            int nav = c[1];
            for (boolean up : new boolean[] {false, true}) {
                int from = ControlBarPlacement.settledBottomPx(nav, kb,
                    KeyboardScene.keyboardTranslationPx(up ? 0f : 1f, kb), GAP);
                int to = ControlBarPlacement.settledBottomPx(nav, kb,
                    KeyboardScene.keyboardTranslationPx(up ? 1f : 0f, kb), GAP);
                float lastTy = KeyboardScene.keyboardTranslationPx(up ? 1f : 0f, kb);
                float lastFrame = from - ControlBarPlacement.rideTyPx(from, nav, kb, lastTy, GAP);
                float landed = to - ControlBarPlacement.rideTyPx(to, nav, kb, KeyboardScene.keyboardTranslationPx(up ? 1f : 0f, kb), GAP);
                assertEquals(lastFrame, landed, 0.5f);
            }
        }
    }
}
