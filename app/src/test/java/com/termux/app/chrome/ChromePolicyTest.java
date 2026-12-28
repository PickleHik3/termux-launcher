package com.termux.app.chrome;

import org.junit.Assert;
import org.junit.Test;

/** The chrome module's pure decisions, previously statics on {@code TermuxActivity}. */
public class ChromePolicyTest {

    @Test
    public void testWallpaperReadPromptOnlyAfterAFailedReadThatThePermissionExplains() {
        // The one case worth a dialog: bands want the wallpaper, the read failed, no permission yet.
        Assert.assertTrue(ChromePolicy.shouldPromptForWallpaperRead(true, true, true, false, false));
        // Never asked before a read has actually failed.
        Assert.assertFalse(ChromePolicy.shouldPromptForWallpaperRead(false, true, true, false, false));
        // Bands are not sourcing the wallpaper, so the permission buys nothing.
        Assert.assertFalse(ChromePolicy.shouldPromptForWallpaperRead(true, false, true, false, false));
        // Held already: whatever refused the read, it was not this.
        Assert.assertFalse(ChromePolicy.shouldPromptForWallpaperRead(true, true, true, true, false));
        // Asked once, answered; do not nag.
        Assert.assertFalse(ChromePolicy.shouldPromptForWallpaperRead(true, true, true, false, true));
        // Solid shows no wallpaper through the bands, so it has nothing to ask for.
        Assert.assertFalse(ChromePolicy.shouldPromptForWallpaperRead(true, true, false, false, false));
    }

    @Test
    public void testDockGlassOpacityHasLiteralEndpoints() {
        Assert.assertEquals(0, ChromePolicy.dockGlassBaseAlpha(0f));
        Assert.assertEquals(128, ChromePolicy.dockGlassBaseAlpha(0.5f));
        Assert.assertEquals(255, ChromePolicy.dockGlassBaseAlpha(1f));
        Assert.assertEquals(0, ChromePolicy.dockGlassBaseAlpha(-1f));
        Assert.assertEquals(255, ChromePolicy.dockGlassBaseAlpha(2f));
        Assert.assertEquals(255, ChromePolicy.DOCK_GLASS_BASE_MAX_ALPHA);
    }

    @Test
    public void testKeyboardChinLiftsTheCapsuleAndPadsTheDockedSlab() {
        // Floating in its own frame: the allowance rides on the card's own gap, so the glass
        // still wraps the keys.
        Assert.assertEquals(6, ChromePolicy.keyboardChinBottomMarginPx(true, 6, 0));
        Assert.assertEquals(30, ChromePolicy.keyboardChinBottomMarginPx(true, 6, 24));
        Assert.assertEquals(6, ChromePolicy.keyboardChinBottomPaddingPx(true, 6, 24));
        // A capsule standing in the stack carries no gap of its own — the stack's margin is the
        // shared edge gap — so only the allowance is under it.
        Assert.assertEquals(24, ChromePolicy.keyboardChinBottomMarginPx(true, 0, 24));
        Assert.assertEquals(0, ChromePolicy.keyboardChinBottomMarginPx(true, 0, 0));
        // Docked: no gap under a slab that reaches the screen edge; the keys move up inside it.
        Assert.assertEquals(0, ChromePolicy.keyboardChinBottomMarginPx(false, 6, 24));
        Assert.assertEquals(24, ChromePolicy.keyboardChinBottomPaddingPx(false, 0, 24));
        // A negative allowance can only come from a bad read; it must not eat the card's gap.
        Assert.assertEquals(6, ChromePolicy.keyboardChinBottomMarginPx(true, 6, -10));
        Assert.assertEquals(0, ChromePolicy.keyboardChinBottomPaddingPx(false, 0, -10));
    }

    @Test
    public void aDockedKeyboardsGlassRunsOnUnderACameraAtItsSide() {
        Assert.assertEquals(136, ChromePolicy.keyboardCameraReachPx(false, 136, 0));
        Assert.assertEquals("a card stands beside the camera", 0, ChromePolicy.keyboardCameraReachPx(true, 136, 0));
        Assert.assertEquals("Android's buttons have that side", 0, ChromePolicy.keyboardCameraReachPx(false, 136, 126));
    }

    @Test
    public void testOneBottomEdgeGapForWhateverStandsOnTheEdge() {
        // Floating keeps its card's gap under the dock, the keyboard and the pane alike.
        // The minimal layout keeps the same gap: it is a layout, not a style.
        Assert.assertEquals(6, ChromePolicy.bottomEdgeGapPx(true, 6));
        // Docked is flush.
        Assert.assertEquals(0, ChromePolicy.bottomEdgeGapPx(false, 6));
        // A bad gap reads as none rather than as a pull below the edge.
        Assert.assertEquals(0, ChromePolicy.bottomEdgeGapPx(true, -4));
    }

    @Test
    public void testBlurAndGrainDoNotDependOnTintOpacity() {
        Assert.assertFalse(ChromePolicy.dockBlurEnabled(0));
        Assert.assertTrue(ChromePolicy.dockBlurEnabled(22));
        Assert.assertEquals(0, ChromePolicy.dockGlassGrainAlpha(0));
        Assert.assertEquals(30, ChromePolicy.dockGlassGrainAlpha(50));
        Assert.assertEquals(60, ChromePolicy.dockGlassGrainAlpha(100));
    }

    /**
     * The floating keyboard card with no blur that lets the wallpaper through still wears it
     * (Prism: the wallpaper itself, bent at the rim), as the dock does; an opaque one, or one with
     * no wallpaper to sample, has nothing to show through it. A blurred one wears its frame as
     * before.
     */
    @Test
    public void aClearGlassWithNoBlurStillWearsTheWallpaper() {
        Assert.assertTrue(ChromePolicy.glassWearsFrame(0, 0f, true));
        Assert.assertFalse(ChromePolicy.glassWearsFrame(0, 1f, true));
        Assert.assertFalse(ChromePolicy.glassWearsFrame(0, 0f, false));
        Assert.assertTrue(ChromePolicy.glassWearsFrame(22, 0f, true));
        Assert.assertTrue(ChromePolicy.glassWearsFrame(22, 1f, false));
    }

    /** An ordinary trip to the background is not pressure; the frames stay for the way back. */
    @Test
    public void onlyRealPressureReleasesTheBlurFrames() {
        Assert.assertFalse(ChromePolicy.trimReleasesBlurFrames(
            android.content.ComponentCallbacks2.TRIM_MEMORY_UI_HIDDEN));
        Assert.assertFalse(ChromePolicy.trimReleasesBlurFrames(
            android.content.ComponentCallbacks2.TRIM_MEMORY_BACKGROUND));
        Assert.assertFalse(ChromePolicy.trimReleasesBlurFrames(
            android.content.ComponentCallbacks2.TRIM_MEMORY_RUNNING_CRITICAL));
        Assert.assertTrue(ChromePolicy.trimReleasesBlurFrames(
            android.content.ComponentCallbacks2.TRIM_MEMORY_MODERATE));
        Assert.assertTrue(ChromePolicy.trimReleasesBlurFrames(
            android.content.ComponentCallbacks2.TRIM_MEMORY_COMPLETE));
    }

    /** Window pictures keep through the ordinary departure; real pressure trims them. */
    @Test
    public void realPressureTrimsTheWindowPictures() {
        Assert.assertFalse(ChromePolicy.trimTouchesWindowPictures(
            android.content.ComponentCallbacks2.TRIM_MEMORY_UI_HIDDEN));
        Assert.assertTrue(ChromePolicy.trimTouchesWindowPictures(
            android.content.ComponentCallbacks2.TRIM_MEMORY_RUNNING_LOW));
        Assert.assertTrue(ChromePolicy.trimTouchesWindowPictures(
            android.content.ComponentCallbacks2.TRIM_MEMORY_COMPLETE));
    }
}
