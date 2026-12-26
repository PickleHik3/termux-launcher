package com.termux.app;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import android.content.Context;
import android.graphics.Rect;
import android.os.Build;
import android.util.SparseArray;
import android.view.View;
import android.widget.FrameLayout;
import android.widget.LinearLayout;

import androidx.annotation.Nullable;

import com.termux.R;
import com.termux.app.place.KeyboardRide;
import com.termux.app.place.PlaceKeyboard;
import com.termux.app.terminal.inappkeyboard.KeyboardContainerLayout;
import com.termux.app.window.FrameGuards;
import com.termux.app.window.FramePipeline;
import com.termux.app.window.Counters;

import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;

/** Where {@link KeyboardRenderer} draws the keyboard: at rest, across a crossing and at its landing. */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = Build.VERSION_CODES.P)
public class KeyboardRendererTest {

    private static final int WIDTH = 1080;
    private static final int KEYBOARD = 600;

    private final SparseArray<View> mViews = new SparseArray<>();
    private boolean mFrontHome;
    private boolean mHeld;
    private int mDownPx;
    private int mFootPx;
    private KeyboardRenderer mRenderer;
    private FramePipeline mFrames;
    private FrameLayout mContainer;
    private KeyboardContainerLayout mKeyboard;
    private FrameLayout mBody;

    @Before public void setUp() {
        build();
        Counters.clear();
        Counters.enable(true, null);
    }

    @After public void tearDown() {
        Counters.enable(false, null);
        Counters.clear();
    }

    /** The keyboard laid out in its container, over a body with 100 left under it. */
    private void build() {
        Context context = RuntimeEnvironment.getApplication();
        mViews.clear();
        mContainer = new FrameLayout(context);
        mKeyboard = new KeyboardContainerLayout(context);
        mContainer.addView(mKeyboard);
        mContainer.layout(0, 0, WIDTH, KEYBOARD);
        mKeyboard.layout(0, 0, WIDTH, KEYBOARD);
        FrameLayout parent = new FrameLayout(context);
        parent.layout(0, 0, WIDTH, 2000);
        mBody = new FrameLayout(context);
        FrameLayout.LayoutParams params = new FrameLayout.LayoutParams(
            FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT);
        params.bottomMargin = 100;
        parent.addView(mBody, params);
        mBody.layout(0, 0, WIDTH, 1900);
        mViews.put(R.id.docked_keyboard_host, mContainer);
        mViews.put(R.id.inapp_keyboard_container, mKeyboard);
        mViews.put(R.id.terminal_background, mBody);
        mRenderer = new KeyboardRenderer(new KeyboardRenderer.Views() {
            @Nullable @Override public View view(int id) { return mViews.get(id); }
            @Override public int keyboardDesiredHeightPx() { return KEYBOARD; }
            @Override public int keyboardFootPx() { return mFootPx; }
            @Override public int keyboardDownLaidOutPx() { return mDownPx; }
            @Override public boolean frontIsHome() { return mFrontHome; }
            @Override public boolean othersOwnContainer() { return mHeld; }
        });
        // A pipeline with no window: its step runs when the table is flushed.
        mFrames = new FramePipeline();
        mRenderer.attach(mFrames);
        mRenderer.setRooms(100, 400);
        flush();
    }

    private void flush() {
        mFrames.flush("test");
    }

    private void travel(float travelPx) {
        mRenderer.setTravel(travelPx, 0f);
    }

    private static String clip(View v) {
        Rect r = v.getClipBounds();
        return r == null ? "none" : r.toShortString();
    }

    /** Everything the renderer writes to the container, the keyboard and the body. */
    private String drawn() {
        return "container ty=" + mContainer.getTranslationY() + " clip=" + clip(mContainer)
            + " keyboard tx=" + mKeyboard.getTranslationX() + " ty=" + mKeyboard.getTranslationY()
            + " clip=" + clip(mKeyboard) + " body clip=" + clip(mBody);
    }

    // ---- At rest -----------------------------------------------------------------------------

    @Test public void aKeyboardLaidOutButDownStandsItsHeightLowerCutWholeAndTakesNoTouch() {
        mDownPx = KEYBOARD;
        mRenderer.applyAtRest();
        flush();
        assertEquals(KEYBOARD, mContainer.getTranslationY(), 0f);
        assertEquals("no row of it shows", 0, mKeyboard.getClipBounds().bottom);
        assertTrue(mKeyboard.isTouchRefused());

        mDownPx = 0;
        mRenderer.applyAtRest();
        flush();
        assertEquals(0f, mContainer.getTranslationY(), 0f);
        assertNull(mContainer.getClipBounds());
        assertNull(mKeyboard.getClipBounds());
        assertFalse(mKeyboard.isTouchRefused());
    }

    /**
     * The pass that laid the keyboard out down counts its keys from its own measure and foot. A few
     * pixels short of what the renderer reads, the top row stood in the band under the pill.
     */
    @Test public void aDownKeyboardIsCutWholeWhenItsCountsDiffer() {
        mFootPx = 48;
        mDownPx = KEYBOARD - 60;
        mRenderer.applyAtRest();
        flush();
        assertEquals(0, mKeyboard.getClipBounds().bottom);
    }

    @Test public void aFrameEqualToTheLastWritesNothing() {
        travel(120f);
        flush();
        assertEquals(120f, mContainer.getTranslationY(), 0f);
        assertNotNull(mContainer.getClipBounds());
        int before = mRenderer.mWriteCount;
        mRenderer.applyAtRest();
        travel(120f);
        flush();
        assertEquals(before, mRenderer.mWriteCount);
    }

    @Test public void aForeignWriteIsHeard() {
        travel(120f);
        flush();
        assertEquals(0, Counters.countOf(FrameGuards.FOREIGN_WRITER));
        mContainer.setTranslationY(7f);
        mRenderer.apply();
        assertEquals(1, Counters.countOf(FrameGuards.FOREIGN_WRITER));
        assertTrue(Counters.lines().toString(),
            Counters.lines().toString().contains("docked_keyboard_host.translationY"));
    }

    // ---- The system keyboard over Home -------------------------------------------------------

    @Test public void theSystemKeyboardLiftsAWindowsKeyboardAndNotHomes() {
        mRenderer.setHomeCover(true, 0);
        mFrontHome = true;
        mRenderer.setTravel(10f, 300f);
        flush();
        assertEquals("Home stands under it", 10f, mContainer.getTranslationY(), 0f);
        mFrontHome = false;
        mRenderer.setTravel(10f, 301f);
        flush();
        assertEquals(-291f, mContainer.getTranslationY(), 0f);
    }

    @Test public void whatTheWindowsResizeTookIsStoodBackDownOverHome() {
        mFrontHome = true;
        mRenderer.setHomeCover(true, 120);
        mRenderer.setTravel(0f, 30f);
        flush();
        assertEquals(120f, mContainer.getTranslationY(), 0f);
        mRenderer.setTravel(0f, 0f);
        flush();
        assertEquals(120f, mContainer.getTranslationY(), 0f);
    }

    // ---- Crossings and landings --------------------------------------------------------------

    /** Home to a window with one keyboard state on both: the travel at the crossing's last frame. */
    private void lastCrossingFrame(boolean keyboardUp) {
        mRenderer.setRestKeyboards(keyboardUp, keyboardUp);
        mRenderer.setEnds(true, false, 1f, KeyboardRide.LEAVES_LEFT);
        travel(keyboardUp ? 0f : KEYBOARD - mFootPx);
        flush();
    }

    @Test public void theLandingDrawsTheCrossingsLastFrame() {
        for (int foot : new int[] {0, 63}) for (boolean up : new boolean[] {false, true}) {
            String at = "foot=" + foot + " up=" + up;
            mFootPx = foot;
            mDownPx = up ? 0 : KEYBOARD - foot;
            mFrontHome = true; // Home is committed while the crossing runs.
            build();
            lastCrossingFrame(up);
            String last = drawn();
            // The wall commits to the window before the landing's frame, whose travel is still the
            // crossing's: the down keyboard's own share is not added to it.
            mFrontHome = false;
            mRenderer.onLanding();
            flush();
            assertEquals(at + " landing", last, drawn());
            travel(0f);
            flush();
            assertEquals(at + " rest", last, drawn());
            assertEquals(at, 0, Counters.countOf(FrameGuards.LANDING_WROTE));
        }
    }

    @Test public void aLandingThatMovesTheKeyboardIsCountedForThatFrameAlone() {
        travel(120f);
        flush();
        mRenderer.onLanding();
        travel(0f);
        flush();
        long landed = Counters.countOf(FrameGuards.LANDING_WROTE);
        assertTrue(landed > 0);
        travel(60f);
        flush();
        assertEquals(landed, Counters.countOf(FrameGuards.LANDING_WROTE));
    }

    @Test public void aKeyboardOnePageHasUpRidesSidewaysWithIt() {
        mRenderer.setRestKeyboards(false, true);
        mRenderer.setEnds(true, false, 0.5f, KeyboardRide.LEAVES_LEFT);
        travel(KEYBOARD / 2f);
        flush();
        assertEquals("in from the right with the window", WIDTH / 2f, mKeyboard.getTranslationX(), 0f);
        assertEquals("at its rest height", 0f,
            mContainer.getTranslationY() + mKeyboard.getTranslationY(), 0f);
        assertNull("whole", mKeyboard.getClipBounds());
    }

    @Test public void aKeyboardBothPagesHaveUpStandsStill() {
        mRenderer.setRestKeyboards(true, true);
        mRenderer.setEnds(true, false, 0.5f, KeyboardRide.LEAVES_LEFT);
        flush();
        assertEquals(0f, mKeyboard.getTranslationX(), 0f);
        assertEquals(0f, mContainer.getTranslationY(), 0f);
    }

    @Test public void aFloatingKeyboardRidesOnItsOwnHost() {
        FrameLayout host = new FrameLayout(RuntimeEnvironment.getApplication());
        mContainer.removeView(mKeyboard);
        host.addView(mKeyboard);
        mViews.put(R.id.floating_keyboard_host, host);
        mRenderer.setRestKeyboards(true, false);
        mRenderer.setEnds(true, false, 0.25f, KeyboardRide.LEAVES_LEFT);
        flush();
        assertEquals(-WIDTH / 4f, host.getTranslationX(), 0f);
        assertEquals(0f, mKeyboard.getTranslationX(), 0f);
        mRenderer.onLanding();
        flush();
        assertEquals(0f, host.getTranslationX(), 0f);
    }

    /** Home 2 with the keyboard up to Home 1 without: it rides out, and stays out once landed. */
    @Test public void aHomePagesKeyboardLeavesWithItAndTheLandingDoesNotBringItBack() {
        mFrontHome = true;
        mRenderer.setRestKeyboards(true, true);
        mRenderer.setHomePageKeyboards(PlaceKeyboard.PAGE_UP, PlaceKeyboard.PAGE_DOWN);
        mRenderer.setEnds(true, true, 0.5f, KeyboardRide.LEAVES_RIGHT);
        flush();
        assertEquals(WIDTH / 2f, mKeyboard.getTranslationX(), 0f);
        // Landed before the hide is laid out: drawn down from here.
        mRenderer.landHomePage(PlaceKeyboard.PAGE_DOWN);
        flush();
        assertEquals(0f, mKeyboard.getTranslationX(), 0f);
        assertEquals(KEYBOARD, mContainer.getTranslationY(), 0f);
        // Laid out down, the rest draws the same.
        String landed = drawn();
        mDownPx = KEYBOARD;
        mRenderer.applyAtRest();
        flush();
        assertEquals(landed, drawn());
    }

    @Test public void homesLettersLeaveOverTheEdgeTheyStandOn() {
        Context context = RuntimeEnvironment.getApplication();
        for (boolean right : new boolean[] {false, true}) {
            LinearLayout edge = new LinearLayout(context);
            edge.setId(right ? R.id.place_edge_stack_right : R.id.place_edge_stack_left);
            View letters = new View(context);
            edge.addView(letters);
            mViews.put(R.id.place_az_bar_host, letters);
            mRenderer.setEnds(true, false, 0.5f, KeyboardRide.LEAVES_LEFT);
            flush();
            assertEquals((right ? 0.5f : -0.5f) * WIDTH, letters.getTranslationX(), 0f);
            mRenderer.onLanding();
            flush();
            assertEquals(0f, letters.getTranslationX(), 0f);
        }
    }

    // ---- The body ----------------------------------------------------------------------------

    /** Laid out once at the smallest room, the body is cut to the page in front's. */
    @Test public void theBodyIsCutToThePageInFrontsRoomAndACrossingBlendsThem() {
        mFrontHome = true;
        mRenderer.applyAtRest();
        flush();
        assertNull("Home's room is the layout's", mBody.getClipBounds());
        mFrontHome = false;
        mRenderer.applyAtRest();
        flush();
        assertEquals(1600, mBody.getClipBounds().bottom);
        mRenderer.setEnds(false, true, 0.5f, KeyboardRide.LEAVES_RIGHT);
        flush();
        assertEquals(1750, mBody.getClipBounds().bottom);
    }

    @Test public void aBodyLaidOutAtAnotherSizeIsCutAgain() {
        mFrontHome = false;
        mRenderer.applyAtRest();
        flush();
        ((FrameLayout) mBody.getParent()).layout(0, 0, WIDTH, 2200);
        mBody.layout(0, 0, WIDTH, 2100);
        flush();
        assertEquals(1800, mBody.getClipBounds().bottom);
    }

    /**
     * The canvas reaches up under the status bar while the wall moves and comes back down as it
     * rests: the body's top margin follows at once and its parent's height on the next layout. A
     * frame between the two cuts the body as the last crossing frame did. A body that is gone keeps
     * a 0x0 frame.
     */
    @Test public void theBodyCutHoldsWhileTheCanvasReachAwaitsLayout() {
        int reach = 84;
        mFrontHome = false;
        for (boolean gone : new boolean[] {false, true})
            for (boolean comingDown : new boolean[] {true, false}) {
                String at = (comingDown ? "reach 84->0" : "reach 0->84") + (gone ? " gone" : "");
                build();
                View parent = (View) mBody.getParent();
                int before = comingDown ? reach : 0;
                FrameLayout.LayoutParams params = (FrameLayout.LayoutParams) mBody.getLayoutParams();
                params.topMargin = before;
                mBody.setLayoutParams(params);
                if (gone) {
                    mBody.setVisibility(View.GONE);
                    mBody.layout(0, 0, 0, 0);
                }
                layOut(parent, 2000 + before);
                lastCrossingFrame(true);
                String last = clip(mBody);
                params.topMargin = reach - before;
                mBody.setLayoutParams(params);
                mRenderer.onLanding();
                flush();
                assertEquals(at + ", layout pending", last, clip(mBody));
                layOut(parent, 2000 + reach - before);
                mRenderer.applyAtRest();
                flush();
                assertEquals(at + ", laid out", last, clip(mBody));
            }
    }

    private static void layOut(View parent, int heightPx) {
        parent.measure(View.MeasureSpec.makeMeasureSpec(WIDTH, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(heightPx, View.MeasureSpec.EXACTLY));
        parent.layout(0, 0, WIDTH, heightPx);
    }

    // ---- Another surface holds the container ---------------------------------------------------

    /** The drawer slides the keyboard itself, then hands it back uncut. */
    @Test public void aKeyboardPutDownUnderTheDrawerIsCutWholeOnceTheDrawerLetsGo() {
        for (boolean told : new boolean[] {true, false}) {
            mDownPx = 0;
            build();
            mHeld = true;
            mDownPx = KEYBOARD;
            mRenderer.apply();
            assertEquals(0, mKeyboard.getClipBounds().bottom);
            mKeyboard.setClipBounds(null);
            mHeld = false;
            // Told by the drawer, or a frame booked by anything else after the close.
            if (told) {
                mRenderer.othersLetGo();
                flush();
            } else {
                mRenderer.apply();
            }
            assertEquals("told=" + told, 0, mKeyboard.getClipBounds().bottom);
            assertEquals(KEYBOARD, mContainer.getTranslationY(), 0f);
        }
    }
}
