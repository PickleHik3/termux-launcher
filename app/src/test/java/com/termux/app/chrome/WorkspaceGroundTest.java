package com.termux.app.chrome;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import android.app.Application;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Rect;
import android.os.Build;
import android.view.View;

import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.GraphicsMode;

/**
 * The Wallpaper tint stands behind a Workspace and never behind Home, follows the Workspace in
 * as the stack slides, and never darkens glass (the developer, 2026-12-12: the panes' glass has
 * its own controls). The strip is 100 x 200 px; the Workspaces' view its top 160 px, as the
 * desktop ends above the Dock.
 */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = Build.VERSION_CODES.P, application = Application.class, qualifiers = "mdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
public class WorkspaceGroundTest {

    private static final int TINT = 0xCC000000;

    private GroundStripView strip;

    @Before
    public void setUp() {
        Application context = RuntimeEnvironment.getApplication();
        strip = new GroundStripView(context);
        strip.layout(0, 0, 100, 200);
        View stack = new View(context);
        stack.layout(0, 0, 100, 160);
        // Home's own ground: the wallpaper as it is.
        strip.setGrounds(new int[] {0}, 1, 0);
        strip.setPosition(0, 100f, 0f);
        strip.setStack(stack);
        strip.setStackGround(TINT);
    }

    @Test
    public void homeKeepsTheWallpaperAsItIs() {
        strip.setStackPosition(0f, false);
        Bitmap drawn = draw();
        assertEquals(0, alphaAt(drawn, 50, 10));
        assertEquals("behind the Dock too", 0, alphaAt(drawn, 50, 190));
    }

    @Test
    public void aWorkspaceDarkensTheWholeWallpaper() {
        strip.setStackPosition(1f, false);
        Bitmap drawn = draw();
        assertEquals(0xCC, alphaAt(drawn, 50, 10));
        assertEquals(0xCC, alphaAt(drawn, 50, 150));
        assertEquals("behind the Dock too", 0xCC, alphaAt(drawn, 50, 190));
        strip.setStackPosition(3f, false);
        assertEquals("every Workspace alike", 0xCC, alphaAt(draw(), 50, 10));
    }

    @Test
    public void halfWayDownTheTintRidesTheWorkspacesTopEdge() {
        strip.setStackPosition(0.5f, false);
        Bitmap drawn = draw();
        // Workspace 1's top edge stands at 80 px: Home above it keeps its full brightness.
        assertEquals("Home's half", 0, alphaAt(drawn, 50, 20));
        assertEquals("the Workspace's half", 0xCC, alphaAt(drawn, 50, 140));
        int seam = alphaAt(drawn, 50, 80);
        assertTrue("a soft seam on the edge (" + seam + ")", seam > 0 && seam < 0xCC);
        int dock = alphaAt(drawn, 50, 190);
        assertTrue("where no Workspace stands it fades in (" + dock + ")", Math.abs(dock - 0x66) <= 2);
    }

    @Test
    public void besideHomeTheTintRidesTheWorkspacesLeftEdge() {
        strip.setStackPosition(0.5f, true);
        Bitmap drawn = draw();
        assertEquals("Home's half", 0, alphaAt(drawn, 10, 80));
        assertEquals("the Workspace's half", 0xCC, alphaAt(drawn, 90, 80));
    }

    @Test
    public void glassNeverDrawsTheTint() {
        strip.setStackPosition(1f, false);
        Bitmap glass = Bitmap.createBitmap(100, 160, Bitmap.Config.ARGB_8888);
        strip.drawUnder(new Canvas(glass), new View(RuntimeEnvironment.getApplication()), 0f, 0f,
            100f, 160f, 255);
        assertEquals("a pane's glass shows its own look, not the tint", 0, alphaAt(glass, 50, 80));
    }

    @Test
    public void theInkKnowsTheTintOnAWorkspace() {
        strip.setStackPosition(1f, false);
        assertEquals(TINT, strip.groundUnder(new Rect(40, 40, 60, 60)));
        strip.setStackPosition(0f, false);
        assertEquals(0, strip.groundUnder(new Rect(40, 40, 60, 60)));
    }

    @Test
    public void theShareIsHomeToWorkspaceOne() {
        assertEquals(0f, WorkspaceGround.share(-0.4f), 0f);
        assertEquals(0f, WorkspaceGround.share(Float.NaN), 0f);
        assertEquals(0.25f, WorkspaceGround.share(0.25f), 0f);
        assertEquals(1f, WorkspaceGround.share(2.5f), 0f);
    }

    @Test
    public void overLaysOneColourOnAnother() {
        assertEquals(TINT, WorkspaceGround.over(TINT, 0));
        assertEquals(0xFF102030, WorkspaceGround.over(0, 0xFF102030));
        assertEquals(0xFF000000, WorkspaceGround.over(0xFF000000, 0xFF102030));
        int half = WorkspaceGround.over(0x80000000, 0xFFFFFFFF);
        assertEquals(0xFF, half >>> 24);
        assertTrue(Math.abs(((half >> 16) & 0xFF) - 0x7F) <= 1);
    }

    private Bitmap draw() {
        Bitmap bitmap = Bitmap.createBitmap(100, 200, Bitmap.Config.ARGB_8888);
        strip.draw(new Canvas(bitmap));
        return bitmap;
    }

    private static int alphaAt(Bitmap bitmap, int x, int y) {
        return bitmap.getPixel(x, y) >>> 24;
    }
}
