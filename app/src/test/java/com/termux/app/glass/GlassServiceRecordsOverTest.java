package com.termux.app.glass;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import android.app.Activity;
import android.os.Build;
import android.view.View;
import android.widget.FrameLayout;

import androidx.annotation.NonNull;

import com.termux.app.window.FramePipeline;

import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;

/**
 * Glass that records what is beneath it, standing over a view, is what keeps a Linux window off
 * its own layer (ADR 0058): only Live or Snapshot glass, only where its rect meets the view, and
 * only when its recording draws the view's place. A surface still opening, not laid out, counts.
 */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = Build.VERSION_CODES.S)
public class GlassServiceRecordsOverTest {

    private FrameLayout root;
    private View window;
    private GlassService glass;
    /** The views the fake core says each surface records beneath it. */
    private final java.util.Map<View, View> records = new java.util.HashMap<>();
    private int asked;

    @Before
    public void setUp() {
        Activity activity = Robolectric.buildActivity(Activity.class).setup().get();
        root = new FrameLayout(activity);
        activity.setContentView(root);
        window = new View(activity);
        root.addView(window, place(0, 0, 400, 400));
        glass = new GlassService((FramePipeline) null);
        glass.setLiveOn(true);
        glass.setLiveCore(new GlassService.LiveCore() {
            @Override public boolean commitLive() {
                return false;
            }

            @Override public boolean recordsBeneath(@NonNull View surface, @NonNull View view) {
                asked++;
                return records.get(surface) == view;
            }
        });
    }

    private static FrameLayout.LayoutParams place(int left, int top, int width, int height) {
        FrameLayout.LayoutParams lp = new FrameLayout.LayoutParams(width, height);
        lp.leftMargin = left;
        lp.topMargin = top;
        return lp;
    }

    private View surface(String element, GlassKind wants, int left, int top) {
        View surface = new View(root.getContext());
        root.addView(surface, place(left, top, 200, 200));
        glass.register(new GlassEntry(element, surface, wants, GlassEntry.PRIORITY_DOCK), null);
        return surface;
    }

    private void layout() {
        root.measure(View.MeasureSpec.makeMeasureSpec(800, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(800, View.MeasureSpec.EXACTLY));
        root.layout(0, 0, 800, 800);
    }

    @Test
    public void liveGlassOverTheWindowThatRecordsItCounts() {
        records.put(surface("palette", GlassKind.LIVE, 100, 100), window);
        layout();
        assertTrue(glass.recordsOver(window));
    }

    @Test
    public void glassBeneathTheWindowDoesNotCount() {
        // A pane's own glass under the window: its recording never draws the window.
        surface("pane", GlassKind.LIVE, 100, 100);
        layout();
        assertFalse(glass.recordsOver(window));
    }

    @Test
    public void glassElsewhereOnScreenIsNotEvenAsked() {
        records.put(surface("dock", GlassKind.LIVE, 500, 500), window);
        layout();
        assertFalse(glass.recordsOver(window));
        assertEquals(0, asked);
    }

    @Test
    public void storedFrameGlassRecordsNothing() {
        records.put(surface("bar", GlassKind.WALLPAPER, 100, 100), window);
        layout();
        assertFalse(glass.recordsOver(window));
    }

    @Test
    public void glassStillOpeningCountsBeforeItsLayout() {
        layout();
        records.put(surface("palette", GlassKind.LIVE, 500, 500), window);
        assertTrue(glass.recordsOver(window));
    }

    @Test
    public void hiddenGlassDoesNotCount() {
        View palette = surface("palette", GlassKind.LIVE, 100, 100);
        records.put(palette, window);
        palette.setVisibility(View.GONE);
        layout();
        assertFalse(glass.recordsOver(window));
    }

    @Test
    public void aWindowOnItsLayerIsStillAsked() {
        // On its own layer the window's view is INVISIBLE but attached.
        records.put(surface("palette", GlassKind.LIVE, 100, 100), window);
        window.setVisibility(View.INVISIBLE);
        layout();
        assertTrue(glass.recordsOver(window));
    }
}
