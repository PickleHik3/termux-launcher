package com.termux.view;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import com.termux.terminal.TerminalEmulator;
import com.termux.terminal.TerminalSession;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;
import org.robolectric.shadows.ShadowLooper;

import java.lang.reflect.Proxy;
import java.util.ArrayList;
import java.util.List;

/** A pane that comes back into view gets a new view for a session that runs already. */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 28)
public class TerminalViewRunningSessionTest {

    private static final int W = 400;
    private static final int H = 500;

    private final List<String> resizes = new ArrayList<>();

    /** Leaving full screen, the other panes stood empty for the frames their sizes were held. */
    @Test public void itsTextShowsWhileTheSizeIsHeldAndStaysWhereItIsAfter() {
        TerminalView view = new TerminalView(RuntimeEnvironment.getApplication(), null);
        view.setTerminalViewClient(silentClient());
        view.setTextSize(24);
        view.layout(0, 0, W, H);
        RunningSession session = new RunningSession();
        view.attachSession(session);
        assertEquals("sized for the pane once", 1, resizes.size());
        float rest = view.getVerticalContentOffset();
        assertTrue("some slack over the rows", rest > 0f);

        TerminalView back = new TerminalView(RuntimeEnvironment.getApplication(), null);
        back.setTerminalViewClient(silentClient());
        back.setTextSize(24);
        back.setTerminalSizeUpdatesPaused(true);
        back.attachSession(session);
        back.layout(0, 0, W, H);
        assertTrue("the rows are there", back.mEmulator == session.emulator);
        assertEquals("where they will stay", rest, back.getVerticalContentOffset(), 0f);

        back.setTerminalSizeUpdatesPaused(false);
        ShadowLooper.idleMainLooper();
        assertEquals(rest, back.getVerticalContentOffset(), 0f);
        assertEquals("and the program is told no size it has", 1, resizes.size());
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
    private final class RunningSession extends TerminalSession {
        final TerminalEmulator emulator = new TerminalEmulator(this, false, 80, 24, 10, 20, 200, null);

        RunningSession() {
            super("/bin/sh", "/", new String[0], new String[0], 200, null);
        }

        @Override public void onColorsChanged() {}

        @Override public TerminalEmulator getEmulator() {
            return emulator;
        }

        @Override public void updateSize(int columns, int rows, int cellWidth, int cellHeight) {
            resizes.add(columns + "x" + rows);
            emulator.resize(columns, rows, cellWidth, cellHeight);
        }
    }
}
