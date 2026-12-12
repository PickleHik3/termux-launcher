package com.termux.app.wayland;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import android.app.Application;
import android.os.Build;
import android.view.MotionEvent;

import androidx.test.core.app.ApplicationProvider;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;

import java.lang.reflect.Array;
import java.lang.reflect.Proxy;

/**
 * A Linux window's page stands over the Terminal's pane host (#392): it takes every touch that
 * reaches it, so the terminal behind never sees one.
 */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = Build.VERSION_CODES.P, application = Application.class)
public class LinuxWindowPageViewTouchTest {

    private static LinuxWindowPageView.Host quietHost() {
        return (LinuxWindowPageView.Host) Proxy.newProxyInstance(
            LinuxWindowPageView.Host.class.getClassLoader(),
            new Class<?>[] {LinuxWindowPageView.Host.class}, (proxy, method, args) -> {
                Class<?> type = method.getReturnType();
                return type.isPrimitive() && type != void.class
                    ? Array.get(Array.newInstance(type, 1), 0) : null;
            });
    }

    @Test
    public void itConsumesTheTouchesOfAGesture() {
        LinuxWindowPageView view = new LinuxWindowPageView(
            ApplicationProvider.getApplicationContext(), quietHost());
        view.layout(0, 0, 400, 800);
        for (int action : new int[] {MotionEvent.ACTION_DOWN, MotionEvent.ACTION_MOVE,
                MotionEvent.ACTION_UP}) {
            MotionEvent event = MotionEvent.obtain(0L, 0L, action, 200f, 400f, 0);
            assertTrue("action " + action, view.onTouchEvent(event));
            event.recycle();
        }
    }

    @Test
    public void theAppsSlotStartsAtTheStatusRowsRoomWithNoBandAboveIt() {
        LinuxWindowPageView view = new LinuxWindowPageView(
            ApplicationProvider.getApplicationContext(), quietHost());
        assertEquals(0, ((android.widget.FrameLayout.LayoutParams) view.slot().getLayoutParams()).topMargin);
        view.setTopInsetPx(40);
        assertEquals(40, ((android.widget.FrameLayout.LayoutParams) view.slot().getLayoutParams()).topMargin);
        assertEquals(760, view.slotHeightFor(800));
    }

    /**
     * Under the Trmx desktop a tile's frame rounds the tile and carries the title bar: the bare
     * page inside meets the bar with a straight edge, whatever shape a pane dresser hands it.
     */
    @Test
    public void aBarePageIsSquareWhateverShapeItIsHanded() {
        LinuxWindowPageView view = new LinuxWindowPageView(
            ApplicationProvider.getApplicationContext(), quietHost());
        view.setEmbedded(true);
        view.setPaneShape(48f, true);
        assertTrue(view.getOutlineProvider() != android.view.ViewOutlineProvider.BOUNDS);
        view.setBare(true);
        assertTrue(view.getOutlineProvider() == android.view.ViewOutlineProvider.BOUNDS);
        view.setPaneShape(48f, true);
        assertTrue(view.getOutlineProvider() == android.view.ViewOutlineProvider.BOUNDS);
        // No longer bare: it wears the shape it was last handed.
        view.setBare(false);
        assertTrue(view.getOutlineProvider() != android.view.ViewOutlineProvider.BOUNDS);
    }

    /** A shape asked for while bare is not obeyed then, but it is the one worn when bare ends. */
    @Test
    public void aShapeAskedForWhileBareIsWornWhenBareEnds() {
        LinuxWindowPageView view = new LinuxWindowPageView(
            ApplicationProvider.getApplicationContext(), quietHost());
        view.setEmbedded(true);
        view.setPaneShape(48f, true);
        view.setBare(true);
        view.setPaneShape(30f, false);
        view.layout(0, 0, 1000, 1600);
        assertFalse(view.getClipToOutline());
        view.setBare(false);
        assertFalse(view.getClipToOutline());
        view.setPaneShape(30f, true);
        view.setBare(true);
        assertFalse(view.getClipToOutline());
        view.setPaneShape(30f, true);
        view.setPaneShape(36f, true);
        view.layout(0, 0, 1000, 1600);
        view.setBare(false);
        assertTrue(view.getClipToOutline());
        android.graphics.Outline outline = new android.graphics.Outline();
        view.getOutlineProvider().getOutline(view, outline);
        assertEquals(36f, outline.getRadius(), 0.01f);
    }
}
