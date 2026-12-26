package com.termux.app.wayland;

import static org.junit.Assert.assertEquals;

import android.app.Activity;
import android.app.Application;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.os.Build;
import android.os.Looper;
import android.widget.FrameLayout;

import androidx.annotation.NonNull;
import androidx.test.core.app.ApplicationProvider;

import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.Shadows;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.GraphicsMode;

import java.lang.reflect.Array;
import java.lang.reflect.Proxy;
import java.time.Duration;

/** What a Linux window's page shows between growing and its app drawing at the new size. */
@RunWith(RobolectricTestRunner.class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = Build.VERSION_CODES.P, application = Application.class)
public class LinuxWindowPageViewGrowTest {

    private static final int ROW = 0xFF112233;

    private final LinuxWindowPageView page = new LinuxWindowPageView(
        ApplicationProvider.getApplicationContext(), (LinuxWindowPageView.Host) Proxy.newProxyInstance(
            LinuxWindowPageView.Host.class.getClassLoader(),
            new Class<?>[] {LinuxWindowPageView.Host.class}, (proxy, method, args) -> {
                Class<?> type = method.getReturnType();
                return type.isPrimitive() && type != void.class
                    ? Array.get(Array.newInstance(type, 1), 0) : null;
            }));

    @Before public void onScreen() {
        FrameLayout screen = new FrameLayout(page.getContext());
        screen.addView(page, 400, 800);
        Robolectric.buildActivity(Activity.class).setup().get().setContentView(screen);
        wait(Duration.ZERO);
    }

    private int pixel(int x, int y) {
        Bitmap drawn = Bitmap.createBitmap(page.getWidth(), page.getHeight(), Bitmap.Config.ARGB_8888);
        page.draw(new Canvas(drawn));
        return drawn.getPixel(x, y);
    }

    private static void wait(@NonNull Duration time) {
        Shadows.shadowOf(Looper.getMainLooper()).idleFor(time);
    }

    @Test public void theRoomItGrewIntoWearsTheAppsColourUntilTheAppDraws() {
        page.setBottomRow(ROW);
        page.layout(0, 0, 400, 800);
        assertEquals("nothing at the first size", 0, pixel(200, 700));

        page.layout(0, 0, 500, 1000);
        assertEquals("below", ROW, pixel(200, 900));
        assertEquals("beside", ROW, pixel(450, 300));
        assertEquals("what the app has drawn is its own", 0, pixel(200, 700));

        page.appDrew();
        assertEquals("until the picture is up", ROW, pixel(200, 900));
        wait(Duration.ofMillis(200));
        assertEquals(0, pixel(200, 900));
    }

    @Test public void anAppThatStaysSmallerGetsItsGlassBack() {
        page.setBottomRow(ROW);
        page.layout(0, 0, 400, 800);
        page.layout(0, 0, 400, 1000);
        wait(Duration.ofSeconds(2));
        assertEquals(0, pixel(200, 900));
    }
}
