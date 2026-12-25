package com.termux.terminal;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import java.lang.reflect.Proxy;
import java.nio.charset.StandardCharsets;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;

/** A terminal answers its programs' questions by itself; that is not the user typing in it. */
@RunWith(RobolectricTestRunner.class)
public class SessionTypedTest {

    @Test
    public void onlyWhatTheUserSendsCountsAsTyped() {
        TerminalSessionClient silent = (TerminalSessionClient) Proxy.newProxyInstance(getClass().getClassLoader(),
            new Class<?>[] {TerminalSessionClient.class}, (proxy, method, args) -> null);
        TerminalSession session = new TerminalSession("/bin/sh", "/", new String[0], new String[0], 2000, silent);
        session.mEmulator = new TerminalEmulator(session, false, 10, 4, 13, 15, 100, silent);
        session.mShellPid = Integer.MAX_VALUE;
        session.mNewInputPoster = () -> { };

        byte[] question = "\033[6n".getBytes(StandardCharsets.US_ASCII);
        assertTrue(session.mProcessToTerminalIOQueue.write(question, 0, question.length));
        session.handleNewInput();
        assertTrue("it answers where the cursor is", session.getLastWriteUptimeMs() > 0L);
        assertEquals(0L, session.getLastTypedUptimeMs());

        session.write("l");
        assertTrue(session.getLastTypedUptimeMs() > 0L);
    }
}
