package com.termux.app.terminal;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import android.app.Activity;
import android.app.Application;
import android.os.Build;
import android.os.Looper;
import android.view.MotionEvent;
import android.view.View;
import android.widget.FrameLayout;

import androidx.annotation.NonNull;

import com.termux.R;
import com.termux.app.chrome.RetroVeilView;

import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.Shadows;
import org.robolectric.annotation.Config;

import java.time.Duration;

/** What a pane's effect is made from and when it is made again, and the veil it stands under. */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = Build.VERSION_CODES.TIRAMISU, application = Application.class)
public class RetroEffectBinderTest {

    private Activity activity;
    private FrameLayout root;
    private View pane;

    private final RetroEffectBinder.Shape whole = (view, rect) -> {
        rect[0] = 0f;
        rect[1] = 0f;
        rect[2] = view.getWidth();
        rect[3] = view.getHeight();
        rect[4] = view.getHeight();
        return 0f;
    };

    @Before
    public void setUp() {
        activity = Robolectric.buildActivity(Activity.class).setup().get();
        root = new FrameLayout(activity);
        activity.setContentView(root);
        pane = new View(activity);
        root.addView(pane, new FrameLayout.LayoutParams(200, 300));
        pane.layout(0, 0, 200, 300);
        // Laid out in the window, so that what is in sight can be told.
        Shadows.shadowOf(Looper.getMainLooper()).idle();
    }

    /** Long enough for a moved pane to count as standing still. */
    private static void settle() {
        Shadows.shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(200));
    }

    @NonNull
    private RetroVeilView veil() {
        RetroVeilView veil = new RetroVeilView(activity);
        veil.setId(R.id.retro_veil);
        root.addView(veil, new FrameLayout.LayoutParams(1080, 2400));
        veil.layout(0, 0, 1080, 2400);
        return veil;
    }

    /** A CRT pane set while hidden has its effect in the first frame it shows. */
    @Test
    public void aHiddenPaneHasItsEffectBeforeItShows() {
        RetroEffectBinder binder = new RetroEffectBinder(pane, whole);
        pane.setVisibility(View.INVISIBLE);
        binder.setStyle(PaneRetroStyle.CRT);
        assertEquals("wrapped while hidden", 1, binder.mWraps);
        pane.setVisibility(View.VISIBLE);
        pane.getViewTreeObserver().dispatchOnPreDraw();
        assertEquals("nothing more to do", 1, binder.mWraps);
    }

    /** At rest nothing is made again; the sliders and a move are each one new effect. */
    @Test
    public void onlyAChangeMakesANewEffect() {
        RetroEffectBinder binder = new RetroEffectBinder(pane, whole);
        binder.setStyle(PaneRetroStyle.CRT);
        binder.refresh();
        assertEquals(1, binder.mWraps);
        binder.setTuning(RetroTuning.amount(80), RetroTuning.bend(35));
        assertEquals(2, binder.mWraps);
        binder.setTuning(RetroTuning.amount(80), RetroTuning.bend(35));
        assertEquals(2, binder.mWraps);
        pane.setTranslationY(1f);
        binder.refresh();
        settle();
        assertEquals(3, binder.mWraps);
    }

    /**
     * A pane on its way to another size has its lines on the screen's rows all the way, and still
     * has them as it lands: it is never held as a moving pane is, whose lines are not on them.
     */
    @Test
    public void aPaneChangingSizeKeepsItsLinesOnTheScreensRows() {
        RetroVeilView veil = veil();
        veil.setLook(PaneRetroStyle.CRT, 1f);
        veil.setShare(1f);
        float[] shown = new float[4];
        boolean[] on = {false};
        RetroEffectBinder binder = new RetroEffectBinder(pane, new RetroEffectBinder.Shape() {
            @Override public float card(@NonNull View view, @NonNull float[] rect) {
                whole.card(view, rect);
                if (on[0]) rect[2] = shown[2] - shown[0];
                if (on[0]) rect[3] = rect[4] = shown[3] - shown[1];
                return 0f;
            }

            @Override public boolean shownBox(@NonNull float[] box) {
                if (on[0]) System.arraycopy(shown, 0, box, 0, 4);
                return on[0];
            }
        });
        binder.setStyle(PaneRetroStyle.CRT);
        float period = binder.mOnScreen.period;
        on[0] = true;
        for (int i = 1; i <= 10; i++) {
            shown[1] = -7f * i;
            shown[2] = 200f;
            shown[3] = 300f + 5f * i;
            binder.refresh();
            assertEquals("as large as it is shown", 300f + 12f * i, binder.mOnScreen.height, 0f);
            assertEquals("not held", 0f, binder.mOnScreen.moving, 0f);
            assertEquals("on its rows", RetroUniforms.phase(-7f * i, period), binder.mOnScreen.phaseY, 0.01f);
        }
        on[0] = false;
        pane.layout(0, -71, 200, 279);
        binder.refresh();
        assertEquals("landed", 0f, binder.mOnScreen.moving, 0f);
        assertEquals(350f, binder.mOnScreen.height, 0f);
        assertEquals(RetroUniforms.phase(-71f, period), binder.mOnScreen.phaseY, 0.01f);
    }

    /**
     * Only a bare pane's ground goes on past it, whichever window of its page it is; a split's pane
     * is its own card at the same edge.
     */
    @Test
    public void onlyABarePaneIsOpenAtTheWindowsEdge() {
        FrameLayout room = new FrameLayout(activity);
        FrameLayout strip = new FrameLayout(activity);
        root.removeView(pane);
        root.addView(room);
        room.addView(strip);
        strip.addView(pane);
        View[] bareRoom = {null};
        RetroEffectBinder binder = new RetroEffectBinder(pane, new RetroEffectBinder.Shape() {
            @Override public float card(@NonNull View view, @NonNull float[] rect) {
                return whole.card(view, rect);
            }

            @Override public View bareRoom() {
                return bareRoom[0];
            }
        });
        room.layout(8, 0, 208, 300);
        strip.layout(0, 0, 200, 300);
        pane.layout(0, 0, 200, 300);
        binder.setStyle(PaneRetroStyle.STARFIELD);
        assertEquals("a card 8 dp in", 0f, binder.mOnScreen.openLeft, 0f);

        bareRoom[0] = room;
        binder.refresh();
        assertEquals("a bare pane there", 1f, binder.mOnScreen.openLeft, 0f);

        pane.layout(210, 0, 410, 300);
        strip.setTranslationX(-210f);
        binder.refresh();
        assertEquals("the second window, in front", 1f, binder.mOnScreen.openLeft, 0f);

        room.setTranslationX(600f);
        binder.refresh();
        assertEquals("and as it slides", 1f, binder.mOnScreen.openLeft, 0f);

        assertEquals("nothing below", 1f, binder.mOnScreen.openBottom, 0f);
        View dock = new View(activity);
        dock.setId(R.id.control_bar);
        root.addView(dock);
        dock.layout(0, 300, pane.getRootView().getWidth(), 400);
        room.layout(8, 0, 208, 300);
        strip.layout(0, 0, 200, 300);
        pane.layout(210, 0, 410, 300);
        binder.refresh();
        assertEquals("the Dock below", 0f, binder.mOnScreen.openBottom, 0f);
        dock.setVisibility(View.INVISIBLE);
        binder.refresh();
        assertEquals("the app drawer over it", 0f, binder.mOnScreen.openBottom, 0f);
        dock.setVisibility(View.GONE);
        binder.refresh();
        assertEquals("no Dock", 1f, binder.mOnScreen.openBottom, 0f);
    }

    /**
     * On its way to Home a pane keeps one picture for many frames, its shader run a few times and
     * not once a frame; standing still again it has its rows exactly, whatever it passed.
     */
    @Test
    public void aMovingPaneMakesFewEffectsAndEndsOnItsExactRows() {
        RetroVeilView veil = veil();
        veil.setLook(PaneRetroStyle.CRT, 1f);
        veil.setShare(1f);
        RetroEffectBinder binder = new RetroEffectBinder(pane, whole);
        binder.setStyle(PaneRetroStyle.CRT);
        int before = binder.mWraps;
        for (int i = 1; i <= 30; i++) {
            pane.setTranslationY(7 * i);
            veil.setShare(1f - i / 60f);
            binder.refresh();
        }
        assertTrue("made " + (binder.mWraps - before), binder.mWraps - before <= 6);

        settle();
        RetroUniforms still = new RetroUniforms();
        still.copyFrom(binder.mOnScreen);
        assertEquals(0.5f, still.veil, 0f);
        assertEquals(RetroUniforms.phase(210f, still.period), still.phaseY, 0.001f);
        binder.refresh();
        assertTrue("nothing more at rest", still.equals(binder.mOnScreen));
    }

    /**
     * The pane takes out of its picture exactly what the veil over it lays: all of it on the
     * Workspace, part on the way Home, none on Home, where a Float draws its own lines.
     */
    @Test
    public void thePaneFollowsTheVeilOverIt() {
        RetroVeilView veil = veil();
        veil.setLook(PaneRetroStyle.CRT, 1f);
        RetroEffectBinder binder = new RetroEffectBinder(pane, whole);
        binder.setStyle(PaneRetroStyle.CRT);
        for (float share : new float[] {1f, 0.4f, 0f}) {
            veil.setShare(share);
            binder.refresh();
            settle();
            assertEquals(share, binder.mOnScreen.veil, 0f);
            assertEquals("drawn only where some of it shows", share > 0f, veil.getVisibility() == View.VISIBLE);
        }
    }

    /** Starfield is the panes' alone: no veil over the Dock and the top row. */
    @Test
    public void starfieldLeavesTheChromePlain() {
        RetroVeilView veil = veil();
        veil.setShare(1f);
        veil.setLook(PaneRetroStyle.STARFIELD, 1f);
        assertFalse(veil.getVisibility() == View.VISIBLE);
        veil.setLook(PaneRetroStyle.TFT, 1f);
        assertTrue(veil.getVisibility() == View.VISIBLE);
    }

    /** A finger near a bent pane's corner reaches the text drawn under it, not the text it hides. */
    @Test
    public void aTouchLandsOnThePictureUnderTheFinger() {
        PaneContentFrame frame = new PaneContentFrame(activity);
        float[] got = new float[2];
        View text = new View(activity) {
            @Override public boolean onTouchEvent(MotionEvent event) {
                got[0] = event.getX();
                got[1] = event.getY();
                return true;
            }
        };
        frame.addView(text, new FrameLayout.LayoutParams(600, 900));
        root.addView(frame, new FrameLayout.LayoutParams(600, 900));
        root.measure(View.MeasureSpec.makeMeasureSpec(1080, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(2400, View.MeasureSpec.EXACTLY));
        root.layout(0, 0, 1080, 2400);
        frame.setRetroStyle(PaneRetroStyle.CRT);
        float[] card = new float[4];
        float bend = frame.retroBend(card);
        assertTrue("a CRT is bent out of the box", bend > 0f);
        float[] shown = new float[2];
        ScreenBend.shown(bend, card, 40f, 60f, shown);
        MotionEvent down = MotionEvent.obtain(0L, 0L, MotionEvent.ACTION_DOWN, shown[0], shown[1], 0);
        frame.dispatchTouchEvent(down);
        assertEquals(40f, got[0], 0.5f);
        assertEquals(60f, got[1], 0.5f);
        assertEquals("the event is handed back as it came", shown[0], down.getX(), 0.01f);
        down.recycle();
    }

    /** Lifting the first of two fingers moves nothing: the one left goes on from where it was. */
    @Test
    public void aLiftedFingerDoesNotMoveTheOtherOnABentPicture() {
        PaneContentFrame frame = new PaneContentFrame(activity);
        java.util.Map<Integer, Float> last = new java.util.HashMap<>();
        View text = new View(activity) {
            @Override public boolean onTouchEvent(MotionEvent event) {
                for (int i = 0; i < event.getPointerCount(); i++) last.put(event.getPointerId(i), event.getY(i));
                return true;
            }
        };
        frame.addView(text, new FrameLayout.LayoutParams(600, 900));
        root.addView(frame, new FrameLayout.LayoutParams(600, 900));
        root.measure(View.MeasureSpec.makeMeasureSpec(1080, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(2400, View.MeasureSpec.EXACTLY));
        root.layout(0, 0, 1080, 2400);
        frame.setRetroStyle(PaneRetroStyle.CRT);
        frame.dispatchTouchEvent(fingers(MotionEvent.ACTION_DOWN, new int[] {0}, 40f, 60f));
        frame.dispatchTouchEvent(fingers(MotionEvent.ACTION_POINTER_DOWN | 1 << MotionEvent.ACTION_POINTER_INDEX_SHIFT,
            new int[] {0, 1}, 40f, 60f, 560f, 840f));
        float held = last.get(1);
        frame.dispatchTouchEvent(fingers(MotionEvent.ACTION_POINTER_UP, new int[] {0, 1}, 40f, 60f, 560f, 840f));
        frame.dispatchTouchEvent(fingers(MotionEvent.ACTION_MOVE, new int[] {1}, 560f, 840f));
        assertEquals(held, last.get(1), 0.01f);
    }

    private static MotionEvent fingers(int action, int[] ids, float... xy) {
        MotionEvent.PointerProperties[] who = new MotionEvent.PointerProperties[ids.length];
        MotionEvent.PointerCoords[] where = new MotionEvent.PointerCoords[ids.length];
        for (int i = 0; i < ids.length; i++) {
            who[i] = new MotionEvent.PointerProperties();
            who[i].id = ids[i];
            who[i].toolType = MotionEvent.TOOL_TYPE_FINGER;
            where[i] = new MotionEvent.PointerCoords();
            where[i].x = xy[2 * i];
            where[i].y = xy[2 * i + 1];
            where[i].pressure = 1f;
        }
        return MotionEvent.obtain(0L, 0L, action, ids.length, who, where, 0, 0, 1f, 1f, 0, 0,
            android.view.InputDevice.SOURCE_TOUCHSCREEN, 0);
    }

    /**
     * Pong 12-23: a terminal sliding in from under Home was drawn twice in its first frames, for
     * no veil and then for a whole one, and one still out of sight was drawn as well.
     */
    @Test
    public void aPaneComingIntoSightIsDrawnOnceAndNotBeforeItShows() {
        RetroVeilView veil = veil();
        veil.setLook(PaneRetroStyle.CRT, 1f);
        veil.setShare(0f);
        boolean[] held = {false};
        RetroEffectBinder binder = new RetroEffectBinder(pane, new RetroEffectBinder.Shape() {
            @Override public float card(@NonNull View view, @NonNull float[] rect) {
                return whole.card(view, rect);
            }

            @Override public boolean tiled() {
                return true;
            }

            @Override public boolean carries() {
                return true;
            }

            @Override public void carry(boolean on, @NonNull float[] by) {
                held[0] = on;
            }
        });
        int below = root.getHeight();
        assertTrue("laid out", below > 100);
        pane.setTranslationY(below + 50f);
        binder.setStyle(PaneRetroStyle.CRT);
        int rest = binder.mWraps;

        pane.setTranslationY(below + 10f);
        veil.setShare(0.02f);
        binder.refresh();
        assertFalse("nothing held out of sight", held[0]);
        pane.setTranslationY(below - 20f);
        veil.setShare(0.05f);
        binder.refresh();
        assertTrue("held from the first frame it shows", held[0]);
        pane.setTranslationY(0f);
        veil.setShare(1f);
        binder.refresh();
        assertEquals("the picture it waited in is the one it comes in with", rest, binder.mWraps);
        settle();
        assertEquals("its exact rows once it stands", rest + 1, binder.mWraps);

        pane.setTranslationY(40f);
        binder.refresh();
        assertEquals("one as it sets off", rest + 2, binder.mWraps);
        pane.setTranslationY(below + 50f);
        veil.setShare(0f);
        binder.refresh();
        settle();
        assertEquals("and none for landing out of sight", rest + 2, binder.mWraps);
    }

    /** A touch tips a pane and shrinks it by a hair, over fifty frames; its picture is not made for each. */
    @Test
    public void aHairOfScaleMakesNoNewPicture() {
        RetroEffectBinder binder = new RetroEffectBinder(pane, whole);
        binder.setStyle(PaneRetroStyle.CRT);
        int rest = binder.mWraps;
        for (int frame = 1; frame <= 10; frame++) {
            pane.setScaleX(1f - 0.0001f * frame);
            pane.setScaleY(1f - 0.0001f * frame);
            binder.refresh();
        }
        assertEquals("a third of a px over the whole pane", rest, binder.mWraps);
        pane.setScaleX(0.99f);
        pane.setScaleY(0.99f);
        binder.refresh();
        assertEquals("three px are drawn", rest + 1, binder.mWraps);
        pane.setScaleX(1f);
        pane.setScaleY(1f);
        binder.refresh();
        assertEquals("and its own size exactly", rest + 2, binder.mWraps);
    }

    /** A Float on Home keeps its own lines while there is hardly a veil over it. */
    @Test
    public void aFloatOnHomeKeepsItsLinesThroughASmallDrag() {
        RetroVeilView veil = veil();
        veil.setLook(PaneRetroStyle.CRT, 1f);
        veil.setShare(0f);
        RetroEffectBinder binder = new RetroEffectBinder(pane, new RetroEffectBinder.Shape() {
            @Override public float card(@NonNull View view, @NonNull float[] rect) {
                return whole.card(view, rect);
            }

            @Override public boolean carries() {
                return true;
            }
        });
        binder.setStyle(PaneRetroStyle.CRT);
        int rest = binder.mWraps;
        for (int px = 1; px <= 4; px++) {
            pane.setTranslationY(-4f * px);
            veil.setShare(0.01f * px);
            binder.refresh();
        }
        assertEquals("no other picture", rest, binder.mWraps);
    }

    /**
     * A pane that can hold its picture is drawn once as it sets off and once as it stands: the
     * move and the veil's fade between them only scale the layer.
     */
    @Test
    public void aCarriedPaneIsDrawnOnceForTheWholeMove() {
        RetroVeilView veil = veil();
        veil.setLook(PaneRetroStyle.CRT, 1f);
        veil.setShare(1f);
        boolean[] held = {false};
        float[] scale = {1f, 1f, 1f};
        RetroEffectBinder binder = new RetroEffectBinder(pane, new RetroEffectBinder.Shape() {
            @Override public float card(@NonNull View view, @NonNull float[] rect) {
                return whole.card(view, rect);
            }

            @Override public boolean carries() {
                return true;
            }

            @Override public void carry(boolean on, @NonNull float[] by) {
                held[0] = on;
                System.arraycopy(by, 0, scale, 0, 3);
            }
        });
        binder.setStyle(PaneRetroStyle.CRT);
        assertFalse("at rest it holds nothing", held[0]);
        int rest = binder.mWraps;
        float last = 2f;
        for (int step = 1; step <= 10; step++) {
            pane.setTranslationY(40f * step);
            veil.setShare(1f - step / 10f);
            binder.refresh();
            assertTrue("held on the move", held[0]);
            assertTrue("dimmer as the veil leaves it", scale[0] < last);
            last = scale[0];
        }
        assertTrue("the glass under it wears the lines it left out", (binder.glassTint() & 0xFF) < 0xFF);
        assertEquals("a title bar round it wears none, as at rest", 0xFFFFFFFF, binder.groundTint());
        assertEquals("one picture for the move", rest + 1, binder.mWraps);
        settle();
        assertFalse("let go at rest", held[0]);
        assertEquals("and its own lines on Home", rest + 2, binder.mWraps);
        assertEquals("nothing left for the glass", 0xFFFFFFFF, binder.glassTint());
    }

    /**
     * A pane riding the keyboard keeps its one picture through a frame, or a finger, that stands
     * still on the way, and has its own again once it has landed.
     */
    @Test
    public void aTravellingPaneHoldsItsPictureThroughAStop() {
        RetroVeilView veil = veil();
        veil.setLook(PaneRetroStyle.CRT, 1f);
        veil.setShare(1f);
        boolean[] held = {false};
        RetroEffectBinder binder = new RetroEffectBinder(pane, new RetroEffectBinder.Shape() {
            @Override public float card(@NonNull View view, @NonNull float[] rect) {
                return whole.card(view, rect);
            }

            @Override public boolean carries() {
                return true;
            }

            @Override public void carry(boolean on, @NonNull float[] by) {
                held[0] = on;
            }
        });
        binder.setStyle(PaneRetroStyle.CRT);
        int rest = binder.mWraps;
        binder.setTravels(true);
        assertTrue("held before it has moved", held[0]);
        pane.setTranslationY(40f);
        binder.refresh();
        settle();
        binder.refresh();
        assertTrue("held through the stop", held[0]);
        assertEquals("one picture", rest + 1, binder.mWraps);
        pane.setTranslationY(0f);
        binder.setTravels(false);
        binder.refresh();
        settle();
        assertFalse(held[0]);
        assertEquals(rest + 2, binder.mWraps);
    }

    /** Under Overview the pane's program ran again in the sheet's glass on each of its frames (pong, 12-24). */
    @Test
    public void aPaneUnderASheetOfGlassHoldsThePictureItHasUntilTheSheetIsGone() {
        boolean[] held = {false};
        RetroEffectBinder binder = new RetroEffectBinder(pane, new RetroEffectBinder.Shape() {
            @Override public float card(@NonNull View view, @NonNull float[] rect) {
                return whole.card(view, rect);
            }

            @Override public boolean carries() {
                return true;
            }

            @Override public void carry(boolean on, @NonNull float[] by) {
                held[0] = on;
            }
        });
        binder.setStyle(PaneRetroStyle.CRT);
        binder.refresh();
        int rest = binder.mWraps;
        Object sheet = new Object();
        Object card = new Object();
        com.termux.app.chrome.UnderGlass.over(sheet);
        com.termux.app.chrome.UnderGlass.over(card);
        binder.refresh();
        assertTrue(held[0]);
        com.termux.app.chrome.UnderGlass.gone(sheet);
        assertTrue("the card is still over it", held[0]);
        com.termux.app.chrome.UnderGlass.gone(card);
        assertFalse(held[0]);
        assertEquals("the same picture throughout", rest, binder.mWraps);
    }
}
