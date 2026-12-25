package com.termux.view;

import static org.junit.Assert.assertEquals;

import com.termux.terminal.TerminalEmulator;
import com.termux.terminal.TerminalSession;

import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;

import java.lang.reflect.Proxy;
import java.nio.charset.StandardCharsets;

/**
 * The fold's pills float over a pane's bottom inset. A terminal opens with its last line above them;
 * scrolled so that its last lines stand behind them it stays there, through typing and output, until
 * it is scrolled again (the developer, 2026-12-25).
 */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 28)
public class TerminalViewBehindInsetTest {

    private static final int W = 400;
    private static final int H = 900;

    private TerminalView mView;
    private RunningSession mSession;
    private int mLine;

    @Before public void setUp() {
        mView = new TerminalView(RuntimeEnvironment.getApplication(), null);
        mView.setTerminalViewClient(silentClient());
        mView.setTextSize(24);
        mView.layout(0, 0, W, H);
        mSession = new RunningSession();
        mView.attachSession(mSession);
        mLine = mView.getFontLineSpacing();
        mView.setTextBottomInsetPx(2 * mLine + mLine / 4);
        print(100);
        assertEquals("it opens above the pills", 0, mView.getTopRow());
    }

    @Test public void theLastLinesStayBehindThePillsWhileTypingAndOutputArrives() {
        mView.setTopRow(-2);
        mView.inputText("ls");
        assertEquals("typing", -2, mView.getTopRow());
        print(5);
        assertEquals("output", -2, mView.getTopRow());
    }

    @Test public void furtherBackTheViewHoldsStillAndTypingReturnsAboveThePills() {
        mView.setTopRow(-3);
        print(5);
        assertEquals("the same lines stay in view", -8, mView.getTopRow());
        mView.inputText("ls");
        assertEquals(0, mView.getTopRow());
    }

    /** The keyboard coming up or going shortens or lengthens the pane under the same lines. */
    @Test public void aNewHeightLeavesTheLastLinesWhereTheyStood() {
        mView.setTopRow(-2);
        mView.layout(0, 0, W, H - 10 * mLine);
        assertEquals("shorter", -2, mView.getTopRow());
        mView.layout(0, 0, W, H);
        assertEquals("taller", -2, mView.getTopRow());
    }

    @Test public void withThePillsGoneTheViewIsBackAtTheBottom() {
        mView.setTopRow(-2);
        mView.setTextBottomInsetPx(0);
        assertEquals(0, mView.getTopRow());
        mView.setTopRow(-1);
        mView.inputText("ls");
        assertEquals("nothing floats over it to stand behind", 0, mView.getTopRow());
    }

    /** Its scrolls go to the program, so no finger could bring the last lines out again. */
    @Test public void aProgramThatTakesTheMouseShowsItsLastLines() {
        mView.setTopRow(-2);
        append("\u001b[?1000h");
        assertEquals(0, mView.getTopRow());
    }

    private void print(int lines) {
        StringBuilder text = new StringBuilder();
        for (int i = 0; i < lines; i++) text.append("\r\nline ").append(i);
        append(text.toString());
    }

    private void append(String text) {
        byte[] bytes = text.getBytes(StandardCharsets.UTF_8);
        mSession.emulator.append(bytes, bytes.length);
        mView.onScreenUpdated();
    }

    private static TerminalViewClient silentClient() {
        return (TerminalViewClient) Proxy.newProxyInstance(TerminalViewClient.class.getClassLoader(),
            new Class<?>[] {TerminalViewClient.class}, (proxy, method, args) -> {
                Class<?> type = method.getReturnType();
                if (type == boolean.class) return false;
                if (type == int.class) return 0;
                if (type == float.class) return 1f;
                return null;
            });
    }

    /** A session whose program runs, without a process. */
    private static final class RunningSession extends TerminalSession {
        final TerminalEmulator emulator = new TerminalEmulator(this, false, 80, 24, 10, 20, 2000, null);

        RunningSession() {
            super("/bin/sh", "/", new String[0], new String[0], 2000, null);
        }

        @Override public void onColorsChanged() {}

        @Override public TerminalEmulator getEmulator() {
            return emulator;
        }

        @Override public void updateSize(int columns, int rows, int cellWidth, int cellHeight) {
            emulator.resize(columns, rows, cellWidth, cellHeight);
        }
    }
}
