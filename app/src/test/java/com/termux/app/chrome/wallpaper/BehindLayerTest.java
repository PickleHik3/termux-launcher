package com.termux.app.chrome.wallpaper;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNotSame;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertSame;

import android.app.Application;
import android.view.View;
import android.widget.FrameLayout;

import androidx.annotation.NonNull;
import androidx.test.core.app.ApplicationProvider;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.shadows.ShadowLooper;

import java.util.Collections;

/** The stage the widget behind the subject stands on, in the window it shares (ADR 0064). */
@RunWith(RobolectricTestRunner.class)
public class BehindLayerTest {

    /**
     * The ground window measures the stage as one of its own children once a widget stands: the
     * stage's size reached it as plain layout params and the launcher crashed on start (a
     * FrameLayout reads margins), 2026-12-20 on the office emulator.
     */
    @Test
    public void theWindowMeasuresTheStageOnceAWidgetStands() {
        Application app = ApplicationProvider.getApplicationContext();
        FrameLayout window = new FrameLayout(app);
        BehindLayer stage = new BehindLayer(window, new BehindLayer.Widgets() {
            @Override public View viewFor(@NonNull BehindWidget widget, int widthPx, int heightPx) {
                return new View(app);
            }

            @Override public void released(@NonNull BehindWidget widget) { }
        });
        stage.client().show(BehindWidget.builtin("clock", Collections.<String, String>emptyMap(),
            0.5f, 0.3f, 0.6f, 0.5f), 300, 150);

        window.measure(View.MeasureSpec.makeMeasureSpec(1080, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(2400, View.MeasureSpec.EXACTLY));
        window.layout(0, 0, 1080, 2400);
        assertNotNull("the widget stands", stage.shown());
    }

    private static final BehindWidget CLOCK = BehindWidget.builtin("clock",
        Collections.<String, String>emptyMap(), 0.5f, 0.3f, 0.6f, 0.5f);

    /** A widget pulled bigger by a hand is drawn at its new size once the hand rests, not on each move. */
    @Test
    public void aHandsResizeIsDrawnOnceItRests() {
        android.app.Activity app = org.robolectric.Robolectric.buildActivity(android.app.Activity.class).setup().get();
        FrameLayout window = new FrameLayout(app);
        app.setContentView(window);
        BehindLayer stage = new BehindLayer(window, new BehindLayer.Widgets() {
            @Override public View viewFor(@NonNull BehindWidget widget, int widthPx, int heightPx) {
                return new View(app);
            }

            @Override public void released(@NonNull BehindWidget widget) { }
        });
        BehindLayer.Client client = stage.client();
        client.show(CLOCK, 300, 150);
        android.graphics.Picture first = client.picture();
        assertNotNull(first);
        for (int w = 302; w <= 340; w += 2) client.show(CLOCK, w, w / 2);
        assertSame("while the hand moves, the picture stretches", first, client.picture());
        ShadowLooper.idleMainLooper(BehindLayer.RESIZE_SETTLE_MS + 10, java.util.concurrent.TimeUnit.MILLISECONDS);
        assertNotSame("at rest it is drawn at its size", first, client.picture());
        assertEquals(340, client.picture().getWidth());
    }

    /** A widget that found no view, its page not up yet, is asked for again the next time. */
    @Test
    public void aWidgetThatFoundNoViewIsAskedForAgain() {
        Application app = ApplicationProvider.getApplicationContext();
        boolean[] ready = {false};
        BehindLayer stage = new BehindLayer(new FrameLayout(app), new BehindLayer.Widgets() {
            @Override public View viewFor(@NonNull BehindWidget widget, int widthPx, int heightPx) {
                return ready[0] ? new View(app) : null;
            }

            @Override public void released(@NonNull BehindWidget widget) { }
        });
        BehindLayer.Client client = stage.client();
        client.show(CLOCK, 300, 150);
        assertNull(client.picture());
        ready[0] = true;
        client.show(CLOCK, 300, 150);
        assertNotNull(client.picture());
    }
}
