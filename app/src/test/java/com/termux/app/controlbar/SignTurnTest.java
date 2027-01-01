package com.termux.app.controlbar;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotEquals;
import static org.junit.Assert.assertTrue;

import android.app.Activity;
import android.app.Application;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Rect;
import android.graphics.RectF;
import android.graphics.RenderNode;
import android.os.Looper;
import android.provider.Settings;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;

import androidx.annotation.NonNull;

import com.termux.app.assistant.cursor.CursorSign;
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
import java.util.Collections;
import java.util.EnumMap;

/**
 * HTC, 1 Jan: the Assistant's widget redrew the whole Dock at each step of its cursor, 44 ms a frame and nearly all of them
 * late; and it turned with the phone's animations off.
 */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 34, application = Application.class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
public class SignTurnTest {

    private static final RectF CELL = new RectF(0f, 0f, 300f, 41f);
    private static final float TOP = 7f;

    private int barDrawings, signDrawings;
    private boolean barDue, rests = true;
    private Context context;
    private FrameLayout dock;
    private View bar;
    private DockAssistantDrawer drawer;

    @Before
    public void setUp() {
        Activity activity = Robolectric.buildActivity(Activity.class).setup().get();
        context = activity;
        bar = new View(activity) {
            @Override public void invalidate() {
                barDue = true;
            }
        };
        dock = new FrameLayout(activity);
        dock.addView(bar, new FrameLayout.LayoutParams(300, 60));
        dock.addView(new View(activity), new FrameLayout.LayoutParams(300, 60));
        activity.setContentView(dock);
        BarDrawKit kit = new BarDrawKit(1f);
        kit.ink = 0xFFE6EAEE;
        kit.accent = 0xFF8CD0C4;
        ToolDrawer tools = new ToolDrawer(kit, new EnumMap<>(ControlBarTool.class), Collections.emptyList(), Collections.emptyList(), Collections.emptyList());
        drawer = new DockAssistantDrawer(kit, bar, tools, new DockAssistantDrawer.Art(null, null, null, null, null),
            new DockModelDrawer(kit, tools, null), () -> android.graphics.Typeface.SERIF, Counted::new);
        drawer.setVisible(true);
        drawer.set(works("Running tests"), now());
        drawBar();
        idle(400L);
        barDrawings = signDrawings = 0;
    }

    private static DockAssistant works(@NonNull String at) {
        return new DockAssistant(State.WORKS, false).at(at, false, "", "");
    }

    /** The cursor, counting how often it is drawn while it works. */
    private final class Counted implements DockAssistantSign {
        private final CursorSign sign = new CursorSign();
        private State state = State.REST;

        @Override public void show(@NonNull State next, int colour, long time, boolean still) {
            state = next;
            sign.show(next, colour, time, still);
        }

        @Override public void draw(@NonNull Canvas canvas, float x, float y, float side, long time) {
            if (state != State.REST) signDrawings++;
            sign.draw(canvas, x, y, side, time);
        }

        @Override public long waitAt(long time) {
            return sign.waitAt(time);
        }
    }

    private static long now() {
        return android.view.animation.AnimationUtils.currentAnimationTimeMillis();
    }

    /** The view over the Dock; null until there is one. */
    private DockSignView sign() {
        for (int i = 0; i < dock.getChildCount(); i++) if (dock.getChildAt(i) instanceof DockSignView) return (DockSignView) dock.getChildAt(i);
        return null;
    }

    /** As the window draws: what asked for it, once a frame. */
    private void idle(long ms) {
        for (long at = 0L; at < ms; at += 8L) {
            Shadows.shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(8L));
            if (barDue) drawBar();
            DockSignView over = sign();
            if (over != null && over.isDirty() && over.getAlpha() > 0f) draw(over::draw);
        }
    }

    private interface Draws {
        void on(Canvas canvas);
    }

    private static void draw(@NonNull Draws what) {
        RenderNode node = new RenderNode("test");
        node.setPosition(0, 0, 300, 60);
        what.on(node.beginRecording());
        node.endRecording();
    }

    private void drawBar() {
        barDue = false;
        barDrawings++;
        draw(canvas -> {
            drawer.beginDraw(rests, TOP);
            drawItem(canvas);
            drawer.endDraw(rests, now());
        });
    }

    private void drawItem(@NonNull Canvas canvas) {
        drawer.draw(canvas, CELL, DockItemForm.Form.ASSISTANT_LINE, false, false, now());
    }

    private void animations(float scale) {
        Settings.Global.putFloat(context.getContentResolver(), Settings.Global.ANIMATOR_DURATION_SCALE, scale);
    }

    private void assertTurns() {
        signDrawings = 0;
        idle(1_200L);
        assertTrue("it turns, " + signDrawings, signDrawings > 20 && signDrawings <= 37);
    }

    private void assertStill() {
        signDrawings = barDrawings = 0;
        idle(1_200L);
        assertEquals(0, signDrawings + barDrawings);
    }

    @Test
    public void aTurnDrawsTheSignAndNothingElseOfTheDock() {
        assertTurns();
        assertEquals(0, barDrawings);
        assertEquals("straight over the Dock, under what stands over that", 1, dock.indexOfChild(sign()));
    }

    @Test
    public void whereTheDockMovesAsAWholeItIsDrawnWithIt() {
        rests = false;
        drawBar();
        assertEquals("one sign, not two", 0f, sign().getAlpha(), 0f);
        idle(200L);
        assertTrue(barDrawings > 3);
        assertEquals("each time in the Dock", barDrawings, signDrawings);
        rests = true;
        drawBar();
        assertEquals(1f, sign().getAlpha(), 0f);
        assertTurns();
    }

    /** The leaving Dock fades out as a picture, and its sign with it. */
    @Test
    public void aPictureOfTheDockHasTheSignInItAndTakesNothingFromTheScreen() {
        draw(this::drawItem);
        assertEquals(1, signDrawings);
        assertEquals(1f, sign().getAlpha(), 0f);
        assertTurns();
        assertEquals(0, barDrawings);
    }

    @Test
    public void itGoesWhereTheDockGoes() {
        float x = sign().getX(), y = sign().getY();
        bar.setTranslationX(12f);
        bar.setTranslationY(40f);
        bar.setAlpha(.5f);
        drawer.barMoved();
        assertEquals(x + 12f, sign().getX(), .01f);
        assertEquals(y + 40f, sign().getY(), .01f);
        assertEquals(.5f, sign().getAlpha(), 0f);
        assertEquals("in the middle of the Dock's line", TOP + CELL.centerY() + 40f, sign().getY() + sign().getHeight() / 2f, .01f);
        bar.setClipBounds(new Rect(0, 0, 300, 20));
        drawer.barMoved();
        Rect cut = new Rect();
        assertTrue(sign().getClipBounds(cut));
        assertEquals("cut where the Dock is", 20f, y + cut.bottom, 1f);
        bar.setClipBounds(new Rect(0, 0, 300, 2));
        drawer.barMoved();
        assertEquals(0f, sign().getAlpha(), 0f);
        bar.setClipBounds(null);
        bar.setAlpha(1f);
        drawer.barMoved();
        assertFalse(sign().getClipBounds(cut));
        assertEquals(1f, sign().getAlpha(), 0f);
    }

    @Test
    public void fadedOutWithTheDockItRestsAndGoesOnWithIt() {
        bar.setAlpha(0f);
        drawer.barMoved();
        idle(50L);
        assertStill();
        bar.setAlpha(1f);
        drawer.barMoved();
        assertTurns();
    }

    @Test
    public void itMovesWithTheDockToAnotherPlace() {
        FrameLayout other = new FrameLayout(context);
        ((ViewGroup) dock.getParent()).addView(other);
        dock.removeView(bar);
        drawer.release();
        assertEquals(0f, sign().getAlpha(), 0f);
        other.addView(bar, new FrameLayout.LayoutParams(300, 60));
        dock = other;
        drawer.setVisible(true);
        drawBar();
        idle(100L);
        assertNotEquals(null, sign());
        assertTurns();
    }

    @Test
    public void outOfSightNothingIsAskedFor() {
        drawer.setVisible(false);
        assertStill();
        assertTrue("back in sight the Dock draws it", drawer.setVisible(true));
        drawBar();
        assertTurns();
    }

    @Test
    public void aDockWithoutTheWidgetAsksForNothing() {
        drawer.beginDraw(true, TOP);
        drawer.endDraw(true, now());
        assertEquals(0f, sign().getAlpha(), 0f);
        assertStill();
    }

    @Test
    public void animationsTurnedOffWhileItWorksHoldItAtItsNextStop() {
        animations(0f);
        idle(1_200L);
        assertStill();
        animations(1f);
        drawer.set(works("Writing the fix"), now());
        drawBar();
        idle(50L);
        assertTurns();
    }

    @Test
    public void withAnimationsOffNoDrawOfTheDockSetsItTurning() {
        animations(0f);
        drawer.setVisible(true);
        drawBar();
        drawBar();
        idle(50L);
        assertStill();
    }

    /** The Dock is drawn for many reasons: each once set another wait going, and they never ended. */
    @Test
    public void drawnOftenItStillAsksForOneFrameAtATime() {
        for (int i = 0; i < 12; i++) {
            idle(8L);
            drawBar();
        }
        assertTurns();
    }
}
