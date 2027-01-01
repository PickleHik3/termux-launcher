package com.termux.app.assistant.cursor;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import android.app.Activity;
import android.app.Application;
import android.graphics.RenderNode;
import android.os.Looper;
import android.provider.Settings;
import android.view.View;
import android.widget.FrameLayout;

import com.termux.app.controlbar.DockAssistant.State;

import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.Shadows;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.GraphicsMode;

import java.time.Duration;

/** HTC, 1 Jan: with the phone's animations turned off, the sign in the Dock's line went on turning for the next job. */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 34, application = Application.class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
public class CursorViewTest {

    private Activity activity;
    private CursorView view;

    @Before
    public void setUp() {
        activity = Robolectric.buildActivity(Activity.class).setup().visible().get();
        view = new CursorView(activity, 23f);
        FrameLayout in = new FrameLayout(activity);
        in.addView(view, new FrameLayout.LayoutParams(23, 23));
        activity.setContentView(in);
        view.show(State.WORKS, 0xFF8CD0C4);
        frames(400L);
    }

    private void animations(float scale) {
        Settings.Global.putFloat(activity.getContentResolver(), Settings.Global.ANIMATOR_DURATION_SCALE, scale);
    }

    /** How many frames it asks for in {@code ms}. */
    private int frames(long ms) {
        int drawn = 0;
        for (long at = 0L; at < ms; at += 8L) {
            Shadows.shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(8L));
            if (!view.isDirty() || !view.isShown()) continue;
            RenderNode node = new RenderNode("test");
            node.setPosition(0, 0, 23, 23);
            view.draw(node.beginRecording());
            node.endRecording();
            drawn++;
        }
        return drawn;
    }

    private void assertTurns() {
        int drawn = frames(1_200L);
        assertTrue("it turns, " + drawn, drawn > 20 && drawn <= 37);
    }

    @Test
    public void itStopsWithTheAnimationsAndGoesOnWithThem() {
        assertTurns();
        animations(0f);
        frames(1_200L);
        assertEquals(0, frames(1_200L));
        view.show(State.WORKS, 0xFF8CD0C4);
        frames(50L);
        assertEquals("nor for the next job", 0, frames(1_200L));
        animations(1f);
        view.show(State.WORKS, 0xFF8CD0C4);
        frames(50L);
        assertTurns();
    }

    @Test
    public void outOfSightItAsksForNothing() {
        view.setVisibility(View.INVISIBLE);
        frames(50L);
        view.setVisibility(View.VISIBLE);
        frames(50L);
        assertTurns();
        ((View) view.getParent()).setVisibility(View.GONE);
        view.draw(new android.graphics.Canvas());
        assertEquals(0, frames(1_200L));
    }
}
