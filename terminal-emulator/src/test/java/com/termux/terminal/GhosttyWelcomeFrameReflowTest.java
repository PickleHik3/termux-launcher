package com.termux.terminal;

/**
 * Every case of {@link WelcomeFrameReflowTest} on the Ghostty core, which reflows on its own.
 * Runs only in builds made with {@code -Pghostty=true}; elsewhere every test returns at once.
 */
public class GhosttyWelcomeFrameReflowTest extends WelcomeFrameReflowTest {

    @Override
    protected void runTest() throws Throwable {
        if (System.getProperty(GhosttyNative.TEST_LIBRARY_DIR_PROPERTY) == null) return;
        super.runTest();
    }

    @Override
    protected TerminalTestCase withTerminalSized(int columns, int rows) {
        super.withTerminalSized(columns, rows);
        assertTrue("library failed to load: " + GhosttyNative.loadError(), mTerminal.useGhosttyCore());
        return this;
    }
}
