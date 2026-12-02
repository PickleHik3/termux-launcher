package com.termux.app.tiling.desktop;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import android.app.Application;
import android.graphics.Rect;
import android.os.Build;
import android.view.View;

import androidx.annotation.NonNull;
import androidx.test.core.app.ApplicationProvider;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = Build.VERSION_CODES.P, application = Application.class)
public class TilingTabStripLookTest {

    private static TilingTabStrip strip() {
        View host = new View(ApplicationProvider.getApplicationContext());
        return new TilingTabStrip(host, new TilingTabStrip.Listener() {
            @Override public void onTabPressed(long windowId) { }
            @Override public void onTabHeld(long windowId, float rawX, float rawY) { }
            @Override public void onGripHeld(long shownId, float rawX, float rawY) { }
            @Override public void onButton(long shownId, @NonNull TilingTabStrip.Button button,
                                           @NonNull Rect anchor) { }
            @Override public void onTabMove(long windowId, int step) { }
            @Override public void onTabDetach(long windowId) { }
        }, 0xFFFFFFFF, 0xFF3366CC, 0xFF000000);
    }

    @Test public void aLookTheStripAlreadyWearsChangesNothing() {
        TilingTabStrip strip = strip();
        assertTrue(strip.setLook(24f, 60));
        assertFalse(strip.setLook(24f, 60));
    }

    @Test public void aNewCornerOrANewOpacityChangesTheLook() {
        TilingTabStrip strip = strip();
        strip.setLook(24f, 60);
        assertTrue(strip.setLook(12f, 60));
        assertTrue(strip.setLook(12f, 90));
        assertFalse(strip.setLook(12f, 90));
    }

    @Test public void theEdgeReadsAsBeforeAtFullGroundAndThinsBelowIt() {
        assertTrue(TilingTabStrip.edgeAlpha(0xD9) == 0x40);
        assertTrue("full opacity draws 0x40", TilingTabStrip.edgeAlpha(255) == 0x40);
        assertTrue(TilingTabStrip.edgeAlpha(0x6C) < 0x40);
    }
}
