package com.termux.terminal;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import java.lang.reflect.Proxy;
import java.nio.charset.StandardCharsets;
import java.util.HashSet;
import java.util.Set;

import org.junit.Test;

/**
 * What becomes of a Ghostty pane's terminal when its shell ends: it stays whole while the session is
 * kept, and is freed, with none of its history copied, once the app drops the session.
 */
public class GhosttySessionEndTest {

    /** Whether the app keeps a pane on screen once its process has ended. */
    private boolean mStays = true;
    /** What the sessions asked of the app, by method name. */
    private final Set<String> mAsked = new HashSet<>();
    private final TerminalSessionClient mClient = (TerminalSessionClient) Proxy.newProxyInstance(
        TerminalSessionClient.class.getClassLoader(), new Class<?>[]{TerminalSessionClient.class},
        (proxy, method, args) -> {
            if (method.getName().equals("showsExitLine")) return mStays;
            mAsked.add(method.getName());
            return method.getReturnType() == boolean.class ? Boolean.FALSE : null;
        });

    private int mIdleSteps;

    private static boolean hostLibrary() {
        return System.getProperty(GhosttyNative.TEST_LIBRARY_DIR_PROPERTY) != null;
    }

    /** A running shell's session holding {@code lines} numbered lines. */
    private TerminalSession session(int lines) {
        TerminalSession session = new TerminalSession("/bin/sh", null, new String[0], new String[0], 100, mClient);
        session.mGhosttyIdleScheduler = new GhosttyIdleCompressor.Scheduler() {
            @Override
            public void postDelayed(Runnable runnable, long delayMillis) {
                mIdleSteps++;
            }

            @Override
            public void cancel(Runnable runnable) {
                mIdleSteps = 0;
            }
        };
        session.mEmulator = new TerminalEmulator(session, false, 60, 5, TerminalTestCase.INITIAL_CELL_WIDTH_PIXELS,
            TerminalTestCase.INITIAL_CELL_HEIGHT_PIXELS, 100, null);
        assertTrue(session.mEmulator.useGhosttyCore());
        session.mShellPid = 4242;
        for (int i = 0; i < lines; i++) feed(session, "line " + i + "\r\n");
        return session;
    }

    private static void feed(TerminalSession session, String text) {
        byte[] bytes = text.getBytes(StandardCharsets.UTF_8);
        session.mEmulator.append(bytes, bytes.length);
    }

    private static void end(TerminalSession session, int exitCode) {
        session.mShellPid = -1;
        session.endTerminal(exitCode);
    }

    @Test
    public void aKeptPaneCanStillBeReadToItsOldestLine() {
        if (!hostLibrary()) return;
        TerminalSession session = session(60);
        end(session, -9);

        String text = session.getEmulator().getContent().transcriptText(false, false);
        assertTrue(text, text.startsWith("line 0\nline 1\n"));
        assertTrue(text, text.trim().endsWith("line 59\n\n[Process completed (signal 9) - press Enter]"));
        assertEquals("its history is compressed once quiet", 1, mIdleSteps);

        session.release();
        assertEquals("nothing left waiting", 0, mIdleSteps);
        assertFalse(session.getEmulator().isGhosttyCoreActive());
    }

    /** Emulator, 12-24: closing a window flashed "press Enter" for the frame before it went. */
    @Test
    public void aPaneThatGoesWithItsProcessIsNotWrittenTo() {
        if (!hostLibrary()) return;
        mStays = false;
        TerminalSession session = session(2);
        end(session, 129);
        assertEquals("line 0\nline 1", session.getEmulator().getContent().transcriptText(false, false).trim());
        session.release();
    }

    /** Killed while a program was sending a title, a picture or a sixel: the line is not taken for more of it. */
    @Test
    public void theExitLineShowsWhateverTheProcessWasSending() {
        if (!hostLibrary()) return;
        for (String begun : new String[]{"", "\033[3", "\033]0;half a tit", "\033_Ga=T,f=32,s=9,v=9;AAAA", "\033_Ga",
            "\033Pq#0;2;0;0;0", "\033P", "\342\224"}) {
            TerminalSession session = session(1);
            feed(session, begun);
            end(session, 1);
            String text = session.getEmulator().getContent().transcriptText(false, false);
            assertTrue("after " + begun.replace("\033", "ESC ") + ": " + text,
                text.contains("\n[Process completed (code 1) - press Enter]"));
            session.release();
        }
    }

    /** Killed while sending a title, a notification or a clipboard write: the half that came is not acted on. */
    @Test
    public void whatTheProcessHadNotFinishedSendingIsNotActedOn() {
        if (!hostLibrary()) return;
        TerminalSession ended = session(1);
        feed(ended, "\033]0;whole\007");
        mAsked.clear();
        end(ended, -9);
        Set<String> anyway = new HashSet<>(mAsked);
        for (String begun : new String[]{"\033]0;ha", "\033]52;c;aGFsZg==", "\033]9;half a word", "\033]777;notify;a;b",
            "\033]99;;half", "\033]9;4;1;50", "\033]52;c;?"}) {
            TerminalSession session = session(1);
            feed(session, "\033]0;whole\007" + begun);
            mAsked.clear();
            end(session, -9);
            String of = "after " + begun.replace("\033", "ESC ");
            assertEquals(of, anyway, mAsked);
            assertEquals(of, "whole", session.getTitle());
            session.release();
        }
        ended.release();
    }

    @Test
    public void aSessionDroppedWhileItsShellRunsIsFreedWhenTheShellEnds() {
        if (!hostLibrary()) return;
        TerminalSession session = session(3);
        int cores = GhosttyMemory.liveCores();
        session.release();
        assertEquals("its shell may still write", cores, GhosttyMemory.liveCores());
        end(session, -9);
        assertEquals(cores - 1, GhosttyMemory.liveCores());
        assertEquals(0, mIdleSteps);
    }
}
