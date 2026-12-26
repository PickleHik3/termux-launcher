package com.termux.app.chrome;

import static org.junit.Assert.assertEquals;

import android.graphics.Color;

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

    /** A pale top bar over a dark wallpaper, and the other way round; what covers the launcher covers the bar too. */
    @Test public void theBarBehindTheIconsDecidesOverTheGround() {
        icons.ground(DARK);
        icons.onBar(0xFF1B1B1F);
        icons.cover(StatusIcons.Cover.EDIT_MODE, STAGE);
        icons.cover(StatusIcons.Cover.EDIT_MODE, 0);
        icons.barAway(true);
        icons.barAway(false);
        icons.onBar(0);
        icons.ground(PALE);
        icons.onBar(Color.WHITE);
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

    /** A rebuilt activity gets the window of the one before, with the icons as they were. */
    @Test public void theFirstAnswerIsAlwaysTold() {
        icons.cover(StatusIcons.Cover.SETUP, 0);
        assertEquals(Arrays.asList(false), told);
    }
}
