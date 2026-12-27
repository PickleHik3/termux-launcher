package com.termux.view;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import com.termux.terminal.TerminalEmulator;
import com.termux.terminal.TerminalSession;
import com.termux.terminal.TerminalSessionClient;

import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;
import org.robolectric.shadows.ShadowLooper;
import org.robolectric.util.ReflectionHelpers;

import java.lang.reflect.Proxy;
import java.nio.charset.StandardCharsets;

/** A blinking cursor with an animation: when it moves, when it only blinks, and when it stops. */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 28)
public class CursorAnimationTest {

    private TerminalView mView;
    private TerminalEmulator mEmulator;

    @Before
    public void setUp() {
        mView = new TerminalView(RuntimeEnvironment.getApplication(), null);
        mView.setTerminalViewClient(silent(TerminalViewClient.class));
        mView.setTextSize(24);
        TerminalSession session = new TerminalSession("/bin/sh", "/", new String[0], new String[0], 200,
            silent(TerminalSessionClient.class));
        mEmulator = new TerminalEmulator(session, false, 20, 5, 8, 16, 10, null);
        mView.mEmulator = mEmulator;
        ReflectionHelpers.setField(session, "mEmulator", mEmulator);
        mView.mTermSession = session;
        mView.setCursorAnimation(CursorAnimation.DOTS);
        assertTrue(mView.setTerminalCursorBlinkerRate(600));
        mView.setTerminalCursorBlinkerState(true);
    }

    @Test
    public void inAnEmptyCellItMovesAndNeverGoesOut() {
        int first = shape();
        assertTrue("an animation's picture", CursorAnimation.isPicture(first));
        for (int step = 0; step < 6; step++) {
            pass(CursorAnimation.DOTS.stepMillis);
            assertTrue("there all the time", mEmulator.shouldCursorBeVisible());
        }
        assertEquals("round once", first, shape());
        pass(CursorAnimation.DOTS.stepMillis);
        assertFalse("and on", first == shape());
    }

    @Test
    public void overACharacterItBlinksSoTheCharacterCanBeRead() {
        enter("a\b");
        boolean out = false, in = false;
        for (int step = 0; step < 12; step++) {
            pass(CursorAnimation.DOTS.stepMillis);
            if (mEmulator.shouldCursorBeVisible()) in = true;
            else out = true;
            assertFalse("the cursor's own shape", CursorAnimation.isPicture(shape()));
        }
        assertTrue(in && out);
    }

    /** Left, at the end of a typed word: the next picture was due, and its call must not put the cursor out. */
    @Test
    public void movedOntoACharacterItShowsForAWholeBlinkFirst() {
        enter("ab");
        draw();
        pass(CursorAnimation.DOTS.stepMillis - 50);
        enter("\b");
        draw();
        pass(500);
        assertTrue(mEmulator.shouldCursorBeVisible());
        pass(150);
        assertFalse("and then it blinks", mEmulator.shouldCursorBeVisible());
    }

    @Test
    public void itStopsAsThePlainCursorWhenNothingHappens() {
        pass(CursorAnimation.REST_AFTER_MILLIS + 1_000);
        assertAtRest();

        // Enter on the last line: the prompt's cursor comes back to the very cell it was in.
        mView.handleKeyCode(android.view.KeyEvent.KEYCODE_ENTER, 0);
        pass(CursorAnimation.DOTS.stepMillis);
        assertTrue("a key sets it going", CursorAnimation.isPicture(shape()));
    }

    /** A full screen program that hides its cursor for each redraw of its clock, and puts it back. */
    @Test
    public void redrawsThatLeaveTheCursorWhereItWasDoNotKeepItMoving() {
        for (int second = 0; second <= CursorAnimation.REST_AFTER_MILLIS / 1_000; second++) {
            enter("\033[?25l\033[3;3H12:0" + second % 10);
            pass(500);
            enter("\033[1;1H\033[?25h");
            draw();
            pass(500);
        }
        assertAtRest();
    }

    @Test
    public void aHiddenCursorCostsNothingAndGoesOnWhenItIsBack() {
        enter("\033[?25l");
        draw();
        pass(CursorAnimation.DOTS.stepMillis);
        assertEquals("nothing runs", 0, ShadowLooper.shadowMainLooper().getNextScheduledTaskTime().toMillis());

        enter("\033[?25h");
        draw();
        int first = shape();
        pass(CursorAnimation.DOTS.stepMillis);
        assertTrue(CursorAnimation.isPicture(shape()));
        assertFalse(first == shape());
    }

    private void assertAtRest() {
        assertFalse("the plain cursor", CursorAnimation.isPicture(shape()));
        assertTrue(mEmulator.shouldCursorBeVisible());
        assertEquals("nothing runs", 0, ShadowLooper.shadowMainLooper().getNextScheduledTaskTime().toMillis());
    }

    private void draw() {
        mView.draw(new android.graphics.Canvas(android.graphics.Bitmap.createBitmap(400, 200,
            android.graphics.Bitmap.Config.ARGB_8888)));
    }

    /** A client that answers nothing. */
    private static <T> T silent(Class<T> client) {
        return client.cast(Proxy.newProxyInstance(client.getClassLoader(), new Class<?>[] {client},
            (proxy, method, args) -> {
                Class<?> type = method.getReturnType();
                return type == boolean.class ? (Object) false : type == int.class ? (Object) 0
                    : type == float.class ? (Object) 1f : null;
            }));
    }

    private int shape() {
        return mView.mRenderer.cursorShapeNow(mEmulator);
    }

    private void enter(String text) {
        byte[] bytes = text.getBytes(StandardCharsets.UTF_8);
        mEmulator.append(bytes, bytes.length);
    }

    private static void pass(long millis) {
        ShadowLooper.idleMainLooper(millis, java.util.concurrent.TimeUnit.MILLISECONDS);
    }
}
