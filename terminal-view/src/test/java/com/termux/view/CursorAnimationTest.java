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

/** What the cursor does by itself: when it moves, when it only blinks, when it stops, and what it says of a command. */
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
        mView.setCursorAnimation(CursorAnimation.ECHO);
        assertTrue(mView.setTerminalCursorBlinkerRate(600));
        mView.setTerminalCursorBlinkerState(true);
    }

    @Test
    public void inAnEmptyCellItMovesAndNeverGoesOut() {
        int first = shape();
        assertTrue("an animation's picture", CursorAnimation.isPicture(first));
        for (int step = 0; step < CursorAnimation.ECHO.pictures; step++) {
            pass(CursorAnimation.ECHO.stepMillis);
            assertTrue("there all the time", mEmulator.shouldCursorBeVisible());
        }
        assertEquals("round once", first, shape());
        pass(CursorAnimation.ECHO.stepMillis);
        assertFalse("and on", first == shape());
    }

    @Test
    public void overACharacterItBlinksSoTheCharacterCanBeRead() {
        enter("a\b");
        boolean out = false, in = false;
        for (int step = 0; step < 12; step++) {
            pass(CursorAnimation.ECHO.stepMillis);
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
        pass(CursorAnimation.ECHO.stepMillis - 50);
        enter("\b");
        draw();
        pass(500);
        assertTrue(mEmulator.shouldCursorBeVisible());
        pass(150);
        assertFalse("and then it blinks", mEmulator.shouldCursorBeVisible());
    }

    @Test
    public void itStopsWhenNothingHappens() {
        pass(CursorAnimation.REST_AFTER_MILLIS + 1_000);
        assertAtRest();

        // Enter on the last line: the prompt's cursor comes back to the very cell it was in.
        mView.handleKeyCode(android.view.KeyEvent.KEYCODE_ENTER, 0);
        pass(CursorAnimation.ECHO.stepMillis);
        int first = shape();
        pass(CursorAnimation.ECHO.stepMillis);
        assertFalse("a key sets it going", first == shape());
    }

    /** vim's bar says which mode it is in; back with the user's own shape the animation is back. */
    @Test
    public void aProgramsOwnShapeIsShownInstead() {
        enter("\033[5 q");
        draw();
        pass(CursorAnimation.ECHO.stepMillis);
        assertEquals(TerminalEmulator.TERMINAL_CURSOR_STYLE_BAR, shape());

        enter("\033[1 q");
        draw();
        pass(700);
        assertTrue(CursorAnimation.isPicture(shape()));
    }

    /** Its underline leaves a character readable. */
    @Test
    public void theCometRunsUnderACharacter() {
        mView.setCursorAnimation(CursorAnimation.COMET);
        mView.setTerminalCursorBlinkerState(true);
        enter("a\b");
        draw();
        for (int step = 0; step < 12; step++) {
            pass(CursorAnimation.COMET.stepMillis);
            assertTrue(mEmulator.shouldCursorBeVisible() && shows(CursorAnimation.COMET));
        }
    }

    /** The trail lands on the bar the cell shows, and over a character on the plain cursor. */
    @Test
    public void whatFollowsTheCursorIsToldWhereItStandsInItsCell() {
        android.graphics.RectF cell = new android.graphics.RectF(24, 0, 48, 42);
        assertTrue(mView.narrowToAnimatedCursor(cell));
        assertEquals(new android.graphics.RectF(34, 0, 38, 42), cell);
        enter("a\b");
        assertFalse(mView.narrowToAnimatedCursor(cell));
    }

    @Test
    public void aCommandThatRunsIsShownUntilItEnds() {
        showCommands();
        enter("\033]133;C\007\r\n");
        draw();
        pass(CursorAnimation.RUNNING_AFTER_MILLIS - 50);
        assertEquals("a quick one says nothing yet", 0, shape());
        pass(100);
        assertTrue(shows(CursorAnimation.RUNNING));

        end(0);
        assertTrue(shows(CursorAnimation.DONE));
        pass(CursorAnimation.DONE.stepMillis * CursorAnimation.DONE.pictures + 50);
        assertPlainAndStill();
    }

    @Test
    public void aFailedCommandShakesAndOneTheUserStoppedDoesNot() {
        showCommands();
        enter("\033]133;C\007\r\n");
        end(2);
        assertTrue(shows(CursorAnimation.FAILED));
        pass(CursorAnimation.FAILED.stepMillis * CursorAnimation.FAILED.pictures + 50);
        assertPlainAndStill();

        enter("\033]133;C\007\r\n");
        draw();
        pass(1_000);
        assertTrue(shows(CursorAnimation.RUNNING));
        mView.handleKeyCode(android.view.KeyEvent.KEYCODE_ENTER, 0);
        assertFalse("not for one drawing more", shows(CursorAnimation.RUNNING));
        end(130);
        assertPlainAndStill();

        // Ctrl+Z on a build or an editor.
        enter("\033]133;C\007\r\n");
        end(148);
        assertPlainAndStill();
    }

    /** Enter on an empty line: the shell reports the last status again. */
    @Test
    public void aPromptWithNoCommandBeforeItSaysNothing() {
        showCommands();
        end(2);
        assertPlainAndStill();
    }

    /** A program that asks something is waiting for the user, and a full screen one has a cursor of its own. */
    @Test
    public void aProgramThatIsTypedIntoOrFillsTheScreenHasThePlainCursor() {
        showCommands();
        enter("\033]133;C\007\r\n");
        draw();
        pass(1_000);
        enter("\033[?1049h");
        draw();
        pass(200);
        assertPlainAndStill();
        enter("\033[?1049l");
        draw();
        pass(200);
        assertTrue(shows(CursorAnimation.RUNNING));

        // Reading back is not typing.
        mView.handleKeyCode(android.view.KeyEvent.KEYCODE_PAGE_UP, com.termux.terminal.KeyHandler.KEYMOD_SHIFT);
        mView.handleKeyCode(android.view.KeyEvent.KEYCODE_SHIFT_LEFT, 0);
        assertTrue(shows(CursorAnimation.RUNNING));

        mView.handleKeyCode(android.view.KeyEvent.KEYCODE_ENTER, 0);
        pass(1_000);
        assertPlainAndStill();

        // Home and back, another pane and back: the cursor starts anew, the command does not.
        mView.setTerminalCursorBlinkerState(true);
        draw();
        pass(1_000);
        assertPlainAndStill();
    }

    /** The end is shown where the cursor's trail lands, not under it. */
    @Test
    public void anEndWaitsForTheTrailToLand() {
        boolean[] flying = {true};
        mView.setCursorTrailListener(new TerminalView.CursorTrailListener() {
            @Override public void onCursorMayHaveMoved(TerminalView view) {}
            @Override public void onCursorTrailSnap(TerminalView view) {}
            @Override public void onCursorTrailEnabledChanged(TerminalView view, boolean enabled) {}
            @Override public boolean isCursorTrailFlying(TerminalView view) { return flying[0]; }
        });
        showCommands();
        enter("\033]133;C\007\r\n");
        end(0);
        pass(200);
        assertFalse(shows(CursorAnimation.DONE));
        flying[0] = false;
        pass(60);
        assertTrue(shows(CursorAnimation.DONE));

        flying[0] = true;
        enter("\033]133;C\007\r\n");
        end(0);
        pass(CursorAnimation.ENDED_WITHIN_MILLIS + 60);
        assertTrue("one that never lands does not hold it for good", shows(CursorAnimation.DONE));
    }

    /** starship and git take a while after the shell has said that the command ended. */
    @Test
    public void anEndWaitsForASlowPrompt() {
        showCommands();
        enter("\033]133;C\007\r\n");
        draw();
        enter("\033]133;D;0\007\033]133;A\007");
        draw();
        pass(500);
        assertFalse(shows(CursorAnimation.DONE));
        enter("$ ");
        draw();
        pass(CursorAnimation.ENDED_AFTER_MILLIS - 60);
        assertFalse("nor before the trail there could start", shows(CursorAnimation.DONE));
        pass(120);
        assertTrue(shows(CursorAnimation.DONE));
    }

    @Test
    public void anEndIsNotShownOnTheNextCommand() {
        showCommands();
        enter("\033]133;C\007\r\n");
        draw();
        enter("\033]133;D;0\007\033]133;A\007$ ");
        draw();
        mView.handleKeyCode(android.view.KeyEvent.KEYCODE_DEL, 0);
        pass(CursorAnimation.ENDED_AFTER_MILLIS + 10);
        assertPlainAndStill();
    }

    /** With the screen full each line it prints leaves the cursor where it was. */
    @Test
    public void aBuildThatPrintsIsShownRunningForAsLongAsItTakes() {
        showCommands();
        enter("\033]133;C\007\r\n\n\n\n\n\n\n\n\n");
        for (int second = 0; second < 30; second++) {
            enter("compiling\r\n");
            draw();
            pass(1_000);
        }
        int first = shape();
        pass(CursorAnimation.RUNNING.stepMillis);
        assertFalse("still going", first == shape());
        pass(CursorAnimation.REST_AFTER_MILLIS);
        assertEquals("nothing runs", 0, ShadowLooper.shadowMainLooper().getNextScheduledTaskTime().toMillis());
    }

    /** The commands shown on a cursor that does not blink. */
    private void showCommands() {
        mView.setCursorAnimation(null);
        mView.setCursorShowsCommands(true);
        mView.setTerminalCursorBlinkerRate(0);
        mView.setTerminalCursorBlinkerState(true);
    }

    /** The shell's word that a command ended, and its next prompt. */
    private void end(int status) {
        enter("\033]133;D;" + status + "\007\033]133;A\007$ ");
        draw();
        assertFalse("no longer running", shows(CursorAnimation.RUNNING));
        pass(CursorAnimation.ENDED_AFTER_MILLIS + 10);
    }

    private boolean shows(CursorAnimation animation) {
        for (int picture = CursorAnimation.STILL; picture < animation.pictures; picture++)
            if (shape() == animation.shapeAt(mEmulator.getCursorStyle(), picture)) return true;
        return false;
    }

    private void assertPlainAndStill() {
        assertEquals("the plain cursor", mEmulator.getCursorStyle(), shape());
        assertTrue(mEmulator.shouldCursorBeVisible());
        assertEquals("nothing runs", 0, ShadowLooper.shadowMainLooper().getNextScheduledTaskTime().toMillis());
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
        pass(CursorAnimation.ECHO.stepMillis);
        assertEquals("nothing runs", 0, ShadowLooper.shadowMainLooper().getNextScheduledTaskTime().toMillis());

        enter("\033[?25h");
        draw();
        int first = shape();
        pass(CursorAnimation.ECHO.stepMillis);
        assertTrue(CursorAnimation.isPicture(shape()));
        assertFalse(first == shape());
    }

    private void assertAtRest() {
        assertEquals("its still picture", CursorAnimation.ECHO.shapeAt(mEmulator.getCursorStyle(),
            CursorAnimation.STILL), shape());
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
