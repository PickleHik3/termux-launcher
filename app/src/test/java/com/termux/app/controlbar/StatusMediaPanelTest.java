package com.termux.app.controlbar;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import android.app.Activity;
import android.app.Application;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.os.Build;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;

import com.termux.app.chrome.surface.PhysicalSurface;
import com.termux.app.chrome.surface.PhysicalSurfaceViews;
import com.termux.app.statusbar.TopPaneMediaState;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;

/** The Media tab holds the feed's art only while it is in the window, and its paint never keeps it. */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = Build.VERSION_CODES.P, application = Application.class, qualifiers = "w400dp-h800dp-mdpi")
public class StatusMediaPanelTest {

    @Test
    public void detachAfterDrawingArtwork() {
        Activity activity = Robolectric.buildActivity(Activity.class).setup().get();
        PhysicalSurface.Spec spec = PhysicalSurfaceViews.spec(activity, PhysicalSurface.Level.RAISED);
        StatusMediaPanel panel = new StatusMediaPanel(activity, spec, spec.ink, 8f);
        FrameLayout root = new FrameLayout(activity);
        root.addView(panel, new FrameLayout.LayoutParams(300, ViewGroup.LayoutParams.WRAP_CONTENT));
        activity.setContentView(root, new ViewGroup.LayoutParams(400, 800));
        Bitmap art = Bitmap.createBitmap(16, 16, Bitmap.Config.ARGB_8888);
        panel.bind(new TopPaneMediaState("com.music", "Title", "Artist", "Music", art, 0L, 60_000L, true,
            0L, 1, "a", true), null);
        root.measure(View.MeasureSpec.makeMeasureSpec(400, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(800, View.MeasureSpec.EXACTLY));
        root.layout(0, 0, 400, 800);
        root.draw(new Canvas(Bitmap.createBitmap(400, 800, Bitmap.Config.ARGB_8888)));
        assertTrue(panel.holdsArt());
        assertNull(panel.artPaintShader());

        root.removeView(panel);
        assertFalse(panel.holdsArt());
        assertNull(panel.artPaintShader());
    }
}
