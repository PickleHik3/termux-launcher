package com.termux.app.x11;

import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;

import android.app.Activity;
import android.app.Application;
import android.content.Context;
import android.graphics.Color;
import android.os.Build;
import android.view.View;
import android.widget.FrameLayout;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.termux.app.terminal.PaneSurfaceStyle;
import com.termux.app.wayland.LinuxLayerFrame;

import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;
import org.robolectric.shadows.ShadowLooper;

import java.lang.reflect.Proxy;

/** A running display's square surface never shows past the rounded window that holds it. */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = Build.VERSION_CODES.P, application = Application.class)
public class X11PaneFrameWindowCornersTest {

    /** A Workspace window's frame, as far as the corners go. */
    private static final class Window extends FrameLayout implements LinuxLayerFrame {
        @Nullable View mask;
        @Nullable String refusal;

        Window(@NonNull Context context) {
            super(context);
        }

        @Override public float layerCornerRadiusPx() { return 24f; }
        @Override public boolean layerAtRest() { return true; }
        @Nullable @Override public String layerCornerMaskRefusal() { return refusal; }
        @Override public void setLayerCornerMask(@Nullable View mask) { this.mask = mask; }
        @NonNull @Override public View layerFrameView() { return this; }
    }

    private Window window;
    private X11PaneFrame page;

    @Before
    public void setUp() {
        Activity activity = Robolectric.buildActivity(Activity.class).setup().get();
        FrameLayout desktop = new FrameLayout(activity);
        activity.setContentView(desktop);
        window = new Window(activity);
        desktop.addView(window, new FrameLayout.LayoutParams(600, 800));
        page = new X11PaneFrame(activity);
        page.joinWindow();
        page.applyStyle(wall());
        window.addView(page);
        ShadowLooper.idleMainLooper();
    }

    /** A style whose wall is one flat colour; nothing else is asked of it here. */
    private static PaneSurfaceStyle wall() {
        return (PaneSurfaceStyle) Proxy.newProxyInstance(PaneSurfaceStyle.class.getClassLoader(),
            new Class<?>[] {PaneSurfaceStyle.class}, (proxy, method, args) -> {
                if (method.getName().equals("wallBehindColor")) return Color.RED;
                Class<?> type = method.getReturnType();
                if (type == android.graphics.Rect.class) return new android.graphics.Rect();
                if (type == boolean.class) return false;
                if (type == int.class) return 0;
                if (type == float.class) return 0f;
                return null;
            });
    }

    @Test
    public void theWindowPaintsItsCornersWhileADisplayRuns() {
        assertNull("the empty state is plain views, which the window rounds itself", window.mask);
        page.applyRunning(true);
        assertNotNull(window.mask);
        page.applyRunning(false);
        assertNull(window.mask);
    }

    @Test
    public void aDisplayTakenOutOfItsWindowLeavesNoPaintBehind() {
        page.applyRunning(true);
        window.removeView(page);
        ShadowLooper.idleMainLooper();
        assertNull(window.mask);
        window.addView(page);
        ShadowLooper.idleMainLooper();
        assertNotNull("back in it", window.mask);
    }

    @Test
    public void aFloatKeepsItsCornersToItself() {
        window.refusal = LinuxLayerFrame.CORNERS_FLOAT;
        page.applyRunning(true);
        assertNull(window.mask);
    }
}
