package com.termux.app.controlbar;

import static org.junit.Assert.assertEquals;

import android.app.Activity;
import android.app.Application;
import android.graphics.drawable.Drawable;
import android.os.Build;
import android.view.View;
import android.widget.FrameLayout;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.termux.app.tiling.Bays;
import com.termux.app.tiling.Place;
import com.termux.app.tiling.TilingStack;
import com.termux.app.tiling.WindowSpec;

import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;

/**
 * The Switcher's sideways steps take the bay as their unit (ADR 0048): a flick goes to the next
 * bay, landing on the window focused last there.
 */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = Build.VERSION_CODES.P, application = Application.class)
public class SwitcherBaysTest {

    private final List<String> focused = new ArrayList<>();
    private final TilingStack stack = TilingStack.empty(0);
    private long a, b, c, d;
    private Switcher switcher;
    private View bar;

    @Before public void setUp() {
        Activity activity = Robolectric.buildActivity(Activity.class).setup().get();
        bar = new FrameLayout(activity);
        activity.setContentView(bar);
        a = stack.openIn(Place.workspace(1), WindowSpec.shell("/a"), false);
        b = stack.openIn(Place.workspace(1), WindowSpec.shell("/b"), false);
        c = stack.openIn(Place.workspace(1), WindowSpec.shell("/c"), false);
        d = stack.openIn(Place.workspace(1), WindowSpec.shell("/d"), false);
        stack.goTo(Place.workspace(1));
        switcher = new Switcher(activity, new Switcher.Host() {
            @NonNull @Override public TilingStack stack() { return stack; }
            @Override public boolean goTo(@NonNull Place place) { return true; }
            @Override public boolean focusWindow(long windowId) {
                focused.add("focus " + windowId);
                stack.focusWindow(windowId);
                return true;
            }
            @NonNull @Override public List<Bays.Shape> baysOf(@NonNull Place place) {
                // A T whose bottom left was focused last, and the fourth window alone.
                return Arrays.asList(
                    new Bays.Shape(new long[] {a, b, c}, new float[] {0f, 0f, 1f, .5f, 0f, .5f, .5f, 1f, .5f, .5f, 1f, 1f},
                        0.5f, b),
                    new Bays.Shape(new long[] {d}, new float[] {0f, 0f, 1f, 1f}, 0.5f, d));
            }
            @Nullable @Override public Drawable glass(float radiusPx, @NonNull View anchor) { return null; }
            @Override public float cornerRadiusPx() { return 0f; }
            @Override public int ink() { return 0xFFFFFFFF; }
            @Override public int accent() { return 0xFF00FF00; }
            @Nullable @Override public Drawable appIcon(@NonNull String appId) { return null; }
        });
    }

    @Test public void aSidewaysFlickStepsOneBayAndLandsOnItsWindowFocusedLast() {
        stack.focusWindow(d);
        switcher.flick(bar, false, JoystickSteps.Dir.LEFT, 10f, 10f);
        assertEquals(Collections.singletonList("focus " + b), focused);
    }

    @Test public void fromAnyWindowOfABayTheNextBayIsOneStep() {
        stack.focusWindow(a);
        switcher.flick(bar, false, JoystickSteps.Dir.RIGHT, 10f, 10f);
        assertEquals(Collections.singletonList("focus " + d), focused);
    }
}
