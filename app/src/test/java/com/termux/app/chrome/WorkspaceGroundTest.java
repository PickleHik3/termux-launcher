package com.termux.app.chrome;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;
import static org.junit.Assert.assertNotEquals;

import android.app.Application;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Rect;
import android.os.Build;
import android.view.View;

import com.termux.app.page.PlaceSide;

import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.GraphicsMode;

/**
 * The Wallpaper tint stands around a Workspace's windows and never behind Home, follows the
 * Workspace in as the stack slides, leaves every window out (the developer, 2026-12-12: what is
 * behind a pane is the panes' Opacity's), and reaches the Dock's and bars' glass. The strip is
 * 100 x 200 px; the Workspaces' view its top 160 px, as the desktop ends above the Dock.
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
        strip.setStackPosition(0f, PlaceSide.BELOW);
        Bitmap drawn = draw();
        assertEquals(0, alphaAt(drawn, 50, 10));
        assertEquals("behind the Dock too", 0, alphaAt(drawn, 50, 190));
    }

    @Test
    public void aWorkspaceDarkensTheWholeWallpaper() {
        strip.setStackPosition(1f, PlaceSide.BELOW);
        Bitmap drawn = draw();
        assertEquals(0xCC, alphaAt(drawn, 50, 10));
        assertEquals(0xCC, alphaAt(drawn, 50, 150));
        assertEquals("behind the Dock too", 0xCC, alphaAt(drawn, 50, 190));
        strip.setStackPosition(3f, PlaceSide.BELOW);
        assertEquals("every Workspace alike", 0xCC, alphaAt(draw(), 50, 10));
    }

    @Test
    public void halfWayDownTheTintRidesTheWorkspacesTopEdge() {
        strip.setStackPosition(0.5f, PlaceSide.BELOW);
        Bitmap drawn = draw();
        // Workspace 1's top edge stands at 80 px: Home above it keeps its full brightness.
        assertEquals("Home's half", 0, alphaAt(drawn, 50, 20));
        assertEquals("the Workspace's half", 0xCC, alphaAt(drawn, 50, 140));
        int seam = alphaAt(drawn, 50, 80);
        assertTrue("a soft seam on the edge (" + seam + ")", seam > 0 && seam < 0xCC);
        // HP office, 01-01: behind the Dock it was half there half way, a lighter band under a window without a frame.
        assertEquals("behind the Dock, which it came out from", 0xCC, alphaAt(drawn, 50, 190));
        strip.setStackPosition(0.125f, PlaceSide.BELOW);
        int dock = alphaAt(draw(), 50, 190);
        assertTrue("there it fades in on the first quarter of the way (" + dock + ")", Math.abs(dock - 0x66) <= 2);
    }

    @Test
    public void theTintRunsOnToADockThatSankBelowTheWorkspaces() {
        // The keyboard goes down with the slide: the Dock's top stands at 190, the Workspaces' view
        // still ends at 160. The Workspace's tint goes on to the Dock, with no edge at 160.
        strip.setStackPosition(0.5f, PlaceSide.BELOW);
        strip.setDockCover(190f);
        Bitmap drawn = draw();
        assertEquals("Home's half", 0, alphaAt(drawn, 50, 70));
        assertEquals(0xCC, alphaAt(drawn, 50, 150));
        assertEquals("under the view's bottom", 0xCC, alphaAt(drawn, 50, 185));
        assertEquals("and behind the Dock", 0xCC, alphaAt(drawn, 50, 196));
        assertEquals("the ink reads what is drawn", 0xCC, strip.groundUnder(new Rect(40, 180, 60, 188)) >>> 24);
        // The seam rides the Workspace's top edge, which reaches the Dock too.
        int seam = alphaAt(drawn, 50, 95);
        assertTrue("a soft seam on the edge (" + seam + ")", seam > 0 && seam < 0xCC);
    }

    @Test
    public void besideHomeTheTintRidesTheWorkspacesLeftEdge() {
        strip.setStackPosition(0.5f, PlaceSide.RIGHT);
        Bitmap drawn = draw();
        assertEquals("Home's half", 0, alphaAt(drawn, 10, 80));
        assertEquals("the Workspace's half", 0xCC, alphaAt(drawn, 90, 80));
        // Its view ends at 160: the same seam goes on under it, and the ink reads it there too.
        assertEquals("Home's half under the view", 0, alphaAt(drawn, 10, 185));
        assertEquals("the Workspace's half under the view", 0xCC, alphaAt(drawn, 90, 185));
        assertEquals(0, strip.groundUnder(new Rect(5, 180, 15, 188)) >>> 24);
        assertEquals(0xCC, strip.groundUnder(new Rect(85, 180, 95, 188)) >>> 24);
    }

    /**
     * HP office, 01-01: what shows over the Workspaces' view, behind Android's icons, was the Workspace's
     * already while a line of bare wallpaper still lay between it and the window on its way up.
     */
    @Test
    public void overTheWorkspacesTheTintFollowsTheirEdge() {
        Attached screen = new Attached();
        GroundStripView strip = screen.strip;
        strip.setStack(screen.add(0, 40, 100, 120));
        for (float at : new float[] {0.5f, 0.9f, 0.97f}) {
            strip.setStackPosition(at, PlaceSide.BELOW);
            Bitmap drawn = draw(strip);
            int last = 0;
            for (int y = 0; y < 158; y++) {
                int alpha = alphaAt(drawn, 50, y);
                assertTrue("at " + at + " none below some, y " + y, alpha >= last - 1);
                last = alpha;
            }
            assertEquals("the whole Workspace from its edge down, at " + at, 0xCC,
                alphaAt(drawn, 50, Math.min(157, 40 + Math.round((1f - at) * 120f) + 8)));
            for (int y : new int[] {20, 60, 150}) {
                assertEquals("the ink reads what is drawn, at " + at + ", y " + y, alphaAt(drawn, 50, y),
                    strip.groundUnder(new Rect(40, y, 60, y + 1)) >>> 24, 12);
            }
        }
        strip.setStackPosition(1f, PlaceSide.BELOW);
        assertEquals(0xCC, alphaAt(draw(strip), 50, 2));
        strip.setStackPosition(0f, PlaceSide.BELOW);
        assertEquals(0, alphaAt(draw(strip), 50, 2));
    }

    /** From above it reaches as far as the page does, under the icons only from the first px of the way on. */
    @Test
    public void fromAboveTheTintGoesAsFarDownAsThePage() {
        Attached screen = new Attached();
        screen.strip.setStack(screen.add(0, 40, 100, 120));
        screen.strip.setStackPosition(0.5f, PlaceSide.ABOVE);
        Bitmap drawn = draw(screen.strip);
        assertEquals("under the icons", 0xCC, alphaAt(drawn, 50, 2));
        // The page's bottom edge: 40 + 0.5 * 120 = 100 px.
        assertEquals("up to the page's edge", 0xCC, alphaAt(drawn, 50, 87));
        assertEquals("the page under it", 0, alphaAt(drawn, 50, 113));
        screen.strip.setStackPosition(0.01f, PlaceSide.ABOVE);
        assertEquals("not all at once", 0, alphaAt(draw(screen.strip), 50, 20));
    }

    /** With the Dock at the side the Workspaces' view ends at it: what shows round the Dock goes with the rest. */
    @Test
    public void besideTheWorkspacesTheTintGoesWithTheirEdge() {
        for (int left : new int[] {0, 20}) {
            Attached screen = new Attached();
            screen.strip.setStack(screen.add(left, 0, 80, 200));
            int beside = left == 0 ? 90 : 10;
            screen.strip.setStackPosition(0.5f, PlaceSide.BELOW);
            Bitmap drawn = draw(screen.strip);
            assertEquals("Home's half", 0, alphaAt(drawn, beside, 40));
            assertEquals("the Workspace's half", 0xCC, alphaAt(drawn, beside, 160));
            assertEquals(0xCC, screen.strip.groundUnder(new Rect(beside - 2, 158, beside + 2, 162)) >>> 24);
            assertEquals(0, screen.strip.groundUnder(new Rect(beside - 2, 38, beside + 2, 42)) >>> 24);

            screen.strip.setStackPosition(0.5f, PlaceSide.RIGHT);
            drawn = draw(screen.strip);
            // The page goes across the whole screen, a Dock at the side included, with what lies before its view ahead of it.
            int edge = 50;
            assertEquals("the page before it", 0, alphaAt(drawn, edge - 13, 100));
            for (int x = edge + 13; x < 100; x++) assertEquals("x " + x, 0xCC, alphaAt(drawn, x, 100));
            screen.strip.setStackPosition(1f, PlaceSide.RIGHT);
            assertEquals(0xCC, alphaAt(draw(screen.strip), beside, 100));
            screen.strip.setStackPosition(0f, PlaceSide.RIGHT);
            assertEquals(0, alphaAt(draw(screen.strip), beside, 100));
        }
    }

    /** Android's buttons at the side end the layer the Workspaces stand in before the window does: the ground crosses it all. */
    @Test
    public void besideAndroidsButtonsTheTintStaysOnThePagesEdge() {
        Attached screen = new Attached();
        // The layer is 80 px wide of the strip's 100, a Dock at the side leaves the view 60 of them.
        android.widget.FrameLayout layer = new android.widget.FrameLayout(screen.strip.getContext());
        screen.add(layer, 0, 0, 80, 200);
        View stack = new View(screen.strip.getContext());
        layer.addView(stack, new android.widget.FrameLayout.LayoutParams(60, 200));
        screen.settle();
        screen.strip.setStack(stack);
        screen.strip.setStackBare(true);
        for (float at : new float[] {0.4f, 0.5f, 0.75f, 1f}) {
            screen.strip.setStackPosition(at, PlaceSide.RIGHT);
            Bitmap drawn = draw(screen.strip);
            int edge = Math.round(100f * (1f - at));
            if (edge > 2) assertEquals("the page before it, at " + at, 0, alphaAt(drawn, edge - 2, 100));
            assertTrue("the Workspace's from its edge on, at " + at, alphaAt(drawn, edge + 2, 100) != 0);
        }
    }

    /**
     * Local 2, 01-01: a window with no frame ends in a sharp edge, and what lies over and under it ended in a soft
     * one, whose steps showed as lines.
     */
    @Test
    public void aBareWindowsGroundEndsAsSharpAsTheWindow() {
        strip.setStackBare(true);
        strip.setBareGlass(new android.graphics.drawable.ColorDrawable(0xFF00FF00), 0, 0);
        strip.setStackPosition(0.335f, PlaceSide.RIGHT);
        Bitmap drawn = draw();
        for (int x = 0; x < 100; x++) {
            assertEquals("x " + x, x < 67 ? 0 : 0xFF, alphaAt(drawn, x, 80));
            if (x > 67) assertEquals("x " + x, drawn.getPixel(99, 80), drawn.getPixel(x, 80));
        }
    }

    /** From the Assistant beside Workspace 3 a finger down brings Workspace 2 in from above. */
    @Test
    public void fromAboveTheTintRidesTheWorkspacesBottomEdge() {
        strip.setStackPosition(0.25f, PlaceSide.ABOVE);
        Bitmap drawn = draw();
        // A quarter of the 160 px view has come in: its bottom edge stands at 40.
        assertEquals("the Workspace's part", 0xCC, alphaAt(drawn, 50, 8));
        assertEquals("the page under it", 0, alphaAt(drawn, 50, 100));
        int seam = alphaAt(drawn, 50, 40);
        assertTrue("a soft seam on the edge (" + seam + ")", seam > 0 && seam < 0xCC);
    }

    @Test
    public void homesOwnTintShowsOnHomeAndLetsGoOnAWorkspace() {
        strip.setGrounds(new int[] {0x66000000}, 1, 0);
        strip.setStackHoles(into -> {
            into[0] = 20f; into[1] = 20f; into[2] = 80f; into[3] = 120f; into[4] = 10f;
            return 1;
        });
        strip.setStackPosition(0f, PlaceSide.BELOW);
        Bitmap home = draw();
        assertEquals(0x66, alphaAt(home, 50, 10));
        assertEquals("behind the Dock too", 0x66, alphaAt(home, 50, 190));
        assertEquals(0x66000000, strip.groundUnder(new Rect(0, 10, 10, 20)));

        strip.setStackPosition(1f, PlaceSide.BELOW);
        Bitmap workspace = draw();
        assertEquals("the Workspace's tint alone, not both", 0xCC, alphaAt(workspace, 10, 70));
        assertEquals("a window still shows the wallpaper", 0, alphaAt(workspace, 50, 70));
        assertEquals(TINT, strip.groundUnder(new Rect(0, 140, 10, 150)));
        assertEquals(0, strip.groundAsDrawn(new Rect(45, 65, 55, 75)));

        strip.setStackPosition(0.125f, PlaceSide.BELOW);
        int dock = alphaAt(draw(), 50, 190);
        assertTrue("an eighth of the way, Home's has half gone (" + dock + ")", dock > 0x66 && dock < 0xCC);
    }

    @Test
    public void homesTintMovesWithHomesEdge() {
        // pong 2026-12-15: Home's tint faded everywhere at once, so the part of Home still in
        // sight brightened mid-swipe. It stands where Home stands, as the Workspace's does.
        strip.setGrounds(new int[] {0x66000000}, 1, 0);
        strip.setStackPosition(0.5f, PlaceSide.BELOW);
        Bitmap drawn = draw();
        assertEquals("Home's half keeps Home's tint", 0x66, alphaAt(drawn, 50, 20));
        assertEquals("the Workspace's half has the Workspace's", 0xCC, alphaAt(drawn, 50, 140));
        int seam = alphaAt(drawn, 50, 80);
        assertTrue("a soft seam between (" + seam + ")", seam > 0x66 && seam < 0xCC);

        // A Workspace with no tint of its own: Home's half keeps its tint all the same.
        strip.setStackGround(0);
        strip.setStackPosition(0.25f, PlaceSide.BELOW);
        drawn = draw();
        assertEquals(0x66, alphaAt(drawn, 50, 60));
        assertEquals("the Workspace's part is the wallpaper as it is", 0, alphaAt(drawn, 50, 150));
        assertEquals(0x66000000, strip.groundUnder(new Rect(0, 50, 10, 60)));
        strip.setStackPosition(1f, PlaceSide.BELOW);
        assertEquals("on the Workspace nothing is left of Home's", 0, alphaAt(draw(), 50, 60));
        assertTrue(!strip.followsHoles());
    }

    @Test
    public void homesTintFollowsTheWindowsOnlyMidSwipe() {
        // The holes are followed before every drawn frame while the stack's bands are in sight:
        // mid-swipe with Home's tint, never at rest on Home or on an untinted Workspace.
        strip.setGrounds(new int[] {0x66000000}, 1, 0);
        strip.setStackGround(0);
        strip.setStackHoles(into -> 0);
        strip.setStackPosition(0f, PlaceSide.BELOW);
        assertTrue(!strip.followsHoles());
        strip.setStackPosition(0.25f, PlaceSide.BELOW);
        assertTrue(strip.followsHoles());
        strip.setStackPosition(1f, PlaceSide.BELOW);
        assertTrue(!strip.followsHoles());
    }

    @Test
    public void homesEvenTintGoesUnderThePagesOfLiveGlass() {
        // Home with no tint paints nothing.
        strip.setStackPosition(0f, PlaceSide.BELOW);
        assertTrue(!strip.groundsDiffer());
        assertEquals(0, strip.evenGround());
        // Home's tint, one ground for every page: one colour, which Live glass carries in its
        // ground layer under the pages, so Home's swipes keep their frozen pages layer.
        strip.setGrounds(new int[] {0x66000000, 0x66000000}, 2, 0);
        assertTrue(!strip.groundsDiffer());
        assertEquals(0x66000000, strip.evenGround());
        // Between Home and a Workspace the edge travels: more than one colour.
        strip.setStackPosition(0.5f, PlaceSide.BELOW);
        assertTrue(strip.groundsDiffer());
        // On a Workspace with no tint of its own, nothing is left.
        strip.setStackGround(0);
        strip.setStackPosition(1f, PlaceSide.BELOW);
        assertTrue(!strip.groundsDiffer());
        assertEquals(0, strip.evenGround());
        // Pages whose grounds differ keep their seams.
        strip.setStackPosition(0f, PlaceSide.BELOW);
        strip.setGrounds(new int[] {0x66000000, 0}, 2, 0);
        assertTrue(strip.groundsDiffer());
    }

    @Test
    public void aWindowIsAHoleInTheTint() {
        // One window at 20..80 x 20..120, corners 10 px.
        strip.setStackHoles(into -> {
            into[0] = 20f; into[1] = 20f; into[2] = 80f; into[3] = 120f; into[4] = 10f;
            return 1;
        });
        strip.setStackPosition(1f, PlaceSide.BELOW);
        Bitmap drawn = draw();
        assertEquals("the window shows the wallpaper as its own look says", 0, alphaAt(drawn, 50, 70));
        assertEquals("the gap beside it is tinted", 0xCC, alphaAt(drawn, 10, 70));
        assertEquals("outside the rounded corner it is tinted", 0xCC, alphaAt(drawn, 21, 21));
        assertEquals("a glass over the window reads the tint whole", TINT,
            strip.groundUnder(new Rect(45, 65, 55, 75)));
        assertEquals("what stands inside the window reads it as drawn", 0,
            strip.groundAsDrawn(new Rect(45, 65, 55, 75)));
        assertEquals(TINT, strip.groundAsDrawn(new Rect(0, 140, 10, 150)));
        assertEquals(TINT, strip.groundUnder(new Rect(0, 140, 10, 150)));
    }

    /** A window that fades: the ground comes in where it stands, and not under the window over it. */
    @Test
    public void behindAWindowThatFadesTheTintComesIn() {
        float[] ground = {0.5f};
        strip.setStackHoles(into -> {
            into[0] = 20f; into[1] = 20f; into[2] = 80f; into[3] = 120f; into[4] = 10f; into[5] = ground[0];
            into[6] = 40f; into[7] = 40f; into[8] = 60f; into[9] = 60f; into[10] = 0f; into[11] = 0f;
            return 2;
        });
        strip.setStackPosition(1f, PlaceSide.BELOW);
        Bitmap drawn = draw();
        assertEquals("half of it", 0x66, alphaAt(drawn, 50, 90), 1);
        assertEquals("the window over it shows the wallpaper", 0, alphaAt(drawn, 50, 50));
        assertEquals("round it the tint is laid once", 0xCC, alphaAt(drawn, 10, 70));
        ground[0] = 0.75f;
        strip.followHoles();
        assertEquals("more as the window goes on fading", 0x99, alphaAt(draw(), 50, 90), 1);
    }

    /** A pushed window dissolved to the bare wallpaper, lighter than the margin beside it: the tint comes in as it goes. */
    @Test
    public void aWindowThatDissolvesEndsInTheMarginsTint() {
        for (int side = 0; side < 4; side++) {
            float[] hole = {10f, 20f, 90f, 140f};
            int cut = side;
            strip.setStackHoles(new GroundStripView.Holes() {
                @Override public int outlines(float[] into) {
                    System.arraycopy(hole, 0, into, 0, 4);
                    into[4] = 12f;
                    into[5] = 0f;
                    return 1;
                }

                @Override public void fades(float[] into, int count) {
                    System.arraycopy(hole, 0, into, 0, 4);
                    for (int i = 0; i < 4; i++) into[4 + i] = i == cut ? 40f : 0f;
                }
            });
            strip.setStackPosition(1f, PlaceSide.BELOW);
            Bitmap drawn = draw();
            int edge = Math.round(hole[side]);
            int in = side < 2 ? 1 : -1;
            int[] shown = new int[3];
            for (int i = 0; i < 3; i++) {
                int at = edge + in * i * 20 + (in < 0 ? -1 : 0);
                shown[i] = side % 2 == 0 ? alphaAt(drawn, at, 80) : alphaAt(drawn, 50, at);
            }
            assertEquals("side " + side + ": the margin's at the edge", 0xCC, shown[0], 4);
            assertEquals("side " + side + ": half where half the window is left", 0x66, shown[1], 8);
            assertEquals("side " + side + ": none where it is whole", 0, shown[2], 1);
            // A corner away from that side is still round: the margin's tint outside it, no light notch.
            boolean right = side == 0 || side == 1;
            boolean low = side == 0 || side == 1;
            assertEquals("side " + side + ": outside the corner it keeps", 0xCC,
                alphaAt(drawn, right ? 89 : 10, low ? 139 : 20), 2);
        }
    }

    /** Two sides that fade share a corner: the tint is laid there once, never darker than the margin. */
    @Test
    public void theCornerOfTwoFadesIsNoDarkerThanTheMargin() {
        strip.setStackHoles(new GroundStripView.Holes() {
            @Override public int outlines(float[] into) {
                into[0] = 10f; into[1] = 20f; into[2] = 90f; into[3] = 140f; into[4] = 0f; into[5] = 0f;
                return 1;
            }

            @Override public void fades(float[] into, int count) {
                into[0] = 10f; into[1] = 20f; into[2] = 90f; into[3] = 140f;
                into[4] = 40f; into[5] = 0f; into[6] = 0f; into[7] = 40f;
            }
        });
        strip.setStackPosition(1f, PlaceSide.BELOW);
        Bitmap drawn = draw();
        assertEquals("the corner", 0xCC, alphaAt(drawn, 10, 139), 4);
        assertEquals("half of each is a quarter of the window left", 0x99, alphaAt(drawn, 30, 119), 8);
    }

    /**
     * More windows than the GPU clips by itself are erased from the tint's layer, not clipped:
     * each is still a hole with its round corners, and the gaps between them keep the tint.
     */
    @Test
    public void manyWindowsAreHolesInTheTintToo() {
        // Six windows, two columns of three, corners 6 px.
        strip.setStackHoles(into -> {
            for (int i = 0; i < 6; i++) {
                int at = i * WorkspaceGround.HOLE_STRIDE;
                float left = i % 2 == 0 ? 5f : 55f;
                float top = 5f + (i / 2) * 50f;
                into[at] = left;
                into[at + 1] = top;
                into[at + 2] = left + 40f;
                into[at + 3] = top + 40f;
                into[at + 4] = 6f;
            }
            return 6;
        });
        strip.setStackPosition(1f, PlaceSide.BELOW);
        Bitmap drawn = draw();
        for (int i = 0; i < 6; i++) {
            int x = i % 2 == 0 ? 25 : 75;
            int y = 25 + (i / 2) * 50;
            assertEquals("window " + i + " shows the wallpaper", 0, alphaAt(drawn, x, y));
        }
        assertEquals("the gap between the columns is tinted", 0xCC, alphaAt(drawn, 50, 25));
        assertEquals("the gap between the rows is tinted", 0xCC, alphaAt(drawn, 25, 50));
        assertEquals("outside a rounded corner it is tinted", 0xCC, alphaAt(drawn, 55, 55));
    }

    /**
     * Part way through a fade a bare window's glass is drawn over the whole cover, so every hole
     * meets it, chrome cards beside the stack too: past the GPU's own clips they are erased from
     * its layer, and still none of the glass shows in a window.
     */
    @Test
    public void aFadingBareGlassKeepsOutOfManyHoles() {
        Attached screen = new Attached();
        // Two windows in the stack (0..160), three chrome cards below it.
        screen.strip.setStackHoles(into -> {
            into[0] = 5f; into[1] = 5f; into[2] = 45f; into[3] = 150f; into[4] = 6f;
            into[6] = 55f; into[7] = 5f; into[8] = 95f; into[9] = 150f; into[10] = 6f;
            return 2;
        });
        for (int i = 0; i < 3; i++) screen.strip.setChromeCard(screen.add(5 + i * 32, 170, 28, 20), 4f, true);
        screen.strip.setStackGround(0);
        screen.strip.setStackBare(true);
        screen.strip.setBareGlass(new android.graphics.drawable.ColorDrawable(0xFF00FF00), 10, 0);
        screen.strip.setStackPosition(1f, PlaceSide.BELOW);
        screen.strip.setBareGlassAlpha(128);
        screen.strip.followHoles();
        Bitmap drawn = Bitmap.createBitmap(100, 200, Bitmap.Config.ARGB_8888);
        screen.strip.draw(new Canvas(drawn));
        assertEquals("none in the first window", 0, alphaAt(drawn, 25, 80));
        assertEquals("none in the second", 0, alphaAt(drawn, 75, 80));
        assertTrue("half of it between them (" + alphaAt(drawn, 50, 80) + ")",
            Math.abs(alphaAt(drawn, 50, 80) - 128) <= 2);
    }

    @Test
    public void overlappingWindowsAreOneHole() {
        strip.setStackHoles(into -> {
            into[0] = 10f; into[1] = 10f; into[2] = 60f; into[3] = 100f; into[4] = 0f;
            into[6] = 40f; into[7] = 50f; into[8] = 90f; into[9] = 140f; into[10] = 0f;
            return 2;
        });
        strip.setStackPosition(1f, PlaceSide.BELOW);
        assertEquals("a float over a tile is no darker where they meet", 0, alphaAt(draw(), 50, 75));
    }

    @Test
    public void aGlassOverAWindowShowsTheTintWhole() {
        Attached screen = new Attached();
        // The palette grown from the bar, standing half over a window.
        View palette = screen.add(0, 100, 100, 100);
        float[] at = screen.at(screen.strip);
        screen.strip.setStackHoles(into -> {
            into[0] = at[0]; into[1] = at[1]; into[2] = at[0] + 100f; into[3] = at[1] + 150f; into[4] = 0f;
            return 1;
        });
        screen.strip.setStackPosition(1f, PlaceSide.BELOW);
        Bitmap glass = Bitmap.createBitmap(100, 100, Bitmap.Config.ARGB_8888);
        screen.strip.drawUnder(new Canvas(glass), palette, 0f, 0f, 100f, 100f, 255);
        assertEquals("over the window: no lighter shape", 0xCC, alphaAt(glass, 50, 25));
        assertEquals("beside it, the same", 0xCC, alphaAt(glass, 50, 75));
        float[] paletteAt = screen.at(palette);
        assertEquals("its ink reads what it shows", TINT, screen.strip.groundUnder(new Rect(
            (int) paletteAt[0] + 40, (int) paletteAt[1] + 15, (int) paletteAt[0] + 60, (int) paletteAt[1] + 35)));
        Bitmap drawn = Bitmap.createBitmap(100, 200, Bitmap.Config.ARGB_8888);
        screen.strip.draw(new Canvas(drawn));
        assertEquals("the strip itself still leaves the window out", 0, alphaAt(drawn, 50, 75));
    }

    @Test
    public void aFloatingChromeCardIsAHoleInTheTint() {
        Attached screen = new Attached();
        // The Dock as a card over the Workspace's margin, its glass stored and laying the ground.
        View dock = screen.add(10, 120, 80, 30);
        screen.strip.setChromeCard(dock, 8f, true);
        screen.strip.setStackPosition(1f, PlaceSide.BELOW);
        Bitmap glass = Bitmap.createBitmap(80, 30, Bitmap.Config.ARGB_8888);
        screen.strip.drawUnder(new Canvas(glass), dock, 0f, 0f, 80f, 30f, 255, true);
        assertEquals("its glass lays none of the tint", 0, alphaAt(glass, 40, 15));
        float[] dockAt = screen.at(dock);
        Rect under = new Rect((int) dockAt[0] + 30, (int) dockAt[1] + 10, (int) dockAt[0] + 50,
            (int) dockAt[1] + 20);
        assertEquals("its ink reads what it shows", 0, screen.strip.chromeGroundUnder(under));
        assertEquals("a raised glass over it still shows it whole", TINT, screen.strip.groundUnder(under));
        Bitmap drawn = Bitmap.createBitmap(100, 200, Bitmap.Config.ARGB_8888);
        screen.strip.draw(new Canvas(drawn));
        assertEquals("the strip leaves the card out, so a Live picture records none", 0,
            alphaAt(drawn, 50, 135));
        assertEquals("the margin beside it keeps the tint", 0xCC, alphaAt(drawn, 50, 100));
        screen.strip.setChromeCard(dock, 8f, false);
        drawn = Bitmap.createBitmap(100, 200, Bitmap.Config.ARGB_8888);
        screen.strip.draw(new Canvas(drawn));
        assertEquals("Docked, the frame is the margin and keeps it", 0xCC, alphaAt(drawn, 50, 135));
    }

    @Test
    public void aTopBarSplitRoundTheCameraLeavesTheGapTinted() {
        Attached screen = new Attached();
        // The top spot spans the width; its glass is the card before the camera's gap only.
        View spot = screen.add(new SpanView(screen, 0, 40), 0, 0, 100, 20);
        screen.strip.setChromeCard(spot, 8f, true);
        screen.strip.setStackPosition(1f, PlaceSide.BELOW);
        Bitmap drawn = Bitmap.createBitmap(100, 200, Bitmap.Config.ARGB_8888);
        screen.strip.draw(new Canvas(drawn));
        float[] at = screen.at(spot);
        assertEquals("the card is a hole", 0, alphaAt(drawn, (int) at[0] + 20, (int) at[1] + 10));
        assertEquals("the camera's gap keeps the tint", 0xCC,
            alphaAt(drawn, (int) at[0] + 70, (int) at[1] + 10));
    }

    /**
     * Emulator, 12-22: coming back from Home the Dock goes from two rows to one inside the taller
     * box it is laid out in, and the tint stayed cut to that box: a pale card above the Dock.
     */
    @Test
    public void aDockDrawnShorterThanItsBoxKeepsTheTintAboveIt() {
        Attached screen = new Attached();
        SpanView dock = new SpanView(screen, -1, -1);
        dock.mTop = 20;
        screen.add(dock, 10, 120, 80, 50);
        screen.strip.setChromeCard(dock, 0f, true);
        screen.strip.setStackPosition(1f, PlaceSide.BELOW);
        Bitmap drawn = Bitmap.createBitmap(100, 200, Bitmap.Config.ARGB_8888);
        screen.strip.draw(new Canvas(drawn));
        int top = (int) screen.at(dock)[1];
        assertEquals("above what it draws", 0xCC, alphaAt(drawn, 50, top + 10));
        assertEquals("the Dock itself is a hole", 0, alphaAt(drawn, 50, top + 30));
    }

    /**
     * Emulator, 12-24: a title line drawn in to a few px under the top bar was a little card of its
     * own in the tint, square ends beyond the round corner the two make together.
     */
    @Test
    public void aLineUnderABarIsTheEndOfOneCardWithIt() {
        Attached screen = new Attached();
        SpanView line = new SpanView(screen, -1, -1);
        line.mTop = -40;
        screen.add(line, 10, 60, 80, 30);
        line.setClipBounds(new Rect(0, 0, 80, 4));
        screen.strip.setChromeCard(line, 20f, true);
        screen.strip.setStackPosition(1f, PlaceSide.BELOW);
        Bitmap drawn = Bitmap.createBitmap(100, 200, Bitmap.Config.ARGB_8888);
        screen.strip.draw(new Canvas(drawn));
        float[] at = screen.at(line);
        assertEquals("what shows of it is a hole", 0, alphaAt(drawn, (int) at[0] + 40, (int) at[1] + 1));
        assertEquals("the tint fills the card's round corner", 0xCC, alphaAt(drawn, (int) at[0] + 4, (int) at[1] + 1));
    }

    /**
     * Emulator, 12-22, phone sideways: the keyboard rising from under the screen is cut where
     * Android's navigation begins, and a pale slab of the box it stands in showed below the cut.
     */
    @Test
    public void aKeyboardCutAtTheNavigationKeepsTheTintBelowTheCut() {
        Attached screen = new Attached();
        android.widget.FrameLayout stack = new android.widget.FrameLayout(screen.root.getContext());
        screen.add(stack, 10, 110, 80, 60);
        View keyboard = new View(screen.root.getContext());
        android.widget.FrameLayout.LayoutParams in = new android.widget.FrameLayout.LayoutParams(80, 50);
        in.topMargin = 10;
        stack.addView(keyboard, in);
        screen.settle();
        screen.strip.setChromeCard(keyboard, 0f, true);
        stack.setClipBounds(new Rect(0, -100, 80, 40));
        screen.strip.setStackPosition(1f, PlaceSide.BELOW);
        Bitmap drawn = Bitmap.createBitmap(100, 200, Bitmap.Config.ARGB_8888);
        screen.strip.draw(new Canvas(drawn));
        int top = (int) screen.at(keyboard)[1];
        assertEquals("the keyboard is a hole", 0, alphaAt(drawn, 50, top + 15));
        assertEquals("below where it is cut", 0xCC, alphaAt(drawn, 50, top + 42));
    }

    @Test
    public void aBareWindowsGroundRunsUnderTheChromeWhole() {
        Attached screen = new Attached();
        View bar = screen.add(0, 0, 100, 20);
        screen.strip.setStackPosition(1f, PlaceSide.BELOW);
        int ground = 0xB0102030;
        screen.strip.setStackGround(ground);
        screen.strip.setStackBare(true);
        Bitmap glass = Bitmap.createBitmap(100, 20, Bitmap.Config.ARGB_8888);
        screen.strip.drawUnder(new Canvas(glass), bar, 0f, 0f, 100f, 20f, 255, true);
        assertTrue("the chrome shows the window's ground as the margins do (" + alphaAt(glass, 50, 10) + ")",
            Math.abs(alphaAt(glass, 50, 10) - 0xB0) <= 1);
        float[] barAt = screen.at(bar);
        Rect under = new Rect((int) barAt[0] + 40, (int) barAt[1] + 5, (int) barAt[0] + 60,
            (int) barAt[1] + 15);
        assertEquals("its ink reads what it shows", ground, screen.strip.chromeGroundUnder(under));
    }

    /**
     * The Dock stays while the stack slides: a Workspace leaving for Home whose last strip passes
     * beneath it shows through it by how far the slide has still to go, not whole (pong
     * 2026-12-20: the Dock stayed dark through a slide's slow end after the rest of the screen was
     * Home, then turned bright in one frame).
     */
    @Test
    public void theChromeWearsASlidingWorkspaceByTheShareNotTheStripBeneathIt() {
        Attached screen = new Attached();
        // The Dock inside the Workspaces' view, at its foot, where a Workspace's last strip passes.
        View dock = screen.add(10, 140, 80, 15);
        screen.strip.setChromeCard(dock, 8f, true);
        int ground = 0xB0102030;
        screen.strip.setStackGround(ground);
        screen.strip.setStackBare(true);
        // A tenth of the way from Home: the Workspace stands in the view's last 16 px, under the Dock.
        screen.strip.setStackPosition(0.1f, PlaceSide.BELOW);
        screen.strip.followHoles();

        Bitmap drawn = Bitmap.createBitmap(100, 200, Bitmap.Config.ARGB_8888);
        screen.strip.draw(new Canvas(drawn));
        int tenth = Math.round(0.1f * 0xB0);
        assertTrue("the strip under the Dock lays a tenth of the window's ground ("
            + alphaAt(drawn, 50, 150) + ")", Math.abs(alphaAt(drawn, 50, 150) - tenth) <= 2);
        Bitmap stored = Bitmap.createBitmap(80, 15, Bitmap.Config.ARGB_8888);
        screen.strip.drawUnder(new Canvas(stored), dock, 0f, 0f, 80f, 15f, 255, true);
        assertTrue("and so does a stored Dock (" + alphaAt(stored, 40, 10) + ")",
            Math.abs(alphaAt(stored, 40, 10) - tenth) <= 2);

        screen.strip.setStackPosition(1f, PlaceSide.BELOW);
        screen.strip.followHoles();
        stored = Bitmap.createBitmap(80, 15, Bitmap.Config.ARGB_8888);
        screen.strip.drawUnder(new Canvas(stored), dock, 0f, 0f, 80f, 15f, 255, true);
        assertTrue("on the Workspace the whole ground (" + alphaAt(stored, 40, 10) + ")",
            Math.abs(alphaAt(stored, 40, 10) - 0xB0) <= 1);
    }

    /**
     * Cards that overlap (the fold pills under a Floating Dock grown to the palette's height) lay
     * the window's ground once where they meet, as one card does: each card is drawn by itself.
     */
    @Test
    public void overlappingChromeCardsLayTheGroundOnce() {
        Attached screen = new Attached();
        View dock = screen.add(10, 140, 80, 40);
        View pill = screen.add(20, 150, 30, 10);
        screen.strip.setChromeCard(dock, 8f, true);
        screen.strip.setChromeCard(pill, 4f, true);
        screen.strip.setStackGround(0xB0102030);
        screen.strip.setStackBare(true);
        screen.strip.setStackPosition(1f, PlaceSide.BELOW);
        screen.strip.followHoles();

        Bitmap drawn = Bitmap.createBitmap(100, 200, Bitmap.Config.ARGB_8888);
        screen.strip.draw(new Canvas(drawn));
        assertTrue("the Dock lays the ground", alphaAt(drawn, 70, 170) > 0);
        assertEquals("inside the pill as in the Dock alone", alphaAt(drawn, 70, 170),
            alphaAt(drawn, 35, 155));
    }

    /**
     * A split window: the Floating Dock looks through the windows' glass and ground, as it does
     * over a bare window, while the margins keep the Wallpaper tint (pong 2026-12-18: Prism, the
     * Dock read as raw wallpaper beside panes at Opacity 48 once the bare window split).
     */
    @Test
    public void aSplitWindowsGlassRunsUnderTheFloatingChromeOnly() {
        Attached screen = new Attached();
        // Two framed windows, a margin between them at y 70..80, the Dock below the Workspaces' view.
        screen.strip.setStackHoles(into -> {
            into[0] = 0f; into[1] = 0f; into[2] = 100f; into[3] = 70f; into[4] = 0f;
            into[6] = 0f; into[7] = 80f; into[8] = 100f; into[9] = 150f; into[10] = 0f;
            return 2;
        });
        View dock = screen.add(10, 165, 80, 30);
        screen.strip.setChromeCard(dock, 8f, true);
        screen.strip.setStackPosition(1f, PlaceSide.BELOW);
        int windowGround = 0x80000000;
        // Split: the window's glass is known but runs on to no margin.
        screen.strip.setBareGlass(new android.graphics.drawable.ColorDrawable(0xFF00FF00), 10, 0);
        screen.strip.setBareGlassAlpha(0);
        screen.strip.setChromeSeesWindow(true, windowGround);
        screen.strip.followHoles();

        Bitmap drawn = Bitmap.createBitmap(100, 200, Bitmap.Config.ARGB_8888);
        screen.strip.draw(new Canvas(drawn));
        int underDock = drawn.getPixel(50, 180);
        assertEquals("the Dock stands on the window's glass", 0xFF, underDock >>> 24);
        assertTrue("under the window's ground (" + Integer.toHexString(underDock) + ")",
            Math.abs(((underDock >> 8) & 0xFF) - 0x7F) <= 2);
        assertEquals("the margin keeps the tint", 0xCC, alphaAt(drawn, 50, 75));
        assertEquals("and none of the window's glass", 0, (drawn.getPixel(50, 75) >> 8) & 0xFF);
        assertEquals("the window shows its own", 0, alphaAt(drawn, 50, 30));

        Bitmap chrome = Bitmap.createBitmap(80, 30, Bitmap.Config.ARGB_8888);
        screen.strip.drawUnder(new Canvas(chrome), dock, 0f, 0f, 80f, 30f, 255, true);
        assertEquals("a stored Dock lays the same", underDock, chrome.getPixel(40, 15));
        Bitmap raised = Bitmap.createBitmap(80, 30, Bitmap.Config.ARGB_8888);
        screen.strip.drawUnder(new Canvas(raised), dock, 0f, 0f, 80f, 30f, 255, false);
        assertEquals("raised glass still sees the tint whole", TINT, raised.getPixel(40, 15));

        float[] dockAt = screen.at(dock);
        Rect under = new Rect((int) dockAt[0] + 30, (int) dockAt[1] + 10, (int) dockAt[0] + 50,
            (int) dockAt[1] + 20);
        assertEquals("the Dock's ink reads the window's ground", windowGround,
            screen.strip.chromeGroundUnder(under));
        assertEquals("a raised glass's reads the tint", TINT, screen.strip.groundUnder(under));

        screen.strip.setChromeSeesWindow(false, 0);
        drawn = Bitmap.createBitmap(100, 200, Bitmap.Config.ARGB_8888);
        screen.strip.draw(new Canvas(drawn));
        assertEquals("without a window the card is a hole again", 0, alphaAt(drawn, 50, 180));
    }

    @Test
    public void chromesTintIsWholeOnHomeAndGoesWithTheStack() {
        assertEquals("Home's own tint, as the whole page wears it", 255, WorkspaceGround.chromeAlpha(0f));
        assertEquals("a hole on a Workspace", 0, WorkspaceGround.chromeAlpha(1f));
        int mid = WorkspaceGround.chromeAlpha(0.5f);
        assertTrue("it moves with the swipe (" + mid + ")", mid < 255 && mid > 0);
        assertEquals("past a Workspace it holds", 0, WorkspaceGround.chromeAlpha(2f));
    }

    /**
     * The drawer's stored frost is the raw wallpaper: the ground laid in its overlay darkens it
     * by Home's tint, as the page around it is (Live blur off; pong 2026-12-16).
     */
    @Test
    public void aFrostsOverlayGroundLaysHomesTint() {
        if (!GlassGround.ON) return;
        android.app.Activity activity = org.robolectric.Robolectric
            .buildActivity(android.app.Activity.class).setup().get();
        android.widget.FrameLayout root = new android.widget.FrameLayout(activity);
        activity.setContentView(root);
        GroundStripView strip = new GroundStripView(activity);
        strip.setId(com.termux.R.id.ground_strip);
        root.addView(strip, new android.widget.FrameLayout.LayoutParams(100, 200));
        strip.setGrounds(new int[] {0x66000000}, 1, 0);
        strip.setPosition(0, 100f, 0f);
        android.widget.ImageView frost = new android.widget.ImageView(activity);
        root.addView(frost, new android.widget.FrameLayout.LayoutParams(100, 200));
        org.robolectric.Shadows.shadowOf(android.os.Looper.getMainLooper()).idle();

        GroundUnderGlass ground = GroundUnderGlass.onOverlay(frost, "app-drawer");
        android.graphics.Bitmap drawn = android.graphics.Bitmap.createBitmap(100, 200,
            android.graphics.Bitmap.Config.ARGB_8888);
        ground.draw(new android.graphics.Canvas(drawn));
        org.junit.Assert.assertEquals(0x66, drawn.getPixel(50, 100) >>> 24);
    }

    @Test
    public void theScreenUnderALoneWindowTakesTheColourOfItsKeyboard() {
        Attached screen = new Attached();
        screen.strip.setStackPosition(1f, PlaceSide.BELOW);
        screen.strip.setStackHoles(new LoneWindow(screen, 90));
        screen.strip.setStackBare(true);
        screen.strip.setBelow(0xFF013A4C, 0x66FFFFFF, 1f, 1f, 0xFF013A4C);
        Bitmap drawn = Bitmap.createBitmap(100, 200, Bitmap.Config.ARGB_8888);
        screen.strip.draw(new Canvas(drawn));
        assertEquals("from the window's edge", 0xFF013A4C, drawn.getPixel(50, 91));
        assertEquals("to the screen's", 0xFF013A4C, drawn.getPixel(50, 199));
        assertEquals("not beside or over it", 0, alphaAt(drawn, 50, 89));

        View dock = screen.add(10, 80, 80, 40);
        Bitmap glass = Bitmap.createBitmap(80, 40, Bitmap.Config.ARGB_8888);
        screen.strip.drawUnder(new Canvas(glass), dock, 0, 0, 80, 40, 255);
        assertEquals("glass there stands on it from the same edge", 0xFF013A4C, glass.getPixel(40, 20));
        assertTrue(glass.getPixel(40, 5) != 0xFF013A4C);

        assertEquals("the Dock's ink reads it", 0xFF013A4C, screen.strip.below());
        Rect keyboard = new Rect(10, (int) screen.at(screen.strip)[1] + 120, 90, (int) screen.at(screen.strip)[1] + 160);
        assertEquals(0xFF013A4C, screen.strip.groundUnder(keyboard, 0));
        assertTrue("the keyboard's own glass is under it", screen.strip.keyboardGroundUnder(keyboard, 0, false) != 0xFF013A4C);

        // Turned sideways, the navigation bar's column at the side keeps the wallpaper from top to bottom.
        int column = screen.strip.getRootView().getWidth() - (int) screen.at(screen.strip)[0] - 80;
        screen.strip.setBelowSides(0, column);
        drawn.eraseColor(0);
        screen.strip.draw(new Canvas(drawn));
        assertEquals(0xFF013A4C, drawn.getPixel(79, 150));
        assertTrue("the column", drawn.getPixel(81, 150) != 0xFF013A4C);
        screen.strip.setBelowSides(0, 0);

        // Two windows side by side: the wallpaper shows between them, and goes on under them.
        screen.strip.setStackBare(false);
        assertEquals(0, screen.strip.below());
        drawn.eraseColor(0);
        screen.strip.draw(new Canvas(drawn));
        assertEquals(0xCC000000, drawn.getPixel(50, 150));
    }

    @Test
    public void whatAWindowLeavesToTheKeyboardShowsNoWallpaperWhileTheColourComes() {
        Attached screen = new Attached();
        LoneWindow window = new LoneWindow(screen, 150);
        screen.strip.setStackPosition(1f, PlaceSide.BELOW);
        screen.strip.setStackHoles(window);
        screen.strip.setStackBare(true);
        screen.strip.setBelow(0xFF013A4C, 0x66FFFFFF, 0.2f, 1f, 0xFF013A4C);
        float[] at = screen.at(screen.strip);
        android.graphics.Rect dock = new android.graphics.Rect((int) at[0], (int) at[1] + 95,
            (int) at[0] + 100, (int) at[1] + 135);
        assertEquals("the Dock is over the window still", 0, screen.strip.belowAt(dock));
        window.bottom = 90;
        screen.strip.followHoles();
        assertEquals("and now under it: its ink is read again", 0xFF013A4C, screen.strip.belowAt(dock));

        Bitmap drawn = Bitmap.createBitmap(100, 200, Bitmap.Config.ARGB_8888);
        screen.strip.draw(new Canvas(drawn));
        assertEquals("where the window stood", 0xFF013A4C, drawn.getPixel(50, 120));
        assertTrue("under it the colour is still coming", drawn.getPixel(50, 170) != 0xFF013A4C);

        // The focus goes to a terminal: the colour goes evenly, that band no later than the rest.
        screen.strip.setBelow(0xFF013A4C, 0x66FFFFFF, 0.4f, 0.4f, 0);
        drawn.eraseColor(0);
        screen.strip.draw(new Canvas(drawn));
        assertEquals(drawn.getPixel(50, 170), drawn.getPixel(50, 120));
    }

    @Test
    public void aWindowMakingRoomInTheKeyboardsFirstFrameLeavesNoWallpaper() {
        Attached screen = new Attached();
        LoneWindow window = new LoneWindow(screen, 150);
        screen.strip.setStackPosition(1f, PlaceSide.BELOW);
        screen.strip.setStackHoles(window);
        screen.strip.setStackBare(true);
        screen.strip.setBelow(0xFF013A4C, 0x66FFFFFF, 0f, 1f, 0);
        window.bottom = 90;
        screen.strip.followHoles();
        Bitmap drawn = Bitmap.createBitmap(100, 200, Bitmap.Config.ARGB_8888);
        screen.strip.draw(new Canvas(drawn));
        assertEquals(0xFF013A4C, drawn.getPixel(50, 120));
        assertTrue("the rest comes with the keyboard", drawn.getPixel(50, 170) != 0xFF013A4C);
    }

    @Test
    public void aSwipeToTheNextWorkspaceKeepsTheColourUnderTheWindowWhereItIs() {
        Attached screen = new Attached();
        LoneWindow window = new LoneWindow(screen, 90);
        screen.strip.setStackPosition(1f, PlaceSide.BELOW);
        screen.strip.setStackHoles(window);
        screen.strip.setStackBare(true);
        screen.strip.setBelow(0xFF013A4C, 0x66FFFFFF, 1f, 1f, 0xFF013A4C);
        float[] at = screen.at(screen.strip);
        android.graphics.Rect dock = new android.graphics.Rect((int) at[0], (int) at[1] + 95,
            (int) at[0] + 100, (int) at[1] + 135);

        // Halfway: the window has slid up and the next Workspace's stands lower than the screen's middle.
        window.slide = -50;
        window.next = true;
        screen.strip.followHoles();

        assertEquals("the Dock's ink reads it all the way", 0xFF013A4C, screen.strip.belowAt(dock));
        Bitmap drawn = Bitmap.createBitmap(100, 200, Bitmap.Config.ARGB_8888);
        screen.strip.draw(new Canvas(drawn));
        assertEquals(0xFF013A4C, drawn.getPixel(50, 120));
        assertTrue("what the window left is not filled", drawn.getPixel(50, 60) != 0xFF013A4C);
    }

    /** Its picture of the wallpaper showed through along the Dock's rounded corners, as a thin line. */
    @Test
    public void glassTheColourCoversWholeDoesNotDrawItsPictureUnderIt() {
        Attached screen = new Attached();
        screen.strip.setId(com.termux.R.id.ground_strip);
        LoneWindow window = new LoneWindow(screen, 90);
        screen.strip.setStackPosition(1f, PlaceSide.BELOW);
        screen.strip.setStackHoles(window);
        screen.strip.setStackBare(true);
        screen.strip.setBelow(0xFF013A4C, 0x66FFFFFF, 1f, 1f, 0xFF013A4C);
        View dock = screen.add(10, 95, 80, 40);
        Bitmap wallpaper = Bitmap.createBitmap(4, 4, Bitmap.Config.ARGB_8888);
        wallpaper.eraseColor(0xFFFF0000);
        SharedFrameDrawable picture = new SharedFrameDrawable(wallpaper, new Rect(0, 0, 4000, 4000), null, out -> {
            out[0] = 0;
            out[1] = 0;
        });
        picture.setBounds(0, 0, 80, 40);
        GroundUnderGlass ground = new GroundUnderGlass(dock, "dock");
        ground.attach();
        picture.setGround(ground);

        assertEquals("the Dock at " + dock.getLeft() + "," + dock.getTop() + " of a window " + dock.getRootView().getWidth()
            + " wide", 0, drawnBy(picture));
        screen.strip.setBelow(0xFF013A4C, 0x66FFFFFF, 0.6f, 1f, 0xFF013A4C);
        assertEquals("while the colour comes", 0xFFFF0000, drawnBy(picture));
        screen.strip.setBelow(0xFF013A4C, 0x66FFFFFF, 1f, 1f, 0xFF013A4C);
        window.bottom = 120;
        screen.strip.followHoles();
        assertEquals("over the window", 0xFFFF0000, drawnBy(picture));
    }

    /** Its picture is frosted, which turned a pale colour white under the Dock as the keyboard left. */
    @Test
    public void aLiveGlassUnderTheWindowWearsTheColourItselfNotItsFrostedPicture() {
        Attached screen = new Attached();
        screen.strip.setId(com.termux.R.id.ground_strip);
        LoneWindow window = new LoneWindow(screen, 90);
        screen.strip.setStackPosition(1f, PlaceSide.BELOW);
        screen.strip.setStackHoles(window);
        screen.strip.setStackBare(true);
        screen.strip.setBelow(0xFFEEEEEE, 0x66000000, 1f, 1f, 0xFFEEEEEE);
        View card = screen.add(10, 95, 80, 40);
        GroundUnderGlass below = GroundUnderGlass.belowOnly("live");
        GroundUnderGlass.bind(below, card);
        android.graphics.drawable.Drawable glass = new TrmxGlassWear.BelowOverPicture(
            new android.graphics.drawable.ColorDrawable(0xFFFFFFFF), below,
            new android.graphics.drawable.ColorDrawable(0));
        glass.setBounds(0, 0, 80, 40);

        assertEquals(0xFFEEEEEE, drawnBy(glass));
        window.bottom = 150;
        screen.strip.followHoles();
        assertEquals("over the window its picture", 0xFFFFFFFF, drawnBy(glass));
    }

    private static int drawnBy(android.graphics.drawable.Drawable picture) {
        Bitmap drawn = Bitmap.createBitmap(80, 40, Bitmap.Config.ARGB_8888);
        picture.draw(new Canvas(drawn));
        return drawn.getPixel(40, 20);
    }

    /** A bare window from the strip's top to {@link #bottom}, slid by {@link #slide}; {@link #next}: another follows it. */
    private static final class LoneWindow implements GroundStripView.Holes {
        private final Attached screen;
        float bottom;
        float slide;
        boolean next;

        LoneWindow(Attached screen, float bottom) {
            this.screen = screen;
            this.bottom = bottom;
        }

        @Override public int outlines(float[] into) {
            float[] at = screen.at(screen.strip);
            for (int i = 0; i < (next ? 2 : 1); i++) {
                int from = i * WorkspaceGround.HOLE_STRIDE;
                into[from] = at[0];
                into[from + 1] = at[1] + slide + i * 160;
                into[from + 2] = at[0] + 100;
                into[from + 3] = at[1] + slide + i * 160 + bottom;
                into[from + 4] = 0;
            }
            return next ? 2 : 1;
        }

        @Override public float loneBottom() {
            return screen.at(screen.strip)[1] + bottom;
        }
    }

    @Test
    public void aStackViewOffsetOnScreenPutsTheSeamOnItsEdge() {
        Attached screen = new Attached();
        // The Workspaces' view starts 40 px down (a bar above it) and is 120 px tall.
        screen.strip.setStack(screen.add(0, 40, 100, 120));
        screen.strip.setStackPosition(0.5f, PlaceSide.BELOW);
        Bitmap drawn = Bitmap.createBitmap(100, 200, Bitmap.Config.ARGB_8888);
        screen.strip.draw(new Canvas(drawn));
        // Workspace 1's top edge: 40 + 0.5 * 120 = 100 px, its ground half of what lies over the view above it.
        assertEquals("Home's part inside the view", 0, alphaAt(drawn, 50, 60));
        assertEquals("the Workspace's part", 0xCC, alphaAt(drawn, 50, 150));
        assertEquals("above the view too", 0, alphaAt(drawn, 50, 20));
    }

    /**
     * A strip 100 x 200 px in an attached window, so screen places are real: views added beside it
     * stand where they are put.
     */
    private static final class Attached {
        final GroundStripView strip;
        private final android.widget.FrameLayout root;

        Attached() {
            android.app.Activity activity = org.robolectric.Robolectric.buildActivity(android.app.Activity.class)
                .setup().get();
            root = new android.widget.FrameLayout(activity);
            activity.setContentView(root);
            strip = new GroundStripView(activity);
            root.addView(strip, new android.widget.FrameLayout.LayoutParams(100, 200));
            strip.setGrounds(new int[] {0}, 1, 0);
            strip.setPosition(0, 100f, 0f);
            strip.setStackGround(TINT);
            View stack = new View(activity);
            root.addView(stack, new android.widget.FrameLayout.LayoutParams(100, 160));
            strip.setStack(stack);
            settle();
        }

        View add(int left, int top, int width, int height) {
            return add(new View(root.getContext()), left, top, width, height);
        }

        View add(View view, int left, int top, int width, int height) {
            android.widget.FrameLayout.LayoutParams params = new android.widget.FrameLayout.LayoutParams(width, height);
            params.leftMargin = left;
            params.topMargin = top;
            root.addView(view, params);
            settle();
            return view;
        }

        float[] at(View view) {
            int[] at = new int[2];
            view.getLocationOnScreen(at);
            return new float[] {at[0], at[1]};
        }

        /**
         * Runs what waits, the layout with it. On CI a test's window has come out at 0 x 0 with no layout owed, for a
         * reason not known; then, or with one still owed, it is laid out by hand, at the display's size as ever.
         */
        private void settle() {
            org.robolectric.Shadows.shadowOf(android.os.Looper.getMainLooper()).idle();
            View window = root.getRootView();
            if (!root.isLayoutRequested() && window.getWidth() > 0) return;
            android.util.DisplayMetrics screen = root.getResources().getDisplayMetrics();
            window.measure(View.MeasureSpec.makeMeasureSpec(screen.widthPixels, View.MeasureSpec.EXACTLY),
                View.MeasureSpec.makeMeasureSpec(screen.heightPixels, View.MeasureSpec.EXACTLY));
            window.layout(0, 0, screen.widthPixels, screen.heightPixels);
        }
    }

    @Test
    public void aHoleHasRoundCorners() {
        float[] hole = {0f, 0f, 100f, 100f, 20f};
        assertTrue(WorkspaceGround.inHole(hole, 0, 50f, 50f));
        assertTrue(WorkspaceGround.inHole(hole, 0, 20f, 1f));
        assertTrue("outside the corner's circle", !WorkspaceGround.inHole(hole, 0, 1f, 1f));
        assertTrue(!WorkspaceGround.inHole(hole, 0, 150f, 50f));
    }

    @Test
    public void theShareIsHomeToWorkspaceOne() {
        assertEquals(0f, WorkspaceGround.share(-0.4f), 0f);
        assertEquals(0f, WorkspaceGround.share(Float.NaN), 0f);
        assertEquals(0.25f, WorkspaceGround.share(0.25f), 0f);
        assertEquals(1f, WorkspaceGround.share(2.5f), 0f);
    }

    @Test
    public void homesTintLeavesThePagesOnceTheStackMoves() {
        // Whole on Home (and before any stack move); once the stack moves the stack's bands carry
        // it, so the two tints never stack.
        assertEquals(255, WorkspaceGround.pageAlpha(0f));
        assertEquals(255, WorkspaceGround.pageAlpha(Float.NaN));
        assertEquals(0, WorkspaceGround.pageAlpha(1f));
        assertEquals(0, WorkspaceGround.pageAlpha(2.5f));
        assertEquals(0, WorkspaceGround.pageAlpha(0.25f));
        assertEquals("behind the Dock Home's turns into the Workspace's", 0x99000000,
            WorkspaceGround.outside(0x66000000, TINT, 0.5f));
        assertEquals(TINT, WorkspaceGround.outside(0x66000000, TINT, 1f));
        int home = 0x66000000;
        assertEquals(TINT, WorkspaceGround.over(TINT,
            GlassGround.faded(home, WorkspaceGround.pageAlpha(1f))));
    }

    @Test
    public void aBareWindowsGlassRunsAroundItButNotUnderIt() {
        // One bare window at 0..100 x 20..160: its glass (green here) runs behind the bars and the
        // Dock, never under the window, whose own glass is what shows there.
        strip.setStackHoles(into -> {
            into[0] = 0f; into[1] = 20f; into[2] = 100f; into[3] = 160f; into[4] = 0f;
            return 1;
        });
        strip.setStackGround(0);
        strip.setStackBare(true);
        strip.setBareGlass(new android.graphics.drawable.ColorDrawable(0xFF00FF00), 10, 0);
        strip.setStackPosition(0f, PlaceSide.BELOW);
        assertEquals("Home wears none of it", 0, alphaAt(draw(), 50, 10));
        strip.setStackPosition(1f, PlaceSide.BELOW);
        Bitmap drawn = draw();
        assertEquals("behind Android's status bar", 0xFF00FF00, drawn.getPixel(50, 10));
        assertEquals("behind the Dock", 0xFF00FF00, drawn.getPixel(50, 190));
        assertEquals("the window itself shows its own glass", 0, alphaAt(drawn, 50, 90));
        // Part way through a fade the glass shows at its alpha, still never under the window.
        strip.setBareGlassAlpha(128);
        Bitmap fading = draw();
        assertTrue("half of it behind the status bar", Math.abs(alphaAt(fading, 50, 10) - 128) <= 2);
        assertEquals("green, not something else", 0xFF, (fading.getPixel(50, 10) >> 8) & 0xFF);
        assertEquals("none under the window", 0, alphaAt(fading, 50, 90));
        strip.setBareGlassAlpha(255);
        strip.setBareGlass(null, 0, 0);
        assertEquals("taken away, nothing is left", 0, alphaAt(draw(), 50, 10));
    }

    /** The glass round a window that is framed again is thinned away, not switched to a flat picture first. */
    @Test
    public void aBareWindowsGlassBendsAsFarAsItStandsBare() {
        float[] bend = {-1f};
        strip.setBareGlass(new CurvedGlass(bend), 0, 0);
        strip.setBareCurve(0.08f, new float[] {0f, 20f, 100f, 160f});
        strip.setStackPosition(1f, PlaceSide.BELOW);
        strip.setStackBare(true);
        draw();
        assertEquals(0.08f, bend[0], 0.0001f);
        strip.setStackBareAmount(0.25f);
        draw();
        assertEquals(0.02f, bend[0], 0.0001f);
    }

    private static final class CurvedGlass extends android.graphics.drawable.ColorDrawable
        implements ScreenCurve.Curved {
        private final float[] bend;

        CurvedGlass(float[] bend) {
            super(0xFF00FF00);
            this.bend = bend;
        }

        @Override public void setScreenCurve(float bend, float left, float top, float right, float bottom) {
            this.bend[0] = bend;
        }
    }

    /**
     * Part way between Home and a Workspace the glass is drawn in parts, each in a layer of its own
     * size: they meet with no line between them, wherever the edge stands.
     */
    @Test
    public void midSlideABareWindowsGlassComesInWithNoLineWhereItsPartsMeet() {
        strip.setStackGround(0);
        strip.setStackBare(true);
        strip.setBareGlass(new android.graphics.drawable.ColorDrawable(0xFF00FF00), 10, 0);
        for (float at : new float[] {0.25f, 0.437f, 0.5f, 0.613f, 0.8f}) {
            strip.setStackPosition(at, PlaceSide.BELOW);
            Bitmap drawn = draw();
            int edge = Math.round(160f * (1f - at));
            for (int y = 0; y < 160; y++) {
                assertEquals(at + ": Home none of it, the Workspace all of it, y " + y, y < edge ? 0 : 0xFF,
                    alphaAt(drawn, 50, y));
            }
            assertEquals(at + ": below the view", 0xFF, alphaAt(drawn, 50, 180));
        }
        strip.setStackPosition(0.1f, PlaceSide.BELOW);
        assertEquals("below the view it comes with the first quarter", 102, alphaAt(draw(), 50, 180), 2);
    }

    @Test
    public void theInkReadsTheTintABareWindowsGlassLays() {
        // A bare Linux app's glass is tinted at the Windows Opacity and lays no ground over it: the
        // chrome's ink reads that tint around the window, not the bright wallpaper beneath it.
        strip.setStackHoles(into -> {
            into[0] = 0f; into[1] = 20f; into[2] = 100f; into[3] = 160f; into[4] = 0f;
            return 1;
        });
        strip.setStackPosition(1f, PlaceSide.BELOW);
        strip.setStackGround(0);
        strip.setStackBare(true);
        int darkAt70 = 0xB3101010;
        strip.setBareGlass(new android.graphics.drawable.ColorDrawable(darkAt70), 10, darkAt70);
        assertEquals("behind the status bar", darkAt70, strip.groundAsDrawn(new Rect(40, 0, 60, 20)));
        assertEquals("the window shows its own", 0, strip.groundAsDrawn(new Rect(40, 80, 60, 100)));
        // The chrome's ink is worked out again when what it reads moves: the glass's tint alone
        // moves it, though the Workspace's own ground stays none.
        int dark = strip.inkGround();
        strip.setBareGlass(new android.graphics.drawable.ColorDrawable(darkAt70), 10, 0xB3F0F0F0);
        assertNotEquals("a new tint on the same ground", dark, strip.inkGround());
    }

    @Test
    public void aFrostBlurrierThanTheBareWindowReadsNoneOfItsTint() {
        // Over a frost blurrier than the bare window, the window's glass is not drawn (the frost
        // keeps its own): the ink there reads none of the glass's tint, as a clearer frost does.
        strip.setStackPosition(1f, PlaceSide.BELOW);
        strip.setStackGround(0);
        strip.setStackBare(true);
        int darkAt70 = 0xB3101010;
        strip.setBareGlass(new android.graphics.drawable.ColorDrawable(darkAt70), 10, darkAt70);
        Rect statusBar = new Rect(40, 0, 60, 20);
        assertEquals("a frost as clear as the window", darkAt70, strip.groundUnder(statusBar, 10));
        assertEquals("a blurrier frost", 0, strip.groundUnder(statusBar, 30));
        assertEquals("a blurrier bar", 0, strip.chromeGroundUnder(statusBar, 30));
    }

    @Test
    public void aGlassNoBlurrierThanTheBareWindowSeesThroughIt() {
        Attached screen = new Attached();
        View dock = screen.add(0, 160, 100, 40);
        screen.strip.setStackPosition(1f, PlaceSide.BELOW);
        screen.strip.setStackGround(0);
        screen.strip.setStackBare(true);
        screen.strip.setBareGlass(new android.graphics.drawable.ColorDrawable(0xFF00FF00), 10, 0);
        Bitmap clear = Bitmap.createBitmap(100, 40, Bitmap.Config.ARGB_8888);
        screen.strip.drawUnder(new Canvas(clear), dock, 0f, 0f, 100f, 40f, 255, false, 0);
        assertEquals("a clear Dock shows the window's glass", 0xFF00FF00, clear.getPixel(50, 20));
        Bitmap frosted = Bitmap.createBitmap(100, 40, Bitmap.Config.ARGB_8888);
        screen.strip.drawUnder(new Canvas(frosted), dock, 0f, 0f, 100f, 40f, 255, false, 30);
        assertEquals("a blurrier Dock keeps its own frost", 0, alphaAt(frosted, 50, 20));
    }

    /** Raised glass shows the tint whole, windows and chrome cards included, over a Live picture as over the stored frame. */
    @Test
    public void aRaisedGlassIsAsDarkOverTheWindowsLiveAsStored() {
        Attached screen = new Attached();
        View bar = screen.add(0, 130, 100, 30);
        View card = screen.add(0, 0, 100, 160);
        // A window that has faded 40 % of the way, and one whole, overlapping it.
        screen.strip.setStackHoles(into -> {
            float[] at = screen.at(screen.strip);
            float[] holes = {10, 20, 60, 90, 8, 0.4f, 50, 60, 90, 120, 0, 0f};
            for (int i = 0; i < holes.length; i++) into[i] = holes[i] + (i % 6 < 4 ? at[i % 2] : 0f);
            return 2;
        });
        screen.strip.setStackPosition(1f, PlaceSide.BELOW);
        screen.strip.setChromeCard(bar, 6f, true);
        screen.strip.followHoles();
        Bitmap stored = Bitmap.createBitmap(100, 160, Bitmap.Config.ARGB_8888);
        screen.strip.drawUnder(new Canvas(stored), card, 0f, 0f, 100f, 160f, 255);
        Bitmap live = Bitmap.createBitmap(100, 160, Bitmap.Config.ARGB_8888);
        Canvas beneath = new Canvas(live);
        screen.strip.draw(beneath);
        assertEquals("the strip leaves the window out", 0, alphaAt(live, 75, 105));
        screen.strip.drawOverWindows(beneath);
        for (int[] at : new int[][] {{5, 10}, {75, 105}, {55, 75}, {50, 145}, {30, 40}}) {
            assertEquals("at " + at[0] + ", " + at[1], alphaAt(stored, at[0], at[1]), alphaAt(live, at[0], at[1]), 2);
        }
    }

    /**
     * The Dock goes from its stored frame to a Live picture and back as panes pass beneath it. Over a
     * bare window's glass the two are one: the picture holds what is laid over the stored frame.
     */
    @Test
    public void aLivePictureHoldsTheGroundAsTheStoredFramesGlassShowsIt() {
        Attached screen = new Attached();
        View dock = screen.add(0, 160, 100, 40);
        LoneWindow window = new LoneWindow(screen, 160f);
        screen.strip.setStackHoles(window);
        screen.strip.setStackPosition(1f, PlaceSide.BELOW);
        screen.strip.setStackGround(0x40000000);
        screen.strip.setStackBare(true);
        int tint = 0x80102030;
        screen.strip.setBareGlass(new android.graphics.drawable.ColorDrawable(0xFF00FF00), 10, tint);
        screen.strip.followHoles();
        for (int blur : new int[] {10, 30}) {
            Bitmap stored = Bitmap.createBitmap(100, 40, Bitmap.Config.ARGB_8888);
            screen.strip.drawUnder(new Canvas(stored), dock, 0f, 0f, 100f, 40f, 255, false, blur, blur);
            Bitmap live = Bitmap.createBitmap(100, 200, Bitmap.Config.ARGB_8888);
            screen.strip.drawAs(new Canvas(live), screen.strip.shown(dock, blur));
            assertEquals("blurred at " + blur, Integer.toHexString(stored.getPixel(50, 20)),
                Integer.toHexString(live.getPixel(50, 180)));
        }
        assertEquals("a clearer Dock sees through the window", GroundStripView.Shown.PICTURE,
            screen.strip.shown(dock, 0));
        assertEquals("a sheet over the window too shows one picture", GroundStripView.Shown.PICTURE,
            screen.strip.shown(screen.add(0, 100, 100, 100), 10));
        window.bottom = 162f;
        screen.strip.followHoles();
        assertEquals("the window's edge a px past the Dock's on its way", GroundStripView.Shown.TINT,
            screen.strip.shown(dock, 10));
    }

    /**
     * Going Home and back slides the lone window under the Dock, where it does not stand at rest: the
     * Dock's glass keeps one look all the way, or its colour changed at once as the window came near.
     */
    @Test
    public void theDocksGlassKeepsOneLookWhileALoneWindowSlidesUnderIt() {
        Attached screen = new Attached();
        View dock = screen.add(0, 160, 100, 40);
        LoneWindow window = new LoneWindow(screen, 160f);
        screen.strip.setStackHoles(window);
        screen.strip.setStackPosition(1f, PlaceSide.BELOW);
        screen.strip.setStackBare(true);
        screen.strip.setBareGlass(new android.graphics.drawable.ColorDrawable(0xFF00FF00), 10, 0x80102030);
        screen.strip.followHoles();
        View sheet = screen.add(0, 100, 100, 100);
        for (float slide : new float[] {120f, 60f, 20f, 3f, 0f}) {
            window.slide = slide;
            screen.strip.setStackPosition(1f - slide / 160f, PlaceSide.BELOW);
            screen.strip.followHoles();
            assertEquals(slide + " px short of its place", GroundStripView.Shown.TINT, screen.strip.shown(dock, 10));
            assertEquals("blurrier, " + slide + " px short", GroundStripView.Shown.NONE, screen.strip.shown(dock, 30));
        }
        assertEquals("a sheet the window stands under at rest", GroundStripView.Shown.PICTURE,
            screen.strip.shown(sheet, 10));
    }

    /**
     * A glass whose own frame bends (a clear keyboard under a Look with refraction) draws its bend,
     * edge and rim in that frame. Over a bare window no blurrier, the window's glass reaches it as
     * the tint it lays, never as a picture over the frame: that hid the keyboard's whole card on a
     * Floating Dock (2026-12-18).
     */
    @Test
    public void aGlassWhoseFrameBendsKeepsItsFrameOverABareWindow() {
        Attached screen = new Attached();
        screen.strip.setId(com.termux.R.id.ground_strip);
        View keyboard = screen.add(0, 160, 100, 40);
        screen.strip.setStackPosition(1f, PlaceSide.BELOW);
        screen.strip.setStackGround(0);
        screen.strip.setStackBare(true);
        screen.strip.setBareGlass(new android.graphics.drawable.ColorDrawable(0xFF00FF00), 0, 0);
        GlassSurfaceFactory glass = new GlassSurfaceFactory(new FakeChromeSurfaces(keyboard.getContext()));
        SharedFrameDrawable frame = new SharedFrameDrawable(
            Bitmap.createBitmap(4, 4, Bitmap.Config.ARGB_8888), new Rect(0, 0, 40, 40), null,
            out -> { out[0] = 0; out[1] = 0; });
        GlassStack.Spec clear = GlassStack.Spec.of(0, 0f, 0, 12f,
            new GlassRefraction.Look(9, 14, 60)).withRim(true).withGround(true);
        android.graphics.drawable.Drawable stack = GlassStack.build(glass, clear, 1f, frame, b -> true);
        GroundUnderGlass ground = groundIn(stack);
        if (ground == null) return; // the ground gate is off: nothing is laid over the frame
        GroundUnderGlass.bind(stack, keyboard);
        Bitmap drawn = Bitmap.createBitmap(100, 40, Bitmap.Config.ARGB_8888);
        Canvas canvas = new Canvas(drawn);
        canvas.drawColor(0xFFFF0000); // the frame as its program draws it: bend, edge and rim
        ground.setBounds(0, 0, 100, 40);
        ground.draw(canvas);
        assertEquals("the bent frame shows, not the window's glass laid over it",
            0xFFFF0000, drawn.getPixel(50, 20));
    }

    @androidx.annotation.Nullable
    private static GroundUnderGlass groundIn(android.graphics.drawable.Drawable drawable) {
        if (drawable instanceof GroundUnderGlass) return (GroundUnderGlass) drawable;
        if (drawable instanceof android.graphics.drawable.LayerDrawable) {
            android.graphics.drawable.LayerDrawable layers = (android.graphics.drawable.LayerDrawable) drawable;
            for (int i = 0; i < layers.getNumberOfLayers(); i++) {
                GroundUnderGlass found = groundIn(layers.getDrawable(i));
                if (found != null) return found;
            }
        }
        if (drawable instanceof OutlinedGlass) return groundIn(((OutlinedGlass) drawable).getDrawable());
        return null;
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
        return draw(strip);
    }

    private static Bitmap draw(GroundStripView strip) {
        Bitmap bitmap = Bitmap.createBitmap(100, 200, Bitmap.Config.ARGB_8888);
        strip.draw(new Canvas(bitmap));
        return bitmap;
    }

    private static int alphaAt(Bitmap bitmap, int x, int y) {
        return bitmap.getPixel(x, y) >>> 24;
    }

    /** A card whose glass covers {@code from..to} across it, as the top spot split round the camera. */
    private static final class SpanView extends View implements GroundStripView.GlassSpan {
        private final int mFrom;
        private final int mTo;

        SpanView(Attached screen, int from, int to) {
            super(screen.root.getContext());
            mFrom = from;
            mTo = to;
        }

        int mTop;

        @Override public int glassTopPx() { return mTop; }

        @Override public int glassFromPx() { return mFrom; }

        @Override public int glassToPx() { return mTo; }
    }
}
