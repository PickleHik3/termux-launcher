package com.termux.terminal;

import java.lang.ref.WeakReference;
import java.lang.reflect.Proxy;
import java.nio.charset.StandardCharsets;

/**
 * A terminal outlives the screens that show it: each new home screen takes the client's place. The
 * client before it holds that whole screen, so nothing in the terminal may keep it.
 */
public class TerminalClientLetGoTest extends TerminalTestCase {

    public void testTheClientBeforeIsLetGo() throws Exception {
        TerminalSessionClient before = client();
        WeakReference<TerminalSessionClient> kept = new WeakReference<>(before);
        TerminalEmulator terminal = new TerminalEmulator(new MockTerminalOutput(), false, 20, 5,
            INITIAL_CELL_WIDTH_PIXELS, INITIAL_CELL_HEIGHT_PIXELS, 40, before);
        before = null;
        // A picture in the terminal is read with the client of its time.
        byte[] sixel = "\033Pq#0;2;0;0;0#0~~~\033\\".getBytes(StandardCharsets.US_ASCII);
        terminal.append(sixel, sixel.length);

        terminal.updateTerminalSessionClient(client());

        for (int i = 0; i < 50 && kept.get() != null; i++) {
            System.gc();
            Thread.sleep(20);
        }
        assertNull("the terminal still holds the client it had before", kept.get());
        assertEquals(20, terminal.mColumns);
    }

    /** A client that answers nothing. */
    private static TerminalSessionClient client() {
        return (TerminalSessionClient) Proxy.newProxyInstance(
            TerminalSessionClient.class.getClassLoader(),
            new Class<?>[] {TerminalSessionClient.class}, (proxy, method, args) -> null);
    }
}
