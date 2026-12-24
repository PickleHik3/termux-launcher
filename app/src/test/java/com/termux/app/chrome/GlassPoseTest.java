package com.termux.app.chrome;

import android.app.Application;
import android.content.Context;
import android.os.Build;
import android.view.View;
import android.widget.FrameLayout;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

/**
 * A slab's pose (#318), read off the views it is drawn in: a turn is one, a slide is none.
 */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = Build.VERSION_CODES.P, application = Application.class)
public class GlassPoseTest {

    private static final int WIDTH = 1080;

    /** A host of pages, like the wall and Home's widget pane. */
    private static final class Pages extends FrameLayout implements GlassPose.Pages {
        Pages(Context context) {
            super(context);
        }
    }

    @Test
    public void aScaleNoTransitionGaveIsNotAPose() {
        // The Appearance editor holds the whole window small at rest; the glass keeps its look.
        Context context = RuntimeEnvironment.getApplication();
        FrameLayout root = new FrameLayout(context);
        FrameLayout page = new FrameLayout(context);
        View slab = new View(context);
        root.addView(page);
        page.addView(slab);
        root.setScaleX(0.8f);
        root.setScaleY(0.8f);
        page.setScaleX(0.8f);
        GlassPose pose = new GlassPose();
        GlassPose.read(slab, pose);
        assertTrue(pose.isRest());
        // A turn anywhere on the way up is one: the press rig on a pane's frame, the plank.
        slab.setRotationX(1.1f);
        page.setRotationY(6f);
        GlassPose.read(slab, pose);
        assertEquals((float) Math.sin(Math.toRadians(6f)), pose.tiltX, 1e-6f);
        assertEquals((float) -Math.sin(Math.toRadians(1.1f)), pose.tiltY, 1e-6f);
    }

    @Test
    public void aTurnUnderTheRestOrAScaleNearOneIsExactlyRest() {
        float[] t = new float[2];
        GlassPose.tiltVector(0.02f, -0.03f, t);
        assertEquals(0f, t[0], 0f);
        assertEquals(0f, t[1], 0f);
        GlassPose.tiltVector(Float.NaN, 3f, t);
        assertEquals(0f, t[0], 0f);
        assertEquals(0f, t[1], 0f);
        GlassPose.tiltVector(0f, GlassPose.TILT_REST_DEG * 2f, t);
        assertTrue(t[0] > 0f);
        GlassPose pose = new GlassPose();
        GlassPose.fromViewProperties(0.02f, 0.03f, 1f + GlassPose.SCALE_REST / 2f, pose);
        assertTrue(pose.isRest());
        GlassPose.fromViewProperties(0f, 0f, Float.NaN, pose);
        assertTrue(pose.isRest());
        GlassPose.fromViewProperties(0f, 0f, 0.9f, pose);
        assertFalse(pose.isRest());
        pose.reset();
        assertTrue(pose.isRest());
    }
}
