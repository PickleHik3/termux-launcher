package com.termux.app.chrome;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import android.app.Application;
import android.os.Build;
import android.view.View;
import android.view.ViewGroup;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.test.core.app.ApplicationProvider;

import com.termux.app.chrome.HomeExitPolicy.Motion;
import com.termux.app.chrome.HomeExitPolicy.Step;

import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;

import java.util.ArrayList;
import java.util.List;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = Build.VERSION_CODES.P, application = Application.class)
public class HomeExitControllerTest {

    private static final class FakeFrames implements HomeExit.Frames {
        long now;
        Runnable frame;
        @Override public long nowMs() { return now; }
        @Override public void requestFrame(@NonNull Runnable cb) { frame = cb; }
        @Override public void removeFrame(@NonNull Runnable cb) { if (frame == cb) frame = null; }
        @Override public void postDelayed(@NonNull Runnable r, long ms) { }
        @Override public void removeDelayed(@NonNull Runnable r) { }

        void frameAt(long at) {
            now = at;
            Runnable cb = frame;
            frame = null;
            if (cb != null) cb.run();
        }
    }

    private static final class FakeHost implements HomeExitController.Host {
        final List<String> log = new ArrayList<>();
        final View member;
        boolean open = true;
        boolean draft;
        boolean inFront = true;
        boolean reduced;
        float speed = 1f;
        long exitDurationMs = -1L;
        int members = 1;
        Runnable leave;
        Runnable stay;
        boolean visible = true;
        /** Buttons unless a test says otherwise: the launcher's own motion. */
        boolean gestures;
        boolean turns;
        /** Whether closing everything closes a surface (the setup guide stays on Home). */
        boolean closes = true;
        @Nullable ViewGroup root;

        FakeHost(View member) { this.member = member; }

        @Override public boolean anyOpen() { return open; }
        @Override public boolean anyHoldsUnsavedChanges() { return draft; }
        @Override public boolean goesHome() { return inFront; }
        @Override public boolean reducedMotion() { return reduced; }
        @Override public float animationSpeed() { return speed; }
        @Override public boolean launcherVisible() { return visible; }
        @Override public boolean gestureNavigation() { return gestures; }
        @Override public boolean turnsToHomePage() { return turns; }
        @Override @Nullable public ViewGroup landingRoot() { return root; }
        @Override public void askBeforeLeaving(@NonNull Runnable l, @NonNull Runnable s) {
            log.add("ask");
            leave = l;
            stay = s;
        }
        @Override public int beginExit(@NonNull List<View> out, long durationMs) {
            log.add("begin");
            exitDurationMs = durationMs;
            if (members > 0) out.add(member);
            return members;
        }
        @Override public void endExit() {
            log.add("end");
            open = false;
        }
        @Override public boolean closeAllForHome(@NonNull Motion motion) {
            log.add("closeAll:" + motion);
            boolean closed = open && closes;
            if (closes) open = false;
            return closed;
        }
        @Override public void settle(@NonNull Step step, @NonNull Motion motion) {
            log.add("settle:" + step + ":" + motion);
        }
    }

    private FakeFrames frames;
    private FakeHost host;
    private HomeExitController controller;

    @Before public void setUp() {
        frames = new FakeFrames();
        host = new FakeHost(new View(ApplicationProvider.getApplicationContext()));
        controller = new HomeExitController(host, new HomeExit(frames));
    }

    @Test public void askThenLeaveFadesTheSurfacesAndSettlesAtTheEnd() {
        host.draft = true;
        controller.onHomePress();
        assertEquals(List.of("ask"), host.log);
        assertFalse(controller.isRunning());

        host.leave.run();
        assertEquals(List.of("ask", "begin"), host.log);
        assertTrue(controller.isRunning());
        frames.frameAt(0);
        frames.frameAt(HomeExit.DURATION_MS + 1);
        assertEquals(List.of("ask", "begin", "end", "settle:CLOSE_STAY:LAUNCHER"), host.log);
        assertFalse(controller.isRunning());
        assertEquals(1f, host.member.getAlpha(), 0f);
    }

    @Test public void askThenStayChangesNothing() {
        host.draft = true;
        controller.onHomePress();
        host.stay.run();
        assertEquals(List.of("ask"), host.log);
        assertFalse(controller.isRunning());
    }

    @Test public void aSecondPressDuringTheExitFinishesItAtOnce() {
        controller.onHomePress();
        frames.frameAt(0);
        assertTrue(controller.isRunning());
        controller.onHomePress();
        assertEquals(List.of("begin", "end", "settle:CLOSE_STAY:LAUNCHER"), host.log);
        assertFalse(controller.isRunning());
    }

    @Test public void reducedMotionClosesEverythingAtOnce() {
        host.reduced = true;
        controller.onHomePress();
        assertEquals(List.of("closeAll:NONE", "settle:CLOSE_STAY:NONE"), host.log);
    }

    @Test public void animationSpeedOffClosesEverythingAtOnce() {
        host.speed = 0f;
        controller.onHomePress();
        assertEquals(List.of("closeAll:NONE", "settle:CLOSE_STAY:NONE"), host.log);
        assertFalse(controller.isRunning());
    }

    @Test public void theExitRunsAtTheChosenAnimationSpeed() {
        host.speed = 1.5f;
        controller.onHomePress();
        long slower = Math.round(HomeExit.DURATION_MS * 1.5);
        assertEquals("the members are told the stretched length", slower, host.exitDurationMs);
        frames.frameAt(0);
        frames.frameAt(HomeExit.DURATION_MS + 1);
        assertTrue("still fading past the Normal length", controller.isRunning());
        frames.frameAt(slower + 1);
        assertEquals(List.of("begin", "end", "settle:CLOSE_STAY:LAUNCHER"), host.log);
    }

    @Test public void noMembersSettlesAtOnce() {
        host.members = 0;
        controller.onHomePress();
        assertEquals(List.of("begin", "settle:CLOSE_STAY:LAUNCHER"), host.log);
    }

    @Test public void nothingOpenGoesHomeOrReturns() {
        host.open = false;
        controller.onHomePress();
        host.inFront = false;
        host.visible = false;
        controller.onHomePress();
        assertEquals(List.of("closeAll:LAUNCHER", "settle:GO_HOME:LAUNCHER",
            "closeAll:SYSTEM", "settle:RETURN:SYSTEM"), host.log);
    }

    /** A window whose pages host the landing can hide, the activity's layer ids. */
    private ViewGroup windowWithPages() {
        android.app.Activity activity =
            org.robolectric.Robolectric.buildActivity(android.app.Activity.class).setup().get();
        android.widget.FrameLayout root = new android.widget.FrameLayout(activity);
        android.widget.FrameLayout pages = new android.widget.FrameLayout(activity);
        pages.setId(com.termux.R.id.activity_termux_root_relative_layout);
        root.addView(pages);
        activity.setContentView(root);
        return root;
    }

    @Test public void aGestureHomeOverTheDrawerClosesAtOnceAndSettlesBehindTheHiddenFrame() {
        // The recording of 12-15: the system shrinks the window under the swipe; the drawer's own
        // fade and the keyboard's slide used to land after it.
        host.gestures = true;
        host.root = windowWithPages();
        View pages = host.root.findViewById(com.termux.R.id.activity_termux_root_relative_layout);
        controller.onHomePress();
        assertEquals("no fade: closed now, the settle after the hidden frame",
            List.of("closeAll:SYSTEM"), host.log);
        assertEquals(0f, pages.getTransitionAlpha(), 0f);
        assertTrue(controller.isRunning());

        controller.finishNow();
        assertEquals(List.of("closeAll:SYSTEM", "settle:CLOSE_STAY:SYSTEM"), host.log);
        assertEquals(1f, pages.getTransitionAlpha(), 0f);
        assertFalse(controller.isRunning());
    }

    @Test public void aGestureHomeThatClosesNothingIsNotHeld() {
        // The setup guide stays on Home: nothing on screen changes, so no frame blinks the pages.
        host.gestures = true;
        host.closes = false;
        host.root = windowWithPages();
        View pages = host.root.findViewById(com.termux.R.id.activity_termux_root_relative_layout);
        controller.onHomePress();
        assertEquals(List.of("closeAll:SYSTEM", "settle:CLOSE_STAY:SYSTEM"), host.log);
        assertEquals(1f, pages.getTransitionAlpha(), 0f);
        assertFalse(controller.isRunning());
    }

    @Test public void aGestureHomeOverTheDrawerWithNoWindowSettlesAtOnce() {
        host.gestures = true;
        controller.onHomePress();
        assertEquals(List.of("closeAll:SYSTEM", "settle:CLOSE_STAY:SYSTEM"), host.log);
        assertFalse(controller.isRunning());
    }

    @Test public void aGestureHomeIgnoresAnimationSpeed() {
        host.gestures = true;
        for (float speed : new float[] {0f, 0.67f, 1f, 1.5f}) {
            host.log.clear();
            host.open = true;
            host.speed = speed;
            controller.onHomePress();
            assertEquals("speed " + speed,
                List.of("closeAll:SYSTEM", "settle:CLOSE_STAY:SYSTEM"), host.log);
        }
    }

    @Test public void aSurfaceLeftOpenWhileAwayClosesAtOnceOnTheWayBack() {
        host.inFront = false;
        host.visible = false;
        host.root = windowWithPages();
        controller.onHomePress();
        assertEquals("the system brings the window in; nothing to hold on a window not shown",
            List.of("closeAll:SYSTEM", "settle:CLOSE_STAY:SYSTEM"), host.log);
        assertFalse(controller.isRunning());
    }

    @Test public void theAnswerToTheQuestionIsTheLaunchersMotionEvenWithGestures() {
        host.gestures = true;
        host.draft = true;
        controller.onHomePress();
        host.leave.run();
        assertEquals("the swipe's motion ended while it asked",
            List.of("ask", "begin"), host.log);
        frames.frameAt(0);
        frames.frameAt(HomeExit.DURATION_MS + 1);
        assertEquals(List.of("ask", "begin", "end", "settle:CLOSE_STAY:LAUNCHER"), host.log);
    }

    @Test public void aGestureHomeFromTheTerminalSettlesBehindTheHiddenFrame() {
        host.gestures = true;
        host.open = false;
        host.turns = true;
        host.root = windowWithPages();
        View pages = host.root.findViewById(com.termux.R.id.activity_termux_root_relative_layout);
        controller.onHomePress();
        assertEquals("closed now, settled after the hidden frame",
            List.of("closeAll:SYSTEM"), host.log);
        assertTrue(controller.isRunning());
        assertEquals(0f, pages.getTransitionAlpha(), 0f);

        controller.finishNow();
        assertEquals(List.of("closeAll:SYSTEM", "settle:GO_HOME:SYSTEM"), host.log);
        assertFalse(controller.isRunning());
        assertEquals(1f, pages.getTransitionAlpha(), 0f);
    }

    @Test public void aSecondPressOrAPauseDuringTheLandingSettlesItOnce() {
        host.gestures = true;
        host.open = false;
        host.turns = true;
        host.root = windowWithPages();
        controller.onHomePress();
        controller.onHomePress();
        assertEquals(List.of("closeAll:SYSTEM", "settle:GO_HOME:SYSTEM"), host.log);
        assertFalse(controller.isRunning());

        host.log.clear();
        controller.onHomePress();
        controller.onPause();
        assertEquals(List.of("closeAll:SYSTEM", "settle:GO_HOME:SYSTEM"), host.log);
        assertFalse(controller.isRunning());
    }

    @Test public void buttonsAHomePageOrNoWindowSettleAtOnce() {
        host.open = false;
        host.root = windowWithPages();
        host.turns = true;
        controller.onHomePress();
        host.gestures = true;
        host.turns = false;
        controller.onHomePress();
        host.turns = true;
        host.root = null;
        controller.onHomePress();
        assertEquals(List.of("closeAll:LAUNCHER", "settle:GO_HOME:LAUNCHER",
            "closeAll:SYSTEM", "settle:GO_HOME:SYSTEM",
            "closeAll:SYSTEM", "settle:GO_HOME:SYSTEM"), host.log);
        assertFalse(controller.isRunning());
    }
}
