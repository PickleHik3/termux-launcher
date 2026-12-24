package com.termux.app.tiling.desktop;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import android.app.Activity;
import android.graphics.Rect;
import android.os.Build;
import android.os.Looper;
import android.view.View;
import android.widget.FrameLayout;

import androidx.annotation.NonNull;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;

import java.util.ArrayList;
import java.util.List;

import static org.robolectric.Shadows.shadowOf;

/**
 * A shell pane's ground is lifted where it stands, at night under a Look that owns a floor, and a
 * pane dressed before its first layout is dressed again once it has one.
 */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = Build.VERSION_CODES.P)
public class PaneLiftTest {

    private static final int BRIGHT = 0xFFF2F0EA;
    private static final int GROUND = 0xFF101418;
    private static final int PALE_INK = 0xFFE6E1E5;
    private static final int LOOK_ALPHA = 77;

    /** A bright wallpaper everywhere, remembering every rect it was read at. */
    private static final class Bright implements PaneLift.Ground {
        boolean pale = true;
        int floorShare = 100;
        int frames;
        @NonNull final List<Rect> read = new ArrayList<>();

        @Override public int windowWallpaper(@NonNull Rect screenRect) {
            read.add(new Rect(screenRect));
            return BRIGHT;
        }

        @Override public int generation() { return frames; }

        @Override public int floorShare() { return floorShare; }

        @Override public boolean holdsPaleInk() { return pale; }
    }

    private static View laidOut(@NonNull FrameLayout host, int left, int top) {
        View frame = new View(host.getContext());
        host.addView(frame, new FrameLayout.LayoutParams(300, 200));
        frame.layout(left, top, left + 300, top + 200);
        return frame;
    }

    private static FrameLayout host() {
        Activity activity = Robolectric.buildActivity(Activity.class).setup().get();
        FrameLayout host = new FrameLayout(activity);
        activity.setContentView(host);
        return host;
    }

    @Test
    public void theGroundLiftsOnlyAtNightUnderALookThatOwnsAFloor() {
        FrameLayout host = host();
        View frame = laidOut(host, 0, 0);
        Bright ground = new Bright();
        PaneLift lift = new PaneLift(ground, () -> { });

        assertTrue("pale ink over a bright wallpaper lifts the ground",
            lift.groundAlpha(frame, LOOK_ALPHA, GROUND, PALE_INK) > LOOK_ALPHA);

        ground.floorShare = 0;
        assertEquals("Clear and Prism keep their Opacity", LOOK_ALPHA,
            lift.groundAlpha(frame, LOOK_ALPHA, GROUND, PALE_INK));

        ground.floorShare = 100;
        ground.pale = false;
        assertEquals("by day the panes are not held to pale ink", LOOK_ALPHA,
            lift.groundAlpha(frame, LOOK_ALPHA, GROUND, PALE_INK));
    }

    /** A pane a Workspace column has slid by a transform is measured where it is drawn. */
    @Test
    public void aPaneMovedByATransformIsMeasuredWhereItStands() {
        FrameLayout root = host();
        FrameLayout column = new FrameLayout(root.getContext());
        root.addView(column, new FrameLayout.LayoutParams(1000, 1000));
        column.layout(0, 0, 1000, 1000);
        com.termux.app.chrome.GlassAnchor.markCarrier(column);
        View frame = laidOut(column, 0, 0);
        Bright ground = new Bright();
        PaneLift lift = new PaneLift(ground, () -> { });
        lift.groundAlpha(frame, LOOK_ALPHA, GROUND, PALE_INK);
        Rect atRest = ground.read.get(ground.read.size() - 1);

        column.setTranslationX(500f);
        lift.groundAlpha(frame, LOOK_ALPHA, GROUND, PALE_INK);
        Rect moved = ground.read.get(ground.read.size() - 1);

        assertEquals(atRest.left + 500, moved.left);
        assertEquals(atRest.width(), moved.width());
    }

    @Test
    public void aPaneDressedBeforeItsLayoutIsDressedAgainOnceItHasOne() {
        FrameLayout host = host();
        View first = new View(host.getContext());
        View second = new View(host.getContext());
        host.addView(first);
        host.addView(second);
        Bright ground = new Bright();
        int[] redressed = {0};
        PaneLift lift = new PaneLift(ground, () -> redressed[0]++);
        int before = lift.generation();

        assertEquals(LOOK_ALPHA, lift.groundAlpha(first, LOOK_ALPHA, GROUND, PALE_INK));
        assertEquals(LOOK_ALPHA, lift.groundAlpha(second, LOOK_ALPHA, GROUND, PALE_INK));
        assertTrue("nothing to read before a layout", ground.read.isEmpty());

        first.layout(0, 0, 300, 200);
        second.layout(0, 200, 300, 400);
        shadowOf(Looper.getMainLooper()).idle();

        assertEquals("both panes laid out, the panes dressed again once", 1, redressed[0]);
        assertTrue("open panes see the move", lift.generation() != before);
    }
}
