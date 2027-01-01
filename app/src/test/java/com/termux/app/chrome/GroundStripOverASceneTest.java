package com.termux.app.chrome;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import android.app.Activity;
import android.graphics.Rect;
import android.graphics.Region;
import android.view.View;
import android.widget.FrameLayout;

import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.GraphicsMode;

/** What the strip tells Android it paints, without which a window over a surface behind it is cut there. */
@RunWith(RobolectricTestRunner.class)
@Config(manifest = Config.NONE, sdk = 34)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
public class GroundStripOverASceneTest {

    private static final int WIDTH = 200, HEIGHT = 400, STATUS_BAR = 30, NAV_BAR = 20;

    private GroundStripView mStrip;

    @Before
    public void setUp() {
        Activity activity = Robolectric.buildActivity(Activity.class).setup().get();
        FrameLayout root = new FrameLayout(activity);
        activity.setContentView(root);
        mStrip = new GroundStripView(activity);
        root.addView(mStrip);
        mStrip.layout(0, STATUS_BAR, WIDTH, HEIGHT - NAV_BAR);
    }

    private Region leftToTheScene() {
        Region region = new Region(0, 0, WIDTH, 2 * HEIGHT);
        mStrip.gatherTransparentRegion(region);
        return region;
    }

    @Test
    public void theStripPaintsTheWholeCoverAndNotItsOwnBoundsAlone() {
        int[] screen = new int[2];
        ((View) mStrip.getParent()).getLocationOnScreen(screen);
        mStrip.setCover(new Rect(screen[0], screen[1], screen[0] + WIDTH, screen[1] + HEIGHT));
        int[] window = new int[2];
        ((View) mStrip.getParent()).getLocationInWindow(window);
        Region left = leftToTheScene();
        assertFalse("behind the status icons", left.contains(window[0] + 10, window[1] + 5));
        assertFalse("under the gesture bar", left.contains(window[0] + 10, window[1] + HEIGHT - 5));
    }

    @Test
    public void withNoCoverItPaintsItsOwnBounds() {
        int[] window = new int[2];
        mStrip.getLocationInWindow(window);
        Region left = leftToTheScene();
        assertTrue(left.contains(window[0] + 10, window[1] - 5));
        assertFalse(left.contains(window[0] + 10, window[1] + 10));
    }

    /** Android asks again at a layout only, so another cover asks for one, and the same one for none. */
    @Test
    public void anotherCoverIsHeardOf() {
        mStrip.setCover(new Rect(0, 0, WIDTH, HEIGHT));
        mStrip.layout(0, STATUS_BAR, WIDTH, HEIGHT - NAV_BAR);
        mStrip.setCover(new Rect(0, 0, WIDTH, HEIGHT));
        assertFalse(mStrip.isLayoutRequested());
        mStrip.setCover(new Rect(0, 0, HEIGHT, WIDTH));
        assertTrue(mStrip.isLayoutRequested());
    }
}
