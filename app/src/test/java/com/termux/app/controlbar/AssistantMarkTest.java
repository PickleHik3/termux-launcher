package com.termux.app.controlbar;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import android.app.Application;
import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.RectF;
import android.view.View;

import androidx.annotation.NonNull;

import com.termux.app.controlbar.DockAssistant.State;

import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;

/** In Open windows and in Home's pages pill the Assistant's sign says how its job goes, also with no widget in the Dock. */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 34, application = Application.class)
public class AssistantMarkTest {

    private static final int IDLE = 0xA6E6EAEE, ON_ACCENT = 0xFF0B1E2C, ACCENT = 0xFF8CD0C4;

    /** What it was last told to show. */
    private static final class Told implements DockAssistantSign {
        State state;
        int lit, dot;

        @Override public void show(@NonNull State state, int lit, long time, boolean still) {
            this.state = state;
            this.lit = lit;
        }

        @Override public void showWaits(int colour) { dot = colour; }

        @Override public long waitAt(long time) { return STILL; }

        @Override public void draw(@NonNull Canvas canvas, float cx, float cy, float size, long time) { }
    }

    private final Told told = new Told();
    private AssistantMark mark;

    @Before
    public void setUp() {
        BarDrawKit kit = new BarDrawKit(1f);
        kit.ink = 0xFFE6EAEE;
        kit.accent = ACCENT;
        mark = new AssistantMark(kit, new BarSign(new View(RuntimeEnvironment.getApplication()), "mark", () -> told));
    }

    private boolean draw(float cover, float shown, boolean idle) {
        mark.beginDraw(true, false, idle);
        boolean drawn = mark.draw(new Canvas(Bitmap.createBitmap(28, 28, Bitmap.Config.ARGB_8888)), new RectF(0f, 0f, 28f, 28f), 15f,
            IDLE, ON_ACCENT, cover, shown, 0L);
        mark.endDraw(true, 0L);
        return drawn;
    }

    @Test
    public void itTakesTheStatesColour() {
        assertTrue(draw(0f, 1f, false));
        assertEquals(State.REST, told.state);
        assertEquals("with nothing going on it is as quiet as the numbers", IDLE, told.lit);
        assertTrue(mark.set(new DockAssistant(State.WORKS, false)));
        draw(0f, 1f, false);
        assertEquals(State.WORKS, told.state);
        assertEquals(ACCENT, told.lit);
        mark.set(new DockAssistant(State.REST, true));
        draw(0f, 1f, false);
        assertEquals(AskInk.waits(true), told.dot);
    }

    @Test
    public void underTheThumbItKeepsTheInkThatReadsThere() {
        for (State state : State.values()) {
            mark.set(new DockAssistant(state, state != State.ASKS));
            draw(1f, 1f, false);
            assertEquals(state, told.state);
            assertEquals(ON_ACCENT, told.lit);
            if (state != State.ASKS) assertEquals(ON_ACCENT, told.dot);
        }
    }

    @Test
    public void scrolledOutItFadesWithTheNumbers() {
        mark.set(new DockAssistant(State.WORKS, true));
        draw(0f, .5f, false);
        assertEquals(128, told.lit >>> 24);
        assertEquals(128, told.dot >>> 24);
    }

    /** A job says many steps: the bar is drawn again for none of them where only the sign stands. */
    @Test
    public void onlyAnotherLookDrawsTheBarAgain() {
        draw(0f, 1f, false);
        assertTrue(mark.set(new DockAssistant(State.WORKS, false).at("npm test", true, "", "1 of 3")));
        assertFalse(mark.set(new DockAssistant(State.WORKS, false).at("npm run build", true, "", "2 of 3")));
        assertTrue(mark.set(new DockAssistant(State.WORKS, true)));
    }

    @Test
    public void aBarWithoutItAsksForNothing() {
        assertFalse(mark.set(new DockAssistant(State.WORKS, false)));
        assertFalse(mark.setVisible(true));
    }

    @Test
    public void inTheEditorItIsTheStillIcon() {
        mark.set(new DockAssistant(State.WORKS, false));
        assertFalse(draw(0f, 1f, true));
    }

    @Test
    public void aScreenReaderHearsTheState() {
        RuntimeEnvironment.setQualifiers("en-");
        Context context = RuntimeEnvironment.getApplication();
        assertEquals("Assistant page", DockAssistant.REST.spokenOn(context, "Assistant page"));
        assertEquals("Assistant page Working", new DockAssistant(State.WORKS, false).at("npm test", true, "", "").spokenOn(context, "Assistant page"));
    }
}
