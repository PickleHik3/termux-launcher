package com.termux.app.launcher.widget.builtin;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;
import static org.robolectric.Shadows.shadowOf;

import android.app.Application;
import android.content.Context;
import android.os.Build;
import android.view.View;

import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.GraphicsMode;
import org.robolectric.shadows.ShadowView;

/**
 * The Device widget's drawn parts ask for a frame only when what they draw changed. The widget
 * re-binds them on every stats reading and every battery broadcast; a part that invalidated on
 * equal values made a Home page at rest wake pong's display from 10 Hz every two seconds.
 */
@RunWith(RobolectricTestRunner.class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = Build.VERSION_CODES.P, application = Application.class)
public class DeviceWidgetRedrawTest {
    private Context context;
    private BuiltinWidgetStyle style;

    @Before public void setUp() {
        context = RuntimeEnvironment.getApplication();
        style = BuiltinWidgetStyle.resolve(context, BuiltinWidgetStyle.Numerals.SANS, false, null);
    }

    @Test public void cpuBarsRedrawOnlyOnANewReading() {
        SparkBarsView chart = new SparkBarsView(context, style);
        int[] colors = {style.primary, style.primary, style.primary};
        chart.set(new float[] {0.1f, 0.2f, 0.3f}, colors);
        assertRedrawsOnlyOnChange(chart,
            () -> chart.set(new float[] {0.1f, 0.2f, 0.3f}, colors.clone()),
            () -> chart.set(new float[] {0.2f, 0.3f, 0.4f}, colors));
    }

    @Test public void batteryAreaRedrawsOnlyOnANewReading() {
        SparkBarsView chart = new SparkBarsView(context, style);
        chart.setArea(new float[] {0.9f, 0.8f}, style.primary);
        assertRedrawsOnlyOnChange(chart,
            () -> chart.setArea(new float[] {0.9f, 0.8f}, style.primary),
            () -> chart.setArea(new float[] {0.9f, 0.7f}, style.primary));
    }

    @Test public void barRedrawsOnlyOnANewValue() {
        BuiltinWidgetUi.BarView bar = new BuiltinWidgetUi.BarView(context, style);
        bar.set(0.4f, style.primary);
        assertRedrawsOnlyOnChange(bar,
            () -> bar.set(0.4f, style.primary),
            () -> bar.set(0.5f, style.primary));
    }

    @Test public void ringRedrawsOnlyOnANewLevel() {
        BatteryRingView ring = new BatteryRingView(context, style);
        ring.set(0.84f, style.primary, "84", false);
        assertRedrawsOnlyOnChange(ring,
            () -> ring.set(0.84f, style.primary, "84", false),
            () -> ring.set(0.84f, style.primary, "84", true));
    }

    @Test public void boltRedrawsOnlyOnANewColour() {
        DeviceWidgetView.GlyphView bolt = new DeviceWidgetView.GlyphView(context, style);
        bolt.set(StatGlyphs.POWER, style.done);
        assertRedrawsOnlyOnChange(bolt,
            () -> bolt.set(StatGlyphs.POWER, style.done),
            () -> bolt.set(StatGlyphs.POWER, style.error));
    }

    private static void assertRedrawsOnlyOnChange(View view, Runnable same, Runnable changed) {
        ShadowView shadow = shadowOf(view);
        shadow.clearWasInvalidated();
        same.run();
        assertFalse("equal values must not ask for a frame", shadow.wasInvalidated());
        changed.run();
        assertTrue("a new value must be drawn", shadow.wasInvalidated());
    }
}
