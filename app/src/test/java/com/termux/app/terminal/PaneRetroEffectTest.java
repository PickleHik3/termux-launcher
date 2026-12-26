package com.termux.app.terminal;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;

import android.os.Build;
import android.view.View;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;
import android.app.Application;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = {Build.VERSION_CODES.P}, application = Application.class)
public class PaneRetroEffectTest {

    @Test public void belowApi33NothingIsAvailableAndNoEffectIsMade() {
        assertFalse(PaneRetroEffect.available());
        RetroUniforms uniforms = new RetroUniforms().place(100f, 100f, 0f, 0f, 1f, 1f, 2f, 6f, 1f);
        assertNull(new PaneRetroEffect().effectFor(PaneRetroStyle.CRT, uniforms));
    }

    @Test public void setRetroStyleOnOldApiIsHarmless() {
        PaneContentFrame frame = new PaneContentFrame(RuntimeEnvironment.getApplication());
        for (PaneRetroStyle s : PaneRetroStyle.values()) {
            frame.setRetroStyle(s);
            // Nothing is drawn below API 33, so nothing re-aims the cursor trail through a bend.
            assertEquals(PaneRetroStyle.NONE, frame.retroStyle());
        }
        frame.setRetroStyle(null);
        frame.measure(View.MeasureSpec.makeMeasureSpec(300, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(300, View.MeasureSpec.EXACTLY));
        frame.layout(0, 0, 300, 300);
        assertEquals(300, frame.getWidth());
    }
}
