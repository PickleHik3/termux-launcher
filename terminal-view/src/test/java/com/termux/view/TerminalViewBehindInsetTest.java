package com.termux.view;

import static org.junit.Assert.assertEquals;

import android.content.Context;
import android.view.View;
import android.view.accessibility.AccessibilityEvent;
import android.view.accessibility.AccessibilityManager;
import android.widget.FrameLayout;

import com.termux.terminal.TerminalEmulator;
import com.termux.terminal.TerminalSession;

import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.Shadows;
import org.robolectric.annotation.Config;

import java.lang.reflect.Proxy;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;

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
        scroll(-2);
        mView.inputText("ls");
        assertEquals("typing", -2, mView.getTopRow());
        print(5);
        assertEquals("output", -2, mView.getTopRow());
    }

    @Test public void furtherBackTheViewHoldsStillAndTypingReturnsAboveThePills() {
        scroll(-3);
        print(5);
        assertEquals("the same lines stay in view", -8, mView.getTopRow());
        mView.inputText("ls");
        assertEquals(0, mView.getTopRow());
    }

    /** The keyboard coming up or going shortens or lengthens the pane under the same lines. */
    @Test public void aNewHeightLeavesTheLastLinesWhereTheyStood() {
        scroll(-2);
        mView.layout(0, 0, W, H - 10 * mLine);
        assertEquals("shorter", -2, mView.getTopRow());
        mView.layout(0, 0, W, H);
        assertEquals("taller", -2, mView.getTopRow());
    }

    @Test public void withThePillsGoneTheViewIsBackAtTheBottom() {
        scroll(-2);
        mView.setTextBottomInsetPx(0);
        assertEquals(0, mView.getTopRow());
        scroll(-1);
        mView.inputText("ls");
        assertEquals("nothing floats over it to stand behind", 0, mView.getTopRow());
    }

    /** A search result or an earlier prompt can leave the view as far back: nobody scrolled it there. */
    @Test public void whereAJumpLeftTheViewTypingReturnsAboveThePills() {
        mView.jumpToBufferRow(-2);
        assertEquals(-2, mView.getTopRow());
        mView.inputText("ls");
        assertEquals(0, mView.getTopRow());
    }

    /** A selection holds the view while output goes on under it; an earlier scroll is long over. */
    @Test public void outputUnderAHeldViewIsNoScroll() {
        scroll(-2);
        mView.doScroll(null, 2);
        mSession.emulator.toggleAutoScrollDisabled();
        print(2);
        assertEquals("held", -2, mView.getTopRow());
        mSession.emulator.toggleAutoScrollDisabled();
        mView.inputText("ls");
        assertEquals(0, mView.getTopRow());
    }

    /** One window has no pills: the second one's pills cover nothing of the first's scrolled lines. */
    @Test public void pillsThatComeOverAScrolledViewLeaveItsLastLineAboveThem() {
        mView.setTextBottomInsetPx(0);
        scroll(-2);
        mView.setTextBottomInsetPx(2 * mLine + mLine / 4);
        assertEquals(0, mView.getTopRow());
    }

    @Test public void talkBackReadsTheCursorsLineBehindThePills() {
        List<CharSequence> said = new ArrayList<>();
        FrameLayout parent = new FrameLayout(mView.getContext()) {
            @Override public boolean requestSendAccessibilityEvent(View child, AccessibilityEvent event) {
                if (event.getEventType() == AccessibilityEvent.TYPE_ANNOUNCEMENT) said.addAll(event.getText());
                return false;
            }
        };
        parent.addView(mView);
        Shadows.shadowOf((AccessibilityManager) mView.getContext()
            .getSystemService(Context.ACCESSIBILITY_SERVICE)).setEnabled(true);
        scroll(-2);
        mView.performAccessibilityAction(R.id.a11y_speak_cursor_line, null);
        assertEquals("line 99", said.get(0).toString().trim());
    }

    /** Its scrolls go to the program, so no finger could bring the last lines out again. */
    @Test public void aProgramThatTakesTheMouseShowsItsLastLines() {
        scroll(-2);
        append("\u001b[?1000h");
        assertEquals(0, mView.getTopRow());
    }

    /** As the wheel or a finger does, {@code rows} at a time. */
    private void scroll(int rows) {
        mView.doScroll(null, rows);
        assertEquals(rows, mView.getTopRow());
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
