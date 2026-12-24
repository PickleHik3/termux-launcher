package com.termux.app.launcher.drawer;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import android.app.Activity;
import android.app.Application;
import android.os.Build;
import android.view.View;
import android.widget.FrameLayout;

import com.termux.app.launcher.drawer.AppDrawerTransitionGeometry.Frame;

import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.ConscryptMode;
import org.robolectric.util.ReflectionHelpers;

/**
 * The close of a drawer whose search raised the built-in keyboard: the dock comes down to its
 * keyboard-down rest with the plane and the keyboard slides out, instead of both holding at the
 * raised layout until the close finishes and the stack is laid out again.
 *
 * <p>Reproduction (pong, Floating, Home, before the fix): on a slow drag-close the dock stayed at
 * y ~ 1530 with the keyboard's band under it through the whole close, then dropped to its rest at
 * y ~ 2180 in one frame when the close completed. Before the fix the dock's translation here was
 * only the lift, so its top ended the close at 1530, and the keyboard kept its raised place.
 */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = Build.VERSION_CODES.P, application = Application.class)
@ConscryptMode(ConscryptMode.Mode.OFF)
public class AppDrawerKeyboardLoweringTest {

    private static final int WIDTH = 1080;
    private static final int HEIGHT = 2412;
    /** The dock above the raised keyboard, where the stack's layout puts it during the drawer. */
    private static final Frame RAISED_DOCK = new Frame(24f, 1530f, WIDTH - 24f, 1680f);
    /** The dock at the pull, keyboard down: where it rests once the close has finished. */
    private static final Frame REST_DOCK = new Frame(24f, 2180f, WIDTH - 24f, 2330f);
    private static final float KEYBOARD_TOP = 1600f;
    private static final float KEYBOARD_HEIGHT = 730f;
    private static final float LIFT_PX = 21f;
    private static final float[] CLOSE = {1f, 0.9f, 0.7f, 0.5f, 0.3f, 0.2f, 0.12f, 0.1f, 0.08f,
        0.05f, 0.02f, 0f};

    private FakeAppDrawerHost host;
    private AppDrawerController controller;
    private AppDrawerPlaneView plane;
    private View dock;
    private View keyboard;

    @Before public void setUp() {
        Activity activity = Robolectric.buildActivity(Activity.class).get();
        FrameLayout root = new FrameLayout(activity);
        root.measure(View.MeasureSpec.makeMeasureSpec(WIDTH, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(HEIGHT, View.MeasureSpec.EXACTLY));
        root.layout(0, 0, WIDTH, HEIGHT);
        host = new FakeAppDrawerHost(activity, null);
        host.viewRoot = root;
        controller = new AppDrawerController(host);
        plane = new AppDrawerPlaneView(activity);
        dock = new View(activity);
        keyboard = new View(activity);
        ReflectionHelpers.setField(controller, "mPlane", plane);
        ReflectionHelpers.setField(controller, "mHostLayout", root);
        // The stack was laid out for the raised keyboard and the plane took that rect at p = 1.
        ReflectionHelpers.setField(controller, "mDockRect", RAISED_DOCK);
        ReflectionHelpers.setField(controller, "mPullDockRect", REST_DOCK);
        ReflectionHelpers.setField(controller, "mDockLiftGroup", new View[] {dock});
        ReflectionHelpers.setField(controller, "mKeyboardView", keyboard);
        ReflectionHelpers.setField(controller, "mHasBands", true);
        ReflectionHelpers.setField(controller, "mExtraKeysBand",
            new AppDrawerAccessoryChoreography.Band(KEYBOARD_TOP, 0f));
        ReflectionHelpers.setField(controller, "mKeyboardBand",
            new AppDrawerAccessoryChoreography.Band(KEYBOARD_TOP, KEYBOARD_HEIGHT));
        ReflectionHelpers.setField(controller, "mCapturedGapPx", 0f);
        ReflectionHelpers.setField(controller, "mOpenRadiusPx", 40f);
        ReflectionHelpers.setField(controller, "mSeedRadiusPx", 40f);
        ReflectionHelpers.setField(controller, "mLiftPx", LIFT_PX);
        // A drag-close: the finger is down, the drawer still counts as open, the keyboard is up.
        ReflectionHelpers.setField(controller, "mOpen", true);
        ReflectionHelpers.setField(controller, "mDragging", true);
        reveal(1f);
    }

    @Test public void floatingDockComesDownWithTheCloseAndTheKeyboardLeaves() {
        floating();
        host.closeLowersKeyboard = true;
        startClose();
        assertDockAndKeyboardLeaveTogether();
    }

    @Test public void dockedDockComesDownWithTheCloseAndTheKeyboardLeaves() {
        docked();
        host.closeLowersKeyboard = true;
        startClose();
        // Docked's plane stays the card to the end: its top lands on the dock's, its bottom on the
        // card's keyboard-down rest (no full-width sheet shrinking into the dock).
        assertDockAndKeyboardLeaveTogether(HEIGHT - 21f);
    }

    /**
     * Back close on pong (card4/back f011–f026): the drawer's own keyboard faded while it dropped,
     * its keys translucent over bare wallpaper. Through a Docked close it now stays opaque in its
     * card, slid by the open drawer's slide (keyboardSlidePx) on the close's own frames, with the
     * card's bottom one gap above its live top (cardBottomOverKeyboardPx).
     */
    @Test public void dockedCloseSlidesTheDrawersKeyboardAwayInItsCard() {
        docked();
        host.closeLowersKeyboard = true;
        startClose();
        float previousSlide = -1f;
        for (float p : CLOSE) {
            if (p < AppDrawerController.GLASS_FADE_END) break;
            applyFrame(p);
            float k = AppDrawerKeyboardLowering.reveal(1f, p);
            float slide = AppDrawerKeyboardSeparation.keyboardSlidePx(HEIGHT, KEYBOARD_TOP, k);
            if (k <= 0f) continue;
            assertEquals("opaque at p=" + p, 1f, keyboard.getAlpha(), 0f);
            assertEquals("slid at p=" + p, slide, keyboard.getTranslationY(), 1e-3f);
            assertTrue("following the close at p=" + p, slide >= previousSlide);
            previousSlide = slide;
            Frame frame = plane.getFrame();
            assertEquals("the card rides on it at p=" + p,
                AppDrawerKeyboardSeparation.cardBottomOverKeyboardPx(HEIGHT - 21f,
                    KEYBOARD_TOP + slide, 21f), frame.bottom, 1e-3f);
        }
    }

    /**
     * The same close under Floating: the drawer's own keyboard no longer fades (its glass, dim and
     * keys thinning out over bare wallpaper), it stays opaque and slides off the bottom on the
     * close's own frames, and the panel's bottom never reaches below one gap above its live top.
     */
    @Test public void floatingCloseSlidesTheDrawersKeyboardAwayOpaque() {
        floating();
        host.closeLowersKeyboard = true;
        startClose();
        float gap = (Float) ReflectionHelpers.callInstanceMethod(controller, "planeGapPx");
        float previousSlide = -1f;
        int checked = 0;
        for (float p : CLOSE) {
            if (p < AppDrawerController.GLASS_FADE_END) break;
            applyFrame(p);
            float k = AppDrawerKeyboardLowering.reveal(1f, p);
            if (k <= 0f) continue;
            float slide = AppDrawerKeyboardSeparation.keyboardSlidePx(HEIGHT, KEYBOARD_TOP, k);
            assertEquals("opaque at p=" + p, 1f, keyboard.getAlpha(), 0f);
            assertEquals("slid at p=" + p, slide, keyboard.getTranslationY(), 1e-3f);
            assertTrue("following the close at p=" + p, slide >= previousSlide);
            previousSlide = slide;
            assertTrue("the panel rides above it at p=" + p,
                plane.getFrame().bottom <= KEYBOARD_TOP + slide - gap + 1e-3f);
            checked++;
        }
        assertTrue(checked > 0);
    }

    /** A Back or fling close: the drawer is no longer open and the reveal is on its way down. */
    @Test public void aSettlingCloseLandsTheDockAtRestToo() {
        floating();
        host.closeLowersKeyboard = true;
        ReflectionHelpers.setField(controller, "mDragging", false);
        ReflectionHelpers.setField(controller, "mEngaged", true);
        controller.close(true);
        assertTrue((boolean) ReflectionHelpers.getField(controller, "mLowering"));
        assertDockAndKeyboardLeaveTogether();
    }

    /** A keyboard that was up before the drawer, or one the user took over, stays: so does the dock. */
    @Test public void aKeyboardThatStaysKeepsTheDockWhereItIs() {
        floating();
        host.closeLowersKeyboard = false;
        startClose();
        for (float p : CLOSE) applyFrame(p);
        assertEquals(RAISED_DOCK.top, dockTop(), 1e-3f);
        assertEquals(0f, keyboard.getTranslationY(), 1e-3f);
        assertEquals(1f, keyboard.getAlpha(), 1e-6f);
    }

    /** A drag-close given up and put back open leaves the keyboard up and stops lowering. */
    @Test public void aCloseThatComesBackOpenStopsLowering() {
        floating();
        host.closeLowersKeyboard = true;
        startClose();
        applyFrame(0.4f);
        ReflectionHelpers.setField(controller, "mDragging", false);
        applyFrame(1f);
        assertFalse((boolean) ReflectionHelpers.getField(controller, "mLowering"));
        assertEquals(0f, keyboard.getTranslationY(), 1e-3f);
        assertEquals(1f, keyboard.getAlpha(), 1e-6f);
    }

    /**
     * Back from the open drawer (pong, 12-24): the sheet stood whole over the dock's place in one
     * frame and the dock in the next. It fades over a dock already there, over the last third.
     */
    @Test public void aTimedCloseFadesTheSheetOverSeveralFrames() {
        docked();
        ReflectionHelpers.setField(controller, "mDragging", false);
        ReflectionHelpers.setField(controller, "mEngaged", true);
        reveal(0f);
        Object progress = ReflectionHelpers.getField(controller, "mProgress");
        ReflectionHelpers.setField(progress, "value", 1f);
        controller.close(true);
        int whole = 0;
        int fading = 0;
        float last = 1f;
        for (long ms = 0; ms <= 240 && controller.isEngaged(); ms += 11) {
            controller.doFrame(1_000_000_000L + ms * 1_000_000L);
            float shown = host.viewRoot.getAlpha();
            if (!controller.isEngaged()) break;
            assertTrue("only ever fainter: " + shown + " after " + last, shown <= last);
            last = shown;
            if (shown >= 1f) whole++;
            else if (shown > 0f) fading++;
        }
        assertTrue("whole for most of the way: " + whole, whole > 8);
        assertTrue("then fading, over some frames: " + fading, fading >= 3);
        assertEquals("gone before the drawer is taken down", 0f, last, 0f);
    }

    @Test public void policyCurve() {
        assertEquals(0f, AppDrawerKeyboardLowering.loweredFraction(1f), 0f);
        assertEquals(1f, AppDrawerKeyboardLowering.loweredFraction(
            AppDrawerController.CLOSE_FADE_FROM), 0f);
        assertEquals(1f, AppDrawerKeyboardLowering.loweredFraction(0f), 0f);
        assertEquals(650f, AppDrawerKeyboardLowering.offsetPx(1530f, 2180f, 0f), 0f);
        assertEquals(0f, AppDrawerKeyboardLowering.offsetPx(1530f, 2180f, 1f), 0f);
        assertEquals(812f, AppDrawerKeyboardLowering.keyboardExitPx(1600f, 2412f, 0.05f), 0f);
        assertEquals(0f, AppDrawerKeyboardLowering.reveal(1f, 0.05f), 0f);
        assertEquals(1f, AppDrawerKeyboardLowering.reveal(1f, 1f), 0f);
    }

    // ------------------------------------------------------------------ helpers

    private void assertDockAndKeyboardLeaveTogether() {
        assertDockAndKeyboardLeaveTogether(REST_DOCK.bottom);
    }

    private void assertDockAndKeyboardLeaveTogether(float planeBottomAtRest) {
        float previousDockTop = -Float.MAX_VALUE;
        for (float p : CLOSE) {
            applyFrame(p);
            float top = dockTop();
            // Only the lift's small hop may raise it: near the top of the close, and by less than a
            // pixel as it is paid back once the dock is down.
            float allowance = p > 0.5f ? LIFT_PX : 1f;
            assertTrue("p=" + p + " dock " + top + " after " + previousDockTop,
                top >= previousDockTop - allowance - 1e-3f);
            previousDockTop = top;
            if (p < AppDrawerController.GLASS_FADE_END) {
                // Not left at its raised place under a faded plane: gone past the bottom edge.
                assertTrue("p=" + p, KEYBOARD_TOP + keyboard.getTranslationY() >= HEIGHT);
                assertEquals("p=" + p, 0f, keyboard.getAlpha(), 1e-6f);
            }
        }
        // At rest, exactly where the keyboard-down layout puts the dock: nothing left to jump.
        assertEquals(REST_DOCK.top, dockTop(), 1e-3f);
        Frame frame = plane.getFrame();
        assertEquals(REST_DOCK.top, frame.top, 1e-3f);
        assertEquals(planeBottomAtRest, frame.bottom, 1e-3f);
    }

    private float dockTop() {
        return RAISED_DOCK.top + dock.getTranslationY();
    }

    private void startClose() {
        ReflectionHelpers.callInstanceMethod(controller, "beginLoweringIfKeyboardGoes");
    }

    private void docked() {
        ReflectionHelpers.setField(controller, "mRoundedStyle", false);
        host.marginPx = 21f;
        ReflectionHelpers.setField(controller, "mOpenRect",
            ReflectionHelpers.callInstanceMethod(controller, "resolveOpenRect"));
    }

    private void floating() {
        ReflectionHelpers.setField(controller, "mRoundedStyle", true);
        ReflectionHelpers.setField(controller, "mOpenRect",
            new Frame(24f, 125f, WIDTH - 24f, HEIGHT - 62f));
    }

    private void reveal(float k) {
        Object spring = ReflectionHelpers.getField(controller, "mReveal");
        ReflectionHelpers.setField(spring, "value", k);
        ReflectionHelpers.setField(spring, "target", k);
    }

    private void applyFrame(float p) {
        ReflectionHelpers.callInstanceMethod(controller, "applyFrame",
            ReflectionHelpers.ClassParameter.from(float.class, p));
    }
}
