package com.termux.app.dock;

import com.termux.app.place.Element;
import com.termux.app.terminal.AccessoryStackLayoutPolicy;

import org.junit.Test;

import java.util.Arrays;
import java.util.List;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

/**
 * When the pinned-apps row is a lone band on the dock's sheet, and the band that lone row is.
 */
public class DockAppsRowFoldTest {

    private static final float[] DENSITIES = {1f, 2f, 2.625f, 2.75f, 3f, 3.5f};
    private static final boolean[] STYLES = {false, true};

    private static List<Element> stack(Element... bottomOutermostFirst) {
        return Arrays.asList(bottomOutermostFirst);
    }

    private static DockLayout layout(List<Element> bottom, boolean capsule, float scale,
                                     float density) {
        return DockLayoutPolicy.compute(DockLayoutPolicy.DockInputs.builder()
            .preferencesAvailable(true)
            .capsule(capsule)
            .appsRowEnabledPref(bottom.contains(Element.APPS))
            .azRowEnabledPref(bottom.contains(Element.AZ))
            .appsRowAlone(DockLayoutPolicy.appsRowAloneOnDock(bottom))
            .appsRowNextToCanvas(!bottom.isEmpty()
                && bottom.get(bottom.size() - 1) == Element.APPS)
            .rowOverAz(AccessoryStackLayoutPolicy.rowOverAz(bottom))
            .rowUnderAz(AccessoryStackLayoutPolicy.rowUnderAz(bottom))
            .density(density)
            .barHeightScale(scale)
            .baseToolbarHeightPx(DockLayoutPolicy.baseToolbarHeightPx(density))
            .build());
    }

    private static float[] sizes(boolean capsule) {
        return new float[] {DockLayoutPolicy.minUsefulScale(), 2.18f,
            DockLayoutPolicy.maxUsefulScale(capsule)};
    }

    @Test
    public void theRowAloneOnTheSheetIsAlone() {
        assertTrue(DockLayoutPolicy.appsRowAloneOnDock(stack(Element.APPS)));
        // A status bar next to the canvas keeps its own glass and was never on the sheet.
        assertTrue(DockLayoutPolicy.appsRowAloneOnDock(stack(Element.APPS, Element.STATUS)));
    }

    @Test
    public void anyOtherBandStillShares() {
        assertFalse(DockLayoutPolicy.appsRowAloneOnDock(stack(Element.AZ, Element.APPS)));
        assertFalse(DockLayoutPolicy.appsRowAloneOnDock(stack(Element.STATUS, Element.APPS)));
        assertFalse(DockLayoutPolicy.appsRowAloneOnDock(stack(Element.AZ)));
        assertFalse(DockLayoutPolicy.appsRowAloneOnDock(stack()));
    }

    /**
     * Pong (420dpi) in a window with the letters off, at min, the shipped default and max, in px:
     * the apps band is Home's lone band. It was the shared band before, 36, 55 and 71dp Docked and
     * 40, 55 and 70dp Floating; it is 45, 64 and 81dp Docked and 46, 62 and 80dp Floating.
     */
    @Test
    public void pongsWindowAppsBandIsHomes() {
        float density = 2.625f;
        int[] docked = {118, 168, 212};
        int[] floating = {122, 162, 210};
        List<Element> window = stack(Element.APPS);
        for (boolean capsule : STYLES) {
            float[] scales = sizes(capsule);
            for (int i = 0; i < scales.length; i++) {
                assertEquals((capsule ? "Floating " : "Docked ") + scales[i],
                    (capsule ? floating : docked)[i],
                    layout(window, capsule, scales[i], density).appsRowBandPx);
            }
        }
    }
}
