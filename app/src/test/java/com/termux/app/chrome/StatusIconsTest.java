package com.termux.app.chrome;

import static org.junit.Assert.assertEquals;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

@RunWith(RobolectricTestRunner.class)
public class StatusIconsTest {

    /** A Frosted Workspace over a pale wallpaper (#546). */
    private static final int PALE = 0xFF9CA5A4;
    private static final int DARK = 0xFF06231F;
    private static final int STAGE = 0xFF303030;
    private static final int SHEET = 0xFFF5F5F5;

    private final List<Boolean> told = new ArrayList<>();
    private final StatusIcons icons = new StatusIcons(told::add);

    @Test public void theIconsFollowTheGroundUnderThem() {
        icons.ground(DARK);
        icons.ground(PALE);
        icons.ground(PALE);
        icons.ground(0);
        icons.ground(DARK);
        assertEquals(Arrays.asList(false, true, false), told);
    }

    /** A Docked top bar as see-through as Clear's shows the wallpaper under the icons, whatever the Dock below stands on. */
    @Test public void throughAClearBarTheGroundStillDecides() {
        icons.ground(PALE);
        icons.bar(0x14202224);
        icons.ground(DARK);
        icons.bar(0x14F5F5F5);
        assertEquals(Arrays.asList(true, false), told);
    }

    /** A wallpaper Android gives no colours for: the bar's own is all there is to go by, until a ground is read. */
    @Test public void withoutAGroundTheBarsOwnColourDecides() {
        icons.bar(0x40F5F5F5);
        icons.ground(0);
        icons.ground(DARK);
        assertEquals(Arrays.asList(true, false), told);
    }

    /** A pale top bar over a dark wallpaper, and the other way round; what covers the launcher covers the bar too. */
    @Test public void aSolidBarBehindTheIconsDecidesOverTheGround() {
        icons.ground(DARK);
        icons.bar(SHEET);
        icons.cover(StatusIcons.Cover.EDIT_MODE, STAGE);
        icons.cover(StatusIcons.Cover.EDIT_MODE, 0);
        icons.barAway(true);
        icons.barAway(false);
        icons.bar(0);
        icons.ground(PALE);
        icons.bar(STAGE);
        assertEquals(Arrays.asList(false, true, false, true, false, true, false, true, false), told);
    }

    @Test public void theDrawersDimCounts() {
        icons.ground(PALE);
        icons.dim(com.termux.app.GlassBackdropTint.colorFor(1f));
        icons.dim(0);
        assertEquals(Arrays.asList(true, false, true), told);
    }

    /** The picker opens over setup, and each hands the icons back to what is under it, measured anew meanwhile. */
    @Test public void whatCoversTheLauncherDecidesUntilItIsGone() {
        icons.ground(DARK);
        icons.cover(StatusIcons.Cover.WALLPAPER_PICKER, SHEET);
        icons.cover(StatusIcons.Cover.SETUP, STAGE);
        icons.ground(PALE);
        icons.cover(StatusIcons.Cover.WALLPAPER_PICKER, 0);
        icons.cover(StatusIcons.Cover.SETUP, 0);
        assertEquals(Arrays.asList(false, true, false, true), told);
    }

    /** On a ground of medium brightness white stayed until it was under 3 to 1, where the dark icons read better already. */
    @Test public void theIconsAreWhicheverReadBetter() {
        icons.ground(0xFF868686);
        icons.ground(0xFF909090);
        assertEquals("white 3.6 and dark 3.4; then white 3.2 and dark 3.6", Arrays.asList(false, true), told);
    }

    /** A rebuilt activity gets the window of the one before, with the icons as they were. */
    @Test public void theFirstAnswerIsAlwaysTold() {
        icons.bar(0);
        icons.barAway(false);
        assertEquals("no bar is no answer", java.util.Collections.emptyList(), told);
        icons.cover(StatusIcons.Cover.SETUP, 0);
        assertEquals(Arrays.asList(false), told);
    }
}
