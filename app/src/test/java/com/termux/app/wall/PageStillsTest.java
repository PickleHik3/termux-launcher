package com.termux.app.wall;

import com.termux.app.look.WallPagesMigration;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import android.app.Activity;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.os.Build;
import android.view.View;
import android.widget.FrameLayout;

import com.termux.app.chrome.ChromeInk;
import com.termux.app.page.PageKind;
import com.termux.app.page.StartInPolicy;

import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import android.app.Application;

/**
 * Stills (ADR 0015): one page-still policy for every kind. A page is live while its
 * kind's view is bound to it; otherwise its cell shows its last picture, else its card. A
 * binding that moves takes the leaving page's picture first, at half the wall's size; the
 * picture goes when the page is live again or leaves the wall.
 */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = Build.VERSION_CODES.P, application = Application.class)
public class PageStillsTest {

    private static final int WIDTH = 1080;
    private static final int HEIGHT = 1800;

    private static final class Host implements WallFacts, WallHome {
        WallPages pages;
        int homePage;

        @Override public int count() { return Math.max(1, pages.homePages().size()); }
        @Override public int index() { return homePage; }
        @Override public void show(int index) { homePage = index; }
        @Override public int pressPage() { return 0; }
        @Override public float shiftFraction() { return 0f; }
        @Override public boolean reducedMotion() { return true; }
        @Override public WallPages wallPages() { return pages; }
    }

    private Activity activity;
    private Host host;
    private PaneWallController controller;
    private PaneWallLayout wall;
    /** The Home page the frame showed each time it was drawn into a picture. */
    private final List<Integer> drawnOnHomePage = new ArrayList<>();

    @Before public void build() {
        FreshVelocityTrackers.drainPool();
        activity = Robolectric.buildActivity(Activity.class).setup().get();
        host = new Host();
    }

    /** Home pages 1 and 2 on the wall, the frame on Home 1. */
    private void start() {
        host.pages = WallPagesMigration.seed("home", 0, "home", 2);
        PaneWallLayout layout = new PaneWallLayout(activity);
        View terminal = new FrameLayout(activity);
        View widgets = new View(activity) {
            @Override protected void onDraw(Canvas canvas) {
                drawnOnHomePage.add(host.homePage);
            }
        };
        layout.addView(terminal);
        layout.addView(widgets);
        controller = new PaneWallController(layout, host);
        controller.setHome(host);
        controller.attachTerminalPage(terminal);
        controller.refreshPages();
        layout.setPageView(PageKind.HOME, widgets);
        layout.measure(View.MeasureSpec.makeMeasureSpec(WIDTH, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(HEIGHT, View.MeasureSpec.EXACTLY));
        layout.layout(0, 0, WIDTH, HEIGHT);
        wall = controller.wall();
        controller.landOnColdStart(StartInPolicy.START_IN_HOME);
        assertEquals(1, wall.currentPageId());
    }

    private static void idle() {
        org.robolectric.Shadows.shadowOf(android.os.Looper.getMainLooper())
            .idleFor(java.time.Duration.ofMillis(3000L));
    }

    private void goRight() {
        assertTrue(controller.goTo("right"));
        idle();
    }

    private void goLeft() {
        assertTrue(controller.goTo("left"));
        idle();
    }

    // ---- the policy ---------------------------------------------------------------------------

    @Test public void aMovingBindingTakesTheLeavingPagesPictureOnly() {
        assertEquals(1, PageStillPolicy.pictureOnRebind(1, 3));
        assertEquals(-1, PageStillPolicy.pictureOnRebind(3, 3));
        assertEquals(-1, PageStillPolicy.pictureOnRebind(-1, 3));
    }

    // ---- the layout ---------------------------------------------------------------------------

    @Test public void aPageLeftKeepsAHalfSizePictureTakenBeforeTheFrameTurns() {
        start();
        assertNull("no picture yet: its card", wall.cardOf(2).picture());
        goRight();
        assertEquals(2, wall.currentPageId());
        assertTrue(wall.isLive(2));
        // Taken once, while the frame still showed Home page 1 (index 0), not the arriving one.
        assertEquals(Collections.singletonList(0), drawnOnHomePage);
        assertEquals(1, host.homePage);
        PageCardView still = wall.cardOf(1);
        assertNotNull(still);
        Bitmap picture = still.picture();
        assertNotNull(picture);
        assertEquals(WIDTH / 2, picture.getWidth());
        assertEquals(HEIGHT / 2, picture.getHeight());
    }

    @Test public void landingSwapsTheStillForTheViewAndDropsItsPicture() {
        start();
        goRight();
        Bitmap first = wall.cardOf(1).picture();
        goLeft();
        assertEquals(1, wall.currentPageId());
        assertTrue(wall.isLive(1));
        // Page 1 is live again: its picture went, and its still shows nothing of it.
        assertTrue(first.isRecycled());
        assertNull(wall.cardOf(1).picture());
        // Page 2 left: its still is its picture now.
        assertNotNull(wall.cardOf(2).picture());
        assertFalse(wall.isLive(2));
    }

    @Test public void aRemovedPageTakesItsPictureWithIt() {
        start();
        goRight();
        Bitmap first = wall.cardOf(1).picture();
        assertNotNull(first);
        host.pages = host.pages.remove(1).pages;
        controller.refreshPages();
        assertNull(wall.cardOf(1));
        assertTrue(first.isRecycled());
    }

    // ---- the card's ink and type --------------------------------------------------------------

    @Test public void theCardWearsTheChromesInkPolarity() {
        int pale = PageCardView.inkFor(ChromeInk.Polarity.PALE_INK);
        int dark = PageCardView.inkFor(ChromeInk.Polarity.DARK_INK);
        assertTrue(Color.red(pale) > 200 && Color.green(pale) > 200 && Color.blue(pale) > 200);
        assertTrue(Color.red(dark) < 50 && Color.green(dark) < 50 && Color.blue(dark) < 50);
        assertEquals(pale, PageCardView.inkFor(null));
    }

    @Test public void theCardsNameFollowsTheSystemFontScale() {
        android.util.DisplayMetrics metrics = activity.getResources().getDisplayMetrics();
        float at = PageCardView.nameTextPx(metrics);
        assertEquals(16f * metrics.scaledDensity, at, 0.5f);
    }

    /**
     * Motion audit pair 6: a still's picture ({@link PageStillPolicy#pictureSide}), drawn back
     * at twice its size over the live page, covers the wall's side on every layout fixture, and
     * is never more than a pixel short of any side.
     */
    @Test public void aPictureStretchedBackCoversTheLiveSideOnEveryLayout() {
        for (com.termux.app.place.LayoutFixtures.Fixture f
                : com.termux.app.place.LayoutFixtures.ALL) {
            assertEquals(f.toString(), f.widthPx, 2 * PageStillPolicy.pictureSide(f.widthPx));
            assertEquals(f.toString(), f.heightPx, 2 * PageStillPolicy.pictureSide(f.heightPx));
        }
        for (int side = 2; side < 3000; side++) {
            int back = 2 * PageStillPolicy.pictureSide(side);
            assertTrue("side " + side, back <= side && side - back <= 1);
        }
    }
}
