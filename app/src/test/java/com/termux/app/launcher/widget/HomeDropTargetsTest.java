package com.termux.app.launcher.widget;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

import java.util.Arrays;
import java.util.Collections;

public class HomeDropTargetsTest {

    // ---- which targets

    @Test
    public void anUninstallableAppShowsRemoveThenUninstall() {
        assertEquals(Arrays.asList(HomeDropTargets.Target.REMOVE, HomeDropTargets.Target.UNINSTALL),
            HomeDropTargets.targetsFor(false, true));
    }

    @Test
    public void anAppThatCannotBeUninstalledShowsOnlyRemove() {
        assertEquals(Collections.singletonList(HomeDropTargets.Target.REMOVE),
            HomeDropTargets.targetsFor(false, false));
    }

    /** A folder is removed from Home, never uninstalled: its apps stay installed. */
    @Test
    public void aFolderShowsOnlyRemove() {
        assertEquals(Collections.singletonList(HomeDropTargets.Target.REMOVE),
            HomeDropTargets.targetsFor(true, true));
    }

    @Test
    public void onlyAnInstalledUserAppOtherThanThisLauncherCanBeUninstalled() {
        assertTrue(HomeDropTargets.canUninstall(true, true, false, false));
        assertFalse("system app", HomeDropTargets.canUninstall(true, true, true, false));
        assertFalse("this launcher", HomeDropTargets.canUninstall(true, true, false, true));
        assertFalse("gone", HomeDropTargets.canUninstall(true, false, false, false));
        assertFalse("Linux app or launcher entry",
            HomeDropTargets.canUninstall(false, true, false, false));
    }

    // ---- where they sit

    private static final HomeDropTargets.Box BAND = new HomeDropTargets.Box(0, 0, 1000, 100);

    /** Two pills centred as a row with the gap between, each as tall as asked and centred in the band. */
    @Test
    public void twoPillsSitCentredInTheBand() {
        HomeDropTargets.Layout layout = HomeDropTargets.layout(BAND, new int[]{200, 300}, 40, 20, 10);
        assertEquals(new HomeDropTargets.Box(240, 30, 440, 70), layout.pills.get(0));
        assertEquals(new HomeDropTargets.Box(460, 30, 760, 70), layout.pills.get(1));
    }

    /** A band shorter than a pill makes the pill as short as the band. */
    @Test
    public void aShortBandShortensThePills() {
        HomeDropTargets.Layout layout = HomeDropTargets.layout(
            new HomeDropTargets.Box(0, 50, 1000, 80), new int[]{200}, 40, 20, 10);
        assertEquals(new HomeDropTargets.Box(400, 50, 600, 80), layout.pills.get(0));
    }

    /** A label too wide for its share is held to it, so the pills never run into each other. */
    @Test
    public void aWideLabelIsHeldToItsShare() {
        HomeDropTargets.Layout layout = HomeDropTargets.layout(BAND, new int[]{900, 900}, 40, 20, 10);
        assertEquals(490, layout.pills.get(0).width());
        assertTrue(layout.pills.get(0).right <= layout.pills.get(1).left);
        assertTrue(layout.pills.get(1).right <= BAND.right);
    }

    // ---- which one the finger is over

    /** Two pills part at the middle of their gap; the page beside them and over them stays the page's. */
    @Test
    public void aPillAnswersForItselfAndNotForThePageBesideIt() {
        HomeDropTargets.Layout layout = HomeDropTargets.layout(BAND, new int[]{200, 300}, 40, 20, 10);
        assertEquals(-1, HomeDropTargets.hit(layout, 229, 50));
        assertEquals(0, HomeDropTargets.hit(layout, 230, 50));
        assertEquals(0, HomeDropTargets.hit(layout, 449, 99));
        assertEquals(1, HomeDropTargets.hit(layout, 450, 0));
        assertEquals(1, HomeDropTargets.hit(layout, 769, 50));
        assertEquals(-1, HomeDropTargets.hit(layout, 770, 50));
        assertEquals(-1, HomeDropTargets.hit(layout, 300, -1));
        assertEquals(-1, HomeDropTargets.hit(layout, 300, 100));
    }

    @Test
    public void noTargetsOrNoBandAnswerNothing() {
        assertEquals(-1, HomeDropTargets.hit(HomeDropTargets.layout(BAND, new int[0], 40, 20, 10), 5, 5));
        assertEquals(-1, HomeDropTargets.hit(HomeDropTargets.layout(
            new HomeDropTargets.Box(0, 0, 0, 100), new int[]{100}, 40, 20, 10), 0, 5));
    }

    // ---- the band, above the Dock

    private static final HomeDropTargets.Box WINDOW = new HomeDropTargets.Box(0, 0, 1080, 2400);

    /** 48dp tall, its foot 24dp over the Dock: that far up a finger is still putting an icon in the Dock. */
    @Test
    public void theBandStandsClearAboveTheDock() {
        assertEquals(new HomeDropTargets.Box(0, 2000 - 48 - 96, 1080, 2000 - 48),
            HomeDropTargets.band(WINDOW, new HomeDropTargets.Box(20, 2000, 1060, 2300), 60, 2f));
    }

    /** With the Dock along a side the band is the window's foot beside it, on whichever side it is. */
    @Test
    public void besideARailTheBandIsTheWindowsFoot() {
        HomeDropTargets.Box window = new HomeDropTargets.Box(0, 0, 2400, 1080);
        assertEquals(new HomeDropTargets.Box(0, 1020 - 96, 2200, 1020),
            HomeDropTargets.band(window, new HomeDropTargets.Box(2200, 0, 2400, 1080), 60, 2f));
        assertEquals(new HomeDropTargets.Box(200, 1020 - 96, 2400, 1020),
            HomeDropTargets.band(window, new HomeDropTargets.Box(0, 0, 200, 1080), 60, 2f));
    }

    @Test
    public void withNoDockTheBandClearsTheSystemBar() {
        assertEquals(new HomeDropTargets.Box(0, 2340 - 96, 1080, 2340),
            HomeDropTargets.band(WINDOW, null, 60, 2f));
    }

}
