package com.termux.app.chrome.wallpaper;

import static org.junit.Assert.assertNotNull;

import android.app.Application;
import android.view.View;
import android.widget.FrameLayout;

import androidx.annotation.NonNull;
import androidx.test.core.app.ApplicationProvider;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;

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
}
