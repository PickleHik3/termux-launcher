package com.termux.app.controlbar;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import android.app.Activity;
import android.app.Application;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.RectF;
import android.graphics.RenderNode;
import android.os.Looper;
import android.provider.Settings;
import android.view.View;
import android.widget.FrameLayout;

import androidx.annotation.NonNull;

import com.termux.app.assistant.cursor.BubbleSign;
import com.termux.app.controlbar.DockAssistant.State;
import com.termux.app.controlbar.dock.model.ControlBarTool;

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
 * HTC, 1 Jan: the Assistant's widget redrew the whole Dock at each step of its sign, 44 ms a frame and nearly all of them
 * late; and it turned with the phone's animations off.
 */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 34, application = Application.class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
public class SignTurnTest {

    private static final RectF CELL = new RectF(0f, 0f, 300f, 41f);

    private int barDrawings, signFrames;
    private Context context;
    private DockAssistantDrawer drawer;

    @Before
    public void setUp() {
        Activity activity = Robolectric.buildActivity(Activity.class).setup().get();
        context = activity;
        View bar = new View(activity) {
            @Override public void invalidate() {
                barDrawings++;
            }
        };
        FrameLayout dock = new FrameLayout(activity) {
            @Override public void onDescendantInvalidated(@NonNull View child, @NonNull View target) {
                signFrames++;
            }
        };
        dock.addView(bar);
        BarDrawKit kit = new BarDrawKit(1f);
        kit.ink = 0xFFE6EAEE;
        kit.accent = 0xFF8CD0C4;
        ToolDrawer tools = new ToolDrawer(kit, new EnumMap<>(ControlBarTool.class), Collections.emptyList(), Collections.emptyList(), Collections.emptyList());
        drawer = new DockAssistantDrawer(kit, bar, tools, new DockAssistantDrawer.Art(null, null, null, null, null),
            new DockModelDrawer(kit, tools, null), () -> android.graphics.Typeface.SERIF, BubbleSign::new);
        drawer.setVisible(true);
        drawer.set(new DockAssistant(State.WORKS, false).at("Running tests", false, "", ""), now());
        draw(true);
        idle(400L);
        barDrawings = signFrames = 0;
    }

    private static long now() {
        return android.view.animation.AnimationUtils.currentAnimationTimeMillis();
    }

    private static void idle(long ms) {
        Shadows.shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(ms));
    }

    private void draw(boolean alone) {
        RenderNode node = new RenderNode("bar");
        node.setPosition(0, 0, 300, 41);
        Canvas canvas = node.beginRecording();
        drawer.beginDraw(alone);
        drawer.draw(canvas, CELL, DockItemForm.Form.ASSISTANT_LINE, false, false, now());
        drawer.endDraw(now());
        node.endRecording();
    }

    private void animations(float scale) {
        Settings.Global.putFloat(context.getContentResolver(), Settings.Global.ANIMATOR_DURATION_SCALE, scale);
    }

    @Test
    public void aTurnDrawsTheSignAndNothingElseOfTheDock() {
        idle(1_200L);
        assertTrue("it turns, " + signFrames, signFrames > 20 && signFrames <= 37);
        assertEquals(0, barDrawings);
    }

    @Test
    public void whereTheDockMovesAsAWholeItIsDrawnWithIt() {
        draw(false);
        idle(200L);
        assertEquals("the sign's own drawing is not in the Dock's", 0, signFrames);
        assertTrue(barDrawings > 0);
    }

    @Test
    public void outOfSightNothingIsAskedFor() {
        drawer.setVisible(false);
        idle(1_200L);
        assertEquals(0, signFrames + barDrawings);
        assertTrue("back in sight the Dock draws it", drawer.setVisible(true));
        draw(true);
        idle(600L);
        assertTrue(signFrames > 5);
    }

    @Test
    public void aDockWithoutTheWidgetAsksForNothing() {
        drawer.beginDraw(true);
        drawer.endDraw(now());
        idle(1_200L);
        assertEquals(0, signFrames + barDrawings);
    }

    @Test
    public void animationsTurnedOffWhileItWorksHoldItAtItsNextStop() {
        animations(0f);
        // It stops once in two seconds.
        idle(2_100L);
        signFrames = 0;
        idle(1_200L);
        assertEquals(0, signFrames);
        animations(1f);
        drawer.setVisible(true);
        draw(true);
        idle(1_200L);
        assertTrue("and on again it goes on", signFrames > 20);
    }

    /** The launcher need not leave the screen for it: a battery saver turns them off and on beside it. */
    @Test
    public void animationsTurnedOnAgainItGoesOnWithTheJobsNextStep() {
        animations(0f);
        idle(1_200L);
        draw(true);
        animations(1f);
        drawer.set(new DockAssistant(State.WORKS, false).at("Writing the fix", false, "", ""), now());
        draw(true);
        signFrames = 0;
        idle(1_200L);
        assertTrue("it turns, " + signFrames, signFrames > 20);
    }

    /** The leaving Dock fades out as a picture kept from before: the sign is in it, not a hold on the one that goes on. */
    @Test
    public void inAPictureOfTheDockTheSignIsDrawnAsItIs() {
        int[] nodes = {0};
        Canvas picture = new Canvas(android.graphics.Bitmap.createBitmap(300, 41, android.graphics.Bitmap.Config.ARGB_8888)) {
            @Override public boolean isHardwareAccelerated() {
                return true;
            }

            @Override public void drawRenderNode(@NonNull RenderNode node) {
                nodes[0]++;
            }
        };
        drawer.beginDraw(false);
        drawer.draw(picture, CELL, DockItemForm.Form.ASSISTANT_LINE, false, false, now());
        drawer.endDraw(now());
        assertEquals(0, nodes[0]);
        drawer.beginDraw(true);
        drawer.draw(picture, CELL, DockItemForm.Form.ASSISTANT_LINE, false, false, now());
        drawer.endDraw(now());
        assertEquals("on screen it moves by itself", 1, nodes[0]);
    }

    @Test
    public void withAnimationsOffNoDrawOfTheDockSetsItTurning() {
        animations(0f);
        drawer.setVisible(true);
        draw(true);
        draw(true);
        idle(1_200L);
        assertEquals(0, signFrames + barDrawings);
    }

    /** The Dock is drawn for many reasons: each once set another wait going, and they never ended. */
    @Test
    public void drawnOftenItStillAsksForOneFrameAtATime() {
        for (int i = 0; i < 12; i++) {
            idle(7L);
            draw(true);
        }
        signFrames = 0;
        idle(1_200L);
        assertTrue("it turns, " + signFrames, signFrames > 20 && signFrames <= 37);
    }
}
