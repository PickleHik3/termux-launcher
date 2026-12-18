package com.termux.launcherctl;

import org.junit.Test;

import java.io.IOException;
import java.net.ServerSocket;
import java.net.Socket;
import java.net.SocketException;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;
import static org.junit.Assert.fail;

public class AcceptLoopTest {

    /**
     * A listener whose descriptor died under it: every accept fails at once with "Socket closed",
     * yet {@link ServerSocket#isClosed()} still reads false, as on a tester's phone where the loop
     * logged this 36,000 times a minute and held a core at 100%.
     */
    private static final class DeadListener extends ServerSocket {
        int accepts;

        DeadListener() throws IOException {
            super();
        }

        @Override public Socket accept() throws IOException {
            accepts++;
            throw new SocketException("Socket closed");
        }
    }

    /** Fails a few times, then serves one connection, then the server stops. */
    private static final class HiccupListener extends ServerSocket {
        int failuresLeft;
        int accepts;

        HiccupListener(int failures) throws IOException {
            super();
            failuresLeft = failures;
        }

        @Override public Socket accept() throws IOException {
            accepts++;
            if (failuresLeft-- > 0) throw new SocketException("Software caused connection abort");
            return new Socket();
        }
    }

    private static AcceptLoop.End runBounded(ServerSocket socket, java.util.function.BooleanSupplier serving,
                                             java.util.function.Consumer<Socket> accepted,
                                             List<Long> sleeps, List<String> logs) throws Exception {
        ExecutorService runner = Executors.newSingleThreadExecutor();
        try {
            Future<AcceptLoop.End> end = runner.submit(() -> AcceptLoop.run(socket, serving, accepted,
                sleeps::add, logs::add));
            return end.get(5, TimeUnit.SECONDS);
        } catch (TimeoutException spinning) {
            fail("the accept loop never returned: it spins on a listener that keeps failing");
            return null;
        } finally {
            runner.shutdownNow();
        }
    }

    @Test
    public void aListenerThatKeepsFailingIsGivenUpAndClosedInsteadOfSpun() throws Exception {
        DeadListener listener = new DeadListener();
        List<Long> sleeps = new ArrayList<>();
        List<String> logs = new ArrayList<>();

        AcceptLoop.End end = runBounded(listener, () -> true, client -> fail("nothing to accept"), sleeps, logs);

        assertEquals(AcceptLoop.End.GAVE_UP, end);
        assertTrue("the dead listener is closed so a fresh one can take its place", listener.isClosed());
        assertTrue("a handful of tries, not a spin: " + listener.accepts, listener.accepts <= 10);
        assertTrue("every failure waits before the next try", sleeps.size() >= listener.accepts - 1);
        assertTrue("logged once at the start and once on giving up, not per failure: " + logs, logs.size() <= 2);
    }

    @Test
    public void aFewFailuresInARowStillServeTheNextConnection() throws Exception {
        HiccupListener listener = new HiccupListener(3);
        List<Socket> served = new ArrayList<>();
        AcceptLoop.End end = runBounded(listener, () -> served.isEmpty(), served::add,
            new ArrayList<>(), new ArrayList<>());

        assertEquals(AcceptLoop.End.STOPPED, end);
        assertEquals(1, served.size());
        assertTrue("a passing hiccup keeps the listener", !listener.isClosed());
    }
}
