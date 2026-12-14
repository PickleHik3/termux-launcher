package com.termux.app.terminal;

import static org.junit.Assert.assertEquals;

import android.graphics.Bitmap;
import android.graphics.ColorFilter;
import android.graphics.Rect;
import android.graphics.drawable.Drawable;
import android.widget.FrameLayout;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.termux.app.chrome.GlassRefraction;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;

/**
 * The edge light runs along the rect the slab's program is given, and the frame's rounded clip
 * cuts away whatever of it lies outside the arcs: the rect's radius has to be the clip's at the
 * slab's present size, whenever the slab was dressed.
 */
@RunWith(RobolectricTestRunner.class)
public class PaneGlassRimRadiusTest {

    /**
     * A new pane is dressed as it is attached, before its first layout: capped against a frame
     * of no size the radius was 0, and nothing re-dressed it after layout, so the light ran round
     * a square rect and the clip cut it off at every corner arc.
     */
    @Test
    public void aSlabDressedBeforeLayoutDrawsItsRectAtTheLaidOutRadius() {
        FrameLayout frame = new FrameLayout(RuntimeEnvironment.getApplication());
        PaneGlassBackdropView slab = new PaneGlassBackdropView(RuntimeEnvironment.getApplication());
        frame.addView(slab, new FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT,
            FrameLayout.LayoutParams.MATCH_PARENT));
        Style style = new Style();

        PaneGlass.apply(style, frame, slab, 47f, true);
        frame.layout(0, 0, 400, 300);
        slab.layout(0, 0, 400, 300);

        assertEquals(47f, slab.rectRadiusPx(), 0f);
    }

    /** A frame resized small enough to cap its corner caps the slab's rect with it, undressed. */
    @Test
    public void aResizeThatCapsTheCornerReachesTheRectWithoutARedress() {
        FrameLayout frame = new FrameLayout(RuntimeEnvironment.getApplication());
        PaneGlassBackdropView slab = new PaneGlassBackdropView(RuntimeEnvironment.getApplication());
        Style style = new Style();
        frame.layout(0, 0, 400, 300);
        slab.layout(0, 0, 400, 300);
        PaneGlass.apply(style, frame, slab, 47f, true);
        assertEquals(47f, slab.rectRadiusPx(), 0f);

        frame.layout(0, 0, 400, 90);
        slab.layout(0, 0, 400, 90);

        assertEquals(PaneShape.radiusForBounds(47f, 400, 90), slab.rectRadiusPx(), 0f);
    }

    /** Only the radius changes: the rect follows it. */
    @Test
    public void aRadiusChangeAloneReachesTheRect() {
        FrameLayout frame = new FrameLayout(RuntimeEnvironment.getApplication());
        PaneGlassBackdropView slab = new PaneGlassBackdropView(RuntimeEnvironment.getApplication());
        Style style = new Style();
        frame.layout(0, 0, 400, 300);
        slab.layout(0, 0, 400, 300);
        PaneGlass.apply(style, frame, slab, 47f, true);

        PaneGlass.apply(style, frame, slab, 20f, true);

        assertEquals(20f, slab.rectRadiusPx(), 0f);
    }

    /** A slab whose radius is its own (the page bar's) keeps it as given. */
    @Test
    public void anOwnRadiusIsNotCapped() {
        FrameLayout frame = new FrameLayout(RuntimeEnvironment.getApplication());
        PaneGlassBackdropView slab = new PaneGlassBackdropView(RuntimeEnvironment.getApplication());
        frame.layout(0, 0, 200, 40);
        slab.layout(0, 0, 200, 40);

        PaneGlass.applyAtRadius(new Style(), frame, slab, 20f);

        assertEquals(20f, slab.rectRadiusPx(), 0f);
    }

    private static final class Style implements PaneSurfaceStyle {
        final GlassRefraction.Look look = GlassRefraction.Look.DEFAULT;

        @Override public boolean isPaneGlassActive() { return true; }
        @Nullable @Override public Bitmap paneGlassBlurFrame() { return null; }
        @NonNull @Override public Rect paneGlassBlurFrameRect() { return new Rect(); }
        @Nullable @Override public ColorFilter paneGlassFrostFilter() { return null; }
        @Override public int paneGlassTintColor() { return 0; }
        @Nullable @Override public Drawable paneGlassGrainLayer() { return null; }
        @Override public int paneGlassGrainStrength() { return 0; }
        @Override public float paneGlassCornerRadiusPx() { return 0f; }
        @Override public int paneGapDp() { return 0; }
        @Nullable @Override public GlassRefraction.Look paneGlassRefraction() { return look; }
        @Override public int paneGlassVeil(@NonNull Rect rootRect) { return 0; }
    }
}
